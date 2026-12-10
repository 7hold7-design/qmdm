import { useMutation, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { ApplyReportedSettingRequest, ConfigurationApplicationSetting } from '../types';

/**
 * Применение значения «Настройки приложения», сообщённого устройством, в конфигурацию устройства
 * (D17, техдолг №45.2, вариант C).
 *
 * <p><b>Значение передаёт сервер, а не панель:</b> запрос несёт только `packageId` + `name`, а значение
 * берётся из снимка `devices.info` — иначе браузер мог бы записать в конфигурацию произвольную строку.
 *
 * <p><b>Действие меняет общую конфигурацию</b> (значение применится ко всем её устройствам) и пишется
 * в аудит, поэтому вызывать только по явному подтверждению администратора.
 */
export const useApplyReportedSetting = (deviceId: string, configurationId?: string) => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: ApplyReportedSettingRequest) => {
      const { data } = await apiClient.post<ConfigurationApplicationSetting>(
        `/api/devices/${encodeURIComponent(deviceId)}/app-settings/apply`,
        request,
      );
      return data;
    },
    onSuccess: () => {
      if (configurationId) {
        queryClient.invalidateQueries({ queryKey: ['configurations', configurationId] });
      }
      queryClient.invalidateQueries({ queryKey: ['configurations'] });
      queryClient.invalidateQueries({ queryKey: ['devices'] });
      queryClient.invalidateQueries({ queryKey: ['audit'] });
    },
  });
};
