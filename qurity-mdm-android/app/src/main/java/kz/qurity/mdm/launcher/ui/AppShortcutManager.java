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

package kz.qurity.mdm.launcher.ui;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.Application;
import kz.qurity.mdm.launcher.util.AppInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AppShortcutManager {

    private static AppShortcutManager instance;

    public static AppShortcutManager getInstance() {
        if (instance == null) {
            instance = new AppShortcutManager();
        }
        return instance;
    }

    public int getInstalledAppCount(Context context, boolean bottom) {
        Map<String, Application> requiredPackages = new HashMap<>();
        Map<String, Application> requiredLinks = new HashMap<>();
        getConfiguredApps(context, bottom, requiredPackages, requiredLinks);

        PackageManager pm = context.getPackageManager();
        List<ApplicationInfo> packs = pm.getInstalledApplications(0);

        int packageCount = 0;
        if (packs != null) {
            for (ApplicationInfo p : packs) {
                if (pm.getLaunchIntentForPackage(p.packageName) != null &&
                        requiredPackages.containsKey(p.packageName)) {

                    Intent intent = new Intent(Intent.ACTION_MAIN);
                    intent.addCategory(Intent.CATEGORY_LAUNCHER);
                    intent.setPackage(p.packageName);

                    List<ResolveInfo> shortcuts = pm.queryIntentActivities(intent, 0);
                    // Если активностей не найдено, всё равно считаем как один ярлык,
                    // чтобы счётчик совпадал с реальным списком
                    int count = (shortcuts != null && !shortcuts.isEmpty()) ? shortcuts.size() : 1;
                    packageCount += count;
                }
            }
        }

        return requiredLinks.size() + packageCount;
    }

    public List<AppInfo> getInstalledApps(Context context, boolean bottom) {
        Map<String, Application> requiredPackages = new HashMap<>();
        Map<String, Application> requiredLinks = new HashMap<>();
        getConfiguredApps(context, bottom, requiredPackages, requiredLinks);

        List<AppInfo> appInfos = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        List<ApplicationInfo> packs = pm.getInstalledApplications(0);

        if (packs != null) {
            for (ApplicationInfo p : packs) {
                if (pm.getLaunchIntentForPackage(p.packageName) != null &&
                        requiredPackages.containsKey(p.packageName)) {

                    Application app = requiredPackages.get(p.packageName);

                    AppInfo baseInfo = new AppInfo();
                    baseInfo.type = AppInfo.TYPE_APP;
                    baseInfo.keyCode = app.getKeyCode();
                    baseInfo.packageName = p.packageName;
                    baseInfo.iconUrl = app.getIcon();
                    baseInfo.screenOrder = app.getScreenOrder();
                    baseInfo.longTap = app.isLongTap() ? 1 : 0;

                    Intent intent = new Intent(Intent.ACTION_MAIN);
                    intent.addCategory(Intent.CATEGORY_LAUNCHER);
                    intent.setPackage(p.packageName);
                    List<ResolveInfo> shortcuts = pm.queryIntentActivities(intent, 0);

                    if (shortcuts != null && shortcuts.size() > 1) {
                        // Несколько launcher-активностей — создаём по одному AppInfo на каждую
                        for (int j = 0; j < shortcuts.size(); j++) {
                            ResolveInfo ri = shortcuts.get(j);
                            if (ri == null || ri.activityInfo == null) {
                                continue;
                            }
                            AppInfo appInfo = new AppInfo(baseInfo);
                            appInfo.multiIcon = true;
                            appInfo.iconIndex = j;
                            appInfo.className = ri.activityInfo.name;

                            // Для первого ярлыка сохраняем кастомное имя из конфигурации,
                            // для остальных — название из ResolveInfo
                            if (j == 0 && app.getIconText() != null) {
                                appInfo.name = app.getIconText();
                            } else {
                                appInfo.name = ri.loadLabel(pm).toString();
                            }
                            appInfos.add(appInfo);
                        }
                    } else {
                        // Одна активность, либо shortcuts == null/пустой
                        baseInfo.name = app.getIconText() != null
                                ? app.getIconText()
                                : p.loadLabel(pm).toString();
                        if (shortcuts != null && !shortcuts.isEmpty()
                                && shortcuts.get(0) != null
                                && shortcuts.get(0).activityInfo != null) {
                            baseInfo.className = shortcuts.get(0).activityInfo.name;
                        }
                        appInfos.add(baseInfo);
                    }
                }
            }
        }

        // Веб-ссылки и intent-ссылки
        for (Map.Entry<String, Application> entry : requiredLinks.entrySet()) {
            Application app = entry.getValue();

            AppInfo newInfo = new AppInfo();
            newInfo.type = Application.TYPE_INTENT.equals(app.getType())
                    ? AppInfo.TYPE_INTENT
                    : AppInfo.TYPE_WEB;
            newInfo.keyCode = app.getKeyCode();
            newInfo.name = app.getIconText();
            newInfo.url = app.getUrl();
            newInfo.iconUrl = app.getIcon();
            newInfo.screenOrder = app.getScreenOrder();
            newInfo.useKiosk = app.isUseKiosk() ? 1 : 0;
            newInfo.intent = app.getIntent();
            appInfos.add(newInfo);
        }

        Collections.sort(appInfos, new AppInfosComparator());

        return appInfos;
    }

    private void getConfiguredApps(Context context, boolean bottom,
                                   Map<String, Application> requiredPackages,
                                   Map<String, Application> requiredLinks) {
        SettingsHelper config = SettingsHelper.getInstance(context);
        if (config.getConfig() != null) {
            List<Application> applications = config.getConfig().getApplications();
            if (applications == null) {
                return;
            }
            for (Application application : applications) {
                if (application.isShowIcon() && !application.isRemove()
                        && (bottom == application.isBottom())) {

                    if (application.getType() == null
                            || application.getType().equals(Application.TYPE_APP)) {
                        requiredPackages.put(application.getPkg(), application);
                    } else if (application.getType().equals(Application.TYPE_WEB)) {
                        requiredLinks.put(application.getUrl(), application);
                    } else if (application.getType().equals(Application.TYPE_INTENT)) {
                        requiredLinks.put(application.getIntent(), application);
                    }
                }
            }
        }
    }

    public class AppInfosComparator implements Comparator<AppInfo> {
        @Override
        public int compare(AppInfo o1, AppInfo o2) {
            if (o1.screenOrder == null) {
                if (o2.screenOrder == null) {
                    return 0;
                }
                return 1;
            }
            if (o2.screenOrder == null) {
                return -1;
            }
            return Integer.compare(o1.screenOrder, o2.screenOrder);
        }
    }
}