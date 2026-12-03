import { Plus, Trash2, AlertTriangle } from 'lucide-react';
import type { GeofenceAction, GeofenceActionType, GeofenceTrigger } from '../../types';
import { FIELD_CLS, LABEL_CLS, HINT_CLS, CHECKBOX_CLS } from './formStyles';
import { isDangerousAction } from '../../utils/geofenceActions';

/**
 * Редактор действий геозоны (G5).
 *
 * <p>Действия применяются при входе/выходе из зоны. Опасные (блокировка, wipe/reboot/reset,
 * конфигурация с другим сервером) требуют роли ADMIN и явного разрешения в зоне —
 * иначе сервер отвергнет запрос (403/400), а форма объясняет почему.
 */

/** Типы команд backend (`Command.CommandType`) — для `SEND_COMMAND`. */
const COMMAND_OPTIONS = [
  { value: 'LOCK_DEVICE', label: 'Блокировать экран' },
  { value: 'UNLOCK_DEVICE', label: 'Разблокировать экран' },
  { value: 'ENABLE_KIOSK_MODE', label: 'Включить киоск' },
  { value: 'DISABLE_KIOSK_MODE', label: 'Выключить киоск' },
  { value: 'UPDATE_CONFIGURATION', label: 'Синхронизировать конфигурацию' },
  { value: 'GET_DEVICE_INFO', label: 'Запросить информацию' },
  { value: 'REBOOT', label: 'Перезагрузка' },
  { value: 'RESET_PASSWORD', label: 'Сброс PIN-кода' },
  { value: 'CLEAR_APP_DATA', label: 'Очистить данные приложения' },
  { value: 'WIPE_DEVICE', label: 'Сброс до заводских настроек' },
];

const ACTION_TYPE_OPTIONS: { value: GeofenceActionType; label: string }[] = [
  { value: 'ASSIGN_CONFIGURATION', label: 'Назначить конфигурацию' },
  { value: 'SEND_COMMAND', label: 'Отправить команду' },
  { value: 'LOCK_SCREEN', label: 'Заблокировать экран' },
  { value: 'UNLOCK_SCREEN', label: 'Разблокировать экран' },
  { value: 'ENABLE_KIOSK', label: 'Включить киоск' },
  { value: 'DISABLE_KIOSK', label: 'Выключить киоск' },
  { value: 'SEND_PUSH', label: 'Отправить push-сообщение' },
];

/** Типы push-сообщений, осмысленные для устройства (`PushMessage.TYPE_*`). */
const PUSH_OPTIONS = [
  { value: 'configUpdated', label: 'Перечитать конфигурацию' },
  { value: 'reboot', label: 'Перезагрузка' },
  { value: 'exitKiosk', label: 'Выйти из киоска' },
  { value: 'clearAppData', label: 'Очистить данные приложения' },
  { value: 'adminPanel', label: 'Открыть панель администратора' },
];

export interface GeofenceActionsEditorProps {
  actions: GeofenceAction[];
  onChange: (next: GeofenceAction[]) => void;
  /** Справочники для выбора цели. */
  configurations: { id: string; name: string }[];
  /** Разрешены ли опасные действия в зоне (флаг зоны). */
  allowDangerous: boolean;
  onAllowDangerousChange: (next: boolean) => void;
  /** Есть ли у пользователя роль ADMIN (иначе флаг недоступен). */
  isAdmin: boolean;
}

const MAX_ACTIONS = 10;

const newAction = (): GeofenceAction => ({ trigger: 'EXIT', actionType: 'SEND_PUSH' });

export default function GeofenceActionsEditor({
  actions,
  onChange,
  configurations,
  allowDangerous,
  onAllowDangerousChange,
  isAdmin,
}: GeofenceActionsEditorProps) {
  const update = (index: number, patch: Partial<GeofenceAction>) => {
    onChange(actions.map((a, i) => (i === index ? { ...a, ...patch } : a)));
  };
  const remove = (index: number) => onChange(actions.filter((_, i) => i !== index));
  const add = () => {
    if (actions.length < MAX_ACTIONS) onChange([...actions, newAction()]);
  };

  const hasDangerous = actions.some((a) => isDangerousAction(a));

  return (
    <section className="rounded-lg border border-gray-200 p-4 space-y-3">
      <div className="flex items-center justify-between">
        <h3 className="text-sm font-semibold text-gray-800">Действия при входе/выходе</h3>
        <button
          type="button"
          onClick={add}
          disabled={actions.length >= MAX_ACTIONS}
          className="inline-flex items-center px-3 py-1.5 text-xs font-medium rounded-lg border border-gray-200
                     text-gray-700 hover:bg-gray-50 disabled:opacity-40"
        >
          <Plus className="h-3.5 w-3.5 mr-1" /> Добавить
        </button>
      </div>

      {actions.length === 0 && (
        <p className={HINT_CLS}>
          Действий нет — зона только оповещает (поведение по умолчанию).
        </p>
      )}

      <ul className="space-y-3">
        {actions.map((action, index) => (
          <ActionRow
            key={index}
            action={action}
            configurations={configurations}
            onChange={(patch) => update(index, patch)}
            onRemove={() => remove(index)}
          />
        ))}
      </ul>

      {hasDangerous && (
        <div className="rounded-lg bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 p-3 text-xs text-amber-800 dark:text-amber-300 flex items-start gap-2">
          <AlertTriangle className="h-4 w-4 mt-0.5 flex-shrink-0" aria-hidden="true" />
          <div>
            <p className="font-medium">В зоне есть опасные действия.</p>
            <p>
              Они выполняются автоматически при пересечении границы. Разрешать их может только
              администратор — включите переключатель ниже, если это осознанное решение.
            </p>
          </div>
        </div>
      )}

      <label className="flex items-center space-x-2 text-sm text-gray-700 cursor-pointer">
        <input
          type="checkbox"
          checked={allowDangerous}
          disabled={!isAdmin}
          onChange={(e) => onAllowDangerousChange(e.target.checked)}
          className={CHECKBOX_CLS}
        />
        <span>
          Разрешить опасные действия (блокировка, wipe, reboot, сброс пароля)
          {!isAdmin && <span className="text-gray-400"> — только для ADMIN</span>}
        </span>
      </label>
    </section>
  );
}

interface ActionRowProps {
  action: GeofenceAction;
  configurations: { id: string; name: string }[];
  onChange: (patch: Partial<GeofenceAction>) => void;
  onRemove: () => void;
}

/** Одна строка редактора: триггер, тип и параметры выбранного типа. */
function ActionRow({ action, configurations, onChange, onRemove }: ActionRowProps) {
  const dangerous = isDangerousAction(action);
  return (
    <li className="rounded-lg border border-gray-200 p-3 space-y-2 bg-gray-50/50">
      <div className="flex items-center gap-2">
        <select
          value={action.trigger}
          onChange={(e) => onChange({ trigger: e.target.value as GeofenceTrigger })}
          className={FIELD_CLS + ' max-w-[10rem]'}
          aria-label="Триггер"
        >
          <option value="ENTER">При входе</option>
          <option value="EXIT">При выходе</option>
        </select>
        <select
          value={action.actionType}
          onChange={(e) => onChange({ actionType: e.target.value as GeofenceActionType })}
          className={FIELD_CLS}
          aria-label="Тип действия"
        >
          {ACTION_TYPE_OPTIONS.map((o) => (
            <option key={o.value} value={o.value}>{o.label}</option>
          ))}
        </select>
        {dangerous && (
          <span
            className="inline-flex items-center px-2 py-0.5 rounded-md text-[11px] font-semibold
                       bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-1 ring-inset ring-red-600/20 whitespace-nowrap"
            title="Требует роли ADMIN и разрешения зоны"
          >
            опасное
          </span>
        )}
        <button
          type="button"
          onClick={onRemove}
          className="ml-auto p-1.5 text-gray-400 hover:text-red-600 dark:text-red-300 hover:bg-red-50 dark:bg-red-500/10 rounded"
          title="Удалить действие"
          aria-label="Удалить действие"
        >
          <Trash2 className="h-4 w-4" />
        </button>
      </div>

      {action.actionType === 'ASSIGN_CONFIGURATION' && (
        <select
          value={action.configurationId ?? ''}
          onChange={(e) => onChange({ configurationId: e.target.value || null })}
          className={FIELD_CLS}
          aria-label="Целевая конфигурация"
        >
          <option value="">— выберите конфигурацию —</option>
          {configurations.map((c) => (
            <option key={c.id} value={c.id}>{c.name}</option>
          ))}
        </select>
      )}

      {action.actionType === 'SEND_COMMAND' && (
        <select
          value={action.commandType ?? 'UPDATE_CONFIGURATION'}
          onChange={(e) => onChange({ commandType: e.target.value })}
          className={FIELD_CLS}
          aria-label="Команда"
        >
          {COMMAND_OPTIONS.map((o) => (
            <option key={o.value} value={o.value}>{o.label}</option>
          ))}
        </select>
      )}

      {action.actionType === 'SEND_PUSH' && (
        <select
          value={action.messageType ?? 'configUpdated'}
          onChange={(e) => onChange({ messageType: e.target.value })}
          className={FIELD_CLS}
          aria-label="Тип push-сообщения"
        >
          {PUSH_OPTIONS.map((o) => (
            <option key={o.value} value={o.value}>{o.label}</option>
          ))}
        </select>
      )}

      {action.actionType === 'LOCK_SCREEN' && (
        <div>
          <label className={LABEL_CLS}>Причина блокировки (необязательно)</label>
          <input
            type="text"
            value={action.lockMessage ?? ''}
            onChange={(e) => onChange({ lockMessage: e.target.value })}
            className={FIELD_CLS}
            maxLength={255}
            placeholder="Например: устройство покинуло объект"
          />
        </div>
      )}
    </li>
  );
}
