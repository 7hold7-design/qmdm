package com.qmdm.service.deviceinfo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.ConfigurationApplicationSettingResponse;
import com.qmdm.dto.hmdm.DeviceInfo;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApplicationSetting;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationApplicationSettingRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты применения сообщённого устройством значения в конфигурацию ({@link DeviceAppSettingsService}).
 *
 * <p>Проверяются именно границы безопасности: значение берётся только из снимка, политику
 * «только чтение» обойти нельзя, без конфигурации записывать некуда, а неизвестная настройка
 * не создаёт «пустую» строку в конфигурации.
 */
class DeviceAppSettingsServiceTest {

    private static final String DEVICE_ID = "RF8N90KMN9J";
    private static final String CONFIG_ID = "00000000-0000-0000-0000-000000000001";
    private static final String PKG = "kz.qurity.mdm.launcher";

    private final DeviceRepository deviceRepository = mock(DeviceRepository.class);
    private final ConfigurationRepository configurationRepository = mock(ConfigurationRepository.class);
    private final ConfigurationApplicationSettingRepository settingRepository =
            mock(ConfigurationApplicationSettingRepository.class);

    private DeviceAppSettingsService service() {
        return new DeviceAppSettingsService(deviceRepository, configurationRepository, settingRepository);
    }

    private Device deviceWithSnapshot(String json) {
        Device device = new Device();
        device.setDeviceId(DEVICE_ID);
        device.setConfigurationId(CONFIG_ID);
        device.setInfo(json);
        return device;
    }

    private String snapshot(String packageId, String name, String value) throws Exception {
        DeviceInfo info = new DeviceInfo();
        com.qmdm.dto.hmdm.ApplicationSetting setting = new com.qmdm.dto.hmdm.ApplicationSetting();
        setting.setPackageId(packageId);
        setting.setName(name);
        setting.setValue(value);
        setting.setLastUpdate(1_700_000_000_000L);
        info.setApplicationSettings(List.of(setting));
        return new ObjectMapper().writeValueAsString(info);
    }

    @Test
    @DisplayName("Happy path: значение берётся из снимка, lastUpdate — серверное «сейчас»")
    void appliesReportedValue() throws Exception {
        when(deviceRepository.findByDeviceId(DEVICE_ID))
                .thenReturn(Optional.of(deviceWithSnapshot(snapshot(PKG, "proxy", "10.0.0.5:8080"))));
        when(configurationRepository.findById(CONFIG_ID)).thenReturn(Optional.of(new Configuration()));
        when(settingRepository.findByConfigurationIdAndPackageIdAndName(CONFIG_ID, PKG, "proxy"))
                .thenReturn(Optional.empty());
        when(settingRepository.save(any(ConfigurationApplicationSetting.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        long before = System.currentTimeMillis();
        ConfigurationApplicationSettingResponse response =
                service().applyReportedValue(DEVICE_ID, PKG, "proxy");

        ArgumentCaptor<ConfigurationApplicationSetting> saved =
                ArgumentCaptor.forClass(ConfigurationApplicationSetting.class);
        verify(settingRepository).save(saved.capture());
        ConfigurationApplicationSetting row = saved.getValue();

        assertEquals("10.0.0.5:8080", row.getValue());
        assertEquals(PKG, row.getPackageId());
        assertEquals("proxy", row.getName());
        assertFalse(Boolean.TRUE.equals(row.getReadonly()), "новая строка — writable");
        assertNotNull(row.getLastUpdate());
        assertTrue(row.getLastUpdate() >= before, "lastUpdate должен быть серверным «сейчас»");
        assertEquals("10.0.0.5:8080", response.getSettingValue());
    }

    @Test
    @DisplayName("Политику «только чтение» обойти нельзя: 409 и запись не выполняется")
    void refusesReadOnlySetting() throws Exception {
        when(deviceRepository.findByDeviceId(DEVICE_ID))
                .thenReturn(Optional.of(deviceWithSnapshot(snapshot(PKG, "proxy", "10.0.0.5:8080"))));
        when(configurationRepository.findById(CONFIG_ID)).thenReturn(Optional.of(new Configuration()));
        ConfigurationApplicationSetting existing = new ConfigurationApplicationSetting();
        existing.setReadonly(Boolean.TRUE);
        when(settingRepository.findByConfigurationIdAndPackageIdAndName(CONFIG_ID, PKG, "proxy"))
                .thenReturn(Optional.of(existing));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service().applyReportedValue(DEVICE_ID, PKG, "proxy"));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(settingRepository, never()).save(any(ConfigurationApplicationSetting.class));
    }

    @Test
    @DisplayName("Устройства нет в БД: 404")
    void unknownDevice() {
        when(deviceRepository.findByDeviceId(DEVICE_ID)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service().applyReportedValue(DEVICE_ID, PKG, "proxy"));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    @Test
    @DisplayName("Устройству не назначена конфигурация: 400 (записывать некуда)")
    void deviceWithoutConfiguration() {
        Device device = new Device();
        device.setDeviceId(DEVICE_ID);
        when(deviceRepository.findByDeviceId(DEVICE_ID)).thenReturn(Optional.of(device));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service().applyReportedValue(DEVICE_ID, PKG, "proxy"));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    @DisplayName("Устройство не сообщало эту настройку: 404 (и строка в конфигурации не создаётся)")
    void settingNotReported() throws Exception {
        when(deviceRepository.findByDeviceId(DEVICE_ID))
                .thenReturn(Optional.of(deviceWithSnapshot(snapshot(PKG, "proxy", "10.0.0.5:8080"))));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service().applyReportedValue(DEVICE_ID, PKG, "other_setting"));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verify(settingRepository, never()).save(any(ConfigurationApplicationSetting.class));
    }

    @Test
    @DisplayName("Битый снимок device info не превращается в 500 — это «нет данных» (404)")
    void brokenSnapshotIsNotServerError() {
        when(deviceRepository.findByDeviceId(DEVICE_ID))
                .thenReturn(Optional.of(deviceWithSnapshot("{not-json")));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service().applyReportedValue(DEVICE_ID, PKG, "proxy"));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verify(configurationRepository, never()).findById(anyString());
        verify(settingRepository, never()).save(any(ConfigurationApplicationSetting.class));
        verify(configurationRepository, never()).findById(eq(CONFIG_ID));
    }
}
