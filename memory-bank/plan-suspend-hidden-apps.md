# Спецификация: флаг конфигурации `suspendHiddenApps` — «отключить, а не только скрыть»

**Версия:** 1.0 (2026-12-20) · **Тип:** внутренний Tech Spec (режим В скилла `tech-spec-writer`)
**Источник задачи:** бэклог §11.2 `memory-bank/plan-samsung-debloat.md` (решение владельца: **флаг
конфигурации**, а не чекбокс в строке приложения).
**Статус:** ✅ **реализовано, выкачено и проверено на устройстве `RF8N90KMN9J` (2026-12-20).**
Результаты и детали прогона — `memory-bank/progress.md` (раздел «Флаг «отключить, а не только скрыть»»)
и бэклог §11.2 `plan-samsung-debloat.md`. Дефект, найденный прогоном: пред-проверка установки через
`getPackageInfo` (см. §7 п.6) — исправлена в той же задаче.

---

## 1. Задача и требования

**Проблема.** Системный bloatware (Samsung Daily = `com.samsung.android.app.spage`, Bixby, Samsung
Free и др.) удалить нельзя. V57 умеет убирать его с экрана (`setApplicationHidden`), но скрытое
приложение **продолжает работать в фоне** — потребляет батарею и трафик. Отсюда задача: режим
«отключить по-настоящему» через `DevicePolicyManager.setPackagesSuspended` (API 24+; `minSdk`
клиента = 24, то есть доступно без guard-веток).

**Требования (проверяемые):**

| # | Требование | Критерий проверки |
|---|---|---|
| R1 | Флаг по умолчанию **выключен**; поведение существующих конфигураций и старых APK не меняется | `boolOrFalse` в маппере; в БД NULL ⇒ панель показывает «выкл»; клиент без поля ничего не меняет |
| R2 | При флаге **включённом**: каждое приложение с отметкой «скрыть» (`Application.hidden = true`) дополнительно приостанавливается | `dumpsys package <pkg>` → `suspended=true` **и** `hidden=true` |
| R3 | Политика **обратима**: снятие флага, снятие отметки «скрыть» или удаление приложения из конфигурации снимает приостанов | после отката `suspended=false`; в логе `Application unsuspended: <pkg>` |
| R4 | **Никогда** не приостанавливаются критичные пакеты: свой пакет, текущий HOME, текущая клавиатура, SystemUI, GSF, «Настройки», установщик, permission controller, `android` | JVM-тест: protected-пакет с `hidden=true` не попадает в набор даже при включённом флаге |
| R5 | Факт применения **проверяется чтением** (`isPackageSuspended`), расхождение → `WARN` | в логе нет молчаливого «применил, но не сработало» (урок §10/§11.8) |
| R6 | Без Device Owner / без device policy — управляемая деградация, падений нет | клиент работает, в лог `WARN` не пишется (как в `AppHideManager`) |
| R7 | Новых разрешений и секретов нет; критичные данные (данные приложения, установка) не теряются | манифест не меняется; приложение остаётся установленным |
| R8 | Панель: флаг виден и объяснён; при отсутствии поддержки в APK — честная пометка (не «тихо не работает») | UI-проверка: чекбокс + пояснение + оговорка о версии клиента |

## 2. Границы (что сознательно НЕ делаем)

1. **Не** вводим per-app переключатель «отключить» — решение владельца: один флаг конфигурации.
2. **Не** заменяем скрытие приостановом: приложение остаётся **скрытым** (иначе серая иконка
   «Приостановлено» осталась бы в лончере киоска). Флаг **добавляет** приостанов к скрытию.
3. **Не** приостанавливаем приложения без отметки «скрыть» — иначе политика неожиданно «ломала» бы
   рабочие приложения.
4. **Не** отменяем/не дублируем `setApplicationHidden` (механизм V57 не трогаем).
5. **Не** переводим существующие конфигурации на новый режим (флаг по умолчанию выключен).
6. **Не** трогаем SQLite/`DATABASE_VERSION` клиента: состояние фактически приостановленных пакетов
   хранится в обычных SharedPreferences (несекретно), как в `AppHideManager`.

## 3. Данные (Flyway)

**Следующий свободный номер — V59** (последняя применённая в проекте — `V58__fix_user_restriction_keys.sql`).
Файл: `backend/src/main/resources/db/migration/V59__configuration_suspend_hidden_apps.sql`.

```sql
-- Флаг «отключать скрытые приложения» (V59).
-- ...
ALTER TABLE configurations
    ADD COLUMN IF NOT EXISTS suspend_hidden_apps BOOLEAN;

COMMENT ON COLUMN configurations.suspend_hidden_apps IS
    'Отключать (setPackagesSuspended) приложения, отмеченные «скрыть». NULL/false — только скрывать';
```

**Почему именно так (по образцу V57, проверено на проде):**

1. Колонка **nullable `BOOLEAN`**, без `NOT NULL DEFAULT` — как `configuration_applications.hidden`
   (V57) и `configurations.kiosk_screen_on`: `NULL` = «выключено». Это же снимает риск расхождения
   типов при `ddl-auto: validate` (инциденты V47/V48 — «wrong column type … bpchar»).
2. Имя колонки задаётся **явно** в сущности (`@Column(name = "suspend_hidden_apps")`) — неявный
   вывод имени — источник дефекта «missing column» на проде (`02-server-backend.md` §6a.2.8).
3. Миграция аддитивная ⇒ **откат кода её не требует**.
4. Страж-тест на файл и сущность — §8 (`ConfigurationSuspendHiddenAppsSchemaTest`).

## 4. Синхронизация типов (DDL → JPA → DTO → hmdm → TS → Android)

| Слой | Имя | Тип | Примечание |
|---|---|---|---|
| DDL | `configurations.suspend_hidden_apps` | `BOOLEAN` (nullable) | `NULL` = выключено |
| JPA | `Configuration.suspendHiddenApps` | `Boolean` | `@Column(name = "suspend_hidden_apps")` |
| backend DTO запрос | `ConfigurationRequest.suspendHiddenApps` | `Boolean` | как `kioskScreenOn` |
| backend DTO ответ | `ConfigurationResponse.suspendHiddenApps` | `Boolean` | как `kioskScreenOn` |
| mapper | `ServerConfigMapper` | — | `@Mapping(target = "suspendHiddenApps", expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getSuspendHiddenApps()))")` |
| контур устройства | `dto/hmdm/ServerConfig.suspendHiddenApps` | `Boolean` | уходит клиенту, `false` при NULL |
| TS | `Configuration.suspendHiddenApps` | `boolean?` (`?: boolean`) | `frontend/src/types/index.ts` |
| Android | `json/ServerConfig.suspendHiddenApps` | `Boolean` | + `getSuspendHiddenApps()`, `isSuspendHiddenApps()`, `setSuspendHiddenApps()` |

Правила `03-api-contracts.md` §5 соблюдены: имена совпадают слово в слово, `null`-ность отражена
(`?: boolean`), новые поля — **опциональные**, форма маршрутов **не меняется** (диффа `api-surface.txt`
не будет: правка полей DTO, не маршрутов).

## 5. Backend — правки по файлам

| # | Файл | Правка |
|---|---|---|
| 1 | `resources/db/migration/V59__configuration_suspend_hidden_apps.sql` | **новый** файл (§3) |
| 2 | `model/Configuration.java` | рядом с `blockUnlistedApps`: `@Column(name = "suspend_hidden_apps") private Boolean suspendHiddenApps;` |
| 3 | `dto/ConfigurationRequest.java` | `private Boolean suspendHiddenApps;` (рядом с `kioskScreenOn`) |
| 4 | `dto/ConfigurationResponse.java` | `private Boolean suspendHiddenApps;` |
| 5 | `dto/hmdm/ServerConfig.java` | `private Boolean suspendHiddenApps;` |
| 6 | `mapper/ServerConfigMapper.java` | `@Mapping(target = "suspendHiddenApps", expression = "java(com.qmdm.mapper.MapperSupport.boolOrFalse(config.getSuspendHiddenApps()))")` — **обязательно** `boolOrFalse` (дефолт «выключено») |
| 7 | `service/ConfigurationService.java` | в `applyRequest(...)`: `config.setSuspendHiddenApps(request.getSuspendHiddenApps());` (рядом с `setKioskScreenOn`) |
| 8 | `service/profile/ProfileFieldRegistry.java` | `bool("suspendHiddenApps", "Отключать скрытые приложения", SECTION_KIOSK, "…", ServerConfig::getSuspendHiddenApps, ServerConfig::setSuspendHiddenApps)` — флаг **не опасный** (как `blockUnlistedApps`), доступен профилям на уровне группы |
| 9 | `test/.../model/ConfigurationSuspendHiddenAppsSchemaTest.java` | **новый** страж-тест (§8) |

**Миграции/схема:** только V59. **Маршруты:** не добавляются. **Валидация:** булев флаг — Bean
Validation не требуется (значение приходит как `true/false/null`); санитайз не нужен.

## 6. Панель (React/TS)

| Файл | Правка |
|---|---|
| `frontend/src/types/index.ts` | в интерфейс `Configuration`: `suspendHiddenApps?: boolean;` (рядом с `blockUnlistedApps`) |
| `frontend/src/pages/ConfigurationForm.tsx` | (1) начальное состояние формы: `suspendHiddenApps: false`; (2) загрузка существующей: `existingConfig.suspendHiddenApps ?? false`; (3) UI: чекбокс в разделе **«Приложения и файлы»** рядом со списком приложений |

**Текст UI (обязателен, иначе «тихо не работает» при старом APK):**

> **Отключать скрытые приложения**
> Приложения с отметкой «Скрыть» будут дополнительно **приостановлены** (`setPackagesSuspended`):
> их фоновые процессы остановятся (меньше расход батареи и трафика). Данные приложения
> сохраняются, установка не снимается. Снятие флага возвращает приложения в прежнее состояние.
> Требуется клиент, поддерживающий флаг (сборка от 2026-12-20 и новее) — на более старых APK
> приложения будут **только скрыты**.

Правила `06-frontend-modern-web.md`: перед правкой UI — `search`/`retrieve` по
`modern-web-guidance` (возможность «checkbox with description / dependent control»); `any` не
использовать; `dark:*-gray-*` не добавлять (§4.3); стиль — как у существующих чекбоксов формы
(`kioskScreenOn`, ~строка 2005).

## 7. Android-клиент

**Новые файлы:**

| Файл | Назначение |
|---|---|
| `util/AppSuspendPolicy.java` | **чистая** логика (JVM-тесты): `desiredSuspended(apps, flag, own, home, ime)` (при `flag=false` — пустое множество; при `true` — **ровно** набор скрытия, `AppHidePolicy.desiredHidden`), `toSuspend`, `toUnsuspend` |
| `test/.../util/AppSuspendPolicyTest.java` | JVM-тесты (§8) |
| `helper/AppSuspendManager.java` | Android-часть: `apply(Context, ServerConfig)` — Device Owner + `Build.VERSION.SDK_INT >= 24`, вызовы по пакету, чтение-проверка, `RemoteLogger`, состояние в `SharedPreferences` (`mdm_app_suspend` / `suspended_packages`) |

**Правки существующих файлов:**

| Файл | Правка |
|---|---|
| `json/ServerConfig.java` | поле `suspendHiddenApps` + `getSuspendHiddenApps()` + `isSuspendHiddenApps()` + `setSuspendHiddenApps()` (как `kioskScreenOn`) |
| `helper/ConfigUpdater.java` | новый приватный метод `applyAppSuspendPolicy()` (докблок + вызов `AppSuspendManager.apply(...)`), вызов в `updatePolicies()` **сразу после** `applyAppHiddenPolicy()` (строка 502) — политики независимы, порядок «сначала скрыть, затем приостановить» |

**Алгоритм `AppSuspendManager.apply` (обязательные шаги):**

1. `config == null` → выход; `!Utils.isDeviceOwner(context)` → выход **без** лога (как `AppHideManager`).
2. `desired = AppSuspendPolicy.desiredSuspended(config.getApplications(), config.isSuspendHiddenApps(), own, home, ime)` — HOME и клавиатура читаются теми же способами, что в `AppHideManager` (`Utils.getDefaultLauncher`, `Settings.Secure.DEFAULT_INPUT_METHOD`).
3. `current` — из SharedPreferences (фактически приостановленные нами).
4. `toSuspend = desired − current`, `toUnsuspend = current − desired`.
5. Пусто и там, и там → выход **без** записей в лог (идемпотентность: вызывается на каждой синхронизации).
6. Для каждого `toSuspend` состояние читается **до** вызова и **после** — `dpm.isPackageSuspended(admin, pkg)`
   (DO-API; `PackageManager` не используется: скрытый администратором пакет в `getPackageInfo` не виден —
   **дефект 2026-12-20**: `hidden=true`, `suspended=false`, ложное «not installed» для установленных пакетов):
   - `NameNotFoundException` → **пакета нет на устройстве** (пресет другого парка/модели): пропуск,
     сообщение — один раз на изменение через `helper/AppSkipReporter` (**дефект 2026-12-23**: раньше
     здесь выходило `WARN Failed to suspend application <pkg>: <pkg>` на каждой синхронизации);
   - `true` (уже приостановлен, например учёт потерян при переустановке) → восстанавливаем учёт,
     `INFO Application suspended: <pkg>`;
   - `false` → `dpm.setPackagesSuspended(admin, new String[]{pkg}, true)` и повторное чтение:
     `true` → `INFO Application suspended: <pkg>` + в учёт; `false` → `WARN Package suspend not applied
     (setPackagesSuspended): <pkg>` (молчаливый игнор платформы не должен остаться незамеченным).
7. Для каждого `toUnsuspend` — то же чтение состояния: «уже не приостановлен» и «пакета больше нет»
   (`NameNotFoundException`) **вычищаются из учёта** (`INFO Application unsuspended: <pkg>`, во втором
   случае с пометкой `(not installed)`) — иначе запись повторялась бы на каждой синхронизации; иначе
   `setPackagesSuspended(admin, {pkg}, false)` + проверка `!isPackageSuspended` → `INFO Application
   unsuspended: <pkg>`, расхождение → `WARN` (пакет остаётся в учёте — повторим).
8. Любое **прочее** исключение — `try/catch` на пакет: `WARN` с текстом исключения; сбой одного пакета
   не влияет на остальные. «Пакета нет» (`NameNotFoundException`) исключением-сбоем **не считается**
   (см. п.6/§12).
9. По завершении, **если фактически что-то изменилось** (`suspended>0` или `released>0`), — одна сводка
   `INFO App suspend policy: suspended=N, released=M[, skipped=K]` (нужна для прогона на устройстве).
   При одних только пропусках сводка **не** пишется (иначе одинаковые строки шли бы каждую синхронизацию).
10. Сохранить обновлённый учёт в SharedPreferences (`apply()`), чтобы состояние пережило перезапуск.

**R8:** новые классы вызываются напрямую (keep не нужен); DTO `json/**` уже под keep-правилом
(`01-android-client.md` §1.4.1 п.4) — иначе Jackson не прочитает поле.

**Почему вызов по одному пакету, а не массивом:** `setPackagesSuspended(admin, String[], boolean)`
— одна операция на массив: `IllegalArgumentException` (например, попытка приостановить
собственный пакет) сорвал бы **всю** пачку. Последовательность «по пакету» локализует сбой и даёт
точный лог (тот же приём, что в `AppHideManager`).

## 8. Тесты и проверки

| Слой | Что запускается | Критерий |
|---|---|---|
| Backend | `.\gradlew.bat test` (**JDK 21**: `$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'`; на JDK 25 Lombok падает) | 0 падений; новый `ConfigurationSuspendHiddenAppsSchemaTest` (2 теста: миграция идемпотентна; колонка объявлена явно) |
| Панель | `npm run typecheck:all`, `npm run lint`, `npm run build` | 0 ошибок; чанк `ConfigurationForm-*.js` |
| Клиент (JVM) | `.\gradlew.bat :app:testMasterReleaseUnitTest` | 0 падений; `AppSuspendPolicyTest` — минимум **6** тестов (см. §11) |
| Клиент (сборка) | `:app:lintMasterRelease`, `:app:assembleMasterRelease` | lint 0 ошибок; R8-релиз собирается; компоненты в `mapping.txt` на месте |
| Устройство `RF8N90KMN9J` | ручной прогон | критерии ниже — **все обязательны** |

**Критерии прогона на устройстве:**

1. Конфигурация: `suspendHiddenApps = true`; в приложения добавлены `com.samsung.android.app.spage`
   и `com.samsung.android.bixby.agent` (скрытые) + одно обычное приложение **без** отметки «скрыть».
2. `adb shell dumpsys package com.samsung.android.app.spage` → `suspended=true` **и** `hidden=true`;
   обычное приложение → `suspended=false`.
3. Лог: `Application suspended: …` ×2, сводка `App suspend policy: suspended=2, released=0`,
   **0** `WARN Package suspend not applied`.
4. Критичные пакеты не тронуты: в логе нет `com.android.systemui`, `com.google.android.gsf`,
   пакета лаунчера/клавиатуры; `dumpsys package com.android.systemui` → `suspended=false`.
5. Обратимость A (снятие отметки «скрыть») → `Application unsuspended`, `suspended=false`,
   `hidden=false`.
6. Обратимость B (флаг `false`, отметки остались) → `Application unsuspended`, `suspended=false`,
   `hidden=true` (скрытие сохранено).
7. Стенд возвращён в исходное состояние (конфигурация и отметки — как были).
8. Регрессий нет: Device Owner сохранён (`dpm list-owners`), киоск/MQTT/логи — без FATAL.
9. **Отсутствующие в конфигурации пакеты** (пресет другой модели/версии One UI, §12): строки
   `App hide skipped (not installed)` / `App suspend skipped (not installed)` — **по одному разу на
   изменение**; на следующей синхронизации тех же строк **нет**; `Failed to suspend application <pkg>:
   <pkg>` отсутствует; прочие `WARN` о приостановах — только при реальных расхождениях (R5).

## 9. Выкатка и откат

**Порядок (обязателен):** backend → панель → APK → устройство.

1. **Бэкап + теги:** бэкап исходников и `pre_suspend_<stamp>` для образов `qmdm-backend` /
   `qmdm-frontend` (правило `00-project-rules.md` §3.8).
2. **Backend:** `docker compose up -d --build backend` → пост-проверка: контейнер `healthy`,
   `Started QmdmApplication`, Flyway **V59 = `success`**, `/api/**` → `401`, панель `200`.
3. **Панель:** `docker compose up -d --build frontend` → md5 прод-чанка `ConfigurationForm-*.js`
   **совпадает** с локальной сборкой.
4. **APK:** `:app:assembleMasterRelease` → `adb install -r` на `RF8N90KMN9J` (Device Owner
   сохраняется), прогон §8.
5. **Откат:** миграция аддитивна (колонка не мешает старому коду) — достаточно вернуть образы
   `pre_suspend_*` и предыдущий APK. Если панель уже сохранила флаг, старый backend его
   проигнорирует (`FAIL_ON_UNKNOWN_PROPERTIES=false`), старый клиент — тоже (поле не читается).

## 10. Риски и открытые вопросы

| Риск | Митигация |
|---|---|
| Приостанов системного приложения ломает функцию устройства (например, зависимый сервис) | никогда-лист для критичных пакетов (R4); приостанов — осознанное действие администратора; данные и установка сохраняются; снятие флага всё возвращает |
| Старый APK на устройстве ⇒ «панель показывает, устройство не делает» | пометка в UI (нужен клиент от 2026-12-20) + требование выкатки APK в рамках задачи |
| Платформа молча не применяет приостанов | проверка `isPackageSuspended` + `WARN` (R5) |
| Кто-то ожидает «только suspend, иконка остаётся» | границы §2 п.2 — выбран «скрыть + приостановить»; смена поведения = одна строка в `AppSuspendPolicy` (отдельное решение) |
| Массовое число пакетов замедляет синхронизацию | вызовы дешёвые и только при изменениях (идемпотентность §7 п.5); при большом списке — отдельная задача (не сейчас) |

**Открытые вопросы:** нет (механизм задан владельцем; контракт — аддитивное поле).

## 11. Матрица трассируемости (требование → реализация → испытание → критерий)

| # | Требование | Реализация | Метод испытания | Критерий |
|---|---|---|---|---|
| R1 | Флаг выключен по умолчанию | V59 (nullable BOOLEAN), `boolOrFalse` в маппере, `?? false` в панели | прогон A/B + чтение БД | до включения флага `dumpsys package` → `suspended=false` у всех; поведение прежнее |
| R2 | Включённый флаг приостанавливает скрытые | `AppSuspendManager` + `AppSuspendPolicy` (клиент) | прогон на `RF8N90KMN9J` (критерий §8.2) | `suspended=true` **и** `hidden=true` для помеченных |
| R3 | Обратимость | `toUnsuspend` (разность множеств), вызов `setPackagesSuspended(false)` | прогон §8.5–8.6 | после отката `suspended=false`; скрытие сохраняется при снятии только флага |
| R4 | Критичные пакеты не приостанавливаются | `AppHidePolicy.isProtected` (никогда-лист) | `AppSuspendPolicyTest` + прогон §8.4 | protected-пакеты отсутствуют в наборе; `systemui/gsf` → `suspended=false` |
| R5 | Факт применения проверяется | `dpm.isPackageSuspended` + `WARN` при расхождении | `AppSuspendPolicyTest` (unit) + лог прогона | при `0` WARN «not applied»; при имитации расхождения (снятие флага вне клиента) → WARN в логе |
| R6 | Деградация без DO | ранние выходы в `AppSuspendManager.apply` | сборка + unit-тесты | нет падений и лишних логов при отсутствии DO |
| R7 | Новых разрешений/секретов нет | Device Owner API; `SharedPreferences` только с именами пакетов | `lintMasterRelease` + ревью манифеста | манифест не изменён; в лог/`SharedPreferences` нет секретов |
| R8 | Панель объясняет флаг и требование к клиенту | чекбокс + текст §6 | UI-проверка (браузер) | чекбокс виден, пояснение и оговорка о версии клиента присутствуют |

## 12. Дефект 2026-12-23: «пакета нет на устройстве» давало WARN на каждой синхронизации (найдено на Android 10)

**Симптом.** На `RF8NA0A7SPB` (SM-A315F, **Android 10**, Device Owner) после применения пресета де-блоата
журнал устройства на каждой синхронизации получал 4 одинаковые строки:

```
W App hide skipped (not installed): com.samsung.android.cmfa.framework
W App hide skipped (not installed): com.samsung.cmfa.AuthTouch
W Failed to suspend application com.samsung.android.cmfa.framework: com.samsung.android.cmfa.framework
W Failed to suspend application com.samsung.cmfa.AuthTouch: com.samsung.cmfa.AuthTouch
```

**Факты (проверено на устройстве и по AOSP).**

- Пакетов на устройстве **нет вообще**: `pm list packages` и `pm list packages -u` их не показывают,
  `pm path` пуст. Пресет де-блоата (`plan-samsung-debloat.md` §11.2) составляется **на парк**, а не на
  модель: `com.samsung.android.cmfa.*` есть не на каждой сборке One UI (и не на каждой версии Android).
- `WARN Failed to suspend application <pkg>: <pkg>` — это не сообщение о результате, а необработанное
  `NameNotFoundException` из `dpm.isPackageSuspended(...)` (у этого исключения `getMessage()` — имя
  пакета). AOSP подтверждает контракт: `isPackageSuspended` — «@throws NameNotFoundException if the
  package could not be found», а `setPackagesSuspended` для отсутствующего пакета ничего не бросает —
  возвращает его в массиве «статус не установлен».
- Оба сообщения повторялись **каждую** синхронизацию: набор пакетов — это состояние, а не событие,
  поэтому безусловный `WARN` превращался в постоянный шум (≈4 строки каждые 15 минут), в котором
  терялись настоящие сбои.

**Решение (реализовано в этом же изменении).**

1. `helper/AppSkipReporter` (новый) — о пропущенных (нет на устройстве) сообщается **один раз на
   изменение**; уровень `WARN` сохранён осознанно (расхождение конфигурации с моделью админ должен
   заметить, но один раз). Сравнение — чистая `AppHidePolicy.newlyReported(reported, skipped)`
   (тесты в `AppHidePolicyTest`).
2. `AppSuspendManager` — состояние читается **до** и **после** вызова: `NameNotFoundException` = «пакета
   нет» (пропуск, не сбой), `true` = «уже приостановлен» (учёт восстанавливается без лишнего вызова),
   `false` после вызова = «приняла и не применила» (`WARN`, R5). Пакет, которого больше нет,
   **вычищается** из учёта приостанова (иначе запись повторялась бы вечно).
3. `AppHideManager` — факт скрытия подтверждает платформа (`setApplicationHidden` + `isApplicationHidden`)
   вместо `getPackageInfo`: это и есть то самое ложное «not installed» из дефекта 2026-12-20; «уже скрыт»
   приводит учёт в соответствие, а не теряется.
4. Сводка `App suspend policy: suspended=…, released=…[, skipped=…]` пишется **только при фактических
   изменениях** (при одних пропусках строки нет).

**Проверка.** `:app:testMasterReleaseUnitTest` — **388/0/0** (`AppHidePolicyTest` 12, `AppSuspendPolicyTest` 8);
`lintMasterRelease` — 0 ошибок; R8-сборка ✅ (APK MD5 `65666d05a3d65ae7153c71b1a36341af`). Прогон на
`RF8NA0A7SPB`: после установки — по одному `WARN ... skipped (not installed)` на пакет (при этом строк
`Failed to suspend application` нет), на **следующей** синхронизации — **ноль** сообщений
(`Configuration updated` при этом выполнилось), Device Owner сохранён, FATAL нет. На стенде ветка
`AppHideManager` в этот прогон не выполнялась (пакеты уже в его учёте с прежней сборки) — она закрыта
unit-тестами и общим `AppSkipReporter`, проверенным suspend-веткой.





