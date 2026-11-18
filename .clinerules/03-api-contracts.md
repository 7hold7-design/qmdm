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
| Общий секрет | `QMDM_SHARED_SECRET` (backend, env) = `QMDM_REQUEST_SIGNATURE` (`local.properties` клиента) |
| Реализация клиента | `server/SignatureInterceptor.java` (OkHttp interceptor) |
| Реализация сервера | `security/HmacSignatureValidator.java`, `security/HmacSignatureFilter.java` |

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
| R1 | POST | `/rest/public/sync/configuration/{number}` | `DeviceEnrollOptions` (body, optional) + заголовки `X-Request-Signature`, `X-CPU-Arch` | `ServerConfigResponse` | **Enrollment**: `200`; устройства нет в БД → `403` (`{"status":"ERROR","message":…}`); без конфигурации назначается дефолтная `00000000-0000-0000-0000-000000000001` |
| R2 | GET | `/rest/public/sync/configuration/{number}` | заголовки `X-Request-Signature`, `X-CPU-Arch` | `ServerConfigResponse` | `200` / `403` (тот же путь сервиса, `options=null`) |
| R3 | POST | `/rest/public/sync/info` | `DeviceInfo` | пустое тело | `200 OK` (ранее документировано `204` — фактически `200`) |
| R4 | GET | `/rest/notifications/device/{number}` | заголовок `X-Request-Signature` | `PushResponse` | `200`; выборка `Command` со статусом `PENDING`, при отдаче → `SENT` |
| R4a | GET | `/rest/notification/polling/{number}` | заголовок `X-Request-Signature` | `PushResponse` | `200`; long-polling (та же логика, что R4) |
| R5 | GET | `/rest/plugins/devicelog/log/rules/{number}` | — | `RemoteLogConfigResponse` | `200`; пустой `data`, если у устройства нет конфигурации |
| R6 | POST | `/rest/plugins/devicelog/log/list/{number}` | `List<RemoteLogItem>` | пустое тело | `200 OK`; возвращает число сохранённых записей в лог сервера |
| R7 | PUT | `/rest/plugins/deviceinfo/deviceinfo/public/{number}` | `List<DetailedInfo>` | пустое тело | `200 OK` (BatchWrite detailed info) |
| R8 | PUT | `/rest/plugins/devicelocations/public/update/{number}` | `List<LocationItem>` | пустое тело | `200 OK`; **✅ с 2026-11-14 данные сохраняются** в `device_locations` (`LocationService`): лимит пачки 500, валидация координат/времени, `403` для неизвестного устройства (было — только `log.info`, техдолг № 19 закрыт) |
| R9 | GET | `/rest/plugins/deviceinfo/deviceinfo-plugin-settings/device/{number}` | — | `DetailedInfoConfigResponse` | `200`; `Device not found` → `400` (через `GlobalExceptionHandler`) |
| R10 | POST | `/rest/plugins/devicereset/public/{number}` | `DeviceInfo` | пустое тело | `200 OK` (подтверждение factory reset) |
| R11 | POST | `/rest/plugins/devicereset/public/reboot/{number}` | `DeviceInfo` | пустое тело | `200 OK` (подтверждение reboot) |
| R12 | POST | `/rest/plugins/devicereset/public/password/{number}` | `DeviceInfo` | пустое тело | `200 OK` (подтверждение сброса пароля) |
| R13 | POST | `/rest/artifacts/declare/{number}` | `ArtifactDeclareRequest` | `ArtifactDeclareResponse` | **2026-11-16 (B3)**; заявка на выгрузку артефакта → одноразовый токен (HMAC-подпись обязательна, как у остального контура). `403`, если устройство не зарегистрировано; `400` при неизвестном типе/превышении лимита размера |
| R14 | POST | `/rest/artifacts/upload/{token}` | **сырое бинарное тело** | пустое тело | **2026-11-16 (B3)**; приём содержимого по одноразовому токену. **Исключён из HMAC-проверки** (`signature-exempt-paths`): тело бинарное, а подпись строится по телу как UTF-8-строке. Авторизация — токен (одноразовый, TTL 5 мин, привязка к устройству). `401` при неизвестном/истёкшем токене; `400` при превышении размера или несовпадении SHA-256 |
| R15 | PUT | `/rest/plugins/devicefiles/list/{number}` | `FileListingRequest` | `{"recorded":<int>}` | **2026-11-16 (B3)**; снимок каталога (ответ на `LIST_FILES`). `403` для неизвестного устройства; `400` при превышении числа записей |
| R16 | POST | `/rest/plugins/devicefiles/artifact/{number}/status` | `ArtifactStatusRequest` | пустое тело | **2026-11-16 (B3)**; отчёт устройства о судьбе артефакта (`READY`/`FAILED`). `403`, если артефакт принадлежит другому устройству |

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
| `groups` | `List<String>` | сеттеры принимают `String[]` / `Set<String>` / CSV-`String` |

**`ServerConfigResponse`** → `data: ServerConfig`. `ServerConfig` — конфигурация (полный список полей):

| Группа | Поля |
|---|---|
| Идентификация/текст | `newNumber`, `phone`, `imei`, `title`, `description`, `appName`, `vendor` |
| Дизайн | `backgroundColor`, `textColor`, `backgroundImageUrl`, `lockScreenImageUrl`, `wallpaperChangeMode`, `iconSize`, `displayStatus` |
| Политики | `gps`, `bluetooth`, `wifi`, `mobileData`, `disableLocation`, `usbStorage`, `autoBrightness`, `brightness`, `manageTimeout`, `timeout`, `lockVolume`, `manageVolume`, `volume`, `passwordMode`, `lockStatusBar`, `lockSafeSettings`, `permissive`, `disableScreenshots`, `autostartForeground`, `showWifi`, `timeZone`, `allowedClasses`, `orientation` |
| Обновления | `systemUpdateType`, `systemUpdateFrom`, `systemUpdateTo`, `scheduleAppUpdate`, `appUpdateFrom`, `appUpdateTo`, `downloadUpdates`, `requestUpdates` |
| Киоск | `kioskMode`, `mainApp`, `kioskHome`, `kioskRecents`, `kioskNotifications`, `kioskSystemInfo`, `kioskKeyguard`, `kioskLockButtons`, `kioskScreenOn`, `kioskExit`, `runDefaultLauncher`, `restrictions` |
| Действия/сброс | `factoryReset`, `reboot`, `lock`, `lockMessage`, `passwordReset` |
| Прочее | `pushOptions`, `keepaliveTime`, `newServerUrl`, `custom1`–`custom3` |
| Коллекции | `applications: List<Application>`, `applicationSettings: List<ApplicationSetting>`, `files: List<RemoteFile>`, `actions: List<Action>` |

Константы `ServerConfig` (не сериализуются): `TITLE_*` (`none`/`deviceId`/`description`/`custom1..3`/
`imei`/`serialNumber`/`externalIp`), `DEFAULT_ICON_SIZE = 100`, `SYSTEM_UPDATE_*`
(`DEFAULT=0`, `INSTANT=1`, `SCHEDULE=2`, `MANUAL=3`), `PUSH_OPTIONS_*`
(`mqttWorker`/`mqttAlarm`/`polling`), `APP_PERMISSIONS_*` (`asklocation`/`denylocation`/`askall`).

**Вложенные DTO `ServerConfig`:**

| DTO | Поля |
|---|---|
| `Application` | `id`, `pkg`, `name`, `url`, `version`, `versionName`, `system`, `remove`, `code`, `type`, `runAfterInstall`, `runAtBoot`, `showIcon`, `useKiosk`, `icon`, `skipVersion`, `iconText`, `screenOrder`, `keyCode`, `intent`, `longTap`, `bottom`, `archType`, `checksum`, `size` |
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
`custom1`–`custom3`.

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

**`LoginRequest`** = `{ username, password }`.
**`LoginResponse`** = `{ token, username, email, roles: List<String> }`.

### 4.2. Устройства — `DeviceController` + `DeviceQrController` (`/api/devices`)

**`DeviceDTO`** (ответ): `id`, `deviceId`, `name`, `model`, `manufacturer`, `androidVersion`,
`apiLevel` (Integer), `status` (`PENDING|ACTIVE|SUSPENDED|RETIRED`), `lastSeen`, `enrolledAt`,
`groupId`, `properties: Map<String,String>`, `createdAt`, `updatedAt`, `configurationId`,
`info` (String/JSON), `detailedInfo` (String/JSON), `locked` (Boolean), `lockMessage` (String).

**`DeviceRequest`** (запрос): `deviceId`, `name`, `model`, `manufacturer`, `groupId`,
`configurationId`, `groupName`, `configurationName`, `imei`, `serial`, `phone`.
(`groupName`/`configurationName` резолвятся в ID; значение `__none__` → снять привязку,
несуществующее имя → `400`.)

| # | Метод | Путь | Запрос | Ответ | Authority | Примечание |
|---|---|---|---|---|---|---|
| D1 | GET | `/api/devices` | query `groupId`, `configurationId`, `search` | `List<DeviceDTO>` | `device:read` | `__none__` → без группы/конфигурации; `search` — LIKE по `name`/`deviceId`/`model` |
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
| D10 | PATCH | `/api/devices/{id}/group` | query `groupId` (optional) | `DeviceDTO` | `device:write` | `{id}` — UUID; без `groupId` → отвязать |
| D11 | PATCH | `/api/devices/bulk/group` | `BulkGroupRequest` | `{"updated":<int>}` | `device:write` | **фактический путь** `/bulk/group` |
| D12 | POST | `/api/devices/import` | `List<DeviceRequest>` | `{"created","updated","skipped","errors":[]}` | `device:write` | upsert по `deviceId` |
| D13 | GET | `/api/devices/{deviceId}/qr-payload` | — | `{"payload","deviceId","serverUrl"}` | `device:read` | `DeviceQrController`; payload = JSON-строка `android.app.extra.PROVISIONING_*` |
| D14 | GET | `/api/devices/{deviceId}/locations` | query `page`,`size` | `Page<DeviceLocationDto>` | `device:read` | **2026-11-14**; пагинация (`size` ≤ 500), сортировка `ts DESC` |
| D15 | GET | `/api/devices/{deviceId}/locations/latest` | — | `DeviceLocationDto` / `204` | `device:read` | **2026-11-14**; последняя точка или `204 No Content`, если данных нет |
| D16 | GET | `/api/devices/{deviceId}/locations/track` | query `from`,`to` (**обязательны**, ISO-8601), `maxPoints` (по умолч. 1000) | `List<DeviceLocationDto>` | `device:read` | **2026-11-15**; трек для карты панели: фильтр по **`ts`** (время точки на устройстве), сортировка **`ts ASC`**; `400` при `from > to`, отсутствии границ или периоде шире **31 суток**; `maxPoints` клампится в **[2, 2000]**; при превышении — равномерное прореживание (первая и последняя точки сохраняются), жёсткий кап чтения **20 000** строк |

**`DeviceLocationDto`** (`dto/location/`): `id` (Long), `deviceId`, `lat` (Double), `lon` (Double),
`ts` (Long, epoch millis на устройстве), `receivedAt` (ISO `OffsetDateTime`, время приёма сервером).

> **Карта трека (D16):** в `DeviceLocationDto` фильтр идёт по `ts` (время точки на устройстве),
> а `receivedAt` используется только ретеншеном. Диапазон задаётся query-параметрами
> `from`/`to` (ISO-8601); фронтенд-тип `DeviceLocation` в `frontend/src/types/index.ts`
> соответствует DTO слово в слово.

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
`ENABLE_KIOSK_MODE`, `DISABLE_KIOSK_MODE`, **`REQUEST_SCREENSHOT`**, **`LIST_FILES`**, **`PULL_FILE`**.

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

`ConfigurationRequest` и `ConfigurationResponse` содержат **одинаковый** набор полей;
`ConfigurationResponse` дополнительно: `id`, `createdAt`, `updatedAt`, а также
`applications: List<ApplicationInfo>` (в запросе — `List<ConfigurationApplicationRequest>`).

Дочерние коллекции (полная замена при обновлении):

| Коллекция | Request DTO | Response DTO |
|---|---|---|
| `applications` | `ConfigurationApplicationRequest` (`applicationId`, `remove`, `showIcon`, `sortOrder`, `keycode`, `bottom`, `longtap`, `versionId`) | `ApplicationInfo` (`id`, `packageName`, `name`, `version`, `versionCode`, `systemApp`, `showIcon`, `runAfterInstall`, `pkg`, `remove`, `sortOrder`, `action`, `keycode`, `bottom`, `longtap`, `applicationVersionId`) |
| `applicationSettings` | `ConfigurationApplicationSettingRequest` (`packageId`, `settingName`, `settingType`, `settingValue`, `readOnly`, `lastUpdate`) | `ConfigurationApplicationSettingResponse` (то же + `id`) |
| `files` | `ConfigurationFileRequest` (`devicePath`, `filePath`, `externalUrl`, `remove`, `checksum`, `lastUpdate`) | `ConfigurationFileResponse` (то же + `id`) |
| `actions` | `ConfigurationActionRequest` (`action`, `categories`, `packageId`, `activity`, `schemes`, `hosts`, `mimeTypes`) | `ConfigurationActionResponse` (то же + `id`) |
| `loggingRules` | `LoggingRuleRequest` (`id`, `name`, `active`, `logLevel`, `filter`, `packageId`) | `LoggingRuleResponse` (те же поля) |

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
`disableScreenshots`, `autostartForeground`, `showWifi`, `appName`, `vendor`, `useDefaultDesign`,
`wifiSsid`, `wifiPassword`, `wifiSecurity`, `detailedInfoEnabled`, `detailedInfoIntervalMins`,
`detailedInfoRetentionDays`.

> В `ConfigurationRequest` реально расставлена Bean-валидация только на `mainApp`
> (`@Size(max=255)` + `@Pattern`); остальные поля валидирует сервис.

**`mainApp` — основное приложение киоска** (колонка `configurations.main_app`):

| Слой | Поле / поведение |
|---|---|
| `ConfigurationRequest.mainApp` | `String`, опционально; `@Size(max=255)` + `@Pattern` (`^$|^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$`) — пустая строка допустима, иначе packageId |
| `ConfigurationResponse.mainApp` | `String`, `null` если не задано |
| `ConfigurationService.sanitizeMainApp()` | trim → пустое в `null` → обрезка до 255 → проверка regex; при несоответствии — `null` + `log.warn` (без значения) |
| `dto/hmdm/ServerConfig.mainApp` | значение уходит устройству (`DeviceService`) |
| Клиент (`kz.qurity.mdm.launcher`) | при `kioskMode=true` и пустом `mainApp` **режим киоска не запускается** (лог «Kiosk mode disabled: please setup the main app!»). `kz.qurity.mdm.launcher` = киоск на самом лаунчере |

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
> `GET /api/device-logs/levels` без токена → **403** (а не 200). Эндпоинт доступен любому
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
  `USER`, `SETTING`, `FILE`, `APPLICATION_VERSION`, `DEVICE_LOG`, `REPORT`, `GEOFENCE`, `ALERT`
  (константы `AuditService.ENTITY_*`).
- Сортировка — `createdAt DESC`; `size` ≤ 500.
- **Секреты (пароли, токены, подписи) не записываются** (`04-security-mdm.md` §7).

**Что пишется в аудит (фактические точки записи, 2026-11-16):**

| Действие / сущность | Точка записи | `details` (без секретов) |
|---|---|---|
| `CREATE`/`UPDATE`/`DELETE` · `DEVICE` | `DeviceController` (+ `import` → `CREATE` с `import=true`; `PATCH .../group`, `bulk/group` → `UPDATE`) | `name`, `groupId`, `bulkGroup`, `count`, `import`/`created`/`updated`/`skipped` |
| `CREATE`/`UPDATE`/`DELETE` · `CONFIGURATION` | `ConfigurationController` | `name` |
| `CREATE`/`UPDATE`/`DELETE` · `GROUP`, `APPLICATION` | `GroupController`, `ApplicationController` | `name` |
| `CREATE`/`UPDATE`/`DELETE` · `APPLICATION_VERSION` | `ApplicationVersionController` (**2026-11-16**) | `applicationId`, `version`, `archType`, `versionCode` |
| `SEND_COMMAND` · `COMMAND` | `DeviceController.sendCommand` (опасные типы — только `ROLE_ADMIN`), `entityId` = `deviceId` | `type`, `deviceId` |
| `DEVICE_CONFIRM` · `DEVICE` | `HmdmPublicApiController` (подтверждения factory reset / reboot / password reset), `entityId` = `{number}` | `confirmation` (`factory_reset`/`reboot`/`password_reset`) |
| `PUSH_SEND` · `PUSH` | `AdminPushController.send`, `entityId` = `null` | `target`, `messageType` |
| `CREATE`/`UPDATE`/`PASSWORD_RESET`/`DELETE` · `USER` | `AdminUserController` | `username`, `enabled`, `roles`; у `PASSWORD_RESET` — `details = null` (пароль не пишется) |
| `UPDATE` · `SETTING` | `SettingsController.updateMap`, `entityId` = `null` | `describeMapSettings(...)` — несекретные параметры (URL тайлов, зум, атрибуция) |
| `UPLOAD`/`DELETE` · `FILE` | `FileUploadController` (**2026-11-16**) — в `entityId` **имя файла** | `url`, `subDir`, `size` |
| `DELETE` · `DEVICE_LOG` | `DeviceLogController.purge` (`entityId=null`) и `purgeDevice` (`entityId=deviceNumber`) (**2026-11-16**) | `scope`, `before`, `deleted` |
| `EXPORT` · `REPORT` | `ReportController` × 4 (**2026-11-16**), `entityId` = вид отчёта | `report`, `from`, `to`, `deviceNumber` |
| `CREATE`/`UPDATE`/`DELETE` · `GEOFENCE` | `GeofenceController` (**2026-11-16**, B2), `entityId` = ID зоны | `name` (только название) |
| `DELETE` · `ALERT` | `AlertRetentionJob` (**2026-11-16**, B2) — ретеншен, `entityId = null` | `scope` (`retention`), `deleted` |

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

**Группы — `GroupController` (`/api/groups`)** (без `@PreAuthorize`; роль — из `SecurityConfig`
по префиксу `/api/**` → требуется аутентификация):

| Метод | Путь | Запрос | Ответ |
|---|---|---|---|
| GET | `/api/groups` | query `search` | `List<GroupDTO>` |
| GET | `/api/groups/{id}` | — | `GroupDTO` |
| POST | `/api/groups` | `GroupRequest` | `GroupDTO` |
| PUT | `/api/groups/{id}` | `GroupRequest` | `GroupDTO` |
| DELETE | `/api/groups/{id}` | — | `204` |
| GET | `/api/groups/export` | — | `List<GroupRequest>` (attachment `groups.json`) |
| POST | `/api/groups/import` | `List<GroupRequest>` | `Map<String,Integer>` |

`GroupDTO`: `id`, `name`, `description`, `color`, `deviceCount` (Long), `createdAt`, `updatedAt`.
`GroupRequest`: `name`, `description`, `color`.

**Файлы — `FileUploadController` (`/api/files`; раздача — `/files/**` → `permitAll()`):**

| Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|
| POST | `/api/files/upload` | multipart `file` | `FileUploadResponse` (`url`, `checksum`) | POST + `device:write` |
| POST | `/api/files/upload-apk` | multipart `file` | `FileUploadResponse` | POST + `device:write` |
| POST | `/api/files/upload-apk-info` | multipart `file` | `{url, checksum, fileSize, signatureChecksum?, packageName?, name?, version?, versionCode?}` | **без `@PreAuthorize`** (закрыт `SecurityConfig` для `/api/files/**` POST) |
| DELETE | `/api/files/delete` | `DeleteFileRequest` (`url`) | `200` (пусто) | **без `@PreAuthorize`** (закрыт `SecurityConfig` DELETE) |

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

`DashboardStatsDTO`: `totalDevices`, `activeDevices`, `pendingDevices`, `suspendedDevices`,
`retiredDevices`, `recentCommands`, `failedCommands` (**все — `long`**).

**QR-код развёртывания** — входит в `DeviceQrController` (`/api/devices`, см. D13), **не отдельный путь**.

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

**`MapSettingsDto`** (`dto/settings/`): `tilesUrl` (String, **полный шаблон** с `{z}`/`{x}`/`{y}`),
`maxNativeZoom` (Integer, 1..22), `attribution` (String, ≤ 255).

**Значения по умолчанию** (`AppSettingsService`, если записи в БД нет) — **внешний публичный
тайлсервер OpenStreetMap**: `https://tile.openstreetmap.org/{z}/{x}/{y}.png`, зум **19**,
атрибуция `© OpenStreetMap contributors`.

**Валидация (недоверенный ввод, `04-security-mdm.md` §2):** шаблон обязан начинаться с
`http://`/`https://` (запрет `javascript:`/`data:`), не содержать пробелов и содержать
подстановки `{z}`, `{x}`, `{y}` — иначе `400`. Значения нормализуются (`trim`); пустая
атрибуция → OSM-дефолт; битое значение зума в БД → дефолт (раздел не ломается).

**Ключи `app_settings`:** `map.tiles.url`, `map.tiles.maxNativeZoom`, `map.tiles.attribution`.
Секретов в таблице нет — только параметры отображения.

> **Коды:** `200` при успехе, `400` при непригодном шаблоне (через `GlobalExceptionHandler`,
> формат `{"message","status"}`), `403` без роли ADMIN на PUT. Ответ вложенных деталей не
> раскрывает — сообщения заранее заданы.

> **Клиент:** `frontend/src/api/settings.ts` (`useMapSettings`, `useMapTileConfig`),
> тип `MapSettings` в `types/index.ts`, страница `pages/Settings.tsx`,
> форма `components/settings/MapSettingsForm.tsx` (+ `presets.ts` с готовыми пресетами:
> внешний OSM, свой TileServer basic/streets). Резервная конфигурация на клиенте —
> `config/map.ts` (`FALLBACK_MAP_CONFIG`) — карта не «моргает» пустым слоем.

**Настройки оповещений (S3/S4, добавлено 2026-11-16, B2)** — тот же контроллер:

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| S3 | GET | `/api/settings/alerts` | — | `AlertSettingsDto` | `hasAnyRole('ADMIN','OPERATOR','VIEWER')` |
| S4 | PUT | `/api/settings/alerts` | `AlertSettingsDto` (`@Valid`) | `AlertSettingsDto` | **только `hasRole('ADMIN')`** + аудит (`UPDATE`/`SETTING`, без секретов) |

**`AlertSettingsDto`** (`dto/settings/`): `geofenceEnabled` (Boolean, по умолч. `true`),
`webhookEnabled` (Boolean, `false`), `webhookConfigured` (Boolean, **только чтение** — признак
наличия `QMDM_ALERT_WEBHOOK_URL`), `emailEnabled` (Boolean, `false`), `emailConfigured`
(Boolean, **только чтение** — признак наличия `spring.mail.host`), `emailRecipients`
(`List<String>`, ≤ 50), `retentionDays` (Integer, 0..3650, по умолч. 90; `0` — не удалять).

**Секретов в контракте нет:** адрес webhook и SMTP-доступы задаются **только** переменными
окружения (`04-security-mdm.md` §4) и наружу не отдаются. Панель видит лишь
`webhookConfigured`/`emailConfigured`, чтобы администратор понимал, сработает ли канал.

**Ключи `app_settings` (V27):** `alerts.geofence.enabled`, `alerts.webhook.enabled`,
`alerts.email.enabled`, `alerts.email.recipients` (CSV), `alerts.retention.days`.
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
| AR3 | GET | `/api/artifacts/{id}/content` | содержимое (стрим, `Content-Disposition: attachment`) | `device:read` + запись `EXPORT`/`ARTIFACT` в аудит |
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

**Ретеншен — `job/ArtifactRetentionJob`** (`@Scheduled 0 30 5 * * *`): удаляет
`READY`/`FAILED` старше `artifacts.retention.days` (`0` = не удалять; `PENDING` **не** трогает —
запрос ещё ждёт ответа устройства) и снимки каталогов старше
`qmdm.artifacts.listing-retention-days` (дефолт 1). Аудит `DELETE`/`ARTIFACT` — только при
фактическом удалении.

**SSE:** `artifact.created` (`meta`: `kind`, `phase` = `declared|ready|failed`) — аудитория
**ADMIN/OPERATOR**, так как это содержимое экрана рабочего места (`DomainEvent.ARTIFACT_CREATED`).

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
`enabled` (по умолч. `true`), `createdAt`, `updatedAt`. **`GeofencePoint`**: `lat`, `lon`.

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

**`AlertDto`** (`dto/alert/`): `id` (Long), `type` (`GEOFENCE_ENTER`|`GEOFENCE_EXIT`|…),
`severity` (`INFO`|`WARNING`|`CRITICAL`), `geofenceId`, `geofenceName` (имя зоны на момент
события — денормализация), `deviceId`, `message`, `lat`, `lon`, `ts` (Long, epoch ms — время
точки на устройстве), `acknowledged` (Boolean), `acknowledgedAt` (ISO), `acknowledgedBy`,
`createdAt` (ISO). **Секретов нет.**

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
| состояние не изменилось | оповещения нет; время точки обновляется |
| `alerts.geofence.enabled = false` | оценка пропускается целиком (состояние не пишется) |
| устройство не зарегистрировано / `null`-координаты | оценка пропускается |
| `kind = POLYGON` | проверка точки — ray casting по вершинам; `CIRCLE` — расстояние по хаверсину |

**Джобы:** `GeofenceMonitorJob` (`@Scheduled 0 */15 * * * *`) — страховка: сравнивает
**последнюю** сохранённую точку с текущими зонами (политика могла измениться, пока устройство
молчало); `AlertRetentionJob` (`@Scheduled 0 0 5 * * *`) — удаляет оповещения старше
`alerts.retention.days` и пишет аудит `DELETE`/`ALERT` (`details`: `scope=retention`, `deleted`)
**только при фактическом удалении**.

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
`components/geofence/GeofenceMapEditor.tsx` на Leaflet) и `pages/Alerts.tsx` (фильтры,
пагинация, подтверждение), бейдж неподтверждённых в `MainLayout`. SSE-событие —
см. §4.6 (`alert.created`).

---

## 5. Соглашения по синхронизации TS ↔ Java DTO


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
| `/actuator/**` | наружу **не** проксируются (nginx); `health/**` — публично, `info`/`metrics`/`prometheus` — под аутентификацией | — |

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

