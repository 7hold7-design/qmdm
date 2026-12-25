package com.qmdm.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Шифрование per-device ключа подписи {@code /rest/**} (ADR-030): AES-256-GCM с ключом из окружения.
 *
 * <p><b>Зачем.</b> Сервер обязан посчитать HMAC тем же ключом, что и устройство, поэтому ключ
 * нужно хранить восстановимым. Он хранится <b>зашифрованным</b> ({@code devices.auth_key_enc});
 * открытым текстом — никогда ({@code 04-security-mdm.md} §1.3). Ключ шифрования — контурный
 * env-секрет {@code QMDM_AUTH_KEY_ENC_KEY} (32 байта, Base64). Формат: {@code v1:<b64(iv)>:<b64(ct+tag)>}.
 *
 * <p><b>Fail-closed.</b> Без корректного ключа {@link #encryptionConfigured()} = {@code false};
 * выдача ключа устройству не выполняется (нельзя хранить открытый ключ). Проверка подписи тогда
 * тоже невозможна — устройства не подписаны; на контуре ключ шифрования задаётся ОБЯЗАТЕЛЬНО.
 *
 * <p><b>Безопасность (§1.2, §5).</b> Значения ключа и ключа шифрования не логируются; IV случайный
 * ({@link SecureRandom}); тег проверяется платформой.
 */
@Component
@Slf4j
public class DeviceAuthKeyCipher {

    private static final String VERSION = "v1";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    @Value("${qmdm.security.auth-key-enc-key:}")
    private String encKeyBase64;

    private final SecureRandom secureRandom = new SecureRandom();

    /** Настроен ли ключ шифрования (иначе выдачу ключа устройству выполнять нельзя). */
    public boolean encryptionConfigured() {
        return resolveKey() != null;
    }

    /**
     * Шифрует ключ подписи.
     *
     * @return {@code v1:iv:ct} либо {@code null}, если ключ шифрования не настроен/некорректен
     */
    public String encrypt(String plainKey) {
        SecretKeySpec key = resolveKey();
        if (key == null || plainKey == null || plainKey.isEmpty()) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plainKey.getBytes(StandardCharsets.UTF_8));
            return VERSION + ":" + Base64.getEncoder().encodeToString(iv) + ":"
                    + Base64.getEncoder().encodeToString(ct);
        } catch (Exception e) {
            log.error("Device auth key encryption failed: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Расшифровывает ключ подписи.
     *
     * @return ключ либо {@code null} (ключ шифрования не настроен, формат/тег неверны)
     */
    public String decrypt(String stored) {
        SecretKeySpec key = resolveKey();
        if (key == null || stored == null || stored.isBlank()) {
            return null;
        }
        String[] parts = stored.split(":", 3);
        if (parts.length != 3 || !VERSION.equals(parts[0])) {
            log.warn("Device auth key has unsupported format version — cannot decrypt");
            return null;
        }
        try {
            byte[] iv = Base64.getDecoder().decode(parts[1]);
            byte[] ct = Base64.getDecoder().decode(parts[2]);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("Device auth key decryption failed: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private SecretKeySpec resolveKey() {
        if (encKeyBase64 == null || encKeyBase64.isBlank()) {
            return null;
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(encKeyBase64.trim());
        } catch (IllegalArgumentException e) {
            log.warn("QMDM_AUTH_KEY_ENC_KEY is not valid Base64 — per-device keys disabled (fail-closed)");
            return null;
        }
        if (key.length != KEY_BYTES) {
            log.warn("QMDM_AUTH_KEY_ENC_KEY must be {} bytes (got {}) — per-device keys disabled (fail-closed)",
                    KEY_BYTES, key.length);
            return null;
        }
        return new SecretKeySpec(key, "AES");
    }
}
