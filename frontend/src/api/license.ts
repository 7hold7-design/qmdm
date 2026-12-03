import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { LicenseStatus } from '../types';

/**
 * Лицензия QMDM (офлайн-модель).
 *
 * Просмотр — любой пользователь с `device:read` (`GET /api/license`); перечитывание файла —
 * только ADMIN (`POST /api/license/reload`, правило задано на сервере). Загрузки лицензии
 * из панели нет: файл кладётся средствами развёртывания, в панели — кнопка «Перечитать».
 */
export const useLicenseStatus = () => {
  return useQuery({
    queryKey: ['license'],
    queryFn: async () => {
      const { data } = await apiClient.get<LicenseStatus>('/api/license');
      return data;
    },
  });
};

/** Повторное чтение файла лицензии с диска (только ADMIN). */
export const useReloadLicense = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      const { data } = await apiClient.post<LicenseStatus>('/api/license/reload');
      return data;
    },
    onSuccess: (saved) => {
      qc.setQueryData(['license'], saved);
      qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};
