/**
 * Протокол ввода удалённого управления (G10) — сторона панели.
 *
 * Формат зеркалит клиентский `RemoteControlProtocol` (`kz.qurity.mdm.launcher.remote`):
 * компактный JSON с полем `t` (тип) и **нормированными** координатами `0..1`
 * (`x`/`y`), потому что экраны разные (1080×2400 против планшета).
 *
 * Сообщения держатся в одном модуле не «для красоты»: расхождение формата проявилось бы
 * уже на устройстве — как жест «не туда», а не как ошибка в панели.
 */

/** Типы сообщений, которые панель отправляет устройству. */
export const INPUT_TYPE = {
  /** Одиночное касание. */
  down: 'down',
  /** Протаскивание: от точки к точке, одним атомарным жестом. */
  move: 'move',
  key: 'key',
  text: 'text',
} as const;

/** Системные клавиши (имена согласованы с клиентским `mapKeyAction`). */
export const KEY_ACTION = {
  back: 'back',
  home: 'home',
  recents: 'recents',
  notifications: 'notifications',
} as const;

export type KeyAction = (typeof KEY_ACTION)[keyof typeof KEY_ACTION];

/** Длительность протаскивания по умолчанию (мс) — как в клиентском протоколе. */
export const DEFAULT_DRAG_MS = 300;

/** Границы длительности жеста: зажаты и на клиенте, здесь — чтобы не слать заведомо лишнее. */
const MIN_DRAG_MS = 50;
const MAX_DRAG_MS = 5000;

const clamp01 = (value: number): number => Math.min(Math.max(value, 0), 1);

/**
 * Одиночное касание.
 *
 * `up` **не отправляется**: завершение касания обрабатывается на устройстве как no-op,
 * потому что жест выполняется на `down` (иначе получалось бы двойное нажатие).
 */
export const tapMessage = (x: number, y: number): string =>
  JSON.stringify({ t: INPUT_TYPE.down, x: clamp01(x), y: clamp01(y) });

/**
 * Протаскивание от точки к точке.
 *
 * Отправляется **одним** сообщением, а не потоком точек: панель шлёт ввод с частотой кадров
 * (~3/с), и «точки перетаскивания» выполнились бы на устройстве как отдельные **тапы** в
 * случайных местах экрана (то есть нажатие произвольных кнопок).
 */
export const dragMessage = (
  fromX: number,
  fromY: number,
  toX: number,
  toY: number,
  durationMs: number = DEFAULT_DRAG_MS,
): string =>
  JSON.stringify({
    t: INPUT_TYPE.move,
    x: clamp01(fromX),
    y: clamp01(fromY),
    toX: clamp01(toX),
    toY: clamp01(toY),
    d: Math.min(Math.max(durationMs, MIN_DRAG_MS), MAX_DRAG_MS),
  });

/** Системная клавиша (назад/домой/недавние/шторка). */
export const keyMessage = (action: KeyAction): string =>
  JSON.stringify({ t: INPUT_TYPE.key, action });

/**
 * Ввод текста. Содержимое **никогда не логируется** (`04-security-mdm.md` §1.2) —
 * ни на клиенте, ни в панели.
 */
export const textMessage = (text: string): string =>
  JSON.stringify({ t: INPUT_TYPE.text, v: text ?? '' });
