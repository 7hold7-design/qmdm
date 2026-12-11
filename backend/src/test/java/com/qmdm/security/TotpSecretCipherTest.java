package com.qmdm.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.security.SecureRandom;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Шифрование секрета TOTP панели (AES-256-GCM).
 *
 * <p>Проверяются инварианты {@code plan-panel-totp-2fa.md} §5: <b>fail-closed</b> без ключа
 * (TOTP недоступен, но панель не блокируется), формат {@code v1:iv:ct}, случайный IV
 * и обнаружение подмены шифротекста тегом GCM.
 */
class TotpSecretCipherTest {

    /** Тестовый ключ: 32 нулевых байта в Base64 (в тестах значение не важно — важна форма). */
    private static final String VALID_KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    private TotpSecretCipher cipherWith(String base64Key) {
        TotpSecretCipher cipher = new TotpSecretCipher();
        ReflectionTestUtils.setField(cipher, "encKeyBase64", base64Key);
        return cipher;
    }

    @Test
    @DisplayName("Без ключа: encryptionConfigured=false, шифрование/расшифровка недоступны (fail-closed)")
    void failClosedWithoutKey() {
        for (String key : new String[]{null, "", "   "}) {
            TotpSecretCipher cipher = cipherWith(key);
            assertFalse(cipher.encryptionConfigured(), "без ключа TOTP должен быть выключен");
            assertNull(cipher.encrypt(SECRET), "шифрование без ключа невозможно");
            assertNull(cipher.decrypt("v1:AAAA:BBBB"), "расшифровка без ключа невозможна");
        }
    }

    @Test
    @DisplayName("Некорректный ключ (не Base64 / не 32 байта) → fail-closed")
    void failClosedOnInvalidKey() {
        TotpSecretCipher notBase64 = cipherWith("not-base64-!!!");
        assertFalse(notBase64.encryptionConfigured());

        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);
        TotpSecretCipher tooShort = cipherWith(shortKey);
        assertFalse(tooShort.encryptionConfigured(), "AES-256 требует ровно 32 байта");
        assertNull(tooShort.encrypt(SECRET));
    }

    @Test
    @DisplayName("Round-trip: формат v1:iv:ct, IV случаен, открытого секрета в строке нет")
    void roundTrip() {
        TotpSecretCipher cipher = cipherWith(VALID_KEY);
        assertTrue(cipher.encryptionConfigured());

        String first = cipher.encrypt(SECRET);
        String second = cipher.encrypt(SECRET);
        assertNotNull(first);
        assertNotNull(second);
        assertTrue(first.startsWith("v1:"), "формат должен начинаться с версии формата");
        assertEquals(3, first.split(":").length);
        assertNotEquals(first, second, "IV обязан быть случайным для каждой операции");
        assertFalse(first.contains(SECRET), "открытый секрет в БД не попадает");
        assertEquals(SECRET, cipher.decrypt(first));
        assertEquals(SECRET, cipher.decrypt(second));
    }

    @Test
    @DisplayName("Подмена шифротекста/неизвестная версия формата → расшифровка не удаётся")
    void tamperDetected() {
        TotpSecretCipher cipher = cipherWith(VALID_KEY);
        String stored = cipher.encrypt(SECRET);
        String[] parts = stored.split(":", 3);

        // Портим последний байт шифротекста (тег GCM это обнаружит).
        byte[] ct = Base64.getDecoder().decode(parts[2]);
        ct[ct.length - 1] ^= 0x01;
        String tampered = parts[0] + ":" + parts[1] + ":" + Base64.getEncoder().encodeToString(ct);
        assertNull(cipher.decrypt(tampered), "подмена шифротекста должна обнаруживаться");

        assertNull(cipher.decrypt("v2:" + parts[1] + ":" + parts[2]), "неизвестная версия формата");
        assertNull(cipher.decrypt("мусор"), "строка без разделителей");
        assertNull(cipher.decrypt(""));

        // Другой ключ не расшифровывает чужой секрет (важно при подмене QMDM_TOTP_ENC_KEY).
        byte[] other = new byte[32];
        new SecureRandom().nextBytes(other);
        TotpSecretCipher otherCipher = cipherWith(Base64.getEncoder().encodeToString(other));
        assertNull(otherCipher.decrypt(stored));
    }
}
