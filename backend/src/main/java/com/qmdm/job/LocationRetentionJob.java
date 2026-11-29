package com.qmdm.job;

import com.qmdm.repository.DeviceLocationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.RetentionSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Ретеншен точек геолокации.
 *
 * <p>Срок хранения берётся из раздела «Хранение данных» ({@code retention.location.days},
 * по умолчанию 7 дней) — <b>собственный</b> ключ. Ранее срок брался у ЧУЖОГО поля
 * {@code configurations.detailed_info_retention_days}: правка retention подробной информации
 * молча меняла срок хранения координат (путаница политик). Теперь это независимые параметры.
 *
 * <p><b>Безопасный дефолт:</b> {@code 0} — не удалять автоматически.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class LocationRetentionJob {

    private final DeviceLocationRepository deviceLocationRepository;
    private final RetentionSettingsService retentionSettingsService;

    /** Каждый день в 04:00 UTC (после DetailedInfoRetentionJob в 03:30). */
    @Scheduled(cron = "0 0 4 * * *")
    public void deleteExpiredData() {
        int days;
        try {
            days = retentionSettingsService.getLocationDays();
        } catch (Exception ex) {
            log.warn("Location retention skipped: failed to read settings ({})", ex.getMessage());
            return;
        }
        if (days <= 0) {
            log.debug("Location retention: disabled (retentionDays={})", days);
            return;
        }

        OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(days);
        int deleted = deviceLocationRepository.deleteByReceivedAtBefore(cutoff);
        if (deleted > 0) {
            log.info("Location retention: deleted {} points older than {} ({} days)",
                     deleted, cutoff, days);
        }
    }
}

