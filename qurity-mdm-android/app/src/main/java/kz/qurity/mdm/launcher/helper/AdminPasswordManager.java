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

import androidx.annotation.Nullable;

import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.DeviceInfoProvider;
import kz.qurity.mdm.launcher.util.StorageHelper;

/**
 * Единый источник логики пароля администратора (тайный жест на экране блокировки
 * и вход в админ-панель клиента).
 *
 * <p><b>Модель «онлайн + офлайн» (гибрид A+B).</b> Порядок проверки, приоритет сверху вниз:
 * <ol>
 *   <li><b>Онлайн-пароль</b> — {@link ServerConfig#getPassword()} (из панели; SHA-256/MD5-хеш).</li>
 *   <li><b>Локальный офлайн-пароль (override)</b> — задаётся админом на устройстве.</li>
 *   <li><b>Производный по умолчанию</b> — {@link #deriveDefault(String)} от идентификатора
 *       устройства (serial → IMEI → deviceId).</li>
 * </ol>
 *
 * <p><b>Безопасность.</b> Класс <b>никогда</b> не логирует пароли/хеши. Алгоритм вывода —
 * удобство/восстановление, а не секрет; реальная защита — онлайн-пароль или override.
 *
 * <p>Чистые методы ({@link #deriveDefault(String)}, {@link #matches},
 * {@link #next(AttemptState, boolean, long)}, {@link #isLocked}) не зависят от Android
 * и покрыты JVM-тестами.
 */
public final class AdminPasswordManager {

    /** Сколько подряд неудачных попыток допускается до временной блокировки. */
    public static final int MAX_ATTEMPTS = 5;

    /** Длительность блокировки после {@link #MAX_ATTEMPTS} неудач (5 минут). */
    public static final long LOCKOUT_MS = 5 * 60 * 1000L;

    /** Длина производного пароля по умолчанию. */
    public static final int DEFAULT_LENGTH = 6;

    /** Соль производного пароля — не секрет, только «разделитель домена». */
    private static final String DERIVE_SALT = "QMDM-ADMIN-OFFLINE-V1:";

    private static final String PREFS_SUFFIX = ".admin.pwd";
    private static final String KEY_FAIL_COUNT = "fail_count";
    private static final String KEY_LOCK_UNTIL = "lock_until";

    private AdminPasswordManager() {
        // утилитный класс
    }

    // ------------------------------------------------------------------
    // Чистая логика (JVM-тестируемая)
    // ------------------------------------------------------------------

    /**
     * Производный офлайн-пароль по умолчанию: последние {@link #DEFAULT_LENGTH} цифр
     * идентификатора устройства. Если цифр меньше — детерминированно добивается цифрами
     * SHA-256 от всего идентификатора (значение существует всегда и одинаково на одном
     * и том же устройстве).
     *
     * @param identity идентификатор устройства (serial / IMEI / deviceId)
     * @return строка из {@link #DEFAULT_LENGTH} цифр (никогда не {@code null})
     */
    public static String deriveDefault(@Nullable String identity) {
        String src = identity == null ? "" : identity.trim();
        String digits = src.replaceAll("\\D", "");
        if (digits.length() >= DEFAULT_LENGTH) {
            return digits.substring(digits.length() - DEFAULT_LENGTH);
        }
        // Мало цифр: добиваем детерминированно из хеша всего идентификатора.
        String hashDigits = CryptoHelper.getSha256String(DERIVE_SALT + src).replaceAll("\\D", "");
        String combined = digits + hashDigits;
        if (combined.length() < DEFAULT_LENGTH) {
            StringBuilder sb = new StringBuilder(combined);
            while (sb.length() < DEFAULT_LENGTH) {
                sb.append('0');
            }
            combined = sb.toString();
        }
        return combined.substring(combined.length() - DEFAULT_LENGTH);
    }

    /**
     * Проверяет введённый пароль по приоритету: онлайн → override → производный.
     *
     * @param candidate    введённое значение (может быть {@code null})
     * @param onlineHash   хеш онлайн-пароля (или {@code null}/пусто)
     * @param overrideHash хеш локального override (или {@code null}/пусто)
     * @param derivedPlain производный пароль в открытом виде (или {@code null})
     * @return {@code true}, если пароль подходит под первый заданный источник
     */
    public static boolean matches(@Nullable String candidate,
                                  @Nullable String onlineHash,
                                  @Nullable String overrideHash,
                                  @Nullable String derivedPlain) {
        if (candidate == null || candidate.isEmpty()) {
            return false;
        }
        if (isSet(onlineHash)) {
            return CryptoHelper.matchesPasswordHash(candidate, onlineHash);
        }
        if (isSet(overrideHash)) {
            return CryptoHelper.matchesPasswordHash(candidate, overrideHash);
        }
        if (derivedPlain == null) {
            return false;
        }
        return CryptoHelper.matchesPasswordHash(candidate, CryptoHelper.getSha256String(derivedPlain));
    }

    private static boolean isSet(@Nullable String value) {
        return value != null && !value.trim().isEmpty();
    }

    /** Состояние счётчика попыток (иммутабельное). */
    public static final class AttemptState {
        public final int failCount;
        public final long lockUntilMs;

        public AttemptState(int failCount, long lockUntilMs) {
            this.failCount = failCount;
            this.lockUntilMs = lockUntilMs;
        }

        public static final AttemptState CLEAN = new AttemptState(0, 0L);
    }

    /** Заблокирован ли ввод по количеству неудачных попыток. */
    public static boolean isLocked(@Nullable AttemptState state, long now) {
        return state != null && state.lockUntilMs > now;
    }

    /**
     * Следующее состояние счётчика: успех сбрасывает, неудача увеличивает;
     * по достижении {@link #MAX_ATTEMPTS} — временная блокировка.
     */
    public static AttemptState next(@Nullable AttemptState state, boolean success, long now) {
        if (success) {
            return AttemptState.CLEAN;
        }
        AttemptState current = state == null ? AttemptState.CLEAN : state;
        int fails = current.failCount + 1;
        long lockUntil = current.lockUntilMs;
        if (fails >= MAX_ATTEMPTS) {
            lockUntil = now + LOCKOUT_MS;
            fails = 0;
        }
        return new AttemptState(fails, lockUntil);
    }

    // ------------------------------------------------------------------
    // Android-обвязка
    // ------------------------------------------------------------------

    /** Задан ли онлайн-пароль в текущей конфигурации. */
    public static boolean hasOnlinePassword(Context context) {
        ServerConfig cfg = SettingsHelper.getInstance(context).getConfig();
        return cfg != null && isSet(cfg.getPassword());
    }

    /**
     * Идентификатор устройства для производного пароля: serial → IMEI → deviceId
     * (первое непустое, доступное в т.ч. в locked-режиме).
     */
    @Nullable
    public static String resolveIdentity(Context context) {
        try {
            String serial = DeviceInfoProvider.getSerialNumber();
            if (isSet(serial) && !"unknown".equalsIgnoreCase(serial.trim())) {
                return serial;
            }
        } catch (Exception ignored) {
        }
        try {
            String imei = DeviceInfoProvider.getImei(context);
            if (isSet(imei)) {
                return imei;
            }
        } catch (Exception ignored) {
        }
        try {
            String deviceId = SettingsHelper.getInstance(context).getDeviceId();
            if (isSet(deviceId)) {
                return deviceId;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Полная проверка введённого пароля (онлайн → override → производный). */
    public static boolean verify(Context context, @Nullable String candidate) {
        if (candidate == null || candidate.isEmpty()) {
            return false;
        }
        String onlineHash = null;
        try {
            ServerConfig cfg = SettingsHelper.getInstance(context).getConfig();
            if (cfg != null) {
                onlineHash = cfg.getPassword();
            }
        } catch (Exception ignored) {
        }
        String overrideHash = OfflinePasswordStore.getInstance(context).getOverrideHash();
        String derived = deriveDefault(resolveIdentity(context));
        return matches(candidate, onlineHash, overrideHash, derived);
    }

    /** Текущее состояние счётчика попыток (из DE-хранилища — переживает перезапуск процесса). */
    public static AttemptState loadAttempts(Context context) {
        try {
            SharedPreferences prefs = attemptPrefs(context);
            return new AttemptState(
                    prefs.getInt(KEY_FAIL_COUNT, 0),
                    prefs.getLong(KEY_LOCK_UNTIL, 0L));
        } catch (Exception e) {
            return AttemptState.CLEAN;
        }
    }

    /** Сохраняет состояние счётчика попыток. */
    public static void saveAttempts(Context context, AttemptState state) {
        try {
            AttemptState s = state == null ? AttemptState.CLEAN : state;
            attemptPrefs(context).edit()
                    .putInt(KEY_FAIL_COUNT, s.failCount)
                    .putLong(KEY_LOCK_UNTIL, s.lockUntilMs)
                    .commit();
        } catch (Exception ignored) {
        }
    }

    private static SharedPreferences attemptPrefs(Context context) {
        Context store = StorageHelper.storageContext(context);
        return store.getSharedPreferences(context.getPackageName() + PREFS_SUFFIX, Context.MODE_PRIVATE);
    }
}
