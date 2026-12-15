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

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.SuplConfigPolicy;

/**
 * Применяет SUPL-сервер (A-GPS в закрытой сети без интернета) в {@code Settings.Global}
 * ({@code supl_host}/{@code supl_port}). {@code GnssLocationProvider} читает эти значения и
 * передаёт их вендорскому GNSS-HAL ({@code GnssConfiguration.setSuplServerHost}) — единый путь
 * для AOSP/Samsung (см. {@code adr-021-agps-offline-supl-relay.md}).
 *
 * <p><b>Правила (обязательны к соблюдению):</b>
 * <ul>
 *   <li><b>Обратная совместимость.</b> Поля нет ({@code suplEnabled == null}, старый сервер) —
 *       системную настройку не трогаем (прежнее поведение).</li>
 *   <li><b>Идемпотентность.</b> Значение уже то же — записи нет.</li>
 *   <li><b>Обратимость.</b> При явном выключении ({@code suplEnabled == false}) снимаем
 *       <b>только свою</b> настройку (по запомненному хосту) — политика не «залипает».</li>
 *   <li><b>Управляемая деградация.</b> Без {@code WRITE_SECURE_SETTINGS} пишем {@code WARN} и
 *       выходим — приложение не падает ({@link SuplConfigPolicy} уже отфильтровал мусор).</li>
 *   <li><b>Секретов нет</b> — хост/порт не секрет; в лог идёт только значение хоста.</li>
 * </ul>
 *
 * <p>Ключи {@code supl_host}/{@code supl_port} не объявлены публичными константами
 * {@link Settings.Global} — используются их документированные имена.
 */
public final class SuplConfigApplier {

    private static final String PREFS_NAME = "mdm_supl_policy";
    private static final String KEY_APPLIED_HOST = "applied_host";
    private static final String KEY_APPLIED_PORT = "applied_port";

    /** Имена системных настроек GNSS ({@code Settings.Global}). */
    private static final String GLOBAL_SUPL_HOST = "supl_host";
    private static final String GLOBAL_SUPL_PORT = "supl_port";

    private SuplConfigApplier() {
    }

    /** Применяет политику SUPL из конфигурации устройства. Идемпотентно, без падений. */
    public static void apply(Context context, ServerConfig config) {
        if (context == null || config == null) {
            return;
        }
        Boolean enabled = config.getSuplEnabled();
        // Поля нет (старый сервер / до синхронизации) — не трогаем системную настройку (R6).
        if (enabled == null) {
            return;
        }
        String host = SuplConfigPolicy.normalizeHost(config.getSuplHost());
        Integer port = config.getSuplPort();

        if (SuplConfigPolicy.shouldApply(enabled, host, port)) {
            applyOverride(context, host, SuplConfigPolicy.resolvePort(port));
        } else {
            // Явно выключено (или значения негодные) — снимаем СВОЮ настройку, чтобы не «залипала».
            clearOverride(context);
        }
    }

    @SuppressLint("WriteSettings")
    private static void applyOverride(Context context, String host, int port) {
        if (!hasWriteSecureSettings(context)) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "SUPL: WRITE_SECURE_SETTINGS is not granted - supl_host not applied");
            return;
        }
        try {
            String currentHost = Settings.Global.getString(context.getContentResolver(), GLOBAL_SUPL_HOST);
            String currentPort = Settings.Global.getString(context.getContentResolver(), GLOBAL_SUPL_PORT);
            String portStr = String.valueOf(port);
            rememberApplied(context, host, port);
            if (host.equals(currentHost) && portStr.equals(currentPort)) {
                return; // уже применено — системную настройку не перезаписываем
            }
            Settings.Global.putString(context.getContentResolver(), GLOBAL_SUPL_HOST, host);
            Settings.Global.putString(context.getContentResolver(), GLOBAL_SUPL_PORT, portStr);
            RemoteLogger.log(context, Const.LOG_INFO,
                    "SUPL settings applied: supl_host=" + host + " supl_port=" + port);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "SUPL: failed to set supl_host/supl_port: " + e.getMessage());
        }
    }

    @SuppressLint("WriteSettings")
    private static void clearOverride(Context context) {
        String appliedHost = readAppliedHost(context);
        if (appliedHost == null) {
            return; // мы ничего не устанавливали — не трогаем (прежнее поведение)
        }
        if (!hasWriteSecureSettings(context)) {
            return;
        }
        try {
            String currentHost = Settings.Global.getString(context.getContentResolver(), GLOBAL_SUPL_HOST);
            // Снимаем только если системное значение — наше; чужое/платформенное не затираем.
            if (appliedHost.equals(currentHost)) {
                Settings.Global.putString(context.getContentResolver(), GLOBAL_SUPL_HOST, null);
                Settings.Global.putString(context.getContentResolver(), GLOBAL_SUPL_PORT, null);
                RemoteLogger.log(context, Const.LOG_INFO, "SUPL override removed");
            }
            forgetApplied(context);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "SUPL: failed to clear supl_host: " + e.getMessage());
        }
    }

    private static boolean hasWriteSecureSettings(Context context) {
        return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static void rememberApplied(Context context, String host, int port) {
        try {
            prefs(context).edit()
                    .putString(KEY_APPLIED_HOST, host)
                    .putString(KEY_APPLIED_PORT, String.valueOf(port))
                    .apply();
        } catch (Exception ignored) {
            // хранилище недоступно (напр. locked-режим) — не критично для применения настройки
        }
    }

    private static String readAppliedHost(Context context) {
        try {
            return prefs(context).getString(KEY_APPLIED_HOST, null);
        } catch (Exception e) {
            return null;
        }
    }

    private static void forgetApplied(Context context) {
        try {
            prefs(context).edit().remove(KEY_APPLIED_HOST).remove(KEY_APPLIED_PORT).apply();
        } catch (Exception ignored) {
            // см. rememberApplied
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
