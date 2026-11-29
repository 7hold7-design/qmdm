package com.qmdm.service.remote;

import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Несекретные эксплуатационные параметры сессий удалённого управления (G10).
 *
 * <p>Значения хранятся в {@code app_settings} (миграция V29), поэтому меняются из раздела
 * «Настройки» без пересборки образа — тот же приём, что для карты (V24) и артефактов (V28).
 *
 * <p><b>Почему параметры на сервере, а не «пожелания» панели.</b> Частота кадров ограничена
 * не вкусом, а платформой: {@code takeScreenshot} отклоняет слишком частые вызовы (замер:
 * без паузы проходит 1 кадр из 10). Если бы частоту задавал клиент, администратор мог бы
 * «выкрутить» её и получить не плавную картинку, а поток отказов. Поэтому сервер задаёт
 * значения, а запрос может их только <b>сузить</b>.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RemoteSessionSettingsService {

    /** Максимальная длительность сессии (секунды). */
    public static final String KEY_TTL_SECONDS = "remote.session.ttl.seconds";

    /** Частота кадров (кадров/с). */
    public static final String KEY_FPS = "remote.session.fps";

    /** Максимальная ширина кадра (px). Legacy-ключ: сохранён для обратной совместимости. */
    public static final String KEY_MAX_WIDTH = "remote.session.max.width";

    /**
     * Максимальная <b>длинная сторона</b> кадра (px) — исправление техдолга №38.
     *
     * <p>Отдельный ключ, а не переиспользование {@link #KEY_MAX_WIDTH}: смысл значения другой
     * (площадь кадра, а не ширина). При отсутствии ключа берётся legacy-значение — так
     * существующие контуры получают исправленное поведение без ручной правки настроек.
     */
    public static final String KEY_MAX_LONG_SIDE = "remote.session.max.long.side";

    /** Срок хранения записей о сессиях (дни). */
    public static final String KEY_RETENTION_DAYS = "remote.session.retention.days";

    /** Дефолт TTL: 10 минут. Достаточно, чтобы разобраться, и мало, чтобы «забыть» сессию. */
    static final int DEFAULT_TTL_SECONDS = 600;

    /** Дефолт fps — по замеру платформенного rate-limit (см. {@link RemoteControlPolicy}). */
    static final int DEFAULT_FPS = 3;

    /** Дефолт ширины кадра: 854 ≈ 480p, кадр ~25–37 КБ (замер на RF8N90KMN9J). */
    static final int DEFAULT_MAX_WIDTH = 854;

    /** Дефолт хранения записей: 30 дней — это журнал доступа к экрану, его не «чистят» рано. */
    static final int DEFAULT_RETENTION_DAYS = 30;

    private final AppSettingRepository repository;

    /** TTL сессии в секундах (с клампом в пределах политики). */
    @Transactional(readOnly = true)
    public int getTtlSeconds() {
        return readInt(KEY_TTL_SECONDS, DEFAULT_TTL_SECONDS,
                RemoteControlPolicy.MIN_TTL_SECONDS, RemoteControlPolicy.MAX_TTL_SECONDS);
    }

    /** Частота кадров (с клампом в пределах политики). */
    @Transactional(readOnly = true)
    public int getFps() {
        return readInt(KEY_FPS, DEFAULT_FPS,
                RemoteControlPolicy.MIN_FPS, RemoteControlPolicy.MAX_FPS);
    }

    /** Максимальная ширина кадра (с клампом в пределах политики). Legacy-ключ. */
    @Transactional(readOnly = true)
    public int getMaxWidth() {
        return readInt(KEY_MAX_WIDTH, DEFAULT_MAX_WIDTH,
                RemoteControlPolicy.MIN_FRAME_WIDTH, RemoteControlPolicy.MAX_FRAME_WIDTH);
    }

    /**
     * Максимальная <b>длинная сторона</b> кадра (с клампом в пределах политики).
     *
     * <p><b>Fallback на legacy-значение — осознанный.</b> Если ключ {@code …max.long.side}
     * не задан (существующий контур после обновления), берём {@code …max.width}: смысл
     * остаётся «854 пикселей по большей стороне», поэтому поведение исправляется без правки
     * настроек, но ни один администраторский выбор не «теряется».
     */
    @Transactional(readOnly = true)
    public int getMaxLongSide() {
        return readInt(KEY_MAX_LONG_SIDE, getMaxWidth(),
                RemoteControlPolicy.MIN_FRAME_LONG_SIDE, RemoteControlPolicy.MAX_FRAME_LONG_SIDE);
    }

    /** Срок хранения записей о сессиях (дни); 0 — не удалять. */
    @Transactional(readOnly = true)
    public int getRetentionDays() {
        return readInt(KEY_RETENTION_DAYS, DEFAULT_RETENTION_DAYS, 0, 3650);
    }

    /** Параметры в виде карты (для настроек/аудита; секретов не содержит). */
    @Transactional(readOnly = true)
    public Map<String, Object> current() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("ttlSeconds", getTtlSeconds());
        map.put("fps", getFps());
        map.put("maxWidth", getMaxWidth());
        map.put("maxLongSide", getMaxLongSide());
        map.put("retentionDays", getRetentionDays());
        return map;
    }

    /** Чтение int с клампом: битое значение в БД не должно ломать сессии. */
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
}
