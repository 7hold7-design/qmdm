package com.qmdm.dto.stats;

import lombok.Data;

import java.time.OffsetDateTime;

/**
 * Состояние MQTT-канала публикации для панели (F2):
 * {@code GET /api/stats/mqtt}.
 *
 * <p>Секретов не содержит: только признак работоспособности, время последних попыток и
 * <b>текст</b> ошибки (тип + сообщение, напр. {@code MqttException: Connection Refused:
 * not authorised}). Нужен, чтобы администратор видел деградацию канала — иначе «команды
 * не доставляются» выглядит как поломка панели, а не как недоступный брокер.
 */
@Data
public class MqttStatusDto {

    /** Канал пригоден для доставки: последняя попытка (проба или команда) успешна. */
    private boolean healthy;

    /** Время последней успешной публикации (ISO-8601 с офсетом); {@code null} — попыток не было. */
    private OffsetDateTime lastSuccessAt;

    /** Время последнего сбоя (ISO-8601 с офсетом); {@code null} — сбоев не было. */
    private OffsetDateTime lastFailureAt;

    /** Причина последнего сбоя (тип исключения + сообщение), обрезана до 200 символов. */
    private String lastError;

    /** Сколько публикаций подряд завершились сбоем. */
    private int consecutiveFailures;
}
