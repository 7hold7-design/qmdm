package com.qmdm.service;

import com.qmdm.dto.location.DeviceLocationDto;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.DeviceLocation;
import com.qmdm.repository.DeviceLocationRepository;
import com.qmdm.repository.DeviceRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты трека геолокации ({@link LocationService#getTrack}).
 *
 * <p>Границы периода приходят из query-параметров панели, т.е. являются
 * недоверенным вводом пользователя: их обязательно валидировать
 * ({@code 02-server-backend.md} §2, {@code 04-security-mdm.md} §2).
 * Проверяются также прореживание (DoS-защита) и порядок точек по {@code ts}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LocationServiceTest {

    @Mock
    private DeviceLocationRepository locationRepository;
    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private DomainEventPublisher eventPublisher;

    @InjectMocks
    private LocationService service;

    private static final OffsetDateTime FROM =
            OffsetDateTime.of(2026, 11, 14, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime TO =
            OffsetDateTime.of(2026, 11, 15, 0, 0, 0, 0, ZoneOffset.UTC);

    private static DeviceLocation point(String deviceId, long ts, double lat, double lon) {
        DeviceLocation e = new DeviceLocation();
        e.setDeviceId(deviceId);
        e.setTs(ts);
        e.setLat(lat);
        e.setLon(lon);
        return e;
    }

    @Test
    @DisplayName("from > to → 400, в БД не обращаемся")
    void rejectsReversedRange() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.getTrack("test3", TO, FROM, 1000));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(locationRepository, never())
                .countByDeviceIdAndTsBetween(anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("null-границы → 400 (параметры обязательны)")
    void rejectsNullBounds() {
        assertThrows(ResponseStatusException.class,
                () -> service.getTrack("test3", null, TO, 1000));
        assertThrows(ResponseStatusException.class,
                () -> service.getTrack("test3", FROM, null, 1000));
    }

    @Test
    @DisplayName("Период шире MAX_TRACK_WINDOW_DAYS суток → 400")
    void rejectsTooWideWindow() {
        OffsetDateTime far = FROM.plusDays(LocationService.MAX_TRACK_WINDOW_DAYS + 1L);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.getTrack("test3", FROM, far, 1000));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    @DisplayName("Нет точек за период → пустой список")
    void returnsEmptyWhenNoPoints() {
        when(locationRepository.countByDeviceIdAndTsBetween(anyString(), anyLong(), anyLong()))
                .thenReturn(0L);

        assertTrue(service.getTrack("test3", FROM, TO, 1000).isEmpty());
        verify(locationRepository, never())
                .findByDeviceIdAndTsBetweenOrderByTsAsc(anyString(), anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("Точек меньше maxPoints → отдаём все, порядок ts по возрастанию")
    void returnsAllPointsInAscendingOrder() {
        long base = FROM.toInstant().toEpochMilli();
        List<DeviceLocation> rows = List.of(
                point("test3", base, 51.10, 71.40),
                point("test3", base + 60_000, 51.11, 71.41),
                point("test3", base + 120_000, 51.12, 71.42));
        when(locationRepository.countByDeviceIdAndTsBetween(anyString(), anyLong(), anyLong()))
                .thenReturn(3L);
        when(locationRepository.findByDeviceIdAndTsBetweenOrderByTsAsc(
                anyString(), anyLong(), anyLong(), any(Pageable.class))).thenReturn(rows);

        List<DeviceLocationDto> track = service.getTrack("test3", FROM, TO, 1000);

        assertEquals(3, track.size());
        assertEquals(51.10, track.get(0).getLat());
        assertEquals(51.12, track.get(2).getLat());
        // Порядок возрастания сохраняется (линия трека рисуется от старой точки к новой).
        assertTrue(track.get(0).getTs() < track.get(2).getTs());
    }

    @Test
    @DisplayName("Точек больше maxPoints → прореживание, границы периода сохраняются")
    void downsamplesWhenTooManyPoints() {
        int total = 500;
        long base = FROM.toInstant().toEpochMilli();
        List<DeviceLocation> rows = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            rows.add(point("test3", base + i * 1000L, 51.0 + i * 0.001, 71.4));
        }
        when(locationRepository.countByDeviceIdAndTsBetween(anyString(), anyLong(), anyLong()))
                .thenReturn((long) total);
        when(locationRepository.findByDeviceIdAndTsBetweenOrderByTsAsc(
                anyString(), anyLong(), anyLong(), any(Pageable.class))).thenReturn(rows);

        List<DeviceLocationDto> track = service.getTrack("test3", FROM, TO, 50);

        assertTrue(track.size() <= 50, "прореженный трек не должен превышать maxPoints");
        assertEquals(rows.get(0).getTs(), track.get(0).getTs(), "первая точка периода сохраняется");
        assertEquals(rows.get(total - 1).getTs(), track.get(track.size() - 1).getTs(),
                "последняя точка периода сохраняется");
    }

    @Test
    @DisplayName("maxPoints клампится: в репозиторий уходит корректный запрос")
    void clampsMaxPointsLow() {
        when(locationRepository.countByDeviceIdAndTsBetween(anyString(), anyLong(), anyLong()))
                .thenReturn(10L);
        when(locationRepository.findByDeviceIdAndTsBetweenOrderByTsAsc(
                anyString(), anyLong(), anyLong(), any(Pageable.class)))
                .thenReturn(List.of(point("test3", 1L, 51.0, 71.4),
                                    point("test3", 2L, 51.0, 71.4)));

        assertNotNull(service.getTrack("test3", FROM, TO, 0));
        verify(locationRepository).findByDeviceIdAndTsBetweenOrderByTsAsc(
                eq("test3"), anyLong(), anyLong(), any(Pageable.class));
    }
}
