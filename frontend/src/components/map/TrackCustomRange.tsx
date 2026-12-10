import { useState } from 'react';
import { parseLocalInputValue } from '../../utils/track';

/**
 * Поля ручного ввода периода трека (`datetime-local`).
 *
 * Вынесены в отдельный компонент, чтобы родитель мог перемонтировать их через `key`
 * при появлении опорного времени (последней точки): так поля предзаполняются
 * без `setState` в эффекте или в рендере (запрещено `react-hooks/*`).
 */

export interface TrackCustomRangeProps {
  /** Начальное значение поля «от» (`YYYY-MM-DDTHH:mm`). */
  initialFrom: string;
  /** Начальное значение поля «до» (`YYYY-MM-DDTHH:mm`). */
  initialTo: string;
  /** Отправляет выбранные границы (epoch ms) наверх. */
  onApply: (from: number, to: number) => void;
}

export default function TrackCustomRange({
  initialFrom,
  initialTo,
  onApply,
}: TrackCustomRangeProps) {
  const [from, setFrom] = useState<string>(initialFrom);
  const [to, setTo] = useState<string>(initialTo);
  const [error, setError] = useState<string | null>(null);

  const apply = () => {
    const fromMs = parseLocalInputValue(from);
    const toMs = parseLocalInputValue(to);
    if (fromMs === null || toMs === null) {
      setError('Укажите обе границы диапазона');
      return;
    }
    if (fromMs > toMs) {
      setError('Начало позже окончания');
      return;
    }
    setError(null);
    onApply(fromMs, toMs);
  };

  return (
    <div className="space-y-1">
      <div className="flex flex-wrap items-center gap-2 text-xs text-gray-500">
        <input
          type="datetime-local"
          value={from}
          onChange={(e) => setFrom(e.target.value)}
          className="rounded-lg border border-border-strong px-2 py-1 text-xs focus:border-indigo-500 focus:ring-indigo-500"
        />
        <span>—</span>
        <input
          type="datetime-local"
          value={to}
          onChange={(e) => setTo(e.target.value)}
          className="rounded-lg border border-border-strong px-2 py-1 text-xs focus:border-indigo-500 focus:ring-indigo-500"
        />
        <button
          type="button"
          onClick={apply}
          className="px-2.5 py-1 text-xs rounded-lg bg-gray-50 text-gray-700 border border-border hover:bg-gray-100"
        >
          Показать
        </button>
      </div>

      {error && <p className="text-xs text-red-600 dark:text-red-300">{error}</p>}
    </div>
  );
}
