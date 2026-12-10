import { useCallback, useEffect, useRef, useState } from 'react';
import { fetchRemoteStreamTicket, buildViewerStreamUrl } from '../api/remoteSessions';

/**
 * Поток экрана устройства в панели (G10) — приём кадров и отправка ввода.
 *
 * <p><b>Почему WebSocket, а не опрос.</b> Кадры идут непрерывно (≈3/с по замеру) и ввод — в
 * другую сторону. Цикл HTTP-запросов дал бы три запроса в секунду на сессию и задержку ввода.
 *
 * <p><b>Как передаётся кадр.</b> Устройство шлёт <b>сырой JPEG</b> бинарным сообщением
 * (без заголовка и без base64): сервер пересылает байты как есть. Панель оборачивает их в
 * `Blob` и отдаёт через `createObjectURL`, а предыдущий адрес <b>обязательно отзывается</b> —
 * иначе за минуту сессии накопились бы сотни МБ не освобождённой памяти (3 кадра/с × ~30 КБ).
 *
 * <p><b>Почему не `canvas`.</b> Декодировать JPEG вручную не нужно: браузер декодирует его
 * сам при отрисовке `<img>`, а `createObjectURL` даёт поток без base64 — то есть без 33 %
 * накладных расходов и без блокировки главного потока на каждом кадре.
 *
 * <p><b>Право на ввод.</b> Хук отправляет сообщение только при `canInject`, но это лишь
 * удобство: сервер всё равно отклоняет ввод без права, и устройство проверяет право повторно.
 * Скрытие/блокировка кнопок защитой не является.
 */
export type RemoteStreamStatus = 'idle' | 'connecting' | 'streaming' | 'closed' | 'error';

export interface RemoteStreamState {
  status: RemoteStreamStatus;
  /** Адрес кадра (`blob:`), пригодный для `<img src>`. */
  frameUrl: string | null;
  /** Сообщение об ошибке для UI (без технических деталей сервера). */
  error: string | null;
  /** Число полученных кадров — индикатор живости потока. */
  framesReceived: number;
}

export interface UseRemoteStreamOptions {
  /** Идентификатор сессии; `null` — поток не подключается. */
  sessionId: number | null;
  /** Подключаться ли (обычно: сессия жива и пользователь не отключился). */
  enabled: boolean;
  /** Право на ввод (роль ADMIN). Проверяется повторно на сервере и на устройстве. */
  canInject: boolean;
  /** Колбэк при разрыве потока: панель должна показать «сессия завершилась». */
  onClosed?: (reason: string) => void;
}

export interface RemoteStreamControls {
  state: RemoteStreamState;
  /** Отправляет строку протокола устройству. Возвращает `false`, если соединения нет. */
  sendInput: (message: string) => boolean;
  /**
   * Текущий кадр как `Blob` (сырой JPEG) — для сохранения снимка экрана.
   * `null`, если кадр ещё не получен или соединение закрыто.
   *
   * Возвращаем сам `Blob`, а не `blob:`-адрес: адрес отзывается при следующем кадре
   * (~3 раза в секунду), и скачивание «по адресу» могло бы оборваться.
   */
  captureFrame: () => Blob | null;
}

export function useRemoteStream({
  sessionId,
  enabled,
  canInject,
  onClosed,
}: UseRemoteStreamOptions): RemoteStreamControls {
  const [state, setState] = useState<RemoteStreamState>({
    status: 'idle',
    frameUrl: null,
    error: null,
    framesReceived: 0,
  });

  const socketRef = useRef<WebSocket | null>(null);
  /** Предыдущий `blob:`-адрес: его нужно отзывать, иначе утечка памяти на каждый кадр. */
  const previousUrlRef = useRef<string | null>(null);
  /** Последний полученный кадр (Blob) — источник для «Снимок экрана». */
  const latestBlobRef = useRef<Blob | null>(null);
  /** Колбэк в ref: он обычно inline, и без этого эффект пересоздавался бы на каждый рендер. */
  const onClosedRef = useRef(onClosed);
  useEffect(() => {
    onClosedRef.current = onClosed;
  });

  /**
   * Освобождает предыдущий кадр и ставит новый.
   *
   * Отзываем только свой адрес: чужой (если когда-нибудь появится) освобождать нельзя.
   */
  const replaceFrameUrl = useCallback((nextUrl: string | null) => {
    const previous = previousUrlRef.current;
    if (previous && previous !== nextUrl) {
      URL.revokeObjectURL(previous);
    }
    previousUrlRef.current = nextUrl;
  }, []);

  useEffect(() => {
    if (!enabled || sessionId === null) {
      return;
    }

    let disposed = false;

    const open = async () => {
      // Статус «подключаемся» ставим здесь, а не в теле эффекта: синхронный `setState`
      // в теле вызывает каскадный рендер и запрещён правилом `react-hooks/set-state-in-effect`.
      setState((prev) => ({ ...prev, status: 'connecting', error: null }));

      let url: string;
      try {
        // Тикет одноразовый и короткоживущий: соединение открывается сразу после выдачи.
        const ticket = await fetchRemoteStreamTicket(sessionId);
        if (disposed) return;
        url = buildViewerStreamUrl(ticket.streamPath, ticket.sessionId, ticket.ticket);
      } catch {
        if (!disposed) {
          setState((prev) => ({
            ...prev,
            status: 'error',
            error: 'Не удалось получить доступ к потоку',
          }));
        }
        return;
      }
      if (disposed) return;

      let socket: WebSocket;
      try {
        socket = new WebSocket(url);
      } catch {
        setState((prev) => ({ ...prev, status: 'error', error: 'Не удалось подключиться к потоку' }));
        return;
      }
      socket.binaryType = 'blob';
      socketRef.current = socket;

      socket.onopen = () => {
        if (disposed) return;
        setState((prev) => ({ ...prev, status: 'streaming', error: null }));
      };

      socket.onmessage = (event: MessageEvent<Blob | string>) => {
        if (disposed || typeof event.data === 'string') return;
        // Запоминаем сам кадр: `blob:`-адрес ниже будет отозван на следующем кадре,
        // а сохранённый снимок должен пережить этот момент.
        latestBlobRef.current = event.data;
        const frameUrl = URL.createObjectURL(event.data);
        replaceFrameUrl(frameUrl);
        setState((prev) => ({
          ...prev,
          frameUrl,
          framesReceived: prev.framesReceived + 1,
        }));
      };

      socket.onerror = () => {
        if (disposed) return;
        // Без деталей: адрес потока содержит тикет и не должен попадать в UI.
        setState((prev) => ({ ...prev, status: 'error', error: 'Поток прерван' }));
      };

      socket.onclose = () => {
        if (disposed) return;
        setState((prev) => ({ ...prev, status: 'closed' }));
        onClosedRef.current?.('closed');
      };
    };

    void open();

    return () => {
      disposed = true;
      const socket = socketRef.current;
      socketRef.current = null;
      if (socket) {
        // Снимаем обработчики ПЕРЕД закрытием: иначе собственный `close` вызвал бы
        // `onClosed` и панель решила бы, что сессию завершил сервер.
        socket.onopen = null;
        socket.onmessage = null;
        socket.onerror = null;
        socket.onclose = null;
        try {
          socket.close(1000, 'viewer left');
        } catch {
          // Соединение могло уже закрыться — это не помеха.
        }
      }
      latestBlobRef.current = null;
      replaceFrameUrl(null);
      setState((prev) => ({ ...prev, status: 'idle', frameUrl: null }));
    };
  }, [enabled, sessionId, replaceFrameUrl]);

  const sendInput = useCallback(
    (message: string): boolean => {
      const socket = socketRef.current;
      // Право проверяется здесь для UX, а решение принимает сервер (и повторно устройство).
      if (!canInject || !socket || socket.readyState !== WebSocket.OPEN) {
        return false;
      }
      try {
        socket.send(message);
        return true;
      } catch {
        return false;
      }
    },
    [canInject],
  );

  const captureFrame = useCallback((): Blob | null => latestBlobRef.current, []);

  return { state, sendInput, captureFrame };
}
