import { useState } from 'react';
import { ShieldAlert, Search, Filter, X } from 'lucide-react';
import { format } from 'date-fns';
import { useAuditLog } from '../api/audit';
import { useConfigurations } from '../api/configurations';
import { useGroups } from '../api/groups';
import { useApplications } from '../api/applications';
import type { AuditLogEntry } from '../types';
import { parseServerDate } from '../utils/date';
import {
  entityLabel,
  auditObjectName,
  auditDetailRows,
  shortId,
  isDangerousAction,
} from '../utils/audit';
import { useTick } from '../hooks/useTick';
import Collapsible from '../components/ui/Collapsible';

const ACTION_LABELS: Record<string, string> = {
  CREATE: 'Создание',
  UPDATE: 'Изменение',
  DELETE: 'Удаление',
  SEND_COMMAND: 'Отправка команды',
  PUSH_SEND: 'Push-сообщение',
  DEVICE_CONFIRM: 'Подтверждение с устройства',
  PASSWORD_RESET: 'Сброс пароля',
  UPLOAD: 'Загрузка файла',
  EXPORT: 'Выгрузка',
  REMOTE_SESSION: 'Удалённое управление',
  REMOTE_SUPPORT: 'Удалённая поддержка',
};

const ACTION_CLS: Record<string, string> = {
  CREATE: 'bg-green-50 dark:bg-green-500/10 text-green-700 dark:text-green-300 ring-green-600/20',
  UPDATE: 'bg-blue-50 dark:bg-blue-500/10 text-blue-700 dark:text-blue-300 ring-blue-600/20',
  DELETE: 'bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-red-600/20',
  SEND_COMMAND: 'bg-indigo-50 dark:bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 ring-indigo-600/20',
  PUSH_SEND: 'bg-purple-50 dark:bg-purple-500/10 text-purple-700 dark:text-purple-300 ring-purple-600/20',
  DEVICE_CONFIRM: 'bg-amber-50 dark:bg-amber-500/10 text-amber-800 dark:text-amber-300 ring-amber-600/20',
  PASSWORD_RESET: 'bg-orange-50 dark:bg-orange-500/10 text-orange-700 dark:text-orange-300 ring-orange-600/20',
  UPLOAD: 'bg-teal-50 dark:bg-teal-500/10 text-teal-700 dark:text-teal-300 ring-teal-600/20',
  EXPORT: 'bg-sky-50 dark:bg-sky-500/10 text-sky-700 dark:text-sky-300 ring-sky-600/20',
  REMOTE_SESSION: 'bg-fuchsia-50 dark:bg-fuchsia-500/10 text-fuchsia-700 dark:text-fuchsia-300 ring-fuchsia-600/20',
  REMOTE_SUPPORT: 'bg-rose-50 dark:bg-rose-500/10 text-rose-700 dark:text-rose-300 ring-rose-600/20',
};

const ENTITY_TYPES = [
  'DEVICE',
  'CONFIGURATION',
  'GROUP',
  'APPLICATION',
  'APPLICATION_VERSION',
  'COMMAND',
  'PUSH',
  'USER',
  'SETTING',
  'FILE',
  'DEVICE_LOG',
  'REPORT',
  'GEOFENCE',
  'ALERT',
  'ARTIFACT',
  'CERTIFICATE',
];

const PAGE_SIZE = 50;

export default function Audit() {
  useTick(30_000);
  const [username, setUsername] = useState('');
  const [action, setAction] = useState('');
  const [entityType, setEntityType] = useState('');
  const [page, setPage] = useState(0);
  const [applied, setApplied] = useState({ username: '', action: '', entityType: '' });

  const { data, isLoading } = useAuditLog({
    username: applied.username || undefined,
    action: applied.action || undefined,
    entityType: applied.entityType || undefined,
    page,
    size: PAGE_SIZE,
  });

  // Справочники id → имя: подставляем читаемые названия в колонку «Детали»
  // (записи хранят только идентификаторы ссылок — группа/конфигурация/приложение).
  const { data: configurations } = useConfigurations();
  const { data: groups } = useGroups();
  const { data: applications } = useApplications();
  const lookups = {
    configurations: new Map((configurations ?? []).map((c): [string, string] => [c.id, c.name])),
    groups: new Map((groups ?? []).map((g): [string, string] => [g.id, g.name])),
    applications: new Map((applications ?? []).map((a): [string, string] => [a.id, a.name])),
  };

  const items: AuditLogEntry[] = data?.content ?? [];
  const totalPages = data?.totalPages ?? 1;
  const totalItems = data?.totalElements ?? 0;

  const applyFilters = () => {
    setPage(0);
    setApplied({ username, action, entityType });
  };

  const clearFilters = () => {
    setUsername('');
    setAction('');
    setEntityType('');
    setApplied({ username: '', action: '', entityType: '' });
    setPage(0);
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="flex items-center justify-between mb-8">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Журнал аудита</h1>
          <p className="mt-2 text-sm text-gray-600">
            Действия администраторов: кто, что и когда изменил (доступно только ADMIN).
          </p>
        </div>
      </div>

      {/* Фильтры (сворачивается) */}
      <Collapsible title="Фильтры" icon={Filter} persistKey="audit-filters" className="mb-6" defaultOpen>
        <div className="grid grid-cols-1 md:grid-cols-4 gap-4 items-end">
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Пользователь</label>
            <input
              type="text"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
              placeholder="username"
            />
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Действие</label>
            <select
              value={action}
              onChange={(e) => setAction(e.target.value)}
              className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface"
            >
              <option value="">Все</option>
              {Object.entries(ACTION_LABELS).map(([k, v]) => (
                <option key={k} value={k}>{v}</option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Тип объекта</label>
            <select
              value={entityType}
              onChange={(e) => setEntityType(e.target.value)}
              className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface"
            >
              <option value="">Все</option>
              {ENTITY_TYPES.map((t) => (
                <option key={t} value={t}>{entityLabel(t)}</option>
              ))}
            </select>
          </div>
          <div className="flex space-x-2">
            <button
              onClick={applyFilters}
              className="flex-1 inline-flex items-center justify-center px-4 py-2.5 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 text-sm font-medium"
            >
              <Search className="h-4 w-4 mr-2" /> Применить
            </button>
            <button
              onClick={clearFilters}
              className="p-2.5 border border-border rounded-lg text-gray-500 hover:bg-gray-50"
              title="Сбросить"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>
      </Collapsible>

      <div className="bg-surface rounded-xl shadow-sm border border-border overflow-hidden">
        {isLoading ? (
          <div className="p-12 text-center text-gray-500">Загрузка...</div>
        ) : items.length === 0 ? (
          <div className="p-12 text-center">
            <Filter className="h-10 w-10 text-gray-300 mx-auto mb-3" />
            <p className="text-gray-500">Записей не найдено</p>
          </div>
        ) : (
          <div className="rt-wrap">
                          <div className="rt-scroll">
<table className="rt min-w-full divide-y divide-border">
              <caption className="sr-only">Журнал аудита</caption>
              <thead className="bg-gray-50">
                <tr>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Время</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Пользователь</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Действие</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Объект</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">IP</th>
                  <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase">Детали</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {items.map((row) => {
                  const d = parseServerDate(row.createdAt);
                  const cls = ACTION_CLS[row.action] ?? 'bg-gray-50 text-gray-700 ring-gray-600/20';
                  const ref = shortId(row.entityId);
                  const details = auditDetailRows(row, lookups);
                  return (
                    <tr key={row.id} className="hover:bg-gray-50/50 align-top">
                      <td data-label="Время" className="px-4 py-3 text-sm text-gray-600 whitespace-nowrap">
                        {d ? format(d, 'dd.MM.yyyy HH:mm:ss') : '—'}
                      </td>
                      <td data-label="Пользователь" className="px-4 py-3 text-sm font-medium text-gray-900">{row.username || '—'}</td>
                      <td data-label="Действие" className="px-4 py-3">
                        <span className={`inline-flex items-center px-2 py-0.5 rounded-md text-[11px] font-semibold ring-1 ring-inset ${cls}`}>
                          {ACTION_LABELS[row.action] ?? row.action}
                        </span>
                        {isDangerousAction(row) && (
                          <span
                            className="ml-1 inline-flex items-center px-2 py-0.5 rounded-md text-[11px] font-semibold ring-1 ring-inset bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-red-600/20"
                            title="Опасная операция (необратимая/блокирующая)"
                          >
                            опасная
                          </span>
                        )}
                      </td>
                      <td data-label="Объект" className="px-4 py-3 text-sm text-gray-800">
                        <div className="font-medium break-words">{auditObjectName(row)}</div>
                        <div className="text-xs text-gray-400">
                          {entityLabel(row.entityType)}
                          {ref ? <span className="font-mono"> · {ref}</span> : null}
                        </div>
                      </td>
                      <td data-label="IP" className="px-4 py-3 text-sm text-gray-500 font-mono whitespace-nowrap">
                        {row.ipAddress || '—'}
                      </td>
                      <td data-label="Детали" className="px-4 py-3 text-xs text-gray-500">
                        {details.length === 0 ? (
                          '—'
                        ) : (
                          <dl className="space-y-0.5 max-w-md">
                            {details.map((item, i) => (
                              <div key={`${item.label}-${i}`} className="flex gap-1.5">
                                <dt className="text-gray-400 whitespace-nowrap">{item.label}:</dt>
                                <dd className="text-gray-700 break-words">{item.value}</dd>
                              </div>
                            ))}
                          </dl>
                        )}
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
        <span>Пароли, токены и подписи в журнал не записываются (требование безопасности MDM).</span>
      </div>
    </div>
  );
}
