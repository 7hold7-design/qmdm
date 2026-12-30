package com.qmdm.service;

import com.qmdm.dto.*;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.model.*;
import com.qmdm.repository.*;
import com.qmdm.dto.hmdm.PushMessage;
import com.qmdm.mapper.ConfigurationActionMapper;
import com.qmdm.mapper.ConfigurationApnMapper;
import com.qmdm.mapper.ConfigurationApplicationMapper;
import com.qmdm.mapper.ConfigurationApplicationSettingMapper;
import com.qmdm.mapper.ConfigurationFileMapper;
import com.qmdm.mapper.ConfigurationMapper;
import com.qmdm.mapper.LoggingRuleMapper;
import com.qmdm.service.restriction.BluetoothAllowlist;
import com.qmdm.service.restriction.RestrictionCatalog;
import com.qmdm.service.security.KeyguardFeatureCatalog;
import com.qmdm.util.AppIconPolicy;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
    /** Точки доступа конфигурации (V39). */
    private final ConfigurationApnRepository configurationApnRepository;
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

    /**
     * Максимальная длина названия организации (совпадает с {@code configurations.organization_name}).
     * V62: применяется клиентом через {@code DevicePolicyManager.setOrganizationName}.
     */
    private static final int MAX_ORGANIZATION_NAME_LENGTH = 255;

    /** Максимальное число точек доступа (APN) в конфигурации — защита от «залива» БД. */
    private static final int MAX_APN_ENTRIES = 20;

    /** Допустимая маска типов APN/сети (TelephonyManager.TYPE_* / NETWORK_TYPE_*) — 16 бит. */
    private static final int APN_BITMASK_LIMIT = 0xFFFF;

    /** Максимальный тип авторизации APN (0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP). */
    private static final int AUTH_TYPE_MAX = 3;
    private final DeviceRepository deviceRepository;
    private final MqttPublisher mqttPublisher;
    /** Переоценка соответствия устройств конфигурации после изменения политики (B1.1). */
    private final ComplianceService complianceService;

    /** Постановка команд устройствам — авто-снятие удалённых из конфигурации приложений (ADR-023). */
    private final DeviceService deviceService;
    /** Журнал аудита: авто-удаление приложений — опасная операция (`04-security-mdm.md` §3.1). */
    private final AuditService auditService;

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
        // Удалённые из списка приложения: ставим им UNINSTALL_APP устройствам этой конфигурации
        // (ADR-023). Записи команд идут в ЭТОЙ транзакции — откат конфигурации откатит и команды.
        List<String> removedAppPackages = updateRelations(config, request);
        List<DeviceService.AppUninstallTask> uninstallTasks = removedAppPackages.isEmpty()
                ? List.of()
                : deviceService.scheduleAppUninstallsForConfig(config.getId(), removedAppPackages);
        if (!removedAppPackages.isEmpty()) {
            auditService.record(AuditService.ACTION_SEND_COMMAND, AuditService.ENTITY_COMMAND, id,
                    Map.of("type", "UNINSTALL_APP",
                            "config", config.getName() == null ? "" : config.getName(),
                            "count", removedAppPackages.size(),
                            "by", "configuration_update"));
            log.info("Configuration {}: {} app(s) removed from list -> UNINSTALL_APP for {} device(s)",
                    id, removedAppPackages.size(), uninstallTasks.size());
        }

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
                            // Публикация команд — только после коммита (ADR-007, §6a.4).
                            for (DeviceService.AppUninstallTask task : uninstallTasks) {
                                deviceService.publishPreparedCommand(
                                        task.deviceId(), Command.CommandType.UNINSTALL_APP, task.command());
                            }
                        }
                    });
        } else {
            notifyDevicesAboutConfigUpdate(configId);
            for (DeviceService.AppUninstallTask task : uninstallTasks) {
                deviceService.publishPreparedCommand(
                        task.deviceId(), Command.CommandType.UNINSTALL_APP, task.command());
            }
        }
        return toResponse(config);
    }

    // ========== DUPLICATE (клонирование) ==========

    /**
     * Создаёт независимую копию конфигурации.
     *
     * <p><b>Что переносится.</b> Все «плоские» настройки и политики, а также все дочерние
     * коллекции: приложения (с версиями, ярлыками, скрытием, per-config опциями), настройки
     * приложений, файлы, действия, правила логирования, точки доступа APN и привязки
     * CA-сертификатов. Копирование идёт <b>на сервере в одной транзакции</b> — панель не
     * собирает полную {@link ConfigurationRequest} вручную, поэтому ни одно поле не теряется.
     *
     * <p><b>Что НЕ переносится.</b> Идентификатор (новый UUID), {@code createdAt/updatedAt}
     * (пересоздаются) и <b>привязанные устройства</b> — копия создаётся «пустой» и не
     * назначается ни на одно устройство ({@code devices.configuration_id} остаётся у источника).
     * Push {@code configUpdated} не публикуется: будить парк нечем.
     *
     * <p><b>Секреты.</b> Хеш киоск-пароля, пароль Wi-Fi и пароль APN переносятся как часть
     * конфигурации, но в лог/аудит не попадают ({@code 04-security-mdm.md} §1.2).
     *
     * @param sourceId идентификатор конфигурации-источника
     * @param request  необязательное название копии (если пусто — «&lt;имя&gt; (копия)»)
     * @return созданная копия в виде ответа панели
     * @throws org.springframework.web.server.ResponseStatusException 404, если источник не найден
     */
    public ConfigurationResponse duplicateConfiguration(String sourceId,
                                                       DuplicateConfigurationRequest request) {
        Configuration source = configurationRepository.findById(sourceId)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND,
                        "Конфигурация не найдена: " + sourceId));

        Configuration copy = new Configuration();
        copyScalarFields(source, copy);
        copy.setName(resolveCopyName(source.getName(),
                request != null ? request.getName() : null));
        copy = configurationRepository.save(copy);

        copyChildCollections(source, copy);

        log.info("Configuration duplicated: source={} copy={} name={}",
                sourceId, copy.getId(), copy.getName());
        return toResponse(copy);
    }

    /**
     * Имя копии: явно заданное (обрезанное) либо «&lt;имя источника&gt; (копия)».
     * Недоверенный ввод: управляющие символы удаляются, длина ограничена 255.
     */
    private String resolveCopyName(String sourceName, String requestedName) {
        String cleaned = requestedName == null ? null
                : requestedName.replaceAll("\\p{Cntrl}", "").trim();
        if (cleaned != null && !cleaned.isEmpty()) {
            return cleaned.length() > 255 ? cleaned.substring(0, 255) : cleaned;
        }
        String base = sourceName == null ? "" : sourceName.trim();
        String fallback = base.isEmpty() ? "Копия конфигурации" : base + " (копия)";
        return fallback.length() > 255 ? fallback.substring(0, 255) : fallback;
    }

    /**
     * Копирует все «плоские» (скалярные) поля конфигурации из источника в приёмник.
     *
     * <p>Перечень намеренно повторяет {@link #updateConfigurationFromRequest} — при добавлении
     * нового поля конфигурации его нужно добавить и здесь (иначе копия потеряет настройку).
     * Технические поля {@code id}/{@code createdAt}/{@code updatedAt} не копируются.
     */
    private void copyScalarFields(Configuration src, Configuration dst) {
        dst.setDescription(src.getDescription());
        dst.setBackgroundColor(src.getBackgroundColor());
        dst.setTextColor(src.getTextColor());
        dst.setBackgroundImageUrl(src.getBackgroundImageUrl());
        dst.setLockScreenImageUrl(src.getLockScreenImageUrl());
        dst.setWallpaperChangeMode(src.getWallpaperChangeMode());
        // Хеш киоск-пароля переносится как есть — это уже хеш, не открытый секрет.
        dst.setPassword(src.getPassword());
        dst.setPhone(src.getPhone());
        dst.setImei(src.getImei());
        dst.setIconSize(src.getIconSize());
        dst.setUsedefaultdesign(src.getUsedefaultdesign());
        dst.setTitle(src.getTitle());
        dst.setDisplayStatus(src.getDisplayStatus());
        dst.setBlockstatusbar(src.getBlockstatusbar());
        dst.setGps(src.getGps());
        dst.setBluetooth(src.getBluetooth());
        dst.setWifi(src.getWifi());
        dst.setMobileData(src.getMobileData());
        dst.setKioskMode(src.getKioskMode());
        dst.setMainApp(src.getMainApp());
        dst.setSystemUpdateType(src.getSystemUpdateType());
        dst.setSystemUpdateFrom(src.getSystemUpdateFrom());
        dst.setSystemUpdateTo(src.getSystemUpdateTo());
        dst.setScheduleAppUpdate(src.getScheduleAppUpdate());
        dst.setAppUpdateFrom(src.getAppUpdateFrom());
        dst.setAppUpdateTo(src.getAppUpdateTo());
        dst.setDownloadUpdates(src.getDownloadUpdates());
        dst.setFactoryReset(src.getFactoryReset());
        dst.setReboot(src.getReboot());
        dst.setLock(src.getLock());
        dst.setLockMessage(src.getLockMessage());
        dst.setPasswordReset(src.getPasswordReset());
        dst.setPushOptions(src.getPushOptions());
        dst.setKeepaliveTime(src.getKeepaliveTime());
        dst.setRequestUpdates(src.getRequestUpdates());
        dst.setDisableLocation(src.getDisableLocation());
        dst.setAppPermissions(src.getAppPermissions());
        dst.setAutoBrightness(src.getAutoBrightness());
        dst.setBrightness(src.getBrightness());
        dst.setManageTimeout(src.getManageTimeout());
        dst.setTimeout(src.getTimeout());
        dst.setLockVolume(src.getLockVolume());
        dst.setManageVolume(src.getManageVolume());
        dst.setVolume(src.getVolume());
        dst.setPasswordMode(src.getPasswordMode());
        dst.setTimeZone(src.getTimeZone());
        dst.setAllowedClasses(src.getAllowedClasses());
        dst.setOrientation(src.getOrientation());
        dst.setKioskHome(src.getKioskHome());
        dst.setKioskRecents(src.getKioskRecents());
        dst.setKioskNotifications(src.getKioskNotifications());
        dst.setKioskSystemInfo(src.getKioskSystemInfo());
        dst.setKioskKeyguard(src.getKioskKeyguard());
        dst.setKioskLockButtons(src.getKioskLockButtons());
        dst.setKioskScreenOn(src.getKioskScreenOn());
        dst.setRestrictions(src.getRestrictions());
        dst.setKeyguardDisabledFeatures(src.getKeyguardDisabledFeatures());
        dst.setUsbStorage(src.getUsbStorage());
        dst.setBluetoothAllowedDevices(src.getBluetoothAllowedDevices());
        dst.setBluetoothEnforceAllowlist(src.getBluetoothEnforceAllowlist());
        dst.setCustom1(src.getCustom1());
        dst.setCustom2(src.getCustom2());
        dst.setCustom3(src.getCustom3());
        dst.setRunDefaultLauncher(src.getRunDefaultLauncher());
        dst.setNewServerUrl(src.getNewServerUrl());
        dst.setLockSafeSettings(src.getLockSafeSettings());
        dst.setPermissive(src.getPermissive());
        dst.setBlockUnlistedApps(src.getBlockUnlistedApps());
        dst.setSuspendHiddenApps(src.getSuspendHiddenApps());
        dst.setUninstallUnlistedApps(src.getUninstallUnlistedApps());
        dst.setAdminTotpAllowed(src.getAdminTotpAllowed());
        dst.setKioskExit(src.getKioskExit());
        dst.setDisableScreenshots(src.getDisableScreenshots());
        dst.setAutostartForeground(src.getAutostartForeground());
        dst.setAppName(src.getAppName());
        dst.setVendor(src.getVendor());
        dst.setOrganizationName(src.getOrganizationName());
        dst.setWifiSsid(src.getWifiSsid());
        dst.setWifiPassword(src.getWifiPassword());
        dst.setWifiSecurity(src.getWifiSecurity());
        dst.setShowWifi(src.getShowWifi());
        dst.setDetailedInfoEnabled(src.getDetailedInfoEnabled());
        dst.setDetailedInfoIntervalMins(src.getDetailedInfoIntervalMins());
        dst.setDetailedInfoRetentionDays(src.getDetailedInfoRetentionDays());
        dst.setLogRetentionDays(src.getLogRetentionDays());
        dst.setApnOverrideEnabled(src.getApnOverrideEnabled());
        dst.setAllowDataRoaming(src.getAllowDataRoaming());
        dst.setTurnOffWifiWithApn(src.getTurnOffWifiWithApn());
        copyComplianceAndSecurity(src, dst);
    }

    /** Перенос Compliance-политик (B1.1) и политик безопасности (G9) — часть {@link #copyScalarFields}. */
    private void copyComplianceAndSecurity(Configuration src, Configuration dst) {
        dst.setComplianceEnabled(src.getComplianceEnabled());
        dst.setComplianceMinApiLevel(src.getComplianceMinApiLevel());
        dst.setComplianceRequireGps(src.getComplianceRequireGps());
        dst.setComplianceRequireWifi(src.getComplianceRequireWifi());
        dst.setComplianceForbidBluetooth(src.getComplianceForbidBluetooth());
        dst.setComplianceForbidUsbStorage(src.getComplianceForbidUsbStorage());
        dst.setComplianceMinBatteryLevel(src.getComplianceMinBatteryLevel());
        dst.setComplianceMaxStaleHours(src.getComplianceMaxStaleHours());
        dst.setRequireEncryption(src.getRequireEncryption());
        dst.setPasswordMinLength(src.getPasswordMinLength());
        dst.setPasswordExpirationDays(src.getPasswordExpirationDays());
        dst.setKeyguardTimeoutSecs(src.getKeyguardTimeoutSecs());
        dst.setVpnEnabled(src.getVpnEnabled());
        dst.setVpnPackage(src.getVpnPackage());
        dst.setVpnAlwaysOn(src.getVpnAlwaysOn());
        dst.setVpnLockdown(src.getVpnLockdown());
    }


    /**
     * Пересоздаёт дочерние коллекции источника в приёмнике.
     *
     * <p>Строки <b>не переиспользуются</b>: каждая создаётся заново и привязывается к копии
     * (у источника строки принадлежат ему; {@code orphanRemoval} не должен «увести» их). Состав
     * полей повторяет то, что сохраняет {@link #updateRelations}.
     */
    private void copyChildCollections(Configuration src, Configuration dst) {
        copyApplications(src, dst);
        copyApplicationSettings(src, dst);
        copyFiles(src, dst);
        copyLoggingRules(src, dst);
        copyActions(src, dst);
        copyApns(src, dst);
        copyCertificates(src, dst);
    }

    /** Копия приложений конфигурации (таблица configuration_applications, per-config настройки). */
    private void copyApplications(Configuration src, Configuration dst) {
        for (ConfigurationApplication ca : configurationApplicationRepository.findByConfigurationId(src.getId())) {
            ConfigurationApplication copy = new ConfigurationApplication();
            copy.setConfiguration(dst);
            copy.setApplication(ca.getApplication());
            copy.setApplicationVersion(ca.getApplicationVersion());
            copy.setRemove(ca.getRemove());
            copy.setShowIcon(ca.getShowIcon());
            copy.setSortOrder(ca.getSortOrder());
            copy.setKeycode(ca.getKeycode());
            copy.setBottom(ca.getBottom());
            copy.setLongtap(ca.getLongtap());
            copy.setHidden(ca.getHidden());
            copy.setRunAfterInstall(ca.getRunAfterInstall());
            copy.setRunAtBoot(ca.getRunAtBoot());
            copy.setIconText(ca.getIconText());
            copy.setIconUrl(ca.getIconUrl());
            configurationApplicationRepository.save(copy);
        }
    }

    /** Копия настроек приложений (applicationSettings). */
    private void copyApplicationSettings(Configuration src, Configuration dst) {
        List<ConfigurationApplicationSetting> settings = new ArrayList<>();
        for (ConfigurationApplicationSetting s : configurationApplicationSettingRepository.findByConfigurationId(src.getId())) {
            ConfigurationApplicationSetting copy = new ConfigurationApplicationSetting();
            copy.setConfiguration(dst);
            copy.setPackageId(s.getPackageId());
            copy.setName(s.getName());
            copy.setType(s.getType());
            copy.setValue(s.getValue());
            copy.setReadonly(s.getReadonly());
            copy.setLastUpdate(s.getLastUpdate());
            settings.add(copy);
        }
        if (!settings.isEmpty()) {
            configurationApplicationSettingRepository.saveAll(settings);
        }
    }

    /** Копия файлов конфигурации. */
    private void copyFiles(Configuration src, Configuration dst) {
        List<ConfigurationFile> files = new ArrayList<>();
        for (ConfigurationFile f : configurationFileRepository.findByConfigurationId(src.getId())) {
            ConfigurationFile copy = new ConfigurationFile();
            copy.setConfiguration(dst);
            copy.setDevicePath(f.getDevicePath());
            copy.setFilePath(f.getFilePath());
            copy.setExternalUrl(f.getExternalUrl());
            copy.setRemove(f.getRemove());
            copy.setChecksum(f.getChecksum());
            copy.setLastUpdate(f.getLastUpdate());
            files.add(copy);
        }
        if (!files.isEmpty()) {
            configurationFileRepository.saveAll(files);
        }
    }


    /** Копия правил логирования. */
    private void copyLoggingRules(Configuration src, Configuration dst) {
        List<LoggingRule> rules = new ArrayList<>();
        for (LoggingRule r : loggingRuleRepository.findByConfigurationId(src.getId())) {
            LoggingRule copy = new LoggingRule();
            copy.setConfiguration(dst);
            copy.setName(r.getName());
            copy.setActive(r.getActive());
            copy.setLogLevel(r.getLogLevel());
            copy.setFilter(r.getFilter());
            copy.setPackageId(r.getPackageId());
            rules.add(copy);
        }
        if (!rules.isEmpty()) {
            loggingRuleRepository.saveAll(rules);
        }
    }

    /** Копия действий (actions). */
    private void copyActions(Configuration src, Configuration dst) {
        List<ConfigurationAction> actions = new ArrayList<>();
        for (ConfigurationAction a : configurationActionRepository.findByConfigurationId(src.getId())) {
            ConfigurationAction copy = new ConfigurationAction();
            copy.setConfiguration(dst);
            copy.setAction(a.getAction());
            copy.setCategories(a.getCategories());
            copy.setPackageId(a.getPackageId());
            copy.setActivity(a.getActivity());
            copy.setSchemes(a.getSchemes());
            copy.setHosts(a.getHosts());
            copy.setMimeTypes(a.getMimeTypes());
            actions.add(copy);
        }
        if (!actions.isEmpty()) {
            configurationActionRepository.saveAll(actions);
        }
    }

    /** Копия точек доступа APN (пароль APN продолжает храниться в конфигурации). */
    private void copyApns(Configuration src, Configuration dst) {
        List<ConfigurationApn> apns = new ArrayList<>();
        for (ConfigurationApn apn : configurationApnRepository.findByConfigurationId(src.getId())) {
            ConfigurationApn copy = new ConfigurationApn();
            copy.setConfiguration(dst);
            copy.setEntryName(apn.getEntryName());
            copy.setApn(apn.getApn());
            copy.setMcc(apn.getMcc());
            copy.setMnc(apn.getMnc());
            copy.setAuthType(apn.getAuthType());
            copy.setUser(apn.getUser());
            copy.setPassword(apn.getPassword());
            copy.setProxyHost(apn.getProxyHost());
            copy.setProxyPort(apn.getProxyPort());
            copy.setMmsc(apn.getMmsc());
            copy.setMmsProxyHost(apn.getMmsProxyHost());
            copy.setMmsProxyPort(apn.getMmsProxyPort());
            copy.setApnTypes(apn.getApnTypes());
            copy.setProtocol(apn.getProtocol());
            copy.setRoamingProtocol(apn.getRoamingProtocol());
            copy.setNetworkTypeBitmask(apn.getNetworkTypeBitmask());
            copy.setCarrierEnabled(apn.getCarrierEnabled());
            copy.setMtuV4(apn.getMtuV4());
            copy.setMtuV6(apn.getMtuV6());
            copy.setLastUpdate(apn.getLastUpdate());
            apns.add(copy);
        }
        if (!apns.isEmpty()) {
            configurationApnRepository.saveAll(apns);
        }
    }

    /** Копия привязок CA-сертификатов (G9) — по id, сами сертификаты не дублируются. */
    private void copyCertificates(Configuration src, Configuration dst) {
        List<ConfigurationCertificate> links = new ArrayList<>();
        for (ConfigurationCertificate link : configurationCertificateRepository.findByConfigurationId(src.getId())) {
            ConfigurationCertificate copy = new ConfigurationCertificate();
            copy.setConfigurationId(dst.getId());
            copy.setCertificateId(link.getCertificateId());
            links.add(copy);
        }
        if (!links.isEmpty()) {
            configurationCertificateRepository.saveAll(links);
        }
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
            // SHA-256 (ранее MD5 — находка «MD5 is a weak hash»). Значения, сохранённые в БД
            // до перехода, остаются MD5: клиент выбирает алгоритм по длине хеша (32/64),
            // поэтому менять пароль у всего парка одновременно не требуется.
            config.setPassword(DigestUtils.sha256Hex(request.getPassword()).toUpperCase());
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
        // usbStorage — производное от restrictions (V42): см. ниже после setRestrictions.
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
        String normalizedRestrictions = sanitizeRestrictions(request.getRestrictions());
        // V60: ограничения экрана блокировки — канонизация по каталогу (имя → маска на клиенте;
        // неизвестные имена отбрасываются, иначе панель показывала бы галочку без эффекта).
        config.setKeyguardDisabledFeatures(
                KeyguardFeatureCatalog.canonicalize(request.getKeyguardDisabledFeatures()));
        config.setRestrictions(normalizedRestrictions);
        // «Блокировка USB диска» больше не отдельный тумблер панели (V42): она равна наличию
        // любого из двух USB-ограничений каталога (no_usb_file_transfer / no_physical_media).
        // Значение сохраняем для обратной совместимости: старые APK читают usbStorage и
        // применяют оба ограничения парой; compliance берёт из него usbStorageBlocked.
        config.setUsbStorage(RestrictionCatalog.blocksUsbStorage(normalizedRestrictions));
        // Bluetooth allowlist (V43): список разрешённых устройств + флаг режима.
        config.setBluetoothAllowedDevices(sanitizeBluetoothAllowlist(request.getBluetoothAllowedDevices()));
        config.setBluetoothEnforceAllowlist(Boolean.TRUE.equals(request.getBluetoothEnforceAllowlist()));
        config.setCustom1(request.getCustom1());
        config.setCustom2(request.getCustom2());
        config.setCustom3(request.getCustom3());
        config.setRunDefaultLauncher(request.getRunDefaultLauncher());
        config.setNewServerUrl(request.getNewServerUrl());
        config.setLockSafeSettings(request.getLockSafeSettings());
        config.setPermissive(request.getPermissive());
        // Запрет запуска приложений вне списка (V40). null трактуем как false (без изменения
        // поведения): блокировка включается только явным выбором администратора.
        config.setBlockUnlistedApps(Boolean.TRUE.equals(request.getBlockUnlistedApps()));
        // V59: приостанов скрытых приложений (setPackagesSuspended) — флаг конфигурации.
        // NULL трактуется как «выключено» (поведение прежних конфигураций не меняется).
        config.setSuspendHiddenApps(Boolean.TRUE.equals(request.getSuspendHiddenApps()));
        // V65: удаление приложений вне списка — флаг конфигурации. NULL трактуется как «выключено»:
        // удаление приложения необратимо, поэтому включается только явным выбором администратора.
        config.setUninstallUnlistedApps(Boolean.TRUE.equals(request.getUninstallUnlistedApps()));
        // Второй фактор (TOTP) админ-доступа клиента (V46). null трактуем как TRUE («не мешать»):
        // панель может только СНЯТЬ второй фактор (утеря телефона администратора), включить его
        // из панели нельзя — секрет создаётся только на устройстве.
        config.setAdminTotpAllowed(request.getAdminTotpAllowed() == null
                ? Boolean.TRUE : request.getAdminTotpAllowed());
        config.setKioskExit(request.getKioskExit());
        config.setDisableScreenshots(request.getDisableScreenshots());
        config.setAutostartForeground(request.getAutostartForeground());
        config.setAppName(request.getAppName());
        config.setVendor(request.getVendor());
        // V62: название организации (Device Owner) — платформа выводит его на экране
        // принадлежности устройства организации; пусто трактуется как «не задавать» (null).
        config.setOrganizationName(sanitizeOrganizationName(request.getOrganizationName()));
        config.setWifiSsid(request.getWifiSsid());
        config.setWifiPassword(request.getWifiPassword());
        config.setWifiSecurity(request.getWifiSecurity());
        // Настройка APN (V39): тумблер по умолчанию выключен — неверная точка доступа
        // может оборвать мобильную связь (аналог VPN-lockdown, 04-security-mdm.md §3).
        config.setApnOverrideEnabled(Boolean.TRUE.equals(request.getApnOverrideEnabled()));
        // Роуминг и правило «гасить Wi-Fi при APN+роуминге» (V61): оба — явные решения администратора.
        config.setAllowDataRoaming(Boolean.TRUE.equals(request.getAllowDataRoaming()));
        config.setTurnOffWifiWithApn(Boolean.TRUE.equals(request.getTurnOffWifiWithApn()));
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

    /**
     * Нормализует название организации ({@code organizationName}, V62).
     *
     * <p>Недоверенный ввод ({@code 04-security-mdm.md} §2): строка уходит на устройство и
     * выводится платформой на экране принадлежности ({@code setOrganizationName}). Удаляем
     * управляющие символы (переводы строк, разметка), схлопываем пробелы, обрезаем длину;
     * пусто — {@code null} («не задавать» — платформа покажет общую формулировку). Значение
     * не логируется (только факт применения на клиенте).
     */
    private String sanitizeOrganizationName(String raw) {
        if (raw == null) return null;
        String cleaned = raw.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s{2,}", " ").trim();
        if (cleaned.isEmpty()) return null;
        if (cleaned.length() > MAX_ORGANIZATION_NAME_LENGTH) {
            cleaned = cleaned.substring(0, MAX_ORGANIZATION_NAME_LENGTH).trim();
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    /**
     * Нормализует список ограничений устройства ({@code restrictions}).
     *
     * <p>Недоверенный ввод ({@code 04-security-mdm.md} §2): строка уходит на устройство и
     * применяется как {@code UserManager.DISALLOW_*} (клиент {@code Utils.lockUserRestrictions}).
     * Каталог {@link RestrictionCatalog} канонизирует и дедуплицирует значения, а также отсеивает
     * <b>невалидный формат</b> ключа (иначе ограничение молча не применилось бы на устройстве).
     * Корректные значения вне каталога сохраняются (forward-compat режима «Дополнительно»).
     * Пустой результат — {@code null}.
     */
    private String sanitizeRestrictions(String raw) {
        int rejected = RestrictionCatalog.rejectedValues(raw).size();
        int unknown = RestrictionCatalog.unknownValues(raw).size();
        if (rejected > 0) {
            // Значения не логируются, только количество (шум/безопасность).
            log.warn("Dropped {} device restriction(s) with invalid key format", rejected);
        }
        if (unknown > 0) {
            log.info("Accepted {} well-formed device restriction(s) outside the catalog", unknown);
        }
        int legacy = RestrictionCatalog.legacyValues(raw).size();
        if (legacy > 0) {
            // «Легаси»-написания (дефект 2026-12-19) приводятся к каноническим значениям каталога.
            // В лог — только количество (сами значения не логируются, как и выше).
            log.info("Canonicalized {} legacy device restriction key(s)", legacy);
        }
        return RestrictionCatalog.normalize(raw);
    }

    /**
     * Нормализует Bluetooth allowlist ({@code bluetoothAllowedDevices}).
     *
     * <p>Недоверенный ввод ({@code 04-security-mdm.md} §2): по этим MAC клиент вызывает
     * {@code createBond()}. Формат строгий — метка + MAC; невалидные строки отбрасываются
     * (иначе сопряжение молча не сработало бы). Значения не логируются, только количество.
     * Пустой результат — {@code null}.
     */
    private String sanitizeBluetoothAllowlist(String raw) {
        int rejected = BluetoothAllowlist.rejectedCount(raw);
        if (rejected > 0) {
            log.warn("Dropped {} Bluetooth allowlist entr(ies) with invalid MAC format", rejected);
        }
        return BluetoothAllowlist.normalize(raw);
    }

    @Transactional
    private List<String> updateRelations(Configuration config, ConfigurationRequest request) {
        // Пакеты приложений, снятых из конфигурации: до удаления привязок их собираем, чтобы
        // поставить устройствам UNINSTALL_APP (ADR-023). Системные приложения не трогаем.
        List<String> removedAppPackages = new ArrayList<>();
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
                // Скрытие приложения (V57): true — скрыть под Device Owner. null/false — не скрывать.
                ca.setHidden(Boolean.TRUE.equals(appReq.getHidden()));
                if (appReq.getSortOrder() != null) ca.setSortOrder(appReq.getSortOrder());
                if (appReq.getKeycode()   != null) ca.setKeycode(appReq.getKeycode());
                if (appReq.getBottom()    != null) ca.setBottom(appReq.getBottom());
                if (appReq.getLongtap()   != null) ca.setLongtap(appReq.getLongtap());
                // Настройки ярлыка и запуска — per-config (ADR-020). runAfterInstall/runAtBoot
                // остаются null, если панель их не прислала: тогда устройство берёт значение
                // каталога (поведение уже сохранённых конфигураций не меняется). Название и URL
                // картинки — недоверенный ввод, проходят нормализацию (схемы, длина, мусор).
                ca.setRunAfterInstall(appReq.getRunAfterInstall());
                ca.setRunAtBoot(appReq.getRunAtBoot());
                String iconText = AppIconPolicy.normalizeLabel(appReq.getIconText());
                String iconUrl = AppIconPolicy.normalizeUrl(appReq.getIconUrl());
                if (appReq.getIconUrl() != null && !appReq.getIconUrl().isBlank() && iconUrl == null) {
                    log.warn("Rejected app icon URL for {} (only http/https, <= {} chars)",
                            appId, AppIconPolicy.MAX_URL_LENGTH);
                }
                ca.setIconText(iconText);
                ca.setIconUrl(iconUrl);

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

            // Полная замена списка приложений: привязки, которых нет в запросе, снимаются.
            // Без этого удаление приложения из «Приложений конфигурации» не отвязывало его —
            // строка оставалась в БД, и приложение возвращалось в список после сохранения.
            // Остальные коллекции (files/actions/loggingRules/applicationSettings) делают
            // полную замену через deleteByConfigurationId; здесь тем же смыслом.
            if (!existingMap.isEmpty()) {
                for (ConfigurationApplication ca : existingMap.values()) {
                    Application app = ca.getApplication();
                    if (app != null && !Boolean.TRUE.equals(app.getSystemApp())
                            && app.getPkg() != null && !app.getPkg().isBlank()) {
                        removedAppPackages.add(app.getPkg());
                    }
                }
                configurationApplicationRepository.deleteAll(existingMap.values());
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

        // 6. Настройка APN (V39) — полная замена списка (как files/actions).
        // Пароль APN — учётные данные: не попадает ни в логи, ни в тексты исключений.
        if (request.getApnSettings() != null) {
            configurationApnRepository.deleteByConfigurationId(config.getId());
            List<ConfigurationApn> apns = sanitizeApns(config, request.getApnSettings());
            if (!apns.isEmpty()) {
                configurationApnRepository.saveAll(apns);
            }
        }

        return removedAppPackages;
    }

    /**
     * Нормализует список APN конфигурации (недоверенный ввод).
     *
     * <p>Пустые строки превращаются в {@code null}, числовые поля ограничиваются
     * диапазонами, MCC/MNC принимаются только как 2–3 цифры; записи без имени точки
     * доступа и дубликаты по {@code entryName} отбрасываются (в лог — только счётчик,
     * без значений: {@code 04-security-mdm.md} §1.2).
     */
    private List<ConfigurationApn> sanitizeApns(Configuration config,
                                                List<ConfigurationApnRequest> requests) {
        List<ConfigurationApn> result = new ArrayList<>();
        Set<String> seenNames = new LinkedHashSet<>();
        int skipped = 0;
        for (ConfigurationApnRequest req : requests) {
            if (req == null || result.size() >= MAX_APN_ENTRIES) {
                skipped++;
                continue;
            }
            String entryName = trimToNull(req.getEntryName(), 255);
            String apn = trimToNull(req.getApn(), 255);
            if (entryName == null && apn == null) {
                // Ни имени, ни точки доступа — запись бессмысленна.
                skipped++;
                continue;
            }
            if (entryName != null && !seenNames.add(entryName.toLowerCase(Locale.ROOT))) {
                skipped++;
                continue;
            }

            ConfigurationApn entity = new ConfigurationApn();
            entity.setConfiguration(config);
            entity.setEntryName(entryName);
            entity.setApn(apn);
            entity.setMcc(digitsOrNull(req.getMcc()));
            entity.setMnc(digitsOrNull(req.getMnc()));
            // auth_type в БД NOT NULL: недопустимое значение приводим к NONE (0), а не к null —
            // иначе вставка упала бы на констрейнте (default колонки Hibernate не использует).
            entity.setAuthType(intOrZero(req.getAuthType(), AUTH_TYPE_MAX));
            entity.setUser(trimToNull(req.getUser(), 255));
            // Пароль не обрезаем по пробелам (это значение, а не текст); только ограничиваем длину.
            entity.setPassword(lengthLimited(req.getPassword(), 255));
            entity.setProxyHost(trimToNull(req.getProxyHost(), 255));
            entity.setProxyPort(rangeOrNull(req.getProxyPort(), 1, 65535));
            entity.setMmsc(trimToNull(req.getMmsc(), 512));
            entity.setMmsProxyHost(trimToNull(req.getMmsProxyHost(), 255));
            entity.setMmsProxyPort(rangeOrNull(req.getMmsProxyPort(), 1, 65535));
            entity.setApnTypes(apnTypesOrDefault(req.getApnTypes()));
            entity.setProtocol(intOrZero(req.getProtocol(), 2));
            entity.setRoamingProtocol(intOrZero(req.getRoamingProtocol(), 2));
            entity.setNetworkTypeBitmask(bitmaskOrNull(req.getNetworkTypeBitmask()));
            entity.setCarrierEnabled(req.getCarrierEnabled() == null ? Boolean.TRUE : req.getCarrierEnabled());
            entity.setMtuV4(rangeOrNull(req.getMtuV4(), 1, 65535));
            entity.setMtuV6(rangeOrNull(req.getMtuV6(), 1, 65535));
            entity.setLastUpdate(req.getLastUpdate() != null ? req.getLastUpdate() : System.currentTimeMillis());
            result.add(entity);
        }
        if (skipped > 0) {
            log.warn("Normalized APN settings for configuration {}: skipped {} invalid/duplicate entries",
                    config.getId(), skipped);
        }
        return result;
    }

    /** Обрезка строки: пустое/пробельное значение — {@code null}, длина ограничена. */
    private String trimToNull(String raw, int maxLength) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    /** Строка из 2–3 цифр (MCC/MNC); иначе {@code null}. */
    private String digitsOrNull(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.length() < 2 || trimmed.length() > 3) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            if (!Character.isDigit(trimmed.charAt(i))) return null;
        }
        return trimmed;
    }

    /** Целое в диапазоне [min, max]; иначе {@code null}. */
    private Integer rangeOrNull(Integer value, int min, int max) {
        return value == null || value < min || value > max ? null : value;
    }

    /** Целое в диапазоне [0, max]; иначе 0 (значение по умолчанию). */
    private int intOrZero(Integer value, int max) {
        return value == null || value < 0 || value > max ? 0 : value;
    }

    /** Битовая маска: {@code null}/неположительное — «не задано», иначе ограничена 16 битами. */
    private Integer bitmaskOrNull(Integer value) {
        return value == null || value <= 0 ? null : (value & APN_BITMASK_LIMIT);
    }

    /** Маска типов APN: по умолчанию {@code default} (1), иначе ограничена 16 битами. */
    private Integer apnTypesOrDefault(Integer value) {
        return value == null || value <= 0 ? 1 : (value & APN_BITMASK_LIMIT);
    }

    /** Ограничение длины строки-секрета (значение в лог не пишется). */
    private String lengthLimited(String raw, int maxLength) {
        if (raw == null || raw.isEmpty()) return null;
        return raw.length() > maxLength ? raw.substring(0, maxLength) : raw;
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

        // APN (V39): список точек доступа конфигурации (пароль — учётные данные).
        List<ConfigurationApn> apns =
                configurationApnRepository.findByConfigurationId(config.getId());
        response.setApnSettings(apns.stream()
                .map(ConfigurationApnMapper.INSTANCE::toResponse)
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
