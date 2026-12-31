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

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.ActivityManager;
import android.app.Dialog;
import android.app.admin.DevicePolicyManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.UserManager;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.text.format.DateFormat;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.databinding.DataBindingUtil;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.databinding.DialogEnterPasswordBinding;
import kz.qurity.mdm.launcher.helper.AdminPasswordManager;
import kz.qurity.mdm.launcher.helper.AdminTotpManager;
import kz.qurity.mdm.launcher.helper.DialogStyleHelper;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.pro.LockScreenPolicy;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.LostModePolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

public class LockActivity extends AppCompatActivity {

    /** Результат разблокировки для MainActivity (REQUEST_CODE 21). */
    public static final String RESULT_UNLOCKED = "kz.qurity.mdm.launcher.LOCK_UNLOCKED";

    /**
     * Команда «закрыть экран блокировки» от MainActivity.
     *
     * <p>Надёжнее {@code finishActivity(requestCode)}: активность запускается с
     * {@code FLAG_ACTIVITY_NEW_TASK} и {@code lockTaskMode="always"}.
     */
    public static final String ACTION_CLOSE_LOCK = "kz.qurity.mdm.launcher.LOCK_CLOSE";

    /** Обновление текста уже показанного экрана блокировки (без пересоздания активности). */
    public static final String ACTION_MESSAGE_CHANGED = "kz.qurity.mdm.launcher.LOCK_MESSAGE_CHANGED";

    /**
     * Сигнал «SIM снова разрешена» — снимает ТОЛЬКО SIM-блокировку (не admin-lock).
     * Кнопки UNLOCK на экране блокировки нет, поэтому это штатный путь выхода из
     * блокировки по SIM-событию (см. {@code SimChangedReceiver}).
     */
    public static final String ACTION_CLOSE_SIM_LOCK = "kz.qurity.mdm.launcher.LOCK_CLOSE_SIM";

    /** Ключ extras с текстом блокировки (совпадает с MainActivity / ProUtils). */
    public static final String EXTRA_MESSAGE = "txtMessageSet";

    /** Причина показа экрана блокировки. */
    public static final String EXTRA_LOCK_REASON = "lockReason";
    /** Показ из-за неразрешённой SIM-карты ({@code SimChangedReceiver}). */
    public static final String LOCK_REASON_SIM = "sim";
    /** Показ по admin-блокировке ({@code configurations.lock} / {@code devices.locked}). */
    public static final String LOCK_REASON_ADMIN = "admin";

    /**
     * Показ по режиму «Потеряно» (анти-кража, V66). Отличается от admin: показываются контакты
     * для возврата, тайный жест входа в админ-панель отключён, а экран закрывается ТОЛЬКО сигналом
     * {@link Const#ACTION_CLOSE_LOST_LOCK} (admin-сигнал его не гасит — как у SIM-блокировки).
     */
    public static final String LOCK_REASON_LOST = "lost";

    private TextView txtMessage;

    /** Причина показа: {@link #LOCK_REASON_ADMIN} или {@link #LOCK_REASON_SIM}. */
    private String lockReason = LOCK_REASON_ADMIN;

    /**
     * Последнее отрисованное состояние Lost-вида ({@code true} — блок контактов показан).
     * Нужен, чтобы лог «Lost mode screen» писался только на СМЕНЕ состояния, а не на каждом
     * вызове {@link #applyLostModeIfNeeded()} (он вызывается из {@code onResume} и по сигналам;
     * логирование на каждый вызов забивало очередь логов и было усилителем цикла — дефект 2026-12-31).
     */
    private boolean lostViewActive = false;

    /**
     * Метка времени последней записи «Lost mode screen» в лог (мс, глобально для процесса).
     * Предохранитель против шторма даже при пересоздании активности: лог пишется не чаще
     * {@link #LOST_LOG_MIN_INTERVAL_MS}. Дефект 2026-12-31 (RF8N90KMN9J).
     */
    private static long lastLostLogAt = 0L;

    /** Минимальный интервал между записями «Lost mode screen» (мс). */
    private static final long LOST_LOG_MIN_INTERVAL_MS = 5000L;

    /** Применено ли «жёсткое» состояние (lock task, статус-бар, оверлеи). */
    private boolean lockedStateApplied = false;

    /** Сохранённая маска lock task-фич киоска (для восстановления при разблокировке). */
    private int savedLockTaskFeatures = -1;

    /**
     * Фаза 2: применялось ли нами на время блокировки ограничение
     * {@link UserManager#DISALLOW_CREATE_WINDOWS} (чтобы снять только своё).
     */
    private boolean windowCreationRestrictionApplied = false;

    private View statusBarBlockerView;
    private View rightBlockerView;

    // --- Тайный жест для входа в админ-панель (см. AdminPasswordManager) ---
    /** Сколько быстрых тапов по логотипу открывают диалог пароля администратора. */
    private static final int SECRET_TAP_COUNT = 5;
    /** Окно, в пределах которого считаются тапы. */
    private static final long SECRET_TAP_WINDOW_MS = 3000L;

    private int secretTapCount = 0;
    private long lastSecretTapTs = 0L;

    private Dialog enterPasswordDialog;
    private DialogEnterPasswordBinding dialogEnterPasswordBinding;
    /** Диалог второго фактора (TOTP) и его поля. */
    private Dialog enterTotpDialog;
    private EditText totpCodeInput;
    private View totpErrorView;

    /**
     * Сообщения администратора (Этап 1): показ диалогом поверх экрана блокировки — это
     * единственный экран, который видит пользователь заблокированного устройства.
     *
     * <p>Отдельный ресивер намеренно: логика самой блокировки (закрытие по admin-сигналу,
     * SIM-политика) не должна зависеть от сообщений.
     */
    private final BroadcastReceiver messageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !Const.ACTION_SHOW_MESSAGE.equals(intent.getAction())) {
                return;
            }
            MessageDialogHelper.show(LockActivity.this, intent.getStringExtra(Const.EXTRA_MESSAGE_ID));
        }
    };

    private final BroadcastReceiver lockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Ресивер «неубиваемый»: исключение здесь ловит default-uncaught-обработчик
            // MainActivity и завершает процесс (System.exit(0)) → лаунчер перезапускается.
            try {
                String action = intent != null ? intent.getAction() : null;
                if (ACTION_CLOSE_LOCK.equals(action)) {
                    // SIM-блокировка закрывается ТОЛЬКО своим сигналом (ACTION_CLOSE_SIM_LOCK) —
                    // когда вернулась разрешённая SIM или привязку сняли. Сигнал admin-закрытия от
                    // MainActivity (hideLockScreen при config.lock=false) иначе снимал бы SIM-экран
                    // сразу после показа: после синхронизации конфигурации MainActivity штатно
                    // закрывает «свой» экран блокировки и гасил бы чужой (найдено прогоном на
                    // устройстве 2026-12-17 — SIM-политика становилась фикцией).
                    if (LOCK_REASON_SIM.equals(lockReason)) {
                        Log.i("LockActivity", "Close(admin) ignored: SIM lock is active");
                    } else {
                        Log.i("LockActivity", "Close requested by MainActivity");
                        closeAndReturnHome();
                    }
                } else if (ACTION_CLOSE_SIM_LOCK.equals(action)) {
                    // Закрываем только SIM-блокировку и только если admin-lock не требуется.
                    if (LOCK_REASON_SIM.equals(lockReason) && !isLockRequiredByConfig()) {
                        Log.i("LockActivity", "Close requested: allowed SIM restored");
                        closeAndReturnHome();
                    }
                } else if (ACTION_MESSAGE_CHANGED.equals(action)) {
                    applyMessage(intent.getStringExtra(EXTRA_MESSAGE));
                } else if (Const.ACTION_CLOSE_LOST_LOCK.equals(action)) {
                    // Режим «Потеряно» снят: закрываем ТОЛЬКО Lost-экран и только если admin-lock
                    // не требуется конфигурацией (иначе MainActivity покажет его заново).
                    if (LOCK_REASON_LOST.equals(lockReason) && !isLockRequiredByConfig()) {
                        Log.i("LockActivity", "Close requested: lost mode cleared");
                        closeAndReturnHome();
                    }
                } else if (Const.ACTION_LOST_MODE.equals(action)) {
                    // Режим «Потеряно» включён: если экран уже показан по другой причине —
                    // переключаем на Lost (контакты + запрет админ-жеста). Иначе закрываемся:
                    // экран потери покажет MainActivity.
                    applyLostModeIfNeeded();
                } else if (Const.ACTION_LOST_MODE_REFRESH.equals(action)) {
                    // Обновить Lost-вид живого экрана (MainActivity уже показывает экран потери).
                    // Отдельное действие — чтобы не совпадать с ACTION_LOST_MODE (иначе цикл, 2026-12-31).
                    applyLostModeIfNeeded();
                }
            } catch (Throwable e) {
                Log.w("LockActivity", "Lock receiver error: " + e.getMessage());
            }
        }
    };

    /**
     * Формирует текст экрана блокировки из текущей конфигурации устройства.
     *
     * <p>Единый источник текста для всех точек показа (MainActivity, ProUtils): базовое
     * сообщение {@code R.string.device_locked} + причина блокировки ({@code ServerConfig.lockMessage};
     * сервер отдаёт приоритет {@code devices.lock_message}, иначе {@code configurations.lock_message}).
     * Пустая причина игнорируется, чтобы в тексте не появлялся литерал {@code "null"}.
     */
    public static String buildLockMessage(Context context) {
        SettingsHelper helper = SettingsHelper.getInstance(context);
        StringBuilder sb = new StringBuilder(
                context.getString(R.string.device_locked, helper.getDeviceId()));
        ServerConfig config = helper.getConfig();
        String adminMessage = config != null ? config.getLockMessage() : null;
        if (adminMessage != null) {
            String trimmed = adminMessage.trim();
            if (!trimmed.isEmpty()) {
                sb.append(' ').append(trimmed);
            }
        }
        return sb.toString();
    }

    /**
     * Запрос на закрытие экрана блокировки из админ-действий клиента
     * («Снять ограничения», «Выйти в системный лаунчер»).
     *
     * <p>Локально снимает флаг {@code configurations.lock} — иначе {@code MainActivity}
     * покажет экран блокировки заново сразу после закрытия — и отправляет
     * {@link #ACTION_CLOSE_LOCK}. Если экран не показан, сигнал просто игнорируется.
     *
     * <p>Изменение <b>локальное</b>: при следующей синхронизации сервер вернёт
     * актуальную политику (блокировка от {@code LOCK_DEVICE}/{@code devices.locked}
     * снова появится — это серверный инвариант).
     */
    public static void requestCloseFromAdmin(Context context) {
        if (context == null) {
            return;
        }
        try {
            SettingsHelper helper = SettingsHelper.getInstance(context);
            ServerConfig cfg = helper.getConfig();
            if (cfg != null && cfg.getLock() != null && cfg.getLock()) {
                cfg.setLock(false);
                helper.updateConfig(cfg);
            }
        } catch (Exception e) {
            Log.w("LockActivity", "requestCloseFromAdmin: failed to clear lock flag: " + e.getMessage());
        }
        try {
            LocalBroadcastManager.getInstance(context)
                    .sendBroadcast(new Intent(ACTION_CLOSE_LOCK));
        } catch (Exception e) {
            Log.w("LockActivity", "requestCloseFromAdmin: failed to send close signal: " + e.getMessage());
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lock);

        txtMessage = findViewById(R.id.txtMessage);

        // Тайный жест: несколько быстрых тапов по логотипу открывают ввод пароля
        // администратора (вход в админ-панель). Визуальных подсказок нет.
        View logo = findViewById(R.id.logo);
        if (logo != null) {
            logo.setOnClickListener(v -> registerSecretTap());
        }

        Intent myIntent = getIntent();
        lockReason = myIntent.getStringExtra(EXTRA_LOCK_REASON);
        if (lockReason == null || lockReason.length() == 0) {
            lockReason = LOCK_REASON_ADMIN;
        }

        applyVisibility(R.id.imgLogoSupervisor, myIntent.getStringExtra("imgLogoSupervisorVisible"), "0");
        applyVisibility(R.id.txtTitleSupervisor, myIntent.getStringExtra("txtTitleSupervisorVisible"), "0");
        applyVisibility(R.id.txtNameSupervisor, myIntent.getStringExtra("txtNameSupervisorVisible"), "0");
        // По умолчанию кнопка UNLOCK СКРЫТА (View.INVISIBLE = 4): блокировка снимается
        // только администратором из панели. Раньше при отсутствии extra она становилась
        // видимой — то есть экран блокировки можно было закрыть «мимо» панели.
        applyVisibility(R.id.btnUnlock, myIntent.getStringExtra("btnUnlockVisible"), String.valueOf(View.INVISIBLE));

        View btnUnlock = findViewById(R.id.btnUnlock);
        btnUnlock.setOnClickListener(view -> unlockScreen());

        // Вариант B: ресивер живёт весь жизненный цикл активности (onCreate..onDestroy).
        // Ранее регистрация была в onResume — если экран блокировки уже в PAUSED/STOPPED
        // (типично при lockTaskMode="always" и оверлее), ACTION_CLOSE_LOCK не доходил.
        IntentFilter filter = new IntentFilter(ACTION_CLOSE_LOCK);
        filter.addAction(ACTION_MESSAGE_CHANGED);
        filter.addAction(ACTION_CLOSE_SIM_LOCK);
        filter.addAction(Const.ACTION_CLOSE_LOST_LOCK);
        filter.addAction(Const.ACTION_LOST_MODE);
        // Обновление Lost-вида уже показанного экрана (отдельно от ACTION_LOST_MODE — иначе цикл).
        filter.addAction(Const.ACTION_LOST_MODE_REFRESH);
        LocalBroadcastManager.getInstance(this).registerReceiver(lockReceiver, filter);

        // Сообщения администратора: показываем поверх экрана блокировки.
        LocalBroadcastManager.getInstance(this).registerReceiver(messageReceiver,
                new IntentFilter(Const.ACTION_SHOW_MESSAGE));

        applyMessage(myIntent.getStringExtra(EXTRA_MESSAGE));

        // Режим «Потеряно» (V66): если активен — показать контакты для возврата и отключить жест.
        applyLostModeIfNeeded();

        // «Жёсткий» режим блокировки: lock task без системных возможностей, запрет
        // раскрытия статус-бара и immersive-скрытие (см. applyLockedState).
        applyLockedState();
    }

    @Override
    protected void onDestroy() {
        dismissAdminPasswordDialog();
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(lockReceiver);
        } catch (Exception e) {
            // Ресивер мог быть не зарегистрирован — игнорируем
        }
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(messageReceiver);
        } catch (Exception e) {
            // Ресивер сообщений мог быть не зарегистрирован — игнорируем
        }
        // Снимаем общесистемные настройки (lock task / статус-бар / оверлеи) только если
        // блокировка действительно завершена. Если она всё ещё требуется конфигурацией,
        // оставляем всё как есть — иначе заблокированное устройство «отпустило» бы UI.
        if (!isLockRequiredByConfig()) {
            releaseLockedState();
        }
        super.onDestroy();
    }

    /**
     * Обновляет текст сообщения. Если в интенте текст не передан (или передан пустым) —
     * берём актуальный текст из конфигурации.
     */
    private void applyMessage(String message) {
        if (message == null || message.trim().isEmpty()) {
            message = buildLockMessage(this);
        }
        if (txtMessage != null) {
            txtMessage.setText(message);
        }
    }

    /**
     * Применяет отображение режима «Потеряно» (V66): при активном режиме показывает контакты для
     * возврата и заголовок потери; иначе скрывает блок. Тайный жест админ-панели при Lost отключён
     * (см. {@link #registerSecretTap}).
     */
    private void applyLostModeIfNeeded() {
        ServerConfig config = SettingsHelper.getInstance(this).getConfig();
        boolean active = LostModePolicy.isActive(config);
        View block = findViewById(R.id.lostContactBlock);
        if (block == null) {
            return;
        }
        if (!active) {
            block.setVisibility(View.GONE);
            lostViewActive = false;
            return;
        }
        // Активируем Lost-режим на этом экране: причина — «lost» (влияет на закрытие/жест).
        lockReason = LOCK_REASON_LOST;
        block.setVisibility(View.VISIBLE);

        TextView phone = findViewById(R.id.lostContactPhone);
        TextView email = findViewById(R.id.lostContactEmail);
        String phoneValue = LostModePolicy.contactPhone(config);
        String emailValue = LostModePolicy.contactEmail(config);
        if (phone != null) {
            if (phoneValue != null) {
                phone.setText(getString(R.string.lost_mode_phone, phoneValue));
                phone.setVisibility(View.VISIBLE);
            } else {
                phone.setVisibility(View.GONE);
            }
        }
        if (email != null) {
            if (emailValue != null) {
                email.setText(getString(R.string.lost_mode_email, emailValue));
                email.setVisibility(View.VISIBLE);
            } else {
                email.setVisibility(View.GONE);
            }
        }
        // Текст: сообщение администратора (или строка по умолчанию), если не передан интентом.
        String configured = LostModePolicy.sanitizeMessage(
                config.getLostMode() != null ? config.getLostMode().getMessage() : null);
        if (txtMessage != null) {
            txtMessage.setText(configured != null ? configured : getString(R.string.lost_mode_default_message));
        }
        // Лог только на СМЕНЕ состояния (было — на каждом вызове): applyLostModeIfNeeded() идёт
        // из onResume() и по сигналам, и логирование на каждый вызов забивало очередь логов.
        // Дополнительно — временной предохранитель (глобальный, на процесс): даже при пересоздании
        // активности лог пишется не чаще, чем раз в LOST_LOG_MIN_INTERVAL_MS (дефект 2026-12-31).
        long now = System.currentTimeMillis();
        if (!lostViewActive && now - lastLostLogAt >= LOST_LOG_MIN_INTERVAL_MS) {
            lostViewActive = true;
            lastLostLogAt = now;
            RemoteLogger.log(this, Const.LOG_INFO, "Lost mode screen: " + LostModePolicy.describeForLog(config));
        }
    }

    private void applyVisibility(int viewId, String value, String defaultValue) {
        int visibility = Integer.parseInt(value != null ? value : defaultValue);
        findViewById(viewId).setVisibility(visibility);
    }

    /**
     * Переводит устройство в «жёсткий» режим блокировки (идемпотентно).
     *
     * <p>Состав (по возрастанию API):
     * <ul>
     *   <li>lock task без системных возможностей ({@code LOCK_TASK_FEATURE_NONE}, API 28+);
     *       ниже API 28 lock task и так блокирует Home/Recents/шаттер;</li>
     *   <li>{@code DevicePolicyManager.setStatusBarDisabled} (API 23+) — запрет раскрытия
     *       статус-бара на системном уровне;</li>
     *   <li>immersive-скрытие статус-бара (визуально);</li>
     *   <li>прозрачные оверлеи-заглушки на «свайпабельные» зоны — fallback для API 16–22,
     *       где DPM-способа нет.</li>
     * </ul>
     */
    private void applyLockedState() {
        if (lockedStateApplied) {
            // Уже применено — повторно подтверждаем только «хрупкие» настройки.
            ProUtils.disableStatusBar(true, this);
            applyImmersive();
            return;
        }
        lockedStateApplied = true;

        try {
            DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName admin = LegacyUtils.getAdminComponentName(this);

            if (Utils.isDeviceOwner(this)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dpm != null && admin != null) {
                    try {
                        savedLockTaskFeatures = dpm.getLockTaskFeatures(admin);
                    } catch (Exception e) {
                        savedLockTaskFeatures = -1;
                    }
                }
                // Наш пакет должен быть в белом списке lock task (киоск мог не запускаться).
                ProUtils.ensureOwnPackageInLockTask(this);
                if (!ProUtils.isKioskModeRunning(this)) {
                    try {
                        startLockTask();
                    } catch (Exception e) {
                        RemoteLogger.log(this, Const.LOG_WARN,
                                "Lock screen: failed to enter lock task: " + e.getMessage());
                    }
                }
                // Выключаем ВСЕ системные возможности (Home, Recents, шаттер, питание).
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dpm != null && admin != null) {
                    try {
                        dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE);
                    } catch (Exception e) {
                        RemoteLogger.log(this, Const.LOG_WARN,
                                "Lock screen: failed to set lock task features: " + e.getMessage());
                    }
                }
            }

            // Статус-бар: системный запрет раскрытия (API 23+), ниже — только оверлей.
            ProUtils.disableStatusBar(true, this);

            // Визуально скрываем статус-бар.
            applyImmersive();

            // Второй слой: прозрачные заглушки на верхнюю и правую «свайпабельные» зоны.
            statusBarBlockerView = ProUtils.preventStatusBarExpansion(this);
            rightBlockerView = ProUtils.preventApplicationsList(this);

            // Фаза 2 (API 23+, device owner): запрещаем СТОРОННИМ приложениям создавать окна
            // поверх экрана блокировки (тосты, full-screen intent входящего вызова,
            // оверлеи-«обманки»). Ограничение общесистемное — снимается при разблокировке.
            applyWindowCreationRestriction(true);

            // Диагностика: после включения ограничения проверяем, что наши оверлеи-заглушки
            // остались прикреплены (важно, чтобы фаза 2 не сняла собственный барьер).
            RemoteLogger.log(this, Const.LOG_DEBUG,
                    "Lock screen: blockers attached: statusBar=" + isAttached(statusBarBlockerView)
                            + ", right=" + isAttached(rightBlockerView)
                            + ", windowsRestriction=" + windowCreationRestrictionApplied);
        } catch (Throwable e) {
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Lock screen: failed to apply locked state: " + e.getMessage());
        }
    }

    /**
     * Скрывает статус-бар (immersive). Основной API — {@code WindowInsetsController}
     * (Android 11+); ниже используется устаревший {@code setSystemUiVisibility}, который
     * на этих версиях — единственный доступный способ.
     */
    private void applyImmersive() {
        try {
            Window window = getWindow();
            if (window == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false);
                WindowInsetsController controller = window.getInsetsController();
                if (controller != null) {
                    controller.hide(WindowInsets.Type.statusBars());
                    controller.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } else {
                window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                int flags = View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
                window.getDecorView().setSystemUiVisibility(flags);
            }
        } catch (Throwable e) {
            // Скрытие статус-бара не критично: DPM-запрет раскрытия и оверлей
            // продолжают действовать.
        }
    }

    /**
     * Снимает общесистемные настройки блокировки и возвращает состояние, заданное
     * конфигурацией (иначе киоск «залипнет» без Home/Recents).
     */
    private void releaseLockedState() {
        if (!lockedStateApplied) {
            return;
        }
        lockedStateApplied = false;
        try {
            ServerConfig cfg = SettingsHelper.getInstance(this).getConfig();
            boolean lockStatusBarByConfig = cfg != null && cfg.getLockStatusBar() != null
                    && cfg.getLockStatusBar();
            // Возвращаем статус-бар в состояние, требуемое конфигурацией (а не «всегда выключено»).
            ProUtils.disableStatusBar(lockStatusBarByConfig, this);

            if (Utils.isDeviceOwner(this) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
                ComponentName admin = LegacyUtils.getAdminComponentName(this);
                if (dpm != null && admin != null) {
                    int restore = savedLockTaskFeatures >= 0
                            ? savedLockTaskFeatures : ProUtils.kioskFeatures(cfg);
                    dpm.setLockTaskFeatures(admin, restore);
                }
            }

            // Фаза 2: снимаем ограничение «запрет чужих окон» (только если ставили его мы).
            applyWindowCreationRestriction(false);

            ProUtils.removeBlockingBar(this, statusBarBlockerView);
            ProUtils.removeBlockingBar(this, rightBlockerView);
            statusBarBlockerView = null;
            rightBlockerView = null;
        } catch (Throwable e) {
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Lock screen: failed to release locked state: " + e.getMessage());
        }
    }

    /**
     * Фаза 2: запрет СТОРОННИМ приложениям создавать окна поверх экрана блокировки
     * ({@link UserManager#DISALLOW_CREATE_WINDOWS}) — тосты, full-screen intent входящего
     * вызова, оверлеи-«обманки».
     *
     * <p><b>Почему только с API 23.</b> Ниже нет {@code setStatusBarDisabled}, и единственный
     * барьер статус-бара — наш оверлей {@code BlockingBar}. Включать общесистемное ограничение,
     * которое может запретить и собственные окна, «под собственным барьером» нельзя.
     *
     * <p><b>Почему учитывается конфигурация.</b> Если ограничение уже задано политикой
     * администратора ({@code configurations.restrictions}), мы им не управляем вообще —
     * иначе разблокировка молча отменила бы политику.
     */
    private void applyWindowCreationRestriction(boolean disabled) {
        if (!Utils.isDeviceOwner(this)) {
            return;
        }
        if (isWindowRestrictionRequiredByConfig()) {
            return;
        }
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = LegacyUtils.getAdminComponentName(this);
        if (dpm == null || admin == null) {
            return;
        }
        try {
            if (disabled) {
                dpm.addUserRestriction(admin, UserManager.DISALLOW_CREATE_WINDOWS);
                windowCreationRestrictionApplied = true;
            } else if (windowCreationRestrictionApplied) {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_CREATE_WINDOWS);
                windowCreationRestrictionApplied = false;
            }
        } catch (Exception e) {
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Lock screen: failed to toggle window creation restriction: " + e.getMessage());
        }
    }

    /** Требует ли конфигурация ограничение «запрет чужих окон» (тогда мы им не управляем). */
    private boolean isWindowRestrictionRequiredByConfig() {
        ServerConfig cfg = SettingsHelper.getInstance(this).getConfig();
        if (cfg == null) {
            return false;
        }
        return LockScreenPolicy.isRestrictionRequired(
                cfg.getRestrictions(), UserManager.DISALLOW_CREATE_WINDOWS);
    }

    /**
     * Диагностика: прикреплён ли оверлей-заглушка к окну. Нужна, чтобы на устройстве
     * убедиться, что ограничение фазы 2 не снимает наш собственный барьер.
     */
    private boolean isAttached(View view) {
        if (view == null) {
            return false;
        }
        return view.isAttachedToWindow();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Важно: без этого повторный startActivity с новым «txtMessageSet» молча терялся,
        // и на экране оставался текст из первого onCreate (причина «сообщение не меняется»).
        setIntent(intent);
        applyMessage(intent.getStringExtra(EXTRA_MESSAGE));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Конфигурация могла обновиться, пока экран был в фоне: передаём null,
        // чтобы текст был пересобран из актуального ServerConfig.
        applyMessage(null);
        // Режим «Потеряно» мог включиться/сняться, пока экран был в фоне.
        applyLostModeIfNeeded();
        // Система могла сбросить часть настроек блокировки — подтверждаем их снова.
        applyLockedState();
        // Сообщения администратора, накопившиеся за время простоя (пришли push-ом, пока
        // экран блокировки не был показан): показываем их пользователю.
        MessageDialogHelper.showPending(this);
    }

    @Override
    // Экран блокировки MDM: кнопка «назад» намеренно блокируется, super не вызываем.
    @SuppressLint("MissingSuperCall")
    public void onBackPressed() {
        // Блокируем кнопку назад
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return blocksKey(keyCode) || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        return blocksKey(keyCode) || super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        return blocksKey(keyCode) || super.onKeyLongPress(keyCode, event);
    }

    /**
     * Клавиши, которые на экране блокировки не должны работать вообще:
     * «Назад», «Домой», «Недавние» и «Меню».
     *
     * <p>Основной барьер — lock task без соответствующих {@code LOCK_TASK_FEATURE_*};
     * этот перехват — дополнительная защита для прошивок, которые всё же доставляют
     * клавишу приложению.
     */
    private boolean blocksKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_BACK
                || keyCode == KeyEvent.KEYCODE_HOME
                || keyCode == KeyEvent.KEYCODE_APP_SWITCH
                || keyCode == KeyEvent.KEYCODE_MENU;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            // Система может сбросить immersive-флаги и разрешение статус-бара при
            // возврате фокуса — подтверждаем «жёсткие» настройки снова.
            ProUtils.disableStatusBar(true, this);
            applyImmersive();
        }
    }

    /**
     * Вариант C: выходим из lock task перед закрытием экрана блокировки.
     *
     * <p>Активность объявлена {@code lockTaskMode="always"} (AndroidManifest), поэтому простой
     * {@code finish()} не возвращает пользователя на домашний экран: система оставляет устройство
     * в lock task, и требуется ручное нажатие Home. {@code stopLockTask()} доступен device owner
     * (или приложению, которое само вошло в lock task).
     */
    private void stopLockTaskIfRunning() {
        // Если киоск требуется (в т.ч. включён командой enableKiosk), lock task принадлежит киоску:
        // снимать его здесь нельзя. Иначе закрытие экрана блокировки по UNLOCK_DEVICE гасило бы
        // только что включённый киоск (гонка двух push-команд: enableKiosk + unlock/configUpdated).
        if (ProUtils.kioskModeRequired(this)) {
            Log.i("LockActivity", "Kiosk is required: lock task is kept running");
            return;
        }
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            boolean inLockTask = false;
            if (am != null) {
                inLockTask = am.getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE;
            }
            if (inLockTask) {
                Log.i("LockActivity", "stopLockTask() before finishing lock screen");
                stopLockTask();
            }
        } catch (Exception e) {
            Log.w("LockActivity", "stopLockTask failed", e);
        }
    }

    /**
     * Отправляет HOME-интент, чтобы вернуть пользователя на рабочий стол Qurity MDM
     * сразу после закрытия экрана блокировки (без ручного нажатия Home).
     */
    private void pressHome() {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
            RemoteLogger.log(this, Const.LOG_DEBUG, "Lock screen: sent HOME intent");
        } catch (Exception e) {
            Log.w("LockActivity", "Failed to send HOME intent", e);
        }
    }

    /**
     * Закрывает экран блокировки и возвращает пользователя на домашний экран.
     *
     * <p>Порядок важен: сначала выходим из lock task (вариант C), затем закрываем активность
     * и явно отправляем HOME. Иначе устройство остаётся в lock task, и пользователю приходится
     * вручную нажимать Home.
     *
     * <p>Если блокировка всё ещё требуется конфигурацией ({@code configurations.lock = true}) —
     * экран не «отпускаем»: не выходим из lock task и не отправляем HOME, MainActivity
     * покажет экран блокировки заново.
     */
    private void closeAndReturnHome() {
        if (isLockRequiredByConfig()) {
            // Блокировка действует: закрываем только активность, lock task и HOME не трогаем
            finish();
            return;
        }
        // Сначала возвращаем общесистемные настройки (фичи lock task, статус-бар, оверлеи),
        // затем выходим из lock task и возвращаем пользователя на рабочий стол.
        releaseLockedState();
        stopLockTaskIfRunning();
        finish();
        pressHome();
    }

    /**
     * Требуется ли блокировка экрана по текущей конфигурации.
     *
     * <p>Учитывает и admin-блокировку ({@code configurations.lock}), и режим «Потеряно» (V66):
     * для Lost-экрана «блокировка требуется» тоже верно — иначе {@code closeAndReturnHome()}
     * отправил бы HOME и закрыл Lost-экран (петля HOME ↔ Lost, дефект 2026-12-31 на RF8N90KMN9J).
     */
    private boolean isLockRequiredByConfig() {
        ServerConfig config = SettingsHelper.getInstance(this).getConfig();
        return (config != null && config.getLock() != null && config.getLock())
                || LostModePolicy.isActive(config);
    }

    /**
     * Разблокировка устройства.
     *
     * <p>Возвращаем результат {@link #RESULT_UNLOCKED} в MainActivity (она запускала
     * эту активность через {@code startActivityForResult(..., 21)}), дублируем
     * широковещательным интентом (на случай, если результат не доставлен) и закрываем
     * только себя — {@code MainActivity} остаётся в своей задаче.
     */
    public void unlockScreen() {
        try {
            Intent result = new Intent();
            result.putExtra(RESULT_UNLOCKED, true);
            setResult(RESULT_OK, result);

            LocalBroadcastManager.getInstance(getApplicationContext())
                    .sendBroadcast(new Intent(RESULT_UNLOCKED));
        } catch (Exception e) {
            Log.w("LockActivity", "Failed to notify unlock", e);
            RemoteLogger.log(this, Const.LOG_WARN, "Failed to notify unlock: " + e.getMessage());
        }
        closeAndReturnHome();
    }

    // ------------------------------------------------------------------
    // Тайный жест + диалог пароля администратора (вход в админ-панель)
    // ------------------------------------------------------------------

    /**
     * Регистрирует быстрый тап по логотипу. Несколько тапов подряд
     * ({@link #SECRET_TAP_COUNT} в пределах {@link #SECRET_TAP_WINDOW_MS}) открывают
     * диалог ввода пароля администратора. Визуальных подсказок на экране нет.
     */
    private void registerSecretTap() {
        // Режим «Потеряно»: тайный жест админ-панели ОТКЛЮЧЁН — найденное чужое устройство не
        // должно открывать админ-панель клиента (снятие режима — только с сервера). Чистое решение
        // в LostModePolicy (JVM-тесты).
        if (!LostModePolicy.isAdminGestureAllowed(lockReason)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastSecretTapTs > SECRET_TAP_WINDOW_MS) {
            secretTapCount = 0;
        }
        lastSecretTapTs = now;
        secretTapCount++;
        if (secretTapCount >= SECRET_TAP_COUNT) {
            secretTapCount = 0;
            showAdminPasswordDialog();
        }
    }

    /** Показывает диалог ввода пароля администратора поверх экрана блокировки. */
    private void showAdminPasswordDialog() {
        try {
            dismissAdminPasswordDialog();
            enterPasswordDialog = DialogStyleHelper.createBranded(this);
            DialogStyleHelper.applyRoundedWindow(enterPasswordDialog);
            dialogEnterPasswordBinding = DataBindingUtil.inflate(
                    LayoutInflater.from(this), R.layout.dialog_enter_password, null, false);
            enterPasswordDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            enterPasswordDialog.setCancelable(true);
            enterPasswordDialog.setContentView(dialogEnterPasswordBinding.getRoot());
            applySecureFlag(enterPasswordDialog);
            dialogEnterPasswordBinding.setLoading(false);
            dialogEnterPasswordBinding.setError(false);

            View login = dialogEnterPasswordBinding.getRoot().findViewById(R.id.loginButton);
            View cancel = dialogEnterPasswordBinding.getRoot().findViewById(R.id.cancelButton);
            if (login != null) {
                login.setOnClickListener(v -> attemptAdminLogin());
            }
            if (cancel != null) {
                cancel.setOnClickListener(v -> dismissAdminPasswordDialog());
            }
            enterPasswordDialog.show();
        } catch (Exception e) {
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Lock screen: failed to show admin password dialog: " + e.getMessage());
        }
    }

    /** Закрывает диалог пароля (если показан). */
    private void dismissAdminPasswordDialog() {
        try {
            if (enterPasswordDialog != null) {
                enterPasswordDialog.dismiss();
            }
        } catch (Exception ignored) {
        }
        enterPasswordDialog = null;
        dialogEnterPasswordBinding = null;
    }

    /**
     * Проверяет введённый пароль и, при успехе, открывает админ-панель
     * ({@link AdminActivity}). Устройство остаётся заблокированным: lock task не снимается.
     * Действует лимит попыток (см. {@link AdminPasswordManager}).
     */
    private void attemptAdminLogin() {
        if (dialogEnterPasswordBinding == null) {
            return;
        }
        long now = System.currentTimeMillis();
        AdminPasswordManager.AttemptState state = AdminPasswordManager.loadAttempts(this);
        if (AdminPasswordManager.isLocked(state, now)) {
            dialogEnterPasswordBinding.setError(true);
            Toast.makeText(this, R.string.password_locked_out, Toast.LENGTH_LONG).show();
            return;
        }
        String candidate = dialogEnterPasswordBinding.password.getText().toString();
        boolean ok = AdminPasswordManager.verify(this, candidate);
        AdminPasswordManager.saveAttempts(this, AdminPasswordManager.next(
                AdminPasswordManager.loadAttempts(this), ok, System.currentTimeMillis()));
        if (!ok) {
            dialogEnterPasswordBinding.setError(true);
            return;
        }
        if (AdminTotpManager.isEnabled(this)) {
            // Пароль верный, но требуется второй фактор: киоск остаётся заблокированным.
            dismissAdminPasswordDialog();
            showAdminTotpDialog();
            return;
        }
        openAdminPanel();
    }

    /** Открывает админ-панель (устройство остаётся в lock task). */
    private void openAdminPanel() {
        RemoteLogger.log(this, Const.LOG_INFO, "Administrator panel opened (lock screen)");
        try {
            startActivity(new Intent(this, AdminActivity.class));
        } catch (Exception e) {
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Lock screen: failed to open admin panel: " + e.getMessage());
        }
    }

    /** Диалог второго фактора (TOTP): показывается только после верного пароля. */
    private void showAdminTotpDialog() {
        try {
            dismissAdminTotpDialog();
            enterTotpDialog = DialogStyleHelper.createBranded(this);
            DialogStyleHelper.applyRoundedWindow(enterTotpDialog);
            enterTotpDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            enterTotpDialog.setCancelable(true);
            View content = LayoutInflater.from(this).inflate(R.layout.dialog_enter_totp, null, false);
            enterTotpDialog.setContentView(content);
            applySecureFlag(enterTotpDialog);

            totpCodeInput = content.findViewById(R.id.totpCode);
            totpErrorView = content.findViewById(R.id.totpError);
            TextView timeHint = content.findViewById(R.id.totpTimeHint);
            if (timeHint != null) {
                timeHint.setText(getString(R.string.admin_totp_time_hint,
                        DateFormat.getTimeFormat(this).format(new java.util.Date())));
            }
            View login = content.findViewById(R.id.loginButton);
            View cancel = content.findViewById(R.id.cancelButton);
            if (login != null) {
                login.setOnClickListener(v -> attemptTotpLogin());
            }
            if (cancel != null) {
                cancel.setOnClickListener(v -> dismissAdminTotpDialog());
            }
            enterTotpDialog.show();
        } catch (Exception e) {
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Lock screen: failed to show TOTP dialog: " + e.getMessage());
        }
    }

    /**
     * Проверяет код второго фактора (окно ±1 шаг, replay-guard, общий счётчик попыток)
     * и при успехе открывает админ-панель. При неверном коде диалог остаётся открытым —
     * так попытки накапливаются в одной сессии и срабатывает блокировка.
     */
    private void attemptTotpLogin() {
        if (totpCodeInput == null) {
            return;
        }
        AdminTotpManager.Status status = AdminTotpManager.verifyStepUp(this,
                totpCodeInput.getText().toString(), System.currentTimeMillis());
        switch (status) {
            case OK:
                dismissAdminTotpDialog();
                RemoteLogger.log(this, Const.LOG_INFO, "Admin TOTP accepted (lock screen)");
                openAdminPanel();
                break;
            case LOCKED:
                dismissAdminTotpDialog();
                Toast.makeText(this, R.string.password_locked_out, Toast.LENGTH_LONG).show();
                break;
            case UNAVAILABLE:
                // Fail-closed: проверить нельзя — вход не открываем, объясняем причину.
                dismissAdminTotpDialog();
                Toast.makeText(this, R.string.admin_totp_unavailable, Toast.LENGTH_LONG).show();
                break;
            case DISABLED:
                // Второй фактор отключили параллельно (например, из админ-панели).
                dismissAdminTotpDialog();
                openAdminPanel();
                break;
            default:
                // Код не подошёл. Проверяем одноразовый код восстановления: если телефон
                // администратора утерян, это единственный путь внутрь (второй фактор снимается).
                String entered = totpCodeInput.getText().toString();
                if (AdminTotpManager.disableByRecoveryCode(this, entered)) {
                    dismissAdminTotpDialog();
                    Toast.makeText(this, R.string.admin_totp_disabled, Toast.LENGTH_LONG).show();
                    RemoteLogger.log(this, Const.LOG_INFO,
                            "Admin TOTP disabled by recovery code (lock screen)");
                    openAdminPanel();
                    return;
                }
                if (totpErrorView != null) {
                    totpErrorView.setVisibility(View.VISIBLE);
                }
                RemoteLogger.log(this, Const.LOG_WARN, "Admin TOTP rejected (lock screen)");
                break;
        }
    }

    /** Закрывает диалог второго фактора (если показан). */
    private void dismissAdminTotpDialog() {
        try {
            if (enterTotpDialog != null) {
                enterTotpDialog.dismiss();
            }
        } catch (Exception ignored) {
        }
        enterTotpDialog = null;
        totpCodeInput = null;
        totpErrorView = null;
    }

    /**
     * Запрещает съёмку содержимого диалога: скриншоты, удалённая поддержка (G10)
     * и команда REMOTE_SCREENSHOT не увидят ввод пароля/кода и QR с секретом.
     */
    private void applySecureFlag(Dialog dialog) {
        try {
            if (dialog != null && dialog.getWindow() != null) {
                dialog.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,
                        WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Exception ignored) {
        }
    }
}
