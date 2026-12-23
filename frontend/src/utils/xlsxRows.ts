/**
 * Чтение XLSX для импорта устройств.
 *
 * Парсер подключается ЛЕНИВО (`import()` внутри функции): библиотека не попадает в стартовый
 * бандл панели и загружается только при фактическом импорте `.xlsx` (Vite выносит её
 * в отдельный чанк). Берётся однопоточный универсальный вход: он использует `fflate`
 * (распаковка zip) и `saxen` (разбор XML) без Node-модулей и без Web Worker — поэтому
 * одинаково работает в браузере и в проверочных Node-скриптах и не зависит от CSP/worker-src.
 *
 * Читается ПЕРВЫЙ лист (спецификация импорта); первая строка — заголовок.
 */
import { cellToString } from './importTable';

export async function readXlsxRows(file: Blob): Promise<string[][]> {
  const { readSheet } = await import('read-excel-file/universal-single-thread');
  const rows = await readSheet(file);
  return rows.map((row) => row.map((cell) => cellToString(cell)));
}
