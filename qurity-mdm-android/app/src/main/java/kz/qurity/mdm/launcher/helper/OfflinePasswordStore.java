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
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.helper;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.util.StorageHelper;

/**
 * Локальное (офлайн) хранилище пароля администратора — «override», заданный
 * администратором на устройстве (гибрид A+B, см. {@link AdminPasswordManager}).
 *
 * <p><b>Шифрование.</b> Android Keystore, AES/GCM (реализовано напрямую, без внешних
 * зависимостей — по правилам проекта «EncryptedSharedPreferences <b>или</b> Android
 * Keystore»). Сохраняется <b>хеш</b> пароля, а не открытый текст; сам хеш дополнительно
 * лежит в зашифрованном виде. Значения никогда не логируются.
 *
 * <p><b>Устойчивость.</b> Любая ошибка крипто/хранилища (например, недоступность Keystore
 * до разблокировки — Direct Boot) не приводит к падению: {@link #getOverrideHash()}
 * возвращает {@code null}, и проверка пароля деградирует к производному значению
 * (см. {@link AdminPasswordManager#deriveDefault(String)}).
 */
public final class OfflinePasswordStore {

    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "qmdm_admin_pwd_v1";
    private static final String PREFS_SUFFIX = ".secure.admin";
    private static final String KEY_OVERRIDE = "admin_pwd_override";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;

    private static volatile OfflinePasswordStore instance;

    private final SharedPreferences prefs;

    private OfflinePasswordStore(Context context) {
        Context app = context.getApplicationContext();
        if (app == null) {
            app = context;
        }
        Context store = StorageHelper.storageContext(app);
        this.prefs = store.getSharedPreferences(app.getPackageName() + PREFS_SUFFIX, Context.MODE_PRIVATE);
    }

    public static OfflinePasswordStore getInstance(Context context) {
        if (instance == null) {
            synchronized (OfflinePasswordStore.class) {
                if (instance == null) {
                    instance = new OfflinePasswordStore(context);
                }
            }
        }
        return instance;
    }

    /** Хеш локального override-пароля или {@code null} (если не задан либо недоступен). */
    @Nullable
    public String getOverrideHash() {
        try {
            String stored = prefs.getString(KEY_OVERRIDE, null);
            if (stored == null || stored.isEmpty()) {
                return null;
            }
            byte[] blob = Base64.decode(stored, Base64.NO_WRAP);
            return decrypt(blob);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Offline password: read failed (" + e.getClass().getSimpleName() + ")");
            return null;
        }
    }

    /** Задан ли локальный override-пароль. */
    public boolean hasOverride() {
        return getOverrideHash() != null;
    }

    /**
     * Сохраняет хеш локального override-пароля (зашифрованно).
     *
     * @param hash SHA-256/MD5-хеш (результат {@code CryptoHelper}); {@code null}/пусто игнорируется
     * @return {@code true}, если значение записано
     */
    public boolean setOverrideHash(@Nullable String hash) {
        if (hash == null || hash.trim().isEmpty()) {
            return false;
        }
        try {
            byte[] blob = encrypt(hash.trim());
            return prefs.edit()
                    .putString(KEY_OVERRIDE, Base64.encodeToString(blob, Base64.NO_WRAP))
                    .commit();
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Offline password: write failed (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    /** Удаляет локальный override (возврат к производному паролю по умолчанию). */
    public void clear() {
        try {
            prefs.edit().remove(KEY_OVERRIDE).commit();
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Offline password: clear failed (" + e.getClass().getSimpleName() + ")");
        }
    }

    // ------------------------------------------------------------------
    // Крипто (Keystore AES/GCM)
    // ------------------------------------------------------------------

    /** Формат blob: [длина IV (1 байт)][IV][шифротекст+GCM-тег]. */
    private byte[] encrypt(String plain) throws Exception {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] iv = cipher.getIV();
        byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] blob = new byte[1 + iv.length + ct.length];
        blob[0] = (byte) iv.length;
        System.arraycopy(iv, 0, blob, 1, iv.length);
        System.arraycopy(ct, 0, blob, 1 + iv.length, ct.length);
        return blob;
    }

    private String decrypt(byte[] blob) throws Exception {
        if (blob.length < 2) {
            throw new IllegalArgumentException("blob too short");
        }
        int ivLength = blob[0] & 0xFF;
        if (ivLength <= 0 || ivLength + 1 > blob.length) {
            throw new IllegalArgumentException("bad IV length");
        }
        byte[] iv = new byte[ivLength];
        System.arraycopy(blob, 1, iv, 0, ivLength);
        byte[] ct = new byte[blob.length - 1 - ivLength];
        System.arraycopy(blob, 1 + ivLength, ct, 0, ct.length);
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
    }

    private synchronized SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            Key existing = ks.getKey(KEY_ALIAS, null);
            if (existing instanceof SecretKey) {
                return (SecretKey) existing;
            }
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build();
        kg.init(spec);
        return kg.generateKey();
    }
}
