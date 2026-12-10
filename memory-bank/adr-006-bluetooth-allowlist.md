# ADR-006. Bluetooth allowlist — подключение только к разрешённым устройствам

> **Статус:** принято и **реализовано** (2026-12-07). План — `plan-bluetooth-allowlist.md`.
> **Область:** backend (Configuration, DTO, миграция V43, compliance), Android-клиент
> (`BluetoothPolicy` + `BluetoothPolicyManager`), панель (`ConfigurationForm` + `BluetoothAllowlistEditor`).
> **Контекст платформы:** `DevicePolicyManager` в Android 12…17 **не имеет** per-device API для
> Bluetooth; публичного «списка разрешённых Bluetooth-устройств» **нет** (`setPermittedBluetoothDevices`
> / `BluetoothDevicePolicy` отсутствуют даже в android-36/37).

## 1. Контекст

Bluetooth в проекте был **только тумблером on/off** (`configurations.bluetooth`, применение — `BluetoothAdapter.enable/disable`). Задача — разрешить подключение **только к заданному списку** устройств (allowlist), применяя политику на устройстве под Device Owner.

## 2. Решение

**Двухслойный подход** (единственно возможный на публичных API):

| Слой | Инструмент | Эффект |
|---|---|---|
| 1. Предсопряжение allowlist | `BluetoothAdapter.getRemoteDevice(mac)` + `BluetoothDevice.createBond()` | устройство само сопрягает разрешённые |
| 2. Запрет конфигурирования | `DevicePolicyManager.addUserRestriction(UserManager.DISALLOW_CONFIG_BLUETOOTH)` | через Настройки добавить/забыть устройство **нельзя** |

`DISALLOW_CONFIG_BLUETOOTH` (AOSP): *«disallowed from configuring bluetooth via Settings… does not prevent the user from using bluetooth»* — ровно нужный примитив: закрывает сопряжение «чужого» через UI, не мешая работе уже сопряжённых.

**Хранение.** `configurations.bluetooth_allowed_devices TEXT` — строки `<метка>|<MAC>` (по образцу `restrictions`), флаг `bluetooth_enforce_allowlist BOOLEAN DEFAULT false`. Минимальная миграция, без join/N+1.

**Семантика.** Политика активна, если `bluetoothEnforceAllowlist == true` **и** Device Owner **и** `bluetooth != off`. Пустой список при включённом режиме = строгий: «сопрягать нельзя ничего».

**Compliance (Фаза 2).** Фактические сопряжённые MAC приходят в отчёте устройства (`bondedBluetoothDevices` в `DeviceSecurityReport`, G9-контур R21) и хранятся в `devices.security_bonded_bluetooth`; код `BLUETOOTH_UNEXPECTED_DEVICE` — при наличии MAC вне allowlist. Нет отчёта → `UNKNOWN` (не ложное нарушение).

## 3. Что переиспользовано (не изобреталось)

- Контур отчётов G9: `POST /rest/devicesecurity/public/{number}` → `DeviceSecurityService.saveReport` → `devices.security_*` → compliance.
- Паттерн «чистые функции + JVM-тесты»: сервер `BluetoothAllowlist` (≈ `RestrictionCatalog`), клиент `BluetoothPolicy` (≈ `RestrictionPolicy`).
- Паттерн «политика + отчёт»: `BluetoothPolicyManager` (≈ `SecurityPolicyManager`).

## 4. Последствия и честные ограничения

1. **Снять сопряжение нельзя** публичным API (`BluetoothDevice.removeBond()` — `@UnsupportedAppUsage`, скрытый). «Лишние» сопряжённые остаются; на чистом развёртывании их нет, и слой 2 не пускает новых. Список «лишних» — только диагностика/отчёт.
2. **Стороннее приложение** может инициировать сопряжение в обход Настройки — закрывается контролем установки приложений (частично через `restrictions`).
3. **`BLUETOOTH_CONNECT`** на API 31+ нужен для `getBondedDevices`/`createBond`. При отсутствии права — управляемая деградация (`SecurityException` ловится, `WARN`), без падения; выдача права Device Owner'ом — проверка Ф0.
4. **MAC** — не секрет, но идентификатор периферии: в логи не выводится сверх необходимого.
5. **Авто-подтверждение сопряжения реализовано (2026-12-07).** Телефон-initiated `createBond()` доходит до
   `BOND_STATE_BONDING` и завершается в `BONDED` только после подтверждения запроса сопряжения; в киоске
   подтвердить некому. Решение — динамический приёмник `receiver/BluetoothPairingReceiver` (action
   `BluetoothDevice.ACTION_PAIRING_REQUEST`), решение — чистая `util/BluetoothPairingPolicy`:
   подтверждаем **только** при `enforce=true` и **только** для MAC из allowlist; иначе не вмешиваемся.
   Регистрация идемпотентна, вызывается из `BluetoothPolicyManager.applyAndReport()` (`enable`/`disable`).
   **Два дефекта, найденных только прогоном на `RF8N90KMN9J`:**
   - **`RECEIVER_NOT_EXPORTED` не доставляет системный broadcast на API < 33:** AndroidX реализует его через
     собственное signature-разрешение, которого у системы (UID 1000) нет → broadcast не доходил.
     Исправлено на **`RECEIVER_EXPORTED`** — безопасно: `ACTION_PAIRING_REQUEST` защищённый (спуфинг невозможен).
   - **`setPairingConfirmation()` отклоняется платформой** при сопряжении с Windows: `variant 2`, системный лог
     `BluetoothBondStateMachine: result : false`, `sspRequestCallback pairingVariant 0`, `bondStateChangeCallback
     Status: 9 (PIN-or-Key-Missing)`. Windows здесь использует **PIN-модель** (программно подтвердить нельзя,
     `setPin/setPasskey` — привилегированные). При отказе приёмник честно пишет WARN и **не мешает** системе.
   **Вывод:** рабочий сценарий — «Just Works»-периферия (`PAIRING_VARIANT_CONSENT`/`OOB_CONSENT`,
   а также `PASSKEY_CONFIRMATION`, где платформа принимает подтверждение); для PIN-модели сопряжение остаётся ручным.

## 5. Отклонённые альтернативы

| Вариант | Почему нет |
|---|---|
| Скрытые API (`removeBond` через reflection) | ломается между версиями, R8/оптимизации, риск `VerifyError`; не для MDM-парка |
| `setPermittedBluetoothDevices` | API не существует |
| Полный запрет Bluetooth (`no_bluetooth`) вместо allowlist | другая задача (уже есть как `bluetooth=off`) |
| Таблица-коллекция для списка | лишний join/N+1; принятый приём — строковые списки в конфигурации |
