import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';

/**
 * Живое обновление панели через SSE (`GET /api/events/stream`, backend `event/`).
 *
 * Принцип: сервер присылает «сигнал» `{type, deviceId?, meta?}` — без тела сущности.
 * Клиент по типу инвалидирует нужный React-Query ключ, а данные добирает обычным REST
 * (там же проверка прав через `@PreAuthorize`). Это убирает `refetchInterval`-поллинг.
 *
 * Авторизация: `EventSource` не умеет передавать заголовок `Authorization`, поэтому
 * сначала берём одноразовый тикет (`POST /api/events/ticket`), затем подключаемся
 * с `?ticket=...`. JWT в URL не попадает.
 */

/** Типы доменных событий сервера (синхронно с `com.qmdm.event.DomainEvent`). */
export type ServerEventType =
  | 'device.updated'
  | 'command.status'
  | 'log.created'
  | 'location.created'
  | 'push.created'
  | 'audit.created'
  | 'alert.created'
  /**
   * Артефакт удалённой поддержки (`meta.phase` = `declared|ready|failed`). Приходит
   * только ADMIN/OPERATOR: содержимое экрана рабочего места — не для роли «только чтение».
   */
  | 'artifact.created';

export interface ServerEvent {
  id: number;
  type: ServerEventType;
  entityId?: string;
  deviceId?: string;
  meta?: Record<string, string | number | boolean>;
  ts: number;
}

export interface LiveStatus {
  /** Поток подключён и получено подтверждение `ready`. */
  connected: boolean;
  /** Время (epoch ms) последнего полученного события; null — событий ещё не было. */
  lastEventAt: number | null;
  /** Число успешных переподключений после разрыва (диагностика). */
  reconnects: number;
}

interface TicketResponse {
  ticket: string;
  expiresAt: number;
}

/** Получает одноразовый тикет для `EventSource` (обычный JWT-заголовок добавляет axios). */
async function fetchTicket(): Promise<string> {
  const token = localStorage.getItem('token');
  const res = await fetch('/api/events/ticket', {
    method: 'POST',
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  });
  if (!res.ok) {
    throw new Error(`Ticket request failed: ${res.status}`);
  }
  const data = (await res.json()) as TicketResponse;
  return data.ticket;
}

/**
 * Подписывается на поток событий и инвалидирует кэши React Query.
 *
 * @param options.enabled выключатель (например, пока нет токена)
 * @returns статус соединения для индикатора «live» в UI
 */
export const useServerEvents = (options?: { enabled?: boolean }): LiveStatus => {
  const queryClient = useQueryClient();
  const enabled = options?.enabled ?? true;

  const [status, setStatus] = useState<LiveStatus>({
    connected: false,
    lastEventAt: null,
    reconnects: 0,
  });

  useEffect(() => {
    if (!enabled || !localStorage.getItem('token')) {
      return;
    }

    let disposed = false;
    let source: EventSource | null = null;
    let retryTimer: number | null = null;
    let attempt = 0;

    const handleEvent = (event: ServerEvent) => {
      setStatus((prev) => ({ ...prev, lastEventAt: event.ts ?? Date.now() }));

      switch (event.type) {
        case 'device.updated':
          queryClient.invalidateQueries({ queryKey: ['devices'] });
          queryClient.invalidateQueries({ queryKey: ['stats'] });
          break;
        case 'command.status':
          if (event.deviceId) {
            queryClient.invalidateQueries({ queryKey: ['device-commands', event.deviceId] });
          } else {
            queryClient.invalidateQueries({ queryKey: ['device-commands'] });
          }
          queryClient.invalidateQueries({ queryKey: ['stats'] });
          break;
        case 'log.created':
          queryClient.invalidateQueries({ queryKey: ['device-logs'] });
          break;
        case 'location.created':
          queryClient.invalidateQueries({ queryKey: ['device-locations'] });
          break;
        case 'push.created':
          queryClient.invalidateQueries({ queryKey: ['push-history'] });
          break;
        case 'audit.created':
          queryClient.invalidateQueries({ queryKey: ['audit-log'] });
          break;
        case 'alert.created':
          // Событие видно всем ролям (оповещение — общий инцидент парка),
          // инвалидируем и журнал, и бейдж неподтверждённых.
          queryClient.invalidateQueries({ queryKey: ['alerts'] });
          break;
        case 'artifact.created':
          // Событие адресовано ADMIN/OPERATOR. Инвалидируем список артефактов и снимков
          // каталогов: ответ устройства (`upload` → `ready`) должен появиться в карточке
          // без поллинга — иначе администратор ждёт «вслепую».
          queryClient.invalidateQueries({ queryKey: ['artifacts'] });
          queryClient.invalidateQueries({ queryKey: ['file-listings'] });
          queryClient.invalidateQueries({ queryKey: ['audit'] });
          break;
      }
    };

    const connect = async () => {
      if (disposed) return;
      try {
        const ticket = await fetchTicket();
        if (disposed) return;

        source = new EventSource(`/api/events/stream?ticket=${encodeURIComponent(ticket)}`);

        source.addEventListener('ready', () => {
          attempt = 0;
          setStatus((prev) => ({ ...prev, connected: true }));
        });

        source.addEventListener('domain-event', (e: MessageEvent<string>) => {
          try {
            handleEvent(JSON.parse(e.data) as ServerEvent);
          } catch {
            // Битое событие не должно ронять поток — просто пропускаем.
          }
        });

        source.onerror = () => {
          setStatus((prev) => ({ ...prev, connected: false }));
          source?.close();
          source = null;
          if (disposed) return;
          // Экспоненциальная задержка переподключения (0.5s → 15s), EventSource не умеет сам
          // переиспользовать одноразовый тикет.
          attempt += 1;
          const delay = Math.min(15000, 500 * 2 ** Math.min(attempt, 5));
          retryTimer = window.setTimeout(() => {
            setStatus((prev) => ({ ...prev, reconnects: prev.reconnects + 1 }));
            void connect();
          }, delay);
        };
      } catch {
        if (disposed) return;
        attempt += 1;
        const delay = Math.min(15000, 500 * 2 ** Math.min(attempt, 5));
        retryTimer = window.setTimeout(() => void connect(), delay);
      }
    };

    void connect();

    return () => {
      disposed = true;
      if (retryTimer !== null) window.clearTimeout(retryTimer);
      source?.close();
      setStatus((prev) => ({ ...prev, connected: false }));
    };
  }, [enabled, queryClient]);

  return status;
};
