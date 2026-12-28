import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { Configuration, ConfigurationRequest } from '../types';

// Получить все конфигурации
export const useConfigurations = () => {
  return useQuery({
    queryKey: ['configurations'],
    queryFn: async () => {
      const { data } = await apiClient.get<Configuration[]>('/api/configurations');
      return data;
    },
    // Конфигурации меняются только из панели (свои мутации инвалидируют кэш);
    // интервал — редкая страховка на случай правок из другой сессии.
    refetchInterval: 5 * 60_000,
    refetchIntervalInBackground: false,
  });
};

// Получить одну конфигурацию по ID
export const useConfiguration = (id: string) => {
  return useQuery({
    queryKey: ['configurations', id],
    queryFn: async () => {
      const { data } = await apiClient.get<Configuration>(`/api/configurations/${id}`);
      return data;
    },
    enabled: !!id,
  });
};

// Создать конфигурацию
export const useCreateConfiguration = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (data: ConfigurationRequest) => {
      const { data: response } = await apiClient.post<Configuration>('/api/configurations', data);
      return response;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['configurations'] });
    },
  });
};

// Клонировать конфигурацию (независимая копия без переноса устройств)
export const useDuplicateConfiguration = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, name }: { id: string; name?: string }) => {
      const { data: response } = await apiClient.post<Configuration>(
        `/api/configurations/${id}/duplicate`,
        { name: name?.trim() ? name.trim() : null },
      );
      return response;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['configurations'] });
    },
  });
};

// Обновить конфигурацию
export const useUpdateConfiguration = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, data }: { id: string; data: ConfigurationRequest }) => {
      const { data: response } = await apiClient.put<Configuration>(`/api/configurations/${id}`, data);
      return response;
    },
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['configurations'] });
      queryClient.invalidateQueries({ queryKey: ['configurations', variables.id] });
    },
  });
};

// Удалить конфигурацию
export const useDeleteConfiguration = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      await apiClient.delete(`/api/configurations/${id}`);
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['configurations'] });
    },
  });
};
