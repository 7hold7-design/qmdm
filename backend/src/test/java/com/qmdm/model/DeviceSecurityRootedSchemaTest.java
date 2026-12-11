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
 * Страж соответствия миграции V45 (детект root) и сущности {@link Device}.
 *
 * <p><b>Зачем.</b> На проде Hibernate работает с {@code ddl-auto: validate}: расхождение
 * имени колонки с миграцией роняет старт приложения
 * ({@code Schema-validation: missing column}). Тест БД не требует (эталон —
 * {@code ConfigurationBluetoothAllowlistSchemaTest}).
 */
class DeviceSecurityRootedSchemaTest {

    private String migrationSql(String resource) throws Exception {
        try (InputStream in = DeviceSecurityRootedSchemaTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, "миграция должна быть в classpath: " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V45 добавляет security_rooted идемпотентно")
    void migrationAddsColumn() throws Exception {
        String sql = migrationSql("/db/migration/V45__device_security_rooted.sql");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+security_rooted\\s+BOOLEAN.*"),
                "ожидалась devices.security_rooted BOOLEAN (ADD COLUMN IF NOT EXISTS)");
    }

    @Test
    @DisplayName("Поле Device.securityRooted имеет явный @Column")
    void deviceColumn() throws Exception {
        Field field = Device.class.getDeclaredField("securityRooted");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Device.securityRooted должен быть явный @Column");
        assertTrue("security_rooted".equals(column.name()),
                "ожидалось @Column(name = \"security_rooted\")");
    }
}
