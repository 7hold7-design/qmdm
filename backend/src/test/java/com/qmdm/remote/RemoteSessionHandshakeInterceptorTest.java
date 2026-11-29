package com.qmdm.remote;

import com.qmdm.event.EventTicketService;
import com.qmdm.model.RemoteSession;
import com.qmdm.service.remote.RemoteSessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.web.socket.WebSocketHandler;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Тесты аутентификации рукопожатия WebSocket сессии (G10, R20).
 *
 * <p><b>Почему это главные тесты R20.</b> Здесь решается, кто получит доступ к живому экрану
 * устройства. Ошибка в этих проверках означает не «неудобство», а утечку изображения
 * рабочего места или возможность управлять чужим устройством. Поэтому проверяются именно
 * <b>отказы</b>: чужой/просроченный токен, тикет другой роли, подключение к закрытой сессии,
 * отсутствие права на инъекцию у оператора.
 */
@ExtendWith(MockitoExtension.class)
class RemoteSessionHandshakeInterceptorTest {

    @Mock private RemoteSessionService remoteSessionService;
    @Mock private EventTicketService eventTicketService;
    @Mock private UserDetailsService userDetailsService;

    private RemoteSessionHandshakeInterceptor interceptor;
    private Map<String, Object> attributes;
    private ServerHttpResponse response;

    @BeforeEach
    void setUp() {
        interceptor = new RemoteSessionHandshakeInterceptor(
                remoteSessionService, eventTicketService, userDetailsService);
        attributes = new HashMap<>();
        response = mock(ServerHttpResponse.class);
    }

    private ServerHttpRequest request(String query) {
        ServerHttpRequest request = mock(ServerHttpRequest.class);
        lenient().when(request.getURI()).thenReturn(
                URI.create("wss://host/rest/remote/stream" + (query == null ? "" : "?" + query)));
        return request;
    }

    private boolean handshake(String query) {
        return interceptor.beforeHandshake(request(query), response,
                mock(WebSocketHandler.class), attributes);
    }

    private RemoteSession session(String status, boolean injectionAllowed) {
        RemoteSession session = new RemoteSession();
        session.setId(42L);
        session.setDeviceId("DEV-1");
        session.setStatus(status);
        session.setInjectionAllowed(injectionAllowed);
        return session;
    }

    private UserDetails user(String... roles) {
        List<SimpleGrantedAuthority> authorities = new java.util.ArrayList<>();
        for (String role : roles) {
            authorities.add(new SimpleGrantedAuthority(role));
        }
        return new User("admin", "x", true, true, true, true, authorities);
    }

    // ================= Устройство =================

    @Test
    void deviceIsRejectedWhenNoCredentialsAtAll() {
        // Ни токена, ни тикета: «анонимного» просмотра экрана не существует.
        assertFalse(handshake(null));
    }

    @Test
    void deviceIsRejectedForUnknownToken() {
        when(remoteSessionService.findByPresentedToken("bad")).thenReturn(Optional.empty());
        assertFalse(handshake("token=bad"));
    }

    @Test
    void deviceIsRejectedWhenSessionIsNotActive() {
        // Токен живёт только в ACTIVE: заявка PENDING токена не имеет, закрытая не «оживляется».
        when(remoteSessionService.findByPresentedToken("t"))
                .thenReturn(Optional.of(session(RemoteSession.STATUS_CLOSED, true)));
        assertFalse(handshake("token=t"));
    }

    @Test
    void deviceIsAcceptedWithValidTokenAndActiveSession() {
        when(remoteSessionService.findByPresentedToken("good"))
                .thenReturn(Optional.of(session(RemoteSession.STATUS_ACTIVE, true)));

        assertTrue(handshake("token=good"));
        assertEquals(42L, attributes.get(RemoteSessionWebSocketHandler.ATTR_SESSION_ID));
        assertSame(RemoteSessionRegistry.Peer.DEVICE,
                attributes.get(RemoteSessionWebSocketHandler.ATTR_PEER));
        // Устройство исполняет ввод, но не инициирует его: права на инъекцию у него нет.
        assertEquals(Boolean.FALSE,
                attributes.get(RemoteSessionWebSocketHandler.ATTR_CAN_INJECT));
    }

    // ================= Панель =================

    @Test
    void viewerIsRejectedForUnknownTicket() {
        when(eventTicketService.consume("bad")).thenReturn(null);
        assertFalse(handshake("ticket=bad&sessionId=42"));
    }

    @Test
    void viewerIsRejectedWhenSessionIdMissing() {
        // Тикет верный, но неизвестно, к какой сессии подключаться.
        when(eventTicketService.consume("ok")).thenReturn("admin");
        assertFalse(handshake("ticket=ok"));
    }

    @Test
    void viewerIsRejectedWhenUserDisabled() {
        when(eventTicketService.consume("ok")).thenReturn("admin");
        when(userDetailsService.loadUserByUsername("admin"))
                .thenReturn(new User("admin", "x", false, true, true, true, List.of()));

        assertFalse(handshake("ticket=ok&sessionId=42"));
    }

    @Test
    void viewerIsRejectedForViewerRole() {
        // VIEWER не подключается вовсе: у роли «только чтение» нет причины видеть
        // живое изображение чужого экрана.
        when(eventTicketService.consume("ok")).thenReturn("viewer");
        when(userDetailsService.loadUserByUsername("viewer")).thenReturn(user("ROLE_VIEWER"));

        assertFalse(handshake("ticket=ok&sessionId=42"));
    }

    @Test
    void viewerIsRejectedWhenSessionIsClosed() {
        when(eventTicketService.consume("ok")).thenReturn("admin");
        when(userDetailsService.loadUserByUsername("admin")).thenReturn(user("ROLE_ADMIN"));
        when(remoteSessionService.findById(42L))
                .thenReturn(Optional.of(session(RemoteSession.STATUS_CLOSED, true)));

        assertFalse(handshake("ticket=ok&sessionId=42"));
    }

    @Test
    void adminViewerIsAcceptedAndGetsInjectionRight() {
        when(eventTicketService.consume("ok")).thenReturn("admin");
        when(userDetailsService.loadUserByUsername("admin")).thenReturn(user("ROLE_ADMIN"));
        when(remoteSessionService.findById(42L))
                .thenReturn(Optional.of(session(RemoteSession.STATUS_ACTIVE, true)));

        assertTrue(handshake("ticket=ok&sessionId=42"));
        assertEquals(42L, attributes.get(RemoteSessionWebSocketHandler.ATTR_SESSION_ID));
        assertSame(RemoteSessionRegistry.Peer.VIEWER,
                attributes.get(RemoteSessionWebSocketHandler.ATTR_PEER));
        assertEquals(Boolean.TRUE,
                attributes.get(RemoteSessionWebSocketHandler.ATTR_CAN_INJECT));
    }

    @Test
    void operatorViewerIsAcceptedWithoutInjectionRight() {
        // Ключевая проверка безопасности: оператор смотрит, но управлять не может —
        // право берётся из ЗАПИСИ сессии, а не из запроса клиента.
        when(eventTicketService.consume("ok")).thenReturn("oper");
        when(userDetailsService.loadUserByUsername("oper")).thenReturn(user("ROLE_OPERATOR"));
        when(remoteSessionService.findById(42L))
                .thenReturn(Optional.of(session(RemoteSession.STATUS_ACTIVE, false)));

        assertTrue(handshake("ticket=ok&sessionId=42"));
        assertEquals(Boolean.FALSE,
                attributes.get(RemoteSessionWebSocketHandler.ATTR_CAN_INJECT));
    }

    @Test
    void viewerIsRejectedWhenUserCannotBeLoaded() {
        when(eventTicketService.consume("ok")).thenReturn("ghost");
        when(userDetailsService.loadUserByUsername("ghost"))
                .thenThrow(new org.springframework.security.core.userdetails.UsernameNotFoundException("gone"));

        assertFalse(handshake("ticket=ok&sessionId=42"));
    }
}
