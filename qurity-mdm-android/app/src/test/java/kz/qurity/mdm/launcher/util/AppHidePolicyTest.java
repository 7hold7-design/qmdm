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

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import kz.qurity.mdm.launcher.json.Application;

/**
 * Тесты политики скрытия приложений ({@link AppHidePolicy}).
 *
 * <p>Проверяем то, что в проде означает «критичный пакет скрыт — устройство стало
 * неуправляемым» и «политика не возвращает приложение — скрытие залипло».
 */
public class AppHidePolicyTest {

    private static final String OWN = "kz.qurity.mdm.launcher";
    private static final String HOME = "com.sec.android.app.launcher";
    private static final String IME = "com.example.ime";

    private static Application app(String pkg, boolean hidden) {
        Application a = new Application();
        a.setPkg(pkg);
        a.setHidden(hidden);
        return a;
    }

    private static Set<String> desired(List<Application> apps) {
        return AppHidePolicy.desiredHidden(apps, OWN, HOME, IME);
    }

    @Test
    public void protectsSystemPackages() {
        assertTrue(AppHidePolicy.isProtected(AppHidePolicy.SYSTEM_UI_PACKAGE, OWN, HOME, IME));
        assertTrue(AppHidePolicy.isProtected(AppHidePolicy.GSF_PACKAGE, OWN, HOME, IME));
        assertTrue(AppHidePolicy.isProtected(AppHidePolicy.SETTINGS_PACKAGE, OWN, HOME, IME));
        assertTrue(AppHidePolicy.isProtected("com.android.packageinstaller", OWN, HOME, IME));
        assertTrue(AppHidePolicy.isProtected("com.android.permissioncontroller", OWN, HOME, IME));
        assertTrue(AppHidePolicy.isProtected("android", OWN, HOME, IME));
    }

    @Test
    public void protectsOwnHomeAndIme() {
        assertTrue(AppHidePolicy.isProtected(OWN, OWN, HOME, IME));
        assertTrue(AppHidePolicy.isProtected(HOME, OWN, HOME, IME));
        assertTrue(AppHidePolicy.isProtected(IME, OWN, HOME, IME));
    }

    @Test
    public void normalAppIsNotProtected() {
        assertFalse(AppHidePolicy.isProtected("com.samsung.android.app.spage", OWN, HOME, IME));
    }

    @Test
    public void desiredCollectsOnlyHiddenApps() {
        Set<String> result = desired(Arrays.asList(
                app("com.samsung.android.app.spage", true),
                app("com.other.app", false),
                app("com.samsung.android.bixby.agent", true)));
        assertEquals(new LinkedHashSet<>(Arrays.asList(
                "com.samsung.android.app.spage",
                "com.samsung.android.bixby.agent")), result);
    }

    @Test
    public void desiredSkipsProtectedEvenIfFlagged() {
        Set<String> result = desired(Arrays.asList(
                app(AppHidePolicy.SYSTEM_UI_PACKAGE, true),
                app(OWN, true),
                app(HOME, true),
                app("com.samsung.android.app.spage", true)));
        assertEquals(new LinkedHashSet<>(Arrays.asList("com.samsung.android.app.spage")), result);
    }

    @Test
    public void toHideIsDesiredMinusCurrent() {
        Set<String> current = new LinkedHashSet<>(Arrays.asList("com.a"));
        Set<String> desired = new LinkedHashSet<>(Arrays.asList("com.a", "com.b"));
        assertEquals(new LinkedHashSet<>(Arrays.asList("com.b")),
                AppHidePolicy.toHide(current, desired));
    }

    @Test
    public void toUnhideIsCurrentMinusDesired() {
        Set<String> current = new LinkedHashSet<>(Arrays.asList("com.a", "com.b"));
        Set<String> desired = new LinkedHashSet<>(Arrays.asList("com.a"));
        assertEquals(new LinkedHashSet<>(Arrays.asList("com.b")),
                AppHidePolicy.toUnhide(current, desired));
    }

    @Test
    public void uncheckingReversesHiding() {
        // Скрыли приложение, затем сняли отметку — оно должно попасть в toUnhide, а не «залипнуть».
        Set<String> current = new LinkedHashSet<>(Arrays.asList("com.samsung.android.app.spage"));
        Set<String> desired = desired(Arrays.asList(app("com.samsung.android.app.spage", false)));
        assertTrue(desired.isEmpty());
        assertEquals(current, AppHidePolicy.toUnhide(current, desired));
    }

    @Test
    public void emptyDesiredUnhidesPreviouslyHidden() {
        Set<String> current = new LinkedHashSet<>(Arrays.asList("com.a", "com.b"));
        assertEquals(current, AppHidePolicy.toUnhide(current, new LinkedHashSet<>()));
    }

    @Test
    public void newlyReportedSkipsAlreadyReported() {
        // «Пакета нет» — состояние, а не событие: повторно о нём не сообщаем, иначе журнал
        // устройства заполняется одинаковыми WARN на каждой синхронизации конфигурации.
        Set<String> reported = new LinkedHashSet<>(Arrays.asList("com.absent.a", "com.absent.b"));
        Set<String> skippedNow = new LinkedHashSet<>(Arrays.asList(
                "com.absent.a", "com.absent.b", "com.absent.c"));
        assertEquals(new LinkedHashSet<>(Arrays.asList("com.absent.c")),
                AppHidePolicy.newlyReported(reported, skippedNow));
    }

    @Test
    public void newlyReportedRepeatsAfterSituationChanges() {
        // Пакет убрали из конфигурации (набор пропущенных стал пуст), затем вернули —
        // сообщение должно появиться снова, а не «залипнуть» отключённым.
        Set<String> reported = new LinkedHashSet<>(Arrays.asList("com.absent.a"));
        assertEquals(new LinkedHashSet<String>(),
                AppHidePolicy.newlyReported(reported, new LinkedHashSet<String>()));
        assertEquals(new LinkedHashSet<>(Arrays.asList("com.absent.a")),
                AppHidePolicy.newlyReported(new LinkedHashSet<String>(),
                        new LinkedHashSet<>(Arrays.asList("com.absent.a"))));
    }

    @Test
    public void newlyReportedHandlesNulls() {
        assertEquals(new LinkedHashSet<>(Arrays.asList("com.absent.a")),
                AppHidePolicy.newlyReported(null,
                        new LinkedHashSet<>(Arrays.asList("com.absent.a"))));
        assertTrue(AppHidePolicy.newlyReported(null, null).isEmpty());
        assertTrue(AppHidePolicy.newlyReported(new LinkedHashSet<String>(), null).isEmpty());
    }
}
