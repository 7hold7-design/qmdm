package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Фильтр грубых фиксов трека (на сервере, <b>только отображение</b>).
 *
 * <p><b>Зачем.</b> Устройство периодически присылает неточные фиксы (слабый GPS в застройке,
 * fused/сетевая локация): у такой точки {@code accuracy} достигает 30–100 м, и она «уезжает»
 * на сотни метров в сторону. Скоростной и spike-фильтры её не ловят (средняя скорость между
 * соседями остаётся правдоподобной, а «ножки» короче порога), медианный — только если
 * отклонение превышает размах окна. Точность фикса ({@code accuracy}) — прямая характеристика
 * «шум это или реальное перемещение», поэтому грубые точки отбрасываем по ней.
 *
 * <p><b>Правило (консервативное).</b> Точка отбрасывается, если её {@code accuracy} строго
 * больше порога. {@code accuracy == null} (устройство не сообщило / значение отброшено как
 * недостоверное) — точка <b>НЕ</b> отбрасывается (судить о точности не по чему). Первая и
 * последняя точки периода сохраняются всегда (границы трека не теряются).
 *
 * <p>Влияет только на отображение (D16/D16a): сырые точки в БД не изменяются (геозоны, аудит,
 * выгрузки и привязка к дорогам работают по исходным данным).
 *
 * <p>Класс без Spring/БД — чистая логика, покрывается тестом {@code TrackAccuracyFilterTest}.
 */
public final class TrackAccuracyFilter {

    private TrackAccuracyFilter() {
        // Утилитарный класс — только статические методы.
    }

    /**
     * Оставляет точки с приемлемой точностью фикса.
     *
     * @param points       точки трека, отсортированные по {@code ts} по возрастанию
     * @param maxAccuracyM порог точности фикса, метры; неположительный → фильтр отключён
     * @return отфильтрованный список (тот же порядок); первая и последняя точки сохраняются
     */
    public static List<DeviceLocation> dropCoarseFixes(List<DeviceLocation> points, double maxAccuracyM) {
        if (points == null || points.isEmpty()) {
            return points == null ? List.of() : points;
        }
        if (maxAccuracyM <= 0d || points.size() < 3) {
            return points;
        }

        List<DeviceLocation> kept = new ArrayList<>(points.size());
        kept.add(points.get(0));
        for (int i = 1; i < points.size() - 1; i++) {
            DeviceLocation point = points.get(i);
            if (point == null) {
                continue;
            }
            Double accuracy = point.getAccuracy();
            if (accuracy != null && accuracy > maxAccuracyM) {
                // Грубый фикс — не показываем (сырая точка в БД остаётся).
                continue;
            }
            kept.add(point);
        }
        kept.add(points.get(points.size() - 1));
        return kept.size() == points.size() ? points : kept;
    }
}
