import { useId, useState } from 'react';
import { useModalDialog } from '../../hooks/useModalDialog';

interface DuplicateConfigurationDialogProps {
  /** Название исходной конфигурации (текст окна и предзаполнение имени копии). */
  sourceName: string;
  /** Идёт ли запрос клонирования (блокирует кнопки). */
  submitting: boolean;
  onCancel: () => void;
  /** Подтверждение: новое имя копии (может быть пустым — сервер подставит «(копия)»). */
  onConfirm: (name: string) => void;
}

/**
 * Модальное окно клонирования конфигурации (нативный `<dialog>` через `useModalDialog`).
 *
 * <p>Компонент монтируется заново для каждого источника (в родителе — через `key`), поэтому
 * начальное имя копии задаётся в инициализаторе `useState` — без `setState` в эффекте
 * (что запрещено правилом `react-hooks/set-state-in-effect`).
 *
 * <p>Закрытие по фону (`lightDismiss`) намеренно выключено: действие создаёт новую сущность,
 * случайный клик по фону не должен его «дожимать». `Esc` работает штатно (поведение `<dialog>`).
 */
export function DuplicateConfigurationDialog({
  sourceName,
  submitting,
  onCancel,
  onConfirm,
}: DuplicateConfigurationDialogProps) {
  const titleId = useId();
  const [name, setName] = useState(`${sourceName} (копия)`);

  const ref = useModalDialog<HTMLDialogElement>(onCancel, true, false);

  return (
    <dialog ref={ref} className="modal-dialog is-card max-w-lg w-full" aria-labelledby={titleId}>
      <form
        method="dialog"
        className="p-6 space-y-4"
        onSubmit={(event) => {
          event.preventDefault();
          onConfirm(name);
        }}
      >
        <h1 id={titleId} className="text-lg font-semibold text-gray-900">
          Клонировать конфигурацию
        </h1>
        <p className="text-sm text-gray-600">
          Будет создана независимая копия конфигурации{' '}
          <span className="font-medium text-gray-900">«{sourceName}»</span> со всеми настройками,
          политиками, приложениями и пакетами приложений. Привязанные устройства{' '}
          <span className="font-medium">не переносятся</span>.
        </p>
        <div>
          <label htmlFor={`${titleId}-name`} className="block text-sm font-medium text-gray-700 mb-1">
            Название копии
          </label>
          <input
            id={`${titleId}-name`}
            type="text"
            value={name}
            onChange={(event) => setName(event.target.value)}
            maxLength={255}
            autoFocus
            autoComplete="off"
            className="block w-full rounded-lg border border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm px-4 py-2.5 bg-surface"
          />
        </div>
        <div className="flex justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onCancel}
            disabled={submitting}
            className="px-4 py-2.5 rounded-lg border border-border-strong text-sm font-medium text-gray-700 hover:bg-gray-50 disabled:opacity-60"
          >
            Отмена
          </button>
          <button
            type="submit"
            disabled={submitting}
            className="px-4 py-2.5 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-medium disabled:opacity-60"
          >
            {submitting ? 'Клонирование…' : 'Клонировать'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
