import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AxiosError } from 'axios';
import { apiClient } from './client';
import type {
  LoginResponse,
  TotpCodeRequest,
  TotpConfirmRequest,
  TotpRecoveryResponse,
  TotpSetupView,
  TotpStatus,
} from '../types';

/**
 * Второй фактор (TOTP) веб-панели — этап 2 (ADR-016).
 *
 * <p>Особенности контура: `challengeId`/`setupToken` — секреты момента (живут в памяти
 * вкладки, в `localStorage` не попадают); коды и секреты никогда не логируются;
 * `setup`/`login/totp` вызываются до выдачи сессии.
 */

/** Второй шаг входа: код аутентификатора либо одноразовый код восстановления. */
export async function completeTotpLogin(challengeId: string, code: string): Promise<LoginResponse> {
  const { data } = await apiClient.post<LoginResponse>('/api/auth/login/totp', { challengeId, code });
  return data;
}

/** Данные привязки по setup-токену (QR/секрет). */
export async function fetchTotpSetup(setupToken: string): Promise<TotpSetupView> {
  const { data } = await apiClient.post<TotpSetupView>('/api/auth/totp/setup', { setupToken });
  return data;
}

/**
 * Подтверждение привязки: первый код + подтверждение сохранения кодов восстановления.
 *
 * <p>В ответ приходят одноразовые коды (показ ровно один раз) и — по решению владельца —
 * полноценная сессия: второй код вводить не требуется. Панель применяет сессию только
 * после обязательного чекбокса «Я сохранил коды восстановления».
 */
export async function confirmTotpSetup(
  payload: TotpConfirmRequest,
): Promise<LoginResponse & { recoveryCodes: string[] }> {
  const { data } = await apiClient.post<LoginResponse & { recoveryCodes: string[] }>(
    '/api/auth/totp/setup/confirm',
    payload,
  );
  return data;
}

/** Состояние второго фактора текущего пользователя. */
export function useTotpStatus() {
  return useQuery({
    queryKey: ['totp', 'status'],
    queryFn: async () => {
      const { data } = await apiClient.get<TotpStatus>('/api/auth/totp/status');
      return data;
    },
    staleTime: 30_000,
  });
}

/** Отключение второго фактора (для `ROLE_ADMIN` сервер ответит 403). */
export function useDisableTotp() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: TotpCodeRequest) => {
      const { data } = await apiClient.post<TotpStatus>('/api/auth/totp/disable', payload);
      return data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['totp', 'status'] }),
  });
}

/** Перевыпуск одноразовых кодов восстановления (показ один раз). */
export function useReissueRecoveryCodes() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: TotpCodeRequest) => {
      const { data } = await apiClient.post<TotpRecoveryResponse>('/api/auth/totp/recovery-codes', payload);
      return data.recoveryCodes;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['totp', 'status'] }),
  });
}

/** Перепривязка (смена секрета): возвращает новый секрет и setup-токен для подтверждения. */
export function useRebindTotp() {
  return useMutation({
    mutationFn: async (payload: TotpCodeRequest) => {
      const { data } = await apiClient.post<TotpSetupView>('/api/auth/totp/rebind/start', payload);
      return data;
    },
  });
}

/**
 * Текст ошибки контура панели: сервер отдаёт `{"message","status"}` (или `{"error"}`),
 * внутренние детали наружу не раскрываются (`02-server-backend.md` §3).
 */
export function totpErrorText(error: unknown, fallback = 'Не удалось выполнить операцию'): string {
  const err = error as AxiosError<{ message?: string; error?: string }>;
  return err.response?.data?.message ?? err.response?.data?.error ?? fallback;
}
