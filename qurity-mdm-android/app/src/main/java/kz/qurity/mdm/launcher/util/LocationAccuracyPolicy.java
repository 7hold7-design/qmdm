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
 * Правило отбрасывания грубых фиксов геолокации по точности ({@code accuracy}).
 *
 * <p><b>Зачем.</b> Сетевые (fused/network) фиксы приходят с погрешностью в десятки–сотни
 * метров и «прыгают» на километры: на карте это «телепорты», а для геозон — ложные
 * пересечения границ (инцидент NITec, §0.0.135/§0.0.137). Точка грубее порога не ставится
 * в очередь и не уходит на сервер.
 *
 * <p>Порог — глобальная настройка панели («Настройки → Геолокация и трек» →
 * {@code maxAccuracyM}); передаётся устройству в {@code ServerConfig.maxLocationAccuracyM}.
 * {@code maxAccuracyM <= 0} — фильтр отключён (поведение прежних версий).
 *
 * <p>Логика чистая (без Android-API) — покрыта JVM-тестами {@code LocationAccuracyPolicyTest}.
 */
public final class LocationAccuracyPolicy {

    private LocationAccuracyPolicy() {
    }

    /**
     * Можно ли отправлять фикс с такой точностью?
     *
     * <p>Точность «неизвестна» ({@code 0}, {@code NaN}, отрицательное — провайдер её не
     * сообщил) <b>пропускается</b>: нельзя доказать, что фикс грубый, а отбрасывание
     * «неизмеренных» точек потеряло бы валидные данные.
     *
     * @param accuracyMeters    точность фикса, метры (как в {@code Location.getAccuracy()})
     * @param maxAccuracyMeters порог из конфигурации (0/отрицательный — фильтр отключён)
     * @return {@code true} — точку можно отправлять
     */
    public static boolean isAcceptable(float accuracyMeters, int maxAccuracyMeters) {
        if (maxAccuracyMeters <= 0) {
            return true;
        }
        if (Float.isNaN(accuracyMeters) || accuracyMeters <= 0f) {
            return true; // точность не сообщена — не отбрасываем
        }
        return accuracyMeters <= maxAccuracyMeters;
    }
}
