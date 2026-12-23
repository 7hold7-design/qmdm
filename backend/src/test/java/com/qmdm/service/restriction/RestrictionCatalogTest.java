package com.qmdm.service.restriction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты каталога ограничений устройства ({@link RestrictionCatalog}).
 *
 * <p>Каталог — единственная защита от «сырого» CSV из панели: без него опечатка
 * ({@code no_config_wif}) или несуществующее имя молча попадали в конфигурацию, а на
 * устройстве ограничение не включалось ({@code 04-security-mdm.md} §2).
 */
class RestrictionCatalogTest {

    @Test
    @DisplayName("Каталог непустой, значения уникальны и в нижнем регистре")
    void catalogIsWellFormed() {
        List<RestrictionCatalog.Restriction> all = RestrictionCatalog.all();
        assertFalse(all.isEmpty(), "каталог не должен быть пустым");

        List<String> values = all.stream().map(RestrictionCatalog.Restriction::getValue).toList();
        assertEquals(values.size(), values.stream().distinct().count(), "значения должны быть уникальны");
        values.forEach(v -> {
            assertNotNull(v);
            assertEquals(v.toLowerCase(), v, "значение должно быть в нижнем регистре: " + v);
            assertFalse(v.isBlank());
            assertTrue(RestrictionCatalog.isValidKey(v), "значение должно быть корректным ключом: " + v);
        });
        all.forEach(r -> {
            assertNotNull(r.getLabel(), "у записи должна быть подпись: " + r.getValue());
            assertFalse(r.getLabel().isBlank(), "подпись не должна быть пустой: " + r.getValue());
            assertNotNull(r.getGroup(), "у записи должна быть группа: " + r.getValue());
            assertTrue(r.getMinApi() >= 18, "уровень API не может быть ниже 18: " + r.getValue());
        });
    }

    @Test
    @DisplayName("find: известное значение, регистр и пробелы не значимы; неизвестное => null")
    void findIsCaseInsensitive() {
        assertNotNull(RestrictionCatalog.find("no_config_wifi"));
        assertNotNull(RestrictionCatalog.find("  No_Config_Wifi  "));
        assertNotNull(RestrictionCatalog.find("no_install_apps"));
        assertNull(RestrictionCatalog.find("no_config_wif"));   // опечатка
        assertNull(RestrictionCatalog.find("totally_unknown"));
        assertNull(RestrictionCatalog.find(null));
        assertNull(RestrictionCatalog.find(""));
    }

    @Test
    @DisplayName("isKnown: отражает наличие в каталоге")
    void isKnownWorks() {
        assertTrue(RestrictionCatalog.isKnown("no_factory_reset"));
        assertFalse(RestrictionCatalog.isKnown("no_factory_resett"));
        assertFalse(RestrictionCatalog.isKnown(null));
    }

    @Test
    @DisplayName("Режим «самолёт» присутствует (no_airplane_mode, сеть, API 28)")
    void airplaneModePresent() {
        RestrictionCatalog.Restriction r = RestrictionCatalog.find("no_airplane_mode");
        assertNotNull(r, "no_airplane_mode должен быть в каталоге");
        assertEquals("no_airplane_mode", r.getValue());
        assertEquals(RestrictionCatalog.Group.NETWORK, r.getGroup());
        assertEquals(28, r.getMinApi());
    }

    @Test
    @DisplayName("normalize: обрезка, дедупликация, канонический регистр, порядок сохранён")
    void normalizeCanonicalizes() {
        assertEquals("no_config_wifi,no_install_apps",
                RestrictionCatalog.normalize(" no_config_wifi , no_install_apps "));
        // дубликат убирается, регистр приводится к каноническому
        assertEquals("no_config_wifi",
                RestrictionCatalog.normalize("no_config_wifi,No_Config_Wifi,NO_CONFIG_WIFI"));
    }

    @Test
    @DisplayName("normalize: известные + well-formed значения вне каталога сохраняются")
    void normalizeKeepsWellFormedUnknown() {
        // Значение вне каталога корректного формата сохраняется (режим «Дополнительно»).
        assertEquals("no_add_user,no_config_wif",
                RestrictionCatalog.normalize("no_add_user,no_config_wif"));
    }

    @Test
    @DisplayName("normalize: невалидный формат ключа отбрасывается")
    void normalizeDropsMalformed() {
        assertEquals("no_add_user",
                RestrictionCatalog.normalize("no_add_user,no-config-wifi,1bad"));
    }

    @Test
    @DisplayName("normalize: null/пусто/только невалидные => null (пустая строка не хранится)")
    void normalizeBlank() {
        assertNull(RestrictionCatalog.normalize(null));
        assertNull(RestrictionCatalog.normalize(""));
        assertNull(RestrictionCatalog.normalize("   "));
        assertNull(RestrictionCatalog.normalize(" , , "));
        assertNull(RestrictionCatalog.normalize("no-config-wifi,1bad"));
    }

    @Test
    @DisplayName("unknownValues: только well-formed значения вне каталога")
    void unknownValuesCounts() {
        assertEquals(0, RestrictionCatalog.unknownValues("no_config_wifi, disallow_camera_toggle").size());
        // «Легаси»-написание «вне каталога» не считается: нормализация приводит его к каноническому.
        assertEquals(0, RestrictionCatalog.unknownValues("no_config_wifi, no_camera").size());
        assertEquals(1, RestrictionCatalog.unknownValues("no_config_wifi, no_config_wif").size());
        assertEquals(0, RestrictionCatalog.unknownValues("no_config_wifi, 1bad").size());
        assertEquals(0, RestrictionCatalog.unknownValues(null).size());
        assertEquals(0, RestrictionCatalog.unknownValues("  , ").size());
    }

    @Test
    @DisplayName("rejectedValues: только невалидный формат")
    void rejectedValuesCounts() {
        assertEquals(0, RestrictionCatalog.rejectedValues("no_config_wifi, no_config_wif").size());
        assertEquals(2, RestrictionCatalog.rejectedValues("no_config_wifi, no-config, 1bad").size());
    }

    @Test
    @DisplayName("blocksUsbStorage: TRUE при любом из USB-ограничений, иначе FALSE")
    void blocksUsbStorageReflectsKeys() {
        assertTrue(RestrictionCatalog.blocksUsbStorage("no_usb_file_transfer"));
        assertTrue(RestrictionCatalog.blocksUsbStorage("no_physical_media"));
        assertTrue(RestrictionCatalog.blocksUsbStorage("no_install_apps,no_physical_media"));
        assertTrue(RestrictionCatalog.blocksUsbStorage("  No_Physical_Media  "));
        assertFalse(RestrictionCatalog.blocksUsbStorage("no_install_apps,disallow_camera_toggle"));
        assertFalse(RestrictionCatalog.blocksUsbStorage(null));
        assertFalse(RestrictionCatalog.blocksUsbStorage(""));
    }

    @Test
    @DisplayName("isValidKey: формат ключа ограничения")
    void validKeyFormat() {
        assertTrue(RestrictionCatalog.isValidKey("no_config_wifi"));
        assertTrue(RestrictionCatalog.isValidKey("some_future_key"));
        assertFalse(RestrictionCatalog.isValidKey("no-config"));
        assertFalse(RestrictionCatalog.isValidKey("1bad"));
        assertFalse(RestrictionCatalog.isValidKey("no.config"));
        assertFalse(RestrictionCatalog.isValidKey(""));
        assertFalse(RestrictionCatalog.isValidKey(null));
    }

    @Test
    @DisplayName("Канонические значения совпадают со строками платформы (регрессия дефекта 2026-12-19)")
    void canonicalValuesMatchPlatformConstants() {
        // Значения сверены с UserManager.DISALLOW_* (javap по android.jar API 29/31/33/36) и со
        // строками framework.jar/services.jar устройства RF8N90KMN9J — см.
        // memory-bank/plan-samsung-debloat.md §10.
        assertNotNull(RestrictionCatalog.find("disallow_config_private_dns"));
        assertEquals("disallow_config_private_dns",
                RestrictionCatalog.find("disallow_config_private_dns").getValue());
        assertEquals("no_control_apps", RestrictionCatalog.find("no_control_apps").getValue());
        assertEquals("disallow_camera_toggle",
                RestrictionCatalog.find("disallow_camera_toggle").getValue());
        // «Похожие» написания, которых платформа не знает, в каталоге отсутствуют.
        assertNull(RestrictionCatalog.find("no_config_private_dns"));
        assertNull(RestrictionCatalog.find("no_apps_control"));
        assertNull(RestrictionCatalog.find("no_camera"));
    }

    @Test
    @DisplayName("normalize: «легаси»-написания приводятся к каноническим значениям (дефект 2026-12-19)")
    void normalizeRepairsLegacyKeys() {
        assertEquals("disallow_config_private_dns,no_control_apps,disallow_camera_toggle",
                RestrictionCatalog.normalize("no_config_private_dns,no_apps_control,no_camera"));
        // Порядок сохраняется, «каноническое + легаси» не дублируются, регистр не значим.
        assertEquals("no_control_apps,no_config_wifi",
                RestrictionCatalog.normalize("no_apps_control,No_Control_Apps,no_config_wifi"));
    }

    @Test
    @DisplayName("legacyValues: только известные «легаси»-написания (для диагностического лога)")
    void legacyValuesCounts() {
        assertEquals(3,
                RestrictionCatalog.legacyValues("no_camera,no_apps_control,no_config_private_dns").size());
        assertEquals(0, RestrictionCatalog.legacyValues("disallow_camera_toggle,no_config_wifi").size());
        assertEquals(0, RestrictionCatalog.legacyValues(null).size());
        assertEquals(0, RestrictionCatalog.legacyValues("  ,  ").size());
    }

    @Test
    @DisplayName("Уровни API (minApi) совпадают с платформой — защита от значений «по памяти»")
    void levelsMatchPlatformMetadata() {
        // Источник — platforms/android-36/data/api-versions.xml (атрибут `since` у полей
        // android/os/UserManager). Проверено 2026-12-19: 13 из 27 прежних уровней были завышены
        // (панель показывала администратору неверное «Android N+»), поэтому значения зафиксированы
        // тестом — при добавлении записи уровень берётся из первоисточника, а не «по памяти».
        Map<String, Integer> expected = Map.ofEntries(
                Map.entry("no_config_wifi", 18),
                Map.entry("no_config_mobile_networks", 21),
                Map.entry("no_config_vpn", 21),
                Map.entry("no_bluetooth", 26),
                Map.entry("no_data_roaming", 24),
                Map.entry("no_airplane_mode", 28),
                Map.entry("no_install_apps", 18),
                Map.entry("no_uninstall_apps", 18),
                Map.entry("no_install_unknown_sources", 18),
                Map.entry("no_usb_file_transfer", 18),
                Map.entry("no_debugging_features", 21),
                Map.entry("no_create_windows", 21),
                Map.entry("no_factory_reset", 21),
                Map.entry("no_network_reset", 23),
                Map.entry("no_safe_boot", 23),
                Map.entry("no_add_managed_profile", 26),
                Map.entry("no_remove_managed_profile", 26),
                Map.entry("no_config_location", 28),
                Map.entry("no_set_wallpaper", 24),
                Map.entry("no_user_switch", 28),
                Map.entry("no_autofill", 26),
                Map.entry("no_bluetooth_sharing", 26),
                Map.entry("no_outgoing_beam", 22),
                Map.entry("no_config_cell_broadcasts", 21),
                Map.entry("disallow_config_private_dns", 29),
                Map.entry("no_control_apps", 21),
                Map.entry("disallow_camera_toggle", 31),
                Map.entry("disallow_microphone_toggle", 31),
                Map.entry("no_unmute_microphone", 21),
                Map.entry("no_change_wifi_state", 33),
                Map.entry("no_add_wifi_config", 33),
                Map.entry("no_wifi_direct", 33),
                Map.entry("no_wifi_tethering", 33),
                Map.entry("no_config_default_apps", 34),
                Map.entry("no_cellular_2g", 34));
        expected.forEach((key, level) -> {
            RestrictionCatalog.Restriction r = RestrictionCatalog.find(key);
            assertNotNull(r, key + " должен быть в каталоге");
            assertEquals(level, r.getMinApi(),
                    key + ": уровень должен совпадать с api-versions.xml (Android " + level + "+)");
        });
    }

    @Test
    @DisplayName("Ключи, управляемые отдельными методами клиента, в каталоге отсутствуют")
    void keysOwnedByDedicatedClientMethodsAreExcluded() {
        // Яркость, тайм-аут экрана и громкость применяются клиентом своими методами
        // (Utils + setScreenTimeoutPolicy). Если бы эти же ключи пришли из конфигурации,
        // RestrictionPolicy снимал бы ограничение, установленное политикой (и наоборот) —
        // состояния «мигали» бы при каждой синхронизации.
        assertNull(RestrictionCatalog.find("no_config_brightness"));
        assertNull(RestrictionCatalog.find("no_config_screen_timeout"));
        assertNull(RestrictionCatalog.find("no_adjust_volume"));
    }

    @Test
    @DisplayName("Расширение каталога покрывает все группы (2026-12-19)")
    void catalogCoversAllGroups() {
        List<RestrictionCatalog.Restriction> all = RestrictionCatalog.all();
        assertTrue(all.size() >= 45, "каталог должен покрывать десятки ограничений, сейчас " + all.size());
        for (RestrictionCatalog.Group group : RestrictionCatalog.Group.values()) {
            assertTrue(all.stream().anyMatch(r -> r.getGroup() == group),
                    "в каждой группе должна быть хотя бы одна запись: " + group);
        }
        List<String> values = all.stream().map(RestrictionCatalog.Restriction::getValue).toList();
        // Представители добавленных записей — по одной из каждой группы.
        assertTrue(values.contains("no_config_cell_broadcasts") || values.contains("no_wifi_direct"));
        assertTrue(values.contains("no_config_default_apps"));
        assertTrue(values.contains("no_remove_user"));
        assertTrue(values.contains("no_config_date_time"));
        assertTrue(values.contains("disallow_microphone_toggle"));
    }
}
