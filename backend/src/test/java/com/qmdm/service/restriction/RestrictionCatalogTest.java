package com.qmdm.service.restriction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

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
        assertFalse(RestrictionCatalog.blocksUsbStorage("no_install_apps,no_camera"));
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
}
