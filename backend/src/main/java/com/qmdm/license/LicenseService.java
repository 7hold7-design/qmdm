package com.qmdm.license;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.license.LicenseStatusDto;
import com.qmdm.model.AppSetting;
import com.qmdm.model.Device;
import com.qmdm.repository.AppSettingRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;

/**
 * Лицензирование QMDM: загрузка подписанного файла, проверка и вычисление состояния.
 *
 * <p><b>Модель — офлайн.</b> Лицензия — файл ({@code qmdm.license.file}) или inline
 * ({@code qmdm.license.inline}); подпись проверяется встроенным публичным ключом
 * ({@link LicenseCrypto}). Запросов к серверу вендора нет — контур автономен.
 *
 * <p><b>Анти-откат часов.</b> В {@code app_settings} хранится максимальное наблюдённое время
 * ({@link #KEY_LAST_SEEN}); проверка срока идёт по {@code max(now, lastSeen)}, поэтому перевод
 * часов назад не «продлевает» лицензию.
 *
 * <p><b>Кэш.</b> Подпись перепроверяется не чаще {@code qmdm.license.recheck-interval-ms};
 * статус кэшируется на несколько секунд, чтобы не считать лимит на каждый HTTP-запрос.
 */
@Slf4j
@Service
public class LicenseService {

    /** Максимальное наблюдённое время (эпоха, мс) — защита от отката часов. */
    public static final String KEY_LAST_SEEN = "license.last.seen.at";

    /** Кэш статуса (мс): фильтр вызывает {@link #isBlocking()} на каждом запросе. */
    private static final long STATUS_TTL_MS = 5_000L;

    /** Не писать last-seen чаще, чем раз в минуту (бережём БД). */
    private static final long LAST_SEEN_WRITE_INTERVAL_MS = 60_000L;

    private final LicenseProperties properties;
    private final LicenseVerifier verifier;
    private final LicenseCrypto crypto;
    private final LicenseInstanceIdProvider instanceIdProvider;
    private final AppSettingRepository appSettingRepository;
    private final DeviceRepository deviceRepository;
    private final ObjectMapper objectMapper;

    private volatile CachedVerification verificationCache;
    private volatile LicenseStatusDto statusCache;
    private volatile long statusCachedAt;

    public LicenseService(LicenseProperties properties,
                          LicenseVerifier verifier,
                          LicenseCrypto crypto,
                          LicenseInstanceIdProvider instanceIdProvider,
                          AppSettingRepository appSettingRepository,
                          DeviceRepository deviceRepository,
                          ObjectMapper objectMapper) {
        this.properties = properties;
        this.verifier = verifier;
        this.crypto = crypto;
        this.instanceIdProvider = instanceIdProvider;
        this.appSettingRepository = appSettingRepository;
        this.deviceRepository = deviceRepository;
        this.objectMapper = objectMapper;
    }

    /** Текущий статус лицензии для панели (с коротким кэшем). */
    public LicenseStatusDto getStatus() {
        LicenseStatusDto cached = statusCache;
        if (cached != null && System.currentTimeMillis() - statusCachedAt < STATUS_TTL_MS) {
            return cached;
        }
        LicenseStatusDto computed = computeStatus();
        statusCache = computed;
        statusCachedAt = System.currentTimeMillis();
        return computed;
    }

    /** Принудительная повторная проверка лицензии (после замены файла — кнопка в панели). */
    public LicenseStatusDto refresh() {
        reload();
        statusCache = null;
        return getStatus();
    }

    /** Блокирует ли лицензия операции прямо сейчас (режим {@code hard} + блокирующее состояние). */
    public boolean isBlocking() {
        return getStatus().isBlocking();
    }

    /** Число абонентов (устройства {@code PENDING}+{@code ACTIVE}). */
    public long countSubscribers() {
        return deviceRepository.countByStatus(Device.DeviceStatus.PENDING)
                + deviceRepository.countByStatus(Device.DeviceStatus.ACTIVE);
    }

    /**
     * Проверяет, можно ли принять enrollment (синхронизацию конфигурации) в текущем состоянии.
     *
     * @throws ResponseStatusException 403, если лицензия блокирует операции
     */
    public void assertEnrollmentAllowed() {
        if (!properties.isHardEnforcement()) {
            return;
        }
        if (isBlocking()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, blockingMessage());
        }
    }

    /**
     * Проверяет, можно ли добавить указанное число новых абонентов.
     *
     * @throws ResponseStatusException 403 при превышении лимита (в режиме {@code hard})
     */
    public void assertCanAddSubscriber(int addCount) {
        if (!properties.isHardEnforcement()) {
            return;
        }
        LicenseStatusDto status = getStatus();
        Integer limit = status.getLimit();
        long used = countSubscribers(); // свежий счёт: важна точность при импорте пачки устройств
        if (limit != null && limit > 0 && used + Math.max(addCount, 1) > limit) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Превышен лимит лицензии: " + used
                            + " из " + limit + " устройств. Обратитесь к поставщику.");
        }
    }

    /** Публичный ключ настроен (для диагностики в статусе). */
    public boolean isPublicKeyConfigured() {
        return crypto.isPublicKeyConfigured();
    }

    private LicenseStatusDto computeStatus() {
        LicenseVerification verification = currentVerification();
        long used = countSubscribers();
        Integer limit = (verification != null && verification.isCryptographicallyValid())
                ? verification.claims().getMaxSubscribers() : null;
        boolean overLimit = LicenseLimitPolicy.isOverLimit(used, limit);
        LicenseState state = determineState(verification);
        boolean blocking = properties.isHardEnforcement() && state.isBlocking();

        LicenseStatusDto dto = new LicenseStatusDto();
        dto.setConfigured(verification != null);
        dto.setState(state.name());
        dto.setBlocking(blocking);
        dto.setUsed(used);
        dto.setLimit(limit);
        dto.setOverLimit(overLimit);
        dto.setInstanceFingerprint(safeInstanceId());
        dto.setFeatures(List.of());
        dto.setMessage(messageFor(state));

        if (verification != null && verification.isCryptographicallyValid()) {
            LicenseClaims claims = verification.claims();
            dto.setCustomer(claims.getCustomer());
            dto.setLicenseId(claims.getLicenseId());
            dto.setValidFrom(verification.validFrom() == null ? null : verification.validFrom().toString());
            dto.setValidUntil(verification.validUntil() == null ? null : verification.validUntil().toString());
            dto.setDaysLeft(daysLeft(verification));
            dto.setFeatures(claims.getFeatures() == null ? List.of() : claims.getFeatures());
        }
        if (blocking) {
            log.warn("License blocking active: state={}, used={}, limit={}", state, used, limit);
        }
        return dto;
    }

    private LicenseState determineState(LicenseVerification v) {
        if (v == null) {
            return LicenseState.NO_LICENSE;
        }
        if (!v.isCryptographicallyValid()) {
            return v.outcome() == LicenseOutcome.FINGERPRINT_MISMATCH
                    ? LicenseState.FINGERPRINT_MISMATCH : LicenseState.INVALID;
        }
        Instant reference = antiRollbackNow();
        LocalDate today = LocalDate.ofInstant(reference, ZoneId.systemDefault());
        if (today.isBefore(v.validFrom())) {
            return LicenseState.NOT_STARTED;
        }
        long days = ChronoUnit.DAYS.between(today, v.validUntil());
        if (days >= 0) {
            return days <= Math.max(properties.getExpiringDays(), 0)
                    ? LicenseState.EXPIRING : LicenseState.VALID;
        }
        return (-days) <= Math.max(properties.getGraceDays(), 0)
                ? LicenseState.GRACE : LicenseState.EXPIRED;
    }

    private Long daysLeft(LicenseVerification v) {
        if (v.validUntil() == null) {
            return null;
        }
        LocalDate today = LocalDate.ofInstant(antiRollbackNow(), ZoneId.systemDefault());
        return ChronoUnit.DAYS.between(today, v.validUntil());
    }

    /** Текущая проверка с перепроверкой по расписанию. */
    private LicenseVerification currentVerification() {
        CachedVerification cached = verificationCache;
        long now = System.currentTimeMillis();
        if (cached == null || now - cached.loadedAt > Math.max(properties.getRecheckIntervalMs(), 1000L)) {
            reload();
            cached = verificationCache;
        }
        return cached == null ? null : cached.verification;
    }

    /** Перечитывает лицензию из источника и проверяет подпись. */
    private synchronized void reload() {
        String raw = loadRaw();
        LicenseVerification verification;
        if (raw == null || raw.isBlank()) {
            verification = null;
        } else {
            try {
                LicenseEnvelope envelope = objectMapper.readValue(raw, LicenseEnvelope.class);
                verification = verifier.verify(envelope, safeInstanceId());
            } catch (Exception e) {
                log.warn("Failed to parse license: {}", e.getMessage());
                verification = LicenseVerification.invalid(LicenseOutcome.MALFORMED,
                        "Лицензия повреждена или имеет неверный формат");
            }
        }
        verificationCache = new CachedVerification(verification, System.currentTimeMillis());
        if (verification != null) {
            log.info("License loaded: outcome={}, message={}", verification.outcome(), verification.message());
        }
    }

    /** Сырое содержимое лицензии: сначала inline (base64), затем файл. */
    private String loadRaw() {
        String inline = properties.getInline();
        if (inline != null && !inline.isBlank()) {
            try {
                return new String(Base64.getDecoder().decode(inline.trim()), StandardCharsets.UTF_8);
            } catch (Exception e) {
                log.warn("Failed to decode inline license: {}", e.getMessage());
            }
        }
        String file = properties.getFile();
        if (file != null && !file.isBlank()) {
            try {
                Path path = Paths.get(file.trim());
                if (Files.exists(path)) {
                    return Files.readString(path, StandardCharsets.UTF_8);
                }
                log.warn("License file not found: {}", path);
            } catch (Exception e) {
                log.warn("Failed to read license file: {}", e.getMessage());
            }
        }
        return null;
    }

    /** Текущее время с защитой от отката: {@code max(now, lastSeen)}. */
    private Instant antiRollbackNow() {
        long now = System.currentTimeMillis();
        Long lastSeen = readLastSeen();
        long reference = (lastSeen == null || now >= lastSeen) ? now : lastSeen;
        if (lastSeen == null || now - lastSeen > LAST_SEEN_WRITE_INTERVAL_MS) {
            writeLastSeen(now);
        }
        return Instant.ofEpochMilli(reference);
    }

    private Long readLastSeen() {
        try {
            return appSettingRepository.findById(KEY_LAST_SEEN)
                    .map(AppSetting::getValue)
                    .filter(v -> v != null && !v.isBlank())
                    .map(v -> Long.parseLong(v.trim()))
                    .orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    private void writeLastSeen(long value) {
        try {
            AppSetting setting = appSettingRepository.findById(KEY_LAST_SEEN).orElseGet(() -> {
                AppSetting created = new AppSetting();
                created.setKey(KEY_LAST_SEEN);
                return created;
            });
            setting.setValue(String.valueOf(value));
            setting.setDescription("Максимальное наблюдённое время сервера (защита от отката часов при проверке лицензии)");
            setting.setUpdatedAt(OffsetDateTime.now());
            appSettingRepository.save(setting);
        } catch (Exception e) {
            log.debug("Failed to persist license last-seen: {}", e.getMessage());
        }
    }

    private String safeInstanceId() {
        try {
            return instanceIdProvider.getInstanceId();
        } catch (Exception e) {
            log.warn("Failed to obtain instance id: {}", e.getMessage());
            return null;
        }
    }

    private static String blockingMessage() {
        return "Лицензия недействительна или истекла. Управление заблокировано; доступны только просмотр "
                + "и сброс устройства к заводским настройкам. Установите действующую лицензию.";
    }

    private static String messageFor(LicenseState state) {
        return switch (state) {
            case VALID -> "Лицензия действительна";
            case EXPIRING -> "Лицензия скоро истекает";
            case GRACE -> "Срок лицензии истёк, действует льготный период";
            case EXPIRED -> "Срок лицензии истёк";
            case NOT_STARTED -> "Срок действия лицензии ещё не начался";
            case NO_LICENSE -> "Лицензия не установлена";
            case FINGERPRINT_MISMATCH -> "Лицензия выдана для другой установки";
            case INVALID -> "Лицензия повреждена или подпись недействительна";
        };
    }

    private record CachedVerification(LicenseVerification verification, long loadedAt) {
    }
}
