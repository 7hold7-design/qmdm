package com.qmdm.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import jakarta.persistence.Column;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Страж соответствия настроек приложения в конфигурации (V51) и сущности
 * {@link ConfigurationApplication}.
 *
 * <p><b>Зачем этот тест.</b> На проде Hibernate работает с {@code ddl-auto: validate} и сверяет
 * и имя колонки, и её <b>тип</b>: имя выводится из поля ({@code runAfterInstall} →
 * {@code run_after_install} — совпадает, но полагаться на вывод нельзя), а {@code VARCHAR(1024)}
 * против {@code char}/{@code text} уронил бы старт приложения (инциденты V47/V48). Тест БД
 * не требует: читает SQL из classpath и рефлексию по сущности.
 */
class ConfigurationAppOptionsSchemaTest {

    private static final String MIGRATION =
            "/db/migration/V51__configuration_application_options.sql";

    private static String migration() throws Exception {
        try (InputStream in = ConfigurationAppOptionsSchemaTest.class.getResourceAsStream(MIGRATION)) {
            assertNotNull(in, "миграция V51 должна лежать в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V51 добавляет четыре колонки идемпотентно и с явными типами")
    void migrationAddsColumns() throws Exception {
        String sql = migration();
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+run_after_install\\s+BOOLEAN.*"),
                "ожидалась идемпотентная колонка run_after_install BOOLEAN");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+run_at_boot\\s+BOOLEAN.*"),
                "ожидалась идемпотентная колонка run_at_boot BOOLEAN");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+icon_text\\s+VARCHAR\\(255\\).*"),
                "ожидалась идемпотентная колонка icon_text VARCHAR(255)");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+icon_url\\s+VARCHAR\\(1024\\).*"),
                "ожидалась идемпотентная колонка icon_url VARCHAR(1024)");
        assertTrue(sql.contains("ALTER TABLE configuration_applications"),
                "миграция должна менять таблицу configuration_applications");
    }

    @Test
    @DisplayName("Поля сущности объявлены явными @Column с теми же именами и длинами")
    void entityFieldsHaveExplicitColumns() throws Exception {
        assertColumn("runAfterInstall", "run_after_install", null);
        assertColumn("runAtBoot", "run_at_boot", null);
        assertColumn("iconText", "icon_text", 255);
        assertColumn("iconUrl", "icon_url", 1024);
    }

    private static void assertColumn(String fieldName, String columnName, Integer length)
            throws Exception {
        Field field = ConfigurationApplication.class.getDeclaredField(fieldName);
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у ConfigurationApplication." + fieldName + " должен быть явный @Column");
        assertEquals(columnName, column.name(),
                "ожидалось @Column(name = \"" + columnName + "\") у поля " + fieldName);
        if (length != null) {
            assertEquals(length.intValue(), column.length(),
                    "длина строки должна совпадать с миграцией (иначе validate уронит старт)");
        }
    }
}
