import { useState } from 'react';
import { Plus, Search, ShieldAlert } from 'lucide-react';
import toast from 'react-hot-toast';
import {
  usePanelUsers,
  useCreatePanelUser,
  useUpdatePanelUser,
  useDeletePanelUser,
  useResetPanelUserPassword,
  useResetUserTotp,
} from '../../api/users';
import type { PanelUser, PanelUserCreateRequest, PanelUserUpdateRequest } from '../../types';
import { getApiErrorMessage } from '../../utils/apiError';
import { useAuth } from '../../contexts/auth';
import { MIN_PASSWORD_LENGTH } from '../../components/users/roles';
import UsersTable from '../../components/users/UsersTable';
import UserFormModal from '../../components/users/UserFormModal';
import PasswordResetModal from '../../components/users/PasswordResetModal';
import ConfirmDeleteUserModal from '../../components/users/ConfirmDeleteUserModal';
import TotpResetModal from '../../components/users/TotpResetModal';

const EMPTY_CREATE: PanelUserCreateRequest = {
  username: '',
  email: '',
  password: '',
  fullName: '',
  enabled: true,
  roles: ['ROLE_VIEWER'],
};

export default function UsersPage() {
  const { user: currentUser } = useAuth();
  const [search, setSearch] = useState('');
  const [showModal, setShowModal] = useState(false);
  const [editing, setEditing] = useState<PanelUser | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<PanelUser | null>(null);
  const [resetTarget, setResetTarget] = useState<PanelUser | null>(null);
  /** Снятие второго фактора (TOTP) администратором — при утере телефона и кодов. */
  const [totpTarget, setTotpTarget] = useState<PanelUser | null>(null);
  const [createForm, setCreateForm] = useState<PanelUserCreateRequest>(EMPTY_CREATE);
  const [editForm, setEditForm] = useState<PanelUserUpdateRequest>({});

  const { data: users, isLoading } = usePanelUsers(search);
  const createMut = useCreatePanelUser();
  const updateMut = useUpdatePanelUser();
  const deleteMut = useDeletePanelUser();
  const resetMut = useResetPanelUserPassword();
  const resetTotpMut = useResetUserTotp();

  /** Своя учётная запись: сервер запрещает её удаление/отключение/разжалование. */
  const isSelf = (u: PanelUser) =>
    !!currentUser?.username && u.username.toLowerCase() === currentUser.username.toLowerCase();

  /**
   * Снятие второго фактора (TOTP) у выбранного пользователя.
   *
   * <p>Серверная часть закрыта ролью ADMIN, пишет аудит `AUTH_TOTP_RESET` и запрещает
   * сброс самому себе (для себя доступна только перепривязка — ADR-016 §6).
   */
  const handleResetTotp = async () => {
    if (!totpTarget) {
      return;
    }
    try {
      await resetTotpMut.mutateAsync(totpTarget.id);
      toast.success(`Второй фактор снят: ${totpTarget.username}`);
      setTotpTarget(null);
    } catch (error: unknown) {
      toast.error(getApiErrorMessage(error, 'Не удалось снять второй фактор'));
    }
  };

  const openCreate = () => {
    setCreateForm(EMPTY_CREATE);
    setEditForm({});
    setEditing(null);
    setShowModal(true);
  };

  const openEdit = (u: PanelUser) => {
    setEditing(u);
    setEditForm({ email: u.email, fullName: u.fullName ?? '', enabled: u.enabled, roles: u.roles });
    setShowModal(true);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      if (editing) {
        if (!editForm.roles || editForm.roles.length === 0) {
          return toast.error('Выберите хотя бы одну роль');
        }
        await updateMut.mutateAsync({ id: editing.id, data: editForm });
        toast.success('Пользователь обновлён');
      } else {
        if (!createForm.username.trim()) return toast.error('Введите имя пользователя');
        if (!createForm.email.trim()) return toast.error('Введите email');
        if (createForm.roles.length === 0) return toast.error('Выберите хотя бы одну роль');
        if (createForm.password.length < MIN_PASSWORD_LENGTH) {
          return toast.error(`Пароль: не менее ${MIN_PASSWORD_LENGTH} символов`);
        }
        await createMut.mutateAsync({
          ...createForm,
          fullName: createForm.fullName?.trim() || undefined,
        });
        toast.success('Пользователь создан');
      }
      setShowModal(false);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка сохранения пользователя'));
    }
  };

  const handleDelete = async () => {
    if (!deleteTarget) return;
    try {
      await deleteMut.mutateAsync(deleteTarget.id);
      toast.success('Пользователь удалён');
      setDeleteTarget(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка удаления'));
    }
  };

  const handleResetPassword = async (newPassword: string) => {
    if (!resetTarget) return;
    try {
      await resetMut.mutateAsync({ id: resetTarget.id, payload: { newPassword } });
      toast.success('Пароль изменён');
      setResetTarget(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка сброса пароля'));
    }
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="flex items-center justify-between mb-8">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Пользователи панели</h1>
          <p className="mt-2 text-sm text-gray-600">
            Учётные записи администраторов, операторов и наблюдателей. Раздел доступен только администратору.
          </p>
        </div>
        <button
          onClick={openCreate}
          className="inline-flex items-center px-4 py-2.5 gradient-primary text-white rounded-lg hover:opacity-90 text-sm font-medium"
        >
          <Plus className="w-4 h-4 mr-2" /> Добавить
        </button>
      </div>

      <div className="mb-6 relative max-w-md">
        <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
        <input
          type="text"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Поиск по логину, email или ФИО..."
          className="w-full pl-10 pr-4 py-2 border border-border rounded-lg focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500"
        />
      </div>

      {isLoading ? (
        <div className="text-center py-12 text-gray-500">Загрузка...</div>
      ) : (
        <UsersTable
          users={users ?? []}
          isSelf={isSelf}
          onEdit={openEdit}
          onResetPassword={setResetTarget}
          onResetTotp={setTotpTarget}
          onDelete={setDeleteTarget}
        />
      )}

      <div className="mt-4 flex items-start space-x-2 text-xs text-gray-400">
        <ShieldAlert className="h-4 w-4 mt-0.5" />
        <span>
          Пароли хранятся только как BCrypt-хеш и в журнал аудита не записываются.
          Последнего администратора нельзя удалить, отключить или лишить роли.
        </span>
      </div>

      {totpTarget && (
        <TotpResetModal
          username={totpTarget.username}
          resetting={resetTotpMut.isPending}
          onClose={() => setTotpTarget(null)}
          onConfirm={handleResetTotp}
        />
      )}

      {showModal && (
        <UserFormModal
          editing={editing}
          createForm={createForm}
          editForm={editForm}
          saving={createMut.isPending || updateMut.isPending}
          onClose={() => setShowModal(false)}
          onCreateChange={setCreateForm}
          onEditChange={setEditForm}
          onSubmit={handleSubmit}
        />
      )}

      {resetTarget && (
        <PasswordResetModal
          username={resetTarget.username}
          saving={resetMut.isPending}
          onClose={() => setResetTarget(null)}
          onSubmit={handleResetPassword}
        />
      )}

      {deleteTarget && (
        <ConfirmDeleteUserModal
          username={deleteTarget.username}
          deleting={deleteMut.isPending}
          onClose={() => setDeleteTarget(null)}
          onConfirm={handleDelete}
        />
      )}
    </div>
  );
}
