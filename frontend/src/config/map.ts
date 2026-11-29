/**
 * Конфигурация карт панели (MapLibre GL JS).
 *
 * Источник карты задаётся **в UI** (раздел «Настройки» → карта геолокации) и хранится
 * в БД (`app_settings`), а читается через `GET /api/settings/map`. Ранее URL «запекался»
 * в бандл на сборке (`build-arg VITE_MAP_TILES_URL`), поэтому смена источника карт
 * требовала пересборки образа.
 *
 * Поддерживаются два режима (поле `kind` в контракте):
 *   * `RASTER` — растровые тайлы `{z}/{x}/{y}.png` (внешний OSM, TileServer GL в
 *     растровом режиме, любой совместимый провайдер). Стиль собирается **синтетически**
 *     (`buildRasterStyle`) — у растрового источника стиля как файла не существует;
 *   * `VECTOR` — векторный стиль MapLibre (`style.json`, например TileServer GL):
 *     чёткость при любом зуме, меньше трафика, плавный зум.
 *
 * Лицензия MapLibre GL JS — **BSD-3-Clause** (совместима с политикой проекта);
 * `maplibre-gl` — прямая зависимость (ранее в §55 `techContext.md` значился как
 * «избыточный»: это решение пересмотрено вместе с переходом на векторные тайлы).
 */

import type { StyleSpecification } from 'maplibre-gl';

/** Конфигурация карты в режиме растровых тайлов. */
export interface RasterMapConfig {
  kind: 'RASTER';
  /** Шаблон URL тайлов целиком (с `{z}`/`{x}`/`{y}`). */
  tilesUrl: string;
  /** Натуральный максимальный зум источника (выше — тайлы растягиваются). */
  maxNativeZoom: number;
  /** Атрибуция источника (для OSM обязательна — лицензия ODbL). */
  attribution: string;
}

/** Конфигурация карты в режиме векторного стиля MapLibre. */
export interface VectorMapConfig {
  kind: 'VECTOR';
  /** URL стиля MapLibre (`style.json`) — источники и слои описывает сам стиль. */
  styleUrl: string;
}

/** Конфигурация карты: дискриминированное объединение по `kind`. */
export type MapConfig = RasterMapConfig | VectorMapConfig;

/** Внешний тайлсервер OpenStreetMap — значение по умолчанию. */
export const DEFAULT_TILES_URL = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';

/** Максимальный натуральный зум внешнего тайлсервера OSM. */
export const DEFAULT_MAX_NATIVE_ZOOM = 19;

/** Атрибуция OSM (требование лицензии ODbL). */
export const DEFAULT_ATTRIBUTION = '&copy; OpenStreetMap contributors';

/** Резервная конфигурация: показывается, пока настройка не загружена с сервера. */
export const FALLBACK_MAP_CONFIG: RasterMapConfig = {
  kind: 'RASTER',
  tilesUrl: DEFAULT_TILES_URL,
  maxNativeZoom: DEFAULT_MAX_NATIVE_ZOOM,
  attribution: DEFAULT_ATTRIBUTION,
};

/** Идентификатор источника и слоя растрового режима (стиль собирается на клиенте). */
export const RASTER_SOURCE_ID = 'qmdm-raster';
export const RASTER_LAYER_ID = 'qmdm-raster-layer';

/**
 * Собирает минимальный стиль MapLibre для растрового источника.
 *
 * Растровые тайлы не имеют `style.json`: чтобы MapLibre мог их отобразить, нужен
 * стиль, объявляющий один raster-source и один raster-layer. Атрибуция передаётся
 * на уровне источника — MapLibre сам отрисует контрол атрибуции.
 */
export function buildRasterStyle(config: RasterMapConfig): StyleSpecification {
  return {
    version: 8,
    // Пустой список глифов/спрайтов: растровому стилю они не нужны.
    sources: {
      [RASTER_SOURCE_ID]: {
        type: 'raster',
        tiles: [config.tilesUrl],
        tileSize: 256,
        maxzoom: config.maxNativeZoom,
        attribution: config.attribution,
      },
    },
    layers: [
      {
        id: RASTER_LAYER_ID,
        type: 'raster',
        source: RASTER_SOURCE_ID,
      },
    ],
  };
}

/**
 * Собирает значение для `style` карты MapLibre: объект для растра или URL стиля.
 *
 * Отдельная функция позволяет обеим картам (`LocationMap`, `GeofenceMapEditor`)
 * строить стиль единообразно и не дублировать ветвление по `kind`.
 */
export function mapStyleValue(config: MapConfig): StyleSpecification | string {
  return config.kind === 'VECTOR' ? config.styleUrl : buildRasterStyle(config);
}

/**
 * Собирает шаблон растровых тайлов из базового URL и стиля (совместимость с TileServer:
 * `{base}/styles/{style}/{z}/{x}/{y}.png`). Используется в подсказках UI.
 */
export const buildTileServerUrl = (base: string, style = 'basic'): string =>
  `${base.replace(/\/+$/, '')}/styles/${style}/{z}/{x}/{y}.png`;

/**
 * Собирает URL векторного стиля из базового URL и имени стиля
 * (`{base}/styles/{style}/style.json`) — формат TileServer GL.
 */
export const buildTileServerStyleUrl = (base: string, style = 'basic'): string =>
  `${base.replace(/\/+$/, '')}/styles/${style}/style.json`;

/**
 * Извлекает путь просмотрщика TileServer GL из настроенного URL карт.
 *
 * <p>TileServer GL отдаёт встроенный просмотрщик по адресу `<origin>/styles/<style>/`
 * (например `https://maps.qrity.kz/styles/basic/`). Тот же префикс присутствует и в
 * стиле (`VECTOR`: `/styles/basic/style.json`), и в шаблоне растровых тайлов
 * (`RASTER`: `/styles/streets/512/{z}/{x}/{y}.png`) — поэтому стиль вычисляется из
 * любого из настроенных URL. `null` — это не TileServer-разметка.
 */
function tileServerViewerBase(url: URL): { base: string; style: string } | null {
  const match = url.pathname.match(/\/styles\/([^/]+)\//);
  if (!match) return null;
  return { base: `${url.origin}/styles/${match[1]}/`, style: match[1] };
}

/** Хост официального OpenStreetMap (тайлсервер и просмотрщик). */
function isOsmHost(hostname: string): boolean {
  return hostname === 'tile.openstreetmap.org'
    || hostname === 'www.openstreetmap.org'
    || hostname === 'openstreetmap.org';
}

/**
 * Ссылка «Открыть точку на карте» для **настроенного** сервера карт.
 *
 * <p>Раньше ссылка была жёстко прибита к `openstreetmap.org`, затем — к корню своего
 * сервера (`https://maps.qrity.kz/`), но у TileServer GL просмотрщик живёт **по пути**
 * `/styles/<style>/`, поэтому корень показывал пустую страницу. Теперь адрес строится
 * под реальный сервер:
 *  * **TileServer GL** — `<origin>/styles/<style>/` + `?vector` (для `VECTOR`) +
 *    хеш `#<zoom>/<lat>/<lon>`; стиль берётся из настроенного URL (стиля или тайлов);
 *  * **OpenStreetMap** — `https://www.openstreetmap.org/?mlat=…&mlon=…#map=<zoom>/<lat>/<lon>`;
 *  * **иной сервер** — резервно просмотрщик OSM (гарантированно показывает точку),
 *    чтобы ссылка не вела на пустую страницу.
 *
 * `null` — источник не задан/некорректен (ссылка не строится; вызывающий скрывает элемент).
 */
export function buildMapPointLink(config: MapConfig, lat: number, lon: number, zoom = 16): string | null {
  const raw = config.kind === 'VECTOR' ? config.styleUrl : config.tilesUrl;
  if (!raw) return null;

  let url: URL;
  try {
    url = new URL(raw);
  } catch {
    return null;
  }

  const osmFallback = `https://www.openstreetmap.org/?mlat=${lat}&mlon=${lon}#map=${zoom}/${lat}/${lon}`;

  if (isOsmHost(url.hostname)) {
    return osmFallback;
  }

  const viewer = tileServerViewerBase(url);
  if (viewer) {
    // Просмотрщик TileServer GL: для векторного стиля нужен параметр `?vector`.
    const vectorParam = config.kind === 'VECTOR' ? '?vector' : '';
    return `${viewer.base}${vectorParam}#${zoom}/${lat}/${lon}`;
  }

  // Неизвестный сервер: надёжнее показать точку в просмотрщике OSM, чем пустую страницу.
  return osmFallback;
}
