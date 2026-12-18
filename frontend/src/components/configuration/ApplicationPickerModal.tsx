import { useId, useMemo, useState } from 'react';
import { PackagePlus, Upload, X } from 'lucide-react';
import toast from 'react-hot-toast';
import {
  useCreateApplication,
  useCreateApplicationVersion,
  useUpdateApplication,
  type Application,
} from '../../api/applications';
import { uploadApkInfo } from '../../api/files';
import type { ApplicationArchType } from '../../types';
import { getApiErrorMessage } from '../../utils/apiError';
import { useModalDialog } from '../../hooks/useModalDialog';
import { onEnterSubmit } from '../../utils/keyboard';

/**
 * Диалог выбора приложений из каталога сервера («загруженные» приложения: записи,
 * созданные загрузкой APK на странице «Приложения», и системные записи из инвентаря V41).
 *
 * Зачем: раньше приложение можно было добавить в конфигурацию только со страницы
 * «Приложения» (кнопка «Привязать к конфигурациям»). Теперь это делается прямо в форме
 * конфигурации — выбранные записи попадают в состояние формы, а привязку фиксирует
 * сохранение конфигурации (поле `applications` — полная замена списка).
 *
 * Уже добавленные приложения в списке не показываются: повторное добавление — no-op,
 * и «пустой» выбор выглядел бы как ошибка.
 */
export interface ApplicationPickerModalProps {
  /** Каталог приложений сервера (`GET /api/applications`). */
  applications: Application[];
  /** `id` приложений, уже добавленных в конфигурацию (исключаются из выбора). */
  attachedIds: Set<string>;
  /** Добавить выбранные приложения в форму конфигурации. */
  onAdd: (applications: Application[]) => void;
  /** Закрыть диалог. */
  onClose: () => void;
}

/** Варианты архитектуры APK (совпадают с `ApplicationArchType` и каталогом сервера). */
const ARCH_OPTIONS: { value: ApplicationArchType; label: string }[] = [
  { value: 'universal', label: 'Универсальный' },
  { value: 'arm64', label: 'ARM64 (arm64-v8a)' },
  { value: 'armeabi', label: 'ARM (armeabi-v7a)' },
  { value: 'x86', label: 'x86' },
  { value: 'x86_64', label: 'x86_64' },
];

export default function ApplicationPickerModal({
  applications,
  attachedIds,
  onAdd,
  onClose,
}: ApplicationPickerModalProps) {
  const titleId = useId();
  const counterId = useId();
  // «Светлый откат» допустим: операция не разрушающая (до «Добавить» ничего не сохранено).
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose, true, true);

  const [search, setSearch] = useState('');
  const [selected, setSelected] = useState<Set<string>>(new Set());

  // Загрузка нового APK прямо из диалога: создаёт запись каталога (и версию) либо
  // добавляет новую версию уже существующему приложению.
  const [pendingFile, setPendingFile] = useState<File | null>(null);
  const [uploadArch, setUploadArch] = useState<ApplicationArchType>('universal');
  const [uploading, setUploading] = useState(false);
  const [progress, setProgress] = useState(0);

  const createApp = useCreateApplication();
  const createVersion = useCreateApplicationVersion();
  const updateApp = useUpdateApplication();

  const available = useMemo(
    () => applications.filter((app) => !attachedIds.has(String(app.id))),
    [applications, attachedIds],
  );

  const query = search.trim().toLowerCase();
  const filtered = useMemo(() => {
    if (!query) return available;
    return available.filter(
      (app) =>
        (app.name ?? '').toLowerCase().includes(query) ||
        (app.packageName ?? '').toLowerCase().includes(query),
    );
  }, [available, query]);

  const toggle = (id: string) => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const allFilteredSelected = filtered.length > 0 && filtered.every((app) => selected.has(String(app.id)));

  const toggleAllFiltered = () => {
    setSelected((prev) => {
      const next = new Set(prev);
      if (allFilteredSelected) filtered.forEach((app) => next.delete(String(app.id)));
      else filtered.forEach((app) => next.add(String(app.id)));
      return next;
    });
  };

  const handleAdd = () => {
    if (selected.size === 0) return;
    onAdd(available.filter((app) => selected.has(String(app.id))));
    onClose();
  };

  /**
   * Загружает APK и сразу добавляет приложение в конфигурацию.
   *
   * Если пакет уже есть в каталоге — создаётся **новая версия** существующего приложения
   * (`POST /api/applications/{id}/versions`), иначе — новая запись каталога с `apkUrl`
   * (backend сам создаёт её первую версию, см. `ApplicationService.createApplication`).
   * В обоих случаях в колонке «Версия» появляется загруженная сборка.
   */
  const handleUploadAndAdd = async () => {
    if (!pendingFile) {
      toast.error('Выберите APK-файл');
      return;
    }
    setUploading(true);
    setProgress(0);
    try {
      const info = await uploadApkInfo(pendingFile, (p) => setProgress(p.percent));
      const existing = applications.find((a) => a.packageName === info.packageName);
      const title = info.name || info.packageName || 'приложение';

      if (existing) {
        await createVersion.mutateAsync({
          appId: existing.id,
          payload: {
            version: info.version || '1',
            versionCode: info.versionCode,
            url: info.url,
            archType: uploadArch,
            checksum: info.checksum,
            fileSize: info.fileSize,
            deprecated: false,
          },
        });
        const alreadyAttached = attachedIds.has(String(existing.id));
        if (!alreadyAttached) onAdd([existing]);
        toast.success(
          alreadyAttached
            ? `Новая версия добавлена: ${title}`
            : `Версия добавлена, приложение «${title}» добавлено в конфигурацию`,
        );
      } else {
        const created = await createApp.mutateAsync({
          packageName: info.packageName ?? '',
          name: info.name || info.packageName || 'Без названия',
          version: info.version ?? '',
          versionCode: info.versionCode ?? 0,
          apkUrl: info.url,
          iconUrl: '',
          systemApp: false,
          showIcon: true,
          runAfterInstall: false,
          runAtBoot: false,
          archType: uploadArch,
          signatureChecksum: info.signatureChecksum ?? '',
        });
        onAdd([created]);
        toast.success(`APK загружен: «${created.name}» добавлено в конфигурацию`);
      }
      setPendingFile(null);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось загрузить APK'));
    } finally {
      setUploading(false);
      setProgress(0);
    }
  };

  /**
   * Меняет архитектуру приложения в каталоге. Это свойство **записи каталога**
   * (влияет на все конфигурации), поэтому изменение подтверждается тостом.
   */
  const changeArch = async (app: Application, archType: ApplicationArchType) => {
    try {
      await updateApp.mutateAsync({
        id: app.id,
        data: {
          packageName: app.packageName,
          name: app.name,
          version: app.version ?? '',
          versionCode: app.versionCode ?? 0,
          apkUrl: app.apkUrl ?? '',
          iconUrl: app.iconUrl ?? '',
          systemApp: app.systemApp,
          showIcon: app.showIcon,
          runAfterInstall: app.runAfterInstall,
          runAtBoot: app.runAtBoot,
          archType,
          signatureChecksum: app.signatureChecksum ?? '',
        },
      });
      toast.success('Архитектура обновлена в каталоге');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось изменить архитектуру'));
    }
  };

  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-3xl" aria-labelledby={titleId}>
      <div className="bg-surface rounded-2xl shadow-2xl max-h-[calc(100dvh-2rem)] flex flex-col">
        <div className="flex items-center justify-between gap-3 px-4 py-4 border-b border-border flex-shrink-0 sm:px-6">
          <div className="min-w-0">
            <h2 id={titleId} className="text-lg font-semibold text-gray-900">
              Добавить приложения из каталога
            </h2>
            <p className="text-xs text-gray-500 mt-0.5">
              Загруженные приложения сервера. Привязка закрепится при сохранении конфигурации.
            </p>
          </div>
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            aria-label="Закрыть"
            className="touch-target p-1 hover:bg-gray-100 rounded flex-shrink-0"
          >
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <div className="flex-1 min-h-0 overflow-auto p-4 space-y-4 sm:p-6">
          <div className="flex flex-wrap items-center gap-3">
            <input
              type="search"
              value={search}
              autoFocus
              placeholder="Поиск по названию или пакету..."
              aria-label="Поиск приложений в каталоге"
              aria-describedby={counterId}
              autoComplete="off"
              onChange={(e) => setSearch(e.target.value)}
              // Enter ничего не отправляет: фильтрация «живая» (`ime-safe-enter-submit`).
              onKeyDown={(e) => onEnterSubmit(e, () => undefined)}
              className="flex-1 min-w-[12rem] rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
            />
            {search && (
              <button
                type="button"
                onClick={() => setSearch('')}
                className="border border-border-strong text-gray-700 rounded-lg px-4 py-2.5 font-medium transition-colors hover:bg-gray-50"
              >
                Сбросить
              </button>
            )}
            <span id={counterId} className="text-xs text-gray-500">
              выбрано {selected.size} · доступно {filtered.length} из {available.length}
            </span>
          </div>

          <details className="rounded-lg border border-border bg-gray-50">
            <summary className="cursor-pointer select-none px-4 py-3 text-sm font-medium text-gray-800">
              Загрузить новый APK
            </summary>
            <div className="px-4 pb-4 pt-1 space-y-3">
              <p className="text-xs text-gray-500">
                Файл загрузится на сервер, метаданные распознаются из APK. Если пакет уже есть
                в каталоге — добавится новая версия, иначе создастся новая запись.
              </p>
              <div className="flex flex-wrap items-end gap-3">
                <label className="text-sm text-gray-700">
                  <span className="block mb-1">APK-файл</span>
                  <input
                    type="file"
                    accept=".apk,application/vnd.android.package-archive"
                    disabled={uploading}
                    onChange={(e) => setPendingFile(e.target.files?.[0] ?? null)}
                    className="block w-full text-sm file:mr-3 file:rounded-lg file:border-0 file:bg-indigo-600 file:px-3 file:py-2 file:text-sm file:font-medium file:text-white hover:file:bg-indigo-700"
                  />
                </label>
                <label className="text-sm text-gray-700">
                  <span className="block mb-1">Архитектура</span>
                  <select
                    value={uploadArch}
                    onChange={(e) => setUploadArch(e.target.value as ApplicationArchType)}
                    disabled={uploading}
                    className="rounded-lg border border-border-strong px-3 py-2 text-sm bg-surface"
                  >
                    {ARCH_OPTIONS.map((opt) => (
                      <option key={opt.value} value={opt.value}>
                        {opt.label}
                      </option>
                    ))}
                  </select>
                </label>
                <button
                  type="button"
                  onClick={handleUploadAndAdd}
                  disabled={uploading || !pendingFile}
                  className="inline-flex items-center gap-2 rounded-lg px-4 py-2 text-sm font-medium bg-indigo-600 text-white hover:bg-indigo-700 disabled:opacity-60"
                >
                  <Upload className="h-4 w-4" />
                  {uploading ? 'Загрузка…' : 'Загрузить и добавить'}
                </button>
              </div>
              {uploading && (
                <div>
                  {/* Нативный <progress>: скринридер объявляет значение (гайд `progress`).
                      Стилизуем только accent-color — background/border отключают штатный вид. */}
                  <progress
                    className="w-full accent-indigo-600"
                    value={progress}
                    max={100}
                    aria-label="Загрузка APK"
                  />
                  <p className="text-xs text-gray-500 mt-1">
                    {progress >= 100 ? 'Сервер разбирает APK…' : `Передано ${progress}%`}
                  </p>
                </div>
              )}
            </div>
          </details>

          {available.length === 0 ? (
            <div className="px-6 py-10 text-center text-gray-500 border rounded-lg border-border">
              Все приложения каталога уже добавлены в конфигурацию.
            </div>
          ) : filtered.length === 0 ? (
            <div className="px-6 py-10 text-center text-gray-500 border rounded-lg border-border">
              Ничего не найдено по запросу «{search}»
            </div>
          ) : (
            <div
              role="region"
              aria-label="Приложения каталога"
              tabIndex={0}
              className="rt-wrap"
            >
                              <div className="rt-scroll">
<table className="rt min-w-full divide-y divide-border">
                <caption className="sr-only">Приложения каталога</caption>
                <thead className="bg-gray-50">
                  <tr>
                    <th scope="col" className="px-3 py-3 text-left w-10">
                      <input
                        type="checkbox"
                        checked={allFilteredSelected}
                        onChange={toggleAllFiltered}
                        aria-label="Выбрать все найденные"
                      />
                    </th>
                    <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">
                      Приложение
                    </th>
                    <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">
                      Пакет
                    </th>
                    <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">
                      Архитектура
                    </th>
                    <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">
                      Версия
                    </th>
                  </tr>
                </thead>
                <tbody className="bg-surface divide-y divide-border">
                  {filtered.map((app) => {
                    const id = String(app.id);
                    return (
                      <tr key={id} className="hover:bg-gray-50 transition-colors">
                        <td data-label="Выбрать" className="px-3 py-4">
                          <input
                            type="checkbox"
                            checked={selected.has(id)}
                            onChange={() => toggle(id)}
                            aria-label={`Выбрать ${app.name || app.packageName}`}
                          />
                        </td>
                        <td data-label="Приложение" className="px-3 py-4 text-sm text-gray-900">
                          <span className="flex flex-wrap items-center gap-2">
                            {app.name || app.packageName}
                            {app.systemApp && (
                              <span className="inline-flex items-center text-xs text-indigo-700 bg-indigo-50 dark:bg-indigo-500/10 dark:text-indigo-300 rounded px-1.5 py-0.5">
                                системное
                              </span>
                            )}
                            {!app.apkUrl && (
                              <span
                                className="inline-flex items-center text-xs text-amber-800 bg-amber-50 dark:bg-amber-500/10 dark:text-amber-300 rounded px-1.5 py-0.5"
                                title="Файл APK не загружен: приложение будет только разрешено в конфигурации, установки не будет."
                              >
                                без APK
                              </span>
                            )}
                          </span>
                        </td>
                        <td data-label="Пакет" className="px-3 py-4 font-mono text-xs text-gray-600">{app.packageName}</td>
                        <td data-label="Архитектура" className="px-3 py-4">
                          <select
                            value={app.archType ?? ''}
                            onChange={(e) => changeArch(app, e.target.value as ApplicationArchType)}
                            aria-label={`Архитектура для ${app.name || app.packageName}`}
                            title="Архитектура приложения в каталоге — влияет на все конфигурации"
                            className="w-full rounded-md border-border-strong text-xs border px-1.5 py-1.5 bg-surface"
                          >
                            {!app.archType && <option value="">не задана</option>}
                            {ARCH_OPTIONS.map((opt) => (
                              <option key={opt.value} value={opt.value}>
                                {opt.label}
                              </option>
                            ))}
                          </select>
                        </td>
                        <td data-label="Версия" className="px-3 py-4 text-xs text-gray-600">{app.version || '—'}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
                </div>
            </div>
          )}
        </div>


        <div className="flex items-center justify-end gap-3 px-4 py-4 border-t border-border flex-shrink-0 sm:px-6">
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            className="px-4 py-2 border border-border-strong text-gray-700 rounded-lg font-medium hover:bg-gray-50"
          >
            Отмена
          </button>
          <button
            type="button"
            onClick={handleAdd}
            disabled={selected.size === 0}
            className="inline-flex items-center gap-2 px-4 py-2 bg-indigo-600 text-white rounded-lg font-medium hover:bg-indigo-700 disabled:opacity-60"
          >
            <PackagePlus className="h-4 w-4" />
            Добавить ({selected.size})
          </button>
        </div>
      </div>
    </dialog>
  );
}

