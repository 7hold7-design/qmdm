import type { InfoExportRow } from './buildInfoRows';

/**
 * Экспорт в CSV.
 * - Разделитель `;` — Excel в RU-локали открывает корректно.
 * - BOM (`\uFEFF`) — чтобы Excel не «съел» кириллицу.
 */
export function exportToCsv(rows: InfoExportRow[], filename: string) {
  if (!rows.length) return;

  const header = ['Раздел', 'Поле', 'Значение'];
  const lines: string[][] = [header, ...rows.map(r => [r.section, r.field, r.value])];

  const escape = (v: string) => {
    const s = String(v ?? '');
    // Экранируем, если есть разделитель, кавычка, перевод строки
    if (/[";\r\n]/.test(s)) {
      return `"${s.replace(/"/g, '""')}"`;
    }
    return s;
  };

  const csv = lines.map(line => line.map(escape).join(';')).join('\r\n');

  // BOM для Excel + UTF-8
  const blob = new Blob(['\uFEFF' + csv], {
    type: 'text/csv;charset=utf-8;',
  });

  downloadBlob(blob, filename);
}

function downloadBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function makeExportFilename(base: string, ext: string): string {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  const stamp =
    `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}` +
    `_${pad(now.getHours())}-${pad(now.getMinutes())}`;
  const safe = base.replace(/[^\p{L}\p{N}_-]+/gu, '_');
  return `${safe}_${stamp}.${ext}`;
}
