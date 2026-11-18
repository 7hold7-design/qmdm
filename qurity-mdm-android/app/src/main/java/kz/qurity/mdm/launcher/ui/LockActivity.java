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
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.util.RemoteLogger;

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

    /** Ключ extras с текстом блокировки (совпадает с MainActivity / ProUtils). */
    public static final String EXTRA_MESSAGE = "txtMessageSet";

    private TextView txtMessage;

    private final BroadcastReceiver lockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Ресивер «неубиваемый»: исключение здесь ловит default-uncaught-обработчик
            // MainActivity и завершает процесс (System.exit(0)) → лаунчер перезапускается.
            try {
                String action = intent != null ? intent.getAction() : null;
                if (ACTION_CLOSE_LOCK.equals(action)) {
                    Log.i("LockActivity", "Close requested by MainActivity");
                    closeAndReturnHome();
                } else if (ACTION_MESSAGE_CHANGED.equals(action)) {
                    applyMessage(intent.getStringExtra(EXTRA_MESSAGE));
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lock);

        txtMessage = findViewById(R.id.txtMessage);

        Intent myIntent = getIntent();
        applyVisibility(R.id.imgLogoSupervisor, myIntent.getStringExtra("imgLogoSupervisorVisible"), "0");
        applyVisibility(R.id.txtTitleSupervisor, myIntent.getStringExtra("txtTitleSupervisorVisible"), "0");
        applyVisibility(R.id.txtNameSupervisor, myIntent.getStringExtra("txtNameSupervisorVisible"), "0");
        applyVisibility(R.id.btnUnlock, myIntent.getStringExtra("btnUnlockVisible"), "0");

        View btnUnlock = findViewById(R.id.btnUnlock);
        btnUnlock.setOnClickListener(view -> unlockScreen());

        // Вариант B: ресивер живёт весь жизненный цикл активности (onCreate..onDestroy).
        // Ранее регистрация была в onResume — если экран блокировки уже в PAUSED/STOPPED
        // (типично при lockTaskMode="always" и оверлее), ACTION_CLOSE_LOCK не доходил.
        IntentFilter filter = new IntentFilter(ACTION_CLOSE_LOCK);
        filter.addAction(ACTION_MESSAGE_CHANGED);
        LocalBroadcastManager.getInstance(this).registerReceiver(lockReceiver, filter);

        applyMessage(myIntent.getStringExtra(EXTRA_MESSAGE));
    }

    @Override
    protected void onDestroy() {
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(lockReceiver);
        } catch (Exception e) {
            // Ресивер мог быть не зарегистрирован — игнорируем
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

    private void applyVisibility(int viewId, String value, String defaultValue) {
        int visibility = Integer.parseInt(value != null ? value : defaultValue);
        findViewById(viewId).setVisibility(visibility);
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
    }

    @Override
    // Экран блокировки MDM: кнопка «назад» намеренно блокируется, super не вызываем.
    @SuppressLint("MissingSuperCall")
    public void onBackPressed() {
        // Блокируем кнопку назад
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
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            boolean inLockTask = false;
            if (am != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    inLockTask = am.getLockTaskModeState() != ActivityManager.LOCK_TASK_MODE_NONE;
                } else {
                    inLockTask = am.isInLockTaskMode();
                }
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
        stopLockTaskIfRunning();
        finish();
        pressHome();
    }

    /** Требуется ли блокировка экрана по текущей конфигурации. */
    private boolean isLockRequiredByConfig() {
        ServerConfig config = SettingsHelper.getInstance(this).getConfig();
        return config != null && config.getLock() != null && config.getLock();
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
}
