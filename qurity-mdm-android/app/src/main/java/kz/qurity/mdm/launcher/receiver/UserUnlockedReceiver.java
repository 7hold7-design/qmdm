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

package kz.qurity.mdm.launcher.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import kz.qurity.mdm.launcher.App;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.service.ServiceHelper;
import kz.qurity.mdm.launcher.util.StorageHelper;

/**
 * «Второй этап» инициализации: выполняется после разблокировки пользователя,
 * когда становится доступно CE-хранилище (внешняя память, WorkManager, установка APK,
 * UI-контент и т.д.).
 *
 * <p>Регистрируется в манифесте с {@code android:directBootAware="true"} и ловит
 * {@code ACTION_USER_UNLOCKED} / {@code BOOT_COMPLETED} / {@code MY_PACKAGE_REPLACED}.
 *
 * <p>На устройствах без экранного секрета пользователь разблокирован сразу, поэтому
 * доставка {@code BOOT_COMPLETED} приводит к немедленному выполнению основной логики.
 */
public class UserUnlockedReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            handleUserUnlocked(context, intent);
        } catch (Throwable e) {
            // Ресивер не должен ронять процесс: исключение здесь перехватит
            // default-uncaught-обработчик и завершит лаунчер (System.exit(0)).
            Log.w(Const.LOG_TAG, "UserUnlockedReceiver: unexpected error: " + e.getMessage(), e);
        }
    }

    private void handleUserUnlocked(Context context, Intent intent) {
        // Guard: ничего не делаем, пока CE недоступно (иначе — крах на CE-обращениях)
        if (!StorageHelper.isUserUnlocked(context)) {
            Log.i(Const.LOG_TAG, "UserUnlockedReceiver: user still locked, ignoring action "
                    + (intent != null ? intent.getAction() : "null"));
            return;
        }

        Log.i(Const.LOG_TAG, "UserUnlockedReceiver: user unlocked, running deferred init"
                + (intent != null && intent.getAction() != null ? ", action: " + intent.getAction() : ""));

        Context app = context.getApplicationContext();

        // Если процесс стартовал до разблокировки, миграция CE → DE ещё не выполнялась.
        // Повторный вызов идемпотентен (флаг de_migrated).
        App.migrateToDeviceProtectedStorageIfNeeded(app);

        SettingsHelper settingsHelper = SettingsHelper.getInstance(app);
        if (!settingsHelper.isConfigured(app)) {
            // Ещё до enrollment или сразу после factory reset — инициализировать нечего
            return;
        }

        if (ProUtils.kioskModeRequired(app)) {
            Log.i(Const.LOG_TAG, "UserUnlockedReceiver: kiosk required, bringing launcher to front");
            Intent homeIntent = new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            homeIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                app.startActivity(homeIntent);
            } catch (Exception e) {
                Log.w(Const.LOG_TAG, "Failed to start home activity after unlock", e);
            }
            return;
        }

        ServiceHelper.startServices(app);
    }
}
