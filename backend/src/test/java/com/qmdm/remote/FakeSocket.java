package com.qmdm.remote;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Стенд-дубль WebSocket-сокета для тестов G10.
 *
 * <p><b>Зачем полноценный дубль, а не Mockito.</b> Реестр проверяет состояние соединения
 * ({@code isOpen}), закрывает «старое» соединение при замене и пересылает бинарные/текстовые
 * сообщения. Мок со стабами пришлось бы настраивать почти на каждый метод, а главное — он
 * не воспроизводил бы <b>гонку</b> «сокет закрылся между проверкой и отправкой», где и
 * живут реальные ошибки. Дубль воспроизводит её честно: {@code sendMessage} на закрытом
 * сокете бросает то же исключение, что и настоящий.
 */
final class FakeSocket implements WebSocketSession {

    boolean open = true;
    boolean closed = false;
    CloseStatus closeStatus;
    final Map<String, Object> attributes = new HashMap<>();
    final List<WebSocketMessage<?>> sent = new ArrayList<>();

    @Override public String getId() { return "fake"; }

    @Override public java.net.URI getUri() { return java.net.URI.create("ws://test/stream"); }

    @Override public org.springframework.http.HttpHeaders getHandshakeHeaders() {
        return new org.springframework.http.HttpHeaders();
    }

    @Override public Map<String, Object> getAttributes() { return attributes; }

    @Override public java.security.Principal getPrincipal() { return null; }

    @Override public java.net.InetSocketAddress getLocalAddress() { return null; }

    @Override public java.net.InetSocketAddress getRemoteAddress() { return null; }

    @Override public String getAcceptedProtocol() { return null; }

    @Override public void setTextMessageSizeLimit(int messageSizeLimit) { }

    @Override public int getTextMessageSizeLimit() { return 0; }

    @Override public void setBinaryMessageSizeLimit(int messageSizeLimit) { }

    @Override public int getBinaryMessageSizeLimit() { return 0; }

    @Override public List<org.springframework.web.socket.WebSocketExtension> getExtensions() {
        return List.of();
    }

    @Override public boolean isOpen() { return open; }

    @Override public void sendMessage(WebSocketMessage<?> message) {
        if (!open) {
            // Как у настоящего сокета: отправка в закрытое соединение — исключение.
            throw new IllegalStateException("socket is closed");
        }
        sent.add(message);
    }

    @Override public void close() {
        closed = true;
        open = false;
    }

    @Override public void close(CloseStatus status) {
        closed = true;
        closeStatus = status;
        open = false;
    }
}
