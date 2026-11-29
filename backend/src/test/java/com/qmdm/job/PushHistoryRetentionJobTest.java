package com.qmdm.job;

import com.qmdm.repository.PushHistoryRepository;
import com.qmdm.service.AuditService;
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
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты ротации истории push-сообщений ({@link PushHistoryRetentionJob}).
 *
 * <p>Инварианты: {@code 0} — выключено; cutoff типа {@code LocalDateTime} (колонка
 * {@code TIMESTAMP}); аудит только при фактическом удалении; сбой настроек безопасен.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PushHistoryRetentionJobTest {

    @Mock
    private PushHistoryRepository pushHistoryRepository;
    @Mock
    private RetentionSettingsService retentionSettingsService;
    @Mock
    private AuditService auditService;

    @InjectMocks
    private PushHistoryRetentionJob job;

    @Test
    @DisplayName("90 дней: удаляются записи старше cutoff, факт пишется в аудит (scope=retention)")
    void deletesOlderThanConfiguredWindowAndAudits() {
        when(retentionSettingsService.getPushHistoryDays()).thenReturn(90);
        when(pushHistoryRepository.deleteByCreatedAtBefore(any())).thenReturn(12);

        job.deleteExpiredData();

        ArgumentCaptor<LocalDateTime> cutoffCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(pushHistoryRepository).deleteByCreatedAtBefore(cutoffCaptor.capture());
        LocalDateTime expected = LocalDateTime.now().minusDays(90);
        assertTrue(Math.abs(Duration.between(expected, cutoffCaptor.getValue()).toMinutes()) < 5);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> detailsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).record(eq(AuditService.ACTION_DELETE), eq(AuditService.ENTITY_PUSH),
                eq(null), detailsCaptor.capture());
        assertEquals(12, detailsCaptor.getValue().get("deleted"));
        assertEquals("retention", detailsCaptor.getValue().get("scope"));
    }

    @Test
    @DisplayName("0 дней: удаление выключено — репозиторий и аудит не вызываются")
    void zeroDaysDisablesDeletion() {
        when(retentionSettingsService.getPushHistoryDays()).thenReturn(0);

        job.deleteExpiredData();

        verify(pushHistoryRepository, never()).deleteByCreatedAtBefore(any());
        verify(auditService, never()).record(anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("Ничего не удалено — аудит не пишется")
    void noAuditWhenNothingDeleted() {
        when(retentionSettingsService.getPushHistoryDays()).thenReturn(90);
        when(pushHistoryRepository.deleteByCreatedAtBefore(any())).thenReturn(0);

        job.deleteExpiredData();

        verify(auditService, never()).record(anyString(), anyString(), any(), any());
    }
}
