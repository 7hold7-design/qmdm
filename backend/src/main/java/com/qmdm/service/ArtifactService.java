package com.qmdm.service;

import com.qmdm.dto.artifact.ArtifactDeclareRequest;
import com.qmdm.dto.artifact.ArtifactDeclareResponse;
import com.qmdm.dto.artifact.DeviceArtifactDto;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceArtifact;
import com.qmdm.repository.DeviceArtifactRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.artifact.ArtifactStorage;
import com.qmdm.service.artifact.ArtifactUploadTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Артефакты удалённой поддержки: снимки экрана и файлы с устройств (B3).
 *
 * <p><b>Поток.</b> Администратор отправляет команду {@code REQUEST_SCREENSHOT} /
 * {@code PULL_FILE}. Устройство заявляет артефакт ({@link #declare}) и получает
 * одноразовый токен, затем выгружает содержимое по этому токену ({@link #storeUpload}).
 * Запись создаётся на шаге заявки, поэтому администратор видит, что запрос ушёл,
 * даже если устройство не ответит.
 *
 * <p><b>Почему токен, а не подпись.</b> Контур {@code /rest/**} защищён HMAC-подписью,
 * для которой тело читается как UTF-8-строка: бинарный PNG через неё не проходит.
 * Содержимое идёт по одноразовому токену, выданному после проверки подписи.
 *
 * <p><b>Целостность.</b> Устройство заявляет SHA-256, сервер считает его сам стримом и
 * при расхождении не сохраняет файл: подмена содержимого по дороге не должна давать
 * «готовый» артефакт ({@code 04-security-mdm.md} §5.5).
 *
 * <p><b>Ничего из ввода не попадает в путь.</b> Имя объекта — UUID, который формирует
 * сервер; path traversal структурно невозможен.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArtifactService {

    private final DeviceArtifactRepository artifactRepository;
    private final DeviceRepository deviceRepository;
    private final ArtifactStorage storage;
    private final ArtifactUploadTokenService tokenService;
    private final ArtifactSettingsService settingsService;
    private final DomainEventPublisher eventPublisher;
    /** Бизнес-метрики (G7): артефакты — для дашборда. */
    private final com.qmdm.config.MdmMetrics metrics;

    /** Известные типы артефактов (недоверенный ввод — принимаем только их). */
    private static final Set<String> KNOWN_KINDS = Set.of(
            DeviceArtifact.KIND_SCREENSHOT, DeviceArtifact.KIND_PULLED_FILE);

    // ================= Устройство =================

    /**
     * Заявка устройства на выгрузку: создаёт запись и выдаёт одноразовый токен.
     *
     * @throws ResponseStatusException 403 для незарегистрированного устройства,
     *                                 400 при непригодных данных или превышении лимита
     */
    @Transactional
    public ArtifactDeclareResponse declare(String number, ArtifactDeclareRequest request) {
        deviceRepository.findByDeviceId(number)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Device is not registered: " + number));

        if (request == null || request.getKind() == null || !KNOWN_KINDS.contains(request.getKind())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown artifact kind");
        }
        if (request.getSizeBytes() == null || request.getSizeBytes() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Artifact size is required");
        }
        long maxBytes = settingsService.getMaxFileBytes();
        if (request.getSizeBytes() > maxBytes) {
            // Устройство уже знает размер — отказываем ДО приёма тела: не тратим трафик
            // и не даём залить хранилище (04-security-mdm.md §2.3).
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Artifact exceeds the size limit");
        }

        String token = tokenService.generateToken();
        LocalDateTime expiresAt = LocalDateTime.now()
                .plusNanos(tokenService.ttlMs() * 1_000_000L);

        // Устройство сообщает идентификатор записи, которую панель создала при отправке
        // команды (он пришёл ему в push). Это ГЛАВНЫЙ путь связки: без него declare создал бы
        // вторую строку, а исходная навсегда осталась бы PENDING — в карточке устройства
        // висел бы вечный «ожидает устройство».
        //
        // Переиспользование безопасно: запись ищется по своему id И своему deviceId
        // (номер из пути, не из тела) И только в статусе PENDING. Ни чужую запись
        // «присвоить», ни перезаписать уже полученный артефакт нельзя.
        DeviceArtifact artifact = findPendingByArtifactId(number, request.getArtifactId());

        // Обратная совместимость: устройство старой сборки присылает commandId (его оно
        // берёт из параметров команды). Путь сохранён на время раскатки, чтобы обновление
        // сервера и парка не требовало синхронности.
        if (artifact == null) {
            String commandId = sanitizeId(request.getCommandId());
            if (commandId != null) {
                artifact = artifactRepository
                        .findFirstByDeviceIdAndCommandIdAndStatusOrderByIdDesc(
                                number, commandId, DeviceArtifact.STATUS_PENDING)
                        .orElse(null);
            }
        }
        String commandId = sanitizeId(request.getCommandId());
        if (artifact == null) {
            artifact = new DeviceArtifact();
            artifact.setDeviceId(number);
            artifact.setKind(request.getKind());
            artifact.setStatus(DeviceArtifact.STATUS_PENDING);
            // Автора знает только панель; для «незапрошенного» артефакта остаётся пусто.
            artifact.setCreatedBy(null);
        }
        artifact.setOriginalName(sanitizeName(request.getOriginalName()));
        artifact.setMime(sanitizeMime(request.getMime()));
        artifact.setKind(request.getKind());
        artifact.setSizeBytes(request.getSizeBytes());
        artifact.setSha256(request.getSha256().toLowerCase());
        artifact.setUploadTokenHash(tokenService.hash(token));
        artifact.setTokenExpiresAt(expiresAt);
        if (commandId != null) {
            // Не затираем уже записанный идентификатор (переиспользованная запись).
            artifact.setCommandId(commandId);
        }
        artifactRepository.save(artifact);

        log.info("Artifact declared: id={} deviceId={} kind={} size={}",
                artifact.getId(), number, artifact.getKind(), request.getSizeBytes());
        eventPublisher.artifactCreated(artifact.getId(), number, artifact.getKind(), "declared");
        // G7: метрика заявки артефакта (по виду: SCREENSHOT/PULLED_FILE).
        metrics.artifactDeclared(artifact.getKind());

        long expiresAtMs = expiresAt.toInstant(ZoneOffset.UTC).toEpochMilli();
        return new ArtifactDeclareResponse(artifact.getId(), token, expiresAtMs,
                expiresAt.toString());
    }

    /**
     * Приём содержимого по одноразовому токену.
     *
     * <p>Токен одноразовый: после успешного приёма поле {@code uploadTokenHash} обнуляется.
     * Повторный {@code declare} выдаст новый токен — это штатный путь ретрая после сбоя сети.
     *
     * @throws ResponseStatusException 401 при неизвестном/истёкшем токене,
     *                                 400 при превышении размера или несовпадении SHA-256
     */
    @Transactional
    public void storeUpload(String token, InputStream content) {
        DeviceArtifact artifact = artifactRepository.findByUploadTokenHash(tokenService.hash(token))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Unknown upload token"));

        if (artifact.getTokenExpiresAt() == null
                || artifact.getTokenExpiresAt().isBefore(LocalDateTime.now())) {
            log.warn("Artifact upload rejected: token expired (artifactId={})", artifact.getId());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Upload token expired");
        }
        // Повторная сверка constant-time: индекс БД ускоряет поиск, но не заменяет
        // защиту от timing-атак (04-security-mdm.md §5.4).
        if (!tokenService.matches(token, artifact.getUploadTokenHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid upload token");
        }

        long maxBytes = settingsService.getMaxFileBytes();
        String storageKey = UUID.randomUUID().toString().replace("-", "");
        long written;
        try {
            Path temp = Files.createTempFile(storage.root(), ".incoming-", ".part");
            try {
                try (OutputStream out = Files.newOutputStream(temp)) {
                    content.transferTo(out);
                }
                written = Files.size(temp);
                if (written > maxBytes) {
                    log.warn("Artifact upload rejected: too large (artifactId={} size={})",
                            artifact.getId(), written);
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Artifact exceeds the size limit");
                }
                String actualSha256 = sha256Of(temp);
                if (!actualSha256.equalsIgnoreCase(artifact.getSha256())) {
                    // Подмена содержимого: файл НЕ попадает в хранилище.
                    log.warn("Artifact checksum mismatch: artifactId={} (rejected)",
                            artifact.getId());
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Checksum mismatch");
                }
                try (InputStream in = Files.newInputStream(temp)) {
                    storage.store(storageKey, in);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            log.error("Failed to store artifact {}: {}", artifact.getId(), e.getMessage());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to store artifact");
        }

        artifact.setStorageKey(storageKey);
        artifact.setStatus(DeviceArtifact.STATUS_READY);
        artifact.setSizeBytes(written);
        artifact.setUploadedAt(LocalDateTime.now());
        // Токен одноразовый: после успешного приёма его хеш обнуляем.
        artifact.setUploadTokenHash(null);
        artifact.setTokenExpiresAt(null);
        artifactRepository.save(artifact);

        log.info("Artifact stored: id={} deviceId={} kind={} size={}",
                artifact.getId(), artifact.getDeviceId(), artifact.getKind(), written);
        eventPublisher.artifactCreated(artifact.getId(), artifact.getDeviceId(),
                artifact.getKind(), "ready");
        // G7: метрика успешно полученного артефакта.
        metrics.artifactStatus(DeviceArtifact.STATUS_READY);
    }

    /**
     * Отчёт устройства о сбое.
     *
     * <p>Устройство не может вызвать панельный {@code ack} (там JWT), поэтому отчёт идёт
     * в контур устройств. Запись сверяется с устройством из пути: иначе чужой клиент мог бы
     * «закрыть» чужой артефакт, а администратор решил бы, что сбой произошёл у него.
     *
     * @throws ResponseStatusException 403, если артефакт принадлежит другому устройству
     */
    @Transactional
    public void reportStatus(String number, Long artifactId, String status, String errorMessage) {
        if (artifactId == null) {
            // Отчёт без идентификатора бесполезен: по нему закрывается команда.
            log.warn("Artifact status report without artifactId from device {}", number);
            return;
        }
        DeviceArtifact artifact = artifactRepository.findById(artifactId).orElse(null);
        if (artifact == null) {
            log.warn("Artifact status report for unknown artifact {} from device {}",
                    artifactId, number);
            return;
        }
        if (!number.equals(artifact.getDeviceId())) {
            // Чужому устройству не подтверждаем даже факт существования записи.
            log.warn("Artifact status report mismatch: artifact {} belongs to another device",
                    artifactId);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Artifact belongs to another device");
        }
        if (DeviceArtifact.STATUS_READY.equals(artifact.getStatus())) {
            // Уже принято — повторный отчёт (ретрай устройства) ничего не меняет.
            return;
        }
        if (!DeviceArtifact.STATUS_FAILED.equals(status)) {
            log.debug("Ignoring status report '{}' for artifact {}", status, artifactId);
            return;
        }

        artifact.setStatus(DeviceArtifact.STATUS_FAILED);
        artifact.setErrorMessage(truncate(errorMessage, 512));
        artifact.setUploadTokenHash(null);
        artifact.setTokenExpiresAt(null);
        artifactRepository.save(artifact);

        log.info("Artifact reported failed: id={} deviceId={}", artifact.getId(), number);
        eventPublisher.artifactCreated(artifact.getId(), number, artifact.getKind(), "failed");
        // G7: метрика провала артефакта.
        metrics.artifactStatus(DeviceArtifact.STATUS_FAILED);
    }

    // ================= Панель =================

    /** Артефакты устройства (новейшие первыми). */
    @Transactional(readOnly = true)
    public List<DeviceArtifactDto> listByDevice(String deviceId) {
        return artifactRepository.findByDeviceIdOrderByCreatedAtDesc(deviceId)
                .stream().map(this::toDto).toList();
    }

    /**
     * DTO артефакта с фактической проверкой наличия файла в хранилище.
     *
     * <p><b>Зачем проверять именно файл.</b> Запись может быть {@code READY} и иметь
     * {@code storageKey}, но файла на диске уже нет (например, потерян том при переносе
     * сервера). Тогда панель не должна предлагать «Скачать»: кнопка вела бы на 404 вместо
     * понятного состояния ({@code 04-security-mdm.md} §2).
     */
    private DeviceArtifactDto toDto(DeviceArtifact artifact) {
        boolean present = artifact.getStorageKey() != null
                && storage.exists(artifact.getStorageKey());
        return DeviceArtifactDto.fromEntity(artifact, present);
    }

    /**
     * Имя устройства для читаемого имени скачиваемого файла (fallback — {@code deviceId}).
     *
     * <p>Контроллер не ходит в БД напрямую (правило слоёв), поэтому название устройства
     * отдаёт сервис. Значение — пользовательский (недоверенный) ввод и в заголовке
     * дополнительно фильтруется {@link com.qmdm.util.ArtifactFilenamePolicy}.
     */
    @Transactional(readOnly = true)
    public String deviceDisplayName(String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            return "";
        }
        return deviceRepository.findByDeviceId(deviceId)
                .map(Device::getName)
                .filter(name -> name != null && !name.isBlank())
                .orElse(deviceId);
    }

    /**
     * Артефакт, готовый к скачиванию.
     *
     * <p>Проверяем и статус, и фактическое наличие файла: «готовая» запись без содержимого
     * (например, хранилище потеряло файл) не должна выглядеть как рабочий артефакт —
     * администратор получил бы пустой ответ вместо понятной ошибки.
     *
     * @throws ResponseStatusException 404, если артефакта нет или содержимое недоступно
     */
    @Transactional(readOnly = true)
    public DeviceArtifact getReady(Long id) {
        DeviceArtifact artifact = artifactRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Артефакт не найден"));
        if (!DeviceArtifact.STATUS_READY.equals(artifact.getStatus())
                || artifact.getStorageKey() == null
                || !storage.exists(artifact.getStorageKey())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Содержимое артефакта недоступно");
        }
        return artifact;
    }

    /** Поток содержимого артефакта; закрывает вызывающая сторона. */
    public InputStream openContent(DeviceArtifact artifact) {
        try {
            return storage.open(artifact.getStorageKey());
        } catch (IOException e) {
            log.error("Failed to open artifact {}: {}", artifact.getId(), e.getMessage());
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Содержимое артефакта недоступно");
        }
    }

    /**
     * Удаление артефакта администратором.
     *
     * <p>DTO формируется <b>до</b> удаления: контроллер пишет аудит с понятным
     * идентификатором (что именно удалено), а не с уже исчезнувшей записью
     * ({@code 04-security-mdm.md} §7).
     */
    @Transactional
    public DeviceArtifactDto delete(Long id) {
        DeviceArtifact artifact = artifactRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Артефакт не найден"));
        // DTO только для аудита (id/deviceId/kind): наличие файла здесь не проверяем.
        DeviceArtifactDto dto = DeviceArtifactDto.fromEntity(artifact, false);
        deleteArtifact(artifact);
        return dto;
    }

    /** Удаляет запись вместе с содержимым (общий путь для ручного удаления и ретеншена). */
    @Transactional
    public void deleteArtifact(DeviceArtifact artifact) {
        if (artifact.getStorageKey() != null) {
            try {
                storage.delete(artifact.getStorageKey());
            } catch (IOException e) {
                // Запись удаляем всё равно: «висячий» файл без записи недостижим для UI,
                // а «висячая» запись без файла выглядела бы как сбой хранилища.
                log.warn("Failed to delete artifact content {}: {}",
                        artifact.getId(), e.getMessage());
            }
        }
        artifactRepository.delete(artifact);
    }

    /**
     * Кандидаты на ретеншен: только полученные и проваленные артефакты.
     * Запросы в статусе {@code PENDING} не трогаем — их ещё ждёт администратор.
     */
    @Transactional(readOnly = true)
    public List<DeviceArtifact> findExpired(LocalDateTime cutoff) {
        List<DeviceArtifact> expired = new ArrayList<>();
        expired.addAll(artifactRepository.findByStatusAndCreatedAtBefore(
                DeviceArtifact.STATUS_READY, cutoff));
        expired.addAll(artifactRepository.findByStatusAndCreatedAtBefore(
                DeviceArtifact.STATUS_FAILED, cutoff));
        return expired;
    }

    // ================= Вспомогательное =================

    /**
     * Ищет запись артефакта, созданную панелью при отправке команды, по её идентификатору.
     *
     * <p><b>Почему так, а не «просто по id».</b> Идентификатор приходит из публичного контура,
     * то есть его может назвать любой. Запись возвращается только при <b>одновременном</b>
     * совпадении трёх условий:
     * <ul>
     *   <li>{@code id} — тот, что был в параметрах команды;</li>
     *   <li>{@code deviceId} — номер из <b>пути</b> (не из тела!): своё устройство знает
     *       только свой секрет подписи, подделать чужой номер оно не может;</li>
     *   <li>статус {@code PENDING} — уже полученный артефакт не перезаписывается.</li>
     * </ul>
     * Иначе один клиент мог бы «дописать» содержимое в чужую запись или подменить готовый
     * снимок экрана ({@code 04-security-mdm.md} §2.2).
     */
    private DeviceArtifact findPendingByArtifactId(String deviceId, Long artifactId) {
        if (artifactId == null) {
            return null;
        }
        return artifactRepository.findById(artifactId)
                .filter(a -> deviceId.equals(a.getDeviceId()))
                .filter(a -> DeviceArtifact.STATUS_PENDING.equals(a.getStatus()))
                .orElse(null);
    }

    /** Имя файла для отображения: без путей и управляющих символов (в хранилище не попадает). */
    private static String sanitizeName(String name) {
        if (name == null || name.isBlank()) return null;
        String cleaned = name.replace('\\', '/');
        int slash = cleaned.lastIndexOf('/');
        if (slash >= 0) cleaned = cleaned.substring(slash + 1);
        cleaned = cleaned.replaceAll("[\\p{Cntrl}]", "").trim();
        return cleaned.isEmpty() ? null : truncate(cleaned, 255);
    }

    /** MIME: только «безопасный» набор символов — значение приходит от устройства. */
    private static String sanitizeMime(String mime) {
        if (mime == null || mime.isBlank()) return null;
        String cleaned = mime.replaceAll("[^A-Za-z0-9./+;=_-]", "").trim();
        return cleaned.isEmpty() ? null : truncate(cleaned, 128);
    }

    /** Идентификатор команды: оставляем безопасный набор символов. */
    private static String sanitizeId(String value) {
        if (value == null || value.isBlank()) return null;
        String cleaned = value.replaceAll("[^A-Za-z0-9-]", "");
        return cleaned.isEmpty() ? null : truncate(cleaned, 64);
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** SHA-256 файла, посчитанный стримом (в heap попадает только буфер чтения). */
    private static String sha256Of(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream in = new DigestInputStream(Files.newInputStream(path), digest)) {
                byte[] buffer = new byte[8192];
                while (in.read(buffer) != -1) {
                    // Чтение ради обновления digest
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
