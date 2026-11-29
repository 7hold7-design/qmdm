package com.qmdm.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты {@link MetricsAccessFilter} — защита эндпоинта метрик Prometheus (G7).
 *
 * <p><b>Что здесь главное.</b> Метрики раскрывают внутреннее устройство контура
 * ({@code 04-security-mdm.md} §7), поэтому проверяется не «работает Basic», а
 * <b>границы отказа</b>:
 * <ul>
 *   <li><b>fail-closed</b>: пустые учётные данные → 401 (а не «открыто всем»);</li>
 *   <li>без заголовка, с неверным логином, с неверным паролем → 401;</li>
 *   <li>верные учётные данные → запрос проходит и получает роль MONITORING
 *       (не роль панели — {@code 04-security-mdm.md} §6.3);</li>
 *   <li>путь вне метрик фильтром не затрагивается.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MetricsAccessFilterTest {

    @Mock private HttpServletRequest request;
    @Mock private HttpServletResponse response;
    @Mock private FilterChain chain;

    private static String basic(String user, String pass) {
        String raw = user + ":" + pass;
        return "Basic " + Base64.getEncoder()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private void metricsRequest() {
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn(MetricsAccessFilter.METRICS_PATH);
    }

    @Test
    @DisplayName("Fail-closed: учётные данные не настроены → 401, запрос не проходит")
    void closedWhenNotConfigured() throws Exception {
        MetricsAccessFilter filter = new MetricsAccessFilter("", "");
        metricsRequest();

        assertFalse(filter.isConfigured());
        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Задан только логин (без пароля) → всё равно закрыто")
    void closedWhenPasswordMissing() throws Exception {
        MetricsAccessFilter filter = new MetricsAccessFilter("qmdm_metrics", "");
        metricsRequest();

        assertFalse(filter.isConfigured());
        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Нет заголовка Authorization → 401")
    void missingAuthorization() throws Exception {
        MetricsAccessFilter filter = new MetricsAccessFilter("qmdm_metrics", "secret");
        metricsRequest();
        when(request.getHeader("Authorization")).thenReturn(null);

        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Неверный пароль → 401, роль не выставляется")
    void wrongPassword() throws Exception {
        MetricsAccessFilter filter = new MetricsAccessFilter("qmdm_metrics", "secret");
        metricsRequest();
        when(request.getHeader("Authorization")).thenReturn(basic("qmdm_metrics", "wrong"));

        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Неверный логин → 401")
    void wrongUsername() throws Exception {
        MetricsAccessFilter filter = new MetricsAccessFilter("qmdm_metrics", "secret");
        metricsRequest();
        when(request.getHeader("Authorization")).thenReturn(basic("nobody", "secret"));

        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Верные учётные данные → проходит и получает роль MONITORING (не роль панели)")
    void validCredentialsGrantMonitoringRole() throws Exception {
        MetricsAccessFilter filter = new MetricsAccessFilter("qmdm_metrics", "secret");
        metricsRequest();
        when(request.getHeader("Authorization")).thenReturn(basic("qmdm_metrics", "secret"));

        try {
            filter.doFilterInternal(request, response, chain);
            verify(chain).doFilter(any(), eq(response));

            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            assertNotNull(auth);
            assertTrue(auth.getAuthorities().stream()
                    .anyMatch(a -> ("ROLE_" + MetricsAccessFilter.ROLE).equals(a.getAuthority())));
            // Роль панели НЕ выдаётся: техническая учётка мониторинга не должна видеть панель.
            assertTrue(auth.getAuthorities().stream()
                    .noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("Путь вне метрик фильтром не затрагивается (не влияет на остальную защиту)")
    void skipsNonMetricsPaths() {
        MetricsAccessFilter filter = new MetricsAccessFilter("qmdm_metrics", "secret");
        when(request.getRequestURI()).thenReturn("/api/devices");

        assertTrue(filter.shouldNotFilter(request));
    }
}
