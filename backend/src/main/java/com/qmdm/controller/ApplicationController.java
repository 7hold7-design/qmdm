package com.qmdm.controller;

import com.qmdm.dto.ApplicationAttachmentRequest;
import com.qmdm.dto.ApplicationRequest;
import com.qmdm.dto.ApplicationResponse;
import com.qmdm.dto.ApplicationAttachmentResponse;
import com.qmdm.service.ApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/applications")
@RequiredArgsConstructor
public class ApplicationController {

    private final ApplicationService applicationService;
    private final com.qmdm.service.AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<ApplicationResponse>> getAll() {
        return ResponseEntity.ok(applicationService.getAllApplications());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<ApplicationResponse> getById(@PathVariable String id) {
        return ResponseEntity.ok(applicationService.getApplication(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<ApplicationResponse> create(@RequestBody ApplicationRequest request) {
        ApplicationResponse response = applicationService.createApplication(request);
        auditService.record(com.qmdm.service.AuditService.ACTION_CREATE,
                com.qmdm.service.AuditService.ENTITY_APPLICATION, response.getId(),
                java.util.Map.of("name", response.getName() != null ? response.getName() : ""));
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<ApplicationResponse> update(@PathVariable String id, @RequestBody ApplicationRequest request) {
        ApplicationResponse response = applicationService.updateApplication(id, request);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_APPLICATION, id,
                java.util.Map.of("name", response.getName() != null ? response.getName() : ""));
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        // Имя берём ДО удаления: после него объект недостижим, а в журнале нужно
        // человекочитаемое название, а не UUID.
        String name = applicationService.getApplication(id).getName();
        applicationService.deleteApplication(id);
        auditService.record(com.qmdm.service.AuditService.ACTION_DELETE,
                com.qmdm.service.AuditService.ENTITY_APPLICATION, id,
                java.util.Map.of("name", name != null ? name : ""));
        return ResponseEntity.noContent().build();
    }

    // ЕДИНСТВЕННЫЙ метод для привязки к конфигурациям
    @PostMapping("/{id}/attach-to-configurations")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Void> attachToConfigurations(
            @PathVariable String id,
            @RequestBody List<ApplicationAttachmentRequest> attachments) {
        applicationService.attachToConfigurations(id, attachments);
        return ResponseEntity.ok().build();
    }
    @GetMapping("/{id}/attachments")
@PreAuthorize("hasAuthority('device:read')")
public ResponseEntity<List<ApplicationAttachmentResponse>> getAttachments(@PathVariable String id) {
    return ResponseEntity.ok(applicationService.getAttachments(id));
}
}
