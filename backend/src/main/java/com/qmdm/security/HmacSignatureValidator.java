package com.qmdm.security;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * Проверка HMAC-подписи запросов устройств (контур {@code /rest/**}).
 *
 * <p>Каноническая строка для подписи (клиент формирует ровно так же):
 * <pre>
 * METHOD + "\n" + URI + "\n" + TIMESTAMP + "\n" + BODY
 * </pre>
 * где {@code URI} — путь без query (как {@code HttpServletRequest#getRequestURI()}),
 * {@code BODY} — тело запроса как есть (пустая строка, если тела нет).
 *
 * <p>Алгоритм — <b>HMAC-SHA256</b>, результат кодируется Base64. Сравнение подписей —
 * <b>constant-time</b> ({@link MessageDigest#isEqual}), чтобы исключить timing-атаки.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HmacSignatureValidator {

    @Value("${qmdm.security.shared-secret}")
    private String sharedSecret;

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /**
     * Проверяет подпись запроса.
     *
     * @param signature подпись из заголовка {@code X-Signature} (Base64)
     * @param timestamp метка времени из заголовка {@code X-Timestamp} (epoch millis, строка)
     * @param method    HTTP-метод (GET, POST, ...)
     * @param uri       путь запроса (без query)
     * @param body      тело запроса (может быть null/пустым)
     * @return {@code true}, если подпись валидна
     */
    public boolean isValidSignature(String signature, String timestamp,
                                    String method, String uri, String body) {
        if (signature == null || timestamp == null) {
            log.warn("Missing signature or timestamp headers");
            return false;
        }

        try {
            String stringToSign = buildStringToSign(method, uri, timestamp, body);
            String expectedSignature = calculateHmac(stringToSign);
            if (expectedSignature == null) {
                return false;
            }

            // Constant-time сравнение: не раскрываем префикс подписи по времени ответа.
            boolean isValid = MessageDigest.isEqual(
                    expectedSignature.getBytes(StandardCharsets.UTF_8),
                    signature.getBytes(StandardCharsets.UTF_8));
            if (!isValid) {
                log.warn("Invalid signature for request {} {}", method, uri);
            }
            return isValid;
        } catch (Exception e) {
            log.error("Error validating signature", e);
            return false;
        }
    }

    /**
     * Каноническая строка для подписи. Должна совпадать с реализацией на клиенте
     * (см. {@code SignatureInterceptor} в qurity-mdm-android).
     */
    private String buildStringToSign(String method, String uri, String timestamp, String body) {
        StringBuilder sb = new StringBuilder();
        sb.append(method).append("\n");
        sb.append(uri).append("\n");
        sb.append(timestamp).append("\n");
        if (body != null && !body.isEmpty()) {
            sb.append(body);
        }
        return sb.toString();
    }

    private String calculateHmac(String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            SecretKeySpec secretKeySpec = new SecretKeySpec(
                sharedSecret.getBytes(StandardCharsets.UTF_8),
                HMAC_ALGORITHM
            );
            mac.init(secretKeySpec);
            byte[] hmacBytes = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hmacBytes);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            log.error("Failed to calculate HMAC", e);
            return null;
        }
    }
}
