package com.qmdm.job;

import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceDetailedInfoRepository;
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
 * Ретеншен снимков подробной информации устройства ({@code device_detailed_info}).
 *
 * <p><b>Два уровня политики.</b> Per-config {@code detailed_info_retention_days} — приоритет
 * (нужен разброс по парку); если у конфигурации срок {@code 0}/{@code null} — её устройства
 * <b>не чистятся</b> (осознанное «не удалять»). Устройства <b>без конфигурации</b> раньше не
 * чистились вовсе — теперь к ним применяется глобальный срок из «Хранения данных»
 * ({@code retention.detailed.info.days}); это закрывает пробел «нет конфигурации → нет политики».
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DetailedInfoRetentionJob {

    private final ConfigurationRepository configurationRepository;
    private final DeviceRepository deviceRepository;
    private final DeviceDetailedInfoRepository deviceDetailedInfoRepository;
    private final RetentionSettingsService retentionSettingsService;

    /** Каждый день в 03:30 UTC. */
    @Scheduled(cron = "0 30 3 * * *")
    public void deleteExpiredData() {
        // 1) Per-config политика (приоритет). 0/null — «не удалять» (как было).
        List<Configuration> configs = configurationRepository.findAll().stream()
                .filter(c -> Boolean.TRUE.equals(c.getDetailedInfoEnabled()))
                .collect(Collectors.toList());

        for (Configuration config : configs) {
            int days = config.getDetailedInfoRetentionDays() != null
                    ? config.getDetailedInfoRetentionDays() : 7;
            if (days <= 0) continue; // осознанное «не удалять» для этой конфигурации

            OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(days);
            List<String> deviceIds = deviceRepository.findAllByConfigurationId(config.getId())
                    .stream().map(Device::getDeviceId).collect(Collectors.toList());
            if (deviceIds.isEmpty()) continue;

            int deleted = deviceDetailedInfoRepository
                    .deleteByDeviceIdInAndTsBefore(deviceIds, cutoff);
            log.info("DetailedInfo retention [{}]: deleted {} rows older than {} ({} days)",
                     config.getName(), deleted, cutoff, days);
        }

        // 2) Устройства без конфигурации — глобальный срок (закрывает пробел).
        applyGlobalForUnconfiguredDevices();
    }

    private void applyGlobalForUnconfiguredDevices() {
        int days;
        try {
            days = retentionSettingsService.getDetailedInfoDays();
        } catch (Exception ex) {
            log.warn("DetailedInfo retention (global) skipped: failed to read settings ({})", ex.getMessage());
            return;
        }
        if (days <= 0) return;

        List<String> deviceIds = deviceRepository.findAll().stream()
                .filter(d -> d.getConfigurationId() == null)
                .map(Device::getDeviceId).collect(Collectors.toList());
        if (deviceIds.isEmpty()) return;

        OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(days);
        int deleted = deviceDetailedInfoRepository.deleteByDeviceIdInAndTsBefore(deviceIds, cutoff);
        if (deleted > 0) {
            log.info("DetailedInfo retention [без конфигурации]: deleted {} rows older than {} ({} days)",
                     deleted, cutoff, days);
        }
    }
}

