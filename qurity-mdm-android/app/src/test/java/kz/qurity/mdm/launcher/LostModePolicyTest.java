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

package kz.qurity.mdm.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.LostModePolicy;

/**
 * JVM-тесты (JUnit 4) чистой логики режима «Потеряно» (V66).
 *
 * <p>Проверяют решение «активен ли режим», запрет тайного админ-жеста, показ контактов, агрессивную
 * подписку геолокации и маскирование в логах ({@code 04-security-mdm.md} §1.2). На устройстве это
 * видно только глазами — JVM-тест ловит ошибку заранее.
 */
public class LostModePolicyTest {

    private ServerConfig lostConfig(boolean enabled, String message, String phone, String email) {
        ServerConfig config = new ServerConfig();
        ServerConfig.LostModeConfig lost = new ServerConfig.LostModeConfig();
        lost.setEnabled(enabled);
        lost.setMessage(message);
        lost.setContactPhone(phone);
        lost.setContactEmail(email);
        config.setLostMode(lost);
        return config;
    }

    /** Повтор символа (Java 11 {@code String.repeat} на Java 8 сборке недоступен). */
    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    @Test
    public void isActive() {
        assertFalse(LostModePolicy.isActive(null));
        ServerConfig empty = new ServerConfig();
        assertFalse(LostModePolicy.isActive(empty));
        assertFalse(LostModePolicy.isActive(lostConfig(false, "m", "+7", "a@b.kz")));
        assertTrue(LostModePolicy.isActive(lostConfig(true, "m", "+7", "a@b.kz")));
    }

    @Test
    public void lockReason() {
        assertEquals(LostModePolicy.LOCK_REASON_LOST, LostModePolicy.lockReason(lostConfig(true, null, "+7", null)));
        assertNull(LostModePolicy.lockReason(lostConfig(false, null, "+7", null)));
        assertNull(LostModePolicy.lockReason(null));
    }

    @Test
    public void adminGesture() {
        assertFalse(LostModePolicy.isAdminGestureAllowed(LostModePolicy.LOCK_REASON_LOST));
        assertTrue(LostModePolicy.isAdminGestureAllowed("admin"));
        assertTrue(LostModePolicy.isAdminGestureAllowed("sim"));
        assertTrue(LostModePolicy.isAdminGestureAllowed(null));
    }

    @Test
    public void sanitizeMessage() {
        assertEquals("Верните устройство", LostModePolicy.sanitizeMessage("  Верните устройство  "));
        assertNull(LostModePolicy.sanitizeMessage("   "));
        assertNull(LostModePolicy.sanitizeMessage(null));
        assertEquals(500, LostModePolicy.sanitizeMessage(repeat('x', 600)).length());
    }

    @Test
    public void contacts() {
        ServerConfig config = lostConfig(true, null, "  +7 700 000 0000 ", " return@company.kz ");
        assertTrue(LostModePolicy.hasPhone(config));
        assertTrue(LostModePolicy.hasEmail(config));
        assertEquals("+7 700 000 0000", LostModePolicy.contactPhone(config));
        assertEquals("return@company.kz", LostModePolicy.contactEmail(config));

        ServerConfig onlyEmail = lostConfig(true, null, "   ", "a@b.kz");
        assertFalse(LostModePolicy.hasPhone(onlyEmail));
        assertTrue(LostModePolicy.hasEmail(onlyEmail));
        assertNull(LostModePolicy.contactPhone(onlyEmail));
    }

    @Test
    public void locationInterval() {
        assertEquals(LostModePolicy.LOST_LOCATION_INTERVAL_SEC, LostModePolicy.locationIntervalSec(null));
        assertEquals(LostModePolicy.LOST_LOCATION_INTERVAL_SEC, LostModePolicy.locationIntervalSec(60));
        assertEquals(LostModePolicy.LOST_LOCATION_INTERVAL_SEC, LostModePolicy.locationIntervalSec(0));
        assertEquals(5, LostModePolicy.locationIntervalSec(5));
    }

    @Test
    public void freezeWhenStill() {
        assertFalse(LostModePolicy.freezeWhenStill());
    }

    @Test
    public void sirenDuration() {
        assertEquals(LostModePolicy.DEFAULT_SIREN_DURATION_SEC, LostModePolicy.sirenDurationSec(null));
        assertEquals(LostModePolicy.DEFAULT_SIREN_DURATION_SEC, LostModePolicy.sirenDurationSec(1));
        assertEquals(30, LostModePolicy.sirenDurationSec(30));
        assertEquals(600, LostModePolicy.sirenDurationSec(9999));
    }

    @Test
    public void describeForLogHasNoSecrets() {
        String described = LostModePolicy.describeForLog(
                lostConfig(true, "Секретный текст", "+77000000000", "a@b.kz"));
        assertFalse(described.contains("Секретный текст"));
        assertFalse(described.contains("+77000000000"));
        assertFalse(described.contains("a@b.kz"));
        assertTrue(described.contains("lostMode=active"));
        assertTrue(described.contains("hasPhone=true"));
        assertEquals("lostMode=inactive", LostModePolicy.describeForLog(lostConfig(false, "x", "+7", null)));
    }
}
