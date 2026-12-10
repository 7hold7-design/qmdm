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

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * JVM-тесты Bluetooth allowlist ({@link BluetoothPolicy}): разбор, дедупликация, diff сопряжения.
 * Без Android-зависимостей (эталон — {@code RestrictionPolicyTest}).
 */
public class BluetoothPolicyTest {

    @Test
    public void macValidation() {
        assertTrue(BluetoothPolicy.isValidMac("aa:bb:cc:dd:ee:ff"));
        assertFalse(BluetoothPolicy.isValidMac("aa-bb-cc-dd-ee-ff"));
        assertFalse(BluetoothPolicy.isValidMac("gg:bb:cc:dd:ee:ff"));
        assertFalse(BluetoothPolicy.isValidMac(null));
    }

    @Test
    public void allowedMacsCanonicalAndDeduplicated() {
        List<String> macs = BluetoothPolicy.allowedMacs(
                "Сканер|aa:bb:cc:dd:ee:ff\nдубль|AA:BB:CC:DD:EE:FF\nбитый|x\n11:22:33:44:55:66");
        assertEquals(Arrays.asList("AA:BB:CC:DD:EE:FF", "11:22:33:44:55:66"), macs);
    }

    @Test
    public void toBondReturnsOnlyMissing() {
        List<String> toBond = BluetoothPolicy.toBond(
                "A|aa:bb:cc:dd:ee:ff\nB|11:22:33:44:55:66",
                Collections.singletonList("AA:BB:CC:DD:EE:FF"));
        assertEquals(Collections.singletonList("11:22:33:44:55:66"), toBond);
    }

    @Test
    public void extrasReturnsBondedOutsideAllowlist() {
        List<String> extras = BluetoothPolicy.extras(
                "A|aa:bb:cc:dd:ee:ff",
                Arrays.asList("AA:BB:CC:DD:EE:FF", "11:22:33:44:55:66"));
        assertEquals(Collections.singletonList("11:22:33:44:55:66"), extras);
    }

    @Test
    public void emptyAllowlistYieldsNothingToBond() {
        assertTrue(BluetoothPolicy.toBond(null, Collections.emptyList()).isEmpty());
        assertTrue(BluetoothPolicy.allowedMacs("   ").isEmpty());
    }
}
