package com.qmdm.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Обработчик отказа в доступе ({@code 403}) для контура панели.
 *
 * <p>Даёт единый с клиентом формат тела {@code {"message","status"}} (как
 * {@code GlobalExceptionHandler}), чтобы фронтенд мог отличать «нет прав»
 * ({@code 403}) от «сессия недействительна» ({@code 401}). <b>Не</b> выкидывает
 * пользователя из панели и не ослабляет {@code @PreAuthorize}/правила {@code SecurityConfig}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JsonAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("message", "Недостаточно прав для выполнения операции");
        body.put("status", "error");

        if (!response.isCommitted()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Cache-Control", "no-store");
            objectMapper.writeValue(response.getOutputStream(), body);
        }

        log.debug("Access denied {} {}", request.getMethod(), request.getRequestURI());
    }
}
