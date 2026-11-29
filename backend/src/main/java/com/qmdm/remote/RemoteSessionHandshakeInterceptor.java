package com.qmdm.remote;

import com.qmdm.event.EventTicketService;
import com.qmdm.model.RemoteSession;
import com.qmdm.service.remote.RemoteSessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Аутентификация рукопожатия WebSocket сессии удалённого управления (G10).
 *
 * <p><b>Почему аутентификация здесь, а не в обработчике.</b> Отказ должен происходить
 * <b>до</b> открытия соединения: если пустить чужие запросы до обработчика, отказ превратился
 * бы в «соединение открыто и сразу закрыто», а причина отказа — в отладочную неразбериху.
 * Здесь неподтверждённое рукопожатие отклоняется, и сокет не создаётся.
 *
 * <p><b>Два конца — две проверки, и это не «разнобой»:</b>
 * <ul>
 *   <li><b>Устройство</b> ({@code token}) — одноразовый токен, выданный на шаге {@code claim}
 *       по HMAC-подписанному запросу. Сессия ищется по SHA-256 токена, сверка
 *       <b>constant-time</b>: обычное сравнение раскрывало бы совпавший префикс
 *       ({@code 04-security-mdm.md} §5.4).</li>
 *   <li><b>Панель</b> ({@code ticket} + {@code sessionId}) — одноразовый тикет
 *       ({@code EventTicketService}): браузерный WebSocket не может передать заголовок
 *       {@code Authorization}, а JWT в query попал бы в логи прокси и историю браузера
 *       (§1.2). Идентификатор сессии идёт отдельным параметром — иначе непонятно, к какой
 *       сессии подключается панель.</li>
 * </ul>
 *
 * <p><b>Роль проверяется повторно.</b> Тикет выдаётся только ADMIN/OPERATOR, но с момента
 * выдачи роль могла измениться — поэтому она перечитывается здесь, и понижение прав
 * вступает в силу немедленно, а не после перезапуска панели.
 *
 * <p><b>Право на ввод берётся из записи сессии</b> ({@code injectionAllowed}, выставлено при
 * запросе по роли ADMIN) и кладётся в атрибуты соединения: клиент не может «попросить» себе
 * управление.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteSessionHandshakeInterceptor implements HandshakeInterceptor {

    private static final String PARAM_TOKEN = "token";
    private static final String PARAM_TICKET = "ticket";
    private static final String PARAM_SESSION_ID = "sessionId";

    /** Роли, допущенные к просмотру (согласовано с {@code RemoteControlPolicy.canWatch}). */
    private static final String ROLE_ADMIN = "ROLE_ADMIN";
    private static final String ROLE_OPERATOR = "ROLE_OPERATOR";

    private final RemoteSessionService remoteSessionService;
    private final EventTicketService eventTicketService;
    private final UserDetailsService userDetailsService;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request,
                                   ServerHttpResponse response,
                                   WebSocketHandler handler,
                                   Map<String, Object> attributes) {

        Map<String, String> params = parseQuery(request.getURI().getQuery());

        // 1. Устройство: одноразовый токен сессии.
        if (params.containsKey(PARAM_TOKEN)) {
            return authenticateDevice(params.get(PARAM_TOKEN), attributes);
        }

        // 2. Панель: одноразовый тикет + идентификатор сессии.
        if (params.containsKey(PARAM_TICKET)) {
            Long sessionId = parseLong(params.get(PARAM_SESSION_ID));
            return authenticateViewer(params.get(PARAM_TICKET), sessionId, attributes);
        }

        // Без параметров подключение невозможно: «анонимного» просмотра экрана не существует.
        log.warn("Remote session handshake rejected: no token and no ticket");
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        return false;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler handler, Exception exception) {
        // Ничего: разбор сессии не требуется, а лишние действия здесь скрывали бы ошибки.
    }

    /**
     * Аутентификация устройства по одноразовому токену.
     *
     * <p>Сессия должна быть <b>ACTIVE</b>: заявка {@code PENDING} токена не имеет (он ещё не
     * выдан), а закрытая не должна «оживляться» подключением.
     */
    private boolean authenticateDevice(String token, Map<String, Object> attributes) {
        if (token == null || token.isEmpty()) {
            return false;
        }
        Optional<RemoteSession> found = remoteSessionService.findByPresentedToken(token);
        if (found.isEmpty()) {
            log.warn("Remote session handshake rejected: unknown or already used device token");
            return false;
        }
        RemoteSession session = found.get();
        if (!RemoteSession.STATUS_ACTIVE.equals(session.getStatus())) {
            log.warn("Remote session {} handshake rejected: status is {}",
                    session.getId(), session.getStatus());
            return false;
        }

        attributes.put(RemoteSessionWebSocketHandler.ATTR_SESSION_ID, session.getId());
        attributes.put(RemoteSessionWebSocketHandler.ATTR_PEER,
                RemoteSessionRegistry.Peer.DEVICE);
        // Устройству право на инъекцию не нужно: оно исполняет ввод, а не инициирует его.
        attributes.put(RemoteSessionWebSocketHandler.ATTR_CAN_INJECT, Boolean.FALSE);

        log.info("Remote session {}: device handshake accepted", session.getId());
        return true;
    }

    /**
     * Аутентификация панели по одноразовому тикету.
     *
     * <p>Обязательны все условия: тикет действителен (одноразовый, не просрочен), роль всё
     * ещё допускает просмотр, сессия жива, и заявленный {@code sessionId} ей соответствует.
     * Иначе оператор, чью роль понизили до VIEWER, сохранил бы доступ к чужому экрану.
     */
    private boolean authenticateViewer(String ticket, Long sessionId, Map<String, Object> attributes) {
        String username = eventTicketService.consume(ticket);
        if (username == null) {
            log.warn("Remote session handshake rejected: unknown or expired viewer ticket");
            return false;
        }
        if (sessionId == null) {
            log.warn("Remote session handshake rejected: sessionId is missing or malformed");
            return false;
        }

        // Роли читаются из БД ПО ИМЕНИ ИЗ ТИКЕТА, а не из SecurityContext: WebSocket-путь
        // живёт в публичном контуре /rest/**, где JWT-фильтр не применяется, поэтому
        // контекст безопасности здесь пуст. Это же делает проверку актуальной: понижение
        // роли вступает в силу немедленно, а не после перезапуска панели.
        UserDetails userDetails;
        try {
            userDetails = userDetailsService.loadUserByUsername(username);
        } catch (Exception e) {
            log.warn("Remote session handshake rejected: user {} cannot be loaded", username);
            return false;
        }
        if (!userDetails.isEnabled()) {
            log.warn("Remote session handshake rejected: user {} is disabled", username);
            return false;
        }

        boolean admin = hasRole(userDetails, ROLE_ADMIN);
        boolean operator = hasRole(userDetails, ROLE_OPERATOR);
        if (!admin && !operator) {
            // VIEWER не подключается вовсе: у роли «только чтение» нет причины видеть
            // живое изображение чужого экрана (согласовано с аудиторией B3).
            log.warn("Remote session handshake rejected for user {}: role not allowed", username);
            return false;
        }

        Optional<RemoteSession> found = remoteSessionService.findById(sessionId);
        if (found.isEmpty()) {
            log.warn("Remote session {} handshake rejected: not found", sessionId);
            return false;
        }
        RemoteSession session = found.get();
        if (RemoteSession.STATUS_CLOSED.equals(session.getStatus())
                || RemoteSession.STATUS_FAILED.equals(session.getStatus())) {
            // К закрытой сессии подключаться нельзя: иначе панель «смотрела» бы архив,
            // которого нет (кадры live-only), а устройство считалось бы занятым.
            log.warn("Remote session {} handshake rejected: session is not live", sessionId);
            return false;
        }

        attributes.put(RemoteSessionWebSocketHandler.ATTR_SESSION_ID, session.getId());
        attributes.put(RemoteSessionWebSocketHandler.ATTR_PEER,
                RemoteSessionRegistry.Peer.VIEWER);
        // Право на ввод берётся из ЗАПИСИ сессии (выставлено при запросе по роли ADMIN),
        // а не из запроса клиента.
        attributes.put(RemoteSessionWebSocketHandler.ATTR_CAN_INJECT, session.isInjectionAllowed());

        log.info("Remote session {}: viewer {} handshake accepted (inject={})",
                sessionId, username, session.isInjectionAllowed());
        return true;
    }

    private static boolean hasRole(UserDetails userDetails, String role) {
        if (userDetails == null) {
            return false;
        }
        for (GrantedAuthority authority : userDetails.getAuthorities()) {
            if (role.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    /** Разбор query-строки: нужны ровно три параметра, поэтому обходимся без зависимостей. */
    static Map<String, String> parseQuery(String query) {
        Map<String, String> result = new HashMap<>();
        if (query == null || query.isEmpty()) {
            return result;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            result.put(urlDecode(pair.substring(0, eq)), urlDecode(pair.substring(eq + 1)));
        }
        return result;
    }

    private static Long parseLong(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String urlDecode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return value;
        }
    }
}
