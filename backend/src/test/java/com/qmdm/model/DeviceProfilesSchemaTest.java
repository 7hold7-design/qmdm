package com.qmdm.model;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Страж соответствия схемы профилей (V52) сущностям {@link DeviceProfile},
 * {@link DeviceProfileSetting}, {@link DeviceProfileAssignment}.
 *
 * <p><b>Зачем.</b> На проде Hibernate работает с {@code ddl-auto: validate} и сверяет и имя
 * колонки, и её тип. Ошибка тут стоит простоя боевого контура (инциденты V47/V48: «missing column»,
 * «found CHAR, expecting VARCHAR»), а локальной БД у проекта нет — тест читает SQL из classpath
 * и рефлексию по сущностям, БД не требуется.
 */
class DeviceProfilesSchemaTest {

    private static final String MIGRATION = "/db/migration/V52__device_profiles.sql";

    private static String migration() throws Exception {
        try (InputStream in = DeviceProfilesSchemaTest.class.getResourceAsStream(MIGRATION)) {
            assertNotNull(in, "миграция V52 должна лежать в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V52 создаёт три таблицы идемпотентно, с явными типами и защитой целостности")
    void migrationCreatesTablesIdempotently() throws Exception {
        String sql = migration();

        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS device_profiles"),
                "нужна таблица профилей (создание идемпотентно)");
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS device_profile_settings"),
                "нужна таблица значений профиля");
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS device_profile_assignments"),
                "нужна таблица назначений профилей");

        assertTrue(sql.matches("(?s).*name\\s+VARCHAR\\(255\\)\\s+NOT NULL.*"),
                "имя профиля — VARCHAR(255) NOT NULL");
        assertTrue(sql.matches("(?s).*field_key\\s+VARCHAR\\(64\\)\\s+NOT NULL.*"),
                "ключ поля — VARCHAR(64) NOT NULL");
        assertTrue(sql.matches("(?s).*value\\s+VARCHAR\\(4096\\).*"),
                "значение — VARCHAR(4096) (TEXT дал бы расхождение типа с validate)");
        assertTrue(sql.matches("(?s).*scope\\s+VARCHAR\\(16\\)\\s+NOT NULL.*"),
                "уровень назначения — VARCHAR(16) NOT NULL");
        assertTrue(sql.contains("CHECK (scope IN ('GROUP', 'DEVICE'))"),
                "уровень ограничен двумя значениями");
        assertTrue(sql.contains("ux_device_profile_settings_field"),
                "уникальность (profile_id, field_key) обязательна: иначе два значения одного поля");
        assertTrue(sql.contains("ix_device_profile_assignments_target"),
                "нужен индекс поиска применимых профилей (горячий путь сборки конфигурации)");
        assertTrue(sql.contains("ON DELETE CASCADE"),
                "удаление профиля должно уносить его значения и назначения");
    }

    @Test
    @DisplayName("Поля сущностей объявлены явными @Column с именами и длинами миграции")
    void entityColumnsMatchMigration() throws Exception {
        assertColumn(DeviceProfile.class, "name", "name", 255);
        assertColumn(DeviceProfile.class, "description", "description", 1000);
        assertColumn(DeviceProfile.class, "enabled", "enabled", null);
        assertColumn(DeviceProfile.class, "createdBy", "created_by", 255);
        assertColumn(DeviceProfile.class, "createdAt", "created_at", null);

        assertColumn(DeviceProfileSetting.class, "profileId", "profile_id", 255);
        assertColumn(DeviceProfileSetting.class, "fieldKey", "field_key", 64);
        assertColumn(DeviceProfileSetting.class, "value", "value", 4096);

        assertColumn(DeviceProfileAssignment.class, "profileId", "profile_id", 255);
        assertColumn(DeviceProfileAssignment.class, "scope", "scope", 16);
        assertColumn(DeviceProfileAssignment.class, "targetId", "target_id", 255);
        assertColumn(DeviceProfileAssignment.class, "priority", "priority", null);
    }

    @Test
    @DisplayName("Уровень назначения хранится строкой (GROUP/DEVICE), а не ordinal")
    void assignmentScopeIsStoredAsString() throws Exception {
        Field field = DeviceProfileAssignment.class.getDeclaredField("scope");
        Enumerated enumerated = field.getAnnotation(Enumerated.class);
        assertNotNull(enumerated, "@Enumerated обязателен для scope");
        assertEquals(EnumType.STRING, enumerated.value(),
                "ordinal сломался бы при добавлении значения в enum");
        assertEquals(16, field.getAnnotation(Column.class).length());
    }

    private static void assertColumn(Class<?> entity, String fieldName, String columnName, Integer length)
            throws Exception {
        Field field = entity.getDeclaredField(fieldName);
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у " + entity.getSimpleName() + "." + fieldName + " должен быть явный @Column");
        assertEquals(columnName, column.name(),
                "ожидалось @Column(name = \"" + columnName + "\") у " + fieldName);
        if (length != null) {
            assertEquals(length.intValue(), column.length(),
                    "длина строки должна совпадать с миграцией (иначе validate уронит старт)");
        }
    }
}
