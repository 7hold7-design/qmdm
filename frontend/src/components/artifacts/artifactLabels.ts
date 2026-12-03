/**
 * Вспомогательные функции и подписи раздела «Удалённая поддержка» (B3.4).
 *
 * Вынесены из компонентов отдельным модулем: файлы компонентов должны экспортировать
 * только компонент (`react-refresh/only-export-components`) — как `geofence/formStyles.ts`.
 */

/** Подписи типов артефактов (синхронно с Java `DeviceArtifact.KIND_*`). */
export const ARTIFACT_KIND_LABEL: Record<string, string> = {
  SCREENSHOT: 'Снимок экрана',
  PULLED_FILE: 'Файл с устройства',
};

/**
 * Каталоги, из которых сервер разрешает выгрузку файлов.
 *
 * Это **подсказка для администратора**, а не проверка: реальный белый список живёт на
 * сервере (`RemoteSupportService.ALLOWED_PATH_PREFIXES`) и оттуда его не обойти. Здесь
 * значения продублированы, чтобы пользователь не отправлял заведомо отклоняемый запрос.
 */
export const ALLOWED_PATH_PREFIXES: readonly string[] = [
  '/sdcard/',
  '/storage/emulated/0/',
  '/storage/self/primary/',
  '/mnt/sdcard/',
  '/data/local/tmp/',
];

/** Минимальная версия Android для тихого снимка экрана. */
export const MIN_API_LEVEL_FOR_SCREENSHOT = 30;

/** Вид и текст статуса артефакта (те же классы, что у статусов команд). */
export function artifactStatusInfo(status: string): { text: string; cls: string } {
  switch (status) {
    case 'READY':
      return { text: 'Готов', cls: 'bg-green-50 dark:bg-green-500/10 text-green-700 dark:text-green-300 ring-1 ring-inset ring-green-600/20' };
    case 'FAILED':
      return { text: 'Ошибка', cls: 'bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-1 ring-inset ring-red-600/20' };
    case 'PENDING':
      return { text: 'Ожидает устройство', cls: 'bg-yellow-50 dark:bg-yellow-500/10 text-yellow-700 dark:text-yellow-300 ring-1 ring-inset ring-yellow-600/20' };
    default:
      return { text: status, cls: 'bg-gray-50 text-gray-700 ring-1 ring-inset ring-gray-600/20' };
  }
}

/** Человекочитаемый размер. `null` — размер неизвестен (устройство не сообщило). */
export function formatBytes(bytes?: number | null): string {
  if (bytes === null || bytes === undefined || !Number.isFinite(bytes) || bytes < 0) return '—';
  if (bytes < 1024) return `${bytes} Б`;
  const units = ['КБ', 'МБ', 'ГБ'];
  let value = bytes / 1024;
  let unitIndex = 0;
  while (value >= 1024 && unitIndex < units.length - 1) {
    value /= 1024;
    unitIndex += 1;
  }
  return `${value.toFixed(value >= 10 ? 0 : 1)} ${units[unitIndex]}`;
}

/** Короткая форма SHA-256: полный хеш в таблице не помещается и не читается глазами. */
export function shortHash(hash?: string | null): string {
  if (!hash) return '—';
  return hash.length > 12 ? `${hash.slice(0, 12)}…` : hash;
}

/** Путь в белом списке сервера (подсказка уровня UI, окончательное решение — на сервере). */
export function looksLikeAllowedPath(path: string): boolean {
  const value = path.trim();
  if (!value.startsWith('/') || value.includes('..')) return false;
  const normalized = value.endsWith('/') ? value : `${value}/`;
  return ALLOWED_PATH_PREFIXES.some((prefix) => normalized.startsWith(prefix));
}
