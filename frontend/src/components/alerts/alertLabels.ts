/**
 * Подписи и цвета для журнала оповещений (B2).
 *
 * Вынесены из страницы отдельным модулем: файл страницы должен экспортировать
 * только компонент (`react-refresh/only-export-components`).
 */

/** Тип события → человекочитаемая подпись. */
export const TYPE_LABELS: Record<string, string> = {
  GEOFENCE_ENTER: 'Вход в зону',
  GEOFENCE_EXIT: 'Выход из зоны',
  APP_SETTING_CHANGED: 'Изменение настройки приложения',
};

/** Важность → подпись. */
export const SEVERITY_LABELS: Record<string, string> = {
  INFO: 'Информация',
  WARNING: 'Предупреждение',
  CRITICAL: 'Критично',
};

/** Важность → классы бейджа (как в журнале аудита). */
export const SEVERITY_CLS: Record<string, string> = {
  INFO: 'bg-blue-50 dark:bg-blue-500/10 text-blue-700 dark:text-blue-300 ring-blue-600/20',
  WARNING: 'bg-amber-50 dark:bg-amber-500/10 text-amber-800 dark:text-amber-300 ring-amber-600/20',
  CRITICAL: 'bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-red-600/20',
};

/** Фильтр «подтверждено»: значение селектора → булево или «без фильтра». */
export const ACK_OPTIONS: { value: string; label: string }[] = [
  { value: '', label: 'Все' },
  { value: 'false', label: 'Неподтверждённые' },
  { value: 'true', label: 'Подтверждённые' },
];

/** Строка селектора «подтверждено» → значение фильтра. */
export const parseAck = (raw: string): boolean | undefined =>
  raw === 'true' ? true : raw === 'false' ? false : undefined;
