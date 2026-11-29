import type {
  Feature,
  FeatureCollection,
  LineString,
  Point,
} from 'geojson';
import type { DeviceLocation, DeviceTrackRange, SnappedTrackRun, TrackSelection } from '../types';

/**
 * Чистые функции для отображения трека геолокации.
 *
 * Все расчёты детерминированы относительно входных данных (`now` передаётся явно),
 * поэтому тестируемы и не зависят от текущего времени (правило чистоты React).
 */

/**
 * Точка трека в формате **GeoJSON/MapLibre**: `[долгота (lon), широта (lat)]`.
 *
 * Внимание к порядку: Leaflet работал с `[lat, lng]`, MapLibre — с `[lng, lat]`.
 * Инверсия — типовая ошибка при таком переходе, поэтому имя типа (`LngLat`)
 * и функции (`toLngLats`) явно говорят о порядке составляющих.
 */
export type LngLat = [number, number];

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

/** Координаты для отрисовки ломаной трека (порядок GeoJSON: `[lon, lat]`). */
export function toLngLats(points: readonly DeviceLocation[]): LngLat[] {
  return sortTrackPoints(points).map((p) => [p.lon, p.lat]);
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

// ============================================================================
// Подготовка трека к отображению: учёт разброса GPS, разрывы, скорости.
// ============================================================================
//
// Зачем это нужно. Сырые точки — «как есть» с устройства: GPS-шум даёт «клубок»
// зигзагов, когда устройство стоит; пропуски выгрузки превращаются в прямую
// линию, которой не было; единичные ошибки фикса дают «телепорты». Функции ниже —
// чистая, детерминированная подготовка **представления** трека. Исходные данные
// они не подменяют: администратор видит, что именно применено (тумблеры в
// `DeviceTrackPanel` и легенда `TrackLegend`).

/** Пороги подготовки трека. Все значения — «представление», а не измерение. */
export interface TrackProcessingOptions {
  /** Переход быстрее этой скорости считается недостоверным (км/ч). */
  maxSpeedKmh?: number;
  /** Разрыв: между точками прошло больше времени (мс). */
  maxGapMs?: number;
  /** Разрыв: соседние точки дальше этого расстояния (м). */
  maxGapMeters?: number;
  /** Радиус «стоянки» (м): точки в его пределах — одно место. */
  stopRadiusM?: number;
  /** Минимальная длительность стоянки (мс). */
  stopMinDurationMs?: number;
  /** Допуск сглаживания Дугласа–Пекера (м). */
  simplifyToleranceM?: number;
}

/**
 * Значения по умолчанию. Обоснование порогов:
 *  * `200 км/ч` — выше любого разумного перемещения по дорогам, но заметно выше
 *    городских ошибок фикса GPS;
 *  * `10 мин` / `3000 м` — типичный пропуск выгрузки (клиент шлёт раз в минуту);
 *  * `40 м` / `3 мин` — «одно место»: машина у склада или устройство на зарядке;
 *  * `4 м` — ниже точности бытового GPS, поэтому форма маршрута не искажается.
 */
export const DEFAULT_TRACK_OPTIONS: Required<TrackProcessingOptions> = {
  maxSpeedKmh: 200,
  maxGapMs: 10 * 60 * 1000,
  maxGapMeters: 3000,
  stopRadiusM: 40,
  stopMinDurationMs: 3 * 60 * 1000,
  simplifyToleranceM: 4,
};

/** Полоса скоростей: единый источник и для карты (цвет линии), и для легенды. */
export interface SpeedBand {
  /** Нижняя граница полосы (км/ч). */
  minKmh: number;
  /** Подпись в легенде. */
  label: string;
  /** Цвет линии. Тёмные тона — контраст ≥ 3:1 к светлым тайлам (WCAG 1.4.11). */
  color: string;
}

export const SPEED_BANDS: readonly SpeedBand[] = [
  { minKmh: 0, label: '0–20 км/ч', color: '#1d4ed8' },
  { minKmh: 20, label: '20–40 км/ч', color: '#0891b2' },
  { minKmh: 40, label: '40–60 км/ч', color: '#15803d' },
  { minKmh: 60, label: '60–90 км/ч', color: '#ca8a04' },
  { minKmh: 90, label: '90–120 км/ч', color: '#ea580c' },
  { minKmh: 120, label: '120+ км/ч', color: '#b91c1c' },
];

/** Цвет участка без данных/с недостоверным переходом (не «скорость»). */
export const GAP_COLOR = '#64748b';

/** Цвет сегмента по скорости (км/ч) — для легенды и подсказок. */
export function speedBandColor(speedKmh: number): string {
  let color = SPEED_BANDS[0].color;
  for (const band of SPEED_BANDS) {
    if (speedKmh >= band.minKmh) color = band.color;
  }
  return color;
}

function resolveOptions(options?: TrackProcessingOptions): Required<TrackProcessingOptions> {
  return { ...DEFAULT_TRACK_OPTIONS, ...(options ?? {}) };
}

/**
 * Скорость перехода между двумя точками (км/ч); 0 — время не изменилось. */
function legSpeedKmh(from: DeviceLocation, to: DeviceLocation): number {
  const dtMs = to.ts - from.ts;
  if (dtMs <= 0) return 0;
  return (haversineMeters(from, to) / dtMs) * 3_600_000 / 1_000;
}

/**
 * Медианная точность фиксов (м) — «насколько размазано» положение по треку.
 *
 * <p>Нужна, чтобы пороги отображения были соразмерны качеству данных: при точности ~100 м
 * (сетевые фиксы вместо GPS) «стоянка» радиусом 40 м не срабатывает — точки дрейфуют шире,
 * и стоящее устройство рисуется клубком, а «выбросом» такая точка не является (она не быстрее
 * 200 км/ч, поэтому фильтр телепортов её пропускает).
 *
 * <p>Медиана, а не среднее: единичные грубые фиксы (сотни метров) не должны сдвигать порог.
 * Возвращает `null`, если точность не сообщила ни одна точка (старые версии клиента).
 */
export function medianAccuracyMeters(points: readonly DeviceLocation[]): number | null {
  const values = points
    .map((point) => point.accuracy)
    .filter((value): value is number =>
      typeof value === 'number' && Number.isFinite(value) && value > 0)
    .sort((a, b) => a - b);
  if (values.length === 0) return null;
  const middle = values.length >> 1;
  return values.length % 2 === 1 ? values[middle] : (values[middle - 1] + values[middle]) / 2;
}

/**
 * Радиус «одного места» (стоянки) с поправкой на точность фиксов.
 *
 * <p>Базовые 40 м рассчитаны на GPS (5–15 м). Если данные грубее (сетевые фиксы, `accuracy`
 * около 100 м), тот же порог заставляет рисовать стояние клубком: точки дрейфуют на десятки
 * метров, хотя устройство стоит. Поэтому радиус растёт вместе с точностью (полторы медианы),
 * но **никогда не уменьшается** ниже базового — точные данные обрабатываются как раньше.
 */
export function accuracyScaledStopRadiusM(
  points: readonly DeviceLocation[],
  baseRadiusM: number,
): number {
  const median = medianAccuracyMeters(points);
  if (median == null) return baseRadiusM;
  return Math.max(baseRadiusM, median * 1.5);
}

/** Один сегмент трека между соседними точками (в порядке возрастания `ts`). */
export interface TrackSegment {
  from: DeviceLocation;
  to: DeviceLocation;
  distanceM: number;
  dtMs: number;
  /** Скорость на сегменте (км/ч); 0, если время не изменилось. */
  speedKmh: number;
  /**
   * `true` — достоверного пути между точками нет: пропуск выгрузки, слишком
   * большое расстояние или неправдоподобная скорость. Такой участок рисуется
   * штрихом и **не** участвует в «пройденном» и в статистике скоростей.
   */
  gap: boolean;
}

/** «Стоянка»: скопление точек в одном месте (устройство практически не двигалось). */
export interface TrackStop {
  lat: number;
  lon: number;
  fromTs: number;
  toTs: number;
  durationMs: number;
  /** Число точек в кластере (видно, насколько плотно выгружалась телеметрия). */
  points: number;
  /** Максимальное удаление точки кластера от центра (м) — и есть «разброс». */
  radiusM: number;
}

/** Результат подготовки трека: что рисовать на карте. */
export interface PreparedTrack {
  /** Точки для линии (после выбросов/стоянок/сглаживания), по возрастанию `ts`. */
  points: DeviceLocation[];
  /** Сегменты линии со скоростью и признаком разрыва. */
  segments: TrackSegment[];
  /** Стоянки (круги). */
  stops: TrackStop[];
  /** Сколько точек отброшено как недостоверные (для честной подписи в UI). */
  removedOutliers: number;
}

/**
 * Сегменты трека: расстояние, время, скорость и признак разрыва.
 *
 * Важно: разрыв — это **не** «медленный участок», а отсутствие достоверного пути,
 * поэтому он определяется по времени, расстоянию и скорости одновременно.
 *
 * @param bridgedTs метки времени удалённых точек (выбросов). Если между концами
 *   сегмента была удалённая точка, сегмент помечается разрывом: путь там неизвестен,
 *   и рисовать сплошную линию поверх выброшенных данных нельзя.
 */
export function trackSegments(
  points: readonly DeviceLocation[],
  options?: TrackProcessingOptions,
  bridgedTs?: readonly number[],
): TrackSegment[] {
  const o = resolveOptions(options);
  const sorted = sortTrackPoints(points);
  const segments: TrackSegment[] = [];
  const bridges = bridgedTs ?? [];

  for (let i = 1; i < sorted.length; i += 1) {
    const from = sorted[i - 1];
    const to = sorted[i];
    const distanceM = haversineMeters(from, to);
    const dtMs = to.ts - from.ts;
    const speedKmh = legSpeedKmh(from, to);
    // Одинаковая метка времени при разных координатах — тоже «дыра» в данных:
    // порядок таких точек произволен, путь по ним недостоверен.
    const duplicateTime = dtMs <= 0 && distanceM > 1;
    const bridged = bridges.some((ts) => ts > from.ts && ts < to.ts);
    const gap = duplicateTime
      || bridged
      || dtMs > o.maxGapMs
      || distanceM > o.maxGapMeters
      || speedKmh > o.maxSpeedKmh;
    segments.push({ from, to, distanceM, dtMs, speedKmh: gap ? 0 : speedKmh, gap });
  }

  return segments;
}

/**
 * Убирает «телепорты»: точки, до которых нельзя было доехать за прошедшее время
 * (единичные ошибки фикса GPS). Последняя точка сохраняется всегда — это текущее
 * положение устройства; недостоверность перехода к ней покажет признак `gap`.
 */
export function filterTrackOutliers(
  points: readonly DeviceLocation[],
  options?: TrackProcessingOptions,
): { points: DeviceLocation[]; removed: number; removedTs: number[] } {
  const o = resolveOptions(options);
  const sorted = sortTrackPoints(points);
  if (sorted.length <= 2) return { points: sorted, removed: 0, removedTs: [] };

  const kept: DeviceLocation[] = [sorted[0]];
  const removedTs: number[] = [];
  let removed = 0;

  for (let i = 1; i < sorted.length - 1; i += 1) {
    const previous = kept[kept.length - 1];
    const candidate = sorted[i];
    const dtMs = candidate.ts - previous.ts;
    const duplicateTime = dtMs <= 0 && haversineMeters(previous, candidate) > 1;
    if (duplicateTime || legSpeedKmh(previous, candidate) > o.maxSpeedKmh) {
      removed += 1;
      removedTs.push(candidate.ts);
      continue;
    }
    kept.push(candidate);
  }

  kept.push(sorted[sorted.length - 1]);
  return { points: kept, removed, removedTs };
}

/**
 * Схлопывает стоянки: точки, «топчущиеся» в пределах радиуса дольше заданного
 * времени, заменяются парой (вход и выход) — линия перестаёт рисовать клубок,
 * а место остаётся отмеченным отдельным кругом с длительностью и разбросом.
 */
export function collapseStationary(
  points: readonly DeviceLocation[],
  options?: TrackProcessingOptions,
): { points: DeviceLocation[]; stops: TrackStop[] } {
  const o = resolveOptions(options);
  const sorted = sortTrackPoints(points);
  // Радиус «одного места» соразмеряем с качеством фиксов: при грубых сетевых фиксах (≈100 м)
  // базовые 40 м не срабатывают, и стоящее устройство рисуется клубком (см. accuracyScaledStopRadiusM).
  const stopRadiusM = accuracyScaledStopRadiusM(sorted, o.stopRadiusM);
  const kept: DeviceLocation[] = [];
  const stops: TrackStop[] = [];

  let i = 0;
  while (i < sorted.length) {
    // Центр кластера пересчитывается «на лету» как среднее: так кластер не
    // «уползает» вслед за медленным дрейфом GPS в одну сторону.
    let sumLat = sorted[i].lat;
    let sumLon = sorted[i].lon;
    let count = 1;
    let j = i + 1;

    while (j < sorted.length) {
      const center: DeviceLocation = {
        ...sorted[i],
        lat: sumLat / count,
        lon: sumLon / count,
      };
      if (haversineMeters(center, sorted[j]) > stopRadiusM) break;
      sumLat += sorted[j].lat;
      sumLon += sorted[j].lon;
      count += 1;
      j += 1;
    }

    const lastIdx = j - 1;
    const durationMs = sorted[lastIdx].ts - sorted[i].ts;

    if (count >= 2 && durationMs >= o.stopMinDurationMs) {
      const center: DeviceLocation = {
        ...sorted[i],
        lat: sumLat / count,
        lon: sumLon / count,
      };
      let radiusM = 0;
      for (let k = i; k <= lastIdx; k += 1) {
        const distance = haversineMeters(center, sorted[k]);
        if (distance > radiusM) radiusM = distance;
      }
      // Границы кластера сохраняем: линия входит в стоянку и выходит из неё.
      kept.push(sorted[i]);
      if (lastIdx !== i) kept.push(sorted[lastIdx]);
      stops.push({
        lat: center.lat,
        lon: center.lon,
        fromTs: sorted[i].ts,
        toTs: sorted[lastIdx].ts,
        durationMs,
        points: count,
        radiusM,
      });
      i = j;
      continue;
    }

    kept.push(sorted[i]);
    i += 1;
  }

  return { points: kept, stops };
}

/** Плоская координата в локальных метрах (одна плоскость на весь трек). */
interface LocalPoint {
  x: number;
  y: number;
}

/** Проекция точек в локальные метры вокруг средней широты трека. */
function toLocalMeters(points: readonly DeviceLocation[], originLat: number): LocalPoint[] {
  const kLon = 111_320 * Math.cos((originLat * Math.PI) / 180);
  return points.map((p) => ({ x: p.lon * kLon, y: p.lat * 111_320 }));
}

/** Кратчайшее расстояние от точки до отрезка (метры) — ядро алгоритма Пекера. */
function perpendicularMeters(p: LocalPoint, a: LocalPoint, b: LocalPoint): number {
  const dx = b.x - a.x;
  const dy = b.y - a.y;
  const lengthSq = dx * dx + dy * dy;
  if (lengthSq === 0) return Math.hypot(p.x - a.x, p.y - a.y);
  const t = Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSq));
  return Math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy));
}

/**
 * Сглаживание линии алгоритмом Дугласа–Пекера: убирает «дрожание» GPS, сохраняя
 * форму маршрута. Первая и последняя точки сохраняются всегда.
 *
 * <p>Почему допуск в метрах, а не в градусах: 4 м — ниже точности бытового GPS,
 * поэтому повороты дорог не «срезаются», а шум уходит. Геометрия считается в
 * локальных метрах (одна плоскость на весь трек): для трека это точнее сравнения
 * градусов и не требует обращения к карте.
 */
export function simplifyTrack(
  points: readonly DeviceLocation[],
  options?: TrackProcessingOptions,
): DeviceLocation[] {
  const o = resolveOptions(options);
  const sorted = sortTrackPoints(points);
  if (sorted.length <= 2) return sorted;

  const midLat = sorted.reduce((acc, p) => acc + p.lat, 0) / sorted.length;
  const xy = toLocalMeters(sorted, midLat);
  const keep = new Array<boolean>(sorted.length).fill(false);
  keep[0] = true;
  keep[sorted.length - 1] = true;

  const stack: [number, number][] = [[0, sorted.length - 1]];
  while (stack.length > 0) {
    const [start, end] = stack.pop() as [number, number];
    let maxDistance = 0;
    let index = -1;
    for (let k = start + 1; k < end; k += 1) {
      const distance = perpendicularMeters(xy[k], xy[start], xy[end]);
      if (distance > maxDistance) {
        maxDistance = distance;
        index = k;
      }
    }
    if (index !== -1 && maxDistance > o.simplifyToleranceM) {
      keep[index] = true;
      stack.push([start, index], [index, end]);
    }
  }

  return sorted.filter((_, index) => keep[index]);
}

/**
 * Сглаживание с учётом разрывов: сглаживаем **каждый непрерывный участок отдельно**.
 *
 * <p>Почему нельзя сглаживать весь трек целиком: Дуглас–Пекер «спрямляет» линию
 * между крайними точками, поэтому реальное движение внутри участка могло бы
 * схлопнуться в одну длинную линию — и, если рядом есть разрыв, попасть в «нет
 * данных». Разрыв по определению разрывает маршрут, значит и сглаживание тоже.
 */
function simplifyConnectedRuns(
  points: readonly DeviceLocation[],
  options: Required<TrackProcessingOptions>,
  bridgedTs: readonly number[],
): DeviceLocation[] {
  const sorted = sortTrackPoints(points);
  if (sorted.length <= 2) return sorted;

  const segments = trackSegments(sorted, options, bridgedTs);
  const result: DeviceLocation[] = [];
  let runStart = 0;

  for (let i = 0; i < segments.length; i += 1) {
    if (!segments[i].gap) continue;
    // Участок [runStart..i] заканчивается здесь; следующий начинается с точки i+1.
    result.push(...simplifyTrack(sorted.slice(runStart, i + 1), options));
    runStart = i + 1;
  }
  if (runStart < sorted.length) {
    result.push(...simplifyTrack(sorted.slice(runStart), options));
  }
  return result;
}

/** Что именно применять при подготовке трека (тумблеры панели). */
export interface TrackPrepareFlags {
  /** Убирать недостоверные точки («телепорты»). */
  filterOutliers?: boolean;
  /** Схлопывать стоянки в круги. */
  collapseStops?: boolean;
  /** Сглаживать «дрожание» GPS (Дуглас–Пекер). */
  simplify?: boolean;
}

/**
 * Полная подготовка трека к отрисовке: выбросы → стоянки → сглаживание.
 *
 * <p>Порядок обязателен: выбросы и стоянки меняют набор точек, поэтому сглаживаем
 * уже итоговый ряд (иначе сглаживание «размазало» бы телепорт по линии).
 * Каждый шаг можно отключить флагом — панель показывает состояние явно, а не
 * «молча улучшает» данные.
 */
export function prepareTrack(
  points: readonly DeviceLocation[],
  flags?: TrackPrepareFlags,
  options?: TrackProcessingOptions,
): PreparedTrack {
  const o = resolveOptions(options);
  const filtered = flags?.filterOutliers === false
    ? { points: sortTrackPoints(points), removed: 0, removedTs: [] as number[] }
    : filterTrackOutliers(points, o);
  const collapsed = flags?.collapseStops === false
    ? { points: filtered.points, stops: [] as TrackStop[] }
    : collapseStationary(filtered.points, o);
  const finalPoints = flags?.simplify === false
    ? collapsed.points
    : simplifyConnectedRuns(collapsed.points, o, filtered.removedTs);
  return {
    points: finalPoints,
    // Метки удалённых точек передаются в сегменты: там, где мы выбросили данные,
    // линия обязана быть штриховой, иначе мы «заявляем» путь, которого не знаем.
    segments: trackSegments(finalPoints, o, filtered.removedTs),
    stops: collapsed.stops,
    removedOutliers: filtered.removed,
  };
}

/** Сводка по треку — по **достоверным** сегментам (разрывы не считаются). */
export interface TrackSummary {
  count: number;
  /** Пройденное расстояние по подтверждённым сегментам (м). */
  lengthMeters: number;
  /** Разброс трека по ограничивающему прямоугольнику (м). */
  spreadMeters: number;
  durationMs: number;
  /** Время в движении (без разрывов), мс. */
  movingMs: number;
  avgSpeedKmh: number;
  maxSpeedKmh: number;
  stops: number;
  gaps: number;
}

/** Скорость ниже этой (км/ч) считается «устройство стоит»: в скорости не участвует. */
export const MIN_MOVING_SPEED_KMH = 1;

export function trackSummary(
  points: readonly DeviceLocation[],
  segments: readonly TrackSegment[],
  stops: readonly TrackStop[],
): TrackSummary {
  const sorted = sortTrackPoints(points);
  let lengthMeters = 0;
  let movingMs = 0;
  let speedWeighted = 0;
  let maxSpeedKmh = 0;
  let gaps = 0;

  for (const segment of segments) {
    if (segment.gap) {
      gaps += 1;
      continue;
    }
    // Пройденное расстояние считаем по всем достоверным участкам, а скорость —
    // только по участкам движения: иначе стоянка (24 м за 7 минут) «размывает»
    // среднюю скорость, и по панели невозможно понять реальный темп.
    lengthMeters += segment.distanceM;
    if (segment.speedKmh < MIN_MOVING_SPEED_KMH) continue;
    movingMs += segment.dtMs;
    speedWeighted += segment.speedKmh * segment.dtMs;
    if (segment.speedKmh > maxSpeedKmh) maxSpeedKmh = segment.speedKmh;
  }

  const durationMs = sorted.length > 1
    ? sorted[sorted.length - 1].ts - sorted[0].ts
    : 0;

  return {
    count: sorted.length,
    lengthMeters,
    spreadMeters: getTrackSpreadMeters(sorted),
    durationMs,
    movingMs,
    // Средняя скорость взвешена по времени: «стоял 50 минут, ехал 10» — это не 30 км/ч.
    avgSpeedKmh: movingMs > 0 ? speedWeighted / movingMs : 0,
    maxSpeedKmh,
    stops: stops.length,
    gaps,
  };
}

/** Точность последнего известного фикса (Этап C): насколько «размазано» положение. */
export interface TrackAccuracyPoint {
  lat: number;
  lon: number;
  meters: number;
}

/**
 * Последняя точка трека, у которой известна точность фикса.
 *
 * <p>Устройства со старым APK поля `accuracy` не присылают вовсе — тогда возвращается `null`,
 * и панель просто не рисует круг точности (это норма, а не ошибка). Функция чистая,
 * поэтому её можно безопасно вызывать внутри `useMemo` без циклов в теле компонента.
 */
export function latestAccuracyPoint(
  points: readonly DeviceLocation[],
): TrackAccuracyPoint | null {
  let best: TrackAccuracyPoint | null = null;
  let bestTs = Number.NEGATIVE_INFINITY;
  for (const point of points) {
    const meters = point.accuracy;
    if (typeof meters !== 'number' || meters <= 0) continue;
    if (point.ts <= bestTs) continue;
    best = { lat: point.lat, lon: point.lon, meters };
    bestTs = point.ts;
  }
  return best;
}

/** Скорость «32 км/ч» («—» — нет достоверных данных). */
export function formatSpeed(kmh: number): string {
  if (!Number.isFinite(kmh) || kmh <= 0) return '—';
  return `${Math.round(kmh)} км/ч`;
}

// ==================== GeoJSON для слоёв карты ====================

/** Линия одного сегмента со свойствами `speedKmh`/`gap` (раскраска и штрих). */
function segmentFeature(segment: TrackSegment): Feature<LineString> {
  return {
    type: 'Feature',
    properties: {
      speedKmh: segment.speedKmh,
      gap: segment.gap,
      fromTs: segment.from.ts,
      toTs: segment.to.ts,
      distanceM: Math.round(segment.distanceM),
    },
    geometry: {
      type: 'LineString',
      coordinates: [
        [segment.from.lon, segment.from.lat],
        [segment.to.lon, segment.to.lat],
      ],
    },
  };
}

/**
 * Все сегменты трека одной коллекцией. `gap`-сегменты остаются в ней с флагом —
 * слой отсеивает их фильтром, поэтому при обновлении данных пересобирается
 * **один** источник (дешевле, чем несколько синхронных).
 */
export function trackSegmentFeatures(
  segments: readonly TrackSegment[],
): FeatureCollection<LineString> {
  return { type: 'FeatureCollection', features: segments.map(segmentFeature) };
}

/** Точки трека: время (для подсказки), точность фикса и признак начала/конца. */
export function trackPointFeatures(
  points: readonly DeviceLocation[],
): FeatureCollection<Point> {
  const sorted = sortTrackPoints(points);
  const lastIndex = sorted.length - 1;
  return {
    type: 'FeatureCollection',
    features: sorted.map((p, index) => ({
      type: 'Feature' as const,
      properties: {
        ts: p.ts,
        endpoint: index === 0 ? 'start' : index === lastIndex ? 'end' : 'middle',
        // Точность передаётся в подсказку: без неё администратор не отличит
        // «сдвинулось на 30 м» от «фикс шумит в пределах 30 м».
        accuracy: typeof p.accuracy === 'number' ? p.accuracy : null,
      },
      geometry: { type: 'Point' as const, coordinates: [p.lon, p.lat] },
    })),
  };
}

/** Стоянки: центр кластера + длительность/разброс (размер круга и подсказка). */
export function trackStopFeatures(stops: readonly TrackStop[]): FeatureCollection<Point> {
  return {
    type: 'FeatureCollection',
    features: stops.map((stop) => ({
      type: 'Feature' as const,
      properties: {
        durationMin: Math.round(stop.durationMs / 60_000),
        radiusM: Math.round(stop.radiusM),
        points: stop.points,
        fromTs: stop.fromTs,
        toTs: stop.toTs,
      },
      geometry: { type: 'Point' as const, coordinates: [stop.lon, stop.lat] },
    })),
  };
}

/**
 * Только разрывы — отдельным источником.
 *
 * <p>Почему отдельный источник, а не фильтр: когда включена привязка к дорогам, «сплошная»
 * линия приходит от движка, а штриховые участки — из исходного трека. Два источника не
 * конфликтуют и обновляются независимо (линия не «мигает» при смене набора разрывов).
 */
export function trackGapFeatures(
  segments: readonly TrackSegment[],
): FeatureCollection<LineString> {
  return {
    type: 'FeatureCollection',
    features: segments.filter((segment) => segment.gap).map(segmentFeature),
  };
}

/**
 * Привязанные к дорогам участки как линии со средней скоростью участка.
 *
 * <p>Скорость здесь — один атрибут на участок (её считает движок по аннотациям рёбер):
 * раскраска «по скорости» остаётся честной, но без ложной детализации, которой у
 * привязанной геометрии нет.
 */
export function snappedRunFeatures(
  runs: readonly SnappedTrackRun[],
): FeatureCollection<LineString> {
  const features: Feature<LineString>[] = [];
  for (const run of runs) {
    if (!run.coords || run.coords.length < 2) continue;
    features.push({
      type: 'Feature',
      properties: {
        speedKmh: Number.isFinite(run.speedKmh) ? run.speedKmh : 0,
        gap: false,
        matched: true,
        confidence: run.confidence,
      },
      geometry: { type: 'LineString', coordinates: run.coords.map(([lon, lat]) => [lon, lat]) },
    });
  }
  return { type: 'FeatureCollection', features };
}
