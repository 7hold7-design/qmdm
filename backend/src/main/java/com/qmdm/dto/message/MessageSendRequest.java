package com.qmdm.dto.message;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Запрос рассылки сообщения: всему парку, группе (с поддеревом), конфигурации или устройству.
 *
 * <p><b>Текст — недоверенный ввод.</b> Он уходит на устройство и показывается пользователю,
 * поэтому ограничения заданы здесь (Bean Validation), а нормализация (обрезка по длине, клампинг
 * срока, приведение важности) — в чистой {@link com.qmdm.service.message.MessageTargetPolicy}.
 * Текст <b>не</b> пишется ни в логи, ни в аудит: там остаются {@code messageId}, длина и число
 * получателей ({@code 04-security-mdm.md} §7).
 */
@Data
public class MessageSendRequest {

    /** {@code DEVICE} | {@code GROUP} | {@code CONFIGURATION} | {@code ALL}. */
    @NotBlank(message = "Не указана цель рассылки")
    @Pattern(regexp = "DEVICE|GROUP|CONFIGURATION|ALL", message = "Неизвестная цель рассылки")
    private String target;

    /** Номер устройства — обязателен при {@code target=DEVICE}. */
    @Size(max = 255)
    private String deviceId;

    /** Узел дерева — обязателен при {@code target=GROUP}; рассылка идёт узлу **и всем подгруппам**. */
    @Size(max = 64)
    private String groupId;

    /** Конфигурация — обязательна при {@code target=CONFIGURATION}. */
    @Size(max = 64)
    private String configurationId;

    /** Заголовок (необязательно) — короткая строка над текстом. */
    @Size(max = 120)
    private String title;

    /** Текст сообщения; показывается как обычный текст (разметка не поддерживается). */
    @NotBlank(message = "Текст сообщения не может быть пустым")
    @Size(max = 2000, message = "Текст сообщения слишком длинный (максимум 2000 символов)")
    private String text;

    /** {@code INFO} | {@code WARNING} | {@code CRITICAL} — влияет на оформление диалога на устройстве. */
    @Pattern(regexp = "INFO|WARNING|CRITICAL", message = "Неизвестная важность сообщения")
    private String severity = "INFO";

    /** Требовать подтверждение «Ознакомлен» (по умолчанию — нет). */
    private Boolean requireAck = Boolean.FALSE;

    /** Срок актуальности в минутах: после него сообщение не доставляется и не показывается. */
    @Min(5)
    @Max(10080)
    private Integer ttlMinutes;

    /** {@code target=ALL}: включать приостановленные/выведенные устройства (по умолчанию только ACTIVE). */
    private Boolean includeInactive = Boolean.FALSE;
}
