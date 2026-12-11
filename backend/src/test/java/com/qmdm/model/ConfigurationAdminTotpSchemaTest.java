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
 * Страж соответствия kill-switch второго фактора (TOTP) админ-доступа (V46) и сущности.
 *
 * <p><b>Зачем этот тест.</b> Колонка выводится из имени поля: для {@code adminTotpAllowed}
 * Hibernate вывел бы {@code admintotpallowed}, тогда как миграция создаёт {@code admin_totp_allowed} —
 * на проде приложение не поднялось бы ({@code Schema-validation: missing column}). Дефект такого
 * класса уже случался (см. {@link ConfigurationApnSchemaTest}). Тест БД не требует.
 */
class ConfigurationAdminTotpSchemaTest {

    @Test
    @DisplayName("V46 добавляет колонку admin_totp_allowed идемпотентно, с дефолтом TRUE")
    void migrationAddsColumn() throws Exception {
        String sql;
        try (InputStream in = ConfigurationAdminTotpSchemaTest.class
                .getResourceAsStream("/db/migration/V46__configuration_admin_totp_allowed.sql")) {
            assertNotNull(in, "миграция V46 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+admin_totp_allowed\\s+BOOLEAN NOT NULL DEFAULT TRUE.*"),
                "V46 должна добавлять колонку идемпотентно и с безопасным дефолтом TRUE");
    }

    @Test
    @DisplayName("Configuration.adminTotpAllowed задан явной колонкой admin_totp_allowed")
    void entityFieldHasExplicitColumn() throws Exception {
        Field field = Configuration.class.getDeclaredField("adminTotpAllowed");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Configuration.adminTotpAllowed должен быть явный @Column");
        assertEquals("admin_totp_allowed", column.name());
    }
}
