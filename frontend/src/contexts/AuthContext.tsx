import React, { useState, useEffect } from 'react'
import { apiClient } from '../api/client'
import { AuthContext, type User, SESSION_EXPIRED_EVENT } from './auth'
import { setTokens, clearTokens, getRefreshToken } from '../api/tokens'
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

  const login = async (username: string, password: string) => {
    const response = await apiClient.post('/api/auth/login', { username, password });
    const { token, refreshToken, username: userName, email, roles } = response.data;

    const userData = { username: userName, email, roles };

    // 2. Сохраняем access + refresh и данные пользователя (refresh — для продления сессии).
    setTokens(token, refreshToken);
    localStorage.setItem('user', JSON.stringify(userData));

    apiClient.defaults.headers.common['Authorization'] = `Bearer ${token}`;

    setToken(token);
    setUser(userData);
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
    <AuthContext.Provider value={{ user, token, login, logout, isLoading, sessionExpired }}>
      {children}
    </AuthContext.Provider>
  )
}
