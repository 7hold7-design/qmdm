import { useEffect, useRef } from 'react';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import type { GeofenceKind, GeofencePoint } from '../../types';

/**
 * Редактор геометрии геозоны на карте (тонкая обёртка над Leaflet, без `react-leaflet`
 * — его лицензия Hippocratic-2.1 несовместима с политикой проекта, см. `LocationMap`).
 *
 * Выбор геометрии мышью:
 * - `CIRCLE` — одиночный клик задаёт центр, радиус вводится в форме;
 * - `POLYGON` — каждый клик добавляет вершину, контур замыкается автоматически.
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
  /** Шаблон URL тайлов (`{z}`/`{x}`/`{y}`). */
  tilesUrl: string;
  /** Натуральный максимальный зум источника тайлов. */
  maxNativeZoom: number;
  /** Атрибуция источника (для OSM обязательна — лицензия ODbL). */
  attribution: string;
  /** Клик по карте для зоны-круга (центр). */
  onPickCenter: (lat: number, lon: number) => void;
  /** Клик по карте для зоны-полигона (добавление вершины). */
  onAddPoint: (lat: number, lon: number) => void;
}

const SHAPE_COLOR = '#4f46e5';

/** Иконка центра зоны-круга: `L.Icon.Default` ломается в бандлерах (пути к PNG). */
const CENTER_ICON = L.divIcon({
  className: '',
  html:
    '<div style="width:12px;height:12px;border-radius:9999px;background:#fff;' +
    'border:3px solid #4f46e5;box-shadow:0 1px 4px rgba(0,0,0,.35)"></div>',
  iconSize: [12, 12],
  iconAnchor: [6, 6],
});

export default function GeofenceMapEditor({
  kind,
  centerLat,
  centerLon,
  radiusM,
  points,
  tilesUrl,
  maxNativeZoom,
  attribution,
  onPickCenter,
  onAddPoint,
}: GeofenceMapEditorProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const tileRef = useRef<L.TileLayer | null>(null);
  const shapeRef = useRef<L.LayerGroup | null>(null);
  const fittedRef = useRef(false);

  // Колбэки клика храним в ref: карта создаётся один раз и не должна
  // пересоздаваться при каждом рендере формы (иначе терялся бы зум/позиция).
  const pickCenterRef = useRef(onPickCenter);
  const addPointRef = useRef(onAddPoint);

  useEffect(() => {
    pickCenterRef.current = onPickCenter;
    addPointRef.current = onAddPoint;
  }, [onPickCenter, onAddPoint]);

  useEffect(() => {
    if (!containerRef.current || mapRef.current) return;

    const map = L.map(containerRef.current, {
      zoomControl: true,
      minZoom: 3,
      maxZoom: 22,
    }).setView([48.0196, 66.9237], 5); // Казахстан — рабочий регион парка

    map.on('click', (e: L.LeafletMouseEvent) => {
      // Оба колбэка вызываются всегда: родитель сам решает по типу зоны,
      // что делать с координатами клика (см. `Geofences.tsx`).
      addPointRef.current(e.latlng.lat, e.latlng.lng);
      pickCenterRef.current(e.latlng.lat, e.latlng.lng);
    });

    shapeRef.current = L.layerGroup().addTo(map);
    mapRef.current = map;

    return () => {
      map.remove();
      mapRef.current = null;
      tileRef.current = null;
      shapeRef.current = null;
      fittedRef.current = false;
    };
  }, []);

  // Слой тайлов — из раздела «Настройки» (меняется без перезагрузки страницы).
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;
    if (tileRef.current) {
      map.removeLayer(tileRef.current);
      tileRef.current = null;
    }
    tileRef.current = L.tileLayer(tilesUrl, {
      attribution,
      maxZoom: 22,
      maxNativeZoom,
    }).addTo(map);
  }, [tilesUrl, attribution, maxNativeZoom]);

  // Геометрия зоны: перерисовывается при каждом изменении полей формы.
  useEffect(() => {
    const shape = shapeRef.current;
    const map = mapRef.current;
    if (!shape || !map) return;

    shape.clearLayers();

    if (kind === 'POLYGON') {
      if (points.length > 0) {
        L.polygon(
          points.map((p) => [p.lat, p.lon] as L.LatLngTuple),
          { color: SHAPE_COLOR, weight: 2, fillOpacity: 0.15 }
        ).addTo(shape);
      }
      points.forEach((p, i) => {
        L.circleMarker([p.lat, p.lon], {
          radius: 5,
          color: '#fff',
          weight: 2,
          fillColor: SHAPE_COLOR,
          fillOpacity: 1,
        })
          .bindTooltip(`Вершина ${i + 1}`, { direction: 'top' })
          .addTo(shape);
      });
      return;
    }

    if (centerLat == null || centerLon == null) return;
    const circle = L.circle([centerLat, centerLon], {
      radius: Math.max(radiusM, 1),
      color: SHAPE_COLOR,
      weight: 2,
      fillOpacity: 0.15,
    }).addTo(shape);
    L.marker([centerLat, centerLon], { icon: CENTER_ICON }).addTo(shape);

    // Первый показ геометрии центрируем по ней; далее положение карты не трогаем,
    // чтобы пользователь не терял выбранный вид при правке полей формы.
    if (!fittedRef.current) {
      map.fitBounds(circle.getBounds(), { padding: [40, 40], maxZoom: 16 });
      fittedRef.current = true;
    }
  }, [kind, centerLat, centerLon, radiusM, points]);

  return (
    <div
      ref={containerRef}
      className="h-80 w-full rounded-lg border border-gray-100"
      role="application"
      aria-label="Карта геозоны"
    />
  );
}
