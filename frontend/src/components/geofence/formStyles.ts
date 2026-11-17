/**
 * Общие классы полей для форм геозон и настроек оповещений (B2).
 *
 * Вынесены в отдельный модуль: файлы компонентов должны экспортировать только
 * компонент (`react-refresh/only-export-components`), как `components/users/roles.ts`.
 */

/** Поле ввода/селект формы. */
export const FIELD_CLS =
  'w-full px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 ' +
  'focus:ring-primary-500/20 focus:border-primary-500 text-sm';

/** Подпись поля. */
export const LABEL_CLS = 'block text-sm font-medium text-gray-700 mb-1';

/** Чекбокс (единый вид для флагов каналов и «зона включена»). */
export const CHECKBOX_CLS = 'rounded border-gray-300 text-primary-600 focus:ring-primary-500';

/** Подсказка под полем. */
export const HINT_CLS = 'mt-1 text-xs text-gray-400';
