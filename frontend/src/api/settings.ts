import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useMemo } from 'react';
import { apiClient } from './client';
import { FALLBACK_MAP_CONFIG, type MapConfig } from '../config/map';
import type { MapSettings } from '../types';

/**
 * Настройки карты геолокации (раздел «Настройки»).
 *
 * Чтение доступно всем ролям (`GET /api/settings/map`) — карта показывается в карточке
 * устройства; запись — только ADMIN (`PUT /api/settings/map`). Значения хранятся в БД,
 * поэтому смена источника тайлов применяется без пересборки frontend.
 *
 * Кэш держится долго (`staleTime: Infinity`): настройка меняется вручную и редко,
 * а от неё зависят все карты панели.
 */
export const useMapSettings = () => {
  return useQuery({
    queryKey: ['app-settings', 'map'],
    queryFn: async () => {
      const { data } = await apiClient.get<MapSettings>('/api/settings/map');
      return data;
    },
    staleTime: Infinity,
    refetchIntervalInBackground: false,
  });
};

/** Сохранение настроек карты (только ADMIN — ограничение задано на сервере). */
export const useUpdateMapSettings = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: MapSettings) => {
      const { data } = await apiClient.put<MapSettings>('/api/settings/map', payload);
      return data;
    },
    onSuccess: (saved) => {
      // Обновляем кэш сохранённым значением, чтобы карты панели перерисовались сразу.
      qc.setQueryData(['app-settings', 'map'], saved);
    },
  });
};

/**
 * Конфигурация карты для панели: настройка с сервера + резервный дефолт.
 *
 * Возвращает дискриминированное объединение (`RASTER` — растровые тайлы,
 * `VECTOR` — стиль MapLibre). Пока запрос не завершён (или сервер недоступен),
 * используется {@link FALLBACK_MAP_CONFIG} — карта не «моргает» пустым слоем.
 *
 * Векторный режим считается пригодным только при непустом `styleUrl`: иначе
 * (настройка сохранена частично) отдаём растровый дефолт — карта остаётся рабочей.
 */
export const useMapConfig = (): MapConfig => {
  const { data } = useMapSettings();
  return useMemo<MapConfig>(() => {
    const styleUrl = data?.styleUrl?.trim();
    if (data?.kind === 'VECTOR' && styleUrl) {
      return { kind: 'VECTOR', styleUrl };
    }
    return {
      kind: 'RASTER',
      tilesUrl: data?.tilesUrl?.trim() || FALLBACK_MAP_CONFIG.tilesUrl,
      maxNativeZoom: data?.maxNativeZoom ?? FALLBACK_MAP_CONFIG.maxNativeZoom,
      attribution: data?.attribution?.trim() || FALLBACK_MAP_CONFIG.attribution,
    };
  }, [data]);
};
