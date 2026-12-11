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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

import org.junit.Test;

/**
 * Тесты TOTP по векторам RFC 6238 (Appendix B) — первоисточник значений,
 * а не «своя реализация против своей».
 */
public class TotpPolicyTest {

    /** RFC 6238, Appendix B: секрет для SHA-1 (20 байт ASCII). */
    private static final byte[] SECRET_SHA1 = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
    /** RFC 6238, Appendix B: секрет для SHA-256 (32 байта ASCII). */
    private static final byte[] SECRET_SHA256 = "12345678901234567890123456789012".getBytes(StandardCharsets.US_ASCII);

    // ------------------------------------------------------------------
    // Векторы RFC 6238, Appendix B (8 цифр, шаг 30 с)
    // ------------------------------------------------------------------

    @Test
    public void rfc6238Sha1Vectors() {
        assertEquals("94287082", TotpPolicy.code(SECRET_SHA1, 59L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("07081804", TotpPolicy.code(SECRET_SHA1, 1111111109L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("14050471", TotpPolicy.code(SECRET_SHA1, 1111111111L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("89005924", TotpPolicy.code(SECRET_SHA1, 1234567890L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("69279037", TotpPolicy.code(SECRET_SHA1, 2000000000L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("65353130", TotpPolicy.code(SECRET_SHA1, 20000000000L, 30, 8, TotpPolicy.Algorithm.SHA1));
    }

    @Test
    public void rfc6238Sha256Vectors() {
        assertEquals("46119246", TotpPolicy.code(SECRET_SHA256, 59L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("68084774", TotpPolicy.code(SECRET_SHA256, 1111111109L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("67062674", TotpPolicy.code(SECRET_SHA256, 1111111111L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("91819424", TotpPolicy.code(SECRET_SHA256, 1234567890L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("90698825", TotpPolicy.code(SECRET_SHA256, 2000000000L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("77737706", TotpPolicy.code(SECRET_SHA256, 20000000000L, 30, 8, TotpPolicy.Algorithm.SHA256));
    }

    @Test
    public void sixDigitCodeIsLastSixDigitsOfTheEightDigitOne() {
        assertEquals("287082", TotpPolicy.code(SECRET_SHA1, 59L, 30, 6, TotpPolicy.Algorithm.SHA1));
        assertEquals("119246", TotpPolicy.code(SECRET_SHA256, 59L, 30, 6, TotpPolicy.Algorithm.SHA256));
    }

    // ------------------------------------------------------------------
    // Base32
    // ------------------------------------------------------------------

    @Test
    public void base32RoundTrip() {
        byte[] secret = new byte[32];
        new Random(7L).nextBytes(secret);
        byte[] decoded = TotpPolicy.base32Decode(TotpPolicy.base32Encode(secret));
        assertNotNull(decoded);
        assertTrue(Arrays.equals(secret, decoded));
    }

    @Test
    public void base32EncodeKnownRfc4648Value() {
        // RFC 4648 §10: "foobar" -> "MZXW6YTBOI"
        assertEquals("MZXW6YTBOI", TotpPolicy.base32Encode("foobar".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    public void base32DecodeToleratesCaseSpacesDashesAndPadding() {
        byte[] expected = "foobar".getBytes(StandardCharsets.US_ASCII);
        assertTrue(Arrays.equals(expected, TotpPolicy.base32Decode("mzxw6ytboi======")));
        assertTrue(Arrays.equals(expected, TotpPolicy.base32Decode("MZXW 6YTB-OI")));
        assertNull(TotpPolicy.base32Decode("!!!"));
    }
    // ------------------------------------------------------------------
    // Проверка кода: окно и replay-guard
    // ------------------------------------------------------------------

    @Test
    public void verifyAcceptsCodeOfCurrentStep() {
        String code = TotpPolicy.code(SECRET_SHA256, 60000L, 30, 6, TotpPolicy.Algorithm.SHA256);
        TotpPolicy.Result r = TotpPolicy.verify(SECRET_SHA256, code, 60000L, 30, 6,
                TotpPolicy.Algorithm.SHA256, TotpPolicy.WINDOW_STEPS, -1L);
        assertTrue(r.ok);
        assertEquals(TotpPolicy.stepAt(60000L, 30), r.step);
    }

    @Test
    public void verifyAcceptsCodesWithinWindow() {
        long now = 60000L;
        for (long offset = -1; offset <= 1; offset++) {
            String code = TotpPolicy.code(SECRET_SHA256, now + offset * 30, 30, 6, TotpPolicy.Algorithm.SHA256);
            assertTrue("offset=" + offset, TotpPolicy.verify(SECRET_SHA256, code, now, 30, 6,
                    TotpPolicy.Algorithm.SHA256, 1, -1L).ok);
        }
    }

    @Test
    public void verifyRejectsCodeOutsideWindow() {
        long now = 60000L;
        String farCode = TotpPolicy.code(SECRET_SHA256, now + 3 * 30, 30, 6, TotpPolicy.Algorithm.SHA256);
        assertFalse(TotpPolicy.verify(SECRET_SHA256, farCode, now, 30, 6,
                TotpPolicy.Algorithm.SHA256, 1, -1L).ok);
    }

    @Test
    public void verifyRejectsReplayOfAlreadyAcceptedCode() {
        long now = 60000L;
        String code = TotpPolicy.code(SECRET_SHA256, now, 30, 6, TotpPolicy.Algorithm.SHA256);
        TotpPolicy.Result first = TotpPolicy.verify(SECRET_SHA256, code, now, 30, 6,
                TotpPolicy.Algorithm.SHA256, 1, -1L);
        assertTrue(first.ok);
        // Повторный ввод того же кода — отклонён (шаг уже принят).
        assertFalse(TotpPolicy.verify(SECRET_SHA256, code, now, 30, 6,
                TotpPolicy.Algorithm.SHA256, 1, first.step).ok);
    }

    @Test
    public void verifyRejectsMalformedOrWrongCodes() {
        assertFalse(TotpPolicy.verify(SECRET_SHA256, null, 60000L, 30, 6,
                TotpPolicy.Algorithm.SHA256, 1, -1L).ok);
        assertFalse(TotpPolicy.verify(SECRET_SHA256, "12345", 60000L, 30, 6,
                TotpPolicy.Algorithm.SHA256, 1, -1L).ok);
        assertFalse(TotpPolicy.verify(SECRET_SHA256, "abcdef", 60000L, 30, 6,
                TotpPolicy.Algorithm.SHA256, 1, -1L).ok);
        assertFalse(TotpPolicy.verify(SECRET_SHA256, "000000", 60000L, 30, 6,
                TotpPolicy.Algorithm.SHA256, 1, -1L).ok);
        assertFalse(TotpPolicy.isCodeWellFormed("1234567", 6));
        assertTrue(TotpPolicy.isCodeWellFormed("123456", 6));
    }

    // ------------------------------------------------------------------
    // Секреты, otpauth-URI, код восстановления
    // ------------------------------------------------------------------

    @Test
    public void generatedSecretHasExpectedBase32Length() {
        assertEquals(32, TotpPolicy.generateSecret(TotpPolicy.Algorithm.SHA1, new Random(1L)).length());
        assertEquals(52, TotpPolicy.generateSecret(TotpPolicy.Algorithm.SHA256, new Random(1L)).length());
    }

    @Test
    public void generatedCodeVerifiesWithGeneratedSecret() {
        String base32 = TotpPolicy.generateSecret(TotpPolicy.Algorithm.SHA256, new Random(5L));
        byte[] secret = TotpPolicy.base32Decode(base32);
        assertNotNull(secret);
        String code = TotpPolicy.code(secret, 1234567890L, 30, 6, TotpPolicy.Algorithm.SHA256);
        assertTrue(TotpPolicy.verify(secret, code, 1234567890L, 30, 6,
                TotpPolicy.Algorithm.SHA256, 1, -1L).ok);
    }

    @Test
    public void otpauthUriContainsSecretAlgorithmDigitsAndPeriod() {
        String uri = TotpPolicy.otpauthUri("Qurity MDM", "RF8N90KMN9J", "MZXW6YTBOI",
                TotpPolicy.Algorithm.SHA256, 6, 30);
        assertTrue(uri.startsWith("otpauth://totp/Qurity%20MDM%3ARF8N90KMN9J?secret=MZXW6YTBOI"));
        assertTrue(uri.contains("&issuer=Qurity%20MDM"));
        assertTrue(uri.contains("&algorithm=SHA256"));
        assertTrue(uri.contains("&digits=6"));
        assertTrue(uri.contains("&period=30"));
    }

    @Test
    public void recoveryCodeHashMatchesAfterNormalization() {
        String hash = TotpPolicy.recoveryCodeHash("abcd-efgh-jk");
        assertEquals(64, hash.length());
        assertTrue(TotpPolicy.matchesRecoveryCode("ABCD EFGH JK", hash));
        assertFalse(TotpPolicy.matchesRecoveryCode("ABCD EFGH JL", hash));
        assertFalse(TotpPolicy.matchesRecoveryCode("", hash));
        assertFalse(TotpPolicy.matchesRecoveryCode("ABCD", ""));
    }

    @Test
    public void secondsOfMillisConvertsEpochMillisToRfcSeconds() {
        // Дефект 2026-12-11: UI передавал System.currentTimeMillis() туда, где ожидались секунды
        // (шаг уезжал в 1000 раз, код не совпадал). Тест фиксирует конвенцию единиц.
        assertEquals(59L, TotpPolicy.secondsOfMillis(59000L));
        assertEquals(1111111109L, TotpPolicy.secondsOfMillis(1111111109000L));
        // И проверяем вектор RFC 6238, полученный ЧЕРЕЗ миллисекунды (тот же путь, что в UI):
        assertEquals("94287082", TotpPolicy.code(SECRET_SHA1, TotpPolicy.secondsOfMillis(59000L),
                30, 8, TotpPolicy.Algorithm.SHA1));
        assertTrue(TotpPolicy.verify(SECRET_SHA1, "94287082", TotpPolicy.secondsOfMillis(59000L),
                30, 8, TotpPolicy.Algorithm.SHA1, TotpPolicy.WINDOW_STEPS, -1L).ok);
    }

    @Test
    public void verifyStepUpStyleCallWithMillisIsAcceptedAndWithMillisAsSecondsIsNot() {
        // Так вызывают UI и менеджер: миллисекунды -> секунды внутри.
        long nowMillis = 59000L + 1000L;
        String code = TotpPolicy.code(SECRET_SHA256, TotpPolicy.secondsOfMillis(nowMillis),
                30, 6, TotpPolicy.Algorithm.SHA256);
        assertTrue(TotpPolicy.verify(SECRET_SHA256, code, TotpPolicy.secondsOfMillis(nowMillis),
                30, 6, TotpPolicy.Algorithm.SHA256, TotpPolicy.WINDOW_STEPS, -1L).ok);
        // Регрессия исходного дефекта: миллисекунды, переданные как «секунды», не принимаются.
        assertFalse(TotpPolicy.verify(SECRET_SHA256, code, nowMillis,
                30, 6, TotpPolicy.Algorithm.SHA256, TotpPolicy.WINDOW_STEPS, -1L).ok);
    }

    @Test
    public void generatedRecoveryCodeIsDigitsOnly() {
        String code = TotpPolicy.generateRecoveryCode(new Random(3L));
        assertEquals(TotpPolicy.RECOVERY_LENGTH, code.length());
        assertTrue("код восстановления должен состоять только из цифр: " + code,
                code.matches("\\d{" + TotpPolicy.RECOVERY_LENGTH + "}"));
    }

    @Test
    public void generatedRecoveryCodeMatchesItsHash() {
        String code = TotpPolicy.generateRecoveryCode(new Random(7L));
        assertTrue(TotpPolicy.matchesRecoveryCode(code, TotpPolicy.recoveryCodeHash(code)));
        // Пробелы/разделители нормализуются (обратная совместимость с прежним форматом).
        assertTrue(TotpPolicy.matchesRecoveryCode(" " + code + " ", TotpPolicy.recoveryCodeHash(code)));
        String other = code.substring(0, TotpPolicy.RECOVERY_LENGTH - 1)
                + (code.endsWith("0") ? "1" : "0");
        assertFalse(TotpPolicy.matchesRecoveryCode(other, TotpPolicy.recoveryCodeHash(code)));
    }
}