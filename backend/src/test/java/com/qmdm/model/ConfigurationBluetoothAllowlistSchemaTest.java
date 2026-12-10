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
 * Страж соответствия миграции V43 (Bluetooth allowlist) и сущностей.
 *
 * <p><b>Зачем.</b> На проде Hibernate работает с {@code ddl-auto: validate}: имя колонки
 * выводится из имени поля, и расхождение с миграцией роняет старт
 * ({@code Schema-validation: missing column}). Тест БД не требует (эталон —
 * {@code ConfigurationApnSchemaTest}). Проверяются и имена, отдаваемые устройству.
 */
class ConfigurationBluetoothAllowlistSchemaTest {

    private String migrationSql(String resource) throws Exception {
        try (InputStream in = ConfigurationBluetoothAllowlistSchemaTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, "миграция должна быть в classpath: " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V43 добавляет колонки allowlist идемпотентно")
    void migrationAddsColumns() throws Exception {
        String sql = migrationSql("/db/migration/V43__bluetooth_allowlist.sql");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+bluetooth_allowed_devices\\s+TEXT.*"),
                "ожидалась bluetooth_allowed_devices TEXT (ADD COLUMN IF NOT EXISTS)");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+bluetooth_enforce_allowlist\\s+BOOLEAN.*"),
                "ожидалась bluetooth_enforce_allowlist BOOLEAN (ADD COLUMN IF NOT EXISTS)");
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+security_bonded_bluetooth\\s+TEXT.*"),
                "ожидалась devices.security_bonded_bluetooth TEXT (Фаза 2)");
    }

    @Test
    @DisplayName("Поля Configuration имеют явные @Column из V43")
    void configurationColumns() throws Exception {
        assertColumn("bluetoothAllowedDevices", "bluetooth_allowed_devices");
        assertColumn("bluetoothEnforceAllowlist", "bluetooth_enforce_allowlist");
    }

    @Test
    @DisplayName("Поле Device.securityBondedBluetooth имеет явный @Column")
    void deviceColumn() throws Exception {
        Field field = Device.class.getDeclaredField("securityBondedBluetooth");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Device.securityBondedBluetooth должен быть явный @Column");
        assertTrue("security_bonded_bluetooth".equals(column.name()),
                "ожидалось @Column(name = \"security_bonded_bluetooth\")");
    }

    private void assertColumn(String fieldName, String columnName) throws Exception {
        Field field = Configuration.class.getDeclaredField(fieldName);
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Configuration." + fieldName + " должен быть явный @Column");
        assertTrue(columnName.equals(column.name()),
                "ожидалось @Column(name = \"" + columnName + "\")");
    }
}
