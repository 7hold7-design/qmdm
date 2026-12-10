package com.qmdm.service.deviceinfo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.ConfigurationApplicationSettingResponse;
import com.qmdm.dto.hmdm.ApplicationSetting;
import com.qmdm.dto.hmdm.DeviceInfo;
import com.qmdm.mapper.ConfigurationApplicationSettingMapper;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApplicationSetting;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationApplicationSettingRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Применение значения «Настройки приложения», сообщённого устройством, в конфигурацию устройства
 * (срез 2 фичи «Настройки приложений», техдолг №45.2, вариант C — «компромисс»).
 *
 * <p><b>Почему ручное действие, а не автозапись.</b> Конфигурация общая для всех устройств, поэтому
 * автоматическая запись значения с одного устройства меняла бы политику парка «сама собой»: сбойный
 * или скомпрометированный клиент правил бы конфигурацию (`.clinerules/04-security-mdm.md` §2, §3.2).
 * Здесь решение принимает администратор, а действие восстановимо по аудиту.
 *
 * <p><b>Значение берётся только из снимка</b> {@code devices.info} — тело запроса несёт лишь адрес
 * настройки ({@code packageId} + {@code name}), поэтому подсунуть произвольное значение нельзя.
 * Строка с {@code readonly = true} не перезаписывается никогда (`409`).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceAppSettingsService {

    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;
    private final ConfigurationApplicationSettingRepository settingRepository;

    /**
     * Применяет сообщённое устройством значение в конфигурацию устройства.
     *
     * @throws ResponseStatusException 404 — устройство не найдено или не сообщало эту настройку;
     *                                 400 — устройству не назначена конфигурация / конфигурация не найдена;
     *                                 409 — настройка помечена «только чтение»
     */
    @Transactional
    public ConfigurationApplicationSettingResponse applyReportedValue(
            String deviceId, String packageId, String name) {

        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));

        String configurationId = device.getConfigurationId();
        if (configurationId == null || configurationId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Устройству не назначена конфигурация");
        }

        ApplicationSetting reported = DeviceReportedSettingsPolicy
                .find(readReportedSnapshot(device), packageId, name)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Устройство не сообщало эту настройку"));

        Configuration configuration = configurationRepository.findById(configurationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Конфигурация устройства не найдена"));

        ConfigurationApplicationSetting setting = settingRepository
                .findByConfigurationIdAndPackageIdAndName(configurationId, packageId, name)
                .orElse(null);

        if (setting != null && Boolean.TRUE.equals(setting.getReadonly())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Настройка помечена «только чтение» — устройство не должно её менять");
        }

        if (setting == null) {
            setting = new ConfigurationApplicationSetting();
            setting.setConfiguration(configuration);
            setting.setPackageId(packageId);
            setting.setName(name);
            setting.setType(reported.getType() > 0 ? reported.getType() : 1);
            setting.setReadonly(Boolean.FALSE);
        }
        setting.setValue(reported.getValue());
        // Серверное «сейчас»: после применения конфигурация обязана побеждать в клиентском merge
        // (иначе устройство с более свежим lastUpdate снова перетянуло бы значение на себя).
        setting.setLastUpdate(System.currentTimeMillis());

        ConfigurationApplicationSetting saved = settingRepository.save(setting);

        log.info("Reported app setting applied: deviceId={}, configurationId={}, packageId={}, name={}",
                deviceId, configurationId, packageId, name);

        return ConfigurationApplicationSettingMapper.INSTANCE.toResponse(saved);
    }

    /** Снимок «Настроек приложений» из {@code devices.info} (недоверенный, но уже санитизированный). */
    private List<ApplicationSetting> readReportedSnapshot(Device device) {
        String info = device.getInfo();
        if (info == null || info.isBlank()) {
            return List.of();
        }
        try {
            DeviceInfo parsed = new ObjectMapper().readValue(info, DeviceInfo.class);
            if (parsed != null && parsed.getApplicationSettings() != null) {
                return parsed.getApplicationSettings();
            }
        } catch (JsonProcessingException e) {
            // Снимок может быть от старого клиента/битым — это не ошибка сервера, просто «нет данных»
            log.warn("Cannot parse device info snapshot: deviceId={}", device.getDeviceId());
        }
        return List.of();
    }
}
