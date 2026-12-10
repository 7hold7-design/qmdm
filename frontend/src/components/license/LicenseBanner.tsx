import { AlertTriangle, ShieldAlert } from 'lucide-react';
import { useLicenseStatus } from '../../api/license';
import type { LicenseStatus } from '../../types';

/**
 * Компактный индикатор состояния лицензии (QMDM, офлайн-модель) для шапки панели.
 *
 * Показывается прямо в верхней панели (на месте прежнего поля поиска), когда лицензия
 * истекает/истекла/недействительна или превышен лимит абонентов; длинный текст обрезается,
 * полный доступен в подсказке (`title`). Это **индикатор**, а не защита: реальное ограничение
 * выполняет сервер (`LicenseGuard`), плашка лишь объясняет, почему часть действий недоступна.
 */
function bannerText(s: LicenseStatus): string | null {
  if (s.blocking) {
    return 'Лицензия недействительна или истекла — управление заблокировано. '
      + 'Доступны только просмотр и сброс устройств к заводским настройкам.';
  }
  if (s.state === 'GRACE') {
    return 'Срок лицензии истёк — действует льготный период. Продлите лицензию.';
  }
  if (s.state === 'EXPIRING') {
    return s.daysLeft != null
      ? `Лицензия истекает через ${s.daysLeft} дн.`
      : 'Лицензия скоро истекает.';
  }
  if (s.overLimit) {
    return `Превышен лимит лицензии: ${s.used} из ${s.limit ?? '—'} устройств. Новые устройства не добавляются.`;
  }
  return null;
}

export default function LicenseBanner() {
  const { data } = useLicenseStatus();
  if (!data) {
    return null;
  }
  const text = bannerText(data);
  if (!text) {
    return null;
  }
  const critical = data.blocking;
  const cls = critical
    ? 'border-red-200 dark:border-red-500/30 bg-red-50 dark:bg-red-500/10 text-red-800 dark:text-red-300'
    : 'border-amber-200 dark:border-amber-500/30 bg-amber-50 dark:bg-amber-500/10 text-amber-800 dark:text-amber-300';
  return (
    <div
      role={critical ? 'alert' : 'status'}
      title={text}
      className={`inline-flex max-w-full min-w-0 items-center gap-2 rounded-lg border px-3 py-1.5 text-xs font-medium ${cls}`}
    >
      {critical
        ? <ShieldAlert className="h-4 w-4 shrink-0" aria-hidden />
        : <AlertTriangle className="h-4 w-4 shrink-0" aria-hidden />}
      <span className="truncate">{text}</span>
    </div>
  );
}
