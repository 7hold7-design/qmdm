import React, { useId, useMemo, useState } from 'react'
import { useNavigate } from 'react-router'
import { useDevices, useDeleteDevice } from '../api/devices'
import { useAuth } from '../contexts/auth'
import { useGroups, useBulkAssignGroup } from '../api/groups'
import { formatDistanceToNow } from 'date-fns'
import { ru } from 'date-fns/locale'
import {
  Smartphone, CheckSquare, Square, X,
  Layers, Eye, Pencil, Trash2, AlertTriangle, QrCode,
} from 'lucide-react'
import type { ComplianceStatus, Device, DeviceInfo, DetailedInfo } from '../types'
import DeviceInfoModal from './DeviceInfoModal';
import { useTick } from '../hooks/useTick';
import { useModalDialog } from '../hooks/useModalDialog';
import { parseServerDate } from '../utils/date';
import { formatRelativeShort } from '../utils/relativeTime';
import { getEffectiveStatus } from '../utils/deviceStatus';
import { flattenGroupTree, groupPathLabel } from '../utils/groupTree';
import toast from 'react-hot-toast';
import { getApiErrorMessage } from '../utils/apiError';
import DeviceFormModal from './DeviceFormModal';

interface DevicesTableProps {
  groupId?: string;
  configurationId?: string;
  search?: string;
  /** Фильтр по соответствию политике (B1.1): `OK` | `VIOLATION` | `UNKNOWN`. */
  compliance?: string;
  /** «Включая подгруппы»: устройства выбранного узла и всего его поддерева (дерево групп). */
  includeDescendants?: boolean;
  onShowQr?: (device: { id: string; name: string }) => void; // <-- ДОБАВЛЕН ПРОПС
}

function getStatusPresentation(device: Device) {
  return getEffectiveStatus(device.lastSeen, device.status);
}

/**
 * Бейдж соответствия политике (B1.1).
 *
 * `null`/undefined — политика не применяется (нет конфигурации либо оценка
 * выключена): показываем прочерк, а не «соответствует» — иначе отсутствие
 * проверки выглядело бы как положительный результат.
 *
 * Коды нарушений выводятся расшифровкой: администратору нужен смысл («GPS выключен»),
 * а не технический идентификатор.
 */
const COMPLIANCE_LABELS: Record<string, string> = {
  MIN_API_LEVEL: 'Старая версия Android',
  GPS_DISABLED: 'GPS выключен',
  WIFI_DISABLED: 'Wi-Fi выключен',
  BLUETOOTH_ENABLED: 'Bluetooth включён',
  USB_STORAGE_ENABLED: 'USB-накопители не заблокированы',
  LOW_BATTERY: 'Низкий заряд',
  STALE: 'Нет связи',
  // G9 (безопасность) — раньше коды показывались «как есть», без расшифровки.
  ENCRYPTION_DISABLED: 'Хранилище не зашифровано',
  VPN_NOT_ACTIVE: 'Always-on VPN не активен',
  CERT_MISSING: 'Не установлены CA-сертификаты',
  BLUETOOTH_UNEXPECTED_DEVICE: 'Сопряжено Bluetooth-устройство вне списка',
  DEVICE_ROOTED: 'Обнаружен root / отладочная сборка ОС',
  MONITORING_INACTIVE: 'Мониторинг неактивен: accessibility-сервис выключен',
};

function ComplianceBadge({ status, violations }: { status?: ComplianceStatus | null; violations?: string | null }) {
  if (!status) {
    return <span className="text-sm text-gray-400" title="Политика не применяется">—</span>;
  }

  const presentation: { cls: string; label: string } = status === 'OK'
    ? { cls: 'bg-green-100 dark:bg-green-500/15 text-green-700 dark:text-green-300', label: 'Соответствует' }
    : status === 'VIOLATION'
      ? { cls: 'bg-red-100 dark:bg-red-500/15 text-red-700 dark:text-red-300', label: 'Нарушение' }
      : { cls: 'bg-gray-100 text-gray-600', label: 'Неизвестно' };

  const title = violations
    ? violations.split(',').map((c) => COMPLIANCE_LABELS[c.trim()] ?? c.trim()).join(', ')
    : undefined;

  return (
    <span
      title={title ?? (status === 'UNKNOWN' ? 'Устройство ещё не присылало данные' : undefined)}
      className={`inline-flex max-w-full items-center px-2 text-xs leading-5 font-semibold rounded-full ${presentation.cls}`}
    >
      {/* Обрезка по ширине колонки: бейдж не должен вылезать за ячейку (полный текст — в `title`). */}
      <span className="truncate">{presentation.label}</span>
    </span>
  );
}


export default function DevicesTable({
  groupId,
  configurationId,
  search,
  compliance,
  includeDescendants,
  onShowQr, // <-- ДЕСТРУКТУРИЗАЦИЯ
}: DevicesTableProps) {
  useTick(15_000);
  const navigate = useNavigate()
  const { data: devices, isLoading, error } = useDevices({
    groupId,
    configurationId,
    search,
    compliance,
    includeDescendants,
  })
  const { data: groups } = useGroups();
  const bulkAssign = useBulkAssignGroup();
  const deleteMut = useDeleteDevice();

  const [infoModalOpen, setInfoModalOpen] = useState(false);
  const { user } = useAuth();
  /**
   * Право записи (`device:write`) — считается как в `DeviceDetail`: без него кнопка
   * «Записать в конфигурацию» не показывается (сервер проверяет право независимо от UI).
   */
  const canWrite = Boolean(
    user?.roles?.some((role) => role === 'ROLE_ADMIN' || role === 'ROLE_OPERATOR'),
  );

  const [selectedDevice, setSelectedDevice] = useState<Device | null>(null);
  const [selectedInfo, setSelectedInfo] = useState<DeviceInfo | null>(null);
  const [selectedDetailed, setSelectedDetailed] = useState<DetailedInfo[] | null>(null);
  const [editDevice, setEditDevice] = useState<Device | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<Device | null>(null);

  // Подтверждение удаления устройства — нативный `<dialog>` (техдолг №28).
  // «Светлый откат» выключен: случайный клик по фону не должен удалять устройство
  // (04-security-mdm.md §3), фокус ставится на безопасное действие («Отмена»).
  const deleteTitleId = useId();
  const deleteDialogRef = useModalDialog(() => setDeleteTarget(null), deleteTarget !== null);

  const [selected, setSelected] = useState<Set<string>>(new Set());

  // Сброс выбора при смене фильтров/списка — guard в рендере вместо эффекта.
  const deviceIds = useMemo(() => (devices ?? []).map((d) => d.id).join(','), [devices]);
  const [prevDeviceIds, setPrevDeviceIds] = useState(deviceIds);
  if (prevDeviceIds !== deviceIds) {
    setPrevDeviceIds(deviceIds);
    setSelected(new Set());
  }

  const allVisibleSelected =
    devices && devices.length > 0 && devices.every((d) => selected.has(d.id));

  const toggleOne = (id: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
  };

  const toggleAll = () => {
    if (!devices) return;
    if (allVisibleSelected) setSelected(new Set());
    else setSelected(new Set(devices.map((d) => d.id)));
  };

  const clearSelection = () => setSelected(new Set());

  const handleBulkAssign = async (targetGroupId: string | null) => {
    if (selected.size === 0) return;
    try {
      const res = await bulkAssign.mutateAsync({
        deviceIds: Array.from(selected),
        groupId: targetGroupId,
      });
      const gname =
        targetGroupId === null
          ? 'без группы'
          : `«${groups?.find((g) => g.id === targetGroupId)?.name ?? 'группа'}»`;
      toast.success(`Обновлено устройств: ${res.updated} → ${gname}`);
      clearSelection();
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось обновить устройства'));
    }
  };

  const handleDelete = async () => {
    if (!deleteTarget) return;
    try {
      await deleteMut.mutateAsync(deleteTarget.id);
      toast.success('Устройство удалено');
      setDeleteTarget(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось удалить устройство'));
    }
  };

  if (isLoading) {
    return (
      <div className="flex items-center justify-center h-64">
        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-blue-600 dark:border-blue-400"></div>
      </div>
    )
  }

  if (error) {
    return (
      <div className="text-center py-12">
        <p className="text-red-600 dark:text-red-300">Ошибка загрузки устройств</p>
      </div>
    )
  }

  if (!devices || devices.length === 0) {
    return (
      <div className="text-center py-12">
        <Smartphone className="w-12 h-12 mx-auto mb-3 text-gray-300" />
        <p className="text-gray-500">Устройства не найдены</p>
        <p className="text-xs text-gray-400 mt-1">
          Попробуйте изменить фильтры или поиск
        </p>
      </div>
    )
  }

  const handleInfoClick = (e: React.MouseEvent, device: Device) => {
    e.stopPropagation();

    let parsedInfo: DeviceInfo | null = null;
    if (device.info) {
      try {
        parsedInfo = typeof device.info === 'string'
          ? (JSON.parse(device.info) as DeviceInfo)
          : (device.info as DeviceInfo);
      } catch (err) {
        console.error('Ошибка парсинга info:', err);
      }
    }

    let parsedDetailed: DetailedInfo[] | null = null;
    if (device.detailedInfo) {
      try {
        const raw: unknown = typeof device.detailedInfo === 'string'
          ? JSON.parse(device.detailedInfo)
          : device.detailedInfo;
        if (Array.isArray(raw)) {
          parsedDetailed = raw.length > 0 ? [raw[raw.length - 1] as DetailedInfo] : [];
        } else if (raw) {
          parsedDetailed = [raw as DetailedInfo];
        }
      } catch (err) {
        console.error('Ошибка парсинга detailedInfo:', err);
      }
    }

    setSelectedDevice(device);
    setSelectedInfo(parsedInfo);
    setSelectedDetailed(parsedDetailed);
    setInfoModalOpen(true);
  };

  return (
    <>
      {selected.size > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-3 mb-3 px-4 py-2.5 bg-indigo-50 dark:bg-indigo-500/10 border border-indigo-200 dark:border-indigo-500/30 rounded-lg">
          <div className="flex items-center gap-2 text-sm text-indigo-800 dark:text-indigo-300">
            <Layers className="w-4 h-4" />
            Выбрано: <strong>{selected.size}</strong>
          </div>
          <div className="flex items-center gap-2">
            <select
              defaultValue=""
              onChange={(e) => {
                const val = e.target.value;
                if (!val) return;
                handleBulkAssign(val === '__none__' ? null : val);
                e.target.value = '';
              }}
              className="px-3 py-1.5 border border-indigo-300 rounded-md text-sm bg-surface focus:outline-none focus:ring-2 focus:ring-indigo-500/30"
              disabled={bulkAssign.isPending}
            >
              <option value="">Назначить группу…</option>
              <option value="__none__">— снять группу —</option>
              {flattenGroupTree(groups ?? []).map(({ group: g, depth }) => (
                <option key={g.id} value={g.id}>
                  {/* Порядок обхода дерева + полный путь: в нативном <select> иначе иерархию не видно. */}
                  {'\u00A0\u00A0'.repeat(depth)}
                  {depth === 0 ? g.name : groupPathLabel(g, groups ?? [])}
                </option>
              ))}
            </select>
            <button
              onClick={clearSelection}
              className="p-1.5 text-indigo-700 dark:text-indigo-300 hover:bg-indigo-100 dark:bg-indigo-500/15 rounded"
              title="Сбросить выбор"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}

      {/*
        Горизонтальная прокрутка таблицы внутри контейнера (WCAG 1.4.10, гайд
        `responsive-table`): страница не должна переполняться, а таблица обязана
        оставаться читаемой на узком экране. `tabindex` + `role`/`aria-label` делают
        прокрутку доступной с клавиатуры и понятной скринридеру.
      */}
      <div
        className="bg-surface shadow-sm rounded-lg rt-wrap"
        tabIndex={0}
        role="region"
        aria-label="Таблица устройств"
      >
                  <div className="rt-scroll">
                {/* В карточном режиме шапка таблицы скрыта (гайд `responsive-table`), поэтому
                    «выбрать все» выносим отдельной строкой над карточками — видна только на узком
                    контейнере (класс `cards-only`), в табличном режиме работает контрол из шапки. */}
                <div className="cards-only px-3 pt-2">
                  <button
                    type="button"
                    onClick={toggleAll}
                    className="inline-flex items-center gap-2 text-xs font-medium text-gray-600 hover:text-gray-900 transition-colors"
                  >
                    {allVisibleSelected
                      ? <CheckSquare className="w-4 h-4 text-indigo-600 dark:text-indigo-300" />
                      : <Square className="w-4 h-4" />}
                    {allVisibleSelected ? 'Снять все' : 'Выбрать все'}
                  </button>
                </div>
<table className="rt min-w-full table-fixed divide-y divide-border">
          <caption className="sr-only">Таблица устройств</caption>
          <thead className="bg-gray-50">
            <tr>
              <th scope="col" className="w-10 px-3 py-3 text-left align-middle">
                <button
                  type="button"
                  onClick={toggleAll}
                  className="text-gray-500 hover:text-indigo-600 dark:text-indigo-300"
                  title={allVisibleSelected ? 'Снять все' : 'Выбрать все'}
                >
                  {allVisibleSelected
                    ? <CheckSquare className="w-4 h-4 text-indigo-600 dark:text-indigo-300" />
                    : <Square className="w-4 h-4" />}
                </button>
              </th>
              <th scope="col" className="w-[15%] px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider leading-tight align-middle break-words">Устройство</th>
              <th scope="col" className="w-[9%] px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider leading-tight align-middle break-words">Модель</th>
              <th scope="col" className="w-[10%] px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider leading-tight align-middle break-words">Статус</th>
              <th scope="col" className="w-[13%] px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider leading-tight align-middle break-words">Соответствие</th>
              <th scope="col" className="w-[10%] px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider leading-tight align-middle break-words">2FA</th>
              <th scope="col" className="w-[12%] px-3 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider leading-tight align-middle break-words">Последняя активность</th>
              <th scope="col" className="w-44 px-3 py-3 text-center text-xs font-medium text-gray-500 uppercase tracking-wider leading-tight align-middle break-words">Действия</th>
            </tr>
          </thead>
          <tbody className="bg-surface divide-y divide-border">
            {devices.map((device: Device) => {
              const st = getStatusPresentation(device);
              const StatusIcon = st.icon;
              const d = parseServerDate(device.lastSeen);
              const isChecked = selected.has(device.id);
              // Текст «последней активности» считаем один раз: он нужен и в ячейке (обрезается),
              // и в `title` — полный текст остаётся доступен (гайд `single-line-overflow`).
              // Компактный текст для таблицы («2 ч назад»); полная формулировка — в `title` ячейки.
              const lastSeenShort = d ? formatRelativeShort(d) : '—';
              const lastSeenFull = d ? formatDistanceToNow(d, { addSuffix: true, locale: ru }) : '—';

              return (
                <tr
                  key={device.id}
                  className={`cursor-pointer transition-colors ${
                    isChecked ? 'bg-indigo-50/60 dark:bg-indigo-500/10 hover:bg-indigo-50 dark:bg-indigo-500/10' : 'hover:bg-gray-50'
                  }`}
                  onClick={() => navigate(`/devices/${device.id}`)}
                >
                  <td data-label="Выбрать" className="px-3 py-4 whitespace-nowrap">
                    <button
                      type="button"
                      onClick={(e) => { e.stopPropagation(); toggleOne(device.id); }}
                      className="text-gray-500 hover:text-indigo-600 dark:text-indigo-300"
                    >
                      {isChecked
                        ? <CheckSquare className="w-4 h-4 text-indigo-600 dark:text-indigo-300" />
                        : <Square className="w-4 h-4" />}
                    </button>
                  </td>

                  <td data-label="Устройство" className="px-3 py-4">
                    <div className="flex min-w-0 items-center gap-2">
                      <Smartphone className="h-5 w-5 shrink-0 text-gray-400" />
                      <div className="min-w-0">
                        <div
                          className="truncate text-sm font-medium text-gray-900"
                          title={device.name || device.deviceId}
                        >
                          {device.name || device.deviceId}
                        </div>
                        <div className="truncate text-sm text-gray-500" title={device.deviceId}>
                          {device.deviceId}
                        </div>
                      </div>
                    </div>
                  </td>

                  <td data-label="Модель" className="px-3 py-4 text-sm">
                    {/* Значения — столбиком друг под другом; каждое обрезается по ширине колонки,
                        полный текст — в `title` (гайд `single-line-overflow`). */}
                    <div className="truncate text-gray-900" title={device.model || '—'}>
                      {device.model || '—'}
                    </div>
                    <div className="truncate text-gray-500" title={device.manufacturer || '—'}>
                      {device.manufacturer || '—'}
                    </div>
                  </td>

                  <td data-label="Статус" className="px-3 py-4 whitespace-nowrap">
                    <span
                      title={st.label}
                      className={`inline-flex max-w-full items-center px-2 text-xs leading-5 font-semibold rounded-full ${st.bg} ${st.color}`}
                    >
                      <StatusIcon className="h-4 w-4 mr-1 shrink-0" />
                      <span className="truncate">{st.label}</span>
                    </span>
                  </td>

                  <td data-label="Соответствие" className="px-3 py-4">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <ComplianceBadge status={device.complianceStatus} violations={device.complianceViolations} />
                      {/* Root — отдельно от compliance: виден даже когда политика соответствия снята. */}
                      {device.securityRooted === true && (
                        <span
                          title="На устройстве обнаружен root или отладочная сборка ОС"
                          className="inline-flex max-w-full shrink-0 items-center px-2 text-xs leading-5 font-semibold rounded-full bg-red-600 text-white"
                        >
                          ROOT
                        </span>
                      )}
                      {/* Режим «Потеряно» (анти-кража, V66): устройство заблокировано и следится. */}
                      {device.lostMode === true && (
                        <span
                          title="Включён режим «Потеряно»: устройство заблокировано, показывает контакты для возврата и передаёт геолокацию чаще"
                          className="inline-flex max-w-full shrink-0 items-center px-2 text-xs leading-5 font-semibold rounded-full bg-red-600 text-white"
                        >
                          ПОТЕРЯНО
                        </span>
                      )}
                    </div>
                  </td>

                  {/* Второй фактор (TOTP) на устройстве — состояние с устройства, а не настройка (V49).
                      «Нет данных» (прочерк) — не то же самое, что «выключено»: старые APK признак не сообщают. */}
                  <td data-label="2FA" className="px-3 py-4 text-left whitespace-nowrap">
                    {device.securityTotpEnabled === true ? (
                      <span
                        title="На устройстве включён второй фактор (TOTP) для входа в админ-панель"
                        className="inline-flex max-w-full items-center px-2 text-xs leading-5 font-semibold rounded-full bg-emerald-50 text-emerald-700 dark:bg-emerald-500/10 dark:text-emerald-300"
                      >
                        <span className="truncate">2FA</span>
                      </span>
                    ) : device.securityTotpEnabled === false ? (
                      <span
                        title="Второй фактор на устройстве не включён"
                        className="inline-flex max-w-full items-center px-2 text-xs leading-5 font-semibold rounded-full bg-amber-50 text-amber-700 dark:bg-amber-500/10 dark:text-amber-300"
                      >
                        <span className="truncate">нет 2FA</span>
                      </span>
                    ) : (
                      <span
                        className="text-sm text-gray-400"
                        title="Устройство не сообщало этот признак (APK без поддержки)"
                      >
                        —
                      </span>
                    )}
                  </td>

                  <td data-label="Последняя активность" className="px-3 py-4 text-sm text-gray-500">
                    <span className="block truncate" title={lastSeenFull}>{lastSeenShort}</span>
                  </td>

                  <td className="px-3 py-4 whitespace-nowrap rt-actions">
                    {/* Действия — рядом иконок (как в «Конфигурациях»): меню-«три точки» заменено
                        на явные кнопки. Паттерн `row-actions`/`row-action-*` (index.css): в покое
                        группа приглушена, при наведении на строку — полный тон. */}
                    <div className="row-actions flex items-center justify-center gap-1">
                      {onShowQr && (
                        <button
                          type="button"
                          title="QR-код для развёртывания"
                          aria-label={`QR-код для развёртывания: ${device.name || device.deviceId}`}
                          onClick={(e) => {
                            e.stopPropagation();
                            onShowQr({ id: device.deviceId, name: device.name || device.deviceId });
                          }}
                          className="row-action row-action-link touch-target"
                        >
                          <QrCode className="h-4 w-4" />
                        </button>
                      )}
                      <button
                        type="button"
                        title="Детальная информация"
                        aria-label={`Детальная информация: ${device.name || device.deviceId}`}
                        onClick={(e) => handleInfoClick(e, device)}
                        className="row-action row-action-info touch-target"
                      >
                        <Eye className="h-4 w-4" />
                      </button>
                      <button
                        type="button"
                        title="Редактировать"
                        aria-label={`Редактировать: ${device.name || device.deviceId}`}
                        onClick={(e) => {
                          e.stopPropagation();
                          setEditDevice(device);
                        }}
                        className="row-action row-action-edit touch-target"
                      >
                        <Pencil className="h-4 w-4" />
                      </button>
                      <button
                        type="button"
                        title="Удалить"
                        aria-label={`Удалить: ${device.name || device.deviceId}`}
                        onClick={(e) => {
                          e.stopPropagation();
                          setDeleteTarget(device);
                        }}
                        className="row-action row-action-delete touch-target"
                      >
                        <Trash2 className="h-4 w-4" />
                      </button>
                    </div>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
          </div>
      </div>

      {editDevice && (
        <DeviceFormModal
          key={editDevice.id}
          mode="edit"
          device={editDevice}
          onClose={() => setEditDevice(null)}
        />
      )}

      <DeviceInfoModal
        isOpen={infoModalOpen}
        onClose={() => setInfoModalOpen(false)}
        deviceInfo={selectedInfo ?? undefined}
        detailedInfo={selectedDetailed}
        deviceName={selectedDevice?.name || selectedDevice?.deviceId}
        configurationId={selectedDevice?.configurationId}
        canWrite={canWrite}
      />

      {deleteTarget && (
        <dialog
          ref={deleteDialogRef}
          className="modal-dialog is-card max-w-sm p-6"
          aria-labelledby={deleteTitleId}
        >
          <div className="flex items-start gap-3 mb-4">
            <div className="p-2 bg-red-50 dark:bg-red-500/10 rounded-lg flex-shrink-0">
              <AlertTriangle className="w-5 h-5 text-red-600 dark:text-red-300" />
            </div>
            <div className="min-w-0">
              <h3 id={deleteTitleId} className="text-lg font-semibold text-gray-900">Удалить устройство?</h3>
              <p className="text-sm text-gray-600 mt-1">
                Устройство <strong>{deleteTarget.name || deleteTarget.deviceId}</strong> будет удалено
                безвозвратно. Команды этого устройства также будут удалены.
              </p>
              <p className="text-xs text-gray-400 mt-2">
                ID: <code>{deleteTarget.deviceId}</code>
              </p>
            </div>
          </div>
          <div className="flex justify-end gap-2">
            <button
              type="button"
              onClick={() => setDeleteTarget(null)}
              disabled={deleteMut.isPending}
              className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg disabled:opacity-50"
              autoFocus
            >
              Отмена
            </button>
            <button
              type="button"
              onClick={handleDelete}
              disabled={deleteMut.isPending}
              className="px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 disabled:opacity-50 inline-flex items-center"
            >
              <Trash2 className="w-4 h-4 mr-1.5" />
              {deleteMut.isPending ? 'Удаление…' : 'Удалить'}
            </button>
          </div>
        </dialog>
      )}
    </>
  );
}
