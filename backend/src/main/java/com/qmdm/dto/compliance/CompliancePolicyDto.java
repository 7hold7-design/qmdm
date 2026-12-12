package com.qmdm.dto.compliance;

import lombok.Data;

/**
 * Политика соответствия устройства (часть конфигурации).
 *
 * <p>Оценивается на СУЩЕСТВУЮЩИХ данных парка (API level, detailed info, last_seen) —
 * без изменения Android-клиента. Логика — {@code ComplianceEvaluator}.
 *
 * <p>Все поля опциональны: незаданное требование не проверяется. Пустая политика
 * (нет ни одного включённого требования) означает «нарушений не бывает» — оценка
 * вернёт {@code OK}, а не {@code UNKNOWN}.
 */
@Data
public class CompliancePolicyDto {

    /** Включена ли оценка (иначе статус устройства сбрасывается в {@code null}). */
    private Boolean enabled;

    /** Минимальный Android API level; ниже — нарушение {@code MIN_API_LEVEL}. */
    private Integer minApiLevel;

    /** Требовать включённый GPS — иначе {@code GPS_DISABLED}. */
    private Boolean requireGps;

    /** Требовать включённый Wi-Fi — иначе {@code WIFI_DISABLED}. */
    private Boolean requireWifi;

    /** Запрещать включённый Bluetooth — иначе {@code BLUETOOTH_ENABLED}. */
    private Boolean forbidBluetooth;

    /**
     * Запрещать USB-накопители. Требование выполнимо только тогда, когда конфигурация
     * реально блокирует USB ({@code usb_storage = true} — «Блокировка USB диска»);
     * иначе {@code USB_STORAGE_ENABLED}.
     */
    private Boolean forbidUsbStorage;

    /** Минимальный заряд батареи (%); ниже — {@code LOW_BATTERY}. */
    private Integer minBatteryLevel;

    /** Через сколько часов без связи устройство считается нарушителем — {@code STALE}. */
    private Integer maxStaleHours;

    // ================= Политики безопасности (G9) =================
    // Оцениваются на данных отчёта устройства (devices.security_*).

    /** Требовать шифрование хранилища — иначе {@code ENCRYPTION_DISABLED}. */
    private Boolean requireEncryption;

    /** Требовать активный always-on VPN — иначе {@code VPN_NOT_ACTIVE}. */
    private Boolean requireVpn;

    /**
     * Требовать включённый accessibility-сервис MDM (P3) — иначе {@code MONITORING_INACTIVE}.
     *
     * <p>Требование не задаётся отдельным тумблером: оно выводится из «запрета запуска приложений
     * вне списка» ({@code blockUnlistedApps}), потому что именно этот режим (контроль
     * foreground-приложения и «снимок экрана») опирается на accessibility-сервис. Сервис выключен —
     * политика есть, а контроля нет (слепая зона).
     */
    private Boolean requireMonitoring;
}
