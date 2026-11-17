package com.qmdm.dto.alert;

import lombok.Data;

/**
 * Фильтр журнала оповещений (query-параметры панели).
 *
 * <p>Все поля опциональны; пустое значение = «не фильтровать». Значения приходят
 * от пользователя — сравнения выполняются параметризованно (Spring Data
 * {@code Specification}), без конкатенации в SQL ({@code 02-server-backend.md} §2.8).
 */
@Data
public class AlertFilter {

    /** {@code GEOFENCE_ENTER} | {@code GEOFENCE_EXIT}. */
    private String type;

    /** {@code INFO} | {@code WARNING} | {@code CRITICAL}. */
    private String severity;

    /** {@code devices.device_id}. */
    private String deviceId;

    private String geofenceId;

    /** {@code true} — только неподтверждённые; {@code false} — только подтверждённые. */
    private Boolean acknowledged;

    /** Начало периода (по времени события), ISO-8601. */
    private java.time.LocalDateTime from;

    /** Конец периода (по времени события), ISO-8601. */
    private java.time.LocalDateTime to;

    private int page = 0;

    private int size = 50;
}
