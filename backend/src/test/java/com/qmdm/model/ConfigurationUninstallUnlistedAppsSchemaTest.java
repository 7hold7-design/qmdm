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
 * Страж соответствия флага «удаление приложений вне списка» (V65) и сущности.
 *
 * <p><b>Зачем этот тест.</b> На проде Hibernate работает с {@code ddl-auto: validate}, а имя
 * колонки выводится из имени поля: для {@code uninstallUnlistedApps} вывод дал бы
 * {@code uninstallunlistedapps}, тогда как миграция создаёт {@code uninstall_unlisted_apps} —
 * приложение не поднялось бы ({@code Schema-validation: missing column}). Дефект такого класса
 * уже случался (см. {@link ConfigurationBlockUnlistedAppsSchemaTest}). Тест БД не требует.
 */
class ConfigurationUninstallUnlistedAppsSchemaTest {

    @Test
    @DisplayName("V65 добавляет колонку uninstall_unlisted_apps идемпотентно")
    void migrationAddsColumn() throws Exception {
        String sql;
        try (InputStream in = ConfigurationUninstallUnlistedAppsSchemaTest.class
                .getResourceAsStream("/db/migration/V65__configuration_uninstall_unlisted_apps.sql")) {
            assertNotNull(in, "миграция V65 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(sql.contains("uninstall_unlisted_apps"),
                "в V65 ожидалась колонка uninstall_unlisted_apps");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+uninstall_unlisted_apps\\s+BOOLEAN.*"),
                "миграция должна добавлять колонку идемпотентно (ADD COLUMN IF NOT EXISTS)");
    }

    @Test
    @DisplayName("Configuration.uninstallUnlistedApps задан явной колонкой uninstall_unlisted_apps")
    void entityFieldHasExplicitColumn() throws Exception {
        Field field = Configuration.class.getDeclaredField("uninstallUnlistedApps");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Configuration.uninstallUnlistedApps должен быть явный @Column");
        assertTrue("uninstall_unlisted_apps".equals(column.name()),
                "ожидалось @Column(name = \"uninstall_unlisted_apps\")");
    }
}
