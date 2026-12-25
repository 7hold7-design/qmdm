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
