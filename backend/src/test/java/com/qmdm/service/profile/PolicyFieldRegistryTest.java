package com.qmdm.service.profile;

import com.qmdm.model.Configuration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Проверки <b>серверных</b> политик профиля (Phase 2): приоритет конфигурации при чтении,
 * границы значений, объединение с полями устройства в один каталог.
 */
class PolicyFieldRegistryTest {

    @Test
    @DisplayName("Ключи уникальны, не пересекаются с полями устройства и не опасны")
    void keysAreUniqueAndSeparateFromDeviceFields() {
        List<String> keys = PolicyFieldRegistry.keys();
        assertEquals(keys.size(), new HashSet<>(keys).size(), "ключи серверных политик уникальны");
        assertTrue(keys.contains("logRetentionDays"));
        assertTrue(keys.contains("complianceEnabled"));
        assertTrue(keys.contains("detailedInfoRetentionDays"));

        for (String key : keys) {
            assertFalse(ProfileFieldRegistry.keys().contains(key),
                    "ключ " + key + " не должен дублироваться в реестре полей устройства");
            assertFalse(PolicyFieldRegistry.find(key).orElseThrow().dangerous(),
                    "серверные политики не опасны: они не меняют устройство");
        }
        // Каталог видит и поля устройства, и серверные политики.
        assertTrue(ProfileFieldCatalog.find("logRetentionDays").isPresent());
        assertTrue(ProfileFieldCatalog.find("kioskScreenOn").isPresent());
    }

    @Test
    @DisplayName("Чтение из конфигурации: значения, пустые поля и отсутствие конфигурации")
    void readsValuesFromConfiguration() {
        Configuration config = new Configuration();
        config.setLogRetentionDays(7);
        config.setComplianceEnabled(true);
        config.setComplianceMinApiLevel(30);
        config.setComplianceRequireGps(true);

        assertEquals("7", PolicyFieldRegistry.read(config, "logRetentionDays"));
        assertEquals("true", PolicyFieldRegistry.read(config, "complianceEnabled"));
        assertEquals("30", PolicyFieldRegistry.read(config, "complianceMinApiLevel"));
        assertNull(PolicyFieldRegistry.read(config, "complianceMaxStaleHours"), "не задано — null");
        assertNull(PolicyFieldRegistry.read(null, "logRetentionDays"), "без конфигурации — null");
    }

    @Test
    @DisplayName("Проверка значений: типы, границы, неизвестный ключ")
    void validationRules() {
        assertNull(PolicyFieldRegistry.validate("logRetentionDays", "30"));
        assertNull(PolicyFieldRegistry.validate("logRetentionDays", "0"), "0 — «не удалять»");
        assertNotNull(PolicyFieldRegistry.validate("logRetentionDays", "4000"), "выше максимума");
        assertNotNull(PolicyFieldRegistry.validate("logRetentionDays", "-1"), "ниже минимума");
        assertNotNull(PolicyFieldRegistry.validate("complianceEnabled", "yes"));
        assertNotNull(PolicyFieldRegistry.validate("noSuchPolicy", "1"), "неизвестный ключ — отказ");
        assertNotNull(ProfileFieldRegistry.validate("logRetentionDays", "abc"),
                "нечисловое значение — отказ");
        assertEquals("true", PolicyFieldRegistry.normalize("complianceEnabled", " TRUE "),
                "значение нормализуется в нижний регистр");
    }
}
