import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { RemoteSession, RemoteSessionRequest, RemoteStreamTicket } from '../types';

/**
 * Сессии удалённого управления экрана (G10) — контур панели (`/api/**`, JWT + роли).
 *
 * Запись состояния сессии живёт на сервере, поэтому здесь только `useQuery`/`useMutation`,
 * а «живость» приходит по SSE-событию `remote.session` (см. `api/events.ts`): поллинга нет.
 *
 * Доступ: просмотр и остановка — ADMIN/OPERATOR (`device:write`/`device:read`), VIEWER
 * получает `403` от сервера. Панель лишь **отражает** это право (`injectionAllowed`),
 * защита — на сервере (`06-frontend-modern-web.md` §5.2).
 */

/** Активные/последние сессии устройства (RT2). */
export const useDeviceRemoteSessions = (deviceId?: string, options?: { enabled?: boolean }) => {
  return useQuery({
    queryKey: ['remote-sessions', deviceId],
    queryFn: async () => {
      const { data } = await apiClient.get<RemoteSession[]>(
        `/api/devices/${encodeURIComponent(deviceId as string)}/remote-sessions`,
      );
      return data;
    },
    enabled: Boolean(deviceId) && (options?.enabled ?? true),
    // Основное обновление — SSE `remote.session`; короткий интервал страхует от падения потока.
    refetchInterval: 30_000,
    refetchIntervalInBackground: false,
  });
};

/**
 * Запрос сессии удалённого управления (RT1).
 *
 * Возвращает `201` и созданную сессию в статусе `PENDING`: устройство ещё не подтвердило
 * готовность. Это нормальный исход, а не ошибка — устройство могло быть offline.
 */
export const useRequestRemoteSession = (deviceId?: string) => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request?: RemoteSessionRequest) => {
      const { data } = await apiClient.post<RemoteSession>(
        `/api/devices/${encodeURIComponent(deviceId as string)}/remote-sessions`,
        request ?? {},
      );
      return data;
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['remote-sessions', deviceId] });
      void queryClient.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

/** Остановка сессии (RT3). Сервер закрывает и соединение с устройством. */
export const useStopRemoteSession = (deviceId?: string) => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (sessionId: number) => {
      const { data } = await apiClient.delete<RemoteSession>(`/api/remote-sessions/${sessionId}`);
      return data;
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['remote-sessions', deviceId] });
      void queryClient.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

/**
 * Одноразовый тикет на подключение к потоку сессии (RT4).
 *
 * Браузерный WebSocket не может передать заголовок `Authorization`, поэтому право
 * подтверждается короткоживущим одноразовым тикетом (30 с), а JWT в URL не попадает.
 * Тикет — **секрет момента**: он не логируется и не показывается в UI.
 */
export const fetchRemoteStreamTicket = async (sessionId: number): Promise<RemoteStreamTicket> => {
  const { data } = await apiClient.post<RemoteStreamTicket>(
    `/api/remote-sessions/${sessionId}/ticket`,
  );
  return data;
};

/**
 * Собирает адрес потока для панели.
 *
 * `https → wss` (иначе WebSocket не установится), путь берём из ответа сервера — так
 * адрес потока остаётся серверным знанием, а не константой в клиенте.
 */
export const buildViewerStreamUrl = (streamPath: string, sessionId: number, ticket: string): string => {
  const base = window.location.origin;
  const wsBase = base.startsWith('https://')
    ? `wss://${base.slice('https://'.length)}`
    : base.startsWith('http://')
      ? `ws://${base.slice('http://'.length)}`
      : base;
  const path = streamPath.startsWith('/') ? streamPath : `/${streamPath}`;
  const query = new URLSearchParams({ ticket, sessionId: String(sessionId) });
  return `${wsBase}${path}?${query.toString()}`;
};
