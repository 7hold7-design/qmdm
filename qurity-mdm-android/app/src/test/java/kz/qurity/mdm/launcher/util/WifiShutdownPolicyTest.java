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

/**
 * Тесты политики перевода устройства на мобильный канал ({@link WifiShutdownPolicy}).
 *
 * <p>Ошибка в разборе/сериализации списка отключённых сетей = либо сети не гасятся (Wi-Fi
 * «перехватывает» трафик и сервер недоступен), либо политика становится необратимой (сети не
 * возвращаются в строй при {@code config.wifi = true}).
 */
public class WifiShutdownPolicyTest {

    @Test
    public void parseNullAndBlankYieldEmpty() {
        assertTrue(WifiShutdownPolicy.parseIds(null).isEmpty());
        assertTrue(WifiShutdownPolicy.parseIds("").isEmpty());
        assertTrue(WifiShutdownPolicy.parseIds("   ").isEmpty());
    }

    @Test
    public void parseTrimsAndReadsSeparatedIds() {
        assertEquals(Arrays.asList(1, 2, 3), WifiShutdownPolicy.parseIds("1, 2 ,3"));
    }

    @Test
    public void parseDeduplicatesPreservingOrder() {
        assertEquals(Arrays.asList(3, 1), WifiShutdownPolicy.parseIds("3,1,3"));
    }

    @Test
    public void parseSkipsGarbageWithoutThrowing() {
        // «мусорный» идентификатор пропускаем, корректные рядом сохраняем.
        assertEquals(Arrays.asList(1, 2), WifiShutdownPolicy.parseIds("1,x,2"));
    }

    @Test
    public void parseKeepsNegativeIds() {
        assertEquals(Collections.singletonList(-5), WifiShutdownPolicy.parseIds("-5"));
    }

    @Test
    public void formatEmptyAndNullYieldEmptyString() {
        assertEquals("", WifiShutdownPolicy.formatIds(null));
        assertEquals("", WifiShutdownPolicy.formatIds(Collections.<Integer>emptyList()));
    }

    @Test
    public void formatJoinsWithComma() {
        assertEquals("1,2", WifiShutdownPolicy.formatIds(Arrays.asList(1, 2)));
    }

    @Test
    public void formatRoundTripsWithParse() {
        assertEquals(Arrays.asList(4, 7), WifiShutdownPolicy.parseIds(
                WifiShutdownPolicy.formatIds(Arrays.asList(4, 7))));
    }

    @Test
    public void idsToDisableSkipsAlreadyKnown() {
        // Сеть 2 уже отключена «нами» — её не трогаем; отключаем только 1 и 3.
        assertEquals(Arrays.asList(1, 3),
                WifiShutdownPolicy.idsToDisable(Arrays.asList(1, 2, 3), Arrays.asList(2)));
    }

    @Test
    public void idsToDisableWithNoKnownReturnsAllConfigured() {
        assertEquals(Arrays.asList(1, 2),
                WifiShutdownPolicy.idsToDisable(Arrays.asList(1, 2), Collections.<Integer>emptyList()));
    }

    @Test
    public void idsToDisableHandlesNullAndDuplicates() {
        assertEquals(Arrays.asList(5),
                WifiShutdownPolicy.idsToDisable(Arrays.asList(5, 5, null), null));
        assertTrue(WifiShutdownPolicy.idsToDisable(null, null).isEmpty());
    }

    // ─────────────────────────── Микропомощник «Wi-Fi off» ───────────────────────────

    @Test
    public void helperCalledOnAndroid10WhenInstalledAndSigned() {
        // Android 10 (API 29) и ниже: платформа не даёт переключать радио — зовём помощника.
        assertEquals(WifiShutdownPolicy.HelperDecision.CALL,
                WifiShutdownPolicy.decideHelper(29, true, true));
        assertEquals(WifiShutdownPolicy.HelperDecision.CALL,
                WifiShutdownPolicy.decideHelper(24, true, true));
    }

    @Test
    public void helperNotNeededOnAndroid11AndAbove() {
        // API 30+: Device Owner переключает радио сам — помощник не вызывается даже установленный.
        assertEquals(WifiShutdownPolicy.HelperDecision.NOT_NEEDED,
                WifiShutdownPolicy.decideHelper(30, true, true));
        assertEquals(WifiShutdownPolicy.HelperDecision.NOT_NEEDED,
                WifiShutdownPolicy.decideHelper(36, false, false));
    }

    @Test
    public void helperMissingOrForeignSignatureFallsBackToNetworkShutdown() {
        assertEquals(WifiShutdownPolicy.HelperDecision.NOT_INSTALLED,
                WifiShutdownPolicy.decideHelper(29, false, true));
        assertEquals(WifiShutdownPolicy.HelperDecision.SIGNATURE_MISMATCH,
                WifiShutdownPolicy.decideHelper(29, true, false));
    }

    @Test
    public void signatureMatchIsCaseInsensitiveAndSetBased() {
        assertTrue(WifiShutdownPolicy.signatureMatches(
                Arrays.asList("ab12", "CD34"), Arrays.asList("cd34")));
        // Ротация ключа: достаточно совпадения одной подписи из набора.
        assertTrue(WifiShutdownPolicy.signatureMatches(
                Arrays.asList("11", "22"), Arrays.asList("33", "22")));
    }

    @Test
    public void signatureMismatchAndEmptyInputsAreFalse() {
        assertFalse(WifiShutdownPolicy.signatureMatches(Arrays.asList("ab"), Arrays.asList("cd")));
        assertFalse(WifiShutdownPolicy.signatureMatches(null, Arrays.asList("cd")));
        assertFalse(WifiShutdownPolicy.signatureMatches(Arrays.asList("ab"), null));
        assertFalse(WifiShutdownPolicy.signatureMatches(
                Collections.<String>emptyList(), Arrays.asList("cd")));
        // null-элементы не должны давать «совпадение».
        assertFalse(WifiShutdownPolicy.signatureMatches(
                Arrays.asList((String) null), Arrays.asList((String) null)));
    }
}
