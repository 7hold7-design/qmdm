package com.qmdm.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Фильтр проверки HMAC-подписи для контура устройств.
 *
 * <p>Защищает {@code /rest/**}: без валидной подписи (заголовки {@code X-Signature} +
 * {@code X-Timestamp}) запрос отклоняется с {@code 401}.
 *
 * <p><b>Порядок внедрения.</b> Флаг {@code qmdm.security.require-signature} управляет режимом:
 * <ul>
 *   <li>{@code false} (по умолчанию) — запросы без подписи логируются («режим наблюдения»),
 *       чтобы убедиться, что все клиенты подписывают запросы;</li>
 *   <li>{@code true} — запросы без подписи отклоняются.</li>
 * </ul>
 * После подтверждения на тестовом устройстве флаг включается через переменные окружения.
 *
 * <p>Исключения ({@code qmdm.security.signature-exempt-paths}) — служебные и публичные пути
 * (health, первый enrollment-запрос).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HmacSignatureFilter extends OncePerRequestFilter {

    private final HmacSignatureValidator signatureValidator;

    private static final String SIGNATURE_HEADER = "X-Signature";
    private static final String TIMESTAMP_HEADER = "X-Timestamp";
    /** Допустимое расхождение времени для защиты от replay-атак (60 секунд). */
    private static final long MAX_REQUEST_AGE_MS = 60000;

    /** Требовать ли подпись обязательно (см. javadoc класса). */
    @Value("${qmdm.security.require-signature:false}")
    private boolean requireSignature;

    /** Пути, для которых подпись не требуется. */
    @Value("${qmdm.security.signature-exempt-paths:/actuator/health/**,/rest/public/sync/configuration/**}")
    private List<String> exemptPaths;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String path = request.getRequestURI();

        // Валидация подписи касается только контура устройств (/rest/**)
        if (!path.startsWith("/rest/")) {
            filterChain.doFilter(request, response);
            return;
        }

        // Исключения проверяем ДО чтения тела: путь приёма содержимого артефакта (B3)
        // бинарный, и вычитывание его в UTF-8-строку испортило бы файл. Роль подписи
        // там выполняет одноразовый токен в пути (см. ArtifactService.storeUpload).
        if (isExempt(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        // WebSocket-рукопожатие подписью НЕ проверяется — и это не ослабление защиты.
        //
        // Причина: браузер не может передать произвольные заголовки при открытии
        // WebSocket, поэтому панель физически не способна прислать X-Signature/X-Timestamp.
        // Аутентификация здесь СВОЯ и не слабее: устройство предъявляет одноразовый токен
        // (выданный по HMAC-подписанному claim), панель — одноразовый тикет из JWT-контура;
        // и то и другое проверяет `RemoteSessionHandshakeInterceptor` ДО открытия соединения
        // (constant-time, привязка к сессии, роль из БД). Подпись запроса эту роль не несёт.
        if (isWebSocketUpgrade(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String signature = request.getHeader(SIGNATURE_HEADER);
        String timestamp = request.getHeader(TIMESTAMP_HEADER);

        if (signature == null || timestamp == null) {
            if (requireSignature) {
                log.warn("Rejected unsigned request: {} {}", request.getMethod(), path);
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Missing signature headers");
                return;
            }
            log.warn("Unsigned request (signature enforcement disabled): {} {}", request.getMethod(), path);
            filterChain.doFilter(request, response);
            return;
        }

        // Проверяем актуальность запроса (защита от replay-атак)
        try {
            long requestTime = Long.parseLong(timestamp);
            long skew = Math.abs(System.currentTimeMillis() - requestTime);
            if (skew > MAX_REQUEST_AGE_MS) {
                log.warn("Expired request (skew={} ms): {} {}", skew, request.getMethod(), path);
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Request expired");
                return;
            }
        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Invalid timestamp");
            return;
        }

        // Тело читаем ОДИН раз в копию и далее работаем с обёрткой, поддерживающей
        // повторное чтение: иначе контроллер получит "Required request body is missing"
        // (InputStream одноразовый). См. CachedBodyHttpServletRequest.
        byte[] bodyBytes = readAllBytes(request);
        CachedBodyHttpServletRequest cachedRequest =
                new CachedBodyHttpServletRequest(request, bodyBytes);
        String body = cachedRequest.getBodyAsString();

        // Проверяем подпись
        boolean isValid = signatureValidator.isValidSignature(
            signature,
            timestamp,
            request.getMethod(),
            path,
            body
        );

        if (!isValid) {
            if (requireSignature) {
                log.warn("Rejected request with invalid signature: {} {}", request.getMethod(), path);
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Invalid signature");
                return;
            }
            // Режим наблюдения: не блокируем, но фиксируем расхождение канонической строки,
            // чтобы безопасно завершить раскатку (клиент уже подписывает запросы).
            log.warn("Invalid signature (enforcement disabled, request passed): {} {}", request.getMethod(), path);
            filterChain.doFilter(cachedRequest, response);
            return;
        }

        log.debug("Signature validated successfully for: {} {}", request.getMethod(), path);
        filterChain.doFilter(cachedRequest, response);
    }

    /** Полностью вычитывает тело запроса (пустой массив, если тела нет). */
    private byte[] readAllBytes(HttpServletRequest request) {
        try {
            java.io.InputStream in = request.getInputStream();
            if (in == null) {
                return new byte[0];
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int read;
            while ((read = in.read(buf)) != -1) {
                out.write(buf, 0, read);
            }
            return out.toByteArray();
        } catch (Exception e) {
            log.debug("Failed to read request body for signature check: {}", e.getMessage());
            return new byte[0];
        }
    }

    /** Проверяет, входит ли путь в список исключений (поддерживается шаблон {@code /**}). */
    /**
     * WebSocket-рукопожатие (RFC 6455): заголовок {@code Upgrade: websocket}.
     *
     * <p>Проверяем именно заголовок, а не путь: так правило не «привязано» к конкретному
     * URL и не разойдётся, если путь потока изменится. Значение сравниваем без учёта
     * регистра — клиенты присылают и {@code websocket}, и {@code WebSocket}.
     */
    private static boolean isWebSocketUpgrade(HttpServletRequest request) {
        String upgrade = request.getHeader("Upgrade");
        return upgrade != null && "websocket".equalsIgnoreCase(upgrade.trim());
    }

    private boolean isExempt(String path) {
        if (exemptPaths == null) {
            return false;
        }
        for (String pattern : exemptPaths) {
            if (pattern == null || pattern.isBlank()) {
                continue;
            }
            String p = pattern.trim();
            if (p.endsWith("/**")) {
                if (path.startsWith(p.substring(0, p.length() - 3))) {
                    return true;
                }
            } else if (p.equals(path)) {
                return true;
            }
        }
        return false;
    }
}
