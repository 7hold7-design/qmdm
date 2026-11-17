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
 */
export default function ConfirmDeleteUserModal({
  username,
  deleting,
  onClose,
  onConfirm,
}: ConfirmDeleteUserModalProps) {
  return (
    <div className="fixed inset-0 bg-black/50 z-50 flex items-center justify-center p-4">
      <div className="bg-white rounded-2xl shadow-2xl w-full max-w-sm p-6">
        <h2 className="text-lg font-semibold text-gray-900 mb-2">Удалить пользователя?</h2>
        <p className="text-sm text-gray-600 mb-4">
          Учётная запись <strong>{username}</strong> будет удалена.
          Пользователь потеряет доступ к панели.
        </p>
        <div className="flex justify-end space-x-2">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg"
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
    </div>
  );
}
