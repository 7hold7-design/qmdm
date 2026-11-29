import type { GeofenceAction } from '../types';

/**
 * Зеркало серверной классификации опасности действий геозоны
 * (`GeofenceActionPolicy`, Java). Нужно, чтобы форма показывала предупреждение
 * ДО отправки и не расходилась с ответом сервера.
 *
 * <p>Правило продублировано намеренно: сервер — источник истины (он всё равно
 * перепроверяет), а здесь — только UX-подсказка. Если правило меняется в Java,
 * его нужно обновить и здесь.
 */

/** Команды, опасные для применения из геозоны (совпадает с Java-набором). */
const DANGEROUS_COMMANDS = new Set([
  'WIPE_DEVICE',
  'REBOOT',
  'RESET_PASSWORD',
  'LOCK_DEVICE',
  'CLEAR_APP_DATA',
]);

/** Действия, опасные сами по себе. */
const DANGEROUS_TYPES = new Set(['LOCK_SCREEN']);

/**
 * Опасно ли действие. `targetHasNewServerUrl` — если целевая конфигурация несёт
 * `newServerUrl` (уход устройства на другой сервер), назначение тоже опасно.
 */
export function isDangerousAction(
  action: GeofenceAction,
  targetHasNewServerUrl = false,
): boolean {
  const type = action.actionType;
  if (DANGEROUS_TYPES.has(type)) return true;
  if (type === 'SEND_COMMAND') {
    const cmd = (action.commandType ?? '').toUpperCase();
    return DANGEROUS_COMMANDS.has(cmd);
  }
  if (type === 'ASSIGN_CONFIGURATION') return targetHasNewServerUrl;
  return false;
}

/** Человекочитаемое описание действия (для списка зон). */
export function describeGeofenceAction(action: GeofenceAction): string {
  switch (action.actionType) {
    case 'ASSIGN_CONFIGURATION':
      return 'Назначить конфигурацию';
    case 'SEND_COMMAND':
      return `Команда: ${action.commandType ?? '—'}`;
    case 'LOCK_SCREEN':
      return 'Блокировка экрана';
    case 'UNLOCK_SCREEN':
      return 'Разблокировка экрана';
    case 'ENABLE_KIOSK':
      return 'Включить киоск';
    case 'DISABLE_KIOSK':
      return 'Выключить киоск';
    case 'SEND_PUSH':
      return `Push: ${action.messageType ?? '—'}`;
    default:
      return action.actionType;
  }
}
