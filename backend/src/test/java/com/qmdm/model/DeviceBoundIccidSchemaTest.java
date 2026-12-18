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
 * Страж соответствия миграции V55 (привязка устройства к ICCID) и сущности {@link Device}.
 *
 * <p><b>Зачем.</b> На проде Hibernate работает с {@code ddl-auto: validate}: имя колонки выводится
 * из имени поля, и расхождение с миграцией роняет старт приложения
 * ({@code Schema-validation: missing column}). Тест БД не требует (эталон —
 * {@code ConfigurationBluetoothAllowlistSchemaTest}).
 */
class DeviceBoundIccidSchemaTest {

    @Test
    @DisplayName("V55 добавляет колонку devices.bound_iccid идемпотентно")
    void migrationAddsColumn() throws Exception {
        String sql;
        try (InputStream in = DeviceBoundIccidSchemaTest.class
                .getResourceAsStream("/db/migration/V55__device_bound_iccid.sql")) {
            assertNotNull(in, "миграция V55 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(sql.matches("(?s).*ALTER TABLE devices ADD COLUMN IF NOT EXISTS\\s+bound_iccid\\s+VARCHAR\\(64\\).*"),
                "ожидалась devices.bound_iccid VARCHAR(64) (ADD COLUMN IF NOT EXISTS)");
    }

    @Test
    @DisplayName("Поле Device.boundIccid имеет явный @Column из V55")
    void deviceColumn() throws Exception {
        Field field = Device.class.getDeclaredField("boundIccid");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Device.boundIccid должен быть явный @Column");
        assertTrue("bound_iccid".equals(column.name()),
                "ожидалось @Column(name = \"bound_iccid\")");
        assertTrue(column.length() == 64, "ожидалась length = 64");
    }
}
