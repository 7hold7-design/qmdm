import { useRef, useState } from 'react';
import { FileUp, FlaskConical, Sparkles, X } from 'lucide-react';
import toast from 'react-hot-toast';
import { useConfigurations } from '../../api/configurations';
import {
  useApplyProfileTemplate,
  useExportProfile,
  useImportProfile,
  useProfileTemplates,
  useProfiles,
  useSimulateProfiles,
} from '../../api/profiles';
import { useModalDialog } from '../../hooks/useModalDialog';
import { getApiErrorMessage } from '../../utils/apiError';
import type { DeviceProfile, ProfileImportRequest, ProfileSimulation } from '../../types';

interface ProfileToolsPanelProps {
  /** Право записи: без него шаблоны и импорт недоступны (сервер вернёт 403). */
  canWrite: boolean;
  /** Роль ADMIN: шаблон с опасными полями создаётся только с подтверждением. */
  isAdmin: boolean;
}

/**
 * Инструменты профилей: готовые шаблоны, перенос между контурами (выгрузка/загрузка) и
 * «симулятор результата».
 *
 * <p>Симулятор отвечает на вопрос «что получат устройства, если назначить эти профили» <b>до</b>
 * изменения данных: сервер считает результат тем же резолвером и тем же слиянием коллекций, что и
 * при выдаче конфигурации, поэтому расхождение исключено конструктивно.
 */
export default function ProfileToolsPanel({ canWrite, isAdmin }: ProfileToolsPanelProps) {
  const { data: templates } = useProfileTemplates();
  const { data: profiles } = useProfiles();
  const { data: configurations } = useConfigurations();
  const applyTemplate = useApplyProfileTemplate();
  const importProfile = useImportProfile();
  const exportProfile = useExportProfile();
  const simulate = useSimulateProfiles();

  const [dialog, setDialog] = useState<'templates' | 'import' | 'simulate' | null>(null);
  const [fileError, setFileError] = useState<string | null>(null);
  const [overwrite, setOverwrite] = useState(false);
  const [simulation, setSimulation] = useState<ProfileSimulation | null>(null);
  const [simulationConfig, setSimulationConfig] = useState('');
  const [simulationProfiles, setSimulationProfiles] = useState<string[]>([]);
  const fileRef = useRef<HTMLInputElement | null>(null);

  const download = (profile: DeviceProfile) => {
    exportProfile.mutate(profile.id, {
      onSuccess: (data) => {
        // Файл собирается на клиенте: сервер отдаёт JSON (данных мало, форма читаема человеком).
        const url = URL.createObjectURL(
          new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }),
        );
        const link = document.createElement('a');
        link.href = url;
        link.download = `profile-${profile.name}.json`;
        link.click();
        URL.revokeObjectURL(url);
        toast.success('Профиль выгружен');
      },
      onError: (error) => toast.error(getApiErrorMessage(error, 'Не удалось выгрузить профиль')),
    });
  };

  const upload = async (file: File) => {
    setFileError(null);
    let parsed: ProfileImportRequest;
    try {
      parsed = JSON.parse(await file.text()) as ProfileImportRequest;
    } catch {
      setFileError('Файл повреждён: ожидается JSON-выгрузка профиля');
      return;
    }
    if (typeof parsed?.name !== 'string' || parsed.name.trim() === '') {
      setFileError('Файл не похож на выгрузку профиля: нет поля name');
      return;
    }
    importProfile.mutate(
      { ...parsed, overwrite },
      {
        onSuccess: (profile) => {
          toast.success(`Профиль «${profile.name}» импортирован`);
          setDialog(null);
        },
        onError: (error) =>
          toast.error(getApiErrorMessage(error, 'Не удалось импортировать профиль')),
      },
    );
  };

  return (
    <>
      <div className="flex flex-wrap gap-2">
        <button
          type="button"
          className="inline-flex items-center gap-2 rounded-lg border border-border px-3 py-2 text-sm text-gray-700 hover:bg-gray-50"
          onClick={() => setDialog('templates')}
        >
          <Sparkles size={16} />
          Из шаблона
        </button>
        <button
          type="button"
          disabled={!canWrite}
          className="inline-flex items-center gap-2 rounded-lg border border-border px-3 py-2 text-sm text-gray-700 hover:bg-gray-50 disabled:opacity-50"
          onClick={() => setDialog('import')}
        >
          <FileUp size={16} />
          Импорт
        </button>
        <button
          type="button"
          className="inline-flex items-center gap-2 rounded-lg border border-border px-3 py-2 text-sm text-gray-700 hover:bg-gray-50"
          onClick={() => {
            setSimulation(null);
            setDialog('simulate');
          }}
        >
          <FlaskConical size={16} />
          Проверить результат
        </button>
        <div className="inline-flex items-center gap-2 rounded-lg border border-border px-3 py-2 text-sm text-gray-700">
          <label htmlFor="export-profile" className="text-gray-500">
            Выгрузить:
          </label>
          <select
            id="export-profile"
            className="bg-transparent text-sm focus:outline-none"
            value=""
            onChange={(event) => {
              const chosen = (profiles ?? []).find((profile) => profile.id === event.target.value);
              if (chosen) {
                download(chosen);
              }
            }}
          >
            <option value="">выберите профиль…</option>
            {(profiles ?? []).map((profile) => (
              <option key={profile.id} value={profile.id}>
                {profile.name}
              </option>
            ))}
          </select>
        </div>
      </div>

      {dialog === 'templates' && (
        <TemplatesDialog
          templates={templates ?? []}
          canWrite={canWrite}
          isAdmin={isAdmin}
          saving={applyTemplate.isPending}
          onClose={() => setDialog(null)}
          onApply={(key, dangerous) =>
            applyTemplate.mutate(
              { key, confirmDangerous: dangerous },
              {
                onSuccess: (profile) => {
                  toast.success(`Создан профиль «${profile.name}»`);
                  setDialog(null);
                },
                onError: (error) =>
                  toast.error(getApiErrorMessage(error, 'Не удалось создать профиль')),
              },
            )
          }
        />
      )}

      {dialog === 'import' && (
        <ImportDialog
          overwrite={overwrite}
          fileError={fileError}
          fileRef={fileRef}
          saving={importProfile.isPending}
          onOverwrite={setOverwrite}
          onFile={upload}
          onClose={() => {
            setDialog(null);
            setFileError(null);
          }}
        />
      )}

      {dialog === 'simulate' && (
        <SimulateDialog
          profiles={profiles ?? []}
          configurations={configurations ?? []}
          selected={simulationProfiles}
          configurationId={simulationConfig}
          simulation={simulation}
          running={simulate.isPending}
          onConfiguration={setSimulationConfig}
          onToggleProfile={(id) =>
            setSimulationProfiles((previous) =>
              previous.includes(id)
                ? previous.filter((value) => value !== id)
                : [...previous, id],
            )
          }
          onRun={() =>
            simulate.mutate(
              { configurationId: simulationConfig || null, profileIds: simulationProfiles },
              {
                onSuccess: setSimulation,
                onError: (error) =>
                  toast.error(getApiErrorMessage(error, 'Не удалось рассчитать результат')),
              },
            )
          }
          onClose={() => setDialog(null)}
        />
      )}
    </>
  );
}

interface TemplateRow {
  key: string;
  name: string;
  description?: string | null;
  dangerous: boolean;
  settings: Record<string, string>;
}

interface TemplatesDialogProps {
  templates: TemplateRow[];
  canWrite: boolean;
  isAdmin: boolean;
  saving: boolean;
  onApply: (key: string, dangerous: boolean) => void;
  onClose: () => void;
}

/** Готовые профили: администратор не собирает типовую задачу вручную и не забывает поля. */
function TemplatesDialog({ templates, canWrite, isAdmin, saving, onApply, onClose }: TemplatesDialogProps) {
  const dialogRef = useModalDialog(onClose);
  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-2xl" aria-labelledby="profile-templates-title">
      {/* Раскладка как у модалок проекта: прозрачный `dialog` + карточка с шапкой, скролл-телом и
          футером. У `dialog.modal-dialog` в проекте `padding: 0`, поэтому отступы задаёт карточка —
          иначе содержимое «упиралось» в рамку. */}
      <div className="flex max-h-[calc(100dvh-2rem)] flex-col rounded-2xl bg-surface shadow-2xl">
        <div className="flex flex-shrink-0 items-center justify-between gap-3 border-b border-border px-4 py-4 sm:px-6">
          <div className="min-w-0">
            <h3 id="profile-templates-title" className="text-lg font-semibold text-gray-900">
              Профиль из шаблона
            </h3>
            <p className="mt-0.5 text-xs text-gray-500">
              Шаблон создаёт обычный профиль: поля потом можно править и назначать как обычно.
            </p>
          </div>
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            aria-label="Закрыть"
            className="touch-target flex-shrink-0 rounded p-1 hover:bg-gray-100"
          >
            <X className="h-5 w-5 text-gray-500" />
          </button>
        </div>

        <div className="min-h-0 flex-1 overflow-auto p-4 sm:p-6">
          <ul className="space-y-2">
            {templates.map((template) => (
              <li key={template.key} className="flex items-start justify-between gap-3 rounded-lg border border-border p-3">
                <div className="min-w-0">
                  <p className="text-sm font-medium text-gray-800">
                    {template.name}
                    {template.dangerous && (
                      <span className="ml-2 rounded-full bg-amber-100 px-2 py-0.5 text-xs text-amber-800 dark:bg-amber-500/10 dark:text-amber-300">
                        опасный
                      </span>
                    )}
                  </p>
                  <p className="text-xs text-gray-500">{template.description}</p>
                  <p className="mt-1 break-words font-mono text-xs text-gray-400">
                    {Object.keys(template.settings).join(', ')}
                  </p>
                </div>
                <button
                  type="button"
                  disabled={!canWrite || saving || (template.dangerous && !isAdmin)}
                  className="shrink-0 rounded-lg bg-indigo-600 px-3 py-1.5 text-sm text-white disabled:opacity-50"
                  onClick={() => onApply(template.key, template.dangerous)}
                >
                  Создать
                </button>
              </li>
            ))}
          </ul>
        </div>

        <div className="flex flex-shrink-0 justify-end gap-2 border-t border-border px-4 py-3 sm:px-6">
          <button
            type="button"
            className="rounded-lg border border-border px-4 py-2 text-sm text-gray-700"
            onClick={onClose}
          >
            Закрыть
          </button>
        </div>
      </div>
    </dialog>
  );
}

interface SimulateDialogProps {
  profiles: DeviceProfile[];
  configurations: { id: string; name: string }[];
  selected: string[];
  configurationId: string;
  simulation: ProfileSimulation | null;
  running: boolean;
  onConfiguration: (id: string) => void;
  onToggleProfile: (id: string) => void;
  onRun: () => void;
  onClose: () => void;
}

/**
 * «Симулятор результата»: что получат устройства при таком наборе профилей.
 *
 * <p>Порядок профилей в списке — порядок применения (первый сильнее): администратор проверяет
 * конфликт «группа против устройства» <b>до</b> изменения данных. Ответ считает сервер тем же
 * резолвером, что и выдачу конфигурации.
 */
function SimulateDialog({
  profiles,
  configurations,
  selected,
  configurationId,
  simulation,
  running,
  onConfiguration,
  onToggleProfile,
  onRun,
  onClose,
}: SimulateDialogProps) {
  const dialogRef = useModalDialog(onClose);
  const ordered = selected
    .map((id) => profiles.find((profile) => profile.id === id))
    .filter((profile): profile is DeviceProfile => Boolean(profile));
  const overridden = (simulation?.settings ?? []).filter((setting) => setting.overridden);

  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-4xl w-full" aria-labelledby="profile-simulate-title">
      {/* Прозрачный `dialog` + карточка: шапка и футер всегда видны, скроллится только тело
          (иначе длинный результат уводил кнопку закрытия за пределы экрана). */}
      <div className="flex max-h-[calc(100dvh-2rem)] flex-col rounded-2xl bg-surface shadow-2xl">
        <div className="flex flex-shrink-0 items-center justify-between gap-3 border-b border-border px-4 py-4 sm:px-6">
          <div className="min-w-0">
            <h3 id="profile-simulate-title" className="text-lg font-semibold text-gray-900">
              Проверить результат
            </h3>
            <p className="mt-0.5 text-xs text-gray-500">
              Ничего не сохраняется: сервер считает итог тем же способом, что и выдачу конфигурации
              устройству. Профили считаются профилями устройства (первый — сильнейший).
            </p>
          </div>
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            aria-label="Закрыть"
            className="touch-target flex-shrink-0 rounded p-1 hover:bg-gray-100"
          >
            <X className="h-5 w-5 text-gray-500" />
          </button>
        </div>

        <div className="min-h-0 flex-1 overflow-auto p-4 sm:p-6">
          <div className="grid gap-4 md:grid-cols-2">
          <div className="space-y-2">
            <label htmlFor="simulate-config" className="block text-sm font-medium text-gray-800">
              Конфигурация (база)
            </label>
            <select
              id="simulate-config"
              className="w-full rounded-lg border border-border-strong bg-surface px-3 py-2 text-sm"
              value={configurationId}
              onChange={(event) => onConfiguration(event.target.value)}
            >
              <option value="">Без конфигурации (только профили)</option>
              {configurations.map((config) => (
                <option key={config.id} value={config.id}>
                  {config.name}
                </option>
              ))}
            </select>

            <p className="pt-2 text-sm font-medium text-gray-800">Профили</p>
            <ul className="max-h-48 space-y-1 overflow-auto rounded-lg border border-border p-2">
              {profiles.map((profile) => (
                <li key={profile.id}>
                  <label className="flex items-center gap-2 rounded px-1 py-1 text-sm text-gray-700">
                    <input
                      type="checkbox"
                      className="h-4 w-4 rounded border-gray-300"
                      checked={selected.includes(profile.id)}
                      onChange={() => onToggleProfile(profile.id)}
                    />
                    <span className="truncate">{profile.name}</span>
                    {profile.dangerous && (
                      <span className="rounded-full bg-amber-100 px-2 py-0.5 text-xs text-amber-800 dark:bg-amber-500/10 dark:text-amber-300">
                        опасный
                      </span>
                    )}
                  </label>
                </li>
              ))}
            </ul>

            {ordered.length > 0 && (
              <ol className="space-y-1 text-xs text-gray-600">
                {ordered.map((profile, index) => (
                  <li key={profile.id}>
                    {index + 1}. {profile.name}
                  </li>
                ))}
              </ol>
            )}

            <button
              type="button"
              disabled={running}
              className="rounded-lg bg-indigo-600 px-4 py-2 text-sm text-white disabled:opacity-50"
              onClick={onRun}
            >
              {running ? 'Расчёт…' : 'Рассчитать результат'}
            </button>
          </div>

          <div className="space-y-2">
            {!simulation ? (
              <p className="text-sm text-gray-500">
                Результат появится здесь: какие поля и коллекции изменятся.
              </p>
            ) : (
              <>
                <p className="text-sm font-medium text-gray-800">
                  Изменённые поля ({overridden.length})
                </p>
                <ul className="max-h-40 space-y-1 overflow-auto rounded-lg border border-border p-2 text-xs">
                  {overridden.map((setting) => (
                    <li key={setting.key} className="text-gray-700">
                      <span className="font-medium">{setting.label || setting.key}</span>:{' '}
                      <span className="font-mono">{setting.baseValue ?? '—'}</span> →{' '}
                      <span className="font-mono text-indigo-700 dark:text-indigo-300">
                        {setting.value ?? '—'}
                      </span>
                      {setting.dangerous && (
                        <span className="ml-1 rounded bg-amber-100 px-1 text-amber-800 dark:bg-amber-500/10 dark:text-amber-300">
                          опасное
                        </span>
                      )}
                    </li>
                  ))}
                  {overridden.length === 0 && (
                    <li className="text-gray-500">Профили не меняют ни одного поля</li>
                  )}
                </ul>

                <p className="pt-2 text-sm font-medium text-gray-800">
                  Коллекции ({simulation.collections.length})
                </p>
                <ul className="space-y-1 text-xs text-gray-700">
                  {simulation.collections.map((collection) => (
                    <li key={`${collection.kind}-${collection.profileId ?? ''}`}>
                      {collection.label}: {collection.strategy} — {collection.count} элемент(ов)
                      {collection.profileName ? ` (${collection.profileName})` : ''}
                    </li>
                  ))}
                  {simulation.collections.length === 0 && (
                    <li className="text-gray-500">Профили не меняют списки</li>
                  )}
                </ul>
              </>
            )}
          </div>
        </div>
        </div>

        <div className="flex flex-shrink-0 justify-end gap-2 border-t border-border px-4 py-3 sm:px-6">
          <button
            type="button"
            className="rounded-lg border border-border px-4 py-2 text-sm text-gray-700"
            onClick={onClose}
          >
            Закрыть
          </button>
        </div>
      </div>
    </dialog>
  );
}

interface ImportDialogProps {
  overwrite: boolean;
  fileError: string | null;
  fileRef: React.RefObject<HTMLInputElement | null>;
  saving: boolean;
  onOverwrite: (value: boolean) => void;
  onFile: (file: File) => void;
  onClose: () => void;
}

/** Импорт профиля: выгрузка другого контура переносится как есть (поля + коллекции). */
function ImportDialog({
  overwrite,
  fileError,
  fileRef,
  saving,
  onOverwrite,
  onFile,
  onClose,
}: ImportDialogProps) {
  const dialogRef = useModalDialog(onClose);
  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-xl" aria-labelledby="profile-import-title">
      <div className="flex max-h-[calc(100dvh-2rem)] flex-col rounded-2xl bg-surface shadow-2xl">
        <div className="flex flex-shrink-0 items-center justify-between gap-3 border-b border-border px-4 py-4 sm:px-6">
          <div className="min-w-0">
            <h3 id="profile-import-title" className="text-lg font-semibold text-gray-900">
              Импорт профиля
            </h3>
            <p className="mt-0.5 text-xs text-gray-500">
              Принимается файл, выгруженный кнопкой «Выгрузить».
            </p>
          </div>
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            aria-label="Закрыть"
            className="touch-target flex-shrink-0 rounded p-1 hover:bg-gray-100"
          >
            <X className="h-5 w-5 text-gray-500" />
          </button>
        </div>

        <div className="min-h-0 flex-1 overflow-auto p-4 sm:p-6">
          <p className="text-sm text-gray-600">
            Опасные поля импортируются только с правами администратора — иначе сервер отклонит запрос.
          </p>
          <input
            ref={fileRef}
            type="file"
            accept="application/json,.json"
            className="mt-4 w-full min-w-0 cursor-pointer rounded-lg border border-border-strong bg-surface px-3 py-2 text-sm text-gray-700 file:mr-3 file:rounded-lg file:border-0 file:bg-indigo-50 file:px-3 file:py-1.5 file:text-sm file:font-medium file:text-indigo-700 hover:file:bg-indigo-100 dark:file:bg-indigo-500/10 dark:file:text-indigo-300"
            onChange={(event) => {
              const file = event.target.files?.[0];
              if (file) {
                onFile(file);
              }
            }}
          />
          {fileError && <p className="mt-2 text-sm text-red-600 dark:text-red-400">{fileError}</p>}
          <label className="mt-3 flex items-center gap-2 text-sm text-gray-700">
            <input
              type="checkbox"
              className="h-4 w-4 rounded border-gray-300"
              checked={overwrite}
              onChange={(event) => onOverwrite(event.target.checked)}
            />
            Перезаписать профиль с таким же именем
          </label>
        </div>

        <div className="flex flex-shrink-0 justify-end gap-2 border-t border-border px-4 py-3 sm:px-6">
          <button
            type="button"
            className="rounded-lg border border-border px-4 py-2 text-sm text-gray-700"
            onClick={onClose}
          >
            {saving ? 'Импорт…' : 'Закрыть'}
          </button>
        </div>
      </div>
    </dialog>
  );
}
