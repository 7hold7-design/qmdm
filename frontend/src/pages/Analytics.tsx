import { useMemo, useState, type ReactNode } from 'react';
import { Activity, AlertCircle, FileText, Smartphone, RefreshCw } from 'lucide-react';
import { useTimeseries } from '../api/stats';
import { ActivityTimeseriesChart } from '../components/charts/ActivityTimeseriesChart';
import LoadingSpinner from '../components/ui/LoadingSpinner';
import ErrorMessage from '../components/ui/ErrorMessage';
import type { TimeseriesRange } from '../types';

/** Выбор периода. `aria-pressed` вместо `role=tablist`: это переключатель фильтра, не вкладки. */
const RANGES: { value: TimeseriesRange; label: string }[] = [
  { value: '24h', label: '24 часа' },
  { value: '7d', label: '7 дней' },
  { value: '30d', label: '30 дней' },
  { value: '90d', label: '90 дней' },
];

/**
 * Аналитика таймсерий устройств (G13).
 *
 * Отвечает на вопрос «что происходило с парком во времени»: объём логов, поток команд,
 * ошибки и темпы enrollment. Все метрики считает сервер (агрегация в SQL) — панель только
 * отображает ряд. Метрики, зависящие от абсолютного времени (геолокация, detailed info),
 * намеренно не включены: их бакетирование требует знания зоны (см. `03-api-contracts.md` §1.4).
 */
export default function Analytics() {
  const [range, setRange] = useState<TimeseriesRange>('7d');
  const { data, isLoading, error, refetch, isFetching } = useTimeseries(range);

  const totals = data?.totals;
  const points = useMemo(() => data?.points ?? [], [data]);

  if (isLoading) {
    return <LoadingSpinner size="lg" />;
  }

  if (error) {
    return <ErrorMessage message="Не удалось загрузить аналитику" onRetry={refetch} />;
  }

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
      <div className="mb-8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-gray-900">Аналитика</h1>
          <p className="mt-2 text-sm text-gray-600">
            Динамика парка: журналы, команды, ошибки и развёртывание
          </p>
        </div>
        <div className="flex items-center gap-2">
          <div
            className="inline-flex rounded-lg border border-gray-300 bg-surface p-0.5 shadow-sm"
            role="group"
            aria-label="Период аналитики"
          >
            {RANGES.map((r) => (
              <button
                key={r.value}
                type="button"
                aria-pressed={range === r.value}
                onClick={() => setRange(r.value)}
                className={`px-3 py-1.5 text-sm font-medium rounded-md transition-colors ${
                  range === r.value ? 'bg-blue-600 text-white' : 'text-gray-600 hover:bg-gray-100'
                }`}
              >
                {r.label}
              </button>
            ))}
          </div>
          <button
            onClick={() => refetch()}
            disabled={isFetching}
            className="inline-flex items-center px-4 py-2.5 bg-surface border border-gray-300 text-gray-700 rounded-lg font-medium hover:bg-gray-50 disabled:opacity-50 shadow-sm"
          >
            <RefreshCw className={`w-4 h-4 mr-2 ${isFetching ? 'animate-spin' : ''}`} />
            Обновить
          </button>
        </div>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-6 mb-6">
        <TotalCard icon={<FileText className="w-5 h-5 text-blue-600 dark:text-blue-300" />} label="Записей журнала"
          value={totals?.logs ?? 0} hint="принято сервером" bg="bg-blue-50 dark:bg-blue-500/10" />
        <TotalCard icon={<Activity className="w-5 h-5 text-violet-600 dark:text-violet-300" />} label="Команд"
          value={totals?.commands ?? 0} hint="создано администратором" bg="bg-violet-50 dark:bg-violet-500/10" />
        <TotalCard icon={<AlertCircle className="w-5 h-5 text-red-600 dark:text-red-300" />} label="Ошибок команд"
          value={totals?.failedCommands ?? 0} hint="статус FAILED" bg="bg-red-50 dark:bg-red-500/10" />
        <TotalCard icon={<Smartphone className="w-5 h-5 text-emerald-600 dark:text-emerald-300" />} label="Развёрнуто"
          value={totals?.enrollments ?? 0} hint="устройств поставлено на учёт" bg="bg-emerald-50 dark:bg-emerald-500/10" />
      </div>

      <div className="bg-surface rounded-xl shadow-sm border border-gray-100 p-6">
        <div className="flex flex-wrap justify-between items-center mb-4 gap-2">
          <div>
            <h3 className="text-lg font-semibold text-gray-800">Активность парка</h3>
            <p className="text-xs text-gray-400 mt-0.5">
              {data?.interval === 'HOUR' ? 'по часам' : 'по суткам'} · локальное время сервера
            </p>
          </div>
          <span className="text-xs text-gray-400">
            {data ? `с ${fmtEdge(data.from)} по ${fmtEdge(data.to)}` : ''}
          </span>
        </div>
        {points.length > 0 && data ? (
          <ActivityTimeseriesChart points={points} interval={data.interval} />
        ) : (
          <p className="text-sm text-gray-500 py-12 text-center">За выбранный период данных нет</p>
        )}
      </div>

      <p className="mt-4 text-xs text-gray-400">
        Ряд непрерывный: пустые интервалы показаны нулями — разрыв означает простой, а не отсутствие данных.
      </p>
    </div>
  );
}

interface TotalCardProps {
  icon: ReactNode;
  label: string;
  value: number;
  hint: string;
  bg: string;
}

function TotalCard({ icon, label, value, hint, bg }: TotalCardProps) {
  return (
    <div className="bg-surface rounded-xl shadow-sm border border-gray-100 p-6">
      <div className="flex justify-between items-start">
        <div>
          <p className="text-sm font-medium text-gray-500 mb-1">{label}</p>
          <p className="text-3xl font-bold text-gray-900">{value.toLocaleString('ru-RU')}</p>
          <p className="text-xs text-gray-400 mt-1">{hint}</p>
        </div>
        <div className={`p-3 rounded-lg ${bg}`}>{icon}</div>
      </div>
    </div>
  );
}

/** `2026-11-23 14:00:00` → `23.11.2026 14:00` (без парсинга даты в браузере). */
function fmtEdge(value: string): string {
  const [datePart, timePart] = value.split(' ');
  if (!datePart) return value;
  const [y, m, d] = datePart.split('-');
  return timePart ? `${d}.${m}.${y} ${timePart.slice(0, 5)}` : `${d}.${m}.${y}`;
}
