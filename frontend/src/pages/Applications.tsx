import React, { useId, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import {
  useApplications,
  useCreateApplication,
  useUpdateApplication,
  useDeleteApplication,
  useApplicationVersions,
  useCreateApplicationVersion,
  useDeleteApplicationVersion,
} from '../api/applications';
import { useConfigurations } from '../api/configurations';
import { Plus, Edit, Trash2, Link, Layers, Search } from 'lucide-react';
import toast from 'react-hot-toast';
import { uploadApkInfo } from '../api/files';
import { apiClient } from '../api/client';
import type { ApplicationVersion, ApplicationArchType } from '../types';
import type { Application } from '../api/applications';
import { getApiErrorMessage } from '../utils/apiError';
import { useModalDialog } from '../hooks/useModalDialog';
import Collapsible from '../components/ui/Collapsible';

/** Допустимые архитипы (union из types/index.ts) — для сужения ответа сервера. */
const ARCH_TYPES: readonly ApplicationArchType[] = ['universal', 'arm64', 'armeabi', 'x86', 'x86_64'];

/**
 * Сужает строку из ответа `upload-apk-info` (`archType`, best-effort для split-пакетов)
 * до union-типа. `any` не используется — проверка списком значений.
 */
const isArchType = (value: string | undefined): value is ApplicationArchType =>
  value !== undefined && (ARCH_TYPES as readonly string[]).includes(value);

interface ActionsMapEntry {
  action: string;
  showIcon: boolean;
  versionId?: number | null;
}

interface AttachmentItem {
  configurationId: string;
  remove: boolean;
  showIcon: boolean;
  applicationVersionId?: number | null;
}

interface InputFieldProps {
  label: string;
  type?: string;
  value: string | number;
  onChange: (value: string) => void;
  placeholder?: string;
  required?: boolean;
  disabled?: boolean;
  title?: string;
}

const InputField = ({ label, type = 'text', value, onChange, placeholder, required, disabled, title }: InputFieldProps) => (
  <div>
    <label className="block text-sm font-medium text-gray-700 mb-0.5">{label}</label>
    <input
      type={type}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      placeholder={placeholder}
      required={required}
      disabled={disabled}
      title={title}
      className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2 transition-all disabled:bg-gray-100"
    />
  </div>
);

interface ToggleProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  label: string;
  title?: string;
}

const Toggle = ({ checked, onChange, label, title }: ToggleProps) => (
  <label className="flex w-full items-center justify-between py-1 cursor-pointer group" title={title}>
    <span className="text-sm font-medium text-gray-700 group-hover:text-gray-900 transition-colors">
      {label}
    </span>
    <div className="relative flex-shrink-0">
      <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} className="sr-only" />
      <div className={`w-11 h-6 rounded-full transition-colors duration-200 ${checked ? 'bg-indigo-600' : 'bg-gray-300'}`}>
        <div className={`absolute top-0.5 left-0.5 bg-surface w-5 h-5 rounded-full shadow transition-transform ${checked ? 'transform translate-x-5' : ''}`} />
      </div>
    </div>
  </label>
);

export default function Applications() {
  const queryClient = useQueryClient();
  const { data: apps, refetch } = useApplications();
  const { data: configurations } = useConfigurations();
  const createApp = useCreateApplication();
  const updateApp = useUpdateApplication();
  const deleteApp = useDeleteApplication();

  const [attachActions, setAttachActions] = useState<{
    [configId: string]: { action: string; showIcon: boolean; versionId?: number | null };
  }>({});
  const [uploading, setUploading] = useState<{ apk: boolean; icon: boolean; apkProgress: number }>({
    apk: false,
    icon: false,
    apkProgress: 0,
  });
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [isAttachModalOpen, setIsAttachModalOpen] = useState(false);

  // Обе модалки страницы — нативные `<dialog>` (техдолг №28). «Светлый откат» сохранён
  // (клик по фону закрывает окно), как было у прежних оверлеев.
  const appFormTitleId = useId();
  const apkInputId = useId();
  const appFormDialogRef = useModalDialog(() => setIsModalOpen(false), isModalOpen, true);
  const attachTitleId = useId();
  const attachDialogRef = useModalDialog(() => setIsAttachModalOpen(false), isAttachModalOpen, true);
  const [editingApp, setEditingApp] = useState<Application | null>(null);
  const [selectedAppId, setSelectedAppId] = useState<string | null>(null);
  const [versionAppId, setVersionAppId] = useState<string | null>(null);
  const [showSystem, setShowSystem] = useState(false);
  const [search, setSearch] = useState('');

  const { data: versionsForAttach } = useApplicationVersions(selectedAppId || '');

  const [formData, setFormData] = useState<{
    packageName: string;
    name: string;
    version: string;
    versionCode: number;
    apkUrl: string;
    iconUrl: string;
    systemApp: boolean;
    showIcon: boolean;
    runAfterInstall: boolean;
    runAtBoot: boolean;
    archType: ApplicationArchType;
    signatureChecksum: string;
  }>({
    packageName: '',
    name: '',
    version: '',
    versionCode: 0,
    apkUrl: '',
    iconUrl: '',
    systemApp: false,
    showIcon: true,
    runAfterInstall: false,
    runAtBoot: false,
    archType: 'universal',
    signatureChecksum: '',
  });

  const filteredApps = apps?.filter(app => {
    if (!showSystem && app.systemApp) return false;
    if (search && !app.name.toLowerCase().includes(search.toLowerCase()) && !app.packageName.toLowerCase().includes(search.toLowerCase())) return false;
    return true;
  });

  const openEditModal = (app: Application) => {
    setEditingApp(app);
    setFormData({
      packageName: app.packageName,
      name: app.name,
      version: app.version || '',
      versionCode: app.versionCode || 0,
      apkUrl: app.apkUrl || '',
      iconUrl: app.iconUrl || '',
      systemApp: app.systemApp,
      showIcon: app.showIcon,
      runAfterInstall: app.runAfterInstall,
      runAtBoot: app.runAtBoot,
      archType: isArchType(app.archType) ? app.archType : 'universal',
      signatureChecksum: app.signatureChecksum || '',
    });
    setIsModalOpen(true);
  };

  const handleApkUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setUploading(prev => ({ ...prev, apk: true, apkProgress: 0 }));
    try {
      const info = await uploadApkInfo(file, (p) => {
        setUploading(prev => ({ ...prev, apkProgress: p.percent }));
      });
      setFormData(prev => ({
        ...prev,
        apkUrl: info.url,
        packageName: info.packageName || prev.packageName,
        name: info.name || prev.name,
        version: info.version || prev.version,
        versionCode: info.versionCode || prev.versionCode,
        signatureChecksum: info.signatureChecksum || prev.signatureChecksum,
        // Launcher-иконка, извлечённая сервером из APK (для «живого предпросмотра» и каталога).
        iconUrl: info.iconUrl || prev.iconUrl,
        // split-пакеты: сервер угадывает архитип по именам split-ов (best-effort)
        archType: isArchType(info.archType) ? info.archType : prev.archType,
      }));
      toast.success(
        info.bundle
          ? `Пакет загружен: частей — ${info.splitCount ?? 0}, поля заполнены`
          : 'APK загружен, поля заполнены',
      );
    } catch {
      toast.error('Ошибка загрузки пакета');
    } finally {
      setUploading(prev => ({ ...prev, apk: false, apkProgress: 0 }));
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      if (editingApp) {
        await updateApp.mutateAsync({ id: editingApp.id, data: formData });
        toast.success('Приложение обновлено');
      } else {
        await createApp.mutateAsync(formData);
        toast.success('Приложение создано');
      }
      setIsModalOpen(false);
      setEditingApp(null);
      refetch();
    } catch {
      toast.error('Ошибка сохранения');
    }
  };

  const handleAttach = async () => {
    if (!selectedAppId) return;
    const actions = Object.entries(attachActions).map(([configId, v]) => ({
      configurationId: configId,
      action: v.action,
      showIcon: v.showIcon,
      versionId: v.versionId ?? null,
    }));
    if (actions.length === 0) {
      toast('Нет действий для сохранения');
      return;
    }
    try {
      await apiClient.post(`/api/applications/${selectedAppId}/attach-to-configurations`, actions);
      // Привязка меняет состав приложений конфигураций: без сброса кэша открытая форма
      // конфигурации продолжает показывать прежний список (приложение «не появляется»),
      // хотя в БД запись уже есть.
      await queryClient.invalidateQueries({ queryKey: ['configurations'] });
      toast.success('Привязка сохранена');
      setIsAttachModalOpen(false);
      setSelectedAppId(null);
      setAttachActions({});
    } catch {
      toast.error('Ошибка привязки');
    }
  };

  const openAttachModal = async (appId: string) => {
    setSelectedAppId(appId);
    try {
      const { data } = await apiClient.get<AttachmentItem[]>(`/api/applications/${appId}/attachments`);
      const actionsMap: Record<string, ActionsMapEntry> = {};
      configurations?.forEach(cfg => {
        actionsMap[cfg.id] = { action: 'none', showIcon: true, versionId: null };
      });
      data.forEach((item) => {
        actionsMap[item.configurationId] = {
          action: item.remove ? 'remove' : 'install',
          showIcon: item.showIcon,
          versionId: item.applicationVersionId ?? null,
        };
      });
      setAttachActions(actionsMap);
      setIsAttachModalOpen(true);
    } catch {
      toast.error('Ошибка загрузки привязок');
    }
  };

  const versionApp = apps?.find(a => a.id === versionAppId);

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Приложения</h1>
          <p className="mt-2 text-sm text-gray-600">Управление всеми приложениями</p>
        </div>
        <button
          onClick={() => {
            setEditingApp(null);
            setFormData({
              packageName: '', name: '', version: '', versionCode: 0,
              apkUrl: '', iconUrl: '', systemApp: false, showIcon: true,
              runAfterInstall: false, runAtBoot: false, archType: 'universal',
              signatureChecksum: '',
            });
            setIsModalOpen(true);
          }}
          className="bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center justify-center"
        >
          <Plus className="w-5 h-5 mr-2" /> Добавить приложение
        </button>
      </div>

      <div className="bg-surface rounded-xl shadow-sm border border-border p-6">
        <Collapsible embedded title="Поиск и фильтры" icon={Search} persistKey="apps-toolbar" className="mb-4" defaultOpen>
          <div className="flex flex-wrap gap-4 items-center justify-between">
            <label className="flex items-center gap-2">
              <input type="checkbox" checked={showSystem} onChange={(e) => setShowSystem(e.target.checked)} className="rounded border-border-strong text-indigo-600 dark:text-indigo-300" />
              <span className="text-sm">Показать системные</span>
            </label>
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Поиск..."
              aria-label="Поиск приложений"
              autoComplete="off"
              spellCheck={false}
              className="rounded-lg border border-border-strong bg-surface shadow-sm focus:border-indigo-500 focus:ring-2 focus:ring-indigo-500/20 px-4 py-2 text-sm w-64"
            />
          </div>
        </Collapsible>

        <div className="rt-wrap">
                      <div className="rt-scroll">
<table className="rt min-w-full divide-y divide-border">
            <caption className="sr-only">Каталог приложений</caption>
            <thead className="bg-gray-50">
              <tr>
                <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Название</th>
                <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Версия</th>
                <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">ID пакета</th>
                {/* Колонка «Ярлык» убрана: значение `showIcon` больше не редактируется в каталоге —
                    настройка перенесена в конфигурацию (ADR-020), и связь всегда её переопределяет.
                    Поле осталось в API/БД как значение по умолчанию для старых конфигураций. */}
                <th scope="col" className="px-6 py-3 text-right text-xs font-semibold text-gray-600 uppercase tracking-wider">Действия</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {filteredApps?.map(app => (
                <tr key={app.id} className="group hover:bg-gray-50 transition-colors">
                  <td data-label="Название" className="px-6 py-4 text-sm text-gray-900">{app.name}</td>
                  <td data-label="Версия" className="px-6 py-4 text-sm text-gray-500">{app.version || '-'}</td>
                  <td data-label="ID пакета" className="px-6 py-4 text-sm text-gray-900">{app.packageName}</td>
                  <td className="px-6 py-4 whitespace-nowrap rt-actions">
                    {/* «Компромиссный режим» иконок действий: в покое группа приглушена
                        (класс `row-actions`), при наведении на строку / фокусе в ней — 100 %,
                        при наведении на кнопку появляется цветная подложка. Иконки — 16 px,
                        тач-цель на сенсорных экранах — класс `touch-target` (≥ 44 px). */}
                    <div className="row-actions flex items-center justify-end gap-1">
                      <button
                        onClick={() => openEditModal(app)}
                        className="row-action row-action-edit touch-target"
                        title="Редактировать"
                        aria-label={`Редактировать ${app.name}`}
                      >
                        <Edit className="w-4 h-4" />
                      </button>
                      <button
                        onClick={() => setVersionAppId(app.id)}
                        className="row-action row-action-versions touch-target"
                        title="Версии"
                        aria-label={`Версии: ${app.name}`}
                      >
                        <Layers className="w-4 h-4" />
                      </button>
                      <button
                        onClick={() => openAttachModal(app.id)}
                        className="row-action row-action-link touch-target"
                        title="Привязать к конфигурациям"
                        aria-label={`Привязать к конфигурациям: ${app.name}`}
                      >
                        <Link className="w-4 h-4" />
                      </button>
                      <button
                        onClick={async () => {
                          if (!window.confirm(`Вы уверены, что хотите удалить приложение "${app.name}"?`)) return;
                          try {
                            await deleteApp.mutateAsync(app.id);
                            toast.success('Приложение удалено');
                          } catch (err) {
                            const message = getApiErrorMessage(err, 'Ошибка удаления');
                            if (message.includes('привязано к конфигурациям')) {
                              toast.error('Нельзя удалить приложение, так как оно привязано к конфигурациям. Сначала удалите привязки.');
                            } else if (message.includes('есть версии')) {
                              toast.error('Сначала удалите все версии приложения (кнопка Версии).');
                            } else {
                              toast.error('Ошибка удаления: ' + message);
                            }
                          }
                        }}
                        className="row-action row-action-delete touch-target"
                        title="Удалить"
                        aria-label={`Удалить ${app.name}`}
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
      </div>

      {/* ============ Модальное окно добавления/редактирования ============ */}
      {isModalOpen && (
        <dialog
          ref={appFormDialogRef}
          className="modal-dialog max-w-2xl w-full"
          aria-labelledby={appFormTitleId}
          closedby="any"
        >
          <div className="bg-surface rounded-xl p-5 max-h-[90vh] overflow-auto">
            <h2 id={appFormTitleId} className="text-xl font-bold mb-3">{editingApp ? 'Редактирование приложения' : 'Новое приложение'}</h2>
            <form onSubmit={handleSubmit} className="space-y-3">
              {/* Короткие поля — в две колонки на широком экране: окно помещается без прокрутки
                  (высота вдвое меньше), на узком экране колонки складываются в одну. */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <InputField label="ID пакета *" value={formData.packageName} onChange={(v: string) => setFormData({...formData, packageName: v})} required placeholder="Например, com.android.camera" title="ID пакета определяется автоматически при загрузке файла. Указывайте ID пакета вручную только для системных приложений." />
                <InputField label="Название *" value={formData.name} onChange={(v: string) => setFormData({...formData, name: v})} required placeholder="Например, Камера (Android)" title="Под этим названием вы будете видеть приложение в списке." />
                <InputField label="Версия" value={formData.version} onChange={(v: string) => setFormData({...formData, version: v})} placeholder="0 для системных" />
                <InputField label="Код версии" type="number" value={formData.versionCode} onChange={(v: string) => setFormData({...formData, versionCode: parseInt(v) || 0})} />
                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-0.5">Нативный код (для самой первой версии)</label>
                  <select value={formData.archType} onChange={(e) => setFormData({...formData, archType: e.target.value as ApplicationArchType})} className="block w-full rounded-lg border border-border-strong bg-surface shadow-sm focus:border-indigo-500 px-4 py-2">
                    <option value="universal">Универсальный APK</option>
                    <option value="arm64">ARM64 (arm64-v8a)</option>
                    <option value="armeabi">ARM (armeabi-v7a)</option>
                    <option value="x86">x86</option>
                    <option value="x86_64">x86_64</option>
                  </select>
                </div>
                <div className="w-full">
                  <Toggle checked={formData.systemApp} onChange={(v: boolean) => setFormData({...formData, systemApp: v})} label="Системное приложение" title="Системные приложения уже установлены на устройстве и не требуют файла." />
                  {/* «Запуск после установки», «Запуск при загрузке» и «Показать ярлык» перенесены
                      в раздел «Приложения и файлы» конфигурации: у одного и того же APK разные
                      парки ведут себя по-разному, поэтому настройка принадлежит конфигурации
                      (миграция V51, adr-020-app-shortcut-per-config.md). Значения этой карточки
                      остаются только значением по умолчанию для конфигураций, где настройка
                      не задана, и в интерфейсе больше не редактируются. */}
                </div>
              </div>
              <InputField label="URL APK" value={formData.apkUrl} onChange={(v: string) => setFormData({...formData, apkUrl: v})} placeholder="https://... или file:///" title="URL нужно указывать, только если приложение размещено на внешнем ресурсе." />
              <p className="text-xs text-gray-500">Используйте file:///storage/emulated/0/... для ссылок на локальные файлы</p>

              {/* ====== Файл приложения: APK или split-пакет APKS/XAPK/APKM ====== */}
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-0.5">Файл приложения (APK / APKS / XAPK / APKM)</label>
                {/* Кнопки «Выбрать файл», «Отмена», «Сохранить» — в один ряд, чтобы окно
                    помещалось без прокрутки. Статус/URL файла вынесены ОТДЕЛЬНОЙ строкой ниже,
                    чтобы длинный «Текущий URL: …» не выталкивал кнопки на вторую линию. */}
                <div className="flex items-center gap-3">
                  <label
                    htmlFor={apkInputId}
                    className={`inline-flex items-center justify-center px-4 py-2 text-sm font-medium rounded-md shadow-sm transition-colors duration-200 ${
                      uploading.apk
                        ? 'bg-gray-400 cursor-not-allowed text-white'
                        : 'bg-indigo-600 hover:bg-indigo-700 text-white cursor-pointer'
                    }`}
                  >
                    <span>
                      {uploading.apk
                        ? (uploading.apkProgress >= 100
                            ? 'Обработка...'
                            : `Загрузка... ${uploading.apkProgress}%`)
                        : 'Выбрать файл'}
                    </span>
                    <input
                      type="file"
                      id={apkInputId}
                      accept=".apk,.apks,.xapk,.apkm"
                      onChange={handleApkUpload}
                      disabled={uploading.apk}
                      className="sr-only"
                    />
                  </label>

                  <div className="ms-auto flex items-center gap-2">
                    <button type="button" onClick={() => setIsModalOpen(false)} className="px-4 py-2 border rounded-lg">Отмена</button>
                    <button type="submit" className="px-4 py-2 bg-indigo-600 text-white rounded-lg">Сохранить</button>
                  </div>
                </div>

                <p className="mt-1.5 text-xs text-gray-500 truncate">
                  {formData.apkUrl
                    ? `Текущий URL: ${formData.apkUrl}`
                    : uploading.apk
                      ? (uploading.apkProgress >= 100
                          ? 'Файл передан, идёт разбор метаданных...'
                          : `Передано ${uploading.apkProgress}%`)
                      : 'Файл не выбран'}
                </p>

                {uploading.apk && (
                  <div className="mt-2 w-full h-2 bg-gray-200 rounded-full overflow-hidden">
                    <div
                      className="h-2 bg-indigo-600 transition-[width] duration-200"
                      style={{ width: `${uploading.apkProgress}%` }}
                    />
                  </div>
                )}
              </div>
            </form>
          </div>
        </dialog>
      )}

      {/* ============ Модальное окно версий ============ */}
      {versionApp && (
        <VersionModal
          appId={versionApp.id}
          appName={versionApp.name}
          onClose={() => setVersionAppId(null)}
        />
      )}

      {/* ============ Модальное окно привязки к конфигурациям ============ */}
      {isAttachModalOpen && (
        <dialog
          ref={attachDialogRef}
          className="modal-dialog max-w-2xl w-full"
          aria-labelledby={attachTitleId}
          closedby="any"
        >
          <div className="bg-surface rounded-xl p-6 max-h-[90vh] overflow-auto">
            <h2 id={attachTitleId} className="text-xl font-bold mb-4">Привязать приложение к конфигурациям</h2>
            <div className="space-y-4">
              {configurations?.map(cfg => {
                const current = attachActions[cfg.id];
                return (
                  <div key={cfg.id} className="border rounded-lg p-4">
                    {/* На узком экране имя и переключатели — в столбик: в одну строку
                        («Установить / Удалить / Не устанавливать») они выезжали за экран. */}
                    <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
                      <span className="font-medium break-words">{cfg.name}</span>
                      <div className="flex flex-wrap gap-x-4 gap-y-2">
                        <label className="flex items-center gap-1">
                          <input type="radio" name={`action-${cfg.id}`} value="install" checked={current?.action === 'install'} onChange={() => setAttachActions(prev => ({ ...prev, [cfg.id]: { ...prev[cfg.id], action: 'install' } }))} />
                          <span className="text-sm">Установить</span>
                        </label>
                        <label className="flex items-center gap-1">
                          <input type="radio" name={`action-${cfg.id}`} value="remove" checked={current?.action === 'remove'} onChange={() => setAttachActions(prev => ({ ...prev, [cfg.id]: { ...prev[cfg.id], action: 'remove' } }))} />
                          <span className="text-sm">Удалить</span>
                        </label>
                        <label className="flex items-center gap-1">
                          <input type="radio" name={`action-${cfg.id}`} value="none" checked={!current || current.action === 'none'} onChange={() => setAttachActions(prev => ({ ...prev, [cfg.id]: { ...prev[cfg.id], action: 'none', versionId: null } }))} />
                          <span className="text-sm">Не устанавливать</span>
                        </label>
                      </div>
                    </div>
                    {/* «Показывать ярлык» здесь намеренно нет: значение задаётся в конфигурации
                        (раздел «Приложения и файлы»). В запросе отправляем уже загруженное значение,
                        чтобы привязка не перезаписывала настройку конфигурации. */}
                    {current?.action === 'install' && (
                      <div className="mt-3 flex flex-wrap gap-4 items-center">
                        <label className="flex items-center gap-2 text-xs">
                          <span>Версия:</span>
                          <select
                            value={current.versionId ?? ''}
                            onChange={(e) => setAttachActions(prev => ({
                              ...prev,
                              [cfg.id]: {
                                ...prev[cfg.id],
                                versionId: e.target.value ? Number(e.target.value) : null,
                              },
                            }))}
                            className="rounded-md border-border-strong border px-2 py-1 text-xs bg-surface"
                          >
                            <option value="">Авто (последняя под arch)</option>
                            {versionsForAttach?.map(v => (
                              <option key={v.id} value={v.id}>
                                {v.version || 'v?'} / {v.archType}{v.deprecated ? ' (устар.)' : ''}
                              </option>
                            ))}
                          </select>
                        </label>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
            <div className="flex justify-end space-x-2 mt-6">
              <button onClick={() => setIsAttachModalOpen(false)} className="px-4 py-2 border rounded-lg">Отмена</button>
              <button onClick={handleAttach} className="px-4 py-2 bg-indigo-600 text-white rounded-lg">Сохранить</button>
            </div>
          </div>
        </dialog>
      )}
    </div>
  );
}

// ============================================================================
// VersionModal — CRUD версий приложения
// ============================================================================

function VersionModal({
  appId,
  appName,
  onClose,
}: {
  appId: string;
  appName: string;
  onClose: () => void;
}) {
  const { data: versions, isLoading } = useApplicationVersions(appId);
  const createVersion = useCreateApplicationVersion();
  const deleteVersion = useDeleteApplicationVersion();

  // Окно версий приложения — нативный `<dialog>` (техдолг №28). «Светлый откат»
  // сохранён: клик по фону закрывал окно и у прежнего оверлея (`onClick={onClose}`).
  const titleId = useId();
  const apkInputId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose, true, true);

  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(0);
  const [draft, setDraft] = useState<Partial<ApplicationVersion>>({
    archType: 'universal',
    version: '',
    versionCode: 0,
    url: '',
  });

  const handleUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setUploading(true);
    setUploadProgress(0);
    try {
      const data = await uploadApkInfo(file, (p) => setUploadProgress(p.percent));
      setDraft(prev => ({
        ...prev,
        url: data.url,
        version: data.version || prev.version,
        versionCode: data.versionCode || prev.versionCode,
        fileSize: data.fileSize,
        checksum: data.checksum,
        // split-пакеты: архитип подсказывает сервер (best-effort)
        archType: isArchType(data.archType) ? data.archType : prev.archType,
      }));
      toast.success(
        data.bundle ? `Пакет загружен: частей — ${data.splitCount ?? 0}` : 'APK загружен',
      );
    } catch {
      toast.error('Ошибка загрузки пакета');
    } finally {
      setUploading(false);
      setUploadProgress(0);
    }
  };

  const handleCreate = async () => {
    if (!draft.url) {
      toast.error('Загрузите APK');
      return;
    }
    try {
      await createVersion.mutateAsync({ appId, payload: draft });
      toast.success('Версия добавлена');
      setDraft({ archType: 'universal', version: '', versionCode: 0, url: '' });
    } catch {
      toast.error('Ошибка создания версии');
    }
  };

  return (
    <dialog
      ref={dialogRef}
      className="modal-dialog max-w-3xl w-full"
      aria-labelledby={titleId}
      closedby="any"
    >
      <div className="bg-surface rounded-xl p-6 max-h-[90vh] overflow-auto">
        <h2 id={titleId} className="text-xl font-bold mb-4">Версии приложения «{appName}»</h2>

        {/* ==================== Загрузка новой версии ==================== */}
        <div className="border rounded-lg p-4 mb-6 bg-gray-50 space-y-4">
          {/* grid + min-w-0 на всех ячейках — иначе truncate не работает */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 items-start">
            <div className="min-w-0">
              <InputField
                label="Версия"
                value={draft.version || ''}
                onChange={(v: string) => setDraft(p => ({ ...p, version: v }))}
              />
            </div>
            <div className="min-w-0">
              <InputField
                label="versionCode"
                type="number"
                value={draft.versionCode ?? 0}
                onChange={(v: string) =>
                  setDraft(p => ({ ...p, versionCode: parseInt(v) || 0 }))
                }
              />
            </div>

            <div className="min-w-0">
              <label className="block text-sm font-medium text-gray-700 mb-1">
                Архитектура
              </label>
              <select
                value={draft.archType}
                onChange={e =>
                  setDraft(p => ({ ...p, archType: e.target.value as ApplicationArchType }))
                }
                className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5 bg-surface"
              >
                <option value="universal">Universal</option>
                <option value="arm64">ARM64 (arm64-v8a)</option>
                <option value="armeabi">ARM (armeabi-v7a)</option>
                <option value="x86">x86</option>
                <option value="x86_64">x86_64</option>
              </select>
            </div>

            <div className="min-w-0">
              <label htmlFor={apkInputId} className="block text-sm font-medium text-gray-700 mb-1">
                APK / APKS / XAPK / APKM
              </label>
              <label
                className={`flex items-center justify-center w-full px-4 py-2.5 rounded-md cursor-pointer text-sm font-medium ${
                  uploading
                    ? 'bg-gray-400 text-white'
                    : 'bg-indigo-600 hover:bg-indigo-700 text-white'
                }`}
              >
                {uploading
                  ? uploadProgress >= 100
                    ? 'Обработка…'
                    : `Загрузка… ${uploadProgress}%`
                  : 'Выбрать файл'}
                <input
                  type="file"
                  id={apkInputId}
                  accept=".apk,.apks,.xapk,.apkm"
                  onChange={handleUpload}
                  disabled={uploading}
                  className="sr-only"
                />
              </label>

              {/* Прогресс-бар всегда занимает 100% ширины ячейки */}
              <div className="mt-2 w-full h-2 bg-gray-200 rounded-full overflow-hidden">
                <div
                  className="h-2 bg-indigo-600 transition-[width] duration-200"
                  style={{ width: `${uploading ? uploadProgress : 0}%` }}
                />
              </div>

              {/* URL — truncate + w-full + title, чтобы длинная ссылка не растягивала ячейку */}
              <p
                className="text-xs text-gray-500 mt-1 w-full truncate"
                title={draft.url || ''}
              >
                {draft.url || 'Файл не выбран'}
              </p>
            </div>
          </div>

          <button
            onClick={handleCreate}
            className="w-full bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-4 py-2.5 font-medium"
          >
            Добавить версию
          </button>
        </div>

        {/* ==================== Список версий ==================== */}
        {isLoading ? (
          <div className="text-gray-500 py-4 text-center">Загрузка…</div>
        ) : !versions || versions.length === 0 ? (
          <div className="text-center py-8 text-gray-500">
            Версий пока нет
          </div>
        ) : (
          <div className="rt-wrap">
                          <div className="rt-scroll">
<table className="rt w-full table-fixed divide-y divide-border">
              <caption className="sr-only">Версии приложения</caption>
              <thead className="bg-gray-50">
                <tr>
                  <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase w-[12%]">
                    Версия
                  </th>
                  <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase w-[10%]">
                    Code
                  </th>
                  <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase w-[12%]">
                    Arch
                  </th>
                  <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase w-[33%]">
                    URL
                  </th>
                  <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase w-[15%]">
                    Создана
                  </th>
                  <th scope="col" className="px-3 py-3 text-left text-xs font-semibold text-gray-600 uppercase w-[10%]">
                    Статус
                  </th>
                  <th scope="col" className="px-3 py-3 text-right text-xs font-semibold text-gray-600 uppercase w-[8%]"></th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {versions.map(v => (
                  <tr key={v.id} className="hover:bg-gray-50">
                    <td data-label="Версия" className="px-3 py-3 text-sm truncate" title={v.version || ''}>
                      {v.version || '—'}
                    </td>
                    <td data-label="Code" className="px-3 py-3 text-sm truncate">
                      {v.versionCode ?? '—'}
                    </td>
                    <td data-label="Arch" className="px-3 py-3 text-sm truncate">
                      <code>{v.archType}</code>
                    </td>
                    <td
                      data-label="URL" className="px-3 py-3 text-sm truncate"
                      title={v.url}
                    >
                      {v.url}
                    </td>
                    <td data-label="Создана" className="px-3 py-3 text-sm truncate">
                      {new Date(v.createdAt).toLocaleString()}
                    </td>
                    <td data-label="Статус" className="px-3 py-3 text-sm truncate">
                      {v.deprecated ? (
                        <span className="text-gray-400">deprecated</span>
                      ) : (
                        <span className="text-green-600 dark:text-green-300 font-medium">active</span>
                      )}
                    </td>
                    <td className="px-3 py-3 text-right rt-actions">
                      <button
                        onClick={async () => {
                          if (!window.confirm('Удалить версию?')) return;
                          await deleteVersion.mutateAsync({ appId, versionId: v.id });
                        }}
                        className="row-action row-action-delete touch-target"
                        title="Удалить версию"
                        aria-label="Удалить версию"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
              </div>
          </div>
        )}

        <div className="flex justify-end mt-6">
          <button
            onClick={onClose}
            className="px-4 py-2 border rounded-lg hover:bg-gray-50"
          >
            Закрыть
          </button>
        </div>
      </div>
    </dialog>
  );
}
