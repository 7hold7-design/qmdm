import { Edit2, Trash2, KeyRound, ShieldCheck, ShieldAlert, ShieldOff, Users } from 'lucide-react';
import type { PanelUser } from '../../types';
import { ROLE_LABELS, ROLE_CLS } from './roles';

interface UsersTableProps {
  users: PanelUser[];
  /** Является ли запись текущим пользователем (запрет удаления себя). */
  isSelf: (user: PanelUser) => boolean;
  onEdit: (user: PanelUser) => void;
  onResetPassword: (user: PanelUser) => void;
  /** Снятие второго фактора (только для учётных записей с включённой 2FA, не для себя). */
  onResetTotp: (user: PanelUser) => void;
  onDelete: (user: PanelUser) => void;
}

/** Таблица учётных записей панели (презентационный компонент). */
export default function UsersTable({
  users,
  isSelf,
  onEdit,
  onResetPassword,
  onResetTotp,
  onDelete,
}: UsersTableProps) {
  if (users.length === 0) {
    return (
      <div className="text-center py-12 bg-surface rounded-xl border border-border">
        <Users className="w-12 h-12 mx-auto mb-3 text-gray-300" />
        <p className="text-gray-500">Пользователи не найдены</p>
      </div>
    );
  }

  return (
    <div className="bg-surface rounded-xl border border-border overflow-hidden">
      <div className="rt-wrap">
                  <div className="rt-scroll">
<table className="rt min-w-full divide-y divide-border">
          <caption className="sr-only">Пользователи панели</caption>
          <thead className="bg-gray-50">
            <tr>
              <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Пользователь</th>
              <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Роли</th>
              <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Состояние</th>
              <th scope="col" className="px-4 py-3 text-right text-xs font-semibold text-gray-500 uppercase">Действия</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border">
            {users.map((u) => (
              <tr key={u.id} className="hover:bg-gray-50/50 transition-colors">
                <td data-label="Пользователь" className="px-4 py-3">
                  <div className="flex items-center space-x-3">
                    <div className="w-9 h-9 rounded-full gradient-primary flex items-center justify-center text-white text-sm font-semibold flex-shrink-0">
                      {u.username.charAt(0).toUpperCase()}
                    </div>
                    <div className="min-w-0">
                      <p className="text-sm font-medium text-gray-900">
                        {u.username}
                        {isSelf(u) && (
                          <span className="ml-2 text-[11px] font-semibold text-indigo-600 dark:text-indigo-300">(вы)</span>
                        )}
                      </p>
                      <p className="text-xs text-gray-500 truncate">{u.email}</p>
                      {u.fullName && <p className="text-xs text-gray-400 truncate">{u.fullName}</p>}
                    </div>
                  </div>
                </td>
                <td data-label="Роли" className="px-4 py-3">
                  <div className="flex flex-wrap gap-1">
                    {u.roles.map((r) => (
                      <span
                        key={r}
                        className={`inline-flex items-center px-2 py-0.5 rounded-md text-[11px] font-semibold ring-1 ring-inset ${
                          ROLE_CLS[r] ?? 'bg-gray-50 text-gray-700 ring-gray-600/20'
                        }`}
                      >
                        {ROLE_LABELS[r] ?? r}
                      </span>
                    ))}
                    {/* Бейдж второго фактора (этап 2 TOTP): видно, у кого включена 2FA. */}
                    <span
                      className={`inline-flex items-center px-2 py-0.5 rounded-md text-[11px] font-semibold ring-1 ring-inset ${
                        u.totpEnabled
                          ? 'bg-emerald-50 text-emerald-700 ring-emerald-600/20 dark:bg-emerald-500/10 dark:text-emerald-300 dark:ring-emerald-500/30'
                          : 'bg-amber-50 text-amber-700 ring-amber-600/20 dark:bg-amber-500/10 dark:text-amber-300 dark:ring-amber-500/30'
                      }`}
                      title={u.totpEnabled
                        ? 'Второй фактор (TOTP) включён'
                        : 'Второй фактор не настроен (для администратора обязателен при следующем входе)'}
                    >
                      2FA {u.totpEnabled ? 'вкл' : 'выкл'}
                    </span>
                  </div>
                </td>
                <td data-label="Состояние" className="px-4 py-3">
                  {u.enabled ? (
                    <span className="inline-flex items-center text-xs font-medium text-emerald-700 dark:text-emerald-300">
                      <ShieldCheck className="w-3.5 h-3.5 mr-1" /> Активен
                    </span>
                  ) : (
                    <span className="inline-flex items-center text-xs font-medium text-gray-500">
                      <ShieldAlert className="w-3.5 h-3.5 mr-1" /> Отключён
                    </span>
                  )}
                </td>
                <td className="px-4 py-3 rt-actions">
                  <div className="flex items-center justify-end gap-1">
                    <button
                      type="button"
                      onClick={() => onEdit(u)}
                      className="row-action row-action-edit touch-target"
                      title="Изменить"
                    >
                      <Edit2 className="w-4 h-4" />
                    </button>
                    <button
                      type="button"
                      onClick={() => onResetPassword(u)}
                      className="row-action row-action-key touch-target"
                      title="Сбросить пароль"
                    >
                      <KeyRound className="w-4 h-4" />
                    </button>
                    {/* Снятие второго фактора — путь спасения при утере телефона и кодов.
                        Показывается только когда 2FA действительно включена и не для себя
                        (себе сервер запрещает сброс: администратор обязан перепривязать). */}
                    {u.totpEnabled === true && !isSelf(u) && (
                      <button
                        type="button"
                        onClick={() => onResetTotp(u)}
                        className="row-action row-action-totp touch-target"
                        title="Снять второй фактор (TOTP)"
                      >
                        <ShieldOff className="w-4 h-4" />
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => onDelete(u)}
                      disabled={isSelf(u)}
                      className="row-action row-action-delete touch-target disabled:opacity-30"
                      title={isSelf(u) ? 'Нельзя удалить свою учётную запись' : 'Удалить'}
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
          </div>
      </div>
    </div>
  );
}
