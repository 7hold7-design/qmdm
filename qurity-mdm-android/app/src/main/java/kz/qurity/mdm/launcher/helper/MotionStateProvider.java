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

package kz.qurity.mdm.launcher.helper;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import kz.qurity.mdm.launcher.util.MotionQualityPolicy;

/**
 * Состояние движения устройства по акселерометру (для {@link MotionQualityPolicy}).
 *
 * <p><b>Зачем.</b> В помещении и офлайн GPS «плавает»; пока устройство стоит, координату двигать
 * нельзя. Признак покоя берём с акселерометра: скользящая дисперсия модуля ускорения. Датчик
 * {@code TYPE_ACCELEROMETER} <b>не требует разрешений</b> и не зависит от Google Play Services
 * (которых на закрытом контуре нет).
 *
 * <p><b>Безопасная деградация.</b> Датчика нет / он ещё не дал отсчётов → «не покой» (движение),
 * то есть поведение прежних версий (ничего не замораживается). Счётчик ссылок: {@link #start()}
 * вызывается сервисом геолокации, {@link #stop()} — при остановке; листенер живёт, только пока
 * кто-то подписан (экономия батареи).
 */
public class MotionStateProvider implements SensorEventListener {

    /** Размер скользящего окна отсчётов акселерометра (~5 с при SENSOR_DELAY_NORMAL). */
    private static final int WINDOW_SIZE = 25;
    /** Минимум отсчётов, прежде чем считать дисперсию осмысленной. */
    private static final int MIN_SAMPLES = 5;

    private static MotionStateProvider instance;

    private final SensorManager sensorManager;
    private final Sensor accelerometer;
    private final float[] window = new float[WINDOW_SIZE];

    private int windowCount;
    private int windowIndex;
    private int refCount;
    private volatile float variance = Float.NaN;
    /** Момент, с которого дисперсия непрерывно ниже порога (0 — движение). */
    private volatile long stillSinceMs;

    private MotionStateProvider(Context context) {
        Context app = context.getApplicationContext();
        this.sensorManager = (SensorManager) app.getSystemService(Context.SENSOR_SERVICE);
        this.accelerometer = sensorManager == null
                ? null
                : sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
    }

    public static synchronized MotionStateProvider getInstance(Context context) {
        if (instance == null) {
            instance = new MotionStateProvider(context);
        }
        return instance;
    }

    /** Есть ли акселерометр на устройстве. */
    public boolean isAvailable() {
        return accelerometer != null;
    }

    /** Подписаться на датчик (счётчик ссылок). */
    public synchronized void start() {
        refCount++;
        if (refCount != 1 || accelerometer == null || sensorManager == null) {
            return;
        }
        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);
    }

    /** Отписаться (счётчик ссылок); при последнем — листенер снимается. */
    public synchronized void stop() {
        if (refCount <= 0) {
            return;
        }
        refCount--;
        if (refCount == 0 && sensorManager != null) {
            sensorManager.unregisterListener(this);
            variance = Float.NaN;
            stillSinceMs = 0L;
        }
    }

    /**
     * Покой подтверждён заданное число секунд подряд?
     *
     * @param stillnessSeconds сколько секунд низкой дисперсии требуется
     */
    public boolean isStationary(int stillnessSeconds) {
        long since = stillSinceMs;
        if (since <= 0L) {
            return false;
        }
        return System.currentTimeMillis() - since >= stillnessSeconds * 1000L;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.values == null || event.values.length < 3) {
            return;
        }
        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];
        float magnitude = (float) Math.sqrt(x * x + y * y + z * z);

        window[windowIndex] = magnitude;
        windowIndex = (windowIndex + 1) % WINDOW_SIZE;
        if (windowCount < WINDOW_SIZE) {
            windowCount++;
        }
        if (windowCount < MIN_SAMPLES) {
            return;
        }

        float sum = 0f;
        for (int i = 0; i < windowCount; i++) {
            sum += window[i];
        }
        float mean = sum / windowCount;
        float squares = 0f;
        for (int i = 0; i < windowCount; i++) {
            float delta = window[i] - mean;
            squares += delta * delta;
        }
        variance = squares / windowCount;

        long now = System.currentTimeMillis();
        if (MotionQualityPolicy.isStill(variance, MotionQualityPolicy.ACCEL_VARIANCE_THRESHOLD)) {
            if (stillSinceMs == 0L) {
                stillSinceMs = now;
            }
        } else {
            stillSinceMs = 0L;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Точность акселерометра не используется.
    }
}
