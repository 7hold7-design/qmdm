import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { TrackMatchingSettings } from '../types';

/**
 * Настройки привязки трека к дорогам (map matching) — раздел «Настройки».
 *
 * Чтение — все роли (`GET /api/settings/track-matching`); запись — только ADMIN (`PUT`),
 * проверяется на сервере. Адреса движка OSRM задаются окружением и наружу не отдаются:
 * панель видит лишь признак `engineConfigured`.
 */
export const useTrackMatchingSettings = () => {
  return useQuery({
    queryKey: ['app-settings', 'track-matching'],
    queryFn: async () => {
      const { data } = await apiClient.get<TrackMatchingSettings>('/api/settings/track-matching');
      return data;
    },
  });
};

/** Сохранение настроек привязки (только ADMIN — ограничение задано на сервере). */
export const useUpdateTrackMatchingSettings = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: TrackMatchingSettings) => {
      const { data } = await apiClient.put<TrackMatchingSettings>(
        '/api/settings/track-matching',
        payload,
      );
      return data;
    },
    onSuccess: (saved) => {
      qc.setQueryData(['app-settings', 'track-matching'], saved);
    },
  });
};
