import { useId, useState } from 'react';
import {
  useBundles,
  useBundle,
  useCreateBundle,
  useUpdateBundle,
  useDeleteBundle,
  useApplyBundle,
} from '../api/bundles';
import { useApplications } from '../api/applications';
import { useConfigurations } from '../api/configurations';
import { Plus, Edit, Trash2, Send, Layers, Search } from 'lucide-react';
import toast from 'react-hot-toast';
import type {
  AppBundle,
  AppBundleItemRequest,
  AppBundleRequest,
  ApplyBundleStrategy,
} from '../types';
import { getApiErrorMessage } from '../utils/apiError';
import { useModalDialog } from '../hooks/useModalDialog';
import Collapsible from '../components/ui/Collapsible';

/**
 * Черновой элемент пакета в форме редактора (перед сохранением).
 *
 * <p>Поля `sortOrder`/`keycode`/`bottom`/`longtap`/`iconText`/`iconUrl` форма не редактирует,
 * но обязана **сохранять при правке**: они приходят из пакета, созданного из конфигурации
 * (`from-configuration`). Без них сохранение правки молча обнулило бы эти настройки.
 */
interface DraftItem {
  applicationId: string;
  packageName: string;
  appName: string;
  versionId: number | null;
  remove: boolean;
  showIcon: boolean;
  hidden: boolean;
  sortOrder: number | null;
  keycode: number | null;
  bottom: boolean;
  longtap: boolean;
  iconText: string | null;
  iconUrl: string | null;
}

/**
 * Страница «Пакеты приложений»: именованные наборы приложений каталога, применяемые к
 * конфигурациям одним действием.
 *
 * <p>Пакет — шаблон состава (не профиль-переопределение): при применении сервер разворачивает
 * его элементы в обычные строки конфигурации.
 */
export default function AppBundles() {
  const [search, setSearch] = useState('');
  const { data: bundles, isLoading } = useBundles(search);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editingBundle, setEditingBundle] = useState<AppBundle | null>(null);
  const [applyTarget, setApplyTarget] = useState<AppBundle | null>(null);

  const deleteBundle = useDeleteBundle();

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Пакеты приложений</h1>
          <p className="mt-2 text-sm text-gray-600">
            Именованные наборы приложений: применяйте их к конфигурациям одним действием
          </p>
        </div>
        <button
          onClick={() => {
            setEditingBundle(null);
            setEditorOpen(true);
          }}
          className="bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center justify-center"
        >
          <Plus className="w-5 h-5 mr-2" /> Новый пакет
        </button>
      </div>

      <div className="bg-surface rounded-xl shadow-sm border border-border p-6">
        <Collapsible embedded title="Поиск" icon={Search} persistKey="bundles-toolbar" className="mb-4" defaultOpen>
          <input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Поиск по названию или описанию…"
            aria-label="Поиск пакетов"
            autoComplete="off"
            spellCheck={false}
            className="rounded-lg border border-border-strong bg-surface shadow-sm focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20 px-4 py-2 text-sm w-full sm:w-96"
          />
        </Collapsible>

        {isLoading ? (
          <div className="text-gray-500 py-8 text-center">Загрузка…</div>
        ) : !bundles || bundles.length === 0 ? (
          <div className="text-center py-12 text-gray-500">
            <Layers className="w-10 h-10 mx-auto mb-3 text-gray-400" />
            Пакетов пока нет. Создайте пакет, чтобы назначать наборы приложений сразу.
          </div>
        ) : (
          <div className="rt-wrap">
            <div className="rt-scroll">
              <table className="rt min-w-full divide-y divide-border">
                <caption className="sr-only">Пакеты приложений</caption>
                <thead className="bg-gray-50">
                  <tr>
                    <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Название</th>
                    <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Описание</th>
                    <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Приложений</th>
                    <th scope="col" className="px-6 py-3 text-right text-xs font-semibold text-gray-600 uppercase tracking-wider">Действия</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {bundles.map((b) => (
                    <tr key={b.id} className="group hover:bg-gray-50 transition-colors">
                      <td data-label="Название" className="px-6 py-4 text-sm font-medium text-gray-900">{b.name}</td>
                      <td data-label="Описание" className="px-6 py-4 text-sm text-gray-500">{b.description || '—'}</td>
                      <td data-label="Приложений" className="px-6 py-4 text-sm text-gray-500">{b.itemCount}</td>
                      <td className="px-6 py-4 whitespace-nowrap rt-actions">
                        <div className="row-actions flex items-center justify-end gap-1">
                          <button
                            onClick={() => { setEditingBundle(b); setEditorOpen(true); }}
                            className="row-action row-action-edit touch-target"
                            title="Редактировать"
                            aria-label={`Редактировать ${b.name}`}
                          >
                            <Edit className="w-4 h-4" />
                          </button>
                          <button
                            onClick={() => setApplyTarget(b)}
                            className="row-action row-action-link touch-target"
                            title="Применить к конфигурациям"
                            aria-label={`Применить ${b.name}`}
                          >
                            <Send className="w-4 h-4" />
                          </button>
                          <button
                            onClick={async () => {
                              if (!window.confirm(`Удалить пакет «${b.name}»? Конфигурации не изменятся.`)) return;
                              try {
                                await deleteBundle.mutateAsync(b.id);
                                toast.success('Пакет удалён');
                              } catch (err) {
                                toast.error(getApiErrorMessage(err, 'Ошибка удаления'));
                              }
                            }}
                            className="row-action row-action-delete touch-target"
                            title="Удалить"
                            aria-label={`Удалить ${b.name}`}
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </div>

      {editorOpen && (
        <BundleEditor bundle={editingBundle} onClose={() => setEditorOpen(false)} />
      )}

      {applyTarget && (
        <ApplyBundleDialog bundle={applyTarget} onClose={() => setApplyTarget(null)} />
      )}
    </div>
  );
}

// ============================================================================
// BundleEditor — загрузка полного пакета (состав) + форма
// ============================================================================

/**
 * Обёртка редактора. Список `GET /api/bundles` намеренно отдаёт пакеты **без состава**
 * (только `itemCount`), поэтому «Редактировать» из списка не должно открывать форму с
 * пустым составом — иначе сохранение затрёт элементы пакета. Здесь догружаем полный
 * пакет (`GET /api/bundles/{id}`) и монтируем форму только с готовыми данными.
 */
function BundleEditor({ bundle, onClose }: { bundle: AppBundle | null; onClose: () => void }) {
  // Новый пакет — состава нет, форма сразу с пустым списком.
  if (!bundle) {
    return <BundleEditorForm bundle={null} onClose={onClose} />;
  }
  return <BundleEditorLoader bundleId={bundle.id} onClose={onClose} />;
}

function BundleEditorLoader({ bundleId, onClose }: { bundleId: string; onClose: () => void }) {
  const { data: bundle, isLoading, isError } = useBundle(bundleId);
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose, true, true);

  if (!bundle || isLoading) {
    return (
      <dialog ref={dialogRef} className="modal-dialog max-w-3xl w-full" aria-labelledby={titleId} closedby="any">
        <div className="bg-surface rounded-xl p-6">
          <h2 id={titleId} className="text-xl font-bold mb-2">Редактирование пакета</h2>
          <p className="text-sm text-gray-500">{isError ? 'Не удалось загрузить состав пакета.' : 'Загрузка состава…'}</p>
        </div>
      </dialog>
    );
  }

  // Форма инициализируется данными в useState — пересоздаётся при смене пакета через key.
  return <BundleEditorForm bundle={bundle} onClose={onClose} />;
}

// ============================================================================
// BundleEditorForm — создание/редактирование пакета
// ============================================================================

function BundleEditorForm({ bundle, onClose }: { bundle: AppBundle | null; onClose: () => void }) {
  const { data: apps } = useApplications();
  const createBundle = useCreateBundle();
  const updateBundle = useUpdateBundle();

  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose, true, true);

  const [name, setName] = useState(bundle?.name ?? '');
  const [description, setDescription] = useState(bundle?.description ?? '');
  const [items, setItems] = useState<DraftItem[]>(
    (bundle?.items ?? []).map((it) => ({
      applicationId: it.applicationId,
      packageName: it.packageName,
      appName: it.appName,
      versionId: it.versionId ?? null,
      remove: it.remove,
      showIcon: it.showIcon,
      hidden: it.hidden,
      sortOrder: it.sortOrder ?? null,
      keycode: it.keycode ?? null,
      bottom: it.bottom ?? false,
      longtap: it.longtap ?? false,
      iconText: it.iconText ?? null,
      iconUrl: it.iconUrl ?? null,
    })),
  );
  const [appSearch, setAppSearch] = useState('');

  // Приложения, ещё не добавленные в пакет — кандидаты для добавления.
  const availableApps = (apps ?? []).filter(
    (a) => !items.some((i) => i.applicationId === a.id),
  );
  const filteredAvailable = appSearch
    ? availableApps.filter(
        (a) =>
          a.name.toLowerCase().includes(appSearch.toLowerCase()) ||
          a.packageName.toLowerCase().includes(appSearch.toLowerCase()),
      )
    : availableApps;

  const addItem = (id: string, packageName: string, appName: string) => {
    setItems((prev) => [
      ...prev,
      {
        applicationId: id,
        packageName,
        appName,
        versionId: null,
        remove: false,
        showIcon: true,
        hidden: false,
        sortOrder: null,
        keycode: null,
        bottom: false,
        longtap: false,
        iconText: null,
        iconUrl: null,
      },
    ]);
  };
  const removeItem = (id: string) =>
    setItems((prev) => prev.filter((i) => i.applicationId !== id));

  const handleSave = async () => {
    if (!name.trim()) {
      toast.error('Укажите название пакета');
      return;
    }
    if (items.length === 0) {
      toast.error('Добавьте хотя бы одно приложение');
      return;
    }
    const payload: AppBundleRequest = {
      name: name.trim(),
      description: description.trim() || null,
      items: items.map<AppBundleItemRequest>((i) => ({
        applicationId: i.applicationId,
        versionId: i.versionId,
        remove: i.remove,
        showIcon: i.showIcon,
        hidden: i.hidden,
        // Переносим и поля, которые форма не редактирует (из пакета «из конфигурации»):
        // иначе правка молча обнулила бы порядок/горячую клавишу/название ярлыка/картинку.
        // `sortOrder`/`keycode` — обёртки `number | undefined`: null означает «не задано».
        sortOrder: i.sortOrder ?? undefined,
        keycode: i.keycode ?? undefined,
        bottom: i.bottom,
        longtap: i.longtap,
        iconText: i.iconText,
        iconUrl: i.iconUrl,
      })),
    };
    try {
      if (bundle) {
        await updateBundle.mutateAsync({ id: bundle.id, payload });
        toast.success('Пакет сохранён');
      } else {
        await createBundle.mutateAsync(payload);
        toast.success('Пакет создан');
      }
      onClose();
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка сохранения'));
    }
  };

  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-3xl w-full" aria-labelledby={titleId} closedby="any">
      <div className="bg-surface rounded-xl p-6 max-h-[90vh] overflow-auto">
        <h2 id={titleId} className="text-xl font-bold mb-4">
          {bundle ? `Редактирование пакета «${bundle.name}»` : 'Новый пакет приложений'}
        </h2>

        <div className="space-y-4">
          <div>
            <label htmlFor={`${titleId}-name`} className="block text-sm font-medium text-gray-700 mb-1">Название *</label>
            <input
              id={`${titleId}-name`}
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="Например, Базовый набор киоска"
              className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5 bg-surface"
            />
          </div>
          <div>
            <label htmlFor={`${titleId}-desc`} className="block text-sm font-medium text-gray-700 mb-1">Описание</label>
            <input
              id={`${titleId}-desc`}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Необязательно"
              className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5 bg-surface"
            />
          </div>

          {/* ==== Состав пакета ==== */}
          <div className="border rounded-lg p-4">
            <h3 className="text-sm font-semibold text-gray-800 mb-2">Состав пакета ({items.length})</h3>
            {items.length === 0 ? (
              <p className="text-sm text-gray-500">Приложений пока нет — добавьте из каталога ниже.</p>
            ) : (
              <ul className="divide-y divide-border">
                {items.map((it) => (
                  <li key={it.applicationId} className="py-2 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2">
                    <div className="min-w-0">
                      <div className="text-sm font-medium text-gray-900 truncate">{it.appName}</div>
                      <div className="text-xs text-gray-500 truncate">{it.packageName}</div>
                    </div>
                    <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
                      <label className="flex items-center gap-1 text-xs">
                        <input type="checkbox" checked={it.showIcon} onChange={(e) => setItems((prev) => prev.map((x) => x.applicationId === it.applicationId ? { ...x, showIcon: e.target.checked } : x))} />
                        <span>Ярлык</span>
                      </label>
                      <label className="flex items-center gap-1 text-xs">
                        <input type="checkbox" checked={it.hidden} onChange={(e) => setItems((prev) => prev.map((x) => x.applicationId === it.applicationId ? { ...x, hidden: e.target.checked } : x))} />
                        <span>Скрыть</span>
                      </label>
                      <button
                        onClick={() => removeItem(it.applicationId)}
                        className="text-xs text-red-600 hover:text-red-700"
                      >
                        Убрать
                      </button>
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </div>

          {/* ==== Добавление приложений ==== */}
          <div className="border rounded-lg p-4">
            <h3 className="text-sm font-semibold text-gray-800 mb-2">Добавить приложения</h3>
            <input
              type="search"
              value={appSearch}
              onChange={(e) => setAppSearch(e.target.value)}
              placeholder="Поиск по названию или пакету…"
              aria-label="Поиск приложений каталога"
              className="mb-3 block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-3 py-2 bg-surface"
            />
            {filteredAvailable.length === 0 ? (
              <p className="text-sm text-gray-500">Нет доступных приложений.</p>
            ) : (
              <ul className="max-h-48 overflow-auto divide-y divide-border">
                {filteredAvailable.map((a) => (
                  <li key={a.id} className="py-1.5 flex items-center justify-between gap-2">
                    <div className="min-w-0">
                      <span className="text-sm text-gray-900 truncate">{a.name}</span>
                      <span className="text-xs text-gray-500 ml-2">{a.packageName}</span>
                    </div>
                    <button
                      onClick={() => addItem(a.id, a.packageName, a.name)}
                      className="text-xs text-indigo-600 hover:text-indigo-700 whitespace-nowrap"
                    >
                      + Добавить
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>

        <div className="flex justify-end space-x-2 pt-4">
          <button onClick={onClose} className="px-4 py-2 border rounded-lg hover:bg-gray-50">Отмена</button>
          <button onClick={handleSave} className="px-4 py-2 bg-indigo-600 text-white rounded-lg">Сохранить</button>
        </div>
      </div>
    </dialog>
  );
}

// ============================================================================
// ApplyBundleDialog — применение пакета к конфигурациям
// ============================================================================

function ApplyBundleDialog({ bundle, onClose }: { bundle: AppBundle; onClose: () => void }) {
  const { data: configurations } = useConfigurations();
  const applyBundle = useApplyBundle();

  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose, true, true);

  const [selected, setSelected] = useState<string[]>([]);
  const [strategy, setStrategy] = useState<ApplyBundleStrategy>('ADD');

  const toggle = (id: string) =>
    setSelected((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));

  const handleApply = async () => {
    if (selected.length === 0) {
      toast.error('Выберите хотя бы одну конфигурацию');
      return;
    }
    if (
      strategy === 'REPLACE' &&
      !window.confirm(
        'Полная замена состава: текущие приложения выбранных конфигураций будут удалены и заменены составом пакета. Продолжить?',
      )
    ) {
      return;
    }
    try {
      const result = await applyBundle.mutateAsync({
        id: bundle.id,
        request: { configurationIds: selected, strategy },
      });
      toast.success(
        `Применено к ${result.configurations} конфигурации(ям): добавлено ${result.added}, снято ${result.removed}`,
      );
      onClose();
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка применения'));
    }
  };

  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-2xl w-full" aria-labelledby={titleId} closedby="any">
      <div className="bg-surface rounded-xl p-6 max-h-[90vh] overflow-auto">
        <h2 id={titleId} className="text-xl font-bold mb-1">Применить пакет «{bundle.name}»</h2>
        <p className="text-sm text-gray-600 mb-4">
          В пакете {bundle.itemCount} приложени(й). Выберите конфигурации, к которым его применить.
        </p>

        <div className="mb-4">
          <span className="block text-sm font-medium text-gray-700 mb-2">Стратегия</span>
          <div className="flex flex-wrap gap-x-6 gap-y-2">
            <label className="flex items-center gap-2">
              <input type="radio" name={`strategy-${titleId}`} checked={strategy === 'ADD'} onChange={() => setStrategy('ADD')} />
              <span className="text-sm">Добавить (не трогать прочие приложения)</span>
            </label>
            <label className="flex items-center gap-2">
              <input type="radio" name={`strategy-${titleId}`} checked={strategy === 'REPLACE'} onChange={() => setStrategy('REPLACE')} />
              <span className="text-sm">Заменить состав целиком</span>
            </label>
          </div>
        </div>

        <div className="space-y-2">
          {(configurations ?? []).map((cfg) => (
            <label key={cfg.id} className="flex items-center gap-2 border rounded-lg p-3 cursor-pointer">
              <input type="checkbox" checked={selected.includes(cfg.id)} onChange={() => toggle(cfg.id)} />
              <span className="text-sm break-words">{cfg.name}</span>
            </label>
          ))}
          {(configurations ?? []).length === 0 && (
            <p className="text-sm text-gray-500">Конфигураций нет.</p>
          )}
        </div>

        <div className="flex justify-end space-x-2 pt-4">
          <button onClick={onClose} className="px-4 py-2 border rounded-lg hover:bg-gray-50">Отмена</button>
          <button onClick={handleApply} className="px-4 py-2 bg-indigo-600 text-white rounded-lg">Применить</button>
        </div>
      </div>
    </dialog>
  );
}
