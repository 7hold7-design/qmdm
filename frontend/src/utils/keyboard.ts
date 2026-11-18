import type { KeyboardEvent } from 'react'

/**
 * Безопасная обработка Enter с учётом IME (ввод иероглифов/акцентов через
 * композицию). Пока идёт композиция, клавиша Enter подтверждает текущий
 * символ, а не отправляет форму — без проверки `isComposing` значение
 * отправлялось бы «наполовину сконвертированным».
 *
 * Значение читается из `nativeEvent`: в `@types/react` у синтетического
 * `KeyboardEvent` свойства `isComposing` нет (есть только deprecated
 * `keyCode`), а DOM-событие его содержит и оно Baseline widely available.
 *
 * @returns `true`, если Enter нажат во время IME-композиции.
 */
export const isImeComposing = (event: KeyboardEvent<HTMLElement>): boolean =>
  event.nativeEvent.isComposing

/**
 * Вызывает `submit`, только если нажат Enter и это не IME-композиция.
 * Нативную отправку формы подавляет (`preventDefault`), чтобы действия
 * не выполнились дважды.
 */
export const onEnterSubmit = (
  event: KeyboardEvent<HTMLElement>,
  submit: () => void,
): void => {
  if (event.key !== 'Enter' || isImeComposing(event)) {
    return
  }
  event.preventDefault()
  submit()
}
