import type { ConfigurationApplicationSetting, DeviceInfoApplicationSetting } from '../types';

/**
 * Статус настройки, сообщённой устройством, относительно конфигурации устройства.
 * - `match` — значение на устройстве совпадает с конфигурацией;
 * - `differs` — настройка есть в конфигурации, но значение отличается (кандидат на «записать в конфигурацию»);
 * - `device_only` — настройки нет в конфигурации (устройство создало её само; можно перенести в конфигурацию).
 */
export type ReportedSettingState = 'match' | 'differs' | 'device_only';

export interface ReportedSettingComparison {
  packageId: string;
  name: string;
  reportedValue: string;
  /** Значение из конфигурации или `null`, если настройки в конфигурации нет. */
  configValue: string | null;
  /** Время изменения значения на устройстве (epoch ms) или `null`. */
  lastUpdate: number | null;
  state: ReportedSettingState;
}

/**
 * Сравнивает снимок «Настроек приложений» с устройства (из `devices.info`) с конфигурацией устройства.
 *
 * <p>Сравнение делается в панели, потому что данные уже есть (`GET /api/configurations/{id}`) — отдельный
 * маршрут «diff» расширял бы контракт без пользы. Логика чистая: список конфигурации не мутируется.
 */
export function compareReportedSettings(
  reported: DeviceInfoApplicationSetting[] | undefined,
  configSettings: ConfigurationApplicationSetting[] | undefined,
): ReportedSettingComparison[] {
  if (!reported || reported.length === 0) {
    return [];
  }
  const byKey = new Map<string, ConfigurationApplicationSetting>();
  (configSettings ?? []).forEach((setting) => {
    byKey.set(`${setting.packageId}.${setting.settingName}`, setting);
  });

  return reported.map((item) => {
    const packageId = item.packageId ?? '';
    const name = item.name ?? '';
    const reportedValue = item.value ?? '';
    const config = byKey.get(`${packageId}.${name}`);
    const configValue = config ? (config.settingValue ?? '') : null;

    let state: ReportedSettingState = 'device_only';
    if (config) {
      state = configValue === reportedValue ? 'match' : 'differs';
    }
    return { packageId, name, reportedValue, configValue, lastUpdate: item.lastUpdate ?? null, state };
  });
}
