package com.qmdm.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты TOTP по векторам RFC 6238 (Appendix B) — <b>те же значения, что у клиента</b>
 * ({@code qurity-mdm-android}: {@code TotpPolicyTest}): политика «сервер = клиент» едина.
 *
 * <p>Проверяются и «грабли» прогона 2026-12-11: усечка HOTP обязана считаться от
 * <b>последнего</b> байта хеша (SHA-1 → 19, SHA-256 → 31); при ошибке «всегда hash[19]»
 * коды не совпадают с аутентификатором.
 */
class TotpPolicyTest {

    /** RFC 6238, Appendix B: секрет SHA-1 (20 байт ASCII). */
    private static final byte[] SECRET_SHA1 = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
    /** RFC 6238, Appendix B: секрет SHA-256 (32 байта ASCII). */
    private static final byte[] SECRET_SHA256 = "12345678901234567890123456789012".getBytes(StandardCharsets.US_ASCII);

    @Test
    @DisplayName("RFC 6238 SHA-1: 6 векторов (8 цифр, шаг 30 с)")
    void rfc6238Sha1Vectors() {
        assertEquals("94287082", TotpPolicy.code(SECRET_SHA1, 59L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("07081804", TotpPolicy.code(SECRET_SHA1, 1111111109L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("14050471", TotpPolicy.code(SECRET_SHA1, 1111111111L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("89005924", TotpPolicy.code(SECRET_SHA1, 1234567890L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("69279037", TotpPolicy.code(SECRET_SHA1, 2000000000L, 30, 8, TotpPolicy.Algorithm.SHA1));
        assertEquals("65353130", TotpPolicy.code(SECRET_SHA1, 20000000000L, 30, 8, TotpPolicy.Algorithm.SHA1));
    }

    @Test
    @DisplayName("RFC 6238 SHA-256: 6 векторов; 6-значный код = младшие цифры (119246 при T=59)")
    void rfc6238Sha256Vectors() {
        assertEquals("46119246", TotpPolicy.code(SECRET_SHA256, 59L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("68084774", TotpPolicy.code(SECRET_SHA256, 1111111109L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("67062674", TotpPolicy.code(SECRET_SHA256, 1111111111L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("91819424", TotpPolicy.code(SECRET_SHA256, 1234567890L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("90698825", TotpPolicy.code(SECRET_SHA256, 2000000000L, 30, 8, TotpPolicy.Algorithm.SHA256));
        assertEquals("77737706", TotpPolicy.code(SECRET_SHA256, 20000000000L, 30, 8, TotpPolicy.Algorithm.SHA256));
        // Дефолт панели — 6 цифр: младшие 6 цифр вектора (ровно как у клиента).
        assertEquals("119246", TotpPolicy.code(SECRET_SHA256, 59L, 30, TotpPolicy.DIGITS,
                TotpPolicy.Algorithm.SHA256));
    }

    @Test
    @DisplayName("Base32: round-trip и код по Base32 совпадает с байтовым секретом")
    void base32RoundTrip() {
        String encoded = TotpPolicy.base32Encode(SECRET_SHA256);
        assertNotNull(encoded);
        assertNotNull(TotpPolicy.base32Decode(encoded));
        assertEquals("119246", TotpPolicy.code(encoded, 59L, 30, TotpPolicy.DIGITS,
                TotpPolicy.Algorithm.SHA256));
        // Нормализация: регистр/дефисы/пробелы/padding игнорируются.
        String decorated = encoded.toLowerCase().replaceAll("(.{8})", "$1-");
        assertEquals("119246", TotpPolicy.code(decorated, 59L, 30, TotpPolicy.DIGITS,
                TotpPolicy.Algorithm.SHA256));
        assertNull(TotpPolicy.base32Decode("0118!"));
    }

    @Test
    @DisplayName("Окно ±1 шаг принимает соседний код, replay-guard запрещает повтор")
    void windowAndReplayGuard() {
        long now = 1_700_000_000L;
        String codeNow = TotpPolicy.code(SECRET_SHA256, now, 30, 6, TotpPolicy.Algorithm.SHA256);
        String codeNext = TotpPolicy.code(SECRET_SHA256, now + 30, 30, 6, TotpPolicy.Algorithm.SHA256);

        TotpPolicy.Result accepted = TotpPolicy.verify(SECRET_SHA256, codeNext, now, 30, 6,
                TotpPolicy.Algorithm.SHA256, TotpPolicy.WINDOW_STEPS, -1L);
        assertTrue(accepted.ok, "код следующего шага обязан приниматься окном ±1");
        assertTrue(accepted.step > TotpPolicy.stepAt(now, 30));

        // Повтор: шаг уже принят → отказ (replay-guard).
        assertFalse(TotpPolicy.verify(SECRET_SHA256, codeNow, now + 30, 30, 6,
                TotpPolicy.Algorithm.SHA256, TotpPolicy.WINDOW_STEPS, accepted.step).ok);
        // Слишком старый код (вне окна) → отказ.
        assertFalse(TotpPolicy.verify(SECRET_SHA256, codeNow, now + 120, 30, 6,
                TotpPolicy.Algorithm.SHA256, TotpPolicy.WINDOW_STEPS, -1L).ok);
    }
    @Test
    @DisplayName("Коды восстановления: 8 цифр, формат XXXX-XXXX, хеш и одноразовая проверка")
    void recoveryCodes() {
        List<String> digits = new ArrayList<>();
        for (int i = 0; i < TotpPolicy.RECOVERY_CODES; i++) {
            String code = TotpPolicy.generateRecoveryCode(new SecureRandom());
            assertEquals(TotpPolicy.RECOVERY_LENGTH, code.length());
            assertTrue(TotpPolicy.normalizeRecoveryCode(code).matches("[0-9]{8}"));
            digits.add(code);
        }
        String sample = digits.get(0);
        String formatted = TotpPolicy.formatRecoveryCode(sample);
        assertEquals(9, formatted.length());
        assertEquals(sample.substring(4), formatted.substring(5));

        String hash = TotpPolicy.recoveryCodeHash(sample);
        assertEquals(64, hash.length(), "хеш — SHA-256 hex");
        assertTrue(TotpPolicy.matchesRecoveryCode(formatted, hash), "дефис не мешает проверке");
        assertTrue(TotpPolicy.matchesRecoveryCode(" " + sample + " ", hash), "пробелы игнорируются");
        assertFalse(TotpPolicy.matchesRecoveryCode(digits.get(1), hash));
        assertFalse(TotpPolicy.matchesRecoveryCode("1234", hash), "длина кода обязательна");
        assertEquals("", TotpPolicy.recoveryCodeHash("1234"));
    }

    @Test
    @DisplayName("otpauth-URI: алгоритм/цифры/период и секрет без padding")
    void otpauthUri() {
        String secret = TotpPolicy.generateSecret(TotpPolicy.Algorithm.SHA256, new SecureRandom());
        String uri = TotpPolicy.otpauthUri("Qurity MDM", "admin", secret,
                TotpPolicy.Algorithm.SHA256, TotpPolicy.DIGITS, TotpPolicy.STEP_SECONDS);
        assertTrue(uri.startsWith("otpauth://totp/"));
        assertTrue(uri.contains("secret=" + secret));
        assertTrue(uri.contains("algorithm=SHA256"));
        assertTrue(uri.contains("digits=6"));
        assertTrue(uri.contains("period=30"));
        assertEquals(TotpPolicy.Algorithm.SHA256, TotpPolicy.Algorithm.fromName("sha-256"));
        assertEquals(TotpPolicy.Algorithm.SHA1, TotpPolicy.Algorithm.fromName("SHA1"));
    }

    @Test
    @DisplayName("Секрет по умолчанию — 32 байта (SHA-256), сравнение — constant-time")
    void defaultsAndConstantTime() {
        String secret = TotpPolicy.generateSecret(null, new SecureRandom());
        assertEquals(52, secret.length(), "32 байта → 52 символа Base32 (без padding)");
        assertTrue(TotpPolicy.constantTimeEquals("123456", "123456"));
        assertFalse(TotpPolicy.constantTimeEquals("123456", "123457"));
        assertFalse(TotpPolicy.constantTimeEquals("123456", "12345"));
        assertFalse(TotpPolicy.constantTimeEquals(null, "123456"));
        assertFalse(TotpPolicy.isCodeWellFormed("12345", 6));
        assertTrue(TotpPolicy.isCodeWellFormed("012345", 6));
    }
}
