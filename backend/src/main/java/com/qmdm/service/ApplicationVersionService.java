package com.qmdm.service;

import com.qmdm.dto.ApplicationVersionRequest;
import com.qmdm.dto.ApplicationVersionResponse;
import com.qmdm.mapper.ApplicationVersionMapper;
import com.qmdm.model.Application;
import com.qmdm.model.ApplicationVersion;
import com.qmdm.repository.ApplicationRepository;
import com.qmdm.repository.ApplicationVersionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApplicationVersionService {

    private final ApplicationRepository applicationRepository;
    private final ApplicationVersionRepository applicationVersionRepository;
    /** Удаление файла версии из uploads каскадом (Ф3 ретеншена: отдельного срока у uploads нет). */
    private final FileService fileService;

    // ---------- CRUD ----------

    public List<ApplicationVersionResponse> list(String applicationId) {
        ensureApp(applicationId);
        return applicationVersionRepository
                .findByApplicationIdOrderByCreatedAtDesc(applicationId)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    @Transactional
    public ApplicationVersionResponse create(String applicationId, ApplicationVersionRequest req) {
        Application app = ensureApp(applicationId);
        if (req.getUrl() == null || req.getUrl().isBlank()) {
            throw new IllegalArgumentException("url is required");
        }
        ApplicationVersion v = new ApplicationVersion();
        v.setApplication(app);
        v.setUrl(req.getUrl());
        v.setVersion(req.getVersion() != null ? req.getVersion() : "1");
        v.setVersionCode(req.getVersionCode());
        v.setArchType(normalizeArch(req.getArchType()));
        v.setChecksum(req.getChecksum());
        v.setFileSize(req.getFileSize());
        v.setDeprecated(Boolean.TRUE.equals(req.getDeprecated()));
        v = applicationVersionRepository.save(v);

        syncApplicationLatest(app, v);
        return toResponse(v);
    }

    @Transactional
    public ApplicationVersionResponse update(String applicationId, Long versionId,
                                             ApplicationVersionRequest req) {
        ApplicationVersion v = applicationVersionRepository
                .findByIdAndApplicationId(versionId, applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Version not found: " + versionId));
        if (req.getUrl() != null && !req.getUrl().isBlank()) v.setUrl(req.getUrl());
        if (req.getVersion() != null)      v.setVersion(req.getVersion());
        if (req.getVersionCode() != null)  v.setVersionCode(req.getVersionCode());
        if (req.getArchType() != null)     v.setArchType(normalizeArch(req.getArchType()));
        if (req.getChecksum() != null)     v.setChecksum(req.getChecksum());
        if (req.getFileSize() != null)     v.setFileSize(req.getFileSize());
        if (req.getDeprecated() != null)   v.setDeprecated(req.getDeprecated());
        return toResponse(applicationVersionRepository.save(v));
    }

    @Transactional
    public void delete(String applicationId, Long versionId) {
        ApplicationVersion v = applicationVersionRepository
                .findByIdAndApplicationId(versionId, applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Version not found: " + versionId));
        String url = v.getUrl();
        applicationVersionRepository.delete(v);

        // Каскад uploads: файл версии удаляется вместе с ней — но только если тот же URL
        // не используется другой версией (одна и та же сборка может быть привязана к
        // нескольким приложениям/конфигурациям). Иначе удалили бы работающий APK.
        if (url != null && !url.isBlank() && !applicationVersionRepository.existsByUrl(url)) {
            fileService.deleteFileByUrl(url);
        }
    }

    // ---------- Резолв для устройства ----------

    /**
     * Если задан pinnedVersionId — возвращаем именно её (даже если deprecated).
     * Иначе: сначала версия под arch устройства, затем universal, затем любая активная.
     */
    public Optional<ApplicationVersion> resolve(String applicationId,
                                                String deviceArch,
                                                Long pinnedVersionId) {
        if (pinnedVersionId != null) {
            return applicationVersionRepository.findByIdAndApplicationId(pinnedVersionId, applicationId);
        }
        String arch = normalizeArch(deviceArch);

        Optional<ApplicationVersion> exact = applicationVersionRepository
                .findFirstByApplicationIdAndArchTypeAndDeprecatedFalseOrderByCreatedAtDesc(
                        applicationId, arch);
        if (exact.isPresent()) return exact;

        if (!"universal".equals(arch)) {
            Optional<ApplicationVersion> universal = applicationVersionRepository
                    .findFirstByApplicationIdAndArchTypeAndDeprecatedFalseOrderByCreatedAtDesc(
                            applicationId, "universal");
            if (universal.isPresent()) return universal;
        }
        return applicationVersionRepository
                .findActiveByApplicationId(applicationId)
                .stream().findFirst();
    }

    // ---------- helpers ----------

    private Application ensureApp(String id) {
        return applicationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Application not found: " + id));
    }

    private void syncApplicationLatest(Application app, ApplicationVersion v) {
        if (Boolean.TRUE.equals(v.getDeprecated())) return;
        app.setApkUrl(v.getUrl());
        app.setVersion(v.getVersion());
        app.setVersionCode(v.getVersionCode());
        app.setArchType(v.getArchType());
        applicationRepository.save(app);
    }

    private String normalizeArch(String raw) {
        if (raw == null || raw.isBlank()) return "universal";
        return switch (raw.toLowerCase()) {
            case "arm64-v8a", "arm64"      -> "arm64";
            case "armeabi-v7a", "arm"      -> "armeabi";
            case "x86_64", "x64"           -> "x86_64";
            case "x86"                     -> "x86";
            default                        -> "universal";
        };
    }

    private ApplicationVersionResponse toResponse(ApplicationVersion v) {
        return ApplicationVersionMapper.INSTANCE.toResponse(v);
    }
}
