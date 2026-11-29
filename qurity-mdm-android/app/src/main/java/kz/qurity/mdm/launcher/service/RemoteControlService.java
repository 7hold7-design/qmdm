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

package kz.qurity.mdm.launcher.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import java.util.concurrent.atomic.AtomicBoolean;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.remote.AccessibilityFrameSource;
import kz.qurity.mdm.launcher.remote.AccessibilityInputSink;
import kz.qurity.mdm.launcher.remote.OkHttpTransportChannel;
import kz.qurity.mdm.launcher.remote.RemoteControlPolicy;
import kz.qurity.mdm.launcher.remote.RemoteControlSession;
import kz.qurity.mdm.launcher.remote.RemoteControlStarter;
import kz.qurity.mdm.launcher.remote.RemoteSessionGateway;
import kz.qurity.mdm.launcher.remote.ServerRemoteSessionGateway;
import kz.qurity.mdm.launcher.remote.SystemTimeSource;
import kz.qurity.mdm.launcher.remote.TransportChannel;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.util.RemoteLogger;

/**
 * Foreground-сервис сессии удалённого управления (G10).
 *
 * <p><b>Почему именно foreground-сервис.</b> Сессия — интерактивная работа по явной команде
 * администратора: она видима, ограничена по времени и её завершение отображается. Для
 * такого случая корректный инструмент — foreground-сервис ({@code 01-android-client.md}
 * §1.1.3). WorkManager здесь не подходит: это <b>не отложенная</b> работа, а выполняющаяся
 * «сейчас» (скилл {@code android-workmanager-notifications}: «user-visible ongoing task
 * that must keep running immediately → foreground service»).
 *
 * <p><b>Уведомление — не формальность, а требование безопасности.</b> Пользователь
 * устройства должен видеть, что его экран смотрят и им могут управлять
 * ({@code 04-security-mdm.md} §3.1). Более того, уведомление даёт возможность
 * <b>остановить сессию самому</b>: тап по действию в нём закрывает наблюдение.
 *
 * <p><b>Одна сессия на сервис.</b> Повторный старт при живой сессии не создаёт вторую:
 * два одновременных потока кадров не имеют смысла, а «кто смотрит» стало бы непонятно.
 */
public class RemoteControlService extends Service {

    /**
     * Идентификатор уведомления.
     *
     * <p>112 занят {@code LocationService}, 113 — {@code MqttService}, поэтому 114 —
     * следующий свободный: уведомления не должны перетирать друг друга.
     */
    public static final int NOTIFICATION_ID = 114;

    /** Канал уведомления сессии. */
    public static final String CHANNEL_ID = RemoteControlService.class.getName();

    /** Активна ли сессия (для внешних проверок). */
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    private volatile RemoteControlSession session;

    /** Активна ли сессия удалённого управления прямо сейчас. */
    public static boolean isRunning() {
        return RUNNING.get();
    }

    @Override
    public IBinder onBind(Intent intent) {
        // Binder не нужен: сервис управляется интентами и уведомлением.
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();

        if (RemoteControlStarter.ACTION_STOP.equals(action)) {
            // Пользователь (или администратор) остановил сессию: снимаем уведомление.
            stopSession(RemoteControlSession.CloseReason.USER, "stop requested");
            return START_NOT_STICKY;
        }

        // Повторный старт при живой сессии игнорируем: два потока кадров не нужны,
        // а «кто сейчас смотрит» стало бы неопределённым.
        if (RUNNING.get()) {
            Log.i(Const.LOG_TAG, "RemoteControlService: session already running, ignoring start");
            return START_NOT_STICKY;
        }

        // Уведомление показываем ДО любой работы: без него система снимет сервис, а
        // пользователь не узнает, что его экран смотрят (и это было бы скрытым наблюдением).
        if (!startAsForeground()) {
            return START_NOT_STICKY;
        }

        // Конвейер сессии — в фоне: сокет, кадры и TTL не должны занимать главный поток.
        // Почему не WorkManager: это НЕ отложенная работа, а выполняющаяся «сейчас»;
        // маршрутизация через него добавила бы задержку и не дала бы держать сокет.
        new Thread(this::runSession, "remote-control-session").start();

        return START_NOT_STICKY;
    }

    /**
     * Поднимает сессию: подтверждает готовность, подключается и работает до закрытия.
     *
     * <p><b>Порядок намеренно именно такой.</b> Сначала сервис уже показал уведомление
     * (видимость обязательна), затем идёт {@code claim} — и только после выдачи токена
     * открывается поток. Обратный порядок означал бы, что устройство открывает соединение
     * к серверу, ещё не подтвердив право на сессию.
     */
    private void runSession() {
        RemoteSessionGateway gateway =
                new ServerRemoteSessionGateway(this, SettingsHelper.getInstance(this).getDeviceId());

        RemoteSessionGateway.ClaimResult result = gateway.claim();
        if (result.getStatus() != RemoteSessionGateway.ClaimResult.Status.OK) {
            // Смысл отказа записываем в лог: «политика запретила» и «сеть отвалилась»
            // требуют разных действий при разборе, а наружу ничего лишнего не уходит.
            RemoteLogger.log(this, Const.LOG_WARN,
                    "Remote control: claim " + result.getStatus() + " — "
                            + (result.getMessage() == null ? "" : result.getMessage()));
            stopSession(RemoteControlSession.CloseReason.ERROR, "claim failed");
            return;
        }

        RemoteSessionGateway.RemoteSessionClaim claim = result.getClaim();

        RemoteControlSession.Listener listener = (reason, framesSent) -> {
            // Отчёт отправляем из того же места, где узнали о завершении: иначе причина
            // осталась бы только в логе устройства, а панель показывала бы «активна».
            gateway.close(reason, framesSent, null);
            stopSession(reason, "session finished");
        };

        // Серверные значения проходят проверку ПОВТОРНО на устройстве: сервер и клиент
        // обновляются не одновременно, и платформенные пределы (rate-limit съёмки) не должны
        // нарушаться даже при ошибке конфигурации на сервере.
        RemoteControlPolicy.SessionParams params =
                RemoteControlPolicy.sanitize(claim.getFps(), claim.getMaxWidth(),
                        claim.getMaxLongSide());

        RemoteControlSession session;
        try {
            // Съёмка экрана тихая только с API 30 (`takeScreenshot`), инъекция жестов — с API 24.
            // Проверка версии выполняется ДО создания компонентов: на старых системах сессия
            // заведомо не состоится, и создавать недоступные объекты незачем.
            if (Build.VERSION.SDK_INT < RemoteControlPolicy.MIN_API_LEVEL) {
                RemoteLogger.log(this, Const.LOG_WARN,
                        "Remote control: unsupported Android version, session aborted");
                gateway.close(RemoteControlSession.CloseReason.ERROR, 0L,
                        "Android version too old");
                stopSession(RemoteControlSession.CloseReason.ERROR, "unsupported version");
                return;
            }
            session = createSession(gateway, claim, params, listener);
        } catch (Throwable t) {
            // Сбой на устройстве (сервис не готов, экран не читается) — сессия не состоится:
            // сообщаем на сервер, чтобы панель не ждала «вечно».
            Log.w(Const.LOG_TAG, "RemoteControlService: session setup failed: " + t.getMessage());
            gateway.close(RemoteControlSession.CloseReason.ERROR, 0L, t.getClass().getSimpleName());
            stopSession(RemoteControlSession.CloseReason.ERROR, "setup failed");
            return;
        }

        this.session = session;

        // Размеры экрана нужны для перевода нормированных координат в пиксели.
        int[] size = screenSize();
        session.setScreenSize(size[0], size[1]);

        RemoteLogger.log(this, Const.LOG_INFO, "Remote control: session " + claim.getSessionId()
                + " started (fps=" + params.getFps() + ")");
        session.run();
    }

    /**
     * Создаёт компоненты сессии.
     *
     * <p>Вынесено в отдельный метод, помеченный {@code @RequiresApi(30)}: так требовательность
     * к версии платформы видна и компилятору, и анализатору, а не «подразумевается» проверкой
     * {@code SDK_INT} в другом месте. Это тот же приём, что у {@code AccessibilityFrameSource}.
     */
    @androidx.annotation.RequiresApi(api = Build.VERSION_CODES.R)
    private RemoteControlSession createSession(RemoteSessionGateway gateway,
                                               RemoteSessionGateway.RemoteSessionClaim claim,
                                               RemoteControlPolicy.SessionParams params,
                                               RemoteControlSession.Listener listener) {
        TransportChannel transport = new OkHttpTransportChannel(
                OkHttpTransportChannel.buildClient(ServerServiceKeeper.baseClient()),
                gateway.streamUrl(claim));
        return new RemoteControlSession(
                new AccessibilityFrameSource(params.getMaxLongSide()),
                new AccessibilityInputSink(),
                transport,
                new SystemTimeSource(),
                params,
                claim.isInjectionAllowed(),
                claim.getExpiresAtMs(),
                listener);
    }


    /**
     * Поднимает сервис как foreground с постоянным уведомлением-индикатором.
     *
     * @return {@code true}, если уведомление показано и сервис работает
     */
    private boolean startAsForeground() {
        try {
            NotificationManager manager =
                    (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager != null) {
                NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                        getString(R.string.remote_control_channel_name),
                        NotificationManager.IMPORTANCE_HIGH);
                channel.setDescription(getString(R.string.remote_control_channel_description));
                manager.createNotificationChannel(channel);
            }

            Notification notification = buildIndicatorNotification();

            // Тип foreground-сервиса не указывается: он обязателен начиная с targetSdk 34,
            // у проекта targetSdk 30 (как и у LocationService). При подъёме targetSdk сюда
            // потребуется добавить FOREGROUND_SERVICE_TYPE_SPECIAL_USE и объявить
            // соответствующее разрешение.
            startForeground(NOTIFICATION_ID, notification);
            RUNNING.set(true);
            return true;
        } catch (Throwable t) {
            // Отказ в запуске foreground означает, что индикатор показать нельзя.
            // Продолжать работу «скрыто» запрещено, поэтому сессию не начинаем.
            Log.w(Const.LOG_TAG, "RemoteControlService: failed to start foreground: "
                    + t.getMessage());
            stopSelf();
            return false;
        }
    }

    /** Уведомление-индикатор с действием «остановить» (пользователь должен иметь контроль). */
    private Notification buildIndicatorNotification() {
        Intent stopIntent = new Intent(this, RemoteControlService.class);
        stopIntent.setAction(RemoteControlStarter.ACTION_STOP);
        int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent stopPendingIntent = PendingIntent.getService(this, 0, stopIntent, pendingFlags);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.remote_control_notification_title))
                .setContentText(getString(R.string.remote_control_notification_text))
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                // Действие «остановить»: пользователь не должен зависеть от администратора,
                // чтобы прекратить наблюдение за своим экраном.
                .addAction(0, getString(R.string.remote_control_notification_stop), stopPendingIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build();
    }

    /** Останавливает сессию и снимает уведомление. */
    private void stopSession(RemoteControlSession.CloseReason reason, String detail) {
        RemoteControlSession current = session;
        if (current != null) {
            try {
                current.close(reason);
            } catch (Throwable t) {
                Log.w(Const.LOG_TAG, "RemoteControlService: close failed: " + t.getMessage());
            }
        }
        Log.i(Const.LOG_TAG, "RemoteControlService: session stopped (" + detail + ")");
        // REMOVE: уведомление-индикатор обязано исчезнуть вместе с сессией — иначе
        // пользователь видел бы «наблюдение идёт» уже после его окончания.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        RUNNING.set(false);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        RemoteControlSession current = session;
        if (current != null && current.isActive()) {
            // Сервис умирает — сессию закрываем, а не оставляем «висеть» на сервере.
            try {
                current.close(RemoteControlSession.CloseReason.ERROR);
            } catch (Throwable ignored) {
                // Завершение не должно мешать уничтожению сервиса.
            }
        }
        RUNNING.set(false);
        super.onDestroy();
    }

    /**
     * Размеры экрана в пикселях: нужны для перевода нормированных координат в пиксели.
     *
     * <p>Именно реальные размеры, а не размер окна приложения: панель видит полный кадр экрана,
     * поэтому координаты жеста должны считаться в тех же единицах. На API 30+ берётся
     * {@code getCurrentWindowMetrics} (20-й уровень и ниже уже не поддерживается сессией —
     * {@code MIN_API_LEVEL = 30}), иначе — устаревший {@code getRealMetrics}: оба пути дают
     * полный размер экрана, но новый учитывает вырезы и системные панели.
     */
    private int[] screenSize() {
        try {
            android.view.WindowManager wm =
                    (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
            if (wm == null) {
                return new int[]{0, 0};
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return metricsBounds(wm);
            }
            return legacyScreenSize(wm);
        } catch (Throwable t) {
            // Без размеров жесты работать не будут, но падать из-за этого нельзя:
            // сессия ещё может быть полезна для просмотра.
            Log.w(Const.LOG_TAG, "RemoteControlService: cannot read screen size: " + t.getMessage());
            return new int[]{0, 0};
        }
    }

    /** Новый путь (API 30+): полный размер с учётом вырезов и системных панелей. */
    @androidx.annotation.RequiresApi(api = Build.VERSION_CODES.R)
    private int[] metricsBounds(android.view.WindowManager wm) {
        android.view.WindowMetrics metrics = wm.getCurrentWindowMetrics();
        android.graphics.Rect bounds = metrics.getBounds();
        return new int[]{bounds.width(), bounds.height()};
    }

    /**
     * Устаревший путь для API 17+.
     *
     * <p>Вызывается только когда сессия в принципе возможна, но система ниже 30. Для API 16
     * используется {@link #legacyScreenSizeBelow17} — там {@code getRealMetrics} недоступен,
     * однако сессия удалённого управления на API 16 не запускается вовсе
     * ({@code RemoteControlPolicy.MIN_API_LEVEL = 30}), поэтому путь нужен лишь для того,
     * чтобы код оставался корректным на всём диапазоне {@code minSdk}.
     */
    @SuppressWarnings("deprecation")
    private int[] legacyScreenSize(android.view.WindowManager wm) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(metrics);
            return new int[]{metrics.widthPixels, metrics.heightPixels};
        }
        return legacyScreenSizeBelow17(wm);
    }

    /** API 16: {@code getRealMetrics} ещё не существует — берём размеры по {@code getMetrics}. */
    @SuppressWarnings("deprecation")
    private int[] legacyScreenSizeBelow17(android.view.WindowManager wm) {
        android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
        wm.getDefaultDisplay().getMetrics(metrics);
        return new int[]{metrics.widthPixels, metrics.heightPixels};
    }
}
