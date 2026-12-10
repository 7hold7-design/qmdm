import { useServersStatus } from '../../api/stats';
import {
  Cpu,
  MemoryStick,
  HardDrive,
  Gauge as GaugeIcon,
  Server,
  AlertTriangle,
  CheckCircle2,
  XCircle,
  Clock,
} from 'lucide-react';
import type { LucideIcon } from 'lucide-react';

/** Человекочитаемые имена зависимостей по имени health-индикатора backend. */
const SERVICE_LABELS: Record<string, string> = {
  db: 'PostgreSQL',
  redis: 'Redis',
  rabbit: 'RabbitMQ',
  diskSpace: 'Дисковое пространство',
  ping: 'Ядро (ping)',
  mqtt: 'MQTT-брокер',
};

/** Байты в человекочитаемый вид (ГБ/МБ). */
function formatBytes(bytes: number): string {
  if (bytes < 0) return '—';
  const gb = bytes / 1024 ** 3;
  if (gb >= 1) return `${gb.toFixed(1)} ГБ`;
  const mb = bytes / 1024 ** 2;
  return `${mb.toFixed(0)} МБ`;
}

function formatUptime(seconds: number): string {
  const d = Math.floor(seconds / 86400);
  const h = Math.floor((seconds % 86400) / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  if (d > 0) return `${d} д ${h} ч`;
  if (h > 0) return `${h} ч ${m} мин`;
  return `${m} мин`;
}

interface GaugeProps {
  label: string;
  /** Процент (или -1 = «неизвестно»). */
  pct: number;
  icon: LucideIcon;
  caption?: string;
}

/** Гейдж с текстовым значением (не только цвет — WCAG 1.4.1). */
function Gauge({ label, pct, icon: Icon, caption }: GaugeProps) {
  const value = pct < 0 ? null : pct;
  const barClass =
    value === null
      ? 'bg-gray-400'
      : value >= 85
        ? 'bg-red-500'
        : value >= 70
          ? 'bg-amber-500'
          : 'bg-emerald-500';
  return (
    <div className="bg-surface rounded-xl border border-border p-4">
      <div className="flex items-center justify-between mb-2">
        <span className="flex items-center text-sm font-medium text-gray-600">
          <Icon className="h-4 w-4 mr-1.5 text-gray-400" aria-hidden="true" />
          {label}
        </span>
        <span className="text-sm font-semibold text-gray-900">
          {value === null ? '—' : `${value}%`}
        </span>
      </div>
      <div className="h-2 w-full rounded-full bg-gray-100 overflow-hidden">
        <div className={`h-2 rounded-full ${barClass}`} style={{ width: `${value ?? 0}%` }} />
      </div>
      {caption ? <p className="mt-2 text-xs text-gray-400">{caption}</p> : null}
    </div>
  );
}

/**
 * Панель состояния серверов для дашборда: нагрузка хоста (CPU/RAM/диск), JVM и доступность
 * зависимостей контура. Источник — `GET /api/stats/servers` (локальные метрики backend).
 * Секретов не отображает; недоступная метрика показывается как «—», а не как ошибка.
 */
export default function ServersPanel() {
  const { data, isLoading } = useServersStatus();

  if (isLoading && !data) {
    return <p className="text-sm text-gray-500">Загрузка состояния серверов…</p>;
  }
  if (!data) {
    return <p className="text-sm text-gray-500">Нет данных о состоянии серверов.</p>;
  }

  const { host, jvm, services, warnings } = data;
  const primaryDisk = host.disks?.[0];
  const diskCaption =
    primaryDisk && primaryDisk.totalBytes > 0
      ? `${primaryDisk.label}: ${formatBytes(primaryDisk.usedBytes)} из ${formatBytes(primaryDisk.totalBytes)}`
      : undefined;

  return (
    <div className="space-y-4">
      {/* Предупреждения: показываем только когда есть, что сказать */}
      {warnings.length > 0 ? (
        <div
          role="status"
          className="flex items-start gap-2 rounded-lg border border-amber-200 dark:border-amber-500/30 bg-amber-50 dark:bg-amber-500/10 px-3 py-2 text-sm text-amber-800 dark:text-amber-300"
        >
          <AlertTriangle className="h-4 w-4 mt-0.5 shrink-0" aria-hidden="true" />
          <ul className="space-y-0.5">
            {warnings.map((w) => (
              <li key={w}>{w}</li>
            ))}
          </ul>
        </div>
      ) : null}

      {/* Гейджи нагрузки хоста */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <Gauge
          label="CPU"
          pct={host.cpuUsagePct}
          icon={Cpu}
          caption={`${host.cpuCores} ядер${host.loadAvg1m >= 0 ? ` · load ${host.loadAvg1m}` : ''}`}
        />
        <Gauge
          label="RAM"
          pct={host.ramUsagePct}
          icon={MemoryStick}
          caption={
            host.ramTotalBytes > 0
              ? `${formatBytes(host.ramUsedBytes)} из ${formatBytes(host.ramTotalBytes)}`
              : undefined
          }
        />
        <Gauge
          label="Диск"
          pct={primaryDisk ? primaryDisk.usagePct : -1}
          icon={HardDrive}
          caption={diskCaption}
        />
      </div>

      {/* Зависимости контура */}
      <div>
        <p className="mb-2 flex items-center text-xs font-medium uppercase tracking-wide text-gray-500">
          <Server className="h-3.5 w-3.5 mr-1.5 text-gray-400" aria-hidden="true" />
          Зависимости контура
        </p>
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2">
          {services.map((s) => (
            <div
              key={s.name}
              className="flex items-center justify-between rounded-lg border border-border px-3 py-2"
            >
              <span className="flex items-center gap-2 text-sm">
                {s.up ? (
                  <CheckCircle2 className="h-4 w-4 text-emerald-500 dark:text-emerald-400" aria-hidden="true" />
                ) : (
                  <XCircle className="h-4 w-4 text-red-500 dark:text-red-400" aria-hidden="true" />
                )}
                <span className="font-medium text-gray-700">
                  {SERVICE_LABELS[s.name] ?? s.name}
                </span>
              </span>
              <span className="text-xs text-gray-400">
                {s.up
                  ? s.latencyMs != null
                    ? `${s.latencyMs} мс`
                    : 'работает'
                  : s.detail ?? 'недоступен'}
              </span>
            </div>
          ))}
        </div>
      </div>

      {/* Процесс backend (JVM) */}
      <div className="flex flex-wrap items-center gap-x-6 gap-y-1 text-xs text-gray-500">
        <span className="flex items-center gap-1.5">
          <GaugeIcon className="h-3.5 w-3.5 text-gray-400" aria-hidden="true" />
          JVM heap: {jvm.heapUsagePct < 0 ? '—' : `${jvm.heapUsagePct}%`}
          {jvm.heapMaxBytes > 0 ? ` (${formatBytes(jvm.heapUsedBytes)} из ${formatBytes(jvm.heapMaxBytes)})` : ''}
        </span>
        <span>Потоков: {jvm.threads}</span>
        <span className="flex items-center gap-1.5">
          <Clock className="h-3.5 w-3.5 text-gray-400" aria-hidden="true" />
          Uptime: {formatUptime(jvm.uptimeSeconds)}
        </span>
      </div>
    </div>
  );
}

