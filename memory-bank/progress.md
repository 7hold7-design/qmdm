# Progress — Состояние работ

> Отвечает на вопрос: «что уже работает, что в процессе, что осталось».
> Обновляется по мере продвижения. Читается после `activeContext.md`.

**Последнее обновление:** 2026-11-18 (**техдолги №32 и №33 закрыты по решению владельца.** **№32** — обновление APK на тестовое устройство через `adb install -r` (без загрузки в панель); **№33** — `queryConfig()` **закрыт**: доступен только своему процессу, внешним потребителям остаётся `queryPrivilegedConfig(apiKey)`; предварительно доказано, что метод **никем не используется** (в dex всех трёх приложений на устройстве нет ссылок на AIDL/`lib`). AIDL-метод не удалён (Binder-совместимость). `lib` сделан null-safe. Тесты **32/32**, пилот: 0 FATAL, MQTT/config/логи/локации работают, Device Owner сохранён. **Парка устройств НЕТ** — одно тестовое (`RF8N90KMN9J`, `techContext.md` §3.0). Ранее: **техдолги №30 и №31 закрыты.** **№31** — release переведён на `proguard-android-optimize.txt`: оптимизации R8 включены, **APK 4.79 → 4.44 MB**, **dex 4426 → 3262 KB (−26 %)**, активного `-dontoptimize` в `configuration.txt` нет, пилот на `RF8N90KMN9J` — **0 FATAL**, reflection-пути (`Serial number`) и AIDL живут. **№30** — `PluginApiService`: закрыта реальная уязвимость «запись настроек за другое приложение» (`util/PluginApiAccessPolicy` + `Binder.getCallingUid()`/`getPackagesForUid`), сервис остаётся экспортированным, развёрнутые плагины не требуют обновления; `protectionLevel="signature"`/permission **не применены** (подписи плагинов отличаются от лаунчера: `6792d5a8…`/`ec33ae88…` против `c8a2e9bc…`; см. №33 — переподписание выполнимо). Тесты **30/30**, lint и `:lib:assembleRelease` — успех. См. `activeContext.md` §0.0.65, техдолги №30–33.)
Ранее (2026-11-18): **R8 включён и проверен на пилоте** ✅ — APK **8.65 → 4.79 MB**, 2 dex → 1; пилот нашёл **два реальных дефекта** (Paho MQTT — рефлексия без consumer-правил ⇒ `ExceptionInInitializerError`; Retrofit — R8 full mode вырезал `Call<T>` ⇒ `Unable to create call adapter`), оба исправлены; добавлены `lib/consumer-rules.pro`, CI-проверки. См. `activeContext.md` §0.0.64. Ранее в тот день: **установлены 9 агент-скиллов**, обновлены правила `00–04`, найден «мёртвый» конфиг R8 (правило-пустышка + `minifyEnabled false`), **Kotlin — осознанно не переводим** (§0.0.63).
Ранее (2026-11-17): **Modern Web Guidance (Google Chrome) подключён для фронтенда** ✅ — скилл `modern-web-guidance@1.0.1` установлен в **`.agents/skills/modern-web-guidance`** (211 файлов, ~210 гайдов, Apache-2.0) установщиком `npx skills` (цель `universal: Cline, Codex, GitHub Copilot, Amp, Cursor +15`), манифест `skills-lock.json`; создано правило **`.clinerules/06-frontend-modern-web.md`** (353 строки: обязательный `search`/`retrieve`, приоритет нативных веб-стандартов вместо JS-костылей, строгая типизация React, алгоритм `legacy-scan`, синхронизация с Java DTO, безопасность, чек-лист); обновлены `00-project-rules.md` и `05-memory-bank.md`. **Препятствие:** CLI требует **Node ≥ 22**, на контуре Node 20 — обойдено портативным Node 22.23.5 в `temp/` (система не менялась). **Первый `legacy-scan frontend/src`: 10 находок в 4 гайдах**, из них функциональная — отсутствие `event.isComposing` в обработчиках Enter. См. `activeContext.md` §0.0.61.)

Ранее (2026-11-16): **B3.1 — артефакты удалённой поддержки: серверная часть выкатываема без нового APK** ✅ — миграция **V28** (`device_artifacts`, `device_file_listings` + 2 ключа `app_settings`), изолированное хранилище `/app/artifacts` (volume `artifacts_data`, интерфейс `ArtifactStorage` + `LocalArtifactStorage`), одноразовые токены выгрузки (`ArtifactUploadTokenService`: `SecureRandom`, в БД только SHA-256, constant-time), приём содержимого `POST /rest/artifacts/upload/{token}` **вне HMAC** (тело бинарное), заявка `POST /rest/artifacts/declare/{number}`, снимки каталогов `PUT /rest/plugins/devicefiles/list/{number}`, отчёт `POST …/artifact/{number}/status`, панельные AR1–AR4 (`/api/devices/{deviceId}/artifacts`, `/file-listings`, `/api/artifacts/{id}/content`, `DELETE /api/artifacts/{id}`), настройки S5/S6 (`/api/settings/artifacts`), ретеншен `ArtifactRetentionJob` (05:30), SSE `artifact.created` (ADMIN/OPERATOR), аудит `ARTIFACT`/`REMOTE_SUPPORT`; **тестов 194 → 224** (+30), Contract Guard **+10 маршрутов**, nginx-маршрут выгрузки (`proxy_request_buffering off`). Решения владельца: **скриншот только API ≥ 30** (`AccessibilityService.takeScreenshot`, тихо), `disableScreenshots=true` → **блокировать команду**, ретеншен **7 дней**; **G10 (remote control) — свой агент, после B3**; aPuppet-код **не копируем** (лицензия отсутствует, репозиторий снят). См. `activeContext.md` §0.0.54. Ранее в тот день: **геозоны на карте трека устройства (B2.5)** ✅ — `utils/geofence.ts` отбирает **применимые** к устройству зоны по серверной логике, отдельная Leaflet-панель ниже трека, переключатель видимости + легенда, deep-link `/alerts?geofenceId=...` из таблицы геозон. Ещё ранее: **геозоны и оповещения (B2) реализованы** ✅ — миграция V27, геометрия `GeofenceEvaluator` (хаверсин + ray casting), оповещения только на **переход** границы, каналы UI + webhook + email (секреты только из env), журнал с подтверждением, SSE `alert.created`, UI `/geofences` и `/alerts`, форма настроек в `/settings`. **Выкачено на прод и принято владельцем** ✅: аудит распространения кода и выгрузок — `UPLOAD`/`FILE`, `EXPORT`/`REPORT`, `DELETE`/`DEVICE_LOG`, `CREATE|UPDATE|DELETE`/`APPLICATION_VERSION`; починен латентный баг: сводка логов в отчёте упиралась в кламп панели `size ≤ 500` вместо лимита 10 000 (`DeviceLogService.exportForReport`). Выкатка: `p0audit_backup_20261116_142342`, теги `pre_p0audit_20261116_142342`, md5 15/15 OK, backend healthy. См. `activeContext.md` §0.0.49–0.0.54)

---

## 1. Сводный статус по компонентам

| Компонент | Статус | Комментарий |
|---|---|---|
| Backend (REST API /api) | ✅ Работает | JWT + роли, CRUD устройств/конфигураций/приложений/групп |
| Backend (REST /rest для Android) | ✅ Работает | Enrollment, sync, приёмы логов/**локаций**/инфо, подтверждения команд, **HMAC-SHA256 подпись**; геолокация сохраняется в `device_locations` (V22); **артефакты B3** (`/rest/artifacts/declare|upload`, `/rest/plugins/devicefiles/**`) — приём содержимого выведен из HMAC-проверки (бинарное тело), авторизация одноразовым токеном |
| Тесты backend | ✅ Есть | **224 теста** (JUnit 5 + Mockito): подпись HMAC (валидатор + фильтр), санитизация `mainApp`/`lockMessage`, маппинг команд, **событийный слой SSE**, **аудит-сервис**, **отчёты** (CSV), **геолокация**, **настройки + обработчик ошибок + пользователи**, **compliance-оценка** (`ComplianceEvaluator`), **ретеншен логов**, **геозоны и оповещения** (`GeofenceEvaluator` 14, `GeofenceMonitorServiceTest` 11, `AlertSettingsServiceTest` 8), **артефакты B3** (`ArtifactServiceTest` 11, `LocalArtifactStorageTest` 6, `ArtifactUploadTokenServiceTest` 5, `DeviceFileServiceTest` 9), **Contract Guard** (`ApiSurfaceSnapshotTest`, `BuildInfoContractTest`) |
| CI (GitHub Actions) | ✅ Есть | `.github/workflows/ci.yml`: backend (compile + test + bootJar), frontend (`npm ci` + **typecheck:all** + lint **блокирующий** + build), android (:lib assemble + :app assemble/lintVital; полный lint — информационно) |
| Инструменты разработки фронтенда | ✅ **Modern Web Guidance подключён (2026-11-17)** | Скилл Google Chrome `modern-web-guidance@1.0.1` в **`.agents/skills/modern-web-guidance`** (211 файлов, ~210 гайдов, Apache-2.0, установлен через `npx skills`), манифест `skills-lock.json`; правило **`.clinerules/06-frontend-modern-web.md`** обязывает `search`/`retrieve` перед UI-кодом и отдаёт приоритет нативным веб-стандартам. **Node 22.23.5 установлен системно** (`winget`, §0.0.61-бис). Находок `legacy-scan`: **10 → 2** (мёртвый CSS + IME-safe Enter + скроллбар). См. `activeContext.md` §0.0.61, §0.0.61-бис |
| UI-модернизация панели | ✅ **Выполнена 2026-11-17 (P0/P1/P2/P5)** | **P0:** IME-safe Enter — `utils/keyboard.ts` (`onEnterSubmit` проверяет `nativeEvent.isComposing`; в `@types/react` свойства нет, только deprecated `keyCode`) в `AlertSettingsForm` и `DeviceLogs` — реальный дефект: при вводе иероглифов Enter отправлял форму недонабранным. **P1:** все **8** модалок → нативный `<dialog>` + `showModal()` (+ `hooks/useModalDialog.ts`, CSS `dialog.modal-dialog` + `::backdrop` + `overscroll-behavior: contain`): появились inert-фон, удержание фокуса, top-layer, `Esc`/back-gesture, возврат фокуса (было: 0 `role="dialog"`, 0 обработчиков `Esc`). `role`/`aria-modal`/focus-trap/`Esc`-обработчик намеренно НЕ добавлены (гайд запрещает). **P2:** стандартные `scrollbar-color`/`scrollbar-width` + WebKit-fallback под `@supports not`. **P5:** убран дубль `import './index.css'` из `App.tsx`. Условия безопасности сохранены (`closedby` не `any`; `autoFocus` на «Отмене» при удалении). Проверено: `tsc` 0, `eslint` 0, build OK. См. `activeContext.md` §0.0.61-бис |
| Гигиена репозитория | ✅ **Исправлена 2026-11-17** | `.gitignore` **не отслеживался** — репозиторий был без защиты; широкий `*token*` **прятал рабочие исходники** (`ArtifactUploadTokenService.java` + тест, 2 файла Paho), `.ssh/id_ed25519` не игнорировался, `.claude/` дублировал `.agents/` (junction), android `/build` вместо `build/` давал 1502 артефакта. Итог: untracked 2506 → 0, два коммита (`d61ffd1`, `b83eeb0`). См. `activeContext.md` §0.0.62 |
| Мёртвый CSS во фронтенде | ✅ **Вычищен 2026-11-17** | Удалены `styles/globals.css`, `styles/theme.css`, `App.css` — **никем не импортировались**. Попутно найдена и устранена **реальная поломка**: `animate-pulse-slow` (используется в `Login.tsx`) был определён только в мёртвом файле → анимация не работала; перенесён в `index.css` как утилита Tailwind 4. Проверено: класс в собранном CSS 3 вхождения (было 0) |
| Блокировка устройства | ✅ Работает | Команды lock/unlock, **причина блокировки per-device** (`devices.lock_message`), идемпотентный показ экрана (без мигания и «too many start request»), динамический текст через `setDeviceOwnerLockScreenInfo` |
| Сброс PIN / factory reset | ✅ Работает (Direct Boot) | `RESET_PASSWORD` (reset-token) и `WIPE_DEVICE` (`dpm.wipeData`) выполняются в locked-режиме; опасные команды ограничены `ROLE_ADMIN` + аудит-лог; подтверждение в панели (для wipe — слово `СБРОС`). **Фикс:** reset-token больше не уничтожается повторной выдачей (`initPasswordReset` идемпотентен) |
| Киоск-политики (lock task) | ✅ Работает | Исправлена маска `setLockTaskFeatures`; блокировка клавиши Recents; поле «Основное приложение» (`mainApp`) доступно в панели |
| Панель: валидация `mainApp` | ✅ Работает | Bean-validation на DTO + `sanitizeMainApp` в сервисе; ошибки — 400 с единым форматом |
| Backend (MQTT-публикация) | ✅ Работает | Команды через `MqttPublisher` |
| PostgreSQL + Flyway | ✅ Работает | V1..V28 в репозитории; на проде **V25–V28 применены** (`success=true`, выкатка B3 2026-11-17, см. `activeContext.md` §0.0.58); следующий свободный номер — **V29** |
| Redis / RabbitMQ | ✅ Подняты | Кэш и потоки `device.commands`/`device.events` |
| Frontend (панель) | ✅ Работает | Dashboard, устройства, конфигурации, логи, push, группы; **живое обновление через SSE** (`api/events.ts` + индикатор «Live» в `MainLayout`), polling — только страховка; **геозоны и оповещения** (`/geofences` с картой-редактором, `/alerts` с фильтрами/подтверждением); **слой геозон на карте трека устройства** (B2.5 — показываются только зоны, применимые к устройству); **`tsc` чист (0 ошибок)**, `npm run lint` — **0 проблем** (было 89), скрипт `npm run typecheck` |
| Android-клиент | ✅ Работает | Лаунчер, киоск, конфигурации, WorkManager-задачи, MQTT; **Direct Boot** — push-канал и `reboot` работают в locked-режиме; **краш после `USER_UNLOCKED` устранён** (NPE в `LocationSender`); **NPE в `SimChangedReceiver` устранён** (проверено на живом устройстве) |
| Загрузка изображений (Glide) | ✅ Работает | Picasso → Glide 4.16.0; подпись запросов и `TRUST_ANY_CERTIFICATE` сохранены |
| Удалённое логирование | ⚠️ Зависит от настройки | Требует заданного правила в конфигурации |
| Detailed info | ✅ Реализовано | `DetailedInfoWorker` (15 мин) + ретеншен-джоб |
| Геолокация | ✅ **Реализовано и выкачено (2026-11-14)** | Клиент выгружает ✅ → сервер сохраняет в `device_locations` (V22) ✅ (сквозная проверка на проде пройдена: `test3` шлёт точку **ровно каждые 60 с**, `saved 1`); `LocationService` (валидация + лимит пачки), `GET /api/devices/{deviceId}/locations` (+`/latest`), `LocationRetentionJob`, вкладка «Геолокация» в карточке устройства. Техдолг №19 закрыт (фикс контракта — техдолг №22). **Карта трека (D16) — выкачено на прод 2026-11-16** |
| Аудит действий администратора | ✅ **Реализовано (2026-11-14), расширено и выкачено (2026-11-16)** | Таблица `audit_log` (V23), `AuditService.record()` (`REQUIRES_NEW`, IP, JSONB без секретов), `GET /api/audit` (ADMIN), страница `/admin/audit`; покрыты CRUD устройств/конфигураций/групп/приложений, команды, push, подтверждения с устройства, **пользователи, настройки, версии приложений (`APPLICATION_VERSION`), загрузка/удаление файлов (`UPLOAD|DELETE`/`FILE`), очистка логов (`DELETE`/`DEVICE_LOG`), выгрузка отчётов (`EXPORT`/`REPORT`), авто-ротация логов (scope `retention`)**. Прод-проверка: в `audit_log.details` секретов **0** |
| Compliance-политики (соответствие) | ✅ **Реализовано 2026-11-16 (не выкачено)** | Миграция **V26** (`configurations.compliance_*`, `devices.compliance_status|violations|checked_at`, индекс `idx_devices_compliance`); `ComplianceEvaluator` — чистая логика, 7 кодов нарушений (API level, GPS/Wi-Fi выключены, Bluetooth/USB включены, низкий заряд, отсутствие связи); `ComplianceService` (оценка при приёме detailed info, enrollment, смене конфигурации, `reevaluateAll`); `ComplianceEvaluationJob` (ежечасно — ловит «устаревание» offline); фильтр `?compliance=` в `GET /api/devices`; отчёт `GET /api/reports/compliance`; UI: колонка «Соответствие» + фильтр + чип в списке устройств, секция политики в форме конфигурации |
| Версия сборки | ✅ **Реализовано 2026-11-16 (B5′.4)** | `springBoot { buildInfo() }` → `META-INF/build-info.properties` в `bootJar`; `GET /actuator/info` отдаёт **только** build-info (`management.info.defaults.enabled: false`, per-element `build.enabled: true` имеет приоритет); защита от отката — `BuildInfoContractTest` (4 теста). Требует аутентификации, nginx не проксирует |
| Живое обновление панели (SSE) | ✅ **Выкачено на прод (2026-11-15)** | `GET /api/events/stream` (SSE, `SseEmitter`) + `POST /api/events/ticket` (одноразовый тикет, TTL 30 с); событийный слой `com.qmdm.event` (публикация **после коммита**, fan-out с фильтрацией по authority, heartbeat 25 с, лимит 5 соединений/пользователь); инвалидация кэшей React Query без перезагрузки. **Проверено локально (11 проверок) и на проде**: `SSE fan-out: location.created delivered=1` от реального `test3`, активные подписки панели, `nginx -t` ok, HMAC-строгий режим не нарушен. Откат: `qmdm-*:predeploy_20261115_071430` + `/home/hmdm/deploy_backup_20261115_071430` |
| Отчёты (CSV) | ✅ **Реализовано (2026-11-14)** | `ReportService` + `GET /api/reports/{inventory,commands,logs-summary,audit}` (UTF-8 BOM, разделитель `;`, защита от формул Excel); страница `/reports` |
| QR-provisioning | ✅ Реализовано | `DeviceQrController` + `ApkSignatureService` |
| Безопасность (HMAC/JWT) | ✅ Работает | **HMAC-SHA256** (был SHA-1), constant-time сравнение, **строгий режим на проде включён** (`require-signature: true` — неподписанные `/rest/**` → 401; клиент реально подписывает), секреты только в env; `allow_anonymous false` в Mosquitto; CORS сужен |

Легенда: ✅ работает · ⚠️ работает с ограничениями · ❌ не реализовано · 🚧 в работе

---

## 2. Что уже работает (детально)

### 2.1. Управление устройствами

- Регистрация/enrollment устройства по `deviceId` (IMEI / серийник / введённое значение).
- Список устройств с фильтрами (группа, конфигурация, поиск по name/deviceId/model/manufacturer).
- Карточка устройства: info (JSONB), detailed info, статус, `lastSeen`, привязка к конфигурации/группе.
- Импорт устройств (CSV) и bulk-операции с группами.
- Удаление, блокировка (`locked`), назначение конфигурации.

### 2.2. Конфигурации

- CRUD конфигураций: общие параметры, киоск-политики, дизайн, приложения, файлы,
  настройки приложений, действия, правила логирования.
- Полная замена дочерних коллекций при обновлении (`ConfigurationService`).
- Валидация `packageId` правил логирования (check-констрейнт `chk_logging_rules_package_id` в БД
  + regex на сервере + regex в UI).

### 2.3. Приложения и файлы

- Каталог приложений с версиями (`application_versions`), загрузка APK, вычисление SHA-256 подписи.
- Раздача файлов через `/files/**` (nginx → backend).
- Контроль целостности загруженных файлов по MD5 на клиенте.

### 2.4. Команды и push

- Создание команд в БД (`Command` со статусами PENDING → SENT → …).
- Доставка: MQTT-уведомление + short-polling `GET /rest/notifications/device/{number}`.
- Подтверждение с клиента: reset / reboot / password reset.
- Push-сообщения с историей (`push_history`, раздел панели «Push-сообщения»).

### 2.5. Телеметрия

- Удалённые логи (см. §3 — зависит от правил).
- Detailed info: сбор на клиенте, выгрузка, хранение с ретеншеном.
- Геолокация: очередь на клиенте ✅ → выгрузка ✅ → **серверное хранение ✅** (`device_locations`,
  `LocationService`, см. `.clinerules/03-api-contracts.md` R8, D14, D15).
- Dashboard-статистика (`StatsService`, `DashboardStatsDTO`) — 7 счётчиков устройств/команд.

### 2.2a. Коды ответов API (исправлено 2026-11-15, выкачено на прод)

- **Было:** `GlobalExceptionHandler` имел единственный `@ExceptionHandler(RuntimeException.class)`
  с жёстким `HttpStatus.BAD_REQUEST`. Так как `ResponseStatusException` наследует
  `RuntimeException`, **весь** `/api/**` отдавал `400` вместо заявленных `404`/`409`/`403`.
- **Стало:** добавлен `@ExceptionHandler(ResponseStatusException.class)` →
  `ResponseEntity.status(ex.getStatusCode())`, сохраняющий объявленный код.
  Локальный обработчик контура устройств (`HmdmPublicApiController`) сохранил приоритет.
- **Проверено на проде:** `GET /api/admin/users/{нет}` → `404`, дубликат → `409`,
  опасная команда без ADMIN → `403`; формат `{"message","status"}` не изменился.
- **Регрессия:** `GlobalExceptionHandlerTest` (5 тестов); всего **99 тестов, 0 падений**.

### 2.5c. Управление пользователями панели (2026-11-15)

- **Контур:** `/api/admin/users` — только `ROLE_ADMIN` (правило `/api/admin/**` в
  `SecurityConfig` + `@PreAuthorize` на классе).
- **Операции:** список с поиском, создание, изменение (email/ФИО/роли/enabled),
  сброс пароля, удаление. Логин неизменяем, пароль — только отдельным сбросом.
- **Инварианты (`UserService`):** нельзя удалить/отключить/разжаловать себя; нельзя
  оставить систему без администратора (`countByRoles_Name("ROLE_ADMIN") <= 1`);
  роли — только из справочника `roles`; пароли — BCrypt без логирования и без возврата в DTO.
- **Безопасность:** `UserDto` не содержит поля пароля; `Role.permissions` закрыт
  `@JsonIgnore`; в аудите — только `username`/`enabled`/`roles`.
- **UI:** страница `/admin/users` в разделе «Администрирование» (видна только ADMIN),
  поиск, бейджи ролей, пометка «(вы)», отключённая кнопка удаления себя.
- См. `.clinerules/03-api-contracts.md` §4.7, `activeContext.md` §0.0.45.

### 2.5a. Живые данные в панели (SSE, 2026-11-15)

- **Транспорт — Server-Sent Events** (выбран вместо WebSocket/STOMP: односторонний push,
  проходит через существующий nginx, `SseEmitter` из spring-web без новых зависимостей,
  виртуальные потоки Tomcat уже включены). MQTT-over-WS **не** использован — это контур
  устройств (нарушило бы принцип наименьших привилегий).
- **Backend**: `com.qmdm.event` — `DomainEvent` (тип + id + meta + `requiredRoles`),
  `DomainEventPublisher` (публикует **после коммита** транзакции), `EventStreamService`
  (fan-out в памяти, фильтрация событий по authority подписчика, heartbeat 25 с,
  лимит 5 соединений/пользователь, авто-снятие emitter'ов), `EventStreamController`
  (`GET /api/events/stream`, `POST /api/events/ticket`), `EventTicketService` (одноразовые
  тикеты, `SecureRandom`), `EventTicketAuthenticationFilter` (авторизация потока).
- **Инциденты обновления:** `device.updated`, `command.status`, `log.created`,
  `location.created`, `push.created` (ADMIN/OPERATOR), `audit.created` (только ADMIN).
- **Принцип:** событие — «сигнал», а не данные: тело сущности и секреты в поток **не** попадают;
  фронт инвалидирует кэш и добирает данные обычным REST (там же и `@PreAuthorize`).
- **Frontend**: `api/events.ts` (`useServerEvents`) — тикет → `EventSource` → `invalidateQueries`
  по типу события; экспоненциальный реконнект (0.5–15 с); индикатор «Live» в шапке.
- **Polling оставлен страховкой:** `refetchInterval` 5 мин + `refetchIntervalInBackground: false`
  (было 10–15 с по каждому открытому табу).
- **nginx**: отдельная `location = /api/events/stream` с `proxy_buffering off`,
  `proxy_read_timeout 3600s` (иначе события «залипают» в буфере).
- **Сквозной тест (локальный Docker-стек, 11 проверок)** ✅: вход по JWT (:8080 и через nginx :3000),
  тикет 43 симв. и одноразовость, поток напрямую и через nginx (`ready` + `domain-event` + `:hb`),
  события `device.updated` / `command.status` / `audit.created`, фильтрация по authority
  (подписка VIEWER не получает `audit.created`), `nginx -T` подтверждает `proxy_buffering off`.
- **Исправлено попутно:** `PATCH /api/devices/{devId}/configuration`, `PATCH /api/devices/{id}/group`
  и `PATCH /bulk/group` писали в БД из контроллера и **не публиковали** `device.updated`
  (панель обновилась бы только поллингом) — добавлен `DomainEventPublisher` в `DeviceController`.
- **Статус выкатки:** ✅ **выкачено на прод `hmdm.qrity.kz` 2026-11-15**
  (см. `activeContext.md` §0.0.42; откат — `techContext.md` §3.1a).

### 2.5b. Дашборд панели на реальных данных (2026-11-15)

- **Проблема:** `/` показывал захардкоженные заглушки — CPU 42%, трафик 2.4 ГБ, диск 64%,
  «+12% к прошлому месяцу», мок-список «Последние действия», нерабочий селект периода.
- **Решение:** добавлен `frontend/src/utils/dashboardMetrics.ts` — чистая функция
  `buildDashboardMetrics(devices)`, считающая реальные агрегаты из `GET /api/devices`
  (`lastSeen`, `enrolledAt`, `locked`, `configurationId`, `groupId`, `info`, `detailedInfo`).
- **Карточки:** онлайн/офлайн (порог 5 мин), средний заряд, занятость памяти, «Онлайн сейчас»,
  «Группы и конфигурации» (групп / без конфигурации / заблокировано), рост парка за 24 ч.
- **Убрано:** CPU, трафик, диск, фейковые тренды и мок-список (нет источника данных на сервере).
- **График:** `ActivityChart` переведён на `BarChart` распределения по свежести связи;
  «распределение по статусам» — как было (из `DashboardStatsDTO`); «Недавно на связи» —
  реальные устройства со ссылками на карточки.
- **Проверки:** `tsc` (app+node), `eslint .`, `vite build` — всё зелёное.
  Выкатка на прод — `activeContext.md` §0.0.44, скрипты `temp/dashdeploy/`.


### 2.6. Android-клиент

- Лаунчер с экраном приложений, киоск-режим, блокировка кнопок/статус-бара.
- Device Owner через provisioning (QR) или `dpm set-device-owner`.
- Миграция на новый сервер (`newServerUrl` → `MigrationHelper`).
- WorkManager-задачи: логи, polling, device info, обновление приложений, MQTT-reconnect.
- Primary/secondary сервер (отказоустойчивость).
- Библиотека `lib/` (AAR) для интеграции сторонних приложений с MDM.
- **Загрузка изображений через Glide 4.16.0** (обои рабочего стола/заставки, иконки приложений)
  с сохранением подписи запросов и трёхуровневого кэша (локальный файл → дисковый кэш → сеть).
- **Accessibility-сервис включается программно** (2026-11-17, §0.0.60): `AccessibilityServiceHelper`
  (`ensureEnabled`) + объявленная `WRITE_SECURE_SETTINGS`; список сервисов **объединяется**
  (чужие сервисы и их флаги сохраняются). Точки вызова: старт лаунчера, инициализация сервисов,
  синхронизация конфигурации. Требует выдачи разрешения при provisioning
  (`adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS`),
  которое **переживает** обновление APK. Без разрешения — управляемая деградация (без падений).

### 2.6. Инструменты разработки фронтенда (2026-11-17)

- **Modern Web Guidance (Google Chrome) подключён** (§0.0.61): скилл
  `modern-web-guidance@1.0.1` в `.agents/skills/modern-web-guidance` (211 файлов,
  ~210 гайдов, Apache-2.0) + манифест `skills-lock.json` в корне.
- Правило **`.clinerules/06-frontend-modern-web.md`**: перед любым новым UI или
  рефакторингом компонентов — `search` → `retrieve`; приоритет нативных веб-стандартов
  (`<dialog>`, Popover API, CSS Anchor Positioning, `@container`, View Transitions,
  `:user-valid`/`:user-invalid`) вместо JS-костылей; строгая типизация React
  (`interface` Props, `useRef<HTMLDialogElement | null>(null)`, `any` запрещён).
- **Wide-рефакторинг** — через `legacy-scan <path>` с верификацией находок по рубрике
  `keepWhen`/`dropWhen` и обязательной перепроверкой после правок.
- **Ограничение окружения:** CLI требует **Node ≥ 22**. ✅ **Решено:** Node 22.23.5
  установлен **системно** (`winget install --id OpenJS.NodeJS.22`); портативный Node 22
  в `temp/` больше не нужен. Vite 7 / Docker (`node:20-alpine`) / CI (`node-version: '20'`)
  не затронуты.
- **Первый аудит `frontend/src`:** 10 находок в 4 гайдах; после вычистки мёртвого CSS — **7**.
- **Мёртвый CSS:** удалены `styles/globals.css`, `styles/theme.css`, `App.css`. Вместе с ними
  ушла **реальная поломка**: `animate-pulse-slow` (класс в `Login.tsx`) определялся только
  в неподключённом файле → анимация не работала; теперь это утилита Tailwind 4 в `index.css`.
- **План модернизации UI** — в `activeContext.md` §0.0.61-бис (§4): P0 IME-Enter,
  P1 диалоги на `<dialog>`, P2 скроллбар, P3 логотип, P4 `toSorted()` (требует решения по `lib`).


---

## 3. В процессе / требует внимания

| Тема | Состояние | Что нужно |
|---|---|---|
| Удалённое логирование на dev | ⚠️ Не подтверждён сквозной поток | Задать правило в конфигурации и проверить `device_log` |
| Семантика «Все приложения» в правилах | ✅ Исправлено (2026-11-12) | Клиент: SQL `(packageId IS NULL OR packageId = '' OR packageId = ?)`; проверено unit-тестом (5/5). См. §5 |
| Верификация команд на живом устройстве | 🚧 Не завершена | Прогнать reboot/lock, сверить статусы `Command` |
| Актуализация реестра API | ✅ **Завершена 2026-11-13, дополнена 2026-11-16 (B3)** | `.clinerules/03-api-contracts.md` приведён к фактическому коду: 16 REST-эндпоинтов `/rest/**` (+ R4a long-polling, **+ R13–R16 артефактов B3**), полный разбор `dto/hmdm/*`, §3.1a DTO артефактов, §3.2 MQTT-топики, весь контур `/api/**` (**+ §4.8a AR1–AR4/S5–S6**), фактические форматы ошибок. Пометки *(уточнить)* — **0** |
| Артефакты удалённой поддержки | ✅ **B3.1–B3.4 выкачены на прод 2026-11-17** | **B3.1** (сервер): V28 + AR1–AR4/S5–S6 + R13–R16, хранилище `/app/artifacts` (volume `artifacts_data`), одноразовые токены, ретеншен 05:30, SSE `artifact.created`. **B3.2**: `CommandType.REQUEST_SCREENSHOT\|LIST_FILES\|PULL_FILE` + push-маппинг, `RemoteSupportService` — guard'ы `apiLevel ≥ 30` (409), `disableScreenshots=true` (403), VIEWER исключён (403), белый список каталогов + запрет `..` (400), аудит `REMOTE_SUPPORT`/`ARTIFACT`. **B3.4** (панель): «Удалённая поддержка» в карточке устройства, файловый браузер, список артефактов, форма настроек, SSE-инвалидация. **B3.3** (Android): `FileAccessPolicy`, `ScreenshotCapture` (API ≥ 30, `canTakeScreenshot`), `ArtifactUploadWorker` (declare → upload → status), пропуск upload в `SignatureInterceptor`; **починены 3 разрыва связки** (`artifactId` в `declare`, `LIST_FILES` без фантомного артефакта, дедупликация push). **Выкатка 2026-11-17:** 125 файлов, V25–V28 применены, backend healthy, три домена не тронуты (см. `activeContext.md` §0.0.58). **Сквозная проверка на `test3` пройдена** (§0.0.59: снимок `READY`, 2 МБ, SHA-256 сверен, токен погашен, 0 фантомных артефактов). **Accessibility включается программно** (§0.0.60). Осталось: выдать `WRITE_SECURE_SETTINGS` на парке + поднять версию APK для раскатки |
| Карта геолокации (трек) | ✅ **Реализовано 2026-11-15, выкачено на прод 2026-11-16** | Backend D16 (`GET .../locations/track`, фильтр по `ts`, окно ≤31 сут, `maxPoints` [2,2000] + прореживание); frontend: Leaflet 1.9.4 + растровый слой, панель трека с выбором периода. **Источник тайлов задаётся в UI** (раздел «Настройки», `GET`/`PUT /api/settings/map`, таблица `app_settings` V24) — по умолчанию **внешний OpenStreetMap**; смена не требует пересборки. Прод проверен: V24 `success=true`, бандл содержит маркеры, без JWT → 403. См. `activeContext.md` §0.0.47–0.0.48 |
| Нормализация кодировок (кириллица/UTF-8) | 🚧 Не начата | Привести файлы к единому UTF-8 |

---

## 4. Технический долг

### 4.1. Безопасность (приоритет: высокий)

| # | Проблема | Где | Риск | Статус |
|---|---|---|---|---|
| 1 | Захардкожен `REQUEST_SIGNATURE` | `qurity-mdm-android/app/build.gradle` | Высокий | ✅ **Устранено 2026-11-12** — значение из `local.properties` (в `.gitignore`) |
| 2 | Захардкожен `LIBRARY_API_KEY` | `qurity-mdm-android/app/build.gradle` | Высокий | ✅ **Устранено 2026-11-12** — значение из `local.properties` |
| 3 | Захардкожен `qmdm.security.shared-secret` | `backend/.../application.yml` | Высокий | ✅ **Устранено 2026-11-12** — `${QMDM_SHARED_SECRET}` (env) |
| 4 | HMAC-**SHA1** вместо SHA-256 | `HmacSignatureValidator` | Средний | ✅ **Устранено 2026-11-12** — `HmacSHA256` + constant-time сравнение |
| 5 | Неподписанные запросы не блокируются | `HmacSignatureFilter` | Высокий | ✅ **Реализовано 2026-11-12** — флаг `QMDM_REQUIRE_SIGNATURE`; **включить после выката backend на прод** |
| 6 | `allow_anonymous true` в Mosquitto | `mosquitto/config/mosquitto.conf` | Высокий | ✅ **Устранено 2026-11-12** — `false` + `password_file` + `acl_file` (файлы ранее не подключались) |
| 7 | CORS: `AllowedHeaders("*")` + credentials | `SecurityConfig` | Средний | ✅ **Устранено 2026-11-12** — явный список заголовков, origins из конфигурации |
| 8 | Секреты в рабочей копии (`open-webui.env`, `ssl/*`, `passwd*`) | корень репозитория | Высокий | ⚠️ В `.gitignore`; **ротация — решение владельца** (значения не выводились) |
| 9 | Подпись запросов работала «вхолостую» | `ServerService` ↔ `HmacSignatureFilter` ↔ контроллер | Высокий | ✅ **Устранено 2026-11-12**: клиент не отправлял `X-Signature`, фильтр искал его, контроллер не проверял. Теперь подпись реально валидируется (проверено на живом устройстве) |
| 10 | `sendError(401)` отдавал 403 | `SecurityConfig` | Средний | ✅ **Устранено 2026-11-12** — `/error` в `permitAll()` |
| 11 | Одноразовое чтение тела запроса | `HmacSignatureFilter` | Средний | ✅ **Устранено 2026-11-12** — `CachedBodyHttpServletRequest` (иначе POST → 400) |
| 12 | Значение `qmdm.security.shared-secret` засветилось в выводе терминала | вспом. скрипт (диагностика `.env`) | Средний | ✅ **Закрыто 2026-11-15** — владелец подтвердил: секрет **временный, не боевой**, ротация не требуется. Значение повторно не выводилось, в git не попадало. См. `activeContext.md` §0.0.43, §0.0.21a |

### 4.3. Данные панели (качество UI)

### 4.4. Оповещения геозон (B2) — эксплуатация

| # | Проблема | Где | Риск | Статус |
|---|---|---|---|---|
| 26 | Новые env каналов оповещений **не добавлены в `.env`** боевого контура | корневой `.env` | Средний | ⚠️ **Задача владельцу:** при включении внешних каналов задать `QMDM_ALERT_WEBHOOK_URL`, `QMDM_ALERT_SMTP_HOST`, `QMDM_ALERT_SMTP_PORT`, `QMDM_ALERT_SMTP_USERNAME`, `QMDM_ALERT_SMTP_PASSWORD`. Отсутствие значений **не ломает** систему: каналы считаются ненастроенными (`webhookConfigured`/`emailConfigured = false`), панель показывает предупреждение, UI/SSE-журнал работают. Я `.env` не читал и не правил (`.clinerules/04-security-mdm.md` §1.1) |
| 27 | Zon-монитор по джобу идёт по **всем** зонам × устройствам (15 мин) | `GeofenceMonitorService.evaluateAll` | Низкий | ⏳ При росте парка (>2–3 тыс. устройств) заменить на выборку «устройства с последней точкой за N часов» одним SQL-запросом |
| 28 | Внешние каналы не сохраняют факт неудачной доставки | `AlertChannelService` (`log.warn`) | Низкий | ⏳ Если потребуется разбор «почему не пришло» — добавить таблицу попыток доставки (по аналогии с `push_history`), без записи секретов |

### 4.2. Архитектура / качество кода

| # | Проблема | Комментарий |
|---|---|---|
| 9 | Клиент использует `AsyncTask` | ✅ **Завершено (Sprint 6, 2026-11-13).** `AsyncTask` полностью выведен из кода: Партия 1 — `SendDeviceInfoTask` → `worker/SendDeviceInfoWorker`; Партия 2 — `pro/LocationSender` → `worker/LocationSenderWorker`; Партия 3 — `GetServerConfigTask`/`GetRemoteLogConfigTask`/`ConfirmRebootTask` → `util/BackgroundRunner`; Партия 4 — `ConfirmDeviceResetTask`/`ConfirmPasswordResetTask` + 8× `AsyncTask.execute` в `PushNotificationProcessor` → `BackgroundRunner` / `BackgroundRunner.run(Runnable)`; Партия 5 — 13 анонимных `new AsyncTask` → `new BackgroundRunner`. Все партии проверены на живом устройстве, включая Direct Boot (locked: `RUNNING_LOCKED` → `BackgroundRunner.run()` + `doInBackground()` + `onPostExecute()`, 0 крашей). **Итоговое правило:** fire-and-forget (очередь/heartbeat) → WorkManager; «запрос → UI-продолжение», анонимный фон и Direct Boot-команды → `util/BackgroundRunner` |
| 10 | Direct SQLite без миграций | ✅ **Закрыто 2026-11-13.** Схема сделана **декларативной и идемпотентной**: все `CREATE TABLE` → `CREATE TABLE IF NOT EXISTS` (все 5 классов-таблиц), `DatabaseHelper` применяет единый `applySchema(db)` из `onCreate` **и** `onUpgrade` (устранён дрейф `onCreate`↔`onUpgrade`, который давал `duplicate column` при v1→v6), колонки добавляются идемпотентным `ensureColumn(...)` через `PRAGMA table_info`. `DATABASE_VERSION` 6 → **7**. Валидация: `sqlite3` на хосте **13/13 PASS** (fresh DB, v1→v7 без `duplicate column`, 3× идемпотентность) + живое устройство `RF8N90KMN9J` (миграция v6→v7 без `SQLiteException`, `RemoteLogWorker` цикл «upload → 0»). См. `activeContext.md` §0.0.29 |
| 11 | Типы в SQLite как TEXT | ✅ **Закрыто 2026-11-13.** Привязки `execSQL(..., new String[]{...})` переведены на типизированные `Object[]` во всех классах-таблицах (timestamps → `INTEGER`, level → `INTEGER`, координаты → `REAL`, флаги → `INTEGER`/`0|1`, значения памяти). Числа теперь хранятся с нативной аффинностью, а не как TEXT. `rawQuery` оставлен на `String[]` (ограничение Android API), в `LogConfigTable.match` — пояснительный комментарий. Попутно починен реальный баг `LogTable.deleteOldItems()`: передавался `oldTs` в `DELETE_FROM_LOGS` (`WHERE _id=?`) вместо `DELETE_OLD_LOGS` (`WHERE ts < ?`). Проверено: bind INTEGER/REAL + round-trip, аффинити-сравнение, починенный `deleteOldItems` (см. `temp/db_migration_check.py` 13/13 PASS) |
| 12 | Дублирующиеся DTO | `dto/` и `dto/hmdm/` частично пересекаются по смыслу | ⚠️ частично: слой `mapper/` (MapStruct) расширен до **17 мапперов** (панель + контур устройства), маппинг Entity→DTO полностью вынесен из сервисов; полное объединение `dto/`↔`dto/hmdm/` не делается намеренно (разные контракты — §03-api-contracts) |
| 13 | Однотипные NPE в парах «primary → secondary» | **Закрыто 2026-11-12**: `LocationSender`, `DetailedInfoWorker` (11-11), затем добавлена утилита `util/ResponseUtils` (`body()`/`isSuccessful()`/`code()` — null-safe) и применена в `GetServerConfigTask` (4 блока + `buildTaskErrorText`), `RemoteLogWorker`, `PushNotificationWorker`, `SendDeviceInfoTask`, `MainActivity.SendDeviceInfoWorker`, `ConfirmReboot/DeviceReset/PasswordResetTask`. ✅ **Дочищено 2026-11-13**: остатки в `MigrationHelper`, `GetRemoteLogConfigTask`, `DetailedInfoWorker` (×2) и secure-ветках `GetServerConfigTask` — прямых `response.body()` без guard в клиенте **не осталось** (см. §0.0.31) |
| 14 | NPE в `BroadcastReceiver.onReceive()` роняют процесс | **Закрыто 2026-11-12**: `SimChangedReceiver` + 2 ресивера `MainActivity` (11-11), затем `BootReceiver`, `UserUnlockedReceiver`, `ShutdownReceiver`, `AdminReceiver` (12-11) — все обёрнуты в `try/catch (Throwable)`, `intent`/extras читаются null-safe. Причина системная: default-uncaught-обработчик в `MainActivity` ловит исключение и делает `System.exit(0)` → лаунчер перезапускается. **Правило:** любой `onReceive()` оборачивать в `try/catch`, а данные интента (`getAction()`, `getExtras()`, extras-значения) проверять на `null`. Проверено на живом устройстве: 4 ресивера, PID не менялся. ✅ **Дочищено 2026-11-13**: защищены оставшиеся 8 `onReceive` (`StatusControlService`, `LockActivity`, `ConfigUpdater`, 2× `MainActivity`, `PushNotificationMqttWrapper`, lib `QurityMDM`) — итого **12/12**; проверено: PID не менялся (§0.0.31) |
| 15 | Stateful-API Android вызываются неидемпотентно | `setResetPasswordToken()` *заменяет* токен (удаляет активный) — вызов при каждом старте `MainActivity` ломал сброс пароля (см. `activeContext.md` §0.0.14). **Правило:** перед модифицирующим вызовом проверять состояние (`isResetPasswordTokenActive`) и/или держать флаг «уже применено» |
| 16 | `npm run lint` был сломан + 89 замечаний | Скрипт падал (`TypeError: Cannot set properties of undefined`): override `ajv@^8` ломал ESLint 9, которому нужен ajv 6. ✅ **Починено 2026-11-12** (override сужен до `@hookform/resolvers`). После починки выявлено 89 предсуществующих замечаний. ✅ **Закрыто 2026-11-12 (Sprint 4):** все 89 разобраны (**→ 0**), `lint` включён блокирующим в CI (убран `continue-on-error`). См. `activeContext.md` §0.0.18 |
| — | ~~Резервные файлы (черновики)~~ | ✅ **Удалено 2026-11-11** — 29 файлов (`*_back`, `*_backup`, `*_old`, `*.save`, `*_save`, `*.bak`) в backend/frontend + `backend/bin/**`; плюс `.clinerules.legacy.bak`; см. `activeContext.md` §0.0.4–0.0.5. Проверка: резервных файлов в репозитории — **0** |
| 17 | Отсутствуют тесты (backend) | `backend/src/test/**` — покрытие частичное: **161 тест** JUnit 5 + Mockito (Sprint 2 + доводка 2026-11-13 + SSE-слой + аудит/отчёты/геолокация/настройки/обработчик ошибок/пользователи + compliance/ретеншен/Contract Guard); расширять по мере правок. См. `activeContext.md` §0.0.16, §0.0.32, §0.0.49, §0.0.51 |
| 18 | Android Lint: 92 errors / 375 warnings | ✅ **Закрыто 2026-11-13** (гибридная стратегия). Безопасные замечания исправлены в коде: `OnClick` (реальный баг — `android:onClick` на non-View методе), `MissingSuperCall`×2, `RtlCompat`×2, `MissingLeanbackLauncher`, `NewApi`×12 (`SDK_INT`-guard / версионные ветки), `WrongConstant`×16 (`getSystemService("…")` → `Context.*`; магические числа `48/5/296/32768/537001984/262184` → именованные константы; попутно найден и исправлен неверный `ClientDefaults.MAX_MSG_SIZE` в `addFlags`), `NewApi` в `styles.xml` (`tools:targetApi`). **92 → 31 errors** (−66%). Остаток зафиксирован в **`app/lint-baseline.xml`**: 24 `MissingTranslation` (i18n-долг — вынесен в roadmap) + 7 `Range` в **vendor-коде Eclipse Paho**. В `app/build.gradle` добавлен блок `lint { baseline; abortOnError true }`; в CI полный `:app:lintMasterRelease` стал **блокирующим** (был informational). **Проверено:** lint `EXIT=0`; sanity-тест — новая проблема валит сборку (baseline её НЕ глушит); APK на устройстве `RF8N90KMN9J` — Device Owner сохранён, 0 FATAL. См. `activeContext.md` §0.0.36 |
| 19 | **Геолокация не сохраняется на сервере** | ✅ **Закрыто 2026-11-14 (V22).** Таблица `device_locations`, `DeviceLocation` + репозиторий + `LocationService` (валидация координат/времени, лимит пачки 500, 403 для неизвестного устройства); `sendLocations` сохраняет; `GET /api/devices/{deviceId}/locations` (+`/latest`); `LocationRetentionJob` (04:00 UTC); UI-вкладка в карточке устройства. См. `activeContext.md` §0.0.37 |
| 20 | Аудит-лог действий администратора | ✅ **Закрыто 2026-11-14 (V23).** `audit_log` + `AuditService` (`REQUIRES_NEW`, секреты не пишутся), `GET /api/audit` (ADMIN), страница `/admin/audit`. Ранее был только `log.warn("AUDIT: …")` для 4 команд |
| 21 | Отчёты (inventory/commands/logs/audit) | ✅ **Закрыто 2026-11-14.** `ReportService` + CSV-эндпоинты (`/api/reports/**`), страница `/reports` |
| 22 | **Контракт локаций: клиент шлёт `ts`, сервер ждал `timestamp`** | ✅ **Закрыто 2026-11-14.** Обнаружено при сквозной проверке: `received 1 location items … (saved 0)` — все точки отбрасывались, т.к. `dto/hmdm/LocationItem.timestamp` оставался `null`. Исправлено `@JsonAlias({"ts"})` + `@JsonIgnoreProperties(ignoreUnknown = true)` (обратная совместимость сохранена). См. `activeContext.md` §0.0.39 |
| 24 | **Пробелы покрытия аудитом: версии приложений, файлы, очистка логов, выгрузка отчётов** | ✅ **Закрыто и выкачено на прод 2026-11-16 (принято владельцем).** Распространение кода на парк и выгрузка данных парка происходили **бесследно**. Добавлены: `UPLOAD`/`FILE` (загрузка файла/APK, в т.ч. `upload-apk-info`), `DELETE`/`FILE`, `CREATE|UPDATE|DELETE`/`APPLICATION_VERSION`, `DELETE`/`DEVICE_LOG` (purge — обе области), `EXPORT`/`REPORT` (все 4 CSV-отчёта). Новые константы в `AuditService`, страница `/admin/audit` понимает новые типы (подписи + фильтр). Секретов в `details` нет. Прод: `audit_log` содержит записи `EXPORT`/`UPLOAD`/`DELETE`, утечек секретов 0. См. `activeContext.md` §0.0.49–0.0.50 |
| 25 | **Отчёт «Логи устройства» молча обрезался до 500 строк** | ✅ **Закрыто и выкачено на прод 2026-11-16.** `ReportService.logsSummaryCsv` передавал `size = MAX_ROWS` (10 000) в `DeviceLogService.search`, где действует кламп панели `size ≤ 500` — заявленный лимит отчёта был недостижим. Добавлен `DeviceLogService.exportForReport` (лимит `MAX_EXPORT_ROWS = 20000`, кламп панели не применяется); отчёт использует его. Проверено тестом `ReportServiceTest.logsSummaryPassesReportLimit`; CSV на проде отдаётся корректно (BOM + `;`, открывается в Excel) |
| 23 | **Боевой каталог был «отстающим» от репозитория (до MapStruct §0.0.33)** | ✅ **Устранено 2026-11-14.** На сервере отсутствовали **12 мапперов** (`mapper/*` было 6 из 18) и `DeviceService` был ручной версии → сборка падала. Сверка MD5-манифестов (209 ↔ 221) показала: лишних файлов на сервере нет, дрейф только «не хватает/старее». Выложены 12 мапперов + 2 сервиса. **Процедурная рекомендация:** после каждой выкладки обновлять список серверных файлов, чтобы дрейф не копился |
| — | ~~Ошибки `tsc` во frontend (42/16)~~ | ✅ **Устранено 2026-11-11** — см. `activeContext.md` §0.0.3. Добавлен `npm run typecheck`
| — | ~~Профилактика черновиков~~ | ✅ **Сделано 2026-11-11** — созданы `.gitignore` (корень) и `frontend/.gitignore` (секреты, сборка, черновики, логи); `tsconfig.tsbuildinfo` убран из индекса git; см. `activeContext.md` §0.0.5 |
| 26 | **`.gitignore` не отслеживался и защищал не то, что нужно** | ✅ **Закрыто 2026-11-17 (коммиты `d61ffd1` + `b83eeb0`).** (а) Корневой `.gitignore` **не был в индексе** — репозиторий вообще без защиты; (б) широкий шаблон `*token*` **прятал от git рабочие исходники**: `ArtifactUploadTokenService.java` (+ его тест, оба выкачены на прод в B3), 2 файла Eclipse Paho в Android-клиенте, гайд скилла; заменён на явный список носителей токенов; (в) `.ssh/id_ed25519` **не игнорировался** — добавлен `.ssh/` (ключ на `origin` не ушёл: проверено `git rev-list origin/main --objects`); (г) `.claude/` дублировал `.agents/` (junction → 210 дублей); (д) `qurity-mdm-android/.gitignore` имел `/build` вместо `build/` → 1502 артефакта сборки. Итог: untracked 2506 → 0. См. `activeContext.md` §0.0.62 |
| 27 | **Секрет присутствует в локальных теневых refs Cline** | ⚠️ **Открыто, требует решения владельца (2026-11-17).** Приватный ключ `.ssh/id_ed25519` (blob 399 Б) присутствует **только** в `refs/cline/checkpoints/**` (57 ссылок — checkpoint-снимки инструмента, **не** ветки проекта). В `HEAD` и **`origin/main` его нет** (на удалённый репозиторий не ушёл), истории `-- .ssh` нет. Агент **не** удаляет ссылки и **не** ротирует ключ сам (`04-security-mdm.md` §9): решение — за владельцем (`git update-ref -d refs/cline/checkpoints/<...>` + `git gc --prune=now` либо удаление/ротация ключа). См. `activeContext.md` §0.0.62 |
| 28 | **11 инлайн-модалок в `pages/` остались самописными** | ⚠️ **Открыто (2026-11-17).** Мигрированы на `<dialog>` только 8 модалок из `components/**`. В страницах остаются самописные оверлеи (`div fixed inset-0` + `bg-black/50` + ручное закрытие): `pages/Applications.tsx` (3), `pages/PushMessages.tsx`, `pages/DeviceLogs.tsx`, `pages/ConfigurationForm.tsx`, `pages/DeviceDetail.tsx`, `pages/admin/Groups.tsx` (2), `pages/Geofences.tsx`, `components/DevicesTable.tsx` (подтверждение удаления). Риск: `0` обработчиков `Esc`, нет удержания/возврата фокуса, фон не inert — для клавиатуры и скринридера окна «непроговариваемы». У **4** из них есть светлый откат (`Applications.tsx` ×3, `DeviceLogs.tsx`) — при миграции воспроизводить через `closedby="any"` + fallback (см. `.clinerules/06` §6a). Эталон — уже мигрированные 8 |
| 29 | **R8-минификация ВКЛЮЧЕНА и проверена на пилоте** | ✅ **Закрыто 2026-11-18.** `minifyEnabled true` + `shrinkResources true` в `buildTypes.release`; пилот на **RF8N90KMN9J** (SM-A315F, Android 12/API 31, Device Owner) пройден. APK **8.65 → 4.79 MB**, **2 dex → 1**, **21/21** классов-компонентов манифеста сохранили имена, unit-тесты **22/22**. **Пилот нашёл ДВА реальных дефекта конфигурации** (статика их не видит): (1) **Paho MQTT** — `LoggerFactory` грузит логгер через `Class.forName` строкой, у Paho нет consumer-правил ⇒ R8 вырезал `logging.**` ⇒ `ExceptionInInitializerError`; фикс `-keep class org.eclipse.paho.client.mqttv3.logging.** { *; }`; (2) **Retrofit** — R8 full mode вырезал generic-подпись `Call<T>` (в dex 0 вхождений `Call<`) ⇒ `Unable to create call adapter` для всех вызовов, логи/инфо/локации не уходили; фикс — правила R8 full mode из актуального `retrofit2.pro` (в 2.9.0 их нет) + `-keep interface ...ServerService { *; }`. Разбор — `.clinerules/01-android-client.md` §1.4.5. См. `activeContext.md` §0.0.64 |
| 30 | **`PluginApiService` — `exported="true"` без `android:permission`** | ✅ **Закрыто 2026-11-18 (частично — остаток решением владельца).** Найдено при аудите R8. **Сначала исключены «очевидные» решения:** `protectionLevel="signature"` и объявленный permission **не применимы** — на живом парке подписи разные (лаунчер `c8a2e9bc…`, `kz.qurity.shumomer`/`qinfonit` `6792d5a8…`, `kz.qrity.m3` `ec33ae88…`), оба варианта отсекли бы парк и требовали бы переподписания плагинов. **Закрыта реальная уязвимость:** методы `log`/`queryAppPreference`/`setAppPreference`/`commitAppPreferences` действуют «от имени» пакета, приходящего **аргументом**, и сервис его не проверял ⇒ любое приложение могло записать настройки за другое (подмена прокси-URL). Решение: `util/PluginApiAccessPolicy` (чистые функции + **8** тестов) — вызов разрешён, только если `packageId` принадлежит UID вызывающего (`Binder.getCallingUid()` + `getPackagesForUid()`); сервис **остаётся** экспортированным (так задумано SDK), развёрнутые плагины **не требуют обновления** (публичный API `lib` всегда подставляет свой `packageId`). Остаток — №33 |
| 31 | **`proguard-android-optimize.txt` не включён** | ✅ **Закрыто 2026-11-18.** Release переведён на `getDefaultProguardFile('proguard-android-optimize.txt')` — настоящие оптимизации R8 включены. **APK 4.79 → 4.44 MB**, **dex 4426 → 3262 KB (−26 %)**, активного `-dontoptimize` в `configuration.txt` нет (появились `-optimizationpasses 5`/`-allowaccessmodification`; искать надо регуляркой `^\s*-dontoptimize` — в файле есть комментарий с этим словом). Обоснование безопасности: вся рефлексия проекта направлена на framework-классы (`SystemProperties`, `TelephonyManager.getSubscriberId`, `AppOpsManager.setMode`), а `Utils.isMobileDataEnabled` берёт имя класса в рантайме (`cm.getClass().getName()`), а не из строковой константы. Пилот на `RF8N90KMN9J`: **0** `FATAL`/`ExceptionInInitializerError`/`NoSuchMethodError`/`VerifyError`, `Serial number: RF8N90KMN9J` (reflection жив), MQTT `connect success!`, логи/инфо/локации уходят, Device Owner сохранён. Факт работы оптимизатора: `PluginApiAccessPolicy` в `mapping.txt` → `R8$$REMOVED$$CLASS$$1077` (заинлайнен). Разбор — `.clinerules/01-android-client.md` §1.4.5 «е». Откат — `e0a34f8` |
| 32 | **Выкатка APK — решено: `adb install -r`** | ✅ **Закрыто 2026-11-18 (решение владельца).** Парка нет (`techContext.md` §3.0) — обновление ставится на тестовое устройство напрямую: `adb install -r app-master-release.apk` (проверено, `Success`, Device Owner сохранён). Загрузка APK в панель и подъём `versionName`/`versionCode` (5.25/14250 → 5.26/14260) — **нужны только** для проверки автообновления через панель (`InstallUtils.areVersionsEqual`), сейчас не требуются. `mapping.txt` хранить рядом с релизом — для `retrace` стектрейсов |
| 33 | **`PluginApiService.queryConfig()` — закрыт** | ✅ **Закрыто 2026-11-18.** Проверено, что метод **никем не используется**: в dex всех трёх приложений на устройстве (`kz.qurity.shumomer`, `kz.qurity.qinfonit`, `kz.qrity.m3`) **нет** ссылок на `IMdmApi`/`MDMService`/`QurityMDM`/`queryConfig`/`queryAppPreference` — AIDL не вызывается вообще. Решение: `queryConfig()` (без ключа) доступен **только своему процессу** (`PluginApiAccessPolicy.canCallQueryConfig`: `Binder.getCallingUid() == Process.myUid()`, т.е. включая приложения с тем же `sharedUserId`+подписью); внешним потребителям остаётся аутентифицированный `queryPrivilegedConfig(apiKey)`. AIDL-метод **не удалён** — иначе сломалась бы Binder-совместимость собранных AAR. `lib` сделан null-safe (был признанный NPE-риск) + понятное предупреждение «нужен `setApiKey()`». Тесты политики **8 → 10**, всего **32/32**; пилот: 0 FATAL, MQTT/config/логи/локации работают, Device Owner сохранён |
| 34 | **MQTT-стек: vendored-форк Paho 1.2.0 (клиент) против 1.2.5 (backend)** | ⚠️ **Открыто 2026-11-18 (осознанно отложено).** Клиент содержит **собственный форк** `org.eclipse.paho.android.service` (16 файлов) + Maven-зависимость `org.eclipse.paho.client.mqttv3:1.2.0`; backend уже на **1.2.5**. **Бинарной несовместимости нет** — версия библиотеки не влияет на формат сообщений на проводе. Безопасность: в 1.2.0 отсутствует проверка имени хоста при TLS (**исправлено в 1.2.1+**), но клиент использует `tcp://` (без TLS) ⇒ **уязвимость неприменима**. **Триггер обязательного обновления — включение TLS (`ssl://`).** Цена апгрейда: (а) заново закрыть keep-правилом новый `ServiceLoader`-провайдер `META-INF/services/org.eclipse.paho.client.mqttv3.spi.NetworkModuleFactory`; (б) сохранить свои классы форка (`MqttAndroidConnectOptions`, `WorkerPingSender`, `PingDeathDetector` — upstream их не содержит, проверено `jar -tf`); (в) повторить прогон на устройстве (слепой апгрейд MQTT ломает push — так был найден дефект R8 с `LoggerFactory`). Полная замена форка на официальный `org.eclipse.paho.android.service` — отдельная задача. Состав форка, патчи и принципы обновления — `app/src/main/java/org/eclipse/paho/android/service/FORK-NOTES.md`; атрибуция — `NOTICE`. **Лицензии:** форк под EPL-1.0/EDL-1.0 (не Apache-2.0), `.clinerules/01-android-client.md` §1.6 |

---

## 5. Что осталось сделать (roadmap)

### Ближайший горизонт

- [x] **Доработка блокировки устройства** — закрытие LockActivity, причина блокировки per-device,
      исправление маски `setLockTaskFeatures` и блокировка Recents. Выполнено.
- [x] **Стабилизация экрана блокировки** — идемпотентный `showLockScreen()`, `onNewIntent`
      в `LockActivity`, единый `buildLockMessage()`, `setDeviceOwnerLockScreenInfo`,
      устранение петли `showContent()`. Выполнено 2026-11-10.
- [x] **Закрытие экрана блокировки без ручного Home** — ресивер на весь жизненный цикл
      (`onCreate`/`onDestroy`), `stopLockTask()` перед закрытием + явный HOME.
      Выполнено 2026-11-10 (варианты B + C; A — в резерве).
- [x] **Поле «Основное приложение (киоск)» в панели** (`mainApp`) — тип, форма, валидация
      (frontend + backend bean-validation + `sanitizeMainApp`), обработчик ошибок валидации,
      раздел в `03-api-contracts.md`. Выполнено 2026-11-10.
- [ ] **Проверить на реальном устройстве:** запуск киоска после указания `mainApp`
      (в т.ч. `kz.qurity.mdm.launcher`), недоступность клавиши «Недавние» в киоске.
- [ ] **Выдавать `WRITE_SECURE_SETTINGS` при развёртывании** (2026-11-17, §0.0.60):
      `adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS`
      — один раз на устройство; требуется для программного включения accessibility-сервиса
      (без него не работает «снимок экрана»). Проверено: разрешение **переживает** обновление
      APK и выдаётся на production user-build. Сервис после этого включается сам.
- [x] **Применить миграцию V21** — применяется автоматически Flyway при старте backend;
      прод-контур пересобран и healthy, `device_lock_message` в схеме (см. §0.0.21).
- [ ] Подтвердить сквозной поток логов на dev-контуре (правило + реальное устройство).
- [x] **Исправить `FILE_BASE_URL`** — ✅ **Устранено 2026-11-12**: в `application.yml` дефолт
      `qmdm.files.base-url = ${FILE_BASE_URL:${SERVER_URL}/files}` (было `http://localhost:8080/files`).
      ⚠️ **Остаток:** в `FileUploadController` сохранён inline-дефолт `http://localhost:8080/files`
      (`@Value("${qmdm.files.base-url:http://localhost:8080/files}")`) — фактически не применяется
      (yml задаёт значение), но вводит в заблуждение; вычистить при следующем касании файла.
- [ ] Настроить правило логирования для dev-конфигурации через панель и подтвердить сквозной
      поток логов до `device_log`.
- [x] ~~**Решение по Node 22 для Modern Web Guidance**~~ ✅ **Решено 2026-11-17** (§0.0.61-бис):
      Node 22.23.5 установлен **системно** (`winget install --id OpenJS.NodeJS.22`).
      Проверено: CLI работает без портативного PATH; совместимость со стеком подтверждена
      (Vite 7 `^20.19.0 || >=22.12.0`, Docker `node:20-alpine`, CI `node-version: '20'`).
- [x] ~~**Мёртвый CSS**~~ ✅ **Устранён 2026-11-17** (§0.0.61-бис): удалены `styles/globals.css`,
      `styles/theme.css`, `App.css` (никем не импортировались); `animate-pulse-slow` перенесён
      в `index.css` — **анимация на экране входа заработала** (была сломана).
- [x] **Модернизация фронтенда по находкам `legacy-scan`** — **выполнено 2026-11-17**
      (§0.0.61-бис): **P0** IME-safe Enter (`utils/keyboard.ts`, `nativeEvent.isComposing`),
      **P1** все 8 модалок на нативный `<dialog>` + `showModal()` (`hooks/useModalDialog.ts`,
      CSS `dialog.modal-dialog`/`::backdrop`/`overscroll-behavior: contain`), **P2** стандартный
      `scrollbar-color` + WebKit-fallback под `@supports not`, **P5** дубль `import './index.css'`
      из `App.tsx`. `tsc` 0, `eslint` 0, build OK; `legacy-scan` **10 → 2** (осталось: `icons`
      — фильтр логотипа, и `js` — `toSorted()` в `utils/track.ts`, сознательно не правится:
      `lib: ES2022` согласован с `build.target` chrome107/firefox104).
      **ожидает решения владельца**:
      - **P0** `ime-safe-enter-submit` — `AlertSettingsForm.tsx:226`, `DeviceLogs.tsx:228`:
        нет проверки `event.isComposing` → ломается IME-ввод; **риск низкий, можно делать сразу**;
      - **P1** модалки → нативный `<dialog>`: **0** `role="dialog"`/`aria-modal` и **0** `Escape`
        при 8 модалках + 21 самописном оверлее — недоступность для клавиатуры/скринридера;
      - **P2** `::-webkit-scrollbar` → `scrollbar-color`/`scrollbar-width` (legacy оставить
        fallback'ом: Baseline только с 2025-12-12);
      - **P3** `.login-logo`: фильтр-цепочка → CSS mask / inline SVG `currentColor`;
      - **P4** `utils/track.ts:50` → `toSorted()` — **проверено, риск недооценён**:
        `lib: ES2023` на артефакт **не влияет** (эксперимент: бандл байт-в-байт тот же),
        но `build.target` Vite (`chrome107/firefox104/safari16`) **старше** Baseline
        `toSorted()` (Chrome 110 / FF 115 / Safari 16.4), а полифиллов нет →
        **рекомендация: оставить `[...points].sort()`** (одна точка, профит косметический).

- [x] Решить вопрос №1 (семантика «Все приложения») — **выбран вариант (б)**: SQL клиента исправлен на `(packageId IS NULL OR packageId = '' OR packageId = ?)`; правило с пустым packageId теперь означает «все приложения». Проверено unit-тестом SQL (5/5). Выполнено 2026-11-12
- [x] **Верифицировать `DetailedInfoWorker`** — подтверждено на живом устройстве:
      `DetailedInfo: data uploaded to server` (см. §0.0.31).
- [x] **Геолокация (`device_locations`) — реализовано на сервере.** Требование закрыто **2026-11-14**: миграция **V22** (таблица `device_locations`), `DeviceLocation` + `DeviceLocationRepository` + `LocationService` (валидация координат/времени, лимит пачки 500, 403 для неизвестного устройства), `HmdmPublicApiController.sendLocations` сохраняет данные, `GET /api/devices/{deviceId}/locations` (+`/latest`), `LocationRetentionJob`, вкладка «Геолокация» в `DeviceDetail`. **2026-11-16** добавлен трек (**D16** `GET .../locations/track` + карта Leaflet) и рантайм-настройка источника тайлов (`/settings`, V24). См. `activeContext.md` §0.0.37, §0.0.47–0.0.48.
- [ ] Проверить доставку команд (reboot / lock) через MQTT + polling на реальном устройстве.
- [x] Заполнить `.clinerules/03-api-contracts.md` фактическими контрактами. **Выполнено 2026-11-13** (см. `activeContext.md` §0.0.30).
- [x] Покрыть ключевые сервисы тестами (JUnit 5 + Mockito) — **161 тест, 0 failures** (см. `techContext.md` §тесты: 41 из Sprint 2/3 + 15 мапперных + SSE-слой + аудит/отчёты/геолокация/настройки + compliance/ретеншен/Contract Guard). См. §0.0.33, §0.0.49, §0.0.51.
- [x] **Удалить файлы-«черновики»** — 29 шт. + `.clinerules.legacy.bak`. Выполнено 2026-11-11 (см. `activeContext.md` §0.0.4–0.0.5).
- [x] **Добавить `.gitignore`** (корень + `frontend/`) — секреты, сборка, черновики, логи. Выполнено 2026-11-11 (см. `activeContext.md` §0.0.5).
- [x] **Direct Boot (Уровень 3)** — DE-хранилище для настроек/БД, `LOCKED_BOOT_COMPLETED` → `USER_UNLOCKED`, MQTT/StatusControl в DE, WorkManager on-demand. Выполнено 2026-11-11 (см. `activeContext.md` §0.0.6).
- [x] **Краш лаунчера после ввода PIN** — NPE в `LocationSender` (оба сервера упали → `response == null` → `isSuccessful()`); guard'ы в `DetailedInfoWorker`; стектрейс падений логируется в remote-log; ложный MQTT ping-death устранён. Выполнено 2026-11-11 (см. `activeContext.md` §0.0.11).
- [x] **Краш лаунчера при SIM-событиях** — NPE в `SimChangedReceiver` (`getIccid(context,1)` = `null` на двухслотовом устройстве с одной активной подпиской); + null-safe ресиверы в `MainActivity`. Проверено на живом устройстве (SM-A315F). Выполнено 2026-11-11 (см. `activeContext.md` §0.0.12).
- [x] **«Сброс пин-кода» и «Сброс до заводских» в «Быстрых действиях»** — новые команды `RESET_PASSWORD` / `WIPE_DEVICE` (адресный `wipeData` вместо нерабочего `MASTER_CLEAR`), оба работают в Direct Boot; подтверждение в панели (для wipe — ввод слова `СБРОС`), опасные команды ограничены `ROLE_ADMIN` + аудит-лог. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.13).
- [x] **КРИТИЧНО: сброс PIN не работал** — `setResetPasswordToken()` уничтожал уже активированный токен при каждом старте `MainActivity`; `initPasswordReset()` сделан идемпотентным. Проверено на живом устройстве (новый `spblob` после ввода PIN, токен пережил reboot). Выполнено 2026-11-12 (см. `activeContext.md` §0.0.14).
- [ ] **Сквозная проверка новых команд через панель** — требуется `docker compose up -d --build backend frontend` (Docker был выключен), затем отправить `RESET_PASSWORD` на тестовое устройство
- [x] **Проверить активацию reset-token** — подтверждено: после ввода текущего пароля токен активируется и сохраняется в DE (`spblob` с меткой времени ввода), переживает перезагрузку. Выполнено 2026-11-12
- [x] **Sprint 1 техдолга (безопасность транспорта)** — HMAC-SHA256, подпись реально валидируется (проверено на живом устройстве), секреты вне репозитория, Mosquitto закрыт, CORS сужен, `FILE_BASE_URL` исправлен. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.15).
- [x] **Выкатить backend с HMAC-SHA256 на прод** `hmdm.qrity.kz` → включить `QMDM_SEND_SIGNATURE=true` → включить `QMDM_REQUIRE_SIGNATURE=true`. ✅ **Завершено 2026-11-13** — все три шага выполнены и проверены (см. подпункты ниже).
  - [x] **Backend (HMAC-SHA256 + MapStruct + config-фиксы) выкачен на прод 2026-11-13** — `hmdm.qrity.kz` (192.168.2.100) пересобран и healthy. Режим `require-signature=false` (наблюдение). См. `activeContext.md` §0.0.21.
  - [x] **Включить `QMDM_SEND_SIGNATURE=true` на клиенте** ✅ **Выполнено 2026-11-13.** Собран APK, установлен на тестовое устройство (`SM-A315F`, `test3`, Device Owner сохранён, подпись APK совпала). Проверка выявила **расхождение секретов** (клиент 43 симв. ≠ сервер 11 симв. inline), выровнено (Вариант A): серверный `shared-secret` прод-`application.yml` заменён на клиентский, backend пересобран/перезапущен. **Результат: реальные запросы устройства валидируются** (`Signature validated successfully for .../test3`; `Invalid signature` — 0). См. `activeContext.md` §0.0.22.
  - [x] **Включить `QMDM_REQUIRE_SIGNATURE=true`** ✅ **Выполнено 2026-11-13.** В прод-`application.yml` добавлено `require-signature: true` (после `shared-secret`), backend пересобран и перезапущен. **Проверено:** неподписанный запрос → **401** (`Rejected unsigned request`); подписанный → **200**; реальное устройство `test3` — `Signature validated successfully` (rejected: 0). Строгий режим активен. См. `activeContext.md` §0.0.23.
- [x] **Sprint 2 техдолга (тесты + CI)** — 30 тестов backend, `.github/workflows/ci.yml` (backend/frontend/android), починены `npm run lint` и сборка release без keystore. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.16).
  - [x] **Sprint 2: CI-доводка + расширение тестов (2026-11-13)** — тестов **30 → 41** (добавлены: маппинг `UPDATE_APP`/`GET_DEVICE_INFO`/киоск/`CLEAR_APP_DATA`, экранирование `pkg`, `null`-тип; границы 255/дефис/одиночный сегмент в `sanitizeMainApp`; контракт `null`≡`""` тела и пробельное тело в `HmacSignatureValidator`). CI: добавлены `bootJar` (backend), **`:lib:assembleRelease`** (AAR не собиралась вообще — `:app` от неё не зависит), информационный полный `lintMasterRelease` + артефакт. См. `activeContext.md` §0.0.32.
- [x] **Разобрать 89 замечаний ESLint** и включить `lint` блокирующим в CI (техдолг № 16) — закрыто в Sprint 4 (см. строки ниже).
- [x] **Sprint 3 техдолга** — `try/catch` во всех ресиверах (`Boot`/`UserUnlocked`/`Shutdown`/`Admin`), утилита `ResponseUtils` (null-safe разбор ответов) в 8 классах, правило «Все приложения» в логах. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.17).
  - [x] **Sprint 3: остатки по ресиверам / `safeBody()` (2026-11-13)** — дочищены **все** оставшиеся точки: (№2.2) `try/catch(Throwable)` + null-`intent` добавлены в 8 ранее незащищённых `onReceive` (`StatusControlService`, `LockActivity`, `ConfigUpdater.appInstallReceiver`, `MainActivity.stateChangeReceiver`/`unlockReceiver`, `PushNotificationMqttWrapper.debugReceiver`, **lib** `QurityMDM.configUpdateReceiver`) — всего **12/12** `onReceive` защищены; (№2.1) `ResponseUtils.body()`/`isOkBody()` применены в `MigrationHelper`, `GetRemoteLogConfigTask`, `DetailedInfoWorker` (×2) и secure-ветках `GetServerConfigTask` (устранены double-`body()` и незащищённый `body().string()`). См. `activeContext.md` §0.0.31.
- [x] **Sprint 4 техдолга (фронтенд)** — разобраны все 89 замечаний ESLint (→ **0**): `no-explicit-any` 55, `set-state-in-effect` 13, `no-unused-vars` 11, `static-components` 5, `rules-of-hooks`/`purity`/`only-export-components` по 1. Утилита `utils/apiError.ts`, guard-в-рендере вместо эффектов, вынос `useAuth` в `contexts/auth.ts`. `tsc` чист, `vite build` зелёный. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.18).
- [x] **Индексы SQLite (техдолг № 4.1)** — `DatabaseHelper` v6, индексы по `ts` для `logs`/`locations`/`info_history` (`onCreate` + `onUpgrade`). Выполнено 2026-11-12.
- [x] **Включить `lint` блокирующим в CI** — убран `continue-on-error` в `.github/workflows/ci.yml`. Выполнено 2026-11-12 (после разбора всех замечаний).
- [x] **MapStruct для DTO (backend)** — 6 мапперов в `com.qmdm.mapper/` (`DeviceMapper`, `GroupMapper`, `CommandMapper`, `PushHistoryMapper`, `ApplicationMapper`, `ApplicationVersionMapper`), `componentModel="default"` + статический `INSTANCE`. Ручные `fromEntity`/`from`/`toResponse` делегируют в мапперы (call-sites и тесты не менялись). `lombok-mapstruct-binding` уже в annotationProcessor. 30 тестов зелёные, `bootJar` собран. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.19).
- [x] **MapStruct (продолжение)** — `ConfigurationService.toResponse` и `DeviceService` переведены на мапперы (11 новых в `com.qmdm.mapper/`): `ConfigurationMapper` (переименования `usedefaultdesign`/`blockstatusbar`), `ConfigurationApplicationMapper` (3 источника + вычисляемые `action`/`applicationVersionId`), `ConfigurationApplicationSettingMapper`, `ConfigurationFileMapper`, `ConfigurationActionMapper`, `LoggingRuleMapper`, `ServerConfigMapper` (плоские поля конфигурации → hmdm `ServerConfig`, нормализация Boolean), `ApplicationSettingMapper`, `RemoteFileMapper`, `ActionMapper`, `CommandRequestMapper` (`type→String` null-safe, `expiresAt→epoch seconds`) + утилита `MapperSupport`. Все — `unmappedTargetPolicy = ERROR`. Ручной `@Mapping`/ручной код в сервисах **устранён** (0 остатков). Тестов **41 → 56** (`ConfigurationMappersTest` 6, `DeviceMappersTest` 9). Выполнено 2026-11-13 (см. `activeContext.md` §0.0.33).
- [x] **Аудит stateful-API (№ 2.3)** — новый `memory-bank/stateful-api-audit.md`: 20 вызовов классифицированы (🔒 защищено / ✅ идемпотентно / ⚠️ замечание), 3 закрытых инцидента, 2 открытых замечания (accessibility-список, ориентация). Выполнено 2026-11-12.
- [x] **Room — обоснование отказа** — новый `memory-bank/adr-001-no-room.md` (ADR: 6 аргументов, условия пересмотра). Выполнено 2026-11-12.
- [x] **Фикс RabbitMQ-env в compose (Sprint 6)** — backend был `unhealthy` (503) из-за `ACCESS_REFUSED`: сервису `backend` не пробрасывались `RABBITMQ_*`. Добавлены согласованные с сервисом `rabbitmq`. Локально стек снова healthy. Выполнено 2026-11-13 (см. `activeContext.md` §0.0.20). **Критично для прод-выката.**
- [x] **Sprint 6: AsyncTask → WorkManager** — ✅ **Завершено 2026-11-13.** Мигрированы 6 классов + 13 анонимных вызовов (Партии 1–5). `AsyncTask` в коде — **0** (остался только в Javadoc). Проверено на живом устройстве `RF8N90KMN9J`, включая Direct Boot (locked-режим).
  - [x] **Партия 1 (2026-11-13)** — `SendDeviceInfoTask` → `worker/SendDeviceInfoWorker` (разовый `scheduleOnce` + периодический `schedulePeriodic`), удалён дублирующий вложенный `MainActivity.SendDeviceInfoWorker`. `compileMasterRelease` + `assembleMasterRelease` ✅ (lint 0 errors), APK 9.06 МБ. **Проверено на живом устройстве `RF8N90KMN9J`: `device info sent successfully (HTTP 200)`, Worker результат `SUCCESS`, лог загрузки классов чист.** См. `activeContext.md` §0.0.24.
  - [x] **Партия 2 (2026-11-13)** — `pro/LocationSender` (`AsyncTask.execute(Lambda)`) → `worker/LocationSenderWorker` (пачки по 10, `ExistingWorkPolicy.KEEP`, primary→secondary, `sendPendingLocations()` для `DetailedInfoWorker`); удалён synthetic `LocationSenderExternal`; вызывающий код `pro/worker/DetailedInfoWorker` переведён на новый вход. `assembleMasterRelease` ✅ (lint 0 errors). **Проверено на живом устройстве: `LocationSender: 3 items sent`, очередь `locations` → 0.** См. `activeContext.md` §0.0.25.
  - [x] **Партия 3 (2026-11-13)** — `task/GetServerConfigTask`, `task/GetRemoteLogConfigTask`, `task/ConfirmRebootTask` (`extends AsyncTask`) → `extends util/BackgroundRunner` (single-thread executor + main-thread `onPostExecute`; поведение/порядок сохранены, call-sites не менялись). `assembleMasterRelease` ✅ (lint 0 errors). **Проверено на живом устройстве: сквозной успешный путь доставки конфигурации (`Configuration updated` → `Device owner: true` → `Update flow completed`), без `FATAL`/`CalledFromWrongThread`.** См. `activeContext.md` §0.0.26.
  - [x] **Партия 4 (Direct Boot) (2026-11-13)** — `task/ConfirmDeviceResetTask`, `task/ConfirmPasswordResetTask` → `extends util/BackgroundRunner`; 8× `AsyncTask.execute(...)` в `worker/PushNotificationProcessor` → `BackgroundRunner.run(...)` (добавлен статический `run(Runnable)`). `assembleMasterRelease` ✅ (lint 0 errors). **`AsyncTask` в коде — 0** (остался только в Javadoc). ✅ **Direct Boot (locked) проверен на устройстве** (с согласия владельца): при `RUNNING_LOCKED` отработали `BackgroundRunner.run()` + `doInBackground()` + `onPostExecute()`, 0 крашей; после разблокировки — полный цикл. См. `activeContext.md` §0.0.28.
  - [x] **Партия 5 (2026-11-13)** — 13 анонимных `new AsyncTask` → `new BackgroundRunner`: `ConfigUpdater` ×6, `MainActivity` ×5, `MigrationHelper` ×1, `InitialSetupActivity` ×1 (импорты обновлены; call-sites не менялись). `assembleMasterRelease` ✅ (lint 0 errors); кодировка UTF-8/CRLF сохранена. **Проверено на живом устройстве: пайплайн `Configuration updated` → `setActions()` → `Update flow completed` → `device info sent (HTTP 200)`, `onPostExecute` идёт через `Handler.handleCallback` (UI-поток), без крашей.** См. `activeContext.md` §0.0.27.
- [x] **SQLite-слой: декларативная схема + типизированные привязки (техдолг № 10–11)** — 2026-11-13: `CREATE TABLE IF NOT EXISTS`, единый `applySchema` из `onCreate`/`onUpgrade`, идемпотентный `ensureColumn` (PRAGMA), `DATABASE_VERSION` 6→7, `String[]`→`Object[]` во всех `execSQL`, починен `LogTable.deleteOldItems`. Валидация: `sqlite3` 13/13 PASS + живое устройство `RF8N90KMN9J` (v6→v7 без ошибок). См. `activeContext.md` §0.0.29.
- [ ] **Проверить Direct Boot на реальном устройстве: полная матрица** — прогон из `activeContext.md` §0.0.6a.
      ✅ **Частично проверено:** Samsung `SM-A315F`/`RF8N90KMN9J` (API 30, locked→unlocked, MQTT + `BackgroundRunner` + push-канал) — работает (§0.0.28).
      ❌ **Осталось:** API 24 (нижняя граница), API 33+ (новые ограничения FBE), иные OEM-прошивки.
- [x] **Заполнить `.clinerules/03-api-contracts.md`** фактическими контрактами — **выполнено 2026-11-13**: реестр приведён к коду backend (REST `/rest/**` + `/api/**`, DTO, authorization, MQTT-топики, форматы ошибок). См. `activeContext.md` §0.0.30.
- [x] **Встроить `npm run typecheck` в CI/сборку** — **выполнено 2026-11-13**: шаг `Type check` в job `frontend` был добавлен ранее и остаётся блокирующим; в рамках доводки он расширен до **`npm run typecheck:all`** — проверяются **оба** TS-проекта: `tsconfig.app.json` (`src/**`) **и** `tsconfig.node.json` (`vite.config.ts`), который `vite build` только транспилирует и НЕ проверяет типами (это была реальная дырка: ошибка типа в `vite.config.ts` проходила CI). См. `activeContext.md` §0.0.34.

### Вне области (решением владельца)

- **Скрытие системного лаунчера** (`setApplicationHidden` для `com.sec.android.app.launcher`
  на Samsung A31) — **не реализуем**. Обоснование: при отключённом `LauncherAlias` устройство
  остаётся без HOME-провайдера; скрытие снимается автоматически при потере device owner;
  OEM-прошивки могут держать в этом пакете часть системного UI. Изоляцию обеспечиваем
  lock-task + `addPersistentPreferredActivity` + user restrictions.

### Средний горизонт

- [x] **Вынести секреты из кода** — ✅ **Выполнено 2026-11-12/13.** `REQUEST_SIGNATURE`/`LIBRARY_API_KEY`
      → `local.properties` (в `.gitignore`); `qmdm.security.shared-secret` → env `QMDM_SHARED_SECRET`;
      Mosquitto `passwd`/`acl` не коммитятся. ⚠️ **Остаточный риск:** в Android секреты попадают в APK
      через `buildConfigField` (извлекаемы) — полноценно закрывается только серверной валидацией
      владения устройством; в клиенте — отдельная задача (Keystore не применим к compile-time константе).
- [x] **Перейти на HMAC-SHA256 + обязательная проверка подписи** — ✅ **Выполнено 2026-11-12/13:**
      `HmacSHA256` + constant-time сравнение; прод в строгом режиме (`QMDM_REQUIRE_SIGNATURE=true`,
      неподписанный → 401). Проверено на живом устройстве (см. §0.0.22–0.0.23).
- [x] **Закрыть Mosquitto + ограничить CORS** — ✅ **Выполнено 2026-11-12:** `allow_anonymous false`,
      `password_file`, `acl_file`; CORS — явный список заголовков (без `*` при `allowCredentials(true)`),
      origins из конфигурации.
- [x] **Мигрировать `AsyncTask` → WorkManager** — ✅ **Выполнено 2026-11-13** (см. Sprint 6, §0.0.24–0.0.28).
- [ ] **Ввести версионирование клиентского API** (CI-проверки сборки ✅ уже есть: backend/frontend/android).
      ❌ Не сделано: все пути без `/v1` (`/api/devices`, `/api/configurations`, `/rest/**`).
      Требует продуманного плана (Android-клиенты на устройствах не обновляются одновременно с сервером —
      см. `.clinerules/03-api-contracts.md` §1.2). Вынесено отдельной задачей, а не «на бегу».
- [x] **Android Lint: закрыт (гибрид)** — **выполнено 2026-11-13**: безопасные замечания
      исправлены в коде (**92 → 31 errors**), остаток — в `app/lint-baseline.xml`, полный
      `:app:lintMasterRelease` стал **блокирующим в CI**. Техдолг №18 закрыт, см. §0.0.36.
- [ ] **i18n клиента: 24 строки без переводов** — `MissingTranslation` для 11 локалей
      (`values-cs/ar/de/es/fr/ja/pl/pt/zh-*`): новые строки (`lock_message`, `lock_unlock`,
      `device_supervised_by_title`, `recent_apps`, `force_stop*`, `enable_overlay*` и др.)
      есть только в `values/` и `values-ru`. Вынесено из baseline в отдельную задачу
      (осознанно: перевод требует носителя языка, не механической правки).

### Дальний горизонт

- [x] **Живое обновление панели (SSE) — Sprint 7** — ✅ **Реализовано и протестировано 2026-11-15**:
      событийный слой `com.qmdm.event`, `GET /api/events/stream` + одноразовые тикеты,
      fan-out с фильтрацией по authority, nginx `proxy_buffering off`, фронт `useServerEvents`
      + индикатор «Live»; polling с 10–15 с снижен до страховочных 5 мин (не в фоне).
      Валидация: 79 backend-тестов ✅ (29 новых), `tsc` ✅, lint ✅, `vite build` ✅, `bootJar` ✅.
      **Сквозной тест на локальном Docker-стеке (11 проверок)** ✅: тикет одноразовый, поток
      через nginx (`ready`/`domain-event`/`:hb`), события `device.updated`/`command.status`/`audit.created`,
      фильтрация по authority (VIEWER не видит `audit.created`). Попутно исправлен дефект:
      `PATCH /api/devices/{id}/configuration|group|bulk/group` не публиковали `device.updated`.
      См. ADR `adr-002-live-updates-sse.md`, `activeContext.md` §0.0.40.
- [x] **Выкатить SSE на прод** (`hmdm.qrity.kz`) — ✅ **Выполнено 2026-11-15**. Дрейф-сверка
      (LF-манифест 273 лок. / 258 прод; `prod-only` строк в перезаписываемых файлах = 0 → прод был
      ровно на нашем baseline), бэкап 18 файлов + откатные теги `predeploy_20261115_071430`,
      34 файла (LF-нормализация), точечная вставка `qmdm.events.*` в yml (`YAML_OK`) и
      `location = /api/events/stream` (`proxy_buffering off`) в nginx (`nginx -t` → success),
      `buildx bake` → `docker compose up -d --no-deps backend frontend` (backend healthy за ~40 с).
      **Проверки на проде:** панель держит подписки (`SSE subscribed: user=admin`), реальное устройство
      `test3` → `SSE fan-out: type=location.created delivered=1`; HMAC-строгий режим не нарушен;
      `/api/events/*` без JWT → 403; helpdesk/`qurity.kz` не перезапускались. Откат — `techContext.md` §3.1a.
      См. `activeContext.md` §0.0.42.
- [x] **Удалён публичный `POST /api/auth/register`** — ✅ **Выполнено 2026-11-15** (решение владельца:
      «опасно и не нужно»). Эндпоинт был публичным (`permitAll()`) → любой из интернета мог создать
      учётную запись в MDM-панели (`04-security-mdm.md` §6.2); к тому же не работал (`ROLE_USER` нет
      в БД) и не использовался (UI регистрации нет). Удалены: метод контроллера, метод сервиса,
      DTO `RegisterRequest`, тест, правило доступа, настройка. Тесты: 79/79 ✅. На проде →
      `404 Not Found`; `login`/`/rest/**` (HMAC) не затронуты. См. `activeContext.md` §0.0.43.
- [x] **Прод-конфиг централизован в `.env`** (+`${ENV}` в compose/yml) — ✅ **Выполнено 2026-11-15**
      без изменения эффективных значений (сверка SHA до/после — `ALL_OK`). Попутно устранён риск:
      прежний `.env` содержал устаревшие `DB_PASSWORD` и `QMDM_REQUIRE_SIGNATURE`. См. §0.0.43.
- [x] **Управление пользователями панели** — ✅ **Реализовано и выкачено на прод 2026-11-15**.
      Административный контур `/api/admin/users` (только ADMIN: правило `/api/admin/**`
      + `@PreAuthorize`): список/поиск, создание, изменение (email/ФИО/роли/enabled),
      сброс пароля, удаление. DTO `dto/user/*` (поля пароля нет), `UserService` с инвариантами:
      запрет навредить себе и оставить систему без администратора, роли только из справочника
      `roles`, пароли только BCrypt и без логирования. Аудит `USER`/`PASSWORD_RESET`;
      `Role.permissions` закрыт `@JsonIgnore`. UI: страница `/admin/users`
      (+ `UsersTable`, `UserFormModal`, `PasswordResetModal`, `ConfirmDeleteUserModal`),
      пункт меню виден только ADMIN. Валидация: **99 backend-тестов**, `tsc`, `eslint`,
      `vite build` — всё зелёное. Прод-проверки (read-only) пройдены: классы в jar, `200`
      со списком, `404` на несуществующий id, `403` без JWT, `password` отсутствует в ответе
      и аудите. См. `activeContext.md` §0.0.45 (реализация), §0.0.46 (выкатка).
- [x] **Коды ответов API: `ResponseStatusException` сохраняет свой статус** — ✅ **Исправлено
      и выкачено 2026-11-15** (найдено при прод-проверке предыдущего пункта). Системный дефект:
      `GlobalExceptionHandler` имел единственный `@ExceptionHandler(RuntimeException.class)`
      с жёстким `400`, а `ResponseStatusException` — его наследник, поэтому **весь** `/api/**`
      отдавал `400` вместо заявленных `404`/`409`/`403`. Добавлен отдельный обработчик
      (`@ExceptionHandler(ResponseStatusException.class)` → `ex.getStatusCode()`); локальный
      обработчик контура устройств сохранил приоритет. Регрессия закрыта
      `GlobalExceptionHandlerTest` (5 шт.). См. `activeContext.md` §0.0.46,
      `.clinerules/03-api-contracts.md` §2.2a.

- [ ] **Шаг 2 SSE (при необходимости):** двусторонний интерактив (remote support/консоль) —
      WebSocket/STOMP (`spring-boot-starter-websocket`), задел в `EventStreamService` уже есть
      (транспорт изолирован в одной точке).
- [ ] **Fan-out для нескольких инстансов backend** — сейчас один контейнер, `ApplicationEventPublisher`
      + память процесса достаточно. При масштабировании — Redis Pub/Sub (`RedisTemplate` уже доступен)
      или RabbitMQ `device.events` в одной точке `EventStreamService`.
- [x] **Аудит-лог действий администратора** — ✅ **Выполнено 2026-11-14** (техдолг №20):
      таблица `audit_log` (V23), `AuditService` (REQUIRES_NEW, IP, JSONB-детали без секретов),
      `GET /api/audit` (ADMIN) + страница `/admin/audit`; покрыты CRUD устройств/конфигураций/групп/
      приложений, команды, bulk/import, push `/send`, подтверждения reset/reboot/password с устройства.
- [ ] Ретеншен и ротация логов/телеметрии на сервере — ⚠️ в основном закрыто:
      `DetailedInfoRetentionJob` (@Scheduled 03:30) для detailed info + `LocationRetentionJob`
      (@Scheduled 04:00) для геолокации + ручной purge по API (`/api/device-logs/purge`).
      **Автоматическая ротация `device_log` — реализована 2026-11-16 (B4):**
      `DeviceLogRetentionJob` (@Scheduled 04:30) удаляет записи старше `configurations.log_retention_days`
      (миграция **V25**, дефолт 30 дней; индекс `idx_dlog_received_at`), пишет аудит
      `DELETE`/`DEVICE_LOG` (scope `retention`) только при фактическом удалении. **Ещё не выкачено на прод.**
- [ ] Метрики/алерты по парку устройств — Prometheus-эндпоинт экспонируется
      (`management.endpoints.web.exposure.include: health,info,metrics,prometheus`), но дашбордов и алертов нет.
      **Версия сборки доступна:** `GET /actuator/info` (build-info, B5′.4) — требует аутентификации, nginx не проксирует.
- [x] **B1.1 — compliance-политики (Спринт B):** миграция **V26**, `ComplianceEvaluator`
      (7 кодов нарушений), `ComplianceService`, `ComplianceEvaluationJob` (ежечасно),
      оценка при приёме detailed info / enrollment / смене конфигурации, фильтр `?compliance=`
      в списке устройств, отчёт `GET /api/reports/compliance`, UI (колонка «Соответствие»,
      фильтр, чип, карточка в форме конфигурации). Выполнено 2026-11-16. **Не выкачено на прод.**
- [x] **Contract Guard (B5′):** снимок формы API `backend/api/api-surface.txt` (82 маршрута)
      + `ApiSurfaceSnapshotTest` в CI; правило эволюции контракта (`.clinerules/03-api-contracts.md` §7),
      ADR-003 (полное `/api/v1/**` отклонено), удалены мёртвые `permitAll()`. Выполнено 2026-11-16.
- [x] **B2 — геозоны и оповещения (Спринт B):** миграция **V27** (`geofences`,
      `geofence_device_state`, `alerts` + 5 ключей `app_settings`), `GeofenceEvaluator`
      (хаверсин + ray casting), `GeofenceService`, `AlertService`, `AlertSettingsService`,
      `AlertChannelService` (webhook + e-mail), `GeofenceMonitorService`, контроллеры
      `/api/geofences` и `/api/alerts` + `/api/settings/alerts`, джобы `GeofenceMonitorJob`
      (15 мин) и `AlertRetentionJob` (05:00), SSE-событие `alert.created`, UI (`/geofences`
      с картой-редактором, `/alerts` с фильтрами и подтверждением, форма настроек в `/settings`,
      бейдж неподтверждённых). 33 новых теста. Выполнено 2026-11-16. **Не выкачено на прод**
      (для внешних каналов нужны env `QMDM_ALERT_WEBHOOK_URL`, `QMDM_ALERT_SMTP_*`).
- [x] **B2.5 — геозоны на карте трека устройства:** `utils/geofence.ts` (отбор зон
      по серверной логике `findApplicable`), слой геозон на Leaflet-**панели** ниже трека,
      переключатель видимости и легенда в `DeviceTrackPanel`, deep-link
      `/alerts?geofenceId=...` из таблицы геозон. Выполнено 2026-11-16. **Не выкачено на прод.**
- [x] **B3.1 — артефакты удалённой поддержки (серверная часть):** миграция V28, хранилище
      `ArtifactStorage`/`LocalArtifactStorage` (каталог `/app/artifacts`, volume `artifacts_data` —
      **не** в публичном `uploads`), одноразовые токены (`SecureRandom`, в БД SHA-256,
      constant-time), R13–R16 (declare/upload/list/status), AR1–AR4/S5–S6, `ArtifactRetentionJob`
      (05:30), SSE `artifact.created`, аудит `ARTIFACT`. Выполнено 2026-11-16. **Не выкачено на прод
      — но выкатка безопасна без нового APK.**
- [x] **B3.2 — команды удалённой поддержки:** `CommandType.REQUEST_SCREENSHOT|LIST_FILES|PULL_FILE`
      + push-маппинг (`requestScreenshot`/`listFiles`/`pullFile`, payload `{artifactId, path?}`),
      `RemoteSupportService` — guard'ы `apiLevel ≥ 30` (**409**), `disableScreenshots=true` (**403**),
      роль VIEWER исключена для снимка экрана (**403**), белый список каталогов + запрет `..`
      (**400**), запись артефакта `PENDING` с `createdBy`, аудит `REMOTE_SUPPORT`/`ARTIFACT`.
      Выполнено 2026-11-16. **Выкатывается без нового APK.**
- [x] **B3.4 — панель:** панель «Удалённая поддержка» в карточке устройства
      (`components/artifacts/RemoteSupportPanel.tsx` + `RemoteSupportParts.tsx` + `ArtifactRow.tsx`
      + `FileListingView.tsx` + `artifactLabels.ts`): кнопка снимка (блокируется при `apiLevel < 30`
      и для VIEWER, причина — в `title`), форма запроса каталога (подсказка по белому списку),
      файловый браузер (навигация вверх/в подкаталог, выгрузка файла, отметка «обрезано лимитом»),
      список артефактов (скачивание blob-ом, удаление с инлайн-подтверждением, короткий SHA-256).
      `api/artifacts.ts` — `useDownloadArtifact`; `api/events.ts` — тип `artifact.created` +
      инвалидация `['artifacts']`/`['file-listings']`/`['audit']`; `pages/DeviceDetail.tsx` —
      подключение панели + права (`canWrite` = не VIEWER) + подписи новых команд;
      `pages/Settings.tsx` + `components/settings/ArtifactSettingsForm.tsx` — ретеншен и лимит.
      Выполнено 2026-11-16. Валидация: `typecheck:all` / `lint` / `build` — чисто.
- [x] **B3.3 — Android-клиент:** `FileAccessPolicy` (белый список каталогов + запрет `..` и
      управляющих символов), `ScreenshotCapture` (`takeScreenshot(displayId, Executor, cb)`,
      API ≥ 30, `CountDownLatch` + таймаут), `ArtifactUploadWorker` (declare → upload → status
      через WorkManager, primary → secondary, `Result.retry()`), `ServerService` (+4 метода),
      пропуск `/rest/artifacts/upload/` в `SignatureInterceptor`, `canTakeScreenshot="true"`,
      `getInstance()` в accessibility-сервисе, `FileAccessPolicyTest` (9 тестов).
      Выполнено 2026-11-16. Валидация: compile + lint + unit-тесты + assembleRelease — всё зелёное.
- [x] **Починка 3 разрывов связки (сервер + клиент):** `ArtifactDeclareRequest.artifactId`
      (+ `ArtifactService.findPendingByArtifactId`, переиспользование по `id`+`deviceId`+`PENDING`),
      `LIST_FILES` без фантомного артефакта (`prepareRequest` → `null`), дедупликация push
      только для `configUpdated` (иначе терялись команды одного типа). +7 backend-тестов → **244**.
      Обратно совместимо (`commandId` — legacy-путь). Выполнено 2026-11-16.
- [x] **Выкатка Спринта B на прод (2026-11-17):** 125 файлов (36 изменённых + 86 новых +
      инфраструктура), **V25–V28 применены**, backend `healthy` (UP: db/redis/rabbit/diskSpace/ping),
      frontend пересобран, три домена не тронуты (`qurity-web`/`quirty-helpdesk-*` Up 3 days),
      volume `artifacts_data` смонтирован. Откат: `bash /tmp/b3deploy/rollback.sh 20261117_104906`.
      Скрипты и разбор — `temp/b3deploy/`, `activeContext.md` §0.0.58, `techContext.md` §3.1a.
- [x] **Дефект mail-health устранён (2026-11-17):** `spring.mail.host` (даже пустой) создавал
      `JavaMailSender` → `MailHealthIndicator` → `/actuator/health` = 503 при работоспособном
      backend. Исправлено: `management.health.mail.enabled: false` + `MANAGEMENT_HEALTH_MAIL_ENABLED`
      в compose (фикс без пересборки).
- [x] **Выкатка APK (B3.3) на test3 + сквозная проверка remote support (2026-11-17):**
      `adb install -r` (Device Owner сохранён, 0 FATAL); accessibility-сервис включён,
      `capabilities=129` (128 = `CAN_TAKE_SCREENSHOT`); **сквозной путь пройден**: панель →
      `requestScreenshot` → устройство → `declare` → `upload` → **`READY`** (2 059 117 байт,
      `image/png`, SHA-256 сверен сервером, токен погашен); `LIST_FILES` → листинг
      (`/sdcard/Download`, 15 записей); фантомных артефактов от `LIST_FILES` — **0**
      (подтверждение правки связки на живом контуре). См. `activeContext.md` §0.0.59.
- [x] **Документ приведён к коду (2026-11-17):** L5 (`/api/device-logs/levels` — «любой
      аутентифицированный», не «публичный»), семантика `[public]` в снимке контракта,
      фактическое поведение `/actuator/info` (SPA-fallback, не 404), новое правило
      `01-android-client.md` §2.13 (accessibility-сервис для снимка).
- [ ] **Выкатка APK по панели (необязательно — только для проверки автообновления):**
      `versionName` = `5.25` и в APK, и в записи панели, а клиент решает об обновлении по
      **`versionName`** (`InstallUtils.areVersionsEqual`) → устройства снимут приложение со
      списка («versions match → skipping»). Нужно: поднять `versionName`/`versionCode`
      (например 5.26 / 14260), пересобрать APK, загрузить в панель
      (`/api/files/upload-apk-info` + `POST /api/applications/{id}/versions`), привязать версию
      к конфигурации. **Блокера нет:** парка устройств нет (`techContext.md` §3.0), на тестовое
      устройство APK ставится и по `adb install -r` (проверено с оптимизациями №31).
      Решение владельца — нужна ли проверка пути автообновления через панель.
- [ ] **Accessibility-сервис: выдать `WRITE_SECURE_SETTINGS`** — шаг провижининга устройства
      для снимка экрана. Уточнено 2026-11-17 (§0.0.60): сервис **включается
      программно** — `AccessibilityServiceHelper.ensureEnabled` вызывается из
      `MainActivity.startServices`, `ServiceHelper.startServices` и
      `ConfigUpdater.updateRemoteLogConfig` (самовосстановление на каждой синхронизации),
      список сервисов при этом **объединяется** (не перезаписывается — эталон
      `AccessibilityServiceHelper.addComponent`, 13 тестов). Прежнее утверждение «программно
      он нигде не включается» **устарело**: `SystemUtils.autoSetAccessibilityPermission` был
      исправлен (был дефект — писал одну строку вместо списка и сносил чужие сервисы).
      Осталось **только** выдать разрешение при провижининге (см. пункт ниже) и установить
      APK. Без `WRITE_SECURE_SETTINGS` приложение не падает — `ensureEnabled` возвращает
      `false`, пишется `WARN`, `MainActivity` показывает диалог ручного включения;
      `listFiles`/`pullFile` работают и без сервиса.
- [ ] **G10 — удалённое управление (remote control):** **свой агент** на новых технологиях
      (aPuppet-код **не копируем**: LICENSE отсутствует, `github.com/h-mdm/apuppet-android` снят,
      `apuppet.org` перешёл к Perforce Puppet). Выполнять **после приёмки B3**. Нужен ADR по
      транспорту (WebRTC/Janus либо свой MJPEG-контур) и хосту/портам.
- [ ] Спринт B (P1 из `competitive-analysis.md`) — **осталось:** G10 (remote control),
      G13 (аналитика таймсерий). **Выполнены:** B3.1–B3.4 (remote support: сервер + Android +
      панель, приёмка на `test3` — §0.0.58/§0.0.59), B1.1 (compliance), B4 (ретеншен логов),
      B5′ (версионирование/Contract Guard), B2 + B2.5 (геозоны с оповещениями).
- [ ] Multi-tenant режим (если потребуется).

---

## 6. Как поддерживать этот файл

1. При завершении задачи — переносить пункт из §5 в §2 (или отмечать сделанное).
2. Обнаруженный техдолг — сразу в §4 с указанием места и риска.
3. Не удалять историю без причины: снятые пункты помечать как выполненные, а не стирать.
4. Синхронизировать с `activeContext.md`: там — фокус, здесь — общая картина.
