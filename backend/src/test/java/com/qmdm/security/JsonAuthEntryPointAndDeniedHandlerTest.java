package com.qmdm.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты единого формата ошибок доступа (401/403) для панели.
 *
 * <p><b>Что фиксируется.</b> Ранее анонимный/просроченный доступ давал {@code 403} или
 * {@code 500}. Панель реагирует на {@code 401} — без этого «тихо» ломалась сессия.
 * Тесты проверяют статус, тело {@code {"message","status"}} и заголовки.
 */
class JsonAuthEntryPointAndDeniedHandlerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("401: просроченный токен — текст про истечение сессии + WWW-Authenticate")
    void entryPointExpired() throws Exception {
        JsonAuthenticationEntryPoint entryPoint = new JsonAuthenticationEntryPoint(mapper);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/devices");
        request.setAttribute(JwtAuthenticationFilter.ATTR_REASON, JwtAuthenticationFilter.REASON_EXPIRED);
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint.commence(request, response, new BadCredentialsException("expired"));

        assertEquals(401, response.getStatus());
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertEquals("Bearer", response.getHeader("WWW-Authenticate"));
        assertTrue(response.getContentAsString().contains("Сессия истекла"));
        assertTrue(response.getContentAsString().contains("\"status\":\"error\""));
    }

    @Test
    @DisplayName("401: без токена — нейтральный текст 'Требуется авторизация'")
    void entryPointAbsent() throws Exception {
        JsonAuthenticationEntryPoint entryPoint = new JsonAuthenticationEntryPoint(mapper);
        MockHttpServletResponse response = new MockHttpServletResponse();

        entryPoint.commence(new MockHttpServletRequest("GET", "/api/devices"), response,
                new BadCredentialsException("no token"));

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("Требуется авторизация"));
    }

    @Test
    @DisplayName("403: недостаточно прав — единый формат тела, без деталей")
    void accessDenied() throws Exception {
        JsonAccessDeniedHandler handler = new JsonAccessDeniedHandler(mapper);
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handle(new MockHttpServletRequest("GET", "/api/admin/users"), response,
                new AccessDeniedException("nope"));

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("Недостаточно прав"));
        assertTrue(response.getContentAsString().contains("\"status\":\"error\""));
    }
}
