import { useQuery } from '@tanstack/react-query';
import { apiClient } from './client';
import type { DeviceLocation, SnappedTrack, TrackProfile, TrackSelection } from '../types';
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

/**
 * Трек с привязкой к дорогам (map matching) — `GET …/locations/track/snapped`.
 *
 * <p><b>Запрашивается только когда привязка включена пользователем</b> (`enabled`): это
 * внешний движок (OSRM) и «представление», а не данные. По умолчанию панель показывает
 * исходный трек; привязка — по явному действию, и её результат честно подписан
 * (`source`/`confidence`/`reason`).
 *
 * <p>Ответ может быть `source = 'RAW'` (движок выключен/недоступен/дорога не найдена) —
 * это не ошибка запроса, поэтому хук не «падает»: панель нарисует исходный трек.
 * Абсолютные границы периода вычисляются в `queryFn` (вне рендера) — компоненты остаются
 * чистыми (`react-hooks/purity`).
 */
export const useSnappedTrack = (
  deviceId?: string,
  selection?: TrackSelection,
  profile: TrackProfile = 'driving',
  enabled = false,
) => {
  return useQuery({
    queryKey: ['device-locations', 'track-snapped', deviceId, selection, profile],
    queryFn: async () => {
      if (!deviceId || !selection) return null;
      const range = resolveTrackRange(selection, Date.now());
      const { data } = await apiClient.get<SnappedTrack>(
        `/api/devices/${deviceId}/locations/track/snapped`,
        {
          params: {
            from: new Date(range.from).toISOString(),
            to: new Date(range.to).toISOString(),
            profile,
          },
        }
      );
      return data;
    },
    enabled: enabled && !!deviceId && !!selection,
    // Привязка — дорогая операция: не перезапрашиваем чаще, чем раз в 5 минут
    // (на сервере тот же TTL кэша).
    staleTime: 5 * 60_000,
    refetchInterval: enabled ? 5 * 60_000 : false,
    refetchIntervalInBackground: false,
  });
};
