import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { DeviceAppInventory, ImportAppsRequest, ImportAppsResult } from '../types';

/**
 * Инвентарь приложений устройства (V41): снимок списка установленных приложений
 * и импорт выбранных приложений в конфигурацию.
 *
 * Панель запрашивает скан и импорт; сам снимок формирует устройство и присылает его в
 * контур `/rest/**` (`PUT /rest/plugins/deviceapps/list/{number}`). Изменения приходят по
 * SSE-событию `device.updated` (см. `api/events.ts`), поэтому интервал опроса не нужен.
 *
 * Запросы идут по `deviceId` — это `devices.device_id` (не UUID), как в контрактах.
 */

/** Снимки инвентаря приложений устройства (новейшие первыми). */
export const useDeviceApps = (deviceId?: string) => {
  return useQuery({
    queryKey: ['device-apps', deviceId],
    queryFn: async () => {
      const { data } = await apiClient.get<DeviceAppInventory[]>(
        `/api/devices/${encodeURIComponent(deviceId as string)}/apps`,
      );
      return data;
    },
    enabled: Boolean(deviceId),
  });
};

/** Запуск сканирования приложений на устройстве (ответ придёт снимком). */
export const useScanDeviceApps = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (deviceId: string) => {
      await apiClient.post(`/api/devices/${encodeURIComponent(deviceId)}/apps/scan`);
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['device-apps'] });
      void queryClient.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

/**
 * Импорт выбранных приложений в конфигурацию.
 *
 * Инвалидируется и каталог приложений, и конфигурации: импорт создаёт записи каталога и
 * меняет список приложений конфигурации — это должно быть видно сразу.
 */
export const useImportDeviceApps = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ deviceId, request }: { deviceId: string; request: ImportAppsRequest }) => {
      const { data } = await apiClient.post<ImportAppsResult>(
        `/api/devices/${encodeURIComponent(deviceId)}/apps/import`,
        request,
      );
      return data;
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['device-apps'] });
      void queryClient.invalidateQueries({ queryKey: ['applications'] });
      void queryClient.invalidateQueries({ queryKey: ['configurations'] });
      void queryClient.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};
