import React, { useId, useRef, useState } from 'react';
import { X, Upload, AlertTriangle, Download } from 'lucide-react';
import toast from 'react-hot-toast';
import { useImportDevices } from '../api/devices';
import { getApiErrorMessage } from '../utils/apiError';
import type { DeviceRequest, ImportResult } from '../types';
import { useModalDialog } from '../hooks/useModalDialog';
import {
  detectDelimiter,
  firstLine,
  parseDelimited,
  rowsToDeviceRequests,
  type ParsedImportRows,
} from '../utils/importTable';
import { readXlsxRows } from '../utils/xlsxRows';
import { downloadDeviceImportTemplate } from '../utils/deviceImportTemplate';

interface Props {
  onClose: () => void;
}

/** Верхняя граница строк: защита от «залипания» браузера на огромной таблице. */
const MAX_ROWS = 5000;

const XLSX_FILE = /\.xlsx$/i;
const JSON_FILE = /\.json$/i;

const EXAMPLE_JSON = `[
  {
    "deviceId": "tablet-001",
    "name": "Tablet #1",
    "model": "Galaxy Tab A",
    "manufacturer": "Samsung",
    "imei": "123456789012345",
    "serial": "SN123ABC",
    "groupName": "Test Group",
    "configurationName": "Test Config"
  }
]`;

const EXAMPLE_CSV = `deviceId;name;model;manufacturer;imei;serial;groupName;configurationName
tablet-001;Tablet #1;Galaxy Tab A;Samsung;123456789012345;SN123ABC;Test Group;Test Config
tablet-002;Tablet #2;Galaxy Tab A;Samsung;123456789012346;SN124ABC;Test Group;Test Config`;

export default function ImportDevicesModal({ onClose }: Props) {
  const fileRef = useRef<HTMLInputElement>(null);
  const importMut = useImportDevices();
  const titleId = useId();
  // Отдельный id для блока подсказок — связан с textarea через aria-describedby
  // (правило гайда forms: help text связан с полем программно).
  const hintId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose);
  const [file, setFile] = useState<File | null>(null);
  const [text, setText] = useState('');
  const [format, setFormat] = useState<'json' | 'csv'>('json');
  const [result, setResult] = useState<ImportResult | null>(null);
  const [fromFile, setFromFile] = useState<ParsedImportRows | null>(null);
  const [parseError, setParseError] = useState<string | null>(null);
  const [parsing, setParsing] = useState(false);

  const jsonToRows = (raw: string): ParsedImportRows => {
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) throw new Error('JSON должен быть массивом объектов');
    const requests = parsed as DeviceRequest[];
    return { requests, dataRowCount: requests.length, ignoredColumns: [] };
  };

  const parseText = (raw: string, name?: string): ParsedImportRows => {
    if (name && JSON_FILE.test(name)) return jsonToRows(raw);
    const trimmed = raw.trim();
    if (trimmed.startsWith('[') || trimmed.startsWith('{')) return jsonToRows(raw);
    return rowsToDeviceRequests(parseDelimited(raw, detectDelimiter(firstLine(raw))));
  };

  const handleFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0];
    if (!f) return;
    setFile(f);
    setResult(null);
    setFromFile(null);
    setParseError(null);
    setText('');
    setParsing(true);
    try {
      if (XLSX_FILE.test(f.name)) {
        setFromFile(rowsToDeviceRequests(await readXlsxRows(f)));
      } else {
        setFromFile(parseText(await f.text(), f.name));
      }
    } catch (err) {
      setParseError(err instanceof Error ? err.message : 'Не удалось прочитать файл');
    } finally {
      setParsing(false);
    }
  };

  const buildRows = (): ParsedImportRows => {
    if (fromFile) return fromFile;
    if (!text.trim()) throw new Error('Пустой ввод');
    if (format === 'json') return jsonToRows(text);
    return rowsToDeviceRequests(parseDelimited(text, detectDelimiter(firstLine(text))));
  };

  const handleImport = async () => {
    try {
      const input = buildRows();
      if (input.dataRowCount > MAX_ROWS) {
        throw new Error(`Слишком много строк: ${input.dataRowCount} (максимум ${MAX_ROWS})`);
      }
      const res = await importMut.mutateAsync(input.requests);
      setResult(res);
      toast.success(`Создано: ${res.created}, обновлено: ${res.updated}, пропущено: ${res.skipped}`);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Ошибка импорта'));
    }
  };

  const resetParsed = () => {
    setFromFile(null);
    setParseError(null);
    setResult(null);
  };

  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-2xl" aria-labelledby={titleId}>
      <div className="bg-surface rounded-2xl shadow-2xl max-h-[calc(100dvh-2rem)] flex flex-col">
        <div className="flex items-center justify-between gap-3 px-4 py-4 border-b border-border flex-shrink-0 sm:px-6">
          <div className="min-w-0">
            <h2 id={titleId} className="text-lg font-semibold text-gray-900">Импорт устройств</h2>
            <p className="text-xs text-gray-500 mt-0.5">CSV, XLSX или JSON. Upsert по deviceId.</p>
          </div>
          <button
            onClick={() => dialogRef.current?.close()}
            aria-label="Закрыть"
            className="touch-target p-1 hover:bg-gray-100 rounded flex-shrink-0"
          >
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <div className="flex-1 min-h-0 overflow-auto p-4 space-y-4 sm:p-6">
          <div className="flex flex-wrap items-center gap-3">
            <input
              ref={fileRef}
              type="file"
              accept=".json,.csv,.txt,.xlsx,application/json,text/csv,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
              className="hidden"
              onChange={handleFile}
            />
            <button
              type="button"
              onClick={() => fileRef.current?.click()}
              disabled={parsing}
              className="flex items-center px-4 py-2 border border-border-strong text-gray-700 rounded-lg hover:bg-gray-50 disabled:opacity-50"
            >
              <Upload className="w-4 h-4 mr-2" />
              {file ? file.name : 'Выбрать файл'}
            </button>
            <button
              type="button"
              onClick={downloadDeviceImportTemplate}
              className="flex items-center px-4 py-2 border border-border-strong text-gray-700 rounded-lg hover:bg-gray-50"
            >
              <Download className="w-4 h-4 mr-2" />
              Скачать шаблон
            </button>
            <span className="text-sm text-gray-500">или вставьте текст ниже</span>
          </div>

          {parsing && <p className="text-sm text-gray-500">Чтение файла…</p>}

          {parseError && (
            <p className="text-sm text-red-600" role="alert">
              {parseError}
            </p>
          )}

          {fromFile && !parseError && (
            <div className="rounded-lg p-3 border border-border bg-gray-50">
              <p className="text-sm text-gray-700">
                Распознано строк: <b>{fromFile.dataRowCount}</b>
              </p>
              {fromFile.ignoredColumns.length > 0 && (
                <p className="mt-1 text-xs text-amber-600 dark:text-amber-300">
                  Проигнорированы неизвестные колонки: {fromFile.ignoredColumns.join(', ')}
                </p>
              )}
            </div>
          )}

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Формат</label>
            <select
              value={format}
              onChange={(e) => setFormat(e.target.value as 'json' | 'csv')}
              className="block w-full rounded-lg border border-border-strong sm:text-sm px-4 py-2 bg-surface"
            >
              <option value="json">JSON (массив объектов)</option>
              <option value="csv">CSV (первая строка — заголовки)</option>
            </select>
          </div>

          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Содержимое</label>
            <textarea
              value={text}
              onChange={(e) => { setText(e.target.value); setFile(null); resetParsed(); }}
              placeholder={format === 'json' ? EXAMPLE_JSON : EXAMPLE_CSV}
              aria-describedby={hintId}
              rows={10}
              className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-xs px-4 py-2 font-mono"
            />
            <p id={hintId} className="text-xs text-gray-500 mt-1">
              Поля: <code className="px-1 bg-gray-100 rounded">deviceId</code>,{' '}
              <code className="px-1 bg-gray-100 rounded">name</code>,{' '}
              <code className="px-1 bg-gray-100 rounded">model</code>,{' '}
              <code className="px-1 bg-gray-100 rounded">manufacturer</code>,{' '}
              <code className="px-1 bg-gray-100 rounded">imei</code>,{' '}
              <code className="px-1 bg-gray-100 rounded">serial</code>,{' '}
              <code className="px-1 bg-gray-100 rounded">groupName</code>,{' '}
              <code className="px-1 bg-gray-100 rounded">configurationName</code>{' '}
              (также принимаются <code className="px-1 bg-gray-100 rounded">groupId</code>,{' '}
              <code className="px-1 bg-gray-100 rounded">configurationId</code>,{' '}
              <code className="px-1 bg-gray-100 rounded">phone</code>)
            </p>
             <p className="text-xs text-gray-500 mt-1">
  <code className="px-1 bg-gray-100 rounded">groupName</code> и{' '}
  <code className="px-1 bg-gray-100 rounded">configurationName</code> —{' '}
  человекочитаемые имена (будут найдены по названию на сервере).{' '}
  Оставьте пустым, чтобы не менять. Используйте{' '}
  <code className="px-1 bg-gray-100 rounded">__none__</code>, чтобы снять.
</p>
            <p className="text-xs text-gray-500 mt-1">
              Первая строка — всегда заголовок. Разделитель CSV определяется по заголовку:
              подходит и запятая, и точка с запятой (шаблон — с «;»). В XLSX читается первый лист.
            </p>
          </div>

          {result && (
            <div className={`rounded-lg p-4 border ${
              result.errors?.length > 0
                ? 'bg-amber-50 dark:bg-amber-500/10 border-amber-200 dark:border-amber-500/30'
                : 'bg-emerald-50 dark:bg-emerald-500/10 border-emerald-200 dark:border-emerald-500/30'
            }`}>
              <div className="flex items-start gap-2">
                <AlertTriangle className={`w-4 h-4 flex-shrink-0 mt-0.5 ${
                  result.errors?.length > 0 ? 'text-amber-600 dark:text-amber-300' : 'text-emerald-600 dark:text-emerald-300'
                }`} />
                <div className="flex-1">
                  <p className="text-sm font-medium text-gray-900">
                    Создано: <b>{result.created}</b>, обновлено: <b>{result.updated}</b>, пропущено: <b>{result.skipped}</b>
                  </p>
                  {result.errors?.length > 0 && (
                    <ul className="mt-2 text-xs text-amber-800 dark:text-amber-300 list-disc list-inside max-h-32 overflow-auto">
                      {result.errors.map((msg, i) => <li key={i}>{msg}</li>)}
                    </ul>
                  )}
                </div>
              </div>
            </div>
          )}
        </div>

        <div className="flex justify-end gap-3 px-6 py-4 border-t border-border bg-gray-50 flex-shrink-0">
          <button
            onClick={() => dialogRef.current?.close()}
            disabled={importMut.isPending}
            className="px-4 py-2 border border-border-strong text-gray-700 rounded-lg hover:bg-gray-100 disabled:opacity-50"
          >
            {result ? 'Закрыть' : 'Отмена'}
          </button>
          <button
            onClick={handleImport}
            disabled={importMut.isPending || parsing || (!fromFile && !text.trim())}
            className="inline-flex items-center px-4 py-2 bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 disabled:opacity-50 font-medium"
          >
            <Upload className="w-4 h-4 mr-2" />
            {importMut.isPending ? 'Импорт…' : 'Импортировать'}
          </button>
        </div>
      </div>
    </dialog>
  );
}
