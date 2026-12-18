package com.qmdm.job;

import com.qmdm.repository.DeviceAppSettingsHistoryRepository;
import com.qmdm.service.AuditService;
import com.qmdm.service.RetentionSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Ретеншен истории изменений «Настроек приложений» ({@code device_app_settings_history}, техдолг №45.3).
 *
 * <p><b>Зачем.</b> Append-only журнал растёт с каждым изменением настройки на каждом устройстве.
 * Срок задаёт администратор в разделе «Хранение данных» ({@code retention.app.settings.history.days},
 * по умолчанию 90 дней). {@code 0} — «не удалять автоматически».
 *
 * <p><b>Аудит:</b> удаление истории — уничтожение данных, фиксируется только при фактическом удалении
 * ({@code 04-security-mdm.md} §7); значения настроек в {@code details} не пишутся.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppSettingsHistoryRetentionJob {

    private final DeviceAppSettingsHistoryRepository historyRepository;
    private final RetentionSettingsService retentionSettingsService;
    private final AuditService auditService;

    /** Каждый день в 06:05 UTC (после RefreshTokenRetentionJob в 06:00). */
    @Scheduled(cron = "0 5 6 * * *")
    public void deleteExpiredData() {
        int days;
        try {
            days = retentionSettingsService.getAppSettingsHistoryDays();
        } catch (Exception ex) {
            log.warn("App settings history retention skipped: failed to read settings ({})", ex.getMessage());
            return;
        }

        if (days <= 0) {
            log.debug("App settings history retention: disabled (retentionDays={})", days);
            return;
        }

        // detected_at — TIMESTAMP (LocalDateTime, «стенное» время сервера), cutoff того же типа.
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        int deleted = historyRepository.deleteByDetectedAtBefore(cutoff);
        if (deleted == 0) {
            log.debug("App settings history retention: nothing to delete (older than {})", cutoff);
            return;
        }

        log.info("App settings history retention: deleted {} record(s) older than {} ({} days)",
                deleted, cutoff, days);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_SETTING, null,
                Map.of("scope", "retention", "deleted", deleted));
    }
}
