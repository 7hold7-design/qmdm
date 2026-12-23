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
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты политики ограничений экрана блокировки ({@link KeyguardFeaturePolicy}, V60).
 *
 * <p>Проверяем то, что в проде означает «панель показала галочку, а локскрин не изменился»
 * (маска собрана неверно или отправлена на неподдерживающем API) и «политику нельзя снять»
 * (пустой набор обязан давать маску 0).
 */
public class KeyguardFeaturePolicyTest {

    @Test
    public void emptyOrNullCsvGivesZeroMask() {
        assertEquals(0, KeyguardFeaturePolicy.maskFor(null, 31));
        assertEquals(0, KeyguardFeaturePolicy.maskFor("", 31));
        assertEquals(0, KeyguardFeaturePolicy.maskFor("  , ", 31));
    }

    @Test
    public void knownNamesSumTheirMasks() {
        assertEquals(2 | 4, KeyguardFeaturePolicy.maskFor("secure_camera,secure_notifications", 31));
        assertEquals(1, KeyguardFeaturePolicy.maskFor("widgets_all", 31));
        assertEquals(512, KeyguardFeaturePolicy.maskFor("shortcuts_all", 34));
    }

    @Test
    public void unknownNamesAreIgnored() {
        assertEquals(2, KeyguardFeaturePolicy.maskFor("secure_camera,no_such_feature", 31));
        assertEquals(0, KeyguardFeaturePolicy.maskFor("no_such_feature", 31));
    }

    @Test
    public void featuresAboveDeviceApiAreNotSent() {
        // 34 > API 31: на устройстве бит не действует — отправлять нельзя (ложный WARN).
        assertEquals(0, KeyguardFeaturePolicy.maskFor("shortcuts_all", 31));
        // Порог включительно: ровно на своём API фича отправляется.
        assertEquals(512, KeyguardFeaturePolicy.maskFor("shortcuts_all", 34));
        assertEquals(2, KeyguardFeaturePolicy.maskFor("secure_camera", 17));
    }

    @Test
    public void biometricsIsComposite() {
        assertEquals(KeyguardFeaturePolicy.maskFor("fingerprint,face,iris", 31),
                KeyguardFeaturePolicy.maskFor("biometrics", 31));
    }

    @Test
    public void describeListsNamesAndNoneForEmptyMask() {
        assertEquals("secure_camera,secure_notifications",
                KeyguardFeaturePolicy.describe(6));
        assertEquals("none", KeyguardFeaturePolicy.describe(0));
        assertTrue(KeyguardFeaturePolicy.describe(416).contains("biometrics"));
    }

    @Test
    public void catalogHasNoDeprecatedOrWildcardEntries() {
        for (KeyguardFeaturePolicy.Feature feature : KeyguardFeaturePolicy.features()) {
            // JUnit 4: сообщение идёт ПЕРВЫМ аргументом.
            assertTrue("нулевая маска не является функцией: " + feature.name(), feature.mask() > 0);
            assertTrue("REMOTE_INPUT deprecated с API 33: " + feature.name(), feature.mask() != 64);
            assertTrue("FEATURES_ALL — вайлдкард", feature.mask() != Integer.MAX_VALUE);
        }
        assertEquals(10, KeyguardFeaturePolicy.features().size());
    }
}
