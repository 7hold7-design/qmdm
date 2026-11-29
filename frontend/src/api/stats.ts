import { useQuery } from '@tanstack/react-query'
import { apiClient } from './client'
import type { DashboardStats, TimeseriesRange, TimeseriesResponse } from '../types'

export const useDashboardStats = () => {
  return useQuery({
    queryKey: ['stats'],
    queryFn: async () => {
      const { data } = await apiClient.get<DashboardStats>('/api/stats/dashboard')
      return data
    },
    refetchInterval: 5 * 60_000,      // страховка; основное обновление — SSE (device.updated)
    refetchIntervalInBackground: false,
    retry: 2,
  })
}

/**
 * Аналитика таймсерий устройств (G13).
 *
 * Кэш отдельный на диапазон (`['timeseries', range]`) — переключение периода не сбрасывает
 * уже загруженные ряды. Обновление — по SSE-инвалидации (`device.updated`, `command.status`),
 * а `refetchInterval` здесь лишь страховка для тихих контуров. По `log.created` инвалидации
 * намеренно нет: логи идут постоянно и дали бы «шторм» перезапросов.
 */
export const useTimeseries = (range: TimeseriesRange) => {
  return useQuery({
    queryKey: ['timeseries', range],
    queryFn: async () => {
      const { data } = await apiClient.get<TimeseriesResponse>('/api/stats/timeseries', {
        params: { range },
      })
      return data
    },
    refetchInterval: 5 * 60_000,
    refetchIntervalInBackground: false,
    retry: 2,
  })
}
