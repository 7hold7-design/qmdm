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
 * Страж соответствия колонки ограничений экрана блокировки (V60) и сущности {@link Configuration}.
 *
 * <p><b>Зачем.</b> На проде Hibernate работает с {@code ddl-auto: validate} и сверяет <b>имя, длину
 * и тип</b> колонки: расхождение = падение старта (инциденты V47/V48 — «wrong column type … bpchar»).
 * Локальной БД у проекта нет, поэтому проверка идёт без неё: SQL читается из classpath, сущность —
 * рефлексией.
 */
class ConfigurationKeyguardFeaturesSchemaTest {

    private static final String MIGRATION =
            "/db/migration/V60__configuration_keyguard_features.sql";

    private static String migration() throws Exception {
        try (InputStream in =
                     ConfigurationKeyguardFeaturesSchemaTest.class.getResourceAsStream(MIGRATION)) {
            assertNotNull(in, "миграция V60 должна лежать в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V60 добавляет колонку keyguard_disabled_features идемпотентно и как VARCHAR(512)")
    void migrationAddsColumn() throws Exception {
        String sql = migration();
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+keyguard_disabled_features\\s+VARCHAR\\(512\\).*"),
                "ожидалась идемпотентная колонка keyguard_disabled_features VARCHAR(512)");
        assertTrue(sql.contains("ALTER TABLE configurations"),
                "миграция должна менять таблицу configurations");
    }

    @Test
    @DisplayName("Поле сущности: явный @Column с тем же именем и длиной 512")
    void entityFieldHasExplicitColumn() throws Exception {
        Field field = Configuration.class.getDeclaredField("keyguardDisabledFeatures");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Configuration.keyguardDisabledFeatures должен быть явный @Column");
        assertEquals("keyguard_disabled_features", column.name(),
                "ожидалось @Column(name = \"keyguard_disabled_features\")");
        assertEquals(512, column.length(), "длина колонки должна совпадать с миграцией (512)");
    }
}
