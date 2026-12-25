/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */

package kz.qurity.mdm.launcher.helper;

import android.security.keystore.KeyProperties;
import android.security.keystore.KeyProtection;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import kz.qurity.mdm.launcher.Const;

/**
 * Per-device ключ подписи запросов контура {@code /rest/**} (ADR-030).
 *
 * <p>Ключ выдаётся контуром при enrollment (поле {@code authKey} в ответе), импортируется как
 * <b>неэкспортируемый</b> HMAC-SHA-256 ключ Android Keystore и используется для подписи запросов
 * ({@code X-Signature}). Сырой ключ после импорта не читается — HMAC считается самим Keystore-ключом
 * (как в {@link AdminTotpStore}). Общий секрет {@code BuildConfig.REQUEST_SIGNATURE} для подписи
 * {@code /rest/**} больше не используется.
 *
 * <p><b>Секреты (§1.2 {@code 04-security-mdm.md}):</b> значение ключа никогда не логируется.
 * Сбой крипто → {@link #sign(String)} возвращает {@code null} (fail-closed: сервер ответит 401).
 */
public final class DeviceAuthKeyStore {

    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    /** Алиас неэкспортируемого HMAC-ключа устройства. */
    private static final String HMAC_ALIAS = "qmdm_device_hmac_v1";
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private DeviceAuthKeyStore() {
    }

    /** Импортирован ли ключ (без раскрытия значения). */
    public static boolean hasKey() {
        try {
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            return ks.containsAlias(HMAC_ALIAS);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Device auth key: presence check failed ("
                    + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    /**
     * Импортирует выданный контуром ключ (Base64) как неэкспортируемый HMAC-ключ Keystore.
     *
     * @param base64Key ключ из ответа enrollment (Base64)
     * @return {@code true}, если ключ импортирован и им можно считать HMAC
     */
    public static boolean importKey(@Nullable String base64Key) {
        if (base64Key == null || base64Key.trim().isEmpty()) {
            return false;
        }
        byte[] material = null;
        try {
            material = Base64.decode(base64Key.trim(), Base64.NO_WRAP);
            if (material.length == 0) {
                return false;
            }
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            if (ks.containsAlias(HMAC_ALIAS)) {
                ks.deleteEntry(HMAC_ALIAS);
            }
            KeyStore.SecretKeyEntry entry = new KeyStore.SecretKeyEntry(
                    new SecretKeySpec(material, HMAC_ALGORITHM));
            KeyStore.ProtectionParameter protection = new KeyProtection.Builder(KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build();
            ks.setEntry(HMAC_ALIAS, entry, protection);
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(ks.getKey(HMAC_ALIAS, null));
            boolean ok = mac.doFinal(new byte[]{0}) != null;
            if (ok) {
                Log.i(Const.LOG_TAG, "Device auth key: imported into Keystore");
            }
            return ok;
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Device auth key: import failed ("
                    + e.getClass().getSimpleName() + ")");
            return false;
        } finally {
            if (material != null) {
                Arrays.fill(material, (byte) 0);
            }
        }
    }

    /**
     * Считает HMAC-SHA256 (Base64) по канонической строке неэкспортируемым ключом Keystore.
     *
     * @return Base64-подпись либо {@code null} (ключа нет / сбой крипто) — вызывающий не подписывает
     */
    @Nullable
    public static String sign(String canonicalString) {
        if (canonicalString == null) {
            return null;
        }
        try {
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            if (!ks.containsAlias(HMAC_ALIAS)) {
                return null;
            }
            SecretKey key = (SecretKey) ks.getKey(HMAC_ALIAS, null);
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(key);
            byte[] hmac = mac.doFinal(canonicalString.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(hmac, Base64.NO_WRAP);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Device auth key: HMAC failed ("
                    + e.getClass().getSimpleName() + ")");
            return null;
        }
    }

    /** Удаляет ключ (например, при enrollment заново). */
    public static void clear() {
        try {
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            if (ks.containsAlias(HMAC_ALIAS)) {
                ks.deleteEntry(HMAC_ALIAS);
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Device auth key: clear failed ("
                    + e.getClass().getSimpleName() + ")");
        }
    }
}
