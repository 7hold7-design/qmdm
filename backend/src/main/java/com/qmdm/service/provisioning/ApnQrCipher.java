package com.qmdm.service.provisioning;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Шифрование данных APN для QR-кода развёртывания (AES-256-GCM).
 *
 * <p><b>Зачем.</b> QR печатают и фотографируют; пароль точки доступа в открытом JSON виден любому
 * сканеру и попадает в чужие галереи. Значение уходит зашифрованным —
 * {@code enc:v1:<base64url(IV ‖ ciphertext+tag)>}.
 *
 * <p><b>Граница.</b> Ключ выводится из отдельного контурного ключа QR
 * ({@code QMDM_QR_APN_KEY} = клиентский {@code BuildConfig.QR_APN_KEY}), который лежит внутри APK.
 * Значит это <b>обфускация</b> (QR не читается телефоном и сканером), а не защита от того, кто
 * разберёт APK ({@code 04-security-mdm.md} §3b). Отдельный ключ введён ADR-031 §2 п.6, чтобы
 * не смешивать QR-обфускацию с HMAC-секретом подписи.
 *
 * <p><b>Деградация.</b> Если ключ не задан (локальный стенд), метод возвращает открытый JSON —
 * провижининг не должен ломаться из-за настройки шифрования. Клиент понимает оба формата.
 */
public final class ApnQrCipher {

    /** Префикс шифрованного значения: по нему клиент понимает, что нужна расшифровка. */
    public static final String PREFIX = "enc:v1:";

    private static final String KEY_SALT = "qmdm-apn-v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private ApnQrCipher() {
    }

    /**
     * Шифрует значение. Без заданного секрета (или при сбое крипто) возвращает исходный текст:
     * QR должен быть собран даже на стенде без секрета.
     */
    public static String encrypt(String plaintext, String sharedSecret) {
        if (plaintext == null) {
            return null;
        }
        if (sharedSecret == null || sharedSecret.isBlank()) {
            return plaintext;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key(sharedSecret), new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
            return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(combined);
        } catch (Exception e) {
            // Текст исключения не содержит значений APN; сам текст в лог не выводим.
            return plaintext;
        }
    }

    /** Ключ: SHA-256 от «секрет + соль» — детерминированно и одинаково на обеих сторонах. */
    private static SecretKeySpec key(String sharedSecret) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest((sharedSecret + KEY_SALT).getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(digest, "AES");
    }
}
