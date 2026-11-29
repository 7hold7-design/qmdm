package com.qmdm.job;

import com.qmdm.repository.AuditLogRepository;
import com.qmdm.service.RetentionSettingsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты ротации журнала аудита ({@link AuditLogRetentionJob}).
 *
 * <p>Критичные инварианты:
 * <ul>
 *   <li>{@code 0} — удаление выключено (не «удалить всё»);</li>
 *   <li>cutoff считается с офсетом (колонка {@code TIMESTAMPTZ} — абсолютный момент);</li>
 *   <li>факт самоочистки журнала фиксируется одной системной записью;</li>
 *   <li>при нулевом удалении системная запись НЕ пишется (журнал не засоряется).</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuditLogRetentionJobTest {

    @Mock
    private AuditLogRepository auditLogRepository;
    @Mock
    private RetentionSettingsService retentionSettingsService;

    @InjectMocks
    private AuditLogRetentionJob job;

    @Test
    @DisplayName("365 дней: удаляются записи старше cutoff, затем пишется системная запись о самоочистке")
    void deletesOlderThanConfiguredWindow() {
        when(retentionSettingsService.getAuditLogDays()).thenReturn(365);
        when(auditLogRepository.deleteByCreatedAtBefore(any())).thenReturn(5);

        job.deleteExpiredData();

        ArgumentCaptor<OffsetDateTime> cutoffCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(auditLogRepository).deleteByCreatedAtBefore(cutoffCaptor.capture());
        OffsetDateTime expected = OffsetDateTime.now(ZoneOffset.UTC).minusDays(365);
        assertTrue(Math.abs(Duration.between(expected, cutoffCaptor.getValue()).toMinutes()) < 5,
                "cutoff должен отстоять от «сейчас» примерно на срок хранения (с офсетом)");

        // Одна системная запись о самоочистке — журнал «очистка журнала» остаётся видимым.
        ArgumentCaptor<com.qmdm.model.AuditLog> entryCaptor =
                ArgumentCaptor.forClass(com.qmdm.model.AuditLog.class);
        verify(auditLogRepository).save(entryCaptor.capture());
        assertEquals(AuditLogRetentionJob.SYSTEM_USER, entryCaptor.getValue().getUsername());
        assertEquals("DELETE", entryCaptor.getValue().getAction());
        assertEquals("AUDIT_LOG", entryCaptor.getValue().getEntityType());
    }

    @Test
    @DisplayName("0 дней: удаление выключено — репозиторий не вызывается, системной записи нет")
    void zeroDaysDisablesDeletion() {
        when(retentionSettingsService.getAuditLogDays()).thenReturn(0);

        job.deleteExpiredData();

        verify(auditLogRepository, never()).deleteByCreatedAtBefore(any());
        verify(auditLogRepository, never()).save(any());
    }

    @Test
    @DisplayName("Ничего не удалено — системная запись не пишется (журнал не засоряется)")
    void noSelfEntryWhenNothingDeleted() {
        when(retentionSettingsService.getAuditLogDays()).thenReturn(365);
        when(auditLogRepository.deleteByCreatedAtBefore(any())).thenReturn(0);

        job.deleteExpiredData();

        verify(auditLogRepository, times(1)).deleteByCreatedAtBefore(any());
        verify(auditLogRepository, never()).save(any());
    }

    @Test
    @DisplayName("Ошибка чтения настроек — джоб завершается без удаления (не роняем планировщик)")
    void settingsReadFailureIsSafe() {
        when(retentionSettingsService.getAuditLogDays()).thenThrow(new RuntimeException("db"));

        job.deleteExpiredData();

        verify(auditLogRepository, never()).deleteByCreatedAtBefore(any());
    }
}
