import { useQuery } from '@tanstack/react-query';
import { apiClient } from './client';
import type { AuditLogEntry, AuditLogFilter } from '../types';
import type { PageResponse } from './locations';

/** Журнал аудита действий администратора (только ADMIN). */
export const useAuditLog = (filter: AuditLogFilter) => {
  return useQuery({
    queryKey: ['audit-log', filter],
    queryFn: async () => {
      const params = new URLSearchParams();
      Object.entries(filter).forEach(([k, v]) => {
        if (v !== undefined && v !== null && v !== '') params.append(k, String(v));
      });
      const { data } = await apiClient.get<PageResponse<AuditLogEntry>>(
        `/api/audit?${params.toString()}`
      );
      return data;
    },
    refetchInterval: 5 * 60_000,      // страховка; основное обновление — SSE (audit.created)
    refetchIntervalInBackground: false,
  });
};
