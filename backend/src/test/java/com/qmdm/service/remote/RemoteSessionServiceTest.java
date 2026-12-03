package com.qmdm.service.remote;

import com.qmdm.dto.remote.RemoteSessionRequest;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Command;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.model.RemoteSession;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.RemoteSessionRepository;
import com.qmdm.service.DeviceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты сервиса сессий удалённого управления (G10).
 *
 * <p><b>Что здесь главное.</b> Не «сессия создалась», а <b>отказы</b>: инъекция не должна
 * достаться оператору, сессию нельзя начать на старом Android, при запрете снимков или
 * поверх уже идущей сессии. Это политика безопасности MDM, а не удобство
 * ({@code 04-security-mdm.md} §3.1).
 */
@ExtendWith(MockitoExtension.class)
class RemoteSessionServiceTest {

    @Mock private RemoteSessionRepository sessionRepository;
    @Mock private DeviceRepository deviceRepository;
    @Mock private ConfigurationRepository configurationRepository;
    @Mock private RemoteSessionTokenService tokenService;
    @Mock private RemoteSessionSettingsService settingsService;
    @Mock private DeviceService deviceService;
    @Mock private DomainEventPublisher eventPublisher;
    @Mock private com.qmdm.config.MdmMetrics metrics;
    @Mock private com.qmdm.remote.RemoteSessionRegistry registry;
    @Mock private com.qmdm.mqtt.MqttHealthService mqttHealth;

    private RemoteSessionService service;

    @BeforeEach
    void setUp() {
        service = new RemoteSessionService(sessionRepository, deviceRepository,
                configurationRepository, tokenService, settingsService, deviceService,
                eventPublisher, metrics, registry, mqttHealth);
        // F1: для успешного старта сессии сервис требует здоровый MQTT-канал
        // и подтверждённую публикацию (Delivery.PUBLISHED).
        lenient().when(mqttHealth.isPublishHealthy()).thenReturn(true);
        lenient().when(mqttHealth.snapshot())
                .thenReturn(new com.qmdm.mqtt.MqttHealthService.Snapshot(
                        true, java.time.Instant.now(), null, null, 0));
        lenient().when(deviceService.sendCommandToDevice(anyString(), any(), any(), anyInt()))
                .thenReturn(com.qmdm.service.DeviceService.Delivery.PUBLISHED);
        // Серверные границы по умолчанию — как в проде (3 fps / 854 px / 600 c).
        lenient().when(settingsService.getFps()).thenReturn(3);
        lenient().when(settingsService.getMaxWidth()).thenReturn(854);
        // Длинная сторона (техдолг №38): в проде дефолт 854, как и legacy-ширина.
        lenient().when(settingsService.getMaxLongSide()).thenReturn(854);
        lenient().when(settingsService.getTtlSeconds()).thenReturn(600);
    }

    private Device device(String deviceId, Integer apiLevel, String configurationId) {
        Device d = new Device();
        d.setDeviceId(deviceId);
        d.setApiLevel(apiLevel);
        d.setConfigurationId(configurationId);
        return d;
    }

    // ================= Роли =================

    @Test
    @DisplayName("VIEWER не может смотреть: роль влияет на сам факт сессии")
    void viewerCannotStartSession() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.request("dev1", null, "viewer1", false, false));
        assertEquals(403, ex.getStatusCode().value());
        // Команда на устройство не ушла: отказали ДО создания чего-либо.
        verify(deviceService, never()).sendCommandToDevice(anyString(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("OPERATOR смотрит, но НЕ управляет: injectionAllowed=false")
    void operatorCanWatchButNotInject() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, null)));
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of());
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        var dto = service.request("dev1", null, "operator1", false, true);

        assertFalse(dto.isInjectionAllowed(),
                "Оператор не должен получать право на инъекцию: она может выполнить необратимое действие");
    }

    @Test
    @DisplayName("ADMIN управляет: injectionAllowed=true")
    void adminGetsInjection() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, null)));
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of());
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        var dto = service.request("dev1", null, "admin1", true, false);

        assertTrue(dto.isInjectionAllowed());
    }

    // ================= Guard'ы устройства =================

    @Test
    @DisplayName("API < 30: 409 и команда на устройство НЕ уходит")
    void oldAndroidDeniedBeforeCommand() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 29, null)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.request("dev1", null, "admin1", true, false));

        assertEquals(409, ex.getStatusCode().value());
        // Ключевое: честный отказ вместо команды, которая заведомо не выполнится.
        verify(deviceService, never()).sendCommandToDevice(anyString(), any(), any(), anyInt());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    @DisplayName("disableScreenshots=true: 403 — политику админа нельзя обойти из панели")
    void screenshotPolicyDeniesSession() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, "cfg1")));
        Configuration cfg = new Configuration();
        cfg.setDisableScreenshots(true);
        when(configurationRepository.findById("cfg1")).thenReturn(Optional.of(cfg));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.request("dev1", null, "admin1", true, false));

        assertEquals(403, ex.getStatusCode().value());
        verify(sessionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Устройство не найдено: 404")
    void unknownDeviceReturns404() {
        when(deviceRepository.findByDeviceId("ghost")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.request("ghost", null, "admin1", true, false));

        assertEquals(404, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Вторая сессия на том же устройстве: 409 (иначе неуправляемое поведение)")
    void secondSessionDeniedWhileFirstIsLive() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, null)));
        RemoteSession live = new RemoteSession();
        live.setStatus(RemoteSession.STATUS_ACTIVE);
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of(live));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.request("dev1", null, "admin1", true, false));

        assertEquals(409, ex.getStatusCode().value());
    }

    // ================= Запрос: что отправляется =================

    @Test
    @DisplayName("Push несёт только sessionId: токен в брокер не попадает")
    void pushCarriesOnlySessionId() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, null)));
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of());
        when(sessionRepository.save(any(RemoteSession.class))).thenAnswer(inv -> {
            RemoteSession s = inv.getArgument(0);
            s.setId(42L);
            return s;
        });

        service.request("dev1", null, "admin1", true, false);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(deviceService).sendCommandToDevice(eq("dev1"),
                eq(Command.CommandType.START_REMOTE_CONTROL), captor.capture(), anyInt());

        Map<String, Object> params = captor.getValue();
        assertEquals(1, params.size(), "В параметрах команды не должно быть ничего, кроме sessionId");
        assertEquals(42L, params.get("sessionId"));
    }

    @Test
    @DisplayName("F1: MQTT недоступен → 503 и никакой сессии (а не «мёртвая» PENDING, блокирующая повтор)")
    void mqttDownFailsFastWithoutSession() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, null)));
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of());
        when(mqttHealth.snapshot()).thenReturn(new com.qmdm.mqtt.MqttHealthService.Snapshot(
                false, null, java.time.Instant.now(), "MqttException: not authorised", 3));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.request("dev1", null, "admin1", true, false));

        assertEquals(503, ex.getStatusCode().value());
        assertNotNull(ex.getReason());
        assertTrue(ex.getReason().contains("not authorised"),
                "администратор должен видеть причину, а не общее «не работает»");
        // Сессия не создаётся: иначе она «висит» до watchdog и блокирует повторный запуск (409).
        verify(sessionRepository, never()).save(any());
        verify(deviceService, never()).sendCommandToDevice(anyString(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("Запрошенные параметры сужаются серверными границами и сохраняются в записи")
    void requestedParamsAreClampedIntoSession() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, null)));
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of());
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        RemoteSessionRequest request = new RemoteSessionRequest();
        request.setFps(15);          // больше серверного предела
        request.setMaxWidth(1920);   // крупнее предела

        var dto = service.request("dev1", request, "admin1", true, false);

        assertEquals(3, dto.getFps(), "Клиент не может попросить чаще серверного предела");
        assertEquals(854, dto.getMaxWidth());
        assertEquals(600, dto.getTtlSeconds());
    }

    // ================= Claim (выдача токена устройству) =================

    @Test
    @DisplayName("Claim без живой сессии: 404 (токен не выдаётся «на будущее»)")
    void claimWithoutLiveSessionReturns404() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, null)));
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.claim("dev1", null));

        assertEquals(404, ex.getStatusCode().value());
        // Токен не сгенерирован: выдавать «про запас» нельзя, иначе можно оживить закрытый доступ.
        verify(tokenService, never()).generateToken();
    }

    @Test
    @DisplayName("Claim переводит сессию в ACTIVE и сохраняет ТОЛЬКО хеш токена")
    void claimStoresOnlyTokenHashAndActivates() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, null)));
        RemoteSession pending = new RemoteSession();
        pending.setId(7L);
        pending.setDeviceId("dev1");
        pending.setStatus(RemoteSession.STATUS_PENDING);
        pending.setTtlSeconds(600);
        pending.setFps(3);
        pending.setMaxWidth(854);
        pending.setInjectionAllowed(true);
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of(pending));
        when(tokenService.generateToken()).thenReturn("token-value");
        when(tokenService.hash("token-value")).thenReturn("hash-of-token");
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        var response = service.claim("dev1", null);

        assertEquals("token-value", response.getSessionToken());
        assertEquals(RemoteSession.STATUS_ACTIVE, pending.getStatus());
        assertNotNull(pending.getStartedAt());
        assertEquals("hash-of-token", pending.getTokenHash(),
                "В записи должен лежать хеш, а не сам токен");
        assertNotEquals("token-value", pending.getTokenHash());
        assertTrue(response.isInjectionAllowed());
    }

    @Test
    @DisplayName("Claim с apiLevel ниже требуемого: 409 и сессия закрывается (не «висит»)")
    void claimWithOldApiClosesSession() {
        when(deviceRepository.findByDeviceId("dev1"))
                .thenReturn(Optional.of(device("dev1", 31, null)));
        RemoteSession pending = new RemoteSession();
        pending.setId(8L);
        pending.setDeviceId("dev1");
        pending.setStatus(RemoteSession.STATUS_PENDING);
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of(pending));
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        com.qmdm.dto.remote.RemoteClaimRequest req = new com.qmdm.dto.remote.RemoteClaimRequest();
        req.setApiLevel(29);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.claim("dev1", req));

        assertEquals(409, ex.getStatusCode().value());
        // Важно: сессия закрыта, а не оставлена висеть в PENDING навсегда.
        assertNotEquals(RemoteSession.STATUS_PENDING, pending.getStatus());
    }

    // ================= Stop / Close =================

    @Test
    @DisplayName("Stop отправляет команду остановки и фиксирует причину STOP")
    void stopSendsCommandAndClosesWithReason() {
        RemoteSession active = new RemoteSession();
        active.setId(9L);
        active.setDeviceId("dev1");
        active.setStatus(RemoteSession.STATUS_ACTIVE);
        when(sessionRepository.findById(9L)).thenReturn(Optional.of(active));
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        var dto = service.stop(9L, "admin1");

        // Устройство обязано снять уведомление-индикатор: это требование, а не пожелание.
        verify(deviceService).sendCommandToDevice(eq("dev1"),
                eq(Command.CommandType.STOP_REMOTE_CONTROL), any());
        assertEquals(RemoteSession.STATUS_CLOSED, dto.getStatus());
        assertEquals(RemoteSession.REASON_STOP, dto.getCloseReason());
    }

    @Test
    @DisplayName("Close устройством с причиной ERROR переводит сессию в FAILED")
    void deviceErrorMarksSessionFailed() {
        RemoteSession active = new RemoteSession();
        active.setId(10L);
        active.setDeviceId("dev1");
        active.setStatus(RemoteSession.STATUS_ACTIVE);
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of(active));
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        com.qmdm.dto.remote.RemoteCloseRequest req = new com.qmdm.dto.remote.RemoteCloseRequest();
        req.setReason(RemoteSession.REASON_ERROR);
        req.setErrorMessage("websocket closed");

        service.close("dev1", req);

        // «Завершено штатно» и «сломалось» должны различаться, иначе сбой незаметен.
        assertEquals(RemoteSession.STATUS_FAILED, active.getStatus());
        assertEquals(RemoteSession.REASON_ERROR, active.getCloseReason());
    }

    @Test
    @DisplayName("Close сохраняет ТОЛЬКО счётчик кадров, содержимого кадров нет")
    void closeStoresFramesAggregateOnly() {
        RemoteSession active = new RemoteSession();
        active.setId(11L);
        active.setDeviceId("dev1");
        active.setStatus(RemoteSession.STATUS_ACTIVE);
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of(active));
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        com.qmdm.dto.remote.RemoteCloseRequest req = new com.qmdm.dto.remote.RemoteCloseRequest();
        req.setReason(RemoteSession.REASON_STOP);
        req.setFramesSent(321L);

        service.close("dev1", req);

        assertEquals(321L, active.getFramesSent());
        assertEquals(RemoteSession.STATUS_CLOSED, active.getStatus());
    }

    @Test
    @DisplayName("Close без живой сессии: 404 (не создаём запись «на всякий случай»)")
    void closeWithoutLiveSessionReturns404() {
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.close("dev1", null));

        assertEquals(404, ex.getStatusCode().value());
    }

    // ================= №37: счётчик кадров при остановке с панели =================

    @Test
    @DisplayName("Stop с панели: framesSent берётся из серверного счётчика (техдолг №37)")
    void stopUsesServerFrameCounterWhenDeviceReportDoesNotArrive() {
        // Сценарий дефекта: администратор останавливает сессию (RT3). Сессия закрывается сразу,
        // канал рвётся, отчёт устройства (R19) уже не находит живую сессию (404). Раньше
        // framesSent оставался пустым, хотя кадры шли. Теперь сервер знает их число сам.
        RemoteSession active = new RemoteSession();
        active.setId(21L);
        active.setDeviceId("dev1");
        active.setStatus(RemoteSession.STATUS_ACTIVE);
        when(sessionRepository.findById(21L)).thenReturn(Optional.of(active));
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(registry.framesSent(21L)).thenReturn(57L);

        var dto = service.stop(21L, "admin1");

        assertEquals(57L, dto.getFramesSent(), "серверный счётчик записан в запись сессии");
        assertEquals(RemoteSession.STATUS_CLOSED, active.getStatus());
        assertEquals(RemoteSession.REASON_STOP, active.getCloseReason());
    }

    @Test
    @DisplayName("Stop без кадров: фиксируется серверный счётчик (0), а не «неизвестно»")
    void stopWithNoFramesRecordsServerCounter() {
        RemoteSession active = new RemoteSession();
        active.setId(22L);
        active.setDeviceId("dev1");
        active.setStatus(RemoteSession.STATUS_ACTIVE);
        when(sessionRepository.findById(22L)).thenReturn(Optional.of(active));
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(registry.framesSent(22L)).thenReturn(0L);

        service.stop(22L, "admin1");

        // 0 — корректное значение: кадров не было. Пусто (null) означало бы «неизвестно».
        assertEquals(0L, active.getFramesSent());
    }

    @Test
    @DisplayName("Отчёт устройства приоритетнее серверного счётчика (у устройства — своё число)")
    void deviceReportWinsOverServerCounter() {
        // Устройство успело отчитаться (штатное закрытие по TTL): его значение — источник
        // истины, серверный счётчик его не перетирает. Здесь намеренно НЕ стабим
        // registry.framesSent: если бы код обратился к счётчику, Mockito это зафиксировал бы.
        RemoteSession active = new RemoteSession();
        active.setId(23L);
        active.setDeviceId("dev1");
        active.setStatus(RemoteSession.STATUS_ACTIVE);
        when(sessionRepository.findByDeviceIdAndStatusIn(eq("dev1"), any()))
                .thenReturn(List.of(active));
        when(sessionRepository.save(any(RemoteSession.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        com.qmdm.dto.remote.RemoteCloseRequest req = new com.qmdm.dto.remote.RemoteCloseRequest();
        req.setReason(RemoteSession.REASON_TTL);
        req.setFramesSent(99L);

        service.close("dev1", req);

        assertEquals(99L, active.getFramesSent(), "значение устройства не перетирается серверным");
        verify(registry, never()).framesSent(23L);
    }
}
