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
import kz.qurity.mdm.launcher.helper.MotionStateProvider;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.LocationFixPolicy;
import kz.qurity.mdm.launcher.util.LostModePolicy;
import kz.qurity.mdm.launcher.util.MotionQualityPolicy;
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
    /** Последняя ОТПРАВЛЕННАЯ точка — база для сравнения «дрожания» и «прыжков». */
    private Location lastSentLocation;
    /** Прыжок, ждущий подтверждения следующим согласованным фиксом (см. MotionQualityPolicy). */
    private Location pendingJump;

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
                trySend(context, location, location.getTime());
                return;
            }
            long intervalMs = ((long) intervalSeconds) * 1000L;
            long fixTime = location.getTime();

            if (lastSentTime == 0 || fixTime >= lastSentTime + intervalMs) {
                // Интервал истёк (или это первый фикс): отправляем лучший из накопленных и текущего.
                trySend(context, better(location), fixTime);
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

    /**
     * Отправка с учётом датчиков движения: в покое координата замораживается, одиночный «прыжок»
     * не принимается без подтверждения. См. {@link MotionQualityPolicy}.
     */
    private void trySend(Context context, Location candidate, long fixTime) {
        if (candidate == null) {
            return;
        }
        if (!motionAllows(context, candidate)) {
            // Держим лучший фикс, чтобы сразу отправить актуальную точку при возобновлении движения.
            bestCandidate = candidate;
            return;
        }
        send(context, candidate);
        lastSentTime = fixTime;
        lastSentLocation = candidate;
        pendingJump = null;
    }

    /** Разрешают ли датчики движения отправить этот фикс (заморозка/прыжок). */
    private boolean motionAllows(Context context, Location candidate) {
        ServerConfig config = null;
        try {
            config = SettingsHelper.getInstance(context).getConfig();
        } catch (Exception ignored) {
            // Работаем по значениям по умолчанию.
        }
        Boolean freezeConfigured = config == null ? null : config.getLocationFreezeWhenStill();
        // Режим «Потеряно» (V66): заморозку при покое ОТКЛЮЧАЕМ — устройство может лежать без
        // движения, но координаты нужны (иначе «покой» спрятал бы последнюю позицию). Решение —
        // в чистой LostModePolicy (JVM-тесты).
        if (LostModePolicy.isActive(config)) {
            return true;
        }
        if (!MotionQualityPolicy.freezeEnabled(freezeConfigured)) {
            return true; // настройка выключена — прежнее поведение
        }
        Integer stillnessConfigured = config == null ? null : config.getLocationStillnessSeconds();
        int stillnessSeconds = MotionQualityPolicy.stillnessSeconds(stillnessConfigured);

        if (lastSentLocation == null) {
            return true; // не с чем сравнивать — первая точка всегда проходит
        }
        long sinceLastSent = Math.abs(candidate.getTime() - lastSentLocation.getTime());
        boolean still = MotionStateProvider.getInstance(context).isStationary(stillnessSeconds);
        if (MotionQualityPolicy.shouldFreeze(still, sinceLastSent)) {
            RemoteLogger.log(context, Const.LOG_VERBOSE,
                    "Location frozen: device is still, keeping last position");
            return false;
        }
        double distance = distanceMeters(lastSentLocation, candidate);
        if (MotionQualityPolicy.isJump(distance, candidate.getAccuracy())) {
            double fromPending = pendingJump == null
                    ? Double.MAX_VALUE
                    : distanceMeters(pendingJump, candidate);
            if (MotionQualityPolicy.jumpConfirmed(pendingJump != null, fromPending, candidate.getAccuracy())) {
                RemoteLogger.log(context, Const.LOG_VERBOSE,
                        "Location jump confirmed: " + Math.round(distance) + " m");
                return true;
            }
            pendingJump = candidate;
            RemoteLogger.log(context, Const.LOG_VERBOSE,
                    "Location jump held for confirmation: " + Math.round(distance) + " m");
            return false;
        }
        return true;
    }

    /** Расстояние между точками в метрах. */
    private double distanceMeters(Location from, Location to) {
        float[] results = new float[1];
        Location.distanceBetween(from.getLatitude(), from.getLongitude(),
                to.getLatitude(), to.getLongitude(), results);
        return results[0];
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
