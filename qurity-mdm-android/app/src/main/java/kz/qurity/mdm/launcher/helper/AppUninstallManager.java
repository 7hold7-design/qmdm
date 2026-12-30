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
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.AppLaunchPolicy;
import kz.qurity.mdm.launcher.util.InstallUtils;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.UninstallPolicy;
import kz.qurity.mdm.launcher.util.Utils;

/**
 * Применяет политику «удалить приложения вне списка конфигурации» (V65).
 *
 * <p><b>Что делает.</b> Когда у конфигурации включён флаг {@code uninstallUnlistedApps}, клиент
 * сканирует установленные приложения и удаляет <b>сторонние</b> (не-системные) приложения,
 * установленные вручную вне списка {@code applications} конфигурации. Обновление конфигурации
 * (в т.ч. смена назначенной конфигурации из панели, push {@code configUpdated}) запускает эту
 * проверку на каждой синхронизации — поэтому удаляется и то, что поставили руками «потом».
 *
 * <p><b>Почему Android-часть, а не чистая политика.</b> Решение принимает
 * {@link UninstallPolicy} (покрыта JVM-тестом), здесь — только ввод-вывод: перечисление
 * установленных пакетов, определение системных, удаление. Разделение то же, что у
 * {@link AppHideManager}/{@code AppHidePolicy} (паттерн {@code FileAccessPolicy}).
 *
 * <p><b>Безопасность и обратимость.</b> Удаление необратимо (потеря данных приложения,
 * {@code 04-security-mdm.md} §3.1), поэтому: политика действует только при включённом флаге;
 * критичные и системные пакеты не удаляются никогда ({@link UninstallPolicy}); удаление только
 * под Device Owner; каждый пакет — в своём {@code try/catch} (сбой одного не срывает остальные);
 * в лог идёт только пакет, без лишних данных. Логика <b>не</b> хранит состояние и не «залипает»:
 * на каждой синхронизации набор вычисляется заново из фактически установленного.
 */
public final class AppUninstallManager {

    private AppUninstallManager() {
        // утилитный класс
    }

    /**
     * Применяет политику удаления из текущей конфигурации. При выключенном флаге ничего не делает.
     * Идемпотентно: удалённые ранее пакеты просто отсутствуют при следующем сканировании.
     */
    public static void apply(Context context, ServerConfig config) {
        if (config == null) {
            return;
        }
        if (!config.isUninstallUnlistedApps()) {
            return;
        }
        if (!Utils.isDeviceOwner(context)) {
            // Удаление доступно только Device Owner: не падаем, просто не применяем.
            RemoteLogger.log(context, Const.LOG_WARN,
                    "App uninstall policy skipped: no device owner");
            return;
        }

        List<UninstallPolicy.Installed> installed = listInstalled(context);
        if (installed.isEmpty()) {
            return;
        }
        Set<String> allowed = AppLaunchPolicy.allowedPackagesFrom(config.getApplications());
        String own = context.getPackageName();
        String home = Utils.getDefaultLauncher(context);
        String ime = currentIme(context);
        Set<String> launchers = resolveLauncherPackages(context);

        Set<String> toRemove = UninstallPolicy.undesiredInstalled(
                installed, allowed, true, own, home, ime, launchers);
        if (toRemove.isEmpty()) {
            return;
        }

        int removed = 0;
        for (String pkg : toRemove) {
            try {
                InstallUtils.silentUninstallApplication(context, pkg);
                removed++;
                RemoteLogger.log(context, Const.LOG_INFO, "Uninstalling app outside list: " + pkg);
            } catch (Exception e) {
                // Один сбойный пакет не должен срывать удаление остальных.
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Failed to uninstall app " + pkg + ": " + e.getMessage());
            }
        }
        if (removed > 0) {
            RemoteLogger.log(context, Const.LOG_INFO,
                    "App uninstall policy: " + removed + " app(s) outside configuration removed");
        }
    }

    /** Установленные приложения (пакет + признак «системное»). Видимость полная — есть QUERY_ALL_PACKAGES. */
    private static List<UninstallPolicy.Installed> listInstalled(Context context) {
        List<UninstallPolicy.Installed> result = new ArrayList<>();
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) {
                return result;
            }
            List<PackageInfo> packages = pm.getInstalledPackages(0);
            if (packages == null) {
                return result;
            }
            for (PackageInfo info : packages) {
                if (info == null || info.packageName == null || info.applicationInfo == null) {
                    continue;
                }
                boolean system = (info.applicationInfo.flags
                        & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                result.add(new UninstallPolicy.Installed(info.packageName, system));
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to list installed apps for uninstall policy: " + e.getMessage());
        }
        return result;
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

    /**
     * Пакеты всех HOME-приложений устройства. Любой лаунчер — исключение (его удаление делает
     * устройство неуправляемым; правило проекта, 2026-12-24). Зеркало
     * {@code CheckForegroundAppAccessibilityService.resolveLauncherPackages}.
     */
    private static Set<String> resolveLauncherPackages(Context context) {
        Set<String> packages = new HashSet<>();
        try {
            PackageManager pm = context.getPackageManager();
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            List<ResolveInfo> homes;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                homes = pm.queryIntentActivities(home, PackageManager.ResolveInfoFlags.of(0));
            } else {
                homes = pm.queryIntentActivities(home, 0);
            }
            if (homes != null) {
                for (ResolveInfo ri : homes) {
                    if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                        packages.add(ri.activityInfo.packageName);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to resolve launcher packages: " + e.getMessage());
        }
        return packages;
    }
}
