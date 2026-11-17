package com.qmdm.dto.settings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Контракт панели: настройки карты геолокации (раздел «Настройки»).
 *
 * <p>Данные приходят от пользователя, поэтому считаются <b>недоверенными</b>
 * ({@code 04-security-mdm.md} §2): URL шаблона тайлов проверяется по схеме (только
 * {@code http}/{@code https}) и на наличие подстановок {@code {z}}/{@code {x}}/{@code {y}}.
 * Иначе через поле можно было бы внедрить {@code javascript:}/{@code data:}-схему
 * или заставить Leaflet запрашивать произвольные ресурсы.
 */
@Data
public class MapSettingsDto {

    /**
     * Шаблон URL растровых тайлов (полный, с подстановками).
     * Примеры: {@code https://tile.openstreetmap.org/{z}/{x}/{y}.png},
     * {@code https://maps.qrity.kz/styles/basic/{z}/{x}/{y}.png}.
     */
    @NotBlank(message = "Укажите шаблон URL тайлов")
    @Size(max = 500, message = "URL тайлов: не более 500 символов")
    @Pattern(
            regexp = "^https?://[^\\s]+$",
            message = "URL тайлов должен начинаться с http:// или https:// и не содержать пробелов"
    )
    private String tilesUrl;

    /** Натуральный максимальный зум источника тайлов (выше — тайлы растягиваются). */
    @Min(value = 1, message = "Максимальный зум: от 1 до 22")
    @Max(value = 22, message = "Максимальный зум: от 1 до 22")
    private Integer maxNativeZoom;

    /** Атрибуция источника (для OSM обязательна — лицензия ODbL). */
    @Size(max = 255, message = "Атрибуция: не более 255 символов")
    private String attribution;
}
