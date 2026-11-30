import {
  ArcElement,
  BarElement,
  CategoryScale,
  Chart as ChartJS,
  Filler,
  Legend,
  LineElement,
  LinearScale,
  PointElement,
  Tooltip,
  type ChartOptions,
} from 'chart.js';
import { Bar, Doughnut, Line } from 'react-chartjs-2';
import { formatCurrency, formatNumber } from '../lib/format';

ChartJS.register(CategoryScale, LinearScale, PointElement, LineElement, ArcElement, BarElement, Filler, Tooltip, Legend);

const TEXT_COLOR = '#8d99b2';
const GRID_COLOR = 'rgba(255, 255, 255, 0.07)';
const GOLD = '#d4af37';
const GOLD_LIGHT = '#f1c75b';
const BLUE = '#5d8bff';
const GREEN = '#38c9a6';
const DOUGHNUT_COLORS = [GOLD, BLUE, GREEN, '#b07cf5', '#f08b6a', '#42b8d4'];

function tooltipValue(value: number, asCurrency: boolean): string {
  return asCurrency ? formatCurrency(value) : formatNumber(value);
}

export function LineChart({
  labels,
  values,
  label = 'Value',
  asCurrency = true,
  height = 280,
}: {
  labels: string[];
  values: number[];
  label?: string;
  asCurrency?: boolean;
  height?: number;
}) {
  const options: ChartOptions<'line'> = {
    responsive: true,
    maintainAspectRatio: false,
    interaction: { mode: 'index', intersect: false },
    plugins: {
      legend: { display: false },
      tooltip: {
        backgroundColor: '#111d34',
        borderColor: 'rgba(212, 175, 55, 0.35)',
        borderWidth: 1,
        padding: 12,
        callbacks: {
          label: (context) => ` ${label}: ${tooltipValue(context.parsed.y ?? 0, asCurrency)}`,
        },
      },
    },
    scales: {
      x: {
        grid: { display: false },
        border: { color: GRID_COLOR },
        ticks: { color: TEXT_COLOR, font: { size: 11 } },
      },
      y: {
        beginAtZero: true,
        grid: { color: GRID_COLOR },
        border: { display: false },
        ticks: {
          color: TEXT_COLOR,
          font: { size: 11 },
          callback: (value) => {
            const numeric = typeof value === 'number' ? value : Number(value);
            return asCurrency
              ? `$${new Intl.NumberFormat('en-US', { notation: 'compact', maximumFractionDigits: 1 }).format(numeric)}`
              : new Intl.NumberFormat('en-US', { notation: 'compact', maximumFractionDigits: 1 }).format(numeric);
          },
        },
      },
    },
  };

  return (
    <div style={{ height }}>
      <Line
        data={{
          labels,
          datasets: [
            {
              label,
              data: values,
              borderColor: GOLD,
              backgroundColor: 'rgba(212, 175, 55, 0.14)',
              pointBackgroundColor: GOLD_LIGHT,
              pointBorderColor: '#0b1426',
              pointBorderWidth: 2,
              pointRadius: 4,
              pointHoverRadius: 6,
              borderWidth: 2.5,
              tension: 0.38,
              fill: true,
            },
          ],
        }}
        options={options}
      />
    </div>
  );
}

export function DoughnutChart({
  labels,
  values,
  asCurrency = true,
  height = 280,
}: {
  labels: string[];
  values: number[];
  asCurrency?: boolean;
  height?: number;
}) {
  const options: ChartOptions<'doughnut'> = {
    responsive: true,
    maintainAspectRatio: false,
    cutout: '68%',
    plugins: {
      legend: {
        position: 'right',
        labels: { color: TEXT_COLOR, boxWidth: 10, boxHeight: 10, padding: 14, usePointStyle: true },
      },
      tooltip: {
        backgroundColor: '#111d34',
        borderColor: 'rgba(212, 175, 55, 0.35)',
        borderWidth: 1,
        padding: 12,
        callbacks: {
          label: (context) => ` ${context.label}: ${tooltipValue(context.parsed, asCurrency)}`,
        },
      },
    },
  };

  return (
    <div style={{ height }}>
      <Doughnut
        data={{
          labels,
          datasets: [
            {
              data: values,
              backgroundColor: DOUGHNUT_COLORS,
              borderColor: '#0b1426',
              borderWidth: 3,
              hoverOffset: 6,
            },
          ],
        }}
        options={options}
      />
    </div>
  );
}

export function BarChart({
  labels,
  values,
  label = 'Value',
  asCurrency = true,
  height = 260,
}: {
  labels: string[];
  values: number[];
  label?: string;
  asCurrency?: boolean;
  height?: number;
}) {
  const options: ChartOptions<'bar'> = {
    responsive: true,
    maintainAspectRatio: false,
    plugins: {
      legend: { display: false },
      tooltip: {
        backgroundColor: '#111d34',
        borderColor: 'rgba(212, 175, 55, 0.35)',
        borderWidth: 1,
        padding: 12,
        callbacks: {
          label: (context) => ` ${label}: ${tooltipValue(context.parsed.y ?? 0, asCurrency)}`,
        },
      },
    },
    scales: {
      x: {
        grid: { display: false },
        border: { color: GRID_COLOR },
        ticks: { color: TEXT_COLOR, font: { size: 11 } },
      },
      y: {
        beginAtZero: true,
        grid: { color: GRID_COLOR },
        border: { display: false },
        ticks: { color: TEXT_COLOR, font: { size: 11 } },
      },
    },
  };

  return (
    <div style={{ height }}>
      <Bar
        data={{
          labels,
          datasets: [
            {
              label,
              data: values,
              backgroundColor: 'rgba(93, 139, 255, 0.55)',
              hoverBackgroundColor: BLUE,
              borderColor: BLUE,
              borderWidth: 1,
              borderRadius: 6,
              maxBarThickness: 42,
            },
          ],
        }}
        options={options}
      />
    </div>
  );
}
