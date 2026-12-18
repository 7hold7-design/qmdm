package com.qmdm.service.security;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.dto.DeviceAdminPasswordDto;
import com.qmdm.dto.hmdm.DeviceInfo;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * Сборка ответа «производный пароль администратора устройства» (D20, панель).
 *
 * <p>Значение вычисляется {@link AdminPasswordPolicy} из той же identity, что использует клиент
 * (serial → IMEI → deviceId): панель берёт источники в приоритете «сообщённое устройством»
 * ({@code devices.info}) → {@code devices.properties} → {@code devices.device_id}. Дополнительно
 * сообщается, задан ли онлайн-пароль в конфигурации устройства — от этого зависит, сработает ли
 * производный ({@code .clinerules/01-android-client.md} §2.22).
 *
 * <p><b>Секретов не логируем:</b> в лог попадает только факт невозможности разобрать {@code info}
 * (без значений) — {@code .clinerules/04-security-mdm.md} §1.2.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdminPasswordService {

    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;

    /**
     * Описывает производный пароль администратора устройства.
     *
     * @param deviceId номер устройства ({@code devices.device_id})
     * @return DTO для панели; {@code 404}, если устройства нет
     */
    @Transactional(readOnly = true)
    public DeviceAdminPasswordDto describe(String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Устройство не найдено"));

        DeviceInfo info = parseInfo(device.getInfo());
        Map<String, String> props = device.getProperties() == null ? Map.of() : device.getProperties();

        // Порядок как на клиенте (AdminPasswordManager.resolveIdentity): serial → IMEI → deviceId.
        // Приоритет — у значения, сообщённого устройством (info): именно оно является источником
        // производного пароля на самом устройстве (в properties admin мог указать иное значение).
        String serial = AdminPasswordPolicy.firstUsable(
                info == null ? null : info.getSerial(), props.get("serial"));
        String imei = AdminPasswordPolicy.firstUsable(
                info == null ? null : info.getImei(), props.get("imei"));

        AdminPasswordPolicy.Identity identity =
                AdminPasswordPolicy.resolveIdentity(serial, imei, device.getDeviceId());
        String derived = identity.isPresent() ? AdminPasswordPolicy.deriveDefault(identity.value) : null;

        boolean onlineSet = isSet(configurationPassword(device));
        String effectiveSource = onlineSet ? "ONLINE" : (derived != null ? "DERIVED" : "NONE");

        DeviceAdminPasswordDto dto = new DeviceAdminPasswordDto();
        dto.setDeviceId(device.getDeviceId());
        dto.setIdentitySource(identity.source.name());
        dto.setIdentity(identity.value);
        dto.setDerivedPassword(derived);
        dto.setOnlinePasswordSet(onlineSet);
        dto.setEffectiveSource(effectiveSource);
        dto.setWarning(buildWarning(onlineSet, identity));
        return dto;
    }

    /** Хеш онлайн-пароля конфигурации устройства либо {@code null} (не задан/нет конфигурации). */
    private String configurationPassword(Device device) {
        String configId = device.getConfigurationId();
        if (configId == null || configId.isBlank()) {
            return null;
        }
        return configurationRepository.findById(configId)
                .map(Configuration::getPassword)
                .orElse(null);
    }

    /** Разбор снимка {@code device.info} (JSONB) — только нужные поля; ошибка не ломает запрос. */
    private DeviceInfo parseInfo(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            ObjectMapper mapper = new ObjectMapper()
                    .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
            return mapper.readValue(json, DeviceInfo.class);
        } catch (Exception e) {
            // Значения не логируем (04-security-mdm.md §1.2) — только корень причины.
            log.warn("Не удалось разобрать device.info: {}", e.getMessage());
            return null;
        }
    }

    private static boolean isSet(String value) {
        return value != null && !value.trim().isEmpty();
    }

    /** Оговорки для UI: сервер не знает о локальном override; identity может быть не от serial. */
    private String buildWarning(boolean onlineSet, AdminPasswordPolicy.Identity identity) {
        StringBuilder sb = new StringBuilder();
        if (onlineSet) {
            sb.append("Действует пароль из конфигурации — производный пароль не подойдёт.");
        } else if (identity.isPresent()) {
            sb.append("Если на устройстве задан локальный пароль, действует он: сервер об этом не знает.");
        }
        if (identity.source == AdminPasswordPolicy.IdentitySource.DEVICE_ID) {
            appendNote(sb, "Serial и IMEI устройство не сообщило — значение вычислено от deviceId и может отличаться.");
        } else if (identity.source == AdminPasswordPolicy.IdentitySource.IMEI) {
            appendNote(sb, "Serial устройство не сообщило — значение вычислено от IMEI.");
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private static void appendNote(StringBuilder sb, String note) {
        if (sb.length() > 0) {
            sb.append(' ');
        }
        sb.append(note);
    }
}
