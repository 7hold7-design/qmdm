import { useId, useState } from 'react';
import { Image as ImageIcon, X } from 'lucide-react';
import toast from 'react-hot-toast';
import { uploadFile } from '../../api/files';
import { getApiErrorMessage } from '../../utils/apiError';
import { useModalDialog } from '../../hooks/useModalDialog';
import { onEnterSubmit } from '../../utils/keyboard';

/**
 * Диалог «Картинка ярлыка» приложения в конфигурации (V51, ADR-020).
 *
 * <p>Значение — URL картинки, которую лаунчер показывает вместо системной иконки
 * (`AppShortcutManager` → `BaseAppListAdapter`: Glide загружает `iconUrl`). Можно вставить
 * ссылку или загрузить файл: он уходит на `POST /api/files/upload` (тот же приём, что у
 * иконки приложения в каталоге) и возвращается готовым URL.
 *
 * <p><b>Безопасность.</b> Принимаем только `http://`/`https://` — так же проверяет сервер
 * (`AppIconPolicy`): закрыты `javascript:`, `data:`, `file:` и относительные пути. Пустое
 * значение = «системная иконка» (поле в БД остаётся `NULL`).
 *
 * <p>Значение применяется в состояние формы и сохраняется вместе с конфигурацией: диалог
 * не делает отдельного запроса «сохранить конфигурацию» (иначе появилось бы два источника
 * истины). «Светлый откат» (клик по фону) допустим — тогда введённое не применяется.
 */
export interface AppIconDialogProps {
  /** Название приложения — для заголовка и подписей доступности. */
  appName: string;
  /** Текущий URL (пустая строка = системная иконка). */
  iconUrl: string;
  /** Применить значение (пустая строка = сбросить на системную иконку). */
  onApply: (iconUrl: string) => void;
  /** Закрыть без применения. */
  onClose: () => void;
}

/** Проверка схемы на клиенте: сервер отвергает всё, кроме http(s) (`AppIconPolicy`). */
const isHttpUrl = (value: string): boolean => {
  const lower = value.trim().toLowerCase();
  return (lower.startsWith('http://') || lower.startsWith('https://')) && !/\s/.test(value.trim());
};

export default function AppIconDialog({ appName, iconUrl, onApply, onClose }: AppIconDialogProps) {
  const titleId = useId();
  const dialogRef = useModalDialog<HTMLDialogElement>(onClose, true, true);

  const [url, setUrl] = useState(iconUrl);
  const [uploading, setUploading] = useState(false);
  const [progress, setProgress] = useState(0);

  const trimmed = url.trim();
  const previewable = isHttpUrl(trimmed);

  const handleUpload = async (file: File | null) => {
    if (!file) return;
    setUploading(true);
    setProgress(0);
    try {
      const uploaded = await uploadFile(file, (p) => setProgress(p.percent));
      setUrl(uploaded.url);
      toast.success('Картинка загружена. Не забудьте сохранить конфигурацию.');
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Не удалось загрузить картинку'));
    } finally {
      setUploading(false);
      setProgress(0);
    }
  };

  const apply = () => {
    if (trimmed && !previewable) {
      toast.error('Ссылка должна начинаться с http:// или https://');
      return;
    }
    onApply(trimmed);
    dialogRef.current?.close();
  };

  return (
    <dialog ref={dialogRef} className="modal-dialog max-w-lg" aria-labelledby={titleId}>
      <div className="bg-surface rounded-2xl shadow-2xl max-h-[calc(100dvh-2rem)] flex flex-col">
        <div className="flex items-center justify-between gap-3 px-4 py-4 border-b border-border flex-shrink-0 sm:px-6">
          <div className="min-w-0">
            <h2 id={titleId} className="text-lg font-semibold text-gray-900">
              Картинка ярлыка
            </h2>
            <p className="text-xs text-gray-500 mt-0.5 truncate">{appName}</p>
          </div>
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            aria-label="Закрыть"
            className="touch-target p-1 hover:bg-gray-100 rounded flex-shrink-0"
          >
            <X className="w-5 h-5 text-gray-500" />
          </button>
        </div>

        <div className="flex-1 min-h-0 overflow-auto p-4 space-y-4 sm:p-6">
          <div className="flex items-center gap-4">
            <div className="h-16 w-16 flex-shrink-0 rounded-xl border border-border bg-gray-50 flex items-center justify-center overflow-hidden">
              {previewable ? (
                <img src={trimmed} alt="" className="h-full w-full object-contain" />
              ) : (
                <ImageIcon className="h-6 w-6 text-gray-400" />
              )}
            </div>
            <p className="text-xs text-gray-500">
              Пусто — системная иконка приложения. Лаунчер покажет картинку вместо неё
              (квадратное изображение выглядит лучше всего).
            </p>
          </div>

          <label className="block text-sm text-gray-700">
            <span className="block mb-1">Ссылка на картинку (http/https)</span>
            <input
              type="url"
              value={url}
              maxLength={1024}
              autoFocus
              placeholder="https://qmdm.qrity.kz/files/icons/app.png"
              aria-label={`Ссылка на картинку ярлыка для ${appName}`}
              onChange={(e) => setUrl(e.target.value)}
              onKeyDown={(e) => onEnterSubmit(e, apply)}
              className="w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5 bg-surface"
            />
          </label>

          <div className="flex flex-wrap items-end gap-3">
            <label className="text-sm text-gray-700">
              <span className="block mb-1">Или загрузить файл</span>
              <input
                type="file"
                accept="image/*"
                disabled={uploading}
                onChange={(e) => {
                  void handleUpload(e.target.files?.[0] ?? null);
                  e.target.value = '';
                }}
                className="block w-full text-sm file:mr-3 file:rounded-lg file:border-0 file:bg-indigo-600 file:px-3 file:py-2 file:text-sm file:font-medium file:text-white hover:file:bg-indigo-700"
              />
            </label>
            <button
              type="button"
              onClick={() => setUrl('')}
              disabled={!url}
              className="inline-flex items-center gap-2 rounded-lg px-4 py-2 text-sm font-medium border border-border-strong text-gray-700 hover:bg-gray-50 disabled:opacity-60"
            >
              Системная иконка
            </button>
          </div>

          {uploading && (
            <div>
              {/* Нативный <progress>: скринридер объявляет значение (гайд `progress`). */}
              <progress
                className="w-full accent-indigo-600"
                value={progress}
                max={100}
                aria-label="Загрузка картинки"
              />
              <p className="text-xs text-gray-500 mt-1">Передано {progress}%</p>
            </div>
          )}
        </div>

        <div className="flex items-center justify-end gap-3 px-4 py-4 border-t border-border flex-shrink-0 sm:px-6">
          <button
            type="button"
            onClick={() => dialogRef.current?.close()}
            className="px-4 py-2 border border-border-strong text-gray-700 rounded-lg font-medium hover:bg-gray-50"
          >
            Отмена
          </button>
          <button
            type="button"
            onClick={apply}
            disabled={uploading}
            className="px-4 py-2 bg-indigo-600 text-white rounded-lg font-medium hover:bg-indigo-700 disabled:opacity-60"
          >
            Применить
          </button>
        </div>
      </div>
    </dialog>
  );
}

