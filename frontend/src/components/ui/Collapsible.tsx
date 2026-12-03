import { useState } from 'react';
import type { ReactNode, SyntheticEvent } from 'react';
import { ChevronRight } from 'lucide-react';
import type { LucideIcon } from 'lucide-react';

/**
 * Сворачиваемая панель/секция на нативном `<details>`/`<summary>` (гайд `accordion`).
 *
 * <p><b>Зачем нативный `<details>`.</b> Раскрытие/скрытие, фокус, управление с клавиатуры
 * (`Enter`/`Space`) и find-in-page браузер даёт бесплатно; JS-состояние и `aria-*` не нужны.
 * Эксклюзивные аккордеоны (`name` на `<details>`) гайд советует избегать, а Baseline они
 * получили только с 2024-09 — вне нашего `build.target`, поэтому не используем.
 *
 * <p><b>Правило безопасности (гайд, warning).</b> Внутрь `summary` нельзя класть заголовки
 * (`<h3>`) и интерактивные элементы: скринридеры объявляют `summary` как кнопку и «теряют»
 * заголовок, а вложенная кнопка внутри кнопки ломает поведение. Поэтому:
 * <ul>
 *   <li>если у панели есть кнопки (`actions`) — шапка рендерится <b>вне</b> `<details>`,
 *       а сворачивается только тело (`summary` = строка «Показать/Скрыть» + метрика);</li>
 *   <li>если кнопок нет — `<details>` охватывает панель целиком, а `summary` содержит
 *       <b>текст</b> заголовка (без `<h3>`) и метрику.</li>
 * </ul>
 *
 * <p><b>Сохранение состояния (`persistKey`).</b> Выбор пользователя переживает перезагрузку и
 * переходы между страницами (ключ — по панели, а не по устройству). Доступ к `localStorage`
 * обёрнут в try/catch: приватный режим/запрет хранилища не должны ломать интерфейс.
 */
export interface CollapsibleProps {
  /** Текст заголовка панели (рендерится как `span`, не как `<h3>` — см. правило выше). */
  title: string;
  /** Иконка слева от заголовка. */
  icon?: LucideIcon;
  /** Короткая метрика справа: «312 из 312 · снимок 03.12 15:02», «12 артефактов». */
  summary?: string;
  /** Кнопки действия: при наличии — шапка вне `summary`, сворачивается только тело. */
  actions?: ReactNode;
  /** Состояние по умолчанию, пока пользователь ничего не выбрал. */
  defaultOpen?: boolean;
  /** Ключ сохранения в `localStorage` (без префикса). */
  persistKey?: string;
  /** Встраивание внутрь существующей карточки: без своей рамки и отступов карточки. */
  embedded?: boolean;
  /** Классы раскладки (например, `mb-6`). */
  className?: string;
  children: ReactNode;
}

/** Префикс ключей раскрытия: `qmdm.ui.collapsed.<panel>`. */
const STORAGE_PREFIX = 'qmdm.ui.collapsed.';

/** Классы «карточки» панели (совпадают с остальными блоками страниц). */
const CARD_CLS = 'bg-surface rounded-xl shadow-sm border border-gray-100';

/** Скрывает нативный треугольник `summary` (стандарт + legacy WebKit-псевдоэлемент). */
const SUMMARY_RESET = 'list-none [&::-webkit-details-marker]:hidden cursor-pointer';

/** Читает сохранённое состояние; ошибка/отсутствие записи → `null` (действует `defaultOpen`). */
function readCollapsed(key: string | undefined): boolean | null {
  if (!key) return null;
  try {
    const raw = localStorage.getItem(STORAGE_PREFIX + key);
    if (raw === null) return null;
    return raw === '1';
  } catch {
    return null;
  }
}

/** Сохраняет выбор; при недоступном хранилище просто не запоминаем (панель работает). */
function writeCollapsed(key: string | undefined, collapsed: boolean): void {
  if (!key) return;
  try {
    localStorage.setItem(STORAGE_PREFIX + key, collapsed ? '1' : '0');
  } catch {
    // Хранилище недоступно — состояние не переживёт перезагрузку, это допустимо.
  }
}

export default function Collapsible({
  title,
  icon: Icon,
  summary,
  actions,
  defaultOpen = false,
  persistKey,
  embedded = false,
  className = '',
  children,
}: CollapsibleProps) {
  // Читаем сохранённое значение один раз при монтировании: дальше `<details>` ведёт себя
  // нативно (React выставляет атрибут `open` один раз и больше его не меняет).
  const [initiallyOpen] = useState(() => readCollapsed(persistKey) ?? defaultOpen);

  const handleToggle = (event: SyntheticEvent<HTMLDetailsElement>) => {
    writeCollapsed(persistKey, !event.currentTarget.open);
  };

  if (actions) {
    return (
      <div className={`${embedded ? '' : `${CARD_CLS} p-6 `}${className}`}>
        <div className={`flex items-start justify-between gap-4 ${embedded ? '' : 'mb-4'}`}>
          <span className="text-base font-semibold text-gray-800 flex items-center">
            {Icon ? <Icon className="h-4 w-4 mr-2 text-indigo-600 dark:text-indigo-300" /> : null}
            {title}
          </span>
          <div className="flex flex-wrap items-center gap-2">{actions}</div>
        </div>

        <details open={initiallyOpen} onToggle={handleToggle} className="group">
          <summary
            className={`${SUMMARY_RESET} flex items-center gap-2 text-sm text-gray-600 ${
              embedded ? 'mt-2' : 'py-1'
            }`}
          >
            <ChevronRight className="h-4 w-4 flex-shrink-0 text-gray-400 transition-transform group-open:rotate-90" />
            <span className="group-open:hidden">Показать</span>
            <span className="hidden group-open:inline">Скрыть</span>
            {summary ? <span className="ml-auto text-xs text-gray-500">{summary}</span> : null}
          </summary>
          <div className={embedded ? 'mt-3' : 'mt-4'}>{children}</div>
        </details>
      </div>
    );
  }

  return (
    <details
      open={initiallyOpen}
      onToggle={handleToggle}
      className={`group ${embedded ? '' : `${CARD_CLS} p-6 `}${className}`}
    >
      <summary className={`${SUMMARY_RESET} flex items-center gap-2 py-1`}>
        <ChevronRight className="h-4 w-4 flex-shrink-0 text-gray-400 transition-transform group-open:rotate-90" />
        {Icon ? <Icon className="h-4 w-4 text-indigo-600 dark:text-indigo-300" /> : null}
        <span className="text-base font-semibold text-gray-800">{title}</span>
        {summary ? <span className="ml-auto text-xs text-gray-500">{summary}</span> : null}
      </summary>
      <div className={embedded ? 'mt-2' : 'mt-4'}>{children}</div>
    </details>
  );
}
