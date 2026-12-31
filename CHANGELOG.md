# Changelog

Все значимые изменения продукта **Qurity MDM**.

Формат основан на [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/),
версионирование — [SemVer](https://semver.org/lang/ru/) (см.
`memory-bank/adr-028-product-versioning.md`).

- **Единый источник версии:** `version.properties` в корне репозитория.
- **Бампать версию:** `powershell -ExecutionPolicy Bypass -File tools\bump-version.ps1 -Part minor`
  (обновляет корень и зеркала `backend/`, `frontend/`).
- **Релиз** помечается git-тегом `vMAJOR.MINOR.PATCH`.

## [Unreleased]

## [5.28.2] - 2026-12-31

### Added
- **Режим «Потеряно» (анти-кража, V66): сирена «звук + фонарик + вибрация».** Команда `PLAY_SIREN`
  теперь включает **непрерывный громкий звук тревоги** (канал `STREAM_ALARM`, max-громкость),
  **мигание фонариком** (`CameraManager.setTorchMode`, цикл ~350 мс) и **вибрацию** (повторяющийся
  паттерн). `STOP_SIREN` (и истечение TTL) глушит все три компонента. Право `VIBRATE` добавлено
  в манифест; фонарик права не требует.

### Fixed
- **Режим «Потеряно»: сирена звучала один раз.** Прежний `Ringtone` играл файл тревоги однократно
  (`setLooping(0)`) — на длинном TTL это была «тишина после короткого сигнала». Заменено на
  `MediaPlayer` с `setLooping(true)` (`util/SirenPlayer`) — звук непрерывный.
- **Режим «Потеряно»: шторм логов при активном режиме.** Экран потери писал «Lost mode screen» на
  каждом (пере)создании `LockActivity`, а `ConfigUpdater.applyLostModePolicy` пере-отправлял сигнал
  на **каждой** синхронизации конфигурации → цикл пересоздания и **~112 000 записей** в очереди
  логов за 22 минуты. Исправлено: идемпотентность применения (сигнал только при **смене** состояния),
  debounce перезапусков экрана и троттлинг записи лога.
- **Режим «Потеряно»: экран блокировки появлялся с 5–6 попыток.** Проверка debounce стояла после
  установки флага «экран показан» (отброшенный системой старт «залипал»). Теперь проверка — до флага,
  интервал снижен до 500 мс; экран появляется с 1–2 попыток (~1.5 с).

## [5.28.1] - 2026-12-30

### Fixed
- **Киоск (COSU): `startCosuKioskMode` возвращал `true` при отказе `startLockTask()`** — киоск
  фактически не запускался, а вызывающий прерывал отрисовку и показывал **пустой экран**.
  Теперь возвращается `false` (лаунчер отрисовывает рабочий стол).
- **Киоск (COSU): `updateKioskAllowedApps` вызывал `setLockTaskPackages` без `try/catch`** —
  `SecurityException` (не Device Owner) уходила наверх и роняла ресивер `ACTION_KIOSK_MODE`,
  который обязан быть «неубиваемым». Теперь обёрнут в `try/catch` (возвращает `boolean`).
- **Киоск (COSU): `isKioskModeRunning` — «магическое» `== 1`** заменено на
  `ActivityManager.LOCK_TASK_MODE_LOCKED`; добавлена проверка отсутствия `ActivityManager`.
- **Киоск (COSU): возврат «на лаунчер по умолчанию» в киоске больше не вызывает самоперезапуск**
  (`AppLaunchPolicy.shouldOpenDefaultLauncher`) — устранён цикл «HOME → launch → finish → HOME»,
  вешавший лаунчер при блокировке приложения вне списка (`blockUnlistedApps` + киоск).
- **Удалённое с устройства приложение из конфигурации возвращается** в пределах 15-минутного цикла
  (`AppInstallDriftPolicy` в `PushNotificationWorker`), а не по 6-часовому таймеру.
- **MQTT: устранён шторм переподключений** (дубль сессии с тем же `client id`) — единое правило
  `MqttConnectGuard` (no-op поверх живого/переподключающегося соединения; самовосстанавливающийся
  предохранитель).

### Changed
- **Упрощено ядро киоска `ProUtils`:** единая точка выхода из lock task `unlockKiosk`
  (перегрузки `Activity`/`Context`, переиспользуется в `PushNotificationProcessor`);
  `preventStatusBarExpansion`/`preventApplicationsList` возвращают `null` при неудачном `addView`;
  `getAllowedApps` — читаемые имена и типизированный `HashSet<String>`.
- Версия продукта `5.28.0` → `5.28.1` (Android `versionCode` `5028000` → `5028001`).

## [5.28.0] - 2026-12-28

### Added
- **Пакеты приложений (Application Bundles, V64).** Именованные наборы приложений каталога,
  применяемые к конфигурациям одним действием (ADD/REPLACE). Страница «Пакеты приложений»,
  API `/api/bundles` (AB1–AB7), таблицы `app_bundles`/`app_bundle_items`. Контур устройства
  `/rest/**` не менялся (клиент правок не требует). Разбор — `memory-bank/adr-033-app-bundles.md`.
- **Клонирование конфигурации.** Независимая копия конфигурации со всеми настройками, политиками,
  приложениями и пакетами; **привязанные устройства не переносятся**. Серверный deep-copy в одной
  транзакции; маршрут `POST /api/configurations/{id}/duplicate`; кнопка «Клонировать» + диалог в панели.
- **Живой предпросмотр экрана устройства в редакторе конфигурации** (`DevicePreviewEmulator`):
  корпус телефона, статус-бар, режимы «Рабочий стол / Блокировка / Шторка», реальные launcher-иконки
  приложений из APK (сервер извлекает иконку при загрузке APK и отдаёт `iconUrl`), плавающее
  схлопываемое окно, ориентация «Портрет/Альбом», «Открыть крупно». Спецификации —
  `memory-bank/plan-config-preview.md`, `memory-bank/plan-config-preview-icons-floating.md`.

### Fixed
- **Предпросмотр: нижний ряд ярлыков (`bottom`) — иконка размером с ячейку.** Приложение
  с «поместить ярлык в нижний ряд» рисовалось в отдельной строке шириной во весь экран (один
  ярлык → иконка в полэкрана); теперь строка использует ту же сетку/ширину ячейки, что и основная
  (как клиентский `GridLayoutManager`).
- **Предпросмотр: ярлыки нижнего ряда больше не залезают под навигационную панель** — зарезервировано
  место под панель навигации (`pb-6` в портрете / `pr-6` в альбоме).
- **Предпросмотр: описания в подсказке по ярлыку читаются в тёмной теме.** Панель подсказки (и макет
  корпуса/статус-бара/навбара) использовали токены серой шкалы, которые в тёмной теме инвертируются
  («белым по белому»); заменены на фиксированные цвета макета устройства.
- **Пакеты приложений: правка состава больше не падает с 400** (`duplicate key` при замене состава —
  добавлен `flush()` до вставки); редактор догружает полный состав (`GET /api/bundles/{id}`) и
  сохраняет `sortOrder/keycode/bottom/longtap/iconText/iconUrl`.
- **Привязка приложения к конфигурации видна без F5** (обновляется `updatedAt` конфигурации и
  рассылается `configUpdated`; панель инвалидирует кэш).
- UI: подменю «Администрирование» не сворачивается при переходе на «Сообщения» (layout-route);
  кнопки/поля в «Редактировании приложения» уплотнены; из таблицы «Приложения» убрана колонка URL;
  из модалки устройства убрана надпись «получено с устройства»; удалены неработающие «Запомнить меня»/
  «Забыли пароль?» на входе.

### Changed
- **Удалён мёртвый код (аудит 2026-12-26, этапы Э0–Э7).** Frontend: 4 неиспользуемые зависимости,
  мёртвые хуки/API/утилиты/CSS; Android: drawable/строки/`Const`/`BuildConfig.CHECK_SIGNATURE`;
  backend: 6 мёртвых файлов, 13 методов (HMDM-legacy), мёртвые yml-свойства; удалён неиспользуемый
  RabbitMQ/Spring-Cloud-Stream (сервис `rabbitmq` из compose); 11 неиспользуемых TS-типов.
  Отчёт — `memory-bank/audit-dead-code-2026-12-26.md`.
- **Документация** переведена на **Astro Starlight** (Mintlify выведен); заполнены разделы
  «Архитектура», «Развёртывание», «Руководство», «API-справочник», «Внутренние модули»; mermaid-диаграммы.
- Версия продукта `5.27.0` → `5.28.0` (Android `versionCode` `5027000` → `5028000`).

### Security
- **Per-device HMAC-ключ для контура устройств `/rest/**` (ADR-030, 2026-12-26).** Закрыт остаточный
  риск «общий секрет HMAC-подписи инлайнён в APK как compile-time константа»: подпись контура
  устройств больше **не** использует общий секрет — каждое устройство получает уникальный ключ при
  enrollment, хранит его в **Android Keystore** (неэкспортируемый HMAC-ключ) и подписывает только им.
  Сервер хранит ключ зашифрованным (`devices.auth_key_enc`, AES-256-GCM) + SHA-256-хеш и выбирает его
  по номеру устройства из пути запроса. Без обратной совместимости — общий секрет для подписи
  `/rest/**` не принимается (парка нет, оба тестовых устройства перепрошиваются).
  - Backend: миграция **V63** (`devices.auth_key_*`), `DeviceAuthKeyPolicy`/`DeviceAuthKeyCipher`/
    `DeviceAuthKeyService`, `HmacSignatureFilter` (per-device verification), выдача ключа при enrollment
    (`ServerConfigResponse.authKey`), маршрут ротации `POST /api/devices/{deviceId}/auth-key/rotate`.
    Новые env: `QMDM_AUTH_KEY_ENC_KEY` (обязателен на проде), `QMDM_PER_DEVICE_KEY_ENABLED`.
  - Android: `helper/DeviceAuthKeyStore` (Keystore), `SignatureInterceptor` (подпись только Keystore-ключом),
    приём ключа в `GetServerConfigTask`. R8-правил добавлять не требуется.
  - **Выкачено на контур и проверено на устройствах (2026-12-25):** миграция **V63** применена; оба
    тестовых устройства (`RF8N90KMN9J`/`test3`, `RF8NA0A7SPB`) подписывают per-device ключом
    (`Signature validated via device key v1 …`, `Rejected: 0`), Device Owner сохранён, 0 FATAL;
    served-APK каталога панели заменён сборкой с поддержкой per-device ключа.
    Прогон выявил и закрыл дефект: HMAC считался по Base64-строке вместо сырых байтов.
- **AIDL `LIBRARY_API_KEY` удалён; не-подписывающие `REQUEST_SIGNATURE` развязаны/удалены (ADR-031, 2026-12-26).**
  Закрыт остаток ADR-030 §5 — два «секрета в APK» вне подписи `/rest/**`.
  - **Android:** удалены AIDL-метод `queryPrivilegedConfig(String apiKey)` (обе копии `IMdmApi.aidl`) и
    константа `LIBRARY_API_KEY` — IMEI/serial через AIDL больше не отдаются (уходят на сервер в `DeviceInfo`
    по подписанному `/rest/**`). `lib/**`: удалены `setApiKey/getImei/getSerial`, `MDMService.queryConfig(apiKey)`,
    `ERROR_KEY_NOT_MATCH`. QR-шифрование APN переведено на **отдельный** `BuildConfig.QR_APN_KEY`
    (обфускация QR — осознанно, ключ физически в APK; до bootstrap канала нет). Legacy `X-Request-Signature`
    удалён (`InstallUtils`/`QmdmGlideModule`/`MigrationHelper`/`GetServerConfigTask`/`ServerService`,
    dead SHA-1-пути `*Secure`), MQTT SHA-1-fallback убран.
  - **Backend:** `QrProvisioningService` читает `QMDM_QR_APN_KEY`; `HmdmPublicApiController` — 4 мёртвых
    `@RequestHeader("X-Request-Signature")`; `SecurityConfig` — CORS-expose; `application.yml` — `qmdm.security.qr-apn-key`.
    Новый env: `QMDM_QR_APN_KEY` (сервер = клиент).
  - **Выкачено на контур и проверено (2026-12-26):** backend `Up (healthy)`; панель `200`, `/api/**` анонимно `401`;
    APK на `RF8N90KMN9J` — Device Owner сохранён, `Configuration updated`, локальные логи выгружены
    (`unsent 4 → 0`), `Serial number: RF8N90KMN9J` (reflection под R8 работает), 0 FATAL; backend подтверждает
    `Signature validated via device key v1 …`. `api-surface.txt` — дифф: удаление мёртвого `header:X-Request-Signature` у 4 маршрутов `/rest/**`.

## [5.27.0] - 2026-12-25

### Security
- **MQTT-канал переведён на TLS (закрыт техдолг №34).** Push-команды управления
  (`wipeData`, `reboot`, смена конфигурации) и учётные данные брокера больше не идут
  открытым текстом по публичному порту — соединение клиент→брокер шифруется.
  Разбор — `memory-bank/adr-029-mqtt-tls.md`, спецификация — `memory-bank/plan-mqtt-tls.md`.
  - **Клиент:** `ssl://<host>:<MQTT_TLS_PORT>` (наружный порт по умолчанию `31002`, внутри `8883`),
    сертификат — публичный wildcard `*.qrity.kz` (проверяется системным trust store устройства).
  - **Paho MQTT `1.2.0` → `1.2.5`** — в 1.2.0 отсутствовала проверка имени хоста при TLS
    (исправлено в 1.2.1+); без апгрейда включение `ssl://` не закрывало бы MITM. Добавлены
    keep-правила SPI-провайдера (`NetworkModuleFactory`) в `proguard-rules.pro`; vendored-форк
    дополнен тремя методами из `IMqttAsyncClient` 1.2.5.
  - **Брокер:** TLS-листенер `8883` (`certfile`/`keyfile`, `tls_version tlsv1.2`).
  - **Внешний plaintext-порт `31000` снят** (`docker-compose.yml`); внутренний листенер `1883`
    оставлен только для backend (`tcp://mosquitto:1883`) и healthcheck (доверенная docker-сеть).

### Changed
- Android `versionName` `5.26.0` → `5.27.0`; `versionCode` `5026000` → `5027000`.
- Backend/frontend версия продукта `5.26.0` → `5.27.0`.

## [5.26.0] - 2026-12-23

### Added
- Единая версия продукта (SemVer) из `version.properties`:
  - Android-клиент `:app` и helper APK `:wifi-off-helper` — `versionName` из файла,
    `versionCode` выводится из SemVer (`MAJOR*1_000_000 + MINOR*1_000 + PATCH`);
  - backend — версия в `build-info` (`/actuator/info`) из того же файла;
  - панель — `__APP_VERSION__` (Vite define), отображается в боковой панели.
- Скрипт `tools/bump-version.ps1` (бамп корня + зеркал сборки).
- Guard-тесты синхронности версии: `BuildInfoContractTest`,
  `VersionSourceContractTest` (backend).

### Changed
- Android `versionName` `5.25` → `5.26.0`; `versionCode` `14250` → `5026000`.
- Backend `version` `1.0.0-SNAPSHOT` → `5.26.0`.

## [5.25] - ранее

- Прежняя линейная нумерация клиента (Headwind-совместимая, без SemVer-семантики).
