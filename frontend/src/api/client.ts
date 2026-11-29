import axios, { AxiosError, type InternalAxiosRequestConfig } from 'axios'
import {
  getAccessToken,
  refreshSession,
  clearTokens,
} from './tokens'
import { SESSION_EXPIRED_EVENT } from '../contexts/auth'

// В production API доступен через тот же домен через прокси nginx
const API_URL = ''

export const apiClient = axios.create({
  baseURL: API_URL,
  headers: {
    'Content-Type': 'application/json',
  },
  timeout: 15000,
  withCredentials: false, // Не отправляем куки
})

// Добавляем токен из localStorage
apiClient.interceptors.request.use((config) => {
  const token = getAccessToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  console.log(`→ ${config.method?.toUpperCase()} ${config.baseURL}${config.url}`, config.data)
  return config
})

/** Запрос, для которого уже пытались продлить сессию — повтор не зацикливаем. */
interface RetriableConfig extends InternalAxiosRequestConfig {
  _retried?: boolean
}

/**
 * Обработка ответов.
 *
 * <p><b>Почему так.</b> Ранее при 401 токен просто удалялся из localStorage, а редирект
 * был закомментирован: администратор не получал уведомления о перелогине, данные «тихо»
 * переставали грузиться. Теперь: при 401 — прозрачное продление сессии (refresh) и повтор
 * запроса; если продлить не удалось — событие «сессия истекла» (провайдер покажет
 * уведомление и уведёт на вход). 403 (нет прав) панель <b>не</b> покидает.
 */
apiClient.interceptors.response.use(
  (response) => {
    console.log(`✅ ${response.status} ${response.config.url}`)
    return response
  },
  async (error: AxiosError) => {
    const config = error.config as RetriableConfig | undefined
    const status = error.response?.status

    // 401 — сессия недействительна. Пытаемся продлить один раз и повторить запрос.
    if (status === 401 && config && !config._retried && !config.url?.includes('/api/auth/')) {
      config._retried = true
      const newToken = await refreshSession()
      if (newToken) {
        config.headers.Authorization = `Bearer ${newToken}`
        return apiClient.request(config)
      }
      clearTokens()
      window.dispatchEvent(new CustomEvent(SESSION_EXPIRED_EVENT))
      return Promise.reject(error)
    }

    if (status === 401 && !config?.url?.includes('/api/auth/')) {
      // Продление уже пробовали — завершаем сессию.
      clearTokens()
      window.dispatchEvent(new CustomEvent(SESSION_EXPIRED_EVENT))
    } else if (error.code === 'ERR_NETWORK') {
      console.error('❌ Network Error - backend недоступен')
    } else if (status === 403) {
      // Недостаточно прав — это НЕ истечение сессии, из панели не выходим.
      console.warn(`⛔ 403 ${config?.url}`, error.response?.data)
    } else {
      console.error(`❌ ${status || 'Error'} ${config?.url}`, error.response?.data)
    }
    return Promise.reject(error)
  }
)

