/**
 * Геометрия для карт MapLibre: круг → полигон, ограничивающий прямоугольник.
 *
 * Зачем это нужно. В Leaflet круг рисовался методом `L.circle(центр, {radius})` —
 * библиотека сама считала геодезический контур. В MapLibre понятия «круг в метрах»
 * нет: рисуются только источники GeoJSON. Поэтому радиус разворачивается в полигон
 * на клиенте — чистой функцией, детерминированной относительно входных данных
 * (тестируемо, без обращения к DOM/картам).
 *
 * Порядок координат — **GeoJSON**: `[долгота, широта]`. Это распространённая точка
 * ошибки: Leaflet использовал `[lat, lng]`, MapLibre и GeoJSON — `[lng, lat]`.
 */

/** Координата GeoJSON: `[долгота (lng), широта (lat)]`. */
export type LngLat = [number, number];

/** Импорт типов из `@types/geojson`: глобальный namespace недоступен (tsconfig `types`). */
import type { Feature, FeatureCollection, LineString, Point, Polygon } from 'geojson';

/** Средний радиус Земли, метры (как в `utils/track.ts` — единая константа расчётов). */
const EARTH_RADIUS_M = 6_371_000;

/** Число сегментов аппроксимации круга: 64 даёт визуально гладкий контур при 500 м. */
export const DEFAULT_CIRCLE_STEPS = 64;

/**
 * Полигон, аппроксимирующий геодезический круг (радиус в метрах) вокруг центра.
 *
 * Вычисляется обратная геодезическая задача (формула сфероида в сферическом
 * приближении): для каждого азимута берётся точка на поверхности Земли на заданном
 * расстоянии от центра. Долгота корректируется делением на `cos(lat)` — иначе
 * контур «сплющился» бы при удалении от экватора.
 *
 * Возвращает кольцо GeoJSON, замкнутое (первая точка повторяется в конце).
 */
export function circleToPolygon(
  centerLat: number,
  centerLon: number,
  radiusM: number,
  steps: number = DEFAULT_CIRCLE_STEPS,
): LngLat[] {
  const safeRadius = Number.isFinite(radiusM) ? Math.max(radiusM, 1) : 1;
  const segments = Math.max(8, Math.floor(steps));
  const latRad = (centerLat * Math.PI) / 180;
  const angularDistance = safeRadius / EARTH_RADIUS_M;
  const ring: LngLat[] = [];

  for (let i = 0; i < segments; i += 1) {
    const bearing = (i / segments) * 2 * Math.PI;
    const pointLat = Math.asin(
      Math.sin(latRad) * Math.cos(angularDistance) +
        Math.cos(latRad) * Math.sin(angularDistance) * Math.cos(bearing),
    );
    const pointLon =
      (centerLon * Math.PI) / 180 +
      Math.atan2(
        Math.sin(bearing) * Math.sin(angularDistance) * Math.cos(latRad),
        Math.cos(angularDistance) - Math.sin(latRad) * Math.sin(pointLat),
      );

    ring.push([normalizeLon((pointLon * 180) / Math.PI), (pointLat * 180) / Math.PI]);
  }

  // Кольцо GeoJSON обязано быть замкнутым: первая точка повторяется в конце.
  if (ring.length > 0) ring.push(ring[0]);
  return ring;
}

/** Долгота приводится к диапазону (−180, 180] — иначе кольцо «разрывается» на карте. */
function normalizeLon(lon: number): number {
  if (lon > 180) return lon - 360;
  if (lon < -180) return lon + 360;
  return lon;
}

/** Ограничивающий прямоугольник: `[[minLon, minLat], [maxLon, maxLat]]` (формат MapLibre). */
export type LngLatBounds = [[number, number], [number, number]];

/**
 * Ограничивающий прямоугольник набора координат.
 *
 * `null` — координат нет (центрировать карту не по чему). Пустой результат не
 * возвращается намеренно: `fitBounds` с вырожденным прямоугольником ломает зум.
 */
export function lngLatBounds(coords: readonly LngLat[]): LngLatBounds | null {
  if (coords.length === 0) return null;
  let minLon = coords[0][0];
  let maxLon = coords[0][0];
  let minLat = coords[0][1];
  let maxLat = coords[0][1];

  for (const [lon, lat] of coords) {
    if (lon < minLon) minLon = lon;
    if (lon > maxLon) maxLon = lon;
    if (lat < minLat) minLat = lat;
    if (lat > maxLat) maxLat = lat;
  }

  return [
    [minLon, minLat],
    [maxLon, maxLat],
  ];
}

/** GeoJSON-объект полигона из внешнего кольца (используется для источника зоны). */
export function polygonFeature(ring: readonly LngLat[]): Feature<Polygon> {
  return {
    type: 'Feature',
    properties: {},
    geometry: { type: 'Polygon', coordinates: [ring.map(([lon, lat]) => [lon, lat])] },
  };
}

/** Пустая коллекция фич — источник существует, но ничего не рисует. */
export const EMPTY_FEATURE_COLLECTION: FeatureCollection = {
  type: 'FeatureCollection',
  features: [],
};

/** Линия трека как GeoJSON-фича; менее двух точек — `null` (LineString невалиден). */
export function lineStringFeature(coords: readonly LngLat[]): Feature<LineString> | null {
  if (coords.length < 2) return null;
  return {
    type: 'Feature',
    properties: {},
    geometry: { type: 'LineString', coordinates: coords.map(([lon, lat]) => [lon, lat]) },
  };
}

/** Точка как GeoJSON-фича (вершина полигона, маркер центра). */
export function pointFeature(position: LngLat): Feature<Point> {
  return {
    type: 'Feature',
    properties: {},
    geometry: { type: 'Point', coordinates: [position[0], position[1]] },
  };
}

/** Замыкает кольцо: GeoJSON требует совпадения первой и последней точки полигона. */
export function closeRing(ring: readonly LngLat[]): LngLat[] {
  if (ring.length < 3) return [...ring];
  const first = ring[0];
  const last = ring[ring.length - 1];
  return first[0] === last[0] && first[1] === last[1] ? [...ring] : [...ring, first];
}
