import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { RetentionSettings } from '../types';

/**
 * Единые политики хранения телеметрии (ретеншен) — раздел «Хранение данных».
 *
 * Чтение — все роли (`GET /api/settings/retention`); запись — только ADMIN (`PUT`),
 * проверяется на сервере. Значения хранятся в БД (`app_settings`) и применяются
 * ежедневными джобами ротации без пересборки образа.
 */
export const useRetentionSettings = () => {
  return useQuery({
    queryKey: ['app-settings', 'retention'],
    queryFn: async () => {
      const { data } = await apiClient.get<RetentionSettings>('/api/settings/retention');
      return data;
    },
  });
};

/** Сохранение политик хранения (только ADMIN — ограничение задано на сервере). */
export const useUpdateRetentionSettings = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: RetentionSettings) => {
      const { data } = await apiClient.put<RetentionSettings>('/api/settings/retention', payload);
      return data;
    },
    onSuccess: (saved) => {
      qc.setQueryData(['app-settings', 'retention'], saved);
    },
  });
};
