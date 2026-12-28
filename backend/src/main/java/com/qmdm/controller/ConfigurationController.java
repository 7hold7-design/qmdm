package com.qmdm.controller;

import com.qmdm.dto.ConfigurationRequest;
import com.qmdm.dto.ConfigurationResponse;
import com.qmdm.service.ConfigurationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import lombok.extern.slf4j.Slf4j;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/configurations")
@RequiredArgsConstructor
public class ConfigurationController {

    private final ConfigurationService configurationService;
    private final com.qmdm.service.AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<ConfigurationResponse>> getAll() {
        return ResponseEntity.ok(configurationService.getAllConfigurations());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<ConfigurationResponse> getById(@PathVariable String id) {
        //return ResponseEntity.ok(configurationService.getConfigurationById(id));
          ConfigurationResponse response = configurationService.getConfigurationById(id);
    log.info("Response applications: {}", response.getApplications());
    return ResponseEntity.ok(response);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<ConfigurationResponse> create(@Valid @RequestBody ConfigurationRequest request) {
        ConfigurationResponse response = configurationService.createConfiguration(request);
        auditService.record(com.qmdm.service.AuditService.ACTION_CREATE,
                com.qmdm.service.AuditService.ENTITY_CONFIGURATION, response.getId(),
                java.util.Map.of("name", response.getName() != null ? response.getName() : ""));
        return ResponseEntity.ok(response);
    }

    /**
     * Клонирование конфигурации: независимая копия всех настроек, политик, приложений и
     * пакетов приложений. Привязанные устройства НЕ переносятся — копия создаётся «пустой».
     *
     * <p>Права — как у создания: {@code device:write} (URL-правило {@code POST /api/configurations/**}
     * в {@code SecurityConfig} уже это даёт). Событие пишется в аудит ({@code CREATE}/{@code CONFIGURATION})
     * с указанием источника; секреты (пароли/хеши) в аудит не попадают ({@code 04-security-mdm.md} §7).
     */
    @PostMapping("/{id}/duplicate")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<ConfigurationResponse> duplicate(
            @PathVariable String id,
            @Valid @RequestBody(required = false) com.qmdm.dto.DuplicateConfigurationRequest request) {
        ConfigurationResponse response = configurationService.duplicateConfiguration(id, request);
        auditService.record(com.qmdm.service.AuditService.ACTION_CREATE,
                com.qmdm.service.AuditService.ENTITY_CONFIGURATION, response.getId(),
                java.util.Map.of(
                        "name", response.getName() != null ? response.getName() : "",
                        "sourceId", id));
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<ConfigurationResponse> update(@PathVariable String id,
                                                        @Valid @RequestBody ConfigurationRequest request) {
        ConfigurationResponse response = configurationService.updateConfiguration(id, request);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_CONFIGURATION, id,
                java.util.Map.of("name", response.getName() != null ? response.getName() : ""));
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('device:delete')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        // Имя берём ДО удаления: после него объект недостижим, а в журнале нужно
        // человекочитаемое название, а не UUID (запрос: «вместо ID показывать имя»).
        String name = configurationService.getConfigurationById(id).getName();
        configurationService.deleteConfiguration(id);
        auditService.record(com.qmdm.service.AuditService.ACTION_DELETE,
                com.qmdm.service.AuditService.ENTITY_CONFIGURATION, id,
                java.util.Map.of("name", name != null ? name : ""));
        return ResponseEntity.noContent().build();
    }
}
