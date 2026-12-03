package com.qmdm.service;

import com.qmdm.dto.hmdm.PushMessage;
import com.qmdm.model.Command;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Тесты маппинга команд панели в push-сообщения устройства
 * ({@code DeviceService.toPushMessage}).
 *
 * <p>Особое внимание — командам, добавленным для «Быстрых действий»:
 * {@code RESET_PASSWORD} (снятие PIN через reset-token) и {@code WIPE_DEVICE}
 * (полный сброс). Для них важно, что {@code payload} не содержит секретов:
 * ранее {@code WIPE_DEVICE} отправлялся как {@code runCommand} с
 * {@code am broadcast MASTER_CLEAR}, что под Device Owner не работает.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeviceServicePushMappingTest {

    @InjectMocks
    private DeviceService service;

    /**
     * {@code toPushMessage} — приватный метод-маппер без внешних зависимостей.
     * Вызываем его напрямую через рефлексию: тест не требует поднятия Spring-контекста.
     */
    private PushMessage map(Command.CommandType type, Map<String, Object> params) {
        Command cmd = new Command();
        cmd.setType(type);
        cmd.setParameters(params);
        return invokeRaw(cmd);
    }

    /** Прямой вызов {@code toPushMessage} с произвольной командой (для null-типа). */
    private PushMessage invokeRaw(Command cmd) {
        try {
            Method m = DeviceService.class.getDeclaredMethod("toPushMessage", Command.class);
            m.setAccessible(true);
            return (PushMessage) m.invoke(service, cmd);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("toPushMessage threw: " + e.getCause(), e);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("RESET_PASSWORD -> passwordReset без payload (секретов нет)")
    void resetPasswordMapsToPasswordReset() {
        PushMessage push = map(Command.CommandType.RESET_PASSWORD, null);

        assertNotNull(push);
        assertEquals("passwordReset", push.getMessageType());
        assertNull(push.getPayload(), "payload не должен содержать пароль/секрет");
    }

    @Test
    @DisplayName("WIPE_DEVICE -> wipeData без payload (не runCommand/MASTER_CLEAR)")
    void wipeDeviceMapsToWipeData() {
        PushMessage push = map(Command.CommandType.WIPE_DEVICE, null);

        assertNotNull(push);
        assertEquals("wipeData", push.getMessageType());
        assertNull(push.getPayload());
    }

    @Test
    @DisplayName("REBOOT -> reboot")
    void rebootMapsToReboot() {
        PushMessage push = map(Command.CommandType.REBOOT, null);

        assertNotNull(push);
        assertEquals("reboot", push.getMessageType());
        assertNull(push.getPayload());
    }

    @Test
    @DisplayName("LOCK/UNLOCK/UPDATE_CONFIGURATION/INSTALL -> configUpdated")
    void configCommandsMapToConfigUpdated() {
        assertEquals("configUpdated", map(Command.CommandType.LOCK_DEVICE, null).getMessageType());
        assertEquals("configUpdated", map(Command.CommandType.UNLOCK_DEVICE, null).getMessageType());
        assertEquals("configUpdated", map(Command.CommandType.UPDATE_CONFIGURATION, null).getMessageType());
        assertEquals("configUpdated", map(Command.CommandType.INSTALL_APP, null).getMessageType());
    }

    @Test
    @DisplayName("UPDATE_APP и GET_DEVICE_INFO -> configUpdated (без payload)")
    void moreConfigCommandsMapToConfigUpdated() {
        PushMessage updateApp = map(Command.CommandType.UPDATE_APP, null);
        assertEquals("configUpdated", updateApp.getMessageType());
        assertNull(updateApp.getPayload());

        PushMessage deviceInfo = map(Command.CommandType.GET_DEVICE_INFO, null);
        assertEquals("configUpdated", deviceInfo.getMessageType());
        assertNull(deviceInfo.getPayload());
    }

    @Test
    @DisplayName("LOCK_DEVICE не имеет отдельного push-типа — только configUpdated")
    void lockHasNoDedicatedPushType() {
        // Клиент блокирует экран по флагу конфигурации, а не по отдельному messageType.
        PushMessage push = map(Command.CommandType.LOCK_DEVICE, null);
        assertEquals("configUpdated", push.getMessageType());
        assertNull(push.getPayload());
    }

    @Test
    @DisplayName("Киоск: ENABLE_KIOSK_MODE -> enableKiosk, DISABLE_KIOSK_MODE -> disableKiosk (без payload)")
    void kioskCommandsMapToKioskPushTypes() {
        PushMessage enable = map(Command.CommandType.ENABLE_KIOSK_MODE, null);
        assertEquals("enableKiosk", enable.getMessageType());
        assertNull(enable.getPayload());

        PushMessage disable = map(Command.CommandType.DISABLE_KIOSK_MODE, null);
        assertEquals("disableKiosk", disable.getMessageType());
        assertNull(disable.getPayload());
    }

    @Test
    @DisplayName("SCAN_APPS -> scanApps без payload (инвентарь приложений, V41)")
    void scanAppsMapsToScanApps() {
        PushMessage push = map(Command.CommandType.SCAN_APPS, null);

        assertNotNull(push);
        assertEquals("scanApps", push.getMessageType());
        assertNull(push.getPayload(), "push только будит устройство: параметров/секретов нет");
    }

    @Test
    @DisplayName("Команды без push-маппинга -> null (остался только CLEAR_APP_DATA)")
    void unmappedCommandsReturnNull() {
        assertNull(map(Command.CommandType.CLEAR_APP_DATA, null));
    }

    @Test
    @DisplayName("Команда без типа не роняет маппер (null)")
    void missingTypeReturnsNull() {
        Command cmd = new Command();
        cmd.setType(null);
        assertNull(invokeRaw(cmd));
    }

    @Test
    @DisplayName("UNINSTALL_APP -> uninstallApp с pkg в payload; без pkg -> null")
    void uninstallMapsWithPackage() {
        Map<String, Object> params = new HashMap<>();
        params.put("pkg", "com.example.app");
        PushMessage push = map(Command.CommandType.UNINSTALL_APP, params);

        assertNotNull(push);
        assertEquals("uninstallApp", push.getMessageType());
        assertEquals("{\"pkg\":\"com.example.app\"}", push.getPayload());

        // Без packageId команда бессмысленна — маппинг возвращает null (не отправляем)
        assertNull(map(Command.CommandType.UNINSTALL_APP, null));
        Map<String, Object> blank = new HashMap<>();
        blank.put("pkg", "   ");
        assertNull(map(Command.CommandType.UNINSTALL_APP, blank));
        // Литерал "null" (строка) — тоже не packageId
        Map<String, Object> literalNull = new HashMap<>();
        literalNull.put("pkg", "null");
        assertNull(map(Command.CommandType.UNINSTALL_APP, literalNull));
    }

    @Test
    @DisplayName("UNINSTALL_APP экранирует кавычки в pkg (валидный JSON, без инъекции)")
    void uninstallEscapesQuotesInPackage() {
        Map<String, Object> params = new HashMap<>();
        params.put("pkg", "com.evil\";\"x");
        PushMessage push = map(Command.CommandType.UNINSTALL_APP, params);

        assertNotNull(push);
        assertEquals("uninstallApp", push.getMessageType());
        assertEquals("{\"pkg\":\"com.evil\\\";\\\"x\"}", push.getPayload());
    }

    @Test
    @DisplayName("null-команда и неизвестный тип не роняют маппер")
    void defensiveAgainstNullAndUnknown() {
        // null-команда
        try {
            Method m = DeviceService.class.getDeclaredMethod("toPushMessage", Command.class);
            m.setAccessible(true);
            assertNull(m.invoke(service, new Object[]{null}));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
