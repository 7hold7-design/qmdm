package com.qmdm.dto.stats;

import lombok.Data;

/**
 * Одна точка таймсерии «активность парка» (G13).
 *
 * <p>Все поля одного бакета — по времени <b>сервера</b> (стенное локальное время,
 * см. инвариант зон в {@code 03-api-contracts.md} §1.4).
 */
@Data
public class TimeseriesPointDto {

    /** Начало бакета, ISO-8601 без зоны: {@code 2026-11-23T14:00:00}. */
    private String bucket;

    /** Записей журнала устройства, принятых сервером в бакете. */
    private long logs;

    /** Команд, созданных администратором в бакете. */
    private long commands;

    /** Из них завершившихся ошибкой ({@code FAILED}). */
    private long failedCommands;

    /** Устройств, поставленных на учёт (enrollment) в бакете. */
    private long enrollments;
}
