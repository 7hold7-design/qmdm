package com.qmdm.remote;

import com.qmdm.service.remote.RemoteSessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

/**
 * WebSocket-обработчик потока сессии удалённого управления (G10, R20).
 *
 * <p><b>Почему WebSocket, а не REST.</b> Кадры идут непрерывно в одну сторону и ввод — в
 * другую; REST-цикл с опросом на 3 fps создал бы три HTTP-запроса в секунду на устройство
 * и задержку ввода. Разбор — {@code adr-004}.
 *
 * <p><b>Атрибуты соединения устанавливает интерсептор</b>
 * ({@code RemoteSessionHandshakeInterceptor}) <b>после</b> аутентификации: идентификатор
 * сессии, роль конца ({@code DEVICE}/{@code VIEWER}) и право на ввод. Отсюда обработчик
 * только маршрутизирует сообщения — решения о доступе приняты до открытия соединения.
 *
 * <p><b>Кто что может.</b>
 * <ul>
 *   <li>Кадры (binary) принимаются <b>только от устройства</b>: иначе панель могла бы
 *       подсунуть изображение «как будто это экран устройства».</li>
 *   <li>Ввод (text) принимается <b>только от панели</b> и <b>только при праве на инъекцию</b>
 *       (роль ADMIN): сообщение оператора устройству не пересылается вовсе — «отфильтровать
 *       на клиенте» было бы защитой на стороне, которую как раз и проверяем.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteSessionWebSocketHandler extends AbstractWebSocketHandler {

    /** Путь потока (совпадает с {@code streamPath} в ответе {@code claim}). */
    public static final String PATH = "/rest/remote/stream";

    /** Имя атрибута: идентификатор сессии. */
    static final String ATTR_SESSION_ID = "remoteSessionId";

    /** Имя атрибута: роль конца соединения. */
    static final String ATTR_PEER = "remotePeer";

    /** Имя атрибута: разрешено ли управление. */
    static final String ATTR_CAN_INJECT = "remoteCanInject";

    /** Ограничение размера кадра: защита от «залива» памяти чужим потоком. */
    private static final int MAX_FRAME_BYTES = 2 * 1024 * 1024;

    /** Ограничение размера команды ввода: сообщение протокола — сотни байт, не мегабайты. */
    private static final int MAX_INPUT_BYTES = 4096;

    private final RemoteSessionRegistry registry;
    private final RemoteSessionService remoteSessionService;

    /**
     * Регистрирует соединение в реестре.
     *
     * <p><b>Без этого шага конвейер не работает вообще</b> — и ошибка «тихая»: рукопожатие
     * проходит, сокеты открыты, но пересылка кадров/ввода ищет соединение по {@code sessionId}
     * и не находит его. Поэтому регистрация выполняется <b>здесь</b>, сразу после открытия,
     * а не «где-то в интерсепторе»: интерсептор работает <b>до</b> создания сессии и объекта
     * {@code WebSocketSession}, который нужно положить в реестр.
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession socket) {
        Long sessionId = sessionId(socket);
        RemoteSessionRegistry.Peer peer = peer(socket);
        if (sessionId == null || peer == null) {
            // Атрибуты ставит интерсептор после аутентификации. Их отсутствие означает
            // соединение, прошедшее мимо проверки, — такое соединение не обслуживаем.
            log.warn("Remote session: connection without session attributes rejected");
            try {
                socket.close(CloseStatus.NOT_ACCEPTABLE.withReason("not authenticated"));
            } catch (Exception e) {
                log.debug("Remote session: close of unauthenticated socket failed: {}", e.getMessage());
            }
            return;
        }
        registry.register(sessionId, peer, socket);
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession socket, BinaryMessage message) {
        Long sessionId = sessionId(socket);
        RemoteSessionRegistry.Peer peer = peer(socket);
        // Кадры принимаются только от устройства (см. javadoc класса).
        if (sessionId == null || peer != RemoteSessionRegistry.Peer.DEVICE) {
            log.debug("Remote session: binary frame from unexpected peer ignored");
            return;
        }
        // Копируем в массив: буфер сообщения освобождается после возврата из обработчика,
        // а пересылка происходит синхронно — но копия снимает вопрос владения буфером.
        byte[] payload = new byte[message.getPayload().remaining()];
        message.getPayload().get(payload);
        if (payload.length == 0 || payload.length > MAX_FRAME_BYTES) {
            log.warn("Remote session {}: frame of {} bytes rejected", sessionId, payload.length);
            return;
        }
        registry.forwardFrameToViewer(sessionId, payload);
    }

    @Override
    protected void handleTextMessage(WebSocketSession socket, TextMessage message) {
        Long sessionId = sessionId(socket);
        RemoteSessionRegistry.Peer peer = peer(socket);
        if (sessionId == null || peer != RemoteSessionRegistry.Peer.VIEWER) {
            // Текст от устройства не используется: протокол односторонний по смыслу.
            log.debug("Remote session: text from unexpected peer ignored");
            return;
        }
        if (!Boolean.TRUE.equals(socket.getAttributes().get(ATTR_CAN_INJECT))) {
            // Право на управление проверено здесь ПОВТОРНО (сервер не доверяет клиенту):
            // сообщение оператора не доходит до устройства вовсе.
            log.debug("Remote session {}: input rejected (injection not permitted)", sessionId);
            return;
        }
        String payload = message.getPayload();
        if (payload == null || payload.isEmpty() || payload.length() > MAX_INPUT_BYTES) {
            log.warn("Remote session {}: input of {} chars rejected",
                    sessionId, payload == null ? 0 : payload.length());
            return;
        }
        registry.forwardInputToDevice(sessionId, payload);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) {
        Long sessionId = sessionId(socket);
        RemoteSessionRegistry.Peer peer = peer(socket);
        if (sessionId == null || peer == null) {
            return;
        }
        registry.unregister(sessionId, peer, socket);
        // Устройство отключилось — снимать больше нечем: сессию закрываем сразу, иначе
        // панель показывала бы «последний кадр» как живое изображение, а устройство
        // нельзя было бы подключить повторно (409 «уже есть активная сессия»).
        if (peer == RemoteSessionRegistry.Peer.DEVICE) {
            remoteSessionService.closeByTransportLoss(sessionId, status.getReason());
        }
    }

    /** Идентификатор сессии соединения (установлен интерсептором при подключении). */
    static Long sessionId(WebSocketSession socket) {
        Object value = socket.getAttributes().get(ATTR_SESSION_ID);
        return value instanceof Long ? (Long) value : null;
    }

    /** Роль конца соединения (установлена интерсептором при подключении). */
    static RemoteSessionRegistry.Peer peer(WebSocketSession socket) {
        Object value = socket.getAttributes().get(ATTR_PEER);
        return value instanceof RemoteSessionRegistry.Peer
                ? (RemoteSessionRegistry.Peer) value : null;
    }
}
