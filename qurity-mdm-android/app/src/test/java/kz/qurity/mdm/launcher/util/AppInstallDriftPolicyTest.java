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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import kz.qurity.mdm.launcher.json.Application;

/**
 * Тесты политики «отсутствует приложение из конфигурации» ({@link AppInstallDriftPolicy}).
 *
 * <p>Проверяем именно тот сценарий, который владелец воспроизвёл на {@code RF8NA0A7SPB}:
 * приложение удалили на телефоне → конфигурация обязана вернуть его при ближайшей сверке.
 * Ошибка в одну сторону — «пропавшее приложение не возвращается часами», в другую — лишние
 * перечитывания конфигурации и попытки установки системных/неустанавливаемых приложений.
 */
public class AppInstallDriftPolicyTest {

    private static Application app(String pkg, String url) {
        Application a = new Application();
        a.setPkg(pkg);
        a.setUrl(url);
        a.setType(Application.TYPE_APP);
        return a;
    }

    private static Set<String> installedSet(String... pkgs) {
        return new HashSet<>(Arrays.asList(pkgs));
    }

    private static AppInstallDriftPolicy.PackageChecker checker(Set<String> installed) {
        return installed::contains;
    }

    @Test
    public void missingInstallableAppIsDetected() {
        List<Application> apps = Collections.singletonList(app("io.heckel.ntfy", "https://srv/a.apk"));
        assertTrue(AppInstallDriftPolicy.missingConfigApp(apps, checker(installedSet())));
    }

    @Test
    public void presentAppIsNotADrift() {
        List<Application> apps = Collections.singletonList(app("io.heckel.ntfy", "https://srv/a.apk"));
        assertFalse(AppInstallDriftPolicy.missingConfigApp(apps, checker(installedSet("io.heckel.ntfy"))));
    }

    @Test
    public void appWithoutUrlIsIgnoredSystemApp() {
        // Системное приложение или приложение без APK-ссылки ставить нечем — не расхождение.
        List<Application> apps = Collections.singletonList(app("com.android.chrome", ""));
        assertFalse(AppInstallDriftPolicy.missingConfigApp(apps, checker(installedSet())));
    }

    @Test
    public void appMarkedForRemovalIsNotDrift() {
        Application a = app("com.example.old", "https://srv/old.apk");
        a.setRemove(true);
        assertFalse(AppInstallDriftPolicy.missingConfigApp(Collections.singletonList(a), checker(installedSet())));
    }

    @Test
    public void webAndIntentEntriesAreIgnored() {
        Application web = app("com.example.web", "https://example.com");
        web.setType(Application.TYPE_WEB);
        Application intent = app("com.example.intent", "https://srv/i.apk");
        intent.setType(Application.TYPE_INTENT);
        List<Application> apps = new ArrayList<>(Arrays.asList(web, intent));
        assertFalse(AppInstallDriftPolicy.missingConfigApp(apps, checker(installedSet())));
    }

    @Test
    public void oneMissingAmongManyIsDrift() {
        List<Application> apps = new ArrayList<>(Arrays.asList(
                app("com.ulfdittmer.android.ping", "https://srv/ping.apk"),
                app("im.vector.app", "https://srv/element.apk"),
                app("io.heckel.ntfy", "https://srv/ntfy.apk")));
        assertTrue(AppInstallDriftPolicy.missingConfigApp(apps,
                checker(installedSet("com.ulfdittmer.android.ping", "im.vector.app"))));
    }

    @Test
    public void emptyOrNullConfigIsNotDrift() {
        assertFalse(AppInstallDriftPolicy.missingConfigApp(null, checker(installedSet())));
        assertFalse(AppInstallDriftPolicy.missingConfigApp(Collections.emptyList(), checker(installedSet())));
    }

    @Test
    public void nullCheckerIsNotDrift() {
        List<Application> apps = Collections.singletonList(app("io.heckel.ntfy", "https://srv/a.apk"));
        assertFalse(AppInstallDriftPolicy.missingConfigApp(apps, null));
    }
}
