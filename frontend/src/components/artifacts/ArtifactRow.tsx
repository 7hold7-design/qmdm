import { Camera, Download, Trash2, Loader2, File as FileIcon } from 'lucide-react';
import { parseServerDate } from '../../utils/date';
import {
  ARTIFACT_KIND_LABEL,
  artifactStatusInfo,
  formatBytes,
  shortHash,
} from './artifactLabels';
import type { DeviceArtifact } from '../../types';

/**
 * Строка артефакта в панели удалённой поддержки (B3.4).
 *
 * Показывает статус, кто запросил и короткий SHA-256 (полный хеш в таблице не читается,
 * он остаётся в `title`). Скачивание доступно только для `READY` — `PENDING` значит, что
 * устройство ещё не ответило, и файла на диске сервера нет.
 *
 * Удаление требует подтверждения: снимок экрана — приватные данные, случайное удаление
 * безвозвратно.
 */
export interface ArtifactRowProps {
  artifact: DeviceArtifact;
  /** Идёт скачивание именно этого артефакта. */
  downloading: boolean;
  /** Идёт удаление (любого артефакта — блокируем кнопку). */
  deleting: boolean;
  /** Пользователь может удалять (`device:write`). */
  canDelete: boolean;
  /** Показан ли инлайн-вопрос «Удалить?». */
  confirming: boolean;
  onDownload: () => void;
  onAskDelete: () => void;
  onCancelDelete: () => void;
  onConfirmDelete: () => void;
}

export default function ArtifactRow({
  artifact,
  downloading,
  deleting,
  canDelete,
  confirming,
  onDownload,
  onAskDelete,
  onCancelDelete,
  onConfirmDelete,
}: ArtifactRowProps) {
  const status = artifactStatusInfo(artifact.status);
  const createdAt = parseServerDate(artifact.createdAt);
  const ready = artifact.status === 'READY' && artifact.downloadable !== false;
  const isScreenshot = artifact.kind === 'SCREENSHOT';

  return (
    <div className="border border-gray-100 rounded-lg p-3">
      <div className="flex items-start justify-between gap-3">
        <div className="flex items-start min-w-0">
          {isScreenshot ? (
            <Camera className="h-4 w-4 text-indigo-600 dark:text-indigo-300 mt-0.5 mr-2 flex-shrink-0" />
          ) : (
            <FileIcon className="h-4 w-4 text-gray-500 mt-0.5 mr-2 flex-shrink-0" />
          )}
          <div className="min-w-0">
            <p className="text-sm font-medium text-gray-800 truncate">
              {artifact.originalName || ARTIFACT_KIND_LABEL[artifact.kind] || artifact.kind}
            </p>
            <p className="text-xs text-gray-500 mt-0.5">
              {ARTIFACT_KIND_LABEL[artifact.kind] ?? artifact.kind}
              {' · '}
              {formatBytes(artifact.sizeBytes)}
              {artifact.createdBy ? ` · запросил: ${artifact.createdBy}` : ''}
            </p>
            <p
              className="text-[11px] text-gray-400 font-mono mt-0.5"
              title={artifact.sha256 ?? undefined}
            >
              SHA-256: {shortHash(artifact.sha256)}
            </p>
            {artifact.errorMessage ? (
              <p className="text-xs text-red-600 dark:text-red-300 mt-1">{artifact.errorMessage}</p>
            ) : null}
          </div>
        </div>

        <div className="flex flex-col items-end gap-1 flex-shrink-0">
          <span className={`inline-flex px-2 py-0.5 text-[11px] font-medium rounded-full ${status.cls}`}>
            {status.text}
          </span>
          <span className="text-[11px] text-gray-400">
            {createdAt ? createdAt.toLocaleString('ru-RU') : '—'}
          </span>
        </div>
      </div>

      <div className="flex items-center justify-end gap-2 mt-2">
        {ready ? (
          <button
            type="button"
            onClick={onDownload}
            disabled={downloading}
            className="inline-flex items-center px-2.5 py-1 text-xs border border-gray-200 rounded-lg
                       text-gray-700 hover:bg-gray-50 disabled:opacity-50"
          >
            {downloading ? (
              <Loader2 className="h-3.5 w-3.5 mr-1 animate-spin" />
            ) : (
              <Download className="h-3.5 w-3.5 mr-1" />
            )}
            Скачать
          </button>
        ) : null}

        {canDelete
          ? confirming
            ? (
              <span className="inline-flex items-center gap-2 text-xs">
                <span className="text-red-700 dark:text-red-300">Удалить?</span>
                <button
                  type="button"
                  onClick={onConfirmDelete}
                  disabled={deleting}
                  className="px-2.5 py-1 bg-red-600 text-white rounded-lg hover:bg-red-700 disabled:opacity-50"
                >
                  Да
                </button>
                <button
                  type="button"
                  onClick={onCancelDelete}
                  className="px-2.5 py-1 border border-gray-200 rounded-lg text-gray-600 hover:bg-gray-50"
                >
                  Отмена
                </button>
              </span>
            )
            : (
              <button
                type="button"
                onClick={onAskDelete}
                title="Удалить артефакт (необратимо)"
                className="inline-flex items-center px-2.5 py-1 text-xs border border-red-200 dark:border-red-500/30 rounded-lg
                           text-red-600 dark:text-red-300 hover:bg-red-50 dark:bg-red-500/10"
              >
                <Trash2 className="h-3.5 w-3.5 mr-1" />
                Удалить
              </button>
            )
          : null}
      </div>
    </div>
  );
}
