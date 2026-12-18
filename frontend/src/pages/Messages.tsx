import { Fragment, useId, useMemo, useState } from 'react';
import { format } from 'date-fns';
import toast from 'react-hot-toast';
import { MessageSquare, AlertTriangle, Send, Info, Users, XCircle, RefreshCw } from 'lucide-react';
import { useDevices } from '../api/devices';
import { useConfigurations } from '../api/configurations';
import { useGroups } from '../api/groups';
import GroupSelect from '../components/GroupSelect';
import Collapsible from '../components/ui/Collapsible';
import {
  useCancelMessage,
  useDownloadMessagesCsv,
  useMessageDeliveries,
  useMessageRecipients,
  useMessages,
  useSendMessage,
} from '../api/messages';
import { useModalDialog } from '../hooks/useModalDialog';
import { getApiErrorMessage } from '../utils/apiError';
import { parseServerDate } from '../utils/date';
import { useAuth } from '../contexts/auth';
import type {
  MessageBroadcast,
  MessageSendRequest,
  MessageSeverity,
  MessageTarget,
} from '../types';

/**
 * «Сообщения» — рассылка текста на парк / группу / конфигурацию / устройство (Этап 1).
 *
 * Доставка идёт по durable-очереди команд: сообщение получают и устройства, которые сейчас
 * на связи (мгновенно, MQTT), и офлайн-устройства (при ближайшем опросе, ≤15 минут). Поэтому
 * панель показывает число получателей **до** отправки, а «доставлено/прочитано» не выдумывает:
 * статус по каждому устройству видно в его карточке («Команды»), сводная статистика — Этап 2
 * (`memory-bank/plan-fleet-messages.md`).
 */

const MAX_TEXT = 2000;
const MAX_TITLE = 120;

/** Пресеты срока актуальности: сутки по умолчанию — сообщение успевает дойти до офлайн-устройств. */
const TTL_PRESETS: { value: number; label: string }[] = [
  { value: 60, label: '1 час' },
  { value: 24 * 60, label: '24 часа' },
  { value: 7 * 24 * 60, label: '7 суток' },
];

/** Классы полей формы — те же, что в фильтрах «Журнала аудита» (общий вид панели). */
const FIELD_CLS =
  'block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 ' +
  'focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface';

const TARGET_OPTIONS: { value: MessageTarget; label: string }[] = [
  { value: 'ALL', label: 'Всему парку' },
  { value: 'GROUP', label: 'Группе (с подгруппами)' },
  { value: 'CONFIGURATION', label: 'Устройствам конфигурации' },
  { value: 'DEVICE', label: 'Одному устройству' },
];

const HISTORY_PAGE_SIZE = 10;
const DELIVERIES_PAGE_SIZE = 20;

/** Классы ячейки заголовка таблицы (как в остальных журналах панели). */
const TH_CLS = 'px-4 py-3 text-left text-xs font-semibold text-gray-500 uppercase';

/** Подписи статусов доставки — те же слова, что в карточке устройства («Команды»). */
const DELIVERY_LABELS: Record<string, string> = {
  PENDING: 'ожидает устройства',
  SENT: 'забрал опрос',
  DELIVERED: 'показано',
  COMPLETED: 'ознакомлен',
  FAILED: 'сбой',
  EXPIRED: 'не доставлено',
};

const TARGET_LABELS: Record<string, string> = {
  ALL: 'весь парк',
  GROUP: 'группа',
  CONFIGURATION: 'конфигурация',
  DEVICE: 'устройство',
};

const formatMoment = (value: string | null): string => {
  if (!value) return '—';
  const date = parseServerDate(value);
  return date ? format(date, 'dd.MM.yyyy HH:mm') : '—';
};

export default function Messages() {
  const { user } = useAuth();
  const isAdmin = user?.roles?.includes('ROLE_ADMIN') ?? false;

  const [target, setTarget] = useState<MessageTarget>('ALL');
  const [groupId, setGroupId] = useState('');
  const [configurationId, setConfigurationId] = useState('');
  const [deviceId, setDeviceId] = useState('');
  const [title, setTitle] = useState('');
  const [text, setText] = useState('');
  const [severity, setSeverity] = useState<MessageSeverity>('INFO');
  const [requireAck, setRequireAck] = useState(false);
  const [ttlMinutes, setTtlMinutes] = useState(24 * 60);
  const [includeInactive, setIncludeInactive] = useState(false);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [lastSent, setLastSent] = useState<{ messageId: string; recipients: number } | null>(null);

  const { data: devices = [] } = useDevices();
  const { data: configurations = [] } = useConfigurations();
  const { data: groups = [] } = useGroups();
  const sendMessage = useSendMessage();

  // История рассылок (Этап 2): список со статистикой, детализация по устройствам и отмена
  // недоставленных. Статистику считает сервер по командам рассылки — «доставлено» подтверждают
  // сами устройства, поэтому числам можно верить.
  const [historyPage, setHistoryPage] = useState(0);
  const [expandedId, setExpandedId] = useState<string | null>(null);
  const [deliveriesPage, setDeliveriesPage] = useState(0);
  const [cancelTarget, setCancelTarget] = useState<MessageBroadcast | null>(null);
  const history = useMessages(historyPage, HISTORY_PAGE_SIZE);
  const deliveries = useMessageDeliveries(expandedId, deliveriesPage, DELIVERIES_PAGE_SIZE);
  const cancelMessage = useCancelMessage();
  const downloadCsv = useDownloadMessagesCsv();
  const cancelTitleId = useId();
  const cancelDialogRef = useModalDialog(() => setCancelTarget(null), cancelTarget !== null);

  const handleCancel = async () => {
    if (!cancelTarget) return;
    try {
      const result = await cancelMessage.mutateAsync(cancelTarget.id);
      setCancelTarget(null);
      const pending = result.stats?.pending ?? 0;
      toast.success(
        pending > 0
          ? `Рассылка отменена: не доставлено ${pending} устройств(ам), уже показанные не отозваны`
          : 'Рассылка отменена: недоставленных устройств не было'
      );
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось отменить рассылку'));
    }
  };

  /** Выгрузка истории в CSV (тот же формат, что у отчётов панели: Excel + кириллица). */
  const handleExport = async () => {
    try {
      const filename = await downloadCsv.mutateAsync();
      toast.success(`Файл ${filename} сохранён`);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось выгрузить историю'));
    }
  };

  const confirmTitleId = useId();
  const confirmDialogRef = useModalDialog(() => setConfirmOpen(false), confirmOpen);

  const request = useMemo<MessageSendRequest>(
    () => ({
      target,
      groupId: groupId || undefined,
      configurationId: configurationId || undefined,
      deviceId: deviceId || undefined,
      title: title.trim() || undefined,
      text: text.trim(),
      severity,
      requireAck,
      ttlMinutes,
      includeInactive,
    }),
    [target, groupId, configurationId, deviceId, title, text, severity, requireAck, ttlMinutes, includeInactive]
  );

  /** Выбран ли конкретный получатель: без него предпросмотр бессмысленен. */
  const recipientChosen =
    (target === 'ALL') ||
    (target === 'GROUP' && groupId !== '') ||
    (target === 'CONFIGURATION' && configurationId !== '') ||
    (target === 'DEVICE' && deviceId !== '');

  const preview = useMessageRecipients(request, recipientChosen);
  const recipientCount = preview.data?.count ?? 0;
  const canSend = isAdmin && text.trim().length > 0 && recipientChosen && recipientCount > 0;

  // Результат прошлой отправки не должен «прилипать» к новой форме. Guard в рендере, а не
  // эффект: `react-hooks/set-state-in-effect` запрещает setState внутри effect (тот же приём,
  // что в `Devices.tsx` и `Alerts.tsx`).
  const sentSignature = `${target}|${groupId}|${configurationId}|${deviceId}|${text}`;
  const [prevSentSignature, setPrevSentSignature] = useState(sentSignature);
  if (prevSentSignature !== sentSignature) {
    setPrevSentSignature(sentSignature);
    if (lastSent) {
      setLastSent(null);
    }
  }

  const handleSend = async () => {
    try {
      const result = await sendMessage.mutateAsync(request);
      setConfirmOpen(false);
      setLastSent({ messageId: result.messageId, recipients: result.recipients });
      toast.success(`Сообщение поставлено устройствам: ${result.recipients}`);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось отправить сообщение'));
    }
  };

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8">
        <h1 className="text-3xl font-bold text-gray-900">Сообщения</h1>
        <p className="mt-2 text-sm text-gray-600">
          Текст, который увидят пользователи устройств. Доставляется и онлайн (мгновенно),
          и офлайн-устройствам (при ближайшем опросе, до 15 минут).
        </p>
      </div>

      {!isAdmin && (
        <div className="mb-4 flex items-start gap-2 rounded-lg border border-amber-200 dark:border-amber-500/30 bg-amber-50 dark:bg-amber-500/10 px-4 py-3 text-sm text-amber-800 dark:text-amber-300">
          <AlertTriangle className="w-4 h-4 mt-0.5 flex-shrink-0" />
          <span>Отправка сообщений доступна только администратору (роль ADMIN).</span>
        </div>
      )}

      {/* Форма — сворачиваемая секция, как «Параметры выгрузки» на странице «Отчёты»
          (гайд `search-hidden-content`: нативный <details> в components/ui/Collapsible). */}
      <Collapsible
        title="Новое сообщение"
        icon={MessageSquare}
        persistKey="messages-compose"
        className="mb-6"
        defaultOpen
      >
        <div className="space-y-5">
          {/* Получатели */}
          <div className="space-y-3">
            <h2 className="text-sm font-semibold text-gray-800">Получатели</h2>
            <div className="grid gap-3 sm:grid-cols-2">
              <label className="block">
                <span className="block text-xs font-medium text-gray-600 mb-1">Кому адресовано</span>
                <select
                  value={target}
                  onChange={(e) => setTarget(e.target.value as MessageTarget)}
                  className={FIELD_CLS}
                >
                  {TARGET_OPTIONS.map((o) => (
                    <option key={o.value} value={o.value}>{o.label}</option>
                  ))}
                </select>
              </label>

              {target === 'GROUP' && (
                <label className="block">
                  <span className="block text-xs font-medium text-gray-600 mb-1">Группа</span>
                  <GroupSelect
                    id="message-group"
                    groups={groups}
                    value={groupId || null}
                    onChange={(value) => setGroupId(value ?? '')}
                    emptyLabel="— выберите группу —"
                    className={FIELD_CLS}
                  />
                </label>
              )}

              {target === 'CONFIGURATION' && (
                <label className="block">
                  <span className="block text-xs font-medium text-gray-600 mb-1">Конфигурация</span>
                  <select
                    value={configurationId}
                    onChange={(e) => setConfigurationId(e.target.value)}
                    className={FIELD_CLS}
                  >
                    <option value="">— выберите конфигурацию —</option>
                    {configurations.map((c) => (
                      <option key={c.id} value={c.id}>{c.name}</option>
                    ))}
                  </select>
                </label>
              )}

              {target === 'DEVICE' && (
                <label className="block">
                  <span className="block text-xs font-medium text-gray-600 mb-1">Устройство</span>
                  <select
                    value={deviceId}
                    onChange={(e) => setDeviceId(e.target.value)}
                    className={FIELD_CLS}
                  >
                    <option value="">— выберите устройство —</option>
                    {devices.map((d) => (
                      <option key={d.id} value={d.deviceId}>
                        {d.name ? `${d.name} (${d.deviceId})` : d.deviceId}
                      </option>
                    ))}
                  </select>
                </label>
              )}
            </div>

            {target === 'ALL' && (
              <label className="flex items-center gap-2 text-sm text-gray-700">
                <input
                  type="checkbox"
                  checked={includeInactive}
                  onChange={(e) => setIncludeInactive(e.target.checked)}
                />
                Включая приостановленные и выведенные устройства
              </label>
            )}

            {/* Предпросмотр: массовая операция не должна уходить «вслепую». */}
            <div className="flex flex-wrap items-center gap-2 text-sm">
              <Users className="w-4 h-4 text-gray-500" />
              {!recipientChosen ? (
                <span className="text-gray-500">Выберите получателя, чтобы увидеть количество устройств.</span>
              ) : preview.isLoading ? (
                <span className="text-gray-500">Считаю получателей…</span>
              ) : preview.error ? (
                <span className="text-red-600 dark:text-red-400">Не удалось получить список получателей.</span>
              ) : (
                <>
                  <span className="text-gray-700">
                    Получателей: <strong>{recipientCount}</strong>
                    {preview.data?.truncated
                      ? ` (потолок ${preview.data.limit} — остальные не получат)`
                      : ''}
                  </span>
                  {preview.data && preview.data.sample.length > 0 && (
                    <span className="text-xs text-gray-500">
                      например: {preview.data.sample.slice(0, 3).join(', ')}
                      {preview.data.sample.length > 3 ? '…' : ''}
                    </span>
                  )}
                </>
              )}
            </div>
          </div>

          {/* Сообщение */}
          <div className="space-y-3">
            <h2 className="text-sm font-semibold text-gray-800">Сообщение</h2>
            <label className="block">
              <span className="block text-xs font-medium text-gray-600 mb-1">Заголовок (необязательно)</span>
              <input
                type="text"
                value={title}
                maxLength={MAX_TITLE}
                onChange={(e) => setTitle(e.target.value)}
                className={FIELD_CLS}
                placeholder="Например: Плановые работы"
              />
            </label>
            <label className="block">
              <span className="block text-xs font-medium text-gray-600 mb-1">Текст</span>
              <textarea
                value={text}
                maxLength={MAX_TEXT}
                rows={5}
                onChange={(e) => setText(e.target.value)}
                className={FIELD_CLS}
                placeholder="Текст увидят пользователи устройств"
              />
              <span className="block mt-1 text-xs text-gray-500 text-right">
                {text.length} / {MAX_TEXT}
              </span>
            </label>

            <div className="grid gap-3 sm:grid-cols-3">
              <label className="block">
                <span className="block text-xs font-medium text-gray-600 mb-1">Важность</span>
                <select
                  value={severity}
                  onChange={(e) => setSeverity(e.target.value as MessageSeverity)}
                  className={FIELD_CLS}
                >
                  <option value="INFO">Информация</option>
                  <option value="WARNING">Предупреждение</option>
                  <option value="CRITICAL">Критично</option>
                </select>
              </label>
              <label className="block">
                <span className="block text-xs font-medium text-gray-600 mb-1">Показывать</span>
                <select
                  value={ttlMinutes}
                  onChange={(e) => setTtlMinutes(Number(e.target.value))}
                  className={FIELD_CLS}
                >
                  {TTL_PRESETS.map((p) => (
                    <option key={p.value} value={p.value}>{p.label}</option>
                  ))}
                </select>
              </label>
              <label className="flex items-end gap-2 text-sm text-gray-700 pb-2">
                <input
                  type="checkbox"
                  checked={requireAck}
                  onChange={(e) => setRequireAck(e.target.checked)}
                />
                Требовать «Ознакомлен»
              </label>
            </div>
          </div>

          {lastSent && (
            <div className="flex items-start gap-2 rounded-lg border border-emerald-200 dark:border-emerald-500/30 bg-emerald-50 dark:bg-emerald-500/10 px-4 py-3 text-sm text-emerald-800 dark:text-emerald-300">
              <Info className="w-4 h-4 mt-0.5 flex-shrink-0" />
              <span>
                Сообщение поставлено устройствам: <strong>{lastSent.recipients}</strong>. Статус доставки
                по каждому устройству — в его карточке («Команды»): «показано» подтверждает само устройство.
              </span>
            </div>
          )}

          <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
            <p className="text-xs text-gray-500 max-w-md">
              Сообщение выглядит как системное уведомление MDM. Не запрашивайте в нём пароли и коды доступа.
            </p>
            <button
              type="button"
              onClick={() => setConfirmOpen(true)}
              disabled={!canSend || sendMessage.isPending}
              className="touch-target inline-flex items-center px-5 py-2.5 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 text-sm font-medium shadow-sm disabled:opacity-50"
            >
              <Send className="w-4 h-4 mr-1.5" />
              Отправить
            </button>
          </div>
        </div>
      </Collapsible>

      {/* История рассылок (Этап 2): текст + статистика доставки по каждому устройству. */}
      <div className="bg-surface rounded-xl shadow-sm border border-border">
        <div className="flex items-center justify-between px-6 py-4 border-b border-border">
          <h2 className="text-sm font-semibold text-gray-800 flex items-center">
            <RefreshCw className="w-4 h-4 mr-2" /> История рассылок
          </h2>
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => void handleExport()}
              disabled={downloadCsv.isPending}
              className="text-xs text-gray-700 border border-border rounded-lg px-3 py-1.5 hover:bg-gray-50 disabled:opacity-60"
            >
              {downloadCsv.isPending ? 'Готовлю файл…' : 'Выгрузить CSV'}
            </button>
            <button
              type="button"
              onClick={() => void history.refetch()}
              className="text-xs text-indigo-600 dark:text-indigo-300 hover:underline"
            >
              Обновить
            </button>
          </div>
        </div>

        {history.isLoading ? (
          <div className="py-10 text-center text-gray-500">Загрузка…</div>
        ) : (history.data?.content.length ?? 0) === 0 ? (
          <div className="py-10 text-center text-sm text-gray-500">Рассылок пока не было.</div>
        ) : (
          <div className="rt-wrap">
            <div className="rt-scroll">
              <table className="rt min-w-full">
                <caption className="sr-only">История рассылок сообщений</caption>
                <thead className="bg-gray-50 border-b border-border">
                  <tr>
                    <th scope="col" className={TH_CLS}>Отправлено</th>
                    <th scope="col" className={TH_CLS}>Сообщение</th>
                    <th scope="col" className={TH_CLS}>Кому</th>
                    <th scope="col" className={TH_CLS}>Доставлено</th>
                    <th scope="col" className={TH_CLS}>Прочитано</th>
                    <th scope="col" className={TH_CLS}>Состояние</th>
                    <th scope="col" className={TH_CLS}></th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {history.data?.content.map((row) => (
                    <Fragment key={row.id}>
                      <tr className="hover:bg-gray-50/50 align-top">
                        <td data-label="Отправлено" className="px-4 py-3 text-xs text-gray-600 whitespace-nowrap">
                          {formatMoment(row.createdAt)}
                          <span className="block text-[11px] text-gray-400">{row.createdBy ?? '—'}</span>
                        </td>
                        <td data-label="Сообщение" className="px-4 py-3 text-sm text-gray-900">
                          {row.title ? <span className="block font-medium">{row.title}</span> : null}
                          <span className="block text-xs text-gray-600 whitespace-pre-wrap break-words">
                            {row.body && row.body.length > 160 ? `${row.body.slice(0, 160)}…` : row.body}
                          </span>
                        </td>
                        <td data-label="Кому" className="px-4 py-3 text-xs text-gray-600">
                          {TARGET_LABELS[row.target] ?? row.target}
                          {row.targetId ? (
                            <span className="block text-[11px] text-gray-400 font-mono">{row.targetId}</span>
                          ) : null}
                          {row.truncated ? (
                            <span className="block text-[11px] text-amber-600 dark:text-amber-400">по потолку</span>
                          ) : null}
                        </td>
                        <td data-label="Доставлено" className="px-4 py-3 text-sm text-gray-700">
                          {row.stats?.delivered ?? 0} из {row.stats?.recipients ?? 0}
                          {(row.stats?.pending ?? 0) > 0 ? (
                            <span className="block text-[11px] text-gray-400">ждёт: {row.stats?.pending}</span>
                          ) : null}
                        </td>
                        <td data-label="Прочитано" className="px-4 py-3 text-sm text-gray-700">
                          {row.requireAck
                            ? row.stats?.read ?? 0
                            : <span className="text-xs text-gray-400">не требуется</span>}
                        </td>
                        <td data-label="Состояние" className="px-4 py-3 text-xs">
                          {row.cancelled ? (
                            <span className="inline-flex items-center px-2 py-0.5 rounded-md bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-1 ring-inset ring-red-600/20">
                              отменена
                            </span>
                          ) : (row.stats?.failed ?? 0) > 0 ? (
                            <span className="text-gray-500">не доставлено: {row.stats?.failed}</span>
                          ) : (
                            <span className="text-gray-500">активна</span>
                          )}
                        </td>
                        <td data-label="" className="px-4 py-3 rt-actions whitespace-nowrap">
                          <button
                            type="button"
                            onClick={() => {
                              setDeliveriesPage(0);
                              setExpandedId(expandedId === row.id ? null : row.id);
                            }}
                            className="text-xs text-indigo-600 dark:text-indigo-300 hover:underline"
                          >
                            {expandedId === row.id ? 'Скрыть' : 'Подробнее'}
                          </button>
                          {isAdmin && !row.cancelled && (row.stats?.pending ?? 0) > 0 ? (
                            <button
                              type="button"
                              onClick={() => setCancelTarget(row)}
                              className="ml-3 text-xs text-red-600 dark:text-red-400 hover:underline"
                            >
                              Отменить
                            </button>
                          ) : null}
                        </td>
                      </tr>
                      {expandedId === row.id && (
                        <tr>
                          <td data-label="" colSpan={7} className="px-4 py-4 bg-gray-50">
                            {deliveries.isLoading ? (
                              <p className="text-xs text-gray-500">Загрузка…</p>
                            ) : (deliveries.data?.content.length ?? 0) === 0 ? (
                              <p className="text-xs text-gray-500">Устройств в этой рассылке нет.</p>
                            ) : (
                              <>
                                <table className="rt min-w-full">
                                  <caption className="sr-only">Доставка по устройствам</caption>
                                  <thead>
                                    <tr>
                                      <th scope="col" className="text-left px-2 py-1 text-xs text-gray-500 uppercase">Устройство</th>
                                      <th scope="col" className="text-left px-2 py-1 text-xs text-gray-500 uppercase">Состояние</th>
                                      <th scope="col" className="text-left px-2 py-1 text-xs text-gray-500 uppercase">Забрало</th>
                                      <th scope="col" className="text-left px-2 py-1 text-xs text-gray-500 uppercase">Ознакомлен</th>
                                    </tr>
                                  </thead>
                                  <tbody className="text-gray-700">
                                    {deliveries.data?.content.map((delivery) => (
                                      <tr key={delivery.deviceId} className="border-t border-border">
                                        <td data-label="Устройство" className="px-2 py-1 text-xs font-mono">{delivery.deviceId}</td>
                                        <td data-label="Состояние" className="px-2 py-1 text-xs">
                                          {DELIVERY_LABELS[delivery.status] ?? delivery.status}
                                        </td>
                                        <td data-label="Забрало" className="px-2 py-1 text-xs whitespace-nowrap">{formatMoment(delivery.sentAt)}</td>
                                        <td data-label="Ознакомлен" className="px-2 py-1 text-xs whitespace-nowrap">{formatMoment(delivery.completedAt)}</td>
                                      </tr>
                                    ))}
                                  </tbody>
                                </table>
                                <div className="flex items-center justify-between mt-2 text-xs text-gray-500">
                                  <span>
                                    Всего: {deliveries.data?.totalElements ?? 0}. Страница{' '}
                                    {(deliveries.data?.number ?? 0) + 1} из {Math.max(1, deliveries.data?.totalPages ?? 1)}
                                  </span>
                                  <span className="space-x-2">
                                    <button
                                      type="button"
                                      onClick={() => setDeliveriesPage((p) => Math.max(0, p - 1))}
                                      disabled={(deliveries.data?.number ?? 0) === 0}
                                      className="px-2 py-1 border border-border rounded disabled:opacity-40 hover:bg-gray-100"
                                    >
                                      Назад
                                    </button>
                                    <button
                                      type="button"
                                      onClick={() => setDeliveriesPage((p) => p + 1)}
                                      disabled={(deliveries.data?.number ?? 0) >= Math.max(1, deliveries.data?.totalPages ?? 1) - 1}
                                      className="px-2 py-1 border border-border rounded disabled:opacity-40 hover:bg-gray-100"
                                    >
                                      Вперёд
                                    </button>
                                  </span>
                                </div>
                              </>
                            )}
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {(history.data?.totalPages ?? 1) > 1 && (
          <div className="flex items-center justify-between px-4 py-3 border-t border-border">
            <p className="text-sm text-gray-500">
              Всего рассылок: {history.data?.totalElements ?? 0}. Страница {historyPage + 1} из{' '}
              {Math.max(1, history.data?.totalPages ?? 1)}
            </p>
            <div className="flex space-x-2">
              <button
                type="button"
                onClick={() => setHistoryPage((p) => Math.max(0, p - 1))}
                disabled={historyPage === 0}
                className="px-3 py-1.5 text-sm border border-border rounded-lg disabled:opacity-40 hover:bg-gray-50"
              >
                Назад
              </button>
              <button
                type="button"
                onClick={() => setHistoryPage((p) => p + 1)}
                disabled={historyPage >= Math.max(1, history.data?.totalPages ?? 1) - 1}
                className="px-3 py-1.5 text-sm border border-border rounded-lg disabled:opacity-40 hover:bg-gray-50"
              >
                Вперёд
              </button>
            </div>
          </div>
        )}
      </div>

      {/* Подтверждение: массовая рассылка — без «светлого отката» (случайный клик по фону
          не должен отправлять сообщение людям); автофокус — на безопасном действии. */}
      <dialog
        ref={confirmDialogRef}
        className="modal-dialog is-card max-w-md w-full p-6"
        aria-labelledby={confirmTitleId}
      >
        <div className="flex items-start gap-3 mb-4">
          <div className="p-2 bg-amber-50 dark:bg-amber-500/10 rounded-lg flex-shrink-0">
            <AlertTriangle className="h-5 w-5 text-amber-600 dark:text-amber-400" />
          </div>
          <div>
            <h3 id={confirmTitleId} className="text-lg font-semibold text-gray-900">
              Отправить сообщение {recipientCount} устройствам?
            </h3>
            <p className="text-sm text-gray-600 mt-2 whitespace-pre-wrap break-words">
              {title.trim() ? `${title.trim()}\n\n` : ''}{text.trim()}
            </p>
            <p className="text-xs text-gray-500 mt-2">
              Доставка идёт через очередь команд: устройства на связи увидят сообщение сразу,
              остальные — при ближайшем опросе (до 15 минут).
            </p>
          </div>
        </div>
        <div className="flex justify-end gap-2">
          <button
            type="button"
            autoFocus
            onClick={() => setConfirmOpen(false)}
            disabled={sendMessage.isPending}
            className="touch-target px-4 py-2 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
          >
            Отмена
          </button>
          <button
            type="button"
            onClick={() => void handleSend()}
            disabled={sendMessage.isPending}
            className="touch-target px-4 py-2 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 text-sm font-medium disabled:opacity-50"
          >
            {sendMessage.isPending ? 'Отправка…' : 'Отправить'}
          </button>
        </div>
      </dialog>

      {/* Отмена недоставленных: без «светлого отката» (массовая операция), автофокус — «Отмена». */}
      <dialog
        ref={cancelDialogRef}
        className="modal-dialog is-card max-w-md w-full p-6"
        aria-labelledby={cancelTitleId}
      >
        <div className="flex items-start gap-3 mb-4">
          <div className="p-2 bg-red-50 dark:bg-red-500/10 rounded-lg flex-shrink-0">
            <XCircle className="h-5 w-5 text-red-600 dark:text-red-400" />
          </div>
          <div>
            <h3 id={cancelTitleId} className="text-lg font-semibold text-gray-900">
              Отменить рассылку?
            </h3>
            <p className="text-sm text-gray-600 mt-2">
              Устройства, которые ещё не получили сообщение
              {cancelTarget?.stats ? ` (${cancelTarget.stats.pending})` : ''}, его не увидят.
              Уже показанные сообщения отозвать нельзя — объявление у людей, и это честно отражено
              в истории.
            </p>
          </div>
        </div>
        <div className="flex justify-end gap-2">
          <button
            type="button"
            autoFocus
            onClick={() => setCancelTarget(null)}
            disabled={cancelMessage.isPending}
            className="touch-target px-4 py-2 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
          >
            Отмена
          </button>
          <button
            type="button"
            onClick={() => void handleCancel()}
            disabled={cancelMessage.isPending}
            className="touch-target px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 text-sm font-medium disabled:opacity-50"
          >
            {cancelMessage.isPending ? 'Отмена…' : 'Отменить рассылку'}
          </button>
        </div>
      </dialog>
    </div>
  );
}
