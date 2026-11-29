import React from 'react';
import {
  Area,
  AreaChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import type { TimeseriesInterval, TimeseriesPoint } from '../../types';
interface ActivityTimeseriesChartProps {
  points: TimeseriesPoint[];
  interval: TimeseriesInterval;
}

/**
 * Ряд «активность парка» (G13): логи, команды, ошибки, enrollment по бакетам.
 *
 * Метрика «логи» на порядок больше остальных, поэтому вынесена на **свою** левую ось:
 * на общей оси команды/enrollment визуально «прилипали» бы к нулю.
 */
export const ActivityTimeseriesChart: React.FC<ActivityTimeseriesChartProps> = ({ points, interval }) => {
  // Точка бакета приходит без зоны (`2026-11-23 14:00:00`) — подпись берём как есть,
  // чтобы ось показывала «стенное» время сервера (инвариант §1.4), а не пересчёт браузера.
  const data = points.map((p) => ({
    label: formatBucket(p.bucket, interval),
    logs: p.logs,
    commands: p.commands,
    failedCommands: p.failedCommands,
    enrollments: p.enrollments,
  }));

  return (
    <ResponsiveContainer width="100%" height={320}>
      <AreaChart data={data} margin={{ top: 10, right: 20, left: 0, bottom: 0 }}>
        <CartesianGrid strokeDasharray="3 3" />
        <XAxis dataKey="label" tick={{ fontSize: 11 }} minTickGap={24} />
        <YAxis yAxisId="left" allowDecimals={false} tick={{ fontSize: 11 }} />
        <YAxis yAxisId="right" orientation="right" allowDecimals={false} tick={{ fontSize: 11 }} />
        <Tooltip />
        <Legend />
        <Area yAxisId="left" type="monotone" dataKey="logs" name="Логи" stroke="#3b82f6" fill="#3b82f6" fillOpacity={0.15} />
        <Area yAxisId="right" type="monotone" dataKey="commands" name="Команды" stroke="#8b5cf6" fill="#8b5cf6" fillOpacity={0.15} />
        <Area yAxisId="right" type="monotone" dataKey="failedCommands" name="Ошибки команд" stroke="#ef4444" fill="#ef4444" fillOpacity={0.15} />
        <Area yAxisId="right" type="monotone" dataKey="enrollments" name="Enrollment" stroke="#10b981" fill="#10b981" fillOpacity={0.15} />
      </AreaChart>
    </ResponsiveContainer>
  );
};

/** `2026-11-23 14:00:00` → `23.11 14:00` (час) либо `23.11` (день) — без парсинга даты в браузере. */
function formatBucket(bucket: string, interval: TimeseriesInterval): string {
  const [datePart, timePart] = bucket.split(' ');
  if (!datePart) return bucket;
  const [, m, d] = datePart.split('-');
  const shortDate = `${d}.${m}`;
  if (interval === 'HOUR' && timePart) {
    return `${shortDate} ${timePart.slice(0, 5)}`;
  }
  return shortDate;
}
