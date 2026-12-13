import { Monitor, Moon, Sun, type LucideIcon } from 'lucide-react';
import { useTheme, type ThemePreference } from '../theme/theme';

interface ThemeOption {
  value: ThemePreference;
  label: string;
  Icon: LucideIcon;
}

const OPTIONS: readonly ThemeOption[] = [
  { value: 'system', label: 'Как в системе', Icon: Monitor },
  { value: 'light', label: 'Светлая тема', Icon: Sun },
  { value: 'dark', label: 'Тёмная тема', Icon: Moon },
];

/** Компактный переключатель темы (система / светлая / тёмная) для шапки панели. */
export function ThemeToggle() {
  const { preference, setPreference } = useTheme();

  return (
    <div
      role="group"
      aria-label="Тема оформления"
      className="flex items-center rounded-lg border border-border bg-gray-50 p-0.5"
    >
      {OPTIONS.map(({ value, label, Icon }) => {
        const active = preference === value;
        return (
          <button
            key={value}
            type="button"
            onClick={() => setPreference(value)}
            aria-pressed={active}
            aria-label={label}
            title={label}
            className={`touch-target rounded-md p-1.5 transition-colors ${
              active ? 'bg-surface text-accent shadow-sm' : 'text-gray-500 hover:text-gray-700'
            }`}
          >
            <Icon className="w-4 h-4" />
          </button>
        );
      })}
    </div>
  );
}
