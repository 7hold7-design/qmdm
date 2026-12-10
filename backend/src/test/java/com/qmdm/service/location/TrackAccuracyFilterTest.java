package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Фильтр грубых фиксов трека ({@link TrackAccuracyFilter}): отбрасывает точки с плохой
 * точностью, но сохраняет границы трека и точки без значения точности.
 */
class TrackAccuracyFilterTest {

    private static DeviceLocation pt(double lat, double lon, long ts, Double accuracy) {
        DeviceLocation p = new DeviceLocation();
        p.setLat(lat);
        p.setLon(lon);
        p.setTs(ts);
        p.setAccuracy(accuracy);
        return p;
    }

    @Test
    @DisplayName("Порог 0 — фильтр отключён: список возвращается как есть")
    void disabledReturnsSameList() {
        List<DeviceLocation> points = List.of(
                pt(0, 0, 0L, 100d), pt(0, 0.005, 60_000L, 5d), pt(0, 0, 120_000L, 80d));
        assertSame(points, TrackAccuracyFilter.dropCoarseFixes(points, 0d));
    }

    @Test
    @DisplayName("null и короткие списки возвращаются без изменений")
    void nullAndShortLists() {
        assertTrue(TrackAccuracyFilter.dropCoarseFixes(null, 30d).isEmpty());
        List<DeviceLocation> two = List.of(pt(0, 0, 0L, 100d), pt(0, 0.01, 60_000L, 100d));
        assertSame(two, TrackAccuracyFilter.dropCoarseFixes(two, 30d));
    }

    @Test
    @DisplayName("Грубая точка в середине отбрасывается")
    void dropsCoarseInteriorPoint() {
        DeviceLocation a = pt(51.16, 71.43, 0L, 6d);
        DeviceLocation coarse = pt(51.165, 71.43, 60_000L, 100d); // accuracy хуже порога
        DeviceLocation c = pt(51.16, 71.43, 120_000L, 8d);
        List<DeviceLocation> kept = TrackAccuracyFilter.dropCoarseFixes(List.of(a, coarse, c), 30d);
        assertEquals(2, kept.size());
        assertSame(a, kept.get(0));
        assertSame(c, kept.get(1));
    }

    @Test
    @DisplayName("Точные точки сохраняются полностью")
    void keepsAccuratePoints() {
        List<DeviceLocation> points = List.of(
                pt(0, 0, 0L, 5d), pt(0, 0.001, 60_000L, 8d), pt(0, 0.002, 120_000L, 12d), pt(0, 0.003, 180_000L, 6d));
        assertSame(points, TrackAccuracyFilter.dropCoarseFixes(points, 30d));
    }

    @Test
    @DisplayName("Первая и последняя точки сохраняются даже при плохой точности")
    void keepsBoundariesEvenIfCoarse() {
        DeviceLocation a = pt(0, 0, 0L, 90d);       // граница — оставляем
        DeviceLocation b = pt(0, 0.001, 60_000L, 5d);
        DeviceLocation c = pt(0, 0.002, 120_000L, 7d);
        DeviceLocation d = pt(0, 0.003, 180_000L, 70d); // граница — оставляем
        List<DeviceLocation> kept = TrackAccuracyFilter.dropCoarseFixes(List.of(a, b, c, d), 30d);
        assertEquals(4, kept.size());
    }

    @Test
    @DisplayName("Точка без значения точности (null) сохраняется — судить не по чему")
    void keepsNullAccuracy() {
        DeviceLocation a = pt(0, 0, 0L, 5d);
        DeviceLocation unknown = pt(0, 0.001, 60_000L, null);
        DeviceLocation c = pt(0, 0.002, 120_000L, 6d);
        List<DeviceLocation> kept = TrackAccuracyFilter.dropCoarseFixes(List.of(a, unknown, c), 30d);
        assertEquals(3, kept.size());
    }
}
