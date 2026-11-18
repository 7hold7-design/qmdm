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
 * @param lightDismiss восстанавливает «светлый откат» (закрытие кликом по фону)
 *   там, где он был у прежнего оверлея. Для этого на `<dialog>` нужен атрибут
 *   `closedby="any"`, а хук добавляет **fallback** на браузеры без поддержки
 *   `closedby` (Safari): атрибут там игнорируется, поэтому без fallback
 *   возможность молча терялась бы.
 *
 *   Для подтверждений (удаление, сброс пароля) `lightDismiss` **не включается**:
 *   случайный клик по фону не должен отменять опасную операцию
 *   (`04-security-mdm.md` §3).
 */
export function useModalDialog<T extends HTMLDialogElement = HTMLDialogElement>(
  onClose: () => void,
  open: boolean = true,
  lightDismiss: boolean = false,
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

    // Fallback для «светлого отката» там, где `closedby` не поддерживается
    // (Safari). Паттерн из гайда `dialog`: проверяем КООРДИНАТЫ указателя, а не
    // `event.target` — диалог сам является целью клика по своим отступам и
    // промежуткам между детьми, и проверка target закрывала бы окно на них.
    // Требуем нажатие И отпускание вне диалога, чтобы выделение текста,
    // закончившееся на фоне, не закрывало окно.
    let removeLightDismiss: (() => void) | undefined;
    if (lightDismiss && !('closedBy' in HTMLDialogElement.prototype)) {
      const isOutside = (event: PointerEvent): boolean => {
        const rect = dialog.getBoundingClientRect();
        return (
          event.clientX < rect.left ||
          event.clientX > rect.right ||
          event.clientY < rect.top ||
          event.clientY > rect.bottom
        );
      };
      let pressedOutside = false;
      const onPointerDown = (event: PointerEvent) => {
        pressedOutside = isOutside(event);
      };
      const onPointerUp = (event: PointerEvent) => {
        if (pressedOutside && isOutside(event)) {
          dialog.close();
        }
        pressedOutside = false;
      };
      dialog.addEventListener('pointerdown', onPointerDown);
      dialog.addEventListener('pointerup', onPointerUp);
      removeLightDismiss = () => {
        dialog.removeEventListener('pointerdown', onPointerDown);
        dialog.removeEventListener('pointerup', onPointerUp);
      };
    }

    return () => {
      // Слушатель снимается ПЕРВЫМ: иначе собственный close() вызвал бы
      // onClose() и родитель размонтировал диалог (гонка в StrictMode).
      removeLightDismiss?.();
      dialog.removeEventListener('close', handleClose);
      if (dialog.open) {
        dialog.close();
      }
    };
  }, [open, lightDismiss]);

  return dialogRef;
}
