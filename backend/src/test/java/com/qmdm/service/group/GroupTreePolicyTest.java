package com.qmdm.service.group;

import com.qmdm.model.Group;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты дерева групп ({@link GroupTreePolicy}).
 *
 * <p>Проверяется то, что определяет <b>структуру</b> и <b>привязку устройств</b>: путь узла,
 * поддерево для фильтра «включая подгруппы», запрет переноса в своего потомка, предел глубины
 * и разбор пути из enrollment («My Company/Sales Devices»). Ошибка здесь — это либо устройство
 * в чужой компании, либо «полка» вместо дерева, поэтому инварианты зафиксированы явно, включая
 * поведение на испорченных данных (цикл в {@code parent_id}).
 */
class GroupTreePolicyTest {

    private static Group group(String id, String name, String parentId) {
        Group g = new Group();
        g.setId(id);
        g.setName(name);
        g.setParentId(parentId);
        return g;
    }

    /** Дерево примера владельца: My Company → Management/Sales/Warehouse Devices. */
    private static List<Group> sampleTree() {
        return List.of(
                group("root", "My Company", null),
                group("mgmt", "Management Devices", "root"),
                group("sales", "Sales Devices", "root"),
                group("warehouse", "Warehouse Devices", "root"),
                group("sales-kz", "Kazakhstan", "sales"));
    }

    @Test
    @DisplayName("Путь узла — от корня до него самого, именами для хлебных крошек")
    void pathIsBuiltFromRoot() {
        Map<String, Group> byId = GroupTreePolicy.byId(sampleTree());

        assertEquals(List.of("root", "sales", "sales-kz"), GroupTreePolicy.pathIds("sales-kz", byId));
        assertEquals(List.of("My Company", "Sales Devices", "Kazakhstan"),
                GroupTreePolicy.pathNames("sales-kz", byId));
        assertEquals(3, GroupTreePolicy.depth("sales-kz", byId));
        assertEquals(1, GroupTreePolicy.depth("root", byId), "корень — глубина 1");
    }

    @Test
    @DisplayName("Поддерево включает сам узел и всех потомков (для фильтра устройств)")
    void subtreeIncludesSelfAndDescendants() {
        Map<String, List<Group>> index = GroupTreePolicy.childrenIndex(sampleTree());

        assertEquals(List.of("root", "mgmt", "sales", "sales-kz", "warehouse"),
                GroupTreePolicy.subtreeIds("root", index));
        assertEquals(List.of("sales", "sales-kz"), GroupTreePolicy.subtreeIds("sales", index));
        assertEquals(List.of("mgmt"), GroupTreePolicy.subtreeIds("mgmt", index), "лист — только сам");
        assertEquals(3, GroupTreePolicy.height("root", index));
    }

    @Test
    @DisplayName("Перенос в себя и в своего потомка запрещён — дерево не сворачивается в цикл")
    void reparentRejectsCycles() {
        Map<String, Group> byId = GroupTreePolicy.byId(sampleTree());
        Map<String, List<Group>> index = GroupTreePolicy.childrenIndex(sampleTree());

        assertNotNull(GroupTreePolicy.reparentProblem("sales", "sales", byId, index),
                "узел не может быть родителем самому себе");
        assertNotNull(GroupTreePolicy.reparentProblem("sales", "sales-kz", byId, index),
                "перенос в собственного потомка дал бы цикл");
        assertNotNull(GroupTreePolicy.reparentProblem("root", "sales", byId, index));
        assertNull(GroupTreePolicy.reparentProblem("sales-kz", "mgmt", byId, index),
                "перенос к другому узлу допустим");
        assertNull(GroupTreePolicy.reparentProblem("sales", null, byId, index),
                "перенос в корень допустим");
        assertNotNull(GroupTreePolicy.reparentProblem("sales", "нет-такого", byId, index),
                "неизвестный родитель — отказ");
        assertNotNull(GroupTreePolicy.reparentProblem("нет-такого", "sales", byId, index));
    }

    @Test
    @DisplayName("Предельная глубина дерева соблюдается (MAX_DEPTH)")
    void reparentRespectsMaxDepth() {
        List<Group> deep = new java.util.ArrayList<>();
        deep.add(group("n0", "L0", null));
        for (int i = 1; i <= GroupTreePolicy.MAX_DEPTH - 1; i += 1) {
            deep.add(group("n" + i, "L" + i, "n" + (i - 1)));
        }
        Map<String, Group> byId = GroupTreePolicy.byId(deep);
        Map<String, List<Group>> index = GroupTreePolicy.childrenIndex(deep);

        assertNull(GroupTreePolicy.reparentProblem("n0", null, byId, index));
        assertNotNull(GroupTreePolicy.reparentProblem("n0", "n" + (GroupTreePolicy.MAX_DEPTH - 1), byId, index),
                "перенос увеличил бы глубину выше предела");
    }

    @Test
    @DisplayName("Испорченные данные: цикл в parent_id не вешает обход")
    void cyclesInDataDoNotHang() {
        List<Group> broken = List.of(group("a", "A", "b"), group("b", "B", "a"));

        Map<String, Group> byId = GroupTreePolicy.byId(broken);
        Map<String, List<Group>> index = GroupTreePolicy.childrenIndex(broken);

        assertTrue(GroupTreePolicy.pathIds("a", byId).size() <= 2, "обход останавливается на повторе");
        assertTrue(GroupTreePolicy.subtreeIds("a", index).size() <= 2);
    }

    @Test
    @DisplayName("Enrollment: полный путь выбирает узел, короткое уникальное имя тоже")
    void resolveByPathHandlesFullAndShortPaths() {
        GroupTreePolicy.ResolveResult full =
                GroupTreePolicy.resolveByPath("My Company/Sales Devices", sampleTree());
        assertTrue(full.found());
        assertEquals("sales", full.group().getId());

        GroupTreePolicy.ResolveResult shortName =
                GroupTreePolicy.resolveByPath("Warehouse Devices", sampleTree());
        assertTrue(shortName.found());
        assertEquals("warehouse", shortName.group().getId());

        GroupTreePolicy.ResolveResult separators =
                GroupTreePolicy.resolveByPath("my company\\sales devices\\kazakhstan", sampleTree());
        assertTrue(separators.found(), "регистр и разделители не важны");
        assertEquals("sales-kz", separators.group().getId());
    }

    @Test
    @DisplayName("Enrollment: неоднозначное имя без пути НЕ применяется (устройство не уезжает вслепую)")
    void resolveByPathRejectsAmbiguousName() {
        List<Group> duplicated = List.of(
                group("c1", "Company A", null),
                group("c2", "Company B", null),
                group("s1", "Sales Devices", "c1"),
                group("s2", "Sales Devices", "c2"));

        GroupTreePolicy.ResolveResult ambiguous = GroupTreePolicy.resolveByPath("Sales Devices", duplicated);
        assertFalse(ambiguous.found());
        assertNotNull(ambiguous.problem());
        assertTrue(ambiguous.problem().contains("полный путь"));

        GroupTreePolicy.ResolveResult exact =
                GroupTreePolicy.resolveByPath("Company B/Sales Devices", duplicated);
        assertTrue(exact.found(), "полный путь снимает неоднозначность");
        assertEquals("s2", exact.group().getId());
    }

    @Test
    @DisplayName("Enrollment: неизвестный путь — понятная причина, без исключения")
    void resolveByPathReportsMissingNode() {
        GroupTreePolicy.ResolveResult missing =
                GroupTreePolicy.resolveByPath("My Company/No Such Group", sampleTree());
        assertFalse(missing.found());
        assertTrue(missing.problem().contains("No Such Group"));

        assertFalse(GroupTreePolicy.resolveByPath("", sampleTree()).found());
        assertFalse(GroupTreePolicy.resolveByPath("Any", List.of()).found());
    }

    @Test
    @DisplayName("Разбор строки пути: пустые сегменты и смешанные разделители")
    void splitPathNormalizesInput() {
        assertEquals(List.of("A", "B"), GroupTreePolicy.splitPath(" A / B "));
        assertEquals(List.of("A", "B"), GroupTreePolicy.splitPath("A//B"));
        assertEquals(List.of("A", "B"), GroupTreePolicy.splitPath("A\\B"));
        assertEquals(List.of(), GroupTreePolicy.splitPath("/"));
        assertEquals(List.of(), GroupTreePolicy.splitPath(null));
    }
}
