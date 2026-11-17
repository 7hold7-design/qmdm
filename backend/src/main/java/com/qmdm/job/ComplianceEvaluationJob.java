package com.qmdm.job;

import com.qmdm.service.ComplianceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Ночной пересчёт соответствия устройств политике (B1.1).
 *
 * <p><b>Зачем отдельный джоб.</b> Значительная часть нарушений «обнаруживается временем»,
 * а не событием: устройство давно не выходило на связь ({@code STALE}), лимит устаревания
 * перешагнут ночью, конфигурация изменена администратором. Оценка по событию
 * (приём detailed info / enrollment) такие случаи пропускает.
 *
 * <p>Считает на всех устройствах парка попарно (см. {@code ComplianceService.reevaluateAll});
 * события SSE публикуются только тем устройствам, у которых статус изменился —
 * не «будим» панель зря.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ComplianceEvaluationJob {

    private final ComplianceService complianceService;

    /** Каждый час (устаревание — «мягкий» порог, частая оценка не требуется). */
    @Scheduled(cron = "0 15 * * * *")
    public void reevaluate() {
        try {
            int changed = complianceService.reevaluateAll();
            if (changed > 0) {
                log.info("Compliance job: {} devices changed compliance status", changed);
            }
        } catch (Exception ex) {
            // Джоб не должен ронять приложение: ошибку фиксируем и ждём следующего запуска.
            log.error("Compliance re-evaluation job failed", ex);
        }
    }
}
