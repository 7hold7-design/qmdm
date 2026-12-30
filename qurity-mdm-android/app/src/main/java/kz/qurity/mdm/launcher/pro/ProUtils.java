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

package kz.qurity.mdm.launcher.pro;






import android.app.Activity;
import android.app.ActivityManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.Build;
import android.os.UserManager;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.Application;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.pro.service.CheckForegroundApplicationService;
import kz.qurity.mdm.launcher.ui.LockActivity;
import kz.qurity.mdm.launcher.ui.custom.BlockingBar;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.LocationAccuracyPolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

import java.util.Calendar;
import java.util.HashSet;

/**
 * These functions are available in Pro-version only
 * In a free version, the class contains stubs
 */
public class ProUtils {
    private static final String PREF_KEY_APP_NAME = ".helpers.APP_NAME";
    private static final String PREF_KEY_VENDOR = ".helpers.VENDOR";
    private static final String PRO_PREFERENCES_ID = ".helpers.PRO";

    /**
     * Сколько подряд фиксов подряд отброшено фильтром точности (см. {@link #processLocation}).
     * Нужен, чтобы сообщить о проблеме <b>один раз</b> на серию на уровне {@code WARN}, а не
     * заливать журнал: сообщения уровня VERBOSE не проходят правило логирования (INFO), и раньше
     * «геолокация молча не приходит» не было видно в панели вообще.
     */
    private static int accuracySkipStreak = 0;

    public static boolean isPro() {
        return true;
    }

    /**
     * Требуется ли режим киоска.
     *
     * <p>Базовое значение берётся из конфигурации ({@code kioskMode}), но команда сервера
     * ({@code enableKiosk}/{@code disableKiosk} — действия геозон) имеет <b>приоритет</b>:
     * зона может включать киоск при входе и выключать при выходе, не меняя конфигурацию.
     * Значение переопределения хранит {@link SettingsHelper#getKioskOverride()}:
     * {@code null} — переопределения нет.
     *
     * <p><b>Включение требует основного приложения</b> ({@code mainApp}): киоск запускается
     * именно на нём (или на самом лаунчере). Без него включать нечего — возвращаем {@code false},
     * чтобы не оставить устройство в неработающем режиме.
     */
    public static boolean kioskModeRequired(Context context) {

        //return false;
        SettingsHelper helper = SettingsHelper.getInstance(context);
        ServerConfig config = helper.getConfig();
        if (config == null || !isPro()) {
            return false;
        }

        Boolean override = helper.getKioskOverride();
        if (override != null) {
            if (!override.booleanValue()) {
                return false;
            }
            String mainApp = config.getMainApp();
            return mainApp != null && !mainApp.trim().isEmpty();
        }

        return config.getKioskMode() != null && config.getKioskMode().booleanValue();
    }

    public static void initCrashlytics(Context context) {
        // Stub
    }

    public static void sendExceptionToCrashlytics(Throwable e) {
        // Stub
    }

    // Start the service checking if the foreground app is allowed to the user (by usage statistics)
    public static boolean checkAccessibilityService(Context context) {
        // Stub
        return true;
    }

    // Pro-version
    public static boolean checkUsageStatistics(Context context) {
        // Stub
        return true;
    }

    // Add a transparent view on top of the status bar which prevents user interaction with the status bar
   public static boolean disableStatusBar(Boolean disabled, Context context) {
       // DevicePolicyManager.setStatusBarDisabled добавлен в API 23 (Android 6.0) — до этой
       // версии вызова нет вообще, и статус-бар закрывается только оверлеем
       // (preventStatusBarExpansion). Ранее здесь стоял порог S (API 31), поэтому на
       // Android 6–11 отключение статус-бара молча не выполнялось.
       DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
               Context.DEVICE_POLICY_SERVICE);
       ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
       try {
           devicePolicyManager.setStatusBarDisabled(adminComponentName, disabled);

       } catch (Exception e) {
           e.printStackTrace();
           return false;
       }

       return true;
    }
    public static View preventStatusBarExpansion(Activity activity) {
            WindowManager windowManager = (WindowManager) activity.getApplicationContext().getSystemService(Context.WINDOW_SERVICE);
            WindowManager.LayoutParams layoutParams = new WindowManager.LayoutParams();
            layoutParams.type = Utils.OverlayWindowType();
            //layoutParams.type = 2032;
            layoutParams.gravity = android.view.Gravity.TOP;
            layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                     | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                     | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            layoutParams.width = -1;
            // Высоту берём из системного ресурса; раньше было жёстко 79px, а отладочный
            // Toast печатал пользователю id ресурса (утечка + мусор на экране).
            int identifier = activity.getResources().getIdentifier("status_bar_height", "dimen", "android");
            layoutParams.height = identifier > 0
                    ? activity.getResources().getDimensionPixelSize(identifier) : 79;
            layoutParams.format = -2;
            BlockingBar blockingBar = new BlockingBar(activity);
            try {
                windowManager.addView(blockingBar, layoutParams);
                return blockingBar;
            } catch (Exception e) {
                // Оверлей НЕ добавлен: возврат view ввёл бы вызывающего в заблуждение
                // (он полагал бы, что заглушка на месте). Соседний createKioskUnlockButton
                // в такой же ситуации возвращает null — приводим поведение к одному виду.
                e.printStackTrace();
                return null;
            }

    }

    // Add a transparent view on top of a swipeable area at the right (opens app list on Samsung tablets)
    public static View preventApplicationsList(Activity activity) {
        // Stub
       // return null;
        WindowManager windowManager = (WindowManager) activity.getApplicationContext().getSystemService(Context.WINDOW_SERVICE);
        WindowManager.LayoutParams layoutParams = new WindowManager.LayoutParams();
        layoutParams.type = Utils.OverlayWindowType();
        layoutParams.gravity = android.view.Gravity.RIGHT;
        layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                     | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                     | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        layoutParams.height = -1;
        layoutParams.width = activity.getResources().getDimensionPixelOffset(R.dimen.prevent_applications_list_width);
        layoutParams.format = -2;
        BlockingBar blockingBar = new BlockingBar(activity);
        try {
            windowManager.addView(blockingBar, layoutParams);
            // Оверлей добавлен — вызывающий снимет его через removeBlockingBar.
            return blockingBar;
        } catch (Exception e) {
            // Оверлей не добавлен: возврат view вводил бы в заблуждение (см. preventStatusBarExpansion).
            e.printStackTrace();
            return null;
        }
    }

    public static View createKioskUnlockButton(Activity activity) {
        // Stub
       // return null;
        int dimensionPixelOffset = activity.getResources().getDimensionPixelOffset(R.dimen.exit_overlay_size);
        WindowManager.LayoutParams layoutParams = new WindowManager.LayoutParams(dimensionPixelOffset, dimensionPixelOffset, Utils.OverlayWindowType(),
                     WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                             | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                             | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, -3);
        layoutParams.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        ImageView imageView = new ImageView(activity);
        imageView.setImageResource(R.drawable.ic_vpn_key_transparent_24dp);
        try {
            ((WindowManager) activity.getSystemService(Context.WINDOW_SERVICE)).addView(imageView, layoutParams);
            return imageView;
        } catch (Exception unused) {
            return null;
        }
    }

    public static boolean isKioskAppInstalled(Context context) {
        // Stub
        //return false;
        String mainApp;
        SettingsHelper instance = SettingsHelper.getInstance(context);
        if (instance == null || instance.getConfig() == null || (mainApp = instance.getConfig().getMainApp()) == null || context.getPackageManager().getLaunchIntentForPackage(mainApp) == null) {
            return false;
        }
        return true;
    }

    public static boolean isKioskModeRunning(Context context) {
        // Stub
       // return false;
        if (!Utils.isDeviceOwner(context)) {
            return false;
        }
        ActivityManager activityManager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (activityManager == null) {
            return false;
        }
        // Раньше здесь стояло «== 1» (магическое число). Значение состояния lock task —
        // ActivityManager.LOCK_TASK_MODE_LOCKED; именованная константа читается однозначно
        // и не «сломается» молча при опечатке.
        return activityManager.getLockTaskModeState() == ActivityManager.LOCK_TASK_MODE_LOCKED;
    }

    public static Intent getKioskAppIntent(String kioskApp, Activity activity) {
        // Stub
        if (kioskApp == null || kioskApp.length() == 0) {
            Log.e(Const.LOG_TAG, "Kiosk package not set, kiosk mode disabled");
            return null;
        }
        Intent launchIntentForPackage = activity.getPackageManager().getLaunchIntentForPackage(kioskApp);
        if (launchIntentForPackage != null) {
            return launchIntentForPackage;
        }
        Log.e(Const.LOG_TAG, "No launch intent for package " + kioskApp);
        return null;

    }
    public static String[] getAllowedApps(String kioskApp, Activity activity, boolean enableSettings) {
        HashSet<String> hashSet = new HashSet<>();
        SettingsHelper instance = SettingsHelper.getInstance(activity);
        boolean settingsAlreadyConfigured = false;
        if (instance.getConfig() != null) {
            for (Application next : instance.getConfig().getApplications()) {
                if (!next.isRemove()) {
                    hashSet.add(next.getPkg());
                    if (enableSettings && next.getPkg().equals(Const.SETTINGS_PACKAGE_NAME)) {
                        settingsAlreadyConfigured = true;
                    }
                }
            }
        }
        // Настройки добавляются только когда явно разрешены (аварийный сценарий «Включить Wi-Fi»).
        if (enableSettings && !settingsAlreadyConfigured) {
            hashSet.add(Const.SETTINGS_PACKAGE_NAME);
        }
        // Основное приложение киоска и наш собственный пакет (если kioskApp == наш пакет,
        // HashSet схлопнёт дубликат — это нормальный сценарий «киоск на самом лаунчере»).
        hashSet.add(kioskApp);
        hashSet.add(activity.getPackageName());
        return hashSet.toArray(new String[hashSet.size()]);
    }
    // Start COSU kiosk mode
    public static boolean startCosuKioskMode(String kioskApp, Activity activity, boolean enableSettings) {
        SettingsHelper instance = SettingsHelper.getInstance(activity);
        Intent kioskAppIntent = getKioskAppIntent(kioskApp, activity);
        if (kioskAppIntent == null) {
            return false;
        }
        String[] allowedApps = getAllowedApps(kioskApp, activity, enableSettings);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(activity);
        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) activity.getSystemService(Context.DEVICE_POLICY_SERVICE);
        try {
            if (Build.VERSION.SDK_INT >= 28 && instance.getConfig() != null) {
                try {
                    // Маску считает единая чистая функция (см. {@link #kioskFeatures} /
                    // {@link KioskFeaturePolicy}) — та же логика нужна экрану блокировки,
                    // чтобы корректно восстановить возможности при разблокировке.
                    int features = kioskFeatures(instance.getConfig());
                    Log.i(Const.LOG_TAG, "Kiosk lock task features: " + features);
                    devicePolicyManager.setLockTaskFeatures(adminComponentName, features);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
            if (!isKioskModeRunning(activity)) {
                devicePolicyManager.setLockTaskPackages(adminComponentName, allowedApps);
                try {
                    activity.startLockTask();
                } catch (IllegalArgumentException unused) {
                    // startLockTask() отвергнут (активность не в белом списке / не может войти):
                    // киоск НЕ запущен. Раньше здесь возвращалось true, из-за чего вызывающий
                    // прерывал отрисовку контента и показывал пустой экран. Возвращаем false —
                    // лаунчер должен отрисовать рабочий стол.
                    Log.e(Const.LOG_TAG, "startLockTask rejected (IllegalArgumentException), kiosk not started");
                    return false;
                } catch (Exception e2) {
                    e2.printStackTrace();
                    return false;
                }
            }
            activity.startActivity(kioskAppIntent);
            activity.stopService(new Intent(activity, CheckForegroundApplicationService.class));
            return true;
        } catch (SecurityException unused2) {
            if (kioskApp.equals(activity.getPackageName())) {
                return false;
            }
            kioskAppIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            activity.startActivity(kioskAppIntent);
            return true;
        }
    }

    // Update app list in the kiosk mode
    public static boolean updateKioskAllowedApps(String kioskApp, Activity activity, boolean enableSettings) {
        // Stub
        String[] allowedApps = getAllowedApps(kioskApp, activity, enableSettings);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(activity);
        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) activity.getSystemService(Context.DEVICE_POLICY_SERVICE);
        try {
            devicePolicyManager.setLockTaskPackages(adminComponentName, allowedApps);
            return true;
        } catch (Exception e) {
            // Не Device Owner / политика недоступна: не роняем вызывающий код
            // (ресивер ACTION_KIOSK_MODE обязан быть «неубиваемым»).
            Log.w(Const.LOG_TAG, "Failed to update lock task packages: " + e.getMessage());
            return false;
        }
    }

    /**
     * Выходит из lock task и очищает белый список пакетов.
     *
     * <p>Перегрузка с {@link Context} нужна, когда активной {@code Activity} под рукой нет
     * (выключение киоска командой из {@code PushNotificationProcessor}). Ранее та же логика
     * дублировалась там тремя строками — теперь точка одна.
     */
    public static void unlockKiosk(Context context) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName admin = LegacyUtils.getAdminComponentName(context);
            if (dpm != null && admin != null) {
                dpm.setLockTaskPackages(admin, new String[0]);
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to clear lock task packages: " + e.getMessage());
        }
    }

    public static void unlockKiosk(Activity activity) {
        // Stub
            try {
                activity.stopLockTask();
            } catch (Exception e) {
                e.printStackTrace();
            }
            unlockKiosk((Context) activity);
    }
    /**
     * Маска разрешённых системных возможностей lock task для киоска (Android 9+, API 28).
     *
     * <p>Единый источник истины: используется и запуском киоска
     * ({@link #startCosuKioskMode}), и экраном блокировки — чтобы после снятия
     * блокировки вернуть ровно те возможности, которые заданы конфигурацией.
     * Раньше логика была продублирована внутри {@code startCosuKioskMode}; при
     * расхождении копий экран блокировки «возвращал» бы пользователю не те настройки.
     *
     * <p>Семантика: начинаем с «всё выключено» ({@code LOCK_TASK_FEATURE_NONE}) и
     * включаем только разрешённое. Поле {@code kioskLockButtons} — ОБРАТНОЕ:
     * {@code true} означает «заблокировать кнопку питания», поэтому
     * {@code GLOBAL_ACTIONS} (диалог питания) в этом случае НЕ разрешается.
     */
    public static int kioskFeatures(ServerConfig cfg) {
        if (cfg == null) {
            return KioskFeaturePolicy.FEATURE_NONE;
        }
        return KioskFeaturePolicy.features(
                isTrue(cfg.getKioskHome()),
                isTrue(cfg.getKioskRecents()),
                isTrue(cfg.getKioskNotifications()),
                isTrue(cfg.getKioskSystemInfo()),
                isTrue(cfg.getKioskKeyguard()),
                // ОБРАТНАЯ семантика: kioskLockButtons == true → «заблокировать питание».
                isTrue(cfg.getKioskLockButtons()));
    }

    /** null-safe чтение Boolean-поля конфигурации (недоверенный JSON). */
    private static boolean isTrue(Boolean value) {
        return value != null && value;
    }

    /**
     * Гарантирует, что наш пакет входит в белый список lock task, НЕ удаляя оттуда
     * другие приложения (например, основное приложение киоска).
     *
     * <p>Нужно экрану блокировки: он должен уметь войти в lock task даже если киоск
     * ещё ни разу не запускался и {@code setLockTaskPackages} не вызывался.
     *
     * @return {@code true}, если список удалось обновить.
     */
    public static boolean ensureOwnPackageInLockTask(Activity activity) {
        DevicePolicyManager dpm = (DevicePolicyManager) activity.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = LegacyUtils.getAdminComponentName(activity);
        if (dpm == null || admin == null) {
            return false;
        }
        try {
            HashSet<String> packages = new HashSet<String>();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // getLockTaskPackages() появился только в API 26.
                String[] current = dpm.getLockTaskPackages(admin);
                if (current != null) {
                    for (String pkg : current) {
                        if (pkg != null && pkg.length() > 0) {
                            packages.add(pkg);
                        }
                    }
                }
            } else {
                // Ниже API 26 список получить нельзя — восстанавливаем его из конфигурации
                // так же, как это делает запуск киоска.
                SettingsHelper helper = SettingsHelper.getInstance(activity);
                ServerConfig cfg = helper != null ? helper.getConfig() : null;
                if (cfg != null) {
                    String[] allowed = getAllowedApps(cfg.getMainApp(), activity, false);
                    for (String pkg : allowed) {
                        if (pkg != null && pkg.length() > 0) {
                            packages.add(pkg);
                        }
                    }
                }
            }
            packages.add(activity.getPackageName());
            dpm.setLockTaskPackages(admin, packages.toArray(new String[packages.size()]));
            return true;
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to ensure lock task packages: " + e.getMessage());
            return false;
        }
    }

    /** Снимает оверлей-заглушку, добавленный {@link #preventStatusBarExpansion} / {@link #preventApplicationsList}. */
    public static void removeBlockingBar(Activity activity, View view) {
        if (activity == null || view == null) {
            return;
        }
        try {
            WindowManager windowManager =
                    (WindowManager) activity.getApplicationContext().getSystemService(Context.WINDOW_SERVICE);
            boolean attached = view.isAttachedToWindow();
            if (windowManager != null && attached) {
                windowManager.removeView(view);
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to remove blocking bar: " + e.getMessage());
        }
    }

    /**
     * Само-восстановление фазы 2 экрана блокировки.
     *
     * <p>Экран блокировки включает общесистемное ограничение {@code DISALLOW_CREATE_WINDOWS}
     * и снимает его при разблокировке. Если процесс приложения погибнет, пока блокировка
     * показана, снять ограничение будет некому: оно «залипнет» и сломает всплывающие окна
     * всем приложениям до перезагрузки. Поэтому при каждом старте лаунчера ограничение
     * снимается — кроме случая, когда оно задано политикой администратора
     * ({@code configurations.restrictions}).
     */
    public static void clearTransientWindowRestriction(Context context) {
        if (!Utils.isDeviceOwner(context)) {
            return;
        }
        SettingsHelper helper = SettingsHelper.getInstance(context);
        ServerConfig cfg = helper != null ? helper.getConfig() : null;
        if (LockScreenPolicy.isRestrictionRequired(
                cfg != null ? cfg.getRestrictions() : null, UserManager.DISALLOW_CREATE_WINDOWS)) {
            // Ограничение требуется политикой администратора — не трогаем.
            return;
        }
        try {
            DevicePolicyManager dpm =
                    (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName admin = LegacyUtils.getAdminComponentName(context);
            if (dpm != null && admin != null) {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_CREATE_WINDOWS);
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to clear transient window restriction: " + e.getMessage());
        }
    }

    private static SharedPreferences getProPreferences(Context context) {
        String packageName = context.getPackageName();
        // Direct Boot: Pro-настройки (имя приложения) должны быть доступны сразу после загрузки,
        // в т.ч. из MqttService (foreground-уведомление формируется в locked-режиме).
        Context store = kz.qurity.mdm.launcher.util.StorageHelper.storageContext(context);
        return store.getSharedPreferences(packageName + PRO_PREFERENCES_ID, 0);
    }
    public static void processConfig(Context context, ServerConfig config) {
        // Stub
            SharedPreferences.Editor edit = getProPreferences(context).edit();
            if (config.getAppName() != null) {
                edit.putString(PREF_KEY_APP_NAME, config.getAppName());
            }
            if (config.getVendor() != null) {
                edit.putString(PREF_KEY_VENDOR, config.getVendor());
            }
            edit.apply();
    }

    public static void processLocation(Context context, Location location, String provider) {
        // Stub
        String appPreference;
        SettingsHelper instance = SettingsHelper.getInstance(context);
        if (instance.getConfig() != null && (appPreference = instance.getAppPreference(context.getPackageName(), "location_update_time")) != null) {
            // Фильтр точности (панель «Настройки → Геолокация и трек» → maxLocationAccuracyM):
            // грубые сетевые фиксы (сотни метров) не ставим в очередь — они дают «телепорты»
            // на карте и ложные пересечения границ геозон. 0 — фильтр отключён (как раньше).
            Integer maxAccuracy = instance.getConfig().getMaxLocationAccuracyM();
            int maxAccuracyM = maxAccuracy == null ? 0 : maxAccuracy;
            if (location != null && !LocationAccuracyPolicy.isAcceptable(location.getAccuracy(), maxAccuracyM)) {
                // Первое отбрасывание в серии — WARN: иначе «геолокация молча не приходит» вообще
                // не видно в панели (правило логирования лаунчера — INFO, а прежнее сообщение было
                // VERBOSE). Последующие — VERBOSE, чтобы не заливать журнал.
                if (accuracySkipStreak == 0) {
                    RemoteLogger.log(context, Const.LOG_WARN,
                            "Location fixes dropped: accuracy " + location.getAccuracy()
                                    + " m > threshold " + maxAccuracyM + " m - no points are sent");
                } else {
                    RemoteLogger.log(context, Const.LOG_VERBOSE,
                            "Location skipped: accuracy " + location.getAccuracy() + " m > " + maxAccuracyM + " m");
                }
                if (accuracySkipStreak < Integer.MAX_VALUE) {
                    accuracySkipStreak++;
                }
                return;
            }
            if (accuracySkipStreak > 0) {
                // Фиксы снова проходят фильтр — сообщаем один раз, чтобы серия была закрыта в логе.
                RemoteLogger.log(context, Const.LOG_INFO,
                        "Location fixes accepted again (accuracy within threshold " + maxAccuracyM + " m)");
                accuracySkipStreak = 0;
            }
            int i = 0;
            try {
                i = Integer.parseInt(appPreference);
            } catch (NumberFormatException unused) {
            }
            LocationSender.getInstance().processLocation(context, location, provider, i);
        }
    }

    public static String getAppName(Context context) {
      //  return context.getString(R.string.app_name);
        return getProPreferences(context).getString(PREF_KEY_APP_NAME, context.getString(R.string.app_name));
    }

    public static String getCopyright(Context context) {
        return "(c) " + Calendar.getInstance().get(Calendar.YEAR) + " " + context.getString(R.string.vendor);
    }



    /**
     * Показывает экран блокировки из контекста, где {@code MainActivity} может быть не активна
     * (например, при смене SIM-карты).
     *
     * <p>Текст берётся из общего источника {@link LockActivity#buildLockMessage(Context)},
     * чтобы причина блокировки ({@code devices.lock_message} / {@code configurations.lock_message})
     * отображалась одинаково во всех точках входа.
     */
    public void LockScreen (Context context){
        Intent intent2 = new Intent(context.getApplicationContext(), LockActivity.class);
        intent2.putExtra("txtMessageVisible","0");
        intent2.putExtra(LockActivity.EXTRA_MESSAGE, LockActivity.buildLockMessage(context));
        // Причина = SIM: экран закроется автоматически, когда вернётся разрешённая SIM
        // (кнопки UNLOCK на экране блокировки больше нет).
        intent2.putExtra(LockActivity.EXTRA_LOCK_REASON, LockActivity.LOCK_REASON_SIM);
        intent2.putExtra("imgLogoSupervisorVisible","0");
        intent2.putExtra("txtTitleSupervisorVisible","0");
        intent2.putExtra("txtNameSupervisorVisible","0");
        intent2.putExtra("btnUnlockVisible","4");
        intent2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent2);
    }
}
