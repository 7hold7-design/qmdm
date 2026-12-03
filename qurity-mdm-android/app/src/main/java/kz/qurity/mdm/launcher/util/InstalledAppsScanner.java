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
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.AppInventoryRequest;

/**
 * Сканирование установленных приложений устройства (V41) — ответ на команду {@code SCAN_APPS}.
 *
 * <p><b>Зачем.</b> Чтобы добавить системное приложение в конфигурацию, администратору нужно
 * сперва увидеть, что установлено. Клиент ранее присылал только приложения из конфигурации,
 * поэтому «просканировать телефон» было нельзя.
 *
 * <p><b>Видимость пакетов.</b> На Android 11+ {@code getInstalledPackages()} ограничен
 * видимостью, но разрешение {@code QUERY_ALL_PACKAGES} объявлено в манифесте, поэтому
 * MDM-клиент видит весь список.
 *
 * <p><b>Тестируемая часть выделена</b> ({@link #isSystemApp(int)}, {@link #build(List)}):
 * логика «системное ли приложение» и обрезка по лимиту покрыты JVM-тестом — ошибка здесь
 * означала бы, что панель показывает неполный список как полный.
 */
public final class InstalledAppsScanner {

    /** Значение совпадает с {@code ApplicationInfo.FLAG_SYSTEM}. */
    static final int FLAG_SYSTEM = 1;

    /** Значение совпадает с {@code ApplicationInfo.FLAG_UPDATED_SYSTEM_APP}. */
    static final int FLAG_UPDATED_SYSTEM_APP = 128;

    private InstalledAppsScanner() {
        // утилитный класс
    }

    /**
     * Системное ли приложение по флагам пакета. Обновлённое системное приложение
     * (уже обновлялось из стора) тоже считается системным.
     */
    public static boolean isSystemApp(int flags) {
        return (flags & (FLAG_SYSTEM | FLAG_UPDATED_SYSTEM_APP)) != 0;
    }

    /**
     * Собирает снимок: обрезает список до {@link AppInventoryRequest#MAX_ENTRIES} и честно
     * выставляет {@code truncated} — панель не должна принять часть за целое
     * ({@code 04-security-mdm.md} §2).
     */
    public static AppInventoryRequest build(List<AppInventoryRequest.AppEntry> entries) {
        AppInventoryRequest request = new AppInventoryRequest();
        List<AppInventoryRequest.AppEntry> limited = new ArrayList<>();
        boolean truncated = false;
        if (entries != null) {
            for (AppInventoryRequest.AppEntry entry : entries) {
                if (entry == null) {
                    continue;
                }
                if (limited.size() >= AppInventoryRequest.MAX_ENTRIES) {
                    truncated = true;
                    break;
                }
                limited.add(entry);
            }
        }
        request.setEntries(limited);
        request.setTruncated(truncated);
        return request;
    }

    /** Сканирует установленные приложения устройства. */
    public static AppInventoryRequest scan(Context context) {
        List<AppInventoryRequest.AppEntry> entries = new ArrayList<>();
        try {
            PackageManager pm = context.getPackageManager();
            if (pm != null) {
                List<PackageInfo> packages = pm.getInstalledPackages(0);
                if (packages != null) {
                    for (PackageInfo info : packages) {
                        if (info == null || info.packageName == null || info.applicationInfo == null) {
                            continue;
                        }
                        AppInventoryRequest.AppEntry entry = new AppInventoryRequest.AppEntry();
                        entry.setPkg(info.packageName);
                        entry.setVersion(info.versionName);
                        entry.setSystem(isSystemApp(info.applicationInfo.flags));
                        entry.setEnabled(info.applicationInfo.enabled);
                        CharSequence label = null;
                        try {
                            label = info.applicationInfo.loadLabel(pm);
                        } catch (Exception ignored) {
                            // Системное приложение может не отдать ресурсы — это не повод
                            // терять запись целиком: покажем packageId вместо имени.
                        }
                        entry.setName(label != null ? label.toString() : info.packageName);
                        entries.add(entry);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to scan installed apps: " + e.getMessage());
        }

        // Стабильный порядок: системные сверху, затем по имени — так список удобнее читать.
        Collections.sort(entries, new Comparator<AppInventoryRequest.AppEntry>() {
            @Override
            public int compare(AppInventoryRequest.AppEntry a, AppInventoryRequest.AppEntry b) {
                boolean aSystem = a.getSystem() != null && a.getSystem();
                boolean bSystem = b.getSystem() != null && b.getSystem();
                if (aSystem != bSystem) {
                    return aSystem ? -1 : 1;
                }
                String aName = a.getName() != null ? a.getName() : "";
                String bName = b.getName() != null ? b.getName() : "";
                return aName.compareToIgnoreCase(bName);
            }
        });

        return build(entries);
    }
}
