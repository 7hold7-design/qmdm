import React, { useState, useEffect } from 'react'
import { apiClient } from '../api/client'
import { AuthContext, type User } from './auth'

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
    const { token, username: userName, email, roles } = response.data;

    const userData = { username: userName, email, roles };

    // 2. Сохраняем и токен, и данные пользователя в localStorage
    localStorage.setItem('token', token);
    localStorage.setItem('user', JSON.stringify(userData));

    apiClient.defaults.headers.common['Authorization'] = `Bearer ${token}`;

    setToken(token);
    setUser(userData);
  }

  const logout = () => {
    // 3. Удаляем всё при выходе
    localStorage.removeItem('token')
    localStorage.removeItem('user')
    delete apiClient.defaults.headers.common['Authorization']
    setToken(null)
    setUser(null)
  }

  return (
    <AuthContext.Provider value={{ user, token, login, logout, isLoading }}>
      {children}
    </AuthContext.Provider>
  )
}
