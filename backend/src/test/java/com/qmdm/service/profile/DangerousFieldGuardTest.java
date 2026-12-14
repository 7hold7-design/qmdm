package com.qmdm.service.profile;

import com.qmdm.dto.hmdm.ServerConfig;
import com.qmdm.model.DeviceProfileAssignment.Scope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Защита от «опасных» полей профиля (Phase 2, ADR-022 §2.5): поле, меняющее контур или вызывающее
 * стирание данных, допустимо только в профиле, назначенном на <b>отдельное устройство</b>.
 *
 * <p>Тест страхует третий уровень защиты: даже если такая пара окажется в БД (ручная правка,
 * импорт старой версии), резолвер её <b>не применит</b> и сообщит ключ, а не значение.
 */
class DangerousFieldGuardTest {

    private static EffectiveSettingsResolver.Applicable profile(Scope scope, String key, String value) {
        return new EffectiveSettingsResolver.Applicable("p1", "Профиль", scope, "target", 0,
                scope == Scope.GROUP ? 2 : 0, Map.of(key, value));
    }

    @Test
    @DisplayName("Опасное поле из группового профиля не применяется и попадает в blockedFields")
    void dangerousFieldFromGroupIsBlocked() {
        ServerConfig target = new ServerConfig();
        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(target,
                List.of(profile(Scope.GROUP, "newServerUrl", "https://other.example.kz/rest"),
                        profile(Scope.GROUP, "kioskScreenOn", "true")));

        assertNull(target.getNewServerUrl(), "устройство не должно уходить на другой сервер");
        assertTrue(result.blockedFields().contains("newServerUrl"));
        assertFalse(result.applied().containsKey("newServerUrl"));
        // Обычное поле того же профиля применяется: блокируется только опасное.
        assertEquals(Boolean.TRUE, target.getKioskScreenOn());
    }

    @Test
    @DisplayName("Опасное поле из профиля устройства применяется (уровень DEVICE разрешён)")
    void dangerousFieldFromDeviceIsApplied() {
        ServerConfig target = new ServerConfig();
        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(target,
                List.of(profile(Scope.DEVICE, "adminTotpAllowed", "false")));

        assertEquals(Boolean.FALSE, target.getAdminTotpAllowed());
        assertTrue(result.blockedFields().isEmpty());
        assertEquals("false", result.applied().get("adminTotpAllowed").value());
    }

    @Test
    @DisplayName("Серверная политика не опасна: групповой профиль задаёт срок хранения логов")
    void serverPolicyFromGroupIsAllowed() {
        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(null,
                List.of(profile(Scope.GROUP, "logRetentionDays", "7")));

        assertTrue(result.blockedFields().isEmpty(), "политика хранения — не опасное поле");
        assertEquals("7", result.applied().get("logRetentionDays").value());
    }
}
