package com.qmdm.service;

import com.qmdm.dto.settings.TrackMatchingSettingsDto;
import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Настройки привязки трека к дорогам (map matching).
 *
 * <p><b>Разделение источников</b> (как в {@code AlertSettingsService}): несекретные
 * параметры (включено, профиль, радиус, допуск упрощения) живут в {@code app_settings}
 * и меняются из панели; адреса движка OSRM — <b>только окружение</b>, потому что это
 * конфигурация контура ({@code 04-security-mdm.md} §4).
 *
 * <p>Панели сообщается лишь <b>факт</b> настройки движка ({@code engineConfigured}):
 * иначе администратор видел бы «включено», а привязка не работала бы, и причину было
 * бы не найти.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrackMatchingSettingsService {

    /** Включена ли привязка трека к дорогам. */
    public static final String KEY_ENABLED = "map.matching.enabled";
    /** Профиль движения (driving/walking). */
    public static final String KEY_PROFILE = "map.matching.profile";
    /** Радиус привязки точки к дороге, метры. */
    public static final String KEY_MAX_RADIUS_M = "map.matching.max.radius.m";
    /** Допуск упрощения привязанной линии, метры. */
    public static final String KEY_SIMPLIFY_TOLERANCE_M = "map.matching.simplify.tolerance.m";

    /** Профиль «авто»: датасет OSRM {@code car}, имя профиля в URL — {@code driving}. */
    public static final String PROFILE_DRIVING = "driving";
    /** Профиль «пешком»: датасет OSRM {@code foot}, имя профиля в URL — {@code walking}. */
    public static final String PROFILE_WALKING = "walking";
    static final Set<String> PROFILES = Set.of(PROFILE_DRIVING, PROFILE_WALKING);

    /** Границы радиусов/допусков — те же, что в DTO (валидируем и на сервере тоже). */
    static final int MIN_RADIUS_M = 5;
    static final int MAX_RADIUS_M = 500;
    static final int MAX_SIMPLIFY_TOLERANCE_M = 100;

    public static final int DEFAULT_MAX_RADIUS_M = 25;

    private final AppSettingRepository repository;

    /** Адрес движка профиля «авто» (окружение; значение наружу не отдаётся). */
    @Value("${qmdm.map-matching.car-url:}")
    private String carUrl;

    /** Адрес движка профиля «пешком» (окружение). */
    @Value("${qmdm.map-matching.foot-url:}")
    private String footUrl;

    /** Текущие настройки для панели. */
    @Transactional(readOnly = true)
    public TrackMatchingSettingsDto getSettings() {
        TrackMatchingSettingsDto dto = new TrackMatchingSettingsDto();
        dto.setEnabled(readBoolean(KEY_ENABLED, false));
        dto.setProfile(readProfile());
        dto.setMaxRadiusM(readInt(KEY_MAX_RADIUS_M, DEFAULT_MAX_RADIUS_M, MIN_RADIUS_M, MAX_RADIUS_M));
        dto.setSimplifyToleranceM(readInt(KEY_SIMPLIFY_TOLERANCE_M, 5, 0, MAX_SIMPLIFY_TOLERANCE_M));
        dto.setEngineConfigured(isEngineConfigured());
        return dto;
    }

    /** Включена ли привязка (быстрая проверка для чтения трека). */
    @Transactional(readOnly = true)
    public boolean isEnabled() {
        return readBoolean(KEY_ENABLED, false);
    }

    /** Профиль движения с учётом значения в БД (неизвестное → «авто»). */
    @Transactional(readOnly = true)
    public String getProfile() {
        return readProfile();
    }

    /** Радиус привязки точки к дороге, метры. */
    @Transactional(readOnly = true)
    public int getMaxRadiusM() {
        return readInt(KEY_MAX_RADIUS_M, DEFAULT_MAX_RADIUS_M, MIN_RADIUS_M, MAX_RADIUS_M);
    }

    /** Допуск упрощения привязанной линии, метры. */
    @Transactional(readOnly = true)
    public int getSimplifyToleranceM() {
        return readInt(KEY_SIMPLIFY_TOLERANCE_M, 5, 0, MAX_SIMPLIFY_TOLERANCE_M);
    }

    /** Настроен ли движок (оба адреса заданы в окружении). */
    public boolean isEngineConfigured() {
        return notBlank(carUrl) && notBlank(footUrl);
    }

    /** Базовый URL движка для профиля (пустая строка — не настроен). */
    public String engineUrl(String profile) {
        return PROFILE_WALKING.equals(profile) ? footUrl : carUrl;
    }

    /**
     * Сохраняет несекретные настройки.
     *
     * <p>{@code engineConfigured} из запроса игнорируется: это вычисляемый признак,
     * и принимать его от клиента значило бы позволить панели «включить» движок,
     * которого нет.
     */
    @Transactional
    public TrackMatchingSettingsDto update(TrackMatchingSettingsDto request) {
        TrackMatchingSettingsDto current = getSettings();

        boolean enabled = request.getEnabled() != null ? request.getEnabled() : current.getEnabled();
        String profile = normalizeProfile(request.getProfile() != null
                ? request.getProfile() : current.getProfile());
        int radius = request.getMaxRadiusM() != null
                ? clamp(request.getMaxRadiusM(), MIN_RADIUS_M, MAX_RADIUS_M)
                : current.getMaxRadiusM();
        int tolerance = request.getSimplifyToleranceM() != null
                ? clamp(request.getSimplifyToleranceM(), 0, MAX_SIMPLIFY_TOLERANCE_M)
                : current.getSimplifyToleranceM();

        save(KEY_ENABLED, String.valueOf(enabled),
                "Включена ли привязка трека геолокации к дорогам (map matching)");
        save(KEY_PROFILE, profile,
                "Профиль движения для привязки: driving (авто) или walking (пешком)");
        save(KEY_MAX_RADIUS_M, String.valueOf(radius),
                "Радиус привязки точки к дороге, метры");
        save(KEY_SIMPLIFY_TOLERANCE_M, String.valueOf(tolerance),
                "Допуск упрощения привязанной линии, метры (0 — не упрощать)");

        log.info("Track matching settings updated: enabled={} profile={} radius={} tolerance={}",
                enabled, profile, radius, tolerance);

        TrackMatchingSettingsDto saved = new TrackMatchingSettingsDto();
        saved.setEnabled(enabled);
        saved.setProfile(profile);
        saved.setMaxRadiusM(radius);
        saved.setSimplifyToleranceM(tolerance);
        saved.setEngineConfigured(isEngineConfigured());
        return saved;
    }

    /** Описание настроек для аудита — без секретов (адреса движка сюда не попадают). */
    public Map<String, Object> describe(TrackMatchingSettingsDto dto) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("enabled", dto.getEnabled() != null && dto.getEnabled());
        details.put("profile", dto.getProfile());
        details.put("maxRadiusM", dto.getMaxRadiusM());
        details.put("simplifyToleranceM", dto.getSimplifyToleranceM());
        details.put("engineConfigured", dto.getEngineConfigured() != null && dto.getEngineConfigured());
        return details;
    }

    /** Профиль из БД с нормализацией: неизвестное значение трактуется как «авто». */
    private String readProfile() {
        return normalizeProfile(repository.findById(KEY_PROFILE)
                .map(AppSetting::getValue)
                .orElse(PROFILE_DRIVING));
    }

    /** Нормализация профиля: регистр и пробелы не должны ломать запрос к движку. */
    public static String normalizeProfile(String raw) {
        if (raw == null) return PROFILE_DRIVING;
        String value = raw.trim().toLowerCase();
        if (!PROFILES.contains(value)) return PROFILE_DRIVING;
        return value;
    }

    private static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    private boolean readBoolean(String key, boolean fallback) {
        return repository.findById(key)
                .map(AppSetting::getValue)
                .filter(v -> v != null && !v.isBlank())
                .map(v -> Boolean.parseBoolean(v.trim()))
                .orElse(fallback);
    }

    private int readInt(String key, int fallback, int min, int max) {
        try {
            return repository.findById(key)
                    .map(AppSetting::getValue)
                    .filter(v -> v != null && !v.isBlank())
                    .map(v -> Integer.parseInt(v.trim()))
                    .filter(v -> v >= min && v <= max)
                    .orElse(fallback);
        } catch (NumberFormatException ex) {
            // Битое значение в БД не должно ломать раздел — отдаём дефолт.
            log.warn("Invalid integer value for setting {}: fallback to {}", key, fallback);
            return fallback;
        }
    }

    private void save(String key, String value, String description) {
        AppSetting setting = repository.findById(key).orElseGet(() -> {
            AppSetting created = new AppSetting();
            created.setKey(key);
            return created;
        });
        setting.setValue(value);
        setting.setDescription(description);
        setting.setUpdatedAt(OffsetDateTime.now());
        repository.save(setting);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
