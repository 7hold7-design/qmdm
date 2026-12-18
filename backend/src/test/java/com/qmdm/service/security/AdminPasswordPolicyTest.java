package com.qmdm.service.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Паритет и граничные случаи производного пароля администратора клиента (D20).
 *
 * <p>Векторы совпадают с клиентским {@code kz.qurity.mdm.launcher.helper.AdminPasswordManagerTest}
 * — это защита от расхождения алгоритма «клиент ↔ панель»: если сервер и устройство считают
 * по-разному, администратор увидит в карточке пароль, которым на устройство не войти.
 */
class AdminPasswordPolicyTest {

    @Test
    @DisplayName("Документированный вектор тестового устройства: RF8N90KMN9J → 597853")
    void derivesDocumentedVectorForPilotSerial() {
        // Цифр в serial всего четыре («8909»), поэтому работает ветка добивки цифрами SHA-256.
        assertEquals("597853", AdminPasswordPolicy.deriveDefault("RF8N90KMN9J"));
    }

    @Test
    @DisplayName("Паритет с клиентским тестом: IMEI-123456789012 → 789012")
    void derivesVectorFromAndroidClientTest() {
        assertEquals("789012", AdminPasswordPolicy.deriveDefault("IMEI-123456789012"));
    }

    @Test
    @DisplayName("Если цифр достаточно — берутся последние шесть")
    void usesLastSixDigitsWhenEnough() {
        assertEquals("654321", AdminPasswordPolicy.deriveDefault("123654321"));
    }

    @Test
    @DisplayName("Всегда шесть цифр и детерминированность (в т.ч. без цифр вовсе)")
    void alwaysSixDigitsAndDeterministic() {
        String a = AdminPasswordPolicy.deriveDefault("no-digits-here");
        String b = AdminPasswordPolicy.deriveDefault("no-digits-here");
        assertEquals(6, a.length());
        assertTrue(a.matches("\\d{6}"));
        assertEquals(a, b);
    }

    @Test
    @DisplayName("null и пустая строка не ломают расчёт")
    void handlesNullAndEmpty() {
        assertEquals(6, AdminPasswordPolicy.deriveDefault(null).length());
        assertEquals(6, AdminPasswordPolicy.deriveDefault("").length());
        assertTrue(AdminPasswordPolicy.deriveDefault(null).matches("\\d{6}"));
    }

    @Test
    @DisplayName("Порядок identity: serial → IMEI → deviceId")
    void identityOrderIsSerialThenImeiThenDeviceId() {
        AdminPasswordPolicy.Identity id =
                AdminPasswordPolicy.resolveIdentity("SER1", "IMEI1", "DEV1");
        assertEquals(AdminPasswordPolicy.IdentitySource.SERIAL, id.source);
        assertEquals("SER1", id.value);

        id = AdminPasswordPolicy.resolveIdentity(null, "IMEI1", "DEV1");
        assertEquals(AdminPasswordPolicy.IdentitySource.IMEI, id.source);
        assertEquals("IMEI1", id.value);

        id = AdminPasswordPolicy.resolveIdentity(null, null, "DEV1");
        assertEquals(AdminPasswordPolicy.IdentitySource.DEVICE_ID, id.source);
        assertEquals("DEV1", id.value);
    }

    @Test
    @DisplayName("serial = \"unknown\" пропускается (как на клиенте)")
    void unknownSerialIsSkipped() {
        AdminPasswordPolicy.Identity id =
                AdminPasswordPolicy.resolveIdentity("unknown", "IMEI1", "DEV1");
        assertEquals(AdminPasswordPolicy.IdentitySource.IMEI, id.source);
        assertEquals("IMEI1", id.value);
    }

    @Test
    @DisplayName("Нет пригодных источников ⇒ источник NONE и значения нет")
    void noIdentityWhenNothingUsable() {
        AdminPasswordPolicy.Identity id =
                AdminPasswordPolicy.resolveIdentity(null, "   ", "unknown");
        assertEquals(AdminPasswordPolicy.IdentitySource.NONE, id.source);
        assertNull(id.value);
        assertFalse(id.isPresent());
    }

    @Test
    @DisplayName("firstUsable: приоритет у значения, сообщённого устройством")
    void firstUsablePrefersReportedValue() {
        assertEquals("SER-REPORTED", AdminPasswordPolicy.firstUsable("SER-REPORTED", "SER-PROP"));
        assertEquals("SER-PROP", AdminPasswordPolicy.firstUsable(null, "SER-PROP"));
        assertEquals("SER-PROP", AdminPasswordPolicy.firstUsable("unknown", "SER-PROP"));
        assertNull(AdminPasswordPolicy.firstUsable("unknown", ""));
    }
}
