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

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import kz.qurity.mdm.launcher.json.Application;

/**
 * Тесты политики «запрет запуска приложений вне списка конфигурации» ({@link AppLaunchPolicy}).
 *
 * <p>Проверяем ровно те исходы, которые в проде означают «чужое приложение осталось открытым»
 * либо (опаснее) «заблокирован критичный пакет, устройство стало неуправляемым».
 */
public class AppLaunchPolicyTest {

    private static final String OWN = "kz.qurity.mdm.launcher";
    private static final String HOME = "kz.qurity.mdm.launcher";
    private static final String IME = "com.example.ime";
    private static final Set<String> ALLOWED = new HashSet<>(Arrays.asList("com.allowed.app", "com.other.app"));

    private static boolean shouldBlock(String pkg, boolean enabled, boolean locked) {
        return AppLaunchPolicy.shouldBlock(pkg, enabled, locked, ALLOWED, OWN, HOME, IME, false);
    }

    @Test
    public void blocksUnlistedWhenEnabled() {
        assertTrue(shouldBlock("com.evil.app", true, false));
    }

    @Test
    public void allowsListedWhenEnabled() {
        assertFalse(shouldBlock("com.allowed.app", true, false));
    }

    @Test
    public void doesNotBlockWhenDisabled() {
        assertFalse(shouldBlock("com.evil.app", false, false));
    }

    @Test
    public void neverBlocksOwnHomeImeOrSystem() {
        assertFalse(shouldBlock(OWN, true, false));
        assertFalse(shouldBlock(HOME, true, false));
        assertFalse(shouldBlock(IME, true, false));
        assertFalse(shouldBlock(AppLaunchPolicy.SYSTEM_UI_PACKAGE, true, false));
        assertFalse(shouldBlock(AppLaunchPolicy.GSF_PACKAGE, true, false));
        assertFalse(shouldBlock("com.android.packageinstaller", true, false));
        assertFalse(shouldBlock("com.android.permissioncontroller", true, false));
    }

    @Test
    public void settingsBlockedUnlessAllowed() {
        assertTrue(shouldBlock(AppLaunchPolicy.SETTINGS_PACKAGE, true, false));
        assertFalse(AppLaunchPolicy.shouldBlock(AppLaunchPolicy.SETTINGS_PACKAGE, true, false,
                ALLOWED, OWN, HOME, IME, true));
    }

    @Test
    public void emptyAllowedListMeansAllowAll() {
        assertFalse(AppLaunchPolicy.shouldBlock("com.evil.app", true, false,
                Collections.<String>emptySet(), OWN, HOME, IME, false));
        assertFalse(AppLaunchPolicy.shouldBlock("com.evil.app", true, false, null, OWN, HOME, IME, false));
    }

    @Test
    public void lockedBlocksEverythingExceptCritical() {
        assertTrue(AppLaunchPolicy.shouldBlock("com.allowed.app", false, true, ALLOWED, OWN, HOME, IME, false));
        assertFalse(AppLaunchPolicy.shouldBlock(AppLaunchPolicy.SYSTEM_UI_PACKAGE, false, true,
                ALLOWED, OWN, HOME, IME, false));
        assertFalse(AppLaunchPolicy.shouldBlock(OWN, false, true, ALLOWED, OWN, HOME, IME, false));
    }

    @Test
    public void nullOrEmptyPackageIsNotBlocked() {
        assertFalse(shouldBlock(null, true, false));
        assertFalse(shouldBlock("", true, false));
    }

    @Test
    public void allowedPackagesFromSkipsRemovedBlankAndNull() {
        Application keep = new Application();
        keep.setPkg("com.keep.app");
        Application removed = new Application();
        removed.setPkg("com.removed.app");
        removed.setRemove(true);
        Application blank = new Application();
        blank.setPkg("   ");
        Application nullPkg = new Application();

        Set<String> allowed = AppLaunchPolicy.allowedPackagesFrom(
                Arrays.asList(keep, removed, blank, nullPkg, null));

        assertTrue(allowed.contains("com.keep.app"));
        assertFalse(allowed.contains("com.removed.app"));
        assertFalse(allowed.contains(""));
        assertTrue(AppLaunchPolicy.allowedPackagesFrom(null).isEmpty());
    }
}
