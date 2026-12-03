package com.qmdm.mqtt;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.integration.mqtt.support.MqttHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Состояние MQTT-канала <b>публикации</b>: удалась ли последняя отправка и почему нет (F2).
 *
 * <p><b>Зачем.</b> Без MQTT сервер не может доставить ни одной команды (кроме 15-минутного
 * опроса устройством), но панель об этом молчала: бэкенд писал невнятное
 * {@code error occurred in message handler [mqttOutbound]}, а настоящая причина
 * ({@code Connection Refused: not authorised}) оставалась только в логе брокера. Инцидент
 * на проде 2026-12-03: 186 отказов за 2 ч, ноль успешных публикаций — и «удалённое
 * управление не работает» без единой понятной причины в UI.
 *
 * <p><b>Активный пробник.</b> Публикации идут только вместе с командами, поэтому «ошибок нет»
 * ≠ «канал жив». Раз в {@code qmdm.mqtt.health-interval-ms} (по умолчанию 60 с) отправляем
 * крошечное служебное сообщение в топик {@link #PROBE_TOPIC} и записываем результат — так
 * деградация видна даже в тихом контуре. Устройства на этот топик <b>не</b> подписаны.
 *
 * <p>Секретов здесь нет: хранится только признак успеха и текст ошибки (тип + сообщение).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MqttHealthService {

    /** Служебный топик пробы (устройства на него не подписаны). */
    public static final String PROBE_TOPIC = "qmdm/healthcheck/backend";

    private final MessageChannel mqttOutboundChannel;

    private final AtomicReference<Instant> lastSuccessAt = new AtomicReference<>();
    private final AtomicReference<Instant> lastFailureAt = new AtomicReference<>();
    private final AtomicReference<String> lastError = new AtomicReference<>();
    private final AtomicInteger consecutiveFailures = new AtomicInteger();

    /** Публикация завершилась успехом (проба или боевая команда). */
    public void recordSuccess() {
        lastSuccessAt.set(Instant.now());
        lastError.set(null);
        consecutiveFailures.set(0);
    }

    /** Публикация сорвалась: сохраняем <b>корень</b> цепочки причин, а не обёртку Spring Integration. */
    public void recordFailure(Throwable error) {
        lastFailureAt.set(Instant.now());
        lastError.set(rootCause(error));
        consecutiveFailures.incrementAndGet();
    }

    /**
     * Пригоден ли канал для доставки: последняя попытка (проба или публикация) успешна.
     *
     * <p>«Попыток ещё не было» трактуем как <b>не</b> здоровый: лучше отказать в старте
     * удалённого управления с понятной причиной, чем создать «мёртвую» сессию
     * (см. {@code RemoteSessionService}).
     */
    public boolean isPublishHealthy() {
        return consecutiveFailures.get() == 0 && lastSuccessAt.get() != null;
    }

    /** Текущее состояние (без секретов). */
    public Snapshot snapshot() {
        return new Snapshot(isPublishHealthy(), lastSuccessAt.get(), lastFailureAt.get(),
                lastError.get(), consecutiveFailures.get());
    }

    /**
     * Проба канала по расписанию (см. javadoc класса). Ошибки пробы не логируем как ERROR —
     * состояние и причина видны панели, а лог не должен «шуметь» недоступным брокером.
     */
    @Scheduled(fixedDelayString = "${qmdm.mqtt.health-interval-ms:60000}",
            initialDelayString = "${qmdm.mqtt.health-initial-delay-ms:15000}")
    public void probeChannel() {
        publishProbe();
    }

    /** Собственно отправка пробы (виден для тестов — расписание требует Spring-контекста). */
    public void publishProbe() {
        try {
            Message<String> message = MessageBuilder.withPayload("{\"probe\":\"backend\"}")
                    .setHeader(MqttHeaders.TOPIC, PROBE_TOPIC)
                    .setHeader(MqttHeaders.QOS, 0)
                    .build();
            mqttOutboundChannel.send(message);
            recordSuccess();
        } catch (Exception e) {
            recordFailure(e);
        }
    }

    /** Корень цепочки причин в читаемом виде ({@code Тип: сообщение}), без стектрейса. */
    static String rootCause(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        return cause.getClass().getSimpleName() + (message != null ? ": " + message : "");
    }

    /** Снимок состояния для панели. */
    public record Snapshot(boolean healthy, Instant lastSuccessAt, Instant lastFailureAt,
                           String lastError, int consecutiveFailures) {
    }
}
