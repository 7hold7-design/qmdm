import type { InfoExportRow } from './buildInfoRows';

const escapeHtml = (s: string) =>
  String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');

export function exportToPdf(rows: InfoExportRow[], title: string) {
  if (!rows.length) return;

  // Группируем по разделу, сохраняя порядок
  const sections = new Map<string, InfoExportRow[]>();
  for (const r of rows) {
    if (!sections.has(r.section)) sections.set(r.section, []);
    sections.get(r.section)!.push(r);
  }

  const sectionsHtml = Array.from(sections.entries())
    .map(([section, items]) => `
      <section>
        <h2>${escapeHtml(section)}</h2>
        <table>
          <colgroup><col style="width:42%"><col style="width:58%"></colgroup>
          <tbody>
            ${items.map(i => `
              <tr>
                <th>${escapeHtml(i.field)}</th>
                <td>${escapeHtml(i.value)}</td>
              </tr>
            `).join('')}
          </tbody>
        </table>
      </section>
    `)
    .join('');

  const html = `<!DOCTYPE html>
<html lang="ru">
<head>
  <meta charset="utf-8" />
  <title>${escapeHtml(title)}</title>
  <style>
    * { box-sizing: border-box; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;
      margin: 0;
      padding: 24px;
      color: #111827;
      font-size: 12px;
      line-height: 1.45;
    }
    h1 { font-size: 20px; margin: 0 0 4px; }
    .meta { color: #6b7280; font-size: 11px; margin-bottom: 20px; }
    section { margin-bottom: 20px; page-break-inside: auto; }
    h2 {
      font-size: 13px;
      margin: 16px 0 8px;
      padding: 6px 8px;
      background: #f3f4f6;
      border-left: 3px solid #6366f1;
    }
    table {
      width: 100%;
      border-collapse: collapse;
      font-size: 11.5px;
      page-break-inside: auto;
    }
    tr { page-break-inside: avoid; }
    th, td {
      border: 1px solid #e5e7eb;
      padding: 5px 8px;
      text-align: left;
      vertical-align: top;
      word-break: break-word;
    }
    th { background: #fafafa; color: #374151; font-weight: 600; }
    @media print {
      @page { size: A4; margin: 12mm; }
      body { padding: 0; }
      h2 { background: #f3f4f6 !important; -webkit-print-color-adjust: exact; print-color-adjust: exact; }
      th { background: #fafafa !important; -webkit-print-color-adjust: exact; print-color-adjust: exact; }
    }
  </style>
</head>
<body>
  <h1>${escapeHtml(title)}</h1>
  <div class="meta">Сформировано: ${escapeHtml(new Date().toLocaleString('ru-RU'))}</div>
  ${sectionsHtml}
</body>
</html>`;

  const w = window.open('', '_blank', 'width=1000,height=800');
  if (!w) {
    alert('Разрешите всплывающие окна, чтобы экспортировать в PDF');
    return;
  }
  w.document.open();
  w.document.write(html);
  w.document.close();
  w.focus();

  // Даём браузеру время отрисовать, затем открываем диалог печати
  const trigger = () => {
    try { w.print(); } catch { /* ignore */ }
  };
  if (w.document.readyState === 'complete') {
    setTimeout(trigger, 250);
  } else {
    w.addEventListener('load', () => setTimeout(trigger, 250));
  }
}
