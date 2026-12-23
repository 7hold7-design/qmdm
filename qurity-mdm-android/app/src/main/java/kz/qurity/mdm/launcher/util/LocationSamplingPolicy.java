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

    /** Каноническое значение действия «запрашивать GPS» (совпадает с {@code ServerConfig.requestUpdates}). */
    public static final String ACTION_GPS = "gps";

    /**
     * Запрашивать ли GPS-провайдер, по значению из конфигурации и действию интента.
     *
     * <p><b>Источник истины — конфигурация.</b> Интент не является свежим: платформа переотдаёт
     * последний интент при перезапуске «залипшего» сервиса ({@code START_STICKY}), поэтому прежнее
     * решение «по действию» протухало и GPS не запрашивался, хотя политика требовала его (дефект №53,
     * найден диагностикой на {@code RF8N90KMN9J} 2026-12-21: в {@code dumpsys} последний интент
     * {@code act=DONOTTRACK}, в логе днями {@code Request location updates … gps=false} при
     * {@code requestUpdates=GPS}). Действие остаётся подсказкой на случай, когда конфигурация ещё
     * не загружена (Direct Boot).
     *
     * @param configuredRequestUpdates {@code ServerConfig.requestUpdates} либо {@code null}
     * @param intentAction             действие интента старта сервиса либо {@code null}
     */
    public static boolean gpsMode(String configuredRequestUpdates, String intentAction) {
        String source = configuredRequestUpdates != null ? configuredRequestUpdates : intentAction;
        return source != null && ACTION_GPS.equalsIgnoreCase(source.trim());
    }

    /**
     * Параметры действующей подписки на провайдеры геолокации — то, что реально ушло в
     * {@code LocationManager.requestLocationUpdates(...)}.
     *
     * <p><b>Зачем отдельный тип.</b> {@code LocationService} решает, нужно ли переподписываться,
     * сравнивая желаемое состояние с фактически применённым. Пока сравнивался только режим GPS
     * ({@code started} + {@code updateViaGps}), изменение {@code locationIntervalSec} или
     * {@code locationMinDistanceM} в панели <b>не применялось</b> до смены действия (дефект №52,
     * найден на {@code RF8N90KMN9J} 2026-12-21: в панели 60 с/25 м, а подписка осталась 30 с/50 м).
     */
    public static final class Subscription {
        private final int intervalSec;
        private final int minDistanceM;
        private final boolean network;
        private final boolean gps;

        public Subscription(int intervalSec, int minDistanceM, boolean network, boolean gps) {
            this.intervalSec = intervalSec;
            this.minDistanceM = minDistanceM;
            this.network = network;
            this.gps = gps;
        }

        public int getIntervalSec() {
            return intervalSec;
        }

        public int getMinDistanceM() {
            return minDistanceM;
        }

        public boolean isNetwork() {
            return network;
        }

        public boolean isGps() {
            return gps;
        }
    }

    /**
     * Желаемая подписка: интервал и мин. смещение из конфигурации, провайдеры — с учётом
     * {@code gpsOnly}, режима сервиса и состояния платформы (провайдер включён, разрешение выдано).
     *
     * @param configuredInterval     {@code ServerConfig.locationIntervalSec} (может быть {@code null})
     * @param configuredMinDistance  {@code ServerConfig.locationMinDistanceM} (может быть {@code null})
     * @param gpsOnly                {@code ServerConfig.gpsOnly} (может быть {@code null})
     * @param gpsRequestedByService  режим сервиса (действие {@code gps} из конфигурации)
     * @param networkProviderEnabled провайдер {@code NETWORK} включён в системе
     * @param gpsProviderEnabled     провайдер {@code GPS} включён в системе
     * @param fineGranted            выдано разрешение {@code ACCESS_FINE_LOCATION}
     */
    public static Subscription desired(Integer configuredInterval, Integer configuredMinDistance,
                                       Boolean gpsOnly, boolean gpsRequestedByService,
                                       boolean networkProviderEnabled, boolean gpsProviderEnabled,
                                       boolean fineGranted) {
        boolean network = useNetworkProvider(gpsOnly) && networkProviderEnabled;
        boolean gps = useGpsProvider(gpsRequestedByService, gpsOnly) && fineGranted && gpsProviderEnabled;
        return new Subscription(intervalSeconds(configuredInterval), minDistanceMeters(configuredMinDistance),
                network, gps);
    }

    /**
     * Совпадают ли применённая и желаемая подписки — тогда переподписка не нужна (не «дёргаем»
     * провайдеры и не сбрасываем текущие фиксы).
     */
    public static boolean same(Subscription applied, Subscription desired) {
        if (applied == null || desired == null) {
            return false;
        }
        return applied.intervalSec == desired.intervalSec
                && applied.minDistanceM == desired.minDistanceM
                && applied.network == desired.network
                && applied.gps == desired.gps;
    }
}
