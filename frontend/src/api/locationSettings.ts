import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { LocationSettings } from '../types';

/**
 * Настройки геолокации/трека — раздел «Настройки».
 *
 * Чтение — все роли (`GET /api/settings/locations`); запись — только ADMIN (`PUT`),
 * проверяется на сервере. Значения применяются без пересборки (хранятся в `app_settings`).
 */
export const useLocationSettings = () => {
  return useQuery({
    queryKey: ['app-settings', 'locations'],
    queryFn: async () => {
      const { data } = await apiClient.get<LocationSettings>('/api/settings/locations');
      return data;
    },
  });
};

/** Сохранение настроек геолокации (только ADMIN — ограничение задано на сервере). */
export const useUpdateLocationSettings = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: LocationSettings) => {
      const { data } = await apiClient.put<LocationSettings>('/api/settings/locations', payload);
      return data;
    },
    onSuccess: (saved) => {
      qc.setQueryData(['app-settings', 'locations'], saved);
    },
  });
};
