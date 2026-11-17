import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { Alert, AlertFilter } from '../types';
import type { PageResponse } from './locations';

/**
 * Журнал оповещений MDM (B2).
 *
 * Создаются сервером при пересечении границ геозон (`AlertService`), панель только
 * читает и подтверждает. Изменения приходят по SSE-событию `alert.created`
 * (см. `api/events.ts`), поэтому интервал опроса здесь не нужен.
 */

/** Собирает query-строку фильтра, пропуская пустые значения. */
function buildQuery(filter: AlertFilter): string {
  const params = new URLSearchParams();
  if (filter.type) params.set('type', filter.type);
  if (filter.severity) params.set('severity', filter.severity);
  if (filter.deviceId) params.set('deviceId', filter.deviceId);
  if (filter.geofenceId) params.set('geofenceId', filter.geofenceId);
  if (filter.acknowledged !== undefined) params.set('acknowledged', String(filter.acknowledged));
  if (filter.from) params.set('from', filter.from);
  if (filter.to) params.set('to', filter.to);
  params.set('page', String(filter.page ?? 0));
  params.set('size', String(filter.size ?? 50));
  return params.toString();
}

export const useAlerts = (filter: AlertFilter) => {
  const query = buildQuery(filter);
  return useQuery({
    queryKey: ['alerts', 'list', query],
    queryFn: async () => {
      const { data } = await apiClient.get<PageResponse<Alert>>(`/api/alerts?${query}`);
      return data;
    },
    // Основное обновление — SSE (`alert.created`); интервал лишь страховка на случай
    // разрыва потока (иначе «пропавшее» оповещение оставалось бы незамеченным).
    refetchInterval: 2 * 60_000,
    refetchIntervalInBackground: false,
  });
};

/** Число неподтверждённых оповещений — бейдж в навигации. */
export const useUnacknowledgedAlertCount = () => {
  return useQuery({
    queryKey: ['alerts', 'unacknowledged', 'count'],
    queryFn: async () => {
      const { data } = await apiClient.get<{ count: number }>('/api/alerts/unacknowledged/count');
      return data.count;
    },
    refetchInterval: 60_000,
    refetchIntervalInBackground: false,
  });
};

/** Подтверждение оповещения (идемпотентно на сервере). */
export const useAcknowledgeAlert = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: number) => {
      const { data } = await apiClient.post<Alert>(`/api/alerts/${id}/acknowledge`);
      return data;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['alerts'] });
    },
  });
};
