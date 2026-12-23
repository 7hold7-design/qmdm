/**
 * Скачивание шаблона импорта устройств.
 *
 * Формат — CSV с разделителем `;` и BOM: только так русский Excel открывает файл одной
 * таблицей (в RU-локали запятая — десятичный разделитель, и колонки «слипаются»).
 * Импорт понимает и `;`, и `,` (разделитель определяется по строке заголовка) —
 * шаблон задаёт «правильный» для Excel вариант.
 */
import { IMPORT_TEMPLATE_COLUMNS } from './importTable';

const TEMPLATE_EXAMPLE = [
  'tablet-001',
  'Tablet #1',
  'Galaxy Tab A',
  'Samsung',
  '123456789012345',
  'SN123ABC',
  'Test Group',
  'Test Config',
];

export function downloadDeviceImportTemplate(): void {
  const rows: string[][] = [IMPORT_TEMPLATE_COLUMNS.slice(), TEMPLATE_EXAMPLE];
  const csv = rows.map((row) => row.map(escapeCell).join(';')).join('\r\n');
  const blob = new Blob(['\uFEFF' + csv], { type: 'text/csv;charset=utf-8;' });
  downloadBlob(blob, 'devices-import-template.csv');
}

/** Экранирование ячейки: кавычки/разделитель/перевод строки → в кавычки, `"` удваивается. */
function escapeCell(value: string): string {
  return /[";\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

function downloadBlob(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
