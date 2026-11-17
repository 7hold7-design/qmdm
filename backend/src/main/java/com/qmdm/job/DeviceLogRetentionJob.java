package com.qmdm.job;

import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceLogRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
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

    private final ConfigurationRepository configurationRepository;
    private final DeviceRepository deviceRepository;
    private final DeviceLogRepository deviceLogRepository;
    /** Аудит удаления телеметрии: факт уничтожения данных должен быть восстановим (§7). */
    private final AuditService auditService;

    /** Каждый день в 04:30 UTC (после detailed info 03:30 и локаций 04:00). */
    @Scheduled(cron = "0 30 4 * * *")
    public void deleteExpiredData() {
        List<Configuration> configs = configurationRepository.findAll();
        if (configs.isEmpty()) {
            log.info("Device log retention: no configurations");
            return;
        }

        int totalDeleted = 0;
        for (Configuration config : configs) {
            Integer configuredDays = config.getLogRetentionDays();
            // null/отрицательное — политика не задана: НЕ удаляем (безопасный дефолт).
            if (configuredDays == null || configuredDays <= 0) continue;

            LocalDateTime cutoff = LocalDateTime.now().minusDays(configuredDays);

            // {number} в device_log — это deviceId устройства, поэтому берём его же.
            List<String> deviceNumbers = deviceRepository.findAllByConfigurationId(config.getId())
                    .stream().map(Device::getDeviceId).collect(Collectors.toList());

            if (deviceNumbers.isEmpty()) continue;

            int deleted = deviceLogRepository
                    .deleteByDeviceNumberInAndReceivedAtBefore(deviceNumbers, cutoff);
            totalDeleted += deleted;

            if (deleted > 0) {
                log.info("Device log retention [{}]: deleted {} rows received before {} ({} days)",
                         config.getName(), deleted, cutoff, configuredDays);
            }
        }

        log.info("Device log retention finished: {} rows deleted in total", totalDeleted);

        // Аудит: автоматическое уничтожение телеметрии обязано быть восстановимо (04-security-mdm.md §7).
        // Пишется только при фактическом удалении — иначе журнал засорялся бы ежедневными «нулями».
        if (totalDeleted > 0) {
            auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_DEVICE_LOG, null,
                    Map.of("scope", "retention", "deleted", totalDeleted));
        }
    }
}
