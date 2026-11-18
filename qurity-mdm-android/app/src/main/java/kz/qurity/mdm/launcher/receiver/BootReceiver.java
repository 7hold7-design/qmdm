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

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.service.ServiceHelper;
import kz.qurity.mdm.launcher.util.StorageHelper;

public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            handleBoot(context, intent);
        } catch (Throwable e) {
            // Ресивер не должен ронять процесс: исключение перехватит
            // default-uncaught-обработчик и завершит лаунчер (System.exit(0)).
            Log.w(Const.LOG_TAG, "BootReceiver: unexpected error: " + e.getMessage(), e);
        }
    }

    private void handleBoot(Context context, Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        Log.i(Const.LOG_TAG, "Got the BOOT_RECEIVER broadcast"
                + (action != null ? ", action: " + action : ""));

        // Direct Boot (API 24+): в locked-режиме доступно только device-protected storage.
        // Никаких обращений к CE (обычные prefs/БД/внешнее хранилище) — иначе крах.
        // Фиксируем диагностический маркер в DE и ждём USER_UNLOCKED (см. UserUnlockedReceiver).
        if (!StorageHelper.isUserUnlocked(context)) {
            long bootId = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime();
            StorageHelper.markLockedBoot(context, Long.toString(bootId));
            Log.i(Const.LOG_TAG, "Locked boot detected (bootId=" + bootId
                    + "), deferring heavy init until USER_UNLOCKED");

            // ВАЖНО: push-канал (MQTT) поднимаем уже в locked-режиме, иначе команды с сервера
            // (в первую очередь reboot) не доходят до разблокировки. Внутри startServices все
            // обращения идут в device-protected storage, а CE-зависимые шаги отложены guard'ами.
            if (settingsHelperIsReady(context)) {
                ServiceHelper.startServices(context);
            }
            return;
        }

        SettingsHelper settingsHelper = SettingsHelper.getInstance(context.getApplicationContext());
        if (!settingsHelper.isConfigured(context)) {
            // We're here before initializing after the factory reset! Let's ignore this call
            return;
        }

        long lastAppStartTime = settingsHelper.getAppStartTime();
        long bootTime = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime();
        Log.d(Const.LOG_TAG, "appStartTime=" + lastAppStartTime + ", bootTime=" + bootTime);
        if (lastAppStartTime < bootTime) {
            Log.i(Const.LOG_TAG, "Qurity MDM wasn't started since boot, start initializing services");
        } else {
            Log.i(Const.LOG_TAG, "Qurity MDM is already started, ignoring BootReceiver");
            return;
        }

        settingsHelper.setMainActivityRunning(false);
        if (ProUtils.kioskModeRequired(context)) {
            Log.i(Const.LOG_TAG, "Kiosk mode required, forcing Qurity MDM to run in the foreground");
            // If kiosk mode is required, then we just simulate clicking Home and starting MainActivity
            Intent homeIntent = new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            homeIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(homeIntent);
            } catch (Exception e) {
                Log.w(Const.LOG_TAG, "BootReceiver: failed to bring launcher to front", e);
            }
            return;
        }

        ServiceHelper.startServices(context);
    }

    /**
     * Настроено ли устройство (получена конфигурация с сервера).
     *
     * <p>В locked-режиме настройки читаются из device-protected storage, поэтому проверка
     * безопасна. Служит «предохранителем» против запуска сервисов на неразвёрнутом устройстве
     * (например, сразу после factory reset).
     *
     * <p>Не используем {@code isBaseUrlSet()}: на устройствах, развёрнутых с дефолтным сервером,
     * {@code BASE_URL} в настройках отсутствует, и проверка дала бы ложный «не настроено».
     */
    private static boolean settingsHelperIsReady(Context context) {
        try {
            return SettingsHelper.getInstance(context.getApplicationContext()).isConfigured(context);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "BootReceiver: settings not ready, skipping service start", e);
            return false;
        }
    }
}
