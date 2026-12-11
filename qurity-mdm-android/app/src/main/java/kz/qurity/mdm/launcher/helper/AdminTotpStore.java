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
import android.security.keystore.KeyProtection;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.util.StorageHelper;
import kz.qurity.mdm.launcher.util.TotpPolicy;

/**
 * Хранилище секрета TOTP и настроек второго фактора (DE-хранилище + Android Keystore).
 *
 * <p>Режимы: {@link Mode#KEYSTORE_HMAC} — секрет импортируется как <b>неэкспортируемый</b>
 * HMAC-SHA-256 ключ Keystore (возможно только для SHA-256: Keystore не поддерживает
 * дайджесты &lt; 224 бита), {@link Mode#ENCRYPTED_BLOB} — Base32-секрет под AES/GCM (фолбэк).
 * Ошибки крипто/хранилища не роняют приложение и **не обходят** второй фактор
 * (fail-closed: проверка кода не проходит). Секреты и хеши не логируются.
 */
public final class AdminTotpStore {

    /** Режим хранения секрета. */
    public enum Mode {
        /** TOTP не настроен. */
        NONE,
        /** Неэкспортируемый HMAC-ключ Android Keystore (только SHA-256). */
        KEYSTORE_HMAC,
        /** Base32-секрет, зашифрованный AES/GCM (универсальный фолбэк). */
        ENCRYPTED_BLOB
    }

    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    /** Алиас HMAC-ключа (режим {@link Mode#KEYSTORE_HMAC}). */
    private static final String HMAC_ALIAS = "qmdm_admin_totp_hmac_v1";
    /** Алиас AES-ключа шифрования секрета (режим {@link Mode#ENCRYPTED_BLOB}). */
    private static final String AES_ALIAS = "qmdm_admin_totp_aes_v1";
    private static final String PREFS_SUFFIX = ".secure.admin.totp";
    private static final String KEY_ENABLED = "totp_enabled";
    private static final String KEY_MODE = "totp_mode";
    private static final String KEY_ALGORITHM = "totp_algorithm";
    private static final String KEY_SECRET = "totp_secret";
    private static final String KEY_RECOVERY = "totp_recovery_hash";
    private static final String KEY_LAST_STEP = "totp_last_step";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;

    private static volatile AdminTotpStore instance;

    private final SharedPreferences prefs;

    private AdminTotpStore(Context context) {
        Context app = context.getApplicationContext();
        if (app == null) {
            app = context;
        }
        Context store = StorageHelper.storageContext(app);
        this.prefs = store.getSharedPreferences(app.getPackageName() + PREFS_SUFFIX, Context.MODE_PRIVATE);
    }

    public static AdminTotpStore getInstance(Context context) {
        if (instance == null) {
            synchronized (AdminTotpStore.class) {
                if (instance == null) {
                    instance = new AdminTotpStore(context);
                }
            }
        }
        return instance;
    }
    /**
     * Включает TOTP: импортирует секрет как HMAC-ключ Keystore (предпочтительно), иначе шифрует AES/GCM.
     *
     * @param secretBase32 Base32-секрет (нормализуется)
     * @param algorithm    алгоритм (по умолчанию SHA-256)
     * @param recoveryHash SHA-256-хеш кода восстановления (может быть {@code null})
     * @return {@code true}, если второй фактор включён
     */
    public boolean enable(String secretBase32, TotpPolicy.Algorithm algorithm, @Nullable String recoveryHash) {
        String normalized = TotpPolicy.normalizeSecret(secretBase32);
        if (normalized.isEmpty()) {
            return false;
        }
        TotpPolicy.Algorithm alg = algorithm == null ? TotpPolicy.Algorithm.SHA256 : algorithm;
        // Режим B: только SHA-256 (Keystore не умеет HMAC-SHA-1).
        if (alg == TotpPolicy.Algorithm.SHA256 && importHmacKey(TotpPolicy.base32Decode(normalized))) {
            return write(alg, Mode.KEYSTORE_HMAC, null, recoveryHash);
        }
        // Режим A: шифрованный blob.
        try {
            byte[] blob = encrypt(normalized);
            return write(alg, Mode.ENCRYPTED_BLOB, Base64.encodeToString(blob, Base64.NO_WRAP), recoveryHash);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "TOTP store: secret encryption failed (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    private boolean write(TotpPolicy.Algorithm algorithm, Mode mode, @Nullable String secretBlob,
                          @Nullable String recoveryHash) {
        try {
            SharedPreferences.Editor editor = prefs.edit()
                    .putBoolean(KEY_ENABLED, true)
                    .putString(KEY_MODE, mode.name())
                    .putString(KEY_ALGORITHM, algorithm.otpauthName)
                    .putLong(KEY_LAST_STEP, -1L);
            if (secretBlob == null) {
                editor.remove(KEY_SECRET);
            } else {
                editor.putString(KEY_SECRET, secretBlob);
            }
            if (recoveryHash == null || recoveryHash.trim().isEmpty()) {
                editor.remove(KEY_RECOVERY);
            } else {
                editor.putString(KEY_RECOVERY, recoveryHash.trim());
            }
            return editor.commit();
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "TOTP store: write failed (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }
    /** Включён ли второй фактор (и есть ли доступный материал секрета). */
    public boolean isEnabled() {
        return prefs.getBoolean(KEY_ENABLED, false) && mode() != Mode.NONE;
    }

    /** Текущий режим хранения секрета. */
    public Mode mode() {
        try {
            return Mode.valueOf(prefs.getString(KEY_MODE, Mode.NONE.name()));
        } catch (Exception e) {
            return Mode.NONE;
        }
    }

    /** Алгоритм TOTP. */
    public TotpPolicy.Algorithm algorithm() {
        return TotpPolicy.Algorithm.fromName(prefs.getString(KEY_ALGORITHM, null));
    }

    /** Отключает второй фактор и удаляет весь материал (Keystore-ключ и настройки). */
    public void disable() {
        try {
            prefs.edit().clear().commit();
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "TOTP store: clear failed (" + e.getClass().getSimpleName() + ")");
        }
        deleteKey(HMAC_ALIAS);
    }

    /** Шаг времени, код которого уже принимался ({@code -1}, если не принимался). */
    public long lastAcceptedStep() {
        return prefs.getLong(KEY_LAST_STEP, -1L);
    }

    /** Запоминает принятый шаг (защита от повторного использования кода). */
    public void setLastAcceptedStep(long step) {
        try {
            prefs.edit().putLong(KEY_LAST_STEP, step).commit();
        } catch (Exception ignored) {
        }
    }

    /** SHA-256-хеш кода восстановления либо {@code null}. */
    @Nullable
    public String recoveryHash() {
        String value = prefs.getString(KEY_RECOVERY, null);
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    /** Удаляет код восстановления (он одноразовый). */
    public void clearRecoveryHash() {
        try {
            prefs.edit().remove(KEY_RECOVERY).commit();
        } catch (Exception ignored) {
        }
    }

    /**
     * HMAC для данных шага (8-байтовый счётчик).
     *
     * @return байты HMAC либо {@code null} — тогда проверка кода обязана не пройти (fail-closed)
     */
    @Nullable
    public byte[] hmac(byte[] data) {
        Mode current = mode();
        if (current == Mode.KEYSTORE_HMAC) {
            try {
                KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
                ks.load(null);
                Key key = ks.getKey(HMAC_ALIAS, null);
                Mac mac = Mac.getInstance(TotpPolicy.Algorithm.SHA256.macAlgorithm);
                mac.init(key);
                return mac.doFinal(data);
            } catch (Exception e) {
                Log.w(Const.LOG_TAG, "TOTP store: keystore HMAC failed (" + e.getClass().getSimpleName() + ")");
                return null;
            }
        }
        if (current == Mode.ENCRYPTED_BLOB) {
            byte[] secret = null;
            try {
                String stored = prefs.getString(KEY_SECRET, null);
                if (stored == null || stored.isEmpty()) {
                    return null;
                }
                secret = TotpPolicy.base32Decode(decrypt(Base64.decode(stored, Base64.NO_WRAP)));
                return CryptoHelper.hmac(algorithm().macAlgorithm, secret, data);
            } catch (Exception e) {
                Log.w(Const.LOG_TAG, "TOTP store: blob HMAC failed (" + e.getClass().getSimpleName() + ")");
                return null;
            } finally {
                if (secret != null) {
                    Arrays.fill(secret, (byte) 0); // best-effort: секрет не задерживается в памяти
                }
            }
        }
        return null;
    }
    /**
     * Импортирует секрет как неэкспортируемый HMAC-SHA-256 ключ Keystore и сразу проверяет,
     * что им можно считать HMAC. Если платформа импорт не поддерживает — {@code false}
     * (тогда вызывающий использует AES/GCM-фолбэк).
     */
    private boolean importHmacKey(@Nullable byte[] secret) {
        if (secret == null || secret.length == 0) {
            return false;
        }
        try {
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            if (ks.containsAlias(HMAC_ALIAS)) {
                ks.deleteEntry(HMAC_ALIAS);
            }
            KeyStore.SecretKeyEntry entry = new KeyStore.SecretKeyEntry(
                    new SecretKeySpec(secret, TotpPolicy.Algorithm.SHA256.macAlgorithm));
            KeyStore.ProtectionParameter protection = new KeyProtection.Builder(KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build();
            ks.setEntry(HMAC_ALIAS, entry, protection);
            Mac mac = Mac.getInstance(TotpPolicy.Algorithm.SHA256.macAlgorithm);
            mac.init(ks.getKey(HMAC_ALIAS, null));
            return mac.doFinal(new byte[]{0}) != null;
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "TOTP store: HMAC key import unavailable (" + e.getClass().getSimpleName() + ")");
            return false;
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    private void deleteKey(String alias) {
        try {
            KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
            ks.load(null);
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias);
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "TOTP store: key delete failed (" + e.getClass().getSimpleName() + ")");
        }
    }

    // ------------------------------------------------------------------
    // AES/GCM (формат blob: [длина IV][IV][шифротекст+тег])
    // ------------------------------------------------------------------

    private byte[] encrypt(String plain) throws Exception {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateAesKey());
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
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateAesKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
    }

    private synchronized SecretKey getOrCreateAesKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(AES_ALIAS)) {
            Key existing = ks.getKey(AES_ALIAS, null);
            if (existing instanceof SecretKey) {
                return (SecretKey) existing;
            }
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                AES_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build();
        kg.init(spec);
        return kg.generateKey();
    }
}
