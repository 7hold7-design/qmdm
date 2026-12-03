package com.qmdm.mqtt;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.MessageChannel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * Тесты состояния MQTT-канала публикации ({@link MqttHealthService}, F2).
 *
 * <p><b>Что защищают.</b> «Команды не доставляются» на проде (2026-12-03) выглядело
 * необъяснимо именно потому, что состояние канала нигде не отражалось. Тесты фиксируют:
 * до первой попытки канал <b>не</b> считается здоровым (лучше отказ в старте сессии, чем
 * «мёртвая»), причина сбоя хранится в виде <b>корня</b> цепочки (а не обёртки Spring
 * Integration), а проба честно отражает доступность канала.
 */
@ExtendWith(MockitoExtension.class)
class MqttHealthServiceTest {

    @Mock private MessageChannel mqttOutboundChannel;

    private MqttHealthService service;

    @BeforeEach
    void setUp() {
        service = new MqttHealthService(mqttOutboundChannel);
    }

    @Test
    @DisplayName("До первой попытки канал не здоров (лучше отказ, чем «мёртвая» сессия)")
    void notHealthyBeforeFirstAttempt() {
        assertFalse(service.isPublishHealthy());
        assertNull(service.snapshot().lastError());
        assertNull(service.snapshot().lastSuccessAt());
        assertEquals(0, service.snapshot().consecutiveFailures());
    }

    @Test
    @DisplayName("Успешная публикация делает канал здоровым и сбрасывает счётчик сбоев")
    void successMakesHealthy() {
        service.recordFailure(new RuntimeException("boom"));
        assertEquals(1, service.snapshot().consecutiveFailures());

        service.recordSuccess();

        assertTrue(service.isPublishHealthy());
        assertEquals(0, service.snapshot().consecutiveFailures());
        assertNull(service.snapshot().lastError());
        assertNotNull(service.snapshot().lastSuccessAt());
    }

    @Test
    @DisplayName("Причина сбоя — КОРЕНЬ цепочки, а не обёртка MessageHandlingException")
    void failureKeepsRootCause() {
        Exception root = new IllegalStateException("Connection Refused: not authorised");
        Exception wrapper = new RuntimeException(
                "error occurred in message handler [mqttOutbound]", root);

        service.recordFailure(wrapper);

        assertFalse(service.isPublishHealthy());
        assertNotNull(service.snapshot().lastFailureAt());
        assertTrue(service.snapshot().lastError().contains("not authorised"),
                "в причине должен быть корень цепочки");
        assertFalse(service.snapshot().lastError().contains("mqttOutbound"),
                "текст обёртки не должен подменять причину");
    }

    @Test
    @DisplayName("Проба канала: успешная отправка → healthy; исключение → unhealthy с причиной")
    void probeReflectsChannel() {
        service.publishProbe();
        assertTrue(service.isPublishHealthy());

        doThrow(new RuntimeException("channel down", new IllegalStateException("not authorised")))
                .when(mqttOutboundChannel).send(any());

        service.publishProbe();

        assertFalse(service.isPublishHealthy());
        assertTrue(service.snapshot().lastError().contains("not authorised"));
        assertEquals(1, service.snapshot().consecutiveFailures());
    }

    @Test
    @DisplayName("rootCause: без вложенности — сам класс; без сообщения — не падает")
    void rootCauseHandlesFlatAndEmpty() {
        assertEquals("IllegalStateException: x",
                MqttHealthService.rootCause(new IllegalStateException("x")));
        assertNotNull(MqttHealthService.rootCause(new IllegalStateException()));
    }
}
