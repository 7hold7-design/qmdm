/**
 * Безопасное извлечение сообщения об ошибке из произвольного значения
 * (в том числе из ответа axios) без использования типа `any`.
 *
 * Приоритет: тело ответа сервера (`message` → `error`) → `Error.message` → запасной текст.
 */
export function getApiErrorMessage(error: unknown, fallback: string): string {
  if (typeof error === 'object' && error !== null) {
    const err = error as { message?: unknown; response?: { data?: unknown } };

    const data = err.response?.data;
    if (typeof data === 'object' && data !== null) {
      const body = data as { message?: unknown; error?: unknown };
      if (typeof body.message === 'string' && body.message) return body.message;
      if (typeof body.error === 'string' && body.error) return body.error;
    }

    if (typeof err.message === 'string' && err.message) return err.message;
  }
  return fallback;
}
