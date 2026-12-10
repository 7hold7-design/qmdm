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

package kz.qurity.mdm.launcher.service;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Process;
import android.util.Log;

import androidx.annotation.Nullable;

import kz.qurity.mdm.IMdmApi;
import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.RemoteLogItem;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.util.DeviceInfoProvider;
import kz.qurity.mdm.launcher.util.PluginApiAccessPolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;
import kz.qurity.mdm.launcher.worker.SendDeviceInfoWorker;

public class PluginApiService extends Service {
    // Data keys
    public static final String KEY_SERVER_HOST = "SERVER_HOST";
    public static final String KEY_SECONDARY_SERVER_HOST = "SECONDARY_SERVER_HOST";
    public static final String KEY_SERVER_PATH = "SERVER_PATH";
    public static final String KEY_DEVICE_ID = "DEVICE_ID";
    public static final String KEY_CUSTOM_1 = "CUSTOM_1";
    public static final String KEY_CUSTOM_2 = "CUSTOM_2";
    public static final String KEY_CUSTOM_3 = "CUSTOM_3";
    public static final String KEY_IMEI = "IMEI";
    public static final String KEY_SERIAL = "SERIAL";
    public static final String KEY_IS_MANAGED = "IS_MANAGED";
    public static final String KEY_IS_KIOSK = "IS_KIOSK";
    public static final String KEY_ERROR = "ERROR";

    @Override
    public void onCreate() {
        super.onCreate();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }

    private final IMdmApi.Stub mBinder = new IMdmApi.Stub() {

        /**
         * Проверка, что вызов действует от имени «своего» пакета (техдолг №30).
         *
         * <p>Сервис экспортирован (так задумано SDK: приложения подключаются неявным
         * интентом с {@code setPackage(Const.PACKAGE)}), а подписи у сторонних
         * потребителей свои — поэтому {@code protectionLevel="signature"} отсечёт их
         * молча. Зато {@code packageId} приходит аргументом, и без проверки любое
         * приложение могло писать настройки за другое. Легитимные потребители передают
         * {@code context.getPackageName()}, так что проверка для них невидима.
         */
        private boolean mayActFor(String packageId, String method) {
            final int callingUid = Binder.getCallingUid();
            final String[] packagesForUid = PluginApiService.this.getPackageManager()
                    .getPackagesForUid(callingUid);
            final boolean allowed = PluginApiAccessPolicy.canActForPackage(
                    callingUid,
                    Process.myUid(),
                    packageId,
                    PluginApiAccessPolicy.ownsPackage(packagesForUid, packageId));
            if (!allowed) {
                // Не пишем сам packageId в лог (недоверенный ввод, 04-security-mdm.md §1.2).
                Log.w(Const.LOG_TAG, "PluginApiService." + method
                        + " rejected: caller uid " + callingUid + " does not own the requested package");
            }
            return allowed;
        }

        @Override
        public int getVersion() {
            // 1.1.3
            return 113;
        }

        /**
         * Чтение конфигурации <b>без ключа</b> (техдолг №33).
         *
         * <p>Закрыт для сторонних приложений: метод отдавал URL сервера, device ID
         * и флаги киоска/менеджмента кому угодно. Теперь — только нашему процессу
         * (в т.ч. приложениям с тем же {@code sharedUserId} и подписью), а внешним
         * потребителям остаётся аутентифицированный {@link #queryPrivilegedConfig(String)}.
         */
        @Override
        public Bundle queryConfig() {
            final int callingUid = Binder.getCallingUid();
            if (!PluginApiAccessPolicy.canCallQueryConfig(callingUid, Process.myUid())) {
                Log.w(Const.LOG_TAG, "PluginApiService.queryConfig rejected: caller uid "
                        + callingUid + " must use queryPrivilegedConfig(apiKey)");
                return null;
            }
            return queryPrivilegedConfig(null);
        }

        @Override
        public Bundle queryPrivilegedConfig(String apiKey) {
            SettingsHelper settingsHelper = SettingsHelper.getInstance(PluginApiService.this);
            if ( settingsHelper.getConfig() == null ) {
                // This shouldn't happen!
                return null;
            } else {
                Bundle bundle = new Bundle();
                bundle.putString(KEY_SERVER_HOST, settingsHelper.getBaseUrl());
                bundle.putString(KEY_SECONDARY_SERVER_HOST, settingsHelper.getSecondaryBaseUrl());
                bundle.putString(KEY_SERVER_PATH, settingsHelper.getServerProject());
                bundle.putString(KEY_DEVICE_ID, settingsHelper.getDeviceId());
                bundle.putBoolean(KEY_IS_MANAGED, Utils.isDeviceOwner(PluginApiService.this));
                bundle.putBoolean(KEY_IS_KIOSK, ProUtils.isKioskModeRunning(PluginApiService.this));
                if (settingsHelper.getConfig().getCustom1() != null) {
                    bundle.putString(KEY_CUSTOM_1, settingsHelper.getConfig().getCustom1());
                }
                if (settingsHelper.getConfig().getCustom2() != null) {
                    bundle.putString(KEY_CUSTOM_2, settingsHelper.getConfig().getCustom2());
                }
                if (settingsHelper.getConfig().getCustom3() != null) {
                    bundle.putString(KEY_CUSTOM_3, settingsHelper.getConfig().getCustom3());
                }
                if (apiKey != null) {
                    if (apiKey.equals(BuildConfig.LIBRARY_API_KEY)) {
                        // IMEI and serial are set only to authorized requests
                        bundle.putString(KEY_IMEI, DeviceInfoProvider.getImei(PluginApiService.this));
                        bundle.putString(KEY_SERIAL, DeviceInfoProvider.getSerialNumber());
                    } else {
                        bundle.putString(KEY_ERROR, "KEY_NOT_MATCH");
                    }
                }

                return bundle;
            }
        }

        @Override
        public void log(long timestamp, int level, String packageId, String message) {
            if (!mayActFor(packageId, "log")) {
                return;
            }
            Log.i(Const.LOG_TAG, "Got a log item from " + packageId);
            RemoteLogItem item = new RemoteLogItem();
            item.setTimestamp(timestamp);
            item.setLogLevel(level);
            item.setPackageId(packageId);
            item.setMessage(message);
            RemoteLogger.postLog(PluginApiService.this, item);
        }

        @Override
        public String queryAppPreference(String packageId, String attr) {
            if (!mayActFor(packageId, "queryAppPreference")) {
                return null;
            }
            SettingsHelper settingsHelper = SettingsHelper.getInstance(PluginApiService.this);
            if ( settingsHelper.getConfig() == null ) {
                // This shouldn't happen!
                return null;
            }
            return settingsHelper.getAppPreference(packageId, attr);
        }

        @Override
        public boolean setAppPreference(String packageId, String attr, String value) {
            if (!mayActFor(packageId, "setAppPreference")) {
                return false;
            }
            SettingsHelper settingsHelper = SettingsHelper.getInstance(PluginApiService.this);
            if ( settingsHelper.getConfig() == null ) {
                // This shouldn't happen!
                return false;
            }
            return settingsHelper.setAppPreference(packageId, attr, value);
        }

        @Override
        public void commitAppPreferences(String packageId) {
            if (!mayActFor(packageId, "commitAppPreferences")) {
                return;
            }
            SettingsHelper settingsHelper = SettingsHelper.getInstance(PluginApiService.this);
            if ( settingsHelper.getConfig() == null ) {
                // This shouldn't happen!
                return;
            }
            settingsHelper.commitAppPreferences(packageId);
            // Обратная запись (техдолг №45): отправляем снимок настроек на сервер сейчас, а не
            // «когда-нибудь» — разовым запуском штатного отчёта устройства (WorkManager,
            // внутри воркера — primary → secondary). Значения попадут в devices.info.
            SendDeviceInfoWorker.scheduleOnce(PluginApiService.this);
            Log.i(Const.LOG_TAG, "App preferences committed, device info send scheduled");
        }

        @Override
        public void setCustom(int number, String value) {
            SettingsHelper settingsHelper = SettingsHelper.getInstance(PluginApiService.this);
            if ( settingsHelper.getConfig() == null ) {
                // This shouldn't happen!
                return;
            }
            switch (number) {
                case 1:
                    settingsHelper.getConfig().setCustom1(value);
                    break;
                case 2:
                    settingsHelper.getConfig().setCustom2(value);
                    break;
                case 3:
                    settingsHelper.getConfig().setCustom3(value);
                    break;
            }
        }
    };
}
