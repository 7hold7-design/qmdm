import { useQuery } from '@tanstack/react-query';
import { apiClient } from './client';
import type { MqttStatus } from '../types';

/**
 * Состояние MQTT-канала публикации (F2): почему команды не приходят мгновенно.
 *
 * Отдельный запрос, а не поле дашборда: нужен и на главной, и в карточке устройства.
 * Период 60 с — деградация канала не мгновенна, а «шторм» опросов здесь не нужен.
 * Секретов в ответе нет (признак, времена попыток, текст ошибки).
 */
export const useMqttStatus = () => {
  return useQuery({
    queryKey: ['mqtt-status'],
    queryFn: async () => {
      const { data } = await apiClient.get<MqttStatus>('/api/stats/mqtt');
      return data;
    },
    refetchInterval: 60_000,
    refetchIntervalInBackground: false,
    retry: 1,
  });
};
