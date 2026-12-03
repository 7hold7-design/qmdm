import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { ThemeContext, type ResolvedTheme, type ThemePreference } from './theme';

/** Ключ хранения выбора темы (совпадает с инлайн-скриптом в index.html — единый источник). */
const STORAGE_KEY = 'color-scheme';

function systemPrefersDark(): boolean {
  return window.matchMedia('(prefers-color-scheme: dark)').matches;
}

function readStored(): ThemePreference {
  try {
    const value = localStorage.getItem(STORAGE_KEY);
    return value === 'dark' || value === 'light' ? value : 'system';
  } catch {
    return 'system';
  }
}

/**
 * Провайдер темы. Модель — три состояния (гайд `dark-mode-toggle`):
 * «system» (записи нет → следуем ОС), «light»/«dark» (зафиксировано в localStorage).
 *
 * Тема отражается двумя способами: класс `.dark`/`.light` на `<html>` (для Tailwind `dark:`)
 * и `<meta name="color-scheme">` (нативные контролы/скроллбар). FOUC гасится инлайн-скриптом
 * в `index.html`, который применяет сохранённый выбор ДО первой отрисовки.
 */
export const ThemeProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [preference, setPreferenceState] = useState<ThemePreference>(readStored);
  const [systemDark, setSystemDark] = useState<boolean>(() => {
    try {
      return systemPrefersDark();
    } catch {
      return false;
    }
  });

  // Итоговая схема вычисляется в рендере — без setState в эффекте (правило react-hooks).
  const resolved = useMemo<ResolvedTheme>(
    () => (preference === 'system' ? (systemDark ? 'dark' : 'light') : preference),
    [preference, systemDark],
  );

  // Применение к DOM. Без setState — только класс и meta.
  useEffect(() => {
    const root = document.documentElement;
    root.classList.toggle('dark', resolved === 'dark');
    root.classList.toggle('light', resolved === 'light');
    const meta = document.querySelector('meta[name="color-scheme"]');
    if (meta) {
      // «system» оставляем как «light dark» (следование системе), явный выбор — фиксируем.
      meta.setAttribute('content', preference === 'system' ? 'light dark' : preference);
    }
  }, [resolved, preference]);

  // Реакция на смену системной темы (актуально при выборе «system»).
  useEffect(() => {
    const media = window.matchMedia('(prefers-color-scheme: dark)');
    const onChange = (event: MediaQueryListEvent) => setSystemDark(event.matches);
    media.addEventListener('change', onChange);
    return () => media.removeEventListener('change', onChange);
  }, []);

  // Синхронизация выбора между вкладками.
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === STORAGE_KEY) {
        setPreferenceState(
          event.newValue === 'dark' || event.newValue === 'light' ? event.newValue : 'system',
        );
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);

  const setPreference = useCallback((value: ThemePreference) => {
    setPreferenceState(value);
    try {
      if (value === 'system') localStorage.removeItem(STORAGE_KEY);
      else localStorage.setItem(STORAGE_KEY, value);
    } catch {
      /* localStorage недоступен — тема применится, но не запомнится */
    }
  }, []);

  const toggle = useCallback(() => {
    const target: ResolvedTheme = resolved === 'dark' ? 'light' : 'dark';
    // Совпало с системной — снимаем фиксацию (возврат к «system»), иначе фиксируем явно.
    setPreference(target === (systemDark ? 'dark' : 'light') ? 'system' : target);
  }, [resolved, systemDark, setPreference]);

  const value = useMemo(
    () => ({ preference, resolved, setPreference, toggle }),
    [preference, resolved, setPreference, toggle],
  );

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>;
};
