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

package kz.qurity.mdm.launcher.util;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.admin.DevicePolicyManager;
import android.app.admin.SystemUpdatePolicy;
import android.bluetooth.BluetoothAdapter;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.ProxyInfo;
import android.os.Build;
import android.os.UserManager;
import android.provider.Settings;
import android.util.Log;
import android.view.WindowManager;

import androidx.annotation.Nullable;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.json.Action;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.ui.MainActivity;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import android.os.Handler;
import android.os.Looper;

import kz.qurity.mdm.launcher.pro.service.CheckForegroundAppAccessibilityService;

public class Utils {
    private static final String LAUNCHER_ALIAS_CLASS = "kz.qurity.mdm.launcher.ui.LauncherAlias";
    private static final long HOME_PRESS_DELAY_MS = 600L;

    public static boolean isDeviceOwner(Context context) {
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        // minSdk = 24 (Android 7): DevicePolicyManager.isDeviceOwnerApp доступен всегда.
        return dpm != null && dpm.isDeviceOwnerApp(context.getPackageName());
    }

    // In the open source variant, there are no flavors, so by default it's "opensource"
    public static String getLauncherVariant() {
      //  return BuildConfig.FLAVOR == null || BuildConfig.FLAVOR.equals("") ? "opensource" : BuildConfig.FLAVOR;
        return "master";
    }

    // Automatically get dangerous permissions
    // Notice: default (null) app permission strategy is "Grant all"
    public static boolean autoGrantRequestedPermissions(Context context, String packageName,
                                                        @Nullable String appPermissionStrategy,
                                                        boolean forceSdCardPermissions) {
        int locationPermissionState = DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED;
        int otherPermissionsState = DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED;

        // Determine the app permission strategy
        if (ServerConfig.APP_PERMISSIONS_ASK_LOCATION.equals(appPermissionStrategy)) {
            locationPermissionState = DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT;
        } else if (ServerConfig.APP_PERMISSIONS_DENY_LOCATION.equals(appPermissionStrategy)) {
            locationPermissionState = DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED;
        } else if (ServerConfig.APP_PERMISSIONS_ASK_ALL.equals(appPermissionStrategy)) {
            locationPermissionState = DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT;
            if (!packageName.equals(context.getPackageName())) {
                otherPermissionsState = DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT;
            }
        }

        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                Context.DEVICE_POLICY_SERVICE);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);

        try {
            List<String> permissions = getRuntimePermissions(context.getPackageManager(), packageName);

            // Some devices do not include SD card permissions in the list of runtime permissions
            // So the files could not be read or written.
            // Here we add SD card permissions manually (device owner can grant them!)
            // This is done for the Qurity MDM launcher only
            if (forceSdCardPermissions) {
                boolean hasReadExtStorage = false;
                boolean hasWriteExtStorage = false;
                for (String s : permissions) {
                    if (s.equals(Manifest.permission.READ_EXTERNAL_STORAGE)) {
                        hasReadExtStorage = true;
                    }
                    if (s.equals(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                        hasWriteExtStorage = true;
                    }
                }
                if (!hasReadExtStorage) {
                    permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE);
                }
                if (!hasWriteExtStorage) {
                    permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
                }
            }

            for (String permission : permissions) {
                int permissionState = isLocationPermission(permission) ? locationPermissionState : otherPermissionsState;
                if (devicePolicyManager.getPermissionGrantState(adminComponentName,
                        packageName, permission) != permissionState) {
                    boolean success = devicePolicyManager.setPermissionGrantState(adminComponentName,
                            packageName, permission, permissionState);
                    if (!success) {
                        return false;
                    }
                }
            }
        } catch (NoSuchMethodError e) {
            // This exception is raised on Android 5.1
            e.printStackTrace();
            return false;
        } catch (/* SecurityException */ Exception e) {
            // No active admin ComponentInfo (not sure why could that happen)
            e.printStackTrace();
            return false;
        }
        Log.i(Const.LOG_TAG, "Permissions automatically granted");
        return true;
    }

    public static boolean isLocationPermission(String permission) {
        return Manifest.permission.ACCESS_COARSE_LOCATION.equals(permission) ||
               Manifest.permission.ACCESS_FINE_LOCATION.equals(permission) ||
               Manifest.permission.ACCESS_BACKGROUND_LOCATION.equals(permission);
    }

    private static List<String> getRuntimePermissions(PackageManager packageManager, String packageName) {
        List<String> permissions = new ArrayList<>();
        PackageInfo packageInfo;
        try {
            packageInfo =
                    packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS);
        } catch (PackageManager.NameNotFoundException e) {
            return permissions;
        }

        boolean manageStorage = false;
        if (packageInfo != null && packageInfo.requestedPermissions != null) {
            for (String requestedPerm : packageInfo.requestedPermissions) {
                if (requestedPerm.equals(Manifest.permission.MANAGE_EXTERNAL_STORAGE)) {
                    manageStorage = true;
                }
                if (isRuntimePermission(packageManager, requestedPerm)) {
                    permissions.add(requestedPerm);
                }
            }
            // There's a bug in Android 11+: MANAGE_EXTERNAL_STORAGE can't be automatically granted
            // but if Qurity MDM is granting WRITE_EXTERNAL_STORAGE, then the app can't request
            // MANAGE_EXTERNAL_STORAGE, it's locked!
            // So the workaround is do not request WRITE_EXTERNAL_STORAGE in this case
            if (manageStorage) {
                permissions.removeIf(s -> (s.equals(Manifest.permission.WRITE_EXTERNAL_STORAGE) ||
                        s.equals(Manifest.permission.READ_EXTERNAL_STORAGE)));
            }
        }
        return permissions;
    }

    private static boolean isRuntimePermission(PackageManager packageManager, String permission) {
        try {
            PermissionInfo pInfo = packageManager.getPermissionInfo(permission, 0);
            if (pInfo != null) {
                if ((pInfo.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE)
                        == PermissionInfo.PROTECTION_DANGEROUS) {
                    return true;
                }
            }
        } catch (PackageManager.NameNotFoundException e) {
        }
        return false;
    }

    public static int OverlayWindowType() {
        // https://stackoverflow.com/questions/45867533/system-alert-window-permission-on-api-26-not-working-as-expected-permission-den
        if (  Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ) {
            return WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            return WindowManager.LayoutParams.TYPE_SYSTEM_ERROR;
        }
    }

    public static boolean isLightColor(int color) {
        final int THRESHOLD = 0xA0;
        int red = Color.red(color);
        int green = Color.green(color);
        int blue = Color.blue(color);
        return red >= THRESHOLD && green >= THRESHOLD && blue >= THRESHOLD;
    }

    public static void setSystemUpdatePolicy(Context context, int systemUpdateType, String scheduledFrom, String scheduledTo) {
        DevicePolicyManager devicePolicyManager = (DevicePolicyManager)context.getSystemService(
                Context.DEVICE_POLICY_SERVICE);
        ComponentName deviceAdmin = LegacyUtils.getAdminComponentName(context);

        SystemUpdatePolicy currentPolicy = null;
        try {
            currentPolicy = devicePolicyManager.getSystemUpdatePolicy();
        } catch (NoSuchMethodError e) {
            // This exception is raised on Android 5.1
            Log.e(Const.LOG_TAG, "Failed to set system update policy: " + e.getMessage());
            return;
        }
        if (currentPolicy != null) {
            // Check if policy type shouldn't be changed
            if (systemUpdateType == ServerConfig.SYSTEM_UPDATE_INSTANT && currentPolicy.getPolicyType() == SystemUpdatePolicy.TYPE_INSTALL_AUTOMATIC ||
                systemUpdateType == ServerConfig.SYSTEM_UPDATE_MANUAL && currentPolicy.getPolicyType() == SystemUpdatePolicy.TYPE_POSTPONE) {
                return;
            }
        } else if (systemUpdateType == ServerConfig.SYSTEM_UPDATE_DEFAULT) {
            // Политики нет и снимать нечего — лишний вызов в system_server не нужен.
            return;
        }
        SystemUpdatePolicy newPolicy = null;
        switch (systemUpdateType) {
            case ServerConfig.SYSTEM_UPDATE_DEFAULT:
                // «По умолчанию» = снять ранее заданную политику: null очищает её на устройстве
                // (раньше вызов вовсе пропускался, и прежняя политика оставалась действовать).
                newPolicy = null;
                break;
            case ServerConfig.SYSTEM_UPDATE_INSTANT:
                newPolicy = SystemUpdatePolicy.createAutomaticInstallPolicy();
                break;
            case ServerConfig.SYSTEM_UPDATE_SCHEDULE:
                // Here we use update window times
                if (scheduledFrom != null && scheduledTo != null) {
                    int windowStart = getMinutesFromString(scheduledFrom);
                    int windowEnd = getMinutesFromString(scheduledTo);
                    if (windowStart == -1) {
                        Log.e(Const.LOG_TAG, "Ignoring scheduled system update policy: wrong start time: " + scheduledFrom);
                        return;
                    }
                    if (windowEnd == -1) {
                        Log.e(Const.LOG_TAG, "Ignoring scheduled system update policy: wrong end time: " + scheduledFrom);
                        return;
                    }
                    newPolicy = SystemUpdatePolicy.createWindowedInstallPolicy(windowStart, windowEnd);
                } else {
                    Log.e(Const.LOG_TAG, "Ignoring scheduled system update policy: update window is not set on server");
                    return;
                }
                break;
            case ServerConfig.SYSTEM_UPDATE_MANUAL:
                newPolicy = SystemUpdatePolicy.createPostponeInstallPolicy();
                break;
        }
        try {
            devicePolicyManager.setSystemUpdatePolicy(deviceAdmin, newPolicy);
        } catch (Exception e) {
            Log.e(Const.LOG_TAG, "Failed to set system update policy: " + e.getMessage());
        }
    }

    private static int getMinutesFromString(String s) {
        try {
            // s has a fixed format: hh:mm with heading zeroes
            String hours = s.substring(0, 2);
            String minutes = s.substring(3, 5);
            int h = Integer.parseInt(hours);
            int m = Integer.parseInt(minutes);
            return h * 60 + m;
        } catch (Exception e) {
            return -1;
        }
    }

    public static boolean canInstallPackages(Context context) {
        if (BuildConfig.SYSTEM_PRIVILEGES) {
            return true;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            // Global setting works for Android 7 and below
            try {
                return Settings.Secure.getInt(context.getContentResolver(), Settings.Secure.INSTALL_NON_MARKET_APPS) == 1;
            } catch (Settings.SettingNotFoundException e) {
                return true;
            }
        } else {
            return context.getPackageManager().canRequestPackageInstalls();
        }
    }

    public static boolean canDrawOverlays(Context context) {
        return Settings.canDrawOverlays(context);
    }

    public static boolean checkAdminMode(Context context) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
            boolean isAdminActive = dpm.isAdminActive(adminComponentName);
//            RemoteLogger.log(context, Const.LOG_DEBUG, "Admin component active: " + isAdminActive);
            return isAdminActive;
        } catch (Exception e) {
//            RemoteLogger.log(context, Const.LOG_WARN, "Failed to get device administrator status: " + e.getMessage());
            return true;
        }
    }

    public static boolean factoryReset(Context context) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            dpm.wipeData(0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean reboot(Context context) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
            dpm.reboot(adminComponentName);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String getDataToken(Context context) {
        // Direct Boot: токен живёт в device-protected storage, чтобы быть доступным
        // при любом варианте запуска (в т.ч. до разблокировки).
        android.content.SharedPreferences prefs = kz.qurity.mdm.launcher.util.StorageHelper
                .storageContext(context).getSharedPreferences(Const.PREFERENCES, Context.MODE_PRIVATE);
        String token = prefs.getString(Const.PREFERENCES_DATA_TOKEN, null);
        if (token == null) {
            token = java.util.UUID.randomUUID().toString();
            prefs.edit()
                    .putString(Const.PREFERENCES_DATA_TOKEN, token)
                    .commit();
        }
        return token;
    }

    /**
     * Выдан ли reset-токен в рамках текущего процесса.
     *
     * <p><b>Зачем нужен флаг.</b> В AOSP {@code DevicePolicyManagerService#addEscrowToken()}
     * перед созданием нового токена <b>удаляет текущий</b>:
     * <pre>
     * private long addEscrowToken(byte[] token, long currentPasswordTokenHandle, int userId) {
     *     resetEscrowToken(currentPasswordTokenHandle, userId);   // удаляет старый
     *     return ...addEscrowToken(token, userId, null);           // создаёт новый (неактивный)
     * }
     * </pre>
     * Поэтому повторный вызов {@link DevicePolicyManager#setResetPasswordToken} уже ПОСЛЕ того,
     * как пользователь ввёл пароль и токен стал активным, уничтожает активацию — сброс пароля
     * снова начинает отвечать «reset token is not active».
     *
     * <p>Флаг сбрасывается при старте процесса: неактивные токены живут только в памяти и
     * теряются при перезагрузке, поэтому после старта токен нужно выдать заново.
     */
    private static volatile boolean resetTokenIssued = false;

    /**
     * Готовит reset-токен, которым затем снимается экранный пароль (см. {@link #passwordReset}).
     *
     * <p><b>Порядок (важно для Direct Boot):</b> токен нужно выдать <i>до</i> первой
     * разблокировки пользователя: он создаётся «ожидающим» и активируется системой в момент,
     * когда пользователь вводит текущий пароль. После активации токен сохраняется в
     * device-encrypted хранилище и работает даже при заблокированном устройстве.
     *
     * <p>Метод идемпотентен и безопасен для повторных вызовов (в т.ч. из
     * {@code MainActivity.onCreate} после {@code recreate()}): уже активный или уже выданный
     * в этом процессе токен повторно не выдаётся.
     */
    public static void initPasswordReset(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);

            // 1) Токен уже активен — НЕ трогаем его.
            //    setResetPasswordToken() удалил бы активированный токен и создал новый
            //    (неактивный), из-за чего сброс пароля переставал работать.
            if (dpm.isResetPasswordTokenActive(adminComponentName)) {
                resetTokenIssued = true;
                return;
            }

            // 2) В этом процессе токен уже выдавался (и, возможно, ждёт активации после
            //    ввода пароля). Повторная выдача уничтожила бы ожидающий токен — пропускаем.
            if (resetTokenIssued) {
                return;
            }

            // 3) Выдаём токен: создаётся «ожидающим», активируется после ввода текущего пароля.
            String token = getDataToken(context);
            if (dpm.setResetPasswordToken(adminComponentName, token.getBytes())) {
                resetTokenIssued = true;
                if (!dpm.isResetPasswordTokenActive(adminComponentName)) {
                    RemoteLogger.log(context, Const.LOG_INFO,
                            "Password reset token issued; it becomes active after the user enters the current password once");
                }
            } else {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Failed to setup password reset token, password reset requests will fail");
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN, "Failed to init password reset: " + e.getMessage());
        }
    }

    public static boolean passwordReset(Context context, String password) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
                boolean tokenActive = dpm.isResetPasswordTokenActive(adminComponentName);
                if (!tokenActive) {
                    return false;
                }
                return dpm.resetPasswordWithToken(adminComponentName, password, getDataToken(context).getBytes(), 0);
            } else {
                return dpm.resetPassword(password, 0);
            }
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isMobileDataEnabled(Context context) {
        ConnectivityManager cm = (ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
        // A hack: use private API
        // https://stackoverflow.com/questions/12686899/test-if-background-data-and-packet-data-is-enabled-or-not?rq=1
        try {
            Class clazz = Class.forName(cm.getClass().getName());
            Method method = clazz.getDeclaredMethod("getMobileDataEnabled");
            method.setAccessible(true); // Make the method callable
            // get the setting for "mobile data"
            return (Boolean) method.invoke(cm);
        } catch (Exception e) {
            // Let it will be true by default
            return true;
        }

    }

    public static boolean isPackageInstalled(Context context, String targetPackage){
        PackageManager pm = context.getPackageManager();
        try {
            PackageInfo info = pm.getPackageInfo(targetPackage,PackageManager.GET_META_DATA);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
        return true;
    }

    public static boolean isMiui(Context context) {
        return isPackageInstalled(context, "com.miui.home") ||
                isPackageInstalled(context, "com.miui.securitycenter");
    }

    /**
     * Применяет политику «запрет безопасного режима» ({@code no_safe_boot} из каталога
     * ограничений, V42).
     *
     * <p>Раньше ограничение накладывалось <b>безусловно</b> при каждом старте лаунчера и не
     * учитывалось в трекинге применённых ограничений ({@code ConfigUpdater}). Поэтому при
     * переходе на управляемое значение недостаточно просто перестать его накладывать: на уже
     * развёрнутых устройствах ограничение «залипло» бы до сброса. Здесь при {@code lock=false}
     * оно явно <b>снимается</b>. Вызывается из {@code ConfigUpdater.updatePolicies()}.
     */
    public static void applySafeBootPolicy(boolean lock, Context context) {
        if (!isDeviceOwner(context)) {
            return;
        }
        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                Context.DEVICE_POLICY_SERVICE);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
        if (devicePolicyManager == null || adminComponentName == null) {
            return;
        }
        try {
            if (lock) {
                devicePolicyManager.addUserRestriction(adminComponentName, UserManager.DISALLOW_SAFE_BOOT);
            } else {
                devicePolicyManager.clearUserRestriction(adminComponentName, UserManager.DISALLOW_SAFE_BOOT);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Применяет политику «экран всегда включён, пока устройство на зарядке»
     * ({@code Settings.Global.STAY_ON_WHILE_PLUGGED_IN}, флаг конфигурации {@code kioskScreenOn}).
     *
     * <p><b>Только Device Owner.</b> Значение — битовая маска источников питания (см.
     * {@link ScreenOnPolicy}); при {@code enabled=false} настройка <b>явно снимается</b> ({@code "0"}),
     * иначе политика «залипла» бы на устройстве после выключения тумблера в панели — тот же приём,
     * что в {@link #applySafeBootPolicy}.
     *
     * <p><b>Отказ не выпускается наружу.</b> Ключ может отсутствовать в Device-Owner-allowlist на
     * отдельной сборке — тогда {@code setGlobalSetting} бросает {@code SecurityException}; ловим,
     * пишем {@code WARN} и возвращаем {@code false} (управляемая деградация, без падения).
     */
    public static boolean setStayOnWhilePluggedIn(boolean enabled, Context context) {
        if (!isDeviceOwner(context)) {
            return false;
        }
        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                Context.DEVICE_POLICY_SERVICE);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
        if (devicePolicyManager == null || adminComponentName == null) {
            return false;
        }
        try {
            devicePolicyManager.setGlobalSetting(adminComponentName,
                    Settings.Global.STAY_ON_WHILE_PLUGGED_IN,
                    ScreenOnPolicy.stayOnWhilePluggedInValue(enabled));
            return true;
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Failed to set STAY_ON_WHILE_PLUGGED_IN: " + e.getMessage());
            return false;
        }
    }

    public static boolean setBrightnessPolicy(Boolean auto, Integer brightness, Context context) {
        if (!isDeviceOwner(context)) {
            return false;
        }

        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                Context.DEVICE_POLICY_SERVICE);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);

        try {
            if (auto == null) {
                // This means we should unlock brightness
                devicePolicyManager.clearUserRestriction(adminComponentName, UserManager.DISALLOW_CONFIG_BRIGHTNESS);
            } else {
                // Managed brightness
                devicePolicyManager.addUserRestriction(adminComponentName, UserManager.DISALLOW_CONFIG_BRIGHTNESS);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    // This option is available in Android 9 and above
                    if (auto) {
                        devicePolicyManager.setSystemSetting(adminComponentName, Settings.System.SCREEN_BRIGHTNESS_MODE, "1");
                    } else {
                        devicePolicyManager.setSystemSetting(adminComponentName, Settings.System.SCREEN_BRIGHTNESS_MODE, "0");
                        if (brightness != null) {
                            devicePolicyManager.setSystemSetting(adminComponentName, Settings.System.SCREEN_BRIGHTNESS, "" + brightness);
                        }
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }

    public static boolean setScreenTimeoutPolicy(Boolean lock, Integer timeout, Context context) {
        if (!isDeviceOwner(context)) {
            return false;
        }

        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                Context.DEVICE_POLICY_SERVICE);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);

        try {
            if (lock == null || !lock) {
                // This means we should unlock screen timeout
                devicePolicyManager.clearUserRestriction(adminComponentName, UserManager.DISALLOW_CONFIG_SCREEN_TIMEOUT);
            } else {
                // Managed screen timeout
                devicePolicyManager.addUserRestriction(adminComponentName, UserManager.DISALLOW_CONFIG_SCREEN_TIMEOUT);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && timeout != null) {
                    // This option is available in Android 9 and above
                    devicePolicyManager.setSystemSetting(adminComponentName, Settings.System.SCREEN_OFF_TIMEOUT, "" + (timeout * 1000));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }

    public static boolean lockVolume(Boolean lock, Context context) {
        if (!isDeviceOwner(context)) {
            return false;
        }

        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                Context.DEVICE_POLICY_SERVICE);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);

        try {
            if (lock == null || !lock) {
                devicePolicyManager.clearUserRestriction(adminComponentName, UserManager.DISALLOW_ADJUST_VOLUME);
            } else {
                devicePolicyManager.addUserRestriction(adminComponentName, UserManager.DISALLOW_ADJUST_VOLUME);
            }
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }

    public static boolean setVolume(int percent, Context context) {
        int[] streams = {
            AudioManager.STREAM_VOICE_CALL,
            AudioManager.STREAM_SYSTEM,
            AudioManager.STREAM_RING,
            AudioManager.STREAM_MUSIC,
            AudioManager.STREAM_ALARM
        };
        try {
            AudioManager audioManager = (AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
            for (int s : streams) {
                setVolumeInternal(audioManager, s, percent);

                int v = audioManager.getStreamVolume(s);
                if (v == 0) {
                    v = 1;
                }
            }
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    private static void setVolumeInternal(AudioManager audioManager, int stream, int percent) throws Exception {
        int maxVolume = audioManager.getStreamMaxVolume(stream);
        int volume = (maxVolume * percent) / 100;
        audioManager.setStreamVolume(stream, volume, 0);
    }

    public static boolean disableScreenshots(Boolean disabled, Context context) {
        if (!isDeviceOwner(context)) {
            return false;
        }

        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                Context.DEVICE_POLICY_SERVICE);
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);

        try {
            devicePolicyManager.setScreenCaptureDisabled(adminComponentName, disabled);
            //devicePolicyManager.setStatusBarDisabled(adminComponentName, disabled);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
        return true;
    }

    /**
     * Применяет расширенные требования к экранному паролю из политики безопасности (G9):
     * минимальную длину, срок действия и тайм-аут блокировки экрана.
     *
     * <p>Дополняет {@link #setPasswordMode(String, Context)}: режим задаёт качество пароля,
     * эти поля — конкретные числовые требования.
     *
     * <p><b>Пустое поле = «требование не проверяется».</b> {@code null}/0 — это не «оставить
     * как есть», а <b>явный сброс</b>: устройство хранит прежнее требование (срок/тайм-аут)
     * до тех пор, пока не получит конкретное число, поэтому на устройство всегда уходит значение.
     *
     * <p><b>Каждый сеттер — в своём {@code try}.</b> Часть прошивок (в т.ч. Samsung) требует
     * {@code passwordQuality >= NUMERIC} для {@code setPasswordMinimumLength} и бросает
     * {@code IllegalStateException}. Раньше единый {@code try} из-за этого отменял <b>и срок
     * действия, и тайм-аут</b>, хотя им качество не нужно (наблюдалось на устройстве:
     * поля применялись только со второй синхронизации).
     *
     * <p>Корректность: вызывать <b>после</b> {@code setPasswordMode}, иначе обнуление
     * минимумов сбросит установленную длину.
     */
    public static void applyExtendedPasswordPolicy(Context context, Integer minLength,
                                                   Integer expirationDays, Integer timeoutSecs) {
        if (!isDeviceOwner(context)) {
            return;
        }
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm == null) {
            return;
        }
        ComponentName admin = LegacyUtils.getAdminComponentName(context);

        // Длина: null/0 → снять прежнее требование (0), иначе — заданное значение.
        int minLen = (minLength == null || minLength <= 0) ? 0 : minLength;
        applyMinimum(context, dpm, admin, "length", minLen, (d, a, v) -> d.setPasswordMinimumLength(a, v));

        // Срок действия — в миллисекундах; 0 = без ограничения.
        long expirationMs = (expirationDays == null || expirationDays <= 0)
                ? 0L : (long) expirationDays * 24L * 60L * 60L * 1000L;
        try {
            dpm.setPasswordExpirationTimeout(admin, expirationMs);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Failed to set password expiration (" + expirationMs + " ms): " + e.getMessage());
        }

        // Тайм-аут блокировки экрана — в миллисекундах; 0 = без ограничения.
        long lockMs = (timeoutSecs == null || timeoutSecs <= 0) ? 0L : (long) timeoutSecs * 1000L;
        try {
            dpm.setMaximumTimeToLock(admin, lockMs);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Failed to set max time to lock (" + lockMs + " ms): " + e.getMessage());
        }

        RemoteLogger.log(context, Const.LOG_DEBUG,
                "Extended password policy applied: minLen=" + minLen
                        + " expirationMs=" + expirationMs + " lockMs=" + lockMs);
    }

    /**
     * Единая точка применения парольной политики (G9): режим + расширенные требования.
     *
     * <p>Порядок обязателен: {@code setPasswordMode} обнуляет минимумы и выставляет режим,
     * затем {@link #applyExtendedPasswordPolicy} задаёт конкретные значения. Вызывается из
     * {@code ConfigUpdater.updatePolicies()} (через {@code SecurityPolicyManager.applyAndReport}).
     * Раньше режим применялся из {@code MainActivity}, а расширенные поля — из фоновой
     * синхронизации: результат зависел от порядка вызовов (гонка), из-за чего заданная
     * «Мин. длина» могла перезаписываться значением режима.
     *
     * @return {@code true}, если текущий экранный пароль удовлетворяет политике
     */
    public static boolean applyPasswordPolicy(Context context, ServerConfig config) {
        if (config == null) {
            return true;
        }
        boolean sufficient = setPasswordMode(config.getPasswordMode(), context);
        applyExtendedPasswordPolicy(context, config.getPasswordMinLength(),
                config.getPasswordExpirationDays(), config.getKeyguardTimeoutSecs());
        return sufficient;
    }

    /**
     * Достаточен ли текущий экранный пароль требованиям (только чтение — политику не меняет).
     * Используется UI, чтобы решить, показывать ли экран смены пароля.
     */
    public static boolean isActivePasswordSufficient(Context context) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            return dpm == null || dpm.isActivePasswordSufficient();
        } catch (Exception e) {
            // «Не смогли проверить» не должно превращаться в навязчивый диалог.
            return true;
        }
    }

    /**
     * Устанавливает требования к экранному паролю согласно режиму из конфигурации.
     *
     * <p><b>Важно (stateful-API).</b> Индивидуальные минимумы пароля
     * ({@code minimumPasswordLowerCase/UpperCase/Numeric/Symbols/Length}) на Android
     * <b>не сбрасываются</b> автоматически при понижении {@code passwordQuality}.
     * Например, после режима STRONG остаются {@code minimumPasswordNumeric=1} и
     * {@code minimumPasswordSymbols=1} — их видно в {@code dumpsys device_policy} даже
     * при {@code passwordQuality=0x0}. В результате при переключении на более слабый
     * режим (EASY/PRESENT) устройство продолжало требовать символы/цифры, а
     * {@code isActivePasswordSufficient()} мог вернуть {@code false}.
     *
     * <p>Поэтому перед применением нового режима все минимумы обнуляются, затем
     * выставляются значения, соответствующие выбранному режиму.
     *
     * @return {@code true}, если текущий пароль удовлетворяет требованиям
     *         (или применить требования не удалось — «оставляем как есть»).
     */
    public static boolean setPasswordMode(String passwordMode, Context context) {
        // This function works with a (deprecated) device admin as well
        // So we don't check that it has device owner rights!
        try {
            DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                    Context.DEVICE_POLICY_SERVICE);
            ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);

            // 1) Сбрасываем ВСЕ минимумы: они stateful и иначе «протекают» из прежнего режима.
            resetPasswordMinimums(context, devicePolicyManager, adminComponentName);

            // 2) Применяем требования выбранного режима.
            //
            // Значения режима приходят из панели («none|present|simple|medium|strong»), но в
            // исторических конфигурациях встречались алиасы клиента («easy»/«moderate») —
            // принимаем оба набора, иначе режим молча не применялся (дефект: «Простой» и
            // «Средний» не работали вовсе).
            String mode = passwordMode == null ? null : passwordMode.trim().toLowerCase(Locale.ROOT);
            if (mode == null || mode.isEmpty() || "none".equals(mode) || "unspecified".equals(mode)) {
                // «Нет» — снимаем требования (раньше строка "none" не сопоставлялась с null
                // и прежнее качество пароля оставалось действовать).
                devicePolicyManager.setPasswordQuality(adminComponentName, DevicePolicyManager.PASSWORD_QUALITY_UNSPECIFIED);
            } else if ("present".equals(mode) || "something".equals(mode)) {
                devicePolicyManager.setPasswordQuality(adminComponentName, DevicePolicyManager.PASSWORD_QUALITY_SOMETHING);
                applyMinimum(context, devicePolicyManager, adminComponentName, "length", 1,
                        (d, a, v) -> d.setPasswordMinimumLength(a, v));
            } else if ("simple".equals(mode) || "easy".equals(mode)) {
                // NUMERIC (0x20000), а не SOMETHING: иначе Android отклоняет setPasswordMinimumLength
                // («password quality should be at least 131072») и «6 символов+» остаётся обещанием
                // без исполнения. NUMERIC — это НИЖНЯЯ планка качества; более сложный пароль
                // (буквы/знаки) ей тоже удовлетворяет, то есть digits-only не навязывается.
                devicePolicyManager.setPasswordQuality(adminComponentName, DevicePolicyManager.PASSWORD_QUALITY_NUMERIC);
                applyMinimum(context, devicePolicyManager, adminComponentName, "length", 6,
                        (d, a, v) -> d.setPasswordMinimumLength(a, v));
            } else if ("medium".equals(mode) || "moderate".equals(mode)) {
                devicePolicyManager.setPasswordQuality(adminComponentName, DevicePolicyManager.PASSWORD_QUALITY_ALPHANUMERIC);
                applyMinimum(context, devicePolicyManager, adminComponentName, "length", 8,
                        (d, a, v) -> d.setPasswordMinimumLength(a, v));
            } else if ("strong".equals(mode)) {
                devicePolicyManager.setPasswordQuality(adminComponentName, DevicePolicyManager.PASSWORD_QUALITY_COMPLEX);
                applyMinimum(context, devicePolicyManager, adminComponentName, "lowerCase", 1,
                        (d, a, v) -> d.setPasswordMinimumLowerCase(a, v));
                applyMinimum(context, devicePolicyManager, adminComponentName, "upperCase", 1,
                        (d, a, v) -> d.setPasswordMinimumUpperCase(a, v));
                applyMinimum(context, devicePolicyManager, adminComponentName, "numeric", 1,
                        (d, a, v) -> d.setPasswordMinimumNumeric(a, v));
                applyMinimum(context, devicePolicyManager, adminComponentName, "symbols", 1,
                        (d, a, v) -> d.setPasswordMinimumSymbols(a, v));
                applyMinimum(context, devicePolicyManager, adminComponentName, "length", 8,
                        (d, a, v) -> d.setPasswordMinimumLength(a, v));
            } else {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Unknown password mode '" + passwordMode + "': policy left unchanged");
            }
            boolean result = devicePolicyManager.isActivePasswordSufficient();
            if (passwordMode != null) {
                RemoteLogger.log(context, Const.LOG_DEBUG, "Active password quality sufficient: " + result);
            }
            return result;
        } catch (Exception e) {
            e.printStackTrace();
            // If the app doesn't have enough rights, let's leave password quality as is
            if (passwordMode != null) {
                RemoteLogger.log(context, Const.LOG_WARN, "Failed to update password quality: " + e.getMessage());
            }
            return true;
        }
    }

    /** Сеттер минимума пароля (на части прошивок бросает исключение). */
    private interface PasswordMinimumSetter {
        void apply(DevicePolicyManager dpm, ComponentName admin, int value);
    }

    /**
     * Безопасный вызов сеттера минимума: исключение не прерывает остальные настройки.
     *
     * <p>Нужно потому, что прошивки (в т.ч. Samsung) требуют {@code passwordQuality >= NUMERIC}
     * для {@code setPasswordMinimumLength} и бросают {@code IllegalStateException}; раньше единый
     * {@code try} обрывал всю цепочку настроек (см. {@link #applyExtendedPasswordPolicy}).
     */
    private static void applyMinimum(Context context, DevicePolicyManager dpm, ComponentName admin,
                                     String name, int value, PasswordMinimumSetter setter) {
        try {
            setter.apply(dpm, admin, value);
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Password minimum " + name + "=" + value + " not applied: " + e.getMessage());
        }
    }

    /**
     * Обнуляет все индивидуальные минимумы пароля.
     *
     * <p>Нужно перед сменой режима: минимумы stateful (не сбрасываются вместе с
     * {@code passwordQuality}), из-за чего прежний строгий режим продолжал действовать.
     * Каждый сеттер вызывается отдельно: часть прошивок не поддерживает отдельные из них.
     */
    private static void resetPasswordMinimums(Context context, DevicePolicyManager dpm, ComponentName admin) {
        applyMinimum(context, dpm, admin, "length", 0, (d, a, v) -> d.setPasswordMinimumLength(a, v));
        applyMinimum(context, dpm, admin, "lowerCase", 0, (d, a, v) -> d.setPasswordMinimumLowerCase(a, v));
        applyMinimum(context, dpm, admin, "upperCase", 0, (d, a, v) -> d.setPasswordMinimumUpperCase(a, v));
        applyMinimum(context, dpm, admin, "numeric", 0, (d, a, v) -> d.setPasswordMinimumNumeric(a, v));
        applyMinimum(context, dpm, admin, "symbols", 0, (d, a, v) -> d.setPasswordMinimumSymbols(a, v));
        applyMinimum(context, dpm, admin, "letters", 0, (d, a, v) -> d.setPasswordMinimumLetters(a, v));
        applyMinimum(context, dpm, admin, "nonLetter", 0, (d, a, v) -> d.setPasswordMinimumNonLetter(a, v));
    }

    public static boolean setTimeZone(String timeZone, Context context) {
        if (!Utils.isDeviceOwner(context) || timeZone == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return true;
        }

        try {
            DevicePolicyManager devicePolicyManager = (DevicePolicyManager) context.getSystemService(
                    Context.DEVICE_POLICY_SERVICE);
            ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);

            if (timeZone.equals("auto")) {
                // Note: in Android 11, there is a special method for setting auto time zone
                devicePolicyManager.setGlobalSetting(adminComponentName, Settings.Global.AUTO_TIME_ZONE, "1");
            } else {
                devicePolicyManager.setGlobalSetting(adminComponentName, Settings.Global.AUTO_TIME_ZONE, "0");
                return devicePolicyManager.setTimeZone(adminComponentName, timeZone);
            }
        } catch (Exception e) {
            e.printStackTrace();
            return true;
        }
        return true;
    }

    @SuppressLint("SourceLockedOrientationActivity")
    public static void setOrientation(Activity activity, ServerConfig config) {
        String loggedOrientation = "unspecified";
        if (config.getOrientation() != null && config.getOrientation() != 0) {
            switch (config.getOrientation()) {
                case Const.SCREEN_ORIENTATION_PORTRAIT:
                    activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                    loggedOrientation = "portrait";
                    break;
                case Const.SCREEN_ORIENTATION_LANDSCAPE:
                    activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                    loggedOrientation = "landscape";
                    break;
                default:
                    activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                    break;
            }
        } else {
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
        Log.i(Const.LOG_TAG, "Set orientation: " + loggedOrientation);
    }

    public static boolean isLauncherIntent(Intent intent) {
        if (intent == null) {
            return false;
        }
        Set<String> categories = intent.getCategories();
        if (categories == null) {
            return false;
        }
        for (String c : categories) {
            if (c.equals(Intent.CATEGORY_LAUNCHER)) {
                return true;
            }
        }
        return false;
    }

    public static String getDefaultLauncher(Context context) {
        ActivityInfo defaultLauncherInfo = getDefaultLauncherInfo(context);
        if (defaultLauncherInfo != null) {
            return defaultLauncherInfo.packageName;
        } else {
            return null;
        }
    }

    public static ActivityInfo getDefaultLauncherInfo(Context context) {
        PackageManager localPackageManager = context.getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_HOME);
        ResolveInfo info = localPackageManager.resolveActivity(intent,
                PackageManager.MATCH_DEFAULT_ONLY);
        if (info == null || info.activityInfo == null) {
            return null;
        }
        return info.activityInfo;
    }

    public static boolean isServiceRunning(Context context, Class<?> serviceClass) {
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningServiceInfo> runningServices = manager.getRunningServices(Integer.MAX_VALUE);
            for (ActivityManager.RunningServiceInfo service : runningServices) {
                if (serviceClass.getName().equals(service.service.getClassName())) {
                    return true;
                }
            }
        } catch (Exception e) {
            return false;
        }
        return false;
    }

 //   @TargetApi(Build.VERSION_CODES.LOLLIPOP)
 //   public static void setDefaultLauncher(Context context) {
  //      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
 //           return;
 //       }
//        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
//        filter.addCategory(Intent.CATEGORY_HOME);
//        filter.addCategory(Intent.CATEGORY_DEFAULT);

 //       ComponentName activity = new ComponentName(context, MainActivity.class);
 //       setPreferredActivity(context, filter, activity, "Set Qurity MDM as default launcher");
 //   }
    /**
     * Отложенно нажимает Home, чтобы переключиться на новый лаунчер.
     * Задержка нужна, чтобы DevicePolicyManager успел применить
     * addPersistentPreferredActivity и система пересчитала резолв HOME-интента.
     */
    public static void pressHomeWithDelay(Context context, long delayMs) {
        final Context appContext = context.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> pressHome(appContext), delayMs);
    }

    /**
     * Пытается переключиться на текущий preferred HOME-лаунчер.
     * Сначала пробует штатный HOME-intent (быстрее, не требует Accessibility),
     * при неудаче — AccessibilityService.performGlobalAction(GLOBAL_ACTION_HOME).
     */
    public static void pressHome(Context context) {
        // Попытка 1: стандартный HOME-intent.
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_HOME);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            RemoteLogger.log(context, Const.LOG_DEBUG, "Sent HOME intent");
            return;
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "HOME intent failed: " + e.getMessage());
        }

        // Попытка 2: AccessibilityService.
        if (pressHomeViaAccessibility()) {
            RemoteLogger.log(context, Const.LOG_DEBUG,
                    "Pressed HOME via AccessibilityService");
        } else {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "HOME press failed: AccessibilityService not available");
        }
    }

    private static boolean pressHomeViaAccessibility() {
        try {
            return CheckForegroundAppAccessibilityService.pressHome();
        } catch (Throwable t) {
            return false;
        }
    }
    public static void setDefaultLauncher(Context context) {
        // 1) Включаем alias — без этого addPersistentPreferredActivity ниже не найдёт HOME-компонент
        ComponentName aliasComponent = new ComponentName(context, LAUNCHER_ALIAS_CLASS);
        PackageManager pm = context.getPackageManager();
        int state = pm.getComponentEnabledSetting(aliasComponent);
        if (state != PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                && state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
            pm.setComponentEnabledSetting(aliasComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP);
            RemoteLogger.log(context, Const.LOG_INFO, "Enabled launcher alias");
        }

        // 2) Регистрируем alias как preferred HOME (DPM)
        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_HOME);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        setPreferredActivity(context, filter, aliasComponent,
                "Set Qurity MDM as default launcher");

        // 3) Автоматически переключаемся на новый лаунчер (иначе пользователь
        //    продолжит видеть старый рабочий стол до ручного нажатия Home)
        pressHomeWithDelay(context, HOME_PRESS_DELAY_MS);
    }

  //  @TargetApi(Build.VERSION_CODES.LOLLIPOP)
  //  public static void clearDefaultLauncher(Context context) {
  //      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
  //          return;
  //      }
  //      IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
  //      filter.addCategory(Intent.CATEGORY_HOME);
  //      filter.addCategory(Intent.CATEGORY_DEFAULT);

  //      setPreferredActivity(context, filter, null, "Reset default launcher");
  //  }
  public static void clearDefaultLauncher(Context context) {
      // 1) Снимаем preferred HOME.
      IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
      filter.addCategory(Intent.CATEGORY_HOME);
      filter.addCategory(Intent.CATEGORY_DEFAULT);
      setPreferredActivity(context, filter, null, "Reset default launcher");

      // 2) Отключаем alias, чтобы MDM пропал из списка HOME-провайдеров
      //    и система не предлагала «выбрать лаунчер» при нажатии Home.
      ComponentName aliasComponent = new ComponentName(context, LAUNCHER_ALIAS_CLASS);
      PackageManager pm = context.getPackageManager();
      int state = pm.getComponentEnabledSetting(aliasComponent);
      if (state != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
          pm.setComponentEnabledSetting(aliasComponent,
                  PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                  PackageManager.DONT_KILL_APP);
          RemoteLogger.log(context, Const.LOG_INFO, "Disabled launcher alias");
      }
  }
    public static void setAction(Context context, Action action) {
        try {
            IntentFilter filter = new IntentFilter("android.intent.action." + action.getAction());

            if (action.getCategories() != null && action.getCategories().length() > 0) {
                String[] categories = action.getCategories().split(",");
                for (String category : categories) {
                    filter.addCategory("android.intent.category." + category);
                }
            }

            if (action.getMimeTypes() != null && action.getMimeTypes().length() > 0) {
                String[] mimeTypes = action.getMimeTypes().split(",");
                for (String mimeType : mimeTypes) {
                    try {
                        filter.addDataType(mimeType);
                    } catch (IntentFilter.MalformedMimeTypeException e) {
                    }
                }
            }

            if (action.getSchemes() != null && action.getSchemes().length() > 0) {
                String[] schemes = action.getSchemes().split(",");
                for (String scheme : schemes) {
                    filter.addDataScheme(scheme);
                }

                if (action.getHosts() != null && action.getHosts().length() > 0) {
                    String[] hosts = action.getHosts().split(",");
                    for (String host : hosts) {
                        String[] hostport = host.split(":");
                        switch (hostport.length) {
                            case 0:
                                break;
                            case 1:
                                filter.addDataAuthority(hostport[0], null);
                                break;
                            case 2:
                                filter.addDataAuthority(hostport[0], hostport[1]);
                                break;
                        }
                    }
                }
            }

            ComponentName activity = new ComponentName(action.getPackageId(), action.getActivity());
            if (activity != null) {
                setPreferredActivity(context, filter, activity, "Set " + action.getPackageId() + "/" + action.getActivity() + " as default for " + action.getAction());
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void setPreferredActivity(Context context, IntentFilter filter, ComponentName activity, String logMessage) {
        // Set the activity as the preferred option for the device.
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
        DevicePolicyManager dpm =
                (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        try {
            if (activity != null) {
                dpm.addPersistentPreferredActivity(adminComponentName, filter, activity);
            } else {
                dpm.clearPackagePersistentPreferredActivities(adminComponentName, context.getPackageName());
            }
            RemoteLogger.log(context, Const.LOG_DEBUG, logMessage + " - success");
        } catch (Exception e) {
            e.printStackTrace();
            RemoteLogger.log(context, Const.LOG_WARN, logMessage + " - failure: " + e.getMessage());
        }
    }

    public static void releaseUserRestrictions(Context context, String restrictions) {
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm == null || !dpm.isDeviceOwnerApp(context.getPackageName())) {
            return;
        }

        String[] restrictionList = restrictions.split(",");
        for (String r : restrictionList) {
            try {
                dpm.clearUserRestriction(adminComponentName, r.trim());
            } catch (Exception e) {
            }
        }
    }

    public static void lockUserRestrictions(Context context, String restrictions) {
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm == null || !dpm.isDeviceOwnerApp(context.getPackageName())) {
            return;
        }

        String[] restrictionList = restrictions.split(",");
        for (String r : restrictionList) {
            try {
                dpm.addUserRestriction(adminComponentName, r.trim());
            } catch (Exception e) {
            }
        }
    }

    public static void unlockUserRestrictions(Context context, String restrictions) {
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm == null || !dpm.isDeviceOwnerApp(context.getPackageName())) {
            return;
        }

        String[] restrictionList = restrictions.split(",");
        for (String r : restrictionList) {
            try {
                dpm.clearUserRestriction(adminComponentName, r.trim());
            } catch (Exception e) {
            }
        }
    }

    // Setting proxyUrl=null clears the proxy previously set up
    public static boolean setProxy(Context context, String proxyUrl) {
        ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
        DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
        try {
            ProxyInfo proxyInfo = null;
            if (proxyUrl != null) {
                String[] parts = proxyUrl.split(":");
                if (parts.length != 2) {
                    Log.d(Const.LOG_TAG, "Invalid proxy URL: " + proxyUrl);
                    return false;
                }
                int port = Integer.parseInt(parts[1]);
                proxyInfo = ProxyInfo.buildDirectProxy(parts[0], port);
            }
            dpm.setRecommendedGlobalProxy(adminComponentName, proxyInfo);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    /**
     * Load file content to String
     */
    public static String loadFileAsString(String filePath) throws java.io.IOException {
        StringBuffer fileData = new StringBuffer();
        BufferedReader reader = new BufferedReader(new FileReader(filePath));
        char[] buf = new char[1024];
        int numRead = 0;
        while((numRead = reader.read(buf)) != -1){
            String readData = String.valueOf(buf, 0, numRead);
            fileData.append(readData);
        }
        reader.close();
        return fileData.toString();
    }


    /**
     * Load input stream as String
     */
    public static String loadStreamAsString(InputStreamReader inputStreamReader) {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(inputStreamReader);
            StringBuilder sb = new StringBuilder();
            String s;
            while ((s = reader.readLine()) != null) {
                sb.append(s + "\n");
            }
            return sb.toString();
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }

    }

    /**
     * Write String to file
     */
    public static boolean writeStringToFile(String fileName, String fileContent, boolean overwrite) {
        try {
            File file = new File(fileName);
            if (file.exists()) {
                if (overwrite) {
                    file.delete();
                } else {
                    return false;
                }
            }

            file.createNewFile();
            FileOutputStream fos = new FileOutputStream(file);
            OutputStreamWriter writer = new OutputStreamWriter(fos);
            writer.append(fileContent);
            writer.close();
            fos.close();
            return true;
        } catch (Exception e) {
            return false;
        }

    }

    // Used by InitialSetupActivity
    /**
     * Применяет «ранние» политики (bluetooth и т.п.).
     *
     * <p>{@code @SuppressLint("MissingPermission")}: приложение — Device Owner, разрешения
     * объявлены в манифесте и выдаются при provisioning; вызовы уже обёрнуты в try/catch,
     * а явные проверки здесь нежелательны — иначе политика молча не применялась бы.
     * Runtime-разрешения (модель API 23+, включена вместе с minSdk 24) выдаются молча
     * администратором устройства — bootstrap описан в adr-009-appsec-hardening.md §6.
     */
    @SuppressLint("MissingPermission")
    public static void applyEarlyNonInteractivePolicies(Context context, ServerConfig config) {
        if (config.getSystemUpdateType() != null && Utils.isDeviceOwner(context)) {
            // SYSTEM_UPDATE_DEFAULT тоже применяем: это СНЯТИЕ политики (setSystemUpdatePolicy
            // с null). Раньше вызов пропускался, и ранее заданная политика оставалась на устройстве.
            Utils.setSystemUpdatePolicy(context, config.getSystemUpdateType(), config.getSystemUpdateFrom(), config.getSystemUpdateTo());
        }

        if (config.getBluetooth() != null) {
            try {
                BluetoothAdapter bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
                if (bluetoothAdapter != null) {
                    boolean enabled = bluetoothAdapter.isEnabled();
                    if (config.getBluetooth() && !enabled) {
                        bluetoothAdapter.enable();
                    } else if (!config.getBluetooth() && enabled) {
                        bluetoothAdapter.disable();
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        if (config.getTimeZone() != null) {
            Utils.setTimeZone(config.getTimeZone(), context);
        }

        // USB-запрет (USB-накопители + передача файлов) больше не отдельный тумблер: он задаётся
        // ключами каталога restrictions (no_usb_file_transfer / no_physical_media, V42) и
        // применяется штатным путём RestrictionPolicy. Поле usbStorage оставлено только для
        // обратной совместимости (старые APK читают его) — здесь его не применяем.

        // Null value is processed here, it means unlock brightness
        Utils.setBrightnessPolicy(config.getAutoBrightness(), config.getBrightness(), context);

        if (config.getManageTimeout() != null) {
            Utils.setScreenTimeoutPolicy(config.getManageTimeout(), config.getTimeout(), context);
        }

        // Держать экран включённым, пока устройство на зарядке (kioskScreenOn).
        // Политика обратима: при выключенном флаге настройка явно снимается (внутри метода).
        Utils.setStayOnWhilePluggedIn(config.isKioskScreenOn(), context);

        if (config.getManageVolume() != null && config.getManageVolume() && config.getVolume() != null) {
            Utils.lockVolume(false, context);
            if (!Utils.setVolume(config.getVolume(), context)) {
                RemoteLogger.log(context, Const.LOG_WARN, "Failed to set the device volume");
            }
        }

        if (config.getLockVolume() != null) {
            Utils.lockVolume(config.getLockVolume(), context);
        }

        Utils.disableScreenshots(config.isDisableScreenshots(), context);
    }
/// //////////////////////

//////////////////////////
}
