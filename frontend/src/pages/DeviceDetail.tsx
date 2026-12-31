import { useId, useMemo, useState } from 'react';
import { useParams, useNavigate } from 'react-router';
import { useDevice, useDeviceCommands, useSendCommand, useAssignConfiguration } from '../api/devices';
import { useConfigurations } from '../api/configurations';
import { useGroups, useAssignGroupToDevice } from '../api/groups';
import type { CommandType } from '../types';
import {
  Smartphone,
  Cpu,
  Clock,
  ArrowLeft,
  RefreshCw,
  Power,
  Lock,
  Unlock,
  FileText,
  AlertTriangle,
  Layers,
  KeyRound,
  Eraser,
  MapPin,
} from 'lucide-react';
import { formatDistanceToNow, format } from 'date-fns';
import { ru } from 'date-fns/locale';
import toast from 'react-hot-toast';
import { useTick } from '../hooks/useTick';
import { useModalDialog } from '../hooks/useModalDialog';
import { parseServerDate } from '../utils/date';
import { getEffectiveStatus } from '../utils/deviceStatus';
import { usePushHistory } from '../api/push';
import { useDeviceLocations, useLatestLocation } from '../api/locations';
import { buildPointMapHref } from '../config/map';
import DeviceTrackPanel from '../components/map/DeviceTrackPanel';
import RemoteSupportPanel from '../components/artifacts/RemoteSupportPanel';
import InstalledAppsPanel from '../components/apps/InstalledAppsPanel';
import DeviceProfilesCard from '../components/profiles/DeviceProfilesCard';
import EffectiveSettingsCard from '../components/profiles/EffectiveSettingsCard';
import SimBindingCard from '../components/devices/SimBindingCard';
import AdminPasswordCard from '../components/devices/AdminPasswordCard';
import LostModeCard from '../components/devices/LostModeCard';
import { parseDeviceInfo } from '../utils/dashboardMetrics';
import MqttStatusBanner from '../components/ui/MqttStatusBanner';
import Collapsible from '../components/ui/Collapsible';
import RemoteControlPanel from '../components/remote/RemoteControlPanel';
import { useAuth } from '../contexts/auth';

const getStatusInfo = (status: string) => {
  switch (status) {
    case 'COMPLETED': return { text: 'Выполнена',  cls: 'bg-green-50 dark:bg-green-500/10 text-green-700 dark:text-green-300 ring-1 ring-inset ring-green-600/20' };
    case 'FAILED':    return { text: 'Ошибка',     cls: 'bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-1 ring-inset ring-red-600/20' };
    case 'SENT':      return { text: 'Отправлена', cls: 'bg-blue-50 dark:bg-blue-500/10 text-blue-700 dark:text-blue-300 ring-1 ring-inset ring-blue-600/20' };
    case 'DELIVERED': return { text: 'Доставлена', cls: 'bg-indigo-50 dark:bg-indigo-500/10 text-indigo-700 dark:text-indigo-300 ring-1 ring-inset ring-indigo-600/20' };
    case 'PENDING':   return { text: 'Ожидает',    cls: 'bg-yellow-50 dark:bg-yellow-500/10 text-yellow-700 dark:text-yellow-300 ring-1 ring-inset ring-yellow-600/20' };
    case 'EXPIRED':   return { text: 'Истекла',    cls: 'bg-gray-50 text-gray-600 ring-1 ring-inset ring-gray-400/20' };
    default:          return { text: status,       cls: 'bg-gray-50 text-gray-700 ring-1 ring-inset ring-gray-600/20' };
  }
};

const getCommandName = (type: string) => {
  const map: Record<string, string> = {
    LOCK_DEVICE: 'Блокировка экрана',
    UNLOCK_DEVICE: 'Разблокировка',
    WIPE_DEVICE: 'Сброс к заводским настройкам',
    REBOOT: 'Перезагрузка',
    RESET_PASSWORD: 'Сброс пин-кода',
    INSTALL_APP: 'Установка приложения',
    UNINSTALL_APP: 'Удаление приложения',
    UPDATE_APP: 'Обновление приложения',
    UPDATE_CONFIGURATION: 'Синхронизация конфигурации',
    GET_DEVICE_INFO: 'Запрос информации',
    CLEAR_APP_DATA: 'Очистка данных приложения',
    ENABLE_KIOSK_MODE: 'Включение киоска',
    DISABLE_KIOSK_MODE: 'Выключение киоска',
    // Удалённая поддержка (B3.2): запрос снимка/файлов, результат приходит артефактом.
    REQUEST_SCREENSHOT: 'Запрос снимка экрана',
    LIST_FILES: 'Список файлов',
    PULL_FILE: 'Выгрузка файла',
    // Сообщение администратора (Этап 1): статус доставки — SENT (забрал опрос),
    // DELIVERED (показано), COMPLETED («Ознакомлен»).
    SHOW_MESSAGE: 'Сообщение администратора',
  };
  return map[type] || type;
};

export default function DeviceDetail() {
  useTick(15_000);
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const { user } = useAuth();
  const { data: device, isLoading, refetch } = useDevice(id!);
  const { data: commands } = useDeviceCommands(device?.deviceId ?? '');
  const sendCommand = useSendCommand();
  const assignConfig = useAssignConfiguration();

  const { data: configurations } = useConfigurations();
  const { data: groups } = useGroups();
  const assignGroup = useAssignGroupToDevice();

  /** Геолокация устройства (последняя точка + история). */
  const { data: latestLocation } = useLatestLocation(device?.deviceId);
  const { data: locationsPage } = useDeviceLocations(device?.deviceId, 0, 50);
  const locations = locationsPage?.content ?? [];

  const [selectedConfigId, setSelectedConfigId] = useState(device?.configurationId || '');
  const [selectedGroupId, setSelectedGroupId] = useState(device?.groupId ?? '');

  const lastSeenDate = parseServerDate(device?.lastSeen);
  // Передаём исходную строку: `getEffectiveStatus` сам разбирает её через `parseServerDate`
  // (вариант B — серверное время без зоны читается как локальное). Round-trip через
  // `toISOString()` был лишним и зависел от того, что `parseServerDate` верно поймёт 'Z'.
  const effectiveStatus = device
    ? getEffectiveStatus(device.lastSeen, device.status)
    : null;

  const { data: pushPage } = usePushHistory(
    { page: 0, size: 100, deviceId: device?.deviceId },
    { enabled: !!device?.deviceId }
  );
  const pushItems = useMemo(() => pushPage?.content ?? [], [pushPage]);
  /** `id` заголовка «История команд» — для `aria-labelledby` скролл-региона таблицы. */
  const historyTitleId = useId();

  type HistoryKind = 'COMMAND' | 'PUSH';
  type HistoryItem = {
    id: string;
    kind: HistoryKind;
    name: string;
    status: string;
    createdAt: string;
    payload?: string | null;
  };

  const unifiedHistory: HistoryItem[] = useMemo(() => {
    const cmdItems: HistoryItem[] = (commands ?? []).map((c) => ({
      id: `cmd-${c.id}`,
      kind: 'COMMAND',
      name: getCommandName(c.type),
      status: c.status,
      createdAt: c.createdAt,
    }));
    const pushMsgs: HistoryItem[] = pushItems.map((p) => ({
      id: `push-${p.id}`,
      kind: 'PUSH',
      name: p.pushType,
      status: p.status,
      createdAt: p.createdAt,
      payload: p.payload,
    }));
    return [...cmdItems, ...pushMsgs].sort((a, b) => {
      const ta = parseServerDate(a.createdAt)?.getTime() ?? 0;
      const tb = parseServerDate(b.createdAt)?.getTime() ?? 0;
      return tb - ta;
    });
  }, [commands, pushItems]);

  const [confirmAction, setConfirmAction] = useState<{
    type: CommandType;
    title: string;
    message: string;
    /** Причина блокировки: вводится администратором для LOCK_DEVICE. */
    withReason?: boolean;
    /**
     * Слово-подтверждение для необратимых операций (factory reset).
     * Если задано — кнопка «Подтвердить» активна только при точном совпадении ввода.
     */
    confirmWord?: string;
  } | null>(null);

  /** Текст причины блокировки (только для LOCK_DEVICE). */
  const [lockReason, setLockReason] = useState('');

  /** Ввод подтверждающего слова (только для необратимых операций). */
  const [confirmWordInput, setConfirmWordInput] = useState('');

  // Подтверждение действия устройства — нативный `<dialog>` (техдолг №28). Здесь бывают
  // необратимые операции (factory reset, сброс пароля), поэтому «светлый откат» выключен,
  // а фокус ставится на безопасное действие («Отмена»).
  const confirmTitleId = useId();
  const confirmDialogRef = useModalDialog(() => setConfirmAction(null), confirmAction !== null);

  const requestCommand = (
    type: CommandType,
    title: string,
    message: string,
    withReason = false,
    confirmWord?: string,
  ) => {
    setLockReason('');
    setConfirmWordInput('');
    setConfirmAction({ type, title, message, withReason, confirmWord });
  };

  /** Причина блокировки (только для LOCK_DEVICE). */
  const handleCommand = async (type: CommandType, parameters?: Record<string, string>) => {
    try {
      await sendCommand.mutateAsync({
        deviceId: device!.deviceId,
        command: { type, parameters: parameters ?? {} },
      });
      toast.success('Команда отправлена');
    } catch {
      toast.error('Ошибка при отправке команды');
    }
  };

  const confirmAndSend = async () => {
    if (!confirmAction) return;
    const { type, withReason } = confirmAction;
    const reason = lockReason.trim();
    setConfirmAction(null);
    setLockReason('');
    setConfirmWordInput('');
    // Причина уходит в параметрах команды; на сервере валидируется и сохраняется
    // в devices.lock_message (приоритет над текстом конфигурации).
    await handleCommand(type, withReason && reason ? { lockMessage: reason } : {});
  };

  // Синхронизация выбранной конфигурации/группы с загруженным устройством —
  // guard в рендере вместо эффектов (react-hooks/set-state-in-effect).
  const deviceConfigSignature = device
    ? `${device.deviceId}|${device.configurationId ?? ''}|${device.groupId ?? ''}`
    : '';
  const [prevDeviceConfigSignature, setPrevDeviceConfigSignature] = useState(deviceConfigSignature);
  if (prevDeviceConfigSignature !== deviceConfigSignature) {
    setPrevDeviceConfigSignature(deviceConfigSignature);
    if (device) {
      if (device.configurationId) setSelectedConfigId(device.configurationId);
      setSelectedGroupId(device.groupId ?? '');
    }
  }

  const handleAssignConfig = async () => {
    if (!selectedConfigId) return;
    try {
      await assignConfig.mutateAsync({
        deviceId: device!.deviceId,
        configurationId: selectedConfigId,
      });
      toast.success('Конфигурация успешно назначена');
      refetch();
    } catch {
      toast.error('Ошибка при назначении конфигурации');
    }
  };

  const handleAssignGroup = async (gid: string) => {
    try {
      await assignGroup.mutateAsync({
        deviceId: device!.id,
        groupId: gid || null,
      });
      toast.success(gid ? 'Группа назначена' : 'Устройство отвязано от группы');
      refetch();
    } catch {
      toast.error('Не удалось изменить группу');
    }
  };

  /**
   * Разобранный `device.info` — источник текущего ICCID для карточки привязки к SIM.
   * Вычисляется ДО ранних `return` (загрузка/«не найдено»): `useMemo` — хук, и его нельзя
   * вызывать условно (react-hooks/rules-of-hooks).
   */
  const deviceInfo = useMemo(() => (device ? parseDeviceInfo(device.info) : null), [device]);

  if (isLoading) {
    return (
      <div className="flex justify-center items-center p-20 h-64">
        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-indigo-600"></div>
        <span className="ml-3 text-gray-500">Загрузка...</span>
      </div>
    );
  }

  if (!device) {
    return (
      <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
        <div className="bg-surface p-12 rounded-xl shadow-sm border border-border text-center">
          <h2 className="text-xl font-semibold text-gray-900">Устройство не найдено</h2>
          <p className="text-gray-500 mt-2">Устройство с указанным ID не существует или удалено</p>
        </div>
      </div>
    );
  }

  const currentGroup = groups?.find((g) => g.id === device.groupId);

  /**
   * Права текущего пользователя на изменение данных.
   *
   * Снимок экрана и удаление артефактов — операции с содержимым рабочего места, поэтому
   * роль VIEWER («только чтение») их не получает. Проверка дублирует серверные правила
   * (`403` на `REQUEST_SCREENSHOT` и `device:write` на удаление) — кнопка не должна
   * предлагать действие, которое всё равно будет отклонено.
   */
  const canWrite = Boolean(
    user?.roles?.some((role) => role === 'ROLE_ADMIN' || role === 'ROLE_OPERATOR'),
  );
  /**
   * Признак роли ADMIN: инъекция (управление устройством) разрешена только ей, потому что
   * позволяет нажать любую кнопку на устройстве, включая необратимые действия.
   */
  const isAdmin = Boolean(user?.roles?.some((role) => role === 'ROLE_ADMIN'));

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      {/* Заголовок страницы. На узком экране кнопки переносятся под название
          (`flex-wrap` + `min-w-0`), иначе заголовок сжимался и выходил за карточку. */}
      <div className="mb-8">
        <div className="flex flex-wrap items-center gap-3">
          <button
            onClick={() => window.history.back()}
            aria-label="Назад"
            className="touch-target p-2 hover:bg-gray-100 rounded-lg transition-colors text-gray-500 hover:text-gray-700 flex-shrink-0"
          >
            <ArrowLeft className="h-5 w-5" />
          </button>
          <div className="flex-1 min-w-[12rem]">
            <h1 className="text-2xl font-bold text-gray-900 break-words sm:text-3xl">{device.name || 'Безымянное устройство'}</h1>
            <p className="mt-1 text-sm text-gray-500 break-all">ID: {device.deviceId}</p>
          </div>
          <button
            onClick={() => navigate(`/logs?deviceNumber=${device.deviceId}`)}
            className="inline-flex items-center px-4 py-2.5 bg-surface border border-border text-gray-700 rounded-lg hover:bg-gray-50 text-sm font-medium"
            title="Открыть журнал этого устройства"
          >
            <FileText className="w-4 h-4 mr-2" />
            Журнал
          </button>
        </div>
      </div>

      {/* Информационные карточки — КОМПАКТНО в одну строку (запрос владельца): раньше это была
          сетка «1→2→4» с крупными карточками (`p-5`, иконка в плашке `p-2.5`), из-за которой
          «Модель», «Система» и остальные растягивались на несколько рядов. Теперь — одна строка
          из компактных плиток (`flex-wrap`: на узком экране переносятся, на широком — в линию). */}
      <div className="mb-8 flex flex-wrap gap-3">
        <div className="flex min-w-[11rem] flex-1 items-center gap-2.5 rounded-lg border border-border bg-surface px-3 py-2.5 shadow-sm">
          <div className="flex-shrink-0 rounded-md bg-indigo-50 p-2 dark:bg-indigo-500/10">
            <Smartphone className="h-4 w-4 text-indigo-600 dark:text-indigo-300" />
          </div>
          <div className="min-w-0">
            <p className="text-[11px] font-medium uppercase tracking-wide text-gray-500">Модель</p>
            <p className="truncate text-sm font-semibold text-gray-900" title={device.model}>{device.model}</p>
            <p className="truncate text-xs text-gray-500">{device.manufacturer}</p>
          </div>
        </div>

        <div className="flex min-w-[9rem] flex-1 items-center gap-2.5 rounded-lg border border-border bg-surface px-3 py-2.5 shadow-sm">
          <div className="flex-shrink-0 rounded-md bg-green-50 p-2 dark:bg-green-500/10">
            <Cpu className="h-4 w-4 text-green-600 dark:text-green-300" />
          </div>
          <div className="min-w-0">
            <p className="text-[11px] font-medium uppercase tracking-wide text-gray-500">Система</p>
            <p className="truncate text-sm font-semibold text-gray-900">Android {device.androidVersion}</p>
            <p className="truncate text-xs text-gray-500">API {device.apiLevel}</p>
          </div>
        </div>

        <div className="flex min-w-[10rem] flex-1 items-center gap-2.5 rounded-lg border border-border bg-surface px-3 py-2.5 shadow-sm">
          <div className="flex-shrink-0 rounded-md bg-purple-50 p-2 dark:bg-purple-500/10">
            <Clock className="h-4 w-4 text-purple-600 dark:text-purple-300" />
          </div>
          <div className="min-w-0">
            <p className="text-[11px] font-medium uppercase tracking-wide text-gray-500">Активность</p>
            <p className="truncate text-sm font-semibold text-gray-900">
              {lastSeenDate ? formatDistanceToNow(lastSeenDate, { addSuffix: true, locale: ru }) : '—'}
            </p>
          </div>
        </div>

        <div className="flex min-w-[8rem] flex-1 items-center gap-2.5 rounded-lg border border-border bg-surface px-3 py-2.5 shadow-sm">
          <div className="flex-shrink-0 rounded-md bg-gray-50 p-2">
            <div className={`h-3 w-3 rounded-full ${
              effectiveStatus?.key === 'ONLINE'  ? 'bg-green-500 shadow-sm shadow-green-300' :
              effectiveStatus?.key === 'OFFLINE' ? 'bg-gray-400' :
              effectiveStatus?.key === 'PENDING' ? 'bg-yellow-500 shadow-sm shadow-yellow-300' :
              'bg-gray-400'
            }`} />
          </div>
          <div className="min-w-0">
            <p className="text-[11px] font-medium uppercase tracking-wide text-gray-500">Статус</p>
            <p className="truncate text-sm font-semibold text-gray-900">{effectiveStatus?.label || '—'}</p>
          </div>
        </div>

        {/* Второй фактор (TOTP) НА УСТРОЙСТВЕ — информационный статус (V49, §7.3 клиента).
            «Нет данных» ≠ «выключено»: старые APK это поле не сообщают. Секреты не передаются;
            это состояние устройства, а не настройка конфигурации (kill-switch — `adminTotpAllowed`). */}
        <div className="flex min-w-[9rem] flex-1 items-center gap-2.5 rounded-lg border border-border bg-surface px-3 py-2.5 shadow-sm">
          <div className="flex-shrink-0 rounded-md bg-gray-50 p-2">
            <div className={`h-3 w-3 rounded-full ${
              device.securityTotpEnabled === true ? 'bg-emerald-500 shadow-sm shadow-emerald-300' :
              device.securityTotpEnabled === false ? 'bg-amber-500' :
              'bg-gray-400'
            }`} />
          </div>
          <div className="min-w-0">
            <p className="text-[11px] font-medium uppercase tracking-wide text-gray-500">2FA на устройстве</p>
            <p className="truncate text-sm font-semibold text-gray-900">
              {device.securityTotpEnabled === true ? 'включён'
                : device.securityTotpEnabled === false ? 'не включён'
                : 'нет данных'}
            </p>
          </div>
        </div>
        {/* Мониторинг (accessibility-сервис) — состояние с устройства (P3, V50).
            От него зависят «запрет приложений вне списка» и «снимок экрана»: сервис выключен —
            политика есть, а контроля нет. «Нет данных» ≠ «выключено» (старые APK).
            При `canEnable === false` клиент не может включить сервис сам — нужен доступ к устройству. */}
        <div className="flex min-w-[11rem] flex-1 items-center gap-2.5 rounded-lg border border-border bg-surface px-3 py-2.5 shadow-sm">
          <div className="flex-shrink-0 rounded-md bg-gray-50 p-2">
            <div className={`h-3 w-3 rounded-full ${
              device.securityAccessibilityEnabled === true ? 'bg-emerald-500 shadow-sm shadow-emerald-300' :
              device.securityAccessibilityEnabled === false ? 'bg-amber-500' :
              'bg-gray-400'
            }`} />
          </div>
          <div className="min-w-0">
            <p className="text-[11px] font-medium uppercase tracking-wide text-gray-500">Мониторинг (accessibility)</p>
            <p className="truncate text-sm font-semibold text-gray-900">
              {device.securityAccessibilityEnabled === true ? 'включён'
                : device.securityAccessibilityEnabled === false ? 'выключен'
                : 'нет данных'}
            </p>
            {device.securityAccessibilityEnabled === false && device.securityAccessibilityCanEnable === false && (
              <p className="mt-0.5 text-xs text-amber-700 dark:text-amber-300">
                устройство не может включить сервис само: право WRITE_SECURE_SETTINGS не выдано
              </p>
            )}
          </div>
        </div>
      </div>

      {/* ГЕОЛОКАЦИЯ: карта трека за выбранный период (на всю ширину).
          Карта занимает много места — панель свёрнута по умолчанию, метрика показывает
          последнюю точку (см. Collapsible: гайд `accordion`). */}
      {device.deviceId && (
        <Collapsible
          title="Трек геолокации"
          icon={MapPin}
          persistKey="device-track"
          className="mb-6"
          summary={(() => {
            if (!latestLocation) return 'точек нет';
            const when = parseServerDate(latestLocation.receivedAt);
            return when ? `последняя точка ${format(when, 'dd.MM HH:mm')}` : 'есть точки';
          })()}
        >
          <DeviceTrackPanel
            deviceId={device.deviceId}
            latestTs={latestLocation?.ts ?? null}
            scope={{ groupId: device.groupId ?? null, configurationId: device.configurationId ?? null }}
          />
        </Collapsible>
      )}

      {/* ДЕГРАДАЦИЯ MQTT (F2): без канала удалённое управление не стартует вовсе
          (сессия не доживает до 15-мин опроса) — предупреждаем до нажатия «Запустить». */}
      <MqttStatusBanner />

      {/* УДАЛЁННОЕ УПРАВЛЕНИЕ (G10) + УДАЛЁННАЯ ПОДДЕРЖКА (B3.4): одна строка, равная высота.
          `items-stretch` растягивает элементы ряда, `h-full` внутри карточек доводит их до
          высоты ряда — иначе короткая карточка «обрывалась» по собственному содержимому. */}
      {device.deviceId && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6 mb-6 items-stretch">
          <RemoteControlPanel
            deviceId={device.deviceId}
            apiLevel={device.apiLevel ?? null}
            isAdmin={isAdmin}
            canWatch={canWrite}
          />
          <RemoteSupportPanel
            deviceId={device.deviceId}
            apiLevel={device.apiLevel ?? null}
            canRequestSensitive={canWrite}
            canDelete={canWrite}
          />
        </div>
      )}

      {/* ПРОФИЛИ УСТРОЙСТВА (SOTI-подобная модель): профиль имеет приоритет над конфигурацией.
          Слева — что применено (включая унаследованное от групп) и редактор уровня устройства,
          справа — «эффективные настройки»: что уедет на устройство и откуда взято каждое значение. */}
      {device.deviceId && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6 mb-6 items-start">
          <DeviceProfilesCard deviceId={device.deviceId} canWrite={canWrite} />
          <EffectiveSettingsCard deviceId={device.deviceId} />
        </div>
      )}

      {/* ПРИВЯЗКА К SIM (ICCID, V55): per-device SIM-блокировка при «чужой» карте.
          Устройство работает только с привязанной SIM; при замене карты экран блокируется. */}
      {device.deviceId && (
        <div className="mb-6">
          <SimBindingCard
            deviceId={device.deviceId}
            boundIccid={device.boundIccid ?? null}
            iccid={deviceInfo?.iccid ?? null}
            iccid2={deviceInfo?.iccid2 ?? null}
            canWrite={canWrite}
          />
        </div>
      )}

      {/* ПАРОЛЬ АДМИНИСТРАТОРА (производный, D20): доступ к админ-панели устройства.
          Запрашивается только по кнопке (факт выдачи идёт в аудит); роли без права
          `device:write` карточку не видят — сервер всё равно ответит 403. */}
      {device.deviceId && canWrite && (
        <div className="mb-6">
          <AdminPasswordCard deviceId={device.deviceId} />
        </div>
      )}

      {/* РЕЖИМ «ПОТЕРЯНО» (анти-кража, V66): при утере/краже устройство блокируется, показывает
          контакты для возврата и форсирует слежение. Экстренные действия (сирена, сброс пароля,
          стирание) — только ADMIN; активация/снятие — опасные операции с подтверждением. */}
      {device.deviceId && canWrite && (
        <div className="mb-6">
          <LostModeCard
            deviceId={device.deviceId}
            lostMode={device.lostMode ?? false}
            canWrite={canWrite}
            isAdmin={isAdmin}
          />
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Левая колонка: Действия и Назначения */}
        <div className="lg:col-span-1 space-y-6">
          {/* Быстрые действия */}
          <div className="bg-surface p-6 rounded-xl shadow-sm border border-border">
            <h3 className="text-base font-semibold text-gray-800 mb-4">Быстрые действия</h3>
            <div className="space-y-3">
              <button
                onClick={() => requestCommand(
                  'LOCK_DEVICE',
                  'Заблокировать устройство?',
                  'Экран устройства будет заблокирован. Пользователь не сможет пользоваться устройством до разблокировки.',
                  true
                )}
                disabled={sendCommand.isPending || !!device.locked}
                className="w-full flex items-center justify-center px-4 py-2.5 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
              >
                <Lock className="h-4 w-4 mr-2" /> Заблокировать экран
              </button>

              <button
                onClick={() => handleCommand('UNLOCK_DEVICE')}
                disabled={sendCommand.isPending || !device.locked}
                className="w-full flex items-center justify-center px-4 py-2.5 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
              >
                <Unlock className="h-4 w-4 mr-2" /> Разблокировать
              </button>

              <button
                onClick={() => requestCommand(
                  'REBOOT',
                  'Перезагрузить устройство?',
                  'Устройство будет перезагружено. Это может занять несколько минут — устройство будет недоступно в это время.'
                )}
                disabled={sendCommand.isPending}
                className="w-full flex items-center justify-center px-4 py-2.5 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
              >
                <Power className="h-4 w-4 mr-2" /> Перезагрузить
              </button>

              {/* Сброс PIN: снимает экранный секрет. Работает и в Direct Boot
                  (reset-token), поэтому доступен на заблокированном устройстве. */}
              <button
                onClick={() => requestCommand(
                  'RESET_PASSWORD',
                  'Сбросить пин-код устройства?',
                  'Экранный пароль/PIN будет снят. Устройство останется без экранного секрета до следующей настройки. ' +
                  'Команда выполняется даже на заблокированном устройстве (Direct Boot), но сработает только если сброс пароля ' +
                  'был активирован — то есть пользователь хотя бы раз вводил текущий пароль.'
                )}
                disabled={sendCommand.isPending}
                className="w-full flex items-center justify-center px-4 py-2.5 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
              >
                <KeyRound className="h-4 w-4 mr-2" /> Сброс пин-кода
              </button>

              {/* Сброс к заводским настройкам: необратимая операция.
                  Требует ввода подтверждающего слова (защита от случайного нажатия). */}
              <button
                onClick={() => requestCommand(
                  'WIPE_DEVICE',
                  'Сбросить устройство к заводским настройкам?',
                  'ВНИМАНИЕ! Все данные устройства будут безвозвратно удалены, устройство вернётся к заводскому ' +
                  'состоянию и потребует повторного развёртывания. Операция НЕОБРАТИМА. ' +
                  'Команда выполняется даже на заблокированном устройстве (Direct Boot).',
                  false,
                  'СБРОС'
                )}
                disabled={sendCommand.isPending}
                className="w-full flex items-center justify-center px-4 py-2.5 bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 rounded-lg hover:bg-red-100 dark:bg-red-500/15 border border-red-200 dark:border-red-500/30 text-sm font-medium disabled:opacity-50"
              >
                <Eraser className="h-4 w-4 mr-2" /> Сброс до заводских
              </button>
            </div>
          </div>

          {/* НАЗНАЧЕНИЯ: конфигурация + группа (вторичные действия — сворачивается) */}
          <Collapsible
            title="Назначения"
            icon={Layers}
            persistKey="device-assignments"
            summary={configurations?.find((c) => c.id === device.configurationId)?.name ?? 'без конфигурации'}
          >

            {/* --- Конфигурация --- */}
            <div className="space-y-3">
              <label className="block text-xs font-medium text-gray-500 uppercase tracking-wide">
                Конфигурация
              </label>
              <select
                value={selectedConfigId}
                onChange={(e) => setSelectedConfigId(e.target.value)}
                className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface transition-all"
              >
                <option value="">-- Без конфигурации --</option>
                {configurations?.map((cfg) => (
                  <option key={cfg.id} value={cfg.id}>{cfg.name}</option>
                ))}
              </select>

              <button
                onClick={handleAssignConfig}
                disabled={assignConfig.isPending || selectedConfigId === device.configurationId}
                className="w-full px-4 py-2.5 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 disabled:opacity-50 disabled:cursor-not-allowed font-medium transition-colors shadow-sm text-sm"
              >
                {assignConfig.isPending ? 'Сохранение...' : 'Применить конфигурацию'}
              </button>

              {device.configurationId && (
                <p className="text-xs text-gray-500">
                  Текущая:{' '}
                  <span className="font-medium text-gray-700">
                    {configurations?.find((c) => c.id === device.configurationId)?.name || 'Загрузка...'}
                  </span>
                </p>
              )}
            </div>

            {/* Разделитель */}
            <div className="my-5 border-t border-border" />

            {/* --- Группа --- */}
            <div className="space-y-3">
              <label className="block text-xs font-medium text-gray-500 uppercase tracking-wide flex items-center">
                <Layers className="w-3.5 h-3.5 mr-1.5 text-gray-400" />
                Группа
              </label>
              <select
                value={selectedGroupId}
                onChange={(e) => {
                  const gid = e.target.value;
                  setSelectedGroupId(gid);
                  handleAssignGroup(gid);
                }}
                disabled={assignGroup.isPending}
                className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface transition-all disabled:opacity-50"
              >
                <option value="">— Без группы —</option>
                {groups?.map((g) => (
                  <option key={g.id} value={g.id}>{g.name}</option>
                ))}
              </select>

              {currentGroup ? (
                <p className="text-xs text-gray-500">
                  Текущая:{' '}
                  <span className="font-medium text-gray-700">{currentGroup.name}</span>
                  {typeof currentGroup.deviceCount === 'number' && (
                    <span className="text-gray-400"> · {currentGroup.deviceCount} устройств</span>
                  )}
                </p>
              ) : (
                <p className="text-xs text-gray-400 italic">
                  Устройство не привязано к группе
                </p>
              )}

              {assignGroup.isPending && (
                <p className="text-xs text-emerald-600 dark:text-emerald-300 flex items-center">
                  <RefreshCw className="w-3 h-3 mr-1 animate-spin" />
                  Сохранение…
                </p>
              )}

              {(!groups || groups.length === 0) && (
                <p className="text-xs text-gray-400">
                  Групп пока нет.{' '}
                  <a
                    href="/admin/groups"
                    className="text-indigo-600 dark:text-indigo-300 hover:underline"
                  >
                    Создать группу →
                  </a>
                </p>
              )}
            </div>
          </Collapsible>

          {/* ГЕОЛОКАЦИЯ: последняя точка + история (вторичный блок — сворачивается) */}
          <Collapsible
            title="Геолокация"
            icon={MapPin}
            persistKey="device-geolocation"
            summary={latestLocation ? `${latestLocation.lat.toFixed(4)}, ${latestLocation.lon.toFixed(4)}` : 'точек нет'}
          >

            {latestLocation ? (
              <div className="space-y-3">
                <div className="bg-gray-50 rounded-lg p-3">
                  <p className="text-xs font-medium text-gray-500 uppercase tracking-wide">
                    Последняя точка
                  </p>
                  <p className="text-sm font-semibold text-gray-900 mt-1 font-mono">
                    {latestLocation.lat.toFixed(5)}, {latestLocation.lon.toFixed(5)}
                  </p>
                  <p className="text-xs text-gray-500 mt-0.5">
                    {parseServerDate(latestLocation.receivedAt)
                      ? formatDistanceToNow(parseServerDate(latestLocation.receivedAt)!, {
                          addSuffix: true, locale: ru,
                        })
                      : '—'}
                  </p>
                  <a
                    href={buildPointMapHref(latestLocation.lat, latestLocation.lon, device?.name ?? device?.deviceId, `/devices/${id}`)}
                    className="mt-2 inline-flex items-center text-xs text-indigo-600 dark:text-indigo-300 hover:underline"
                  >
                    Открыть на карте
                  </a>
                </div>

                {locations.length > 1 && (
                  <Collapsible
                    embedded
                    title="История точек"
                    persistKey="device-location-history"
                    className="mt-2"
                    summary={`${locations.length}`}
                  >
                  <div className="max-h-48 overflow-auto rt-host">
                    <table className="rt min-w-full text-xs">
                      <caption className="sr-only">История точек</caption>
                      <thead className="text-gray-400">
                        <tr>
                          <th scope="col" className="text-left px-2 py-1 font-medium">Координаты</th>
                          <th scope="col" className="text-right px-2 py-1 font-medium">Принято</th>
                        </tr>
                      </thead>
                      <tbody className="text-gray-600">
                        {locations.map((loc) => {
                          const rd = parseServerDate(loc.receivedAt);
                          return (
                            <tr key={loc.id} className="border-t border-border">
                              <td data-label="Координаты" className="px-2 py-1 font-mono">
                                {loc.lat.toFixed(4)}, {loc.lon.toFixed(4)}
                              </td>
                              <td data-label="Принято" className="px-2 py-1 text-right whitespace-nowrap">
                                {rd ? format(rd, 'dd.MM HH:mm') : '—'}
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>
                  </Collapsible>
                )}
              </div>
            ) : (
              <p className="text-sm text-gray-400 italic">
                Данных о местоположении нет. Проверьте, что устройство выгружает локацию
                (очередь `locations` на клиенте).
              </p>
            )}
          </Collapsible>
        </div>

        {/* Правая колонка: История команд. Список заполняет всю высоту карточки
            (карточка растянута по высоте ряда: `lg:absolute lg:inset-0`) и прокручивается
            внутри неё.

            Отрицательный боковой отступ (`-mx-6`) здесь СОЗНАТЕЛЬНО НЕ используется. При
            «full-bleed» обёртка выходила за паддинг карточки, и в карточном режиме адаптивной
            таблицы строки-«карточки» упирались в края панели и обрезались справа — дефект
            «История команд: карточки прилипают к окну» (поймано прогоном на 1440 и 390 px).
            Важное обстоятельство: правая колонка (2/3 от `max-w-6xl` ≈ 760 px) ВСЕГДА уже 768 px,
            поэтому этот список всегда рендерится в карточном режиме (`@container rt-table`), а не
            таблицей, — «full-bleed» для залипающей шапки здесь всё равно не давал эффекта. */}
        <div className="lg:col-span-2 lg:relative">
          <div className="bg-surface p-6 rounded-xl shadow-sm border border-border
                          flex flex-col overflow-hidden
                          max-h-[60vh] lg:max-h-none lg:absolute lg:inset-0">
            <div className="flex items-baseline justify-between gap-3 mb-4 flex-shrink-0">
              <h3 id={historyTitleId} className="text-base font-semibold text-gray-800">
                История команд
              </h3>
              {unifiedHistory.length > 0 ? (
                <span className="text-xs text-gray-500">{unifiedHistory.length} событий</span>
              ) : null}
            </div>
            <div
              tabIndex={0}
              role="region"
              aria-labelledby={historyTitleId}
              className="flex-1 min-h-0 overflow-auto rt-host"
            >
              <table className="rt min-w-full">
                <caption className="sr-only">История событий</caption>
                <thead className="sticky top-0 z-10 bg-surface">
                  <tr className="border-b border-border">
                    <th scope="col" className="px-6 pb-3 bg-surface text-left text-xs font-semibold text-gray-500 uppercase tracking-wider">Событие</th>
                    <th scope="col" className="px-6 pb-3 bg-surface text-left text-xs font-semibold text-gray-500 uppercase tracking-wider">Статус</th>
                    <th scope="col" className="px-6 pb-3 bg-surface text-left text-xs font-semibold text-gray-500 uppercase tracking-wider">Дата</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {unifiedHistory.length > 0 ? (
                    unifiedHistory.map((item) => {
                      const statusInfo = getStatusInfo(item.status);
                      return (
                        <tr key={item.id} className="hover:bg-gray-50/50 transition-colors">
                          <td data-label="Событие" className="px-6 py-3.5 whitespace-nowrap text-sm">
                            <div className="flex items-center space-x-2">
                              <span className={`inline-flex px-1.5 py-0.5 rounded text-[10px] font-semibold uppercase tracking-wider ${
                                item.kind === 'COMMAND'
                                  ? 'bg-indigo-50 dark:bg-indigo-500/10 text-indigo-700 dark:text-indigo-300'
                                  : 'bg-violet-50 dark:bg-violet-500/10 text-violet-700 dark:text-violet-300'
                              }`}>
                                {item.kind === 'COMMAND' ? 'CMD' : 'PUSH'}
                              </span>
                              <span className="font-medium text-gray-900">{item.name}</span>
                            </div>
                          </td>
                          <td data-label="Статус" className="px-6 py-3.5 whitespace-nowrap">
                            <span className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium ${statusInfo.cls}`}>
                              {statusInfo.text}
                            </span>
                          </td>
                          <td data-label="Дата" className="px-6 py-3.5 whitespace-nowrap text-sm text-gray-500">
                            {formatDistanceToNow(parseServerDate(item.createdAt) ?? new Date(), { addSuffix: true, locale: ru })}
                          </td>
                        </tr>
                      );
                    })
                  ) : (
                    <tr>
                      <td colSpan={3} className="px-6 py-12 text-center text-sm text-gray-500">
                        События ещё не отправлялись
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </div>

      {/* ИНВЕНТАРЬ ПРИЛОЖЕНИЙ (V41): в конце страницы — это длинная таблица, и она не должна
          отодвигать «Быстрые действия» и «Историю команд». Свёрнута по умолчанию. */}
      {device.deviceId && (
        <InstalledAppsPanel
          deviceId={device.deviceId}
          configurationId={device.configurationId ?? null}
          canWrite={canWrite}
        />
      )}

      {confirmAction && (
        <dialog
          ref={confirmDialogRef}
          className="modal-dialog max-w-md w-full"
          aria-labelledby={confirmTitleId}
        >
          <div className="bg-surface rounded-xl shadow-xl p-6">
            <div className="flex items-start space-x-3 mb-4">
              <div className="p-2 bg-amber-50 dark:bg-amber-500/10 rounded-lg flex-shrink-0">
                <AlertTriangle className="h-5 w-5 text-amber-600 dark:text-amber-300" />
              </div>
              <div>
                <h3 id={confirmTitleId} className="text-lg font-semibold text-gray-900">{confirmAction.title}</h3>
                <p className="text-sm text-gray-600 mt-1">{confirmAction.message}</p>
              </div>
            </div>

            {confirmAction.withReason && (
              <div className="mb-2">
                <label className="block text-sm font-medium text-gray-700 mb-1">
                  Причина блокировки
                </label>
                <textarea
                  value={lockReason}
                  onChange={(e) => setLockReason(e.target.value)}
                  rows={3}
                  maxLength={512}
                  placeholder="Например: устройство не сдано в конце смены. Обратитесь к руководителю."
                  className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
                />
                <p className="text-xs text-gray-500 mt-1">
                  Причина будет показана пользователю на экране блокировки. Необязательно.
                </p>
              </div>
            )}

            {confirmAction.confirmWord && (
              <div className="mb-2">
                <label className="block text-sm font-medium text-gray-700 mb-1">
                  Введите <span className="font-bold text-red-600 dark:text-red-300">{confirmAction.confirmWord}</span> для подтверждения
                </label>
                <input
                  type="text"
                  value={confirmWordInput}
                  onChange={(e) => setConfirmWordInput(e.target.value)}
                  autoComplete="off"
                  placeholder={confirmAction.confirmWord}
                  className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
                />
                <p className="text-xs text-gray-500 mt-1">
                  Операция необратима. Это защита от случайного нажатия.
                </p>
              </div>
            )}

            <div className="flex justify-end space-x-3 mt-6">
              <button
                type="button"
                onClick={() => setConfirmAction(null)}
                className="px-4 py-2 border border-border-strong text-gray-700 rounded-lg hover:bg-gray-50 font-medium"
                autoFocus
              >
                Отмена
              </button>
              <button
                type="button"
                onClick={confirmAndSend}
                disabled={
                  !!confirmAction.confirmWord &&
                  confirmWordInput.trim() !== confirmAction.confirmWord
                }
                className="px-4 py-2 bg-red-600 text-white rounded-lg hover:bg-red-700 font-medium disabled:opacity-50 disabled:cursor-not-allowed"
              >
                Подтвердить
              </button>
            </div>
          </div>
        </dialog>
      )}
    </div>
  );
}
