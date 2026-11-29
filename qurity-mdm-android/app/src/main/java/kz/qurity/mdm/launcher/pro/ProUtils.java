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





import android.annotation.TargetApi;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.location.GpsSatellite;
import android.location.GpsStatus;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.UserManager;
import android.telephony.data.ApnSetting;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.Application;
import kz.qurity.mdm.launcher.json.DetailedInfo;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.pro.service.CheckForegroundApplicationService;
import kz.qurity.mdm.launcher.ui.LockActivity;
import kz.qurity.mdm.launcher.ui.custom.BlockingBar;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.Utils;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Iterator;

/**
 * These functions are available in Pro-version only
 * In a free version, the class contains stubs
 */
public class ProUtils {
    private static final String PREF_KEY_APP_NAME = ".helpers.APP_NAME";
    private static final String PREF_KEY_VENDOR = ".helpers.VENDOR";
    private static final String PRO_PREFERENCES_ID = ".helpers.PRO";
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
       if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {

           DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                   Context.DEVICE_POLICY_SERVICE);
           ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
           try {
               devicePolicyManager.setStatusBarDisabled(adminComponentName, disabled);

           } catch (Exception e) {
               e.printStackTrace();
               return false;
           }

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
                // Всегда возвращаем view: вызывающий код снимает его сам
                // (removeBlockingBar), поэтому «null при успехе» было ошибкой.
                return blockingBar;
            } catch (Exception e) {
                e.printStackTrace();
                return blockingBar;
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
            // Всегда возвращаем view — вызывающий снимает его через removeBlockingBar.
            return blockingBar;
        } catch (Exception e) {
            e.printStackTrace();
            return blockingBar;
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
        ActivityManager activityManager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (!Utils.isDeviceOwner(context)) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= 23) {
            return activityManager.getLockTaskModeState() == 1;
        }
        if (Build.VERSION.SDK_INT >= 21) {
            return activityManager.isInLockTaskMode();
        }
        return false;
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
    public static String[] getAllowedApps(String str, Activity activity, boolean z) {
        HashSet hashSet = new HashSet();
        SettingsHelper instance = SettingsHelper.getInstance(activity);
        boolean z2 = false;
        if (instance.getConfig() != null) {
            for (Application next : instance.getConfig().getApplications()) {
                if (!next.isRemove()) {
                    hashSet.add(next.getPkg());
                    if (z && next.getPkg().equals(Const.SETTINGS_PACKAGE_NAME)) {
                        z2 = true;
                    }
                }
            }
        }
        if (z && !z2) {
            hashSet.add(Const.SETTINGS_PACKAGE_NAME);
        }
        hashSet.add(str);
        hashSet.add(activity.getPackageName());
        return (String[]) hashSet.toArray(new String[hashSet.size()]);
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
                    // LOCK_TASK_FEATURES: маска РАЗРЕШЁННЫХ возможностей (Android 9+).
                    // Константы DevicePolicyManager:
                    //   LOCK_TASK_FEATURE_NONE          = 0
                    //   LOCK_TASK_FEATURE_SYSTEM_INFO   = 1
                    //   LOCK_TASK_FEATURE_NOTIFICATIONS = 2
                    //   LOCK_TASK_FEATURE_HOME          = 4
                    //   LOCK_TASK_FEATURE_OVERVIEW      = 8   (кнопка «Недавние»)
                    //   LOCK_TASK_FEATURE_GLOBAL_ACTIONS= 16  (диалог питания)
                    //   LOCK_TASK_FEATURE_KEYGUARD      = 32
                    //
                    // Логика: начинаем с «все выключено», затем включаем только разрешённое.
                    // Раньше здесь использовалось значение 16 (GLOBAL_ACTIONS) как «база», а для
                    // Recents применялось `8|4` — это принудительно включало и кнопку Home,
                    // из-за чего кнопка «Недавние» оставалась доступной.
                    // Маску считает единая чистая функция (см. kioskFeatures): та же логика
                    // нужна экрану блокировки, чтобы корректно восстановить возможности.
                    int features = kioskFeatures(instance.getConfig());
                    Log.i(Const.LOG_TAG, "Kiosk lock task features: " + features);
                    devicePolicyManager.setLockTaskFeatures(adminComponentName, features);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
            if (Build.VERSION.SDK_INT >= 21 && !isKioskModeRunning(activity)) {
                devicePolicyManager.setLockTaskPackages(adminComponentName, allowedApps);
                try {
                    activity.startLockTask();
                } catch (IllegalArgumentException unused) {
                    Intent intent = new Intent("android.intent.action.MAIN");
                    intent.addCategory("android.intent.category.HOME");
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    activity.startActivity(intent);
                    return true;
                } catch (Exception e2) {
                    e2.printStackTrace();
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
    public static void updateKioskAllowedApps(String kioskApp, Activity activity, boolean enableSettings) {
        // Stub
        String[] allowedApps = getAllowedApps(kioskApp, activity, enableSettings);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(activity);
        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) activity.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (Build.VERSION.SDK_INT >= 21) {
            devicePolicyManager.setLockTaskPackages(adminComponentName, allowedApps);
        }
    }
    public static void unlockKiosk(Activity activity) {
        // Stub
            try {
                if (Build.VERSION.SDK_INT >= 21) {
                    activity.stopLockTask();
                    if (Build.VERSION.SDK_INT >= 23) {
                        ((DevicePolicyManager) activity.getSystemService(Context.DEVICE_POLICY_SERVICE)).setLockTaskPackages(LegacyUtils.getAdminComponentName(activity), new String[0]);
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return false;
        }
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
            boolean attached = Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT
                    ? view.isAttachedToWindow()
                    : view.getParent() != null;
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
    @TargetApi(Build.VERSION_CODES.M)
    public static void clearTransientWindowRestriction(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !Utils.isDeviceOwner(context)) {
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
    public static void AddAPN_old(Context context){
        //first we have to create a new row in APN table
        int id = -1;
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        final Uri PREFERRED_APN_URI = Uri.parse("content://telephony/carriers/preferapn");
        final Uri APN_TABLE_URI = Uri.parse("content://telephony/carriers");
//create value, you can define any other APN properties in the same way
        values.put("name", "Qrity");
        values.put("apn", "qmt");
        values.put("type", "default");
        // values.put("sim_slot", "1");
        values.put("mcc", "401");
        values.put("mnc", "77");
        values.put("numeric", "40177");
        Cursor c = null;
        try
        {
            //insert new row to APN table
            Uri newRow = resolver.insert(APN_TABLE_URI, values);
            if(newRow != null)
            {
                c = resolver.query(newRow, null, null, null, null);
                //obtain the APN id
                int index = c.getColumnIndex("_id");
                c.moveToFirst();
                id = c.getShort(index);
            }
        }
        catch(Exception e)
        {
        }

//now after we created a new APN in APN table
//and APN's ID stored in id variable (or -1 if any troubles was happaned)
//we can define a new APN as default
        if (id > -1) {
            //See /etc/apns-conf.xml. The TelephonyProvider uses this file to provide
            //content://telephony/carriers/preferapn URI mapping
            values.put("apn_id", id);
            resolver.update(PREFERRED_APN_URI, values, null, null);
            c = resolver.query(PREFERRED_APN_URI, new String[] { "name", "apn" }, "_id=" + id, null,
                    null);
            if (c != null)
                c.close();
        }
        //////////////////*****************
        c = resolver.query(APN_TABLE_URI, new String[] { "_id" },
                "name= ? and apn = ? and mcc = ? and mnc = ?", new String[] { "Qrity", "qmt", "401", "77" }, null);
        int index = c.getColumnIndex("_id");
        c.moveToFirst();
        id = c.getShort(index);
        String mess = String.valueOf(id);
        if (c != null){
            c = resolver.query(PREFERRED_APN_URI, new String[] { "_id" },
                    "name= ? and apn = ? and mcc = ? and mnc = ?", new String[] { "Qrity", "qmt", "401", "77" }, null);
            if (c != null){
                values.put("apn_id", id);
                resolver.update(PREFERRED_APN_URI, values, null, null);
            }
        }
    }
    public static void AddAPN(Context context, boolean enabled) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ApnSetting apn = null;
            try {

                apn = new ApnSetting.Builder()
                        .setApnTypeBitmask(ApnSetting.TYPE_DEFAULT)
                        //.setApnTypeBitmask(ApnSetting.TYPE_ENTERPRISE)
                        .setApnName("qmt2")
                        .setEntryName("Qrity1")
                        .setOperatorNumeric("40103")
                        .setCarrierEnabled(true)
                        .build();

            } catch (NoClassDefFoundError error) {
                error.printStackTrace();
            }
            DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                    Context.DEVICE_POLICY_SERVICE);
            ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
            devicePolicyManager.addOverrideApn(adminComponentName, apn);
          //  devicePolicyManager.removeOverrideApn(adminComponentName,5625);
            devicePolicyManager.setOverrideApnsEnabled(adminComponentName, enabled);
            // Toast.makeText(context, "APN Create", Toast.LENGTH_LONG).show();
            }
    }
public static void GPS1(Context context){
    LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
    try {


        Location location;

        Location location1;
        //location1 = (Location) lm.getGpsStatus(null);
        location = lm.getLastKnownLocation("gps");
        GpsStatus gpsStatus = lm.getGpsStatus(null);
        String status =gpsStatus.toString();
        if(gpsStatus != null) {
            Iterable<GpsSatellite>satellites = gpsStatus.getSatellites();
            Iterator<GpsSatellite> sat = satellites.iterator();
            String lSatellites = null;
            int i = 0;
            while (sat.hasNext()) {
                GpsSatellite satellite = sat.next();
                lSatellites = "Satellite" + (i++) + ": "
                        + satellite.getPrn() + ","
                        + satellite.usedInFix() + ","
                        + satellite.getSnr() + ","
                        + satellite.getAzimuth() + ","
                        + satellite.getElevation()+ "\n\n";
                Log.i(Const.LOG_TAG, "SATELLITE " + lSatellites);
               // Log.d("SATELLITE",lSatellites);
            }
            Toast.makeText(context, "SATELLITE "+lSatellites ,Toast.LENGTH_SHORT).show();
            Log.i(Const.LOG_TAG, "SATELLITE " + lSatellites);
        }
        double latitude = location.getLatitude();
        double altitude =location.getAltitude();
        double bearing = location.getBearing();
        double longitude = location.getLongitude();

        double speed = location.getSpeed(); //spedd in meter/minute
        speed = (speed * 3600) / 1000;


      //  Toast.makeText(context, "Status "+status+"Current speed:" + location.getSpeed()+ " latitude"+ latitude+ " altitude"+ altitude+" bearing"+ bearing+" lohgtitude"+ longitude ,Toast.LENGTH_SHORT).show();
    }catch (Exception unused) {
    }
}
//////////////////////

///////////////////////

}
