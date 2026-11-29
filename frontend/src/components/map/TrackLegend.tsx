import { GAP_COLOR, SPEED_BANDS } from '../../utils/track';

/**
 * Легенда карты трека.
 *
 * <p>Правило, из-за которого легенда обязательна, а не «украшение»: цвет линии
 * кодирует скорость, но смысл нельзя передавать **одним** цветом (WCAG 1.4.1).
 * Поэтому у каждой полосы есть текстовая подпись, а разрыв и стоянка различаются
 * ещё и формой (штрих / круг), а не только оттенком.
 */

export interface TrackLegendProps {
  /** Есть ли в треке разрывы — иначе пояснение про штрих лишнее. */
  showGaps: boolean;
  /** Показаны ли стоянки. */
  showStops: boolean;
  /** Показан ли слой точек трека. */
  showPoints: boolean;
}

const ITEM_CLASS = 'inline-flex items-center gap-1';

export default function TrackLegend({ showGaps, showStops, showPoints }: TrackLegendProps) {
  return (
    <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 text-[11px] text-gray-600">
      <span className="text-gray-400">Скорость линии:</span>
      {SPEED_BANDS.map((band) => (
        <span key={band.minKmh} className={ITEM_CLASS}>
          <span
            aria-hidden="true"
            className="h-1.5 w-4 rounded-sm"
            style={{ backgroundColor: band.color }}
          />
          {band.label}
        </span>
      ))}

      {showGaps ? (
        <span className={ITEM_CLASS}>
          <span
            aria-hidden="true"
            className="h-0 w-4 border-t-2 border-dashed"
            style={{ borderColor: GAP_COLOR }}
          />
          нет данных (пропуск выгрузки)
        </span>
      ) : null}

      {showStops ? (
        <span className={ITEM_CLASS}>
          <span
            aria-hidden="true"
            className="h-3 w-3 rounded-full border border-violet-700 bg-violet-600/20"
          />
          стоянка (размер — длительность)
        </span>
      ) : null}

      {showPoints ? (
        <span className={ITEM_CLASS}>
          <span aria-hidden="true" className="h-1.5 w-1.5 rounded-full bg-indigo-900" />
          точка трека (на масштабе — кластер)
        </span>
      ) : null}
    </div>
  );
}
