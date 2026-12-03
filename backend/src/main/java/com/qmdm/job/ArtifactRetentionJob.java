package com.qmdm.job;

import com.qmdm.model.DeviceArtifact;
import com.qmdm.repository.DeviceAppInventoryRepository;
import com.qmdm.repository.DeviceFileListingRepository;
import com.qmdm.service.ArtifactService;
import com.qmdm.service.ArtifactSettingsService;
import com.qmdm.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Ретеншен артефактов удалённой поддержки (B3).
 *
 * <p><b>Зачем.</b> Каждый снимок экрана и выгруженный файл — приватные данные рабочего
 * места. Хранить их бессрочно нельзя: это и рост хранилища, и лишние персональные данные
 * в системе ({@code 04-security-mdm.md} §7.4). Срок задаёт администратор
 * ({@code artifacts.retention.days}).
 *
 * <p><b>Безопасный дефолт:</b> {@code 0} — «не удалять автоматически». Лучше не удалить,
 * чем уничтожить материалы разбора инцидента, которые владелец не разрешал чистить.
 *
 * <p><b>Что не трогаем.</b> Запросы в статусе {@code PENDING}: администратор их ещё ждёт,
 * а устройство может ответить только после перезагрузки. Удаляем лишь полученные
 * ({@code READY}) и проваленные ({@code FAILED}).
 *
 * <p><b>Аудит:</b> удаление артефактов — уничтожение данных, фиксируется при фактическом
 * удалении ({@code 04-security-mdm.md} §7.2). Содержимое и пути в {@code details} не пишутся.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ArtifactRetentionJob {

    private final ArtifactService artifactService;
    private final ArtifactSettingsService artifactSettingsService;
    private final DeviceFileListingRepository listingRepository;
    private final DeviceAppInventoryRepository appInventoryRepository;
    private final AuditService auditService;

    /**
     * Снимки каталогов живут сутки: это не данные, а «навигационный кэш» для выбора файла.
     * Отдельная настройка, потому что срок у них другой природы, чем у артефактов.
     */
    @Value("${qmdm.artifacts.listing-retention-days:1}")
    private int listingRetentionDays;

    /**
     * Снимки списка приложений живут сутки: это «навигационный кэш» для выбора приложений
     * при импорте в конфигурацию, а не данные.
     */
    @Value("${qmdm.deviceapps.retention-days:1}")
    private int appInventoryRetentionDays;

    /** Каждый день в 05:30 UTC (после ретеншена оповещений 05:00). */
    @Scheduled(cron = "0 30 5 * * *")
    public void deleteExpiredData() {
        int days;
        try {
            days = artifactSettingsService.getRetentionDays();
        } catch (Exception ex) {
            log.warn("Artifact retention skipped: failed to read settings ({})", ex.getMessage());
            return;
        }

        if (days <= 0) {
            log.info("Artifact retention: disabled (retentionDays={})", days);
        } else {
            LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
            List<DeviceArtifact> expired = artifactService.findExpired(cutoff);
            if (expired.isEmpty()) {
                log.debug("Artifact retention: nothing to delete (older than {})", cutoff);
            } else {
                for (DeviceArtifact artifact : expired) {
                    artifactService.deleteArtifact(artifact);
                }
                log.info("Artifact retention: deleted {} artifact(s) older than {} ({} days)",
                        expired.size(), cutoff, days);
                auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_ARTIFACT,
                        null, Map.of("scope", "retention", "deleted", expired.size()));
            }
        }

        deleteExpiredListings();
        deleteExpiredAppInventory();
    }

    /** Снимки списка приложений удаляются по своему сроку (по умолчанию — сутки). */
    private void deleteExpiredAppInventory() {
        if (appInventoryRetentionDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(appInventoryRetentionDays);
        int deleted = appInventoryRepository.deleteOlderThan(cutoff);
        if (deleted > 0) {
            log.info("App inventory retention: deleted {} inventory(ies) older than {} ({} days)",
                    deleted, cutoff, appInventoryRetentionDays);
        }
    }

    /** Снимки каталогов удаляются по своему сроку (по умолчанию — сутки). */
    private void deleteExpiredListings() {
        if (listingRetentionDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(listingRetentionDays);
        int deleted = listingRepository.deleteOlderThan(cutoff);
        if (deleted > 0) {
            log.info("File listing retention: deleted {} listing(s) older than {} ({} days)",
                    deleted, cutoff, listingRetentionDays);
        }
    }
}
