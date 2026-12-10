import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { getAccessToken, refreshSession } from './tokens';
import { SESSION_EXPIRED_EVENT } from '../contexts/auth';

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
  | 'artifact.created'
  /**
   * Устройство прислало снимок каталога (`LIST_FILES`) — панель обновляет раздел
   * «Содержимое каталога» без ручного F5. Аудитория — ADMIN/OPERATOR.
   */
  | 'file.listing'
  /**
   * Смена состояния сессии удалённого управления (`meta.status` =
   * `requested|active|closed|failed`). Аудитория — ADMIN/OPERATOR: это факт сессии,
   * а не кадры (сами кадры в поток событий не попадают).
   */
  | 'remote.session';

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

/**
 * Получает одноразовый тикет для `EventSource` (обычный JWT-заголовок добавляет axios).
 *
 * <p>При {@code 401} (просроченный access-токен) один раз пробуем продлить сессию и
 * повторить. Если не удалось — сигналим об истечении сессии, и поток не переподключается
 * бесконечно (раньше был вечный ретрай с протухшим токеном → 500 в логах).
 *
 * @throws SessionExpiredError если сессию продлить не удалось (ретраить бессмысленно)
 */
class SessionExpiredError extends Error {}

async function fetchTicket(): Promise<string> {
  const request = async (token: string | null) =>
    fetch('/api/events/ticket', {
      method: 'POST',
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });

  let res = await request(getAccessToken());
  if (res.status === 401) {
    const newToken = await refreshSession();
    if (!newToken) {
      window.dispatchEvent(new CustomEvent(SESSION_EXPIRED_EVENT));
      throw new SessionExpiredError('session expired');
    }
    res = await request(newToken);
  }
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
    if (!enabled || !getAccessToken()) {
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
          // Инвентарь приложений (V41): устройство прислало новый снимок списка приложений.
          queryClient.invalidateQueries({ queryKey: ['device-apps'] });
          queryClient.invalidateQueries({ queryKey: ['stats'] });
          // Enrollment меняет ряд «Развёрнуто» (G13) — событие редкое, перезапрос оправдан.
          queryClient.invalidateQueries({ queryKey: ['timeseries'] });
          break;
        case 'command.status':
          if (event.deviceId) {
            queryClient.invalidateQueries({ queryKey: ['device-commands', event.deviceId] });
          } else {
            queryClient.invalidateQueries({ queryKey: ['device-commands'] });
          }
          queryClient.invalidateQueries({ queryKey: ['stats'] });
          // Команды/ошибки меняют ряд (G13). Специально НЕ инвалидируем по 'log.created':
          // логи идут постоянно, ряд перезапрашивался бы «штормом» без пользы.
          queryClient.invalidateQueries({ queryKey: ['timeseries'] });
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
        case 'audit.created': {
          queryClient.invalidateQueries({ queryKey: ['audit-log'] });
          queryClient.invalidateQueries({ queryKey: ['audit'] });
          // Сигнал приходит и на «ручные» изменения, у которых нет отдельного доменного
          // события: каталог приложений, сертификаты, настройки панели, конфигурации,
          // группы, пользователи, геозоны, лицензия. Обновляем их без перезагрузки
          // страницы. Внимание: `audit.created` доставляется только роли ADMIN
          // (`DomainEvent.visibleTo`); остальным — глобальный `refetchOnWindowFocus`.
          switch (String(event.meta?.entityType ?? '')) {
            case 'APPLICATION':
            case 'APPLICATION_VERSION':
              queryClient.invalidateQueries({ queryKey: ['applications'] });
              break;
            case 'CERTIFICATE':
              queryClient.invalidateQueries({ queryKey: ['certificates'] });
              break;
            case 'SETTING':
              queryClient.invalidateQueries({ queryKey: ['app-settings'] });
              queryClient.invalidateQueries({ queryKey: ['mqtt-status'] });
              break;
            case 'CONFIGURATION':
              queryClient.invalidateQueries({ queryKey: ['configurations'] });
              break;
            case 'GROUP':
              queryClient.invalidateQueries({ queryKey: ['groups'] });
              break;
            case 'USER':
              queryClient.invalidateQueries({ queryKey: ['panel-users'] });
              break;
            case 'GEOFENCE':
              queryClient.invalidateQueries({ queryKey: ['geofences'] });
              break;
            case 'LICENSE':
              queryClient.invalidateQueries({ queryKey: ['license'] });
              break;
            default:
              break;
          }
          break;
        }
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
        case 'file.listing':
          // Устройство прислало снимок каталога (LIST_FILES). Без этого раздела
          // «Содержимое каталога» обновлялся только по F5.
          queryClient.invalidateQueries({ queryKey: ['file-listings'] });
          break;
        case 'remote.session':
          // Сессия перешла в другое состояние (`requested` → `active` → `closed`/`failed`).
          // Обновляем список сессий устройства: панель должна увидеть «устройство
          // подключилось» без перезагрузки страницы, а закрытие — сразу. Журнал аудита
          // тоже: старт/стоп сессии в нём фиксируются.
          queryClient.invalidateQueries({ queryKey: ['remote-sessions'] });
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
      } catch (err) {
        if (disposed) return;
        // Сессия истекла — переподключение бессмысленно (токен не продлевается).
        if (err instanceof SessionExpiredError) return;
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
