package com.qmdm.service.geofence;

import com.qmdm.dto.geofence.GeofencePoint;
import com.qmdm.model.Geofence;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты геометрии геозон (B2).
 *
 * <p><b>Почему чистая логика тестируется первой.</b> Именно здесь ошибка стоит дорого:
 * ложное «внутри» означает отсутствие оповещения о выходе устройства из зоны (то есть
 * потерянный инцидент), ложное «снаружи» — поток ложных оповещений, который быстро
 * обесценит канал. Тесты фиксируют обе стороны, включая граничные случаи
 * (битая вершина, фигура с «вырезом», незамкнутый полигон).
 */
class GeofenceEvaluatorTest {

    /** Точка отсчёта — центр Алматы. */
    private static final double ALMATY_LAT = 43.238949;
    private static final double ALMATY_LON = 76.889709;

    private static Geofence circle(double lat, double lon, int radiusM) {
        Geofence g = new Geofence();
        g.setId("zone-1");
        g.setName("Офис");
        g.setKind(Geofence.KIND_CIRCLE);
        g.setCenterLat(lat);
        g.setCenterLon(lon);
        g.setRadiusM(radiusM);
        return g;
    }

    private static List<GeofencePoint> square(double lat, double lon, double sideDeg) {
        // Квадрат вокруг точки; первая вершина НЕ дублируется — полигон замыкается автоматически.
        return new ArrayList<>(Arrays.asList(
                new GeofencePoint(lat - sideDeg, lon - sideDeg),
                new GeofencePoint(lat + sideDeg, lon - sideDeg),
                new GeofencePoint(lat + sideDeg, lon + sideDeg),
                new GeofencePoint(lat - sideDeg, lon + sideDeg)));
    }

    private static Geofence polygon(List<GeofencePoint> points) {
        Geofence g = new Geofence();
        g.setId("zone-2");
        g.setName("Полигон");
        g.setKind(Geofence.KIND_POLYGON);
        g.setPoints(points);
        return g;
    }

    // ================= Круг =================

    @Test
    @DisplayName("Круг: точка в центре — внутри")
    void circleContainsCenter() {
        assertTrue(GeofenceEvaluator.contains(circle(ALMATY_LAT, ALMATY_LON, 500), ALMATY_LAT, ALMATY_LON));
    }

    @Test
    @DisplayName("Круг: точка в ~300 м при радиусе 500 м — внутри")
    void circleContainsNearbyPoint() {
        double lat = ALMATY_LAT + 0.0027; // ≈ 300 м по широте
        assertTrue(GeofenceEvaluator.contains(circle(ALMATY_LAT, ALMATY_LON, 500), lat, ALMATY_LON));
    }

    @Test
    @DisplayName("Круг: точка в ~1000 м при радиусе 500 м — снаружи")
    void circleExcludesFarPoint() {
        double lat = ALMATY_LAT + 0.009; // ≈ 1000 м по широте
        assertFalse(GeofenceEvaluator.contains(circle(ALMATY_LAT, ALMATY_LON, 500), lat, ALMATY_LON));
    }

    @Test
    @DisplayName("Круг: точка точно на границе — внутри (граница включительно)")
    void circleBoundaryIsInclusive() {
        double lat = ALMATY_LAT + 0.001;
        // Радиус округляем ВВЕРХ до целого метра, чтобы он был не меньше фактического
        // расстояния — иначе точка оказывалась бы чуть снаружи и тест проверял бы не то.
        int radius = (int) Math.ceil(
                GeofenceEvaluator.distanceMeters(ALMATY_LAT, ALMATY_LON, lat, ALMATY_LON));
        assertTrue(GeofenceEvaluator.contains(circle(ALMATY_LAT, ALMATY_LON, radius), lat, ALMATY_LON));
    }

    @Test
    @DisplayName("Круг: нет центра или радиуса — не содержит (битая зона не даёт ложных срабатываний)")
    void circleWithMissingFieldsIsFalse() {
        Geofence noRadius = circle(ALMATY_LAT, ALMATY_LON, 500);
        noRadius.setRadiusM(null);
        assertFalse(GeofenceEvaluator.contains(noRadius, ALMATY_LAT, ALMATY_LON));

        Geofence noCenter = circle(ALMATY_LAT, ALMATY_LON, 500);
        noCenter.setCenterLat(null);
        assertFalse(GeofenceEvaluator.contains(noCenter, ALMATY_LAT, ALMATY_LON));
    }

    // ================= Полигон =================

    @Test
    @DisplayName("Полигон: точка в центре квадрата — внутри")
    void polygonContainsCenter() {
        assertTrue(GeofenceEvaluator.contains(polygon(square(ALMATY_LAT, ALMATY_LON, 0.01)),
                ALMATY_LAT, ALMATY_LON));
    }

    @Test
    @DisplayName("Полигон: точка за пределами квадрата — снаружи")
    void polygonExcludesOutsidePoint() {
        assertFalse(GeofenceEvaluator.contains(polygon(square(ALMATY_LAT, ALMATY_LON, 0.01)),
                ALMATY_LAT + 0.05, ALMATY_LON));
    }

    @Test
    @DisplayName("Полигон: фигура с вырезом — точка в вырезе снаружи")
    void polygonHandlesConcaveShape() {
        // «Г»-образная фигура: вырез в области lat ∈ [0.01, 0.02], lon ∈ [0.01, 0.02].
        List<GeofencePoint> lShape = new ArrayList<>(Arrays.asList(
                new GeofencePoint(0.00, 0.00),
                new GeofencePoint(0.00, 0.02),
                new GeofencePoint(0.01, 0.02),
                new GeofencePoint(0.01, 0.01),
                new GeofencePoint(0.02, 0.01),
                new GeofencePoint(0.02, 0.00)));
        Geofence zone = polygon(lShape);

        assertTrue(GeofenceEvaluator.contains(zone, 0.005, 0.015), "точка в теле фигуры");
        assertTrue(GeofenceEvaluator.contains(zone, 0.015, 0.005), "точка в теле фигуры (другая часть)");
        assertFalse(GeofenceEvaluator.contains(zone, 0.015, 0.015), "точка в вырезе");
    }

    @Test
    @DisplayName("Полигон: меньше 3 вершин — не содержит")
    void polygonWithTooFewPointsIsFalse() {
        List<GeofencePoint> twoPoints = new ArrayList<>(Arrays.asList(
                new GeofencePoint(ALMATY_LAT, ALMATY_LON),
                new GeofencePoint(ALMATY_LAT + 0.01, ALMATY_LON)));
        assertFalse(GeofenceEvaluator.contains(polygon(twoPoints), ALMATY_LAT, ALMATY_LON));
    }

    @Test
    @DisplayName("Полигон: битая вершина (null-координата) — не содержит, а не падает")
    void polygonWithBrokenVertexIsFalse() {
        List<GeofencePoint> broken = square(ALMATY_LAT, ALMATY_LON, 0.01);
        broken.add(new GeofencePoint(null, 0.0));
        assertFalse(GeofenceEvaluator.contains(polygon(broken), ALMATY_LAT, ALMATY_LON));
    }

    // ================= Общее =================

    @Test
    @DisplayName("null-зона и null-координаты — не содержат")
    void nullInputsAreSafe() {
        assertFalse(GeofenceEvaluator.contains(null, ALMATY_LAT, ALMATY_LON));
        assertFalse(GeofenceEvaluator.contains(circle(ALMATY_LAT, ALMATY_LON, 500), null, ALMATY_LON));
        assertFalse(GeofenceEvaluator.contains(circle(ALMATY_LAT, ALMATY_LON, 500), ALMATY_LAT, null));
    }

    @Test
    @DisplayName("Неизвестный тип зоны — не содержит")
    void unknownKindIsFalse() {
        Geofence unknown = circle(ALMATY_LAT, ALMATY_LON, 500);
        unknown.setKind("SOMETHING_ELSE");
        assertFalse(GeofenceEvaluator.contains(unknown, ALMATY_LAT, ALMATY_LON));
    }

    @Test
    @DisplayName("Расстояние: 1° широты ≈ 111 км")
    void distanceForOneLatDegree() {
        double meters = GeofenceEvaluator.distanceMeters(0, 0, 1, 0);
        assertEquals(111_195, meters, 500, "гаверсинус: 1° широты ≈ 111.2 км");
    }

    @Test
    @DisplayName("Расстояние между одинаковыми точками равно нулю")
    void distanceToSelfIsZero() {
        assertEquals(0.0,
                GeofenceEvaluator.distanceMeters(ALMATY_LAT, ALMATY_LON, ALMATY_LAT, ALMATY_LON), 0.001);
    }

}
