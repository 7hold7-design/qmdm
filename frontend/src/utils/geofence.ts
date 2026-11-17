import type { Geofence } from '../types';

/**
 * Чистые функции для отображения геозон на карте (B2.5).
 *
 * Смысл модуля — не «нарисовать все зоны», а показать **ровно те**, которые реально
 * влияют на оповещения этого устройства. Логика зеркалит серверную
 * (`GeofenceService.findApplicable`):
 *
 *   `enabled = true`
 *   И (`groupId` пуст ИЛИ равен группе устройства)
 *   И (`configurationId` пуст ИЛИ равен конфигурации устройства)
 *
 * Если показать все зоны, администратор увидит «зону вокруг устройства», по которой
 * оповещений не будет, и решит, что мониторинг сломан. Поэтому фильтр здесь, а не
 * в представлении.
 */

/** Область применения устройства: то, по чему сервер сопоставляет его с зонами. */
export interface DeviceScope {
  /** Группа устройства (`null`/`undefined` — без группы). */
  groupId?: string | null;
  /** Конфигурация устройства (`null`/`undefined` — не назначена). */
  configurationId?: string | null;
}

/**
 * Применима ли зона к устройству.
 *
 * `null`/`undefined` в поле зоны означает «любое значение» (зона на весь парк) —
 * так же трактует сервер. Пустая строка тоже считается «любым»: она не может
 * совпасть с реальным идентификатором, а `enabled` уже проверен отдельно.
 */
export function geofenceAppliesToDevice(zone: Geofence, scope: DeviceScope): boolean {
  if (zone.enabled === false) return false;
  if (notEmpty(zone.groupId) && zone.groupId !== notEmpty(scope.groupId)) return false;
  if (notEmpty(zone.configurationId) && zone.configurationId !== notEmpty(scope.configurationId)) {
    return false;
  }
  return true;
}

/** Зоны, влияющие на оповещения указанного устройства (в порядке из API). */
export function applicableGeofences(zones: readonly Geofence[], scope: DeviceScope): Geofence[] {
  return zones.filter((zone) => geofenceAppliesToDevice(zone, scope));
}

/** `null` при пустом/пробельном значении — единая трактовка «любое» на клиенте. */
function notEmpty(value: string | null | undefined): string | null {
  if (value == null) return null;
  const trimmed = value.trim();
  return trimmed === '' ? null : trimmed;
}

/** Человекочитаемая геометрия зоны: «круг 500 м» / «полигон, 4 вершины». */
export function geofenceGeometryLabel(zone: Geofence): string {
  if (zone.kind === 'POLYGON') {
    return `полигон, вершин: ${zone.points?.length ?? 0}`;
  }
  const radius = zone.radiusM ?? 0;
  return `круг ${formatRadius(radius)}`;
}

/** Радиус в удобных единицах: «500 м» / «1.5 км». */
export function formatRadius(meters: number): string {
  if (!Number.isFinite(meters) || meters <= 0) return '—';
  if (meters < 1000) return `${Math.round(meters)} м`;
  return `${(meters / 1000).toFixed(meters % 1000 === 0 ? 0 : 1)} км`;
}

/**
 * Подпись зоны для всплывающей подсказки на карте: имя, геометрия и область
 * применения. Область печатается словами — идентификаторы администратору не нужны.
 */
export function geofenceTooltip(zone: Geofence): string {
  const parts = [zone.name, geofenceGeometryLabel(zone)];
  if (zone.groupId) parts.push('зона группы');
  if (zone.configurationId) parts.push('зона конфигурации');
  return parts.join(' · ');
}
