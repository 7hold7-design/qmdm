import React, { useMemo, useState } from 'react'
import { useNavigate } from 'react-router'
import { useDevices, useDeleteDevice } from '../api/devices'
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
import { parseServerDate } from '../utils/date';
import { getEffectiveStatus } from '../utils/deviceStatus';
import toast from 'react-hot-toast';
import { getApiErrorMessage } from '../utils/apiError';
import DeviceFormModal from './DeviceFormModal';

interface DevicesTableProps {
  groupId?: string;
  configurationId?: string;
  search?: string;
  /** Фильтр по соответствию политике (B1.1): `OK` | `VIOLATION` | `UNKNOWN`. */
  compliance?: string;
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
  USB_STORAGE_ENABLED: 'USB-накопитель',
  LOW_BATTERY: 'Низкий заряд',
  STALE: 'Нет связи',
};

function ComplianceBadge({ status, violations }: { status?: ComplianceStatus | null; violations?: string | null }) {
  if (!status) {
    return <span className="text-sm text-gray-400" title="Политика не применяется">—</span>;
  }

  const presentation: { cls: string; label: string } = status === 'OK'
    ? { cls: 'bg-green-100 text-green-700', label: 'Соответствует' }
    : status === 'VIOLATION'
      ? { cls: 'bg-red-100 text-red-700', label: 'Нарушение' }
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
  onShowQr, // <-- ДЕСТРУКТУРИЗАЦИЯ
}: DevicesTableProps) {
  useTick(15_000);
  const navigate = useNavigate()
  const { data: devices, isLoading, error } = useDevices({ groupId, configurationId, search, compliance })
  const { data: groups } = useGroups();
  const bulkAssign = useBulkAssignGroup();
  const deleteMut = useDeleteDevice();

  const [menuOpenFor, setMenuOpenFor] = useState<string | null>(null);
  const [infoModalOpen, setInfoModalOpen] = useState(false);
  const [selectedDevice, setSelectedDevice] = useState<Device | null>(null);
  const [selectedInfo, setSelectedInfo] = useState<DeviceInfo | null>(null);
  const [selectedDetailed, setSelectedDetailed] = useState<DetailedInfo[] | null>(null);
  const [editDevice, setEditDevice] = useState<Device | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<Device | null>(null);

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
        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-blue-600"></div>
      </div>
    )
  }

  if (error) {
    return (
      <div className="text-center py-12">
        <p className="text-red-600">Ошибка загрузки устройств</p>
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
        <div className="flex flex-wrap items-center justify-between gap-3 mb-3 px-4 py-2.5 bg-indigo-50 border border-indigo-200 rounded-lg">
          <div className="flex items-center gap-2 text-sm text-indigo-800">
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
              className="px-3 py-1.5 border border-indigo-300 rounded-md text-sm bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500/30"
              disabled={bulkAssign.isPending}
            >
              <option value="">Назначить группу…</option>
              <option value="__none__">— снять группу —</option>
              {groups?.map((g) => (
                <option key={g.id} value={g.id}>{g.name}</option>
              ))}
            </select>
            <button
              onClick={clearSelection}
              className="p-1.5 text-indigo-700 hover:bg-indigo-100 rounded"
              title="Сбросить выбор"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>
      )}

      <div className="bg-white shadow-sm rounded-lg overflow-visible">
        <table className="min-w-full divide-y divide-gray-200">
          <thead className="bg-gray-50">
            <tr>
              <th className="px-3 py-3 w-10">
                <button
                  type="button"
                  onClick={toggleAll}
                  className="text-gray-500 hover:text-indigo-600"
                  title={allVisibleSelected ? 'Снять все' : 'Выбрать все'}
                >
                  {allVisibleSelected
                    ? <CheckSquare className="w-4 h-4 text-indigo-600" />
                    : <Square className="w-4 h-4" />}
                </button>
              </th>
              <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Устройство</th>
              <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Модель</th>
              <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Статус</th>
              <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Соответствие</th>
              <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Последняя активность</th>
              <th className="px-6 py-3 text-left text-xs font-medium text-gray-500 uppercase tracking-wider">Действия</th>
            </tr>
          </thead>
          <tbody className="bg-white divide-y divide-gray-200">
            {devices.map((device: Device) => {
              const st = getStatusPresentation(device);
              const StatusIcon = st.icon;
              const d = parseServerDate(device.lastSeen);
              const isChecked = selected.has(device.id);

              return (
                <tr
                  key={device.id}
                  className={`cursor-pointer transition-colors ${
                    isChecked ? 'bg-indigo-50/60 hover:bg-indigo-50' : 'hover:bg-gray-50'
                  }`}
                  onClick={() => navigate(`/devices/${device.id}`)}
                >
                  <td className="px-3 py-4 whitespace-nowrap">
                    <button
                      type="button"
                      onClick={(e) => { e.stopPropagation(); toggleOne(device.id); }}
                      className="text-gray-500 hover:text-indigo-600"
                    >
                      {isChecked
                        ? <CheckSquare className="w-4 h-4 text-indigo-600" />
                        : <Square className="w-4 h-4" />}
                    </button>
                  </td>

                  <td className="px-6 py-4 whitespace-nowrap">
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

                  <td className="px-6 py-4 whitespace-nowrap">
                    <div className="text-sm text-gray-900">{device.model || '—'}</div>
                    <div className="text-sm text-gray-500">
                      {device.manufacturer || '—'}
                      {device.androidVersion && device.androidVersion !== '0'
                        ? ` · Android ${device.androidVersion}`
                        : ''}
                      {device.apiLevel ? ` (API ${device.apiLevel})` : ''}
                    </div>
                  </td>

                  <td className="px-6 py-4 whitespace-nowrap">
                    <span className={`px-2 inline-flex text-xs leading-5 font-semibold rounded-full ${st.bg} ${st.color}`}>
                      <StatusIcon className="h-4 w-4 mr-1" />
                      {st.label}
                    </span>
                  </td>

                  <td className="px-6 py-4 whitespace-nowrap">
                    <ComplianceBadge status={device.complianceStatus} violations={device.complianceViolations} />
                  </td>

                  <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-500">
                    {d ? formatDistanceToNow(d, { addSuffix: true, locale: ru }) : '—'}
                  </td>

                  <td className="px-6 py-4 whitespace-nowrap text-sm font-medium">
                    <div className="relative flex justify-end">
                      <button
                        onClick={(e) => {
                          e.preventDefault();
                          e.stopPropagation();
                          setMenuOpenFor(menuOpenFor === device.id ? null : device.id);
                        }}
                        className="text-gray-400 hover:text-gray-600 p-2 rounded-full hover:bg-gray-100 transition-colors"
                      >
                        <MoreVertical className="h-5 w-5" />
                      </button>

                      {menuOpenFor === device.id && (
                        <>
                          <div
                            className="fixed inset-0 z-10"
                            onClick={(e) => { e.stopPropagation(); setMenuOpenFor(null); }}
                          ></div>
                          <div className="absolute right-0 mt-8 w-56 bg-white rounded-lg shadow-xl z-20 border border-gray-200 py-1 ring-1 ring-black ring-opacity-5">
                            
                            {/* --- ПУНКТ МЕНЮ ДЛЯ QR-КОДА --- */}
                            {onShowQr && (
                              <button
                                onClick={(e) => {
                                  e.stopPropagation();
                                  setMenuOpenFor(null);
                                  onShowQr({ 
                                    id: device.deviceId, 
                                    name: device.name || device.deviceId 
                                  });
                                }}
                                className="w-full text-left px-4 py-3 text-sm text-gray-700 hover:bg-blue-50 hover:text-blue-700 flex items-center transition-colors"
                              >
                                <QrCode className="w-4 h-4 mr-3 text-blue-500" />
                                QR-код для развертывания
                              </button>
                            )}
                            {/* ------------------------------ */}

                            <button
                              onClick={(e) => handleInfoClick(e, device)}
                              className="w-full text-left px-4 py-3 text-sm text-gray-700 hover:bg-indigo-50 hover:text-indigo-700 flex items-center transition-colors"
                            >
                              <Eye className="w-4 h-4 mr-3 text-indigo-500" />
                              Детальная информация
                            </button>
                            <button
                              onClick={(e) => {
                                e.stopPropagation();
                                setMenuOpenFor(null);
                                setEditDevice(device);
                              }}
                              className="w-full text-left px-4 py-3 text-sm text-gray-700 hover:bg-emerald-50 hover:text-emerald-700 flex items-center transition-colors"
                            >
                              <Pencil className="w-4 h-4 mr-3 text-emerald-600" />
                              Редактировать
                            </button>
                            <div className="border-t border-gray-100 my-1" />
                            <button
                              onClick={(e) => {
                                e.stopPropagation();
                                setMenuOpenFor(null);
                                setDeleteTarget(device);
                              }}
                              className="w-full text-left px-4 py-3 text-sm text-red-600 hover:bg-red-50 flex items-center transition-colors"
                            >
                              <Trash2 className="w-4 h-4 mr-3 text-red-500" />
                              Удалить
                            </button>
                          </div>
                        </>
                      )}
                    </div>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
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
      />

      {deleteTarget && (
        <div className="fixed inset-0 bg-black/50 z-50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl shadow-2xl w-full max-w-sm p-6">
            <div className="flex items-start gap-3 mb-4">
              <div className="p-2 bg-red-50 rounded-lg flex-shrink-0">
                <AlertTriangle className="w-5 h-5 text-red-600" />
              </div>
              <div className="min-w-0">
                <h3 className="text-lg font-semibold text-gray-900">Удалить устройство?</h3>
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
                onClick={() => setDeleteTarget(null)}
                disabled={deleteMut.isPending}
                className="px-4 py-2 text-gray-700 hover:bg-gray-100 rounded-lg disabled:opacity-50"
              >
                Отмена
              </button>
              <button
                onClick={handleDelete}
                disabled={deleteMut.isPending}
                className="px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 disabled:opacity-50 inline-flex items-center"
              >
                <Trash2 className="w-4 h-4 mr-1.5" />
                {deleteMut.isPending ? 'Удаление…' : 'Удалить'}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
