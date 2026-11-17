package com.qmdm.controller;

import com.qmdm.dto.ApplicationVersionRequest;
import com.qmdm.dto.ApplicationVersionResponse;
import com.qmdm.service.ApplicationVersionService;
import com.qmdm.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/applications/{appId}/versions")
@RequiredArgsConstructor
public class ApplicationVersionController {

    private final ApplicationVersionService versionService;
    /** Версии APK распространяются на парк устройств — изменения обязаны быть в аудите. */
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<ApplicationVersionResponse>> list(@PathVariable String appId) {
        return ResponseEntity.ok(versionService.list(appId));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<ApplicationVersionResponse> create(
            @PathVariable String appId,
            @RequestBody ApplicationVersionRequest req) {
        ApplicationVersionResponse created = versionService.create(appId, req);
        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_APPLICATION_VERSION,
                created.getId() != null ? String.valueOf(created.getId()) : null,
                versionDetails(appId, created));
        return ResponseEntity.ok(created);
    }

    @PutMapping("/{versionId}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<ApplicationVersionResponse> update(
            @PathVariable String appId,
            @PathVariable Long versionId,
            @RequestBody ApplicationVersionRequest req) {
        ApplicationVersionResponse updated = versionService.update(appId, versionId, req);
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_APPLICATION_VERSION,
                String.valueOf(versionId), versionDetails(appId, updated));
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{versionId}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Void> delete(
            @PathVariable String appId,
            @PathVariable Long versionId) {
        versionService.delete(appId, versionId);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_APPLICATION_VERSION,
                String.valueOf(versionId), Map.of("applicationId", appId));
        return ResponseEntity.noContent().build();
    }

    /** Контекст версии БЕЗ секретов: только идентификаторы и метаданные сборки. */
    private Map<String, Object> versionDetails(String appId, ApplicationVersionResponse v) {
        Map<String, Object> details = new HashMap<>();
        details.put("applicationId", appId);
        if (v != null) {
            if (v.getVersion() != null) details.put("version", v.getVersion());
            if (v.getArchType() != null) details.put("archType", v.getArchType());
            if (v.getVersionCode() != null) details.put("versionCode", v.getVersionCode());
        }
        return details;
    }
}
