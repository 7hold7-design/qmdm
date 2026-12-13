package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * α–β сглаживание трека ({@link TrackSmoothingFilter}): сохраняет границы и разрывы,
 * уменьшает «дрожание» линии. Сырые данные не подменяются — фильтр возвращает новый список.
 */
class TrackSmoothingFilterTest {

    private static DeviceLocation pt(double lat, double lon, long ts) {
        DeviceLocation p = new DeviceLocation();
        p.setLat(lat);
        p.setLon(lon);
        p.setTs(ts);
        return p;
    }

    @Test
    @DisplayName("level=0 — фильтр выключен: список возвращается как есть")
    void disabledReturnsSameList() {
        List<DeviceLocation> points = List.of(pt(0, 0, 0L), pt(0, 0.001, 60_000L), pt(0, 0.002, 120_000L));
        assertSame(points, TrackSmoothingFilter.smooth(points, 0));
    }

    @Test
    @DisplayName("Короткие списки (< 3 точек) возвращаются без изменений")
    void shortListUnchanged() {
        List<DeviceLocation> two = List.of(pt(0, 0, 0L), pt(0, 0.001, 60_000L));
        assertSame(two, TrackSmoothingFilter.smooth(two, 3));
        assertTrue(TrackSmoothingFilter.smooth(null, 3).isEmpty());
    }

    @Test
    @DisplayName("Первая и последняя точки сохраняются, размер не меняется")
    void keepsBoundariesAndSize() {
        DeviceLocation first = pt(0, 0, 0L);
        DeviceLocation second = pt(0.0003, 0, 60_000L);
        DeviceLocation third = pt(-0.0003, 0, 120_000L);
        DeviceLocation last = pt(0.0002, 0, 180_000L);
        List<DeviceLocation> points = List.of(first, second, third, last);

        List<DeviceLocation> smoothed = TrackSmoothingFilter.smooth(points, 2);

        assertEquals(points.size(), smoothed.size());
        assertSame(first, smoothed.get(0));
        assertSame(last, smoothed.get(smoothed.size() - 1));
    }

    @Test
    @DisplayName("Шум уменьшается: отклонения от прямой линии падают")
    void reducesNoise() {
        double baseLat = 51.1600;
        List<DeviceLocation> points = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            double noise = (i % 2 == 0) ? 0.0002 : -0.0002; // ±~22 м
            points.add(pt(baseLat + noise, 71.4300, i * 60_000L));
        }

        List<DeviceLocation> smoothed = TrackSmoothingFilter.smooth(points, 3);

        assertTrue(deviation(smoothed, baseLat) < deviation(points, baseLat),
                "сглаживание обязано уменьшить разброс вокруг прямой линии");
    }

    @Test
    @DisplayName("Через разрыв (1 час) не сглаживает: границы участков остаются исходными")
    void doesNotSmoothAcrossGap() {
        DeviceLocation a = pt(51.1600, 71.4300, 0L);
        DeviceLocation b = pt(51.1601, 71.4300, 60_000L);
        DeviceLocation c = pt(51.2000, 71.5000, 60_000L + 3_600_000L); // разрыв 1 час
        DeviceLocation d = pt(51.2001, 71.5000, 60_000L + 3_660_000L);
        List<DeviceLocation> points = List.of(a, b, c, d);

        List<DeviceLocation> smoothed = TrackSmoothingFilter.smooth(points, 3);

        assertEquals(4, smoothed.size());
        assertSame(c, smoothed.get(2), "первая точка нового участка не сглаживается");
    }

    /** Среднее абсолютное отклонение широты от прямой (в градусах). */
    private static double deviation(List<DeviceLocation> points, double baseLat) {
        double sum = 0d;
        for (DeviceLocation p : points) {
            sum += Math.abs(p.getLat() - baseLat);
        }
        return sum / points.size();
    }
}
