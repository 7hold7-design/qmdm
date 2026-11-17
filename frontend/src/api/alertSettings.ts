import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { AlertSettings } from '../types';

/**
 * Настройки оповещений (раздел «Настройки»).
 *
 * Чтение доступно всем ролям, запись — только ADMIN (ограничение на сервере).
 * Секретные параметры (адрес webhook, SMTP-доступы) здесь не участвуют: они
 * задаются переменными окружения и наружу не отдаются — сервер сообщает лишь
 * признаки их наличия (`webhookConfigured`/`emailConfigured`).
 */
export const useAlertSettings = () => {
  return useQuery({
    queryKey: ['app-settings', 'alerts'],
    queryFn: async () => {
      const { data } = await apiClient.get<AlertSettings>('/api/settings/alerts');
      return data;
    },
    staleTime: Infinity,
    refetchIntervalInBackground: false,
  });
};

/** Сохранение настроек оповещений (только ADMIN — проверяется на сервере). */
export const useUpdateAlertSettings = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: AlertSettings) => {
      const { data } = await apiClient.put<AlertSettings>('/api/settings/alerts', payload);
      return data;
    },
    onSuccess: (saved) => qc.setQueryData(['app-settings', 'alerts'], saved),
  });
};
