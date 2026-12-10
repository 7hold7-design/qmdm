import { useId, useState } from 'react';

/**
 * Bluetooth allowlist (V43): редактор списка разрешённых Bluetooth-устройств.
 *
 * <p>Публичного per-device whitelist Bluetooth в Android нет, поэтому на устройстве политика
 * двухслойная (предсопряжение + запрет конфигурирования). Значение сериализуется в поле
 * конфигурации `bluetoothAllowedDevices` — строки `<метка>|<MAC>` (одна на строку), которое
 * применяет клиент и нормализует сервер (формат MAC, дедупликация).
 *
 * <p>Семантика пустого списка при включённом режиме — «сопряжать нельзя ничего» (поясняется в UI).
 */

interface BluetoothAllowlistEditorProps {
  /** Строка allowlist (поле конфигурации `bluetoothAllowedDevices`). */
  value: string;
  onChange: (value: string) => void;
}

interface Row {
  label: string;
  mac: string;
}

/** Формат MAC — совпадает с серверным (`BluetoothAllowlist.MAC_PATTERN`). */
const MAC_RE = /^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$/;

function parseRows(value: string): Row[] {
  const rows: Row[] = value
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
    .map((line) => {
      const bar = line.indexOf('|');
      return bar >= 0
        ? { label: line.slice(0, bar).trim(), mac: line.slice(bar + 1).trim() }
        : { label: '', mac: line };
    });
  return rows.length > 0 ? rows : [{ label: '', mac: '' }];
}

function serialize(rows: Row[]): string {
  return rows
    .map((r) => ({ label: r.label.trim(), mac: r.mac.trim() }))
    .filter((r) => r.mac.length > 0)
    .map((r) => `${r.label}|${r.mac}`)
    .join('\n');
}

export function BluetoothAllowlistEditor({ value, onChange }: BluetoothAllowlistEditorProps) {
  const baseId = useId();
  const [rows, setRows] = useState<Row[]>(() => parseRows(value));

  const update = (next: Row[]) => {
    setRows(next);
    onChange(serialize(next));
  };

  const handleChange = (index: number, patch: Partial<Row>) => {
    update(rows.map((r, i) => (i === index ? { ...r, ...patch } : r)));
  };

  const handleAdd = () => update([...rows, { label: '', mac: '' }]);

  const handleRemove = (index: number) => {
    const next = rows.filter((_, i) => i !== index);
    update(next.length > 0 ? next : [{ label: '', mac: '' }]);
  };

  return (
    <fieldset className="border border-border rounded-lg p-4">
      <legend className="px-1 text-sm font-semibold text-gray-700">
        Разрешённые Bluetooth-устройства
      </legend>

      <div className="space-y-2">
        {rows.map((row, index) => {
          const macId = `${baseId}-mac-${index}`;
          const labelId = `${baseId}-label-${index}`;
          const macInvalid = row.mac.trim().length > 0 && !MAC_RE.test(row.mac.trim());
          return (
            <div key={index} className="flex items-start gap-2">
              <div className="flex-1">
                <label htmlFor={labelId} className="sr-only">
                  Метка устройства
                </label>
                <input
                  id={labelId}
                  type="text"
                  value={row.label}
                  maxLength={64}
                  placeholder="Метка (например: Сканер склада)"
                  spellCheck={false}
                  onChange={(e) => handleChange(index, { label: e.target.value })}
                  className="block w-full rounded-lg border border-border px-3 py-2 text-sm"
                />
              </div>
              <div className="flex-1">
                <label htmlFor={macId} className="sr-only">
                  MAC-адрес
                </label>
                <input
                  id={macId}
                  type="text"
                  value={row.mac}
                  maxLength={17}
                  placeholder="AA:BB:CC:DD:EE:FF"
                  autoComplete="off"
                  autoCorrect="off"
                  autoCapitalize="none"
                  spellCheck={false}
                  aria-invalid={macInvalid}
                  aria-describedby={macInvalid ? `${macId}-err` : undefined}
                  onChange={(e) => handleChange(index, { mac: e.target.value })}
                  className={`block w-full rounded-lg border px-3 py-2 text-sm ${
                    macInvalid ? 'border-red-400' : 'border-border'
                  }`}
                />
                {macInvalid && (
                  <p id={`${macId}-err`} className="mt-1 text-xs text-red-600 dark:text-red-300">
                    Формат MAC: AA:BB:CC:DD:EE:FF
                  </p>
                )}
              </div>
              <button
                type="button"
                onClick={() => handleRemove(index)}
                className="mt-1 rounded-lg border border-border px-3 py-2 text-sm text-gray-600 hover:bg-gray-50"
                aria-label={`Удалить устройство ${index + 1}`}
              >
                Удалить
              </button>
            </div>
          );
        })}
      </div>

      <button
        type="button"
        onClick={handleAdd}
        className="mt-3 rounded-lg border border-border px-3 py-1.5 text-sm font-medium text-gray-700 hover:bg-gray-50"
      >
        Добавить устройство
      </button>

      <p className="mt-2 text-xs text-gray-500">
        Подключаться можно только к перечисленным устройствам (сопряжение выполняется
        автоматически; через Настройки добавить или забыть устройство нельзя). Пустой список при
        включённом режиме означает запрет сопряжения со всеми устройствами.
      </p>
    </fieldset>
  );
}
