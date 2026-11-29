package com.qmdm.dto.location;

import com.qmdm.service.matching.MatchedRun;
import com.qmdm.service.matching.MatchedTrack;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Трек устройства с привязкой к дорогам (контракт панели, D16a).
 *
 * <p><b>Почему в ответе есть {@code source}.</b> Привязка — это представление, а не
 * факт: движок может быть выключен, недоступен или не найти дорогу. В таких случаях
 * панель обязана показать исходный трек и <b>сказать об этом</b>, а не молча рисовать
 * сглаженную линию как достоверную. Поэтому ответ всегда содержит, что именно отдано
 * ({@code SNAPPED}/{@code RAW}) и почему.
 *
 * <p><b>Двух источников не смешиваем.</b> Секретов и координат других устройств здесь
 * нет — только геометрия запрошенного трека ({@code 04-security-mdm.md} §1.2).
 */
@Data
public class SnappedTrackDto {

    /** Трек привязан к дорогам. */
    public static final String SOURCE_SNAPPED = "SNAPPED";
    /** Привязка не выполнена — панель рисует исходный трек. */
    public static final String SOURCE_RAW = "RAW";

    /** Источник геометрии: {@link #SOURCE_SNAPPED} или {@link #SOURCE_RAW}. */
    private String source;

    /** Профиль движения, для которого выполнялась привязка. */
    private String profile;

    /** Причина, по которой привязка не выполнена (только для {@code RAW}). */
    private String reason;

    /** Уверенность привязки (0..1) — минимум по участкам. */
    private Double confidence;

    /** Сколько точек трека удалось привязать (никогда не больше {@code totalPoints}). */
    private Integer matchedPoints;

    /** Сколько точек трека отправлено на привязку. */
    private Integer totalPoints;

    /** Границы периода (epoch ms, время точки на устройстве). */
    private Long from;

    /** Границы периода (epoch ms). */
    private Long to;

    /** Привязанные непрерывные участки (пусто при {@code RAW}). */
    private List<Run> runs = new ArrayList<>();

    /** Непрерывный привязанный участок трека. */
    @Data
    public static class Run {

        /** Вершины линии в порядке GeoJSON: {@code [[lon, lat], …]}. */
        private List<double[]> coords = new ArrayList<>();

        /** Средняя скорость участка (км/ч) — раскраска линии на панели. */
        private Double speedKmh;

        /** Уверенность привязки участка (0..1). */
        private Double confidence;

        public static Run from(MatchedRun run) {
            Run dto = new Run();
            dto.setCoords(new ArrayList<>(run.getCoords()));
            dto.setSpeedKmh(run.getSpeedKmh());
            dto.setConfidence(run.getConfidence());
            return dto;
        }
    }

    /** Ответ «привязки нет» с причиной (панель покажет исходный трек и подпись). */
    public static SnappedTrackDto raw(String profile, String reason, long fromMs, long toMs,
                                      int totalPoints) {
        SnappedTrackDto dto = new SnappedTrackDto();
        dto.setSource(SOURCE_RAW);
        dto.setProfile(profile);
        dto.setReason(reason);
        dto.setTotalPoints(totalPoints);
        dto.setMatchedPoints(0);
        dto.setRuns(new ArrayList<>());
        dto.setFrom(fromMs);
        dto.setTo(toMs);
        return dto;
    }

    /** Ответ с привязанной геометрией. */
    public static SnappedTrackDto snapped(MatchedTrack track, String profile, long fromMs, long toMs) {
        SnappedTrackDto dto = new SnappedTrackDto();
        dto.setSource(SOURCE_SNAPPED);
        dto.setProfile(profile);
        dto.setConfidence(track.getConfidence());
        dto.setMatchedPoints(track.getMatchedPoints());
        dto.setTotalPoints(track.getTotalPoints());
        dto.setFrom(fromMs);
        dto.setTo(toMs);
        List<Run> runs = new ArrayList<>();
        for (MatchedRun run : track.getRuns()) {
            runs.add(Run.from(run));
        }
        dto.setRuns(runs);
        return dto;
    }
}
