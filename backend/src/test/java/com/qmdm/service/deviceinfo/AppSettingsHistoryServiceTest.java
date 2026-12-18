package com.qmdm.service.deviceinfo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.hmdm.ApplicationSetting;
import com.qmdm.dto.hmdm.DeviceInfo;
import com.qmdm.model.Alert;
import com.qmdm.model.Device;
import com.qmdm.model.DeviceAppSettingsHistory;
import com.qmdm.repository.DeviceAppSettingsHistoryRepository;
import com.qmdm.service.AlertService;
import com.qmdm.service.AlertSettingsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты записи истории «Настроек приложений» ({@link AppSettingsHistoryService}, техдолг №45.3)
 * и оповещений об изменениях (срез 4).
 */
class AppSettingsHistoryServiceTest {

    private final DeviceAppSettingsHistoryRepository repository =
            mock(DeviceAppSettingsHistoryRepository.class);
    private final AlertSettingsService alertSettingsService = mock(AlertSettingsService.class);
    private final AlertService alertService = mock(AlertService.class);

    private AppSettingsHistoryService service() {
        return new AppSettingsHistoryService(repository, alertSettingsService, alertService);
    }

    private static Device device() {
        Device device = new Device();
        device.setId("uuid-1");
        device.setDeviceId("RF8N90KMN9J");
        return device;
    }

    private static ApplicationSetting setting(String pkg, String name, String value) {
        ApplicationSetting s = new ApplicationSetting();
        s.setPackageId(pkg);
        s.setName(name);
        s.setValue(value);
        s.setLastUpdate(1L);
        return s;
    }

    private static String snapshot(ApplicationSetting... items) throws Exception {
        DeviceInfo info = new DeviceInfo();
        info.setApplicationSettings(List.of(items));
        return new ObjectMapper().writeValueAsString(info);
    }

    @Test
    @DisplayName("Изменение значения → одна строка журнала (CHANGED) с номером и UUID устройства")
    @SuppressWarnings("unchecked")
    void recordsChange() throws Exception {
        service().recordTransitions(
                snapshot(setting("a.b", "x", "1")),
                device(),
                List.of(setting("a.b", "x", "2")));

        ArgumentCaptor<List<DeviceAppSettingsHistory>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(captor.capture());

        assertEquals(1, captor.getValue().size());
        DeviceAppSettingsHistory row = captor.getValue().get(0);
        assertEquals("RF8N90KMN9J", row.getDeviceNumber());
        assertEquals("uuid-1", row.getDeviceId());
        assertEquals("CHANGED", row.getChangeType());
        assertEquals("2", row.getValue());
        assertNotNull(row.getDetectedAt());
    }

    @Test
    @DisplayName("Значение не изменилось → saveAll не вызывается (журнал не растёт впустую)")
    void noChangesNoWrite() throws Exception {
        service().recordTransitions(
                snapshot(setting("a.b", "x", "1")),
                device(),
                List.of(setting("a.b", "x", "1")));

        verify(repository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("Первый отчёт (нет старого снимка) → настройки пишутся как FIRST_SEEN")
    void firstReport() {
        service().recordTransitions(null, device(), List.of(setting("a.b", "x", "1")));
        verify(repository).saveAll(anyList());
    }

    @Test
    @DisplayName("Битый старый снимок не роняет запись (трактуется как «нет данных»)")
    void brokenPreviousSnapshot() {
        service().recordTransitions("{not-json", device(), List.of(setting("a.b", "x", "1")));
        verify(repository).saveAll(anyList());
    }

    // ================= Оповещения (срез 4) =================

    @Test
    @DisplayName("Флаг включён: изменение → оповещение APP_SETTING_CHANGED без значения настройки")
    void createsAlertWhenEnabled() throws Exception {
        when(alertSettingsService.isAppSettingsEnabled()).thenReturn(true);

        service().recordTransitions(
                snapshot(setting("a.b", "x", "1")),
                device(),
                List.of(setting("a.b", "x", "2")));

        ArgumentCaptor<Alert> captor = ArgumentCaptor.forClass(Alert.class);
        verify(alertService).create(captor.capture());
        Alert alert = captor.getValue();
        assertEquals(Alert.TYPE_APP_SETTING_CHANGED, alert.getType());
        assertEquals("RF8N90KMN9J", alert.getDeviceId());
        assertNotNull(alert.getMessage());
        assertFalse(alert.getMessage().contains("2"),
                "значение настройки не должно попадать во внешний канал");
    }

    @Test
    @DisplayName("Флаг выключен (дефолт) → оповещений нет")
    void noAlertWhenDisabled() throws Exception {
        // isAppSettingsEnabled() по умолчанию false (Mockito)
        service().recordTransitions(
                snapshot(setting("a.b", "x", "1")),
                device(),
                List.of(setting("a.b", "x", "2")));

        verify(alertService, never()).create(any(Alert.class));
    }

    @Test
    @DisplayName("FIRST_SEEN оповещения не даёт (это базовый снимок, а не изменение)")
    void firstSeenNoAlert() {
        when(alertSettingsService.isAppSettingsEnabled()).thenReturn(true);

        service().recordTransitions(null, device(), List.of(setting("a.b", "x", "1")));

        verify(alertService, never()).create(any(Alert.class));
    }

    @Test
    @DisplayName("Число оповещений на один отчёт ограничено (защита от «шторма»)")
    void alertsCapped() throws Exception {
        when(alertSettingsService.isAppSettingsEnabled()).thenReturn(true);

        List<ApplicationSetting> previous = new ArrayList<>();
        List<ApplicationSetting> current = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            previous.add(setting("a.b", "k" + i, "1"));
            current.add(setting("a.b", "k" + i, "2"));
        }

        service().recordTransitions(
                snapshot(previous.toArray(new ApplicationSetting[0])), device(), current);

        verify(alertService, times(20)).create(any(Alert.class));
    }
}
