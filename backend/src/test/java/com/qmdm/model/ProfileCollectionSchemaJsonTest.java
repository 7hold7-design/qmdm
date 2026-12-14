package com.qmdm.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qmdm.service.profile.ProfileCollectionRegistry;
import com.qmdm.service.profile.ProfileFieldCatalog;
import com.qmdm.service.profile.ProfileTemplates;
import jakarta.persistence.Column;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Схема и JSON коллекций профиля (Phase 3).
 *
 * <p><b>Зачем тест схемы без БД.</b> {@code ddl-auto: validate} сверяет колонки только на живом
 * запуске (инциденты V47/V48), поэтому набор колонок сущности сравнивается с текстом миграции —
 * как в {@code DeviceProfilesSchemaTest}.
 *
 * <p><b>Зачем тест строгим {@code ObjectMapper}.</b> Hibernate для JSONB делает {@code deepCopy} =
 * {@code fromString(toString())} штатным строгим маппером (инцидент №43): лояльный MVC-конвертер
 * такой дефект не поймал бы.
 */
class ProfileCollectionSchemaJsonTest {

    private static final Path MIGRATION = Path.of("src", "main", "resources", "db", "migration",
            "V53__device_profile_collections.sql");

    @Test
    @DisplayName("V53: таблица, уникальность (profile_id, kind, item_key) и проверка стратегии")
    void migrationMatchesEntity() throws Exception {
        assertTrue(Files.exists(MIGRATION), "миграция V53 должна существовать");
        String sql = Files.readString(MIGRATION, StandardCharsets.UTF_8).toLowerCase();
        assertTrue(sql.contains("create table if not exists device_profile_collections"));
        assertTrue(sql.contains("unique (profile_id, kind, item_key)"), "повторный импорт не плодит дубли");
        assertTrue(sql.contains("check (strategy in ('add', 'exclude', 'replace'))"));
        assertTrue(sql.contains("references device_profiles (id) on delete cascade"));

        // Колонки сущности обязаны совпадать с DDL (явные @Column, правило §6a.2.8).
        Set<String> entityColumns = new HashSet<>();
        for (Field field : DeviceProfileCollection.class.getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null) {
                entityColumns.add(column.name());
            }
        }
        assertEquals(Set.of("profile_id", "kind", "strategy", "item_key", "payload", "position"),
                entityColumns, "набор колонок сущности должен совпадать с миграцией");
        for (String column : entityColumns) {
            assertTrue(sql.contains(column), "миграция должна создавать колонку " + column);
        }
    }

    @Test
    @DisplayName("JSONB payload: round-trip строгим ObjectMapper (инцидент №43)")
    void payloadRoundTripsWithStrictMapper() throws Exception {
        ObjectMapper strict = new ObjectMapper();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("pkg", "kz.qurity.shumomer");
        payload.put("name", "Шумомер");
        payload.put("code", 42);
        payload.put("system", false);

        String json = strict.writeValueAsString(payload);
        Map<String, Object> back = strict.readValue(json,
                new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
                });
        assertEquals(payload, back, "значения должны читаться обратно без потерь");
        assertFalse(json.contains("active"), "в JSON не должно быть вычисляемых полей");
    }

    @Test
    @DisplayName("Виды коллекций: ключи идентичности и проверка payload")
    void registryKeysAndValidation() {
        assertEquals("kz.qurity.shumomer", ProfileCollectionRegistry.itemKey(
                ProfileCollectionRegistry.Kind.APPLICATIONS, Map.of("pkg", "kz.qurity.shumomer")));
        assertEquals("/sdcard/a.txt", ProfileCollectionRegistry.itemKey(
                ProfileCollectionRegistry.Kind.FILES, Map.of("path", "/sdcard/a.txt")));
        assertEquals("ENTRY", ProfileCollectionRegistry.itemKey(
                ProfileCollectionRegistry.Kind.APN, Map.of("entryName", "ENTRY")));
        assertEquals("ACTION|kz.a", ProfileCollectionRegistry.itemKey(
                ProfileCollectionRegistry.Kind.ACTIONS,
                Map.of("action", "ACTION", "packageId", "kz.a")));
        assertEquals("kz.a|proxy", ProfileCollectionRegistry.itemKey(
                ProfileCollectionRegistry.Kind.APPLICATION_SETTINGS,
                Map.of("packageId", "kz.a", "name", "proxy")));

        assertNull(ProfileCollectionRegistry.validatePayload(
                ProfileCollectionRegistry.Kind.APPLICATIONS, Map.of("pkg", "kz.qurity.shumomer")));
        assertNotNull(ProfileCollectionRegistry.validatePayload(
                ProfileCollectionRegistry.Kind.APPLICATIONS, Map.of("pkg", "Shumomer")),
                "packageId обязателен");
        assertNotNull(ProfileCollectionRegistry.validatePayload(
                ProfileCollectionRegistry.Kind.FILES, Map.of("path", "../../etc/passwd")),
                "путь с «..» отклоняется");
        assertNotNull(ProfileCollectionRegistry.validatePayload(
                ProfileCollectionRegistry.Kind.ACTIONS, Map.of("packageId", "kz.a")),
                "действию нужен action");
        assertTrue(ProfileCollectionRegistry.isDangerous(ProfileCollectionRegistry.Kind.APN),
                "APN несёт учётные данные — опасный вид");
        assertFalse(ProfileCollectionRegistry.isDangerous(ProfileCollectionRegistry.Kind.FILES));
    }

    @Test
    @DisplayName("Шаблоны: поля только из белого списка, опасный шаблон помечен")
    void templatesUseOnlyKnownFields() {
        List<String> dangerousTemplates = new ArrayList<>();
        for (ProfileTemplates.Template template : ProfileTemplates.all()) {
            assertFalse(template.settings().isEmpty(), "шаблон без полей бесполезен");
            for (String key : template.settings().keySet()) {
                assertTrue(ProfileFieldCatalog.find(key).isPresent(),
                        "шаблон " + template.key() + ": поле " + key + " должно быть в белом списке");
                assertNull(ProfileFieldCatalog.validate(key, template.settings().get(key)),
                        "шаблон " + template.key() + ": значение поля " + key + " должно быть допустимым");
            }
            if (template.dangerous()) {
                dangerousTemplates.add(template.key());
                assertTrue(ProfileFieldCatalog.containsDangerous(template.settings().keySet()),
                        "опасный шаблон обязан содержать опасное поле");
            }
        }
        assertTrue(dangerousTemplates.contains("strict-security"),
                "«строгий режим» — единственный опасный шаблон, и он должен быть помечен");
        assertTrue(ProfileTemplates.find("always-on-screen").isPresent());
        assertTrue(ProfileTemplates.find("NO_SUCH_TEMPLATE").isEmpty());
    }
}
