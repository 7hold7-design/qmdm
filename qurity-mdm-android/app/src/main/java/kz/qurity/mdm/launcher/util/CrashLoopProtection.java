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
import android.util.Log;

import kz.qurity.mdm.launcher.Const;

public class CrashLoopProtection {
    // Crash loop protection
    // We consider it to be an unrecoverable fault if Qurity MDM crashes 5 times or more within a minute
    private static final long LOOP_TIME_SPAN = 60000;
    private static final long LOOP_CRASHES = 3;
    private static final String FAULT_PREFERENCE_NAME = "kz.qurity.mdm.launcher.fault";
    private static final String LAST_FAULT_TIME_PREFERENCE = "last_fault_time";
    private static final String FAULT_COUNTER_PREFERENCE = "fault_counter";

    /** Имя файла настроек защиты от циклических падений (для миграции CE → DE). */
    public static String faultPreferencesName() {
        return FAULT_PREFERENCE_NAME;
    }

    /**
     * Хранилище счётчика падений.
     *
     * <p>Держим его в device-protected storage: {@code isCrashLoopDetected()} вызывается из
     * {@code MainActivity} ещё до того, как приложение узнает про состояние разблокировки.
     */
    private static SharedPreferences prefs(Context context) {
        return kz.qurity.mdm.launcher.util.StorageHelper.storageContext(context)
                .getSharedPreferences(FAULT_PREFERENCE_NAME, Context.MODE_PRIVATE);
    }

    // Register crash
    public static void registerFault(Context context) {
        SharedPreferences preferences = prefs(context);
        long faultTime = System.currentTimeMillis();
        long lastFaultTime = preferences.getLong(LAST_FAULT_TIME_PREFERENCE, 0);
        if (faultTime - lastFaultTime > LOOP_TIME_SPAN) {
            Log.i(Const.LOG_TAG, "Crash registered once");
            preferences.edit()
                    .putInt(FAULT_COUNTER_PREFERENCE, 1)
                    .putLong(LAST_FAULT_TIME_PREFERENCE, faultTime)
                    .commit();
            return;
        }
        int crashCounter = preferences.getInt(FAULT_COUNTER_PREFERENCE, 0);
        crashCounter++;

        Log.i(Const.LOG_TAG, "Crash registered " + crashCounter + " times within " + LOOP_TIME_SPAN + " ms");
        preferences.edit().putInt(FAULT_COUNTER_PREFERENCE, crashCounter).commit();
    }

    // Protection against looping
    // Returns false if loop is detected
    public static boolean isCrashLoopDetected(Context context) {
        SharedPreferences preferences = prefs(context);
        long faultTime = System.currentTimeMillis();
        long lastFaultTime = preferences.getLong(LAST_FAULT_TIME_PREFERENCE, 0);
        if (lastFaultTime == 0) {
            return false;
        }
        if (faultTime - lastFaultTime > LOOP_TIME_SPAN) {
            Log.i(Const.LOG_TAG, "No recent crashes registered");
            preferences.edit()
                    .putInt(FAULT_COUNTER_PREFERENCE, 0)
                    .putLong(LAST_FAULT_TIME_PREFERENCE, 0)
                    .commit();
            return false;
        }
        int crashCounter = preferences.getInt(FAULT_COUNTER_PREFERENCE, 0);
        if (crashCounter > LOOP_CRASHES) {
            Log.i(Const.LOG_TAG, "Crash loop detected!");
            return true;
        }
        return false;
    }
}
