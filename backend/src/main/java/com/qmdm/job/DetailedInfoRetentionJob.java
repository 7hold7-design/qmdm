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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    /** Эффективные серверные значения (конфигурация + профили) — сроки хранения. */
    private final com.qmdm.service.profile.DevicePolicyService devicePolicyService;

    /** Каждый день в 03:30 UTC. */
    @Scheduled(cron = "0 30 3 * * *")
    public void deleteExpiredData() {
        // 1) Эффективный срок: конфигурация + профили (Phase 2). Фильтр «собирать detailed info»
        //    остаётся из конфигурации: это признак сбора, а не срок хранения.
        List<Device> devices = deviceRepository.findAll().stream()
                .filter(device -> device.getConfigurationId() != null)
                .filter(device -> configurationRepository.findById(device.getConfigurationId())
                        .map(config -> Boolean.TRUE.equals(config.getDetailedInfoEnabled()))
                        .orElse(false))
                .collect(Collectors.toList());

        Map<String, com.qmdm.service.profile.ServerPolicyView> policies =
                devicePolicyService.effectiveAll(devices);

        // Устройства группируются по сроку: удалений столько, сколько разных сроков.
        Map<Integer, List<String>> byDays = new LinkedHashMap<>();
        for (Device device : devices) {
            if (device.getDeviceId() == null) {
                continue;
            }
            com.qmdm.service.profile.ServerPolicyView policy =
                    policies.getOrDefault(device.getDeviceId(), com.qmdm.service.profile.ServerPolicyView.empty());
            Integer effective = policy.detailedInfoRetentionDays();
            int days = effective != null ? effective : 7;   // исторический дефолт
            if (days <= 0) {
                continue;   // осознанное «не удалять» для этой конфигурации/профиля
            }
            byDays.computeIfAbsent(days, key -> new ArrayList<>()).add(device.getDeviceId());
        }

        for (Map.Entry<Integer, List<String>> bucket : byDays.entrySet()) {
            Integer days = bucket.getKey();
            List<String> deviceIds = bucket.getValue();
            OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(days);
            int deleted = deviceDetailedInfoRepository
                    .deleteByDeviceIdInAndTsBefore(deviceIds, cutoff);
            log.info("DetailedInfo retention: deleted {} rows older than {} ({} days, {} devices)",
                    deleted, cutoff, days, deviceIds.size());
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

