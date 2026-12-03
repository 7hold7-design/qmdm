import { Camera, FolderOpen, Loader2, AlertTriangle } from 'lucide-react';
import { FIELD_CLS, LABEL_CLS, HINT_CLS } from '../geofence/formStyles';
import { ALLOWED_PATH_PREFIXES } from './artifactLabels';
import ArtifactRow from './ArtifactRow';
import FileListingView from './FileListingView';
import Collapsible from '../ui/Collapsible';
import type { DeviceArtifact, DeviceFileEntry, DeviceFileListing } from '../../types';

/**
 * Представления панели удалённой поддержки (B3.4).
 *
 * Вынесены из `RemoteSupportPanel.tsx` отдельным модулем: файл с хуками и логикой иначе
 * разрастается, а эти блоки — «чистая» разметка со своими пропсами.
 */

/** Кнопка запроса снимка экрана: блокируется по версии Android и роли. */
interface ScreenshotButtonProps {
  busy: boolean;
  supported: boolean;
  /** Роль пользователя допускает снимок (не VIEWER). */
  allowed: boolean;
  apiLevel?: number | null;
  onClick: () => void;
}

export function ScreenshotButton({
  busy,
  supported,
  allowed,
  apiLevel,
  onClick,
}: ScreenshotButtonProps) {
  /** Причина блокировки — в `title`: не нужно гадать, почему кнопка серая. */
  const reason = !supported
    ? `Требуется Android 11 (API 30) — на устройстве API ${apiLevel ?? 'неизвестен'}`
    : !allowed
      ? 'Снимок экрана недоступен роли «только чтение»'
      : 'Запросить снимок экрана устройства';

  return (
    <div className="space-y-2">
      <button
        type="button"
        onClick={onClick}
        disabled={busy || !supported || !allowed}
        title={reason}
        className="w-full flex items-center justify-center px-4 py-2.5 bg-gray-50 text-gray-700
                   rounded-lg hover:bg-gray-100 border border-gray-200 text-sm font-medium
                   disabled:opacity-50 disabled:cursor-not-allowed"
      >
        {busy ? <Loader2 className="h-4 w-4 mr-2 animate-spin" /> : <Camera className="h-4 w-4 mr-2" />}
        Снимок экрана
      </button>

      {!supported ? (
        <p className={HINT_CLS}>
          Снимок экрана доступен с Android 11 (API 30): на более старых версиях тихого способа
          нет, а диалог согласия у экрана для парка киосков неприемлем. Текущий API:{' '}
          <span className="font-medium">{apiLevel ?? '—'}</span>.
        </p>
      ) : null}
    </div>
  );
}

/** Форма запроса содержимого каталога на устройстве. */
interface PathRequestFormProps {
  busy: boolean;
  path: string;
  /** Путь похож на допустимый (подсказка UI; окончательное решение — на сервере). */
  pathLooksValid: boolean;
  onPathChange: (value: string) => void;
  onSubmit: () => void;
}

export function PathRequestForm({
  busy,
  path,
  pathLooksValid,
  onPathChange,
  onSubmit,
}: PathRequestFormProps) {
  return (
    <div className="border-t border-gray-100 mt-3 pt-3">
      <label className={LABEL_CLS}>
        <FolderOpen className="h-3.5 w-3.5 inline mr-1 text-gray-400" />
        Каталог на устройстве
      </label>
      <input
        type="text"
        value={path}
        onChange={(e) => onPathChange(e.target.value)}
        placeholder="/sdcard/Download"
        spellCheck={false}
        className={FIELD_CLS}
      />
      {pathLooksValid ? (
        <p className={HINT_CLS}>Разрешено: {ALLOWED_PATH_PREFIXES.join(', ')}</p>
      ) : (
        <p className="mt-1 text-xs text-amber-700 dark:text-amber-300 flex items-start">
          <AlertTriangle className="h-3.5 w-3.5 mr-1 mt-0.5 flex-shrink-0" />
          Путь должен быть абсолютным, без «..» и внутри разрешённых каталогов — иначе сервер
          отклонит запрос (400).
        </p>
      )}
      <button
        type="button"
        onClick={onSubmit}
        disabled={busy || !pathLooksValid}
        className="mt-2 w-full flex items-center justify-center px-4 py-2.5 bg-gray-50 text-gray-700
                   rounded-lg hover:bg-gray-100 border border-gray-200 text-sm font-medium
                   disabled:opacity-50 disabled:cursor-not-allowed"
      >
        {busy ? (
          <Loader2 className="h-4 w-4 mr-2 animate-spin" />
        ) : (
          <FolderOpen className="h-4 w-4 mr-2" />
        )}
        Показать файлы
      </button>
    </div>
  );
}

/** Блок «Содержимое каталога»: выбор снимка и таблица записей. */
interface ListingSectionProps {
  loading: boolean;
  listing: DeviceFileListing | null;
  listings: DeviceFileListing[];
  busy: boolean;
  onSelectListing: (id: number) => void;
  onNavigate: (path: string) => void;
  onPull: (entry: DeviceFileEntry) => void;
}

export function ListingSection({
  loading,
  listing,
  listings,
  busy,
  onSelectListing,
  onNavigate,
  onPull,
}: ListingSectionProps) {
  return (
    <Collapsible
      embedded
      title="Содержимое каталога"
      persistKey="device-support-catalog"
      className="mt-6"
      summary={
        listing
          ? `${listing.entries?.length ?? 0} записей${listing.truncated ? ' · список обрезан' : ''}`
          : 'не запрашивался'
      }
      actions={
        listings.length > 1 ? (
          <select
            value={listing?.id ?? ''}
            onChange={(e) => onSelectListing(Number(e.target.value))}
            className="text-xs border border-gray-200 rounded-lg px-2 py-1 bg-surface text-gray-600"
            title="Снимки каталогов приходят по запросу — можно посмотреть предыдущие"
          >
            {listings.map((item) => (
              <option key={item.id} value={item.id}>
                {item.path || '—'}
              </option>
            ))}
          </select>
        ) : undefined
      }
    >

      {loading ? (
        <p className="text-sm text-gray-400">Загрузка…</p>
      ) : !listing ? (
        <p className="text-sm text-gray-400 italic">
          Список файлов не запрашивался. Ответ устройства появится здесь после запроса и
          выполнения команды.
        </p>
      ) : (
        <FileListingView
          path={listing.path ?? null}
          entries={listing.entries ?? []}
          truncated={listing.truncated}
          createdAt={listing.createdAt ?? null}
          busy={busy}
          onPull={onPull}
          onNavigate={onNavigate}
        />
      )}
    </Collapsible>
  );
}

/** Блок «Полученные артефакты». */
interface ArtifactsSectionProps {
  loading: boolean;
  artifacts: DeviceArtifact[];
  canDelete: boolean;
  pendingDeleteId: number | null;
  downloadingId: number | null;
  deleting: boolean;
  onDownload: (artifact: DeviceArtifact) => void;
  onAskDelete: (id: number) => void;
  onCancelDelete: () => void;
  onConfirmDelete: (id: number) => void;
}

export function ArtifactsSection({
  loading,
  artifacts,
  canDelete,
  pendingDeleteId,
  downloadingId,
  deleting,
  onDownload,
  onAskDelete,
  onCancelDelete,
  onConfirmDelete,
}: ArtifactsSectionProps) {
  return (
    <Collapsible
      embedded
      title="Полученные артефакты"
      persistKey="device-support-artifacts"
      className="mt-6"
      summary={
        artifacts.length > 0
          ? `${artifacts.length}${artifacts.length === 1 ? ' запись' : ' записей'}`
          : 'пока нет'
      }
    >

      {loading ? (
        <p className="text-sm text-gray-400">Загрузка…</p>
      ) : artifacts.length === 0 ? (
        <p className="text-sm text-gray-400 italic">Артефактов пока нет.</p>
      ) : (
        <div className="space-y-2">
          {artifacts.map((artifact) => (
            <ArtifactRow
              key={artifact.id}
              artifact={artifact}
              downloading={downloadingId === artifact.id}
              deleting={deleting}
              canDelete={canDelete}
              confirming={pendingDeleteId === artifact.id}
              onDownload={() => onDownload(artifact)}
              onAskDelete={() => onAskDelete(artifact.id)}
              onCancelDelete={onCancelDelete}
              onConfirmDelete={() => onConfirmDelete(artifact.id)}
            />
          ))}
        </div>
      )}
    </Collapsible>
  );
}
