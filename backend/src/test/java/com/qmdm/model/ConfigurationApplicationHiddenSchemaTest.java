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
 * Страж соответствия скрытия приложения в конфигурации (V57) и сущности
 * {@link ConfigurationApplication}.
 *
 * <p><b>Зачем этот тест.</b> На проде Hibernate работает с {@code ddl-auto: validate} и сверяет
 * имя и тип колонки: без явного {@code @Column(name = "hidden")} и совпадающего типа старт
 * приложения упал бы (инциденты V47/V48). Тест БД не требует: читает SQL из classpath и
 * проверяет рефлексию по сущности.
 */
class ConfigurationApplicationHiddenSchemaTest {

    private static final String MIGRATION =
            "/db/migration/V57__configuration_application_hidden.sql";

    private static String migration() throws Exception {
        try (InputStream in =
                     ConfigurationApplicationHiddenSchemaTest.class.getResourceAsStream(MIGRATION)) {
            assertNotNull(in, "миграция V57 должна лежать в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V57 добавляет колонку hidden идемпотентно и с явным типом")
    void migrationAddsColumn() throws Exception {
        String sql = migration();
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+hidden\\s+BOOLEAN.*"),
                "ожидалась идемпотентная колонка hidden BOOLEAN");
        assertTrue(sql.contains("ALTER TABLE configuration_applications"),
                "миграция должна менять таблицу configuration_applications");
    }

    @Test
    @DisplayName("Поле сущности объявлено явным @Column с тем же именем")
    void entityFieldHasExplicitColumn() throws Exception {
        Field field = ConfigurationApplication.class.getDeclaredField("hidden");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у ConfigurationApplication.hidden должен быть явный @Column");
        assertEquals("hidden", column.name(), "ожидалось @Column(name = \"hidden\")");
    }
}
