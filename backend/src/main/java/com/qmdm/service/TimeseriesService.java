package com.qmdm.service;

import com.qmdm.dto.stats.TimeseriesPointDto;
import com.qmdm.dto.stats.TimeseriesResponseDto;
import com.qmdm.repository.CommandRepository;
import com.qmdm.repository.DeviceLogRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Аналитика таймсерий устройств (G13).
 *
 * <p><b>Зачем.</b> Дашборд отвечает на вопрос «как дела сейчас», но не на «что происходило».
 * Здесь строится ряд по времени: сколько логов принято, сколько команд отправлено и сколько
 * из них упало, сколько устройств поставлено на учёт — по бакетам (час/день) за выбранный
 * период. Это позволяет видеть деградацию связи, всплески ошибок и темпы развёртывания.
 *
 * <p><b>Инвариант времени.</b> Все три источника — колонки {@code TIMESTAMP WITHOUT TIME ZONE}
 * ({@code device_log.received_at}, {@code commands.created_at}, {@code devices.enrolled_at}),
 * то есть «стенное» локальное время сервера (см. {@code 03-api-contracts.md} §1.4). Зона в
 * расчёте не участвует — бакет совпадает с тем, что видел администратор. Источники с
 * абсолютным временем ({@code OffsetDateTime}/{@code TIMESTAMPTZ}) сюда намеренно не
 * подмешиваются: их бакетирование требовало бы знания зоны и размыло бы этот инвариант.
 *
 * <p><b>Непрерывность ряда.</b> Пустые бакеты заполняются нулями: график не должен «склеивать»
 * разрывы, иначе период без активности выглядел бы как непрерывная работа.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TimeseriesService {

    /** Допустимые диапазоны: {@code 24h} | {@code 7d} | {@code 30d} | {@code 90d}. */
    private static final List<String> ALLOWED_RANGES = List.of("24h", "7d", "30d", "90d");

    private static final DateTimeFormatter HOUR_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:00:00");
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd 00:00:00");

    private final DeviceLogRepository deviceLogRepository;
    private final CommandRepository commandRepository;
    private final DeviceRepository deviceRepository;

    @Transactional(readOnly = true)
    public TimeseriesResponseDto getTimeseries(String rangeParam) {
        String range = normalizeRange(rangeParam);
        boolean hourly = "24h".equals(range);

        ChronoUnit unit = hourly ? ChronoUnit.HOURS : ChronoUnit.DAYS;
        String sqlUnit = hourly ? "hour" : "day";
        String pattern = hourly ? "YYYY-MM-DD HH24:00:00" : "YYYY-MM-DD 00:00:00";
        DateTimeFormatter fmt = hourly ? HOUR_FMT : DAY_FMT;

        LocalDateTime now = LocalDateTime.now().truncatedTo(hourly ? ChronoUnit.HOURS : ChronoUnit.DAYS);
        LocalDateTime from = now.minus(span(range), unit);
        // Верхняя граница — исключительно (`< to`), поэтому берём следующий бакет.
        LocalDateTime to = now.plus(1, unit);

        Map<String, long[]> logs = toMap(deviceLogRepository.countLogsByBucket(from, to, sqlUnit, pattern), 1);
        Map<String, long[]> commands = toMap(commandRepository.countCommandsByBucket(from, to, sqlUnit, pattern), 2);
        Map<String, long[]> enrollments = toMap(deviceRepository.countEnrollmentsByBucket(from, to, sqlUnit, pattern), 1);

        List<TimeseriesPointDto> points = new ArrayList<>();
        TimeseriesResponseDto.Totals totals = new TimeseriesResponseDto.Totals();

        for (LocalDateTime cursor = from; !cursor.isAfter(now); cursor = cursor.plus(1, unit)) {
            String key = fmt.format(cursor);
            TimeseriesPointDto p = new TimeseriesPointDto();
            p.setBucket(key);
            p.setLogs(pick(logs, key, 0));
            p.setCommands(pick(commands, key, 0));
            p.setFailedCommands(pick(commands, key, 1));
            p.setEnrollments(pick(enrollments, key, 0));
            points.add(p);

            totals.setLogs(totals.getLogs() + p.getLogs());
            totals.setCommands(totals.getCommands() + p.getCommands());
            totals.setFailedCommands(totals.getFailedCommands() + p.getFailedCommands());
            totals.setEnrollments(totals.getEnrollments() + p.getEnrollments());
        }

        TimeseriesResponseDto dto = new TimeseriesResponseDto();
        dto.setRange(range);
        dto.setInterval(hourly ? "HOUR" : "DAY");
        dto.setFrom(fmt.format(from));
        dto.setTo(fmt.format(now));
        dto.setPoints(points);
        dto.setTotals(totals);
        log.info("Timeseries {} ({}): {} points, logs={}, commands={}",
                range, dto.getInterval(), points.size(), totals.getLogs(), totals.getCommands());
        return dto;
    }

    /** Неизвестное значение приводится к дефолту {@code 7d} (валидатор в контроллере строже). */
    private static String normalizeRange(String range) {
        return range != null && ALLOWED_RANGES.contains(range.toLowerCase()) ? range.toLowerCase() : "7d";
    }

    /** Сколько шагов «назад» от текущего бакета: 24h → 23, 7d → 6 и т.д. */
    private static long span(String range) {
        switch (range) {
            case "24h": return 23;
            case "30d": return 29;
            case "90d": return 89;
            default:    return 6;
        }
    }

    /** {@code List<Object[]>} → карта {@code bucket → значения}, чтобы не сканировать список N раз. */
    private static Map<String, long[]> toMap(List<Object[]> rows, int valueCount) {
        Map<String, long[]> map = new HashMap<>();
        for (Object[] row : rows) {
            String key = String.valueOf(row[0]);
            long[] values = new long[valueCount];
            for (int i = 0; i < valueCount; i++) {
                values[i] = row[i + 1] == null ? 0L : ((Number) row[i + 1]).longValue();
            }
            map.put(key, values);
        }
        return map;
    }

    private static long pick(Map<String, long[]> map, String key, int index) {
        long[] values = map.get(key);
        return values == null ? 0L : values[index];
    }
}
