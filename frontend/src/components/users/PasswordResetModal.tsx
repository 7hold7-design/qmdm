import { useId, useState } from 'react';
import { X, KeyRound } from 'lucide-react';
import { USER_FIELD_CLS, MIN_PASSWORD_LENGTH } from './roles';
import { useModalDialog } from '../../hooks/useModalDialog';

interface PasswordResetModalProps {
  /** Логин учётной записи, для которой выполняется сброс. */
  username: string;
  saving: boolean;
  onClose: () => void;
  /** Получает новый пароль (в открытом виде — только здесь и до отправки). */
  onSubmit: (newPassword: string) => void;
}

/**
 * Сброс пароля учётной записи. Значение не сохраняется в состоянии родителя
 * (кроме передачи наверх) и нигде не логируется.
 */
export default function PasswordResetModal({
  username,
  saving,
  onClose,
  onSubmit,
}: PasswordResetModalProps) {
  const [password, setPassword] = useState('');
  const [repeat, setRepeat] = useState('');
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);

  const tooShort = password.length < MIN_PASSWORD_LENGTH;
  const mismatch = password !== repeat;

  return (
    <dialog ref={dialogRef} className="modal-dialog is-card max-w-sm p-6" aria-labelledby={titleId}>
      <div className="bg-surface rounded-2xl shadow-2xl">
        <div className="flex items-center justify-between p-5 border-b border-border">
          <h2 id={titleId} className="text-lg font-semibold text-gray-900 inline-flex items-center">
            <KeyRound className="w-5 h-5 mr-2 text-amber-500 dark:text-amber-400" /> Сброс пароля
          </h2>
          <button onClick={() => dialogRef.current?.close()} className="p-1 hover:bg-gray-100 rounded">
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (tooShort || mismatch) return;
            onSubmit(password);
          }}
          className="p-5 space-y-4"
        >
          <p className="text-sm text-gray-600">
            Новый пароль для <strong>{username}</strong>.
          </p>

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Новый пароль</label>
            <input
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className={USER_FIELD_CLS}
              autoComplete="new-password"
              autoFocus
            />
          </div>

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Повторите пароль</label>
            <input
              type="password"
              value={repeat}
              onChange={(e) => setRepeat(e.target.value)}
              className={USER_FIELD_CLS}
              autoComplete="new-password"
            />
          </div>

          {tooShort && password.length > 0 && (
            <p className="text-xs text-amber-600 dark:text-amber-300">Не менее {MIN_PASSWORD_LENGTH} символов.</p>
          )}
          {!tooShort && mismatch && repeat.length > 0 && (
            <p className="text-xs text-red-600 dark:text-red-300">Пароли не совпадают.</p>
          )}

          <div className="flex justify-end space-x-2 pt-2">
            <button
              type="button"
              onClick={() => dialogRef.current?.close()}
              className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg"
            >
              Отмена
            </button>
            <button
              type="submit"
              disabled={saving || tooShort || mismatch}
              className="px-4 py-2 gradient-primary text-white rounded-lg hover:opacity-90 disabled:opacity-50"
            >
              Сбросить
            </button>
          </div>
        </form>
      </div>
    </dialog>
  );
}
