import { useId, useState } from 'react';
import { FolderInput, X } from 'lucide-react';
import GroupSelect from '../GroupSelect';
import { useModalDialog } from '../../hooks/useModalDialog';
import type { Group } from '../../types';
import { groupPathLabel, parentCandidates } from '../../utils/groupTree';

interface MoveGroupDialogProps {
  group: Group;
  groups: readonly Group[];
  saving: boolean;
  onClose: () => void;
  /** `null` — перенос в корень (узел становится компанией верхнего уровня). */
  onSubmit: (parentId: string | null) => void;
}

/**
 * Перемещение узла в дереве.
 *
 * <p>Список кандидатов заранее исключает сам узел и его потомков: сервер такую операцию
 * отклонит (`400`, «нельзя перенести узел внутрь собственного потомка»), но панель не должна
 * предлагать заведомо невозможный выбор — иначе администратор считает, что «не работает».
 */
export default function MoveGroupDialog({ group, groups, saving, onClose, onSubmit }: MoveGroupDialogProps) {
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);
  const [parentId, setParentId] = useState<string | null>(group.parentId ?? null);
  const candidates = parentCandidates(groups, group.id);
  const unchanged = (group.parentId ?? null) === (parentId ?? null);

  return (
    <dialog ref={dialogRef} className="modal-dialog is-card max-w-md p-6" aria-labelledby={titleId}>
      <div className="bg-surface rounded-2xl shadow-2xl">
        <div className="flex items-center justify-between p-5 border-b border-border">
          <h2 id={titleId} className="text-lg font-semibold text-gray-900 inline-flex items-center">
            <FolderInput className="w-5 h-5 mr-2 text-indigo-500 dark:text-indigo-400" /> Переместить узел
          </h2>
          <button onClick={onClose} className="p-1 hover:bg-gray-100 rounded" aria-label="Закрыть">
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <div className="p-5 space-y-4">
          <p className="text-sm text-gray-600">
            Узел: <strong>{group.name}</strong>
            <br />
            <span className="text-xs text-gray-500">Сейчас: {groupPathLabel(group, groups)}</span>
          </p>

          <div>
            <label htmlFor={`${titleId}-parent`} className="block text-sm font-medium text-gray-700 mb-1">
              Новый родитель
            </label>
            <GroupSelect
              id={`${titleId}-parent`}
              groups={candidates}
              value={parentId}
              onChange={setParentId}
              emptyLabel="— в корень (отдельная компания) —"
            />
            <p className="text-xs text-gray-500 mt-1">
              Себя и свои подгруппы выбрать нельзя: перенос внутрь собственного потомка создал бы цикл.
            </p>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={onClose} className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg">
              Отмена
            </button>
            <button
              type="button"
              onClick={() => onSubmit(parentId)}
              disabled={saving || unchanged}
              className="px-4 py-2 gradient-primary text-white rounded-lg hover:opacity-90 disabled:opacity-50"
            >
              Переместить
            </button>
          </div>
        </div>
      </div>
    </dialog>
  );
}
