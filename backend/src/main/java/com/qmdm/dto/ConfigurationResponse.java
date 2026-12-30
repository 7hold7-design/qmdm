package com.qmdm.dto;

import com.qmdm.dto.certificate.CertificateDto;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.ArrayList;

@Data
public class ConfigurationResponse {
    private String id;
    private String name;
    private String description;
    private String backgroundColor;
    private String textColor;
    private String backgroundImageUrl;
    private String lockScreenImageUrl;
    private String wallpaperChangeMode;
    private String password;
    private String phone;
    private String imei;
    private String iconSize;
    private String title;
    private Boolean displayStatus;
    private Boolean gps;
    private Boolean bluetooth;
    private Boolean wifi;
    private Boolean mobileData;
    private Boolean kioskMode;
    private String mainApp;
    private Boolean lockStatusBar;
    private Integer systemUpdateType;
    private String systemUpdateFrom;
    private String systemUpdateTo;
    private Boolean scheduleAppUpdate;
    private String appUpdateFrom;
    private String appUpdateTo;
    private String downloadUpdates;
    private Boolean factoryReset;
    private Boolean reboot;
    private Boolean lock;
    private String lockMessage;
    private String passwordReset;
    private String pushOptions;
    private Integer keepaliveTime;
    private String requestUpdates;
    private Boolean disableLocation;
    private String appPermissions;
    private Boolean usbStorage;
    private Boolean autoBrightness;
    private Integer brightness;
    private Boolean manageTimeout;
    private Integer timeout;
    private Boolean lockVolume;
    private Boolean manageVolume;
    private Integer volume;
    private String passwordMode;
    private String timeZone;
    private String allowedClasses;
    private Integer orientation;
    private Boolean kioskHome;
    private Boolean kioskRecents;
    private Boolean kioskNotifications;
    private Boolean kioskSystemInfo;
    private Boolean kioskKeyguard;
    private Boolean kioskLockButtons;
    private Boolean kioskScreenOn;
    private String restrictions;
    /** Ограничения экрана блокировки (V60): CSV имён каталога KeyguardFeatureCatalog. */
    private String keyguardDisabledFeatures;
    // Bluetooth allowlist (V43): строки "<метка>|<MAC>" + флаг режима.
    private String bluetoothAllowedDevices;
    private Boolean bluetoothEnforceAllowlist;
    private String custom1;
    private String custom2;
    private String custom3;
    private Boolean runDefaultLauncher;
    private String newServerUrl;
    private Boolean lockSafeSettings;
    private Boolean permissive;
    /** Запрет запуска приложений вне списка конфигурации (V40). */
    private Boolean blockUnlistedApps;
    /** Отключение скрытых приложений (V59): true — приложения с отметкой «скрыть» приостановлены. */
    private Boolean suspendHiddenApps;
    /** Удаление приложений вне списка (V65): true — удалять приложения, которых нет в конфигурации. */
    private Boolean uninstallUnlistedApps;
    /** Разрешить второй фактор (TOTP) админ-доступа клиента (V46). */
    private Boolean adminTotpAllowed;
    private Boolean kioskExit;
    private Boolean disableScreenshots;
    private Boolean autostartForeground;
    private Boolean showWifi;
    private String appName;
    private String vendor;
    /** Название организации (Device Owner, setOrganizationName; V62). */
    private String organizationName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Boolean useDefaultDesign;
    // Wi-Fi для QR-кода развертывания
    private String wifiSsid;
    private String wifiPassword;
    private String wifiSecurity;

    private Boolean detailedInfoEnabled;
    private Integer detailedInfoIntervalMins;
    private Integer detailedInfoRetentionDays;

    /**
     * Срок хранения удалённых логов (дни). {@code 0} — не удалять автоматически.
     * Политика ротации телеметрии {@code device_log} (миграция V25).
     */
    private Integer logRetentionDays;

    // ================= Compliance-политики (B1.1, миграция V26) =================

    /** Включена ли оценка соответствия для устройств этой конфигурации. */
    private Boolean complianceEnabled;

    /** Минимальный Android API level (ниже — нарушение). */
    private Integer complianceMinApiLevel;

    /** Требовать включённый GPS. */
    private Boolean complianceRequireGps;

    /** Требовать включённый Wi-Fi. */
    private Boolean complianceRequireWifi;

    /** Запрещать включённый Bluetooth. */
    private Boolean complianceForbidBluetooth;

    /** Запрещать USB-накопители. */
    private Boolean complianceForbidUsbStorage;

    /** Минимальный заряд батареи (%). */
    private Integer complianceMinBatteryLevel;

    /** Через сколько часов без связи считать устройство нарушителем. */
    private Integer complianceMaxStaleHours;

    // ================= Политики безопасности (G9, миграция V32) =================

    /** Требовать шифрование хранилища. */
    private Boolean requireEncryption;
    /** Минимальная длина пароля/PIN. */
    private Integer passwordMinLength;
    /** Срок действия пароля в днях. */
    private Integer passwordExpirationDays;
    /** Тайм-аут блокировки экрана в секундах. */
    private Integer keyguardTimeoutSecs;
    /** Включён ли always-on VPN. */
    private Boolean vpnEnabled;
    /** PackageId VPN-приложения. */
    private String vpnPackage;
    /** Всегда держать VPN включённым. */
    private Boolean vpnAlwaysOn;
    /** VPN lockdown (опасно — риск потери связи). */
    private Boolean vpnLockdown;
    /** Привязанные CA-сертификаты (метаданные; PEM устройству отдаёт контур /rest). */
    private List<CertificateDto> certificates;

    // ================= Настройка APN (миграция V39) =================

    /** Применять APN как override APN на устройстве (Device Owner, API 28+). */
    private Boolean apnOverrideEnabled;

    /** Передача данных в роуминге (V61). */
    private Boolean allowDataRoaming;

    /** Гасить Wi-Fi при активных APN и роуминге (V61). */
    private Boolean turnOffWifiWithApn;

    /** Точки доступа конфигурации (пароль — учётные данные, в логи не пишется). */
    private List<ConfigurationApnResponse> apnSettings = new ArrayList<>();

private List<ApplicationInfo> applications = new ArrayList<>();
private List<ConfigurationApplicationSettingResponse> applicationSettings = new ArrayList<>();
private List<ConfigurationFileResponse> files = new ArrayList<>();
private List<ConfigurationActionResponse> actions = new ArrayList<>();
private List<LoggingRuleResponse> loggingRules = new ArrayList<>();
}
