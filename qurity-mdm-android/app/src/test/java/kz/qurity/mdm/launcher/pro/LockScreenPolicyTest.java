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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты правила «не отменять ограничение, заданное конфигурацией».
 *
 * <p>Инвариант: экран блокировки сам включает {@code DISALLOW_CREATE_WINDOWS} и обязан снять
 * его при разблокировке — кроме случая, когда ограничение пришло из
 * {@code configurations.restrictions}. Иначе разблокировка тихо отменяла бы политику админа.
 */
public class LockScreenPolicyTest {

    /**
     * Имя ограничения {@code UserManager.DISALLOW_CREATE_WINDOWS} (API 21). Локальная строка —
     * чтобы чистая логика не зависела от Android-класса; соответствие зафиксировано в
     * {@code LockScreenPolicyTest}.
     */
    private static final String RESTRICTION = "no_create_windows";

    @Test
    public void nullOrEmptyListDoesNotRequireAnything() {
        assertFalse(LockScreenPolicy.isRestrictionRequired(null, RESTRICTION));
        assertFalse(LockScreenPolicy.isRestrictionRequired("", RESTRICTION));
    }

    @Test
    public void singleRestrictionIsFound() {
        assertTrue(LockScreenPolicy.isRestrictionRequired(RESTRICTION, RESTRICTION));
    }

    @Test
    public void restrictionIsFoundInsideCsvWithSpaces() {
        assertTrue(LockScreenPolicy.isRestrictionRequired(
                "no_install_apps, no_create_windows,no_uninstall_apps", RESTRICTION));
    }

    @Test
    public void missingRestrictionIsNotReported() {
        assertFalse(LockScreenPolicy.isRestrictionRequired(
                "no_install_apps,no_uninstall_apps", RESTRICTION));
    }

    @Test
    public void namesAreCaseSensitive() {
        // Имена — константы UserManager; «No_Create_Windows» не то же самое.
        assertFalse(LockScreenPolicy.isRestrictionRequired("NO_CREATE_WINDOWS", RESTRICTION));
    }

    @Test
    public void substringIsNotAMatch() {
        // Подстрока не должна считаться совпадением (иначе ложно «уже задано»).
        assertFalse(LockScreenPolicy.isRestrictionRequired("no_create_windows_extra", RESTRICTION));
        assertFalse(LockScreenPolicy.isRestrictionRequired("xno_create_windows", RESTRICTION));
    }

    @Test
    public void leadingAndTrailingSpacesAreTolerated() {
        assertTrue(LockScreenPolicy.isRestrictionRequired("  " + RESTRICTION + "  ", RESTRICTION));
    }
}
