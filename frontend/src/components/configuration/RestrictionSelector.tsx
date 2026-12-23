import { useId, useState } from 'react';

/**
 * Выбор ограничений устройства (Android {@code UserManager.DISALLOW_*}).
 *
 * <p>Значения сериализуются в то же CSV-поле конфигурации {@code restrictions}, которое
 * применяет клиент (`Utils.lockUserRestrictions`). Каталог — курированный под киоск и
 * безопасность; список совпадает с серверным `RestrictionCatalog` (сервер — источник истины).
 * Для значений вне каталога сохранён режим «Дополнительно» (сервер принимает корректные
 * по формату ключи) — см. `.clinerules/03-api-contracts.md`.
 */

type RestrictionGroup = 'NETWORK' | 'APPS' | 'ACCOUNTS' | 'DEVICE' | 'PRIVACY';

interface RestrictionEntry {
  value: string;
  label: string;
  group: RestrictionGroup;
  /** Минимальный Android API; на более старых устройствах платформа игнорирует ограничение. */
  minApi: number;
  /** Требует осознанного применения (влияет на работу MDM/оверлеев). */
  dangerous?: boolean;
}

const GROUP_ORDER: RestrictionGroup[] = ['NETWORK', 'APPS', 'ACCOUNTS', 'DEVICE', 'PRIVACY'];

const GROUP_LABELS: Record<RestrictionGroup, string> = {
  NETWORK: 'Сеть и связь',
  APPS: 'Приложения',
  ACCOUNTS: 'Учётные записи',
  DEVICE: 'Устройство и сброс',
  PRIVACY: 'Приватность и датчики',
};

const RESTRICTIONS: RestrictionEntry[] = [
  // Сеть и связь
  { value: 'no_config_wifi', label: 'Запретить изменение настроек Wi-Fi', group: 'NETWORK', minApi: 18 },
  { value: 'no_change_wifi_state', label: 'Запретить включение и выключение Wi-Fi', group: 'NETWORK', minApi: 33 },
  { value: 'no_add_wifi_config', label: 'Запретить добавление сетей Wi-Fi', group: 'NETWORK', minApi: 33 },
  { value: 'no_wifi_direct', label: 'Запретить Wi-Fi Direct', group: 'NETWORK', minApi: 33 },
  { value: 'no_config_bluetooth', label: 'Запретить изменение настроек Bluetooth', group: 'NETWORK', minApi: 18 },
  { value: 'no_bluetooth_sharing', label: 'Запретить передачу файлов по Bluetooth', group: 'NETWORK', minApi: 26 },
  { value: 'no_outgoing_beam', label: 'Запретить передачу через Android Beam (NFC)', group: 'NETWORK', minApi: 22 },
  { value: 'no_config_mobile_networks', label: 'Запретить изменение мобильных сетей', group: 'NETWORK', minApi: 21 },
  { value: 'no_config_tethering', label: 'Запретить точку доступа и USB-модем', group: 'NETWORK', minApi: 21 },
  { value: 'no_wifi_tethering', label: 'Запретить Wi-Fi точку доступа', group: 'NETWORK', minApi: 33 },
  { value: 'no_config_vpn', label: 'Запретить изменение настроек VPN', group: 'NETWORK', minApi: 21 },
  { value: 'disallow_config_private_dns', label: 'Запретить изменение Private DNS', group: 'NETWORK', minApi: 29 },
  { value: 'no_bluetooth', label: 'Полностью отключить Bluetooth', group: 'NETWORK', minApi: 26 },
  { value: 'no_data_roaming', label: 'Запретить передачу данных в роуминге', group: 'NETWORK', minApi: 24 },
  { value: 'no_airplane_mode', label: 'Запретить включение режима «самолёт»', group: 'NETWORK', minApi: 28 },
  { value: 'no_cellular_2g', label: 'Запретить сети 2G', group: 'NETWORK', minApi: 34 },
  { value: 'no_config_cell_broadcasts', label: 'Запретить изменение настроек сотовых broadcast-сообщений', group: 'NETWORK', minApi: 21 },
  // Приложения
  { value: 'no_install_apps', label: 'Запретить установку приложений', group: 'APPS', minApi: 18, dangerous: true },
  { value: 'no_uninstall_apps', label: 'Запретить удаление приложений', group: 'APPS', minApi: 18, dangerous: true },
  { value: 'no_install_unknown_sources', label: 'Запретить установку из неизвестных источников', group: 'APPS', minApi: 18 },
  { value: 'no_install_unknown_sources_globally', label: 'Запретить установку из неизвестных источников (все пользователи)', group: 'APPS', minApi: 29 },
  { value: 'no_control_apps', label: 'Запретить управление приложениями (очистка данных, остановка)', group: 'APPS', minApi: 21 },
  { value: 'no_config_default_apps', label: 'Запретить смену приложений по умолчанию', group: 'APPS', minApi: 34 },
  { value: 'no_autofill', label: 'Запретить автозаполнение', group: 'APPS', minApi: 26 },
  // Учётные записи
  { value: 'no_add_user', label: 'Запретить добавление пользователей', group: 'ACCOUNTS', minApi: 21 },
  { value: 'no_remove_user', label: 'Запретить удаление пользователей', group: 'ACCOUNTS', minApi: 18 },
  { value: 'no_add_managed_profile', label: 'Запретить добавление рабочего профиля', group: 'ACCOUNTS', minApi: 26 },
  { value: 'no_remove_managed_profile', label: 'Запретить удаление рабочего профиля', group: 'ACCOUNTS', minApi: 26 },
  { value: 'no_modify_accounts', label: 'Запретить изменение учётных записей', group: 'ACCOUNTS', minApi: 18 },
  { value: 'no_user_switch', label: 'Запретить переключение пользователей', group: 'ACCOUNTS', minApi: 28 },
  // Устройство и сброс
  { value: 'no_factory_reset', label: 'Запретить сброс к заводским настройкам', group: 'DEVICE', minApi: 21, dangerous: true },
  { value: 'no_network_reset', label: 'Запретить сброс настроек сети', group: 'DEVICE', minApi: 23 },
  { value: 'no_safe_boot', label: 'Запретить безопасный режим', group: 'DEVICE', minApi: 23 },
  { value: 'no_physical_media', label: 'Запретить физические носители (SD/USB)', group: 'DEVICE', minApi: 21 },
  { value: 'no_usb_file_transfer', label: 'Запретить передачу файлов по USB', group: 'DEVICE', minApi: 18 },
  { value: 'no_debugging_features', label: 'Запретить отладку по USB', group: 'DEVICE', minApi: 21 },
  { value: 'no_create_windows', label: 'Запретить окна поверх других приложений', group: 'DEVICE', minApi: 21, dangerous: true },
  { value: 'no_system_error_dialogs', label: 'Запретить системные диалоги об ошибках', group: 'DEVICE', minApi: 28 },
  { value: 'no_config_date_time', label: 'Запретить изменение даты и времени', group: 'DEVICE', minApi: 28 },
  { value: 'no_config_locale', label: 'Запретить изменение языка и региона', group: 'DEVICE', minApi: 28 },
  { value: 'no_config_credentials', label: 'Запретить изменение учётных данных (сертификаты, VPN)', group: 'DEVICE', minApi: 18 },
  { value: 'no_set_wallpaper', label: 'Запретить смену обоев', group: 'DEVICE', minApi: 24 },
  { value: 'no_printing', label: 'Запретить печать', group: 'DEVICE', minApi: 28 },
  { value: 'no_ambient_display', label: 'Запретить Always On Display', group: 'DEVICE', minApi: 28 },
  // Приватность и датчики
  { value: 'no_share_location', label: 'Запретить передачу геолокации приложениям', group: 'PRIVACY', minApi: 18 },
  { value: 'no_config_location', label: 'Запретить переключение геолокации', group: 'PRIVACY', minApi: 28, dangerous: true },
  { value: 'disallow_camera_toggle', label: 'Запретить камеру', group: 'PRIVACY', minApi: 31 },
  { value: 'disallow_microphone_toggle', label: 'Запретить микрофон', group: 'PRIVACY', minApi: 31 },
  { value: 'no_unmute_microphone', label: 'Микрофон нельзя включить (остаётся выключенным)', group: 'PRIVACY', minApi: 21 },
];

const KNOWN_VALUES = new Set(RESTRICTIONS.map((r) => r.value));

/** Формат ключа ограничения — совпадает с серверным (`RestrictionCatalog.KEY_PATTERN`). */
const KEY_RE = /^[a-z][a-z0-9_]{0,63}$/;

function parseCsv(value: string): string[] {
  return value
    .split(',')
    .map((t) => t.trim())
    .filter((t) => t.length > 0);
}

interface RestrictionSelectorProps {
  /** CSV-строка ограничений (поле конфигурации `restrictions`). */
  value: string;
  onChange: (csv: string) => void;
}

export function RestrictionSelector({ value, onChange }: RestrictionSelectorProps) {
  const groupId = useId();
  const extraId = useId();

  // Локальный текст режима «Дополнительно»: хранится как набрано, чтобы не «съедать»
  // недонабранные (пока невалидные) ключи во время ввода.
  const [extraText, setExtraText] = useState<string>(() =>
    parseCsv(value)
      .filter((t) => !KNOWN_VALUES.has(t.toLowerCase()))
      .join(', '),
  );

  // Отмеченные каталог-значения выводим из текущего CSV (единственный источник истины — props).
  const selected = new Set(
    parseCsv(value)
      .map((t) => t.toLowerCase())
      .filter((t) => KNOWN_VALUES.has(t)),
  );

  const compose = (base: Set<string>, extraRaw: string[]): string => {
    const sel = new Set(base);
    const extraOut: string[] = [];
    for (const raw of extraRaw) {
      const t = raw.trim().toLowerCase();
      if (t.length === 0) continue;
      if (KNOWN_VALUES.has(t)) {
        sel.add(t);
        continue;
      }
      if (KEY_RE.test(t) && !sel.has(t) && !extraOut.includes(t)) {
        extraOut.push(t);
      }
    }
    const known = RESTRICTIONS.filter((r) => sel.has(r.value)).map((r) => r.value);
    return [...known, ...extraOut].join(',');
  };

  const handleToggle = (restrictionValue: string, checked: boolean) => {
    const next = new Set(selected);
    if (checked) next.add(restrictionValue);
    else next.delete(restrictionValue);
    onChange(compose(next, parseCsv(extraText)));
  };

  const handleExtraChange = (text: string) => {
    setExtraText(text);
    onChange(compose(selected, parseCsv(text)));
  };

  const dangerousSelected = RESTRICTIONS.filter((r) => r.dangerous && selected.has(r.value));

  return (
    <div className="space-y-4">
      {GROUP_ORDER.map((group) => {
        const items = RESTRICTIONS.filter((r) => r.group === group);
        if (items.length === 0) return null;
        return (
          <fieldset key={group} className="border border-border rounded-lg p-4">
            <legend className="px-1 text-sm font-semibold text-gray-700">{GROUP_LABELS[group]}</legend>
            <div className="space-y-1">
              {items.map((r) => {
                const id = `${groupId}-${r.value}`;
                return (
                  <div key={r.value} className="flex items-start gap-2">
                    <input
                      type="checkbox"
                      id={id}
                      className="mt-1"
                      checked={selected.has(r.value)}
                      onChange={(e) => handleToggle(r.value, e.target.checked)}
                    />
                    <label htmlFor={id} className="text-sm text-gray-700 cursor-pointer">
                      {r.label}
                      <span className="ml-1 text-xs text-gray-400">(Android {r.minApi}+)</span>
                    </label>
                  </div>
                );
              })}
            </div>
          </fieldset>
        );
      })}

      {dangerousSelected.length > 0 && (
        <div className="bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 text-amber-800 dark:text-amber-300 px-4 py-3 rounded-lg text-sm">
          <b>Внимание.</b> Выбранные ограничения влияют на работу MDM:
          <ul className="list-disc ml-5 mt-1">
            {dangerousSelected.map((r) => (
              <li key={r.value}>
                <code>{r.value}</code> — {r.label}
              </li>
            ))}
          </ul>
        </div>
      )}

      <div>
        <label htmlFor={extraId} className="block text-sm font-medium text-gray-700 mb-1">
          Дополнительно (значения вне каталога)
        </label>
        <textarea
          id={extraId}
          rows={2}
          value={extraText}
          onChange={(e) => handleExtraChange(e.target.value)}
          placeholder="Например: no_fun"
          className="block w-full rounded-lg border-border-strong shadow-sm focus:border-indigo-500 focus:ring-indigo-500 sm:text-sm border px-4 py-2.5"
        />
        <p className="text-xs text-gray-500 mt-1">
          Ключи ограничений (<code>UserManager.DISALLOW_*</code>), которых нет в каталоге, через
          запятую. Сервер принимает только корректный формат ключа.
        </p>
      </div>
    </div>
  );
}
