import React, { useState } from 'react';
import { useParams, useNavigate } from 'react-router';
import { useQueries } from '@tanstack/react-query';
import { useConfiguration, useCreateConfiguration, useUpdateConfiguration } from '../api/configurations';
import { useApplications } from '../api/applications';
import { useCertificates } from '../api/certificates';
import type { Application } from '../api/applications';
import { uploadFile } from '../api/files';
import { apiClient } from '../api/client';
import toast from 'react-hot-toast';
import type {
  ConfigurationApplicationSetting,
  ConfigurationFileResponse,
  LoggingRule,
  ApplicationVersion,
  ManagedCertificate,
} from '../types';
import { KNOWN_APP_SETTINGS } from '../types';
import {
  Settings,
  Palette,
  Package,
  Shield,
  Wrench,
  FolderOpen,
  Trash2,
  type LucideIcon,
} from 'lucide-react';

const triState = (v: string): boolean | null =>
  v === 'on' ? true : v === 'off' ? false : null;

const orientationToNumber = (val: string | undefined): number => {
  switch (val) {
    case 'PORTRAIT': return 1;
    case 'LANDSCAPE': return 2;
    default: return 0;
  }
};

const numberToOrientation = (num?: number): string => {
  if (num === 1) return 'PORTRAIT';
  if (num === 2) return 'LANDSCAPE';
  return 'UNSPECIFIED';
};

const tabs: { name: string; icon: LucideIcon }[] = [
  { name: 'Общие настройки', icon: Settings },
  { name: 'Настройки дизайна', icon: Palette },
  { name: 'Приложения', icon: Package },
  { name: 'Настройки MDM', icon: Shield },
  { name: 'Настройки приложений', icon: Wrench },
  { name: 'Файлы', icon: FolderOpen },
];

const LOG_LEVELS = [
  { value: 5, label: 'VERBOSE' },
  { value: 4, label: 'DEBUG' },
  { value: 3, label: 'INFO' },
  { value: 2, label: 'WARN' },
  { value: 1, label: 'ERROR' },
];
const levelName = (lvl: number) => LOG_LEVELS.find(l => l.value === lvl)?.label ?? `L${lvl}`;
const PACKAGE_ID_RE = /^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$/;

/** Пакет самого лаунчера MDM: валидный вариант «киоск на своём лаунчере». */
const MDM_LAUNCHER_PKG = 'kz.qurity.mdm.launcher';

const FormCard = ({ title, children }: { title?: string; children: React.ReactNode }) => (
  <div className="bg-white p-6 rounded-xl shadow-sm border border-gray-100 mb-6">
    {title && <h3 className="text-lg font-semibold text-gray-800 mb-4 border-b pb-2">{title}</h3>}
    <div>{children}</div>
  </div>
);

/** Список CA-сертификатов с множественным выбором (G9). */
interface CertificateSelectorProps {
  certificates: ManagedCertificate[] | undefined;
  selectedIds: number[];
  onChange: (ids: number[]) => void;
}

const CertificateSelector = ({ certificates, selectedIds, onChange }: CertificateSelectorProps) => (
  <div className="border-t pt-4 mt-4">
    <p className="text-sm font-medium text-gray-900 mb-2">Доверенные CA-сертификаты</p>
    {!certificates || certificates.length === 0 ? (
      <p className="text-xs text-gray-500">
        Сертификаты не загружены. Добавить их можно в разделе{' '}
        <b>Администрирование → Сертификаты</b>.
      </p>
    ) : (
      <div className="space-y-2">
        {certificates.map((cert) => (
          <label key={cert.id} className="flex items-start gap-2 text-sm cursor-pointer">
            <input
              type="checkbox"
              className="mt-1"
              checked={selectedIds.includes(cert.id)}
              onChange={(e) => {
                const next = e.target.checked
                  ? [...selectedIds, cert.id]
                  : selectedIds.filter((cid) => cid !== cert.id);
                onChange(next);
              }}
            />
            <span>
              <span className="font-medium">{cert.name}</span>
              {cert.expired && <span className="ml-2 text-red-600">(истёк срок действия)</span>}
              {cert.subject && (
                <span className="block text-xs text-gray-500">{cert.subject}</span>
              )}
            </span>
          </label>
        ))}
      </div>
    )}
  </div>
);

const Toggle = ({ checked, onChange, label }: { checked: boolean; onChange: (val: boolean) => void; label: string }) => (
  <label className="flex items-center justify-between py-2 cursor-pointer group">
    <span className="text-sm font-medium text-gray-700 group-hover:text-gray-900 transition-colors">{label}</span>
    <div className="relative">
      <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} className="sr-only" />
      <div className={`w-11 h-6 rounded-full transition-colors duration-200 ${checked ? 'bg-indigo-600' : 'bg-gray-300'}`}>
        <div className={`absolute top-0.5 left-0.5 bg-white w-5 h-5 rounded-full shadow transition-transform ${checked ? 'transform translate-x-5' : ''}`} />
      </div>
    </div>
  </label>
);

interface InputFieldProps {
  label: string;
  type?: string;
  value: string | number;
  onChange: (value: string) => void;
  placeholder?: string;
  required?: boolean;
}

const InputField = ({ label, type = 'text', value, onChange, placeholder, required }: InputFieldProps) => (
  <div>
    <label className="block text-sm font-medium text-gray-700 mb-1">{label}</label>
    <input
      type={type}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      placeholder={placeholder}
      required={required}
      className="block w-full rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
    />
  </div>
);

interface SelectFieldOption {
  value: string;
  label: string;
}

interface SelectFieldProps {
  label: string;
  value: string | number;
  onChange: (value: string) => void;
  options: SelectFieldOption[];
}

const SelectField = ({ label, value, onChange, options }: SelectFieldProps) => (
  <div>
    <label className="block text-sm font-medium text-gray-700 mb-1">{label}</label>
    <select
      value={value}
      onChange={(e) => onChange(e.target.value)}
      className="block w-full rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-white"
    >
      {options.map((opt) => (
        <option key={opt.value} value={opt.value}>{opt.label}</option>
      ))}
    </select>
  </div>
);

// Тип приложения в форме (с поддержкой versionId)
type FormApplication = {
  id: string;
  name: string;
  showIcon: boolean;
  remove: boolean;
  sortOrder: number;
  keycode: number;
  bottom: boolean;
  longtap: boolean;
  versionId?: number | null;
};

// Обёртка — гарантирует полный ремоунт формы при смене :id.
// Без этого state (versionId, applications, files…) «протекает»
// между конфигурациями при навигации через React Router.
export default function ConfigurationForm() {
  const { id } = useParams<{ id: string }>();
  return <ConfigurationFormInner key={id || 'new'} id={id} />;
}

function ConfigurationFormInner({ id }: { id?: string }) {
  const isEdit = !!id;
  const navigate = useNavigate();

  const {
    data: existingConfig,
    isLoading: isLoadingConfig,
    error: configError,
  } = useConfiguration(id ?? '');

  const createConfig = useCreateConfiguration();
  const updateConfig = useUpdateConfiguration();

  const [changePassword, setChangePassword] = useState(false);
  const [hasPassword, setHasPassword] = useState(false);

  const [ruleModalOpen, setRuleModalOpen] = useState(false);
  const [editingRuleIndex, setEditingRuleIndex] = useState<number | null>(null);
  const [ruleDraft, setRuleDraft] = useState<LoggingRule>({ name: '', active: true, logLevel: 3, filter: '', packageId: '' });

  const { data: applicationsRaw, isLoading: applicationsLoading } = useApplications();

  const allApplications: Application[] = Array.isArray(applicationsRaw)
    ? applicationsRaw
    : [];

  const pkgOf  = (a: Application): string => a.packageName ?? '';
  const nameOf = (a: Application): string => a.name ?? '';

  const appOptions = allApplications
    .map(a => ({ id: a.id, name: nameOf(a), pkg: pkgOf(a) }))
    .filter(o => o.pkg);

  const [activeTab, setActiveTab] = useState(0);
  const { data: certificates } = useCertificates();
  const [formData, setFormData] = useState({
    name: '',
    description: '',
    password: '',
    lockStatusBar: false,
    requestUpdates: 'DONOTTRACK',
    appPermissions: 'auto_all',
    pushOptions: 'mqttAlarm',
    keepaliveTime: 300,
    bluetooth: 'any',
    wifi: 'any',
    mobileData: 'any',
    gps: 'any',
    usbStorage: false,
    brightnessMode: 'none',
    brightness: 50,
    manageTimeout: false,
    timeout: 30,
    lockVolume: false,
    manageVolume: false,
    volume: 50,
    timeZoneMode: 'none',
    timeZone: '',
    systemUpdateType: 0,
    systemUpdateFrom: '',
    systemUpdateTo: '',
    scheduleAppUpdate: false,
    appUpdateFrom: '',
    appUpdateTo: '',
    passwordMode: 'none',
    runDefaultLauncher: false,
    disableScreenshots: false,
    autostartForeground: false,
    useDefaultDesign: true,
    backgroundColor: '#ffffff',
    textColor: '#000000',
    backgroundImageUrl: '',
    lockScreenImageUrl: '',
    wallpaperChangeMode: 'BOTH' as 'NONE' | 'HOME' | 'LOCK' | 'BOTH',
    iconSize: '100',
    title: 'none',
    orientation: 'UNSPECIFIED',
    applications: [] as FormApplication[],
    kioskMode: false,
    mainApp: '' as string,
    kioskHome: false,
    kioskRecents: false,
    kioskNotifications: false,
    kioskSystemInfo: false,
    kioskKeyguard: false,
    kioskLockButtons: false,
    kioskExit: false,
    showWifi: false,
    wifiSsid: '',
    wifiPassword: '',
    wifiSecurity: 'NONE',
    qrCodeKey: '',
    configureViaMobile: false,
    restrictions: '',
    newServerUrl: '',
    applicationSettings: [] as ConfigurationApplicationSetting[],
    files: [] as ConfigurationFileResponse[],
    detailedInfoEnabled: false,
    detailedInfoIntervalMins: 15,
    detailedInfoRetentionDays: 7,
    logRetentionDays: 30,
    complianceEnabled: false,
    complianceMinApiLevel: null as number | null,
    complianceRequireGps: false,
    complianceRequireWifi: false,
    complianceForbidBluetooth: false,
    complianceForbidUsbStorage: false,
    complianceMinBatteryLevel: null as number | null,
    complianceMaxStaleHours: null as number | null,
    // Политики безопасности (G9)
    requireEncryption: false,
    passwordMinLength: null as number | null,
    passwordExpirationDays: null as number | null,
    keyguardTimeoutSecs: null as number | null,
    vpnEnabled: false,
    vpnPackage: '',
    vpnAlwaysOn: false,
    vpnLockdown: false,
    certificateIds: [] as number[],
    loggingRules: [] as LoggingRule[],
  });

  // Загружаем версии для всех приложений, которые сейчас в форме
  const versionQueries = useQueries({
    queries: formData.applications.map((app) => ({
      queryKey: ['applications', app.id, 'versions'],
      queryFn: async () => {
        const { data } = await apiClient.get<ApplicationVersion[]>(`/api/applications/${app.id}/versions`);
        return data;
      },
      enabled: !!app.id,
      staleTime: 5 * 60 * 1000, // 5 минут
    })),
  });

  // Маппинг appId -> список версий
  const versionsMap: Record<string, ApplicationVersion[]> = {};
  formData.applications.forEach((app, idx) => {
    versionsMap[app.id] = versionQueries[idx]?.data || [];
  });

  // Загрузка конфигурации в форму при получении данных — guard в рендере вместо
  // эффекта (react-hooks/set-state-in-effect). Повторно применяем только когда
  // меняется применённая конфигурация (по id+updatedAt), не на каждый ре-рендер.
  const appliedConfigSignature = existingConfig
    ? `${existingConfig.id}|${existingConfig.updatedAt ?? ''}`
    : null;
  const [prevAppliedConfigSignature, setPrevAppliedConfigSignature] = useState<string | null>(null);

  if (
    existingConfig &&
    existingConfig.id === id &&
    appliedConfigSignature !== prevAppliedConfigSignature
  ) {
    setPrevAppliedConfigSignature(appliedConfigSignature);
    setHasPassword(!!existingConfig.password);
    setChangePassword(false);
    setFormData({
      detailedInfoEnabled: existingConfig.detailedInfoEnabled ?? false,
      detailedInfoIntervalMins: existingConfig.detailedInfoIntervalMins ?? 15,
      detailedInfoRetentionDays: existingConfig.detailedInfoRetentionDays ?? 7,
      logRetentionDays: existingConfig.logRetentionDays ?? 30,
      complianceEnabled: existingConfig.complianceEnabled ?? false,
      complianceMinApiLevel: existingConfig.complianceMinApiLevel ?? null,
      complianceRequireGps: existingConfig.complianceRequireGps ?? false,
      complianceRequireWifi: existingConfig.complianceRequireWifi ?? false,
      complianceForbidBluetooth: existingConfig.complianceForbidBluetooth ?? false,
      complianceForbidUsbStorage: existingConfig.complianceForbidUsbStorage ?? false,
      complianceMinBatteryLevel: existingConfig.complianceMinBatteryLevel ?? null,
      complianceMaxStaleHours: existingConfig.complianceMaxStaleHours ?? null,
      requireEncryption: existingConfig.requireEncryption ?? false,
      passwordMinLength: existingConfig.passwordMinLength ?? null,
      passwordExpirationDays: existingConfig.passwordExpirationDays ?? null,
      keyguardTimeoutSecs: existingConfig.keyguardTimeoutSecs ?? null,
      vpnEnabled: existingConfig.vpnEnabled ?? false,
      vpnPackage: existingConfig.vpnPackage || '',
      vpnAlwaysOn: existingConfig.vpnAlwaysOn ?? false,
      vpnLockdown: existingConfig.vpnLockdown ?? false,
      certificateIds: (existingConfig.certificates ?? []).map(c => c.id),
      name: existingConfig.name || '',
      description: existingConfig.description || '',
      password: '',
      lockStatusBar: existingConfig.lockStatusBar ?? false,
      requestUpdates: existingConfig.requestUpdates || 'DONOTTRACK',
      appPermissions: existingConfig.appPermissions || 'auto_all',
      pushOptions: existingConfig.pushOptions || 'mqttAlarm',
      keepaliveTime: existingConfig.keepaliveTime ?? 300,
      bluetooth: existingConfig.bluetooth === true ? 'on' : (existingConfig.bluetooth === false ? 'off' : 'any'),
      gps: existingConfig.gps === true ? 'on' : (existingConfig.gps === false ? 'off' : 'any'),
      wifi: existingConfig.wifi === true ? 'on' : (existingConfig.wifi === false ? 'off' : 'any'),
      mobileData: existingConfig.mobileData === true ? 'on' : (existingConfig.mobileData === false ? 'off' : 'any'),
      usbStorage: existingConfig.usbStorage ?? false,
      brightnessMode: existingConfig.autoBrightness ? 'auto' : (existingConfig.brightness != null ? 'manual' : 'none'),
      brightness: existingConfig.brightness ?? 50,
      manageTimeout: existingConfig.manageTimeout ?? false,
      timeout: existingConfig.timeout ?? 30,
      lockVolume: existingConfig.lockVolume ?? false,
      manageVolume: existingConfig.manageVolume ?? false,
      volume: existingConfig.volume ?? 50,
      timeZoneMode: existingConfig.timeZone === 'auto' ? 'auto' : existingConfig.timeZone ? 'manual' : 'none',
      timeZone: existingConfig.timeZone || '',
      systemUpdateType: existingConfig.systemUpdateType ?? 0,
      systemUpdateFrom: existingConfig.systemUpdateFrom || '',
      systemUpdateTo: existingConfig.systemUpdateTo || '',
      scheduleAppUpdate: existingConfig.scheduleAppUpdate ?? false,
      appUpdateFrom: existingConfig.appUpdateFrom || '',
      appUpdateTo: existingConfig.appUpdateTo || '',
      passwordMode: existingConfig.passwordMode || 'none',
      showWifi: existingConfig.showWifi ?? false,
      runDefaultLauncher: existingConfig.runDefaultLauncher ?? false,
      disableScreenshots: existingConfig.disableScreenshots ?? false,
      autostartForeground: existingConfig.autostartForeground ?? false,
      useDefaultDesign: existingConfig.useDefaultDesign ?? true,
      backgroundColor: existingConfig.backgroundColor || '#ffffff',
      textColor: existingConfig.textColor || '#000000',
      backgroundImageUrl: existingConfig.backgroundImageUrl || '',
      lockScreenImageUrl: existingConfig.lockScreenImageUrl || '',
      wallpaperChangeMode: (existingConfig.wallpaperChangeMode as 'NONE' | 'HOME' | 'LOCK' | 'BOTH') || 'BOTH',
      iconSize: existingConfig.iconSize || '100',
      title: existingConfig.title || 'none',
      orientation: numberToOrientation(existingConfig.orientation),
      applications: existingConfig.applications?.map((app) => ({
        id: app.id,
        name: app.name || app.id,
        showIcon: app.showIcon ?? true,
        remove: app.remove ?? false,
        sortOrder: app.sortOrder ?? 20,
        keycode: app.keycode ?? 0,
        bottom: app.bottom ?? false,
        longtap: app.longtap ?? false,
        versionId: app.applicationVersionId ?? null,
      })) || [],
      kioskMode: existingConfig.kioskMode ?? false,
      mainApp: existingConfig.mainApp ?? '',
      kioskHome: existingConfig.kioskHome ?? false,
      kioskRecents: existingConfig.kioskRecents ?? false,
      kioskNotifications: existingConfig.kioskNotifications ?? false,
      kioskSystemInfo: existingConfig.kioskSystemInfo ?? false,
      kioskKeyguard: existingConfig.kioskKeyguard ?? false,
      kioskLockButtons: existingConfig.kioskLockButtons ?? false,
      kioskExit: existingConfig.kioskExit ?? false,
      wifiSsid: existingConfig.wifiSsid || '',
      wifiPassword: existingConfig.wifiPassword || '',
      wifiSecurity: existingConfig.wifiSecurity || 'NONE',
      qrCodeKey: existingConfig.qrCodeKey || '',
      configureViaMobile: existingConfig.configureViaMobile ?? false,
      restrictions: existingConfig.restrictions || '',
      newServerUrl: existingConfig.newServerUrl || '',
      applicationSettings: existingConfig.applicationSettings || [],
      loggingRules: (existingConfig.loggingRules as LoggingRule[] | undefined) ?? [],
      files: existingConfig.files?.map((file) => ({
        id: file.id,
        devicePath: file.devicePath || '',
        filePath: file.filePath || '',
        externalUrl: file.externalUrl || '',
        remove: file.remove ?? false,
        checksum: file.checksum || '',
        lastUpdate: file.lastUpdate ?? 0,
      })) || [],
    });
  }

  const handleChange = (field: string, value: unknown) =>
    setFormData(prev => ({ ...prev, [field]: value } as typeof prev));

  const removeApplication = (appId: string) =>
    setFormData(prev => ({ ...prev, applications: prev.applications.filter(app => app.id !== appId) }));

  const updateApplication = (appId: string, field: keyof FormApplication, value: FormApplication[keyof FormApplication]) =>
    setFormData(prev => ({
      ...prev,
      applications: prev.applications.map(app => app.id === appId ? ({ ...app, [field]: value } as FormApplication) : app),
    }));

  const handleFileUpload = async (file: File, index?: number) => {
    try {
      const { url, checksum } = await uploadFile(file);
      const fileNameFromUrl = url.substring(url.lastIndexOf('/') + 1);
      if (index !== undefined) {
        const updated = [...formData.files];
        updated[index].externalUrl = url;
        updated[index].checksum = checksum;
        updated[index].lastUpdate = Date.now();
        if (!updated[index].devicePath) {
          updated[index].devicePath = '/' + fileNameFromUrl;
        }
        setFormData(prev => ({ ...prev, files: updated }));
      } else {
        setFormData(prev => ({
          ...prev,
          files: [
            ...prev.files,
            {
              id: 0,
              devicePath: '/' + fileNameFromUrl,
              filePath: '',
              externalUrl: url,
              remove: false,
              checksum: checksum,
              lastUpdate: Date.now(),
            },
          ],
        }));
      }
      toast.success('Файл загружен');
    } catch {
      toast.error('Ошибка загрузки файла');
    }
  };

  const addFile = () => {
    setFormData(prev => ({
      ...prev,
      files: [
        ...prev.files,
        { id: 0, devicePath: '', filePath: '', externalUrl: '', remove: false, checksum: '', lastUpdate: Date.now() },
      ],
    }));
  };

  const removeFile = (index: number) =>
    setFormData(prev => ({ ...prev, files: prev.files.filter((_, i) => i !== index) }));

  // ==================== Настройки приложений ====================

  /**
   * Пакет приложения по умолчанию для app-настроек — сам MDM-лаунчер.
   * Клиент читает настройку по ключу `<context.getPackageName()>.<имя>`, т.е. для
   * `location_update_time` нужен именно `kz.qurity.mdm.launcher`.
   */
  const defaultAppSettingPackage = MDM_LAUNCHER_PKG;

  const addAppSetting = () => {
    const used = new Set(formData.applicationSettings.map(s => s.settingName));
    const next = KNOWN_APP_SETTINGS.find(k => !used.has(k.name));
    const setting: ConfigurationApplicationSetting = {
      packageId: defaultAppSettingPackage,
      settingName: next?.name ?? '',
      settingType: 1,
      settingValue: next?.defaultValue ?? '',
      readOnly: false,
      lastUpdate: Date.now(),
    };
    setFormData(prev => ({ ...prev, applicationSettings: [...prev.applicationSettings, setting] }));
  };

  const removeAppSetting = (index: number) =>
    setFormData(prev => ({
      ...prev,
      applicationSettings: prev.applicationSettings.filter((_, i) => i !== index),
    }));

  const updateAppSetting = (
    index: number,
    field: keyof ConfigurationApplicationSetting,
    value: ConfigurationApplicationSetting[keyof ConfigurationApplicationSetting],
  ) => {
    setFormData(prev => ({
      ...prev,
      applicationSettings: prev.applicationSettings.map((s, i) =>
        i === index ? { ...s, [field]: value, lastUpdate: Date.now() } : s,
      ),
    }));
  };

  const appSettingMeta = (name: string) => KNOWN_APP_SETTINGS.find(k => k.name === name);

  const updateFile = (index: number, field: keyof ConfigurationFileResponse, value: ConfigurationFileResponse[keyof ConfigurationFileResponse]) => {
    const updated = [...formData.files];
    updated[index] = { ...updated[index], [field]: value };
    setFormData(prev => ({ ...prev, files: updated }));
  };

  const openAddRule = () => {
    setEditingRuleIndex(null);
    setRuleDraft({ name: '', active: true, logLevel: 3, filter: '', packageId: '' });
    setRuleModalOpen(true);
  };

  const openEditRule = (idx: number) => {
    setEditingRuleIndex(idx);
    setRuleDraft({ ...formData.loggingRules[idx] });
    setRuleModalOpen(true);
  };

  const saveRule = () => {
    if (!ruleDraft.name.trim()) {
      toast.error('Укажите наименование правила');
      return;
    }
    const pkg = ruleDraft.packageId?.trim();
    if (pkg && !PACKAGE_ID_RE.test(pkg)) {
      toast.error('packageId должен быть в формате com.hmdm.launcher (латиница в нижнем регистре, сегменты через точку)');
      return;
    }
    const cleaned = { ...ruleDraft, packageId: pkg || undefined, filter: ruleDraft.filter?.trim() || undefined };
    if (editingRuleIndex !== null) {
      setFormData(prev => ({
        ...prev,
        loggingRules: prev.loggingRules.map((r, i) => (i === editingRuleIndex ? cleaned : r)),
      }));
    } else {
      setFormData(prev => ({ ...prev, loggingRules: [...prev.loggingRules, cleaned] }));
    }
    setRuleModalOpen(false);
  };

  const removeRule = (idx: number) =>
    setFormData(prev => ({ ...prev, loggingRules: prev.loggingRules.filter((_, i) => i !== idx) }));

  const handleSubmit = async () => {
    // Валидация выбранного киоск-приложения: данные считаем недоверенными и на клиенте.
    const mainApp = formData.mainApp.trim();
    if (formData.kioskMode && !mainApp) {
      toast.error('Для режима киоска выберите основное приложение');
      setActiveTab(3);
      return;
    }
    if (mainApp && !PACKAGE_ID_RE.test(mainApp)) {
      toast.error('Пакет основного приложения должен быть в формате com.hmdm.launcher');
      setActiveTab(3);
      return;
    }

    const payload = {
      ...formData,
      mainApp: mainApp || undefined,
      orientation: orientationToNumber(formData.orientation),
      autoBrightness: formData.brightnessMode === 'auto',
      brightness: formData.brightnessMode === 'manual' ? formData.brightness : undefined,
      bluetooth:  triState(formData.bluetooth),
      gps:        triState(formData.gps),
      wifi:       triState(formData.wifi),
      mobileData: triState(formData.mobileData),
      ...(formData.password && { password: formData.password }),
      vpnPackage: formData.vpnPackage.trim() || undefined,
      applications: formData.applications.map(app => ({
        applicationId: app.id,
        remove: app.remove,
        showIcon: app.showIcon,
        sortOrder: app.sortOrder,
        keycode: app.keycode,
        bottom: app.bottom,
        longtap: app.longtap,
        versionId: app.versionId ?? null,
      })),
      files: formData.files.filter(file => file.externalUrl || file.devicePath),
    };
    try {
      if (isEdit) {
        await updateConfig.mutateAsync({ id, data: payload });
        toast.success('Конфигурация обновлена');
      } else {
        await createConfig.mutateAsync(payload);
        toast.success('Конфигурация создана');
      }
      navigate('/configurations');
    } catch {
      toast.error('Ошибка сохранения');
    }
  };

  if (configError) {
    return (
      <div className="max-w-6xl mx-auto px-4 py-8">
        <div className="bg-red-50 border border-red-200 text-red-700 px-6 py-4 rounded-xl">
          Не удалось загрузить конфигурацию. Обновите страницу или проверьте доступность сервера.
        </div>
      </div>
    );
  }

  if (isLoadingConfig) return <div className="flex justify-center p-20">Загрузка...</div>;

  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8 pb-24">
      <div className="mb-8">
        <h1 className="text-3xl font-bold text-gray-900">
          {isEdit ? 'Редактирование конфигурации' : 'Новая конфигурация'}
        </h1>
        <p className="mt-2 text-sm text-gray-600">Заполните параметры профиля устройства</p>
      </div>

      <div className="mb-8 bg-gray-100 p-1.5 rounded-xl flex space-x-2 overflow-x-auto">
        {tabs.map((tab, idx) => (
          <button
            key={idx}
            onClick={() => setActiveTab(idx)}
            className={`flex items-center whitespace-nowrap py-2.5 px-5 rounded-lg font-medium text-sm transition-all duration-200 ${
              activeTab === idx
                ? 'bg-white shadow-sm text-indigo-700'
                : 'text-gray-600 hover:bg-white/60 hover:text-gray-900'
            }`}
          >
            <tab.icon size={18} className="mr-2" />
            <span>{tab.name}</span>
          </button>
        ))}
      </div>

      <div className="space-y-6">
        {/* ==================== TAB 0: Общие настройки ==================== */}
        {activeTab === 0 && (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <FormCard title="Основная информация">
              <div className="space-y-5">
                <InputField label="Название" value={formData.name} onChange={(v: string) => handleChange('name', v)} required />
                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-1">Описание</label>
                  <textarea value={formData.description} onChange={(e) => handleChange('description', e.target.value)} rows={3} className="block w-full rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5" />
                </div>
                <div>
                  <div className="flex items-center justify-between">
                    <label className="block text-sm font-medium text-gray-700">Пароль администратора</label>
                    {hasPassword && (
                      <label className="flex items-center text-sm">
                        <input type="checkbox" checked={changePassword} onChange={(e) => { setChangePassword(e.target.checked); if (!e.target.checked) handleChange('password', ''); }} className="mr-1" />
                        Изменить пароль
                      </label>
                    )}
                  </div>
                  <input
                    type="password"
                    value={formData.password}
                    onChange={(e) => handleChange('password', e.target.value)}
                    disabled={hasPassword && !changePassword}
                    placeholder={hasPassword ? 'Пароль установлен' : 'Установите пароль'}
                    className="block w-full rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 transition-all disabled:bg-gray-100"
                  />
                  {hasPassword && !changePassword && (
                    <p className="text-xs text-gray-500 mt-1">Пароль уже установлен. Чтобы изменить, отметьте чекбокс.</p>
                  )}
                </div>
              </div>
            </FormCard>

            <FormCard title="Безопасность и доступ">
              <div className="space-y-2 divide-y divide-gray-100">
                <Toggle checked={formData.lockStatusBar} onChange={(v: boolean) => handleChange('lockStatusBar', v)} label="Блокировка статус-бара" />
                <Toggle checked={formData.usbStorage} onChange={(v: boolean) => handleChange('usbStorage', v)} label="Блокировка USB диска" />
                <Toggle checked={formData.disableScreenshots} onChange={(v: boolean) => handleChange('disableScreenshots', v)} label="Запретить скриншоты" />
                <SelectField
                  label="Требования к паролю"
                  value={formData.passwordMode}
                  onChange={(v: string) => handleChange('passwordMode', v)}
                  options={[
                    { value: 'none', label: 'Нет' },
                    { value: 'present', label: 'Пароль должен присутствовать' },
                    { value: 'simple', label: 'Простой (6 символов+)' },
                    { value: 'medium', label: 'Средний (8+, буквы и цифры)' },
                    { value: 'strong', label: 'Сложный (8+, разный регистр, цифры, знаки)' },
                  ]}
                />
              </div>
            </FormCard>

            <FormCard title="Сеть и модули">
              <div className="space-y-5">
                <SelectField
                  label="Отслеживание местоположения"
                  value={formData.requestUpdates}
                  onChange={(v: string) => handleChange('requestUpdates', v)}
                  options={[
                    { value: 'DONOTTRACK', label: 'Не активно (используются только данные сторонних приложений)' },
                    { value: 'GPS', label: 'Отслеживать по GPS' },
                    { value: 'WIFI', label: 'Отслеживать по Wi-Fi (должны быть включены сервисы Google)' },
                  ]}
                />
                <div className="grid grid-cols-3 gap-4">
                  <SelectField label="Bluetooth" value={formData.bluetooth} onChange={(v: string) => handleChange('bluetooth', v)} options={[{ value: 'any', label: 'Любой' }, { value: 'off', label: 'Выкл' }, { value: 'on', label: 'Вкл' }]} />
                  <SelectField label="Wi-Fi" value={formData.wifi} onChange={(v: string) => handleChange('wifi', v)} options={[{ value: 'any', label: 'Любой' }, { value: 'off', label: 'Выкл' }, { value: 'on', label: 'Вкл' }]} />
                  <SelectField label="Моб. данные" value={formData.mobileData} onChange={(v: string) => handleChange('mobileData', v)} options={[{ value: 'any', label: 'Любой' }, { value: 'off', label: 'Выкл' }, { value: 'on', label: 'Вкл' }]} />
                  <SelectField label="GPS" value={formData.gps} onChange={(v: string) => handleChange('gps', v)} options={[{ value: 'any', label: 'Любой' }, { value: 'off', label: 'Выкл' }, { value: 'on', label: 'Вкл' }]} />
                </div>
                <Toggle checked={formData.showWifi} onChange={(v: boolean) => handleChange('showWifi', v)} label="Настройки Wi-Fi при ошибке подключения" />
              </div>
            </FormCard>

            <FormCard title="Экран и звук">
              <div className="space-y-5">
                <SelectField label="Управление яркостью" value={formData.brightnessMode} onChange={(v: string) => handleChange('brightnessMode', v)} options={[{ value: 'none', label: 'Нет' }, { value: 'manual', label: 'Значение' }, { value: 'auto', label: 'Авто' }]} />
                {formData.brightnessMode === 'manual' && (
                  <div className="bg-gray-50 p-3 rounded-lg">
                    <label className="block text-sm font-medium text-gray-700 mb-2">Яркость: {formData.brightness}%</label>
                    <input type="range" min="0" max="100" value={formData.brightness} onChange={(e) => handleChange('brightness', parseInt(e.target.value))} className="w-full h-2 bg-gray-200 rounded-lg appearance-none cursor-pointer accent-indigo-600" />
                  </div>
                )}
                <Toggle checked={formData.manageTimeout} onChange={(v: boolean) => handleChange('manageTimeout', v)} label="Управление таймаутом экрана" />
                {formData.manageTimeout && <InputField label="Таймаут (с)" type="number" value={formData.timeout} onChange={(v: string) => handleChange('timeout', parseInt(v))} />}
                <Toggle checked={formData.lockVolume} onChange={(v: boolean) => handleChange('lockVolume', v)} label="Блокировка громкости" />
                <Toggle checked={formData.manageVolume} onChange={(v: boolean) => handleChange('manageVolume', v)} label="Управление громкостью" />
                {formData.manageVolume && (
                  <div className="bg-gray-50 p-3 rounded-lg">
                    <label className="block text-sm font-medium text-gray-700 mb-2">Громкость: {formData.volume}%</label>
                    <input type="range" min="0" max="100" value={formData.volume} onChange={(e) => handleChange('volume', parseInt(e.target.value))} className="w-full h-2 bg-gray-200 rounded-lg appearance-none cursor-pointer accent-indigo-600" />
                  </div>
                )}
              </div>
            </FormCard>

            <FormCard title="Обновления и время">
              <div className="space-y-5">
                <SelectField
                  label="Управление временной зоной"
                  value={formData.timeZoneMode}
                  onChange={(v: string) => {
                    handleChange('timeZoneMode', v);
                    if (v === 'auto') handleChange('timeZone', 'auto');
                    else if (v === 'none') handleChange('timeZone', '');
                  }}
                  options={[
                    { value: 'none', label: 'Не управлять' },
                    { value: 'auto', label: 'Автоматически' },
                    { value: 'manual', label: 'Вручную' },
                  ]}
                />
                {formData.timeZoneMode === 'manual' && (
                  <InputField label="Временная зона" value={formData.timeZone} onChange={(v: string) => handleChange('timeZone', v)} placeholder="Europe/Moscow" />
                )}
                <SelectField
                  label="Обновление системы"
                  value={formData.systemUpdateType}
                  onChange={(v: string) => handleChange('systemUpdateType', parseInt(v))}
                  options={[
                    { value: '0', label: 'Любой' },
                    { value: '1', label: 'Немедленно' },
                    { value: '2', label: 'По расписанию' },
                    { value: '3', label: 'По запросу' },
                  ]}
                />
                {formData.systemUpdateType === 2 && (
                  <div className="grid grid-cols-2 gap-4 bg-gray-50 p-3 rounded-lg">
                    <InputField label="С" type="time" value={formData.systemUpdateFrom} onChange={(v: string) => handleChange('systemUpdateFrom', v)} />
                    <InputField label="До" type="time" value={formData.systemUpdateTo} onChange={(v: string) => handleChange('systemUpdateTo', v)} />
                  </div>
                )}
                <Toggle checked={formData.scheduleAppUpdate} onChange={(v: boolean) => handleChange('scheduleAppUpdate', v)} label="Обновление приложений по расписанию" />
                {formData.scheduleAppUpdate && (
                  <div className="grid grid-cols-2 gap-4 bg-gray-50 p-3 rounded-lg">
                    <InputField label="С" type="time" value={formData.appUpdateFrom} onChange={(v: string) => handleChange('appUpdateFrom', v)} />
                    <InputField label="До" type="time" value={formData.appUpdateTo} onChange={(v: string) => handleChange('appUpdateTo', v)} />
                  </div>
                )}
              </div>
            </FormCard>

            <FormCard title="Приложения и Push">
              <div className="space-y-5">
                <SelectField
                  label="Разрешения для других приложений"
                  value={formData.appPermissions}
                  onChange={(v: string) => handleChange('appPermissions', v)}
                  options={[
                    { value: 'auto_all', label: 'Авто: все разрешения' },
                    { value: 'auto_ask_location', label: 'Авто: все, запрашивать локацию' },
                    { value: 'auto_deny_location', label: 'Авто: все, отклонять локацию' },
                    { value: 'ask_user', label: 'Спрашивать пользователя' },
                  ]}
                />
                <SelectField
                  label="Push-уведомления"
                  value={formData.pushOptions}
                  onChange={(v: string) => handleChange('pushOptions', v)}
                  options={[
                    { value: 'mqttAlarm', label: 'MQTT (доставка в спящем режиме)' },
                    { value: 'polling', label: 'Опрос URL по HTTP' },
                  ]}
                />
                <SelectField
                  label="Время Keep-Alive"
                  value={formData.keepaliveTime}
                  onChange={(v: string) => handleChange('keepaliveTime', parseInt(v))}
                  options={[
                    { value: '60', label: '1 минута' },
                    { value: '120', label: '2 минуты' },
                    { value: '180', label: '3 минуты' },
                    { value: '300', label: '5 минут' },
                    { value: '600', label: '10 минут' },
                    { value: '900', label: '15 минут' },
                  ]}
                />
                <Toggle checked={formData.runDefaultLauncher} onChange={(v: boolean) => handleChange('runDefaultLauncher', v)} label="Запускать с другим лаунчером" />
                <Toggle checked={formData.autostartForeground} onChange={(v: boolean) => handleChange('autostartForeground', v)} label="Показывать приложения после автозапуска" />
              </div>
            </FormCard>
          </div>
        )}

        {/* ==================== TAB 1: Настройки дизайна ==================== */}
        {activeTab === 1 && (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <FormCard title="Основные цвета">
              <div className="space-y-5">
                <Toggle checked={formData.useDefaultDesign} onChange={(v: boolean) => handleChange('useDefaultDesign', v)} label="Использовать дизайн по умолчанию" />
                {!formData.useDefaultDesign && (
                  <>
                    <div className="flex items-center space-x-4">
                      <input type="color" value={formData.backgroundColor} onChange={(e) => handleChange('backgroundColor', e.target.value)} className="w-12 h-12 border-0 cursor-pointer rounded-md shadow-sm" />
                      <InputField label="Цвет фона" value={formData.backgroundColor} onChange={(v: string) => handleChange('backgroundColor', v)} />
                    </div>
                    <div className="flex items-center space-x-4">
                      <input type="color" value={formData.textColor} onChange={(e) => handleChange('textColor', e.target.value)} className="w-12 h-12 border-0 cursor-pointer rounded-md shadow-sm" />
                      <InputField label="Цвет текста" value={formData.textColor} onChange={(v: string) => handleChange('textColor', v)} />
                    </div>
                  </>
                )}
              </div>
            </FormCard>

            <FormCard title="Обои и интерфейс">
              <div className="space-y-5">
                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-1">Фоновое изображение (рабочий стол)</label>
                  <div className="flex items-center space-x-2">
                    <input type="text" value={formData.backgroundImageUrl} onChange={(e) => handleChange('backgroundImageUrl', e.target.value)} placeholder="https://example.com/home.png" className="block w-full rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5" />
                    <button
                      type="button"
                      onClick={() => {
                        const input = document.createElement('input');
                        input.type = 'file';
                        input.accept = 'image/*';
                        input.onchange = async (e) => {
                          const file = (e.target as HTMLInputElement).files?.[0];
                          if (file) {
                            const { url } = await uploadFile(file);
                            handleChange('backgroundImageUrl', url);
                          }
                        };
                        input.click();
                      }}
                      className="bg-gray-100 hover:bg-gray-200 rounded-lg px-4 py-2.5 text-sm font-medium text-gray-700 transition-colors whitespace-nowrap"
                    >
                      Загрузить
                    </button>
                  </div>
                </div>

                <div>
                  <label className="block text-sm font-medium text-gray-700 mb-1">Заставка (экран блокировки)</label>
                  <div className="flex items-center space-x-2">
                    <input type="text" value={formData.lockScreenImageUrl} onChange={(e) => handleChange('lockScreenImageUrl', e.target.value)} placeholder="https://example.com/lock.png" className="block w-full rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5" />
                    <button
                      type="button"
                      onClick={() => {
                        const input = document.createElement('input');
                        input.type = 'file';
                        input.accept = 'image/*';
                        input.onchange = async (e) => {
                          const file = (e.target as HTMLInputElement).files?.[0];
                          if (file) {
                            const { url } = await uploadFile(file);
                            handleChange('lockScreenImageUrl', url);
                          }
                        };
                        input.click();
                      }}
                      className="bg-gray-100 hover:bg-gray-200 rounded-lg px-4 py-2.5 text-sm font-medium text-gray-700 transition-colors whitespace-nowrap"
                    >
                      Загрузить
                    </button>
                  </div>
                </div>

                <SelectField label="Что менять на устройстве" value={formData.wallpaperChangeMode} onChange={(v: string) => handleChange('wallpaperChangeMode', v)} options={[
                  { value: 'BOTH', label: 'Оба (рабочий стол и заставка)' },
                  { value: 'HOME', label: 'Только рабочий стол' },
                  { value: 'LOCK', label: 'Только заставка' },
                  { value: 'NONE', label: 'Не менять' },
                ]} />

                <SelectField label="Размер иконок" value={formData.iconSize} onChange={(v: string) => handleChange('iconSize', v)} options={[
                  { value: '100', label: 'Маленькие' },
                  { value: '120', label: 'Средние (+20%)' },
                  { value: '140', label: 'Большие (+40%)' },
                ]} />
                <SelectField label="Заголовок рабочего стола" value={formData.title} onChange={(v: string) => handleChange('title', v)} options={[
                  { value: 'none', label: 'Нет' },
                  { value: 'deviceId', label: 'ID устройства' },
                  { value: 'description', label: 'Описание' },
                  { value: 'CUSTOM', label: 'Шаблон' },
                ]} />
                <SelectField label="Ориентация" value={formData.orientation} onChange={(v: string) => handleChange('orientation', v)} options={[
                  { value: 'UNSPECIFIED', label: 'Не фиксировать' },
                  { value: 'PORTRAIT', label: 'Портретная' },
                  { value: 'LANDSCAPE', label: 'Альбомная' },
                ]} />
              </div>
            </FormCard>
          </div>
        )}

                 {/* ==================== TAB 2: Приложения ==================== */}
        {activeTab === 2 && (
          <FormCard title="Управление приложениями">
            <div className="mb-6 flex gap-3">
              <input type="text" placeholder="Поиск по названию или пакету..." className="flex-1 rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5" id="appSearch" />
              <button onClick={() => { /* TODO: поиск */ }} className="bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm">Найти</button>
            </div>

            {formData.applications.length === 0 ? (
              <div className="px-6 py-10 text-center text-gray-500 border rounded-lg border-gray-200">Нет добавленных приложений</div>
            ) : (
              <>
                {/* ================= ТАБЛИЦА ДЛЯ ПК (от md) ================= */}
                <div className="hidden md:block overflow-x-auto rounded-lg border border-gray-200">
                  <table className="w-full table-fixed divide-y divide-gray-200">
                    <thead className="bg-gray-50">
                      <tr>
                        <th className="px-2 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[18%]">Приложение</th>
                        <th className="px-2 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[13%]">Действие</th>
                        <th className="px-2 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[10%]">Ярлык</th>
                        <th className="px-2 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[20%]">Версия</th>
                        <th className="px-2 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[9%]">Порядок</th>
                        <th className="px-2 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[9%]">Код кнопки</th>
                        <th className="px-2 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[7%]">Нижняя строка</th>
                        <th className="px-2 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[7%]">Долгое нажатие</th>
                        <th className="px-2 py-3 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider w-[7%]"></th>
                      </tr>
                    </thead>
                    <tbody className="bg-white divide-y divide-gray-200">
                      {formData.applications.map((app) => (
                        <tr key={app.id} className="hover:bg-gray-50 transition-colors">
                          <td className="px-2 py-4 text-sm font-medium text-gray-900 truncate" title={app.name}>
                            {app.name}
                          </td>
                          <td className="px-2 py-4">
                            <select
                              value={app.remove ? 'remove' : 'install'}
                              onChange={(e) => updateApplication(app.id, 'remove', e.target.value === 'remove')}
                              className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 bg-white"
                            >
                              <option value="install">Установить</option>
                              <option value="remove">Удалить</option>
                            </select>
                          </td>
                          <td className="px-2 py-4">
                            <select
                              value={app.showIcon ? 'show' : 'hide'}
                              onChange={(e) => updateApplication(app.id, 'showIcon', e.target.value === 'show')}
                              className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 bg-white"
                            >
                              <option value="show">Да</option>
                              <option value="hide">Нет</option>
                            </select>
                          </td>
                          <td className="px-2 py-4">
                            <select
                              value={app.versionId ?? ''}
                              onChange={(e) => updateApplication(app.id, 'versionId', e.target.value ? Number(e.target.value) : null)}
                              className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 bg-white"
                              title="Авто: последняя версия под архитектуру устройства"
                            >
                              <option value="">Авто</option>
                              {(versionsMap[app.id] || []).map(v => (
                                <option key={v.id} value={v.id}>
                                  {v.version || 'v?'} / {v.archType}{v.deprecated ? ' (устар.)' : ''}
                                </option>
                              ))}
                            </select>
                          </td>
                          <td className="px-2 py-4">
                            <input type="number" value={app.sortOrder} onChange={(e) => updateApplication(app.id, 'sortOrder', parseInt(e.target.value) || 0)} className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 text-center" />
                          </td>
                          <td className="px-2 py-4">
                            <input type="number" value={app.keycode} onChange={(e) => updateApplication(app.id, 'keycode', parseInt(e.target.value) || 0)} className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 text-center" />
                          </td>
                          <td className="px-2 py-4">
                            <select value={app.bottom ? 'true' : 'false'} onChange={(e) => updateApplication(app.id, 'bottom', e.target.value === 'true')} className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 bg-white text-center">
                              <option value="true">Да</option>
                              <option value="false">Нет</option>
                            </select>
                          </td>
                          <td className="px-2 py-4">
                            <select value={app.longtap ? 'true' : 'false'} onChange={(e) => updateApplication(app.id, 'longtap', e.target.value === 'true')} className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 bg-white text-center">
                              <option value="true">Да</option>
                              <option value="false">Нет</option>
                            </select>
                          </td>
                          <td className="px-2 py-4 text-center">
                            <button onClick={() => removeApplication(app.id)} className="text-red-500 hover:text-red-700 transition-colors" title="Удалить">
                              <Trash2 className="w-4 h-4 mx-auto" />
                            </button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>

                {/* ================= КАРТОЧКИ ДЛЯ МОБИЛЬНЫХ (до md) ================= */}
                <div className="block md:hidden space-y-4">
                  {formData.applications.map((app) => (
                    <div key={app.id} className="bg-white border border-gray-200 rounded-lg p-4 space-y-3">
                      <div className="flex justify-between items-start">
                        <span className="font-medium text-gray-900 break-all">{app.name}</span>
                        <button onClick={() => removeApplication(app.id)} className="text-red-500 hover:text-red-700 flex-shrink-0 ml-2">
                          <Trash2 className="w-5 h-5" />
                        </button>
                      </div>
                      
                      <div className="grid grid-cols-2 gap-3 text-sm">
                        <div>
                          <label className="text-xs text-gray-500 block mb-1">Действие</label>
                          <select
                            value={app.remove ? 'remove' : 'install'}
                            onChange={(e) => updateApplication(app.id, 'remove', e.target.value === 'remove')}
                            className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5 bg-white"
                          >
                            <option value="install">Установить</option>
                            <option value="remove">Удалить</option>
                          </select>
                        </div>
                        <div>
                          <label className="text-xs text-gray-500 block mb-1">Ярлык</label>
                          <select
                            value={app.showIcon ? 'show' : 'hide'}
                            onChange={(e) => updateApplication(app.id, 'showIcon', e.target.value === 'show')}
                            className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5 bg-white"
                          >
                            <option value="show">Показывать</option>
                            <option value="hide">Скрыть</option>
                          </select>
                        </div>
                        <div className="col-span-2">
                          <label className="text-xs text-gray-500 block mb-1">Версия</label>
                          <select
                            value={app.versionId ?? ''}
                            onChange={(e) => updateApplication(app.id, 'versionId', e.target.value ? Number(e.target.value) : null)}
                            className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5 bg-white"
                          >
                            <option value="">Авто (последняя под arch)</option>
                            {(versionsMap[app.id] || []).map(v => (
                              <option key={v.id} value={v.id}>
                                {v.version || 'v?'} / {v.archType}{v.deprecated ? ' (устар.)' : ''}
                              </option>
                            ))}
                          </select>
                        </div>
                        <div>
                          <label className="text-xs text-gray-500 block mb-1">Порядок</label>
                          <input type="number" value={app.sortOrder} onChange={(e) => updateApplication(app.id, 'sortOrder', parseInt(e.target.value) || 0)} className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5" />
                        </div>
                        <div>
                          <label className="text-xs text-gray-500 block mb-1">Код кнопки</label>
                          <input type="number" value={app.keycode} onChange={(e) => updateApplication(app.id, 'keycode', parseInt(e.target.value) || 0)} className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5" />
                        </div>
                        <div>
                          <label className="text-xs text-gray-500 block mb-1">Нижняя строка</label>
                          <select value={app.bottom ? 'true' : 'false'} onChange={(e) => updateApplication(app.id, 'bottom', e.target.value === 'true')} className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5 bg-white">
                            <option value="true">Да</option>
                            <option value="false">Нет</option>
                          </select>
                        </div>
                        <div>
                          <label className="text-xs text-gray-500 block mb-1">Долгое нажатие</label>
                          <select value={app.longtap ? 'true' : 'false'} onChange={(e) => updateApplication(app.id, 'longtap', e.target.value === 'true')} className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5 bg-white">
                            <option value="true">Да</option>
                            <option value="false">Нет</option>
                          </select>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </>
            )}
          </FormCard>
        )}

        {/* ==================== TAB 3: Настройки MDM ==================== */}
        {activeTab === 3 && (
          <>
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <FormCard title="Режим киоска">
                <div className="space-y-2 divide-y divide-gray-100">
                  <Toggle checked={formData.kioskMode} onChange={(v: boolean) => handleChange('kioskMode', v)} label="Режим киоска" />
                  {formData.kioskMode && (
                    <>
                      <div className="pt-3">
                        <label className="block text-sm font-medium text-gray-700 mb-1">
                          Основное приложение (запускается в киоске) *
                        </label>
                        <select
                          value={appOptions.some(o => o.pkg === formData.mainApp)
                            ? formData.mainApp
                            : (formData.mainApp ? '__custom__' : '')}
                          onChange={(e) => handleChange('mainApp', e.target.value === '__custom__' ? '' : e.target.value)}
                          disabled={applicationsLoading && appOptions.length === 0}
                          className="block w-full rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-white"
                        >
                          <option value="">
                            {applicationsLoading && appOptions.length === 0
                              ? 'Загрузка приложений…'
                              : '— не выбрано —'}
                          </option>
                          <option value={MDM_LAUNCHER_PKG}>
                            Сам лаунчер MDM ({MDM_LAUNCHER_PKG})
                          </option>
                          {appOptions.map(o => (
                            <option key={o.id ?? o.pkg} value={o.pkg}>
                              {o.name} ({o.pkg})
                            </option>
                          ))}
                          {formData.mainApp && !appOptions.some(o => o.pkg === formData.mainApp) && (
                            <option value="__custom__">{formData.mainApp} (нет в каталоге)</option>
                          )}
                        </select>
                        <input
                          type="text"
                          value={formData.mainApp}
                          onChange={(e) => handleChange('mainApp', e.target.value)}
                          placeholder={MDM_LAUNCHER_PKG}
                          className={`mt-2 block w-full rounded-lg shadow-sm sm:text-sm border px-4 py-2.5 ${
                            formData.mainApp && !PACKAGE_ID_RE.test(formData.mainApp.trim())
                              ? 'border-red-400 focus:border-red-500 focus:ring-red-500'
                              : 'border-gray-300 focus:border-indigo-500 focus:ring-indigo-500'
                          }`}
                        />
                        <p className="text-xs text-gray-500 mt-1">
                          Пакет приложения, которое устройство запускает в режиме киоска (main_app).
                          Без него киоск на устройстве не включится. Для киоска на самом лаунчере выберите «Сам лаунчер MDM».
                        </p>
                        {formData.kioskMode && !formData.mainApp.trim() && (
                          <p className="text-xs text-red-600 mt-1">
                            Укажите основное приложение — иначе режим киоска не запустится на устройстве.
                          </p>
                        )}
                      </div>
                      <Toggle checked={formData.kioskHome} onChange={(v: boolean) => handleChange('kioskHome', v)} label="Разрешить кнопку Home" />
                      <Toggle checked={formData.kioskRecents} onChange={(v: boolean) => handleChange('kioskRecents', v)} label="Разрешить кнопку Recents" />
                      <Toggle checked={formData.kioskNotifications} onChange={(v: boolean) => handleChange('kioskNotifications', v)} label="Разрешить уведомления" />
                      <Toggle checked={formData.kioskSystemInfo} onChange={(v: boolean) => handleChange('kioskSystemInfo', v)} label="Разрешить инфо в статус-баре" />
                      <Toggle checked={formData.kioskKeyguard} onChange={(v: boolean) => handleChange('kioskKeyguard', v)} label="Разрешить блокировку экрана" />
                      <Toggle checked={formData.kioskLockButtons} onChange={(v: boolean) => handleChange('kioskLockButtons', v)} label="Блокировка кнопки питания" />
                      <Toggle checked={formData.kioskExit} onChange={(v: boolean) => handleChange('kioskExit', v)} label="Кнопка выхода из киоска" />
                    </>
                  )}
                </div>
              </FormCard>

              <FormCard title="Сеть и серверы">
                <div className="space-y-5">
                  <InputField label="WiFi SSID" value={formData.wifiSsid} onChange={(v: string) => handleChange('wifiSsid', v)} />
                  <InputField label="WiFi пароль" type="password" value={formData.wifiPassword} onChange={(v: string) => handleChange('wifiPassword', v)} />
                  <SelectField label="Тип защиты WiFi" value={formData.wifiSecurity} onChange={(v: string) => handleChange('wifiSecurity', v)} options={[
                    { value: 'NONE', label: 'NONE' },
                    { value: 'WPA', label: 'WPA' },
                    { value: 'WEP', label: 'WEP' },
                    { value: 'EAP', label: 'EAP' },
                  ]} />
                  <InputField label="Другие записи QR-кода" value={formData.qrCodeKey} onChange={(v: string) => handleChange('qrCodeKey', v)} />
                  <Toggle checked={formData.configureViaMobile} onChange={(v: boolean) => handleChange('configureViaMobile', v)} label="Настраивать через мобильную сеть" />
                  <InputField label="URL нового сервера" value={formData.newServerUrl} onChange={(v: string) => handleChange('newServerUrl', v)} placeholder="https://" />
                  <div>
                    <label className="block text-sm font-medium text-gray-700 mb-1">Ограничения</label>
                    <textarea value={formData.restrictions} onChange={(e) => handleChange('restrictions', e.target.value)} rows={3} className="block w-full rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5" />
                  </div>
                </div>
              </FormCard>
            </div>

            <FormCard title="Детальная информация">
              <div className="space-y-5">
                <Toggle checked={formData.detailedInfoEnabled} onChange={(v: boolean) => handleChange('detailedInfoEnabled', v)} label="Передавать детальную информацию" />
                {formData.detailedInfoEnabled && (
                  <>
                    <SelectField
                      label="Интервал сбора данных"
                      value={String(formData.detailedInfoIntervalMins)}
                      onChange={(v: string) => handleChange('detailedInfoIntervalMins', parseInt(v))}
                      options={[
                        { value: '15',   label: '15 минут' },
                        { value: '30',   label: '30 минут' },
                        { value: '60',   label: '1 час' },
                        { value: '120',  label: '2 часа' },
                        { value: '360',  label: '6 часов' },
                        { value: '720',  label: '12 часов' },
                        { value: '1440', label: '24 часа' },
                      ]}
                    />
                    <InputField
                      label="Время хранения данных (дни)"
                      type="number"
                      value={formData.detailedInfoRetentionDays}
                      onChange={(v: string) => handleChange('detailedInfoRetentionDays', Math.max(1, parseInt(v) || 1))}
                      placeholder="7"
                    />
                    <p className="text-xs text-gray-500 -mt-2">
                      Данные старше указанного срока автоматически удаляются с сервера.
                      Рекомендуется 7–30 дней.
                    </p>
                    <InputField
                      label="Хранение логов устройства (дни)"
                      type="number"
                      value={formData.logRetentionDays}
                      onChange={(v: string) => handleChange('logRetentionDays', Math.max(0, parseInt(v) || 0))}
                      placeholder="30"
                    />
                    <p className="text-xs text-gray-500 -mt-2">
                      Удалённые логи старше указанного срока удаляются с сервера автоматически
                      (ночью). <code className="font-mono">0</code> — не удалять автоматически.
                      По умолчанию 30 дней.
                    </p>
                  </>
                )}
              </div>
            </FormCard>

            <FormCard title="Настройка логирования">
              <div className="mb-6">
                <button
                  type="button"
                  onClick={openAddRule}
                  className="bg-white border border-gray-300 hover:bg-gray-50 text-gray-700 rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center space-x-2"
                >
                  <span>+</span><span>Добавить правило</span>
                </button>
              </div>
              <div className="overflow-x-auto rounded-lg border border-gray-200">
                <table className="min-w-full divide-y divide-gray-200">
                  <thead className="bg-gray-50">
                    <tr>
                      <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Наименование правила</th>
                      <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-24">Активно</th>
                      <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-32">Уровень</th>
                      <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Фильтр</th>
                      <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Приложение</th>
                      <th className="px-6 py-3 text-right text-xs font-semibold text-gray-600 uppercase tracking-wider w-40">Действия</th>
                    </tr>
                  </thead>
                  <tbody className="bg-white divide-y divide-gray-200">
                    {formData.loggingRules.length === 0 ? (
                      <tr>
                        <td colSpan={6} className="px-6 py-10 text-center text-gray-500">Нет добавленных правил</td>
                      </tr>
                    ) : (
                      formData.loggingRules.map((rule, idx) => {
                        const app = allApplications.find(a => a.packageName === rule.packageId);
                        const appDisplay = rule.packageId
                          ? (app ? `${app.name} (${rule.packageId})` : rule.packageId)
                          : null;
                        return (
                          <tr key={idx} className="hover:bg-gray-50 transition-colors">
                            <td className="px-6 py-4 whitespace-nowrap text-sm font-medium text-gray-900">{rule.name}</td>
                            <td className="px-6 py-4 whitespace-nowrap">
                              <span className={`inline-flex px-2 py-1 text-xs font-semibold rounded-full ${rule.active ? 'bg-green-100 text-green-800' : 'bg-gray-100 text-gray-600'}`}>
                                {rule.active ? 'Да' : 'Нет'}
                              </span>
                            </td>
                            <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-700">{levelName(rule.logLevel)}</td>
                            <td className="px-6 py-4 text-sm text-gray-700 max-w-xs truncate" title={rule.filter}>{rule.filter || '—'}</td>
                            <td className="px-6 py-4 whitespace-nowrap text-sm text-gray-700">
                              {appDisplay ? <code className="text-xs text-gray-700">{appDisplay}</code> : <span className="text-gray-400">Все приложения</span>}
                            </td>
                            <td className="px-6 py-4 whitespace-nowrap text-right text-sm space-x-3">
                              <button type="button" onClick={() => openEditRule(idx)} className="text-indigo-600 hover:text-indigo-800 font-medium">Редактировать</button>
                              <button type="button" onClick={() => removeRule(idx)} className="text-red-500 hover:text-red-700 font-medium">Удалить</button>
                            </td>
                          </tr>
                        );
                      })
                    )}
                  </tbody>
                </table>
              </div>
            </FormCard>

            <FormCard title="Соответствие требованиям безопасности">
              <div className="mb-4">
                <Toggle
                  checked={formData.complianceEnabled}
                  onChange={(v: boolean) => handleChange('complianceEnabled', v)}
                  label="Оценивать соответствие устройств политике"
                />
                <p className="text-xs text-gray-500 mt-1">
                  Статус считается на существующих данных парка (версия Android, снимки
                  подробной информации, время последней связи) — без изменений на клиенте.
                  Устройства получат статус <b>Соответствует</b>, <b>Нарушение</b> или
                  <b> Неизвестно</b> (данных ещё нет).
                </p>
              </div>

              {formData.complianceEnabled && (
                <>
                  <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 mb-4">
                    <InputField
                      label="Минимальная версия Android (API level)"
                      type="number"
                      value={formData.complianceMinApiLevel ?? ''}
                      onChange={(v: string) => handleChange('complianceMinApiLevel',
                        v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))}
                      placeholder="например, 26"
                    />
                    <InputField
                      label="Макс. время без связи (часы)"
                      type="number"
                      value={formData.complianceMaxStaleHours ?? ''}
                      onChange={(v: string) => handleChange('complianceMaxStaleHours',
                        v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))}
                      placeholder="например, 48"
                    />
                    <InputField
                      label="Мин. заряд батареи (%)"
                      type="number"
                      value={formData.complianceMinBatteryLevel ?? ''}
                      onChange={(v: string) => handleChange('complianceMinBatteryLevel',
                        v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))}
                      placeholder="например, 20"
                    />
                  </div>
                  <div className="space-y-2">
                    <Toggle
                      checked={formData.complianceRequireGps}
                      onChange={(v: boolean) => handleChange('complianceRequireGps', v)}
                      label="Требовать включённый GPS"
                    />
                    <Toggle
                      checked={formData.complianceRequireWifi}
                      onChange={(v: boolean) => handleChange('complianceRequireWifi', v)}
                      label="Требовать включённый Wi-Fi"
                    />
                    <Toggle
                      checked={formData.complianceForbidBluetooth}
                      onChange={(v: boolean) => handleChange('complianceForbidBluetooth', v)}
                      label="Запрещать включённый Bluetooth"
                    />
                    <Toggle
                      checked={formData.complianceForbidUsbStorage}
                      onChange={(v: boolean) => handleChange('complianceForbidUsbStorage', v)}
                      label="Запрещать USB-накопители"
                    />
                  </div>
                  <p className="text-xs text-gray-500 mt-4">
                    Пустое числовое поле = требование не проверяется. Политика применяется
                    к устройствам этой конфигурации; при изменении оценки пересчитываются сразу.
                  </p>
                </>
              )}
            </FormCard>

            {/* ===== Безопасность (G9): шифрование, пароль, VPN ===== */}
            <FormCard title="Безопасность устройства">
              <div className="space-y-2 mb-4">
                <Toggle
                  checked={formData.requireEncryption}
                  onChange={(v: boolean) => handleChange('requireEncryption', v)}
                  label="Требовать шифрование хранилища"
                />
                <p className="text-xs text-gray-500">
                  На современных устройствах (Android 7+) хранилище уже зашифровано — это
                  требование <b>проверяется</b>, а не включается. Статус приходит в отчёте
                  устройства и попадает в оценку соответствия.
                </p>
              </div>

              <div className="grid grid-cols-1 lg:grid-cols-3 gap-4 mb-4">
                <InputField
                  label="Мин. длина пароля/PIN"
                  type="number"
                  value={formData.passwordMinLength ?? ''}
                  onChange={(v: string) => handleChange('passwordMinLength',
                    v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))}
                  placeholder="например, 6"
                />
                <InputField
                  label="Срок действия пароля (дни)"
                  type="number"
                  value={formData.passwordExpirationDays ?? ''}
                  onChange={(v: string) => handleChange('passwordExpirationDays',
                    v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))}
                  placeholder="например, 90"
                />
                <InputField
                  label="Тайм-аут блокировки экрана (сек)"
                  type="number"
                  value={formData.keyguardTimeoutSecs ?? ''}
                  onChange={(v: string) => handleChange('keyguardTimeoutSecs',
                    v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))}
                  placeholder="например, 300"
                />
              </div>

              <div className="border-t pt-4">
                <Toggle
                  checked={formData.vpnEnabled}
                  onChange={(v: boolean) => handleChange('vpnEnabled', v)}
                  label="Настроить VPN (always-on)"
                />
                {formData.vpnEnabled && (
                  <div className="mt-3 space-y-3">
                    <InputField
                      label="Пакет VPN-приложения"
                      value={formData.vpnPackage}
                      onChange={(v: string) => handleChange('vpnPackage', v)}
                      placeholder="например, kz.gamma.certexvpn"
                    />
                    <p className="text-xs text-gray-500 -mt-2">
                      Пакет должен быть установлен на устройстве (можно добавить его в
                      приложения конфигурации выше). Профиль VPN настраивает само приложение —
                      панель не хранит ключи и пароли.
                    </p>
                    <Toggle
                      checked={formData.vpnAlwaysOn}
                      onChange={(v: boolean) => handleChange('vpnAlwaysOn', v)}
                      label="Всегда держать VPN включённым"
                    />
                    <Toggle
                      checked={formData.vpnLockdown}
                      onChange={(v: boolean) => handleChange('vpnLockdown', v)}
                      label="VPN lockdown (блокировать трафик без VPN)"
                    />
                    {formData.vpnLockdown && (
                      <div className="bg-amber-50 border border-amber-200 text-amber-800 px-4 py-3 rounded-lg text-sm">
                        <b>Внимание.</b> При включённом lockdown устройство без работающего VPN
                        теряет связь с сервером — вернуть управление можно только физическим
                        доступом. Применяйте осознанно (требуется подтверждение при сохранении).
                      </div>
                    )}
                  </div>
                )}
              </div>

              <CertificateSelector
                certificates={certificates}
                selectedIds={formData.certificateIds}
                onChange={(next) => handleChange('certificateIds', next)}
              />
            </FormCard>
          </>
        )}

                {/* ==================== TAB 4: Настройки приложений ==================== */}
        {activeTab === 4 && (
          <FormCard title="Настройки приложений">
            <p className="text-sm text-gray-500 mb-4">
              Параметры, которые лаунчер и сторонние приложения читают на устройстве по ключу
              <code className="mx-1 px-1.5 py-0.5 bg-gray-100 rounded text-xs">&lt;packageId&gt;.&lt;имя&gt;</code>.
              Например, <code className="px-1.5 py-0.5 bg-gray-100 rounded text-xs">location_update_time</code>
              {' '}включает сбор геолокации и задаёт интервал в секундах.
            </p>

            <div className="mb-6">
              <button
                type="button"
                onClick={addAppSetting}
                className="bg-white border border-gray-300 hover:bg-gray-50 text-gray-700 rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center space-x-2"
              >
                <span>+</span><span>Добавить настройку</span>
              </button>
            </div>

            <div className="overflow-x-auto rounded-lg border border-gray-200">
              <table className="min-w-full divide-y divide-gray-200">
                <thead className="bg-gray-50">
                  <tr>
                    <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Настройка</th>
                    <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Приложение (packageId)</th>
                    <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Значение</th>
                    <th className="px-6 py-3 text-right text-xs font-semibold text-gray-600 uppercase tracking-wider w-32">Удалить</th>
                  </tr>
                </thead>
                <tbody className="bg-white divide-y divide-gray-200">
                  {formData.applicationSettings.length === 0 ? (
                    <tr>
                      <td colSpan={4} className="px-6 py-10 text-center text-gray-500">Нет добавленных настроек</td>
                    </tr>
                  ) : (
                    formData.applicationSettings.map((setting, idx) => {
                      const meta = appSettingMeta(setting.settingName);
                      const isNumeric = setting.settingName === 'location_update_time'
                        || setting.settingName === 'kiosk_restart_delay_ms';
                      return (
                        <tr key={idx} className="hover:bg-gray-50 transition-colors align-top">
                          <td className="px-6 py-4 text-sm">
                            <select
                              value={meta ? setting.settingName : '__custom__'}
                              onChange={(e) => {
                                if (e.target.value === '__custom__') {
                                  updateAppSetting(idx, 'settingName', '');
                                  return;
                                }
                                const picked = KNOWN_APP_SETTINGS.find(k => k.name === e.target.value);
                                if (picked) {
                                  updateAppSetting(idx, 'settingName', picked.name);
                                  updateAppSetting(idx, 'settingValue', picked.defaultValue);
                                }
                              }}
                              className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5 bg-white"
                            >
                              {KNOWN_APP_SETTINGS.map(k => (
                                <option key={k.name} value={k.name}>{k.label}</option>
                              ))}
                              <option value="__custom__">Другая (ввести имя)…</option>
                            </select>
                            {(!meta || setting.settingName === '') && (
                              <input
                                type="text"
                                value={setting.settingName}
                                onChange={(e) => updateAppSetting(idx, 'settingName', e.target.value.trim())}
                                placeholder="location_update_time"
                                className="mt-2 w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-2 py-1.5 font-mono"
                              />
                            )}
                            {meta && <p className="text-xs text-gray-400 mt-1">{meta.hint}</p>}
                            {!meta && setting.settingName && (
                              <p className="text-xs text-gray-400 mt-1 font-mono">{setting.settingName}</p>
                            )}
                          </td>
                          <td className="px-6 py-4 text-sm">
                            <input
                              type="text"
                              value={setting.packageId}
                              onChange={(e) => updateAppSetting(idx, 'packageId', e.target.value.trim())}
                              placeholder={MDM_LAUNCHER_PKG}
                              className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5 font-mono"
                            />
                            {setting.packageId === MDM_LAUNCHER_PKG && (
                              <p className="text-xs text-gray-400 mt-1">MDM-лаунчер (по умолчанию)</p>
                            )}
                          </td>
                          <td className="px-6 py-4 text-sm">
                            <input
                              type={isNumeric ? 'number' : 'text'}
                              min={isNumeric ? 0 : undefined}
                              value={setting.settingValue}
                              onChange={(e) => updateAppSetting(idx, 'settingValue', e.target.value)}
                              placeholder="значение"
                              className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5"
                            />
                            {isNumeric && (
                              <p className="text-xs text-gray-400 mt-1">
                                {setting.settingName === 'location_update_time' ? 'секунды' : 'миллисекунды'}
                              </p>
                            )}
                          </td>
                          <td className="px-6 py-4 text-right">
                            <button
                              type="button"
                              onClick={() => removeAppSetting(idx)}
                              className="text-red-500 hover:text-red-700 font-medium text-sm"
                            >
                              Удалить
                            </button>
                          </td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>
          </FormCard>
        )}

{/* ==================== TAB 5: Файлы ==================== */}
        {activeTab === 5 && (
          <FormCard title="Файлы на устройстве">
            <div className="mb-6">
              <button onClick={addFile} className="bg-white border border-gray-300 hover:bg-gray-50 text-gray-700 rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center space-x-2">
                <span>+</span><span>Добавить файл</span>
              </button>
            </div>
            <div className="overflow-x-auto rounded-lg border border-gray-200">
              <table className="min-w-full divide-y divide-gray-200">
                <thead className="bg-gray-50">
                  <tr>
                    <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">URL / Файл</th>
                    <th className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Путь на устройстве</th>
                    <th className="px-6 py-3 text-right text-xs font-semibold text-gray-600 uppercase tracking-wider">Удалить</th>
                  </tr>
                </thead>
                <tbody className="bg-white divide-y divide-gray-200">
                  {formData.files.length === 0 ? (
                    <tr>
                      <td colSpan={3} className="px-6 py-10 text-center text-gray-500">Нет добавленных файлов</td>
                    </tr>
                  ) : (
                    formData.files.map((file, idx) => (
                      <tr key={idx} className="hover:bg-gray-50 transition-colors">
                        <td className="px-6 py-4 align-top text-sm">
                          <div className="flex flex-col gap-1">
                            <input
                              type="text"
                              value={file.externalUrl}
                              onChange={(e) => updateFile(idx, 'externalUrl', e.target.value)}
                              placeholder="URL файла"
                              className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-3 py-1.5"
                            />
                            <button
                              onClick={() => {
                                const input = document.createElement('input');
                                input.type = 'file';
                                input.onchange = async (e) => {
                                  const fileInput = (e.target as HTMLInputElement).files?.[0];
                                  if (fileInput) await handleFileUpload(fileInput, idx);
                                };
                                input.click();
                              }}
                              className="text-indigo-600 hover:text-indigo-800 text-xs font-medium text-left"
                            >
                              Загрузить с компьютера
                            </button>
                          </div>
                        </td>
                        <td className="px-6 py-4 align-top">
                          <input
                            type="text"
                            value={file.devicePath}
                            onChange={(e) => updateFile(idx, 'devicePath', e.target.value)}
                            placeholder="/sdcard/..."
                            className="w-full rounded-md border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-3 py-1.5"
                          />
                        </td>
                        <td className="px-6 py-4 align-top text-right">
                          <button
                            onClick={async () => {
                              if (!window.confirm('Вы уверены, что хотите удалить этот файл?')) return;
                              if (file.externalUrl) {
                                try {
                                  await apiClient.delete('/api/files/delete', { data: { url: file.externalUrl } });
                                  toast.success('Файл удалён с сервера');
                                } catch {
                                  toast.error('Ошибка удаления файла');
                                }
                              }
                              removeFile(idx);
                            }}
                            className="text-red-500 hover:text-red-700 font-medium transition-colors"
                          >
                            Убрать
                          </button>
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </FormCard>
        )}
      </div>

      <div className="fixed bottom-0 left-0 right-0 bg-white/80 backdrop-blur-xl border-t border-gray-200 py-4 z-50">
        <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 flex justify-end space-x-4">
          <button onClick={() => navigate('/configurations')} className="px-6 py-2.5 bg-white border border-gray-300 text-gray-700 rounded-lg font-medium hover:bg-gray-50 transition-colors shadow-sm">
            Отмена
          </button>
          <button onClick={handleSubmit} className="px-8 py-2.5 bg-indigo-600 text-white rounded-lg font-medium hover:bg-indigo-700 transition-colors shadow-sm">
            {isEdit ? 'Сохранить изменения' : 'Создать конфигурацию'}
          </button>
        </div>
      </div>

      {/* Модалка правила логирования */}
      {ruleModalOpen && (
        <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 p-4">
          <div className="bg-white rounded-xl shadow-xl p-6 w-full max-w-lg sm:max-w-xl">
            <h3 className="text-lg font-semibold text-gray-800 mb-4">
              {editingRuleIndex !== null ? 'Редактирование правила логирования' : 'Новое правило логирования'}
            </h3>
            <div className="space-y-4">
              <InputField label="Наименование правила" value={ruleDraft.name}
                onChange={(v: string) => setRuleDraft({ ...ruleDraft, name: v })} required />
              <Toggle checked={ruleDraft.active}
                onChange={(v: boolean) => setRuleDraft({ ...ruleDraft, active: v })} label="Активно" />
              <SelectField label="Уровень" value={String(ruleDraft.logLevel)}
                onChange={(v: string) => setRuleDraft({ ...ruleDraft, logLevel: parseInt(v) })}
                options={LOG_LEVELS.map(l => ({ value: String(l.value), label: l.label }))} />
              <InputField label="Фильтр (подстрока в сообщении)" value={ruleDraft.filter ?? ''}
                onChange={(v: string) => setRuleDraft({ ...ruleDraft, filter: v })}
                placeholder="Например: error, timeout" />
              <div>
                <label className="block text-sm font-medium text-gray-700 mb-1">Приложение (packageId)</label>
                <div className="flex flex-col sm:flex-row gap-2">
                  <select
                    value={appOptions.some(o => o.pkg === ruleDraft.packageId) ? ruleDraft.packageId : ''}
                    onChange={(e) => setRuleDraft({ ...ruleDraft, packageId: e.target.value || undefined })}
                    className="w-full sm:flex-1 min-w-0 rounded-lg border-gray-300 shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-white"
                    disabled={applicationsLoading && appOptions.length === 0}
                  >
                    <option value="">
                      {applicationsLoading && appOptions.length === 0
                        ? 'Загрузка приложений…'
                        : 'Все приложения'}
                    </option>
                    {appOptions.map(o => (
                      <option key={o.id ?? o.pkg} value={o.pkg}>
                        {o.name} ({o.pkg})
                      </option>
                    ))}
                  </select>
                  <input
                    type="text"
                    value={ruleDraft.packageId ?? ''}
                    onChange={(e) => setRuleDraft({ ...ruleDraft, packageId: e.target.value || undefined })}
                    placeholder="com.hmdm.launcher"
                    className={`w-full sm:w-56 min-w-0 rounded-lg shadow-sm sm:text-sm border px-4 py-2.5 ${
                      ruleDraft.packageId && !PACKAGE_ID_RE.test(ruleDraft.packageId)
                        ? 'border-red-400 focus:border-red-500 focus:ring-red-500'
                        : 'border-gray-300 focus:border-indigo-500 focus:ring-indigo-500'
                    }`}
                  />
                </div>
                {!applicationsLoading && appOptions.length === 0 && (
                  <p className="text-xs text-amber-600 mt-1">Список приложений пуст. Введите packageId вручную.</p>
                )}
              </div>
            </div>
            <div className="flex justify-end space-x-3 mt-6">
              <button type="button" onClick={() => setRuleModalOpen(false)}
                className="px-4 py-2 border border-gray-300 text-gray-700 rounded-lg hover:bg-gray-50">Отмена</button>
              <button type="button" onClick={saveRule}
                className="px-4 py-2 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700">Сохранить</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
