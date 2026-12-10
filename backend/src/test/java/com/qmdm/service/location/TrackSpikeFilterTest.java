package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Фильтр одиночных «выбросов» трека: снимает изолированный «язык» GPS, но сохраняет
 * реальный поворот и прямую. Данные — около широты 51° (Казахстан, как на стенде).
 */
class TrackSpikeFilterTest {

    private static DeviceLocation pt(double lat, double lon, long ts) {
        DeviceLocation p = new DeviceLocation();
        p.setLat(lat);
        p.setLon(lon);
        p.setTs(ts);
        return p;
    }

    @Test
    @DisplayName("Порог 0 — фильтр отключён: список возвращается как есть")
    void disabledReturnsSameList() {
        List<DeviceLocation> points = List.of(pt(0, 0, 0L), pt(0, 0.005, 60_000L), pt(0, 0, 120_000L));
        assertSame(points, TrackSpikeFilter.dropIsolatedSpikes(points, 0d));
    }

    @Test
    @DisplayName("null и короткие списки возвращаются без изменений")
    void nullAndShortLists() {
        assertTrue(TrackSpikeFilter.dropIsolatedSpikes(null, 150d).isEmpty());
        List<DeviceLocation> two = List.of(pt(0, 0, 0L), pt(0, 0.01, 60_000L));
        assertSame(two, TrackSpikeFilter.dropIsolatedSpikes(two, 150d));
    }

    @Test
    @DisplayName("Изолированный «язык» (~550 м в сторону и обратно) снимается")
    void dropsIsolatedSpike() {
        DeviceLocation a = pt(51.1600, 71.4300, 0L);
        DeviceLocation spike = pt(51.1650, 71.4300, 60_000L);  // ~556 м на север
        DeviceLocation c = pt(51.1600, 71.4300, 120_000L);     // там же, где A (d(A,C)=0)
        List<DeviceLocation> kept = TrackSpikeFilter.dropIsolatedSpikes(List.of(a, spike, c), 150d);
        assertEquals(2, kept.size());
        assertSame(a, kept.get(0));
        assertSame(c, kept.get(1));
    }

    @Test
    @DisplayName("Реальный поворот (соседние точки далеко) сохраняется")
    void keepsRealCorner() {
        // A→B→C: соседние A и C взаимно ~314 м (> порога) — B не выброс.
        List<DeviceLocation> kept = TrackSpikeFilter.dropIsolatedSpikes(
                List.of(pt(0, 0, 0L), pt(0.002, 0, 60_000L), pt(0.002, 0.002, 120_000L)), 150d);
        assertEquals(3, kept.size());
    }

    @Test
    @DisplayName("Прямая линия сохраняется полностью")
    void keepsStraightLine() {
        List<DeviceLocation> kept = TrackSpikeFilter.dropIsolatedSpikes(
                List.of(pt(0, 0, 0L), pt(0, 0.001, 60_000L), pt(0, 0.002, 120_000L)), 150d);
        assertEquals(3, kept.size());
    }
}
