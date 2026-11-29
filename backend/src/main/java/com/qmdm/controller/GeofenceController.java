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
 *
 * <p><b>Действия и опасные операции (G5).</b> {@code @PreAuthorize} на методах даёт
 * {@code device:write} (то есть и OPERATOR) — этого достаточно для БЕЗОПАСНЫХ действий
 * (push, разблокировка, назначение обычной конфигурации). Сохранение <b>опасного</b> действия
 * (wipe/reboot/lock/reset/clear-data, конфигурация с {@code newServerUrl}) дополнительно
 * требует роль ADMIN и флаг зоны {@code allowDangerousActions}; проверка — в
 * {@code GeofenceService} (403 — нет роли, 400 — не разрешено зоной). Вызов действия
 * перепроверяет политику на момент срабатывания ({@code GeofenceActionExecutor}).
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
        // Имя берём ДО удаления: после него объект недостижим, а в журнале нужно
        // человекочитаемое название, а не UUID.
        String name = geofenceService.findById(id).getName();
        geofenceService.delete(id);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_GEOFENCE, id,
                Map.of("name", name != null ? name : ""));
        return ResponseEntity.noContent().build();
    }
}
