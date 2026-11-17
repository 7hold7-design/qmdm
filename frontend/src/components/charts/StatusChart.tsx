import React from 'react';
import { PieChart, Pie, Cell, Tooltip } from 'recharts';

interface StatusChartProps {
  data: { name: string; value: number }[];
}

const COLORS = ['#3b82f6', '#10b981', '#f59e0b', '#6b7280'];

export const StatusChart: React.FC<StatusChartProps> = ({ data }) => {
  return (
    <PieChart width={500} height={250}>
      <Pie
        data={data}
        cx="50%"
        cy="50%"
        labelLine={false}
        label={({ name, percent }) => {
          const percentage = percent !== undefined ? (percent * 100).toFixed(0) : '0';
          return `${name} ${percentage}%`;
        }}
        outerRadius={80}
        dataKey="value"
      >
        {data.map((_, index) => (
          <Cell key={`cell-${index}`} fill={COLORS[index % COLORS.length]} />
        ))}
      </Pie>
      <Tooltip />
    </PieChart>
  );
};
