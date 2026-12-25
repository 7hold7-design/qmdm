package com.qmdm.model;

import jakarta.persistence.Column;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Страж соответствия миграции V63 (per-device ключ подписи /rest/**, ADR-030) и сущности
 * {@link Device}.
 *
 * <p><b>Зачем.</b> На проде Hibernate работает с {@code ddl-auto: validate}: имя колонки выводится
 * из имени поля, и расхождение с миграцией роняет старт приложения
 * ({@code Schema-validation: missing column}). Тест БД не требует (эталон —
 * {@code DeviceBoundIccidSchemaTest}).
 */
class DeviceAuthKeySchemaTest {

    @Test
    @DisplayName("V63 добавляет колонки auth_key_* в devices идемпотентно")
    void migrationAddsColumns() throws Exception {
        String sql;
        try (InputStream in = DeviceAuthKeySchemaTest.class
                .getResourceAsStream("/db/migration/V63__device_auth_key.sql")) {
            assertNotNull(in, "миграция V63 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(sql.matches("(?s).*ALTER TABLE devices ADD COLUMN IF NOT EXISTS\\s+auth_key_enc\\s+text.*"),
                "ожидалась devices.auth_key_enc text");
        assertTrue(sql.matches("(?s).*ALTER TABLE devices ADD COLUMN IF NOT EXISTS\\s+auth_key_hash\\s+varchar\\(64\\).*"),
                "ожидалась devices.auth_key_hash varchar(64)");
        assertTrue(sql.matches("(?s).*ALTER TABLE devices ADD COLUMN IF NOT EXISTS\\s+auth_key_issued_at\\s+timestamptz.*"),
                "ожидалась devices.auth_key_issued_at timestamptz");
        assertTrue(sql.matches("(?s).*ALTER TABLE devices ADD COLUMN IF NOT EXISTS\\s+auth_key_version\\s+integer\\s+NOT NULL DEFAULT 0.*"),
                "ожидалась devices.auth_key_version integer NOT NULL DEFAULT 0");
    }

    @Test
    @DisplayName("Поля Device.authKey* имеют явные @Column из V63")
    void deviceColumns() throws Exception {
        assertColumn("authKeyEnc", "auth_key_enc", null);
        assertColumn("authKeyHash", "auth_key_hash", 64);
        assertColumn("authKeyIssuedAt", "auth_key_issued_at", null);
        assertColumn("authKeyVersion", "auth_key_version", null);
    }

    private void assertColumn(String fieldName, String columnName, Integer length) throws Exception {
        Field field = Device.class.getDeclaredField(fieldName);
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Device." + fieldName + " должен быть явный @Column");
        assertTrue(columnName.equals(column.name()),
                "ожидалось @Column(name = \"" + columnName + "\")");
        if (length != null) {
            assertTrue(column.length() == length, "ожидалась length = " + length);
        }
    }
}
