package com.qmdm.license;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты политики операций при блокирующем состоянии лицензии.
 *
 * <p>Фиксирует решение владельца: панель — только чтение, единственная разрешённая команда —
 * factory reset (тип команды ограничивает DeviceService).
 */
class LicenseOperationPolicyTest {

    private static boolean allowed(String method, String path) {
        return LicenseOperationPolicy.isAllowed(true, method, path);
    }

    @Test
    @DisplayName("Когда блокировки нет — разрешено всё")
    void notBlockingAllowsEverything() {
        assertTrue(LicenseOperationPolicy.isAllowed(false, "POST", "/api/devices"));
        assertTrue(LicenseOperationPolicy.isAllowed(false, "DELETE", "/api/devices/x"));
    }

    @Test
    @DisplayName("Чтение разрешено (GET/HEAD/OPTIONS и пути вне /api,/rest)")
    void readAllowed() {
        assertTrue(allowed("GET", "/api/devices"));
        assertTrue(allowed("HEAD", "/api/devices"));
        assertTrue(allowed("OPTIONS", "/api/devices"));
        assertTrue(allowed("POST", "/actuator/prometheus"));
    }

    @Test
    @DisplayName("Аутентификация, лицензия и SSE-тикет разрешены (можно войти и починить лицензию)")
    void authAndLicenseAllowed() {
        assertTrue(allowed("POST", "/api/auth/login"));
        assertTrue(allowed("POST", "/api/auth/refresh"));
        assertTrue(allowed("GET", "/api/license"));
        assertTrue(allowed("POST", "/api/license/reload"));
        assertTrue(allowed("POST", "/api/events/ticket"));
    }

    @Test
    @DisplayName("Отправка команды проходит фильтр (тип ограничит сервис), прочие мутации — нет")
    void commandsPassedButOtherMutationsBlocked() {
        assertTrue(allowed("POST", "/api/devices/abc/commands"));
        assertFalse(allowed("POST", "/api/devices"));
        assertFalse(allowed("PUT", "/api/configurations/x"));
        assertFalse(allowed("DELETE", "/api/devices/x"));
        assertFalse(allowed("PATCH", "/api/devices/x/group"));
    }

    @Test
    @DisplayName("Телеметрия устройств блокируется, подтверждение factory reset — разрешено")
    void deviceContour() {
        assertFalse(allowed("POST", "/rest/public/sync/info"));
        assertFalse(allowed("PUT", "/rest/plugins/deviceinfo/deviceinfo/public/test3"));
        assertFalse(allowed("PUT", "/rest/plugins/devicelocations/public/update/test3"));
        assertTrue(allowed("POST", "/rest/plugins/devicereset/public/test3"));
        // Канал выдачи команд устройству (GET) остаётся живым.
        assertTrue(allowed("GET", "/rest/notifications/device/test3"));
    }
}
