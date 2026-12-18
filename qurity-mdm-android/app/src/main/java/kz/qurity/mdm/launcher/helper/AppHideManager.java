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

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Log;

import java.util.LinkedHashSet;
import java.util.Set;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.AppHidePolicy;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

/**
 * Применяет скрытие приложений под Device Owner ({@code setApplicationHidden}, V57).
 *
 * <p><b>Зачем.</b> Системные приложения (Samsung Daily = {@code com.samsung.android.app.spage},
 * Bixby, Samsung Free и др.) удалить нельзя — {@code remove=true} не срабатывает. Единственный
 * способ убрать их из киоска — скрыть. Работает и для обычных приложений.
 *
 * <p><b>Обратимость.</b> Список фактически скрытых пакетов хранится в {@code SharedPreferences}
 * (несекретно). На каждой синхронизации вычисляется {@code desired − current} (скрыть) и
 * {@code current − desired} (вернуть): приложение, снятое с отметки «скрыть» или удалённое из
 * конфигурации, возвращается — политика не «залипает» (паттерн отзыва CA, §3a.2).
 *
 * <p><b>Безопасность.</b> Критичные пакеты не скрываются никогда ({@link AppHidePolicy});
 * скрытие доступно только Device Owner; отсутствующие пакеты пропускаются с {@code WARN};
 * каждая операция в {@code try/catch} — сбой одного пакета не ломает остальные и не роняет
 * приложение. В лог пишется только факт (без лишних данных).
 */
public final class AppHideManager {

    private static final String PREFS = "mdm_app_hide";
    private static final String KEY_HIDDEN = "hidden_packages";

    private AppHideManager() {
        // утилитный класс
    }

    /**
     * Применяет политику скрытия из текущей конфигурации. Идемпотентно: при отсутствии изменений
     * (нет пакетов к скрытию/возврату) ничего не делает и не пишет в лог.
     */
    public static void apply(Context context, ServerConfig config) {
        if (config == null) {
            return;
        }
        if (!Utils.isDeviceOwner(context)) {
            // setApplicationHidden доступен только Device Owner: не падаем, просто не применяем.
            return;
        }

        String own = context.getPackageName();
        String home = Utils.getDefaultLauncher(context);
        String ime = currentIme(context);
        Set<String> desired = AppHidePolicy.desiredHidden(config.getApplications(), own, home, ime);
        Set<String> current = loadHidden(context);

        Set<String> toHide = AppHidePolicy.toHide(current, desired);
        Set<String> toUnhide = AppHidePolicy.toUnhide(current, desired);
        if (toHide.isEmpty() && toUnhide.isEmpty()) {
            return;
        }

        DevicePolicyManager dpm =
                (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = LegacyUtils.getAdminComponentName(context);
        if (dpm == null || admin == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "App hide skipped: device policy unavailable");
            return;
        }

        Set<String> nowHidden = new LinkedHashSet<>(current);
        for (String pkg : toHide) {
            if (!isInstalled(context, pkg)) {
                // Пакет отсутствует (ещё не установлен или уже удалён) — скрывать нечего.
                RemoteLogger.log(context, Const.LOG_WARN, "App hide skipped (not installed): " + pkg);
                continue;
            }
            try {
                dpm.setApplicationHidden(admin, pkg, true);
                nowHidden.add(pkg);
                RemoteLogger.log(context, Const.LOG_INFO, "Application hidden: " + pkg);
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Failed to hide application " + pkg + ": " + e.getMessage());
            }
        }
        for (String pkg : toUnhide) {
            try {
                dpm.setApplicationHidden(admin, pkg, false);
                RemoteLogger.log(context, Const.LOG_INFO, "Application unhidden: " + pkg);
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Failed to unhide application " + pkg + ": " + e.getMessage());
            }
            nowHidden.remove(pkg);
        }
        saveHidden(context, nowHidden);
    }

    private static boolean isInstalled(Context context, String pkg) {
        try {
            context.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Пакет текущей клавиатуры (из {@code Secure.DEFAULT_INPUT_METHOD}, формат {@code pkg/class}). */
    private static String currentIme(Context context) {
        try {
            String ime = Settings.Secure.getString(
                    context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime != null && ime.contains("/")) {
                return ime.substring(0, ime.indexOf('/'));
            }
            return ime;
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to read current IME: " + e.getMessage());
            return null;
        }
    }

    private static Set<String> loadHidden(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_HIDDEN, "");
        Set<String> set = new LinkedHashSet<>();
        if (raw != null && !raw.isEmpty()) {
            for (String part : raw.split(",")) {
                if (!part.trim().isEmpty()) {
                    set.add(part.trim());
                }
            }
        }
        return set;
    }

    private static void saveHidden(Context context, Set<String> hidden) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        StringBuilder sb = new StringBuilder();
        for (String pkg : hidden) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(pkg);
        }
        prefs.edit().putString(KEY_HIDDEN, sb.toString()).apply();
    }
}
