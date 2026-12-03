import { WifiOff } from 'lucide-react';
import { useMqttStatus } from '../../api/mqttStatus';

/**
 * Баннер деградации MQTT-канала публикации (F2).
 *
 * <p>Показывает то, что раньше было «тихой» поломкой: сервер не может опубликовать push →
 * команды доставляются только 15-минутным опросом устройства, а удалённое управление не
 * стартует вовсе (TTL сессии истекает раньше опроса; `RemoteSessionService` теперь честно
 * отвечает 503 с причиной).
 *
 * Ничего не рендерит, когда канал здоров или данных ещё нет — баннер не должен мешать.
 * Причина сбоя приходит с сервера как обычный текст (React экранирует её по умолчанию).
 */
export default function MqttStatusBanner() {
  const { data } = useMqttStatus();

  if (!data || data.healthy) {
    return null;
  }

  return (
    <div
      role="status"
      className="mb-6 rounded-xl border border-amber-200 bg-amber-50 dark:border-amber-500/30 dark:bg-amber-500/10 px-4 py-3"
    >
      <p className="flex items-center gap-2 text-sm font-medium text-amber-800 dark:text-amber-300">
        <WifiOff className="h-4 w-4" />
        MQTT недоступен: команды доставляются только 15-минутным опросом
      </p>
      <p className="mt-1 text-xs text-amber-700 dark:text-amber-300">
        Удалённое управление не запустится, удалённая поддержка (снимок экрана, файлы) придёт
        с задержкой; сбоев подряд: {data.consecutiveFailures}.
        {data.lastError ? ` Причина: ${data.lastError}` : ''}
      </p>
    </div>
  );
}
