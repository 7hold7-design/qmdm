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

package kz.qurity.mdm.launcher.helper;

import android.content.Context;
import android.content.SharedPreferences;

import com.fasterxml.jackson.databind.ObjectMapper;
import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.json.Application;
import kz.qurity.mdm.launcher.json.ApplicationSetting;
import kz.qurity.mdm.launcher.json.RemoteFile;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.AppSettingsMergePolicy;
import kz.qurity.mdm.launcher.util.StorageHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SettingsHelper {

    private static final String PREFERENCES_ID = ".helpers.PREFERENCES";
    private static final String PREF_KEY_BASE_URL = ".helpers.BASE_URL";
    private static final String PREF_KEY_SECONDARY_BASE_URL = ".helpers.SECONDARY_BASE_URL";
    private static final String PREF_KEY_SERVER_PROJECT = ".helpers.SERVER_PROJECT";
    private static final String PREF_KEY_DEVICE_ID = ".helpers.DEVICE_ID";
    private static final String PREF_KEY_CUSTOMER = ".helpers.CUSTOMER";
    private static final String PREF_KEY_CONFIG_NAME = ".helpers.CONFIG_NAME";
    private static final String PREF_KEY_GROUP = ".helpers.GROUP";
    private static final String PREF_KEY_DEVICE_ID_USE = ".helpers.DEVICE_ID_USE";
    /** APN из QR-кода развёртывания (JSON). Значение содержит пароль — в лог не пишется. */
    private static final String PREF_KEY_QR_APN = ".helpers.QR_APN";
    /** Разрешение роуминга из QR ({"true"}): нужно для APN, работающего только в роуминге. */
    private static final String PREF_KEY_QR_DATA_ROAMING = ".helpers.QR_DATA_ROAMING";
    private static final String PREF_KEY_CONFIG = ".helpers.CONFIG";
    private static final String PREF_KEY_IP_ADDRESS = ".helpers.IP_ADDRESS";
    private static final String PREF_QR_PROVISIONING = ".helpers.QR_PROVISIONING";
    private static final String PREF_CFG_UPDATE_TIMESTAMP = ".helpers.CFG_UPDATE_TIMESTAMP";
    private static final String PREF_KEY_ACTIVITY_RUNNING = ".helpers.ACTIVITY_RUNNING";
    private static final String PREF_KEY_RESTORE_LAUNCHER = ".helpers.NEED_LAUNCHER_RESET";
    private static final String PREF_KEY_INTEGRATED_PROVISIONING_FLOW = ".helpers.INTEGRATED_PROVISIONING_FLOW";
    private static final String PREF_KEY_LAST_APP_UPDATE_STATE = ".helpers.LAST_APP_UPDATE_STATE";
    private static final String PREF_KEY_APP_START_TIME = ".helpers.APP_START_TIME";

    /**
     * Локальный флаг «киоск требуется» от команд сервера ({@code enableKiosk}/{@code disableKiosk},
     * действия геозон G5).
     *
     * <p>Команда <b>не меняет конфигурацию</b>: она лишь переопределяет её до противоположного
     * действия или до переустановки конфигурации администратором. Значение не секретное —
     * хранится в обычных настройках.
     */
    private static final String PREF_KEY_KIOSK_OVERRIDE = ".helpers.KIOSK_OVERRIDE";
    // This prefix is for the compatibility with a legacy package name
    private static String PACKAGE_NAME;

    private SharedPreferences sharedPreferences;
    private ServerConfig config;
    private ServerConfig oldConfig;
    private Map<String,ApplicationSetting> appSettings = new HashMap<>();
    private Set<String> allowedClasses = new HashSet<>();

    private static SettingsHelper instance;

    public static SettingsHelper getInstance(Context context) {
        if (instance == null) {
            instance = new SettingsHelper(context);
        }

        return instance;
    }

    public SettingsHelper(Context context) {
        PACKAGE_NAME = context.getPackageName();
        sharedPreferences = preferencesOf(context);
        initConfig();
    }

    /**
     * Возвращает хранилище настроек. Начиная с API 24 настройки живут в
     * device-protected storage (DE), чтобы лаунчер мог прочитать конфигурацию
     * сразу после загрузки, ещё до разблокировки пользователя (Direct Boot).
     *
     * <p>Хранилище выбирается здесь, а не вызывающим кодом: класс — singleton,
     * и его нельзя «привязать» к CE-хранилищу случайным контекстом.
     */
    private static SharedPreferences preferencesOf(Context context) {
        Context store = StorageHelper.storageContext(context);
        return store.getSharedPreferences(PACKAGE_NAME + PREFERENCES_ID, Context.MODE_PRIVATE);
    }

    /**
     * Имя файла настроек (для миграции CE → DE).
     *
     * <p>Имя вычисляется от переданного контекста, а не от статического {@code PACKAGE_NAME}:
     * метод вызывается из {@link kz.qurity.mdm.launcher.App#onCreate()} до создания экземпляра
     * {@link SettingsHelper}, когда {@code PACKAGE_NAME} ещё не инициализирован.
     */
    public static String preferencesName(Context context) {
        return context.getPackageName() + PREFERENCES_ID;
    }

    public void refreshConfig(Context context) {
        if (config == null) {
            sharedPreferences = preferencesOf(context);
            initConfig();
        }
    }

    private void initConfig() {
        try {
            if ( sharedPreferences.contains(PACKAGE_NAME + PREF_KEY_CONFIG) ) {
                ObjectMapper mapper = new ObjectMapper();
                config = mapper.readValue(
                        sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_CONFIG, "" ),
                        ServerConfig.class );
                updateAppSettingsMap(config);
                updateAllowedClassesSet(config);
            }
        } catch ( Exception e ) {
            e.printStackTrace();
        }
    }

    // Warning: this may return false if the launcher has been updated from older version
    public boolean isQrProvisioning() {
        return sharedPreferences.getBoolean(PACKAGE_NAME + PREF_QR_PROVISIONING, false);
    }

    public boolean setQrProvisioning(boolean value) {
        return sharedPreferences.edit().putBoolean(PACKAGE_NAME + PREF_QR_PROVISIONING, value).commit();
    }

    public boolean isIntegratedProvisioningFlow() {
        return sharedPreferences.getBoolean(PACKAGE_NAME + PREF_KEY_INTEGRATED_PROVISIONING_FLOW, false);
    }

    public boolean setIntegratedProvisioningFlow(boolean value) {
        return sharedPreferences.edit().putBoolean(PACKAGE_NAME + PREF_KEY_INTEGRATED_PROVISIONING_FLOW, value).commit();
    }

    public boolean isBaseUrlSet() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_BASE_URL, null ) != null;
    }

    /**
     * Настроено ли устройство: получена хотя бы одна конфигурация с сервера
     * (в настройках лежит ключ {@code CONFIG}).
     *
     * <p>Используется в Direct Boot для решения «можно ли поднимать push-канал до разблокировки».
     * В отличие от {@link #isBaseUrlSet()}, не зависит от явно сохранённого {@code BASE_URL}:
     * на устройствах, развёрнутых через QR/по умолчанию, базовый URL берётся из
     * {@code BuildConfig.BASE_URL} и в настройках может отсутствовать.
     *
     * <p>Метод сам перечитывает настройки, если конфигурация ещё не загружена
     * (singleton мог быть создан до её получения).
     */
    public boolean isConfigured(Context context) {
        refreshConfig(context);
        return config != null;
    }

    public String getBaseUrl() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_BASE_URL, BuildConfig.BASE_URL );
    }

    public boolean setBaseUrl( String baseUrl ) {
        return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_BASE_URL, baseUrl ).commit();
    }

    public String getSecondaryBaseUrl() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_SECONDARY_BASE_URL, BuildConfig.SECONDARY_BASE_URL );
    }

    public boolean setSecondaryBaseUrl( String secondaryBaseUrl ) {
        return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_SECONDARY_BASE_URL, secondaryBaseUrl ).commit();
    }

    public String getServerProject() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_SERVER_PROJECT, BuildConfig.SERVER_PROJECT );
    }

    public boolean setServerProject( String serverProject ) {
        return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_SERVER_PROJECT, serverProject ).commit();
    }

    public String getDeviceId() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_DEVICE_ID,"" );
    }

    public boolean setDeviceId( String deviceId ) {
        return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_DEVICE_ID, deviceId ).commit();
    }

    public String getExternalIp() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_IP_ADDRESS, "" );
    }

    public boolean setExternalIp( String externalIp ) {
        if (externalIp == null) {
            externalIp = "";
        }
        return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_IP_ADDRESS, externalIp ).commit();
    }

    public boolean isMainActivityRunning() {
        return sharedPreferences.getBoolean(PACKAGE_NAME + PREF_KEY_ACTIVITY_RUNNING, false );
    }

    public boolean setMainActivityRunning(boolean running) {
        return sharedPreferences.edit().putBoolean(PACKAGE_NAME + PREF_KEY_ACTIVITY_RUNNING, running ).commit();
    }

    public boolean isRestoreLauncher() {
        return sharedPreferences.getBoolean(PACKAGE_NAME + PREF_KEY_RESTORE_LAUNCHER, false);
    }

    public boolean setRestoreLauncher(boolean restore) {
        return sharedPreferences.edit().putBoolean(PACKAGE_NAME + PREF_KEY_RESTORE_LAUNCHER, restore ).commit();
    }

    public long getConfigUpdateTimestamp() {
        return sharedPreferences.getLong(PACKAGE_NAME + PREF_CFG_UPDATE_TIMESTAMP, 0);
    }

    public boolean setConfigUpdateTimestamp(long timestamp) {
        return sharedPreferences.edit().putLong(PACKAGE_NAME + PREF_CFG_UPDATE_TIMESTAMP, timestamp).commit();
    }

    public boolean setCreateOptionCustomer(String customer) {
        if (customer == null) {
            return sharedPreferences.edit().remove(PACKAGE_NAME + PREF_KEY_CUSTOMER).commit();
        } else {
            return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_CUSTOMER, customer ).commit();
        }
    }

    public String getCreateOptionCustomer() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_CUSTOMER, null);
    }

    public boolean setDeviceIdUse(String deviceIdUse) {
        if (deviceIdUse == null) {
            return sharedPreferences.edit().remove(PACKAGE_NAME + PREF_KEY_DEVICE_ID_USE).commit();
        } else {
            return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_DEVICE_ID_USE, deviceIdUse ).commit();
        }
    }

    public String getDeviceIdUse() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_DEVICE_ID_USE, null);
    }

    /**
     * APN из QR-кода развёртывания (JSON, как пришёл в extras). Хранится <b>до</b> первой
     * синхронизации: применяется {@code ApnBootstrapManager} как override APN, чтобы устройство
     * подняло мобильные данные и дошло до сервера. Пароль внутри — поэтому значение
     * <b>никогда</b> не логируется ({@code 04-security-mdm.md} §1.2).
     */
    public boolean setQrApnJson(String json) {
        if (json == null) {
            return sharedPreferences.edit().remove(PACKAGE_NAME + PREF_KEY_QR_APN).commit();
        }
        return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_QR_APN, json).commit();
    }

    /** APN из QR (см. {@link #setQrApnJson}); {@code null} — в QR его не передавали. */
    public String getQrApnJson() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_QR_APN, null);
    }

    /** Значение флага роуминга из QR ({@code "true"}) — применяется до первой синхронизации. */
    public boolean setQrDataRoaming(String value) {
        if (value == null) {
            return sharedPreferences.edit().remove(PACKAGE_NAME + PREF_KEY_QR_DATA_ROAMING).commit();
        }
        return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_QR_DATA_ROAMING, value).commit();
    }

    /** Флаг роуминга из QR; {@code null} — не передавали. */
    public String getQrDataRoaming() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_QR_DATA_ROAMING, null);
    }

    public boolean setLastAppUpdateState(boolean lastAppUpdateState) {
        return sharedPreferences.edit().putBoolean(PACKAGE_NAME + PREF_KEY_LAST_APP_UPDATE_STATE, lastAppUpdateState).commit();
    }

    public boolean getLastAppUpdateState() {
        return sharedPreferences.getBoolean(PACKAGE_NAME + PREF_KEY_LAST_APP_UPDATE_STATE, false);
    }

    public boolean setAppStartTime(long time) {
        return sharedPreferences.edit().putLong(PACKAGE_NAME + PREF_KEY_APP_START_TIME, time).commit();
    }

    public long getAppStartTime() {
        return sharedPreferences.getLong(PACKAGE_NAME + PREF_KEY_APP_START_TIME, 0);
    }

    /**
     * Переопределение «киоск требуется» командой сервера.
     *
     * @param value {@code TRUE} — включить киоск, {@code FALSE} — выключить,
     *              {@code null} — снять переопределение (режим определяется конфигурацией)
     */
    public boolean setKioskOverride(Boolean value) {
        if (value == null) {
            return sharedPreferences.edit().remove(PACKAGE_NAME + PREF_KEY_KIOSK_OVERRIDE).commit();
        }
        return sharedPreferences.edit()
                .putBoolean(PACKAGE_NAME + PREF_KEY_KIOSK_OVERRIDE, value.booleanValue()).commit();
    }

    /**
     * Значение переопределения киоска, выставленного командой сервера.
     *
     * @return {@code null}, если переопределения нет — режим определяется конфигурацией
     */
    public Boolean getKioskOverride() {
        String key = PACKAGE_NAME + PREF_KEY_KIOSK_OVERRIDE;
        if (!sharedPreferences.contains(key)) {
            return null;
        }
        return sharedPreferences.getBoolean(key, false);
    }

    public boolean setCreateOptionConfigName(String configName) {
        if (configName == null) {
            return sharedPreferences.edit().remove(PACKAGE_NAME + PREF_KEY_CONFIG_NAME).commit();
        } else {
            return sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_CONFIG_NAME, configName ).commit();
        }
    }

    public String getCreateOptionConfigName() {
        return sharedPreferences.getString(PACKAGE_NAME + PREF_KEY_CONFIG_NAME, null);
    }

    public boolean setCreateOptionGroup(Set<String> group) {
        if (group == null) {
            return sharedPreferences.edit().remove(PACKAGE_NAME + PREF_KEY_GROUP).commit();
        } else {
            return sharedPreferences.edit().putStringSet(PACKAGE_NAME + PREF_KEY_GROUP, group).commit();
        }
    }

    public Set<String> getCreateOptionGroup() {
        return sharedPreferences.getStringSet(PACKAGE_NAME + PREF_KEY_GROUP, null);
    }

    public void updateConfig( ServerConfig config ) {
        try {
            ObjectMapper objectMapper = new ObjectMapper();
            sharedPreferences.edit().putString(PACKAGE_NAME + PREF_KEY_CONFIG, objectMapper.writeValueAsString( config ) ).commit();
        } catch ( Exception e ) {
            e.printStackTrace();
            // Do not apply changes when there's an error while writing settings
            return;
        }
        updateAppSettingsMap(config);
        updateAllowedClassesSet(config);
        this.oldConfig = this.config;
        this.config = config;
    }

    public ServerConfig getConfig() {
        return config;
    }

    public void removeRemoteFile(RemoteFile remoteFile) {
        Iterator<RemoteFile> it = config.getFiles().iterator();
        while (it.hasNext()) {
            RemoteFile file = it.next();
            if ( file.getPath().equals( remoteFile.getPath() ) ) {
                it.remove();
                updateConfig(config);
                return;
            }
        }
    }

    public void removeApplication(Application application) {
        Iterator<Application> it = config.getApplications().iterator();
        while (it.hasNext()) {
            Application app = it.next();
            if (app.getPkg().equals(application.getPkg())) {
                it.remove();
                updateConfig(config);
                return;
            }
        }
    }

    public void removeApplicationUrl(Application application) {
        Iterator<Application> it = config.getApplications().iterator();
        while (it.hasNext()) {
            Application app = it.next();
            if (app.getPkg().equals(application.getPkg())) {
                app.setUrl(null);
                updateConfig(config);
                return;
            }
        }
    }

    private void updateAppSettingsMap(ServerConfig config) {
        if (config == null || config.getApplicationSettings() == null) {
            return;
        }
        Map<String, ApplicationSetting> merged =
                buildMergedAppSettings(config.getApplicationSettings(), appSettings);
        appSettings.clear();
        appSettings.putAll(merged);
    }

    /**
     * Эффективная карта настроек для синхронизации конфигурации (техдолг №45.2, вариант C).
     *
     * <p>Состав настроек задаёт конфигурация, но значение, выставленное на устройстве, сохраняется,
     * если оно новее и настройка не помечена «только чтение» (см. {@link AppSettingsMergePolicy}).
     * Метод статический и без Android-зависимостей — проверяется JVM-тестом.
     */
    public static Map<String, ApplicationSetting> buildMergedAppSettings(
            List<ApplicationSetting> fromServer, Map<String, ApplicationSetting> localMap) {
        return AppSettingsMergePolicy.merge(fromServer, localMap);
    }

    private void updateAllowedClassesSet(ServerConfig config) {
        if (config == null || config.getAllowedClasses() == null) {
            return;
        }
        String[] allowedClassesList = config.getAllowedClasses().split(",");
        for (int n = 0; n < allowedClassesList.length; n++) {
            allowedClassesList[n] = allowedClassesList[n].trim();
        }
        // Is it thread-safe? Hopefully yes
        allowedClasses = new HashSet<>(Arrays.asList(allowedClassesList));
    }

    public String getAppPreference(String packageId, String attr) {
        String key = packageId + "." + attr;
        ApplicationSetting setting = appSettings.get(key);
        if (setting == null) {
            return null;
        }
        return setting.getValue();
    }

    /**
     * Снимок фактических значений «Настроек приложений» (обратная запись, техдолг №45).
     *
     * <p>Возвращается копия записей, отсортированная по ключу {@code <packageId>.<имя>}: JSON
     * отчёта устройства должен быть стабильным, иначе каждое отправление выглядело бы как
     * «изменение» при сравнении.
     */
    public List<ApplicationSetting> getAppSettings() {
        List<ApplicationSetting> result = new ArrayList<>(appSettings.values());
        Collections.sort(result, (left, right) -> {
            String leftKey = left.getPackageId() + "." + left.getName();
            String rightKey = right.getPackageId() + "." + right.getName();
            return leftKey.compareTo(rightKey);
        });
        return result;
    }

    public boolean setAppPreference(String packageId, String attr, String value) {
        String key = packageId + "." + attr;
        ApplicationSetting setting = appSettings.get(key);
        if (setting == null) {
            setting = new ApplicationSetting();
            setting.setPackageId(packageId);
            setting.setName(attr);
            setting.setType(1);     // 1 is string (default value)
            setting.setReadOnly(false);
            appSettings.put(key, setting);
        }
        if (setting.isReadOnly()) {
            return false;
        }
        setting.setValue(value);
        setting.setLastUpdate(System.currentTimeMillis());
        return true;
    }

    /**
     * Настройки пакета объявлены актуальными (обратная запись, техдолг №45).
     *
     * <p>Раньше здесь был {@code TODO}: значения, выставленные приложением через SDK, никуда
     * не уходили, а администратор их не видел. Теперь снимок настроек уезжает на сервер штатным
     * отчётом устройства ({@code POST /rest/public/sync/info} → {@code devices.info}), а здесь
     * обновляется {@code lastUpdate} — панель видит, когда значение менялось в последний раз.
     *
     * <p>Немедленную отправку отчёта инициирует вызывающая сторона ({@code PluginApiService}),
     * т.к. планирование фоновой работы требует {@code Context} (правила {@code 01-android-client.md} §1.1).
     */
    public void commitAppPreferences(String packageId) {
        if (packageId == null) {
            return;
        }
        long now = System.currentTimeMillis();
        for (ApplicationSetting setting : appSettings.values()) {
            if (packageId.equals(setting.getPackageId())) {
                setting.setLastUpdate(now);
            }
        }
    }

    public Set<String> getAllowedClasses() {
        return allowedClasses;
    }
}
