import React from 'react';
import { BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip } from 'recharts';

interface ActivityChartProps {
  /** Распределение устройств по свежести последней связи. */
  data: { label: string; count: number }[];
}

/** Диаграмма «свежесть связи устройств» (реальные данные, без заглушек). */
export const ActivityChart: React.FC<ActivityChartProps> = ({ data }) => {
  return (
    <BarChart
      width={500}
      height={250}
      data={data}
      margin={{ top: 10, right: 30, left: 0, bottom: 0 }}
    >
      <CartesianGrid strokeDasharray="3 3" />
      <XAxis dataKey="label" tick={{ fontSize: 12 }} />
      <YAxis allowDecimals={false} />
      <Tooltip formatter={(value: number) => [`${value} устр.`, 'Устройств']} />
      <Bar dataKey="count" name="Устройств" fill="#3b82f6" radius={[4, 4, 0, 0]} />
    </BarChart>
  );
};

