import type { LucideIcon } from 'lucide-react';
import { CheckCircle, AlertCircle, PauseCircle, XCircle } from 'lucide-react';
import { parseServerDate } from './date';

export const ONLINE_THRESHOLD_MS = 5 * 60 * 1000; // 5 минут

export const statusConfig: Record<
  string,
  { icon: LucideIcon; color: string; bg: string; label: string }
> = {
  ACTIVE:    { icon: CheckCircle,  color: 'text-green-500 dark:text-green-400',  bg: 'bg-green-100 dark:bg-green-500/15',  label: 'Активно' },
  PENDING:   { icon: AlertCircle,  color: 'text-yellow-500 dark:text-yellow-400', bg: 'bg-yellow-100 dark:bg-yellow-500/15', label: 'Ожидает' },
  SUSPENDED: { icon: PauseCircle,  color: 'text-orange-500 dark:text-orange-400', bg: 'bg-orange-100 dark:bg-orange-500/15', label: 'Приостановлено' },
  RETIRED:   { icon: XCircle,      color: 'text-gray-500',   bg: 'bg-gray-100',   label: 'Списано' },
  ONLINE:    { icon: CheckCircle,  color: 'text-green-700 dark:text-green-300',  bg: 'bg-green-100 dark:bg-green-500/15',  label: 'Онлайн' },
  OFFLINE:   { icon: XCircle,      color: 'text-gray-600',   bg: 'bg-gray-100',   label: 'Оффлайн' },
};

export function getEffectiveStatus(lastSeenIso?: string | null, status?: string) {
  // `parseServerDate` читает серверный `LocalDateTime` (без суффикса зоны) как локальное
  // время — вариант B: сервер работает в `TZ=Asia/Almaty` (см. `utils/date.ts`).
  const last = parseServerDate(lastSeenIso)?.getTime() ?? 0;
  const isFresh = last > 0 && Date.now() - last < ONLINE_THRESHOLD_MS;

  if (status === 'ACTIVE' && isFresh) {
    return { key: 'ONLINE', ...statusConfig.ONLINE };
  }
  if (status === 'ACTIVE' && !isFresh) {
    return { key: 'OFFLINE', ...statusConfig.OFFLINE };
  }
  const key = status || 'PENDING';
  return { key, ...(statusConfig[key] || statusConfig.PENDING) };
}
