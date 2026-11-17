import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { AdminPushRequest, PushHistoryItem } from '../types';

export interface PushHistoryQuery {
  page?: number;
  size?: number;
  deviceId?: string;
  pushType?: string;
  payload?: string;
  status?: string;
  dateFrom?: string;   // yyyy-MM-dd
  dateTo?: string;     // yyyy-MM-dd
}

export interface PushHistoryPage {
  content: PushHistoryItem[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export const usePushHistory = (
  query: PushHistoryQuery,
  options?: { enabled?: boolean }
) =>
  useQuery({
    queryKey: ['push-history', query],
    queryFn: async () => {
      const { data } = await apiClient.get<PushHistoryPage>('/api/admin/push/history', {
        params: query,
      });
      return data;
    },
    refetchInterval: 5 * 60_000,      // страховка; основное обновление — SSE (push.created)
    refetchIntervalInBackground: false,
    enabled: options?.enabled ?? true,
  });

export const useSendPush = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (req: AdminPushRequest) => {
      const { data } = await apiClient.post<{ sent: number }>('/api/admin/push/send', req);
      return data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['push-history'] }),
  });
};
