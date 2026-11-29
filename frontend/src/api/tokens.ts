import axios, { AxiosError } from 'axios';

/**
 * Управление токенами панели и продление сессии (refresh).
 *
 * <p><b>Зачем отдельный модуль.</b> Продление нужно и обычным REST-запросам
 * (`api/client.ts`), и SSE-тикету (`api/events.ts`). Логика «взять refresh → получить
 * новую пару → один раз попробовать» не должна дублироваться, а главное — refresh
 * обязан обходить перехватчик 401 (иначе рекурсия).
 *
 * <p>Хранение — `localStorage` (как и access-токен в текущей архитектуре). Ротация:
 * сервер при каждом продлении выдаёт <b>новую</b> пару, поэтому клиент обязан заменить
 * сохранённый refresh, иначе следующее продление предъявит отозванный токен.
 */

export const ACCESS_TOKEN_KEY = 'token';
export const REFRESH_TOKEN_KEY = 'refreshToken';

interface RefreshResponse {
  token: string;
  refreshToken: string;
  expiresAt: number;
}

/** Текущий access-токен (или null). */
export function getAccessToken(): string | null {
  return localStorage.getItem(ACCESS_TOKEN_KEY);
}

/** Текущий refresh-токен (или null). */
export function getRefreshToken(): string | null {
  return localStorage.getItem(REFRESH_TOKEN_KEY);
}

/** Сохраняет пару токенов (после входа или продления). */
export function setTokens(accessToken: string, refreshToken: string | null | undefined): void {
  localStorage.setItem(ACCESS_TOKEN_KEY, accessToken);
  if (refreshToken) {
    localStorage.setItem(REFRESH_TOKEN_KEY, refreshToken);
  }
}

/** Полная очистка токенов (выход / истёкшая сессия). */
export function clearTokens(): void {
  localStorage.removeItem(ACCESS_TOKEN_KEY);
  localStorage.removeItem(REFRESH_TOKEN_KEY);
  localStorage.removeItem('user');
}

/**
 * Единственный «в полёте» запрос продления: параллельные 401 не должны запускать
 * несколько refresh одновременно (иначе ротация на сервере отзовёт цепочку).
 */
let refreshInFlight: Promise<string | null> | null = null;

/**
 * Пробует продлить сессию по refresh-токену.
 *
 * @returns новый access-токен или `null`, если продлить не удалось (нет refresh/401/сеть)
 */
export function refreshSession(): Promise<string | null> {
  if (refreshInFlight) {
    return refreshInFlight;
  }
  refreshInFlight = doRefresh().finally(() => {
    refreshInFlight = null;
  });
  return refreshInFlight;
}

async function doRefresh(): Promise<string | null> {
  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    return null;
  }
  try {
    // axios напрямую (не общий apiClient) — иначе 401 от refresh снова попадёт в перехватчик.
    const res = await axios.post<RefreshResponse>('/api/auth/refresh', { refreshToken });
    setTokens(res.data.token, res.data.refreshToken);
    return res.data.token;
  } catch (error) {
    const err = error as AxiosError;
    // 401 — сессия окончательно истекла; прочие ошибки (сеть) — тоже не продлеваем здесь.
    if (err.response?.status === 401 || err.response?.status === 403) {
      clearTokens();
    }
    return null;
  }
}
