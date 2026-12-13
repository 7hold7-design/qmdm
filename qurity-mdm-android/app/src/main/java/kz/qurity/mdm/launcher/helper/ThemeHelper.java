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

import androidx.appcompat.app.AppCompatDelegate;

import kz.qurity.mdm.launcher.util.StorageHelper;

/**
 * Тема интерфейса клиента (plan-ui-revamp.md §13/§14).
 *
 * <p>Значение <b>несекретное</b> и хранится в device-protected (DE) хранилище, чтобы режим
 * был корректен и в Direct Boot (до разблокировки). По умолчанию — <b>тёмная тема
 * («принудительно тёмная»)</b>: светлый режим включается только явным переключателем в
 * админ-панели. Применение — через {@link AppCompatDelegate} (пересоздаёт активности).
 */
public final class ThemeHelper {

    private static final String PREFS = "qmdm_ui_prefs";
    private static final String KEY_DARK = "theme_dark";

    private ThemeHelper() {
    }

    private static SharedPreferences prefs(Context context) {
        try {
            return StorageHelper.storageContext(context)
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        } catch (Exception e) {
            return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }
    }

    /** Тёмная тема включена? По умолчанию — да (безопасно и в locked-режиме). */
    public static boolean isDark(Context context) {
        try {
            return prefs(context).getBoolean(KEY_DARK, true);
        } catch (Exception e) {
            return true;
        }
    }

    /** Сохранить выбор темы (несекретно). */
    public static void setDark(Context context, boolean dark) {
        try {
            prefs(context).edit().putBoolean(KEY_DARK, dark).apply();
        } catch (Exception ignored) {
        }
    }

    /** Применить текущий выбор темы к приложению (пересоздаст активности). */
    public static void apply(Context context) {
        AppCompatDelegate.setDefaultNightMode(isDark(context)
                ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_NO);
    }
}
