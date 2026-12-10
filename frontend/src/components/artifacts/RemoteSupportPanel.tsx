import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Camera } from 'lucide-react';
import toast from 'react-hot-toast';
import {
  useDeviceArtifacts,
  useDeviceFileListings,
  useDeleteArtifact,
  useDownloadArtifact,
} from '../../api/artifacts';
import { useSendCommand } from '../../api/devices';
import { getApiErrorMessage } from '../../utils/apiError';
import { MIN_API_LEVEL_FOR_SCREENSHOT, looksLikeAllowedPath } from './artifactLabels';
import {
  ArtifactsSection,
  ListingSection,
  PathRequestForm,
  ScreenshotButton,
} from './RemoteSupportParts';
import type { DeviceArtifact, DeviceFileEntry } from '../../types';

/**
 * Панель удалённой поддержки в карточке устройства (B3.4).
 *
 * Два независимых блока — у них разный жизненный цикл:
 *
 * 1. **Запрос** (`REQUEST_SCREENSHOT` / `LIST_FILES` / `PULL_FILE`) — команда в очередь
 *    устройства. Возвращается не сразу: устройство может быть offline. Поэтому после
 *    отправки администратор видит запись `PENDING` («запрос ушёл, ответа нет»), а не
 *    бесконечный спиннер.
 * 2. **Результат** — артефакт (`READY`) или снимок каталога. Появляется сам по
 *    SSE-событию `artifact.created`, поллинга нет.
 *
 * Кнопка снимка блокируется при `apiLevel < 30` **до** отправки: сервер всё равно
 * отклонит такой запрос (`409`) — тихий `takeScreenshot` есть только с Android 11, и
 * лучше объяснить это сразу, чем показать ошибку после нажатия. Запрет
 * `disableScreenshots` панель не видит (это поле конфигурации, а не устройства) и
 * полагается на сервер (`403`) — там же проверяется и роль (`403` для VIEWER).
 */
export interface RemoteSupportPanelProps {
  /** deviceId устройства (не UUID): по нему строятся запросы AR1/AR2 и команды. */
  deviceId: string;
  /** API-уровень Android с карточки устройства (`null`/undefined — неизвестен). */
  apiLevel?: number | null;
  /** Пользователь не VIEWER: снимок экрана открывает содержимое рабочего места. */
  canRequestSensitive: boolean;
  /** Пользователь может удалять артефакты (`device:write`). */
  canDelete: boolean;
}

/** Каталог по умолчанию: пользовательские загрузки — самое частое место поиска файла. */
const DEFAULT_BROWSE_PATH = '/sdcard/Download';

export default function RemoteSupportPanel({
  deviceId,
  apiLevel,
  canRequestSensitive,
  canDelete,
}: RemoteSupportPanelProps) {
  const sendCommand = useSendCommand();
  const queryClient = useQueryClient();
  const { data: artifacts, isLoading: artifactsLoading } = useDeviceArtifacts(deviceId);
  const { data: listings, isLoading: listingsLoading } = useDeviceFileListings(deviceId);
  const downloadArtifact = useDownloadArtifact();
  const deleteArtifact = useDeleteArtifact();

  /** Просматриваемый каталог (используется как параметр запроса `LIST_FILES`). */
  const [browsePath, setBrowsePath] = useState(DEFAULT_BROWSE_PATH);
  /** Выбранный снимок каталога; иначе показывается самый свежий. */
  const [selectedListingId, setSelectedListingId] = useState<number | null>(null);
  /** Артефакт, ожидающий подтверждения удаления. */
  const [pendingDeleteId, setPendingDeleteId] = useState<number | null>(null);

  const currentListing = (() => {
    if (!listings || listings.length === 0) return null;
    if (selectedListingId !== null) {
      return listings.find((l) => l.id === selectedListingId) ?? listings[0];
    }
    return listings[0];
  })();

  const screenshotSupported =
    typeof apiLevel === 'number' && apiLevel >= MIN_API_LEVEL_FOR_SCREENSHOT;
  const pathLooksValid = looksLikeAllowedPath(browsePath);
  const busy = sendCommand.isPending;

  /** Отправка команды удалённой поддержки: снимок экрана или список файлов. */
  const requestCommand = async (
    type: 'REQUEST_SCREENSHOT' | 'LIST_FILES',
    parameters: Record<string, string>,
    successText: string,
  ) => {
    try {
      await sendCommand.mutateAsync({ deviceId, command: { type, parameters } });
      // Запись артефакта (PENDING) создаётся на сервере при отправке команды — обновляем
      // список сразу, не дожидаясь SSE-события: панель не должна требовать F5.
      void queryClient.invalidateQueries({ queryKey: ['artifacts'] });
      void queryClient.invalidateQueries({ queryKey: ['file-listings'] });
      toast.success(successText);
    } catch (err) {
      // Сервер отвечает осмысленно: 409 — версия Android, 403 — запрет политики или роль,
      // 400 — путь вне белого списка. Показываем текст сервера как есть.
      toast.error(getApiErrorMessage(err, 'Не удалось отправить запрос'));
    }
  };

  const handleScreenshot = () =>
    requestCommand('REQUEST_SCREENSHOT', {}, 'Запрос снимка экрана отправлен');

  const handleListFiles = (path: string) =>
    requestCommand('LIST_FILES', { path }, 'Запрос списка файлов отправлен');

  /** Выгрузка одного файла: путь берётся из записи каталога (пришёл с устройства). */
  const handlePullFile = async (entry: DeviceFileEntry) => {
    if (!entry.path || entry.directory) return;
    try {
      await sendCommand.mutateAsync({
        deviceId,
        command: { type: 'PULL_FILE', parameters: { path: entry.path } },
      });
      void queryClient.invalidateQueries({ queryKey: ['artifacts'] });
      toast.success(`Запрошена выгрузка файла ${entry.name ?? ''}`.trim());
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось запросить файл'));
    }
  };

  const handleDownload = async (artifact: DeviceArtifact) => {
    try {
      const filename = await downloadArtifact.mutateAsync(artifact);
      toast.success(`Файл сохранён: ${filename}`);
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось скачать артефакт'));
    }
  };

  const confirmDelete = async (artifactId: number) => {
    setPendingDeleteId(null);
    try {
      await deleteArtifact.mutateAsync(artifactId);
      toast.success('Артефакт удалён');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось удалить артефакт'));
    }
  };

  return (
    <div className="bg-surface p-6 rounded-xl shadow-sm border border-border h-full">
      <h3 className="text-base font-semibold text-gray-800 mb-4 flex items-center">
        <Camera className="h-4 w-4 mr-2 text-indigo-600 dark:text-indigo-300" />
        Удалённая поддержка
      </h3>

      <ScreenshotButton
        busy={busy}
        supported={screenshotSupported}
        allowed={canRequestSensitive}
        apiLevel={apiLevel}
        onClick={handleScreenshot}
      />

      <PathRequestForm
        busy={busy}
        path={browsePath}
        pathLooksValid={pathLooksValid}
        onPathChange={setBrowsePath}
        onSubmit={() => handleListFiles(browsePath.trim())}
      />

      <ListingSection
        loading={listingsLoading}
        listing={currentListing}
        listings={listings ?? []}
        busy={busy}
        onSelectListing={setSelectedListingId}
        onNavigate={(path) => {
          setBrowsePath(path);
          void handleListFiles(path);
        }}
        onPull={handlePullFile}
      />

      <ArtifactsSection
        loading={artifactsLoading}
        artifacts={artifacts ?? []}
        canDelete={canDelete}
        pendingDeleteId={pendingDeleteId}
        downloadingId={downloadArtifact.isPending ? downloadArtifact.variables?.id ?? null : null}
        deleting={deleteArtifact.isPending}
        onDownload={handleDownload}
        onAskDelete={setPendingDeleteId}
        onCancelDelete={() => setPendingDeleteId(null)}
        onConfirmDelete={confirmDelete}
      />
    </div>
  );
}
