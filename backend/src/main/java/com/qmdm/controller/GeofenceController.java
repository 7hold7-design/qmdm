package com.qmdm.controller;

import com.qmdm.dto.geofence.GeofenceDto;
import com.qmdm.service.AuditService;
import com.qmdm.service.GeofenceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Геозоны (B2): CRUD из панели.
 *
 * <p><b>Права.</b> Чтение — все роли (зона видна на карте и в журнале оповещений),
 * изменение — {@code device:write} (правит политику контура). Правило доступа
 * дублируется в {@code SecurityConfig} по префиксу пути.
 *
 * <p><b>Аудит.</b> Создание/изменение/удаление зоны фиксируется ({@code CREATE}/
 * {@code UPDATE}/{@code DELETE} · {@code GEOFENCE}): геозона определяет, за чем
 * следит MDM, — изменение правила обязано быть восстановимо
 * ({@code 04-security-mdm.md} §7). В {@code details} — только название зоны.
 */
@Slf4j
@RestController
@RequestMapping("/api/geofences")
@RequiredArgsConstructor
public class GeofenceController {

    private final GeofenceService geofenceService;
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public List<GeofenceDto> list() {
        return geofenceService.findAll();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('device:read')")
    public GeofenceDto get(@PathVariable String id) {
        return geofenceService.findById(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('device:write')")
    public GeofenceDto create(@Valid @RequestBody GeofenceDto request) {
        GeofenceDto dto = geofenceService.create(request);
        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_GEOFENCE, dto.getId(),
                Map.of("name", dto.getName() == null ? "" : dto.getName()));
        return dto;
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public GeofenceDto update(@PathVariable String id, @Valid @RequestBody GeofenceDto request) {
        GeofenceDto dto = geofenceService.update(id, request);
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_GEOFENCE, id,
                Map.of("name", dto.getName() == null ? "" : dto.getName()));
        return dto;
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('device:delete')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        geofenceService.delete(id);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_GEOFENCE, id, null);
        return ResponseEntity.noContent().build();
    }
}
