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
 * Ссылка «Открыть точку на карте» — на **собственную** страницу панели `/map-point`.
 *
 * <p><b>Почему не внешний просмотрщик.</b> Ранее точка открывалась во встроенном
 * просмотрщике TileServer GL (`<origin>/styles/<style>/#z/lat/lon`). Он центрирует
 * карту по хэшу, но **метку не рисует** — администратор видел область, а не точку
 * (проверено на проде: карта `VECTOR` через `maps.qrity.kz`, метки нет). Своя страница
 * использует тот же источник тайлов панели (`LocationMap`) и **гарантированно** ставит
 * маркер, не завися от возможностей стороннего вьюера.
 *
 * <p>Адрес относительный (same-origin): сессия панели (JWT в `localStorage`) действует,
 * страница защищена `ProtectedRoute`.
 */
export function buildPointMapHref(lat: number, lon: number, label?: string, back?: string): string {
  const params = new URLSearchParams({ lat: String(lat), lon: String(lon) });
  const trimmed = label?.trim();
  if (trimmed) params.set('label', trimmed);
  // `back` — путь возврата со страницы точки (обычно карточка устройства или «Тревоги»).
  const backPath = back?.trim();
  if (backPath) params.set('back', backPath);
  return `/map-point?${params.toString()}`;
}