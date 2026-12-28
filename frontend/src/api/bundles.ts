import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type {
  AppBundle,
  AppBundleFromConfigurationRequest,
  AppBundleRequest,
  ApplyBundleRequest,
  ApplyBundleResult,
} from '../types';

/**
 * Пакеты приложений (Application Bundles).
 *
 * Пакет — именованный набор приложений каталога, применяемый к конфигурациям одним действием.
 * Применение меняет состав приложений конфигураций, поэтому после мутаций инвалидируются и
 * `bundles`, и `configurations` (открытая форма конфигурации должна увидеть новый состав).
 */

export const useBundles = (search?: string) =>
  useQuery({
    queryKey: ['bundles', search ?? ''],
    queryFn: async () => {
      const { data } = await apiClient.get<AppBundle[]>('/api/bundles', {
        params: search ? { search } : undefined,
      });
      return data;
    },
  });

export const useBundle = (id?: string) =>
  useQuery({
    queryKey: ['bundles', id],
    enabled: Boolean(id),
    queryFn: async () => {
      const { data } = await apiClient.get<AppBundle>(`/api/bundles/${id}`);
      return data;
    },
  });

export const useCreateBundle = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: AppBundleRequest) => {
      const { data } = await apiClient.post<AppBundle>('/api/bundles', payload);
      return data;
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['bundles'] });
      void qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

export const useUpdateBundle = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, payload }: { id: string; payload: AppBundleRequest }) => {
      const { data } = await apiClient.put<AppBundle>(`/api/bundles/${id}`, payload);
      return data;
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['bundles'] });
      void qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

export const useDeleteBundle = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      await apiClient.delete(`/api/bundles/${id}`);
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['bundles'] });
      void qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

/** Применение пакета к конфигурациям (ADD/REPLACE). */
export const useApplyBundle = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, request }: { id: string; request: ApplyBundleRequest }) => {
      const { data } = await apiClient.post<ApplyBundleResult>(`/api/bundles/${id}/apply`, request);
      return data;
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['configurations'] });
      void qc.invalidateQueries({ queryKey: ['bundles'] });
      void qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

/** Создание пакета из текущего состава приложений конфигурации. */
export const useCreateBundleFromConfiguration = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({
      configurationId,
      request,
    }: {
      configurationId: string;
      request: AppBundleFromConfigurationRequest;
    }) => {
      const { data } = await apiClient.post<AppBundle>(
        `/api/bundles/from-configuration/${configurationId}`,
        request,
      );
      return data;
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['bundles'] });
      void qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};
