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

package kz.qurity.mdm.launcher.helper;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Тесты логики пароля администратора ({@link AdminPasswordManager}) — модель гибрид A+B:
 * онлайн-пароль (из панели) → локальный override → производный от идентификатора устройства,
 * плюс лимит попыток. Чистые методы не зависят от Android.
 */
public class AdminPasswordManagerTest {

    // --- производный пароль по умолчанию ---

    @Test
    public void deriveDefaultUsesLastSixDigits() {
        assertEquals("789012", AdminPasswordManager.deriveDefault("IMEI-123456789012"));
    }

    @Test
    public void deriveDefaultAlwaysSixDigitsAndDeterministic() {
        String a = AdminPasswordManager.deriveDefault("no-digits-here");
        String b = AdminPasswordManager.deriveDefault("no-digits-here");
        assertEquals(6, a.length());
        assertTrue(a.matches("\\d{6}"));
        assertEquals("значение должно быть детерминированно", a, b);
    }

    @Test
    public void deriveDefaultHandlesNullAndEmpty() {
        assertEquals(6, AdminPasswordManager.deriveDefault(null).length());
        assertEquals(6, AdminPasswordManager.deriveDefault("").length());
        assertTrue(AdminPasswordManager.deriveDefault(null).matches("\\d{6}"));
    }

    // --- приоритет источников ---

    @Test
    public void onlinePasswordHasPriority() {
        String online = CryptoHelper.getSha256String("online-pass");
        String override = CryptoHelper.getSha256String("override-pass");
        String derived = AdminPasswordManager.deriveDefault("123456789012345");

        assertTrue(AdminPasswordManager.matches("online-pass", online, override, derived));
        assertFalse("override не должен работать, когда задан онлайн-пароль",
                AdminPasswordManager.matches("override-pass", online, override, derived));
        assertFalse("производный не должен работать, когда задан онлайн-пароль",
                AdminPasswordManager.matches(derived, online, override, derived));
    }

    @Test
    public void overrideUsedWhenNoOnlinePassword() {
        String override = CryptoHelper.getSha256String("override-pass");
        String derived = AdminPasswordManager.deriveDefault("123456789012345");

        assertTrue(AdminPasswordManager.matches("override-pass", null, override, derived));
        assertFalse(AdminPasswordManager.matches(derived, null, override, derived));
        assertTrue("пустой онлайн-хеш = не задан",
                AdminPasswordManager.matches("override-pass", "", override, derived));
    }

    @Test
    public void derivedUsedWhenNothingSet() {
        String derived = AdminPasswordManager.deriveDefault("123456789012345");
        assertTrue(AdminPasswordManager.matches(derived, null, null, derived));
        assertTrue(AdminPasswordManager.matches(derived, "", "", derived));
        assertFalse(AdminPasswordManager.matches("wrong", null, null, derived));
    }

    @Test
    public void emptyOrNullCandidateRejected() {
        String derived = AdminPasswordManager.deriveDefault("123456789012345");
        assertFalse(AdminPasswordManager.matches(null, null, null, derived));
        assertFalse(AdminPasswordManager.matches("", null, null, derived));
    }

    @Test
    public void legacyMd5HashAcceptedByLength() {
        assertTrue("32 hex = MD5 (старые конфигурации)",
                AdminPasswordManager.matches("legacy", CryptoHelper.getMD5String("legacy"), null, null));
        assertTrue("64 hex = SHA-256",
                AdminPasswordManager.matches("modern", CryptoHelper.getSha256String("modern"), null, null));
    }

    // --- лимит попыток ---

    @Test
    public void attemptsLockAfterMaxFailures() {
        long now = 1_000_000L;
        AdminPasswordManager.AttemptState state = AdminPasswordManager.AttemptState.CLEAN;
        for (int i = 0; i < AdminPasswordManager.MAX_ATTEMPTS - 1; i++) {
            state = AdminPasswordManager.next(state, false, now);
        }
        assertFalse(AdminPasswordManager.isLocked(state, now));
        assertEquals(AdminPasswordManager.MAX_ATTEMPTS - 1, state.failCount);

        state = AdminPasswordManager.next(state, false, now);
        assertTrue("после N неудач ввод временно блокируется",
                AdminPasswordManager.isLocked(state, now));
        assertEquals(0, state.failCount);
        assertEquals(now + AdminPasswordManager.LOCKOUT_MS, state.lockUntilMs);

        assertFalse("после окна блокировка снимается",
                AdminPasswordManager.isLocked(state, now + AdminPasswordManager.LOCKOUT_MS + 1));
    }

    @Test
    public void successResetsAttempts() {
        long now = 5L;
        AdminPasswordManager.AttemptState state = AdminPasswordManager.next(
                AdminPasswordManager.next(AdminPasswordManager.AttemptState.CLEAN, false, now),
                true, now);
        assertEquals(0, state.failCount);
        assertEquals(0L, state.lockUntilMs);
        assertFalse(AdminPasswordManager.isLocked(state, now));
    }
}
