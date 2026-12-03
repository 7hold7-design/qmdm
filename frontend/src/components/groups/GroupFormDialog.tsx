import { useId, useState } from 'react';
import { X } from 'lucide-react';
import GroupSelect from '../GroupSelect';
import { useModalDialog } from '../../hooks/useModalDialog';
import type { Group, GroupRequest } from '../../types';
import { groupPathLabel, parentCandidates } from '../../utils/groupTree';

const COLOR_OPTIONS = ['#3b82f6', '#ef4444', '#10b981', '#f59e0b', '#8b5cf6', '#ec4899', '#06b6d4', '#64748b'];
const INPUT_CLS =
  'w-full px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-500';

interface GroupFormDialogProps {
  /** Создание узла или редактирование реквизитов. */
  mode: 'create' | 'edit';
  /** Редактируемый узел (в режиме edit). */
  group: Group | null;
  /** Предзаданный родитель при создании («Добавить подгруппу»). */
  parent: Group | null;
  groups: readonly Group[];
  configurations: ReadonlyArray<{ id: string; name: string }>;
  saving: boolean;
  onClose: () => void;
  onSubmit: (data: GroupRequest) => void;
}

/**
 * Форма узла дерева (компания/подгруппа) на нативном `<dialog>`.
 *
 * <p>Родителя можно задать <b>только при создании</b>: смена родителя — отдельная операция
 * «Переместить», потому что сервер намеренно не двигает узел через `PUT` (в JSON «поле
 * не прислали» и «поле null» неотличимы, и узел уехал бы в корень).
 */
export default function GroupFormDialog({
  mode,
  group,
  parent,
  groups,
  configurations,
  saving,
  onClose,
  onSubmit,
}: GroupFormDialogProps) {
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);
  const [form, setForm] = useState<GroupRequest>({
    name: group?.name ?? '',
    description: group?.description ?? '',
    color: group?.color ?? COLOR_OPTIONS[0],
    parentId: parent?.id ?? group?.parentId ?? null,
    defaultConfigurationId: group?.defaultConfigurationId ?? '',
  });

  const handleSubmit = (event: React.FormEvent) => {
    event.preventDefault();
    onSubmit({
      ...form,
      name: form.name.trim(),
      defaultConfigurationId: form.defaultConfigurationId ? form.defaultConfigurationId : null,
    });
  };

  return (
    <dialog ref={dialogRef} className="modal-dialog is-card max-w-lg" aria-labelledby={titleId}>
      <div className="bg-surface rounded-2xl shadow-2xl">
        <div className="flex items-center justify-between p-5 border-b border-gray-100">
          <h2 id={titleId} className="text-lg font-semibold text-gray-900">
            {mode === 'create' ? (parent ? 'Новая подгруппа' : 'Новая компания') : 'Изменить узел'}
          </h2>
          <button onClick={onClose} className="p-1 hover:bg-gray-100 rounded" aria-label="Закрыть">
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="p-5 space-y-4">
          <div>
            <label htmlFor={`${titleId}-name`} className="block text-sm font-medium text-gray-700 mb-1">
              Название <span className="text-red-500 dark:text-red-400">*</span>
            </label>
            <input
              id={`${titleId}-name`}
              type="text"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              className={INPUT_CLS}
              autoFocus
            />
          </div>

          {mode === 'create' && (
            <div>
              <label htmlFor={`${titleId}-parent`} className="block text-sm font-medium text-gray-700 mb-1">
                Родитель
              </label>
              <GroupSelect
                id={`${titleId}-parent`}
                groups={parentCandidates(groups, null)}
                value={form.parentId ?? null}
                onChange={(value) => setForm({ ...form, parentId: value })}
                emptyLabel="— верхний уровень (отдельная компания) —"
              />
              <p className="text-xs text-gray-500 mt-1">
                «Верхний уровень» — отдельная компания; выберите компанию/проект, чтобы узел стал подгруппой.
              </p>
            </div>
          )}

          {mode === 'edit' && group && (
            <p className="text-xs text-gray-500">
              Текущий путь: <span className="text-gray-700">{groupPathLabel(group, groups)}</span>. Перемещение —
              отдельным действием «Переместить».
            </p>
          )}
          <div>
            <label htmlFor={`${titleId}-config`} className="block text-sm font-medium text-gray-700 mb-1">
              Конфигурация по умолчанию
            </label>
            <select
              id={`${titleId}-config`}
              value={form.defaultConfigurationId ?? ''}
              onChange={(e) => setForm({ ...form, defaultConfigurationId: e.target.value })}
              className={INPUT_CLS}
            >
              <option value="">— не задана —</option>
              {configurations.map((config) => (
                <option key={config.id} value={config.id}>
                  {config.name}
                </option>
              ))}
            </select>
            <p className="text-xs text-gray-500 mt-1">
              Её получает устройство, разворачиваемое в этот узел (enrollment по пути «Компания/Группа»),
              если конфигурация не задана явно.
            </p>
          </div>

          <div>
            <label htmlFor={`${titleId}-desc`} className="block text-sm font-medium text-gray-700 mb-1">
              Описание
            </label>
            <textarea
              id={`${titleId}-desc`}
              value={form.description ?? ''}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              rows={2}
              className={INPUT_CLS}
            />
          </div>

          <div>
            <span className="block text-sm font-medium text-gray-700 mb-2">Цвет</span>
            <div className="flex flex-wrap gap-2">
              {COLOR_OPTIONS.map((color) => (
                <button
                  key={color}
                  type="button"
                  onClick={() => setForm({ ...form, color })}
                  aria-label={`Цвет ${color}`}
                  aria-pressed={form.color === color}
                  className={`w-8 h-8 rounded-full transition ${
                    form.color === color ? 'ring-2 ring-offset-2 ring-gray-400' : ''
                  }`}
                  style={{ backgroundColor: color }}
                />
              ))}
            </div>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={onClose} className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg">
              Отмена
            </button>
            <button
              type="submit"
              disabled={saving || !form.name.trim()}
              className="px-4 py-2 gradient-primary text-white rounded-lg hover:opacity-90 disabled:opacity-50"
            >
              {mode === 'create' ? 'Создать' : 'Сохранить'}
            </button>
          </div>
        </form>
      </div>
    </dialog>
  );
}
