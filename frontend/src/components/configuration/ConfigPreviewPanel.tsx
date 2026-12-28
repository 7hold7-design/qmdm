import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { Maximize2, Moon, Minimize2, Smartphone, Sun } from 'lucide-react';
import DevicePreviewEmulator from './DevicePreviewEmulator';
import { useModalDialog } from '../../hooks/useModalDialog';
import type { ConfigPreviewState } from '../../utils/configPreview';

/**
 * Панель предпросмотра конфигурации — **плавающее схлопываемое окно** поверх содержимого
 * страницы (`position: fixed`). Раньше это была правая колонка 320 px, которая сужала форму и
 * «роняла» таблицы/карточки (`memory-bank/plan-config-preview-icons-floating.md` §2, факт F9).
 *
 * <p>Управление (гайд `drag`, `06-frontend-modern-web.md` §2/§3): окно перетаскивается **за
 * выделенный заголовок** (`pointerdown` только по нему — содержимое остаётся кликабельным),
 * позиция удерживается в границах вьюпорта единым `clampToViewport`, `Esc` сворачивает окно,
 * кнопка-переключатель сообщает состояние через `aria-pressed`, позиция и «свёрнутость»
 * сохраняются в `sessionStorage`. Панель — только представление: состояние приходит пропом `state`.
 */
interface ConfigPreviewPanelProps {
  state: ConfigPreviewState;
}

const POS_KEY = 'qmdm.preview.pos';
const COLLAPSED_KEY = 'qmdm.preview.collapsed';
const MARGIN = 12;
const WINDOW_W = 360;
const WINDOW_H = 560;

interface Pos {
  x: number;
  y: number;
}

function clampToViewport(x: number, y: number, w: number, h: number): Pos {
  const maxX = Math.max(MARGIN, window.innerWidth - w - MARGIN);
  const maxY = Math.max(MARGIN, window.innerHeight - h - MARGIN);
  return { x: Math.min(Math.max(MARGIN, x), maxX), y: Math.min(Math.max(MARGIN, y), maxY) };
}

function loadPos(): Pos {
  try {
    const raw = sessionStorage.getItem(POS_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<Pos>;
      if (typeof parsed.x === 'number' && typeof parsed.y === 'number') {
        return { x: parsed.x, y: parsed.y };
      }
    }
  } catch {
    /* ignore */
  }
  return { x: window.innerWidth - WINDOW_W - MARGIN, y: window.innerHeight - WINDOW_H - MARGIN };
}


export default function ConfigPreviewPanel({ state }: ConfigPreviewPanelProps) {
  const [androidTheme, setAndroidTheme] = useState<'light' | 'dark'>('dark');
  const [largeOpen, setLargeOpen] = useState(false);
  const [collapsed, setCollapsed] = useState(() => sessionStorage.getItem(COLLAPSED_KEY) === '1');
  const [pos, setPos] = useState<Pos>(loadPos);

  const windowRef = useRef<HTMLDivElement | null>(null);
  const handleRef = useRef<HTMLButtonElement | null>(null);
  const dragOffset = useRef<Pos>({ x: 0, y: 0 });
  const dragging = useRef(false);
  const titleId = useId();
  // Ориентация корпуса — общая для окна панели и окна «Открыть крупно» (выбор в одном месте
  // действует в обоих). `null` — следовать за конфигурацией.
  const [orientation, setOrientation] = useState<'PORTRAIT' | 'LANDSCAPE' | null>(null);

  const persistPos = useCallback((next: Pos) => {
    setPos(next);
    try {
      sessionStorage.setItem(POS_KEY, JSON.stringify(next));
    } catch {
      /* ignore */
    }
  }, []);

  const persistCollapsed = useCallback((value: boolean) => {
    setCollapsed(value);
    try {
      sessionStorage.setItem(COLLAPSED_KEY, value ? '1' : '0');
    } catch {
      /* ignore */
    }
  }, []);

  // Ре-клампинг при изменении размера вьюпорта (гайд `drag`).
  useEffect(() => {
    const onResize = () => {
      const rect = windowRef.current?.getBoundingClientRect();
      persistPos(clampToViewport(pos.x, pos.y, rect?.width ?? WINDOW_W, rect?.height ?? WINDOW_H));
    };
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, [pos.x, pos.y, persistPos]);

  // Esc сворачивает окно.
  useEffect(() => {
    if (collapsed) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') persistCollapsed(true);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [collapsed, persistCollapsed]);

  const onHandlePointerDown = (e: React.PointerEvent<HTMLButtonElement>) => {
    if (e.button !== 0) return;
    const rect = windowRef.current?.getBoundingClientRect();
    if (!rect) return;
    dragOffset.current = { x: e.clientX - rect.left, y: e.clientY - rect.top };
    dragging.current = false;
    handleRef.current?.setPointerCapture(e.pointerId);
  };

  const onHandlePointerMove = (e: React.PointerEvent<HTMLButtonElement>) => {
    if (!handleRef.current?.hasPointerCapture(e.pointerId)) return;
    dragging.current = true;
    const rect = windowRef.current?.getBoundingClientRect();
    const w = rect?.width ?? WINDOW_W;
    const h = rect?.height ?? WINDOW_H;
    persistPos(clampToViewport(e.clientX - dragOffset.current.x, e.clientY - dragOffset.current.y, w, h));
  };

  const onHandlePointerUp = (e: React.PointerEvent<HTMLButtonElement>) => {
    if (handleRef.current?.hasPointerCapture(e.pointerId)) {
      handleRef.current.releasePointerCapture(e.pointerId);
    }
    if (!dragging.current) persistCollapsed(!collapsed);
    dragging.current = false;
  };



  if (collapsed) {
    return (
      <button
        type="button"
        onClick={() => persistCollapsed(false)}
        aria-pressed={false}
        aria-label="Показать предпросмотр экрана устройства"
        title="Показать предпросмотр экрана устройства"
        style={{ left: pos.x, top: pos.y }}
        className="fixed z-50 flex items-center gap-2 rounded-full bg-indigo-600 px-4 py-2.5 text-sm font-medium text-white shadow-lg hover:bg-indigo-700"
      >
        <Smartphone size={16} />
        Предпросмотр
      </button>
    );
  }

  return (
    <div
      ref={windowRef}
      role="dialog"
      aria-label="Предпросмотр экрана устройства"
      style={{ left: pos.x, top: pos.y, ['--preview-top' as string]: `${pos.y}px` }}
      className="preview-float-window fixed z-50 flex w-[340px] max-w-[calc(100vw-24px)] flex-col rounded-xl border border-border bg-surface shadow-2xl"
    >
      <div className="flex shrink-0 items-center justify-between gap-2 rounded-t-xl border-b border-border px-3 py-2">
        <button
          ref={handleRef}
          type="button"
          onPointerDown={onHandlePointerDown}
          onPointerMove={onHandlePointerMove}
          onPointerUp={onHandlePointerUp}
          aria-label="Заголовок предпросмотра — перетащите мышью, клик сворачивает"
          title="Перетащите, чтобы переместить; клик — свернуть"
          className="drag-handle flex min-w-0 flex-1 items-center gap-2 text-left text-sm font-semibold text-gray-800"
        >
          <Smartphone size={15} className="shrink-0" />
          <span className="truncate">Предпросмотр экрана</span>
        </button>
        <div className="flex shrink-0 items-center gap-1">
          <button
            type="button"
            onClick={() => setAndroidTheme(androidTheme === 'dark' ? 'light' : 'dark')}
            aria-label={androidTheme === 'dark' ? 'Светлая тема предпросмотра' : 'Тёмная тема предпросмотра'}
            title="Тема Android в предпросмотре (не влияет на конфигурацию)"
            className="rounded-md p-1.5 text-gray-500 hover:bg-gray-100"
          >
            {androidTheme === 'dark' ? <Sun size={16} /> : <Moon size={16} />}
          </button>
          <button
            type="button"
            onClick={() => setLargeOpen(true)}
            aria-label="Открыть предпросмотр крупно"
            title="Открыть предпросмотр крупно"
            className="rounded-md p-1.5 text-gray-500 hover:bg-gray-100"
          >
            <Maximize2 size={16} />
          </button>
          <button
            type="button"
            onClick={() => persistCollapsed(true)}
            aria-label="Свернуть предпросмотр"
            title="Свернуть предпросмотр"
            className="rounded-md p-1.5 text-gray-500 hover:bg-gray-100"
          >
            <Minimize2 size={16} />
          </button>
        </div>
      </div>

      <div className="flex min-h-0 flex-1 flex-col p-3">
        <DevicePreviewEmulator
          state={state}
          androidTheme={androidTheme}
          orientationOverride={orientation}
          onOrientationChange={setOrientation}
        />
        <p className="mt-3 shrink-0 text-center text-[11px] text-gray-500">{describeLayout(state)}</p>
      </div>

      {largeOpen && (
        <LargePreviewDialog
          state={state}
          androidTheme={androidTheme}
          orientation={orientation}
          onOrientationChange={setOrientation}
          titleId={titleId}
          onClose={() => setLargeOpen(false)}
        />
      )}
    </div>
  );
}


/** Краткое описание раскладки — чтобы администратор понимал, что видит пользователь. */
function describeLayout(state: ConfigPreviewState): string {
  switch (state.layout) {
    case 'KIOSK_APP':
      return `Single-app киоск: ${state.kioskAppPackage ?? 'приложение'} на весь экран.`;
    case 'KIOSK_LAUNCHER':
      return 'Киоск на лаунчере MDM: сетка приложений без выхода.';
    default:
      return state.runDefaultLauncher
        ? 'Системный лаунчер устройства.'
        : 'Обычный режим: сетка разрешённых приложений.';
  }
}

interface LargePreviewDialogProps {
  state: ConfigPreviewState;
  androidTheme: 'light' | 'dark';
  orientation: 'PORTRAIT' | 'LANDSCAPE' | null;
  onOrientationChange: (orientation: 'PORTRAIT' | 'LANDSCAPE' | null) => void;
  titleId: string;
  onClose: () => void;
}

function LargePreviewDialog({ state, androidTheme, orientation, onOrientationChange, titleId, onClose }: LargePreviewDialogProps) {
  const dialogRef = useModalDialog(onClose, true, true);
  return (
    <dialog
      ref={dialogRef}
      closedby="any"
      aria-labelledby={titleId}
      className="modal-dialog is-card max-w-5xl w-[92vw]"
    >
      <h3 id={titleId} className="sr-only">
        Предпросмотр экрана устройства
      </h3>
      <div className="flex h-[85dvh] max-h-[900px] flex-col items-center gap-3 p-4">
        <DevicePreviewEmulator
          state={state}
          androidTheme={androidTheme}
          orientationOverride={orientation}
          onOrientationChange={onOrientationChange}
        />
        <p className="shrink-0 text-center text-[11px] text-gray-500">{describeLayout(state)}</p>
      </div>
    </dialog>
  );
}
