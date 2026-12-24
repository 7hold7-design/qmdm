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
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.ui.MainActivity;
import kz.qurity.mdm.launcher.util.AppLaunchPolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In open-source version, the service checking foreground apps is just a stub;
 * this option is available in Pro-version only
 */
public class CheckForegroundAppAccessibilityService extends AccessibilityService {
    /**
     * Временно разрешить запуск любых приложений (админский выход). Включается broadcast-ом
     * {@link Const#ACTION_PERMISSIVE_MODE} (AdminActivity «Permissive mode» / push
     * {@code permissiveMode}) и <b>сбрасывается</b> при каждой синхронизации конфигурации
     * ({@code ConfigUpdater.applyAppBlockingPolicy}) — «навсегда» выход не остаётся.
     */
    private final AtomicBoolean permissiveMode = new AtomicBoolean(false);
    /** Разрешены ли системные «Настройки» (админский доступ); по умолчанию нет. */
    public volatile boolean settingsEnabled = false;
    private String ownPackage;
    private String homePackage;
    private String imePackage;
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

    /** Включить/выключить временный «разрешительный» режим (админский выход). */
    public void setPermissive(boolean value) {
        permissiveMode.set(value);
    }

    public boolean isPermissive() {
        return permissiveMode.get();
    }

    /**
     * Разовый выход «разрешить всё»: приходит от AdminActivity («Permissive mode») или
     * push-команды {@code permissiveMode}. Сбрасывается при синхронизации конфигурации.
     */
    private final BroadcastReceiver permissiveReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Const.ACTION_PERMISSIVE_MODE.equals(intent.getAction())) {
                setPermissive(true);
                RemoteLogger.log(CheckForegroundAppAccessibilityService.this, Const.LOG_INFO,
                        "Permissive mode enabled by admin: app blocking temporarily off");
            }
        }
    };
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        try {
            // Диалог выбора даты Chromium: узел не относится к проверяемому приложению.
            if (event.getClassName() != null
                    && "com.android.org.chromium.content.browser.input.ChromeDatePickerDialog"
                            .equals(event.getClassName())) {
                return;
            }
            AccessibilityNodeInfo rootInActiveWindow = getRootInActiveWindow();
            if (rootInActiveWindow == null || rootInActiveWindow.getPackageName() == null) {
                return;
            }
            String activePackage = rootInActiveWindow.getPackageName().toString();
            if (!isPackageForbidden(activePackage)) {
                return;
            }
            // Запрет сработал. Если администратор включил «permissive», не блокируем —
            // но отмечаем это в логе (иначе выглядит как «функция не работает»).
            if (permissiveMode.get()) {
                RemoteLogger.log(this, Const.LOG_DEBUG,
                        "Should be blocked by accessibility, but permissive mode is on: " + activePackage);
                return;
            }
            RemoteLogger.log(this, Const.LOG_INFO, "Blocked package by accessibility: " + activePackage);
            restoreLauncher(activePackage);
        } catch (Exception e) {
            // Не глотаем молча: сбой разбора дерева не должен валить сервис.
            Log.w(Const.LOG_TAG, "onAccessibilityEvent failed: " + e.getMessage());
        }
    }
    private void restoreLauncher(String str) {
        Log.i(Const.LOG_TAG, "CheckForegroundAppAccessibilityService: package " + str + " blocked");
        // При «Запускать с другим лаунчером» (runDefaultLauncher) устройство работает со штатным
        // лаунчером (One UI и т.п.) — тогда пользователя просто возвращаем на рабочий стол системным
        // действием HOME, БЕЗ окна «Доступ запрещён» QMDM и без поднятия MainActivity. Иначе система
        // сама сворачивает приложение и пользователь остаётся там, где был (запрос владельца,
        // 2026-12-24). «Куда возвращать» решает та же чистая политика, что и в MainActivity, —
        // AppLaunchPolicy.shouldReturnToDefaultLauncher.
        if (runsWithAnotherLauncher()) {
            boolean minimized = pressHome();
            RemoteLogger.log(this, Const.LOG_INFO,
                    "Blocked package minimized to the stock launcher (no dialog): " + str
                            + ", home=" + minimized);
            return;
        }
        Intent intent = new Intent(Const.ACTION_HIDE_SCREEN);
        intent.putExtra(Const.PACKAGE_NAME, str);
        // Пакет нужен MainActivity и для того, чтобы решить, куда вернуть пользователя
        // (штатный лаунчер при runDefaultLauncher — см. handleBlockedApp).
        intent.putExtra(Const.EXTRA_BLOCKED_PACKAGE, str);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
        Intent intent2 = new Intent(this, MainActivity.class);
        // Запуск Activity из Service без UI-контекста требует FLAG_ACTIVITY_NEW_TASK.
        // Ранее здесь ошибочно передавался ClientDefaults.MAX_MSG_SIZE (размер сообщения Paho),
        // что делало флаги невалидными (lint WrongConstant).
        intent2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // Дублируем пакет в интенте: у singleInstance-активности broadcast может не дойти
        // (если процесс ещё не создан), а сообщение показать нужно.
        intent2.putExtra(Const.EXTRA_BLOCKED_PACKAGE, str);
        startActivity(intent2);
    }

    /**
     * Устройство работает со штатным лаунчером, а не с Qurity MDM в роли HOME: при таком режиме
     * блокировка приложения — тихое сворачивание на рабочий стол, без окна QMDM.
     *
     * <p>Приоритет — значение конфигурации {@code runDefaultLauncher}; если поля нет (старая
     * конфигурация или она ещё не загружена), решение берётся по факту: не является ли Qurity MDM
     * текущим HOME. Тот же расчёт делает {@code MainActivity.runsWithAnotherLauncher()} — единое
     * решение {@link AppLaunchPolicy#shouldReturnToDefaultLauncher} не даёт расхождений.
     */
    private boolean runsWithAnotherLauncher() {
        SettingsHelper helper = SettingsHelper.getInstance(this);
        ServerConfig config = helper != null ? helper.getConfig() : null;
        String home = Utils.getDefaultLauncher(this);
        boolean qmdmIsHome = home == null || getPackageName().equals(home);
        return AppLaunchPolicy.shouldReturnToDefaultLauncher(
                config != null ? config.getRunDefaultLauncher() : null, qmdmIsHome);
    }
    /**
     * Запрещён ли запуск приложения (политика {@code blockUnlistedApps} / блокировка админом).
     *
     * <p>Решение принимает чистая {@link AppLaunchPolicy} — она же покрыта JVM-тестами.
     * Здесь только сбор «контекста устройства»: какие пакеты критичны (свой, HOME, клавиатура),
     * включён ли запрет и заблокировано ли устройство администратором.
     */
    private boolean isPackageForbidden(String pkg) {
        SettingsHelper instance = SettingsHelper.getInstance(this);
        ServerConfig config = instance != null ? instance.getConfig() : null;
        if (config == null) {
            return false;
        }
        boolean locked = config.getLock() != null && config.getLock();
        boolean blockEnabled = config.isBlockUnlistedApps();
        if (!locked && !blockEnabled) {
            // Функция выключена — не считаем событие нарушением (и не пишем лишних записей).
            return false;
        }
        return AppLaunchPolicy.shouldBlock(
                pkg,
                blockEnabled,
                locked,
                AppLaunchPolicy.allowedPackagesFrom(config.getApplications()),
                ownPackage != null ? ownPackage : getPackageName(),
                homePackage,
                imePackage,
                settingsEnabled);
    }
    @Override
    public void onInterrupt() {
        // Stub
    }
    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        sInstance = new WeakReference<>(this);
        ownPackage = getPackageName();
        homePackage = resolveHomePackage();
        imePackage = resolveImePackage();
        LocalBroadcastManager.getInstance(this).registerReceiver(
                permissiveReceiver, new IntentFilter(Const.ACTION_PERMISSIVE_MODE));
        RemoteLogger.log(this, Const.LOG_INFO,
                "Foreground app monitor connected (blockUnlistedApps enforced by config)");
    }

    @Override
    public void onDestroy() {
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(permissiveReceiver);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to unregister permissive receiver: " + e.getMessage());
        }
        sInstance = new WeakReference<>(null);
        super.onDestroy();
    }

    /** Пакет текущего HOME (обычно сам лаунчер) — блокировать нельзя. */
    private String resolveHomePackage() {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo info = getPackageManager().resolveActivity(home, 0);
            return info != null && info.activityInfo != null ? info.activityInfo.packageName : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Пакет текущей клавиатуры — блокировка сломала бы ввод текста. */
    private String resolveImePackage() {
        try {
            String ime = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime == null) {
                return null;
            }
            int slash = ime.indexOf('/');
            return slash > 0 ? ime.substring(0, slash) : ime;
        } catch (Exception e) {
            return null;
        }
    }
}
