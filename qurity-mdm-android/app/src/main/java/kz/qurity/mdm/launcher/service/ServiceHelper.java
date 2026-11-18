/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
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

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.ConfigUpdater;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.pro.service.CheckForegroundAppAccessibilityService;
import kz.qurity.mdm.launcher.pro.service.CheckForegroundApplicationService;
import kz.qurity.mdm.launcher.util.AccessibilityServiceHelper;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.StorageHelper;

import org.eclipse.paho.android.service.MqttAndroidClient;

import java.net.URL;

import static android.content.Context.MODE_PRIVATE;

public class ServiceHelper {
    public static void startServices(Context context) {
        // Start Push service
        String pushOptions = null;
        int keepaliveTime = Const.DEFAULT_PUSH_ALARM_KEEPALIVE_TIME_SEC;
        SettingsHelper settingsHelper = SettingsHelper.getInstance(context);
        if (settingsHelper != null && settingsHelper.getConfig() != null) {
            pushOptions = settingsHelper.getConfig().getPushOptions();
            Integer newKeepaliveTime = settingsHelper.getConfig().getKeepaliveTime();
            if (newKeepaliveTime != null && newKeepaliveTime >= 30) {
                keepaliveTime = newKeepaliveTime;
            }
        }
        if (BuildConfig.MQTT_SERVICE_FOREGROUND && BuildConfig.ENABLE_PUSH && pushOptions != null &&
                (pushOptions.equals(ServerConfig.PUSH_OPTIONS_MQTT_WORKER)
                        || pushOptions.equals(ServerConfig.PUSH_OPTIONS_MQTT_ALARM))) {
            try {
                URL url = new URL(settingsHelper.getBaseUrl());
                // Broadcast receivers are not allowed to bind to services
                // Therefore we start a service, and it binds to itself using
                // PushNotificationMqttWrapper.getInstance().connect()
                Intent serviceStartIntent = new Intent();
                serviceStartIntent.setClassName(context, MqttAndroidClient.SERVICE_NAME);
                serviceStartIntent.putExtra(MqttAndroidClient.EXTRA_START_AT_BOOT, true);
                serviceStartIntent.putExtra(MqttAndroidClient.EXTRA_DOMAIN, url.getHost());
                serviceStartIntent.putExtra(MqttAndroidClient.EXTRA_KEEPALIVE_TIME, keepaliveTime);
                serviceStartIntent.putExtra(MqttAndroidClient.EXTRA_PUSH_OPTIONS, pushOptions);
                serviceStartIntent.putExtra(MqttAndroidClient.EXTRA_DEVICE_ID, settingsHelper.getDeviceId());
                Object service = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ?
                        context.startForegroundService(serviceStartIntent) :
                        context.startService(serviceStartIntent);
                Log.i(Const.LOG_TAG, "Starting Push service from BootReceiver");
            } catch (Exception e) {
                // НЕ глотаем молча: без явного лога сбой запуска сервиса не виден в logcat
                // (printStackTrace уходит в System.err без тега QurityMDM).
                Log.w(Const.LOG_TAG, "Failed to start Push service: " + e.getMessage(), e);
            }
        } else {
            Log.i(Const.LOG_TAG, "Push service not started: pushOptions=" + pushOptions
                    + ", ENABLE_PUSH=" + BuildConfig.ENABLE_PUSH
                    + ", MQTT_SERVICE_FOREGROUND=" + BuildConfig.MQTT_SERVICE_FOREGROUND);
        }

        // Start required services here instead of MainActivity (because it's not running)
        // Notice: some devices do not allow starting background services from boot receiver
        // java.lang.IllegalStateException
        // Not allowed to start service Intent { cmp=kz.qurity.mdm.launcher/.service.StatusControlService }: app is in background
        // Let's just ignore these exceptions for now
        SharedPreferences preferences = StorageHelper.storageContext(context.getApplicationContext())
                .getSharedPreferences(Const.PREFERENCES, MODE_PRIVATE);
        // Программное включение собственного accessibility-сервиса (B3): без него команда
        // «снимок экрана» не выполнится (takeScreenshot доступен только подключённому сервису).
        // Делаем это при каждой инициализации, чтобы сервис не остался выключенным после
        // factory reset / ручной правки настроек / обновления уже развёрнутого устройства.
        // В locked-режиме Settings.Secure лежит в CE и недоступно — попытку откладываем,
        // иначе пришлось бы писать WARN в лог на каждой загрузке.
        if (StorageHelper.isUserUnlocked(context)) {
            AccessibilityServiceHelper.ensureEnabled(context);
        }

        // Foreground apps checks are not available in a free version: services are the stubs
        if (preferences.getInt(Const.PREFERENCES_USAGE_STATISTICS, Const.PREFERENCES_OFF) == Const.PREFERENCES_ON) {
            try {
                context.startService(new Intent(context, CheckForegroundApplicationService.class));
            } catch (Exception e) {
                Log.w(Const.LOG_TAG, "Failed to start CheckForegroundApplicationService", e);
            }
        }
        if (preferences.getInt(Const.PREFERENCES_ACCESSIBILITY_SERVICE, Const.PREFERENCES_OFF) == Const.PREFERENCES_ON) {
            try {
                context.startService(new Intent(context, CheckForegroundAppAccessibilityService.class));
            } catch (Exception e) {
                Log.w(Const.LOG_TAG, "Failed to start CheckForegroundAppAccessibilityService", e);
            }
        }
        try {
            context.startService(new Intent(context, StatusControlService.class));
            Log.i(Const.LOG_TAG, "Starting StatusControlService");
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to start StatusControlService", e);
        }

        // Send pending logs to server
        RemoteLogger.sendLogsToServer(context);

        // Локальная БД и внешнее хранилище доступны только после разблокировки (CE):
        // до неё не запускаем тяжёлые операции, которые к ним обращаются.
        if (StorageHelper.isUserUnlocked(context)) {
            ConfigUpdater.forceConfigUpdate(context);
        } else {
            Log.i(Const.LOG_TAG, "ServiceHelper: user locked, deferring config update");
        }
    }
}
