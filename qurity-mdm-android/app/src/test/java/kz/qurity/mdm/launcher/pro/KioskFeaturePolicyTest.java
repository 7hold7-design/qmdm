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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Тесты чистой логики маски lock task-фич ({@link KioskFeaturePolicy}).
 *
 * <p>Маска — «обратная» по природе: она перечисляет РАЗРЕШЁННОЕ, а не запрещённое.
 * Ошибка здесь означает либо лишние возможности у пользователя (кнопка «Недавние»,
 * шаттер), либо сломанный киоск (пропал Home, когда он разрешён). Поэтому инварианты
 * зафиксированы явно.
 */
public class KioskFeaturePolicyTest {

    @Test
    public void noneWhenEverythingDisabled() {
        // Всё запрещено + кнопка питания заблокирована → ровно LOCK_TASK_FEATURE_NONE.
        assertEquals(KioskFeaturePolicy.FEATURE_NONE,
                KioskFeaturePolicy.features(false, false, false, false, false, true));
    }

    @Test
    public void recentsEnablesOverviewWithoutHome() {
        // «Недавние» разрешены: должен появиться ТОЛЬКО OVERVIEW, без неявного Home
        // (именно этот дефект был в старой маске `8|4`).
        int features = KioskFeaturePolicy.features(false, true, false, false, false, true);
        assertTrue((features & KioskFeaturePolicy.FEATURE_OVERVIEW) != 0);
        assertEquals(0, features & KioskFeaturePolicy.FEATURE_HOME);
    }

    @Test
    public void homeEnablesOnlyHomeBit() {
        int features = KioskFeaturePolicy.features(true, false, false, false, false, true);
        assertTrue((features & KioskFeaturePolicy.FEATURE_HOME) != 0);
        assertEquals(0, features & KioskFeaturePolicy.FEATURE_OVERVIEW);
    }

    @Test
    public void notificationsAndSystemInfoAreIndependentBits() {
        int features = KioskFeaturePolicy.features(false, false, true, true, false, true);
        assertTrue((features & KioskFeaturePolicy.FEATURE_NOTIFICATIONS) != 0);
        assertTrue((features & KioskFeaturePolicy.FEATURE_SYSTEM_INFO) != 0);
        assertEquals(0, features & KioskFeaturePolicy.FEATURE_HOME);
        assertEquals(0, features & KioskFeaturePolicy.FEATURE_KEYGUARD);
    }

    @Test
    public void powerButtonBlockedRemovesGlobalActions() {
        // kioskLockButtons == true → «заблокировать кнопку питания» → диалога питания нет.
        int features = KioskFeaturePolicy.features(false, false, false, false, false, true);
        assertEquals(0, features & KioskFeaturePolicy.FEATURE_GLOBAL_ACTIONS);
    }

    @Test
    public void powerButtonAllowedAddsGlobalActions() {
        // kioskLockButtons == false → прежнее поведение: диалог питания доступен.
        int features = KioskFeaturePolicy.features(false, false, false, false, false, false);
        assertTrue((features & KioskFeaturePolicy.FEATURE_GLOBAL_ACTIONS) != 0);
    }

    @Test
    public void allFeaturesEnabled() {
        int features = KioskFeaturePolicy.features(true, true, true, true, true, false);
        int expected = KioskFeaturePolicy.FEATURE_HOME
                | KioskFeaturePolicy.FEATURE_OVERVIEW
                | KioskFeaturePolicy.FEATURE_NOTIFICATIONS
                | KioskFeaturePolicy.FEATURE_SYSTEM_INFO
                | KioskFeaturePolicy.FEATURE_KEYGUARD
                | KioskFeaturePolicy.FEATURE_GLOBAL_ACTIONS;
        assertEquals(expected, features);
    }

    @Test
    public void constantsMatchPlatformLockTaskFeatures() {
        // Значения обязаны совпадать с DevicePolicyManager.LOCK_TASK_FEATURE_* (API 28).
        // Проверяем здесь, потому что в JVM-тесте нельзя обратиться к Android-классу,
        // а несоответствие привело бы к неверной маске на устройстве.
        assertEquals(0, KioskFeaturePolicy.FEATURE_NONE);
        assertEquals(1, KioskFeaturePolicy.FEATURE_SYSTEM_INFO);
        assertEquals(2, KioskFeaturePolicy.FEATURE_NOTIFICATIONS);
        assertEquals(4, KioskFeaturePolicy.FEATURE_HOME);
        assertEquals(8, KioskFeaturePolicy.FEATURE_OVERVIEW);
        assertEquals(16, KioskFeaturePolicy.FEATURE_GLOBAL_ACTIONS);
        assertEquals(32, KioskFeaturePolicy.FEATURE_KEYGUARD);
    }
}
