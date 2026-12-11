import { useId } from 'react';
import { useModalDialog } from '../../hooks/useModalDialog';

interface TotpResetModalProps {
  username: string;
  resetting: boolean;
  onClose: () => void;
  onConfirm: () => void;
}

/**
 * Подтверждение снятия второго фактора (TOTP) у пользователя.
 *
 * <p><b>Зачем отдельное окно.</b> Это действие администратора «за другого» — путь спасения
 * при утере телефона **и** кодов восстановления (ADR-016 §3.5/§6). Оно необратимо для текущего
 * секрета, поэтому выполняется только с явным подтверждением и попадает в аудит
 * (`AUTH_TOTP_RESET`), а не «в один клик».
 *
 * <p>Для учётной записи с ролью ADMIN снятие означает <b>обязательную</b> повторную настройку
 * 2FA при следующем входе (`TOTP_SETUP_REQUIRED`) — об этом предупреждаем заранее.
 *
 * <p>Реализовано нативным `<dialog>`: браузер сам даёт inert-фон, удержание фокуса, top-layer
 * и закрытие по Esc/back-gesture. Первым в фокус ставится безопасное действие («Отмена»).
 */
export default function TotpResetModal({
  username,
  resetting,
  onClose,
  onConfirm,
}: TotpResetModalProps) {
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);

  return (
    <dialog ref={dialogRef} className="modal-dialog is-card max-w-md" aria-labelledby={titleId}>
      <div className="p-6">
        <h2 id={titleId} className="text-lg font-semibold text-gray-900 mb-2">
          Снять второй фактор (TOTP)?
        </h2>
        <p className="text-sm text-gray-600 mb-3">
          У пользователя <strong>{username}</strong> будут удалены секрет TOTP и все коды
          восстановления — он снова сможет входить только по паролю.
        </p>
        <p className="text-sm text-amber-700 dark:text-amber-300 mb-3">
          Для роли ADMIN второй фактор обязателен: при следующем входе панель потребует
          настроить его заново (QR-код и новые коды восстановления).
        </p>
        <p className="text-xs text-gray-500 mb-4">
          Событие записывается в журнал аудита. Используйте только при утере телефона
          и кодов восстановления.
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
            disabled={resetting}
            className="px-4 py-2 bg-amber-600 text-white rounded-lg hover:bg-amber-700 disabled:opacity-50"
          >
            Снять 2FA
          </button>
        </div>
      </div>
    </dialog>
  );
}
