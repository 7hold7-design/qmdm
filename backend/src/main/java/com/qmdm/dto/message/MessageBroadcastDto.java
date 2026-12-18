package com.qmdm.dto.message;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Рассылка сообщения в истории панели (Этап 2): текст + статистика доставки.
 *
 * <p>Числа считаются по командам рассылки и означают ровно то, что означают:
 * {@code pending} — ещё не показано, {@code delivered} — диалог был показан,
 * {@code read} — пользователь подтвердил «Ознакомлен», {@code failed} — сбой/просрочено/отменено.
 * Никаких «процентов доставки» — только факты, подтверждённые устройствами.
 */
@Data
public class MessageBroadcastDto {

    private String id;

    /** Логин отправителя (секретов нет). */
    private String createdBy;

    private String title;

    /** Текст сообщения — панель показывает его в истории (в логи и аудит не пишется). */
    private String body;

    private String severity;

    private Boolean requireAck;

    /** {@code DEVICE} | {@code GROUP} | {@code CONFIGURATION} | {@code ALL}. */
    private String target;

    private String targetId;

    /** Сколько устройств получило команду (после потолка). */
    private Integer recipients;

    private Boolean truncated;

    /** Рассылка отменена (недоставленные команды закрыты). */
    private Boolean cancelled;

    private LocalDateTime createdAt;

    private LocalDateTime expiresAt;

    /** Статистика доставки по этой рассылке. */
    private Stats stats;

    /** Счётчики статусов команд рассылки. */
    @Data
    public static class Stats {
        /** Всего команд рассылки. */
        private int recipients;
        /** Ещё не показано (в очереди или забрано опросом без подтверждения). */
        private int pending;
        /** Показано пользователю (DELIVERED + COMPLETED). */
        private int delivered;
        /** Подтверждено «Ознакомлен» (COMPLETED). */
        private int read;
        /** Сбой/просрочено/отменено (FAILED + EXPIRED). */
        private int failed;
    }
}
