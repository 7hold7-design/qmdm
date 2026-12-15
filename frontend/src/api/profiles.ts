import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type {
  DeviceProfile,
  DeviceProfileField,
  DeviceProfileRequest,
  EffectiveSettings,
  ProfileAssignment,
  ProfileCollectionCatalogItem,
  ProfileCollectionItem,
  ProfileCollectionKind,
  ProfileExport,
  ProfileImportRequest,
  ProfileSimulation,
  ProfileTemplate,
} from '../types';

/**
 * Профили устройств (SOTI-подобная модель).
 *
 * Профиль назначается на группу или на устройство и имеет приоритет над конфигурацией.
 * Сервер после любого изменения сам рассылает устройствам `configUpdated`, поэтому здесь
 * достаточно инвалидировать кэши — «догонять» устройство вручную не нужно.
 */

// Список профилей (поиск выполняется на сервере).
// ВАЖНО: ключ отделён от «одного профиля» (`['profiles', 'item', id]`) — иначе на странице
// создания (`/profiles/new`, id пустой) форма получала бы из кэша СПИСОК профилей как один профиль.
export const useProfiles = (search?: string) => {
  return useQuery({
    queryKey: ['profiles', 'list', search ?? ''],
    queryFn: async () => {
      const { data } = await apiClient.get<DeviceProfile[]>('/api/profiles', {
        params: search ? { search } : undefined,
      });
      return data;
    },
  });
};

// Один профиль (отдельное пространство ключей — см. комментарий у useProfiles).
export const useProfile = (id: string) => {
  return useQuery({
    queryKey: ['profiles', 'item', id],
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

// ==================== Коллекции профиля (Phase 3) ====================

/** Текущие элементы коллекций профиля. */
export const useProfileCollections = (id: string) => {
  return useQuery({
    queryKey: ['profile-collections', id],
    queryFn: async () => {
      const { data } = await apiClient.get<ProfileCollectionItem[]>(
        `/api/profiles/${id}/collections`,
      );
      return data;
    },
    enabled: !!id,
  });
};

/**
 * Кандидаты из конфигурации для выбора в профиль (PC3).
 * Профиль не заводит свои формы: APK, файлы и точки доступа создаются штатными разделами панели.
 */
export const useProfileCollectionCatalog = (
  id: string,
  configurationId: string,
  kind: ProfileCollectionKind | null,
) => {
  return useQuery({
    queryKey: ['profile-collections-catalog', id, configurationId, kind ?? ''],
    queryFn: async () => {
      const { data } = await apiClient.get<ProfileCollectionCatalogItem[]>(
        `/api/profiles/${id}/collections/catalog`,
        { params: { configurationId, kind } },
      );
      return data;
    },
    enabled: !!id && !!configurationId && !!kind,
  });
};

/** Полная замена коллекций профиля (сервер сам рассылает устройствам `configUpdated`). */
export const useSetProfileCollections = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({
      id,
      items,
      confirmDangerous,
    }: {
      id: string;
      items: ProfileCollectionItem[];
      confirmDangerous?: boolean;
    }) => {
      const { data } = await apiClient.put<ProfileCollectionItem[]>(
        `/api/profiles/${id}/collections`,
        { items, confirmDangerous },
      );
      return data;
    },
    onSuccess: (_, variables) => {
      queryClient.invalidateQueries({ queryKey: ['profile-collections', variables.id] });
      queryClient.invalidateQueries({ queryKey: ['profiles', variables.id] });
      queryClient.invalidateQueries({ queryKey: ['effective-settings'] });
    },
  });
};

// ==================== Шаблоны, экспорт/импорт, симулятор ====================

/** Готовые шаблоны профилей (типовые задачи). */
export const useProfileTemplates = () => {
  return useQuery({
    queryKey: ['profile-templates'],
    queryFn: async () => {
      const { data } = await apiClient.get<ProfileTemplate[]>('/api/profiles/templates');
      return data;
    },
    staleTime: 30 * 60_000,
  });
};

/** Создать профиль из шаблона. Опасный шаблон требует ADMIN и подтверждения. */
export const useApplyProfileTemplate = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ key, confirmDangerous }: { key: string; confirmDangerous?: boolean }) => {
      const { data } = await apiClient.post<DeviceProfile>(
        `/api/profiles/templates/${key}/apply`,
        null,
        { params: confirmDangerous ? { confirmDangerous: true } : undefined },
      );
      return data;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['profiles'] });
    },
  });
};

/** Выгрузка профиля (поля + коллекции) — для переноса на другой контур. */
export const useExportProfile = () => {
  return useMutation({
    mutationFn: async (id: string) => {
      const { data } = await apiClient.get<ProfileExport>(`/api/profiles/${id}/export`);
      return data;
    },
  });
};

/** Импорт профиля: `overwrite` перезаписывает профиль с тем же именем. */
export const useImportProfile = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (payload: ProfileImportRequest) => {
      const { data } = await apiClient.post<DeviceProfile>('/api/profiles/import', payload);
      return data;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['profiles'] });
    },
  });
};

/** «Симулятор результата»: эффективные настройки и коллекции без изменения данных. */
export const useSimulateProfiles = () => {
  return useMutation({
    mutationFn: async (payload: { configurationId?: string | null; profileIds: string[] }) => {
      const { data } = await apiClient.post<ProfileSimulation>('/api/profiles/simulate', payload);
      return data;
    },
  });
};
