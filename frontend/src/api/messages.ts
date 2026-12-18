import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import { filenameFromDisposition } from '../utils/downloadFilename';
import type { PageResponse } from './locations';
import type {
  MessageBroadcast,
  MessageDelivery,
  MessageRecipients,
  MessageSendRequest,
  MessageSendResponse,
} from '../types';

/**
 * Сообщения администратора (Этап 1): предпросмотр получателей и отправка.
 *
 * Отправка — массовая операция: сервер создаёт по команде `SHOW_MESSAGE` на устройство, поэтому
 * панель обязана показать число получателей **до** отправки (диалог подтверждения) и не выдавать
 * «доставлено» за факт — доставку подтверждает устройство, статус виден в его карточке.
 */

/** Предпросмотр: сколько устройств получит сообщение (обновляется при смене цели/получателя). */
export const useMessageRecipients = (request: MessageSendRequest, enabled: boolean) =>
  useQuery({
    queryKey: ['messages', 'recipients', request.target, request.deviceId ?? '',
      request.groupId ?? '', request.configurationId ?? '', request.includeInactive ?? false],
    queryFn: async () => {
      const { data } = await apiClient.get<MessageRecipients>('/api/messages/recipients', {
        params: {
          target: request.target,
          deviceId: request.deviceId || undefined,
          groupId: request.groupId || undefined,
          configurationId: request.configurationId || undefined,
          includeInactive: request.includeInactive ?? false,
        },
      });
      return data;
    },
    // Без выбранного получателя запрос бессмыслен (вернул бы «весь парк» для GROUP).
    enabled,
    staleTime: 30_000,
    retry: false,
  });

/** Отправка рассылки. Ответ содержит `messageId` и фактическое число получателей. */
export const useSendMessage = () =>
  useMutation<MessageSendResponse, unknown, MessageSendRequest>({
    mutationFn: async (request: MessageSendRequest) => {
      const { data } = await apiClient.post<MessageSendResponse>('/api/messages', request);
      return data;
    },
  });

/** История рассылок со статистикой доставки (Этап 2). */
export const useMessages = (page: number, size: number) =>
  useQuery({
    queryKey: ['messages', 'history', page, size],
    queryFn: async () => {
      const { data } = await apiClient.get<PageResponse<MessageBroadcast>>('/api/messages', {
        params: { page, size },
      });
      return data;
    },
  });

/** Детализация рассылки: статус по каждому устройству. */
export const useMessageDeliveries = (messageId: string | null, page: number, size: number) =>
  useQuery({
    queryKey: ['messages', 'deliveries', messageId, page, size],
    queryFn: async () => {
      const { data } = await apiClient.get<PageResponse<MessageDelivery>>(
        `/api/messages/${messageId}/deliveries`,
        { params: { page, size } }
      );
      return data;
    },
    enabled: Boolean(messageId),
  });

/**
 * Отмена недоставленных: устройство не получит сообщение, которое ещё не забрало.
 * Уже показанные сообщения отозвать нельзя — панель об этом предупреждает.
 */
export const useCancelMessage = () => {
  const qc = useQueryClient();
  return useMutation<MessageBroadcast, unknown, string>({
    mutationFn: async (messageId: string) => {
      const { data } = await apiClient.post<MessageBroadcast>(`/api/messages/${messageId}/cancel`);
      return data;
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['messages'] });
      // Отмена закрывает команды — карточки устройств должны показать это без F5.
      qc.invalidateQueries({ queryKey: ['device-commands'] });
    },
  });
};

/**
 * Выгрузка истории рассылок в CSV.
 *
 * Формат — как у остальных отчётов панели (UTF-8 + BOM, разделитель `;`, нейтрализация формул
 * Excel): файл открывается в Excel с кириллицей без «кракозябр». Доступ — **только ADMIN**
 * (на сервере `hasRole('ADMIN')`): выгрузка содержит тексты объявлений и цели рассылок, то есть
 * ту же область, что и раздел «Сообщения».
 */
export const useDownloadMessagesCsv = () =>
  useMutation({
    mutationFn: async () => {
      const res = await apiClient.get<Blob>('/api/reports/messages', { responseType: 'blob' });

      const filename =
        filenameFromDisposition(res.headers['content-disposition'] as string | undefined) ||
        'messages.csv';

      const blob = new Blob([res.data], { type: 'text/csv;charset=utf-8' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = filename;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      return filename;
    },
  });
