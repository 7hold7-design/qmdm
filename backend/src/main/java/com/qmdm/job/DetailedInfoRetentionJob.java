package com.qmdm.job;

import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceDetailedInfoRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class DetailedInfoRetentionJob {

    private final ConfigurationRepository configurationRepository;
    private final DeviceRepository deviceRepository;
    private final DeviceDetailedInfoRepository deviceDetailedInfoRepository;

    /** Каждый день в 03:30 UTC. */
    @Scheduled(cron = "0 30 3 * * *")
    public void deleteExpiredData() {
        List<Configuration> configs = configurationRepository.findAll().stream()
                .filter(c -> Boolean.TRUE.equals(c.getDetailedInfoEnabled()))
                .collect(Collectors.toList());

        if (configs.isEmpty()) {
            log.info("DetailedInfo retention: no enabled configurations");
            return;
        }

        for (Configuration config : configs) {
            int days = config.getDetailedInfoRetentionDays() != null
                    ? config.getDetailedInfoRetentionDays() : 7;
            OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(days);

            List<String> deviceIds = deviceRepository.findAllByConfigurationId(config.getId())
                    .stream().map(Device::getDeviceId).collect(Collectors.toList());

            if (deviceIds.isEmpty()) continue;

            int deleted = deviceDetailedInfoRepository
                    .deleteByDeviceIdInAndTsBefore(deviceIds, cutoff);

            log.info("DetailedInfo retention [{}]: deleted {} rows older than {} ({} days)",
                     config.getName(), deleted, cutoff, days);
        }
    }
}
