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
 * Тесты политики «отключить (приостановить) скрытые приложения» ({@link AppSuspendPolicy}, V59).
 *
 * <p>Проверяем то, что в проде означает «bloatware продолжает работать в фоне» (флаг не сработал) и
 * «приостановили критичный пакет» (устройство стало неуправляемым).
 */
public class AppSuspendPolicyTest {

    private static final String OWN = "kz.qurity.mdm.launcher";
    private static final String HOME = "com.sec.android.app.launcher";
    private static final String IME = "com.example.ime";

    private static Application app(String pkg, boolean hidden) {
        Application a = new Application();
        a.setPkg(pkg);
        a.setHidden(hidden);
        return a;
    }

    private static Set<String> desired(boolean flag, List<Application> apps) {
        return AppSuspendPolicy.desiredSuspended(apps, flag, OWN, HOME, IME);
    }

    @Test
    public void flagOffSuspendsNothing() {
        // Флаг выключен — поведение V57: приложения только скрываются, приостанова нет.
        assertTrue(desired(false, Arrays.asList(
                app("com.samsung.android.app.spage", true),
                app("com.samsung.android.bixby.agent", true))).isEmpty());
    }

    @Test
    public void flagOnSuspendsExactlyHiddenApps() {
        Set<String> result = desired(true, Arrays.asList(
                app("com.samsung.android.app.spage", true),
                app("com.other.app", false),
                app("com.samsung.android.bixby.agent", true)));
        assertEquals(new LinkedHashSet<>(Arrays.asList(
                "com.samsung.android.app.spage",
                "com.samsung.android.bixby.agent")), result);
    }

    @Test
    public void protectedPackagesAreNeverSuspended() {
        // Критичные пакеты не приостанавливаются даже при включённом флаге и отметке «скрыть».
        Set<String> result = desired(true, Arrays.asList(
                app(AppHidePolicy.SYSTEM_UI_PACKAGE, true),
                app(AppHidePolicy.GSF_PACKAGE, true),
                app(AppHidePolicy.SETTINGS_PACKAGE, true),
                app(OWN, true),
                app(HOME, true),
                app(IME, true),
                app("com.samsung.android.app.spage", true)));
        assertEquals(new LinkedHashSet<>(Arrays.asList("com.samsung.android.app.spage")), result);
    }

    @Test
    public void appsWithoutHiddenMarkAreNotSuspended() {
        assertTrue(desired(true, Arrays.asList(
                app("com.android.chrome", false),
                app("com.other.app", false))).isEmpty());
    }

    @Test
    public void nullApplicationsGiveEmptySet() {
        assertTrue(desired(true, null).isEmpty());
        assertTrue(desired(false, null).isEmpty());
    }

    @Test
    public void toSuspendIsDesiredMinusCurrent() {
        Set<String> current = new LinkedHashSet<>(Arrays.asList("com.a"));
        Set<String> target = new LinkedHashSet<>(Arrays.asList("com.a", "com.b"));
        assertEquals(new LinkedHashSet<>(Arrays.asList("com.b")),
                AppSuspendPolicy.toSuspend(current, target));
    }

    @Test
    public void disablingFlagReleasesPreviouslySuspended() {
        // Приостановили, затем выключили флаг — приложение должно попасть в toUnsuspend, а не «залипнуть».
        Set<String> current = new LinkedHashSet<>(Arrays.asList("com.samsung.android.app.spage"));
        Set<String> target = desired(false, Arrays.asList(
                app("com.samsung.android.app.spage", true)));
        assertTrue(target.isEmpty());
        assertEquals(current, AppSuspendPolicy.toUnsuspend(current, target));
    }

    @Test
    public void uncheckingHiddenReleasesAndEmptyConfigReleasesAll() {
        Set<String> current = new LinkedHashSet<>(Arrays.asList("com.a", "com.b"));
        // Снятие отметки «скрыть» и полное удаление приложения из конфигурации — оба случая
        // возвращают приложение из приостанова (политика обратима).
        assertFalse(AppSuspendPolicy.toUnsuspend(current,
                desired(true, Arrays.asList(app("com.a", true), app("com.b", false)))).isEmpty());
        assertEquals(current, AppSuspendPolicy.toUnsuspend(current, new LinkedHashSet<>()));
    }
}
