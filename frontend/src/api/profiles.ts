import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type {
  DeviceProfile,
  DeviceProfileField,
  DeviceProfileRequest,
  EffectiveSettings,
  ProfileAssignment,
} from '../types';

/**
 * Профили устройств (SOTI-подобная модель).
 *
 * Профиль назначается на группу или на устройство и имеет приоритет над конфигурацией.
 * Сервер после любого изменения сам рассылает устройствам `configUpdated`, поэтому здесь
 * достаточно инвалидировать кэши — «догонять» устройство вручную не нужно.
 */

// Список профилей (поиск выполняется на сервере).
export const useProfiles = (search?: string) => {
  return useQuery({
    queryKey: ['profiles', search ?? ''],
    queryFn: async () => {
      const { data } = await apiClient.get<DeviceProfile[]>('/api/profiles', {
        params: search ? { search } : undefined,
      });
      return data;
    },
  });
};

// Один профиль.
export const useProfile = (id: string) => {
  return useQuery({
    queryKey: ['profiles', id],
    queryFn: async () => {
      const { data } = await apiClient.get<DeviceProfile>(`/api/profiles/${id}`);
      return data;
    },
    enabled: !!id,
  });
};

/**
 * Белый список полей профиля — схема редактора.
 * Приходит с сервера: неразрешённое поле физически нельзя ввести (схема и валидация — один источник).
 */
export const useProfileFields = () => {
  return useQuery({
    queryKey: ['profile-fields'],
    queryFn: async () => {
      const { data } = await apiClient.get<DeviceProfileField[]>('/api/profiles/fields');
      return data;
    },
    // Схема меняется только с релизом сервера — держим дольше обычного.
    staleTime: 30 * 60_000,
  });
};

// Где профиль назначен (узлы и устройства) — для карточки профиля.
export const useProfileAssignments = (id: string) => {
  return useQuery({
    queryKey: ['profiles', id, 'assignments'],
    queryFn: async () => {
      const { data } = await apiClient.get<ProfileAssignment[]>(`/api/profiles/${id}/assignments`);
      return data;
    },
    enabled: !!id,
  });
};

export const useCreateProfile = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (data: DeviceProfileRequest) => {
      const { data: response } = await apiClient.post<DeviceProfile>('/api/profiles', data);
      return response;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['profiles'] });
    },
  });
};

export const useUpdateProfile = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, data }: { id: string; data: DeviceProfileRequest }) => {
      const { data: response } = await apiClient.put<DeviceProfile>(`/api/profiles/${id}`, data);
      return response;
    },
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['profiles'] });
      queryClient.invalidateQueries({ queryKey: ['profiles', variables.id] });
      // Значения уехали на устройства — карточки и «эффективные настройки» устарели.
      queryClient.invalidateQueries({ queryKey: ['effective-settings'] });
      queryClient.invalidateQueries({ queryKey: ['device-profiles'] });
    },
  });
};

export const useDeleteProfile = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      await apiClient.delete(`/api/profiles/${id}`);
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['profiles'] });
      queryClient.invalidateQueries({ queryKey: ['effective-settings'] });
      queryClient.invalidateQueries({ queryKey: ['device-profiles'] });
      queryClient.invalidateQueries({ queryKey: ['group-profiles'] });
    },
  });
};

// ==================== Назначения ====================

/** Профили, назначенные на узел дерева (наследуются поддеревом). */
export const useGroupProfiles = (groupId: string | null) => {
  return useQuery({
    queryKey: ['group-profiles', groupId ?? ''],
    queryFn: async () => {
      const { data } = await apiClient.get<ProfileAssignment[]>(`/api/groups/${groupId}/profiles`);
      return data;
    },
    enabled: !!groupId,
  });
};

export const useSetGroupProfiles = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ groupId, profileIds }: { groupId: string; profileIds: string[] }) => {
      const { data } = await apiClient.put<ProfileAssignment[]>(
        `/api/groups/${groupId}/profiles`,
        { profileIds },
      );
      return data;
    },
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['group-profiles', variables.groupId] });
      queryClient.invalidateQueries({ queryKey: ['profiles'] });
      queryClient.invalidateQueries({ queryKey: ['devices'] });
      queryClient.invalidateQueries({ queryKey: ['effective-settings'] });
    },
  });
};

/** Применимые к устройству профили (включая групповые) в порядке применения. */
export const useDeviceProfiles = (deviceId: string) => {
  return useQuery({
    queryKey: ['device-profiles', deviceId],
    queryFn: async () => {
      const { data } = await apiClient.get<ProfileAssignment[]>(`/api/devices/${deviceId}/profiles`);
      return data;
    },
    enabled: !!deviceId,
  });
};

/** Назначение профилей на само устройство (порядок = порядок применения). */
export const useSetDeviceProfiles = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ deviceId, profileIds }: { deviceId: string; profileIds: string[] }) => {
      const { data } = await apiClient.put<ProfileAssignment[]>(
        `/api/devices/${deviceId}/profiles`,
        { profileIds },
      );
      return data;
    },
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['device-profiles', variables.deviceId] });
      queryClient.invalidateQueries({ queryKey: ['effective-settings', variables.deviceId] });
      queryClient.invalidateQueries({ queryKey: ['profiles'] });
      queryClient.invalidateQueries({ queryKey: ['devices'] });
    },
  });
};

/** «Эффективные настройки» устройства: что уедет и откуда взято каждое значение. */
export const useEffectiveSettings = (deviceId: string) => {
  return useQuery({
    queryKey: ['effective-settings', deviceId],
    queryFn: async () => {
      const { data } = await apiClient.get<EffectiveSettings>(
        `/api/devices/${deviceId}/effective-settings`,
      );
      return data;
    },
    enabled: !!deviceId,
  });
};
