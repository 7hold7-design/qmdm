import React, { useState, useEffect } from 'react'
import { apiClient } from '../api/client'
import { completeTotpLogin as completeTotpLoginRequest } from '../api/auth'
import { AuthContext, type User, type LoginOutcome, SESSION_EXPIRED_EVENT } from './auth'
import { setTokens, clearTokens, getRefreshToken } from '../api/tokens'
import type { LoginResponse } from '../types'
import toast from 'react-hot-toast'

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  // 1. Инициализируем user из localStorage, чтобы он не пропадал при F5
  const [user, setUser] = useState<User | null>(() => {
    const savedUser = localStorage.getItem('user');
    try {
      return savedUser ? JSON.parse(savedUser) : null;
    } catch {
      return null;
    }
  })

  const [token, setToken] = useState<string | null>(localStorage.getItem('token'))
  /** Challenge второго шага входа — только в памяти (секрет момента). */
  const [pendingChallenge, setPendingChallenge] = useState<{ challengeId: string; expiresAt: number } | null>(null)

  // Токен читается из localStorage синхронно, поэтому асинхронной инициализации нет.
  // Значение сохранено для совместимости контракта контекста (ProtectedRoute).
  const isLoading = false;

  // Единственная задача эффекта — синхронизировать заголовок axios (без setState).
  useEffect(() => {
    if (token) {
      apiClient.defaults.headers.common['Authorization'] = `Bearer ${token}`
    } else {
      delete apiClient.defaults.headers.common['Authorization']
    }
  }, [token])

  /** Применяет выданную сессию (вход, второй шаг, завершение онбординга 2FA). */
  const applySession = (data: LoginResponse) => {
    const { token, refreshToken, username: userName, email, roles } = data;
    if (!token) {
      return;
    }
    const userData = { username: userName ?? '', email: email ?? '', roles: roles ?? [] };

    // Сохраняем access + refresh и данные пользователя (refresh — для продления сессии).
    setTokens(token, refreshToken);
    localStorage.setItem('user', JSON.stringify(userData));

    apiClient.defaults.headers.common['Authorization'] = `Bearer ${token}`;

    setToken(token);
    setUser(userData);
    setPendingChallenge(null);
  }

  /**
   * Первый шаг входа (этап 2 TOTP): пароль.
   *
   * <p>Сервер может вместо токенов вернуть требование второго фактора: код аутентификатора
   * (`TOTP_REQUIRED`) или принудительную первичную настройку (`TOTP_SETUP_REQUIRED`).
   * `challengeId`/`setupToken` держим только в памяти — в `localStorage` секреты не пишем.
   */
  const login = async (username: string, password: string): Promise<LoginOutcome> => {
    const response = await apiClient.post<LoginResponse>('/api/auth/login', { username, password });
    const data = response.data;

    if (data.status === 'TOTP_REQUIRED' && data.challengeId) {
      const challenge = { challengeId: data.challengeId, expiresAt: data.expiresAt ?? 0 };
      setPendingChallenge(challenge);
      return { kind: 'totp', ...challenge };
    }
    if (data.status === 'TOTP_SETUP_REQUIRED' && data.setupToken) {
      setPendingChallenge(null);
      return { kind: 'setup', setupToken: data.setupToken, expiresAt: data.expiresAt ?? 0 };
    }

    applySession(data);
    return { kind: 'session' };
  }

  /** Второй шаг входа: код аутентификатора либо одноразовый код восстановления. */
  const completeTotpLogin = async (code: string): Promise<void> => {
    if (!pendingChallenge) {
      throw new Error('Второй шаг входа не активен — войдите заново');
    }
    const data = await completeTotpLoginRequest(pendingChallenge.challengeId, code);
    applySession(data);
  }

  /** Завершает вход после принудительной настройки 2FA (сессия приходит вместе с confirm). */
  const completeSetupSession = (response: LoginResponse) => {
    applySession(response);
  }

  const logout = () => {
    // 3. Отзываем refresh-токен на сервере (best-effort) и очищаем локальное состояние.
    const refreshToken = getRefreshToken();
    if (refreshToken) {
      void apiClient.post('/api/auth/logout', { refreshToken }).catch(() => undefined);
    }
    clearTokens()
    delete apiClient.defaults.headers.common['Authorization']
    setToken(null)
    setUser(null)
  }

  /**
   * Сессия истекла: продлить не удалось. Показываем уведомление и уводим на вход —
   * без этого администратор не понимал, что нужно перелогиниться, а панель «тихо»
   * переставала грузить данные (исходный дефект).
   */
  const sessionExpired = (message?: string) => {
    clearTokens()
    delete apiClient.defaults.headers.common['Authorization']
    setToken(null)
    setUser(null)
    toast.error(message ?? 'Сессия истекла — войдите заново')
    if (window.location.pathname !== '/login') {
      window.location.replace('/login')
    }
  }

  // 4. axios-интерцептор (вне React) сообщает о завершении сессии событием шины.
  useEffect(() => {
    const onExpired = () => sessionExpired()
    window.addEventListener(SESSION_EXPIRED_EVENT, onExpired)
    return () => window.removeEventListener(SESSION_EXPIRED_EVENT, onExpired)
  }, [])

  return (
    <AuthContext.Provider value={{ user, token, login, completeTotpLogin, completeSetupSession, pendingChallenge, logout, isLoading, sessionExpired }}>
      {children}
    </AuthContext.Provider>
  )
}
