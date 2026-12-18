import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { apiClient } from './client';
import type { PageResponse } from './locations';
import type {
  ApplyReportedSettingRequest,
  AppSettingHistoryEntry,
  ConfigurationApplicationSetting,
} from '../types';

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

/**
 * История изменений «Настроек приложений» устройства (D18, техдолг №45.3).
 *
 * Append-only журнал: записи появляются только при изменении значения на устройстве.
 * `enabled` включает запрос — панель грузит историю по требованию, а не при каждом
 * открытии карточки устройства (история может быть длинной).
 */
export const useAppSettingHistory = (
  deviceId: string,
  enabled: boolean,
  page = 0,
  size = 50,
) => {
  return useQuery({
    queryKey: ['app-settings-history', deviceId, page, size],
    queryFn: async () => {
      const { data } = await apiClient.get<PageResponse<AppSettingHistoryEntry>>(
        `/api/devices/${encodeURIComponent(deviceId)}/app-settings/history?page=${page}&size=${size}`,
      );
      return data;
    },
    enabled: enabled && !!deviceId,
  });
};
