/**
 * Имя файла из заголовка `Content-Disposition`.
 *
 * <p>Spring отдаёт **два** параметра подряд, когда имя передаётся в UTF-8:
 * `filename="=?UTF-8?Q?…?="` (RFC 2047, «закодированное слово») и `filename*=UTF-8''…`
 * (RFC 5987). Брать нужно **второй** — он содержит настоящее имя. Наивный разбор
 * (`/filename\*?=/`) цеплял первый и сохранял файл как `=?UTF-8?Q?screenshot.png?=` —
 * именно этот дефект и был на скачивании снимков экрана.
 *
 * <p>Значение приходит от сервера, но всё равно не доверенное приложение до конца:
 * при некорректном percent-кодировании возвращаем строку как есть, а не падаем.
 */
export function filenameFromDisposition(disposition: string | undefined): string | null {
  if (!disposition) return null;

  // RFC 5987 / RFC 6266: filename*=UTF-8''<percent-encoded> — приоритетный параметр.
  const extended = disposition.match(/filename\*\s*=\s*([^;]+)/i);
  if (extended) {
    const value = extended[1].trim().replace(/^"|"$/g, '').replace(/^utf-8''/i, '');
    try {
      return decodeURIComponent(value);
    } catch {
      return value;
    }
  }

  // Обратная совместимость: filename="…" (может быть RFC 2047 encoded-word).
  const plain = disposition.match(/filename\s*=\s*"?([^";]+)"?/i);
  return plain ? decodeEncodedWord(plain[1].trim()) : null;
}

/** `=?UTF-8?Q?…?=` / `=?UTF-8?B?…?=` → читаемая строка (иначе значение как есть). */
function decodeEncodedWord(value: string): string {
  const match = value.match(/^=\?([^?]+)\?([BbQq])\?([^?]*)\?=$/);
  if (!match) return value;

  const charset = match[1];
  const encoding = match[2].toUpperCase();
  const encoded = match[3];

  try {
    const raw =
      encoding === 'B'
        ? atob(encoded)
        : encoded
            .replace(/_/g, ' ')
            .replace(/=([0-9A-Fa-f]{2})/g, (_all, hex: string) =>
              String.fromCharCode(parseInt(hex, 16)),
            );

    const bytes = new Uint8Array(raw.length);
    for (let i = 0; i < raw.length; i += 1) {
      bytes[i] = raw.charCodeAt(i) & 0xff;
    }
    return new TextDecoder(charset).decode(bytes);
  } catch {
    return value;
  }
}
