import { useEffect, useRef, useState } from 'react';
import maplibregl from 'maplibre-gl';
import 'maplibre-gl/dist/maplibre-gl.css';
import type { FeatureCollection, LineString, Point, Polygon } from 'geojson';
import type { MapConfig } from '../../config/map';
import { mapStyleValue } from '../../config/map';
import {
  EMPTY_FEATURE_COLLECTION,
  circleToPolygon,
  closeRing,
  lineStringFeature,
  lngLatBounds,
  polygonFeature,
  type LngLat,
} from '../../utils/geo';
import { isWebGLAvailable } from '../../utils/webgl';
import {
  GAP_COLOR,
  SPEED_BANDS,
  formatDistance,
  formatDuration,
  formatSpeed,
  type LngLat as TrackLngLat,
} from '../../utils/track';

/**
 * Карта трека устройства на **MapLibre GL JS** (BSD-3-Clause).
 *
 * Заменяет прежнюю обёртку над Leaflet. Причина перехода — поддержка **векторных**
 * тайлов (`style.json`): чёткость при любом зуме, меньше трафика, плавный зум.
 * Растровый режим сохранён и остаётся основным (`kind: 'RASTER'`).
 *
 * **Порядок координат.** Leaflet использовал `[lat, lng]`, MapLibre и GeoJSON —
 * `[lng, lat]`. Инверсия здесь была бы незаметна в коде, но видна на карте, поэтому
 * тип и функция (`toLngLats`) называют порядок явно.
 *
 * **WebGL.** Карта требует WebGL: v5 использует dual-stack (`webgl2` → `webgl`),
 * поэтому работает и на старых РМ. Если контекст не создаётся вовсе, конструктор
 * бросает исключение — оно перехватывается и заменяется понятным сообщением
 * (пустой прямоугольник администратору ничего не объясняет).
 *
 * Инстанс карты создаётся один раз и переиспользуется: родитель (`DeviceDetail`)
 * перерисовывается по таймеру `useTick(15s)`, и пересоздание карты каждый раз
 * приводило бы к миганию и повторной загрузке тайлов.
 */

export interface LocationMapProps {
  /** Точки трека в порядке возрастания времени (порядок GeoJSON: `[lon, lat]`). */
  points: TrackLngLat[];
  /**
   * Сегменты линии трека (`utils/track.trackSegmentFeatures`): у каждого есть
   * `speedKmh` (цвет) и `gap` (штриховой участок без достоверных данных).
   * Отсутствует — линия строится напрямую по `points` (совместимость).
   */
  segments?: FeatureCollection<LineString> | null;
  /**
   * Привязанная к дорогам линия (`utils/track.snappedRunFeatures`). Если передана и
   * непуста — ею заменяется «сплошная» часть трека, а штриховые разрывы остаются из
   * `segments` (там, где данных нет, привязка ничего не выдумывает).
   */
  snappedSegments?: FeatureCollection<LineString> | null;
  /** Точки трека (`trackPointFeatures`) — слой с кластеризацией разброса. */
  trackPoints?: FeatureCollection<Point> | null;
  /** Стоянки (`trackStopFeatures`) — круги с длительностью и разбросом. */
  stops?: FeatureCollection<Point> | null;
  /**
   * Круг точности последнего фикса (Этап C): где устройство может быть на самом деле.
   * Рисуется под линией трека, полупрозрачной заливкой с пунктирной границей.
   */
  accuracyCircle?: FeatureCollection<Polygon> | null;
  /** Конфигурация источника карты (растр или векторный стиль). */
  config: MapConfig;
  /** Отступ от границ трека при центрировании, в пикселях. */
  padding?: number;
  /**
   * Геозоны, влияющие на оповещения этого устройства (B2.5). Пустой массив —
   * слой зон не создаётся. Фильтрацию по группе/конфигурации выполняет вызывающий
   * (`utils/geofence.ts`), карта только рисует переданное.
   */
  zones?: GeofenceOverlay[];
  /**
   * Единичная точка (страница `/map-point`, «Открыть на карте»): рисуется один
   * маркер и карта центрируется на нём; обычно передаётся при пустом `points`.
   */
  pin?: { lat: number; lon: number; label?: string } | null;
  /**
   * Классы контейнера карты (высота/скругление). По умолчанию `h-80 w-full rounded-lg`
   * — единый вид во всех местах панели; отдельная страница точки просит выше.
   */
  className?: string;
}

/** Геозона для отрисовки поверх карты: геометрия + подпись подсказки. */
export interface GeofenceOverlay {
  /** Ключ слоя (используется в идентификаторах источников/слоёв). */
  id: string;
  /** Тип геометрии: определяет, что рисовать — круг или полигон. */
  kind: 'CIRCLE' | 'POLYGON';
  /** CIRCLE: широта центра. */
  centerLat?: number | null;
  /** CIRCLE: долгота центра. */
  centerLon?: number | null;
  /** CIRCLE: радиус, метры. */
  radiusM?: number | null;
  /** POLYGON: вершины. */
  points?: { lat: number; lon: number }[] | null;
  /** Текст подсказки (выводится легендой рядом с картой, см. `DeviceTrackPanel`). */
  tooltip: string;
}

/** Идентификаторы собственных источников и слоёв (порядок добавления = z-order). */
const TRACK_SOURCE = 'qmdm-track';
const TRACK_GAP_SOURCE = 'qmdm-track-gaps';
const TRACK_GAP_LAYER = 'qmdm-track-gap';
const TRACK_LINE_LAYER = 'qmdm-track-line';
const TRACK_ARROW_LAYER = 'qmdm-track-arrows';
const POINTS_SOURCE = 'qmdm-track-points';
const POINTS_CLUSTER_LAYER = 'qmdm-track-points-cluster';
const POINTS_LAYER = 'qmdm-track-points-dot';
const STOPS_SOURCE = 'qmdm-track-stops';
const STOPS_LAYER = 'qmdm-track-stops-circle';
const ACCURACY_SOURCE = 'qmdm-track-accuracy';
const ACCURACY_FILL_LAYER = 'qmdm-track-accuracy-fill';
const ACCURACY_LINE_LAYER = 'qmdm-track-accuracy-line';
const ZONE_SOURCE_PREFIX = 'qmdm-zone-';
const ZONE_FILL_SUFFIX = '-fill';
const ZONE_LINE_SUFFIX = '-line';

/**
 * Первый слой трека по z-order. Слои геозон вставляются **перед** ним, поэтому
 * заливка зоны не закрывает линию трека (в Leaflet это делалось отдельной панелью).
 */
const FIRST_TRACK_LAYER = TRACK_GAP_LAYER;

/** Имя собственного изображения-стрелки направления (спрайт стиля может отсутствовать). */
const ARROW_IMAGE = 'qmdm-track-arrow';

/** Зум для единичной точки («Открыть на карте») — «квартальный» масштаб. */
const PIN_ZOOM = 16;

/** Слои, по которым работает подсказка (порядок = приоритет при наложении). */
const INTERACTIVE_LAYERS = [
  POINTS_CLUSTER_LAYER,
  STOPS_LAYER,
  POINTS_LAYER,
  TRACK_GAP_LAYER,
  TRACK_LINE_LAYER,
] as const;

/** Пустая коллекция — источник существует, но ничего не рисует (карта не пересоздаётся). */
const EMPTY: FeatureCollection = EMPTY_FEATURE_COLLECTION;

/** Сборка выражения MapLibre из обычного массива.
 *
 * <p>Зачем приведение: MapLibre типизирует выражения узким union-типом, а наши
 * выражения собираются программно (из `SPEED_BANDS`, из значений зума). Синтаксис
 * при этом документированный (`interpolate`/`step`/`get`), то есть значение
 * корректно — сужается только тип. Здесь приведение спрятано в одну функцию,
 * чтобы не рассыпать его по коду.
 */
function expression(value: readonly unknown[]): maplibregl.ExpressionSpecification {
  return value as unknown as maplibregl.ExpressionSpecification;
}

/**
 * Цвет линии по скорости (км/ч). Выражение собирается из `SPEED_BANDS`, поэтому
 * легенда (`TrackLegend`) и карта не могут «разойтись»: один источник полос.
 */
function speedColorExpression(): maplibregl.ExpressionSpecification {
  const stops = SPEED_BANDS.flatMap((band) => [band.minKmh, band.color]);
  return expression(['interpolate', ['linear'], ['get', 'speedKmh'], ...stops]);
}

/** Толщина линии по зуму — на дальнем плане линия тоньше, но остаётся видимой. */
const TRACK_WIDTH_EXPRESSION = expression([
  'interpolate', ['linear'], ['zoom'], 8, 2.5, 12, 3.5, 16, 6,
]);

/**
 * Стиль геозон на карте трека (B2.5). Отличается от стиля редактора геозон
 * (`GeofenceMapEditor`, индиго): здесь зона — справочный слой поверх тайлов,
 * поэтому цвет приглушённый, линия штриховая — трек остаётся главным объектом.
 */
const ZONE_FILL_COLOR = '#f59e0b';
const ZONE_LINE_COLOR = '#b45309';

/** Стиль достоверных сегментов трека: цвет — скорость, толщина — зум. */
const TRACK_LINE_PAINT: maplibregl.LineLayerSpecification['paint'] = {
  'line-color': speedColorExpression(),
  'line-width': TRACK_WIDTH_EXPRESSION,
  'line-opacity': 0.9,
  'line-blur': 0.3,
};

/**
 * Стиль разрывов: серый штрих. Цвет здесь **не** означает скорость (это прямо
 * написано в легенде) — иначе администратор принял бы «дыру в данных» за
 * медленный участок (WCAG 1.4.1: не передавать смысл одним цветом).
 */
const TRACK_GAP_PAINT: maplibregl.LineLayerSpecification['paint'] = {
  'line-color': GAP_COLOR,
  'line-width': expression(['interpolate', ['linear'], ['zoom'], 8, 1.5, 16, 3]),
  'line-opacity': 0.7,
  'line-dasharray': [2, 2],
};

/** Раскладка линий: скругления и «плоский» стык штриха (чтобы разрыв читался как штрих). */
const TRACK_LINE_LAYOUT: maplibregl.LineLayerSpecification['layout'] = {
  'line-cap': 'round',
  'line-join': 'round',
};
const TRACK_GAP_LAYOUT: maplibregl.LineLayerSpecification['layout'] = {
  'line-cap': 'butt',
  'line-join': 'round',
};

/** Маркер-«флажок»: `maplibregl.Marker` принимает готовый DOM-элемент. */
function markerElement(color: string, label: string, title: string): HTMLDivElement {
  const el = document.createElement('div');
  el.style.cssText =
    'display:flex;align-items:center;justify-content:center;width:22px;height:22px;' +
    `border-radius:9999px;background:${color};border:2px solid #fff;` +
    'box-shadow:0 1px 4px rgba(0,0,0,.35);color:#fff;font-size:11px;font-weight:700;line-height:1';
  el.textContent = label;
  el.title = title;
  return el;
}

/**
 * Запасной GeoJSON линии: когда подготовленных сегментов нет (или они пусты),
 * линия строится напрямую по точкам — однотонно, без скорости и разрывов.
 * Свойства задаются явно (`speedKmh: 0`), иначе выражение цвета по `speedKmh`
 * получило бы `null` и линия стала бы невидимой.
 */
function fallbackTrackFeature(points: readonly LngLat[]): FeatureCollection {
  const line = lineStringFeature(points);
  if (!line) return EMPTY;
  return {
    type: 'FeatureCollection',
    features: [{ ...line, properties: { speedKmh: 0, gap: false } }],
  };
}

/** Данные трека для карты: подготовленные коллекции либо запасная линия. */
export interface TrackMapData {
  segments?: FeatureCollection | null;
  /** Привязанная линия (map matching) — заменяет «сплошную» часть трека. */
  snappedSegments?: FeatureCollection | null;
  trackPoints?: FeatureCollection | null;
  stops?: FeatureCollection | null;
  /** Круг точности последнего фикса (Этап C) — отдельный источник под линией трека. */
  accuracyCircle?: FeatureCollection | null;
  /** Точки для запасной линии, если сегментов нет (порядок GeoJSON `[lon, lat]`). */
  fallbackPoints: readonly LngLat[];
}

/**
 * «Сплошная» линия: достоверные (не разрыв) участки исходного трека.
 * Если таких участков нет — запасная линия по точкам (иначе трек исчез бы целиком).
 */
function onlySolidTrack(
  data: FeatureCollection | null | undefined,
  fallbackPoints: readonly LngLat[],
): FeatureCollection {
  const features = (data?.features ?? []).filter((feature) => feature.properties?.gap !== true);
  return features.length > 0 ? { type: 'FeatureCollection', features } : fallbackTrackFeature(fallbackPoints);
}

/**
 * Только «разрывы» исходного трека — штриховой слой.
 *
 * <p>Берутся всегда из исходного трека, даже когда линия привязана к дорогам: движок
 * не должен «закрывать» участок, где данных нет, — там честнее показать штрих.
 */
function onlyGapTrack(data: FeatureCollection | null | undefined): FeatureCollection {
  return {
    type: 'FeatureCollection',
    features: (data?.features ?? []).filter((feature) => feature.properties?.gap === true),
  };
}

/** Добавляет источник один раз; повторный вызов лишь обновляет данные. */
function ensureSource(
  map: maplibregl.Map,
  id: string,
  data: FeatureCollection,
  cluster = false,
): void {
  const source = map.getSource(id) as maplibregl.GeoJSONSource | undefined;
  if (source) {
    source.setData(data);
    return;
  }
  map.addSource(id, cluster
    ? { type: 'geojson', data, cluster: true, clusterRadius: 45, clusterMaxZoom: 16 }
    : { type: 'geojson', data });
}

/**
 * Рисует изображение-стрелку направления (`addImage`).
 *
 * <p>Почему своё изображение, а не текстовый символ: растровый стиль собирается
 * на клиенте (`buildRasterStyle`) и **не содержит `glyphs`**, поэтому `text-field`
 * в нём отрисовать нельзя. Изображение работает в обоих режимах (растр/вектор).
 * Изображения стиля сбрасываются вместе со стилем, поэтому функция вызывается
 * в каждой отрисовке (после `setStyle`) и проверяет `hasImage`.
 */
function ensureArrowImage(map: maplibregl.Map): void {
  if (map.hasImage(ARROW_IMAGE)) return;
  const size = 18;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d');
  if (!ctx) return;
  ctx.beginPath();
  ctx.moveTo(size / 2, 2);
  ctx.lineTo(size - 3, size - 3);
  ctx.lineTo(size / 2, size - 6);
  ctx.lineTo(3, size - 3);
  ctx.closePath();
  ctx.fillStyle = '#ffffff';
  ctx.strokeStyle = '#334155';
  ctx.lineWidth = 1.5;
  ctx.fill();
  ctx.stroke();
  const image = ctx.getImageData(0, 0, size, size);
  map.addImage(ARROW_IMAGE, {
    width: size,
    height: size,
    data: new Uint8Array(image.data.buffer.slice(0)),
  });
}

/** GeoJSON зоны: круг разворачивается в полигон (`circleToPolygon`), полигон берётся как есть. */
function zoneFeature(zone: GeofenceOverlay): FeatureCollection {
  if (zone.kind === 'POLYGON') {
    const ring = (zone.points ?? []).map((p) => [p.lon, p.lat] as LngLat);
    if (ring.length < 3) return EMPTY; // неполный полигон не рисуем (сервер его отвергнет)
    return { type: 'FeatureCollection', features: [polygonFeature(closeRing(ring))] };
  }

  if (zone.centerLat == null || zone.centerLon == null) return EMPTY;
  const ring = circleToPolygon(zone.centerLat, zone.centerLon, zone.radiusM ?? 0);
  return { type: 'FeatureCollection', features: [polygonFeature(closeRing(ring))] };
}

/**
 * Приводит слои трека в соответствие данным: сегменты (скорость + разрывы),
 * стрелки направления, точки с кластеризацией разброса и стоянки.
 *
 * <p>Порядок добавления задаёт z-order: разрывы → линия → стрелки → стоянки →
 * кластерные точки → обычные точки. Слои создаются один раз; при обновлении
 * данных меняется только содержимое источников (карта не пересоздаётся).
 */
function ensureTrackLayers(map: maplibregl.Map, track: TrackMapData): void {
  const snapped = track.snappedSegments;
  const hasSnapped = !!snapped && snapped.features.length > 0;

  // «Сплошная» линия — привязанная (если есть) либо достоверные участки исходного трека.
  const solid = hasSnapped ? snapped : onlySolidTrack(track.segments, track.fallbackPoints);
  const gaps = onlyGapTrack(track.segments);

  ensureSource(map, TRACK_SOURCE, solid);
  ensureSource(map, TRACK_GAP_SOURCE, gaps);
  ensureSource(map, POINTS_SOURCE, track.trackPoints ?? EMPTY, true);
  ensureSource(map, STOPS_SOURCE, track.stops ?? EMPTY);
  ensureSource(map, ACCURACY_SOURCE, track.accuracyCircle ?? EMPTY);

  // Круг точности добавляется ПЕРВЫМ: он должен лежать под линией трека, иначе
  // заливка закроет маршрут (в Leaflet это делалось панелью с меньшим z-index).
  if (!map.getLayer(ACCURACY_FILL_LAYER)) {
    map.addLayer({
      id: ACCURACY_FILL_LAYER,
      type: 'fill',
      source: ACCURACY_SOURCE,
      paint: { 'fill-color': '#0ea5e9', 'fill-opacity': 0.12 },
    });
  }
  if (!map.getLayer(ACCURACY_LINE_LAYER)) {
    map.addLayer({
      id: ACCURACY_LINE_LAYER,
      type: 'line',
      source: ACCURACY_SOURCE,
      paint: {
        'line-color': '#0284c7',
        'line-width': 1,
        'line-dasharray': [3, 3],
        'line-opacity': 0.8,
      },
    });
  }

  if (!map.getLayer(TRACK_GAP_LAYER)) {
    map.addLayer({
      id: TRACK_GAP_LAYER,
      type: 'line',
      source: TRACK_GAP_SOURCE,
      layout: TRACK_GAP_LAYOUT,
      paint: TRACK_GAP_PAINT,
    });
  }

  if (!map.getLayer(TRACK_LINE_LAYER)) {
    map.addLayer({
      id: TRACK_LINE_LAYER,
      type: 'line',
      source: TRACK_SOURCE,
      layout: TRACK_LINE_LAYOUT,
      paint: TRACK_LINE_PAINT,
    });
  }

  // Стрелки направления: своё изображение — в растровом стиле нет глифов для текста.
  ensureArrowImage(map);
  if (!map.getLayer(TRACK_ARROW_LAYER)) {
    map.addLayer({
      id: TRACK_ARROW_LAYER,
      type: 'symbol',
      source: TRACK_SOURCE,
      layout: {
        'symbol-placement': 'line',
        'symbol-spacing': 70,
        'icon-image': ARROW_IMAGE,
        'icon-rotation-alignment': 'map',
        'icon-allow-overlap': true,
        'icon-ignore-placement': true,
        'icon-size': expression(['interpolate', ['linear'], ['zoom'], 10, 0.4, 16, 0.7]),
      },
    });
  }

  if (!map.getLayer(STOPS_LAYER)) {
    map.addLayer({
      id: STOPS_LAYER,
      type: 'circle',
      source: STOPS_SOURCE,
      paint: {
        // Размер круга — длительность стоянки (не цвет): смысл читается и без цвета.
        'circle-radius': expression(['interpolate', ['linear'], ['get', 'durationMin'], 0, 8, 240, 26]),
        'circle-color': '#7c3aed',
        'circle-opacity': 0.18,
        'circle-stroke-color': '#6d28d9',
        'circle-stroke-width': 1.5,
        'circle-stroke-opacity': 0.85,
      },
    });
  }

  if (!map.getLayer(POINTS_CLUSTER_LAYER)) {
    map.addLayer({
      id: POINTS_CLUSTER_LAYER,
      type: 'circle',
      source: POINTS_SOURCE,
      filter: ['has', 'point_count'],
      paint: {
        'circle-color': '#4338ca',
        'circle-opacity': 0.85,
        'circle-stroke-color': '#ffffff',
        'circle-stroke-width': 1.5,
        'circle-radius': expression(['step', ['get', 'point_count'], 8, 10, 12, 50, 16, 200, 20]),
      },
    });
  }

  if (!map.getLayer(POINTS_LAYER)) {
    map.addLayer({
      id: POINTS_LAYER,
      type: 'circle',
      source: POINTS_SOURCE,
      filter: ['!', ['has', 'point_count']],
      paint: {
        'circle-radius': expression(['interpolate', ['linear'], ['zoom'], 10, 2.5, 16, 5]),
        'circle-color': '#312e81',
        'circle-opacity': 0.9,
        'circle-stroke-color': '#ffffff',
        'circle-stroke-width': 1,
      },
    });
  }
}

/**
 * Приводит слой зон в соответствие переданному набору.
 *
 * Слои зон добавляются **перед** слоем трека: так заливка зоны не закрывает линию
 * трека (в Leaflet это делалось отдельной панелью `pane` с меньшим `z-index`).
 */
function ensureZoneLayers(map: maplibregl.Map, zones: readonly GeofenceOverlay[]): void {
  for (const zone of zones) {
    const data = zoneFeature(zone);
    const sourceId = `${ZONE_SOURCE_PREFIX}${zone.id}`;

    const source = map.getSource(sourceId) as maplibregl.GeoJSONSource | undefined;
    if (source) {
      source.setData(data);
      continue;
    }

    map.addSource(sourceId, { type: 'geojson', data });
    const before = map.getLayer(FIRST_TRACK_LAYER) ? FIRST_TRACK_LAYER : undefined;
    map.addLayer(
      {
        id: `${sourceId}${ZONE_FILL_SUFFIX}`,
        type: 'fill',
        source: sourceId,
        paint: { 'fill-color': ZONE_FILL_COLOR, 'fill-opacity': 0.08 },
      },
      before,
    );
    map.addLayer(
      {
        id: `${sourceId}${ZONE_LINE_SUFFIX}`,
        type: 'line',
        source: sourceId,
        paint: {
          'line-color': ZONE_LINE_COLOR,
          'line-width': 1.5,
          'line-dasharray': [5, 4],
        },
      },
      before,
    );
  }
}

// ==================== Подсказки и взаимодействие ====================

/** Метка времени точки для подсказки (локальная зона панели). */
function formatTs(ts: unknown): string {
  return typeof ts === 'number' && Number.isFinite(ts)
    ? new Date(ts).toLocaleString('ru-RU', { dateStyle: 'short', timeStyle: 'short' })
    : '—';
}

/** Строки подсказки по типу фичи (стоянка / точка / участок линии). */
function popupRows(feature: maplibregl.MapGeoJSONFeature): [string, string][] {
  const properties = feature.properties ?? {};
  const layerId = feature.layer.id;

  if (layerId === STOPS_LAYER) {
    return [
      ['Стоянка', formatDuration(Number(properties.fromTs), Number(properties.toTs))],
      ['Период', `${formatTs(properties.fromTs)} — ${formatTs(properties.toTs)}`],
      ['Разброс', formatDistance(Number(properties.radiusM))],
      ['Точек', String(properties.points ?? 0)],
    ];
  }

  if (layerId === POINTS_LAYER) {
    const rows: [string, string][] = [['Точка трека', formatTs(properties.ts)]];
    // Точность — часть измерения: без неё «сдвинулось на 30 м» неотличимо от шума фикса.
    if (typeof properties.accuracy === 'number') {
      rows.push(['Точность', `± ${formatDistance(properties.accuracy)}`]);
    }
    return rows;
  }

  const rows: [string, string][] = [['Время', formatTs(properties.toTs)]];
  rows.push(properties.gap === true
    ? ['Участок', 'нет данных: пропуск выгрузки']
    : ['Скорость', formatSpeed(Number(properties.speedKmh))]);
  rows.push(['Протяжённость', formatDistance(Number(properties.distanceM))]);
  // У привязанного участка показываем уверенность: администратор должен видеть,
  // насколько линия «дороги» соответствует данным GPS, а не доверять молча.
  if (properties.matched === true && typeof properties.confidence === 'number') {
    rows.push(['Привязка к дороге', `${Math.round(properties.confidence * 100)} %`]);
  }
  return rows;
}

/**
 * Содержимое подсказки собирается через DOM и `textContent`, а не `setHTML`:
 * координаты и время формально приходят от устройства (недоверенный ввод),
 * поэтому HTML-инъекция исключается структурно, а не экранированием
 * (`04-security-mdm.md` §2.6).
 */
function popupElement(rows: readonly [string, string][]): HTMLElement {
  const root = document.createElement('div');
  root.style.cssText = 'font-size:12px;line-height:1.5;color:#111827;min-width:9rem';
  for (const [label, value] of rows) {
    const line = document.createElement('div');
    const caption = document.createElement('span');
    caption.style.color = '#6b7280';
    caption.textContent = `${label}: `;
    const text = document.createElement('span');
    text.style.fontWeight = '600';
    text.textContent = value;
    line.append(caption, text);
    root.append(line);
  }
  return root;
}

/**
 * Подсказка по клику и курсор-указатель над своими слоями.
 *
 * <p>Обработчики подписываются на карту, а не на конкретный слой: слои трека
 * создаются позже (после `style.load`) и могут отсутствовать в момент подписки.
 * Клик, а не наведение: на планшете наведения нет, а подсказка не должна быть
 * единственным способом узнать деталь — те же данные есть в таблице точек и в
 * статистике панели (WCAG 1.4.13).
 */
function bindTrackInteractions(
  map: maplibregl.Map,
  popupRef: { current: maplibregl.Popup | null },
): void {
  const availableLayers = (): maplibregl.MapGeoJSONFeature['layer']['id'][] =>
    INTERACTIVE_LAYERS.filter((id) => map.getLayer(id)) as
      maplibregl.MapGeoJSONFeature['layer']['id'][];

  map.on('click', (event: maplibregl.MapMouseEvent) => {
    const layers = availableLayers();
    if (layers.length === 0) return;
    const features = map.queryRenderedFeatures(event.point, { layers });
    if (features.length === 0) return;
    const feature = features[0];

    if (feature.layer.id === POINTS_CLUSTER_LAYER) {
      // Клик по кластеру разброса — приближаемся, иначе «облако» не раскрыть.
      const clusterId = feature.properties?.cluster_id as number | undefined;
      const source = map.getSource(POINTS_SOURCE) as maplibregl.GeoJSONSource | undefined;
      const geometry = feature.geometry as Point;
      if (clusterId !== undefined && source) {
        void source.getClusterExpansionZoom(clusterId).then((zoom) => {
          map.easeTo({ center: geometry.coordinates as [number, number], zoom });
        });
      }
      return;
    }

    popupRef.current?.remove();
    popupRef.current = new maplibregl.Popup({
      closeButton: true,
      closeOnClick: true,
      maxWidth: '16rem',
    })
      .setLngLat(event.lngLat)
      .setDOMContent(popupElement(popupRows(feature)))
      .addTo(map);
  });

  map.on('mousemove', (event: maplibregl.MapMouseEvent) => {
    const layers = availableLayers();
    if (layers.length === 0) return;
    const features = map.queryRenderedFeatures(event.point, { layers });
    map.getCanvas().style.cursor = features.length > 0 ? 'pointer' : '';
  });
}

export default function LocationMap({
  points,
  segments,
  snappedSegments,
  trackPoints,
  stops,
  accuracyCircle,
  config,
  padding = 30,
  zones,
  pin,
  className,
}: LocationMapProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<maplibregl.Map | null>(null);
  const markersRef = useRef<maplibregl.Marker[]>([]);
  /** Открытая подсказка — DOM-элемент вне React, удаляется вместе с картой. */
  const popupRef = useRef<maplibregl.Popup | null>(null);
  const fittedRef = useRef(false);
  /**
   * Единая функция отрисовки (зоны + линия трека + маркеры A/B + центрирование).
   *
   * <p>Почему одна функция, а не отдельные эффекты: слои и маркеры зависят от **загрузки
   * стиля** (`style.load`), а не только от данных. Раньше эффект данных проверял
   * `isStyleLoaded()` и молча выходил на первом рендере (стиль ещё грузится), а `style.load`
   * восстанавливал только линию — поэтому трек и маркеры появлялись лишь при следующем
   * обновлении (через минуту). Теперь и `style.load`, и смена данных вызывают одну функцию,
   * которая рисует всё сразу.
   */
  const drawRef = useRef<() => void>(() => {});
  /**
   * Проверка WebGL выполняется **до** создания карты, в инициализаторе состояния
   * (а не в эффекте): так отказ отображается сразу, без каскадного рендера.
   */
  const [failed, setFailed] = useState(() => !isWebGLAvailable());

  // Конфигурация и данные нужны обработчику `style.load` (он пересобирает собственные
  // слои при каждой загрузке стиля, в т.ч. после смены настроек): храним их в ref,
  // чтобы не пересоздавать карту при каждом рендере родителя.
  const configRef = useRef(config);
  const pointsRef = useRef(points);
  const segmentsRef = useRef(segments);
  const snappedRef = useRef(snappedSegments);
  const trackPointsRef = useRef(trackPoints);
  const stopsRef = useRef(stops);
  const accuracyRef = useRef(accuracyCircle);
  const zonesRef = useRef(zones);
  const pinRef = useRef(pin);
  const paddingRef = useRef(padding);
  useEffect(() => {
    configRef.current = config;
    pointsRef.current = points;
    segmentsRef.current = segments;
    snappedRef.current = snappedSegments;
    trackPointsRef.current = trackPoints;
    stopsRef.current = stops;
    accuracyRef.current = accuracyCircle;
    zonesRef.current = zones;
    pinRef.current = pin;
    paddingRef.current = padding;
  }, [config, points, segments, snappedSegments, trackPoints, stops, accuracyCircle, zones, pin, padding]);

  // Создание карты — один раз (карта переживает смену настроек источника).
  useEffect(() => {
    if (failed) return; // WebGL недоступен — карту не создаём (см. инициализатор состояния)
    if (!containerRef.current || mapRef.current) return;

    let map: maplibregl.Map;
    try {
      map = new maplibregl.Map({
        container: containerRef.current,
        style: mapStyleValue(configRef.current),
        center: [66.9237, 48.0196], // Казахстан — рабочий регион парка ([lng, lat])
        zoom: 5,
        minZoom: 3,
        maxZoom: 22,
      });
    } catch {
      // WebGL-контекст есть, но карта всё равно не поднялась (редкий случай: драйвер
      // отвалился между проверкой и созданием). Показать причину важнее, чем избежать
      // одного каскадного рендера, поэтому setState здесь осознанно оставлен.
      // eslint-disable-next-line react-hooks/set-state-in-effect
      setFailed(true);
      return;
    }

    mapRef.current = map;
    map.addControl(new maplibregl.NavigationControl({ showCompass: false }), 'top-left');

    // Отрисовка «всего своего»: зоны, линия трека, маркеры A/B и центрирование.
    // Вызывается и из `style.load`, и при смене данных — одним кодом, поэтому
    // трек с маркерами виден сразу после загрузки стиля, а не только после
    // следующего обновления данных.
    drawRef.current = () => {
      const current = mapRef.current;
      if (!current) return;
      const currentPoints = pointsRef.current;

      ensureZoneLayers(current, zonesRef.current ?? []);
      ensureTrackLayers(current, {
        segments: segmentsRef.current,
        snappedSegments: snappedRef.current,
        trackPoints: trackPointsRef.current,
        stops: stopsRef.current,
        accuracyCircle: accuracyRef.current,
        fallbackPoints: currentPoints,
      });

      // Маркеры A/B (трек) и пин единичной точки — DOM-элементы поверх канваса;
      // пересоздаются на каждую отрисовку.
      markersRef.current.forEach((marker) => marker.remove());
      markersRef.current = [];
      if (currentPoints.length > 0) {
        markersRef.current.push(
          new maplibregl.Marker({ element: markerElement('#059669', 'A', 'Начало трека') })
            .setLngLat(currentPoints[0])
            .addTo(current),
          new maplibregl.Marker({ element: markerElement('#dc2626', 'B', 'Конец трека') })
            .setLngLat(currentPoints[currentPoints.length - 1])
            .addTo(current),
        );
      }

      // Единичная точка («Открыть на карте»): заметный синий маркер; подпись — в подсказке.
      const pinPoint = pinRef.current;
      const hasPin = !!pinPoint && Number.isFinite(pinPoint.lat) && Number.isFinite(pinPoint.lon);
      if (hasPin && pinPoint) {
        markersRef.current.push(
          new maplibregl.Marker({ element: markerElement('#2563eb', '●', pinPoint.label ?? 'Отмеченная точка') })
            .setLngLat([pinPoint.lon, pinPoint.lat])
            .addTo(current),
        );
      }

      // Центрируем только при первом появлении данных: иначе каждое обновление
      // (в т.ч. по SSE) сбрасывало бы пользовательский зум/позицию.
      if (fittedRef.current) return;

      if (hasPin && pinPoint) {
        current.jumpTo({ center: [pinPoint.lon, pinPoint.lat], zoom: PIN_ZOOM });
        fittedRef.current = true;
        return;
      }

      if (currentPoints.length === 0) return;

      if (currentPoints.length === 1) {
        current.jumpTo({ center: currentPoints[0], zoom: 14 });
        fittedRef.current = true;
        return;
      }
      const bounds = lngLatBounds(currentPoints);
      if (bounds) {
        current.fitBounds(bounds, { padding: paddingRef.current, maxZoom: 17, duration: 0 });
        fittedRef.current = true;
      }
    };

    // Собственные слои добавляются на каждую загрузку стиля: `setStyle` полностью
    // заменяет стиль вместе с пользовательскими источниками и слоями.
    map.on('style.load', () => drawRef.current());

    // Подсказки/курсор — один раз на карту (слои могут появиться позже).
    bindTrackInteractions(map, popupRef);

    return () => {
      popupRef.current?.remove();
      popupRef.current = null;
      markersRef.current.forEach((marker) => marker.remove());
      markersRef.current = [];
      drawRef.current = () => {};
      map.remove();
      mapRef.current = null;
      fittedRef.current = false;
    };
  }, [failed]);

  // Смена источника карты из раздела «Настройки» — без перезагрузки страницы.
  // `setStyle` сохраняет текущий вид, а собственные слои пересобирает `style.load`.
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;
    map.setStyle(mapStyleValue(config));
  }, [config]);

  // Данные трека и геозоны: перерисовываем без пересоздания карты. Если стиль ещё
  // не загружен, ничего не делаем — отрисовку выполнит `style.load` (см. `drawRef`).
  useEffect(() => {
    const map = mapRef.current;
    if (!map || !map.isStyleLoaded()) return;
    drawRef.current();
  }, [points, segments, snappedSegments, trackPoints, stops, accuracyCircle, zones, padding]);

  const boxClass = className ?? 'h-80 w-full rounded-lg';

  if (failed) {
    return (
      <div className={`${boxClass} bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 flex items-center justify-center p-4`}>
        <p className="text-xs text-amber-800 dark:text-amber-300 text-center max-w-sm">
          Карта недоступна: браузер не смог создать графический контекст (WebGL). Проверьте,
          что аппаратное ускорение включено в настройках браузера. Данные трека в таблице ниже
          остаются корректными.
        </p>
      </div>
    );
  }

  return <div ref={containerRef} className={boxClass} />;
}
