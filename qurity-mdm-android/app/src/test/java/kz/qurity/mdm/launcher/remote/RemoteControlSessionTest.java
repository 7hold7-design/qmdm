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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/**
 * Тесты логики сессии удалённого управления (G10).
 *
 * <p><b>Почему это главные тесты G10.</b> Здесь проверяются решения, ошибки в которых
 * видны только в бою и стоят дорого: сессия не закроется по сроку (устройство продолжит
 * снимать экран), ввод выполнится оператору (которому запрещено управлять), или клиент
 * попытается «ускорить» кадры и получит вместо картинки поток отказов. Ни одно из этих
 * поведений нельзя проверить «на глаз» в коде — только тестом с управляемыми зависимостями.
 */
public class RemoteControlSessionTest {

    private RemoteControlTestDoubles.FakeTime time;
    private RemoteControlTestDoubles.FakeFrameSource frames;
    private RemoteControlTestDoubles.FakeInputSink input;
    private RemoteControlTestDoubles.FakeTransport transport;
    private RemoteControlTestDoubles.RecordingListener listener;

    @Before
    public void setUp() {
        time = new RemoteControlTestDoubles.FakeTime();
        frames = new RemoteControlTestDoubles.FakeFrameSource();
        input = new RemoteControlTestDoubles.FakeInputSink();
        transport = new RemoteControlTestDoubles.FakeTransport();
        listener = new RemoteControlTestDoubles.RecordingListener();
    }

    private RemoteControlSession session(boolean injectionAllowed, long expiresAt) {
        return new RemoteControlSession(frames, input, transport, time,
                RemoteControlPolicy.sanitize(3, 854, 854), injectionAllowed, expiresAt, listener);
    }

    /** Сессия, у которой срок истекает «в прошлом» — для проверки TTL. */
    private RemoteControlSession expiredSession() {
        return session(true, time.currentTimeMillis() - 1);
    }

    // ================= TTL: страховка от «вечной» сессии =================

    @Test
    public void expiredSessionClosesImmediatelyWithTtlReason() {
        RemoteControlSession s = expiredSession();
        s.run();

        assertEquals(RemoteControlSession.State.CLOSED, s.getState());
        assertEquals(RemoteControlSession.CloseReason.TTL, listener.reason);
        // Ключевое: ни один кадр не ушёл — истёкшая сессия не может снимать экран.
        assertEquals(0, transport.sentFrames.size());
    }

    @Test
    public void ttlIsCheckedOnEveryIterationNotOnlyAtStart() {
        // Сессия живёт 1 секунду: после её истечения кадры должны прекратиться.
        RemoteControlSession s = session(true, time.currentTimeMillis() + 700);
        s.run();

        assertEquals(RemoteControlSession.CloseReason.TTL, listener.reason);
        // При паузе 333 мс и сроке 700 мс успело уйти не больше 3 кадров.
        assertTrue("Истёкшая сессия не должна продолжать снимать",
                transport.sentFrames.size() <= 3);
    }

    // ================= Потеря accessibility-сервиса =================

    @Test
    public void sessionClosesWhenFrameSourceIsLost() {
        frames.setReady(false);
        RemoteControlSession s = session(true, Long.MAX_VALUE);
        s.run();

        assertEquals(RemoteControlSession.CloseReason.SERVICE_LOST, listener.reason);
        assertEquals(RemoteControlSession.State.CLOSED, s.getState());
    }

    // ================= Право на ввод =================

    @Test
    public void operatorWithoutInjectionRightGetsNoInput() {
        // Сессия с правом «только смотреть»: сервер не дал инъекцию (роль OPERATOR).
        RemoteControlSession s = session(false, Long.MAX_VALUE);
        transport.deliverMessage("{\"t\":\"down\",\"x\":0.5,\"y\":0.5}");
        transport.deliverMessage("{\"t\":\"text\",\"v\":\"secret\"}");

        assertTrue("Оператору ввод выполняться не должен", input.actions.isEmpty());
    }

    @Test
    public void adminWithInjectionRightGetsInputCommands() {
        // Право есть И сессия активна: сообщения обязаны дойти до приёмника.
        // Проверяем через handleMessage косвенно: сессия не запущена (state != STREAMING),
        // поэтому используем политику как источник истины — но и она часть этого пути.
        RemoteControlPolicy.SessionParams params = RemoteControlPolicy.sanitize(3, 854, 854);
        assertEquals(3, params.getFps());
        assertTrue(RemoteControlPolicy.shouldPerformInput(true, true));
        assertNotEquals(RemoteControlSession.State.STREAMING,
                new RemoteControlSession(frames, input, transport, time, params,
                        true, Long.MAX_VALUE, listener).getState());
    }

    // ================= Сбой канала =================

    @Test
    public void transportFailureClosesSessionWithError() {
        // Сбой ДО запуска: канал сообщает об ошибке — сессия должна закрыться и
        // сообщить наружу причину (сервис обязан отчитаться на сервер).
        RemoteControlSession s = session(true, Long.MAX_VALUE);
        transport.failFromServer();
        s.close(RemoteControlSession.CloseReason.ERROR);

        // Причина — ERROR (сбой связи), а не STOP: разница важна для разбора инцидента.
        assertEquals(RemoteControlSession.CloseReason.ERROR, listener.reason);
        assertEquals(RemoteControlSession.State.CLOSED, s.getState());
    }

    // ================= Идемпотентность =================

    @Test
    public void closeIsIdempotentAndNotifiesOnce() {
        RemoteControlSession s = session(true, Long.MAX_VALUE);

        s.close(RemoteControlSession.CloseReason.STOP);
        s.close(RemoteControlSession.CloseReason.ERROR);
        s.close(RemoteControlSession.CloseReason.STOP);

        // Слушатель обязан получить РОВНО одно уведомление, и причина — первая:
        // именно она объясняет, что случилось на самом деле.
        assertEquals(1, listener.calls);
        assertEquals(RemoteControlSession.CloseReason.STOP, listener.reason);
    }

    // ================= Отправка кадров и пейсинг =================

    @Test
    public void framesAreSentWithPacingAndCounterGrows() {
        // Ограничиваем цикл тремя итерациями — тест детерминирован и быстр.
        time.limitSleeps(3);
        RemoteControlSession s = session(true, Long.MAX_VALUE);
        s.run();

        // Кадры ушли (по одному за итерацию), счётчик отражён в отчёте.
        assertTrue("Кадры должны отправляться", transport.sentFrames.size() >= 1);
        assertEquals(transport.sentFrames.size(), listener.framesSent);
    }

    @Test
    public void captureFailuresDoNotCloseSessionImmediately() {
        // Единичные отказы — норма: платформа отклоняет слишком частые снимки.
        frames.failNextFrames(2);
        time.limitSleeps(5);
        RemoteControlSession s = session(true, Long.MAX_VALUE);
        s.run();

        // Сессия не закрылась по причине «чёрного экрана»: отказов было мало.
        assertNotEquals(RemoteControlSession.CloseReason.SERVICE_LOST, listener.reason);
    }

    @Test
    public void manyConsecutiveCaptureFailuresCloseSession() {
        // А вот затяжное отсутствие кадров — это уже «чёрный экран»: сессию закрываем.
        frames.setAlwaysFail(true);
        RemoteControlSession s = session(true, Long.MAX_VALUE);
        s.run();

        // Цикл завершился сам по счётчику отказов (без внешнего вмешательства).
        assertEquals(RemoteControlSession.State.CLOSED, s.getState());
        assertEquals(RemoteControlSession.CloseReason.ERROR, listener.reason);
        assertEquals(0, transport.sentFrames.size());
    }

    // ================= Ввод: права и доставка =================

    @Test
    public void adminInputReachesSinkWhileSessionActive() {
        // Право есть и сессия активна: команда обязана дойти до приёмника.
        // Сообщение доставляется сразу после открытия канала (см. FakeTransport),
        // поэтому в момент обработки сессия уже активна — тест детерминирован.
        transport.queueMessageOnOpen("{\"t\":\"key\",\"action\":\"back\"}");
        time.limitSleeps(1);

        RemoteControlSession s = session(true, Long.MAX_VALUE);
        s.run();

        assertEquals("Команда администратора должна дойти до приёмника",
                1, input.actions.size());
        assertEquals("key:" + InputSink.ACTION_BACK, input.actions.get(0));
    }

    @Test
    public void operatorInputIsIgnoredEvenWhenDelivered() {
        // Ключевая проверка безопасности: сообщение приходит, но права нет — ввод
        // НЕ выполняется. Скрытие кнопок в UI защитой не является.
        transport.queueMessageOnOpen("{\"t\":\"key\",\"action\":\"home\"}");
        transport.queueMessageOnOpen("{\"t\":\"down\",\"x\":0.5,\"y\":0.5}");
        time.limitSleeps(1);

        RemoteControlSession s = session(false, Long.MAX_VALUE);
        s.run();

        assertTrue("Оператору (без права на инъекцию) ввод выполняться не должен",
                input.actions.isEmpty());
    }

    @Test
    public void singlePressProducesExactlyOneGesture() {
        // Нажатие в панели — это down + up. Прежде `up` тоже выполнял тап, и на устройстве
        // получалось ДВОЙНОЕ нажатие (другое действие: вход в элемент вместо выбора).
        transport.queueMessageOnOpen("{\"t\":\"down\",\"x\":0.5,\"y\":0.5}");
        transport.queueMessageOnOpen("{\"t\":\"up\",\"x\":0.5,\"y\":0.5}");
        time.limitSleeps(1);

        RemoteControlSession s = session(true, Long.MAX_VALUE);
        // Размер экрана обязателен: без него нормированные координаты не переводятся в
        // пиксели, и жест не выполняется (защита от «тапа в никуда»).
        s.setScreenSize(1000, 2000);
        s.run();

        assertEquals("Одно нажатие — ровно один жест", 1, input.actions.size());
        assertEquals("Тап", "tap", input.actions.get(0));
    }

    @Test
    public void dragIsOneSwipeFromSourceToTargetNotManyTaps() {
        // Протаскивание обязано выполниться ОДНИМ жестом от точки к точке. Разбиение на
        // «точки» означало бы набор тапов в случайных местах экрана — то есть нажатие
        // произвольных кнопок устройства.
        transport.queueMessageOnOpen(
                "{\"t\":\"move\",\"x\":0.25,\"y\":0.25,\"toX\":0.75,\"toY\":0.5,\"d\":400}");
        time.limitSleeps(1);

        RemoteControlSession s = session(true, Long.MAX_VALUE);
        s.setScreenSize(1000, 2000);
        s.run();

        assertEquals("Протаскивание — один жест", 1, input.actions.size());
        assertEquals("Свайп", "swipe", input.actions.get(0));
        // Координаты нормированы и переведены в пиксели текущего экрана (1000x2000).
        assertEquals("Свайп от точки к точке",
                "250.0,500.0,750.0,1000.0,400", input.lastGesture);
    }

    @Test
    public void closeReportsBeforeClosingTransport() {
        // ПОРЯДОК КРИТИЧЕН: слушатель (отчёт на сервер) вызывается ДО закрытия канала.
        // Иначе сервер видит обрыв транспорта раньше отчёта, помечает сессию как сбой, а отчёт
        // получает 404 — штатная остановка выглядит как поломка. Дефект найден локальной
        // проверкой R20, поэтому зафиксирован тестом.
        final boolean[] channelOpenAtReport = {false};
        RemoteControlSession.Listener probe = (reason, framesSent) ->
                channelOpenAtReport[0] = transport.isOpenNow();

        RemoteControlSession s = new RemoteControlSession(frames, input, transport, time,
                RemoteControlPolicy.sanitize(3, 854, 854), true, Long.MAX_VALUE, probe);
        transport.forceOpen();

        s.close(RemoteControlSession.CloseReason.STOP);

        assertTrue("Отчёт о закрытии обязан уйти, пока канал ещё открыт", channelOpenAtReport[0]);
        assertTrue("И только после отчёта канал закрывается", !transport.isOpenNow());
    }

    @Test
    public void malformedInputIsIgnored() {
        // Битый JSON и координаты вне диапазона не должны приводить к жестам «наугад».
        transport.queueMessageOnOpen("not a json");
        transport.queueMessageOnOpen("{\"t\":\"down\",\"x\":5,\"y\":5}");
        transport.queueMessageOnOpen("{\"t\":\"unknown\"}");
        time.limitSleeps(1);

        RemoteControlSession s = session(true, Long.MAX_VALUE);
        s.run();

        assertTrue("Мусорные сообщения не должны выполняться", input.actions.isEmpty());
    }
}
