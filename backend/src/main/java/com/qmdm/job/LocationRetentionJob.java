package com.qmdm.job;

import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceLocationRepository;
import com.qmdm.repository.DeviceRepository;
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
 * <p>Период хранения берётся из конфигурации устройства
 * ({@code configurations.detailed_info_retention_days}) — так же, как для detailed info.
 * Устройства без конфигурации не чистятся (нет источника периода) — это осознанно:
 * не удаляем данные, пока владелец не задал политику.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class LocationRetentionJob {

    private final ConfigurationRepository configurationRepository;
    private final DeviceRepository deviceRepository;
    private final DeviceLocationRepository deviceLocationRepository;

    /** Каждый день в 04:00 UTC (после DetailedInfoRetentionJob в 03:30). */
    @Scheduled(cron = "0 0 4 * * *")
    public void deleteExpiredData() {
        List<Configuration> configs = configurationRepository.findAll();
        if (configs.isEmpty()) {
            log.info("Location retention: no configurations");
            return;
        }

        for (Configuration config : configs) {
            int days = config.getDetailedInfoRetentionDays() != null
                    ? config.getDetailedInfoRetentionDays() : 7;
            if (days <= 0) continue;

            OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(days);

            List<String> deviceIds = deviceRepository.findAllByConfigurationId(config.getId())
                    .stream().map(Device::getDeviceId).collect(Collectors.toList());

            if (deviceIds.isEmpty()) continue;

            int deleted = deviceLocationRepository
                    .deleteByDeviceIdInAndReceivedAtBefore(deviceIds, cutoff);

            if (deleted > 0) {
                log.info("Location retention [{}]: deleted {} points older than {} ({} days)",
                         config.getName(), deleted, cutoff, days);
            }
        }
    }
}
