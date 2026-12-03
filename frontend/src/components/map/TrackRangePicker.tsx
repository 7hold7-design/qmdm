import { RefreshCw } from 'lucide-react';
import { TRACK_RANGE_PRESETS, trackRangeInputValues } from '../../utils/track';
import type { TrackSelection } from '../../types';
import TrackCustomRange from './TrackCustomRange';

/**
 * Выбор периода трека: быстрые пресеты + произвольный диапазон.
 *
 * Компонент **не вызывает `Date.now()`** — пресет передаётся наверх как ширина окна
 * (`{kind:'preset', hours}`), а абсолютные границы вычисляет `queryFn`
 * React Query. Это требование `react-hooks/purity`; побочный плюс — окно
 * «последние N часов» не «замерзает» при открытии страницы.
 */

export interface TrackRangePickerProps {
  /** Текущий выбор периода. */
  value: TrackSelection;
  /** Колбэк смены периода. */
  onChange: (selection: TrackSelection) => void;
  /**
   * Опорное время (epoch ms) для предзаполнения полей ручного ввода.
   * Приходит из данных (`latestTs` последней точки) — компонент остаётся чистым
   * и не обращается к `Date.now()` (`react-hooks/purity`).
   */
  anchor: number | null;
  /** Признак загрузки запроса трека (для индикатора). */
  loading?: boolean;
}

export default function TrackRangePicker({ value, onChange, anchor, loading }: TrackRangePickerProps) {
  const selectedPresetHours = value.kind === 'preset' ? value.hours : null;
  const inputs = trackRangeInputValues(value, anchor);

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center gap-1.5">
        {TRACK_RANGE_PRESETS.map((preset) => (
          <button
            key={preset.key}
            type="button"
            onClick={() => onChange({ kind: 'preset', hours: preset.hours })}
            className={`px-2.5 py-1 text-xs rounded-lg border transition-colors ${
              selectedPresetHours === preset.hours
                ? 'bg-indigo-600 text-white border-indigo-600'
                : 'bg-surface text-gray-600 border-gray-200 hover:bg-gray-50'
            }`}
          >
            {preset.label}
          </button>
        ))}
        {loading && <RefreshCw className="h-3.5 w-3.5 text-indigo-500 dark:text-indigo-400 animate-spin" />}
      </div>

      {/*
        `key` привязан к опорному времени: когда последняя точка подгрузилась,
        поля перемонтируются и предзаполняются актуальными границами — без
        `setState` в эффекте или в рендере.
      */}
      <TrackCustomRange
        key={anchor ?? 'no-anchor'}
        initialFrom={inputs.from}
        initialTo={inputs.to}
        onApply={(from, to) => onChange({ kind: 'custom', from, to })}
      />
    </div>
  );
}
