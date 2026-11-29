import type { AuditLogEntry } from '../types';

/**
 * Человекочитаемые представления журнала аудита.
 *
 * <p>Зачем: журнал отвечает на вопрос «кто, что и когда сделал». Голые UUID
 * (`entityId`) и сырой JSON в колонке «Детали» заставляют администратора
 * расшифровывать записи вручную. Здесь запись превращается в понятный текст.
 *
 * <p>Важно: имена берутся из **снимка `details`** (сервер пишет `name`/`username`
 * вместе с записью), а не из текущего состояния объекта. Это убирает N+1-запросы
 * и даёт корректный результат для **удалённых** объектов — запись в журнале
 * переживает объект, о котором она сделана (`04-security-mdm.md` §7).
 */

/** Метки типов сущностей (ключи совпадают с Java `AuditService.ENTITY_*`). */
export const ENTITY_LABELS: Record<string, string> = {
  DEVICE: 'Устройство',
  CONFIGURATION: 'Конфигурация',
  GROUP: 'Группа',
  APPLICATION: 'Приложение',
  APPLICATION_VERSION: 'Версия приложения',
  COMMAND: 'Команда',
  PUSH: 'Push-сообщение',
  USER: 'Пользователь',
  SETTING: 'Настройка',
  FILE: 'Файл',
  DEVICE_LOG: 'Логи устройства',
  REPORT: 'Отчёт',
  GEOFENCE: 'Геозона',
  ALERT: 'Оповещение',
  ARTIFACT: 'Артефакт',
  CERTIFICATE: 'Сертификат',
};

/** Человекочитаемая метка типа сущности; неизвестный тип отдаём как есть. */
export const entityLabel = (type?: string | null): string =>
  type ? ENTITY_LABELS[type] ?? type : '—';

/** Поля `details`, которые считаем «именем» объекта. */
const NAME_KEYS = ['name', 'username', 'geofenceName', 'fileName', 'title'];

/** Достаёт «имя» записи из снимка `details` (если сервер его положил). */
export function nameFromDetails(row: AuditLogEntry): string | null {
  const d = row.details;
  if (!d) return null;
  for (const key of NAME_KEYS) {
    const value = d[key];
    if (typeof value === 'string' && value.trim() !== '') return value.trim();
  }
  return null;
}

/**
 * Человекочитаемое название объекта записи.
 *
 * <p>Приоритет: имя из `details` → сырой `entityId`. Если известно только имя
 * без id (например, массовая операция), отдаём имя.
 */
export function auditObjectName(row: AuditLogEntry): string {
  return nameFromDetails(row) ?? (row.entityId?.trim() || '—');
}

/** Короткий идентификатор для вторичной строки (UUID обрезаем, чтобы не шумел). */
export function shortId(id?: string | null): string | null {
  if (!id) return null;
  const trimmed = id.trim();
  if (trimmed === '') return null;
  return trimmed.length > 12 ? `${trimmed.slice(0, 8)}…` : trimmed;
}

/** Метки полей `details` (ключи совпадают с тем, что пишет backend). */
const DETAIL_LABELS: Record<string, string> = {
  username: 'Логин',
  roles: 'Роли',
  enabled: 'Включён',
  subject: 'Субъект',
  type: 'Тип',
  commandType: 'Команда',
  dangerous: 'Опасная',
  target: 'Цель',
  messageType: 'Тип сообщения',
  sent: 'Отправлено',
  sessionId: 'Сессия',
  phase: 'Фаза',
  injectionAllowed: 'Управление разрешено',
  deviceId: 'Устройство',
  deviceNumber: 'Устройство',
  kind: 'Вид',
  report: 'Отчёт',
  scope: 'Область',
  deleted: 'Удалено',
  before: 'До',
  from: 'С',
  to: 'По',
  confirmation: 'Подтверждение',
  groupId: 'Группа',
  configurationId: 'Конфигурация',
  applicationId: 'Приложение',
  bulkGroup: 'Массовая привязка',
  count: 'Количество записей',
  import: 'Импорт',
  created: 'Создано',
  updated: 'Обновлено',
  skipped: 'Пропущено',
  version: 'Версия',
  versionCode: 'Код версии',
  archType: 'Архитектура',
  url: 'Файл',
  subDir: 'Каталог',
  size: 'Размер',
  alertId: 'Оповещение',
  entityType: 'Объект',
  by: 'Инициатор',
  // Геозона-действия (G5): действие инициировано не человеком, а политикой зоны, поэтому
  // в журнале важно видеть, что именно сработало и с каким результатом.
  actionType: 'Действие',
  trigger: 'Триггер',
  result: 'Результат',
  description: 'Описание',
  detail: 'Деталь',
};

/** Человекочитаемые результаты действий геозоны (совпадают с backend `Outcome.result`). */
const GEOFENCE_RESULT_LABELS: Record<string, string> = {
  applied: 'применено',
  pending: 'ожидает устройство',
  noop: 'уже применено',
  skipped: 'пропущено (запрещено политикой)',
  failed: 'ошибка',
};

/** Триггеры действий геозоны (совпадают с `GeofenceAction.TRIGGER_*`). */
const GEOFENCE_TRIGGER_LABELS: Record<string, string> = {
  ENTER: 'вход в зону',
  EXIT: 'выход из зоны',
};

/** Справочники id → имя для подстановки вместо сырых идентификаторов. */
export interface AuditLookup {
  configurations?: ReadonlyMap<string, string>;
  groups?: ReadonlyMap<string, string>;
  applications?: ReadonlyMap<string, string>;
}

export interface AuditDetailRow {
  label: string;
  value: string;
}

/** Значение детали → читаемый текст (булево, массив, объект, строка). */
export function formatDetailValue(value: unknown): string {
  if (value === null || value === undefined) return '—';
  if (typeof value === 'boolean') return value ? 'да' : 'нет';
  if (Array.isArray(value)) return value.map((v) => String(v)).join(', ');
  if (typeof value === 'object') return JSON.stringify(value);
  return String(value);
}

/** Подставляет имя вместо id для известных ссылок (группа/конфигурация/приложение). */
function resolveReference(key: string, value: string, lookups?: AuditLookup): string {
  if (!lookups) return value;
  const map =
    key === 'groupId'
      ? lookups.groups
      : key === 'configurationId'
        ? lookups.configurations
        : key === 'applicationId'
          ? lookups.applications
          : undefined;
  if (!map) return value;
  const name = map.get(value);
  return name ? `${name} (${shortId(value) ?? value})` : (shortId(value) ?? value);
}

/**
 * Разбирает `details` в пары «человекопонятная метка → значение».
 *
 * <p>Порядок — исходный. Вложенные ссылки (группа, конфигурация, приложение)
 * заменяются на имена, если панель передала справочники.
 */
export function auditDetailRows(row: AuditLogEntry, lookups?: AuditLookup): AuditDetailRow[] {
  const details = row.details;
  if (!details) return [];

  const rows: AuditDetailRow[] = [];
  for (const [key, raw] of Object.entries(details)) {
    // `name` не дублируем в деталях — оно уже в колонке «Объект».
    if (key === 'name') continue;
    const value = formatDetailValue(raw);
    if (value === '—') continue;
    const label = DETAIL_LABELS[key] ?? key;
    rows.push({ label, value: formatKnownDetailValue(key, value, lookups) });
  }
  return rows;
}

/**
 * Человекочитаемое значение для известных полей `details`.
 *
 * <p>Для действий геозоны `result`/`trigger` — служебные коды; администратору нужно
 * видеть «применено / ожидает устройство», а не `applied`. Остальные значения
 * передаются дальше с подстановкой имён по справочникам.
 */
function formatKnownDetailValue(key: string, value: string, lookups?: AuditLookup): string {
  if (key === 'result') return GEOFENCE_RESULT_LABELS[value] ?? value;
  if (key === 'trigger') return GEOFENCE_TRIGGER_LABELS[value] ?? value;
  return resolveReference(key, value, lookups);
}

/** Было ли действие «опасным» (флаг `details.dangerous`, проставляет backend). */
export const isDangerousAction = (row: AuditLogEntry): boolean =>
  row.details?.dangerous === true;

