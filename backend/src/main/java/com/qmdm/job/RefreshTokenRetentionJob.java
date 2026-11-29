package com.qmdm.job;

import com.qmdm.repository.RefreshTokenRepository;
import com.qmdm.service.RetentionSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Ретеншен refresh-токенов панели ({@code refresh_tokens}, миграция V35).
 *
 * <p><b>Зачем.</b> Токены ротируются: при каждом продлении старая запись помечается
 * отозванной, а при выходе — тоже. Без ротации таблица росла бы вечно, превращаясь в
 * архив бесполезных записей. Удаляем только то, что уже <b>не может быть использовано</b>:
 * отозванные и просроченные ранее cutoff. Действующие токены не трогаем никогда.
 *
 * <p>Колонки {@code TIMESTAMP WITHOUT TIME ZONE} (инвариант «одной зоны»), поэтому cutoff —
 * {@link LocalDateTime}. Секретов в таблице нет (хранится только SHA-256), значения в лог
 * не пишутся.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenRetentionJob {

    private final RefreshTokenRepository refreshTokenRepository;
    private final RetentionSettingsService retentionSettingsService;

    /** Каждый день в 06:00 UTC — после ретеншена аудита (05:50) и push-истории (05:55). */
    @Scheduled(cron = "0 0 6 * * *")
    public void deleteExpiredData() {
        int days;
        try {
            days = retentionSettingsService.getRefreshTokenDays();
        } catch (Exception ex) {
            log.warn("Refresh token retention skipped: failed to read settings ({})", ex.getMessage());
            return;
        }

        if (days <= 0) {
            log.info("Refresh token retention: disabled (retentionDays={})", days);
            return;
        }

        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        int deleted = refreshTokenRepository.deleteExpiredBefore(cutoff);
        if (deleted == 0) {
            log.debug("Refresh token retention: nothing to delete (older than {})", cutoff);
            return;
        }
        log.info("Refresh token retention: deleted {} record(s) revoked/expired before {} ({} days)",
                deleted, cutoff, days);
    }
}
