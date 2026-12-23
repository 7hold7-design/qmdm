import { useMemo, useState } from 'react';
//import { useSearchParams } from 'react-router-dom';
import { useSearchParams } from 'react-router';
import { format } from 'date-fns';
import { Search, Trash2, X, Filter } from 'lucide-react';
import toast from 'react-hot-toast';
import { useDeviceLogs, usePurgeDeviceLogs, type DeviceLogEntry } from '../api/deviceLogs';
import { useDevices } from '../api/devices';
import { onEnterSubmit } from '../utils/keyboard';
import { toServerLocalIso } from '../utils/date';
import { useModalDialog } from '../hooks/useModalDialog';
import Collapsible from '../components/ui/Collapsible';
import SearchSelect, { type SearchSelectOption } from '../components/ui/SearchSelect';

const levelConfig: Record<number, { name: string; cls: string }> = {
  5: { name: 'VERBOSE', cls: 'bg-gray-100 text-gray-500 ring-gray-500/10' },
  4: { name: 'DEBUG',   cls: 'bg-cyan-100 dark:bg-cyan-500/15 text-cyan-700 dark:text-cyan-300 ring-cyan-500/20' },
  3: { name: 'INFO',    cls: 'bg-green-100 dark:bg-green-500/15 text-green-700 dark:text-green-300 ring-green-500/20' },
  2: { name: 'WARN',    cls: 'bg-amber-100 dark:bg-amber-500/15 text-amber-800 dark:text-amber-300 ring-amber-500/20' },
  1: { name: 'ERROR',   cls: 'bg-red-100 dark:bg-red-500/15 text-red-700 dark:text-red-300 ring-red-500/20' },
};


const getLevelBadge = (level: number) => {
  const cfg = levelConfig[level] ?? { name: `L${level}`, cls: 'bg-gray-100 text-gray-700 ring-gray-500/20' };
  return (
    <span className={`inline-flex items-center px-2 py-0.5 rounded-md text-[11px] font-semibold tracking-wide ring-1 ring-inset ${cfg.cls}`}>
      {cfg.name}
    </span>
  );
};

const emptyForm = {
  deviceNumber: '',
  level: '',          // ← один уровень
  packageId: '',
  search: '',
  fromTs: '',
  toTs: '',
};
type Form = typeof emptyForm;

const pickFromParams = (p: URLSearchParams): Form => ({
  deviceNumber: p.get('deviceNumber') ?? '',
  level: p.get('level') ?? '',
  packageId: p.get('packageId') ?? '',
  search: p.get('search') ?? '',
  fromTs: p.get('fromTs') ?? '',
  toTs: p.get('toTs') ?? '',
});
export default function DeviceLogs() {
  const [searchParams, setSearchParams] = useSearchParams();
  const { data: devices } = useDevices();
  const purge = usePurgeDeviceLogs();

  
  // Варианты выбора устройства: подпись содержит И имя, И ID. Нативный `<datalist>`
  // (<input list>) фильтрует варианты по подстроке, поэтому поиск работает и по имени,
  // и по номеру устройства (ID), а значение фильтра — точный `deviceId` (сервер сравнивает
  // `deviceNumber` на равенство).
  const deviceOptions = useMemo<SearchSelectOption[]>(() => [
    { value: '', label: 'Все устройства' },
    ...(devices ?? []).map((d) => ({
      value: d.deviceId,
      label: d.name && d.name !== d.deviceId ? `${d.name} (${d.deviceId})` : d.deviceId,
    })),
  ], [devices]);

  const [form, setForm] = useState<Form>(() => pickFromParams(searchParams));
  const [selectedLog, setSelectedLog] = useState<DeviceLogEntry | null>(null);

  // Просмотр полного сообщения лога — нативный `<dialog>` (техдолг №28). «Светлый откат»
  // сохранён: клик по фону закрывает окно (как было у прежнего оверлея) — `closedby="any"`
  // + fallback в хуке для браузеров без поддержки атрибута.
  const logDialogRef = useModalDialog(() => setSelectedLog(null), selectedLog !== null, true);

  const page = parseInt(searchParams.get('page') || '0', 10);
  const size = parseInt(searchParams.get('size') || '50', 10);
  const sort = searchParams.get('sort') || 'timestamp,desc';

     const filter = useMemo(() => {
  const levelRaw = searchParams.get('level');
  const level = levelRaw ? Number(levelRaw) : undefined;
  return {
    deviceNumber: searchParams.get('deviceNumber') || undefined,
    // Для точного уровня используем minLevel === maxLevel,
    // бэкенд поддерживает эти два параметра в DeviceLogFilter.
    minLevel: level,
    maxLevel: level,
    packageId: searchParams.get('packageId') || undefined,
    search: searchParams.get('search') || undefined,
    fromTs: searchParams.get('fromTs') ? new Date(searchParams.get('fromTs')!).getTime() : undefined,
    toTs: searchParams.get('toTs') ? new Date(searchParams.get('toTs')!).getTime() : undefined,
    page,
    size,
    sort,
  };
}, [searchParams, page, size, sort]);

  const { data, isLoading, refetch } = useDeviceLogs(filter);

  const applyFilters = () => {
    const next = new URLSearchParams();
    Object.entries(form).forEach(([k, v]) => { if (v) next.set(k, String(v)); });
    next.set('page', '0');
    next.set('size', String(size));
    next.set('sort', sort);
    setSearchParams(next);
  };

  const clearFilters = () => {
    setForm({ ...emptyForm });
    setSearchParams({ page: '0', size: String(size), sort });
  };

  const changePage = (newPage: number) => {
    const next = new URLSearchParams(searchParams);
    next.set('page', String(Math.max(0, Math.min(newPage, (data?.totalPages ?? 1) - 1))));
    setSearchParams(next);
  };

  const changeSize = (newSize: number) => {
    const next = new URLSearchParams(searchParams);
    next.set('size', String(newSize));
    next.set('page', '0');
    setSearchParams(next);
  };

  const handlePurge = async () => {
    if (!window.confirm('Удалить логи старше 30 дней? Действие необратимо.')) return;
    // `before` принимается сервером как `LocalDateTime` — отправляем «стенное» время
    // (`toServerLocalIso`), иначе `toISOString()` сдвинул бы порог на разницу зон.
    const before = toServerLocalIso(new Date(Date.now() - 30 * 24 * 60 * 60 * 1000));
    try {
      const res = await purge.mutateAsync({ before });
      toast.success(`Удалено записей: ${res.deleted}`);
      refetch();
    } catch {
      toast.error('Ошибка удаления логов');
    }
  };

  const formatTs = (ms: number) => {
    try { return format(new Date(ms), 'dd.MM.yyyy HH:mm:ss.SSS'); }
    catch { return String(ms); }
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      {/* Заголовок */}
      <div className="mb-8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Журнал устройств</h1>
          <p className="mt-2 text-sm text-gray-600">Логи, отправленные клиентами с устройств</p>
        </div>
        <div className="flex gap-2">
          {/* Отдельной кнопки «Обновить» нет намеренно: журнал обновляет Live
              (SSE `log.created`), плюс глобальная кнопка в шапке. */}
          <button
            onClick={handlePurge}
            className="inline-flex items-center px-4 py-2.5 bg-surface border border-red-200 dark:border-red-500/30 text-red-600 dark:text-red-300 rounded-lg font-medium hover:bg-red-50 dark:bg-red-500/10 shadow-sm"
          >
            <Trash2 className="w-4 h-4 mr-2" />
            Очистить старые
          </button>
        </div>
      </div>

      {/* Фильтры (сворачивается) */}
      <Collapsible title="Фильтры" icon={Filter} persistKey="device-logs-filters" className="mb-6" defaultOpen>
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
          <SearchSelect
            id="device-logs-device"
            label="Устройство"
            value={form.deviceNumber}
            options={deviceOptions}
            emptyPlaceholder="Все устройства"
            hint="Поиск по ID или имени"
            onChange={(deviceId) => setForm({ ...form, deviceNumber: deviceId })}
            labelClassName="block text-xs font-medium text-gray-500 uppercase tracking-wide mb-1"
            inputClassName="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5 bg-surface"
          />

          <div>
  <label className="block text-xs font-medium text-gray-500 uppercase tracking-wide mb-1">
    Уровень
  </label>
  <select
    value={form.level}
    onChange={(e) => setForm({ ...form, level: e.target.value })}
    className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5 bg-surface"
  >
    <option value="">Все уровни</option>
    <option value="5">VERBOSE</option>
    <option value="4">DEBUG</option>
    <option value="3">INFO</option>
    <option value="2">WARN</option>
    <option value="1">ERROR</option>
  </select>
</div>

          <div>
            <label className="block text-xs font-medium text-gray-500 uppercase tracking-wide mb-1">Пакет</label>
            <input
              type="text"
              value={form.packageId}
              onChange={(e) => setForm({ ...form, packageId: e.target.value })}
              placeholder="com.example.app"
              className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-gray-500 uppercase tracking-wide mb-1">С даты</label>
            <input
              type="datetime-local"
              value={form.fromTs}
              onChange={(e) => setForm({ ...form, fromTs: e.target.value })}
              className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-gray-500 uppercase tracking-wide mb-1">По дату</label>
            <input
              type="datetime-local"
              value={form.toTs}
              onChange={(e) => setForm({ ...form, toTs: e.target.value })}
              className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-gray-500 uppercase tracking-wide mb-1">Поиск по тексту</label>
            <div className="relative">
              <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400" />
              <input
                type="text"
                value={form.search}
                onChange={(e) => setForm({ ...form, search: e.target.value })}
                onKeyDown={(e) => onEnterSubmit(e, applyFilters)}
                placeholder="Подстрока в сообщении..."
                className="block w-full pl-9 rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5"
              />
            </div>
          </div>
        </div>
        <div className="flex justify-end gap-2 mt-4">
          <button
            onClick={clearFilters}
            className="px-4 py-2 bg-surface border border-border-strong text-gray-700 rounded-lg font-medium hover:bg-gray-50 text-sm"
          >
            Сбросить
          </button>
          <button
            onClick={applyFilters}
            className="px-6 py-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg font-medium text-sm shadow-sm"
          >
            Применить
          </button>
        </div>
      </Collapsible>

      {/* Таблица */}
      <div className="bg-surface rounded-xl shadow-sm border border-border overflow-hidden">
        {isLoading ? (
          <div className="flex justify-center items-center py-20">
            <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-indigo-600"></div>
            <span className="ml-3 text-gray-500">Загрузка...</span>
          </div>
        ) : !data || data.content.length === 0 ? (
          <div className="py-16 text-center">
            <p className="text-sm text-gray-500">Записей не найдено</p>
          </div>
        ) : (
          <div className="rt-wrap">
                          <div className="rt-scroll">
<table className="rt min-w-full divide-y divide-border">
              <caption className="sr-only">Журнал устройства</caption>
              <thead className="bg-gray-50">
                <tr>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-44">Время</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-24">Уровень</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-40">Устройство</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-48">Пакет</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Сообщение</th>
                </tr>
              </thead>
              <tbody className="bg-surface divide-y divide-border">
                {data.content.map((row) => (
                  <tr
                    key={row.id}
                    onClick={() => setSelectedLog(row)}
                    className="hover:bg-gray-50 cursor-pointer transition-colors"
                  >
                    <td data-label="Время" className="px-4 py-3 whitespace-nowrap text-xs text-gray-600 font-mono">
                      {formatTs(row.timestamp)}
                    </td>
                    <td data-label="Уровень" className="px-4 py-3 whitespace-nowrap">{getLevelBadge(row.logLevel)}</td>
                    <td data-label="Устройство" className="px-4 py-3 whitespace-nowrap text-sm text-gray-700 truncate max-w-[10rem]">
                      {row.deviceNumber}
                    </td>
                    <td data-label="Пакет" className="px-4 py-3 whitespace-nowrap text-xs text-gray-500 truncate max-w-[12rem]">
                      {row.packageId || '—'}
                    </td>
                    <td data-label="Сообщение" className="px-4 py-3 text-sm text-gray-800">
                      <span className="line-clamp-1">{row.message}</span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
              </div>
          </div>
        )}

        {/* Пагинация */}
        {data && data.totalElements > 0 && (
          <div className="flex flex-col sm:flex-row items-center justify-between gap-3 px-6 py-4 border-t border-border">
            <div className="text-sm text-gray-500">
              Всего: <span className="font-medium text-gray-800">{data.totalElements}</span>
              {' '}• Страница <span className="font-medium text-gray-800">{data.number + 1}</span> из {Math.max(1, data.totalPages)}
            </div>
            <div className="flex items-center gap-2">
              <select
                value={size}
                onChange={(e) => changeSize(parseInt(e.target.value, 10))}
                className="rounded-lg border border-border-strong text-sm px-2 py-1.5 bg-surface"
              >
                {[25, 50, 100, 200].map(n => <option key={n} value={n}>{n} / стр.</option>)}
              </select>
              <button
                onClick={() => changePage(0)}
                disabled={page === 0}
                className="px-3 py-1.5 text-sm border border-border-strong rounded-lg disabled:opacity-40 hover:bg-gray-50"
              >«</button>
              <button
                onClick={() => changePage(page - 1)}
                disabled={page === 0}
                className="px-3 py-1.5 text-sm border border-border-strong rounded-lg disabled:opacity-40 hover:bg-gray-50"
              >Назад</button>
              <button
                onClick={() => changePage(page + 1)}
                disabled={page + 1 >= data.totalPages}
                className="px-3 py-1.5 text-sm border border-border-strong rounded-lg disabled:opacity-40 hover:bg-gray-50"
              >Вперёд</button>
              <button
                onClick={() => changePage(data.totalPages - 1)}
                disabled={page + 1 >= data.totalPages}
                className="px-3 py-1.5 text-sm border border-border-strong rounded-lg disabled:opacity-40 hover:bg-gray-50"
              >»</button>
            </div>
          </div>
        )}
      </div>

      {/* Модалка полного сообщения */}
      {selectedLog && (
        <dialog
          ref={logDialogRef}
          className="modal-dialog max-w-3xl w-full"
          aria-label="Полное сообщение лога"
          closedby="any"
        >
          <div className="bg-surface rounded-xl shadow-xl max-h-[85vh] overflow-hidden flex flex-col">
            <div className="flex justify-between items-center px-6 py-4 border-b border-border">
              <div className="flex items-center gap-3">
                {getLevelBadge(selectedLog.logLevel)}
                <span className="text-sm text-gray-500 font-mono">{formatTs(selectedLog.timestamp)}</span>
              </div>
              <button onClick={() => setSelectedLog(null)} className="p-1 hover:bg-gray-100 rounded-lg">
                <X className="w-5 h-5 text-gray-500" />
              </button>
            </div>
            <div className="px-6 py-4 space-y-3 text-sm">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <div className="text-xs uppercase text-gray-400 font-semibold">Устройство</div>
                  <div className="text-gray-800 font-mono">{selectedLog.deviceNumber}</div>
                </div>
                <div>
                  <div className="text-xs uppercase text-gray-400 font-semibold">Пакет</div>
                  <div className="text-gray-800 font-mono">{selectedLog.packageId || '—'}</div>
                </div>
                <div>
                  <div className="text-xs uppercase text-gray-400 font-semibold">Принято сервером</div>
                  <div className="text-gray-700">{selectedLog.receivedAt ? format(new Date(selectedLog.receivedAt), 'dd.MM.yyyy HH:mm:ss') : '—'}</div>
                </div>
              </div>
              <div>
                <div className="text-xs uppercase text-gray-400 font-semibold mb-1">Сообщение</div>
                <pre className="bg-gray-900 dark:bg-slate-950 text-gray-100 dark:text-slate-100 rounded-lg p-4 text-xs overflow-auto max-h-[55vh] whitespace-pre-wrap break-words">
                  {selectedLog.message}
                </pre>
              </div>
            </div>
          </div>
        </dialog>
      )}
    </div>
  );
}
