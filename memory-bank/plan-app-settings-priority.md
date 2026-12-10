# План: «Настройки приложений» — срез 2 (приоритет значений, вариант C)

**Версия:** 1.0 (2026-12-09) · **Статус:** реализуется
**Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим В). Продолжение — `memory-bank/plan-app-settings-reporting.md` (срез 1).
**Связано:** техдолг **№45.2** (`memory-bank/progress.md` §4), договорённость владельца 2026-12-09 — **вариант C**
(клиентский приоритет по `lastUpdate` + **ручное** применение значения устройства в конфигурацию из панели).

---

## 1. Задача и выбранная семантика

После среза 1 устройство **сообщает** фактические значения, но при синхронизации конфигурации
карта настроек пересобирается из серверного `ServerConfig` (`SettingsHelper.updateAppSettingsMap`,
`appSettings.clear()`), поэтому значение, выставленное приложением, живёт до первого sync.

**Вариант C:** сервер остаётся источником истины, но:

1. **клиент** не перетирает своё более свежее значение (`lastUpdate` новее серверного) для настроек,
   которые **не** помечены `readOnly`;
2. **администратор** видит расхождение в панели и **сам** решает: «Записать в конфигурацию» —
   явное действие (одно значение, аудит, с предупреждением «затронет все устройства этой конфигурации»).

Почему не вариант B (автозапись): устройство не должно менять **общую** конфигурацию молча —
скомпрометированный/сбойный клиент правил бы конфиг парка (`.clinerules/04-security-mdm.md` §2, §3.2).
Ручное подтверждение оставляет решение человеку и делает действие восстановимым по аудиту.

## 2. Границы среза

| Входит | Не входит |
|---|---|
| Клиентский merge по `lastUpdate` (не-readOnly, только настройки из конфигурации) | Автоматическая запись значения устройства в конфигурацию (вариант B) |
| Новый эндпоинт панели «применить значение устройства в конфигурацию» + аудит | История значений (№45.3, отдельная таблица) |
| Панель: статус каждой строки («совпадает / отличается / нет в конфигурации») + кнопка применения | Пакетное применение всех отличий, «применить ко всем устройствам» |

**Схема БД не меняется** (миграций нет): пишем в существующую `configuration_application_settings`.

## 3. Контракт (аддитивно; `api-surface.txt` перегенерируется)

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| D17 | POST | `/api/devices/{deviceId}/app-settings/apply` | `ApplyReportedSettingRequest { packageId, name }` | `ConfigurationApplicationSettingResponse` | `POST /api/devices/**` → ADMIN/OPERATOR + `@PreAuthorize("hasAuthority('device:write')")` |

Коды: `200` — применено/создано; `404` — устройство не найдено **или** устройство не сообщало эту настройку;
`400` — устройству не назначена конфигурация / невалидный `packageId`/`name`;
`409` — настройка помечена «только чтение» (`readonly = true`): политика запрещает устройству её менять.

**Почему значение берётся из снимка, а не из тела запроса:** браузер не должен присылать значение
(иначе это «произвольная запись в конфигурацию» от имени администратора). Источник — `devices.info`,
то есть то, что реально сообщило устройство.

---

## 4. Поведение по слоям

### 4.1. Android-клиент (merge по `lastUpdate`)

1. **Новый чистый класс** `util/AppSettingsMergePolicy` (без Android-зависимостей ⇒ JVM-тесты, паттерн
   `FileAccessPolicy`/`PluginApiAccessPolicy`):
   `List<ApplicationSetting> merge(List<ApplicationSetting> fromServer, List<ApplicationSetting> local)`
   - базой служит **серверный** список (состав настроек задаёт конфигурация — источник истины по составу);
   - для каждой серверной настройки, у которой есть локальная пара: если `local.lastUpdate > server.lastUpdate`
     **и** `readOnly != true` ⇒ берём **значение и lastUpdate устройства**, флаг `readOnly` оставляем **серверный**
     (политика — не предмет торга с устройством);
   - настройки, существующие **только на устройстве** (созданные через `setAppPreference` сверх конфигурации),
     при синхронизации **не сохраняются**: состав задаёт конфигурация. Их значения видны в снимке отчёта
     (срез 1), а перенести их в конфигурацию админ может кнопкой «Записать в конфигурацию» (осознанное действие);
   - результат детерминирован: при `lastUpdate == 0` с обеих сторон побеждает сервер.
2. `SettingsHelper.updateAppSettingsMap(config)` — вместо `clear()` + «как пришло» применяет merge через
   тестируемую точку входа
   `public static Map<String, ApplicationSetting> buildMergedAppSettings(List<ApplicationSetting> fromServer, Map<String, ApplicationSetting> localMap)`
   (чистая логика — в политике; `SettingsHelper` лишь применяет результат к своей карте).
3. **Больше ничего не меняется:** `setAppPreference` уже штампует `lastUpdate` и уважает `readOnly`,
   отчёт (срез 1) уже отправляет снимок.

### 4.2. Backend

1. `service/deviceinfo/DeviceReportedSettingsPolicy` += чистая функция
   `Optional<ApplicationSetting> find(List<ApplicationSetting> snapshot, String packageId, String name)`
   (+2 unit-теста) — поиск сообщённого значения в снимке.
2. `ConfigurationApplicationSettingRepository` += производный запрос
   `Optional<ConfigurationApplicationSetting> findByConfigurationIdAndPackageIdAndName(...)`.
3. **Новый** `service/deviceinfo/DeviceAppSettingsService.applyReportedValue(deviceId, packageId, name)` (`@Transactional`):
   - устройство по `deviceId` → иначе `404` («устройство не найдено»);
   - `configurationId` устройства → иначе `400` («устройству не назначена конфигурация»);
   - разбор `device.info` (Jackson, `null`-safe) → `find(...)` → иначе `404` («устройство не сообщало эту настройку»);
   - строка конфигурации: если есть и `readonly == TRUE` → `409` («настройка помечена «только чтение»»);
   - upsert: `value` = значение из снимка, `lastUpdate` = **`now`** (серверное время — после применения
     конфигурация обязана победить клиентский merge), `readonly` — прежний (у новой строки `false`);
   - возврат `ConfigurationApplicationSettingResponse` (существующий `ConfigurationApplicationSettingMapper`).
   **Значение не логируется** — только `deviceId`/`packageId`/`name`.
4. `controller/DeviceController` += `POST /{deviceId}/app-settings/apply`:
   `@PreAuthorize("hasAuthority('device:write')")` + вызов сервиса + **аудит** `UPDATE`/`CONFIGURATION`
   (`entityId` = `deviceId`, `details`: `packageId`, `name`, `appliedFrom=device`).
5. `api-surface.txt` перегенерировать (`.\gradlew.bat updateApiSnapshot`); дифф — **только добавление**.

### 4.3. Панель

1. `types/index.ts` += `ApplyReportedSettingRequest { packageId: string; name: string }`
   (ответ — существующий `ConfigurationApplicationSetting`).
2. Новый `utils/appSettingsDiff.ts` (чистая функция): `compareReportedSettings(reported, configSettings)`
   → `[{ packageId, name, reportedValue, configValue: string | null, state: 'match'|'differs'|'device_only' }]`.
3. Новый `api/appSettings.ts`: `useApplyReportedSetting()` — `POST /api/devices/{deviceId}/app-settings/apply`,
   инвалидация `['configurations', configurationId]`, `['devices']`, `['audit']`.
4. `components/DeviceInfoModal.tsx`: пропсы += `configurationId?: string`, `canWrite?: boolean`;
   в секции «Настройки приложений (с устройства)» — конфигурация устройства через `useConfiguration(configurationId)`
   (`enabled` только при наличии id) и на каждую строку: **статус** (совпадает / отличается / нет в конфигурации)
   + кнопка **«Записать в конфигурацию»** (только `canWrite` и только когда значение отличается), с
   предупреждением в подписи раздела: *«запись затронет все устройства этой конфигурации»*.
5. `components/DevicesTable.tsx`: вычислить `canWrite` (как в `DeviceDetail`: `user?.roles` → ADMIN/OPERATOR)
   и передать в модалку `configurationId={selectedDevice?.configurationId}` + `canWrite`.

> **Почему сравнение делается в панели, а не отдельным эндпоинтом «diff»:** данные уже есть
> (`GET /api/configurations/{id}`), лишний маршрут расширял бы контракт без пользы.

---

## 5. Безопасность (`.clinerules/04-security-mdm.md`)

| Риск | Мера |
|---|---|
| Произвольная запись в конфигурацию от имени админа | значение берётся **только** из снимка `devices.info`; тело запроса несёт лишь `packageId`+`name` (шаблоны Bean Validation + сервис) |
| Устройство молча правит конфиг парка (вариант B) | **не реализуется**: запись — только явное действие человека из панели |
| Обход политики «только чтение» | `409`, если строка конфигурации `readonly=true` |
| Скрытая массовая правка | предупреждение в UI; одно значение за вызов (без «применить всё») |
| Бесследность | аудит `UPDATE`/`CONFIGURATION` (без значения) |
| Секреты | значение не логируется ни на сервере, ни в аудите |

---

## 6. Тесты и проверка

| Контур | Что прогоняется |
|---|---|
| Backend | `DeviceReportedSettingsPolicyTest` (+2 кейса `find`), новый `DeviceAppSettingsServiceTest` (Mockito: happy path / `readonly` → 409 / нет конфигурации → 400 / нет в снимке → 404), `.\gradlew.bat test`, Contract Guard с обновлённым снимком |
| Android | новый `AppSettingsMergePolicyTest` (JVM: серверный приоритет, локальное новее, `readOnly` держит серверное значение, `lastUpdate == 0`, «только на устройстве» отбрасывается), `:app:compileMasterReleaseJavaWithJavac`, `:app:testMasterReleaseUnitTest` |
| Панель | `typecheck:all`, `lint`, `build` |
| Устройство (**обязателен**) | настройка из конфигурации применяется; отчёт виден в панели; кнопка «Записать в конфигурацию» меняет конфигурацию; после синхронизации устройство получает новое значение. Проверка самого merge требует вызова `Preferences.set(...)` (плагин/тестовый APK) — остаток |

---

## 7. Выкатка и откат

Порядок: **backend** (миграций нет) → **панель** → **APK** → прогон на `RF8N90KMN9J`.
Откат: теги `qmdm-backend:pre_*` / `qmdm-frontend:pre_*` + бэкап исходников (БД не меняется).

---

## 8. Матрица трассируемости

| Требование | Реализация | Метод проверки | Критерий |
|---|---|---|---|
| Значение устройства выживает синхронизацию (не-readOnly) | `AppSettingsMergePolicy` + `updateAppSettingsMap` | JVM-тесты политики | при `local.lastUpdate > server` остаётся значение устройства |
| Состав настроек задаёт конфигурация | базой идут серверные записи | тот же тест | «только на устройстве» после sync отсутствует |
| `readOnly` — политика сервера | флаг берётся из серверной записи | тест `readOnly` | значение и флаг — серверные |
| Админ применяет значение в конфигурацию | D17 + `DeviceAppSettingsService` | Mockito-тесты + ручная проверка | значение и `lastUpdate=now` записаны; аудит есть |
| Политику readOnly нельзя обойти | `409` | Mockito-тест | исключение 409 |
| Значение нельзя подсунуть из браузера | значение только из `devices.info` | код + тест | тело запроса без значения |
| Форма API не сломана | аддитивный маршрут | Contract Guard | тест зелёный после регенерации снимка |

---

## 9. Остаток после среза 2

1. **№45.3** — история значений (`device_app_settings` + ретеншен) — если потребуется динамика/алерты.
2. **Пакетное применение** отличий (несколько настроек одной кнопкой) — если попросит администратор.
3. **Прогон merge на устройстве** — нужен клиент, вызывающий `Preferences.set(...)` (плагин/тестовый APK).



