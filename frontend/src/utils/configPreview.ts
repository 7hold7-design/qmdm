/**
 * Чистые функции отображения конфигурации в предпросмотр экрана устройства
 * (`DevicePreviewEmulator`).
 *
 * <p>Задача: по текущему черновику формы конфигурации получить визуальное состояние
 * «что увидит пользователь на устройстве» — раскладку рабочего стола/киоска, статус-бар,
 * обои, быстрые плитки, баннер блокировки. Расчёты полностью клиентские
 * (без сетевых запросов), поэтому их можно вызывать на каждое изменение поля.
 *
 * <p>Правило проекта: источник истины — реальные поля конфигурации
 * (`Configuration` / `ConfigurationApplicationInfo`, см. `frontend/src/types/index.ts`).
 * НЕ выдумывать несуществующие поля: текста «lockScreenInfo» в проекте нет
 * (текст на локскрине собирается из `description`/`organizationName`/`title`),
 * отдельных тумблеров `DISALLOW_CAMERA` нет — ограничения идут CSV-строкой
 * `restrictions` (ключи `disallow_camera_toggle` и др. — см. `RestrictionSelector`).
 *
 * <p>Логика намеренно не зависит от React: как `utils/geofenceActions.ts`, это
 * «зеркало правил» для UI, а не компонент. При добавлении новых политик расширять
 * здесь, а не в разметке (`решение.txt` §5: `mapConfigToPreviewState(config)`).
 */

// ================= Типы =================

/** Раскладка экрана (что показывает «рабочий стол»). */
export type PreviewLayout =
  /** Обычный лаунчер: сетка разрешённых приложений. */
  | 'GRID'
  /** Киоск на самом лаунчере MDM (`mainApp === kiosk-лаунчер`): сетка без выхода. */
  | 'KIOSK_LAUNCHER'
  /** Single-app киоск: выбранное приложение развёрнуто на весь экран. */
  | 'KIOSK_APP';

/** Состояние приложения в сетке предпросмотра. */
export interface PreviewApp {
  /** Идентификатор приложения (ссылка на каталог, для подсказки). */
  id: string;
  /** Показываемое имя (уже с учётом `iconText`). */
  name: string;
  /** false — приложение скрыто (`setApplicationHidden`, V57): в сетке не рисуется. */
  visible: boolean;
  /** true — ярлык выведен на рабочий стол (`showIcon`). */
  showIcon: boolean;
  /** true — запускается при загрузке (`runAtBoot`). */
  runAtBoot: boolean;
  /**
   * true — ярлык вынесен в **нижний ряд** (`bottom`, как `activity_bottom_layout` клиента):
   * на устройстве такие приложения рисуются отдельной строкой у нижнего края экрана.
   */
  bottom: boolean;
  /** Внешняя картинка ярлыка (только http/https), иначе буквенный фолбэк. */
  iconUrl: string | null;
  /** Буквенный фолбэк, если картинки нет. */
  iconText: string;
}

/** Состояние статус-бара эмулятора. */
export interface PreviewStatusBar {
  /** `on` — иконка активна, `off` — зачёркнута/приглушена. */
  wifi: 'on' | 'off';
  bluetooth: 'on' | 'off';
  mobileData: 'on' | 'off';
  gps: 'on' | 'off';
  /** Уровень заряда (условный), 0..100. */
  battery: number;
  /** Показывать ли строку состояния (при `lockStatusBar` в киоске её убирают). */
  visible: boolean;
}

/** Плитка шторки быстрых настроек. */
export interface PreviewQuickTile {
  key: string;
  label: string;
  /** `on` — плитка активна, `off` — выключена, `locked` — заблокирована политикой. */
  state: 'on' | 'off' | 'locked';
  /** Почему заблокирована (например, «Ключ ограничения …»), иначе `null`. */
  reason: string | null;
}

/** Итоговое состояние предпросмотра. */
export interface ConfigPreviewState {
  /** Название конфигурации (для шапки панели, не выводится на «экран устройства»). */
  configurationName: string;
  layout: PreviewLayout;
  /** Пакет основного приложения киоска (`mainApp`), если задан. */
  kioskAppPackage: string | null;
  /** Сетка приложений (`formData.applications`, только видимые в панели). */
  apps: PreviewApp[];
  /** Киоск активен (`kioskMode`). */
  kioskMode: boolean;
  /** Оставлен системный лаунчер (`runDefaultLauncher`). */
  runDefaultLauncher: boolean;
  statusBar: PreviewStatusBar;
  /** Обои рабочего стола (URL) либо `null` — использовать цвет фона. */
  wallpaperUrl: string | null;
  /** Обои/заставка экрана блокировки (URL) либо `null`. */
  lockWallpaperUrl: string | null;
  /** Цвет фона (когда нет картинки). */
  backgroundColor: string;
  /** Цвет текста. */
  textColor: string;
  /** Размер иконок: множитель (100 → 1.0, 120 → 1.2). */
  iconScale: number;
  /** Заголовок рабочего стола (`title`): как значение, подставляемое клиентом. */
  headerTitle: string | null;
  /** Текст на экране блокировки (description/organizationName), иначе `null`. */
  lockText: string | null;
  /** Режим смены обоев (`wallpaperChangeMode`). */
  wallpaperChangeMode: 'NONE' | 'HOME' | 'LOCK' | 'BOTH';
  /** Закрыт ли нотификационный шлейф киоском (`kioskNotifications=false`). */
  notificationsHidden: boolean;
  /** Разрешён ли статус-бар киоском (`kioskSystemInfo`). */
  kioskSystemInfo: boolean;
  /** Эффективно отключённые функции экрана блокировки (CSV → массив). */
  keyguardDisabled: string[];
  /** Заблокирован ли скриншот (`disableScreenshots`). */
  screenshotsDisabled: boolean;
  /** Заблокирован ли запуск приложений вне списка (`blockUnlistedApps`). */
  unlistedAppsBlocked: boolean;
  /** Ограничения устройства (CSV → нормализованный набор). */
  restrictions: Set<string>;
  /** Плитки быстрых настроек (шторка). */
  quickTiles: PreviewQuickTile[];
  /** true — панель предпросмотра показывает баннер «Экран заблокирован администратором». */
  adminLockBanner: boolean;
  /**
   * Ориентация, заданная конфигурацией (`orientation`), — предпросмотр стартует в ней;
   * в самом эмуляторе администратор может переключить корпус (визуально).
   */
  orientation: 'PORTRAIT' | 'LANDSCAPE';
}

/** Минимальный типизированный «срез» формы, нужный предпросмотру. */
export interface ConfigPreviewInput {
  name: string;
  description: string;
  organizationName: string;
  title: string;
  kioskMode: boolean;
  mainApp: string;
  runDefaultLauncher: boolean;
  kioskNotifications: boolean;
  kioskSystemInfo: boolean;
  kioskKeyguard: boolean;
  kioskHome: boolean;
  wallpaperChangeMode: 'NONE' | 'HOME' | 'LOCK' | 'BOTH';
  useDefaultDesign: boolean;
  backgroundColor: string;
  textColor: string;
  backgroundImageUrl: string;
  lockScreenImageUrl: string;
  iconSize: string;
  orientation: string;
  restrictions: string;
  keyguardDisabledFeatures: string;
  disableScreenshots: boolean;
  blockUnlistedApps: boolean;
  lockStatusBar: boolean;
  showWifi: boolean;
  wifi: string;
  bluetooth: string;
  mobileData: string;
  gps: string;
  applications: ConfigPreviewAppInput[];
}

/** Поля приложения, участвующие в предпросмотре (подмножество `FormApplication`). */
export interface ConfigPreviewAppInput {
  id: string;
  name: string;
  showIcon: boolean;
  hidden: boolean;
  runAtBoot: boolean;
  /** Ярлык вынесен в нижний ряд (`bottom`) — отдельная строка у нижнего края экрана. */
  bottom: boolean;
  iconText: string;
  iconUrl: string;
  /**
   * «Порядок» приложения в конфигурации (`sortOrder`) — им же сортируется сетка на устройстве.
   * Если поле не задано (`undefined`), считается равным `DEFAULT_SORT_ORDER`.
   */
  sortOrder?: number;
}

/** Пакет самого лаунчера MDM — «киоск на своём лаунчере» (см. `ConfigurationForm.MDM_LAUNCHER_PKG`). */
export const MDM_LAUNCHER_PKG = 'kz.qurity.mdm.launcher';

/**
 * «Порядок» приложения по умолчанию, если значение не задано.
 * Совпадает с дефолтом формы (`ConfigurationForm`: `sortOrder ?? 20`).
 */
const DEFAULT_SORT_ORDER = 20;

/** Ключи ограничений, влияющие на визуальные индикаторы (совпадают с `RestrictionSelector`). */
const RESTRICTION_NO_WIFI_STATE = 'no_change_wifi_state';
const RESTRICTION_NO_CONFIG_WIFI = 'no_config_wifi';
const RESTRICTION_NO_BLUETOOTH_STATE = 'no_bluetooth';
const RESTRICTION_NO_AIRPLANE = 'no_airplane_mode';
const RESTRICTION_NO_CAMERA = 'disallow_camera_toggle';
const RESTRICTION_NO_LOCATION_TOGGLE = 'no_config_location';

/** Разбирает CSV-строку ограничений в Set (нижний регистр, без пустых). */
export function parseRestrictions(value: string): Set<string> {
  const set = new Set<string>();
  for (const part of value.split(',')) {
    const token = part.trim().toLowerCase();
    if (token.length > 0) set.add(token);
  }
  return set;
}

/** Переводит «трёхзначный» флаг конфигурации (`any`/`on`/`off`) в состояние статус-бара. */
function tripleToStatus(
  value: string,
  forbiddenRestrictions: readonly string[],
  restrictions: Set<string>,
): 'on' | 'off' {
  const normalized = (value ?? '').toLowerCase();
  const restricted = forbiddenRestrictions.some((key) => restrictions.has(key));
  if (normalized === 'off') return 'off';
  // `on` и `any` — политика не выключает состояние; запрет ограничения гасит индикатор.
  return restricted ? 'off' : 'on';
}

/** Скрытый текст на экране блокировки — из реальных полей (`description`/`organizationName`). */
function buildLockText(input: ConfigPreviewInput): string | null {
  const parts: string[] = [];
  const org = input.organizationName.trim();
  const desc = input.description.trim();
  if (org) parts.push(org);
  if (desc) parts.push(desc);
  if (parts.length === 0) {
    const title = input.title.trim();
    if (title && title !== 'none') parts.push(title);
  }
  return parts.length > 0 ? parts.join(' · ') : null;
}

/** Человекочитаемый заголовок рабочего стола по значению `title` клиента. */
const TITLE_LABELS: Record<string, string> = {
  none: '',
  deviceId: 'ID устройства',
  description: 'Описание',
  custom1: 'custom1',
  custom2: 'custom2',
  custom3: 'custom3',
  imei: 'IMEI',
  serialNumber: 'Серийный номер',
  externalIp: 'Внешний IP',
};

/** Нормализует URL картинки: только http/https (недоверенный ввод, `04-security-mdm.md` §2). */
function safeImageUrl(value: string): string | null {
  const url = value.trim();
  if (!url) return null;
  if (/^https?:\/\//i.test(url)) return url;
  return null;
}

/**
 * Собирает визуальное состояние предпросмотра из черновика формы.
 *
 * <p>Обязательства (см. `решение.txt` §5 и правило «никаких догадок»):
 * - сетка приложений — **всегда** из `applications` конфигурации (это то, что уедет
 *   на устройство); пакеты приложений (V64) разворачиваются на сервере и как отдельная
 *   сущность в форме не видны — потому не рисуются;
 * - `hidden` приложение помечается `visible=false` (в сетке не рисуется, но остаётся в списке);
 * - разрешения приложений в этом DTO отсутствуют — предпросмотр их не показывает.
 */
export function mapConfigToPreviewState(input: ConfigPreviewInput): ConfigPreviewState {
  const restrictions = parseRestrictions(input.restrictions);

  const mainAppPkg = input.mainApp.trim();
  const kioskAppPackage =
    input.kioskMode && mainAppPkg && mainAppPkg !== MDM_LAUNCHER_PKG ? mainAppPkg : null;

  let layout: PreviewLayout = 'GRID';
  if (input.kioskMode && kioskAppPackage) {
    layout = 'KIOSK_APP';
  } else if (input.kioskMode && mainAppPkg === MDM_LAUNCHER_PKG) {
    layout = 'KIOSK_LAUNCHER';
  }

  // Порядок приложений в сетке = «Порядок» конфигурации (`sortOrder`, возрастание);
  // одинаковые значения сохраняют порядок ввода (стабильная сортировка Array.prototype.sort).
  // Это то, что увидит пользователь на устройстве (лаунчер MDM выстраивает приложения так же).
  const orderedApps = [...input.applications].sort(
    (a, b) => (a.sortOrder ?? DEFAULT_SORT_ORDER) - (b.sortOrder ?? DEFAULT_SORT_ORDER),
  );

  const apps: PreviewApp[] = orderedApps.map((app) => {
    const label = app.iconText.trim() || app.name.trim() || app.id;
    return {
      id: app.id,
      name: label,
      visible: !app.hidden,
      showIcon: app.showIcon,
      runAtBoot: app.runAtBoot,
      bottom: app.bottom,
      iconUrl: safeImageUrl(app.iconUrl),
      iconText: label.charAt(0).toUpperCase(),
    };
  });

  const statusBarVisible = input.kioskMode ? input.kioskSystemInfo : true;
  const statusBar: PreviewStatusBar = {
    wifi: tripleToStatus(
      input.wifi,
      [RESTRICTION_NO_WIFI_STATE, RESTRICTION_NO_CONFIG_WIFI],
      restrictions,
    ),
    bluetooth: tripleToStatus(input.bluetooth, [RESTRICTION_NO_BLUETOOTH_STATE], restrictions),
    mobileData: tripleToStatus(input.mobileData, [], restrictions),
    gps: tripleToStatus(input.gps, [RESTRICTION_NO_LOCATION_TOGGLE], restrictions),
    battery: 78,
    visible: statusBarVisible,
  };

  const quickTiles: PreviewQuickTile[] = [
    {
      key: 'wifi',
      label: 'Wi-Fi',
      state: restrictions.has(RESTRICTION_NO_WIFI_STATE)
        ? 'locked'
        : statusBar.wifi === 'off'
          ? 'off'
          : 'on',
      reason: restrictions.has(RESTRICTION_NO_WIFI_STATE)
        ? 'Ограничение: no_change_wifi_state'
        : null,
    },
    {
      key: 'bluetooth',
      label: 'Bluetooth',
      state: restrictions.has(RESTRICTION_NO_BLUETOOTH_STATE)
        ? 'locked'
        : statusBar.bluetooth === 'off'
          ? 'off'
          : 'on',
      reason: restrictions.has(RESTRICTION_NO_BLUETOOTH_STATE)
        ? 'Ограничение: no_bluetooth'
        : null,
    },
    {
      key: 'data',
      label: 'Мобильные данные',
      state: statusBar.mobileData === 'off' ? 'off' : 'on',
      reason: null,
    },
    {
      key: 'airplane',
      label: 'Режим «самолёт»',
      state: restrictions.has(RESTRICTION_NO_AIRPLANE) ? 'locked' : 'off',
      reason: restrictions.has(RESTRICTION_NO_AIRPLANE) ? 'Ограничение: no_airplane_mode' : null,
    },
    {
      key: 'camera',
      label: 'Камера',
      state: restrictions.has(RESTRICTION_NO_CAMERA) ? 'locked' : 'on',
      reason: restrictions.has(RESTRICTION_NO_CAMERA)
        ? 'Ограничение: disallow_camera_toggle'
        : null,
    },
    {
      key: 'screenshot',
      label: 'Снимок экрана',
      state: input.disableScreenshots ? 'locked' : 'off',
      reason: input.disableScreenshots
        ? 'Запрещено конфигурацией (disableScreenshots)'
        : null,
    },
  ];

  return {
    configurationName: input.name.trim(),
    layout,
    kioskAppPackage,
    apps,
    kioskMode: input.kioskMode,
    runDefaultLauncher: input.runDefaultLauncher,
    statusBar,
    wallpaperUrl: safeImageUrl(input.backgroundImageUrl),
    lockWallpaperUrl: safeImageUrl(input.lockScreenImageUrl),
    backgroundColor: input.useDefaultDesign ? '#101826' : input.backgroundColor || '#101826',
    textColor: input.useDefaultDesign ? '#ffffff' : input.textColor || '#ffffff',
    iconScale: input.iconSize === '140' ? 1.4 : input.iconSize === '120' ? 1.2 : 1,
    headerTitle: TITLE_LABELS[input.title] ? TITLE_LABELS[input.title] : null,
    lockText: buildLockText(input),
    wallpaperChangeMode: input.wallpaperChangeMode,
    notificationsHidden: input.kioskMode && !input.kioskNotifications,
    kioskSystemInfo: input.kioskSystemInfo,
    keyguardDisabled: [
      ...new Set(
        input.keyguardDisabledFeatures
          .split(',')
          .map((s) => s.trim())
          .filter((s) => s.length > 0),
      ),
    ],
    screenshotsDisabled: input.disableScreenshots,
    unlistedAppsBlocked: input.blockUnlistedApps,
    restrictions,
    quickTiles,
    // Баннер «экран заблокирован администратором» показываем, если киоск не даёт выйти
    // (нет кнопки выхода) — так это выглядит для пользователя устройства.
    adminLockBanner: input.kioskMode && !input.kioskHome,
    orientation: input.orientation === 'LANDSCAPE' ? 'LANDSCAPE' : 'PORTRAIT',
  };
}



