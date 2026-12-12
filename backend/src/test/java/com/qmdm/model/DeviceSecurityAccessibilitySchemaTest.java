package com.qmdm.model;

import jakarta.persistence.Column;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Страж схемы для P3 ({@code plan-monitoring-inactive.md}, миграция V50).
 *
 * <p>Причина существования теста — инцидент выкатки: {@code ddl-auto: validate} проверяет имена
 * и типы колонок <b>на живом запуске</b>, а локальной БД у проекта нет. Имя колонки Hibernate
 * выводит из имени поля, и «угадывание» уже роняло прод (V39 {@code mtuV4}, V47 {@code CHAR}).
 * Поэтому проверяем явно:
 * <ol>
 *   <li>в миграции объявлены колонки {@code security_accessibility_enabled} и
 *       {@code security_accessibility_can_enable};</li>
 *   <li>у полей {@link Device#getSecurityAccessibilityEnabled()} и
 *       {@link Device#getSecurityAccessibilityCanEnable()} есть <b>явные</b> {@code @Column} с теми же именами;</li>
 *   <li>колонки nullable — {@code NULL} означает «устройство не сообщало», а не «выключено».</li>
 * </ol>
 */
class DeviceSecurityAccessibilitySchemaTest {

    private static String migration() throws Exception {
        try (InputStream in = DeviceSecurityAccessibilitySchemaTest.class
                .getResourceAsStream("/db/migration/V50__device_security_accessibility.sql")) {
            assertNotNull(in, "миграция V50 должна быть в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V50 объявляет devices.security_accessibility_* как NULLABLE (NULL = «не сообщалось»)")
    void migrationDeclaresNullableColumns() throws Exception {
        String sql = migration();
        assertTrue(sql.contains("ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_accessibility_enabled"),
                "в V50 ожидалось аддитивное объявление security_accessibility_enabled");
        assertTrue(sql.contains("ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_accessibility_can_enable"),
                "в V50 ожидалось аддитивное объявление security_accessibility_can_enable");
        assertTrue(sql.contains("COMMENT ON COLUMN devices.security_accessibility_enabled"),
                "поле обязано иметь комментарий: NULL — «устройство не сообщало»");
        assertTrue(sql.contains("COMMENT ON COLUMN devices.security_accessibility_can_enable"),
                "поле обязано иметь комментарий: false — «включить нельзя»");
        // Проверяем отсутствие DEFAULT именно в SQL-инструкциях: комментарии (`--`) слова не меняют,
        // а проверка «по всему файлу» даёт ложное срабатывание на самом объяснении этого правила.
        String statements = sql.replaceAll("(?m)^\\s*--.*$", "");
        assertFalse(statements.toUpperCase().contains("DEFAULT"),
                "DEFAULT недопустим: NULL должен оставаться «нет данных» (иначе ложные нарушения на парке)");
    }

    @Test
    @DisplayName("Device.securityAccessibilityEnabled задан явным @Column(name = \"security_accessibility_enabled\")")
    void entityFieldHasExplicitColumn() throws Exception {
        Field field = Device.class.getDeclaredField("securityAccessibilityEnabled");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Device.securityAccessibilityEnabled должен быть явный @Column "
                + "(неявный вывод имён — источник дефекта «missing column» на проде)");
        assertTrue("security_accessibility_enabled".equals(column.name()),
                "имя колонки обязано совпадать с миграцией V50");
    }

    @Test
    @DisplayName("Device.securityAccessibilityCanEnable задан явным @Column(name = \"security_accessibility_can_enable\")")
    void entityFieldCanEnableHasExplicitColumn() throws Exception {
        Field field = Device.class.getDeclaredField("securityAccessibilityCanEnable");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Device.securityAccessibilityCanEnable должен быть явный @Column");
        assertTrue("security_accessibility_can_enable".equals(column.name()),
                "имя колонки обязано совпадать с миграцией V50");
    }
}
