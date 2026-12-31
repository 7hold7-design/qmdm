# 03 — Контракты API (реестр)

**Область применения:** все REST-эндпоинты backend и все вызовы клиентов
(Android + веб-панель).

> **Статус документа:** реестр приведён к **фактическому коду backend** (проверено 2026-11-13).
> Все прежние пометки *(уточнить)* устранены. Источник истины — контроллеры
> `backend/src/main/java/com/qmdm/controller/**` и DTO `backend/.../dto/**`,
> `backend/.../dto/hmdm/**`, `backend/.../dto/auth/**`, `backend/.../dto/log/**`,
> `backend/.../dto/push/**`.
>
> **Прод-статус (2026-11-16):** контракты аудита выгрузок/загрузок (`EXPORT`/`REPORT`,
> `UPLOAD`/`FILE`, `DELETE`/`DEVICE_LOG`, `CREATE|UPDATE|DELETE`/`APPLICATION_VERSION`)
> **выкачены и приняты владельцем** на боевом контуре (§4.4, §4.4a, §4.4b, §4.5).
>
> **Защита контракта (2026-11-16, B5′):** форма API зафиксирована снимком
> `backend/api/api-surface.txt` и проверяется тестом `ApiSurfaceSnapshotTest` в CI —
> любое удаление/переименование маршрута становится видимым в ревью (§7).
> Публичная поверхность сужена: удалены мёртвые `permitAll()` (§7.5).
> Версия развёрнутого артефакта — в `/actuator/info` (build-info, §7.6).

---

## 1. Правила работы с контрактами (обязательно)

1. **Контракт — источник истины.** Изменение API начинается с обновления этого файла,
   затем — кода.
2. **Обратная совместимость.** Android-клиенты на устройствах не обновляются одновременно
   с сервером. Существующие поля **нельзя** удалять/переименовывать без версионирования.
   Новые поля — добавлять опциональными.
3. **Синхронизация типов.** TS-типы (`frontend/src/types/index.ts`) и Java DTO
   (`backend/.../dto/**`) должны соответствовать слово в слово (имена полей, регистр, `null`-ность).
4. **Формат дат/времени:**
   - `timestamp` в логах/телеметрии — **epoch millis (long)**;
   - прочие — ISO-8601 (`LocalDateTime` / `OffsetDateTime`).
5. **Часовой пояс — часть контракта (инвариант «одной зоны»).** Backend работает
   в зоне `TZ=Asia/Almaty` (задаётся в `.env`, дефолт — в `docker-compose.yml`
   у сервисов `backend` и `postgres`; `tzdata` устанавливается в `backend/Dockerfile`).
   Следствия, обязательные к соблюдению:
   - **`LocalDateTime` = «стенное» локальное время сервера, БЕЗ зоны** — сериализуется
     как `2026-11-20T19:25:23` (без `Z`/офсета), колонки — `TIMESTAMP WITHOUT TIME ZONE`.
     Это: `devices.lastSeen/enrolledAt/createdAt/updatedAt`, `commands.*`, `push_history.*`,
     `alerts.createdAt/acknowledgedAt`, `device_artifacts.*`, `remote_sessions.*`,
     `device_log.receivedAt`, `notifications` и т.п.
   - **`OffsetDateTime` = абсолютный момент С офсетом** (`...+05:00`), колонки — `TIMESTAMPTZ`.
     Это: `audit_log.createdAt`, `device_locations.receivedAt`.
   - **Панель трактует строки без зоны как локальные** (`frontend/src/utils/date.ts`:
     `parseServerDate` НЕ добавляет `Z`; `toServerLocalIso` — обратное преобразование).
     Поэтому браузеры администраторов обязаны быть **в зоне сервера** — иначе «N минут
     назад» и статус «Онлайн» посчитаются со сдвигом.
   - **Запросы в `LocalDateTime`-параметрах** (`/api/reports/*`, `/api/device-logs/purge`,
     `/api/audit`, `/api/alerts`) отправляются как «стенное» время (`toServerLocalIso`),
     **не** через `toISOString()`: иначе границы периода сдвигаются на разницу зон.
   - **Единственное исключение — трек геолокации** (`GET /api/devices/{id}/locations/track`):
     параметры `from`/`to` принимаются как `OffsetDateTime`, поэтому там `toISOString()`
     **корректен** и обязателен (`frontend/src/api/locations.ts`).
   - Изменение `TZ` на работающем контуре **меняет смысл уже записанных строк** — это
     смена контракта, а не «настройка отображения»; выполняется как отдельное решение
     с записью в `memory-bank/progress.md`.
5. **Два контура не смешивать:** `/rest/**` (устройства, hmdm-DTO, публичный) и
   `/api/**` (панель, JWT, роли). Один и тот же смысл в двух контурах может иметь
   **разные DTO** — это нормально.
6. **Обёртка ответа.** Контур устройств использует `ServerResponse`
   (`status: "OK"|"ERROR"`, `message`, `data`) — новые эндпоинты этого контура соблюдают формат.
7. При добавлении эндпоинта указывать: метод, путь, авторизацию, DTO запроса/ответа,
   возможные коды ошибок.

---

## 2. Общие типы

### 2.0. Защита контура устройств (`/rest/**`) — HMAC-подпись

**Каноническая строка (обязательна к точному совпадению клиент ↔ сервер):**

```
METHOD + "\n" + URI + "\n" + TIMESTAMP + "\n" + BODY
```

- `METHOD` — HTTP-метод (`GET`, `POST`, …);
- `URI` — путь **без query** (`HttpServletRequest.getRequestURI()`, на клиенте `HttpUrl.encodedPath()`);
- `TIMESTAMP` — epoch millis (строка), окно допустимого расхождения — **60 000 мс**;
- `BODY` — тело запроса как есть; пустая строка, если тела нет (важно: подпись без тела отвергается).

| Параметр | Значение |
|---|---|
| Алгоритм | **HMAC-SHA256**, результат в **Base64** |
| Заголовки | `X-Signature` (Base64-подпись), `X-Timestamp` (epoch ms) |
| Сравнение на сервере | constant-time (`MessageDigest.isEqual`) |
| **Ключ подписи** | **Per-device ключ** (2026-12-26, ADR-030): сервер генерирует уникальный ключ при enrollment, устройство хранит его в **Android Keystore** и подписывает **только им**; сервер выбирает ключ по `{number}` **из пути**. Общий секрет `QMDM_SHARED_SECRET`/`QMDM_REQUEST_SIGNATURE` для подписи `/rest/**` **больше НЕ используется** |
| Реализация клиента | `server/SignatureInterceptor.java` + `helper/DeviceAuthKeyStore.java` |
| Реализация сервера | `security/HmacSignatureValidator.java`, `security/HmacSignatureFilter.java`, `service/DeviceAuthKeyService.java` |

**Режимы сервера (`qmdm.security.require-signature`):**

| Значение | Поведение |
|---|---|
| `false` (по умолчанию) | запросы без подписи и с невалидной подписью **проходят**, но пишется `WARN` («режим наблюдения») |
| `true` | запросы без подписи / с невалидной подписью / с истёкшим `X-Timestamp` → **401** |

**Исключения (`qmdm.security.signature-exempt-paths`):** `/actuator/health/**`,
`/rest/public/sync/configuration/**` (первый enrollment-запрос),
`/rest/artifacts/upload/**` (приём содержимого артефактов B3 — тело **бинарное**, а подпись
строится по телу как UTF-8-строке; авторизация — одноразовый токен в пути, см. §3 R14).

**Клиентский флаг `BuildConfig.SEND_SIGNATURE`** (из `local.properties`, ключ `QMDM_SEND_SIGNATURE`):
клиент отправляет подпись только при `true`. **Включать после выката backend с HmacSHA256** —
прежний сервер проверял SHA-1 и отклонял новые значения.

> **Per-device ключ (2026-12-26, ADR-030) — контракт выдачи.** При enrollment
> (`POST /rest/public/sync/configuration/{number}`, exempt-путь) сервер, если у устройства ещё нет
> ключа, генерирует уникальный ключ (`SecureRandom` 32 → base64url), сохраняет его **зашифрованным**
> (`devices.auth_key_enc`, AES-256-GCM) + SHA-256 хеш, и возвращает **сырой ключ один раз** в
> **верхнеуровневом** поле ответа `ServerConfigResponse.authKey` (**НЕ** внутри `ServerConfig`).
> Клиент импортирует его в Android Keystore (`helper/DeviceAuthKeyStore`) и подписывает `/rest/**`
> только им. Повторный enrollment ключ не присылает (уже есть). Ротация — `POST /api/devices/{deviceId}/auth-key/rotate`.
> Секрет ключа **никогда** не логируется и не попадает в аудит (`04 §1.2`). Значение ключа и его
> форма — **внутренние**; наружу в контрактном смысле важно только поле `authKey` в enrollment-ответе.

### 2.1. `ServerResponse` (контур устройств)

```json
{ "status": "OK", "message": null, "data": { } }
```

- `status`: `"OK"` | `"ERROR"`
- `message`: `null` при успехе, текст ошибки при `"ERROR"`
- Клиент проверяет: `Const.STATUS_OK.equals(body.getStatus()) && body.getData() != null`

**Фактические реализации (наследуют `ServerResponse`, `dto/hmdm/`):**

| Класс | Поле `data` |
|---|---|
| `ServerConfigResponse` | `ServerConfig data` — конфигурация устройства |
| `DetailedInfoConfigResponse` | `DetailedInfoConfig data` — настройки detailed info |
| `PushResponse` | **не наследует** `ServerResponse`; самостоятельный класс с `String status` + `List<PushMessage> data` |
| `RemoteLogConfigResponse` | **не наследует**; `String status = "OK"`, `String message = null`, `List<RemoteLogRule> data` |

> `ServerResponse` как отдельный класс содержит **только** поле `status: String`
> (базовый тип для ответов с `data` в наследниках).

### 2.2. Формат ошибки контура панели

Обработчик: `exception/GlobalExceptionHandler` (`@ControllerAdvice`). Тела **плоские**
(`Map<String,String>`), без `timestamp`/`path`, без стектрейсов и внутренних деталей:

| Случай | HTTP | Тело |
|---|---|---|
| `RuntimeException` (в т.ч. `Device not found`, `Configuration not found`) | `400` | `{"message":"<текст>","status":"error"}` |
| `MethodArgumentNotValidException` (Bean Validation `@Valid`) | `400` | `{"message":"<field: сообщение; …>","status":"error"}` |
| `ResponseStatusException` в `HmdmPublicApiController` (enrollment) | код из исключения (обычно `403`) | `{"status":"ERROR","message":"<причина>"}` (локальный `@ExceptionHandler`) |
| `AuthController.login` — `BadCredentialsException` | `401` | `{"error":"Invalid username or password"}` |
| `AuthController.login` — `DisabledException`/`LockedException` | `403` | `{"error":"…"}` |
| Прочие исключения Spring Security (`/rest/**`, фильтры) | `401` | стандартный ответ (важно: `/error` в `permitAll()`, иначе 401 подменяется на 403) |
| `/api/**` без токена / просроченный / невалидный токен | **`401`** | **`{"message":"Требуется авторизация" / "Сессия истекла, войдите заново" / "Сессия недействительна, войдите заново","status":"error"}`** + `WWW-Authenticate: Bearer`, `Cache-Control: no-store` (`security/JsonAuthenticationEntryPoint`, **с 2026-11-25**) |
| `/api/**` с валидным токеном, но без прав | `403` | `{"message":"Недостаточно прав для выполнения операции","status":"error"}` (`security/JsonAccessDeniedHandler`, **с 2026-11-25**) |

> **Изменение кодов 2026-11-25 (важно для клиентов).** Ранее: анонимный запрос к `/api/**`
> давал **`403`** (default `Http403ForbiddenEntryPoint`), а **просроченный** токен — **`500`**
> (исключение из `JwtAuthenticationFilter` уходило в `/error`). Панель реагирует на `401`,
> поэтому сессия «тихо» ломалась. Теперь `401` (нет/просрочен/невалиден токен) и `403`
> (нет прав) различаются, тела единообразны. Проверки, ожидавшие `403` для анонима
> (например, §4.4 L5), должны ждать **`401`**.

> Формат `{"message","status"}` отличается от классического Spring `ProblemDetail`
> (`timestamp/status/error/message/path`) — он генерируется только для исключений,
> которые не перехвачены `GlobalExceptionHandler`.

---

### 2.2a. Коды ответов контура панели: `ResponseStatusException` сохраняет свой статус

**Исправлено 2026-11-15.** `GlobalExceptionHandler` получил отдельный обработчик
`@ExceptionHandler(ResponseStatusException.class)` **до** общего `RuntimeException`.
Причина: `ResponseStatusException` — наследник `RuntimeException`, поэтому прежний
единственный обработчик перехватывал его и менял любой статус на **400** — в том числе
404 («не найдено»), 409 («конфликт») и 403 («запрещено»), объявленные в контрактах.

| Ситуация | Было | Стало |
|---|---|---|
| `GET /api/admin/users/{нет}` | `400` + `"404 NOT_FOUND …"` в тексте | **`404`** + `{"message":"Пользователь не найден","status":"error"}` |
| Дубликат (пользователь/устройство/группа) | `400` | **`409`** |
| `403` из `DeviceController` (опасная команда) | `400` | **`403`** |
| Прочие `RuntimeException` | `400` | `400` (без изменений) |
| Контур устройств (`HmdmPublicApiController`) | свой локальный обработчик | без изменений (`403` + `{"status":"ERROR", …}`) |

> Контур `/rest/**` использует **собственный** локальный `@ExceptionHandler`
> в контроллере — он специфичнее и имеет приоритет над `@ControllerAdvice`.
> Формат ответа панели (`{"message","status"}`) не изменился — поменялись только коды.
> Регрессия закрыта тестами `GlobalExceptionHandlerTest` (5 шт.).

---

## 3. Контур устройств — `/rest/**` (публичный, HMAC-подпись)


Реализация: `controller/hmdm/HmdmPublicApiController.java` (`@RequestMapping("/rest")`).
Доступ: `permitAll()` — **обязательно** проверять подпись и валидировать данные.

> На клиенте базовый путь имеет префикс `{project}` (`ServerService`); в текущей сборке
> `BuildConfig.SERVER_PROJECT = ""` (`app/build.gradle`), поэтому фактически это `/rest/...`.
> Backend-конфигурация: `qmdm.hmdm.project-name = qmdm`.

| # | Метод | Путь | Запрос | Ответ | Коды / примечание |
|---|---|---|---|---|---|
| R1 | POST | `/rest/public/sync/configuration/{number}` | `DeviceEnrollOptions` (body, optional) + заголовки `X-Request-Signature`, `X-CPU-Arch` | `ServerConfigResponse` | **Enrollment**: `200`; устройства нет в БД → `403` (`{"status":"ERROR","message":…}`); без конфигурации назначается дефолтная `00000000-0000-0000-0000-000000000001`. **С 2026-11-29 опции enrollment используются:** `groups` (**строка** через запятую — так их передаёт клиент HMDM; массив Jackson отвергает, выбирая строковый сеттер) — путь по дереву групп, напр. `"My Company/Sales Devices"`; конфигурация выбирается в порядке: явная `configuration` (id или имя) → **`defaultConfigurationId` узла** → исторический дефолт. Группа и конфигурация применяются **только если ещё не назначены** (повторный sync не воюет с решениями администратора в панели); неизвестный путь **не ломает enrollment** — устройство подключается без группы, причина в `WARN` |
| R2 | GET | `/rest/public/sync/configuration/{number}` | заголовки `X-Request-Signature`, `X-CPU-Arch` | `ServerConfigResponse` | `200` / `403` (тот же путь сервиса, `options=null`) |
| R3 | POST | `/rest/public/sync/info` | `DeviceInfo` | пустое тело | `200 OK` (ранее документировано `204` — фактически `200`); **аддитивно с 2026-12-08:** тело может содержать `applicationSettings` — снимок фактических «Настроек приложений» устройства (обратная запись, техдолг №45); сервер нормализует список (`DeviceReportedSettingsPolicy`) и сохраняет его **внутри `devices.info`**, панель показывает значения в «Информации об устройстве» |
| R4 | GET | `/rest/notifications/device/{number}` | заголовок `X-Request-Signature` | `PushResponse` | `200`; выборка `Command` со статусом `PENDING`, при отдаче → `SENT` |
| R4a | GET | `/rest/notification/polling/{number}` | заголовок `X-Request-Signature` | `PushResponse` | `200`; long-polling (та же логика, что R4) |
| R5 | GET | `/rest/plugins/devicelog/log/rules/{number}` | — | `RemoteLogConfigResponse` | `200`; пустой `data`, если у устройства нет конфигурации |
| R6 | POST | `/rest/plugins/devicelog/log/list/{number}` | `List<RemoteLogItem>` | пустое тело | `200 OK`; возвращает число сохранённых записей в лог сервера |
| R7 | PUT | `/rest/plugins/deviceinfo/deviceinfo/public/{number}` | `List<DetailedInfo>` | пустое тело | `200 OK` (BatchWrite detailed info) |
| R8 | PUT | `/rest/plugins/devicelocations/public/update/{number}` | `List<LocationItem>` | пустое тело | `200 OK`; **✅ с 2026-11-14 данные сохраняются** в `device_locations` (`LocationService`): лимит пачки 500, валидация координат/времени, `403` для неизвестного устройства (было — только `log.info`, техдолг № 19 закрыт); **с 2026-11-28 принимаются необязательные `accuracy`/`speed`/`bearing` (метаданные фикса, V36) — санитизируются, точка не отбрасывается** |
| R9 | GET | `/rest/plugins/deviceinfo/deviceinfo-plugin-settings/device/{number}` | — | `DetailedInfoConfigResponse` | `200`; `Device not found` → `400` (через `GlobalExceptionHandler`) |
| R10 | POST | `/rest/plugins/devicereset/public/{number}` | `DeviceInfo` | пустое тело | `200 OK` (подтверждение factory reset) |
| R11 | POST | `/rest/plugins/devicereset/public/reboot/{number}` | `DeviceInfo` | пустое тело | `200 OK` (подтверждение reboot) |
| R12 | POST | `/rest/plugins/devicereset/public/password/{number}` | `DeviceInfo` | пустое тело | `200 OK` (подтверждение сброса пароля) |
| R13 | POST | `/rest/artifacts/declare/{number}` | `ArtifactDeclareRequest` | `ArtifactDeclareResponse` | **2026-11-16 (B3)**; заявка на выгрузку артефакта → одноразовый токен (HMAC-подпись обязательна, как у остального контура). `403`, если устройство не зарегистрировано; `400` при неизвестном типе/превышении лимита размера |
| R14 | POST | `/rest/artifacts/upload/{token}` | **сырое бинарное тело** | пустое тело | **2026-11-16 (B3)**; приём содержимого по одноразовому токену. **Исключён из HMAC-проверки** (`signature-exempt-paths`): тело бинарное, а подпись строится по телу как UTF-8-строке. Авторизация — токен (одноразовый, TTL 5 мин, привязка к устройству). `401` при неизвестном/истёкшем токене; `400` при превышении размера или несовпадении SHA-256 |
| R15 | PUT | `/rest/plugins/devicefiles/list/{number}` | `FileListingRequest` | `{"recorded":<int>}` | **2026-11-16 (B3)**; снимок каталога (ответ на `LIST_FILES`). `403` для неизвестного устройства; `400` при превышении числа записей |
| R16 | POST | `/rest/plugins/devicefiles/artifact/{number}/status` | `ArtifactStatusRequest` | пустое тело | **2026-11-16 (B3)**; отчёт устройства о судьбе артефакта (`READY`/`FAILED`). `403`, если артефакт принадлежит другому устройству |
| R22 | PUT | `/rest/plugins/deviceapps/list/{number}` | `AppInventoryRequest` | `{"recorded":<int>}` | **2026-12-02 (V41)**; снимок установленных приложений (ответ на `SCAN_APPS`), таблица `device_apps`. `403` для неизвестного устройства; `400` при превышении числа записей |
| R23 | POST | `/rest/plugins/devicemessages/public/{number}/ack` | `MessageAckRequest` (`commandId`, `messageId`, `status` = `DELIVERED`\|`READ`) | пусто | **2026-12-18 (Этап 1, V-миграций нет)**; подтверждение показа сообщения администратора. `403` — команда не найдена / не является сообщением / принадлежит другому устройству (номер берётся **из пути**). Нужно потому, что публикация push в брокер ≠ доставка: без подтверждения сервер считал бы сообщение недоставленным (см. §4.14) |

> **Важно (R3–R12):** контроллеры возвращают `ResponseEntity.ok().build()` — тело **пустое**,
> обработка ошибок выполняет `GlobalExceptionHandler`. Заголовки `X-Request-Signature`/
> `X-CPU-Arch` объявлены `required = false`, их реальную валидацию выполняет
> `HmacSignatureFilter` (см. §2.0).

**Заголовки запроса (клиент):**

| Заголовок | Обязательность | Смысл |
|---|---|---|
| `X-Signature` | при `QMDM_REQUIRE_SIGNATURE=true` | HMAC-SHA256 подпись запроса (Base64) |
| `X-Timestamp` | при `QMDM_REQUIRE_SIGNATURE=true` | Метка времени (epoch ms), окно 60 000 мс |
| `X-Request-Signature` | используется в sync/configuration | Подпись конфигурационного запроса (SHA-1, legacy) |
| `X-CPU-Arch` | используется в sync/configuration | Архитектура CPU (выбор версии APK) |

**Заголовок ответа:** `X-Response-Signature` — проверяется клиентом при `CHECK_SIGNATURE = true`.

`{number}` = device ID (IMEI / серийник / заданное значение).

### 3.1. Ключевые DTO контура устройств (`dto/hmdm/`)

**`DeviceEnrollOptions`** — параметры enrollment (поля только эти; `imei` читается сервисом
из body «как есть» через Jackson):

| Поле | Тип | Примечание |
|---|---|---|
| `customer` | `String` | — |
| `configuration` | `String` | — |
| `groups` | `List<String>` | **обе формы принимаются** (десериализатор `DeviceEnrollOptions.GroupPathListDeserializer`): JSON-массив — так шлют наши сборки клиента (`"groups":["My Company"]`), CSV-строка — историческая форма HMDM (`"groups":"Sales,Kiosks"`); элемент массива тоже может быть CSV. Пустые элементы отбрасываются, «ничего» → `null`. **Дефект 2026-12-21:** до исправления у свойства было три сеттера (`String[]`/`Set`/`String`), Jackson выбирал строковый, и массив от клиента давал **400 на enrollment** (`Cannot deserialize value of type java.lang.String from Array value`) — устройство не получало конфигурацию (а с ней и APN). Регрессия закрыта тестом `DeviceEnrollOptionsJsonTest` (8) |

**`ServerConfigResponse`** → `data: ServerConfig`. `ServerConfig` — конфигурация (полный список полей):

| Группа | Поля |
|---|---|
| Идентификация/текст | `newNumber`, `phone`, `imei`, `title`, `description`, `appName`, `vendor`, **`organizationName`** (V62) |
| Дизайн | `backgroundColor`, `textColor`, `backgroundImageUrl`, `lockScreenImageUrl`, `wallpaperChangeMode`, `iconSize`, `displayStatus` |
| Политики | `gps`, `bluetooth`, `wifi`, `mobileData`, `disableLocation`, `usbStorage`, `autoBrightness`, `brightness`, `manageTimeout`, `timeout`, `lockVolume`, `manageVolume`, `volume`, `passwordMode`, `lockStatusBar`, `lockSafeSettings`, `permissive`, `disableScreenshots`, `autostartForeground`, `showWifi`, `timeZone`, `allowedClasses`, `orientation` |
| Обновления | `systemUpdateType`, `systemUpdateFrom`, `systemUpdateTo`, `scheduleAppUpdate`, `appUpdateFrom`, `appUpdateTo`, `downloadUpdates`, `requestUpdates` |
| Киоск | `kioskMode`, `mainApp`, `kioskHome`, `kioskRecents`, `kioskNotifications`, `kioskSystemInfo`, `kioskKeyguard`, `kioskLockButtons`, `kioskScreenOn`, `kioskExit`, `runDefaultLauncher`, `restrictions`, **`keyguardDisabledFeatures`** (V60) |
| Действия/сброс | `factoryReset`, `reboot`, `lock`, `lockMessage`, `passwordReset` |
| Прочее | `pushOptions`, `keepaliveTime`, `newServerUrl`, `custom1`–`custom3`, **`apnOverrideEnabled`**, **`blockUnlistedApps`**, **`suspendHiddenApps`** (V59), **`uninstallUnlistedApps`** (V65), **`maxLocationAccuracyM`**, **`locationIntervalSec`**, **`locationMinDistanceM`**, **`gpsOnly`**, **`locationFreezeWhenStill`**, **`locationStillnessSeconds`**, **`suplEnabled`**, **`suplHost`**, **`suplPort`**, **`allowedIccid`**, **`lostMode`** (V66 — вложенный `LostModeConfig`: `enabled`, `message`, `contactPhone`, `contactEmail`; `null` — режим «Потеряно» не активен) |
| Коллекции | `applications: List<Application>`, `applicationSettings: List<ApplicationSetting>`, `files: List<RemoteFile>`, `actions: List<Action>`, **`apnSettings: List<ApnSettings>`** |

> **Мобильная сеть (APN, миграция V39).** `apnOverrideEnabled` включает применение точек
> доступа из `apnSettings` как **override APN** (`DevicePolicyManager.addOverrideApn`,
> Device Owner, **API 28+**); клиент игнорирует флаг на более старых устройствах.
> **`ApnSettings`** (контур устройства) = `entryName`, `apn`, `mcc`, `mnc`, `authType`
> (0 NONE, 1 PAP, 2 CHAP, 3 PAP_OR_CHAP), `user`, `password`, `proxyHost`, `proxyPort`,
> `mmsc`, `mmsProxyHost`, `mmsProxyPort`, `apnTypes` (битовая маска `TYPE_*`, 1 = default),
> `protocol`/`roamingProtocol` (0 IP, 1 IPV6, 2 IPV4V6), `networkTypeBitmask`
> (`null` = без ограничения), `carrierEnabled`, `mtuV4`/`mtuV6` (только API 33+ (Android 13)),
> `lastUpdate`. **`password` — учётные данные:** передаётся по подписанному каналу,
> в логи не попадает ни на сервере, ни на устройстве.

Константы `ServerConfig` (не сериализуются): `TITLE_*` (`none`/`deviceId`/`description`/`custom1..3`/
`imei`/`serialNumber`/`externalIp`), `DEFAULT_ICON_SIZE = 100`, `SYSTEM_UPDATE_*`
(`DEFAULT=0`, `INSTANT=1`, `SCHEDULE=2`, `MANUAL=3`), `PUSH_OPTIONS_*`
(`mqttWorker`/`mqttAlarm`/`polling`), `APP_PERMISSIONS_*` (`asklocation`/`denylocation`/`askall`).

**Вложенные DTO `ServerConfig`:**

| DTO | Поля |
|---|---|
| `Application` | `id`, `pkg`, `name`, `url`, `version`, `versionName`, `system`, `remove`, **`hidden`** (V57 — скрыть приложение под Device Owner), `code`, `type`, `runAfterInstall`, `runAtBoot`, `showIcon`, `useKiosk`, `icon`, `skipVersion`, `iconText`, `screenOrder`, `keyCode`, `intent`, `longTap`, `bottom`, `archType`, `checksum`, `size` |
| `ApplicationSetting` | `packageId`, `name`, `type` (int), `value`, `readOnly` (boolean), `lastUpdate` (long) |
| `RemoteFile` | `path`, `url`, `checksum`, `remove`, `lastUpdate` |
| `Action` | `action`, `categories`, `packageId`, `activity`, `schemes`, `hosts`, `mimeTypes` |

**`PushResponse`** → `data: List<PushMessage>`. `PushMessage` = `{ messageType: String, payload: String|null }`.

`messageType`, которые **фактически формирует сервер** (`DeviceService.toPushMessage`):

| `CommandType` сервера | `messageType` на устройстве | `payload` |
|---|---|---|
| `LOCK_DEVICE`, `UNLOCK_DEVICE`, `UPDATE_CONFIGURATION`, `INSTALL_APP`, `UPDATE_APP`, `GET_DEVICE_INFO` | `configUpdated` | `null` |
| `REBOOT` | `reboot` | `null` |
| `RESET_PASSWORD` | `passwordReset` | `null` (секрет не передаётся: устройство снимает экранный PIN через reset-token) |
| `WIPE_DEVICE` | `wipeData` | `null` (клиент подтверждает серверу, затем `DevicePolicyManager.wipeData(0)`; работает в Direct Boot) |
| `UNINSTALL_APP` | `uninstallApp` | `{"pkg":"<package>"}` (JSON-строка) |
| `ENABLE_KIOSK_MODE` | `enableKiosk` | `null` (**2026-11-27**) — клиент входит в COSU-режим; конфигурация не меняется |
| `DISABLE_KIOSK_MODE` | `disableKiosk` | `null` (**2026-11-27**) — клиент выходит из lock task |
| `SCAN_APPS` | `scanApps` | `null` (**2026-12-02, V41**) — устройство высылает снимок инвентаря приложений на `PUT /rest/plugins/deviceapps/list/{number}`; артефакт не создаётся |
| `SHOW_MESSAGE` | `message` | JSON `{commandId, messageId, from, title, text, severity, requireAck, expiresAt}` (**2026-12-18, Этап 1**) — сообщение администратора: устройство показывает текст пользователю и подтверждает показ на `POST /rest/plugins/devicemessages/public/{number}/ack`. Статус **не** ставится по факту публикации — команда остаётся `PENDING` до подтверждения (см. §4.14); неизвестные `severity` трактуются как `INFO` |
| `PLAY_SIREN` | `playSiren` | JSON `{"durationSec":<int>}` (**2026-12-30, V66**) — сирена режима «Потеряно»: громкий звук (канал тревоги, макс. громкость) для поиска устройства; длительность клампится `[5,600]`, дефолт 60 с. Работает в Direct Boot |
| `STOP_SIREN` | `stopSiren` | `null` (**2026-12-30, V66**) — остановить сирену (идемпотентно) |
| `CLEAR_LOST_MODE` | `lostModeChanged` | `null` (**2026-12-30, V66**) — режим «Потеряно» снят/включён: устройство перечитывает конфигурацию (в ней актуальный `lostMode`), Lost-экран закрывается/показывается. При снятии вручную используется `DELETE /api/devices/{deviceId}/lost-mode` (LM3) — push ускоряет доставку |
| прочие | **push не создаётся** (`log.warn("No HMDM push mapping for …")`) | — |

Константы типов `PushMessage` (полный список; часть — для совместимости с HMDM-клиентами):
`configUpdating`, `configUpdated`, `runApp`, `broadcast`, `uninstallApp`, `deleteFile`, `purgeDir`,
`deleteDir`, `permissiveMode`, `runCommand`, `reboot`, `exitKiosk`, `clearDownloadHistory`, `intent`,
`grantPermissions`, `adminPanel`, `clearAppData`. Администратор может отправить **любой** из них
через `/api/admin/push/send` (тип не валидируется на принадлежность списку).

**`RemoteLogConfigResponse`** → `data: List<RemoteLogRule>`:
`RemoteLogRule` = `{ name, enabled (Boolean), logLevel (Integer; default 3 при `null`), filter, packageId }`.
Берутся только активные правила: `loggingRuleRepository.findByConfigurationIdAndActiveTrue(configId)`.

> `RemoteLogConfig` (`packageId`, `logLevel`, `filter`) — вспомогательный DTO, в этом эндпоинте
> не используется (оставлен для совместимости).

**`RemoteLogItem`** — `timestamp` (long, ms), `logLevel` (int, 1..5), `packageId`, `message`;
`id` (`long`) — `@JsonIgnore`, на сервер не приходит.

**`DetailedInfo`** — снимок состояния (`ts` (long), `id` (`@JsonIgnore`)) + вложенные:

| Вложенный | Поля |
|---|---|
| `device` | `batteryLevel`, `batteryCharging`, `wifi`, `gps`, `ip`, `keyguard`, `ringVolume`, `mobileData`, `bluetooth`, `usbStorage`, `memoryTotal`, `memoryAvailable` |
| `wifi` | `rssi`, `ssid`, `security`, `state`, `ip`, `tx`, `rx` |
| `gps` | `state`, `provider`, `lat`, `lon`, `alt`, `speed`, `course` |
| `mobile` / `mobile2` | `rssi`, `carrier`, `number`, `imsi`, `data`, `ip`, `state`, `simState`, `tx`, `rx` |

**`DetailedInfoConfigResponse`** → `data: DetailedInfoConfig` = `{ sendData (Boolean), intervalMins (Integer) }`.
Значения берутся из конфигурации; `intervalMins` по умолчанию **15**.

**`LocationItem`** — точка геолокации. Поля: `lat` (Double), `lon` (Double), `timestamp` (Long).
**Важно (обратная совместимость):** Android-клиент сериализует `LocationTable.Location` с полем
**`ts`**, а не `timestamp`. DTO принимает **оба** имени через
`@JsonAlias({"ts"}) private Long timestamp;` + `@JsonIgnoreProperties(ignoreUnknown = true)`
(без этого `timestamp` приходил `null` и все точки отбрасывались валидацией — «saved 0»).


**`DeviceInfo`** (используется в R3/R10/R11/R12) — `model`, `manufacturer`, `apiLevel`,
`permissions: List<Integer>`, `applications: List<Application>`, `files: List<RemoteFile>`,
`deviceId`, `phone`, `imei`, `mdmMode`, `kioskMode`, `batteryLevel`, `batteryCharging`,
`androidVersion`, `factoryReset`, `location` (`{ts,lat,lon}`), `launcherType`, `launcherPackage`,
`defaultLauncher`, `iccid`, `imsi`, `phone2`, `imei2`, `iccid2`, `imsi2`, `cpu`, `serial`,
`custom1`–`custom3`, **`applicationSettings: List<ApplicationSetting>`** (с 2026-12-08),
**`gitCommit`** (2026-12-11: провенанс сборки клиента — короткий git-commit, нормализуется сервером
`DeviceService.sanitizeGitCommit`: hex 7..64 либо `unknown`, иначе `null`).

> **`applicationSettings` (обратная запись, техдолг №45).** Снимок фактических значений
> «Настроек приложений» (`<packageId>.<имя>`) на устройстве. Данные **недоверенные** — сервер
> нормализует их до сериализации: лимит 200 записей, шаблоны `packageId`/`name` (как в конфигурации),
> обрезка значения до 1024 символов, удаление управляющих символов, клампинг `lastUpdate`
> и дедупликация по ключу (`service/deviceinfo/DeviceReportedSettingsPolicy` + тесты).
> Хранится **внутри `devices.info`** (отдельной таблицы нет — снимок, а не история).
> Панель: секция «Настройки приложений (с устройства)» в информации об устройстве.
> **Остаток (закрыт 2026-12-16):** приоритет значений по `lastUpdate` — **№45.2** (D17, done);
> история изменений во времени — **№45.3** (таблица `device_app_settings_history`, миграция **V54**,
> маршрут **D18**, done). Журнал — **append-only**: строка пишется только при изменении значения
> (`service/deviceinfo/AppSettingsHistoryPolicy`: `FIRST_SEEN`/`CHANGED`/`REMOVED`), хранится
> в **отдельной таблице**, а не в `devices.info` (там — только текущий снимок).

**Не используются текущим контроллером** (оставлены в коде для совместимости/будущего):
`CommandRequest`, `DeviceConfigurationResponse`, `DeviceRegistrationRequest`, `ServerResponse`
(базовый), `RemoteLogConfig`.

### 3.1a. DTO удалённой поддержки (B3, `dto/artifact/`)

| DTO | Поля / примечание |
|---|---|
| `ArtifactDeclareRequest` | `kind` (`SCREENSHOT\|PULLED_FILE`, `@Pattern`), `originalName` (≤255, **только для отображения** — в путь хранилища не попадает), `mime` (≤128, фильтруется), `sizeBytes`, `sha256` (`@Pattern` 64 hex), **`artifactId`** (`Long`, опционально — идентификатор записи, созданной панелью; при наличии она переиспользуется), `commandId` (≤64, legacy-путь связки). Номер устройства берётся **из пути**, не из тела |
| `ArtifactDeclareResponse` | `artifactId` (Long), `uploadToken` (**секрет момента**: не логируется, в БД только его SHA-256), `expiresAt` (epoch ms), `expiresAtIso` |
| `ArtifactStatusRequest` | `status` (`READY\|FAILED`), `artifactId` (Long), `errorMessage` (≤512) |
| `FileEntryDto` | `name`, `path`, `directory`, `size`, `lastModified` (epoch ms), `readable`. Один DTO на оба направления (устройство → сервер и сервер → панель) |
| `FileListingRequest` | `path` (≤1024), `entries` (`@Size(max=2000)`), `truncated` |
| `DeviceArtifactDto` | `id`, `deviceId`, `kind`, `status`, `originalName`, `mime`, `sizeBytes`, `sha256`, `createdBy` (логин, без пароля), `errorMessage`, `downloadable`, **`downloadUrl`** (внутренний путь панели, `null` пока файла нет), `createdAt`, `uploadedAt`. **`storageKey` и хеш токена наружу НЕ отдаются** — раскладка хранилища не раскрывается |
| `DeviceFileListingDto` | `id`, `deviceId`, `path`, `entries`, `truncated`, `createdAt` |

> **Модели:** `model/DeviceArtifact` (статусы `PENDING|READY|FAILED`, типы `SCREENSHOT|PULLED_FILE`),
> `model/DeviceFileListing` (+ вложенный `FileEntry`). Файлы лежат в **отдельном** каталоге
> `/app/artifacts` (volume `artifacts_data`) — **не** в `/app/uploads`, потому что публичная
> раздача `/files/**` отдаёт всё содержимое uploads без авторизации.

---

## 3.2. MQTT — доставка push-команд (вне REST)

Дополнительный канал доставки команд (клиент подписывается в `PushNotificationMqttWrapper`).
Топики (реализация `mqtt/MqttPublisher`):

| Направление | Топик | Payload |
|---|---|---|
| backend → устройство (push) | `<deviceId>` (топик = сам deviceId) | `{"messageType":"<тип>","payload":<json|null>}` |
| backend → устройство (команда) | `qmdm/commands/<deviceId>` | команда |
| backend → устройство (статус) | `qmdm/status/<deviceId>` | статус |
| префикс тем | `qmdm/` (`qmdm.mqtt.topic-prefix`) | — |

- `payload` в push-сообщении передаётся **объектом** (парсится из строки), при пустом —
  `null` (fallback — строка `{"messageType":"…","payload":null}`).
- Набор `messageType` совпадает с REST-контуром (см. §3.1).
- Клиент после MQTT-уведомления вызывает `forceConfigUpdate()` и/или забирает очередь
  через REST (`GET /rest/notifications/device/{number}`) — MQTT здесь **триггер**, а не
  источник данных.

> **Транспорт — TLS (2026-12-25, техдолг №34, ADR-029).** Соединение клиент→брокер идёт
> по **`ssl://<host>:<MQTT_TLS_PORT>`** (наружный порт дефолт `31002`, внутри `8883`),
> сертификат — публичный wildcard `*.qrity.kz` (проверяется системным trust store устройства;
> раздача CA через G9 не требуется). Требует **Paho ≥ 1.2.5** на клиенте (в 1.2.0 не было
> проверки имени хоста при TLS).
> **Внешний plaintext-порт `31000` СНЯТ (Шаг 7, 2026-12-25):** оба тестовых устройства
> (`RF8N90KMN9J`, `RF8NA0A7SPB`) обновлены на `ssl://` и подключаются на порт `8883` (TLS);
> публикация `31000:1883` убрана из `docker-compose.yml`. **Внутренний** листенер `1883`
> оставлен: на нём работают backend (`tcp://mosquitto:1883`, доверенный docker-bridge)
> и healthcheck — наружу он не публикуется.
> Порт клиента — `BuildConfig.MQTT_TLS_PORT` (`QMDM_MQTT_TLS_PORT` в `local.properties`);
> сама схема `ssl://` задаётся в `PushNotificationMqttWrapper` (единая точка нормализации).

---

## 4. Контур веб-панели — `/api/**` (JWT + роли)

Аутентификация: `Authorization: Bearer <JWT>` (`security/JwtAuthenticationFilter`).
Роли: `ADMIN`, `OPERATOR`, `VIEWER` (`ROLE_*`), плюс authority `<resource>:<action>` из таблицы
`permissions` (миграция `V3__add_auth_tables.sql`): фактически используются `device:read`,
`device:write`, `device:delete`, `command:send`, `stats:read` (модель `User.getAuthorities()`
объединяет permissions + `ROLE_*`).

> В `SecurityConfig` правила по URL опираются на **роли** (`hasAnyRole(...)`, префикс
> `ROLE_` подставляется автоматически), а в контроллерах — `@PreAuthorize` на **authority**
> (`device:read`, `command:send`, …). Итог = пересечение обоих уровней.

### 4.1. Аутентификация — `AuthController` (`/api/auth`)

Доступ: `/api/auth/login` → `permitAll()` (`SecurityConfig`). Обработка ошибок — локально
(`try/catch` в контроллере, формат `{"error":"…"}`).

> **Эндпоинт `POST /api/auth/register` УДАЛЁН (2026-11-15).** Причины: (1) он был публичным
> (`permitAll()`), т.е. любой из интернета мог создать учётную запись в MDM-панели — недопустимо
> (`04-security-mdm.md` §6.2); (2) фактически не работал — `AuthService` искал несуществующую
> роль `ROLE_USER` → `400 "Default role not found"`; (3) не использовался — в UI панели формы
> регистрации нет, bootstrap-администратор создаётся `DataInitializer`.

| # | Метод | Путь | Запрос | Ответ | Коды |
|---|---|---|---|---|---|
| A1 | POST | `/api/auth/login` | `LoginRequest` | `LoginResponse` | `200`; неверные данные → `401 {"error":"Invalid username or password"}`; disabled/locked → `403`; прочее → `500` |
| A2 | POST | `/api/auth/refresh` | `RefreshRequest` | `TokenResponse` | **новое 2026-11-25**: продление сессии по refresh-токену (ротация). `200`; недействительный/просроченный/повторно использованный токен → `401 {"message":"Сессия истекла, войдите заново","status":"error"}`; отключённая учётка → `403` |
| A3 | POST | `/api/auth/logout` | `RefreshRequest` (опц.) | `204` | **новое 2026-11-25**: отзыв refresh-токена на сервере. Идемпотентно |
| A1′ | POST | `/api/auth/login` (**изменён, этап 2 TOTP**) | `LoginRequest` | `LoginResponse` (токены) **или** `TotpChallengeResponse` | **новое (этап 2)**: при включённом TOTP → `200 {"status":"TOTP_REQUIRED","challengeId":…,"expiresAt":…}` **без токенов**; при `ROLE_ADMIN` без TOTP и настроенном `QMDM_TOTP_ENC_KEY` → `200 {"status":"TOTP_SETUP_REQUIRED","setupToken":…,"expiresAt":…}`; иначе — прежний ответ (поле `status` отсутствует — аддитивно). Прочие коды без изменений |
| A4 | POST | `/api/auth/login/totp` | `TotpLoginRequest` | `LoginResponse` | **новое (этап 2)**: `200`; `401` — неверный код; `410` — challenge истёк/использован; `429` — 5 попыток исчерпаны; `503` — нет ключа шифрования |
| A5 | POST | `/api/auth/totp/setup` | `TotpSetupRequest` (`setupToken`) | `TotpSetupResponse` | **новое (этап 2)**: `200`; `410` — истёк/использован; `503` |
| A6 | POST | `/api/auth/totp/setup/confirm` | `TotpSetupConfirmRequest` | `TotpSetupConfirmResponse` (8 кодов восстановления — **один раз**) | **новое (этап 2)**: `200`; `400` — не подтверждено `savedRecoveryCodes`; `401` — неверный код; `410` |
| A7 | GET | `/api/auth/totp/status` | — | `TotpStatusResponse` | **новое (этап 2)**: `200` (аутентифицированный) |
| A8 | POST | `/api/auth/totp/disable` | `TotpCodeRequest` (`password`, `code`) | `TotpStatusResponse` | **новое (этап 2)**: `200`; `401` — код не принят; **`403` для `ROLE_ADMIN`** (обязательность 2FA, ADR-016 §6) |
| A9 | POST | `/api/auth/totp/rebind/start` | `TotpCodeRequest` | `TotpSetupResponse` | **новое (этап 2)**: смена секрета («перепривязать»); `200`; `401` |
| A10 | POST | `/api/auth/totp/recovery-codes` | `TotpCodeRequest` | `TotpRecoveryReissueResponse` | **новое (этап 2)**: перевыпуск кодов восстановления; `200`; `401`; `409` — 2FA не включена |
| A11 | POST | `/api/admin/users/{id}/totp/reset` | — | `UserDto` (`totpEnabled=false`) | **новое (этап 2)**: сброс 2FA пользователю **другим** `ROLE_ADMIN`; `200`; `400` — попытка сбросить себя; `404`; аудит `AUTH_TOTP_RESET` |

> **Этап 2 TOTP (2FA веб-панели) — в реализации по `memory-bank/plan-panel-totp-2fa.md`** (решения владельца —
> `adr-016-panel-totp-2fa.md` §6). **Форма маршрутов не удалялась и не переименовывалась**: A1′ — аддитивное
> расширение контракта, A4–A11 — новые пути. Снимок `backend/api/api-surface.txt` перегенерируется задачей
> `updateApiSnapshot`; дифф — **только добавления**. Секреты (`challengeId`, `setupToken`, коды) в аудит и логи
> не попадают; в БД — только SHA-256-хеши токенов и AES-256-GCM шифротекст секрета (`QMDM_TOTP_ENC_KEY`).

**`LoginRequest`** = `{ username, password }`.
**`LoginResponse`** = `{ token, refreshToken, username, email, roles: List<String> }`
(`refreshToken` добавлен 2026-11-25, аддитивно).
**`RefreshRequest`** = `{ refreshToken }`.
**`TokenResponse`** = `{ token, refreshToken, expiresAt (epoch ms) }`.

> **Refresh-токены (2026-11-25).** Access-токен — короткоживущий JWT (15 мин), refresh —
> опаковый секрет (30 дней). В БД (`refresh_tokens`, миграция **V35**) хранится **только
> SHA-256 хеша**; сравнение — constant-time; при каждом продлении — **ротация** (старый
> отзывается и ссылается на замену). Повторное предъявление отозванного токена трактуется
> как инцидент: **вся цепочка пользователя отзывается**, событие пишется в аудит
> (`AUTH_TOKEN_REUSE`). Секретов в DTO наружу сверх необходимого нет; токены не логируются.
> Разбор — `memory-bank/systemPatterns.md`, `04-security-mdm.md` §5.
> **Отзыв access-токена не мгновенен** (JWT stateless) — окно ограничено коротким TTL;
> отзыв refresh действует немедленно.

### 4.2. Устройства — `DeviceController` + `DeviceQrController` (`/api/devices`)

**`DeviceDTO`** (ответ): `id`, `deviceId`, `name`, `model`, `manufacturer`, `androidVersion`,
`apiLevel` (Integer), `status` (`PENDING|ACTIVE|SUSPENDED|RETIRED`), `lastSeen`, `enrolledAt`,
`groupId`, `properties: Map<String,String>`, `createdAt`, `updatedAt`, `configurationId`,
`info` (String/JSON), `detailedInfo` (String/JSON), `locked` (Boolean), `lockMessage` (String),
**`boundIccid`** (String — привязка к ICCID, V55), **`lostMode`** (Boolean), **`lostMessage`**,
**`lostContactPhone`**, **`lostContactEmail`**, **`lostActivatedAt`**, **`lostActivatedBy`**
(режим «Потеряно», V66 — бейдж «Потеряно» в списке и данные карточки).

> **Семантика `lastSeen` (2026-12-07).** «Последняя активность» = время **любого** обращения
> устройства к серверу (любой запрос контура `/rest/**` с идентификатором устройства в пути —
> локации, логи, опрос команд, отчёты, артефакты; плюс device/detailed info). Обновляется
> перехватчиком `config/DeviceActivityInterceptor` → `DeviceService.touchLastSeen` (массовый `UPDATE`
> `devices.last_seen`), поэтому отражает реальные обращения (локации идут ~1/мин), а не только
> 15-минутные периодические воркеры клиента. Сбой отметки запрос устройства не ломает.

**`DeviceRequest`** (запрос): `deviceId`, `name`, `model`, `manufacturer`, `groupId`,
`configurationId`, `groupName`, `configurationName`, `imei`, `serial`, `phone`.
(`groupName`/`configurationName` резолвятся в ID; значение `__none__` → снять привязку,
несуществующее имя → `400`.)

| # | Метод | Путь | Запрос | Ответ | Authority | Примечание |
|---|---|---|---|---|---|---|
| D1 | GET | `/api/devices` | query `groupId`, `configurationId`, `search`, **`includeDescendants`** (по умолч. `false`) | `List<DeviceDTO>` | `device:read` | `__none__` → без группы/конфигурации; `search` — LIKE по `name`/`deviceId`/`model`; **`includeDescendants=true`** — устройства узла **и всего его поддерева** (дерево групп, V37): по умолчанию поведение прежних версий — только конкретный узел |
| D2 | GET | `/api/devices/{id}` | — | `DeviceDTO` | `device:read` | `{id}` — **UUID**; нет → `400` |
| D3 | POST | `/api/devices` | `DeviceRequest` | `DeviceDTO` | `device:write` | пустой `deviceId` → `400`; дубликат → `409`; статус → `PENDING` |
| D4 | PUT | `/api/devices/{id}` | `DeviceRequest` | `DeviceDTO` | `device:write` | нет → `404` |
| D5 | DELETE | `/api/devices/{id}` | — | `204` | `device:delete` | нет → `404` |
| D6 | GET | `/api/devices/{deviceId}/commands` | — | `List<CommandDTO>` | `device:read` | `{deviceId}` — **deviceId**, не UUID |
| D6a | GET | `/api/devices/{deviceId}/commands/pending` | — | `List<CommandDTO>` | `device:read` | только `PENDING` |
| D7 | POST | `/api/devices/{deviceId}/commands` | `CommandDTO` | `202` (пусто) | `command:send` | опасные типы → требуется `ROLE_ADMIN` |
| D7a | POST | `/api/devices/{deviceId}/commands/{commandId}/ack` | `CommandResult` | `200` (пусто) | `device:write` | подтверждение команды |
| D8 | GET | `/api/devices/{deviceId}/configuration` | — | `ConfigurationResponse` | `device:read` | нет конфигурации → `400` |
| D9 | PATCH | `/api/devices/{deviceId}/configuration` | query `configurationId` | `200` (пусто) | `device:write` | конфигурация не найдена → `400` |
| D10 | PATCH | `/api/devices/{id}/group` | query `groupId` (optional) | `DeviceDTO` | `device:write` | `{id}` — UUID; без `groupId` → отвязать; неизвестная группа → `400`, устройство не найдено → `404`. **Дефект 2026-11-29 (исправлен):** привязка выполнялась в контроллере без транзакции → `save()` уходил в `merge` отсоединённой сущности с пустым `@Version` («detached entity … uninitialized version value 'null'»), плюс `devices.version = NULL` у импортированных строк ломало commit (`Versioning.increment`). Теперь логика в `DeviceService.assignGroup` (транзакция, валидация группы), а **V38** проставляет `version = 0` там, где было `NULL` |
| D11 | PATCH | `/api/devices/bulk/group` | `BulkGroupRequest` | `{"updated":<int>}` | `device:write` | **фактический путь** `/bulk/group` |
| D12 | POST | `/api/devices/import` | `List<DeviceRequest>` | `{"created","updated","skipped","errors":[]}` | `device:write` | upsert по `deviceId` |
| D13 | GET | `/api/devices/{deviceId}/qr-payload` | — | `{"payload","deviceId","serverUrl"}` | `device:read` | `DeviceQrController`; payload = JSON-строка `android.app.extra.PROVISIONING_*` |
| D14 | GET | `/api/devices/{deviceId}/locations` | query `page`,`size` | `Page<DeviceLocationDto>` | `device:read` | **2026-11-14**; пагинация (`size` ≤ 500), сортировка `ts DESC` |
| D15 | GET | `/api/devices/{deviceId}/locations/latest` | — | `DeviceLocationDto` / `204` | `device:read` | **2026-11-14**; последняя точка или `204 No Content`, если данных нет |
| D16 | GET | `/api/devices/{deviceId}/locations/track` | query `from`,`to` (**обязательны**, ISO-8601), `maxPoints` (по умолч. 1000) | `List<DeviceLocationDto>` | `device:read` | **2026-11-15**; трек для карты панели: фильтр по **`ts`** (время точки на устройстве), сортировка **`ts ASC`**; `400` при `from > to`, отсутствии границ или периоде шире **31 суток**; `maxPoints` клампится в **[2, 2000]**; при превышении — равномерное прореживание (первая и последняя точки сохраняются), жёсткий кап чтения **20 000** строк |
| D16a | GET | `/api/devices/{deviceId}/locations/track/snapped` | query `from`,`to` (**обязательны**, ISO-8601), `profile` (**опц.**, `driving`\|`walking`) | `SnappedTrackDto` | `device:read` | **2026-11-28**; привязка трека к дорогам (**представление**, не данные): тот же период и те же `400`, что у D16 (общий метод валидации). Привязка считается по **полному** треку (кап чтения 20 000), результат кэшируется (LRU 128 / TTL 5 мин). **Всегда `200`**: `source = SNAPPED` (участки + `confidence` + счётчики) либо `source = RAW` + `reason` (выключено в настройках / движок недоступен / дорога не найдена / меньше двух точек / **на дороги легла меньшая часть точек — доля ниже `MIN_MATCHED_FRACTION = 0.5`**) — 5xx не отдаётся, чтобы панель показывала исходный трек, а не «ошибку» |
| D17 | POST | `/api/devices/{deviceId}/app-settings/apply` | `ApplyReportedSettingRequest` (`packageId`, `name`) | `ConfigurationApplicationSettingResponse` | `device:write` (правило `POST /api/devices/**` — ADMIN/OPERATOR) | **2026-12-09 (техдолг №45.2, вариант C)**; администратор применяет значение «Настройки приложения», **сообщённое устройством**, в конфигурацию устройства. **Значения в теле запроса нет** — сервер берёт его из снимка `devices.info` (`DeviceReportedSettingsPolicy.find`), поэтому подсунуть произвольную строку из браузера нельзя. `200` — применено/создано (у новой строки `readOnly=false`); `404` — устройство не найдено **или** не сообщало эту настройку; `400` — нет конфигурации/`packageId`/`name` не прошли шаблон; **`409`** — строка конфигурации помечена `readOnly` (политику обойти нельзя). `lastUpdate` ставится **серверным «сейчас»** — после применения конфигурация побеждает клиентский merge. Аудит `UPDATE`/`CONFIGURATION` (без значения). **Запись меняет общую конфигурацию — затронет все её устройства** (предупреждение в UI) |
| D18 | GET | `/api/devices/{deviceId}/app-settings/history` | query `packageId` (опц.), `name` (опц.), `page` (0), `size` (50, ≤ 500) | `Page<AppSettingHistoryDto>` | `device:read` | **2026-12-16 (техдолг №45.3)**; история изменений «Настроек приложений» устройства — **append-only** журнал (таблица `device_app_settings_history`, миграция **V54**). `{deviceId}` — номер устройства. Сортировка `detectedAt DESC`; `size` клампится `[1,500]`; `404` — устройство не найдено (пустая страница — валидный ответ). Записи появляются только при изменении (`CHANGED`), появлении (`FIRST_SEEN`) или исчезновении (`REMOVED`) настройки; значения — недоверенные (рендер как текст), секретов нет. `AppSettingHistoryDto` (`dto/deviceinfo/`): `id`, `deviceId` (номер), `packageId`, `name`, `value`, `changeType`, `reportedAt`, `detectedAt` (ISO, без зоны) |
| D19 | POST, PUT, DELETE | `/api/devices/{deviceId}/sim-binding` | POST — без тела; PUT — `IccidBindingRequest` (`iccid`); DELETE — без тела | `DeviceDTO` | `device:write` | **2026-12-17 (V55, per-device SIM-блокировка)**; привязка устройства к ICCID: устройство работает только с «своей» SIM, при несовпадении текущего ICCID (слот 0/1) клиент блокирует экран (`ServerConfig.allowedIccid`). `POST` — привязать к ICCID, **сообщённому устройством** (снимок `devices.info`; значение из браузера не принимается); `PUT` — привязать к указанному ICCID/префиксу (совпадение «равно или начинается с», несколько значений через запятую; невалидно → `400`); `DELETE` — снять привязку (политика выключена). Формат: только цифры 4..32, дедупликация, лимит 20 значений; полный ICCID в аудит не пишется. `{deviceId}` — номер устройства; нет → `404` |
| D20 | GET | `/api/devices/{deviceId}/admin-password` | — | `DeviceAdminPasswordDto` | `device:write` | **2026-12-17**; производный пароль администратора клиента (клиентский `AdminPasswordManager.deriveDefault`: serial → IMEI → deviceId, последние 6 цифр) — показ в карточке устройства. Сервер повторяет алгоритм (`AdminPasswordPolicy`) и сообщает источник identity, признак `onlinePasswordSet` (задан ли пароль в конфигурации) и оговорки (`warning`); `effectiveSource` = `ONLINE`/`DERIVED`/`NONE`. `{deviceId}` — номер устройства; нет → `404`. **Значение — доступ к админ-панели устройства** (не секрет, но креденшел): выдача только `device:write` (VIEWER → `403`), аудит `EXPORT`/`DEVICE` (`details = {purpose:"admin-password"}`), **само значение в аудит и логи не пишется**. Контур устройств не затрагивается; форма маршрутов меняется **добавлением** |
| LM1 | GET | `/api/devices/{deviceId}/lost-mode` | — | `LostModeDto` | `device:read` | **2026-12-30 (V66, режим «Потеряно», анти-кража)**; текущее состояние режима устройства. `{deviceId}` — номер устройства; нет → `404`. Разбор — `memory-bank/adr-035-lost-mode.md` |
| LM2 | POST | `/api/devices/{deviceId}/lost-mode` | `LostModeRequest` (`@Valid`) | `LostModeDto` | **только `ROLE_ADMIN`** | **2026-12-30**; включение режима: устройство блокируется, показывает контакты для возврата и форсирует слежение (частые фиксы геолокации). **Опасная операция** (§3.1): `ROLE_ADMIN` + подтверждение в панели + аудит `LOST_MODE` (`details = {enabled, hasPhone, hasEmail}` — **без текста и контактов**). `400` — не указан ни один контакт (хотя бы телефон или e-mail); `403` — не ADMIN; `404` — устройства нет. Текст/контакты нормализуются `LostModePolicy` (управляющие символы, длины). Доставка durable (поле `ServerConfig.lostMode`) + push `lostModeChanged` после коммита |
| LM3 | DELETE | `/api/devices/{deviceId}/lost-mode` | — | `LostModeDto` | **только `ROLE_ADMIN`** | **2026-12-30**; снятие режима (устройство возвращается в штатный режим, Lost-экран закрывается, слежение становится обычным). **Идемпотентно** (снятие не-активного → `200`, `enabled=false`); `403` — не ADMIN; `404` — устройства нет. Аудит `LOST_MODE` (`enabled=false`) |


**`SnappedTrackDto`** (`dto/location/`, D16a): `source` (`SNAPPED`\|`RAW`), `profile`, `reason`
(при `RAW`), `confidence` (0..1, минимум по участкам), `matchedPoints`, `totalPoints`, `from`/`to`
(epoch ms), `runs: List<Run>`. **`Run`**: `coords` (`double[]` — пары **`[lon, lat]`**, порядок GeoJSON),
`speedKmh` (средняя скорость участка — раскраска линии), `confidence`. Секретов нет;
координаты только запрошенного устройства.

> **Семантика счётчиков (уточнено 2026-11-28 по прогону на стенде).**
> `matchedPoints` — **число точек трека**, которые удалось привязать, и оно **никогда не больше**
> `totalPoints`. Это не «вершины линии»: OSRM дробит геометрию на десятки вершин на один сегмент
> дороги, поэтому подсчёт по вершинам давал «привязано 692 из 181» — цифру, которой нельзя верить
> (дефект найден сквозным прогоном, исправлен в `OsrmMapMatchingService.mergeParts`).
> `confidence` — **информационный** показатель: OSRM занижает его на плотных треках
> (измерено на стенде: три редкие точки по ~480 м → **0.98**; плотный трек 40 точек по ~25 м →
> **0** при 36 привязанных; реальный трек устройства, 181 точка раз в минуту → **0** при 168
> привязанных и геометрии 502 + 190 вершин). Поэтому линию **не** отсекают по уверенности —
> критерий другой: `matchedPoints / totalPoints ≥ 0.5` (`LocationService.MIN_MATCHED_FRACTION`),
> иначе `RAW` с причиной «к дорогам привязано мало точек (N из M)». Панель показывает **долю
> привязанных точек**, а «оценку движка» — только когда она ненулевая.

> **Профиль: панель ↔ движок.** Запрос принимает семантический профиль
> (`driving`/`walking`), а в URL движка уходит **имя профиля датасета** (`car`/`foot`):
> оно задаётся при `osrm-extract` (`car.lua`/`foot.lua`), и опции `--profile` у
> `osrm-routed` не существует (проверено на образе). Перевод выполняет backend
> (`OsrmMapMatchingService.engineProfile`), неизвестное значение трактуется как «авто».
> Радиус привязки каждой точки берётся из её точности фикса (`accuracy`), зажатой в
> `[5, map.matching.max.radius.m]`.

> **Почему привязка — отдельный эндпоинт, а не параметр D16.** D16 отдаёт **данные** (точки как
> есть) и его форма менять нельзя (устройства и панель обновляются не одновременно). Привязка —
> вычисляемое представление с внешним движком (OSRM) и собственной деградацией (`RAW`), поэтому
> вынесена в отдельный маршрут: `api-surface.txt` меняется **только добавлением**.

**`DeviceLocationDto`** (`dto/location/`): `id` (Long), `deviceId`, `lat` (Double), `lon` (Double),
`ts` (Long, epoch millis на устройстве), **`accuracy`/`speed`/`bearing` (Double, nullable —
метаданные фикса, добавлены 2026-11-28, миграция **V36**; `accuracy` = радиус неточности в метрах,
`speed` = м/с от провайдера, `bearing` = курс 0..360)**,
`receivedAt` (ISO `OffsetDateTime`, время приёма сервером).

> **Метаданные фикса (Этап C, V36) — аддитивно и nullable.** Устройства обновляются не
> одновременно с сервером: старый APK полей не отправляет (R8 `LocationItem` принимает их
> как необязательные, `@JsonIgnoreProperties(ignoreUnknown = true)` работает и в обратную
> сторону), а новые могут не знать скорость/курс (отдельные флаги в `android.location.Location`).
> Значения — недоверенный ввод: `LocationService` отбрасывает мусор (`accuracy ≤ 0`, `> 10 км`,
> `NaN`; `speed < 0`, `> 250 м/с`), а `bearing` приводит к `[0, 360)`. Точка при этом
> **не отбрасывается** — неверные метаданные не делают измерение недействительным.
> Клиент сохраняет их в очередь (`locations.accuracy/speed/bearing`, `DatabaseHelper` v8).

> **Карта трека (D16):** в `DeviceLocationDto` фильтр идёт по `ts` (время точки на устройстве),
> а `receivedAt` используется только ретеншеном. Диапазон задаётся query-параметрами
> `from`/`to` (ISO-8601); фронтенд-тип `DeviceLocation` в `frontend/src/types/index.ts`
> соответствует DTO слово в слово.
>
> **Скоростной фильтр трека (2026-12-06).** Перед отдачей трек (D16 и вход D16a) отбрасывает
> точки, требующие нереальной средней скорости относительно последней **принятой** точки
> (порог `maxPlausibleSpeedMps` из **панели настроек** — §4.8b S11/S12 `/api/settings/locations`,
> по умолчанию `55` м/с ≈ 198 км/ч; `≤ 0` — фильтр отключён). Это **представление**: сырые
> точки в `device_locations` сохраняются (геозоны/аудит — по исходным данным). Убирает
> «телепорты» грубых сетевых фиксов на карте. Реализация — `service/location/TrackSpeedFilter`
> (чистая функция, покрыта тестами).

**`AuditLogDto`** (`dto/audit/`): `id` (Long), `userId`, `username`, `action`, `entityType`,
`entityId`, `details` (`Map<String,Object>`; **без секретов**), `ipAddress`, `createdAt` (ISO).

**`CommandDTO`** (запрос D7 / ответ D6): `id`, `deviceId`, `type` (`CommandType`),
`parameters: Map<String,Object>`, `status`, `result: Map<String,Object>`, `errorMessage`,
`sentAt`, `completedAt`, `createdAt`. Для запроса достаточно `{ "type": "...", "parameters": { } }`.

**`CommandResult`** (тело D7a): `commandId`, `status`, `result: Map<String,Object>`, `errorMessage`.

**`BulkGroupRequest`** (тело D11): `deviceIds: List<String>` (**UUID**, не deviceId),
`groupId` (`null` → отвязать).

**`CommandType` (`model/Command.java`)** — принимается в теле D7:

`INSTALL_APP`, `UNINSTALL_APP`, `UPDATE_APP`, `LOCK_DEVICE`, `UNLOCK_DEVICE`, `WIPE_DEVICE`,
`REBOOT`, `RESET_PASSWORD`, `UPDATE_CONFIGURATION`, `GET_DEVICE_INFO`, `CLEAR_APP_DATA`,
`ENABLE_KIOSK_MODE`, `DISABLE_KIOSK_MODE`, **`REQUEST_SCREENSHOT`**, **`LIST_FILES`**, **`PULL_FILE`**, **`SCAN_APPS`**,
`SHOW_MESSAGE`, **`PLAY_SIREN`**, **`STOP_SIREN`**, **`CLEAR_LOST_MODE`** (V66 — режим «Потеряно»: сирена и снятие режима; `WIPE_DEVICE`/`RESET_PASSWORD` переиспользуются для стирания/сброса пароля).

**Команды удалённой поддержки (B3.2)** — не меняют устройство, а «возвращают информацию».
Ответ приходит **не push-ом**, а артефактом (см. §3 R13–R16 / §4.8a), поэтому в
`parameters` команды сервер кладёт `artifactId` созданной записи (и `path` для файловых команд):

| Тип | Push `messageType` | `parameters` (формирует **сервер**) | Guard'ы перед отправкой |
|---|---|---|---|
| `REQUEST_SCREENSHOT` | `requestScreenshot` | `artifactId` | `apiLevel ≥ 30` (иначе **409**); `disableScreenshots = true` в конфигурации (иначе **403**); роль VIEWER (иначе **403**) |
| `LIST_FILES` | `listFiles` | `artifactId` (**отсутствует**), `path` | путь нормализуется, абсолютный, без `..`, в белом списке каталогов (иначе **400**) |
| `PULL_FILE` | `pullFile` | `artifactId`, `path` | то же, что `LIST_FILES` |

- Белый список каталогов (`RemoteSupportService.ALLOWED_PATH_PREFIXES`): `/sdcard/`,
  `/storage/emulated/0/`, `/storage/self/primary/`, `/mnt/sdcard/`, `/data/local/tmp/`.
  Принцип «по умолчанию запрещено» — перечислять запрещённые каталоги бессмысленно.
- Запись артефакта создаётся в статусе `PENDING` с `createdBy` = логин запросившего: панель
  видит «запрос ушёл, ответа нет» вместо тишины, и автор запроса сохраняется.
- Значения из тела запроса в `parameters` **не переносятся** как есть: путь проходит проверку
  и только затем попадает в команду (иначе клиент подсунул бы путь в обход списка).
- Аудит: `REMOTE_SUPPORT` / `ARTIFACT` (`entityId` = `deviceId`, `details`: `type`, `by`) —
  факт «администратор посмотрел экран устройства» читается в журнале однозначно
  (`04-security-mdm.md` §7).

**Связка «запрос панели ↔ ответ устройства» (обязательна к соблюдению, B3.3, 2026-11-16).**
Панель создаёт запись артефакта в статусе `PENDING` **при отправке команды**; её `id`
уходит устройству в `parameters.artifactId` → push-payload. Устройство обязано вернуть
этот `artifactId` в `ArtifactDeclareRequest` (R13), и тогда запись **переиспользуется**.

| Если связка нарушена | Последствие |
|---|---|
| Устройство не присылает `artifactId` | `declare` создаёт **вторую** запись, а исходная навсегда остаётся `PENDING` — в карточке виден вечный «ожидает устройство» |
| Создавать запись для `LIST_FILES` | в списке артефактов висел бы `PENDING`, который никто не закроет (ответ идёт в `device_file_listings`, а не артефактом). Поэтому для `LIST_FILES` запись **не создаётся**, `RemoteSupportService.prepareRequest` возвращает `null`, а `artifactId` в параметрах отсутствует |

Переиспользование безопасно: запись ищется по `id` **и** `deviceId` (номер из пути) **и**
только в статусе `PENDING`. Ни чужую запись «присвоить», ни подменить уже полученный
артефакт нельзя. `commandId` сохранён как legacy-путь связки (устройства обновляются не одновременно с сервером).

> **Клиент (`qurity-mdm-android`):** `FileAccessPolicy` (белый список + запрет `..` и
> управляющих символов), `ScreenshotCapture` (`takeScreenshot`, API ≥ 30, требует
> `android:canTakeScreenshot="true"`), `ArtifactUploadWorker` (declare → upload → status
> через WorkManager, primary → secondary), пропуск `/rest/artifacts/upload/` в
> `SignatureInterceptor` (тело бинарное). Детали — `activeContext.md` §0.0.57.

> **Почему `REQUEST_SCREENSHOT` — только API ≥ 30.** Тихий снимок делается через
> `AccessibilityService.takeScreenshot()` (появился в Android 11). `MediaProjection` (API 21+)
> требует диалога согласия с человеком у экрана, что для управляемого киоска
> неприемлемо, поэтому ветка 24–29 не реализуется.

**`CommandStatus`**: `PENDING`, `SENT`, `DELIVERED`, `COMPLETED`, `FAILED`, `EXPIRED`.

**Опасные (необратимые/блокирующие) команды — только `ROLE_ADMIN`** (проверка в `DeviceController.sendCommand`,
иначе `403 "Операция необратима и доступна только администратору"`):

| Тип | Требование | Аудит |
|---|---|---|
| `WIPE_DEVICE` | `ROLE_ADMIN` | `AUDIT: dangerous command … by <user>` (`log.warn`) |
| `RESET_PASSWORD` | `ROLE_ADMIN` | то же |
| `LOCK_DEVICE` | `ROLE_ADMIN` | то же |
| `CLEAR_APP_DATA` | `ROLE_ADMIN` | то же |

`CommandDTO.parameters` для этих команд **не содержит секретов** (пароль не передаётся:
устройство снимает экранный секрет через reset-token).

### 4.3. Конфигурации — `ConfigurationController` (`/api/configurations`)

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| C1 | GET | `/api/configurations` | — | `List<ConfigurationResponse>` | GET + `device:read` |
| C2 | GET | `/api/configurations/{id}` | — | `ConfigurationResponse` | GET + `device:read` |
| C3 | POST | `/api/configurations` | `ConfigurationRequest` (`@Valid`) | `ConfigurationResponse` | POST + `device:write` |
| C4 | PUT | `/api/configurations/{id}` | `ConfigurationRequest` (`@Valid`) | `ConfigurationResponse` | PUT + `device:write` |
| C5 | DELETE | `/api/configurations/{id}` | — | `204` | DELETE + `device:delete` (**роль ADMIN** по `SecurityConfig`) |
| C6 | POST | `/api/configurations/{id}/duplicate` | `DuplicateConfigurationRequest` (`name`, опц.) | `ConfigurationResponse` | POST + `device:write` | **Клонирование конфигурации** (создание независимой копии). Сервер **deep-copy** всех «плоских» настроек/политик и всех коллекций (приложения, настройки приложений, файлы, действия, правила логирования, APN, привязки CA) в одной транзакции — панель не собирает полную `ConfigurationRequest`, поэтому ни одно поле не теряется. **Привязанные устройства НЕ переносятся:** копия создаётся «пустой» (`devices.configuration_id` остаётся у источника); push `configUpdated` **не публикуется**. Имя: из запроса (нормализуется, ≤255) либо «&lt;имя источника&gt; (копия)». Миграций нет, контур `/rest/**` не меняется. Аудит `CREATE`/`CONFIGURATION` (`details = {name, sourceId}`), секреты (пароли/хеши) в аудит не попадают. `{id}` — не найден → `404`. Форма маршрутов меняется **добавлением** |

`ConfigurationRequest` и `ConfigurationResponse` содержат **одинаковый** набор полей;
`ConfigurationResponse` дополнительно: `id`, `createdAt`, `updatedAt`, а также
`applications: List<ApplicationInfo>` (в запросе — `List<ConfigurationApplicationRequest>`).

Дочерние коллекции (полная замена при обновлении):

| Коллекция | Request DTO | Response DTO |
|---|---|---|
| `applications` | `ConfigurationApplicationRequest` (`applicationId`, `remove`, `showIcon`, `sortOrder`, `keycode`, `bottom`, `longtap`, **`hidden`** (V57), `versionId`, **`runAfterInstall`**, **`runAtBoot`**, **`iconText`**, **`iconUrl`**) | `ApplicationInfo` (`id`, `packageName`, `name`, `version`, `versionCode`, `systemApp`, `showIcon`, **`hidden`** (V57), `runAfterInstall`, **`runAtBoot`**, `pkg`, `remove`, `sortOrder`, `action`, `keycode`, `bottom`, `longtap`, `applicationVersionId`, **`iconText`**, **`iconUrl`**) |
| `applicationSettings` | `ConfigurationApplicationSettingRequest` (`packageId`, `settingName`, `settingType`, `settingValue`, `readOnly`, `lastUpdate`) | `ConfigurationApplicationSettingResponse` (то же + `id`) |
| `files` | `ConfigurationFileRequest` (`devicePath`, `filePath`, `externalUrl`, `remove`, `checksum`, `lastUpdate`) | `ConfigurationFileResponse` (то же + `id`) |
| `actions` | `ConfigurationActionRequest` (`action`, `categories`, `packageId`, `activity`, `schemes`, `hosts`, `mimeTypes`) | `ConfigurationActionResponse` (то же + `id`) |
| `loggingRules` | `LoggingRuleRequest` (`id`, `name`, `active`, `logLevel`, `filter`, `packageId`) | `LoggingRuleResponse` (те же поля) |
| `apnSettings` (**V39**) | `ConfigurationApnRequest` (`entryName`, `apn`, `mcc`, `mnc`, `authType`, `user`, `password`, `proxyHost`, `proxyPort`, `mmsc`, `mmsProxyHost`, `mmsProxyPort`, `apnTypes`, `protocol`, `roamingProtocol`, `networkTypeBitmask`, `carrierEnabled`, `mtuV4`, `mtuV6`, `lastUpdate`) | `ConfigurationApnResponse` (то же + `id`) |

> **Настройки ярлыка и автозапуска — уровень КОНФИГУРАЦИИ (V51, 2026-12-13).** «Запуск после установки»,
> «Запуск при загрузке», «Показывать ярлык», своё **название ярлыка** и своя **картинка-иконка** задаются
> **для приложения внутри конфигурации**
> (`configuration_applications.run_after_install/run_at_boot/icon_text/icon_url`), а не в каталоге приложений:
> один и тот же APK используется в разных парках. Решение и отклонённые альтернативы —
> `memory-bank/adr-020-app-shortcut-per-config.md`, спецификация — `memory-bank/plan-app-shortcut-per-config.md`.
> В панели это раздел формы конфигурации **«Приложения и файлы»**; три одноимённых переключателя со страницы
> «Приложения» **перенесены** — каталог хранит их только как значение по умолчанию для связей, где настройка
> не задана (форма каталога их больше не редактирует).
> **Клиент правок не требует:** поля `runAfterInstall`/`runAtBoot`/`showIcon`/`icon`/`iconText` в
> `ServerConfig.applications[]` существуют давно (§3.1) — меняется только источник значений, поэтому
> **форма маршрутов не менялась** (`api-surface.txt` без диффа).
> **Приоритет значений:** `runAfterInstall`/`runAtBoot` — связь, при `NULL` — значение каталога (поведение уже
> сохранённых конфигураций не меняется); `iconText`/`iconUrl` — **только** связь (`NULL` = системные название
> и иконка; значения каталога намеренно не подставляются, иначе у развёрнутых устройств молча изменился бы
> вид ярлыков); `iconUrl` принимается только со схемой `http(s)` (`util/AppIconPolicy`, недоверенный ввод §2
> `04-security-mdm.md`), картинки загружаются существующим `POST /api/files/upload`.

> **Удаление приложения из конфигурации снимает его с устройств (ADR-023, 2026-12-15).** В редакторе
> «Приложения конфигурации» переключателя «Действие» (`install`/`remove`) больше нет: приложение в
> списке = «устанавливать». При сохранении сервер вычисляет приложения, бывшие в конфигурации и
> **отсутствующие в запросе**, и ставит каждому устройству этой конфигурации команду `UNINSTALL_APP`
> (push `uninstallApp`, §3.1, TTL 30 мин); системные приложения не снимаются. Операция **необратима**
> (потеря данных приложения — `04-security-mdm.md` §3.1): панель показывает подтверждение со списком,
> событие пишется в аудит (`SEND_COMMAND`/`COMMAND`). Поле `ConfigurationApplicationRequest.remove`
> сохранено для обратной совместимости (старая панель с `remove=true` работает как раньше), новая панель
> его не отправляет (сервер трактует `null` как `false`) — **форма маршрутов не менялась**
> (`api-surface.txt` без диффа, миграций нет). Разбор — `memory-bank/adr-023-config-app-removal.md`,
> спецификация — `memory-bank/plan-config-app-removal.md`.

Полный список «плоских» полей (общий для Request/Response): `name`, `description`,
`backgroundColor`, `textColor`, `backgroundImageUrl`, `lockScreenImageUrl`, `wallpaperChangeMode`,
`password`, `phone`, `imei`, `iconSize`, `title`, `displayStatus`, `gps`, `bluetooth`, `wifi`,
`mobileData`, `kioskMode`, `mainApp`, `lockStatusBar`, `systemUpdateType`, `systemUpdateFrom`,
`systemUpdateTo`, `scheduleAppUpdate`, `appUpdateFrom`, `appUpdateTo`, `downloadUpdates`,
`factoryReset`, `reboot`, `lock`, `lockMessage`, `passwordReset`, `pushOptions`, `keepaliveTime`,
`requestUpdates`, `disableLocation`, `appPermissions`, `usbStorage`, `autoBrightness`, `brightness`,
`manageTimeout`, `timeout`, `lockVolume`, `manageVolume`, `volume`, `passwordMode`, `timeZone`,
`allowedClasses`, `orientation`, `kioskHome`, `kioskRecents`, `kioskNotifications`, `kioskSystemInfo`,
`kioskKeyguard`, `kioskLockButtons`, `kioskScreenOn`, `restrictions`, `custom1`–`custom3`,
`runDefaultLauncher`, `newServerUrl`, `lockSafeSettings`, `permissive`, `kioskExit`,
`disableScreenshots`, `autostartForeground`, `showWifi`, `appName`, `vendor`, **`organizationName`** (V62),
`useDefaultDesign`,
`wifiSsid`, `wifiPassword`, `wifiSecurity`, `detailedInfoEnabled`, `detailedInfoIntervalMins`,
`detailedInfoRetentionDays`, **`apnOverrideEnabled`**, **`blockUnlistedApps`**,
**`suspendHiddenApps`** (V59,
**`bluetoothAllowedDevices`** (V43: строки `<метка>|<MAC>`), **`bluetoothEnforceAllowlist`** (V43),
**`adminTotpAllowed`** (V46).

> **Второй фактор (TOTP) админ-доступа клиента — только снятие (V46).** Поле `adminTotpAllowed`
> (дефолт `true` — «не мешать») даёт панели **односторонний** способ снять второй фактор с устройства
> при утере телефона администратора: при `false` клиент на синхронизации вызывает
> `AdminTotpManager.disable()` и пишет `Admin TOTP: disabled by server flag`. Панель **не может
> включить** второй фактор — секрет создаётся только на устройстве и панель его не получает
> (`memory-bank/adr-015-totp-stepup.md`, `memory-bank/plan-totp-killswitch.md`).
> Значение `null`/отсутствие поля трактуется как `true` в обоих контурах (mapper `boolOrTrue`,
> клиентская инициализация поля), поэтому старая панель второй фактор не снимает.
> **Форма маршрутов не меняется — `api-surface.txt` без диффа.**

> **`appPermissions` — два словаря (исправлено 2026-12-10).** Панель (`/api/**`) хранит и
> отдаёт значения своего выпадающего списка «Разрешения для других приложений»:
> `auto_all` | `auto_ask_location` | `auto_deny_location` | `ask_user`. Клиент
> (`/rest/**`, `ServerConfig`) понимает **другой** словарь: `asklocation` | `denylocation` |
> `askall`, а «выдать всё» кодирует **отсутствием** значения (`null`, документированный дефолт).
> Перевод выполняет backend на единственной точке сборки контура устройства —
> `com.qmdm.util.AppPermissionStrategy` (вызывается из `ServerConfigMapper`):
> `auto_all → null` («выдать всё»), `auto_ask_location → asklocation`,
> `auto_deny_location → denylocation`, `ask_user → askall`; значения, уже приведённые к словарю
> устройства (старая панель / импорт), проходят **как есть**. **Причина фикса:** раньше значение
> шло «как есть», ни одна ветка клиента (`Utils.autoGrantRequestedPermissions`) не совпадала, и
> стратегия **всегда** вырождалась в «выдать всё» — «Спрашивать пользователя» и
> «запрашивать/отклонять локацию» не действовали. Форма маршрутов не меняется (правка полей DTO).
> **Отдельно:** камера/микрофон (и геолокация — это «сенсорные» разрешения Android 12+) не
> выдаются, если у Device Owner не поднят `canAdminGrantSensorsPermissions` (решается на
> provisioning, не в конфигурации) — см. `01-android-client.md`.


> **Требования к паролю — значения `passwordMode` и G9-поля (уточнено 2026-12-08).**
> `passwordMode` принимает значения панели `none | present | simple | medium | strong`; клиент
> понимает и исторические алиасы `easy` (=simple) / `moderate` (=medium). `none` (и пустая строка)
> **снимает** требования (`PASSWORD_QUALITY_UNSPECIFIED`).
> Отображение в `DevicePolicyManager`: `present` → `SOMETHING`, `simple` → **`NUMERIC`**,
> `medium` → `ALPHANUMERIC`, `strong` → `COMPLEX`.
> Дополнительные поля `passwordMinLength`, `passwordExpirationDays`, `keyguardTimeoutSecs` (миграция
> **V32**) применяются **вместе с режимом, одним проходом**: единая точка — клиентский
> `Utils.applyPasswordPolicy(...)` (вызывается из `SecurityPolicyManager.applyAndReport`).
> **Пустое поле = снять требование** (на устройство уходит `0`), иначе прежнее значение оставалось бы
> действовать. Платформенное ограничение Android: `setPasswordMinimumLength` требует
> `passwordQuality >= NUMERIC`, а минимумы `numeric/letters/symbols` — `>= COMPLEX`. Поэтому
> `simple` выставляет **NUMERIC** (иначе «6 символов+» не применялись бы), а `present` (SOMETHING)
> длину задать не может — в панели поле «Мин. длина» для `none`/`present` **отключается** с
> пояснением. Значения актуальны для клиента ≥ сборки 2026-12-08 (проверено на устройстве:
> `simple` → `Password quality: 131072`, `minimumPasswordLength=6`).

> **Расписание обновлений приложений и системные обновления (уточнено 2026-12-08).**
> `scheduleAppUpdate` — **включатель** расписания: окно `appUpdateFrom`/`appUpdateTo` применяется клиентом
> **только при `scheduleAppUpdate = true`**. Раньше mapper принудительно отправлял `false`, а клиент решал по
> наличию окна — снятие тумблера в панели не отключало расписание (окно оставалось в БД).
> `systemUpdateType = 0` («По умолчанию») — **снятие** ранее заданной политики (`setSystemUpdatePolicy` с `null`);
> раньше вызов пропускался, и прежняя политика оставалась на устройстве.
> `downloadUpdates` / `displayStatus` присутствуют в контракте устройства, но **клиентом не
> используются** (полей нет в `launcher/json/ServerConfig`) и в панели не выведены — наследие HMDM.
> **`kioskScreenOn` — реализовано (2026-12-10).** Флаг «Держать экран включённым» в карточке
> «Режим киоска». Клиент применяет системную настройку `Settings.Global.STAY_ON_WHILE_PLUGGED_IN`
> под Device Owner (`Utils.setStayOnWhilePluggedIn` → `ScreenOnPolicy`, значение `7` = любой источник
> питания / `0` = снять); при выключенном флаге настройка **явно снимается** (`"0"`) — политика
> обратима. Device ID/поля не меняются, форма маршрутов не затрагивается. Разбор — `memory-bank/plan-screen-on.md`.


> **Запрет запуска приложений вне списка (V40, миграция `V40__configuration_block_unlisted_apps.sql`).**
> `blockUnlistedApps` (по умолчанию `false`) включает на устройстве «монитор foreground-приложения»:
> приложение, которого нет в `applications`, возвращает пользователя на лаунчер (вне режима киоска).
> Критичные пакеты (лаунчер, SystemUI, GSF, клавиатура, HOME, установщик/контроллер разрешений) не
> блокируются; механизм **реактивный** (ОС не даёт «allowlist запуска» вне lock task). Контракт
> аддитивный: поле DTO, `api-surface.txt` **не меняется** (форма маршрутов не затрагивается).

> **Ограничения экрана блокировки (V60, миграция `V60__configuration_keyguard_features.sql`).**
> Поле `keyguardDisabledFeatures` (nullable `VARCHAR(512)`, `NULL` — «не вмешиваться») — CSV имён
> каталога `service/security/KeyguardFeatureCatalog`, которые клиент превращает в битовую маску
> `DevicePolicyManager.setKeyguardDisabledFeatures`: `widgets_all` (1), `secure_camera` (2),
> `secure_notifications` (4), `unredacted_notifications` (8), `trust_agents` (16), `fingerprint` (32),
> `face` (128), `iris` (256), `biometrics` (416), `shortcuts_all` (512) — значения и уровни `minApi`
> взяты из `javap -constants` по `android.jar` и `platforms/android-36/data/api-versions.xml`.
> **Сознательно не входят:** `KEYGUARD_DISABLE_REMOTE_INPUT` (deprecated с API 33),
> `KEYGUARD_DISABLE_FEATURES_ALL` (вайлдкард), `KEYGUARD_DISABLE_FEATURES_NONE` (это «снять всё» —
> выражается пустым набором; политика **обратима**: пусто ⇒ маска `0`). Клиент применяет только
> записи с `minApi ≤ API устройства` и **проверяет результат чтением**
> (`getKeyguardDisabledFeatures`) → расхождение `WARN`; оговорка: сохранённая маска не гарантирует
> исполнение вендором (One UI часть битов может не поддерживать) — итог проверяется на устройстве.
> Контракт **аддитивный** (поле DTO), форма маршрутов не меняется, `api-surface.txt` без диффа.
> Спецификация — `memory-bank/plan-keyguard-features.md`.

> **Отключение (приостанов) скрытых приложений (V59, миграция `V59__configuration_suspend_hidden_apps.sql`).**
> Флаг `suspendHiddenApps` (nullable `BOOLEAN`, `NULL`/`false` — «только скрывать») включает режим
> «отключить по-настоящему»: приложения с отметкой «скрыть» (`Application.hidden`, V57) дополнительно
> приостанавливаются на устройстве (`DevicePolicyManager.setPackagesSuspended`). Отличие от скрытия:
> `setApplicationHidden` убирает иконку, но **не останавливает процессы** (bloatware продолжает работать
> в фоне) — приостанов останавливает, при этом приложение **остаётся установленным**, данные сохраняются.
> Набор — **ровно тот же**, что у скрытия (критичные пакеты не приостанавливаются: свой пакет, HOME,
> клавиатура, SystemUI, GSF, «Настройки», установщик, permission controller); политика **обратима**
> (снятие флага/отметки или удаление приложения из конфигурации снимает приостанов). Требуется Device Owner
> и клиент с поддержкой флага (APK от 2026-12-20): на более старых сборках приложения будут **только скрыты**
> (панель об этом предупреждает). Контракт **аддитивный**: одно поле DTO, `api-surface.txt` **не меняется**,
> форма маршрутов не затрагивается. Спецификация — `memory-bank/plan-suspend-hidden-apps.md`.

> **Удаление приложений вне списка конфигурации (V65, миграция `V65__configuration_uninstall_unlisted_apps.sql`).**
> Флаг `uninstallUnlistedApps` (nullable `BOOLEAN`, `NULL`/`false` — «не удалять», по умолчанию выключен)
> включает удаление приложений, которых нет в `applications` конфигурации. Два механизма:
> (1) **при назначении другой конфигурации** устройству сервер ставит команду `UNINSTALL_APP`
> (push `uninstallApp`, §3.1, TTL 30 мин) для приложений **старой** конфигурации, отсутствующих в новой;
> (2) **при синхронизации** клиент сам удаляет **сторонние** (не-системные) приложения, установленные
> вручную вне списка. Отличие от `blockUnlistedApps` (V40): тот **блокирует запуск** (возврат на лаунчер),
> а этот **удаляет** приложение. Системные и критичные пакеты (свой пакет, HOME-лаунчеры, клавиатура,
> SystemUI, GSF, «Настройки», установщик, permission controller) не удаляются никогда — инвариант
> обеспечивается на клиенте (`util/UninstallPolicy`, JVM-тесты) и на сервере, а не схемой БД. Требуется
> Device Owner. Операция **необратима** (`04-security-mdm.md` §3.1) — включается только явным выбором
> администратора. Контракт **аддитивный**: одно поле DTO, `api-surface.txt` **не меняется**, форма
> маршрутов не затрагивается. Спецификация — `memory-bank/plan-uninstall-unlisted-apps.md`.

> **Настройка APN (V39, миграция `V39__configuration_apn_settings.sql`).** Список точек
> доступа хранится в дочерней таблице `configuration_apns` и сохраняется **полной заменой**
> (как `files`/`actions`); элементы валидируются Bean Validation (`@Valid` +
> `@Size(max = 20)` на списке) и дополнительно нормализуются в `ConfigurationService`
> (диапазоны MCC/MNC, маски, порты, дедупликация по `entryName`). **`apnOverrideEnabled` —
> опасная политика:** неверная точка доступа может оборвать мобильную связь, поэтому тумблер
> выключен по умолчанию, а панель показывает предупреждение. Применение на устройстве —
> Device Owner, API 28+ (`ApnPolicyManager`, идемпотентно по подписи записи). **Пароль APN**
> — учётные данные: в логи не попадает (`04-security-mdm.md` §1.2).

> В `ConfigurationRequest` реально расставлена Bean-валидация на `mainApp`
> (`@Size(max=255)` + `@Pattern`) и на элементах `apnSettings` (`@Valid` + ограничения полей,
> V39); остальные поля валидирует сервис.

**`mainApp` — основное приложение киоска** (колонка `configurations.main_app`):

| Слой | Поле / поведение |
|---|---|
| `ConfigurationRequest.mainApp` | `String`, опционально; `@Size(max=255)` + `@Pattern` (`^$|^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$`) — пустая строка допустима, иначе packageId |
| `ConfigurationResponse.mainApp` | `String`, `null` если не задано |
| `ConfigurationService.sanitizeMainApp()` | trim → пустое в `null` → обрезка до 255 → проверка regex; при несоответствии — `null` + `log.warn` (без значения) |
| `dto/hmdm/ServerConfig.mainApp` | значение уходит устройству (`DeviceService`) |
| Клиент (`kz.qurity.mdm.launcher`) | при `kioskMode=true` и пустом `mainApp` **режим киоска не запускается** (лог «Kiosk mode disabled: please setup the main app!»). `kz.qurity.mdm.launcher` = киоск на самом лаунчере |

> **Ограничения устройства (`restrictions`, каталог).** Поле `restrictions` — CSV строковых
> имён `UserManager.DISALLOW_*` (напр. `no_config_wifi,no_install_apps`), применяется клиентом
> через `DevicePolicyManager.addUserRestriction`. Правила (2026-12-01):
> - **Канонизация и защита формата** выполняются на сервере
>   (`service/restriction/RestrictionCatalog`): обрезка, дедупликация, приведение известных
>   значений к каноническому виду; **невалидный формат ключа отбрасывается** (`log.warn` без
>   значения), а корректные значения вне каталога **сохраняются** (forward-compat для режима
>   «Дополнительно» в панели). Пустой результат → `null`.
> - **Каталог курирован под киоск/безопасность** (**49** значений; было 27 — расширено 2026-12-20;
>   группы «Сеть», «Приложения»,
>   «Учётные записи», «Устройство и сброс», «Приватность»). Панель
>   (`components/configuration/RestrictionSelector.tsx`) собирает CSV из каталога; **источник
>   истины — сервер** (клиентский список в `RestrictionSelector` зеркалит `RestrictionCatalog`).
> - **Значения и уровни `minApi` берутся из первоисточников, а не «по памяти»** (обязательно при
>   добавлении записи): строки — `javap -constants` по `android.jar` целевого API, уровни —
>   `platforms/android-<N>/data/api-versions.xml` (атрибут `since` у поля `android/os/UserManager`).
>   Так исправлены 13 неверных `minApi` (все были завышены) и закрыт дефект 2026-12-19 с тремя
>   недействующими значениями; тест-страж — `RestrictionCatalogTest.levelsMatchPlatformMetadata`.
> - **Каталог не содержит ключей, которые применяет клиент отдельными методами**
>   (`no_config_brightness`, `no_config_screen_timeout`, `no_adjust_volume`): иначе `RestrictionPolicy`
>   снимала бы ограничение, поставленное политикой яркости/тайм-аута/громкости, и наоборот —
>   состояния «мигали» бы при каждой синхронизации. Инвариант — тест
>   `keysOwnedByDedicatedClientMethodsAreExcluded`.
> - **Все записи управляются напрямую чекбоксами (V42).** Признак «управляется отдельной
>   настройкой» (`managedBySetting`) и бейдж в панели **удалены** вместе с дублирующей логикой:
>   тумблер «Блокировка USB диска» (`usbStorage`) **разделён** на два ограничения —
>   `no_physical_media` («Запретить физические носители (SD/USB)») и `no_usb_file_transfer`
>   («Запретить передачу файлов по USB»); `no_safe_boot` стал **управляемым** (раньше клиент
>   блокировал безопасный режим **безусловно** при старте, не считаясь с конфигурацией).
>   Эти ограничения — в группе «Устройство и сброс».
> - **`usbStorage` — ПРОИЗВОДНОЕ поле (V42).** Сервер выводит его из `restrictions` при
>   сохранении (`ConfigurationService` + `RestrictionCatalog.blocksUsbStorage`): `TRUE`, если
>   включено любое из `no_usb_file_transfer` / `no_physical_media`. Отдельного тумблера в
>   панели **нет**; значение `usbStorage` из тела запроса **игнорируется**. Поле сохранено в
>   контракте для обратной совместимости (старые APK читают его и применяют оба ограничения
>   парой) и для compliance (`ComplianceService` берёт из него `usbStorageBlocked`).
> - **Клиент применяет diff** (`util/RestrictionPolicy`): снимаются только ограничения, которых
>   больше нет в конфигурации; `no_install_apps`/`no_uninstall_apps` снимаются на время установки
>   приложений и возвращаются после. Раньше снимался **весь** набор и вешался заново — между
>   снятием и повторным применением защита была отключена.
> - **Безопасный режим** применяется отдельно и идемпотентно (`Utils.applySafeBootPolicy` из
>   `ConfigUpdater.updatePolicies()`): при снятой политике ограничение **явно снимается** — важно
>   для уже развёрнутых устройств, где оно «залипло» от прежнего безусловного наложения.
> - **Миграция `V42__split_usb_storage_restrictions.sql`** — только данные (без DDL): у
>   конфигураций с `usb_storage = TRUE` в `restrictions` дописаны `no_usb_file_transfer` и
>   `no_physical_media` (идемпотентно). `no_safe_boot` **намеренно не проставляется** — по
>   решению владельца по умолчанию выключено, включается администратором вручную.
> - **Инвариант значений каталога (дефект 2026-12-19).** Значение обязано быть **точно** равно строке
>   платформенной константы `UserManager.DISALLOW_*`: платформа проверяет ограничение по строке, и
>   «похожее» имя **молча не действует** (панель показывает галочку, эффекта на устройстве нет).
>   Три значения были ошибочны — `no_config_private_dns` → `disallow_config_private_dns` (API 29),
>   `no_apps_control` → `no_control_apps` (API 21), `no_camera` → `disallow_camera_toggle` (API 30);
>   исправлено, сохранённые данные приведены миграцией **`V58__fix_user_restriction_keys.sql`**
>   (`configurations.restrictions` + `device_profile_settings.value`), а «легаси»-написания от старых
>   панелей нормализуются (`RestrictionCatalog.LEGACY_ALIASES`). При добавлении нового ограничения —
>   сверять множества значений с `javap -constants` по `android.jar` целевого API
>   (разбор и доказательства — `memory-bank/plan-samsung-debloat.md` §10).

**Ошибки валидации панели:** `MethodArgumentNotValidException` → `400` c телом
`{"message":"<поле: сообщение; …>","status":"error"}` (обработчик `exception/GlobalExceptionHandler`),
без стектрейсов и внутренних деталей.

### 4.4. Логи устройства — `DeviceLogController` (`/api/device-logs`)

| # | Метод | Путь | Запрос | Ответ | Authority |
|---|---|---|---|---|---|
| L1 | GET | `/api/device-logs` | `DeviceLogFilter` (query) | `Page<DeviceLogEntryDto>` | `device:read` |
| L2 | GET | `/api/device-logs/{id}` | — | `DeviceLogEntryDto` / `404` | `device:read` |
| L3 | DELETE | `/api/device-logs/purge` | query `before` (ISO date-time) | `{"deleted":<int>}` | `device:write` |
| L4 | DELETE | `/api/device-logs/device/{deviceNumber}` | — | `{"deleted":<int>}` | `device:write` |
| L5 | GET | `/api/device-logs/levels` | — | `{"1":"ERROR","2":"WARN","3":"INFO","4":"DEBUG","5":"VERBOSE"}` | **любой аутентифицированный** (`@PreAuthorize` отсутствует → уходит в `.anyRequest().authenticated()`) |

> **Уточнение по L5 (приведено к коду 2026-11-17).** Ранее в этом реестре L5 был помечен
> как «публичный», но фактически он **не публичный**: у метода нет `@PreAuthorize`, а
> правила для `/api/device-logs/**` в `SecurityConfig` отсутствуют, поэтому запрос
> обрабатывает общее правило `.anyRequest().authenticated()`. Проверено на проде:
> `GET /api/device-logs/levels` без токена → **`401`** (а не 200; до 2026-11-25 было `403` —
> см. изменение кодов в §2.2). Эндпоинт доступен любому
> аутентифицированному пользователю панели (ADMIN/OPERATOR/VIEWER) — отдельного authority
> он не требует, так как это статический справочник кодов уровней логирования и отдельного
> смысла в ограничении по роли нет.
>
> Следствие: единственный **публичный** эндпоинт контура `/api/**` — `POST /api/auth/login`
> (`permitAll()` в `SecurityConfig`). Ожидание `200` для L5 без токена было **ошибочным**
> (попало в `temp/p0deploy/verify.sh` при выкатке P0-аудита). При правке
> `SecurityConfig`/`DeviceLogController` нужно сохранять это поведение либо обновить реестр.

**`DeviceLogEntryDto`**: `id` (Long), `deviceNumber`, `deviceId`, `timestamp` (Long, ms),
`logLevel` (Integer), `levelName` (вычисляется: `1=ERROR`, `2=WARN`, `3=INFO`, `4=DEBUG`,
`5=VERBOSE`), `packageId`, `message`, `receivedAt` (ISO).

**`DeviceLogFilter`** (query): `deviceNumber`, `deviceId`, `minLevel` (`>=`), `maxLevel` (`<=`),
`packageId`, `fromTs` (`>=`), `toTs` (`<=`), `search` (LIKE по `message`), `page` (по умолч. 0),
`size` (по умолч. 50), `sort` (по умолч. `timestamp,desc`).

> **Аудит (с 2026-11-16):** L3 и L4 (массовое удаление телеметрии) пишут `DELETE`/`DEVICE_LOG`
> (`details`: `scope`, `before`, `deleted`) — уничтожение следов работы устройства обязано быть
> восстановимо (`04-security-mdm.md` §7).

### 4.4a. Журнал аудита — `AuditController` (`/api/audit`)

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| AU1 | GET | `/api/audit` | query `username`, `action`, `entityType`, `entityId`, `from`, `to` (ISO date-time), `page`, `size` | `Page<AuditLogDto>` | **`ROLE_ADMIN`** (`SecurityConfig` `/api/audit/**` + `@PreAuthorize`) |

- `action`: `CREATE`, `UPDATE`, `DELETE`, `SEND_COMMAND`, `PUSH_SEND`, `DEVICE_CONFIRM`,
  `PASSWORD_RESET`, `UPLOAD`, `EXPORT` (константы `AuditService.ACTION_*`).
- `entityType`: `DEVICE`, `CONFIGURATION`, `GROUP`, `APPLICATION`, `COMMAND`, `PUSH`,
  `USER`, `SETTING`, `FILE`, `APPLICATION_VERSION`, `DEVICE_LOG`, `REPORT`, `GEOFENCE`, `ALERT`,
  `ARTIFACT`, `CERTIFICATE` (константы `AuditService.ENTITY_*`).
- Сортировка — `createdAt DESC`; `size` ≤ 500.
- **Секреты (пароли, токены, подписи) не записываются** (`04-security-mdm.md` §7).
- **Человекочитаемость (2026-11-24).** В `details` для объектов в обязательном порядке
  пишется **имя/логин** (`name`/`username`), а не только идентификатор: панель показывает
  администратору понятное название, а не UUID. Имя — **снимок на момент события**, поэтому
  запись остаётся читаемой и после удаления/переименования объекта
  (`04-security-mdm.md` §7: событие должно быть восстановимо). Это убирает и N+1-запросы
  при отображении журнала. `entityId` остаётся техническим ключом (ссылка на объект), но
  в UI он вторичен.

**Что пишется в аудит (фактические точки записи; DELETE-точки дополнены именем 2026-11-24):**

| Действие / сущность | Точка записи | `details` (без секретов) |
|---|---|---|
| `CREATE`/`UPDATE`/`DELETE` · `DEVICE` | `DeviceController` (+ `import` → `CREATE` с `import=true`; `PATCH .../group`, `bulk/group` → `UPDATE`) | `name`, `groupId`, `bulkGroup`, `count`, `import`/`created`/`updated`/`skipped` |
| `CREATE`/`UPDATE`/`DELETE` · `CONFIGURATION` | `ConfigurationController` | `name` |
| `UPDATE` · `CONFIGURATION` | `DeviceController.applyReportedAppSetting` (D17, №45.2) | **значение не пишется**: `packageId`, `name`, `appliedFrom=device` (факт «администратор перенёс значение устройства в конфигурацию» восстановим) |
| `CREATE`/`UPDATE`/`DELETE` · `GROUP`, `APPLICATION` | `GroupController`, `ApplicationController` | `name` |
| `CREATE`/`UPDATE`/`DELETE` · `APPLICATION_VERSION` | `ApplicationVersionController` (**2026-11-16**) | `applicationId`, `version`, `archType`, `versionCode` |
| `SEND_COMMAND` · `COMMAND` | `DeviceController.sendCommand` (опасные типы — только `ROLE_ADMIN`), `entityId` = `deviceId` | `type`, `deviceId`, `dangerous` |
| `DEVICE_CONFIRM` · `DEVICE` | `HmdmPublicApiController` (подтверждения factory reset / reboot / password reset), `entityId` = `{number}` | `confirmation` (`factory_reset`/`reboot`/`password_reset`) |
| `PUSH_SEND` · `PUSH` | `AdminPushController.send`, `entityId` = `null` | `target`, `messageType`, `sent` |
| `CREATE`/`UPDATE`/`PASSWORD_RESET`/`DELETE` · `USER` | `AdminUserController` | `username`, `enabled`, `roles`; у `PASSWORD_RESET` — `details = null` (пароль не пишется) |
| `UPDATE` · `SETTING` | `SettingsController.updateMap`, `entityId` = `null` | `describeMapSettings(...)` — несекретные параметры (URL тайлов, зум, атрибуция) |
| `UPLOAD`/`DELETE` · `FILE` | `FileUploadController` (**2026-11-16**) — в `entityId` **имя файла** | `url`, `subDir`, `size` |
| `DELETE` · `DEVICE_LOG` | `DeviceLogController.purge` (`entityId=null`) и `purgeDevice` (`entityId=deviceNumber`) (**2026-11-16**) | `scope`, `before`, `deleted` |
| `EXPORT` · `REPORT` | `ReportController` × 4 (**2026-11-16**), `entityId` = вид отчёта | `report`, `from`, `to`, `deviceNumber` |
| `CREATE`/`UPDATE`/`DELETE` · `GEOFENCE` | `GeofenceController` (**2026-11-16**, B2), `entityId` = ID зоны | `name` (только название); **DELETE также пишет `name`** (2026-11-24) |
| `DELETE` · `ALERT` | `AlertRetentionJob` (**2026-11-16**, B2) — ретеншен, `entityId = null` | `scope` (`retention`), `deleted` |
| `UPDATE` · `ALERT` | `AlertController.acknowledgeAll` (**2026-12-18**) — массовое подтверждение («подтвердить все», AL4), `entityId = null` | `scope` (`bulk`), `acknowledged` |
| `MESSAGE_SEND` · `MESSAGE` | `MessageController.send` (**2026-12-18**, Этап 1, §4.14) — рассылка сообщения на устройства, `entityId` = `messageId` | `target`, `recipients`, `severity`, `requireAck`, `textLength`, `truncated` — **без текста сообщения** |
| `EXPORT`/`DELETE` · `ARTIFACT` | `ArtifactController` — скачивание/удаление артефакта удалённой поддержки | `deviceId`, `kind` |
| `UPLOAD`/`DELETE` · `CERTIFICATE` | `CertificateController` — загрузка/удаление публичного CA (G9) | `name`, `subject` |
| `REMOTE_SESSION`/`REMOTE_SUPPORT` · `DEVICE`/`ARTIFACT` | `RemoteSessionController`, `DeviceController` — сессия удалённого управления и удалённая поддержка | `sessionId`, `phase`, `injectionAllowed`; `type`, `by` |

> Запись идёт через `AuditService.record(...)` — `REQUIRES_NEW` + `try/catch`: **сбой аудита
> не роняет бизнес-операцию**, а лишь пишет `log.warn`. `entity_id` ограничен 160 символами,
> поэтому в него попадают только короткие ключи (имя файла, вид отчёта, ID версии).

### 4.4b. Отчёты — `ReportController` (`/api/reports`)

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| RP1 | GET | `/api/reports/inventory` | — | `text/csv` (`inventory.csv`) | `device:read` |
| RP2 | GET | `/api/reports/commands` | `from`, `to` (ISO date-time) | `text/csv` (`commands.csv`) | `device:read` |
| RP3 | GET | `/api/reports/logs-summary` | `deviceNumber`, `from`, `to` | `text/csv` (`device-logs.csv`) | `device:read` |
| RP4 | GET | `/api/reports/audit` | `from`, `to` | `text/csv` (`audit.csv`) | **`ROLE_ADMIN`** |
| RP5 | GET | `/api/reports/messages` | — | `text/csv` (`messages.csv`) | **`ROLE_ADMIN`** (**2026-12-18**): история рассылок сообщений (Этап 2) — отправлено, отправитель, заголовок, **текст**, важность, требование подтверждения, цель, получателей/показано/прочитано/не доставлено, отменена. Содержит тексты объявлений, поэтому доступ — как у раздела «Сообщения»; правило `/api/reports/messages` в `SecurityConfig` стоит **выше** общего `/api/reports/**` (Spring применяет первое совпавшее), иначе `OPERATOR` получил бы тексты выгрузкой. Формат — общий `CsvReport` (UTF-8 + BOM, `;`, экранирование, нейтрализация формул Excel); аудит `EXPORT`/`REPORT` |

- Формат: **UTF-8 + BOM**, разделитель `;`, значения экранированы; защита от «инъекции формул»
  Excel (`=`,`+`,`-`,`@` в начале → префикс `'`).
- Верхний лимит строк — **10 000** (`ReportService.MAX_ROWS`); для логов выборка идёт через
  `DeviceLogService.exportForReport` (предел `MAX_EXPORT_ROWS = 20000`, кламп панели `size ≤ 500`
  **не применяется** — иначе отчёт молча обрезался бы).
- `Content-Disposition: attachment; filename=<...>.csv`.
- **Аудит (с 2026-11-16):** каждая выгрузка пишет `EXPORT`/`REPORT` (`entityId` = вид отчёта,
  `details`: `report`, `from`, `to`, `deviceNumber`) — отчёты содержат данные парка и сам журнал,
  факт выгрузки обязан быть восстановим. Данных отчёта и секретов в `details` нет.

### 4.5. Остальные разделы панели (фактические пути)

**Приложения — `ApplicationController` (`/api/applications`):**

| Метод | Путь | Запрос | Ответ | Доступ (`SecurityConfig` + `@PreAuthorize`) |
|---|---|---|---|---|
| GET | `/api/applications` | — | `List<ApplicationResponse>` | GET + `device:read` |
| GET | `/api/applications/{id}` | — | `ApplicationResponse` | GET + `device:read` |
| POST | `/api/applications` | `ApplicationRequest` | `ApplicationResponse` | POST + `device:write` |
| PUT | `/api/applications/{id}` | `ApplicationRequest` | `ApplicationResponse` | PUT + `device:write` |
| DELETE | `/api/applications/{id}` | — | `204` | DELETE + `device:write` |
| POST | `/api/applications/{id}/attach-to-configurations` | `List<ApplicationAttachmentRequest>` | `200` (пусто) | POST + `device:write` |
| GET | `/api/applications/{id}/attachments` | — | `List<ApplicationAttachmentResponse>` | GET + `device:read` |

`ApplicationRequest`/`ApplicationResponse`: `id`, `packageName`, `name`, `version`, `versionCode`,
`apkUrl`, `iconUrl`, `systemApp`, `showIcon`, `runAfterInstall`, `runAtBoot`, `archType`,
`signatureChecksum`; `ApplicationResponse` дополнительно `createdAt`, `updatedAt`.
`ApplicationAttachmentRequest`: `configurationId`, `action` (`install`|`remove`|`none`), `showIcon`,
`versionId`. `ApplicationAttachmentResponse`: `configurationId`, `configurationName`, `remove`,
`showIcon`, `applicationVersionId`.

> **`showIcon` в каталоге — наследуемое значение по умолчанию (2026-12-16).** Тумблер «Показать ярлык» из формы
> приложения **убран** вместе с остальными переключателями (ADR-020): настройка задаётся в конфигурации
> («Приложения и файлы»), а связь `configuration_applications.show_icon` всегда получает конкретное значение при
> сохранении конфигурации (`ConfigurationService` → `!Boolean.FALSE.equals(req.getShowIcon())`). Значение каталога
> применяется только как fallback, когда у связи `NULL` (`ConfigurationApplicationMapper`), то есть у конфигураций,
> сохранённых до V51. Поэтому столбец «Ярлык» из таблицы каталога **удалён** — он показывал нередактируемое и всегда
> переопределяемое значение. Поле в DTO/БД **сохранено** (обратная совместимость контура устройства).

**Версии приложений — `ApplicationVersionController` (`/api/applications/{appId}/versions`):**

| Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|
| GET | `/api/applications/{appId}/versions` | — | `List<ApplicationVersionResponse>` | GET + `device:read` |
| POST | `/api/applications/{appId}/versions` | `ApplicationVersionRequest` | `ApplicationVersionResponse` | POST + `device:write` |
| PUT | `/api/applications/{appId}/versions/{versionId}` | `ApplicationVersionRequest` | `ApplicationVersionResponse` | PUT + `device:write` |
| DELETE | `/api/applications/{appId}/versions/{versionId}` | — | `204` | DELETE + `device:write` |

`ApplicationVersionRequest`: `version`, `versionCode`, `url`, `archType`
(`universal|arm64|armeabi|x86|x86_64`), `checksum`, `fileSize`, `deprecated`.
`ApplicationVersionResponse`: `id` (**Long**), `applicationId`, `version`, `versionCode`, `url`,
`archType`, `checksum`, `fileSize`, `deprecated`, `createdAt`.

> **Аудит (с 2026-11-16):** POST/PUT/DELETE версий пишут `CREATE|UPDATE|DELETE`/`APPLICATION_VERSION`
> (версии APK = распространение кода на парк; `entityId` = ID версии, `details`: `applicationId`,
> `version`, `archType`, `versionCode`).

**Группы — дерево компаний и проектов — `GroupController` (`/api/groups`)** (2026-11-29):

> **Иерархия.** Колонка `device_groups.parent_id` (FK на себя) существует с V1, но приложение её
> не использовало; **V37** «включила» дерево: индекс по родителю, уникальность имени **в пределах
> родителя** (`ux_device_groups_parent_name (COALESCE(parent_id,''), lower(name))`), поле
> `default_configuration_id` и корень **`My Company`**. Существующие группы автоматически под корень
> **не переносятся** — это действие владельца в панели. **V38** дополнительно чинит
> `devices.version = NULL` (см. ниже).

| Метод | Путь | Запрос | Ответ | Доступ (`@PreAuthorize`) |
|---|---|---|---|---|
| GET | `/api/groups` | query `search` | `List<GroupDTO>` (плоский список — дерево строит панель) | `hasRole('ADMIN')` в `SecurityConfig` для мутаций; чтение — любой аутентифицированный |
| GET | `/api/groups/{id}` | — | `GroupDTO` (+ `children`) | чтение |
| POST | `/api/groups` | `GroupRequest` (`parentId` — родитель) | `GroupDTO` | **`hasRole('ADMIN')`** |
| PUT | `/api/groups/{id}` | `GroupRequest` (реквизиты; **родителя не меняет**) | `GroupDTO` | **`hasRole('ADMIN')`** |
| POST | `/api/groups/{id}/move` | `GroupMoveRequest` (`parentId`, `null` — в корень) | `GroupDTO` | **`hasRole('ADMIN')`** |
| DELETE | `/api/groups/{id}` | — | `204` | **`hasRole('ADMIN')`** |
| GET | `/api/groups/{id}/qr-payload` | query `configurationId` (**опц.**) | `QrPayloadDto` | `device:read` (**2026-12-20**): provisioning-QR развёртывания **для группы** — «чистое» устройство разворачивается сразу в узел. В `PROVISIONING_ADMIN_EXTRAS_BUNDLE` кладётся `kz.qurity.mdm.GROUP` (путь от корня) и, если конфигурация резолвится, `kz.qurity.mdm.CONFIG` (её имя); `kz.qurity.mdm.DEVICE_ID` **отсутствует** — код многоразовый (устройство сообщает свой номер, авто-создания нет). Приоритет конфигурации: явный `configurationId` → по умолчанию у узла → исторический дефолт; явно указанная несуществующая → `400`; нет APK DPC → `409`; группы нет → `404`. Сборка payload — общий `QrProvisioningService` (с device-QR). Панель использует **POST**-вариант; GET сохранён для совместимости (форма маршрута только **добавляется**) |
| POST | `/api/groups/{id}/qr-payload` | `QrPayloadRequest` (`configurationId`, `downloadLocation`, `signatureChecksum`, `wifiSsid`, `wifiPassword`, `wifiSecurity`, `deviceIdUse`, `extraBundle`, **`apn`**, **`allowDataRoaming`** — все опц.) | `QrPayloadDto` (+ фактические `downloadLocation`, `signatureChecksum`, `wifiSsid`, `wifiSecurity`, `deviceIdUse`, `extraKeys`, `ignoredExtraKeys`, **`apnNames`, `apnSource`**, **`allowDataRoaming`**) | `device:read` (**2026-12-21/22**, «генератор QR-кода»): тот же payload с переопределениями. `downloadLocation` (URL APK, только `http(s)`) и `signatureChecksum` (base64url) перекрывают значения из каталога/настроек; **Wi-Fi** (`wifiSsid`/`wifiPassword`/`wifiSecurity`) перекрывает Wi-Fi конфигурации. **`deviceIdUse`** — чем устройство считает свой ID (`serial` по умолчанию, `imei`). **`apn`** — точка доступа для применения **при развёртывании, до первой синхронизации**: уходит в QR **зашифрованной** (`kz.qurity.mdm.APN`, AES-256-GCM, `enc:v1:<base64url>`, ключ из контурного секрета; без секрета — открытый JSON); приоритет: `apn` из запроса → APN конфигурации (**только при `apnOverrideEnabled=true`**); ключ зарезервирован; **пароль в ответе не возвращается**. **`allowDataRoaming`** → `kz.qurity.mdm.DATA_ROAMING` (`"true"`) — **обязателен для SIM, где данные доступны только в роуминге** (сервер MDM доступен лишь через APN, а конфигурация приедет только по связи); пусто → берётся флаг выбранной конфигурации. `wifiPassword`/`apn.password` — **учётные данные**: в логи и аудит не пишутся (§1.2 `04-security-mdm.md`). `extraBundle` — дополнительные записи (ключи генератора — `BASE_URL`/`SECONDARY_BASE_URL`/`SERVER_PROJECT`/`DEVICE_ID`/`DEVICE_ID_USE`/`APN`/`DATA_ROAMING`/`GROUP`/`CONFIG`/`mdmServerUrl` — игнорируются, возвращаются в `ignoredExtraKeys`). **Handover:** после первой синхронизации владельцем APN и `wifi` становится конфигурация (QR-запись, не описанная в конфигурации, снимается) — `memory-bank/plan-qr-apn.md`, `plan-data-roaming-apn-crypto.md`. `400` — невалидные поля/несуществующая конфигурация; `409` — APK не найден |
| GET | `/api/groups/export` | — | `List<GroupRequest>` с `parentId`/`parentName` (attachment `groups.json`) | любой аутентифицированный |
| POST | `/api/groups/import` | `List<GroupRequest>` | `Map<String,Integer>` (`imported`/`updated`/`skipped`/**`unresolved`**) | **`hasRole('ADMIN')`** |

**`GroupDTO`**: `id`, `name`, `description`, `color`, **`parentId`**, **`parentName`**, **`path`**
(`["My Company","Sales Devices"]`), **`defaultConfigurationId`**, **`defaultConfigurationName`**,
`deviceCount` (устройств **в узле**), **`subtreeDeviceCount`** (в узле и всех подгруппах),
**`children`** (`[{id,name}]`), `createdAt`, `updatedAt`.
**`GroupRequest`**: + `parentId`, `parentName` (для импорта по имени), `defaultConfigurationId`.
**`GroupMoveRequest`**: `parentId` (структурная операция; отдельный DTO, чтобы «отсутствие поля»
в PUT не двигало узел).

**Правила и коды ошибок:** `409` — имя занято **в этом родителе** (в разных компаниях одинаковые
имена допустимы) или удаление узла, в котором есть подгруппы/устройства; `400` — неизвестный
родитель, перенос узла в себя/в своего потомка («Нельзя перенести узел внутрь собственного
потомка»), превышение `GroupTreePolicy.MAX_DEPTH = 10`; `404` — узла нет. Логика формы дерева —
чистая `service/group/GroupTreePolicy` (тесты `GroupTreePolicyTest` 9, `GroupServiceTest` 7).
Аудит: `CREATE/UPDATE/DELETE · GROUP`, в `details` — имя и **`from`→`to` именами** (человекочитаемость).

**Дерево-эндпоинтов и фильтров по родителю НЕТ намеренно:** узлов десятки, панель получает весь
список одним запросом и строит дерево сама.

**Файлы — `FileUploadController` (`/api/files`; раздача — `/files/**` → `permitAll()`):**

| Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|
| POST | `/api/files/upload` | multipart `file` | `FileUploadResponse` (`url`, `checksum`) | POST + `device:write` |
| POST | `/api/files/upload-apk` | multipart `file` | `FileUploadResponse` | POST + `device:write` |
| POST | `/api/files/upload-apk-info` | multipart `file` | `{url, checksum, fileSize, bundle, splitCount, signatureChecksum?, packageName?, name?, version?, versionCode?, archType?, iconUrl?}` | POST + `device:write` (**`@PreAuthorize` добавлен 2026-11-29**) |
| DELETE | `/api/files/delete` | `DeleteFileRequest` (`url`) | `200` (пусто) | DELETE + `device:write` (**`@PreAuthorize` добавлен 2026-11-29**) |

> **Split-пакеты приложений (APKS / XAPK / APKM), 2026-12-10.** `upload-apk-info` принимает и одиночный
> APK, и **ZIP-контейнер split-пакета** (bundletool/AAB, APKPure, APKMirror). Для контейнера метаданные
> (`packageName`/`name`/`version`/`versionCode`) и `signatureChecksum` берутся из его **base-APK**;
> признак контейнера определяется **по содержимому** (файл не разбирается как APK), поэтому
> переименованное расширение не мешает. Дополненные поля ответа: `bundle` (Boolean),
> `splitCount` (Integer), `archType` (String, best-effort из имён split-ов). Лимиты недоверенного
> ввода: ≤ 5000 записей, ≤ 4 ГиБ распакованных APK-частей, ≤ 1 МиБ на файл-манифест; небезопасные
> имена записей пропускаются (Zip Slip, `04-security-mdm.md` §2). Реализация —
> `com.qmdm.util.SplitApkBundle` + `service/ApkInspectionService`; клиент ставит такой пакет
> одной сессией `PackageInstaller` (`.clinerules/01-android-client.md` §2.27). Форма маршрута
> **не менялась** — `api-surface.txt` без диффа.

> **Launcher-иконка из APK (2026-12-27).** При загрузке APK через `/api/files/upload-apk-info`
> сервер извлекает **launcher-иконку** (`apk-parser` `getAllIcons()`: выбирается запись с
> максимальной плотностью, `isFile()==true`; adaptive-icon XML пропускается) и возвращает её
> публичный URL в поле ответа **`iconUrl`** (файл `*.png|jpg|webp` в `uploads/apk/`). Ограничения
> недоверенного APK: размер иконки ≤ 256 КБ, тип подтверждается **magic bytes**; при неудаче —
> `iconUrl` отсутствует, **загрузка APK не падает**. Панель сохраняет `iconUrl` в каталог
> (`Application.iconUrl`, R5) — он применяется ко **всем** конфигурациям и питает «живой
> предпросмотр экрана». Форма маршрута **не менялась** — `api-surface.txt` без диффа (только
> аддитивное поле ответа). Разбор — `memory-bank/plan-config-preview-icons-floating.md`.
>
> ⚠️ **Обязательно к соблюдению (дефект 2026-12-28).** У APK с **adaptive-icon**
> (`res/mipmap-anydpi-v21/ic_launcher.xml`) `getAllIcons()` возвращает и PNG-записи, **и XML-запись**,
> причём обращение к XML-записи (`isFile()`/`getData()`) **бросает исключение**. Поэтому обход
> списка обязан проверять **каждую** запись в **своём** `try/catch`: общий `try` вокруг цикла
> приводит к тому, что одна сбойная запись обнуляет извлечение иконки целиком (иконки нет, хотя
> PNG в APK есть — так и было с `kz.gamma.certexvpn`). Эталон — `ApkInspectionService.readIcon()`.


> **Checksum файлов — SHA-256 (2026-11-29).** `FileUploadResponse.checksum` и
> `ConfigurationFileRequest.checksum` содержат **SHA-256** (64 hex, нижний регистр); ранее — MD5
> (32 hex). Клиент (`CryptoUtils.matchesChecksum`) принимает **оба** формата, выбирая алгоритм по
> длине значения, поэтому старые конфигурации миграции не требуют. Пароль конфигурации
> (`configurations.password`) — тоже SHA-256 (верхний регистр); MD5-значения принимаются
> (`CryptoHelper.matchesPasswordHash`, `ConfigurationService`).

> **Защита пути загрузки (2026-11-29).** Имя файла на диске **не выводится** из
> `getOriginalFilename()`: используется `util/SafeFileNamePolicy` (UUID + расширение,
> прошедшее проверку `\.[A-Za-z0-9]{1,10}`), а итоговый путь сверяется на принадлежность
> каталогу загрузки (`normalize()` + `startsWith`). До этого расширение бралось «как всё
> после последней точки», и через `../` можно было записать файл за пределы `uploads`
> (CWE-23, находка semgrep `tainted-file-path`). Разбор — `memory-bank/adr-009-appsec-hardening.md`.

> **Аудит (с 2026-11-16):** все три POST (включая `upload-apk-info`) пишут `UPLOAD`/`FILE`,
> `delete` — `DELETE`/`FILE`. В `entityId` — **имя файла** (≤ 160 симв., колонка `entity_id`
> ограничена), в `details` — `url`, `subDir`, `size`. Загрузка APK — распространение кода на парк,
> событие бесследным быть не должно.

**Push-сообщения — `AdminPushController` (`/api/admin/push`):**

| Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|
| GET | `/api/admin/push/history` | query `page`,`size`,`deviceId`,`pushType`,`payload`,`status`,`dateFrom`,`dateTo` (ISO DATE) | `Page<PushHistoryDto>` | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` + `/api/admin/**` → `hasRole('ADMIN')` |
| POST | `/api/admin/push/send` | `AdminPushRequest` | `{"sent":<int>}` | `hasRole('ADMIN')` |

`AdminPushRequest`: `target` (`DEVICE|CONFIGURATION|GROUP|ALL`), `deviceId`, `configurationId`,
`groupId`, `messageType`, `payload`. `PushHistoryDto`: `id` (Long), `deviceId`, `pushType`,
`payload`, `status` (`PENDING|SENT|FAILED`), `errorMessage`, `createdAt`, `sentAt`.

**Статистика — `StatsController` (`/api/stats`):**

| Метод | Путь | Ответ | Доступ |
|---|---|---|---|
| GET | `/api/stats/dashboard` | `DashboardStatsDTO` | `stats:read` + `/api/stats/**` → любой из 3 ролей |
| GET | `/api/stats/whoami` | `{name, authorities: string[], authenticated}` | только аутентификация |
| GET | `/api/stats/timeseries` | `TimeseriesResponseDto` | `stats:read` + `/api/stats/**` → любой из 3 ролей |
| GET | `/api/stats/mqtt` | `MqttStatusDto` | `stats:read` + `/api/stats/**` → любой из 3 ролей |
| GET | `/api/stats/servers` | `ServersStatusDto` | `stats:read` + `/api/stats/**` → любой из 3 ролей (**2026-12-06**, дашборд → «Инфраструктура») |

> **`ServersStatusDto`** (`dto/stats/`, дашборд «Инфраструктура», 2026-12-06): `source`
> (`native`\|`prometheus`), `capturedAt` (ISO, стенное время), `host` (`cpuUsagePct`, `cpuCores`,
> `loadAvg1m`, `ramUsedBytes`/`ramTotalBytes`/`ramUsagePct`, `disks: [{label, mount, usedBytes,
> totalBytes, usagePct}]`), `jvm` (`heapUsedBytes`/`heapMaxBytes`/`heapUsagePct`, `threads`,
> `uptimeSeconds`), `services: [{name, up, latencyMs, detail}]`, `warnings: string[]`.
> Источник — **локальные метрики JVM/OS** backend (`OperatingSystemMXBean`/`FileStore` + Actuator
> `HealthIndicator` (db/redis/diskSpace/ping/rabbit) + `MqttHealthService`); **Prometheus не нужен**
> (профиль `monitoring` на проде не поднят). Значения `-1` = метрика недоступна. Секретов/строк
> подключения/произвольных путей в ответе нет (04-security-mdm.md §7). Проверки кэшируются (TTL 10 c).
> `services[].name`: `db`, `redis`, `rabbit`, `diskSpace`, `ping`, `mqtt`. Пороги предупреждений: диск/CPU/RAM ≥ 80/90/90 %.

> **Состояние MQTT-канала публикации (F2, добавлено 2026-12-03).** `MqttStatusDto`: `healthy`
> (Boolean — последняя публикация/проба удалась), `lastSuccessAt`/`lastFailureAt`
> (`OffsetDateTime`, nullable), `lastError` (String, ≤200 симв. — **корень** причины, напр.
> `MqttException: Connection Refused: not authorised`), `consecutiveFailures` (int).
> **Секретов нет.** Зачем: без MQTT сервер не может опубликовать ни одного push — команды
> доставляются только 15-минутным опросом устройства, а удалённое управление не стартует
> (см. §4.10). Прод-инцидент 2026-12-03: 186 отказов за 2 ч (брокер отвечал `not authorised`),
> а панель молчала. Проба канала — раз в `qmdm.mqtt.health-interval-ms` (60 с) в служебный
> топик `qmdm/healthcheck/backend`. Панель показывает баннер `MqttStatusBanner` на главной и в
> карточке устройства.

`DashboardStatsDTO`: `totalDevices`, `activeDevices`, `pendingDevices`, `suspendedDevices`,
`retiredDevices`, `recentCommands`, `failedCommands` (**все — `long`**).

**Аналитика таймсерий (G13, добавлено 2026-11-23).** `GET /api/stats/timeseries?range=24h|7d|30d|90d`
(по умолчанию `7d`; неизвестное значение сервис приводит к `7d`).

`TimeseriesResponseDto`: `range`, `interval` (`HOUR` для `24h`, иначе `DAY`), `from`, `to`
(ISO без зоны), `points: List<TimeseriesPointDto>`, `totals` (`logs`, `commands`,
`failedCommands`, `enrollments`). `TimeseriesPointDto`: `bucket` (ISO без зоны), `logs`,
`commands`, `failedCommands`, `enrollments`.

- **Источники — только «стеночные» колонки** (`device_log.received_at`, `commands.created_at`,
  `devices.enrolled_at` = `TIMESTAMP WITHOUT TIME ZONE`): бакет совпадает со стенным временем
  сервера (§1.4). Источники с абсолютным временем (`device_locations`, `device_detailed_info.ts`
  — `TIMESTAMPTZ`) **намеренно не подмешиваются**: бакетирование требовало бы знания зоны.
- **Ряд непрерывен**: пустые бакеты заполняются нулями (разрыв = простой, а не «нет данных»).
- **Агрегация — в SQL** (`date_trunc` + `to_char`, native-запросы, ≤ 3 запроса на вызов).

**QR-код развёртывания** — входит в `DeviceQrController` (`/api/devices`, см. D13), **не отдельный путь**.

**Обязательный формат QR-payload (дефект №42, найдено 2026-11-24 на заводском сбросе телефона).**

`PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME` мастер настройки разбирает через
`StoreUtils.stringToComponentName` (AOSP ManagedProvisioning): `str.indexOf('/')`, и **при
отсутствии слэша возвращается `null`**. Затем `ProvisioningParams.validateFields()` требует
непустого `deviceAdminComponentName` **или** `deviceAdminPackageName` и бросает
`IllegalArgumentException`. Симптом на устройстве — общее **«Не удалось настроить устройство»**,
и запроса к серверу **не происходит вообще** (в логах backend `/rest/public/sync/configuration/**`
отсутствует).

| Поле payload | Обязательная форма | Пример |
|---|---|---|
| `PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME` | **flattened** `package/class` | `kz.qurity.mdm.launcher/kz.qurity.mdm.launcher.AdminReceiver` |
| `PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME` | имя пакета (страховка, идёт вместе) | `kz.qurity.mdm.launcher` |
| `PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM` | base64url SHA-256 подписи; padding **не обязателен** | `yKLpvM9ZfC-…` (43 симв.) |

- Эталон Google (`googlesamples/android-testdpc`): `"com.afwsamples.testdpc/com.afwsamples.testdpc.DeviceAdminReceiver"`.
- Если заданы оба поля, AOSP использует **компонент** (`inferDeviceAdminComponentName`), пакет —
  лишь fallback. Поэтому `PACKAGE_NAME` безопасен и служит страховкой.
- `DeviceQrController.resolveComponentName` нормализует любой ввод (`pkg.Class`, `pkg/pkg.Class`,
  `pkg/.Class`) в flattened-форму. Регрессия закрыта тестами `DeviceQrControllerTest` (**9**).

> **Диагностический признак:** отказ QR **до** первого сетевого запроса — это синтаксис payload.
> Смотреть формат `PROVISIONING_*`-полей, а не логи сервера (их при таком отказе нет).

### 4.6. Живое обновление панели — `EventStreamController` (`/api/events`)

**Новое 2026-11-15** (Sprint 7). Заменяет поллинг: панель держит одно SSE-соединение
и получает «сигналы» об изменениях, после чего инвалидирует кэши React Query
(данные по-прежнему берутся обычным REST — см. §4.1–4.5). Реализация:
`com.qmdm.event.*`; решение и отклонённые варианты — `memory-bank/adr-002-live-updates-sse.md`.

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| E1 | POST | `/api/events/ticket` | — (JWT в заголовке) | `{"ticket":"<43 симв.>","expiresAt":<epoch ms>,"expiresAtIso":"<ISO>"}` | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` |
| E2 | GET | `/api/events/stream?ticket=<ticket>` | query `ticket` (одноразовый) **или** заголовок `Authorization: Bearer <JWT>` | `text/event-stream` (SSE) | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` + фильтрация событий по authority |

**Формат SSE-событий:**

| `event:` | `data:` | Смысл |
|---|---|---|
| `ready` | `{"user":"<login>","serverTime":<epoch ms>}` | Подтверждение подписки (фронт включает индикатор «Live») |
| `domain-event` | `{"id":<seq>,"type":"<тип>","entityId"?,"deviceId"?,"meta"?,"ts":<epoch ms>}` | Доменное событие |

**Типы `type` и аудитория** (`com.qmdm.event.DomainEvent`):

| `type` | Триггер | Кому видно |
|---|---|---|
| `device.updated` | enrollment, `POST /rest/public/sync/info`, detailed info, lock/unlock, `PATCH .../configuration`, `PATCH .../group` | все роли |
| `command.status` | `POST /api/devices/{deviceId}/commands`, MQTT-publish, забор устройством (R4/R4a), `POST .../commands/{id}/ack` | все роли |
| `log.created` | `POST /rest/plugins/devicelog/log/list/{number}` | все роли |
| `location.created` | `PUT /rest/plugins/devicelocations/public/update/{number}` | все роли |
| `push.created` (`meta.sent`) | `POST /api/admin/push/send` | **ADMIN, OPERATOR** |
| `audit.created` (`meta.entityType`) | любая запись `AuditService.record(...)` | **только ADMIN** |
| `alert.created` (`meta.alertId`, `meta.alertType`) | `AlertService.create(...)` — переход границы геозоны (B2) | все роли |
| `file.listing` | `PUT /rest/plugins/devicefiles/list/{number}` (R15) — снимок каталога (ответ на `LIST_FILES`); панель обновляет «Содержимое каталога» без F5 | **ADMIN, OPERATOR** |

**Безопасность (обязательно к соблюдению):**

1. **JWT не передаётся в query** — только одноразовый тикет (`POST /api/events/ticket`,
   `SecureRandom`, TTL 30 000 мс, сжигается при подключении; `EventTicketAuthenticationFilter`
   работает исключительно для `/api/events/stream`). При наличии заголовка `Authorization`
   тикет не расходуется (обычный JWT-путь).
2. **Событие — «сигнал», а не данные:** тело сущности, пароли, токены, подписи в поток не попадают
   (`04-security-mdm.md` §1.2, §7). Тело данных запрашивается обычным REST — там же права.
3. **Фильтрация по authority** — см. таблицу выше (`DomainEvent.visibleTo`).
4. **DoS-защита:** лимит `qmdm.events.max-connections-per-user` соединений (по умолчанию 5),
   heartbeat `qmdm.events.heartbeat-ms` (25 000 мс), автозакрытие по `timeout-ms` (1 800 000 мс)
   и авто-снятие emitter'ов по completion/timeout/error.
5. **nginx обязателен** `proxy_buffering off` для `location = /api/events/stream` (иначе события буферизуются).

**Конфигурация (`application.yml` → `qmdm.events.*`):** `timeout-ms`, `heartbeat-ms`,
`max-connections-per-user`, `ticket-ttl-ms` (все переопределяются env: `QMDM_EVENTS_*`).

> **Публикация после коммита транзакции:** `DomainEventPublisher` использует
> `TransactionSynchronization.afterCommit`, поэтому событие не может опередить фиксацию
> изменений (иначе панель перезапросила бы устаревшие данные).

---

### 4.7. Пользователи панели — `AdminUserController` (`/api/admin/users`)

**Новое 2026-11-15.** Административный контур управления учётными записями панели
(ранее — только `DataInitializer` + ручная правка БД). Доступ — **только `ROLE_ADMIN`**:
правило `/api/admin/**` в `SecurityConfig` + `@PreAuthorize("hasRole('ADMIN')")` на классе.

| # | Метод | Путь | Запрос | Ответ | Коды |
|---|---|---|---|---|---|
| U1 | GET | `/api/admin/users` | query `search` (логин/email/ФИО) | `List<UserDto>` | `200` |
| U2 | GET | `/api/admin/users/{id}` | — | `UserDto` | `200`; нет → `404` |
| U3 | POST | `/api/admin/users` | `UserCreateRequest` (`@Valid`) | `UserDto` | `201`; дубликат → `409`; невалидные данные → `400` |
| U4 | PUT | `/api/admin/users/{id}` | `UserUpdateRequest` (`@Valid`) | `UserDto` | `200`; нет → `404`; дубликат email → `409`; нарушение инварианта → `400` |
| U5 | POST | `/api/admin/users/{id}/password` | `PasswordResetRequest` (`@Valid`) | пусто | `200`; нет → `404` |
| U6 | DELETE | `/api/admin/users/{id}` | — | `204` | нет → `404`; нарушение инварианта → `400` |

**`UserDto`** (`dto/user/`): `id`, `username`, `email`, `fullName`, `enabled`, `roles: List<String>`,
`createdAt`, `updatedAt`. **Поля пароля/хеша в DTO нет** — сущность `User` наружу не сериализуется.

**`UserCreateRequest`** (`@Valid`): `username` (`@NotBlank`, `3..64`, `^[A-Za-z0-9._-]+$`),
`email` (`@NotBlank`, `@Email`, ≤ 255), `password` (`@NotBlank`, `8..128`), `fullName` (≤ 255, опц.),
`enabled` (`Boolean`, по умолчанию `true`), `roles: List<String>` (имена `ROLE_*`, минимум одна).

**`UserUpdateRequest`** (`@Valid`): `email` (опц.), `fullName` (опц.), `enabled` (`Boolean`, опц.),
`roles: List<String>` (опц.). **Логин и пароль намеренно отсутствуют** — логин неизменяем
(ломает активные JWT и аудит), пароль меняется только U5.

**`PasswordResetRequest`**: `newPassword` (`@NotBlank`, `8..128`).

**Инварианты (проверяет `UserService`, нарушение → `400`):**

| Инвариант | Правило |
|---|---|
| Своя учётная запись | нельзя удалить себя, отключить себя, снять с себя роль ADMIN |
| Последний администратор | нельзя удалить/отключить/разжаловать, если `count(ROLE_ADMIN) <= 1` |
| Роли | только из справочника `roles`; неизвестная роль → `400` (произвольные строки не принимаются) |
| Пароли | только BCrypt; значение не логируется и не возвращается в DTO |
| Логин | неизменяем после создания |

**Аудит** (`AuditService`): `CREATE`/`UPDATE`/`PASSWORD_RESET`/`DELETE` по `ENTITY_USER = "USER"`.
В `details` — только `username`, `enabled`, `roles`; **пароль не записывается**.

**`AuditService` (расширение):** `ACTION_PASSWORD_RESET = "PASSWORD_RESET"`, `ENTITY_USER = "USER"`.

**`UserRepository` (расширение):** `existsByEmailAndIdNot(String, String)`,
`countByRoles_Name(String)`.

**`Role` (модель):** поле `permissions` помечено `@JsonIgnore` — исключает случайную утечку
внутренней модели прав при сериализации сущности (наружу роли отдаёт `UserDto.roles`).

**Статус:** ✅ **выкачено на прод 2026-11-15** (backend + frontend). Прод-проверки:
`GET /api/admin/users` → `200` (пароль в ответе отсутствует), `GET …/{нет}` → `404`,
`POST` без JWT → `403`, аудит `USER` без паролей. См. `activeContext.md` §0.0.46.

---

## 4.8. Настройки панели — `SettingsController` (`/api/settings`)

**Новое 2026-11-16.** Несекретные параметры панели, изменяемые из UI (раздел «Настройки»,
пункт меню уже существовал, но маршрут отсутствовал). Хранятся в БД в таблице `app_settings`
(миграция **V24**), поэтому применяются **без пересборки frontend и перезапуска backend**.

Причина появления: ранее источник тайлов карты задавался на **сборке** frontend
(build-arg `VITE_MAP_TILES_URL` → инлайнится Vite в бандл), поэтому смена URL карты
требовала пересборки образа. Теперь это runtime-настройка.

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| S1 | GET | `/api/settings/map` | — | `MapSettingsDto` | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` — карта видна в карточке устройства |
| S2 | PUT | `/api/settings/map` | `MapSettingsDto` (`@Valid`) | `MapSettingsDto` | **только `hasRole('ADMIN')`** + запись в аудит (`UPDATE`/`SETTING`) |

**`MapSettingsDto`** (`dto/settings/`): `kind` (`RASTER`|`VECTOR`, дефолт `RASTER`; добавлено 2026-11-22),
`tilesUrl` (String, **полный шаблон** с `{z}`/`{x}`/`{y}`; обязателен при `RASTER`),
`styleUrl` (String, URL стиля MapLibre `style.json`; обязателен при `VECTOR`; добавлено 2026-11-22),
`maxNativeZoom` (Integer, 1..22), `attribution` (String, ≤ 255).

**Обязательность зависит от типа (`kind`), поэтому её проверяет сервис, а не Bean Validation.**
`tilesUrl`/`styleUrl` объявлены в DTO **необязательными** (пустая строка допустима, `@Pattern`
разрешает `^$`), проверку выполняет `AppSettingsService.validateTileTemplate`/`validateStyleUrl`
(Bean Validation зависимость между полями не выражает). В режиме `VECTOR` подстановки
`{z}`/`{x}`/`{y}` в `styleUrl` **запрещены** (стиль — документ, а не шаблон тайла), а поля
`maxNativeZoom`/`attribution` не используются (зум и атрибуция берутся из стиля).

**Значения по умолчанию** (`AppSettingsService`, если записи в БД нет) — **внешний публичный
тайлсервер OpenStreetMap**: `kind = RASTER`, `https://tile.openstreetmap.org/{z}/{x}/{y}.png`,
зум **19**, атрибуция `© OpenStreetMap contributors`.

**Валидация (недоверенный ввод, `04-security-mdm.md` §2):** URL обязан начинаться с
`http://`/`https://` (запрет `javascript:`/`data:`), не содержать пробелов; для `RASTER` —
обязательны подстановки `{z}`, `{x}`, `{y}`; для `VECTOR` — наоборот, запрещены. Значения
нормализуются (`trim`); неизвестный `kind` из БД трактуется как `RASTER`; пустая атрибуция →
OSM-дефолт; битое значение зума в БД → дефолт (раздел не ломается).

**Ключи `app_settings`:** `map.style.kind`, `map.style.url` (миграция **V31**), `map.tiles.url`,
`map.tiles.maxNativeZoom`, `map.tiles.attribution`. Секретов в таблице нет — только параметры отображения.

**Коды:** `200` при успехе, `400` при непригодном источнике (через `GlobalExceptionHandler`,
формат `{"message","status"}`), `403` без роли ADMIN на PUT. Ответ вложенных деталей не
раскрывает — сообщения заранее заданы.

> **Клиент:** `frontend/src/api/settings.ts` (`useMapSettings`, `useMapConfig`),
> типы `MapSettings`/`MapSourceKind` в `types/index.ts`, страница `pages/Settings.tsx`,
> форма `components/settings/MapSettingsForm.tsx` (+ `presets.ts` с готовыми пресетами:
> внешний OSM, свой TileServer basic/streets — растровые и векторные). Резервная
> конфигурация на клиенте — `config/map.ts` (`FALLBACK_MAP_CONFIG`) — карта не «моргает»
> пустым слоем. Векторный режим считается пригодным только при непустом `styleUrl`
> (иначе — растровый дефолт).

**Настройки оповещений (S3/S4, добавлено 2026-11-16, B2)** — тот же контроллер:

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| S3 | GET | `/api/settings/alerts` | — | `AlertSettingsDto` | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` |
| S4 | PUT | `/api/settings/alerts` | `AlertSettingsDto` (`@Valid`) | `AlertSettingsDto` | **только `hasRole('ADMIN')`** + аудит (`UPDATE`/`SETTING`, без секретов) |

**`AlertSettingsDto`** (`dto/settings/`): `geofenceEnabled` (Boolean, по умолч. `true`),
`appSettingsEnabled` (Boolean, по умолч. **`false`** — оповещать об изменениях «Настроек
приложений», №45.3, §4.9), `webhookEnabled` (Boolean, `false`), `webhookConfigured` (Boolean, **только чтение** — признак
наличия `QMDM_ALERT_WEBHOOK_URL`), `emailEnabled` (Boolean, `false`), `emailConfigured`
(Boolean, **только чтение** — признак наличия `spring.mail.host`), `emailRecipients`
(`List<String>`, ≤ 50), `retentionDays` (Integer, 0..3650, по умолч. 90; `0` — не удалять).

**Секретов в контракте нет:** адрес webhook и SMTP-доступы задаются **только** переменными
окружения (`04-security-mdm.md` §4) и наружу не отдаются. Панель видит лишь
`webhookConfigured`/`emailConfigured`, чтобы администратор понимал, сработает ли канал.

**Ключи `app_settings` (V27):** `alerts.geofence.enabled`, `alerts.webhook.enabled`,
`alerts.email.enabled`, `alerts.email.recipients` (CSV), `alerts.retention.days`.
Ключ **`alerts.app.settings.enabled`** (№45.3) миграции **не требует**: отсутствие = `false`
(безопасный дефолт), запись создаётся при сохранении формы.
Сервис мягко валидирует адреса (отсекает пустые, дубликаты, переводы строк/`;`/`,` — защита
от заголовочной инъекции; битые значения молча не принимаются).

> **Клиент:** `frontend/src/api/alertSettings.ts` (`useAlertSettings`, `useUpdateAlertSettings`),
> тип `AlertSettings`, форма `components/settings/AlertSettingsForm.tsx` (в `pages/Settings.tsx`).

### 4.8a. Удалённая поддержка — `ArtifactController` (`/api`) и настройки (B3)

**Новое 2026-11-16** (Спринт B, B3). Артефакты удалённой поддержки: **снимок экрана** и
**выгруженный с устройства файл**. Канал записи — контур устройств (§3 R13–R16); здесь —
чтение, скачивание и удаление из панели.

| # | Метод | Путь | Ответ | Доступ |
|---|---|---|---|---|
| AR1 | GET | `/api/devices/{deviceId}/artifacts` | `List<DeviceArtifactDto>` | `device:read` |
| AR2 | GET | `/api/devices/{deviceId}/file-listings` | `List<DeviceFileListingDto>` | `device:read` |
| AR3 | GET | `/api/artifacts/{id}/content` | содержимое (стрим, `Content-Disposition: attachment`, **читаемое имя файла** — см. ниже) | `device:read` + запись `EXPORT`/`ARTIFACT` в аудит |
| AR4 | DELETE | `/api/artifacts/{id}` | `204` | `device:write` + `DELETE`/`ARTIFACT` |
| S5 | GET | `/api/settings/artifacts` | `ArtifactSettingsDto` | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` |
| S6 | PUT | `/api/settings/artifacts` | `ArtifactSettingsDto` | **только `hasRole('ADMIN')`** + `UPDATE`/`SETTING` в аудит |

**`ArtifactSettingsDto`** (`dto/settings/`): `retentionDays` (Integer, 0..365, дефолт **7**;
`0` — не удалять), `maxFileMb` (Integer, 1..200, дефолт **25**). Ключи `app_settings` (V28):
`artifacts.retention.days`, `artifacts.max.file.mb`. Каталог хранения — **только окружение**
(`QMDM_ARTIFACTS_DIR`).

**Безопасность раздачи (обязательно к сохранению):**
1. Артефакты лежат в `/app/artifacts` (**volume `artifacts_data`**) — **не** в `/app/uploads`:
   `/files/**` публичен и отдаёт всё содержимое uploads без авторизации.
2. Ответ AR3: `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`,
   `Content-Disposition: attachment` — приватные данные не кэшируются и не «исполняются» браузером.
3. Имя объекта на диске — **UUID, который формирует сервер**; ни один символ ввода в путь не
   попадает (path traversal структурно невозможен). Проверяется тестом `LocalArtifactStorageTest`.
4. В `DeviceArtifactDto` нет `storageKey`/хеша токена — внутренняя раскладка не раскрывается.
5. Токен выгрузки: `SecureRandom`, **одноразовый**, TTL 5 мин, в БД только SHA-256,
   сверка constant-time (`ArtifactUploadTokenService`, тесты).
6. SHA-256 содержимого: устройство заявляет → сервер считает сам стримом; расхождение →
   файл **не** сохраняется (тесты `ArtifactServiceTest`).
7. **Имя файла в AR3 — читаемое (исправлено 2026-12-04).** Формат:
   `«вид артефакта»-«имя устройства»-«yyyyMMdd-HHmmss».«расширение»` (напр.
   `screenshot-Test-Device-20261204-153000.png`; для выгруженного файла его имя сохраняется
   как основа). Собирает чистая политика `util/ArtifactFilenamePolicy` (тесты `ArtifactFilenamePolicyTest`),
   имя устройства отдаёт `ArtifactService.deviceDisplayName` (fallback — `deviceId`).
   Значение попадает в заголовок, поэтому из него вычищаются кавычки, переводы строк и
   разделители пути (§2.4 `04-security-mdm.md`), а расширение берётся только «буквы/цифры».
   **Клиент обязан читать параметр `filename*=UTF-8''…`** (RFC 5987), а не `filename="…"`:
   Spring для не-ASCII имён шлёт **оба** подряд, и первый — RFC 2047 encoded-word
   (`=?UTF-8?Q?…?=`), из-за которого панель сохраняла файл как `=?UTF-8?Q?screenshot.png?=`.
   Разбор на клиенте — общий хелпер `frontend/src/utils/downloadFilename.ts`
   (`filenameFromDisposition`, используется в `api/artifacts.ts` и `api/reports.ts`).

**Ретеншен — `job/ArtifactRetentionJob`** (`@Scheduled 0 30 5 * * *`): удаляет
`READY`/`FAILED` старше `artifacts.retention.days` (`0` = не удалять; `PENDING` **не** трогает —
запрос ещё ждёт ответа устройства) и снимки каталогов старше
`qmdm.artifacts.listing-retention-days` (дефолт 1). Аудит `DELETE`/`ARTIFACT` — только при
фактическом удалении.

**SSE:** `artifact.created` (`meta`: `kind`, `phase` = `requested|declared|ready|failed`) — аудитория
**ADMIN/OPERATOR**, так как это содержимое экрана рабочего места (`DomainEvent.ARTIFACT_CREATED`).
`requested` публикуется **панелью** при создании записи (отправка команды `REQUEST_SCREENSHOT`/`PULL_FILE`),
`declared`/`ready`/`failed` — от устройства (`ArtifactService`). Без `requested` список «Полученные артефакты»
обновлялся только по F5 (дефект 2026-12-05).

> **Клиент:** типы `DeviceArtifact`/`DeviceFileListing`/`DeviceFileEntry`/`ArtifactSettings`
> добавлены в `types/index.ts`, `api/artifacts.ts` (хуки) — в B3.4. **Команды (типы
> `CommandType`)** — добавлены аддитивно в B3.2 (`REQUEST_SCREENSHOT`, `LIST_FILES`, `PULL_FILE`).
>
> **Панель (B3.4, 2026-11-16):** карточка устройства — панель «Удалённая поддержка»
> (`components/artifacts/RemoteSupportPanel.tsx`): кнопка снимка (блокируется при
> `apiLevel < 30` и для VIEWER), форма запроса каталога (путь только из белого списка —
> подсказка UI), файловый браузер с навигацией и выгрузкой (`FileListingView`), список
> артефактов со скачиванием и удалением с подтверждением (`ArtifactRow`).
> Хуки: `useDeviceArtifacts`, `useDeviceFileListings`, `useDownloadArtifact`,
> `useDeleteArtifact`. SSE `artifact.created` (`api/events.ts`) инвалидирует
> `['artifacts']`/`['file-listings']`/`['audit']`. Раздел «Настройки» — форма
> `components/settings/ArtifactSettingsForm.tsx` (`useArtifactSettings`/`useUpdateArtifactSettings`).

### 4.8b. Хранение данных (ретеншен) — `SettingsController` (`/api/settings/retention`)

**Новое 2026-11-22.** Единый раздел политик хранения телеметрии: сроки ротации всех журналов
и телеметрии в одном месте. Значения хранятся в `app_settings` (миграция **V33**), применяются
ежедневными джобами **без пересборки и перезапуска**.

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| S7 | GET | `/api/settings/retention` | — | `RetentionSettingsDto` | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` |
| S8 | PUT | `/api/settings/retention` | `RetentionSettingsDto` (`@Valid`) | `RetentionSettingsDto` | **только `hasRole('ADMIN')`** + аудит `UPDATE`/`SETTING` |

**Привязка трека к дорогам (S9/S10, добавлено 2026-11-28)** — тот же контроллер:

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| S9 | GET | `/api/settings/track-matching` | — | `TrackMatchingSettingsDto` | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` |
| S10 | PUT | `/api/settings/track-matching` | `TrackMatchingSettingsDto` (`@Valid`) | `TrackMatchingSettingsDto` | **только `hasRole('ADMIN')`** + аудит `UPDATE`/`SETTING` |

**`TrackMatchingSettingsDto`** (`dto/settings/`): `enabled` (Boolean, по умолч. **`false`**),
`profile` (`driving`\|`walking`, по умолч. `driving`; `@Pattern`), `maxRadiusM` (Integer, 5..500,
по умолч. **25**), `simplifyToleranceM` (Integer, 0..100, по умолч. 5),
`engineConfigured` (Boolean, **только чтение** — вычисляется сервером из наличия адресов движка).

**Ключи `app_settings`:** `map.matching.enabled`, `map.matching.profile`,
`map.matching.max.radius.m`, `map.matching.simplify.tolerance.m`. **Адреса движка OSRM в БД не
хранятся** — только окружение (`QMDM_OSRM_CAR_URL`/`QMDM_OSRM_FOOT_URL`): это конфигурация контура
(`04-security-mdm.md` §4). Панели сообщается лишь факт (`engineConfigured`), иначе включение
«ничего» выглядело бы как поломка привязки.

> **Секретов в контракте нет.** Значения — включатель, профиль, радиус, допуск; пароли/токены
> отсутствуют. Привязка **выключена по умолчанию**: исходный трек — источник истины (D16),
> привязка (D16a) — подсказка для чтения маршрута.

**Геолокация и трек (S11/S12, добавлено 2026-12-06)** — тот же контроллер:

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| S11 | GET | `/api/settings/locations` | — | `LocationSettingsDto` | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` |
| S12 | PUT | `/api/settings/locations` | `LocationSettingsDto` (`@Valid`) | `LocationSettingsDto` | **только `hasRole('ADMIN')`** + аудит `UPDATE`/`SETTING` |

**`LocationSettingsDto`** (`dto/settings/`; все поля — обёртки, частичное обновление):

| Поле | Диапазон / дефолт | Смысл |
|---|---|---|
| `maxPlausibleSpeedMps` | 0..300, **55** | Порог **серверного** скоростного фильтра трека («телепорты», D16/D16a); `0` — выключен |
| `trackSpikeMinDeviationM` | 0..5000, **150** | Порог **серверного** фильтра одиночных «выбросов» трека (языков GPS) для **отображения**; `0` — выключен. Сырые точки в БД сохраняются |
| `trackMedianOutlierM` | 0..5000, **300** | Порог **серверного** робастного фильтра выбросов (отклонение от локальной **медианной** базы + >1.5× размаха окна) — ловит **многоточечные** «самосогласованные» выбросы, которые не ловят скоростной и spike-фильтры; `0` — выключен |
| `trackMaxAccuracyM` | 0..1000, **0** (выкл) | Порог **серверного** фильтра грубых фиксов трека (**только отображение**, добавлено 2026-12-09): точки с `accuracy` хуже порога не показываются на карте (грубые фиксы «уезжают» в сторону и дают «языки»); `accuracy = null` — точка остаётся; первая/последняя точки сохраняются; `0` — выключен |
| `maxAccuracyM` | 0..10000, **100** | Порог точности фикса **клиента**; уходит устройству в `ServerConfig.maxLocationAccuracyM` (грубее — не отправлять); `0` — выключен |
| `locationIntervalSec` | 5..600, **60** | Интервал запроса фиксов **клиента** (`ServerConfig.locationIntervalSec`) |
| `locationMinDistanceM` | 0..1000, **0** | Минимальное смещение между фиксами **клиента** (`ServerConfig.locationMinDistanceM`); `0` — без ограничения |
| `gpsOnly` | Boolean, **false** | Только GPS-провайдер **клиента** (`ServerConfig.gpsOnly`) — для киосков без интернета |
| `locationFreezeWhenStill` | Boolean, **true** | Заморозка позиции при покое (**клиент**, акселерометр): точка не ставится в очередь, пока устройство стоит (`ServerConfig.locationFreezeWhenStill`); `null` → включено |
| `locationStillnessSeconds` | 10..600, **60** | Сколько секунд покой подтверждается до заморозки (**клиент**, `ServerConfig.locationStillnessSeconds`) |
| `trackSmoothLevel` | 0..3, **0** | α–β сглаживание трека (**сервер**, только отображение): 0 — выкл, 1..3 — слабое/среднее/сильное |
| `suplEnabled` | Boolean, **false** | Использовать SUPL-сервер из закрытой сети (A-GPS без интернета). Уходит устройству в `ServerConfig.suplEnabled`; клиент пишет `Settings.Global.supl_host/supl_port` только при `true` |
| `suplHost` | String/null, **null** | Хост SUPL-релея (IPv4/hostname, ≤253 симв. — `@Pattern` на сервере, `SuplConfigPolicy` на клиенте); пусто = не задан. `ServerConfig.suplHost` |
| `suplPort` | 1..65535, **7275** | Порт SUPL-релея (plain SUPL 7275, SUPL/TLS 7276). `ServerConfig.suplPort` |

> **Серверные фильтры трека** (`maxPlausibleSpeedMps`, `trackSpikeMinDeviationM`, `trackMedianOutlierM`,
> `trackMaxAccuracyM`) применяются в
> `LocationService.readTrackRows` и влияют **только на отображение** (D16/D16a): исходные точки
> `device_locations` не изменяются (геозоны, аудит, выгрузки — по исходным данным).
> **Клиентские настройки** (`maxAccuracyM`, `locationIntervalSec`, `locationMinDistanceM`,
> `gpsOnly`) передаются устройству в `ServerConfig` и применяются при следующей синхронизации:
> `util/LocationAccuracyPolicy` (порог точности) и `util/LocationSamplingPolicy` (интервал,
> мин. смещение, выбор провайдера) в `service/LocationService` / `pro/ProUtils.processLocation`.

**Ключи `app_settings`:** `locations.max.plausible.speed.mps`, `locations.track.spike.min.deviation.m`,
`locations.track.median.outlier.m`,
`locations.max.accuracy.m`, `locations.interval.sec`, `locations.min.distance.m`, `locations.gps.only`
(миграций не требуется — таблица `app_settings` уже есть). Сервис —
`service/LocationSettingsService`; тип `LocationSettings` в `types/index.ts`, хуки
`api/locationSettings.ts`, форма `components/settings/LocationSettingsForm.tsx` (раздел
«Настройки → Геолокация и трек»).

**`RetentionSettingsDto`** (`dto/settings/`; все — Integer, дни, `@Min(0)`):

| Поле | Дефолт | Что хранит (`app_settings`) |
|---|---|---|
| `deviceLogDays` | 30 | `retention.device.log.days` — **по умолчанию** (per-config `log_retention_days` приоритетнее) |
| `detailedInfoDays` | 7 | `retention.detailed.info.days` — **по умолчанию** (per-config `detailed_info_retention_days` приоритетнее) |
| `locationDays` | 7 | `retention.location.days` — **собственный** срок трека (ранее брался из detailed info) |
| `auditLogDays` | **365** | `retention.audit.log.days` — журнал аудита (ранее **не ротировался**) |
| `pushHistoryDays` | **90** | `retention.push.history.days` — push-история (ранее **не ротировалась**) |
| `alertDays` | 90 | `alerts.retention.days` (**ключ переиспользован**) |
| `artifactDays` | 7 | `artifacts.retention.days` (**переиспользован**) |
| `remoteSessionDays` | 30 | `remote.session.retention.days` (**переиспользован**) |
| `refreshTokenDays` | 30 | `retention.refresh.token.days` (**V35**) — отозванные/просроченные refresh-токены панели (без ротации таблица росла бы вечно). Хранить недолго, но срок нужен для разбора инцидента повторного использования токена |
| `appSettingsHistoryDays` | **90** | `retention.app.settings.history.days` (**V54**, №45.3) — история изменений «Настроек приложений» (append-only журнал; чистит `AppSettingsHistoryRetentionJob`) |

- **Безопасный дефолт:** `0` — «не удалять автоматически»; битое значение в БД → дефолт
  (раздел не ломается). Верхняя граница: 3650 (артефакты — 365).
- **Существующие ключи не переименованы** — значения на проде сохраняются.
- **Секретов в контракте нет** — только числовые параметры политики.
- Сервис: `service/RetentionSettingsService` (единая точка чтения сроков для джобов).
- Тип: `frontend/src/types/index.ts` (`RetentionSettings`), хуки `api/retentionSettings.ts`,
  форма `components/settings/RetentionSettingsForm.tsx` (раздел «Настройки → Хранение данных»).

**Джобы ротации** (`job/`, порядок UTC): `DetailedInfoRetentionJob` 03:30, `LocationRetentionJob`
04:00 (`retention.location.days`), `DeviceLogRetentionJob` 04:30, `AlertRetentionJob` 05:00,
`ArtifactRetentionJob` 05:30, `RemoteSessionWatchdogJob` (TTL/05:45), **`AuditLogRetentionJob` 05:50**
(новый), **`PushHistoryRetentionJob` 05:55** (новый). Аудит удаления — `scope=retention`;
**факт самоочистки `audit_log` пишется одной системной записью** (`username=system`).
**`RefreshTokenRetentionJob` 06:00** (V35) — удаляет только отозванные/просроченные refresh-токены
(действующие не трогает никогда). **`AppSettingsHistoryRetentionJob` 06:05** (V54, №45.3) — чистит
`device_app_settings_history` по сроку `retention.app.settings.history.days` (аудит `DELETE`/`SETTING`,
`scope=retention`).

**Каскад uploads (Ф3):** отдельного срока у `/app/uploads` нет — файл версии приложения
удаляется вместе с версией (`ApplicationVersionService.delete`) / приложением
(`ApplicationService.deleteApplication`), **только если тот же URL не используется другой
версией** (`ApplicationVersionRepository.existsByUrl`).

**Ротация Docker-логов:** `docker-compose.yml` — `logging: json-file`, `max-size: 10m`,
`max-file: 5` (якорь `x-logging`) для всех сервисов. Без этого json-file рос без лимита.

---


---

### 4.8c. Инвентарь приложений устройства (V41) — `DeviceAppController` (`/api/devices/{deviceId}/apps`)

**Новое 2026-12-02.** Чтобы добавить системное приложение в конфигурацию, администратору нужно сперва
увидеть, что установлено на устройстве: клиент присылал только приложения из конфигурации, поэтому
«просканировать телефон» было нельзя. Канал повторяет B3 (`LIST_FILES` → снимок), но **без артефактов**.

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| AP1 | GET | `/api/devices/{deviceId}/apps` | — | `List<DeviceAppInventoryDto>` | `device:read` |
| AP2 | POST | `/api/devices/{deviceId}/apps/scan` | — | `202` (создаётся команда `SCAN_APPS`) | `device:write` + аудит `SEND_COMMAND` |
| AP3 | POST | `/api/devices/{deviceId}/apps/import` | `ImportAppsRequest` | `ImportAppsResult` | `device:write` + аудит (`CREATE`/`APPLICATION`, `UPDATE`/`CONFIGURATION`) |

Контур устройств (HMAC обязателен): см. §3, **R22** — `PUT /rest/plugins/deviceapps/list/{number}`.

**`DeviceAppInventoryDto`**: `id`, `deviceId`, `entries: List<AppEntryDto>`, `truncated` (Boolean — UI
обязан показать), `createdAt`.
**`AppEntryDto`** (один DTO на оба направления, как `FileEntryDto`): `pkg`, `name`, `version`,
`system` (Boolean), `enabled` (Boolean).
**`ImportAppsRequest`**: `configurationId` (`@NotBlank`), `packages: List<AppEntryDto>` (`@Size(max=500)`).
**`ImportAppsResult`**: `configurationId`, `configurationName`, `created`, `attached`, `skipped`,
`errors: List<String>`.

**Как работает импорт.** Для каждого пакета запись каталога `Application` находится или создаётся
(`systemApp=true`, `apkUrl=null` — системные приложения уже установлены на устройстве), затем
привязывается к конфигурации (`ConfigurationApplication`, `remove=false`, `showIcon=true`).
Идемпотентно: повторный импорт ничего не дублирует (попадает в `skipped`). **Импорт ничего не
устанавливает и не удаляет** на устройстве — он лишь разрешает/показывает приложение в конфигурации
(и снимает запрет `blockUnlistedApps`).

**Безопасность/валидация.** Данные устройства недоверенные: `pkg` обязан соответствовать шаблону
(`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$`), строки очищаются от управляющих символов и
обрезаются (255/128), число записей ограничено (`MAX_ENTRIES = 2000`; превышение → **400** без «тихого
обрезания»), записи без корректного пакета отбрасываются. Незарегистрированное устройство → **403**.
Ретеншен снимков — `qmdm.deviceapps.retention-days` (по умолчанию **1** день, `0` — не удалять),
чистка в `ArtifactRetentionJob`. SSE: сохранение снимка публикует `device.updated` (панель не поллит).

**Клиент (**`qurity-mdm-android`**):** `util/InstalledAppsScanner` (`getInstalledPackages`,
`QUERY_ALL_PACKAGES` уже объявлено в манифесте), push `scanApps` → `PushNotificationProcessor.scanApps`
→ `PUT …/deviceapps/list/{number}` (primary → secondary). Панель:
`components/apps/InstalledAppsPanel.tsx`, `api/deviceApps.ts`.

---

### 4.9. Геозоны и оповещения — `GeofenceController` / `AlertController` (B2)

**Новое 2026-11-16** (Спринт B, B2). Geo-fencing: сервер сравнивает координаты устройств
с зонами и создаёт оповещение при **переходе** границы (вход/выход), затем доставляет его
в UI (SSE + журнал) и — при включении — во внешние каналы (webhook, e-mail).

**Геозоны — `GeofenceController` (`/api/geofences`):**

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| G1 | GET | `/api/geofences` | — | `List<GeofenceDto>` | `device:read` + GET-роль |
| G2 | GET | `/api/geofences/{id}` | — | `GeofenceDto` | `device:read`; нет → `404` |
| G3 | POST | `/api/geofences` | `GeofenceDto` (`@Valid`) | `GeofenceDto` | `device:write`; дубликат имени → `409`; аудит `CREATE`/`GEOFENCE` |
| G4 | PUT | `/api/geofences/{id}` | `GeofenceDto` (`@Valid`) | `GeofenceDto` | `device:write`; нет → `404`; аудит `UPDATE`/`GEOFENCE` |
| G5 | DELETE | `/api/geofences/{id}` | — | `204` | **`device:delete`** (по `SecurityConfig` — только ADMIN); аудит `DELETE`/`GEOFENCE` |

**`GeofenceDto`** (`dto/geofence/`; набор полей запроса и ответа совпадает, `id`/`createdAt`/
`updatedAt` в запросе игнорируются): `id`, `name` (`@NotBlank`, ≤ 255), `description` (≤ 1000),
`kind` (`CIRCLE`|`POLYGON`, `@Pattern`), `centerLat` (-90..90), `centerLon` (-180..180),
`radiusM` (10..100 000), `points: List<GeofencePoint>` (≤ 100), `groupId`, `configurationId`,
`enabled` (по умолч. `true`), `createdAt`, `updatedAt`, **`actions: List<GeofenceAction>`**
(≤ 10, добавлено **2026-11-24**, G5) и **`allowDangerousActions`** (Boolean, по умолч. `false`).
**`GeofencePoint`**: `lat`, `lon`.

**Валидация (`GeofenceService`, недоверенный ввод):** Bean Validation покрывает диапазоны,
сервис проверяет **полноту набора полей под тип**: для `CIRCLE` обязательны центр и радиус,
для `POLYGON` — минимум **3** вершины; «чужие» поля обнуляются (в БД не остаётся мусора
от прежнего типа). Смена границы/области применения **сбрасывает** состояние
«внутри/снаружи» — иначе первая точка дала бы ложное оповещение о переходе.

**Область применения:** `groupId`/`configurationId` (`null` = «любое»). Оба пусты — зона
действует на весь парк; заданы оба — устройство должно совпасть по обоим.

**Оповещения — `AlertController` (`/api/alerts`):**

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| AL1 | GET | `/api/alerts` | query `type`, `severity`, `deviceId`, `geofenceId`, `acknowledged`, `from`, `to` (ISO date-time), `page` (0), `size` (50, ≤ 500) | `Page<AlertDto>` | `device:read` |
| AL2 | GET | `/api/alerts/unacknowledged/count` | — | `Map<String,Long>` (`{"count": n}`) | `device:read` |
| AL3 | POST | `/api/alerts/{id}/acknowledge` | — | `AlertDto` | **`device:write`**; нет → `404`; идемпотентно |
| AL4 | POST | `/api/alerts/acknowledge-all` | — (тело не требуется; query-фильтры **не** применяются) | `Map<String,Integer>` (`{"acknowledged": n}`) | **новое 2026-12-18**: «подтвердить все» — массовое подтверждение **всех** неподтверждённых оповещений журнала, а не только текущей страницы/выборки фильтра (подпись кнопки и диалог подтверждения это проговаривают). **`device:write`** (`SecurityConfig`: `POST /api/alerts/**` → ADMIN/OPERATOR). Выполняется одним массовым `UPDATE`: подтверждённые записи не перезаписываются (идемпотентность), записи **не** удаляются — история событий сохраняется. Массовая операция аудируется: `UPDATE`/`ALERT` (`details`: `scope=bulk`, `acknowledged`) |

**`AlertDto`** (`dto/alert/`): `id` (Long), `type` (`GEOFENCE_ENTER`|`GEOFENCE_EXIT`|`APP_SETTING_CHANGED`|…),
`severity` (`INFO`|`WARNING`|`CRITICAL`), `geofenceId`, `geofenceName` (имя зоны на момент
события — денормализация), `deviceId`, `message`, `lat`, `lon`, `ts` (Long, epoch ms — время
точки на устройстве), `acknowledged` (Boolean), `acknowledgedAt` (ISO), `acknowledgedBy`,
`createdAt` (ISO). **Секретов нет.**

> **Тип `APP_SETTING_CHANGED` (№45.3, 2026-12-16).** Оповещение об **изменении/удалении** значения
> «Настройки приложения» на устройстве. Создаётся из журнала изменений (`AppSettingsHistoryService`)
> при включённой политике `alerts.app.settings.enabled` (§4.8); `severity = INFO`; только переходы
> `CHANGED`/`REMOVED` (не `FIRST_SEEN`). **Значение настройки в `message` не попадает** (алерт уходит
> во внешний канал webhook/e-mail) — только `packageId`/`name`; полные значения видны в истории
> устройства (D18). Тип отображается в фильтре журнала и в заголовке e-mail (`AlertChannelService.buildSubject`).

**`AlertFilter`** (query): `type`, `severity`, `deviceId`, `geofenceId`, `acknowledged`,
`from`/`to` (по `createdAt`), `page`, `size`; сортировка — `createdAt DESC`.
Подтверждение фиксирует логин из контекста безопасности, **не удаляет** запись
(история событий безопасности восстановима) и идемпотентно (повтор не переписывает автора).

**Логика перехода (`GeofenceMonitorService` + `GeofenceEvaluator` + `geofence_device_state`):**

| Ситуация | Действие |
|---|---|
| Первое измерение по зоне | сохраняется состояние, **оповещения нет** (иначе устройство в зоне «шумело» бы на каждой выгрузке) |
| было «снаружи» → стало «внутри» | `GEOFENCE_ENTER`, `severity = INFO` |
| было «внутри» → стало «снаружи» | `GEOFENCE_EXIT`, `severity = WARNING` (выход важнее входа) |
| **подтверждение перехода (дебаунс, 2026-12-06)** | переход фиксируется только после **N = 2** подряд идущих точек на новой стороне (`CONFIRM_POINTS`): одиночный выброс GPS не меняет состояние и **не** оповещает. Возврат на прежнюю сторону **сбрасывает** счётчик. Заменяет прежний «пропуск точки по `accuracy`» (§0.0.135), который при грубых, но частых фиксах делал **малые** зоны инертными (состояние не обновлялось вовсе) |
| состояние не изменилось | оповещения нет; время точки обновляется |
| `alerts.geofence.enabled = false` | оценка пропускается целиком (состояние не пишется) |
| **зона `enabled = false`** | зона **не действует**: ни оповещений, ни действий. Фильтруется и в приёме координат (`findApplicable` → `findByEnabledTrue`), и в страховочном джобе (`findEnabledEntities`), и **дополнительно перепроверяется** в `applyZone` (дефект: джоб брал `findAll()` и выключенная зона срабатывала) |
| устройство не зарегистрировано / `null`-координаты | оценка пропускается |
| `kind = POLYGON` | проверка точки — ray casting по вершинам; `CIRCLE` — расстояние по хаверсину |

**Джобы:** `GeofenceMonitorJob` (`@Scheduled 0 */15 * * * *`) — страховка: сравнивает
**последнюю** сохранённую точку с текущими **включёнными** зонами (политика могла измениться,
пока устройство молчало); `AlertRetentionJob` (`@Scheduled 0 0 5 * * *`) — удаляет оповещения старше
`alerts.retention.days` и пишет аудит `DELETE`/`ALERT` (`details`: `scope=retention`, `deleted`)
**только при фактическом удалении**.

#### 4.9-бис. Действия при входе/выходе из зоны (G5, миграция **V34**, 2026-11-24)

Зона может не только оповещать, но и **действовать**: назначить другую конфигурацию, отправить
команду, заблокировать/разблокировать экран, включить/выключить киоск, отправить push.
Расширений контура нет — новые поля в `GeofenceDto` (см. выше), новых маршрутов **нет**
(`api-surface.txt` не меняется).

**`GeofenceAction`** (`dto/geofence/`, элемент JSONB `geofences.actions`):

| Поле | Смысл |
|---|---|
| `trigger` | `ENTER` \| `EXIT` |
| `actionType` | `ASSIGN_CONFIGURATION` \| `SEND_COMMAND` \| `LOCK_SCREEN` \| `UNLOCK_SCREEN` \| `ENABLE_KIOSK` \| `DISABLE_KIOSK` \| `SEND_PUSH` |
| `configurationId` | для `ASSIGN_CONFIGURATION` |
| `commandType` + `parameters` | для `SEND_COMMAND` (тип из `Command.CommandType`) |
| `messageType` | для `SEND_PUSH` |
| `lockMessage` | для `LOCK_SCREEN` (причина) |
| `delaySeconds` | 0..3600 (задержка; по умолч. 0) |
| `enabled` | по умолч. `true`; `false` — действие не применяется |

> **Дефект №43 (2026-11-25):** `isActive()` этого DTO помечен `@JsonIgnore` — производное
> getter-свойство `active` ломало round-trip JSONB (`deepCopy`) и давало 400 на сохранении
> зоны. Правило для всех JSONB-элементов — `02-server-backend.md` §6a.2.7.

**Класс опасности (`GeofenceActionPolicy`, чистая логика + 11 тестов):**

| Класс | Что входит |
|---|---|
| **DANGEROUS** | `LOCK_SCREEN`, `SEND_COMMAND{WIPE_DEVICE, REBOOT, RESET_PASSWORD, LOCK_DEVICE, CLEAR_APP_DATA}`, `ASSIGN_CONFIGURATION` на конфигурацию с `newServerUrl` (миграция сервера = уход устройства) |
| **SAFE** | `UNLOCK_SCREEN`, `ENABLE/DISABLE_KIOSK`, `SEND_PUSH`, `ASSIGN_CONFIGURATION` (обычная), прочие команды |

**Границы безопасности (§3.1/§3.2 `04-security-mdm.md`).** Опасное действие **сохраняется**
только при одновременном соблюдении: роль `ROLE_ADMIN` (иначе `403`) **и** флаг зоны
`allowDangerousActions = true` (иначе `400`). При **исполнении** политика перепроверяется
(`canExecute`) — флаг мог быть снят между сохранением и срабатыванием; не прошедшее действие
не выполняется и попадает в аудит с `result=skipped`.

**Антидребезг (важно, изменено 2026-12-06).**
- **И алерт, и действие** фиксируются только после **N = 2** подряд идущих точек на новой
  стороне (`geofence_device_state.pending_inside_count`, `CONFIRM_POINTS`): одиночный выброс
  GPS не меняет состояние и не оповещает. Ранее алерт срабатывал по **одной** точке — это и
  давало ложные ENTER/EXIT (инцидент NITec, §0.0.137).
- **Действие** дополнительно защищено **cooldown 5 минут** (`last_action_at`) — от «туда-обратно».
- Возврат на прежнюю сторону **сбрасывает** счётчик кандидата.
- Зоны **без** действий сохраняют прежнее поведение по записям состояния — обратная совместимость.

**Исполнение (`service/geofence/GeofenceActionExecutor`) — в ДВЕ фазы** (исправлено 2026-11-27,
дефект №44: записи, сделанные в `afterCommit`, молча откатывались — см. `02-server-backend.md` §6a.4):

1. **Планирование — в транзакции оценки (`planActions`).** Здесь делаются **все записи**:
   `Command` с **TTL 30 мин** (устройство может быть offline; панельные команды — 5 мин),
   `devices.locked`/`lock_message` для `LOCK_SCREEN`/`UNLOCK_SCREEN`, `device.configurationId`
   для `ASSIGN_CONFIGURATION`. Откат оценки ⇒ нет ни команды, ни флага, ни push.
2. **Доставка — после коммита.** Только публикация push (`configUpdated` для назначения
   конфигурации; `DeviceService.publishPreparedCommand` для команд — в собственной транзакции,
   он же помечает `SENT` и считает метрику; `MqttPublisher` напрямую для `SEND_PUSH`) и запись
   аудита (`AuditService`, `REQUIRES_NEW`).

`ASSIGN_CONFIGURATION` идемпотентно: если конфигурация уже целевая — `noop` без записей.
Аудит: `GEOFENCE_ACTION` · `GEOFENCE` (`entityId` = ID зоны; `details`: `deviceId`, `trigger`,
`actionType`, `result` = `applied|pending|noop|skipped|failed`, `description` — без секретов).
`applied` означает «запись закоммичена **и** push опубликован».

> **Клиент не меняется.** Действия транслируются в уже поддерживаемые push-типы
> (`configUpdated`, `reboot`, `wipeData`, `passwordReset`) и серверное назначение конфигурации —
> выкатка без нового APK.


**Правило (дефект №43, 2026-11-25):** у DTO-элемента JSONB **не должно быть производных
getter-свойств** (геттер без поля/сеттера). Hibernate для JSONB делает dirty-check через
`FormatMapperBasedJavaType.deepCopy()` = `fromString(toString(value))` — **сериализует и тут же
десериализует** штатным Jackson (`FAIL_ON_UNKNOWN_PROPERTIES=true`); лишнее getter-свойство
уходит в JSON и **не читается обратно** → `Could not deserialize string to java type` → **400**
на сохранении. Такой геттер помечать `@JsonIgnore`, класс — `@JsonIgnoreProperties(ignoreUnknown = true)`;
тест — round-trip **строгим** `ObjectMapper` (эталон `GeofenceActionJsonTest`).
Подробнее — `02-server-backend.md` §6a.2.7.

**Внешние каналы (`AlertChannelService`):** webhook (POST JSON, `ObjectMapper`) и e-mail
(`JavaMailSender` через `ObjectProvider` — бин не требуется, если SMTP не настроен).
Отправка регистрируется через `TransactionSynchronizationManager.afterCommit` — получатель
не узнаёт об оповещении, которое затем откатится; ошибка доставки только пишет `log.warn`
и не влияет на приём координат.

**Аудит:** `CREATE`/`UPDATE`/`DELETE` · `GEOFENCE` (в `details` — только название зоны),
`DELETE` · `ALERT` (ретеншен). Новые константы `AuditService.ENTITY_GEOFENCE`/`ENTITY_ALERT`.

**Клиент:** `frontend/src/api/geofences.ts` (`useGeofences`, `useCreateGeofence`,
`useUpdateGeofence`, `useDeleteGeofence`), `api/alerts.ts` (`useAlerts`,
`useUnacknowledgedAlertCount`, `useAcknowledgeAlert`), типы
`Geofence`/`GeofencePoint`/`Alert`/`AlertFilter` в `types/index.ts`, страницы
`pages/Geofences.tsx` (таблица + форма + карта-редактор
`components/geofence/GeofenceMapEditor.tsx` на MapLibre) и `pages/Alerts.tsx` (фильтры,
пагинация, подтверждение), бейдж неподтверждённых в `MainLayout`. SSE-событие —
см. §4.6 (`alert.created`).

---

### 4.10. Удалённое управление (G10) — ✅ РЕАЛИЗОВАНО, ВЫКАЧЕНО И ПРОВЕРЕНО НА УСТРОЙСТВЕ

> **Статус:** контур реализован полностью и **выкачен на прод `qmdm.qrity.kz`**, сквозной
> прогон на живом устройстве `RF8N90KMN9J` пройден (2026-11-20). Серверная часть (G10.1) —
> миграции **V29** + **V30**, контур устройств R17–R20, контур панели RT1–RT4, аудит
> `REMOTE_SESSION`, SSE `remote.session`, watchdog от «вечных» сессий. Клиент (G10.2 + G10.1b) —
> политика, протокол, машина состояний, источник кадров, приёмник ввода, транспорт OkHttp,
> foreground-сервис с уведомлением-индикатором. Панель (G10.3) —
> `api/remoteSessions.ts`, `hooks/useRemoteStream.ts`, `components/remote/**`.
> **Техдолги №37 и №38 закрыты, ВЫКАЧЕНЫ И ПРОВЕРЕНЫ НА УСТРОЙСТВЕ** (2026-11-20): **V30
> применена** (`30|30|t`), прогон дал кадр **384×854** / **36.3 КБ** / **2.39 fps** / **0.71 Мбит/с**
> (до №38 — 854×1850 / ~101 КБ / 1.97 fps / 1.65 Мбит/с) и `framesSent=18` при остановке
> с панели (было `NULL`); устройство **0 FATAL**. Разбор решений (почему WebSocket, а не
> WebRTC/Janus; почему `takeScreenshot`, а не `MediaProjection`) —
> `memory-bank/adr-004-remote-control-transport.md` (§«G10.4-бис» — результаты выкатки и прогона;
> §«G10.4» — исходные замеры дефектов).
>
> **Прогон на устройстве нашёл 4 дефекта, невидимых статикой (все исправлены):** push уходил
> не в тот топик (сессия вечно `PENDING`); HMAC-фильтр отклонял WS-рукопожатие панели (браузер
> не может передать `X-Signature`); «мёртвый» лимит буфера Tomcat 8 КБ рвал соединение на
> кадре 134 КБ; одноразовый тикет. **Итог E2E:** `PENDING → ACTIVE (0 с) → кадр 67 691 байт
> JPEG → ввод → CLOSED/STOP`, Device Owner сохранён, регрессий нет.
>
> **Contract Guard пройден:** снимок `api-surface.txt` — дифф **только добавления**
> (7 маршрутов: R17–R19, RT1–RT4), удалений/переименований нет. Правки №37/№38 форму
> маршрутов **не меняли** (поля DTO), поэтому снимок остался валиден и после выкатки
> (`exempt`-путь и порядок правил `SecurityConfig` не изменялись).
>
> **Прогон №37/№38 (2026-11-20):** `PENDING → ACTIVE (0 с)` → 12 кадров → ввод → `CLOSED/STOP`;
> кадр **384×854 / 36.3 КБ**, **2.39 fps**, **0.71 Мбит/с**; `framesSent=**18**`; тикет на
> закрытую сессию → **409**; уведомление-индикатор (`NOTIFICATION_ID = 114`) снимается
> при остановке; **0 FATAL** на устройстве.

**Панель (G10.3, 2026-11-19) — реализована:** `api/remoteSessions.ts` (RT1–RT4),
`hooks/useRemoteStream.ts`, `components/remote/**` (`RemoteControlPanel`,
`RemoteSessionDialog`, `RemoteScreenView`, `remoteControlProtocol`), SSE `remote.session`.
**Формат ввода (обязателен к синхронности клиент ↔ панель):**

| Сообщение | Форма | Смысл |
|---|---|---|
| `down` | `{"t":"down","x":<0..1>,"y":<0..1>}` | одиночное касание (выполняется **один** раз) |
| `move` | `{"t":"move","x":…,"y":…,"toX":…,"toY":…,"d":<мс>}` | протаскивание **одним** атомарным жестом |
| `up` | `{"t":"up","x":…,"y":…}` | завершение касания — на устройстве **no-op** |
| `key` | `{"t":"key","action":"back"\|"home"\|"recents"\|"notifications"}` | системная клавиша |
| `text` | `{"t":"text","v":"<строка>"}` | ввод в поле в фокусе (**не логируется никогда**) |

Кадры — **сырой JPEG** бинарным сообщением (не base64, без заголовка).

> **Снимок экрана в панели (2026-12-05).** В окне «Экран устройства» есть кнопка
> **«Снимок экрана»**: она сохраняет **текущий кадр потока** (сырой JPEG из WebSocket) как файл
> `screenshot-<устройство>-yyyyMMdd-HHmmss.jpg`. Это **клиентское** действие — показанный кадр
> уже получен по сессии (она видима на устройстве и аудируется как `REMOTE_SESSION`); отдельного
> запроса к устройству и записи в аудит оно не создаёт. Доступно любой роли, допущенной к
> наблюдению (`ADMIN`/`OPERATOR`). Кадр **потока** (ограничен `maxLongSide`, сжатие q60) — не то же
> самое, что полноразмерный серверный артефакт от команды `REQUEST_SCREENSHOT` (§4.2, режим
> «Удалённая поддержка» §4.8a): тот асинхронный и сохраняется на сервере с ретеншеном.


**Контур устройств (`/rest/**`) — аддитивно, HMAC обязателен:**

| # | Метод | Путь | Смысл | Коды |
|---|---|---|---|---|
| R17 | POST | `/rest/remote/claim/{number}` | готовность подтверждена → одноразовый `sessionToken` (TTL из настроек) | `200`; `404` нет живой сессии; `409` Android < 11; `403` политика запрещает снимки |
| R18 | GET | `/rest/remote/config/{number}` | параметры текущей сессии **без токена** | `200`; `404` нет живой сессии |
| R19 | POST | `/rest/remote/close/{number}` | отчёт о закрытии: причина + счётчик кадров | `200`; `404` нет живой сессии. **Уточнение (техдолг №37):** при остановке сессии с панели (RT3) отчёт уже не доходит, поэтому `framesSent` заполняет **сервер** (он пересылает каждый кадр); отчёт устройства при этом имеет приоритет |
| R20 | WS | `wss://<host>/rest/remote/stream?token=<sessionToken>` (устройство) <br> `…?ticket=<ticket>&sessionId=<id>` (панель) | кадры (binary JPEG) устройство → панель; ввод (text) панель → устройство | ✅ **реализовано (G10.1b)**: `400`/handshake-отказ при неверном токене/тикете; соединение закрывается при закрытии сессии |

> **R20 и HMAC-подпись (уточнено 2026-11-20 по прогону на проде).** Рукопожатие WebSocket
> **исключено из HMAC-проверки** (`HmacSignatureFilter`: заголовок `Upgrade: websocket`).
> Причина: браузер **не может** передать `X-Signature`/`X-Timestamp` при открытии WebSocket,
> поэтому панель физически не способна пройти подпись — на проде (`REQUIRE_SIGNATURE=true`)
> это давало **401** на `wss`. Аутентификация здесь **своя и не слабее**: устройство
> предъявляет одноразовый токен (выданный по HMAC-подписанному `claim`), панель — одноразовый
> тикет JWT-контура; оба проверяются в `RemoteSessionHandshakeInterceptor` **до** открытия
> соединения (constant-time, привязка к сессии, роль из БД). Исключение срабатывает **только**
> на настоящее рукопожатие (покрыто тестами, включая «обманку» `Upgrade: h2c`).
>
> **Размер сообщения R20 (важно для клиентов).** Лимит задаётся контейнеру явно:
> **binary ≤ 2 МБ**, text ≤ 64 КБ. Дефолт Tomcat (**8 КБ**) недостаточен: реальный кадр
> портретного экрана 854×1850 q60 — **~131 КБ** (замер на `RF8N90KMN9J`), и на дефолте
> соединение рвалось сразу после открытия
> (`No async message support and buffer too small`). Замер в ADR-004 (25–37 КБ) относился к
> **ландшафтному** 480p.

> **R20 — почему два разных параметра аутентификации.** Это не «разнобой», а следствие того,
> **кто** подключается. Устройство доказывает идентичность HMAC-подписью на шаге `claim` и
> получает одноразовый `token`; панель уже аутентифицирована JWT, но браузерный WebSocket
> **не может** передать заголовок `Authorization`, поэтому обменивает JWT на короткоживущий
> `ticket` (RT4). Токен устройства панели не выдаётся: это секрет другого конца сессии.
>
> **Роль проверяется повторно на рукопожатии** (не только при выдаче тикета): между выдачей и
> подключением роль могла измениться, поэтому понижение прав вступает в силу немедленно.
>
> **Право на ввод — из записи сессии, а не из запроса.** `injectionAllowed` выставлено при
> запросе сессии (роль ADMIN) и кладётся в атрибуты соединения. Сообщения ввода от OPERATOR
> **не пересылаются устройству вовсе** — «отфильтровать на клиенте» было бы защитой на
> стороне, которую как раз и проверяем.
>
> **Что куда идёт.** Кадры (binary) принимаются **только от устройства** (иначе панель могла бы
> подсунуть изображение «как будто это экран устройства»); ввод (text) — **только от панели**.
> Лимиты: кадр ≤ 2 МБ (после №38 ожидаемый кадр ~26 КБ; до исправления портретный был
> ~101–131 КБ), команда ввода ≤ 4096 символов.
>
> **Жизненный цикл соединения.** Одно соединение на роль: новое **заменяет** старое (иначе два
> потока кадров одного устройства делали бы неопределённым «кто смотрит»). При закрытии сессии
> (`stop`, TTL, отчёт устройства) сервер закрывает **оба** соединения сразу — панель не должна
> видеть последний кадр как живой. Разрыв соединения устройства закрывает сессию со статусом
> `FAILED` (причина `ERROR`): снимать больше нечем, а устройство нельзя оставить «занятым».
>
> **Маршрутизация — в памяти инстанса** (`RemoteSessionRegistry`), реестр **не** хранит кадры.
> Fan-out через брокер вводится при **> 1 инстанса backend** (ADR-004, ADR-002): сейчас это
> добавило бы к каждому кадру лишний hop и точку отказа. Обработчик — «голый»
> `WebSocketHandler`, **не STOMP**: назначения и брокер-посредник здесь не нужны, а защищать
> пришлось бы ещё один слой.

> **Почему токен выдаёт `claim`, а не push.** Push идёт через брокер (MQTT или polling) —
> это не место для секретов (`04-security-mdm.md` §7). Токен выдаётся по HMAC-подписанному
> вызову, после **повторной** проверки политики: между запросом панели и ответом устройства
> конфигурация могла измениться.
>
> **Почему `config` не отдаёт токен.** Повторная выдача токена «по запросу» позволила бы
> возобновить уже завершённый доступ к экрану.

**Контур панели (`/api/**`) — JWT + authority:**

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| RT1 | POST | `/api/devices/{deviceId}/remote-sessions` | `RemoteSessionRequest` (опц.) | `201` + `RemoteSessionDto` | `device:write` + **ADMIN/OPERATOR** |
| RT2 | GET | `/api/devices/{deviceId}/remote-sessions` | — | `List<RemoteSessionDto>` | `device:read` + **ADMIN/OPERATOR** |
| RT3 | DELETE | `/api/remote-sessions/{id}` | — | `RemoteSessionDto` (закрытая) | `device:write` + **ADMIN/OPERATOR** |
| RT4 | POST | `/api/remote-sessions/{id}/ticket` | — | `{ticket, expiresAt, expiresAtIso, sessionId, streamPath}` | `device:read` + **ADMIN/OPERATOR** (`403` для VIEWER, `404` нет сессии, `409` сессия закрыта) — **G10.1b** |

> **Зачем RT4, если контур устройств уже выдаёт токен.** Браузерный WebSocket **не может**
> передать заголовок `Authorization`, а токен сессии — это секрет **другого** конца
> (устройства), и панель его получать не должна. RT4 выдаёт одноразовый тикет тем же
> механизмом, что SSE-поток (`POST /api/events/ticket`): 30 секунд, одноразовый, привязан
> к пользователю. **Отдельный тикет, а не переиспользование SSE-тикета:** SSE открывает
> поток событий панели, RT4 — изображение экрана устройства; разные области доступа не
> должны открываться одним ключом, иначе «право на события» незаметно превращалось бы в
> «право на экран».
>
> **Проверка при выдаче тикета (`assertStreamAccessible`).** Роль и живость сессии
> проверяются **до** выдачи: иначе панель получала бы ключ, отклоняемый на рукопожатии, и
> отказ выглядел бы как сбой соединения вместо запрета.

**Guard'ы (контрактные коды, покрыты тестами):** `apiLevel < 30` → **409**;
`disableScreenshots = true` → **403**; роль **VIEWER** → **403**; уже есть живая сессия
на устройстве → **409**; устройство не найдено → **404**; чужая/закрытая сессия при
`claim`/`close` → **404** (токен не «оживляется»); **MQTT недоступен → 503** (см. ниже).

> **F1 (2026-12-03): без MQTT сессия не создаётся — `503` с причиной.** Живой экран нельзя
> доставить 15-минутным опросом: TTL сессии (по умолчанию 600 с) истекает раньше, чем
> устройство опросит сервер (900 с), а watchdog закрывает «мёртвую» `PENDING`-сессию (и она
> же блокировала бы повторный запуск ответом `409`). Поэтому `startSession` проверяет
> состояние канала **до** создания сессии и подтверждает `Delivery.PUBLISHED` **после**
> публикации: иначе — `503 SERVICE_UNAVAILABLE` с текстом причины
> (`MqttStatusDto.lastError`). Транзакция откатывается, «мёртвых» сессий не остаётся.
> Текст сообщения содержит причину для администратора — это не утечка: брокер отвечает
> `not authorised`/`Connection refused`, секретов в тексте нет.

> **Порядок правил в `SecurityConfig` — часть контракта.** Правила сессий стоят **выше**
> общих `/api/devices/**`: Spring Security применяет **первое совпавшее** правило, поэтому
> при обратном порядке VIEWER прошёл бы по общему «GET — все роли».

**`RemoteSessionRequest`** (RT1): `fps` (`@Min 1`, `@Max 15`), `maxWidth` (`@Min 320`,
`@Max 1920`). Значения только **сужают** серверные пределы: клиент может попросить реже и
мельче (слабый канал), но не чаще и крупнее — иначе сломает и устройство (платформенный
rate-limit `takeScreenshot`), и канал.

**`RemoteSessionDto`** (`dto/remote/`): `id`, `deviceId`, `requestedBy`, `status`
(`PENDING|ACTIVE|CLOSED|FAILED`), `closeReason` (`STOP|TTL|HEARTBEAT|ERROR|USER`), `fps`,
`maxWidth`, `ttlSeconds`, `framesSent` (**агрегат**, не кадры), `injectionAllowed`,
`errorMessage`, `createdAt`, `startedAt`, `closedAt`. **Токена и его хеша в DTO нет.**

**`RemoteClaimResponse`** (R17): `sessionId`, `sessionToken`, `expiresAt` (epoch ms),
`expiresAtIso`, `fps`, `maxWidth` (**legacy** — ширина), `maxLongSide` (**длинная сторона**,
техдолг №38), `injectionAllowed`, `streamPath`.

**`injectionAllowed` — отражение права, а не подсказка UI.** Управление (инъекция) — только
`ROLE_ADMIN`: она позволяет нажать любую кнопку в UI устройства, включая необратимые
действия (фактически `WIPE_DEVICE` с задержкой, `04-security-mdm.md` §3.1). OPERATOR
смотрит, VIEWER не подключается вовсе.

**Модель:** `remote_sessions` (V29) — `id`, `device_id`, `requested_by`, `status`,
`close_reason`, **`token_hash`** (SHA-256; сам токен не хранится), `fps`, `max_width`
(**legacy**), `max_long_side` (**V30**, nullable; длинная сторона кадра — техдолг №38),
`ttl_seconds`, `frames_sent`, `injection_allowed`, `error_message`, `created_at`,
`started_at`, `closed_at`. **Кадры не сохраняются** (live-only); `frames_sent` при остановке
с панели заполняет серверный счётчик — техдолг №37.

**Настройки** (несекретные, `app_settings`, меняются без пересборки): `remote.session.ttl.seconds`
(600), `remote.session.fps` (**3** — по замеру платформенного rate-limit), `remote.session.max.width`
(854 ≈ 480p; **legacy**), `remote.session.max.long.side` (**854** — предельная **длинная**
сторона кадра, миграция **V30**, техдолг №38; при отсутствии ключа берётся legacy-ширина),
`remote.session.retention.days` (30).

**Аудит:** `REMOTE_SESSION`, `entityId` = `deviceId`, фазы `requested`/`stopped`/`ttl_expired`;
`details`: `sessionId`, `phase`, `injectionAllowed`|`closed` — **без кадров и текста ввода**.

**SSE:** `remote.session` (`meta.status` = `requested|active|closed|failed`), аудитория
**ADMIN/OPERATOR** (факт сессии, не кадры).

**Watchdog — `job/RemoteSessionWatchdogJob`:** раз в минуту закрывает незакрытые сессии
старше их TTL (причина `TTL`), иначе панель показывала бы фантомную сессию, а устройство
нельзя было бы подключить повторно (409). Ретеншен записей — 05:45, только `CLOSED`.

**Клиент (G10.2 + G10.1b, реализовано 2026-11-19):** `remote/RemoteControlPolicy` (чистые
функции, **тесты**: пейсинг/клампы/право ввода/координаты/TTL), `RemoteControlProtocol` (разбор
команд на **Jackson** — в JVM-тестах `org.json` не работает), `RemoteControlSession` (машина
состояний + цикл кадров + идемпотентное закрытие; **без Android-зависимостей** — 0 импортов
Android), `TimeSource`/`SystemTimeSource` (часы подменяемы ⇒ TTL проверяется детерминированно),
`FrameSource`/`AccessibilityFrameSource` (`takeScreenshot`, API 30+, downscale, JPEG q60,
`errorCode=3` = backpressure), `InputSink`/`AccessibilityInputSink` (`dispatchGesture` —
**успех только по callback**, `ACTION_SET_TEXT` — текст не логируется),
`TransportChannel`/`OkHttpTransportChannel` (`wss` через **тот же базовый OkHttp**
(`ServerServiceKeeper.baseClient()`), что и REST ⇒ политика TLS и интерцепторы не расходя­
тся), `RemoteSessionGateway`/`ServerRemoteSessionGateway` (**связка конвейера**:
`claim` → токен → `wss` → отчёт о закрытии; различает **отказ политики** (`403`/`409` — повтор
бессмысленен) и **сбой связи** (ретрай + fallback на вторичный сервер)),
`RemoteControlStarter` (проверка API, идемпотентный стоп), `RemoteControlService`
(foreground, `NOTIFICATION_ID = 114`, уведомление-индикатор с действием «Остановить»;
конвейер `claim → WS → кадры` **замкнут** — `createSession` под `@RequiresApi(30)`),
DTO `RemoteClaim*`/`RemoteClose*` в `launcher/json/**` (keep-правило R8), методы
`ServerService.claimRemoteSession`/`closeRemoteSession`, типы
`PushMessage.startRemoteControl`/`stopRemoteControl` и проводка в `PushNotificationProcessor`.
`canPerformGestures="true"` **добавлен и доказан спайком**. **Тесты клиента 81 (+9)**, release
APK **4.46 MB**, **lint — 0 ошибок** (закрыл 6 дефектов двух волн: `startForegroundService`
при `minSdk 16`, тип FGS при `targetSdk 30`, `MissingTranslation`, `NewApi` ×3).
Замеры кадров/жестов — `adr-004` §«Спайк G10.0».

---

### 4.11. Политики безопасности (G9) — CA-сертификаты, шифрование, VPN

> **Статус:** реализовано (2026-11-22), миграция **V32**. Полный разбор решений — `adr-005-security-policies.md`.
> Задача закрывает пробелы G9 из `competitive-analysis.md` §3.

**Границы контракта (обязательно к соблюдению):**

1. **Только публичные CA** передаются через панель; содержимое с `PRIVATE KEY` сервер отвергает (**400**).
   Приватные ключи и пароли VPN через панель не идут никогда (`04-security-mdm.md` §1, §4).
2. **`requireEncryption` — требование, а не «включение»**: на FBE-устройствах шифрование уже включено,
   `setStorageEncryption` — no-op. Фактический статус приходит отчётом устройства → compliance.
3. **VPN-lockdown применяется только при установленном VPN-пакете** (иначе потеря связи с устройством,
   §3). Панель передаёт флаги, не профиль.

**Контур панели (`/api/**`) — JWT + роли:**

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| C1 | GET | `/api/certificates` | — | `List<CertificateDto>` | `device:read` |
| C2 | GET | `/api/certificates/{id}` | — | `CertificateDto` | `device:read`; нет → `404` |
| C3 | POST | `/api/certificates` | `CertificateUploadRequest` (`@Valid`) | `CertificateDto` | **только `ROLE_ADMIN`**; дубликат (sha256) → та же запись; приватный ключ/невалидный X.509 → `400` |
| C4 | DELETE | `/api/certificates/{id}` | — | `204` | **только `ROLE_ADMIN`**; нет → `404` |

- **`CertificateDto`** (`dto/certificate/`): `id`, `name`, `subject`, `issuer`, `serial`, `notBefore`,
  `notAfter`, `sha256`, `expired` (вычисляется на сервере), `createdBy`, `createdAt`,
  `usedByConfigurations` (сколько конфигураций используют). **Содержимого PEM в DTO нет** —
  панели нужны метаданные, сам сертификат устройство читает через `/rest/**`.
- **`CertificateUploadRequest`**: `name` (≤255, опц.), `pem` (`@NotBlank`, ≤65536).
- **Аудит:** `UPLOAD`/`DELETE` · `CERTIFICATE` (новый `AuditService.ENTITY_CERTIFICATE`),
  в `details` — только имя/subject. Секретов нет.
- **Снимок API-поверхности (`api-surface.txt`) перегенерирован:** дифф — **только добавления**.

**Контур устройств (`/rest/**`) — публичный, HMAC обязателен:**

| # | Метод | Путь | Смысл | Коды |
|---|---|---|---|---|
| R21 | POST | `/rest/devicesecurity/public/{number}` | отчёт устройства о состоянии безопасности | `200`; `403` для незарегистрированного устройства |

- **`DeviceSecurityReport`** (`dto/hmdm/`, `launcher/json/`): `encryptionStatus`
  (`ENCRYPTED`/`UNENCRYPTED`/`UNKNOWN`), `vpnActive`, `vpnPackage`, `caCount`,
  `installedCaSha256`, `bondedBluetoothDevices` (V43: MAC сопряжённых для Bluetooth allowlist),
  **`rooted`** (2026-12-11: обнаружен root/отладочная сборка ОС → compliance `DEVICE_ROOTED`),
  **`totpEnabled`** (2026-12-12, **V49** — `plan-device-totp-status.md`): включён ли второй фактор **на устройстве**
  (информационно; `null` при отсутствии поля = «нет данных», а не «выключено»; секрет и коды не передаются).
  **Секретов не содержит** — только состояние и счётчики.
- Сервер нормализует статус шифрования к допустимому набору (недоверенный ввод) и пишет
  `devices.security_*`; compliance пересчитывается сразу.
- **CA-сертификаты раздаются вместе с конфигурацией:** `ServerConfig.caCertificates[]` (`name`,
  `sha256`, `pem`) — заполняется в `DeviceService`. Устройство сверяет SHA-256 перед установкой.
  **Хеш — от нормализованной PEM-строки** (не DER!): иначе проверка на клиенте не совпадёт.

**Поля конфигурации (аддитивно, `03-api-contracts.md` §4.3):** `requireEncryption`,
`passwordMinLength`, `passwordExpirationDays`, `keyguardTimeoutSecs`, `vpnEnabled`, `vpnPackage`,
`vpnAlwaysOn`, `vpnLockdown` (в `ConfigurationRequest` / `ConfigurationResponse` / `ServerConfig`),
плюс `certificateIds` (запрос) и `certificates` (ответ, метаданные).

**DTO устройства:** `DeviceDTO` расширен `securityEncryptionStatus`, `securityVpnActive`,
`securityCaCount`, `securityReportedAt`, **`securityRooted`** (2026-12-11, V45),
**`securityTotpEnabled`** (2026-12-12, **V49**) (аддитивно).

**Compliance (B1.1, расширение):** новые коды `ENCRYPTION_DISABLED`, `VPN_NOT_ACTIVE`,
`CERT_MISSING`, **`BLUETOOTH_UNEXPECTED_DEVICE`** (V43: сопряжено устройство вне allowlist),
**`DEVICE_ROOTED`** (2026-12-11: обнаружен root или отладочная сборка ОС — нарушение **без выключателя**,
то есть не гейтится флагом политики; V45), **`MONITORING_INACTIVE`** (2026-12-12, **V50**, P3: accessibility-сервис
MDM выключен, а политика «запрет приложений вне списка» требует контроля foreground — «слепая зона»).
Требование мониторинга **выводится из `blockUnlistedApps`** (отдельного тумблера нет); отсутствие данных
(`securityAccessibilityEnabled = null`, старый APK) нарушением **не** считается («нет данных» ≠ «выключено»).
Требование шифрования/VPN без отчёта → `UNKNOWN` (оценить нельзя), а не
ложное нарушение; требование CA не действует, если к конфигурации ничего не привязано.

**Клиент (Android):** `helper/SecurityPolicyManager` (`applyAndReport`: CA → VPN → отчёт),
клиентские DTO `CaCertificate`/`DeviceSecurityReport` в `launcher/json/**` (keep-правило R8),
`ServerService.reportDeviceSecurity`, вызов из `ConfigUpdater.updatePolicies()` (primary → secondary).
Каждый вызов под API-guard (`installCaCert` ≥ 21, `setAlwaysOnVpnPackage` ≥ 24) при `minSdk 16`.

---

### 4.12. Лицензирование (офлайн-модель) — `LicenseController` (`/api/license`)

**Новое (2026-12-02).** Ограничение использования продукта по **числу абонентов** (управляемых
устройств) и **сроку**. Модель — **офлайн**: лицензия это подписанный Ed25519-файл, проверяемый
локально встроенным публичным ключом; запросов к серверу вендора нет. Разбор решений —
`memory-bank/adr-011-licensing.md`.

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| LIC1 | GET | `/api/license` | — | `LicenseStatusDto` | `device:read` (все роли) |
| LIC2 | POST | `/api/license/reload` | — | `LicenseStatusDto` | **только `ROLE_ADMIN`** + аудит `UPDATE`/`LICENSE` |
| LIC3 | POST | `/api/license` | `multipart/form-data` (`file` — подписанный JSON) | `LicenseStatusDto` | **только `ROLE_ADMIN`** + аудит `UPDATE`/`LICENSE` (**2026-12-07**) |
| LIC4 | DELETE | `/api/license` | — | `LicenseStatusDto` | **только `ROLE_ADMIN`** + аудит `DELETE`/`LICENSE` (**2026-12-07**) |

> **Загрузка лицензии из панели (LIC3, 2026-12-07).** Ранее (ADR-011 §2, п.8) загрузка была
> **отклонена** — лицензия только читалась из файла/строки. Пересмотрено владельцем: администратор
> загружает подписанный JSON прямо в панели, **путь на сборке (`QMDM_LICENSE_FILE`) не обязателен**.
> Содержимое хранится в `app_settings` (ключ `license.content`) и становится **основным источником**;
> приоритет: **БД (панель) → `QMDM_LICENSE` (inline) → `QMDM_LICENSE_FILE` (файл)**.
> **Валидация обязательна:** размер ≤ `qmdm.license.max-upload-bytes`; содержимое разбирается как
> конверт лицензии, проходит **полную** криптопроверку (подпись Ed25519 + отпечаток) **до** сохранения;
> при `MALFORMED`/`UNSUPPORTED_FORMAT`/`INVALID_SIGNATURE`/`FINGERPRINT_MISMATCH` → **`400` и файл НЕ
> сохраняется** (битый файл не должен «сломать» действующую лицензию). Лицензия с корректной подписью,
> но вне срока (истёкшая/не начавшаяся) — принимается. LIC4 возвращает источник к env.
> Загрузка разрешена даже при блокирующем состоянии (`LicenseOperationPolicy` пропускает `/api/license/**`).

**`LicenseStatusDto`** (`dto/license/`): `configured` (Boolean), `state`
(`VALID|EXPIRING|GRACE|EXPIRED|NOT_STARTED|NO_LICENSE|INVALID|FINGERPRINT_MISMATCH`),
`blocking` (Boolean), `customer`, `licenseId`, `validFrom`/`validUntil` (`yyyy-MM-dd`),
`daysLeft` (Long), `used` (long), `limit` (Integer), `overLimit` (Boolean), `features` (List),
`instanceFingerprint`, **`licenseSource`** (`PANEL|FILE|INLINE|NONE` — откуда взята лицензия, **2026-12-07**),
`message`. **Секретов нет** — только данные о правах; отпечаток установки
не секрет (его передают вендору для выпуска).

**Поведение (enforcement, режим `qmdm.license.enforcement=hard`):**

| Состояние | Панель | Команды устройству | Enrollment (`/rest/**` config) |
|---|---|---|---|
| `VALID`/`EXPIRING`/`GRACE` | полный доступ (по ролям) | все | по лимиту |
| превышен лимит (`overLimit`) | полный доступ | все | **новые устройства — `403`** (create/import/enrollment) |
| `EXPIRED`/`NO_LICENSE`/`NOT_STARTED`/`INVALID`/`FINGERPRINT_MISMATCH` | **read-only** + выгрузка отчётов + `/api/license` (статус, **загрузка LIC3**, сброс LIC4) + `reload` + login | **только `WIPE_DEVICE`** (factory reset) | `403` |

Точки применения: `DeviceService.getHmdmConfigForDevice` (enrollment), `DeviceService.sendCommand`
и `prepareCommandToDevice` (whitelist `WIPE_DEVICE`), `DeviceController.createDevice`/`importDevices`
(лимит), `LicenseGuard` (фильтр `read-only` на `/api/**` и `/rest/**`). Канал доставки `WIPE_DEVICE`
(`GET /rest/notifications/device/{number}`) остаётся живым.

**Конфигурация (только env, `04-security-mdm.md` §4):** `QMDM_LICENSE_FILE` (**необязателен** — лицензию
можно загрузить в панели), `QMDM_LICENSE`
(inline base64), `QMDM_LICENSE_PUBLIC_KEY` (PEM/SPKI; **не секрет** — приватный ключ в продукт не
попадает), `QMDM_LICENSE_INSTANCE_FILE`, `QMDM_LICENSE_ENFORCEMENT` (по умолчанию `hard`),
`QMDM_LICENSE_GRACE_DAYS`, `QMDM_LICENSE_EXPIRING_DAYS`, `QMDM_LICENSE_RECHECK_MS`,
`QMDM_LICENSE_MAX_UPLOAD_BYTES` (лимит размера загрузки через панель, по умолчанию `262144`).

**Настройки в БД (`app_settings`, без миграции):** `license.instance.id` (отпечаток установки),
`license.last.seen.at` (анти-откат часов), **`license.content`** (лицензия, загруженная через панель, **2026-12-07**).

**Метрики (G7):** `qmdm_license_devices_used`, `qmdm_license_devices_limit`,
`qmdm_license_days_left` (`-1` — неизвестно).

**Формат файла лицензии** (`tools/license-issuer/`) и каноническая строка подписи — в
`tools/license-issuer/README.md`; канонизация обязана совпадать с
`com.qmdm.license.LicenseCanonicalizer`.

---

### 4.13. Профили устройств — `ProfileController` (`/api/profiles`) и назначения (2026-12-14)

**SOTI-подобная модель.** Профиль — набор настроек-**переопределений**, который назначается на
узел дерева групп или на конкретное устройство и применяется **поверх конфигурации**, имея
**приоритет над ней**. Разбор решений — `memory-bank/adr-022-device-profiles.md`, спецификация —
`memory-bank/plan-device-profiles.md`.

**Правила приоритета (обязательны к соблюдению во всех слоях):**

1. `DEVICE` сильнее `GROUP`;
2. среди групповых сильнее более **глубокий** узел;
3. внутри одного уровня — `priority` (**меньше = сильнее**; он равен порядку в панели);
4. при равенстве — по `profileId` (детерминизм);
5. конфигурация — база (низший приоритет);
6. слияние **по полям**: побеждает сильнейший профиль, задающий **это** поле.

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| PR1 | GET | `/api/profiles` | query `search` (имя/описание) | `List<DeviceProfileDto>` | `device:read` (все роли) |
| PR2 | GET | `/api/profiles/fields` | — | `List<ProfileFieldDto>` (схема формы) | `device:read` |
| PR3 | GET | `/api/profiles/{id}` | — | `DeviceProfileDto` | `device:read`; нет → `404` |
| PR4 | GET | `/api/profiles/{id}/assignments` | — | `List<ProfileAssignmentDto>` | `device:read` |
| PR5 | POST | `/api/profiles` | `DeviceProfileRequest` (`@Valid`) | `DeviceProfileDto` | `device:write` (ADMIN/OPERATOR); дубликат имени → `409` |
| PR6 | PUT | `/api/profiles/{id}` | `DeviceProfileRequest` | `DeviceProfileDto` | `device:write`; нет → `404`; дубликат → `409` |
| PR7 | DELETE | `/api/profiles/{id}` | — | `204` | `device:delete` (**ADMIN**) + аудит |
| PR8 | GET | `/api/groups/{id}/profiles` | — | `List<ProfileAssignmentDto>` | все роли; нет узла → `404` |
| PR9 | PUT | `/api/groups/{id}/profiles` | `ProfileAssignOrderRequest` | `List<ProfileAssignmentDto>` | ADMIN/OPERATOR; нет узла → `404` |
| PR10 | GET | `/api/devices/{deviceId}/profiles` | — | `List<ProfileAssignmentDto>` (включая групповые и унаследованные) | `device:read` |
| PR11 | PUT | `/api/devices/{deviceId}/profiles` | `ProfileAssignOrderRequest` | `List<ProfileAssignmentDto>` | `device:write` |
| PR12 | GET | `/api/devices/{deviceId}/effective-settings` | — | `EffectiveSettingsDto` | `device:read`; нет устройства → `404` |

**Phase 2/3 (2026-12-14): серверные политики, опасные поля, коллекции, шаблоны, экспорт/импорт, симулятор.**
Форма уже существующих маршрутов не менялась (аддитивные поля DTO). Новые маршруты:

| # | Метод | Путь | Запрос | Ответ | Доступ / коды |
|---|---|---|---|---|---|
| PC1 | GET | `/api/profiles/{id}/collections` | — | `List<ProfileCollectionItemDto>` | `device:read`; нет профиля → `404` |
| PC2 | PUT | `/api/profiles/{id}/collections` | `ProfileCollectionsRequest` (`items`, `confirmDangerous`) | `List<ProfileCollectionItemDto>` | `device:write`; коллекция `APN` без подтверждения/ADMIN → `403`; неизвестный вид/стратегия, превышение лимита (200 на вид), битый payload → `400`. Сервер рассылает `configUpdated` затронутым устройствам |
| PC3 | GET | `/api/profiles/{id}/collections/catalog` | query `configurationId`, `kind` | `List<ProfileCollectionCatalogItemDto>` | `device:read`; неизвестная конфигурация → `404`, неизвестный вид → `400` |
| PT1 | GET | `/api/profiles/templates` | — | `List<ProfileTemplateDto>` | `device:read` |
| PT2 | POST | `/api/profiles/templates/{key}/apply` | query `confirmDangerous` (опц.) | `DeviceProfileDto` | `device:write`; опасный шаблон без ADMIN/подтверждения → `403`; нет шаблона → `404` |
| PE1 | GET | `/api/profiles/{id}/export` | — | `ProfileExportDto` | `device:read`; аудит `EXPORT`/`PROFILE` |
| PI1 | POST | `/api/profiles/import` | `ProfileImportRequest` (`overwrite`, `confirmDangerous`) | `DeviceProfileDto` | `device:write`; дубликат имени без `overwrite` → `409`; неизвестное поле → `400`; опасное поле без ADMIN/подтверждения → `403` |
| PS1 | POST | `/api/profiles/simulate` | `ProfileSimulateRequest` (`configurationId`, `profileIds`) | `ProfileSimulationDto` | `device:read`; **ничего не сохраняется** |

**Серверные политики в профиле (Phase 2).** `ProfileFieldRegistry` дополнен **опасными** полями
(`newServerUrl`, `vpn*`, `restrictions`, `usbStorage`-источники, `adminTotpAllowed`,
`disableScreenshots`, `permissive`, требования к паролю, `factoryReset`/`reboot`/`lock`/
`lockMessage`/`passwordReset`, `pushOptions`, `keepaliveTime`, Bluetooth allowlist,
`appPermissions`) и объединён с новым `PolicyFieldRegistry` (поля, которые читает **только сервер**:
`logRetentionDays`, `detailedInfoRetentionDays`, `compliance*`) в `ProfileFieldCatalog`.
Правила опасных полей: только уровень `DEVICE` (`400` при назначении на группу), запись — ADMIN
(authority `device:delete`) **и** `confirmDangerous=true` (иначе `403`), а резолвер дополнительно
пропускает опасное поле группового профиля (`effective-settings.blockedFields`).
Серверные значения читаются **видом** (`ServerPolicyView`), сущность `Configuration` не мутируется:
`ComplianceService` (включая требование «мониторинг активен» и `usbStorageBlocked`),
`DeviceLogRetentionJob`, `DetailedInfoRetentionJob`.
Контур устройства (`/rest/**`, `ServerConfig`) **не менялся** — клиент правок не требует.

**Коллекции профиля (Phase 3).** `device_profile_collections` (V53): `kind` (`APPLICATIONS`,
`FILES`, `APN`, `ACTIONS`, `APPLICATION_SETTINGS`), `strategy` (`ADD`/`EXCLUDE`/`REPLACE`),
`item_key` (ключ идентичности), `payload` (JSONB — элемент как DTO конфигурации). Порядок: база
(конфигурация) → профили от сильнейшего к слабейшему; судьбу элемента решает **сильнейший**
профиль, который о нём высказался (`CollectionMergePolicy`). Элементы **выбираются из
конфигурации** (`PC3`), а не создаются в профиле: версия APK и контрольная сумма всегда те же.
Коллекция `APN` несёт пароль точки доступа — считается опасным видом (`403` без ADMIN и
подтверждения).

**Коды ошибок:** `400` — неизвестное поле профиля, значение вне границ/шаблона, пустое имя, профиль
не найден в списке назначений, не указана цель; `403` — нет прав (VIEWER на запись, не-ADMIN на
удаление); `404` — профиль/устройство/узел не найдены; `409` — имя профиля занято.
`ResponseStatusException` сохраняет свой статус (обработчик в `GlobalExceptionHandler`).

**Мутации:** `PUT` назначений — **полная замена** набора на цели (порядок списка = порядок
применения, он же сохраняется в `priority`); профили, которых нет в списке, снимаются. После любого
изменения профиля/назначения сервер публикует `configUpdated` всем затронутым устройствам
(для узла — всему поддереву) и пишет аудит `PROFILE` (`entityId` — профиль/узел/устройство;
`details` — имя, число переопределений, цель; **значений полей в аудите нет**).

**`DeviceProfileDto`**: `id`, `name`, `description`, `enabled`, `createdBy`, `createdAt`,
`updatedAt`, `settings` (`Map<String,String>` — только заданные переопределения), `groupCount`,
`deviceCount`.
**`DeviceProfileRequest`**: `name` (`@NotBlank`, ≤255), `description` (≤1000), `enabled`,
`settings` (пустое значение = снятие переопределения).
**`ProfileFieldDto`**: `key`, `label`, `section`, `type` (`BOOL|INT|STRING|ENUM`), `dangerous`,
`min`, `max`, `maxLength`, `allowed`, `hint`, `url`.
**`ProfileAssignmentDto`**: `profileId`, `profileName`, `scope` (`GROUP|DEVICE`), `targetId`,
`targetName`, `priority`, `enabled`, `settingsCount`.
**`ProfileAssignOrderRequest`**: `profileIds` (порядок от сильнейшего; ≤100).
**`EffectiveSettingsDto`**: `deviceId`, `deviceName`, `configurationId`, `configurationName`,
`profiles` (применимые, в порядке применения), `settings: List<EffectiveSettingDto>`.
**`EffectiveSettingDto`**: `key`, `label`, `section`, `type`, `value`, `baseValue`,
`source` (`CONFIG|PROFILE`), `profileId`, `profileName`, `scope`, `overridden`.

> **Контур устройства (`/rest/**`) НЕ изменился.** Профили накладываются на уже собранный
> `ServerConfig` в `DeviceService.getHmdmConfigForDevice`; Android-клиент правок не требует, форма
> ответа прежняя. Поэтому в `api-surface.txt` дифф — **только новые маршруты панели** (PR1–PR12).
>
> **Безопасность.** Профиль может задавать **только** поля из белого списка
> (`ProfileFieldRegistry`); неразрешённое поле → `400`. Опасные поля (смена сервера `newServerUrl`,
> VPN-lockdown, `restrictions`, `adminTotpAllowed`, необратимые команды) в Phase 1 **не принимаются
> вовсе**; их включение — Phase 2 и только на уровне отдельного устройства (ADR-022 §2.5).




1. Одному Java-полю соответствует одно TS-поле с тем же именем.
2. `null`-ность отражается опциональностью: `field?: string | null`.
3. Java `long` / `Long` → TS `number` (для epoch millis) — учитывать, что TS `number`
   безопасен до 2^53 (для времени достаточно).
4. Java `LocalDateTime` / `OffsetDateTime` → TS `string` (ISO-8601).
5. Перечисления: Java `enum` → TS string-literal union, а не `enum`/`any`.
6. **Запрещено** `any` в TS; при неясной форме — сузить тип или запросить уточнение.
7. При изменении Java DTO — обязательно обновить `frontend/src/types/index.ts`
   и разделы выше **в том же изменении**.

---

### 4.14. Сообщения администратора (Этап 1) — `MessageController` (`/api/messages`), 2026-12-18

Рассылка текста, который видит пользователь устройства. **Доступ: только `ROLE_ADMIN`** (URL-правило
`SecurityConfig` + `@PreAuthorize`) — канал массовой коммуникации, риск фишинга «от имени
администратора». Разбор решений — `memory-bank/adr-026-message-delivery.md`, спецификация —
`memory-bank/plan-fleet-messages.md`.

| # | Метод | Путь | Запрос | Ответ | Коды |
|---|---|---|---|---|---|
| MS1 | GET | `/api/messages/recipients` | query `target` (`DEVICE`/`GROUP`/`CONFIGURATION`/`ALL`), `deviceId`, `groupId`, `configurationId`, `includeInactive` | `MessageRecipientsDto` (`count`, `limit`, `truncated`, `sample[]`) | `200`; `400` — неизвестная цель / не указан получатель; `404` — узла группы нет |
| MS2 | POST | `/api/messages` | `MessageSendRequest` (`@Valid`) | `MessageSendResponse` (`messageId`, `recipients`, `truncated`) | `200`; `400` — получатели не найдены / текст пуст; `403` — лицензия блокирует команды; `404` — узла нет |

**Семантика.** Транспорт — **durable-очередь команд**: сервер создаёт по одной `Command(SHOW_MESSAGE)`
на устройство (TTL по умолчанию 24 ч; `5..10080`), MQTT-публикация — после коммита и лишь как ускорение.
Для этого типа `SENT` **не** ставится по факту публикации: команда остаётся `PENDING` до подтверждения
устройством (R23), поэтому офлайн-устройство получает сообщение опросом (≤15 минут). Статусы:
`PENDING → SENT` (забрал опрос) `→ DELIVERED` (показано) `→ COMPLETED` («Ознакомлен»); `EXPIRED` — срок истёк
(`CommandExpiryJob`). В ответе MS2 **нет** «доставлено/прочитано»: доставку подтверждает устройство,
статус по каждому виден в карточке устройства («Команды»).

**Цели.** `GROUP` — узел **и всё поддерево** (`GroupService.subtreeIds`); `ALL` — по умолчанию только
`ACTIVE`/`PENDING` (RETIRED/SUSPENDED — по флагу `includeInactive`); потолок **20 000** получателей,
при превышении `truncated = true`.

**Безопасность.** Аудит `MESSAGE_SEND`/`MESSAGE` (`entityId = messageId`; `details`: `target`,
`recipients`, `severity`, `requireAck`, `textLength`, `truncated`) — **текст сообщения не пишется**
(`04-security-mdm.md` §7); текст — недоверенный ввод, на устройстве показывается как plain-text,
в логи не попадает ни на сервере, ни на клиенте.

**Этап 2 реализован (2026-12-18, миграция V56):** таблица `messages` (одна запись на рассылку —
текст хранится один раз) + колонка `commands.message_id` (обычный JPQL вместо разбора JSONB:
агрегаты и отмена без native-SQL). Дополнительные маршруты (все — **только `ROLE_ADMIN`**):

| # | Метод | Путь | Ответ | Примечание |
|---|---|---|---|---|
| MS3 | GET | `/api/messages` | `Page<MessageBroadcastDto>` | история рассылок со **статистикой** (`recipients/pending/delivered/read/failed`) — агрегат считается **одним** запросом на страницу, не N+1 |
| MS4 | GET | `/api/messages/{id}/deliveries` | `Page<MessageDeliveryDto>` | детализация: что сделало каждое устройство (`status`, `sentAt`, `completedAt`); `size ≤ 500` |
| MS5 | POST | `/api/messages/{id}/cancel` | `MessageBroadcastDto` | отмена **недоставленных**: `PENDING → EXPIRED`; уже показанные сообщения **не отзываются** (панель говорит об этом прямо). Идемпотентно; аудит `UPDATE`/`MESSAGE` (`scope=cancel`, `pending`) |

**Ретеншен (Этап 2, `/api/settings/retention`).** Новые поля: `commandDays` (по умолчанию **30**) —
удаление **терминальных** команд (`SENT/DELIVERED/COMPLETED/FAILED/EXPIRED`; `PENDING` не удаляется
никогда — команда ещё ждёт устройство) и `messageDays` (по умолчанию **90**) — история рассылок.
Джоба `MessageRetentionJob` (06:10 и 06:15), аудит `DELETE`/`COMMAND`|`MESSAGE` при фактическом удалении.
**Причина:** таблица `commands` не ротировалась вовсе, а одна рассылка на парк добавляет строку
на каждое устройство.

---

### 4.15. Генератор QR-кода — подсчёт подписи APK (`QrController`, `/api/qr`), 2026-12-21

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| QR1 | POST | `/api/qr/apk-signature` | `multipart/form-data`, поле `file` (APK / APKS / XAPK / APKM) | `ApkSignatureDto` (`signatureChecksum`, `packageName`, `appName`, `versionName`, `sizeBytes`, `bundle`) | `device:read` |

- **Файл НЕ сохраняется** («предзагрузка для подсчёта»): сохраняется во временный файл, считается
  подпись (переиспользованы `ApkSignatureService` / `ApkInspectionService`), временный файл удаляется.
- Зачем: администратор заполняет поле `PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM` в генераторе
  QR (страница «Генератор QR-кода»), не заводя APK в каталог «Приложения». В каталог APK попадает
  отдельным действием — `POST /api/files/upload-apk-info`.
- Недоверенный ввод: размер ограничен `qmdm.hmdm.provisioning.apk-checksum-max-bytes`
  (по умолчанию **524288000** = 500 МиБ, совпадает с `spring.servlet.multipart.max-file-size`);
  превышение → `413`, пустой файл → `400`, подпись не определена → `422`.
- Секретов нет; в лог — только размер и признак контейнера (без имён/путей файлов).
- **Пошаговая инструкция развёртывания** (мастер настройки Android, 6 тапов, Android 10 +
  микропомощник Wi-Fi, APN/роуминг в QR, разбор типовых отказов) — **`docs/qr-provisioning-android10.md`**.

---

### 4.16. Пакеты приложений — `AppBundleController` (`/api/bundles`), 2026-12-26

Именованные наборы приложений каталога, применяемые к конфигурациям одним действием.
**Миграция V64** (`app_bundles`, `app_bundle_items`). Доступ: URL-правила `SecurityConfig`
(`/api/bundles/**`) + `@PreAuthorize` (authority `device:read`/`device:write`/`device:delete`).

| # | Метод | Путь | Запрос | Ответ | Коды |
|---|---|---|---|---|---|
| AB1 | GET | `/api/bundles` | query `search` (опц.) | `List<AppBundleDto>` | `200` |
| AB2 | GET | `/api/bundles/{id}` | — | `AppBundleDto` | `200`; нет → `404` |
| AB3 | POST | `/api/bundles` | `AppBundleRequest` (`@Valid`) | `AppBundleDto` | `200`; дубликат имени → `409`; невалидно → `400` |
| AB4 | PUT | `/api/bundles/{id}` | `AppBundleRequest` (`@Valid`) | `AppBundleDto` | `200`; нет → `404`; дубликат → `409` |
| AB5 | DELETE | `/api/bundles/{id}` | — | `204` | нет → `404` |
| AB6 | POST | `/api/bundles/{id}/apply` | `ApplyBundleRequest` (`@Valid`) | `ApplyBundleResult` | `200`; нет пакета/конфигурации → `404`; пустой пакет → `400` |
| AB7 | POST | `/api/bundles/from-configuration/{configurationId}` | `AppBundleFromConfigurationRequest` (`@Valid`) | `AppBundleDto` | `200`; нет конфигурации → `404`; дубликат → `409` |

**Семантика.** Пакет — **шаблон состава**, а не профиль-переопределение: при применении сервер
разворачивает его элементы в строки `configuration_applications`. Контур устройства (`/rest/**`)
**не меняется** — клиент получает приложения как раньше. Применение обновляет `updatedAt`
затронутых конфигураций и (после коммита) рассылает их устройствам `configUpdated` — как обычное
сохранение конфигурации.

**Стратегия применения (`ApplyBundleRequest.strategy`):** `ADD` (по умолчанию) — элементы пакета
добавляются/переопределяются по `applicationId`, прочие приложения конфигурации не трогаются;
`REPLACE` — текущий состав конфигурации полностью заменяется составом пакета.

**`AppBundleDto`**: `id`, `name`, `description`, `createdBy`, `createdAt`, `updatedAt`,
`itemCount`, `items: List<AppBundleItemDto>`.
**`AppBundleItemDto`**: `applicationId`, `packageName`, `appName`, `versionId` (`null` = авто),
`versionLabel`, `remove`, `showIcon`, `sortOrder`, `keycode`, `bottom`, `longtap`, `hidden`,
`iconText`, `iconUrl`.
**`AppBundleRequest`**: `name` (`@NotBlank`, ≤255), `description` (≤1000),
`items: List<AppBundleItemRequest>` (≤ `MAX_ITEMS` = 200).
**`AppBundleItemRequest`**: `applicationId` (`@NotBlank`, ≤255), `versionId` (опц.), флаги
(`remove`/`showIcon`/`hidden`), `sortOrder`/`keycode`/`bottom`/`longtap`, `iconText` (≤255),
`iconUrl` (≤1024).
**`ApplyBundleRequest`**: `configurationIds` (`@NotEmpty`, ≤200), `strategy` (`ADD|REPLACE`).
**`ApplyBundleResult`**: `bundleId`, `bundleName`, `strategy`, `configurations`, `added`,
`removed`, `skipped`, `configurationNames`.

**Безопасность (недоверенный ввод, `04-security-mdm.md` §2, §7):** `applicationId` обязан
существовать в каталоге, `versionId` — принадлежать приложению (иначе `400`); `name` нормализуется
(без управляющих символов, обрезка), лимит элементов — 200; аудит `CREATE|UPDATE|DELETE` ·
`ENTITY_BUNDLE = "BUNDLE"` (в `details` — имя и счётчики, **без состава**), применение дополнительно
пишет `UPDATE`/`CONFIGURATION`. Удаление пакета конфигурации **не меняет**. Секретов в контракте нет.

**Contract Guard:** форма маршрутов расширена **только добавлением** (`api-surface.txt`
перегенерирован; дифф — 7 новых путей `/api/bundles/**`, удалений/переименований нет).

> **Связь с профилями (ADR-022).** Пакеты и профили **не пересекаются**: профиль меняет отдельные
> поля поверх конфигурации, пакет наполняет её состав приложений. От идеи расширить профиль до
> «наборов приложений» отказались (см. `memory-bank/adr-033-app-bundles.md`).

---

## 6. Чек-лист при изменении API

- [ ] Обновлён этот файл (метод, путь, DTO, коды ошибок).
- [ ] Java DTO изменены (для нужного контура).
- [ ] TS-типы обновлены и совпадают с Java DTO.
- [ ] Обратная совместимость сохранена (поля не удалены/не переименованы).
- [ ] Для `/api/**` заданы правило в `SecurityConfig` и/или `@PreAuthorize`.
- [ ] Для `/rest/**` предусмотрена проверка подписи и валидация входных данных.
- [ ] **Contract Guard пройден:** форма API соответствует `backend/api/api-surface.txt`
      (при осознанном изменении — снимок перегенерирован, дифф приложен к ревью; см. §7).
- [ ] Публичная поверхность не расширена «мёртвым» `permitAll()` (путь без контроллера — не открывать).

---

## 7. Contract Guard — защита формы API от незаметного изменения (B5′)

> **Новое 2026-11-16** (Спринт B, подэтап B5′). Полное версионирование путей
> (`/api/v1/**`) **отклонено**: единственный потребитель контура `/api/**` — сама панель,
> которая деплоится вместе с backend; контур устройств уже версионируется префиксом
> проекта (`{project}/rest/...`). Вместо дублирования 92 маршрутов введена **фиксация формы
> контракта** и правило её эволюции — см. также ADR `memory-bank/adr-003-api-versioning.md`.

### 7.1. Что защищается

**Тест:** `backend/src/test/java/com/qmdm/contract/ApiSurfaceSnapshotTest.java`
(входит в общий шаг `./gradlew test` в `.github/workflows/ci.yml`).
**Снимок:** `backend/api/api-surface.txt` — **канонический, отсортированный** список маршрутов.

Формат одной записи:

```
<HTTP-метод> <путь> [<параметры>] -> <возвращаемый тип> [<@PreAuthorize>]
```

Пример:

```
DELETE /api/devices/{id} [path:id] -> ResponseEntity<Void> [hasAuthority('device:delete')]
POST /rest/plugins/devicelog/log/list/{number} [body:List<RemoteLogItem>,path:number] -> ResponseEntity<Void> [public]
```

Собирается **рефлексией по классам контроллеров** (`classpath*:com/qmdm/controller/**`),
без запуска Spring-контекста, БД и брокеров — поэтому тест остаётся «чистым» и работает
в CI, где секреты не задаются (`04-security-mdm.md` §4).

> **Что означает `[public]` в снимке (уточнено 2026-11-17).** Это **отсутствие
> `@PreAuthorize`** на методе (или снятый класс-уровневый `@PreAuthorize`), а **не**
> `permitAll()` в `SecurityConfig`. Снимок отвечает за форму маршрутов и method-level
> ограничения; правила `SecurityConfig` (по URL) в него не входят — это прямо оговорено
> ниже (§7.3). Пример расхождения: `GET /api/device-logs/levels` имеет `[public]`, но
> фактически доступен только аутентифицированным, потому что путь отсутствует среди
> правил `SecurityConfig` и попадает под `.anyRequest().authenticated()` (§4.4, L5).
> Поэтому `[public]` в снимке следует читать как «нет ограничения на уровне метода», а
> итоговую доступность определять по пересечению с `SecurityConfig`.

### 7.2. Ломается (CI краснеет) при

| Изменение | Пример |
|---|---|
| Удаление эндпоинта | удалили `DELETE /api/devices/{id}` |
| Переименование пути | `/api/device-logs` → `/api/logs` |
| Смена HTTP-метода | `PUT` → `PATCH` |
| Переименование `@PathVariable`/`@RequestParam`/`@RequestHeader` | `{id}` → `{deviceUuid}` |
| Смена возвращаемого типа | `ResponseEntity<DeviceDTO>` → `ResponseEntity<Map>` |
| Изменение/снятие `@PreAuthorize` (в т.ч. класса) | `hasRole('ADMIN')` → `public` |
| Снятие `@RestController` при наличии `@RequestMapping` | класс перестаёт быть контроллером |

### 7.3. Осознанное изменение контракта — порядок

1. **Обновить этот файл** (источник истины) — метод, путь, DTO, коды ошибок.
2. **Перегенерировать снимок:**

   ```powershell
   cd backend
   .\gradlew.bat updateApiSnapshot
   ```

   (эквивалент `.\gradlew.bat test -Dapi.snapshot.update=true`; Gradle-задача
   `updateApiSnapshot` пробрасывает флаг в JVM тестов явно — иначе `-D` до теста не дойдёт).
3. **Приложить дифф** `backend/api/api-surface.txt` к ревью — это и есть контроль:
   «удалено 1, добавлено 2» видно глазами.

Тест **не** проверяет поля DTO (их состав — предмет §5 и ревью) и правила `SecurityConfig`
(путь может защищаться фильтром, а не маппингом) — снимок отвечает ровно за форму маршрутов.

### 7.4. Правило эволюции контракта (обязательно)

| Контур | Изменения | Версионирование |
|---|---|---|
| `/rest/**` (устройства) | **только аддитивные**: новые поля — опциональными; новые эндпоинты — новыми путями. Удаление/переименование **запрещено** | префикс проекта (`{project}/rest/...`, `BuildConfig.SERVER_PROJECT`); устройства на парке не обновляются синхронно с сервером |
| `/api/**` (панель) | аддитивные — свободно (с обновлением TS-типов); ломающие — только с новым путём/полем и параллельной поддержкой старого ≥ 2 релиза | внутренний контракт: панель деплоится вместе с backend, поэтому путь `/v1` сейчас не вводится |
| `/v3/api-docs`, `/swagger-ui` | наружу **не** проксируются (nginx) — осознанное решение; отдаются только внутри сети/локально | — |
| `/actuator/**` | наружу **не** проксируются (nginx); `health/**` — публично, `info`/`metrics` — под JWT-аутентификацией; **`prometheus` (G7, 2026-11-23) — под HTTP Basic с технической ролью `MONITORING`** (учётные данные только из env, fail-closed 401; отдельная цепочка `@Order(1)`, не JWT панели) | — |

**Триггер пересмотра (ввести `/api/v1/**`):** появление **второго** потребителя контура
`/api/**` (мобильное приложение администратора, внешняя интеграция) **или** раздельная
поставка панели и backend (разные релизные циклы). Тогда — новая нумерация путей
по этому же правилу. Решение и обоснование — `memory-bank/adr-003-api-versioning.md`,
бэклог — `memory-bank/progress.md`.

### 7.5. Публичная поверхность: `permitAll()` только для реально существующего пути

Публичное правило для пути, **у которого нет контроллера**, не даёт ничего, но ослабляет
защиту (расширяет открытую поверхность) — `04-security-mdm.md` §6.2.

**Удалено 2026-11-16 (B5′):**

| Правило | Почему мёртвое |
|---|---|
| `/api/hmdm/v1/device/register` | legacy-регистрация HMDM; контроллера нет — enrollment живёт в `POST /rest/public/sync/configuration/{number}` (§3, R1) |
| `/api/test/**` | контроллера нет (осталось от отладки) |

**Оставлено осознанно:** `/api/auth/**`, `/rest/**`, `/actuator/health/**`, `/files/**`
(раздача `WebConfig`), `/swagger-ui/**`+`/v3/api-docs/**` (springdoc),
`/.well-known/**` (задел под JWKS OAuth2-ресурс-сервера — путь отдаёт `404`, данных не раскрывает).

### 7.6. Версия сборки в `actuator/info` (B5′.4)

**Новое 2026-11-16.** Отвечает на вопрос «какой именно артефакт запущен на контуре» —
без чтения `Dockerfile` и без доверия к меткам образа.

| Что | Где |
|---|---|
| `META-INF/build-info.properties` (`build.version`/`artifact`/`group`/`name`/`time`) | генерирует Gradle-задача `bootBuildInfo`; включается `springBoot { buildInfo() }` в `backend/build.gradle`, упаковывает `bootJar` |
| Раскрытие в ответе | `management.info.defaults.enabled: false` + `management.info.build.enabled: true` (`application.yml`) — отдаётся **только** build-info, без `env`/`git`/`java`/`os` |
| Защита от незаметного отката | `BuildInfoContractTest` (4 теста): ресурс присутствует, версия совпадает с `version` из `build.gradle`, ключи без секретоподобных имён, в `application.yml` сняты `env`/`git`/`java`/`os`/`process` (`defaults.enabled: false`) |
| Доступ | `GET /actuator/info` **не** в `permitAll()` (только `health/**`) → требует аутентификации; nginx `/actuator/**` **не проксирует** на backend → показ только изнутри сети (в т.ч. через карточку устройства в панели) |

> **Фактическое поведение `/actuator/info` снаружи (уточнено 2026-11-17, проверено на проде).**
> Запрос через nginx **не** возвращает `404`: путь не попадает ни в один проксирующий
> `location`, поэтому обрабатывается SPA-правилом `location / { try_files $uri $uri/ /index.html; }`
> и клиент получает **`200` + `index.html`** (`content-type: text/html`, тот же размер, что
> и главная страница). Это **не утечка** данных приложения: содержимое actuator наружу не
> уходит. Прямой запрос к backend (`http://qmdm-backend:8080/actuator/info`) при этом
> возвращает **`403`** (требуется аутентификация). Проверка при выкатке: сравнивать
> `content-type`/размер с главной — совпадение означает SPA-fallback, а не ответ actuator.

> **Секреты.** В `build-info.properties` попадают только несекретные координаты сборки —
> `04-security-mdm.md` §7. При расширении `buildInfo { properties { … } }` не добавлять
> значения из окружения (тест ловит ключи с `secret`/`password`/`token` в имени).
>
> **Важная деталь локального прогона:** `BuildInfoContractTest` читает ресурс из `build/`,
> поэтому при **инкрементальной** сборке после удаления `buildInfo()` старый файл может
> замаскировать откат. В CI (чистый checkout) проверка честная; локально — удалить
> `build/resources` перед прогоном.

es` перед прогоном.

