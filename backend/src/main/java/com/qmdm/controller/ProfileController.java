package com.qmdm.controller;

import com.qmdm.dto.profile.DeviceProfileDto;
import com.qmdm.dto.profile.DeviceProfileRequest;
import com.qmdm.dto.profile.ProfileAssignmentDto;
import com.qmdm.dto.profile.ProfileFieldDto;
import com.qmdm.service.AuditService;
import com.qmdm.service.profile.DeviceProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Профили устройств (SOTI-подобная модель): наборы настроек, которые назначаются на группу или
 * на устройство и <b>имеют приоритет над конфигурацией</b>.
 *
 * <p><b>Права.</b> Чтение — все роли (администратор должен видеть, почему на устройстве именно
 * так), изменение — {@code device:write} (ADMIN/OPERATOR), удаление — {@code device:delete}
 * (ADMIN): удаление профиля разом меняет настройки всех устройств, где он назначен.
 *
 * <p><b>Схема формы.</b> {@code GET /api/profiles/fields} отдаёт белый список полей
 * ({@code ProfileFieldRegistry}) — панель строит редактор из него, поэтому ввести
 * неразрешённое поле физически нельзя, а сервер и UI не расходятся.
 *
 * <p>Опасные поля (смена сервера, VPN-lockdown, стирание данных) в Phase 1 реестром не
 * объявлены вовсе: профиль не должен становиться способом обойти проверки
 * {@code 04-security-mdm.md} §3.
 */
@RestController
@RequestMapping("/api/profiles")
@RequiredArgsConstructor
@Slf4j
public class ProfileController {

    private final DeviceProfileService profileService;
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<DeviceProfileDto>> list(@RequestParam(required = false) String search) {
        return ResponseEntity.ok(profileService.findAll(search));
    }

    /** Белый список полей — схема редактора профиля (разделы, типы, границы, подсказки). */
    @GetMapping("/fields")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<ProfileFieldDto>> fields() {
        return ResponseEntity.ok(profileService.fields());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<DeviceProfileDto> get(@PathVariable String id) {
        return ResponseEntity.ok(profileService.findById(id));
    }

    /** Где профиль назначен (узлы дерева и устройства) — для карточки профиля. */
    @GetMapping("/{id}/assignments")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<ProfileAssignmentDto>> assignments(@PathVariable String id) {
        return ResponseEntity.ok(profileService.assignmentsOfProfile(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceProfileDto> create(@Valid @RequestBody DeviceProfileRequest request) {
        DeviceProfileDto dto = profileService.create(request, currentUserName());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", dto.getName() != null ? dto.getName() : "");
        details.put("fields", dto.getSettings() != null ? dto.getSettings().size() : 0);
        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_PROFILE, dto.getId(), details);
        return ResponseEntity.ok(dto);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceProfileDto> update(@PathVariable String id,
                                                   @Valid @RequestBody DeviceProfileRequest request) {
        DeviceProfileDto dto = profileService.update(id, request);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", dto.getName() != null ? dto.getName() : "");
        details.put("fields", dto.getSettings() != null ? dto.getSettings().size() : 0);
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_PROFILE, id, details);
        return ResponseEntity.ok(dto);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('device:delete')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        // Имя берём ДО удаления: в журнале нужен человекочитаемый профиль, а не UUID.
        String name = profileService.findById(id).getName();
        profileService.delete(id);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_PROFILE, id,
                Map.of("name", name != null ? name : ""));
        return ResponseEntity.noContent().build();
    }

    /** Логин администратора (для журнала). Никогда не бросает исключений. */
    private static String currentUserName() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            return auth != null ? auth.getName() : "unknown";
        } catch (Exception e) {
            return "unknown";
        }
    }
}
