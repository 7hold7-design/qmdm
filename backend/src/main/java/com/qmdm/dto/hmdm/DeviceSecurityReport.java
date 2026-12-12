package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;

/**
 * Отчёт устройства о состоянии безопасности (G9, контур {@code /rest/**}).
 *
 * <p>Устройство сообщает, что реально применилось: статус шифрования, активность VPN,
 * число установленных CA. На этих данных строится compliance (коды
 * {@code ENCRYPTION_DISABLED}, {@code VPN_NOT_ACTIVE}, {@code CERT_MISSING}).
 *
 * <p><b>Секретов не содержит:</b> ни приватных ключей, ни паролей, ни профиля VPN —
 * только состояние и счётчики. Недоверенный ввод: значения приводятся к допустимым
 * сервером (см. {@code DeviceSecurityService}).
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DeviceSecurityReport {

    /** Статус шифрования: {@code ENCRYPTED}/{@code UNENCRYPTED}/{@code UNKNOWN}/... */
    private String encryptionStatus;

    /** Активен ли always-on VPN на устройстве. */
    private Boolean vpnActive;

    /** Пакет активного VPN (может отсутствовать). */
    private String vpnPackage;

    /** Сколько CA-сертификатов установлено. */
    private Integer caCount;

    /** Хеши (SHA-256) установленных CA — для сверки с привязанными к конфигурации. */
    private List<String> installedCaSha256;

    /**
     * MAC фактически сопряжённых Bluetooth-устройств (Bluetooth allowlist, V43).
     * Сравнивается с allowlist конфигурации → compliance {@code BLUETOOTH_UNEXPECTED_DEVICE}.
     * Формат — {@code AA:BB:CC:DD:EE:FF}; недоверенный ввод, нормализуется {@code DeviceSecurityService}.
     */
    private List<String> bondedBluetoothDevices;

    /**
     * Обнаружен ли root / незащищённая сборка ОС (compliance {@code DEVICE_ROOTED}).
     * {@code null} — клиент поле не отправляет (старые версии): нарушение не фиксируется.
     */
    private Boolean rooted;

    /**
     * Включён ли второй фактор (TOTP) на устройстве — информационный факт (V49).
     * Необязательное поле отчёта: старое APK его не присылает (остаётся «нет данных»).
     * Секрет и коды восстановления на сервер **не** передаются (ADR-015 §3a.1).
     */
    private Boolean totpEnabled;

    /**
     * Фактическое состояние accessibility-сервиса MDM (P3, {@code plan-monitoring-inactive.md}).
     * {@code null} — не сообщено (старый APK): «нет данных» ≠ «выключено».
     */
    private Boolean accessibilityEnabled;

    /**
     * Может ли клиент включить сервис сам ({@code WRITE_SECURE_SETTINGS}).
     * {@code false} — неустранимая слепая зона мониторинга.
     */
    private Boolean accessibilityCanEnable;
}
