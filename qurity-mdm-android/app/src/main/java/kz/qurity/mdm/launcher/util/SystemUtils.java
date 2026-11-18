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

import android.annotation.TargetApi;
import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

/**
 * These utils are used only in the 'system' flavor
 * when Qurity MDM is installed as a system app and
 * signed by OS keys
 */
public class SystemUtils {

    /**
     * This command requires system privileges: MANAGE_DEVICE_ADMINS, MANAGE_PROFILE_AND_DEVICE_OWNERS
     * The MANAGE_PROFILE_AND_DEVICE_OWNERS is only provided to system apps!
     *
     * Also, there's the following restriction in the DevicePolicyManagerService.java:
     * The device owner can only be set before the setup phase of the primary user has completed,
     * except for adb command if no accounts or additional users are present on the device.
     *
     * So it looks like Qurity MDM can never declare itself as a device owner,
     * except when it is running from inside a setup wizard (or declares itself as a setup wizard!)
     * To become a setup wizard, Qurity MDM should be preinstalled in the system, and
     * handle the following intent: android.intent.action.DEVICE_INITIALIZATION_WIZARD
     *
     * @param context
     * @return
     */
    public static boolean becomeDeviceOwnerByCommand(Context context) {
        String command = "dpm set-device-owner " + context.getPackageName() + "/.AdminReceiver";
        String result = executeShellCommand(command, false);
        RemoteLogger.log(context, Const.LOG_INFO, "DPM command output: " + result);
        return result.startsWith("Active admin component set");
    }

    public static String executeShellCommand(String command, boolean useShell) {
        StringBuffer output = new StringBuffer();

        Process p;
        try {
            if (useShell) {
                String[] cmdArray = {"sh", "-c", command};
                p = Runtime.getRuntime().exec(cmdArray);
            } else {
                p = Runtime.getRuntime().exec(command);
            }
            p.waitFor();
            BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()));

            String line = "";
            while ((line = reader.readLine()) != null) {
                output.append(line + "\n");
            }

            if (output.toString().trim().equalsIgnoreCase("")) {
                // No output, try to read an error!
                BufferedReader errorReader = new BufferedReader(new InputStreamReader(p.getErrorStream()));
                while ((line = errorReader.readLine()) != null) {
                    output.append(line + "\n");
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        String response = output.toString();
        return response;
    }

    public static boolean autoSetDeviceId(Context context) {
        String deviceIdUse = SettingsHelper.getInstance(context).getDeviceIdUse();
        String deviceId = null;
        Log.d(Const.LOG_TAG, "Device ID choice: " + deviceIdUse);
        if (BuildConfig.DEVICE_ID_CHOICE.equals("imei") || "imei".equals(deviceIdUse)) {
            deviceId = DeviceInfoProvider.getImei(context);
        } else if (BuildConfig.DEVICE_ID_CHOICE.equals("serial") || "serial".equals(deviceIdUse)) {
            deviceId = DeviceInfoProvider.getSerialNumber();
            if (deviceId.equals(Build.UNKNOWN)) {
                deviceId = null;
            }
        } else if (BuildConfig.DEVICE_ID_CHOICE.equals("mac")) {
            deviceId = DeviceInfoProvider.getMacAddress();
        }

        if (deviceId == null || deviceId.length() == 0) {
            return false;
        }

        return SettingsHelper.getInstance(context.getApplicationContext()).setDeviceId(deviceId);
    }

    public static boolean becomeDeviceOwnerByXmlFile(Context context) {
        ComponentName cn = LegacyUtils.getAdminComponentName(context);

        final String deviceOwnerFileName = "/data/system/device_owner_2.xml";
        final String deviceOwnerFileContent = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n" +
                "<root>\n" +
                "<device-owner package=\"" + cn.getPackageName() + "\" name=\"\" " +
                "component=\"" + cn.getPackageName() + "/" + cn.getClassName() + "\" userRestrictionsMigrated=\"true\" canAccessDeviceIds=\"true\" />\n" +
                "<device-owner-context userId=\"0\" />\n" +
                "</root>";

        final String devicePoliciesFileName = "/data/system/device_policies.xml";
        final String devicePoliciesFileContent = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n" +
                "<policies setup-complete=\"true\" provisioning-state=\"3\">\n" +
                "<admin name=\"" + cn.getPackageName() + "/" + cn.getClassName() + "\">\n" +
                "<policies flags=\"17\" />\n" +
                "<strong-auth-unlock-timeout value=\"0\" />\n" +
                "<user-restrictions no_add_managed_profile=\"true\" />\n" +
                "<default-enabled-user-restrictions>\n" +
                "<restriction value=\"no_add_managed_profile\" />\n" +
                "</default-enabled-user-restrictions>\n" +
                "<cross-profile-calendar-packages />\n" +
                "</admin>\n" +
                "<password-validity value=\"true\" />\n" +
                "<lock-task-features value=\"16\" />\n" +
                "</policies>";

        if (!Utils.writeStringToFile(deviceOwnerFileName, deviceOwnerFileContent, false)) {
            Log.e(Const.LOG_TAG, "Could not create device owner file " + deviceOwnerFileName);
            return false;
        }

        // Now when we succeeded to create the device owner file, let's update device policies file
        if (!Utils.writeStringToFile(devicePoliciesFileName, devicePoliciesFileContent, true)) {
            Log.e(Const.LOG_TAG, "Could not update device policies file " + devicePoliciesFileName);
            return false;
        }
        return true;
    }

    /**
     * Программно включает accessibility-сервис указанного приложения.
     *
     * <p><b>Исправлено (B3): список сервисов объединяется, а не перезаписывается.</b>
     * Прежняя реализация писала в {@code ENABLED_ACCESSIBILITY_SERVICES} <b>одну строку</b> —
     * то есть при включении сервиса aPuppet сносила все остальные (включая собственный
     * сервис MDM, а с ним и «снимок экрана»). Здесь список дополняется, существующие
     * сервисы сохраняются вместе со своими флагами.
     *
     * <p>Требуется {@code WRITE_SECURE_SETTINGS}; без него возвращается {@code false}
     * и пишется предупреждение — «тихой поломки» нет.
     *
     * @return {@code true}, если сервис оказался в списке включённых
     */
    // https://stackoverflow.com/questions/10061154/how-to-programmatically-enable-disable-accessibility-service-in-android
    public static boolean autoSetAccessibilityPermission(Context context, String packageName, String className) {
        if (context == null || packageName == null || className == null) {
            return false;
        }
        if (!AccessibilityServiceHelper.canWriteSecureSettings(context)) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Cannot enable accessibility service " + packageName
                            + ": WRITE_SECURE_SETTINGS is not granted");
            return false;
        }
        try {
            String component = packageName + "/" + className;
            String previous = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            String merged = AccessibilityServiceHelper.addComponent(previous, component);
            if (!merged.equals(AccessibilityServiceHelper.normalize(previous))) {
                Settings.Secure.putString(context.getContentResolver(),
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, merged);
            }
            if (Settings.Secure.getInt(context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    Const.ACCESSIBILITY_FLAG_DISABLED) != Const.ACCESSIBILITY_FLAG_ENABLED) {
                Settings.Secure.putString(context.getContentResolver(),
                        Settings.Secure.ACCESSIBILITY_ENABLED, "1");
            }
            String now = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return AccessibilityServiceHelper.componentsOf(now).contains(component);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to enable accessibility service " + packageName
                    + ": " + e.getMessage());
            return false;
        }
    }

    @TargetApi(Build.VERSION_CODES.KITKAT)
    public static void autoSetOverlayPermission(Context context, String packageName) {
        PackageManager packageManager = context.getPackageManager();
        int uid = 0;
        try {
            ApplicationInfo applicationInfo = packageManager.getApplicationInfo(packageName, 0);
            uid = applicationInfo.uid;
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
            return;
        }

        AppOpsManager appOpsManager = (AppOpsManager)context.getSystemService(Context.APP_OPS_SERVICE);
        final int OP_SYSTEM_ALERT_WINDOW = 24;

        // src/com/android/settings/applications/DrawOverlayDetails.java
        // See method: void setCanDrawOverlay(boolean newState)
        try {
            Class clazz = AppOpsManager.class;
            Method method = clazz.getDeclaredMethod("setMode", int.class, int.class, String.class, int.class);
            method.invoke(appOpsManager, OP_SYSTEM_ALERT_WINDOW, uid, packageName, AppOpsManager.MODE_ALLOWED);
            Log.d(Const.LOG_TAG, "Overlay permission granted to " + packageName);
        } catch (Exception e) {
            Log.e(Const.LOG_TAG, Log.getStackTraceString(e));
        }
    }
}
