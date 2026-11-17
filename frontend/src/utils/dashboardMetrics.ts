import type { Device, DeviceInfo, DetailedInfo } from '../types';
import { getEffectiveStatus, ONLINE_THRESHOLD_MS } from './deviceStatus';
import { parseServerDate } from './date';

/**
 * Агрегаты для дашборда — считаются из реального списка устройств (`GET /api/devices`).
 *
 * Заменяют прежние заглушки (CPU/трафик/«+12% к прошлому месяцу» и т.п.), для которых
 * на сервере нет источника данных. Все значения выводятся из полей, которые backend
 * действительно отдаёт: `status`, `lastSeen`, `locked`, `configurationId`, `groupId`,
 * `info` (device.info) и `detailedInfo` (плагин deviceinfo).
 */

export interface ActivityBucket {
  /** Подпись интервала «времени последней связи». */
  label: string;
  /** Количество устройств в интервале. */
  count: number;
}

export interface RecentDevice {
  id: string;
  name: string;
  /** Ключ статуса ('ONLINE' | 'OFFLINE' | 'ACTIVE' | ...). */
  statusKey: string;
  statusLabel: string;
  statusColor: string;
  /** Время последней связи (epoch ms) или null. */
  lastSeen: number | null;
}

export interface DashboardMetrics {
  online: number;
  offline: number;
  /** Число устройств без признака последней связи. */
  neverSeen: number;
  /** Средний уровень заряда (%) по устройствам с данными; null — данных нет. */
  avgBattery: number | null;
  batterySamples: number;
  /** Средняя занятость памяти (%) по устройствам с данными; null — данных нет. */
  memoryUsedPercent: number | null;
  memorySamples: number;
  locked: number;
  /** Число различных групп, в которых есть устройства. */
  groupCount: number;
  /** Устройства без конфигурации. */
  unassigned: number;
  /** Устройства, зарегистрированные за последние 24 часа. */
  enrolledLast24h: number;
  activityBuckets: ActivityBucket[];
  /** Устройства, отсортированные по времени последней связи (новейшие первыми). */
  recent: RecentDevice[];
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** Безопасный разбор `device.info` (строка JSON или объект). */
export function parseDeviceInfo(raw: Device['info']): DeviceInfo | null {
  if (raw === undefined || raw === null) return null;
  try {
    const parsed: unknown = typeof raw === 'string' ? JSON.parse(raw) : raw;
    return isRecord(parsed) ? (parsed as DeviceInfo) : null;
  } catch {
    return null;
  }
}

/** Безопасный разбор `device.detailedInfo` (JSON-строка/массив/объект) в массив. */
export function parseDetailedInfo(raw: Device['detailedInfo']): DetailedInfo[] {
  if (raw === undefined || raw === null) return [];
  try {
    const parsed: unknown = typeof raw === 'string' ? JSON.parse(raw) : raw;
    if (Array.isArray(parsed)) return parsed as DetailedInfo[];
    if (isRecord(parsed)) return [parsed as DetailedInfo];
    return [];
  } catch {
    return [];
  }
}

/** Последняя (самая свежая по ts) запись detailed info. */
function latestDetailed(items: DetailedInfo[]): DetailedInfo | null {
  if (items.length === 0) return null;
  return items.reduce((best, cur) => ((cur.ts ?? 0) >= (best.ts ?? 0) ? cur : best));
}

/** Уровень заряда: приоритет — detailed info, затем device.info. */
function resolveBattery(device: Device): number | null {
  const detailed = latestDetailed(parseDetailedInfo(device.detailedInfo));
  const fromDetailed = detailed?.device?.batteryLevel;
  if (typeof fromDetailed === 'number') return fromDetailed;

  const info = parseDeviceInfo(device.info);
  if (info && typeof info.batteryLevel === 'number') return info.batteryLevel;
  return null;
}

/** Занятость памяти (%) из detailed info; null, если данных нет. */
function resolveMemoryUsed(device: Device): number | null {
  const detailed = latestDetailed(parseDetailedInfo(device.detailedInfo));
  const total = detailed?.device?.memoryTotal;
  const available = detailed?.device?.memoryAvailable;
  if (typeof total !== 'number' || typeof available !== 'number' || total <= 0) return null;
  const used = ((total - available) / total) * 100;
  if (!Number.isFinite(used)) return null;
  return Math.min(100, Math.max(0, used));
}

const BUCKET_OTHER = 'Никогда';
const BUCKET_24H = '> 24 ч';
const BUCKET_1H = '1–24 ч';
const BUCKET_5M = '5–60 мин';
const BUCKET_NOW = '< 5 мин';

function bucketForAge(ageMs: number | null): string {
  if (ageMs === null) return BUCKET_OTHER;
  if (ageMs < ONLINE_THRESHOLD_MS) return BUCKET_NOW;
  if (ageMs < 60 * 60 * 1000) return BUCKET_5M;
  if (ageMs < 24 * 60 * 60 * 1000) return BUCKET_1H;
  return BUCKET_24H;
}

/**
 * Считает агрегаты дашборда по реальному списку устройств.
 *
 * @param devices список устройств (`useDevices()`)
 * @param now момент расчёта (по умолчанию — текущее время)
 */
export function buildDashboardMetrics(
  devices: Device[],
  now: number = Date.now(),
): DashboardMetrics {
  let online = 0;
  let offline = 0;
  let neverSeen = 0;
  let batterySum = 0;
  let batterySamples = 0;
  let memorySum = 0;
  let memorySamples = 0;
  let locked = 0;
  let unassigned = 0;
  let enrolledLast24h = 0;

  const dayAgo = now - 24 * 60 * 60 * 1000;
  const buckets = new Map<string, number>();
  const groups = new Set<string>();
  const dated: { device: Device; lastSeen: number }[] = [];

  for (const device of devices) {
    const lastSeen = parseServerDate(device.lastSeen)?.getTime() ?? null;
    const effective = getEffectiveStatus(device.lastSeen, device.status);

    if (effective.key === 'ONLINE') online += 1;
    else if (effective.key === 'OFFLINE') offline += 1;
    if (lastSeen === null) neverSeen += 1;

    const enrolled = parseServerDate(device.enrolledAt)?.getTime() ?? 0;
    if (enrolled > dayAgo) enrolledLast24h += 1;

    if (device.locked === true) locked += 1;
    if (!device.configurationId) unassigned += 1;
    if (device.groupId) groups.add(device.groupId);

    const battery = resolveBattery(device);
    if (battery !== null) {
      batterySum += battery;
      batterySamples += 1;
    }

    const memoryUsed = resolveMemoryUsed(device);
    if (memoryUsed !== null) {
      memorySum += memoryUsed;
      memorySamples += 1;
    }

    const ageMs = lastSeen === null ? null : Math.max(0, now - lastSeen);
    const label = bucketForAge(ageMs);
    buckets.set(label, (buckets.get(label) ?? 0) + 1);

    if (lastSeen !== null) dated.push({ device, lastSeen });
  }

  dated.sort((a, b) => b.lastSeen - a.lastSeen);

  const recent: RecentDevice[] = dated.slice(0, 6).map(({ device, lastSeen }) => {
    const effective = getEffectiveStatus(device.lastSeen, device.status);
    return {
      id: device.id,
      name: device.name || device.deviceId,
      statusKey: effective.key,
      statusLabel: effective.label,
      statusColor: effective.color,
      lastSeen,
    };
  });

  const order = [BUCKET_NOW, BUCKET_5M, BUCKET_1H, BUCKET_24H, BUCKET_OTHER];
  const activityBuckets: ActivityBucket[] = order.map((label) => ({
    label,
    count: buckets.get(label) ?? 0,
  }));

  return {
    online,
    offline,
    neverSeen,
    avgBattery: batterySamples > 0 ? Math.round(batterySum / batterySamples) : null,
    batterySamples,
    memoryUsedPercent: memorySamples > 0 ? Math.round(memorySum / memorySamples) : null,
    memorySamples,
    locked,
    groupCount: groups.size,
    unassigned,
    enrolledLast24h,
    activityBuckets,
    recent,
  };
}

