package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;
import com.qmdm.service.geofence.GeofenceEvaluator;

import java.util.ArrayList;
import java.util.List;

/**
 * Робастный фильтр выбросов трека: точка отбрасывается, если она далеко отходит от
 * <b>локальной медианной базовой линии</b> — медианы соседних точек окна.
 *
 * <p><b>Зачем (и чем отличается от {@link TrackSpeedFilter}/{@link TrackSpikeFilter}).</b>
 * Бывают «самосогласованные» выбросы: несколько подряд точек уезжают на километры и
 * возвращаются, при этом средняя скорость между соседями остаётся правдоподобной
 * (наблюдалось 2026-12-07: ~6 км за 4 мин ≈ 89 км/ч и обратно) — скоростной фильтр такие не
 * ловит, а одиночный «spike»-фильтр не ловит, потому что выброс <b>не одиночный</b>.
 * Медиана окна устойчива к меньшинству выбросов, поэтому базой служит она (а не «средний
 * сосед», который сам уезжает за выбросом).
 *
 * <p><b>Правило (двойное, чтобы не резать реальные повороты).</b> Точка отбрасывается, если
 * <b>одновременно</b>:
 * <ul>
 *   <li>расстояние до медианной базы больше абсолютного порога {@code minResidualM}; <b>и</b></li>
 *   <li>оно же больше {@link #SPAN_FACTOR} × «размах окна» (расстояние между крайними точками
 *       окна).</li>
 * </ul>
 * Второе условие делает правило <b>масштабно-инвариантным</b>: реальный поворот даёт отклонение
 * порядка размаха (отношение ≲ 1), а выброс — в разы больше него. Поэтому редкие точки (1/мин)
 * и плотные треки обрабатываются одинаково, без подгонки под частоту.
 *
 * <p><b>Границы.</b> Фильтр влияет только на <b>отображение</b> (D16/D16a): сырые точки в БД
 * сохраняются (геозоны, аудит, выгрузки — по исходным данным). Первая и последняя точки
 * периода сохраняются всегда.
 *
 * <p>Класс без Spring/БД — чистая логика, покрыт тестом {@code TrackMedianOutlierFilterTest}
 * (в том числе на реальных координатах инцидента 2026-12-07).
 */
public final class TrackMedianOutlierFilter {

    /** Полуокно: сколько соседей с каждой стороны участвует в медиане. */
    static final int HALF_WINDOW = 2;

    /** Во сколько раз отклонение должно превышать размах окна, чтобы точка считалась выбросом. */
    static final double SPAN_FACTOR = 1.5d;

    /** Минимум соседей (с координатами) для построения базы. */
    private static final int MIN_NEIGHBOURS = 2;

    private TrackMedianOutlierFilter() {
        // Утилитарный класс — только статические методы.
    }

    /**
     * Убирает выбросы, далеко отошедшие от локальной медианной базовой линии.
     *
     * @param points      точки трека, отсортированные по {@code ts} по возрастанию
     * @param minResidualM абсолютный порог отклонения, метры; неположительный → фильтр отключён
     * @return отфильтрованный список (тот же порядок); первая и последняя точки сохраняются
     */
    public static List<DeviceLocation> dropByLocalBaseline(List<DeviceLocation> points, double minResidualM) {
        if (points == null || points.isEmpty()) {
            return points == null ? List.of() : points;
        }
        if (minResidualM <= 0d || points.size() < 3) {
            return points;
        }

        boolean[] drop = new boolean[points.size()];
        for (int i = 1; i < points.size() - 1; i++) {
            DeviceLocation current = points.get(i);
            if (!hasCoords(current)) {
                continue;
            }

            int first = Math.max(0, i - HALF_WINDOW);
            int last = Math.min(points.size() - 1, i + HALF_WINDOW);
            if (first == last || first == i || last == i) {
                continue;
            }

            List<Double> lats = new ArrayList<>(4);
            List<Double> lons = new ArrayList<>(4);
            for (int j = first; j <= last; j++) {
                if (j == i) {
                    continue;
                }
                DeviceLocation neighbour = points.get(j);
                if (hasCoords(neighbour)) {
                    lats.add(neighbour.getLat());
                    lons.add(neighbour.getLon());
                }
            }
            if (lats.size() < MIN_NEIGHBOURS) {
                continue;
            }

            double medianLat = median(lats);
            double medianLon = median(lons);
            double residual = GeofenceEvaluator.distanceMeters(
                    current.getLat(), current.getLon(), medianLat, medianLon);

            DeviceLocation edgeA = points.get(first);
            DeviceLocation edgeB = points.get(last);
            double span = hasCoords(edgeA) && hasCoords(edgeB)
                    ? GeofenceEvaluator.distanceMeters(edgeA.getLat(), edgeA.getLon(), edgeB.getLat(), edgeB.getLon())
                    : 0d;

            if (residual > minResidualM && residual > SPAN_FACTOR * span) {
                drop[i] = true;
            }
        }

        List<DeviceLocation> kept = new ArrayList<>(points.size());
        for (int i = 0; i < points.size(); i++) {
            if (!drop[i]) {
                kept.add(points.get(i));
            }
        }
        return kept.size() == points.size() ? points : kept;
    }

    private static boolean hasCoords(DeviceLocation point) {
        return point != null && point.getLat() != null && point.getLon() != null;
    }

    /** Медиана выборки (для чётного числа — среднее двух центральных значений). */
    static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(Double::compareTo);
        int size = sorted.size();
        int mid = size / 2;
        return (size % 2 == 1) ? sorted.get(mid) : (sorted.get(mid - 1) + sorted.get(mid)) / 2d;
    }
}
