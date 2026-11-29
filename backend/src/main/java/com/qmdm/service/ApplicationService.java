package com.qmdm.service;

import com.qmdm.dto.ApplicationAttachmentRequest;
import com.qmdm.dto.ApplicationAttachmentResponse;
import com.qmdm.dto.ApplicationRequest;
import com.qmdm.dto.ApplicationResponse;
import com.qmdm.mapper.ApplicationMapper;
import com.qmdm.model.Application;
import com.qmdm.model.ApplicationVersion;
import com.qmdm.model.Configuration;
import com.qmdm.model.ConfigurationApplication;
import com.qmdm.repository.ApplicationRepository;
import com.qmdm.repository.ApplicationVersionRepository;
import com.qmdm.repository.ConfigurationApplicationRepository;
import com.qmdm.repository.ConfigurationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApplicationService {

    private final ApplicationRepository applicationRepository;
    private final ApplicationVersionRepository applicationVersionRepository;
    private final ConfigurationApplicationRepository configurationApplicationRepository;
    private final ConfigurationRepository configurationRepository;
    private final FileService fileService;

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

        for (ApplicationAttachmentRequest req : attachments) {
            String configId = req.getConfigurationId();

            if ("none".equals(req.getAction())) {
                configurationApplicationRepository
                        .deleteByConfigurationIdAndApplicationId(configId, applicationId);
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
        }

        if (!existingMap.isEmpty()) {
            configurationApplicationRepository.deleteAll(existingMap.values());
        }
        if (!toSave.isEmpty()) {
            configurationApplicationRepository.saveAll(toSave);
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
