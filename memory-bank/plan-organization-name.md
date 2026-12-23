# Спецификация: название организации (`setOrganizationName`) в конфигурации

**Версия:** 1.0 (2026-12-23) · **Тип:** внутренний Tech Spec (режим В скилла `tech-spec-writer`)
**Источник:** вопрос владельца «как изменить „Это устройство принадлежит организации“» (разобран
2026-12-19, `activeContext.md`, `progress.md`). Вывод разбора: текст рисует **платформа**
(Samsung One UI) для organization-owned устройства; клиент его не задаёт. Управление — только
DO-API `DevicePolicyManager.setOrganizationName(admin, name)`; путь «через конфигурацию»
(вариант A из разбора) — этот документ. Второй путь — переразвёртывание (factory reset) с
`PROVISIONING_ORGANIZATION_NAME` либо `adb shell dpm set-device-owner --name "…"` — **отклонён**
как рабочий: действует только в момент назначения DO, требует сброса устройства.

**Статус:** ✅ **реализовано, выкачено и проверено (2026-12-23, STAMP `20261223-164248`).**
Backend (миграция V62 применена на контуре, `now at version v62`), панель (чанк совпал с локальной
сборкой), клиент (APK собран и установлен на `RF8NA0A7SPB`). **Прогон на устройстве нашёл дефект**
(`getOrganizationName` на Android 10 запрещён вне managed profile → клиент падал на чтении до записи);
исправлено (§11) и проверено: `dumpsys device_policy` → **`organizationName=Qurity`**, 0 FATAL,
повторная синхронизация без лишних записей.

---

## 1. Задача и требования

**Проблема.** На киоске Samsung One UI системно показывается «Это устройство принадлежит вашей
организации» без имени. Имя задаётся единственным способом — `setOrganizationName(admin, name)`
под Device Owner. Сейчас клиент его **не вызывает**, поэтому вместо имени показывается общая
формулировка. Администратор должен задавать имя из панели, без переразвёртывания устройства.

**Требования (проверяемые):**

| # | Требование | Критерий проверки |
|---|---|---|
| O1 | Имя организации — **поле конфигурации** во вкладке «Общее» → карточка «Профиль» | поле присутствует в форме; значение сохраняется/читается через `/api/configurations` |
| O2 | Применение — **только под Device Owner** (API 24+); без DO — no-op без падения | на не-DO устройстве ничего не вызывается; исключений нет |
| O3 | **Обратимость:** пустое имя ⇒ `setOrganizationName(admin, null)` (снять), не «залипает» | очистка поля возвращает платформенную формулировку |
| O4 | **Идемпотентность + проверка чтением** (`getOrganizationName`) → расхождение `WARN`; при совпадении — тишина | на каждой синхронизации лишних вызовов/логов нет |
| O5 | Применяется в **фоновой** синхронизации (не только из UI) | `ConfigUpdater.updatePolicies()` (через `Utils.applyEarlyNonInteractivePolicies`) |
| O6 | Значение — **недоверенный ввод**: санитизация на сервере (trim, управляющие символы, ≤255) и на клиенте (trim, пусто → null) | управляющие символы/разметка не сохраняются; лишние пробелы срезаны |
| O7 | Значение **не секрет**, но в логи идёт только **факт** применения (без текста) | `RemoteLogger` — «organization name set/cleared», без значения |

## 2. Решения и границы

| Решение | Обоснование |
|---|---|
| Поле в **конфигурации** (а не per-device) | устройство принадлежит организации целиком; per-device-версия — отдельная задача без запроса |
| `uses-policy` в `device_admin.xml` **не требуется** | `setOrganizationName` не входит в перечень политик `DeviceAdminInfo` (в отличие от `disable-keyguard-features`, V60). Вызов всё равно в `try/catch` → `WARN` |
| **Не** добавляем в `ProfileFieldRegistry` (профили устройств) | по образцу V60/V61: новое поле конфигурации не обязано входить в профили |
| Без ADR | альтернатива одна (переразвёртывание), отклонена; решения обратимые и локальные |

## 3. Данные (Flyway)

**Следующий свободный номер — V62** (последняя применённая — `V61__configuration_roaming_wifi.sql`,
проверено фактически). Файл
`backend/src/main/resources/db/migration/V62__configuration_organization_name.sql`:

```sql
ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS organization_name VARCHAR(255);

COMMENT ON COLUMN configurations.organization_name IS
    'Название организации (Device Owner, setOrganizationName). NULL = не задавать';
```

Правила те же, что у V59/V60/V61: колонка **nullable**, тип задан явно, имя — явным
`@Column(name = "organization_name", length = 255)` (сверка типа в `ddl-auto: validate`),
миграция аддитивная (откат кода её не требует).

## 4. Синхронизация типов

| Слой | Имя | Тип |
|---|---|---|
| DDL | `configurations.organization_name` | `character varying(255)`, nullable |
| JPA | `Configuration.organizationName` | `String`, `@Column(name = "organization_name", length = 255)` |
| DTO запрос/ответ | `ConfigurationRequest/Response.organizationName` | `String` |
| mapper → hmdm | `ServerConfigMapper` (обычный маппинг строки по имени) | — |
| контур устройства | `dto/hmdm/ServerConfig.organizationName` | `String` |
| TS | `Configuration.organizationName?: string` | — |
| Android | `json/ServerConfig.organizationName` + getter/setter | `String` |

## 5. Backend — правки по файлам

| # | Файл | Правка |
|---|---|---|
| 1 | `resources/db/migration/V62__configuration_organization_name.sql` | **новый** (см. §3) |
| 2 | `model/Configuration.java` | `@Column(name = "organization_name", length = 255) private String organizationName;` |
| 3 | `dto/ConfigurationRequest.java` | `@Size(max = 255, …) private String organizationName;` |
| 4 | `dto/ConfigurationResponse.java` | `private String organizationName;` |
| 5 | `dto/hmdm/ServerConfig.java` | `private String organizationName;` (уходит устройству) |
| 6 | `service/ConfigurationService.java` | `config.setOrganizationName(sanitizeOrganizationName(request.getOrganizationName()));` + приватный `sanitizeOrganizationName` (trim, управляющие символы удаляются, обрезка до 255, пусто → `null`) |
| 7 | `test/.../model/ConfigurationOrganizationNameSchemaTest.java` | **новый** страж-тест миграции V62 (по образцу V60/V59) |

`ConfigurationMapper` и `ServerConfigMapper` — поля совпадают по имени, MapStruct подхватит
автоматически (`unmappedTargetPolicy = ERROR` это подтвердит на сборке).

## 6. Панель (React/TS)

| Файл | Правка |
|---|---|
| `types/index.ts` | `organizationName?: string;` (в `Configuration`) |
| `pages/ConfigurationForm.tsx` | (a) дефолт `organizationName: ''`; (b) загрузка `existingConfig.organizationName || ''`; (c) `InputField` «Название организации» в карточке **«Профиль»** (рядом с «Описание»); (d) значение уходит в payload через `...formData` |

Требования `06-frontend-modern-web.md`: правка внутри одного существующего поля — отдельный
`search`/`retrieve` не требуется; `any` запрещён; серые `dark:*` не добавлять; поле через
существующий `InputField` (доступность уже обеспечена).

## 7. Android-клиент

| Файл | Правка |
|---|---|
| `json/ServerConfig.java` | поле `organizationName` + getter/setter |
| `util/Utils.java` | новый `applyOrganizationName(Context, ServerConfig)` + ядро `applyOrganizationName(Context, String)`: guard `isDeviceOwner`; trim; пусто → `null`; чтение `getOrganizationName` до/после; при совпадении — тишина; расхождение/ошибка — `WARN`; успех — `RemoteLogger` «organization name set/cleared» (без значения). Вызов из `applyEarlyNonInteractivePolicies(...)` рядом с `applyDataRoaming` |
| R8 | новых DTO нет (поле в существующем `json/ServerConfig` — keep уже действует) |

**Почему в `applyEarlyNonInteractivePolicies`.** Это неинтерактивная политика состояния; вызов
идёт и из `ConfigUpdater.updatePolicies()` (фоновая синхронизация, `uiNotifier=null`), и из
`MainActivity`/`InitialSetupActivity` — то есть применяется на любой синхронизации, а не только
при открытии приложения (`.clinerules/01-android-client.md` §1.7 п.35).

## 8. Тесты и критерии прогона

| Слой | Критерий |
|---|---|
| Backend | `.\gradlew.bat test` (JDK 21) — 0 падений; новый `ConfigurationOrganizationNameSchemaTest` |
| Панель | `npm run typecheck:all` / `lint` / `build` — 0 ошибок |
| Клиент | `:app:compileMasterReleaseJavaWithJavac`, `:app:testMasterReleaseUnitTest`, `:app:lintMasterRelease`, `:app:assembleMasterRelease` — 0 |
| Устройство `RF8N90KMN9J` | задать имя в панели → синхронизация → текст принадлежности содержит имя; очистка поля возвращает платформенную формулировку; 0 `FATAL`, 0 лишних `WARN` |

## 9. Выкатка и откат

Backend → панель → APK → устройство; бэкап исходников + теги `pre_orgname_<stamp>`; миграция
аддитивна (откат кода не требует). Порядок обязателен: сначала backend (иначе панель сохранит
поле, которого нет в DTO — оно будет проигнорировано без предупреждения).

## 10. Матрица трассируемости

| # | Требование | Реализация | Испытание | Критерий |
|---|---|---|---|---|
| O1 | Поле в «Профиль» | `ConfigurationForm` + тип | typecheck + панель | поле сохраняется/читается |
| O2 | Только Device Owner | guard `isDeviceOwner` в `Utils.applyOrganizationName` | прогон на не-DO | исключений нет |
| O3 | Обратимость | пусто ⇒ `setOrganizationName(admin, null)` | прогон | формулировка вернулась |
| O4 | Идемпотентность + проверка чтением, где доступно | `getOrganizationName` до/после (best-effort) + локальный учёт | unit/прогон | 0 лишних WARN/записей |
| O5 | Фоновая синхронизация | вызов из `updatePolicies()` | прогон офлайн-синхронизации | имя применилось без открытия UI |
| O6 | Санитизация | `sanitizeOrganizationName` | unit/прогон | мусор не сохранён |
| O7 | Без секретов в логе | только факт | ревью логов | значения нет |

## 11. Дефект, найденный прогоном на устройстве `RF8NA0A7SPB` (Android 10), и его исправление

**Симптом.** В логе клиента — `organization name not applied (SecurityException)`; политика не применялась.

**Причина (получена на устройстве, а не догадкой).** Исключение бросает **чтение**:
`SecurityException: You can not get organization name outside a managed profile.` На Android 10 платформа
**запрещает** `DevicePolicyManager.getOrganizationName(ComponentName)` вне managed profile — это ограничение
**чтения**, а не запрет `setOrganizationName` (последний для Device Owner проходит). Код читал текущее
значение **до** записи (для идемпотентности), падал на чтении и до записи не доходил. Точное сообщение
получено после добавления текста исключения в лог (первичная версия печатала только класс).

**Исправление (`Utils.applyOrganizationName`).**
- чтение вынесено в `readOrganizationName(...)` и сделано **best-effort**: недоступность чтения — не отказ
  политики, а платформенное ограничение;
- `setOrganizationName` выполняется, когда значение отличается от известного; пусто ⇒ `null` (снять);
- при недоступном чтении идемпотентность обеспечивает **локальный несекретный** учёт применённого значения
  (`SharedPreferences` `mdm_org_name`, ключ `applied`; пустая строка = «снято»);
- проверка «принято и не сохранено» — там, где чтение доступно (API 30+); `SecurityException` от записи
  ловится отдельно, сообщение идёт в `WARN` (значение — никогда).

**Проверено на `RF8NA0A7SPB` (Android 10, Device Owner):** после синхронизации `I QurityMDM: organization
name set` — **без** `WARN`; `dumpsys device_policy` → **`organizationName=Qurity`** (платформа сохранила имя;
до фикса поля не было); повторная синхронизация — **без** новых записей (кэш); 0 `FATAL`, Device Owner сохранён.

**Урок (общий).** Для Device Owner-API, у которых **чтение** может быть запрещено при разрешённой **записи**
(`getOrganizationName` на Android 10), «проверка факта чтением» **не** является безусловной: чтение —
best-effort, идемпотентность при недоступном чтении — локальным учётом. Запись в лог — только факт.
## 12. Дефект: имя не появляется на экране блокировки (`setOrganizationName` ≠ текст локскрина)

**Симптом (владелец, `RF8N90KMN9J`, 2026-12-23).** При вводе «Название организации» надпись на экране
блокировки **не меняется** (скриншот локскрина: «Этим устройством владеет организац…» — платформенная
формулировка Samsung One UI).

**Причина.** `setOrganizationName` задаёт **имя организации** (видно в `dumpsys device_policy`:
`organizationName=Qurity`), но текст **экрана блокировки** им **не** управляется. Единственный API для
текста локскрина — `DevicePolicyManager.setDeviceOwnerLockScreenInfo`, и клиент использовал его **только**
для причины MDM-блокировки (`lockMessage`), а при снятии блокировки **очищал** (`null`) — поэтому имя на
локскрине не появлялось.

**Исправление (клиент).**
- `Utils.setOwnerLockScreenInfo(Context, String)` — единая реализация DO-API (`isDeviceOwner`-guard,
  `try/catch`, локальный несекретный учёт применённого значения `mdm_org_name/lockinfo`).
- `Utils.applyOrganizationLockScreenInfo(Context, String)` — идемпотентная синхронизация «информации
  владельца» локскрина с именем организации (пусто ⇒ `null` — обратимо).
- Вызов из `Utils.applyOrganizationName(Context, ServerConfig)`: если устройство **не** MDM-заблокировано
  (`config.lock` ≠ true) — имя выводится на локскрин; при MDM-блокировке показывается причина (не перетирается).
- `MainActivity`: `syncDeviceOwnerLockScreenInfo` делегирует в `Utils`; `hideLockScreen` **восстанавливает**
  имя организации (а не `null`); удалён дублирующий `clearDeviceOwnerLockScreenInfo` и неиспользуемый импорт.

**Проверка (критерий).** Задать имя в панели → синхронизация → снимок экрана блокировки содержит имя;
очистка поля возвращает платформенную формулировку; при MDM-блокировке виден `lockMessage`, после снятия —
снова имя; 0 `FATAL`.


