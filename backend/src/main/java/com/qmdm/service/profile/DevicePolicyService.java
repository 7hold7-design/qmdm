package com.qmdm.service.profile;

import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Эффективные <b>серверные</b> значения устройства (Phase 2): конфигурация + переопределения
 * профилей, без записи в БД.
 *
 * <p><b>Где используется.</b> Всё, что сервер решает сам: оценка соответствия
 * ({@code ComplianceService}), сроки хранения телеметрии ({@code DeviceLogRetentionJob},
 * {@code DetailedInfoRetentionJob}). До Phase 2 эти потребители читали {@code Configuration}
 * напрямую, поэтому профиль на них не влиял, а панель и устройство расходились.
 *
 * <p><b>Пакетный режим обязателен для джобов.</b> {@link #effectiveAll(List)} делает по одному
 * запросу на конфигурации, группы, назначения, профили и значения — обход всего парка не
 * превращается в N+1 (иначе ежедневный ретеншен упирался бы в БД).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DevicePolicyService {

    private final ConfigurationRepository configurationRepository;
    private final DeviceProfileService deviceProfileService;

    /** Эффективные серверные значения одного устройства. */
    @Transactional(readOnly = true)
    public ServerPolicyView effective(Device device) {
        if (device == null) {
            return ServerPolicyView.empty();
        }
        return effectiveAll(List.of(device))
                .getOrDefault(device.getDeviceId(), ServerPolicyView.empty());
    }

    /**
     * Эффективные серверные значения набора устройств.
     *
     * @return {@code deviceId → вид значений} (для устройства без конфигурации — значения только
     *         из применённых профилей)
     */
    @Transactional(readOnly = true)
    public Map<String, ServerPolicyView> effectiveAll(List<Device> devices) {
        Map<String, ServerPolicyView> result = new HashMap<>();
        if (devices == null || devices.isEmpty()) {
            return result;
        }

        // Конфигурации — одним запросом (в джобах устройств тысячи).
        Set<String> configIds = new HashSet<>();
        for (Device device : devices) {
            if (device.getConfigurationId() != null) {
                configIds.add(device.getConfigurationId());
            }
        }
        Map<String, Configuration> configs = new HashMap<>();
        if (!configIds.isEmpty()) {
            for (Configuration config : configurationRepository.findAllById(configIds)) {
                configs.put(config.getId(), config);
            }
        }

        Map<String, List<EffectiveSettingsResolver.Applicable>> applicable =
                deviceProfileService.applicableProfilesByDevice(devices);

        for (Device device : devices) {
            Configuration config = device.getConfigurationId() == null
                    ? null : configs.get(device.getConfigurationId());
            List<EffectiveSettingsResolver.Applicable> profiles =
                    applicable.getOrDefault(device.getDeviceId(), List.of());

            // target = null: нужны только источники значений. Серверные политики в сущность
            // конфигурации не пишутся — иначе переопределение досталось бы всему парку.
            EffectiveSettingsResolver.Result resolved = EffectiveSettingsResolver.apply(null, profiles);
            Map<String, String> applied = new LinkedHashMap<>();
            resolved.applied().forEach((key, value) -> applied.put(key, value.value()));

            result.put(device.getDeviceId(),
                    ServerPolicyView.merge(device.getConfigurationId(), ServerPolicyView.base(config), applied));

            if (!resolved.blockedFields().isEmpty()) {
                // Возможно только при данных, попавших в БД в обход API (назначение на группу
                // опасных полей отклоняется сервисом). Значения не логируем — только ключи.
                log.warn("Device {}: dangerous profile fields ignored at group level: {}",
                        device.getDeviceId(), new ArrayList<>(resolved.blockedFields()));
            }
        }
        return result;
    }
}
