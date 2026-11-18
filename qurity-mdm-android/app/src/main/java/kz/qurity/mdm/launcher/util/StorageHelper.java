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

package kz.qurity.mdm.launcher.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.UserManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import java.io.File;

import kz.qurity.mdm.launcher.Const;

/**
 * Утилиты Direct Boot (Android 7.0 / API 24+).
 *
 * <p>Начиная с API 24 хранилище делится на два:
 * <ul>
 *   <li><b>DE</b> (Device Encrypted / device-protected) — доступно сразу после загрузки,
 *       ещё до ввода PIN/пароля. Именно здесь должны лежать настройки MDM, локальная БД-очередь
 *       и другие данные, нужные лаунчеру до разблокировки;</li>
 *   <li><b>CE</b> (Credential Encrypted) — обычное внутреннее хранилище; недоступно до
 *       разблокировки пользователя.</li>
 * </ul>
 *
 * <p>Все методы безопасны при {@code minSdk 16}: на API &lt; 24 возвращается обычный
 * CE-контекст, а проверки разблокировки всегда истинны.
 *
 * <p><b>Правило:</b> любой direct-boot-aware компонент (receiver/service/activity) обязан
 * перед обращением к CE вызывать {@link #isUserUnlocked(Context)}.
 */
public final class StorageHelper {

    /** Имя DE-файла-маркера состояния Direct Boot (миграция, идентификатор locked-запуска). */
    public static final String DE_STATE_PREFS = ".helpers.DE_STATE";
    public static final String KEY_MIGRATED = "de_migrated";
    public static final String KEY_LOCKED_BOOT_ID = "locked_boot_id";

    private StorageHelper() {
        // утилитный класс
    }

    /** Поддерживает ли текущее устройство Direct Boot. */
    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.N;
    }

    /**
     * Возвращает контекст, чьё хранилище следует использовать приложению:
     * device-protected на API 24+, иначе — обычный application-контекст.
     *
     * <p>Не бросает исключений: если создание DE-контекста не удалось (в т.ч. на кастомных
     * прошивках), возвращает обычный контекст приложения.
     */
    @NonNull
    public static Context storageContext(@NonNull Context context) {
        Context app = context.getApplicationContext();
        if (app == null) {
            app = context;
        }
        if (!isSupported()) {
            return app;
        }
        try {
            return deviceProtectedContext(app);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to obtain device-protected context, using credential-protected", e);
            return app;
        }
    }

    /** Разблокирован ли пользователь (т.е. доступно ли CE-хранилище). На API &lt; 24 — всегда {@code true}. */
    public static boolean isUserUnlocked(@NonNull Context context) {
        if (!isSupported()) {
            return true;
        }
        try {
            return isUserUnlockedApi24(context.getApplicationContext());
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to query user unlocked state", e);
            return true;
        }
    }

    /**
     * Однократная идемпотентная миграция CE → DE.
     *
     * <p>Вызывать только при разблокированном пользователе. Повторный вызов — no-op
     * (флаг {@link #KEY_MIGRATED} в DE). Существующие DE-данные не перезаписываются:
     * перенос выполняется лишь для тех prefs/БД, которых в DE ещё нет.
     *
     * @param context    любой контекст приложения
     * @param prefsNames имена SharedPreferences-файлов для переноса
     * @param dbNames    имена SQLite-баз для переноса
     */
    public static void migrateToDeviceProtectedStorage(@NonNull Context context,
                                                       @NonNull String[] prefsNames,
                                                       @NonNull String[] dbNames) {
        if (!isSupported() || !isUserUnlocked(context)) {
            return;
        }
        try {
            migrateApi24(context.getApplicationContext(), prefsNames, dbNames);
        } catch (Exception e) {
            // Миграция — не критичная для запуска операция: логируем и продолжаем
            Log.w(Const.LOG_TAG, "CE->DE migration failed (will retry on next start)", e);
        }
    }

    /** Записывает в DE диагностический идентификатор locked-запуска (доступен до разблокировки). */
    public static void markLockedBoot(@NonNull Context context, @NonNull String bootId) {
        deStatePrefs(context).edit().putString(KEY_LOCKED_BOOT_ID, bootId).commit();
    }

    /** @return идентификатор последнего locked-запуска или {@code null}. */
    public static String getLockedBootId(@NonNull Context context) {
        return deStatePrefs(context).getString(KEY_LOCKED_BOOT_ID, null);
    }

    /**
     * Каталог для персистентности MQTT (in-flight сообщения QoS).
     *
     * <p>Возвращает внутренний каталог device-protected storage — он доступен и до, и после
     * разблокировки, поэтому путь детерминирован (в отличие от внешнего CE-хранилища,
     * недоступного в locked-режиме).
     *
     * @param context любой контекст приложения
     * @param name    имя подкаталога (обычно тег клиента)
     */
    @NonNull
    public static File persistenceDir(@NonNull Context context, @NonNull String name) {
        Context store = storageContext(context);
        return store.getDir(name, Context.MODE_PRIVATE);
    }

    private static SharedPreferences deStatePrefs(@NonNull Context context) {
        Context store = storageContext(context);
        return store.getSharedPreferences(context.getPackageName() + DE_STATE_PREFS, Context.MODE_PRIVATE);
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private static Context deviceProtectedContext(@NonNull Context app) {
        if (app.isDeviceProtectedStorage()) {
            return app;
        }
        return app.createDeviceProtectedStorageContext();
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private static boolean isUserUnlockedApi24(Context app) {
        UserManager um = (UserManager) app.getSystemService(Context.USER_SERVICE);
        return um != null && um.isUserUnlocked();
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private static void migrateApi24(Context app, String[] prefsNames, String[] dbNames) {
        Context de = deviceProtectedContext(app);
        SharedPreferences flag = de.getSharedPreferences(
                app.getPackageName() + DE_STATE_PREFS, Context.MODE_PRIVATE);
        if (flag.getBoolean(KEY_MIGRATED, false)) {
            return;
        }

        for (String name : prefsNames) {
            if (name == null) {
                continue;
            }
            try {
                if (!de.getSharedPreferences(name, Context.MODE_PRIVATE).getAll().isEmpty()) {
                    // DE уже содержит данные по этому файлу — не трогаем
                    continue;
                }
                de.moveSharedPreferencesFrom(app, name);
            } catch (Exception e) {
                Log.w(Const.LOG_TAG, "Failed to migrate prefs " + name, e);
            }
        }

        for (String db : dbNames) {
            if (db == null) {
                continue;
            }
            try {
                File deDb = de.getDatabasePath(db);
                if (deDb.exists()) {
                    continue;
                }
                de.moveDatabaseFrom(app, db);
            } catch (Exception e) {
                Log.w(Const.LOG_TAG, "Failed to migrate database " + db, e);
            }
        }

        // Флаг ставим только после попытки по всем файлам: неудача по одному файлу
        // не должна блокировать миграцию остальных при следующем старте.
        flag.edit().putBoolean(KEY_MIGRATED, true).commit();
        Log.i(Const.LOG_TAG, "CE->DE migration finished");
    }
}
