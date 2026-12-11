import { createContext, useContext } from 'react';

export interface User {
  username: string;
  email: string;
  roles: string[];
}

/**
 * Исход первого шага входа (этап 2 TOTP):
 * - `session` — токены получены, вход завершён;
 * - `totp` — нужен код аутентификатора/код восстановления (challenge в памяти вкладки);
 * - `setup` — принудительная первичная настройка 2FA (обязательна для `ROLE_ADMIN`).
 *
 * <p>Секреты момента (`challengeId`/`setupToken`) живут только в памяти: в `localStorage`
 * их писать нельзя.
 */
export type LoginOutcome =
  | { kind: 'session' }
  | { kind: 'totp'; challengeId: string; expiresAt: number }
  | { kind: 'setup'; setupToken: string; expiresAt: number };

export interface AuthContextType {
  user: User | null;
  token: string | null;
  /** Первый шаг входа: пароль. Возвращает исход — сессия или требование второго фактора. */
  login: (username: string, password: string) => Promise<LoginOutcome>;
  /** Второй шаг входа по сохранённому challenge. */
  completeTotpLogin: (code: string) => Promise<void>;
  /** Завершает вход после успешной принудительной настройки 2FA (токены из ответа confirm). */
  completeSetupSession: (response: { token?: string; refreshToken?: string; username?: string; email?: string; roles?: string[] }) => void;
  /** Challenge второго шага (в памяти; `null` — шага нет). */
  pendingChallenge: { challengeId: string; expiresAt: number } | null;
  logout: () => void;
  isLoading: boolean;
  /**
   * Сессия истекла: токен просрочен/недействителен и продлить её не удалось.
   * Показывает уведомление и уводит на страницу входа (дефект «администратор
   * не получает уведомление о перелогине»).
   */
  sessionExpired: (message?: string) => void;
}

/** Событие шины: axios-интерцептор (вне React) просит провайдер выполнить выход. */
export const SESSION_EXPIRED_EVENT = 'qmdm:session-expired';

/**
 * Контекст аутентификации и хук доступа к нему вынесены в отдельный модуль
 * (без JSX), чтобы файл `AuthContext.tsx` экспортировал только компонент —
 * это требование react-refresh (`only-export-components`).
 */
export const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
