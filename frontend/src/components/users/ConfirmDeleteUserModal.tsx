import { useId } from 'react';
import { useModalDialog } from '../../hooks/useModalDialog';

interface ConfirmDeleteUserModalProps {
  username: string;
  deleting: boolean;
  onClose: () => void;
  onConfirm: () => void;
}

/**
 * Подтверждение удаления учётной записи.
 *
 * Удаление администратора — операция с высоким риском (потеря доступа к панели),
 * поэтому подтверждение вынесено в отдельное явное окно, а не «в один клик».
 *
 * Реализовано нативным `<dialog>`: браузер сам даёт inert-фон, удержание фокуса,
 * top-layer и закрытие по Esc/back-gesture. Подтверждение **не отменяется** —
 * требование `04-security-mdm.md` первично, форма вторична: `closedby` оставлен
 * по умолчанию (`closerequest`), а первым в фокус ставится безопасное действие
 * («Отмена»), чтобы случайный Enter не удалил учётную запись.
 */
export default function ConfirmDeleteUserModal({
  username,
  deleting,
  onClose,
  onConfirm,
}: ConfirmDeleteUserModalProps) {
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);

  return (
    <dialog ref={dialogRef} className="modal-dialog is-card max-w-sm" aria-labelledby={titleId}>
      <div className="p-6">
        <h2 id={titleId} className="text-lg font-semibold text-gray-900 mb-2">
          Удалить пользователя?
        </h2>
        <p className="text-sm text-gray-600 mb-4">
          Учётная запись <strong>{username}</strong> будет удалена.
          Пользователь потеряет доступ к панели.
        </p>
        <div className="flex justify-end space-x-2">
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg"
            autoFocus
          >
            Отмена
          </button>
          <button
            type="button"
            onClick={onConfirm}
            disabled={deleting}
            className="px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 disabled:opacity-50"
          >
            Удалить
          </button>
        </div>
      </div>
    </dialog>
  );
}
