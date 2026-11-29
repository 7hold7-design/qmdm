/**
 * ИНВАРИАНТ ВРЕМЕНИ (вариант B: сервер работает в зоне `TZ=Asia/Almaty`).
 *
 * Backend хранит и сериализует две категории времени:
 * 1. `LocalDateTime` (+ колонки `TIMESTAMP WITHOUT TIME ZONE`) — «стенное» локальное
 *    время сервера, БЕЗ суффикса зоны: `devices.lastSeen`, `commands.*`, `alerts.createdAt`,
 *    `push_history.*`, `device_artifacts.*`, `device_log.receivedAt` и т.п.
 *    Это значение нельзя трактовать как UTC — его нужно читать как **локальное**.
 * 2. `OffsetDateTime` (+ `TIMESTAMPTZ`) — абсолютный момент С офсетом:
 *    `audit_log.createdAt`, `device_locations.receivedAt`.
 *
 * Поэтому строку без зоны разбираем как локальную, а не как UTC (`Date.parse` без зоны
 * для `YYYY-MM-DDTHH:mm` и так даёт локальное время; для `YYYY-MM-DD` — UTC, поэтому
 * date-only достраиваем до локальной полуночи явно).
 *
 * Парная функция — `toServerLocalIso` (обратное преобразование для исходящих запросов).
 */
export function parseServerDate(s?: string | null): Date | null {
  if (!s) return null;
  const hasZone = /Z|[+-]\d{2}:?\d{2}$/.test(s);
  if (hasZone) return new Date(s);
  return new Date(s.includes('T') ? s : `${s}T00:00:00`);
}

/**
 * Обратное преобразование: `Date` → строка «стенного» времени сервера (без зоны),
 * с секундной точностью.
 *
 * Симметрична `parseServerDate` и обязательна для эндпоинтов, принимающих
 * `LocalDateTime` (`/api/reports/*`, `/api/device-logs/purge`, `/api/audit`, `/api/alerts`):
 * `toISOString()` переводит в UTC и даёт сдвиг на разницу зон, поэтому отправляем то,
 * что администратор видит на часах.
 */
export function toServerLocalIso(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
    + `T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}
