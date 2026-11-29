package com.qmdm.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Точка входа для неаутентифицированных запросов к контуру панели ({@code /api/**}).
 *
 * <p><b>Зачем явная точка входа.</b> Без неё Spring Security отдаёт {@code 403}
 * (default {@code Http403ForbiddenEntryPoint}), а просроченный токен ранее давал {@code 500}
 * (исключение из {@link JwtAuthenticationFilter} уходило в {@code /error}). Панель же
 * реагирует на <b>{@code 401}</b> — поэтому сессия «тихо» ломалась: данные не грузились,
 * уведомления о перелогине не было.
 *
 * <p>Формат тела согласован с {@code GlobalExceptionHandler}: {@code {"message","status"}}.
 * Различие {@code expired}/{@code invalid}/{@code absent} берётся из атрибута запроса
 * ({@link JwtAuthenticationFilter#ATTR_REASON}); наружу уходит понятный текст <b>без деталей</b>
 * (не раскрываем, что именно не так с подписью — {@code 04-security-mdm.md} §3.1).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        Object reason = request.getAttribute(JwtAuthenticationFilter.ATTR_REASON);

        String message;
        if (JwtAuthenticationFilter.REASON_EXPIRED.equals(reason)) {
            // Пользователь должен перелогиниться — панель по этому тексту показывает уведомление.
            message = "Сессия истекла, войдите заново";
        } else if (JwtAuthenticationFilter.REASON_INVALID.equals(reason)) {
            message = "Сессия недействительна, войдите заново";
        } else {
            message = "Требуется авторизация";
        }

        Map<String, String> body = new LinkedHashMap<>();
        body.put("message", message);
        body.put("status", "error");

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        // 401 не должен кэшироваться прокси/браузером; Bearer — подсказка схемы.
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("WWW-Authenticate", "Bearer");
        objectMapper.writeValue(response.getOutputStream(), body);

        log.debug("Unauthorized {} {} (reason={})", request.getMethod(), request.getRequestURI(), reason);
    }
}
