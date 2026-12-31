package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.LinkedList;
import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ServerConfig {
    private String newNumber;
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
    private String appUpdateFrom;
    private String appUpdateTo;
    private String downloadUpdates;
    private Boolean factoryReset;
    private Boolean reboot;
    private Boolean lock;
    private String lockMessage;
    /**
     * Привязка устройства к ICCID (V55): полный ICCID или префикс (совпадение по «равно или
     * начинается с»), несколько значений через запятую. {@code null}/пусто — SIM-блокировка
     * выключена. Клиент сравнивает с текущим ICCID(slot 0/1); при несовпадении — экран блокировки.
     */
    private String allowedIccid;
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
    /** Bluetooth allowlist (V43): строки "<метка>|<MAC>" (одна на строку). */
    private String bluetoothAllowedDevices;
    /** Bluetooth allowlist (V43): TRUE — сопряжение только с разрешёнными устройствами. */
    private Boolean bluetoothEnforceAllowlist;
    private String description;
    private String custom1;
    private String custom2;
    private String custom3;
    private Boolean runDefaultLauncher;
    private String newServerUrl;
    private Boolean lockSafeSettings;
    private Boolean permissive;
    /** Запрет запуска приложений вне списка конфигурации (V40). Устройство блокирует чужой foreground. */
    /** Разрешение второго фактора (TOTP) админ-доступа клиента (V46); отсутствие поля = true. */
    private Boolean adminTotpAllowed;

    private Boolean blockUnlistedApps;
    /** Отключение скрытых приложений (V59): true — приложения с отметкой «скрыть» приостанавливаются. */
    private Boolean suspendHiddenApps;
    /**
     * Удаление приложений вне списка (V65): true — клиент удаляет установленные вручную сторонние
     * приложения, которых нет в {@code applications} конфигурации. По умолчанию выключено.
     */
    private Boolean uninstallUnlistedApps;
    private Boolean kioskExit;
    private Boolean disableScreenshots;
    private Boolean autostartForeground;
    private Boolean showWifi;
    private String appName;
    private Boolean scheduleAppUpdate;
    private String vendor;
    /**
     * Название организации (V62): клиент применяет через {@code DevicePolicyManager
     * .setOrganizationName} под Device Owner. {@code null}/пусто — не задавать.
     */
    private String organizationName;

    // ================= Политики безопасности (G9) =================
    // Устройство получает требования; статус их выполнения возвращает отчётом
    // (/rest/devicesecurity/public/{number}). Секретов здесь нет.

    private Boolean requireEncryption;
    private Integer passwordMinLength;
    private Integer passwordExpirationDays;
    private Integer keyguardTimeoutSecs;
    private Boolean vpnEnabled;
    private String vpnPackage;
    private Boolean vpnAlwaysOn;
    private Boolean vpnLockdown;

    /** Включён ли override APN этой конфигурации (Device Owner, API 28+). */
    private Boolean apnOverrideEnabled;

    /** Передача данных в роуминге (V61). */
    private Boolean allowDataRoaming;

    /**
     * Порог точности фикса геолокации на устройстве, метры ({@code 0} — не фильтровать).
     * Клиент не ставит в очередь и не отправляет точки грубее порога (грубые сетевые фиксы).
     */
    private Integer maxLocationAccuracyM;

    /** Интервал запроса фиксов у провайдеров на устройстве, секунды. */
    private Integer locationIntervalSec;

    /** Минимальное смещение между фиксами на устройстве, метры ({@code 0} — без ограничения). */
    private Integer locationMinDistanceM;

    /** Использовать только GPS-провайдер (для киосков без интернета). */
    private Boolean gpsOnly;

    /**
     * Заморозка позиции при подтверждённом покое (акселерометр): пока устройство стоит, новые
     * фиксы не ставятся в очередь. {@code null} клиент трактует как <b>включено</b>
     * (исправление «дрожания» координаты в помещении).
     */
    private Boolean locationFreezeWhenStill;

    /** Сколько секунд покой должен подтверждаться до включения заморозки (по умолчанию 60). */
    private Integer locationStillnessSeconds;

    /**
     * Использовать SUPL-сервер, достижимый в закрытой сети (A-GPS без интернета). {@code true} —
     * клиент применяет {@code Settings.Global.supl_host/supl_port}; {@code false}/{@code null} —
     * не трогает системную настройку (прежнее поведение).
     */
    private Boolean suplEnabled;

    /** Хост SUPL-релея (IPv4/hostname) или {@code null}. */
    private String suplHost;

    /** Порт SUPL-релея ({@code 1..65535}). */
    private Integer suplPort;

    private List<Application> applications = new LinkedList<>();
    private List<ApplicationSetting> applicationSettings = new LinkedList<>();
    private List<RemoteFile> files = new LinkedList<>();
    private List<Action> actions = new LinkedList<>();
    /** Публичные CA-сертификаты, привязанные к конфигурации (устройство устанавливает их). */
    private List<CaCertificate> caCertificates = new LinkedList<>();
    /** Точки доступа (override APN). Пароль APN — учётные данные, в логи не пишется. */
    private List<ApnSettings> apnSettings = new LinkedList<>();

    /**
     * Режим «Потеряно» (анти-кража, V66). {@code null} — режим не активен (штатное поведение,
     * поле отсутствует в ответе). Заполняется из per-device полей {@code devices.lost_*}.
     */
    private LostModeConfig lostMode;

    /**
     * Конфигурация режима «Потеряно», отдаваемая устройству. Длительность слежения/TTL клиенту не
     * нужны (снятие делает сервер). Клиент блокирует экран, показывает контакты и форсирует фиксы.
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LostModeConfig {
        /** Режим активен. */
        private Boolean enabled;
        /** Сообщение на экране потери; {@code null} — строка по умолчанию на клиенте. */
        private String message;
        /** Телефон для возврата устройства. */
        private String contactPhone;
        /** E-mail для возврата устройства. */
        private String contactEmail;
    }


    // Константы для удобства (не обязательны для сериализации)
    public static final String TITLE_NONE = "none";
    public static final String TITLE_DEVICE_ID = "deviceId";
    public static final String TITLE_DESCRIPTION = "description";
    public static final String TITLE_CUSTOM1 = "custom1";
    public static final String TITLE_CUSTOM2 = "custom2";
    public static final String TITLE_CUSTOM3 = "custom3";
    public static final String TITLE_IMEI = "imei";
    public static final String TITLE_SERIAL = "serialNumber";
    public static final String TITLE_EXTERNAL_IP = "externalIp";
    public static final int DEFAULT_ICON_SIZE = 100;

    public static final int SYSTEM_UPDATE_DEFAULT = 0;
    public static final int SYSTEM_UPDATE_INSTANT = 1;
    public static final int SYSTEM_UPDATE_SCHEDULE = 2;
    public static final int SYSTEM_UPDATE_MANUAL = 3;

    public static final String PUSH_OPTIONS_MQTT_WORKER = "mqttWorker";
    public static final String PUSH_OPTIONS_MQTT_ALARM = "mqttAlarm";
    public static final String PUSH_OPTIONS_POLLING = "polling";

    public static final String APP_PERMISSIONS_ASK_LOCATION = "asklocation";
    public static final String APP_PERMISSIONS_DENY_LOCATION = "denylocation";
    public static final String APP_PERMISSIONS_ASK_ALL = "askall";
}
