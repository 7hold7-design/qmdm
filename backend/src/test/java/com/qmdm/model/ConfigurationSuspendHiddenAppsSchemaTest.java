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
 * Страж соответствия флага «отключать скрытые приложения» (V59) и сущности {@link Configuration}.
 *
 * <p><b>Зачем этот тест.</b> На проде Hibernate работает с {@code ddl-auto: validate} и сверяет
 * <b>имя и тип</b> колонки: без явного {@code @Column(name = "suspend_hidden_apps")} и совпадающего
 * типа старт приложения упал бы (инциденты V47/V48: «wrong column type … bpchar»). Локальной БД у
 * проекта нет, поэтому проверка идёт без неё: SQL читается из classpath, сущность — рефлексией.
 */
class ConfigurationSuspendHiddenAppsSchemaTest {

    private static final String MIGRATION =
            "/db/migration/V59__configuration_suspend_hidden_apps.sql";

    private static String migration() throws Exception {
        try (InputStream in =
                     ConfigurationSuspendHiddenAppsSchemaTest.class.getResourceAsStream(MIGRATION)) {
            assertNotNull(in, "миграция V59 должна лежать в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V59 добавляет колонку suspend_hidden_apps идемпотентно и с явным типом")
    void migrationAddsColumn() throws Exception {
        String sql = migration();
        assertTrue(sql.matches("(?s).*ADD COLUMN IF NOT EXISTS\\s+suspend_hidden_apps\\s+BOOLEAN.*"),
                "ожидалась идемпотентная колонка suspend_hidden_apps BOOLEAN");
        assertTrue(sql.contains("ALTER TABLE configurations"),
                "миграция должна менять таблицу configurations");
    }

    @Test
    @DisplayName("Поле сущности объявлено явным @Column с тем же именем")
    void entityFieldHasExplicitColumn() throws Exception {
        Field field = Configuration.class.getDeclaredField("suspendHiddenApps");
        Column column = field.getAnnotation(Column.class);
        assertNotNull(column, "у Configuration.suspendHiddenApps должен быть явный @Column");
        assertEquals("suspend_hidden_apps", column.name(),
                "ожидалось @Column(name = \"suspend_hidden_apps\")");
    }
}
