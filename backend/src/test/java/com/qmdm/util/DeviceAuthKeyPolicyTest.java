package com.qmdm.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты чистой логики per-device ключа подписи (ADR-030).
 */
class DeviceAuthKeyPolicyTest {

    @Test
    @DisplayName("generateKey даёт Base64 ключа на 256 бит (32 байта)")
    void generateKeyLength() {
        String key = DeviceAuthKeyPolicy.generateKey(new SecureRandom());
        assertNotNull(key);
        byte[] decoded = java.util.Base64.getDecoder().decode(key);
        assertEquals(DeviceAuthKeyPolicy.KEY_BYTES, decoded.length, "ключ должен быть 256 бит");
    }

    @Test
    @DisplayName("generateKey уникален (два вызова не совпадают)")
    void generateKeyUnique() {
        SecureRandom rnd = new SecureRandom();
        assertFalse(DeviceAuthKeyPolicy.generateKey(rnd).equals(DeviceAuthKeyPolicy.generateKey(rnd)));
    }

    @Test
    @DisplayName("sha256Hex соответствует независимому подсчёту и не зависит от регистра ключа")
    void sha256HexMatches() throws Exception {
        String key = "test-key-value";
        String expected = toHex(MessageDigest.getInstance("SHA-256")
                .digest(key.getBytes(StandardCharsets.UTF_8))).toLowerCase();
        assertEquals(expected, DeviceAuthKeyPolicy.sha256Hex(key));
        assertNull(DeviceAuthKeyPolicy.sha256Hex(null));
    }

    @Test
    @DisplayName("buildStringToSign совпадает с контрактом METHOD\\nURI\\nTS\\nBODY")
    void canonicalString() {
        assertEquals("GET\n/rest/x\n123\n", DeviceAuthKeyPolicy.buildStringToSign("GET", "/rest/x", "123", ""));
        assertEquals("POST\n/rest/x\n123\n{}", DeviceAuthKeyPolicy.buildStringToSign("POST", "/rest/x", "123", "{}"));
        assertEquals("POST\n/rest/x\n123\n", DeviceAuthKeyPolicy.buildStringToSign("POST", "/rest/x", "123", null));
    }

    @Test
    @DisplayName("constantTimeEquals: равные true, разные/null false")
    void constantTimeEquals() {
        assertTrue(DeviceAuthKeyPolicy.constantTimeEquals("abc", "abc"));
        assertFalse(DeviceAuthKeyPolicy.constantTimeEquals("abc", "abd"));
        assertFalse(DeviceAuthKeyPolicy.constantTimeEquals("abc", "ab"));
        assertFalse(DeviceAuthKeyPolicy.constantTimeEquals(null, "abc"));
        assertFalse(DeviceAuthKeyPolicy.constantTimeEquals("abc", null));
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
