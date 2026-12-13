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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты правила качества геолокации по датчикам движения ({@link MotionQualityPolicy}).
 *
 * <p>Ошибка здесь либо «залипает» позицией (устройство стоит — координата не обновляется), либо
 * пропускает дрожание/прыжки, ради которых правило и создано.
 */
public class MotionQualityPolicyTest {

    @Test
    public void stillByLowVariance() {
        assertTrue(MotionQualityPolicy.isStill(0.1f, MotionQualityPolicy.ACCEL_VARIANCE_THRESHOLD));
        assertTrue(MotionQualityPolicy.isStill(0f, MotionQualityPolicy.ACCEL_VARIANCE_THRESHOLD));
    }

    @Test
    public void movingByHighVariance() {
        assertFalse(MotionQualityPolicy.isStill(3.2f, MotionQualityPolicy.ACCEL_VARIANCE_THRESHOLD));
        assertFalse(MotionQualityPolicy.isStill(Float.NaN, MotionQualityPolicy.ACCEL_VARIANCE_THRESHOLD));
    }

    @Test
    public void freezeWhenStillAndFresh() {
        assertTrue(MotionQualityPolicy.shouldFreeze(true, 5_000L));
        assertFalse(MotionQualityPolicy.shouldFreeze(false, 5_000L));
    }

    @Test
    public void freezeDisabledForStalePoint() {
        long tooOld = MotionQualityPolicy.FREEZE_MAX_AGE_MS + 1L;
        assertFalse(MotionQualityPolicy.shouldFreeze(true, tooOld));
    }

    @Test
    public void freezeRadius() {
        assertTrue(MotionQualityPolicy.freezeRadiusM(8d) == 30d);
        assertTrue(MotionQualityPolicy.freezeRadiusM(120d) == 120d);
        assertTrue(MotionQualityPolicy.freezeRadiusM(0d) == 30d);
        assertTrue(MotionQualityPolicy.freezeRadiusM(Double.NaN) == 30d);
    }

    @Test
    public void jumpDetection() {
        assertTrue(MotionQualityPolicy.isJump(80d, 10d));
        assertFalse(MotionQualityPolicy.isJump(20d, 10d));
        assertFalse(MotionQualityPolicy.isJump(200d, 400d));
    }

    @Test
    public void jumpConfirmation() {
        assertTrue(MotionQualityPolicy.jumpConfirmed(true, 15d, 10d));
        assertFalse(MotionQualityPolicy.jumpConfirmed(false, 15d, 10d));
        assertFalse(MotionQualityPolicy.jumpConfirmed(true, 500d, 10d));
    }

    @Test
    public void settingsDefaults() {
        assertTrue(MotionQualityPolicy.stillnessSeconds(null) == 60);
        assertTrue(MotionQualityPolicy.stillnessSeconds(3) == 10);
        assertTrue(MotionQualityPolicy.stillnessSeconds(9000) == 600);
        assertTrue(MotionQualityPolicy.freezeEnabled(null));
        assertTrue(MotionQualityPolicy.freezeEnabled(Boolean.TRUE));
        assertFalse(MotionQualityPolicy.freezeEnabled(Boolean.FALSE));
    }
}