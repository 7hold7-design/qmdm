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
    /** Лаунчеры (HOME-приложения) — исключения. */
    private static final Set<String> LAUNCHERS = new HashSet<>(Arrays.asList(
            "kz.qurity.mdm.launcher", "com.sec.android.app.launcher", "com.miui.home"));

    private static boolean shouldBlock(String pkg, boolean enabled, boolean locked) {
        return AppLaunchPolicy.shouldBlock(pkg, enabled, locked, ALLOWED, OWN, HOME, IME, LAUNCHERS);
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
    public void settingsAlwaysAllowed() {
        // Правило проекта (2026-12-24): системные «Настройки» — исключение, блокировать нельзя.
        assertFalse(shouldBlock(AppLaunchPolicy.SETTINGS_PACKAGE, true, false));
        // Даже при блокировке администратором «Настройки» остаются доступны как системный минимум.
        assertFalse(AppLaunchPolicy.shouldBlock(AppLaunchPolicy.SETTINGS_PACKAGE, false, true,
                ALLOWED, OWN, HOME, IME, LAUNCHERS));
    }

    @Test
    public void anyLauncherAlwaysAllowed() {
        // Любой лаунчер (не только текущий HOME) — исключение (правило проекта, 2026-12-24).
        assertFalse(shouldBlock("com.sec.android.app.launcher", true, false));
        assertFalse(shouldBlock("com.miui.home", true, false));
    }

    @Test
    public void emptyAllowedListMeansAllowAll() {
        assertFalse(AppLaunchPolicy.shouldBlock("com.evil.app", true, false,
                Collections.<String>emptySet(), OWN, HOME, IME, LAUNCHERS));
        assertFalse(AppLaunchPolicy.shouldBlock("com.evil.app", true, false, null, OWN, HOME, IME, LAUNCHERS));
    }

    @Test
    public void lockedBlocksEverythingExceptCritical() {
        assertTrue(AppLaunchPolicy.shouldBlock("com.allowed.app", false, true, ALLOWED, OWN, HOME, IME, LAUNCHERS));
        assertFalse(AppLaunchPolicy.shouldBlock(AppLaunchPolicy.SYSTEM_UI_PACKAGE, false, true,
                ALLOWED, OWN, HOME, IME, LAUNCHERS));
        assertFalse(AppLaunchPolicy.shouldBlock(OWN, false, true, ALLOWED, OWN, HOME, IME, LAUNCHERS));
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

    @Test
    public void returnsToDefaultLauncherWhenRunDefaultLauncherEnabled() {
        // «Запускать с другим лаунчером»: Qurity MDM своим HOME не является — возвращаем на штатный.
        assertTrue(AppLaunchPolicy.shouldReturnToDefaultLauncher(Boolean.TRUE, true));
    }

    @Test
    public void staysInQmdmWhenRunDefaultLauncherDisabledOrSet() {
        assertFalse(AppLaunchPolicy.shouldReturnToDefaultLauncher(Boolean.FALSE, false));
        // Даже если по факту Qurity MDM HOME не является, явная конфигурация важнее.
        assertFalse(AppLaunchPolicy.shouldReturnToDefaultLauncher(Boolean.FALSE, true));
    }

    @Test
    public void fallsBackToActualHomeWhenFlagMissing() {
        // Поле конфигурации не задано: решение по факту — является ли Qurity MDM текущим HOME.
        assertFalse(AppLaunchPolicy.shouldReturnToDefaultLauncher(null, true));
        assertTrue(AppLaunchPolicy.shouldReturnToDefaultLauncher(null, false));
    }

    @Test
    public void blockedAppIsMinimizedSilentlyInStockLauncherMode() {
        // Дефект/запрос владельца 2026-12-24: при работе со штатным лаунчером (One UI) блокировка
        // приложения — ТИХОЕ сворачивание на рабочий стол, БЕЗ окна «Доступ запрещён» QMDM.
        // Решение о «тихом» режиме — то же, что и «куда возвращать»: true ⇒ окно не показываем.
        assertTrue(AppLaunchPolicy.shouldReturnToDefaultLauncher(Boolean.TRUE, true));
        // В режиме QMDM-лаунчера (runDefaultLauncher=false) окно остаётся — режим «с окном».
        assertFalse(AppLaunchPolicy.shouldReturnToDefaultLauncher(Boolean.FALSE, true));
    }

    @Test
    public void doesNotOpenDefaultLauncherWhenQmdmIsHome() {
        // Дефект 2026-12-29 (киоск): QMDM сам является HOME. Возврат на «лаунчер по умолчанию»
        // означал бы самоперезапуск HOME → цикл «HOME → launch → finish → HOME» → лаунчер вешается.
        assertFalse(AppLaunchPolicy.shouldOpenDefaultLauncher(true));
    }

    @Test
    public void opensDefaultLauncherWhenQmdmIsNotHome() {
        // Штатный лаунчер (One UI): QMDM HOME не является — возврат на рабочий стол разрешён.
        assertTrue(AppLaunchPolicy.shouldOpenDefaultLauncher(false));
    }
}
