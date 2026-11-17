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

### 6.6. Карта геолокации: Leaflet + растровые тайлы (источник задаётся в UI)

Карта трека устройства живёт **только на клиенте** (фронтенд панели) — сервер отдаёт
исключительно координаты; тайлы браузер запрашивает **напрямую** у источника (внешний
OpenStreetMap или собственный TileServer GL). Источник настраивается в рантайме.

```
панель: Настройки → PUT /api/settings/map   (ADMIN)   ──► БД app_settings (V24)
                                                        GET /api/settings/map (все роли)
                                                             │
frontend: DeviceDetail → DeviceTrackPanel             (состояние: выбор периода)
                              │                        useMapTileConfig() ← tilesUrl/zoom/attribution
                              ├─ TrackRangePicker      выбор: пресет {hours} | custom {from,to}
                              │                         (НЕ хранит абсолютное время — см. ниже)
                              ├─ useDeviceTrack(deviceId, selection, maxPoints)
                              │     queryFn: resolveTrackRange(selection, Date.now())
                              │              → GET /api/devices/{id}/locations/track?from&to&maxPoints
                              │
                              └─ LocationMap           L.map + L.tileLayer + L.polyline + divIcon A/B
                                     │
                                     ▼ напрямую из браузера (шаблон {z}/{x}/{y} из настроек)
                              https://tile.openstreetmap.org/{z}/{x}/{y}.png  (по умолчанию)
                              https://<свой TileServer>/styles/basic/{z}/{x}/{y}.png (если задан)
```

| Решение | Обоснование |
|---|---|
| **Leaflet 1.9.4** + собственная обёртка (вместо `react-leaflet`) | `react-leaflet` = Hippocratic-2.1 (недопустимая лицензия); Leaflet — BSD-2-Clause |
| **Растровые** тайлы `{z}/{x}/{y}.png`, не vector/GL | `maplibre-gl` ≈29 МБ + WebGL избыточны; и OSM, и TileServer отдают PNG |
| **Источник тайлов — runtime-настройка в БД** (`app_settings`, V24), а не build-arg | смена источника не требует пересборки frontend; значение имеет смысл и вне контейнера (дефолт — внешний OSM) |
| Хранится **полный шаблон URL** (а не «база + стиль») | поддерживается любой источник без правки кода: OSM, TileServer `/styles/{style}/...`, коммерческий провайдер |
| Период хранится как **`TrackSelection`** (`{kind:'preset'|'custom'}`), а не как метки времени | `Date.now()` в рендере запрещён (`react-hooks/purity`); метки вычисляются в `queryFn` — окно не «замерзает», ключ кэша стабилен |
| Инстанс карты в `useRef`, создаётся один раз; **слой тайлов** пересоздаётся при смене настроек | `DeviceDetail` перерисовывается по `useTick(15s)` — пересоздание карты давало бы мигание и повторную загрузку тайлов, но смена источника должна применяться без перезагрузки страницы |
| `fitBounds` только при **первом** появлении данных | иначе SSE-обновление сбрасывало бы пользовательский зум/позицию |
| Свои `divIcon`-маркеры (SVG/inline-CSS) | `L.Icon.Default` ломается в бандлерах (пути к PNG) |
| `attribution` берётся из настроек (дефолт `© OpenStreetMap contributors`) | данные OSM производные — лицензия **ODbL** требует указания авторства |
| Клиентский `FALLBACK_MAP_CONFIG` | пока настройка не загружена/сервер недоступен, карта не «моргает» пустым слоем |
| Валидация шаблона на сервере (`http(s)://` + `{z}{x}{y}`) | URL приходит от пользователя — недоверенный ввод (`04-security-mdm.md` §2); запрет `javascript:`/`data:` |

**Фильтр трека — по `ts`, не по `receivedAt`:** `ts` — время точки на устройстве (совпадает
с сортировкой D14), `receivedAt` — время приёма сервером (используется только ретеншеном).
Трек строится по возрастанию `ts` (порядок рисования линии).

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
