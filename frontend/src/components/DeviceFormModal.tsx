import React, { useId, useMemo, useState } from 'react';
import { X, Save, Plus, Cpu } from 'lucide-react';
import toast from 'react-hot-toast';
import { useGroups } from '../api/groups';
import GroupSelect from './GroupSelect';
import { useConfigurations } from '../api/configurations';
import { useCreateDevice, useUpdateDevice } from '../api/devices';
import type { Device, DeviceRequest } from '../types';
import { useModalDialog } from '../hooks/useModalDialog';

interface Props {
  mode: 'create' | 'edit';
  device?: Device | null;
  onClose: () => void;
  onSuccess?: () => void;
}

/** Значение из device.info: произвольная JSON-структура. */
type InfoValue = string | number | boolean | null | undefined;

/** Безопасный парсинг device.info (строкой или объектом). */
function parseDeviceInfo(raw: unknown): Record<string, InfoValue> {
  if (!raw) return {};
  if (typeof raw === 'object') return raw as Record<string, InfoValue>;
  try {
    const parsed: unknown = JSON.parse(raw as string);
    return (parsed && typeof parsed === 'object') ? (parsed as Record<string, InfoValue>) : {};
  } catch {
    return {};
  }
}

/** Пустое ли значение (null/undefined/пустая строка). */
function isBlank(v: InfoValue): boolean {
  return v == null || (typeof v === 'string' && v.trim() === '');
}

/**
 * "Значимое" значение — не пустое и не placeholder "Unknown".
 * Именно для model/manufacturer: когда устройство ещё не прислало info,
 * бэк ставит "Unknown", и это надо трактовать как «не заполнено».
 */
function isMeaningful(v: InfoValue): boolean {
  return !isBlank(v) && v !== 'Unknown';
}

/** Приводит значение из info к строке (для полей формы). */
function asString(v: InfoValue): string {
  return v == null ? '' : String(v);
}

/**
 * Подпись «получено с устройства».
 *
 * <p>Компонент объявлен на уровне модуля (а не внутри {@code DeviceFormModal}),
 * иначе он создавался заново на каждом рендере и React сбрасывал его состояние
 * (правило {@code react-hooks/static-components}).
 */
function FromInfo({ active }: { active: boolean }) {
  if (!active) return null;
  return (
    <p className="mt-1 text-xs text-indigo-600 dark:text-indigo-300 inline-flex items-center gap-1">
      <Cpu className="w-3 h-3" />
      получено с устройства
    </p>
  );
}

/** Начальное состояние формы. */
function emptyForm(): DeviceRequest {
  return {
    deviceId: '',
    name: '',
    model: '',
    manufacturer: '',
    groupId: '',
    configurationId: '',
    imei: '',
    serial: '',
    phone: '',
  };
}

/** Начальное состояние формы по устройству (без setState в effect). */
function formFromDevice(device: Device, info: Record<string, InfoValue>, props: Record<string, string>): DeviceRequest {
  return {
    deviceId: device.deviceId,
    name: device.name ?? '',
    // model / manufacturer: device → info → ""
    model: isMeaningful(device.model)
      ? device.model
      : (isMeaningful(info.model) ? asString(info.model) : ''),
    manufacturer: isMeaningful(device.manufacturer)
      ? device.manufacturer
      : (isMeaningful(info.manufacturer) ? asString(info.manufacturer) : ''),
    groupId: device.groupId ?? '',
    configurationId: device.configurationId ?? '',
    // imei / serial / phone: properties → info
    imei: !isBlank(props.imei) ? props.imei : asString(info.imei),
    serial: !isBlank(props.serial) ? props.serial : asString(info.serial),
    phone: !isBlank(props.phone) ? props.phone : asString(info.phone),
  };
}

export default function DeviceFormModal({ mode, device, onClose, onSuccess }: Props) {
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);
  const { data: groups } = useGroups();
  const { data: configurations } = useConfigurations();
  const createMut = useCreateDevice();
  const updateMut = useUpdateDevice();

  const info = useMemo(() => parseDeviceInfo(device?.info), [device]);
  const props = useMemo(
    () => ((device?.properties ?? {}) as Record<string, string>),
    [device]
  );

  // Откуда взято текущее значение (для бейджа «с устройства»)
  const sources = useMemo(() => ({
    model:        isMeaningful(device?.model)        ? 'device' :
                  isMeaningful(info.model)           ? 'info'   : null,
    manufacturer: isMeaningful(device?.manufacturer) ? 'device' :
                  isMeaningful(info.manufacturer)    ? 'info'   : null,
    imei:         !isBlank(props.imei)               ? 'props'  :
                  !isBlank(info.imei)                ? 'info'   : null,
    serial:       !isBlank(props.serial)             ? 'props'  :
                  !isBlank(info.serial)              ? 'info'   : null,
    phone:        !isBlank(props.phone)              ? 'props'  :
                  !isBlank(info.phone)               ? 'info'   : null,
  }), [device, info, props]);

  // Начальное значение вычисляется один раз при монтировании — вместо setState в
  // useEffect. Родитель пересоздаёт модалку через key={device?.id}, поэтому при
  // смене устройства состояние корректно переинициализируется.
  const [form, setForm] = useState<DeviceRequest>(() => {
    if (mode === 'edit' && device) {
      return formFromDevice(device, info, props);
    }
    return emptyForm();
  });

  const saving = createMut.isPending || updateMut.isPending;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (mode === 'create' && !form.deviceId?.trim()) {
      toast.error('Device ID обязателен');
      return;
    }
    try {
      if (mode === 'create') {
        await createMut.mutateAsync(form);
        toast.success('Устройство добавлено');
      } else if (device) {
        await updateMut.mutateAsync({ id: device.id, data: form });
        toast.success('Устройство обновлено');
      }
      onSuccess?.();
      onClose();
    } catch (err: unknown) {
      const message = (err as { response?: { data?: { message?: string } } })
        ?.response?.data?.message;
      toast.error(message || 'Ошибка сохранения');
    }
  };

  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-2xl" aria-labelledby={titleId}>
      <div className="bg-surface rounded-2xl shadow-2xl max-h-[calc(100dvh-2rem)] flex flex-col">
        <div className="flex items-center justify-between gap-3 px-4 py-4 border-b border-border flex-shrink-0 sm:px-6">
          <h2 id={titleId} className="text-lg font-semibold text-gray-900 min-w-0">
            {mode === 'create' ? 'Новое устройство' : `Редактировать: ${device?.name || device?.deviceId}`}
          </h2>
          <button
            onClick={() => dialogRef.current?.close()}
            aria-label="Закрыть"
            className="touch-target p-1 hover:bg-gray-100 rounded flex-shrink-0"
          >
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="flex-1 min-h-0 overflow-auto flex flex-col">
          <div className="p-4 space-y-4 flex-1 sm:p-6">
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">
                Device ID {mode === 'create' && <span className="text-red-500 dark:text-red-400">*</span>}
              </label>
              <input
                type="text"
                value={form.deviceId ?? ''}
                onChange={(e) => setForm({ ...form, deviceId: e.target.value })}
                disabled={mode === 'edit'}
                required={mode === 'create'}
                className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2 disabled:bg-gray-50 disabled:text-gray-500"
              />
              {mode === 'edit' && (
                <p className="text-xs text-gray-500 mt-1">ID нельзя изменить</p>
              )}
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Название</label>
                <input
                  type="text"
                  value={form.name ?? ''}
                  onChange={(e) => setForm({ ...form, name: e.target.value })}
                  className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2"
                />
              </div>

              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Модель</label>
                <input
                  type="text"
                  value={form.model ?? ''}
                  onChange={(e) => setForm({ ...form, model: e.target.value })}
                  className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2"
                />
                <FromInfo active={sources.model === 'info'} />
              </div>

              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Производитель</label>
                <input
                  type="text"
                  value={form.manufacturer ?? ''}
                  onChange={(e) => setForm({ ...form, manufacturer: e.target.value })}
                  className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2"
                />
                <FromInfo active={sources.manufacturer === 'info'} />
              </div>

              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">IMEI</label>
                <input
                  type="text"
                  value={form.imei ?? ''}
                  onChange={(e) => setForm({ ...form, imei: e.target.value })}
                  className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2"
                />
                <FromInfo active={sources.imei === 'info'} />
              </div>

              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Серийный номер</label>
                <input
                  type="text"
                  value={form.serial ?? ''}
                  onChange={(e) => setForm({ ...form, serial: e.target.value })}
                  className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2"
                />
                <FromInfo active={sources.serial === 'info'} />
              </div>

              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Телефон</label>
                <input
                  type="text"
                  value={form.phone ?? ''}
                  onChange={(e) => setForm({ ...form, phone: e.target.value })}
                  className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2"
                />
                <FromInfo active={sources.phone === 'info'} />
              </div>

              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1" htmlFor="device-group">
                  Группа
                </label>
                {/* Дерево компаний и проектов: порядок узлов и полный путь — см. GroupSelect. */}
                <GroupSelect
                  id="device-group"
                  groups={groups ?? []}
                  value={form.groupId ?? null}
                  onChange={(groupId) => setForm({ ...form, groupId })}
                  emptyLabel="— Без группы —"
                  className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2 bg-surface"
                />
              </div>

              <div className="sm:col-span-2">
                <label className="block text-sm font-medium text-gray-700 mb-1">Конфигурация</label>
                <select
                  value={form.configurationId ?? ''}
                  onChange={(e) => setForm({ ...form, configurationId: e.target.value || null })}
                  className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2 bg-surface"
                >
                  <option value="">— Без конфигурации —</option>
                  {configurations?.map((c) => (
                    <option key={c.id} value={c.id}>{c.name}</option>
                  ))}
                </select>
              </div>
            </div>

            {mode === 'edit' && (
              <div className="text-xs text-gray-500 bg-gray-50 border border-border rounded-lg p-3 space-y-1">
                <p>
                  Поля с бейджем <span className="text-indigo-600 dark:text-indigo-300">«получено с устройства»</span> сейчас
                  показывают данные из последнего отчёта <code>info</code> (MDM-клиент).
                </p>
                <p>
                  Если очистить такое поле и сохранить — при следующем сохранении значение снова
                  подтянется из <code>info</code> (устройство продолжает о нём сообщать).
                </p>
              </div>
            )}
          </div>

          <div className="flex justify-end gap-3 px-6 py-4 border-t border-border bg-gray-50 flex-shrink-0">
            <button
              type="button"
              onClick={() => dialogRef.current?.close()}
              disabled={saving}
              className="px-4 py-2 border border-border-strong text-gray-700 rounded-lg hover:bg-gray-100 disabled:opacity-50"
            >
              Отмена
            </button>
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center px-4 py-2 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 disabled:opacity-50 font-medium"
            >
              {mode === 'create' ? <Plus className="w-4 h-4 mr-2" /> : <Save className="w-4 h-4 mr-2" />}
              {saving ? 'Сохранение…' : (mode === 'create' ? 'Создать' : 'Сохранить')}
            </button>
          </div>
        </form>
      </div>
    </dialog>
  );
}
