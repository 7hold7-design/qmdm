package com.qmdm.service.profile;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Проверки слияния коллекций профиля (Phase 3): стратегии ADD / EXCLUDE / REPLACE, порядок
 * профилей и неизменность базовых списков.
 */
class CollectionMergePolicyTest {

    private static Map<String, LinkedHashMap<String, Map<String, Object>>> base() {
        LinkedHashMap<String, Map<String, Object>> apps = new LinkedHashMap<>();
        apps.put("kz.a", Map.of("pkg", "kz.a", "name", "A"));
        apps.put("kz.b", Map.of("pkg", "kz.b", "name", "B"));
        Map<String, LinkedHashMap<String, Map<String, Object>>> base = new LinkedHashMap<>();
        base.put("APPLICATIONS", apps);
        return base;
    }

    private static CollectionMergePolicy.Item item(String kind, String strategy, String key,
                                                   Map<String, Object> payload) {
        return new CollectionMergePolicy.Item(kind, strategy, key, payload);
    }

    private static CollectionMergePolicy.ProfileCollections profile(String id, CollectionMergePolicy.Item... items) {
        Map<String, List<CollectionMergePolicy.Item>> byKind = new LinkedHashMap<>();
        for (CollectionMergePolicy.Item item : items) {
            byKind.computeIfAbsent(item.kind(), key -> new ArrayList<>()).add(item);
        }
        return new CollectionMergePolicy.ProfileCollections(id, "Профиль " + id, byKind);
    }

    @Test
    @DisplayName("ADD: добавляет элемент, одноимённый — переопределяет; база не меняется")
    void addKeepsBaseAndOverridesSameKey() {
        Map<String, LinkedHashMap<String, Map<String, Object>>> source = base();
        var merged = CollectionMergePolicy.merge(source, List.of(profile("p1",
                item("APPLICATIONS", "ADD", "kz.c", Map.of("pkg", "kz.c", "name", "C")),
                item("APPLICATIONS", "ADD", "kz.a", Map.of("pkg", "kz.a", "name", "A-новая")))));

        Map<String, Map<String, Object>> apps = merged.get("APPLICATIONS");
        assertEquals(3, apps.size(), "два базовых + один добавленный");
        assertEquals("A-новая", apps.get("kz.a").get("name"), "профиль перекрыл одноимённый элемент");
        assertEquals("B", apps.get("kz.b").get("name"), "остальные элементы сохранены");
        assertEquals("A", source.get("APPLICATIONS").get("kz.a").get("name"),
                "базовый список не должен мутироваться");
    }

    @Test
    @DisplayName("EXCLUDE: удаляет элемент базы по ключу (payload не нужен)")
    void excludeRemovesItem() {
        var merged = CollectionMergePolicy.merge(base(), List.of(profile("p1",
                item("APPLICATIONS", "EXCLUDE", "kz.b", null))));

        assertFalse(merged.get("APPLICATIONS").containsKey("kz.b"));
        assertTrue(merged.get("APPLICATIONS").containsKey("kz.a"));
    }

    @Test
    @DisplayName("REPLACE: база по виду отбрасывается, остаются только элементы профиля")
    void replaceDropsBase() {
        var merged = CollectionMergePolicy.merge(base(), List.of(profile("p1",
                item("APPLICATIONS", "REPLACE", "kz.c", Map.of("pkg", "kz.c")),
                item("APPLICATIONS", "REPLACE", "kz.d", Map.of("pkg", "kz.d")))));

        assertEquals(2, merged.get("APPLICATIONS").size());
        assertNull(merged.get("APPLICATIONS").get("kz.a"), "базовые элементы отброшены");
    }

    @Test
    @DisplayName("Порядок: слабейший ADD и сильнейший EXCLUDE дают исключение")
    void weakerAddThenStrongerExcludeWins() {
        var merged = CollectionMergePolicy.merge(base(), List.of(
                profile("strong", item("APPLICATIONS", "EXCLUDE", "kz.a", null)),
                profile("weak", item("APPLICATIONS", "ADD", "kz.a", Map.of("pkg", "kz.a")))));

        assertFalse(merged.get("APPLICATIONS").containsKey("kz.a"),
                "сильнейший профиль исключил элемент, слабейший его не вернул");
    }

    @Test
    @DisplayName("Описание применённого: вид, стратегия, число элементов и профиль")
    void describeReportsAppliedCollections() {
        List<CollectionMergePolicy.Applied> applied = CollectionMergePolicy.describe(List.of(
                profile("p1", item("APPLICATIONS", "ADD", "kz.c", Map.of("pkg", "kz.c"))),
                profile("p2", item("FILES", "REPLACE", "/sdcard/a.txt", Map.of("path", "/sdcard/a.txt")))));

        assertEquals(2, applied.size());
        assertEquals("APPLICATIONS", applied.get(0).kind());
        assertEquals("ADD", applied.get(0).strategy());
        assertEquals(1, applied.get(0).count());
        assertEquals("p2", applied.get(1).profileId());
        assertEquals("FILES", applied.get(1).kind());
    }

    @Test
    @DisplayName("Пустой вход: база возвращается как есть, описание пустое")
    void emptyProfilesReturnBase() {
        var merged = CollectionMergePolicy.merge(base(), List.of());
        assertEquals(2, merged.get("APPLICATIONS").size());
        assertTrue(CollectionMergePolicy.describe(List.of()).isEmpty());
    }
}
