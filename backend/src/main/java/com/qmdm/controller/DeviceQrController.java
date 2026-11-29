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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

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
    @Value("${qmdm.hmdm.provisioning.dpc-package:kz.qurity.mdm.launcher}")
    private String dpcPackage;

    /**
     * Полное имя admin-receiver'а DPC в формате Android <b>flattened</b>
     * ({@code package/class}, например {@code kz.qurity.mdm.launcher/kz.qurity.mdm.launcher.AdminReceiver}).
     * Пусто → собирается автоматически из пакета DPC.
     *
     * <p><b>Почему именно flattened.</b> Мастер настройки разбирает это значение через
     * {@code StoreUtils.stringToComponentName} (AOSP ManagedProvisioning), который делает
     * {@code str.indexOf('/')} и при отсутствии слэша возвращает {@code null}; затем
     * {@code ProvisioningParams.validateFields()} требует, чтобы <b>хотя бы одно</b> из полей
     * {@code DEVICE_ADMIN_COMPONENT_NAME} / {@code DEVICE_ADMIN_PACKAGE_NAME} было непустым,
     * и бросает {@code IllegalArgumentException}. Сканер QR показывает из-за этого общее
     * «Не удалось настроить устройство», не называя причины.
     */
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
        if (apkUrl == null || apkUrl.isBlank()) {
            // Молча пропустить APK нельзя: без ссылки на DPC мастер настройки не сможет
            // установить приложение и провижининг провалится без внятной причины.
            // Отвечаем явной ошибкой — администратор видит, что нужно загрузить APK DPC
            // с правильным package name (см. `applications.package_name`).
            log.warn("QR for device {}: DPC APK URL not resolved for package '{}'", deviceId, pkg);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "APK приложения-лаунчера (package '" + pkg + "') не найден в базе. "
                    + "Загрузите APK в разделе «Приложения» или задайте PROVISIONING_APK_URL.");
        }
        payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION", apkUrl);
        if (signatureChecksum != null && !signatureChecksum.isBlank()) {
            payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM", signatureChecksum);
        }
        // Мастер настройки принимает эти ключи во ВЗАИМОИСКЛЮЧАЮЩЕМ виде:
        // «приложение задано либо именем пакета, либо компонентом» (так описано в документации
        // Android). Отдаём КОМПОНЕНТ (нужен, чтобы DPC получил адрес сервера), а PACKAGE_NAME
        // добавляем как страховку: если компонент почему-то не разберётся, второе поле
        // не пусто и validateFields() не упадёт с «IllegalArgumentException».
        if (componentName != null && !componentName.isBlank()) {
            payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME", componentName);
        }
        if (pkg != null && !pkg.isBlank()) {
            payload.put("android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME", pkg.trim());
        }

        // ----- Флаги -----
        payload.put("android.app.extra.PROVISIONING_SKIP_ENCRYPTION", skipEncryption);
        payload.put("android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED", leaveAllSystemAppsEnabled);

        // ----- Параметры для DPC (клиент читает ИМЕННО эти ключи) -----
        //
        // КОНТРАКТ: клиент (`AdminReceiver.updateSettings`) читает из
        // PROVISIONING_ADMIN_EXTRAS_BUNDLE ключи вида `kz.qurity.mdm.*`
        // (см. `Const.QR_*_ATTR`). Ранее сервер клал только `mdmServerUrl`, которого
        // клиент НЕ знает → адрес сервера и ID устройства из QR терялись.
        // Добавляем: DEVICE_ID (чтобы устройство прописало свой ID без ручного ввода и
        // точно совпало с записью в БД при enrollment) и BASE_URL/SECONDARY_BASE_URL.
        Map<String, Object> adminExtras = new LinkedHashMap<>();
        adminExtras.put("kz.qurity.mdm.DEVICE_ID", device.getDeviceId());
        adminExtras.put("kz.qurity.mdm.BASE_URL", serverUrl);
        adminExtras.put("kz.qurity.mdm.SECONDARY_BASE_URL", serverUrl);
        // Префикс проекта — ПУСТОЙ: backend этого контура слушает `/rest/**` без префикса
        // (клиентский `BuildConfig.SERVER_PROJECT = ""`). Непустое значение сдвинуло бы
        // путь клиента на `/<project>/rest/...` и дало бы 404.
        adminExtras.put("kz.qurity.mdm.SERVER_PROJECT", "");
        // Обратная совместимость: ключ прежнего формата (некоторые сборки/интеграции).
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
     * Определяет имя admin-receiver'а DPC в формате {@code package/class} (flattened).
     *
     * <p>Порядок: настройки сервера → конфигурация (если согласована с пакетом) →
     * {@code <pkg>/<pkg>.AdminReceiver}.
     *
     * <p><b>Нельзя отдавать «голое» имя класса.</b> Android разбирает значение через
     * {@code StoreUtils.stringToComponentName}: оно <b>разбивается по первому '</b>{@code /}<b>'</b>,
     * и при его отсутствии возвращается {@code null} (проверено по AOSP ManagedProvisioning).
     * Дальше {@code ProvisioningParams.validateFields()} требует непустого
     * {@code componentName} или {@code packageName} и падает с {@code IllegalArgumentException},
     * а сканер QR показывает «Не удалось настроить устройство».
     * Поэтому здесь всегда формируется плоская форма — как в официальном примере Google
     * ({@code com.afwsamples.testdpc/com.afwsamples.testdpc.DeviceAdminReceiver}).
     */
    private String resolveComponentName(Configuration config, String pkg) {
        if (dpcComponent != null && !dpcComponent.isBlank()) {
            return flattenComponent(dpcComponent.trim(), pkg);
        }
        if (config != null && config.getEventreceivingcomponent() != null
                && !config.getEventreceivingcomponent().isBlank()) {
            String configured = config.getEventreceivingcomponent().trim();
            if (componentBelongsToPackage(configured, pkg)) {
                return flattenComponent(configured, pkg);
            }
            log.warn("Configuration component '{}' does not belong to package '{}' — using default",
                    configured, pkg);
        }
        if (pkg == null || pkg.isBlank()) {
            return null;
        }
        return pkg + "/" + pkg + ".AdminReceiver";
    }

    /**
     * Приводит имя компонента к плоской форме {@code package/class}.
     *
     * <p>Принимает оба варианта записи (администратор мог задать любой):
     * {@code pkg.Class} и {@code pkg/pkg.Class}. Относительная запись класса
     * ({@code pkg/.Class}) разворачивается в полное имя, так как мастер настройки
     * разбирает строку «как есть» (в отличие от {@code ComponentName.unflattenFromString}).
     */
    private static String flattenComponent(String component, String defaultPkg) {
        if (component == null || component.isBlank()) {
            return null;
        }
        int slash = component.indexOf('/');
        if (slash > 0) {
            String pkgPart = component.substring(0, slash).trim();
            String classPart = component.substring(slash + 1).trim();
            if (classPart.startsWith(".")) {
                classPart = pkgPart + classPart;
            }
            return pkgPart + "/" + classPart;
        }
        // «Голое» имя класса. Пакет определяем так: если имя начинается с пакета DPC —
        // берём его (случай `kz.qurity.mdm.launcher.receiver.X` не должен дать
        // пакет `kz.qurity.mdm.launcher.receiver`); иначе — префикс до последней точки.
        String pkgPart;
        if (defaultPkg != null && !defaultPkg.isBlank()
                && component.startsWith(defaultPkg + ".")) {
            pkgPart = defaultPkg;
        } else {
            int lastDot = component.lastIndexOf('.');
            pkgPart = (lastDot > 0) ? component.substring(0, lastDot) : defaultPkg;
        }
        if (pkgPart == null || pkgPart.isBlank()) {
            return null;
        }
        return pkgPart + "/" + component;
    }

    /** Компонент вида {@code pkg.Receiver} / {@code pkg/pkg.Receiver} относится к пакету? */
    private static boolean componentBelongsToPackage(String component, String pkg) {
        if (pkg == null || pkg.isBlank() || component == null) {
            return false;
        }
        // Для "pkg/pkg.Receiver" сравнение идёт по части до '/'.
        int slash = component.indexOf('/');
        if (slash > 0) {
            return component.substring(0, slash).trim().equals(pkg);
        }
        return component.startsWith(pkg + ".");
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
