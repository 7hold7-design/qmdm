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

package kz.qurity.mdm.launcher.worker;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.ConfigUpdater;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.PushMessage;
import kz.qurity.mdm.launcher.json.PushResponse;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.server.ServerService;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.util.PushNotificationMqttWrapper;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.ResponseUtils;
import kz.qurity.mdm.launcher.util.StorageHelper;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import retrofit2.Response;

public class PushNotificationWorker extends Worker {

    // Minimal interval is 15 minutes as per docs
    public static final int FIRE_PERIOD_MINS = 15;

    // Interval to update configuration to avoid losing device due to push failure
    public static final long CONFIG_UPDATE_INTERVAL = 6 * 3600000l;

    private static final String WORK_TAG_PERIODIC = "kz.qurity.mdm.launcher.WORK_TAG_PUSH_PERIODIC";

    public static void schedule(Context context) {
        RemoteLogger.log(context, Const.LOG_DEBUG, "Push notifications enqueued: " + FIRE_PERIOD_MINS + " mins");
        PeriodicWorkRequest queryRequest =
                new PeriodicWorkRequest.Builder(PushNotificationWorker.class, FIRE_PERIOD_MINS, TimeUnit.MINUTES)
                        .addTag(Const.WORK_TAG_COMMON)
                        .build();
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniquePeriodicWork(WORK_TAG_PERIODIC, ExistingPeriodicWorkPolicy.REPLACE, queryRequest);
    }

    private Context context;
    private SettingsHelper settingsHelper;

    public PushNotificationWorker(
            @NonNull final Context context,
            @NonNull WorkerParameters params) {
        super(context, params);
        this.context = context;
        settingsHelper = SettingsHelper.getInstance(context);
    }

    @Override
    // This is running in a background thread by WorkManager
    public Result doWork() {
        // Direct Boot: до разблокировки CE-хранилище (БД/внешнее) недоступно — не работаем.
        if (!StorageHelper.isUserUnlocked(context)) {
            return Result.success();
        }
        if (settingsHelper == null || settingsHelper.getConfig() == null) {
            return Result.failure();
        }

        String pushOptions = settingsHelper.getConfig().getPushOptions();

        if (pushOptions.equals(ServerConfig.PUSH_OPTIONS_MQTT_WORKER) ||
                pushOptions.equals(ServerConfig.PUSH_OPTIONS_MQTT_ALARM)) {
            // Note: MQTT client is automatically reconnected if connection is broken during launcher running,
            // and re-initializing it may cause looped errors
            // In particular, MQTT client is reconnected after turning Wi-Fi off and back on.
            // Re-connection of MQTT client at Qurity MDM startup is implemented in MainActivity
            // So by now, just request configuration update some times per day to avoid "device lost" issues
            boolean mqttOk = doMqttWork();
            // СТРАХОВКА — штатный short-polling контура устройств. Если MQTT-канал недоступен
            // (сеть теряет SYN к нестандартному порту брокера, порт/брокер закрыт), команды и
            // «configUpdated» иначе НЕ доедут до устройства вообще — панель выглядела бы так,
            // будто конфигурация обновляется «только вручную» (дефект на RF8N90KMN9J, 2026-11-30).
            // Сервер отдаёт только команды в статусе PENDING и помечает их SENT при выдаче,
            // поэтому дублирования с MQTT-каналом на уровне контура не возникает.
            boolean pollOk = doPollingWork();
            return (mqttOk || pollOk) ? Result.success() : Result.failure();
        } else {
            // PUSH_OPTIONS_POLLING by default
            return doPollingWork() ? Result.success() : Result.failure();
        }
    }

    // Query server for incoming messages each 15 minutes
    private boolean doPollingWork() {
        ServerService serverService = ServerServiceKeeper.getServerServiceInstance(context);
        ServerService secondaryServerService = ServerServiceKeeper.getSecondaryServerServiceInstance(context);
        Response<PushResponse> response = null;

        RemoteLogger.log(context, Const.LOG_DEBUG, "Querying push notifications");
        try {
            response = serverService.
                    queryPushNotifications(settingsHelper.getServerProject(), settingsHelper.getDeviceId()).execute();
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Failed to query push notifications: " + e.getMessage());
            e.printStackTrace();
        }

        try {
            if (response == null) {
                response = secondaryServerService.
                        queryPushNotifications(settingsHelper.getServerProject(), settingsHelper.getDeviceId()).execute();
            }

            // ResponseUtils защищает от null: response (оба сервера упали) и body (пустой ответ).
            PushResponse pushResponse = ResponseUtils.body(response);
            if ( pushResponse != null ) {
                if ( Const.STATUS_OK.equals( pushResponse.getStatus() ) && pushResponse.getData() != null ) {
                    // Фильтруем только ПОВТОРНЫЕ запросы обновления конфигурации: их
                    // действительно достаточно одного (несколько обновлений подряд
                    // бессмысленны — конфигурация всё равно читается заново).
                    //
                    // Остальные типы НЕ схлопываются. Это принципиально для удалённой
                    // поддержки (B3): каждая команда несёт свой {@code artifactId}, и
                    // «оставить одну из двух» значило бы, что вторая запись навсегда
                    // останется в статусе «ожидает устройство».
                    List<PushMessage> messages = new ArrayList<>();
                    boolean configUpdatedSeen = false;
                    for (PushMessage message : pushResponse.getData()) {
                        if (PushMessage.TYPE_CONFIG_UPDATED.equals(message.getMessageType())) {
                            if (configUpdatedSeen) {
                                continue;
                            }
                            configUpdatedSeen = true;
                        }
                        messages.add(message);
                    }
                    for (PushMessage message : messages) {
                        PushNotificationProcessor.process(message, context);
                    }
                    return true;
                } else {
                    return false;
                }
            }
        } catch ( Exception e ) {
            e.printStackTrace();
        }

        return false;
    }

    // Periodic configuration update requests
    private boolean doMqttWork() {
        int configKeepalive = PushNotificationMqttWrapper.computeConfigKeepalive(context);
        int currentKeepalive = PushNotificationMqttWrapper.getInstance().getCurrentKeepalive();

        if (currentKeepalive > 0 && currentKeepalive != configKeepalive) {
            RemoteLogger.log(context, Const.LOG_INFO,
                    "MQTT keepalive mismatch " + currentKeepalive + " != " + configKeepalive + ", reconnecting");
            mqttReconnect();
            return true;
        }

        if (PushNotificationMqttWrapper.getInstance().checkPingDeath()) {
            RemoteLogger.log(context, Const.LOG_INFO, "MQTT ping death detected, reconnecting!");
            mqttReconnect();
        }

        long lastConfigUpdateTimestamp = settingsHelper.getConfigUpdateTimestamp();
        long now = System.currentTimeMillis();
        if (lastConfigUpdateTimestamp == 0) {
            settingsHelper.setConfigUpdateTimestamp(now);
            return true;
        }
        if (lastConfigUpdateTimestamp + CONFIG_UPDATE_INTERVAL > now) {
            return true;
        }
        RemoteLogger.log(context, Const.LOG_DEBUG, "Forcing configuration update");
        settingsHelper.setConfigUpdateTimestamp(now);
        ConfigUpdater.forceConfigUpdate(context);
        return true;
    }

    // We assume we're running in the background!
    // https://stackoverflow.com/questions/57552955/is-possible-backgroundworker-dowork-in-main-thread
    private void mqttReconnect() {
        int keepaliveTime = Const.DEFAULT_PUSH_ALARM_KEEPALIVE_TIME_SEC;
        String pushOptions = settingsHelper.getConfig().getPushOptions();
        Integer newKeepaliveTime = settingsHelper.getConfig().getKeepaliveTime();
        if (newKeepaliveTime != null && newKeepaliveTime >= 30) {
            keepaliveTime = newKeepaliveTime;
        }
        try {
            PushNotificationMqttWrapper.getInstance().disconnect(context);
            Thread.sleep(5000);
            URL url = new URL(settingsHelper.getBaseUrl());
            PushNotificationMqttWrapper.getInstance().connect(context, url.getHost(), BuildConfig.MQTT_PORT,
                    pushOptions, keepaliveTime, settingsHelper.getDeviceId(), null, null);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_DEBUG, "Reconnection failure: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
