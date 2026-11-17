import type { MapSettings } from '../../types';
import {
  DEFAULT_TILES_URL,
  DEFAULT_MAX_NATIVE_ZOOM,
  DEFAULT_ATTRIBUTION,
  buildTileServerUrl,
} from '../../config/map';

/**
 * Справочник готовых источников тайлов для формы настроек карты.
 *
 * Вынесен из компонента в отдельный модуль: файл компонента должен экспортировать
 * только компонент (`react-refresh/only-export-components`) — как `components/users/roles.ts`.
 */

export interface TilePreset {
  /** Ключ пресета (значение для `key` в списке). */
  key: string;
  /** Подпись кнопки. */
  label: string;
  /** Подсказка (`title`). */
  hint: string;
  /** Значения, которые подставляются в форму. */
  settings: MapSettings;
}

/** Готовые пресеты источников — чтобы не набирать шаблон вручную. */
export const TILE_PRESETS: TilePreset[] = [
  {
    key: 'osm',
    label: 'OpenStreetMap (внешний)',
    hint: 'Публичный тайлсервер OSM. Доступен из интернета, без своей инфраструктуры.',
    settings: {
      tilesUrl: DEFAULT_TILES_URL,
      maxNativeZoom: DEFAULT_MAX_NATIVE_ZOOM,
      attribution: DEFAULT_ATTRIBUTION,
    },
  },
  {
    key: 'tileserver-basic',
    label: 'Свой TileServer GL (стиль basic)',
    hint: 'Собственный TileServer: https://<хост>/styles/basic/{z}/{x}/{y}.png',
    settings: {
      tilesUrl: buildTileServerUrl('https://maps.qrity.kz', 'basic'),
      maxNativeZoom: 14,
      attribution: DEFAULT_ATTRIBUTION,
    },
  },
  {
    key: 'tileserver-streets',
    label: 'Свой TileServer GL (стиль streets)',
    hint: 'Собственный TileServer со стилем streets.',
    settings: {
      tilesUrl: buildTileServerUrl('https://maps.qrity.kz', 'streets'),
      maxNativeZoom: 14,
      attribution: DEFAULT_ATTRIBUTION,
    },
  },
];

/** Общие классы полей ввода формы настроек. */
export const SETTINGS_FIELD_CLS =
  'w-full px-3 py-2 border border-gray-200 rounded-lg focus:outline-none focus:ring-2 ' +
  'focus:ring-primary-500/20 focus:border-primary-500 text-sm disabled:bg-gray-50 disabled:text-gray-500';
