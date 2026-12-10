-- Bluetooth allowlist (V43): подключение только к разрешённым Bluetooth-устройствам.
--
-- КОНТЕКСТ. Публичного API «список разрешённых Bluetooth-устройств» в Android нет
-- (ни setPermittedBluetoothDevices, ни BluetoothDevicePolicy). Поэтому политика —
-- ДВУХСЛОЙНАЯ (memory-bank/plan-bluetooth-allowlist.md):
--   1) предсопряжение устройств из списка (BluetoothDevice.createBond) на клиенте;
--   2) запрет конфигурирования Bluetooth в Настройках (UserManager.DISALLOW_CONFIG_BLUETOOTH).
-- Список разрешённых хранится строкой, по образцу restrictions/allowedClasses:
-- одна запись на строку вида "<метка>|<MAC>", например:
--     Сканер склада|AA:BB:CC:DD:EE:FF
--     Принтер этикеток|11:22:33:44:55:66
--
-- ФАЗА 1 (панель → устройство):
--   bluetooth_allowed_devices  — список разрешённых (TEXT, недоверенный ввод, нормализуется
--                                на сервере: формат MAC, дедупликация, лимит строк);
--   bluetooth_enforce_allowlist — включает режим (по умолчанию false — поведение не меняется).
--
-- ФАЗА 2 (compliance): devices.security_bonded_bluetooth — фактически сопряжённые MAC из
-- отчёта устройства (/rest/devicesecurity/public/{number}); сравнение с allowlist даёт
-- нарушение BLUETOOTH_UNEXPECTED_DEVICE. Денормализация, как остальные devices.security_*.
--
-- БЕЗОПАСНОСТЬ: только DDL, аддитивно и идемпотентно (IF NOT EXISTS). MAC — не секрет,
-- но идентификатор периферии: в логи не выводится сверх необходимого (04-security-mdm.md §1.2).

ALTER TABLE configurations ADD COLUMN IF NOT EXISTS bluetooth_allowed_devices TEXT;
ALTER TABLE configurations ADD COLUMN IF NOT EXISTS bluetooth_enforce_allowlist BOOLEAN DEFAULT false;
ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_bonded_bluetooth TEXT;

COMMENT ON COLUMN configurations.bluetooth_allowed_devices IS
    'Bluetooth allowlist (V43): строки "<метка>|<MAC>". Нормализуется ConfigurationService '
    '(формат MAC, дедупликация, лимит). Пусто = не задано. Применяется клиентом вместе с '
    'bluetooth_enforce_allowlist.';
COMMENT ON COLUMN configurations.bluetooth_enforce_allowlist IS
    'Bluetooth allowlist (V43): TRUE — сопряжение только с bluetooth_allowed_devices '
    '(пустой список = строгий режим «ничего нельзя»). FALSE (default) — политика не применяется.';
COMMENT ON COLUMN devices.security_bonded_bluetooth IS
    'Bluetooth allowlist (V43): MAC фактически сопряжённых устройств из отчёта '
    '(/rest/devicesecurity/public/{number}), CSV. Используется compliance (BLUETOOTH_UNEXPECTED_DEVICE).';
