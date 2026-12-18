import { Info, File as FileIcon, Folder, ChevronUp, RefreshCw } from 'lucide-react';
import { parseServerDate } from '../../utils/date';
import { formatBytes } from './artifactLabels';
import type { DeviceFileEntry } from '../../types';

/**
 * Содержимое каталога устройства (ответ на `LIST_FILES`).
 *
 * Каталог, который здесь показан, — **снимок** на момент выполнения команды: файлы на
 * устройстве могли измениться, и обновление возможно только новым запросом. Поэтому
 * кнопки навигации не «синхронизируют» состояние, а отправляют новую команду.
 *
 * Выгрузка (`PULL_FILE`) доступна только для файлов, которые устройство пометило
 * читаемыми: запрашивать заведомо недоступный файл — только тратить команду впустую.
 * Путь берётся из записи (пришёл с устройства), а не формируется в UI.
 */
export interface FileListingViewProps {
  /** Каталог снимка (null — устройство не сообщило путь). */
  path: string | null;
  entries: DeviceFileEntry[];
  /** Список обрезан лимитом сервера — это важно показать, иначе выглядит как «файлы пропали». */
  truncated: boolean;
  /** Время получения снимка (ISO-8601). */
  createdAt: string | null;
  /** Идёт отправка команды — навигация и выгрузка недоступны. */
  busy: boolean;
  onPull: (entry: DeviceFileEntry) => void;
  onNavigate: (path: string) => void;
}

export default function FileListingView({
  path,
  entries,
  truncated,
  createdAt,
  busy,
  onPull,
  onNavigate,
}: FileListingViewProps) {
  const created = parseServerDate(createdAt);

  /** Родительский каталог: «/sdcard/Download» → «/sdcard» (выше корня не поднимаемся). */
  const parentPath = (() => {
    if (!path) return null;
    const trimmed = path.replace(/\/+$/, '');
    const index = trimmed.lastIndexOf('/');
    if (index <= 0) return null;
    return trimmed.slice(0, index);
  })();

  return (
    <div className="border border-border rounded-lg overflow-hidden">
      <div className="flex items-center justify-between px-3 py-2 bg-gray-50 border-b border-border">
        <div className="flex items-center min-w-0">
          {parentPath ? (
            <button
              type="button"
              onClick={() => onNavigate(parentPath)}
              disabled={busy}
              title={`Перейти в ${parentPath}`}
              className="p-1 mr-1 text-gray-500 hover:text-indigo-600 dark:text-indigo-300 disabled:opacity-40"
            >
              <ChevronUp className="h-4 w-4" />
            </button>
          ) : null}
          <span className="text-xs font-mono text-gray-700 truncate">{path ?? '—'}</span>
        </div>
        <span className="text-[11px] text-gray-400 whitespace-nowrap ml-2">
          {created ? created.toLocaleString('ru-RU') : ''}
        </span>
      </div>

      {truncated ? (
        <p className="px-3 py-1.5 text-[11px] text-amber-700 dark:text-amber-300 bg-amber-50 dark:bg-amber-500/10 border-b border-amber-100 dark:border-amber-500/20 flex items-center">
          <Info className="h-3 w-3 mr-1 flex-shrink-0" />
          Список обрезан лимитом сервера — в каталоге есть файлы, не показанные здесь.
        </p>
      ) : null}

      {entries.length === 0 ? (
        <p className="px-3 py-3 text-xs text-gray-400 italic">
          Каталог пуст или недоступен для чтения.
        </p>
      ) : (
        <div className="max-h-72 overflow-auto rt-host">
          <table className="rt min-w-full text-xs">
            <caption className="sr-only">Содержимое каталога</caption>
            <thead className="text-gray-400 sticky top-0 bg-surface">
              <tr>
                <th scope="col" className="text-left px-3 py-1.5 font-medium">Имя</th>
                <th scope="col" className="text-right px-3 py-1.5 font-medium whitespace-nowrap">Размер</th>
                <th scope="col" className="text-right px-3 py-1.5 font-medium">Действие</th>
              </tr>
            </thead>
            <tbody className="text-gray-700">
              {entries.map((entry, index) => (
                <tr key={entry.path ?? `row-${index}`} className="border-t border-border">
                  <td data-label="Имя" className="px-3 py-1.5">
                    <button
                      type="button"
                      disabled={busy || !entry.directory || !entry.path}
                      onClick={() => entry.path && onNavigate(entry.path)}
                      className="flex items-center text-left disabled:cursor-default"
                      title={entry.path ?? undefined}
                    >
                      {entry.directory ? (
                        <Folder className="h-3.5 w-3.5 mr-1.5 text-amber-500 dark:text-amber-400 flex-shrink-0" />
                      ) : (
                        <FileIcon className="h-3.5 w-3.5 mr-1.5 text-gray-400 flex-shrink-0" />
                      )}
                      <span className="truncate max-w-[14rem]">{entry.name ?? '—'}</span>
                      {entry.readable === false ? (
                        <span className="ml-1.5 text-[10px] text-gray-400">(нет доступа)</span>
                      ) : null}
                    </button>
                  </td>
                  <td data-label="Размер" className="px-3 py-1.5 text-right whitespace-nowrap text-gray-500">
                    {entry.directory ? '—' : formatBytes(entry.size)}
                  </td>
                  <td data-label="Действие" className="px-3 py-1.5 text-right">
                    {entry.directory || entry.readable === false ? (
                      <span className="text-gray-300">—</span>
                    ) : (
                      <button
                        type="button"
                        onClick={() => onPull(entry)}
                        disabled={busy}
                        title="Запросить выгрузку файла на сервер"
                        className="inline-flex items-center text-indigo-600 dark:text-indigo-300 hover:underline disabled:opacity-40"
                      >
                        <RefreshCw className="h-3 w-3 mr-1" />
                        Выгрузить
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
