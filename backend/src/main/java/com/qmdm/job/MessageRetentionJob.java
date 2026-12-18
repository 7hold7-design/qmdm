package com.qmdm.job;

import com.qmdm.model.Command;
import com.qmdm.repository.CommandRepository;
import com.qmdm.repository.MessageRepository;
import com.qmdm.service.AuditService;
import com.qmdm.service.RetentionSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Ретеншен рассылок сообщений и очереди команд (Этап 2).
 *
 * <p><b>Зачем два срока.</b> Таблица {@code commands} не ротировалась вовсе (джоб не было), а одна
 * рассылка на парк добавляет строку на каждое устройство: без ротации таблица растёт линейно от
 * числа объявлений. Удаляются только <b>терминальные</b> команды — {@code PENDING} не трогается
 * (устройство ещё не забрало). История рассылок ({@code messages}) хранится дольше: это запись
 * «что и кому объявляли», нужная для разбора.
 *
 * <p><b>Порядок.</b> Сначала команды, потом рассылки — иначе остались бы рассылки без доставки.
 * Аудит — только при фактическом удалении ({@code 04-security-mdm.md} §7), без текстов сообщений.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MessageRetentionJob {

    private final CommandRepository commandRepository;
    private final MessageRepository messageRepository;
    private final RetentionSettingsService retentionSettingsService;
    private final AuditService auditService;

    /** Терминальные статусы: команда уже никому не доставится — можно удалять по сроку. */
    private static final List<Command.CommandStatus> TERMINAL_STATUSES = List.of(
            Command.CommandStatus.SENT,
            Command.CommandStatus.DELIVERED,
            Command.CommandStatus.COMPLETED,
            Command.CommandStatus.FAILED,
            Command.CommandStatus.EXPIRED);

    /** Команды: каждый день в 06:10 (после ретеншена сообщений приложений 06:05). */
    @Scheduled(cron = "0 10 6 * * *")
    @Transactional
    public void purgeCommands() {
        int days = safeCommandDays();
        if (days <= 0) {
            log.info("Command retention: disabled (commandDays={})", days);
            return;
        }
        int deleted = commandRepository.deleteTerminalOlderThan(
                LocalDateTime.now().minusDays(days), TERMINAL_STATUSES);
        if (deleted == 0) {
            return;
        }
        log.info("Command retention: deleted {} terminal command(s) older than {} days", deleted, days);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_COMMAND, null,
                Map.of("scope", "retention", "deleted", deleted));
    }

    /** История рассылок: каждый день в 06:15. */
    @Scheduled(cron = "0 15 6 * * *")
    @Transactional
    public void purgeMessages() {
        int days = safeMessageDays();
        if (days <= 0) {
            log.info("Message retention: disabled (messageDays={})", days);
            return;
        }
        int deleted = messageRepository.deleteOlderThan(LocalDateTime.now().minusDays(days));
        if (deleted == 0) {
            return;
        }
        log.info("Message retention: deleted {} broadcast(s) older than {} days", deleted, days);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_MESSAGE, null,
                Map.of("scope", "retention", "deleted", deleted));
    }

    private int safeCommandDays() {
        try {
            return retentionSettingsService.getCommandDays();
        } catch (Exception ex) {
            log.warn("Command retention skipped: failed to read settings ({})", ex.getMessage());
            return 0;
        }
    }

    private int safeMessageDays() {
        try {
            return retentionSettingsService.getMessageDays();
        } catch (Exception ex) {
            log.warn("Message retention skipped: failed to read settings ({})", ex.getMessage());
            return 0;
        }
    }
}
