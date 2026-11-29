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

import java.util.ArrayList;
import java.util.List;

/**
 * Двойники зависимостей для тестов сессии (G10).
 *
 * <p><b>Зачем.</b> Устройство, сеть и accessibility в JVM-тесте недоступны, а логику сессии
 * проверять нужно именно там: в ней сосредоточены решения о завершении, правах и пейсинге.
 * Двойники дают полный контроль над сценарием — можно «сломать» снимок, оборвать связь или
 * подменить время, не запуская ничего настоящего.
 */
final class RemoteControlTestDoubles {

    private RemoteControlTestDoubles() {
    }

    /**
     * Часы, которыми управляет тест.
     *
     * <p>{@link #sleep(long)} не ждёт реальное время, а «продвигает» часы: иначе тест
     * на 60 кадров при 3 fps занял бы 20 секунд. Дополнительно можно ограничить число
     * «снов» — это делает цикл сессии конечно-итерационным и тест <b>детерминированным</b>
     * (без гонок потоков и таймингов).
     */
    static final class FakeTime implements TimeSource {
        private long elapsed = 0;
        private long epoch = 1_000_000L;
        /** Сколько ещё раз можно «поспать»; -1 — без ограничения. */
        private int sleepsRemaining = -1;

        /** Ограничивает число итераций цикла: после N снов {@link #sleep} бросает исключение. */
        void limitSleeps(int count) {
            this.sleepsRemaining = count;
        }

        @Override
        public long elapsedRealtime() {
            return elapsed;
        }

        @Override
        public long currentTimeMillis() {
            return epoch;
        }

        @Override
        public void sleep(long millis) throws InterruptedException {
            if (sleepsRemaining == 0) {
                // Так цикл сессии завершается предсказуемо: сессия закроется с причиной ERROR.
                throw new InterruptedException("test: sleep limit reached");
            }
            if (sleepsRemaining > 0) {
                sleepsRemaining--;
            }
            elapsed += millis;
            epoch += millis;
        }

        void advance(long millis) {
            elapsed += millis;
            epoch += millis;
        }
    }

    /** Источник кадров: настраиваемое число успешных кадров и отказов. */
    static final class FakeFrameSource implements FrameSource {
        private boolean ready = true;
        private int framesToFail = 0;
        private boolean alwaysFail = false;
        private int captured = 0;

        void setReady(boolean ready) {
            this.ready = ready;
        }

        void failNextFrames(int count) {
            this.framesToFail = count;
        }

        void setAlwaysFail(boolean alwaysFail) {
            this.alwaysFail = alwaysFail;
        }

        int getCaptured() {
            return captured;
        }

        @Override
        public boolean isReady() {
            return ready;
        }

        @Override
        public Frame capture() {
            if (alwaysFail || framesToFail > 0) {
                if (framesToFail > 0) {
                    framesToFail--;
                }
                return null;
            }
            captured++;
            return new Frame(new byte[]{1, 2, 3}, 854, 480);
        }
    }

    /** Приёмник ввода: записывает, что было выполнено (для проверок прав). */
    static final class FakeInputSink implements InputSink {
        private boolean ready = true;
        final List<String> actions = new ArrayList<>();
        /**
         * Геометрия последнего жеста: {@code "x1,y1,x2,y2,duration"}.
         *
         * <p>Нужна, чтобы отличать <b>один свайп от точки к точке</b> от набора тапов: логика
         * сессии может «растащить» протаскивание на отдельные касания, и по одному счётчику
         * действий это не увидеть.
         */
        String lastGesture;

        void setReady(boolean ready) {
            this.ready = ready;
        }

        @Override
        public boolean isReady() {
            return ready;
        }

        @Override
        public boolean tap(float x, float y) {
            actions.add("tap");
            lastGesture = x + "," + y + "," + x + "," + y + ",0";
            return true;
        }

        @Override
        public boolean swipe(float x1, float y1, float x2, float y2, long durationMs) {
            actions.add("swipe");
            lastGesture = x1 + "," + y1 + "," + x2 + "," + y2 + "," + durationMs;
            return true;
        }

        @Override
        public boolean globalAction(int action) {
            actions.add("key:" + action);
            return true;
        }

        @Override
        public boolean setText(String text) {
            // Фиксируем ФАКТ ввода, а не содержимое: как и в боевом коде, где текст
            // не логируется никогда.
            actions.add("text");
            return true;
        }
    }

    /** Канал связи: управляемый тестом. */
    static final class FakeTransport implements TransportChannel {
        private State state = State.CONNECTING;
        private Listener listener;
        final List<byte[]> sentFrames = new ArrayList<>();
        /** Сообщения, которые нужно доставить сразу после открытия соединения. */
        private final List<String> messagesOnOpen = new ArrayList<>();
        boolean closed = false;

        /** Готовит команду ввода, которую канал доставит сразу после открытия. */
        void queueMessageOnOpen(String message) {
            messagesOnOpen.add(message);
        }

        @Override
        public void connect(Listener listener) {
            this.listener = listener;
            // Открываем соединение сразу: тесту нужен предсказуемый старт.
            state = State.OPEN;
            listener.onOpen();
            // Доставляем подготовленные сообщения — это делает тест детерминированным:
            // в момент обработки сессия уже активна, и никаких гонок потоков не нужно.
            for (String message : messagesOnOpen) {
                listener.onMessage(message);
            }
        }

        @Override
        public boolean sendFrame(byte[] jpeg) {
            if (state != State.OPEN) {
                return false;
            }
            sentFrames.add(jpeg);
            return true;
        }

        @Override
        public boolean sendText(String text) {
            return state == State.OPEN;
        }

        @Override
        public void close() {
            closed = true;
            state = State.CLOSED;
        }

        /** Открыт ли канал **сейчас** — нужно для проверки порядка «отчёт → закрытие». */
        boolean isOpenNow() {
            return state == State.OPEN;
        }

        /** Переводит канал в открытое состояние (тестам нужен предсказуемый старт). */
        void forceOpen() {
            state = State.OPEN;
        }

        @Override
        public State getState() {
            return state;
        }

        /** Имитирует сбой канала: сессия обязана закрыться с причиной ERROR. */
        void failFromServer() {
            state = State.FAILED;
            if (listener != null) {
                listener.onFailure("simulated failure");
            }
        }

        /** Имитирует приход команды ввода от панели. */
        void deliverMessage(String message) {
            if (listener != null) {
                listener.onMessage(message);
            }
        }
    }

    /** Слушатель сессии: запоминает причину завершения. */
    static final class RecordingListener implements RemoteControlSession.Listener {
        RemoteControlSession.CloseReason reason;
        long framesSent = -1;
        int calls = 0;

        @Override
        public void onClosed(RemoteControlSession.CloseReason reason, long framesSent) {
            this.reason = reason;
            this.framesSent = framesSent;
            this.calls++;
        }
    }
}
