import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from './client'
import type { Device, Command, CommandType, DeviceRequest, ImportResult } from '../types'

export const useDevices = (params?: {
  groupId?: string | null;
  configurationId?: string | null;
  search?: string | null;
  compliance?: string | null;
  /**
   * «Включая подгруппы»: устройства выбранного узла **и всего его поддерева** (дерево групп).
   * По умолчанию — только конкретный узел, как в прежних версиях.
   */
  includeDescendants?: boolean;
}) => {
  const groupId = params?.groupId === null ? '__none__' : (params?.groupId || undefined);
  const configurationId = params?.configurationId === null ? '__none__' : (params?.configurationId || undefined);
  const search = params?.search || undefined;
  const compliance = params?.compliance || undefined;
  // Поддерево имеет смысл только для конкретного узла: для «всех групп» и «без группы» флаг игнорируем.
  const includeDescendants =
    params?.includeDescendants === true && !!groupId && groupId !== '__none__';

  return useQuery({
    queryKey: [
      'devices',
      groupId ?? 'all',
      configurationId ?? 'all',
      search ?? '',
      compliance ?? 'any',
      includeDescendants ? 'subtree' : 'node',
    ],
    queryFn: async () => {
      const qs = new URLSearchParams();
      if (groupId) qs.set('groupId', groupId);
      if (configurationId) qs.set('configurationId', configurationId);
      if (search) qs.set('search', search);
      if (compliance) qs.set('compliance', compliance);
      if (includeDescendants) qs.set('includeDescendants', 'true');
      const suffix = qs.toString() ? `?${qs.toString()}` : '';
      if (import.meta.env.DEV) {
        console.debug(`GET /api/devices${suffix}`);
      }
      const { data } = await apiClient.get<Device[]>(`/api/devices${suffix}`);
      return data;
    },
    // Живое обновление — SSE (см. api/events.ts, useServerEvents в MainLayout).
    // Интервал ниже — только «страховка» на случай падения потока: он длинный и
    // не опрашивает сервер, пока вкладка в фоне (refetchIntervalInBackground: false).
    refetchInterval: 5 * 60_000,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
    staleTime: 0,
  });
};

export const useDevice = (id: string) => {
  return useQuery({
    queryKey: ['devices', id],
    queryFn: async () => {
      const { data } = await apiClient.get<Device>(`/api/devices/${id}`)
      return data
    },
    enabled: !!id,
    refetchInterval: 5 * 60_000,   // страховочный fallback (основное обновление — SSE)
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
    staleTime: 0,
  })
}

export const useDeviceCommands = (deviceId?: string) =>
  useQuery({
    queryKey: ['device-commands', deviceId],
    queryFn: async () => {
      const { data } = await apiClient.get<Command[]>(`/api/devices/${deviceId}/commands`);
      return data;
    },
    enabled: !!deviceId,
    // Статусы команд приходят событиями command.status (SSE); интервал — только страховка.
    refetchInterval: 5 * 60_000,
    refetchIntervalInBackground: false,
  });

export const useSendCommand = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ deviceId, command }: { deviceId: string; command: { type: CommandType; parameters?: Record<string, unknown> } }) =>
      apiClient.post(`/api/devices/${deviceId}/commands`, command),
    onSuccess: (_d, v) => {
  queryClient.invalidateQueries({ queryKey: ['device-commands', v.deviceId] });
  queryClient.invalidateQueries({ queryKey: ['device', v.deviceId] });
},
  });
};

export const useAssignConfiguration = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ deviceId, configurationId }: { deviceId: string; configurationId: string }) => {
      await apiClient.patch(`/api/devices/${deviceId}/configuration?configurationId=${configurationId}`);
    },
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['devices', variables.deviceId] });
    },
  });
};

export const useCreateDevice = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (data: DeviceRequest) => {
      const { data: response } = await apiClient.post<Device>('/api/devices', data);
      return response;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['devices'] }),
  });
};

export const useUpdateDevice = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, data }: { id: string; data: DeviceRequest }) => {
      const { data: response } = await apiClient.put<Device>(`/api/devices/${id}`, data);
      return response;
    },
    onSuccess: (_, v) => {
      qc.invalidateQueries({ queryKey: ['devices'] });
      qc.invalidateQueries({ queryKey: ['devices', v.id] });
    },
  });
};

export const useDeleteDevice = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      await apiClient.delete(`/api/devices/${id}`);
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['devices'] });
      qc.invalidateQueries({ queryKey: ['groups'] });
    },
  });
};

export const useImportDevices = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (items: DeviceRequest[]) => {
      const { data } = await apiClient.post<ImportResult>('/api/devices/import', items);
      return data;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['devices'] });
      qc.invalidateQueries({ queryKey: ['groups'] });
    },
  });
};
