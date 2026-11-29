package com.qmdm.service;

import com.qmdm.dto.*;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.model.*;
import com.qmdm.repository.*;
import com.qmdm.dto.hmdm.PushMessage;
import com.qmdm.mapper.ConfigurationActionMapper;
import com.qmdm.mapper.ConfigurationApplicationMapper;
import com.qmdm.mapper.ConfigurationApplicationSettingMapper;
import com.qmdm.mapper.ConfigurationFileMapper;
import com.qmdm.mapper.ConfigurationMapper;
import com.qmdm.mapper.LoggingRuleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class ConfigurationService {

    private final ConfigurationRepository configurationRepository;
    private final ConfigurationApplicationRepository configurationApplicationRepository;
    private final ConfigurationApplicationSettingRepository configurationApplicationSettingRepository;
    private final ConfigurationFileRepository configurationFileRepository;
    private final ConfigurationActionRepository configurationActionRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationVersionRepository applicationVersionRepository;
    private final LoggingRuleRepository loggingRuleRepository;
    private static final Pattern PACKAGE_ID_PATTERN =
            Pattern.compile("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$");

    /**
     * Имя настройки приложения: snake_case-идентификатор (напр. {@code location_update_time}).
     * Значения от клиента/панели недоверенные — ограничиваем набор символов и длину.
     */
    private static final Pattern SETTING_NAME_PATTERN =
            Pattern.compile("^[a-z][a-z0-9_]{0,63}$");

    /** Максимальная длина значения настройки приложения. */
    private static final int MAX_SETTING_VALUE_LENGTH = 1024;

    /** Максимальная длина mainApp (совпадает с ограничением колонки configurations.main_app). */
    private static final int MAX_MAIN_APP_LENGTH = 255;
    private final DeviceRepository deviceRepository;
    private final MqttPublisher mqttPublisher;
    /** Переоценка соответствия устройств конфигурации после изменения политики (B1.1). */
    private final ComplianceService complianceService;

    /** Реестр и привязки CA-сертификатов (G9). */
    private final ManagedCertificateRepository certificateRepository;
    private final ConfigurationCertificateRepository configurationCertificateRepository;

    // ========== GET ==========

    public List<ConfigurationResponse> getAllConfigurations() {
        return configurationRepository.findAll().stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public ConfigurationResponse getConfigurationById(String id) {
        Configuration config = configurationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Configuration not found: " + id));
        return toResponse(config);
    }

    // ========== CREATE ==========

    public ConfigurationResponse createConfiguration(ConfigurationRequest request) {
        Configuration config = new Configuration();
        updateConfigurationFromRequest(config, request);
        config = configurationRepository.save(config);
        updateRelations(config, request);
        return toResponse(config);
    }

    // ========== UPDATE ==========

    public ConfigurationResponse updateConfiguration(String id, ConfigurationRequest request) {
        Configuration config = configurationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Configuration not found: " + id));
        updateConfigurationFromRequest(config, request);
        config = configurationRepository.save(config);
        updateRelations(config, request);

        // Политика могла измениться — переоцениваем устройства этой конфигурации (B1.1),
        // не дожидаясь ночного джоба. В той же транзакции: откат конфигурации откатит и оценки.
        complianceService.reevaluateForConfiguration(config.getId());

        final String configId = id;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            notifyDevicesAboutConfigUpdate(configId);
                        }
                    });
        } else {
            notifyDevicesAboutConfigUpdate(configId);
        }
        return toResponse(config);
    }

    // ========== DELETE ==========

    public void deleteConfiguration(String id) {
        if (!configurationRepository.existsById(id)) {
            throw new RuntimeException("Configuration not found: " + id);
        }
        configurationRepository.deleteById(id);
    }

    // ========== PRIVATE HELPERS ==========

    private void updateConfigurationFromRequest(Configuration config, ConfigurationRequest request) {
        if (request.getPassword() != null && !request.getPassword().isEmpty()) {
            config.setPassword(DigestUtils.md5Hex(request.getPassword()).toUpperCase());
        }
        config.setName(request.getName());
        config.setDescription(request.getDescription());
        config.setBackgroundColor(request.getBackgroundColor());
        config.setTextColor(request.getTextColor());
        config.setBackgroundImageUrl(request.getBackgroundImageUrl());
        config.setLockScreenImageUrl(request.getLockScreenImageUrl());
        config.setWallpaperChangeMode(request.getWallpaperChangeMode());
        config.setPhone(request.getPhone());
        config.setImei(request.getImei());
        config.setIconSize(request.getIconSize());
        config.setUsedefaultdesign(request.getUseDefaultDesign());
        config.setTitle(request.getTitle());
        config.setDisplayStatus(request.getDisplayStatus());
        config.setBlockstatusbar(request.getLockStatusBar());
        config.setGps(request.getGps());
        config.setBluetooth(request.getBluetooth());
        config.setWifi(request.getWifi());
        config.setMobileData(request.getMobileData());
        config.setKioskMode(request.getKioskMode());
        config.setMainApp(sanitizeMainApp(request.getMainApp()));
        config.setSystemUpdateType(request.getSystemUpdateType());
        config.setSystemUpdateFrom(request.getSystemUpdateFrom());
        config.setSystemUpdateTo(request.getSystemUpdateTo());
        config.setScheduleAppUpdate(request.getScheduleAppUpdate());
        config.setAppUpdateFrom(request.getAppUpdateFrom());
        config.setAppUpdateTo(request.getAppUpdateTo());
        config.setDownloadUpdates(request.getDownloadUpdates());
        config.setFactoryReset(request.getFactoryReset());
        config.setReboot(request.getReboot());
        config.setLock(request.getLock());
        config.setLockMessage(request.getLockMessage());
        config.setPasswordReset(request.getPasswordReset());
        config.setPushOptions(request.getPushOptions());
        config.setKeepaliveTime(request.getKeepaliveTime());
        config.setRequestUpdates(request.getRequestUpdates());
        config.setDisableLocation(request.getDisableLocation());
        config.setAppPermissions(request.getAppPermissions());
        config.setUsbStorage(request.getUsbStorage());
        config.setAutoBrightness(request.getAutoBrightness());
        config.setBrightness(request.getBrightness());
        config.setManageTimeout(request.getManageTimeout());
        config.setTimeout(request.getTimeout());
        config.setLockVolume(request.getLockVolume());
        config.setManageVolume(request.getManageVolume());
        config.setVolume(request.getVolume());
        config.setPasswordMode(request.getPasswordMode());
        config.setTimeZone(request.getTimeZone());
        config.setAllowedClasses(request.getAllowedClasses());
        config.setOrientation(request.getOrientation());
        config.setKioskHome(request.getKioskHome());
        config.setKioskRecents(request.getKioskRecents());
        config.setKioskNotifications(request.getKioskNotifications());
        config.setKioskSystemInfo(request.getKioskSystemInfo());
        config.setKioskKeyguard(request.getKioskKeyguard());
        config.setKioskLockButtons(request.getKioskLockButtons());
        config.setKioskScreenOn(request.getKioskScreenOn());
        config.setRestrictions(request.getRestrictions());
        config.setCustom1(request.getCustom1());
        config.setCustom2(request.getCustom2());
        config.setCustom3(request.getCustom3());
        config.setRunDefaultLauncher(request.getRunDefaultLauncher());
        config.setNewServerUrl(request.getNewServerUrl());
        config.setLockSafeSettings(request.getLockSafeSettings());
        config.setPermissive(request.getPermissive());
        config.setKioskExit(request.getKioskExit());
        config.setDisableScreenshots(request.getDisableScreenshots());
        config.setAutostartForeground(request.getAutostartForeground());
        config.setAppName(request.getAppName());
        config.setVendor(request.getVendor());
        config.setWifiSsid(request.getWifiSsid());
        config.setWifiPassword(request.getWifiPassword());
        config.setWifiSecurity(request.getWifiSecurity());
        config.setUpdatedAt(LocalDateTime.now());
        config.setShowWifi(request.getShowWifi());
        config.setDetailedInfoEnabled(request.getDetailedInfoEnabled() != null
                ? request.getDetailedInfoEnabled() : false);
        config.setDetailedInfoIntervalMins(request.getDetailedInfoIntervalMins() != null
                ? request.getDetailedInfoIntervalMins() : 15);
        config.setDetailedInfoRetentionDays(request.getDetailedInfoRetentionDays() != null
                ? request.getDetailedInfoRetentionDays() : 7);
        // Ротация удалённых логов: 0 — не чистить автоматически (осознанное решение владельца).
        // Невалидные значения (отрицательные) приводим к «выключено», чтобы опечатка в панели
        // не удаляла данные агрессивнее ожидаемого.
        Integer logDays = request.getLogRetentionDays();
        config.setLogRetentionDays(logDays == null ? 30 : (logDays < 0 ? 0 : logDays));

        // Compliance-политики (B1.1): незаданное требование не проверяется.
        // Отрицательные значения порогов приводим к «не задано», чтобы опечатка
        // в панели не помечала нарушителями весь парк.
        config.setComplianceEnabled(Boolean.TRUE.equals(request.getComplianceEnabled()));
        config.setComplianceMinApiLevel(positiveOrNull(request.getComplianceMinApiLevel()));
        config.setComplianceRequireGps(Boolean.TRUE.equals(request.getComplianceRequireGps()));
        config.setComplianceRequireWifi(Boolean.TRUE.equals(request.getComplianceRequireWifi()));
        config.setComplianceForbidBluetooth(Boolean.TRUE.equals(request.getComplianceForbidBluetooth()));
        config.setComplianceForbidUsbStorage(Boolean.TRUE.equals(request.getComplianceForbidUsbStorage()));
        config.setComplianceMinBatteryLevel(percentOrNull(request.getComplianceMinBatteryLevel()));
        config.setComplianceMaxStaleHours(positiveOrNull(request.getComplianceMaxStaleHours()));

        // Политики безопасности (G9): незаданные числовые требования = «не задано» (null),
        // чтобы опечатка в панели не превратилась в невыполнимое требование.
        config.setRequireEncryption(Boolean.TRUE.equals(request.getRequireEncryption()));
        config.setPasswordMinLength(positiveOrNull(request.getPasswordMinLength()));
        config.setPasswordExpirationDays(positiveOrNull(request.getPasswordExpirationDays()));
        config.setKeyguardTimeoutSecs(positiveOrNull(request.getKeyguardTimeoutSecs()));
        config.setVpnEnabled(Boolean.TRUE.equals(request.getVpnEnabled()));
        config.setVpnPackage(sanitizePackageId(request.getVpnPackage()));
        config.setVpnAlwaysOn(Boolean.TRUE.equals(request.getVpnAlwaysOn()));
        config.setVpnLockdown(Boolean.TRUE.equals(request.getVpnLockdown()));
    }

    /**
     * Нормализует packageId VPN-приложения.
     *
     * <p>Недоверенный ввод: тот же паттерн, что и для остальных packageId проекта.
     * Пустое/невалидное значение — {@code null} (VPN без пакета не настраивается).
     */
    private String sanitizePackageId(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        if (trimmed.length() > 255) {
            trimmed = trimmed.substring(0, 255);
        }
        if (!PACKAGE_ID_PATTERN.matcher(trimmed).matches()) {
            log.warn("Rejected invalid vpnPackage ({} chars), expected packageId format", trimmed.length());
            return null;
        }
        return trimmed;
    }

    /** Положительное значение или {@code null} (нулевое/отрицательное = «требование не задано»). */
    private Integer positiveOrNull(Integer value) {
        return value == null || value <= 0 ? null : value;
    }

    /** Процент 1..100 или {@code null}. */
    private Integer percentOrNull(Integer value) {
        return value == null || value <= 0 || value > 100 ? null : value;
    }

    /**
     * Нормализует пакет киоск-приложения (main_app).
     *
     * <p>Данные из панели считаются недоверенными: обрезаем пробелы, пустое превращаем в
     * {@code null} (чтобы «пустая строка» не воспринималась клиентом как заданное приложение),
     * ограничиваем длину. Формат packageId проверяется bean-валидацией на DTO
     * ({@link com.qmdm.dto.ConfigurationRequest#getMainApp()}).
     */
    private String sanitizeMainApp(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        if (trimmed.length() > MAX_MAIN_APP_LENGTH) {
            trimmed = trimmed.substring(0, MAX_MAIN_APP_LENGTH);
        }
        if (!PACKAGE_ID_PATTERN.matcher(trimmed).matches()) {
            log.warn("Rejected invalid mainApp ({} chars), expected packageId format", trimmed.length());
            return null;
        }
        return trimmed;
    }

    @Transactional
    private void updateRelations(Configuration config, ConfigurationRequest request) {
        // 1. Приложения
        if (request.getApplications() != null) {
            List<ConfigurationApplication> existingRelations =
                    configurationApplicationRepository.findByConfigurationId(config.getId());
            Map<String, ConfigurationApplication> existingMap = existingRelations.stream()
                    .collect(Collectors.toMap(
                            ca -> ca.getApplication().getId(), ca -> ca));

            List<ConfigurationApplication> toSave = new ArrayList<>();

            for (ConfigurationApplicationRequest appReq : request.getApplications()) {
                String appId = appReq.getApplicationId();
                if (appId == null || appId.trim().isEmpty()) {
                    log.warn("Skipping application with null or empty ID");
                    continue;
                }
                Application app = applicationRepository.findById(appId).orElse(null);
                if (app == null) {
                    log.warn("Application not found: {}, skipping", appId);
                    continue;
                }

                ConfigurationApplication ca = existingMap.remove(appId);
                if (ca == null) {
                    ca = new ConfigurationApplication();
                    ca.setConfiguration(config);
                    ca.setApplication(app);
                    ca.setKeycode(0);
                    ca.setBottom(false);
                    ca.setLongtap(false);
                }
                ca.setRemove(Boolean.TRUE.equals(appReq.getRemove()));
                ca.setShowIcon(!Boolean.FALSE.equals(appReq.getShowIcon()));
                if (appReq.getSortOrder() != null) ca.setSortOrder(appReq.getSortOrder());
                if (appReq.getKeycode()   != null) ca.setKeycode(appReq.getKeycode());
                if (appReq.getBottom()    != null) ca.setBottom(appReq.getBottom());
                if (appReq.getLongtap()   != null) ca.setLongtap(appReq.getLongtap());

                // Привязка версии
                if (appReq.getVersionId() != null) {
                    ApplicationVersion v = applicationVersionRepository
                            .findByIdAndApplicationId(appReq.getVersionId(), appId)
                            .orElseThrow(() -> new RuntimeException(
                                    "Version " + appReq.getVersionId() + " not found for app " + appId));
                    ca.setApplicationVersion(v);
                } else {
                    ca.setApplicationVersion(null);
                }
                toSave.add(ca);
            }

            if (!toSave.isEmpty()) {
                configurationApplicationRepository.saveAll(toSave);
            }
        }

        // 2. Настройки приложений — полная замена
        if (request.getApplicationSettings() != null) {
            configurationApplicationSettingRepository.deleteByConfigurationId(config.getId());
            if (!request.getApplicationSettings().isEmpty()) {
                List<ConfigurationApplicationSetting> settings = new ArrayList<>();
                for (ConfigurationApplicationSettingRequest settingReq : request.getApplicationSettings()) {
                    String pkg = settingReq.getPackageId();
                    String name = settingReq.getSettingName();

                    // Недоверенный ввод: packageId и имя настройки валидируем явно,
                    // иначе одна «мусорная» строка ломает всю конфигурацию/устройство.
                    if (pkg == null || pkg.isBlank()
                            || !PACKAGE_ID_PATTERN.matcher(pkg).matches()) {
                        throw new IllegalArgumentException(
                                "applicationSettings.packageId must be a valid Android package name "
                                + "(e.g. kz.qurity.mdm.launcher): " + pkg);
                    }
                    if (name == null || !SETTING_NAME_PATTERN.matcher(name).matches()) {
                        throw new IllegalArgumentException(
                                "applicationSettings.settingName must match [a-z][a-z0-9_]*: " + name);
                    }
                    String value = settingReq.getSettingValue();
                    if (value != null && value.length() > MAX_SETTING_VALUE_LENGTH) {
                        value = value.substring(0, MAX_SETTING_VALUE_LENGTH);
                    }

                    ConfigurationApplicationSetting setting = new ConfigurationApplicationSetting();
                    setting.setConfiguration(config);
                    setting.setPackageId(pkg);
                    setting.setName(name);
                    setting.setType(settingReq.getSettingType() != null ? settingReq.getSettingType() : 1);
                    setting.setValue(value);
                    setting.setReadonly(settingReq.getReadOnly() != null ? settingReq.getReadOnly() : Boolean.FALSE);
                    setting.setLastUpdate(settingReq.getLastUpdate() != null
                            ? settingReq.getLastUpdate() : System.currentTimeMillis());
                    settings.add(setting);
                }
                configurationApplicationSettingRepository.saveAll(settings);
            }
        }

        // 3. Файлы
        if (request.getFiles() != null) {
            configurationFileRepository.deleteByConfigurationId(config.getId());
            if (!request.getFiles().isEmpty()) {
                List<ConfigurationFile> files = new ArrayList<>();
                for (ConfigurationFileRequest fileReq : request.getFiles()) {
                    ConfigurationFile file = new ConfigurationFile();
                    file.setConfiguration(config);
                    file.setDevicePath(fileReq.getDevicePath());
                    file.setFilePath(fileReq.getFilePath());
                    file.setExternalUrl(fileReq.getExternalUrl());
                    file.setRemove(fileReq.getRemove());
                    file.setChecksum(fileReq.getChecksum());
                    file.setLastUpdate(fileReq.getLastUpdate() != null
                            ? fileReq.getLastUpdate() : System.currentTimeMillis());
                    files.add(file);
                }
                configurationFileRepository.saveAll(files);
            }
        }

        // 3.1 Правила логирования
        if (request.getLoggingRules() != null) {
            loggingRuleRepository.deleteByConfigurationId(config.getId());
            if (!request.getLoggingRules().isEmpty()) {
                List<LoggingRule> rules = new ArrayList<>();
                for (LoggingRuleRequest rq : request.getLoggingRules()) {
                    String pkg = rq.getPackageId();
                    if (pkg != null && !pkg.isBlank()
                            && !PACKAGE_ID_PATTERN.matcher(pkg).matches()) {
                        throw new IllegalArgumentException(
                                "packageId must be a valid Android package name " +
                                "(e.g. com.hmdm.launcher): " + pkg);
                    }
                    LoggingRule rule = new LoggingRule();
                    rule.setConfiguration(config);
                    rule.setName(rq.getName());
                    rule.setActive(rq.getActive() != null ? rq.getActive() : Boolean.TRUE);
                    rule.setLogLevel(rq.getLogLevel() != null ? rq.getLogLevel() : 3);
                    rule.setFilter(rq.getFilter());
                    rule.setPackageId(pkg == null || pkg.isBlank() ? null : pkg);
                    rules.add(rule);
                }
                loggingRuleRepository.saveAll(rules);
            }
        }

        // 4. Действия
        if (request.getActions() != null) {
            configurationActionRepository.deleteByConfigurationId(config.getId());
            if (!request.getActions().isEmpty()) {
                List<ConfigurationAction> actions = new ArrayList<>();
                for (ConfigurationActionRequest actionReq : request.getActions()) {
                    ConfigurationAction action = new ConfigurationAction();
                    action.setConfiguration(config);
                    action.setAction(actionReq.getAction());
                    action.setCategories(actionReq.getCategories());
                    action.setPackageId(actionReq.getPackageId());
                    action.setActivity(actionReq.getActivity());
                    action.setSchemes(actionReq.getSchemes());
                    action.setHosts(actionReq.getHosts());
                    action.setMimeTypes(actionReq.getMimeTypes());
                    actions.add(action);
                }
                configurationActionRepository.saveAll(actions);
            }
        }

        // 5. CA-сертификаты (G9) — полная замена привязок.
        // Сохраняем только существующие id: устаревшая ссылка из панели не должна
        // создавать битую привязку (FK не пропустит, но лучше отсеять явно).
        if (request.getCertificateIds() != null) {
            configurationCertificateRepository.deleteByConfigurationId(config.getId());
            List<ConfigurationCertificate> links = new ArrayList<>();
            // LinkedHashSet: одно и то же id в запросе дважды (панель могла продублировать выбор)
            // дало бы две идентичные привязки — то же нарушение ux_configuration_certificates,
            // что и дефект insert-раньше-delete (2026-11-29).
            for (Long certId : new LinkedHashSet<>(request.getCertificateIds())) {
                if (certId == null || !certificateRepository.existsById(certId)) {
                    log.warn("Skipping unknown certificate id {} for configuration {}", certId, config.getId());
                    continue;
                }
                ConfigurationCertificate link = new ConfigurationCertificate();
                link.setConfigurationId(config.getId());
                link.setCertificateId(certId);
                links.add(link);
            }
            if (!links.isEmpty()) {
                configurationCertificateRepository.saveAll(links);
            }
        }
    }

    private ConfigurationResponse toResponse(Configuration config) {
        // Плоские поля — MapStruct (ConfigurationMapper): имена сверяются на этапе сборки,
        // unmappedTargetPolicy=ERROR исключает «молчаливое» выпадение новых полей DTO.
        ConfigurationResponse response = ConfigurationMapper.INSTANCE.toResponse(config);

        // Приложения с полями remove/showIcon/sortOrder/keycode/bottom/longtap + версия
        List<ConfigurationApplication> caList =
                configurationApplicationRepository.findByConfigurationId(config.getId());
        response.setApplications(caList.stream()
                .map(ConfigurationApplicationMapper.INSTANCE::toResponse)
                .collect(Collectors.toList()));

        // Настройки приложений
        List<ConfigurationApplicationSetting> settings =
                configurationApplicationSettingRepository.findByConfigurationId(config.getId());
        response.setApplicationSettings(settings.stream()
                .map(ConfigurationApplicationSettingMapper.INSTANCE::toResponse)
                .collect(Collectors.toList()));

        // Файлы
        List<ConfigurationFile> files =
                configurationFileRepository.findByConfigurationId(config.getId());
        response.setFiles(files.stream()
                .map(ConfigurationFileMapper.INSTANCE::toResponse)
                .collect(Collectors.toList()));

        // Действия
        List<ConfigurationAction> actions =
                configurationActionRepository.findByConfigurationId(config.getId());
        response.setActions(actions.stream()
                .map(ConfigurationActionMapper.INSTANCE::toResponse)
                .collect(Collectors.toList()));

        // Логирование
        List<LoggingRule> rules =
                loggingRuleRepository.findByConfigurationId(config.getId());
        response.setLoggingRules(rules.stream()
                .map(LoggingRuleMapper.INSTANCE::toResponse)
                .collect(Collectors.toList()));

        // CA-сертификаты (G9): метаданные привязанных сертификатов для UI.
        response.setCertificates(
                configurationCertificateRepository.findByConfigurationId(config.getId()).stream()
                        .map(ConfigurationCertificate::getCertificateId)
                        .map(certificateRepository::findById)
                        .filter(java.util.Optional::isPresent)
                        .map(java.util.Optional::get)
                        .map(this::toCertificateDto)
                        .collect(Collectors.toList()));

        return response;
    }

    /** Метаданные сертификата для ответа панели (PEM здесь не нужен). */
    private com.qmdm.dto.certificate.CertificateDto toCertificateDto(com.qmdm.model.ManagedCertificate e) {
        com.qmdm.dto.certificate.CertificateDto dto = new com.qmdm.dto.certificate.CertificateDto();
        dto.setId(e.getId());
        dto.setName(e.getName());
        dto.setSubject(e.getSubject());
        dto.setIssuer(e.getIssuer());
        dto.setSerial(e.getSerial());
        dto.setNotBefore(e.getNotBefore());
        dto.setNotAfter(e.getNotAfter());
        dto.setSha256(e.getSha256());
        dto.setExpired(e.isExpired());
        return dto;
    }

    private void notifyDevicesAboutConfigUpdate(String configId) {
        List<Device> devices = deviceRepository.findByConfigurationId(configId);
        if (devices.isEmpty()) {
            log.debug("No devices to notify for config {}", configId);
            return;
        }
        PushMessage push = new PushMessage();
        push.setMessageType("configUpdated");
        push.setPayload(null);

        int sent = 0, failed = 0;
        for (Device d : devices) {
            if (mqttPublisher.publishPushMessage(d.getDeviceId(), push)) sent++;
            else failed++;
        }
        log.info("configUpdated push sent to {}/{} device(s) for config {} (failed: {})",
                sent, devices.size(), configId, failed);
    }
}
