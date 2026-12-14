import { useMemo, useState } from 'react';
import { Package, Plus, Trash2 } from 'lucide-react';
import { useProfileCollectionCatalog } from '../../api/profiles';
import type {
  ProfileCollectionItem,
  ProfileCollectionKind,
  ProfileCollectionStrategy,
} from '../../types';

interface CollectionsEditorProps {
  /** Профиль — для запроса каталога (элементы берутся из конфигурации, а не создаются заново). */
  profileId: string;
  /** Конфигурация-источник по умолчанию. */
  configurationId: string;
  /** Доступные конфигурации (профиль не привязан к одной: источник можно выбрать). */
  configurations: { id: string; name: string }[];
  items: ProfileCollectionItem[];
  onChange: (items: ProfileCollectionItem[]) => void;
  /** Право на опасные виды (APN несёт пароль точки доступа) — только ADMIN. */
  canDangerous: boolean;
}

interface KindMeta {
  kind: ProfileCollectionKind;
  label: string;
  hint: string;
  dangerous: boolean;
}

/** Виды коллекций — те же ключи, что в белом списке сервера (`ProfileCollectionRegistry`). */
const KINDS: KindMeta[] = [
  { kind: 'APPLICATIONS', label: 'Приложения', hint: 'Список приложений устройства', dangerous: false },
  { kind: 'FILES', label: 'Файлы', hint: 'Файлы, которые скачивает устройство', dangerous: false },
  { kind: 'ACTIONS', label: 'Действия', hint: 'Привязки «открыть этим приложением»', dangerous: false },
  {
    kind: 'APPLICATION_SETTINGS',
    label: 'Настройки приложений',
    hint: 'Значения вида <packageId>.<имя>',
    dangerous: false,
  },
  {
    kind: 'APN',
    label: 'Точки доступа (APN)',
    hint: 'Содержит пароль точки доступа: нужны права администратора и подтверждение',
    dangerous: true,
  },
];

const STRATEGY_HINT: Record<ProfileCollectionStrategy, string> = {
  ADD: 'Одноимённый элемент переопределяется профилем',
  EXCLUDE: 'Отмеченные элементы не попадут на устройство',
  REPLACE: 'Останутся только отмеченные элементы',
};

/**
 * Редактор коллекций профиля (Phase 3).
 *
 * <p>Профиль <b>не заводит свои формы</b>: приложения, файлы и точки доступа создаются штатными
 * разделами панели, здесь администратор выбирает из уже существующего — тем же приёмом, что
 * «импорт приложений из инвентаря». Элемент профиля = ссылка на элемент конфигурации + стратегия.
 *
 * <p><b>Стратегия — одна на вид.</b> Иначе «добавил и исключил одновременно» невозможно объяснить
 * администратору, а сервер не смог бы применить это однозначно (`CollectionMergePolicy`).
 */
export default function CollectionsEditor({
  profileId,
  configurationId,
  configurations,
  items,
  onChange,
  canDangerous,
}: CollectionsEditorProps) {
  const [sourceId, setSourceId] = useState(configurationId);
  const [openKind, setOpenKind] = useState<ProfileCollectionKind | null>(null);

  const strategyOf = (kind: ProfileCollectionKind): ProfileCollectionStrategy =>
    items.find((item) => item.kind === kind)?.strategy ?? 'ADD';

  const keysOf = (kind: ProfileCollectionKind): Set<string> =>
    new Set(
      items
        .filter((item) => item.kind === kind)
        .map((item) => item.itemKey ?? '')
        .filter((key) => key !== ''),
    );
  const setKind = (
    kind: ProfileCollectionKind,
    strategy: ProfileCollectionStrategy,
    chosen: { itemKey: string; payload: Record<string, unknown> }[],
  ) => {
    const others = items.filter((item) => item.kind !== kind);
    const next: ProfileCollectionItem[] = chosen.map((entry, index) => ({
      kind,
      strategy,
      itemKey: entry.itemKey,
      payload: strategy === 'EXCLUDE' ? null : entry.payload,
      position: index,
    }));
    onChange([...others, ...next]);
  };

  return (
    <div className="space-y-4">
      <div className="space-y-1">
        <label htmlFor="collection-source" className="block text-sm font-medium text-gray-800">
          Откуда брать элементы
        </label>
        <select
          id="collection-source"
          className="w-full rounded-lg border border-border-strong bg-surface px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
          value={sourceId}
          onChange={(event) => setSourceId(event.target.value)}
        >
          <option value="">Выберите конфигурацию…</option>
          {configurations.map((config) => (
            <option key={config.id} value={config.id}>
              {config.name}
            </option>
          ))}
        </select>
        <p className="text-xs text-gray-500">
          Профиль не копирует элементы, а ссылается на них: версия APK и контрольная сумма всегда те
          же, что у конфигурации.
        </p>
      </div>

      {KINDS.map((meta) => (
        <KindRow
          key={meta.kind}
          meta={meta}
          profileId={profileId}
          sourceId={sourceId}
          strategy={strategyOf(meta.kind)}
          selectedKeys={keysOf(meta.kind)}
          canDangerous={canDangerous}
          open={openKind === meta.kind}
          onToggleOpen={() => setOpenKind(openKind === meta.kind ? null : meta.kind)}
          onStrategy={(strategy) =>
            setKind(
              meta.kind,
              strategy,
              items
                .filter((item) => item.kind === meta.kind)
                .map((item) => ({ itemKey: item.itemKey ?? '', payload: item.payload ?? {} })),
            )
          }
          onChangeSelection={(chosen) => setKind(meta.kind, strategyOf(meta.kind), chosen)}
        />
      ))}
    </div>
  );
}

interface KindRowProps {
  meta: KindMeta;
  profileId: string;
  sourceId: string;
  strategy: ProfileCollectionStrategy;
  selectedKeys: Set<string>;
  canDangerous: boolean;
  open: boolean;
  onToggleOpen: () => void;
  onStrategy: (strategy: ProfileCollectionStrategy) => void;
  onChangeSelection: (chosen: { itemKey: string; payload: Record<string, unknown> }[]) => void;
}

/** Строка одного вида: стратегия и выбор элементов из каталога конфигурации. */
function KindRow({
  meta,
  profileId,
  sourceId,
  strategy,
  selectedKeys,
  canDangerous,
  open,
  onToggleOpen,
  onStrategy,
  onChangeSelection,
}: KindRowProps) {
  const [search, setSearch] = useState('');
  const { data: catalog, isLoading } = useProfileCollectionCatalog(
    profileId,
    open ? sourceId : '',
    open ? meta.kind : null,
  );
  const blockedByRole = meta.dangerous && !canDangerous;

  const entries = useMemo(() => {
    const list = catalog ?? [];
    const needle = search.trim().toLowerCase();
    return needle === '' ? list : list.filter((item) => item.label.toLowerCase().includes(needle));
  }, [catalog, search]);

  /** Отметка/снятие элемента: набор строится из каталога, чтобы payload всегда был актуален. */
  const toggle = (itemKey: string) => {
    const next = new Set(selectedKeys);
    if (next.has(itemKey)) {
      next.delete(itemKey);
    } else {
      next.add(itemKey);
    }
    onChangeSelection(
      entries
        .filter((item) => next.has(item.itemKey))
        .map((item) => ({ itemKey: item.itemKey, payload: item.payload })),
    );
  };

  const remove = (itemKey: string) => {
    const next = new Set(selectedKeys);
    next.delete(itemKey);
    onChangeSelection(
      entries
        .filter((item) => next.has(item.itemKey))
        .map((item) => ({ itemKey: item.itemKey, payload: item.payload })),
    );
  };

  return (
    <section className="rounded-lg border border-border p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="min-w-0">
          <h4 className="flex items-center gap-2 text-sm font-medium text-gray-800">
            <Package size={15} />
            {meta.label}
            {selectedKeys.size > 0 && (
              <span className="rounded-full bg-indigo-50 px-2 py-0.5 text-xs text-indigo-700 dark:bg-indigo-500/10 dark:text-indigo-300">
                {selectedKeys.size}
              </span>
            )}
          </h4>
          <p className="text-xs text-gray-500">{meta.hint}</p>
        </div>
        <div className="flex items-center gap-2">
          <select
            aria-label={`Стратегия для «${meta.label}»`}
            className="rounded-lg border border-border-strong bg-surface px-2 py-1 text-xs"
            value={strategy}
            disabled={blockedByRole}
            onChange={(event) => onStrategy(event.target.value as ProfileCollectionStrategy)}
          >
            {(Object.keys(STRATEGY_HINT) as ProfileCollectionStrategy[]).map((value) => (
              <option key={value} value={value}>
                {value === 'ADD' ? 'Добавить' : value === 'EXCLUDE' ? 'Исключить' : 'Заменить'}
              </option>
            ))}
          </select>
          <button
            type="button"
            className="inline-flex items-center gap-1 rounded-md border border-gray-200 px-2 py-1 text-xs text-gray-700 disabled:opacity-50"
            disabled={blockedByRole || !sourceId}
            aria-expanded={open}
            onClick={onToggleOpen}
          >
            <Plus size={14} />
            {open ? 'Скрыть' : 'Выбрать'}
          </button>
        </div>
      </div>

      {blockedByRole && (
        <p className="mt-2 rounded-md bg-amber-50 px-3 py-2 text-xs text-amber-800 dark:bg-amber-500/10 dark:text-amber-300">
          Вид содержит учётные данные точки доступа: правка доступна только администратору и требует
          подтверждения при сохранении.
        </p>
      )}

      <p className="mt-2 text-xs text-gray-500">{STRATEGY_HINT[strategy]}</p>

      {open && (
        <div className="mt-3 space-y-2">
          <input
            type="search"
            className="w-full rounded-lg border border-border-strong bg-surface px-3 py-1.5 text-sm"
            placeholder="Поиск по элементам конфигурации"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
          />
          {isLoading ? (
            <p className="text-xs text-gray-500">Загрузка…</p>
          ) : entries.length === 0 ? (
            <p className="text-xs text-gray-500">В выбранной конфигурации нет элементов этого вида.</p>
          ) : (
            <ul className="max-h-64 space-y-1 overflow-auto">
              {entries.map((item) => (
                <li key={item.itemKey}>
                  <label className="flex items-start gap-2 rounded px-2 py-1 text-sm hover:bg-gray-50">
                    <input
                      type="checkbox"
                      className="mt-0.5 h-4 w-4 rounded border-gray-300"
                      checked={selectedKeys.has(item.itemKey)}
                      onChange={() => toggle(item.itemKey)}
                    />
                    <span className="min-w-0">
                      <span className="block truncate text-gray-800">{item.label}</span>
                      <span className="block truncate font-mono text-xs text-gray-500">
                        {item.itemKey}
                      </span>
                    </span>
                  </label>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      {selectedKeys.size > 0 && (
        <ul className="mt-3 space-y-1 border-t border-gray-100 pt-2">
          {[...selectedKeys].map((key) => (
            <li key={key} className="flex items-center justify-between gap-2 text-xs text-gray-600">
              <span className="truncate font-mono">{key}</span>
              <button
                type="button"
                aria-label={`Убрать ${key}`}
                className="text-gray-400 hover:text-red-600"
                onClick={() => remove(key)}
              >
                <Trash2 size={13} />
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
