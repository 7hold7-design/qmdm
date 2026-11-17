package com.qmdm.job;

import com.qmdm.repository.AlertRepository;
import com.qmdm.service.AlertSettingsService;
import com.qmdm.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Ретеншен журнала оповещений (B2).
 *
 * <p><b>Зачем.</b> Оповещения геозон копятся непрерывно (устройство может пересекать
 * границу зоны многократно в день). Без ротации таблица растёт неограниченно — та же
 * проблема, что была у {@code device_log} до джоба V25. Срок хранения задаётся
 * администратором в разделе «Настройки» ({@code alerts.retention.days}).
 *
 * <p><b>Безопасный дефолт:</b> {@code 0}/отрицательное значение — «не удалять
 * автоматически». Лучше не удалить, чем удалить историю событий безопасности, которую
 * владелец не разрешал чистить.
 *
 * <p><b>Аудит:</b> удаление журнала событий безопасности обязательно фиксируется
 * ({@code 04-security-mdm.md} §7) — иначе «пропажа» оповещений была бы неотличима от
 * сбоя. Пишется только при фактическом удалении.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AlertRetentionJob {

    private final AlertRepository alertRepository;
    private final AlertSettingsService alertSettingsService;
    /** Аудит удаления: уничтожение журнала событий должно быть восстановимо (§7). */
    private final AuditService auditService;

    /** Каждый день в 05:00 UTC (после ретеншена логов 04:30). */
    @Scheduled(cron = "0 0 5 * * *")
    public void deleteExpiredData() {
        int days;
        try {
            days = alertSettingsService.buildChannelConfig().getRetentionDays();
        } catch (Exception ex) {
            log.warn("Alert retention skipped: failed to read settings ({})", ex.getMessage());
            return;
        }

        if (days <= 0) {
            log.info("Alert retention: disabled (retentionDays={})", days);
            return;
        }

        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        int deleted = alertRepository.deleteOlderThan(cutoff);
        if (deleted == 0) {
            log.debug("Alert retention: nothing to delete (older than {})", cutoff);
            return;
        }

        log.info("Alert retention: deleted {} alert(s) older than {} ({} days)", deleted, cutoff, days);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_ALERT, null,
                Map.of("scope", "retention", "deleted", deleted));
    }
}
