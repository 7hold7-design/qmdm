package com.qmdm.security;

import com.qmdm.service.DeviceAuthKeyService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты {@link HmacSignatureFilter} — защита контура {@code /rest/**}.
 *
 * <p>Проверяются оба режима: «наблюдение» ({@code require-signature=false},
 * неподписанные запросы пропускаются) и строгий ({@code true} → 401).
 * Также: валидная подпись проходит в обоих режимах, пути вне {@code /rest}
 * фильтром не затрагиваются, исключённые пути не требуют подписи.
 *
 * <p>С ADR-030 подпись проверяется per-device ключом ({@link DeviceAuthKeyService}); номер
 * устройства фильтр извлекает из пути (или из тела для {@code /rest/public/sync/info}).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HmacSignatureFilterTest {

    @Mock private DeviceAuthKeyService deviceAuthKeyService;
    @Mock private HttpServletRequest request;
    @Mock private HttpServletResponse response;
    @Mock private FilterChain chain;

    private HmacSignatureFilter filter;

    @BeforeEach
    void setUp() throws Exception {
        filter = new HmacSignatureFilter(deviceAuthKeyService);
        ReflectionTestUtils.setField(filter, "exemptPaths",
                List.of("/actuator/health/**", "/rest/public/sync/configuration/**"));

        // Пустое тело: фильтр читает поток, поэтому отдаём настоящий ServletInputStream
        // через обёртку продакшн-класса (заодно проверяем её работоспособность).
        CachedBodyHttpServletRequest emptyBody =
                new CachedBodyHttpServletRequest(request, new byte[0]);
        when(request.getInputStream()).thenReturn(emptyBody.getInputStream());
    }

    private void configureRequest(String method, String uri, String signature, String timestamp) {
        when(request.getMethod()).thenReturn(method);
        when(request.getRequestURI()).thenReturn(uri);
        if (signature != null) {
            when(request.getHeader("X-Signature")).thenReturn(signature);
        }
        if (timestamp != null) {
            when(request.getHeader("X-Timestamp")).thenReturn(timestamp);
        }
    }

    private static String freshTimestamp() {
        return Long.toString(System.currentTimeMillis());
    }

    @Test
    @DisplayName("Наблюдение: запрос без подписи пропускается")
    void unsignedRequestPassedInObserveMode() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", false);
        configureRequest("GET", "/rest/notifications/device/test3", null, null);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(any(), eq(response));
    }

    @Test
    @DisplayName("Строгий режим: запрос без подписи отклоняется 401")
    void unsignedRequestRejectedInStrictMode() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("GET", "/rest/notifications/device/test3", null, null);

        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Строгий режим: валидная подпись пропускается")
    void validSignaturePassedInStrictMode() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("GET", "/rest/notifications/device/test3", "valid", freshTimestamp());
        when(deviceAuthKeyService.verify(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(any(), eq(response));
        verify(response, never()).sendError(any(Integer.class), anyString());
    }

    @Test
    @DisplayName("Строгий режим: невалидная подпись отклоняется 401")
    void invalidSignatureRejectedInStrictMode() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("GET", "/rest/notifications/device/test3", "bad", freshTimestamp());
        when(deviceAuthKeyService.verify(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(false);

        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Строгий режим: истёкший timestamp отклоняется 401 (защита от replay)")
    void expiredTimestampRejected() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        String oldTs = Long.toString(System.currentTimeMillis() - 120_000);
        configureRequest("GET", "/rest/notifications/device/test3", "sig", oldTs);
        when(deviceAuthKeyService.verify(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);

        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Нечисловой timestamp отклоняется 401")
    void nonNumericTimestampRejected() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("GET", "/rest/notifications/device/test3", "sig", "not-a-number");

        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_UNAUTHORIZED), anyString());
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("Пути вне /rest/** не проверяются фильтром")
    void nonRestPathIgnored() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("GET", "/api/devices", null, null);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(eq(request), eq(response));
        verify(deviceAuthKeyService, never()).verify(anyString(), anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Исключённый путь (/rest/public/sync/configuration/**) не требует подписи")
    void exemptPathIgnored() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("GET", "/rest/public/sync/configuration/test3", null, null);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(eq(request), eq(response));
        verify(response, never()).sendError(any(Integer.class), anyString());
    }

    @Test
    @DisplayName("WebSocket-рукопожатие без подписи допускается (браузер не может слать X-Signature)")
    void websocketUpgradeWithoutSignaturePassed() throws Exception {
        // Панель открывает wss: заголовки Authorization/X-Signature задать невозможно.
        // Аутентификация там своя — одноразовый тикет (панель) или токен (устройство),
        // и её проверяет RemoteSessionHandshakeInterceptor до открытия соединения.
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("GET", "/rest/remote/stream", null, null);
        when(request.getHeader("Upgrade")).thenReturn("websocket");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(eq(request), eq(response));
        verify(response, never()).sendError(any(Integer.class), anyString());
    }

    @Test
    @DisplayName("Обычный /rest/** без подписи по-прежнему отклоняется, даже если есть Upgrade-заголовок-обманка")
    void nonWebsocketStillRejectedWhenUpgradeHeaderMissingWebsocketValue() throws Exception {
        // Регрессия: исключение должно срабатывать ТОЛЬКО на настоящее рукопожатие.
        // Значение Upgrade не «websocket» — значит подпись обязательна.
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("POST", "/rest/plugins/devicelog/log/list/test3", null, null);
        when(request.getHeader("Upgrade")).thenReturn("h2c");

        filter.doFilterInternal(request, response, chain);

        verify(chain, never()).doFilter(any(), any());
        verify(response).sendError(eq(401), anyString());
    }

    @Test
    @DisplayName("ADR-030: номер устройства берётся из последнего сегмента пути")
    void deviceNumberResolvedFromPath() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("POST", "/rest/plugins/devicelog/log/list/RF8N90KMN9J", "sig", freshTimestamp());
        when(deviceAuthKeyService.verify(eq("RF8N90KMN9J"), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);

        filter.doFilterInternal(request, response, chain);

        verify(deviceAuthKeyService).verify(eq("RF8N90KMN9J"), anyString(), anyString(), anyString(), anyString(), anyString());
        verify(chain).doFilter(any(), eq(response));
    }

    @Test
    @DisplayName("ADR-030: /rest/public/sync/info — номер устройства из подписанного тела")
    void deviceNumberResolvedFromBodyForSyncInfo() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        String body = "{\"model\":\"SM-A315F\",\"deviceId\":\"RF8N90KMN9J\"}";
        CachedBodyHttpServletRequest withBody =
                new CachedBodyHttpServletRequest(request, body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        when(request.getInputStream()).thenReturn(withBody.getInputStream());
        when(request.getMethod()).thenReturn("POST");
        when(request.getRequestURI()).thenReturn("/rest/public/sync/info");
        when(request.getHeader("X-Signature")).thenReturn("sig");
        when(request.getHeader("X-Timestamp")).thenReturn(freshTimestamp());
        when(deviceAuthKeyService.verify(eq("RF8N90KMN9J"), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(true);

        filter.doFilterInternal(request, response, chain);

        verify(deviceAuthKeyService).verify(eq("RF8N90KMN9J"), anyString(), anyString(), anyString(), anyString(), anyString());
        verify(chain).doFilter(any(), eq(response));
    }

    @Test
    @DisplayName("ADR-030: строгий режим — подпись общим секретом (verify=false) даёт 401")
    void sharedSecretSignatureRejectedInStrictMode() throws Exception {
        ReflectionTestUtils.setField(filter, "requireSignature", true);
        configureRequest("POST", "/rest/plugins/devicereset/public/RF8N90KMN9J", "old-shared-secret-sig", freshTimestamp());
        when(deviceAuthKeyService.verify(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(false);

        filter.doFilterInternal(request, response, chain);

        verify(response).sendError(eq(401), anyString());
        verify(chain, never()).doFilter(any(), any());
    }
}
