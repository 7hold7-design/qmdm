import { createContext, useContext } from 'react';

/** Пользовательский выбор темы: следовать системе либо зафиксировать светлую/тёмную. */
export type ThemePreference = 'system' | 'light' | 'dark';

/** Фактически применяемая схема (с учётом системной, когда выбран «system»). */
export type ResolvedTheme = 'light' | 'dark';

export interface ThemeContextType {
  /** Что выбрал пользователь (хранится в localStorage; «system» — записи нет). */
  preference: ThemePreference;
  /** Что реально показано сейчас (учитывает системную тему). */
  resolved: ResolvedTheme;
  setPreference: (value: ThemePreference) => void;
  /** Переключить на противоположную от текущей; при совпадении с системной — вернуться к «system». */
  toggle: () => void;
}

/**
 * Контекст темы и хук доступа вынесены в отдельный модуль (без JSX) — требование
 * react-refresh (`only-export-components`): файл провайдера экспортирует только компонент.
 */
export const ThemeContext = createContext<ThemeContextType | undefined>(undefined);

export const useTheme = (): ThemeContextType => {
  const context = useContext(ThemeContext);
  if (!context) {
    throw new Error('useTheme must be used within a ThemeProvider');
  }
  return context;
};
