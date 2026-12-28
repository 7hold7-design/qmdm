package com.qmdm.controller;

import com.qmdm.dto.bundle.AppBundleDto;
import com.qmdm.dto.bundle.AppBundleFromConfigurationRequest;
import com.qmdm.dto.bundle.AppBundleRequest;
import com.qmdm.dto.bundle.ApplyBundleRequest;
import com.qmdm.dto.bundle.ApplyBundleResult;
import com.qmdm.service.AuditService;
import com.qmdm.service.bundle.AppBundleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Пакеты приложений (Application Bundles) для панели.
 *
 * <p><b>Зачем.</b> Набор из нескольких приложений приходилось собирать по одному
 * (страница «Приложения» → «Привязать к конфигурациям») либо копировать всю конфигурацию.
 * Пакет — именованный шаблон состава, применяемый к конфигурациям одним действием.
 *
 * <p><b>Права.</b> Чтение — {@code device:read}; создание/изменение/применение — {@code device:write};
 * удаление — {@code device:delete} (удаление пакета не меняет конфигурации, но является
 * административным действием). Мутации фиксируются в аудите ({@code 04-security-mdm.md} §7) —
 * в {@code details} только имя и счётчики, без состава.
 *
 * <p><b>Контур устройства.</b> Не затрагивается: применение меняет строки
 * {@code configuration_applications}, устройства получают {@code configUpdated} как обычно.
 */
@Slf4j
@RestController
@RequestMapping("/api/bundles")
@RequiredArgsConstructor
public class AppBundleController {

    private final AppBundleService bundleService;
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public List<AppBundleDto> list(@RequestParam(required = false) String search) {
        return bundleService.list(search);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('device:read')")
    public AppBundleDto get(@PathVariable String id) {
        return bundleService.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('device:write')")
    public AppBundleDto create(@Valid @RequestBody AppBundleRequest request) {
        AppBundleDto dto = bundleService.create(request);
        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_BUNDLE, dto.getId(),
                Map.of("name", dto.getName() != null ? dto.getName() : "",
                        "items", dto.getItemCount()));
        return dto;
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public AppBundleDto update(@PathVariable String id, @Valid @RequestBody AppBundleRequest request) {
        AppBundleDto dto = bundleService.update(id, request);
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_BUNDLE, id,
                Map.of("name", dto.getName() != null ? dto.getName() : "",
                        "items", dto.getItemCount()));
        return dto;
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('device:delete')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        // Имя берём ДО удаления: в журнале нужно человекочитаемое название, а не UUID.
        String name = bundleService.get(id).getName();
        bundleService.delete(id);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_BUNDLE, id,
                Map.of("name", name != null ? name : ""));
        return ResponseEntity.noContent().build();
    }

    /** Применение пакета к конфигурациям (ADD/REPLACE). */
    @PostMapping("/{id}/apply")
    @PreAuthorize("hasAuthority('device:write')")
    public ApplyBundleResult apply(@PathVariable String id,
                                   @Valid @RequestBody ApplyBundleRequest request) {
        ApplyBundleResult result = bundleService.apply(id, request);
        // Аудит применения: меняется состав конфигураций, устройства получают configUpdated.
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_CONFIGURATION, null,
                Map.of("name", result.getBundleName() != null ? result.getBundleName() : "",
                        "bundleId", id,
                        "strategy", result.getStrategy(),
                        "configurations", result.getConfigurations(),
                        "added", result.getAdded(),
                        "removed", result.getRemoved()));
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_BUNDLE, id,
                Map.of("name", result.getBundleName() != null ? result.getBundleName() : "",
                        "appliedTo", result.getConfigurations()));
        return result;
    }

    /** Создание пакета из текущего состава приложений конфигурации. */
    @PostMapping("/from-configuration/{configurationId}")
    @PreAuthorize("hasAuthority('device:write')")
    public AppBundleDto createFromConfiguration(@PathVariable String configurationId,
                                                @Valid @RequestBody AppBundleFromConfigurationRequest request) {
        AppBundleDto dto = bundleService.createFromConfiguration(configurationId, request);
        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_BUNDLE, dto.getId(),
                Map.of("name", dto.getName() != null ? dto.getName() : "",
                        "items", dto.getItemCount(),
                        "source", "configuration",
                        "configurationId", configurationId));
        return dto;
    }
}
