# System Patterns — Архитектура QMDM

> Описывает структуру системы, взаимодействие Android-клиента и сервера,
> ключевые технические решения и паттерны. Читается после `productContext.md`.

## 1. Общая топология

```
┌──────────────────────────┐        HTTPS (REST, JSON)        ┌─────────────────────────────────┐
│  Android-клиент          │ ───────────────────────────────► │  nginx (frontend:80/443)        │
│  kz.qurity.mdm.launcher  │ ◄─────────────────────────────── │  /rest/** · /api/** · /files/** │
│  (Device Owner)          │                                  └─────────────┬───────────────────┘
└────────────┬─────────────┘                                                │ proxy_pass
             │ MQTT (tcp :1883)                                             ▼
             │                                       ┌──────────────────────────────────┐
             └─────────────────────────────────────► │  backend (Spring Boot :8080)     │
                                                     │  REST API · JWT · бизнес-логика  │
        ┌──────────────────────────┐                 └───┬──────────┬──────────┬────────┘
        │  Web-панель (React SPA)  │ ◄─── REST /api ─────│          │          │
        │  браузер администратора  │                     │          │          │
        └──────────────────────────┘                     ▼          ▼          ▼
                                                  PostgreSQL    Redis     RabbitMQ
```

### Компоненты и порты

| Компонент | Технология | Порт | Роль |
|---|---|---|---|
| `qmdm-frontend` | nginx + React SPA | 3000 (HTTP), 443 (HTTPS) | Отдаёт панель, проксирует `/rest/`, `/api/`, `/files/` в backend |
| `qmdm-backend` | Spring Boot 3 / Java 21 | 8080 | REST API, бизнес-логика, MQTT-публикация, Flyway |
| `qmdm-postgres` | PostgreSQL 16 | 5432 | Основное хранилище |
| `qmdm-redis` | Redis 7 | 6379 | Кэш |
| `qmdm-rabbitmq` | RabbitMQ 3.12 | 5672 / 15672 | Асинхронные потоки (`device.commands`, `device.events`) |
| `qmdm-mosquitto` | Eclipse Mosquitto 2 | 1883 / 9001 | MQTT-брокер: push-команды и keepalive |

## 2. Два независимых API-контура

Это **ключевой архитектурный паттерн**: сервер обслуживает два разных типа клиентов
разными наборами эндпоинтов.

### 2.1. `/rest/**` — контур Android-устройства (HMDM-совместимый)

Реализация: `controller/hmdm/HmdmPublicApiController.java` (`@RequestMapping("/rest")`).
Контракты: `dto/hmdm/*`. **Доступ: публичный** (`permitAll()` в `SecurityConfig`),
защита — не JWT, а HMAC-подпись и валидация на уровне сервиса.

| Метод | Эндпоинт | Назначение |
|---|---|---|
| POST | `/rest/public/sync/configuration/{number}` | Enrollment: создание/получение конфигурации |
| GET | `/rest/public/sync/configuration/{number}` | Получение конфигурации (polling) |
| POST | `/rest/public/sync/info` | Отправка device info |
| GET | `/rest/notifications/device/{number}` | Short-polling push-сообщений |
| GET | `/rest/plugins/devicelog/log/rules/{number}` | Правила логирования для устройства |
| POST | `/rest/plugins/devicelog/log/list/{number}` | Приём логов с устройства |
| PUT | `/rest/plugins/deviceinfo/deviceinfo/public/{number}` | Приём detailed info |
| PUT | `/rest/plugins/devicelocations/public/update/{number}` | Приём геолокации (**✅ с 2026-11-14 сохраняется в `device_locations`**) |
| POST | `/rest/plugins/devicereset/public/{number}` | Подтверждение factory reset |
| POST | `/rest/plugins/devicereset/public/reboot/{number}` | Подтверждение перезагрузки |
| POST | `/rest/plugins/devicereset/public/password/{number}` | Подтверждение сброса пароля |

`{number}` — это device ID (IMEI, серийник или заданное пользователем значение).

### 2.2. `/api/**` — контур веб-панели (JWT + роли)

Реализация: `controller/*Controller.java` — `DeviceController`, `ConfigurationController`,
`ApplicationController`, `ApplicationVersionController`, `GroupController`, `DeviceLogController`,
`AdminPushController`, `StatsController`, `AuthController`, `FileUploadController`, `DeviceQrController`.

- Аутентификация: `POST /api/auth/login` → JWT (`JwtService`), далее `Authorization: Bearer <token>`.
- Авторизация: роли `ADMIN` / `OPERATOR` / `VIEWER` + authority-проверки вида
  `@PreAuthorize("hasAuthority('device:read')")`.
- Все мутирующие операции — под ролью (см. `security/SecurityConfig`).

**Сессия панели: access + refresh (2026-11-25).** Access-токен — короткоживущий JWT
(`qmdm.security.jwt.expiration`, 15 мин). Refresh-токен — опаковый секрет
(`RefreshTokenService`, таблица `refresh_tokens`, миграция **V35**): в БД только SHA-256,
сравнение constant-time, **ротация** при каждом продлении; повторное предъявление отозванного
токена — инцидент (отзыв всей цепочки пользователя + аудит `AUTH_TOKEN_REUSE`).
Эндпоинты: `POST /api/auth/refresh`, `POST /api/auth/logout`.

**Почему так:** JWT не отзывается, поэтому access короткий, а продление — прозрачное
(`frontend/src/api/client.ts`: 401 → refresh → повтор запроса; `api/tokens.ts` — single-flight,
чтобы параллельные 401 не запускали несколько ротаций). Если продлить не удалось — панель
показывает уведомление и уводит на `/login` (`AuthContext.sessionExpired`). **`403` (нет прав)
сессию не завершает** — оно отличается от `401`.

**Единый формат ошибок доступа:** `JsonAuthenticationEntryPoint` (401, «сессия истекла /
недействительна», `WWW-Authenticate: Bearer`) и `JsonAccessDeniedHandler` (403). До исправления
анонимный запрос давал `403`, а просроченный токен — `500` (исключение из
`JwtAuthenticationFilter` уходило в `/error`), поэтому панель «тихо» переставала работать.

**Правило:** новый функционал для устройств — в `/rest/**` с hmdm-DTO; для панели — в `/api/**` с JWT.

## 3. Синхронизация конфигурации: polling + push

Паттерн гибридный — устройство не должно зависеть от push-канала.

1. **Initial enrollment** — при первом запуске клиент делает `POST /rest/public/sync/configuration/{number}`,
   передавая `DeviceCreateOptions` (customer, configuration, group, ...). Сервер создаёт/находит устройство
   и возвращает `ServerConfigResponse` (`ServerResponse` + `ServerConfig data`).

2. **Polling** — `PushNotificationWorker` (периодическая задача WorkManager, тег `WORK_TAG_PERIODIC`)
   периодически дергает `GET /rest/notifications/device/{number}` — это «short polling» очереди команд.
   Ответ: `PushResponse { status, data: [PushMessage] }`.

3. **Push (MQTT)** — `MqttPublisher` (backend) и `PushNotificationMqttWrapper` (Android) передают
   уведомление «перечитай конфигурацию / есть команда». Параметр `pushOptions` конфигурации задаёт
   режим: `mqttWorker` (WorkManager) или `mqttAlarm` (AlarmManager), с настраиваемым `keepaliveTime`.

4. **Force update** — `ConfigUpdater.forceConfigUpdate(context)` инициирует немедленную загрузку конфигурации.

**Важно:** MQTT — это только «звоночек». Сами данные всегда забираются по HTTPS.
Это делает систему устойчивой к недоставленным MQTT-сообщениям.

## 4. Клиентский контур: структура Android-приложения

```
ui/MainActivity.java            — лаунчер: экран приложений, киоск-логика, приём команд
ui/InitialSetupActivity.java    — первичная настройка (ввод ID, выбор MDM)
ui/MdmChoiceSetupActivity.java  — выбор источника MDM
ui/AdminActivity.java           — админ-режим (вход по паролю, настройки)
helper/ConfigUpdater.java       — ядро применения конфигурации (приложения, файлы, политики, миграция сервера)
helper/SettingsHelper.java      — персистентные настройки (SharedPreferences) + текущий ServerConfig
helper/MigrationHelper.java     — переключение на новый сервер (newServerUrl)
server/ServerService.java       — Retrofit-интерфейс (все REST-вызовы клиента)
server/ServerServiceKeeper.java — фабрика Retrofit (primary + secondary сервер, таймауты, TRUST_ANY_CERTIFICATE)
server/UnsafeOkHttpClient.java  — клиент, доверяющий любому сертификату (только TRUST_ANY_CERTIFICATE)
task/*Task.java                 — обёртки над синхронными вызовами Retrofit (наследуют util.BackgroundRunner)
util/BackgroundRunner.java      — замена AsyncTask: single-thread executor + callback в главном потоке
worker/*Worker.java             — фоновые задачи WorkManager (fire-and-forget, очередь → отправка)
db/*Table.java                  — прямое SQLite (DatabaseHelper), без ORM
pro/                            — функции Pro: DetailedInfoWorker, LocationSender, foreground-app контроль
util/RemoteLogger.java          — удалённое логирование (запись в SQLite + планирование выгрузки)
```

### Фоновые задачи (WorkManager) — fire-and-forget

| Worker | Тег | Период | Назначение |
|---|---|---|---|
| `RemoteLogWorker` | `WORK_TAG_REMOTE_LOG` | 1 мин (ретрай 15 мин) | Выгрузка логов пачками по 10 (`MAX_UPLOADED_MESSAGES`) |
| `PushNotificationWorker` | `WORK_TAG_PERIODIC` | 1 мин | Short-polling команд |
| `SendDeviceInfoWorker` | `WORK_TAG_DEVICEINFO` / `..._ONCE` | 15 мин / разово | Отправка device info |
| `ScheduledAppUpdateWorker` | `WORK_TAG_SCHEDULED_UPDATES` | — | Плановое обновление приложений |
| `DetailedInfoWorker` (pro) | `WORK_TAG_INFO_PERIODIC` | 15 мин | Сбор и выгрузка detailed info |
| `LocationSenderWorker` | `WORK_TAG_LOCATION_UPLOAD` | разово (по событию) | Выгрузка очереди геолокации |

### `util/BackgroundRunner` — замена `AsyncTask` (Sprint 6)

`AsyncTask` полностью выведен из клиента. Для задач, которые **нельзя** отдать в `WorkManager`
(нужен результат «сейчас же» и продолжение в UI-потоке, либо работа в Direct Boot до разблокировки),
используется `util/BackgroundRunner`:

| Метод | Аналог `AsyncTask` | Назначение |
|---|---|---|
| `execute(Params...)` | `AsyncTask.execute(...)` | `doInBackground` в фоне → `onPostExecute` в главном потоке |
| `run(Runnable)` | `AsyncTask.execute(Runnable)` | fire-and-forget задача в фоне (без callback) |

- **Один поток** (`Executors.newSingleThreadExecutor`) — воспроизводит serial-семантику `AsyncTask` API 11+.
- `onPostExecute` — через `Handler(Looper.getMainLooper())` (UI-поток).
- **Работает в Direct Boot (locked):** `ExecutorService`/`Handler` не требуют CE, в отличие от `WorkManager`.

> **Правило выбора:** отложенная/гарантированная фоновая работа (очереди, heartbeat) → `WorkManager`;
> «запрос → немедленное UI-продолжение», анонимный фон и Direct Boot-команды → `BackgroundRunner`.

## 5. Хранение данных

### 5.1. Сервер: PostgreSQL + Flyway

Миграции: `backend/src/main/resources/db/migration/V1..V28`. Нумерация строго последовательная;
следующий свободный номер — **V29**.

Ключевые сущности (`model/`):

| Сущность | Таблица | Смысл |
|---|---|---|
| `Device` | `devices` | deviceId, configurationId, groupId, status, lastSeen, `info` (JSONB) |
| `Configuration` | `configurations` | Профиль: приложения, файлы, действия, политики киоска, правила логирования |
| `Application` / `ApplicationVersion` | `applications` / `application_versions` | Каталог APK и версии |
| `Command` | `commands` | Команды устройству со статусами PENDING → SENT → ... |
| `Group` | `groups` | Группы устройств |
| `DeviceLogEntry` | `device_log` | Логи, присланные устройствами |
| `LoggingRule` | `logging_rules` | Правила (packageId, logLevel, filter) для конфигурации |
| `DeviceDetailedInfo` | `device_detailed_info` | Периодические снимки состояния |
| `PushHistory` | `push_history` | История push-сообщений |
| `User` / `Role` / `Permission` | `users` / `roles` / `permissions` | RBAC |

JPA-настройки: `ddl-auto: validate` — **схему меняет только Flyway**, Hibernate лишь проверяет соответствие.
`open-in-view: false` — lazy-загрузка вне транзакции запрещена (осознанное решение).

### 5.2. Клиент: SQLite без ORM
`db/DatabaseHelper.java` (`DATABASE_VERSION = 7`, имя `qurity.mdm.launcher.sqlite`) и классы-таблицы
с ручным SQL:

| Таблица | Класс | Назначение |
|---|---|---|
| `logs` | `LogTable` | Очередь логов на отправку (`ts`, `level`, `packageId`, `message`) |
| `log_rules` | `LogConfigTable` | Правила логирования с сервера (`packageId`, `level`, `filter`) |
| `info_history` | `InfoHistoryTable` | Очередь detailed info |
| `remote_files` | `RemoteFileTable` | Установленные файлы и их контрольные суммы |
| `locations` | `LocationTable` | Очередь координат |

**Декларативная схема (v7, техдолг № 10):** все `CREATE TABLE` — идемпотентные
(`CREATE TABLE IF NOT EXISTS`), а `DatabaseHelper` применяет **единый** метод `applySchema(db)`
из **обоих** `onCreate` и `onUpgrade` (один источник истины — устраняет дрейф
`onCreate`↔`onUpgrade`). Колонки, которые могли появиться позже, добавляются идемпотентной
проверкой `ensureColumn(...)` через `PRAGMA table_info` (замена ломавшейся ветке `ALTER TABLE`,
которая давала `duplicate column`). Привязка значений в `execSQL` — типизированная
(`Object[]`, а не `String[]`), чтобы числа писались как `INTEGER`/`REAL` (техдолг № 11);
`rawQuery` оставлен на `String[]` (ограничение API), в `LogConfigTable` — пояснительный комментарий.

**Правило:** при добавлении таблицы/колонки — поднять `DATABASE_VERSION`, добавить
`CREATE TABLE IF NOT EXISTS` в `applySchema` (для колонок — идемпотентный `ensureColumn`).

### 5.3. Direct Boot: Device-Protected Storage (DE)

Устройство-киоск может иметь FBE-шифрование и экранный пароль: до разблокировки доступно только
**DE-хранилище**, обычное (CE) — нет. Клиент реализует Direct Boot **Уровня 3**:

| Что | Где | Когда |
|---|---|---|
| Настройки MDM (`SettingsHelper`) | **DE** | всегда |
| Локальная БД-очередь (`DatabaseHelper`) | **DE** | всегда |
| MQTT-персистентность (`MqttConnection`) | **DE** (`StorageHelper.persistenceDir`) | всегда |
| `MqttService`, `StatusControlService` | `directBootAware=true` | с `LOCKED_BOOT_COMPLETED`; запуск — из `MainActivity` (видимая Activity), т.к. `startForegroundService` из Receiver блокируется ОС |
| Push-команда `reboot` / `permissiveMode` | выполняется | в locked-режиме (CE не требуется) |
| Остальные push-команды (файлы, APK, конфигурация, запуск приложений) | откладываются | до `USER_UNLOCKED` |
| WorkManager, внешнее хранилище, Glide, обои, установка APK | CE | после `USER_UNLOCKED` |

**Ключевые элементы:**

- `util/StorageHelper.java` — `storageContext()` (DE на API 24+), `isUserUnlocked()`,
  идемпотентная `migrateToDeviceProtectedStorage()` (CE→DE, флаг `de_migrated` в DE).
- `receiver/BootReceiver` — `LOCKED_BOOT_COMPLETED`: в locked-режиме только маркер в DE, без CE.
- `receiver/UserUnlockedReceiver` — `USER_UNLOCKED`/`BOOT_COMPLETED`: миграция + полный старт сервисов + kiosk→HOME.
- `MainActivity` — `directBootAware`; в locked-режиме показывает «Загрузка…» и делает `recreate()` по `USER_UNLOCKED`.
- `App` — `Configuration.Provider`; `WorkManagerInitializer` удалён из манифеста (on-demand инициализация,
  чтобы WorkManager не трогал CE до разблокировки).

**Правило:** любой direct-boot-aware компонент обязан начинать с `StorageHelper.isUserUnlocked(context)`
перед обращением к CE (prefs/БД/внешнее хранилище/Glide).

## 6. Прочие паттерны и решения

### 6.1. Двухсерверность (primary / secondary)

`ServerServiceKeeper` создаёт два Retrofit-инстанса: основной (`getBaseUrl()`) и вторичный
(`getSecondaryBaseUrl()`). Каждый сетевой вызов сначала идёт на primary, при ошибке — на secondary
(см. `RemoteLogWorker.upload`, `GetRemoteLogConfigTask`, `DetailedInfoWorker`). Это отказоустойчивость
при недоступности основного адреса.

### 6.2. Подпись запросов (HMAC) и подпись ответа сервера

- Заголовки клиента: `X-Signature`, `X-Timestamp` → валидируются `HmacSignatureFilter` → `HmacSignatureValidator`.
- Алгоритм: HMAC (**сейчас `HmacSHA1`** — кандидат на `HmacSHA256`),
  строка подписи = `method\nuri\ntimestamp\n[body]`, кодирование Base64.
- Anti-replay: запрос старше 60 с (`MAX_REQUEST_AGE_MS`) отклоняется (HTTP 401).
- Ответ сервера: заголовок `X-Response-Signature`, проверяется клиентом при `BuildConfig.CHECK_SIGNATURE = true`.
- **Режим на проде (2026-11-13):** `require-signature: true` — запросы без валидной подписи к `/rest/**` **отклоняются (401)**. Подпись клиента (`BuildConfig.SEND_SIGNATURE=true`) включена и подтверждена на устройстве (`Signature validated successfully`).

### 6.3. Enrollment и QR-provisioning

- `DeviceQrController` формирует QR для Android Enterprise provisioning.
- `dto/hmdm/DeviceEnrollOptions` — параметры из QR (`customer`, `config`, `group`, `openWifi`, `workProfile`, ...).
- `ApkSignatureService` (apksig) считает SHA-256 подпись APK → `applications.signature_checksum`
  → попадает в QR как `PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM` (защита от подмены APK).

**Контракт ключей QR (обязателен к соблюдению, найдено 2026-11-23).** Сервер и клиент должны
использовать **одни и те же** имена ключей в `PROVISIONING_ADMIN_EXTRAS_BUNDLE`:

| Сервер кладёт (`DeviceQrController`) | Клиент читает (`AdminReceiver.updateSettings`, `Const.QR_*_ATTR`) |
|---|---|
| `kz.qurity.mdm.DEVICE_ID` | `kz.qurity.mdm.DEVICE_ID` — ID устройства из QR (без ручного ввода) |
| `kz.qurity.mdm.BASE_URL` | `kz.qurity.mdm.BASE_URL` — адрес сервера |
| `kz.qurity.mdm.SECONDARY_BASE_URL` | `kz.qurity.mdm.SECONDARY_BASE_URL` |
| `kz.qurity.mdm.SERVER_PROJECT` | `kz.qurity.mdm.SERVER_PROJECT` (**пустая строка** — backend слушает `/rest/**` без префикса) |
| `mdmServerUrl` | (обратная совместимость; клиент это имя **не** читает) |

> **Дефект №41 (найден на развёртывании Redmi Go, 2026-11-23).** Сервер клал в bundle **только**
> `mdmServerUrl`, а клиент читает `kz.qurity.mdm.*` → адрес сервера и ID устройства из QR
> **терялись**. Плюс QR вообще не нёс `DEVICE_ID`, поэтому `DEVICE_ID_CHOICE="user"` показывал
> ручной диалог. Разбор — `activeContext.md` §0.0.86.

**Три обязательных условия успешного QR-развёртывания (иначе «выдаёт ошибку»):**

1. **Устройство должно существовать в БД.** Enrollment (`DeviceService.getHmdmConfigForDevice`)
   строго ищет по `devices.device_id` **или** по IMEI (`findByImeiOrDeviceId`: `device_id` |
   `properties->>'imei'` | `info->>'imei'`). Не найдено → **403** «Устройство не найдено в базе».
   **IMEI, заданный в КОНФИГУРАЦИИ, при enrollment не используется** — он нужен в самом устройстве.
2. **ID устройства в QR** должен совпадать с `devices.device_id` (иначе клиент ищет по другому номеру).
   Теперь сервер кладёт его в `kz.qurity.mdm.DEVICE_ID` — ручной ввод на устройстве не требуется.
3. **APK DPC (лаунчер) должен существовать в БД** с package name, равным `mainApp` конфигурации
   (`kz.qurity.mdm.launcher`), и иметь `apk_url` + `signature_checksum`. Если APK не найден —
   `GET /qr-payload` теперь отдаёт **409** (раньше молча отдавал QR без ссылки на приложение,
   и провижининг падал без внятной причины).

**Четвёртое условие — ФОРМАТ `PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME` (дефект №42, найдено
2026-11-24 на заводском сбросе рабочего телефона).**

> **Симптом:** сканер QR на «чистом» устройстве пишет общее **«Не удалось настроить устройство»**
> (Setup Wizard: «Couldn't set up your device»), **до** обращения к серверу: в логах backend
> запроса `/rest/public/sync/configuration/**` нет вовсе.

**Причина (доказана по AOSP, а не предположена).** Значение
`EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME` мастер настройки разбирает через
`StoreUtils.stringToComponentName` (AOSP `ManagedProvisioning/common/StoreUtils.java`):

```java
public static ComponentName stringToComponentName(String str) {
    int sep = str.indexOf('/');
    if (sep < 0 || (sep+1) >= str.length()) {
        return null;                       // ← без '/' → null
    }
    ...
```

Далее `ProvisioningParams.validateFields()`:

```java
checkArgument(deviceAdminPackageName != null || deviceAdminComponentName != null);
```

Мы отдавали **только** `COMPONENT_NAME` со значением `kz.qurity.mdm.launcher.AdminReceiver`
(**без слэша**) и не отдавали `PACKAGE_NAME`. Компонент парсился в `null`, второе поле тоже
пусто → `IllegalArgumentException` → мастер настройки показывает общую ошибку.

**Формат обязателен — flattened (`package/class`).** Так же в официальном примере Google
(`googlesamples/android-testdpc`, QR provisioning):

```json
"android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME":
    "com.afwsamples.testdpc/com.afwsamples.testdpc.DeviceAdminReceiver"
```

**Исправление (`DeviceQrController`, 2026-11-24):**
1. `resolveComponentName` **всегда** возвращает плоскую форму
   (`<pkg>/<pkg>.AdminReceiver`), а не «голое» имя класса;
2. `flattenComponent(...)` принимает оба варианта настройки администратора
   (`pkg.Class` и `pkg/pkg.Class`) и разворачивает относительный вид (`pkg/.Class`);
3. payload дополнительно несёт `PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME` — страховка на случай,
   если компонент почему-то не разберётся (AOSP предпочитает компонент, если заданы оба:
   `inferDeviceAdminComponentName` → `if (deviceAdminComponentName != null) return ...`);
4. тесты `DeviceQrControllerTest` дополнены (**9**): плоская форма, страховочный `PACKAGE_NAME`,
   нормализация «голого»/относительного вида.

**Что НЕ является причиной (проверено на проде, чтобы не чинить лишнее):**

| Проверялось | Результат |
|---|---|
| `signature_checksum` в QR vs подпись APK | ✅ совпадает (`yKLpvM9ZfC-…`, SHA-256 по нормализованному PEM/DER сертификата) |
| Padding в checksum (43 симв. без `=`) | ✅ не нужен: Android `Base64.decode(str, URL_SAFE)` — «padding … considered optional» |
| APK по URL | ✅ 200, `application/vnd.android.package-archive`, 8.8 МБ, v5.25, `kz.qurity.mdm.launcher` |
| TLS-цепочка `qmdm.qrity.kz` | ✅ валидна (Sectigo DV, `Verify return code: 0`) |
| `AdminReceiver` в APK | ✅ `kz.qurity.mdm.launcher.AdminReceiver`, `BIND_DEVICE_ADMIN`, `DEVICE_ADMIN_ENABLED` |
| Устройство в БД | ✅ `test4` (PENDING) — enrollment нашёл бы запись |

> **Урок:** отказ QR **до** первого сетевого запроса — всегда синтаксис payload, а не сервер.
> Начинать разбор с формата `PROVISIONING_*`-полей (особенно flattened-компонента), а не
> с логов backend (их при таком отказе просто нет).


> **Дефолт `PROVISIONING_DPC_PACKAGE`** приведён к реальному `kz.qurity.mdm.launcher`
> (`application.yml` + `docker-compose.yml`). Прежний `com.hmdm.launcher` не совпадал ни с
> `applicationId`, ни с записью в `applications` → `apkUrl=NULL` → провал QR.

> **Компонент admin-receiver** (`configurations.event_receiving_component`) принимается, только
> если его пакет совпадает с пакетом DPC. Устаревшее значение от прежней сборки
> (`com.hmdm.launcher.AdminReceiver`) игнорируется — иначе Android связал бы провижининг с
> несуществующим ресивером.

### 6.4. Логика удалённого логирования (важно!)

1. Клиент при загрузке конфигурации делает `GET /rest/plugins/devicelog/log/rules/{number}`.
2. Полученные правила кладутся в локальную таблицу `log_rules` (полная замена, `LogConfigTable.replaceAll`).
3. `RemoteLogger.log(...)` → `RemoteLogger.postLog(...)` проверяет `LogConfigTable.match(db, item)` —
   попадает ли запись под правило.
4. Только совпавшие записи пишутся в `logs` и планируется `RemoteLogWorker.scheduleUpload(...)`.
5. Worker выгребает пачки по 10 и отправляет `POST /rest/plugins/devicelog/log/list/{number}`,
   затем удаляет отправленное (`LogTable.delete`).

**Следствие (частый gotcha):** если для конфигурации не задано ни одного активного правила —
устройство **не отправит ни одной записи лога**. Правило задаётся в UI:
`Конфигурации → <конфигурация> → вкладка «Логирование»`.

Дополнительные нюансы текущей реализации:

- В правиле `packageId` должен **точно** совпадать с пакетом, пишущим лог (`kz.qurity.mdm.launcher`).
  Вариант «Все приложения» (packageId = `null`) в текущем SQL клиента НЕ матчится, так как
  условие имеет вид `WHERE packageId = ?`.
- Семантика уровня обратная «интуитивной»: `Const.LOG_ERROR=1, WARN=2, INFO=3, DEBUG=4, VERBOSE=5`,
  а SQL использует `level >= <logLevel записи>`. Значит `level` правила читается как
  «отправлять вплоть до такой подробности»:
  правило `3 (INFO)` пропустит ERROR/WARN/INFO, но не DEBUG/VERBOSE; для полного потока ставьте `5`.

### 6.7. Загрузка изображений (Glide)

Загрузка любых сетевых изображений (обои, иконки приложений) выполняется через **Glide 4.16.0**
(ранее — Picasso 2.71828). Миграция завершена.

- **`helper/QmdmGlideModule.java`** (`@GlideModule`, extends `AppGlideModule`) — единая точка
  конфигурации:
  - регистрирует OkHttp-клиент через `OkHttpUrlLoader.Factory` (аналог `Picasso.OkHttp3Downloader`);
  - добавляет подпись `X-Request-Signature` для запросов к `/files/**`
    (`InstallUtils.getRequestSignature`);
  - поддерживает `BuildConfig.TRUST_ANY_CERTIFICATE` (`UnsafeOkHttpClient`);
  - настраивает дисковый кэш `image_cache` (50 МБ) через `DiskLruCacheFactory`.
- **`util/ImageLoader.java`** — обёртка для случаев, когда нужен именно `Bitmap`
  (установка обоев через `WallpaperManager.setBitmap`): `submit()`, `submitFromCache()`, `clear()`.
  Все методы блокирующие — вызывать из фонового потока.
- **`App.java`** больше не настраивает singleton загрузчика (Glide подключает модуль сам).
- Использование: `MainActivity` (обои — home/lock, кэш local file → disk → network),
  `BaseAppListAdapter` (иконки приложений, `DiskCacheStrategy.ALL`).
- **Picasso полностью исключён** из `app/build.gradle`; `okhttp3-integration` подключается
  с `exclude group: 'com.squareup.okhttp3', module: 'okhttp'`, чтобы не понизить okhttp 4.12.0
  до версии 3.10.0 (зависимость Glide-интеграции).

### 6.8. Паттерны backend-кода

- **Controller → Service → Repository** — бизнес-логика не живёт в контроллерах.
- **DTO везде**: JPA-сущности не отдаются наружу (`dto/` для панели, `dto/hmdm/` для клиента).
- **Маппинг Entity → DTO — MapStruct** (`com.qmdm.mapper/`, `componentModel="default"` + статический `INSTANCE`).
  В `@Mapper` объявлен интерфейс, реализацию (`*MapperImpl`) генерирует процессор на этапе компиляции;
  имена полей сверяются сборкой. **Все новые мапперы используют `unmappedTargetPolicy = ERROR`**:
  новое поле DTO без пары в сущности ломает сборку (защита от тихого выпадения поля из API).
  Ручные фабрики `DTO.fromEntity(...)` делегируют в мапперы (обратная совместимость call-sites).
  Связка с Lombok — через `lombok-mapstruct-binding`.
  Вспомогательные нормализации (`Boolean null → false`, дефолты, конвертация дат) собраны в
  утилите `MapperSupport` и вызываются через `@Mapping(expression = "java(...)")`.
  **Сложный вложенный маппинг больше НЕ ручной:** `ConfigurationService.toResponse` делегирует в
  `ConfigurationMapper` + 5 дочерних мапперов, `DeviceService.getHmdmConfigForDevice` — в
  `ServerConfigMapper` + `ApplicationSettingMapper`/`RemoteFileMapper`/`ActionMapper`
  (всего 17 мапперов). Ручным в сервисах остаётся только то, что требует данных вне сущности:
  выбор версии APK по архитектуре, `lock`/`lockMessage` (приоритет текста устройства), загрузка
  коллекций из репозиториев.
- **`@Transactional`** на сервисах; чтение — `@Transactional(readOnly = true)`.
- **Спецификации JPA** (`Specification<Device>`) для динамических фильтров —
  `DeviceController`, `DeviceLogService.buildSpec`.
- **Глобальная обработка ошибок** — `exception/GlobalExceptionHandler` + локальные `@ExceptionHandler`
  (пример: `HmdmPublicApiController.handleEnrollmentError` возвращает `{status: "ERROR", message: ...}`).
- **Плановые задачи** — `job/DetailedInfoRetentionJob` (ретеншен detailed info).
- **Аудит изменяющих операций — обязателен.** Любой POST/PUT/PATCH/DELETE контура панели,
  меняющий состояние парка, вызывает `AuditService.record(ACTION_*, ENTITY_*, entityId, details)`:
  CRUD устройств/конфигураций/групп/приложений, **версии приложений** (`APPLICATION_VERSION`),
  **загрузка/удаление файлов** (`UPLOAD|DELETE`/`FILE`), **очистка логов** (`DELETE`/`DEVICE_LOG`),
  **выгрузка отчётов** (`EXPORT`/`REPORT`), команды, push, пользователи, настройки.
  Запись идёт в `REQUIRES_NEW` + `try/catch` — **сбой аудита не роняет бизнес-операцию**
  (только `log.warn`). `entity_id` ≤ 160 символов → в него только короткие ключи (имя файла,
  вид отчёта, ID версии), объёмные данные — в `details` (jsonb). **Секреты не пишутся никогда**
  (`04-security-mdm.md` §7). Полный реестр — `.clinerules/03-api-contracts.md` §4.4a.
- **Лимиты выборки: два разных предела.** Постраничный UI — кламп `size ≤ 500`
  (`search(...)`); выгрузка/экспорт вне UI — отдельный жёсткий предел
  (`ReportService.MAX_ROWS = 10000`, `AuditService.export(limit)`,
  `DeviceLogService.MAX_EXPORT_ROWS = 20000` в `exportForReport`). Смешивать их нельзя:
  передача `size = MAX_ROWS` в постраничный метод молча обрезает отчёт до 500 строк
  (реальный баг, исправлен 2026-11-16).
- **Конфигурация** — внешние параметры через переменные окружения (`application.yml` использует `${ENV:default}`).

### 6.6. Паттерны frontend-кода

- **TanStack Query** для серверного состояния: кастомные хуки в `api/*.ts` (`useDevices`, `useConfigurations`, `useDeviceLogs`, ...).
- **Единый axios-клиент** `api/client.ts`: интерцептор добавляет `Authorization: Bearer <token>` из `localStorage`.
- **AuthContext** (`contexts/AuthContext.tsx`) хранит состояние аутентификации, роутинг защищён по токену.
- Компоненты — функциональные; props типизируются `interface`; тип `any` запрещён.
- **Живое обновление — SSE, а не поллинг:** `api/events.ts` (`useServerEvents`) подключается к
  `GET /api/events/stream` и по событию вызывает `queryClient.invalidateQueries({ queryKey })`.
  `refetchInterval` в хуках — только страховка (5 мин, `refetchIntervalInBackground: false`).
  Правило для новых страниц: **не добавлять поллинг** для данных, по которым есть событие;
  если события нет — либо добавить тип в `DomainEvent`/`DomainEventPublisher`, либо оставить fallback.

### 6.10. Удалённая поддержка: «запрос командой → результат артефактом» (B3)

Снимок экрана и выгрузка файлов — единственный сценарий, где **ответ идёт не тем же
каналом**, что запрос. Это вынужденная асимметрия, и её важно понимать при доработках.

```
ПАНЕЛЬ                                  СЕРВЕР                                  УСТРОЙСТВО
POST /api/devices/{id}/commands
  { type: REQUEST_SCREENSHOT }  ──►  RemoteSupportService.prepareRequest
                                        ├─ guard: apiLevel ≥ 30        → 409
                                        ├─ guard: disableScreenshots   → 403
                                        ├─ guard: не VIEWER            → 403
                                        ├─ guard: путь в белом списке  → 400
                                        ├─ запись DeviceArtifact PENDING
                                        │    createdBy = логин
                                        └─ parameters = {artifactId, path?}
                                     DeviceService.sendCommand
                                        └─ push: {messageType, payload:{artifactId,path}}
                                                                    ──────────►  MQTT или
                                                    GET /rest/notifications/device/{n}  polling
                                                                                 │
                                                                                 ▼
                                                                        takeScreenshot / чтение файла
                                                                                 │
                                        POST /rest/artifacts/declare/{number} ◄───┘
                                          (HMAC-подпись обязательна)
                                          ← { artifactId, uploadToken (TTL 5 мин) }
                                        POST /rest/artifacts/upload/{token}   ◄───┘
                                          (тело БИНАРНОЕ → HMAC исключён,
                                           авторизация — одноразовый токен)
                                          сервер считает SHA-256 стримом:
                                          несовпадение → файл не сохранён (400)
                                          статус → READY, SSE artifact.created
                                        POST /rest/plugins/devicefiles/artifact/{n}/status
                                          READY|FAILED (сообщение об ошибке)
                                                                                  
ПАНЕЛЬ: SSE artifact.created ──► invalidateQueries(['artifacts'])
        GET /api/artifacts/{id}/content  (JWT, Content-Disposition: attachment)
```

Ключевые решения (и почему так — чтобы не «упростить» это позже бездумно):

| Решение | Почему нельзя иначе |
|---|---|
| Ответ — **артефактом**, а не push-ом | Контур `/rest/**` подписывает тело как UTF-8-строку; бинарный PNG через HMAC-подпись не проходит. Плюс размер: команда в JSONB, файл — в объектном хранилище |
| Выгрузка по **одноразовому токену** | Подпись уже проверена на `declare`; токен — `SecureRandom`, в БД только SHA-256, TTL 5 мин, привязка к устройству, сверка constant-time |
| `/rest/artifacts/upload/` **исключён** из HMAC (`signature-exempt-paths`) | Осознанно, задокументировано в `03-api-contracts.md` §2.0; авторизация перенесена на токен |
| Хранение — `/app/artifacts` (volume `artifacts_data`), **не** `/app/uploads` | `/files/**` раздаётся публично без авторизации (`WebConfig`). Приватные снимки там лежать не могут |
| Имя объекта — **UUID, сформированный сервером** | Ни один символ ввода не попадает в путь: path traversal структурно невозможен |
| `artifactId` создаётся **при отправке команды**, до ответа устройства | Панель видит «запрос ушёл, ответа нет» (`PENDING`) вместо тишины; `createdBy` сохраняет автора запроса |
| Параметры команды формирует **сервер** | Значения из тела запроса не переносятся как есть: путь проходит проверку и только потом попадает в команду |
| Панель **не** проверяет `disableScreenshots` | Поле конфигурации, а не устройства; грузить конфигурацию ради кнопки — лишний запрос. Сервер вернёт `403`, текст и показывается |

Валидация путей: белый список (`/sdcard/`, `/storage/emulated/0/`, `/storage/self/primary/`,
`/mnt/sdcard/`, `/data/local/tmp/`) + запрет `..` + требование абсолютного пути — принцип
«по умолчанию запрещено» (перечислять запрещённые каталоги бессмысленно).

Подробности — `.clinerules/03-api-contracts.md` (§3 R13–R16, §4.8a), `activeContext.md`
§0.0.54–0.0.56.

### 6.11. Удалённое управление (G10) — ✅ реализовано и проверено на боевом контуре (2026-11-20)

Отличие от B3 (§6.10) принципиальное: там «запрос командой → результат артефактом» (одноразово),
здесь — **живая двусторонняя сессия** (кадры к панели, ввод к устройству) длительностью минуты.

```
ПАНЕЛЬ                    СЕРВЕР                         УСТРОЙСТВО
POST /api/devices/{id}/remote-sessions  ──►  guard: apiLevel ≥ 30      → 409
 (JWT, ROLE_ADMIN)                           guard: disableScreenshots → 403
                                             guard: не VIEWER          → 403
                                             remote_sessions: PENDING (V29)
                                             push START_REMOTE_CONTROL
                                                            ─────────►  RemoteControlService (FGS, id 114)
                                                                        startForeground → уведомление-ИНДИКАТОР
                                             POST /rest/remote/claim/{n} ◄──┘ (HMAC)
                                             ← sessionToken (одноразовый, TTL)
        wss://…/rest/remote/stream?token=…  ◄──────── WebSocket ◄────────►
            кадры (binary, JPEG, ~3 fps)   ◄──────┐         ┌──────►  сообщения ввода (text)
            события ввода → инъекция      ──────►┘         └──►  takeScreenshot / dispatchGesture
                                             POST /rest/remote/close/{n} ◄──┘ (причина: STOP/TTL/heartbeat/error)
ПАНЕЛЬ: SSE remote.session ──► индикатор сессии
```

Пять решений, которые **нельзя** «упростить» без потери свойства:

| Решение | Почему нельзя иначе |
|---|---|
| **`takeScreenshot`**, не `MediaProjection` | `MediaProjection` показывает **диалог согласия у экрана**; Device Owner его **не снимает** (публичного API нет) ⇒ безлюдный киоск невозможен |
| **`dispatchGesture`**, не `INJECT_EVENTS` | `INJECT_EVENTS` — `protectionLevel="signature\|privileged"`: обычному приложению не выдаётся, `pm grant` не помогает |
| Сессия — в **отдельном FGS**, а не в accessibility-сервисе | Accessibility-сервис обязан жить **всегда** (нужен для снимков B3 и контроля foreground-app); сессия обязана быть короткой. Смешение даёт «сессия не закрылась / сервис упал — умер B3» |
| **Уведомление-индикатор обязателен** | Платформенный признак «на устройстве смотрят экран»; юридически скрытое наблюдение недопустимо (`04-security-mdm.md` §3.1) |
| **Отдельный FGS**, а не WorkManager | Долгая работа в WorkManager всё равно выполняется через `setForeground()` — это тот же FGS с лишним слоем. Скилл: «user-visible ongoing task → foreground service» |

Правило §1.1 `01-android-client.md` уточнено (1.1.1 фон / 1.1.2 существующие сервисы /
1.1.3 интерактивная сессия) — **запрет скрытого фона сохранён**.
Подробности — `memory-bank/adr-004-remote-control-transport.md`,
`.clinerules/03-api-contracts.md` §4.10, `activeContext.md` §0.0.69.

**Статус: серверная часть реализована (G10.1, 2026-11-19).** Поток:

```
ПАНЕЛЬ (ADMIN/OPERATOR)                      СЕРВЕР                          УСТРОЙСТВО
POST /api/devices/{id}/remote-sessions ──► RemoteSessionService.request
  (JWT, device:write)                        ├─ не VIEWER                → 403
                                             ├─ apiLevel ≥ 30            → 409
                                             ├─ disableScreenshots=false → 403
                                             ├─ нет живой сессии         → 409
                                             ├─ remote_sessions: PENDING (V29)
                                             ├─ injectionAllowed = (ROLE_ADMIN)
                                             └─ push START_REMOTE_CONTROL {sessionId}
                                                            ──────────►  RemoteControlService (FGS, id 114)
                                                                         ↑ уведомление-ИНДИКАТОР обязательно
                                             POST /rest/remote/claim/{n} ◄──┘ (HMAC)
                                               ├─ повторная проверка политики
                                               ├─ token = SecureRandom → в БД только SHA-256
                                               └─ статус ACTIVE, startedAt
                                             ← {sessionToken, maxWidth(legacy), maxLongSide,
                                                fps, injectionAllowed}
         ✅ R20 wss://…/rest/remote/stream?token=…  (G10.1b: кадры binary, ввод text)
                                             POST /rest/remote/close/{n} ◄──┘ (причина + счётчик кадров)
                                               └─ CLOSED (или FAILED при ERROR);
                                                  framesSent: отчёт устройства, иначе серверный счётчик
DELETE /api/remote-sessions/{id} ─────────► stop() → push STOP_REMOTE_CONTROL
ПАНЕЛЬ: SSE remote.session ──► индикатор сессии
JOB: RemoteSessionWatchdogJob — раз в минуту закрывает сессии старше TTL (причина TTL)
```

Три решения, которые **нельзя** «упростить»:

| Решение | Почему нельзя иначе |
|---|---|
| Токен выдаёт **`claim`**, а не push | Push идёт через брокер (MQTT/polling) — не место для секретов. Токен идёт по **HMAC-подписанному** вызову после **повторной** проверки политики |
| **`config` не отдаёт токен** | Повторная выдача токена «по запросу» возобновила бы уже завершённый доступ к экрану |
| **Watchdog обязателен** | Без него потеря связи оставляла бы фантомную сессию: панель «думает, что смотрит», устройство нельзя подключить повторно (409), причина закрытия не записана |

**Схема меняется только Flyway** (`ddl-auto: validate`): V29 проверена на живой БД
(`BEGIN; V29; ROLLBACK` → таблица и 4 настройки создаются). **V30** (`max_long_side` +
ключ `remote.session.max.long.side`) добавлена для техдолга №38 и **применена на проде**
(`30|30|t`). Правила `SecurityConfig`
для сессий стоят **выше** общих `/api/devices/**` — Spring применяет первое совпавшее правило,
и при обратном порядке VIEWER прошёл бы по «GET — все роли».

**Статус: РЕАЛИЗОВАНО, ВЫКАЧЕНО И ПРОВЕРЕНО (G10.1–G10.4, 2026-11-20); техдолги №37/№38 закрыты
и проверены на устройстве.**
Backend R17–R20 + RT1–RT4, клиент (`kz.qurity.mdm.launcher.remote`, FGS id 114),
панель (`components/remote/**`), SSE `remote.session`. Сквозной прогон на боевом контуре
`qmdm.qrity.kz` с реальным устройством `RF8N90KMN9J`: `PENDING → ACTIVE (0 с) → 12 кадров
(384×854 / 36.3 КБ) → ввод → CLOSED/STOP`, `framesSent=18`, устройство **0 FATAL**.
Тесты: backend **319**, Android **89**, APK 4.46 МБ.

**Два дефекта, найденных замерами прогона (закрыты 2026-11-20):**

| Дефект | Причина | Решение |
|---|---|---|
| **№37:** `framesSent` пуст при остановке с панели | Остановка из панели (RT3) закрывает сессию сразу ⇒ отчёт устройства (R19) получает `404` | Считает **сервер**: `RemoteSessionRegistry.frameCounters` (`LongAdder` в **отдельной** карте — переживает разрыв связи), инкремент при успешной доставке; отчёт устройства **приоритетнее** |
| **№38:** кадр ограничен по **ширине**, а не длинной стороне | Портретный 854×1850 давал ~101 КБ вместо ~26 КБ (в 3.9 раза больше пикселей) ⇒ fps 1.97 | `maxLongSide` + downscale по `Math.max(w,h)`; ключ `remote.session.max.long.side` (fallback на legacy-ширину); `maxWidth` сохранён как **legacy** |

**Два инварианта транспорта, найденные только на живом канале (обязательны к сохранению):**

| Инвариант | Почему |
|---|---|
| **Рукопожатие `wss` не проверяется HMAC-подписью** (`HmacSignatureFilter`: `Upgrade: websocket`) | Браузер **не может** передать `X-Signature` при `new WebSocket(...)`. Аутентификация не ослаблена: одноразовый токен (устройство) / тикет (панель) проверяются в `RemoteSessionHandshakeInterceptor` **до** открытия соединения |
| **Лимит сообщения задаётся контейнеру** (`ServletServerContainerFactoryBean`: 2 МБ binary / 64 КБ text) | Дефолт Tomcat — **8 КБ**; даже после №38 кадр (~26 КБ) его превышает, а до исправления портретный кадр был **~101 КБ** и рвал соединение сразу после открытия |

### 6.12. Политики безопасности: «панель задаёт требования, устройство отчитывается» (G9)

```
Панель: /api/certificates (CA, только ADMIN) + форма конфигурации (шифрование/пароль/VPN)
      │  Configuration (configurations.security_*/vpn_*) + привязка configuration_certificates
      ▼
DeviceService.getHmdmConfigForDevice ──► ServerConfig.caCertificates[] + флаги безопасности
      │  (HMAC-контур /rest/public/sync/configuration/{number})
      ▼
Клиент (ConfigUpdater.updatePolicies → SecurityPolicyManager.applyAndReport):
      │  1) CA: сверка SHA-256 → installCaCert;  2) VPN: setAlwaysOnVpnPackage (≥24);
      │  3) readEncryptionStatus / getAlwaysOnVpnPackage
      ▼
POST /rest/devicesecurity/public/{number}  (R21, HMAC; секретов нет)
      │
DeviceSecurityService: normalizeEncryption → devices.security_* → ComplianceService
      │
ComplianceEvaluator: ENCRYPTION_DISABLED / VPN_NOT_ACTIVE / CERT_MISSING
```

**Инварианты (обязательны к сохранению):**

| Инвариант | Почему |
|---|---|
| **Только публичные CA**; `PRIVATE KEY` → **400** | Приватный ключ в БД панели — утечка секрета (`04-security-mdm.md` §1, §4) |
| Хеш сертификата — от **нормализованной PEM-строки** (не DER) | Устройство получает PEM; DER-хеш делал бы проверку на клиенте всегда провальной |
| `requireEncryption` — **требование и проверка**, не «включение» | На FBE (Android 7+) `setStorageEncryption` — no-op |
| VPN: панель передаёт **только флаги**, профиль — на устройстве | Ключи/пароли VPN в панели — та же утечка |
| **Lockdown только при установленном VPN-пакете** | Иначе трафик блокируется без VPN → потеря связи без физического доступа (§3) |
| Загрузка/удаление CA — **только ADMIN** + аудит `CERTIFICATE` | Подмена корневого CA = доверие всего парка (§6.3) |
| Требование шифрования/VPN **без отчёта** → `UNKNOWN` | Оценить нельзя; ложное нарушение хуже «неизвестно» |


### 6.9. Живое обновление панели (события → SSE)
```
Service (DeviceService / DeviceLogService / LocationService / PushService / AuditService)
      │  DomainEventPublisher.deviceUpdated(...)  (публикация после коммита транзакции)
      ▼
ApplicationEventPublisher ──@EventListener──► EventStreamService
                                                │ fan-out (фильтр по authority подписчика)
                                                │ heartbeat 25 с, лимит 5 соединений/пользователь
                                                ▼
                              GET /api/events/stream (SseEmitter, text/event-stream)
                                                │
                                                ▼ nginx: location = /api/events/stream
                                                │        proxy_buffering off; proxy_read_timeout 3600s
                                                ▼
                          frontend: useServerEvents → EventSource → invalidateQueries
                                                │
                                                ▼
                          обычный REST (/api/devices, /api/device-logs, ...) — те же @PreAuthorize
```

Ключевые инварианты (детали — `memory-bank/adr-002-live-updates-sse.md`):

| Инвариант | Зачем |
|---|---|
| Событие = `{type, entityId?, deviceId?, meta?}` — **без тела сущности и секретов** | Не дублируем DTO, не рискуем утечкой (`04-security-mdm.md` §7) |
| Авторизация — **одноразовый тикет** (`POST /api/events/ticket`, TTL 30 с) | `EventSource` не умеет `Authorization`; JWT в query осел бы в логах |
| `EventTicketAuthenticationFilter` только для `/api/events/stream` | JWT-путь остальных запросов не меняется |
| Фильтрация по authority в `DomainEvent.visibleTo` | Principle of least privilege: `audit.created` — только ADMIN |
| Публикация через `TransactionSynchronization.afterCommit` | Фронт не перезапросит данные до фиксации транзакции |
| Транспорт изолирован в `EventStreamService` | Замена на Redis Pub/Sub / RabbitMQ при >1 инстансе — правка в одной точке |

### 6.6. Карта геолокации: MapLibre GL JS — растр и вектор (источник задаётся в UI)

Карта трека устройства живёт **только на клиенте** (фронтенд панели) — сервер отдаёт
исключительно координаты; тайлы (или `style.json`) браузер запрашивает **напрямую** у
источника (внешний OpenStreetMap, собственный TileServer GL). Источник настраивается в рантайме.

```
панель: Настройки → PUT /api/settings/map   (ADMIN)   ──► БД app_settings (V24 / V31)
                                                        GET /api/settings/map (все роли)
                                                             │
frontend: DeviceDetail → DeviceTrackPanel             (состояние: выбор периода)
                              │                        useMapConfig() ← RASTER{tilesUrl,zoom,attr} | VECTOR{styleUrl}
                              ├─ TrackRangePicker      выбор: пресет {hours} | custom {from,to}
                              │                         (НЕ хранит абсолютное время — см. ниже)
                              ├─ useDeviceTrack(deviceId, selection, maxPoints)
                              │     queryFn: resolveTrackRange(selection, Date.now())
                              │              → GET /api/devices/{id}/locations/track?from&to&maxPoints
                              │
                              └─ LocationMap (React.lazy)  maplibregl.Map + geojson source/layer + Marker A/B
                                     │
                                     ▼ напрямую из браузера
                              RASTER: синтетический стиль (buildRasterStyle) + tiles {z}/{x}/{y}
                              VECTOR: style.json (источники/слои/зум/атрибуция — внутри стиля)
```

| Решение | Обоснование |
|---|---|
| **MapLibre GL JS v5** + собственная обёртка (вместо `react-leaflet`/`react-maplibre`) | `react-leaflet` = Hippocratic-2.1 (недопустимая лицензия); MapLibre — **BSD-3-Clause** |
| **Растр И вектор** (`kind` в контракте) | векторные тайлы дают чёткость при любом зуме и меньше трафика; растровый режим сохранён как совместимый дефолт (внешний OSM) |
| **Источник карты — runtime-настройка в БД** (`app_settings`, V24/V31), а не build-arg | смена источника не требует пересборки frontend; значение имеет смысл и вне контейнера |
| Хранится **полный шаблон URL** (`RASTER`) / **полный адрес `style.json`** (`VECTOR`) | поддерживается любой источник без правки кода: OSM, TileServer `/styles/{style}/...`, коммерческий провайдер |
| Обязательность полей **зависит от `kind`** → проверяет сервис, не Bean Validation | Bean Validation не выражает зависимость между полями; в `VECTOR` подстановки `{z}{x}{y}` **запрещены** |
| Период хранится как **`TrackSelection`** (`{kind:'preset'|'custom'}`), а не как метки времени | `Date.now()` в рендере запрещён (`react-hooks/purity`); метки вычисляются в `queryFn` — окно не «замерзает», ключ кэша стабилен |
| Инстанс карты в `useRef`, создаётся один раз; **смена источника — `setStyle`**, а собственные слои пересобирает `style.load` | `DeviceDetail` перерисовывается по `useTick(15s)` — пересоздание карты давало бы мигание и повторную загрузку тайлов; `setStyle` сохраняет текущий вид |
| `fitBounds`/`jumpTo` только при **первом** появлении данных | иначе SSE-обновление сбрасывало бы пользовательский зум/позицию |
| Маркеры A/B — `maplibregl.Marker` с **собственным DOM-элементом** | стилей `divIcon` в MapLibre нет; свой элемент даёт тот же вид «флажка» без внешних иконок |
| Круг зоны → **геодезический полигон** (`circleToPolygon`, `utils/geo.ts`) | в MapLibre нет «круга в метрах» — рисуются только GeoJSON-источники; функция чистая и общая для трека и редактора |
| Порядок координат — **GeoJSON `[lng, lat]`** (`toLngLats`) | Leaflet использовал `[lat, lng]`; инверсия незаметна в коде, но видна на карте — поэтому порядок назван в имени типа |
| Порядок слоёв: зоны добавляются **перед** слоем трека (`addLayer(…, before)`) | замена Leaflet-панели `pane` с меньшим `z-index`; заливка зоны не закрывает линию трека |
| Проверка WebGL — **в инициализаторе состояния** (`utils/webgl.ts`), а не в эффекте | `setState` синхронно из эффекта запрещён (`react-hooks/set-state-in-effect`); при отсутствии WebGL — понятное сообщение |
| Движок карт — **динамический `import()`** (`React.lazy`) | MapLibre ≈1 МБ не должен грузиться на каждой странице панели |
| `attribution`/зум: из настроек (`RASTER`) или **из стиля** (`VECTOR`) | данные OSM производные — лицензия **ODbL** требует указания авторства |
| Клиентский `FALLBACK_MAP_CONFIG` | пока настройка не загружена/сервер недоступен, карта не «моргает» пустым слоем |
| Валидация URL на сервере (`http(s)://`, без пробелов; `{z}{x}{y}` обязательны для `RASTER` и запрещены для `VECTOR`) | URL приходит от пользователя — недоверенный ввод (`04-security-mdm.md` §2); запрет `javascript:`/`data:` |
| Валидация шаблона на сервере (`http(s)://` + `{z}{x}{y}`) | URL приходит от пользователя — недоверенный ввод (`04-security-mdm.md` §2); запрет `javascript:`/`data:` |

**Фильтр трека — по `ts`, не по `receivedAt`:** `ts` — время точки на устройстве (совпадает
с сортировкой D14), `receivedAt` — время приёма сервером (используется только ретеншеном).
Трек строится по возрастанию `ts` (порядок рисования линии).

### 6.12. Представление против данных: трек и привязка к дорогам (ADR-008)

Повторяющийся в проекте приём, впервые проявленный на треке: **вычисляемое представление
никогда не подменяет данные**.

| Слой | Данные | Представление |
|---|---|---|
| Трек геолокации | `device_locations` (точки как есть, D16) | подготовка на клиенте (`utils/track.ts`: выбросы, стоянки, сглаживание по непрерывным участкам) + привязка к дорогам (D16a, OSRM) |
| Аудит / лог | строки БД | панель лишь форматирует |

Инварианты, которые нельзя терять при доработках:

1. **`source` всегда подписан.** Ответ D16a содержит `SNAPPED`/`RAW`, `confidence` и
   `reason` — приглаженная линия не выдаётся за проверенный маршрут.
2. **Нет данных — это штрих, а не прямая.** Разрыв определяется по времени/расстоянию/
   скорости и по факту удаления недостоверной точки; штриховые участки исключены из
   «пройдено» и из статистики скоростей.
3. **Внешний движок деградирует мягко.** Недоступность движения → `200` + `source=RAW`,
   никогда 5xx: у панели уже есть исходные данные, показывать «ошибку» вместо них нельзя.
4. **Настройки представления — не секреты и не адреса.** Включатель/профиль/радиус живут
   в `app_settings` (панель), адреса движка — только в окружении (`04-security-mdm.md` §4).

Подробности и отклонённые варианты — `memory-bank/adr-008-track-map-matching.md`;
эксплуатация движка — `osrm/README.md`.

---

## 7. Диаграмма последовательности: доставка команды reboot

```
Админ (панель)          backend                    MQTT            Android-клиент
      │  POST /api/devices/{id}/commands             │                     │
      ├───────────────────►│                          │                     │
      │                    │ create Command(PENDING)  │                     │
      │                    │ publish device.commands  │                     │
      │                    ├─────────────────────────►│                     │
      │                    │                          ├── notify ─────────►│
      │                    │                          │   PushNotificationMqttWrapper
      │                    │                          │   → forceConfigUpdate()
      │                    │  GET /rest/notifications/device/{number}       │
      │                    │◄───────────────────────────────────────────────┤
      │                    │  push: [ { type: "reboot" } ]                  │
      │                    ├───────────────────────────────────────────────►│
      │                    │  Command.status = SENT                         │
      │                    │                          │       DevicePolicyManager.reboot()
      │  POST /rest/plugins/devicereset/public/reboot/{number}               │
      │                    │◄───────────────────────────────────────────────┤
      │                    │  Command.status = COMPLETED                    │
```

## 8. Связанные документы

- `techContext.md` — стек, сборка, окружение, безопасность.
- `activeContext.md` — что делаем сейчас.
- `progress.md` — состояние работ.
- `.clinerules/03-api-contracts.md` — реестр контрактов API.
