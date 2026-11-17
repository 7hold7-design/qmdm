import { useMutation } from '@tanstack/react-query';
import { apiClient } from './client';
import type { ReportKind } from '../types';

export interface ReportParams {
  from?: string;
  to?: string;
  deviceNumber?: string;
}

/**
 * Скачивание CSV-отчёта.
 *
 * <p>Файл отдаётся сервером с BOM и разделителем {@code ;} — открывается в Excel.
 * Имя файла берём из Content-Disposition (fallback — по типу отчёта).
 */
export const useDownloadReport = () => {
  return useMutation({
    mutationFn: async ({ kind, params }: { kind: ReportKind; params?: ReportParams }) => {
      const qs = new URLSearchParams();
      if (params?.from) qs.set('from', params.from);
      if (params?.to) qs.set('to', params.to);
      if (params?.deviceNumber) qs.set('deviceNumber', params.deviceNumber);
      const suffix = qs.toString() ? `?${qs.toString()}` : '';

      const res = await apiClient.get<Blob>(`/api/reports/${kind}${suffix}`, {
        responseType: 'blob',
      });

      const disposition = res.headers['content-disposition'] as string | undefined;
      let filename = `${kind}.csv`;
      const match = disposition?.match(/filename=([^;]+)/i);
      if (match) filename = match[1].trim().replace(/^"|"$/g, '');

      const blob = new Blob([res.data], { type: 'text/csv;charset=utf-8' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = filename;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      return filename;
    },
  });
};
