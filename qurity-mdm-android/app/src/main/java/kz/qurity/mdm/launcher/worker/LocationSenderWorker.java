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
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.List;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.db.DatabaseHelper;
import kz.qurity.mdm.launcher.db.LocationTable;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.server.ServerService;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.ResponseUtils;
import kz.qurity.mdm.launcher.util.StorageHelper;

import okhttp3.ResponseBody;
import retrofit2.Response;

/**
 * Отправка очереди геолокации на сервер.
 *
 * <p>Заменяет устаревший {@code AsyncTask.execute(new LocationSenderExternal(...))} в
 * {@code pro/LocationSender.processLocation()} и декомпилированный synthetic-класс
 * {@code pro/LocationSenderExternal}. Реализован по эталону {@link RemoteLogWorker}.
 *
 * <p><b>Паттерн «очередь → отправка → удаление»</b> (см. `.clinerules/01-android-client.md` §1.2):
 * <ol>
 *   <li>{@code LocationTable.insert(...)} — координата попадает в локальную БД (DE);</li>
 *   <li>worker выбирает пачку ({@link #RECORDS_UPLOAD_LIMIT}), отправляет на сервер;</li>
 *   <li>удаляет отправленное <b>только</b> при успешном ответе;</li>
 *   <li>при ошибке записи остаются в БД и уйдут позже.</li>
 * </ol>
 *
 * <p>Сетевые запросы — по паттерну «primary → secondary»; секретов не хранит;
 * в Direct Boot (locked-режим) работа откладывается, т.к. локальная БД лежит в CE.
 */
public class LocationSenderWorker extends Worker {

    /** Размер пачки геолокации, отправляемой за один запрос. */
    public static final int RECORDS_UPLOAD_LIMIT = 10;

    /**
     * Предохранитель от бесконечного цикла: если удаление отправленных записей
     * по какой-то причине не сработает, дойдя до предела, воркер завершится,
     * а остаток уйдёт следующим запуском.
     */
    private static final int MAX_BATCHES_PER_RUN = 50;

    private static final String WORK_TAG_LOCATION_UPLOAD =
            "kz.qurity.mdm.launcher.WORK_TAG_LOCATION_UPLOAD";

    /**
     * Ставит разовую задачу отправки накопленной геолокации.
     *
     * <p>Используется {@code ExistingWorkPolicy.KEEP}: если задача уже стоит в очереди
     * или выполняется — новая не создаётся (текущая выгребет очередь в цикле).
     * Это исключает «шторм» задач при частых обновлениях координат и безопасно при
     * перезапуске процесса (в отличие от статического флага).
     */
    public static void scheduleUpload(Context context) {
        Context app = context.getApplicationContext();
        // Без сетевого ограничения (исправление 2026-12-05): NetworkType.CONNECTED требует
        // VALIDATED-сеть (доступ в интернет). На корпоративной APN его нет (PARTIAL_CONNECTIVITY),
        // и задача не запускалась. Очередь защищена БД: при сбое doWork() вернёт Result.retry().
        OneTimeWorkRequest request =
                new OneTimeWorkRequest.Builder(LocationSenderWorker.class)
                        .addTag(Const.WORK_TAG_COMMON)
                        .build();
        WorkManager.getInstance(app)
                .enqueueUniqueWork(WORK_TAG_LOCATION_UPLOAD, ExistingWorkPolicy.KEEP, request);
    }

    private Context context;

    public LocationSenderWorker(
            @NonNull final Context context,
            @NonNull WorkerParameters params) {
        super(context, params);
        this.context = context;
    }

    @Override
    // This is running in a background thread by WorkManager
    public Result doWork() {
        // Direct Boot: до разблокировки CE-хранилище (БД) недоступно.
        if (!StorageHelper.isUserUnlocked(context)) {
            return Result.success();
        }
        // Выгребаем очередь пачками; ограничение сверху — предохранитель от зацикливания
        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            int result = sendPendingBatch(context);
            if (result == BATCH_EMPTY) {
                return Result.success();
            }
            if (result == BATCH_ERROR) {
                // Транспортный сбой — записи остаются в БД, повтор переносится на следующий запуск
                return Result.retry();
            }
        }
        // Остаток выгребет следующий запуск
        return Result.success();
    }

    /**
     * Отправляет одну пачку накопленной геолокации (select → upload → delete).
     *
     * <p>Публичный вход для переиспользования: вызывается как из {@link #doWork()}, так и
     * из {@code pro/worker/DetailedInfoWorker} (замена прежнего синхронного вызова
     * {@code LocationSender.lambda$processLocation$0$LocationSender}).
     *
     * @return {@code true}, если очередь пуста или пачка успешно отправлена;
     *         {@code false} — при ошибке отправки (записи остаются в БД).
     */
    public static boolean sendPendingLocations(Context context) {
        return sendPendingBatch(context) != BATCH_ERROR;
    }

    /** Итог отправки одной пачки. */
    private static final int BATCH_EMPTY = 0;
    private static final int BATCH_SENT = 1;
    private static final int BATCH_ERROR = 2;

    private static int sendPendingBatch(Context context) {
        try {
            DatabaseHelper dbHelper = DatabaseHelper.instance(context);
            List<LocationTable.Location> locations =
                    LocationTable.select(dbHelper.getReadableDatabase(), RECORDS_UPLOAD_LIMIT);
            if (locations == null || locations.isEmpty()) {
                return BATCH_EMPTY;
            }
            if (!upload(context, locations)) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "LocationSender: failed to send " + locations.size() + " items, will retry");
                return BATCH_ERROR;
            }
            LocationTable.delete(dbHelper.getWritableDatabase(), locations);
            RemoteLogger.log(context, Const.LOG_VERBOSE, "LocationSender: " + locations.size() + " items sent");
            return BATCH_SENT;
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "LocationSender: unexpected error: " + e.getMessage());
            return BATCH_ERROR;
        }
    }

    /** Отправка пачки геолокации: primary → secondary. Возвращает {@code true} при успехе. */
    private static boolean upload(Context context, List<LocationTable.Location> locations) {
        SettingsHelper settingsHelper = SettingsHelper.getInstance(context);
        ServerService serverService = ServerServiceKeeper.getServerServiceInstance(context);
        ServerService secondaryServerService = ServerServiceKeeper.getSecondaryServerServiceInstance(context);
        Response<ResponseBody> response = null;

        try {
            response = serverService
                    .sendLocations(settingsHelper.getServerProject(), settingsHelper.getDeviceId(), locations)
                    .execute();
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_DEBUG, "LocationSender: primary server failed: " + e.getMessage());
            response = null;
        }

        if (response == null) {
            try {
                response = secondaryServerService
                        .sendLocations(settingsHelper.getServerProject(), settingsHelper.getDeviceId(), locations)
                        .execute();
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_DEBUG, "LocationSender: secondary server failed: " + e.getMessage());
                response = null;
            }
        }

        // response может остаться null, если оба запроса упали (сеть ещё не готова) — NPE-безопасно
        return ResponseUtils.isSuccessful(response);
    }
}
