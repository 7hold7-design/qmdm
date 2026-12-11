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
 * Шифрование секрета TOTP панели: AES-256-GCM с ключом из окружения.
 *
 * <p><b>Формат хранения:</b> {@code v1:<base64(iv)>:<base64(ciphertext+tag)>}. Префикс версии
 * оставлен под будущую ротацию ключа (перешифрование отдельной задачей).
 *
 * <p><b>Fail-closed и доступность.</b> Без корректного {@code QMDM_TOTP_ENC_KEY} метод
 * {@link #encryptionConfigured()} возвращает {@code false}: TOTP-эндпоинты отвечают
 * {@code 503}, а <b>принудительный онбординг не включается</b> (иначе администраторы
 * потеряли бы доступ к панели — решение владельца, {@code plan-panel-totp-2fa.md} §9 п.1).
 *
 * <p><b>Безопасность (04 §1.2, §5):</b> ключ и секрет никогда не попадают в логи; IV —
 * случайный ({@link SecureRandom}) для каждой операции; тег аутентификации проверяется
 * платформой (подмена шифротекста приводит к исключению).
 */
@Component
@Slf4j
public class TotpSecretCipher {

    /** Версия формата шифротекста (под ротацию ключа). */
    private static final String VERSION = "v1";
    /** Длина IV для GCM (рекомендация NIST: 96 бит). */
    private static final int IV_BYTES = 12;
    /** Длина тега аутентификации. */
    private static final int TAG_BITS = 128;
    /** Требуемая длина ключа AES-256. */
    private static final int KEY_BYTES = 32;

    @Value("${qmdm.security.totp.enc-key:}")
    private String encKeyBase64;

    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * Настроен ли ключ шифрования: {@code false} → TOTP недоступен (fail-closed),
     * но вход в панель не блокируется.
     */
    public boolean encryptionConfigured() {
        return resolveKey() != null;
    }

    /**
     * Шифрует секрет (Base32).
     *
     * @return {@code v1:iv:ct} либо {@code null}, если ключ не настроен/некорректен
     */
    public String encrypt(String plainSecret) {
        SecretKeySpec key = resolveKey();
        if (key == null || plainSecret == null || plainSecret.isEmpty()) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = cipher.doFinal(plainSecret.getBytes(StandardCharsets.UTF_8));
            return VERSION + ":" + Base64.getEncoder().encodeToString(iv) + ":"
                    + Base64.getEncoder().encodeToString(ct);
        } catch (Exception e) {
            // Детали исключения не раскрывают секрет; значение всё равно не логируем.
            log.error("TOTP secret encryption failed: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Расшифровывает секрет.
     *
     * @return Base32-секрет либо {@code null} (ключ не настроен, формат/тег неверны)
     */
    public String decrypt(String stored) {
        SecretKeySpec key = resolveKey();
        if (key == null || stored == null || stored.isBlank()) {
            return null;
        }
        String[] parts = stored.split(":", 3);
        if (parts.length != 3 || !VERSION.equals(parts[0])) {
            log.warn("TOTP secret has unsupported format version — cannot decrypt");
            return null;
        }
        try {
            byte[] iv = Base64.getDecoder().decode(parts[1]);
            byte[] ct = Base64.getDecoder().decode(parts[2]);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("TOTP secret decryption failed: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    /** Ключ из окружения (Base64, 32 байта) либо {@code null}, если не настроен. */
    private SecretKeySpec resolveKey() {
        if (encKeyBase64 == null || encKeyBase64.isBlank()) {
            return null;
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(encKeyBase64.trim());
        } catch (IllegalArgumentException e) {
            log.warn("QMDM_TOTP_ENC_KEY is not valid Base64 — TOTP disabled (fail-closed)");
            return null;
        }
        if (key.length != KEY_BYTES) {
            log.warn("QMDM_TOTP_ENC_KEY must be {} bytes (got {}) — TOTP disabled (fail-closed)",
                    KEY_BYTES, key.length);
            return null;
        }
        return new SecretKeySpec(key, "AES");
    }
}
