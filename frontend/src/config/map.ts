/**
 * Конфигурация картографических тайлов панели.
 *
 * Источник тайлов задаётся **в UI** (раздел «Настройки» → карта геолокации) и хранится
 * в БД (`app_settings`), а читается через `GET /api/settings/map`. Ранее URL «запекался»
 * в бандл на сборке (`build-arg VITE_MAP_TILES_URL`), поэтому смена источника карт
 * требовала пересборки образа.
 *
 * Значения ниже — **резервные**: они используются, пока настройка не загружена
 * (первый кадр) или если сервер вернул пустой ответ. По умолчанию — внешний публичный
 * тайлсервер OpenStreetMap.
 *
 * На панели используется растровый слой (`{z}/{x}/{y}.png`): TileServer и OSM отдают PNG,
 * поэтому vector/WebGL-библиотеки не нужны (лицензия проекта допускает только BSD-подобные
 * зависимости — Leaflet подходит).
 */

/** Конфигурация тайлов карты в терминах Leaflet. */
export interface MapTileConfig {
  /** Шаблон URL тайлов целиком (с `{z}`/`{x}`/`{y}`). */
  tilesUrl: string;
  /** Натуральный максимальный зум источника (выше — тайлы растягиваются). */
  maxNativeZoom: number;
  /** Атрибуция источника (для OSM обязательна — лицензия ODbL). */
  attribution: string;
}

/** Внешний тайлсервер OpenStreetMap — значение по умолчанию. */
export const DEFAULT_TILES_URL = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';

/** Максимальный натуральный зум внешнего тайлсервера OSM. */
export const DEFAULT_MAX_NATIVE_ZOOM = 19;

/** Атрибуция OSM (требование лицензии ODbL). */
export const DEFAULT_ATTRIBUTION = '&copy; OpenStreetMap contributors';

/** Резервная конфигурация: показывается, пока настройка не загружена с сервера. */
export const FALLBACK_MAP_CONFIG: MapTileConfig = {
  tilesUrl: DEFAULT_TILES_URL,
  maxNativeZoom: DEFAULT_MAX_NATIVE_ZOOM,
  attribution: DEFAULT_ATTRIBUTION,
};

/**
 * Собирает шаблон тайлов из базового URL и стиля (совместимость с TileServer:
 * `{base}/styles/{style}/{z}/{x}/{y}.png`). Используется в подсказках UI.
 */
export const buildTileServerUrl = (base: string, style = 'basic'): string =>
  `${base.replace(/\/+$/, '')}/styles/${style}/{z}/{x}/{y}.png`;
