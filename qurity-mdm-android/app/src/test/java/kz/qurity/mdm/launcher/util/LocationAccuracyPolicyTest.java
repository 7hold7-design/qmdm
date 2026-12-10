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
 * Тесты фильтра точности геолокации ({@link LocationAccuracyPolicy}).
 *
 * <p>Ошибка здесь либо пускает на сервер грубые точки (ложные геозоны, «телепорты» на карте),
 * либо отбрасывает валидные фиксы. Порог приходит из конфигурации; поведение при выключенном
 * фильтре (0) обязано совпадать с прежними версиями.
 */
public class LocationAccuracyPolicyTest {

    @Test
    public void coarseFixIsRejected() {
        // Сетевой фикс 135 м при пороге 100 м — отбрасываем (как в инциденте NITec).
        assertFalse(LocationAccuracyPolicy.isAcceptable(135.6f, 100));
    }

    @Test
    public void accurateFixIsAccepted() {
        assertTrue(LocationAccuracyPolicy.isAcceptable(8f, 100));
    }

    @Test
    public void boundaryValueIsAccepted() {
        // Ровно на пороге — принимаем (<=).
        assertTrue(LocationAccuracyPolicy.isAcceptable(100f, 100));
    }

    @Test
    public void unknownAccuracyIsAccepted() {
        // 0/NaN = «провайдер не сообщил» → не отбрасываем.
        assertTrue(LocationAccuracyPolicy.isAcceptable(0f, 100));
        assertTrue(LocationAccuracyPolicy.isAcceptable(Float.NaN, 100));
    }

    @Test
    public void disabledThresholdAcceptsEverything() {
        // 0 и отрицательный порог — фильтр отключён (обратная совместимость).
        assertTrue(LocationAccuracyPolicy.isAcceptable(5000f, 0));
        assertTrue(LocationAccuracyPolicy.isAcceptable(5000f, -1));
    }
}
