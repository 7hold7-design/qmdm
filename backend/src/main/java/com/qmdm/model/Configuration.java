package com.qmdm.model;

import com.qmdm.model.Application;
import com.qmdm.model.ConfigurationApplication;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Entity
@Table(name = "configurations")
@Data
@NoArgsConstructor
public class Configuration {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    private String name;
    private String description;
    // Детальная информация (конфигурация) 
    

    // Визуальные настройки
    @Column(name = "background_color")
    private String backgroundColor;

    @Column(name = "text_color")
    private String textColor;

    @Column(name = "background_image_url")
    private String backgroundImageUrl;

    // Заставка (экран блокировки)
    @Column(name = "lock_screen_image_url")
    private String lockScreenImageUrl;

    // Что менять на устройстве: NONE / HOME / LOCK / BOTH
    @Column(name = "wallpaper_change_mode")
    private String wallpaperChangeMode;

    private Integer type;
    private String password;
    private String phone;
    private String imei;

    @Column(name = "icon_size")
    private String iconSize;

    @Column(name = "desktop_header")
    private String desktopheader;

    @Column(name = "use_default_design_settings")
    private Boolean usedefaultdesign;

    @Column(name = "customer_id")
    private Integer customerId;

    private String title;

    @Column(name = "display_status")
    private Boolean displayStatus;

    @Column(name = "event_receiving_component")
    private String eventreceivingcomponent;

    @Column(name = "qr_code_key")
    private String qrcodekey;

    @Column(name = "content_app_id")
    private Integer contentappid;

    private Boolean autoupdate;

    @Column(name = "lock_status_bar")
    private Boolean blockstatusbar;

    // Аппаратные ограничения
    private Boolean gps;
    private Boolean bluetooth;
    private Boolean wifi;

    @Column(name = "mobile_data")
    private Boolean mobileData;

    // Kiosk mode
    @Column(name = "kiosk_mode")
    private Boolean kioskMode;

    @Column(name = "main_app")
    private String mainApp;

    // Системные настройки
    @Column(name = "system_update_type")
    private Integer systemUpdateType;

    @Column(name = "system_update_from")
    private String systemUpdateFrom;

    @Column(name = "system_update_to")
    private String systemUpdateTo;

    @Column(name = "schedule_app_update")
    private Boolean scheduleAppUpdate;

    @Column(name = "app_update_from")
    private String appUpdateFrom;

    @Column(name = "app_update_to")
    private String appUpdateTo;

    @Column(name = "download_updates")
    private String downloadUpdates;

    @Column(name = "factory_reset")
    private Boolean factoryReset;

    private Boolean reboot;
    private Boolean lock;

    @Column(name = "lock_message")
    private String lockMessage;

    @Column(name = "password_reset")
    private String passwordReset;

    // Push/коммуникация
    @Column(name = "push_options")
    private String pushOptions;

    @Column(name = "keepalive_time")
    private Integer keepaliveTime;

    @Column(name = "request_updates")
    private String requestUpdates;

    @Column(name = "disable_location")
    private Boolean disableLocation;

    @Column(name = "app_permissions")
    private String appPermissions;

    // Управление питанием
    @Column(name = "usb_storage")
    private Boolean usbStorage;

    @Column(name = "auto_brightness")
    private Boolean autoBrightness;

    private Integer brightness;

    @Column(name = "manage_timeout")
    private Boolean manageTimeout;

    private Integer timeout;

    @Column(name = "lock_volume")
    private Boolean lockVolume;

    @Column(name = "manage_volume")
    private Boolean manageVolume;

    private Integer volume;

    @Column(name = "password_mode")
    private String passwordMode;

    @Column(name = "time_zone")
    private String timeZone;

    @Column(name = "allowed_classes")
    private String allowedClasses;

    // Ограничения Kiosk
    private Integer orientation;

    @Column(name = "kiosk_home")
    private Boolean kioskHome;

    @Column(name = "kiosk_recents")
    private Boolean kioskRecents;

    @Column(name = "kiosk_notifications")
    private Boolean kioskNotifications;

    @Column(name = "kiosk_system_info")
    private Boolean kioskSystemInfo;

    @Column(name = "kiosk_keyguard")
    private Boolean kioskKeyguard;

    @Column(name = "kiosk_lock_buttons")
    private Boolean kioskLockButtons;

    @Column(name = "kiosk_screen_on")
    private Boolean kioskScreenOn;

    private String restrictions;

    // Ограничения экрана блокировки (миграция V60): CSV имён каталога KeyguardFeatureCatalog
    // (widgets_all, secure_camera, secure_notifications, ...). Уходит клиенту как есть —
    // битовую маску считает клиент (util/KeyguardFeaturePolicy) по своему уровню API.
    @Column(name = "keyguard_disabled_features", length = 512)
    private String keyguardDisabledFeatures;

    /**
     * Передача данных в роуминге (миграция V61): клиент выставляет
     * {@code Settings.Global.DATA_ROAMING} через Device Owner и читает значение обратно.
     * {@code NULL}/{@code false} — не вмешиваться.
     */
    @Column(name = "allow_data_roaming")
    private Boolean allowDataRoaming;

    /**
     * Гасить Wi-Fi, когда активны APN и роуминг (миграция V61). На устройство флаг не уходит:
     * сервер выводит из него {@code ServerConfig.wifi = false} (см. {@code ServerConfigMapper}),
     * чтобы переиспользовать существующий контур {@code config.wifi}.
     */
    @Column(name = "turn_off_wifi_with_apn")
    private Boolean turnOffWifiWithApn;

    /**
     * Название организации (миграция V62). Уходит устройству в конфигурации (`/rest/**`) и
     * применяется клиентом через {@code DevicePolicyManager.setOrganizationName} (Device Owner,
     * API 24+): платформа выводит его на экране принадлежности устройства организации.
     * {@code NULL}/пусто — не задавать (платформа показывает общую формулировку).
     */
    @Column(name = "organization_name", length = 255)
    private String organizationName;

    // ================= Bluetooth allowlist (миграция V43) =================
    //
    // Подключение только к разрешённым Bluetooth-устройствам. Публичного per-device
    // whitelist в Android нет, поэтому политика двухслойная (предсопряжение + запрет
    // конфигурирования). Значения уходят устройству в конфигурации (/rest/**).

    /**
     * Список разрешённых Bluetooth-устройств: строки {@code <метка>|<MAC>} (одна на строку).
     * Нормализуется {@code ConfigurationService} (формат MAC, дедупликация, лимит). Пусто = не задано.
     */
    @Column(name = "bluetooth_allowed_devices")
    private String bluetoothAllowedDevices;

    /**
     * Включён ли режим allowlist. По умолчанию выключен — поведение уже развёрнутых
     * устройств не меняется. Пустой список при включённом режиме = «сопрягать нельзя ничего».
     */
    @Column(name = "bluetooth_enforce_allowlist")
    private Boolean bluetoothEnforceAllowlist = false;

    // Кастомные поля
    private String custom1;
    private String custom2;
    private String custom3;

    @Column(name = "run_default_launcher")
    private Boolean runDefaultLauncher;

    @Column(name = "new_server_url")
    private String newServerUrl;

    @Column(name = "lock_safe_settings")
    private Boolean lockSafeSettings;

    private Boolean permissive;

    /**
     * Запрет запуска приложений вне списка конфигурации (V40).
     *
     * <p>Реализуется на устройстве «монитором foreground-приложения» (собственный
     * accessibility-сервис): приложение, отсутствующее в {@code applications}, возвращает
     * пользователя на лаунчер. По умолчанию выключено — не меняет поведение уже развёрнутых
     * устройств. См. .clinerules/01-android-client.md §2.
     */
    @Column(name = "block_unlisted_apps")
    private Boolean blockUnlistedApps;

    // Отключение скрытых приложений (миграция V59). Приложение остаётся скрытым
    // (setApplicationHidden, V57) и дополнительно приостанавливается (setPackagesSuspended):
    // фоновые процессы не работают. NULL/false — только скрывать.
    @Column(name = "suspend_hidden_apps")
    private Boolean suspendHiddenApps;

    /**
     * Удаление приложений вне списка конфигурации (V65).
     *
     * <p><b>Что включает.</b> Два механизма удаления приложений, которых нет в
     * {@code applications} конфигурации: (1) при <b>назначении другой конфигурации</b> устройству
     * сервер ставит команду {@code UNINSTALL_APP} для приложений старой конфигурации, отсутствующих
     * в новой; (2) при <b>синхронизации</b> клиент сам удаляет сторонние (не-системные) приложения,
     * установленные вручную вне списка.
     *
     * <p><b>Почему по умолчанию выключено.</b> Удаление приложения — <b>необратимая</b> операция
     * (потеря данных приложения; {@code 04-security-mdm.md} §3.1). NULL/false = «не удалять» —
     * поведение всех существующих конфигураций и уже развёрнутых клиентов не меняется.
     * Критичные пакеты (свой пакет, HOME-лаунчеры, клавиатура, SystemUI, GSF, «Настройки»,
     * установщик, permission controller) не удаляются никогда — инвариант обеспечивается на
     * клиенте ({@code util/UninstallPolicy}) и на сервере, а не схемой БД.
     */
    @Column(name = "uninstall_unlisted_apps")
    private Boolean uninstallUnlistedApps;


    /**
     * Разрешить второй фактор (TOTP) админ-доступа клиента (V46). Панель может только СНЯТЬ второй
     * фактор (false) — включить его из панели нельзя: секрет создаётся только на устройстве.
     */
    @Column(name = "admin_totp_allowed")
    private Boolean adminTotpAllowed;

    @Column(name = "kiosk_exit")
    private Boolean kioskExit;

    @Column(name = "disable_screenshots")
    private Boolean disableScreenshots;

    @Column(name = "autostart_foreground")
    private Boolean autostartForeground;

    @Column(name = "show_wifi")
    private Boolean showWifi;

    @Column(name = "app_name")
    private String appName;

    private String vendor;

    // Wi-Fi для QR-кода развертывания (Android Enterprise provisioning)
    @Column(name = "wifi_ssid")
    private String wifiSsid;

    @Column(name = "wifi_password")
    private String wifiPassword;

    @Column(name = "wifi_security")
    private String wifiSecurity;

    // ================= Настройка APN (миграция V39) =================
    //
    // Список точек доступа конфигурации. На устройстве применяется как override APN
    // (Device Owner, API 28+). Пароль APN — учётные данные: в логи не попадает.

    /**
     * Применять APN из {@code configuration_apns} как override APN на устройстве.
     *
     * <p><b>Опасная политика.</b> Неверная точка доступа может оборвать мобильную связь
     * (аналог VPN-lockdown, {@code 04-security-mdm.md} §3): по умолчанию выключено,
     * панель предупреждает администратора.
     */
    @Column(name = "apn_override_enabled")
    private Boolean apnOverrideEnabled = false;

    @OneToMany(mappedBy = "configuration", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ConfigurationApn> apnSettings = new ArrayList<>();

    @OneToMany(mappedBy = "configuration", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ConfigurationFile> files = new ArrayList<>();
    
    @OneToMany(mappedBy = "configuration", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<LoggingRule> loggingRules = new ArrayList<>();

    @ManyToMany
    @JoinTable(
        name = "configuration_applications",
        joinColumns = @JoinColumn(name = "configuration_id"),
        inverseJoinColumns = @JoinColumn(name = "application_id")
    )
    private List<Application> applications = new ArrayList<>();

    @OneToMany(mappedBy = "configuration", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ConfigurationApplicationSetting> applicationSettings = new ArrayList<>();

    @OneToMany(mappedBy = "configuration", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ConfigurationAction> actions = new ArrayList<>();

    @Column(name = "detailed_info_enabled")
    private Boolean detailedInfoEnabled = false;

    @Column(name = "detailed_info_interval_mins")
    private Integer detailedInfoIntervalMins = 15;

    @Column(name = "detailed_info_retention_days")
    private Integer detailedInfoRetentionDays = 7;

    // ================= Политики безопасности (G9, миграция V32) =================
    //
    // Шифрование, парольная политика и VPN. Секретов не содержат: приватные ключи и
    // профиль VPN панель не хранит — только требования и (для VPN) packageId приложения.
    // Оценка выполнения требований приходит в отчёте устройства (devices.security_*).

    /** Требовать шифрование хранилища (на FBE-устройствах проверяется, а не включается). */
    @Column(name = "require_encryption")
    private Boolean requireEncryption = false;

    /** Минимальная длина пароля/PIN ({@code null} — требование не задано). */
    @Column(name = "password_min_length")
    private Integer passwordMinLength;

    /** Срок действия пароля в днях ({@code null} — требование не задано). */
    @Column(name = "password_expiration_days")
    private Integer passwordExpirationDays;

    /** Тайм-аут блокировки экрана в секундах ({@code null} — требование не задано). */
    @Column(name = "keyguard_timeout_secs")
    private Integer keyguardTimeoutSecs;

    /** Включён ли always-on VPN этой конфигурации. */
    @Column(name = "vpn_enabled")
    private Boolean vpnEnabled = false;

    /** PackageId VPN-приложения (сам профиль VPN панель не хранит). */
    @Column(name = "vpn_package")
    private String vpnPackage;

    /** Всегда держать VPN включённым. */
    @Column(name = "vpn_always_on")
    private Boolean vpnAlwaysOn = false;

    /**
     * VPN lockdown: трафик без VPN блокируется.
     *
     * <p><b>Опасная политика.</b> При недоступном VPN устройство теряет связь с сервером
     * без физического доступа к нему ({@code 04-security-mdm.md} §3): в UI требуется явное
     * подтверждение, клиент применяет lockdown только при установленном VPN-пакете.
     */
    @Column(name = "vpn_lockdown")
    private Boolean vpnLockdown = false;

    /**
     * Срок хранения удалённых логов устройства (дни). {@code 0} — не удалять автоматически.
     *
     * <p>Политика ротации телеметрии: до появления этого поля {@code device_log} чистился
     * только вручную из панели, из-за чего на боевом контуре заполнялся диск.
     * Дефолт совпадает с миграцией V25 (30 дней).
     */
    @Column(name = "log_retention_days")
    private Integer logRetentionDays = 30;

    // ================= Compliance-политики (B1.1, миграция V26) =================
    //
    // Оценка соответствия требованиям безопасности на СУЩЕСТВУЮЩИХ данных парка
    // (API level, detailed info, last_seen) — без изменения Android-клиента.
    // Логика проверок — ComplianceEvaluator (чистая функция), вызывается при приёме
    // detailed info, enrollment, смене конфигурации и ночным ComplianceEvaluationJob.

    /** Включена ли оценка соответствия для устройств этой конфигурации. */
    @Column(name = "compliance_enabled")
    private Boolean complianceEnabled = false;

    /** Минимальный Android API level (ниже — нарушение). */
    @Column(name = "compliance_min_api_level")
    private Integer complianceMinApiLevel;

    /** Требовать включённый GPS. */
    @Column(name = "compliance_require_gps")
    private Boolean complianceRequireGps = false;

    /** Требовать включённый Wi-Fi. */
    @Column(name = "compliance_require_wifi")
    private Boolean complianceRequireWifi = false;

    /** Запрещать включённый Bluetooth. */
    @Column(name = "compliance_forbid_bluetooth")
    private Boolean complianceForbidBluetooth = false;

    /** Запрещать USB-накопители в устройстве. */
    @Column(name = "compliance_forbid_usb_storage")
    private Boolean complianceForbidUsbStorage = false;

    /** Минимальный уровень заряда батареи (%). */
    @Column(name = "compliance_min_battery_level")
    private Integer complianceMinBatteryLevel;

    /** Через сколько часов без связи считать устройство нарушителем (offline). */
    @Column(name = "compliance_max_stale_hours")
    private Integer complianceMaxStaleHours;
    
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "configuration")
    private List<ConfigurationApplication> configurationApplications = new ArrayList<>();

    // Если хотите напрямую получать приложения, можно добавить метод:
    public List<Application> getApplications() {
        return configurationApplications.stream()
                .map(ConfigurationApplication::getApplication)
                .collect(Collectors.toList());
    }
}
