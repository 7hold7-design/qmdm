import { useQuery } from '@tanstack/react-query'
import { apiClient } from './client'
import type { DeviceAdminPassword } from '../types'

/**
 * Производный пароль администратора устройства (контракт D20, панель).
 *
 * Устройство пускает в админ-панель по такому паролю, когда в конфигурации **не** задан
 * онлайн-пароль (клиентский `AdminPasswordManager.deriveDefault`: serial → IMEI → deviceId,
 * последние 6 цифр). Сервер сообщает также источник identity и то, какой пароль действует
 * фактически, — это обязательные оговорки для UI.
 *
 * Запрос идёт по `deviceId` (`devices.device_id`, не UUID). Право — `device:write`
 * (ADMIN/OPERATOR; VIEWER получит `403`), факт выдачи пишется в аудит, поэтому запрос
 * выполняется **только по явному действию** администратора (`enabled` = «Показать»).
 */
export const useDeviceAdminPassword = (deviceId?: string, enabled = false) => {
  return useQuery({
    queryKey: ['device-admin-password', deviceId],
    queryFn: async () => {
      const { data } = await apiClient.get<DeviceAdminPassword>(
        `/api/devices/${encodeURIComponent(deviceId as string)}/admin-password`,
      )
      return data
    },
    enabled: Boolean(deviceId) && enabled,
    // Значение меняется только вместе с serial/IMEI/deviceId и конфигурацией — кэш не мешает.
    staleTime: 5 * 60 * 1000,
    retry: false,
  })
}
