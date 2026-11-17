package com.qmdm.dto.alert;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Оповещение MDM: контракт панели (ответ).
 *
 * <p>Секретов не содержит ({@code 04-security-mdm.md} §7): координаты, имя зоны,
 * идентификатор устройства и логин подтвердившего администратора.
 */
@Data
public class AlertDto {

    private Long id;

    /** {@code GEOFENCE_ENTER} | {@code GEOFENCE_EXIT} | ... */
    private String type;

    /** {@code INFO} | {@code WARNING} | {@code CRITICAL}. */
    private String severity;

    private String geofenceId;

    /** Имя зоны на момент события (зона могла быть переименована/удалена). */
    private String geofenceName;

    private String deviceId;

    private String message;

    private Double lat;

    private Double lon;

    /** Время точки на устройстве (epoch millis). */
    private Long ts;

    private Boolean acknowledged;

    private LocalDateTime acknowledgedAt;

    private String acknowledgedBy;

    private LocalDateTime createdAt;
}
