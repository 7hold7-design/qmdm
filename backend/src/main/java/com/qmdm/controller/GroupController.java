package com.qmdm.controller;

import com.qmdm.dto.GroupDTO;
import com.qmdm.dto.GroupRequest;
import com.qmdm.service.GroupService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
@CrossOrigin
public class GroupController {

    private final GroupService groupService;
    private final com.qmdm.service.AuditService auditService;

    @GetMapping
    public List<GroupDTO> list(@RequestParam(required = false) String search) {
        return groupService.findAll(search);
    }

    @GetMapping("/{id}")
    public GroupDTO get(@PathVariable String id) {
        return groupService.findById(id);
    }

    @PostMapping
    public GroupDTO create(@RequestBody GroupRequest request) {
        GroupDTO dto = groupService.create(request);
        auditService.record(com.qmdm.service.AuditService.ACTION_CREATE,
                com.qmdm.service.AuditService.ENTITY_GROUP, dto.getId(),
                java.util.Map.of("name", dto.getName() != null ? dto.getName() : ""));
        return dto;
    }

    @PutMapping("/{id}")
    public GroupDTO update(@PathVariable String id, @RequestBody GroupRequest request) {
        GroupDTO dto = groupService.update(id, request);
        auditService.record(com.qmdm.service.AuditService.ACTION_UPDATE,
                com.qmdm.service.AuditService.ENTITY_GROUP, id,
                java.util.Map.of("name", dto.getName() != null ? dto.getName() : ""));
        return dto;
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        groupService.delete(id);
        auditService.record(com.qmdm.service.AuditService.ACTION_DELETE,
                com.qmdm.service.AuditService.ENTITY_GROUP, id, null);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/export")
    public ResponseEntity<List<GroupRequest>> exportAll() {
        List<GroupRequest> body = groupService.findAll(null).stream().map(g -> {
            GroupRequest r = new GroupRequest();
            r.setName(g.getName());
            r.setDescription(g.getDescription());
            r.setColor(g.getColor());
            return r;
        }).toList();

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=groups.json")
            .contentType(MediaType.APPLICATION_JSON)
            .body(body);
    }

    @PostMapping("/import")
    public Map<String, Integer> importAll(@RequestBody List<GroupRequest> groups) {
        return groupService.importAll(groups);
    }
}
