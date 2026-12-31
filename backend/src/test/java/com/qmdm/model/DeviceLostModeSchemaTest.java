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
 * Страж соответствия режима «Потеряно» (V66) и сущности {@link Device}.
 *
 * <p><b>Зачем этот тест.</b> На проде Hibernate работает с {@code ddl-auto: validate} и сверяет
 * и имя, и тип колонки. Опечатка в имени поля/аннотации или несовпадение типа (см. инцидент
 * {@code CHAR(64)} в plan-panel-totp-2fa.md) роняют старт backend только на боевом контуре —
 * локальной БД у проекта нет. Тест ловит это заранее и БД не требует.
 */
class DeviceLostModeSchemaTest {

    @Test
    @DisplayName("V66 добавляет lost-колонки идемпотентно с явными типами")
    void migrationAddsColumns() throws Exception {
        String sql;
        try (InputStream in = DeviceLostModeSchemaTest.class
                .getResourceAsStream("/db/migration/V66__device_lost_mode.sql")) {
            assertNotNull(in, "миграция V66 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+lost_mode\\s+BOOLEAN NOT NULL DEFAULT FALSE.*"),
                "lost_mode должен добавляться идемпотентно, BOOLEAN NOT NULL DEFAULT FALSE");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+lost_message\\s+VARCHAR\\(500\\).*"),
                "lost_message должен быть VARCHAR(500)");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+lost_contact_phone\\s+VARCHAR\\(64\\).*"),
                "lost_contact_phone должен быть VARCHAR(64)");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+lost_contact_email\\s+VARCHAR\\(255\\).*"),
                "lost_contact_email должен быть VARCHAR(255)");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+lost_activated_at\\s+TIMESTAMP WITHOUT TIME ZONE.*"),
                "lost_activated_at должен быть TIMESTAMP WITHOUT TIME ZONE (LocalDateTime)");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+lost_activated_by\\s+VARCHAR\\(255\\).*"),
                "lost_activated_by должен быть VARCHAR(255)");
    }

    @Test
    @DisplayName("Device.* потерянного режима заданы явными колонками с нужной длиной")
    void entityFieldsHaveExplicitColumns() throws Exception {
        assertColumn("lostMode", "lost_mode", 255, true);
        assertColumn("lostMessage", "lost_message", 500, false);
        assertColumn("lostContactPhone", "lost_contact_phone", 64, false);
        assertColumn("lostContactEmail", "lost_contact_email", 255, false);
        assertColumn("lostActivatedAt", "lost_activated_at", 255, false);
        assertColumn("lostActivatedBy", "lost_activated_by", 255, false);
    }

    private void assertColumn(String fieldName, String columnName, int length, boolean checkLength)
            throws Exception {
        Field field = Device.class.getDeclaredField(fieldName);
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Device." + fieldName + " должен быть явный @Column");
        assertTrue(columnName.equals(column.name()),
                "ожидалось @Column(name = \"" + columnName + "\") у " + fieldName);
        if (checkLength && length > 0 && column.length() != length) {
            assertTrue(false, "ожидалась length = " + length + " у " + fieldName);
        }
    }
}
