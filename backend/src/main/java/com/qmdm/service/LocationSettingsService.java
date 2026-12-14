package com.qmdm.service;

import com.qmdm.dto.hmdm.ServerConfig;
import com.qmdm.dto.settings.LocationSettingsDto;
import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Настройки геолокации/трека (раздел «Настройки → Геолокация и трек»).
 *
 * <p>Источник — {@code app_settings}: значения меняются из панели без пересборки. Используются:
 * <ul>
 *   <li>{@link #getMaxPlausibleSpeedMps()} — серверный скоростной фильтр трека
 *       ({@code LocationService});</li>
 *   <li>{@link #getMaxAccuracyM()} — порог точности для клиента (уходит устройству в
 *       {@code ServerConfig.maxLocationAccuracyM}).</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocationSettingsService {

    /** Порог «нереальной» средней скорости трека, м/с (0 — фильтр отключён). */
    public static final String KEY_MAX_PLAUSIBLE_SPEED_MPS = "locations.max.plausible.speed.mps";
    /** Порог отброса одиночных «выбросов» трека, метры (0 — фильтр отключён). */
    public static final String KEY_TRACK_SPIKE_MIN_DEVIATION_M = "locations.track.spike.min.deviation.m";
    /** Порог робастного фильтра выбросов по локальной медианной базе, метры (0 — фильтр отключён). */
    public static final String KEY_TRACK_MEDIAN_OUTLIER_M = "locations.track.median.outlier.m";
    /** Порог точности фикса на устройстве, метры (0 — не фильтровать). */
    public static final String KEY_MAX_ACCURACY_M = "locations.max.accuracy.m";
    /** Интервал запроса фиксов на устройстве, секунды. */
    public static final String KEY_LOCATION_INTERVAL_SEC = "locations.interval.sec";
    /** Минимальное смещение между фиксами на устройстве, метры (0 — без ограничения). */
    public static final String KEY_LOCATION_MIN_DISTANCE_M = "locations.min.distance.m";
    /** Только GPS-провайдер на устройстве (без сетевого/Wi-Fi). */
    public static final String KEY_GPS_ONLY = "locations.gps.only";
    /** Порог точности фикса для отображения трека (на сервере), метры (0 — фильтр отключён). */
    public static final String KEY_TRACK_MAX_ACCURACY_M = "locations.track.max.accuracy.m";

    /** Заморозка позиции при покое на устройстве (акселерометр). */
    public static final String KEY_FREEZE_WHEN_STILL = "locations.freeze.when.still";
    /** Секунды подтверждения покоя перед заморозкой. */
    public static final String KEY_STILLNESS_SECONDS = "locations.stillness.seconds";
    /** Уровень α–β сглаживания трека (представление), 0 — выключено. */
    public static final String KEY_TRACK_SMOOTH_LEVEL = "locations.track.smooth.level";

    static final int DEFAULT_MAX_PLAUSIBLE_SPEED_MPS = 55;
    static final int MAX_PLAUSIBLE_SPEED_LIMIT = 300;
    static final int DEFAULT_TRACK_SPIKE_MIN_DEVIATION_M = 150;
    static final int TRACK_SPIKE_MIN_DEVIATION_LIMIT = 5_000;
    static final int DEFAULT_TRACK_MEDIAN_OUTLIER_M = 300;
    static final int TRACK_MEDIAN_OUTLIER_LIMIT = 5_000;
    static final int DEFAULT_MAX_ACCURACY_M = 100;
    static final int MAX_ACCURACY_LIMIT = 10_000;
    static final int DEFAULT_LOCATION_INTERVAL_SEC = 60;
    static final int MIN_LOCATION_INTERVAL_SEC = 5;
    static final int MAX_LOCATION_INTERVAL_SEC = 600;
    static final int DEFAULT_LOCATION_MIN_DISTANCE_M = 0;
    static final int MAX_LOCATION_MIN_DISTANCE_M = 1_000;
    static final int DEFAULT_TRACK_MAX_ACCURACY_M = 0;
    static final int TRACK_MAX_ACCURACY_LIMIT = 1_000;
    static final int DEFAULT_STILLNESS_SECONDS = 60;
    static final int MIN_STILLNESS_SECONDS = 10;
    static final int MAX_STILLNESS_SECONDS = 600;
    static final int DEFAULT_TRACK_SMOOTH_LEVEL = 0;
    static final int MAX_TRACK_SMOOTH_LEVEL = 3;

    private final AppSettingRepository repository;

    @Transactional(readOnly = true)
    public LocationSettingsDto getSettings() {
        LocationSettingsDto dto = new LocationSettingsDto();
        dto.setMaxPlausibleSpeedMps(getMaxPlausibleSpeedMps());
        dto.setMaxAccuracyM(getMaxAccuracyM());
        dto.setLocationIntervalSec(getLocationIntervalSec());
        dto.setLocationMinDistanceM(getLocationMinDistanceM());
        dto.setGpsOnly(isGpsOnly());
        dto.setTrackSpikeMinDeviationM(getTrackSpikeMinDeviationM());
        dto.setTrackMedianOutlierM(getTrackMedianOutlierM());
        dto.setTrackMaxAccuracyM(getTrackMaxAccuracyM());
        dto.setLocationFreezeWhenStill(isFreezeWhenStill());
        dto.setLocationStillnessSeconds(getStillnessSeconds());
        dto.setTrackSmoothLevel(getTrackSmoothLevel());
        return dto;
    }

    /** Порог скорости трека, м/с ({@code 0} — фильтр отключён). */
    @Transactional(readOnly = true)
    public int getMaxPlausibleSpeedMps() {
        return readInt(KEY_MAX_PLAUSIBLE_SPEED_MPS, DEFAULT_MAX_PLAUSIBLE_SPEED_MPS, 0, MAX_PLAUSIBLE_SPEED_LIMIT);
    }

    /** Порог точности фикса для устройства, метры ({@code 0} — не фильтровать). */
    @Transactional(readOnly = true)
    public int getMaxAccuracyM() {
        return readInt(KEY_MAX_ACCURACY_M, DEFAULT_MAX_ACCURACY_M, 0, MAX_ACCURACY_LIMIT);
    }

    /** Порог отброса одиночных «выбросов» трека, метры ({@code 0} — фильтр отключён). */
    @Transactional(readOnly = true)
    public int getTrackSpikeMinDeviationM() {
        return readInt(KEY_TRACK_SPIKE_MIN_DEVIATION_M, DEFAULT_TRACK_SPIKE_MIN_DEVIATION_M,
                0, TRACK_SPIKE_MIN_DEVIATION_LIMIT);
    }

    /** Порог робастного фильтра выбросов (локальная медианная база), метры ({@code 0} — отключён). */
    @Transactional(readOnly = true)
    public int getTrackMedianOutlierM() {
        return readInt(KEY_TRACK_MEDIAN_OUTLIER_M, DEFAULT_TRACK_MEDIAN_OUTLIER_M,
                0, TRACK_MEDIAN_OUTLIER_LIMIT);
    }

    /** Порог точности фикса для отображения трека (на сервере), метры ({@code 0} — отключён). */
    @Transactional(readOnly = true)
    public int getTrackMaxAccuracyM() {
        return readInt(KEY_TRACK_MAX_ACCURACY_M, DEFAULT_TRACK_MAX_ACCURACY_M,
                0, TRACK_MAX_ACCURACY_LIMIT);
    }

    /** Заморозка позиции при покое на устройстве (включена по умолчанию). */
    @Transactional(readOnly = true)
    public boolean isFreezeWhenStill() {
        return readBoolean(KEY_FREEZE_WHEN_STILL, true);
    }

    /** Секунды подтверждения покоя перед заморозкой. */
    @Transactional(readOnly = true)
    public int getStillnessSeconds() {
        return readInt(KEY_STILLNESS_SECONDS, DEFAULT_STILLNESS_SECONDS,
                MIN_STILLNESS_SECONDS, MAX_STILLNESS_SECONDS);
    }

    /** Уровень α–β сглаживания трека для отображения (0 — выключено). */
    @Transactional(readOnly = true)
    public int getTrackSmoothLevel() {
        return readInt(KEY_TRACK_SMOOTH_LEVEL, DEFAULT_TRACK_SMOOTH_LEVEL, 0, MAX_TRACK_SMOOTH_LEVEL);
    }

    /** Интервал запроса фиксов на устройстве, секунды. */
    @Transactional(readOnly = true)
    public int getLocationIntervalSec() {
        return readInt(KEY_LOCATION_INTERVAL_SEC, DEFAULT_LOCATION_INTERVAL_SEC,
                MIN_LOCATION_INTERVAL_SEC, MAX_LOCATION_INTERVAL_SEC);
    }

    /** Минимальное смещение между фиксами на устройстве, метры. */
    @Transactional(readOnly = true)
    public int getLocationMinDistanceM() {
        return readInt(KEY_LOCATION_MIN_DISTANCE_M, DEFAULT_LOCATION_MIN_DISTANCE_M,
                0, MAX_LOCATION_MIN_DISTANCE_M);
    }

    /** Использовать только GPS-провайдер (для устройств без интернета). */
    @Transactional(readOnly = true)
    public boolean isGpsOnly() {
        return readBoolean(KEY_GPS_ONLY, false);
    }

    /**
     * Переносит глобальные настройки геолокации в конфигурацию устройства.
     *
     * <p>Единственная точка: и сборка конфигурации для устройства ({@code DeviceService}), и
     * предпросмотр «Эффективные настройки» (профили) обязаны видеть один и тот же набор, иначе
     * в предпросмотре поля геолокации выглядели бы пустыми.
     */
    @Transactional(readOnly = true)
    public void applyTo(ServerConfig target) {
        if (target == null) {
            return;
        }
        target.setMaxLocationAccuracyM(getMaxAccuracyM());
        target.setLocationIntervalSec(getLocationIntervalSec());
        target.setLocationMinDistanceM(getLocationMinDistanceM());
        target.setGpsOnly(isGpsOnly());
        target.setLocationFreezeWhenStill(isFreezeWhenStill());
        target.setLocationStillnessSeconds(getStillnessSeconds());
    }

    @Transactional
    public LocationSettingsDto update(LocationSettingsDto request) {
        LocationSettingsDto current = getSettings();
        int speed = request.getMaxPlausibleSpeedMps() != null
                ? clamp(request.getMaxPlausibleSpeedMps(), 0, MAX_PLAUSIBLE_SPEED_LIMIT)
                : current.getMaxPlausibleSpeedMps();
        int spike = request.getTrackSpikeMinDeviationM() != null
                ? clamp(request.getTrackSpikeMinDeviationM(), 0, TRACK_SPIKE_MIN_DEVIATION_LIMIT)
                : current.getTrackSpikeMinDeviationM();
        int medianOutlier = request.getTrackMedianOutlierM() != null
                ? clamp(request.getTrackMedianOutlierM(), 0, TRACK_MEDIAN_OUTLIER_LIMIT)
                : current.getTrackMedianOutlierM();
        int trackMaxAccuracy = request.getTrackMaxAccuracyM() != null
                ? clamp(request.getTrackMaxAccuracyM(), 0, TRACK_MAX_ACCURACY_LIMIT)
                : current.getTrackMaxAccuracyM();
        int accuracy = request.getMaxAccuracyM() != null
                ? clamp(request.getMaxAccuracyM(), 0, MAX_ACCURACY_LIMIT)
                : current.getMaxAccuracyM();
        int interval = request.getLocationIntervalSec() != null
                ? clamp(request.getLocationIntervalSec(), MIN_LOCATION_INTERVAL_SEC, MAX_LOCATION_INTERVAL_SEC)
                : current.getLocationIntervalSec();
        int minDistance = request.getLocationMinDistanceM() != null
                ? clamp(request.getLocationMinDistanceM(), 0, MAX_LOCATION_MIN_DISTANCE_M)
                : current.getLocationMinDistanceM();
        boolean gpsOnly = request.getGpsOnly() != null ? request.getGpsOnly() : current.getGpsOnly();
        boolean freezeWhenStill = request.getLocationFreezeWhenStill() != null
                ? request.getLocationFreezeWhenStill() : current.getLocationFreezeWhenStill();
        int stillnessSeconds = request.getLocationStillnessSeconds() != null
                ? clamp(request.getLocationStillnessSeconds(), MIN_STILLNESS_SECONDS, MAX_STILLNESS_SECONDS)
                : current.getLocationStillnessSeconds();
        int trackSmoothLevel = request.getTrackSmoothLevel() != null
                ? clamp(request.getTrackSmoothLevel(), 0, MAX_TRACK_SMOOTH_LEVEL)
                : current.getTrackSmoothLevel();

        save(KEY_MAX_PLAUSIBLE_SPEED_MPS, String.valueOf(speed),
                "Порог нереальной скорости между точками трека, м/с (0 — фильтр отключён)");
        save(KEY_TRACK_SPIKE_MIN_DEVIATION_M, String.valueOf(spike),
                "Порог отброса одиночных выбросов трека, метры (0 — фильтр отключён)");
        save(KEY_TRACK_MEDIAN_OUTLIER_M, String.valueOf(medianOutlier),
                "Порог робастного фильтра выбросов трека (медианная база), метры (0 — фильтр отключён)");
        save(KEY_TRACK_MAX_ACCURACY_M, String.valueOf(trackMaxAccuracy),
                "Порог точности фикса для отображения трека, метры (0 — фильтр отключён)");
        save(KEY_MAX_ACCURACY_M, String.valueOf(accuracy),
                "Порог точности фикса на устройстве, метры (0 — не фильтровать)");
        save(KEY_LOCATION_INTERVAL_SEC, String.valueOf(interval),
                "Интервал запроса фиксов на устройстве, секунды");
        save(KEY_LOCATION_MIN_DISTANCE_M, String.valueOf(minDistance),
                "Минимальное смещение между фиксами на устройстве, метры (0 — без ограничения)");
        save(KEY_GPS_ONLY, String.valueOf(gpsOnly),
                "Только GPS-провайдер на устройстве (для киосков без интернета)");
        save(KEY_FREEZE_WHEN_STILL, String.valueOf(freezeWhenStill),
                "Заморозка позиции при покое на устройстве (акселерометр)");
        save(KEY_STILLNESS_SECONDS, String.valueOf(stillnessSeconds),
                "Секунды подтверждения покоя перед заморозкой");
        save(KEY_TRACK_SMOOTH_LEVEL, String.valueOf(trackSmoothLevel),
                "Уровень сглаживания трека для отображения (0 — выключено)");

        log.info("Location settings updated: speed={} spike={} median={} trackAccuracy={} accuracy={} interval={} minDistance={} gpsOnly={} freeze={} stillness={} smooth={}",
                speed, spike, medianOutlier, trackMaxAccuracy, accuracy, interval, minDistance, gpsOnly,
                freezeWhenStill, stillnessSeconds, trackSmoothLevel);

        LocationSettingsDto saved = new LocationSettingsDto();
        saved.setMaxPlausibleSpeedMps(speed);
        saved.setTrackSpikeMinDeviationM(spike);
        saved.setTrackMedianOutlierM(medianOutlier);
        saved.setTrackMaxAccuracyM(trackMaxAccuracy);
        saved.setMaxAccuracyM(accuracy);
        saved.setLocationIntervalSec(interval);
        saved.setLocationMinDistanceM(minDistance);
        saved.setGpsOnly(gpsOnly);
        saved.setLocationFreezeWhenStill(freezeWhenStill);
        saved.setLocationStillnessSeconds(stillnessSeconds);
        saved.setTrackSmoothLevel(trackSmoothLevel);
        return saved;
    }

    /** Описание настроек для аудита — без секретов. */
    public Map<String, Object> describe(LocationSettingsDto dto) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("maxPlausibleSpeedMps", dto.getMaxPlausibleSpeedMps());
        details.put("trackSpikeMinDeviationM", dto.getTrackSpikeMinDeviationM());
        details.put("trackMedianOutlierM", dto.getTrackMedianOutlierM());
        details.put("trackMaxAccuracyM", dto.getTrackMaxAccuracyM());
        details.put("maxAccuracyM", dto.getMaxAccuracyM());
        details.put("locationIntervalSec", dto.getLocationIntervalSec());
        details.put("locationMinDistanceM", dto.getLocationMinDistanceM());
        details.put("gpsOnly", dto.getGpsOnly());
        details.put("locationFreezeWhenStill", dto.getLocationFreezeWhenStill());
        details.put("locationStillnessSeconds", dto.getLocationStillnessSeconds());
        details.put("trackSmoothLevel", dto.getTrackSmoothLevel());
        return details;
    }

    private static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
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
            log.warn("Invalid integer value for setting {}: fallback to {}", key, fallback);
            return fallback;
        }
    }

    private boolean readBoolean(String key, boolean fallback) {
        return repository.findById(key)
                .map(AppSetting::getValue)
                .filter(v -> v != null && !v.isBlank())
                .map(v -> Boolean.parseBoolean(v.trim()))
                .orElse(fallback);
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
}
