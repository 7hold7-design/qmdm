package com.qmdm.service;

import com.qmdm.dto.ApplicationAttachmentRequest;
import com.qmdm.dto.ApplicationAttachmentResponse;
import com.qmdm.dto.ApplicationRequest;
import com.qmdm.dto.ApplicationResponse;
import com.qmdm.dto.app.AppEntryDto;
import com.qmdm.dto.app.ImportAppsRequest;
import com.qmdm.dto.app.ImportAppsResult;
import com.qmdm.mapper.ApplicationMapper;
import com.qmdm.model.Application;
import com.qmdm.model.ApplicationVersion;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApplication;
import com.qmdm.repository.ApplicationRepository;
import com.qmdm.repository.ApplicationVersionRepository;
import com.qmdm.repository.ConfigurationApplicationRepository;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.mqtt.MqttPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApplicationService {

    private final ApplicationRepository applicationRepository;
    private final ApplicationVersionRepository applicationVersionRepository;
    private final ConfigurationApplicationRepository configurationApplicationRepository;
    private final ConfigurationRepository configurationRepository;
    private final DeviceRepository deviceRepository;
    private final MqttPublisher mqttPublisher;
    private final FileService fileService;

    /** Максимальная длина идентификатора пакета. */
    private static final int MAX_PACKAGE_LENGTH = 255;

    /** Максимальная длина имени приложения. */
    private static final int MAX_APP_NAME_LENGTH = 255;

    /** Максимальная длина версии. */
    private static final int MAX_APP_VERSION_LENGTH = 128;

    /** Шаблон идентификатора пакета (тот же, что в {@code ConfigurationService}). */
    private static final Pattern PACKAGE_PATTERN =
            Pattern.compile("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$");

    public List<ApplicationResponse> getAllApplications() {
        return applicationRepository.findAll().stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public ApplicationResponse getApplication(String id) {
        Application app = applicationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Application not found"));
        return toResponse(app);
    }

    @Transactional
    public ApplicationResponse createApplication(ApplicationRequest request) {
        if (applicationRepository.existsByPkg(request.getPackageName())) {
            throw new RuntimeException("Application with package " + request.getPackageName() + " already exists");
        }
        Application app = new Application();
        app.setId(UUID.randomUUID().toString());
        updateEntity(app, request);
        app.setCreatedAt(LocalDateTime.now());
        app.setUpdatedAt(LocalDateTime.now());
        app = applicationRepository.save(app);

        if (request.getApkUrl() != null && !request.getApkUrl().isEmpty()) {
            ApplicationVersion version = new ApplicationVersion();
            version.setApplication(app);
            version.setUrl(request.getApkUrl());
            version.setVersion(request.getVersion() != null ? request.getVersion() : "1");
            version.setVersionCode(request.getVersionCode());
            version.setArchType(request.getArchType() != null ? request.getArchType() : "universal");
            version = applicationVersionRepository.save(version);

            app.setLatestVersion(version);
            applicationRepository.save(app);
        }
        return toResponse(app);
    }

    @Transactional
    public ApplicationResponse updateApplication(String id, ApplicationRequest request) {
        Application app = applicationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Application not found"));

        if (!app.getPkg().equals(request.getPackageName())
                && applicationRepository.existsByPkg(request.getPackageName())) {
            throw new RuntimeException("Package name already in use");
        }
        updateEntity(app, request);
        app.setUpdatedAt(LocalDateTime.now());
        app = applicationRepository.save(app);
        return toResponse(app);
    }

    @Transactional
    public void deleteApplication(String id) {
        Application app = applicationRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Application not found"));

        if (app.getConfigurationApplications() != null
                && !app.getConfigurationApplications().isEmpty()) {
            throw new RuntimeException(
                    "Невозможно удалить приложение, так как оно привязано к конфигурациям. " +
                    "Сначала удалите привязки.");
        }
        long versionsCount = applicationVersionRepository.countByApplicationId(id);
        if (versionsCount > 0) {
            throw new RuntimeException(
                    "Невозможно удалить приложение, у него есть версии (" + versionsCount + "). " +
                    "Сначала удалите все версии в карточке приложения.");
        }
        if (app.getApkUrl() != null && !app.getApkUrl().isEmpty()
                && !applicationVersionRepository.existsByUrl(app.getApkUrl())) {
            fileService.deleteFileByUrl(app.getApkUrl());
        }
        applicationRepository.deleteById(id);
    }

    @Transactional
    public void attachToConfigurations(String applicationId,
                                       List<ApplicationAttachmentRequest> attachments) {
        Application app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new RuntimeException("Application not found"));

        List<ConfigurationApplication> existing =
                configurationApplicationRepository.findByApplicationId(applicationId);
        Map<String, ConfigurationApplication> existingMap = existing.stream()
                .collect(Collectors.toMap(ca -> ca.getConfiguration().getId(), ca -> ca));

        List<ConfigurationApplication> toSave = new ArrayList<>();
        // Конфигурации, состав приложений которых меняется: им нужно обновить `updatedAt`
        // (форма панели перечитывает данные по сигнатуре `id|updatedAt|состав`) и разослать
        // `configUpdated`, как при обычном сохранении конфигурации.
        Set<String> touchedConfigIds = new java.util.LinkedHashSet<>();

        for (ApplicationAttachmentRequest req : attachments) {
            String configId = req.getConfigurationId();

            if ("none".equals(req.getAction())) {
                configurationApplicationRepository
                        .deleteByConfigurationIdAndApplicationId(configId, applicationId);
                touchedConfigIds.add(configId);
                continue;
            }

            Configuration config = configurationRepository.findById(configId)
                    .orElseThrow(() -> new RuntimeException("Configuration not found: " + configId));

            ConfigurationApplication ca = existingMap.remove(configId);
            if (ca == null) {
                ca = new ConfigurationApplication();
                ca.setConfiguration(config);
                ca.setApplication(app);
                ca.setKeycode(0);
                ca.setBottom(false);
                ca.setLongtap(false);
            }
            ca.setRemove("remove".equals(req.getAction()));
            ca.setShowIcon(req.getShowIcon() != null ? req.getShowIcon() : true);
            if (ca.getSortOrder() == null) ca.setSortOrder(0);

            // Привязка версии
            if (req.getVersionId() != null) {
                ApplicationVersion v = applicationVersionRepository
                        .findByIdAndApplicationId(req.getVersionId(), applicationId)
                        .orElseThrow(() -> new RuntimeException(
                                "Version " + req.getVersionId() + " not found for app " + applicationId));
                ca.setApplicationVersion(v);
            } else {
                ca.setApplicationVersion(null);  // auto-latest per arch
            }
            toSave.add(ca);
            touchedConfigIds.add(configId);
        }

        // Снятые привязки (не пришедшие в запросе) — тоже меняют состав.
        existingMap.values().forEach(ca ->
                touchedConfigIds.add(ca.getConfiguration().getId()));

        if (!existingMap.isEmpty()) {
            configurationApplicationRepository.deleteAll(existingMap.values());
        }
        if (!toSave.isEmpty()) {
            configurationApplicationRepository.saveAll(toSave);
        }

        // «Исправление в корне»: изменение состава приложений — это изменение конфигурации.
        // Обновляем `updatedAt` затронутых конфигураций, иначе панель не видит правку без F5
        // (привязка пишет дочернюю таблицу и не трогает строку `configurations`), а устройства
        // не получают уведомление о новой конфигурации.
        applyConfigTouchAndNotify(touchedConfigIds);
    }

    /**
     * Обновляет {@code updatedAt} затронутых конфигураций и (после коммита) рассылает
     * {@code configUpdated} их устройствам — тем же поведением, что у обычного сохранения
     * конфигурации ({@code ConfigurationService}). Записи делаются в текущей транзакции;
     * публикация push — только после коммита (ADR-007).
     */
    private void applyConfigTouchAndNotify(Set<String> configIds) {
        if (configIds.isEmpty()) {
            return;
        }
        java.time.LocalDateTime now = LocalDateTime.now();
        for (String configId : configIds) {
            configurationRepository.findById(configId).ifPresent(config -> {
                config.setUpdatedAt(now);
                configurationRepository.save(config);
            });
        }

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notifyDevicesAboutConfigUpdate(configIds);
                }
            });
        } else {
            notifyDevicesAboutConfigUpdate(configIds);
        }
        log.info("Application {} attachments changed for {} config(s): updatedAt touched, push queued",
                configIds, configIds.size());
    }

    /** Рассылает {@code configUpdated} устройствам указанных конфигураций. */
    private void notifyDevicesAboutConfigUpdate(Set<String> configIds) {
        com.qmdm.dto.hmdm.PushMessage push = new com.qmdm.dto.hmdm.PushMessage();
        push.setMessageType("configUpdated");
        push.setPayload(null);
        for (String configId : configIds) {
            List<com.qmdm.model.Device> devices = deviceRepository.findByConfigurationId(configId);
            int sent = 0, failed = 0;
            for (com.qmdm.model.Device d : devices) {
                if (mqttPublisher.publishPushMessage(d.getDeviceId(), push)) sent++;
                else failed++;
            }
            log.info("configUpdated push sent to {}/{} device(s) for config {} (failed: {})",
                    sent, devices.size(), configId, failed);
        }
    }


    public List<ApplicationAttachmentResponse> getAttachments(String applicationId) {
        return configurationApplicationRepository.findByApplicationId(applicationId).stream()
                .map(ca -> {
                    ApplicationAttachmentResponse resp = new ApplicationAttachmentResponse();
                    resp.setConfigurationId(ca.getConfiguration().getId());
                    resp.setConfigurationName(ca.getConfiguration().getName());
                    resp.setRemove(ca.getRemove() != null ? ca.getRemove() : false);
                    resp.setShowIcon(ca.getShowIcon() != null ? ca.getShowIcon() : true);
                    resp.setApplicationVersionId(ca.getApplicationVersion() != null
                            ? ca.getApplicationVersion().getId() : null);
                    return resp;
                }).collect(Collectors.toList());
    }

    /**
     * Импортирует выбранные приложения устройства в конфигурацию (V41, инвентарь приложений).
     *
     * <p>Для каждого пакета находим запись каталога {@link Application} или создаём её:
     * системные приложения уже установлены на устройстве, поэтому {@code apkUrl} не нужен —
     * запись лишь разрешает/показывает приложение в конфигурации. Затем привязываем
     * приложение к конфигурации ({@link ConfigurationApplication}).
     *
     * <p>Операция идемпотентна: повторный импорт уже привязанного приложения ничего не
     * дублирует. Значения считаются недоверенными: имя/версия очищаются и обрезаются,
     * пакет обязан соответствовать шаблону (иначе запись пропускается).
     */
    @Transactional
    public ImportAppsResult importApps(String configurationId, List<AppEntryDto> entries) {
        Configuration config = configurationRepository.findById(configurationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Конфигурация не найдена: " + configurationId));

        ImportAppsResult result = new ImportAppsResult();
        result.setConfigurationId(configurationId);
        result.setConfigurationName(config.getName());

        List<AppEntryDto> raw = entries == null ? List.of() : entries;
        if (raw.size() > ImportAppsRequest.MAX_PACKAGES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Слишком много приложений в одном запросе (максимум "
                            + ImportAppsRequest.MAX_PACKAGES + ")");
        }

        // Дубликаты в одном запросе не должны приводить к двойной работе.
        Set<String> seen = new HashSet<>();

        for (AppEntryDto entry : raw) {
            String pkg = normalizePackage(entry != null ? entry.getPkg() : null);
            if (pkg == null) {
                result.setSkipped(result.getSkipped() + 1);
                result.getErrors().add("Пропущено: некорректный идентификатор пакета");
                continue;
            }
            if (!seen.add(pkg)) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }

            Application app = applicationRepository.findByPkg(pkg).orElse(null);
            if (app == null) {
                app = new Application();
                app.setId(UUID.randomUUID().toString());
                app.setPkg(pkg);
                String name = truncate(cleanText(entry != null ? entry.getName() : null), MAX_APP_NAME_LENGTH);
                app.setName(name == null || name.isBlank() ? pkg : name);
                app.setVersion(truncate(cleanText(entry != null ? entry.getVersion() : null), MAX_APP_VERSION_LENGTH));
                app.setSystemApp(true);
                app.setShowIcon(true);
                app.setRunAfterInstall(false);
                app.setRunAtBoot(false);
                app.setArchType("universal");
                app.setCreatedAt(LocalDateTime.now());
                app.setUpdatedAt(LocalDateTime.now());
                app = applicationRepository.save(app);
                result.setCreated(result.getCreated() + 1);
            }

            if (configurationApplicationRepository
                    .existsByConfigurationIdAndApplicationId(configurationId, app.getId())) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }

            ConfigurationApplication ca = new ConfigurationApplication();
            ca.setConfiguration(config);
            ca.setApplication(app);
            ca.setRemove(false);
            ca.setShowIcon(true);
            ca.setSortOrder(0);
            ca.setKeycode(0);
            ca.setBottom(false);
            ca.setLongtap(false);
            configurationApplicationRepository.save(ca);
            result.setAttached(result.getAttached() + 1);
        }

        log.info("Imported device apps into configuration {}: created={} attached={} skipped={}",
                configurationId, result.getCreated(), result.getAttached(), result.getSkipped());
        return result;
    }

    /** Нормализует идентификатор пакета: без управляющих символов, обязан шаблону. */
    private static String normalizePackage(String pkg) {
        String value = cleanText(pkg);
        if (value == null) return null;
        value = value.trim();
        if (value.isEmpty() || value.length() > MAX_PACKAGE_LENGTH
                || !PACKAGE_PATTERN.matcher(value).matches()) {
            return null;
        }
        return value;
    }

    /** Удаляет управляющие символы (в т.ч. перевод строки) — защита от порчи вывода в UI. */
    private static String cleanText(String value) {
        if (value == null) return null;
        return value.replaceAll("[\\p{Cntrl}]", "");
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }

    private void updateEntity(Application app, ApplicationRequest req) {
        app.setPkg(req.getPackageName());
        app.setName(req.getName());
        app.setVersion(req.getVersion());
        app.setVersionCode(req.getVersionCode());
        app.setApkUrl(req.getApkUrl());
        app.setIconUrl(req.getIconUrl());
        app.setSystemApp(req.getSystemApp() != null ? req.getSystemApp() : false);
        app.setShowIcon(req.getShowIcon() != null ? req.getShowIcon() : true);
        app.setRunAfterInstall(req.getRunAfterInstall() != null ? req.getRunAfterInstall() : false);
        app.setRunAtBoot(req.getRunAtBoot() != null ? req.getRunAtBoot() : false);
        app.setArchType(req.getArchType() != null ? req.getArchType() : "universal");
        if (req.getSignatureChecksum() != null && !req.getSignatureChecksum().isBlank()) {
            app.setSignatureChecksum(req.getSignatureChecksum());
        }
    }

    private ApplicationResponse toResponse(Application app) {
        return ApplicationMapper.INSTANCE.toResponse(app);
    }
}
