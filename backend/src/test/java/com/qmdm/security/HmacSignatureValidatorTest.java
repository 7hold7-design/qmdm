package com.qmdm.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты проверки HMAC-подписи запросов устройств.
 *
 * <p>Покрывают контракт канонической строки
 * ({@code METHOD\nURI\nTIMESTAMP\nBODY}), алгоритм HMAC-SHA256 и
 * устойчивость к подмене (не совпадающая подпись, отсутствующие заголовки).
 */
class HmacSignatureValidatorTest {

    private static final String SECRET = "unit-test-shared-secret-0123456789";

    private HmacSignatureValidator validator;

    @BeforeEach
    void setUp() {
        validator = new HmacSignatureValidator();
        // Поле внедряется через @Value в рантайме — в unit-тесте задаём напрямую.
        ReflectionTestUtils.setField(validator, "sharedSecret", SECRET);
    }

    /** Эталонная реализация подписи (независимая от продакшн-кода). */
    private static String expectedSignature(String method, String uri, String timestamp, String body) {
        String stringToSign = method + "\n" + uri + "\n" + timestamp + "\n" + (body == null ? "" : body);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(
                    mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("Валидная HMAC-SHA256 подпись принимается")
    void validSignatureAccepted() {
        String ts = "1794418444000";
        String sig = expectedSignature("GET", "/rest/notifications/device/test3", ts, "");

        assertTrue(validator.isValidSignature(sig, ts, "GET", "/rest/notifications/device/test3", ""));
    }

    @Test
    @DisplayName("Подпись учитывает тело запроса (POST)")
    void signatureCoversBody() {
        String ts = "1794418444000";
        String body = "[{\"message\":\"hello\"}]";
        String sig = expectedSignature("POST", "/rest/plugins/devicelog/log/list/test3", ts, body);

        assertTrue(validator.isValidSignature(sig, ts, "POST", "/rest/plugins/devicelog/log/list/test3", body));
        // Подпись, посчитанная без тела, не должна подойти
        assertFalse(validator.isValidSignature(sig, ts, "POST", "/rest/plugins/devicelog/log/list/test3", ""));
        // И наоборот: подпись с телом не подходит для пустого тела
        String sigNoBody = expectedSignature("POST", "/rest/plugins/devicelog/log/list/test3", ts, "");
        assertFalse(validator.isValidSignature(sigNoBody, ts, "POST", "/rest/plugins/devicelog/log/list/test3", body));
    }

    @Test
    @DisplayName("Подделанная подпись отклоняется")
    void tamperedSignatureRejected() {
        String ts = "1794418444000";
        String valid = expectedSignature("GET", "/rest/notifications/device/test3", ts, "");

        assertFalse(validator.isValidSignature("AAAA", ts, "GET", "/rest/notifications/device/test3", ""));
        assertFalse(validator.isValidSignature(valid + "x", ts, "GET", "/rest/notifications/device/test3", ""));
    }

    @Test
    @DisplayName("Изменение URI/TIMESTAMP/METHOD ломает подпись")
    void signatureIsBoundToRequestParts() {
        String ts = "1794418444000";
        String sig = expectedSignature("GET", "/rest/notifications/device/test3", ts, "");

        assertFalse(validator.isValidSignature(sig, ts, "GET", "/rest/notifications/device/other", ""));
        assertFalse(validator.isValidSignature(sig, "1794418444001", "GET", "/rest/notifications/device/test3", ""));
        assertFalse(validator.isValidSignature(sig, ts, "POST", "/rest/notifications/device/test3", ""));
    }

    @Test
    @DisplayName("Отсутствие заголовков подписи => отказ")
    void missingHeadersRejected() {
        assertFalse(validator.isValidSignature(null, "1794418444000", "GET", "/rest/x", ""));
        assertFalse(validator.isValidSignature("sig", null, "GET", "/rest/x", ""));
        assertFalse(validator.isValidSignature(null, null, "GET", "/rest/x", ""));
    }

    @Test
    @DisplayName("null-тело эквивалентно пустому телу (контракт канонической строки)")
    void nullBodyEqualsEmptyBody() {
        String ts = "1794418444000";
        String sigForEmpty = expectedSignature("GET", "/rest/x", ts, "");

        // Клиент для GET может передать body=null или ""; каноническая строка совпадает
        assertTrue(validator.isValidSignature(sigForEmpty, ts, "GET", "/rest/x", null));
        assertTrue(validator.isValidSignature(sigForEmpty, ts, "GET", "/rest/x", ""));
    }

    @Test
    @DisplayName("Пробельное тело не считается пустым (входит в подпись как есть)")
    void whitespaceBodyIsSigned() {
        String ts = "1794418444000";
        String body = "   ";
        String sig = expectedSignature("POST", "/rest/x", ts, body);

        assertTrue(validator.isValidSignature(sig, ts, "POST", "/rest/x", body));
        // Подпись пустого тела не подходит для пробельного
        String sigEmpty = expectedSignature("POST", "/rest/x", ts, "");
        assertFalse(validator.isValidSignature(sigEmpty, ts, "POST", "/rest/x", body));
    }

    @Test
    @DisplayName("Пустой секрет не даёт валидной подписи (защита от неверной конфигурации)")
    void emptySecretProducesNoValidSignature() {
        ReflectionTestUtils.setField(validator, "sharedSecret", "");
        String ts = "1794418444000";
        String sig = expectedSignature("GET", "/rest/notifications/device/test3", ts, "");

        assertFalse(validator.isValidSignature(sig, ts, "GET", "/rest/notifications/device/test3", ""));
    }
}
