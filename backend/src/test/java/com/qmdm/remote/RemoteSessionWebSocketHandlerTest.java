package com.qmdm.remote;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.TextMessage;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты обработчика WebSocket сессии (G10, R20).
 *
 * <p><b>Почему этот класс появился отдельно.</b> Рукопожатие, реестр и пересылка сообщений
 * тестировались по частям, но <b>сам обработчик</b> — нет, а именно в нём живёт связка
 * «соединение → реестр». Локальная сквозная проверка показала реальный дефект:
 * {@code registry.register(...)} вообще не вызывался, поэтому кадры не находили панель
 * (пересылка искала соединение и не находила). Тесты рукопожатия и реестра этого не видели —
 * каждая проверяла свою часть, и обе работали. Здесь проверяется именно связка.
 */
public class RemoteSessionWebSocketHandlerTest {

    private RemoteSessionRegistry registry;
    private RemoteSessionWebSocketHandler handler;

    @BeforeEach
    public void setUp() {
        registry = new RemoteSessionRegistry();
        // Сервис нужен только для закрытия по потере транспорта; на путях, которые
        // проверяются здесь (регистрация и маршрутизация), он не вызывается.
        handler = new RemoteSessionWebSocketHandler(registry, null);
    }

    /** Готовит сокет так, как это делает интерсептор: с атрибутами сессии и роли. */
    private FakeSocket socket(long sessionId, RemoteSessionRegistry.Peer peer, boolean canInject) {
        FakeSocket socket = new FakeSocket();
        socket.attributes.put(RemoteSessionWebSocketHandler.ATTR_SESSION_ID, sessionId);
        socket.attributes.put(RemoteSessionWebSocketHandler.ATTR_PEER, peer);
        socket.attributes.put(RemoteSessionWebSocketHandler.ATTR_CAN_INJECT, canInject);
        return socket;
    }

    @Test
    public void connectionIsRegisteredSoFramesCanReachViewer() throws Exception {
        // ГЛАВНЫЙ тест: соединения обязаны попасть в реестр. Без этого кадр уходит «в никуда»
        // (для пересылки панель не подключена) — именно так и проявился дефект.
        FakeSocket device = socket(7L, RemoteSessionRegistry.Peer.DEVICE, true);
        FakeSocket viewer = socket(7L, RemoteSessionRegistry.Peer.VIEWER, true);

        handler.afterConnectionEstablished(device);
        handler.afterConnectionEstablished(viewer);

        assertEquals(1, registry.activeSessionIds().size(),
                "Оба конца должны быть зарегистрированы");
        assertNotNull(registry.device(7L), "Устройство должно быть найдено по сессии");
        assertNotNull(registry.viewer(7L), "Панель должна быть найдена по сессии");

        // Смысл регистрации: кадр от устройства доходит до панели.
        byte[] jpeg = new byte[]{1, 2, 3};
        handler.handleBinaryMessage(device, new BinaryMessage(jpeg));
        assertEquals(1, viewer.sent.size(), "Кадр должен быть переслан панели");
        assertTrue(viewer.sent.get(0) instanceof BinaryMessage);
    }

    @Test
    public void connectionWithoutAttributesIsClosed() throws Exception {
        // Соединение без атрибутов прошло мимо аутентификации: обслуживать его нельзя.
        FakeSocket anonymous = new FakeSocket();
        handler.afterConnectionEstablished(anonymous);

        assertTrue(anonymous.closed, "Неаутентифицированное соединение должно быть закрыто");
        assertTrue(registry.activeSessionIds().isEmpty(), "В реестр оно попасть не должно");
    }

    @Test
    public void inputFromPanelReachesDeviceOnlyWhenInjectionAllowed() throws Exception {
        FakeSocket device = socket(3L, RemoteSessionRegistry.Peer.DEVICE, true);
        FakeSocket viewerAllowed = socket(3L, RemoteSessionRegistry.Peer.VIEWER, true);
        handler.afterConnectionEstablished(device);
        handler.afterConnectionEstablished(viewerAllowed);

        handler.handleTextMessage(viewerAllowed,
                new TextMessage("{\"t\":\"down\",\"x\":0.5,\"y\":0.5}"));
        assertEquals(1, device.sent.size(), "Ввод администратора доходит до устройства");

        // Оператор (без права): сообщение НЕ должно дойти до устройства.
        FakeSocket device2 = socket(4L, RemoteSessionRegistry.Peer.DEVICE, true);
        FakeSocket viewerDenied = socket(4L, RemoteSessionRegistry.Peer.VIEWER, false);
        handler.afterConnectionEstablished(device2);
        handler.afterConnectionEstablished(viewerDenied);

        handler.handleTextMessage(viewerDenied,
                new TextMessage("{\"t\":\"down\",\"x\":0.5,\"y\":0.5}"));
        assertTrue(device2.sent.isEmpty(), "Ввод без права не должен дойти до устройства");
    }

    @Test
    public void binaryFrameFromViewerIsIgnored() throws Exception {
        // Панель не может «подсунуть» изображение как экран устройства.
        FakeSocket device = socket(5L, RemoteSessionRegistry.Peer.DEVICE, true);
        FakeSocket viewer = socket(5L, RemoteSessionRegistry.Peer.VIEWER, true);
        handler.afterConnectionEstablished(device);
        handler.afterConnectionEstablished(viewer);

        handler.handleBinaryMessage(viewer, new BinaryMessage(ByteBuffer.wrap(new byte[]{9, 9})));
        assertTrue(device.sent.isEmpty(), "Кадр от панели не должен никуда пересылаться");
    }

    @Test
    public void oversizedFrameIsRejected() throws Exception {
        FakeSocket device = socket(6L, RemoteSessionRegistry.Peer.DEVICE, true);
        FakeSocket viewer = socket(6L, RemoteSessionRegistry.Peer.VIEWER, true);
        handler.afterConnectionEstablished(device);
        handler.afterConnectionEstablished(viewer);

        // Больше лимита (2 МБ): защита от «залива» памяти чужим потоком.
        byte[] tooBig = new byte[2 * 1024 * 1024 + 1];
        handler.handleBinaryMessage(device, new BinaryMessage(tooBig));
        assertTrue(viewer.sent.isEmpty(), "Слишком большой кадр должен быть отброшен");
    }
}
