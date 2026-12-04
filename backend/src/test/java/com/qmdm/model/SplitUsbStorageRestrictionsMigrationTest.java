package com.qmdm.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Страж миграции «разделения блокировки USB диска» (V42).
 *
 * <p><b>Зачем этот тест.</b> Панельный тумблер {@code usb_storage} убран — USB-запрет теперь
 * задаётся ключами каталога ({@code no_usb_file_transfer} / {@code no_physical_media}). Конфигурации,
 * у которых USB был реально запрещён ({@code usb_storage = TRUE}), обязаны получить эти ключи в
 * {@code restrictions}, иначе защита молча пропала бы. Тест проверяет, что миграция присутствует и
 * делает это идемпотентно (повторный прогон безопасен). БД не требует.
 */
class SplitUsbStorageRestrictionsMigrationTest {

    @Test
    @DisplayName("V42 существует и переносит usb_storage в ключи restrictions идемпотентно")
    void migrationTransfersUsbStorage() throws Exception {
        String sql;
        try (InputStream in = SplitUsbStorageRestrictionsMigrationTest.class
                .getResourceAsStream("/db/migration/V42__split_usb_storage_restrictions.sql")) {
            assertNotNull(in, "миграция V42 должна быть в classpath");
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(sql.contains("UPDATE configurations"),
                "V42 должна переносить данные (UPDATE configurations)");
        assertTrue(sql.contains("no_usb_file_transfer"),
                "V42 ожидала ключ no_usb_file_transfer");
        assertTrue(sql.contains("no_physical_media"),
                "V42 ожидала ключ no_physical_media");
        assertTrue(sql.contains("usb_storage IS TRUE"),
                "миграция должна затрагивать только конфигурации с включённым USB-запретом");
        assertTrue(sql.contains("NOT LIKE '%no_usb_file_transfer%'")
                        && sql.contains("NOT LIKE '%no_physical_media%'"),
                "миграция должна быть идемпотентной (условия NOT LIKE перед добавлением ключа)");
    }
}
