import type { DeviceLocation, DeviceTrackRange, TrackSelection } from '../types';

/**
 * Чистые функции для отображения трека геолокации.
 *
 * Все расчёты детерминированы относительно входных данных (`now` передаётся явно),
 * поэтому тестируемы и не зависят от текущего времени (правило чистоты React).
 */

/** Точка трека в формате Leaflet: [широта, долгота]. */
export type LatLng = [number, number];

/** Границы периода трека (epoch ms). Единый тип контракта — `types/index.ts`. */
export type TrackRange = DeviceTrackRange;

export type { TrackSelection };


export interface TrackBounds {
  minLat: number;
  maxLat: number;
  minLon: number;
  maxLon: number;
}

/** Пресет временного диапазона трека (часы). */
export interface TrackRangePreset {
  /** Ключ пресета (используется как значение селектора). */
  key: string;
  /** Подпись в UI. */
  label: string;
  /** Ширина диапазона в часах. */
  hours: number;
}

/** Пресеты диапазона для UI (от «часа назад» до «7 дней назад»). */
export const TRACK_RANGE_PRESETS: readonly TrackRangePreset[] = [
  { key: '1h', label: '1 час', hours: 1 },
  { key: '6h', label: '6 часов', hours: 6 },
  { key: '24h', label: '24 часа', hours: 24 },
  { key: '3d', label: '3 дня', hours: 72 },
  { key: '7d', label: '7 дней', hours: 168 },
] as const;

/**
 * Точки трека в порядке возрастания `ts` (устойчивая сортировка копии массива).
 * Бэкенд уже отдаёт `ts ASC`, но защищаемся от ручной подмены/кэша.
 */
export function sortTrackPoints(points: readonly DeviceLocation[]): DeviceLocation[] {
  return [...points].sort((a, b) => a.ts - b.ts);
}

/** Координаты для отрисовки ломаной трека. */
export function toLatLngs(points: readonly DeviceLocation[]): LatLng[] {
  return sortTrackPoints(points).map((p) => [p.lat, p.lon]);
}

/** Границы трека; null — точек нет (карту нельзя центрировать). */
export function getTrackBounds(points: readonly DeviceLocation[]): TrackBounds | null {
  if (points.length === 0) return null;
  let minLat = points[0].lat;
  let maxLat = points[0].lat;
  let minLon = points[0].lon;
  let maxLon = points[0].lon;

  for (const p of points) {
    if (p.lat < minLat) minLat = p.lat;
    if (p.lat > maxLat) maxLat = p.lat;
    if (p.lon < minLon) minLon = p.lon;
    if (p.lon > maxLon) maxLon = p.lon;
  }
  return { minLat, maxLat, minLon, maxLon };
}

/**
 * Разброс трека в метрах (по «диагонали» bounding box).
 * Приближение: 1° широты ≈ 111 320 м, 1° долготы ≈ 111 320·cos(lat).
 * Нужно, чтобы отличить «трек-точку» (устройство стоит) от реального перемещения.
 */
export function getTrackSpreadMeters(points: readonly DeviceLocation[]): number {
  const bounds = getTrackBounds(points);
  if (!bounds) return 0;
  const midLat = ((bounds.minLat + bounds.maxLat) / 2) * (Math.PI / 180);
  const dLat = (bounds.maxLat - bounds.minLat) * 111_320;
  const dLon = (bounds.maxLon - bounds.minLon) * 111_320 * Math.cos(midLat);
  return Math.sqrt(dLat * dLat + dLon * dLon);
}

/** Длина трека в метрах — сумма расстояний между соседними точками (формула гаверсинуса). */
export function getTrackLengthMeters(points: readonly DeviceLocation[]): number {
  const sorted = sortTrackPoints(points);
  let total = 0;
  for (let i = 1; i < sorted.length; i += 1) {
    total += haversineMeters(sorted[i - 1], sorted[i]);
  }
  return total;
}

/** Расстояние между двумя точками в метрах (гаверсинус). */
export function haversineMeters(a: DeviceLocation, b: DeviceLocation): number {
  const R = 6_371_000;
  const toRad = (deg: number) => (deg * Math.PI) / 180;
  const dLat = toRad(b.lat - a.lat);
  const dLon = toRad(b.lon - a.lon);
  const lat1 = toRad(a.lat);
  const lat2 = toRad(b.lat);
  const h =
    Math.sin(dLat / 2) ** 2 + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.asin(Math.min(1, Math.sqrt(h)));
}

/** Человекочитаемое расстояние: «350 м» / «2.4 км». */
export function formatDistance(meters: number): string {
  if (!Number.isFinite(meters) || meters < 0) return '—';
  if (meters < 1000) return `${Math.round(meters)} м`;
  return `${(meters / 1000).toFixed(1)} км`;
}

/** Человекочитаемая длительность по разнице меток времени (epoch ms). */
export function formatDuration(fromMs: number, toMs: number): string {
  if (!Number.isFinite(fromMs) || !Number.isFinite(toMs) || toMs <= fromMs) return '0 мин';
  const minutes = Math.floor((toMs - fromMs) / 60_000);
  if (minutes < 60) return `${minutes} мин`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) {
    const rest = minutes % 60;
    return rest > 0 ? `${hours} ч ${rest} мин` : `${hours} ч`;
  }
  const days = Math.floor(hours / 24);
  const restHours = hours % 24;
  return restHours > 0 ? `${days} д ${restHours} ч` : `${days} д`;
}

/** Ширина диапазона по умолчанию (часы) — сутки. */
export const DEFAULT_TRACK_HOURS = 24;

/** Ширина диапазона по умолчанию — селектор UI. */
export const DEFAULT_TRACK_SELECTION: TrackSelection = { kind: 'preset', hours: DEFAULT_TRACK_HOURS };

/**
 * Разворачивает выбор пользователя в абсолютные границы периода.
 *
 * Для пресета «последние N часов» используется `now` — функция вызывается **вне
 * рендера** (в `queryFn` React Query), поэтому компоненты остаются чистыми
 * (`react-hooks/purity`), а окно не «замерзает» при открытии страницы.
 */
export function resolveTrackRange(selection: TrackSelection, now: number): TrackRange {
  if (selection.kind === 'custom') {
    return { from: selection.from, to: selection.to };
  }
  return { from: now - selection.hours * 60 * 60 * 1000, to: now };
}

/**
 * Значения для полей `datetime-local` (формат `YYYY-MM-DDTHH:mm`) при заданном
 * выборе периода и опорном времени. Пустые строки, если опорного времени нет.
 */
export function trackRangeInputValues(
  selection: TrackSelection,
  anchor: number | null,
): { from: string; to: string } {
  if (anchor === null) return { from: '', to: '' };
  const range = resolveTrackRange(selection, anchor);
  return { from: toLocalInputValue(range.from), to: toLocalInputValue(range.to) };
}

/** Локальный формат `datetime-local` (YYYY-MM-DDTHH:mm) из epoch ms. */
export function toLocalInputValue(epochMs: number): string {
  const d = new Date(epochMs);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}` +
    `T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** Разбор `datetime-local` (локальная зона) в epoch ms; null — некорректное значение. */
export function parseLocalInputValue(raw: string): number | null {
  if (!raw) return null;
  const ms = new Date(raw).getTime();
  return Number.isFinite(ms) ? ms : null;
}
