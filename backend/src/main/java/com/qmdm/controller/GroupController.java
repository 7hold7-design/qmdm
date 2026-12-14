package com.qmdm.controller;

import com.qmdm.dto.GroupDTO;
import com.qmdm.dto.GroupMoveRequest;
import com.qmdm.dto.GroupRequest;
import com.qmdm.service.GroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Группы (компании и проекты) — узлы дерева.
 *
 * <p><b>Разделение прав.</b> Чтение дерева доступно всем ролям панели (VIEWER видит структуру
 * и фильтрует устройства), а <b>структурные и справочные изменения — только ADMIN</b>:
 * перемещение узла меняет области действия геозон и массовых операций, поэтому оператор
 * не должен «на ходу» переставлять компании.
 *
 * <p>Полный список узлов отдаётся одним запросом ({@code GET /api/groups}): панель строит дерево
 * сама, а узлов в системе десятки — отдельные «дерево-эндпоинты» и фильтры по родителю не нужны.
 */
@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
@CrossOrigin
public class GroupController {

    private final GroupService groupService;
    private final com.qmdm.service.AuditService auditService;
    /** Профили узлов дерева (SOTI-подобная модель): наследуются всеми устройствами поддерева. */
    private final com.qmdm.service.profile.DeviceProfileService deviceProfileService;

    @GetMapping
    public List<GroupDTO> list(@RequestParam(required = false) String search) {
        return groupService.findAll(search);
    }

    @GetMapping("/{id}")
    public GroupDTO get(@PathVariable String id) {
        return groupService.findById(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public GroupDTO create(@RequestBody GroupRequest request) {
        GroupDTO dto = groupService.create(request);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", dto.getName() != null ? dto.getName() : "");
        // Человекочитаемость журнала (2026-11-24): пишем имя родителя, а не его UUID.
        details.put("parent", dto.getParentName() != null ? dto.getParentName() : "—");
        auditService.record(com.qmdm.service.AuditService.ACTION_CREATE,
                com.qmdm.service.AuditService.ENTITY_GROUP, dto.getId(), details);
        return dto;
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public GroupDTO update(@PathVariable String id, @RequestBody GroupRequest request) {
        GroupDTO dto = groupService.update(id, request);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_GROUP, id,
                Map.of("name", dto.getName() != null ? dto.getName() : ""));
        return dto;
    }

    /**
     * Перемещение узла (структура дерева). {@code parentId = null} — перенос в корень.
     * В журнал пишем «откуда → куда» именами: по UUID инцидент не разобрать.
     */
    @PostMapping("/{id}/move")
    @PreAuthorize("hasRole('ADMIN')")
    public GroupDTO move(@PathVariable String id, @RequestBody(required = false) GroupMoveRequest request) {
        GroupDTO before = groupService.findById(id);
        GroupDTO dto = groupService.move(id, request == null ? null : request.getParentId());

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", dto.getName() != null ? dto.getName() : "");
        details.put("from", before.getParentName() != null ? before.getParentName() : "—");
        details.put("to", dto.getParentName() != null ? dto.getParentName() : "—");
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_GROUP, id, details);
        return dto;
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        // Имя берём ДО удаления: после него объект недостижим, а в журнале нужно
        // человекочитаемое название, а не UUID.
        String name = groupService.findById(id).getName();
        groupService.delete(id);
        auditService.record(com.qmdm.service.AuditService.ACTION_DELETE,
                com.qmdm.service.AuditService.ENTITY_GROUP, id,
                Map.of("name", name != null ? name : ""));
        return ResponseEntity.noContent().build();
    }

    /**
     * Экспорт дерева. {@code parentId}/{@code parentName} переносятся, поэтому файл
     * восстанавливает структуру; поля {@code null} у корневых узлов — это норма.
     */
    @GetMapping("/export")
    public ResponseEntity<List<GroupRequest>> exportAll() {
        List<GroupRequest> body = groupService.findAll(null).stream().map(g -> {
            GroupRequest r = new GroupRequest();
            r.setName(g.getName());
            r.setDescription(g.getDescription());
            r.setColor(g.getColor());
            r.setParentId(g.getParentId());
            r.setParentName(g.getParentName());
            r.setDefaultConfigurationId(g.getDefaultConfigurationId());
            return r;
        }).toList();

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=groups.json")
            .contentType(MediaType.APPLICATION_JSON)
            .body(body);
    }

    @PostMapping("/import")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Integer> importAll(@RequestBody List<GroupRequest> groups) {
        return groupService.importAll(groups);
    }

    // ==================== Профили узла (SOTI-подобная модель) ====================
    //
    // Профиль, назначенный на узел, применяется ко ВСЕМ устройствам узла и его поддерева,
    // перекрывая конфигурацию. Это политика парка, поэтому изменение — ADMIN/OPERATOR,
    // чтение — все роли (иначе нельзя понять, откуда на устройстве настройка).

    /** Профили, назначенные на узел (порядок = порядок применения: первый — сильнейший). */
    @GetMapping("/{id}/profiles")
    public List<com.qmdm.dto.profile.ProfileAssignmentDto> profiles(@PathVariable String id) {
        // Узел обязан существовать: иначе панель «работала бы» с опечаткой в id.
        groupService.findById(id);
        return deviceProfileService.assignments(com.qmdm.model.DeviceProfileAssignment.Scope.GROUP, id);
    }

    /** Полная замена набора профилей на узле (порядок приходит из панели). */
    @PutMapping("/{id}/profiles")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATOR')")
    public List<com.qmdm.dto.profile.ProfileAssignmentDto> setProfiles(
            @PathVariable String id,
            @RequestBody com.qmdm.dto.profile.ProfileAssignOrderRequest request) {
        List<com.qmdm.dto.profile.ProfileAssignmentDto> rows = deviceProfileService.setAssignments(
                com.qmdm.model.DeviceProfileAssignment.Scope.GROUP, id, request);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("scope", "GROUP");
        details.put("groupId", id);
        details.put("profiles", request != null && request.getProfileIds() != null
                ? request.getProfileIds().size() : 0);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_PROFILE, id, details);
        return rows;
    }
}
