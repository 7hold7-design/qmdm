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
 * Тесты политики «экран всегда включён, пока на зарядке» ({@link ScreenOnPolicy}).
 *
 * <p>Значение уходит в {@code Settings.Global.STAY_ON_WHILE_PLUGGED_IN}: ошибка в маске = либо
 * экран продолжает гаснуть (функция «не работает»), либо настройка не снимается после выключения
 * тумблера (политика «залипает» на устройстве).
 */
public class ScreenOnPolicyTest {

    @Test
    public void disabledClearsPolicyToZero() {
        assertEquals("0", ScreenOnPolicy.stayOnWhilePluggedInValue(false));
    }

    @Test
    public void enabledUsesAllPowerSources() {
        // 1 | 2 | 4 = 7 — сеть, USB, беспроводная зарядка.
        assertEquals("7", ScreenOnPolicy.stayOnWhilePluggedInValue(true));
    }

    @Test
    public void pluggedAnyMaskCombinesAllSources() {
        assertTrue((ScreenOnPolicy.PLUGGED_ANY & ScreenOnPolicy.BATTERY_PLUGGED_AC) != 0);
        assertTrue((ScreenOnPolicy.PLUGGED_ANY & ScreenOnPolicy.BATTERY_PLUGGED_USB) != 0);
        assertTrue((ScreenOnPolicy.PLUGGED_ANY & ScreenOnPolicy.BATTERY_PLUGGED_WIRELESS) != 0);
        assertEquals(7, ScreenOnPolicy.PLUGGED_ANY);
    }
}
