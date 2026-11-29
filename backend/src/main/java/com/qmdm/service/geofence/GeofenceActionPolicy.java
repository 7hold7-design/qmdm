package com.qmdm.service.geofence;

import com.qmdm.dto.geofence.GeofenceAction;
import com.qmdm.model.Command;

import java.util.List;
import java.util.Set;

/**
 * Политика действий геозон: классификация опасности и допустимость исполнения.
 *
 * <p><b>Почему чистая логика.</b> Решение «можно ли выполнить это действие» принимается
 * в двух местах — при сохранении зоны (валидация запроса) и при исполнении (перепроверка).
 * Оба места должны отвечать одинаково, поэтому правило вынесено в чистые функции
 * (тестируются без Spring/БД, как {@code GeofenceEvaluator}).
 *
 * <p><b>Границы безопасности</b> ({@code 04-security-mdm.md} §3.1, §3.2). Опасные действия
 * (wipe, reboot, сброс пароля, блокировка, очистка данных) в геозоне допустимы только при
 * <b>одновременном</b> соблюдении: роль {@code ROLE_ADMIN} <b>и</b> флаг зоны
 * {@code allowDangerousActions}. Это превращает «автоматизм» в <b>явно сохранённую
 * администратором политику</b>, а не в выполнение «сами собой».
 */
public final class GeofenceActionPolicy {

    /** Действие безопасно (не меняет необратимо состояние устройства). */
    public static final String SAFE = "SAFE";

    /** Действие опасно: необратимо/блокирующе — требует ADMIN + флаг зоны. */
    public static final String DANGEROUS = "DANGEROUS";

    /**
     * Типы команд, опасные для применения из геозоны (совпадает с «опасными» в
     * {@code DeviceController.isDangerousCommand} — единый список, чтобы не разошлись).
     */
    private static final Set<Command.CommandType> DANGEROUS_COMMANDS = Set.of(
            Command.CommandType.WIPE_DEVICE,
            Command.CommandType.REBOOT,
            Command.CommandType.RESET_PASSWORD,
            Command.CommandType.LOCK_DEVICE,
            Command.CommandType.CLEAR_APP_DATA
    );

    /** Типы действий, опасные сами по себе (без разбора параметров). */
    private static final Set<String> DANGEROUS_ACTION_TYPES = Set.of(
            GeofenceAction.TYPE_LOCK_SCREEN
    );

    private GeofenceActionPolicy() {
        // Утилитарный класс — только статические методы.
    }

    /**
     * Классифицирует действие.
     *
     * @param action действие (может быть {@code null})
     * @param targetConfigurationHasNewServerUrl признак, что целевая конфигурация несёт
     *        {@code newServerUrl} (миграция сервера — уход устройства, тоже опасно);
     *        для не-{@code ASSIGN_CONFIGURATION} действий игнорируется
     * @return {@link #SAFE} либо {@link #DANGEROUS}
     */
    public static String classify(GeofenceAction action, boolean targetConfigurationHasNewServerUrl) {
        if (action == null || action.getActionType() == null) return SAFE;

        String type = action.getActionType().trim().toUpperCase();
        if (DANGEROUS_ACTION_TYPES.contains(type)) return DANGEROUS;

        if (GeofenceAction.TYPE_SEND_COMMAND.equals(type)) {
            Command.CommandType cmd = parseCommandType(action.getCommandType());
            return (cmd != null && DANGEROUS_COMMANDS.contains(cmd)) ? DANGEROUS : SAFE;
        }

        if (GeofenceAction.TYPE_ASSIGN_CONFIGURATION.equals(type)) {
            // Смена на конфигурацию с newServerUrl = миграция сервера: устройство уйдёт на другой
            // сервер (потеря управления). Это необратимо без физического доступа — опасно.
            return targetConfigurationHasNewServerUrl ? DANGEROUS : SAFE;
        }

        return SAFE;
    }

    /**
     * Допустимо ли СОХРАНИТЬ действие в зоне.
     *
     * @param action действие
     * @param targetConfigurationHasNewServerUrl опасно ли целевое действие (см. {@link #classify})
     * @param allowDangerousActions флаг зоны {@code allowDangerousActions}
     * @param callerIsAdmin роль вызывающего — {@code ROLE_ADMIN}
     * @return {@code true}, если сохранение разрешено
     */
    public static boolean canStore(GeofenceAction action, boolean targetConfigurationHasNewServerUrl,
                                   boolean allowDangerousActions, boolean callerIsAdmin) {
        if (!DANGEROUS.equals(classify(action, targetConfigurationHasNewServerUrl))) return true;
        return allowDangerousActions && callerIsAdmin;
    }

    /**
     * Допустимо ли ИСПОЛНИТЬ действие (повторная проверка на момент срабатывания).
     *
     * <p>Политика могла измениться между сохранением зоны и переходом границы (флаг зоны,
     * роль). Поэтому при исполнении проверяем ещё раз, а не доверяем факту, что действие
     * «когда-то сохранилось».
     */
    public static boolean canExecute(GeofenceAction action, boolean targetConfigurationHasNewServerUrl,
                                     boolean allowDangerousActions) {
        if (!DANGEROUS.equals(classify(action, targetConfigurationHasNewServerUrl))) return true;
        return allowDangerousActions;
    }

    /** Распознаёт тип команды по строке (недоверенный ввод — неизвестное значение → {@code null}). */
    public static Command.CommandType parseCommandType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Command.CommandType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** Действия, применимые к триггеру ({@code ENTER}/{@code EXIT}) и активные. */
    public static List<GeofenceAction> applicable(List<GeofenceAction> actions, String trigger) {
        if (actions == null || actions.isEmpty()) return List.of();
        String want = trigger == null ? "" : trigger.trim().toUpperCase();
        return actions.stream()
                .filter(a -> a != null && a.isActive())
                .filter(a -> a.getTrigger() != null && a.getTrigger().trim().toUpperCase().equals(want))
                .toList();
    }

    /** Человекочитаемое описание действия — для сообщения оповещения и аудита (без секретов). */
    public static String describe(GeofenceAction action) {
        if (action == null || action.getActionType() == null) return "unknown";
        String type = action.getActionType().trim().toUpperCase();
        return switch (type) {
            case GeofenceAction.TYPE_ASSIGN_CONFIGURATION -> "Назначение конфигурации";
            case GeofenceAction.TYPE_SEND_COMMAND ->
                    "Команда: " + (action.getCommandType() == null ? "—" : action.getCommandType());
            case GeofenceAction.TYPE_LOCK_SCREEN -> "Блокировка экрана";
            case GeofenceAction.TYPE_UNLOCK_SCREEN -> "Разблокировка экрана";
            case GeofenceAction.TYPE_ENABLE_KIOSK -> "Включение киоска";
            case GeofenceAction.TYPE_DISABLE_KIOSK -> "Выключение киоска";
            case GeofenceAction.TYPE_SEND_PUSH ->
                    "Push: " + (action.getMessageType() == null ? "—" : action.getMessageType());
            default -> type;
        };
    }

    /** Допустимые значения триггера (для валидации запроса). */
    public static boolean isValidTrigger(String trigger) {
        if (trigger == null) return false;
        String t = trigger.trim().toUpperCase();
        return GeofenceAction.TRIGGER_ENTER.equals(t) || GeofenceAction.TRIGGER_EXIT.equals(t);
    }

    /** Допустимые типы действий (для валидации запроса). */
    public static final Set<String> VALID_ACTION_TYPES = Set.of(
            GeofenceAction.TYPE_ASSIGN_CONFIGURATION,
            GeofenceAction.TYPE_SEND_COMMAND,
            GeofenceAction.TYPE_LOCK_SCREEN,
            GeofenceAction.TYPE_UNLOCK_SCREEN,
            GeofenceAction.TYPE_ENABLE_KIOSK,
            GeofenceAction.TYPE_DISABLE_KIOSK,
            GeofenceAction.TYPE_SEND_PUSH
    );

    /** Типы команд, требующие ADMIN + флаг зоны (для UI/справки). */
    public static Set<String> dangerousCommandNames() {
        return DANGEROUS_COMMANDS.stream().map(Enum::name)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
}
