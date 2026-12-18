/**
 * Компактное относительное время для плотных таблиц: «2 ч назад» вместо «около 2 часов назад».
 *
 * Зачем отдельная функция, а не `formatDistanceToNow` из `date-fns`: длинные формулировки
 * («около 2 часов назад») расширяют колонку в таблице. Здесь — короткие единицы.
 *
 * Сокращение **визуальное**: полный текст остаётся доступен в `title` ячейки (гайд
 * `single-line-overflow`: полный текст должен быть доступен пользователю).
 */
export function formatRelativeShort(date: Date, now: Date = new Date()): string {
  const diffMs = now.getTime() - date.getTime();
  const suffix = diffMs < 0 ? 'через' : 'назад';
  const sec = Math.floor(Math.abs(diffMs) / 1000);

  if (sec < 45) return diffMs < 0 ? 'сейчас' : 'только что';

  const min = Math.floor(sec / 60);
  if (min < 60) return `${Math.max(1, min)} мин ${suffix}`;

  const hours = Math.floor(min / 60);
  if (hours < 24) return `${hours} ч ${suffix}`;

  const days = Math.floor(hours / 24);
  if (days < 30) return `${days} дн ${suffix}`;

  const months = Math.floor(days / 30);
  if (months < 12) return `${months} мес ${suffix}`;

  return `${Math.floor(months / 12)} г ${suffix}`;
}
