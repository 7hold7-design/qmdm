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

package kz.qurity.mdm.launcher.pro;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Тесты политики переключения киоска ({@link KioskCommandPolicy}).
 *
 * <p>Инварианты: киоск запускается только когда он требуется конфигурацией и известно основное
 * приложение; повторный запуск на самом лаунчере не выполняется (обновляется список приложений);
 * выключение киоска выходит из lock task только если он идёт.
 */
public class KioskCommandPolicyTest {

    private static final String OWN = "kz.qurity.mdm.launcher";
    private static final String KIOSK_APP = "kz.qurity.shumomer";

    @Test
    public void startsKioskWhenRequiredAndAppConfigured() {
        assertEquals(KioskCommandPolicy.Action.START,
                KioskCommandPolicy.decide(true, KIOSK_APP, OWN, false));
    }

    @Test
    public void startsKioskOnLauncherWhenNotRunningYet() {
        // Основное приложение — сам лаунчер, lock task ещё не идёт: нужен запуск.
        assertEquals(KioskCommandPolicy.Action.START,
                KioskCommandPolicy.decide(true, OWN, OWN, false));
    }

    @Test
    public void updatesAllowedAppsWhenLauncherKioskAlreadyRunning() {
        assertEquals(KioskCommandPolicy.Action.UPDATE_ALLOWED_APPS,
                KioskCommandPolicy.decide(true, OWN, OWN, true));
    }

    @Test
    public void doesNothingWhenMainAppIsNotConfigured() {
        // Киоск требуется, но основное приложение не задано — запускать нечем.
        assertEquals(KioskCommandPolicy.Action.NONE,
                KioskCommandPolicy.decide(true, null, OWN, false));
        assertEquals(KioskCommandPolicy.Action.NONE,
                KioskCommandPolicy.decide(true, "   ", OWN, false));
    }

    @Test
    public void unlocksKioskWhenNoLongerRequired() {
        assertEquals(KioskCommandPolicy.Action.UNLOCK,
                KioskCommandPolicy.decide(false, KIOSK_APP, OWN, true));
    }

    @Test
    public void doesNothingWhenNotRequiredAndNotRunning() {
        assertEquals(KioskCommandPolicy.Action.NONE,
                KioskCommandPolicy.decide(false, KIOSK_APP, OWN, false));
    }

    @Test
    public void trimsConfiguredPackageName() {
        assertEquals(KioskCommandPolicy.Action.START,
                KioskCommandPolicy.decide(true, "  " + KIOSK_APP + "  ", OWN, false));
    }
}
