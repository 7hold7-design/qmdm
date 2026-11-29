package com.qmdm.service.matching;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.model.DeviceLocation;
import com.qmdm.service.TrackMatchingSettingsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты клиента привязки к дорогам ({@link OsrmMapMatchingService}).
 *
 * <p>Проверяется именно то, что <b>можно проверить без сети</b>: разбор ответа движка
 * (включая «плохие» ответы), подготовка входа ({@code timestamps} обязаны быть строго
 * возрастающими), нарезка трека и форма URL. Поведение на живом OSRM проверяется
 * прогоном на стенде — но ошибки формата не должны доходить до стенда.
 */
class OsrmMapMatchingServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private static DeviceLocation point(long ts, double lat, double lon) {
        DeviceLocation e = new DeviceLocation();
        e.setDeviceId("RF8N90KMN9J");
        e.setTs(ts);
        e.setLat(lat);
        e.setLon(lon);
        return e;
    }

    private static final String OK_RESPONSE = """
            {
              "code": "Ok",
              "matchings": [
                {
                  "confidence": 0.93,
                  "geometry": {"type": "LineString",
                    "coordinates": [[76.9001, 43.2001], [76.9051, 43.2051]]},
                  "legs": [
                    {"annotation": {"distance": [400.0, 100.0], "duration": [36.0, 9.0]}}
                  ]
                },
                {
                  "confidence": 0.55,
                  "geometry": {"type": "LineString",
                    "coordinates": [[76.9101, 43.2101], [76.9151, 43.2151]]},
                  "legs": [
                    {"annotation": {"distance": [250.0], "duration": [90.0]}}
                  ]
                }
              ],
              "tracepoints": [
                {"matchings_index": 0, "waypoint_index": 0, "location": [76.9, 43.2]},
                {"matchings_index": 0, "waypoint_index": 1, "location": [76.905, 43.205]},
                null,
                {"matchings_index": 1, "waypoint_index": 0, "location": [76.91, 43.21]}
              ]
            }
            """;

    @Test
    @DisplayName("Корректный ответ: участки, средняя скорость, уверенность и число привязанных точек")
    void parsesOkResponse() {
        Optional<MatchedTrack> parsed = OsrmMapMatchingService.parse(OK_RESPONSE, mapper);

        assertTrue(parsed.isPresent());
        MatchedTrack track = parsed.orElseThrow();

        assertEquals(2, track.getRuns().size(), "две привязки (gaps=split)");
        assertEquals(4, track.getTotalPoints());
        assertEquals(3, track.getMatchedPoints(), "null-tracepoint — точка вне дорожной сети");
        // Уверенность берётся по слабейшему участку: линии нельзя доверять больше, чем ей.
        assertEquals(0.55, track.getConfidence(), 0.0001);

        MatchedRun first = track.getRuns().get(0);
        assertEquals(2, first.getCoords().size());
        assertEquals(76.9001, first.getCoords().get(0)[0], 0.000001, "порядок GeoJSON: lon, lat");
        assertEquals(43.2001, first.getCoords().get(0)[1], 0.000001);
        // 500 м за 45 с = 11.1 м/с ≈ 40 км/ч
        assertEquals(40.0, first.getSpeedKmh(), 0.5);

        MatchedRun second = track.getRuns().get(1);
        // 250 м за 90 с ≈ 10 км/ч
        assertEquals(10.0, second.getSpeedKmh(), 0.5);
        assertEquals(0.55, second.getConfidence(), 0.0001);
    }

    @Test
    @DisplayName("Код ответа не Ok → привязки нет (без исключения)")
    void parsesErrorCodeAsEmpty() {
        assertTrue(OsrmMapMatchingService.parse(
                "{\"code\": \"NoMatch\", \"message\": \"Could not match the trace.\"}", mapper).isEmpty());
    }

    @Test
    @DisplayName("Обрезанный/битый JSON → привязки нет (fail-soft, не 500 для панели)")
    void parsesMalformedJsonAsEmpty() {
        assertTrue(OsrmMapMatchingService.parse("{ \"code\": \"Ok\", \"matchings\": [", mapper).isEmpty());
        assertTrue(OsrmMapMatchingService.parse("", mapper).isEmpty());
    }

    @Test
    @DisplayName("Пустые привязки → привязки нет (дорога не найдена)")
    void parsesEmptyMatchingsAsEmpty() {
        assertTrue(OsrmMapMatchingService.parse(
                "{\"code\": \"Ok\", \"matchings\": [], \"tracepoints\": [null, null]}", mapper).isEmpty());
    }

    @Test
    @DisplayName("Одинаковые метки времени и «назад» по времени отсеиваются: timestamps обязаны возрастать")
    void deduplicatesTimestamps() {
        List<DeviceLocation> input = List.of(
                point(1000L, 43.20, 76.90),
                point(1000L, 43.21, 76.91),   // тот же ts — движок такое отвергает
                point(2000L, 43.22, 76.92),
                point(1500L, 43.23, 76.93));  // «назад» по времени — тоже недопустимо

        List<DeviceLocation> result = OsrmMapMatchingService.strictlyIncreasing(input);

        assertEquals(2, result.size());
        assertEquals(1000L, result.get(0).getTs());
        assertEquals(2000L, result.get(1).getTs());
    }

    @Test
    @DisplayName("Нарезка трека: части идут с перехлёстом в одну точку (границы не рвутся)")
    void chunksWithOverlap() {
        List<DeviceLocation> points = new ArrayList<>();
        for (int i = 0; i < 5; i++) points.add(point(1000L + i, 43.2, 76.9));

        List<List<DeviceLocation>> chunks = OsrmMapMatchingService.chunks(points, 2);

        assertEquals(4, chunks.size());
        assertEquals(List.of(1000L, 1001L), tsOf(chunks.get(0)));
        assertEquals(List.of(1001L, 1002L), tsOf(chunks.get(1)), "перехлёст 1 точка");
        assertEquals(List.of(1003L, 1004L), tsOf(chunks.get(3)));
        // Одна точка — привязывать нечего.
        assertTrue(OsrmMapMatchingService.chunks(List.of(point(1000L, 43.2, 76.9)), 2).isEmpty());
    }

    private static List<Long> tsOf(List<DeviceLocation> points) {
        List<Long> result = new ArrayList<>();
        for (DeviceLocation p : points) result.add(p.getTs());
        return result;
    }

    @Test
    @DisplayName("URL запроса: профиль, координаты lon/lat, timestamps в секундах и радиусы")
    void buildsMatchUri() {
        OsrmMapMatchingService service = new OsrmMapMatchingService(
                mapper, new TrackMatchingSettingsService(null));
        List<DeviceLocation> chunk = List.of(
                point(1_700_000_000_000L, 43.2001, 76.9001),
                point(1_700_000_060_000L, 43.2051, 76.9051));

        String url = service.buildUri("http://osrm-car:5000/", "driving", chunk, 25).toString();

        assertTrue(url.startsWith("http://osrm-car:5000/match/v1/car/"), url);
        assertTrue(url.contains("76.900100,43.200100;76.905100,43.205100"), url);
        assertTrue(url.contains("timestamps=1700000000;1700000060"), url);
        assertTrue(url.contains("radiuses=25;25"), url);
        assertTrue(url.contains("gaps=split"), "разрывы должны приходить отдельными привязками");
        assertTrue(url.contains("annotations=true"), "скорость участка берётся из аннотаций");
        assertFalse(url.contains("//match"), "двойной слэш после базового адреса недопустим");
    }

    @Test
    @DisplayName("Радиус поиска дороги = точность фикса, зажатая в [5, настройка]")
    void radiusComesFromAccuracy() {
        DeviceLocation accurate = point(1000L, 43.2, 76.9);
        accurate.setAccuracy(12.0);
        assertEquals(12, OsrmMapMatchingService.radiusFor(accurate, 25));

        DeviceLocation poorFix = point(1000L, 43.2, 76.9);
        poorFix.setAccuracy(300.0);
        assertEquals(25, OsrmMapMatchingService.radiusFor(poorFix, 25),
                "настройка — верхняя граница: иначе точка «прилипнет» через полгорода");

        DeviceLocation exactFix = point(1000L, 43.2, 76.9);
        exactFix.setAccuracy(1.0);
        assertEquals(5, OsrmMapMatchingService.radiusFor(exactFix, 25),
                "минимум — чтобы точная точка не считалась частью дворового проезда");

        DeviceLocation unknownFix = point(1000L, 43.2, 76.9);
        assertEquals(25, OsrmMapMatchingService.radiusFor(unknownFix, 25),
                "точность неизвестна — решает движок в пределах настройки");
    }

    @Test
    @DisplayName("Склейка частей: «привязано» — это точки трека, а не вершины линии")
    void mergeCountsPointsNotVertices() {
        MatchedTrack first = part(40, 50, 0.9);
        MatchedTrack second = part(25, 30, 0.6);

        MatchedTrack merged = OsrmMapMatchingService.mergeParts(List.of(first, second), 65);

        assertEquals(2, merged.getRuns().size(), "участки обеих частей сохраняются");
        assertEquals(65, merged.getTotalPoints());
        assertEquals(65, merged.getMatchedPoints(),
                "40 + 25: вершины линии (50 + 30) в счёт не идут — иначе выходит «692 из 181»");
        assertTrue(merged.getMatchedPoints() <= merged.getTotalPoints(),
                "«привязано» не может быть больше, чем точек в треке");
        assertEquals(0.6, merged.getConfidence(), 0.0001, "уверенность — минимум по частям");
        assertFalse(OsrmMapMatchingService.mergeParts(List.of(), 10).hasRuns(),
                "пустой ответ движка — привязки нет (панель покажет исходный трек)");
    }

    /** Часть ответа движка: {@code matched} привязанных точек и линия из {@code vertices} вершин. */
    private static MatchedTrack part(int matched, int vertices, double confidence) {
        MatchedRun run = new MatchedRun();
        for (int i = 0; i < vertices; i++) {
            run.getCoords().add(new double[]{76.9 + i * 0.0001, 43.2});
        }
        MatchedTrack track = new MatchedTrack();
        track.getRuns().add(run);
        track.setMatchedPoints(matched);
        track.setTotalPoints(matched);
        track.setConfidence(confidence);
        return track;
    }

    @Test
    @DisplayName("URL несёт индивидуальный радиус для каждой точки (точность фикса, Этап C)")
    void buildsUriWithPerPointRadiuses() {
        OsrmMapMatchingService service = new OsrmMapMatchingService(
                mapper, new TrackMatchingSettingsService(null));
        DeviceLocation withAccuracy = point(1_700_000_000_000L, 43.2, 76.9);
        withAccuracy.setAccuracy(8.0);
        DeviceLocation withoutAccuracy = point(1_700_000_060_000L, 43.21, 76.91);

        String url = service.buildUri("http://osrm-car:5000", "driving",
                List.of(withAccuracy, withoutAccuracy), 25).toString();

        assertTrue(url.contains("radiuses=8;25"), url);
    }

    @Test
    @DisplayName("Профиль панели переводится в имя профиля движка (driving→car, walking→foot)")
    void mapsPanelProfileToEngineProfile() {
        assertEquals("car", OsrmMapMatchingService.engineProfile("driving"));
        assertEquals("foot", OsrmMapMatchingService.engineProfile("walking"));
        assertEquals("car", OsrmMapMatchingService.engineProfile("unknown"),
                "неизвестный профиль не должен приводить к 404 движка");
        assertEquals("car", OsrmMapMatchingService.engineProfile(null));
    }

    @Test
    @DisplayName("Пешеходный трек уходит на датасет foot (в URL — имя профиля движка)")
    void walkingProfileUsesFootDataset() {
        OsrmMapMatchingService service = new OsrmMapMatchingService(
                mapper, new TrackMatchingSettingsService(null));
        List<DeviceLocation> chunk = List.of(
                point(1_700_000_000_000L, 43.2, 76.9),
                point(1_700_000_060_000L, 43.21, 76.91));

        String url = service.buildUri("http://osrm-foot:5000", "walking", chunk, 25).toString();

        assertTrue(url.startsWith("http://osrm-foot:5000/match/v1/foot/"), url);
    }
}
