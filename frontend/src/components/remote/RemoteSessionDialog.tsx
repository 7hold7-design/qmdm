import { useState } from 'react';
import { useModalDialog } from '../../hooks/useModalDialog';
import { ShieldAlert, X } from 'lucide-react';
import RemoteScreenView from './RemoteScreenView';
import { useStopRemoteSession } from '../../api/remoteSessions';
import type { RemoteSession } from '../../types';

/**
 * Окно сессии удалённого управления (G10).
 *
 * <p><b>Подтверждение обязательно и объяснимо.</b> Сессия наблюдения за экраном — при
 * инъекции фактически «нажать любую кнопку на устройстве», включая необратимые действия
 * (`04-security-mdm.md` §3.1). Поэтому перед подключением показывается, что именно произойдёт
 * и что сессия <b>видима на устройстве</b> (постоянное уведомление-индикатор).
 *
 * <p><b>`lightDismiss` выключен.</b> Случайный клик по фону не должен закрывать окно
 * наблюдения: закрытие — осознанное действие (Esc/кнопка), и `useModalDialog` это учитывает.
 */
export interface RemoteSessionDialogProps {
  session: RemoteSession;
  deviceId: string;
  /** Право на ввод: `false` — только просмотр. */
  canInject: boolean;
  /** Причина окончания сессии, известная родителю (например, из SSE-события). */
  endReason: string | null;
  onClose: () => void;
}

export default function RemoteSessionDialog({
  session,
  deviceId,
  canInject,
  endReason,
  onClose,
}: RemoteSessionDialogProps) {
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);
  const stopSession = useStopRemoteSession(deviceId);
  /** Причина окончания, замеченная самим окном (поток оборвался). */
  const [streamEndReason, setStreamEndReason] = useState<string | null>(null);

  const handleStop = () => {
    stopSession.mutate(session.id, {
      // Окно закрываем только после успешного ответа сервера: иначе администратор не увидит,
      // что сессия действительно остановлена (индикатор на устройстве снят).
      onSuccess: () => onClose(),
    });
  };

  const endedReason = endReason ?? streamEndReason;
  const sessionEnded = endedReason !== null || session.status === 'CLOSED' || session.status === 'FAILED';

  return (
    <dialog
      ref={dialogRef}
      className="modal-dialog is-card max-w-5xl"
      aria-labelledby="remote-session-title"
    >
      <div className="p-4 sm:p-5">
        <div className="flex items-start justify-between gap-4 mb-3">
          <div className="min-w-0">
            <h2 id="remote-session-title" className="text-lg font-semibold text-gray-900">
              Экран устройства
            </h2>
            <p className="text-xs text-gray-500 mt-0.5 break-all">
              Устройство: <span className="font-medium">{deviceId}</span>
              {canInject ? ' · управление включено' : ' · только просмотр'}
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Закрыть окно"
            className="touch-target p-1 rounded-lg text-gray-400 hover:text-gray-600 hover:bg-gray-100 flex-shrink-0"
            title="Закрыть окно"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <div
          className={`mb-3 flex items-start gap-2 rounded-lg px-3 py-2 text-xs ${
            canInject
              ? 'bg-amber-50 dark:bg-amber-500/10 text-amber-800 dark:text-amber-300 ring-1 ring-inset ring-amber-600/20'
              : 'bg-gray-50 text-gray-600 ring-1 ring-inset ring-gray-400/20'
          }`}
        >
          <ShieldAlert className="h-4 w-4 flex-shrink-0 mt-0.5" />
          <span>
            Сессия <span className="font-medium">видна на устройстве</span> — горит уведомление с
            кнопкой остановки, поэтому пользователь знает о наблюдении.
            {canInject
              ? ' Управление позволяет выполнить на устройстве любые действия, включая необратимые — они отражаются в журнале.'
              : ' Управление недоступно вашей роли.'}
          </span>
        </div>

        {sessionEnded ? (
          <p className="mb-3 text-sm text-gray-600 rounded-lg bg-gray-100 px-3 py-2">
            Сессия завершена{endedReason ? `: ${endedReason}` : ''}.
          </p>
        ) : (
          <p className="mb-3 text-xs text-gray-500">
            Ограничение сессии: {session.ttlSeconds ?? '—'} с · {session.fps ?? '—'} кадр/с
            {session.maxLongSide ? ` · кадр до ${session.maxLongSide} px по длинной стороне` : ''}.
            Сессия закроется автоматически по истечении срока.
          </p>
        )}

        <RemoteScreenView
          // `key` по идентификатору сессии: смена сессии пересоздаёт компонент, и поле ввода
          // не переносит «чужой» текст на другое устройство (без эффекта сброса состояния).
          key={session.id}
          sessionId={session.id}
          enabled={!sessionEnded}
          canInject={canInject}
          deviceId={deviceId}
          onStreamClosed={() => setStreamEndReason('поток прерван')}
        />

        <div className="mt-4 flex items-center justify-end gap-2">
          <button
            type="button"
            onClick={handleStop}
            disabled={sessionEnded || stopSession.isPending}
            className="px-4 py-2 rounded-lg bg-red-600 text-white text-sm font-medium hover:bg-red-700
                       disabled:opacity-50 disabled:cursor-not-allowed"
          >
            {stopSession.isPending ? 'Останавливаем…' : 'Остановить сессию'}
          </button>
        </div>
      </div>
    </dialog>
  );
}

