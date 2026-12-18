import { useId, useMemo, useState } from 'react';
import { useNavigate } from 'react-router';
import { Layers, Pencil, Plus, Search, Trash2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { useDeleteProfile, useProfiles } from '../api/profiles';
import ProfileToolsPanel from '../components/profiles/ProfileToolsPanel';
import { useAuth } from '../contexts/auth';
import { useModalDialog } from '../hooks/useModalDialog';
import { getApiErrorMessage } from '../utils/apiError';
import type { DeviceProfile } from '../types';

interface ConfirmDeleteProfileDialogProps {
  profile: DeviceProfile;
  onClose: () => void;
}

/**
 * Подтверждение удаления профиля — нативный `<dialog>` (гайд `dialog`).
 *
 * <p>Удаление меняет настройки <b>всех</b> устройств, где профиль назначен, поэтому окно
 * показывает, сколько это устройств: администратор должен понимать масштаб до нажатия.
 * «Светлый откат» (закрытие кликом по фону) <b>не</b> включён — случайный клик не должен
 * подтверждать удаление (`04-security-mdm.md` §3).
 */
function ConfirmDeleteProfileDialog({ profile, onClose }: ConfirmDeleteProfileDialogProps) {
  const deleteProfile = useDeleteProfile();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);
  const titleId = useId();

  const confirm = async () => {
    try {
      await deleteProfile.mutateAsync(profile.id);
      toast.success(`Профиль «${profile.name}» удалён`);
      onClose();
    } catch (error) {
      toast.error(getApiErrorMessage(error, 'Не удалось удалить профиль'));
    }
  };

  const affected = profile.deviceCount + profile.groupCount;

  return (
    <dialog ref={dialogRef} aria-labelledby={titleId} className="modal-dialog is-card max-w-lg w-full p-6">
      <h2 id={titleId} className="text-lg font-semibold text-gray-900">
        Удалить профиль «{profile.name}»?
      </h2>
      <p className="mt-2 text-sm text-gray-600">
        Профиль перестанет применяться: устройства получат значения конфигурации. Назначено на
        групп: {profile.groupCount}, устройств: {profile.deviceCount}
        {affected > 0 ? ' — всем им сразу уйдёт обновление конфигурации.' : '.'}
      </p>
      <div className="mt-4 flex justify-end gap-2">
        <button
          type="button"
          className="rounded-lg border border-gray-200 px-4 py-2 text-sm text-gray-700"
          onClick={onClose}
          autoFocus
        >
          Отмена
        </button>
        <button
          type="button"
          className="rounded-lg bg-red-600 px-4 py-2 text-sm font-medium text-white disabled:opacity-50"
          disabled={deleteProfile.isPending}
          onClick={confirm}
        >
          {deleteProfile.isPending ? 'Удаление…' : 'Удалить профиль'}
        </button>
      </div>
    </dialog>
  );
}

/**
 * Профили устройств (SOTI-подобная модель).
 *
 * <p>Профиль — набор настроек, который назначается на группу или на устройство и
 * <b>имеет приоритет над конфигурацией</b> (устройство &gt; более глубокая группа &gt;
 * порядок внутри уровня).
 */
export default function DeviceProfiles() {
  const navigate = useNavigate();
  const { data: profiles, isLoading, error } = useProfiles();
  const { user } = useAuth();
  const [search, setSearch] = useState('');
  const [toDelete, setToDelete] = useState<DeviceProfile | null>(null);

  const canWrite = Boolean(
    user?.roles?.some((role) => role === 'ROLE_ADMIN' || role === 'ROLE_OPERATOR'),
  );
  const isAdmin = Boolean(user?.roles?.some((role) => role === 'ROLE_ADMIN'));

  const query = search.trim().toLowerCase();
  const filtered = useMemo(
    () =>
      (profiles ?? []).filter(
        (profile) =>
          !query ||
          profile.name.toLowerCase().includes(query) ||
          (profile.description ?? '').toLowerCase().includes(query),
      ),
    [profiles, query],
  );

  if (isLoading) {
    return (
      <div className="flex justify-center items-center p-20 h-64">
        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-indigo-600"></div>
        <span className="ml-3 text-gray-500">Загрузка...</span>
      </div>
    );
  }

  if (error) {
    return (
      <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
        <div className="bg-red-50 dark:bg-red-500/10 border border-red-100 dark:border-red-500/20 text-red-700 dark:text-red-300 px-6 py-4 rounded-xl">
          Ошибка загрузки профилей
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Профили устройств</h1>
          <p className="mt-2 text-sm text-gray-600">
            Набор настроек, который назначается на группу или устройство и имеет приоритет над
            конфигурацией. Одно исключение — без копирования всей конфигурации.
          </p>
        </div>
        {canWrite && (
          <button
            type="button"
            onClick={() => navigate('/profiles/new')}
            className="bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center justify-center whitespace-nowrap"
          >
            <Plus className="w-5 h-5 mr-2" />
            Создать профиль
          </button>
        )}
      </div>

      <div className="mb-6">
        <ProfileToolsPanel canWrite={canWrite} isAdmin={isAdmin} />
      </div>

      <div className="bg-surface p-6 rounded-xl shadow-sm border border-border overflow-hidden">
        <div role="search" className="mb-4 max-w-md">
          <div className="relative">
            <Search
              className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400"
              aria-hidden="true"
            />
            <input
              type="search"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              placeholder="Поиск по названию или описанию…"
              aria-label="Поиск профилей"
              autoComplete="off"
              spellCheck={false}
              className="w-full pl-10 pr-9 py-2 border border-border-strong rounded-lg bg-surface text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500"
            />
          </div>
        </div>

        {filtered.length === 0 ? (
          <p className="py-8 text-center text-sm text-gray-500">
            {profiles && profiles.length > 0
              ? 'Ничего не найдено — измените запрос.'
              : 'Профилей пока нет. Профиль меняет только то, что в нём задано, — остальное берётся из конфигурации.'}
          </p>
        ) : (
          <div className="rt-wrap">
                          <div className="rt-scroll">
<table className="rt min-w-full text-sm">
              <caption className="sr-only">Профили устройств</caption>
              <thead>
                <tr className="text-left text-xs uppercase text-gray-500">
                  <th scope="col" className="px-3 py-2">Профиль</th>
                  <th scope="col" className="px-3 py-2">Переопределений</th>
                  <th scope="col" className="px-3 py-2">Групп</th>
                  <th scope="col" className="px-3 py-2">Устройств</th>
                  <th scope="col" className="px-3 py-2">Состояние</th>
                  <th scope="col" className="px-3 py-2 text-right">Действия</th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((profile) => (
                  <tr key={profile.id} className="border-t border-gray-100 hover:bg-gray-50/50 transition-colors">
                    <td data-label="Профиль" className="px-3 py-2">
                      <span className="flex items-center gap-2">
                        <Layers size={16} className="text-gray-400" aria-hidden="true" />
                        <span className="min-w-0">
                          <span className="block font-medium text-gray-800">
                            {profile.name}
                          </span>
                          {profile.description && (
                            <span className="block text-xs text-gray-500">
                              {profile.description}
                            </span>
                          )}
                        </span>
                      </span>
                    </td>
                    <td data-label="Переопределений" className="px-3 py-2 text-gray-700">
                      {Object.keys(profile.settings).length}
                    </td>
                    <td data-label="Групп" className="px-3 py-2 text-gray-700">{profile.groupCount}</td>
                    <td data-label="Устройств" className="px-3 py-2 text-gray-700">{profile.deviceCount}</td>
                    <td data-label="Состояние" className="px-3 py-2">
                      <span
                        className={
                          profile.enabled
                            ? 'rounded-full bg-emerald-50 px-2 py-0.5 text-xs text-emerald-700 dark:bg-emerald-500/10 dark:text-emerald-300'
                            : 'rounded-full bg-gray-100 px-2 py-0.5 text-xs text-gray-600'
                        }
                      >
                        {profile.enabled ? 'включён' : 'выключен'}
                      </span>
                    </td>
                    <td className="px-3 py-2 rt-actions">
                      <div className="flex items-center justify-end gap-1">
                        <button
                          type="button"
                          className="row-action row-action-edit touch-target"
                          aria-label={`Изменить профиль ${profile.name}`}
                          title="Изменить"
                          onClick={() => navigate(`/profiles/${profile.id}`)}
                        >
                          <Pencil className="w-4 h-4" />
                        </button>
                        {isAdmin && (
                          <button
                            type="button"
                            className="row-action row-action-delete touch-target"
                            aria-label={`Удалить профиль ${profile.name}`}
                            title="Удалить"
                            onClick={() => setToDelete(profile)}
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
              </div>
          </div>
        )}
      </div>

      {toDelete && (
        <ConfirmDeleteProfileDialog profile={toDelete} onClose={() => setToDelete(null)} />
      )}
    </div>
  );
}
