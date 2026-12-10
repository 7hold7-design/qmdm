package com.qmdm.service;

import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Command;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceArtifact;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceArtifactRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Удалённая поддержка: подготовка команд снимка экрана и работы с файлами (B3.2).
 *
 * <p><b>Зачем отдельный сервис.</b> У этих команд три проверки, которых нет у обычных
 * команд, и они обязаны быть <b>на сервере</b>, а не только в UI: панель — не единственный
 * клиент API, а прямая отправка команды через REST должна подчиняться тем же правилам
 * ({@code 04-security-mdm.md} §6):
 * <ol>
 *   <li><b>Версия Android.</b> Снимок экрана делается через
 *       {@code AccessibilityService.takeScreenshot()} — он появился в <b>Android 11
 *       (API 30)</b>. На более старых версиях тихого способа нет: {@code MediaProjection}
 *       требует диалога согласия с человеком у экрана, что для парка киосков неприемлемо.
 *       Поэтому команда на устройство с {@code apiLevel < 30} не создаётся вовсе.</li>
 *   <li><b>Политика конфигурации.</b> {@code disableScreenshots = true} означает, что
 *       администратор MDM запретил снимки экрана на устройстве. Разрешить запрос значило бы
 *       сделать политику фикцией.</li>
 *   <li><b>Белый список каталогов.</b> Файлы выгружаются только из заранее определённых
 *       каталогов, а путь нормализуется и проверяется на переходы вверх.</li>
 * </ol>
 *
 * <p><b>Что создаётся.</b> Запись артефакта в статусе {@code PENDING} с логином
 * запросившего. Это даёт администратору ответ «запрос ушёл, ответа нет» вместо непонятной
 * тишины и сохраняет автора: команда в аудите не всегда позволяет понять, кто именно
 * смотрел экран.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RemoteSupportService {

    /** Минимальная версия Android для тихого снимка экрана (AccessibilityService.takeScreenshot). */
    public static final int MIN_API_LEVEL_FOR_SCREENSHOT = 30;

    /** Верхняя граница длины пути: длиннее — это уже не поддержка. */
    private static final int MAX_PATH_LENGTH = 1024;

    /**
     * Белый список каталогов, из которых разрешена выгрузка файлов.
     *
     * <p>Типовые пользовательские каталоги и места отчётов приложений. Список <b>явный</b>:
     * перечислять «запрещённые» каталоги бессмысленно — их всегда найдётся больше, чем
     * разрешённых. Принцип «по умолчанию запрещено».
     */
    private static final Set<String> ALLOWED_PATH_PREFIXES = Set.of(
            "/sdcard/",
            "/storage/emulated/0/",
            "/storage/self/primary/",
            "/mnt/sdcard/",
            "/data/local/tmp/"
    );

    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;
    private final DeviceArtifactRepository artifactRepository;
    /**
     * Событие панели: новый артефакт должен появиться в «Полученных артефактах» сразу
     * (статус «ожидает устройство»), а не после ручного F5.
     */
    private final DomainEventPublisher eventPublisher;

    /**
     * Готовит запрос удалённой поддержки: проверяет допустимость и создаёт запись артефакта.
     *
     * <p>Вызывается <b>до</b> отправки команды: если проверка не прошла — команда на
     * устройство не уйдёт, а администратор получит понятную причину отказа.
     *
     * <p>Для {@code LIST_FILES} запись артефакта <b>не создаётся</b> (возвращается
     * {@code null}): ответ на перечисление каталога приходит снимком каталога, а не
     * содержимым-файлом. Иначе в списке артефактов навсегда осталась бы запись
     * {@code PENDING}, которую никто не закроет.
     *
     * @return идентификатор созданной записи артефакта (его кладём в {@code parameters})
     *         либо {@code null} для {@code LIST_FILES}
     * @throws ResponseStatusException 404 — устройство не найдено;
     *                                 400 — непригодный путь или неизвестный тип;
     *                                 409 — версия Android ниже требуемой;
     *                                 403 — снимки экрана запрещены конфигурацией
     */
    @Transactional
    public Long prepareRequest(String deviceId, Command.CommandType type, String path,
                               String requestedBy) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Устройство не найдено"));

        String normalizedPath = null;

        if (type == Command.CommandType.REQUEST_SCREENSHOT) {
            requireScreenshotAllowed(device);
        } else {
            normalizedPath = requireAllowedPath(path);
        }

        // LIST_FILES не создаёт артефакт: ответ на перечисление каталога приходит снимком
        // каталога (R15 → device_file_listings), а не содержимым-файлом. Без этой ветки
        // в списке «Полученные артефакты» навсегда висела бы запись PENDING, которую
        // никто и никогда не закроет — мусор, который администратор примет за сбой.
        if (type == Command.CommandType.LIST_FILES) {
            log.info("Remote support request prepared: deviceId={} type={} (no artifact)",
                    deviceId, type);
            return null;
        }

        String kind = resolveKind(type);
        DeviceArtifact artifact = new DeviceArtifact();
        artifact.setDeviceId(deviceId);
        artifact.setKind(kind);
        artifact.setStatus(DeviceArtifact.STATUS_PENDING);
        // Автор запроса — логин администратора; пароль/токен не сохраняются.
        artifact.setCreatedBy(truncate(requestedBy, 128));
        if (normalizedPath != null) {
            artifact.setOriginalName(fileNameOf(normalizedPath));
        }
        artifactRepository.save(artifact);

        log.info("Remote support request prepared: artifactId={} deviceId={} type={}",
                artifact.getId(), deviceId, type);
        // Событие панели: запись создана при отправке команды, и администратор должен
        // увидеть её сразу («ожидает устройство»), а не после F5. Дальнейшие фазы
        // (declared/ready/failed) приходят от устройства через ArtifactService.
        eventPublisher.artifactCreated(artifact.getId(), deviceId, kind, "requested");
        return artifact.getId();
    }

    /**
     * Параметры команды: идентификатор артефакта и, для файловых команд, путь на устройстве.
     * Значения формирует сервер — из тела запроса попадает только уже проверенный путь.
     *
     * <p>{@code artifactId} кладётся только если он есть: у {@code LIST_FILES} записи
     * артефакта нет, и {@code null}-значение в параметрах выглядело бы как сбой.
     */
    public Map<String, Object> buildParameters(Long artifactId, Command.CommandType type,
                                               String path) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        if (artifactId != null) {
            parameters.put("artifactId", artifactId);
        }
        if (type != Command.CommandType.REQUEST_SCREENSHOT && path != null) {
            parameters.put("path", normalizePath(path));
        }
        return parameters;
    }

    /** Является ли команда командой удалённой поддержки (иначе — обычная обработка). */
    public static boolean isRemoteSupportCommand(Command.CommandType type) {
        return type == Command.CommandType.REQUEST_SCREENSHOT
                || type == Command.CommandType.LIST_FILES
                || type == Command.CommandType.PULL_FILE;
    }

    /**
     * Проверяет, что снимок экрана допустим для устройства.
     *
     * @throws ResponseStatusException 409 при {@code apiLevel < 30},
     *                                 403 при запрете снимков в конфигурации
     */
    private void requireScreenshotAllowed(Device device) {
        Integer apiLevel = device.getApiLevel();
        if (apiLevel == null || apiLevel < MIN_API_LEVEL_FOR_SCREENSHOT) {
            // Честный отказ лучше «команды, которая никогда не выполнится»: устройство
            // получило бы запрос, не смогло обработать и отчиталось бы сбоем.
            log.warn("Screenshot denied for device {}: apiLevel={} (requires >= {})",
                    device.getDeviceId(), apiLevel, MIN_API_LEVEL_FOR_SCREENSHOT);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Снимок экрана поддерживается только на Android 11 (API 30) и выше");
        }
        if (isScreenshotDisabled(device)) {
            // Политика «запретить снимки экрана» не должна обходиться из панели.
            log.warn("Screenshot denied for device {}: disableScreenshots=true in configuration",
                    device.getDeviceId());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Для устройства запрещены снимки экрана (конфигурация не позволяет)");
        }
    }

    /** Читает {@code disableScreenshots} из конфигурации устройства (по умолчанию — разрешено). */
    private boolean isScreenshotDisabled(Device device) {
        String configurationId = device.getConfigurationId();
        if (configurationId == null || configurationId.isBlank()) {
            // Политики нет — запрета нет. Отсутствие конфигурации не должно давать
            // «403 по умолчанию»: без политики снимки не чем запрещать.
            return false;
        }
        return configurationRepository.findById(configurationId)
                .map(Configuration::getDisableScreenshots)
                .orElse(false);
    }

    /**
     * Проверяет и нормализует путь к файлу <b>на устройстве</b>.
     *
     * <p>Почему так:
     * <ul>
     *   <li>путь должен быть абсолютным — иначе непонятно, от чего он отсчитывается;</li>
     *   <li>{@code ..} запрещён: иначе {@code /sdcard/../data/system/…} обошёл бы белый список;</li>
     *   <li>префикс должен входить в {@link #ALLOWED_PATH_PREFIXES} — выгрузка только из
     *       известных мест;</li>
     *   <li>управляющие символы (в т.ч. перевод строки) вырезаются — значение уходит
     *       в команду устройству и в UI панели.</li>
     * </ul>
     *
     * @throws ResponseStatusException 400 при непригодном пути
     */
    private String requireAllowedPath(String rawPath) {
        String path = normalizePath(rawPath);
        if (path == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Укажите путь к каталогу или файлу на устройстве");
        }
        if (path.length() > MAX_PATH_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Путь слишком длинный");
        }
        if (!path.startsWith("/")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Путь должен быть абсолютным (начинаться с «/»)");
        }
        if (containsParentTraversal(path)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Путь не должен содержать переходы вверх («..»)");
        }
        if (!isAllowedDevicePath(path)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Каталог не входит в список разрешённых для выгрузки файлов");
        }
        return path;
    }

    /** Публичная проверка пути — используется и в тестах, и при валидации UI-запросов. */
    public static boolean isAllowedDevicePath(String path) {
        if (path == null || path.isBlank()) return false;
        return ALLOWED_PATH_PREFIXES.stream()
                .anyMatch(prefix -> path.startsWith(prefix) || (path + "/").startsWith(prefix));
    }

    /** Есть ли в пути сегмент {@code ..} (учитывая и «/../», и завершающий «/..»). */
    private static boolean containsParentTraversal(String path) {
        String normalized = path.replace('\\', '/');
        for (String segment : normalized.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    /** Убирает управляющие символы и хвостовые разделители; пустое значение → {@code null}. */
    private static String normalizePath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) return null;
        String cleaned = rawPath.replaceAll("[\\p{Cntrl}]", "").trim().replace('\\', '/');
        while (cleaned.length() > 1 && cleaned.endsWith("/")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    /** Имя файла из пути — только для отображения в списке артефактов. */
    private static String fileNameOf(String path) {
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        return name.isBlank() ? null : truncate(name, 255);
    }

    /** Тип артефакта по типу команды. */
    private static String resolveKind(Command.CommandType type) {
        if (type == Command.CommandType.REQUEST_SCREENSHOT) {
            return DeviceArtifact.KIND_SCREENSHOT;
        }
        if (type == Command.CommandType.PULL_FILE || type == Command.CommandType.LIST_FILES) {
            return DeviceArtifact.KIND_PULLED_FILE;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Команда не относится к удалённой поддержке");
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
