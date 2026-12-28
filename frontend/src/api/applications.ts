import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { ApplicationVersion } from '../types';

export interface Application {
  id: string;
  packageName: string;
  name: string;
  version?: string;
  versionCode?: number;
  apkUrl?: string;
  iconUrl?: string;
  systemApp: boolean;
  showIcon: boolean;
  runAfterInstall: boolean;
  runAtBoot: boolean;
  archType?: 'universal' | 'arm64' | 'armeabi' | 'x86' | 'x86_64';
  signatureChecksum?: string;
  createdAt: string;
  updatedAt: string;
}

export type ApplicationRequest = Omit<Application, 'id' | 'createdAt' | 'updatedAt'>;

export const useApplications = () => {
  return useQuery({
    queryKey: ['applications'],
    queryFn: async () => {
      const { data } = await apiClient.get<Application[]>('/api/applications');
      return data;
    },
  });
};

export const useCreateApplication = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (data: ApplicationRequest) => {
      const { data: response } = await apiClient.post<Application>('/api/applications', data);
      return response;
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['applications'] }),
  });
};

export const useUpdateApplication = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, data }: { id: string; data: ApplicationRequest }) => {
      const { data: response } = await apiClient.put<Application>(`/api/applications/${id}`, data);
      return response;
    },
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['applications'] });
      queryClient.invalidateQueries({ queryKey: ['applications', variables.id] });
    },
  });
};

export const useDeleteApplication = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      await apiClient.delete(`/api/applications/${id}`);
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['applications'] }),
  });
};

export const useApplicationVersions = (appId: string) =>
  useQuery({
    queryKey: ['applications', appId, 'versions'],
    enabled: !!appId,
    queryFn: async () => {
      const { data } = await apiClient.get<ApplicationVersion[]>(
        `/api/applications/${appId}/versions`
      );
      return data;
    },
  });

export const useCreateApplicationVersion = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({
      appId,
      payload,
    }: {
      appId: string;
      payload: Partial<ApplicationVersion>;
    }) => {
      const { data } = await apiClient.post<ApplicationVersion>(
        `/api/applications/${appId}/versions`,
        payload
      );
      return data;
    },
    onSuccess: (_, v) => {
      qc.invalidateQueries({ queryKey: ['applications', v.appId, 'versions'] });
      qc.invalidateQueries({ queryKey: ['applications'] });
    },
  });
};

export const useDeleteApplicationVersion = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ appId, versionId }: { appId: string; versionId: number }) => {
      await apiClient.delete(`/api/applications/${appId}/versions/${versionId}`);
    },
    onSuccess: (_, v) => {
      qc.invalidateQueries({ queryKey: ['applications', v.appId, 'versions'] });
      qc.invalidateQueries({ queryKey: ['applications'] });
    },
  });
};
