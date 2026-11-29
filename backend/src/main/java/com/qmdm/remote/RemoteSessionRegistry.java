package com.qmdm.remote;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Реестр живых WebSocket-соединений сессий удалённого управления (G10).
 *
 * <p><b>Почему in-memory, а не брокер.</b> По ADR-004 (и по аналогии с ADR-002 для SSE)
 * fan-out через Redis Pub/Sub вводится <b>только когда backend станет &gt; 1 инстанса</b>.
 * Сейчас инстанс один, а брокер добавил бы к каждому кадру (3 fps, ~30 КБ) лишний hop и
 * точку отказа: падение Redis рвало бы живую сессию. Реестр в памяти — минимальная
 * конструкция, решающая задачу: <b>найти устройство по сессии</b> и <b>найти панель по
 * сессии</b>, чтобы связать их сообщения.
 *
 * <p><b>Кто есть кто.</b> У сессии два конца, и они несимметричны:
 * <ul>
 *   <li><b>Агент устройства</b> — источник кадров (binary) и приёмник ввода (text).</li>
 *   <li><b>Просмотр панели</b> — приёмник кадров и источник ввода.</li>
 * </ul>
 * Реестр держит оба конца по {@code sessionId} и умеет доставить сообщение «на другую
 * сторону», не зная, кто именно к нему подключён.
 *
 * <p><b>Почему одно соединение на роль.</b> Второе соединение того же агента означало бы два
 * потока кадров одного устройства — «кто сейчас смотрит» стало бы неопределённым. Новое
 * соединение <b>заменяет</b> старое (оно закрывается), а не сосуществует с ним.
 */
@Slf4j
@Component
public class RemoteSessionRegistry {

    /** Тип конца соединения. */
    public enum Peer {
        /** Агент устройства: шлёт кадры, принимает ввод. */
        DEVICE,
        /** Просмотр панели: принимает кадры, шлёт ввод. */
        VIEWER
    }

    /** Соединения одной сессии: устройство и панель. */
    private static final class SessionPeers {
        private volatile WebSocketSession device;
        private volatile WebSocketSession viewer;
    }

    private final Map<Long, SessionPeers> sessions = new ConcurrentHashMap<>();

    /**
     * Счётчики кадров по сессиям (техдолг №37).
     *
     * <p><b>Почему отдельная карта, а не поле внутри {@link SessionPeers}.</b> Соединения
     * могут отключиться (панель закрыла вкладку, устройство переподключается) — и тогда счётчик
     * исчез бы вместе с ними, хотя кадры по сессии уже шли. Счётчик обязан переживать разрыв
     * концов и удаляется <b>только</b> при закрытии сессии.
     *
     * <p><b>Зачем сервер считает сам.</b> Число кадров писалось только из отчёта устройства
     * (R19). Но когда сессию останавливает панель (RT3), сервер закрывает её сразу, канал
     * рвётся, и отчёт устройства уже не находит живую сессию ({@code 404}) — счётчик оставался
     * пустым, хотя кадры шли. Сервер и так пересылает каждый кадр, поэтому он — самый
     * надёжный источник этого агрегата (и это <b>агрегат</b>, а не содержимое: кадры live-only).
     */
    private final Map<Long, java.util.concurrent.atomic.LongAdder> frameCounters =
            new ConcurrentHashMap<>();

    /**
     * Регистрирует соединение.
     *
     * <p>Если соединение этой роли уже есть — старое закрывается: оно «осиротело» (перезапуск
     * сервиса на устройстве, перезагрузка вкладки панели), и оставлять его открытым значило бы
     * отправлять кадры в никуда, занимая канал.
     */
    public void register(Long sessionId, Peer peer, WebSocketSession socket) {
        SessionPeers peers = sessions.computeIfAbsent(sessionId, key -> new SessionPeers());
        WebSocketSession previous;
        synchronized (peers) {
            previous = peer == Peer.DEVICE ? peers.device : peers.viewer;
            if (peer == Peer.DEVICE) {
                peers.device = socket;
            } else {
                peers.viewer = socket;
            }
        }
        if (previous != null && previous != socket) {
            closeQuietly(previous, "replaced by new connection");
            log.info("Remote session {}: previous {} connection replaced", sessionId, peer);
        }
        log.info("Remote session {}: {} connected", sessionId, peer);
    }

    /** Снимает регистрацию, если соединение всё ещё зарегистрировано (не было заменено). */
    public void unregister(Long sessionId, Peer peer, WebSocketSession socket) {
        SessionPeers peers = sessions.get(sessionId);
        if (peers == null) {
            return;
        }
        synchronized (peers) {
            boolean removed = false;
            if (peer == Peer.DEVICE && peers.device == socket) {
                peers.device = null;
                removed = true;
            } else if (peer == Peer.VIEWER && peers.viewer == socket) {
                peers.viewer = null;
                removed = true;
            }
            if (removed && peers.device == null && peers.viewer == null) {
                sessions.remove(sessionId);
            }
        }
        log.info("Remote session {}: {} disconnected", sessionId, peer);
    }

    /** Соединение устройства этой сессии (или {@code null}). */
    public WebSocketSession device(Long sessionId) {
        SessionPeers peers = sessions.get(sessionId);
        return peers == null ? null : peers.device;
    }

    /** Соединение панели этой сессии (или {@code null}). */
    public WebSocketSession viewer(Long sessionId) {
        SessionPeers peers = sessions.get(sessionId);
        return peers == null ? null : peers.viewer;
    }

    /** Есть ли живая сессия (для watchdog и проверок). */
    public boolean hasSession(Long sessionId) {
        return sessions.containsKey(sessionId);
    }

    /** Идентификаторы сессий, у которых есть соединения (для диагностики). */
    public Set<Long> activeSessionIds() {
        return Set.copyOf(sessions.keySet());
    }

    /**
     * Закрывает оба конца сессии. Идемпотентно: используется при закрытии сессии, чтобы
     * панель и устройство узнали об этом <b>сразу</b>, а не ждали таймаута.
     *
     * @return число кадров, пересланных сервером панели за сессию (агрегат, техдолг №37);
     *         {@code 0}, если счётчика нет. Значение возвращается, потому что после закрытия
     *         счётчик удаляется, и сервису больше негде узнать фактическое число кадров.
     */
    public long closeSession(Long sessionId) {
        SessionPeers peers = sessions.remove(sessionId);
        if (peers != null) {
            closeQuietly(peers.device, "session closed");
            closeQuietly(peers.viewer, "session closed");
        }
        java.util.concurrent.atomic.LongAdder counter = frameCounters.remove(sessionId);
        return counter == null ? 0L : counter.sum();
    }

    /**
     * Пересылает кадр от устройства панели.
     *
     * <p>Возвращает {@code false}, если панель не подключена: сервер не буферизует кадры — их
     * ценность только в актуальности, а хранить «историю экрана» значило бы вести запись
     * рабочих мест ({@code adr-004}: кадры live-only).
     */
    public boolean forwardFrameToViewer(Long sessionId, byte[] jpeg) {
        WebSocketSession viewer = viewer(sessionId);
        boolean delivered = viewer != null && sendBinary(viewer, jpeg);
        if (delivered) {
            // Считаем УСПЕШНО доставленные панели кадры: тот же агрегат, что устройство
            // присылает в отчёте, но он не теряется, когда сессию закрывает панель (№37).
            frameCounters.computeIfAbsent(sessionId,
                    key -> new java.util.concurrent.atomic.LongAdder()).increment();
        }
        return delivered;
    }

    /**
     * Сколько кадров сервер переслал панели по этой сессии (агрегат).
     *
     * <p>Нужно при закрытии сессии: если устройство не успело прислать отчёт (остановка с
     * панели, обрыв транспорта), только сервер знает фактическое число кадров.
     */
    public long framesSent(Long sessionId) {
        java.util.concurrent.atomic.LongAdder counter = frameCounters.get(sessionId);
        return counter == null ? 0L : counter.sum();
    }

    /**
     * Пересылает ввод от панели устройству.
     *
     * <p>{@code false}, если устройство не подключено — команда не выполняется «когда-нибудь
     * потом»: она относится к тому моменту, когда её отправили.
     */
    public boolean forwardInputToDevice(Long sessionId, String message) {
        WebSocketSession device = device(sessionId);
        return device != null && sendText(device, message);
    }

    private boolean sendBinary(WebSocketSession socket, byte[] payload) {
        try {
            if (!socket.isOpen()) {
                return false;
            }
            // Синхронизация на сокете: кадры идут из потока устройства, а текстовые
            // ответы — из потока Tomcat; без этого возможна одновременная запись.
            synchronized (socket) {
                socket.sendMessage(new BinaryMessage(payload));
            }
            return true;
        } catch (IOException | IllegalStateException e) {
            log.debug("Remote session: binary send failed: {}", e.getMessage());
            return false;
        }
    }

    private boolean sendText(WebSocketSession socket, String message) {
        try {
            if (!socket.isOpen()) {
                return false;
            }
            synchronized (socket) {
                socket.sendMessage(new TextMessage(message));
            }
            return true;
        } catch (IOException | IllegalStateException e) {
            log.debug("Remote session: text send failed: {}", e.getMessage());
            return false;
        }
    }

    private void closeQuietly(WebSocketSession socket, String reason) {
        if (socket == null) {
            return;
        }
        try {
            socket.close(CloseStatus.NORMAL.withReason(reason == null ? "" : reason));
        } catch (Exception e) {
            log.debug("Remote session: close failed: {}", e.getMessage());
        }
    }
}
