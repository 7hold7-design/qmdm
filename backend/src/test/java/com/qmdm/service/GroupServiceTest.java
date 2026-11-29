package com.qmdm.service;

import com.qmdm.dto.GroupDTO;
import com.qmdm.dto.GroupRequest;
import com.qmdm.model.Group;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.GroupRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Тесты сервиса дерева групп ({@link GroupService}).
 *
 * <p>Проверяются <b>отказы</b>, а не «счастливый путь»: дубликат имени в родителе (409),
 * перенос узла внутрь своего потомка (400), удаление узла с подгруппами или устройствами (409),
 * а также расчёт производных полей (путь, счётчики «в узле / с подгруппами»). Именно эти ветки
 * защищают структуру парка: ошибка здесь — либо «полка» вместо дерева, либо устройство в чужой
 * компании, либо молчаливая отвязка устройств при удалении.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GroupServiceTest {

    @Mock
    private GroupRepository groupRepository;
    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private ConfigurationRepository configurationRepository;

    @InjectMocks
    private GroupService service;

    private static Group group(String id, String name, String parentId) {
        Group g = new Group();
        g.setId(id);
        g.setName(name);
        g.setParentId(parentId);
        return g;
    }

    private static GroupRequest request(String name, String parentId) {
        GroupRequest r = new GroupRequest();
        r.setName(name);
        r.setParentId(parentId);
        return r;
    }

    @Test
    @DisplayName("Дубликат имени у того же родителя → 409 (уникальность в пределах родителя)")
    void createRejectsDuplicateSibling() {
        // Родитель существует (иначе отказ был бы 400 «родитель не найден» — проверка идёт первой),
        // но имя в нём уже занято.
        when(groupRepository.existsById("parent-1")).thenReturn(true);
        when(groupRepository.existsChildByNameIgnoreCase("parent-1", "Sales Devices")).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.create(request("Sales Devices", "parent-1")));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    }

    @Test
    @DisplayName("Одно и то же имя в РАЗНЫХ компаниях допустимо (в этом и смысл дерева)")
    void createAllowsSameNameInDifferentParents() {
        Group created = group("new", "Sales Devices", "parent-2");
        when(groupRepository.existsById("parent-2")).thenReturn(true);
        when(groupRepository.existsChildByNameIgnoreCase("parent-2", "Sales Devices")).thenReturn(false);
        when(groupRepository.existsRootByNameIgnoreCase(anyString())).thenReturn(false);
        when(groupRepository.save(any(Group.class))).thenReturn(created);
        when(groupRepository.findAll()).thenReturn(List.of(created));

        GroupDTO dto = service.create(request("Sales Devices", "parent-2"));

        assertEquals("Sales Devices", dto.getName());
    }

    @Test
    @DisplayName("Неизвестный родитель → 400 (у панели устаревшая вкладка)")
    void createRejectsUnknownParent() {
        when(groupRepository.existsById("ghost")).thenReturn(false);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.create(request("Sales", "ghost")));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    @DisplayName("Перенос узла внутрь своего потомка → 400 (цикл не создаём)")
    void moveRejectsCycle() {
        Group root = group("root", "My Company", null);
        Group child = group("child", "Acme", "root");
        when(groupRepository.findById("root")).thenReturn(Optional.of(root));
        when(groupRepository.findAll()).thenReturn(List.of(root, child));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.move("root", "child"));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(String.valueOf(ex.getReason()).contains("потомк"));
    }

    @Test
    @DisplayName("Удаление узла с подгруппами → 409 (никаких каскадов)")
    void deleteRejectsWhenHasChildren() {
        when(groupRepository.findById("root")).thenReturn(Optional.of(group("root", "My Company", null)));
        when(groupRepository.findByParentId("root")).thenReturn(List.of(group("child", "Acme", "root")));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.delete("root"));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    }

    @Test
    @DisplayName("Удаление узла с устройствами → 409 (не отвязываем парк молча)")
    void deleteRejectsWhenHasDevices() {
        when(groupRepository.findById("sales")).thenReturn(Optional.of(group("sales", "Sales", null)));
        when(groupRepository.findByParentId("sales")).thenReturn(List.of());
        when(deviceRepository.countByGroupId("sales")).thenReturn(3L);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.delete("sales"));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    }

    @Test
    @DisplayName("Путь и счётчики: «в узле» и «с подгруппами» считаются по дереву")
    void listComputesPathAndSubtreeCounts() {
        Group root = group("root", "My Company", null);
        Group acme = group("acme", "Acme", "root");
        Group sales = group("sales", "Sales Devices", "acme");
        when(groupRepository.findAll()).thenReturn(List.of(root, acme, sales));
        when(deviceRepository.countDevicesByGroup()).thenReturn(List.of(
                new Object[]{"acme", 1L},
                new Object[]{"sales", 2L}));

        List<GroupDTO> dtos = service.findAll(null);

        GroupDTO rootDto = dtos.stream().filter(d -> "root".equals(d.getId())).findFirst().orElseThrow();
        assertEquals(List.of("My Company"), rootDto.getPath());
        assertEquals(0L, rootDto.getDeviceCount(), "в самом корне устройств нет");
        assertEquals(3L, rootDto.getSubtreeDeviceCount(), "1 (Acme) + 2 (Sales Devices)");
        assertEquals(1, rootDto.getChildren().size(), "прямой ребёнок корня — Acme");

        GroupDTO salesDto = dtos.stream().filter(d -> "sales".equals(d.getId())).findFirst().orElseThrow();
        assertEquals(List.of("My Company", "Acme", "Sales Devices"), salesDto.getPath());
        assertEquals("Acme", salesDto.getParentName());
        assertEquals(2L, salesDto.getDeviceCount());
        assertEquals(2L, salesDto.getSubtreeDeviceCount());
    }
}
