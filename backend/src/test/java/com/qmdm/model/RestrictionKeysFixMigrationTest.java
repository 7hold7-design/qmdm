package com.qmdm.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Страж миграции «приведение ключей ограничений к строкам платформы» (V58).
 *
 * <p><b>Зачем этот тест.</b> Каталог ограничений ({@code RestrictionCatalog}) хранит строковые имена
 * {@code UserManager.DISALLOW_*}. Три значения были написаны «по памяти» и на устройстве
 * <b>не действовали</b> (дефект 2026-12-19; разбор — {@code memory-bank/plan-samsung-debloat.md} §10):
 * панель показывала галочку, а ограничение не включалось. Уже сохранённые конфигурации и
 * переопределения профилей обязаны получить канонические значения — иначе дефект остался бы у
 * существующих данных. Тест проверяет, что миграция присутствует, покрывает оба хранилища и
 * идемпотентна. БД не требует.
 */
class RestrictionKeysFixMigrationTest {

    private static String sql() throws Exception {
        try (InputStream in = RestrictionKeysFixMigrationTest.class
                .getResourceAsStream("/db/migration/V58__fix_user_restriction_keys.sql")) {
            assertNotNull(in, "миграция V58 должна быть в classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("V58 заменяет все три дефектных ключа в обоих хранилищах")
    void migrationReplacesLegacyKeys() throws Exception {
        String sql = sql();
        assertTrue(sql.contains("UPDATE configurations"),
                "V58 должна править configurations.restrictions");
        assertTrue(sql.contains("UPDATE device_profile_settings"),
                "V58 должна править переопределение restrictions в профилях устройств");

        for (String legacy : new String[]{"no_config_private_dns", "no_apps_control", "no_camera"}) {
            assertTrue(sql.contains(legacy), "V58 ожидала старое значение " + legacy);
        }
        for (String canonical : new String[]{"disallow_config_private_dns", "no_control_apps",
                "disallow_camera_toggle"}) {
            assertTrue(sql.contains(canonical), "V58 ожидала каноническое значение " + canonical);
        }
    }

    @Test
    @DisplayName("V58 идемпотентна: затрагивает только строки со старыми токенами")
    void migrationIsIdempotent() throws Exception {
        String sql = sql();
        assertTrue(sql.contains("restrictions LIKE '%no_config_private_dns%'")
                        && sql.contains("restrictions LIKE '%no_apps_control%'")
                        && sql.contains("restrictions LIKE '%no_camera%'"),
                "V58 должна ограничивать выборку строками со старыми токенами (повторный прогон — no-op)");
        assertTrue(sql.contains("field_key = 'restrictions'"),
                "V58 должна править только настройку restrictions у профилей");
    }
}