package com.qmdm.service.profile;

import com.qmdm.model.Configuration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Проверки эффективных <b>серверных</b> значений (Phase 2): база из конфигурации, перекрытие
 * профилем, производные и «безопасные дефолты».
 */
class ServerPolicyViewTest {

    private static Configuration config() {
        Configuration config = new Configuration();
        config.setComplianceEnabled(true);
        config.setComplianceRequireGps(true);
        config.setBlockUnlistedApps(false);
        config.setVpnEnabled(true);
        config.setVpnAlwaysOn(true);
        config.setRestrictions("no_config_wifi");
        return config;
    }

    @Test
    @DisplayName("База: значения читаются из конфигурации, пустые не попадают")
    void baseReadsConfiguration() {
        ServerPolicyView view = ServerPolicyView.merge("cfg-1", ServerPolicyView.base(config()), null);

        assertEquals("cfg-1", view.configurationId());
        assertTrue(view.complianceEnabled());
        assertTrue(view.complianceRequireGps());
        assertFalse(view.blockUnlistedApps());
        assertTrue(view.requireVpn(), "VPN-требование = включён always-on");
        assertEquals(30, view.logRetentionDays(),
                "срок не задавался, но у конфигурации есть значение по умолчанию (30 дней)");
    }

    @Test
    @DisplayName("Перекрытие профилем: серверная политика и поле, влияющее на решения сервера")
    void overridesComeFromProfiles() {
        Map<String, String> applied = Map.of(
                "logRetentionDays", "7",
                "blockUnlistedApps", "true",
                "restrictions", "no_usb_file_transfer",
                "newServerUrl", "https://other.example.kz/rest");   // не серверный ключ — игнор
        ServerPolicyView view = ServerPolicyView.merge("cfg-1", ServerPolicyView.base(config()), applied);

        assertEquals(7, view.logRetentionDays(), "профиль задал срок хранения");
        assertTrue(view.blockUnlistedApps(), "профиль включил запрет приложений вне списка");
        assertTrue(view.usbStorageBlocked(), "usbStorageBlocked — производное от restrictions");
        assertNull(view.value("newServerUrl"), "ключи вне SERVER_KEYS не попадают в вид");
    }

    @Test
    @DisplayName("Безопасные дефолты: нет конфигурации и профилей → значения «выключено», TOTP разрешён")
    void emptyViewIsSafe() {
        ServerPolicyView view = ServerPolicyView.empty();

        assertTrue(view.values().isEmpty());
        assertFalse(view.complianceEnabled());
        assertFalse(view.blockUnlistedApps());
        assertFalse(view.usbStorageBlocked());
        assertNull(view.bluetoothEnforceAllowlist(), "режим allowlist не задан — null");
        assertTrue(view.adminTotpAllowed(), "отсутствие значения = «не мешать»");
        assertNull(view.logRetentionDays());
    }

    @Test
    @DisplayName("Битые значения в БД не ломают оценку: поле читается как «не задано»")
    void brokenValuesDegradeGracefully() {
        ServerPolicyView view = ServerPolicyView.merge(null, Map.of(),
                Map.of("logRetentionDays", "много", "adminTotpAllowed", "false"));

        assertNull(view.logRetentionDays(), "нечисловое значение = не задано");
        assertFalse(view.adminTotpAllowed(), "false снимает второй фактор");
        assertTrue(view.allowedBluetoothDevices().isEmpty());
    }

    @Test
    @DisplayName("Список серверных ключей не содержит полей, которые пишет профиль устройства напрямую")
    void serverKeysDoNotContainDeviceOnlyFields() {
        assertTrue(ServerPolicyView.SERVER_KEYS.contains("blockUnlistedApps"));
        assertFalse(ServerPolicyView.SERVER_KEYS.contains("kioskScreenOn"),
                "поля устройства не нужны серверной политике");
        assertEquals(18, ServerPolicyView.SERVER_KEYS.size(), "набор ключей — часть контракта: изменения осознанны");
        assertTrue(ServerPolicyView.SERVER_KEYS.containsAll(List.of("complianceEnabled", "logRetentionDays")));
    }
}
