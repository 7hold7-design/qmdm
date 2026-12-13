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

package kz.qurity.mdm.launcher;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Configuration;

import kz.qurity.mdm.launcher.db.DatabaseHelper;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.helper.ThemeHelper;
import kz.qurity.mdm.launcher.util.CrashLoopProtection;
import kz.qurity.mdm.launcher.util.StorageHelper;

/**
 * Класс приложения.
 *
 * <p>Отвечает за:
 * <ul>
 *   <li>однократную идемпотентную миграцию CE → DE (Direct Boot, API 24+);</li>
 *   <li>конфигурацию WorkManager через {@link Configuration.Provider}.</li>
 * </ul>
 *
 * <p>Ранее здесь настраивался singleton Picasso. Теперь загрузка изображений
 * выполняется через Glide, а вся конфигурация (окно OkHttp с подписью запросов,
 * дисковый кэш, режим {@code TRUST_ANY_CERTIFICATE}) вынесена в
 * {@link kz.qurity.mdm.launcher.helper.QmdmGlideModule}, который Glide подключает
 * автоматически, поэтому явная инициализация здесь не требуется.
 */
public class App extends Application implements Configuration.Provider {

    @Override
    public void onCreate() {
        super.onCreate();

        // Тема: по умолчанию принудительно тёмная (plan-ui-revamp.md §13/§14); светлая —
        // только явным переключателем в админ-панели. Применяем до создания активностей.
        ThemeHelper.apply(this);

        // Direct Boot: переносим настройки и локальную БД в device-protected storage.
        // Операция идемпотентна и выполняется только при разблокированном пользователе.
        migrateToDeviceProtectedStorageIfNeeded(this);
    }

    /**
     * Однократная миграция CE → DE. Вызывается и здесь, и из {@code UserUnlockedReceiver}:
     * если на момент старта процесса пользователь ещё не разблокирован, миграция
     * произойдёт позже (когда CE станет доступно).
     */
    public static void migrateToDeviceProtectedStorageIfNeeded(Context context) {
        Context app = context.getApplicationContext();
        String[] prefs = new String[] {
                Const.PREFERENCES,
                SettingsHelper.preferencesName(app),
                app.getPackageName() + ".helpers.PRO",
                CrashLoopProtection.faultPreferencesName(),
        };
        String[] dbs = new String[] {
                DatabaseHelper.DATABASE_NAME,
        };
        StorageHelper.migrateToDeviceProtectedStorage(app, prefs, dbs);
    }

    @NonNull
    @Override
    public Configuration getWorkManagerConfiguration() {
        return new Configuration.Builder()
                .setMinimumLoggingLevel(android.util.Log.INFO)
                .build();
    }
}

