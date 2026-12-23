package com.qmdm.controller;

import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.service.provisioning.QrProvisioningService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * QR-код развёртывания (Android Enterprise / DPC provisioning) для <b>конкретного</b>
 * устройства.
 *
 * <p><b>Что делает.</b> Находит устройство и его конфигурацию, затем делегирует сборку
 * payload общему {@link QrProvisioningService} (он же обслуживает групповой QR —
 * {@code GroupController.qrPayload}). Здесь остаются только: поиск сущностей, ответ
 * панели и формат контура панели. Вся логика DPC (пакет/URL/checksum/компонент, флаги,
 * Wi-Fi, {@code ADMIN_EXTRAS_BUNDLE}) — в сервисе, чтобы «QR устройства» и «QR группы»
 * не разъезжались по контракту ключей.
 *
 * <p>Ответ формата {@code {"payload": "<json-строка>", "deviceId": "...", "serverUrl": "..."}}
 * сохранён без изменений (обратная совместимость панели).
 */
@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
@Slf4j
public class DeviceQrController {

    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;
    private final QrProvisioningService qrProvisioningService;

    /**
     * Возвращает payload QR-кода развёртывания для конкретного устройства.
     */
    @GetMapping("/{deviceId}/qr-payload")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<Map<String, String>> getDeviceQrPayload(@PathVariable String deviceId) {
        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new RuntimeException("Device not found: " + deviceId));

        Configuration config = null;
        if (device.getConfigurationId() != null) {
            config = configurationRepository.findById(device.getConfigurationId()).orElse(null);
        }

        String payloadJson = qrProvisioningService.buildDevicePayload(device.getDeviceId(), config);

        log.info("Generated provisioning QR payload for device {}", deviceId);

        Map<String, String> response = new HashMap<>();
        response.put("payload", payloadJson);
        response.put("deviceId", device.getDeviceId());
        response.put("serverUrl", qrProvisioningService.getServerUrl());
        return ResponseEntity.ok(response);
    }
}
