package com.qmdm.dto;

import com.qmdm.mapper.DeviceMapper;
import com.qmdm.model.Device;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.Map;

@Data
public class DeviceDTO {
    private String id;
    private String deviceId;
    private String name;
    private String model;
    private String manufacturer;
    private String androidVersion;
    private Integer apiLevel;
    private Device.DeviceStatus status;
    private LocalDateTime lastSeen;
    private LocalDateTime enrolledAt;
    private String groupId;
    private Map<String, String> properties;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String configurationId;
    private String info;
    private String detailedInfo;
    private Boolean locked;
    /** Индивидуальная причина блокировки устройства (приоритет над конфигурацией). */
    private String lockMessage;

    /**
     * Привязка устройства к ICCID (V55): полный ICCID или префикс (совпадение по «равно или
     * начинается с»), несколько значений через запятую. {@code null}/пусто — привязки нет.
     * Устройство при несовпадении с текущей SIM блокирует экран.
     */
    private String boundIccid;

    // ================= Режим «Потеряно» (анти-кража, миграция V66) =================
    // Per-device: устройство заблокировано, показывает контакты для возврата и форсирует слежение.
    // Панель показывает бейдж «Потеряно» в списке; карточка устройства управляет режимом (LM1–LM3).

    /** Включён ли режим «Потеряно» ({@code null}/false — не активен). */
    private Boolean lostMode;

    /** Сообщение на экране потери (показывается пользователю устройства). */
    private String lostMessage;

    /** Телефон для возврата устройства. */
    private String lostContactPhone;

    /** E-mail для возврата устройства. */
    private String lostContactEmail;

    /** Когда режим включён ({@code null} — не активен). */
    private LocalDateTime lostActivatedAt;

    /** Логин администратора, включившего режим. */
    private String lostActivatedBy;

    // ================= Результат оценки соответствия (B1.1, миграция V26) =================
    // Денормализация: фильтр/сортировка списка устройств не требует пересчёта.

    /** {@code OK} | {@code VIOLATION} | {@code UNKNOWN}; {@code null} — политика не применяется. */
    private String complianceStatus;

    /** Коды нарушений через запятую (например, {@code MIN_API_LEVEL,GPS_DISABLED}). */
    private String complianceViolations;

    /** Когда выполнялась последняя оценка соответствия. */
    private LocalDateTime complianceCheckedAt;

    // ================= Состояние безопасности (G9, миграция V32) =================

    /** Статус шифрования из отчёта устройства (ENCRYPTED/UNENCRYPTED/UNKNOWN). */
    private String securityEncryptionStatus;

    /** Активен ли always-on VPN на устройстве. */
    private Boolean securityVpnActive;

    /** Сколько CA-сертификатов установлено (из отчёта). */
    private Integer securityCaCount;

    /**
     * Обнаружен ли root / незащищённая сборка ОС (отчёт G9, миграция V45).
     * {@code null} — отчёта с этим полем не было (старый APK).
     */
    private Boolean securityRooted;

    /**
     * Включён ли второй фактор (TOTP) на устройстве — информационно (V49).
     * {@code null} — устройство это поле не сообщало (старый APK): в панели «нет данных»,
     * а не «выключено». Секрет и коды на сервер не передаются.
     */
    private Boolean securityTotpEnabled;

    /**
     * Состояние accessibility-сервиса MDM, сообщённое устройством (P3,
     * {@code plan-monitoring-inactive.md}). {@code null} — не сообщено (старый APK).
     */
    private Boolean securityAccessibilityEnabled;

    /**
     * Может ли устройство включить accessibility-сервис само ({@code WRITE_SECURE_SETTINGS}).
     * {@code false} — включить нельзя: мониторинг остаётся слепым (нужен доступ к устройству).
     */
    private Boolean securityAccessibilityCanEnable;

    /** Когда получен последний отчёт о безопасности. */
    private LocalDateTime securityReportedAt;

    /**
     * Обратная совместимость: делегирует в {@link DeviceMapper} (MapStruct).
     * Компилятор генерирует реализацию маппинга — имена полей сверяются на этапе сборки.
     */
    public static DeviceDTO fromEntity(Device device) {
        return DeviceMapper.INSTANCE.toDto(device);
    }
}
