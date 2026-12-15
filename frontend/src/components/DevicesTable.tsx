import React, { useEffect, useId, useMemo, useState } from 'react'
import { createPortal } from 'react-dom'
import { useNavigate } from 'react-router'
import { useDevices, useDeleteDevice } from '../api/devices'
import { useAuth } from '../contexts/auth'
import { useGroups, useBulkAssignGroup } from '../api/groups'
import { formatDistanceToNow } from 'date-fns'
import { ru } from 'date-fns/locale'
import {
  Smartphone, MoreVertical, CheckSquare, Square, X,
  Layers, Eye, Pencil, Trash2, AlertTriangle, QrCode,
} from 'lucide-react'
import type { ComplianceStatus, Device, DeviceInfo, DetailedInfo } from '../types'
import DeviceInfoModal from './DeviceInfoModal';
import { useTick } from '../hooks/useTick';
import { useModalDialog } from '../hooks/useModalDialog';
import { parseServerDate } from '../utils/date';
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
      className={`px-2 inline-flex text-xs leading-5 font-semibold rounded-full ${presentation.cls}`}
    >
      {presentation.label}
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

  const [menuOpenFor, setMenuOpenFor] = useState<string | null>(null);
  /**
   * Координаты выпадающего меню действий.
   *
   * Меню рисуется в портале с `position: fixed`, а не как `absolute` внутри ячейки:
   * контейнер таблицы теперь прокручивается по горизонтали (`.table-scroll`,
   * `overflow-x: auto`), а любой `overflow` у предка обрезает `absolute`-потомка.
   * Портал + `fixed` выводят меню из системы координат таблицы, поэтому оно
   * остаётся видимым на узких экранах (гайд `viewport-aware-dropdowns`, вариант
   * без anchor-positioning — он у нас не Baseline).
   */
  const [menuAnchor, setMenuAnchor] = useState<{ right: number; top: number } | null>(null);
  /** Устройство, для которого открыто меню действий (нужен полный объект: id → объект). */
  const menuDevice = useMemo(
    () => (menuOpenFor ? (devices ?? []).find((d) => d.id === menuOpenFor) ?? null : null),
    [menuOpenFor, devices],
  );
  /**
   * Меню действий закрывается по `Escape`. Прокрутка/изменение размеров сдвинули бы
   * кнопку относительно меню (`fixed`-координаты посчитаны в момент открытия), поэтому
   * закрываем и в этом случае — «висящее» меню хуже, чем повторное открытие.
   */
  useEffect(() => {
    if (!menuOpenFor) return;
    const close = () => { setMenuOpenFor(null); setMenuAnchor(null); };
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') close(); };
    window.addEventListener('keydown', onKey);
    window.addEventListener('resize', close);
    window.addEventListener('scroll', close, true);
    return () => {
      window.removeEventListener('keydown', onKey);
      window.removeEventListener('resize', close);
      window.removeEventListener('scroll', close, true);
    };
  }, [menuOpenFor]);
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
    setMenuOpenFor(null);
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
<table className="rt min-w-full divide-y divide-border">
          <caption className="sr-only">Таблица устройств</caption>
          <thead className="bg-gray-50">
            <tr>
              <th scope="col" className="px-3 py-3 w-10">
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
              <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Устройство</th>
              <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Модель</th>
              <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Статус</th>
              <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Соответствие</th>
              <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">2FA</th>
              <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Последняя активность</th>
              <th scope="col" className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Действия</th>
            </tr>
          </thead>
          <tbody className="bg-surface divide-y divide-border">
            {devices.map((device: Device) => {
              const st = getStatusPresentation(device);
              const StatusIcon = st.icon;
              const d = parseServerDate(device.lastSeen);
              const isChecked = selected.has(device.id);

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

                  <td data-label="Устройство" className="px-6 py-4 whitespace-nowrap">
                    <div className="flex items-center">
                      <Smartphone className="h-5 w-5 text-gray-400 mr-3" />
                      <div>
                        <div className="text-sm font-medium text-gray-900">
                          {device.name || device.deviceId}
                        </div>
                        <div className="text-sm text-gray-500">{device.deviceId}</div>
                      </div>
                    </div>
                  </td>

                  <td data-label="Модель" className="px-6 py-4 whitespace-nowrap">
                    <div className="text-sm text-gray-900">{device.model || '—'}</div>
                    <div className="text-sm text-gray-500">
                      {device.manufacturer || '—'}
                      {device.androidVersion && device.androidVersion !== '0'
                        ? ` · Android ${device.androidVersion}`
                        : ''}
                      {device.apiLevel ? ` (API ${device.apiLevel})` : ''}
                    </div>
                  </td>

                  <td data-label="Статус" className="px-6 py-4 whitespace-nowrap">
                    <span className={`px-2 inline-flex text-xs leading-5 font-semibold rounded-full ${st.bg} ${st.color}`}>
                      <StatusIcon className="h-4 w-4 mr-1" />
                      {st.label}
                    </span>
                  </td>

                  <td data-label="Соответствие" className="px-6 py-4 whitespace-nowrap">
                    <div className="flex items-center gap-2">
                      <ComplianceBadge status={device.complianceStatus} violations={device.complianceViolations} />
                      {/* Root — отдельно от compliance: виден даже когда политика соответствия снята. */}
                      {device.securityRooted === true && (
                        <span
                          title="На устройстве обнаружен root или отладочная сборка ОС"
                          className="px-2 inline-flex text-xs leading-5 font-semibold rounded-full bg-red-600 text-white"
                        >
                          ROOT
                        </span>
                      )}
                    </div>
                  </td>

                  {/* Второй фактор (TOTP) на устройстве — состояние с устройства, а не настройка (V49).
                      «Нет данных» (прочерк) — не то же самое, что «выключено»: старые APK признак не сообщают. */}
                  <td data-label="2FA" className="px-6 py-4 whitespace-nowrap">
                    {device.securityTotpEnabled === true ? (
                      <span
                        title="На устройстве включён второй фактор (TOTP) для входа в админ-панель"
                        className="px-2 inline-flex text-xs leading-5 font-semibold rounded-full bg-emerald-50 text-emerald-700 dark:bg-emerald-500/10 dark:text-emerald-300"
                      >
                        2FA
                      </span>
                    ) : device.securityTotpEnabled === false ? (
                      <span
                        title="Второй фактор на устройстве не включён"
                        className="px-2 inline-flex text-xs leading-5 font-semibold rounded-full bg-amber-50 text-amber-700 dark:bg-amber-500/10 dark:text-amber-300"
                      >
                        нет 2FA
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

                  <td data-label="Последняя активность" className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                    {d ? formatDistanceToNow(d, { addSuffix: true, locale: ru }) : '—'}
                  </td>

                  <td className="px-4 py-4 whitespace-nowrap text-sm font-medium sm:px-6 rt-actions">
                    <div className="flex justify-end">
                      <button
                        onClick={(e) => {
                          e.preventDefault();
                          e.stopPropagation();
                          if (menuOpenFor === device.id) {
                            setMenuOpenFor(null);
                            setMenuAnchor(null);
                            return;
                          }
                          // Координаты считаем от кнопки (`fixed`-позиционирование):
                          // `right` — от правого края окна, чтобы меню не уезжало
                          // за экран на телефоне.
                          const rect = e.currentTarget.getBoundingClientRect();
                          setMenuAnchor({
                            right: Math.max(8, window.innerWidth - rect.right),
                            top: rect.bottom + 4,
                          });
                          setMenuOpenFor(device.id);
                        }}
                        aria-label={`Действия: ${device.name || device.deviceId}`}
                        aria-expanded={menuOpenFor === device.id}
                        className="touch-target text-gray-400 hover:text-gray-600 p-2 rounded-full hover:bg-gray-100 transition-colors"
                      >
                        <MoreVertical className="h-5 w-5" />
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

      {/*
        Выпадающее меню действий — в портале с `position: fixed`.
        Внутри ячейки оно было бы обрезано прокруткой контейнера таблицы
        (`.table-scroll` → `overflow-x: auto`); координаты берём от кнопки.
      */}
      {menuOpenFor && menuAnchor && menuDevice && createPortal(
        <>
          <div
            className="fixed inset-0 z-40"
            onClick={(e) => { e.stopPropagation(); setMenuOpenFor(null); setMenuAnchor(null); }}
          />
          <div
            style={{ top: menuAnchor.top, right: menuAnchor.right }}
            className="fixed z-50 w-56 max-w-[calc(100vw-1rem)] bg-surface rounded-lg shadow-xl border border-border py-1 ring-1 ring-black ring-opacity-5"
          >
            {onShowQr && (
              <button
                onClick={(e) => {
                  e.stopPropagation();
                  setMenuOpenFor(null);
                  setMenuAnchor(null);
                  onShowQr({
                    id: menuDevice.deviceId,
                    name: menuDevice.name || menuDevice.deviceId,
                  });
                }}
                className="w-full text-left px-4 py-3 text-sm text-gray-700 hover:bg-blue-50 dark:bg-blue-500/10 hover:text-blue-700 dark:text-blue-300 flex items-center transition-colors"
              >
                <QrCode className="w-4 h-4 mr-3 text-blue-500 dark:text-blue-400" />
                QR-код для развертывания
              </button>
            )}

            <button
              onClick={(e) => {
                // Меню теперь вне таблицы (портал), поэтому закрываем его явно —
                // иначе оно осталось бы висеть поверх открытой модалки.
                setMenuOpenFor(null);
                setMenuAnchor(null);
                handleInfoClick(e, menuDevice);
              }}
              className="w-full text-left px-4 py-3 text-sm text-gray-700 hover:bg-indigo-50 dark:bg-indigo-500/10 hover:text-indigo-700 dark:text-indigo-300 flex items-center transition-colors"
            >
              <Eye className="w-4 h-4 mr-3 text-indigo-500 dark:text-indigo-400" />
              Детальная информация
            </button>
            <button
              onClick={(e) => {
                e.stopPropagation();
                setMenuOpenFor(null);
                setMenuAnchor(null);
                setEditDevice(menuDevice);
              }}
              className="w-full text-left px-4 py-3 text-sm text-gray-700 hover:bg-emerald-50 dark:bg-emerald-500/10 hover:text-emerald-700 dark:text-emerald-300 flex items-center transition-colors"
            >
              <Pencil className="w-4 h-4 mr-3 text-emerald-600 dark:text-emerald-300" />
              Редактировать
            </button>
            <div className="border-t border-border my-1" />
            <button
              onClick={(e) => {
                e.stopPropagation();
                setMenuOpenFor(null);
                setMenuAnchor(null);
                setDeleteTarget(menuDevice);
              }}
              className="w-full text-left px-4 py-3 text-sm text-red-600 dark:text-red-300 hover:bg-red-50 dark:bg-red-500/10 flex items-center transition-colors"
            >
              <Trash2 className="w-4 h-4 mr-3 text-red-500 dark:text-red-400" />
              Удалить
            </button>
          </div>
        </>,
        document.body,
      )}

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
