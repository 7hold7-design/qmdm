package com.qmdm.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.persistence.Column;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Transient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Страж соответствия сущности {@link DeviceAppInventory} и миграции V41.
 *
 * <p><b>Зачем этот тест.</b> На проде Hibernate работает с {@code ddl-auto: validate}, а имя
 * колонки выводится из имени поля. Дефект такого класса уже приводил к отказу запуска
 * ({@code Schema-validation: missing column}) — см. {@link ConfigurationApnSchemaTest}.
 * Поэтому новые сущности обязаны: (1) задавать все колонки <b>явно</b>; (2) совпадать с
 * миграцией. Проверка не требует БД.
 */
class AppInventorySchemaTest {

    private static final Pattern TABLE = Pattern.compile(
            "CREATE TABLE IF NOT EXISTS\\s+device_apps\\s*\\((.*?)\\)\\s*;",
            Pattern.DOTALL);

    private static Set<String> sqlColumns() throws Exception {
        String sql;
        try (InputStream in = AppInventorySchemaTest.class
                .getResourceAsStream("/db/migration/V41__device_apps_inventory.sql")) {
            assertNotNull(in, "миграция V41 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher matcher = TABLE.matcher(sql);
        if (!matcher.find()) {
            fail("не найден CREATE TABLE device_apps в миграции V41");
        }
        Set<String> columns = new LinkedHashSet<>();
        for (String rawLine : matcher.group(1).split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("--")) {
                continue;
            }
            String name = line.split("\\s+")[0];
            if (!name.matches("[a-z][a-z0-9_]*")) {
                continue;
            }
            columns.add(name);
        }
        return columns;
    }

    private static Set<String> entityColumns(Class<?> entity) {
        Set<String> columns = new LinkedHashSet<>();
        for (Field field : entity.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isAnnotationPresent(Transient.class)) {
                continue;
            }
            Column column = field.getAnnotation(Column.class);
            JoinColumn join = field.getAnnotation(JoinColumn.class);
            if (column != null) {
                columns.add(column.name().isEmpty() ? field.getName() : column.name());
            } else if (join != null) {
                columns.add(join.name());
            } else {
                fail("поле " + entity.getSimpleName() + "." + field.getName()
                        + " без явного @Column/@JoinColumn: неявный вывод имён — источник дефекта"
                        + " «missing column» на проде (ddl-auto: validate)");
            }
        }
        return columns;
    }

    @Test
    @DisplayName("device_apps: набор колонок сущности совпадает с миграцией V41")
    void entityColumnsMatchMigration() throws Exception {
        assertEquals(sqlColumns(), entityColumns(DeviceAppInventory.class));
    }

    @Test
    @DisplayName("device_apps: колонки id/device_id/entries/truncated/created_at присутствуют")
    void migrationHasExpectedColumns() throws Exception {
        Set<String> columns = sqlColumns();
        assertTrue(columns.contains("id"), "ожидалась колонка id");
        assertTrue(columns.contains("device_id"), "ожидалась колонка device_id");
        assertTrue(columns.contains("entries"), "ожидалась колонка entries (JSONB)");
        assertTrue(columns.contains("truncated"), "ожидалась колонка truncated");
        assertTrue(columns.contains("created_at"), "ожидалась колонка created_at");
    }
}
