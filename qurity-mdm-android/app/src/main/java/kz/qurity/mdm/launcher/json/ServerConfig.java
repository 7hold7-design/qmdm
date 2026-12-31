/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2019 Headwind Solutions LLC (http://h-sms.com)
 * Modified by Qurity MDM: rebranded and modified for Qurity MDM (see NOTICE).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.LinkedList;
import java.util.List;

@JsonIgnoreProperties( ignoreUnknown = true )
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
    private Integer iconSize;
    private String title;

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
    /**
     * Обновлять приложения по расписанию (окно {@code appUpdateFrom}/{@code appUpdateTo}).
     * Раньше флаг не доезжал до устройства (mapper отправлял {@code false}) и расписание
     * определялось наличием окна — снятие тумблера в панели ничего не меняло.
     */
    private Boolean scheduleAppUpdate;
    private String appUpdateFrom;
    private String appUpdateTo;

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
    /**
     * Держать экран включённым, пока устройство на зарядке
     * ({@code Settings.Global.STAY_ON_WHILE_PLUGGED_IN}). Применяется только под Device Owner.
     */
    private Boolean kioskScreenOn;
    /**
     * Отключать (приостанавливать) скрытые приложения (V59): приложения с отметкой «скрыть»
     * дополнительно приостанавливаются через {@code DevicePolicyManager.setPackagesSuspended},
     * то есть не работают в фоне. Только Device Owner, API 24+; по умолчанию {@code false}.
     */
    private Boolean suspendHiddenApps;
    private String restrictions;
    /**
     * Ограничения экрана блокировки (V60): CSV имён каталога KeyguardFeatureCatalog
     * ({@code secure_camera}, {@code secure_notifications}, …). Маску считает клиент
     * ({@code util/KeyguardFeaturePolicy}) по своему уровню API; пусто/{@code null} — не вмешиваться.
     */
    private String keyguardDisabledFeatures;
    /** Bluetooth allowlist (V43): строки "<метка>|<MAC>" (одна на строку). */
    private String bluetoothAllowedDevices;
    /** Bluetooth allowlist (V43): TRUE — сопряжение только с разрешёнными устройствами. */
    private Boolean bluetoothEnforceAllowlist;

    /**
     * Привязка устройства к ICCID (V55, per-device SIM-блокировка): полный ICCID или префикс
     * (совпадение по «равно или начинается с»), несколько значений через запятую.
     * {@code null}/пусто — SIM-блокировка выключена. При несовпадении с текущим ICCID(slot 0/1)
     * клиент показывает экран блокировки.
     */
    private String allowedIccid;

    /**
     * Режим «Потеряно» (анти-кража, V66): {@code null} — режим не активен. При активном режиме
     * клиент блокирует экран, показывает контакты для возврата и форсирует слежение. Durable:
     * приходит в каждой конфигурации, поэтому переживает ребут и офлайн (push {@code lostModeChanged}
     * лишь ускоряет доставку). Разбор решений — {@code memory-bank/adr-035-lost-mode.md}.
     */
    private LostModeConfig lostMode;

    private String description;
    private String custom1;
    private String custom2;
    private String custom3;

    private Boolean runDefaultLauncher;

    private String newServerUrl;

    private boolean lockSafeSettings;
    private boolean permissive;
    /** Запрет запуска приложений вне списка конфигурации (V40). По умолчанию false. */
    private boolean adminTotpAllowed = true;
    private boolean blockUnlistedApps;
    /** Удаление приложений вне списка (V65). По умолчанию false — не удалять. */
    private boolean uninstallUnlistedApps;
    private boolean kioskExit;
    private boolean disableScreenshots;
    private boolean autostartForeground;

    private boolean showWifi;

    private String appName;
    private String vendor;

    /**
     * Название организации (V62): клиент применяет через {@code DevicePolicyManager
     * .setOrganizationName} под Device Owner. {@code null}/пусто — не задавать (платформа
     * показывает общую формулировку «Это устройство принадлежит организации»).
     */
    private String organizationName;

    // ================= Политики безопасности (G9) =================
    // Устройство получает требования; статус их выполнения отправляется отчётом
    // (DeviceSecurityReport). Секретов здесь нет.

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

    /**
     * Передача данных в роуминге (V61): Device Owner выставляет {@code Settings.Global.DATA_ROAMING}
     * и читает значение обратно. {@code null}/{@code false} — не вмешиваться.
     */
    private Boolean allowDataRoaming;

    /**
     * Порог точности фикса геолокации, метры (0 — не фильтровать). Клиент не ставит в очередь
     * и не отправляет точки грубее порога (грубые сетевые фиксы дают «телепорты» и ложные геозоны).
     */
    private Integer maxLocationAccuracyM;

    /** Интервал запроса фиксов у провайдеров, секунды (панель «Настройки → Геолокация и трек»). */
    private Integer locationIntervalSec;

    /** Минимальное смещение между фиксами, метры ({@code 0} — без ограничения). */
    private Integer locationMinDistanceM;

    /** Только GPS-провайдер (для устройств без интернета). */
    private Boolean gpsOnly;

    /**
     * Заморозка позиции при покое (акселерометр): пока устройство стоит, новые фиксы не ставятся
     * в очередь — координата не «дрожит». {@code null} — трактуется как включено.
     */
    private Boolean locationFreezeWhenStill;

    /** Сколько секунд покой подтверждается до включения заморозки ({@code null} → 60). */
    private Integer locationStillnessSeconds;

    /**
     * Использовать SUPL-сервер, достижимый в закрытой сети (A-GPS без интернета). {@code true} —
     * клиент применяет {@code Settings.Global.supl_host/supl_port}; {@code false} — снимает свою
     * настройку; {@code null} (поля нет, старый сервер) — не трогает системную настройку.
     */
    private Boolean suplEnabled;

    /** Хост SUPL-релея (IPv4/hostname) или {@code null}. */
    private String suplHost;

    /** Порт SUPL-релея ({@code 1..65535}; {@code null} → 7275). */
    private Integer suplPort;

    private List<Application> applications = new LinkedList();

    private List<ApplicationSetting> applicationSettings = new LinkedList();

    private List<RemoteFile> files = new LinkedList();

    private List<Action> actions = new LinkedList();

    /** Публичные CA-сертификаты, привязанные к конфигурации (устройство их устанавливает). */
    private List<CaCertificate> caCertificates = new LinkedList();

    /** Точки доступа (override APN). Пароль APN — учётные данные, в логи не пишется. */
    private List<ApnSettings> apnSettings = new LinkedList();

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

    public ServerConfig() {}


    public String getNewNumber() {
        return newNumber;
    }

    public void setNewNumber(String newNumber) {
        this.newNumber = newNumber;
    }

    public String getBackgroundColor() {
        return backgroundColor;
    }

    public void setBackgroundColor( String backgroundColor ) {
        this.backgroundColor = backgroundColor;
    }

    public String getTextColor() {
        return textColor;
    }

    public void setTextColor( String textColor ) {
        this.textColor = textColor;
    }

    public String getBackgroundImageUrl() {
        return backgroundImageUrl;
    }

    public void setBackgroundImageUrl( String backgroundImageUrl ) {
        this.backgroundImageUrl = backgroundImageUrl;
    }

    public String getLockScreenImageUrl() {
        return lockScreenImageUrl;
    }

    public void setLockScreenImageUrl( String lockScreenImageUrl ) {
        this.lockScreenImageUrl = lockScreenImageUrl;
    }

    public String getWallpaperChangeMode() {
        return wallpaperChangeMode;
    }

    public void setWallpaperChangeMode( String wallpaperChangeMode ) {
        this.wallpaperChangeMode = wallpaperChangeMode;
    }

    public List< Application > getApplications() {
        return applications;
    }

    public void setApplications( List< Application > applications ) {
        this.applications = applications;
    }

    // ================= Политики безопасности (G9) =================

    public Boolean getRequireEncryption() {
        return requireEncryption;
    }

    public void setRequireEncryption(Boolean requireEncryption) {
        this.requireEncryption = requireEncryption;
    }

    public Integer getPasswordMinLength() {
        return passwordMinLength;
    }

    public void setPasswordMinLength(Integer passwordMinLength) {
        this.passwordMinLength = passwordMinLength;
    }

    public Integer getPasswordExpirationDays() {
        return passwordExpirationDays;
    }

    public void setPasswordExpirationDays(Integer passwordExpirationDays) {
        this.passwordExpirationDays = passwordExpirationDays;
    }

    public Integer getKeyguardTimeoutSecs() {
        return keyguardTimeoutSecs;
    }

    public void setKeyguardTimeoutSecs(Integer keyguardTimeoutSecs) {
        this.keyguardTimeoutSecs = keyguardTimeoutSecs;
    }

    public Boolean getVpnEnabled() {
        return vpnEnabled;
    }

    public void setVpnEnabled(Boolean vpnEnabled) {
        this.vpnEnabled = vpnEnabled;
    }

    public String getVpnPackage() {
        return vpnPackage;
    }

    public void setVpnPackage(String vpnPackage) {
        this.vpnPackage = vpnPackage;
    }

    public Boolean getVpnAlwaysOn() {
        return vpnAlwaysOn;
    }

    public void setVpnAlwaysOn(Boolean vpnAlwaysOn) {
        this.vpnAlwaysOn = vpnAlwaysOn;
    }

    public Boolean getVpnLockdown() {
        return vpnLockdown;
    }

    public void setVpnLockdown(Boolean vpnLockdown) {
        this.vpnLockdown = vpnLockdown;
    }

    public Boolean getApnOverrideEnabled() {
        return apnOverrideEnabled;
    }

    public void setApnOverrideEnabled(Boolean apnOverrideEnabled) {
        this.apnOverrideEnabled = apnOverrideEnabled;
    }

    public Boolean getAllowDataRoaming() {
        return allowDataRoaming;
    }

    public void setAllowDataRoaming(Boolean allowDataRoaming) {
        this.allowDataRoaming = allowDataRoaming;
    }

    public Integer getMaxLocationAccuracyM() {
        return maxLocationAccuracyM;
    }

    public void setMaxLocationAccuracyM(Integer maxLocationAccuracyM) {
        this.maxLocationAccuracyM = maxLocationAccuracyM;
    }

    public Integer getLocationIntervalSec() {
        return locationIntervalSec;
    }

    public void setLocationIntervalSec(Integer locationIntervalSec) {
        this.locationIntervalSec = locationIntervalSec;
    }

    public Integer getLocationMinDistanceM() {
        return locationMinDistanceM;
    }

    public void setLocationMinDistanceM(Integer locationMinDistanceM) {
        this.locationMinDistanceM = locationMinDistanceM;
    }

    public Boolean getGpsOnly() {
        return gpsOnly;
    }

    public void setGpsOnly(Boolean gpsOnly) {
        this.gpsOnly = gpsOnly;
    }

    public Boolean getLocationFreezeWhenStill() {
        return locationFreezeWhenStill;
    }

    public void setLocationFreezeWhenStill(Boolean locationFreezeWhenStill) {
        this.locationFreezeWhenStill = locationFreezeWhenStill;
    }

    public Integer getLocationStillnessSeconds() {
        return locationStillnessSeconds;
    }

    public void setLocationStillnessSeconds(Integer locationStillnessSeconds) {
        this.locationStillnessSeconds = locationStillnessSeconds;
    }

    public Boolean getSuplEnabled() {
        return suplEnabled;
    }

    public void setSuplEnabled(Boolean suplEnabled) {
        this.suplEnabled = suplEnabled;
    }

    public String getSuplHost() {
        return suplHost;
    }

    public void setSuplHost(String suplHost) {
        this.suplHost = suplHost;
    }

    public Integer getSuplPort() {
        return suplPort;
    }

    public void setSuplPort(Integer suplPort) {
        this.suplPort = suplPort;
    }

    public List< ApnSettings > getApnSettings() {
        return apnSettings;
    }

    public void setApnSettings( List< ApnSettings > apnSettings ) {
        this.apnSettings = apnSettings;
    }

    public List< CaCertificate > getCaCertificates() {
        return caCertificates;
    }

    public void setCaCertificates( List< CaCertificate > caCertificates ) {
        this.caCertificates = caCertificates;
    }

    public List< ApplicationSetting > getApplicationSettings() {
        return applicationSettings;
    }

    public void setApplicationSettings( List< ApplicationSetting > applicationSettings ) {
        this.applicationSettings = applicationSettings;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword( String password ) {
        this.password = password;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getImei() {
        return imei;
    }

    public void setImei(String imei) {
        this.imei = imei;
    }

    public Integer getIconSize() {
        return iconSize;
    }

    public void setIconSize(Integer iconSize) {
        this.iconSize = iconSize;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Boolean getGps() {
        return gps;
    }

    public void setGps(Boolean gps) {
        this.gps = gps;
    }

    public Boolean getBluetooth() {
        return bluetooth;
    }

    public void setBluetooth(Boolean bluetooth) {
        this.bluetooth = bluetooth;
    }

    public Boolean getWifi() {
        return wifi;
    }

    public void setWifi(Boolean wifi) {
        this.wifi = wifi;
    }

    public Boolean getMobileData() {
        return mobileData;
    }

    public void setMobileData(Boolean mobileData) {
        this.mobileData = mobileData;
    }

    public Boolean getKioskMode() {
        return kioskMode;
    }

    public boolean isKioskMode() {
        return kioskMode != null && kioskMode;
    }

    public void setKioskMode(Boolean kioskMode) {
        this.kioskMode = kioskMode;
    }

    public String getMainApp() {
        return mainApp;
    }

    public void setMainApp(String mainApp) {
        this.mainApp = mainApp;
    }

    public Boolean getLockStatusBar() {
        return lockStatusBar;
    }

    public void setLockStatusBar(Boolean lockStatusBar) {
        this.lockStatusBar = lockStatusBar;
    }

    public Integer getSystemUpdateType() {
        return systemUpdateType;
    }

    public void setSystemUpdateType(Integer systemUpdateType) {
        this.systemUpdateType = systemUpdateType;
    }

    public String getSystemUpdateFrom() {
        return systemUpdateFrom;
    }

    public void setSystemUpdateFrom(String systemUpdateFrom) {
        this.systemUpdateFrom = systemUpdateFrom;
    }

    public String getSystemUpdateTo() {
        return systemUpdateTo;
    }

    public void setSystemUpdateTo(String systemUpdateTo) {
        this.systemUpdateTo = systemUpdateTo;
    }

    public String getAppUpdateFrom() {
        return appUpdateFrom;
    }

    public void setAppUpdateFrom(String appUpdateFrom) {
        this.appUpdateFrom = appUpdateFrom;
    }

    public Boolean getScheduleAppUpdate() {
        return scheduleAppUpdate;
    }

    public void setScheduleAppUpdate(Boolean scheduleAppUpdate) {
        this.scheduleAppUpdate = scheduleAppUpdate;
    }

    public String getAppUpdateTo() {
        return appUpdateTo;
    }

    public void setAppUpdateTo(String appUpdateTo) {
        this.appUpdateTo = appUpdateTo;
    }

    public Boolean getFactoryReset() {
        return factoryReset;
    }

    public void setFactoryReset(Boolean factoryReset) {
        this.factoryReset = factoryReset;
    }

    public Boolean getReboot() {
        return reboot;
    }

    public void setReboot(Boolean reboot) {
        this.reboot = reboot;
    }

    public Boolean getLock() { return lock;}

    public void setLock(Boolean lock) {
        this.lock = lock;
    }

    public String getLockMessage() {
        return lockMessage;
    }

    public void setLockMessage(String lockMessage) {
        this.lockMessage = lockMessage;
    }

    public String getPasswordReset() {
        return passwordReset;
    }

    public void setPasswordReset(String passwordReset) {
        this.passwordReset = passwordReset;
    }

    public String getPushOptions() {
        return pushOptions;
    }

    public void setPushOptions(String pushOptions) {
        this.pushOptions = pushOptions;
    }

    public Integer getKeepaliveTime() {
        return keepaliveTime;
    }

    public void setKeepaliveTime(Integer keepaliveTime) {
        this.keepaliveTime = keepaliveTime;
    }

    public String getRequestUpdates() {
        return requestUpdates;
    }

    public void setRequestUpdates(String requestUpdates) {
        this.requestUpdates = requestUpdates;
    }

    public Boolean getDisableLocation() {
        return disableLocation;
    }

    public void setDisableLocation(Boolean disableLocation) {
        this.disableLocation = disableLocation;
    }

    public String getAppPermissions() {
        return appPermissions;
    }

    public void setAppPermissions(String appPermissions) {
        this.appPermissions = appPermissions;
    }

    public Boolean getUsbStorage() {
        return usbStorage;
    }

    public void setUsbStorage(Boolean usbStorage) {
        this.usbStorage = usbStorage;
    }

    public Boolean getAutoBrightness() {
        return autoBrightness;
    }

    public void setAutoBrightness(Boolean autoBrightness) {
        this.autoBrightness = autoBrightness;
    }

    public Integer getBrightness() {
        return brightness;
    }

    public void setBrightness(Integer brightness) {
        this.brightness = brightness;
    }

    public Boolean getManageTimeout() {
        return manageTimeout;
    }

    public void setManageTimeout(Boolean manageTimeout) {
        this.manageTimeout = manageTimeout;
    }

    public Integer getTimeout() {
        return timeout;
    }

    public void setTimeout(Integer timeout) {
        this.timeout = timeout;
    }

    public Boolean getLockVolume() {
        return lockVolume;
    }

    public void setLockVolume(Boolean lockVolume) {
        this.lockVolume = lockVolume;
    }

    public Boolean getManageVolume() {
        return manageVolume;
    }

    public void setManageVolume(Boolean manageVolume) {
        this.manageVolume = manageVolume;
    }

    public Integer getVolume() {
        return volume;
    }

    public void setVolume(Integer volume) {
        this.volume = volume;
    }

    public String getPasswordMode() {
        return passwordMode;
    }

    public void setPasswordMode(String passwordMode) {
        this.passwordMode = passwordMode;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public void setTimeZone(String timeZone) {
        this.timeZone = timeZone;
    }

    public String getAllowedClasses() {
        return allowedClasses;
    }

    public void setAllowedClasses(String allowedClasses) {
        this.allowedClasses = allowedClasses;
    }

    public Integer getOrientation() {
        return orientation;
    }

    public void setOrientation(Integer orientation) {
        this.orientation = orientation;
    }

    public Boolean getKioskHome() {
        return kioskHome;
    }

    public void setKioskHome(Boolean kioskHome) {
        this.kioskHome = kioskHome;
    }

    public Boolean getKioskRecents() {
        return kioskRecents;
    }

    public void setKioskRecents(Boolean kioskRecents) {
        this.kioskRecents = kioskRecents;
    }

    public Boolean getKioskNotifications() {
        return kioskNotifications;
    }

    public void setKioskNotifications(Boolean kioskNotifications) {
        this.kioskNotifications = kioskNotifications;
    }

    public Boolean getKioskSystemInfo() {
        return kioskSystemInfo;
    }

    public void setKioskSystemInfo(Boolean kioskSystemInfo) {
        this.kioskSystemInfo = kioskSystemInfo;
    }

    public Boolean getKioskKeyguard() {
        return kioskKeyguard;
    }

    public void setKioskKeyguard(Boolean kioskKeyguard) {
        this.kioskKeyguard = kioskKeyguard;
    }

    public Boolean getKioskLockButtons() {
        return kioskLockButtons;
    }

    public void setKioskLockButtons(Boolean kioskLockButtons) {
        this.kioskLockButtons = kioskLockButtons;
    }

    public Boolean getKioskScreenOn() {
        return kioskScreenOn;
    }

    /** Держать экран включённым, пока устройство на зарядке (по умолчанию {@code false}). */
    public boolean isKioskScreenOn() {
        return kioskScreenOn != null && kioskScreenOn;
    }

    public void setKioskScreenOn(Boolean kioskScreenOn) {
        this.kioskScreenOn = kioskScreenOn;
    }

    public Boolean getSuspendHiddenApps() {
        return suspendHiddenApps;
    }

    /**
     * Отключать скрытые приложения (V59): {@code true} — приложения с отметкой «скрыть»
     * дополнительно приостанавливаются ({@code setPackagesSuspended}). По умолчанию {@code false}
     * (поведение прежних конфигураций и старых APK не меняется).
     */
    public boolean isSuspendHiddenApps() {
        return suspendHiddenApps != null && suspendHiddenApps;
    }

    public void setSuspendHiddenApps(Boolean suspendHiddenApps) {
        this.suspendHiddenApps = suspendHiddenApps;
    }

    public Boolean getRunDefaultLauncher() {
        return runDefaultLauncher;
    }

    public void setRunDefaultLauncher(Boolean runDefaultLauncher) {
        this.runDefaultLauncher = runDefaultLauncher;
    }

    public String getNewServerUrl() {
        return newServerUrl;
    }

    public void setNewServerUrl(String newServerUrl) {
        this.newServerUrl = newServerUrl;
    }

    public boolean isLockSafeSettings() {
        return lockSafeSettings;
    }

    public void setLockSafeSettings(boolean lockSafeSettings) {
        this.lockSafeSettings = lockSafeSettings;
    }

    public boolean isPermissive() {
        return permissive;
    }

    public void setPermissive(boolean permissive) {
        this.permissive = permissive;
    }

    public boolean isBlockUnlistedApps() {
        return blockUnlistedApps;
    }

    public void setBlockUnlistedApps(boolean blockUnlistedApps) {
        this.blockUnlistedApps = blockUnlistedApps;
    }

    /** Удалять ли приложения вне списка конфигурации (V65): при смене конфигурации и при
     *  синхронизации (сторонние, установленные вручную). По умолчанию false — не удалять. */
    public boolean isUninstallUnlistedApps() {
        return uninstallUnlistedApps;
    }

    public void setUninstallUnlistedApps(boolean uninstallUnlistedApps) {
        this.uninstallUnlistedApps = uninstallUnlistedApps;
    }

    /**
     * Разрешён ли второй фактор (TOTP) админ-доступа (V46, панельный kill-switch).
     *
     * <p>При значении {@code false} клиент снимает второй фактор при синхронизации конфигурации;
     * значение {@code true} второй фактор НЕ включает (секрет создаётся только на устройстве).
     * Отсутствие поля в JSON оставляет {@code true} — см. инициализацию поля.
     */
    public boolean isAdminTotpAllowed() {
        return adminTotpAllowed;
    }

    public void setAdminTotpAllowed(boolean adminTotpAllowed) {
        this.adminTotpAllowed = adminTotpAllowed;
    }

    public boolean isKioskExit() {
        return kioskExit;
    }

    public void setKioskExit(boolean kioskExit) {
        this.kioskExit = kioskExit;
    }

    public boolean isDisableScreenshots() {
        return disableScreenshots;
    }

    public void setDisableScreenshots(boolean disableScreenshots) {
        this.disableScreenshots = disableScreenshots;
    }

    public boolean isAutostartForeground() {
        return autostartForeground;
    }

    public void setAutostartForeground(boolean autostartForeground) {
        this.autostartForeground = autostartForeground;
    }

    public boolean isShowWifi() {
        return showWifi;
    }

    public void setShowWifi(boolean showWifi) {
        this.showWifi = showWifi;
    }

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public String getVendor() {
        return vendor;
    }

    public void setVendor(String vendor) {
        this.vendor = vendor;
    }

    public String getOrganizationName() {
        return organizationName;
    }

    public void setOrganizationName(String organizationName) {
        this.organizationName = organizationName;
    }

    public String getRestrictions() {
        return restrictions;
    }

    public void setRestrictions(String restrictions) {
        this.restrictions = restrictions;
    }

    public String getKeyguardDisabledFeatures() {
        return keyguardDisabledFeatures;
    }

    public void setKeyguardDisabledFeatures(String keyguardDisabledFeatures) {
        this.keyguardDisabledFeatures = keyguardDisabledFeatures;
    }

    public String getBluetoothAllowedDevices() {
        return bluetoothAllowedDevices;
    }

    public void setBluetoothAllowedDevices(String bluetoothAllowedDevices) {
        this.bluetoothAllowedDevices = bluetoothAllowedDevices;
    }

    public Boolean getBluetoothEnforceAllowlist() {
        return bluetoothEnforceAllowlist;
    }

    public void setBluetoothEnforceAllowlist(Boolean bluetoothEnforceAllowlist) {
        this.bluetoothEnforceAllowlist = bluetoothEnforceAllowlist;
    }

    public String getAllowedIccid() {
        return allowedIccid;
    }

    public void setAllowedIccid(String allowedIccid) {
        this.allowedIccid = allowedIccid;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCustom1() {
        return custom1;
    }

    public void setCustom1(String custom1) {
        this.custom1 = custom1;
    }

    public String getCustom2() {
        return custom2;
    }

    public void setCustom2(String custom2) {
        this.custom2 = custom2;
    }

    public String getCustom3() {
        return custom3;
    }

    public void setCustom3(String custom3) {
        this.custom3 = custom3;
    }

    public List<RemoteFile> getFiles() {
        return files;
    }

    public void setFiles(List<RemoteFile> files) {
        this.files = files;
    }

    public List<Action> getActions() {
        return actions;
    }

    public void setActions(List<Action> actions) {
        this.actions = actions;
    }

    public LostModeConfig getLostMode() {
        return lostMode;
    }

    public void setLostMode(LostModeConfig lostMode) {
        this.lostMode = lostMode;
    }

    /**
     * Конфигурация режима «Потеряно» (V66). Показывается на экране блокировки при активном режиме.
     * Текст и контакты — недоверенный ввод (показываются как есть, без разметки).
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LostModeConfig {
        private Boolean enabled;
        private String message;
        private String contactPhone;
        private String contactEmail;

        public Boolean getEnabled() {
            return enabled;
        }

        public void setEnabled(Boolean enabled) {
            this.enabled = enabled;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }

        public String getContactPhone() {
            return contactPhone;
        }

        public void setContactPhone(String contactPhone) {
            this.contactPhone = contactPhone;
        }

        public String getContactEmail() {
            return contactEmail;
        }

        public void setContactEmail(String contactEmail) {
            this.contactEmail = contactEmail;
        }
    }
}
