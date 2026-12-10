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
}
