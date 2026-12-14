import { useId, useMemo, useState } from 'react';
import type { FormEvent } from 'react';
import { useNavigate, useParams } from 'react-router';
import { ArrowLeft, Save } from 'lucide-react';
import toast from 'react-hot-toast';
import { useCreateProfile, useProfile, useProfileFields, useUpdateProfile } from '../api/profiles';
import { getApiErrorMessage } from '../utils/apiError';
import type { DeviceProfile, DeviceProfileField } from '../types';

/** Значения формы: ключ → строка. Пустая строка означает «поле не задано» (нет переопределения). */
type FormSettings = Record<string, string>;

interface ProfileFieldInputProps {
  field: DeviceProfileField;
  value: string;
  onChange: (value: string) => void;
}

/**
 * Поле профиля. Ключевая идея формы: **«Не задано» — это не пустое значение**, а отсутствие
 * переопределения (поле остаётся таким, каким его задала конфигурация). Поэтому у флагов и
 * списков есть отдельный пункт «Не задано», и пустое значение удаляет ключ на сервере.
 */
function ProfileFieldInput({ field, value, onChange }: ProfileFieldInputProps) {
  const inputId = useId();
  const inputClass =
    'w-full rounded-lg border border-border-strong bg-surface px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500';

  return (
    <div className="space-y-1">
      <label htmlFor={inputId} className="block text-sm font-medium text-gray-800 dark:text-gray-100">
        {field.label}
      </label>

      {field.type === 'BOOL' && (
        <select
          id={inputId}
          className={inputClass}
          value={value}
          onChange={(event) => onChange(event.target.value)}
        >
          <option value="">Не задано (взять из конфигурации)</option>
          <option value="true">Да</option>
          <option value="false">Нет</option>
        </select>
      )}

      {field.type === 'ENUM' && (
        <select
          id={inputId}
          className={inputClass}
          value={value}
          onChange={(event) => onChange(event.target.value)}
        >
          <option value="">Не задано (взять из конфигурации)</option>
          {field.allowed.map((allowedValue) => (
            <option key={allowedValue} value={allowedValue}>
              {allowedValue}
            </option>
          ))}
        </select>
      )}

      {field.type === 'INT' && (
        <input
          id={inputId}
          type="number"
          className={inputClass}
          value={value}
          min={field.min ?? undefined}
          max={field.max ?? undefined}
          placeholder="Не задано (взять из конфигурации)"
          onChange={(event) => onChange(event.target.value)}
        />
      )}

      {field.type === 'STRING' && (
        <input
          id={inputId}
          type={field.url ? 'url' : 'text'}
          className={inputClass}
          value={value}
          maxLength={field.maxLength ?? undefined}
          placeholder="Не задано (взять из конфигурации)"
          onChange={(event) => onChange(event.target.value)}
        />
      )}

      {(field.hint || field.type === 'INT') && (
        <p className="text-xs text-gray-500 dark:text-gray-400">
          {field.hint}
          {field.type === 'INT' && field.min !== null && field.min !== undefined
            ? ` (${field.min}…${field.max ?? '∞'})`
            : ''}
        </p>
      )}
    </div>
  );
}

/**
 * Создание и изменение профиля устройства.
 *
 * <p>Форма строится <b>из серверной схемы</b> (`GET /api/profiles/fields`): белый список полей —
 * один источник истины, поэтому неразрешённое поле невозможно даже ввести. Разделы
 * («Режим киоска», «Геолокация и трек», …) приходят вместе со схемой.
 */
export default function DeviceProfileForm() {
  const { id } = useParams<{ id: string }>();
  const isNew = !id;
  const navigate = useNavigate();

  const { data: fields, isLoading: fieldsLoading } = useProfileFields();
  const { data: profile, isLoading: profileLoading } = useProfile(id ?? '');
  const createProfile = useCreateProfile();
  const updateProfile = useUpdateProfile();

  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [enabled, setEnabled] = useState(true);
  const [settings, setSettings] = useState<FormSettings>({});

  // Сервер — источник истины: заполняем форму загруженным профилем. Guard в рендере, а не
  // setState в эффекте (правило `react-hooks/set-state-in-effect`).
  const [loadedFrom, setLoadedFrom] = useState<DeviceProfile | undefined>(undefined);
  if (profile && profile !== loadedFrom) {
    setLoadedFrom(profile);
    setName(profile.name);
    setDescription(profile.description ?? '');
    setEnabled(profile.enabled);
    setSettings({ ...profile.settings });
  }

  const sections = useMemo(() => {
    const grouped = new Map<string, DeviceProfileField[]>();
    for (const field of fields ?? []) {
      const list = grouped.get(field.section) ?? [];
      list.push(field);
      grouped.set(field.section, list);
    }
    return Array.from(grouped.entries());
  }, [fields]);

  const setValue = (key: string, value: string) => {
    setSettings((previous) => {
      const next = { ...previous };
      if (value === '') {
        delete next[key]; // «не задано» — переопределения нет
      } else {
        next[key] = value;
      }
      return next;
    });
  };

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const payload = {
      name: name.trim(),
      description: description.trim() === '' ? null : description.trim(),
      enabled,
      settings,
    };
    try {
      if (isNew) {
        await createProfile.mutateAsync(payload);
        toast.success('Профиль создан');
      } else {
        await updateProfile.mutateAsync({ id: id ?? '', data: payload });
        toast.success('Профиль сохранён — устройства получат обновление');
      }
      navigate('/profiles');
    } catch (error) {
      toast.error(getApiErrorMessage(error, 'Не удалось сохранить профиль'));
    }
  };

  const saving = createProfile.isPending || updateProfile.isPending;
  const overridesCount = Object.keys(settings).length;

  if (fieldsLoading || (!isNew && profileLoading)) {
    return (
      <div className="flex justify-center items-center p-20 h-64">
        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-indigo-600"></div>
        <span className="ml-3 text-gray-500">Загрузка...</span>
      </div>
    );
  }

  if (!isNew && !profile) {
    return (
      <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
        <div className="bg-red-50 dark:bg-red-500/10 border border-red-100 dark:border-red-500/20 text-red-700 dark:text-red-300 px-6 py-4 rounded-xl">
          Профиль не найден
        </div>
      </div>
    );
  }

  return (
    <form onSubmit={submit} className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div className="flex items-center gap-3">
        <button
          type="button"
          className="rounded-lg border border-border p-2 text-gray-600 hover:text-gray-900 dark:text-gray-300"
          aria-label="Назад к списку профилей"
          onClick={() => navigate('/profiles')}
        >
          <ArrowLeft size={18} />
        </button>
        <div>
          <h1 className="text-2xl font-bold text-gray-900 dark:text-gray-100">
            {isNew ? 'Новый профиль' : `Профиль «${profile?.name ?? ''}»`}
          </h1>
          <p className="mt-1 text-sm text-gray-600 dark:text-gray-300">
            Профиль переопределяет только заполненные поля. Незаполненные берутся из конфигурации
            устройства — поэтому профиль не «переписывает» парк целиком.
          </p>
        </div>
      </div>

      <section className="bg-surface p-6 rounded-xl shadow-sm border border-border space-y-4">
        <div className="grid gap-4 md:grid-cols-2">
          <div className="space-y-1">
            <label
              htmlFor="profile-name"
              className="block text-sm font-medium text-gray-800 dark:text-gray-100"
            >
              Название профиля
            </label>
            <input
              id="profile-name"
              className="w-full rounded-lg border border-border-strong bg-surface px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500"
              value={name}
              required
              maxLength={255}
              onChange={(event) => setName(event.target.value)}
            />
          </div>
          <div className="space-y-1">
            <label
              htmlFor="profile-description"
              className="block text-sm font-medium text-gray-800 dark:text-gray-100"
            >
              Описание (необязательно)
            </label>
            <input
              id="profile-description"
              className="w-full rounded-lg border border-border-strong bg-surface px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500"
              value={description}
              maxLength={1000}
              onChange={(event) => setDescription(event.target.value)}
            />
          </div>
        </div>
        <label className="inline-flex items-center gap-2 text-sm text-gray-700 dark:text-gray-200">
          <input
            type="checkbox"
            className="h-4 w-4 rounded border-gray-300"
            checked={enabled}
            onChange={(event) => setEnabled(event.target.checked)}
          />
          Профиль включён (выключенный не применяется, но назначения сохраняются)
        </label>
      </section>

      {sections.map(([section, sectionFields]) => (
        <section key={section} className="bg-surface p-6 rounded-xl shadow-sm border border-border">
          <h2 className="text-base font-semibold text-gray-800 dark:text-gray-100">{section}</h2>
          <div className="mt-4 grid gap-4 md:grid-cols-2">
            {sectionFields.map((field) => (
              <ProfileFieldInput
                key={field.key}
                field={field}
                value={settings[field.key] ?? ''}
                onChange={(value) => setValue(field.key, value)}
              />
            ))}
          </div>
        </section>
      ))}

      <div className="sticky bottom-0 flex items-center justify-between gap-4 rounded-xl border border-border bg-surface px-6 py-4 shadow-sm">
        <p className="text-sm text-gray-600 dark:text-gray-300">
          Заполнено полей: <span className="font-semibold">{overridesCount}</span>
        </p>
        <button
          type="submit"
          className="inline-flex items-center gap-2 rounded-lg bg-indigo-600 px-6 py-2.5 font-medium text-white transition-colors hover:bg-indigo-700 disabled:opacity-50"
          disabled={saving || name.trim() === ''}
        >
          <Save size={18} />
          {saving ? 'Сохранение…' : isNew ? 'Создать профиль' : 'Сохранить профиль'}
        </button>
      </div>
    </form>
  );
}
