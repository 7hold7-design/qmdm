package com.qmdm.mapper;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Хелперы для {@code @Mapping(expression = "java(...)")} в MapStruct-мапперах.
 *
 * <p>Нормализация {@code Boolean}-обёрток в примитивы вынесена сюда, чтобы
 * {@code @Mapper}-интерфейсы оставались декларативными, а правила нормализации
 * (унаследованные от прежнего ручного кода) были собраны в одном месте.
 */
public final class MapperSupport {

    private MapperSupport() {
        // утилитный класс
    }

    /**
     * Wi-Fi для устройства с учётом правила «гасить Wi-Fi при активном APN и роуминге» (V61).
     *
     * <p>Флаг {@code turnOffWifiWithApn} на устройство не передаётся: решение принимает сервер,
     * а гасит Wi-Fi существующий контур {@code config.wifi} (клиент: {@code StatusControlService}).
     * {@code null} у флагов означает «выключено» — поведение уже развёрнутых конфигураций не меняется.
     * Если правило не сработало, возвращается значение как задано (в т.ч. {@code null} = «не управлять»).
     */
    public static Boolean effectiveWifi(Boolean configuredWifi, Boolean apnOverrideEnabled,
                                        Boolean allowDataRoaming, Boolean turnOffWifiWithApn) {
        boolean turnOff = Boolean.TRUE.equals(turnOffWifiWithApn)
                && Boolean.TRUE.equals(apnOverrideEnabled)
                && Boolean.TRUE.equals(allowDataRoaming);
        return turnOff ? Boolean.FALSE : configuredWifi;
    }

    /** {@code Boolean} → {@code boolean}: {@code null} трактуется как {@code false}. */
    public static boolean boolOrFalse(Boolean value) {
        return value != null && value;
    }

    /**
     * Boolean -> boolean: {@code null} трактуется как {@code true}.
     *
     * <p>Для «разрешающих» политик (например, kill-switch второго фактора TOTP, миграция V46):
     * отсутствие значения не должно молча выключать функцию у уже развёрнутых конфигураций.
     */
    public static boolean boolOrTrue(Boolean value) {
        return value == null || value;
    }

    /** {@code Integer} → {@code int}: {@code null} трактуется как {@code 0}. */
    public static int intOrZero(Integer value) {
        return value != null ? value : 0;
    }

    /**
     * Размер иконки по умолчанию, если в конфигурации не задан.
     * Значение {@code "140"} сохранено как в прежнем ручном коде (обратная совместимость).
     */
    public static String iconSizeOrDefault(String value) {
        return value != null ? value : "140";
    }

    /** epoch millis → {@link OffsetDateTime} (UTC); при {@code ts <= 0} — текущий момент. */
    public static OffsetDateTime toOffsetDateTime(long ts) {
        return ts > 0
                ? OffsetDateTime.ofInstant(Instant.ofEpochMilli(ts), ZoneOffset.UTC)
                : OffsetDateTime.now(ZoneOffset.UTC);
    }

    /** {@link java.time.LocalDateTime} → epoch seconds (UTC), либо {@code null}. */
    public static Long toEpochSeconds(java.time.LocalDateTime dateTime) {
        return dateTime != null ? dateTime.toEpochSecond(ZoneOffset.UTC) : null;
    }
}
