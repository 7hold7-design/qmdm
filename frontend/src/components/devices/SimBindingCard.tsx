import { useId, useState } from 'react';
import { Smartphone, KeyRound, CheckCircle2, AlertTriangle } from 'lucide-react';
import toast from 'react-hot-toast';
import { useModalDialog } from '../../hooks/useModalDialog';
import { useBindSim, useBindSimToReported, useUnbindSim } from '../../api/deviceSim';
import Collapsible from '../ui/Collapsible';

interface SimBindingCardProps {
  /** `devices.device_id` (номер устройства), не UUID. */
  deviceId: string;
  /** Текущее привязанное значение (`null`/пусто — привязки нет). */
  boundIccid: string | null;
  /** ICCID, сообщённый устройством (слот 1/2), из снимка `device.info`. */
  iccid?: string | null;
  iccid2?: string | null;
  /** Право записи (`device:write`): без него действия недоступны. */
  canWrite: boolean;
}

type PendingAction = 'reported' | 'manual' | 'unbind';

const errorText = (error: unknown): string | null =>
  error instanceof Error ? error.message : null;

/**
 * Привязка устройства к ICCID (per-device SIM-блокировка, V55).
 *
 * Показывает ICCID, который устройство сейчас сообщает, и текущую привязку. Привязка — это
 * политика блокировки (чужой SIM → экран блокировки), поэтому обе операции (установка и снятие)
 * требуют явного подтверждения в нативном `<dialog>` (`04-security-mdm.md` §3).
 */
export default function SimBindingCard({
  deviceId,
  boundIccid,
  iccid,
  iccid2,
  canWrite,
}: SimBindingCardProps) {
  const bound = boundIccid && boundIccid.trim() !== '' ? boundIccid : null;

  const reportedIccid = iccid && iccid.trim() !== '' ? iccid : null;
  const reportedIccid2 = iccid2 && iccid2.trim() !== '' ? iccid2 : null;
  const hasReported = Boolean(reportedIccid || reportedIccid2);

  const [action, setAction] = useState<PendingAction | null>(null);
  const [manualValue, setManualValue] = useState('');
  const [inputError, setInputError] = useState<string | null>(null);

  const titleId = useId();
  const dialogRef = useModalDialog(() => setAction(null), action !== null);

  const bindReported = useBindSimToReported();
  const bindManual = useBindSim();
  const unbind = useUnbindSim();

  const isPending = bindReported.isPending || bindManual.isPending || unbind.isPending;

  const closeDialog = () => {
    setAction(null);
    setInputError(null);
  };

  const openManual = () => {
    setManualValue(bound ?? reportedIccid ?? '');
    setInputError(null);
    setAction('manual');
  };

  const confirm = async () => {
    if (action === null) return;
    try {
      if (action === 'reported') {
        await bindReported.mutateAsync(deviceId);
        toast.success('Устройство привязано к текущей SIM');
      } else if (action === 'unbind') {
        await unbind.mutateAsync(deviceId);
        toast.success('Привязка к SIM снята');
      } else {
        const value = manualValue.trim();
        if (!/^[0-9]{4,32}(,[0-9]{4,32})*$/.test(value)) {
          setInputError('Ожидаются цифры (4..32), несколько значений — через запятую');
          return;
        }
        await bindManual.mutateAsync({ deviceId, iccid: value });
        toast.success('Привязка к SIM обновлена');
      }
      closeDialog();
    } catch (e) {
      const text = errorText(e) ?? 'Не удалось выполнить операцию';
      if (action === 'manual') {
        setInputError(text);
      } else {
        toast.error(text);
      }
    }
  };

  return (
    <Collapsible
      title="Блокировка SIM (ICCID)"
      icon={Smartphone}
      persistKey="device-sim-binding"
      defaultOpen={false}
      summary={bound ? 'привязка задана' : 'привязка не задана'}
    >
      <div className="space-y-2 mb-4">
        <div className="flex justify-between py-2 border-b border-border gap-3">
          <span className="text-sm font-medium text-gray-500">Текущий ICCID (слот 1)</span>
          <span className="text-sm text-gray-900 break-all text-right">{reportedIccid ?? '—'}</span>
        </div>
        <div className="flex justify-between py-2 border-b border-border gap-3">
          <span className="text-sm font-medium text-gray-500">Текущий ICCID (слот 2)</span>
          <span className="text-sm text-gray-900 break-all text-right">{reportedIccid2 ?? '—'}</span>
        </div>
        <div className="flex justify-between items-center py-2 gap-3">
          <span className="text-sm font-medium text-gray-500">Привязка</span>
          {bound ? (
            <span className="inline-flex items-center gap-1 text-sm text-green-700 dark:text-green-300 break-all text-right">
              <CheckCircle2 className="w-4 h-4 flex-shrink-0" /> {bound}
            </span>
          ) : (
            <span className="text-sm text-gray-500">не задана</span>
          )}
        </div>
      </div>

      <p className="text-xs text-gray-500 mb-4">
        {bound
          ? 'Устройство работает только с этой SIM. При установке другой карты экран будет заблокирован; возврат разрешённой карты снимает блокировку.'
          : 'Привязка выключена — устройство работает с любой SIM. Привяжите к текущей карте или укажите ICCID/префикс вручную.'}
      </p>

      {canWrite && (
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={() => setAction('reported')}
            disabled={!hasReported || isPending}
            className="touch-target inline-flex items-center justify-center px-3 py-2 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
            title={hasReported ? undefined : 'Устройство ещё не сообщало ICCID'}
          >
            <KeyRound className="h-4 w-4 mr-2" /> Привязать к текущей SIM
          </button>
          <button
            type="button"
            onClick={openManual}
            disabled={isPending}
            className="touch-target inline-flex items-center justify-center px-3 py-2 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
          >
            Указать вручную
          </button>
          {bound && (
            <button
              type="button"
              onClick={() => setAction('unbind')}
              disabled={isPending}
              className="touch-target inline-flex items-center justify-center px-3 py-2 bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 rounded-lg hover:bg-red-100 dark:hover:bg-red-500/20 border border-red-200 dark:border-red-500/30 text-sm font-medium disabled:opacity-50"
            >
              Снять привязку
            </button>
          )}
        </div>
      )}

      <dialog
        ref={dialogRef}
        className="modal-dialog is-card max-w-md w-full p-6"
        aria-labelledby={titleId}
      >
        <div className="flex items-start gap-3 mb-4">
          <div className="p-2 bg-amber-50 dark:bg-amber-500/10 rounded-lg flex-shrink-0">
            <AlertTriangle className="h-5 w-5 text-amber-600 dark:text-amber-400" />
          </div>
          <div>
            <h3 id={titleId} className="text-lg font-semibold text-gray-900">
              {action === 'unbind' ? 'Снять привязку к SIM?' : 'Привязать устройство к SIM?'}
            </h3>
            <p className="text-sm text-gray-600 mt-2">
              {action === 'unbind'
                ? 'Блокировка по SIM будет отключена — устройство станет работать с любой картой.'
                : action === 'manual'
                  ? 'Укажите полный ICCID или префикс. Несколько значений — через запятую. При несовпадении с установленной SIM устройство заблокируется.'
                  : 'Устройство будет работать только с SIM, которая сейчас установлена. При замене карты экран заблокируется.'}
            </p>
          </div>
        </div>

        {action === 'manual' && (
          <div className="mb-4">
            <label htmlFor={`${titleId}-iccid`} className="block text-sm font-medium text-gray-700 mb-1">
              ICCID или префикс
            </label>
            <input
              id={`${titleId}-iccid`}
              type="text"
              inputMode="numeric"
              autoFocus
              value={manualValue}
              onChange={(e) => setManualValue(e.target.value)}
              className="w-full px-3 py-2 border border-border rounded-lg bg-surface text-gray-900 focus:outline-none focus:ring-2 focus:ring-indigo-500"
              placeholder="89401030000000"
              aria-invalid={inputError ? true : undefined}
            />
            {inputError && <p className="text-sm text-red-600 mt-1">{inputError}</p>}
          </div>
        )}

        <div className="flex justify-end gap-2">
          <button
            type="button"
            onClick={closeDialog}
            disabled={isPending}
            className="touch-target px-4 py-2 bg-gray-50 text-gray-700 rounded-lg hover:bg-gray-100 border border-border text-sm font-medium disabled:opacity-50"
          >
            Отмена
          </button>
          <button
            type="button"
            onClick={confirm}
            disabled={isPending}
            className="touch-target px-4 py-2 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 text-sm font-medium disabled:opacity-50"
          >
            {action === 'unbind' ? 'Снять привязку' : 'Привязать'}
          </button>
        </div>
      </dialog>
    </Collapsible>
  );
}
