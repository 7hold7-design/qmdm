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
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.concurrent.TimeUnit;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.DeviceInfo;
import kz.qurity.mdm.launcher.server.ServerService;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.util.DeviceInfoProvider;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.ResponseUtils;
import kz.qurity.mdm.launcher.util.StorageHelper;

import okhttp3.ResponseBody;
import retrofit2.Response;

/**
 * Отправка device info на сервер.
 *
 * <p>Заменяет устаревший {@code task/SendDeviceInfoTask} ({@code AsyncTask}) и вложенный
 * {@code MainActivity.SendDeviceInfoWorker}: раньше одна и та же сетевая операция была
 * продублирована в двух местах. Теперь это единый {@link Worker} с двумя режимами:
 * <ul>
 *   <li>{@link #scheduleOnce(Context)} — разовая отправка после применения конфигурации
 *       (эквивалент прежнего {@code MainActivity.sendDeviceInfoAfterReconfigure()});</li>
 *   <li>{@link #schedulePeriodic(Context)} — периодическая отправка (heartbeat), прежний
 *       {@code MainActivity.scheduleDeviceInfoSending()}.</li>
 * </ul>
 *
 * <p>Паттерн «primary → secondary» соблюдён: при ошибке основного сервера запрос повторяется
 * на вторичный адрес (см. {@code .clinerules/01-android-client.md} §2.4–2.5).
 */
public class SendDeviceInfoWorker extends Worker {

    // Periodic heartbeat period (может быть задан только >= 15 минут)
    public static final int FIRE_PERIOD_MINS = 15;

    private static final String WORK_TAG_DEVICE_INFO_PERIODIC =
            "kz.qurity.mdm.launcher.WORK_TAG_DEVICEINFO";
    private static final String WORK_TAG_DEVICE_INFO_ONCE =
            "kz.qurity.mdm.launcher.WORK_TAG_DEVICEINFO_ONCE";

    /** Разовые/периодические работы требуют сети. */
    private static Constraints networkConstraints() {
        return new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();
    }

    /** Разовая отправка device info (например, после применения конфигурации). */
    public static void scheduleOnce(Context context) {
        Context app = context.getApplicationContext();
        OneTimeWorkRequest request =
                new OneTimeWorkRequest.Builder(SendDeviceInfoWorker.class)
                        .addTag(Const.WORK_TAG_COMMON)
                        .setConstraints(networkConstraints())
                        .build();
        Log.i(Const.LOG_TAG, "SendDeviceInfoWorker: one-time send scheduled");
        WorkManager.getInstance(app)
                .enqueueUniqueWork(WORK_TAG_DEVICE_INFO_ONCE, ExistingWorkPolicy.REPLACE, request);
    }

    /** Периодическая отправка device info (heartbeat). */
    public static void schedulePeriodic(Context context) {
        Context app = context.getApplicationContext();
        PeriodicWorkRequest request =
                new PeriodicWorkRequest.Builder(SendDeviceInfoWorker.class, FIRE_PERIOD_MINS, TimeUnit.MINUTES)
                        .addTag(Const.WORK_TAG_COMMON)
                        .setInitialDelay(FIRE_PERIOD_MINS, TimeUnit.MINUTES)
                        .setConstraints(networkConstraints())
                        .build();
        Log.i(Const.LOG_TAG, "SendDeviceInfoWorker: periodic send scheduled (" + FIRE_PERIOD_MINS + " mins)");
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                WORK_TAG_DEVICE_INFO_PERIODIC, ExistingPeriodicWorkPolicy.REPLACE, request);
    }

    private Context context;
    private SettingsHelper settingsHelper;

    public SendDeviceInfoWorker(
            @NonNull final Context context,
            @NonNull WorkerParameters params) {
        super(context, params);
        this.context = context;
        this.settingsHelper = SettingsHelper.getInstance(context);
    }

    @Override
    // This is running in a background thread by WorkManager
    public Result doWork() {
        // Direct Boot: до разблокировки CE-хранилище (внешняя память, список приложений) недоступно.
        if (!StorageHelper.isUserUnlocked(context)) {
            return Result.success();
        }
        if (settingsHelper == null || settingsHelper.getConfig() == null) {
            return Result.failure();
        }

        DeviceInfo deviceInfo = DeviceInfoProvider.getDeviceInfo(context, true, true);
        if (deviceInfo == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "SendDeviceInfo: failed to build device info");
            return Result.failure();
        }

        ServerService serverService = ServerServiceKeeper.getServerServiceInstance(context);
        ServerService secondaryServerService = ServerServiceKeeper.getSecondaryServerServiceInstance(context);
        Response<ResponseBody> response = null;

        try {
            response = serverService.sendDevice(settingsHelper.getServerProject(), deviceInfo).execute();
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "SendDeviceInfo: primary send failed: " + e.getMessage());
        }

        if (response == null) {
            try {
                response = secondaryServerService.sendDevice(settingsHelper.getServerProject(), deviceInfo).execute();
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN, "SendDeviceInfo: secondary send failed: " + e.getMessage());
            }
        }

        if (ResponseUtils.isSuccessful(response)) {
            // Запоминаем внешний IP устройства для диагностики (см. Const.HEADER_IP_ADDRESS)
            settingsHelper.setExternalIp(response.headers().get(Const.HEADER_IP_ADDRESS));
            Log.i(Const.LOG_TAG, "SendDeviceInfo: device info sent successfully (HTTP "
                    + ResponseUtils.code(response) + ")");
            return Result.success();
        }

        // Временный сбой (сеть/сервер) — повторим позже с экспоненциальной задержкой WorkManager
        RemoteLogger.log(context, Const.LOG_WARN, "SendDeviceInfo: failed to send (HTTP "
                + ResponseUtils.code(response) + "), will retry");
        return Result.retry();
    }
}
