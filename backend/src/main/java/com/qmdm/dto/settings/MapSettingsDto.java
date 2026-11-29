package com.qmdm.dto.settings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Контракт панели: настройки карты геолокации (раздел «Настройки»).
 *
 * <p>Поддерживаются два источника карты, выбор — поле {@code kind}:
 * <ul>
 *   <li>{@code RASTER} — растровые тайлы {@code tilesUrl} ({@code {z}}/{@code {x}}/{@code {y}});</li>
 *   <li>{@code VECTOR} — стиль MapLibre {@code styleUrl} ({@code style.json}, например
 *       от TileServer GL).</li>
 * </ul>
 *
 * <p><b>Почему поля не помечены {@code @NotBlank}.</b> Обязательность в этом контракте
 * зависит от другого поля ({@code tilesUrl} обязателен только при {@code RASTER},
 * {@code styleUrl} — только при {@code VECTOR}), а Bean Validation зависимость между
 * полями не выражает. Поэтому на уровне DTO поля объявлены необязательными (пустая
 * строка допустима), а обязательность проверяет сервис
 * ({@code AppSettingsService#updateMapSettings}).
 *
 * <p>Данные приходят от пользователя, поэтому считаются <b>недоверенными</b>
 * ({@code 04-security-mdm.md} §2): URL проверяется по схеме (только {@code http}/{@code https})
 * и на отсутствие пробелов. Иначе через поле можно было бы внедрить
 * {@code javascript:}/{@code data:}-схему или заставить карту запрашивать произвольные ресурсы.
 */
@Data
public class MapSettingsDto {

    /**
     * Тип источника карты: {@code RASTER} (растровые тайлы) или {@code VECTOR}
     * (векторный стиль MapLibre). {@code null} трактуется как {@code RASTER} —
     * так старые клиенты (без поля) продолжают работать.
     */
    @Pattern(regexp = "^(RASTER|VECTOR)$", message = "Тип источника карты: RASTER или VECTOR")
    private String kind;

    /**
     * Шаблон URL растровых тайлов (полный, с подстановками). Обязателен при
     * {@code kind = RASTER}; в режиме {@code VECTOR} не используется.
     * Примеры: {@code https://tile.openstreetmap.org/{z}/{x}/{y}.png},
     * {@code https://maps.qrity.kz/styles/basic/{z}/{x}/{y}.png}.
     */
    @Size(max = 500, message = "URL тайлов: не более 500 символов")
    @Pattern(
            regexp = "^$|^https?://[^\\s]+$",
            message = "URL тайлов должен начинаться с http:// или https:// и не содержать пробелов"
    )
    private String tilesUrl;

    /**
     * URL стиля MapLibre (файл {@code style.json}). Обязателен при {@code kind = VECTOR};
     * в режиме {@code RASTER} не используется.
     * Пример: {@code https://maps.qrity.kz/styles/basic/style.json}.
     */
    @Size(max = 500, message = "URL стиля: не более 500 символов")
    @Pattern(
            regexp = "^$|^https?://[^\\s]+$",
            message = "URL стиля должен начинаться с http:// или https:// и не содержать пробелов"
    )
    private String styleUrl;

    /** Натуральный максимальный зум источника тайлов (выше — тайлы растягиваются). */
    @Min(value = 1, message = "Максимальный зум: от 1 до 22")
    @Max(value = 22, message = "Максимальный зум: от 1 до 22")
    private Integer maxNativeZoom;

    /** Атрибуция источника (для OSM обязательна — лицензия ODbL). */
    @Size(max = 255, message = "Атрибуция: не более 255 символов")
    private String attribution;
}
