import { useEffect, useRef, useState } from 'react';
import maplibregl from 'maplibre-gl';
import 'maplibre-gl/dist/maplibre-gl.css';
import type { FeatureCollection } from 'geojson';
import type { MapConfig } from '../../config/map';
import { mapStyleValue } from '../../config/map';
import {
  EMPTY_FEATURE_COLLECTION,
  circleToPolygon,
  closeRing as closeLngLatRing,
  lngLatBounds,
  pointFeature,
  polygonFeature,
  type LngLat,
} from '../../utils/geo';
import { isWebGLAvailable } from '../../utils/webgl';
import type { GeofenceKind, GeofencePoint } from '../../types';

/**
 * Редактор геометрии геозоны на карте (**MapLibre GL JS**, BSD-3-Clause).
 *
 * Выбор геометрии мышью:
 * - `CIRCLE` — одиночный клик задаёт центр, радиус вводится в форме;
 * - `POLYGON` — каждый клик добавляет вершину, контур замыкается автоматически.
 *
 * Круг рисуется **полигоном**: в MapLibre понятия «круг в метрах» нет, поэтому радиус
 * разворачивается в геодезический контур чистой функцией `circleToPolygon`
 * (та же функция используется на карте трека — вид зоны совпадает).
 *
 * **Порядок координат** — GeoJSON (`[lng, lat]`), в отличие от Leaflet (`[lat, lng]`).
 *
 * Карта создаётся один раз и переиспользуется (как в `LocationMap`): пересоздание
 * на каждое изменение состояния формы приводило бы к миганию тайлов.
 */
export interface GeofenceMapEditorProps {
  /** Тип зоны: определяет смысл клика (центр или вершина). */
  kind: GeofenceKind;
  /** Текущий центр зоны-круга (`null` до первого клика). */
  centerLat: number | null;
  centerLon: number | null;
  /** Радиус зоны-круга, метры. */
  radiusM: number;
  /** Вершины полигона. */
  points: GeofencePoint[];
  /** Конфигурация источника карты (растр или векторный стиль). */
  config: MapConfig;
  /** Клик по карте для зоны-круга (центр). */
  onPickCenter: (lat: number, lon: number) => void;
  /** Клик по карте для зоны-полигона (добавление вершины). */
  onAddPoint: (lat: number, lon: number) => void;
}

const SHAPE_COLOR = '#4f46e5';
const SHAPE_SOURCE = 'qmdm-editor-shape';
const SHAPE_FILL_LAYER = 'qmdm-editor-fill';
const SHAPE_LINE_LAYER = 'qmdm-editor-line';
const VERTEX_SOURCE_PREFIX = 'qmdm-editor-vertex-';

/** Верхняя граница перебора при удалении «лишних» вершин (совпадает с лимитом сервера). */
const MAX_VERTEX_CLEANUP = 100;

/** Пустая коллекция: источник остаётся валидным, когда геометрии нет. */
const EMPTY: FeatureCollection = EMPTY_FEATURE_COLLECTION;

/** Геодезический контур круга/полигон как единственная фича-полигон. */
function shapeCollection(ring: readonly LngLat[] | null): FeatureCollection {
  if (!ring || ring.length < 3) return EMPTY;
  return { type: 'FeatureCollection', features: [polygonFeature(closeLngLatRing(ring))] };
}

/** Маркер центра зоны-круга: `maplibregl.Marker` принимает готовый DOM-элемент. */
function centerElement(): HTMLDivElement {
  const el = document.createElement('div');
  el.style.cssText =
    'width:12px;height:12px;border-radius:9999px;background:#fff;border:3px solid #4f46e5;' +
    'box-shadow:0 1px 4px rgba(0,0,0,.35)';
  return el;
}

/** Полигон геометрии: обновляет данные существующего источника или создаёт его. */
function setShapeData(map: maplibregl.Map, data: FeatureCollection): void {
  const source = map.getSource(SHAPE_SOURCE) as maplibregl.GeoJSONSource | undefined;
  if (source) {
    source.setData(data);
    return;
  }

  map.addSource(SHAPE_SOURCE, { type: 'geojson', data });
  map.addLayer({
    id: SHAPE_FILL_LAYER,
    type: 'fill',
    source: SHAPE_SOURCE,
    paint: { 'fill-color': SHAPE_COLOR, 'fill-opacity': 0.15 },
  });
  map.addLayer({
    id: SHAPE_LINE_LAYER,
    type: 'line',
    source: SHAPE_SOURCE,
    paint: { 'line-color': SHAPE_COLOR, 'line-width': 2 },
  });
}

/** Точка вершины полигона (радиус в пикселях — круг на экране, не в метрах). */
function addVertex(map: maplibregl.Map, index: number, position: LngLat): void {
  const sourceId = `${VERTEX_SOURCE_PREFIX}${index}`;
  const data: FeatureCollection = { type: 'FeatureCollection', features: [pointFeature(position)] };

  const source = map.getSource(sourceId) as maplibregl.GeoJSONSource | undefined;
  if (source) {
    source.setData(data);
    return;
  }

  map.addSource(sourceId, { type: 'geojson', data });
  map.addLayer({
    id: `${sourceId}-layer`,
    type: 'circle',
    source: sourceId,
    paint: {
      'circle-radius': 5,
      'circle-color': SHAPE_COLOR,
      'circle-stroke-color': '#fff',
      'circle-stroke-width': 2,
    },
  });
}

/** Убирает источник и слой вершины (после удаления её из списка формы). */
function removeVertex(map: maplibregl.Map, index: number): void {
  const sourceId = `${VERTEX_SOURCE_PREFIX}${index}`;
  const layerId = `${sourceId}-layer`;
  if (map.getLayer(layerId)) map.removeLayer(layerId);
  if (map.getSource(sourceId)) map.removeSource(sourceId);
}

/** Замыкает кольцо полигона из вершин формы (порядок GeoJSON: `[lon, lat]`). */
function closeRing(points: readonly GeofencePoint[]): LngLat[] {
  return closeLngLatRing(points.map((p) => [p.lon, p.lat]));
}

export default function GeofenceMapEditor({
  kind,
  centerLat,
  centerLon,
  radiusM,
  points,
  config,
  onPickCenter,
  onAddPoint,
}: GeofenceMapEditorProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<maplibregl.Map | null>(null);
  const fittedRef = useRef(false);
  const markerRef = useRef<maplibregl.Marker | null>(null);
  /**
   * Единая функция отрисовки геометрии (контур + вершины + центр круга).
   *
   * <p>Почему одна функция, а не отдельный эффект: эффект геометрии проверяет
   * `isStyleLoaded()` и на первом рендере выходит рано (стиль ещё грузится), а `style.load`
   * восстанавливал пустую геометрию — поэтому при редактировании зоны (и особенно при
   * открытии существующей) точки/полигон/круг не показывались до следующего изменения формы.
   * Теперь и `style.load`, и смена полей вызывают одну функцию — геометрия появляется сразу.
   */
  const drawRef = useRef<() => void>(() => {});
  /**
   * Проверка WebGL выполняется **до** создания карты, в инициализаторе состояния
   * (а не в эффекте): так отказ отображается сразу, без каскадного рендера.
   */
  const [failed, setFailed] = useState(() => !isWebGLAvailable());

  // Колбэки клика храним в ref: карта создаётся один раз и не должна
  // пересоздаваться при каждом рендере формы (иначе терялся бы зум/позиция).
  const pickCenterRef = useRef(onPickCenter);
  const addPointRef = useRef(onAddPoint);
  useEffect(() => {
    pickCenterRef.current = onPickCenter;
    addPointRef.current = onAddPoint;
  }, [onPickCenter, onAddPoint]);

  // Конфигурация нужна обработчику `style.load` (он пересобирает слои фигуры после
  // смены стиля), поэтому храним её в ref — карта при этом не пересоздаётся.
  const configRef = useRef(config);
  const kindRef = useRef(kind);
  const pointsRef = useRef(points);
  const centerRef = useRef<{ lat: number | null; lon: number | null; radius: number }>({
    lat: centerLat,
    lon: centerLon,
    radius: radiusM,
  });
  useEffect(() => {
    configRef.current = config;
    kindRef.current = kind;
    pointsRef.current = points;
    centerRef.current = { lat: centerLat, lon: centerLon, radius: radiusM };
  }, [config, kind, points, centerLat, centerLon, radiusM]);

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

    // Единая отрисовка геометрии зоны: контур, вершины полигона, центр круга, центрирование.
    // Вызывается и из `style.load` (после загрузки/смены стиля), и при правке полей формы —
    // поэтому геометрия видна сразу, а не только после следующего изменения.
    drawRef.current = () => {
      const current = mapRef.current;
      if (!current) return;
      const currentKind = kindRef.current;
      const currentPoints = pointsRef.current;
      const center = centerRef.current;

      if (currentKind === 'POLYGON') {
        setShapeData(current, shapeCollection(closeRing(currentPoints)));
        // Вершины: отдельные точечные источники (кликабельные точки на карте).
        currentPoints.forEach((p, index) => addVertex(current, index, [p.lon, p.lat]));
        // Лишние вершины (удалили из списка) убираются вместе со своими источниками/слоями.
        for (let index = currentPoints.length; index < MAX_VERTEX_CLEANUP; index += 1) {
          removeVertex(current, index);
        }
        markerRef.current?.remove();
        markerRef.current = null;

        // Первый показ существующего полигона центрируем по нему.
        if (!fittedRef.current && currentPoints.length >= 3) {
          const bounds = lngLatBounds(currentPoints.map((p) => [p.lon, p.lat] as LngLat));
          if (bounds) {
            current.fitBounds(bounds, { padding: 40, maxZoom: 16, duration: 0 });
            fittedRef.current = true;
          }
        }
        return;
      }

      // CIRCLE: контур строится из центра и радиуса (в метрах).
      currentPoints.forEach((_, index) => removeVertex(current, index));
      if (center.lat == null || center.lon == null) {
        setShapeData(current, EMPTY);
        markerRef.current?.remove();
        markerRef.current = null;
        return;
      }

      const ring = circleToPolygon(center.lat, center.lon, Math.max(center.radius, 1));
      setShapeData(current, shapeCollection(ring));

      if (!markerRef.current) {
        markerRef.current = new maplibregl.Marker({ element: centerElement() })
          .setLngLat([center.lon, center.lat])
          .addTo(current);
      } else {
        markerRef.current.setLngLat([center.lon, center.lat]);
      }

      // Первый показ геометрии центрируем по ней; далее положение карты не трогаем,
      // чтобы пользователь не терял выбранный вид при правке полей формы.
      if (!fittedRef.current) {
        const bounds = lngLatBounds(ring);
        if (bounds) {
          current.fitBounds(bounds, { padding: 40, maxZoom: 16, duration: 0 });
          fittedRef.current = true;
        }
      }
    };

    map.on('click', (e: maplibregl.MapMouseEvent) => {
      // Оба колбэка вызываются всегда: родитель сам решает по типу зоны,
      // что делать с координатами клика (см. `Geofences.tsx`).
      addPointRef.current(e.lngLat.lat, e.lngLat.lng);
      pickCenterRef.current(e.lngLat.lat, e.lngLat.lng);
    });

    // Смена стиля (настройки источника) удаляет пользовательские источники и слои —
    // восстанавливаем геометрию зоны. Тот же код, что и при правке полей формы
    // (`drawRef`), поэтому при открытии карты с готовыми данными всё видно сразу.
    map.on('style.load', () => drawRef.current());

    return () => {
      markerRef.current?.remove();
      markerRef.current = null;
      drawRef.current = () => {};
      map.remove();
      mapRef.current = null;
      fittedRef.current = false;
    };
  }, [failed]);

  // Смена источника карты из раздела «Настройки» — без перезагрузки страницы.
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;
    map.setStyle(mapStyleValue(config));
  }, [config]);

  // Геометрия зоны: перерисовывается при каждом изменении полей формы. Если стиль ещё
  // не загружен, ничего не делаем — отрисовку выполнит `style.load` (см. `drawRef`).
  useEffect(() => {
    const map = mapRef.current;
    if (!map || !map.isStyleLoaded()) return;
    drawRef.current();
  }, [kind, centerLat, centerLon, radiusM, points]);

  if (failed) {
    return (
      <div
        className="h-80 w-full rounded-lg border border-amber-200 dark:border-amber-500/30 bg-amber-50 dark:bg-amber-500/10 flex items-center justify-center p-4"
        role="application"
        aria-label="Карта геозоны"
      >
        <p className="text-xs text-amber-800 dark:text-amber-300 text-center max-w-sm">
          Карта недоступна: браузер не смог создать графический контекст (WebGL). Координаты
          зоны можно задать полями ниже.
        </p>
      </div>
    );
  }

  return (
    <div
      ref={containerRef}
      className="h-80 w-full rounded-lg border border-gray-100"
      role="application"
      aria-label="Карта геозоны"
    />
  );
}
