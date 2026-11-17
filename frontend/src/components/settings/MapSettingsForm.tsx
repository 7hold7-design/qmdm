import { useState } from 'react';
import { Map, Save, RotateCcw, Loader2, Info } from 'lucide-react';
import type { MapSettings } from '../../types';
import { DEFAULT_TILES_URL, DEFAULT_MAX_NATIVE_ZOOM, DEFAULT_ATTRIBUTION } from '../../config/map';
import { TILE_PRESETS, SETTINGS_FIELD_CLS } from './presets';
import type { TilePreset } from './presets';

/**
 * Форма настроек источника тайлов карты геолокации.
 *
 * Значения сохраняются в БД (`PUT /api/settings/map`) и применяются ко всем картам
 * панели без пересборки frontend. Хранится **полный шаблон URL** — так поддерживаются
 * любые источники: внешний OSM, собственный TileServer, коммерческий провайдер.
 *
 * Поля — обычный контролируемый ввод; ошибки валидации показывает сервер (400)
 * через toast родителя. Синхронизация с сервером после сохранения — `key` в родителе.
 */

export interface MapSettingsFormProps {
  /** Текущие значения (с сервера). */
  value: MapSettings;
  /** Идёт сохранение. */
  saving: boolean;
  /** Пользователь — администратор (иначе форма только для чтения). */
  canEdit: boolean;
  /** Вызывается кнопкой «Сохранить». */
  onSubmit: (next: MapSettings) => void;
}

export default function MapSettingsForm({ value, saving, canEdit, onSubmit }: MapSettingsFormProps) {
  const [tilesUrl, setTilesUrl] = useState(value.tilesUrl);
  const [maxNativeZoom, setMaxNativeZoom] = useState(String(value.maxNativeZoom));
  const [attribution, setAttribution] = useState(value.attribution);

  const applyPreset = (preset: TilePreset) => {
    setTilesUrl(preset.settings.tilesUrl);
    setMaxNativeZoom(String(preset.settings.maxNativeZoom));
    setAttribution(preset.settings.attribution);
  };

  const resetToDefaults = () => {
    setTilesUrl(DEFAULT_TILES_URL);
    setMaxNativeZoom(String(DEFAULT_MAX_NATIVE_ZOOM));
    setAttribution(DEFAULT_ATTRIBUTION);
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const zoom = Number.parseInt(maxNativeZoom, 10);
    onSubmit({
      tilesUrl: tilesUrl.trim(),
      maxNativeZoom: Number.isFinite(zoom) ? zoom : DEFAULT_MAX_NATIVE_ZOOM,
      attribution: attribution.trim(),
    });
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <PresetButtons canEdit={canEdit} onApply={applyPreset} onReset={resetToDefaults} />

      <TileUrlField value={tilesUrl} disabled={!canEdit} onChange={setTilesUrl} />

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <ZoomField value={maxNativeZoom} disabled={!canEdit} onChange={setMaxNativeZoom} />
        <AttributionField value={attribution} disabled={!canEdit} onChange={setAttribution} />
      </div>

      {canEdit ? (
        <div className="flex items-center gap-2 pt-1">
          <button
            type="submit"
            disabled={saving}
            className="inline-flex items-center px-4 py-2 gradient-primary text-white rounded-lg
                       hover:opacity-90 text-sm font-medium disabled:opacity-50"
          >
            {saving ? <Loader2 className="w-4 h-4 mr-2 animate-spin" /> : <Save className="w-4 h-4 mr-2" />}
            Сохранить
          </button>
          <span className="inline-flex items-center text-xs text-gray-400">
            <Map className="h-3.5 w-3.5 mr-1" />
            Применяется ко всем картам панели сразу
          </span>
        </div>
      ) : (
        <p className="inline-flex items-center text-xs text-gray-400">
          <Info className="h-3.5 w-3.5 mr-1" />
          Изменение настроек доступно только администратору
        </p>
      )}
    </form>
  );
}

interface PresetButtonsProps {
  canEdit: boolean;
  onApply: (preset: TilePreset) => void;
  onReset: () => void;
}

function PresetButtons({ canEdit, onApply, onReset }: PresetButtonsProps) {
  return (
    <div className="flex flex-wrap gap-1.5">
      {TILE_PRESETS.map((preset) => (
        <button
          key={preset.key}
          type="button"
          disabled={!canEdit}
          onClick={() => onApply(preset)}
          title={preset.hint}
          className="px-2.5 py-1 text-xs rounded-lg border border-gray-200 bg-white text-gray-600
                     hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
        >
          {preset.label}
        </button>
      ))}
      <button
        type="button"
        disabled={!canEdit}
        onClick={onReset}
        className="inline-flex items-center px-2.5 py-1 text-xs rounded-lg border border-gray-200
                   bg-white text-gray-600 hover:bg-gray-50 disabled:opacity-50 disabled:cursor-not-allowed"
      >
        <RotateCcw className="h-3 w-3 mr-1" />
        Сбросить
      </button>
    </div>
  );
}

interface FieldProps {
  value: string;
  disabled: boolean;
  onChange: (value: string) => void;
}

function TileUrlField({ value, disabled, onChange }: FieldProps) {
  return (
    <div>
      <label className="block text-sm font-medium text-gray-700 mb-1">
        Шаблон URL тайлов <span className="text-red-500">*</span>
      </label>
      <input
        type="text"
        value={value}
        disabled={disabled}
        onChange={(e) => onChange(e.target.value)}
        placeholder="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
        className={SETTINGS_FIELD_CLS}
        spellCheck={false}
      />
      <p className="mt-1 text-xs text-gray-400">
        Обязательны подстановки <code className="font-mono">{'{z}'}</code>,{' '}
        <code className="font-mono">{'{x}'}</code>, <code className="font-mono">{'{y}'}</code>.
        Допустимы только схемы <code className="font-mono">http</code>/<code className="font-mono">https</code>.
      </p>
    </div>
  );
}

function ZoomField({ value, disabled, onChange }: FieldProps) {
  return (
    <div>
      <label className="block text-sm font-medium text-gray-700 mb-1">
        Максимальный натуральный зум
      </label>
      <input
        type="number"
        min={1}
        max={22}
        value={value}
        disabled={disabled}
        onChange={(e) => onChange(e.target.value)}
        className={SETTINGS_FIELD_CLS}
      />
      <p className="mt-1 text-xs text-gray-400">
        Выше этого значения тайлы растягиваются (карта остаётся рабочей).
        Для OSM — 19, для TileServer из mbtiles — как правило 14.
      </p>
    </div>
  );
}

function AttributionField({ value, disabled, onChange }: FieldProps) {
  return (
    <div>
      <label className="block text-sm font-medium text-gray-700 mb-1">Атрибуция источника</label>
      <input
        type="text"
        value={value}
        disabled={disabled}
        onChange={(e) => onChange(e.target.value)}
        className={SETTINGS_FIELD_CLS}
      />
      <p className="mt-1 text-xs text-gray-400">
        Для данных OpenStreetMap указание авторства обязательно (лицензия ODbL).
      </p>
    </div>
  );
}
