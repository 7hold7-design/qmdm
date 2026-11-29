package com.qmdm.service.geofence;

import com.qmdm.dto.geofence.GeofenceAction;
import com.qmdm.model.Command;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты политики действий геозон ({@link GeofenceActionPolicy}).
 *
 * <p><b>Главное, что здесь фиксируется — граница безопасности.</b> Опасные действия
 * (wipe/reboot/lock/reset/clear-data) в геозоне допустимы только при одновременном
 * соблюдении «роль ADMIN» и «флаг зоны {@code allowDangerousActions}»
 * ({@code 04-security-mdm.md} §3.1, §3.2). Тесты проверяют каждую ветку: если правило
 * сломается, опасная операция станет «автоматической» — именно этого допускать нельзя.
 */
class GeofenceActionPolicyTest {

    private static GeofenceAction action(String type, String commandType) {
        GeofenceAction a = new GeofenceAction();
        a.setTrigger(GeofenceAction.TRIGGER_ENTER);
        a.setActionType(type);
        a.setCommandType(commandType);
        a.setEnabled(true);
        return a;
    }

    // ================= classify =================

    @Test
    @DisplayName("SAFE: push, разблокировка, kiosk, обычная команда")
    void classifiesSafeActions() {
        assertEquals(GeofenceActionPolicy.SAFE,
                GeofenceActionPolicy.classify(action(GeofenceAction.TYPE_SEND_PUSH, null), false));
        assertEquals(GeofenceActionPolicy.SAFE,
                GeofenceActionPolicy.classify(action(GeofenceAction.TYPE_UNLOCK_SCREEN, null), false));
        assertEquals(GeofenceActionPolicy.SAFE,
                GeofenceActionPolicy.classify(action(GeofenceAction.TYPE_ENABLE_KIOSK, null), false));
        assertEquals(GeofenceActionPolicy.SAFE,
                GeofenceActionPolicy.classify(action(GeofenceAction.TYPE_DISABLE_KIOSK, null), false));
        assertEquals(GeofenceActionPolicy.SAFE,
                GeofenceActionPolicy.classify(
                        action(GeofenceAction.TYPE_SEND_COMMAND, "GET_DEVICE_INFO"), false));
        assertEquals(GeofenceActionPolicy.SAFE,
                GeofenceActionPolicy.classify(
                        action(GeofenceAction.TYPE_SEND_COMMAND, "UPDATE_CONFIGURATION"), false));
    }

    @Test
    @DisplayName("DANGEROUS: lock, wipe, reboot, reset, clear-data")
    void classifiesDangerousActions() {
        assertEquals(GeofenceActionPolicy.DANGEROUS,
                GeofenceActionPolicy.classify(action(GeofenceAction.TYPE_LOCK_SCREEN, null), false));
        assertEquals(GeofenceActionPolicy.DANGEROUS,
                GeofenceActionPolicy.classify(
                        action(GeofenceAction.TYPE_SEND_COMMAND, "WIPE_DEVICE"), false));
        assertEquals(GeofenceActionPolicy.DANGEROUS,
                GeofenceActionPolicy.classify(
                        action(GeofenceAction.TYPE_SEND_COMMAND, "REBOOT"), false));
        assertEquals(GeofenceActionPolicy.DANGEROUS,
                GeofenceActionPolicy.classify(
                        action(GeofenceAction.TYPE_SEND_COMMAND, "RESET_PASSWORD"), false));
        assertEquals(GeofenceActionPolicy.DANGEROUS,
                GeofenceActionPolicy.classify(
                        action(GeofenceAction.TYPE_SEND_COMMAND, "CLEAR_APP_DATA"), false));
    }

    @Test
    @DisplayName("ASSIGN_CONFIGURATION: опасно только если целевая конфигурация несёт newServerUrl")
    void assignConfigurationDangerDependsOnNewServerUrl() {
        GeofenceAction a = action(GeofenceAction.TYPE_ASSIGN_CONFIGURATION, null);
        assertEquals(GeofenceActionPolicy.SAFE, GeofenceActionPolicy.classify(a, false));
        assertEquals(GeofenceActionPolicy.DANGEROUS, GeofenceActionPolicy.classify(a, true));
    }

    @Test
    @DisplayName("Неизвестная/пустая команда и null-действие трактуются как SAFE (не «всё опасно»)")
    void unknownIsSafe() {
        assertEquals(GeofenceActionPolicy.SAFE, GeofenceActionPolicy.classify(null, false));
        assertEquals(GeofenceActionPolicy.SAFE,
                GeofenceActionPolicy.classify(action(null, null), false));
        assertEquals(GeofenceActionPolicy.SAFE,
                GeofenceActionPolicy.classify(
                        action(GeofenceAction.TYPE_SEND_COMMAND, "NOT_A_COMMAND"), false));
    }

    // ================= canStore =================

    @Test
    @DisplayName("canStore: безопасное действие сохраняется всегда")
    void storeSafeAlwaysAllowed() {
        assertTrue(GeofenceActionPolicy.canStore(
                action(GeofenceAction.TYPE_SEND_PUSH, null), false, false, false));
    }

    @Test
    @DisplayName("canStore: опасное действие требует ОДНОВРЕМЕННО флаг зоны и роль ADMIN")
    void storeDangerousNeedsBoth() {
        GeofenceAction lock = action(GeofenceAction.TYPE_LOCK_SCREEN, null);
        assertFalse(GeofenceActionPolicy.canStore(lock, false, false, false), "ни флага, ни роли");
        assertFalse(GeofenceActionPolicy.canStore(lock, false, true, false), "есть флаг, нет роли");
        assertFalse(GeofenceActionPolicy.canStore(lock, false, false, true), "есть роль, нет флага");
        assertTrue(GeofenceActionPolicy.canStore(lock, false, true, true), "флаг + роль");
    }

    // ================= canExecute =================

    @Test
    @DisplayName("canExecute: опасное действие не исполняется, если флаг зоны снят (перепроверка)")
    void executeDangerousNeedsZoneFlag() {
        GeofenceAction wipe = action(GeofenceAction.TYPE_SEND_COMMAND, "WIPE_DEVICE");
        assertFalse(GeofenceActionPolicy.canExecute(wipe, false, false),
                "флаг снят — действие исполнять нельзя, даже если оно когда-то сохранилось");
        assertTrue(GeofenceActionPolicy.canExecute(wipe, false, true));
    }

    // ================= applicable =================

    @Test
    @DisplayName("applicable: фильтрует по триггеру и активности")
    void applicableFiltersByTriggerAndEnabled() {
        GeofenceAction enter = action(GeofenceAction.TYPE_SEND_PUSH, null);
        enter.setTrigger(GeofenceAction.TRIGGER_ENTER);
        GeofenceAction exit = action(GeofenceAction.TYPE_SEND_PUSH, null);
        exit.setTrigger(GeofenceAction.TRIGGER_EXIT);
        GeofenceAction disabled = action(GeofenceAction.TYPE_SEND_PUSH, null);
        disabled.setEnabled(false);

        List<GeofenceAction> actions = List.of(enter, exit, disabled);
        assertEquals(1, GeofenceActionPolicy.applicable(actions, "ENTER").size());
        assertEquals(1, GeofenceActionPolicy.applicable(actions, "EXIT").size());
        assertTrue(GeofenceActionPolicy.applicable(actions, "OTHER").isEmpty());
        assertTrue(GeofenceActionPolicy.applicable(List.of(disabled), "ENTER").isEmpty(),
                "выключенное действие не применяется");
        assertTrue(GeofenceActionPolicy.applicable(null, "ENTER").isEmpty());
    }

    // ================= parse / describe =================

    @Test
    @DisplayName("parseCommandType: регистронезависимо; мусор → null (недоверенный ввод)")
    void parsesCommandType() {
        assertEquals(Command.CommandType.WIPE_DEVICE,
                GeofenceActionPolicy.parseCommandType("wipe_device"));
        assertEquals(Command.CommandType.REBOOT,
                GeofenceActionPolicy.parseCommandType(" REBOOT "));
        assertNull(GeofenceActionPolicy.parseCommandType("NOPE"));
        assertNull(GeofenceActionPolicy.parseCommandType(null));
        assertNull(GeofenceActionPolicy.parseCommandType(""));
    }

    @Test
    @DisplayName("describe: человекочитаемое описание без секретов")
    void describesAction() {
        assertEquals("Блокировка экрана",
                GeofenceActionPolicy.describe(action(GeofenceAction.TYPE_LOCK_SCREEN, null)));
        assertTrue(GeofenceActionPolicy.describe(
                action(GeofenceAction.TYPE_SEND_COMMAND, "WIPE_DEVICE")).contains("WIPE_DEVICE"));
        assertTrue(GeofenceActionPolicy.describe(
                action(GeofenceAction.TYPE_SEND_PUSH, null)).contains("Push"));
    }

    @Test
    @DisplayName("isValidTrigger: только ENTER/EXIT (в любом регистре)")
    void validatesTrigger() {
        assertTrue(GeofenceActionPolicy.isValidTrigger("ENTER"));
        assertTrue(GeofenceActionPolicy.isValidTrigger("exit"));
        assertFalse(GeofenceActionPolicy.isValidTrigger("IN"));
        assertFalse(GeofenceActionPolicy.isValidTrigger(null));
    }
}
