package com.qmdm.job;

import com.qmdm.repository.PushHistoryRepository;
import com.qmdm.service.AuditService;
import com.qmdm.service.RetentionSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Ретеншен истории push-сообщений ({@code push_history}).
 *
 * <p><b>Зачем.</b> Каждое push-сообщение (команда, «configUpdated», администраторский push)
 * оставляет запись с payload. Таблица растёт непрерывно и <b>до этого джоба не ротировалась</b>.
 * Срок задаёт администратор в разделе «Хранение данных» ({@code retention.push.history.days},
 * по умолчанию 90 дней).
 *
 * <p><b>Безопасный дефолт:</b> {@code 0} — «не удалять автоматически».
 *
 * <p><b>Аудит:</b> удаление истории — уничтожение данных, фиксируется только при фактическом
 * удалении ({@code 04-security-mdm.md} §7). Payload и содержимое в {@code details} не пишутся.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PushHistoryRetentionJob {

    private final PushHistoryRepository pushHistoryRepository;
    private final RetentionSettingsService retentionSettingsService;
    /** Аудит удаления: уничтожение истории команд должно быть восстановимо (§7). */
    private final AuditService auditService;

    /** Каждый день в 05:55 UTC (после ретеншена журнала аудита 05:50). */
    @Scheduled(cron = "0 55 5 * * *")
    public void deleteExpiredData() {
        int days;
        try {
            days = retentionSettingsService.getPushHistoryDays();
        } catch (Exception ex) {
            log.warn("Push history retention skipped: failed to read settings ({})", ex.getMessage());
            return;
        }

        if (days <= 0) {
            log.info("Push history retention: disabled (retentionDays={})", days);
            return;
        }

        // created_at — TIMESTAMP (LocalDateTime, «стенное» время сервера), cutoff того же типа.
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        int deleted = pushHistoryRepository.deleteByCreatedAtBefore(cutoff);
        if (deleted == 0) {
            log.debug("Push history retention: nothing to delete (older than {})", cutoff);
            return;
        }

        log.info("Push history retention: deleted {} record(s) older than {} ({} days)",
                deleted, cutoff, days);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_PUSH, null,
                Map.of("scope", "retention", "deleted", deleted));
    }
}
