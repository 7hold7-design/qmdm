package com.qmdm.model;

import jakarta.persistence.Column;
import jakarta.persistence.JoinColumn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Страж соответствия схемы пакетов приложений (V64) сущностям {@link AppBundle} и
 * {@link AppBundleItem}.
 *
 * <p><b>Зачем.</b> На проде Hibernate работает с {@code ddl-auto: validate} и сверяет и имя
 * колонки, и её тип. Ошибка тут стоит простоя боевого контура (инциденты V47/V48: «missing column»,
 * «found CHAR, expecting VARCHAR»), а локальной БД у проекта нет — тест читает SQL из classpath
 * и рефлексию по сущностям, БД не требуется.
 */
class AppBundlesSchemaTest {

    private static final String MIGRATION = "/db/migration/V64__app_bundles.sql";

    private static String migration() throws Exception {
        try (InputStream in = AppBundlesSchemaTest.class.getResourceAsStream(MIGRATION)) {
            assertNotNull(in, "миграция V64 должна лежать в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V64 создаёт две таблицы идемпотентно, с явными типами и защитой целостности")
    void migrationCreatesTablesIdempotently() throws Exception {
        String sql = migration();

        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS app_bundles"),
                "нужна таблица пакетов (создание идемпотентно)");
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS app_bundle_items"),
                "нужна таблица элементов пакета");

        assertTrue(sql.matches("(?s).*name\\s+VARCHAR\\(255\\)\\s+NOT NULL.*"),
                "имя пакета — VARCHAR(255) NOT NULL");
        assertTrue(sql.matches("(?s).*description\\s+VARCHAR\\(1000\\).*"),
                "описание — VARCHAR(1000)");
        assertTrue(sql.matches("(?s).*created_by\\s+VARCHAR\\(255\\).*"),
                "автор — VARCHAR(255)");
        assertTrue(sql.matches("(?s).*keycode\\s+INTEGER\\s+NOT NULL DEFAULT 0.*"),
                "keycode — INTEGER NOT NULL DEFAULT 0");

        assertTrue(sql.contains("ux_app_bundles_name"),
                "имя пакета уникально без учёта регистра (функциональный индекс)");
        assertTrue(sql.contains("ux_app_bundle_items_app"),
                "одно приложение входит в пакет не более одного раза");
        assertTrue(sql.contains("ix_app_bundle_items_bundle"),
                "нужен индекс по bundle_id (горячий путь чтения состава)");
        assertTrue(sql.contains("ON DELETE CASCADE"),
                "удаление пакета должно уносить его элементы");
    }

    @Test
    @DisplayName("Поля сущностей объявлены явными @Column/@JoinColumn с именами и длинами миграции")
    void entityColumnsMatchMigration() throws Exception {
        assertColumn(AppBundle.class, "id", "id", 255);
        assertColumn(AppBundle.class, "name", "name", 255);
        assertColumn(AppBundle.class, "description", "description", 1000);
        assertColumn(AppBundle.class, "createdBy", "created_by", 255);
        assertColumn(AppBundle.class, "createdAt", "created_at", null);
        assertColumn(AppBundle.class, "updatedAt", "updated_at", null);

        assertJoinColumn(AppBundleItem.class, "bundle", "bundle_id");
        assertJoinColumn(AppBundleItem.class, "application", "application_id");
        assertJoinColumn(AppBundleItem.class, "version", "version_id");
        assertColumn(AppBundleItem.class, "remove", "remove", null);
        assertColumn(AppBundleItem.class, "showIcon", "show_icon", null);
        assertColumn(AppBundleItem.class, "sortOrder", "sort_order", null);
        assertColumn(AppBundleItem.class, "keycode", "keycode", null);
        assertColumn(AppBundleItem.class, "hidden", "hidden", null);
        assertColumn(AppBundleItem.class, "iconText", "icon_text", 255);
        assertColumn(AppBundleItem.class, "iconUrl", "icon_url", 1024);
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

    private static void assertJoinColumn(Class<?> entity, String fieldName, String columnName)
            throws Exception {
        Field field = entity.getDeclaredField(fieldName);
        JoinColumn join = field.getAnnotation(JoinColumn.class);
        assertNotNull(join, "у " + entity.getSimpleName() + "." + fieldName + " должен быть @JoinColumn");
        assertEquals(columnName, join.name(),
                "ожидалось @JoinColumn(name = \"" + columnName + "\") у " + fieldName);
    }
}
