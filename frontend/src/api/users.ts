import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type {
  PanelUser,
  PanelUserCreateRequest,
  PanelUserUpdateRequest,
  PasswordResetRequest,
} from '../types';

/**
 * Пользователи панели. Весь контур закрыт ролью ADMIN
 * (`/api/admin/users`, `@PreAuthorize("hasRole('ADMIN')")`).
 */
export const usePanelUsers = (search?: string) => {
  return useQuery({
    queryKey: ['panel-users', search ?? ''],
    queryFn: async () => {
      const params = search ? `?search=${encodeURIComponent(search)}` : '';
      const { data } = await apiClient.get<PanelUser[]>(`/api/admin/users${params}`);
      return data;
    },
    // Список меняется только из панели; SSE-события его не покрывают (не доменный объект).
    refetchInterval: 5 * 60_000,
    refetchIntervalInBackground: false,
  });
};

export const useCreatePanelUser = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (payload: PanelUserCreateRequest) => {
      const { data } = await apiClient.post<PanelUser>('/api/admin/users', payload);
      return data;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['panel-users'] }),
  });
};

export const useUpdatePanelUser = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, data }: { id: string; data: PanelUserUpdateRequest }) => {
      const { data: res } = await apiClient.put<PanelUser>(`/api/admin/users/${id}`, data);
      return res;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['panel-users'] }),
  });
};

/** Сброс пароля учётной записи (ADMIN). Значение пароля нигде не сохраняется. */
export const useResetPanelUserPassword = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ id, payload }: { id: string; payload: PasswordResetRequest }) => {
      await apiClient.post(`/api/admin/users/${id}/password`, payload);
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['panel-users'] }),
  });
};

export const useDeletePanelUser = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      await apiClient.delete(`/api/admin/users/${id}`);
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['panel-users'] }),
  });
};

/**
 * Сброс второго фактора (TOTP) пользователю — действие ADMIN при утере телефона
 * и кодов восстановления (ADR-016 §3.5). Себя сбросить нельзя: сервер вернёт 400.
 *
 * <p>После сброса пользователь при следующем входе пройдёт принудительную настройку 2FA
 * (`TOTP_SETUP_REQUIRED`).
 */
export const useResetUserTotp = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      const { data } = await apiClient.post<PanelUser>(`/api/admin/users/${id}/totp/reset`);
      return data;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['panel-users'] });
      qc.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};

