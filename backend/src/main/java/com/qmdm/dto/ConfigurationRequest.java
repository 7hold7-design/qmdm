package com.qmdm.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.Map;
import java.util.ArrayList;

@Data
public class ConfigurationRequest {
    private String id; // для обновления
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
    /**
     * Пакет приложения, запускаемого в режиме киоска (main_app).
     * Формат packageId обязателен: без него киоск на устройстве не запустится.
     */
    @Size(max = 255, message = "mainApp: не более 255 символов")
    @Pattern(regexp = "^$|^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$",
            message = "mainApp: ожидается packageId вида com.example.app")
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

    // ================= Bluetooth allowlist (миграция V43) =================
    /**
     * Разрешённые Bluetooth-устройства: строки {@code <метка>|<MAC>} (одна на строку).
     * Нормализуется на сервере (формат MAC, дедупликация, лимит).
     */
    @Size(max = 8192, message = "bluetoothAllowedDevices: не более 8192 символов")
    private String bluetoothAllowedDevices;

    /** Включён ли режим allowlist (запрет сопряжения с чужими устройствами). */
    private Boolean bluetoothEnforceAllowlist;

    private String custom1;
    private String custom2;
    private String custom3;
    private Boolean runDefaultLauncher;
    private String newServerUrl;
    private Boolean lockSafeSettings;
    private Boolean permissive;
    /** Запрет запуска приложений вне списка конфигурации (V40); по умолчанию выключено. */
    private Boolean blockUnlistedApps;
    /** Отключение скрытых приложений (V59): true — приостанавливать приложения с отметкой «скрыть». */
    private Boolean suspendHiddenApps;
    /**
     * Удаление приложений вне списка (V65): true — удалять приложения, которых нет в конфигурации
     * (при смене конфигурации и при ручной установке сторонних приложений). По умолчанию выключено.
     */
    private Boolean uninstallUnlistedApps;
    /** Разрешить второй фактор (TOTP) админ-доступа клиента (V46); по умолчанию разрешено. */
    private Boolean adminTotpAllowed;
    private Boolean kioskExit;
    private Boolean disableScreenshots;
    private Boolean autostartForeground;
    private Boolean showWifi;
    private String appName;
    private String vendor;
    /** Название организации (Device Owner, setOrganizationName; V62). Пусто — не задавать. */
    @Size(max = 255, message = "organizationName: не более 255 символов")
    private String organizationName;
    private Boolean useDefaultDesign;
    // Wi-Fi для QR-кода развертывания
    private String wifiSsid;
    private String wifiPassword;
    private String wifiSecurity;
    // ================= Настройка APN (миграция V39) =================
    // Список точек доступа (полная замена). Пароль APN — учётные данные (не логируется);
    // в UI тумблер выключен по умолчанию: неверный APN может оборвать мобильную связь.

    /** Применять APN как override APN на устройстве (Device Owner, API 28+). */
    private Boolean apnOverrideEnabled;

    /** Передача данных в роуминге (V61): применяется клиентом через Device Owner. */
    private Boolean allowDataRoaming;

    /**
     * Гасить Wi-Fi, когда активны APN и роуминг (V61). Производное решение принимает сервер:
     * {@code ServerConfig.wifi = false}, если флаг включён и включены APN и роуминг.
     */
    private Boolean turnOffWifiWithApn;

    /** Точки доступа конфигурации (полная замена при сохранении). */
    @Valid
    @Size(max = 20, message = "apnSettings: не более 20 точек доступа")
    private List<ConfigurationApnRequest> apnSettings;

    // Связанные сущности
    
    private List<ConfigurationApplicationRequest> applications;
    private List<ConfigurationApplicationSettingRequest> applicationSettings;
    private List<ConfigurationFileRequest> files;
    private List<ConfigurationActionRequest> actions;
    
   private Boolean detailedInfoEnabled;
   private Integer detailedInfoIntervalMins;
   private Integer detailedInfoRetentionDays;

   /**
    * Срок хранения удалённых логов (дни). {@code 0} — не удалять автоматически.
    * Пустое значение трактуется как 30 (дефолт политики ротации телеметрии, миграция V25).
    */
   private Integer logRetentionDays;

   // ================= Compliance-политики (B1.1, миграция V26) =================
   // Оценка соответствия на СУЩЕСТВУЮЩИХ данных парка (API level, detailed info,
   // last_seen) — без изменения Android-клиента.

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
   // Шифрование/пароль/VPN. Секретов в контракте нет: приватные ключи и профиль VPN
   // панель не передаёт (04-security-mdm.md §1, §4).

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

   /** VPN lockdown (опасно — риск потери связи с устройством). */
   private Boolean vpnLockdown;

   /** Привязка CA-сертификатов к конфигурации (по id реестра managed_certificates). */
   private List<Long> certificateIds;

   private List<LoggingRuleRequest> loggingRules;
}
