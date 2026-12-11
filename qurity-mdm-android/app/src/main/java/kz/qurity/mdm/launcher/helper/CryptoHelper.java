/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2019 Headwind Solutions LLC (http://h-sms.com)
 * Modified by Qurity MDM: rebranded and modified for Qurity MDM (see NOTICE).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.helper;

import android.util.Base64;

import java.io.UnsupportedEncodingException;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public class CryptoHelper {

    private final static String MD5 = "MD5";
    private final static String SHA256 = "SHA-256";
    private final static String UTF8 = "UTF-8";

    private final static char[] hexArray = "0123456789abcdef".toCharArray();

    /**
     * MD5-хеш строки — <b>только для совместимости</b> с уже сохранёнными значениями
     * (пароли конфигураций, записанные до 2026-11-29). Новые значения считаются SHA-256
     * ({@link #getSha256String}); MD5 известен коллизиями (находка MobSF).
     */
    public static String getMD5String( String value ) {
        return hash( MD5, value );
    }

    /** SHA-256-хеш строки (верхний регистр) — текущий алгоритм для паролей конфигурации. */
    public static String getSha256String( String value ) {
        return hash( SHA256, value );
    }

    /**
     * Проверка пароля по сохранённому хешу с выбором алгоритма по длине:
     * 64 символа — SHA-256 (новый формат), 32 — MD5 (значение из старой конфигурации).
     *
     * <p>Так переход на SHA-256 не требует одновременного обновления сервера и всех устройств.
     */
    public static boolean matchesPasswordHash( String password, String storedHash ) {
        if ( storedHash == null ) {
            return false;
        }
        String expected = storedHash.trim();
        return expected.length() == 64
                ? getSha256String( password ).equalsIgnoreCase( expected )
                : getMD5String( password ).equalsIgnoreCase( expected );
    }

    private static String hash( String algorithm, String value ) {
        try {
            MessageDigest md = MessageDigest.getInstance( algorithm );
            md.update( value.getBytes( UTF8 ) );
            byte[] digest = md.digest();

            char[] hexChars = new char[ digest.length * 2 ];
            for ( int i = 0; i < digest.length; i++ ) {
                int v = digest[ i ] & 0xFF;
                hexChars[ i * 2 ] = hexArray[ v >>> 4 ];
                hexChars[ i * 2 + 1 ] = hexArray[ v & 0x0F ];
            }
            return new String( hexChars ).toUpperCase();
        } catch ( Exception e ) { throw new RuntimeException( e ); }
    }

    public static String getSHA1String( String value ) {
        try {
            MessageDigest md = MessageDigest.getInstance( "SHA-1" );
            md.update( value.getBytes( UTF8 ) );
            byte[] digest = md.digest();

            char[] hexChars = new char[ digest.length * 2 ];
            for ( int i = 0; i < digest.length; i++ ) {
                int v = digest[ i ] & 0xFF;
                hexChars[ i * 2 ] = hexArray[ v >>> 4 ];
                hexChars[ i * 2 + 1 ] = hexArray[ v & 0x0F ];
            }
            return new String( hexChars ).toUpperCase();
        } catch ( Exception e ) { throw new RuntimeException( e ); }
    }

    /**
     * HMAC-SHA256 в Base64.
     *
     * <p>Используется для подписи запросов к серверу (заголовок {@code X-Signature}).
     * Каноническая строка формируется на стороне вызова (см. {@code SignatureInterceptor}):
     * {@code METHOD + "\n" + URI + "\n" + TIMESTAMP + "\n" + BODY} — строго так же,
     * как проверяет сервер ({@code HmacSignatureValidator}).
     *
     * @param secret общий секрет (KeyStore/EncryptedSharedPreferences, не в открытом виде)
     * @param data   данные для подписи
     * @return Base64-подпись либо {@code null}, если алгоритм недоступен
     */
    /**
     * HMAC по произвольному ключу и данным — сырой результат в байтах.
     *
     * <p>Нужен для TOTP (RFC 6238): ключ — секрет, данные — 8-байтовый счётчик шага.
     * <b>Важно:</b> Android Keystore не поддерживает HMAC-SHA-1 (минимум дайджеста — 224 бита),
     * поэтому HMAC-SHA-1 считается в приложении; для HMAC-SHA-256 возможно аппаратное
     * выполнение через неэкспортируемый ключ Keystore (см. {@code AdminTotpStore}).
     *
     * @param algorithm {@code HmacSHA1} / {@code HmacSHA256}
     * @return байты HMAC либо {@code null}, если алгоритм недоступен
     */
    public static byte[] hmac(String algorithm, byte[] key, byte[] data) {
        if (algorithm == null || key == null || data == null) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(key, algorithm));
            return mac.doFinal(data);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            return null;
        }
    }

    public static String getHmacSha256Base64(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(UTF8), "HmacSHA256"));
            byte[] hmacBytes = mac.doFinal(data.getBytes(UTF8));
            return Base64.encodeToString(hmacBytes, Base64.NO_WRAP);
        } catch (NoSuchAlgorithmException | InvalidKeyException | UnsupportedEncodingException e) {
            return null;
        }
    }
}
