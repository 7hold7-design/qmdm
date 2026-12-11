# Tech Spec — Kill-switch второго фактора (TOTP) админ-доступа клиента (этап 1.5)

**Версия:** 1.0 · **Дата:** 2026-12-11 · **Статус:** согласовано владельцем, в реализации
**Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим В — ГОСТ не требуется)
**Основание:** `plan-totp-stepup.md` §7.1 (согласовано 2026-12-11), `adr-015-totp-stepup.md`
(§3.4 границы этапа 1, §8 прогон на устройстве), правила `00 §3.6`, `02 §4/§6a`, `03`, `04 §3/§4/§8`,
`01 §2.29`.

**Цель.** Дать администратору панели **односторонний** способ снять второй фактор с устройства
(утеря/поломка телефона с аутентификатором), не выдавая при этом второго способа **включить** его
и не перенося секрет в панель.

---

## 1. Требования (проверяемые)

| # | Требование | Критерий приёмки |
|---|---|---|
| R1 | Панель может **снять** второй фактор: флаг `adminTotpAllowed=false` в конфигурации | При следующей синхронизации клиент вызывает `AdminTotpManager.disable()`: prefs `…secure.admin.totp` очищены, Keystore-ключ `qmdm_admin_totp_*` удалён, лог `Admin TOTP: disabled by server flag` |
| R2 | Панель **не может включить** второй фактор этим флагом | `adminTotpAllowed=true` (дефолт) не создаёт секрет и не включает проверку кода: `AdminTotpManager.isEnabled()==false` остаётся false |
| R3 | Отсутствующее значение = «не мешать» | Новая конфигурация без поля, старый APK/панель и запись в БД с `NULL` → устройство получает `true`; снятия не происходит |
| R4 | Дефолт БД сохраняет текущее поведение | `NOT NULL DEFAULT TRUE`: у всех существующих конфигураций снятия не происходит |
| R5 | Секрет не покидает устройство | В панели/БД/логах панели нет значений секрета, кода восстановления и их хешей; в аудите — только имя конфигурации |
| R6 | Операция аудируется | Сервер: `UPDATE`/`CONFIGURATION` (существующая точка). Устройство: событие в `RemoteLogger` |
| R7 | Односторонность | Клиент снимает второй фактор **только** по флагу `false`; обратного прохода (включение по флагу `true`) в коде нет |
| R8 | Форма API не меняется | `api-surface.txt` **без диффа** (добавляются поля DTO, маршруты не затрагиваются) |

**Вне границ (этап 2):** 2FA входа в веб-панель (`adr-016`, `plan-panel-totp-2fa.md`), панельный
просмотр состояния TOTP устройства (§7.3.2), скрытие Base32 до «показать» (§7.3.3).

---

## 2. Изменения по слоям (порядок выкатки: БД → backend → панель → APK → устройство)

### 2.1. БД — Flyway `V46__configuration_admin_totp_allowed.sql`

Эталон стиля — `V40__configuration_block_unlisted_apps.sql` (аддитивно, `IF NOT EXISTS`, COMMENT).

```sql
ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS admin_totp_allowed BOOLEAN NOT NULL DEFAULT TRUE;

COMMENT ON COLUMN configurations.admin_totp_allowed IS
    'Разрешить второй фактор (TOTP) админ-доступа клиента. FALSE — клиент снимает TOTP при синхронизации. TRUE — не мешать (текущее поведение)';
```

Почему `DEFAULT TRUE`, а не `FALSE` (как в V40): у V40 флаг **запрещает** (дефолт «не запрещать»),
здесь флаг **разрешает** — «не мешать» = `TRUE`. Иначе существующие конфигурации молча получили бы
«снять второй фактор».

### 2.2. Backend (6 точек + 1 хелпер)

| Файл | Изменение |
|---|---|
| `mapper/MapperSupport.java` | **новое**: `public static boolean boolOrTrue(Boolean value) { return value == null || value; }` — `null` трактуется как `true` (контур устройства) |
| `dto/ConfigurationRequest.java` | поле `private Boolean adminTotpAllowed;` (опционально; `null` = дефолт) |
| `dto/ConfigurationResponse.java` | поле `private Boolean adminTotpAllowed;` |
| `model/Configuration.java` | `@Column(name = "admin_totp_allowed") private Boolean adminTotpAllowed;` — **имя колонки явно** (`02-server-backend.md` §6a.2.8) |
| `service/ConfigurationService.java` | `config.setAdminTotpAllowed(request.getAdminTotpAllowed() == null ? Boolean.TRUE : request.getAdminTotpAllowed());` |
| `mapper/ServerConfigMapper.java` | `@Mapping(target="adminTotpAllowed", expression="java(com.qmdm.mapper.MapperSupport.boolOrTrue(config.getAdminTotpAllowed()))")` |
| `dto/hmdm/ServerConfig.java` | поле `private Boolean adminTotpAllowed;` (контур устройства) |

Аудит: новых точек не требуется — правка конфигурации уже пишет `UPDATE`/`CONFIGURATION`
(`ConfigurationController`, `details` = только имя).

**Тесты backend** (`backend/src/test/java/com/qmdm/…`):
- `ConfigurationAdminTotpFlagTest` — `null` → `TRUE`; `false` сохраняется;
- `MapperSupportTest` (расширение) — `boolOrTrue(null)==true`, `boolOrTrue(false)==false`;
- `ServerConfigMapperAdminTotpTest` — конфигурация с `adminTotpAllowed = null` → контур устройства
  получает `true` (**R3** — самый опасный случай);
- тест-страж схемы (в духе §6a.2.8): читает `V46__*.sql` из classpath, сверяет имя колонки с
  `@Column` сущности (БД не нужна).

### 2.3. Панель (React + TS)

| Файл | Изменение |
|---|---|
| `frontend/src/types/index.ts` | `adminTotpAllowed?: boolean;` в типе `Configuration` (рядом с `blockUnlistedApps`, ~стр. 322) |
| `pages/ConfigurationForm.tsx` | дефолт формы `adminTotpAllowed: true` (~стр. 313); загрузка `existingConfig.adminTotpAllowed ?? true` (~стр. 469); чекбокс «Разрешить второй фактор (TOTP)» в карточке безопасности/киоска (~стр. 1089) |

Формулировка в UI (обязательна): **«Снятие второго фактора действует при следующей синхронизации
(до 15 минут). Включить второй фактор из панели нельзя — он настраивается на самом устройстве»**.
Типы — строго без `any`, синхронно с Java DTO (`06 §4`); тёмная тема — только серые токены (`06 §4.3`).

### 2.4. Android-клиент

| Файл | Изменение |
|---|---|
| `launcher/json/ServerConfig.java` | поле `private boolean adminTotpAllowed = true;` + getter/setter (**инициализация `true`** — при отсутствии поля в JSON Jackson не перезапишет; иначе старый сервер молча снял бы второй фактор) |
| `launcher/helper/ConfigUpdater.java` → `updatePolicies()` | `if (!config.isAdminTotpAllowed()) { AdminTotpManager.disable(this); AdminTotpManager.logEvent(this, "disabled by server flag"); }` — при `true` **никаких действий** |

Клиентские тесты (`app/src/test/java/kz/qurity/mdm/launcher/**`, JUnit 5):
- `ServerConfigAdminTotpTest` — Jackson: JSON **без** поля → `true`; `"adminTotpAllowed": false` → `false` (**R3**);
- факт отсутствия значений секрета/кода в логах — предмет ревью (правило §1.2 `04`), тестом не заменяется.

R8: поле и аксессоры DTO в `launcher/json/**` — уже под `-keep` (§1.4.1 п. 4); новых правил **не нужно**.

---

## 3. Контракты

Форма маршрутов не меняется: добавляются **поля** DTO. `api-surface.txt` — **без диффа**;
`POST/PUT /api/configurations` и `GET /rest/public/sync/configuration/{number}` сохраняют методы, пути,
авторизацию и типы возврата.

| Контур | Где | Поле | Тип | Дефолт |
|---|---|---|---|---|
| Панель | `ConfigurationRequest` / `ConfigurationResponse` | `adminTotpAllowed` | `Boolean` | `null` → `TRUE` в БД |
| Устройство | `dto/hmdm/ServerConfig` | `adminTotpAllowed` | `Boolean` → `boolean` | `null` → `true` |
| Клиент | `launcher/json/ServerConfig` | `adminTotpAllowed` | `boolean` | поле инициализировано `true` |

Реестр — `.clinerules/03-api-contracts.md` §4.3 (поле в плоском списке конфигурации + примечание
«только снятие»).

---

## 4. Инварианты безопасности

1. **Односторонность.** Панель только снимает (`false`); `true` второй фактор не включает — секрет
   рождается только на устройстве (`adr-015` §3.3). Панель не становится раздатчиком факторов.
2. **Секретов в панели нет.** Ни секрет, ни код восстановления, ни их хеши в панель не попадают
   (`04 §1.2`, §4). Флаг — политика, а не секрет.
3. **«Снять 2FA» не добавляет новых прав.** Панель уже управляет устройством (`wipe`, `reboot`,
   `lock`), поэтому модель доверия не расширяется — но действие обязано быть **явным и аудируемым** (`04 §3`).
4. **Безопасный дефолт во всех трёх слоях:** БД `TRUE`, mapper `null → true`, клиент `absent → true`.
   Единственный путь к снятию — явное `false` в конфигурации.
5. **Снятие приходит синхронизацией** (≤15 мин; при срочности — push `UPDATE_CONFIGURATION`) и
   срабатывает до ввода пароля: вход всегда остаётся доступен по паролю, TOTP — второй шаг.

---

## 5. Матрица трассируемости

| Требование | Реализация | Метод испытаний | Критерий |
|---|---|---|---|
| R1 | V46 + mapper + клиентский `updatePolicies` | прогон на `RF8N90KMN9J`: флаг off → синхронизация | лог `Admin TOTP: disabled by server flag`, prefs без `totp_enabled`, вход только по паролю |
| R2 | клиент: только ветка снятия | прогон: флаг on при включённом TOTP | `isEnabled()` = true, код запрашивается, лога снятия нет |
| R3 | `MapperSupport.boolOrTrue` + инициализация поля в клиенте | `ServerConfigMapperAdminTotpTest`, `ServerConfigAdminTotpTest` | `null`/отсутствие поля → `true` |
| R4 | `DEFAULT TRUE` в V46 | SQL-ревью + тест-страж колонки | существующие конфигурации: `admin_totp_allowed = TRUE` |
| R5 | ни одного поля секрета в DTO | ревью DTO + аудит-записи | в `ConfigurationRequest/Response`, `ServerConfig` — только булево |
| R6 | `AuditService` (существующая точка) + `RemoteLogger` | прогон + `/api/audit` | запись `UPDATE`/`CONFIGURATION` с именем конфигурации |
| R7 | код-ревью клиентской ветки | ревью + прогон | нет пути «включить по true» |
| R8 | поля DTO, маршруты те же | `.\gradlew.bat test` (Contract Guard) | `api-surface.txt` без диффа |

---

## 6. Команды проверки

```powershell
cd backend;    .\gradlew.bat test
cd frontend;   npm run typecheck:all; npm run lint; npm run build
cd qurity-mdm-android; .\gradlew.bat :app:testMasterReleaseUnitTest; .\gradlew.bat :app:lintMasterRelease; .\gradlew.bat :app:assembleMasterRelease
```

## 7. План выкатки и откат

1. Backend: `docker compose up -d --build backend` (миграция аддитивна, применяется сама).
2. Панель: `docker compose up -d --build frontend`.
3. Клиент: `adb install -r <apk>` (Device Owner сохраняется), затем сценарии R1/R2 на `RF8N90KMN9J`.
4. **Откат:** вернуть предыдущий образ/APK; миграцию не откатывать (колонка с дефолтом безвредна).
   Панель старой версии поле не шлёт → дефолт `TRUE` → снятия нет.

## 8. Открытые вопросы

1. Панельный **просмотр** состояния TOTP устройства (информационно, §7.3.2 плана) — требует отчёта
   устройства и отдельного поля; в эту спецификацию не входит.
2. Срок «≤15 минут» при снятии: оставить обычную синхронизацию или отправлять push
   `UPDATE_CONFIGURATION` автоматически при сохранении конфигурации с `false` (влияет на текст в UI).

---

## 9. Итог реализации (2026-12-11)

**Код готов во всех четырёх слоях.** Изменённые/созданные файлы:

| Слой | Файлы |
|---|---|
| БД | `V46__configuration_admin_totp_allowed.sql` (новый) |
| Backend | `mapper/MapperSupport` (`boolOrTrue`), `dto/ConfigurationRequest`, `dto/ConfigurationResponse`, `model/Configuration` (`@Column(name="admin_totp_allowed")`), `service/ConfigurationService`, `mapper/ServerConfigMapper`, `dto/hmdm/ServerConfig` |
| Тесты backend | `model/ConfigurationAdminTotpSchemaTest` (миграция + явная колонка), `mapper/MapperSupportAdminTotpTest` (null → true) |
| Панель | `types/index.ts` (`adminTotpAllowed?`), `pages/ConfigurationForm.tsx` (дефолт `true`, загрузка `?? true`, тумблер с пояснением) |
| Клиент | `json/ServerConfig` (поле `= true` + аксессоры), `helper/ConfigUpdater.applyAdminTotpPolicy()` из `updatePolicies()` |
| Тесты клиента | `json/ServerConfigAdminTotpTest` (JUnit 4 + Jackson: отсутствие поля → true; `false` → снятие) |

**Результаты проверок (фактические):**
- backend: `.\gradlew.bat test` → **BUILD SUCCESSFUL** (включая `ApiSurfaceSnapshotTest` — Contract Guard:
  `api-surface.txt` без диффа ✔);
- клиент: `:app:testMasterReleaseUnitTest` → **BUILD SUCCESSFUL**; `:app:lintMasterRelease` +
  `:app:assembleMasterRelease` → **BUILD SUCCESSFUL** (R8 + lint, `app-master-release.apk`);
  APK установлен на `RF8N90KMN9J` (Device Owner сохранён);
- панель: `npm run typecheck:all` → без ошибок; `npm run lint` + `npm run build` → успешно.

**Осталось (задача НЕ закрыта):**
1. **Выкатка на прод** (`hmdm.qrity.kz`) — из этой сессии невозможна: Docker-демон на машине не
   запущен. Команды:
   `docker compose up -d --build backend` → `docker compose up -d --build frontend`
   (миграция V46 применится сама; порядок важен: backend → панель).
2. **Прогон на устройстве** (после выкатки backend): выключить тумблер в карточке конфигурации →
   синхронизация → ожидаемая запись `Admin TOTP: disabled by server flag`, вход только по паролю;
   затем включить тумблер обратно → второй фактор **не** включается (R2).


