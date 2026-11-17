import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';

export interface DeviceLogEntry {
  id: number;
  deviceNumber: string;   // == deviceId
  deviceId?: string;
  timestamp: number;
  logLevel: number;       // 2..6
  levelName: string;      // VERBOSE..ERROR
  packageId?: string;
  message: string;
  receivedAt: string;     // ISO
}

export interface DeviceLogFilter {
  deviceNumber?: string;
  deviceId?: string;
  packageId?: string;
  minLevel?: number;
  maxLevel?: number;
  fromTs?: number;
  toTs?: number;
  search?: string;
  page?: number;
  size?: number;
  sort?: string;
}

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export const useDeviceLogs = (filter: DeviceLogFilter) => {
  return useQuery({
    queryKey: ['device-logs', filter],
    queryFn: async () => {
      const params = new URLSearchParams();
      Object.entries(filter).forEach(([k, v]) => {
        if (v !== undefined && v !== null && v !== '') params.append(k, String(v));
      });
      const { data } = await apiClient.get<Page<DeviceLogEntry>>(`/api/device-logs?${params.toString()}`);
      return data;
    },
    refetchInterval: 60_000,          // страховка; основное обновление — SSE (log.created)
    refetchIntervalInBackground: false,
  });
};

export const useDeviceLog = (id: number | null) => {
  return useQuery({
    queryKey: ['device-logs', 'one', id],
    queryFn: async () => {
      const { data } = await apiClient.get<DeviceLogEntry>(`/api/device-logs/${id}`);
      return data;
    },
    enabled: !!id,
  });
};

export const usePurgeDeviceLogs = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: { before?: string; deviceNumber?: string }) => {
      if (payload.deviceNumber) {
        const { data } = await apiClient.delete<{ deleted: number }>(`/api/device-logs/device/${payload.deviceNumber}`);
        return data;
      }
      const { data } = await apiClient.delete<{ deleted: number }>(`/api/device-logs/purge?before=${payload.before}`);
      return data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['device-logs'] }),
  });
};
