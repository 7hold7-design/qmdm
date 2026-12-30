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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Тесты политики «удаление приложений вне списка конфигурации» ({@link UninstallPolicy}).
 *
 * <p>Проверяем ровно те исходы, которые в проде означают либо «стороннее приложение осталось на
 * устройстве», либо (опаснее) «удалён критичный/системный пакет — устройство стало
 * неуправляемым». Удаление необратимо, поэтому цена ошибки здесь максимальна.
 */
public class UninstallPolicyTest {

    private static final String OWN = "kz.qurity.mdm.launcher";
    private static final String HOME = "com.sec.android.app.launcher";
    private static final String IME = "com.example.ime";
    private static final Set<String> ALLOWED = new HashSet<>(Arrays.asList("com.allowed.app", "com.other.app"));
    private static final Set<String> LAUNCHERS = new HashSet<>(Arrays.asList(
            OWN, HOME, "com.miui.home"));

    private static List<UninstallPolicy.Installed> installed(Object... pkgAndSystem) {
        List<UninstallPolicy.Installed> list = new ArrayList<>();
        for (int i = 0; i < pkgAndSystem.length; i += 2) {
            list.add(new UninstallPolicy.Installed((String) pkgAndSystem[i], (Boolean) pkgAndSystem[i + 1]));
        }
        return list;
    }

    private static Set<String> compute(List<UninstallPolicy.Installed> installed, boolean enabled) {
        return UninstallPolicy.undesiredInstalled(installed, ALLOWED, enabled, OWN, HOME, IME, LAUNCHERS);
    }

    @Test
    public void removesForeignSideLoadedAppWhenEnabled() {
        Set<String> result = compute(installed("com.sideloaded.app", false), true);
        assertEquals(1, result.size());
        assertTrue(result.contains("com.sideloaded.app"));
    }

    @Test
    public void doesNothingWhenDisabled() {
        assertTrue(compute(installed("com.sideloaded.app", false), false).isEmpty());
    }

    @Test
    public void doesNothingWhenAllowedListEmpty() {
        // «Нечем запрещать» — иначе устройство без настроенного списка лишилось бы всего ПО.
        Set<String> result = UninstallPolicy.undesiredInstalled(
                installed("com.sideloaded.app", false), new HashSet<String>(), true,
                OWN, HOME, IME, LAUNCHERS);
        assertTrue(result.isEmpty());
    }

    @Test
    public void keepsAllowedApps() {
        assertTrue(compute(installed("com.allowed.app", false), true).isEmpty());
    }

    @Test
    public void neverRemovesSystemApps() {
        assertTrue(compute(installed("com.samsung.android.app.spage", true), true).isEmpty());
    }

    @Test
    public void neverRemovesOwnPackage() {
        assertTrue(compute(installed(OWN, false), true).isEmpty());
    }

    @Test
    public void neverRemovesAnyLauncher() {
        assertTrue(compute(installed("com.miui.home", false), true).isEmpty());
    }

    @Test
    public void neverRemovesSystemUiAndSettings() {
        assertTrue(compute(installed(
                AppLaunchPolicy.SYSTEM_UI_PACKAGE, false,
                AppLaunchPolicy.SETTINGS_PACKAGE, false,
                AppLaunchPolicy.GSF_PACKAGE, false), true).isEmpty());
    }

    @Test
    public void emptyInstalledListYieldsNothing() {
        assertTrue(UninstallPolicy.undesiredInstalled(
                new ArrayList<UninstallPolicy.Installed>(), ALLOWED, true, OWN, HOME, IME, LAUNCHERS).isEmpty());
    }

    @Test
    public void nullInstalledAndNullAllowedAreSafe() {
        assertTrue(UninstallPolicy.undesiredInstalled(null, ALLOWED, true, OWN, HOME, IME, LAUNCHERS).isEmpty());
        assertTrue(UninstallPolicy.undesiredInstalled(
                installed("com.x", false), null, true, OWN, HOME, IME, LAUNCHERS).isEmpty());
    }

    @Test
    public void mixedListKeepsOnlyForeignNonSystem() {
        Set<String> result = compute(installed(
                "com.allowed.app", false,
                "com.sideload.a", false,
                "com.sideload.b", false,
                "com.samsung.system", true,
                HOME, false,
                IME, false), true);
        assertEquals(2, result.size());
        assertTrue(result.contains("com.sideload.a"));
        assertTrue(result.contains("com.sideload.b"));
        assertFalse(result.contains("com.allowed.app"));
        assertFalse(result.contains("com.samsung.system"));
        assertFalse(result.contains(HOME));
        assertFalse(result.contains(IME));
    }

    @Test
    public void blankPackageIsIgnored() {
        assertTrue(compute(installed("  ", false), true).isEmpty());
    }
}
