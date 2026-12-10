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

import kz.qurity.mdm.launcher.json.ApplicationSetting;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Тесты политики слияния настроек приложений ({@link AppSettingsMergePolicy}).
 *
 * <p>Проверяется главное обещание варианта C: свежее значение, выставленное на устройстве, **выживает**
 * синхронизацию, но политика «только чтение» и состав настроек остаются за сервером.
 */
public class AppSettingsMergePolicyTest {

    private static final String PKG = "kz.qurity.mdm.launcher";

    private static ApplicationSetting setting(String value, long lastUpdate, boolean readOnly) {
        ApplicationSetting s = new ApplicationSetting();
        s.setPackageId(PKG);
        s.setName("proxy");
        s.setType(1);
        s.setValue(value);
        s.setReadOnly(readOnly);
        s.setLastUpdate(lastUpdate);
        return s;
    }

    private static Map<String, ApplicationSetting> localOf(ApplicationSetting... settings) {
        Map<String, ApplicationSetting> map = new HashMap<>();
        for (ApplicationSetting s : settings) {
            map.put(AppSettingsMergePolicy.keyOf(s), s);
        }
        return map;
    }

    @Test
    public void serverValueWinsWhenNewerOrEqual() {
        ApplicationSetting server = setting("from-server", 200L, false);
        ApplicationSetting local = setting("from-device", 100L, false);

        Map<String, ApplicationSetting> result =
                AppSettingsMergePolicy.merge(List.of(server), localOf(local));

        assertEquals(1, result.size());
        assertEquals("from-server", result.get(PKG + ".proxy").getValue());

        // Равенство времени — тоже победа сервера (детерминированно)
        ApplicationSetting equal = setting("from-device-equal", 200L, false);
        assertEquals("from-server",
                AppSettingsMergePolicy.merge(List.of(server), localOf(equal)).get(PKG + ".proxy").getValue());
    }

    @Test
    public void newerDeviceValueSurvivesSync() {
        ApplicationSetting server = setting("from-server", 200L, false);
        ApplicationSetting local = setting("from-device", 300L, false);

        ApplicationSetting effective = AppSettingsMergePolicy.merge(List.of(server), localOf(local))
                .get(PKG + ".proxy");

        assertEquals("from-device", effective.getValue());
        assertEquals(300L, effective.getLastUpdate());
        assertFalse(effective.isReadOnly());
    }

    @Test
    public void readOnlySettingAlwaysComesFromServer() {
        ApplicationSetting server = setting("locked-by-panel", 200L, true);
        ApplicationSetting local = setting("device-tried-to-change", 300L, false);

        ApplicationSetting effective = AppSettingsMergePolicy.merge(List.of(server), localOf(local))
                .get(PKG + ".proxy");

        assertEquals("locked-by-panel", effective.getValue());
        assertEquals(200L, effective.getLastUpdate());
        assertTrue(effective.isReadOnly());
    }

    @Test
    public void deviceOnlySettingIsDropped() {
        ApplicationSetting server = setting("from-server", 200L, false);
        ApplicationSetting deviceOnly = new ApplicationSetting();
        deviceOnly.setPackageId(PKG);
        deviceOnly.setName("device_only_key");
        deviceOnly.setValue("x");
        deviceOnly.setLastUpdate(500L);

        Map<String, ApplicationSetting> result = AppSettingsMergePolicy.merge(
                List.of(server), localOf(server, deviceOnly));

        assertEquals(1, result.size());
        assertNull(result.get(PKG + ".device_only_key"));
    }

    @Test
    public void serverObjectsAreNotMutated() {
        ApplicationSetting server = setting("from-server", 200L, false);
        ApplicationSetting local = setting("from-device", 300L, false);

        AppSettingsMergePolicy.merge(List.of(server), localOf(local));

        assertEquals("from-server", server.getValue());
        assertEquals(200L, server.getLastUpdate());
    }

    @Test
    public void emptyAndNullInputsProduceEmptyMap() {
        assertTrue(AppSettingsMergePolicy.merge(null, localOf(setting("v", 1L, false))).isEmpty());
        assertTrue(AppSettingsMergePolicy.merge(List.of(), null).isEmpty());
        // Записи без packageId/имени пропускаются (не создают «мусорный» ключ)
        ApplicationSetting broken = new ApplicationSetting();
        broken.setValue("v");
        assertTrue(AppSettingsMergePolicy.merge(List.of(broken), null).isEmpty());
    }
}
