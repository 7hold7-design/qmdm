import { useState } from 'react';

/** Опция фильтруемого выбора: значение (id) + отображаемая подпись. */
export interface SearchSelectOption {
  value: string;
  label: string;
}

interface SearchSelectProps {
  /** Базовый id: используется для поля и связанного `<datalist>` (`<id>-list`). */
  id: string;
  label: string;
  value: string;
  options: SearchSelectOption[];
  /** Плейсхолдер, когда ничего не выбрано (например, «— выберите группу —»). */
  emptyPlaceholder: string;
  onChange: (value: string) => void;
  /** Постоянное пояснение под полем. */
  hint?: string;
  required?: boolean;
  disabled?: boolean;
  /** Класс подписи — страница может подогнать поле под свой стиль (по умолчанию — стиль форм). */
  labelClassName?: string;
  /** Класс поля ввода — страница может подогнать поле под свой стиль. */
  inputClassName?: string;
}

/** Классы по умолчанию (стиль форм панели); страницы вправе переопределить. */
const DEFAULT_LABEL_CLASS = 'block text-sm font-medium text-gray-700 mb-1.5';
const DEFAULT_INPUT_CLASS =
  'block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 disabled:opacity-60';

/**
 * Выбор из длинного списка с поиском при вводе.
 *
 * <p><b>Почему нативный `<datalist>`, а не самописный combobox.</b> Гайд `forms` (Modern Web
 * Guidance) для «10+ / динамических» одиночных списков рекомендует именно `<input list>`:
 * фильтрацию, клавиатуру и мобильное поведение делает браузер — свой `role="listbox"` нужен,
 * только когда элемента `<datalist>` не хватает по возможностям. Здесь он подходит: список —
 * это id+подпись, а ввод пользователя проверяется на точное совпадение подписи.
 *
 * <p><b>Подписи обязаны быть уникальными.</b> Значение опции пользователь задаёт выбором подписи,
 * поэтому при совпадении подписей (разрешены, например, одинаковые имена конфигураций) к ним
 * добавляется короткий идентификатор — иначе выбор был бы неоднозначным.
 */
export default function SearchSelect({
  id,
  label,
  value,
  options,
  emptyPlaceholder,
  onChange,
  hint,
  required,
  disabled,
  labelClassName,
  inputClassName,
}: SearchSelectProps) {
  const listId = `${id}-list`;
  const items = disambiguate(options);
  const labelOf = (v: string): string => items.find((option) => option.value === v)?.label ?? '';

  const [text, setText] = useState(() => labelOf(value));
  const [syncedValue, setSyncedValue] = useState(value);
  // Внешнее изменение значения (URL, сброс, ответ сервера) — синхронизируем подпись.
  // Guard в рендере вместо эффекта: react-hooks/set-state-in-effect (как в ConfigurationForm).
  if (value !== syncedValue) {
    setSyncedValue(value);
    setText(labelOf(value));
  }

  const match = (raw: string) =>
    items.find((option) => option.label.toLowerCase() === raw.trim().toLowerCase());

  /** Ввод: подпись распознана — фиксируем значение; поле очищено — снимаем выбор. */
  const handleInput = (next: string) => {
    setText(next);
    const found = match(next);
    if (found) {
      onChange(found.value);
      return;
    }
    if (next.trim() === '') {
      onChange('');
    }
  };

  /** Потеря фокуса: если текст не совпал ни с одной подписью — возвращаем прежний выбор. */
  const handleBlur = () => {
    if (!match(text)) {
      setText(labelOf(value));
    }
  };

  return (
    <div>
      <label htmlFor={id} className={labelClassName ?? DEFAULT_LABEL_CLASS}>
        {label}
      </label>
      <input
        id={id}
        type="text"
        list={listId}
        value={text}
        onChange={(event) => handleInput(event.target.value)}
        onBlur={handleBlur}
        placeholder={emptyPlaceholder}
        required={required}
        disabled={disabled}
        autoComplete="off"
        autoCorrect="off"
        autoCapitalize="none"
        spellCheck={false}
        className={inputClassName ?? DEFAULT_INPUT_CLASS}
      />
      <datalist id={listId}>
        {items.map((option) => (
          <option key={option.value} value={option.label} />
        ))}
      </datalist>
      {hint && <p className="mt-1 text-xs text-gray-500">{hint}</p>}
    </div>
  );
}

/** Делает подписи уникальными, добавляя короткое значение к совпадающим. */
function disambiguate(options: SearchSelectOption[]): SearchSelectOption[] {
  const counts = new Map<string, number>();
  for (const option of options) {
    counts.set(option.label, (counts.get(option.label) ?? 0) + 1);
  }
  return options.map((option) =>
    (counts.get(option.label) ?? 0) > 1
      ? { ...option, label: `${option.label} (${option.value.slice(0, 8)})` }
      : option,
  );
}
