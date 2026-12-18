package com.qmdm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Transient;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Страж соответствия сущности {@link DeviceAppSettingsHistory} и миграции V54 (техдолг №45.3).
 *
 * <p>На проде Hibernate работает с {@code ddl-auto: validate}, а имя/тип колонки выводится из поля.
 * Неявный вывод имён и {@code String} без {@code columnDefinition} для {@code TEXT}-колонки — источники
 * дефекта «missing column / wrong column type» на боевом контуре (невидимого без БД).
 * Проверяется парами: набор колонок сущности == колонки {@code CREATE TABLE} из миграции,
 * и {@code setting_value} объявлена именно {@code TEXT}.
 */
class DeviceAppSettingsHistorySchemaTest {

    private static final Pattern TABLE = Pattern.compile(
            "CREATE TABLE IF NOT EXISTS\\s+device_app_settings_history\\s*\\((.*?)\\)\\s*;",
            Pattern.DOTALL);

    /** Колонки из SQL-миграции (без служебных элементов CONSTRAINT). */
    private static Set<String> sqlColumns() throws Exception {
        String sql;
        try (InputStream in = DeviceAppSettingsHistorySchemaTest.class
                .getResourceAsStream("/db/migration/V54__device_app_settings_history.sql")) {
            assertNotNull(in, "миграция V54 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher matcher = TABLE.matcher(sql);
        if (!matcher.find()) {
            fail("не найден CREATE TABLE device_app_settings_history в миграции V54");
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

    /** Колонки сущности; поле без явного {@code @Column} — ошибка (неявный вывод имён). */
    private static Set<String> entityColumns() {
        Set<String> columns = new LinkedHashSet<>();
        for (Field field : DeviceAppSettingsHistory.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isAnnotationPresent(Transient.class)) {
                continue;
            }
            Column column = field.getAnnotation(Column.class);
            if (column == null) {
                fail("поле DeviceAppSettingsHistory." + field.getName()
                        + " без явного @Column — неявный вывод имён ломает ddl-auto: validate");
            }
            columns.add(column.name().isEmpty() ? field.getName() : column.name());
        }
        return columns;
    }

    @Test
    @DisplayName("device_app_settings_history: колонки сущности совпадают с миграцией V54")
    void entityColumnsMatchMigration() throws Exception {
        assertEquals(sqlColumns(), entityColumns());
    }

    @Test
    @DisplayName("setting_value объявлена как TEXT (иначе validate ждёт varchar)")
    void settingValueIsText() throws Exception {
        Field field = DeviceAppSettingsHistory.class.getDeclaredField("value");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у поля value должен быть @Column");
        assertEquals("TEXT", column.columnDefinition(), "setting_value должна быть TEXT");
    }
}
