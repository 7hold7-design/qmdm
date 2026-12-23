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

    // --- Проверка факта применения (бэклог §11.9) ---

    @Test
    public void evaluateEffectiveWhenEnabledValueMatchesRequest() {
        assertEquals(ScreenOnPolicy.ApplyOutcome.EFFECTIVE,
                ScreenOnPolicy.evaluate(true, 7, false));
    }

    @Test
    public void evaluateEffectiveWhenDisabledAndValueCleared() {
        assertEquals(ScreenOnPolicy.ApplyOutcome.EFFECTIVE,
                ScreenOnPolicy.evaluate(false, 0, false));
    }

    @Test
    public void evaluateEffectiveWhenDesiredStateAlreadyPresentDespiteLockTimeout() {
        // Тайм-аут задан, но на устройстве уже нужное значение: желаемое состояние достигнуто,
        // повода для предупреждения нет (иначе был бы ложный сигнал на каждой синхронизации).
        assertEquals(ScreenOnPolicy.ApplyOutcome.EFFECTIVE,
                ScreenOnPolicy.evaluate(false, 0, true));
    }

    @Test
    public void evaluateSkippedByLockTimeoutWhenEnablingBlocked() {
        // Ровно дефект §11.9: kioskScreenOn=true + keyguardTimeoutSecs>0 → платформа не записала 7.
        assertEquals(ScreenOnPolicy.ApplyOutcome.SKIPPED_BY_LOCK_TIMEOUT,
                ScreenOnPolicy.evaluate(true, 0, true));
    }

    @Test
    public void evaluateSkippedByLockTimeoutWhenClearingBlocked() {
        // Обратная сторона: снять политику тоже нельзя, пока задан тайм-аут блокировки.
        assertEquals(ScreenOnPolicy.ApplyOutcome.SKIPPED_BY_LOCK_TIMEOUT,
                ScreenOnPolicy.evaluate(false, 7, true));
    }

    @Test
    public void evaluateMismatchWithoutLockTimeout() {
        assertEquals(ScreenOnPolicy.ApplyOutcome.MISMATCH,
                ScreenOnPolicy.evaluate(true, 0, false));
        assertEquals(ScreenOnPolicy.ApplyOutcome.MISMATCH,
                ScreenOnPolicy.evaluate(true, 3, false));
    }

    @Test
    public void evaluateUnknownWhenValueUnreadable() {
        // «Не смогли прочитать» не должно превращаться в «политика не применилась».
        assertEquals(ScreenOnPolicy.ApplyOutcome.UNKNOWN,
                ScreenOnPolicy.evaluate(true, null, false));
        assertEquals(ScreenOnPolicy.ApplyOutcome.UNKNOWN,
                ScreenOnPolicy.evaluate(true, null, true));
    }

    @Test
    public void lockTimeoutBlocksOnlyFinitePositiveValues() {
        assertTrue(ScreenOnPolicy.lockTimeoutBlocksStayOn(60_000L));
        assertTrue(ScreenOnPolicy.lockTimeoutBlocksStayOn(1L));
        assertEquals(false, ScreenOnPolicy.lockTimeoutBlocksStayOn(0L));
        assertEquals(false, ScreenOnPolicy.lockTimeoutBlocksStayOn(Long.MAX_VALUE));
        assertEquals(false, ScreenOnPolicy.lockTimeoutBlocksStayOn(null));
    }
}
