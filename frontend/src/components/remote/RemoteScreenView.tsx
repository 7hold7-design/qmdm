import { useRef, useState, type KeyboardEvent, type PointerEvent } from 'react';
import { Loader2, Monitor, MousePointerClick } from 'lucide-react';
import { useRemoteStream } from '../../hooks/useRemoteStream';
import {
  dragMessage,
  keyMessage,
  tapMessage,
  textMessage,
  KEY_ACTION,
  DEFAULT_DRAG_MS,
  type KeyAction,
} from './remoteControlProtocol';
import { onEnterSubmit } from '../../utils/keyboard';

/**
 * Экран устройства и управление им (G10).
 *
 * <p><b>Координаты нормируются</b> (`clientX / rect.width`): экран устройства (1080×2400) и
 * окно панели различаются в разы, поэтому «пиксель в панели» не равен «пикселю на устройстве».
 * Ошибка здесь означала бы жесты «мимо» — в том числе по случайным кнопкам.
 *
 * <p><b>Протаскивание распознаётся по движению</b> (порог ~8 px): короткое нажатие — это тап
 * (одно касание), движение — один атомарный жест «от точки к точке». Так панель не отправляет
 * поток «точек перетаскивания», которые устройство выполнило бы как отдельные тапы.
 *
 * <p><b>Ввод текста не логируется.</b> Значение читается из поля и уходит на устройство;
 * в консоль/логи оно не попадает никогда (`04-security-mdm.md` §1.2).
 */
export interface RemoteScreenViewProps {
  sessionId: number | null;
  enabled: boolean;
  /** Право на ввод (роль ADMIN). Без него экран доступен только для просмотра. */
  canInject: boolean;
  onStreamClosed?: (reason: string) => void;
}

/** Порог движения (px), после которого нажатие считается протаскиванием. */
const DRAG_THRESHOLD_PX = 8;

export default function RemoteScreenView({
  sessionId,
  enabled,
  canInject,
  onStreamClosed,
}: RemoteScreenViewProps) {
  const { state, sendInput } = useRemoteStream({ sessionId, enabled, canInject, onClosed: onStreamClosed });
  const screenRef = useRef<HTMLDivElement | null>(null);
  /** Точка начала нажатия и признак «это уже протаскивание» — на время одного жеста. */
  const pointerRef = useRef<{ x: number; y: number; dragging: boolean } | null>(null);
  const [text, setText] = useState('');

  // Смена сессии должна очищать поле ввода («чужой» текст не уходит на другое устройство).
  // Для этого компонент монтируется заново с `key={session.id}` на стороне родителя —
  // так состояние сбрасывается браузером/React, без эффекта и лишнего рендера.

  /** Нормирует точку указателя в диапазон 0..1 по рамке изображения. */
  const normalize = (event: PointerEvent<HTMLDivElement>): { x: number; y: number } | null => {
    const element = screenRef.current;
    if (!element) return null;
    const rect = element.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return null;
    return {
      x: (event.clientX - rect.left) / rect.width,
      y: (event.clientY - rect.top) / rect.height,
    };
  };

  const handlePointerDown = (event: PointerEvent<HTMLDivElement>) => {
    // Только основная кнопка: правая/средняя — это не касание по экрану телефона.
    if (event.button !== 0 || !canInject) return;
    const point = normalize(event);
    if (!point) return;
    pointerRef.current = { x: point.x, y: point.y, dragging: false };
  };

  const handlePointerMove = (event: PointerEvent<HTMLDivElement>) => {
    const start = pointerRef.current;
    if (!start || !canInject) return;
    const point = normalize(event);
    if (!point) return;
    const rect = screenRef.current?.getBoundingClientRect();
    if (!rect) return;
    const movedPx = Math.hypot((point.x - start.x) * rect.width, (point.y - start.y) * rect.height);
    if (movedPx >= DRAG_THRESHOLD_PX) {
      // Отмечаем, что это протаскивание, но сообщение НЕ отправляем: жест уйдёт целиком
      // на `pointerup`, когда станет известна конечная точка.
      start.dragging = true;
    }
  };

  const handlePointerUp = (event: PointerEvent<HTMLDivElement>) => {
    const start = pointerRef.current;
    pointerRef.current = null;
    if (!start || !canInject) return;
    const point = normalize(event);
    if (!point) return;

    if (start.dragging) {
      sendInput(dragMessage(start.x, start.y, point.x, point.y, DEFAULT_DRAG_MS));
    } else {
      sendInput(tapMessage(point.x, point.y));
    }
  };

  /** Отмена жеста (палец ушёл за пределы / жест перехвачен системой). */
  const handlePointerCancel = () => {
    pointerRef.current = null;
  };

  const handleKey = (action: KeyAction) => {
    sendInput(keyMessage(action));
  };

  const handleSendText = () => {
    if (!text) return;
    sendInput(textMessage(text));
    setText('');
  };

  const handleTextKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    // IME-safe Enter (проверка `isComposing`), иначе отправка срабатывала бы на полуслове.
    onEnterSubmit(event, handleSendText);
  };

  const statusLabel: Record<string, string> = {
    idle: 'Не подключено',
    connecting: 'Подключение…',
    streaming: 'В эфире',
    closed: 'Сессия завершена',
    error: state.error ?? 'Ошибка потока',
  };

  return (
    <div className="space-y-3">
      <div className="relative bg-gray-900 dark:bg-black rounded-lg overflow-hidden flex items-center justify-center min-h-[240px]">
        {state.frameUrl ? (
          <div
            ref={screenRef}
            className={`relative select-none ${canInject ? 'cursor-crosshair touch-none' : 'cursor-default'}`}
            onPointerDown={handlePointerDown}
            onPointerMove={handlePointerMove}
            onPointerUp={handlePointerUp}
            onPointerCancel={handlePointerCancel}
            onPointerLeave={handlePointerCancel}
          >
            <img
              src={state.frameUrl}
              alt="Экран устройства"
              draggable={false}
              className="max-h-[70vh] w-auto block"
            />
          </div>
        ) : (
          <div className="flex flex-col items-center gap-2 text-gray-400 py-10">
            {state.status === 'connecting' ? (
              <Loader2 className="h-6 w-6 animate-spin" />
            ) : (
              <Monitor className="h-6 w-6" />
            )}
            <span className="text-sm">{statusLabel[state.status] ?? state.status}</span>
          </div>
        )}

        {state.frameUrl ? (
          <span className="absolute top-2 left-2 text-xs px-2 py-0.5 rounded bg-black/60 text-white">
            {statusLabel[state.status] ?? state.status} · кадров: {state.framesReceived}
          </span>
        ) : null}
      </div>

      {canInject ? (
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => handleKey(KEY_ACTION.back)}
            className="px-3 py-1.5 text-sm rounded-lg border border-gray-200 bg-gray-50 hover:bg-gray-100"
          >
            Назад
          </button>
          <button
            type="button"
            onClick={() => handleKey(KEY_ACTION.home)}
            className="px-3 py-1.5 text-sm rounded-lg border border-gray-200 bg-gray-50 hover:bg-gray-100"
          >
            Домой
          </button>
          <button
            type="button"
            onClick={() => handleKey(KEY_ACTION.recents)}
            className="px-3 py-1.5 text-sm rounded-lg border border-gray-200 bg-gray-50 hover:bg-gray-100"
          >
            Недавние
          </button>
          <button
            type="button"
            onClick={() => handleKey(KEY_ACTION.notifications)}
            className="px-3 py-1.5 text-sm rounded-lg border border-gray-200 bg-gray-50 hover:bg-gray-100"
          >
            Шторка
          </button>
          <div className="flex items-center gap-2 ml-auto">
            <input
              type="text"
              value={text}
              onChange={(e) => setText(e.target.value)}
              onKeyDown={handleTextKeyDown}
              placeholder="Текст в поле на устройстве"
              className="px-3 py-1.5 text-sm rounded-lg border border-gray-200 focus:outline-none focus:ring-2 focus:ring-indigo-500"
            />
            <button
              type="button"
              onClick={handleSendText}
              disabled={!text}
              className="px-3 py-1.5 text-sm rounded-lg bg-indigo-600 text-white hover:bg-indigo-700
                         disabled:opacity-50 disabled:cursor-not-allowed"
            >
              Отправить
            </button>
          </div>
        </div>
      ) : (
        <p className="text-xs text-gray-500 flex items-center">
          <MousePointerClick className="h-3.5 w-3.5 mr-1" />
          Режим «только просмотр»: управление доступно роли «Администратор».
        </p>
      )}
    </div>
  );
}
