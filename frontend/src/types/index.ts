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
   * Привязка устройства к ICCID (V55, per-device SIM-блокировка): полный ICCID или префикс
   * (совпадение по «равно или начинается с»), несколько значений через запятую. `null`/пусто —
   * привязки нет. При несовпадении с текущей SIM устройство блокирует экран.
   */
  boundIccid?: string | null;

  // ================= Режим «Потеряно» (анти-кража, V66) =================
  /** Включён ли режим «Потеряно» (per-device): блокировка + контакты возврата + слежение. */
  lostMode?: boolean;
  /** Сообщение на экране потери (показывается пользователю устройства). */
  lostMessage?: string | null;
  /** Телефон для возврата устройства. */
  lostContactPhone?: string | null;
  /** E-mail для возврата устройства. */
  lostContactEmail?: string | null;
  /** Когда режим включён (ISO-8601, без зоны); `null` — не активен. */
  lostActivatedAt?: string | null;
  /** Логин администратора, включившего режим. */
  lostActivatedBy?: string | null;
  /**
   * Результат оценки соответствия политике (B1.1). `null`/undefined — политика
   * не применяется (нет конфигурации либо оценка выключена).
   */
  complianceStatus?: ComplianceStatus | null;
  /** Коды нарушений через запятую (например, `MIN_API_LEVEL,GPS_DISABLED`). */
  complianceViolations?: string | null;
  /** Время последней оценки соответствия (ISO-8601). */
  complianceCheckedAt?: string | null;

  // ================= Состояние безопасности (G9) =================
  /** Статус шифрования хранилища из отчёта устройства (ENCRYPTED/UNENCRYPTED/UNKNOWN). */
  securityEncryptionStatus?: string | null;
  /** Активен ли always-on VPN на устройстве. */
  securityVpnActive?: boolean | null;
  /** Сколько CA-сертификатов установлено на устройстве. */
  securityCaCount?: number | null;
  /** Когда получен последний отчёт о безопасности (ISO-8601). */
  securityReportedAt?: string | null;
  /**
   * Обнаружен ли root / отладочная сборка ОС (отчёт G9, миграция V45).
   * `null` — отчёта с этим полем не было (старый APK клиента).
   */
  securityRooted?: boolean | null;
  /**
   * Включён ли второй фактор (TOTP) на устройстве (`true`/`false`).
   * `null` — устройство это поле не сообщало (старый APK): показываем «нет данных»,
   * а не «выключено». Это состояние **на устройстве**, а не настройка конфигурации.
   */
  securityTotpEnabled?: boolean | null;
  /**
   * Состояние accessibility-сервиса MDM, сообщённое устройством (P3, V50).
   * `null` — не сообщено (старый APK): показываем «нет данных», а не «выключено».
   */
  securityAccessibilityEnabled?: boolean | null;
  /**
   * Может ли устройство включить accessibility-сервис само (`WRITE_SECURE_SETTINGS`).
   * `false` — включить нельзя: мониторинг остаётся слепым, нужен доступ к устройству.
   */
  securityAccessibilityCanEnable?: boolean | null;
}

/**
 * Производный пароль администратора клиента (контракт D20).
 * Соответствует Java `DeviceAdminPasswordDto` слово-в-слово.
 *
 * Значение не является секретом (выводится из серийного номера, который панель и так показывает),
 * но это доступ к админ-панели устройства: запрос выполняется только по явному действию
 * администратора и фиксируется в аудите.
 */
export interface DeviceAdminPassword {
  /** Номер устройства (`devices.device_id`). */
  deviceId: string;
  /** От чего посчитано значение: серийный номер, IMEI или идентификатор устройства. */
  identitySource: 'SERIAL' | 'IMEI' | 'DEVICE_ID' | 'NONE';
  /** Значение identity, использованное для расчёта (`null`, если источника нет). */
  identity?: string | null;
  /** Производный пароль — 6 цифр (`null`, если источника нет). */
  derivedPassword?: string | null;
  /** Задан ли онлайн-пароль в конфигурации устройства (тогда производный не действует). */
  onlinePasswordSet: boolean;
  /** Какой пароль действует фактически: `ONLINE` | `DERIVED` | `NONE`. */
  effectiveSource: 'ONLINE' | 'DERIVED' | 'NONE';
  /** Оговорки для UI (локальный пароль на устройстве серверу не виден; identity не от serial). */
  warning?: string | null;
}

/** Статус соответствия устройства требованиям политики. */
export type ComplianceStatus = 'OK' | 'VIOLATION' | 'UNKNOWN';

// ================= CA-сертификаты (G9) =================

/**
 * Публичный CA-сертификат (G9). Содержимое PEM панели не отдаётся —
 * только метаданные для управления. Соответствует Java CertificateDto.
 */
export interface ManagedCertificate {
  id: number;
  name: string;
  subject?: string | null;
  issuer?: string | null;
  serial?: string | null;
  notBefore?: string | null;
  notAfter?: string | null;
  /** SHA-256 содержимого PEM (hex). */
  sha256: string;
  /** Истёк ли срок действия (вычислено на сервере). */
  expired?: boolean;
  createdBy?: string | null;
  createdAt?: string | null;
  /** Сколько конфигураций используют сертификат. */
  usedByConfigurations?: number;
}

/** Тело запроса на загрузку сертификата (G9). */
export interface CertificateUploadRequest {
  name?: string;
  /** PEM-содержимое (публичный сертификат). */
  pem: string;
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

// ==================== Сообщения администратора (Этап 1) ====================
//
// Сервер создаёт по одной команде `SHOW_MESSAGE` на устройство (durable-очередь): сообщение
// доезжает и онлайн (MQTT), и офлайн-устройству (опрос раз в 15 минут). Статус доставки виден
// в карточке устройства: SENT — «забрал опрос», DELIVERED — «показано», COMPLETED — «Ознакомлен».

/** Кому адресована рассылка. `GROUP` — узел **и всё его поддерево**. */
export type MessageTarget = 'DEVICE' | 'GROUP' | 'CONFIGURATION' | 'ALL';

/** Важность сообщения: влияет на оформление диалога на устройстве. */
export type MessageSeverity = 'INFO' | 'WARNING' | 'CRITICAL';

/** Запрос рассылки (`POST /api/messages`). */
export interface MessageSendRequest {
  target: MessageTarget;
  deviceId?: string;
  groupId?: string;
  configurationId?: string;
  /** Заголовок (необязательно) — короткая строка над текстом. */
  title?: string;
  /** Текст сообщения; показывается как обычный текст (разметка не поддерживается). */
  text: string;
  severity?: MessageSeverity;
  /** Требовать подтверждение «Ознакомлен» (по умолчанию — нет). */
  requireAck?: boolean;
  /** Срок актуальности в минутах (5..10080; по умолчанию сутки). */
  ttlMinutes?: number;
  /** Для `target=ALL`: включать приостановленные/выведенные устройства (по умолчанию только ACTIVE). */
  includeInactive?: boolean;
}

/** Предпросмотр получателей (`GET /api/messages/recipients`). */
export interface MessageRecipients {
  count: number;
  limit: number;
  /** Получателей больше потолка — рассылка покроет только часть парка. */
  truncated: boolean;
  /** Первые номера устройств — «видно, кому уйдёт». */
  sample: string[];
}

/** Ответ на отправку (`POST /api/messages`). */
export interface MessageSendResponse {
  messageId: string;
  recipients: number;
  truncated: boolean;
}

/**
 * Статистика доставки рассылки (Этап 2). Числа означают ровно то, что означают:
 * `pending` — ещё не показано, `delivered` — диалог был показан, `read` — «Ознакомлен»,
 * `failed` — сбой/просрочено/отменено.
 */
export interface MessageStats {
  recipients: number;
  pending: number;
  delivered: number;
  read: number;
  failed: number;
}

/** Рассылка в истории панели (`GET /api/messages`). */
export interface MessageBroadcast {
  id: string;
  createdBy: string | null;
  title: string | null;
  body: string | null;
  severity: MessageSeverity;
  requireAck: boolean;
  target: MessageTarget;
  targetId: string | null;
  recipients: number;
  truncated: boolean;
  cancelled: boolean;
  createdAt: string;
  expiresAt: string | null;
  stats: MessageStats;
}

/** Строка детализации: как отреагировало конкретное устройство (`GET /api/messages/{id}/deliveries`). */
export interface MessageDelivery {
  deviceId: string;
  status: 'PENDING' | 'SENT' | 'DELIVERED' | 'COMPLETED' | 'FAILED' | 'EXPIRED';
  sentAt: string | null;
  completedAt: string | null;
  errorMessage: string | null;
}

export interface LostMode {
  deviceId: string
  enabled: boolean
  message?: string | null
  contactPhone?: string | null
  contactEmail?: string | null
  /** Когда режим включён (ISO-8601, без зоны); `null` — не активен. */
  activatedAt?: string | null
  /** Логин администратора, включившего режим. */
  activatedBy?: string | null
}

export interface LostModeRequest {
  message?: string | null
  contactPhone?: string | null
  contactEmail?: string | null
  /** Срок действия в часах (1..720); не задан — 7 суток. */
  ttlHours?: number | null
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
  | 'PULL_FILE'
  // Сообщение администратора (Этап 1): показывается пользователю на устройстве и подтверждается
  // показом (DELIVERED) и «Ознакомлен» (COMPLETED).
  | 'SHOW_MESSAGE'
  // Режим «Потеряно» (анти-кража, V66): сирена для поиска устройства рядом.
  // `WIPE_DEVICE`/`RESET_PASSWORD` переиспользуются для стирания/сброса пароля.
  | 'PLAY_SIREN'
  | 'STOP_SIREN';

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

/**
 * Состояние MQTT-канала публикации (F2). Соответствует Java `MqttStatusDto`.
 *
 * `healthy === false` означает, что сервер не может доставить push: команды уходят только
 * 15-минутным опросом, а удалённое управление не стартует (сессия не доживает до опроса).
 */
export interface MqttStatus {
  healthy: boolean
  lastSuccessAt?: string | null
  lastFailureAt?: string | null
  /** Причина последнего сбоя (тип исключения + сообщение); секретов не содержит. */
  lastError?: string | null
  consecutiveFailures: number
}

/** Диапазон аналитики таймсерий (G13). */
export type TimeseriesRange = '24h' | '7d' | '30d' | '90d'

/** Размер бакета ряда. */
export type TimeseriesInterval = 'HOUR' | 'DAY'

/** Одна точка ряда: агрегаты за бакет (локальное «стенное» время сервера). */
export interface TimeseriesPoint {
  /** Начало бакета, ISO-8601 без зоны: `2026-11-23T14:00:00`. */
  bucket: string
  logs: number
  commands: number
  failedCommands: number
  enrollments: number
}

/** Итоги за диапазон. */
export interface TimeseriesTotals {
  logs: number
  commands: number
  failedCommands: number
  enrollments: number
}

/** Ответ `GET /api/stats/timeseries`. */
export interface TimeseriesResponse {
  range: TimeseriesRange
  interval: TimeseriesInterval
  from: string
  to: string
  points: TimeseriesPoint[]
  totals: TimeseriesTotals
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
  /**
   * Запуск после установки (per-config, миграция V51).
   *
   * `null`/отсутствие = «не задано» — устройство берёт значение каталога приложений
   * (`Application.runAfterInstall`). Приоритет значений — `adr-020-app-shortcut-per-config.md`.
   */
  runAfterInstall?: boolean | null;
  /** Запуск при загрузке (per-config, V51). `null` = «не задано» — значение каталога. */
  runAtBoot?: boolean | null;
  /** Своё название ярлыка (per-config, V51). `null`/пусто — системное название приложения. */
  iconText?: string | null;
  /** Своя картинка ярлыка (per-config, V51, только http/https). `null`/пусто — системная иконка. */
  iconUrl?: string | null;
  /**
   * Скрыть приложение на устройстве под Device Owner (`setApplicationHidden`, миграция V57).
   *
   * Единственный способ убрать из киоска системные приложения (Samsung Daily и др.) — их нельзя
   * удалить. Клиент применяет обратимо; критичные пакеты (лаунчер, SystemUI, клавиатура) не скрыть.
   */
  hidden?: boolean | null;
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

/**
 * Пакеты приложений (Application Bundles) — именованные наборы приложений каталога,
 * применяемые к конфигурациям одним действием.
 *
 * <p>Зеркало Java DTO `com.qmdm.dto.bundle.**` слово в слово (`03-api-contracts.md` §5).
 */
export type ApplyBundleStrategy = 'ADD' | 'REPLACE';

export interface AppBundleItem {
  applicationId: string;
  packageName: string;
  appName: string;
  versionId?: number | null;
  versionLabel?: string | null;
  remove: boolean;
  showIcon: boolean;
  sortOrder: number;
  keycode: number;
  bottom: boolean;
  longtap: boolean;
  hidden: boolean;
  iconText?: string | null;
  iconUrl?: string | null;
}

export interface AppBundle {
  id: string;
  name: string;
  description?: string | null;
  createdBy?: string | null;
  createdAt: string;
  updatedAt: string;
  itemCount: number;
  items: AppBundleItem[];
}

export interface AppBundleItemRequest {
  applicationId: string;
  versionId?: number | null;
  remove?: boolean;
  showIcon?: boolean;
  sortOrder?: number;
  keycode?: number;
  bottom?: boolean;
  longtap?: boolean;
  hidden?: boolean;
  iconText?: string | null;
  iconUrl?: string | null;
}

export interface AppBundleRequest {
  name: string;
  description?: string | null;
  items: AppBundleItemRequest[];
}

export interface ApplyBundleRequest {
  configurationIds: string[];
  strategy: ApplyBundleStrategy;
}

export interface ApplyBundleResult {
  bundleId: string;
  bundleName: string;
  strategy: ApplyBundleStrategy;
  configurations: number;
  added: number;
  removed: number;
  skipped: number;
  configurationNames: string[];
}

export interface AppBundleFromConfigurationRequest {
  name: string;
  description?: string | null;
}

/**
 * Запрос клонирования конфигурации (`POST /api/configurations/{id}/duplicate`).
 *
 * Настройки, политики, приложения и пакеты переносятся на сервере (deep-copy). Привязанные
 * устройства НЕ переносятся. Поле `name` необязательно: если пусто — сервер формирует
 * «&lt;имя источника&gt; (копия)».
 */
export interface DuplicateConfigurationRequest {
  name?: string | null;
}



/**
 * «Разрешения для других приложений» — словарь панели (контур `/api/**`).
 *
 * Backend переводит его в словарь Android-клиента (`/rest/**`: `asklocation`/`denylocation`/
 * `askall`, «выдать всё» — отсутствие значения) при сборке `ServerConfig`
 * (`com.qmdm.util.AppPermissionStrategy`). См. `.clinerules/03-api-contracts.md` §4.3.
 */
export type AppPermissionStrategy = 'auto_all' | 'auto_ask_location' | 'auto_deny_location' | 'ask_user';

export interface Configuration {
  id: string;
  name: string;
  description?: string;
  /** Название организации (V62): Device Owner применяет через `setOrganizationName`. */
  organizationName?: string;
  password?: string;
  lockStatusBar?: boolean;
  disableLocation?: boolean;
  appPermissions?: string;
  pushOptions?: string;
  keepaliveTime?: number;
  bluetooth?: boolean | null;
  /** Bluetooth allowlist (V43): строки "<метка>|<MAC>" (одна на строку); нормализуется сервером. */
  bluetoothAllowedDevices?: string | null;
  /** Bluetooth allowlist (V43): TRUE — сопряжение только с разрешёнными устройствами. */
  bluetoothEnforceAllowlist?: boolean | null;
  wifi?: boolean | null;
  mobileData?: boolean | null;
  gps?: boolean | null;
  /**
   * «Блокировка USB диска» (V42) — производное поле: сервер выводит его из `restrictions`
   * (любое из `no_usb_file_transfer` / `no_physical_media`). Отдельного тумблера в панели нет;
   * в ответе приходит для обратной совместимости и compliance.
   */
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
   * Запрет запуска приложений вне списка конфигурации (V40). Устройство возвращает
   * пользователя на лаунчер, если открыто приложение, которого нет в `applications`.
   * Работает вне режима киоска; по умолчанию выключено.
   */
  blockUnlistedApps?: boolean;
  /** Отключение скрытых приложений (V59): true — приложения с отметкой «скрыть» приостанавливаются. */
  suspendHiddenApps?: boolean;
  /**
   * Удаление приложений вне списка конфигурации (V65): true — удалять приложения, которых нет в
   * `applications` (при смене конфигурации и при ручной установке сторонних приложений).
   * По умолчанию выключено.
   */
  uninstallUnlistedApps?: boolean;
  // V46: панель может только СНЯТЬ второй фактор (TOTP) админ-доступа — включить его нельзя.
  adminTotpAllowed?: boolean;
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
  /**
   * Держать экран включённым, пока устройство подключено к питанию
   * (`Settings.Global.STAY_ON_WHILE_PLUGGED_IN`). Применяется клиентом под Device Owner.
   */
  kioskScreenOn?: boolean;
  kioskExit?: boolean;
  wifiSsid?: string;
  wifiPassword?: string;
  wifiSecurity?: string;
  /** Передача данных в роуминге (V61): применяется клиентом через Device Owner. */
  allowDataRoaming?: boolean | null;
  /** Гасить Wi-Fi, когда активны APN и роуминг (V61) — производное значение `wifi` считает сервер. */
  turnOffWifiWithApn?: boolean | null;
  qrCodeKey?: string;
  restrictions?: string;
  /** Ограничения экрана блокировки (V60): CSV имён каталога KeyguardFeatureCatalog. */
  keyguardDisabledFeatures?: string;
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

  // ================= Политики безопасности (G9, миграция V32) =================
  // Секретов в контракте нет: приватные ключи и профиль VPN панель не передаёт.

  /** Требовать шифрование хранилища. */
  requireEncryption?: boolean;
  /** Минимальная длина пароля/PIN. */
  passwordMinLength?: number | null;
  /** Срок действия пароля в днях. */
  passwordExpirationDays?: number | null;
  /** Тайм-аут блокировки экрана в секундах. */
  keyguardTimeoutSecs?: number | null;
  /** Включён ли always-on VPN. */
  vpnEnabled?: boolean;
  /** PackageId VPN-приложения. */
  vpnPackage?: string;
  /** Всегда держать VPN включённым. */
  vpnAlwaysOn?: boolean;
  /** VPN lockdown (опасно — риск потери связи с устройством). */
  vpnLockdown?: boolean;
  /** Привязанные CA-сертификаты (метаданные; PEM устройству отдаёт контур /rest). */
  certificates?: ManagedCertificate[];
  /** Привязка CA-сертификатов при сохранении (по id реестра). */
  certificateIds?: number[];

  // ================= Настройка APN (миграция V39) =================

  /**
   * Применять APN из `apnSettings` как override APN на устройстве (Device Owner, API 28+).
   * Опасная политика: неверная точка доступа может оборвать мобильную связь — в UI
   * требуется явное подтверждение (аналог VPN-lockdown).
   */
  apnOverrideEnabled?: boolean;
  /** Точки доступа конфигурации (полная замена при сохранении). */
  apnSettings?: ConfigurationApn[];

  loggingRules?: LoggingRule[];
}

export interface ConfigurationApplicationRequest {
  applicationId: string;
  /**
   * В новой панели не отправляется: приложение в списке = «устанавливать», а удаление из списка
   * снимает его с устройств командой `UNINSTALL_APP` (ADR-023). Поле сохранено для совместимости;
   * сервер трактует `null`/отсутствие как `false`.
   */
  remove?: boolean;
  showIcon: boolean;
  sortOrder: number;
  keycode: number;
  bottom: boolean;
  longtap: boolean;
  /** Скрыть приложение на устройстве под Device Owner (`setApplicationHidden`, V57). */
  hidden?: boolean;
  /** null = auto-latest; иначе — pinned version id */
  versionId?: number | null;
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

/**
 * Точка доступа (APN) конфигурации — миграция V39.
 * Поля соответствуют Java DTO `ConfigurationApnRequest` / `ConfigurationApnResponse`
 * слово в слово. На устройстве применяется как override APN (Device Owner, API 28+).
 */
export interface ConfigurationApn {
  id?: number;
  /** Отображаемое имя точки доступа. */
  entryName?: string;
  /** Точка доступа (APN). */
  apn?: string;
  /** Код страны оператора (2–3 цифры). */
  mcc?: string;
  /** Код сети оператора (2–3 цифры). */
  mnc?: string;
  /** Тип авторизации: 0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP. */
  authType?: number;
  /** Имя пользователя APN. */
  user?: string;
  /** Пароль APN — учётные данные: в логи не попадает. */
  password?: string;
  proxyHost?: string;
  proxyPort?: number | null;
  mmsc?: string;
  mmsProxyHost?: string;
  mmsProxyPort?: number | null;
  /** Битовая маска TelephonyManager.TYPE_* (1 = default). */
  apnTypes?: number;
  /** 0 IP, 1 IPV6, 2 IPV4V6. */
  protocol?: number;
  /** Протокол в роуминге: 0 IP, 1 IPV6, 2 IPV4V6. */
  roamingProtocol?: number;
  /** Битовая маска NETWORK_TYPE_* (null — без ограничения). */
  networkTypeBitmask?: number | null;
  /** Признак «носитель включён». */
  carrierEnabled?: boolean;
  /** MTU для IPv4 (только API 33+ (Android 13)). */
  mtuV4?: number | null;
  /** MTU для IPv6 (только API 33+ (Android 13)). */
  mtuV6?: number | null;
  lastUpdate?: number;
}

export interface ConfigurationRequest extends Omit<Configuration, 'id' | 'applications'> {
  applications?: ConfigurationApplicationRequest[];
}

/**
 * Запрос «применить значение, сообщённое устройством, в конфигурацию» (D17, техдолг №45.2).
 * Значения в запросе нет: источник — снимок `devices.info` на сервере.
 */
export interface ApplyReportedSettingRequest {
  packageId: string;
  name: string;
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

export interface DeviceInfoApplicationSetting {
  packageId?: string;
  name?: string;
  value?: string;
  lastUpdate?: number;
}

/**
 * Запись истории изменений «Настроек приложений» (техдолг №45.3).
 * Соответствует Java `deviceinfo.AppSettingHistoryDto`. Append-only журнал:
 * строка появляется только при изменении/появлении/исчезновении значения на устройстве.
 */
export interface AppSettingHistoryEntry {
  id: number;
  /** Номер устройства (`devices.device_id`). */
  deviceId: string;
  packageId: string;
  name: string;
  /** Значение; `null` при `changeType = 'REMOVED'`. */
  value?: string | null;
  changeType: 'FIRST_SEEN' | 'CHANGED' | 'REMOVED';
  /** `lastUpdate` с устройства (мс); может быть `0`. */
  reportedAt?: number | null;
  /** «Стенное» время сервера (ISO-8601 без зоны). */
  detectedAt: string;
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
  /**
   * Провенанс сборки клиента: короткий git-commit, встроенный в APK (`BuildConfig.GIT_COMMIT`).
   * Позволяет сопоставить устройство с исходниками релиза без физического доступа.
   */
  gitCommit?: string;
  custom1?: string;
  custom2?: string;
  custom3?: string;
  manufacturer?: string;
  apiLevel?: number | string;
  /** Фактические значения «Настроек приложений» на устройстве (обратная запись, техдолг №45). */
  applicationSettings?: DeviceInfoApplicationSetting[];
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
  /** Родитель в дереве; `null`/undefined — корень (компания верхнего уровня). */
  parentId?: string | null;
  /** Имя родителя — для подписи и подтверждений, без дополнительных запросов. */
  parentName?: string | null;
  /** Путь от корня: `["My Company", "Sales Devices"]` — хлебные крошки и метка в селекте. */
  path?: string[];
  /** Конфигурация по умолчанию для устройств, разворачиваемых в этот узел. */
  defaultConfigurationId?: string | null;
  /** Имя конфигурации по умолчанию (если задана). */
  defaultConfigurationName?: string | null;
  /** Устройств непосредственно в узле. */
  deviceCount?: number;
  /** Устройств в узле и всех подгруппах (включая сам узел). */
  subtreeDeviceCount?: number;
  /** Прямые дети узла (для быстрого рендера дерева). */
  children?: GroupChild[];
  createdAt?: string;
  updatedAt?: string;
}

/** Короткая ссылка на узел дерева групп — зеркало Java `GroupChildDTO`. */
export interface GroupChild {
  id: string;
  name: string;
}

export interface GroupRequest {
  name: string;
  description?: string;
  color?: string;
  /** Родитель в дереве; `null`/пусто — корень. */
  parentId?: string | null;
  /** Имя родителя — используется экспортом/импортом (связь по имени на другой базе). */
  parentName?: string | null;
  /** Конфигурация по умолчанию для устройств узла. */
  defaultConfigurationId?: string | null;
}

/**
 * Ответ генерации provisioning-QR для группы (`GET /api/groups/{id}/qr-payload`).
 *
 * Зеркало Java-DTO `com.qmdm.dto.QrPayloadDto` (поле-в-поле). Секретов нет:
 * `payload` — provisioning-JSON с адресом сервера, путём группы и URL APK DPC.
 */
export interface GroupQrPayload {
  /** JSON-строка provisioning-настроек (`android.app.extra.PROVISIONING_*`). */
  payload: string;
  /** Тип цели: `GROUP`. */
  target: string;
  groupId: string;
  groupName: string;
  /** Путь от корня через «/» — именно это значение уходит устройству. */
  groupPath: string;
  /** Конфигурация, которая будет назначена (если резолвится). */
  configurationId?: string | null;
  configurationName?: string | null;
  serverUrl: string;
  /** Фактический URL APK DPC, попавший в QR (download location). */
  downloadLocation?: string | null;
  /** Фактический signature checksum, попавший в QR (если определён). */
  signatureChecksum?: string | null;
  /** Wi-Fi SSID, попавший в QR (вручную или из конфигурации); `null` — Wi-Fi не задан. */
  wifiSsid?: string | null;
  /** Тип защиты Wi-Fi в QR: `WPA` / `WEP` / `EAP` / `NONE`. */
  wifiSecurity?: string | null;
  /**
   * Как устройство выбирает свой ID в групповом QR (`serial`/`imei`); `null` — ID задан явно
   * (QR конкретного устройства).
   */
  deviceIdUse?: string | null;
  /** Ключи дополнительных записей, которые попали в `ADMIN_EXTRAS_BUNDLE`. */
  extraKeys?: string[] | null;
  /** Ключи, которые отброшены (зарезервированы генератором или превышают лимит). */
  ignoredExtraKeys?: string[] | null;
  /** Имена точек доступа (APN), попавших в QR (пароль не возвращается сервером). */
  apnNames?: string[] | null;
  /** Откуда взят APN: `MANUAL` | `CONFIG` | `NONE`. */
  apnSource?: string | null;
  /** Передано ли в QR разрешение данных в роуминге (при bootstrap до первой синхронизации). */
  allowDataRoaming?: boolean | null;
}

/**
 * APN, задаваемый в «генераторе QR-кода» вручную (уходит устройству в QR, `kz.qurity.mdm.APN`),
 * чтобы мобильные данные поднялись до первой синхронизации.
 */
export interface GroupQrApn {
  /** Имя точки доступа (обязательно). */
  entryName: string;
  /** Имя точки доступа у оператора (обязательно). */
  apn: string;
  user?: string | null;
  /** Пароль — учётные данные: в ответе сервера не возвращается. */
  password?: string | null;
  mcc?: string | null;
  mnc?: string | null;
  /** 0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP. */
  authType?: number | null;
  /** Маска типов APN (1 = default). */
  apnTypes?: number | null;
  protocol?: number | null;
  roamingProtocol?: number | null;
}

/**
 * Параметры «генератора QR-кода» (`POST /api/groups/{id}/qr-payload`).
 * Пустое значение = «как настроено» (APK/checksum из каталога и настроек сервера).
 */
export interface GroupQrRequest {
  /** Конфигурация (id) — переопределение; пусто → узел по умолчанию. */
  configurationId?: string | null;
  /** URL APK DPC (download location); должен начинаться с http(s). */
  downloadLocation?: string | null;
  /** Signature checksum (base64url); пусто → из каталога/настроек. */
  signatureChecksum?: string | null;
  /** Wi-Fi SSID для развёртывания; пусто → Wi-Fi из выбранной конфигурации. */
  wifiSsid?: string | null;
  /** Пароль Wi-Fi (не передаётся при `wifiSecurity = 'NONE'`). */
  wifiPassword?: string | null;
  /** Тип защиты Wi-Fi: `WPA` (WPA/WPA2/WPA3-PSK), `WEP`, `EAP`, `NONE`. */
  wifiSecurity?: string | null;
  /**
   * Чем устройство считает свой ID при развёртывании групповым QR: `serial` (по умолчанию) или
   * `imei`. Без этого клиент спрашивает ID у человека (сборка `DEVICE_ID_CHOICE="user"`).
   */
  deviceIdUse?: string | null;
  /** Дополнительные записи `PROVISIONING_ADMIN_EXTRAS_BUNDLE` (зарезервированные ключи игнорируются). */
  extraBundle?: Record<string, string> | null;
  /** APN для применения сразу при развёртывании; пусто → взять APN выбранной конфигурации. */
  apn?: GroupQrApn | null;
  /**
   * Передать в QR разрешение данных в роуминге (`kz.qurity.mdm.DATA_ROAMING`): `true` — включить,
   * `null`/пусто — взять из выбранной конфигурации. Нужно, когда APN оператора работает только в роуминге.
   */
  allowDataRoaming?: boolean | null;
}

/**
 * Результат подсчёта signature checksum по загруженному APK
 * (`POST /api/qr/apk-signature`). Файл не сохраняется — «предзагрузка для подсчёта».
 */
export interface ApkSignatureResult {
  signatureChecksum: string;
  packageName?: string | null;
  appName?: string | null;
  versionName?: string | null;
  sizeBytes?: number | null;
  bundle: boolean;
}

export interface DeviceRequest {
  deviceId?: string;
  name?: string;
  model?: string;
  manufacturer?: string;
  groupId?: string | null;
  configurationId?: string | null;
  /** Человекочитаемое имя группы — сервер резолвит его в `groupId` (`__none__` снимает привязку). */
  groupName?: string;
  /** Человекочитаемое имя конфигурации — сервер резолвит его в `configurationId`. */
  configurationName?: string;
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
  /**
   * Радиус неточности фикса, метры (`null` — неизвестен: старое устройство или
   * провайдер не сообщил). Используется для круга точности и подписи «± м».
   */
  accuracy?: number | null;
  /** Скорость по данным провайдера, м/с (`null` — неизвестна). */
  speed?: number | null;
  /** Курс, градусы 0..360 (`null` — неизвестен). */
  bearing?: number | null;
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

// ==================== Привязка трека к дорогам (map matching) ====================

/**
 * Профиль движения для привязки трека (snap-to-roads).
 *
 * Соответствует Java-значению `map.matching.profile` и имени профиля в URL движка:
 * `driving` — датасет «авто», `walking` — «пешком» (пешеходные пути в OSM разрежены,
 * поэтому привязка пешком менее точна — панель обязана показывать уверенность).
 */
export type TrackProfile = 'driving' | 'walking';

/** Настройки привязки трека. Соответствует Java-классу TrackMatchingSettingsDto. */
export interface TrackMatchingSettings {
  /** Включена ли привязка (по умолчанию выключена: исходный трек — источник истины). */
  enabled: boolean;
  /** Профиль движения по умолчанию. */
  profile: TrackProfile;
  /** Радиус привязки точки к дороге, метры. */
  maxRadiusM: number;
  /** Допуск упрощения привязанной линии, метры. */
  simplifyToleranceM: number;
  /** Движок настроен в окружении (только чтение) — иначе переключатель неактивен. */
  engineConfigured: boolean;
}

/** Один непрерывный привязанный участок трека. */
export interface SnappedTrackRun {
  /** Вершины линии в порядке GeoJSON: `[lon, lat]` (порядок MapLibre, не Leaflet). */
  coords: [number, number][];
  /** Средняя скорость участка (км/ч) — раскраска линии. */
  speedKmh: number;
  /** Уверенность привязки участка (0..1). */
  confidence: number;
}

/**
 * Ответ привязки трека к дорогам (`GET /api/devices/{deviceId}/locations/track/snapped`).
 *
 * `source = 'RAW'` означает, что привязка не выполнена (выключена, движок недоступен
 * или дорога не найдена): панель рисует исходный трек и **обязана** показать `reason` —
 * иначе администратор примет приглаженную линию за проверенный маршрут.
 */
export interface SnappedTrack {
  source: 'SNAPPED' | 'RAW';
  profile: TrackProfile;
  /** Причина отказа от привязки (только при `source = 'RAW'`). */
  reason?: string | null;
  /** Уверенность привязки (0..1) — минимум по участкам. */
  confidence?: number | null;
  matchedPoints?: number | null;
  totalPoints?: number | null;
  /** Границы периода запроса (epoch ms). */
  from?: number | null;
  to?: number | null;
  /** Привязанные участки (пусто при `source = 'RAW'`). */
  runs: SnappedTrackRun[];
}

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
  /** Включён ли второй фактор (TOTP) — бейдж «2FA» в списке пользователей (этап 2). */
  totpEnabled?: boolean;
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
 * Тип источника карты панели: растровые тайлы или векторный стиль MapLibre.
 * Соответствует Java `MapSettingsDto.kind`.
 */
export type MapSourceKind = 'RASTER' | 'VECTOR';

/**
 * Настройки карты геолокации. Соответствует Java MapSettingsDto.
 *
 * Хранятся в БД и меняются в разделе «Настройки» (`GET`/`PUT /api/settings/map`),
 * поэтому смена источника карт применяется без пересборки frontend.
 *
 * Источник задаётся полем `kind`: `RASTER` — растровые тайлы `tilesUrl`
 * (`{z}`/`{x}`/`{y}`), `VECTOR` — стиль MapLibre `styleUrl` (`style.json`).
 * Обязательность полей зависит от типа, поэтому проверяет её сервер
 * (Bean Validation зависимость между полями не выражает).
 */
export interface MapSettings {
  /** Тип источника: растровые тайлы (`RASTER`) или векторный стиль (`VECTOR`). */
  kind: MapSourceKind;
  /** Шаблон URL растровых тайлов целиком (с `{z}`/`{x}`/`{y}`); обязателен при `RASTER`. */
  tilesUrl: string;
  /** URL стиля MapLibre (`style.json`); обязателен при `VECTOR`. */
  styleUrl: string;
  /** Натуральный максимальный зум источника тайлов (1..22); используется при `RASTER`. */
  maxNativeZoom: number;
  /** Атрибуция источника (для OSM обязательна — лицензия ODbL); используется при `RASTER`. */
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

// ==================== Действия геозоны (G5) ====================

/**
 * Триггер действия. Соответствует Java `GeofenceAction.TRIGGER_*`.
 * `ENTER` — вход в зону, `EXIT` — выход.
 */
export type GeofenceTrigger = 'ENTER' | 'EXIT';

/**
 * Тип действия. Соответствует Java `GeofenceAction.TYPE_*`.
 * `LOCK_SCREEN` и часть `SEND_COMMAND` — опасные (требуют ADMIN + флаг зоны).
 */
export type GeofenceActionType =
  | 'ASSIGN_CONFIGURATION'
  | 'SEND_COMMAND'
  | 'LOCK_SCREEN'
  | 'UNLOCK_SCREEN'
  | 'ENABLE_KIOSK'
  | 'DISABLE_KIOSK'
  | 'SEND_PUSH';

/**
 * Действие, применяемое при входе/выходе. Соответствует Java `GeofenceAction`
 * (элемент JSONB `geofences.actions`).
 */
export interface GeofenceAction {
  trigger: GeofenceTrigger;
  actionType: GeofenceActionType;
  /** ASSIGN_CONFIGURATION: целевая конфигурация. */
  configurationId?: string | null;
  /** SEND_COMMAND: тип команды (CommandType). */
  commandType?: string | null;
  /** SEND_COMMAND: параметры команды. */
  parameters?: Record<string, unknown> | null;
  /** SEND_PUSH: тип push-сообщения. */
  messageType?: string | null;
  /** LOCK_SCREEN: причина блокировки. */
  lockMessage?: string | null;
  /** Задержка перед применением, секунды (0..3600). */
  delaySeconds?: number | null;
  /** `false` — действие не применяется (можно временно отключить). */
  enabled?: boolean;
}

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
  /** Действия при входе/выходе (≤ 10). Пусто — «только оповещение». */
  actions?: GeofenceAction[];
  /** Разрешены ли опасные действия в зоне (по умолч. false). Меняет только ADMIN. */
  allowDangerousActions?: boolean;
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
  /** Оповещать об изменениях «Настроек приложений» (№45.3); по умолчанию выключено. */
  appSettingsEnabled: boolean;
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

/** Запись инвентаря приложений устройства. Соответствует Java AppEntryDto. */
export interface DeviceAppEntry {
  pkg: string;
  name?: string | null;
  version?: string | null;
  /** Системное ли приложение (FLAG_SYSTEM/FLAG_UPDATED_SYSTEM_APP). */
  system?: boolean | null;
  enabled?: boolean | null;
}

/** Снимок списка установленных приложений. Соответствует Java DeviceAppInventoryDto. */
export interface DeviceAppInventory {
  id: number;
  deviceId: string;
  entries: DeviceAppEntry[];
  /** Список обрезан по лимиту — UI обязан это показать. */
  truncated: boolean;
  createdAt?: string | null;
}

/** Запрос импорта выбранных приложений в конфигурацию. Соответствует Java ImportAppsRequest. */
export interface ImportAppsRequest {
  configurationId: string;
  packages: DeviceAppEntry[];
}

/** Результат импорта приложений. Соответствует Java ImportAppsResult. */
export interface ImportAppsResult {
  configurationId: string;
  configurationName?: string | null;
  created: number;
  attached: number;
  skipped: number;
  errors: string[];
}

/** Настройки артефактов. Соответствует Java ArtifactSettingsDto. */
export interface ArtifactSettings {
  /** Срок хранения, дни. `0` — не удалять автоматически. */
  retentionDays: number;
  /** Максимальный размер одного артефакта, МБ (1..200). */
  maxFileMb: number;
}

/**
 * Единые политики хранения телеметрии (ретеншен). Соответствует Java RetentionSettingsDto.
 *
 * Все значения — дни; `0` означает «не удалять автоматически». Для `deviceLogDays` и
 * `detailedInfoDays` это значение по умолчанию — per-config политика имеет приоритет.
 */
export interface RetentionSettings {
  /** Удалённые логи устройства (`device_log`) — по умолчанию. */
  deviceLogDays: number;
  /** Снимки подробной информации — по умолчанию. */
  detailedInfoDays: number;
  /** Точки геолокации (`device_locations`). */
  locationDays: number;
  /** Журнал аудита действий администратора (`audit_log`). */
  auditLogDays: number;
  /** История push-сообщений (`push_history`). */
  pushHistoryDays: number;
  /** Оповещения геозон (`alerts`). */
  alertDays: number;
  /** Артефакты удалённой поддержки. */
  artifactDays: number;
  /** Записи о сессиях удалённого управления. */
  remoteSessionDays: number;
  /** Отозванные/просроченные refresh-токены панели (`refresh_tokens`). */
  refreshTokenDays: number;
  /** История изменений «Настроек приложений» (`device_app_settings_history`, №45.3). */
  appSettingsHistoryDays: number;
  /**
   * Завершённые команды устройств (`commands`, Этап 2 рассылки сообщений).
   * Удаляются только терминальные статусы — `PENDING` не трогается никогда.
   */
  commandDays: number;
  /** История рассылок сообщений администратора (`messages`). */
  messageDays: number;
}

/**
 * Сессия удалённого управления (G10). Соответствует Java `remote.RemoteSessionDto`.
 *
 * Секретов здесь нет: токен сессии нужен только устройству и наружу не отдаётся, а
 * подключение панели к потоку подтверждается одноразовым тикетом (RT4).
 */
export interface RemoteSession {
  id: number;
  /** Идентификатор устройства (`devices.device_id`, не UUID). */
  deviceId: string;
  requestedBy: string;
  status: 'PENDING' | 'ACTIVE' | 'CLOSED' | 'FAILED';
  /** Причина закрытия: `STOP | TTL | HEARTBEAT | ERROR | USER`. */
  closeReason?: string | null;
  fps?: number | null;
  /** Максимальная ширина кадра (px). Legacy-поле (сохранено для совместимости). */
  maxWidth?: number | null;
  /** Максимальная **длинная сторона** кадра (px) — исправление техдолга №38. */
  maxLongSide?: number | null;
  ttlSeconds?: number | null;
  /** Агрегат отправленных кадров (сами кадры не сохраняются). */
  framesSent?: number | null;
  /**
   * Разрешено ли управление (инъекция). Только `ROLE_ADMIN`.
   *
   * Это **отражение** прав для UI, а не защита: сервер проверяет роль повторно и на
   * запросе сессии, и на рукопожатии WebSocket.
   */
  injectionAllowed: boolean;
  errorMessage?: string | null;
  createdAt?: string | null;
  startedAt?: string | null;
  closedAt?: string | null;
}

/** Тело запроса сессии (RT1). Поля лишь сужают серверные пределы. */
export interface RemoteSessionRequest {
  fps?: number;
  /** Legacy-поле (ширина). Сервер ограничит сверху. */
  maxWidth?: number;
  /** Максимальная длинная сторона кадра (px) — ограничивает площадь кадра. */
  maxLongSide?: number;
}

/**
 * Ответ на продление сессии (`POST /api/auth/refresh`). Соответствует Java `TokenResponse`.
 * Ротация обязательна: клиент заменяет сохранённый refresh-токен новым.
 */
export interface TokenResponse {
  token: string;
  refreshToken: string;
  expiresAt: number;
}

/**
 * Ответ на выдачу тикета потока (RT4). `ticket` — секрет момента, в лог не попадает.
 */
export interface RemoteStreamTicket {
  ticket: string;
  expiresAt: number;
  expiresAtIso?: string | null;
  sessionId: number;
  streamPath: string;
}


/**
 * Статус лицензии QMDM (`GET /api/license`). Соответствует Java `LicenseStatusDto` слово в слово
 * (`03-api-contracts.md` §5).
 *
 * Модель — офлайн: файл лицензии подписан ключом вендора и проверяется локально, без сети.
 */
export type LicenseState =
  | 'VALID'
  | 'EXPIRING'
  | 'GRACE'
  | 'EXPIRED'
  | 'NOT_STARTED'
  | 'NO_LICENSE'
  | 'INVALID'
  | 'FINGERPRINT_MISMATCH';

export interface LicenseStatus {
  /** Настроено ли лицензирование (задан публичный ключ и найден файл/строка лицензии). */
  configured: boolean;
  state: LicenseState;
  /** Блокирует ли лицензия операции прямо сейчас (режим `hard` + блокирующее состояние). */
  blocking: boolean;
  customer?: string | null;
  licenseId?: string | null;
  validFrom?: string | null;
  validUntil?: string | null;
  daysLeft?: number | null;
  /** Число абонентов (устройств `PENDING`+`ACTIVE`). */
  used: number;
  limit?: number | null;
  overLimit: boolean;
  /** Задел под тарифы: список включённых функций (в v1 не гейтится). */
  features: string[];
  /** Отпечаток установки — его передают вендору для выпуска лицензии. */
  instanceFingerprint?: string | null;
  /**
   * Источник лицензии: `PANEL` (загружена через панель), `FILE` (файл из окружения),
   * `INLINE` (inline-строка из окружения), `NONE` (не найдена).
   */
  licenseSource?: LicenseSource | null;
  message?: string | null;
}

export type LicenseSource = 'PANEL' | 'FILE' | 'INLINE' | 'NONE';

/**
 * Состояние серверов контура (`GET /api/stats/servers`). Соответствует Java `ServersStatusDto`
 * слово в слово (`03-api-contracts.md` §5): нагрузка хоста backend (CPU/RAM/диск/load), JVM и
 * доступность зависимостей (БД, Redis, RabbitMQ, MQTT). Секретов нет — только числа и статусы.
 * Значения `-1` означают «метрика недоступна на этой платформе».
 */
export interface ServerHostInfo {
  /** Загрузка CPU в процентах (-1 = неизвестно). */
  cpuUsagePct: number;
  cpuCores: number;
  /** Средняя загрузка 1 минута (load average; -1 = неизвестно). */
  loadAvg1m: number;
  ramUsedBytes: number;
  ramTotalBytes: number;
  ramUsagePct: number;
  disks: ServerDiskInfo[];
}

export interface ServerDiskInfo {
  /** Безопасная метка (`root` | `uploads` | `artifacts`). */
  label: string;
  mount: string;
  usedBytes: number;
  totalBytes: number;
  usagePct: number;
}

export interface ServerJvmInfo {
  heapUsedBytes: number;
  heapMaxBytes: number;
  heapUsagePct: number;
  threads: number;
  uptimeSeconds: number;
}

export interface ServerServiceInfo {
  /** Имя зависимости (`db`, `redis`, `rabbit`, `diskSpace`, `ping`, `mqtt`). */
  name: string;
  up: boolean;
  latencyMs?: number | null;
  /** Детали отказа без секретов (статус/текст), если `up = false`. */
  detail?: string | null;
}

export interface ServersStatus {
  /** Источник данных: `native` | `prometheus`. */
  source: string;
  /** Момент снятия снимка (ISO, стенное время сервера). */
  capturedAt: string;
  host: ServerHostInfo;
  jvm: ServerJvmInfo;
  services: ServerServiceInfo[];
  /** Человекочитаемые предупреждения (диск/CPU/RAM/сервисы); пусто — всё в норме. */
  warnings: string[];
}

/**
 * Настройки геолокации/трека (`GET /api/settings/locations`). Соответствует Java
 * `LocationSettingsDto` слово в слово.
 */
export interface LocationSettings {
  /** Порог «нереальной» скорости между точками трека, м/с (0 — фильтр отключён). */
  maxPlausibleSpeedMps: number;
  /** Порог точности фикса на устройстве, метры (0 — не фильтровать). */
  maxAccuracyM: number;
  /** Интервал запроса фиксов на устройстве, секунды (5..600). */
  locationIntervalSec: number;
  /** Минимальное смещение между фиксами, метры (0 — без ограничения). */
  locationMinDistanceM: number;
  /** Только GPS-провайдер на устройстве (для киосков без интернета). */
  gpsOnly: boolean;
  /** Порог отброса одиночных «выбросов» трека, метры (0 — фильтр отключён). */
  trackSpikeMinDeviationM: number;
  /** Порог робастного фильтра выбросов (локальная медианная база), метры (0 — фильтр отключён). */
  trackMedianOutlierM: number;
  /** Порог точности фикса для ОТОБРАЖЕНИЯ трека (на сервере), метры (0 — фильтр отключён). */
  trackMaxAccuracyM: number;
  /**
   * Заморозка позиции при покое на устройстве (акселерометр): пока устройство стоит, новые фиксы
   * не ставятся в очередь — координата не «дрожит». `null` трактуется как `true`.
   */
  locationFreezeWhenStill?: boolean | null;
  /** Сколько секунд покой подтверждается до включения заморозки (10..600). */
  locationStillnessSeconds?: number | null;
  /** Уровень α–β сглаживания трека на карте: 0 — выкл, 1..3 — слабое/среднее/сильное. */
  trackSmoothLevel?: number | null;
  /**
   * Использовать SUPL-сервер, достижимый в закрытой сети (A-GPS без интернета). Передаётся
   * устройству в `ServerConfig.suplEnabled`: клиент применяет `Settings.Global.supl_host/supl_port`.
   */
  suplEnabled?: boolean | null;
  /** Хост SUPL-релея (IPv4/hostname) или `null`, если не задан. */
  suplHost?: string | null;
  /** Порт SUPL-релея (1..65535; по умолчанию 7275). */
  suplPort?: number | null;
}


// ------------------------------------------------------------------ Второй фактор (TOTP), этап 2

/**
 * Статус первого шага входа, когда токены ещё не выдаются (этап 2 TOTP):
 * `TOTP_REQUIRED` — нужен код аутентификатора; `TOTP_SETUP_REQUIRED` — принудительная
 * первичная настройка (обязательна для `ROLE_ADMIN`, ADR-016 §6).
 */
export type AuthChallengeStatus = 'TOTP_REQUIRED' | 'TOTP_SETUP_REQUIRED';

/** Ответ `POST /api/auth/login` при обычном входе (аддитивно; у challenge-ответа `status`). */
export interface LoginResponse {
  token?: string;
  refreshToken?: string;
  username?: string;
  email?: string;
  roles?: string[];
  status?: AuthChallengeStatus;
  challengeId?: string;
  setupToken?: string;
  expiresAt?: number;
}

/** Данные привязки аутентификатора (`POST /api/auth/totp/setup`, `/rebind/start`). */
export interface TotpSetupView {
  secretBase32: string;
  otpauthUri: string;
  expiresAt: number;
  /** Заполняется только при перепривязке (токен для подтверждения). */
  setupToken?: string;
}

/** Подтверждение привязки (`POST /api/auth/totp/setup/confirm`). */
export interface TotpConfirmRequest {
  setupToken: string;
  code: string;
  savedRecoveryCodes: boolean;
}

/** Одноразовый показ кодов восстановления (8 кодов `XXXX-XXXX`). */
export interface TotpRecoveryResponse {
  recoveryCodes: string[];
}

/** Состояние второго фактора (`GET /api/auth/totp/status`). */
export interface TotpStatus {
  enabled: boolean;
  confirmedAt?: string | null;
  recoveryCodesLeft: number;
  requiredForRole: boolean;
  encryptionConfigured: boolean;
}

/** Запрос, подтверждаемый паролем и кодом (отключение/перепривязка/перевыпуск кодов). */
export interface TotpCodeRequest {
  password: string;
  code: string;
}

// ================= Профили устройств (SOTI-подобная модель) =================
//
// Профиль — набор настроек-ПЕРЕОПРЕДЕЛЕНИЙ, назначенный на группу или на устройство и
// применяемый ПОВЕРХ конфигурации. Приоритет: устройство > более глубокая группа >
// priority внутри уровня > конфигурация. Соответствует com.qmdm.dto.profile.* (Java).

/** Тип поля профиля (как в реестре белого списка на сервере). */
export type ProfileFieldType = 'BOOL' | 'INT' | 'STRING' | 'ENUM';

/** Уровень назначения профиля: узел дерева либо конкретное устройство. */
export type ProfileScope = 'GROUP' | 'DEVICE';

/** Источник значения в «эффективных настройках»: конфигурация или профиль. */
export type EffectiveSettingSource = 'CONFIG' | 'PROFILE';

/** Описание разрешённого поля профиля (схема редактора приходит с сервера). */
export interface DeviceProfileField {
  key: string;
  label: string;
  section: string;
  type: ProfileFieldType;
  /** Опасное поле (Phase 2): в Phase 1 сервер таких не объявляет. */
  dangerous: boolean;
  min?: number | null;
  max?: number | null;
  maxLength?: number | null;
  allowed: string[];
  hint?: string | null;
  /** Поле — адрес: принимается только http(s). */
  url: boolean;
}

/** Профиль устройства: метаданные, переопределения и счётчики назначений. */
export interface DeviceProfile {
  id: string;
  name: string;
  description?: string | null;
  enabled: boolean;
  createdBy?: string | null;
  createdAt: string;
  updatedAt?: string | null;
  /** Только заданные переопределения: `fieldKey` → значение. */
  settings: Record<string, string>;
  /** Сколько узлов дерева используют профиль. */
  groupCount: number;
  /** Сколько устройств используют профиль. */
  deviceCount: number;
  /** Элементы коллекций профиля (Phase 3) — возвращаются вместе с профилем. */
  collections: ProfileCollectionItem[];
  /** Профиль содержит опасные поля: назначается только на отдельное устройство. */
  dangerous: boolean;
  /** Сколько элементов коллекций задано. */
  collectionCount: number;
}

/** Запрос создания/изменения профиля. */
export interface DeviceProfileRequest {
  name: string;
  description?: string | null;
  enabled?: boolean;
  settings: Record<string, string>;
  /** Явное подтверждение опасных полей (смена сервера, VPN, ограничения, TOTP, стирание данных). */
  confirmDangerous?: boolean;
  /** Коллекции профиля (Phase 3): полная замена набора при сохранении. */
  collections?: ProfileCollectionItem[];
}

// ================= Коллекции профиля (Phase 3) =================

/** Вид коллекции: список устройства, которым управляет профиль. */
export type ProfileCollectionKind =
  | 'APPLICATIONS'
  | 'FILES'
  | 'APN'
  | 'ACTIONS'
  | 'APPLICATION_SETTINGS';

/** Стратегия сочетания коллекции профиля с конфигурацией. */
export type ProfileCollectionStrategy = 'ADD' | 'EXCLUDE' | 'REPLACE';

/** Элемент коллекции профиля: ключ идентичности + payload (JSON DTO конфигурации). */
export interface ProfileCollectionItem {
  kind: ProfileCollectionKind;
  strategy: ProfileCollectionStrategy;
  /** Заполняется сервером (pkg, path, entryName, action|packageId, packageId|name). */
  itemKey?: string | null;
  /** Для EXCLUDE не требуется: нужен только ключ. */
  payload?: Record<string, unknown> | null;
  position?: number | null;
}

/** Кандидат для выбора из конфигурации (то, что уже есть в её списках). */
export interface ProfileCollectionCatalogItem {
  kind: ProfileCollectionKind;
  itemKey: string;
  label: string;
  payload: Record<string, unknown>;
}

/** Готовый шаблон профиля. */
export interface ProfileTemplate {
  key: string;
  name: string;
  description?: string | null;
  dangerous: boolean;
  settings: Record<string, string>;
  collections: ProfileCollectionItem[];
}

/** Описание применённой коллекции в «симуляторе». */
export interface SimulatedCollection {
  kind: ProfileCollectionKind;
  label: string;
  strategy: ProfileCollectionStrategy;
  count: number;
  profileId?: string | null;
  profileName?: string | null;
}

/** Результат «симулятора»: что получат устройства при таком наборе профилей. */
export interface ProfileSimulation {
  profiles: ProfileAssignment[];
  settings: EffectiveSetting[];
  collections: SimulatedCollection[];
}

/** Выгрузка профиля для переноса на другой контур (то же, что принимает импорт). */
export interface ProfileExport {
  name: string;
  description?: string | null;
  enabled?: boolean | null;
  settings: Record<string, string>;
  collections: ProfileCollectionItem[];
}

/** Импорт профиля. */
export interface ProfileImportRequest extends ProfileExport {
  overwrite?: boolean;
  confirmDangerous?: boolean;
}

/** Строка «профили цели»: порядок строк = порядок применения (первая — сильнее). */
export interface ProfileAssignment {
  profileId: string;
  profileName?: string | null;
  scope: ProfileScope;
  targetId: string;
  targetName?: string | null;
  priority?: number | null;
  enabled?: boolean | null;
  settingsCount?: number | null;
  /** Профиль содержит опасные поля: назначается только на отдельное устройство. */
  dangerous?: boolean | null;
}

/** Эффективное значение поля на устройстве + источник («откуда взято»). */
export interface EffectiveSetting {
  key: string;
  label: string;
  section: string;
  type: ProfileFieldType;
  value?: string | null;
  source: EffectiveSettingSource;
  profileId?: string | null;
  profileName?: string | null;
  scope?: ProfileScope | null;
  /** Значение из конфигурации до наложения профилей. */
  baseValue?: string | null;
  /** Поле реально переопределено профилем (значение отличается от базового). */
  overridden: boolean;
  /** Опасное поле (Phase 2): только уровень устройства, ADMIN + подтверждение. */
  dangerous?: boolean;
  /** Значение задано профилем, но не применено: опасное поле из профиля уровня группы. */
  blocked?: boolean | null;
}

/** «Эффективные настройки» устройства: что уедет на устройство и откуда. */
export interface EffectiveSettings {
  deviceId: string;
  deviceName?: string | null;
  configurationId?: string | null;
  configurationName?: string | null;
  /** Применимые профили в порядке применения (сильнейший — первым). */
  profiles: ProfileAssignment[];
  settings: EffectiveSetting[];
  /** Ключи, которые профиль задаёт, но применить нельзя (опасное поле на группе). */
  blockedFields: string[];
}
