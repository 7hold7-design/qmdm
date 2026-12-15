# Tech Spec — AGPS в закрытой сети без интернета: SUPL-релей + кэш AGPS-данных

**Версия:** 1.2 · **Дата:** 2026-12-13 · **Статус:** Реализовано и **развёрнуто (2026-12-15)** — backend/панель/клиент выкачены, **SUPL-релей поднят на проде** (`supl-relay/`, проект `qmdm-supl`), прогон R2/R6 на `RF8N90KMN9J` пройден (§8), фича **включена** (`suplHost=10.79.6.195`)
**Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим В — ГОСТ не требуется)
**Решение:** `memory-bank/adr-021-agps-offline-supl-relay.md`
**Основание:** запрос владельца: «как передавать телефону координаты спутников без интернета;
сеть с релеем; преобладающее устройство — Samsung A31».

---

## 1. Назначение и рамки

**Цель:** ускорить/сделать возможным спутниковый фикс (GPS/GNSS) на устройствах в **закрытой сети
без интернета**, где есть сервер-релей, доступный устройствам, — за счёт указания устройству
**SUPL-сервера, достижимого в этой сети**.

**В рамках:**
1. **Сеть:** runbook релея (L4 TCP passthrough SUPL + HTTP-кэш AGPS) — инфраструктурная часть.
2. **Backend/панель:** глобальная настройка `suplEnabled`/`suplHost`/`suplPort` в `app_settings`,
   уходит устройству в `ServerConfig`.
3. **Android-клиент:** применение `Settings.Global` `supl_host`/`supl_port` при синхронизации.
4. Сборка, выкатка на прод, прогон на `RF8N90KMN9J` (Samsung A31).

**Вне рамок:** свой SUPL/LPP-сервер, MITM TLS, EPO/XTRA-файлы как основной канал (fallback),
Wi-Fi/BLE и NTRIP (точность — ADR-018 §10/ADR-019), инъекция NMEA в модем.

---

## 2. Требования (проверяемые)

| # | Требование | Критерий приёмки |
|---|---|---|
| R1 | SUPL-хост задаётся из панели без пересборки | изменение в «Настройки → Геолокация и трек» сохраняется в `app_settings`, уходит в `ServerConfig` |
| R2 | Устройство применяет SUPL-хост | после синхронизации на A31 `adb shell settings get global supl_host` = заданный хост, `supl_port` = порт |
| R3 | Идемпотентность | повторная синхронизация не «дёргает» настройку (значение уже то же → без записи) |
| R4 | Безопасная деградация | без `WRITE_SECURE_SETTINGS`/при отказе платформы клиент не падает, пишет `WARN` в `RemoteLogger` |
| R5 | Валидация недоверенного ввода | хост — валидный IPv4/hostname, порт 1..65535; невалидное не применяется (на сервере — 400) |
| R6 | Обратная совместимость | полей нет/`suplEnabled=false` → клиент **не трогает** SUPL-настройку (прежнее поведение) |
| R7 | Без секретов | SUPL-хост/порт — не секрет; в логи идут только факт/значение host, без иных данных |
| R8 | Тестируемость | чистая `SuplConfigPolicy` + JVM-тесты (паттерн `LocationSamplingPolicyTest`) |
| R9 | Контракт | обновлён `03-api-contracts.md`; `api-surface.txt` **без диффа**; миграции БД **нет** |
| R10 | Выкатка | backend → панель → APK → устройство; прогон на `RF8N90KMN9J` |

---

## 3. Диагноз (проверено по коду и логам)

| Слой | Факт |
|---|---|
| Устройство | `RF8N90KMN9J` = **Samsung SM-A315F (A31)**. В логах — стек **MediaTek**: `mnld`, `PMTKSUPL`, `GnssLocationProvider`, `SV Count : 0 / 0` → AGPS = **EPO**, SUPL идёт через фреймворк |
| Ограничение контура | **нет Google Play Services** → Google SUPL/PSDS/FLP недоступны |
| Клиент | `service/LocationService` (foreground) слушает GPS+NETWORK; `helper/SettingsHelper.getConfig()` даёт `ServerConfig`; `WRITE_SECURE_SETTINGS` **объявлен и уже используется** (`util/SystemUtils.autoSetAccessibilityPermission`) |
| Backend | глобальные настройки геолокации — `LocationSettingsService` (`app_settings`), ставятся на `ServerConfig` в `DeviceService` (~стр. 705–711), оформлены DTO `LocationSettingsDto` (S2/S12) |
| Панель | `types/index.ts` (`LocationSettings`), `api/locationSettings.ts`, `components/settings/LocationSettingsForm.tsx` |

**Причина симптома:** в закрытой сети SUPL-хост недостижим → нет assistance data → холодный старт
долгий, в помещении фикса часто нет.

---

## 4. Решение по слоям

### 4.1. Сеть (релей) — runbook, не код проекта

1. **L4 TCP passthrough** на релее: `relay:7275 → <upstream-supl>:7275` (SUPL plain) и
   `relay:7276 → <upstream-supl>:7276` (SUPL TLS). Реализация — `socat`/`HAProxy`/`nginx stream`.
   Прозрачно, **TLS не терминируется и не подменяется** (§5 `04-security-mdm.md`).
2. **HTTP(S) кэш AGPS** (`epo.mediatek.com`, PSDS/`xtrapath*.izatcloud.net` — по мере надобности):
   reverse-proxy с кэшем, наполняется там, где есть связь. Устройству отдаётся тот же контент.
3. Релей **доступен только из корпоративной сети**; открытым прокси наружу **не** является.

### 4.2. Backend

| # | Файл | Что |
|---|---|---|
| 1 | `dto/settings/LocationSettingsDto.java` | += `suplEnabled` (Boolean), `suplHost` (`@Size(max=253)`), `suplPort` (`@Min 1 @Max 65535`) |
| 2 | `service/LocationSettingsService.java` | `KEY_SUPL_ENABLED/HOST/PORT`, дефолты (`false`/`null`/`7275`), геттеры, `update`, `describe` (факт, не секрет) |
| 3 | `dto/hmdm/ServerConfig.java` | += `suplEnabled`/`suplHost`/`suplPort` |
| 4 | `mapper/ServerConfigMapper.java` | `@Mapping(target="suplEnabled", ignore=true)` и др. — заполняет сервис (иначе `unmappedTargetPolicy=ERROR` сломает сборку) |
| 5 | `service/DeviceService.java` | рядом со стр. 705–711: `setSuplEnabled/ setSuplHost/ setSuplPort` из `LocationSettingsService` |

### 4.3. Панель

| # | Файл | Что |
|---|---|---|
| 1 | `frontend/src/types/index.ts` | `LocationSettings` += `suplEnabled?: boolean \| null`, `suplHost?: string \| null`, `suplPort?: number \| null` |
| 2 | `components/settings/LocationSettingsForm.tsx` | чекбокс «Использовать SUPL-сервер», поля «Хост» и «Порт» (7275); пояснение: «в закрытой сети укажите адрес релея» |
| 3 | `api/locationSettings.ts` | **не меняется** (уже generic-обёртка `GET`/`PUT`) |

### 4.4. Android-клиент

| # | Файл | Что |
|---|---|---|
| 1 | `launcher/json/ServerConfig.java` | += поля `suplEnabled`/`suplHost`/`suplPort` + геттеры/сеттеры (keep-правило R8 уже действует) |
| 2 | `launcher/util/SuplConfigPolicy.java` (**новый, чистый**) | нормализация хоста (IPv4/hostname), проверка порта 1..65535, решение «применять» (`suplEnabled && host != null && port valid`) |
| 3 | `launcher/helper/SuplConfigApplier.java` (**новый, Android**) | пишет `Settings.Global` `supl_host`/`supl_port` (`Settings.Global.putString`, нужен `WRITE_SECURE_SETTINGS`); идемпотентно (сверка текущего значения); при отказе — `WARN`, без падения |
| 4 | `launcher/helper/ConfigUpdater.java` | вызов `SuplConfigApplier.apply(...)` в `updatePolicies()` (рядом с другими политиками) |

**Почему `Settings.Global`, а не HAL:** `GnssLocationProvider` читает `supl_host`/`supl_port` и
передаёт их вендорскому HAL (`GnssConfiguration.setSuplServerHost`) — единый путь для AOSP/Samsung.
Право `WRITE_SECURE_SETTINGS` у нас уже выдано (`pm grant …`, переживает обновление APK, §2.13
`01-android-client.md`). **Fallback, если платформа не примет ключ:** применять при выкатке
(`adb shell settings put global supl_host …`) и/или через APN `supl`/carrier config (ADR-021 §5).

**Ограничение (важно, не «дефект реализации»):** смена `supl_host` может вступать в силу только
после рестарта GNSS/телефонии. **Reboot автоматически не выполнять** (§3 `04-security-mdm.md`).

---

## 5. Контракты (`.clinerules/03-api-contracts.md`)

| Место | Изменение |
|---|---|
| §4.3 `ServerConfig` (таблица «Прочее») | += `suplEnabled`, `suplHost`, `suplPort` |
| §4.8b (S11/S12 `LocationSettingsDto`) | += `suplEnabled`, `suplHost`, `suplPort` |
| `backend/api/api-surface.txt` | **без диффа** (форма маршрутов не меняется) |
| Миграции | **нет** (значения — в `app_settings`, ключи добавляются кодом) |
| TS ↔ Java | типы синхронизируются в том же изменении |

---

## 6. Тесты

| Тест | Что проверяет |
|---|---|
| `SuplConfigPolicyTest` (клиент, JVM) | валидация host (IPv4/hostname/мусор), порт (границы), решение «применять», идемпотентность-условие, `null`-настройки |
| `LocationSettingsServiceTest` (сервер) | дефолты новых ключей, клампы, `describe` без значений-секретов (расширить существующий) |
| Регресс | `ApiSurfaceSnapshotTest` (форма маршрутов), серверные тесты настроек — зелёные |

---

## 7. План выкатки и откат

1. Бэкап исходников + теги образов `pre_supl_<stamp>` (backend, frontend).
2. **Релей** поднять/проверить заранее (runbook §4.1): `relay:7275` доступен с устройства.
3. Backend: `docker compose up -d --no-deps backend` (миграций нет) → `healthy`, `/api/**` → `401`.
4. Панель: `build` + `up -d --no-deps frontend`, сверка чанка с локальной сборкой.
5. APK: `:app:assembleMasterRelease` → `adb install -r` → прогон §8.
6. **Откат:** вернуть теги образов и предыдущий APK; выставить `suplEnabled=false` (устройства
   перестают применять настройку) — данные/БД не затрагиваются.

---

## 8. Прогон на `RF8N90KMN9J` (Samsung A31, методика)

1. Задать в панели `suplEnabled=true`, `suplHost=<IP релея>`, `suplPort=7275`; дождаться синхронизации.
2. На устройстве: `adb shell settings get global supl_host` = `<IP релея>`, `supl_port` = `7275`.
3. **До/после:** холодный TTFF. Метрика — время от старта запроса фиксов до первого валидного фикса;
   смотреть `logcat` (MTK: `mnld`, `GnssLocationProvider`, `SUPL`-транзакции) и БД (`device_locations`).
4. Проверить, что SUPL-сессия уходит на релей (счётчики на релее: `show statistics`/логи passthrough).
5. Откат `suplEnabled=false` → устройство возвращается к прежнему SUPL-адресу (не «залипает»).
6. Зафиксировать: изменение применяется **сразу** или требует рестарта GNSS/перезагрузки (факт для runbook).

**Результаты прогона (2026-12-15, выполнено):**

| Шаг | Ожидание | Факт |
|---|---|---|
| R2 (применение) | `settings get global supl_host` = заданный хост | ✅ `10.79.1.182` / `supl_port=7275`; лог `SUPL settings applied: supl_host=10.79.1.182 supl_port=7275` |
| Платформа | A31 принимает `supl_host`? | ✅ **принимает** (`SettingsProvider isChangeAllowed(): name = supl_host`) — риск ADR-021 «A31 игнорирует» **снят** |
| R6 (обратимость) | при `enabled=false` настройка снимается | ✅ оба `null`; лог `SUPL override removed` (своя настройка, не чужая/платформенная) |
| Триггер синхронизации | push/периодика | периодического опроса **конфигурации** нет; применено переустановкой APK (`adb install -r` → `MainActivity` init → `updateConfig`) |
| Device Owner | сохраняется | ✅ `FATAL` — 0 |

**Ограничение (для runbook):** применяется ли адрес **без рестарта** GNSS/телефонии — на «живом» релее
не проверено (релея ещё нет); запись в `Settings.Global` состоялась, но вступление в силу вендорским HAL
проверяется TTFF уже с поднятым релеем. Типовая практика Android — рестарт GNSS/телефонии не требуется
для новых запросов, но это фиксируется прогоном с реальным релеем (не автоматическим reboot, §3 `04-security-mdm.md`).

---

## 9. Матрица трассируемости

| # | Требование | Реализация | Проверка |
|---|---|---|---|
| R1 | настройка из панели | `LocationSettingsDto` + `LocationSettingsService` | сервер-тесты + панель |
| R2 | применение на устройстве | `SuplConfigApplier` → `Settings.Global` | §8.2 |
| R3 | идемпотентность | сверка текущего значения в `SuplConfigApplier` | `SuplConfigPolicyTest` |
| R4 | деградация | `WARN` без падения | код-ревью + прогон |
| R5 | валидация | `SuplConfigPolicy` + Bean Validation | `SuplConfigPolicyTest` + сервер-тесты |
| R6 | обратная совместимость | `suplEnabled=false`/`null` → no-op | тесты + прогон §8.5 |
| R7 | без секретов | хост/порт — не секрет, `describe` | сервер-тесты |
| R8 | тестируемость | чистая `SuplConfigPolicy` | `gradlew test` |
| R9 | контракт | §5, `api-surface` без диффа | Contract Guard |
| R10 | выкатка | §7 | прод + устройство |

---

## 10. Бэклог (не в этой задаче)

1. **EPO/XTRA-файлы** как fallback при полностью air-gapped сети (предзагрузка при enrollment).
2. **Кэш AGPS-эндпоинтов** (PSDS/EPO) на релее — расширение runbook.
3. **Per-configuration** SUPL (разные релеи для разных объектов) — если появится мультисайт.
4. **Проверка на других вендорах** (XTRA/PSDS): по мере расширения парка (ADR-021 §5).


