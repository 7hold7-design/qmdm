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
import java.util.List;

import kz.qurity.mdm.launcher.json.AppInventoryRequest;

/**
 * Тесты сканера установленных приложений ({@link InstalledAppsScanner}).
 *
 * <p>Проверяем то, что сервер проверить не может: правильно ли клиент отличает системные
 * приложения и честно ли ставит признак «список обрезан». Иначе панель показала бы
 * неполный список как полный, и администратор не увидел бы часть приложений.
 */
public class InstalledAppsScannerTest {

    private static AppInventoryRequest.AppEntry entry(String pkg, boolean system) {
        AppInventoryRequest.AppEntry e = new AppInventoryRequest.AppEntry();
        e.setPkg(pkg);
        e.setName(pkg);
        e.setSystem(system);
        return e;
    }

    @Test
    public void detectsSystemAppsByFlags() {
        assertTrue(InstalledAppsScanner.isSystemApp(InstalledAppsScanner.FLAG_SYSTEM));
        assertTrue(InstalledAppsScanner.isSystemApp(InstalledAppsScanner.FLAG_UPDATED_SYSTEM_APP));
        // Системное + ещё какие-то флаги — всё ещё системное.
        assertTrue(InstalledAppsScanner.isSystemApp(
                InstalledAppsScanner.FLAG_SYSTEM | 8 /* FLAG_EXTERNAL_STORAGE */));
        assertFalse(InstalledAppsScanner.isSystemApp(0));
        // Флаг внешнего хранилища сам по себе НЕ делает приложение системным.
        assertFalse(InstalledAppsScanner.isSystemApp(8));
    }

    @Test
    public void buildKeepsAllEntriesWhenUnderLimit() {
        List<AppInventoryRequest.AppEntry> entries = new ArrayList<>();
        entries.add(entry("com.a.app", false));
        entries.add(entry("com.b.app", true));

        AppInventoryRequest request = InstalledAppsScanner.build(entries);

        assertEquals(2, request.getEntries().size());
        assertEquals(Boolean.FALSE, request.getTruncated());
    }

    @Test
    public void buildMarksTruncatedWhenOverLimit() {
        List<AppInventoryRequest.AppEntry> entries = new ArrayList<>();
        for (int i = 0; i <= AppInventoryRequest.MAX_ENTRIES + 5; i++) {
            entries.add(entry("com.p" + i + ".app", false));
        }

        AppInventoryRequest request = InstalledAppsScanner.build(entries);

        assertEquals(AppInventoryRequest.MAX_ENTRIES, request.getEntries().size());
        assertEquals(Boolean.TRUE, request.getTruncated());
    }

    @Test
    public void buildToleratesNullInputAndNullEntries() {
        assertTrue(InstalledAppsScanner.build(null).getEntries().isEmpty());
        assertEquals(Boolean.FALSE, InstalledAppsScanner.build(null).getTruncated());

        List<AppInventoryRequest.AppEntry> entries = new ArrayList<>();
        entries.add(null);
        entries.add(entry("com.a.app", true));
        AppInventoryRequest request = InstalledAppsScanner.build(entries);
        assertEquals(1, request.getEntries().size());
        assertEquals(Boolean.FALSE, request.getTruncated());
    }
}
