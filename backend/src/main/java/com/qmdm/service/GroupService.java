package com.qmdm.service;

import com.qmdm.dto.GroupChildDTO;
import com.qmdm.dto.GroupDTO;
import com.qmdm.dto.GroupRequest;
import com.qmdm.model.Group;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.GroupRepository;
import com.qmdm.service.group.GroupTreePolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Группы (компании и проекты) — узлы дерева.
 *
 * <p><b>Что здесь принципиально.</b>
 * <ul>
 *   <li>дерево — это <b>данные</b> ({@code parent_id}), но форму дерева проверяет чистая
 *       {@link GroupTreePolicy} <b>до</b> записи: цикл («узел внутрь своего потомка»), глубина,
 *       разбор пути из enrollment. Ошибка администратора превращается в понятный {@code 400},
 *       а не в испорченную структуру;</li>
 *   <li>уникальность имени — <b>в пределах родителя</b> (индекс {@code ux_device_groups_parent_name}),
 *       поэтому «Sales Devices» может существовать в разных компаниях;</li>
 *   <li>удаление узла <b>не каскадное</b>: если внутри есть подгруппы или устройства — {@code 409}.
 *       Массовая отвязка устройств «в один клик» — потеря структуры, молча её не делаем;</li>
 *   <li>счётчики: {@code deviceCount} — устройства узла, {@code subtreeDeviceCount} — узла и всех
 *       подгрупп. Считаются <b>одним</b> агрегирующим запросом, а не N запросами на узел.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GroupService {

    /** Сколько проходов делает импорт, разрешая родителей (защита от цикла в файле). */
    private static final int MAX_IMPORT_PASSES = 5;

    private final GroupRepository groupRepository;
    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;

    @Transactional(readOnly = true)
    public List<GroupDTO> findAll(String search) {
        List<Group> groups = (search != null && !search.isBlank())
                ? groupRepository.findByNameContainingIgnoreCaseOrDescriptionContainingIgnoreCase(search, search)
                : groupRepository.findAll();
        return toDtoList(groups);
    }

    /** Все узлы дерева — нужны панели (построение дерева) и резолву пути при enrollment. */
    @Transactional(readOnly = true)
    public List<Group> findAllEntities() {
        return groupRepository.findAll();
    }

    @Transactional(readOnly = true)
    public GroupDTO findById(String id) {
        Group group = groupRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Группа не найдена"));
        return toDtoList(List.of(group)).get(0);
    }

    /**
     * Id узла и всех его потомков — для фильтра устройств «включая подгруппы».
     *
     * @throws ResponseStatusException 404, если узла нет (панель передала устаревший id)
     */
    @Transactional(readOnly = true)
    public List<String> subtreeIds(String id) {
        Group group = groupRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Группа не найдена"));
        return GroupTreePolicy.subtreeIds(group.getId(),
                GroupTreePolicy.childrenIndex(groupRepository.findAll()));
    }

    // ========== Маппинг с вычисляемыми полями ==========

    /**
     * DTO для набора узлов. Индекс дерева строится по <b>всем</b> узлам (путь, родители, дети),
     * а счётчики берутся одним агрегатом — иначе на каждый узел приходилось бы по запросу.
     */
    private List<GroupDTO> toDtoList(Collection<Group> groups) {
        List<Group> all = groupRepository.findAll();
        Map<String, Group> byId = GroupTreePolicy.byId(all);
        Map<String, List<Group>> index = GroupTreePolicy.childrenIndex(all);
        Map<String, Long> ownCounts = deviceCountsByGroup();
        Map<String, String> configNames = configurationNames(all);

        List<GroupDTO> result = new ArrayList<>(groups.size());
        for (Group group : groups) {
            result.add(toDto(group, byId, index, ownCounts, configNames));
        }
        return result;
    }

    private GroupDTO toDto(Group group, Map<String, Group> byId, Map<String, List<Group>> index,
                           Map<String, Long> ownCounts, Map<String, String> configNames) {
        GroupDTO dto = GroupDTO.fromEntity(group);
        Group parent = group.getParentId() == null ? null : byId.get(group.getParentId());
        dto.setParentName(parent == null ? null : parent.getName());
        dto.setPath(GroupTreePolicy.pathNames(group.getId(), byId));
        dto.setDeviceCount(ownCounts.getOrDefault(group.getId(), 0L));

        long subtree = 0;
        for (String nodeId : GroupTreePolicy.subtreeIds(group.getId(), index)) {
            subtree += ownCounts.getOrDefault(nodeId, 0L);
        }
        List<GroupChildDTO> children = new ArrayList<>();
        for (Group child : index.getOrDefault(group.getId(), List.of())) {
            children.add(new GroupChildDTO(child.getId(), child.getName()));
        }
        dto.setSubtreeDeviceCount(subtree);
        dto.setChildren(children);
        // ВАЖНО: у узла без конфигурации id == null, а configurationNames() может вернуть
        // неизменяемый Map.of() — вызов get(null) на нём бросает NullPointerException
        // (найдено прогоном на стенде 2026-11-29: ответ {"message":null} вместо дерева групп).
        String defaultConfigurationId = group.getDefaultConfigurationId();
        dto.setDefaultConfigurationName(defaultConfigurationId == null
                ? null
                : configNames.get(defaultConfigurationId));
        return dto;
    }

    /** Один агрегирующий запрос вместо N: «узел → число устройств». */
    private Map<String, Long> deviceCountsByGroup() {
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : deviceRepository.countDevicesByGroup()) {
            if (row[0] != null) counts.put((String) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    /** Имена конфигураций, назначенных «по умолчанию» — одним запросом. */
    private Map<String, String> configurationNames(Collection<Group> groups) {
        List<String> ids = groups.stream()
                .map(Group::getDefaultConfigurationId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
        if (ids.isEmpty()) return Map.of();
        Map<String, String> names = new LinkedHashMap<>();
        configurationRepository.findAllById(ids)
                .forEach(config -> names.put(config.getId(), config.getName()));
        return names;
    }

    // ========== Изменение структуры ==========

    /**
     * Создание узла. Родитель задаётся здесь; перемещение существующего узла — только через
     * {@link #move} (так «PUT реквизитов» не может случайно перестроить дерево).
     */
    @Transactional
    public GroupDTO create(GroupRequest request) {
        String name = normalizeName(request);
        String parentId = resolveParentIdForWrite(request.getParentId());
        ensureNameFree(name, parentId, null);

        Group group = new Group();
        group.setName(name);
        group.setDescription(request.getDescription());
        group.setColor(request.getColor());
        group.setParentId(parentId);
        group.setDefaultConfigurationId(validateDefaultConfiguration(request.getDefaultConfigurationId()));

        Group saved = groupRepository.save(group);
        log.info("Group created: id={}, name={}, parentId={}", saved.getId(), saved.getName(), parentId);
        return toDtoList(List.of(saved)).get(0);
    }

    /**
     * Обновление реквизитов узла: название, описание, цвет, конфигурация по умолчанию.
     *
     * <p><b>Родителя здесь не меняем</b> — для структуры есть {@link #move}. Причина: в JSON
     * «поле отсутствует» и «поле null» неотличимы, и PUT мог бы молча перенести узел (например,
     * в корень) у клиента, который просто не прислал поле.
     */
    @Transactional
    public GroupDTO update(String id, GroupRequest request) {
        Group group = groupRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Группа не найдена"));

        if (request.getName() != null && !request.getName().isBlank()) {
            String name = normalizeName(request);
            ensureNameFree(name, group.getParentId(), id);
            group.setName(name);
        }
        if (request.getDescription() != null) group.setDescription(request.getDescription());
        if (request.getColor() != null) group.setColor(request.getColor());
        if (request.getDefaultConfigurationId() != null) {
            group.setDefaultConfigurationId(validateDefaultConfiguration(request.getDefaultConfigurationId()));
        }

        Group saved = groupRepository.save(group);
        return toDtoList(List.of(saved)).get(0);
    }

    /**
     * Перемещение узла в дереве. Структурная операция (в контроллере — только ADMIN).
     *
     * @param newParentId {@code null}/пусто — перенос в корень; остальное проверяет
     *                    {@link GroupTreePolicy#reparentProblem}
     * @throws ResponseStatusException 400 при цикле/превышении глубины/неизвестном родителе,
     *                                 409 если имя занято в новом родителе
     */
    @Transactional
    public GroupDTO move(String id, String newParentId) {
        Group group = groupRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Группа не найдена"));

        String parentId = (newParentId == null || newParentId.isBlank()) ? null : newParentId;
        List<Group> all = groupRepository.findAll();
        String problem = GroupTreePolicy.reparentProblem(id, parentId,
                GroupTreePolicy.byId(all), GroupTreePolicy.childrenIndex(all));
        if (problem != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, problem);
        }
        if (java.util.Objects.equals(group.getParentId(), parentId)) {
            return toDtoList(List.of(group)).get(0); // уже там — идемпотентно
        }
        ensureNameFree(group.getName(), parentId, id);
        String previousParent = group.getParentId();
        group.setParentId(parentId);
        Group saved = groupRepository.save(group);
        log.info("Group moved: id={}, name={}, from={}, to={}", saved.getId(), saved.getName(),
                previousParent, parentId);
        return toDtoList(List.of(saved)).get(0);
    }

    /**
     * Удаление узла. <b>Не каскадное:</b> есть подгруппы или устройства — {@code 409}.
     * Так «удалить компанию» не превращается в молчаливую отвязку парка устройств.
     */
    @Transactional
    public void delete(String id) {
        Group group = groupRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Группа не найдена"));

        List<Group> children = groupRepository.findByParentId(id);
        if (!children.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "В группе " + children.size() + " подгрупп(ы) — сначала перенесите или удалите их");
        }
        long devices = deviceRepository.countByGroupId(id);
        if (devices > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "В группе " + devices + " устройств(а) — сначала перенесите их в другую группу");
        }
        groupRepository.delete(group);
        log.info("Group deleted: id={}, name={}", id, group.getName());
    }

    // ========== Валидация ==========

    private String normalizeName(GroupRequest request) {
        String name = request.getName() == null ? "" : request.getName().trim();
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Название группы обязательно");
        }
        if (name.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Название группы длиннее 255 символов");
        }
        return name;
    }

    /** Родитель для записи: пусто → корень; неизвестный id → 400 (у панели устаревшая вкладка). */
    private String resolveParentIdForWrite(String rawParentId) {
        if (rawParentId == null || rawParentId.isBlank()) return null;
        if (!groupRepository.existsById(rawParentId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Родительская группа не найдена");
        }
        return rawParentId;
    }

    /**
     * Свободно ли имя в пределах родителя — та же семантика, что у индекса
     * {@code ux_device_groups_parent_name (COALESCE(parent_id,''), lower(name))}.
     */
    private void ensureNameFree(String name, String parentId, String selfId) {
        boolean taken = (parentId == null)
                ? (selfId == null
                        ? groupRepository.existsRootByNameIgnoreCase(name)
                        : groupRepository.existsRootByNameIgnoreCaseAndIdNot(name, selfId))
                : (selfId == null
                        ? groupRepository.existsChildByNameIgnoreCase(parentId, name)
                        : groupRepository.existsChildByNameIgnoreCaseAndIdNot(parentId, name, selfId));
        if (taken) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "В этой группе уже есть подгруппа с таким названием");
        }
    }

    // ========== Импорт дерева ==========

    /**
     * Импорт дерева групп из файла панели.
     *
     * <p><b>Почему в несколько проходов.</b> В файле узел может ссылаться на родителя, который
     * идёт ниже (или создаётся этим же импортом). За один проход такие узлы создать нельзя,
     * поэтому делаем до {@value #MAX_IMPORT_PASSES} проходов: на каждом создаём/обновляем те узлы,
     * чей родитель уже разрешён (корень, существующий узел, узел из этого же файла). Не разрешившиеся
     * (битая ссылка или цикл в файле) возвращаются числом {@code unresolved} — сообщаем, а не молчим.
     *
     * <p><b>Обратная совместимость.</b> Старые файлы (без {@code parentId}/{@code parentName})
     * импортируются как корневые — поведение прежних версий.
     */
    @Transactional
    public Map<String, Integer> importAll(List<GroupRequest> requests) {
        int imported = 0, updated = 0, skipped = 0;
        if (requests == null || requests.isEmpty()) {
            return resultMap(0, 0, 0, 0);
        }

        List<GroupRequest> pending = new ArrayList<>();
        for (GroupRequest request : requests) {
            if (request == null || request.getName() == null || request.getName().isBlank()) {
                skipped += 1;
            } else {
                pending.add(request);
            }
        }

        for (int pass = 0; pass < MAX_IMPORT_PASSES && !pending.isEmpty(); pass += 1) {
            List<GroupRequest> next = new ArrayList<>();
            boolean progress = false;
            List<Group> all = groupRepository.findAll();
            Map<String, Group> byId = GroupTreePolicy.byId(all);

            for (GroupRequest request : pending) {
                String name = request.getName().trim();
                if (name.length() > 255) name = name.substring(0, 255);

                ParentRef parent = resolveImportParent(request, byId);
                if (parent.unresolved()) {
                    next.add(request);
                    continue;
                }

                Optional<Group> existing = findByNameUnderParent(all, name, parent.id());
                Group group = existing.orElseGet(Group::new);
                boolean isNew = existing.isEmpty();
                group.setName(name);
                group.setParentId(parent.id());
                if (request.getDescription() != null) group.setDescription(request.getDescription());
                if (request.getColor() != null) group.setColor(request.getColor());
                String defaultConfig = request.getDefaultConfigurationId();
                if (defaultConfig != null && !defaultConfig.isBlank()
                        && configurationRepository.existsById(defaultConfig)) {
                    group.setDefaultConfigurationId(defaultConfig);
                }
                groupRepository.save(group);
                if (isNew) imported += 1; else updated += 1;
                progress = true;
            }

            pending = next;
            if (!progress) break;
        }

        int unresolved = pending.size();
        if (unresolved > 0) {
            log.warn("Group import: {} node(s) unresolved (bad parent reference or cycle in file)", unresolved);
        }
        return resultMap(imported, updated, skipped, unresolved);
    }

    private Map<String, Integer> resultMap(int imported, int updated, int skipped, int unresolved) {
        Map<String, Integer> result = new LinkedHashMap<>();
        result.put("imported", imported);
        result.put("updated", updated);
        result.put("skipped", skipped);
        result.put("unresolved", unresolved);
        return result;
    }

    /** Родитель узла импорта: явный id → имя родителя → корень. */
    private ParentRef resolveImportParent(GroupRequest request, Map<String, Group> byId) {
        String parentId = request.getParentId();
        if (parentId != null && !parentId.isBlank()) {
            return byId.containsKey(parentId) ? ParentRef.of(parentId) : ParentRef.unresolvedParent();
        }
        String parentName = request.getParentName();
        if (parentName != null && !parentName.isBlank()) {
            List<Group> matches = new ArrayList<>();
            for (Group group : byId.values()) {
                if (group.getName() != null && group.getName().equalsIgnoreCase(parentName.trim())) {
                    matches.add(group);
                }
            }
            // 1 совпадение — родитель найден; 0 — возможно, будет создан следующим проходом;
            // больше — имя неоднозначно, связь восстанавливать вслепую нельзя.
            return matches.size() == 1 ? ParentRef.of(matches.get(0).getId()) : ParentRef.unresolvedParent();
        }
        return ParentRef.of(null);
    }

    private Optional<Group> findByNameUnderParent(List<Group> all, String name, String parentId) {
        String normalized = name.toLowerCase(Locale.ROOT);
        for (Group group : all) {
            if (group.getName() != null
                    && group.getName().toLowerCase(Locale.ROOT).equals(normalized)
                    && java.util.Objects.equals(group.getParentId(), parentId)) {
                return Optional.of(group);
            }
        }
        return Optional.empty();
    }

    /** Родитель при импорте: «не разрешён» — это не то же самое, что «корень» ({@code null} id). */
    private record ParentRef(String id, boolean unresolved) {
        static ParentRef of(String id) {
            return new ParentRef(id, false);
        }

        /** Имя фабрики намеренно НЕ {@code unresolved()}: так назывался бы аксессор компонента. */
        static ParentRef unresolvedParent() {
            return new ParentRef(null, true);
        }
    }

    /** Конфигурация по умолчанию: пусто → снять; неизвестный id → 400. */
    private String validateDefaultConfiguration(String configurationId) {
        if (configurationId == null || configurationId.isBlank()) return null;
        if (!configurationRepository.existsById(configurationId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Конфигурация не найдена");
        }
        return configurationId;
    }
}
