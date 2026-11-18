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

package kz.qurity.mdm.launcher.pro;


import android.content.Context;
import android.location.Location;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.db.DatabaseHelper;
import kz.qurity.mdm.launcher.db.LocationTable;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.worker.LocationSenderWorker;

/**
 * Накопление и отправка геолокации.
 *
 * <p>Точка входа — {@link #processLocation(Context, Location, String, int)}: вызывается из
 * колбэка {@code LocationManager} (главный поток). Координата пишется в локальную БД-очередь
 * ({@link LocationTable}), а отправка ставится фоновой задачей
 * {@link LocationSenderWorker#scheduleUpload(Context)} (WorkManager).
 *
 * <p>Ранее отправка выполнялась через {@code AsyncTask.execute(new LocationSenderExternal(...))};
 * мигрировано на WorkManager (Sprint 6, Партия 2). Класс {@code LocationSenderExternal}
 * (декомпилированный synthetic) удалён.
 */
public class LocationSender {
    private static LocationSender instance;
    private long lastLocationTime = 0;

    public static LocationSender getInstance() {
        if (instance == null) {
            instance = new LocationSender();
        }
        return instance;
    }

    public void processLocation(Context context, Location location, String provider, int i) {
        // Вызывается из колбэка LocationManager (главный поток) — исключение здесь уронило бы процесс.
        try {
            if (location.getTime() >= this.lastLocationTime + (((long) i) * 1000)) {
                this.lastLocationTime = location.getTime();
                LocationTable.insert(DatabaseHelper.instance(context).getWritableDatabase(), new LocationTable.Location(location));
                // Фон-отправка через WorkManager (вместо удалённого AsyncTask/LocationSenderExternal)
                LocationSenderWorker.scheduleUpload(context);
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "LocationSender: failed to queue location: " + e.getMessage());
        }
    }
}
