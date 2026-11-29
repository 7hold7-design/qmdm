package com.qmdm.service;

import com.qmdm.dto.settings.RetentionSettingsDto;
import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты единых политик хранения ({@link RetentionSettingsService}).
 *
 * <p>Инварианты: отсутствие ключа → дефолт; битое значение → дефолт (раздел не ломается);
 * значение вне диапазона → дефолт; {@code update} клампит и сохраняет известные ключи.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RetentionSettingsServiceTest {

    @Mock
    private AppSettingRepository repository;

    @InjectMocks
    private RetentionSettingsService service;

    private static AppSetting setting(String value) {
        AppSetting s = new AppSetting();
        s.setValue(value);
        return s;
    }

    @Test
    @DisplayName("Ключей нет: возвращаются дефолты (audit=365, push=90, location=7)")
    void defaultsWhenMissing() {
        when(repository.findById(anyString())).thenReturn(Optional.empty());

        RetentionSettingsDto dto = service.getSettings();

        assertEquals(365, dto.getAuditLogDays());
        assertEquals(90, dto.getPushHistoryDays());
        assertEquals(7, dto.getLocationDays());
        assertEquals(30, dto.getDeviceLogDays());
    }

    @Test
    @DisplayName("Битое значение в БД → дефолт (раздел «Хранение данных» не ломается)")
    void brokenValueFallsBackToDefault() {
        when(repository.findById(anyString())).thenReturn(Optional.of(setting("not-a-number")));

        RetentionSettingsDto dto = service.getSettings();

        assertEquals(365, dto.getAuditLogDays());
        assertEquals(90, dto.getPushHistoryDays());
    }

    @Test
    @DisplayName("Значение вне диапазона (напр. 999999) → дефолт")
    void outOfRangeFallsBackToDefault() {
        when(repository.findById(anyString())).thenReturn(Optional.of(setting("999999")));

        RetentionSettingsDto dto = service.getSettings();

        assertEquals(365, dto.getAuditLogDays());
    }

    @Test
    @DisplayName("Корректное значение читается как есть")
    void readsStoredValue() {
        // Общий стаб ПЕРВЫМ, частный — ПОСЛЕДНИМ (в Mockito побеждает последний матчинг).
        when(repository.findById(anyString())).thenReturn(Optional.empty());
        when(repository.findById(RetentionSettingsService.KEY_AUDIT_LOG_DAYS))
                .thenReturn(Optional.of(setting("180")));

        assertEquals(180, service.getAuditLogDays());
    }

    @Test
    @DisplayName("update: отрицательное значение клампится к 0 («не удалять»), ключи сохраняются")
    void updateClampsNegativeToZero() {
        // Пустой репозиторий: save создаёт новый AppSetting с корректным key.
        when(repository.findById(anyString())).thenReturn(Optional.empty());

        RetentionSettingsDto req = new RetentionSettingsDto();
        req.setAuditLogDays(-5);
        req.setPushHistoryDays(null);
        req.setLocationDays(14);
        service.update(req);

        // Проверяем, что для audit сохранилось именно 0.
        ArgumentCaptor<AppSetting> captor = ArgumentCaptor.forClass(AppSetting.class);
        verify(repository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        boolean auditZero = captor.getAllValues().stream().anyMatch(s ->
                RetentionSettingsService.KEY_AUDIT_LOG_DAYS.equals(s.getKey())
                        && "0".equals(s.getValue()));
        assertTrue(auditZero, "отрицательное значение срока должно стать 0 (не удалять)");
    }
}
