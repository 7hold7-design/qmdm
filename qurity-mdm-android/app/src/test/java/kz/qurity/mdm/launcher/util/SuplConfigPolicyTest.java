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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты правила применения SUPL-сервера ({@link SuplConfigPolicy}).
 *
 * <p>Ошибка здесь означает либо запись в {@code Settings.Global} мусорного адреса, либо
 * необоснованную правку системной настройки (обратная совместимость: поля нет — не трогаем).
 */
public class SuplConfigPolicyTest {

    @Test
    public void normalizedHostTrimsAndBlanksToNull() {
        assertEquals("10.79.6.195", SuplConfigPolicy.normalizeHost("  10.79.6.195  "));
        assertNull(SuplConfigPolicy.normalizeHost("   "));
        assertNull(SuplConfigPolicy.normalizeHost(null));
    }

    @Test
    public void ipv4AndHostnameAreValid() {
        assertTrue(SuplConfigPolicy.isHostValid("10.79.6.195"));
        assertTrue(SuplConfigPolicy.isHostValid("supl.example.local"));
        assertTrue(SuplConfigPolicy.isHostValid("a"));
    }

    @Test
    public void junkHostsAreRejected() {
        assertFalse(SuplConfigPolicy.isHostValid(null));
        assertFalse(SuplConfigPolicy.isHostValid(""));
        assertFalse(SuplConfigPolicy.isHostValid("   "));
        assertFalse(SuplConfigPolicy.isHostValid("host name"));
        assertFalse(SuplConfigPolicy.isHostValid("host:7275"));
        assertFalse(SuplConfigPolicy.isHostValid("-bad.example"));
        assertFalse(SuplConfigPolicy.isHostValid("bad_underscore.example"));
        assertFalse(SuplConfigPolicy.isHostValid("http://supl.example"));
    }

    @Test
    public void portBounds() {
        assertTrue(SuplConfigPolicy.isPortValid(null));
        assertTrue(SuplConfigPolicy.isPortValid(1));
        assertTrue(SuplConfigPolicy.isPortValid(7275));
        assertTrue(SuplConfigPolicy.isPortValid(65535));
        assertFalse(SuplConfigPolicy.isPortValid(0));
        assertFalse(SuplConfigPolicy.isPortValid(70000));
    }

    @Test
    public void resolvePortFallsBackAndClamps() {
        assertEquals(7275, SuplConfigPolicy.resolvePort(null));
        assertEquals(1, SuplConfigPolicy.resolvePort(-5));
        assertEquals(65535, SuplConfigPolicy.resolvePort(999_999));
        assertEquals(7276, SuplConfigPolicy.resolvePort(7276));
    }

    @Test
    public void shouldApplyOnlyWhenEnabledAndValid() {
        assertTrue(SuplConfigPolicy.shouldApply(Boolean.TRUE, "10.79.6.195", 7275));
        assertTrue(SuplConfigPolicy.shouldApply(Boolean.TRUE, "supl.example.local", null));
        // Выключено / поле отсутствует / негодные значения — не применяем.
        assertFalse(SuplConfigPolicy.shouldApply(Boolean.FALSE, "10.79.6.195", 7275));
        assertFalse(SuplConfigPolicy.shouldApply(null, "10.79.6.195", 7275));
        assertFalse(SuplConfigPolicy.shouldApply(Boolean.TRUE, null, 7275));
        assertFalse(SuplConfigPolicy.shouldApply(Boolean.TRUE, "host name", 7275));
        assertFalse(SuplConfigPolicy.shouldApply(Boolean.TRUE, "10.79.6.195", 0));
    }
}
