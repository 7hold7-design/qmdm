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
import kz.qurity.mdm.launcher.util.LocationFixPolicy;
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
 * <p><b>Главное (2026-11-28) — выбирается ЛУЧШИЙ фикс интервала, а не первый.</b> Провайдер
 * {@code NETWORK} отвечает мгновенно, но с точностью в десятки–сотни метров, а {@code GPS} —
 * 5–15 м и ещё скорость с курсом. Раньше отправлялся первый пришедший фикс, поэтому в трек
 * попадали грубые сетевые точки: на боевом контуре поездка на автомобиле дала среднюю точность
 * сохранённых точек <b>110 м</b> (из 167 точек лишь 16 имели ≤ 50 м) при пустых скорости и курсе,
 * а на карте — «сильный разброс». Теперь внутри интервала держится самый точный фикс
 * ({@link LocationFixPolicy}), и именно он уходит на сервер — по-прежнему <b>один фикс за интервал</b>.
 *
 * <p>Ранее отправка выполнялась через {@code AsyncTask.execute(new LocationSenderExternal(...))};
 * мигрировано на WorkManager (Sprint 6, Партия 2). Класс {@code LocationSenderExternal}
 * (декомпилированный synthetic) удалён.
 */
public class LocationSender {
    private static LocationSender instance;
    /** Время последнего ОТПРАВЛЕННОГО фикса (мс по часам устройства). */
    private long lastSentTime = 0;
    /** Самый точный фикс текущего интервала — ждёт отправки (см. javadoc класса). */
    private Location bestCandidate;

    public static LocationSender getInstance() {
        if (instance == null) {
            instance = new LocationSender();
        }
        return instance;
    }

    public void processLocation(Context context, Location location, String provider, int intervalSeconds) {
        // Вызывается из колбэка LocationManager (главный поток) — исключение здесь уронило бы процесс.
        try {
            if (location == null) {
                return;
            }
            // Интервал не задан (0/отрицательный — так настроено устройство): отправляем каждый фикс,
            // как и раньше, чтобы не менять поведение уже развёрнутых конфигураций.
            if (intervalSeconds <= 0) {
                send(context, location);
                lastSentTime = location.getTime();
                bestCandidate = null;
                return;
            }
            long intervalMs = ((long) intervalSeconds) * 1000L;
            long fixTime = location.getTime();

            if (lastSentTime == 0 || fixTime >= lastSentTime + intervalMs) {
                // Интервал истёк (или это первый фикс): отправляем лучший из накопленных и текущего.
                send(context, better(location));
                lastSentTime = fixTime;
                bestCandidate = null;
                return;
            }

            // Внутри интервала: запоминаем только более точный фикс и НЕ отправляем грубый —
            // иначе он вытеснил бы точный GPS-фикс, который придёт чуть позже.
            if (bestCandidate == null
                    || LocationFixPolicy.isBetter(location.getAccuracy(), bestCandidate.getAccuracy())) {
                bestCandidate = location;
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "LocationSender: failed to queue location: " + e.getMessage());
        }
    }

    /** Какой фикс отправить: накопленный кандидат или текущий — что точнее. */
    private Location better(Location location) {
        if (bestCandidate == null) {
            return location;
        }
        return LocationFixPolicy.isBetter(location.getAccuracy(), bestCandidate.getAccuracy())
                ? location
                : bestCandidate;
    }

    /** Запись в локальную очередь + постановка фоновой отправки. */
    private void send(Context context, Location location) {
        LocationTable.insert(DatabaseHelper.instance(context).getWritableDatabase(), new LocationTable.Location(location));
        // Фон-отправка через WorkManager (вместо удалённого AsyncTask/LocationSenderExternal)
        LocationSenderWorker.scheduleUpload(context);
    }
}
