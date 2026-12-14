package com.qmdm.controller;

import com.qmdm.dto.profile.DeviceProfileDto;
import com.qmdm.dto.profile.DeviceProfileRequest;
import com.qmdm.dto.profile.ProfileAssignmentDto;
import com.qmdm.dto.profile.ProfileCollectionCatalogItemDto;
import com.qmdm.dto.profile.ProfileCollectionItemDto;
import com.qmdm.dto.profile.ProfileCollectionsRequest;
import com.qmdm.dto.profile.ProfileExportDto;
import com.qmdm.dto.profile.ProfileFieldDto;
import com.qmdm.dto.profile.ProfileImportRequest;
import com.qmdm.dto.profile.ProfileSimulateRequest;
import com.qmdm.dto.profile.ProfileSimulationDto;
import com.qmdm.dto.profile.ProfileTemplateDto;
import com.qmdm.service.AuditService;
import com.qmdm.service.profile.DeviceProfileCollectionService;
import com.qmdm.service.profile.DeviceProfileService;
import com.qmdm.service.profile.ProfileCollectionCatalogService;
import com.qmdm.service.profile.ProfileFieldCatalog;
import com.qmdm.service.profile.ProfileTemplates;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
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
    private final DeviceProfileCollectionService collectionService;
    private final ProfileCollectionCatalogService catalogService;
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
        DeviceProfileDto dto = profileService.create(request, currentUserName(), allowDangerous(request));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", dto.getName() != null ? dto.getName() : "");
        details.put("fields", dto.getSettings() != null ? dto.getSettings().size() : 0);
        details.put("dangerous", ProfileFieldCatalog.containsDangerous(
                dto.getSettings() != null ? dto.getSettings().keySet() : List.of()));
        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_PROFILE, dto.getId(), details);
        return ResponseEntity.ok(dto);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceProfileDto> update(@PathVariable String id,
                                                   @Valid @RequestBody DeviceProfileRequest request) {
        DeviceProfileDto dto = profileService.update(id, request, allowDangerous(request));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", dto.getName() != null ? dto.getName() : "");
        details.put("fields", dto.getSettings() != null ? dto.getSettings().size() : 0);
        details.put("dangerous", ProfileFieldCatalog.containsDangerous(
                dto.getSettings() != null ? dto.getSettings().keySet() : List.of()));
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

    // ==================== Коллекции (Phase 3) ====================

    /** Текущие элементы коллекций профиля (PC1). */
    @GetMapping("/{id}/collections")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<ProfileCollectionItemDto>> collections(@PathVariable String id) {
        profileService.findById(id);   // 404, если профиля нет
        return ResponseEntity.ok(collectionService.items(id));
    }

    /** Полная замена коллекций профиля (PC2). Изменение рассылает устройствам {@code configUpdated}. */
    @PutMapping("/{id}/collections")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<List<ProfileCollectionItemDto>> setCollections(
            @PathVariable String id, @Valid @RequestBody ProfileCollectionsRequest request) {
        String name = profileService.findById(id).getName();
        boolean allow = Boolean.TRUE.equals(request.getConfirmDangerous()) && isAdmin();
        List<ProfileCollectionItemDto> saved = collectionService.replace(id, request.getItems(), allow);
        // Состав профиля изменился — устройства должны получить конфигурацию, а не ждать опроса.
        profileService.pushConfigUpdated(profileService.affectedDevicesForProfile(id));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", name != null ? name : "");
        details.put("collections", saved.size());
        details.put("dangerous", saved.stream().anyMatch(item -> "APN".equals(item.getKind())));
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_PROFILE, id, details);
        return ResponseEntity.ok(saved);
    }

    /** Кандидаты из конфигурации для редактора коллекций (PC3). */
    @GetMapping("/{id}/collections/catalog")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<ProfileCollectionCatalogItemDto>> catalog(@PathVariable String id,
                                                                        @RequestParam String configurationId,
                                                                        @RequestParam String kind) {
        profileService.findById(id);   // 404, если профиля нет
        return ResponseEntity.ok(catalogService.catalog(configurationId, kind));
    }

    // ==================== Шаблоны, экспорт/импорт, симулятор ====================

    /** Готовые шаблоны профилей (PT1). */
    @GetMapping("/templates")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<List<ProfileTemplateDto>> templates() {
        List<ProfileTemplateDto> result = new ArrayList<>();
        for (ProfileTemplates.Template template : ProfileTemplates.all()) {
            ProfileTemplateDto dto = new ProfileTemplateDto();
            dto.setKey(template.key());
            dto.setName(template.name());
            dto.setDescription(template.description());
            dto.setDangerous(template.dangerous());
            dto.setSettings(new LinkedHashMap<>(template.settings()));
            result.add(dto);
        }
        return ResponseEntity.ok(result);
    }

    /** Создать профиль из шаблона (PT2). Опасный шаблон требует ADMIN и подтверждения. */
    @PostMapping("/templates/{key}/apply")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceProfileDto> applyTemplate(@PathVariable String key,
                                                          @RequestParam(required = false) Boolean confirmDangerous) {
        boolean dangerousTemplate = ProfileTemplates.find(key)
                .map(ProfileTemplates.Template::dangerous).orElse(false);
        DeviceProfileDto dto = profileService.fromTemplate(key, currentUserName(),
                dangerousTemplate && Boolean.TRUE.equals(confirmDangerous) && isAdmin());
        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_PROFILE, dto.getId(),
                Map.of("name", dto.getName() != null ? dto.getName() : "", "template", key));
        return ResponseEntity.ok(dto);
    }

    /** Выгрузка профиля для переноса на другой контур (PE1). */
    @GetMapping("/{id}/export")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<ProfileExportDto> export(@PathVariable String id) {
        ProfileExportDto dto = profileService.export(id);
        auditExport(id, dto);
        return ResponseEntity.ok(dto);
    }

    /** Импорт профиля (PI1): тот же состав, что у экспорта. */
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<DeviceProfileDto> importProfile(@Valid @RequestBody ProfileImportRequest request) {
        boolean allow = Boolean.TRUE.equals(request.getConfirmDangerous()) && isAdmin();
        DeviceProfileDto dto = profileService.importProfile(request, currentUserName(), allow);
        auditService.record(AuditService.ACTION_CREATE, AuditService.ENTITY_PROFILE, dto.getId(),
                Map.of("name", dto.getName() != null ? dto.getName() : "", "imported", true));
        return ResponseEntity.ok(dto);
    }

    /** «Симулятор результата» (PS1): что получат устройства при таком наборе профилей. */
    @PostMapping("/simulate")
    @PreAuthorize("hasAuthority('device:read')")
    public ResponseEntity<ProfileSimulationDto> simulate(@RequestBody ProfileSimulateRequest request) {
        return ResponseEntity.ok(profileService.simulate(request));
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

    /**
     * Разрешены ли опасные поля запроса: роль ADMIN (authority {@code device:delete}) <b>и</b>
     * явное подтверждение. Обе проверки обязательны: роль без подтверждения означала бы случайное
     * изменение контура, подтверждение без роли — «не тот пользователь» (ADR-022 §2.5).
     */
    private static boolean allowDangerous(DeviceProfileRequest request) {
        return request != null && Boolean.TRUE.equals(request.getConfirmDangerous()) && isAdmin();
    }

    /** Проверка роли ADMIN по authority, которой обладает только администратор. */
    private static boolean isAdmin() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            return auth != null && auth.getAuthorities() != null && auth.getAuthorities().stream()
                    .anyMatch(authority -> "device:delete".equals(authority.getAuthority()));
        } catch (Exception e) {
            return false;
        }
    }

    /** Запись в журнал «профиль выгружен» — перенос данных между контурами обязан быть виден. */
    private void auditExport(String id, ProfileExportDto dto) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", dto.getName() != null ? dto.getName() : "");
        details.put("fields", dto.getSettings() != null ? dto.getSettings().size() : 0);
        details.put("collections", dto.getCollections() != null ? dto.getCollections().size() : 0);
        auditService.record(AuditService.ACTION_EXPORT, AuditService.ENTITY_PROFILE, id, details);
    }
}
