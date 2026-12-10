# План реализации: Bluetooth allowlist (подключение только к разрешённым устройствам)

> **Статус:** ✅ **РЕАЛИЗОВАНО И ПРОВЕРЕНО НА УСТРОЙСТВЕ (2026-12-07)** — миграция **V43**, backend, панель,
> Android-клиент и **Фаза 2 (compliance)**. **Ф4 пройден** на `RF8N90KMN9J` (deviceId `test3`) против боевого
> контура (`qmdm-backend:pre_bt_20261207_154942`): restriction применён/снят, `createBond`-путь исполняется,
> отчёт с `bondedBluetoothDevices` дошёл, compliance без ложного `BLUETOOTH_UNEXPECTED_DEVICE`, **0 FATAL**.
> **Остаток:** прод-frontend выкачен; **Ф4 пройден** (реальное сопряжение изначально подтвердилось при ручном
> подтверждении). **Авто-подтверждение сопряжения реализовано** (`BluetoothPairingReceiver` + `BluetoothPairingPolicy`):
> broadcast доходит, политика гейтит (allowlist/enforce/variant), однако `setPairingConfirmation()` **отклоняется
> платформой** при сопряжении с Windows (PIN-модель) — ограничение Samsung/партнёра, см. `adr-006` §4.5.
>
> **Операторская инструкция по подключению периферии:** `docs/bluetooth-pairing-just-works.md`.
> Решения владельца: **двухслойный подход**, **TEXT-колонка**, **фаза 2 (compliance)**.
> Разбор решений — `memory-bank/adr-006-bluetooth-allowlist.md`.
>
> **Актуализация 2026-12-07 (дельта к редакции 2026-11-24):** миграция — **V43** (не V34; latest был V42);
> SDK клиента — **minSdk 24 / targetSdk 36 / compileSdk 36** (было 16/30/34); переиспользован контур отчётов
> **G9** (`/rest/devicesecurity/public/{number}`, `devices.security_*`) вместо нового контура; ADR — **`adr-006`**
> (был свободен).
> **Область:** backend (сущность `Configuration`, DTO, миграция, compliance),
> Android-клиент (`BluetoothPolicyManager`), панель (`ConfigurationForm.tsx`).
> **Связанные документы:** `04-security-mdm.md` (§1.2, §3, §6), `01-android-client.md`
> (§1.1, §1.3, §2.6/§2.7, §2.13), `02-server-backend.md` (§4 Flyway, §6a DTO/JPA),
> `03-api-contracts.md` (§4.3, §4.9-бис — compliance), `06-frontend-modern-web.md` (§2).

---

## 1. Задача

При включённом Bluetooth разрешить **подключение только к устройствам из заданного списка**
(allowlist). Список задаётся администратором в панели, доставляется устройству конфигурацией
и применяется клиентом на устройстве под Device Owner.

---

## 2. Контекст «as-is» (проверено по коду 2026-11-24)

Bluetooth в проекте сегодня — **только тумблер on/off**, списков устройств нет:

| Слой | Файл | Что делает |
|---|---|---|
| БД | `configurations.bluetooth` (Boolean) | флаг «включить Bluetooth» |
| Backend DTO | `dto/ConfigurationRequest.bluetooth`, `dto/ConfigurationResponse.bluetooth`, `dto/hmdm/ServerConfig.bluetooth` | передача флага |
| Mapping | `mapper/ServerConfigMapper` (`unmappedTargetPolicy = ERROR`) | Configuration → ServerConfig (плоские поля) |
| Android DTO | `launcher/json/ServerConfig.java` (`getBluetooth()/setBluetooth()`) | приём конфигурации |
| Android | `util/Utils.applyEarlyNonInteractivePolicies` (стр. 1281–1295), `service/StatusControlService` (стр. 155–163) | `BluetoothAdapter.enable()/disable()` под guard `isEnabled()` |
| Панель | `pages/ConfigurationForm.tsx:772` | `SelectField` трёхсостояние `Любой/Вкл/Выкл` |

**Уже существующие, переиспользуемые механизмы:**
- User restrictions применяются: `Utils.lockUserRestrictions/releaseUserRestrictions`
  (стр. 1115–1175), поле `ServerConfig.restrictions` (CSV), вызовы в `ConfigUpdater`
  (165–166, 876–877), `BaseActivity` (416–417), `AdminActivity` (156–159).
- Паттерн «политика + отчёт на сервер» — `helper/SecurityPolicyManager` (G9).
- Паттерн «чистые функции + unit-тесты» — `util/FileAccessPolicy` + `FileAccessPolicyTest`,
  `util/PluginApiAccessPolicy` + `PluginApiAccessPolicyTest`.
- Маппинг строковых списков через разделитель — `restrictions`, `allowedClasses`.

**Стенд:** тестовое устройство **`RF8N90KMN9J`** (Samsung SM-A315F, **Android 12 / API 31,
Device Owner**). Сборка: `minSdk 16`, `targetSdk 30`, `compileSdk 34`; манифест:
`BLUETOOTH`/`BLUETOOTH_ADMIN` (`maxSdkVersion=30`) + `BLUETOOTH_CONNECT`.

---

## 3. Платформенные факты (проверено по установленным SDK и AOSP, 2026-11-24)

Метод проверки: `javap` по `$env:LOCALAPPDATA\Android\Sdk\platforms\android-{28,31,34,36,37.0}\android.jar`
и чтение AOSP-сорцов `sources\android-35\android\os\UserManager.java`.

| # | Факт | Вывод для плана |
|---|---|---|
| 1 | ❗ В `DevicePolicyManager` (Android 12…17) по Bluetooth есть **только** `setBluetoothContactSharingDisabled()`. Класса `BluetoothDevicePolicy` / метода `setPermittedBluetoothDevices` **нет даже в android-36/37** | Публичного API «список разрешённых Bluetooth-устройств» **не существует** → нужен композитный подход |
| 2 | ✅ `UserManager.DISALLOW_CONFIG_BLUETOOTH` (`"no_config_bluetooth"`). AOSP дословно: *«Specifies if a user is disallowed from configuring bluetooth via Settings. This does **not** restrict the user from turning bluetooth on or off… This restriction doesn't prevent the user from using bluetooth.»* | **Ключевой примитив**: запрещает сопряжение/забывание через Настройки, но не мешает пользоваться уже сопряжёнными устройствами. Ставится Device Owner'ом через публичный `addUserRestriction` (API 18+) |
| 3 | ✅ `BluetoothAdapter.getRemoteDevice(address)` + `BluetoothDevice.createBond()` — **public** (проверено `javap`: `createBond()` есть в 28/31/34/36) | Предсопряжение разрешённых устройств программируемо без скрытых API |
| 4 | ✅ `BluetoothAdapter.getBondedDevices()` (public, API 5+), `getBondState()`/`BOND_*` | Чтение фактического списка сопряжённых — для отчёта и compliance |
| 5 | ❌ `BluetoothDevice.removeBond()` — **скрытый** (`@UnsupportedAppUsage`), в `javap` отсутствует | Разорвать сопряжение публичным API **нельзя** → снятие «лишних» только best-effort (отдельная фаза/root) |
| 6 | `UserManager.DISALLOW_BLUETOOTH` (`"no_bluetooth"`) — запрет Bluetooth **полностью**; `DISALLOW_BLUETOOTH_SHARING` — исходящий шаринг | Не путать с нашей задачей; полный запрет = `bluetooth=off` (уже есть) |

**Следствие:** реализуем «**подключение только к разрешённым**» как:
1) **предсопряжение** устройств из allowlist (`createBond`), и
2) **запрет конфигурирования** Bluetooth в Настройках (`DISALLOW_CONFIG_BLUETOOTH`),
поскольку чисто публичного per-device allowlist в Android нет.

---

## 4. Решения (согласованы владельцем)

### 4.1. Двухслойный подход

| Слой | Что делает | Инструмент (платформенный) |
|---|---|---|
| **1. Предсопряжение allowlist** | Устройство само сопрягает устройства из списка и удерживает `bluetooth` включённым | `BluetoothAdapter.getRemoteDevice` + `BluetoothDevice.createBond()` |
| **2. Запрет конфигурирования** | Пользователь **не может** добавить новое или забыть устройство через Настройки → подключиться можно **только** к предсопряжённым | `DevicePolicyManager.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_BLUETOOTH)` |

**Почему так:** публичного «whitelist Bluetooth-устройств» в Android нет (§3, факт 1),
а `DISALLOW_CONFIG_BLUETOOTH` — ровно тот примитив, который закрывает сопряжение «чужого»
через UI, не мешая работе уже сопряжённых (§3, факт 2).

### 4.2. Хранение — TEXT-колонка

**Решение:** `configurations.bluetooth_allowed_devices TEXT` — построчный список
`<метка>|<MAC>`, по образцу `restrictions`/`allowedClasses`.

```
Складской сканер|AA:BB:CC:DD:EE:FF
Принтер этикеток|11:22:33:44:55:66
```

Флаг режима: `configurations.bluetooth_enforce_allowlist BOOLEAN DEFAULT false`.

**Почему TEXT, а не таблица-коллекция:** минимальная миграция, отсутствие join/N+1,
совпадает с уже принятым приёмом для строковых списков в этом же файле конфигурации.

### 4.3. Семантика политики

- Политика применяется, только если: `bluetoothEnforceAllowlist == true` **и** устройство —
  Device Owner **и** `bluetooth != off`.
- **Пустой список + включённый режим = «сопряжать нельзя ничего»** (строгий режим, явное решение).
- Опция `removeUnapprovedDevices` (по умолчанию `false`) — best-effort попытка снять сопряжение
  с лишних устройств; публично недоступно → лог + запись в отчёт (без обещания результата).
- MAC — не секрет, но идентификатор периферии: в логи не выводить сверх необходимого
  (`04-security-mdm.md` §1.2).

---

## 5. Изменения по слоям (точные точки)

### 5.1. Backend

| # | Файл | Изменение |
|---|---|---|
| B1 | `resources/db/migration/V34__bluetooth_allowed_devices.sql` | **Новая миграция** (следующий свободный — **V34**, V33 занят `retention_settings`): `ALTER TABLE configurations ADD COLUMN bluetooth_allowed_devices TEXT;` + `ADD COLUMN bluetooth_enforce_allowlist BOOLEAN DEFAULT false;` Идемпотентно (`IF NOT EXISTS`) |
| B2 | `model/Configuration.java` | Новые поля + аксессоры (`@Column(name="bluetooth_allowed_devices")`, `@Column(name="bluetooth_enforce_allowlist")`) |
| B3 | `dto/ConfigurationRequest.java` | `bluetoothAllowedDevices` (`@Size(max=4096)`), `bluetoothEnforceAllowlist` (Boolean) |
| B4 | `dto/ConfigurationResponse.java` | Те же поля |
| B5 | `dto/hmdm/ServerConfig.java` | Те же поля (контракт устройства) |
| B6 | `service/ConfigurationService.java` | Нормализация/валидация списка в `updateConfigurationFromRequest` + `toResponse`: trim, отброс пустых строк, проверка формата MAC (`^[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}$`), дедупликация по MAC; битые строки → `log.warn` без вывода MAC |
| B7 | `mapper/ServerConfigMapper.java` | Имена совпадают → автоматический маппинг; **проверить**, что сборка не падает (`unmappedTargetPolicy = ERROR`) |
| B8 | `service/compliance/ComplianceEvaluator.java`, `service/ComplianceService.java` | **Фаза 2:** новый код `BLUETOOTH_UNEXPECTED_DEVICE` — если в отчёте устройства есть MAC вне allowlist и `bluetoothEnforceAllowlist == true` |
| B9 | `dto/hmdm/DeviceSecurityReport.java` (или новый отчёт) | **Фаза 2:** фактический список сопряжённых MAC от устройства |
| B10 | `.clinerules/03-api-contracts.md` §4.3, §4.9-бис | Обновить перечень полей конфигурации и коды compliance (реестр — источник истины) |

> **Contract Guard:** новых маршрутов нет → `backend/api/api-surface.txt` **не меняется**
> (правки только в полях DTO, форма маршрутов та же). Проверить `ApiSurfaceSnapshotTest`.

### 5.2. Frontend

| # | Файл | Изменение |
|---|---|---|
| F1 | `src/types/index.ts` | Поля в `Configuration` и `ConfigurationRequest` — дословно как Java DTO (строгие типы, без `any`) |
| F2 | `src/pages/ConfigurationForm.tsx` | В таб «Настройки MDM»: редактор allowlist (строки «метка + MAC», добавление/удаление, валидация `AA:BB:CC:DD:EE:FF`), тумблер `bluetoothEnforceAllowlist`, опция `removeUnapprovedDevices`; сериализация в строку при submit / парсинг при загрузке |
| F3 | — | **Обязательно** перед UI: `npx.cmd -y modern-web-guidance@latest search "editable list rows"` → `retrieve` (`06-frontend-modern-web.md` §2); в ответе — секция `### Modern Web Guidance` |

### 5.3. Android-клиент

| # | Файл | Изменение |
|---|---|---|
| A1 | `launcher/json/ServerConfig.java` | Поля `bluetoothAllowedDevices` (String), `bluetoothEnforceAllowlist` (Boolean), `removeUnapprovedDevices` (Boolean) + аксессоры |
| A2 | **Новый** `launcher/util/BluetoothPolicy.java` | **Чистые функции** (без Android-зависимостей): парсинг строки allowlist, нормализация/валидация MAC, вычисление «нужно сопрячь» / «лишние» (идемпотентный дифф) |
| A3 | **Новый** `launcher/helper/BluetoothPolicyManager.java` | Glue: под `@RequiresApi`/guard — `createBond()` для отсутствующих, `addUserRestriction(DISALLOW_CONFIG_BLUETOOTH)`/`clear…`, чтение `getBondedDevices()` для отчёта; работа через `BackgroundRunner`; логи через `RemoteLogger` |
| A4 | `launcher/helper/ConfigUpdater.java` | Вызов `BluetoothPolicyManager.applyAndReport()` из `updatePolicies()` рядом с `applySecurityPolicies()` |
| A5 | `service/StatusControlService.java` (опционально) | Тот же вызов в Direct Boot-контексте |
| A6 | **Новый тест** `app/src/test/java/kz/qurity/mdm/launcher/BluetoothPolicyTest.java` | Парсинг/нормализация/дифф/идемпотентность — по образцу `FileAccessPolicyTest` |
| A7 | `.clinerules/01-android-client.md` §1.4.1 п.4 | Проверить keep-правило: новые DTO в `launcher/json/**` уже под `-keep class kz.qurity.mdm.launcher.json.** { *; }` |

> **Манифест:** новые разрешения не требуются (`BLUETOOTH`, `BLUETOOTH_ADMIN`,
> `BLUETOOTH_CONNECT` уже объявлены). Проверить выдачу `BLUETOOTH_CONNECT` на API 31 при
> `targetSdk 30` — **Ф0** (при необходимости self-grant Device Owner'ом через
> `setPermissionGrantState`; в проекте уже есть `Utils.autoGrantRequestedPermissions`).

### 5.4. Memory Bank / документация

| # | Файл | Изменение |
|---|---|---|
| M1 | **Новый** `memory-bank/adr-006-bluetooth-allowlist.md` | ADR: контекст, платформенное ограничение («нет per-device whitelist»), двухслойное решение, отказ от `removeBond` |
| M2 | `memory-bank/activeContext.md` | Запись «что сделано» после реализации |
| M3 | `memory-bank/progress.md` | Статус фичи; техдолг «снятие сопряжения невозможно публичным API» |
| M4 | `memory-bank/competitive-analysis.md` §2 | Возможно отметить паритет по «Bluetooth allowlist» |
| M5 | `.clinerules/03-api-contracts.md` | См. B10 |

---

## 6. Этапы реализации

| Фаза | Содержание | Проверка (критерий готовности) |
|---|---|---|
| **Ф0** | **Спайк на устройстве:** подтвердить выдачу `BLUETOOTH_CONNECT` и доступ к `getBondedDevices()`/`createBond()` на API 31 при `targetSdk 30` | Прогон на `RF8N90KMN9J`, лог без ошибок прав |
| **Ф1** | Backend: миграция V34, сущность, DTO, сервис, маппер | `.\gradlew.bat test` (EXIT=0), старт приложения с Flyway (`ddl-auto: validate` не ругается) |
| **Ф2** | Frontend: типы + редактор allowlist | `npm run typecheck:all`, `npm run lint` — без ошибок |
| **Ф3** | Android: `BluetoothPolicy` (+тест), `BluetoothPolicyManager`, интеграция в `ConfigUpdater` | `.\gradlew.bat :app:testMasterReleaseUnitTest`, `:app:assembleMasterRelease`, `:app:lintMasterRelease` |
| **Ф4** | **Прогон на устройстве (обязателен):** включить allowlist → сопряжение разрешённого срабатывает → попытка сопрячь «чужое» через Настройки **заблокирована** → отчёт виден на сервере; **0 FATAL** | `RF8N90KMN9J` (единственная полная проверка, парка нет) |
| **Ф5** | **Фаза 2 (compliance):** отчёт сопряжённых MAC + код `BLUETOOTH_UNEXPECTED_DEVICE` + отображение в панели | Тест `ComplianceEvaluatorTest`, прогон на устройстве |
| **Ф6** | Документация: ADR-006, контракты, Memory Bank | Сверка `progress.md`/`activeContext.md` |

---

## 7. Риски и честные ограничения

1. **Разорвать сопряжение нельзя** публичным API (§3, факт 5) — «лишние» уже спаренные
   устройства останутся сопряжёнными. На **чистом** развёртывании их нет, поэтому слой 2 их
   и не пускает. Полное удаление — только root/привилегии (отдельная фаза, решение владельца).
2. **Обход сторонним приложением:** `DISALLOW_CONFIG_BLUETOOTH` закрывает Настройки, но не
   запрещает сторонним APK инициировать сопряжение. Полное закрытие требует контроля установки
   приложений (частично есть через `restrictions`).
3. **`BLUETOOTH_CONNECT` / манифест** — на стыке `targetSdk 30` и Android 12 (Ф0). Запасной
   путь — self-grant Device Owner'ом.
4. **MAC как идентификатор** — не секрет, но лёгкие ПДн периферии; в логи не выводить без нужды.
5. **Схема БД** — только новой миграцией; поле опциональное (обратная совместимость `/rest/**`).
6. **Совместимость клиента:** старые клиенты проигнорируют новые поля
   (`@JsonIgnoreProperties(ignoreUnknown = true)` в `ServerConfig`), ломать не должно.

---

## 8. Чек-листы перед завершением (по `.clinerules`)

- [ ] Backend: слои не нарушены, наружу только DTO, валидация на DTO/сервисе, миграция V34 (§7 `02-server-backend.md`)
- [ ] Frontend: нет `any`, Props через `interface`, типы = Java DTO слово в слово, прогон `modern-web-guidance` (§4/§7 `06-frontend-modern-web.md`)
- [ ] Android: сборка/тесты/lint; применение user restriction **идемпотентно**, системные
      настройки меняются объединением, а не перезаписью (§2.13 `01-android-client.md`)
- [ ] Android: минификация release не сломана, новые DTO под keep-правилом (§1.4 `01-android-client.md`)
- [ ] Безопасность: секретов нет, MAC не логируется чрезмерно, опасных операций не добавлено (§8 `04-security-mdm.md`)
- [ ] Прогон на `RF8N90KMN9J` (обязателен), обновлены `activeContext.md`/`progress.md`

---

## 9. Итог согласования (2026-11-24)

Владелец подтвердил: **двухслойный подход**, **TEXT-колонка**, **фаза 2 (compliance)**.
Реализация **отложена** — к плану возвращаемся позже (владелец сообщил о наличии второго плана).
