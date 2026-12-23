/**
 * Разбор таблиц для импорта устройств (CSV и XLSX).
 *
 * Правила (спецификация импорта):
 * - разделитель CSV определяется по СТРОКЕ ЗАГОЛОВКА: подходят и запятая, и точка с запятой
 *   (шаблон отдаётся с `;` — так его корректно открывает русский Excel);
 * - первая строка таблицы — ВСЕГДА заголовок;
 * - для XLSX читается первый лист (см. `xlsxRows.ts`).
 *
 * Функции — чистые (без DOM): их можно проверять вне браузера.
 */
import type { DeviceRequest } from '../types';

/** Поля, которые принимает импорт устройств (`POST /api/devices/import`, D12). */
export const IMPORT_FIELD_NAMES = [
  'deviceId',
  'name',
  'model',
  'manufacturer',
  'groupId',
  'configurationId',
  'groupName',
  'configurationName',
  'imei',
  'serial',
  'phone',
] as const;

export type ImportFieldName = (typeof IMPORT_FIELD_NAMES)[number];

/** Порядок колонок в скачиваемом шаблоне (человекочитаемые имена, без ID). */
export const IMPORT_TEMPLATE_COLUMNS = [
  'deviceId',
  'name',
  'model',
  'manufacturer',
  'imei',
  'serial',
  'groupName',
  'configurationName',
] as const;

const FIELD_SET: ReadonlySet<string> = new Set<string>(IMPORT_FIELD_NAMES);

function isImportFieldName(value: string): value is ImportFieldName {
  return FIELD_SET.has(value);
}

/** Убирает BOM: Excel сохраняет CSV в UTF-8 с BOM, иначе первый заголовок «склеен» с ним. */
export function stripBom(value: string): string {
  return value.charCodeAt(0) === 0xfeff ? value.slice(1) : value;
}

/** Одна ячейка XLSX → строка (числа/даты не должны уезжать в JSON как объекты). */
export function cellToString(value: string | number | boolean | Date | null | undefined): string {
  if (value === null || value === undefined) return '';
  if (value instanceof Date) return formatIsoDate(value);
  return String(value);
}

function formatIsoDate(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/**
 * Определяет разделитель по строке заголовка: запятая или точка с запятой.
 * Считаются только символы ВНЕ кавычек. При равенстве (или отсутствии обоих) — запятая.
 */
export function detectDelimiter(headerLine: string): ',' | ';' {
  let comma = 0;
  let semicolon = 0;
  let inQuotes = false;
  for (let i = 0; i < headerLine.length; i++) {
    const ch = headerLine[i];
    if (ch === '"') {
      inQuotes = !inQuotes;
    } else if (!inQuotes) {
      if (ch === ',') comma++;
      else if (ch === ';') semicolon++;
    }
  }
  return semicolon > comma ? ';' : ',';
}

/** Первая строка текста (без перевода строки) — вход для определения разделителя. */
export function firstLine(text: string): string {
  const normalized = stripBom(text);
  const match = normalized.match(/[^\r\n]*/);
  return match ? match[0] : '';
}

/** Разбор CSV (RFC 4180): кавычки `"..."`, удвоение `""`, CRLF/LF, переводы строк внутри кавычек. */
export function parseDelimited(text: string, delimiter: ',' | ';'): string[][] {
  const src = stripBom(text);
  const rows: string[][] = [];
  let row: string[] = [];
  let field = '';
  let inQuotes = false;

  const endField = () => {
    row.push(field);
    field = '';
  };
  const endRow = () => {
    endField();
    rows.push(row);
    row = [];
  };

  for (let i = 0; i < src.length; i++) {
    const ch = src[i];
    if (inQuotes) {
      if (ch === '"') {
        if (src[i + 1] === '"') {
          field += '"';
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        field += ch;
      }
      continue;
    }
    if (ch === '"') inQuotes = true;
    else if (ch === delimiter) endField();
    else if (ch === '\r') {
      if (src[i + 1] === '\n') i++;
      endRow();
    } else if (ch === '\n') endRow();
    else field += ch;
  }
  if (field.length > 0 || row.length > 0) endRow();
  return rows;
}

export interface ParsedImportRows {
  requests: DeviceRequest[];
  /** Число строк с данными (без заголовка и полностью пустых строк). */
  dataRowCount: number;
  /** Колонки заголовка, которых нет среди полей импорта (игнорируются). */
  ignoredColumns: string[];
}

/**
 * Преобразует таблицу (первая строка — заголовок) в запросы импорта.
 *
 * Пустые ячейки пропускаются — «оставьте пустым, чтобы не менять» (значение `null`/`""`
 * в `DeviceRequest` сервер трактует как «поле не задано»). Чтобы СНЯТЬ привязку
 * группы/конфигурации, используется `__none__`.
 */
export function rowsToDeviceRequests(rows: string[][]): ParsedImportRows {
  if (rows.length === 0) throw new Error('Таблица пуста');
  const headers = rows[0].map((h) => h.trim());
  if (!headers.some((h) => h.length > 0)) throw new Error('Не найдена строка заголовка');

  const ignoredColumns = headers.filter((h) => h.length > 0 && !FIELD_SET.has(h));
  const requests: DeviceRequest[] = [];

  for (let r = 1; r < rows.length; r++) {
    const cells = rows[r];
    if (cells.every((c) => c.trim() === '')) continue;
    const record: DeviceRequest = {};
    headers.forEach((header, i) => {
      if (!isImportFieldName(header)) return;
      const value = (cells[i] ?? '').trim();
      if (value !== '') record[header] = value;
    });
    requests.push(record);
  }

  if (requests.length === 0) {
    throw new Error('Нет строк с данными (нужен заголовок и хотя бы одна строка)');
  }
  return { requests, dataRowCount: requests.length, ignoredColumns };
}
