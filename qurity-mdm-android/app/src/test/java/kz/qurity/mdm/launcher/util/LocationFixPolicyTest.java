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

/**
 * Тесты правила выбора фикса ({@link LocationFixPolicy}).
 *
 * <p>Правило определяет, какая точка попадёт в трек: ошибка здесь возвращает нас к дефекту,
 * из-за которого на карте был «сильный разброс» — в базу уходил грубый сетевой фикс
 * (точность ~100 м) вместо точного GPS-фикса (5–15 м), потому что раньше побеждал первый
 * пришедший, а не лучший.
 */
public class LocationFixPolicyTest {

    @Test
    public void accurateFixBeatsCoarseOne() {
        // GPS 8 м против сетевого 100 м — побеждает GPS.
        assertTrue(LocationFixPolicy.isBetter(8f, 100f));
    }

    @Test
    public void coarseFixDoesNotReplaceAccurateOne() {
        // Обратный порядок: грубый фикс не должен вытеснять уже выбранный точный.
        assertFalse(LocationFixPolicy.isBetter(100f, 8f));
    }

    @Test
    public void equalAccuracyKeepsEarlierCandidate() {
        // Равная точность — кандидат не меняется (иначе выбор дрожал бы между фиксами).
        assertFalse(LocationFixPolicy.isBetter(50f, 50f));
    }

    @Test
    public void unknownAccuracyIsWorst() {
        // 0 / NaN / отрицательное = «точность не сообщена» → вытесняется любым измеренным.
        assertTrue(LocationFixPolicy.isBetter(200f, 0f));
        assertTrue(LocationFixPolicy.isBetter(200f, Float.NaN));
        assertTrue(LocationFixPolicy.isBetter(200f, -1f));
        assertFalse(LocationFixPolicy.isBetter(0f, 200f));
        assertFalse(LocationFixPolicy.isBetter(Float.NaN, 200f));
    }

    @Test
    public void unknownCandidateReplacesNothing() {
        // Фикс без метрики не должен затирать уже выбранный (в т.ч. такой же «неизвестный»).
        assertFalse(LocationFixPolicy.isBetter(0f, 0f));
        assertFalse(LocationFixPolicy.isBetter(Float.NaN, Float.NaN));
    }

    @Test
    public void normalizedMapsInvalidValuesToUnknown() {
        assertTrue(LocationFixPolicy.UNKNOWN_ACCURACY == LocationFixPolicy.normalized(0f));
        assertTrue(LocationFixPolicy.UNKNOWN_ACCURACY == LocationFixPolicy.normalized(-5f));
        assertTrue(LocationFixPolicy.UNKNOWN_ACCURACY == LocationFixPolicy.normalized(Float.NaN));
        assertTrue(12.5f == LocationFixPolicy.normalized(12.5f));
    }
}
