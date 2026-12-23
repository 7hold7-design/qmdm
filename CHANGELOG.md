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
