package com.qmdm.job;

import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceLogRepository;
import com.qmdm.repository.DeviceRepository;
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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты ротации удалённых логов ({@link DeviceLogRetentionJob}).
 *
 * <p>Критичные инварианты (нельзя «просто удалить всё старое»):
 * <ul>
 *   <li>{@code log_retention_days = 0} — автоматическое удаление <b>выключено</b>
 *       (осознанное решение владельца, а не «удалить всё»);</li>
 *   <li>{@code null}/отрицательное значение — политика не задана → <b>не удаляем</b>
 *       (безопасный дефолт: лучше не удалить, чем удалить лишнее);</li>
 *   <li>граница периода считается по времени <b>приёма сервером</b>, а не по часам устройства;</li>
 *   <li>устройства без конфигурации не чистятся (нет источника политики).</li>
 * </ul>
 *
 * <p>Дополнительно проверяется, что факт удаления телеметрии попадает в аудит
 * ({@code 04-security-mdm.md} §7) и что при нулевом удалении журнал не засоряется.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeviceLogRetentionJobTest {

    @Mock
    private ConfigurationRepository configurationRepository;
    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private DeviceLogRepository deviceLogRepository;
    @Mock
    private AuditService auditService;
    /** Глобальные сроки (устройства без конфигурации) — добавлено с единым разделом «Хранение данных». */
    @Mock
    private RetentionSettingsService retentionSettingsService;
    /** Эффективные серверные значения (конфигурация + профили, Phase 2) — источник срока. */
    @Mock
    private com.qmdm.service.profile.DevicePolicyService devicePolicyService;

    @InjectMocks
    private DeviceLogRetentionJob job;

    /** Конфигурации по id — источник эффективного срока в тестах (профилей нет). */
    private final java.util.Map<String, Configuration> configs = new java.util.HashMap<>();

    private Configuration config(String id, Integer retentionDays) {
        Configuration c = new Configuration();
        c.setId(id);
        c.setName(id);
        c.setLogRetentionDays(retentionDays);
        configs.put(id, c);
        return c;
    }

    private static Device device(String deviceId, String configurationId) {
        Device d = new Device();
        d.setDeviceId(deviceId);
        d.setConfigurationId(configurationId);
        return d;
    }

    /** Устройства в БД + эффективные сроки: значения конфигурации (профилей в тестах нет). */
    private void given(String configurationId, Integer retentionDays, Device... devices) {
        config(configurationId, retentionDays);
        when(deviceRepository.findAll()).thenReturn(new java.util.ArrayList<>(List.of(devices)));

        java.util.Map<String, com.qmdm.service.profile.ServerPolicyView> views = new java.util.LinkedHashMap<>();
        for (Device device : devices) {
            Configuration source = device.getConfigurationId() == null
                    ? null : configs.get(device.getConfigurationId());
            views.put(device.getDeviceId(), com.qmdm.service.profile.ServerPolicyView.merge(
                    device.getConfigurationId(), com.qmdm.service.profile.ServerPolicyView.base(source), null));
        }
        when(devicePolicyService.effectiveAll(anyList())).thenReturn(views);
    }

    @Test
    @DisplayName("Политика 30 дней: удаляются логи, принятые раньше cutoff (окно ~30 суток)")
    void deletesOlderThanConfiguredWindow() {
        given("c1", 30, device("dev-1", "c1"), device("dev-2", "c1"));
        when(deviceLogRepository.deleteByDeviceNumberInAndReceivedAtBefore(anyList(), any()))
                .thenReturn(7);

        job.deleteExpiredData();

        ArgumentCaptor<List<String>> numbersCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<LocalDateTime> cutoffCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(deviceLogRepository).deleteByDeviceNumberInAndReceivedAtBefore(
                numbersCaptor.capture(), cutoffCaptor.capture());

        assertEquals(List.of("dev-1", "dev-2"), numbersCaptor.getValue(),
                "в device_log хранится device_id устройства — фильтруем по нему");
        LocalDateTime expected = LocalDateTime.now().minusDays(30);
        assertTrue(Math.abs(Duration.between(expected, cutoffCaptor.getValue()).toMinutes()) < 5,
                "cutoff должен отстоять от «сейчас» примерно на срок хранения");
    }

    @Test
    @DisplayName("Политика 0: удаление выключено — репозиторий не вызывается (данные не теряются)")
    void zeroDaysDisablesDeletion() {
        given("c1", 0, device("dev-1", "c1"));

        job.deleteExpiredData();

        verify(deviceLogRepository, never()).deleteByDeviceNumberInAndReceivedAtBefore(anyList(), any());
        verify(auditService, never()).record(anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("Политика null: не задана — не удаляем (безопасный дефолт), аудита нет")
    void nullDaysSkipsDeletion() {
        given("c1", null, device("dev-1", "c1"));

        job.deleteExpiredData();

        verify(deviceLogRepository, never()).deleteByDeviceNumberInAndReceivedAtBefore(anyList(), any());
        verify(auditService, never()).record(anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("Отрицательное значение: трактуем как выключено, а не как «удалить за прошлое»")
    void negativeDaysDisablesDeletion() {
        given("c1", -5, device("dev-1", "c1"));

        job.deleteExpiredData();

        verify(deviceLogRepository, never()).deleteByDeviceNumberInAndReceivedAtBefore(anyList(), any());
    }

    @Test
    @DisplayName("Устройства без конфигурации не чистятся, другие конфигурации обрабатываются")
    void devicesWithoutConfigurationSkipped() {
        // Устройство без конфигурации не чистится; устройство с конфигурацией — чистится.
        given("c2", 10, device("dev-0", null), device("dev-9", "c2"));
        when(deviceLogRepository.deleteByDeviceNumberInAndReceivedAtBefore(anyList(), any()))
                .thenReturn(3);

        job.deleteExpiredData();

        verify(deviceLogRepository, times(1))
                .deleteByDeviceNumberInAndReceivedAtBefore(anyList(), any());
    }

    @Test
    @DisplayName("Факт удаления пишется в аудит типа DELETE/DEVICE_LOG (scope=retention)")
    void deletionIsAudited() {
        given("c1", 14, device("dev-1", "c1"));
        when(deviceLogRepository.deleteByDeviceNumberInAndReceivedAtBefore(anyList(), any()))
                .thenReturn(42);

        job.deleteExpiredData();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> detailsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).record(eq(AuditService.ACTION_DELETE),
                eq(AuditService.ENTITY_DEVICE_LOG), eq(null), detailsCaptor.capture());

        assertEquals(42, detailsCaptor.getValue().get("deleted"));
        assertEquals("retention", detailsCaptor.getValue().get("scope"),
                "ручную и автоматическую очистку в журнале различаем");
    }

    @Test
    @DisplayName("Нет удалённых строк — аудит не пишется (журнал не засоряется ежедневными «нулями»)")
    void noAuditWhenNothingDeleted() {
        given("c1", 30, device("dev-1", "c1"));
        when(deviceLogRepository.deleteByDeviceNumberInAndReceivedAtBefore(anyList(), any()))
                .thenReturn(0);

        job.deleteExpiredData();

        verify(auditService, never()).record(anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("Нет конфигураций — джоб завершается тихо (без обращений к БД и аудита)")
    void noConfigurationsIsSafe() {
        given("c1", 30);   // конфигурация есть, устройств нет

        job.deleteExpiredData();

        verify(deviceLogRepository, never()).deleteByDeviceNumberInAndReceivedAtBefore(anyList(), any());
        verify(auditService, never()).record(anyString(), anyString(), any(), any());
    }
}

