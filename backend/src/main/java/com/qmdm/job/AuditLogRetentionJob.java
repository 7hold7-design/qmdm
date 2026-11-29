package com.qmdm.job;

import com.qmdm.model.AuditLog;
import com.qmdm.repository.AuditLogRepository;
import com.qmdm.service.RetentionSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Ретеншен журнала аудита действий администратора ({@code audit_log}).
 *
 * <p><b>Зачем.</b> Журнал аудита — обязательное требование безопасности
 * ({@code 04-security-mdm.md} §7), но он растёт непрерывно и <b>до этого джоба не
 * ротировался вообще</b>: таблица увеличивалась бесконечно. Хранить историю нужно
 * долго (по умолчанию — 365 дней), но не вечно.
 *
 * <p><b>Особенность: сам факт очистки журнала пишется в журнал.</b> Удаление истории —
 * событие, которое обязано быть восстановимо (§7). Поэтому после успешного удаления
 * добавляется <b>одна</b> системная запись ({@code username=system},
 * {@code action=DELETE}, {@code entityType=AUDIT_LOG}) — она свежее cutoff и следующей
 * ротацией не затронется. <b>Секретов и содержимого в {@code details} нет</b> — только
 * счётчик удалённых строк и граница периода.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditLogRetentionJob {

    /** Системный пользователь для записей самой ротации (в аудите видно, что это не человек). */
    static final String SYSTEM_USER = "system";

    private final AuditLogRepository auditLogRepository;
    private final RetentionSettingsService retentionSettingsService;

    /** Каждый день в 05:50 UTC (после ретеншена артефактов 05:30 и сессий 05:45). */
    @Scheduled(cron = "0 50 5 * * *")
    public void deleteExpiredData() {
        int days;
        try {
            days = retentionSettingsService.getAuditLogDays();
        } catch (Exception ex) {
            log.warn("Audit log retention skipped: failed to read settings ({})", ex.getMessage());
            return;
        }

        if (days <= 0) {
            log.info("Audit log retention: disabled (retentionDays={})", days);
            return;
        }

        // created_at — TIMESTAMPTZ, поэтому cutoff с офсетом (абсолютный момент, не «стенка»).
        OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(days);
        int deleted = auditLogRepository.deleteByCreatedAtBefore(cutoff);
        if (deleted == 0) {
            log.debug("Audit log retention: nothing to delete (older than {})", cutoff);
            return;
        }

        log.info("Audit log retention: deleted {} record(s) older than {} ({} days)",
                deleted, cutoff, days);

        // Одна системная запись о самой ротации — журнал «очистка журнала» остаётся видимым.
        // Пишем НАПРЯМУЮ (не через AuditService), чтобы не запускать событийный слой и
        // не зависеть от SecurityContext джоба. Запись свежее cutoff — в следующий прогон её не удалит.
        try {
            AuditLog entry = new AuditLog();
            entry.setUsername(SYSTEM_USER);
            entry.setAction("DELETE");
            entry.setEntityType("AUDIT_LOG");
            entry.setDetails(java.util.Map.of("scope", "retention", "deleted", deleted));
            auditLogRepository.save(entry);
        } catch (Exception ex) {
            // Сбой записи метаданных не должен «возвращать» уже удалённое — только лог.
            log.warn("Audit log retention: failed to record self-cleanup entry ({})", ex.getMessage());
        }
    }
}
