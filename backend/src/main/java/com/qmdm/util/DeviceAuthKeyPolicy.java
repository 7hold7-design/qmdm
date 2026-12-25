package com.qmdm.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Чистая логика per-device ключа подписи контура {@code /rest/**} (ADR-030).
 *
 * <p>Вынесена из сервиса, чтобы покрывать JVM-тестами без Spring/БД (эталон — {@code TotpPolicy},
 * {@code SafeFileNamePolicy}). Здесь только вычисления: генерация ключа, его SHA-256-хеш и
 * каноническая строка подписи (общий контракт с клиентским {@code SignatureInterceptor} и
 * серверным {@code HmacSignatureValidator}).
 *
 * <p><b>Секреты.</b> Результат {@link #generateKey()} — секрет; он не должен попадать в логи
 * ({@code 04-security-mdm.md} §1.2). Здесь логирования нет вовсе.
 */
public final class DeviceAuthKeyPolicy {

    /** Длина ключа в байтах (256 бит — как у HMAC-ключа Keystore на клиенте). */
    public static final int KEY_BYTES = 32;

    private DeviceAuthKeyPolicy() {
    }

    /**
     * Генерирует новый ключ: {@value #KEY_BYTES} случайных байт → Base64 (без переносов).
     *
     * @param random источник случайности (в тестах — детерминированный)
     * @return Base64-строка ключа
     */
    public static String generateKey(SecureRandom random) {
        byte[] key = new byte[KEY_BYTES];
        random.nextBytes(key);
        return Base64.getEncoder().withoutPadding().encodeToString(key);
    }

    /** SHA-256 (hex, нижний регистр) от строки ключа — для хранения/сравнения. */
    public static String sha256Hex(String key) {
        if (key == null) {
            return null;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Каноническая строка для подписи — ДОЛЖНА совпадать с клиентом ({@code SignatureInterceptor})
     * и серверным {@code HmacSignatureValidator}: {@code METHOD \n URI \n TIMESTAMP \n BODY}.
     */
    public static String buildStringToSign(String method, String uri, String timestamp, String body) {
        StringBuilder sb = new StringBuilder();
        sb.append(method).append('\n');
        sb.append(uri).append('\n');
        sb.append(timestamp).append('\n');
        if (body != null && !body.isEmpty()) {
            sb.append(body);
        }
        return sb.toString();
    }

    /**
     * Константное сравнение hex-хешей (защита от timing). Используется при сверке SHA-256.
     * Возвращает {@code false}, если один из аргументов {@code null}.
     */
    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }
}
