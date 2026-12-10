import { useQuery } from '@tanstack/react-query'
import { apiClient } from './client'
import type { DashboardStats, ServersStatus, TimeseriesRange, TimeseriesResponse } from '../types'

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

/**
 * Состояние серверов контура (аддендум к статистике): хост CPU/RAM/диск, JVM, зависимости.
 *
 * Период 30 c — «железо» меняется не мгновенно, а «шторм» опросов не нужен. Источник — локальные
 * метрики backend (без Prometheus). Секретов в ответе нет (числа и статусы).
 */
export const useServersStatus = () => {
  return useQuery({
    queryKey: ['servers-status'],
    queryFn: async () => {
      const { data } = await apiClient.get<ServersStatus>('/api/stats/servers')
      return data
    },
    refetchInterval: 30_000,
    refetchIntervalInBackground: false,
    retry: 1,
  })
}
