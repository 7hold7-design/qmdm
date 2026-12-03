import { useState } from 'react';
import { MonitorSmartphone, Loader2, ShieldAlert } from 'lucide-react';
import toast from 'react-hot-toast';
import { useDeviceRemoteSessions, useRequestRemoteSession, useStopRemoteSession } from '../../api/remoteSessions';
import { getApiErrorMessage } from '../../utils/apiError';
import RemoteSessionDialog from './RemoteSessionDialog';
import type { RemoteSession } from '../../types';

/**
 * Панель удалённого управления в карточке устройства (G10).
 *
 * <p><b>Почему запрос и просмотр разделены.</b> Запрос сессии — это команда устройству в
 * очередь (`START_REMOTE_CONTROL`): оно может быть offline и ответить позже. Поэтому после
 * запроса администратор видит состояние `PENDING` («запрошено, устройство ещё не подключилось»)
 * и кнопку остановки, а не бесконечный спиннер.
 *
 * <p><b>Серверные отказы показываются как есть</b> (`409` — версия Android или уже есть живая
 * сессия, `403` — запрет политики/роль): это осмысленные причины, и администратору нужно
 * понимать, что именно произошло.
 */
export interface RemoteControlPanelProps {
  /** deviceId устройства (не UUID). */
  deviceId: string;
  /** API-уровень Android с карточки устройства. */
  apiLevel?: number | null;
  /** Пользователь — ADMIN: управление (инъекция) разрешено. OPERATOR — только просмотр. */
  isAdmin: boolean;
  /** Пользователь не VIEWER: может подключаться к потоку (ADMIN/OPERATOR). */
  canWatch: boolean;
}

/** Минимальная версия Android для тихой сессии (совпадает с серверной политикой). */
const MIN_API_LEVEL = 30;

export default function RemoteControlPanel({
  deviceId,
  apiLevel,
  isAdmin,
  canWatch,
}: RemoteControlPanelProps) {
  const { data: sessions, isLoading } = useDeviceRemoteSessions(deviceId, { enabled: canWatch });
  const requestSession = useRequestRemoteSession(deviceId);
  const stopSession = useStopRemoteSession(deviceId);
  /** Сессия, открытая в окне просмотра. */
  const [openSessionId, setOpenSessionId] = useState<number | null>(null);

  const supported = typeof apiLevel === 'number' && apiLevel >= MIN_API_LEVEL;
  const live = (sessions ?? []).find((s) => s.status === 'PENDING' || s.status === 'ACTIVE') ?? null;
  const openSession =
    openSessionId !== null ? (sessions ?? []).find((s) => s.id === openSessionId) ?? null : null;

  const handleRequest = async () => {
    try {
      const session = await requestSession.mutateAsync({});
      // Сессия создана в статусе PENDING: устройство получит команду и подтвердит готовность.
      setOpenSessionId(session.id);
      toast.success('Запрос сессии отправлен устройству');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось запросить сессию'));
    }
  };

  const handleStop = async (session: RemoteSession) => {
    try {
      await stopSession.mutateAsync(session.id);
      if (openSessionId === session.id) setOpenSessionId(null);
      toast.success('Сессия остановлена');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось остановить сессию'));
    }
  };

  const hint = !canWatch
    ? 'Наблюдение за экраном недоступно роли «только чтение».'
    : !supported
      ? `Требуется Android 11 (API 30) — на устройстве API ${apiLevel ?? 'неизвестен'}.`
      : null;

  return (
    <div className="bg-surface p-6 rounded-xl shadow-sm border border-gray-100 h-full">
      <h3 className="text-base font-semibold text-gray-800 mb-1 flex items-center">
        <MonitorSmartphone className="h-4 w-4 mr-2 text-indigo-600 dark:text-indigo-300" />
        Удалённое управление
      </h3>
      <p className="text-xs text-gray-500 mb-4">
        Живой экран устройства. Сессия <span className="font-medium">видна на устройстве</span>{' '}
        (постоянное уведомление с кнопкой остановки) и ограничена по времени.
      </p>

      {hint ? (
        <p className="text-xs text-gray-500 flex items-start gap-2 rounded-lg bg-gray-50 px-3 py-2">
          <ShieldAlert className="h-4 w-4 flex-shrink-0 mt-0.5 text-gray-400" />
          {hint}
        </p>
      ) : (
        <div className="flex flex-wrap items-center gap-2">
          {live ? (
            <>
              <span className="text-xs px-2 py-1 rounded-full bg-green-50 dark:bg-green-500/10 text-green-700 dark:text-green-300 ring-1 ring-inset ring-green-600/20">
                {live.status === 'ACTIVE' ? 'Сессия активна' : 'Устройство подключается…'}
              </span>
              <button
                type="button"
                onClick={() => setOpenSessionId(live.id)}
                className="px-4 py-2 rounded-lg bg-indigo-600 text-white text-sm font-medium hover:bg-indigo-700"
              >
                Открыть экран
              </button>
              <button
                type="button"
                onClick={() => void handleStop(live)}
                disabled={stopSession.isPending}
                className="px-4 py-2 rounded-lg border border-red-200 dark:border-red-500/30 text-red-700 dark:text-red-300 text-sm font-medium
                           hover:bg-red-50 dark:bg-red-500/10 disabled:opacity-50 disabled:cursor-not-allowed"
              >
                Остановить
              </button>
            </>
          ) : (
            <button
              type="button"
              onClick={() => void handleRequest()}
              disabled={requestSession.isPending || isLoading}
              className="px-4 py-2 rounded-lg bg-indigo-600 text-white text-sm font-medium hover:bg-indigo-700
                         disabled:opacity-50 disabled:cursor-not-allowed flex items-center"
            >
              {requestSession.isPending ? <Loader2 className="h-4 w-4 mr-2 animate-spin" /> : null}
              Запросить экран
            </button>
          )}

          {!isAdmin ? (
            <span className="text-xs text-gray-500">
              Управление (нажатия, ввод текста) доступно роли «Администратор».
            </span>
          ) : null}
        </div>
      )}

      {openSession ? (
        <RemoteSessionDialog
          session={openSession}
          deviceId={deviceId}
          // Право на ввод берём из ЗАПИСИ сессии: сервер выставил его по роли в момент запроса,
          // и оно не должно «повышаться» от того, что кнопка показана в UI.
          canInject={openSession.injectionAllowed}
          endReason={null}
          onClose={() => setOpenSessionId(null)}
        />
      ) : null}
    </div>
  );
}
