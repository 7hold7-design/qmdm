package com.qmdm.service.matching;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Один привязанный к дорогам непрерывный участок трека.
 *
 * <p>Координаты — в порядке GeoJSON ({@code [долгота, широта]}): их отдаёт OSRM и
 * их же ожидает MapLibre на панели (порядок «LatLng» был у Leaflet — не путать).
 */
@Data
public class MatchedRun {

    /** Вершины привязанной линии: каждая точка — {@code [lon, lat]}. */
    private List<double[]> coords = new ArrayList<>();

    /** Средняя скорость по участку (км/ч) — по аннотациям движка. */
    private double speedKmh;

    /** Уверенность привязки участка (0..1). */
    private double confidence;
}
