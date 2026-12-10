/**
 * Общие классы полей для форм геозон и настроек оповещений (B2).
 *
 * Вынесены в отдельный модуль: файлы компонентов должны экспортировать только
 * компонент (`react-refresh/only-export-components`), как `components/users/roles.ts`.
 */

/** Поле ввода/селект формы. */
export const FIELD_CLS =
  'w-full px-3 py-2 border border-border rounded-lg focus:outline-none focus:ring-2 ' +
  'focus:ring-indigo-500/20 focus:border-indigo-500 text-sm';

/** Подпись поля. */
export const LABEL_CLS = 'block text-sm font-medium text-gray-700 mb-1';

/** Чекбокс (единый вид для флагов каналов и «зона включена»). */
export const CHECKBOX_CLS = 'rounded border-border-strong text-primary-600 focus:ring-indigo-500';

/** Подсказка под полем. */
export const HINT_CLS = 'mt-1 text-xs text-gray-400';
