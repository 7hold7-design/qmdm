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

package kz.qurity.mdm.launcher.pro.service;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.Application;
import kz.qurity.mdm.launcher.ui.MainActivity;
import kz.qurity.mdm.launcher.util.RemoteLogger;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.lang.ref.WeakReference;

/**
 * In open-source version, the service checking foreground apps is just a stub;
 * this option is available in Pro-version only
 */
public class CheckForegroundAppAccessibilityService extends AccessibilityService {
    public boolean permissiveMode = false;
    public boolean settingsEnabled = false;
    public AtomicBoolean stopBlockingMode = new AtomicBoolean(true);
    private static WeakReference<CheckForegroundAppAccessibilityService> sInstance =
            new WeakReference<>(null);

    public static boolean isRunning() {
        return sInstance.get() != null;
    }

    /**
     * Экземпляр сервиса для вызова {@code takeScreenshot} (B3).
     *
     * <p>{@code takeScreenshot} — метод экземпляра {@code AccessibilityService}, а не
     * статический: без доступа к живому сервису снимок сделать нельзя. Возвращаем
     * {@code null}, если сервис не подключён — вызывающий код обязан это обработать
     * (см. {@code ScreenshotCapture}), а не «включать» сервис сам.
     */
    public static CheckForegroundAppAccessibilityService getInstance() {
        return sInstance.get();
    }
    public static boolean pressHome() {
        CheckForegroundAppAccessibilityService service = sInstance.get();
        if (service == null) {
            return false;
        }
        return service.performGlobalAction(GLOBAL_ACTION_HOME);
    }
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {



        AccessibilityNodeInfo rootInActiveWindow;
        if (Build.VERSION.SDK_INT >= 16) {
            try {
                if ((event.getClassName() != null && event.getClassName().equals("com.android.org.chromium.content.browser.input.ChromeDatePickerDialog")) || (rootInActiveWindow = getRootInActiveWindow()) == null) {
                    return;
                }
                if (rootInActiveWindow.getPackageName() != null) {
                    String charSequence = rootInActiveWindow.getPackageName().toString();
                    Log.i(Const.LOG_TAG, "Got accessibility event: active package " + charSequence);
                    if (isPackageForbidden(charSequence) && !this.stopBlockingMode.get()) {
                        if (this.permissiveMode) {
                    //        Log.i(Const.LOG_TAG, "Should be blocked by accessibility: " + charSequence);
                            RemoteLogger.log(this, 4, "Should be blocked by accessibility: " + charSequence);
                            return;
                        }
                    //    Log.i(Const.LOG_TAG, "Blocked package by accessibility: " + charSequence);
                        RemoteLogger.log(this, 4, "Blocked package by accessibility: " + charSequence);
                        restoreLauncher(charSequence);
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

    }
    private void restoreLauncher(String str) {
        Log.i(Const.LOG_TAG, "CheckForegroundAppAccessibilityService: package " + str + " blocked");
        Intent intent = new Intent(Const.ACTION_HIDE_SCREEN);
        intent.putExtra(Const.PACKAGE_NAME, str);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
        Intent intent2 = new Intent(this, MainActivity.class);
        // Запуск Activity из Service без UI-контекста требует FLAG_ACTIVITY_NEW_TASK.
        // Ранее здесь ошибочно передавался ClientDefaults.MAX_MSG_SIZE (размер сообщения Paho),
        // что делало флаги невалидными (lint WrongConstant).
        intent2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent2);
    }
    private boolean isPackageForbidden(String str) {
        if (getPackageName().equals(str) || Const.GSF_PACKAGE_NAME.equals(str) || Const.SYSTEM_UI_PACKAGE_NAME.equals(str) || (this.settingsEnabled && Const.SETTINGS_PACKAGE_NAME.equals(str))) {
            return false;
        }
        SettingsHelper instance = SettingsHelper.getInstance(this);
        if (instance.getConfig() == null) {
            return false;
        }
        if (instance.getConfig().getLock() != null && instance.getConfig().getLock().booleanValue()) {
            return true;
        }
        List<Application> applications = instance.getConfig().getApplications();
        if (!(applications == null || applications.size() == 0)) {
            for (Application pkg : applications) {
                if (pkg.getPkg().equals(str)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }
    @Override
    public void onInterrupt() {
        // Stub
    }
    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        sInstance = new WeakReference<>(this);          // ← НОВОЕ
    }

    @Override
    public void onDestroy() {
        sInstance = new WeakReference<>(null);          // ← НОВОЕ
        super.onDestroy();
    }
}
