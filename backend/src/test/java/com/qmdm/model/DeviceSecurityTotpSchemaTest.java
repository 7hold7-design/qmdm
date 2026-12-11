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
 * Страж колонки статуса TOTP устройства (миграция V49, `plan-device-totp-status.md` §R4).
 *
 * <p>Колонка добавляется на прод, где Hibernate работает с {@code ddl-auto: validate}: имя
 * выводится из имени поля, и «угадывание» уже роняло выкатку (V39 `mtuV4`, V47 `CHAR`). Поэтому:
 * <ol>
 *   <li>в миграции объявлена колонка {@code security_totp_enabled};</li>
 *   <li>у поля {@link Device#getSecurityTotpEnabled()} есть <b>явный</b> {@code @Column} с тем же именем;</li>
 *   <li>колонка nullable — {@code NULL} означает «устройство не сообщало», а не «выключено».</li>
 * </ol>
 */
class DeviceSecurityTotpSchemaTest {

    private static String migration() throws Exception {
        try (InputStream in = DeviceSecurityTotpSchemaTest.class
                .getResourceAsStream("/db/migration/V49__device_security_totp_enabled.sql")) {
            assertNotNull(in, "миграция V49 должна быть в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V49 объявляет devices.security_totp_enabled как NULLABLE (NULL = «не сообщалось»)")
    void migrationDeclaresNullableColumn() throws Exception {
        String sql = migration();
        assertTrue(sql.contains("ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_totp_enabled BOOLEAN"),
                "в V49 ожидалось аддитивное объявление security_totp_enabled BOOLEAN");
        assertTrue(sql.contains("COMMENT ON COLUMN devices.security_totp_enabled"),
                "поле обязано иметь комментарий: NULL — «устройство не сообщало»");
    }

    @Test
    @DisplayName("Device.securityTotpEnabled задан явным @Column(name = \"security_totp_enabled\")")
    void entityFieldHasExplicitColumn() throws Exception {
        Field field = Device.class.getDeclaredField("securityTotpEnabled");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Device.securityTotpEnabled должен быть явный @Column "
                + "(неявный вывод имён — источник дефекта «missing column» на проде)");
        assertTrue("security_totp_enabled".equals(column.name()),
                "имя колонки обязано совпадать с миграцией V49");
    }
}
