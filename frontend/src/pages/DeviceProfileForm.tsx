import { useId, useMemo, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { useNavigate, useParams } from 'react-router';
import { ArrowLeft, Save } from 'lucide-react';
import toast from 'react-hot-toast';
import { useConfigurations } from '../api/configurations';
import { useCreateProfile, useProfile, useProfileFields, useUpdateProfile } from '../api/profiles';
import CollectionsEditor from '../components/profiles/CollectionsEditor';
import { useAuth } from '../contexts/auth';
import { getApiErrorMessage } from '../utils/apiError';
import type { DeviceProfileField, ProfileCollectionItem } from '../types';

/** Значения формы: ключ → строка. Пустая строка означает «поле не задано» (нет переопределения). */
type FormSettings = Record<string, string>;

/** Исходные значения загруженного профиля — база сравнения для подсветки изменённых полей. */
interface ProfileBaseline {
  name: string;
  description: string;
  enabled: boolean;
  settings: FormSettings;
}

interface ProfileFieldInputProps {
  field: DeviceProfileField;
  value: string;
  /**
   * Поле подсвечивается: профиль задаёт значение (переопределение) **или** значение изменено в
   * этой форме. Поэтому подсветка видна сразу при открытии карточки, а не только в момент правки.
   */
  changed: boolean;
  onChange: (value: string) => void;
}

/** Базовые классы поля ввода (совпадают с остальными формами панели). */
const BASE_INPUT_CLASS =
  'w-full rounded-lg border px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20 focus:border-indigo-500';
/** Обычное поле — как в конфигурации. */
const NORMAL_INPUT_CLASS = 'border-border-strong bg-surface';
/** Изменённое поле: акцентная рамка и лёгкая подсветка (для тёмной темы — свой фон). */
const CHANGED_INPUT_CLASS =
  'border-indigo-500 bg-indigo-50/40 ring-2 ring-indigo-500/20 dark:bg-indigo-500/10';

/**
 * Маленькая метка-«пилюля» (точка + текст). Сообщает состояние **не одним цветом**
 * (гайд `forms` §2: состояние подкрепляется текстом/иконкой): «Изменено» — у поля,
 * «N изменено» — у заголовка раздела.
 */
function ChangedPill({ children }: { children: ReactNode }) {
  return (
    <span className="inline-flex items-center gap-1 rounded-full bg-indigo-100 px-2 py-0.5 text-[11px] font-medium text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300">
      <span aria-hidden="true" className="h-1.5 w-1.5 rounded-full bg-indigo-500" />
      {children}
    </span>
  );
}

/**
 * Поле профиля. Ключевая идея формы: **«Не задано» — это не пустое значение**, а отсутствие
 * переопределения (поле остаётся таким, каким его задала конфигурация). Поэтому у флагов и
 * списков есть отдельный пункт «Не задано», и пустое значение удаляет ключ на сервере.
 */
function ProfileFieldInput({ field, value, changed, onChange }: ProfileFieldInputProps) {
  const inputId = useId();
  const inputClass = `${BASE_INPUT_CLASS} ${changed ? CHANGED_INPUT_CLASS : NORMAL_INPUT_CLASS}`;

  return (
    <div className="space-y-1">
      <div className="flex flex-wrap items-center gap-2">
        <label htmlFor={inputId} className="block text-sm font-medium text-gray-800">
          {field.label}
        </label>
        {changed && <ChangedPill>Изменено</ChangedPill>}
      </div>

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
        <p className="text-xs text-gray-500">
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
  /**
   * Исходные значения загруженного профиля — эталон для подсветки изменённых полей.
   * Хранится отдельно от `settings`, поэтому правки в форме не «сдвигают» базу сравнения.
   */
  const [baseline, setBaseline] = useState<ProfileBaseline>({
    name: '',
    description: '',
    enabled: true,
    settings: {},
  });
  const [collections, setCollections] = useState<ProfileCollectionItem[]>([]);
  const [confirmDangerous, setConfirmDangerous] = useState(false);
  const [tab, setTab] = useState<'settings' | 'collections'>('settings');

  const { user } = useAuth();
  const isAdmin = Boolean(user?.roles?.some((role) => role === 'ADMIN' || role === 'ROLE_ADMIN'));
  const { data: configurations } = useConfigurations();

  /**
   * Заполнение формы: сброс при смене маршрута и заполнение — когда данные профиля
   * **действительно загрузились**.
   *
   * <p>Роуты `/profiles/new` и `/profiles/:id` рендерят один и тот же компонент, поэтому React
   * переиспользует его и состояние «перетекает» между профилями (а для нового профиля оставалось
   * значение предыдущего) — поэтому сброс привязан к идентификатору маршрута.
   *
   * <p><b>Дефект (найден 2026-12-15 после очистки кэша браузера):</b> заполнение выполнялось в
   * первой же отрисовке, когда `profile` ещё не пришёл (`undefined`). Если кэш React Query был
   * прогрет переходом со списка, поля заполнялись; при **пустом** кэше форма открывалась пустой —
   * ни названия/описания, ни базы сравнения, поэтому не работала и подсветка изменённых полей.
   * Теперь заполнение идёт один раз на маршрут, но только когда запрос завершён
   * (`profileLoading === false`).
   *
   * <p>Значения берём через `?? ''`: состояние не должно становиться `undefined` (иначе падает
   * `name.trim()` при отрисовке кнопки).
   */
  const [resetFor, setResetFor] = useState<string | undefined>(undefined);
  const [hydratedFor, setHydratedFor] = useState<string | undefined>(undefined);
  const routeKey = id ?? 'new';

  // (1) Смена маршрута — обнуляем форму: значения прошлого профиля не «перетекают» в новый.
  if (resetFor !== routeKey) {
    setResetFor(routeKey);
    setHydratedFor(undefined);
    setName('');
    setDescription('');
    setEnabled(true);
    setSettings({});
    setBaseline({ name: '', description: '', enabled: true, settings: {} });
    setCollections([]);
    setConfirmDangerous(false);
  }

  // (2) Данные профиля загружены — заполняем форму и базу сравнения (один раз на маршрут).
  if (hydratedFor !== routeKey && (isNew || !profileLoading)) {
    setHydratedFor(routeKey);
    const source = isNew ? undefined : profile;
    setName(source?.name ?? '');
    setDescription(source?.description ?? '');
    setEnabled(source?.enabled ?? true);
    setSettings({ ...(source?.settings ?? {}) });
    setBaseline({
      name: source?.name ?? '',
      description: source?.description ?? '',
      enabled: source?.enabled ?? true,
      settings: { ...(source?.settings ?? {}) },
    });
    setCollections(source?.collections ?? []);
    setConfirmDangerous(false);
  }

  const sections = useMemo(() => {
    const grouped = new Map<string, DeviceProfileField[]>();
    for (const field of fields ?? []) {
      // Опасные поля (смена сервера, VPN, ограничения, TOTP, стирание данных) — только для
      // администратора: без прав запись всё равно отклоняется сервером (`403`).
      if (field.dangerous && !isAdmin) {
        continue;
      }
      const list = grouped.get(field.section) ?? [];
      list.push(field);
      grouped.set(field.section, list);
    }
    return Array.from(grouped.entries());
  }, [fields, isAdmin]);

  /** Заданные «опасные» поля: без подтверждения сервер ответит 403. */
  const dangerousKeys = useMemo(
    () =>
      Object.keys(settings).filter(
        (key) => (fields ?? []).find((field) => field.key === key)?.dangerous,
      ),
    [settings, fields],
  );

  /**
   * Поля, значение которых отличается от исходного профиля (включая «очищено»: было задано —
   * стало пустым). Это основа подсветки: администратор сразу видит, что именно он поменял.
   * Для **нового** профиля подсветки нет — «изменено относительно чего» там не определено.
   */
  const changedKeys = useMemo(() => {
    const allKeys = new Set<string>([...Object.keys(baseline.settings), ...Object.keys(settings)]);
    const result = new Set<string>();
    for (const key of allKeys) {
      if ((settings[key] ?? '') !== (baseline.settings[key] ?? '')) {
        result.add(key);
      }
    }
    return result;
  }, [settings, baseline.settings]);

  /**
   * Подсвечиваемые поля: у которых **задано значение** (профиль переопределяет конфигурацию) или
   * которые **изменены сейчас** (включая очистку). Именно поэтому подсветка видна сразу при
   * открытии карточки — администратор быстро находит поля, которыми управляет профиль.
   */
  const highlightedKeys = useMemo(() => {
    const result = new Set<string>(changedKeys);
    for (const [key, val] of Object.entries(settings)) {
      if (val !== '') {
        result.add(key);
      }
    }
    return result;
  }, [settings, changedKeys]);

  /** Подсветка включается только при редактировании существующего профиля. */
  const showChanges = !isNew;
  const nameChanged = showChanges && name !== baseline.name;
  const descriptionChanged = showChanges && description !== baseline.description;
  const enabledChanged = showChanges && enabled !== baseline.enabled;
  /** Число полей, изменённых в этой форме и ещё **не сохранённых**. */
  const unsavedCount =
    changedKeys.size +
    (nameChanged ? 1 : 0) +
    (descriptionChanged ? 1 : 0) +
    (enabledChanged ? 1 : 0);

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
    if (dangerousKeys.length > 0 && !confirmDangerous) {
      // Сервер всё равно ответит 403 — предупреждаем до запроса, чтобы не терять введённое.
      toast.error('Отметьте подтверждение: профиль содержит опасные поля');
      setTab('settings');
      return;
    }
    const payload = {
      name: name.trim(),
      description: description.trim() === '' ? null : description.trim(),
      enabled,
      settings,
      // Подтверждение опасно только вместе с ролью ADMIN — сервер проверяет обе части.
      confirmDangerous: dangerousKeys.length > 0 ? confirmDangerous : undefined,
      // Коллекции можно задать только существующему профилю (каталог строится по его id).
      collections: isNew ? undefined : collections,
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

  /** Пока профиль грузится, «Профиль не найден» показывать нельзя — это ложная ошибка. */
  if (!isNew && profileLoading) {
    return (
      <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
        <div className="rounded-xl border border-border bg-surface px-6 py-8 text-center text-sm text-gray-500">
          Загрузка профиля…
        </div>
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
          className="rounded-lg border border-border p-2 text-gray-600 hover:text-gray-900"
          aria-label="Назад к списку профилей"
          onClick={() => navigate('/profiles')}
        >
          <ArrowLeft size={18} />
        </button>
        <div>
          <h1 className="text-2xl font-bold text-gray-900">
            {isNew ? 'Новый профиль' : `Профиль «${profile?.name ?? ''}»`}
          </h1>
          <p className="mt-1 text-sm text-gray-600">
            Профиль переопределяет только заполненные поля. Незаполненные берутся из конфигурации
            устройства — поэтому профиль не «переписывает» парк целиком.
          </p>
        </div>
      </div>

      <section className="bg-surface p-6 rounded-xl shadow-sm border border-border space-y-4">
        <div className="grid gap-4 md:grid-cols-2">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <label
                htmlFor="profile-name"
                className="block text-sm font-medium text-gray-800"
              >
                Название профиля
              </label>
              {nameChanged && <ChangedPill>Изменено</ChangedPill>}
            </div>
            <input
              id="profile-name"
              className={`${BASE_INPUT_CLASS} ${nameChanged ? CHANGED_INPUT_CLASS : NORMAL_INPUT_CLASS}`}
              value={name}
              required
              maxLength={255}
              onChange={(event) => setName(event.target.value)}
            />
          </div>
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <label
                htmlFor="profile-description"
                className="block text-sm font-medium text-gray-800"
              >
                Описание (необязательно)
              </label>
              {descriptionChanged && <ChangedPill>Изменено</ChangedPill>}
            </div>
            <input
              id="profile-description"
              className={`${BASE_INPUT_CLASS} ${descriptionChanged ? CHANGED_INPUT_CLASS : NORMAL_INPUT_CLASS}`}
              value={description}
              maxLength={1000}
              onChange={(event) => setDescription(event.target.value)}
            />
          </div>
        </div>
        <label className="inline-flex flex-wrap items-center gap-2 text-sm text-gray-700">
          <input
            type="checkbox"
            className="h-4 w-4 rounded border-gray-300"
            checked={enabled}
            onChange={(event) => setEnabled(event.target.checked)}
          />
          Профиль включён (выключенный не применяется, но назначения сохраняются)
          {enabledChanged && <ChangedPill>Изменено</ChangedPill>}
        </label>
      </section>

      {/* Вкладки: переключение по стрелкам и правильные роли даёт браузер (`focusgroup="tablist"`),
          поэтому roving tabindex и обработчики стрелок не нужны. Панели скрыты атрибутом `hidden`
          (состояние отрисовано сразу — иначе до первого рендера показались бы обе). */}
      <div
        {...({ focusgroup: 'tablist' } as React.HTMLAttributes<HTMLDivElement>)}
        aria-label="Разделы профиля"
        className="flex gap-1 rounded-xl border border-border bg-surface p-1"
      >
        {(
          [
            ['settings', 'Настройки'],
            ['collections', 'Коллекции и списки'],
          ] as const
        ).map(([value, label]) => (
          <button
            key={value}
            type="button"
            aria-selected={tab === value}
            className={
              tab === value
                ? 'rounded-lg bg-indigo-600 px-4 py-1.5 text-sm font-medium text-white'
                : 'rounded-lg px-4 py-1.5 text-sm text-gray-700 hover:bg-gray-100'
            }
            onClick={() => setTab(value)}
          >
            {label}
          </button>
        ))}
      </div>

      <div
        role="tabpanel"
        aria-label="Настройки"
        hidden={tab !== 'settings'}
        className="space-y-6"
      >
      {sections.map(([section, sectionFields]) => {
        const sectionHighlightedCount = showChanges
          ? sectionFields.filter((field) => highlightedKeys.has(field.key)).length
          : 0;
        return (
          <section key={section} className="bg-surface p-6 rounded-xl shadow-sm border border-border">
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="text-base font-semibold text-gray-800">{section}</h2>
              {sectionHighlightedCount > 0 && (
                <ChangedPill>{sectionHighlightedCount} изменено</ChangedPill>
              )}
            </div>
            {section.startsWith('Опасные поля') && (
              <p className="mt-2 rounded-md bg-amber-50 px-3 py-2 text-xs text-amber-800 dark:bg-amber-500/10 dark:text-amber-300">
                Эти настройки меняют контур, политику безопасности или вызывают необратимые операции.
                Их можно назначить <b>только на отдельное устройство</b>, запись требует прав
                администратора и подтверждения ниже.
              </p>
            )}
            <div className="mt-4 grid gap-4 md:grid-cols-2">
              {sectionFields.map((field) => (
                <ProfileFieldInput
                  key={field.key}
                  field={field}
                  value={settings[field.key] ?? ''}
                  changed={showChanges && highlightedKeys.has(field.key)}
                  onChange={(value) => setValue(field.key, value)}
                />
              ))}
            </div>
          </section>
        );
      })}

        {dangerousKeys.length > 0 && (
          <label className="flex items-start gap-3 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900 dark:border-amber-500/30 dark:bg-amber-500/10 dark:text-amber-200">
            <input
              type="checkbox"
              className="mt-0.5 h-4 w-4 rounded border-gray-300"
              checked={confirmDangerous}
              onChange={(event) => setConfirmDangerous(event.target.checked)}
            />
            <span>
              Подтверждаю применение опасных полей ({dangerousKeys.length}): {dangerousKeys.join(', ')}.
              Такой профиль можно назначить только на отдельное устройство — назначение на группу
              сервер отклонит.
            </span>
          </label>
        )}
      </div>

      <div
        role="tabpanel"
        aria-label="Коллекции и списки"
        hidden={tab !== 'collections'}
        className="space-y-4"
      >
        <p className="text-sm text-gray-600">
          Профиль может менять списки устройства: добавить элементы к конфигурации, исключить их или
          заменить список целиком. Элементы берутся из конфигурации — приложения, файлы и точки
          доступа создаются в своих разделах панели, а профиль на них ссылается.
        </p>
        {isNew ? (
          <p className="rounded-xl border border-border bg-surface px-4 py-3 text-sm text-gray-600">
            Коллекции появятся после первого сохранения профиля.
          </p>
        ) : (
          <CollectionsEditor
            profileId={id ?? ''}
            configurationId={(configurations ?? [])[0]?.id ?? ''}
            configurations={(configurations ?? []).map((config) => ({
              id: config.id,
              name: config.name,
            }))}
            items={collections}
            onChange={setCollections}
            canDangerous={isAdmin}
          />
        )}
      </div>

      <div className="sticky bottom-0 flex items-center justify-between gap-4 rounded-xl border border-border bg-surface px-6 py-4 shadow-sm">
        <p className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-gray-600">
          <span>
            Заполнено полей: <span className="font-semibold">{overridesCount}</span>
          </span>
          {showChanges && unsavedCount > 0 && (
            <span className="inline-flex items-center gap-1 text-indigo-700 dark:text-indigo-300">
              <span aria-hidden="true" className="h-1.5 w-1.5 rounded-full bg-indigo-500" />
              Не сохранено: <span className="font-semibold">{unsavedCount}</span>
            </span>
          )}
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
