import { useQuery } from '@tanstack/react-query'
import { apiClient } from './client'
import type { DashboardStats } from '../types'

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
