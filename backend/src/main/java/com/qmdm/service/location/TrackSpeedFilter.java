package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;
import com.qmdm.service.geofence.GeofenceEvaluator;

import java.util.ArrayList;
import java.util.List;

/**
 * Скоростной фильтр трека: отбрасывает «телепорты» — точки, для которых расстояние от
 * <b>последней принятой</b> точки требует физически нереальной средней скорости.
 *
 * <p><b>Зачем.</b> Устройство периодически присылает грубые фиксы (сетевая/fused-локация):
 * одна такая точка может «прыгнуть» на километры (наблюдалось: ~7 км за ~2 мин — это ~210 км/ч,
 * см. разбор ложного срабатывания геозоны, §0.0.135) и делает трек «рваным» на карте.
 * Отбрасываем именно такие точки для <b>отображения</b>: сырые данные в БД не трогаем
 * (геозоны и аудит работают по исходным точкам, а скорость ломается только на одиночных выбросах).
 *
 * <p><b>Алгоритм (однопроходный).</b> Первая точка принимается всегда. Каждая следующая
 * сравнивается с последней <b>принятой</b> (а не с предыдущей в ряду): если требуемая скорость
 * превышает порог — точка пропускается, а «якорь» не сдвигается, поэтому следующая реальная
 * точка, близкая к последней хорошей, снова принимается (а не отбрасывается цепочкой).
 * При неположительном интервале времени (дубли/перестановка {@code ts}) решение не принимается
 * — точка сохраняется: судить о скорости не по чему.
 *
 * <p>Класс без Spring/БД — чистая логика: её можно и нужно покрывать тестами (как
 * {@code FileAccessPolicy}/{@code GeofenceEvaluator}).
 */
public final class TrackSpeedFilter {

    /**
     * Порог «нереальной» средней скорости, м/с. По умолчанию 55 м/с ≈ 198 км/ч — выше любого
     * разумного движения автопарка, но ниже наблюдавшихся «телепортов». Переопределяется
     * свойством {@code qmdm.locations.max-plausible-speed-mps}.
     */
    public static final double DEFAULT_MAX_SPEED_MPS = 55d;

    private TrackSpeedFilter() {
        // Утилитарный класс — только статические методы.
    }

    /**
     * Оставляет только точки, не требующие нереальной скорости относительно последней принятой.
     *
     * @param points      точки трека, отсортированные по {@code ts} по возрастанию
     * @param maxSpeedMps порог средней скорости между точками (м/с); неположительный → фильтр отключён
     * @return отфильтрованный список (тот же порядок); исходный список не изменяется
     */
    public static List<DeviceLocation> dropImplausibleSpeeds(List<DeviceLocation> points, double maxSpeedMps) {
        if (points == null || points.isEmpty()) {
            return points == null ? List.of() : points;
        }
        if (maxSpeedMps <= 0d) {
            // Неположительный порог = фильтр отключён (escape hatch; в проде дефолт — 55 м/с).
            return points;
        }

        List<DeviceLocation> kept = new ArrayList<>(points.size());
        DeviceLocation previousKept = null;
        for (DeviceLocation point : points) {
            if (point == null || point.getTs() == null || point.getLat() == null || point.getLon() == null) {
                // Битые записи трек не образуют — пропускаем.
                continue;
            }
            if (previousKept == null) {
                kept.add(point);
                previousKept = point;
                continue;
            }
            long dtMs = point.getTs() - previousKept.getTs();
            if (dtMs <= 0L) {
                // Времени между точками нет — о скорости судить нельзя.
                kept.add(point);
                previousKept = point;
                continue;
            }
            double distance = GeofenceEvaluator.distanceMeters(
                    previousKept.getLat(), previousKept.getLon(), point.getLat(), point.getLon());
            double speedMps = distance / (dtMs / 1000d);
            if (speedMps > maxSpeedMps) {
                // Выброс: не принимаем и НЕ сдвигаем якорь — следующая точка сравнится с последней хорошей.
                continue;
            }
            kept.add(point);
            previousKept = point;
        }
        return kept;
    }
}
