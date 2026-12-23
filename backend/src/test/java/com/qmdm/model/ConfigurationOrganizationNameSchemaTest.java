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
 * Страж соответствия колонки названия организации (V62) и сущности {@link Configuration}.
 *
 * <p><b>Зачем.</b> На проде Hibernate работает с {@code ddl-auto: validate} и сверяет <b>имя, длину
 * и тип</b> колонки: расхождение = падение старта (инциденты V47/V48 — «wrong column type … bpchar»).
 * Локальной БД у проекта нет, поэтому проверка идёт без неё: SQL читается из classpath, сущность —
 * рефлексией.
 */
class ConfigurationOrganizationNameSchemaTest {

    private static final String MIGRATION =
            "/db/migration/V62__configuration_organization_name.sql";

    private static String migration() throws Exception {
        try (InputStream in =
                     ConfigurationOrganizationNameSchemaTest.class.getResourceAsStream(MIGRATION)) {
            assertNotNull(in, "миграция V62 должна лежать в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V62 добавляет колонку organization_name идемпотентно и как VARCHAR(255)")
    void migrationAddsColumn() throws Exception {
        String sql = migration();
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+organization_name\\s+VARCHAR\\(255\\).*"),
                "ожидалась идемпотентная колонка organization_name VARCHAR(255)");
        assertTrue(sql.contains("ALTER TABLE configurations"),
                "миграция должна менять таблицу configurations");
    }

    @Test
    @DisplayName("Поле сущности: явный @Column с тем же именем и длиной 255")
    void entityFieldHasExplicitColumn() throws Exception {
        Field field = Configuration.class.getDeclaredField("organizationName");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Configuration.organizationName должен быть явный @Column");
        assertEquals("organization_name", column.name(),
                "ожидалось @Column(name = \"organization_name\")");
        assertEquals(255, column.length(), "длина колонки должна совпадать с миграцией (255)");
    }
}
