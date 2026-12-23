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
import java.util.Collections;
import java.util.LinkedHashSet;

/**
 * Тесты планирования ограничений устройства ({@link RestrictionPolicy}).
 *
 * <p>Ошибка в diff приводит к тому, что ограничение либо «залипает» на устройстве после
 * снятия в панели, либо снимается и не возвращается после установки приложений — обе ситуации
 * выглядят как «всё применилось».
 */
public class RestrictionPolicyTest {

    @Test
    public void parseTrimsDedupesAndDropsBlanks() {
        assertEquals(
                Arrays.asList("no_config_wifi", "no_install_apps"),
                RestrictionPolicy.parse(" no_config_wifi ,, no_install_apps , no_config_wifi "));
    }

    @Test
    public void parseNullAndBlank() {
        assertTrue(RestrictionPolicy.parse(null).isEmpty());
        assertTrue(RestrictionPolicy.parse("").isEmpty());
        assertTrue(RestrictionPolicy.parse("  ,  ").isEmpty());
    }

    @Test
    public void planAddsNewRemovesGoneKeepsUnchanged() {
        // applied: wifi + install ; desired: wifi + camera
        // => добавить camera, снять install, wifi не трогать
        RestrictionPolicy.Plan plan = RestrictionPolicy.plan(
                "no_config_wifi,no_install_apps",
                "no_config_wifi,disallow_camera_toggle");

        assertEquals(Collections.singletonList("disallow_camera_toggle"), plan.toAdd);
        assertEquals(Collections.singletonList("no_install_apps"), plan.toRemove);
        assertFalse(plan.isEmpty());
    }

    @Test
    public void planNoChangesIsEmpty() {
        RestrictionPolicy.Plan plan = RestrictionPolicy.plan(
                "no_config_wifi,disallow_camera_toggle",
                "disallow_camera_toggle,no_config_wifi");
        assertTrue(plan.isEmpty());
    }

    @Test
    public void planFromEmptyAddsAll() {
        RestrictionPolicy.Plan plan = RestrictionPolicy.plan("", "disallow_camera_toggle,no_config_wifi");
        assertEquals(Arrays.asList("disallow_camera_toggle", "no_config_wifi"), plan.toAdd);
        assertTrue(plan.toRemove.isEmpty());
    }

    @Test
    public void planToEmptyRemovesAll() {
        RestrictionPolicy.Plan plan = RestrictionPolicy.plan("disallow_camera_toggle,no_config_wifi", null);
        assertEquals(Arrays.asList("disallow_camera_toggle", "no_config_wifi"), plan.toRemove);
        assertTrue(plan.toAdd.isEmpty());
    }

    @Test
    public void withoutRemovesValues() {
        assertEquals(
                Collections.singletonList("disallow_camera_toggle"),
                RestrictionPolicy.without(
                        Arrays.asList("no_install_apps", "disallow_camera_toggle", "no_uninstall_apps"),
                        "no_install_apps,no_uninstall_apps"));
        assertTrue(RestrictionPolicy.without(null, "no_install_apps").isEmpty());
    }

    @Test
    public void toCsvRoundTrip() {
        assertEquals("disallow_camera_toggle,no_config_wifi",
                RestrictionPolicy.toCsv(Arrays.asList("disallow_camera_toggle", "no_config_wifi")));
        assertEquals("", RestrictionPolicy.toCsv(Collections.<String>emptyList()));
    }

    /**
     * Дефект §10 (платформа молча игнорирует неизвестный ключ): исключения нет, но ограничение
     * не сохранено — состояние «запрошено → фактически» обязано быть видно.
     */
    @Test
    public void mismatchedDetectsSilentlyIgnoredKey() {
        assertEquals(
                Collections.singletonList("disallow_config_private_dns"),
                RestrictionPolicy.mismatched(
                        Arrays.asList("disallow_config_private_dns", "no_control_apps"),
                        true,
                        new LinkedHashSet<>(Collections.singletonList("no_control_apps"))));
    }

    @Test
    public void mismatchedEmptyWhenAllApplied() {
        assertTrue(RestrictionPolicy.mismatched(
                Arrays.asList("no_control_apps", "disallow_camera_toggle"),
                true,
                new LinkedHashSet<>(Arrays.asList("no_control_apps", "disallow_camera_toggle")))
                .isEmpty());
    }

    /** Снятие: ключ просили убрать, а он остался («залип») — расхождение; убран — тишина. */
    @Test
    public void mismatchedForRemovalDetectsStuckKey() {
        assertEquals(
                Collections.singletonList("no_control_apps"),
                RestrictionPolicy.mismatched(
                        Collections.singletonList("no_control_apps"),
                        false,
                        new LinkedHashSet<>(Collections.singletonList("no_control_apps"))));
        assertTrue(RestrictionPolicy.mismatched(
                Collections.singletonList("no_control_apps"),
                false,
                new LinkedHashSet<String>())
                .isEmpty());
    }

    /** «Не смог прочитать фактический набор» ≠ «не применилось»: ложных предупреждений быть не должно. */
    @Test
    public void mismatchedUnreadableStateIsNotReported() {
        assertTrue(RestrictionPolicy.mismatched(
                Collections.singletonList("no_control_apps"), true, null).isEmpty());
        assertTrue(RestrictionPolicy.mismatched(null, true, new LinkedHashSet<String>()).isEmpty());
    }

    @Test
    public void mismatchedSkipsBlanksAndDuplicates() {
        assertEquals(
                Collections.singletonList("disallow_camera_toggle"),
                RestrictionPolicy.mismatched(
                        Arrays.asList(" ", "disallow_camera_toggle", "disallow_camera_toggle", null),
                        true,
                        new LinkedHashSet<String>()));
    }
}
