package com.qmdm.service;

import com.qmdm.config.MdmMetrics;
import com.qmdm.dto.location.DeviceLocationDto;
import com.qmdm.dto.location.SnappedTrackDto;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.DeviceLocation;
import com.qmdm.repository.DeviceLocationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.matching.MapMatchingService;
import com.qmdm.service.matching.MatchedRun;
import com.qmdm.service.matching.MatchedTrack;
import com.qmdm.service.TrackMatchingSettingsService;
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
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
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
    @Mock
    private MapMatchingService mapMatchingService;
    @Mock
    private TrackMatchingSettingsService trackMatchingSettings;
    /** Метрики привязки: сервис вызывает их после каждого запроса к движку. */
    @Mock
    private MdmMetrics metrics;
    @Mock
    private LocationSettingsService locationSettingsService;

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

    // ================= Привязка трека к дорогам (D16a) =================

    private static List<DeviceLocation> twoPoints() {
        long base = FROM.toInstant().toEpochMilli();
        return List.of(
                point("test3", base, 51.10, 71.40),
                point("test3", base + 60_000, 51.11, 71.41));
    }

    private void stubRows(List<DeviceLocation> rows) {
        when(locationRepository.countByDeviceIdAndTsBetween(anyString(), anyLong(), anyLong()))
                .thenReturn((long) rows.size());
        when(locationRepository.findByDeviceIdAndTsBetweenOrderByTsAsc(
                anyString(), anyLong(), anyLong(), any(Pageable.class))).thenReturn(rows);
    }

    @Test
    @DisplayName("Привязка выключена → RAW с причиной, движок не вызывается (никаких 5xx)")
    void snappedReturnsRawWhenDisabled() {
        stubRows(twoPoints());
        when(trackMatchingSettings.isEnabled()).thenReturn(false);

        SnappedTrackDto dto = service.getSnappedTrack("test3", FROM, TO, "driving");

        assertEquals(SnappedTrackDto.SOURCE_RAW, dto.getSource());
        assertNotNull(dto.getReason(), "причина обязательна: панель покажет её администратору");
        assertTrue(dto.getRuns().isEmpty());
        assertEquals("driving", dto.getProfile());
        verify(mapMatchingService, never()).match(any(), anyString(), anyInt());
    }

    @Test
    @DisplayName("Движок не дал привязки → RAW с причиной (панель рисует исходный трек)")
    void snappedReturnsRawWhenEngineEmpty() {
        stubRows(twoPoints());
        when(trackMatchingSettings.isEnabled()).thenReturn(true);
        when(trackMatchingSettings.getMaxRadiusM()).thenReturn(25);
        when(mapMatchingService.match(any(), anyString(), anyInt())).thenReturn(Optional.empty());

        SnappedTrackDto dto = service.getSnappedTrack("test3", FROM, TO, "walking");

        assertEquals(SnappedTrackDto.SOURCE_RAW, dto.getSource());
        assertNotNull(dto.getReason());
        assertEquals("walking", dto.getProfile());
        assertEquals(2, dto.getTotalPoints());
    }

    @Test
    @DisplayName("Движок ответил → SNAPPED: участки, уверенность и профиль уходят панели")
    void snappedReturnsEngineResult() {
        stubRows(twoPoints());
        when(trackMatchingSettings.isEnabled()).thenReturn(true);
        when(trackMatchingSettings.getMaxRadiusM()).thenReturn(25);

        MatchedRun run = new MatchedRun();
        run.setCoords(new ArrayList<>(List.of(new double[]{71.40, 51.10}, new double[]{71.41, 51.11})));
        run.setSpeedKmh(42.0);
        run.setConfidence(0.88);
        MatchedTrack matched = new MatchedTrack();
        matched.getRuns().add(run);
        matched.setMatchedPoints(2);
        matched.setTotalPoints(2);
        matched.setConfidence(0.88);
        when(mapMatchingService.match(any(), anyString(), anyInt())).thenReturn(Optional.of(matched));

        SnappedTrackDto dto = service.getSnappedTrack("test3", FROM, TO, null);

        assertEquals(SnappedTrackDto.SOURCE_SNAPPED, dto.getSource());
        assertEquals("driving", dto.getProfile(), "профиль по умолчанию — авто");
        assertEquals(1, dto.getRuns().size());
        assertEquals(42.0, dto.getRuns().get(0).getSpeedKmh(), 0.0001);
        assertEquals(0.88, dto.getConfidence(), 0.0001);
        assertEquals(2, dto.getMatchedPoints());
        assertNotNull(dto.getFrom());
        assertNotNull(dto.getTo());
    }

    @Test
    @DisplayName("Плотный трек: уверенность движка 0, но привязка годится — решает доля точек")
    void snappedAcceptsDenseTrackWithZeroConfidence() {
        stubRows(points(40));
        when(trackMatchingSettings.isEnabled()).thenReturn(true);
        when(trackMatchingSettings.getMaxRadiusM()).thenReturn(25);
        when(mapMatchingService.match(any(), anyString(), anyInt()))
                .thenReturn(Optional.of(matched(36, 40, 0.0)));

        SnappedTrackDto dto = service.getSnappedTrack("test3", FROM, TO, "driving");

        assertEquals(SnappedTrackDto.SOURCE_SNAPPED, dto.getSource(),
                "OSRM занижает confidence на плотных треках (измерено на стенде 2026-11-28): "
                        + "гейт по уверенности выключил бы привязку на реальных данных");
        assertEquals(36, dto.getMatchedPoints());
        assertEquals(40, dto.getTotalPoints());
        assertEquals(0.0, dto.getConfidence(), 0.0001, "уверенность отдаётся как есть — она информационная");
    }

    @Test
    @DisplayName("Большая часть трека вне дорог → RAW с причиной, линия не рисуется")
    void snappedRejectsLowMatchedFraction() {
        stubRows(points(100));
        when(trackMatchingSettings.isEnabled()).thenReturn(true);
        when(trackMatchingSettings.getMaxRadiusM()).thenReturn(25);
        when(mapMatchingService.match(any(), anyString(), anyInt()))
                .thenReturn(Optional.of(matched(3, 100, 0.9)));

        SnappedTrackDto dto = service.getSnappedTrack("test3", FROM, TO, "driving");

        assertEquals(SnappedTrackDto.SOURCE_RAW, dto.getSource());
        assertTrue(dto.getRuns().isEmpty(), "рисовать «привязано 3 из 100» нельзя");
        assertTrue(dto.getReason().contains("мало точек"), dto.getReason());
        assertTrue(dto.getReason().contains("3 из 100"), dto.getReason());
    }

    @Test
    @DisplayName("Порог доли точек: ровно половина — показываем, меньше — исходный трек")
    void snappedMatchedFractionBoundary() {
        stubRows(points(10));
        when(trackMatchingSettings.isEnabled()).thenReturn(true);
        when(trackMatchingSettings.getMaxRadiusM()).thenReturn(25);
        when(mapMatchingService.match(any(), anyString(), anyInt()))
                .thenReturn(Optional.of(matched(5, 10, 0.4)));

        assertEquals(SnappedTrackDto.SOURCE_SNAPPED,
                service.getSnappedTrack("test3", FROM, TO, "walking").getSource(),
                "граничное значение включается в показ");

        when(mapMatchingService.match(any(), anyString(), anyInt()))
                .thenReturn(Optional.of(matched(4, 10, 0.4)));

        assertEquals(SnappedTrackDto.SOURCE_RAW,
                service.getSnappedTrack("test3", FROM, TO, "driving").getSource());
    }

    @Test
    @DisplayName("Пустой ответ движка (0 точек) → привязки нет, деления на ноль нет")
    void matchedFractionHandlesEmptyTrack() {
        assertEquals(0d, LocationService.matchedFraction(null), 0.0001);
        assertEquals(0d, LocationService.matchedFraction(matched(0, 0, 0.0)), 0.0001);
    }

    /**
     * Привязка: {@code matched} точек из {@code total} при заданной уверенности.
     * Участок присутствует — как в настоящем ответе движка.
     */
    private static MatchedTrack matched(int matchedPoints, int totalPoints, double confidence) {
        MatchedRun run = new MatchedRun();
        run.setCoords(new ArrayList<>(List.of(new double[]{71.40, 51.10}, new double[]{71.41, 51.11})));
        run.setSpeedKmh(30.0);
        run.setConfidence(confidence);
        MatchedTrack matched = new MatchedTrack();
        matched.getRuns().add(run);
        matched.setMatchedPoints(matchedPoints);
        matched.setTotalPoints(totalPoints);
        matched.setConfidence(confidence);
        return matched;
    }

    /** {@code count} точек внутри проверяемого периода: счётчики теста совпадают с реальностью. */
    private static List<DeviceLocation> points(int count) {
        List<DeviceLocation> result = new ArrayList<>();
        long ts = FROM.toInstant().toEpochMilli() + 60_000L;
        for (int i = 0; i < count; i++) {
            result.add(point("test3", ts + i * 60_000L, 51.10 + i * 0.0001, 71.40 + i * 0.0001));
        }
        return result;
    }

    @Test
    @DisplayName("Некорректный профиль из запроса не уходит в движок как есть (нормализация)")
    void snappedNormalizesProfile() {
        stubRows(twoPoints());
        when(trackMatchingSettings.isEnabled()).thenReturn(true);
        when(trackMatchingSettings.getMaxRadiusM()).thenReturn(25);
        when(mapMatchingService.match(any(), anyString(), anyInt())).thenReturn(Optional.empty());

        SnappedTrackDto dto = service.getSnappedTrack("test3", FROM, TO, "DRIVING; rm -rf /");

        assertEquals("driving", dto.getProfile());
    }

    @Test
    @DisplayName("Точек меньше двух → RAW: привязывать линию из одной точки нечего")
    void snappedRequiresTwoPoints() {
        stubRows(List.of(point("test3", 1L, 51.10, 71.40)));
        when(trackMatchingSettings.isEnabled()).thenReturn(true);

        SnappedTrackDto dto = service.getSnappedTrack("test3", FROM, TO, "driving");

        assertEquals(SnappedTrackDto.SOURCE_RAW, dto.getSource());
        assertEquals(1, dto.getTotalPoints());
        verify(mapMatchingService, never()).match(any(), anyString(), anyInt());
    }

    @Test
    @DisplayName("Границы периода у привязки проверяются так же строго, как у трека")
    void snappedRejectsReversedRange() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.getSnappedTrack("test3", TO, FROM, "driving"));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(mapMatchingService, never()).match(any(), anyString(), anyInt());
    }

    // ================= Метаданные фикса (Этап C, миграция V36) =================

    @Test
    @DisplayName("Точность фикса: мусор отбрасывается, корректная — округляется до 0.1 м")
    void sanitizesAccuracy() {
        assertNull(LocationService.sanitizeAccuracy(null));
        assertNull(LocationService.sanitizeAccuracy(0d), "ноль означает «точность неизвестна», а не идеальный фикс");
        assertNull(LocationService.sanitizeAccuracy(-5d));
        assertNull(LocationService.sanitizeAccuracy(Double.NaN));
        assertNull(LocationService.sanitizeAccuracy(Double.POSITIVE_INFINITY));
        assertNull(LocationService.sanitizeAccuracy(LocationService.MAX_ACCURACY_M + 1d));

        assertEquals(12.4d, LocationService.sanitizeAccuracy(12.44d), 0.0001);
        assertEquals(3.0d, LocationService.sanitizeAccuracy(3d), 0.0001);
    }

    @Test
    @DisplayName("Скорость провайдера: отрицательная и нефизичная отбрасываются")
    void sanitizesSpeed() {
        assertNull(LocationService.sanitizeSpeed(null));
        assertNull(LocationService.sanitizeSpeed(-1d));
        assertNull(LocationService.sanitizeSpeed(LocationService.MAX_SPEED_MS + 0.1d));
        assertNull(LocationService.sanitizeSpeed(Double.NaN));

        assertEquals(0d, LocationService.sanitizeSpeed(0d), 0.0001, "стоящее устройство — это 0, а не «нет данных»");
        assertEquals(13.89d, LocationService.sanitizeSpeed(13.888d), 0.01);
    }

    @Test
    @DisplayName("Курс: приводится к [0, 360), а не отбрасывается")
    void sanitizesBearing() {
        assertNull(LocationService.sanitizeBearing(null));
        assertNull(LocationService.sanitizeBearing(Double.NaN));

        assertEquals(0d, LocationService.sanitizeBearing(0d), 0.0001);
        assertEquals(330d, LocationService.sanitizeBearing(-30d), 0.0001);
        assertEquals(30d, LocationService.sanitizeBearing(390d), 0.0001);
        assertEquals(0d, LocationService.sanitizeBearing(360d), 0.0001, "360° — тот же север, что 0°");
    }
}
