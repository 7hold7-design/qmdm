package com.qmdm.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import jakarta.persistence.Column;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Страж соответствия флага «запрет запуска приложений вне списка» (V40) и сущности.
 *
 * <p><b>Зачем этот тест.</b> На проде Hibernate работает с {@code ddl-auto: validate}, а имя
 * колонки выводится из имени поля: для {@code blockUnlistedApps} вывод дал бы
 * {@code blockunlistedapps}, тогда как миграция создаёт {@code block_unlisted_apps} —
 * приложение не поднялось бы ({@code Schema-validation: missing column}). Дефект такого класса
 * уже случался (см. {@link ConfigurationApnSchemaTest}). Тест БД не требует.
 */
class ConfigurationBlockUnlistedAppsSchemaTest {

    @Test
    @DisplayName("V40 добавляет колонку block_unlisted_apps идемпотентно")
    void migrationAddsColumn() throws Exception {
        String sql;
        try (InputStream in = ConfigurationBlockUnlistedAppsSchemaTest.class
                .getResourceAsStream("/db/migration/V40__configuration_block_unlisted_apps.sql")) {
            assertNotNull(in, "миграция V40 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(sql.contains("block_unlisted_apps"),
                "в V40 ожидалась колонка block_unlisted_apps");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+block_unlisted_apps\\s+BOOLEAN.*"),
                "миграция должна добавлять колонку идемпотентно (ADD COLUMN IF NOT EXISTS)");
    }

    @Test
    @DisplayName("Configuration.blockUnlistedApps задан явной колонкой block_unlisted_apps")
    void entityFieldHasExplicitColumn() throws Exception {
        Field field = Configuration.class.getDeclaredField("blockUnlistedApps");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Configuration.blockUnlistedApps должен быть явный @Column");
        assertTrue("block_unlisted_apps".equals(column.name()),
                "ожидалось @Column(name = \"block_unlisted_apps\")");
    }
}
