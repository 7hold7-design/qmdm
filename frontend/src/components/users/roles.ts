/**
 * Справочник ролей панели для UI.
 *
 * Вынесен из страницы в отдельный модуль: страница `pages/admin/Users.tsx`
 * должна экспортировать только компонент (`react-refresh/only-export-components`).
 *
 * Значения — точные имена ролей из БД (`roles.name`, префикс `ROLE_`).
 */

export interface RoleOption {
  value: string;
  label: string;
}

/** Варианты для выбора роли. */
export const ROLE_OPTIONS: RoleOption[] = [
  { value: 'ROLE_ADMIN', label: 'Администратор (полный доступ)' },
  { value: 'ROLE_OPERATOR', label: 'Оператор (управление устройствами)' },
  { value: 'ROLE_VIEWER', label: 'Наблюдатель (только просмотр)' },
];

/** Короткие подписи для таблицы. */
export const ROLE_LABELS: Record<string, string> = {
  ROLE_ADMIN: 'Администратор',
  ROLE_OPERATOR: 'Оператор',
  ROLE_VIEWER: 'Наблюдатель',
};

/** Цветовые классы бейджей ролей (как в журнале аудита). */
export const ROLE_CLS: Record<string, string> = {
  ROLE_ADMIN: 'bg-red-50 dark:bg-red-500/10 text-red-700 dark:text-red-300 ring-red-600/20',
  ROLE_OPERATOR: 'bg-blue-50 dark:bg-blue-500/10 text-blue-700 dark:text-blue-300 ring-blue-600/20',
  ROLE_VIEWER: 'bg-gray-100 text-gray-700 ring-gray-600/20',
};

/** Минимальная длина пароля — соответствует `@Size(min = 8)` на сервере. */
export const MIN_PASSWORD_LENGTH = 8;

/** Общие классы полей ввода для форм пользователя. */
export const USER_FIELD_CLS =
  'w-full px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-500';

/** Класс чекбокса (единый вид для ролей и флага «активна»). */
export const USER_CHECKBOX_CLS =
  'rounded border-gray-300 text-primary-600 focus:ring-primary-500';
