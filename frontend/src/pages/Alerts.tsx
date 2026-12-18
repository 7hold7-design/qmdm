import { useId, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { ShieldAlert, CheckCircle2, CheckCheck, MapPinned, Filter, AlertTriangle } from 'lucide-react';
import { format } from 'date-fns';
import toast from 'react-hot-toast';
import { useAlerts, useAcknowledgeAlert, useAcknowledgeAllAlerts, useUnacknowledgedAlertCount } from '../api/alerts';
import { useModalDialog } from '../hooks/useModalDialog';
import { useGeofences } from '../api/geofences';
import { buildPointMapHref } from '../config/map';
import { useAuth } from '../contexts/auth';
import { getApiErrorMessage } from '../utils/apiError';
import { parseServerDate } from '../utils/date';
import type { Alert, AlertFilter } from '../types';
import { SEVERITY_CLS, SEVERITY_LABELS, TYPE_LABELS, ACK_OPTIONS, parseAck } from '../components/alerts/alertLabels';
import Collapsible from '../components/ui/Collapsible';

const PAGE_SIZE = 50;

/** Классы ячейки заголовка таблицы (как в остальных журналах панели). */
const TH_CLS = 'px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase';

/** Класс поля фильтра-селектора. */
const FILTER_FIELD_CLS =
  'px-3 py-2 border border-border rounded-lg text-sm focus:outline-none ' +
  'focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500';

const EMPTY_FILTER: AlertFilter = {
  type: '',
  severity: '',
  deviceId: '',
  geofenceId: '',
  acknowledged: undefined,
};

/**
 * Журнал оповещений (B2).
 *
 * Оповещения создаёт сервер при пересечении границ геозон; панель читает журнал
 * и подтверждает разбор инцидента. Подтверждение не удаляет запись: история событий
 * безопасности должна оставаться восстановимой (`04-security-mdm.md` §7).
 *
 * Обновление — по SSE-событию `alert.created` (см. `api/events.ts`), поэтому
 * собственный частый поллинг не нужен.
 */
export default function Alerts() {
  const { user } = useAuth();
  const canWrite = user?.roles?.some((r) => r !== 'ROLE_VIEWER') ?? false;

  /**
   * Предустановленный фильтр по зоне из URL (`/alerts?geofenceId=...`).
   * Переходы из раздела «Геозоны» открывают журнал уже отфильтрованным по
   * конкретной зоне — администратору не нужно искать её в списке заново.
   */
  const [searchParams] = useSearchParams();
  const initialGeofenceId = searchParams.get('geofenceId') ?? '';

  const [page, setPage] = useState(0);
  const [form, setForm] = useState<AlertFilter>(() => ({
    ...EMPTY_FILTER,
    geofenceId: initialGeofenceId,
  }));
  const [applied, setApplied] = useState<AlertFilter>(() => ({
    ...EMPTY_FILTER,
    geofenceId: initialGeofenceId,
  }));

  // Синхронизация URL → фильтр при уже открытом разделе: если администратор
  // переходит из «Геозон» на другую зону, компонент не перемонтируется, и без
  // этого блока фильтр остался бы прежним. Guard в рендере вместо эффекта
  // (`react-hooks/set-state-in-effect`) — как в `Devices.tsx`.
  const [prevGeofenceId, setPrevGeofenceId] = useState(initialGeofenceId);
  if (prevGeofenceId !== initialGeofenceId) {
    setPrevGeofenceId(initialGeofenceId);
    if (initialGeofenceId) {
      setForm((f) => ({ ...f, geofenceId: initialGeofenceId }));
      setApplied((a) => ({ ...a, geofenceId: initialGeofenceId }));
      setPage(0);
    }
  }

  const { data: zones } = useGeofences();
  const acknowledgeMut = useAcknowledgeAlert();

  // «Подтвердить все»: подтверждается ВЕСЬ журнал, поэтому счётчик берём глобальный
  // (тот же, что в бейдже навигации), а не число строк на странице — иначе подпись кнопки
  // обещала бы не то, что сделает сервер.
  const acknowledgeAllMut = useAcknowledgeAllAlerts();
  const unackCount = useUnacknowledgedAlertCount();
  const unacknowledged = unackCount.data ?? 0;
  const [confirmAllOpen, setConfirmAllOpen] = useState(false);
  const confirmAllTitleId = useId();
  // Подтверждение массовой операции — без «светлого отката»: случайный клик по фону
  // не должен подтверждать журнал (`04-security-mdm.md` §3).
  const confirmAllDialogRef = useModalDialog(() => setConfirmAllOpen(false), confirmAllOpen);

  const filter = useMemo<AlertFilter>(
    () => ({ ...applied, page, size: PAGE_SIZE }),
    [applied, page]
  );
  const { data, isLoading } = useAlerts(filter);

  const items: Alert[] = data?.content ?? [];
  const totalPages = data?.totalPages ?? 1;
  const totalItems = data?.totalElements ?? 0;

  const zoneName = (id?: string | null): string | null => {
    if (!id) return null;
    return zones?.find((z) => z.id === id)?.name ?? null;
  };

  const applyFilters = () => {
    setPage(0);
    setApplied(form);
  };

  const clearFilters = () => {
    setForm(EMPTY_FILTER);
    setApplied(EMPTY_FILTER);
    setPage(0);
  };

  const handleAcknowledge = async (alert: Alert) => {
    try {
      await acknowledgeMut.mutateAsync(alert.id);
      toast.success('Оповещение подтверждено');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось подтвердить оповещение'));
    }
  };

  const handleAcknowledgeAll = async () => {
    try {
      const count = await acknowledgeAllMut.mutateAsync();
      setConfirmAllOpen(false);
      toast.success(
        count > 0 ? `Подтверждено оповещений: ${count}` : 'Неподтверждённых оповещений не было'
      );
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось подтвердить оповещения'));
    }
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="flex flex-wrap items-start justify-between gap-4 mb-8">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Оповещения</h1>
          <p className="mt-2 text-sm text-gray-600">
            События пересечения границ геозон: кто вышел за периметр, когда и где.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {canWrite && (
            <button
              type="button"
              onClick={() => setConfirmAllOpen(true)}
              disabled={unacknowledged === 0 || acknowledgeAllMut.isPending}
              title={
                unacknowledged === 0
                  ? 'Неподтверждённых оповещений нет'
                  : 'Подтвердить все неподтверждённые оповещения журнала'
              }
              className="touch-target inline-flex items-center px-4 py-2 border border-border rounded-lg text-sm
                         text-gray-700 hover:bg-gray-50 disabled:opacity-50"
            >
              <CheckCheck className="w-4 h-4 mr-1.5" />
              Подтвердить все{unacknowledged > 0 ? ` (${unacknowledged})` : ''}
            </button>
          )}
          <Link
            to="/geofences"
            className="inline-flex items-center px-4 py-2 border border-border rounded-lg text-sm
                       text-gray-700 hover:bg-gray-50"
          >
            <MapPinned className="w-4 h-4 mr-1.5" />
            Управление геозонами
          </Link>
        </div>
      </div>

      <div className="bg-surface rounded-2xl shadow-sm border border-border">
        <Collapsible embedded title="Фильтры" icon={Filter} persistKey="alerts-filters" className="p-4 border-b border-border" defaultOpen>
        <div className="flex flex-wrap items-end gap-3">
          <FilterSelect
            label="Тип"
            value={form.type ?? ''}
            onChange={(v) => setForm({ ...form, type: v })}
            options={[
              { value: '', label: 'Все' },
              { value: 'GEOFENCE_ENTER', label: 'Вход в зону' },
              { value: 'GEOFENCE_EXIT', label: 'Выход из зоны' },
              { value: 'APP_SETTING_CHANGED', label: 'Изменение настройки приложения' },
            ]}
          />
          <FilterSelect
            label="Важность"
            value={form.severity ?? ''}
            onChange={(v) => setForm({ ...form, severity: v })}
            options={[
              { value: '', label: 'Все' },
              { value: 'INFO', label: 'Информация' },
              { value: 'WARNING', label: 'Предупреждение' },
              { value: 'CRITICAL', label: 'Критично' },
            ]}
          />
          <FilterSelect
            label="Зона"
            value={form.geofenceId ?? ''}
            onChange={(v) => setForm({ ...form, geofenceId: v })}
            options={[
              { value: '', label: 'Все' },
              ...(zones ?? []).map((z) => ({ value: z.id ?? '', label: z.name })),
            ]}
          />
          <FilterSelect
            label="Состояние"
            value={form.acknowledged === undefined ? '' : String(form.acknowledged)}
            onChange={(v) => setForm({ ...form, acknowledged: parseAck(v) })}
            options={ACK_OPTIONS}
          />

          <div>
            <label className="block text-xs font-medium text-gray-600 mb-1">Устройство</label>
            <input
              type="text"
              value={form.deviceId ?? ''}
              onChange={(e) => setForm({ ...form, deviceId: e.target.value })}
              placeholder="deviceId"
              className={FILTER_FIELD_CLS + ' w-44'}
            />
          </div>

          <button
            type="button"
            onClick={applyFilters}
            className="px-4 py-2 gradient-primary text-white rounded-lg hover:opacity-90 text-sm font-medium"
          >
            Применить
          </button>
          <button
            type="button"
            onClick={clearFilters}
            className="px-3 py-2 text-sm border border-border rounded-lg hover:bg-gray-50"
          >
            Сбросить
          </button>
          {/* Кнопки «Обновить» нет: оповещения приходят событием `alert.created`
              (+ страховочный polling в `useAlerts`). */}
        </div>
        </Collapsible>

        {isLoading ? (
          <div className="py-12 text-center text-gray-500">Загрузка...</div>
        ) : items.length === 0 ? (
          <div className="py-12 text-center text-gray-500">
            <ShieldAlert className="w-10 h-10 mx-auto mb-3 text-gray-300" />
            <p className="text-sm">Оповещений нет</p>
          </div>
        ) : (
          <div className="rt-wrap">
                          <div className="rt-scroll">
<table className="rt min-w-full">
              <caption className="sr-only">Оповещения</caption>
              <thead className="bg-gray-50 border-b border-border">
                <tr>
                  <th scope="col" className={TH_CLS}>Время</th>
                  <th scope="col" className={TH_CLS}>Событие</th>
                  <th scope="col" className={TH_CLS}>Важность</th>
                  <th scope="col" className={TH_CLS}>Устройство</th>
                  <th scope="col" className={TH_CLS}>Зона</th>
                  <th scope="col" className={TH_CLS}>Координаты</th>
                  <th scope="col" className={TH_CLS}>Состояние</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {items.map((row) => {
                  const created = parseServerDate(row.createdAt);
                  const severityCls =
                    SEVERITY_CLS[row.severity] ?? 'bg-gray-50 text-gray-700 ring-gray-600/20';
                  const zone = row.geofenceName ?? zoneName(row.geofenceId);

                  return (
                    <tr key={row.id} className="hover:bg-gray-50/50">
                      <td data-label="Время" className="px-4 py-3 text-sm text-gray-600 whitespace-nowrap">
                        {created ? format(created, 'dd.MM.yyyy HH:mm:ss') : '—'}
                        {row.ts ? (
                          <span className="block text-[11px] text-gray-400">
                            точка: {format(new Date(row.ts), 'dd.MM.yyyy HH:mm:ss')}
                          </span>
                        ) : null}
                      </td>
                      <td data-label="Событие" className="px-4 py-3 text-sm font-medium text-gray-900">
                        {TYPE_LABELS[row.type] ?? row.type}
                        {row.message ? (
                          <span className="block text-xs font-normal text-gray-500">{row.message}</span>
                        ) : null}
                      </td>
                      <td data-label="Важность" className="px-4 py-3">
                        <span
                          className={`inline-flex items-center px-2 py-0.5 rounded-md text-[11px]
                                      font-semibold ring-1 ring-inset ${severityCls}`}
                        >
                          {SEVERITY_LABELS[row.severity] ?? row.severity}
                        </span>
                      </td>
                      <td data-label="Устройство" className="px-4 py-3 text-sm font-mono text-gray-600">{row.deviceId}</td>
                      <td data-label="Зона" className="px-4 py-3 text-sm text-gray-600">
                        {zone ?? '—'}
                        {!row.geofenceName ? (
                          <span className="block text-[11px] text-gray-400">зона удалена</span>
                        ) : null}
                      </td>
                      <td data-label="Координаты" className="px-4 py-3 text-xs font-mono text-gray-600 whitespace-nowrap">
                        {row.lat != null && row.lon != null ? (
                          <a
                            href={buildPointMapHref(row.lat, row.lon, row.deviceId, '/alerts')}
                            className="inline-flex items-center text-indigo-600 dark:text-indigo-300 hover:underline"
                          >
                            {row.lat.toFixed(5)}, {row.lon.toFixed(5)}
                          </a>
                        ) : (
                          '—'
                        )}
                      </td>
                      <td data-label="Состояние" className="px-4 py-3">
                        <AckCell
                          alert={row}
                          canWrite={canWrite}
                          pending={acknowledgeMut.isPending}
                          onAcknowledge={handleAcknowledge}
                        />
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
              </div>
          </div>
        )}

        {items.length > 0 && (
          <div className="flex items-center justify-between px-4 py-3 border-t border-border">
            <p className="text-sm text-gray-500">
              Всего записей: {totalItems}. Страница {page + 1} из {Math.max(1, totalPages)}
            </p>
            <div className="flex space-x-2">
              <button
                type="button"
                onClick={() => setPage((p) => Math.max(0, p - 1))}
                disabled={page === 0}
                className="px-3 py-1.5 text-sm border border-border rounded-lg disabled:opacity-40 hover:bg-gray-50"
              >
                Назад
              </button>
              <button
                type="button"
                onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))}
                disabled={page >= totalPages - 1}
                className="px-3 py-1.5 text-sm border border-border rounded-lg disabled:opacity-40 hover:bg-gray-50"
              >
                Вперёд
              </button>
            </div>
          </div>
        )}
      </div>

      <div className="mt-4 flex items-start space-x-2 text-xs text-gray-400">
        <ShieldAlert className="h-4 w-4 mt-0.5" />
        <span>Подтверждение не удаляет оповещение: история событий безопасности сохраняется.</span>
      </div>

      {/* Массовое подтверждение — нативный `<dialog>` (техдолг №28). «Светлый откат» выключен:
          случайный клик по фону не должен подтверждать журнал (`04-security-mdm.md` §3);
          автофокус — на безопасном действии («Отмена»). */}
      <dialog
        ref={confirmAllDialogRef}
        className="modal-dialog is-card max-w-md w-full p-6"
        aria-labelledby={confirmAllTitleId}
      >
        <div className="flex items-start gap-3 mb-4">
          <div className="p-2 bg-amber-50 dark:bg-amber-500/10 rounded-lg flex-shrink-0">
            <AlertTriangle className="h-5 w-5 text-amber-600 dark:text-amber-400" />
          </div>
          <div>
            <h3 id={confirmAllTitleId} className="text-lg font-semibold text-gray-900">
              Подтвердить все оповещения?
            </h3>
            <p className="text-sm text-gray-600 mt-2">
              Будут подтверждены все неподтверждённые оповещения журнала
              {unacknowledged > 0 ? ` — ${unacknowledged} шт.` : ''} — не только на текущей
              странице; фильтры на это действие не влияют. Записи не удаляются: история событий
              безопасности сохраняется.
            </p>
          </div>
        </div>
        <div className="flex justify-end gap-2">
          <button
            type="button"
            autoFocus
            onClick={() => setConfirmAllOpen(false)}
            disabled={acknowledgeAllMut.isPending}
            className="touch-target px-4 py-2 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
          >
            Отмена
          </button>
          <button
            type="button"
            onClick={() => void handleAcknowledgeAll()}
            disabled={acknowledgeAllMut.isPending}
            className="touch-target px-4 py-2 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 text-sm font-medium disabled:opacity-50"
          >
            {acknowledgeAllMut.isPending ? 'Подтверждение…' : 'Подтвердить все'}
          </button>
        </div>
      </dialog>
    </div>
  );
}

interface FilterOption {
  value: string;
  label: string;
}

interface FilterSelectProps {
  label: string;
  value: string;
  options: FilterOption[];
  onChange: (value: string) => void;
}

/** Селект фильтра журнала (единый вид полей фильтрации). */
function FilterSelect({ label, value, options, onChange }: FilterSelectProps) {
  return (
    <div>
      <label className="block text-xs font-medium text-gray-600 mb-1">{label}</label>
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className={FILTER_FIELD_CLS}
      >
        {options.map((o) => (
          <option key={`${o.value}|${o.label}`} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
    </div>
  );
}

interface AckCellProps {
  alert: Alert;
  canWrite: boolean;
  pending: boolean;
  onAcknowledge: (alert: Alert) => Promise<void>;
}

/**
 * Ячейка состояния разбора оповещения: кнопка подтверждения (только для
 * OPERATOR/ADMIN) либо отметка о том, кто и когда подтвердил.
 */
function AckCell({ alert, canWrite, pending, onAcknowledge }: AckCellProps) {
  if (alert.acknowledged) {
    const at = parseServerDate(alert.acknowledgedAt);
    return (
      <span className="inline-flex items-center text-xs text-green-700 dark:text-green-300">
        <CheckCircle2 className="h-3.5 w-3.5 mr-1" />
        {alert.acknowledgedBy ? `подтвердил ${alert.acknowledgedBy}` : 'подтверждено'}
        {at ? <span className="ml-1 text-gray-400">{format(at, 'dd.MM HH:mm')}</span> : null}
      </span>
    );
  }

  if (!canWrite) {
    return <span className="text-xs text-gray-500">не подтверждено</span>;
  }

  return (
    <button
      type="button"
      onClick={() => void onAcknowledge(alert)}
      disabled={pending}
      className="px-2.5 py-1 text-xs border border-border rounded-lg hover:bg-gray-50 disabled:opacity-50"
    >
      Подтвердить
    </button>
  );
}
