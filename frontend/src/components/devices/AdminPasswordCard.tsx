import { useId, useState } from 'react';
import { AlertTriangle, CheckCircle2, Copy, KeyRound } from 'lucide-react';
import toast from 'react-hot-toast';
import { useDeviceAdminPassword } from '../../api/deviceAdminPassword';
import type { DeviceAdminPassword } from '../../types';

interface AdminPasswordCardProps {
  /** `devices.device_id` (номер устройства), не UUID. */
  deviceId: string;
}

/** Человекочитаемый источник identity (switch с fallback: серверное значение может быть новее). */
const identityLabel = (source: DeviceAdminPassword['identitySource']): string => {
  switch (source) {
    case 'SERIAL':
      return 'серийный номер';
    case 'IMEI':
      return 'IMEI';
    case 'DEVICE_ID':
      return 'идентификатор устройства';
    default:
      return 'нет данных';
  }
};

const effectiveLabel = (source: DeviceAdminPassword['effectiveSource']): string => {
  switch (source) {
    case 'ONLINE':
      return 'пароль из конфигурации';
    case 'DERIVED':
      return 'производный (значение ниже)';
    default:
      return 'не определён';
  }
};

/**
 * Производный пароль администратора устройства (контракт D20).
 *
 * Значение запрашивается **по кнопке**: выдача попадает в аудит, а сам пароль — это доступ
 * к админ-панели устройства, поэтому показывать его при простом открытии карточки нельзя.
 * Карточка рендерится только для ролей с правом записи (`device:write`).
 */
export default function AdminPasswordCard({ deviceId }: AdminPasswordCardProps) {
  const [revealed, setRevealed] = useState(false);
  const panelId = useId();

  const { data, isLoading, isError, error } = useDeviceAdminPassword(deviceId, revealed);
  const derived = data?.derivedPassword ?? null;

  const copy = async (value: string): Promise<void> => {
    try {
      await navigator.clipboard.writeText(value);
      toast.success('Пароль скопирован');
    } catch {
      toast.error('Не удалось скопировать — скопируйте значение вручную');
    }
  };

  return (
    <div className="bg-surface p-6 rounded-xl shadow-sm border border-border">
      <h3 className="text-base font-semibold text-gray-800 mb-3 flex items-center">
        <KeyRound className="w-4 h-4 mr-2" /> Пароль администратора (производный)
      </h3>

      <p className="text-xs text-gray-500 mb-4">
        На устройстве без пароля в конфигурации вход в админ-панель выполняется производным паролем
        (последние 6 цифр от serial → IMEI → ID устройства). Показ фиксируется в журнале аудита.
        Реальная защита — пароль из конфигурации или заданный на устройстве.
      </p>

      <button
        type="button"
        aria-expanded={revealed}
        aria-controls={panelId}
        onClick={() => setRevealed((prev) => !prev)}
        className="touch-target inline-flex items-center justify-center px-3 py-2 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium"
      >
        <KeyRound className="h-4 w-4 mr-2" /> {revealed ? 'Скрыть' : 'Показать пароль'}
      </button>

      <div id={panelId}>
        {revealed && isLoading && <p className="mt-3 text-sm text-gray-500">Загрузка…</p>}

        {revealed && isError && (
          <p className="mt-3 text-sm text-red-600 dark:text-red-400">
            {error instanceof Error ? error.message : 'Не удалось получить значение'}
          </p>
        )}

        {revealed && data && (
          <div className="mt-3">
            <div className="flex items-center justify-between gap-3 py-2 border-b border-border">
              <span className="text-sm font-medium text-gray-500">Действует на устройстве</span>
              <span
                className={
                  data.effectiveSource === 'DERIVED'
                    ? 'inline-flex items-center gap-1 text-right text-sm text-green-700 dark:text-green-300'
                    : 'inline-flex items-center gap-1 text-right text-sm text-amber-700 dark:text-amber-300'
                }
              >
                {data.effectiveSource === 'DERIVED' && (
                  <CheckCircle2 className="w-4 h-4 flex-shrink-0" />
                )}
                {effectiveLabel(data.effectiveSource)}
              </span>
            </div>

            <div className="flex justify-between gap-3 py-2 border-b border-border">
              <span className="text-sm font-medium text-gray-500">Посчитано от</span>
              <span className="break-all text-right text-sm text-gray-900">
                {identityLabel(data.identitySource)}
                {data.identity ? `: ${data.identity}` : ''}
              </span>
            </div>

            {derived ? (
              <div className="flex items-center justify-between gap-3 pt-3">
                <div>
                  <span className="block text-sm font-medium text-gray-500">Производный пароль</span>
                  <span className="font-mono text-2xl tracking-[0.3em] text-gray-900">{derived}</span>
                </div>
                <button
                  type="button"
                  onClick={() => void copy(derived)}
                  className="touch-target inline-flex items-center justify-center px-3 py-2 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium"
                >
                  <Copy className="h-4 w-4 mr-2" /> Скопировать
                </button>
              </div>
            ) : (
              <p className="pt-3 text-sm text-gray-500">
                Производный пароль недоступен: устройство не сообщило ни serial, ни IMEI.
              </p>
            )}

            {data.warning && (
              <div className="mt-4 flex items-start gap-2 p-3 bg-amber-50 dark:bg-amber-500/10 rounded-lg">
                <AlertTriangle className="mt-0.5 h-4 w-4 flex-shrink-0 text-amber-600 dark:text-amber-400" />
                <p className="text-xs text-amber-800 dark:text-amber-300">{data.warning}</p>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
