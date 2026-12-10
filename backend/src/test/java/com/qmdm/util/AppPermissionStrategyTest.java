package com.qmdm.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Тесты перевода стратегии «Разрешения для других приложений» ({@link AppPermissionStrategy}).
 *
 * <p>Проверяется ровно то, из-за чего настройка не действовала: панель ({@code /api/**}) и клиент
 * ({@code /rest/**}) используют разные значения, поэтому перевод обязан быть однозначным и
 * не терять обратную совместимость со старым словарём.
 */
class AppPermissionStrategyTest {

    @Test
    @DisplayName("auto_all — «выдать всё» кодируется null (дефолт клиента)")
    void autoAllMapsToNull() {
        assertNull(AppPermissionStrategy.toDeviceValue(AppPermissionStrategy.PANEL_AUTO_ALL));
    }

    @Test
    @DisplayName("auto_ask_location → asklocation")
    void autoAskLocationMaps() {
        assertEquals(AppPermissionStrategy.DEVICE_ASK_LOCATION,
                AppPermissionStrategy.toDeviceValue(AppPermissionStrategy.PANEL_AUTO_ASK_LOCATION));
    }

    @Test
    @DisplayName("auto_deny_location → denylocation")
    void autoDenyLocationMaps() {
        assertEquals(AppPermissionStrategy.DEVICE_DENY_LOCATION,
                AppPermissionStrategy.toDeviceValue(AppPermissionStrategy.PANEL_AUTO_DENY_LOCATION));
    }

    @Test
    @DisplayName("ask_user → askall (сейчас совпадало с «выдать всё» — это и был дефект)")
    void askUserMapsToAskAll() {
        assertEquals(AppPermissionStrategy.DEVICE_ASK_ALL,
                AppPermissionStrategy.toDeviceValue(AppPermissionStrategy.PANEL_ASK_USER));
    }

    @Test
    @DisplayName("Значения словаря устройства проходят как есть (обратная совместимость)")
    void legacyDeviceValuesPassThrough() {
        assertEquals(AppPermissionStrategy.DEVICE_ASK_LOCATION,
                AppPermissionStrategy.toDeviceValue(AppPermissionStrategy.DEVICE_ASK_LOCATION));
        assertEquals(AppPermissionStrategy.DEVICE_DENY_LOCATION,
                AppPermissionStrategy.toDeviceValue(AppPermissionStrategy.DEVICE_DENY_LOCATION));
        assertEquals(AppPermissionStrategy.DEVICE_ASK_ALL,
                AppPermissionStrategy.toDeviceValue(AppPermissionStrategy.DEVICE_ASK_ALL));
    }

    @Test
    @DisplayName("Регистр и пробелы не влияют")
    void trimsAndIgnoresCase() {
        assertEquals(AppPermissionStrategy.DEVICE_ASK_ALL,
                AppPermissionStrategy.toDeviceValue("  ASK_USER "));
        assertEquals(AppPermissionStrategy.DEVICE_ASK_LOCATION,
                AppPermissionStrategy.toDeviceValue("Auto_Ask_Location"));
    }

    @Test
    @DisplayName("null, пусто и неизвестное → null (безопасный «выдать всё»)")
    void nullBlankAndUnknownMapToNull() {
        assertNull(AppPermissionStrategy.toDeviceValue(null));
        assertNull(AppPermissionStrategy.toDeviceValue(""));
        assertNull(AppPermissionStrategy.toDeviceValue("   "));
        assertNull(AppPermissionStrategy.toDeviceValue("something_new_from_future"));
    }
}
