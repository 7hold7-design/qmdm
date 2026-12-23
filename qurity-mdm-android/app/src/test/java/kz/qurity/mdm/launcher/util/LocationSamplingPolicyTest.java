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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты правила сэмплинга геолокации ({@link LocationSamplingPolicy}).
 *
 * <p>Ошибка здесь либо «заливает» батарею частым опросом, либо ломает обратную совместимость
 * (когда конфиг ещё не загружен — должны действовать прежние значения).
 */
public class LocationSamplingPolicyTest {

    @Test
    public void nullIntervalFallsBackToDefault() {
        assertEquals(60, LocationSamplingPolicy.intervalSeconds(null));
    }

    @Test
    public void intervalIsClamped() {
        assertEquals(5, LocationSamplingPolicy.intervalSeconds(1));
        assertEquals(600, LocationSamplingPolicy.intervalSeconds(100000));
        assertEquals(30, LocationSamplingPolicy.intervalSeconds(30));
    }

    @Test
    public void nullMinDistanceFallsBackToZero() {
        assertEquals(0, LocationSamplingPolicy.minDistanceMeters(null));
    }

    @Test
    public void minDistanceIsClamped() {
        assertEquals(0, LocationSamplingPolicy.minDistanceMeters(-5));
        assertEquals(1000, LocationSamplingPolicy.minDistanceMeters(99999));
        assertEquals(15, LocationSamplingPolicy.minDistanceMeters(15));
    }

    @Test
    public void networkProviderEnabledUnlessGpsOnly() {
        assertTrue(LocationSamplingPolicy.useNetworkProvider(null));
        assertTrue(LocationSamplingPolicy.useNetworkProvider(false));
        assertFalse(LocationSamplingPolicy.useNetworkProvider(true));
    }

    @Test
    public void gpsProviderEnabledByActionOrGpsOnly() {
        assertTrue(LocationSamplingPolicy.useGpsProvider(true, null));
        assertTrue(LocationSamplingPolicy.useGpsProvider(false, true));
        assertFalse(LocationSamplingPolicy.useGpsProvider(false, false));
        assertFalse(LocationSamplingPolicy.useGpsProvider(false, null));
    }

    // --- Параметры подписки (дефект №52: смена интервала/смещения в панели не применялась) ---

    @Test
    public void desiredUsesConfiguredIntervalAndDistance() {
        LocationSamplingPolicy.Subscription s = LocationSamplingPolicy.desired(
                30, 50, false, true, true, true, true);
        assertEquals(30, s.getIntervalSec());
        assertEquals(50, s.getMinDistanceM());
        assertTrue(s.isNetwork());
        assertTrue(s.isGps());
    }

    @Test
    public void desiredClampsLikeSingleFieldGetters() {
        LocationSamplingPolicy.Subscription s = LocationSamplingPolicy.desired(
                -1, 99999, null, true, true, true, true);
        assertEquals(LocationSamplingPolicy.MIN_INTERVAL_SEC, s.getIntervalSec());
        assertEquals(LocationSamplingPolicy.MAX_MIN_DISTANCE_M, s.getMinDistanceM());
    }

    @Test
    public void gpsOnlyDisablesNetworkInDesired() {
        LocationSamplingPolicy.Subscription s = LocationSamplingPolicy.desired(
                60, 0, true, false, true, true, true);
        assertFalse(s.isNetwork());
        assertTrue(s.isGps());
    }

    @Test
    public void gpsInDesiredRequiresProviderAndPermission() {
        // Провайдер GPS выключен в системе.
        assertFalse(LocationSamplingPolicy.desired(60, 0, false, true, true, false, true).isGps());
        // Не выдано разрешение ACCESS_FINE_LOCATION.
        assertFalse(LocationSamplingPolicy.desired(60, 0, false, true, true, true, false).isGps());
        // Выключен сетевой провайдер.
        assertFalse(LocationSamplingPolicy.desired(60, 0, false, true, false, true, true).isNetwork());
    }

    @Test
    public void sameSubscriptionNeedsNoResubscribe() {
        LocationSamplingPolicy.Subscription a = LocationSamplingPolicy.desired(
                60, 25, false, true, true, true, true);
        LocationSamplingPolicy.Subscription b = LocationSamplingPolicy.desired(
                60, 25, false, true, true, true, true);
        assertTrue(LocationSamplingPolicy.same(a, b));
    }

    @Test
    public void intervalChangeRequiresResubscribe() {
        LocationSamplingPolicy.Subscription applied = LocationSamplingPolicy.desired(
                30, 50, false, true, true, true, true);
        LocationSamplingPolicy.Subscription desired = LocationSamplingPolicy.desired(
                60, 50, false, true, true, true, true);
        assertFalse(LocationSamplingPolicy.same(applied, desired));
    }

    @Test
    public void minDistanceChangeRequiresResubscribe() {
        LocationSamplingPolicy.Subscription applied = LocationSamplingPolicy.desired(
                60, 50, false, true, true, true, true);
        LocationSamplingPolicy.Subscription desired = LocationSamplingPolicy.desired(
                60, 0, false, true, true, true, true);
        assertFalse(LocationSamplingPolicy.same(applied, desired));
    }

    @Test
    public void providerChangeRequiresResubscribe() {
        // Тот же интервал и смещение, но изменился набор провайдеров.
        LocationSamplingPolicy.Subscription applied = LocationSamplingPolicy.desired(
                60, 0, false, false, true, true, true);
        LocationSamplingPolicy.Subscription desired = LocationSamplingPolicy.desired(
                60, 0, false, true, true, true, true);
        assertFalse(LocationSamplingPolicy.same(applied, desired));
    }

    @Test
    public void sameIsFalseWithoutAppliedSubscription() {
        LocationSamplingPolicy.Subscription desired = LocationSamplingPolicy.desired(
                60, 0, false, true, true, true, true);
        assertFalse(LocationSamplingPolicy.same(null, desired));
        assertFalse(LocationSamplingPolicy.same(desired, null));
    }

    // --- Режим GPS: конфигурация — источник истины (дефект №53: «протухший» интент) ---

    @Test
    public void gpsModeFromConfigWinsOverStaleIntent() {
        // Конфигурация требует GPS, а платформа переотдала старый интент — GPS должен запрашиваться.
        assertTrue(LocationSamplingPolicy.gpsMode("GPS", "DONOTTRACK"));
        assertTrue(LocationSamplingPolicy.gpsMode("GPS", null));
        // Конфигурация отслеживание не требует — интент её не переопределяет.
        assertFalse(LocationSamplingPolicy.gpsMode("DONOTTRACK", "GPS"));
        assertFalse(LocationSamplingPolicy.gpsMode("WIFI", "GPS"));
    }

    @Test
    public void gpsModeFallsBackToIntentWithoutConfig() {
        assertTrue(LocationSamplingPolicy.gpsMode(null, "GPS"));
        assertTrue(LocationSamplingPolicy.gpsMode(null, "gps"));
        assertFalse(LocationSamplingPolicy.gpsMode(null, "DONOTTRACK"));
        assertFalse(LocationSamplingPolicy.gpsMode(null, null));
    }

    @Test
    public void gpsModeIgnoresCaseAndPadding() {
        assertTrue(LocationSamplingPolicy.gpsMode(" gps ", ""));
        assertTrue(LocationSamplingPolicy.gpsMode("Gps", ""));
    }
}
