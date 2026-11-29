package com.qmdm.service;

import com.qmdm.dto.stats.TimeseriesResponseDto;
import com.qmdm.repository.CommandRepository;
import com.qmdm.repository.DeviceLogRepository;
import com.qmdm.repository.DeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Тесты аналитики таймсерий (G13).
 *
 * <p><b>Что критично проверить.</b> Ряд обязан быть <b>непрерывным</b> (пустые бакеты = 0),
 * иначе разрыв в активности парка выглядел бы как непрерывная работа — это смысловая ошибка,
 * которую визуально не видно. Также проверяем выбор единицы бакета (час для {@code 24h},
 * сутки для остальных) и откат неизвестного диапазона к {@code 7d}.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TimeseriesServiceTest {

    @Mock private DeviceLogRepository deviceLogRepository;
    @Mock private CommandRepository commandRepository;
    @Mock private DeviceRepository deviceRepository;

    private TimeseriesService service;

    @BeforeEach
    void setUp() {
        service = new TimeseriesService(deviceLogRepository, commandRepository, deviceRepository);
        when(deviceLogRepository.countLogsByBucket(any(), any(), anyString(), anyString()))
                .thenReturn(Collections.emptyList());
        when(commandRepository.countCommandsByBucket(any(), any(), anyString(), anyString()))
                .thenReturn(Collections.emptyList());
        when(deviceRepository.countEnrollmentsByBucket(any(), any(), anyString(), anyString()))
                .thenReturn(Collections.emptyList());
    }

    @Test
    @DisplayName("24h → почасовые бакеты, ровно 24 точки (непрерывный ряд)")
    void hourlyRangeProduces24ContinuousPoints() {
        TimeseriesResponseDto dto = service.getTimeseries("24h");

        assertEquals("24h", dto.getRange());
        assertEquals("HOUR", dto.getInterval());
        assertEquals(24, dto.getPoints().size());
    }

    @Test
    @DisplayName("7d → суточные бакеты, ровно 7 точек")
    void dailyRangeProduces7Points() {
        TimeseriesResponseDto dto = service.getTimeseries("7d");

        assertEquals("DAY", dto.getInterval());
        assertEquals(7, dto.getPoints().size());
    }

    @Test
    @DisplayName("30d и 90d → 30 и 90 суточных точек")
    void monthAndQuarterRanges() {
        assertEquals(30, service.getTimeseries("30d").getPoints().size());
        assertEquals(90, service.getTimeseries("90d").getPoints().size());
    }

    @Test
    @DisplayName("Пустые бакеты заполняются нулями (разрыв ≠ склейка)")
    void emptyBucketsAreZeroFilled() {
        TimeseriesResponseDto dto = service.getTimeseries("7d");

        assertTrue(dto.getPoints().stream().allMatch(p -> p.getLogs() == 0
                && p.getCommands() == 0 && p.getFailedCommands() == 0 && p.getEnrollments() == 0));
        assertEquals(0, dto.getTotals().getLogs());
    }

    @Test
    @DisplayName("Неизвестный диапазон → безопасный откат к 7d")
    void unknownRangeFallsBackTo7d() {
        TimeseriesResponseDto dto = service.getTimeseries("42y");

        assertEquals("7d", dto.getRange());
        assertEquals(7, dto.getPoints().size());
    }

    @Test
    @DisplayName("Данные репозиториев раскладываются по своим бакетам и суммируются в итоги")
    void valuesAreMappedToBucketsAndTotalled() {
        String dayKey = LocalDateTime.now().toLocalDate().atStartOfDay()
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        when(deviceLogRepository.countLogsByBucket(any(), any(), anyString(), anyString()))
                .thenReturn(List.<Object[]>of(new Object[]{dayKey, 142L}));
        when(commandRepository.countCommandsByBucket(any(), any(), anyString(), anyString()))
                .thenReturn(List.<Object[]>of(new Object[]{dayKey, 9L, 3L}));
        when(deviceRepository.countEnrollmentsByBucket(any(), any(), anyString(), anyString()))
                .thenReturn(List.<Object[]>of(new Object[]{dayKey, 2L}));

        TimeseriesResponseDto dto = service.getTimeseries("7d");

        assertEquals(142, dto.getTotals().getLogs());
        assertEquals(9, dto.getTotals().getCommands());
        assertEquals(3, dto.getTotals().getFailedCommands());
        assertEquals(2, dto.getTotals().getEnrollments());

        var point = dto.getPoints().stream()
                .filter(p -> p.getBucket().equals(dayKey))
                .findFirst().orElseThrow();
        assertEquals(142, point.getLogs());
        assertEquals(9, point.getCommands());
        assertEquals(3, point.getFailedCommands());
        assertEquals(2, point.getEnrollments());
    }

    @Test
    @DisplayName("Верхняя граница — исключительная (to = следующий бакет)")
    void upperBoundIsExclusive() {
        service.getTimeseries("24h");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LocalDateTime> to = ArgumentCaptor.forClass(LocalDateTime.class);
        org.mockito.Mockito.verify(deviceLogRepository)
                .countLogsByBucket(any(), to.capture(), anyString(), anyString());

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS);
        assertFalse(to.getValue().isBefore(now.plusHours(1)));
    }
}
