package kz.qurity.mdm.launcher.util;

import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Расшифровка данных APN из QR-кода развёртывания (AES-256-GCM, формат {@code enc:v1:<base64url>}).
 *
 * <p><b>Зачем.</b> QR печатают и фотографируют; открытый JSON с паролем точки доступа читается любым
 * сканером. Сервер шифрует данные ключом {@code QMDM_QR_APN_KEY}, клиент расшифровывает их здесь
 * ({@code BuildConfig.QR_APN_KEY}).
 *
 * <p><b>Честная граница.</b> Ключ лежит внутри APK, поэтому это <b>обфускация</b>, а не защита от
 * разбора APK ({@code 04-security-mdm.md} §3b). Иначе и быть не может: QR применяется <em>до</em>
 * первой синхронизации, когда канала к серверу ещё нет (нет APN — нет связи), то есть получить ключ
 * по защищённому каналу на этом шаге невозможно. Пароль при этом по-прежнему не логируется.
 * Разбор решения — {@code memory-bank/adr-031-library-key-and-nonsigning-secrets.md}.
 *
 * <p><b>Терпимость.</b> Значение без префикса возвращается как есть (обратная совместимость: старые QR
 * и открытый формат). Ошибка расшифровки/секрет не задан → {@code null}: APN просто не применится,
 * провижининг не ломается.
 *
 * <p>Ядро ({@link #keyBytes}, {@link #decryptBytes}) не зависит от Android-классов — его проверяет
 * JVM-тест; {@code android.util.Base64} нужен только в обёртке {@link #decryptIfEncrypted}.
 */
public final class QrApnCrypto {

    /** Префикс шифрованного значения (совпадает с серверным {@code ApnQrCipher.PREFIX}). */
    public static final String PREFIX = "enc:v1:";

    private static final String KEY_SALT = "qmdm-apn-v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private QrApnCrypto() {
    }

    /**
     * @param value        значение {@code kz.qurity.mdm.APN} из QR
     * @param sharedSecret общий секрет контура ({@code BuildConfig.REQUEST_SIGNATURE})
     * @return открытый JSON либо {@code null}, если значение было зашифровано и не расшифровалось
     */
    public static String decryptIfEncrypted(String value, String sharedSecret) {
        if (value == null || !value.startsWith(PREFIX)) {
            return value; // открытый формат / APN не передавали
        }
        if (sharedSecret == null || sharedSecret.isEmpty()) {
            return null;
        }
        try {
            byte[] combined = Base64.decode(value.substring(PREFIX.length()),
                    Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
            byte[] plain = decryptBytes(combined, keyBytes(sharedSecret));
            return plain == null ? null : new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            // Значение из QR — недоверенное; текст исключения в лог не выводим.
            return null;
        }
    }

    /** Ключ: SHA-256 от «секрет + соль» — та же формула, что на сервере. */
    public static byte[] keyBytes(String sharedSecret) throws Exception {
        return MessageDigest.getInstance("SHA-256")
                .digest((sharedSecret + KEY_SALT).getBytes(StandardCharsets.UTF_8));
    }

    /** Расшифровка {@code IV ‖ ciphertext+tag}; {@code null} — значение недействительно. */
    public static byte[] decryptBytes(byte[] combined, byte[] key) {
        if (combined == null || key == null || combined.length <= IV_LENGTH) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH);
            byte[] ciphertext = new byte[combined.length - IV_LENGTH];
            System.arraycopy(combined, IV_LENGTH, ciphertext, 0, ciphertext.length);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(TAG_BITS, iv));
            return cipher.doFinal(ciphertext);
        } catch (Exception e) {
            return null;
        }
    }
}
