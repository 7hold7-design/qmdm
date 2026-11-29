package com.qmdm.dto.stats;

import lombok.Data;

import java.util.List;

/**
 * Ответ аналитики таймсерий устройств (G13).
 *
 * <p>Данные — агрегаты по журналам/командам/enrollment за выбранный диапазон.
 * Ряды возвращаются <b>непрерывными</b>: пустые бакеты заполнены нулями, чтобы график
 * не «склеивал» разрывы (иначе визуально терялась бы бездеятельность парка).
 */
@Data
public class TimeseriesResponseDto {

    /** Диапазон запроса: {@code 24h} | {@code 7d} | {@code 30d} | {@code 90d}. */
    private String range;

    /** Размер бакета: {@code HOUR} | {@code DAY} (для {@code 24h} — час, иначе день). */
    private String interval;

    /** Начало диапазона (ISO, без зоны). */
    private String from;

    /** Конец диапазона (ISO, без зоны). */
    private String to;

    /** Точки ряда (непрерывные, включая нулевые бакеты). */
    private List<TimeseriesPointDto> points;

    /** Итоги за диапазон. */
    private Totals totals;

    @Data
    public static class Totals {
        private long logs;
        private long commands;
        private long failedCommands;
        private long enrollments;
    }
}
