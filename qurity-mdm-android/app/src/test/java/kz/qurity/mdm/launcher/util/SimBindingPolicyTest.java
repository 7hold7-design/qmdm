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

import org.junit.Test;

/**
 * Тесты чистой логики привязки устройства к ICCID ({@link SimBindingPolicy}).
 *
 * <p>Ошибка в решении стоит дорого: ложная блокировка «забриковывает» управляемое устройство,
 * а пропуск (не распознали чужую карту) делает саму политику фикцией. Отдельно проверяется
 * безопасная деградация: нет привязки / нет ICCID — экран НЕ блокируется.
 */
public class SimBindingPolicyTest {

    private static final String CORPORATE = "8940103000000012345";

    @Test
    public void nullWhitelistIsNoAction() {
        assertEquals(SimBindingPolicy.Decision.NO_ACTION,
                SimBindingPolicy.decide(null, CORPORATE));
    }

    @Test
    public void blankWhitelistIsNoAction() {
        assertEquals(SimBindingPolicy.Decision.NO_ACTION,
                SimBindingPolicy.decide("   ", CORPORATE));
    }

    @Test
    public void missingIccidIsNoAction() {
        // ICCID недоступен (нет подписки/нет разрешения) — не блокируем (защита от «кирпича»).
        assertEquals(SimBindingPolicy.Decision.NO_ACTION,
                SimBindingPolicy.decide(CORPORATE, (String) null, (String) null));
        assertEquals(SimBindingPolicy.Decision.NO_ACTION,
                SimBindingPolicy.decide(CORPORATE, "", "  "));
    }

    @Test
    public void exactMatchAllowed() {
        assertEquals(SimBindingPolicy.Decision.ALLOWED,
                SimBindingPolicy.decide(CORPORATE, CORPORATE));
    }

    @Test
    public void prefixMatchAllowed() {
        assertEquals(SimBindingPolicy.Decision.ALLOWED,
                SimBindingPolicy.decide("89401030000000", CORPORATE));
    }

    @Test
    public void foreignSimLocks() {
        assertEquals(SimBindingPolicy.Decision.LOCK,
                SimBindingPolicy.decide(CORPORATE, "4200103000000099999"));
    }

    @Test
    public void commaSeparatedAnyMatch() {
        String allowed = "123456789012345678,8940103000000012345";
        assertEquals(SimBindingPolicy.Decision.ALLOWED,
                SimBindingPolicy.decide(allowed, CORPORATE));
    }

    @Test
    public void secondSlotMatchAllowed() {
        // Первый слот чужой, второй — привязанный: разрешаем (карта есть на любом слоте).
        assertEquals(SimBindingPolicy.Decision.ALLOWED,
                SimBindingPolicy.decide(CORPORATE, "4209", CORPORATE));
    }

    @Test
    public void foreignOnBothSlotsLocks() {
        assertEquals(SimBindingPolicy.Decision.LOCK,
                SimBindingPolicy.decide(CORPORATE, "4209", "4210"));
    }

    @Test
    public void whitespaceInWhitelistAndIccidTolerated() {
        assertEquals(SimBindingPolicy.Decision.ALLOWED,
                SimBindingPolicy.decide(" 89401030000000 , 4200 ", "  8940103000000012345 "));
    }
}
