import { useId, useState } from 'react';
import { ArrowDown, ArrowUp, Plus, Trash2 } from 'lucide-react';
import type { DeviceProfile } from '../../types';

interface ProfilePriorityEditorProps {
  /** Куда назначаем («на это устройство», «на узел …») — для подписи под списком. */
  targetLabel: string;
  /** Текущий набор профилей цели в порядке применения (сильнейший — первым). */
  assignedProfileIds: string[];
  /** Все доступные профили панели. */
  profiles: DeviceProfile[];
  /** Идёт сохранение: кнопка блокируется, чтобы не послать два порядка подряд. */
  saving: boolean;
  /** Сохранить новый порядок (пустой список — снять все профили с цели). */
  onSave: (profileIds: string[]) => void;
}

/**
 * Порядок профилей на цели: **порядок = сила** (первый перекрывает остальных).
 *
 * <p>Реализация следует гайду `dynamic-sort`: строки — стабильные узлы React (ключ = id профиля),
 * поэтому перестановка <b>перемещает существующие DOM-узлы</b>, а не перерисовывает их — фокус
 * на кнопке и состояние строки сохраняются. Об изменении сообщает <b>один</b> скрытый
 * `role="status"` (иначе скринридер объявлял бы каждую строку), а список остаётся без `aria-live`.
 */
export default function ProfilePriorityEditor({
  targetLabel,
  assignedProfileIds,
  profiles,
  saving,
  onSave,
}: ProfilePriorityEditorProps) {
  const [order, setOrder] = useState<string[]>(assignedProfileIds);
  const [status, setStatus] = useState('');
  const [addId, setAddId] = useState('');
  const selectId = useId();

  // Сервер — источник истины: после сохранения приходит новый набор (порядок мог измениться).
  // Синхронизация — guard'ом в рендере, а не setState в эффекте (правило
  // `react-hooks/set-state-in-effect`): иначе лишний кадр и мигание списка.
  const [syncedFrom, setSyncedFrom] = useState<string[]>(assignedProfileIds);
  if (syncedFrom !== assignedProfileIds) {
    setSyncedFrom(assignedProfileIds);
    setOrder(assignedProfileIds);
    setStatus('');
  }

  const byId = new Map(profiles.map((profile) => [profile.id, profile]));
  const dirty =
    order.length !== assignedProfileIds.length ||
    order.some((id, index) => id !== assignedProfileIds[index]);

  const move = (index: number, delta: number) => {
    const target = index + delta;
    if (target < 0 || target >= order.length) return;
    const next = [...order];
    const item = next.splice(index, 1)[0];
    next.splice(target, 0, item);
    setOrder(next);
  };

  const remove = (index: number) => {
    setOrder(order.filter((_, i) => i !== index));
  };

  const add = (id: string) => {
    if (!id || order.includes(id)) return;
    setOrder([...order, id]);
    setAddId('');
  };

  const save = () => {
    onSave(order);
    // Одно сообщение на одно действие: называем результат, а не механизм.
    setStatus(
      order.length === 0
        ? `Профили сняты: ${targetLabel}`
        : `Порядок профилей обновлён: ${order.length}, первый — ${byId.get(order[0])?.name ?? order[0]}`,
    );
  };

  const available = profiles.filter((profile) => !order.includes(profile.id));

  return (
    <div className="space-y-3">
      <p className="text-xs text-gray-500 dark:text-gray-400">
        Порядок = сила: профиль выше перекрывает остальные, а профиль на устройстве сильнее
        группового независимо от порядка.
      </p>

      {order.length === 0 ? (
        <p className="text-sm text-gray-500 dark:text-gray-400">Профили {targetLabel} не назначены.</p>
      ) : (
        <ul className="space-y-2">
          {order.map((id, index) => {
            const profile = byId.get(id);
            const name = profile?.name ?? id;
            return (
              <li
                key={id}
                className="flex items-center gap-2 rounded-md border border-gray-100 px-3 py-2 dark:border-gray-700"
              >
                <span className="w-5 text-xs font-semibold text-gray-400">{index + 1}</span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-medium text-gray-800 dark:text-gray-100">
                    {name}
                  </span>
                  <span className="block text-xs text-gray-500 dark:text-gray-400">
                    {profile ? Object.keys(profile.settings).length : 0} переопределений
                    {profile && !profile.enabled ? ' · профиль выключен' : ''}
                  </span>
                </span>
                <button
                  type="button"
                  className="rounded p-1 text-gray-400 hover:text-gray-700 disabled:opacity-30 dark:hover:text-gray-200"
                  aria-label={`Выше: ${name}`}
                  disabled={index === 0}
                  onClick={() => move(index, -1)}
                >
                  <ArrowUp size={16} />
                </button>
                <button
                  type="button"
                  className="rounded p-1 text-gray-400 hover:text-gray-700 disabled:opacity-30 dark:hover:text-gray-200"
                  aria-label={`Ниже: ${name}`}
                  disabled={index === order.length - 1}
                  onClick={() => move(index, 1)}
                >
                  <ArrowDown size={16} />
                </button>
                <button
                  type="button"
                  className="rounded p-1 text-gray-400 hover:text-red-600"
                  aria-label={`Снять: ${name}`}
                  onClick={() => remove(index)}
                >
                  <Trash2 size={16} />
                </button>
              </li>
            );
          })}
        </ul>
      )}

      <div className="flex flex-wrap items-center gap-2">
        <label htmlFor={selectId} className="sr-only">
          Добавить профиль {targetLabel}
        </label>
        <select
          id={selectId}
          className="min-w-48 flex-1 rounded-md border border-gray-200 px-3 py-2 text-sm dark:border-gray-700 dark:bg-gray-800"
          value={addId}
          onChange={(event) => add(event.target.value)}
        >
          <option value="">— добавить профиль —</option>
          {available.map((profile) => (
            <option key={profile.id} value={profile.id}>
              {profile.name}
              {profile.enabled ? '' : ' (выключен)'}
            </option>
          ))}
        </select>
        <button
          type="button"
          className="inline-flex items-center gap-1 rounded-md border border-gray-200 px-3 py-2 text-sm text-gray-700 disabled:opacity-40 dark:border-gray-700 dark:text-gray-200"
          disabled={available.length === 0}
          onClick={() => add(available.length > 0 ? available[0].id : '')}
        >
          <Plus size={16} />
          Добавить
        </button>
        <button
          type="button"
          className="rounded-md bg-indigo-600 px-3 py-2 text-sm font-medium text-white disabled:opacity-40"
          disabled={!dirty || saving}
          onClick={save}
        >
          {saving ? 'Сохранение…' : 'Сохранить порядок'}
        </button>
      </div>

      {/* Одно объявление на одно действие (гайд `dynamic-sort`). */}
      <p role="status" className="sr-only">
        {status}
      </p>
    </div>
  );
}
