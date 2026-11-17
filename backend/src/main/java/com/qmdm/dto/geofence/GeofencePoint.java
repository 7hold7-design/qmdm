package com.qmdm.dto.geofence;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Вершина полигона геозоны.
 *
 * <p>Класс-значение (не контракт REST сам по себе): используется и в сущности
 * {@code model.Geofence} для хранения вершин в JSONB, и в DTO геозоны.
 * Сделано намеренно, чтобы JSON в БД и DTO панели совпадали слово в слово
 * (см. {@code .clinerules/03-api-contracts.md} §5).
 *
 * <p>Координаты приходят от администратора и считаются <b>недоверенными</b>:
 * значения валидируются ({@code 04-security-mdm.md} §2).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GeofencePoint {

    /** Широта, {@code [-90, 90]}. */
    private Double lat;

    /** Долгота, {@code [-180, 180]}. */
    private Double lon;
}
