package com.qmdm.dto.geofence;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Геозона: контракт панели (запрос и ответ).
 *
 * <p>Данные приходят от администратора и считаются <b>недоверенными</b>
 * ({@code 04-security-mdm.md} §2): координаты/радиус/вершины проверяются и в
 * Bean Validation ({@code @Min}/{@code @Max}), и в {@code GeofenceService}
 * (полнота набора полей под выбранный тип зоны).
 *
 * <p>Поля {@code id}/{@code createdAt}/{@code updatedAt} в запросе игнорируются
 * (их проставляет сервер), но присутствуют в ответе.
 */
@Data
public class GeofenceDto {

    /** Идентификатор (только в ответе; в запросе игнорируется). */
    private String id;

    @NotBlank(message = "Укажите название зоны")
    @Size(max = 255, message = "Название: не более 255 символов")
    private String name;

    @Size(max = 1000, message = "Описание: не более 1000 символов")
    private String description;

    /** {@code CIRCLE} | {@code POLYGON}. */
    @NotBlank(message = "Укажите тип зоны")
    @Pattern(regexp = "CIRCLE|POLYGON", message = "Тип зоны: CIRCLE или POLYGON")
    private String kind;

    /** CIRCLE: широта центра. */
    @Min(value = -90, message = "Широта центра: от -90 до 90")
    @Max(value = 90, message = "Широта центра: от -90 до 90")
    private Double centerLat;

    /** CIRCLE: долгота центра. */
    @Min(value = -180, message = "Долгота центра: от -180 до 180")
    @Max(value = 180, message = "Долгота центра: от -180 до 180")
    private Double centerLon;

    /** CIRCLE: радиус, метры. */
    @Min(value = 10, message = "Радиус зоны: от 10 до 100000 м")
    @Max(value = 100000, message = "Радиус зоны: от 10 до 100000 м")
    private Integer radiusM;

    /** POLYGON: вершины. */
    @Size(max = 100, message = "Полигон: не более 100 вершин")
    private List<GeofencePoint> points;

    /** Область применения: группа ({@code null} — любая). */
    private String groupId;

    /** Область применения: конфигурация ({@code null} — любая). */
    private String configurationId;

    private Boolean enabled = true;

    /**
     * Действия при входе/выходе. Пустой список — «только оповещение».
     * Bean Validation ограничивает размер и формат; сквозные зависимости проверяет сервис.
     */
    @Size(max = 10, message = "Действий в зоне: не более 10")
    private List<GeofenceAction> actions;

    /**
     * Разрешены ли в зоне опасные действия. По умолчанию {@code false} (безопасный дефолт);
     * установить {@code true} может только {@code ROLE_ADMIN} ({@code 04-security-mdm.md} §3.2).
     */
    private Boolean allowDangerousActions = false;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
