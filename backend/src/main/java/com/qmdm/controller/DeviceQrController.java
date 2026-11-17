package com.qmdm.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.model.Application;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.repository.ApplicationRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Генерирует payload для QR-кода развертывания (Android Enterprise / DPC provisioning).
 *
 * Формат соответствует стандартным ключам {@code android.app.extra.PROVISIONING_*}:
 * при сканировании на «чистом» устройстве Android запускается мастер настройки,
 * который подключается к Wi-Fi, скачивает DPC-приложение и передаёт ему адрес MDM-сервера.
 */
@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
@Slf4j
public class DeviceQrController {

    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;
    private final ApplicationRepository applicationRepository;
    private final ObjectMapper objectMapper;

    @Value("${qmdm.hmdm.server-url}")
    private String serverUrl;

    /** Пакет DPC-приложения (используется, если не задан mainApp в конфигурации). */
    @Value("${qmdm.hmdm.provisioning.dpc-package:com.hmdm.launcher}")
    private String dpcPackage;

    /** Полное имя admin-receiver'а DPC. Пусто → &lt;package&gt;.AdminReceiver. */
    @Value("${qmdm.hmdm.provisioning.dpc-component:}")
    private String dpcComponent;

    /** Signature checksum APK DPC (base64url SHA-256 подписи, как в примере Android). */
    @Value("${qmdm.hmdm.provisioning.signature-checksum:}")
    private String dpcSignatureChecksum;

    /** Явный URL APK DPC. Пусто → берётся из приложения в БД (apk_url / latest version url). */
    @Value("${qmdm.hmdm.provisioning.apk-url:}")
    private String dpcApkUrlOverride;

    @Value("${qmdm.hmdm.provisioning.skip-encryption:false}")
    private boolean skipEncryption;

    @Value("${qmdm.hmdm.provisioning.leave-all-system-apps-enabled:true}")
    private boolean leaveAllSystemAppsEnabled;

    /** Включать Wi-Fi из профиля конфигурации в QR-код. */
    @Value("${qmdm.hmdm.provisioning.include-wifi:true}")
    private boolean includeWifi;

    /**
     * Возвращает payload QR-кода развертывания для конкретного устройства.
     * Ответ: {@code {"payload": "<json-строка>", "deviceId": "...", "serverUrl": "..."}}.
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

        // 1. Пакет DPC: из профиля (mainApp) либо из настроек сервера
        String pkg = (config != null && config.getMainApp() != null && !config.getMainApp().isBlank())
                ? config.getMainApp().trim()
                : dpcPackage;

        // 2. URL APK DPC: сначала override из настроек, затем — из приложения в БД
        String apkUrl = (dpcApkUrlOverride != null && !dpcApkUrlOverride.isBlank())
                ? dpcApkUrlOverride.trim()
                : resolveApkUrl(pkg);

        // 3. Signature checksum: приоритет — из приложения в БД (вычислен из APK),
        //    затем — из настроек сервера
        String signatureChecksum = resolveSignatureChecksum(pkg);

        // 4. Имя admin-receiver'а DPC
        String componentName = resolveComponentName(config, pkg);

        Map<String, Object> payload = new LinkedHashMap<>();

        // ----- Wi-Fi (если задан SSID в профиле) -----
        if (includeWifi && config != null && config.getWifiSsid() != null && !config.getWifiSsid().isBlank()) {
            String security = normalizeWifiSecurity(config.getWifiSecurity());
            payload.put("android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE", security);
            payload.put("android.app.extra.PROVISIONING_WIFI_SSID", config.getWifiSsid());
            if (config.getWifiPassword() != null && !config.getWifiPassword().isBlank()
                    && !"NONE".equals(security)) {
                payload.put("android.app.extra.PROVISIONING_WIFI_PASSWORD", config.getWifiPassword());
            }
        }

        // ----- DPC-приложение -----
        if (apkUrl != null && !apkUrl.isBlank()) {
            payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION", apkUrl);
        } else {
            log.warn("QR for device {}: DPC APK URL is empty (package '{}' not found in DB and no override)",
                    deviceId, pkg);
        }
        if (signatureChecksum != null && !signatureChecksum.isBlank()) {
            payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM", signatureChecksum);
        }
        if (componentName != null && !componentName.isBlank()) {
            payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME", componentName);
        }

        // ----- Флаги -----
        payload.put("android.app.extra.PROVISIONING_SKIP_ENCRYPTION", skipEncryption);
        payload.put("android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED", leaveAllSystemAppsEnabled);

        // ----- Адрес MDM-сервера для DPC -----
        Map<String, Object> adminExtras = new LinkedHashMap<>();
        adminExtras.put("mdmServerUrl", serverUrl);
        payload.put("android.app.extra.PROVISIONING_ADMIN_EXTRAS_BUNDLE", adminExtras);

        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize QR payload", e);
        }

        log.info("Generated provisioning QR payload for device {} (dpc={}, apk={})", deviceId, pkg, apkUrl);

        Map<String, String> response = new HashMap<>();
        response.put("payload", payloadJson);
        response.put("deviceId", device.getDeviceId());
        response.put("serverUrl", serverUrl);
        return ResponseEntity.ok(response);
    }

    /**
     * Ищет URL APK DPC в БД: приложение по package name → apk_url, иначе последняя версия.
     */
    private String resolveApkUrl(String pkg) {
        Application app = findDpcApplication(pkg);
        if (app == null) {
            return null;
        }
        if (app.getApkUrl() != null && !app.getApkUrl().isBlank()) {
            return app.getApkUrl();
        }
        if (app.getLatestVersion() != null && app.getLatestVersion().getUrl() != null) {
            return app.getLatestVersion().getUrl();
        }
        return null;
    }

    /**
     * Определяет signature checksum подписи APK: сначала из приложения в БД (вычислен при загрузке),
     * затем — из настроек сервера.
     */
    private String resolveSignatureChecksum(String pkg) {
        Application app = findDpcApplication(pkg);
        if (app != null && app.getSignatureChecksum() != null && !app.getSignatureChecksum().isBlank()) {
            return app.getSignatureChecksum().trim();
        }
        return (dpcSignatureChecksum != null && !dpcSignatureChecksum.isBlank())
                ? dpcSignatureChecksum.trim()
                : null;
    }

    /** Ищет приложение DPC в БД по package name. */
    private Application findDpcApplication(String pkg) {
        if (pkg == null || pkg.isBlank()) {
            return null;
        }
        return applicationRepository.findByPkg(pkg).orElse(null);
    }

    /**
     * Определяет имя admin-receiver'а DPC: настройки → конфигурация → &lt;pkg&gt;.AdminReceiver.
     */
    private String resolveComponentName(Configuration config, String pkg) {
        if (dpcComponent != null && !dpcComponent.isBlank()) {
            return dpcComponent.trim();
        }
        if (config != null && config.getEventreceivingcomponent() != null
                && !config.getEventreceivingcomponent().isBlank()) {
            return config.getEventreceivingcomponent().trim();
        }
        if (pkg == null || pkg.isBlank()) {
            return null;
        }
        return pkg + ".AdminReceiver";
    }

    /**
     * Приводит тип защиты Wi-Fi к значениям Android: WPA / WEP / NONE / EAP.
     */
    private String normalizeWifiSecurity(String security) {
        if (security == null || security.isBlank()) {
            return "NONE";
        }
        String s = security.trim().toUpperCase();
        switch (s) {
            case "WPA":
            case "WPA2":
            case "WPA3":
            case "SAE":
                return "WPA";
            case "WEP":
                return "WEP";
            case "EAP":
                return "EAP";
            default:
                return "NONE";
        }
    }
}
