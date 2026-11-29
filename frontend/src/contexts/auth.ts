import { createContext, useContext } from 'react';

export interface User {
  username: string;
  email: string;
  roles: string[];
}

export interface AuthContextType {
  user: User | null;
  token: string | null;
  login: (username: string, password: string) => Promise<void>;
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
