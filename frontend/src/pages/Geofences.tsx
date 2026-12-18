import { useId, useState } from 'react';
import type React from 'react';
import { Link } from 'react-router';
import { Plus, Search, Edit2, Trash2, MapPinned, BellRing } from 'lucide-react';
import toast from 'react-hot-toast';
import {
  useGeofences,
  useCreateGeofence,
  useUpdateGeofence,
  useDeleteGeofence,
} from '../api/geofences';
import { useUnacknowledgedAlertCount } from '../api/alerts';
import GeofenceFormModal from '../components/geofence/GeofenceFormModal';
import { useModalDialog } from '../hooks/useModalDialog';
import { getApiErrorMessage } from '../utils/apiError';
import { useAuth } from '../contexts/auth';
import type { Geofence, GeofenceKind } from '../types';
import { isDangerousAction } from '../utils/geofenceActions';

/** Пустое значение формы: круг 500 м в Алматы — рабочий дефолт для быстрой пробы. */
const EMPTY_FORM: Geofence = {
  name: '',
  description: '',
  kind: 'CIRCLE',
  centerLat: 43.238949,
  centerLon: 76.889709,
  radiusM: 500,
  points: [],
  groupId: null,
  configurationId: null,
  enabled: true,
  actions: [],
  allowDangerousActions: false,
};

const KIND_LABEL: Record<GeofenceKind, string> = {
  CIRCLE: 'Круг',
  POLYGON: 'Полигон',
};

const geometrySummary = (z: Geofence): string => {
  if (z.kind === 'CIRCLE') {
    if (z.centerLat == null || z.centerLon == null) return 'центр не задан';
    return `${z.centerLat.toFixed(4)}, ${z.centerLon.toFixed(4)} · ${z.radiusM ?? 0} м`;
  }
  return `вершин: ${z.points?.length ?? 0}`;
};

/** Краткая сводка действий зоны для таблицы: сколько и есть ли среди них опасные. */
const actionsSummary = (z: Geofence): string => {
  const actions = z.actions ?? [];
  if (actions.length === 0) return '— только оповещение';
  // `newServerUrl` целевой конфигурации в списке неизвестен — считаем по типу/команде
  // (наиболее частый случай); точную проверку делает сервер при сохранении.
  const dangerous = actions.filter((a) => isDangerousAction(a)).length;
  return dangerous > 0
    ? `действий: ${actions.length}, опасных: ${dangerous}`
    : `действий: ${actions.length}`;
};

/**
 * Страница «Геозоны» (B2): правила geo-fencing, за пересечением которых следит сервер.
 *
 * Зоны создаются здесь, а оповещения формирует backend при обработке координат
 * устройства (`GeofenceMonitorService`) — панель только управляет правилами и
 * показывает журнал (`pages/Alerts.tsx`).
 *
 * Права: чтение — все роли, изменение/удаление — `device:write`/`device:delete`
 * (проверяется на сервере, в UI скрываем кнопки для наблюдателя).
 */
export default function Geofences() {
  const { user } = useAuth();
  const canWrite = user?.roles?.some((r) => r !== 'ROLE_VIEWER') ?? false;
  // Опасные действия в зоне разрешены только ADMIN (флаг зоны + серверная проверка).
  const isAdmin = user?.roles?.includes('ROLE_ADMIN') ?? false;

  const [search, setSearch] = useState('');
  const [showModal, setShowModal] = useState(false);
  const [editing, setEditing] = useState<Geofence | null>(null);
  const [form, setForm] = useState<Geofence>(EMPTY_FORM);
  const [deleteTarget, setDeleteTarget] = useState<Geofence | null>(null);

  // Подтверждение удаления геозоны — нативный `<dialog>` (техдолг №28): «светлый откат»
  // выключен (случайный клик по фону не должен удалять зону), фокус — на «Отмена».
  const deleteTitleId = useId();
  const deleteDialogRef = useModalDialog(() => setDeleteTarget(null), deleteTarget !== null);

  const { data: zones, isLoading } = useGeofences();
  const { data: unacknowledged } = useUnacknowledgedAlertCount();
  const createMut = useCreateGeofence();
  const updateMut = useUpdateGeofence();
  const deleteMut = useDeleteGeofence();

  const saving = createMut.isPending || updateMut.isPending;

  const filtered = (zones ?? []).filter((z) => {
    const q = search.trim().toLowerCase();
    if (!q) return true;
    return z.name.toLowerCase().includes(q) || (z.description ?? '').toLowerCase().includes(q);
  });

  const openCreate = () => {
    setEditing(null);
    setForm(EMPTY_FORM);
    setShowModal(true);
  };

  const openEdit = (z: Geofence) => {
    setEditing(z);
    setForm({
      ...z,
      points: z.points ?? [],
      actions: z.actions ?? [],
      allowDangerousActions: z.allowDangerousActions ?? false,
    });
    setShowModal(true);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.name.trim()) {
      toast.error('Введите название зоны');
      return;
    }
    try {
      if (editing?.id) {
        await updateMut.mutateAsync({ id: editing.id, data: form });
        toast.success('Геозона обновлена');
      } else {
        await createMut.mutateAsync(form);
        toast.success('Геозона создана');
      }
      setShowModal(false);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка сохранения геозоны'));
    }
  };

  const handleDelete = async () => {
    if (!deleteTarget?.id) return;
    try {
      await deleteMut.mutateAsync(deleteTarget.id);
      toast.success('Геозона удалена');
      setDeleteTarget(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка удаления геозоны'));
    }
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="flex flex-wrap items-start justify-between gap-4 mb-8">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Геозоны</h1>
          <p className="mt-2 text-sm text-gray-600">
            Области контроля: сервер сравнивает координаты устройств с этими зонами и создаёт
            оповещение при входе или выходе.
          </p>
        </div>
        <Link
          to="/alerts"
          className="inline-flex items-center px-4 py-2 border border-border rounded-lg text-sm
                     text-gray-700 hover:bg-gray-50"
        >
          <BellRing className="w-4 h-4 mr-1.5" />
          Журнал оповещений
          {unacknowledged ? (
            <span className="ml-2 inline-flex items-center px-2 py-0.5 rounded-full text-[11px]
                             font-semibold bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-1 ring-inset ring-red-600/20">
              {unacknowledged}
            </span>
          ) : null}
        </Link>
      </div>

      <div className="bg-surface rounded-2xl shadow-sm border border-border">
        <div className="flex flex-wrap items-center gap-3 p-4 border-b border-border">
          <div className="relative flex-1 min-w-[12rem]">
            <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Поиск по названию или описанию"
              className="w-full pl-10 pr-4 py-2 border border-border rounded-lg focus:outline-none
                         focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500 text-sm"
            />
          </div>
          {/* Кнопки «Обновить» нет: список обновляет Live (SSE `alert.created`/`audit.created`),
              плюс глобальная кнопка в шапке. */}
          {canWrite && (
            <button
              type="button"
              onClick={openCreate}
              className="inline-flex items-center px-4 py-2 gradient-primary text-white rounded-lg
                         hover:opacity-90 text-sm font-medium"
            >
              <Plus className="w-4 h-4 mr-1.5" />
              Новая геозона
            </button>
          )}
        </div>

        {isLoading ? (
          <div className="py-12 text-center text-gray-500">Загрузка...</div>
        ) : filtered.length === 0 ? (
          <div className="py-12 text-center text-gray-500">
            <MapPinned className="w-10 h-10 mx-auto mb-3 text-gray-300" />
            <p className="text-sm">
              {zones?.length ? 'Ничего не найдено по фильтру' : 'Геозоны ещё не заданы'}
            </p>
          </div>
        ) : (
          <div
            className="rt-wrap"
            tabIndex={0}
            role="region"
            aria-label="Таблица геозон"
          >
                          <div className="rt-scroll">
<table className="rt min-w-full">
              <caption className="sr-only">Таблица геозон</caption>
              <thead className="bg-gray-50 border-b border-border">
                <tr>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Название</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Тип</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Геометрия</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Область</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Правила</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Статус</th>
                  <th scope="col" className="px-4 py-3 text-right text-xs font-semibold text-gray-500 uppercase">Действия</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {filtered.map((z) => (
                  <tr key={z.id} className="hover:bg-gray-50/50">
                    <td data-label="Название" className="px-4 py-3">
                      <p className="text-sm font-medium text-gray-900">{z.name}</p>
                      {z.description ? (
                        <p className="text-xs text-gray-500 truncate max-w-xs">{z.description}</p>
                      ) : null}
                    </td>
                    <td data-label="Тип" className="px-4 py-3 text-sm text-gray-600">
                      {KIND_LABEL[z.kind] ?? z.kind}
                    </td>
                    <td data-label="Геометрия" className="px-4 py-3 text-xs font-mono text-gray-600">
                      {geometrySummary(z)}
                    </td>
                    <td data-label="Область" className="px-4 py-3 text-xs text-gray-500">
                      {z.groupId || z.configurationId ? 'Часть парка' : 'Весь парк'}
                    </td>
                    <td data-label="Правила" className="px-4 py-3 text-xs text-gray-600">
                      {actionsSummary(z)}
                    </td>
                    <td data-label="Статус" className="px-4 py-3">
                      <span
                        className={`inline-flex items-center px-2 py-0.5 rounded-md text-[11px] font-semibold
                                    ring-1 ring-inset ${
                                      z.enabled
                                        ? 'bg-green-50 dark:bg-green-500/10 text-green-700 dark:text-green-300 ring-green-600/20'
                                        : 'bg-gray-100 text-gray-600 ring-gray-600/20'
                                    }`}
                      >
                        {z.enabled ? 'Активна' : 'Выключена'}
                      </span>
                    </td>
                    <td className="px-4 py-3 text-right whitespace-nowrap rt-actions">
                      {/* Иконки действий: в покое нейтральные (серые), при наведении — свой тон.
                          Приглушение (как в «Приложениях») здесь НЕ применяется: серый и так не
                          создаёт цветового шума, а понижение прозрачности увело бы контраст ниже 3:1. */}
                      <div className="flex items-center justify-end gap-1">
                        {/* Переход к журналу по конкретной зоне — чтение, доступно всем ролям. */}
                        <Link
                          to={`/alerts?geofenceId=${encodeURIComponent(z.id ?? '')}`}
                          className="row-action row-action-bell touch-target"
                          title="Оповещения по этой зоне"
                        >
                          <BellRing className="h-4 w-4" />
                        </Link>
                        {canWrite && (
                          <>
                            <button
                              type="button"
                              onClick={() => openEdit(z)}
                              className="row-action row-action-edit touch-target"
                              title="Изменить"
                            >
                              <Edit2 className="h-4 w-4" />
                            </button>
                            <button
                              type="button"
                              onClick={() => setDeleteTarget(z)}
                              className="row-action row-action-delete touch-target"
                              title="Удалить"
                            >
                              <Trash2 className="h-4 w-4" />
                            </button>
                          </>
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

      {showModal && (
        <GeofenceFormModal
          editing={editing}
          value={form}
          onChange={setForm}
          saving={saving}
          onClose={() => setShowModal(false)}
          onSubmit={handleSubmit}
          isAdmin={isAdmin}
        />
      )}

      {deleteTarget && (
        <dialog
          ref={deleteDialogRef}
          className="modal-dialog is-card max-w-sm p-6"
          aria-labelledby={deleteTitleId}
        >
          <h2 id={deleteTitleId} className="text-lg font-semibold text-gray-900 mb-2">Удалить геозону?</h2>
          <p className="text-sm text-gray-600 mb-4">
            Зона <strong>{deleteTarget.name}</strong> будет удалена. Сервер прекратит
            формировать оповещения по ней.
          </p>
          <p className="text-xs text-gray-500 mb-4">
            Журнал уже созданных оповещений сохранится — история событий безопасности
            не удаляется.
          </p>
          <div className="flex justify-end space-x-2">
            <button
              type="button"
              onClick={() => setDeleteTarget(null)}
              className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg"
              autoFocus
            >
              Отмена
            </button>
            <button
              type="button"
              onClick={handleDelete}
              disabled={deleteMut.isPending}
              className="px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 disabled:opacity-50"
            >
              Удалить
            </button>
          </div>
        </dialog>
      )}
    </div>
  );
}
