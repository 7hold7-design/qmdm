package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Робастный фильтр выбросов по локальной медианной базовой линии.
 *
 * <p>Ключевой кейс — <b>реальные координаты инцидента 2026-12-07</b>: две «самосогласованные»
 * точки (≈6 км к северу и обратно, скорость правдоподобная), которые не ловят ни скоростной,
 * ни одиночный spike-фильтр.
 */
class TrackMedianOutlierFilterTest {

    private static DeviceLocation pt(double lat, double lon, long ts) {
        DeviceLocation point = new DeviceLocation();
        point.setLat(lat);
        point.setLon(lon);
        point.setTs(ts);
        return point;
    }

    @Test
    @DisplayName("Реальный инцидент: две фантомные точки (~6 км) снимаются, остальные остаются")
    void dropsSelfConsistentExcursion() {
        DeviceLocation p0 = pt(51.11835, 71.39985, 1L);
        DeviceLocation p1 = pt(51.11457, 71.40045, 2L);
        DeviceLocation phantom1 = pt(51.16761, 71.42435, 3L);   // 08:25 ~6 км к северу
        DeviceLocation phantom2 = pt(51.17788, 71.42558, 4L);   // 08:26 ещё севернее
        DeviceLocation p4 = pt(51.10984, 71.42511, 5L);
        DeviceLocation p5 = pt(51.10300, 71.42295, 6L);
        DeviceLocation p6 = pt(51.10110, 71.42252, 7L);

        List<DeviceLocation> kept = TrackMedianOutlierFilter.dropByLocalBaseline(
                List.of(p0, p1, phantom1, phantom2, p4, p5, p6), 300d);

        assertEquals(5, kept.size());
        assertSame(p0, kept.get(0));
        assertSame(p1, kept.get(1));
        assertSame(p4, kept.get(2));
        assertSame(p5, kept.get(3));
        assertSame(p6, kept.get(4));
    }

    @Test
    @DisplayName("Реальный поворот (L-образный маршрут) сохраняется — правило масштабно-инвариантно")
    void keepsRightAngleCorner() {
        List<DeviceLocation> kept = TrackMedianOutlierFilter.dropByLocalBaseline(List.of(
                pt(51.1000, 71.4000, 1L),
                pt(51.1110, 71.4000, 2L),
                pt(51.1220, 71.4000, 3L),   // поворот
                pt(51.1220, 71.4110, 4L),
                pt(51.1220, 71.4220, 5L),
                pt(51.1220, 71.4330, 6L)), 300d);
        assertEquals(6, kept.size());
    }

    @Test
    @DisplayName("Прямая линия сохраняется полностью")
    void keepsStraightLine() {
        List<DeviceLocation> kept = TrackMedianOutlierFilter.dropByLocalBaseline(List.of(
                pt(51.1000, 71.4000, 1L),
                pt(51.1030, 71.4000, 2L),
                pt(51.1060, 71.4000, 3L),
                pt(51.1090, 71.4000, 4L),
                pt(51.1120, 71.4000, 5L)), 300d);
        assertEquals(5, kept.size());
    }

    @Test
    @DisplayName("Порог 0 — фильтр отключён (список возвращается как есть)")
    void disabledWhenThresholdZero() {
        List<DeviceLocation> points = List.of(
                pt(51.11835, 71.39985, 1L),
                pt(51.16761, 71.42435, 2L),
                pt(51.10984, 71.42511, 3L));
        assertSame(points, TrackMedianOutlierFilter.dropByLocalBaseline(points, 0d));
    }

    @Test
    @DisplayName("null и короткие списки возвращаются без изменений")
    void nullAndShortLists() {
        assertTrue(TrackMedianOutlierFilter.dropByLocalBaseline(null, 300d).isEmpty());
        List<DeviceLocation> two = List.of(pt(51.1, 71.4, 1L), pt(51.2, 71.5, 2L));
        assertSame(two, TrackMedianOutlierFilter.dropByLocalBaseline(two, 300d));
    }
}
