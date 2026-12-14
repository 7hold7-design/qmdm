package com.qmdm.job;

import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceLogRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.AuditService;
import com.qmdm.service.RetentionSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Ретеншен удалённых логов устройства — ротация телеметрии {@code device_log}.
 *
 * <p><b>Зачем.</b> Логи приходят от клиентов пачками и копятся непрерывно; до этого
 * джоба чистили их только вручную из панели ({@code DELETE /api/device-logs/purge}),
 * поэтому на боевом контуре заполнялся диск. Ретеншен detailed info и геолокации
 * существовал давно — этот джоб закрывает пробел.
 *
 * <p><b>Политика</b> берётся из конфигурации устройства
 * ({@code configurations.log_retention_days}, миграция V25):
 * <ul>
 *   <li>{@code 0} — автоматическое удаление выключено (осознанное решение владельца);</li>
 *   <li>{@code null}/отрицательное — трактуем как «выключено» (безопасный дефолт:
 *       лучше не удалить, чем удалить лишнее);</li>
 *   <li>остальное — срок в днях.</li>
 * </ul>
 *
 * <p>Устройства без конфигурации не чистятся: нет источника политики.
 *
 * <p><b>Что НЕ логируется:</b> содержимое сообщений ({@code 04-security-mdm.md} §7) —
 * только число удалённых строк и граница периода.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceLogRetentionJob {

    private final DeviceRepository deviceRepository;
    private final DeviceLogRepository deviceLogRepository;
    /** Аудит удаления телеметрии: факт уничтожения данных должен быть восстановим (§7). */
    private final AuditService auditService;
    /** Глобальные сроки «Хранения данных» (для устройств без конфигурации). */
    private final RetentionSettingsService retentionSettingsService;

    /** Эффективные серверные значения (конфигурация + профили) — сроки хранения. */
    private final com.qmdm.service.profile.DevicePolicyService devicePolicyService;

    /** Каждый день в 04:30 UTC (после detailed info 03:30 и локаций 04:00). */
    @Scheduled(cron = "0 30 4 * * *")
    public void deleteExpiredData() {
        int totalDeleted = 0;

        // 1) Эффективный срок хранения: конфигурация + профили (Phase 2). Профиль позволяет
        //    задать исключение («транспорту хранить логи 7 дней») без копии конфигурации.
        List<Device> devices = deviceRepository.findAll();
        Map<String, com.qmdm.service.profile.ServerPolicyView> policies =
                devicePolicyService.effectiveAll(devices);

        // Устройства группируются по сроку: удалений столько, сколько разных сроков, а не устройств.
        Map<Integer, List<String>> byDays = new LinkedHashMap<>();
        for (Device device : devices) {
            if (device.getConfigurationId() == null || device.getDeviceId() == null) {
                continue;   // без конфигурации — глобальный срок ниже
            }
            com.qmdm.service.profile.ServerPolicyView policy =
                    policies.getOrDefault(device.getDeviceId(), com.qmdm.service.profile.ServerPolicyView.empty());
            Integer days = policy.logRetentionDays();
            // null/отрицательное — политика не задана: НЕ удаляем (безопасный дефолт).
            if (days == null || days <= 0) {
                continue;
            }
            byDays.computeIfAbsent(days, key -> new ArrayList<>()).add(device.getDeviceId());
        }

        for (Map.Entry<Integer, List<String>> bucket : byDays.entrySet()) {
            Integer days = bucket.getKey();
            List<String> deviceNumbers = bucket.getValue();
            LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
            int deleted = deviceLogRepository
                    .deleteByDeviceNumberInAndReceivedAtBefore(deviceNumbers, cutoff);
            totalDeleted += deleted;
            if (deleted > 0) {
                log.info("Device log retention: deleted {} rows received before {} ({} days, {} devices)",
                        deleted, cutoff, days, deviceNumbers.size());
            }
        }

        log.info("Device log retention finished: {} rows deleted in total", totalDeleted);

        // Устройства без конфигурации — глобальный срок (закрывает пробел «нет конфигурации»).
        totalDeleted += deleteForUnconfiguredDevices();

        // Аудит: автоматическое уничтожение телеметрии обязано быть восстановимо (04-security-mdm.md §7).
        // Пишется только при фактическом удалении — иначе журнал засорялся бы ежедневными «нулями».
        if (totalDeleted > 0) {
            auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_DEVICE_LOG, null,
                    Map.of("scope", "retention", "deleted", totalDeleted));
        }
    }

    /**
     * Устройства без конфигурации: per-config политики у них нет, поэтому применяется
     * глобальный срок из «Хранения данных» ({@code retention.device.log.days}).
     *
     * @return число удалённых строк
     */
    private int deleteForUnconfiguredDevices() {
        int days;
        try {
            days = retentionSettingsService.getDeviceLogDays();
        } catch (Exception ex) {
            log.warn("Device log retention (global) skipped: failed to read settings ({})", ex.getMessage());
            return 0;
        }
        if (days <= 0) return 0;

        List<String> deviceNumbers = deviceRepository.findAll().stream()
                .filter(d -> d.getConfigurationId() == null)
                .map(Device::getDeviceId).collect(Collectors.toList());
        if (deviceNumbers.isEmpty()) return 0;

        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        int deleted = deviceLogRepository
                .deleteByDeviceNumberInAndReceivedAtBefore(deviceNumbers, cutoff);
        if (deleted > 0) {
            log.info("Device log retention [без конфигурации]: deleted {} rows before {} ({} days)",
                     deleted, cutoff, days);
        }
        return deleted;
    }
}
