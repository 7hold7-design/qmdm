import { useId } from 'react';
import { AlertTriangle, Trash2, X } from 'lucide-react';
import { useModalDialog } from '../../hooks/useModalDialog';
import type { Group } from '../../types';

interface DeleteGroupDialogProps {
  group: Group;
  saving: boolean;
  onClose: () => void;
  onConfirm: () => void;
}

/**
 * Удаление узла дерева.
 *
 * <p><b>Предупреждаем заранее, объясняем отказ.</b> Сервер не удаляет узел, в котором есть
 * подгруппы или устройства (`409`): молчаливая отвязка парка или каскадное удаление компаний —
 * это потеря структуры, а не «уборка». Поэтому если узел непустой, диалог не предлагает опасную
 * кнопку, а говорит, что сделать сначала. «Светлый откат» здесь намеренно выключен
 * (04-security-mdm.md §3: случайный клик по фону не должен решать судьбу узла).
 */
export default function DeleteGroupDialog({ group, saving, onClose, onConfirm }: DeleteGroupDialogProps) {
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);
  const childrenCount = group.children?.length ?? 0;
  const deviceCount = group.deviceCount ?? 0;
  const blocked = childrenCount > 0 || deviceCount > 0;

  return (
    <dialog ref={dialogRef} className="modal-dialog is-card max-w-md p-6" aria-labelledby={titleId}>
      <div className="bg-surface rounded-2xl shadow-2xl">
        <div className="flex items-center justify-between p-5 border-b border-border">
          <h2 id={titleId} className="text-lg font-semibold text-gray-900 inline-flex items-center">
            <Trash2 className="w-5 h-5 mr-2 text-red-500 dark:text-red-400" /> Удалить узел?
          </h2>
          <button onClick={onClose} className="p-1 hover:bg-gray-100 rounded" aria-label="Закрыть">
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <div className="p-5 space-y-4">
          {blocked ? (
            <>
              <p className="text-sm text-gray-700 inline-flex items-start gap-2">
                <AlertTriangle className="w-5 h-5 text-amber-500 dark:text-amber-400 shrink-0 mt-0.5" />
                <span>
                  Узел <strong>{group.name}</strong> не пустой:{' '}
                  {childrenCount > 0 && <>подгрупп — {childrenCount}; </>}
                  {deviceCount > 0 && <>устройств — {deviceCount}.</>} Удаление отклонено (409): сначала
                  перенесите устройства и подгруппы в другой узел.
                </span>
              </p>
              <div className="flex justify-end">
                <button type="button" onClick={onClose} className="px-4 py-2 bg-gray-900 dark:bg-slate-700 text-white rounded-lg hover:opacity-90">
                  Понятно
                </button>
              </div>
            </>
          ) : (
            <>
              <p className="text-sm text-gray-700">
                Узел <strong>{group.name}</strong> будет удалён. Действие необратимо.
              </p>
              <div className="flex justify-end gap-2">
                <button type="button" onClick={onClose} className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg">
                  Отмена
                </button>
                <button
                  type="button"
                  onClick={onConfirm}
                  disabled={saving}
                  className="px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 disabled:opacity-50"
                >
                  Удалить
                </button>
              </div>
            </>
          )}
        </div>
      </div>
    </dialog>
  );
}
