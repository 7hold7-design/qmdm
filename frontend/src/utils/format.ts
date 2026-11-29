import { parseServerDate } from './date';

export const formatDate = (date: string | Date): string => {
  // Строки от сервера — «стенное» время без зоны: разбираем через `parseServerDate`,
  // иначе `new Date('2026-11-20T19:25:23')` на части движков трактует значение по-разному
  // для дат с временем и без (`parseServerDate` делает это единообразно).
  const d = typeof date === 'string' ? parseServerDate(date) : date;
  if (!d) return '—';
  return d.toLocaleString('ru-RU', {
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit'
  })
}

export const formatRelativeTime = (date: string | Date): string => {
  const now = new Date()
  const past = typeof date === 'string' ? parseServerDate(date) : date
  if (!past) return '—'
  const diffMs = now.getTime() - past.getTime()
  const diffMins = Math.floor(diffMs / 60000)
  const diffHours = Math.floor(diffMs / 3600000)
  const diffDays = Math.floor(diffMs / 86400000)

  if (diffMins < 1) return 'только что'
  if (diffMins < 60) return `${diffMins} мин. назад`
  if (diffHours < 24) return `${diffHours} ч. назад`
  return `${diffDays} дн. назад`
}

export const formatNumber = (num: number): string => {
  return new Intl.NumberFormat('ru-RU').format(num)
}

export const formatPercent = (value: number, total: number): string => {
  if (total === 0) return '0%'
  return `${Math.round((value / total) * 100)}%`
}
