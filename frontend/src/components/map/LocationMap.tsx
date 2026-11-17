import { useEffect, useRef } from 'react';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import type { LatLng } from '../../utils/track';

/**
 * Тонкая обёртка над Leaflet (без `react-leaflet`: его лицензия Hippocratic-2.1
 * несовместима с политикой проекта, а Leaflet — BSD-2-Clause).
 *
 * Инстанс карты создаётся один раз и переиспользуется: родитель (`DeviceDetail`)
 * перерисовывается по таймеру `useTick(15s)`, и пересоздание карты каждый раз
 * приводило бы к миганию и повторной загрузке тайлов.
 */

export interface LocationMapProps {
  /** Точки трека в порядке возрастания времени. */
  points: LatLng[];
  /** Шаблон URL растровых тайлов: `{z}`/`{x}`/`{y}` подставляет Leaflet. */
  tilesUrl: string;
  /** Шаблон URL вторичного слоя (подписи) — опционально. */
  labelsUrl?: string;
  /** Атрибуция источника тайлов (для OSM обязательна — лицензия ODbL). */
  attribution?: string;
  /** Максимальный зум (выше maxNativeZoom — растяжение, но карта остаётся рабочей). */
  maxZoom?: number;
  /** Натуральный максимальный зум источника тайлов. */
  maxNativeZoom?: number;
  /** Отступ от границ трека при центрировании, в пикселях. */
  padding?: number;
  /**
   * Геозоны, влияющие на оповещения этого устройства (B2.5). Пустой массив —
   * слой зон не создаётся. Фильтрацию по группе/конфигурации выполняет вызывающий
   * (`utils/geofence.ts`), карта только рисует переданное.
   */
  zones?: GeofenceOverlay[];
}

/** Геозона для отрисовки поверх карты: геометрия + подпись подсказки. */
export interface GeofenceOverlay {
  /** Ключ Leaflet-слоя (используется как React-ключ при перерисовке). */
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
  /** Текст всплывающей подсказки. */
  tooltip: string;
}

/** Атрибуция по умолчанию — данные OSM требуют указания авторства (ODbL). */
const AT_TOP = { attribution: '&copy; OpenStreetMap contributors' } as const;

/** Имя панели геозон: отдельный слой с z-index ниже трека (`overlayPane` = 400). */
const ZONE_PANE = 'geofencePane';

/**
 * Стиль геозон на карте трека (B2.5). Отличается от стиля редактора геозон
 * (`GeofenceMapEditor`, индиго): здесь зона — справочный слой поверх трека,
 * поэтому цвет приглушённый, линия штриховая — трек остаётся главным объектом.
 *
 * `pane` обязателен именно здесь: в Leaflet опция `pane` у `LayerGroup` **не**
 * наследуется дочерними слоями (группа лишь вызывает `addLayer`), поэтому панель
 * задаётся каждому контуру отдельно — иначе заливка зоны перекрыла бы трек.
 */
const ZONE_STYLE: L.PathOptions = {
  pane: ZONE_PANE,
  color: '#b45309',
  weight: 1.5,
  dashArray: '5 4',
  fillColor: '#f59e0b',
  fillOpacity: 0.08,
};

/**
 * Гарантирует существование панели геозон. `pane` должен быть создан до того,
 * как в него добавят слой, — поэтому создаём лениво прямо перед отрисовкой зон.
 */
function ensureZonePane(map: L.Map): void {
  if (!map.getPane(ZONE_PANE)) {
    map.createPane(ZONE_PANE).style.zIndex = '350';
  }
}

/** Маркер-«флажок» рисуем через divIcon: L.Icon.Default ломается в бандлерах (пути к PNG). */
function markerIcon(color: string, label: string): L.DivIcon {
  return L.divIcon({
    className: '',
    html:
      `<div style="display:flex;align-items:center;justify-content:center;` +
      `width:22px;height:22px;border-radius:9999px;background:${color};` +
      `border:2px solid #fff;box-shadow:0 1px 4px rgba(0,0,0,.35);` +
      `color:#fff;font-size:11px;font-weight:700;line-height:1">${label}</div>`,
    iconSize: [22, 22],
    iconAnchor: [11, 11],
  });
}

export default function LocationMap({
  points,
  tilesUrl,
  labelsUrl,
  attribution = AT_TOP.attribution,
  maxZoom = 22,
  maxNativeZoom = 19,
  padding = 30,
  zones,
}: LocationMapProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const tileRef = useRef<L.TileLayer | null>(null);
  const labelsRef = useRef<L.TileLayer | null>(null);
  const lineRef = useRef<L.Polyline | null>(null);
  const markersRef = useRef<L.LayerGroup | null>(null);
  const zonesRef = useRef<L.LayerGroup | null>(null);
  const fittedRef = useRef(false);

  // Создание карты — один раз (карта переживает смену настроек тайлов).
  useEffect(() => {
    if (!containerRef.current || mapRef.current) return;

    const map = L.map(containerRef.current, {
      zoomControl: true,
      attributionControl: true,
      minZoom: 3,
      // Верхняя граница карты фиксирована: maxNativeZoom меняется, растяжение — нет.
      maxZoom: 22,
    });
    mapRef.current = map;

    lineRef.current = L.polyline([], {
      color: '#4f46e5',
      weight: 3,
      opacity: 0.85,
    }).addTo(map);

    markersRef.current = L.layerGroup().addTo(map);

    // Панель геозон создаётся здесь же, чтобы карта знала о ней до первого рендера
    // зон (внутри группы `pane` не наследуется — см. `ZONE_STYLE`).
    ensureZonePane(map);
    zonesRef.current = L.layerGroup().addTo(map);

    return () => {
      map.remove();
      mapRef.current = null;
      tileRef.current = null;
      labelsRef.current = null;
      lineRef.current = null;
      markersRef.current = null;
      zonesRef.current = null;
      fittedRef.current = false;
    };
  }, []);

  // Слой тайлов: пересоздаётся при изменении настроек из раздела «Настройки»
  // (URL/зум/атрибуция приходят с сервера и могут меняться без перезагрузки страницы).
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;

    if (tileRef.current) {
      map.removeLayer(tileRef.current);
      tileRef.current = null;
    }
    if (labelsRef.current) {
      map.removeLayer(labelsRef.current);
      labelsRef.current = null;
    }

    tileRef.current = L.tileLayer(tilesUrl, {
      attribution,
      maxZoom,
      maxNativeZoom,
    }).addTo(map);

    if (labelsUrl) {
      labelsRef.current = L.tileLayer(labelsUrl, { maxZoom, maxNativeZoom }).addTo(map);
    }
  }, [tilesUrl, labelsUrl, attribution, maxZoom, maxNativeZoom]);

  // Слой геозон (B2.5): рисуется поверх тайлов, но под треком. Геометрия зон
  // меняется редко (правка в разделе «Геозоны»), поэтому слой полностью
  // пересобирается при изменении набора зон — это проще и безопаснее, чем
  // диффование контуров по id.
  useEffect(() => {
    const zonesLayer = zonesRef.current;
    const map = mapRef.current;
    if (!zonesLayer || !map) return;

    // Страховка: панель могла быть удалена вместе с картой при пересоздании
    // (Leaflet сбрасывает панели в `map.remove()`), поэтому гарантируем её здесь.
    ensureZonePane(map);

    zonesLayer.clearLayers();
    if (!zones || zones.length === 0) return;

    for (const zone of zones) {
      const tooltip = zone.tooltip;

      if (zone.kind === 'POLYGON') {
        const ring = (zone.points ?? []).map((p) => [p.lat, p.lon] as L.LatLngTuple);
        if (ring.length < 3) continue;      // неполный полигон не рисуем (сервер его отвергнет)
        L.polygon(ring, ZONE_STYLE)
          .bindTooltip(tooltip, { direction: 'top' })
          .addTo(zonesLayer);
        continue;
      }

      if (zone.centerLat == null || zone.centerLon == null) continue;
      L.circle([zone.centerLat, zone.centerLon], {
        ...ZONE_STYLE,
        radius: Math.max(zone.radiusM ?? 0, 1),   // нулевой радиус Leaflet превращает в точку
      })
        .bindTooltip(tooltip, { direction: 'top' })
        .addTo(zonesLayer);
    }
  }, [zones]);

  // Данные трека: обновляем линии/маркеры без пересоздания карты.
  useEffect(() => {
    const map = mapRef.current;
    const line = lineRef.current;
    const markers = markersRef.current;
    if (!map || !line || !markers) return;

    line.setLatLngs(points);
    markers.clearLayers();

    if (points.length === 0) {
      return;
    }

    const first = points[0];
    const last = points[points.length - 1];
    L.marker(first, { icon: markerIcon('#059669', 'A'), title: 'Начало трека' }).addTo(markers);
    L.marker(last, { icon: markerIcon('#dc2626', 'B'), title: 'Конец трека' }).addTo(markers);

    if (points.length === 1) {
      map.setView(last, Math.max(maxNativeZoom, 14));
      fittedRef.current = true;
      return;
    }

    // Центрируем только при первом появлении данных: иначе каждое обновление
    // (в т.ч. по SSE) сбрасывало бы пользовательский зум/позицию.
    if (!fittedRef.current) {
      map.fitBounds(L.latLngBounds(points), { padding: [padding, padding], maxZoom: 17 });
      fittedRef.current = true;
    }
  }, [points, padding, maxNativeZoom]);

  return <div ref={containerRef} className="h-80 w-full rounded-lg" />;
}
