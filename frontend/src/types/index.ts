export interface Device {
  id: string
  deviceId: string
  name: string
  model: string
  manufacturer: string
  androidVersion: string
  apiLevel: number
  status: 'ACTIVE' | 'PENDING' | 'SUSPENDED' | 'RETIRED'
  lastSeen: string
  enrolledAt: string
  createdAt: string
  updatedAt: string
  properties?: Record<string, string>
  configurationId?: string;
  /** Группа устройства (null — без группы). Соответствует DeviceDTO.groupId (Java). */
  groupId?: string | null;
  /** Сырой JSON device.info (структура произвольная, разбирается безопасно). */
  info?: DeviceInfo | string | Record<string, unknown> | null;
  detailedInfo?: string | DetailedInfo[];
  locked?: boolean;
  lockMessage?: string | null;
  /**
   * Результат оценки соответствия политике (B1.1). `null`/undefined — политика
   * не применяется (нет конфигурации либо оценка выключена).
   */
  complianceStatus?: ComplianceStatus | null;
  /** Коды нарушений через запятую (например, `MIN_API_LEVEL,GPS_DISABLED`). */
  complianceViolations?: string | null;
  /** Время последней оценки соответствия (ISO-8601). */
  complianceCheckedAt?: string | null;
}

/** Статус соответствия устройства требованиям политики. */
export type ComplianceStatus = 'OK' | 'VIOLATION' | 'UNKNOWN';

/** Политика соответствия в конфигурации (B1.1); соответствует Java CompliancePolicyDto. */
export interface CompliancePolicy {
  enabled?: boolean;
  minApiLevel?: number | null;
  requireGps?: boolean;
  requireWifi?: boolean;
  forbidBluetooth?: boolean;
  forbidUsbStorage?: boolean;
  minBatteryLevel?: number | null;
  maxStaleHours?: number | null;
}

export type PushMessageType =
  | 'configUpdated'
  | 'runApp'
  | 'uninstallApp'
  | 'deleteFile'
  | 'deleteDir'
  | 'purgeDir'
  | 'permissiveMode'
  | 'runCommand'
  | 'reboot';

export interface PushHistoryItem {
  id: number;
  deviceId: string;
  pushType: PushMessageType | string;
  payload: string | null;
  status: 'PENDING' | 'SENT' | 'FAILED';
  errorMessage: string | null;
  createdAt: string;
  sentAt: string | null;
}

export interface AdminPushRequest {
  target: 'DEVICE' | 'CONFIGURATION' | 'GROUP' | 'ALL';
  deviceId?: string;
  configurationId?: string;
  groupId?: string;
  messageType: PushMessageType | string;
  payload?: string | null;
}

export type CommandType =
  | 'LOCK_DEVICE'
  | 'UNLOCK_DEVICE'
  | 'WIPE_DEVICE'
  | 'REBOOT'
  | 'RESET_PASSWORD'
  | 'INSTALL_APP'
  | 'UNINSTALL_APP'
  | 'UPDATE_APP'
  | 'UPDATE_CONFIGURATION'
  | 'GET_DEVICE_INFO'
  | 'CLEAR_APP_DATA'
  | 'ENABLE_KIOSK_MODE'
  | 'DISABLE_KIOSK_MODE'
  // Удалённая поддержка (B3.2). `REQUEST_SCREENSHOT` требует Android 11+ (API 30)
  // и запрещён, если в конфигурации `disableScreenshots = true`.
  // Для `LIST_FILES`/`PULL_FILE` сервер принимает `parameters.path` (путь на устройстве,
  // только из белого списка каталогов).
  | 'REQUEST_SCREENSHOT'
  | 'LIST_FILES'
  | 'PULL_FILE';

export interface Command {
  id: string
  type: CommandType
  status: 'PENDING' | 'SENT' | 'DELIVERED' | 'COMPLETED' | 'FAILED'
  /** Произвольные параметры команды (JSONB на сервере). */
  parameters?: Record<string, unknown>
  /** Произвольный результат выполнения (JSONB на сервере). */
  result?: Record<string, unknown>
  createdAt: string
  completedAt?: string
}

export interface DashboardStats {
  totalDevices: number
  activeDevices: number
  pendingDevices: number
  suspendedDevices: number
  retiredDevices: number
  recentCommands: number
  failedCommands: number
}

export interface ConfigurationApplicationInfo {
  id: string;
  name: string;
  pkg: string;
  remove: boolean;
  showIcon: boolean;
  sortOrder: number;
  keycode: number;
  bottom: boolean;
  longtap: boolean;
  action: 'install' | 'remove';
  /** null = auto-latest под arch устройства; иначе — pinned version id */
  applicationVersionId?: number | null;
}

/** Версия приложения (ApplicationVersion) */
export type ApplicationArchType =
  | 'universal'
  | 'arm64'
  | 'armeabi'
  | 'x86'
  | 'x86_64';

export interface ApplicationVersion {
  id: number;
  applicationId: string;
  version?: string;
  versionCode?: number;
  url: string;
  archType: ApplicationArchType;
  checksum?: string;
  fileSize?: number;
  deprecated: boolean;
  createdAt: string;
}

export interface Configuration {
  id: string;
  name: string;
  description?: string;
  password?: string;
  lockStatusBar?: boolean;
  disableLocation?: boolean;
  appPermissions?: string;
  pushOptions?: string;
  keepaliveTime?: number;
  bluetooth?: boolean | null;
  wifi?: boolean | null;
  mobileData?: boolean | null;
  gps?: boolean | null;
  usbStorage?: boolean;
  autoBrightness?: boolean;
  brightness?: number;
  manageTimeout?: boolean;
  timeout?: number;
  lockVolume?: boolean;
  manageVolume?: boolean;
  volume?: number;
  timeZone?: string;
  systemUpdateType?: number;
  systemUpdateFrom?: string;
  systemUpdateTo?: string;
  scheduleAppUpdate?: boolean;
  appUpdateFrom?: string;
  appUpdateTo?: string;
  passwordMode?: string;
  showWifi?: boolean;
  runDefaultLauncher?: boolean;
  disableScreenshots?: boolean;
  autostartForeground?: boolean;
  useDefaultDesign?: boolean;
  backgroundColor?: string;
  textColor?: string;
  backgroundImageUrl?: string;
  lockScreenImageUrl?: string;
  wallpaperChangeMode?: 'NONE' | 'HOME' | 'LOCK' | 'BOTH';
  iconSize?: string;
  desktopHeader?: string;
  orientation?: number;
  kioskMode?: boolean;
  /**
   * Пакет приложения, которое устройство запускает в режиме киоска (main_app).
   * Если не задан — режим киоска на устройстве не запустится
   * (клиент пишет в лог «Kiosk mode disabled: please setup the main app!»).
   */
  mainApp?: string;
  kioskHome?: boolean;
  kioskRecents?: boolean;
  kioskNotifications?: boolean;
  kioskSystemInfo?: boolean;
  kioskKeyguard?: boolean;
  kioskLockButtons?: boolean;
  kioskExit?: boolean;
  wifiSsid?: string;
  wifiPassword?: string;
  wifiSecurity?: string;
  qrCodeKey?: string;
  configureViaMobile?: boolean;
  restrictions?: string;
  newServerUrl?: string;
  applications?: ConfigurationApplicationInfo[];
  applicationSettings?: ConfigurationApplicationSetting[];
  files?: ConfigurationFileResponse[];
  createdAt?: string;
  updatedAt?: string;
  requestUpdates: string;
  title: string;
  detailedInfoEnabled?: boolean;
  detailedInfoIntervalMins?: number;
  detailedInfoRetentionDays?: number;
  /** Срок хранения удалённых логов (дни). 0 — не удалять автоматически (миграция V25). */
  logRetentionDays?: number;

  // ================= Compliance-политики (B1.1, миграция V26) =================
  // Оценка соответствия на существующих данных парка (API level, detailed info,
  // last_seen) — без изменения Android-клиента.

  /** Включена ли оценка соответствия для устройств этой конфигурации. */
  complianceEnabled?: boolean;
  /** Минимальный Android API level (ниже — нарушение). */
  complianceMinApiLevel?: number | null;
  /** Требовать включённый GPS. */
  complianceRequireGps?: boolean;
  /** Требовать включённый Wi-Fi. */
  complianceRequireWifi?: boolean;
  /** Запрещать включённый Bluetooth. */
  complianceForbidBluetooth?: boolean;
  /** Запрещать USB-накопители. */
  complianceForbidUsbStorage?: boolean;
  /** Минимальный заряд батареи (%). */
  complianceMinBatteryLevel?: number | null;
  /** Через сколько часов без связи считать устройство нарушителем. */
  complianceMaxStaleHours?: number | null;

  loggingRules?: LoggingRule[];
}

export interface ConfigurationApplicationRequest {
  applicationId: string;
  remove: boolean;
  showIcon: boolean;
  sortOrder: number;
  keycode: number;
  bottom: boolean;
  longtap: boolean;
  /** null = auto-latest; иначе — pinned version id */
  versionId?: number | null;
}

export interface ApplicationInfo {
  id: string;
  name: string;
  pkg: string;
}

/**
 * Настройка приложения (ConfigurationApplicationSetting).
 *
 * ВАЖНО: имена полей соответствуют Java DTO `ConfigurationApplicationSettingResponse`
 * (`settingName`/`settingType`/`settingValue`/`readOnly`) — см. `.clinerules/03-api-contracts.md` §5.
 * Клиент на устройстве читает настройку по ключу `<packageId>.<settingName>`
 * (например `kz.qurity.mdm.launcher.location_update_time`).
 */
export interface ConfigurationApplicationSetting {
  id?: number;
  packageId: string;
  settingName: string;
  settingType: number;
  settingValue: string;
  readOnly?: boolean;
  lastUpdate?: number;
}

/** Известные настройки приложения, распознаваемые клиентом. */
export const KNOWN_APP_SETTINGS: {
  name: string;
  label: string;
  hint: string;
  /** Значение по умолчанию (строка). */
  defaultValue: string;
}[] = [
  {
    name: 'location_update_time',
    label: 'Интервал геолокации (сек)',
    hint: 'Как часто учитывать точки при отправке. Без этой настройки сбор геолокации выключен.',
    defaultValue: '60',
  },
  {
    name: 'kiosk_restart_delay_ms',
    label: 'Задержка перезапуска киоска (мс)',
    hint: 'Пауза перед возвратом в киоск после выхода из основного приложения.',
    defaultValue: '1000',
  },
  {
    name: 'proxy',
    label: 'Прокси (host:port)',
    hint: 'HTTP-прокси для приложений. Значение «0» снимает ранее установленный прокси.',
    defaultValue: '',
  },
];

export interface ConfigurationFileResponse {
  id?: number;
  devicePath: string;
  filePath: string;
  externalUrl: string;
  remove: boolean;
  checksum?: string;
  lastUpdate?: number;
}

export interface ConfigurationAction {
  id: number;
  action: string;
  categories: string;
  packageId: string;
  activity: string;
  schemes: string;
  hosts: string;
  mimeTypes: string;
}

export interface ConfigurationRequest extends Omit<Configuration, 'id' | 'applications'> {
  applications?: ConfigurationApplicationRequest[];
}

export interface ConfigurationApplicationSettingRequest {
  packageId: string;
  settingName: string;
  settingType: number;
  settingValue: string;
  readOnly?: boolean;
  lastUpdate?: number;
}

export interface ConfigurationFileRequest {
  devicePath: string;
  filePath?: string;
  externalUrl?: string;
  remove?: boolean;
  checksum?: string;
  lastUpdate?: number;
}

export interface ConfigurationActionRequest {
  action: string;
  categories?: string;
  packageId?: string;
  activity?: string;
  schemes?: string;
  hosts?: string;
  mimeTypes?: string;
}

/** Файл, установленный на устройстве (соответствует RemoteFile в Java-клиенте). */
export interface RemoteFileInfo {
  path?: string;
  url?: string;
  checksum?: string;
  description?: string;
  lastUpdate?: number;
}

export interface DeviceInfoApplication {
  id?: number;
  name?: string;
  pkg?: string;
  version?: string;
  versionCode?: number;
}

export interface DeviceInfoLocation {
  lat?: number;
  lon?: number;
  ts?: number;
}

export interface DeviceInfo {
  model?: string;
  permissions?: number[];
  applications?: DeviceInfoApplication[];
  files?: RemoteFileInfo[];
  deviceId?: string;
  imei?: string;
  phone?: string;
  batteryLevel?: number;
  batteryCharging?: string;
  androidVersion?: string;
  mdmMode?: boolean;
  kioskMode?: boolean;
  location?: DeviceInfoLocation;
  launcherType?: string;
  launcherPackage?: string;
  defaultLauncher?: boolean;
  iccid?: string;
  imsi?: string;
  imei2?: string;
  phone2?: string;
  iccid2?: string;
  imsi2?: string;
  serial?: string;
  cpu?: string;
  custom1?: string;
  custom2?: string;
  custom3?: string;
  manufacturer?: string;
  apiLevel?: number | string;
}

// ==================== DetailedInfo (плагин deviceinfo) ====================

export interface DetailedInfoDevice {
  batteryLevel?: number | null;
  batteryCharging?: string | null;
  wifi?: boolean | null;
  gps?: boolean | null;
  ip?: string | null;
  keyguard?: boolean | null;
  ringVolume?: number | null;
  mobileData?: boolean | null;
  bluetooth?: boolean | null;
  usbStorage?: boolean | null;
  memoryTotal?: number | null;
  memoryAvailable?: number | null;
}

export interface DetailedInfoWifi {
  rssi?: number | null;
  ssid?: string | null;
  security?: string | null;
  state?: string | null;
  ip?: string | null;
  tx?: number | null;
  rx?: number | null;
}

export interface DetailedInfoGps {
  state?: string | null;
  provider?: string | null;
  lat?: number | null;
  lon?: number | null;
  alt?: number | null;
  speed?: number | null;
  course?: number | null;
}

export interface DetailedInfoMobile {
  rssi?: number | null;
  carrier?: string | null;
  number?: string | null;
  imsi?: string | null;
  data?: boolean | null;
  ip?: string | null;
  state?: string | null;
  simState?: string | null;
  tx?: number | null;
  rx?: number | null;
}

export interface DetailedInfo {
  id?: number;
  ts?: number;
  device?: DetailedInfoDevice;
  wifi?: DetailedInfoWifi;
  gps?: DetailedInfoGps;
  mobile?: DetailedInfoMobile;
  mobile2?: DetailedInfoMobile;
}

export interface LoggingRule {
  id?: number;
  name: string;
  active: boolean;
  logLevel: number;   // 5=VERBOSE, 4=DEBUG, 3=INFO, 2=WARN, 1=ERROR
  filter?: string;
  packageId?: string; // пусто = все приложения
}

export interface Group {
  id: string;
  name: string;
  description?: string;
  color?: string;
  deviceCount?: number;
  createdAt?: string;
  updatedAt?: string;
}

export interface GroupRequest {
  name: string;
  description?: string;
  color?: string;
}

export interface DeviceRequest {
  deviceId?: string;
  name?: string;
  model?: string;
  manufacturer?: string;
  groupId?: string | null;
  configurationId?: string | null;
  imei?: string;
  serial?: string;
  /** Соответствует DeviceRequest.phone (Java). */
  phone?: string;
}

export interface ImportResult {
  created: number;
  updated: number;
  skipped: number;
  errors: string[];
}

// ==================== Геолокация (device_locations) ====================

/** Точка геолокации устройства. Соответствует Java DeviceLocationDto. */
export interface DeviceLocation {
  id: number;
  deviceId: string;
  lat: number;
  lon: number;
  /** Время точки на устройстве (epoch millis). */
  ts: number;
  /** Время приёма на сервере (ISO-8601). */
  receivedAt: string;
}

/**
 * Границы периода трека (epoch millis) для `GET .../locations/track` (контракт D16).
 * Соответствует query-параметрам `from`/`to` (ISO-8601) бэкенда.
 */
export interface DeviceTrackRange {
  from: number;
  to: number;
}

/**
 * Выбор периода трека в UI.
 *
 * Пресет хранит только ширину окна (`hours`), а не абсолютные метки времени:
 * «последние 24 часа» вычисляются в `queryFn` React Query (вне рендера), поэтому
 * компоненты остаются чистыми (`react-hooks/purity`) и период не «замерзает»
 * в момент открытия страницы.
 */
export type TrackSelection =
  | { kind: 'preset'; hours: number }
  | { kind: 'custom'; from: number; to: number };

// ==================== Аудит (audit_log) ====================

/** Запись журнала аудита. Соответствует Java AuditLogDto. */
export interface AuditLogEntry {
  id: number;
  userId?: string | null;
  username?: string | null;
  action: string;
  entityType?: string | null;
  entityId?: string | null;
  details?: Record<string, unknown> | null;
  ipAddress?: string | null;
  createdAt: string;
}

export interface AuditLogFilter {
  username?: string;
  action?: string;
  entityType?: string;
  entityId?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

// ==================== Отчёты ====================

// ==================== Пользователи панели (admin/users) ====================

/** Роли панели (Java {@code ROLE_*}). */
export type PanelRole = 'ROLE_ADMIN' | 'ROLE_OPERATOR' | 'ROLE_VIEWER';

/**
 * Учётная запись панели. Соответствует Java UserDto.
 * Пароль/хеш пароля в контракте отсутствуют — сервер их не возвращает.
 */
export interface PanelUser {
  id: string;
  username: string;
  email: string;
  fullName?: string | null;
  enabled: boolean;
  roles: string[];
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface PanelUserCreateRequest {
  username: string;
  email: string;
  password: string;
  fullName?: string;
  enabled?: boolean;
  roles: string[];
}

/** Логин и пароль здесь отсутствуют — они меняются отдельными операциями. */
export interface PanelUserUpdateRequest {
  email?: string;
  fullName?: string;
  enabled?: boolean;
  roles?: string[];
}

export interface PasswordResetRequest {
  newPassword: string;
}

// ==================== Настройки панели (app_settings) ====================

/**
 * Настройки карты геолокации. Соответствует Java MapSettingsDto.
 *
 * Хранятся в БД и меняются в разделе «Настройки» (`GET`/`PUT /api/settings/map`),
 * поэтому смена источника тайлов применяется без пересборки frontend.
 */
export interface MapSettings {
  /** Шаблон URL растровых тайлов целиком (с `{z}`/`{x}`/`{y}`). */
  tilesUrl: string;
  /** Натуральный максимальный зум источника тайлов (1..22). */
  maxNativeZoom: number;
  /** Атрибуция источника (для OSM обязательна — лицензия ODbL). */
  attribution: string;
}

export type ReportKind = 'inventory' | 'commands' | 'logs-summary' | 'audit' | 'compliance';

// ==================== Геозоны и оповещения (B2) ====================

/** Вершина полигона геозоны. Соответствует Java GeofencePoint. */
export interface GeofencePoint {
  lat: number;
  lon: number;
}

/** Тип геозоны: круг (центр+радиус) или полигон (список вершин). */
export type GeofenceKind = 'CIRCLE' | 'POLYGON';

/**
 * Геозона. Соответствует Java GeofenceDto (набор полей запроса и ответа совпадает).
 *
 * `groupId`/`configurationId` задают область применения: пустые — зона действует
 * на весь парк.
 */
export interface Geofence {
  id?: string;
  name: string;
  description?: string | null;
  kind: GeofenceKind;
  /** CIRCLE: широта центра. */
  centerLat?: number | null;
  /** CIRCLE: долгота центра. */
  centerLon?: number | null;
  /** CIRCLE: радиус в метрах (10..100000). */
  radiusM?: number | null;
  /** POLYGON: вершины (не более 100). */
  points?: GeofencePoint[] | null;
  groupId?: string | null;
  configurationId?: string | null;
  enabled?: boolean;
  createdAt?: string | null;
  updatedAt?: string | null;
}

/** Тип оповещения. Соответствует Java `Alert.TYPE_*`. */
export type AlertType = 'GEOFENCE_ENTER' | 'GEOFENCE_EXIT';

/** Уровень важности оповещения. */
export type AlertSeverity = 'INFO' | 'WARNING' | 'CRITICAL';

/** Оповещение MDM. Соответствует Java AlertDto. */
export interface Alert {
  id: number;
  type: AlertType | string;
  severity: AlertSeverity | string;
  geofenceId?: string | null;
  /** Имя зоны на момент события (зона могла быть переименована). */
  geofenceName?: string | null;
  deviceId: string;
  message?: string | null;
  lat?: number | null;
  lon?: number | null;
  /** Время точки на устройстве (epoch millis). */
  ts?: number | null;
  acknowledged: boolean;
  acknowledgedAt?: string | null;
  acknowledgedBy?: string | null;
  createdAt: string;
}

/** Фильтр журнала оповещений (query-параметры `GET /api/alerts`). */
export interface AlertFilter {
  type?: string;
  severity?: string;
  deviceId?: string;
  geofenceId?: string;
  acknowledged?: boolean;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

/**
 * Настройки оповещений. Соответствует Java AlertSettingsDto.
 *
 * Адрес webhook и SMTP-доступы здесь отсутствуют: они задаются только переменными
 * окружения. `webhookConfigured`/`emailConfigured` — признаки того, что канал настроен
 * (сами значения секретов наружу не отдаются).
 */
export interface AlertSettings {
  geofenceEnabled: boolean;
  webhookEnabled: boolean;
  webhookConfigured?: boolean;
  emailEnabled: boolean;
  emailConfigured?: boolean;
  emailRecipients: string[];
  retentionDays: number;
}

// ==================== Удалённая поддержка (B3): артефакты ====================

/** Тип артефакта. Соответствует Java `DeviceArtifact.KIND_*`. */
export type ArtifactKind = 'SCREENSHOT' | 'PULLED_FILE';

/**
 * Статус артефакта.
 * `PENDING` — запрос отправлен, содержимое ещё не получено (устройство молчит);
 * `READY` — получено и проверено (SHA-256 совпал); `FAILED` — устройство сообщило об ошибке.
 */
export type ArtifactStatus = 'PENDING' | 'READY' | 'FAILED';

/**
 * Артефакт удалённой поддержки. Соответствует Java DeviceArtifactDto.
 *
 * `downloadUrl` — внутренний путь панели (`/api/artifacts/{id}/content`), а не путь на
 * диске: раскладка хранилища сервера наружу не отдаётся. Поле `null`, пока файла нет.
 */
export interface DeviceArtifact {
  id: number;
  deviceId: string;
  kind: ArtifactKind | string;
  status: ArtifactStatus | string;
  originalName?: string | null;
  mime?: string | null;
  sizeBytes?: number | null;
  /** SHA-256 содержимого — позволяет сверить файл с оригиналом. */
  sha256?: string | null;
  createdBy?: string | null;
  errorMessage?: string | null;
  downloadable?: boolean;
  downloadUrl?: string | null;
  createdAt?: string | null;
  uploadedAt?: string | null;
}

/** Запись каталога устройства. Соответствует Java FileEntryDto. */
export interface DeviceFileEntry {
  name?: string | null;
  /** Полный путь НА УСТРОЙСТВЕ (используется в команде PULL_FILE). */
  path?: string | null;
  directory?: boolean | null;
  size?: number | null;
  /** Время изменения на устройстве (epoch millis). */
  lastModified?: number | null;
  readable?: boolean | null;
}

/** Снимок каталога устройства. Соответствует Java DeviceFileListingDto. */
export interface DeviceFileListing {
  id: number;
  deviceId: string;
  path?: string | null;
  entries: DeviceFileEntry[];
  /** Список обрезан по лимиту — UI обязан это показать. */
  truncated: boolean;
  createdAt?: string | null;
}

/** Настройки артефактов. Соответствует Java ArtifactSettingsDto. */
export interface ArtifactSettings {
  /** Срок хранения, дни. `0` — не удалять автоматически. */
  retentionDays: number;
  /** Максимальный размер одного артефакта, МБ (1..200). */
  maxFileMb: number;
}


