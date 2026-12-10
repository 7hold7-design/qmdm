package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Скоростной фильтр трека: отброс «телепортов» (грубых фиксов, требующих нереальной скорости).
 * Данные в тестах похожи на инцидент NITec (§0.0.135): точка прыгает на ~7 км за ~2 минуты.
 */
class TrackSpeedFilterTest {

    private static DeviceLocation pt(double lat, double lon, Long ts) {
        DeviceLocation p = new DeviceLocation();
        p.setLat(lat);
        p.setLon(lon);
        p.setTs(ts);
        return p;
    }

    @Test
    @DisplayName("«Телепорт» (~7 км за 2 мин) отбрасывается, реальные точки остаются")
    void teleportIsDropped() {
        DeviceLocation a = pt(51.1520, 71.4100, 1_000L);
        DeviceLocation jump = pt(51.0886, 71.4182, 123_000L);   // +122 с, ~7.1 км ≈ 58 м/с
        DeviceLocation back = pt(51.1521, 71.4101, 301_000L);   // +300 с от a, ~15 м

        List<DeviceLocation> out = TrackSpeedFilter.dropImplausibleSpeeds(List.of(a, jump, back), 55d);

        assertEquals(2, out.size());
        assertEquals(1_000L, out.get(0).getTs());
        assertEquals(301_000L, out.get(1).getTs(), "после выброса якорь — последняя ПРИНЯТАЯ точка");
    }

    @Test
    @DisplayName("Реальное движение (200 м за минуту) сохраняется")
    void plausibleMovementIsKept() {
        List<DeviceLocation> out = TrackSpeedFilter.dropImplausibleSpeeds(
                List.of(pt(51.1500, 71.4100, 0L), pt(51.1518, 71.4100, 60_000L)), 55d);
        assertEquals(2, out.size());
    }

    @Test
    @DisplayName("Нет интервала времени между точками — решение не принимается (обе остаются)")
    void nonPositiveIntervalIsKept() {
        List<DeviceLocation> out = TrackSpeedFilter.dropImplausibleSpeeds(
                List.of(pt(51.1500, 71.4100, 5_000L), pt(51.1501, 71.4100, 5_000L)), 55d);
        assertEquals(2, out.size());
    }

    @Test
    @DisplayName("Точка без времени/координат пропускается, остальные сохраняются")
    void brokenRowsAreSkipped() {
        List<DeviceLocation> out = TrackSpeedFilter.dropImplausibleSpeeds(
                Arrays.asList(pt(51.1500, 71.4100, 0L), null, pt(51.1501, 71.4100, null),
                        pt(51.1502, 71.4100, 60_000L)), 55d);
        assertEquals(2, out.size());
    }

    @Test
    @DisplayName("Пустой/одиночный список не меняется")
    void emptyAndSingle() {
        assertTrue(TrackSpeedFilter.dropImplausibleSpeeds(List.of(), 55d).isEmpty());
        assertEquals(1, TrackSpeedFilter.dropImplausibleSpeeds(List.of(pt(51.15, 71.41, 1L)), 55d).size());
    }

    @Test
    @DisplayName("Неположительный порог → фильтр отключён (телепорт НЕ убирается)")
    void nonPositiveLimitDisablesFilter() {
        DeviceLocation a = pt(51.1520, 71.4100, 1_000L);
        DeviceLocation jump = pt(51.0886, 71.4182, 123_000L);
        DeviceLocation back = pt(51.1521, 71.4101, 301_000L);

        List<DeviceLocation> out = TrackSpeedFilter.dropImplausibleSpeeds(List.of(a, jump, back), 0d);

        assertEquals(3, out.size(), "при отключённом фильтре список не меняется");
    }
}
