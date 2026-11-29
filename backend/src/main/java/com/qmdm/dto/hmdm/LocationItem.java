package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * Точка геолокации от устройства (`PUT /rest/plugins/devicelocations/public/update/{number}`).
 *
 * <p><b>Контракт.</b> Android-клиент сериализует {@code LocationTable.Location} с полями
 * {@code id}, {@code ts}, {@code lat}, {@code lon} — то есть время приходит как <b>{@code ts}</b>,
 * а не {@code timestamp}. Обратная совместимость обязательна (устройства не обновляются вместе
 * с сервером), поэтому принимаем <b>оба</b> имени через {@link JsonAlias}.
 *
 * <p><b>Метаданные фикса (Этап C).</b> {@code accuracy}/{@code speed}/{@code bearing} приходят
 * от провайдера и являются <b>необязательными</b>: старые APK их не отправляют, а новые могут
 * не знать скорость/курс (у {@code android.location.Location} это отдельные флаги). Все три
 * поля — часть измерения, но не его условие: точка без них остаётся валидной. Значения
 * считаются недоверенными и санитизируются в {@code LocationService}.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class LocationItem {
    private Double lat;
    private Double lon;

    /** Время точки на устройстве (epoch millis). Принимается как {@code timestamp} или {@code ts}. */
    @JsonAlias({"ts"})
    private Long timestamp;

    /** Радиус неточности фикса, метры ({@code null} — провайдер не сообщил). */
    private Double accuracy;

    /** Скорость по данным провайдера, м/с. */
    private Double speed;

    /** Курс, градусы 0..360. */
    private Double bearing;
}

