import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from './client'
import type { LostMode, LostModeRequest } from '../types'

/**
 * Режим «Потеряно» (анти-кража, миграция V66) — per-device состояние.
 *
 * При активации устройство блокируется, показывает контакты для возврата и форсирует слежение
 * (частые фиксы геолокации). Активация/снятие — опасные операции (`ROLE_ADMIN`), поэтому сервер
 * пишет аудит. Запросы идут по `deviceId` (`devices.device_id`, не UUID).
 */

const invalidate = (qc: ReturnType<typeof useQueryClient>, deviceId: string): void => {
  void qc.invalidateQueries({ queryKey: ['devices'] });
  void qc.invalidateQueries({ queryKey: ['devices', deviceId] });
  void qc.invalidateQueries({ queryKey: ['lost-mode', deviceId] });
  void qc.invalidateQueries({ queryKey: ['audit'] });
};

/** Текущее состояние режима «Потеряно» устройства. */
export const useLostMode = (deviceId: string, enabled = true) =>
  useQuery({
    queryKey: ['lost-mode', deviceId],
    queryFn: async () => {
      const { data } = await apiClient.get<LostMode>(
        `/api/devices/${encodeURIComponent(deviceId)}/lost-mode`,
      );
      return data;
    },
    enabled: enabled && Boolean(deviceId),
  });

/** Включить режим «Потеряно» (опасно: блокировка + слежение; только ADMIN). */
export const useActivateLostMode = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ deviceId, body }: { deviceId: string; body: LostModeRequest }) => {
      const { data } = await apiClient.post<LostMode>(
        `/api/devices/${encodeURIComponent(deviceId)}/lost-mode`,
        body,
      );
      return data;
    },
    onSuccess: (_d, variables) => invalidate(qc, variables.deviceId),
  });
};

/** Снять режим «Потеряно» (идемпотентно; только ADMIN). */
export const useDeactivateLostMode = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (deviceId: string) => {
      const { data } = await apiClient.delete<LostMode>(
        `/api/devices/${encodeURIComponent(deviceId)}/lost-mode`,
      );
      return data;
    },
    onSuccess: (_d, deviceId) => invalidate(qc, deviceId),
  });
};
