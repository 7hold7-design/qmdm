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
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class LocationItem {
    private Double lat;
    private Double lon;

    /** Время точки на устройстве (epoch millis). Принимается как {@code timestamp} или {@code ts}. */
    @JsonAlias({"ts"})
    private Long timestamp;
}
