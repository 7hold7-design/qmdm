import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { CertificateUploadRequest, ManagedCertificate } from '../types';

/**
 * CA-сертификаты (G9).
 *
 * Просмотр — все роли (`GET /api/certificates`); загрузка и удаление — только ADMIN
 * (правило задано на сервере: подмена корневого CA подменяет доверие всего парка).
 * PEM панели не отдаётся — только метаданные (см. `types/index.ts`).
 */
export const useCertificates = () => {
  return useQuery({
    queryKey: ['certificates'],
    queryFn: async () => {
      const { data } = await apiClient.get<ManagedCertificate[]>('/api/certificates');
      return data;
    },
  });
};

/** Загрузка публичного CA-сертификата (только ADMIN). */
export const useUploadCertificate = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: CertificateUploadRequest) => {
      const { data } = await apiClient.post<ManagedCertificate>('/api/certificates', payload);
      return data;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['certificates'] });
      qc.invalidateQueries({ queryKey: ['configurations'] });
      qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

/** Удаление CA-сертификата (только ADMIN). */
export const useDeleteCertificate = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: number) => {
      await apiClient.delete(`/api/certificates/${id}`);
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['certificates'] });
      qc.invalidateQueries({ queryKey: ['configurations'] });
      qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};
