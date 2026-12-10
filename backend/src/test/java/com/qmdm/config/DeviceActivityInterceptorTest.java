package com.qmdm.config;

import com.qmdm.service.DeviceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Перехватчик «любое обращение устройства = активность»: берёт device id из переменной пути
 * {@code number} и обновляет {@code lastSeen}; ошибка отметки не ломает запрос устройства.
 */
class DeviceActivityInterceptorTest {

    private final DeviceService deviceService = mock(DeviceService.class);
    private final DeviceActivityInterceptor interceptor = new DeviceActivityInterceptor(deviceService);

    private static MockHttpServletRequest requestWith(Map<String, String> variables) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (variables != null) {
            request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, variables);
        }
        return request;
    }

    @Test
    @DisplayName("Переменная number → устройство отмечено активным")
    void touchesDeviceFromPathVariable() throws Exception {
        interceptor.preHandle(requestWith(Map.of("number", "test3")),
                new MockHttpServletResponse(), new Object());
        verify(deviceService).touchLastSeen("test3");
    }

    @Test
    @DisplayName("Нет переменной number (запрос панели / без номера) → отметки нет")
    void ignoresRequestsWithoutNumber() throws Exception {
        interceptor.preHandle(requestWith(Map.of("id", "abc")), new MockHttpServletResponse(), new Object());
        interceptor.preHandle(requestWith(null), new MockHttpServletResponse(), new Object());
        verify(deviceService, never()).touchLastSeen(anyString());
    }

    @Test
    @DisplayName("Сбой отметки не ломает запрос (preHandle возвращает true)")
    void failureDoesNotBreakRequest() throws Exception {
        doThrow(new RuntimeException("db down")).when(deviceService).touchLastSeen("test3");
        boolean proceed = interceptor.preHandle(requestWith(Map.of("number", "test3")),
                new MockHttpServletResponse(), new Object());
        assertTrue(proceed);
    }
}
