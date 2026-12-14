package com.qmdm.service.profile;

import com.qmdm.dto.hmdm.ServerConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Проверки белого списка полей профиля.
 *
 * <p><b>Что здесь важнее всего.</b> Тест «опасных полей нет» — это не формальность: он
 * охраняет решение владельца «в Phase 1 профиль не может менять сервер, VPN, restrictions
 * и вызывать необратимые операции». Как только кто-то добавит такое поле в реестр,
 * тест упадёт и заставит реализовать Phase 2 (ADMIN + подтверждение + только уровень устройства).
 */
class ProfileFieldRegistryTest {

    /** Поля, которые в Phase 1 запрещены: меняют контур/безопасность или необратимы. */
    private static final List<String> PHASE2_FIELDS = List.of(
            "newServerUrl", "factoryReset", "reboot", "lock", "lockMessage", "passwordReset",
            "restrictions", "usbStorage", "vpnEnabled", "vpnPackage", "vpnAlwaysOn", "vpnLockdown",
            "requireEncryption", "passwordMinLength", "passwordExpirationDays", "keyguardTimeoutSecs",
            "passwordMode", "adminTotpAllowed", "disableScreenshots", "permissive",
            "apnOverrideEnabled", "pushOptions", "keepaliveTime", "appPermissions",
            "bluetoothAllowedDevices", "bluetoothEnforceAllowlist", "allowedClasses", "orientation");

    /** Примеры значений для полей с шаблоном (остальные собираются автоматически). */
    private static final Map<String, String> SAMPLES = Map.of(
            "mainApp", "kz.qurity.shumomer",
            "backgroundColor", "#1E88E5",
            "textColor", "#FFFFFF",
            "systemUpdateFrom", "02:00",
            "systemUpdateTo", "05:00",
            "appUpdateFrom", "01:00",
            "appUpdateTo", "06:00",
            "timeZone", "Asia/Almaty");

    @Test
    @DisplayName("Phase 1: ключи уникальны, опасных полей нет, нет dangerous-полей")
    void phase1SetIsSafe() {
        List<String> keys = ProfileFieldRegistry.keys();
        assertEquals(keys.size(), new HashSet<>(keys).size(), "ключи полей должны быть уникальны");
        assertTrue(keys.size() >= 40, "ожидается полный набор device-facing полей, а не заглушка");
        assertTrue(keys.contains("kioskScreenOn"), "поле kioskScreenOn обязано быть в реестре");

        for (String forbidden : PHASE2_FIELDS) {
            assertFalse(keys.contains(forbidden),
                    "поле " + forbidden + " нельзя переопределять профилем в Phase 1");
        }
        assertTrue(ProfileFieldRegistry.allFields().stream().noneMatch(field -> field.dangerous()),
                "в Phase 1 не должно быть полей с флагом dangerous");
    }

    @Test
    @DisplayName("Каждое поле читается и пишется в ServerConfig (round-trip, иначе настройка не уедет)")
    void everyFieldRoundTrips() {
        for (ProfileFieldRegistry.Field field : ProfileFieldRegistry.allFields()) {
            ServerConfig target = new ServerConfig();
            String sample = sampleValue(field);
            assertNull(ProfileFieldRegistry.validate(field.key(), sample),
                    "пример значения должен проходить проверку: " + field.key());
            ProfileFieldRegistry.apply(target, field.key(), sample);
            assertEquals(ProfileFieldRegistry.normalize(field.key(), sample), field.read(target),
                    "значение должно читаться обратно: " + field.key());
            assertEquals(ProfileFieldRegistry.normalize(field.key(), sample),
                    ProfileFieldRegistry.currentValue(target, field.key()),
                    "currentValue должен возвращать то же значение: " + field.key());
        }
    }

    @Test
    @DisplayName("Проверка значений: типы, границы, шаблоны, URL, управляющие символы")
    void validationRules() {
        assertNotNull(ProfileFieldRegistry.validate("noSuchField", "1"), "неизвестное поле — отказ");

        assertNull(ProfileFieldRegistry.validate("kioskMode", "TRUE"), "регистр true/false допустим");
        assertNotNull(ProfileFieldRegistry.validate("kioskMode", "yes"));

        assertNull(ProfileFieldRegistry.validate("locationIntervalSec", "60"));
        assertNotNull(ProfileFieldRegistry.validate("locationIntervalSec", "4"), "меньше минимума");
        assertNotNull(ProfileFieldRegistry.validate("locationIntervalSec", "601"), "больше максимума");
        assertNotNull(ProfileFieldRegistry.validate("locationIntervalSec", "шестьдесят"));
        assertNotNull(ProfileFieldRegistry.validate("locationIntervalSec", "99999999999"));

        assertNull(ProfileFieldRegistry.validate("wallpaperChangeMode", "BOTH"));
        assertNotNull(ProfileFieldRegistry.validate("wallpaperChangeMode", "SOMETIMES"));

        assertNotNull(ProfileFieldRegistry.validate("backgroundImageUrl", "javascript:alert(1)"),
                "javascript: недопустим (04-security-mdm.md §2)");
        assertNotNull(ProfileFieldRegistry.validate("backgroundImageUrl", "ftp://host/icon.png"));
        assertNull(ProfileFieldRegistry.validate("backgroundImageUrl", "https://host/icon.png"));

        assertNotNull(ProfileFieldRegistry.validate("mainApp", "Shumomer"), "нужен packageId");
        assertNotNull(ProfileFieldRegistry.validate("backgroundColor", "red"), "нужен HEX-цвет");

        assertNotNull(ProfileFieldRegistry.validate("custom1", "x".repeat(256)), "превышена длина");
        assertNotNull(ProfileFieldRegistry.validate("custom1", "строка\u0007с\u0000символом"),
                "управляющие символы недопустимы");

        assertNull(ProfileFieldRegistry.validate("kioskMode", "   "),
                "пустое значение = снятие переопределения, а не ошибка");
    }

    @Test
    @DisplayName("Нормализация: true/false в нижний регистр, значение из списка — в каноническую форму")
    void normalization() {
        assertEquals("true", ProfileFieldRegistry.normalize("kioskMode", " TRUE "));
        assertEquals("deviceId", ProfileFieldRegistry.normalize("title", "DEVICEID"));
        assertEquals("BOTH", ProfileFieldRegistry.normalize("wallpaperChangeMode", "both"));
        assertEquals("60", ProfileFieldRegistry.normalize("locationIntervalSec", " 60 "));
        assertNull(ProfileFieldRegistry.normalize("kioskMode", null));
    }

    @Test
    @DisplayName("Ключ ищется без учёта регистра; применение неизвестного ключа ничего не меняет")
    void lookupIsCaseInsensitiveAndUnknownKeyIsHarmless() {
        assertTrue(ProfileFieldRegistry.find("KioskScreenOn").isPresent());
        ServerConfig target = new ServerConfig();
        ProfileFieldRegistry.apply(target, "NO_SUCH_FIELD", "1");
        assertNull(target.getKioskScreenOn());
    }

    /** Значение-пример для поля: пригодное по типу и по шаблону. */
    private static String sampleValue(ProfileFieldRegistry.Field field) {
        String sample = SAMPLES.get(field.key());
        if (sample != null) {
            return sample;
        }
        return switch (field.type()) {
            case BOOL -> "true";
            case INT -> field.min() != null ? String.valueOf(field.min()) : "1";
            case ENUM -> field.allowed().isEmpty() ? "none" : field.allowed().get(0);
            case STRING -> field.url() ? "https://qmdm.example.kz/files/icon.png" : "Значение профиля";
        };
    }
}
