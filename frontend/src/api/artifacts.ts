import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import { filenameFromDisposition } from '../utils/downloadFilename';
import type { ArtifactSettings, DeviceArtifact, DeviceFileListing } from '../types';

/**
 * Артефакты удалённой поддержки (B3): снимки экрана и файлы с устройств.
 *
 * Панель только читает и удаляет: запись (снимок/файл) создаёт устройство через контур
 * `/rest/**` (`declare` → `upload`), поэтому здесь нет хуков создания. Изменения приходят
 * по SSE-событию `artifact.created` (см. `api/events.ts`), поэтому интервал опроса не нужен.
 *
 * Запросы идут по `deviceId` — это `devices.device_id` (не UUID), как в контрактах AR1/AR2.
 */

/** Артефакты устройства (снимки экрана, выгруженные файлы). */
export const useDeviceArtifacts = (deviceId?: string) => {
  return useQuery({
    queryKey: ['artifacts', deviceId],
    queryFn: async () => {
      const { data } = await apiClient.get<DeviceArtifact[]>(
        `/api/devices/${encodeURIComponent(deviceId as string)}/artifacts`,
      );
      return data;
    },
    enabled: Boolean(deviceId),
  });
};

/** Снимки каталогов устройства (ответы на команду `LIST_FILES`). */
export const useDeviceFileListings = (deviceId?: string) => {
  return useQuery({
    queryKey: ['file-listings', deviceId],
    queryFn: async () => {
      const { data } = await apiClient.get<DeviceFileListing[]>(
        `/api/devices/${encodeURIComponent(deviceId as string)}/file-listings`,
      );
      return data;
    },
    enabled: Boolean(deviceId),
  });
};

/**
 * Удаление артефакта.
 *
 * Инвалидируется и ключ артефактов, и журнал аудита: удаление снимка экрана пишется
 * в аудит (`DELETE`/`ARTIFACT`), и это должно быть видно сразу.
 */
export const useDeleteArtifact = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (artifactId: number) => {
      await apiClient.delete(`/api/artifacts/${artifactId}`);
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['artifacts'] });
      void queryClient.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

/**
 * Скачивание содержимого артефакта.
 *
 * Ответ отдаётся стримом с `Content-Disposition: attachment`, поэтому берём его как blob
 * и сохраняем файл в браузере (тот же приём, что в отчётах). Имя берём из заголовка
 * сервера — оно читаемое (вид артефакта + устройство + время, см. `ArtifactFilenamePolicy`).
 * Разбор заголовка — в `filenameFromDisposition`: там учтено, что Spring шлёт и
 * `filename="=?UTF-8?Q?…?="`, и `filename*=UTF-8''…` (нужен второй).
 */
export const useDownloadArtifact = () => {
  return useMutation({
    mutationFn: async (artifact: DeviceArtifact) => {
      const res = await apiClient.get<Blob>(`/api/artifacts/${artifact.id}/content`, {
        responseType: 'blob',
      });

      const filename =
        filenameFromDisposition(res.headers['content-disposition'] as string | undefined) ||
        artifact.originalName?.trim() ||
        `artifact-${artifact.id}`;

      const blob = new Blob([res.data], {
        type: artifact.mime || 'application/octet-stream',
      });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = filename;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      return filename;
    },
  });
};

/**
 * Настройки артефактов (раздел «Настройки»).
 *
 * Секретных параметров здесь нет: каталог хранения задаётся окружением сервера и наружу
 * не отдаётся — панель видит только срок хранения и лимит размера.
 */
export const useArtifactSettings = () => {
  return useQuery({
    queryKey: ['app-settings', 'artifacts'],
    queryFn: async () => {
      const { data } = await apiClient.get<ArtifactSettings>('/api/settings/artifacts');
      return data;
    },
    staleTime: Infinity,
  });
};

/** Изменение настроек артефактов — только ADMIN (ограничение на сервере). */
export const useUpdateArtifactSettings = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (settings: ArtifactSettings) => {
      const { data } = await apiClient.put<ArtifactSettings>('/api/settings/artifacts', settings);
      return data;
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['app-settings', 'artifacts'] });
    },
  });
};
