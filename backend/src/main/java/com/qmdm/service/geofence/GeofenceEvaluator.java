package com.qmdm.service.geofence;

import com.qmdm.dto.geofence.GeofencePoint;
import com.qmdm.model.Geofence;

import java.util.List;

/**
 * Геометрия геозон (B2): «точка внутри зоны?».
 *
 * <p><b>Почему чистая функция.</b> Логика отвязана от Spring/БД — её можно тестировать
 * без моков и вызывать из любого контекста (приём координат, джоб). На вход — зона и
 * координата, на выход — булево.
 *
 * <p><b>Модель Земли.</b> Расстояние считается по формуле гаверсинуса на сфере радиуса
 * {@link #EARTH_RADIUS_M}. Для размеров геозон (десятки метров — десятки километров)
 * это даёт погрешность порядка долей процента, чего достаточно: MDM не навигационная
 * система, а грубый выход за границу нужно заметить, а не измерить сантиметры.
 *
 * <p>Зона-полигон проверяется методом трассировки луча (ray casting) в плоскости
 * координат. Для полигонов, накрывающих полюс или пересекающих антимеридиан, метод
 * непригоден — такие зоны в MDM не создаются, и это ограничение задокументировано.
 */
public final class GeofenceEvaluator {

    /** Средний радиус Земли, м. */
    public static final double EARTH_RADIUS_M = 6_371_000d;

    private GeofenceEvaluator() {
        // Утилитарный класс — только статические методы.
    }

    /**
     * Находится ли точка внутри зоны.
     *
     * <p>Для {@link Geofence#KIND_CIRCLE} — расстояние до центра не больше радиуса.
     * Для {@link Geofence#KIND_POLYGON} — трассировка луча по вершинам.
     *
     * <p>Некорректно заданная зона (нет координат/радиуса/вершин) считается «не
     * содержащей точку»: сбойная конфигурация не должна порождать ложные оповещения.
     *
     * @param geofence зона (может быть {@code null})
     * @param lat      широта точки
     * @param lon      долгота точки
     * @return {@code true}, если точка внутри зоны
     */
    public static boolean contains(Geofence geofence, Double lat, Double lon) {
        if (geofence == null || lat == null || lon == null) return false;

        if (Geofence.KIND_CIRCLE.equals(geofence.getKind())) {
            if (geofence.getCenterLat() == null || geofence.getCenterLon() == null
                    || geofence.getRadiusM() == null) {
                return false;
            }
            double distance = distanceMeters(lat, lon, geofence.getCenterLat(), geofence.getCenterLon());
            return distance <= geofence.getRadiusM();
        }

        if (Geofence.KIND_POLYGON.equals(geofence.getKind())) {
            List<GeofencePoint> points = geofence.getPoints();
            if (points == null || points.size() < Geofence.MIN_POLYGON_POINTS) return false;
            return containsPoint(points, lat, lon);
        }

        return false;
    }

    /**
     * Расстояние между двумя точками по большому кругу (гаверсинус), метры.
     * Широта/долгота — в градусах.
     */
    public static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_M * c;
    }

    /**
     * Точка внутри полигона (трассировка луча).
     *
     * <p>Луч проводится в направлении «плюс бесконечность по долготе»; считается число
     * пересечений с рёбрами. Нечётное — внутри, чётное — снаружи. Полигон замыкается
     * автоматически (последняя вершина соединяется с первой), поэтому дублировать
     * первую вершину в списке не нужно.
     *
     * @param polygon вершины полигона (минимум 3)
     * @param lat     широта проверяемой точки
     * @param lon     долгота проверяемой точки
     */
    public static boolean containsPoint(List<GeofencePoint> polygon, double lat, double lon) {
        int size = polygon.size();
        boolean inside = false;

        for (int i = 0, j = size - 1; i < size; j = i++) {
            GeofencePoint current = polygon.get(i);
            GeofencePoint previous = polygon.get(j);
            if (current == null || previous == null
                    || current.getLat() == null || current.getLon() == null
                    || previous.getLat() == null || previous.getLon() == null) {
                // Битая вершина: полигон считаем непригодным — «не внутри».
                return false;
            }

            double latI = current.getLat();
            double lonI = current.getLon();
            double latJ = previous.getLat();
            double lonJ = previous.getLon();

            // Пересечение горизонтального луча: вершины ребра лежат по разные стороны от lat.
            boolean crosses = (latI > lat) != (latJ > lat);
            if (crosses) {
                double lonAtLat = (lonJ - lonI) * (lat - latI) / (latJ - latI) + lonI;
                if (lon < lonAtLat) {
                    inside = !inside;
                }
            }
        }
        return inside;
    }
}
