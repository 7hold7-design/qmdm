package com.qmdm.job;

import com.qmdm.model.Command;
import com.qmdm.repository.CommandRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Закрытие просроченных команд ({@code PENDING} → {@code EXPIRED}).
 *
 * <p><b>Зачем.</b> Срок жизни команды ({@code expiresAt}) задаётся при её создании, но до этой
 * джобы никто его не проверял: {@code CommandRepository.findExpiredCommands} не вызывался, а выдача
 * устройству ({@code GET /rest/notifications/device/{number}}) не фильтровала по сроку. В результате
 * команда «доезжала» через дни и недели — для сообщений администратора это особенно заметно
 * («сегодня до 18:00» приходит через неделю), для остальных команд — просто мусор в очереди,
 * который устройство исполняет, когда уже не нужно.
 *
 * <p>Выдача устройству дополнительно фильтрует просроченные ({@code DeviceService.getPendingPushMessages}):
 * джоба нужна, чтобы записи не оставались вечно {@code PENDING} и в панели не висело «Ожидает устройство».
 *
 * <p>Разбор — {@code memory-bank/adr-026-message-delivery.md}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CommandExpiryJob {

    private final CommandRepository commandRepository;

    /** Раз в час (в 5-ю минуту) — сроков у команд минуты, чаще незачем. */
    @Scheduled(cron = "0 5 * * * *")
    @Transactional
    public void expireCommands() {
        List<Command> expired = commandRepository.findExpiredCommands(LocalDateTime.now());
        if (expired.isEmpty()) {
            return;
        }
        expired.forEach(command -> command.setStatus(Command.CommandStatus.EXPIRED));
        commandRepository.saveAll(expired);
        log.info("Expired commands marked: {}", expired.size());
    }
}
