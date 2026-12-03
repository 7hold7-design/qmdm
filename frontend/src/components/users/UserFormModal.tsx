import { useId } from 'react';
import type React from 'react';
import { X } from 'lucide-react';
import type { PanelUser, PanelUserCreateRequest, PanelUserUpdateRequest } from '../../types';
import { ROLE_OPTIONS, MIN_PASSWORD_LENGTH, USER_FIELD_CLS, USER_CHECKBOX_CLS } from './roles';
import { useModalDialog } from '../../hooks/useModalDialog';

interface UserFormModalProps {
  /** {@code null} — создание новой учётной записи; иначе — редактирование. */
  editing: PanelUser | null;
  createForm: PanelUserCreateRequest;
  editForm: PanelUserUpdateRequest;
  saving: boolean;
  onClose: () => void;
  onCreateChange: (value: PanelUserCreateRequest) => void;
  onEditChange: (value: PanelUserUpdateRequest) => void;
  onSubmit: (e: React.FormEvent) => void;
}

/**
 * Общая форма создания/изменения учётной записи панели.
 *
 * При создании доступны логин и пароль; при изменении — только email/ФИО/роли/флаг
 * (логин неизменяем, пароль меняется отдельным сбросом — как и в Java DTO).
 */
export default function UserFormModal({
  editing,
  createForm,
  editForm,
  saving,
  onClose,
  onCreateChange,
  onEditChange,
  onSubmit,
}: UserFormModalProps) {
  const roles = editing ? (editForm.roles ?? []) : createForm.roles;
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);

  const toggleRole = (role: string) => {
    const next = roles.includes(role) ? roles.filter((r) => r !== role) : [...roles, role];
    if (editing) {
      onEditChange({ ...editForm, roles: next });
    } else {
      onCreateChange({ ...createForm, roles: next });
    }
  };

  return (
    <dialog ref={dialogRef} className="modal-dialog is-card max-w-md" aria-labelledby={titleId}>
      <div className="flex items-center justify-between p-5 border-b border-gray-100">
          <h2 id={titleId} className="text-lg font-semibold text-gray-900">
            {editing ? 'Изменить пользователя' : 'Новый пользователь'}
          </h2>
          <button onClick={() => dialogRef.current?.close()} className="p-1 hover:bg-gray-100 rounded">
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <form onSubmit={onSubmit} className="p-5 space-y-4">
          {editing ? (
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Логин</label>
              <input
                type="text"
                value={editing.username}
                disabled
                className={`${USER_FIELD_CLS} bg-gray-50 text-gray-500`}
              />
              <p className="mt-1 text-xs text-gray-400">Логин неизменяем.</p>
            </div>
          ) : (
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">
                Логин <span className="text-red-500 dark:text-red-400">*</span>
              </label>
              <input
                type="text"
                value={createForm.username}
                onChange={(e) => onCreateChange({ ...createForm, username: e.target.value })}
                className={USER_FIELD_CLS}
                autoFocus
                placeholder="operator1"
              />
            </div>
          )}

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">
              Email <span className="text-red-500 dark:text-red-400">*</span>
            </label>
            <input
              type="email"
              value={editing ? (editForm.email ?? '') : createForm.email}
              onChange={(e) =>
                editing
                  ? onEditChange({ ...editForm, email: e.target.value })
                  : onCreateChange({ ...createForm, email: e.target.value })
              }
              className={USER_FIELD_CLS}
            />
          </div>

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">ФИО</label>
            <input
              type="text"
              value={editing ? (editForm.fullName ?? '') : (createForm.fullName ?? '')}
              onChange={(e) =>
                editing
                  ? onEditChange({ ...editForm, fullName: e.target.value })
                  : onCreateChange({ ...createForm, fullName: e.target.value })
              }
              className={USER_FIELD_CLS}
            />
          </div>

          {!editing && (
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">
                Пароль <span className="text-red-500 dark:text-red-400">*</span>
              </label>
              <input
                type="password"
                value={createForm.password}
                onChange={(e) => onCreateChange({ ...createForm, password: e.target.value })}
                className={USER_FIELD_CLS}
                autoComplete="new-password"
              />
              <p className="mt-1 text-xs text-gray-400">Не менее {MIN_PASSWORD_LENGTH} символов.</p>
            </div>
          )}

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-2">
              Роли <span className="text-red-500 dark:text-red-400">*</span>
            </label>
            <div className="space-y-2">
              {ROLE_OPTIONS.map((opt) => (
                <label
                  key={opt.value}
                  className="flex items-center space-x-2 text-sm text-gray-700 cursor-pointer"
                >
                  <input
                    type="checkbox"
                    checked={roles.includes(opt.value)}
                    onChange={() => toggleRole(opt.value)}
                    className={USER_CHECKBOX_CLS}
                  />
                  <span>{opt.label}</span>
                </label>
              ))}
            </div>
          </div>

          <label className="flex items-center space-x-2 text-sm text-gray-700 cursor-pointer">
            <input
              type="checkbox"
              checked={editing ? (editForm.enabled ?? true) : (createForm.enabled ?? true)}
              onChange={(e) =>
                editing
                  ? onEditChange({ ...editForm, enabled: e.target.checked })
                  : onCreateChange({ ...createForm, enabled: e.target.checked })
              }
              className={USER_CHECKBOX_CLS}
            />
            <span>Учётная запись активна</span>
          </label>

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
              disabled={saving}
              className="px-4 py-2 gradient-primary text-white rounded-lg hover:opacity-90 disabled:opacity-50"
            >
              {editing ? 'Сохранить' : 'Создать'}
            </button>
          </div>
        </form>
    </dialog>
  );
}
