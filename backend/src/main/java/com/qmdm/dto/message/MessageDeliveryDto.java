package com.qmdm.dto.message;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Строка детализации рассылки: как конкретное устройство отреагировало на сообщение.
 *
 * <p>Секретов нет: номер устройства панель и так показывает; текст сообщения сюда не дублируется
 * (он один на всю рассылку — в {@link MessageBroadcastDto}).
 */
@Data
public class MessageDeliveryDto {

    /** Номер устройства ({@code devices.device_id}). */
    private String deviceId;

    /** {@code PENDING} | {@code SENT} | {@code DELIVERED} | {@code COMPLETED} | {@code FAILED} | {@code EXPIRED}. */
    private String status;

    /** Когда устройство забрало команду. */
    private LocalDateTime sentAt;

    /** Когда пользователь подтвердил «Ознакомлен». */
    private LocalDateTime completedAt;

    /** Причина сбоя, если он есть (без содержимого сообщения). */
    private String errorMessage;
}
