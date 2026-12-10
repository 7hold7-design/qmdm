package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;
import com.qmdm.service.geofence.GeofenceEvaluator;

import java.util.ArrayList;
import java.util.List;

/**
 * Фильтр одиночных «выбросов» трека (для <b>отображения</b>).
 *
 * <p><b>Зачем.</b> Скоростной фильтр ({@link TrackSpeedFilter}) убирает «телепорты» — точки,
 * требующие нереальной скорости при большом интервале времени. Но при частом сэмплинге
 * (раз в минуту) и небольшом «языке» GPS средняя скорость остаётся правдоподобной, а точка
 * всё равно уводит линию в сторону и возвращает обратно. Такой одиночный выброс заметнее
 * всего на стоянках и в городской застройке (многолучёвость).
 *
 * <p><b>Правило (консервативное, однопроходное).</b> Точка {@code B} между {@code A} и {@code C}
 * считается выбросом, если <b>обе</b> её «ножки» длиннее порога ({@code d(A,B) ≥ порог} и
 * {@code d(B,C) ≥ порог}), а соседние точки взаимно ближе порога ({@code d(A,C) < порог}):
 * линия «высовывается и возвращается». Реальный поворот (соседние точки далеко друг от друга)
 * под правило не подпадает; возврат-в-точку-старта редким случаем может быть ошибочно снят —
 * это <b>приемлемо</b>: фильтр влияет только на отображение, сырые точки в БД сохраняются
 * (геозоны, аудит, выгрузки и привязка к дорогам — по исходным данным в нужных режимах).
 *
 * <p>Класс без Spring/БД — чистая логика, покрывается тестами ({@code TrackSpikeFilterTest}).
 */
public final class TrackSpikeFilter {

    private TrackSpikeFilter() {
        // Утилитарный класс — только статические методы.
    }

    /**
     * Убирает изолированные выбросы из трека.
     *
     * @param points       точки трека, отсортированные по {@code ts} по возрастанию
     * @param minLegMeters порог «ножки»/базы, метры; неположительный → фильтр отключён
     * @return отфильтрованный список (тот же порядок); исходный список не изменяется
     */
    public static List<DeviceLocation> dropIsolatedSpikes(List<DeviceLocation> points, double minLegMeters) {
        if (points == null || points.isEmpty()) {
            return points == null ? List.of() : points;
        }
        if (minLegMeters <= 0d || points.size() < 3) {
            return points;
        }

        List<DeviceLocation> kept = new ArrayList<>(points.size());
        kept.add(points.get(0));
        for (int i = 1; i < points.size() - 1; i++) {
            DeviceLocation previous = kept.get(kept.size() - 1);
            DeviceLocation current = points.get(i);
            DeviceLocation next = points.get(i + 1);
            if (current.getLat() == null || current.getLon() == null
                    || next.getLat() == null || next.getLon() == null) {
                continue;
            }
            double dPrevCur = GeofenceEvaluator.distanceMeters(
                    previous.getLat(), previous.getLon(), current.getLat(), current.getLon());
            double dCurNext = GeofenceEvaluator.distanceMeters(
                    current.getLat(), current.getLon(), next.getLat(), next.getLon());
            double dPrevNext = GeofenceEvaluator.distanceMeters(
                    previous.getLat(), previous.getLon(), next.getLat(), next.getLon());
            if (dPrevCur >= minLegMeters && dCurNext >= minLegMeters && dPrevNext < minLegMeters) {
                // Изолированный «язык»: не принимаем current; next будет сравнён со следующим на своём шаге.
                continue;
            }
            kept.add(current);
        }
        kept.add(points.get(points.size() - 1));
        return kept;
    }
}
