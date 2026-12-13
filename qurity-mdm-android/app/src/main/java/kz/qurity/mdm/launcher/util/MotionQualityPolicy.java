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

package kz.qurity.mdm.launcher.util;

/**
 * Правило качества геолокации по датчикам движения (заморозка при покое + подавление «прыжков»).
 *
 * <p><b>Проблема.</b> В помещении и офлайн GPS-фиксы «плавают» в пределах своей погрешности
 * (multipath), а сетевой провайдер без интернета бесполезен. Устройство стоит, но координата
 * гуляет на десятки метров: на карте — «клубок», а для геозон — ложные пересечения границ.
 *
 * <p><b>Решение.</b> Признак покоя берётся с акселерометра (дисперсия модуля ускорения), и пока
 * покой подтверждён, новые точки <b>не ставятся в очередь</b> (см. {@code MotionStateProvider},
 * {@code pro/LocationSender}). Одиночный «прыжок» относительно последней принятой точки не
 * принимается сразу — он принимается только если подтверждён следующим согласованным фиксом.
 *
 * <p>Логика чистая (без Android-API) — покрыта JVM-тестами {@code MotionQualityPolicyTest}.
 */
public final class MotionQualityPolicy {

    /** Порог дисперсии модуля ускорения, (м/с²)²: ниже — устройство считается неподвижным. */
    public static final float ACCEL_VARIANCE_THRESHOLD = 0.6f;

    /** Минимальный радиус «того же места» (м): даже при идеальной точности не двигаем точку. */
    public static final double FREEZE_MIN_RADIUS_M = 30d;

    /** Страховка: если последняя принятая точка старше — фикс пропускаем даже при «покое». */
    public static final long FREEZE_MAX_AGE_MS = 10 * 60 * 1000L;

    public static final int DEFAULT_STILLNESS_SECONDS = 60;
    public static final int MIN_STILLNESS_SECONDS = 10;
    public static final int MAX_STILLNESS_SECONDS = 600;

    private MotionQualityPolicy() {
    }

    /**
     * Устройство неподвижно по показаниям акселерометра?
     *
     * @param variance  дисперсия модуля ускорения (м/с²)²
     * @param threshold порог {@link #ACCEL_VARIANCE_THRESHOLD}
     */
    public static boolean isStill(float variance, float threshold) {
        return !Float.isNaN(variance) && variance >= 0f && variance <= threshold;
    }

    /**
     * Радиус «того же места»: точность фикса, но не меньше {@link #FREEZE_MIN_RADIUS_M}.
     * {@code accuracy} «неизвестна» (0/NaN/отрицательная) → минимальный радиус.
     */
    public static double freezeRadiusM(double accuracyM) {
        if (Double.isNaN(accuracyM) || accuracyM <= 0d) {
            return FREEZE_MIN_RADIUS_M;
        }
        return Math.max(accuracyM, FREEZE_MIN_RADIUS_M);
    }

    /** Прыжок ли это относительно последней принятой точки (дальше радиуса «того же места»). */
    public static boolean isJump(double distanceM, double accuracyM) {
        return distanceM > freezeRadiusM(accuracyM);
    }

    /**
     * Заморозить ли фикс: покой подтверждён и последняя принятая точка ещё свежая
     * (страховка {@link #FREEZE_MAX_AGE_MS} — не «залипаем» на старом месте).
     */
    public static boolean shouldFreeze(boolean stillConfirmed, long sinceLastAcceptedMs) {
        return stillConfirmed && sinceLastAcceptedMs >= 0 && sinceLastAcceptedMs <= FREEZE_MAX_AGE_MS;
    }

    /**
     * Подтверждён ли «прыжок» следующим фиксом: предыдущий фикс тоже был прыжком, и новый фикс
     * находится рядом с ним (в пределах радиуса) — значит, перемещение реально.
     */
    public static boolean jumpConfirmed(boolean previousWasJump, double distanceFromPendingM, double accuracyM) {
        return previousWasJump && distanceFromPendingM <= freezeRadiusM(accuracyM);
    }

    /** Секунды подтверждения покоя: кламп [10,600]; {@code null} → 60. */
    public static int stillnessSeconds(Integer configured) {
        if (configured == null) {
            return DEFAULT_STILLNESS_SECONDS;
        }
        return Math.min(Math.max(configured, MIN_STILLNESS_SECONDS), MAX_STILLNESS_SECONDS);
    }

    /**
     * Включена ли заморозка. {@code null} (старый сервер / нет конфига) трактуется как
     * <b>включено</b>: это исправление «дрожания» координаты, а не оптимизация.
     */
    public static boolean freezeEnabled(Boolean configured) {
        return !Boolean.FALSE.equals(configured);
    }
}
