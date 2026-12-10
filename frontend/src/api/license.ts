import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { LicenseStatus } from '../types';

/**
 * Лицензия QMDM (офлайн-модель).
 *
 * Просмотр — любой пользователь с `device:read` (`GET /api/license`); загрузка, перечитывание
 * и сброс — только ADMIN (правила заданы на сервере). Лицензию можно загрузить прямо из панели
 * (`POST /api/license`, multipart) — путь на сборке (`QMDM_LICENSE_FILE`) не обязателен.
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

/** Загрузка файла лицензии через панель (только ADMIN). Содержимое проверяется на сервере. */
export const useUploadLicense = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (file: File) => {
      const formData = new FormData();
      formData.append('file', file);
      const { data } = await apiClient.post<LicenseStatus>('/api/license', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
        timeout: 0,
      });
      return data;
    },
    onSuccess: (saved) => {
      qc.setQueryData(['license'], saved);
      qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

/** Сброс лицензии, загруженной через панель (возврат к источнику из окружения). */
export const useDeleteLicense = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      const { data } = await apiClient.delete<LicenseStatus>('/api/license');
      return data;
    },
    onSuccess: (saved) => {
      qc.setQueryData(['license'], saved);
      qc.invalidateQueries({ queryKey: ['audit'] });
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
