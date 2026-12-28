import { useLayoutEffect, useRef, useState } from 'react';
import {
  Wifi,
  WifiOff,
  Bluetooth,
  BluetoothOff,
  Signal,
  SignalZero,
  MapPin,
  MapPinOff,
  Battery,
  Layers,
  Lock,
  Bell,
  BellOff,
  Camera,
  CameraOff,
  Plane,
  PlaneTakeoff,
  RotateCcw,
  Smartphone,
  X,
} from 'lucide-react';
import type {
  ConfigPreviewState,
  PreviewApp,
  PreviewQuickTile,
} from '../../utils/configPreview';

/**
 * Эмулятор экрана Android-устройства для предпросмотра конфигурации.
 *
 * <p>Полностью **управляемый** компонент: состояние приходит пропом `state`
 * (`mapConfigToPreviewState(formData)`), собственного доступа к форме нет.
 * Это даёт «единственный источник состояния» (`решение.txt` §5) и позволяет
 * менять конфигурацию в форме — эмулятор перерисовывается мгновенно, без сети.
 *
 * <p>Логика видимости/политик вынесена в чистый хелпер (`utils/configPreview.ts`),
 * здесь — только разметка и локальный UI-переключатель режимов экрана (рабочий
 * стол / блокировка / шторка), не влияющий на конфигурацию.
 *
 * <p>Не выводит секретов (`04-security-mdm.md` §1.2): только названия/пакеты, которые
 * администратор и так видит в форме. Никаких ключей/паролей.
 */

interface DevicePreviewEmulatorProps {
  state: ConfigPreviewState;
  /** Светлая/тёмная тема Android для предпросмотра (не влияет на конфигурацию). */
  androidTheme?: 'light' | 'dark';
  /**
   * Ориентация, выбранная администратором вручную (`null` — следовать за конфигурацией).
   * Передаётся извне, чтобы выбор «Портрет/Альбом» был общим для окна панели и окна «крупно».
   */
  orientationOverride?: PreviewOrientation | null;
  /** Колбэк смены ориентации (если не задан — переключатель не показывается в режиме вне панели). */
  onOrientationChange?: (orientation: PreviewOrientation | null) => void;
}

type PreviewMode = 'HOME' | 'LOCK' | 'QUICK';

/** Ориентация корпуса предпросмотра (визуально; не влияет на конфигурацию). */
type PreviewOrientation = 'PORTRAIT' | 'LANDSCAPE';

const MODE_LABELS: { id: PreviewMode; label: string; icon: typeof Smartphone }[] = [
  { id: 'HOME', label: 'Рабочий стол', icon: Smartphone },
  { id: 'LOCK', label: 'Блокировка', icon: Lock },
  { id: 'QUICK', label: 'Шторка', icon: Layers },
];

/**
 * Дизайн-размер внутренней части экрана (без рамки телефона), «дизайнерские» пиксели.
 * Портрет: 9 × 19.5; альбом — **тот же корпус, повёрнутый**: ширина/высота меняются местами.
 * Именно смена пропорций (а не сжатие) даёт «поворот»: содержимое перестраивается под новые
 * ширину и высоту (сетка, статус-бар), а не обрезается.
 */
const SCREEN_SIZE: Record<PreviewOrientation, { w: number; h: number }> = {
  PORTRAIT: { w: 200, h: 433 },
  LANDSCAPE: { w: 433, h: 200 },
};

/** Толщина рамки телефона в дизайн-пикселях (совпадает с `border-[7px]`). */
const BEZEL = 7;

/**
 * Отношение размера иконки к ширине ячейки сетки — как у клиента: `app_icon_size` (50dp)
 * к `app_list_item_size` (100dp) = **0.5**. Отсюда иконка при «Размер иконок = 100 %» занимает
 * половину ячейки, при 140 % — 0.5 × 1.4 = 0.7 (иконки не наезжают друг на друга: строка
 * растёт по содержимому, а сетка прокручивается).
 */
const APP_ICON_CELL_RATIO = 0.5;

/** Предел увеличения корпуса (в «Открыть крупно» окно большое — разрешаем масштаб > 1). */
const MAX_SCALE = 2.5;

/**
 * Подбор коэффициента масштаба, при котором корпус (дизайн-размер + рамка) целиком помещается
 * в контейнер (и может быть увеличен в большом окне). Считается в JS по замеру (`ResizeObserver`):
 * CSS-комбинация `aspect-ratio` + `max-width/height:100%` в альбоме берёт ширину из высоты и
 * вылезает за окно (гайд `responsive-design`).
 */
function useFitScale(
  containerRef: React.RefObject<HTMLDivElement | null>,
  frameW: number,
  frameH: number,
): number {
  const [scale, setScale] = useState(1);
  useLayoutEffect(() => {
    const el = containerRef.current;
    if (!el) return;
    const measure = () => {
      const availW = el.clientWidth;
      const availH = el.clientHeight;
      if (availW <= 0 || availH <= 0) return;
      const next = Math.min(availW / frameW, availH / frameH, MAX_SCALE);
      setScale(next > 0 ? next : 1);
    };
    measure();
    // Диалоги (`<dialog>`) и «Открыть крупно» получают размер ПОСЛЕ первого кадра, поэтому
    // одного замера мало: дозамеряем в следующем кадре, по `ResizeObserver` и по ресайзу окна.
    const raf = requestAnimationFrame(measure);
    const ro = new ResizeObserver(measure);
    ro.observe(el);
    window.addEventListener('resize', measure);
    return () => {
      cancelAnimationFrame(raf);
      ro.disconnect();
      window.removeEventListener('resize', measure);
    };
  }, [containerRef, frameW, frameH]);
  return scale;
}

export default function DevicePreviewEmulator({
  state,
  androidTheme = 'dark',
  orientationOverride = null,
  onOrientationChange,
}: DevicePreviewEmulatorProps) {
  const [mode, setMode] = useState<PreviewMode>('HOME');
  // Внутреннее состояние используется, если родитель не управляет ориентацией (props не заданы).
  // В панели предпросмотра управляет родитель — тогда выбор общий для окна панели и «крупно».
  const [localOrientation, setLocalOrientation] = useState<PreviewOrientation | null>(null);
  const [selectedApp, setSelectedApp] = useState<PreviewApp | null>(null);

  const manualOrientation = onOrientationChange ? orientationOverride : localOrientation;
  const setManualOrientation = onOrientationChange ?? setLocalOrientation;
  const orientation = manualOrientation ?? state.orientation;

  const isLight = androidTheme === 'light';
  const screenBg = isLight ? '#f4f6fb' : state.backgroundColor;
  const screenFg = isLight ? '#101826' : state.textColor;
  // Разделение сетки и нижнего ряда — как у клиента: приложения без `bottom` идут в основную
  // сетку, с `bottom` — в отдельную строку у нижнего края экрана (`activity_bottom_layout`).
  const visibleApps = state.apps.filter((a) => a.visible && a.showIcon);
  const gridApps = visibleApps.filter((a) => !a.bottom);
  const bottomApps = visibleApps.filter((a) => a.bottom);

  const screen = SCREEN_SIZE[orientation];
  const frameW = screen.w + BEZEL * 2;
  const frameH = screen.h + BEZEL * 2;

  const boxRef = useRef<HTMLDivElement | null>(null);
  const scale = useFitScale(boxRef, frameW, frameH);

  return (
    <div className="flex h-full min-h-0 w-full flex-col items-center gap-2">
      <div className="flex shrink-0 items-center justify-center gap-1.5">
        <ModeSwitcher mode={mode} onChange={setMode} />
        <OrientationToggle orientation={orientation} onChange={setManualOrientation} />
      </div>
      {/* Область вписывания: корпус рисуется в «дизайн-пикселях» и масштабируется `scale`,
          поэтому в альбом он по-настоящему поворачивается (меняются ширина/высота и раскладка),
          а не обрезается. `useFitScale` подбирает коэффициент по замеру контейнера. */}
      <div ref={boxRef} className="flex min-h-0 w-full flex-1 items-center justify-center overflow-hidden">
        <div style={{ width: frameW * scale, height: frameH * scale }} className="shrink-0">
          <div
            style={{ width: frameW, height: frameH, transform: `scale(${scale})`, transformOrigin: 'top left' }}
            className="relative select-none"
            aria-label="Предпросмотр экрана устройства"
            role="img"
          >
            {/* Корпус телефона: скруглённая рамка, вырез камеры, навигационная панель.
                Цвета корпуса — **фиксированные тёмные** (не токены `gray-*`, которые инвертируются
                темой панели: в тёмной теме `border-gray-800`/`bg-gray-900` становились светлыми и
                корпус «белел»). Корпус — макет устройства, а не UI панели.
                Вырез камеры поворачивается вместе с корпусом: в портрете — сверху по центру,
                в альбоме — у левого края (как на реальном повёрнутом устройстве). */}
            <div className="absolute inset-0 rounded-[1.6rem] border-[7px] border-[#1f2937] bg-[#111827] shadow-xl">
              {orientation === 'LANDSCAPE' ? (
                <div className="absolute left-1.5 top-1/2 z-20 h-16 w-3 -translate-y-1/2 rounded-full bg-[#111827]" />
              ) : (
                <div className="absolute left-1/2 top-1.5 z-20 h-3 w-16 -translate-x-1/2 rounded-full bg-[#111827]" />
              )}
              <div className="absolute inset-0 overflow-hidden rounded-[1.05rem]">
                <ScreenBody
                  state={state}
                  mode={mode}
                  isLight={isLight}
                  screenBg={screenBg}
                  screenFg={screenFg}
                  gridApps={gridApps}
                  bottomApps={bottomApps}
                  orientation={orientation}
                  onSelectApp={setSelectedApp}
                />
                {selectedApp && (
                  <AppHint app={selectedApp} onClose={() => setSelectedApp(null)} />
                )}
                {state.adminLockBanner && mode === 'HOME' && (
                  <AdminLockBanner />
                )}
              </div>
              <NavBar isLight={isLight} kiosk={state.adminLockBanner} orientation={orientation} />
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

// ================= Переключатель режимов (иконки) =================

interface ModeSwitcherProps {
  mode: PreviewMode;
  onChange: (mode: PreviewMode) => void;
}

/**
 * Переключатель режима экрана — **только иконки** (текст в `aria-label`/`title`), чтобы не
 * занимать место в узком окне предпросмотра. Активный режим выделяется фоном и цветом.
 */
function ModeSwitcher({ mode, onChange }: ModeSwitcherProps) {
  return (
    <div
      role="group"
      aria-label="Режим экрана предпросмотра"
      className="flex rounded-lg bg-gray-100 p-1"
    >
      {MODE_LABELS.map((m) => {
        const Icon = m.icon;
        const active = mode === m.id;
        return (
          <button
            key={m.id}
            type="button"
            onClick={() => onChange(m.id)}
            aria-current={active ? 'true' : undefined}
            aria-label={m.label}
            title={m.label}
            className={`rounded-md p-1.5 transition-colors ${
              active ? 'bg-surface text-indigo-700 shadow-sm dark:text-indigo-300' : 'text-gray-600'
            }`}
          >
            <Icon size={16} />
          </button>
        );
      })}
    </div>
  );
}

// ================= Переключатель ориентации =================

interface OrientationToggleProps {
  orientation: PreviewOrientation;
  onChange: (orientation: PreviewOrientation) => void;
}

/**
 * Переключатель ориентации корпуса — **только иконки** (портрет/альбом), текст в
 * `aria-label`/`title`. Кнопки-переключатели сообщают состояние через `aria-pressed`
 * (гайд `custom-button-actions`).
 */
function OrientationToggle({ orientation, onChange }: OrientationToggleProps) {
  const options: { id: PreviewOrientation; label: string; icon: typeof Smartphone }[] = [
    { id: 'PORTRAIT', label: 'Портрет', icon: Smartphone },
    { id: 'LANDSCAPE', label: 'Альбом', icon: RotateCcw },
  ];
  return (
    <div
      role="group"
      aria-label="Ориентация экрана предпросмотра"
      className="flex rounded-lg bg-gray-100 p-1"
    >
      {options.map((o) => {
        const Icon = o.icon;
        const active = orientation === o.id;
        return (
          <button
            key={o.id}
            type="button"
            onClick={() => onChange(o.id)}
            aria-pressed={active}
            aria-label={o.label}
            title={o.label}
            className={`rounded-md p-1.5 transition-colors ${
              active ? 'bg-surface text-indigo-700 shadow-sm dark:text-indigo-300' : 'text-gray-600'
            }`}
          >
            <Icon size={16} />
          </button>
        );
      })}
    </div>
  );
}

// ================= Тело экрана =================

interface ScreenBodyProps {
  state: ConfigPreviewState;
  mode: PreviewMode;
  isLight: boolean;
  screenBg: string;
  screenFg: string;
  gridApps: PreviewApp[];
  bottomApps: PreviewApp[];
  orientation: PreviewOrientation;
  onSelectApp: (app: PreviewApp) => void;
}

function ScreenBody({
  state,
  mode,
  isLight,
  screenBg,
  screenFg,
  gridApps,
  bottomApps,
  orientation,
  onSelectApp,
}: ScreenBodyProps) {
  const wallpaper = mode === 'LOCK' ? state.lockWallpaperUrl : state.wallpaperUrl;
  const landscape = orientation === 'LANDSCAPE';
  return (
    <div className="relative flex h-full w-full flex-col" style={{ background: screenBg, color: screenFg }}>
      {wallpaper && (
        <img
          src={wallpaper}
          alt=""
          className="absolute inset-0 h-full w-full object-cover"
          loading="lazy"
        />
      )}
      {/* Затемняющая подложка под текст, если стоит картинка. */}
      {wallpaper && <div className="absolute inset-0 bg-black/35" />}
      <div className="relative z-10 flex h-full flex-col">
        {state.statusBar.visible && <StatusBar state={state} isLight={isLight} />}
        {/* Резервируем место под навигационную панель, которая нарисована поверх контента
            (`NavBar` — absolute у нижнего края корпуса). Иначе нижний ряд ярлыков («поместить
            в нижний ряд») заезжал под кнопки навигации. В портрете панель горизонтальная снизу —
            отступ снизу; в альбоме она вертикальным рельсом справа — отступ справа.
            Величина — в «дизайн-px» (внутри корпуса `px` = дизайн-пиксели, см. `SCREEN_SIZE`):
            `pb-6`/`pr-6` ≈ 24, что перекрывает полосу навигации (~24) и рельс (~20). Проценты здесь
            не годятся: `padding-%` в CSS считается от **ширины** контейнера, а не от высоты. */}
        <div className={`min-h-0 flex-1 overflow-hidden ${landscape ? 'pr-6' : 'pb-6'}`}>
          {mode === 'LOCK' ? (
            <LockScreen state={state} />
          ) : mode === 'QUICK' ? (
            <QuickSettings state={state} />
          ) : state.layout === 'KIOSK_APP' ? (
            <KioskAppScreen packageName={state.kioskAppPackage} />
          ) : (
            <HomeScreen
              state={state}
              apps={gridApps}
              bottomApps={bottomApps}
              orientation={orientation}
              onSelectApp={onSelectApp}
            />
          )}
        </div>
      </div>
    </div>
  );
}


// ================= Статус-бар =================

function StatusBar({ state, isLight }: { state: ConfigPreviewState; isLight: boolean }) {
  const { statusBar } = state;
  // Цвет текста зависит от темы **Android** в предпросмотре, а не от темы панели,
  // поэтому фиксированный тёмный, а не токен `gray-*` (тот инвертируется темой панели).
  const text = isLight ? 'text-[#1f2937]' : 'text-white/90';
  return (
    <div className={`flex items-center justify-between px-3 pb-0.5 pt-2 text-[9px] font-medium ${text}`}>
      <span>9:41</span>
      <div className="flex items-center gap-1">
        {statusBar.wifi === 'on' ? <Wifi size={11} /> : <WifiOff size={11} className="opacity-35" />}
        {statusBar.bluetooth === 'on' ? (
          <Bluetooth size={11} />
        ) : (
          <BluetoothOff size={11} className="opacity-35" />
        )}
        {statusBar.mobileData === 'on' ? (
          <Signal size={11} />
        ) : (
          <SignalZero size={11} className="opacity-35" />
        )}
        {statusBar.gps === 'on' ? <MapPin size={11} /> : <MapPinOff size={11} className="opacity-35" />}
        <span className="text-[8px]">{statusBar.battery}%</span>
        <Battery size={11} />
      </div>
    </div>
  );
}

// ================= Рабочий стол / киоск-лаунчер =================

interface HomeScreenProps {
  state: ConfigPreviewState;
  /** Приложения основной сетки (без нижнего ряда). */
  apps: PreviewApp[];
  /** Приложения нижнего ряда (`bottom`) — отдельная строка у нижнего края. */
  bottomApps: PreviewApp[];
  orientation: PreviewOrientation;
  onSelectApp: (app: PreviewApp) => void;
}

function HomeScreen({ state, apps, bottomApps, orientation, onSelectApp }: HomeScreenProps) {
  // В альбоме экран низкий — больше колонок, меньше подписи; всё, что не влезло, прокручивается.
  const landscape = orientation === 'LANDSCAPE';
  const columns = landscape ? 6 : 4;
  const labelSize = landscape ? 'text-[8px]' : 'text-[9px]';
  const empty = apps.length === 0 && bottomApps.length === 0;
  return (
    <div className="flex h-full min-h-0 flex-col px-3 pt-2">
      {state.headerTitle && (
        <p className="mb-1.5 shrink-0 text-center text-[11px] font-semibold opacity-90">{state.headerTitle}</p>
      )}
      {empty ? (
        <div className="flex flex-1 items-center justify-center px-3 text-center text-[11px] opacity-60">
          {state.runDefaultLauncher
            ? 'Показан системный лаунчер устройства (лаунчер MDM не назначен домашним).'
            : 'В конфигурацию не добавлено ни одного приложения.'}
        </div>
      ) : (
        <div
          className="grid min-h-0 flex-1 content-start gap-x-1 gap-y-2 overflow-y-auto pb-2"
          style={{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }}
        >
          {apps.map((app) => (
            <AppTile
              key={app.id}
              app={app}
              iconScale={state.iconScale}
              labelSize={labelSize}
              onSelect={onSelectApp}
            />
          ))}
        </div>
      )}
      {/* Нижний ряд ярлыков (`bottom`) — как `activity_bottom_layout` клиента: отдельная строка
          у нижнего края экрана. Клиент задаёт его тем же `GridLayoutManager`, что и основную сетку
          (`MainActivity`: `min(bottomAppCount, spanCount)` колонок), поэтому ширина ячейки нижнего
          ряда равна ширине ячейки основной сетки (`columns`), а не растягивается на весь экран:
          иначе один ярлык занимал бы половину экрана. Ярлыки встают в первые ячейки (слева). */}
      {bottomApps.length > 0 && (
        <div
          className="grid shrink-0 content-start gap-x-1 pt-1"
          style={{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }}
        >
          {bottomApps.map((app) => (
            <AppTile
              key={app.id}
              app={app}
              iconScale={state.iconScale}
              labelSize={labelSize}
              onSelect={onSelectApp}
            />
          ))}
        </div>
      )}
    </div>
  );
}

interface AppTileProps {
  app: PreviewApp;
  iconScale: number;
  labelSize: string;
  onSelect: (app: PreviewApp) => void;
}

/**
 * Ярлык приложения в сетке предпросмотра. Размер иконки считается **соразмерно ячейке**
 * (`APP_ICON_CELL_RATIO` × `iconScale`, как у клиента `app_icon_size`/`app_list_item_size`):
 * `width: 100%` берётся от ширины grid-ячейки (кнопка — grid-элемент), поэтому при
 * «Размер иконок = Большие» иконки растут внутри своих ячеек и **не наезжают** друг на друга.
 * Кнопка несёт доступное имя (`aria-label` по названию приложения — гайд `form-factor-adaptation`).
 */
function AppTile({ app, iconScale, labelSize, onSelect }: AppTileProps) {
  const iconSize = `calc(100% * ${(APP_ICON_CELL_RATIO * iconScale).toFixed(3)})`;
  return (
    <button
      type="button"
      onClick={() => onSelect(app)}
      aria-label={app.name}
      title={app.name}
      className="flex flex-col items-center gap-0.5 focus:outline-none"
    >
      <span
        className="flex aspect-square items-center justify-center overflow-hidden rounded-xl bg-white/15 backdrop-blur"
        style={{ width: iconSize, maxWidth: '100%' }}
      >
        {app.iconUrl ? (
          <img src={app.iconUrl} alt="" className="h-full w-full object-cover" />
        ) : (
          <span className="font-semibold text-white/90">{app.iconText}</span>
        )}
      </span>
      <span className={`line-clamp-1 w-full text-center ${labelSize} leading-tight opacity-85`}>
        {app.name}
      </span>
    </button>
  );
}

// ================= Single-app киоск =================

function KioskAppScreen({ packageName }: { packageName: string | null }) {
  return (
    <div className="flex h-full flex-col items-center justify-center gap-2 px-6 text-center">
      <Smartphone size={34} className="opacity-70" />
      <p className="text-[13px] font-semibold">Приложение в полноэкранном киоске</p>
      <p className="break-all text-[11px] opacity-70">{packageName ?? 'mainApp'}</p>
      <p className="mt-1 text-[10px] opacity-55">
        Кнопка «Домой» и шторка уведомлений скрыты политикой киоска.
      </p>
    </div>
  );
}

// ================= Экран блокировки =================

function LockScreen({ state }: { state: ConfigPreviewState }) {
  return (
    <div className="flex h-full flex-col items-center justify-between px-6 pb-8 pt-10 text-center">
      <div className="flex flex-col items-center gap-1 text-white">
        <span className="text-[42px] font-light leading-none">9:41</span>
        <span className="text-[12px] opacity-80">Понедельник, 1 января</span>
      </div>
      {state.lockText && (
        <p className="rounded-lg bg-black/40 px-3 py-2 text-[11px] leading-snug text-white/90">
          {state.lockText}
        </p>
      )}
      <div className="flex flex-col items-center gap-1.5 text-[10px] text-white/75">
        {state.keyguardDisabled.length > 0 && (
          <span className="rounded-full bg-black/40 px-2.5 py-1">
            Ограничено: {state.keyguardDisabled.length} функций экрана блокировки
          </span>
        )}
        <span className="flex items-center gap-1.5">
          <Lock size={12} />
          {state.wallpaperChangeMode === 'NONE' || state.wallpaperChangeMode === 'HOME'
            ? 'Обои не переопределяются'
            : 'Заставка задана конфигурацией'}
        </span>
        <span className="flex items-center gap-1.5">
          {state.notificationsHidden ? <BellOff size={12} /> : <Bell size={12} />}
          {state.notificationsHidden ? 'Уведомления скрыты киоском' : 'Уведомления разрешены'}
        </span>
      </div>
    </div>
  );
}



// ================= Шторка быстрых настроек =================

const TILE_ICON: Record<string, typeof Wifi> = {
  wifi: Wifi,
  bluetooth: Bluetooth,
  data: Signal,
  airplane: Plane,
  camera: Camera,
  screenshot: Smartphone,
};

const TILE_ICON_OFF: Record<string, typeof Wifi> = {
  wifi: WifiOff,
  bluetooth: BluetoothOff,
  data: SignalZero,
  airplane: PlaneTakeoff,
  camera: CameraOff,
  screenshot: Smartphone,
};

function QuickSettings({ state }: { state: ConfigPreviewState }) {
  return (
    <div className="flex h-full flex-col gap-2 px-4 pt-3">
      <p className="text-[11px] font-semibold uppercase tracking-wide opacity-60">
        Быстрые настройки
      </p>
      <div className="grid grid-cols-3 gap-2">
        {state.quickTiles.map((tile) => (
          <QuickTile key={tile.key} tile={tile} />
        ))}
      </div>
      {state.unlistedAppsBlocked && (
        <p className="mt-2 rounded-lg bg-amber-500/15 px-2.5 py-1.5 text-[10px] text-amber-200">
          Запуск приложений вне списка запрещён — пользователь вернётся на лаунчер.
        </p>
      )}
    </div>
  );
}

function QuickTile({ tile }: { tile: PreviewQuickTile }) {
  const Icon =
    tile.state === 'off' || tile.state === 'locked'
      ? TILE_ICON_OFF[tile.key] ?? Wifi
      : TILE_ICON[tile.key] ?? Wifi;
  const bg =
    tile.state === 'locked'
      ? 'bg-white/5 border border-white/15'
      : tile.state === 'on'
        ? 'bg-indigo-500/80'
        : 'bg-white/10';
  return (
    <div
      className={`flex flex-col items-center gap-1 rounded-xl px-1.5 py-2 text-center ${bg}`}
      title={tile.reason ?? tile.label}
    >
      <Icon size={16} className={tile.state === 'locked' ? 'opacity-40' : 'text-white'} />
      <span className="line-clamp-2 text-[9px] leading-tight text-white/85">{tile.label}</span>
      {tile.state === 'locked' && <Lock size={9} className="text-amber-300" />}
    </div>
  );
}

// ================= Навигационная панель =================

/**
 * Навигационная панель эмулятора. **Поворачивается вместе с корпусом**, как на реальном
 * устройстве: в портрете — горизонтальная полоса у нижнего края (назад · домой · недавние),
 * в альбоме — **вертикальный рельс у правого края** (иконки развёрнуты на 90°). Индикатор
 * киоска (тонкая полоска) переезжает в альбоме на правый край.
 */
function NavBar({ isLight, kiosk, orientation }: { isLight: boolean; kiosk: boolean; orientation: PreviewOrientation }) {
  const landscape = orientation === 'LANDSCAPE';
  if (kiosk) {
    return landscape ? (
      <div className="absolute bottom-0 right-0 top-0 z-20 flex items-center justify-end pr-1.5">
        <span className="h-24 w-1 rounded-full bg-white/40" />
      </div>
    ) : (
      <div className="absolute bottom-0 left-0 right-0 z-20 flex justify-center pb-1.5">
        <span className="h-1 w-24 rounded-full bg-white/40" />
      </div>
    );
  }
  // Цвета навигационной панели зависят от темы **Android** в предпросмотре (не от темы панели):
  // для светлой темы Android — фиксированный тёмно-серый, а не токен `gray-*`
  // (токен инвертировался бы темой панели и в тёмной теме становился светлым).
  const color = isLight ? 'bg-[#374151]/70' : 'bg-white/55';
  const border = isLight ? 'border-[#374151]/70' : 'border-white/60';
  if (landscape) {
    // Вертикальный рельс: иконки развёрнуты (rotate-90), порядок сверху вниз — как у клиента.
    return (
      <div className="absolute bottom-0 right-0 top-0 z-20 flex w-5 flex-col items-center justify-center gap-8 pr-0.5">
        <span className={`h-3.5 w-3.5 rotate-90 rounded-sm border-2 ${border}`} />
        <span className={`h-3 w-3 rotate-90 rounded-sm ${color}`} />
        <span className={`h-3.5 w-3.5 rotate-[135deg] rounded-sm border-2 ${border}`} />
      </div>
    );
  }
  return (
    <div className="absolute bottom-0 left-0 right-0 z-20 flex items-center justify-center gap-10 pb-2">
      <span className={`h-3.5 w-3.5 rounded-full border-2 ${border}`} />
      <span className={`h-3 w-3 rounded-sm ${color}`} />
      <span className={`h-3.5 w-3.5 rotate-45 rounded-sm border-2 ${border}`} />
    </div>
  );
}

// ================= Подсказка по приложению =================

/**
 * Подсказка по приложению (по клику на ярлык). Панель — **фиксированно тёмная**
 * (`bg-[#0f172a]`), а не токен серии `gray-*`: токены серой шкалы в этом проекте
 * инвертируются темой (`--color-gray-900` в `.dark` = `#f8fafc`), поэтому `bg-gray-900/95`
 * в тёмной теме становился почти белым — а текст здесь белый (`text-white`), и описания
 * становились невидимыми («белым по белому»). Фиксированный тёмный фон читается в любой
 * теме панели и не зависит от темы Android в предпросмотре.
 */
function AppHint({ app, onClose }: { app: PreviewApp; onClose: () => void }) {
  return (
    <div className="absolute inset-x-3 bottom-14 z-30 rounded-xl bg-[#0f172a]/95 p-3 text-white shadow-lg ring-1 ring-white/10">
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <p className="truncate text-[12px] font-semibold">{app.name}</p>
          <p className="break-all text-[10px] text-white/60">{app.id}</p>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Закрыть подсказку"
          className="shrink-0 text-white/60 hover:text-white"
        >
          <X size={14} />
        </button>
      </div>
      <dl className="mt-2 space-y-1 text-[10px] text-white/80">
        <div className="flex justify-between gap-2">
          <dt className="text-white/50">Ярлык</dt>
          <dd>{app.showIcon ? 'показан' : 'скрыт'}</dd>
        </div>
        <div className="flex justify-between gap-2">
          <dt className="text-white/50">На устройстве</dt>
          <dd>{app.visible ? 'доступно' : 'скрыто (setApplicationHidden)'}</dd>
        </div>
        <div className="flex justify-between gap-2">
          <dt className="text-white/50">Автозапуск</dt>
          <dd>{app.runAtBoot ? 'при загрузке' : 'нет'}</dd>
        </div>
      </dl>
    </div>
  );
}

// ================= Баннер киоска =================

function AdminLockBanner() {
  return (
    <div className="absolute inset-x-0 top-8 z-20 flex items-center justify-center gap-1.5 bg-amber-500/90 px-3 py-1 text-[10px] font-medium text-amber-950">
      <Lock size={11} />
      Экран под управлением администратора
    </div>
  );
}
