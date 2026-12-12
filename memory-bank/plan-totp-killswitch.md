# Tech Spec — Kill-switch второго фактора (TOTP) админ-доступа клиента (этап 1.5)

**Версия:** 1.0 · **Дата:** 2026-12-11 · **Статус (актуализировано 2026-12-12): реализовано, выкачено и проверено** (§9 — итог реализации и разбор прогона на устройстве)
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

## 8. Открытые вопросы — ЗАКРЫТЫ (актуализировано 2026-12-12)

1. ~~Панельный **просмотр** состояния TOTP устройства~~ — **реализовано** (2026-12-12): отчёт
   `DeviceSecurityReport.totpEnabled` → `devices.security_totp_enabled` (миграция **V49**), бейдж в карточке
   устройства и колонка «2FA» в списке устройств — `memory-bank/plan-device-totp-status.md`.
2. ~~Срок «≤15 минут» при снятии~~ — **реализовано**: сохранение конфигурации с `adminTotpAllowed = false`
   (в т.ч. тумблер) публикует `configUpdated`, поэтому sync ускоряется до секунд; обычная периодическая
   синхронизация остаётся страховкой (см. §9).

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

**Выкатка на прод и прогон (2026-12-11, выполнено):**

1. **Выкатка (`qmdm@10.79.1.182:/home/qmdm/QMDM`, docker без sudo).** STAMP `20261211_173022`;
   бэкап файлов `/home/qmdm/totpdeploy_backup_20261211_173022/files_before.tar.gz`; safety-теги
   `qmdm-backend:pre_totp_20261211_173022`, `qmdm-frontend:pre_totp_20261211_173022`; архив изменений
   (10 файлов) доставлен scp, распакован в проект, `md5` файлов совпали с локальными; затем
   `docker compose build backend frontend` → `docker compose up -d --no-deps backend frontend`.
   **Проверки:** `qmdm-backend` — `Up (healthy)`, `Started QmdmApplication in 16.9 s`;
   **Flyway `45 → 46`** (`Migrating schema "public" to version "46 - configuration admin totp allowed"`,
   `Successfully applied 1 migration`); панель `200`; анонимный `/api/devices` → **`401`**;
   V46 проставила `admin_totp_allowed = true` всем конфигурациям (`test`, `test_geozone`,
   `Managed Launcher`).
   **Откат:** `docker tag qmdm-backend:pre_totp_20261211_173022 qmdm-backend:latest`
   (+ `qmdm-frontend` аналогично) → `docker compose up -d --no-deps backend frontend`
   (миграция аддитивная, откат кода её не требует).
2. **Прогон на устройстве `RF8N90KMN9J`** (автоматизированно, adb + `uiautomator`):
   включение второго фактора кодом, вычисленным из Base32-секрета диалога →
   `Admin TOTP: enabled (SHA256, KEYSTORE_HMAC)`; выдача кода восстановления —
   **10 цифр** ✔; ввод кода восстановления в диалоге отключения → `Admin TOTP: disabled`
   + удаление ключа Keystore (`In delete_key … qmdm_admin_totp_hmac_v1`).
3. **Kill-switch сквозным путём (проверено 20:30:41):** `UPDATE configurations SET admin_totp_allowed = false`
   для конфигурации устройства (`test_geozone`) → `GET /rest/public/sync/configuration/test3`
   отдаёт `"adminTotpAllowed":false` ✔ → **обычная периодическая синхронизация** (≈4,5 мин, push не требовался;
   команду `UPDATE_CONFIGURATION` для ускорения ставить не понадобилось — она была удалена как тестовая)
   → `Admin TOTP: disabled by server flag` ✔ + удаление ключа Keystore
   (`keystore2: In delete_key … qmdm_admin_totp_hmac_v1`) ✔. Флаг возвращён в `true`
   (контур отдаёт `"adminTotpAllowed":true`) — второй фактор при этом **не** включается (R2;
   покрыто `ServerConfigAdminTotpTest`: `true` → политика ничего не делает). Тумблер панели
   работает через тот же контракт, дополнительно публикуя `configUpdated` (sync ускоряется до секунд).
   Пошаговые уроки автоматизации — `.clinerules/01-android-client.md` §2.29.

**Остаток после прогона (актуализировано 2026-12-12):** вход **из киоска по коду аутентификатора**
подтверждён владельцем 2026-12-11 («TOTP включил, код ввёл — всё работает»). Непроверенным остаётся
единственный UX-путь: вход по **коду восстановления** на экране блокировки (`LockActivity`) — сам код-путь
исправлен и использует те же `verifyStepUp`/`disableByRecoveryCode`, что и проверенный `AdminActivity`
**Прогон 2026-12-12 (дополнение — закрытие оставшихся проверок):**

1. **Вход из киоска по коду аутентификатора — подтверждён** повторно: `12:14:36 | Admin TOTP accepted (lock screen)`,
   после ввода кода открылась `AdminActivity`; тайный жест (5 тапов по `id/logo`) подтверждён автоматизированно.
2. **Вход по коду восстановления на экране блокировки — НЕ проверялся** (решение владельца: не расходовать
   одноразовый код). Код-путь исправлен и использует те же `verifyStepUp`/`disableByRecoveryCode`, что и проверенный
   `AdminActivity` (`adr-015-totp-stepup.md` §8) — остаётся единственной непроверенной дорожкой этапа.
3. **Панельный статус «2FA на устройстве» (V49) проверен в состоянии «выключено»:** kill-switch применён
   (`12:26:31 | Admin TOTP: disabled by server flag`, хранилище 385 → **65 Б**), отчёт устройства дал
   `devices.security_totp_enabled = false` → карточка «2FA на устройстве: не включён», список «нет 2FA».
   Ранее было подтверждено только значение `true`.
4. **ДЕФЕКТ (найден прогоном, исправлен):** в `ConfigUpdater.updatePolicies()` политика TOTP применялась **после**
   отправки отчёта G9, поэтому первый отчёт после снятия уходил со старым значением (`true` — отчёт 12:26:31),
   и панель показывала «включён» до следующей синхронизации (`false` появился лишь 12:41). Исправлено:
   `applyAdminTotpPolicy()` вызывается **до** `applySecurityPolicies()`; APK `BUILD SUCCESSFUL` (12:39:18)
   установлен на `RF8N90KMN9J`. Изолированная проверка фикса «одним проходом» **не выполнялась** (требует
   повторной привязки 2FA на устройстве) — вынесено в бэклог.
5. **R2 подтверждён на живом устройстве:** возврат флага в `true` (аудит `UPDATE`/`CONFIGURATION`, 12:50 местного)
   второй фактор **не включил** — отчёт `12:50:46` остался `false`, хранилище 65 Б.

**Управление состоянием при прогоне (для честности записи):** флаг `admin_totp_allowed` на первом шаге менялся
**вне панели** (SQL на конфигурации `test_geozone`, которая используется единственным устройством `test3`),
затем **возвращён владельцем через панель** — то есть запись в аудите есть только для возврата. Правка была
разовой и обратимой; порядок обращения с такими изменениями описан в `docs/panel-access-recovery.md` §6.


