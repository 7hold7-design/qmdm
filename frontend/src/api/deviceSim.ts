import { useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from './client'
import type { Device } from '../types'

/**
 * Привязка устройства к ICCID — per-device SIM-блокировка (контракт D19, миграция V55).
 *
 * Устройство работает только с «своей» SIM: при несовпадении текущего ICCID(slot 0/1) с
 * привязанным значением клиент блокирует экран. Совпадение — «равно или начинается с»
 * (полный ICCID либо префикс), несколько значений — через запятую. Пустое значение =
 * политика выключена.
 *
 * Запросы идут по `deviceId` (`devices.device_id`, не UUID) — как в остальных эндпоинтах
 * устройства. После мутации инвалидируются карточка, список и журнал аудита: привязка может
 * заблокировать устройство, поэтому факт изменения должен быть виден сразу.
 */

const invalidate = (qc: ReturnType<typeof useQueryClient>, deviceId: string): void => {
  void qc.invalidateQueries({ queryKey: ['devices'] });
  void qc.invalidateQueries({ queryKey: ['devices', deviceId] });
  void qc.invalidateQueries({ queryKey: ['audit'] });
};

/** Привязать к ICCID, который устройство сейчас сообщает (безопасный путь по умолчанию). */
export const useBindSimToReported = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (deviceId: string) => {
      const { data } = await apiClient.post<Device>(
        `/api/devices/${encodeURIComponent(deviceId)}/sim-binding`,
      );
      return data;
    },
    onSuccess: (_d, deviceId) => invalidate(qc, deviceId),
  });
};

/** Привязать к указанному ICCID/префиксу (ручной ввод). */
export const useBindSim = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ deviceId, iccid }: { deviceId: string; iccid: string }) => {
      const { data } = await apiClient.put<Device>(
        `/api/devices/${encodeURIComponent(deviceId)}/sim-binding`,
        { iccid },
      );
      return data;
    },
    onSuccess: (_d, variables) => invalidate(qc, variables.deviceId),
  });
};

/** Снять привязку (SIM-блокировка выключается). */
export const useUnbindSim = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (deviceId: string) => {
      const { data } = await apiClient.delete<Device>(
        `/api/devices/${encodeURIComponent(deviceId)}/sim-binding`,
      );
      return data;
    },
    onSuccess: (_d, deviceId) => invalidate(qc, deviceId),
  });
};
