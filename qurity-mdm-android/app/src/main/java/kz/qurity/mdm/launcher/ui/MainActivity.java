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

package kz.qurity.mdm.launcher.ui;

import static android.app.PendingIntent.getActivity;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.app.admin.DevicePolicyManager;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.telephony.CarrierConfigManager;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.Display;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.databinding.DataBindingUtil;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.recyclerview.widget.GridLayoutManager;

import kz.qurity.mdm.launcher.AdminReceiver;
import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.databinding.ActivityMainBinding;
import kz.qurity.mdm.launcher.databinding.DialogAccessibilityServiceBinding;
import kz.qurity.mdm.launcher.databinding.DialogAdministratorModeBinding;
import kz.qurity.mdm.launcher.databinding.DialogEnterPasswordBinding;
import kz.qurity.mdm.launcher.databinding.DialogFileDownloadingFailedBinding;
import kz.qurity.mdm.launcher.databinding.DialogAllFilesAccessBinding;
import kz.qurity.mdm.launcher.databinding.DialogHistorySettingsBinding;
import kz.qurity.mdm.launcher.databinding.DialogMiuiPermissionsBinding;
import kz.qurity.mdm.launcher.databinding.DialogOverlaySettingsBinding;
import kz.qurity.mdm.launcher.databinding.DialogPermissionsBinding;
import kz.qurity.mdm.launcher.databinding.DialogSystemSettingsBinding;
import kz.qurity.mdm.launcher.databinding.DialogUnknownSourcesBinding;
import kz.qurity.mdm.launcher.helper.AdminPasswordManager;
import kz.qurity.mdm.launcher.helper.ApnBootstrapManager;
import kz.qurity.mdm.launcher.helper.CertInstaller;
import kz.qurity.mdm.launcher.helper.ConfigUpdater;
import kz.qurity.mdm.launcher.helper.CryptoHelper;
import kz.qurity.mdm.launcher.helper.DialogStyleHelper;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.Application;
import kz.qurity.mdm.launcher.json.RemoteFile;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.pro.KioskCommandPolicy;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.pro.service.CheckForegroundAppAccessibilityService;
import kz.qurity.mdm.launcher.pro.service.CheckForegroundApplicationService;
import kz.qurity.mdm.launcher.pro.worker.DetailedInfoWorker;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.server.UnsafeOkHttpClient;
import kz.qurity.mdm.launcher.service.LocationService;
import kz.qurity.mdm.launcher.service.PluginApiService;
import kz.qurity.mdm.launcher.service.ServiceHelper;
import kz.qurity.mdm.launcher.service.StatusControlService;
import kz.qurity.mdm.launcher.task.GetServerConfigTask;
import kz.qurity.mdm.launcher.util.StorageHelper;
import kz.qurity.mdm.launcher.util.AccessibilityServiceHelper;
import kz.qurity.mdm.launcher.util.AppInfo;
import kz.qurity.mdm.launcher.util.AppLaunchPolicy;
import kz.qurity.mdm.launcher.util.BackgroundRunner;
import kz.qurity.mdm.launcher.util.CrashLoopProtection;
import kz.qurity.mdm.launcher.util.DeviceInfoProvider;
import kz.qurity.mdm.launcher.util.ImageLoader;
import kz.qurity.mdm.launcher.util.BlockedAppToast;
import kz.qurity.mdm.launcher.util.InstallUtils;
import kz.qurity.mdm.launcher.util.LostModePolicy;
import kz.qurity.mdm.launcher.util.PreferenceLogger;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.SystemUtils;
import kz.qurity.mdm.launcher.util.Utils;
import kz.qurity.mdm.launcher.worker.PushNotificationWorker;
import kz.qurity.mdm.launcher.worker.ScheduledAppUpdateWorker;
import kz.qurity.mdm.launcher.worker.SendDeviceInfoWorker;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.FutureTarget;
import com.bumptech.glide.request.RequestOptions;

import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import okhttp3.Cache;
import okhttp3.OkHttpClient;
import okhttp3.Request;
public class MainActivity
        extends BaseActivity
        implements View.OnLongClickListener, BaseAppListAdapter.OnAppChooseListener,
        BaseAppListAdapter.SwitchAdapterListener, View.OnClickListener,
        ConfigUpdater.UINotifier {
    public static final String TAG = "DEBUG";
    private static final int PERMISSIONS_REQUEST = 1000;

    private ActivityMainBinding binding;
    private SettingsHelper settingsHelper;

    private Dialog fileNotDownloadedDialog;
    private DialogFileDownloadingFailedBinding dialogFileDownloadingFailedBinding;

    private Dialog enterPasswordDialog;
    private DialogEnterPasswordBinding dialogEnterPasswordBinding;

    private Dialog overlaySettingsDialog;
    private DialogOverlaySettingsBinding dialogOverlaySettingsBinding;

    private Dialog allFilesAccessDialog;
    private DialogAllFilesAccessBinding dialogAllFilesAccessBinding;

    private Dialog historySettingsDialog;
    private DialogHistorySettingsBinding dialogHistorySettingsBinding;

    private Dialog miuiPermissionsDialog;
    private DialogMiuiPermissionsBinding dialogMiuiPermissionsBinding;

    private Dialog unknownSourcesDialog;
    private DialogUnknownSourcesBinding dialogUnknownSourcesBinding;

    private Dialog administratorModeDialog;
    private DialogAdministratorModeBinding dialogAdministratorModeBinding;

    private Dialog accessibilityServiceDialog;
    private DialogAccessibilityServiceBinding dialogAccessibilityServiceBinding;

    private Dialog systemSettingsDialog;
    private DialogSystemSettingsBinding dialogSystemSettingsBinding;

    private Dialog permissionsDialog;
    private DialogPermissionsBinding dialogPermissionsBinding;

    private Handler handler = new Handler();
    private View applicationNotAllowed;
    private View lockScreen;

    /**
     * Пакет, ради сообщения «Доступ запрещён» был поднят лаунчер (см. {@link #handleBlockedApp}).
     *
     * <p>Пока значение не {@code null}, {@code showContent()} не уходит на системный рабочий стол
     * и не меняет режим лаунчера — иначе сообщение исчезло бы, не успев появиться.
     */
    private String pendingBlockedPackage;

    /**
     * Показ тоста «Доступ запрещён» завершён: активити можно уводить на рабочий стол
     * ({@link #hideApplicationNotAllowed()}).
     *
     * <p>Зачем флаг. Активити поднимается ради того, чтобы тост показался (Android 11+ блокирует
     * кастомные тосты от пакета не в foreground), и <b>уходит на рабочий стол сразу после показа</b>.
     * Возврат ждёт этот флаг, а не «нет блокировки»: пользователь должен вернуться ровно один раз,
     * а повторный приход блокировки (например, возврат HOME на «не получилось вернуться») не должен
     * приводить к новому «залпу» тоста.
     */
    private boolean blockToastHandled;

    /**
     * Сколько держать «Доступ запрещён» перед возвратом на штатный лаунчер (режим
     * {@code runDefaultLauncher}): пользователь должен успеть прочитать причину.
     */
    private static final long BLOCK_OVERLAY_VISIBLE_MS = 4000L;

    /**
     * Автоматическое скрытие «Доступ запрещён»: по истечении {@link #BLOCK_OVERLAY_VISIBLE_MS}
     * возвращает пользователя на рабочий стол — штатный лаунчер («Запускать с другим лаунчером»)
     * либо сам Qurity MDM (киоск). См. {@link #hideApplicationNotAllowed()}.
     */
    private final Runnable hideBlockOverlayRunnable = new Runnable() {
        @Override
        public void run() {
            hideApplicationNotAllowed();
        }
    };

    /**
     * Показывается ли в данный момент экран блокировки (LockActivity для API 28+).
     *
     * <p>Нужен для идемпотентности {@link #showLockScreen()}: без этого флага каждый
     * {@code updateConfig()} → {@code onConfigUpdateComplete()} → {@code showContent()} запускал
     * новую {@link LockActivity}, система упиралась в лимит «too many start request»
     * ({@code ActivityTaskManager: executeRequest failed}) и экран блокировки мигал.
     */
    private boolean lockScreenShown = false;

    /**
     * Защита от рекурсивной обработки {@code ACTION_LOST_MODE}: сигнал доставляется синхронно
     * (LocalBroadcastManager), и если обработчик сам отправит {@code ACTION_LOST_MODE}, он вернётся
     * в тот же ресивер. Дефект 2026-12-31 (RF8N90KMN9J): цикл «broadcast → showLostModeScreen →
     * broadcast» вызвал шторм логов и ANR. Флаг делает повторный вход невозможным на уровне ресивера.
     */
    private boolean handlingLostModeBroadcast = false;

    /**
     * Метка времени последнего старта Lost-экрана (мс). Нужна как жёсткий предохранитель цикла
     * «LockActivity завершилась → onActivityResult → showLostModeScreen → новый LockActivity → …»:
     * даже если такой цикл возникнет, повторный старт чаще, чем раз в {@link #LOST_RESTART_DEBOUNCE_MS},
     * не выполняется. Дефект 2026-12-31 (RF8N90KMN9J): цикл дал шторм 112k записей логов за 22 минуты.
     */
    private long lastLostScreenStartAt = 0L;

    /**
     * Минимальный интервал между повторными стартами Lost-экрана (предохранитель цикла).
     * Небольшой (500 мс): старт `LockActivity` под `lockTaskMode="always"` система иногда «отбрасывает»
     * при активном переходе, и нужен быстрый повтор — иначе экран появляется с 5–6 попыток (S6).
     * Значение достаточно, чтобы разорвать цикл-шторм, но не мешает штатному повтору.
     */
    private static final long LOST_RESTART_DEBOUNCE_MS = 500L;

    private SharedPreferences preferences;


    /**
     * Direct Boot: {@code true}, если Activity запущена в locked-режиме (CE-хранилище недоступно).
     * В этом случае тяжёлая инициализация откладывается до {@code ACTION_USER_UNLOCKED}.
     */
    private boolean waitingForUnlock = false;

    /** Ресивер, ожидающий разблокировки пользователя (Direct Boot). */
    private BroadcastReceiver unlockReceiver;

    private MainAppListAdapter mainAppListAdapter;
    private BottomAppListAdapter bottomAppListAdapter;
    private int spanCount;

    private static boolean configInitialized = false;
    // This flag is used to exit kiosk to avoid looping in onResume()
    private static boolean interruptResumeFlow = false;
    private static final int BOOT_DURATION_SEC = 120;
    private static final int PAUSE_BETWEEN_AUTORUNS_SEC = 5;
    private boolean sendDeviceInfoScheduled = false;
    // This flag notifies "download error" dialog what we're downloading: application or file
    // We cannot send this flag as the method parameter because dialog calls MainActivity methods
    private boolean downloadingFile = false;

    private int kioskUnlockCounter = 0;

    private boolean configFault = false;

    private boolean needSendDeviceInfoAfterReconfigure = false;
    private boolean needRedrawContentAfterReconfigure = false;
    private boolean orientationLocked = false;

    private int REQUEST_CODE_GPS_STATE_CHANGE = 1;

    /** Код запроса запуска экрана блокировки (LockActivity). */
    private static final int REQUEST_CODE_LOCK_ACTIVITY = 21;

    // This flag is used by the broadcast receiver to determine what to do if it gets a policy violation report
    private boolean isBackground;

    private int lastNetworkType;

    private ConfigUpdater configUpdater = new ConfigUpdater();

    /** Режим масштабирования обоев (аналог Picasso .centerCrop() + .resize()). */
    private static final RequestOptions WALLPAPER_HOME_OPTIONS = new RequestOptions()
            .centerCrop()
            .diskCacheStrategy(DiskCacheStrategy.ALL);

    private static final String PREF_LAST_HOME_FILENAME = "PREF_LAST_HOME_FILENAME";

    private static final String PREF_LAST_LOCK_FILENAME = "PREF_LAST_LOCK_FILENAME";

    private static final String WALLPAPER_CACHE_DIR = "wallpaper_cache";

    // Режимы смены обоев (из конфигурации сервера)
    public static final String WALLPAPER_MODE_NONE = "NONE";
    public static final String WALLPAPER_MODE_HOME = "HOME";
    public static final String WALLPAPER_MODE_LOCK = "LOCK";
    public static final String WALLPAPER_MODE_BOTH = "BOTH";

    /**
     * Возвращает путь к локальному файлу обоев.
     */
    private File getWallpaperCacheFile(String filename) {
        File cacheDir = new File(getFilesDir(), WALLPAPER_CACHE_DIR);
        if (!cacheDir.exists()) {
            cacheDir.mkdirs();
        }
        return new File(cacheDir, filename);
    }

    /**
     * Сохраняет bitmap в локальный файл.
     */
    private boolean saveWallpaperToLocalFile(android.graphics.Bitmap bitmap, String filename) {
        try {
            File file = getWallpaperCacheFile(filename);
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(file)) {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, fos);
            }
            Log.d("Wallpaper", "Saved wallpaper to local file: " + file.getAbsolutePath());
            return true;
        } catch (Exception e) {
            Log.e("Wallpaper", "Failed to save wallpaper to local file", e);
            return false;
        }
    }

    /**
     * Загружает bitmap из локального файла.
     */
    private android.graphics.Bitmap loadWallpaperFromLocalFile(String filename) {
        try {
            File file = getWallpaperCacheFile(filename);
            if (!file.exists()) {
                Log.d("Wallpaper", "Local wallpaper file not found: " + file.getAbsolutePath());
                return null;
            }
            android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bitmap != null) {
                Log.d("Wallpaper", "Loaded wallpaper from local file: " + file.getAbsolutePath());
            }
            return bitmap;
        } catch (Exception e) {
            Log.e("Wallpaper", "Failed to load wallpaper from local file", e);
            return null;
        }
    }



    /**
     * Сообщения администратора (Этап 1): показ диалогом в лаунчере.
     *
     * <p>Лаунчер — HOME-приложение киоска, поэтому диалог здесь видит пользователь почти всегда;
     * отдельный ресивер нужен, чтобы не смешивать приём сообщений с логикой команд.
     */
    private final BroadcastReceiver messageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !Const.ACTION_SHOW_MESSAGE.equals(intent.getAction())) {
                return;
            }
            MessageDialogHelper.show(MainActivity.this, intent.getStringExtra(Const.EXTRA_MESSAGE_ID));
        }
    };

    private BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive( Context context, Intent intent ) {
            // Ресивер обязан быть «неубиваемым»: исключение здесь ловит default-uncaught-обработчик
            // и завершает процесс (System.exit(0)) — лаунчер перезапускается.
            try {
            String action = intent != null ? intent.getAction() : null;
            if (action == null) {
                return;
            }
            switch ( action ) {
                case Const.ACTION_UPDATE_CONFIGURATION:
                    RemoteLogger.log(context, Const.LOG_DEBUG, "Update configuration by MainActivity");
                    updateConfig(false);
                    break;
                case Const.ACTION_HIDE_SCREEN:
                    // Решение «куда вернуть» и показ сообщения — в showBlockedApp()/handleBlockedApp()
                    // (при runDefaultLauncher возврат идёт на штатный лаунчер, а не в Qurity MDM).
                    // Возврат на рабочий стол выполняется отдельно (hideBlockedAppToast) — только
                    // когда показ состоялся: по выходу из диалога пароля администратора возврата быть
                    // не должно (иначе меню закрывалось бы сразу после открытия).
                    handleBlockedApp(intent.getStringExtra(Const.PACKAGE_NAME));
                    break;

                case Const.ACTION_DISABLE_BLOCK_WINDOW:
                    if ( applicationNotAllowed != null) {
                        applicationNotAllowed.setVisibility(View.GONE);
                    }
                    break;

                case Const.ACTION_EXIT:
                    finish();
                    break;

                case Const.ACTION_KIOSK_MODE:
                    // Команда сервера (enableKiosk/disableKiosk — действия геозон G5): локальный
                    // флаг «киоск требуется» уже выставлен в PushNotificationProcessor, здесь
                    // применяем ту же политику, что и при отрисовке рабочего стола.
                    applyKioskMode(ProUtils.kioskModeRequired(MainActivity.this));
                    break;

                case Const.ACTION_POLICY_VIOLATION:
                    if (isBackground) {
                        // If we're in the background, let's bring Qurity MDM to top and the notification will be raised in onResume
                        Intent restoreLauncherIntent = new Intent(context, MainActivity.class);
                        restoreLauncherIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        context.startActivity(restoreLauncherIntent);
                    } else {
                        // Calling startActivity always calls onPause / onResume which is not what we want
                        // So just show dialog if it isn't already shown
                        if (systemSettingsDialog == null || !systemSettingsDialog.isShowing()) {
                            notifyPolicyViolation(intent.getIntExtra(Const.POLICY_VIOLATION_CAUSE, 0));
                        }
                    }
                    break;

                case LockActivity.RESULT_UNLOCKED:
                    // Разблокировка: закрываем LockActivity и возвращаем лаунчер на передний план
                    onUnlockCompleted();
                    break;
                case Const.ACTION_LOST_MODE:
                    // Режим «Потеряно» включён: показываем экран потери с контактами для возврата.
                    // Проверяем конфигурацию ещё раз (сигнал мог прийти с опозданием).
                    // Защита от повторного входа: showLostModeScreen() может отправить broadcast
                    // (ACTION_LOST_MODE_REFRESH), а не ACTION_LOST_MODE; но если сигнал придёт
                    // снова синхронно — не зацикливаемся (дефект 2026-12-31).
                    if (!handlingLostModeBroadcast
                            && LostModePolicy.isActive(settingsHelper != null ? settingsHelper.getConfig() : null)) {
                        handlingLostModeBroadcast = true;
                        try {
                            showLostModeScreen();
                        } finally {
                            handlingLostModeBroadcast = false;
                        }
                    }
                    break;
            }

            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "MainActivity receiver error: " + e.getMessage());
                e.printStackTrace();
            }
        }
    };

    private final BroadcastReceiver stateChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Ресивер обязан быть «неубиваемым»: default-uncaught-обработчик MainActivity
            // завершает процесс (System.exit(0)) при любом исключении.
            try {
            // Log new connection type
            if (intent != null && ConnectivityManager.CONNECTIVITY_ACTION.equals(intent.getAction())) {
                ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkInfo activeNetwork = cm != null ? cm.getActiveNetworkInfo() : null;
                if (null != activeNetwork) {
                    if (lastNetworkType != activeNetwork.getType()) {
                        lastNetworkType = activeNetwork.getType();
                        RemoteLogger.log(MainActivity.this, Const.LOG_DEBUG, "Network type changed: " + activeNetwork.getTypeName());
                    }
                } else {
                    if (lastNetworkType != -1) {
                        lastNetworkType = -1;
                        RemoteLogger.log(MainActivity.this, Const.LOG_DEBUG, "Network connection lost");
                    }
                }
            }

            try {
                applyEarlyPolicies(settingsHelper.getConfig());
            } catch (Exception e) {
            }
            } catch (Throwable e) {
                RemoteLogger.log(MainActivity.this, Const.LOG_WARN,
                        "State change receiver error: " + e.getMessage());
            }
        }
    };

    private ImageView exitView;
    private ImageView infoView;
    private ImageView updateView;

    private View statusBarView;
    private View rightToolbarView;

    private boolean firstStartAfterProvisioning = false;

    @Override
    protected void onCreate( Bundle savedInstanceState ) {
        super.onCreate( savedInstanceState );

        Intent intent = getIntent();
        Log.d(Const.LOG_TAG, "MainActivity started" + (intent != null && intent.getAction() != null ?
                ", action: " + intent.getAction() : ""));
        if (intent != null && "android.app.action.PROVISIONING_SUCCESSFUL".equalsIgnoreCase(intent.getAction())) {
            firstStartAfterProvisioning = true;
        }

        // Direct Boot (API 24+): если устройство ещё не разблокировано, CE-хранилище недоступно.
        // Проверку делаем ДО любых обращений к CE (например, CrashLoopProtection читает SharedPreferences).
        // Показываем экран ожидания и выполняем полную инициализацию после USER_UNLOCKED.
        // До разблокировки доступны только device-protected storage (настройки, локальная БД).
        if (!StorageHelper.isUserUnlocked(this)) {
            // Direct Boot: регистрируем reset-token ДО любых CE-обращений и ДО показа экрана
            // ожидания. Это нужно, чтобы команда «Сброс пин-кода» работала в locked-режиме:
            // снятие пароля выполняется через resetPasswordWithToken и CE не требует.
            try {
                Utils.initPasswordReset(this);
            } catch (Exception e) {
                Log.w(Const.LOG_TAG, "Failed to init password reset in locked mode", e);
            }
            showWaitingForUnlock();
            return;
        }

        if (CrashLoopProtection.isCrashLoopDetected(this)) {
            Toast.makeText(MainActivity.this, R.string.fault_loop_detected, Toast.LENGTH_LONG).show();
            return;
        }

        // Disable crashes to avoid "select a launcher" popup
        // Crashlytics will show an exception anyway!
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                e.printStackTrace();

                ProUtils.sendExceptionToCrashlytics(e);

                // ВАЖНО: логируем факт падения в удалённый лог (с текстом и стеком) — иначе
                // разовая ошибка фонового потока приводит лишь к перезапуску лаунчера
                // ("Crash registered once" → System.exit(0)) и не оставляет диагностики.
                try {
                    StringWriter sw = new StringWriter();
                    e.printStackTrace(new PrintWriter(sw));
                    String stackTrace = sw.toString();
                    if (stackTrace.length() > 2000) {
                        stackTrace = stackTrace.substring(0, 2000) + "...";
                    }
                    RemoteLogger.log(MainActivity.this, Const.LOG_ERROR,
                            "Uncaught exception on thread " + t.getName() + ": " + stackTrace);
                } catch (Throwable ignored) {
                    // Логирование не должно мешать обработке падения
                }

                CrashLoopProtection.registerFault(MainActivity.this);
                // Restart launcher if there's a launcher restarter (and we're not in a crash loop)
                if (!CrashLoopProtection.isCrashLoopDetected(MainActivity.this)) {
                    Intent intent = getPackageManager().getLaunchIntentForPackage(Const.LAUNCHER_RESTARTER_PACKAGE_ID);
                    if (intent != null) {
                        startActivity(intent);
                    }
                }
                finishAffinity();
                System.exit(0);
            }
        });

        // Crashlytics is not included in the open-source version
        ProUtils.initCrashlytics(this);

        if (BuildConfig.TRUST_ANY_CERTIFICATE) {
            InstallUtils.initUnsafeTrustManager();
        }

        // Запрет безопасного режима управляется конфигурацией (no_safe_boot, V42) и применяется
        // в ConfigUpdater.updatePolicies() (Utils.applySafeBootPolicy). Безусловный вызов убран:
        // он не учитывался в трекинге применённых ограничений и не давал снять политику.
        Utils.initPasswordReset(this);
        // APN применяется из конфигурации сервера в ConfigUpdater.updatePolicies()
        // (ApnPolicyManager): прежний прототип с жёстко заданной точкой доступа удалён.
        RemoteLogger.log(this, Const.LOG_INFO, "QMDM Launcher " + BuildConfig.VERSION_NAME + "-" + Utils.getLauncherVariant() + " started");

        InstallUtils.clearTempFiles(this);

        // Install the certificates (repeat the action from InitialSetupActivity because
        // the customer may wish to install new certificates without re-enrolling the device
        CertInstaller.installCertificatesFromAssets(this);

        DetailedInfoWorker.schedule(MainActivity.this);
        if (BuildConfig.ENABLE_PUSH) {
            PushNotificationWorker.schedule(MainActivity.this);
        }
        ScheduledAppUpdateWorker.schedule(MainActivity.this);

        // Prevent showing the lock screen during the app download/installation
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // ★ НОВОЕ: Рисуем фон под системными панелями (статус-бар и навигация)
         getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        );
        binding = DataBindingUtil.setContentView( this, R.layout.activity_main );
        showUpdateStatus( R.string.main_start_preparations, null );
        binding.setLoading( true );
        /// ////////////////////////////


        /// //////////////////////////////////////////

      //  preferences.edit()
      //          .putInt(Const.PREFERENCES_USAGE_STATISTICS, Const.PREFERENCES_OFF)
      //          .putInt(Const.PREFERENCES_ACCESSIBILITY_SERVICE, Const.PREFERENCES_OFF)
      //          .apply();
        ///////////////////////////////////////
        settingsHelper = SettingsHelper.getInstance( this );
        preferences = StorageHelper.storageContext(this).getSharedPreferences( Const.PREFERENCES, MODE_PRIVATE );
///     //////////////

        /// //////////////
        settingsHelper.setAppStartTime(System.currentTimeMillis());

        // Try to start services in onCreate(), this may fail, we will try again on each onResume.
        startServicesWithRetry();

        initReceiver();

        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        intentFilter.addAction(WifiManager.SUPPLICANT_CONNECTION_CHANGE_ACTION);
        intentFilter.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        registerReceiver(stateChangeReceiver, intentFilter);

        if (!getIntent().getBooleanExtra(Const.RESTORED_ACTIVITY, false)) {
            startAppsAtBoot();
        }

        settingsHelper.setMainActivityRunning(true);
    }
           //////////////////////////////////







           /**
     * Direct Boot: экран ожидания разблокировки устройства.
     *
     * <p>Вызывается из {@link #onCreate(Bundle)}, когда CE-хранилище ещё недоступно.
     * Показывает минимальный UI (без обращения к CE: конфигурация, обои, Glide, установка APK)
     * и регистрирует приём {@code ACTION_USER_UNLOCKED}, после которого выполняется полная
     * инициализация (см. {@link #onUserUnlocked()}).
     */
    private void showWaitingForUnlock() {
        Log.i(Const.LOG_TAG, "MainActivity: device is locked (Direct Boot), showing waiting screen");
        waitingForUnlock = true;

        if (binding == null) {
            binding = DataBindingUtil.setContentView(this, R.layout.activity_main);
        }
        try {
            showUpdateStatus(R.string.main_start_preparations, null);
            binding.setLoading(true);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to set waiting screen content", e);
        }

        registerUnlockReceiver();

        // ВАЖНО (Direct Boot): поднимаем push-канал (MQTT) прямо из Activity.
        // Запуск foreground-сервиса из BroadcastReceiver (LOCKED_BOOT_COMPLETED) на многих
        // прошивках (в частности Samsung) блокируется системой, а Activity в locked-режиме
        // видима (она HOME-лаунчер) — отсюда запуск сервисов разрешён.
        // Все CE-зависимые шаги внутри startServices() отложены guard'ами.
        startPushChannelWhileLocked();
    }

    /**
     * Запускает сервисы (в первую очередь MQTT) в locked-режиме.
     *
     * <p>Нужно, чтобы команды с сервера (reboot, смена конфигурации) доходили до устройства
     * ещё до разблокировки. Настройки (baseUrl, pushOptions, deviceId) читаются из
     * device-protected storage, поэтому операция безопасна.
     */
    private void startPushChannelWhileLocked() {
        try {
            settingsHelper = SettingsHelper.getInstance(this);
            if (settingsHelper == null || !settingsHelper.isConfigured(this)) {
                Log.i(Const.LOG_TAG, "Locked mode: device is not configured yet, skipping push channel start");
                return;
            }
            Log.i(Const.LOG_TAG, "Locked mode: starting push channel (MQTT)");
            ServiceHelper.startServices(this);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Locked mode: failed to start push channel", e);
        }
    }

    /** Регистрирует приём {@code ACTION_USER_UNLOCKED} на время locked-режима. */
    private void registerUnlockReceiver() {
        if (unlockReceiver != null) {
            return;
        }
        unlockReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                // Ресивер обязан быть «неубиваемым» (default-uncaught → System.exit(0)).
                try {
                    onUserUnlocked();
                } catch (Throwable e) {
                    Log.w(Const.LOG_TAG, "Unlock receiver error: " + e.getMessage());
                }
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
        filter.addAction(Intent.ACTION_USER_UNLOCKED);
        try {
            registerReceiver(unlockReceiver, filter);
            // Локальная копия — на случай, если система прислала broadcast до регистрации
            LocalBroadcastManager.getInstance(this).registerReceiver(unlockReceiver, filter);
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to register unlock receiver", e);
        }
    }

    /** Снимает приём {@code ACTION_USER_UNLOCKED}. */
    private void unregisterUnlockReceiver() {
        if (unlockReceiver == null) {
            return;
        }
        try {
            unregisterReceiver(unlockReceiver);
        } catch (Exception ignored) {
        }
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(unlockReceiver);
        } catch (Exception ignored) {
        }
        unlockReceiver = null;
    }

    /**
     * Direct Boot: пользователь разблокирован, CE-хранилище доступно.
     * Перезапускаем Activity, чтобы штатный {@link #onCreate(Bundle)} выполнил полную
     * инициализацию (конфигурация, WorkManager, обои, сервисы).
     */
    private void onUserUnlocked() {
        if (!waitingForUnlock) {
            return;
        }
        Log.i(Const.LOG_TAG, "MainActivity: user unlocked, restarting launcher init");
        waitingForUnlock = false;
        unregisterUnlockReceiver();
        // recreate() безопаснее, чем ручная повторная инициализация: гарантирует целостный
        // проход onCreate() без частично установленного состояния.
        recreate();
    }

    /// //////////////////////////
    // On some Android firmwares, onResume is called before onCreate, so the fields are not initialized
    // Here we initialize all required fields to avoid crash at startup
    private void reinitApp() {
        if (binding == null) {
            binding = DataBindingUtil.setContentView(this, R.layout.activity_main);
            showUpdateStatus(R.string.main_start_preparations, null);
            binding.setLoading(true);
        }

        if (settingsHelper == null) {
            settingsHelper = SettingsHelper.getInstance(this);
        }
        if (preferences == null) {
            preferences = StorageHelper.storageContext(this).getSharedPreferences(Const.PREFERENCES, MODE_PRIVATE);
        }
    }
///   ///////////////////

/// ////////////////////
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE_GPS_STATE_CHANGE) {
            // User changed GPS state, let's update location service
            startLocationServiceWithRetry();
        } else if (requestCode == REQUEST_CODE_LOCK_ACTIVITY) {
            // Экран блокировки закрылся. Явная разблокировка приходит с RESULT_UNLOCKED —
            // только тогда возвращаем лаунчер. Закрытие экрана по иным причинам (пересоздание,
            // смена конфигурации) НЕ означает разблокировку: не отправляем HOME (иначе в режиме
            // «Потеряно» возникала петля HOME ↔ Lost-экран — дефект 2026-12-31, RF8N90KMN9J).
            boolean unlocked = data != null && data.getBooleanExtra(LockActivity.RESULT_UNLOCKED, false);
            if (unlocked) {
                onUnlockCompleted();
            } else {
                lockScreenShown = false;
                RemoteLogger.log(this, Const.LOG_DEBUG, "Lock screen closed without unlock");
            }
        }
    }

    /**
     * Обработка разблокировки устройства: закрываем LockActivity (если ещё жива)
     * и, если блокировка снята, возвращаем MainActivity на передний план.
     *
     * <p>Раньше HOME-интент отправлялся всегда. Это давало петлю: HOME → MainActivity →
     * {@code showContent()} → {@code showLockScreen()} для устройства, которое всё ещё
     * заблокировано конфигурацией ({@code configurations.lock = true}), — экран мигал.
     */
    private void onUnlockCompleted() {
        Log.i("LockActivity", "Unlocked, restoring launcher");
        lockScreenShown = false;
        finishActivity(REQUEST_CODE_LOCK_ACTIVITY);
        ServerConfig cfg = settingsHelper != null ? settingsHelper.getConfig() : null;
        if (isLockRequiredByConfig()) {
            // Блокировка всё ещё действует (например, выключена только devices.locked) —
            // не «выкидываем» на рабочий стол, а возвращаем корректный экран блокировки.
            showLockScreen();
            return;
        }
        if (LostModePolicy.isActive(cfg)) {
            // Режим «Потеряно» (V66): экран потери показываем заново, HOME НЕ отправляем.
            // Иначе была петля: HOME → MainActivity.onResume → showContent → Lost-экран →
            // (LockActivity завершилась) onActivityResult → onUnlockCompleted → HOME → … (дефект 2026-12-31,
            // RF8N90KMN9J: домашний лаунчер и Lost-экран циклически сменяли друг друга).
            showLostModeScreen();
            return;
        }
        // Приложение уже на переднем плане (MainActivity в своей задаче);
        // HOME-интент нужен как подстраховка на прошивках с агрессивным task-менеджером.
        Utils.pressHomeWithDelay(this, 300);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isRecentsKeyBlocked(keyCode)) {
            Log.i(Const.LOG_TAG, "Recents key blocked by kiosk policy");
            return true; // событие поглощено — клавиша «Недавние» не срабатывает
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        if (isRecentsKeyBlocked(keyCode)) {
            return true;
        }
        return super.onKeyLongPress(keyCode, event);
    }

    /**
     * Нужно ли блокировать нажатие клавиши «Недавние» (обзор приложений).
     *
     * <p>Первичный механизм — {@code DevicePolicyManager.setLockTaskFeatures} без флага
     * {@code LOCK_TASK_FEATURE_OVERVIEW} (см. {@link ProUtils#startCosuKioskMode}). Этот перехват —
     * дополнительная защита для прошивок, где сама клавиша всё же доставляется приложению
     * (актуально при подписи системным сертификатом, когда доступны привилегированные жесты).
     *
     * <p>Блокируем только если: это клавиша APP_SWITCH, включён киоск-режим и в конфигурации
     * НЕ разрешена кнопка «Недавние» ({@code kioskRecents == false}).
     */
    private boolean isRecentsKeyBlocked(int keyCode) {
        if (keyCode != KeyEvent.KEYCODE_APP_SWITCH) {
            return false;
        }
        try {
            ServerConfig config = settingsHelper != null ? settingsHelper.getConfig() : null;
            if (config == null) {
                return false;
            }
            boolean kioskMode = config.getKioskMode() != null && config.getKioskMode();
            boolean recentsAllowed = config.getKioskRecents() != null && config.getKioskRecents();
            return kioskMode && !recentsAllowed;
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to check recents policy", e);
            return false;
        }
    }

    private void initReceiver() {
        IntentFilter intentFilter = new IntentFilter(Const.ACTION_UPDATE_CONFIGURATION);
        intentFilter.addAction(Const.ACTION_HIDE_SCREEN);
        intentFilter.addAction(Const.ACTION_EXIT);
        intentFilter.addAction(Const.ACTION_POLICY_VIOLATION);
        // Команда киоска (enableKiosk/disableKiosk): переключение режима по push от геозоны.
        intentFilter.addAction(Const.ACTION_KIOSK_MODE);
        // Режим «Потеряно» (V66): при активном режиме показать экран потери с контактами возврата.
        intentFilter.addAction(Const.ACTION_LOST_MODE);
        // Страховка: LockActivity уведомляет о разблокировке широковещательным интентом
        // (на случай, если результат onActivityResult не был доставлен).
        intentFilter.addAction(LockActivity.RESULT_UNLOCKED);
        LocalBroadcastManager.getInstance(this).registerReceiver(receiver, intentFilter);

        // Сообщения администратора (Этап 1): показываем диалогом в лаунчере.
        LocalBroadcastManager.getInstance(this).registerReceiver(messageReceiver,
                new IntentFilter(Const.ACTION_SHOW_MESSAGE));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // getIntent() намеренно НЕ перезаписываем: он определяет «пользователь открыл лаунчер
        // с иконки» (showContent → Utils.isLauncherIntent) и не должен терять это свойство.
        if (intent != null) {
            String blockedPackage = intent.getStringExtra(Const.EXTRA_BLOCKED_PACKAGE);
            if (blockedPackage != null) {
                handleBlockedApp(blockedPackage);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();

        isBackground = false;

        // Direct Boot: в locked-режиме CE-хранилище недоступно — никакой инициализации.
        if (waitingForUnlock || !StorageHelper.isUserUnlocked(this)) {
            return;
        }

        // On some Android firmwares, onResume is called before onCreate, so the fields are not initialized
        // Here we initialize all required fields to avoid crash at startup
        reinitApp();
        // Блокировка «приложение вне списка»: активити поднята, чтобы показать брендовый тост
        // (Android 11+ блокирует кастомные тосты от пакета не в foreground). Тост показан —
        // сразу возвращаем пользователя на рабочий стол, тост остаётся видимым (дефект 2026-12-24).
        if (blockToastHandled) {
            hideBlockedAppToast();
        }
        startServicesWithRetry();
        // ★ НОВОЕ: Обновляем системные обои при возврате в лаунчер
        refreshWallpaperIfNeeded();

        // Сообщения администратора (Этап 1): показываем накопившиеся (пришли push-ом, пока
        // лаунчер был перезапущен/не на экране). Показывается не более нескольких за заход.
        MessageDialogHelper.showPending(this);

        if (interruptResumeFlow) {
            interruptResumeFlow = false;
            return;
        }

        if (!BuildConfig.SYSTEM_PRIVILEGES) {
            if (firstStartAfterProvisioning) {
                firstStartAfterProvisioning = false;
                waitForProvisioning(10);
            } else {
                setDefaultLauncherEarly();
            }
        } else {
            setSelfAsDeviceOwner();
        }
    }
    private void refreshWallpaperIfNeeded() {
        try {
            ServerConfig config = settingsHelper.getConfig();
            if (config == null) return;

            // Обновляем только если НЕ используется URL из конфига
            if (config.getBackgroundImageUrl() == null ||
                    config.getBackgroundImageUrl().length() == 0) {
                loadSystemWallpaper();
            }
        } catch (Exception e) {
            Log.w("MainActivity", "Failed to refresh wallpaper", e);
        }
    }
    private void lockOrientation() {
        int orientation = getResources().getConfiguration().orientation;
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        Log.d(Const.LOG_TAG, "Lock orientation: orientation=" + orientation + ", rotation=" + rotation);
        if (orientation == Configuration.ORIENTATION_PORTRAIT) {
            setRequestedOrientation(rotation < Surface.ROTATION_180 ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT);
        } else {
            setRequestedOrientation(rotation < Surface.ROTATION_180 ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE);
        }
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        // Клавиша «Недавние» при включённом киоске и kioskRecents=false — поглощаем
        if (isRecentsKeyBlocked(keyCode)) {
            return true;
        }
        if (mainAppListAdapter != null && event.getAction() == KeyEvent.ACTION_UP) {
            if (!mainAppListAdapter.onKey(keyCode)) {
                if (bottomAppListAdapter != null) {
                    return bottomAppListAdapter.onKey(keyCode);
                }
            };
        }
        return super.onKeyUp(keyCode, event);
    }

    // Workaround against crash "App is in background" on Android 9: this is an Android OS bug
    // https://stackoverflow.com/questions/52013545/android-9-0-not-allowed-to-start-service-app-is-in-background-after-onresume
    private void startServicesWithRetry() {
        try {
            startServices();
        } catch (Exception e) {
            // Android OS bug!!!
            e.printStackTrace();

            // Repeat an attempt to start services after one second
            handler.postDelayed(new Runnable() {
                public void run() {
                    try {
                        startServices();
                    } catch (Exception e) {
                        // Still failed, now give up!
                        // startService may fail after resuming, but the service may be already running (there's a WorkManager)
                        // So if we get an exception here, just ignore it and hope the app will work further
                        e.printStackTrace();
                    }
                }
            }, 1000);
        }
    }

    private void startAppsAtBoot() {
        // Let's assume that we start within two minutes after boot
        // This should work even for slow devices
        long uptimeMillis = SystemClock.uptimeMillis();
        if (uptimeMillis > BOOT_DURATION_SEC * 1000) {
            return;
        }
        final ServerConfig config = settingsHelper.getConfig();
        if (config == null || config.getApplications() == null) {
            // First start
            return;
        }

        new BackgroundRunner<Void, Void, Void>() {
            @Override
            protected Void doInBackground(Void... voids) {
                boolean appStarted = false;
                for (Application application : config.getApplications()) {
                    if (application.isRunAtBoot()) {
                        // Delay start of each application to 5 sec
                        try {
                            Thread.sleep(PAUSE_BETWEEN_AUTORUNS_SEC * 1000);
                        } catch (InterruptedException e) {
                        }
                        Intent launchIntent = getPackageManager().getLaunchIntentForPackage(application.getPkg());
                        if (launchIntent != null) {
                            startActivity(launchIntent);
                            appStarted = true;
                        }
                    }
                }
                // Hide apps after start to avoid users confusion
                if (appStarted && !config.isAutostartForeground()) {
                    try {
                        Thread.sleep(PAUSE_BETWEEN_AUTORUNS_SEC * 1000);
                    } catch (InterruptedException e) {
                    }
                    // Notice: if MainActivity will be destroyed after running multiple apps at startup,
                    // we can get the looping here, because startActivity will create a new instance!
                    // That's why we put a boolean extra preventing apps from start
                    Intent intent = new Intent(MainActivity.this, MainActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    intent.putExtra(Const.RESTORED_ACTIVITY, true);
                    startActivity(intent);
                }

                return null;
            }
        }.execute();

    }

    // Does not seem to work, though. See the comment to SystemUtils.becomeDeviceOwner()
    private void setSelfAsDeviceOwner() {
        // We set self as device owner each time so we could trace errors if device owner setup fails
        if (Utils.isDeviceOwner(this)) {
            checkAndStartLauncher();
            return;
        }

        new BackgroundRunner<Void, Void, Void>() {
            @Override
            protected Void doInBackground(Void... voids) {
                if (!SystemUtils.becomeDeviceOwnerByCommand(MainActivity.this)) {
                    SystemUtils.becomeDeviceOwnerByXmlFile(MainActivity.this);
                };
                return null;
            }

            @Override
            protected void onPostExecute(Void v) {
                setDefaultLauncherEarly();
            }
        }.execute();
    }

    private void startServices() {
        // Программное включение своего accessibility-сервиса (B3): без него не выполнится
        // «снимок экрана». Проверяем при каждом старте лаунчера, а не только при загрузке, —
        // на многих устройствах MDM-лаунчер стартует как HOME, и BOOT_COMPLETED-путь
        // может не выполняться вовсе.
        AccessibilityServiceHelper.ensureEnabled(this);

        // Foreground apps checks are not available in a free version: services are the stubs
            if (preferences.getInt(Const.PREFERENCES_USAGE_STATISTICS, Const.PREFERENCES_OFF) == Const.PREFERENCES_ON) {
            startService(new Intent(MainActivity.this, CheckForegroundApplicationService.class));
        }
        if (preferences.getInt(Const.PREFERENCES_ACCESSIBILITY_SERVICE, Const.PREFERENCES_OFF) == Const.PREFERENCES_ON) {
            startService(new Intent(MainActivity.this, CheckForegroundAppAccessibilityService.class));
        }
        startService(new Intent(MainActivity.this, StatusControlService.class));

        // Moved to onResume!
        // https://stackoverflow.com/questions/51863600/java-lang-illegalstateexception-not-allowed-to-start-service-intent-from-activ
        startService(new Intent(MainActivity.this, PluginApiService.class));

        // Send pending logs to server
        RemoteLogger.sendLogsToServer(MainActivity.this);

        // APN из QR развёртывания: повтор, пока конфигурация не получена. Страховка от «телефония
        // ещё не готова» на первой синхронизации и от перезагрузки до неё (memory-bank/plan-qr-apn.md
        // §3.2). В фоне: применение APN резолвит прокси (сетевой вызов); вызов идемпотентен.
        if (settingsHelper.getConfig() == null) {
            final Context appContext = getApplicationContext();
            BackgroundRunner.run(new Runnable() {
                @Override
                public void run() {
                    ApnBootstrapManager.apply(appContext);
                }
            });
        }

    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           String[] permissions, int[] grantResults) {
        if (requestCode == PERMISSIONS_REQUEST) {
            if (Utils.isDeviceOwner(this)) {
                // Even in device owner mode, if "Ask for location" is requested by the admin,
                // let's ask permissions (so do nothing here, fall through)
                if (settingsHelper.getConfig() == null || !ServerConfig.APP_PERMISSIONS_ASK_ALL.equals(settingsHelper.getConfig().getAppPermissions()) &&
                        !ServerConfig.APP_PERMISSIONS_ASK_LOCATION.equals(settingsHelper.getConfig().getAppPermissions())) {
                    // This may be called on Android 10, not sure why; just continue the flow
                    Log.i(Const.LOG_TAG, "Called onRequestPermissionsResult: permissions=" + Arrays.toString(permissions) +
                            ", grantResults=" + Arrays.toString(grantResults));
                    super.onRequestPermissionsResult(requestCode, permissions, grantResults);
                    return;
                }
            }

            boolean locationDisabled = false;
            for (int n = 0; n < permissions.length; n++) {
                if (permissions[n].equals(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    if (grantResults[n] != PackageManager.PERMISSION_GRANTED) {
                        // The user didn't allow to determine location, this is not critical, just ignore it
                        preferences.edit().putInt(Const.PREFERENCES_DISABLE_LOCATION, Const.PREFERENCES_ON).commit();
                        locationDisabled = true;
                    }
                }
            }

            boolean requestPermissions = false;
            for (int n = 0; n < permissions.length; n++) {
                if (grantResults[n] != PackageManager.PERMISSION_GRANTED) {
                    if (permissions[n].equals(Manifest.permission.ACCESS_BACKGROUND_LOCATION) &&
                            (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || locationDisabled)) {
                        // Background location is not available on Android 9 and below
                        // Also we don't need to grant background location permission if we don't grant location at all
                        continue;
                    }

                    if (permissions[n].equals(Manifest.permission.ACCESS_FINE_LOCATION) &&
                            locationDisabled) {
                        // Skip fine location permission if user intentionally disabled it
                        continue;
                    }

                    // Let user know that he need to grant permissions
                     requestPermissions = true;
                }
            }

            if (requestPermissions) {
                createAndShowPermissionsDialog();
            }
        }
    }

    // AdminReceiver may be called later than onCreate() and onResume()
    // so the launcher setup and other methods requiring device owner permissions may fail
    // Here we wait up to 10 seconds until the app gets the device owner permissions
    private void waitForProvisioning(int attempts) {
        if (Utils.isDeviceOwner(this) || attempts <= 0) {
            setDefaultLauncherEarly();
        } else {
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    waitForProvisioning(attempts - 1);
                }
            }, 1000);
        }
    }

    private void setDefaultLauncherEarly() {
        ServerConfig config = SettingsHelper.getInstance(this).getConfig();
        if (BuildConfig.SET_DEFAULT_LAUNCHER_EARLY && config == null && Utils.isDeviceOwner(this)) {
            // At first start, temporarily set Qurity MDM as a default launcher
            // to prevent the user from clicking Home to stop running Qurity MDM
            String defaultLauncher = Utils.getDefaultLauncher(this);

            // As per the documentation, setting the default preferred activity should not be done on the main thread
            new BackgroundRunner<Void, Void, Void>() {
                @Override
                protected Void doInBackground(Void... voids) {
                    if (!getPackageName().equalsIgnoreCase(defaultLauncher)) {
                        Utils.setDefaultLauncher(MainActivity.this);
                    }
                    return null;
                }

                @Override
                protected void onPostExecute(Void v) {
                    checkAndStartLauncher();
                }
            }.execute();
            return;
        }
        checkAndStartLauncher();
    }

    private void checkAndStartLauncher() {

        boolean deviceOwner = Utils.isDeviceOwner(this);
        preferences.edit().putInt(Const.PREFERENCES_DEVICE_OWNER, deviceOwner ?
            Const.PREFERENCES_ON : Const.PREFERENCES_OFF).commit();

        int miuiPermissionMode = preferences.getInt(Const.PREFERENCES_MIUI_PERMISSIONS, -1);
        if (miuiPermissionMode == -1) {
            preferences.
                    edit().
                    putInt( Const.PREFERENCES_MIUI_PERMISSIONS, Const.PREFERENCES_ON ).
                    commit();
            if (checkMiuiPermissions(Const.MIUI_PERMISSIONS)) {
                // Permissions dialog opened, break the flow!
                return;
            }
        }

        int miuiDeveloperMode = preferences.getInt(Const.PREFERENCES_MIUI_DEVELOPER, -1);
        if (miuiDeveloperMode == -1) {
            preferences.
                    edit().
                    putInt( Const.PREFERENCES_MIUI_DEVELOPER, Const.PREFERENCES_ON ).
                    commit();
            if (checkMiuiPermissions(Const.MIUI_DEVELOPER)) {
                // Permissions dialog opened, break the flow!
                return;
            }
        }

        int miuiOptimizationMode = preferences.getInt(Const.PREFERENCES_MIUI_OPTIMIZATION, -1);
        if (miuiOptimizationMode == -1) {
            preferences.
                    edit().
                    putInt( Const.PREFERENCES_MIUI_OPTIMIZATION, Const.PREFERENCES_ON ).
                    commit();
            if (checkMiuiPermissions(Const.MIUI_OPTIMIZATION)) {
                // Permissions dialog opened, break the flow!
                return;
            }
        }

        int unknownSourceMode = preferences.getInt(Const.PREFERENCES_UNKNOWN_SOURCES, -1);
        if (!deviceOwner && unknownSourceMode == -1) {
            if (checkUnknownSources()) {
                preferences.
                        edit().
                        putInt( Const.PREFERENCES_UNKNOWN_SOURCES, Const.PREFERENCES_ON ).
                        commit();
            } else {
                return;
            }
        }

        int administratorMode = preferences.getInt( Const.PREFERENCES_ADMINISTRATOR, - 1 );
//        RemoteLogger.log(this, Const.LOG_DEBUG, "Saved device admin state: " + administratorMode);
        if ( administratorMode == -1 ) {
            if (checkAdminMode()) {
                RemoteLogger.log(this, Const.LOG_DEBUG, "Saving device admin state as 1 (TRUE)");
                preferences.
                        edit().
                        putInt( Const.PREFERENCES_ADMINISTRATOR, Const.PREFERENCES_ON ).
                        commit();
            } else {
                return;
            }
        }

        int overlayMode = preferences.getInt( Const.PREFERENCES_OVERLAY, - 1 );
        if (ProUtils.isPro() && overlayMode == -1 && needRequestOverlay()) {
            if ( checkAlarmWindow() ) {
                preferences.
                        edit().
                        putInt( Const.PREFERENCES_OVERLAY, Const.PREFERENCES_ON ).
                        commit();
            } else {
                return;
            }
        }

        int usageStatisticsMode = preferences.getInt( Const.PREFERENCES_USAGE_STATISTICS, - 1 );
        if (ProUtils.isPro() && usageStatisticsMode == -1 && needRequestUsageStats()) {
            if ( checkUsageStatistics() ) {
                preferences.
                        edit().
                        putInt( Const.PREFERENCES_USAGE_STATISTICS, Const.PREFERENCES_ON ).
                        commit();

                // If usage statistics is on, there's no need to turn on accessibility services
                preferences.
                        edit().
                        putInt( Const.PREFERENCES_ACCESSIBILITY_SERVICE, Const.PREFERENCES_OFF ).
                        commit();
            } else {
                return;
            }
        }

        int accessibilityService = preferences.getInt( Const.PREFERENCES_ACCESSIBILITY_SERVICE, - 1 );
        // Check the same condition as for usage stats here
        // because accessibility is used as a secondary condition when usage stats is not available
        if (ProUtils.isPro() && accessibilityService == -1 && needRequestUsageStats()) {
            if ( checkAccessibilityService() ) {
                preferences.
                        edit().
                        putInt( Const.PREFERENCES_ACCESSIBILITY_SERVICE, Const.PREFERENCES_ON ).
                        commit();
            } else {
                // Программное включение своего accessibility-сервиса (B3). Диалог ниже —
                // резервный путь: он нужен только там, где приложение не получило
                // WRITE_SECURE_SETTINGS при развёртывании и записать настройку не может.
                // Снимок экрана без включённого сервиса невозможен, поэтому «просто пропустить»
                // нельзя — если включить не удалось и функция нужна, спрашиваем пользователя.
                if (AccessibilityServiceHelper.ensureEnabled(this)) {
                    Log.i(Const.LOG_TAG, "Accessibility service enabled programmatically");
                    preferences.
                            edit().
                            putInt( Const.PREFERENCES_ACCESSIBILITY_SERVICE, Const.PREFERENCES_ON ).
                            commit();
                } else {
                    createAndShowAccessibilityServiceDialog();
                    return;
                }
            }
        }

        if (settingsHelper != null && settingsHelper.getConfig() != null && settingsHelper.getConfig().getLockStatusBar() != null && settingsHelper.getConfig().getLockStatusBar()) {
            // If the admin requested status bar lock (may be required for some early Samsung devices), block the status bar and right bar (App list) expansion
           ProUtils.disableStatusBar(true, this);
            statusBarView = ProUtils.preventStatusBarExpansion(this);
            rightToolbarView = ProUtils.preventApplicationsList(this);
        }else {
            ProUtils.disableStatusBar(false, this);
        }

        // Фаза 2: само-восстановление. Если процесс погиб на экране блокировки, снимаем
        // «залипшее» ограничение «запрет чужих окон» (кроме случая, когда его требует конфигурация).
        ProUtils.clearTransientWindowRestriction(this);

        if (checkAllFilesAccess()) {
            return;
        }
        createApplicationNotAllowedScreen();
        createLockScreen();
        // Лаунчер мог быть поднят ТОЛЬКО ради сообщения «Доступ запрещён» (blockUnlistedApps):
        // показываем его и запоминаем пакет, чтобы showContent() не увёл экран раньше времени.
        // При runDefaultLauncher возврат на штатный рабочий стол выполнит hideApplicationNotAllowed().
        String blockedPackage = getIntent() != null
                ? getIntent().getStringExtra(Const.EXTRA_BLOCKED_PACKAGE) : null;
        if (blockedPackage != null) {
            handleBlockedApp(blockedPackage);
            // GetIntent() возвращает один и тот же интент при каждом пересоздании активити, поэтому
            // extra нужно снять — иначе при развороте экрана/перезапуске лаунчера showBlockedApp()
            // вызвался бы повторно и вернул пользователя с нужного экрана раньше времени.
            // Снимаем только этап «первого показа»: при runDefaultLauncher onResume успевает зачесть
            // флаг раньше, чем сюда доходит поток (дефект «тост не виден», 2026-12-24).
            if (!blockToastHandled) {
                Intent intent = getIntent();
                if (intent != null) {
                    intent.removeExtra(Const.EXTRA_BLOCKED_PACKAGE);
                }
            }
        }
        startLauncher();
    }

    private void createAndShowPermissionsDialog() {
        dismissDialog(permissionsDialog);
        permissionsDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(permissionsDialog);
        dialogPermissionsBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_permissions,
                null,
                false );
        permissionsDialog.setCancelable( false );
        permissionsDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );

        permissionsDialog.setContentView( dialogPermissionsBinding.getRoot() );
        permissionsDialog.show();
    }

    public void permissionsRetryClicked(View view) {
        dismissDialog(permissionsDialog);
        startLauncher();
    }

    public void permissionsExitClicked(View view) {
        dismissDialog(permissionsDialog);
        finish();
    }

    private void createAndShowAccessibilityServiceDialog() {
        dismissDialog(accessibilityServiceDialog);
        accessibilityServiceDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(accessibilityServiceDialog);
        dialogAccessibilityServiceBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_accessibility_service,
                null,
                false );
        dialogAccessibilityServiceBinding.hint.setText(
                getString(R.string.dialog_accessibility_service_message, getString(R.string.white_app_name)));
        accessibilityServiceDialog.setCancelable( false );
        accessibilityServiceDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );

        accessibilityServiceDialog.setContentView( dialogAccessibilityServiceBinding.getRoot() );
        accessibilityServiceDialog.show();
    }

    public void skipAccessibilityService( View view ) {
        try { accessibilityServiceDialog.dismiss(); }
        catch ( Exception e ) { e.printStackTrace(); }
        accessibilityServiceDialog = null;

        preferences.
                edit().
                putInt( Const.PREFERENCES_ACCESSIBILITY_SERVICE, Const.PREFERENCES_OFF ).
                commit();

        checkAndStartLauncher();
    }

    public void setAccessibilityService( View view ) {
        try { accessibilityServiceDialog.dismiss(); }
        catch ( Exception e ) { e.printStackTrace(); }
        accessibilityServiceDialog = null;

        Intent intent = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
        startActivityForResult(intent, 0);
    }

    // Accessibility services are needed in the Pro-version only
    private boolean checkAccessibilityService() {
        return ProUtils.checkAccessibilityService(this);
    }

    private void createLauncherButtons() {
        createExitButton();
        createInfoButton();
        createUpdateButton();
    }

    private void createButtons() {
        ServerConfig config = settingsHelper.getConfig();
        if (ProUtils.kioskModeRequired(this) && !getPackageName().equals(settingsHelper.getConfig().getMainApp())) {
            if (!Settings.canDrawOverlays( this ) &&
                    !BuildConfig.ENABLE_KIOSK_WITHOUT_OVERLAYS) {
                RemoteLogger.log(this, Const.LOG_WARN, "Kiosk mode disabled: no permission to draw over other windows.");
                Toast.makeText(this, getString(R.string.kiosk_mode_requires_overlays,
                        getString(R.string.white_app_name)), Toast.LENGTH_LONG).show();
                config.setKioskMode(false);
                settingsHelper.updateConfig(config);
                createLauncherButtons();
                return;
            }
            View kioskUnlockButton = null;
            if (config.isKioskExit()) {     // Should be true by default, but false on older web panel versions
                kioskUnlockButton = ProUtils.createKioskUnlockButton(this);
            }
            if (kioskUnlockButton != null) {
                kioskUnlockButton.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        kioskUnlockCounter++;
                        if (kioskUnlockCounter >= Const.KIOSK_UNLOCK_CLICK_COUNT) {
                            // We are in the main app: let's open launcher activity
                            interruptResumeFlow = true;
                            // Админский вход: возврат на рабочий стол после тоста отменяем —
                            // иначе диалог пароля закроется сразу после открытия.
                            blockToastHandled = false;
                            pendingBlockedPackage = null;
                            handler.removeCallbacks( hideBlockOverlayRunnable );
                            Intent restoreLauncherIntent = new Intent(MainActivity.this, MainActivity.class);
                            restoreLauncherIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                            startActivity(restoreLauncherIntent);
                            createAndShowEnterPasswordDialog();
                            kioskUnlockCounter = 0;
                        }
                    }
                });
            }
        } else {
            createLauncherButtons();
        }
    }

    private void startLauncher() {
        createButtons();

        if (configUpdater.isPendingAppInstall()) {
            // Here we go after completing the user confirmed app installation
            configUpdater.repeatDownloadApps();
        } else if ( !checkPermissions(true)) {
            // Permissions are requested inside checkPermissions, so do nothing here
            Log.i(Const.LOG_TAG, "startLauncher: requesting permissions");
        } else if (!settingsHelper.isBaseUrlSet() && BuildConfig.REQUEST_SERVER_URL) {
            // For common public version, here's an option to change the server
            createAndShowServerDialog(false, settingsHelper.getBaseUrl(), settingsHelper.getServerProject());
        } else if ( settingsHelper.getDeviceId().length() == 0 ) {
            Log.d(Const.LOG_TAG, "Device ID is empty");
            if (!SystemUtils.autoSetDeviceId(this)) {
                createAndShowEnterDeviceIdDialog(false, null);
            } else {
                // Retry after automatical setting of device ID
                // We shouldn't get looping here because autoSetDeviceId cannot return true if deviceId.length == 0
                startLauncher();
            }
        } else if ( ! configInitialized ) {
            Log.i(Const.LOG_TAG, "Updating configuration in startLauncher()");
            boolean userInteraction = true;
            boolean integratedProvisioningFlow = settingsHelper.isIntegratedProvisioningFlow();
            if (integratedProvisioningFlow) {
                // InitialSetupActivity just started and this is the first start after
                // the admin integrated provisioning flow, we need to show the process of loading apps
                // Notice the config is not null because it's preloaded in InitialSetupActivity
                settingsHelper.setIntegratedProvisioningFlow(false);
            }
            if (settingsHelper.getConfig() != null && !integratedProvisioningFlow) {
                // If it's not the first start, let's update in the background, show the content first!
                showContent(settingsHelper.getConfig());
                userInteraction = false;
            }
            updateConfig(userInteraction);
        } else {
            showContent(settingsHelper.getConfig());
        }
    }

    private boolean checkAdminMode() {
        if (!Utils.checkAdminMode(this)) {
            createAndShowAdministratorDialog();
            return false;
        }
        return true;
    }

    private boolean needRequestUsageStats() {
        ServerConfig config = SettingsHelper.getInstance(this).getConfig();
        if (config == null) {
            // The app hasn't been properly provisioned because
            // config should be initialized in a setup activity.
            // So we request permissions anyway.
            return true;
        }
        // Usage stats is only required to detect unwanted apps
        // when permissive mode is off and kiosk mode is also off
        return !config.isPermissive() && !config.isKioskMode();
    }

    // Access to usage statistics is required in the Pro-version only
    private boolean checkUsageStatistics() {
        if (!ProUtils.checkUsageStatistics(this)) {
            createAndShowHistorySettingsDialog();
            return false;
        }
        return true;
    }

    private boolean needRequestOverlay() {
        ServerConfig config = SettingsHelper.getInstance(this).getConfig();
        if (config == null) {
            // The app hasn't been properly provisioned because
            // config should be initialized in a setup activity.
            // So we request permissions anyway.
            return true;
        }
        if (config.isKioskMode() && config.isKioskExit()) {
            // We need to draw the kiosk exit button
            return true;
        }
        if (!config.isKioskMode() && !config.isPermissive()) {
            // Overlay window is required to block unwanted apps
            return true;
        }
        return false;
    }

    private boolean checkAlarmWindow() {
        if (ProUtils.isPro() && !Utils.canDrawOverlays(this)) {
            createAndShowOverlaySettingsDialog();
            return false;
        } else {
            return true;
        }
    }

    // Android 11+ требует отдельного разрешения «All files access» для доступа
    // к произвольным файлам вне MediaStore. Для Device Owner оно тоже запрашивается
    // вручную через системный экран Settings.
    private boolean checkAllFilesAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return false;   // на Android 10 и ниже не требуется
        }
        if (android.os.Environment.isExternalStorageManager()) {
            return false;   // уже выдано
        }
        // Спрашиваем один раз, чтобы не открывать экран настроек при каждом старте
        int state = preferences.getInt(Const.PREFERENCES_ALL_FILES_ACCESS, -1);
        if (state != -1) {
            return false;
        }
        preferences.edit()
                .putInt(Const.PREFERENCES_ALL_FILES_ACCESS, Const.PREFERENCES_ON)
                .commit();

        // Показываем диалог (как для overlay/usage), а не открываем настройки «молча»:
        // Device Owner не может выдать это разрешение сам (специальный appop), поэтому
        // объясняем администратору и по «Продолжить» ведём на системный экран.
        createAndShowAllFilesAccessDialog();
        return true;    // прерываем текущий поток, продолжим в onResume после возврата
    }
    private boolean checkMiuiPermissions(int screen) {
        // Permissions to open popup from background first appears in MIUI 11 (Android 9)
        // Also a workaround against https://qa.qurity.kz/3119/
        if (Utils.isMiui(this) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            LocalBroadcastManager.getInstance(this).sendBroadcast(new Intent(Const.ACTION_ENABLE_SETTINGS));
            createAndShowMiuiPermissionsDialog(screen);
            // It is not known how to check this setting programmatically, so return true
            return true;
        }
        return false;
    }

    private boolean checkUnknownSources() {
        if ( !Utils.canInstallPackages(this) ) {
            createAndShowUnknownSourcesDialog();
            return false;
        } else {
            return true;
        }
    }

    private WindowManager.LayoutParams overlayLockScreenParams() {
        WindowManager.LayoutParams layoutParams = new WindowManager.LayoutParams();
        layoutParams.type = Utils.OverlayWindowType();
        layoutParams.gravity = Gravity.RIGHT;
        layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;

        layoutParams.height = WindowManager.LayoutParams.MATCH_PARENT;
        layoutParams.width = WindowManager.LayoutParams.MATCH_PARENT;
        layoutParams.format = PixelFormat.TRANSPARENT;

        return layoutParams;
    }

    private void createApplicationNotAllowedScreen() {
        if ( applicationNotAllowed != null ) {
            return;
        }
        WindowManager manager = ((WindowManager)getApplicationContext().getSystemService(Context.WINDOW_SERVICE));

        applicationNotAllowed = LayoutInflater.from( this ).inflate( R.layout.layout_application_not_allowed, null );
        applicationNotAllowed.findViewById( R.id.layout_application_not_allowed_continue ).setOnClickListener( new View.OnClickListener() {
            @Override
            public void onClick( View v ) {
                // «Закрыть»: пользователь ознакомился. В режиме «Запускать с другим лаунчером»
                // возвращаем на штатный рабочий стол, иначе просто прячем сообщение.
                hideApplicationNotAllowed();
            }
        } );
        applicationNotAllowed.findViewById( R.id.layout_application_not_allowed_admin ).setOnClickListener( new View.OnClickListener() {
            @Override
            public void onClick( View v ) {
                // Админский вход: сообщение прячем, но с экрана НЕ уходим — открывается ввод пароля.
                // Автоматический возврат на лаунчер отменяем, иначе диалог пароля будет закрыт.
                handler.removeCallbacks( hideBlockOverlayRunnable );
                pendingBlockedPackage = null;
                blockToastHandled = false;
                applicationNotAllowed.setVisibility( View.GONE );
                createAndShowEnterPasswordDialog();
            }
        } );

        applicationNotAllowed.setVisibility( View.GONE );

        try {
            manager.addView( applicationNotAllowed, overlayLockScreenParams() );
        } catch ( Exception e ) {
            // No permission to show overlays; let's try to add view to main view
            try {
                RelativeLayout root = findViewById(R.id.activity_main);
                root.addView(applicationNotAllowed);
            } catch ( Exception e1 ) {
                e1.printStackTrace();
            }
        }
    }

    /**
     * Сообщение «Доступ запрещён» для пакета {@code pkg} (запрос владельца, 2026-12-24):
     * показываем не полноэкранное окно, а короткий <b>тост</b> и возвращаем пользователя на
     * лаунчер по умолчанию.
     *
     * <p>Единое поведение с accessibility-сервисом ({@code CheckForegroundAppAccessibilityService}):
     * тост-уведомление не подменяет рабочий стол, а возврат выполняет {@link #openDefaultLauncher()}
     * (системный интент {@code ACTION_MAIN}/{@code CATEGORY_HOME}).
     */
    private void showBlockedApp(String pkg) {
        if (pkg == null) {
            return;
        }
        ServerConfig serverConfig = SettingsHelper.getInstance(this) != null
                ? SettingsHelper.getInstance(this).getConfig() : null;
        if (serverConfig != null && serverConfig.getLock() != null && serverConfig.getLock()) {
            // Устройство заблокировано администратором — показываем экран блокировки.
            // Возврат на рабочий стол (ниже) здесь НЕ выполняется: решает экран блокировки.
            // Экран может поднять сам лаунчер (не заблокированные приложения), поэтому одну
            // попытку показа засчитываем — повторного «залпа» не будет.
            blockToastHandled = true;
            showLockScreen();
            return;
        }
        if (ProUtils.kioskModeRequired(this) && ProUtils.isKioskAppInstalled(this)) {
            // В киоске сообщение показывает само киоск-приложение — тост лаунчера не нужен.
            blockToastHandled = true;
            return;
        }
        // Флаг удерживает возврат на рабочий стол: если попытка не удалась (нет разрешений,
        // пустой device ID, экран загрузки пакетов), блокировка повторится при возврате HOME —
        // иначе пользователь остался бы на рабочем столе Qurity MDM с непонятным тостом.
        blockToastHandled = true;
        pendingBlockedPackage = pkg;
        // Короткий стандартный тост «Доступ к применению запрещён» (без имени пакета).
        BlockedAppToast.show(this);
        RemoteLogger.log(this, Const.LOG_INFO, "Blocked package: shown toast, returning to default launcher: " + pkg);
        // Возврат на штатный рабочий стол (лаунчер по умолчанию): активити поднимается, чтобы
        // окно, поверх которого показывается тост, стало foreground (иначе Android 11+ блокирует
        // кастомный тост — дефект 2026-12-24). Возврат не immediate: он ждёт флага blockToastHandled.
        handler.post( hideBlockOverlayRunnable );
    }

    /**
     * Попытка показа тоста «Доступ запрещён» (однократно на приход блокировки): владелец открыл
     * чужое приложение, accessibility-сервис прислал интент — пользователя нужно уведомить и вернуть
     * на рабочий стол. Повторный вызов в рамках одной блокировки игнорируется: тост накладывался бы
     * сам на себя, а меню администратора (по тапу тоста) закрывалось бы.
     */
    private void handleBlockedApp(String pkg) {
        if (pkg == null) {
            return;
        }
        if (blockToastHandled) {
            return;
        }
        showBlockedApp(pkg);
    }

    /**
     * Завершить показ блокировки и — если лаунчером по умолчанию является не сам Qurity MDM —
     * вернуть пользователя на рабочий стол.
     *
     * <p>Окно «Доступ запрещён» больше не используется (запрос владельца, 2026-12-24) — метод
     * оставлен как единая точка возврата: убирает (если создан) устаревший оверлей, сбрасывает
     * флаг показа (иначе повторный {@code onResume} повторил бы возврат) и выполняет системный
     * возврат {@link #openDefaultLauncher()} <b>только когда Qurity MDM сам не является HOME</b>
     * (дефект 2026-12-29: в киоске возврат «на лаунчер по умолчанию» был самоперезапуском → цикл).
     */
    private void hideApplicationNotAllowed() {
        handler.removeCallbacks( hideBlockOverlayRunnable );
        if ( applicationNotAllowed != null ) {
            applicationNotAllowed.setVisibility( View.GONE );
        }
        pendingBlockedPackage = null;
        // Возврат на «лаунчер по умолчанию» — ТОЛЬКО если это не мы сами (дефект 2026-12-29).
        // В киоске лаунчер по умолчанию = Qurity MDM: безусловный openDefaultLauncher() запускал
        // HOME самим собой → цикл «HOME → launch → finish → HOME», и лаунчер вешался. В этом
        // случае возврат не нужен: чужое приложение уже свёрнуто системным GLOBAL_ACTION_HOME
        // (accessibility-сервис), мы просто остаёмся на рабочем столе Qurity MDM.
        boolean qmdmIsHome = getPackageName().equals(Utils.getDefaultLauncher(this));
        // Снимаем флаг возврата ДО возможного пересоздания активити: иначе повторный onResume
        // снова вызовет hideBlockedAppToast() и возврат повторится (та же петля, дефект 2026-12-29).
        blockToastHandled = false;
        Intent intent = getIntent();
        if (intent != null) {
            intent.removeExtra(Const.EXTRA_BLOCKED_PACKAGE);
        }
        if (AppLaunchPolicy.shouldOpenDefaultLauncher(qmdmIsHome)) {
            openDefaultLauncher();
        }
    }

    /**
     * Возврат на рабочий стол после тоста «Доступ запрещён» — <b>только когда показ состоялся</b>
     * ({@link #blockToastHandled}). Пока флаг не выставлен, активити не уходит на рабочий стол:
     * она поднята ради того, чтобы тост не заблокировала система (Android 11+ показывает кастомные
     * тосты только от пакета в foreground). Диалог пароля администратора сбрасывает флаг — тап по
     * тосту не должен закрывать меню.
     */
    private void hideBlockedAppToast() {
        if (!blockToastHandled) {
            return;
        }
        hideApplicationNotAllowed();
    }

    private void createLockScreen() {
        if ( lockScreen != null ) {
            return;
        }

        WindowManager manager = ((WindowManager)getApplicationContext().getSystemService(Context.WINDOW_SERVICE));

        // Reuse existing "Application not allowed" screen but hide buttons
        lockScreen = LayoutInflater.from( this ).inflate( R.layout.layout_application_not_allowed, null );
        lockScreen.findViewById( R.id.layout_application_not_allowed_continue ).setVisibility(View.GONE);
        lockScreen.findViewById( R.id.layout_application_not_allowed_admin ).setVisibility(View.GONE);
        TextView textView = lockScreen.findViewById( R.id.message );
        textView.setText(LockActivity.buildLockMessage(this));

        lockScreen.setVisibility( View.GONE );

        try {
            manager.addView( lockScreen, overlayLockScreenParams() );
        } catch ( Exception e ) {
            // No permission to show overlays; let's try to add view to main view
            try {
                RelativeLayout root = findViewById(R.id.activity_main);
                root.addView(lockScreen);
            } catch ( Exception e1 ) {
                e1.printStackTrace();
            }
        }
    }

    private ImageView createManageButton(int imageResource, int imageResourceBlack, int offset) {
        RelativeLayout.LayoutParams layoutParams = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layoutParams.addRule(RelativeLayout.CENTER_VERTICAL);
        layoutParams.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);

        boolean dark = true;
        try {
            ServerConfig config = settingsHelper.getConfig();
            if (config.getBackgroundColor() != null) {
                int color = Color.parseColor(config.getBackgroundColor());
                dark = !Utils.isLightColor(color);
            }
        } catch (Exception e) {
        }

        int offsetRight = 0;
        if (settingsHelper != null && settingsHelper.getConfig() != null && settingsHelper.getConfig().getLockStatusBar() != null && settingsHelper.getConfig().getLockStatusBar()) {
            // If we lock the right bar, let's shift buttons to avoid overlapping
            offsetRight = getResources().getDimensionPixelOffset(R.dimen.prevent_applications_list_width);
        }

        RelativeLayout view = new RelativeLayout(this);
        // Offset is multiplied by 2 because the view is centered. Yeah I know its an Induism)
        view.setPadding(0, offset * 2, offsetRight, 0);
        view.setLayoutParams(layoutParams);

        ImageView manageButton = new ImageView( this );
        manageButton.setImageResource(dark ? imageResource : imageResourceBlack);
        view.addView(manageButton);

        try {
            RelativeLayout root = findViewById(R.id.activity_main);
            root.addView(view);
        } catch ( Exception e ) { e.printStackTrace(); }
        return manageButton;
    }

    private void createExitButton() {
        if ( exitView != null ) {
            return;
        }
        exitView = createManageButton(R.drawable.ic_vpn_key_opaque_24dp, R.drawable.ic_vpn_key_black_24dp, 0);
        exitView.setOnLongClickListener(this);
    }

    private void createInfoButton() {
        if ( infoView != null ) {
            return;
        }
        infoView = createManageButton(R.drawable.ic_info_opaque_24dp, R.drawable.ic_info_black_24dp,
                getResources().getDimensionPixelOffset(R.dimen.info_icon_margin));
        infoView.setOnClickListener(this);
    }

    private void createUpdateButton() {
        if ( updateView != null ) {
            return;
        }
        updateView = createManageButton(R.drawable.ic_system_update_opaque_24dp, R.drawable.ic_system_update_black_24dp,
                (int)(2.05f * getResources().getDimensionPixelOffset(R.dimen.info_icon_margin)));
        updateView.setOnClickListener(this);
    }

    // The userInteraction flag denotes whether the config has been updated from the UI or in the background
    // If this flag is set to true, network error dialog is displayed, and app update schedule is ignored
    private void updateConfig( final boolean userInteraction ) {
        needSendDeviceInfoAfterReconfigure = true;
        needRedrawContentAfterReconfigure = true;
        if (!orientationLocked && !BuildConfig.DISABLE_ORIENTATION_LOCK) {
            lockOrientation();
            orientationLocked = true;
        }
        configUpdater.updateConfig(this, this, userInteraction);
    }

    // Workaround against crash "App is in background" on Android 9: this is an Android OS bug
    // https://stackoverflow.com/questions/52013545/android-9-0-not-allowed-to-start-service-app-is-in-background-after-onresume
    private void startLocationServiceWithRetry() {
        try {
            startLocationService();
        } catch (Exception e) {
            // Android OS bug!!!
            e.printStackTrace();

            // Repeat an attempt to start service after one second
            handler.postDelayed(new Runnable() {
                public void run() {
                    try {
                        startLocationService();
                    } catch (Exception e) {
                        // Still failed, now give up!
                        e.printStackTrace();
                        // Причина должна быть видна в панели: с Android 12 запуск сервиса из фона
                        // запрещён, и раньше сбой выглядел как «геолокация молча перестала».
                        RemoteLogger.log(MainActivity.this, Const.LOG_WARN,
                                "Location service start failed: " + e.getMessage());
                    }
                }
            }, 1000);
        }
    }

    private void startLocationService() {
        ServerConfig config = settingsHelper.getConfig();
        Intent intent = new Intent(this, LocationService.class);
        intent.setAction(config.getRequestUpdates() != null ? config.getRequestUpdates() : LocationService.ACTION_STOP);
        startService(intent);
    }

    /**
     * Экран обновления (plan-ui-revamp.md §19): основной заголовок статуса + поясняющий текст под
     * ним + строка версии внизу. Пояснение — это объект операции (имя приложения, путь файла);
     * версия клиента известна всегда ({@link BuildConfig#VERSION_NAME}), поэтому показывается сразу.
     */
    private void showUpdateStatus(int statusRes, String detail) {
        binding.setMessage(getString(statusRes));
        binding.setDetail(detail);
        binding.setVersionText(getString(R.string.main_update_version_current, BuildConfig.VERSION_NAME));
    }

    /**
     * Обновляется САМ лаунчер (конфигурация везёт запись приложения с нашим packageId) — только в этом
     * случае известны обе цифры, и строка версии внизу показывает «текущая → новая». Для остальных
     * приложений строка версии остаётся версией клиента: версия «нового» APK чужого приложения
     * панель в конфигурации устройства не передаёт.
     */
    private void showUpdateVersionIfSelf(Application application) {
        if (application != null && getPackageName().equals(application.getPkg())) {
            binding.setVersionText(getString(R.string.main_update_version_pair,
                    BuildConfig.VERSION_NAME, application.getVersion()));
        }
    }

    @Override
    public void onConfigUpdateStart() {
        showUpdateStatus(R.string.main_activity_update_config, null);
    }

    @Override
    public void onConfigUpdateServerError(String errorText) {
        if ( enterDeviceIdDialog != null ) {
            enterDeviceIdDialogBinding.setError( true );
            enterDeviceIdDialog.show();
        } else {
            networkErrorDetails = errorText;
            createAndShowEnterDeviceIdDialog( true, settingsHelper.getDeviceId() );
        }
    }

    @Override
    public void onConfigUpdateNetworkError(String errorText) {
        if (ProUtils.isKioskModeRunning(this) && settingsHelper.getConfig() != null &&
                !getPackageName().equals(settingsHelper.getConfig().getMainApp())) {
            interruptResumeFlow = true;
            Intent restoreLauncherIntent = new Intent(MainActivity.this, MainActivity.class);
            restoreLauncherIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(restoreLauncherIntent);
        }
        // Do not show the reset button if the launcher is installed by scanning a QR code
        // Only show the reset button on manual setup at first start (when config is not yet loaded)
        createAndShowNetworkErrorDialog(settingsHelper.getBaseUrl(), settingsHelper.getServerProject(), errorText,
                settingsHelper.getConfig() == null && !settingsHelper.isQrProvisioning(),
                settingsHelper.getConfig() == null || (settingsHelper.getConfig() != null && settingsHelper.getConfig().isShowWifi()));
    }

    @Override
    public void onConfigLoaded() {
        applyEarlyPolicies(settingsHelper.getConfig());
    }

    @Override
    public void onPoliciesUpdated() {
        startLocationServiceWithRetry();
    }

    @Override
    public void onFileDownloading(RemoteFile remoteFile) {
        handler.post( new Runnable() {
            @Override
            public void run() {
                showUpdateStatus(R.string.main_file_downloading, remoteFile.getPath());
                binding.setDownloading( true );
            }
        } );
    }

    @Override
    public void onDownloadProgress(final int progress, final long total, final long current) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                binding.progress.setMax(100);
                binding.progress.setProgress(progress);

                binding.setFileLength(total);
                binding.setDownloadedLength(current);
            }
        });
    }

    @Override
    public void onFileDownloadError(RemoteFile remoteFile) {
        if (!ProUtils.kioskModeRequired(this) && !isContentShown()) {
            // Notify the error dialog that we're downloading a file, not an app
            downloadingFile = true;
            createAndShowFileNotDownloadedDialog(remoteFile.getUrl());
            binding.setDownloading( false );
        } else {
            // Avoid user interaction in kiosk mode, just ignore download error and keep the old version
            // Also, avoid unexpected messages when the user is seeing the desktop
            configUpdater.skipDownloadFiles();
        }
    }

    @Override
    public void onAppUpdateStart() {
        showUpdateStatus(R.string.main_activity_applications_update, null);
        configInitialized = true;
    }

    @Override
    public void onAppInstalling(final Application application) {
        handler.post( new Runnable() {
            @Override
            public void run() {
                showUpdateStatus(R.string.main_app_installing, application.getName());
                showUpdateVersionIfSelf(application);
                binding.setDownloading( false );
            }
        } );
    }

    @Override
    public void onAppDownloadError(Application application) {
        if (!ProUtils.kioskModeRequired(MainActivity.this) && !isContentShown()) {
            // Notify the error dialog that we're downloading an app
            downloadingFile = false;
            createAndShowFileNotDownloadedDialog(application.getName());
            binding.setDownloading( false );
        } else {
            // Avoid user interaction in kiosk mode, just ignore download error and keep the old version
            // Also, avoid unexpected messages when the user is seeing the desktop
            configUpdater.skipDownloadApps();
        }
    }

    @Override
    public void onAppInstallError(String packageName) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (!ProUtils.kioskModeRequired(MainActivity.this) && !isContentShown()) {

                    try {
                        new AlertDialog.Builder(MainActivity.this, R.style.QmdmBrandDialog)
                                .setMessage(getString(R.string.install_error) + " " + packageName)
                                .setPositiveButton(R.string.dialog_administrator_mode_continue, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        configUpdater.repeatDownloadApps();
                                    }
                                })
                                .create()
                                .show();
                    } catch (Exception e) {
                        // Activity closed before showing a dialog, just ignore this exception
                        e.printStackTrace();
                    }
                } else {
                    // Avoid unexpected messages when the config is updated "silently"
                    // (in kiosk mode or when user is seeing the desktop
                    configUpdater.repeatDownloadApps();
                }
            }
        });
    }

    @Override
    public void onAppInstallComplete(String packageName) {

    }

    @Override
    public void onConfigUpdateComplete() {
        SharedPreferences preferences = StorageHelper.storageContext(getApplicationContext())
                .getSharedPreferences(Const.PREFERENCES, MODE_PRIVATE);
        String deviceAdminLog = PreferenceLogger.getLogString(preferences);
        if (deviceAdminLog != null && !deviceAdminLog.equals("")) {
            RemoteLogger.log(this, Const.LOG_DEBUG, deviceAdminLog);
            PreferenceLogger.clearLogString(preferences);
        }
        Log.i(Const.LOG_TAG, "Showing content from setActions()");
        settingsHelper.refreshConfig(this);         // Avoid NPE in showContent()
        showContent(settingsHelper.getConfig());
    }

    @Override
    public void onAllAppInstallComplete() {
        Log.i(Const.LOG_TAG, "Refreshing content - new apps installed");
        settingsHelper.refreshConfig(this);         // Avoid NPE in showContent()
        handler.post(new Runnable() {
            @Override
            public void run() {
                showContent(settingsHelper.getConfig());
            }
        });
    }

    @Override
    public void onAppDownloading(final Application application) {
        handler.post( new Runnable() {
            @Override
            public void run() {
                showUpdateStatus(R.string.main_app_downloading, application.getName());
                showUpdateVersionIfSelf(application);
                binding.setDownloading(true);
            }
        } );
    }

    @Override
    public void onAppRemoving(final Application application) {
        handler.post( new Runnable() {
            @Override
            public void run() {
                showUpdateStatus(R.string.main_app_removing, application.getName());
                binding.setDownloading(false);
            }
        } );
    }

    private boolean applyEarlyPolicies(ServerConfig config) {
        Utils.applyEarlyNonInteractivePolicies(this, config);
        return true;
    }

    // Network policies are applied after getting all applications
    private boolean applyLatePolicies(ServerConfig config) {
        // To delay opening the settings activity
        boolean dialogWillShow = false;

        if (config.getGps() != null) {
            LocationManager lm = (LocationManager)getSystemService(Context.LOCATION_SERVICE);
            if (lm != null) {
                boolean enabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
                if (config.getGps() && !enabled) {
                    dialogWillShow = true;
                    // System settings dialog should return result so we could re-initialize location service
                    postDelayedSystemSettingDialog(getString(R.string.message_turn_on_gps),
                            new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), REQUEST_CODE_GPS_STATE_CHANGE);

                } else if (!config.getGps() && enabled) {
                    dialogWillShow = true;
                    postDelayedSystemSettingDialog(getString(R.string.message_turn_off_gps),
                            new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), REQUEST_CODE_GPS_STATE_CHANGE);
                }
            }
        }

        if (config.getMobileData() != null) {
            ConnectivityManager cm = (ConnectivityManager)getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && !dialogWillShow) {
                try {
                    boolean enabled = Utils.isMobileDataEnabled(this);
                    //final Intent mobileDataSettingsIntent = new Intent();
                    // One more hack: open the data transport activity
                    // https://stackoverflow.com/questions/31700842/which-intent-should-open-data-usage-screen-from-settings
                    //mobileDataSettingsIntent.setComponent(new ComponentName("com.android.settings",
                    //        "com.android.settings.Settings$DataUsageSummaryActivity"));
                    //Intent mobileDataSettingsIntent = new Intent(Intent.ACTION_MAIN);
                    //mobileDataSettingsIntent.setClassName("com.android.phone", "com.android.phone.NetworkSetting");
                    Intent mobileDataSettingsIntent = new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS);
                    // Mobile data are turned on/off in the status bar! No settings (as the user can go back in settings and do something nasty)
                    if (config.getMobileData() && !enabled) {
                        postDelayedSystemSettingDialog(getString(R.string.message_turn_on_mobile_data), /*mobileDataSettingsIntent*/null);
                    } else if (!config.getMobileData() && enabled) {
                        postDelayedSystemSettingDialog(getString(R.string.message_turn_off_mobile_data), /*mobileDataSettingsIntent*/null);
                    }
                } catch (Exception e) {
                    // Some problem accessible private API
                }
            }
        }

        // Парольную политику (режим + мин. длина/срок/тайм-аут) применяет ЕДИНАЯ точка —
        // ConfigUpdater → SecurityPolicyManager.applyAndReport (см. Utils.applyPasswordPolicy).
        // Здесь только проверяем достаточность текущего пароля, чтобы показать экран его смены:
        // повторное применение режима отсюда сбрасывало бы минимумы расширенных полей.
        if (!Utils.isActivePasswordSufficient(this)) {
            Intent updatePasswordIntent = new Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD);
            // Different Android versions/builds use different activities to setup password
            // So we have to enable temporary access to settings here (and only here!)
            postDelayedSystemSettingDialog(getString(R.string.message_set_password), updatePasswordIntent, null, true);
        }
        return true;
    }

    private boolean isContentShown() {
        if (binding != null) {
            return binding.getShowContent() != null && binding.getShowContent();
        }
        return false;
    }
    //////////////////


/// /////////////////////////
private void loadBackgroundImage(String imageUrl, int width, int height) {
    Glide.with(this)
            .load(imageUrl)
            .apply(new RequestOptions()
                    .override(width, height)
                    .centerCrop()
                    .diskCacheStrategy(DiskCacheStrategy.ALL))
            .into(binding.activityMainBackground);
}
    /**
     * Получает РЕАЛЬНЫЕ размеры экрана, включая статус-бар и навигационную панель
     */
    private Point getRealScreenSize() {
        Point size = new Point();
        try {
            Display display = getWindowManager().getDefaultDisplay();
            // getRealSize включает системные панели (в отличие от getSize); API 17+.
            display.getRealSize(size);
        } catch (Exception e) {
            // Fallback на обычный размер
            getWindowManager().getDefaultDisplay().getSize(size);
        }
        return size;
    }

    private int getStatusBarHeight() {
        int result = 0;
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = getResources().getDimensionPixelSize(resourceId);
        }
        return result;
    }

    private int getNavigationBarHeight() {
        int result = 0;
        int resourceId = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        if (resourceId > 0) {
            result = getResources().getDimensionPixelSize(resourceId);
        }
        return result;
    }

    /**
     * Применяет отступы под системные панели:
     *  - сверху, если заголовок скрыт (иначе ярлыки заезжают под статус-бар);
     *  - снизу, чтобы нижняя строка ярлыков не заходила под навигационную панель.
     */
    private void applySystemBarPaddings() {
        if (binding == null) return;

        // --- Верхний отступ ---
        int topPadding = 0;
        if (binding.activityMainTitle.getVisibility() != View.VISIBLE) {
            // Заголовок скрыт — компенсируем статус-бар + базовый отступ
            topPadding = getStatusBarHeight()
                    + getResources().getDimensionPixelOffset(R.dimen.activity_vertical_margin);
        }
        binding.activityMainContent.setPadding(
                binding.activityMainContent.getPaddingLeft(),
                topPadding,
                binding.activityMainContent.getPaddingRight(),
                binding.activityMainContent.getPaddingBottom()
        );

        // --- Нижний отступ ---
        if (binding.activityBottomLayout.getVisibility() == View.VISIBLE) {
            binding.activityBottomLayout.setPadding(
                    binding.activityBottomLayout.getPaddingLeft(),
                    binding.activityBottomLayout.getPaddingTop(),
                    binding.activityBottomLayout.getPaddingRight(),
                    getNavigationBarHeight()
            );
        }
    }
    private void loadSystemWallpaper() {
        try {
            android.app.WallpaperManager wallpaperManager =
                    android.app.WallpaperManager.getInstance(this);

            // Получаем текущие системные обои
            android.graphics.drawable.Drawable wallpaperDrawable = wallpaperManager.getDrawable();

            if (wallpaperDrawable != null) {
                android.util.Log.d("MainActivity", "System wallpaper loaded successfully");

                // Устанавливаем обои как фон ImageView
                binding.activityMainBackground.setImageDrawable(wallpaperDrawable);
                binding.activityMainBackground.setScaleType(ImageView.ScaleType.CENTER_CROP);

                // Применяем размытие для лучшей читаемости текста (опционально)
                 applyBlurToWallpaper(wallpaperDrawable);
            } else {
                android.util.Log.w("MainActivity", "No system wallpaper found");
                // Устанавливаем цвет по умолчанию
                binding.activityMainBackground.setBackgroundColor(
                        getResources().getColor(R.color.defaultBackground));
            }
        } catch (Exception e) {
            android.util.Log.e("MainActivity", "Failed to load system wallpaper", e);
            binding.activityMainBackground.setBackgroundColor(
                    getResources().getColor(R.color.defaultBackground));
        }
    }
    private void applyBlurToWallpaper(android.graphics.drawable.Drawable wallpaperDrawable) {
        try {
            if (wallpaperDrawable instanceof android.graphics.drawable.BitmapDrawable) {
                android.graphics.Bitmap originalBitmap =
                        ((android.graphics.drawable.BitmapDrawable) wallpaperDrawable).getBitmap();

                // Создаём затемнённую версию для лучшей читаемости
                android.graphics.Bitmap darkened = originalBitmap.copy(
                        android.graphics.Bitmap.Config.ARGB_8888, true);

                android.graphics.Canvas canvas = new android.graphics.Canvas(darkened);
                canvas.drawColor(android.graphics.Color.argb(100, 0, 0, 0)); // Полупрозрачный чёрный

                binding.activityMainBackground.setImageBitmap(darkened);
            }
        } catch (Exception e) {
            Log.w("MainActivity", "Failed to apply blur", e);
        }
    }
    /**
     * Скачивает картинку по URL и применяет её к указанным экранам.
     * Работает из Device Owner без подтверждения пользователя.
     * @param applyHome true — обои рабочего стола (лаунчер + FLAG_SYSTEM)
     * @param applyLock true — заставка/экран блокировки (FLAG_LOCK)
     */
    private void applyWallpaperFromUrl(final String imageUrl, final boolean applyHome, final boolean applyLock) {
        if (imageUrl == null || imageUrl.length() == 0) {
            Log.w("WallpaperSetter", "URL is empty, skipping");
            return;
        }
        if (!applyHome && !applyLock) {
            Log.d("WallpaperSetter", "Neither home nor lock requested, skipping");
            return;
        }

        // Скачиваем в фоновом потоке (Glide submit() — блокирующий вызов)
        new BackgroundRunner<Void, Void, android.graphics.Bitmap>() {
            @Override
            protected android.graphics.Bitmap doInBackground(Void... voids) {
                FutureTarget<android.graphics.Bitmap> target = null;
                try {
                    // Кэш уже настроен в QmdmGlideModule; стратегия ALL — как было у Picasso.
                    target = Glide.with(getApplicationContext())
                            .asBitmap()
                            .load(imageUrl)
                            .apply(WALLPAPER_HOME_OPTIONS)
                            .submit();
                    return target.get();
                } catch (Exception e) {
                    Log.e("WallpaperSetter", "Failed to download wallpaper: " + imageUrl, e);
                    return null;
                } finally {
                    ImageLoader.clear(getApplicationContext(), target);
                }
            }

            @Override
            protected void onPostExecute(android.graphics.Bitmap bitmap) {
                if (bitmap == null) {
                    Toast.makeText(MainActivity.this,
                            R.string.wallpaper_set_failed, Toast.LENGTH_SHORT).show();
                    return;
                }
                applyWallpaperToScreen(bitmap, applyHome, applyLock);
            }
        }.execute();
    }

    private void applyWallpaperToScreen(android.graphics.Bitmap bitmap, boolean applyHome, boolean applyLock) {
        try {
            android.app.WallpaperManager wm =
                    android.app.WallpaperManager.getInstance(this);

            // FLAG_SYSTEM — обои рабочего стола (One UI)
            // FLAG_LOCK — заставка (экран блокировки)
            int flags = 0;
            if (applyHome) flags |= android.app.WallpaperManager.FLAG_SYSTEM;
            if (applyLock) flags |= android.app.WallpaperManager.FLAG_LOCK;
            if (flags == 0) {
                Log.d("WallpaperSetter", "No flags to apply, skipping");
                return;
            }
            wm.setBitmap(bitmap, null, true, flags);

            Log.d("WallpaperSetter", "Wallpaper set: home=" + applyHome + " lock=" + applyLock +
                    " size=" + bitmap.getWidth() + "x" + bitmap.getHeight());

            Toast.makeText(this, R.string.wallpaper_set_ok, Toast.LENGTH_SHORT).show();

            // Обновляем фон лаунчера, только если меняем рабочий стол
            if (applyHome && binding != null && binding.activityMainBackground != null) {
                binding.activityMainBackground.setImageBitmap(bitmap);
                binding.activityMainBackground.setScaleType(ImageView.ScaleType.CENTER_CROP);
            }

        } catch (IOException e) {
            Log.e("WallpaperSetter", "Failed to set system wallpaper", e);
            Toast.makeText(this, R.string.wallpaper_set_failed, Toast.LENGTH_SHORT).show();
        }
    }
    /**
     * Извлекает имя файла из URL.
     * Например: https://server.com/files/bg.jpg -> bg.jpg
     */
    private String getFilenameFromUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            Uri uri = Uri.parse(url);
            String path = uri.getPath();
            if (path != null && path.contains("/")) {
                return path.substring(path.lastIndexOf('/') + 1);
            }
            return path;
        } catch (Exception e) {
            return "";
        }
    }
    private void loadWallpaperFromNetwork(final String imageUrl, final String filename, final Point realSize) {
        // Таймаут 15 секунд — если за это время не загрузилось, переходим к fallback
        final Handler timeoutHandler = new Handler();
        final Runnable timeoutRunnable = new Runnable() {
            @Override
            public void run() {
                Log.e("Wallpaper", "Шаг 4: Таймаут загрузки (15 сек), показываем системные обои");
                loadSystemWallpaper();
            }
        };
        timeoutHandler.postDelayed(timeoutRunnable, 15000);

        Glide.with(this)
                .asBitmap()
                .load(imageUrl)
                .apply(new RequestOptions()
                        .override(realSize.x, realSize.y)
                        .centerCrop()
                        .diskCacheStrategy(DiskCacheStrategy.ALL))
                .listener(new com.bumptech.glide.request.RequestListener<android.graphics.Bitmap>() {
                    @Override
                    public boolean onLoadFailed(@androidx.annotation.Nullable com.bumptech.glide.load.engine.GlideException e,
                                                Object model,
                                                com.bumptech.glide.request.target.Target<android.graphics.Bitmap> target,
                                                boolean isFirstResource) {
                        timeoutHandler.removeCallbacks(timeoutRunnable);
                        Log.e("Wallpaper", "Шаг 4: Ошибка загрузки по сети, показываем системные обои");
                        loadSystemWallpaper();
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(android.graphics.Bitmap resource,
                                                   Object model,
                                                   com.bumptech.glide.request.target.Target<android.graphics.Bitmap> target,
                                                   com.bumptech.glide.load.DataSource dataSource,
                                                   boolean isFirstResource) {
                        timeoutHandler.removeCallbacks(timeoutRunnable);
                        Log.d("Wallpaper", "Успешно загружено!");
                        preferences.edit().putString(PREF_LAST_HOME_FILENAME, filename).apply();

                        // Сохраняем в локальный файл для будущего использования (офлайн-старт)
                        saveWallpaperToLocalFile(resource, filename);

                        // Устанавливаем как системные обои рабочего стола (FLAG_SYSTEM)
                        applyWallpaperToScreen(resource, true, false);
                        return true;
                    }
                })
                .into(binding.activityMainBackground);
    }

    /**
     * Применяет обои согласно wallpaperChangeMode из конфигурации:
     * NONE — не менять, HOME — только рабочий стол, LOCK — только заставка, BOTH — оба.
     * Если режим не задан, по умолчанию — BOTH (обратная совместимость).
     */
    private void applyWallpapers(ServerConfig config) {
        String mode = config.getWallpaperChangeMode();
        if (mode == null || mode.length() == 0) {
            mode = WALLPAPER_MODE_BOTH;
        }
        boolean applyHome = WALLPAPER_MODE_HOME.equals(mode) || WALLPAPER_MODE_BOTH.equals(mode);
        boolean applyLock = WALLPAPER_MODE_LOCK.equals(mode) || WALLPAPER_MODE_BOTH.equals(mode);

        // --- Рабочий стол: лаунчер + системные обои (FLAG_SYSTEM) ---
        if (applyHome) {
            String homeUrl = config.getBackgroundImageUrl();
            if (homeUrl != null && homeUrl.length() > 0) {
                applyHomeWallpaper(homeUrl);
            } else {
                Log.d("Wallpaper", "URL обоев рабочего стола не задан, показываем системные обои");
                loadSystemWallpaper();
                preferences.edit().remove(PREF_LAST_HOME_FILENAME).apply();
            }
        }

        // --- Заставка: экран блокировки (FLAG_LOCK) ---
        if (applyLock) {
            String lockUrl = config.getLockScreenImageUrl();
            if (lockUrl != null && lockUrl.length() > 0) {
                applyLockWallpaper(lockUrl);
            } else {
                Log.d("Wallpaper", "URL заставки не задан, заставка не меняется");
            }
        }
    }

    /**
     * Устанавливает фон рабочего стола (лаунчер + FLAG_SYSTEM) с двухуровневым кэшем:
     * локальный файл → кэш Picasso → сеть.
     */
    private void applyHomeWallpaper(final String imageUrl) {
        final String currentFilename = getFilenameFromUrl(imageUrl);
        final String lastSavedFilename = preferences.getString(PREF_LAST_HOME_FILENAME, "");
        final boolean isSameFile = currentFilename.equals(lastSavedFilename);
        final Point realSize = getRealScreenSize();

        binding.activityMainBackground.getViewTreeObserver()
                .addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        binding.activityMainBackground.getViewTreeObserver().removeOnGlobalLayoutListener(this);

                        if (isSameFile) {
                            Log.d("Wallpaper", "Шаг 1: Файл тот же (" + currentFilename + "), пробуем локальный кэш");

                            // Уровень 1: Загружаем из локального файла (мгновенно, без сети)
                            android.graphics.Bitmap localBitmap = loadWallpaperFromLocalFile(currentFilename);
                            if (localBitmap != null) {
                                Log.d("Wallpaper", "Успешно загружено из локального файла!");
                                binding.activityMainBackground.setImageBitmap(localBitmap);
                                binding.activityMainBackground.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                return;
                            }

                            // Уровень 2: Локального файла нет, пробуем дисковый кэш Glide
                            Log.d("Wallpaper", "Шаг 2: Локальный файл не найден, пробуем дисковый кэш Glide");
                            Glide.with(MainActivity.this)
                                    .asBitmap()
                                    .load(imageUrl)
                                    .apply(new RequestOptions()
                                            .onlyRetrieveFromCache(true)
                                            .override(realSize.x, realSize.y)
                                            .centerCrop()
                                            .diskCacheStrategy(DiskCacheStrategy.ALL))
                                    .into(new com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap>() {
                                        @Override
                                        public void onResourceReady(@androidx.annotation.NonNull android.graphics.Bitmap resource,
                                                                    @androidx.annotation.Nullable com.bumptech.glide.request.transition.Transition<? super android.graphics.Bitmap> transition) {
                                            Log.d("Wallpaper", "Загружено из дискового кэша Glide");
                                            binding.activityMainBackground.setImageBitmap(resource);
                                            binding.activityMainBackground.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                        }

                                        @Override
                                        public void onLoadCleared(@androidx.annotation.Nullable android.graphics.drawable.Drawable placeholder) {
                                        }

                                        @Override
                                        public void onLoadFailed(@androidx.annotation.Nullable android.graphics.drawable.Drawable errorDrawable) {
                                            Log.w("Wallpaper", "Шаг 3: Кэш Glide пуст, пробуем сеть");
                                            loadWallpaperFromNetwork(imageUrl, currentFilename, realSize);
                                        }
                                    });
                        } else {
                            Log.d("Wallpaper", "Обнаружен новый файл: " + currentFilename + ", загружаем по сети");
                            loadWallpaperFromNetwork(imageUrl, currentFilename, realSize);
                        }
                    }
                });
    }

    /**
     * Устанавливает заставку (экран блокировки, FLAG_LOCK) из URL.
     * Скачивает картинку, кэширует в локальный файл и применяет.
     */
    private void applyLockWallpaper(final String imageUrl) {
        final String filename = getFilenameFromUrl(imageUrl);
        final String lastSaved = preferences.getString(PREF_LAST_LOCK_FILENAME, "");
        if (filename.length() > 0 && filename.equals(lastSaved)) {
            Log.d("Wallpaper", "Заставка уже установлена (" + filename + "), пропускаем");
            return;
        }
        new BackgroundRunner<Void, Void, android.graphics.Bitmap>() {
            @Override
            protected android.graphics.Bitmap doInBackground(Void... voids) {
                FutureTarget<android.graphics.Bitmap> target = null;
                try {
                    target = ImageLoader.submit(MainActivity.this, imageUrl);
                    return target.get();
                } catch (Exception e) {
                    Log.e("Wallpaper", "Failed to download lock wallpaper: " + imageUrl, e);
                    return null;
                } finally {
                    ImageLoader.clear(MainActivity.this, target);
                }
            }

            @Override
            protected void onPostExecute(android.graphics.Bitmap bitmap) {
                if (bitmap == null) {
                    Log.w("Wallpaper", "Заставка не загружена, пропускаем");
                    return;
                }
                saveWallpaperToLocalFile(bitmap, filename);
                applyWallpaperToScreen(bitmap, false, true);
                preferences.edit().putString(PREF_LAST_LOCK_FILENAME, filename).apply();
            }
        }.execute();
    }
/// ////////////////////////
    private void showContent(ServerConfig config) {
        if (!applyEarlyPolicies(config)) {
            // Here we go when the settings window is opened;
            // Next time we're here after we returned from the Android settings through onResume()
            return;
        }

        applyLatePolicies(config);

        sendDeviceInfoAfterReconfigure();
        scheduleDeviceInfoSending();
        scheduleInstalledAppsRun();

        if (config.getLock() != null && config.getLock()) {
            showLockScreen();
            return;
        } else if (LostModePolicy.isActive(config)) {
            // Режим «Потеряно» (V66): экран потери с контактами возврата (жёстче admin-блокировки).
            showLostModeScreen();
            return;
        } else {
            hideLockScreen(this);
        }

        // Лаунчер поднят для показа «Доступ запрещён»: не уходим на штатный рабочий стол и
        // не меняем режим лаунчера — сообщение уже показано, а возврат выполнит
        // hideBlockedAppToast() → hideApplicationNotAllowed() (см. showBlockedApp).
        // Если попытка показа не удалась (нет разрешений, пустой device ID, экран загрузки),
        // блокировка повторится при возврате HOME — иначе пользователь остался бы на рабочем
        // столе Qurity MDM с непонятным тостом (дефект 2026-12-24).
        if (pendingBlockedPackage != null && !blockToastHandled) {
            return;
        }

        // Run default launcher option
           if (config.getRunDefaultLauncher() != null && config.getRunDefaultLauncher() &&
            !getPackageName().equals(Utils.getDefaultLauncher(this)) && !Utils.isLauncherIntent(getIntent())) {
            openDefaultLauncher();
            return;
        }
        ///     ///////////////////
        if (config == null) return;

        boolean runDefault = config.getRunDefaultLauncher() != null && config.getRunDefaultLauncher();
        android.content.pm.PackageManager pm = getPackageManager();
        ComponentName aliasComponent = new ComponentName(this, "kz.qurity.mdm.launcher.ui.LauncherAlias");

        if (runDefault) {
            android.util.Log.d("DEBUG_LAUNCHER", "Режим One UI: делаем окно прозрачным перед уходом");

            // ВАЖНО: Делаем окно прозрачным ТОЛЬКО сейчас, чтобы скрыть Qurity при переключении
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));

            int state = pm.getComponentEnabledSetting(aliasComponent);
            if (state != android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                pm.setComponentEnabledSetting(
                        aliasComponent,
                        android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        android.content.pm.PackageManager.DONT_KILL_APP
                );

                try {
                    Intent intent = pm.getLaunchIntentForPackage("com.sec.android.app.launcher");
                    if (intent != null) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(intent);
                    }
                } catch (Exception e) {
                    android.util.Log.e("DEBUG_LAUNCHER", "Ошибка старта One UI", e);
                }

                finish();
                return;
            }
            return;
        }

        // --- РЕЖИМ БЛОКИРОВКИ QURITY MDM (runDefault == false) ---
        else {
            // КРИТИЧЕСКИ ВАЖНО: Принудительно возвращаем стандартный белый (или черный) фон окна.
            // Это уберет эффект прозрачности при нажатии на экран.
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.BLACK));

            int state = pm.getComponentEnabledSetting(aliasComponent);
            if (state == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                android.util.Log.w("DEBUG_LAUNCHER", "Включаем блокировку Qurity MDM");

                pm.setComponentEnabledSetting(
                        aliasComponent,
                        android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        android.content.pm.PackageManager.DONT_KILL_APP
                );

                try {
                    android.app.admin.DevicePolicyManager dpm = (android.app.admin.DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
                    ComponentName adminComponent = new ComponentName(this, AdminReceiver.class);
                    IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
                    filter.addCategory(Intent.CATEGORY_HOME);
                    filter.addCategory(Intent.CATEGORY_DEFAULT);
                    // addPersistentPreferredActivity — API 21+ (при minSdk 24 доступно всегда).
                    dpm.addPersistentPreferredActivity(adminComponent, filter, aliasComponent);
                } catch (Exception e) {
                    android.util.Log.e("DEBUG_LAUNCHER", "Ошибка addPersistentPreferredActivity", e);
                }

                Intent intent = new Intent(Intent.ACTION_MAIN);
                intent.addCategory(Intent.CATEGORY_HOME);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
                return;
            }
        }

        // Оригинальный код отрисовки рабочего стола Qurity MDM
        android.util.Log.d("DEBUG_LAUNCHER", "Отображение нормального интерфейса Qurity MDM");
        // ... ваш код отрисовки сетки приложений

        /// ////////////////////////

        if (orientationLocked && !BuildConfig.DISABLE_ORIENTATION_LOCK) {
            Utils.setOrientation(this, config);
            orientationLocked = false;
        }

        // Киоск: решение принимает единая политика (KioskCommandPolicy) — та же, что применяется
        // командой сервера enableKiosk/disableKiosk (действия геозон G5).
        if (applyKioskMode(ProUtils.kioskModeRequired(this))) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            return;
        }
        binding.setShowContent(true);
        // TODO: Somehow binding is null here which causes a crash. Not sure why this could happen.
        if ( config.getBackgroundColor() != null ) {
            try {
                binding.activityMainContentWrapper.setBackgroundColor(Color.parseColor(config.getBackgroundColor()));
            } catch (Exception e) {
                // Invalid color
                e.printStackTrace();
                binding.activityMainContentWrapper.setBackgroundColor( getResources().getColor(R.color.defaultBackground));
            }
        } else {
            binding.activityMainContentWrapper.setBackgroundColor( getResources().getColor(R.color.defaultBackground));
        }
        updateTitle(config);

        if (mainAppListAdapter == null || needRedrawContentAfterReconfigure) {
            needRedrawContentAfterReconfigure = false;

      //       if ( config.getBackgroundImageUrl() != null && config.getBackgroundImageUrl().length() > 0 ) {
       //            if (picasso == null) {
                    // Initialize it once because otherwise it doesn't work offline
       //                Picasso.Builder builder = new Picasso.Builder(this);
       //                if (BuildConfig.TRUST_ANY_CERTIFICATE) {
       //                    builder.downloader(new OkHttp3Downloader(UnsafeOkHttpClient.getUnsafeOkHttpClient()));
       //                } else {
                        // Add signature to all requests to protect against unauthorized API calls
                        // For TRUST_ANY_CERTIFICATE, we won't add signatures because it's unsafe anyway
                        // and is just a workaround to use Qurity MDM on the LAN
      //                    OkHttpClient clientWithSignature = new OkHttpClient.Builder()
      //                            .cache(new Cache(new File(getApplication().getCacheDir(), "image_cache"), 1000000L))
      //                            .addInterceptor(chain -> {
      //                                okhttp3.Request.Builder requestBuilder = chain.request().newBuilder();
      //                                String signature = InstallUtils.getRequestSignature(chain.request().url().toString());
      //                                if (signature != null) {
      //                                    requestBuilder.addHeader("X-Request-Signature", signature);
      //                                }
      //                                return chain.proceed(requestBuilder.build());

      //                            })
      //                            .build();
      //                    builder.downloader(new OkHttp3Downloader(clientWithSignature));
      //                }
      //                builder.listener(new Picasso.Listener()
      //                           {
      //                    @Override
      //                    public void onImageLoadFailed(Picasso picasso, Uri uri, Exception exception)
      //                    {
      //                        Log.e("qmdmPicassoError", "Ошибка загрузки: " + uri, exception);
                            // On fault, get the background image from the cache
                            // This is a workaround against a bug in Picasso: it doesn't display cached images by default!
      //                        picasso.load(config.getBackgroundImageUrl())
      //                                .networkPolicy(NetworkPolicy.OFFLINE)
      //                                .fit()
      //                                .centerCrop()
      //                                .into(binding.activityMainBackground);
      //                    }
      //                });


      //                picasso = builder.build();
      //            }

      //            picasso.load(config.getBackgroundImageUrl())
                    // fit and centerCrop is a workaround against a crash on too large images on some devices
      //                .fit()
      //                .centerCrop()
      //                .into(binding.activityMainBackground);

      //        } else {
      //            binding.activityMainBackground.setImageDrawable(null);
      //        }
///     ////////////////////////////////////////////////////////////
 //           if (config.getBackgroundImageUrl() != null && config.getBackgroundImageUrl().length() > 0) {
 //               final String imageUrl = config.getBackgroundImageUrl();

 //               binding.activityMainBackground.getViewTreeObserver()
 //                       .addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
 //                           @Override
 //                           public void onGlobalLayout() {
 //                               binding.activityMainBackground.getViewTreeObserver().removeOnGlobalLayoutListener(this);
 //                               int width = binding.activityMainBackground.getWidth();
 //                               int height = binding.activityMainBackground.getHeight();
 //                               if (width > 0 && height > 0) {
 //                                   loadBackgroundImage(imageUrl, width, height);
 //                               } else {
  //                                  Point size = new Point();
 //                                   getWindowManager().getDefaultDisplay().getSize(size);
 //                                   loadBackgroundImage(imageUrl, size.x, size.y);
 //                               }
 //                           }
 //                       });
 //           } else {
 //               binding.activityMainBackground.setImageDrawable(null);
 //           }
            applyWallpapers(config);
    ///////////////////////////////////////////////////////////
            Display display = getWindowManager().getDefaultDisplay();
            Point size = new Point();
            display.getSize(size);

            int width = size.x;
            int itemWidth = getResources().getDimensionPixelSize(R.dimen.app_list_item_size);

            spanCount = (int) (width * 1.0f / itemWidth);
            mainAppListAdapter = new MainAppListAdapter(this, this, this);
            mainAppListAdapter.setSpanCount(spanCount);

            binding.activityMainContent.setLayoutManager(new GridLayoutManager(this, spanCount));
            binding.activityMainContent.setAdapter(mainAppListAdapter);
            //mainAppListAdapter.notifyDataSetChanged();

            int bottomAppCount = AppShortcutManager.getInstance().getInstalledAppCount(this, true);
            if (bottomAppCount > 0) {
                bottomAppListAdapter = new BottomAppListAdapter(this, this, this);
                bottomAppListAdapter.setSpanCount(spanCount);

                binding.activityBottomLayout.setVisibility(View.VISIBLE);
                binding.activityBottomLine.setLayoutManager(new GridLayoutManager(this, bottomAppCount < spanCount ? bottomAppCount : spanCount));
                binding.activityBottomLine.setAdapter(bottomAppListAdapter);
               // bottomAppListAdapter.notifyDataSetChanged();
            } else {
                bottomAppListAdapter = null;
                binding.activityBottomLayout.setVisibility(View.GONE);
            }
        }

        applySystemBarPaddings();
        // binding.setShowContent(true);
        // We can now sleep, uh
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /**
     * Применяет режим киоска по текущему состоянию («требуется ли киоск»).
     *
     * <p><b>Единая точка применения режима.</b> Вызывается и при отрисовке рабочего стола
     * ({@code showContent}), и по команде сервера {@code enableKiosk}/{@code disableKiosk}
     * (действия геозон G5 приходят push-сообщениями и обрабатываются в ресивере). Решение
     * о конкретном действии принимает не зависящая от Android политика
     * ({@link KioskCommandPolicy}), поэтому ветвления режима не дублируются.
     *
     * @param kioskRequired требуется ли киоск ({@code ProUtils.kioskModeRequired}, учитывает
     *                      локальное переопределение, выставленное командой сервера)
     * @return {@code true}, если киоск запущен — вызывающий обязан прервать отрисовку контента
     */
    private boolean applyKioskMode(boolean kioskRequired) {
        String kioskApp = settingsHelper != null && settingsHelper.getConfig() != null
                ? settingsHelper.getConfig().getMainApp() : null;
        KioskCommandPolicy.Action action = KioskCommandPolicy.decide(
                kioskRequired, kioskApp, getPackageName(), ProUtils.isKioskModeRunning(this));

        switch (action) {
            case START:
                if (ProUtils.getKioskAppIntent(kioskApp, this) != null && startKiosk(kioskApp)) {
                    return true;
                }
                Log.e(Const.LOG_TAG, "Kiosk mode failed, proceed with the default flow");
                return false;

            case UPDATE_ALLOWED_APPS:
                // Конфигурация изменилась, лаунчер уже в киоске — обновляем список приложений.
                ProUtils.updateKioskAllowedApps(kioskApp, this, false);
                return false;

            case UNLOCK:
                // Киоск больше не требуется — выходим из lock task и показываем рабочий стол.
                ProUtils.unlockKiosk(this);
                openDefaultLauncher();
                return false;

            case NONE:
            default:
                if (kioskRequired && (kioskApp == null || kioskApp.trim().isEmpty())) {
                    Log.e(Const.LOG_TAG, "Kiosk mode disabled: please setup the main app!");
                }
                return false;
        }
    }

    // Added an option to delay restarting the kiosk app
    // Because some apps need time to finish their work
    private boolean startKiosk(String kioskApp) {
        String kioskDelayStr = settingsHelper.getAppPreference(getPackageName(), "kiosk_restart_delay_ms");
        int kioskDelay = 0;
        try {
            if (kioskDelayStr != null) {
                kioskDelay = Integer.parseInt(kioskDelayStr);
            }
        } catch (/*NumberFormat*/Exception e) {
        }
        if (kioskDelay == 0) {
            // Standard flow: no delay as earlier
            return ProUtils.startCosuKioskMode(kioskApp, MainActivity.this, false);
        } else {
            // Delayed kiosk start
            handler.postDelayed(() -> ProUtils.startCosuKioskMode(kioskApp, MainActivity.this, false), kioskDelay);
            return true;
        }
    }

    /**
     * Показывает экран блокировки.
     *
     * <p>Метод <b>идемпотентен</b> (см. {@link #lockScreenShown}). Ранее каждый вызов
     * (а он идёт из {@code showContent()} при каждом обновлении конфигурации) запускал новую
     * {@link LockActivity}: система упиралась в лимит «too many start request»
     * ({@code ActivityTaskManager: executeRequest failed}) и экран блокировки мигал.
     * Теперь при уже показанном экране обновляется только текст — без нового {@code startActivity}.
     */
    private void showLockScreen() {
        final String lockMessage = LockActivity.buildLockMessage(this);

        if (lockScreenShown) {
            // Экран уже показан: передаём только новый текст (LockActivity обработает в onNewIntent)
            Intent messageChanged = new Intent(LockActivity.ACTION_MESSAGE_CHANGED);
            messageChanged.putExtra(LockActivity.EXTRA_MESSAGE, lockMessage);
            LocalBroadcastManager.getInstance(this).sendBroadcast(messageChanged);
            RemoteLogger.log(this, Const.LOG_DEBUG, "showLockScreen skipped: already shown");
            return;
        }
        lockScreenShown = true;

        syncDeviceOwnerLockScreenInfo(lockMessage);

        // Единый путь для ВСЕХ версий Android: LockActivity — это настоящее «окно»
        // (lock task + скрытый статус-бар), а не оверлей. Оверлей оставлен только как
        // аварийный fallback, если активность не удалось запустить.
        try {
            Intent intent2 = new Intent(this.getApplicationContext(), LockActivity.class);
            intent2.putExtra("txtMessageVisible", "0");
            intent2.putExtra(LockActivity.EXTRA_MESSAGE, lockMessage);
            intent2.putExtra(LockActivity.EXTRA_LOCK_REASON, LockActivity.LOCK_REASON_ADMIN);
            intent2.putExtra("imgLogoSupervisorVisible", "4");
            intent2.putExtra("txtTitleSupervisorVisible", "4");
            intent2.putExtra("txtNameSupervisorVisible", "4");
            // Кнопка UNLOCK скрыта: блокировка снимается только администратором.
            intent2.putExtra("btnUnlockVisible", "4");
            intent2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            this.startActivityForResult(intent2, REQUEST_CODE_LOCK_ACTIVITY);
            RemoteLogger.log(this, Const.LOG_DEBUG, "Lock screen shown");
        } catch (Exception e) {
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Failed to start LockActivity, falling back to overlay: " + e.getMessage());
            if (lockScreen == null) {
                createLockScreen();
            }
            if (lockScreen != null) {
                TextView textView = lockScreen.findViewById(R.id.message);
                textView.setText(lockMessage);
                lockScreen.setVisibility(View.VISIBLE);
            } else {
                // Создать экран не удалось: заблокированное устройство покажет лаунчер,
                // но запустить приложения всё равно не сможет.
                lockScreenShown = false;
            }
        }
    }

    /**
     * Показывает экран режима «Потеряно» (V66). Отличие от {@link #showLockScreen()} — в причине:
     * LockActivity покажет контакты для возврата и отключит тайный жест админ-панели. Идемпотентно.
     */
    private void showLostModeScreen() {
        if (lockScreenShown) {
            // Экран уже показан: просим LockActivity обновить Lost-вид (контакты).
            // ВАЖНО: отдельное действие ACTION_LOST_MODE_REFRESH, а НЕ ACTION_LOST_MODE — иначе
            // повторная отправка ACTION_LOST_MODE синхронно доставлялась бы нашему же ресиверу
            // (см. case Const.ACTION_LOST_MODE) → рекурсивный цикл broadcast→showLostModeScreen→…,
            // шторм логов и ANR (дефект 2026-12-31, найден прогоном на RF8N90KMN9J).
            LocalBroadcastManager.getInstance(this)
                    .sendBroadcast(new Intent(Const.ACTION_LOST_MODE_REFRESH));
            return;
        }
        // Предохранитель цикла (дефект 2026-12-31): не пересоздавать Lost-экран чаще, чем раз в
        // LOST_RESTART_DEBOUNCE_MS. Даже если LockActivity будет завершаться в тесной петле,
        // экран останется, а лог не превратится в шторм (112k записей/22 мин на RF8N90KMN9J).
        // Проверяем ДО установки lockScreenShown: иначе отброшенный системой старт оставил бы
        // флаг true без показанного экрана и «залип» (S6 — экран появлялся с 5–6 попыток).
        long now = System.currentTimeMillis();
        if (now - lastLostScreenStartAt < LOST_RESTART_DEBOUNCE_MS) {
            return;
        }
        lastLostScreenStartAt = now;
        lockScreenShown = true;
        try {
            Intent intent = new Intent(this.getApplicationContext(), LockActivity.class);
            intent.putExtra("txtMessageVisible", "0");
            intent.putExtra(LockActivity.EXTRA_LOCK_REASON, LockActivity.LOCK_REASON_LOST);
            intent.putExtra("imgLogoSupervisorVisible", "4");
            intent.putExtra("txtTitleSupervisorVisible", "4");
            intent.putExtra("txtNameSupervisorVisible", "4");
            intent.putExtra("btnUnlockVisible", "4");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            this.startActivityForResult(intent, REQUEST_CODE_LOCK_ACTIVITY);
            RemoteLogger.log(this, Const.LOG_INFO, "Lost mode screen shown");
        } catch (Exception e) {
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Failed to start LockActivity (lost mode): " + e.getMessage());
            lockScreenShown = false;
        }
    }

    private void hideLockScreen(Context context) {
        lockScreenShown = false;
        // Возвращаем «информацию владельца» локскрина к имени организации (а не к null):
        // иначе снятие MDM-блокировки стирало бы имя организации с экрана блокировки (V62).
        String orgName = settingsHelper != null && settingsHelper.getConfig() != null
                ? settingsHelper.getConfig().getOrganizationName() : null;
        Utils.setOwnerLockScreenInfo(context, orgName);
        // Явный сигнал надёжнее finishActivity(): LockActivity запускается с
        // FLAG_ACTIVITY_NEW_TASK и lockTaskMode="always".
        LocalBroadcastManager.getInstance(context)
                .sendBroadcast(new Intent(LockActivity.ACTION_CLOSE_LOCK));
        // Режим «Потеряно» (V66): отдельный сигнал — admin-закрытие Lost-экран НЕ гасит (как SIM).
        LocalBroadcastManager.getInstance(context)
                .sendBroadcast(new Intent(Const.ACTION_CLOSE_LOST_LOCK));
        try {
            finishActivity(REQUEST_CODE_LOCK_ACTIVITY);
        } catch (Exception e) {
            // Активность могла быть уже закрыта — не критично.
        }
        // Оверлей-фолбэк (если использовался вместо LockActivity).
        if (lockScreen != null && lockScreen.getVisibility() == View.VISIBLE) {
            lockScreen.setVisibility(View.GONE);
        }
    }

    /**
     * Требуется ли блокировка экрана по уже применённой конфигурации.
     * Используется как «предохранитель» против повторных проходов showContent()/sendContent.
     */
    private boolean isLockRequiredByConfig() {
        ServerConfig config = settingsHelper != null ? settingsHelper.getConfig() : null;
        return config != null && config.getLock() != null && config.getLock();
    }

    /**
     * Устанавливает системный текст экрана блокировки через Device Owner API (Android 8.0+).
     * Позволяет менять причину блокировки без пересоздания окна лаунчера.
     *
     * <p>Реализация вынесена в {@link Utils#setOwnerLockScreenInfo(Context, String)} — там guard
     * {@code isDeviceOwner}, {@code try/catch} и локальный учёт применённого значения, чтобы имя
     * организации (V62) и причина блокировки не затирали друг друга.
     */
    private void syncDeviceOwnerLockScreenInfo(String message) {
        Utils.setOwnerLockScreenInfo(this, message);
    }

    private void notifyPolicyViolation(int cause) {
        switch (cause) {
            case Const.GPS_ON_REQUIRED:
                postDelayedSystemSettingDialog(getString(R.string.message_turn_on_gps),
                        new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), REQUEST_CODE_GPS_STATE_CHANGE);
                break;
            case Const.GPS_OFF_REQUIRED:
                postDelayedSystemSettingDialog(getString(R.string.message_turn_off_gps),
                        new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), REQUEST_CODE_GPS_STATE_CHANGE);
                break;
            case Const.MOBILE_DATA_ON_REQUIRED:
                createAndShowSystemSettingDialog(getString(R.string.message_turn_on_mobile_data), null, 0);
                break;
            case Const.MOBILE_DATA_OFF_REQUIRED:
                createAndShowSystemSettingDialog(getString(R.string.message_turn_off_mobile_data), null, 0);
                break;
        }
    }

    // Run default launcher (Qurity MDM) as if the user clicked Home button
//       private void openDefaultLauncher() {
//        Intent intent = new Intent(Intent.ACTION_MAIN);
//        intent.addCategory(Intent.CATEGORY_HOME);
//        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
//        startActivity(intent);
//    }
    ///////////////////////////////
    private void openDefaultLauncher() {
        android.util.Log.d("DEBUG_LAUNCHER", "Вызов openDefaultLauncher() - старт интента");
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_HOME);
            // NEW_TASK обязателен для запуска из контекста, который перенаправляет на домашний экран
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);

            // Завершаем текущую активити, чтобы разорвать цикл
            finish();
        } catch (Exception e) {
            android.util.Log.e("DEBUG_LAUNCHER", "Ошибка при запуске лаунчера: ", e);
        }
    }

    /// ///////////////////////////////

    // If we updated the configuration, let's send the final state to the server
    private void sendDeviceInfoAfterReconfigure() {
        if (needSendDeviceInfoAfterReconfigure) {
            needSendDeviceInfoAfterReconfigure = false;
            // Разовая отправка device info через WorkManager (старый task/SendDeviceInfoTask удалён)
            SendDeviceInfoWorker.scheduleOnce(this);
        }
    }

    private void scheduleDeviceInfoSending() {
        if (sendDeviceInfoScheduled) {
            return;
        }
        sendDeviceInfoScheduled = true;
        // Периодический heartbeat через WorkManager (вместо вложенного класса SendDeviceInfoWorker)
        SendDeviceInfoWorker.schedulePeriodic(this);
    }

    private void scheduleInstalledAppsRun() {
        List<Application> applicationsForRun = configUpdater.getApplicationsForRun();

        if (applicationsForRun.size() == 0) {
            return;
        }
        int pause = PAUSE_BETWEEN_AUTORUNS_SEC;
        while (applicationsForRun.size() > 0) {
            final Application application = applicationsForRun.get(0);
            applicationsForRun.remove(0);
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    Intent launchIntent = getPackageManager().getLaunchIntentForPackage(application.getPkg());
                    if (launchIntent != null) {
                        startActivity(launchIntent);
                    }
                }
            }, pause * 1000);
            pause += PAUSE_BETWEEN_AUTORUNS_SEC;
        }
    }

    private void updateTitle(ServerConfig config) {
        String titleType = config.getTitle();
        if (titleType != null) {
            if (titleType.equals(ServerConfig.TITLE_NONE)) {
                binding.activityMainTitle.setVisibility(View.GONE);
                return;
            }

            // Получаем строку цвета из того же источника, который будем парсить
            String textColorStr = settingsHelper.getConfig().getTextColor();

            // Безопасная проверка: строка не должна быть null и не должна быть пустой
            if (!android.text.TextUtils.isEmpty(textColorStr)) {
                try {
                    binding.activityMainTitle.setTextColor(Color.parseColor(textColorStr));
                } catch (Exception e) {
                    // Корректно логируем и устанавливаем дефолтный цвет (например, черный),
                    // чтобы интерфейс не остался нечитаемым в случае ошибки в HEX-коде
                    e.printStackTrace();
                    binding.activityMainTitle.setTextColor(Color.WHITE);
                }
            } else {
                // Опционально: задаем дефолтный цвет, если с сервера пришла пустая строка
                binding.activityMainTitle.setTextColor(Color.WHITE);
            }

            binding.activityMainTitle.setVisibility(View.VISIBLE);
            String imei = DeviceInfoProvider.getImei(this);
            if (imei == null) {
                imei = "";
            }
            String serial = DeviceInfoProvider.getSerialNumber();
            if (serial == null) {
                serial = "";
            }
            String ip = SettingsHelper.getInstance(this).getExternalIp();
            if (ip == null) {
                ip = "";
            }
            String titleText = titleType
                    .replace(ServerConfig.TITLE_DEVICE_ID, SettingsHelper.getInstance(this).getDeviceId())
                    .replace(ServerConfig.TITLE_DESCRIPTION, config.getDescription() != null ? config.getDescription() : "")
                    .replace(ServerConfig.TITLE_CUSTOM1, config.getCustom1() != null ? config.getCustom1() : "")
                    .replace(ServerConfig.TITLE_CUSTOM2, config.getCustom2() != null ? config.getCustom2() : "")
                    .replace(ServerConfig.TITLE_CUSTOM3, config.getCustom3() != null ? config.getCustom3() : "")
                    .replace(ServerConfig.TITLE_IMEI, imei)
                    .replace(ServerConfig.TITLE_SERIAL, serial)
                    .replace(ServerConfig.TITLE_EXTERNAL_IP, ip)
                    .replace("\\n", "\n");
            binding.activityMainTitle.setText(titleText);
        } else {
            binding.activityMainTitle.setVisibility(View.GONE);
        }
    }


    @Override
    protected void onDestroy() {
        super.onDestroy();

        // Direct Boot: в locked-режиме полная инициализация не выполнялась.
        unregisterUnlockReceiver();

        if (settingsHelper != null) {
            settingsHelper.setMainActivityRunning(false);
        }

        WindowManager manager = ((WindowManager)getApplicationContext().getSystemService(Context.WINDOW_SERVICE));
        if ( applicationNotAllowed != null ) {
            try {
                // isAttachedToWindow — API 19+ (при minSdk 24 доступно всегда).
                if ( applicationNotAllowed.isAttachedToWindow() ) {
                    manager.removeView( applicationNotAllowed );
                }
            } catch ( Exception e ) { /* Игнорируем */ }
        }

        if ( statusBarView != null ) {
            try {
                if ( statusBarView.isAttachedToWindow() ) {
                    manager.removeView( statusBarView );
                }
            } catch ( Exception e ) { /* Игнорируем */ }
        }

        if ( rightToolbarView != null ) {
            try {
                if ( rightToolbarView.isAttachedToWindow() ) {
                    manager.removeView( rightToolbarView );
                }
            } catch ( Exception e ) { /* Игнорируем */ }
        }

        if ( exitView != null ) {
            try {
                if ( exitView.isAttachedToWindow() ) {
                    manager.removeView( exitView );
                }
            } catch ( Exception e ) { /* Игнорируем */ }
        }

        if ( infoView != null ) {
            try {
                if ( infoView.isAttachedToWindow() ) {
                    manager.removeView( infoView );
                }
            } catch ( Exception e ) { /* Игнорируем */ }
        }

        if ( updateView != null ) {
            try {
                if ( updateView.isAttachedToWindow() ) {
                    manager.removeView( updateView );
                }
            } catch ( Exception e ) { /* Игнорируем */ }
        }

        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(receiver);
            unregisterReceiver(stateChangeReceiver);
        } catch (Exception e) {
            e.printStackTrace();
        }
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(messageReceiver);
        } catch (Exception e) {
            // Ресивер сообщений мог быть не зарегистрирован — игнорируем
        }
        /// //////////////

        /// ////////////////
    }

    @Override
    protected void onPause() {
        super.onPause();

        isBackground = true;

        dismissDialog(fileNotDownloadedDialog);
        dismissDialog(enterServerDialog);
        dismissDialog(enterDeviceIdDialog);
        dismissDialog(networkErrorDialog);
        dismissDialog(enterPasswordDialog);
        dismissDialog(historySettingsDialog);
        dismissDialog(allFilesAccessDialog);
        dismissDialog(unknownSourcesDialog);
        dismissDialog(overlaySettingsDialog);
        dismissDialog(administratorModeDialog);
        dismissDialog(deviceInfoDialog);
        dismissDialog(accessibilityServiceDialog);
        dismissDialog(systemSettingsDialog);
        dismissDialog(permissionsDialog);

        if (lockScreenShown) {
            // Экран блокировки активен — не инициируем перерисовку/переустановку конфигурации,
            // иначе получаем петлю showContent() → showLockScreen() (мигание + «too many start request»).
            RemoteLogger.log(this, Const.LOG_DEBUG, "onPause: lock screen is shown, skip launcher broadcast");
            return;
        }

        LocalBroadcastManager.getInstance( this ).sendBroadcast( new Intent( Const.ACTION_SHOW_LAUNCHER ) );
    }

    private void createAndShowAdministratorDialog() {
        dismissDialog(administratorModeDialog);
        administratorModeDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(administratorModeDialog);
        dialogAdministratorModeBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_administrator_mode,
                null,
                false );
        dialogAdministratorModeBinding.hint.setText(
                getString(R.string.dialog_administrator_mode_message, getString(R.string.white_app_name)));
        administratorModeDialog.setCancelable( false );
        administratorModeDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );

        administratorModeDialog.setContentView( dialogAdministratorModeBinding.getRoot() );
        administratorModeDialog.show();
    }

    public void skipAdminMode( View view ) {
        dismissDialog(administratorModeDialog);

        RemoteLogger.log(this, Const.LOG_INFO, "Manually skipped the device admin permissions setup");
        preferences.
                edit().
                putInt( Const.PREFERENCES_ADMINISTRATOR, Const.PREFERENCES_OFF ).
                commit();

        checkAndStartLauncher();
    }

    public void setAdminMode( View view ) {
        dismissDialog(administratorModeDialog);
        // Use a proxy activity because of an Android bug (see comment to AdminModeRequestActivity!)
        startActivity( new Intent( MainActivity.this, AdminModeRequestActivity.class ) );
    }

    private void createAndShowFileNotDownloadedDialog(String fileName) {
        dismissDialog(fileNotDownloadedDialog);
        fileNotDownloadedDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(fileNotDownloadedDialog);
        dialogFileDownloadingFailedBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_file_downloading_failed,
                null,
                false );
        int errorTextResource = this.downloadingFile ? R.string.main_file_downloading_error : R.string.main_app_downloading_error;
        dialogFileDownloadingFailedBinding.title.setText( getString(errorTextResource) + " " + fileName );
        fileNotDownloadedDialog.setCancelable( false );
        fileNotDownloadedDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );

        fileNotDownloadedDialog.setContentView( dialogFileDownloadingFailedBinding.getRoot() );
        try {
            fileNotDownloadedDialog.show();
        } catch (Exception e) {
            // BadTokenException ignored
        }
    }

    public void repeatDownloadClicked( View view ) {
        dismissDialog(fileNotDownloadedDialog);
        if (downloadingFile) {
            configUpdater.repeatDownloadFiles();
        } else {
            configUpdater.repeatDownloadApps();
        }
    }

    public void confirmDownloadFailureClicked( View view ) {
        dismissDialog(fileNotDownloadedDialog);

        if (downloadingFile) {
            configUpdater.skipDownloadFiles();
        } else {
            configUpdater.skipDownloadApps();
        }
    }

    private void createAndShowHistorySettingsDialog() {
        dismissDialog(historySettingsDialog);
        historySettingsDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(historySettingsDialog);
        dialogHistorySettingsBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_history_settings,
                null,
                false );
        dialogHistorySettingsBinding.hint.setText(
                getString(R.string.dialog_history_settings_title, getString(R.string.white_app_name)));
        historySettingsDialog.setCancelable( false );
        historySettingsDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );

        historySettingsDialog.setContentView( dialogHistorySettingsBinding.getRoot() );
        historySettingsDialog.show();
    }

    public void historyWithoutPermission( View view ) {
        dismissDialog(historySettingsDialog);

        preferences.
                edit().
                putInt( Const.PREFERENCES_USAGE_STATISTICS, Const.PREFERENCES_OFF ).
                commit();
        checkAndStartLauncher();
    }

    public void continueHistory( View view ) {
        dismissDialog(historySettingsDialog);

        startActivity( new Intent( Settings.ACTION_USAGE_ACCESS_SETTINGS ) );
    }

    private void createAndShowOverlaySettingsDialog() {
        dismissDialog(overlaySettingsDialog);
        overlaySettingsDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(overlaySettingsDialog);
        dialogOverlaySettingsBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_overlay_settings,
                null,
                false );
        dialogOverlaySettingsBinding.hint.setText(
                getString(R.string.dialog_overlay_settings_title, getString(R.string.white_app_name)));
        overlaySettingsDialog.setCancelable( false );
        overlaySettingsDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );

        overlaySettingsDialog.setContentView( dialogOverlaySettingsBinding.getRoot() );
        overlaySettingsDialog.show();
    }

    public void overlayWithoutPermission( View view ) {
        dismissDialog(overlaySettingsDialog);

        preferences.
                edit().
                putInt( Const.PREFERENCES_OVERLAY, Const.PREFERENCES_OFF ).
                commit();
        checkAndStartLauncher();
    }

    public void continueOverlay( View view ) {
        dismissDialog(overlaySettingsDialog);

        Intent intent = new Intent( Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse( "package:" + getPackageName() ) );
        try {
            startActivityForResult(intent, 1001);
        } catch (/* ActivityNotFound*/Exception e) {
            Toast.makeText(this, R.string.overlays_not_supported, Toast.LENGTH_LONG).show();
            overlayWithoutPermission(view);
        }
    }

    private void createAndShowAllFilesAccessDialog() {
        dismissDialog(allFilesAccessDialog);
        allFilesAccessDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(allFilesAccessDialog);
        dialogAllFilesAccessBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_all_files_access,
                null,
                false );
        dialogAllFilesAccessBinding.hint.setText(
                getString(R.string.dialog_all_files_access_title, getString(R.string.white_app_name)));
        allFilesAccessDialog.setCancelable( false );
        allFilesAccessDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );

        allFilesAccessDialog.setContentView( dialogAllFilesAccessBinding.getRoot() );
        allFilesAccessDialog.show();
    }

    public void allFilesWithoutPermission( View view ) {
        dismissDialog(allFilesAccessDialog);
        // Разрешение уже «спрошено» (флаг выставлен до показа диалога) — просто продолжаем
        // запуск; запись файлов будет недоступна, причина видна в логе.
        checkAndStartLauncher();
    }

    public void continueAllFilesAccess( View view ) {
        dismissDialog(allFilesAccessDialog);

        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            // Некоторые прошивки не поддерживают per-app экран — открываем общий.
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Exception e1) {
                e1.printStackTrace();
            }
        }
    }


    public void saveDeviceId( View view ) {
        String deviceId = enterDeviceIdDialogBinding.deviceId.getText().toString();
        if ( "".equals( deviceId ) ) {
            return;
        } else {
            settingsHelper.setDeviceId( deviceId );
            enterDeviceIdDialogBinding.setError( false );

            dismissDialog(enterDeviceIdDialog);

            if ( checkPermissions( true ) ) {
                Log.i(Const.LOG_TAG, "saveDeviceId(): calling updateConfig()");
                updateConfig( true );
            }
        }
    }


    public void saveServerUrl( View view ) {
        if (saveServerUrlBase()) {
            ServerServiceKeeper.resetServices();
            checkAndStartLauncher();
        }
    }


    public void networkErrorRepeatClicked( View view ) {
        dismissDialog(networkErrorDialog);

        Log.i(Const.LOG_TAG, "networkErrorRepeatClicked(): calling updateConfig()");
        updateConfig( true );
    }

    public void networkErrorResetClicked( View view ) {
        dismissDialog(networkErrorDialog);

        Log.i(Const.LOG_TAG, "networkErrorResetClicked(): calling updateConfig()");
        settingsHelper.setDeviceId("");
        settingsHelper.setBaseUrl("");
        settingsHelper.setSecondaryBaseUrl("");
        settingsHelper.setServerProject("");
        createAndShowServerDialog(false, settingsHelper.getBaseUrl(), settingsHelper.getServerProject());
    }

    public void networkErrorWifiClicked( View view ) {
        LocalBroadcastManager.getInstance(this).sendBroadcast(new Intent(Const.ACTION_ENABLE_SETTINGS));
        if (ProUtils.kioskModeRequired(this) && ProUtils.isKioskModeRunning(this)) {
            String kioskApp = settingsHelper.getConfig().getMainApp();
            ProUtils.startCosuKioskMode(kioskApp, this, true);
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
            }
        }, 500);
    }

    public void networkErrorCancelClicked(View view) {
        dismissDialog(networkErrorDialog);

        if (configFault) {
            Log.i(Const.LOG_TAG, "networkErrorCancelClicked(): no configuration available, quit");
            Toast.makeText(this, getString(R.string.critical_server_failure,
                    getString(R.string.white_app_name)), Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        Log.i(Const.LOG_TAG, "networkErrorCancelClicked()");
        if ( settingsHelper.getConfig() != null ) {
            showContent( settingsHelper.getConfig() );
            configUpdater.skipConfigLoad();
        } else {
            Log.i(Const.LOG_TAG, "networkErrorCancelClicked(): no configuration available, retrying");
            Toast.makeText(this, R.string.empty_configuration, Toast.LENGTH_LONG).show();
            configFault = true;
            updateConfig( false );
        }
    }

    public void networkErrorDetailsClicked(View view) {
        ErrorDetailsActivity.display(this, networkErrorDetails, false);
    }

    private boolean checkPermissions( boolean startSettings ) {
        // If the user didn't grant permissions, let him know and do not request until he confirms he want to retry
        if (permissionsDialog != null && permissionsDialog.isShowing()) {
            return false;
        }

        if (Utils.isDeviceOwner(this)) {
            if (settingsHelper.getConfig() != null && (ServerConfig.APP_PERMISSIONS_ASK_ALL.equals(settingsHelper.getConfig().getAppPermissions()) ||
                    ServerConfig.APP_PERMISSIONS_ASK_LOCATION.equals(settingsHelper.getConfig().getAppPermissions()))) {
                // Even in device owner mode, if "Ask for location" is requested by the admin,
                // let's ask permissions (so do nothing here, fall through)
            } else {
                // Do not request permissions if we're the device owner
                // They are added automatically
                return true;
            }
        }

        if (preferences.getInt(Const.PREFERENCES_DISABLE_LOCATION, Const.PREFERENCES_OFF) == Const.PREFERENCES_ON) {
            if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ||
                    checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ||
                    checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {

                if (startSettings) {
                    requestPermissions(new String[]{
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                            Manifest.permission.READ_PHONE_STATE
                    }, PERMISSIONS_REQUEST);
                }
                return false;
            } else {
                return true;
            }
        } else {
            return checkLocationPermissions(startSettings);
        }
    }

    // Location permissions request on Android 10 and above is rather tricky (shame on Google for their stupid logic!!!)
    // So it's implemented in a separate method
    private boolean checkLocationPermissions(boolean startSettings) {
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) ||
                checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {

            if (startSettings) {
                boolean activeModeLocation = false;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        activeModeLocation = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
                                checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                                !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION);
                    } catch (Exception e) {
                        // On some older models:
                        // java.lang.IllegalArgumentException
                        // Unknown permission: android.permission.ACCESS_BACKGROUND_LOCATION
                        // Update: since there's the Android version check, we should never be here!
                        e.printStackTrace();
                    }
                }

                if (activeModeLocation) {
                    // The following flow happened
                    // The user has enabled locations, but when the app prompted for the background location,
                    // the user clicked "Locations only in active mode".
                    // In this case, requestPermissions won't show dialog any more!
                    // So we need to open the general permissions dialog
                    // Let's confirm with the user once again, then display the settings sheet
                    try {
                        LocalBroadcastManager.getInstance(this).sendBroadcast(new Intent(Const.ACTION_ENABLE_SETTINGS));
                        new AlertDialog.Builder(MainActivity.this, R.style.QmdmBrandDialog)
                                .setMessage(getString(R.string.background_location, getString(R.string.white_app_name)))
                                .setPositiveButton(R.string.background_location_continue, (dialog, which) -> {
                                    startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", getPackageName(), null)));
                                })
                                .setNegativeButton(R.string.location_disable, (dialog, which) -> {
                                    preferences.edit().putInt(Const.PREFERENCES_DISABLE_LOCATION, Const.PREFERENCES_ON).commit();
                                    // Continue the main flow!
                                    startLauncher();
                                })
                                .create()
                                .show();
                    } catch (Exception e) {
                        // Activity closed before showing a dialog, just ignore this exception
                        e.printStackTrace();
                    }
                } else {
                    requestPermissions(new String[]{
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE,
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
                            Manifest.permission.READ_PHONE_STATE
                    }, PERMISSIONS_REQUEST);
                }
            }
            return false;
        } else {
            return true;
        }

    }

    private void createAndShowEnterPasswordDialog() {
        dismissDialog(enterPasswordDialog);
        enterPasswordDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(enterPasswordDialog);
        dialogEnterPasswordBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_enter_password,
                null,
                false );
        enterPasswordDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );
        enterPasswordDialog.setCancelable( false );

        enterPasswordDialog.setContentView( dialogEnterPasswordBinding.getRoot() );
        dialogEnterPasswordBinding.setLoading( false );
        try {
            enterPasswordDialog.show();
        } catch (Exception e) {
            // Sometimes here we get a Fatal Exception: android.view.WindowManager$BadTokenException
            // Unable to add window -- token android.os.BinderProxy@f307de for displayid = 0 is not valid; is your activity running?
            Toast.makeText(getApplicationContext(), R.string.internal_error, Toast.LENGTH_LONG).show();
        }
    }

    public void closeEnterPasswordDialog( View view ) {
        dismissDialog(enterPasswordDialog);
        if (ProUtils.kioskModeRequired(this)) {
            checkAndStartLauncher();
            updateConfig(false);
        }
    }

    public void checkAdministratorPassword( View view ) {
        long now = System.currentTimeMillis();
        AdminPasswordManager.AttemptState state = AdminPasswordManager.loadAttempts(this);
        if (AdminPasswordManager.isLocked(state, now)) {
            // Лимит попыток: временная блокировка ввода.
            dialogEnterPasswordBinding.setError( true );
            Toast.makeText(this, R.string.password_locked_out, Toast.LENGTH_LONG).show();
            RemoteLogger.log(this, Const.LOG_WARN, "Admin password entry temporarily locked (too many attempts)");
            return;
        }
        dialogEnterPasswordBinding.setLoading( true );
        GetServerConfigTask task = new GetServerConfigTask( this ) {
            @Override
            protected void onPostExecute( Integer result ) {
                dialogEnterPasswordBinding.setLoading( false );

                // Единый источник логики (онлайн-пароль из панели → локальный override →
                // производный по идентификатору устройства). Значения пароля/хеша НЕ логируются.
                String candidate = dialogEnterPasswordBinding.password.getText().toString();
                boolean ok = AdminPasswordManager.verify(MainActivity.this, candidate);
                AdminPasswordManager.saveAttempts(MainActivity.this,
                        AdminPasswordManager.next(
                                AdminPasswordManager.loadAttempts(MainActivity.this),
                                ok, System.currentTimeMillis()));

                if ( ok ) {
                    dismissDialog(enterPasswordDialog);
                    dialogEnterPasswordBinding.setError( false );

                    if (ProUtils.kioskModeRequired(MainActivity.this)) {
                        ProUtils.unlockKiosk(MainActivity.this);
                    }
                    RemoteLogger.log(MainActivity.this, Const.LOG_INFO, "Administrator panel opened");
                    startActivity( new Intent( MainActivity.this, AdminActivity.class ) );
                } else {
                    dialogEnterPasswordBinding.setError( true );
                }
            }
        };
        task.execute();
    }

    private void createAndShowUnknownSourcesDialog() {
        dismissDialog(unknownSourcesDialog);
        unknownSourcesDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(unknownSourcesDialog);
        dialogUnknownSourcesBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_unknown_sources,
                null,
                false );
        unknownSourcesDialog.setCancelable( false );
        unknownSourcesDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );

        unknownSourcesDialog.setContentView( dialogUnknownSourcesBinding.getRoot() );
        unknownSourcesDialog.show();
    }

    public void continueUnknownSources( View view ) {
        dismissDialog(unknownSourcesDialog);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            startActivity(new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS));
        } else {
            // In Android Oreo and above, permission to install packages are set per each app
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
        }
    }

    private void createAndShowMiuiPermissionsDialog(int screen) {
        dismissDialog(miuiPermissionsDialog);
        miuiPermissionsDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(miuiPermissionsDialog);
        dialogMiuiPermissionsBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_miui_permissions,
                null,
                false );
        miuiPermissionsDialog.setCancelable( false );
        miuiPermissionsDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );

        switch (screen) {
            case Const.MIUI_PERMISSIONS:
                dialogMiuiPermissionsBinding.title.setText(R.string.dialog_miui_permissions_title);
                break;
            case Const.MIUI_DEVELOPER:
                dialogMiuiPermissionsBinding.title.setText(R.string.dialog_miui_developer_title);
                break;
            case Const.MIUI_OPTIMIZATION:
                dialogMiuiPermissionsBinding.title.setText(R.string.dialog_miui_optimization_title);
                break;
        }

        miuiPermissionsDialog.setContentView( dialogMiuiPermissionsBinding.getRoot() );
        miuiPermissionsDialog.show();
    }

    public void continueMiuiPermissions( View view ) {
        String titleText = dialogMiuiPermissionsBinding.title.getText().toString();
        dismissDialog(miuiPermissionsDialog);

        LocalBroadcastManager.getInstance(this).sendBroadcast(new Intent(Const.ACTION_ENABLE_SETTINGS));
        Intent intent;
        if (titleText.equals(getString(R.string.dialog_miui_permissions_title))) {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            Uri uri = Uri.fromParts("package", getPackageName(), null);
            intent.setData(uri);
        } else if (titleText.equals(getString(R.string.dialog_miui_developer_title))) {
            intent = new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS);
        } else {
            // if (titleText.equals(getString(R.string.dialog_miui_optimization_title))
            intent = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        }
        try {
            startActivity(intent);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    // Лаунчер/MDM: системная кнопка «назад» намеренно блокируется, super не вызываем.
    @SuppressLint("MissingSuperCall")
    public void onBackPressed() {}

    @Override
    public void onAppChoose( @NonNull AppInfo resolveInfo ) {

    }

    @Override
    public boolean switchAppListAdapter(BaseAppListAdapter adapter, int direction) {
        if (adapter == mainAppListAdapter && bottomAppListAdapter != null &&
                (direction == Const.DIRECTION_RIGHT || direction == Const.DIRECTION_DOWN)) {
            bottomAppListAdapter.setFocused(true);
            return true;
        } else if (adapter == bottomAppListAdapter &&
                (direction == Const.DIRECTION_LEFT || direction == Const.DIRECTION_UP)) {
            mainAppListAdapter.setFocused(true);
            return true;
        }
        return false;
    }

    @Override
    public boolean onLongClick( View v ) {
        createAndShowEnterPasswordDialog();
        return true;

    }

    @Override
    public void onClick( View v ) {
        if (v.equals(infoView)) {
            createAndShowInfoDialog();
        } else if (v.equals(updateView)) {
            if (enterDeviceIdDialog != null && enterDeviceIdDialog.isShowing()) {
                Log.i(Const.LOG_TAG, "Occasional update request when device info is entered, ignoring!");
                return;
            }
            Log.i(Const.LOG_TAG, "updating config on request");
            binding.setShowContent(false);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            updateConfig( true );
        }
    }

    private void postDelayedSystemSettingDialog(final String message, final Intent settingsIntent) {
        postDelayedSystemSettingDialog(message, settingsIntent, null);
    }

    private void postDelayedSystemSettingDialog(final String message, final Intent settingsIntent, final Integer requestCode) {
        postDelayedSystemSettingDialog(message, settingsIntent, requestCode, false);
    }

    private void postDelayedSystemSettingDialog(final String message, final Intent settingsIntent, final Integer requestCode, final boolean forceEnableSettings) {
        if (settingsIntent != null) {
            // If settings are controlled by usage stats, safe settings are allowed, so we need to enable settings in accessibility mode only
            // Accessibility mode is only enabled when usage stats is off
            if (preferences.getInt(Const.PREFERENCES_ACCESSIBILITY_SERVICE, Const.PREFERENCES_OFF) == Const.PREFERENCES_ON || forceEnableSettings) {
                LocalBroadcastManager.getInstance(this).sendBroadcast(new Intent(Const.ACTION_ENABLE_SETTINGS));
            }
            LocalBroadcastManager.getInstance(this).sendBroadcast(new Intent(Const.ACTION_STOP_CONTROL));
        }
        // Delayed start prevents the race of ENABLE_SETTINGS handle and tapping "Next" button
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                createAndShowSystemSettingDialog(message, settingsIntent, requestCode);
            }
        }, 5000);
    }

    private void createAndShowSystemSettingDialog(final String message, final Intent settingsIntent, final Integer requestCode) {
        dismissDialog(systemSettingsDialog);
        systemSettingsDialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(systemSettingsDialog);
        dialogSystemSettingsBinding = DataBindingUtil.inflate(
                LayoutInflater.from( this ),
                R.layout.dialog_system_settings,
                null,
                false );
        systemSettingsDialog.requestWindowFeature( Window.FEATURE_NO_TITLE );
        systemSettingsDialog.setCancelable( false );

        systemSettingsDialog.setContentView( dialogSystemSettingsBinding.getRoot() );

        dialogSystemSettingsBinding.setMessage(message);

        // Since we need to send Intent to the listener, here we don't use "event" attribute in XML resource as everywhere else
        systemSettingsDialog.findViewById(R.id.continueButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismissDialog(systemSettingsDialog);
                if (settingsIntent == null) {
                    return;
                }
                // Enable settings once again, because the dialog may be shown more than 3 minutes
                // This is not necessary: the problem is resolved by clicking "Continue" in a popup window
                /*LocalBroadcastManager.getInstance( MainActivity.this ).sendBroadcast( new Intent( Const.ACTION_ENABLE_SETTINGS ) );
                // Open settings with a slight delay so Broadcast would certainly be handled
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        startActivity(settingsIntent);
                    }
                }, 300);*/
                try {
                    startActivityOptionalResult(settingsIntent, requestCode);
                } catch (/*ActivityNotFound*/Exception e) {
                    // Open settings by default
                    startActivityOptionalResult(new Intent(android.provider.Settings.ACTION_SETTINGS), requestCode);
                }
            }
        });

        try {
            systemSettingsDialog.show();
        } catch (Exception e) {
            // BadTokenException: activity closed before dialog is shown
            RemoteLogger.log(this, Const.LOG_WARN, "Failed to open a popup system dialog! " + e.getMessage());
            e.printStackTrace();
            systemSettingsDialog = null;
        }
    }

    private void startActivityOptionalResult(Intent intent, Integer requestCode) {
        if (requestCode != null) {
            startActivityForResult(intent, requestCode);
        } else {
            startActivity(intent);
        }
    }

    // The following algorithm of launcher restart works in EMUI:
    // Run EMUI_LAUNCHER_RESTARTER activity once and send the old version number to it.
    // The restarter application will check the launcher version each second, and restart it
    // when it is changed.
    private void startLauncherRestarter() {
        // Sending an intent before updating, otherwise the launcher may be terminated at any time
        Intent intent = getPackageManager().getLaunchIntentForPackage(Const.LAUNCHER_RESTARTER_PACKAGE_ID);
        if (intent == null) {
            Log.i("LauncherRestarter", "No restarter app, please add it in the config!");
            return;
        }
        intent.putExtra(Const.LAUNCHER_RESTARTER_OLD_VERSION, BuildConfig.VERSION_NAME);
        startActivity(intent);
        Log.i("LauncherRestarter", "Calling launcher restarter from the launcher");
    }

    // Create a new file from the template file
    // (replace DEVICE_NUMBER, IMEI, CUSTOM* by their values)
    private void createFileFromTemplate(File srcFile, File dstFile, String deviceId, ServerConfig config) throws IOException {
        // We are supposed to process only small text files
        // So here we are reading the whole file, replacing variables, and save the content
        // It is not optimal for large files - it would be better to replace in a stream (how?)
        String content = FileUtils.readFileToString(srcFile);
        content = content.replace("DEVICE_NUMBER", deviceId)
                .replace("CUSTOM1", config.getCustom1() != null ? config.getCustom1() : "")
                .replace("CUSTOM2", config.getCustom2() != null ? config.getCustom2() : "")
                .replace("CUSTOM3", config.getCustom3() != null ? config.getCustom3() : "");
        FileUtils.writeStringToFile(dstFile, content);
    }
}
