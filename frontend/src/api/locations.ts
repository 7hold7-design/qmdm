import { useQuery } from '@tanstack/react-query';
import { apiClient } from './client';
import type { DeviceLocation, TrackSelection } from '../types';
import { resolveTrackRange } from '../utils/track';

/** Тип ответа Page<T> бэкенда (Spring Data). */
export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

/** История точек геолокации устройства (новейшие первыми). */
export const useDeviceLocations = (deviceId?: string, page = 0, size = 100) => {
  return useQuery({
    queryKey: ['device-locations', deviceId, page, size],
    queryFn: async () => {
      const { data } = await apiClient.get<PageResponse<DeviceLocation>>(
        `/api/devices/${deviceId}/locations?page=${page}&size=${size}`
      );
      return data;
    },
    enabled: !!deviceId,
    refetchInterval: 60_000,          // страховка; основное обновление — SSE (location.created)
    refetchIntervalInBackground: false,
  });
};

/** Последняя известная точка устройства (null при отсутствии данных — 204). */
export const useLatestLocation = (deviceId?: string) => {
  return useQuery({
    queryKey: ['device-locations', 'latest', deviceId],
    queryFn: async () => {
      const res = await apiClient.get<DeviceLocation | ''>(
        `/api/devices/${deviceId}/locations/latest`
      );
      // 204 No Content → пустая строка в data; нормализуем в null.
      return res.data ? (res.data as DeviceLocation) : null;
    },
    enabled: !!deviceId,
    refetchInterval: 60_000,          // страховка; основное обновление — SSE (location.created)
    refetchIntervalInBackground: false,
  });
};

/**
 * Трек устройства за период (точки по возрастанию `ts`) — для карты панели.
 * Соответствует `GET /api/devices/{deviceId}/locations/track` (контракт D16).
 *
 * Принимает **выбор периода**, а не готовые метки времени: абсолютные границы
 * вычисляются внутри `queryFn` (вне рендера), поэтому компоненты остаются чистыми
 * (`react-hooks/purity`) и окно «последние N часов» всегда актуально.
 */
export const useDeviceTrack = (
  deviceId?: string,
  selection?: TrackSelection,
  maxPoints = 1000
) => {
  return useQuery({
    // Для пресета ключ кэша — ширина окна (не метки времени), чтобы не создавать
    // новую запись кэша на каждый миллисекундный сдвиг `now`.
    queryKey: ['device-locations', 'track', deviceId, selection, maxPoints],
    queryFn: async () => {
      if (!deviceId || !selection) return [];
      const range = resolveTrackRange(selection, Date.now());
      const { data } = await apiClient.get<DeviceLocation[]>(
        `/api/devices/${deviceId}/locations/track`,
        {
          params: {
            from: new Date(range.from).toISOString(),
            to: new Date(range.to).toISOString(),
            maxPoints,
          },
        }
      );
      return data;
    },
    enabled: !!deviceId && !!selection,
    refetchInterval: 60_000,          // страховка; основное обновление — SSE (location.created)
    refetchIntervalInBackground: false,
  });
};
