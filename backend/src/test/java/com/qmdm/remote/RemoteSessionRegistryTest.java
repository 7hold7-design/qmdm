package com.qmdm.remote;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты реестра соединений сессии удалённого управления (G10, R20).
 *
 * <p><b>Что здесь главное.</b> Реестр маршрутизирует кадры и ввод — то есть решает, кто
 * получит сообщение. Ошибка означает либо утечку изображения экрана не тому получателю,
 * либо «повисшее» соединение, из-за которого устройство нельзя подключить повторно.
 * Поэтому проверяются замены, отключения и пересылка «в никуда», а не только счастливый путь.
 */
class RemoteSessionRegistryTest {

    @Test
    void registerAndFindBothEnds() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket device = new FakeSocket();
        FakeSocket viewer = new FakeSocket();

        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, device);
        registry.register(1L, RemoteSessionRegistry.Peer.VIEWER, viewer);

        assertSame(device, registry.device(1L));
        assertSame(viewer, registry.viewer(1L));
        assertTrue(registry.hasSession(1L));
    }

    @Test
    void frameIsForwardedToViewerOnly() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket device = new FakeSocket();
        FakeSocket viewer = new FakeSocket();
        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, device);
        registry.register(1L, RemoteSessionRegistry.Peer.VIEWER, viewer);

        assertTrue(registry.forwardFrameToViewer(1L, new byte[]{1, 2, 3}));

        // Кадр получила РОВНО панель: устройство не должно получать своё же изображение.
        assertEquals(1, viewer.sent.size());
        assertEquals(0, device.sent.size());
    }

    @Test
    void frameIsDroppedWhenViewerAbsent() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, new FakeSocket());

        // Кадры не буферизуются: их ценность только в актуальности (adr-004, live-only).
        assertFalse(registry.forwardFrameToViewer(1L, new byte[]{1}));
    }

    @Test
    void inputIsForwardedToDeviceOnly() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket device = new FakeSocket();
        FakeSocket viewer = new FakeSocket();
        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, device);
        registry.register(1L, RemoteSessionRegistry.Peer.VIEWER, viewer);

        assertTrue(registry.forwardInputToDevice(1L, "{\"t\":\"down\"}"));

        assertEquals(1, device.sent.size());
        assertEquals(0, viewer.sent.size());
    }

    @Test
    void inputIsDroppedWhenDeviceAbsent() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        registry.register(1L, RemoteSessionRegistry.Peer.VIEWER, new FakeSocket());

        // Команда относится к моменту отправки: выполнять её «когда-нибудь потом» нельзя.
        assertFalse(registry.forwardInputToDevice(1L, "{\"t\":\"down\"}"));
    }

    @Test
    void secondDeviceConnectionReplacesFirst() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket first = new FakeSocket();
        FakeSocket second = new FakeSocket();

        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, first);
        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, second);

        // Старое соединение закрыто: два потока кадров одного устройства делали бы
        // неопределённым «кто сейчас смотрит».
        assertTrue(first.closed);
        assertSame(second, registry.device(1L));
    }

    @Test
    void staleUnregisterDoesNotDropReplacement() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket first = new FakeSocket();
        FakeSocket second = new FakeSocket();
        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, first);
        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, second);

        // Запоздалое отключение старого сокета не должно «снести» уже активное соединение.
        registry.unregister(1L, RemoteSessionRegistry.Peer.DEVICE, first);

        assertSame(second, registry.device(1L));
    }

    @Test
    void unregisterRemovesSessionWhenBothEndsGone() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket device = new FakeSocket();
        FakeSocket viewer = new FakeSocket();
        registry.register(7L, RemoteSessionRegistry.Peer.DEVICE, device);
        registry.register(7L, RemoteSessionRegistry.Peer.VIEWER, viewer);

        registry.unregister(7L, RemoteSessionRegistry.Peer.DEVICE, device);
        assertTrue(registry.hasSession(7L), "сессия жива, пока подключена панель");

        registry.unregister(7L, RemoteSessionRegistry.Peer.VIEWER, viewer);
        assertFalse(registry.hasSession(7L), "без обоих концов сессия удаляется");
    }

    @Test
    void closeSessionClosesBothEndsAndRemovesIt() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket device = new FakeSocket();
        FakeSocket viewer = new FakeSocket();
        registry.register(3L, RemoteSessionRegistry.Peer.DEVICE, device);
        registry.register(3L, RemoteSessionRegistry.Peer.VIEWER, viewer);

        registry.closeSession(3L);

        assertTrue(device.closed);
        assertTrue(viewer.closed);
        assertFalse(registry.hasSession(3L));
        assertNull(registry.device(3L));
        assertNull(registry.viewer(3L));
    }

    @Test
    void closeSessionIsIdempotent() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        registry.register(5L, RemoteSessionRegistry.Peer.DEVICE, new FakeSocket());

        registry.closeSession(5L);
        // Повторный вызов (закрытие сессии пришло вслед за разрывом) не должен падать.
        registry.closeSession(5L);

        assertFalse(registry.hasSession(5L));
    }

    @Test
    void sendToClosedSocketDoesNotThrow() {
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket viewer = new FakeSocket();
        registry.register(9L, RemoteSessionRegistry.Peer.VIEWER, viewer);
        viewer.open = false;

        // Гонка «закрылось между проверкой и отправкой» — штатный разрыв, а не падение.
        assertFalse(registry.forwardFrameToViewer(9L, new byte[]{1}));
    }

    // ================= №37: серверный счётчик кадров =================

    @Test
    void serverCountsFramesAsItForwardsThem() {
        // Техдолг №37: при остановке сессии с панели отчёт устройства уже не дойдёт (404),
        // поэтому фактическое число кадров обязан знать сервер — он их и пересылает.
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket device = new FakeSocket();
        FakeSocket viewer = new FakeSocket();
        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, device);
        registry.register(1L, RemoteSessionRegistry.Peer.VIEWER, viewer);

        registry.forwardFrameToViewer(1L, new byte[]{1});
        registry.forwardFrameToViewer(1L, new byte[]{2});
        registry.forwardFrameToViewer(1L, new byte[]{3});

        assertEquals(3L, registry.framesSent(1L));
    }

    @Test
    void framesAreNotCountedWhenViewerAbsent() {
        // Кадры «в никуда» доставленными не считаются: иначе счётчик врал бы в большую сторону.
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        registry.register(1L, RemoteSessionRegistry.Peer.DEVICE, new FakeSocket());

        assertFalse(registry.forwardFrameToViewer(1L, new byte[]{1}));
        assertEquals(0L, registry.framesSent(1L));
    }

    @Test
    void frameCounterSurvivesDisconnectAndIsReturnedOnClose() {
        // Панель закрыла вкладку / устройство переподключилось — счётчик обязан пережить
        // разрыв концов и вернуться при закрытии сессии (иначе №37 «ожил» бы снова).
        RemoteSessionRegistry registry = new RemoteSessionRegistry();
        FakeSocket device = new FakeSocket();
        FakeSocket viewer = new FakeSocket();
        registry.register(4L, RemoteSessionRegistry.Peer.DEVICE, device);
        registry.register(4L, RemoteSessionRegistry.Peer.VIEWER, viewer);
        registry.forwardFrameToViewer(4L, new byte[]{1});
        registry.forwardFrameToViewer(4L, new byte[]{2});

        registry.unregister(4L, RemoteSessionRegistry.Peer.VIEWER, viewer);
        assertEquals(2L, registry.framesSent(4L), "счётчик переживает отключение панели");

        long frames = registry.closeSession(4L);
        assertEquals(2L, frames, "при закрытии счётчик возвращается сервису");
        // И очищается: повторный closeSession не должен «видеть» старые кадры.
        assertEquals(0L, registry.closeSession(4L));
    }
}
