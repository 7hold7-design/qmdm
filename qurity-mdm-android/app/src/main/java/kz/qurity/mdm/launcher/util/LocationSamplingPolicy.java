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
 * Правило сэмплинга геолокации: интервал запроса фиксов, минимальное смещение и выбор провайдера.
 *
 * <p>Значения приходят из панели («Настройки → Геолокация и трек») в
 * {@code ServerConfig.locationIntervalSec}/{@code locationMinDistanceM}/{@code gpsOnly}. Правило
 * чистое (без Android-API) и кламповое — конфиг недоверенный (и может быть ещё не загружен, если
 * сервис стартовал до синхронизации / в Direct Boot): тогда действуют безопасные значения
 * по умолчанию, совпадающие с прежним поведением (60 с, без мин. смещения, сетевой + GPS).
 *
 * <p>Покрыто JVM-тестами {@code LocationSamplingPolicyTest}.
 */
public final class LocationSamplingPolicy {

    /** Интервал запроса фиксов по умолчанию, секунды (совпадает с прежней константой 60 000 мс). */
    public static final int DEFAULT_INTERVAL_SEC = 60;
    public static final int MIN_INTERVAL_SEC = 5;
    public static final int MAX_INTERVAL_SEC = 600;

    /** Минимальное смещение по умолчанию, метры. */
    public static final int DEFAULT_MIN_DISTANCE_M = 0;
    public static final int MAX_MIN_DISTANCE_M = 1000;

    private LocationSamplingPolicy() {
    }

    /** Интервал запроса фиксов, секунды: кламп в [5,600]; {@code null} → 60. */
    public static int intervalSeconds(Integer configured) {
        if (configured == null) {
            return DEFAULT_INTERVAL_SEC;
        }
        return Math.min(Math.max(configured, MIN_INTERVAL_SEC), MAX_INTERVAL_SEC);
    }

    /** Минимальное смещение, метры: кламп в [0,1000]; {@code null} → 0. */
    public static int minDistanceMeters(Integer configured) {
        if (configured == null) {
            return DEFAULT_MIN_DISTANCE_M;
        }
        return Math.min(Math.max(configured, 0), MAX_MIN_DISTANCE_M);
    }

    /**
     * Нужно ли подписываться на сетевой провайдер. При {@code gpsOnly = true} — нет (на киосках
     * без интернета сетевые фиксы бесполезны); {@code null} (старый сервер / нет конфига) → да,
     * как раньше.
     */
    public static boolean useNetworkProvider(Boolean gpsOnly) {
        return !Boolean.TRUE.equals(gpsOnly);
    }

    /** Нужно ли подписываться на GPS: запрошено действием сервиса либо включён режим «только GPS». */
    public static boolean useGpsProvider(boolean gpsRequestedByService, Boolean gpsOnly) {
        return gpsRequestedByService || Boolean.TRUE.equals(gpsOnly);
    }
}
