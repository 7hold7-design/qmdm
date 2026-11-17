package com.qmdm.service;

import com.qmdm.dto.GroupDTO;
import com.qmdm.dto.GroupRequest;
import com.qmdm.model.Group;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.GroupRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GroupService {

    private final GroupRepository groupRepository;
    private final DeviceRepository deviceRepository;

    public List<GroupDTO> findAll(String search) {
        List<Group> groups = (search != null && !search.isBlank())
                ? groupRepository.findByNameContainingIgnoreCaseOrDescriptionContainingIgnoreCase(search, search)
                : groupRepository.findAll();

        return groups.stream()
                .map(this::toDtoWithCount)
                .collect(Collectors.toList());
    }

    public GroupDTO findById(String id) {
        Group group = groupRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Группа не найдена"));
        return toDtoWithCount(group);
    }

    @Transactional
    public GroupDTO create(GroupRequest request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Название обязательно");
        }
        if (groupRepository.existsByName(request.getName())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Группа с таким названием уже существует");
        }
        Group group = new Group();
        group.setName(request.getName());
        group.setDescription(request.getDescription());
        group.setColor(request.getColor());
        return toDtoWithCount(groupRepository.save(group));
    }

    @Transactional
    public GroupDTO update(String id, GroupRequest request) {
        Group group = groupRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Группа не найдена"));

        if (request.getName() != null && !request.getName().isBlank()
                && !group.getName().equals(request.getName())
                && groupRepository.existsByNameAndIdNot(request.getName(), id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Группа с таким названием уже существует");
        }

        group.setName(request.getName());
        group.setDescription(request.getDescription());
        group.setColor(request.getColor());
        return toDtoWithCount(groupRepository.save(group));
    }

    @Transactional
    public void delete(String id) {
        Group group = groupRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Группа не найдена"));
        // Отвязываем устройства от группы
        deviceRepository.clearGroup(id);
        groupRepository.delete(group);
    }

    private GroupDTO toDtoWithCount(Group group) {
        GroupDTO dto = GroupDTO.fromEntity(group);
        dto.setDeviceCount(deviceRepository.countByGroupId(group.getId()));
        return dto;
    }
@Transactional
    public Map<String, Integer> importAll(List<GroupRequest> groups) {
        int imported = 0, updated = 0, skipped = 0;

        if (groups == null) {
            return Map.of("imported", 0, "updated", 0, "skipped", 0);
        }

        for (GroupRequest req : groups) {
            if (req == null || req.getName() == null || req.getName().isBlank()) {
                skipped++;
                continue;
            }
            String name = req.getName().trim();
            var existing = groupRepository.findByName(name);
            if (existing.isPresent()) {
                Group g = existing.get();
                g.setDescription(req.getDescription());
                g.setColor(req.getColor());
                groupRepository.save(g);
                updated++;
            } else {
                Group g = new Group();
                g.setName(name);
                g.setDescription(req.getDescription());
                g.setColor(req.getColor());
                groupRepository.save(g);
                imported++;
            }
        }
        return Map.of("imported", imported, "updated", updated, "skipped", skipped);
    }

    

}
