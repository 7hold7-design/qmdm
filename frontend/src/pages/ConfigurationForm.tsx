import { useId, useMemo, useState } from 'react';
import { useParams, useNavigate } from 'react-router';
import { useQueries } from '@tanstack/react-query';
import { useConfiguration, useCreateConfiguration, useUpdateConfiguration } from '../api/configurations';
import { useApplications, useCreateApplication } from '../api/applications';
import { useCertificates } from '../api/certificates';
import type { Application } from '../api/applications';
import { uploadFile } from '../api/files';
import { apiClient } from '../api/client';
import toast from 'react-hot-toast';
import type {
  AppPermissionStrategy,
  ConfigurationApplicationSetting,
  ConfigurationApn,
  ConfigurationFileResponse,
  LoggingRule,
  ApplicationVersion,
} from '../types';
import { KNOWN_APP_SETTINGS } from '../types';
import { RestrictionSelector } from '../components/configuration/RestrictionSelector';
import { KeyguardFeatureSelector } from '../components/configuration/KeyguardFeatureSelector';
import { BluetoothAllowlistEditor } from '../components/configuration/BluetoothAllowlistEditor';
import ConfigPreviewPanel from '../components/configuration/ConfigPreviewPanel';
import { mapConfigToPreviewState } from '../utils/configPreview';
import { CertificateSelector } from '../components/configuration/CertificateSelector';
import AppIconDialog from '../components/configuration/AppIconDialog';
import ApplicationPickerModal from '../components/configuration/ApplicationPickerModal';
import SamsungDebloatDialog from '../components/configuration/SamsungDebloatDialog';
import {
  SAMSUNG_PRESET_APPS,
  type SamsungPresetApp,
} from '../components/configuration/samsungBloatwarePreset';
import {
  FormCard,
  Toggle,
  InputField,
  SelectField,
  type SelectFieldOption,
} from '../components/configuration/fields';
import { useModalDialog } from '../hooks/useModalDialog';
import { onEnterSubmit } from '../utils/keyboard';
import {
  Settings,
  ShieldCheck,
  Network,
  Smartphone,
  SlidersHorizontal,
  Package,
  PackagePlus,
  Edit,
  Trash2,
  type LucideIcon,
  Image as ImageIcon,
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

/**
 * Варианты «Разрешения для других приложений» — словарь панели (`/api/**`).
 * Backend переводит их в словарь клиента при сборке `ServerConfig`
 * (`com.qmdm.util.AppPermissionStrategy`; см. `.clinerules/03-api-contracts.md` §4.3).
 */
const APP_PERMISSION_OPTIONS: { value: AppPermissionStrategy; label: string }[] = [
  { value: 'auto_all', label: 'Авто: все разрешения' },
  { value: 'auto_ask_location', label: 'Авто: все, запрашивать локацию' },
  { value: 'auto_deny_location', label: 'Авто: все, отклонять локацию' },
  { value: 'ask_user', label: 'Спрашивать пользователя' },
];

/**
 * Категории конфигурации.
 *
 * Вкладки адресуются **ключом**, а не индексом: раньше переход из валидации
 * (`setActiveTab(3)`) был привязан к позиции вкладки и ломался при перестановке.
 */
type ConfigTabId = 'general' | 'security' | 'network' | 'kiosk' | 'device' | 'apps';

interface ConfigTab {
  id: ConfigTabId;
  name: string;
  icon: LucideIcon;
}

const CONFIG_TABS: ConfigTab[] = [
  { id: 'general', name: 'Общее', icon: Settings },
  { id: 'security', name: 'Безопасность и доступ', icon: ShieldCheck },
  { id: 'network', name: 'Сеть и связь', icon: Network },
  { id: 'kiosk', name: 'Киоск и оформление', icon: Smartphone },
  { id: 'device', name: 'Экран и обновления', icon: SlidersHorizontal },
  { id: 'apps', name: 'Приложения и файлы', icon: Package },
];

/** Якоря внутри категории «Безопасность и доступ» (раздел длинный — 8 карточек). */
const SECURITY_SECTIONS: { id: string; label: string }[] = [
  { id: 'sec-hardening', label: 'Защита устройства' },
  { id: 'sec-password', label: 'Пароль и блокировка' },
  { id: 'sec-restrictions', label: 'Ограничения Android' },
  { id: 'sec-vpn', label: 'VPN' },
  { id: 'sec-certificates', label: 'CA-сертификаты' },
  { id: 'sec-wifi', label: 'Wi-Fi доступ' },
  { id: 'sec-compliance', label: 'Соответствие' },
  { id: 'sec-server', label: 'Смена сервера' },
];

/**
 * Режимы, при которых Android применяет «Минимальную длину пароля»: сеттер
 * `setPasswordMinimumLength` требует `passwordQuality >= NUMERIC`. Клиент выставляет NUMERIC
 * для «Простой» (вместе с длиной 6), ALPHANUMERIC для «Средний» и COMPLEX для «Сложный».
 * При «Нет»/«Присутствовать» (UNSPECIFIED/SOMETHING) длина не применяется — поле в UI
 * отключается, чтобы это не выглядело как рабочий (проверено на устройстве: `dumpsys device_policy`).
 */
const PASSWORD_MODES_WITH_MIN_LENGTH: readonly string[] = ['simple', 'medium', 'strong'];

/**
 * Приводит режим пароля к значениям панели. Исторические конфигурации могли хранить
 * алиасы клиента (`easy`/`moderate`) — без нормализации селект показал бы «Нет», а в
 * состоянии осталось бы прежнее значение (визуальная ложь при сохранении).
 */
function normalizePasswordMode(value: string | null | undefined): string {
  const mode = (value ?? '').trim().toLowerCase();
  if (mode === 'easy') return 'simple';
  if (mode === 'moderate') return 'medium';
  return mode === '' ? 'none' : mode;
}

/**
 * Значения поля `title` (заголовок рабочего стола) — ровно те строки, которые
 * понимает клиент: `ServerConfig.TITLE_*` в `qurity-mdm-android` (`MainActivity`
 * подставляет значение по этому ключу). Прежний вариант «Шаблон» со значением
 * `CUSTOM` не совпадал ни с одним ключом клиента и не работал.
 */
const TITLE_OPTIONS: SelectFieldOption[] = [
  { value: 'none', label: 'Нет' },
  { value: 'deviceId', label: 'ID устройства' },
  { value: 'description', label: 'Описание' },
  { value: 'custom1', label: 'Шаблон: custom1' },
  { value: 'custom2', label: 'Шаблон: custom2' },
  { value: 'custom3', label: 'Шаблон: custom3' },
  { value: 'imei', label: 'IMEI' },
  { value: 'serialNumber', label: 'Серийный номер' },
  { value: 'externalIp', label: 'Внешний IP' },
];

/**
 * Добавляет текущее значение в список, если в сохранённой конфигурации хранится
 * значение вне каталога (например, legacy `CUSTOM`): иначе селект показывал бы
 * неверный пункт, а сохранение молча подменило бы значение.
 */
const withCurrentOption = (options: SelectFieldOption[], value: string): SelectFieldOption[] =>
  value && !options.some((o) => o.value === value)
    ? [...options, { value, label: `${value} (вне списка)` }]
    : options;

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

// ================= APN (миграция V39) =================
// Битовая маска типов — значения android.telephony.TelephonyManager.TYPE_*.
const APN_TYPE_FLAGS: { bit: number; label: string }[] = [
  { bit: 1, label: 'default (данные)' },
  { bit: 2, label: 'mms' },
  { bit: 4, label: 'supl' },
  { bit: 8, label: 'dun' },
  { bit: 16, label: 'hipri' },
  { bit: 32, label: 'fota' },
  { bit: 64, label: 'ims' },
  { bit: 128, label: 'cbs' },
  { bit: 256, label: 'ia' },
  { bit: 512, label: 'emergency' },
  { bit: 1024, label: 'xcap' },
];

const APN_AUTH_OPTIONS: SelectFieldOption[] = [
  { value: '0', label: 'Нет (NONE)' },
  { value: '1', label: 'PAP' },
  { value: '2', label: 'CHAP' },
  { value: '3', label: 'PAP или CHAP' },
];

const APN_PROTOCOL_OPTIONS: SelectFieldOption[] = [
  { value: '0', label: 'IPv4' },
  { value: '1', label: 'IPv6' },
  { value: '2', label: 'IPv4/IPv6' },
];

/** Максимум точек доступа в конфигурации (совпадает с валидацией бэкенда). */
const MAX_APN_ENTRIES = 20;

// UI-примитивы формы (`FormCard`, `Toggle`, `InputField`, `SelectField`) и
// `CertificateSelector` вынесены в `components/configuration/**`, чтобы страница
// не смешивала контролы и разделы конфигурации (см. `fields.tsx`).

// Типы и компоненты полей (`InputFieldProps`, `SelectFieldProps`, `InputField`,
// `SelectField`) живут в `components/configuration/fields.tsx`.

// Тип приложения в форме (с поддержкой versionId)
type FormApplication = {
  id: string;
  name: string;
  showIcon: boolean;
  sortOrder: number;
  keycode: number;
  bottom: boolean;
  longtap: boolean;
  /**
   * Настройки ярлыка и запуска — per-config (`configuration_applications`, миграция V51):
   * перенесены из каталога приложений, т.к. один и тот же APK используется в разных парках
   * (ADR-020). `runAfterInstall`/`runAtBoot` в форме всегда булевы: сервер получает
   * эффективное значение, которое видит администратор.
   */
  runAfterInstall: boolean;
  runAtBoot: boolean;
  /** Пусто = системное название приложения. */
  iconText: string;
  /** Пусто = системная иконка приложения (только http/https). */
  iconUrl: string;
  /**
   * Скрыть приложение на устройстве под Device Owner (`setApplicationHidden`, V57).
   * Для системных приложений (Samsung Daily и др.) — единственный способ убрать из киоска.
   */
  hidden: boolean;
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

  const allApplications: Application[] = useMemo(
    () => (Array.isArray(applicationsRaw) ? applicationsRaw : []),
    [applicationsRaw],
  );

  const pkgOf  = (a: Application): string => a.packageName ?? '';
  const nameOf = (a: Application): string => a.name ?? '';

  const appOptions = allApplications
    .map(a => ({ id: a.id, name: nameOf(a), pkg: pkgOf(a) }))
    .filter(o => o.pkg);

  /**
   * Реальные иконки приложений из каталога по `id` (сервер извлекает launcher-иконку из APK
   * при загрузке — см. `memory-bank/plan-config-preview-icons-floating.md`). Нужны, чтобы в
   * «живом предпросмотре» на рабочем столе показывались настоящие иконки, а не буквы.
   */
  const catalogIconById = useMemo(() => {
    const map = new Map<string, string>();
    for (const a of allApplications) {
      if (a.iconUrl) map.set(a.id, a.iconUrl);
    }
    return map;
  }, [allApplications]);

  const [activeTab, setActiveTab] = useState<ConfigTabId>('general');
  // Живой поиск по приложениям конфигурации (по названию или пакету).
  const [appFilter, setAppFilter] = useState('');
  // Диалог выбора приложений из каталога сервера («загруженные» приложения).
  const [appPickerOpen, setAppPickerOpen] = useState(false);
  // Пресет «предустановленные приложения Samsung»: скрытие системных приложений (V57, §11.1 плана).
  const [samsungPresetOpen, setSamsungPresetOpen] = useState(false);
  // Идёт создание приложений пресета в каталоге — применение заблокировано.
  const [presetBusy, setPresetBusy] = useState(false);
  const createApplication = useCreateApplication();
  const { data: certificates } = useCertificates();

  // id для `<h1>` (форма ссылается на него через `aria-labelledby`) и для
  // заголовка диалога правила логирования.
  const titleId = useId();
  const ruleDialogTitleId = useId();
  // id для «пилюли» разрешений в строке поиска приложений (связка label↔select по `for`/`id`).
  const permissionsSelectId = useId();

  // Диалог правила логирования — нативный `<dialog>` (`showModal()`): focus-trap,
  // Esc, inert-фон и возврат фокуса даёт браузер (техдолг №28 закрыт). Хук
  // вызывается безусловно (правила хуков), видимость — по `ruleModalOpen`.
  const ruleDialogRef = useModalDialog(() => setRuleModalOpen(false), ruleModalOpen);

  /**
   * `id` приложения, для которого открыт диалог «Картинка ярлыка» (V51, ADR-020);
   * `null` — диалог закрыт. Само приложение ищется ниже (`iconDialogApp`) — после объявления
   * `formData`, чтобы не обращаться к состоянию до его инициализации.
   */
  const [iconDialogAppId, setIconDialogAppId] = useState<string | null>(null);
  const [formData, setFormData] = useState({
    name: '',
    description: '',
    organizationName: '',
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
    blockUnlistedApps: false,
    suspendHiddenApps: false,
    // V65: удаление приложений вне списка (при смене конфигурации и при ручной установке).
    // По умолчанию выключено: удаление необратимо.
    uninstallUnlistedApps: false,
    // V46: разрешение второго фактора (TOTP) админ-доступа; панель может только снять его.
    adminTotpAllowed: true,
    autostartForeground: false,
    useDefaultDesign: true,
    backgroundColor: '#000000',
    textColor: '#ffffff',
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
    kioskScreenOn: false,
    kioskExit: false,
    showWifi: false,
    wifiSsid: '',
    wifiPassword: '',
    wifiSecurity: 'NONE',
    qrCodeKey: '',
    restrictions: '',
    keyguardDisabledFeatures: '' as string,
    bluetoothAllowedDevices: '',
    bluetoothEnforceAllowlist: false,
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
    // Настройка APN (V39): тумблер выключен по умолчанию — неверный APN
    // может оборвать мобильную связь с устройством.
    apnOverrideEnabled: false,
    allowDataRoaming: false,
    turnOffWifiWithApn: false,
    apnSettings: [] as ConfigurationApn[],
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

  // Минимальная длина пароля применяется Android только при качестве ≥ NUMERIC,
  // то есть начиная с режима «Средний» (см. PASSWORD_MODES_WITH_MIN_LENGTH).
  const minLengthAvailable = PASSWORD_MODES_WITH_MIN_LENGTH.includes(formData.passwordMode);

  // Загрузка конфигурации в форму при получении данных — guard в рендере вместо
  // эффекта (react-hooks/set-state-in-effect). Повторно применяем только когда
  // меняется применённая конфигурация (по id+updatedAt), не на каждый ре-рендер.
  //
  // Изменение состава приложений (в т.ч. привязка из раздела «Приложения») поднимает
  // `updatedAt` конфигурации на сервере, поэтому сигнатура его замечает — ручной F5
  // больше не нужен. Панель дополнительно инвалидирует кэш `['configurations']` после
  // привязки (см. Applications.tsx).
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
      apnOverrideEnabled: existingConfig.apnOverrideEnabled ?? false,
      allowDataRoaming: existingConfig.allowDataRoaming ?? false,
      turnOffWifiWithApn: existingConfig.turnOffWifiWithApn ?? false,
      apnSettings: (existingConfig.apnSettings ?? []).map((apn) => ({ ...apn })),
      name: existingConfig.name || '',
      description: existingConfig.description || '',
      organizationName: existingConfig.organizationName || '',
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
      passwordMode: normalizePasswordMode(existingConfig.passwordMode),
      showWifi: existingConfig.showWifi ?? false,
      runDefaultLauncher: existingConfig.runDefaultLauncher ?? false,
      disableScreenshots: existingConfig.disableScreenshots ?? false,
      blockUnlistedApps: existingConfig.blockUnlistedApps ?? false,
      suspendHiddenApps: existingConfig.suspendHiddenApps ?? false,
      uninstallUnlistedApps: existingConfig.uninstallUnlistedApps ?? false,
      adminTotpAllowed: existingConfig.adminTotpAllowed ?? true,
      autostartForeground: existingConfig.autostartForeground ?? false,
      useDefaultDesign: existingConfig.useDefaultDesign ?? true,
      backgroundColor: existingConfig.backgroundColor || '#000000',
      textColor: existingConfig.textColor || '#ffffff',
      backgroundImageUrl: existingConfig.backgroundImageUrl || '',
      lockScreenImageUrl: existingConfig.lockScreenImageUrl || '',
      wallpaperChangeMode: (existingConfig.wallpaperChangeMode as 'NONE' | 'HOME' | 'LOCK' | 'BOTH') || 'BOTH',
      iconSize: existingConfig.iconSize || '100',
      title: existingConfig.title || 'none',
      orientation: numberToOrientation(existingConfig.orientation),
      // Приложения с legacy «Действие = Удалить» (`remove=true`) в форму не попадают: это
      // «на удаление». При сохранении они отсутствуют в списке, и сервер снимает их с устройств
      // командой UNINSTALL_APP (ADR-023).
      applications: (existingConfig.applications ?? []).filter((app) => !app.remove).map((app) => ({
        id: app.id,
        name: app.name || app.id,
        showIcon: app.showIcon ?? true,
        sortOrder: app.sortOrder ?? 20,
        keycode: app.keycode ?? 0,
        bottom: app.bottom ?? false,
        longtap: app.longtap ?? false,
        // Сервер отдаёт эффективные значения (связь → fallback каталога), поэтому в форме
        // сразу видно то, что реально уедет на устройство (ADR-020).
        runAfterInstall: app.runAfterInstall ?? false,
        runAtBoot: app.runAtBoot ?? false,
        iconText: app.iconText ?? '',
        iconUrl: app.iconUrl ?? '',
        hidden: app.hidden ?? false,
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
      kioskScreenOn: existingConfig.kioskScreenOn ?? false,
      kioskExit: existingConfig.kioskExit ?? false,
      wifiSsid: existingConfig.wifiSsid || '',
      wifiPassword: existingConfig.wifiPassword || '',
      wifiSecurity: existingConfig.wifiSecurity || 'NONE',
      qrCodeKey: existingConfig.qrCodeKey || '',
      restrictions: existingConfig.restrictions || '',
      keyguardDisabledFeatures: existingConfig.keyguardDisabledFeatures || '',
      bluetoothAllowedDevices: existingConfig.bluetoothAllowedDevices || '',
      bluetoothEnforceAllowlist: existingConfig.bluetoothEnforceAllowlist ?? false,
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

  /**
   * Визуальное состояние предпросмотра (Live Device Preview). Пересчитывается только
   * при изменении полей, влияющих на внешний вид устройства — не на каждый рендер формы
   * (зависимости перечислены явно, а не `formData` целиком).
   *
   * <p>Расчёт полностью клиентский (`mapConfigToPreviewState` — чистый хелпер), сетевых
   * запросов нет: `versionsMap` и `allApplications` уже загружены. Источник состояния
   * един — `formData` (`решение.txt` §5).
   */
  const previewState = useMemo(
    () =>
      mapConfigToPreviewState({
        name: formData.name,
        description: formData.description,
        organizationName: formData.organizationName,
        title: formData.title,
        kioskMode: formData.kioskMode,
        mainApp: formData.mainApp,
        runDefaultLauncher: formData.runDefaultLauncher,
        kioskNotifications: formData.kioskNotifications,
        kioskSystemInfo: formData.kioskSystemInfo,
        kioskKeyguard: formData.kioskKeyguard,
        kioskHome: formData.kioskHome,
        wallpaperChangeMode: formData.wallpaperChangeMode,
        useDefaultDesign: formData.useDefaultDesign,
        backgroundColor: formData.backgroundColor,
        textColor: formData.textColor,
        backgroundImageUrl: formData.backgroundImageUrl,
        lockScreenImageUrl: formData.lockScreenImageUrl,
        iconSize: formData.iconSize,
        orientation: formData.orientation,
        restrictions: formData.restrictions,
        keyguardDisabledFeatures: formData.keyguardDisabledFeatures,
        disableScreenshots: formData.disableScreenshots,
        blockUnlistedApps: formData.blockUnlistedApps,
        lockStatusBar: formData.lockStatusBar,
        showWifi: formData.showWifi,
        wifi: formData.wifi,
        bluetooth: formData.bluetooth,
        mobileData: formData.mobileData,
        gps: formData.gps,
        applications: formData.applications.map((app) => ({
          ...app,
          // Реальная иконка: сначала своя (per-config, V51), затем каталог приложения
          // (сервер извлекает иконку из APK при загрузке — R1–R5). Пусто → буква.
          iconUrl: app.iconUrl || catalogIconById.get(app.id) || '',
        })),
      }),
    [
      formData.name,
      formData.description,
      formData.organizationName,
      formData.title,
      formData.kioskMode,
      formData.mainApp,
      formData.runDefaultLauncher,
      formData.kioskNotifications,
      formData.kioskSystemInfo,
      formData.kioskKeyguard,
      formData.kioskHome,
      formData.wallpaperChangeMode,
      formData.useDefaultDesign,
      formData.backgroundColor,
      formData.textColor,
      formData.backgroundImageUrl,
      formData.lockScreenImageUrl,
      formData.iconSize,
      formData.orientation,
      formData.restrictions,
      formData.keyguardDisabledFeatures,
      formData.disableScreenshots,
      formData.blockUnlistedApps,
      formData.lockStatusBar,
      formData.showWifi,
      formData.wifi,
      formData.bluetooth,
      formData.mobileData,
      formData.gps,
      formData.applications,
      catalogIconById,
    ],
  );

  // ---------- APN (V39) ----------

  const addApn = () =>
    setFormData(prev => ({
      ...prev,
      apnSettings: [
        ...prev.apnSettings,
        // «default» (1) — рабочий вариант по умолчанию; пустой список типов
        // бэкенд всё равно приводит к 1.
        { apnTypes: 1, authType: 0, protocol: 0, roamingProtocol: 0, carrierEnabled: true },
      ],
    }));

  const updateApn = (index: number, patch: Partial<ConfigurationApn>) =>
    setFormData(prev => ({
      ...prev,
      apnSettings: prev.apnSettings.map((apn, i) => (i === index ? { ...apn, ...patch } : apn)),
    }));

  const removeApn = (index: number) =>
    setFormData(prev => ({
      ...prev,
      apnSettings: prev.apnSettings.filter((_, i) => i !== index),
    }));

  const toggleApnType = (index: number, bit: number, checked: boolean) => {
    const current = formData.apnSettings[index]?.apnTypes || 0;
    updateApn(index, { apnTypes: checked ? current | bit : current & ~bit });
  };

  const removeApplication = (appId: string) =>
    setFormData(prev => ({ ...prev, applications: prev.applications.filter(app => app.id !== appId) }));

  /**
   * Добавляет приложения из каталога сервера в форму конфигурации.
   *
   * Привязка не отправляется сразу: `applications` — полная замена списка при сохранении
   * конфигурации, поэтому запись в состояние формы и есть «добавление». Дубликаты
   * отсекаются (модалка уже исключает уже добавленные, но проверка защищает от гонки).
   *
   * @param options.hidden добавить сразу со отметкой «Скрыть» (пресет «предустановленные приложения Samsung»);
   * @param options.silent не показывать тост «Добавлено приложений» — вызывающий отчитывается сам.
   */
  const addApplicationsFromCatalog = (
    apps: Application[],
    options: { hidden?: boolean; silent?: boolean } = {},
  ) => {
    if (apps.length === 0) return;
    const taken = new Set(formData.applications.map(a => String(a.id)));
    let order = formData.applications.reduce((max, a) => Math.max(max, a.sortOrder ?? 0), 0);
    const added: FormApplication[] = apps
      .filter(a => !taken.has(String(a.id)))
      .map(a => {
        order += 10;
        return {
          id: String(a.id),
          name: nameOf(a) || pkgOf(a),
          showIcon: true,
          sortOrder: order,
          keycode: 0,
          bottom: false,
          longtap: false,
          hidden: options.hidden ?? false,
          // Новое приложение в конфигурации: запуск/ярлык не задан (пользователь настроит сам).
          runAfterInstall: false,
          runAtBoot: false,
          iconText: '',
          iconUrl: '',
          versionId: null,
        };
      });
    if (added.length === 0) return;
    setFormData(prev => ({ ...prev, applications: [...prev.applications, ...added] }));
    setAppFilter('');
    if (!options.silent) {
      toast.success(`Добавлено приложений: ${added.length}. Не забудьте сохранить конфигурацию.`);
    }
  };

  const updateApplication = (appId: string, field: keyof FormApplication, value: FormApplication[keyof FormApplication]) =>
    setFormData(prev => ({
      ...prev,
      applications: prev.applications.map(app => app.id === appId ? ({ ...app, [field]: value } as FormApplication) : app),
    }));

  /**
   * Приложение, для которого открыт диалог «Картинка ярлыка» (V51, ADR-020).
   * `undefined` — диалог закрыт либо строку уже удалили из формы. Значение ярлыка попадает
   * в состояние формы и уходит на сервер вместе с сохранением конфигурации (отдельного
   * запроса «сохранить ярлык» нет — иначе появился бы второй источник истины).
   */
  const iconDialogApp = iconDialogAppId
    ? formData.applications.find((app) => app.id === iconDialogAppId)
    : undefined;

  // Пакет приложения по его id — чтобы поиск находил и по пакету, а не только по имени.
  const pkgById = new Map(allApplications.map((a) => [String(a.id), pkgOf(a)]));
  const appFilterNorm = appFilter.trim().toLowerCase();
  const visibleApplications = appFilterNorm
    ? formData.applications.filter((app) => {
        const name = (app.name ?? '').toLowerCase();
        const pkg = (pkgById.get(String(app.id)) ?? '').toLowerCase();
        return name.includes(appFilterNorm) || pkg.includes(appFilterNorm);
      })
    : formData.applications;

  /** Пакеты, уже добавленные в конфигурацию (пресет не создаёт по ним дублей). */
  const attachedPkgs = new Set(
    formData.applications.map((app) => pkgById.get(String(app.id)) ?? '').filter(Boolean),
  );

  /** Пакеты каталога — по ним пресет понимает, что нужно создать. */
  const catalogPkgs = new Set(allApplications.map((a) => pkgOf(a)));

  /** Пакеты пресета, которых нет в каталоге: при применении панель создаст их как системные. */
  const presetMissingPkgs = new Set(
    SAMSUNG_PRESET_APPS.filter((app) => !catalogPkgs.has(app.pkg)).map((app) => app.pkg),
  );

  /**
   * Применяет пресет «предустановленные приложения Samsung» (бэклог §11.1 `plan-samsung-debloat.md`).
   *
   * <p>Каталог — источник `applicationId`: если пакета в каталоге нет, он создаётся как
   * системный (`systemApp: true`, без файла APK) — тот же смысл, что у импорта приложений
   * с устройства (`POST /api/devices/{deviceId}/apps/import`): приложение уже установлено
   * производителем, ставить нечего. Отдельного серверного маршрута пресет не требует:
   * `applications` конфигурации — полная замена, поэтому запись в состояние формы и есть
   * «добавление», а на сервер всё уходит обычным «Сохранить изменения».
   *
   * <p>Пресет только **скрывает**: приложение, уже стоящее в конфигурации, получает отметку
   * «Скрыть», ничего не снимается (возврат — снятием галочки в таблице).
   */
  const applySamsungPreset = async (selected: SamsungPresetApp[]) => {
    if (selected.length === 0) return;
    setPresetBusy(true);
    try {
      const byPkg = new Map<string, Application>(allApplications.map((a) => [pkgOf(a), a]));
      const toCreate = selected.filter((item) => !byPkg.has(item.pkg));
      for (const item of toCreate) {
        const created = await createApplication.mutateAsync({
          packageName: item.pkg,
          name: item.name,
          systemApp: true,
          showIcon: true,
          runAfterInstall: false,
          runAtBoot: false,
        });
        byPkg.set(item.pkg, created);
      }
      const apps = selected
        .map((item) => byPkg.get(item.pkg))
        .filter((a): a is Application => Boolean(a));

      // Уже в конфигурации — только отметка «Скрыть»; остальные добавляем сразу скрытыми.
      const toMark = new Set(
        apps.filter((a) => attachedPkgs.has(pkgOf(a))).map((a) => String(a.id)),
      );
      if (toMark.size > 0) {
        setFormData((prev) => ({
          ...prev,
          applications: prev.applications.map((app) =>
            toMark.has(String(app.id)) ? { ...app, hidden: true } : app,
          ),
        }));
      }
      addApplicationsFromCatalog(
        apps.filter((a) => !attachedPkgs.has(pkgOf(a))),
        { hidden: true, silent: true },
      );

      toast.success(
        `Пресет Samsung: скрыто приложений ${apps.length}` +
          (toCreate.length > 0 ? `, создано в каталоге: ${toCreate.length}` : '') +
          '. Не забудьте сохранить конфигурацию.',
      );
      setSamsungPresetOpen(false);
    } catch {
      toast.error('Не удалось применить пресет Samsung');
    } finally {
      setPresetBusy(false);
    }
  };

  const handleFileUpload = async (file: File, index?: number) => {
    try {
      const { url, checksum } = await uploadFile(file);
      // Понятное имя для «Пути на устройстве» — из имени загружаемого файла, а НЕ из URL:
      // в URL стоит серверное UUID-имя (SafeFileNamePolicy — защита от path traversal), оно
      // нечитаемо. Браузер отдаёт имя файла без путей; вырезаем управляющие символы.
      const deviceName = Array.from(file.name).filter((c) => c >= ' ').join('').trim() || 'file';
      if (index !== undefined) {
        const updated = [...formData.files];
        updated[index].externalUrl = url;
        updated[index].checksum = checksum;
        updated[index].lastUpdate = Date.now();
        if (!updated[index].devicePath) {
          updated[index].devicePath = '/' + deviceName;
        }
        setFormData(prev => ({ ...prev, files: updated }));
      } else {
        setFormData(prev => ({
          ...prev,
          files: [
            ...prev.files,
            {
              id: 0,
              devicePath: '/' + deviceName,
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

  /**
   * Приложения, которые исчезнут из списка при сохранении: сервер снимет их с устройств этой
   * конфигурации командой UNINSTALL_APP (ADR-023). Сравниваем с сохранённой конфигурацией —
   * удаление приложений необратимо (потеря данных), поэтому нужен явный confirm.
   */
  const appsToBeRemoved = (): { id: string; name: string }[] => {
    if (!isEdit) return [];
    const current = new Set(formData.applications.map(a => String(a.id)));
    return (existingConfig?.applications ?? [])
      .filter(a => !current.has(String(a.id)))
      .map(a => ({ id: a.id, name: a.name || a.id }));
  };

  const [removedAppsToConfirm, setRemovedAppsToConfirm] =
    useState<{ id: string; name: string }[] | null>(null);
  const removalDialogRef = useModalDialog<HTMLDialogElement>(
    () => setRemovedAppsToConfirm(null),
    removedAppsToConfirm !== null,
  );
  const removalDialogTitleId = useId();

  /** Сохранение конфигурации (без подтверждений): собирает payload и отправляет запрос. */
  const saveConfiguration = async () => {
    const mainApp = formData.mainApp.trim();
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
        showIcon: app.showIcon,
        sortOrder: app.sortOrder,
        keycode: app.keycode,
        bottom: app.bottom,
        longtap: app.longtap,
        // Скрытие приложения (V57): true — устройство вызовет setApplicationHidden.
        hidden: app.hidden,
        // Per-config настройки ярлыка/запуска (V51). Пустые строки не отправляем: сервер
        // трактует отсутствие поля как «не задано» (iconText/iconUrl → NULL = системные,
        // runAfterInstall/runAtBoot → уходит значение каталога).
        runAfterInstall: app.runAfterInstall,
        runAtBoot: app.runAtBoot,
        iconText: app.iconText.trim() || undefined,
        iconUrl: app.iconUrl.trim() || undefined,
        versionId: app.versionId ?? null,
      })),
      files: formData.files.filter(file => file.externalUrl || file.devicePath),
      // APN (V39): пустые строки приводим к undefined (сервер превратит в null),
      // записи без имени и без точки доступа не отправляем (их отбросит и бэкенд).
      apnSettings: formData.apnSettings
        .map((apn) => ({
          entryName: apn.entryName?.trim() || undefined,
          apn: apn.apn?.trim() || undefined,
          mcc: apn.mcc?.trim() || undefined,
          mnc: apn.mnc?.trim() || undefined,
          authType: apn.authType ?? 0,
          user: apn.user?.trim() || undefined,
          password: apn.password || undefined,
          proxyHost: apn.proxyHost?.trim() || undefined,
          proxyPort: apn.proxyPort ?? undefined,
          mmsc: apn.mmsc?.trim() || undefined,
          mmsProxyHost: apn.mmsProxyHost?.trim() || undefined,
          mmsProxyPort: apn.mmsProxyPort ?? undefined,
          apnTypes: apn.apnTypes && apn.apnTypes > 0 ? apn.apnTypes : 1,
          protocol: apn.protocol ?? 0,
          roamingProtocol: apn.roamingProtocol ?? 0,
          networkTypeBitmask: apn.networkTypeBitmask ?? undefined,
          carrierEnabled: apn.carrierEnabled ?? true,
          mtuV4: apn.mtuV4 ?? undefined,
          mtuV6: apn.mtuV6 ?? undefined,
        }))
        .filter((apn) => apn.entryName || apn.apn),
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

  /**
   * Отправка формы: валидация киоска и подтверждение снятия приложений (ADR-023).
   * Приложения, которых больше нет в списке, будут удалены с устройств — сначала confirm.
   */
  const handleSubmit = async () => {
    // Валидация выбранного киоск-приложения: данные считаем недоверенными и на клиенте.
    const mainApp = formData.mainApp.trim();
    if (formData.kioskMode && !mainApp) {
      toast.error('Для режима киоска выберите основное приложение');
      setActiveTab('kiosk');
      return;
    }
    if (mainApp && !PACKAGE_ID_RE.test(mainApp)) {
      toast.error('Пакет основного приложения должен быть в формате com.hmdm.launcher');
      setActiveTab('kiosk');
      return;
    }
    const removed = appsToBeRemoved();
    if (removed.length > 0) {
      setRemovedAppsToConfirm(removed);
      return;
    }
    await saveConfiguration();
  };

  if (configError) {
    return (
      <div className="max-w-6xl mx-auto px-4 py-8">
        <div className="bg-red-50 dark:bg-red-500/10 border border-red-200 dark:border-red-500/30 text-red-700 dark:text-red-300 px-6 py-4 rounded-xl">
          Не удалось загрузить конфигурацию. Обновите страницу или проверьте доступность сервера.
        </div>
      </div>
    );
  }

  if (isLoadingConfig) return <div className="flex justify-center p-20">Загрузка...</div>;
  return (
    <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8 pb-24">
      <div className="mb-8">
        <h1 id={titleId} className="text-3xl font-bold text-gray-900">
          {isEdit
            ? `Редактирование конфигурации${formData.name ? ` (${formData.name})` : ''}`
            : 'Новая конфигурация'}
        </h1>
        <p className="mt-2 text-sm text-gray-600">Заполните параметры профиля устройства</p>
      </div>

      {/* Категории конфигурации. Вкладки по КЛЮЧУ, а не по индексу: перестановка
          разделов больше не ломает переходы из валидации (см. handleSubmit). */}
      <nav aria-label="Категории конфигурации" className="mb-8 bg-gray-100 p-1.5 rounded-xl flex space-x-2 overflow-x-auto">
        {CONFIG_TABS.map((tab) => (
          <button
            key={tab.id}
            type="button"
            onClick={() => setActiveTab(tab.id)}
            aria-current={activeTab === tab.id ? 'true' : undefined}
            className={`flex items-center whitespace-nowrap py-2.5 px-5 rounded-lg font-medium text-sm transition-all duration-200 ${
              activeTab === tab.id
                ? 'bg-surface shadow-sm text-indigo-700 dark:text-indigo-300'
                : 'text-gray-600 hover:bg-surface/60 hover:text-gray-900'
            }`}
          >
            <tab.icon size={18} className="mr-2" />
            <span>{tab.name}</span>
          </button>
        ))}
      </nav>

      {/* «Живой» предпросмотр экрана устройства — ПЛАВАЮЩЕЕ схлопываемое окно поверх
          содержимого (см. `ConfigPreviewPanel`), а не колонка формы: раньше правая колонка
          320px сужала форму и «роняла» таблицы/карточки (`plan-config-preview-icons-floating.md`
          §2, факт F9). Форма занимает всю ширину. */}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          handleSubmit();
        }}
        aria-labelledby={titleId}
        className="space-y-6"
      >
        {/* ==================== 1. Общее ==================== */}
        {activeTab === 'general' && (
          <>
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <FormCard title="Профиль">
            <div className="space-y-5 max-w-2xl">
              <InputField
                label="Название"
                value={formData.name}
                onChange={(v: string) => handleChange('name', v)}
                hint="Имя конфигурации в панели (устройствам не передаётся)."
              />
              <div>
                <label htmlFor="config-description" className="block text-sm font-medium text-gray-700 mb-1">
                  Описание
                </label>
                <textarea
                  id="config-description"
                  value={formData.description}
                  onChange={(e) => handleChange('description', e.target.value)}
                  rows={3}
                  className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
                />
              </div>
              <InputField
                label="Название организации"
                value={formData.organizationName}
                onChange={(v: string) => handleChange('organizationName', v)}
                placeholder="Например, Qurity MDM"
                maxLength={255}
                hint="Платформа показывает его на устройстве вместо общей формулировки («Это устройство принадлежит …»). Применяется под Device Owner; пусто — не задавать."
              />
              <div>
                <div className="flex items-center justify-between">
                  <label htmlFor="config-password" className="block text-sm font-medium text-gray-700">
                    Пароль администратора
                  </label>
                  {hasPassword && (
                    <label className="flex items-center text-sm">
                      <input
                        type="checkbox"
                        checked={changePassword}
                        onChange={(e) => {
                          setChangePassword(e.target.checked);
                          if (!e.target.checked) handleChange('password', '');
                        }}
                        className="mr-1"
                      />
                      Изменить пароль
                    </label>
                  )}
                </div>
                <input
                  id="config-password"
                  type="password"
                  autoComplete="new-password"
                  value={formData.password}
                  onChange={(e) => handleChange('password', e.target.value)}
                  disabled={hasPassword && !changePassword}
                  placeholder={hasPassword ? 'Пароль установлен' : 'Установите пароль'}
                  className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 transition-all disabled:bg-gray-100"
                />
                {hasPassword && !changePassword && (
                  <p className="text-xs text-gray-500 mt-1">
                    Пароль уже установлен. Чтобы изменить, отметьте чекбокс.
                  </p>
                )}
              </div>
            </div>
          </FormCard>
            <FormCard title="Детальная информация">
              <div className="space-y-5 max-w-2xl">
                <Toggle
                  checked={formData.detailedInfoEnabled}
                  onChange={(v: boolean) => handleChange('detailedInfoEnabled', v)}
                  label="Собирать данные об устройстве"
                  controls={formData.detailedInfoEnabled ? 'detailed-info-body' : undefined}
                />
                {formData.detailedInfoEnabled && (
                  <div id="detailed-info-body" className="space-y-5">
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
                      hint="Данные старше указанного срока автоматически удаляются с сервера. Рекомендуется 7–30 дней."
                    />
                    <InputField
                      label="Хранение логов устройства (дни)"
                      type="number"
                      value={formData.logRetentionDays}
                      onChange={(v: string) => handleChange('logRetentionDays', Math.max(0, parseInt(v) || 0))}
                      placeholder="30"
                      hint="Удалённые логи старше указанного срока удаляются с сервера автоматически (ночью). 0 — не удалять автоматически. По умолчанию 30 дней."
                    />
                  </div>
                )}
              </div>
            </FormCard>
          </div>
            <FormCard title="Настройка логирования">
              <div className="mb-6">
                <button
                  type="button"
                  onClick={openAddRule}
                  className="bg-surface border border-border-strong hover:bg-gray-50 text-gray-700 rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center space-x-2"
                >
                  <span>+</span><span>Добавить правило</span>
                </button>
              </div>
              {/* Карточный адаптив — общий механизм `rt-*` (см. `index.css`, гайд `responsive-table`).
                  Ширины столбцов НЕ фиксируем (`table-fixed` + `%` убирали у «Действий» место под
                  тач-цели 44×44 и столбец перекрывал «Приложение»): пусть колонки распределяются
                  по содержимому, а на узком экране таблица становится карточками. */}
              <div className="rt-wrap">
                <div
                  className="rt-scroll"
                  tabIndex={0}
                  role="region"
                  aria-label="Правила логирования"
                >
                  <table className="rt min-w-full divide-y divide-border">
                    <caption className="sr-only">Правила логирования</caption>
                    <thead className="bg-gray-50">
                      <tr>
                        <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Наименование правила</th>
                        <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Активно</th>
                        <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Уровень</th>
                        <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Фильтр</th>
                        <th scope="col" className="px-4 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider">Приложение</th>
                        <th scope="col" className="px-4 py-3 text-right text-xs font-semibold text-gray-600 uppercase tracking-wider">Действия</th>
                      </tr>
                    </thead>
                  <tbody className="bg-surface divide-y divide-border">
                    {formData.loggingRules.length === 0 ? (
                      <tr>
                        <td colSpan={6} className="px-4 py-10 text-center text-gray-500">Нет добавленных правил</td>
                      </tr>
                    ) : (
                      formData.loggingRules.map((rule, idx) => {
                        const app = allApplications.find(a => a.packageName === rule.packageId);
                        const appDisplay = rule.packageId
                          ? (app ? `${app.name} (${rule.packageId})` : rule.packageId)
                          : null;
                        return (
                          <tr key={idx} className="group hover:bg-gray-50 transition-colors">
                            <th scope="row" className="px-4 py-4 text-sm font-medium text-gray-900">{rule.name}</th>
                            <td data-label="Активно" className="px-4 py-4 whitespace-nowrap">
                              <span className={`inline-flex px-2 py-1 text-xs font-semibold rounded-full ${rule.active ? 'bg-green-100 dark:bg-green-500/15 text-green-800 dark:text-green-300' : 'bg-gray-100 text-gray-600'}`}>
                                {rule.active ? 'Да' : 'Нет'}
                              </span>
                            </td>
                            <td data-label="Уровень" className="px-4 py-4 whitespace-nowrap text-sm text-gray-700">{levelName(rule.logLevel)}</td>
                            <td data-label="Фильтр" className="px-4 py-4 text-sm text-gray-700 max-w-xs truncate" title={rule.filter}>{rule.filter || '—'}</td>
                            <td data-label="Приложение" className="px-4 py-4 text-sm text-gray-700">
                              {appDisplay ? <code className="text-xs text-gray-700 break-all">{appDisplay}</code> : <span className="text-gray-400">Все приложения</span>}
                            </td>
                            <td className="rt-actions px-4 py-4 text-right">
                              {/* «Компромиссный режим»: в покое группа приглушена (`.row-actions`),
                                  при наведении на строку / фокусе в ней — полный тон (index.css). */}
                              <div className="row-actions flex items-center justify-end gap-1">
                                <button
                                  type="button"
                                  onClick={() => openEditRule(idx)}
                                  title="Редактировать"
                                  aria-label={`Редактировать правило ${rule.name}`}
                                  className="row-action row-action-edit touch-target"
                                >
                                  <Edit className="w-4 h-4" />
                                  <span className="rt-action-text">Редактировать</span>
                                </button>
                                <button
                                  type="button"
                                  onClick={() => removeRule(idx)}
                                  title="Удалить"
                                  aria-label={`Удалить правило ${rule.name}`}
                                  className="row-action row-action-delete touch-target"
                                >
                                  <Trash2 className="w-4 h-4" />
                                  <span className="rt-action-text">Удалить</span>
                                </button>
                              </div>
                            </td>
                          </tr>
                        );
                      })
                    )}
                  </tbody>
                </table>
                </div>
              </div>
            </FormCard>
          </>
        )}
        {/* ==================== 2. Безопасность и доступ ==================== */}
        {activeTab === 'security' && (
          <>
            {/* Якорные ссылки: раздел длинный (8 карточек), навигация — нативная
                (fragment deep links и Find-in-page работают), без JS-скролла. */}
            <nav aria-label="Разделы безопасности" className="flex flex-wrap gap-2">
              {SECURITY_SECTIONS.map((s) => (
                <a
                  key={s.id}
                  href={`#${s.id}`}
                  className="px-3 py-1.5 text-xs font-medium rounded-full bg-surface border border-border text-gray-700 hover:border-indigo-300 hover:text-indigo-700 dark:text-indigo-300 transition-colors"
                >
                  {s.label}
                </a>
              ))}
            </nav>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <FormCard id="sec-hardening" title="Защита устройства и доступ">
                <div className="space-y-2 divide-y divide-border">
                  <Toggle
                    checked={formData.lockStatusBar}
                    onChange={(v: boolean) => handleChange('lockStatusBar', v)}
                    label="Блокировка статус-бара"
                  />
                  <Toggle
                    checked={formData.disableScreenshots}
                    onChange={(v: boolean) => handleChange('disableScreenshots', v)}
                    label="Запретить скриншоты"
                  />
                  <Toggle
                    checked={formData.adminTotpAllowed}
                    onChange={(v: boolean) => handleChange('adminTotpAllowed', v)}
                    label="Разрешить второй фактор (TOTP) доступа в админ-панель"
                    hint="Снятие действует при следующей синхронизации (до 15 минут). Включить второй фактор из панели нельзя — он настраивается на самом устройстве и хранится только там."
                  />
                  <Toggle
                    checked={formData.blockUnlistedApps}
                    onChange={(v: boolean) => handleChange('blockUnlistedApps', v)}
                    label="Запретить запуск приложений вне списка"
                    hint="Устройство будет возвращать на лаунчер при открытии приложения, которого нет в «Приложениях» конфигурации. Работает вне режима киоска (в киоске список уже ограничен). Использует accessibility-сервис MDM — он включается автоматически."
                  />
                  <Toggle
                    checked={formData.uninstallUnlistedApps}
                    onChange={(v: boolean) => handleChange('uninstallUnlistedApps', v)}
                    label="Удалять приложения вне списка"
                    hint="Приложения, которых нет в «Приложениях» конфигурации, будут удалены с устройства: при назначении другой конфигурации (приложения прежней) и при синхронизации — сторонние приложения, установленные вручную. Системные и критичные приложения (лаунчер, клавиатура, «Настройки») не удаляются. Операция необратима — включайте осознанно."
                  />
                </div>
              </FormCard>

              <FormCard id="sec-password" title="Пароль и блокировка экрана">
                <div className="space-y-4">
                  <fieldset className="rounded-lg border border-border p-4">
                    <legend className="px-2 text-sm font-semibold text-gray-700">Требования к паролю</legend>
                    <div className="space-y-4">
                      <SelectField
                        label="Режим"
                        value={formData.passwordMode}
                        onChange={(v: string) => handleChange('passwordMode', v)}
                        hint="Задаёт состав пароля (Device Owner): что вообще допустимо — только наличие, цифры, буквы и цифры или ещё и разный регистр со знаками."
                        options={[
                          { value: 'none', label: 'Нет' },
                          { value: 'present', label: 'Пароль должен присутствовать' },
                          { value: 'simple', label: 'Простой (6 символов+)' },
                          { value: 'medium', label: 'Средний (8+, буквы и цифры)' },
                          { value: 'strong', label: 'Сложный (8+, разный регистр, цифры, знаки)' },
                        ]}
                      />
                      <InputField
                        label="Мин. длина пароля/PIN"
                        type="number"
                        value={formData.passwordMinLength ?? ''}
                        onChange={(v: string) =>
                          handleChange('passwordMinLength', v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))
                        }
                        placeholder="например, 6"
                        disabled={!minLengthAvailable}
                        hint={
                          minLengthAvailable
                            ? 'Уточняет режим: переопределяет длину, заданную выбранным режимом.'
                            : 'Недоступно при этом режиме: Android применяет минимальную длину для «Простой», «Средний» и «Сложный» (нужно качество пароля не ниже NUMERIC).'
                        }
                      />
                    </div>
                  </fieldset>
                  <InputField
                    label="Срок действия пароля (дни)"
                    type="number"
                    value={formData.passwordExpirationDays ?? ''}
                    onChange={(v: string) =>
                      handleChange('passwordExpirationDays', v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))
                    }
                    placeholder="например, 90"
                  />
                  <p className="text-xs text-gray-500">
                    Пустое поле = требование не проверяется: сохранённое ранее значение снимается с устройства.
                  </p>
                  <fieldset className="rounded-lg border border-border p-4">
                    <legend className="px-2 text-sm font-semibold text-gray-700">Тайм-ауты</legend>
                    <div className="space-y-4">
                      <InputField
                        label="Тайм-аут блокировки экрана (сек)"
                        type="number"
                        value={formData.keyguardTimeoutSecs ?? ''}
                        onChange={(v: string) =>
                          handleChange('keyguardTimeoutSecs', v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))
                        }
                        placeholder="например, 300"
                        hint="Пустое поле = ограничение снимается с устройства."
                      />
                      <Toggle
                        checked={formData.manageTimeout}
                        onChange={(v: boolean) => handleChange('manageTimeout', v)}
                        label="Управление таймаутом экрана"
                        hint="Запрещает пользователю менять «Время до отключения экрана»; само значение — ниже."
                        controls={formData.manageTimeout ? 'timeout-body' : undefined}
                      />
                      {formData.manageTimeout && (
                        <div id="timeout-body">
                          <InputField
                            label="Таймаут экрана (с)"
                            type="number"
                            value={formData.timeout}
                            onChange={(v: string) => handleChange('timeout', parseInt(v))}
                          />
                        </div>
                      )}
                    </div>
                  </fieldset>
                </div>
              </FormCard>

            </div>

            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              <FormCard id="sec-restrictions" title="Ограничения устройства (Android)" className="lg:col-span-2">
                <p className="text-xs text-gray-500 mb-4">
                  Политики устройства (<code>UserManager.DISALLOW_*</code>). Применяются клиентом
                  на устройствах этой конфигурации. Значения вне каталога можно задать в режиме
                  «Дополнительно» (сервер принимает корректный формат ключа).
                </p>
                <RestrictionSelector
                  value={formData.restrictions}
                  onChange={(csv) => handleChange('restrictions', csv)}
                />
              </FormCard>

              <FormCard id="sec-vpn" title="VPN (always-on)">
                <div className="space-y-3">
                  <Toggle
                    checked={formData.vpnEnabled}
                    onChange={(v: boolean) => handleChange('vpnEnabled', v)}
                    label="Включить VPN (always-on)"
                    controls={formData.vpnEnabled ? 'sec-vpn-body' : undefined}
                  />
                  {formData.vpnEnabled && (
                    <div id="sec-vpn-body" className="space-y-3">
                      <InputField
                        label="Пакет VPN-приложения"
                        value={formData.vpnPackage}
                        onChange={(v: string) => handleChange('vpnPackage', v)}
                        placeholder="например, kz.gamma.certexvpn"
                        identifier
                        hint="Пакет должен быть установлен на устройстве (можно добавить его в приложения конфигурации). Профиль VPN настраивает само приложение — панель не хранит ключи и пароли."
                      />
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
                        <div role="note" className="bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 text-amber-800 dark:text-amber-300 px-4 py-3 rounded-lg text-sm">
                          <b>Внимание.</b> При включённом lockdown устройство без работающего VPN
                          теряет связь с сервером — вернуть управление можно только физическим
                          доступом. Применяйте осознанно.
                        </div>
                      )}
                    </div>
                  )}
                </div>
              </FormCard>

              <FormCard id="sec-certificates" title="Доверенные CA-сертификаты">
                <CertificateSelector
                  certificates={certificates}
                  selectedIds={formData.certificateIds}
                  onChange={(next) => handleChange('certificateIds', next)}
                />
              </FormCard>

              <FormCard id="sec-wifi" title="Доступ к Wi-Fi">
                <div className="space-y-5">
                  <InputField
                    label="WiFi SSID"
                    value={formData.wifiSsid}
                    onChange={(v: string) => handleChange('wifiSsid', v)}
                    identifier
                  />
                  <InputField
                    label="WiFi пароль"
                    type="password"
                    value={formData.wifiPassword}
                    onChange={(v: string) => handleChange('wifiPassword', v)}
                    secret
                  />
                  <SelectField
                    label="Тип защиты WiFi"
                    value={formData.wifiSecurity}
                    onChange={(v: string) => handleChange('wifiSecurity', v)}
                    options={[
                      { value: 'NONE', label: 'NONE' },
                      { value: 'WPA', label: 'WPA' },
                      { value: 'WEP', label: 'WEP' },
                      { value: 'EAP', label: 'EAP' },
                    ]}
                  />
                  <Toggle
                    checked={formData.showWifi}
                    onChange={(v: boolean) => handleChange('showWifi', v)}
                    label="Настройки Wi-Fi при ошибке подключения"
                  />
                </div>
              </FormCard>

              <FormCard id="sec-compliance" title="Соответствие политике">
                <div className="space-y-3">
                  <Toggle
                    checked={formData.complianceEnabled}
                    onChange={(v: boolean) => handleChange('complianceEnabled', v)}
                    label="Включить оценку соответствия"
                    controls={formData.complianceEnabled ? 'sec-compliance-body' : undefined}
                    hint="Статус считается на существующих данных парка (версия Android, снимки подробной информации, время последней связи) — без изменений на клиенте."
                  />
                  {formData.complianceEnabled && (
                    <div id="sec-compliance-body" className="space-y-4">
                      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                        <InputField
                          label="Минимальная версия Android (API level)"
                          type="number"
                          value={formData.complianceMinApiLevel ?? ''}
                          onChange={(v: string) =>
                            handleChange('complianceMinApiLevel', v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))
                          }
                          placeholder="например, 26"
                        />
                        <InputField
                          label="Макс. время без связи (часы)"
                          type="number"
                          value={formData.complianceMaxStaleHours ?? ''}
                          onChange={(v: string) =>
                            handleChange('complianceMaxStaleHours', v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))
                          }
                          placeholder="например, 48"
                        />
                        <InputField
                          label="Мин. заряд батареи (%)"
                          type="number"
                          value={formData.complianceMinBatteryLevel ?? ''}
                          onChange={(v: string) =>
                            handleChange('complianceMinBatteryLevel', v.trim() === '' ? null : Math.max(1, parseInt(v) || 1))
                          }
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
                        <Toggle
                          checked={formData.requireEncryption}
                          onChange={(v: boolean) => handleChange('requireEncryption', v)}
                          label="Требовать шифрование хранилища"
                        />
                      </div>
                      <p className="text-xs text-gray-500">
                        Пустое числовое поле = требование не проверяется. Устройства получат статус
                        Соответствует / Нарушение / Неизвестно; при изменении оценки пересчитываются сразу.
                      </p>
                    </div>
                  )}
                </div>
              </FormCard>

              <FormCard
                id="sec-server"
                title="Смена сервера и развёртывание"
                className="lg:col-span-2"
              >
                <div className="space-y-5 max-w-2xl">
                  <InputField
                    label="URL нового сервера"
                    value={formData.newServerUrl}
                    onChange={(v: string) => handleChange('newServerUrl', v)}
                    placeholder="https://"
                    identifier
                    hint="Оставьте пустым, чтобы устройство осталось на текущем сервере."
                  />
                  {formData.newServerUrl.trim() !== '' && (
                    <div role="note" className="bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 text-amber-800 dark:text-amber-300 px-4 py-3 rounded-lg text-sm">
                      <b>Внимание.</b> Смена адреса сервера уводит устройство с текущего контура: если
                      новый сервер недоступен или не знает это устройство, управление будет потеряно —
                      вернуть его можно только физическим доступом. Убедитесь, что новый сервер
                      подготовлен.
                    </div>
                  )}
                  <InputField
                    label="Другие записи QR-кода"
                    value={formData.qrCodeKey}
                    onChange={(v: string) => handleChange('qrCodeKey', v)}
                    identifier
                    hint="Дополнительные поля (key=value через запятую), добавляемые в QR-код развёртывания."
                  />
                </div>
              </FormCard>
            </div>
          </>
        )}
        {/* ==================== 3. Сеть и связь ==================== */}
        {activeTab === 'network' && (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <FormCard title="Модули связи">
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
                  <SelectField
                    label="Bluetooth"
                    value={formData.bluetooth}
                    onChange={(v: string) => handleChange('bluetooth', v)}
                    options={[
                      { value: 'any', label: 'Любой' },
                      { value: 'off', label: 'Выкл' },
                      { value: 'on', label: 'Вкл' },
                    ]}
                  />
                  <SelectField
                    label="Wi-Fi"
                    value={formData.wifi}
                    onChange={(v: string) => handleChange('wifi', v)}
                    options={[
                      { value: 'any', label: 'Любой' },
                      { value: 'off', label: 'Выкл' },
                      { value: 'on', label: 'Вкл' },
                    ]}
                  />
                  <SelectField
                    label="Моб. данные"
                    value={formData.mobileData}
                    onChange={(v: string) => handleChange('mobileData', v)}
                    options={[
                      { value: 'any', label: 'Любой' },
                      { value: 'off', label: 'Выкл' },
                      { value: 'on', label: 'Вкл' },
                    ]}
                  />
                  <SelectField
                    label="GPS"
                    value={formData.gps}
                    onChange={(v: string) => handleChange('gps', v)}
                    options={[
                      { value: 'any', label: 'Любой' },
                      { value: 'off', label: 'Выкл' },
                      { value: 'on', label: 'Вкл' },
                    ]}
                  />
                </div>
                <p className="text-xs text-gray-500">
                  «Любой» — политика не применяется; «Вкл»/«Выкл» — состояние принудительно
                  включается или выключается на устройстве.
                </p>
                <div className="border-t border-border pt-5 space-y-4">
                  <Toggle
                    checked={formData.bluetoothEnforceAllowlist}
                    onChange={(v: boolean) => handleChange('bluetoothEnforceAllowlist', v)}
                    label="Разрешать Bluetooth только с устройствами из списка"
                    hint="На устройстве включается предсопряжение разрешённых устройств и запрет изменения настроек Bluetooth. Действует при включённом Bluetooth и правах Device Owner."
                  />
                  {formData.bluetoothEnforceAllowlist && (
                    <BluetoothAllowlistEditor
                      value={formData.bluetoothAllowedDevices}
                      onChange={(v: string) => handleChange('bluetoothAllowedDevices', v)}
                    />
                  )}
                </div>

              </div>
            </FormCard>

            <FormCard title="Push">
              <div className="space-y-5 max-w-2xl">
                <SelectField
                  label="Способ доставки"
                  value={formData.pushOptions}
                  onChange={(v: string) => handleChange('pushOptions', v)}
                  hint="MQTT доставляет команды в спящем режиме; HTTP-опрос работает без постоянного соединения."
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
              </div>
            </FormCard>

            <FormCard title="Мобильная сеть (APN)" className="lg:col-span-2">
              <div className="space-y-5">
                <p
                  role="note"
                  className="rounded-lg border border-amber-200 dark:border-amber-500/30 bg-amber-50 dark:bg-amber-500/10 p-3 text-xs text-amber-900 dark:text-amber-200"
                >
                  Включение управляемой точки доступа может <b>оборвать мобильную связь</b> с устройством:
                  при неверных параметрах оператора оно потеряет связь, и вернуть управление можно будет
                  только физическим доступом. Сверьте параметры у оператора перед включением.
                </p>

                <Toggle
                  checked={formData.apnOverrideEnabled}
                  onChange={(v: boolean) => handleChange('apnOverrideEnabled', v)}
                  label="Применять APN из этой конфигурации (override APN)"
                  hint="Действует только на устройствах с правами Device Owner (Android 9 / API 28+). Пароль APN передаётся по защищённому каналу и не попадает в журналы."
                />

                {/* V61: роуминг (нужен для SIM, где данные доступны только в роуминге) и правило
                    «гасить Wi-Fi» — чтобы трафик шёл через мобильную сеть, а не через Wi-Fi. */}
                <Toggle
                  checked={formData.allowDataRoaming}
                  onChange={(v: boolean) => handleChange('allowDataRoaming', v)}
                  label="Передача данных в роуминге"
                  hint="Device Owner выставляет системную настройку «передача данных в роуминге» и читает её обратно. Нужно, когда мобильные данные оператора доступны только в роуминге. При выключении настройка явно снимается."
                />
                <Toggle
                  checked={formData.turnOffWifiWithApn}
                  onChange={(v: boolean) => handleChange('turnOffWifiWithApn', v)}
                  label="Отключать Wi-Fi при активном APN и роуминге"
                  hint="Действует, только когда включены оба пункта выше: сервер отдаёт устройству команду выключить Wi-Fi (Wi-Fi не должен «перехватывать» трафик). Выключите флаг — Wi-Fi снова будет по настройке «Wi-Fi» из конфигурации."
                />

                {formData.apnSettings.map((apn, index) => (
                  <fieldset key={index} className="rounded-lg border border-border bg-gray-50 p-4">
                    <legend className="px-2 text-sm font-semibold text-gray-800">
                      Точка доступа {index + 1}
                      {apn.entryName ? `: ${apn.entryName}` : ''}
                    </legend>
                    <div className="space-y-4">
                      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                        <InputField
                          label="Имя точки доступа"
                          value={apn.entryName ?? ''}
                          onChange={(v: string) => updateApn(index, { entryName: v })}
                          placeholder="MTS Internet"
                          maxLength={255}
                          identifier
                        />
                        <InputField
                          label="APN"
                          value={apn.apn ?? ''}
                          onChange={(v: string) => updateApn(index, { apn: v })}
                          placeholder="internet.mts.ru"
                          maxLength={255}
                          identifier
                        />
                      </div>
                      <div className="grid grid-cols-2 sm:grid-cols-3 gap-4">
                        <InputField
                          label="MCC"
                          value={apn.mcc ?? ''}
                          onChange={(v: string) => updateApn(index, { mcc: v })}
                          placeholder="401"
                          inputMode="numeric"
                          maxLength={3}
                          pattern="\d{2,3}"
                        />
                        <InputField
                          label="MNC"
                          value={apn.mnc ?? ''}
                          onChange={(v: string) => updateApn(index, { mnc: v })}
                          placeholder="01"
                          inputMode="numeric"
                          maxLength={3}
                          pattern="\d{2,3}"
                        />
                        <SelectField
                          label="Авторизация"
                          value={apn.authType ?? 0}
                          onChange={(v: string) => updateApn(index, { authType: parseInt(v, 10) })}
                          options={APN_AUTH_OPTIONS}
                        />
                      </div>

                      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                        <InputField
                          label="Имя пользователя"
                          value={apn.user ?? ''}
                          onChange={(v: string) => updateApn(index, { user: v })}
                          maxLength={255}
                          identifier
                        />
                        <InputField
                          label="Пароль"
                          type="password"
                          value={apn.password ?? ''}
                          onChange={(v: string) => updateApn(index, { password: v })}
                          maxLength={255}
                          secret
                        />
                      </div>

                      <div className="grid grid-cols-2 sm:grid-cols-3 gap-4">
                        <InputField
                          label="Прокси"
                          value={apn.proxyHost ?? ''}
                          onChange={(v: string) => updateApn(index, { proxyHost: v })}
                          placeholder="proxy.example.com"
                          maxLength={255}
                          identifier
                        />
                        <InputField
                          label="Порт прокси"
                          type="number"
                          value={apn.proxyPort ?? ''}
                          onChange={(v: string) => updateApn(index, { proxyPort: v === '' ? null : parseInt(v, 10) })}
                          inputMode="numeric"
                          min={1}
                          max={65535}
                        />
                        <InputField
                          label="MMSC"
                          value={apn.mmsc ?? ''}
                          onChange={(v: string) => updateApn(index, { mmsc: v })}
                          placeholder="http://mmsc.example.com"
                          maxLength={512}
                          identifier
                        />
                      </div>
                      <div className="grid grid-cols-2 sm:grid-cols-3 gap-4">
                        <InputField
                          label="MMS-прокси"
                          value={apn.mmsProxyHost ?? ''}
                          onChange={(v: string) => updateApn(index, { mmsProxyHost: v })}
                          maxLength={255}
                          identifier
                        />
                        <InputField
                          label="Порт MMS-прокси"
                          type="number"
                          value={apn.mmsProxyPort ?? ''}
                          onChange={(v: string) => updateApn(index, { mmsProxyPort: v === '' ? null : parseInt(v, 10) })}
                          inputMode="numeric"
                          min={1}
                          max={65535}
                        />
                        <InputField
                          label="MTU (IPv4)"
                          type="number"
                          value={apn.mtuV4 ?? ''}
                          onChange={(v: string) => updateApn(index, { mtuV4: v === '' ? null : parseInt(v, 10) })}
                          inputMode="numeric"
                          min={1}
                          max={65535}
                          hint="Применяется на Android 13+ (API 33); на более старых версиях игнорируется."
                        />
                      </div>
                      <div className="grid grid-cols-2 sm:grid-cols-3 gap-4">
                        <SelectField
                          label="Протокол"
                          value={apn.protocol ?? 0}
                          onChange={(v: string) => updateApn(index, { protocol: parseInt(v, 10) })}
                          options={APN_PROTOCOL_OPTIONS}
                        />
                        <SelectField
                          label="Протокол в роуминге"
                          value={apn.roamingProtocol ?? 0}
                          onChange={(v: string) => updateApn(index, { roamingProtocol: parseInt(v, 10) })}
                          options={APN_PROTOCOL_OPTIONS}
                        />
                        <InputField
                          label="MTU (IPv6)"
                          type="number"
                          value={apn.mtuV6 ?? ''}
                          onChange={(v: string) => updateApn(index, { mtuV6: v === '' ? null : parseInt(v, 10) })}
                          inputMode="numeric"
                          min={1}
                          max={65535}
                          hint="Применяется на Android 13+ (API 33)."
                        />
                      </div>
                      <fieldset className="rounded-lg border border-border bg-surface p-3">
                        <legend className="px-2 text-xs font-semibold text-gray-700">Типы APN</legend>
                        <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                          {APN_TYPE_FLAGS.map((flag) => (
                            <label
                              key={flag.bit}
                              className="flex items-center gap-2 text-sm text-gray-700 cursor-pointer"
                            >
                              <input
                                type="checkbox"
                                className="rounded border-border-strong text-indigo-600 dark:text-indigo-300 focus:ring-indigo-500"
                                checked={((apn.apnTypes ?? 0) & flag.bit) !== 0}
                                onChange={(e) => toggleApnType(index, flag.bit, e.target.checked)}
                              />
                              <span>{flag.label}</span>
                            </label>
                          ))}
                        </div>
                        <p className="mt-2 text-xs text-gray-500">
                          Если не выбран ни один тип, будет использован <b>default (данные)</b>.
                        </p>
                      </fieldset>
                      <Toggle
                        checked={apn.carrierEnabled ?? true}
                        onChange={(v: boolean) => updateApn(index, { carrierEnabled: v })}
                        label="Носитель включён (carrierEnabled)"
                      />
                      <div className="flex justify-end">
                        <button
                          type="button"
                          onClick={() => removeApn(index)}
                          className="inline-flex items-center gap-1.5 px-3 py-2 text-sm font-medium text-red-700 dark:text-red-300 bg-red-50 dark:bg-red-500/10 hover:bg-red-100 dark:bg-red-500/15 rounded-lg transition-colors"
                        >
                          <Trash2 size={16} />
                          Удалить точку доступа
                        </button>
                      </div>
                    </div>
                  </fieldset>
                ))}
                {formData.apnSettings.length === 0 && (
                  <p className="text-sm text-gray-500">Точки доступа не заданы.</p>
                )}

                <button
                  type="button"
                  onClick={addApn}
                  disabled={formData.apnSettings.length >= MAX_APN_ENTRIES}
                  className="px-4 py-2 text-sm font-medium text-indigo-700 dark:text-indigo-300 bg-indigo-50 dark:bg-indigo-500/10 hover:bg-indigo-100 dark:bg-indigo-500/15 rounded-lg transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
                >
                  Добавить точку доступа
                </button>
              </div>
            </FormCard>
          </div>
        )}
        {/* ==================== 4. Киоск и оформление ==================== */}
        {activeTab === 'kiosk' && (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <FormCard title="Режим киоска">
              <div className="space-y-2 divide-y divide-border">
                <Toggle
                  checked={formData.kioskMode}
                  onChange={(v: boolean) => handleChange('kioskMode', v)}
                  label="Включить режим киоска"
                  controls={formData.kioskMode ? 'kiosk-body' : undefined}
                />
                {formData.kioskMode && (
                  <div id="kiosk-body" className="space-y-2">
                    <div className="pt-3">
                      <label htmlFor="kiosk-main-app" className="block text-sm font-medium text-gray-700 mb-1">
                        Основное приложение (запускается в киоске) *
                      </label>
                      <select
                        id="kiosk-main-app"
                        value={
                          appOptions.some(o => o.pkg === formData.mainApp)
                            ? formData.mainApp
                            : (formData.mainApp ? '__custom__' : '')
                        }
                        onChange={(e) => handleChange('mainApp', e.target.value === '__custom__' ? '' : e.target.value)}
                        disabled={applicationsLoading && appOptions.length === 0}
                        className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface"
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
                        aria-label="Пакет основного приложения"
                        value={formData.mainApp}
                        onChange={(e) => handleChange('mainApp', e.target.value)}
                        placeholder={MDM_LAUNCHER_PKG}
                        autoComplete="off"
                        autoCorrect="off"
                        autoCapitalize="none"
                        spellCheck={false}
                        className={`mt-2 block w-full rounded-lg shadow-sm sm:text-sm border px-4 py-2.5 ${
                          formData.mainApp && !PACKAGE_ID_RE.test(formData.mainApp.trim())
                            ? 'border-red-400 focus:border-red-500 focus:ring-red-500'
                            : 'border-border-strong focus:border-indigo-500 focus:ring-indigo-500'
                        }`}
                      />
                      <p className="text-xs text-gray-500 mt-1">
                        Пакет приложения, которое устройство запускает в режиме киоска (main_app).
                        Без него киоск на устройстве не включится. Для киоска на самом лаунчере выберите «Сам лаунчер MDM».
                      </p>
                      {formData.kioskMode && !formData.mainApp.trim() && (
                        <p className="text-xs text-red-600 dark:text-red-300 mt-1">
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
                  </div>
                )}
                {/* «Держать экран включённым» (`kioskScreenOn`): показываем ВСЕГДА (вне блока киоска),
                    как и «Запускать с другим лаунчером» — настройка действует и без режима киоска. */}
                <Toggle
                  checked={formData.kioskScreenOn}
                  onChange={(v: boolean) => handleChange('kioskScreenOn', v)}
                  label="Держать экран включённым"
                  hint="Пока устройство подключено к питанию (сеть/USB/беспроводная зарядка), экран не гаснет. Применяется клиентом под Device Owner."
                />
                {/* Ограничения системного экрана блокировки (V60,
                    `setKeyguardDisabledFeatures`). Показываем всегда (как kioskScreenOn и
                    runDefaultLauncher): политика нужна и вне режима киоска. */}
                <div className="mt-4">
                  <KeyguardFeatureSelector
                    value={formData.keyguardDisabledFeatures}
                    onChange={(v: string) => handleChange('keyguardDisabledFeatures', v)}
                  />
                </div>
                {/* «Запускать с другим лаунчером» (`runDefaultLauncher`): устройство оставляет
                    свой системный лаунчер вместо лаунчера MDM. По просьбе владельца перенесено
                    из карточки «Обновления и время» в «Режим киоска» (2026-12-09). Настройка
                    видима всегда (не зависит от включённого режима киоска). */}
                <Toggle
                  checked={formData.runDefaultLauncher}
                  onChange={(v: boolean) => handleChange('runDefaultLauncher', v)}
                  label="Запускать с другим лаунчером"
                  hint="Включено — устройство оставляет свой системный лаунчер (лаунчер MDM не назначается домашним). Выключено — домашним (Home) становится лаунчер MDM."
                />
                {/* «Показывать приложения после автозапуска» (`autostartForeground`): задаёт, что
                    показать на экране после автозапуска приложений с «Запуском при загрузке».
                    Перенесено из «Обновления и время» к парной настройке лаунчера (2026-12-09). */}
                <Toggle
                  checked={formData.autostartForeground}
                  onChange={(v: boolean) => handleChange('autostartForeground', v)}
                  label="Показывать приложения после автозапуска"
                  hint="После загрузки устройства приложения с «Запуском при загрузке» останутся на экране. Если выключено — устройство вернётся на лаунчер MDM, а приложения продолжат работать в фоне."
                />
              </div>
            </FormCard>
            <FormCard title="Оформление">
              <div className="space-y-5">
                <Toggle
                  checked={formData.useDefaultDesign}
                  onChange={(v: boolean) => handleChange('useDefaultDesign', v)}
                  label="Использовать дизайн по умолчанию"
                  controls={formData.useDefaultDesign ? undefined : 'design-body'}
                />
                {!formData.useDefaultDesign && (
                  <div id="design-body" className="space-y-5">
                    <div className="flex items-center space-x-4">
                      <input
                        type="color"
                        aria-label="Цвет фона"
                        value={formData.backgroundColor}
                        onChange={(e) => handleChange('backgroundColor', e.target.value)}
                        className="w-12 h-12 border-0 cursor-pointer rounded-md shadow-sm"
                      />
                      <InputField
                        label="Цвет фона"
                        value={formData.backgroundColor}
                        onChange={(v: string) => handleChange('backgroundColor', v)}
                        identifier
                      />
                    </div>
                    <div className="flex items-center space-x-4">
                      <input
                        type="color"
                        aria-label="Цвет текста"
                        value={formData.textColor}
                        onChange={(e) => handleChange('textColor', e.target.value)}
                        className="w-12 h-12 border-0 cursor-pointer rounded-md shadow-sm"
                      />
                      <InputField
                        label="Цвет текста"
                        value={formData.textColor}
                        onChange={(v: string) => handleChange('textColor', v)}
                        identifier
                      />
                    </div>
                  </div>
                )}

                <div>
                  <label htmlFor="bg-image-url" className="block text-sm font-medium text-gray-700 mb-1">
                    Фоновое изображение (рабочий стол)
                  </label>
                  <div className="flex items-center space-x-2">
                    <input
                      id="bg-image-url"
                      type="text"
                      value={formData.backgroundImageUrl}
                      onChange={(e) => handleChange('backgroundImageUrl', e.target.value)}
                      placeholder="https://example.com/home.png"
                      autoComplete="off"
                      autoCorrect="off"
                      autoCapitalize="none"
                      spellCheck={false}
                      className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
                    />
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
                  <label htmlFor="lock-image-url" className="block text-sm font-medium text-gray-700 mb-1">
                    Заставка (экран блокировки)
                  </label>
                  <div className="flex items-center space-x-2">
                    <input
                      id="lock-image-url"
                      type="text"
                      value={formData.lockScreenImageUrl}
                      onChange={(e) => handleChange('lockScreenImageUrl', e.target.value)}
                      placeholder="https://example.com/lock.png"
                      autoComplete="off"
                      autoCorrect="off"
                      autoCapitalize="none"
                      spellCheck={false}
                      className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
                    />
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

                <SelectField
                  label="Что менять на устройстве"
                  value={formData.wallpaperChangeMode}
                  onChange={(v: string) => handleChange('wallpaperChangeMode', v)}
                  options={[
                    { value: 'BOTH', label: 'Оба (рабочий стол и заставка)' },
                    { value: 'HOME', label: 'Только рабочий стол' },
                    { value: 'LOCK', label: 'Только заставка' },
                    { value: 'NONE', label: 'Не менять' },
                  ]}
                />
                <SelectField
                  label="Размер иконок"
                  value={formData.iconSize}
                  onChange={(v: string) => handleChange('iconSize', v)}
                  options={[
                    { value: '100', label: 'Маленькие' },
                    { value: '120', label: 'Средние (+20%)' },
                    { value: '140', label: 'Большие (+40%)' },
                  ]}
                />
                <SelectField
                  label="Заголовок рабочего стола"
                  value={formData.title}
                  onChange={(v: string) => handleChange('title', v)}
                  hint="Значение, которое клиент подставляет в заголовок (custom1–custom3 — поля профиля устройства)."
                  options={withCurrentOption(TITLE_OPTIONS, formData.title)}
                />
              </div>
            </FormCard>
          </div>
        )}
        {/* ==================== 5. Экран и обновления ==================== */}
        {activeTab === 'device' && (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <FormCard title="Экран и звук">
              <div className="space-y-5">
                <SelectField
                  label="Управление яркостью"
                  value={formData.brightnessMode}
                  onChange={(v: string) => handleChange('brightnessMode', v)}
                  options={[
                    { value: 'none', label: 'Нет' },
                    { value: 'manual', label: 'Значение' },
                    { value: 'auto', label: 'Авто' },
                  ]}
                />
                {formData.brightnessMode === 'manual' && (
                  <div className="bg-gray-50 p-3 rounded-lg">
                    <label htmlFor="brightness-range" className="block text-sm font-medium text-gray-700 mb-2">
                      Яркость: {formData.brightness}%
                    </label>
                    <input
                      id="brightness-range"
                      type="range"
                      min="0"
                      max="100"
                      value={formData.brightness}
                      onChange={(e) => handleChange('brightness', parseInt(e.target.value))}
                      className="w-full h-2 bg-gray-200 rounded-lg appearance-none cursor-pointer accent-indigo-600"
                    />
                  </div>
                )}
                <SelectField
                  label="Ориентация"
                  value={formData.orientation}
                  onChange={(v: string) => handleChange('orientation', v)}
                  options={[
                    { value: 'UNSPECIFIED', label: 'Не фиксировать' },
                    { value: 'PORTRAIT', label: 'Портретная' },
                    { value: 'LANDSCAPE', label: 'Альбомная' },
                  ]}
                />
                <p className="text-xs text-gray-500">
                  Таймауты экрана и блокировки задаются вместе — «Безопасность и доступ» → «Пароль и блокировка экрана».
                </p>
                <Toggle
                  checked={formData.lockVolume}
                  onChange={(v: boolean) => handleChange('lockVolume', v)}
                  label="Блокировка громкости"
                />
                <Toggle
                  checked={formData.manageVolume}
                  onChange={(v: boolean) => handleChange('manageVolume', v)}
                  label="Управление громкостью"
                  controls={formData.manageVolume ? 'volume-body' : undefined}
                />
                {formData.manageVolume && (
                  <div id="volume-body" className="bg-gray-50 p-3 rounded-lg">
                    <label htmlFor="volume-range" className="block text-sm font-medium text-gray-700 mb-2">
                      Громкость: {formData.volume}%
                    </label>
                    <input
                      id="volume-range"
                      type="range"
                      min="0"
                      max="100"
                      value={formData.volume}
                      onChange={(e) => handleChange('volume', parseInt(e.target.value))}
                      className="w-full h-2 bg-gray-200 rounded-lg appearance-none cursor-pointer accent-indigo-600"
                    />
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
                  <InputField
                    label="Временная зона"
                    value={formData.timeZone}
                    onChange={(v: string) => handleChange('timeZone', v)}
                    placeholder="Europe/Moscow"
                    identifier
                  />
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
                    <InputField
                      label="С"
                      type="time"
                      value={formData.systemUpdateFrom}
                      onChange={(v: string) => handleChange('systemUpdateFrom', v)}
                    />
                    <InputField
                      label="До"
                      type="time"
                      value={formData.systemUpdateTo}
                      onChange={(v: string) => handleChange('systemUpdateTo', v)}
                    />
                  </div>
                )}
                <Toggle
                  checked={formData.scheduleAppUpdate}
                  onChange={(v: boolean) => handleChange('scheduleAppUpdate', v)}
                  label="Обновление приложений по расписанию"
                  controls={formData.scheduleAppUpdate ? 'app-update-body' : undefined}
                />
                {formData.scheduleAppUpdate && (
                  <div id="app-update-body" className="grid grid-cols-2 gap-4 bg-gray-50 p-3 rounded-lg">
                    <InputField
                      label="С"
                      type="time"
                      value={formData.appUpdateFrom}
                      onChange={(v: string) => handleChange('appUpdateFrom', v)}
                    />
                    <InputField
                      label="До"
                      type="time"
                      value={formData.appUpdateTo}
                      onChange={(v: string) => handleChange('appUpdateTo', v)}
                    />
                  </div>
                )}
              </div>
            </FormCard>
          </div>
        )}
        {/* ==================== 6. Приложения и файлы ==================== */}
        {activeTab === 'apps' && (
          <div className="grid grid-cols-1 gap-6">
            <FormCard title="Приложения конфигурации">
              {/* Полоса поиска и действий. На узком экране — КОЛОНКОЙ: «пилюля» с подписью
                  «Разрешения для других приложений» (неразрывной) в одну строку с поиском и
                  кнопкой не помещалась и на телефоне выезжала за пределы экрана.
                  От `sm:` — прежняя строка с переносом. */}
              <div className="mb-6 flex flex-col gap-3 sm:flex-row sm:flex-wrap sm:items-center">
                <input
                  type="search"
                  placeholder="Поиск по названию или пакету..."
                  aria-label="Поиск приложений"
                  autoComplete="off"
                  value={appFilter}
                  onChange={(e) => setAppFilter(e.target.value)}
                  // Enter здесь НЕ должен отправлять всю форму: гасим нативную
                  // отправку (гайд `ime-safe-enter-submit`). Фильтрация — «живая».
                  onKeyDown={(e) => onEnterSubmit(e, () => undefined)}
                  className="w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:min-w-[14rem] sm:flex-1 sm:text-sm border px-4 py-2.5"
                />
                {appFilter && (
                  <button
                    type="button"
                    onClick={() => setAppFilter('')}
                    className="w-full border border-border-strong text-gray-700 rounded-lg px-4 py-2.5 font-medium transition-colors hover:bg-gray-50 sm:w-auto"
                  >
                    Сбросить
                  </button>
                )}

                {/* Разрешения для других приложений — рядом с поиском приложений.
                    Поле вынесено из карточки «Push» (карточка переехала
                    во вкладку «Сеть и связь»). Гайд `forms` §2: подпись видима, стоит
                    в DOM до контрола и связана явно (`for` + `id`); `aria-label` не
                    используется. Фокус подсвечивает всю «пилюлю» через `focus-within`,
                    поэтому `outline` самого `select` погашен не «в пустоту» (§4:
                    «Never disable focus outlines without providing a high-contrast
                    alternative»). */}
                <div className="flex w-full flex-col gap-1 rounded-lg border border-border-strong bg-surface px-3 py-2.5 shadow-sm transition-colors focus-within:border-indigo-500 focus-within:ring-2 focus-within:ring-indigo-500/20 sm:w-auto sm:flex-row sm:items-center sm:gap-2">
                  <label htmlFor={permissionsSelectId} className="text-sm text-gray-600 sm:whitespace-nowrap">
                    Разрешения для других приложений
                  </label>
                  <select
                    id={permissionsSelectId}
                    value={formData.appPermissions}
                    onChange={(e) => handleChange('appPermissions', e.target.value)}
                    className="w-full rounded bg-transparent text-sm focus:outline-none sm:w-auto"
                  >
                    {APP_PERMISSION_OPTIONS.map((opt) => (
                      <option key={opt.value} value={opt.value}>{opt.label}</option>
                    ))}
                  </select>
                </div>
                <button
                  type="button"
                  onClick={() => setAppPickerOpen(true)}
                  disabled={applicationsLoading}
                  className="inline-flex w-full items-center justify-center gap-2 rounded-lg px-4 py-2.5 font-medium transition-colors bg-indigo-600 text-white hover:bg-indigo-700 disabled:opacity-60 sm:w-auto"
                >
                  <PackagePlus className="h-4 w-4" />
                  Добавить из каталога
                </button>
                <button
                  type="button"
                  onClick={() => setSamsungPresetOpen(true)}
                  className="inline-flex w-full items-center justify-center gap-2 rounded-lg border border-border-strong bg-surface px-4 py-2.5 font-medium text-gray-700 transition-colors hover:bg-gray-50 sm:w-auto"
                  title="Скрыть системные приложения Samsung одним списком — каталог предустановленного ПО из плана"
                >
                  <Smartphone className="h-4 w-4" />
                  Preset Samsung
                </button>
              </div>

              {/* Отключение скрытых приложений (`suspendHiddenApps`, V59): флаг действует вместе
                  с отметками «Скрыть» в таблице ниже — приложение убирается с экрана И
                  приостанавливается (setPackagesSuspended), то есть не работает в фоне. */}
              <Toggle
                checked={formData.suspendHiddenApps}
                onChange={(v: boolean) => handleChange('suspendHiddenApps', v)}
                label="Отключать скрытые приложения"
                hint="Приложения с отметкой «Скрыть» будут дополнительно приостановлены: их фоновые процессы остановятся (меньше расход батареи и трафика). Данные приложения сохраняются, установка не снимается; снятие флага возвращает приложения в прежнее состояние."
              />

              {formData.applications.length === 0 ? (
                <div className="px-6 py-10 text-center text-gray-500 border rounded-lg border-border">
                  <p>Нет добавленных приложений</p>
                  <p className="text-xs mt-1">
                    Добавьте приложение из каталога сервера — кнопка «Добавить из каталога» выше.
                  </p>
                </div>
              ) : visibleApplications.length === 0 ? (
                <div className="px-6 py-10 text-center text-gray-500 border rounded-lg border-border">
                  Ничего не найдено по запросу «{appFilter}»
                </div>
              ) : (
                <>
                  {/*
                    ЕДИНАЯ таблица: на широком контейнере — таблица, на узком — карточки.
                    Адаптив делает CSS через `@container` (гайд `responsive-table`): строки
                    становятся блоками, `<thead>` скрывается, а подпись столбца «впрыскивается»
                    в ячейку из `data-label` (`::before`). Поэтому второго (React) варианта
                    разметки нет — источник истины один.

                    Обёрток две: внешняя — контейнер запросов (контейнер не может запрашивать
                    сам себя), внутренняя — область прокрутки (`role="region"` + `tabindex`
                    делают прокрутку доступной с клавиатуры и понятной скринридеру).
                  */}
                  <div className="rt-wrap">
                    <div
                      className="rt-scroll"
                      tabIndex={0}
                      role="region"
                      aria-label="Приложения конфигурации"
                    >
                      <table className="rt w-full min-w-[56rem] table-fixed divide-y divide-border">
                        <caption className="sr-only">Приложения в конфигурации</caption>
                        <thead className="bg-gray-50">
                          <tr>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[17%]">Приложение</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[4%]" title="Показывать ярлык приложения на главном экране">Ярлык</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[12%]">Название ярлыка</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[5%]">Иконка</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[10%]">Версия</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[8%]" title="Запускать приложение сразу после установки">Запуск после устан.</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[8%]" title="Запускать приложение после загрузки устройства">Запуск при загрузке</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[8%]" title="Порядок вывода ярлыка среди остальных">Порядок</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[8%]">Код кнопки</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[4%]" title="Поместить ярлык в нижний ряд">Низ</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[4%]" title="Запускать по долгому нажатию">Долгое</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[6%]" title="Скрыть приложение на устройстве (Device Owner). Для системных приложений — единственный способ убрать из киоска">Скрыть</th>
                            <th scope="col" className="px-2 py-2 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider leading-tight align-middle break-words w-[6%]"><span className="sr-only">Действия</span></th>
                          </tr>
                        </thead>
                      <tbody className="bg-surface divide-y divide-border">
                        {visibleApplications.map((app) => (
                          <tr key={app.id} className="hover:bg-gray-50 transition-colors">
                            <th scope="row" className="px-2 py-2 text-sm font-medium text-gray-900 truncate" title={app.name}>
                              {app.name}
                            </th>
                            <td data-label="Ярлык" className="px-2 py-2 text-center">
                              <label className="touch-target flex min-h-6 min-w-6 cursor-pointer items-center justify-center">
                                <input
                                  type="checkbox"
                                  checked={app.showIcon}
                                  onChange={(e) => updateApplication(app.id, 'showIcon', e.target.checked)}
                                  aria-label={`Показывать ярлык: ${app.name}`}
                                  className="h-4 w-4 cursor-pointer rounded border-border-strong"
                                />
                              </label>
                            </td>
                            <td data-label="Название ярлыка" className="px-2 py-2">
                              <input
                                type="text"
                                aria-label={`Название ярлыка для ${app.name}`}
                                placeholder="системное"
                                title="Своё название ярлыка на устройстве (пусто — системное)"
                                maxLength={255}
                                value={app.iconText}
                                onChange={(e) => updateApplication(app.id, 'iconText', e.target.value)}
                                className="w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 bg-surface"
                              />
                            </td>
                            <td data-label="Иконка" className="px-2 py-2">
                              <button
                                type="button"
                                onClick={() => setIconDialogAppId(app.id)}
                                aria-label={`Картинка ярлыка для ${app.name}`}
                                title={app.iconUrl || 'Системная иконка приложения'}
                                className="flex items-center gap-1.5 rounded-md border border-border-strong px-1.5 py-1 hover:bg-gray-50 transition-colors"
                              >
                                {app.iconUrl ? (
                                  <img src={app.iconUrl} alt="" className="h-6 w-6 rounded object-contain" />
                                ) : (
                                  <ImageIcon className="h-5 w-5 text-gray-400" />
                                )}
                              </button>
                            </td>
                            <td data-label="Версия" className="px-2 py-2">
                              <select
                                aria-label={`Версия для ${app.name}`}
                                value={app.versionId ?? ''}
                                onChange={(e) => updateApplication(app.id, 'versionId', e.target.value ? Number(e.target.value) : null)}
                                className="w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 bg-surface"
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
                            <td data-label="Запуск после установки" className="px-2 py-2 text-center">
                              <label className="touch-target flex min-h-6 min-w-6 cursor-pointer items-center justify-center">
                                <input
                                  type="checkbox"
                                  checked={app.runAfterInstall}
                                  onChange={(e) => updateApplication(app.id, 'runAfterInstall', e.target.checked)}
                                  aria-label={`Запуск после установки: ${app.name}`}
                                  className="h-4 w-4 cursor-pointer rounded border-border-strong"
                                />
                              </label>
                            </td>
                            <td data-label="Запуск при загрузке" className="px-2 py-2 text-center">
                              <label className="touch-target flex min-h-6 min-w-6 cursor-pointer items-center justify-center">
                                <input
                                  type="checkbox"
                                  checked={app.runAtBoot}
                                  onChange={(e) => updateApplication(app.id, 'runAtBoot', e.target.checked)}
                                  aria-label={`Запуск при загрузке: ${app.name}`}
                                  className="h-4 w-4 cursor-pointer rounded border-border-strong"
                                />
                              </label>
                            </td>
                            <td data-label="Порядок" className="px-2 py-2 text-center">
                              <input
                                type="number"
                                aria-label={`Порядок для ${app.name}`}
                                value={app.sortOrder}
                                onChange={(e) => updateApplication(app.id, 'sortOrder', parseInt(e.target.value) || 0)}
                                className="w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 text-center"
                              />
                            </td>
                            <td data-label="Код кнопки" className="px-2 py-2 text-center">
                              <input
                                type="number"
                                aria-label={`Код кнопки для ${app.name}`}
                                value={app.keycode}
                                onChange={(e) => updateApplication(app.id, 'keycode', parseInt(e.target.value) || 0)}
                                className="w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-1.5 py-1.5 text-center"
                              />
                            </td>
                            <td data-label="Нижняя строка" className="px-2 py-2 text-center">
                              <label className="touch-target flex min-h-6 min-w-6 cursor-pointer items-center justify-center">
                                <input
                                  type="checkbox"
                                  checked={app.bottom}
                                  onChange={(e) => updateApplication(app.id, 'bottom', e.target.checked)}
                                  aria-label={`Нижняя строка: ${app.name}`}
                                  className="h-4 w-4 cursor-pointer rounded border-border-strong"
                                />
                              </label>
                            </td>
                            <td data-label="Долгое нажатие" className="px-2 py-2 text-center">
                              <label className="touch-target flex min-h-6 min-w-6 cursor-pointer items-center justify-center">
                                <input
                                  type="checkbox"
                                  checked={app.longtap}
                                  onChange={(e) => updateApplication(app.id, 'longtap', e.target.checked)}
                                  aria-label={`Долгое нажатие: ${app.name}`}
                                  className="h-4 w-4 cursor-pointer rounded border-border-strong"
                                />
                              </label>
                            </td>
                            <td data-label="Скрыть" className="px-2 py-2 text-center">
                              <label className="touch-target flex min-h-6 min-w-6 cursor-pointer items-center justify-center">
                                <input
                                  type="checkbox"
                                  checked={app.hidden}
                                  onChange={(e) => updateApplication(app.id, 'hidden', e.target.checked)}
                                  aria-label={`Скрыть приложение: ${app.name}`}
                                  title="Скрыть приложение под Device Owner (для системных приложений — единственный способ убрать из киоска)"
                                  className="h-4 w-4 cursor-pointer rounded border-border-strong"
                                />
                              </label>
                            </td>
                            <td className="px-2 py-2 text-center">
                              <button
                                type="button"
                                onClick={() => removeApplication(app.id)}
                                className="rt-action-btn text-red-500 dark:text-red-400 hover:text-red-700 dark:text-red-300 transition-colors"
                                title="Удалить"
                                aria-label={`Удалить ${app.name} из конфигурации`}
                              >
                                <Trash2 className="w-4 h-4" />
                                {/* В «карточном» режиме у ячейки нет `data-label`, поэтому
                                    действие подписывается текстом (иконка без подписи непонятна). */}
                                <span className="rt-action-text">Удалить</span>
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                      </table>
                    </div>
                  </div>
                </>
              )}
            </FormCard>

            <FormCard title="Настройки приложений">
              <p className="text-sm text-gray-500 mb-4">
                Параметры, которые лаунчер и сторонние приложения читают на устройстве по ключу{' '}
                <code className="mx-1 px-1.5 py-0.5 bg-gray-100 rounded text-xs">&lt;packageId&gt;.&lt;имя&gt;</code>.
                Например, <code className="px-1.5 py-0.5 bg-gray-100 rounded text-xs">location_update_time</code>{' '}
                включает сбор геолокации и задаёт интервал в секундах.
                Отмеченные галочкой «Только чтение» настройки приложение на устройстве изменить
                не может (значение задаёт только панель) — это{' '}
                <code className="px-1.5 py-0.5 bg-gray-100 rounded text-xs">readOnly</code> конфигурации.
                Фактические значения, сообщённые устройством, видны в карточке устройства
                («Информация об устройстве» → «Настройки приложений (с устройства)»).
              </p>

              <div className="mb-6">
                <button
                  type="button"
                  onClick={addAppSetting}
                  className="bg-surface border border-border-strong hover:bg-gray-50 text-gray-700 rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center space-x-2"
                >
                  <span>+</span><span>Добавить настройку</span>
                </button>
              </div>

              <div className="rt-wrap">
                <div
                  className="rt-scroll"
                  tabIndex={0}
                  role="region"
                  aria-label="Настройки приложений"
                >
                  <table className="rt min-w-full table-fixed divide-y divide-border">
                    <caption className="sr-only">Настройки приложений</caption>
                    <thead className="bg-gray-50">
                      <tr>
                        <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[26%]">Настройка</th>
                        <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[24%]">Приложение (packageId)</th>
                        <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[26%]">Значение</th>
                        <th scope="col" className="px-6 py-3 text-center text-xs font-semibold text-gray-600 uppercase tracking-wider w-[12%]">Только чтение</th>
                        <th scope="col" className="px-6 py-3 text-right text-xs font-semibold text-gray-600 uppercase tracking-wider w-[12%]">Удалить</th>
                      </tr>
                    </thead>
                  <tbody className="bg-surface divide-y divide-border">
                    {formData.applicationSettings.length === 0 ? (
                      <tr>
                        <td colSpan={5} className="px-6 py-10 text-center text-gray-500">Нет добавленных настроек</td>
                      </tr>
                    ) : (
                      formData.applicationSettings.map((setting, idx) => {
                        const meta = appSettingMeta(setting.settingName);
                        const isNumeric = setting.settingName === 'location_update_time'
                          || setting.settingName === 'kiosk_restart_delay_ms';
                        return (
                          <tr key={idx} className="hover:bg-gray-50 transition-colors align-top">
                            <td data-label="Настройка" className="px-6 py-4 text-sm">
                              <select
                                aria-label="Настройка приложения"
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
                                className="w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5 bg-surface"
                              >
                                {KNOWN_APP_SETTINGS.map(k => (
                                  <option key={k.name} value={k.name}>{k.label}</option>
                                ))}
                                <option value="__custom__">Другая (ввести имя)…</option>
                              </select>
                              {(!meta || setting.settingName === '') && (
                                <input
                                  type="text"
                                  aria-label="Имя настройки"
                                  value={setting.settingName}
                                  onChange={(e) => updateAppSetting(idx, 'settingName', e.target.value.trim())}
                                  placeholder="location_update_time"
                                  autoComplete="off"
                                  autoCorrect="off"
                                  autoCapitalize="none"
                                  spellCheck={false}
                                  className="mt-2 w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-xs border px-2 py-1.5 font-mono"
                                />
                              )}
                              {meta && <p className="text-xs text-gray-400 mt-1">{meta.hint}</p>}
                              {!meta && setting.settingName && (
                                <p className="text-xs text-gray-400 mt-1 font-mono">{setting.settingName}</p>
                              )}
                            </td>
                            <td data-label="Приложение (packageId)" className="px-6 py-4 text-sm">
                              <input
                                type="text"
                                aria-label="Приложение (packageId) настройки"
                                value={setting.packageId}
                                onChange={(e) => updateAppSetting(idx, 'packageId', e.target.value.trim())}
                                placeholder={MDM_LAUNCHER_PKG}
                                autoComplete="off"
                                autoCorrect="off"
                                autoCapitalize="none"
                                spellCheck={false}
                                className="w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5 font-mono"
                              />
                              {setting.packageId === MDM_LAUNCHER_PKG && (
                                <p className="text-xs text-gray-400 mt-1">MDM-лаунчер (по умолчанию)</p>
                              )}
                            </td>
                            <td data-label="Значение" className="px-6 py-4 text-sm">
                              <input
                                type={isNumeric ? 'number' : 'text'}
                                min={isNumeric ? 0 : undefined}
                                aria-label="Значение настройки"
                                value={setting.settingValue}
                                onChange={(e) => updateAppSetting(idx, 'settingValue', e.target.value)}
                                placeholder="значение"
                                className="w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 text-sm border px-2 py-1.5"
                              />
                              {isNumeric && (
                                <p className="text-xs text-gray-400 mt-1">
                                  {setting.settingName === 'location_update_time' ? 'секунды' : 'миллисекунды'}
                                </p>
                              )}
                            </td>
                            <td data-label="Только чтение" className="px-6 py-4 text-center">
                              <label className="flex min-h-[44px] cursor-pointer items-center justify-center">
                                <input
                                  type="checkbox"
                                  aria-label="Только чтение: приложение на устройстве не может изменить значение"
                                  checked={setting.readOnly === true}
                                  onChange={(e) => updateAppSetting(idx, 'readOnly', e.target.checked)}
                                  className="h-4 w-4 rounded border-border-strong text-indigo-600 focus:ring-indigo-500"
                                />
                              </label>
                            </td>
                            <td className="rt-actions px-6 py-4 text-right">
                              <button
                                type="button"
                                onClick={() => removeAppSetting(idx)}
                                className="text-red-500 dark:text-red-400 hover:text-red-700 dark:text-red-300 font-medium text-sm"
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
                </div>
            </FormCard>
            <FormCard title="Файлы на устройстве">
              <div className="mb-6">
                <button
                  type="button"
                  onClick={addFile}
                  className="bg-surface border border-border-strong hover:bg-gray-50 text-gray-700 rounded-lg px-6 py-2.5 font-medium transition-colors shadow-sm flex items-center space-x-2"
                >
                  <span>+</span><span>Добавить файл</span>
                </button>
              </div>
              <div className="rt-wrap">
                <div
                  className="rt-scroll"
                  tabIndex={0}
                  role="region"
                  aria-label="Файлы на устройстве"
                >
                  <table className="rt min-w-full table-fixed divide-y divide-border">
                    <caption className="sr-only">Файлы на устройстве</caption>
                    <thead className="bg-gray-50">
                      <tr>
                        <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[45%]">URL / Файл</th>
                        <th scope="col" className="px-6 py-3 text-left text-xs font-semibold text-gray-600 uppercase tracking-wider w-[40%]">Путь на устройстве</th>
                        <th scope="col" className="px-6 py-3 text-right text-xs font-semibold text-gray-600 uppercase tracking-wider w-[15%]">Удалить</th>
                      </tr>
                    </thead>
                  <tbody className="bg-surface divide-y divide-border">
                    {formData.files.length === 0 ? (
                      <tr>
                        <td colSpan={3} className="px-6 py-10 text-center text-gray-500">Нет добавленных файлов</td>
                      </tr>
                    ) : (
                      formData.files.map((file, idx) => (
                        <tr key={idx} className="hover:bg-gray-50 transition-colors">
                          <td data-label="URL / Файл" className="px-6 py-4 align-top text-sm">
                            <div className="flex flex-col gap-1">
                              <input
                                type="text"
                                aria-label="URL файла"
                                value={file.externalUrl}
                                onChange={(e) => updateFile(idx, 'externalUrl', e.target.value)}
                                placeholder="URL файла"
                                autoComplete="off"
                                className="w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-3 py-1.5"
                              />
                              <button
                                type="button"
                                onClick={() => {
                                  const input = document.createElement('input');
                                  input.type = 'file';
                                  input.onchange = async (e) => {
                                    const fileInput = (e.target as HTMLInputElement).files?.[0];
                                    if (fileInput) await handleFileUpload(fileInput, idx);
                                  };
                                  input.click();
                                }}
                                className="text-indigo-600 dark:text-indigo-300 hover:text-indigo-800 dark:text-indigo-300 text-xs font-medium text-left"
                              >
                                Загрузить с компьютера
                              </button>
                            </div>
                          </td>
                          <td data-label="Путь на устройстве" className="px-6 py-4 align-top">
                            <input
                              type="text"
                              aria-label="Путь на устройстве"
                              value={file.devicePath}
                              onChange={(e) => updateFile(idx, 'devicePath', e.target.value)}
                              placeholder="/sdcard/..."
                              autoComplete="off"
                              autoCorrect="off"
                              autoCapitalize="none"
                              spellCheck={false}
                              className="w-full rounded-md border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-3 py-1.5"
                            />
                          </td>
                          <td className="rt-actions px-6 py-4 align-top text-right">
                            <button
                              type="button"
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
                              className="text-red-500 dark:text-red-400 hover:text-red-700 dark:text-red-300 font-medium transition-colors"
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
                </div>
            </FormCard>
          </div>
        )}
        <div className="fixed bottom-0 left-0 right-0 bg-surface/80 backdrop-blur-xl border-t border-border py-4 z-50">
          <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 flex justify-end space-x-4">
            <button
              type="button"
              onClick={() => navigate('/configurations')}
              className="px-6 py-2.5 bg-surface border border-border-strong text-gray-700 rounded-lg font-medium hover:bg-gray-50 transition-colors shadow-sm"
            >
              Отмена
            </button>
            <button
              type="submit"
              className="px-8 py-2.5 bg-indigo-600 text-white rounded-lg font-medium hover:bg-indigo-700 transition-colors shadow-sm"
            >
              {isEdit ? 'Сохранить изменения' : 'Создать конфигурацию'}
            </button>
          </div>
        </div>
      </form>

      {/* Плавающий предпросмотр: рендерится поверх содержимого (position: fixed внутри),
          состояние — из `previewState`; сворачивается в кнопку (см. ConfigPreviewPanel). */}
      <ConfigPreviewPanel state={previewState} />

      {/* Диалог выбора приложений из каталога сервера («загруженные») — нативный <dialog>. */}
      {appPickerOpen && (
        <ApplicationPickerModal
          applications={allApplications}
          attachedIds={new Set(formData.applications.map((app) => String(app.id)))}
          onAdd={addApplicationsFromCatalog}
          onClose={() => setAppPickerOpen(false)}
        />
      )}

      {/* Пресет «предустановленные приложения Samsung»: скрытие системных приложений (`hidden`, V57).
          Пакеты без записи в каталоге панель создаст как системные — см. `applySamsungPreset`. */}
      {samsungPresetOpen && (
        <SamsungDebloatDialog
          attachedPkgs={attachedPkgs}
          missingPkgs={presetMissingPkgs}
          busy={presetBusy}
          onApply={(selected) => {
            void applySamsungPreset(selected);
          }}
          onClose={() => setSamsungPresetOpen(false)}
        />
      )}

      {/* Диалог «Картинка ярлыка» приложения конфигурации (V51, ADR-020) — нативный <dialog>.
          Значение попадает в состояние формы и сохраняется вместе с конфигурацией. */}
      {iconDialogApp && (
        <AppIconDialog
          appName={iconDialogApp.name}
          iconUrl={iconDialogApp.iconUrl}
          onApply={(url) => updateApplication(iconDialogApp.id, 'iconUrl', url)}
          onClose={() => setIconDialogAppId(null)}
        />
      )}

      {/* Модалка правила логирования — нативный <dialog> (showModal):
          focus-trap, Esc, inert-фон и возврат фокуса даёт браузер
          (`.clinerules/06` §6a; техдолг №28 закрыт). */}
      {ruleModalOpen && (
        <dialog
          ref={ruleDialogRef}
          className="modal-dialog is-card p-6 w-full max-w-lg sm:max-w-xl"
          aria-labelledby={ruleDialogTitleId}
        >
          <h3 id={ruleDialogTitleId} className="text-lg font-semibold text-gray-800 mb-4">
            {editingRuleIndex !== null ? 'Редактирование правила логирования' : 'Новое правило логирования'}
          </h3>
          <div className="space-y-4">
            <InputField
              label="Наименование правила"
              value={ruleDraft.name}
              onChange={(v: string) => setRuleDraft({ ...ruleDraft, name: v })}
            />
            <Toggle
              checked={ruleDraft.active}
              onChange={(v: boolean) => setRuleDraft({ ...ruleDraft, active: v })}
              label="Активно"
            />
            <SelectField
              label="Уровень"
              value={String(ruleDraft.logLevel)}
              onChange={(v: string) => setRuleDraft({ ...ruleDraft, logLevel: parseInt(v) })}
              options={LOG_LEVELS.map(l => ({ value: String(l.value), label: l.label }))}
            />
            <InputField
              label="Фильтр (подстрока в сообщении)"
              value={ruleDraft.filter ?? ''}
              onChange={(v: string) => setRuleDraft({ ...ruleDraft, filter: v })}
              placeholder="Например: error, timeout"
            />
            <div>
              <label htmlFor="rule-package" className="block text-sm font-medium text-gray-700 mb-1">
                Приложение (packageId)
              </label>
              <div className="flex flex-col sm:flex-row gap-2">
                <select
                  id="rule-package"
                  value={appOptions.some(o => o.pkg === ruleDraft.packageId) ? ruleDraft.packageId : ''}
                  onChange={(e) => setRuleDraft({ ...ruleDraft, packageId: e.target.value || undefined })}
                  className="w-full sm:flex-1 min-w-0 rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface"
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
                  aria-label="packageId вручную"
                  value={ruleDraft.packageId ?? ''}
                  onChange={(e) => setRuleDraft({ ...ruleDraft, packageId: e.target.value || undefined })}
                  placeholder="com.hmdm.launcher"
                  autoComplete="off"
                  autoCorrect="off"
                  autoCapitalize="none"
                  spellCheck={false}
                  className={`w-full sm:w-56 min-w-0 rounded-lg shadow-sm sm:text-sm border px-4 py-2.5 ${
                    ruleDraft.packageId && !PACKAGE_ID_RE.test(ruleDraft.packageId)
                      ? 'border-red-400 focus:border-red-500 focus:ring-red-500'
                      : 'border-border-strong focus:border-indigo-500 focus:ring-indigo-500'
                  }`}
                />
              </div>
              {!applicationsLoading && appOptions.length === 0 && (
                <p className="text-xs text-amber-600 dark:text-amber-300 mt-1">Список приложений пуст. Введите packageId вручную.</p>
              )}
            </div>
          </div>
          <div className="flex justify-end space-x-3 mt-6">
            <button
              type="button"
              onClick={() => setRuleModalOpen(false)}
              className="px-4 py-2 border border-border-strong text-gray-700 rounded-lg hover:bg-gray-50"
            >
              Отмена
            </button>
            <button
              type="button"
              onClick={saveRule}
              className="px-4 py-2 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700"
            >
              Сохранить
            </button>
          </div>
        </dialog>
      )}

      {/* Подтверждение снятия приложений с устройств (ADR-023). Опасная операция: удаление
          приложений необратимо, поэтому по умолчанию фокус — на «Отмена». */}
      {removedAppsToConfirm && (
        <dialog
          ref={removalDialogRef}
          className="modal-dialog is-card p-6 w-full max-w-lg"
          aria-labelledby={removalDialogTitleId}
        >
          <h3 id={removalDialogTitleId} className="text-lg font-semibold text-gray-800">
            Удалить приложения с устройств?
          </h3>
          <p className="mt-2 text-sm text-gray-600">
            Эти приложения исчезли из списка — они будут убраны из конфигурации и{' '}
            <b>сняты с устройств</b>, которые её используют. Данные приложений будут потеряны.
          </p>
          <ul className="mt-3 max-h-48 space-y-1 overflow-auto text-sm text-gray-800">
            {removedAppsToConfirm.map((app) => (
              <li key={app.id} className="break-all">• {app.name}</li>
            ))}
          </ul>
          <div className="mt-6 flex justify-end gap-3">
            <button
              type="button"
              autoFocus
              onClick={() => setRemovedAppsToConfirm(null)}
              className="rounded-lg border border-border-strong px-4 py-2 text-gray-700 hover:bg-gray-50"
            >
              Отмена
            </button>
            <button
              type="button"
              onClick={() => {
                setRemovedAppsToConfirm(null);
                void saveConfiguration();
              }}
              className="rounded-lg bg-red-600 px-4 py-2 text-white hover:bg-red-700"
            >
              Удалить с устройств
            </button>
          </div>
        </dialog>
      )}
    </div>
  );
}