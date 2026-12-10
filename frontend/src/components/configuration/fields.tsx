import React, { useId } from 'react';
import Card from '../ui/Card';

/**
 * Примитивы формы конфигурации (`ConfigurationForm`).
 *
 * Вынесены из страницы по образцу `components/geofence/formStyles.ts`, чтобы
 * 2100-строчная страница не смешивала «переиспользуемые контролы» и «разделы
 * конфигурации», и чтобы правила доступности применялись в одном месте:
 *
 * - `FormCard` — раздел формы: `<section aria-labelledby>` + `<h3>` (заголовок),
 *   `id` для якорной навигации. Гайд `forms` (§1) требует группировать связанные
 *   контролы с понятным названием группы; `fieldset/legend` оставлены там, где
 *   группируются именно контролы (ограничения, типы APN, CA-сертификаты), а не
 *   карточка целиком (у `fieldset` UA-стиль `min-inline-size: min-content`,
 *   который ломает раскладку таблиц).
 * - `Toggle` — видимый индикатор `:focus-visible` (гайд `forms` §6: «never
 *   disable focus outlines without a high-contrast alternative») и связь
 *   `aria-expanded`/`aria-controls` с раскрываемым блоком (гайд §7).
 * - `InputField`/`SelectField` — подсказка через `aria-describedby` (гайд §2);
 *   у идентификаторов (пакет, SSID, URL) отключена автокоррекция (гайд §3).
 *
 * Классы полей намеренно совпадают с прежними (страница настроек выглядит так же);
 * `FIELD_CLS` из `components/geofence/formStyles.ts` — другая типографика, её
 * применение здесь изменило бы вид всей формы.
 */

export interface FormCardProps {
  /** Заголовок раздела. Без него карточка рендерится без заголовка. */
  title?: string;
  /** `id` раздела — цель якорных ссылок (чипы внутри длинных категорий). */
  id?: string;
  /** Классы раскладки (например, `lg:col-span-2`). */
  className?: string;
  children: React.ReactNode;
}

export function FormCard({ title, id, className = '', children }: FormCardProps) {
  const headingId = useId();
  return (
    <section
      id={id}
      aria-labelledby={title ? headingId : undefined}
      className={`scroll-mt-28 ${className}`}
    >
      {/* `h-full`: карточка заполняет свою ячейку сетки. Элемент сетки (этот `<section>`)
          растягивается по строке сам (align-items: stretch), но вложенный блок высотой
          «по контенту» — из-за этого рамка и фон карточки заканчивались раньше соседней,
          и карточки в одной строке выглядели разной высоты (гайд `css-layout` §3:
          карточка сама должна быть ячейкой/заполнять её; размер задаёт одна сторона — сетка). */}
      <Card className="h-full">
        {title && (
          <h3 id={headingId} className="text-lg font-semibold text-gray-800 mb-4 border-b pb-2">
            {title}
          </h3>
        )}
        {children}
      </Card>
    </section>
  );
}

export interface ToggleProps {
  checked: boolean;
  onChange: (value: boolean) => void;
  label: string;
  /** `id` раскрываемого блока: связывает тумблер с содержимым для скринридера. */
  controls?: string;
  /** Постоянная подсказка под тумблером (связывается через `aria-describedby`). */
  hint?: string;
}

export function Toggle({ checked, onChange, label, controls, hint }: ToggleProps) {
  const hintId = useId();
  return (
    <div>
      <label className="flex items-center justify-between py-2 cursor-pointer group">
        <span className="text-sm font-medium text-gray-700 group-hover:text-gray-900 transition-colors">
          {label}
        </span>
        <div className="relative">
          <input
            type="checkbox"
            className="sr-only peer"
            checked={checked}
            aria-expanded={controls ? checked : undefined}
            aria-controls={controls}
            aria-describedby={hint ? hintId : undefined}
            onChange={(e) => onChange(e.target.checked)}
          />
          <div
            className={`w-11 h-6 rounded-full transition-colors duration-200 ${
              checked ? 'bg-indigo-600' : 'bg-gray-300'
            } peer-focus-visible:ring-2 peer-focus-visible:ring-offset-2 peer-focus-visible:ring-indigo-500`}
          >
            <div
              className={`absolute top-0.5 left-0.5 bg-surface w-5 h-5 rounded-full shadow transition-transform ${
                checked ? 'transform translate-x-5' : ''
              }`}
            />
          </div>
        </div>
      </label>
      {hint && (
        <p id={hintId} className="text-xs text-gray-500 pb-1">
          {hint}
        </p>
      )}
    </div>
  );
}

export interface InputFieldProps {
  label: string;
  type?: string;
  value: string | number;
  onChange: (value: string) => void;
  placeholder?: string;
  required?: boolean;
  /** Нативная проверка формата (UX-подсказка; проверка данных — на сервере). */
  pattern?: string;
  /** Подсказка виртуальной клавиатуре (например, «numeric» для портов и MCC/MNC). */
  inputMode?: 'none' | 'text' | 'tel' | 'url' | 'email' | 'numeric' | 'decimal' | 'search';
  maxLength?: number;
  min?: number;
  max?: number;
  /** Постоянная подсказка под полем (связывается через `aria-describedby`). */
  hint?: string;
  /** Идентификатор (пакет, SSID, URL): отключает автокоррекцию и автозаглавные буквы. */
  identifier?: boolean;
  /** Секрет (пароль): `autocomplete="new-password"` вместо подстановки сохранённого. */
  secret?: boolean;
  disabled?: boolean;
}

export function InputField({
  label,
  type = 'text',
  value,
  onChange,
  placeholder,
  required,
  pattern,
  inputMode,
  maxLength,
  min,
  max,
  hint,
  identifier,
  secret,
  disabled,
}: InputFieldProps) {
  // Связь label ↔ input: без id/for клик по подписи не фокусирует поле,
  // а скринридер не объявляет название поля (гайд `forms` §2).
  const inputId = useId();
  const hintId = `${inputId}-hint`;
  return (
    <div>
      <label htmlFor={inputId} className="block text-sm font-medium text-gray-700 mb-1">
        {label}
      </label>
      <input
        id={inputId}
        type={type}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        placeholder={placeholder}
        required={required}
        pattern={pattern}
        inputMode={inputMode}
        maxLength={maxLength}
        min={min}
        max={max}
        disabled={disabled}
        aria-describedby={hint ? hintId : undefined}
        autoComplete={secret ? 'new-password' : identifier ? 'off' : undefined}
        autoCorrect={identifier ? 'off' : undefined}
        autoCapitalize={identifier ? 'none' : undefined}
        spellCheck={identifier ? false : undefined}
        className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 transition-all disabled:bg-gray-100"
      />
      {hint && (
        <p id={hintId} className="text-xs text-gray-500 mt-1">
          {hint}
        </p>
      )}
    </div>
  );
}

export interface SelectFieldOption {
  value: string;
  label: string;
}

export interface SelectFieldProps {
  label: string;
  value: string | number;
  onChange: (value: string) => void;
  options: SelectFieldOption[];
  /** Постоянная подсказка под полем (связывается через `aria-describedby`). */
  hint?: string;
  disabled?: boolean;
}

export function SelectField({ label, value, onChange, options, hint, disabled }: SelectFieldProps) {
  const selectId = useId();
  const hintId = `${selectId}-hint`;
  return (
    <div>
      <label htmlFor={selectId} className="block text-sm font-medium text-gray-700 mb-1">
        {label}
      </label>
      <select
        id={selectId}
        value={value}
        disabled={disabled}
        aria-describedby={hint ? hintId : undefined}
        onChange={(e) => onChange(e.target.value)}
        className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface disabled:bg-gray-100"
      >
        {options.map((opt) => (
          <option key={opt.value} value={opt.value}>
            {opt.label}
          </option>
        ))}
      </select>
      {hint && (
        <p id={hintId} className="text-xs text-gray-500 mt-1">
          {hint}
        </p>
      )}
    </div>
  );
}

