package com.qmdm.service.matching;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.model.DeviceLocation;
import com.qmdm.service.TrackMatchingSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Привязка трека к дорогам через <b>собственный</b> OSRM ({@code match/v1}).
 *
 * <p><b>Почему собственный движок</b> (решение владельца): координаты устройств — это
 * перемещения сотрудников, поэтому они не должны покидать периметр
 * ({@code 04-security-mdm.md} §7). Адреса движков приходят из окружения
 * ({@code QMDM_OSRM_CAR_URL}/{@code ..._FOOT_URL}), наружу порты не публикуются.
 *
 * <p><b>Что важно в работе с OSRM (проверяемые факты API):</b>
 * <ul>
 *   <li>{@code timestamps} обязаны быть <b>строго возрастающими</b> — одинаковые метки
 *       времени движок отвергает, поэтому дубликаты отсеиваются заранее;</li>
 *   <li>число координат в одном запросе ограничено ({@code --max-matching-size}),
 *       поэтому длинный трек режется на части с перехлёстом в одну точку;</li>
 *   <li>{@code gaps=split} возвращает несколько привязок: точка вне дорожной сети
 *       разрывает маршрут — это и есть честное «здесь данных нет»;</li>
 *   <li>{@code annotations=true} даёт длины/времена по рёбрам, из них считается средняя
 *       скорость участка для раскраски линии.</li>
 * </ul>
 *
 * <p><b>Fail-soft.</b> Любая проблема (нет адреса, таймаут, не-200, неожиданный формат)
 * приводит к {@link Optional#empty()} и предупреждению в лог. Адрес движка в лог не
 * пишется: это параметр контура.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OsrmMapMatchingService implements MapMatchingService {

    /**
     * Верхняя граница координат в одном запросе. Держим заметно ниже предела URL у
     * HTTP-сервера OSRM (~8 КБ): 100 координат ≈ 2 КБ URL.
     */
    static final int MAX_URL_COORDS = 100;

    /** Предел вершин на участок: защита панели от «полотно на 20 000 точек». */
    static final int MAX_RUN_COORDS = 5_000;

    /**
     * Минимальный радиус поиска дороги (метры): точнее точки «прилипали» бы к случайной
     * дороге рядом, включая дворовые проезды.
     */
    static final int MIN_RADIUS_M = 5;

    /**
     * Имена профилей в URL движка.
     *
     * <p><b>Почему нужен перевод.</b> Панель оперирует семантикой (`driving`/`walking`), а
     * OSRM берёт имя профиля <b>из датасета</b> (`car.lua` → `car`, `foot.lua` → `foot`):
     * опции `--profile` у `osrm-routed` нет (проверено на образе — `unrecognised option`).
     * Поэтому перевод живёт здесь, рядом с построением URL, а не в настройках панели:
     * это соглашение движка, а не пользовательский параметр.
     */
    static final Map<String, String> ENGINE_PROFILES = Map.of(
            TrackMatchingSettingsService.PROFILE_DRIVING, "car",
            TrackMatchingSettingsService.PROFILE_WALKING, "foot");

    private final ObjectMapper objectMapper;
    private final TrackMatchingSettingsService settingsService;

    /** Сколько координат за один запрос (настраивается, ограничено {@link #MAX_URL_COORDS}). */
    @Value("${qmdm.map-matching.chunk-size:100}")
    private int chunkSize;

    /** Таймаут запроса к движку: привязка — интерактивная операция панели. */
    @Value("${qmdm.map-matching.timeout-ms:5000}")
    private int timeoutMs;

    /** HTTP-клиент создаётся лениво: при выключенной привязке он не нужен вовсе. */
    private volatile HttpClient httpClient;

    @Override
    public Optional<MatchedTrack> match(List<DeviceLocation> points, String profile, int maxRadiusM) {
        if (points == null || points.size() < 2) return Optional.empty();

        String baseUrl = settingsService.engineUrl(profile);
        if (baseUrl == null || baseUrl.isBlank()) {
            log.debug("Map matching skipped: engine URL is not configured for profile {}", profile);
            return Optional.empty();
        }

        List<DeviceLocation> increasing = strictlyIncreasing(points);
        if (increasing.size() < 2) {
            log.debug("Map matching skipped: less than two points with distinct timestamps");
            return Optional.empty();
        }

        int size = Math.max(2, Math.min(chunkSize, MAX_URL_COORDS));
        List<MatchedTrack> parts = new ArrayList<>();
        for (List<DeviceLocation> chunk : chunks(increasing, size)) {
            requestChunk(baseUrl, profile, chunk, maxRadiusM).ifPresent(parts::add);
        }

        MatchedTrack merged = mergeParts(parts, increasing.size());
        if (!merged.hasRuns()) {
            log.info("Map matching produced no runs: device track did not snap to roads (profile={}, points={})",
                    profile, increasing.size());
            return Optional.empty();
        }
        return Optional.of(merged);
    }

    /**
     * Склейка ответов движка по частям трека.
     *
     * <p><b>Привязанные точки считаются суммой по частям, а не числом вершин линии.</b>
     * OSRM отдаёт геометрию, раздробленную на десятки вершин на один сегмент дороги,
     * поэтому подсчёт «по вершинам» давал числа вида «привязано 692 из 181» — цифру,
     * которой нельзя верить (найдено прогоном на стенде, 2026-11-28). Уверенность берётся
     * минимумом: линия целиком не может быть надёжнее своего слабейшего участка.
     */
    static MatchedTrack mergeParts(List<MatchedTrack> parts, int totalPoints) {
        MatchedTrack merged = new MatchedTrack();
        merged.setTotalPoints(totalPoints);
        double minConfidence = 1.0;
        int matchedPoints = 0;
        for (MatchedTrack part : parts) {
            if (part == null) continue;
            merged.getRuns().addAll(part.getRuns());
            matchedPoints += part.getMatchedPoints();
            minConfidence = Math.min(minConfidence, part.getConfidence());
        }
        merged.setMatchedPoints(matchedPoints);
        merged.setConfidence(minConfidence);
        return merged;
    }

    /**
     * Отсеивает точки с неуникальными метками времени.
     *
     * <p>OSRM требует <b>строго</b> возрастающие {@code timestamps}: при равных метках
     * движок возвращает ошибку, и весь трек остался бы без привязки. Клиент может
     * прислать несколько точек с одним {@code ts} (например, при дозаписи), поэтому
     * дубликаты убираются здесь — это защита от «всё или ничего».
     */
    static List<DeviceLocation> strictlyIncreasing(List<DeviceLocation> points) {
        List<DeviceLocation> result = new ArrayList<>(points.size());
        Long previousTs = null;
        for (DeviceLocation point : points) {
            if (point == null || point.getTs() == null || point.getLat() == null || point.getLon() == null) continue;
            if (previousTs != null && point.getTs() <= previousTs) continue;
            result.add(point);
            previousTs = point.getTs();
        }
        return result;
    }

    /**
     * Режет трек на части с перехлёстом в одну точку.
     *
     * <p>Перехлёст нужен, чтобы граница частей не превращалась в разрыв: последняя точка
     * предыдущей части является первой точкой следующей, поэтому привязки стыкуются.
     */
    static List<List<DeviceLocation>> chunks(List<DeviceLocation> points, int size) {
        List<List<DeviceLocation>> result = new ArrayList<>();
        if (points.isEmpty() || size < 2) return result;
        int start = 0;
        while (start < points.size() - 1) {
            int end = Math.min(start + size, points.size());
            result.add(new ArrayList<>(points.subList(start, end)));
            if (end == points.size()) break;
            start = end - 1;
        }
        return result;
    }

    /**
     * Радиус поиска дороги для одной точки.
     *
     * <p><b>Почему из точности фикса.</b> У каждой точки своя погрешность: у фикса по
     * Wi-Fi это сотни метров, у спутникового — единицы. Единый радиус либо «притягивал» бы
     * плохие точки к случайной дороге, либо отбрасывал хорошие. Поэтому радиус = точность,
     * зажатая в {@code [MIN_RADIUS_M, maxRadiusM]} (верхняя граница — настройка панели:
     * она защищает от «прилипания» через полгорода).
     *
     * <p>Точность неизвестна (старое устройство) — берём серверный максимум: пусть решает
     * движок, а не выдуманное число.
     */
    static int radiusFor(DeviceLocation point, int maxRadiusM) {
        int max = Math.max(MIN_RADIUS_M, maxRadiusM);
        Double accuracy = point == null ? null : point.getAccuracy();
        if (accuracy == null || !Double.isFinite(accuracy) || accuracy <= 0d) return max;
        int requested = (int) Math.ceil(accuracy);
        return Math.min(Math.max(requested, MIN_RADIUS_M), max);
    }

    /**
     * Семантический профиль панели → имя профиля движка ({@code driving} → {@code car}).
     * Неизвестное значение трактуется как «авто»: панель никогда не получит 404 из-за
     * опечатки в профиле.
     */
    static String engineProfile(String profile) {
        // null — явная проверка: у неизменяемой Map.of() вызов get(null) бросает NPE,
        // а «нет профиля» должно означать «профиль по умолчанию», а не падение.
        if (profile == null) return "car";
        return ENGINE_PROFILES.getOrDefault(profile, "car");
    }

    /** Один запрос к движку: любая ошибка — «привязки нет», а не исключение наружу. */
    private Optional<MatchedTrack> requestChunk(String baseUrl, String profile,
                                                List<DeviceLocation> chunk, int maxRadiusM) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(buildUri(baseUrl, profile, chunk, maxRadiusM))
                    .timeout(Duration.ofMillis(Math.max(500, timeoutMs)))
                    .GET()
                    .build();

            HttpResponse<String> response = client().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("Map matching engine responded with status {} (profile={}, points={})",
                        response.statusCode(), profile, chunk.size());
                return Optional.empty();
            }
            Optional<MatchedTrack> parsed = parse(response.body(), objectMapper);
            parsed.ifPresent(track -> track.getRuns().forEach(OsrmMapMatchingService::capRunSize));
            return parsed;
        } catch (InterruptedException ex) {
            // Прерывание не «проглатываем»: восстанавливаем флаг потока.
            Thread.currentThread().interrupt();
            log.warn("Map matching interrupted (profile={})", profile);
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("Map matching request failed (profile={}): {}", profile, ex.getMessage());
            return Optional.empty();
        }
    }

    /** URL запроса {@code match/v1} (координаты, метки времени и радиусы — через «;»). */
    URI buildUri(String baseUrl, String profile, List<DeviceLocation> chunk, int maxRadiusM) {
        StringBuilder coords = new StringBuilder();
        StringBuilder timestamps = new StringBuilder();
        StringBuilder radiuses = new StringBuilder();
        for (int i = 0; i < chunk.size(); i++) {
            DeviceLocation point = chunk.get(i);
            if (i > 0) {
                coords.append(';');
                timestamps.append(';');
                radiuses.append(';');
            }
            // 6 знаков после запятой ≈ 0.1 м: точность GPS ниже, а URL короче.
            coords.append(String.format(Locale.ROOT, "%.6f,%.6f", point.getLon(), point.getLat()));
            timestamps.append(point.getTs() / 1000L);
            radiuses.append(radiusFor(point, maxRadiusM));
        }
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return URI.create(base + "/match/v1/" + engineProfile(profile) + "/" + coords
                + "?geometries=geojson&overview=full&annotations=true&gaps=split"
                + "&timestamps=" + timestamps + "&radiuses=" + radiuses);
    }

    /**
     * Разбирает ответ OSRM.
     *
     * <p>Статический и без сети — чтобы поведение на «плохих» ответах (ошибка движка,
     * пустые привязки, обрезанный JSON) проверялось unit-тестом, а не только на живом
     * движке.
     */
    static Optional<MatchedTrack> parse(String json, ObjectMapper mapper) {
        try {
            JsonNode root = mapper.readTree(json);
            if (root == null || !"Ok".equals(root.path("code").asText())) {
                log.debug("Map matching engine returned code '{}'",
                        root == null ? "null" : root.path("code").asText());
                return Optional.empty();
            }

            MatchedTrack track = new MatchedTrack();
            track.setTotalPoints(root.path("tracepoints").size());
            int matched = 0;
            for (JsonNode tracepoint : root.path("tracepoints")) {
                if (tracepoint != null && !tracepoint.isNull() && tracepoint.hasNonNull("matchings_index")) {
                    matched++;
                }
            }
            track.setMatchedPoints(matched);

            double minConfidence = 1.0;
            for (JsonNode matching : root.path("matchings")) {
                MatchedRun run = new MatchedRun();
                for (JsonNode coordinate : matching.path("geometry").path("coordinates")) {
                    if (coordinate.size() >= 2) {
                        run.getCoords().add(new double[]{
                                coordinate.get(0).asDouble(), coordinate.get(1).asDouble()});
                    }
                }
                if (run.getCoords().size() < 2) continue;

                // Средняя скорость участка: суммарная длина / суммарное время по рёбрам.
                double distance = 0;
                double duration = 0;
                for (JsonNode leg : matching.path("legs")) {
                    JsonNode annotation = leg.path("annotation");
                    for (JsonNode value : annotation.path("distance")) distance += value.asDouble();
                    for (JsonNode value : annotation.path("duration")) duration += value.asDouble();
                }
                run.setSpeedKmh(duration > 0 ? (distance / duration) * 3.6 : 0.0);
                double confidence = matching.path("confidence").asDouble(0.0);
                run.setConfidence(confidence);
                minConfidence = Math.min(minConfidence, confidence);
                track.getRuns().add(run);
            }

            if (!track.hasRuns()) return Optional.empty();
            track.setConfidence(minConfidence);
            return Optional.of(track);
        } catch (Exception ex) {
            log.warn("Failed to parse map matching response: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Ограничивает размер участка: при равномерном прореживании первая и последняя
     * вершины сохраняются, иначе линия «отрывалась» бы от начала и конца маршрута.
     */
    private static void capRunSize(MatchedRun run) {
        List<double[]> coords = run.getCoords();
        if (coords.size() <= MAX_RUN_COORDS) return;
        List<double[]> result = new ArrayList<>(MAX_RUN_COORDS);
        double step = (double) (coords.size() - 1) / (MAX_RUN_COORDS - 1);
        int previous = -1;
        for (int i = 0; i < MAX_RUN_COORDS - 1; i++) {
            int index = (int) Math.round(i * step);
            if (index != previous) {
                result.add(coords.get(index));
                previous = index;
            }
        }
        result.add(coords.get(coords.size() - 1));
        run.setCoords(result);
    }

    /** HTTP-клиент по требованию: при выключенной привязке он не создаётся вовсе. */
    private HttpClient client() {
        HttpClient existing = httpClient;
        if (existing != null) return existing;
        synchronized (this) {
            if (httpClient == null) {
                httpClient = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofMillis(Math.max(500, timeoutMs)))
                        .build();
            }
            return httpClient;
        }
    }
}

