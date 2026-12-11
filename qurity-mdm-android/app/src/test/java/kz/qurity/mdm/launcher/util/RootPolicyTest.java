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
 * Тесты детекта root ({@link RootPolicy}).
 *
 * <p>Это единственное покрытие <b>положительного</b> пути: рутовать боевое устройство нельзя
 * (потеря управляемости), поэтому на живом стенде проверяется только отрицательный результат
 * (см. {@code memory-bank/plan-root-provenance.md} §6).
 */
public class RootPolicyTest {

    private static RootPolicy.Signals signals(boolean su, boolean magisk, boolean pkg,
                                             boolean testKeys, String type) {
        return new RootPolicy.Signals(su, magisk, pkg, testKeys, type);
    }

    @Test
    public void cleanProductionDeviceIsNotRooted() {
        assertFalse(RootPolicy.isRooted(signals(false, false, false, false, "user")));
    }

    @Test
    public void eachSignalAloneIsEnough() {
        assertTrue(RootPolicy.isRooted(signals(true, false, false, false, "user")));
        assertTrue(RootPolicy.isRooted(signals(false, true, false, false, "user")));
        assertTrue(RootPolicy.isRooted(signals(false, false, true, false, "user")));
        assertTrue(RootPolicy.isRooted(signals(false, false, false, true, "user")));
    }

    @Test
    public void debugBuildTypesAreNotTrusted() {
        assertTrue(RootPolicy.isRooted(signals(false, false, false, false, "userdebug")));
        assertTrue(RootPolicy.isRooted(signals(false, false, false, false, "eng")));
        // Регистр и пробелы не должны позволять «спрятать» отладочную сборку.
        assertTrue(RootPolicy.isRooted(signals(false, false, false, false, " USERDEBUG ")));
        assertFalse(RootPolicy.isRooted(signals(false, false, false, false, "USER")));
        // Тип неизвестен — сам по себе признаком не является.
        assertFalse(RootPolicy.isRooted(signals(false, false, false, false, null)));
        assertFalse(RootPolicy.isRooted(signals(false, false, false, false, "")));
    }

    @Test
    public void nullSignalsAreSafe() {
        assertFalse(RootPolicy.isRooted(null));
    }

    @Test
    public void testKeysTagDetection() {
        assertTrue(RootPolicy.containsTestKeys("test-keys"));
        assertTrue(RootPolicy.containsTestKeys("dev-keys,test-keys"));
        assertTrue(RootPolicy.containsTestKeys("TEST-KEYS"));
        assertFalse(RootPolicy.containsTestKeys("release-keys"));
        assertFalse(RootPolicy.containsTestKeys(null));
    }

    @Test
    public void knownRootPackages() {
        assertTrue(RootPolicy.isKnownRootPackage("com.topjohnwu.magisk"));
        assertTrue(RootPolicy.isKnownRootPackage(" COM.TOPJOHNWU.MAGISK "));
        assertTrue(RootPolicy.isKnownRootPackage("eu.chainfire.supersu"));
        assertFalse(RootPolicy.isKnownRootPackage("com.example.app"));
        assertFalse(RootPolicy.isKnownRootPackage(null));
    }

    @Test
    public void signalListsCoverKnownRootLocations() {
        assertTrue(RootPolicy.SU_PATHS.contains("/system/bin/su"));
        assertTrue(RootPolicy.SU_PATHS.contains("/system/xbin/su"));
        // Magisk 24+ (проверено на живом устройстве: `which su` → /system_ext/bin/su).
        assertTrue(RootPolicy.SU_PATHS.contains("/system_ext/bin/su"));
        assertTrue(RootPolicy.MAGISK_PATHS.contains("/data/adb/magisk"));
        assertTrue(RootPolicy.ROOT_PACKAGES.contains("com.topjohnwu.magisk"));
    }
}
