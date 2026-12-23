import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { Group, GroupQrPayload, GroupQrRequest, GroupRequest } from '../types';

export const useGroups = (search?: string) => {
  return useQuery({
    queryKey: ['groups', search ?? ''],
    queryFn: async () => {
      const params = search ? `?search=${encodeURIComponent(search)}` : '';
      const { data } = await apiClient.get<Group[]>(`/api/groups${params}`);
      return data;
    },
    // Группы меняются из панели (мутации инвалидируют кэш); интервал — редкая страховка.
    refetchInterval: 5 * 60_000,
    refetchIntervalInBackground: false,
  });
};

export const useGroup = (id?: string) => {
  return useQuery({
    queryKey: ['groups', id],
    queryFn: async () => {
      const { data } = await apiClient.get<Group>(`/api/groups/${id}`);
      return data;
    },
    enabled: !!id,
  });
};

export const useCreateGroup = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (data: GroupRequest) => {
      const { data: res } = await apiClient.post<Group>('/api/groups', data);
      return res;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['groups'] }),
  });
};

export const useUpdateGroup = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, data }: { id: string; data: GroupRequest }) => {
      const { data: res } = await apiClient.put<Group>(`/api/groups/${id}`, data);
      return res;
    },
    onSuccess: (_, v) => {
      qc.invalidateQueries({ queryKey: ['groups'] });
      qc.invalidateQueries({ queryKey: ['groups', v.id] });
    },
  });
};

/**
 * Перемещение узла дерева (структурная операция). Отдельный вызов, а не `PUT`:
 * сервер намеренно НЕ меняет родителя при обновлении реквизитов — иначе «поле не прислали»
 * означало бы «перенести в корень». Перенос в корень — это `parentId: null` здесь.
 */
export const useMoveGroup = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, parentId }: { id: string; parentId: string | null }) => {
      const { data: res } = await apiClient.post<Group>(`/api/groups/${id}/move`, { parentId });
      return res;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['groups'] });
      qc.invalidateQueries({ queryKey: ['devices'] });
    },
  });
};

export const useDeleteGroup = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      await apiClient.delete(`/api/groups/${id}`);
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['groups'] });
      qc.invalidateQueries({ queryKey: ['devices'] });
    },
  });
};

/** Назначить/снять группу с устройства (groupId === null — отвязать) */
export const useAssignGroupToDevice = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ deviceId, groupId }: { deviceId: string; groupId: string | null }) => {
      const url = groupId
        ? `/api/devices/${deviceId}/group?groupId=${encodeURIComponent(groupId)}`
        : `/api/devices/${deviceId}/group`;
      await apiClient.patch(url);
    },
    onSuccess: (_, v) => {
      qc.invalidateQueries({ queryKey: ['devices'] });
      qc.invalidateQueries({ queryKey: ['devices', v.deviceId] });
      qc.invalidateQueries({ queryKey: ['groups'] });
    },
  });
};

export const useBulkAssignGroup = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ deviceIds, groupId }: { deviceIds: string[]; groupId: string | null }) => {
      const { data } = await apiClient.patch<{ updated: number }>(
        '/api/devices/bulk/group',
        { deviceIds, groupId }
      );
      return data;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['devices'] });
      qc.invalidateQueries({ queryKey: ['groups'] });
    },
  });
};

export const useExportGroups = () =>
  useMutation({
    mutationFn: async () => {
      const { data } = await apiClient.get<GroupRequest[]>('/api/groups/export');
      return data;
    },
  });

/**
 * Сборка QR-кода для группы (`POST /api/groups/{id}/qr-payload`) — «генератор QR-кода».
 *
 * POST (а не GET) потому, что в теле приходят переопределения: URL APK (download location),
 * signature checksum и дополнительные записи bundle. Запрос идёт **по кнопке** (мутация), а не
 * на каждый ввод — иначе каждый символ в поле порождал бы отдельный вызов.
 */
export const useBuildGroupQr = () =>
  useMutation({
    mutationFn: async ({ groupId, request }: { groupId: string; request: GroupQrRequest }) => {
      const { data } = await apiClient.post<GroupQrPayload>(
        `/api/groups/${encodeURIComponent(groupId)}/qr-payload`,
        request,
      );
      return data;
    },
  });

export const useImportGroups = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (groups: GroupRequest[]) => {
      const { data } = await apiClient.post<{
        imported: number;
        updated: number;
        skipped: number;
        /** Узлы, чей родитель не разрешился (битая ссылка или цикл в файле) — их не «теряем молча». */
        unresolved?: number;
      }>('/api/groups/import', groups);
      return data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['groups'] }),
  });
};
