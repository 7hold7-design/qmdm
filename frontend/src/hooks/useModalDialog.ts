import { useEffect, useRef, type RefObject } from 'react';

/**
 * Открывает нативный `<dialog>` как модальное окно (`showModal()`) и связывает
 * его закрытие с состоянием родителя.
 *
 * Браузер сам обеспечивает то, что у самописных оверлеев приходилось повторять
 * руками: inert-фон, удержание фокуса внутри диалога, top-layer, закрытие по
 * `Esc` и back-gesture, возврат фокуса на кнопку-инициатора. Поэтому здесь
 * намеренно **нет** focus-trap, обработчика `Esc`, `role="dialog"` и
 * `aria-modal` — для `<dialog>` они не нужны.
 *
 * @param onClose вызывается, когда диалог закрыт любым путём (`Esc`,
 *   back-gesture, кнопка с `method="dialog"`); родитель должен снять состояние,
 *   которое показывает диалог.
 * @param open нужен компонентам, которые **всегда смонтированы** и лишь
 *   возвращают `null`, пока окно скрыто (например, `DeviceInfoModal` с флагом
 *   `isOpen`). Компонентам, которые рендерятся условно (`{open && <Modal/>}`),
 *   флаг не нужен: диалог открывается при монтировании.
 */
export function useModalDialog<T extends HTMLDialogElement = HTMLDialogElement>(
  onClose: () => void,
  open: boolean = true,
): RefObject<T | null> {
  const dialogRef = useRef<T | null>(null);

  // У родителя onClose — обычно inline-стрелка (новая ссылка каждый рендер),
  // поэтому держим её в ref: иначе эффект пересоздавался бы и диалог мигал.
  const onCloseRef = useRef(onClose);
  useEffect(() => {
    onCloseRef.current = onClose;
  });

  useEffect(() => {
    if (!open) return;
    const dialog = dialogRef.current;
    if (!dialog) return;

    const handleClose = () => onCloseRef.current();
    dialog.addEventListener('close', handleClose);
    if (!dialog.open) {
      dialog.showModal();
    }

    return () => {
      // Слушатель снимается ПЕРВЫМ: иначе собственный close() вызвал бы
      // onClose() и родитель размонтировал диалог (гонка в StrictMode).
      dialog.removeEventListener('close', handleClose);
      if (dialog.open) {
        dialog.close();
      }
    };
  }, [open]);

  return dialogRef;
}
