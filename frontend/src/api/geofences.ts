import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { Geofence } from '../types';

/**
 * Геозоны (B2): CRUD из панели.
 *
 * Чтение — все роли (зона нужна для отображения на карте и в журнале оповещений),
 * изменение — OPERATOR/ADMIN (ограничение продублировано на сервере).
 */
export const useGeofences = () => {
  return useQuery({
    queryKey: ['geofences'],
    queryFn: async () => {
      const { data } = await apiClient.get<Geofence[]>('/api/geofences');
      return data;
    },
    // Зоны меняются из панели (мутации инвалидируют кэш); интервал — редкая страховка.
    refetchInterval: 5 * 60_000,
    refetchIntervalInBackground: false,
  });
};

export const useGeofence = (id?: string) => {
  return useQuery({
    queryKey: ['geofences', id],
    queryFn: async () => {
      const { data } = await apiClient.get<Geofence>(`/api/geofences/${id}`);
      return data;
    },
    enabled: !!id,
  });
};

export const useCreateGeofence = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: Geofence) => {
      const { data } = await apiClient.post<Geofence>('/api/geofences', payload);
      return data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['geofences'] }),
  });
};

export const useUpdateGeofence = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, data }: { id: string; data: Geofence }) => {
      const { data: res } = await apiClient.put<Geofence>(`/api/geofences/${id}`, data);
      return res;
    },
    onSuccess: (_, v) => {
      qc.invalidateQueries({ queryKey: ['geofences'] });
      qc.invalidateQueries({ queryKey: ['geofences', v.id] });
    },
  });
};

export const useDeleteGeofence = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      await apiClient.delete(`/api/geofences/${id}`);
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['geofences'] }),
  });
};
