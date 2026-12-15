import { useEffect, useId, useMemo, useState } from 'react';
import { format, formatDistanceToNow } from 'date-fns';
import { ru } from 'date-fns/locale';
import toast from 'react-hot-toast';
import {
  Send, X, AlertTriangle, Plus, MessageSquare, FilterX,
} from 'lucide-react';
import { usePushHistory, useSendPush } from '../api/push';
import { useDevices } from '../api/devices';
import { useConfigurations } from '../api/configurations';
import { useGroups } from '../api/groups';
import GroupSelect from '../components/GroupSelect';
import { parseServerDate } from '../utils/date';
import { getApiErrorMessage } from '../utils/apiError';
import { useModalDialog } from '../hooks/useModalDialog';
import type { PushMessageType, Device, Configuration, Group } from '../types';

const PAGE_SIZE = 20;

const PUSH_TYPES: PushMessageType[] = [
  'configUpdated', 'runApp', 'uninstallApp', 'deleteFile',
  'deleteDir', 'purgeDir', 'permissiveMode', 'runCommand', 'reboot',
];

const TYPE_HINTS: Record<PushMessageType, { placeholder: string; template?: string }> = {
  configUpdated:  { placeholder: 'Пустое поле' },
  runApp:         { placeholder: '{"pkg": "app.package.id"}', template: '{"pkg": "app.package.id"}' },
  uninstallApp:   { placeholder: '{"pkg": "app.package.id"}', template: '{"pkg": "app.package.id"}' },
  deleteFile:     { placeholder: '{"path": "/path/to/file"}', template: '{"path": "/path/to/file"}' },
  deleteDir:      { placeholder: '{"path": "/path/to/dir"}', template: '{"path": "/path/to/dir"}' },
  purgeDir:       { placeholder: '{"path": "/path/to/dir", "recursive": "1"}', template: '{"path": "/path/to/dir", "recursive": "1"}' },
  permissiveMode: { placeholder: 'Пустое поле' },
  runCommand:     { placeholder: '{"command": "shell command"}', template: '{"command": "shell command"}' },
  reboot:         { placeholder: 'Пустое поле' },
};

const getStatusInfo = (status: string) => {
  switch (status) {
    case 'SENT':    return { text: 'Отправлено', cls: 'bg-blue-50 dark:bg-blue-500/10 text-blue-700 dark:text-blue-300 ring-1 ring-inset ring-blue-600/20' };
    case 'FAILED':  return { text: 'Ошибка',     cls: 'bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-1 ring-inset ring-red-600/20' };
    case 'PENDING': return { text: 'Ожидает',    cls: 'bg-yellow-50 dark:bg-yellow-500/10 text-yellow-700 dark:text-yellow-300 ring-1 ring-inset ring-yellow-600/20' };
    default:        return { text: status,       cls: 'bg-gray-50 text-gray-700 ring-1 ring-inset ring-gray-600/20' };
  }
};

export default function PushMessages() {
  const emptyFilters = {
    deviceId: '',
    pushType: '',
    payload: '',
    status: '',
    dateFrom: '',
    dateTo: '',
  };
  const [page, setPage] = useState(0);
  const [filters, setFilters] = useState(emptyFilters);
  const [debouncedFilters, setDebouncedFilters] = useState(emptyFilters);
  const [modalOpen, setModalOpen] = useState(false);
  const hasActiveFilters = Object.values(filters).some((v) => v !== '');

  useEffect(() => {
    const t = setTimeout(() => setDebouncedFilters(filters), 300);
    return () => clearTimeout(t);
  }, [filters]);

  const queryParams: import('../api/push').PushHistoryQuery = {
    page, size: PAGE_SIZE,
    deviceId: debouncedFilters.deviceId || undefined,
    pushType: debouncedFilters.pushType || undefined,
    payload: debouncedFilters.payload || undefined,
    status: debouncedFilters.status || undefined,
    dateFrom: debouncedFilters.dateFrom || undefined,
    dateTo: debouncedFilters.dateTo || undefined,
  };

  const { data: pageData, isLoading } = usePushHistory(queryParams);
  const { data: devices = [] } = useDevices();
  const { data: configurations = [] } = useConfigurations();
  const { data: groups = [] } = useGroups();
  const sendPush = useSendPush();

  const totalPages = pageData?.totalPages ?? 1;
  const safePage = Math.min(page, Math.max(0, totalPages - 1));
  const items = pageData?.content ?? [];
  const total = pageData?.totalElements ?? 0;
  const rangeFrom = total > 0 ? safePage * PAGE_SIZE + 1 : 0;
  const rangeTo = Math.min((safePage + 1) * PAGE_SIZE, total);

  // Сброс страницы при смене фильтров/общего числа — guard в рендере вместо эффектов.
  const filtersSignature = JSON.stringify(debouncedFilters);
  const resetSignature = `${filtersSignature}|${total}`;
  const [prevResetSignature, setPrevResetSignature] = useState(resetSignature);
  if (prevResetSignature !== resetSignature) {
    setPrevResetSignature(resetSignature);
    setPage(0);
  }

  if (isLoading) {
    return (
      <div className="flex justify-center items-center p-20 h-64">
        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-indigo-600"></div>
        <span className="ml-3 text-gray-500">Загрузка...</span>
      </div>
    );
  }

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Push-сообщения</h1>
          <p className="mt-2 text-sm text-gray-600">
            История отправленных push-сообщений и ручная отправка устройству
          </p>
        </div>
        <div className="flex items-center space-x-3">
          {hasActiveFilters && (
            <button
              onClick={() => {
                setFilters(emptyFilters);
                setDebouncedFilters(emptyFilters);
                setPage(0);
              }}
              className="inline-flex items-center px-3 py-2 text-sm text-red-600 dark:text-red-300 hover:text-red-800 dark:text-red-300 border border-red-200 dark:border-red-500/30 hover:border-red-400 rounded-lg font-medium transition-colors"
              title="Сбросить все фильтры"
            >
              <FilterX className="w-4 h-4 mr-1.5" />
              Сбросить
            </button>
          )}
          {/* Кнопки «Обновить» нет: история обновляется Live (SSE `push.created`). */}
          <button
            onClick={() => setModalOpen(true)}
            className="bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center justify-center whitespace-nowrap"
          >
            <Plus className="w-5 h-5 mr-2" />
            Новое сообщение
          </button>
        </div>
      </div>

      <div className="bg-surface p-6 rounded-xl shadow-sm border border-border overflow-hidden">
        {items.length === 0 ? (
          <div className="py-16 text-center">
            <div className="mx-auto w-12 h-12 bg-gray-100 rounded-xl flex items-center justify-center mb-4">
              {hasActiveFilters
                ? <FilterX className="w-6 h-6 text-gray-400" />
                : <MessageSquare className="w-6 h-6 text-gray-400" />}
            </div>
            <h3 className="text-sm font-semibold text-gray-800 mb-1">
              {hasActiveFilters ? 'Ничего не найдено' : 'Список пуст'}
            </h3>
            <p className="text-sm text-gray-500 mb-4">
              {hasActiveFilters
                ? 'Попробуйте изменить условия фильтра.'
                : 'У вас пока нет отправленных push-сообщений.'}
            </p>
            {hasActiveFilters ? (
              <button
                onClick={() => { setFilters(emptyFilters); setDebouncedFilters(emptyFilters); setPage(0); }}
                className="text-indigo-600 dark:text-indigo-300 hover:text-indigo-800 dark:text-indigo-300 font-medium text-sm"
              >
                Сбросить фильтры →
              </button>
            ) : (
              <button
                onClick={() => setModalOpen(true)}
                className="text-indigo-600 dark:text-indigo-300 hover:text-indigo-800 dark:text-indigo-300 font-medium text-sm transition-colors"
              >
                Отправить первое сообщение →
              </button>
            )}
          </div>
        ) : (
          <>
            {/* Горизонтальная прокрутка внутри контейнера (WCAG 1.4.10, гайд
                `responsive-table`) — иначе таблица вылезала за экран телефона. */}
            <div
              className="bg-surface shadow-sm rounded-lg rt-wrap"
              tabIndex={0}
              role="region"
              aria-label="История push-сообщений"
            >
                              <div className="rt-scroll">
<table className="rt min-w-full divide-y divide-border">
                <caption className="sr-only">История push-сообщений</caption>
                <thead className="bg-gray-50 rt-filters">
                  <tr>
                    <th scope="col" className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Дата</th>
                    <th scope="col" className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Устройство</th>
                    <th scope="col" className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Тип</th>
                    <th scope="col" className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Payload</th>
                    <th scope="col" className="px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Статус</th>
                  </tr>
                  <tr className="bg-surface border-b border-border">
                    <th scope="col" className="px-3 py-2 font-normal">
                      <div className="flex items-center gap-1">
                        <input
                          type="date"
                          value={filters.dateFrom}
                          onChange={(e) => setFilters((f) => ({ ...f, dateFrom: e.target.value }))}
                          placeholder="с"
                          className="w-[110px] rounded-md border border-border-strong text-xs px-2 py-1 focus:border-indigo-500 focus:ring-indigo-500"
                          title="Дата с"
                        />
                        <input
                          type="date"
                          value={filters.dateTo}
                          onChange={(e) => setFilters((f) => ({ ...f, dateTo: e.target.value }))}
                          placeholder="по"
                          className="w-[110px] rounded-md border border-border-strong text-xs px-2 py-1 focus:border-indigo-500 focus:ring-indigo-500"
                          title="Дата по"
                        />
                      </div>
                    </th>
                    <th scope="col" className="px-3 py-2 font-normal">
                      <input
                        type="text"
                        value={filters.deviceId}
                        onChange={(e) => setFilters((f) => ({ ...f, deviceId: e.target.value }))}
                        placeholder="Поиск по ID…"
                        className="w-full rounded-md border border-border-strong text-xs px-2 py-1 focus:border-indigo-500 focus:ring-indigo-500"
                      />
                    </th>
                    <th scope="col" className="px-3 py-2 font-normal">
                      <select
                        value={filters.pushType}
                        onChange={(e) => setFilters((f) => ({ ...f, pushType: e.target.value }))}
                        className="w-full rounded-md border border-border-strong text-xs px-2 py-1 bg-surface focus:border-indigo-500 focus:ring-indigo-500"
                      >
                        <option value="">Все типы</option>
                        {PUSH_TYPES.map((t) => <option key={t} value={t}>{t}</option>)}
                      </select>
                    </th>
                    <th scope="col" className="px-3 py-2 font-normal">
                      <input
                        type="text"
                        value={filters.payload}
                        onChange={(e) => setFilters((f) => ({ ...f, payload: e.target.value }))}
                        placeholder="Поиск по payload…"
                        className="w-full rounded-md border border-border-strong text-xs px-2 py-1 focus:border-indigo-500 focus:ring-indigo-500"
                      />
                    </th>
                    <th scope="col" className="px-3 py-2 font-normal">
                      <select
                        value={filters.status}
                        onChange={(e) => setFilters((f) => ({ ...f, status: e.target.value }))}
                        className="w-full rounded-md border border-border-strong text-xs px-2 py-1 bg-surface focus:border-indigo-500 focus:ring-indigo-500"
                      >
                        <option value="">Все</option>
                        <option value="PENDING">Ожидает</option>
                        <option value="SENT">Отправлено</option>
                        <option value="FAILED">Ошибка</option>
                      </select>
                    </th>
                  </tr>
                </thead>
                <tbody className="bg-surface divide-y divide-border">
                  {items.map((item) => {
                    const statusInfo = getStatusInfo(item.status);
                    return (
                      <tr key={item.id} className="group hover:bg-gray-50/50 transition-colors duration-150">
                        <td data-label="Дата" className="px-3 py-4 whitespace-nowrap text-sm text-gray-500">
                          {(() => {
                            const d = parseServerDate(item.createdAt);
                            if (!d) return '—';
                            return (
                              <>
                                <div className="text-gray-900 font-medium">
                                  {format(d, 'dd.MM.yyyy HH:mm:ss')}
                                </div>
                                <div className="text-xs text-gray-400">
                                  {formatDistanceToNow(d, { addSuffix: true, locale: ru })}
                                </div>
                              </>
                            );
                          })()}
                        </td>
                        <td data-label="Устройство" className="px-3 py-4 whitespace-nowrap text-sm">
                          <code className="text-xs font-medium text-gray-900">{item.deviceId}</code>
                        </td>
                        <td data-label="Тип" className="px-3 py-4 whitespace-nowrap text-sm text-gray-500">
                          <code className="text-xs">{item.pushType}</code>
                        </td>
                        <td data-label="Payload" className="px-3 py-4 text-sm text-gray-500 max-w-xs">
                          <span className="block truncate" title={item.payload ?? ''}>
                            {item.payload
                              ? <code className="text-xs">{item.payload}</code>
                              : <span className="italic text-gray-400">—</span>}
                          </span>
                        </td>
                        <td data-label="Статус" className="px-3 py-4 whitespace-nowrap">
                          <span className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium ${statusInfo.cls}`}>
                            {statusInfo.text}
                          </span>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
                </div>
            </div>

            {total > 0 && (
              <div className="flex items-center justify-between mt-4 pt-4 border-t border-border">
                <span className="text-xs text-gray-500">{rangeFrom}–{rangeTo} из {total}</span>
                <div className="flex items-center space-x-1">
                  <button
                    type="button" onClick={() => setPage(0)} disabled={safePage === 0}
                    className="px-2 py-1 text-sm rounded-md border border-border text-gray-600 hover:bg-gray-50 disabled:opacity-40"
                  >«</button>
                  <button
                    type="button" onClick={() => setPage((p) => Math.max(0, p - 1))} disabled={safePage === 0}
                    className="px-2 py-1 text-sm rounded-md border border-border text-gray-600 hover:bg-gray-50 disabled:opacity-40"
                  >‹</button>
                  <span className="px-3 py-1 text-sm font-medium text-gray-700">{safePage + 1} / {totalPages}</span>
                  <button
                    type="button" onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))} disabled={safePage >= totalPages - 1}
                    className="px-2 py-1 text-sm rounded-md border border-border text-gray-600 hover:bg-gray-50 disabled:opacity-40"
                  >›</button>
                  <button
                    type="button" onClick={() => setPage(totalPages - 1)} disabled={safePage >= totalPages - 1}
                    className="px-2 py-1 text-sm rounded-md border border-border text-gray-600 hover:bg-gray-50 disabled:opacity-40"
                  >»</button>
                </div>
              </div>
            )}
          </>
        )}
      </div>

      {modalOpen && (
        <SendPushModal
          devices={devices}
          configurations={configurations}
          groups={groups}
          onClose={() => setModalOpen(false)}
          onSend={async (req) => {
            const res = await sendPush.mutateAsync(req);
            toast.success(`Отправлено на ${res.sent} устройств(о)`);
            setModalOpen(false);
          }}
        />
      )}
    </div>
  );
}

// ==================== Модалка ====================

interface SendPushModalProps {
  devices: Device[];
  configurations: Configuration[];
  groups: Group[];
  onClose: () => void;
  onSend: (req: import('../types').AdminPushRequest) => Promise<void>;
}

function SendPushModal({ devices, configurations, groups, onClose, onSend }: SendPushModalProps) {
  const [target, setTarget] = useState<'DEVICE' | 'CONFIGURATION' | 'GROUP' | 'ALL'>('DEVICE');
  const [deviceQuery, setDeviceQuery] = useState('');
  const [deviceId, setDeviceId] = useState('');
  const [showDeviceDropdown, setShowDeviceDropdown] = useState(false);
  const [configurationId, setConfigurationId] = useState('');
  const [groupId, setGroupId] = useState('');
  const [messageType, setMessageType] = useState<PushMessageType>('configUpdated');
  const [payload, setPayload] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Форма push-сообщения — нативный `<dialog>` (техдолг №28). «Светлый откат» выключен:
  // форма с введёнными данными не должна теряться от случайного клика по фону.
  const titleId = useId();
  const dialogRef = useModalDialog(onClose);

  // Синхронизация payload с шаблоном типа сообщения — guard в рендере вместо эффекта.
  const [prevMessageType, setPrevMessageType] = useState(messageType);
  if (prevMessageType !== messageType) {
    setPrevMessageType(messageType);
    setPayload(TYPE_HINTS[messageType].template ?? '');
  }

  const filteredDevices = useMemo(() => {
    const q = deviceQuery.trim().toLowerCase();
    if (!q) return devices.slice(0, 8);
    return devices
      .filter((d) =>
        d.deviceId.toLowerCase().includes(q) ||
        (d.name ?? '').toLowerCase().includes(q))
      .slice(0, 8);
  }, [devices, deviceQuery]);

  const selectedDevice = devices.find((d) => d.deviceId === deviceId);
  const selectedGroup = groups.find((g) => g.id === groupId);

  const validate = (): string | null => {
    if (target === 'DEVICE' && !deviceId) return 'Выберите устройство';
    if (target === 'CONFIGURATION' && !configurationId) return 'Выберите конфигурацию';
    if (target === 'GROUP' && !groupId) return 'Выберите группу';
    const hint = TYPE_HINTS[messageType];
    if (hint.template && payload.trim()) {
      try { JSON.parse(payload); } catch { return 'Содержимое должно быть валидным JSON'; }
    }
    return null;
  };

  const handleSend = async () => {
    const err = validate();
    if (err) { setError(err); return; }
    setError(null);
    setSubmitting(true);
    try {
      await onSend({
        target,
        deviceId: target === 'DEVICE' ? deviceId : undefined,
        configurationId: target === 'CONFIGURATION' ? configurationId : undefined,
        groupId: target === 'GROUP' ? groupId : undefined,
        messageType,
        payload: payload.trim() ? payload : null,
      });
    } catch (e) {
      setError(getApiErrorMessage(e, 'Ошибка отправки'));
    } finally {
      setSubmitting(false);
    }
  };

  const hint = TYPE_HINTS[messageType];

  return (
    <dialog
      ref={dialogRef}
      className="modal-dialog max-w-lg w-full"
      aria-labelledby={titleId}
    >
      <div className="bg-surface rounded-xl shadow-xl max-h-[90vh] flex flex-col">
        <div className="flex items-center justify-between px-6 py-4 border-b border-border">
          <h3 id={titleId} className="text-lg font-semibold text-gray-900">Новое push-сообщение</h3>
          <button onClick={onClose} className="p-1.5 rounded-lg hover:bg-gray-100 text-gray-500">
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="px-6 py-4 space-y-4 overflow-y-auto">
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Отправить</label>
            <select
              value={target}
              onChange={(e) => setTarget(e.target.value as 'DEVICE' | 'CONFIGURATION' | 'GROUP' | 'ALL')}
              className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface"
            >
              <option value="DEVICE">Устройство</option>
              <option value="CONFIGURATION">Конфигурация</option>
              <option value="GROUP">Группа</option>
              <option value="ALL">Все устройства</option>
            </select>
          </div>

          {target === 'DEVICE' && (
            <div className="relative">
              <label className="block text-sm font-medium text-gray-700 mb-1">Устройство</label>
              <input
                type="text"
                value={selectedDevice ? `${selectedDevice.name ?? selectedDevice.deviceId} (${selectedDevice.deviceId})` : deviceQuery}
                onChange={(e) => {
                  setDeviceQuery(e.target.value);
                  setDeviceId('');
                  setShowDeviceDropdown(true);
                }}
                onFocus={() => setShowDeviceDropdown(true)}
                onBlur={() => setTimeout(() => setShowDeviceDropdown(false), 150)}
                placeholder="Начните вводить ID или имя…"
                className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
              />
              {showDeviceDropdown && filteredDevices.length > 0 && !selectedDevice && (
                <div className="absolute z-10 mt-1 w-full bg-surface border border-border rounded-lg shadow-lg max-h-56 overflow-auto">
                  {filteredDevices.map((d) => (
                    <button
                      key={d.id}
                      type="button"
                      onClick={() => { setDeviceId(d.deviceId); setShowDeviceDropdown(false); }}
                      className="w-full text-left px-4 py-2 hover:bg-gray-50 text-sm"
                    >
                      <div className="font-medium text-gray-900">{d.name || d.deviceId}</div>
                      <div className="text-xs text-gray-500">{d.deviceId}</div>
                    </button>
                  ))}
                </div>
              )}
            </div>
          )}

          {target === 'CONFIGURATION' && (
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Конфигурация</label>
              <select
                value={configurationId}
                onChange={(e) => setConfigurationId(e.target.value)}
                className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface"
              >
                <option value="">— выберите конфигурацию —</option>
                {configurations.map((c) => (
                  <option key={c.id} value={c.id}>{c.name}</option>
                ))}
              </select>
            </div>
          )}

          {target === 'GROUP' && (
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1" htmlFor="push-group">
                Группа
              </label>
              {/* Дерево компаний и проектов: порядок узлов и полный путь — см. GroupSelect. */}
              <GroupSelect
                id="push-group"
                groups={groups}
                value={groupId || null}
                onChange={(value) => setGroupId(value ?? '')}
                emptyLabel="— выберите группу —"
                className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface"
              />
              {selectedGroup && (
                <div className="mt-2 rounded-lg bg-indigo-50 dark:bg-indigo-500/10 border border-indigo-200 dark:border-indigo-500/30 p-3 flex items-start space-x-2">
                  <AlertTriangle className="h-4 w-4 text-indigo-600 dark:text-indigo-300 flex-shrink-0 mt-0.5" />
                  <p className="text-xs text-indigo-800 dark:text-indigo-300">
                    Сообщение будет отправлено на <b>{selectedGroup.deviceCount ?? 0}</b>{' '}
                    устройств(о) в группе «{selectedGroup.name}».
                  </p>
                </div>
              )}
              {groups.length === 0 && (
                <p className="mt-2 text-xs text-gray-500">
                  Групп пока нет. Создайте группу в разделе{' '}
                  <a href="/admin/groups" className="text-indigo-600 dark:text-indigo-300 hover:underline">
                    Администрирование → Компании и группы
                  </a>.
                </p>
              )}
            </div>
          )}

          {target === 'ALL' && (
            <div className="rounded-lg bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 p-3 flex items-start space-x-2">
              <AlertTriangle className="h-4 w-4 text-amber-600 dark:text-amber-300 flex-shrink-0 mt-0.5" />
              <p className="text-xs text-amber-800 dark:text-amber-300">
                Сообщение будет отправлено на <b>все устройства</b> в системе ({devices.length}).
              </p>
            </div>
          )}

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Тип</label>
            <select
              value={messageType}
              onChange={(e) => setMessageType(e.target.value as PushMessageType)}
              className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface"
            >
              {PUSH_TYPES.map((t) => <option key={t} value={t}>{t}</option>)}
            </select>
          </div>

          <div>
            <div className="flex items-center justify-between mb-1">
              <label className="block text-sm font-medium text-gray-700">Содержимое</label>
              {hint.template && (
                <button
                  type="button"
                  onClick={() => setPayload(hint.template ?? '')}
                  className="text-xs text-indigo-600 dark:text-indigo-300 hover:text-indigo-800 dark:text-indigo-300 font-medium"
                >
                  Вставить шаблон
                </button>
              )}
            </div>
            <textarea
              value={payload}
              onChange={(e) => setPayload(e.target.value)}
              placeholder={hint.placeholder}
              rows={4}
              className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 font-mono text-xs"
            />
            <p className="text-xs text-gray-500 mt-1">
              {hint.template
                ? <>Пример: <code>{hint.template}</code></>
                : 'Для этого типа содержимое не требуется — оставьте поле пустым.'}
            </p>
          </div>

          {error && (
            <div className="rounded-lg bg-red-50 dark:bg-red-500/10 border border-red-200 dark:border-red-500/30 p-3 text-sm text-red-700 dark:text-red-300">
              {error}
            </div>
          )}
        </div>

        <div className="flex justify-end space-x-3 px-6 py-4 border-t border-border">
          <button
            type="button"
            onClick={onClose}
            disabled={submitting}
            className="px-6 py-2.5 border border-border-strong text-gray-700 rounded-lg hover:bg-gray-50 font-medium disabled:opacity-50"
          >
            Отмена
          </button>
          <button
            type="button"
            onClick={handleSend}
            disabled={submitting}
            className="px-6 py-2.5 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 font-medium transition-colors shadow-sm disabled:opacity-50 inline-flex items-center"
          >
            <Send className="w-4 h-4 mr-2" />
            {submitting ? 'Отправка…' : 'Отправить'}
          </button>
        </div>
      </div>
    </dialog>
  );
}
