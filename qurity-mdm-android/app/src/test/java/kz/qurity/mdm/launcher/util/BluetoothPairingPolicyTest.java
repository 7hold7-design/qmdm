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

import kz.qurity.mdm.launcher.util.BluetoothPairingPolicy.Decision;

import static org.junit.Assert.assertEquals;

/**
 * JVM-тесты авто-подтверждения сопряжения Bluetooth ({@link BluetoothPairingPolicy}).
 * Без Android-зависимостей (эталон — {@code BluetoothPolicyTest}).
 */
public class BluetoothPairingPolicyTest {

    private static final String ALLOWLIST = "Сканер|aa:bb:cc:dd:ee:ff\nГарнитура|11:22:33:44:55:66";

    @Test
    public void confirmWhenAllowlistedAndJustWorks() {
        assertEquals(Decision.CONFIRM,
                BluetoothPairingPolicy.decide(true, "AA:BB:CC:DD:EE:FF", ALLOWLIST, true));
        assertEquals(Decision.CONFIRM,
                BluetoothPairingPolicy.decide(true, "11:22:33:44:55:66", ALLOWLIST, true));
    }

    @Test
    public void ignoreWhenPolicyDisabled() {
        assertEquals(Decision.IGNORE_DISABLED,
                BluetoothPairingPolicy.decide(false, "AA:BB:CC:DD:EE:FF", ALLOWLIST, true));
    }

    @Test
    public void ignoreWhenMacOutsideAllowlist() {
        assertEquals(Decision.IGNORE_NOT_ALLOWED,
                BluetoothPairingPolicy.decide(true, "99:88:77:66:55:44", ALLOWLIST, true));
        // Пустой allowlist: разрешать нечего — не подтверждаем.
        assertEquals(Decision.IGNORE_NOT_ALLOWED,
                BluetoothPairingPolicy.decide(true, "AA:BB:CC:DD:EE:FF", null, true));
    }

    @Test
    public void ignoreWhenMacMissing() {
        assertEquals(Decision.IGNORE_NOT_ALLOWED,
                BluetoothPairingPolicy.decide(true, null, ALLOWLIST, true));
        assertEquals(Decision.IGNORE_NOT_ALLOWED,
                BluetoothPairingPolicy.decide(true, "   ", ALLOWLIST, true));
    }

    @Test
    public void ignoreWhenVariantNeedsCode() {
        // PIN/passkey: подтвердить программно нельзя, даже для разрешённого устройства.
        assertEquals(Decision.IGNORE_VARIANT,
                BluetoothPairingPolicy.decide(true, "AA:BB:CC:DD:EE:FF", ALLOWLIST, false));
    }

    @Test
    public void maskMacHidesAllButLastPair() {
        assertEquals("XX:XX:XX:XX:XX:FF", BluetoothPairingPolicy.maskMac("aa:bb:cc:dd:ee:ff"));
        assertEquals("XX:XX:XX:XX:XX:66", BluetoothPairingPolicy.maskMac("11:22:33:44:55:66"));
        assertEquals("null", BluetoothPairingPolicy.maskMac(null));
    }
}
