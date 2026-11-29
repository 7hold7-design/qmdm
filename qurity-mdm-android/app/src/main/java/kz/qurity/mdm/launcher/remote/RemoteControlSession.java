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

package kz.qurity.mdm.launcher.remote;

/**
 * Одна сессия удалённого управления (G10): состояние, пейсинг кадров, обработка ввода.
 *
 * <p><b>Почему это отдельный класс, а не код внутри сервиса.</b> Здесь сосредоточена вся
 * логика, где ошибки дорого стоят: когда отправлять кадры, когда закрывать сессию, что
 * делать с вводом от панели. Зависимости передаются через интерфейсы
 * ({@link FrameSource}, {@link InputSink}, {@link TransportChannel}, {@link TimeSource}),
 * поэтому поведение проверяется тестами на JVM — без устройства, без сети и без accessibility.
 *
 * <p><b>Состояния.</b> {@code IDLE → CONNECTING → STREAMING → CLOSED}. Переход в
 * {@code CLOSED} возможен из любого состояния и всегда имеет <b>причину</b>: серверу в
 * отчёте нужно объяснить, что произошло.
 *
 * <p><b>Пейсинг — не оптимизация, а требование платформы.</b> {@code takeScreenshot}
 * отклоняет слишком частые вызовы: замер показал 1 успешный кадр из 10 без паузы. Поэтому
 * цикл кадров спит {@code frameIntervalMs} и не пытается «ускориться».
 *
 * <p><b>Право на ввод.</b> Проверяется дважды: пришло ли право от сервера
 * ({@code injectionAllowed}) и активна ли сессия. Оператору сервер права не даёт, поэтому
 * его сообщения не выполняются вовсе.
 */
public final class RemoteControlSession {

    /** Состояние сессии. */
    public enum State {
        /** Создана, соединение ещё не открыто. */
        IDLE,
        /** Идёт подключение к потоку. */
        CONNECTING,
        /** Кадры отправляются, ввод принимается. */
        STREAMING,
        /** Завершена (штатно или с причиной). */
        CLOSED
    }

    /** Что произошло с сессией: причина для отчёта на сервер. */
    public enum CloseReason {
        /** Администратор остановил (команда {@code stopRemoteControl}). */
        STOP,
        /** Пользователь устройства остановил (тап по уведомлению). */
        USER,
        /** Истёк срок жизни — страховка от «вечной» сессии. */
        TTL,
        /** Связь пропала (канал закрылся/сбой). */
        ERROR,
        /** Accessibility-сервис перестал работать — снимать и управлять нечем. */
        SERVICE_LOST
    }

    /** Колбэк наружу: сессия сообщает о завершении и его причине. */
    public interface Listener {
        /**
         * Сессия завершена. Вызывается <b>один раз</b>: повторные закрытия игнорируются,
         * иначе сервис отчитывался бы несколько раз.
         */
        void onClosed(CloseReason reason, long framesSent);
    }

    /**
     * Сколько подряд неудачных кадров считаем потерей источника.
     *
     * <p>Единичные отказы штатны (платформа отклоняет частые снимки). Но если кадров нет
     * много раз подряд при исправном сервисе — сессия показывала бы пустой экран, и её
     * честнее закрыть, чем держать «чёрный» поток.
     */
    private static final int MAX_CONSECUTIVE_CAPTURE_FAILURES = 20;

    private final FrameSource frameSource;
    private final InputSink inputSink;
    private final TransportChannel transport;
    private final TimeSource time;
    private final RemoteControlPolicy.SessionParams params;
    private final boolean injectionAllowed;
    private final long expiresAtMs;
    private final Listener listener;

    private volatile State state = State.IDLE;
    private volatile long framesSent = 0;
    private volatile int consecutiveCaptureFailures = 0;
    private volatile boolean closeNotified = false;

    /**
     * @param injectionAllowed право на ввод, выданное сервером ({@code ROLE_ADMIN})
     * @param expiresAtMs      срок жизни сессии (epoch millis)
     */
    public RemoteControlSession(FrameSource frameSource,
                                InputSink inputSink,
                                TransportChannel transport,
                                TimeSource time,
                                RemoteControlPolicy.SessionParams params,
                                boolean injectionAllowed,
                                long expiresAtMs,
                                Listener listener) {
        this.frameSource = frameSource;
        this.inputSink = inputSink;
        this.transport = transport;
        this.time = time;
        this.params = params;
        this.injectionAllowed = injectionAllowed;
        this.expiresAtMs = expiresAtMs;
        this.listener = listener;
    }

    public State getState() {
        return state;
    }

    public long getFramesSent() {
        return framesSent;
    }

    public boolean isInjectionAllowed() {
        return injectionAllowed;
    }

    /** Активна ли сессия (идёт поток). */
    public boolean isActive() {
        return state == State.STREAMING || state == State.CONNECTING;
    }

    /** Сообщили ли уже о закрытии (для идемпотентности отчёта). */
    boolean isCloseNotified() {
        return closeNotified;
    }

    // ================= Жизненный цикл =================

    /**
     * Начинает сессию: подключается и запускает отправку кадров.
     *
     * <p>Блокирующий метод — вызывается из фонового потока сервиса. Возврат означает, что
     * сессия завершилась: держать поток «в фоне» незачем.
     */
    public void run() {
        if (state != State.IDLE) {
            return;
        }
        state = State.CONNECTING;

        transport.connect(new TransportChannel.Listener() {
            @Override
            public void onOpen() {
                state = State.STREAMING;
            }

            @Override
            public void onMessage(String text) {
                handleMessage(text);
            }

            @Override
            public void onClosed(String reason) {
                // Поток закрыт (сервер или штатное завершение).
                close(CloseReason.STOP);
            }

            @Override
            public void onFailure(String reason) {
                // Сбой сети/протокола: сессию нужно закрыть с причиной ERROR.
                close(CloseReason.ERROR);
            }
        });

        // Цикл кадров: пока сессия активна, отправляем кадры с измеренной паузой.
        while (isActive()) {
            // 1. Страховка от «вечной» сессии: клиент закрывает себя сам.
            if (RemoteControlPolicy.isExpired(time.currentTimeMillis(), expiresAtMs)) {
                close(CloseReason.TTL);
                break;
            }
            // 2. Если снимать больше нечем (сервис отключили) — сессия бессмысленна.
            if (!frameSource.isReady()) {
                close(CloseReason.SERVICE_LOST);
                break;
            }

            sendOneFrame();

            try {
                time.sleep(params.frameIntervalMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                close(CloseReason.ERROR);
                break;
            }
        }
    }

    /** Отправляет один кадр, если канал готов. */
    private void sendOneFrame() {
        if (transport.getState() != TransportChannel.State.OPEN) {
            return;
        }
        FrameSource.Frame frame = frameSource.capture();
        if (frame == null) {
            // Единичный отказ — норма (платформа отклоняет частые снимки).
            consecutiveCaptureFailures++;
            if (consecutiveCaptureFailures >= MAX_CONSECUTIVE_CAPTURE_FAILURES) {
                // Долгий «чёрный экран» — честнее закрыть сессию, чем показывать пустоту.
                close(CloseReason.ERROR);
            }
            return;
        }
        consecutiveCaptureFailures = 0;
        if (transport.sendFrame(frame.getJpeg())) {
            framesSent++;
        }
    }

    /** Обрабатывает команду ввода от панели. */
    private void handleMessage(String text) {
        RemoteControlProtocol.Command command = RemoteControlProtocol.parse(text);
        if (command == null) {
            return;
        }
        if (RemoteControlProtocol.TYPE_PING.equals(command.getType())) {
            return;
        }

        // Право проверяется здесь, на устройстве, а не только на сервере: клиент не должен
        // выполнять ввод по одному лишь факту прихода сообщения.
        if (!RemoteControlPolicy.shouldPerformInput(injectionAllowed, isActive())) {
            return;
        }
        if (!inputSink.isReady()) {
            return;
        }

        switch (command.getType()) {
            case RemoteControlProtocol.TYPE_DOWN: {
                // Одиночное касание выполняется ТОЛЬКО здесь: `up` — no-op (иначе нажатие
                // выполнялось бы дважды, а это уже другое действие на устройстве).
                float px = RemoteControlPolicy.toPixels(command.getX(), screenWidth);
                float py = RemoteControlPolicy.toPixels(command.getY(), screenHeight);
                if (px < 0 || py < 0) {
                    return;
                }
                inputSink.tap(px, py);
                break;
            }
            case RemoteControlProtocol.TYPE_MOVE: {
                // Протаскивание — ОДИН атомарный жест от точки к точке. Разбивать его на
                // «точки» нельзя: каждая точка стала бы отдельным тапом в случайном месте
                // экрана (см. javadoc TYPE_MOVE).
                float fromX = RemoteControlPolicy.toPixels(command.getX(), screenWidth);
                float fromY = RemoteControlPolicy.toPixels(command.getY(), screenHeight);
                float toX = RemoteControlPolicy.toPixels(command.getToX(), screenWidth);
                float toY = RemoteControlPolicy.toPixels(command.getToY(), screenHeight);
                if (fromX < 0 || fromY < 0 || toX < 0 || toY < 0) {
                    return;
                }
                inputSink.swipe(fromX, fromY, toX, toY, command.getDragMs());
                break;
            }
            case RemoteControlProtocol.TYPE_UP:
                // Завершение касания: жест уже выполнен на `down`/`move`. Ничего не делаем.
                break;
            case RemoteControlProtocol.TYPE_KEY: {
                Integer action = mapKeyAction(command.getValue());
                if (action != null) {
                    inputSink.globalAction(action);
                }
                break;
            }
            case RemoteControlProtocol.TYPE_TEXT: {
                // Содержимое не логируется — только передаётся приёмнику.
                inputSink.setText(command.getValue());
                break;
            }
            default:
                break;
        }
    }

    /**
     * Сопоставляет логическое имя клавиши с константой accessibility.
     *
     * <p>Имена выбраны нейтральными («back», «home»), чтобы протокол не зависел от
     * платформенных констант Android.
     */
    private static Integer mapKeyAction(String name) {
        if (name == null) {
            return null;
        }
        switch (name) {
            case "back":
                return InputSink.ACTION_BACK;
            case "home":
                return InputSink.ACTION_HOME;
            case "recents":
                return InputSink.ACTION_RECENTS;
            case "notifications":
                return InputSink.ACTION_NOTIFICATIONS;
            default:
                return null;
        }
    }

    // ================= Закрытие =================

    /**
     * Закрывает сессию с причиной. Идемпотентно: повторный вызов (например, команда
     * остановки пришла одновременно с обрывом связи) не переписывает первую причину —
     * именно она объясняет, что случилось на самом деле.
     */
    public void close(CloseReason reason) {
        synchronized (this) {
            if (state == State.CLOSED) {
                return;
            }
            state = State.CLOSED;
        }
        // ПОРЯДОК ВАЖЕН: сначала уведомляем слушателя (он отправляет отчёт о закрытии на
        // сервер), и только потом закрываем канал. Если закрыть канал первым, сервер увидит
        // обрыв транспорта раньше отчёта и пометит сессию как сбой (`FAILED`), а сам отчёт
        // получит `404` (сессия уже не «живая») — то есть штатная остановка выглядела бы
        // как поломка. Это подтверждено локальной сквозной проверкой R20.
        notifyClosed(reason);
        try {
            transport.close();
        } catch (Throwable ignored) {
            // Канал уже мог закрыться сам — отчёт к этому моменту уже отправлен.
        }
    }

    /** Уведомляет слушателя один раз. */
    private void notifyClosed(CloseReason reason) {
        synchronized (this) {
            if (closeNotified) {
                return;
            }
            closeNotified = true;
        }
        try {
            listener.onClosed(reason, framesSent);
        } catch (Throwable t) {
            // Колбэк наружу не должен ломать завершение сессии.
        }
    }

    /** Размеры экрана задаёт сервис: у чистого класса нет доступа к ресурсам. */
    private int screenWidth = 0;
    private int screenHeight = 0;

    /** Устанавливает размеры экрана для перевода нормированных координат в пиксели. */
    public void setScreenSize(int width, int height) {
        this.screenWidth = width;
        this.screenHeight = height;
    }
}
