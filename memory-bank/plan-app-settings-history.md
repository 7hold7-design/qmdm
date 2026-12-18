# План: «Настройки приложений» — срез 3 (история значений, техдолг №45.3)

**Версия:** 1.2 (2026-12-16) · **Статус:** РЕАЛИЗОВАНО И ВЫКАЧЕНО на прод (V54 применена, backend `9a607956abdc`); прогон на устройстве — см. §9.
**Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим В).
**Связано:** техдолг **№45.3** (`memory-bank/progress.md` §4); предыдущие срезы —
`memory-bank/plan-app-settings-reporting.md` (срез 1, №45.1) и `memory-bank/plan-app-settings-priority.md` (срез 2, №45.2).
**Контракт:** `.clinerules/03-api-contracts.md` §3 (R3) и §4.2 (панель), §4.8b (ретеншен).

> **Итог реализации (2026-12-16).** Сделано: миграция **V54** (+ `CREATE TABLE`/индексы/ключ ретеншена),
> сущность `model/DeviceAppSettingsHistory`, репозиторий, чистая политика `service/deviceinfo/AppSettingsHistoryPolicy`,
> сервис `service/deviceinfo/AppSettingsHistoryService`, DTO `dto/deviceinfo/AppSettingHistoryDto`, джоб
> `job/AppSettingsHistoryRetentionJob` (06:05 UTC), ретеншен-ключ `retention.app.settings.history.days` (дефолт 90),
> вызов записи в `DeviceService.processDeviceInfo` (**до** перезаписи снимка), маршрут **D18** в `DeviceController`,
> UI-таймлайн в `DeviceInfoModal`. **Отличия от первичной редакции:** политика — `diff(previous, current)`
> (параметр `now` не нужен: время берёт сервис при записи); `DeviceService` **уже** `@Transactional` на уровне
> класса — отдельная аннотация методу не потребовалась. **Проверки:** backend `compileTestJava` ✅,
> тесты `AppSettingsHistoryPolicyTest` (6) + `AppSettingsHistoryServiceTest` (4) + `DeviceAppSettingsHistorySchemaTest` (2)
> + `ApiSurfaceSnapshotTest` ✅; панель `typecheck:all`/`lint`/`build` ✅ (EXITCODE 0).

---

## 1. Задача

Срез 1 сделал канал **видимым** (устройство сообщает фактические значения → снимок в `devices.info`),
срез 2 — **управляемым** (приоритет по `lastUpdate`, ручное применение в конфигурацию).
Но обе части показывают только **текущее** значение: если приложение меняло настройку пять раз,
панель видит лишь последнее. Администратор не может ответить на вопросы
«кто/когда менял значение», «какой был прежний `proxy`», «как часто `location_update_time` уезжает»
и не может строить по этим данным аналитику/оповещения.

**Нужен журнал изменений** значений «Настроек приложений» во времени: что менялось, на что и когда.

---

## 2. Границы среза

| Входит | Не входит |
|---|---|
| Таблица `device_app_settings_history` (append-only журнал изменений, миграция **V54**) | Оповещения/алерты по изменениям (отдельный шаг, см. §3.4) |
| Чистая политика детекта изменений `AppSettingsHistoryPolicy` (+ JVM-тесты) | Отдельный транспорт/канал доставки (используется существующий R3) |
| Запись изменений в потоке R3 (`DeviceService.processDeviceInfo`) | Перенос/двусторонняя синхронизация истории |
| Ретеншен: ключ `retention.app.settings.history.days` + джоб `AppSettingsHistoryRetentionJob` | Per-config срок (нужен ли — решать при появлении задачи) |
| Read-API панели: **D18** `GET /api/devices/{deviceId}/app-settings/history` (постранично) | SSE-событие «история изменилась» (для v1 — ручное обновление/инвалидация) |
| Панель: таймлайн изменений в секции «Настройки приложений» карточки устройства | «Откатить на прежнее значение» (правка конфигурации — это D17/срез 2) |

**Схема БД меняется** (новая таблица) — единственный срез семейства №45 с Flyway-миграцией;
не аддитивное поле, поэтому соответствие модели и миграции проверяется тестом-стражем (§6).

---

## 3. Решения и альтернативы

### 3.1. Журнал = **append-only change-log**, а не «снимок раз в N минут»

Значения «Настроек приложений» меняются редко, но важно **каждое** изменение. Хранить снимок
каждого отчёта (раз в 15 мин) означало бы миллионы одинаковых строк. Пишем строку **только при
изменении** значения (или появлении/исчезновении настройки).

### 3.2. Детект изменений — **в потоке R3**, сравнением «старый снимок → новый»

`devices.info` перезаписывается при каждом отчёте, поэтому предыдущее состояние уже лежит в БД:
в `DeviceService.processDeviceInfo` доступен **старый** `device.getInfo()` (до перезаписи).
Изменения вычисляются как разность «старый снимок → новый (санитизированный)».

| Вариант | Почему отклонён |
|---|---|
| Держать «последнее известное значение» в отдельной таблице-состоянии | Дублирует данные, которые уже есть в `devices.info`; лишний слой консистентности |
| Сравнивать с последней строкой журнала (запрос на каждую настройку) | N запросов на отчёт; усложняет поток без выигрыша |

**Порядок операций критичен:** вычислить diff **до** `device.setInfo(...)`, записать строки журнала
**в той же транзакции**, что и обновление снимка (`.clinerules/02-server-backend.md` §6a.4 —
побочные эффекты не должны «отставать» от данных; и наоборот, при откате не должно оставаться
строк журнала о несохранённом снимке).

### 3.3. Ссылка на устройство — строкой (`device_number`/`device_id`), **без FK-CASCADE**

Как в `device_log`: `device_number` (номер устройства из `{number}`) + `device_id` (резолвится в UUID
`devices.id`, nullable). FK с `ON DELETE CASCADE` **не добавляем**: удаление устройства не должно
бесследно уничтожать журнал раньше срока ретеншена (ценность истории для разбора), а осиротевшие
строки убирает ретеншен.

### 3.4. Оповещения (алерты) — **следующим шагом, не в этом срезе**

Требование-источник формулирует цель «видеть изменения во времени **и** строить алерты».
Разделяем: сначала данные (журнал + просмотр), затем — реакция. Причина: алерты — это новый канал
(`Alert`/`AlertChannelService`/UI/настройки), то есть ещё 3 слоя; их нельзя вносить «мимоходом»
(`00-project-rules.md` §3.6). Состав алертов (что считать тревожным изменением, кому и как) —
предмет отдельного решения владельца.

### 3.5. Значения храним **санитизированными** (как в снимке)

В журнал попадает значение **после** `DeviceReportedSettingsPolicy.sanitize(...)` — те же лимиты
(≤1024 символа, управляющие символы вырезаны, формат `packageId`/`name`). Значение показывается в UI
**как текст** (React экранирует; `dangerouslySetInnerHTML` запрещён, `06-frontend-modern-web.md` §5.2).

---

## 4. Схема БД (миграция **V54**)

`backend/src/main/resources/db/migration/V54__device_app_settings_history.sql`:

```sql
-- Журнал изменений «Настроек приложений» (техдолг №45.3).
-- Append-only: строка пишется только при изменении/появлении/исчезновении значения.
-- Источник: снимок applicationSettings в POST /rest/public/sync/info (R3).
CREATE TABLE IF NOT EXISTS device_app_settings_history (
    id            BIGSERIAL PRIMARY KEY,
    device_number VARCHAR(128) NOT NULL,   -- {number} из URL = devices.device_id (номер устройства)
    device_id     VARCHAR(255),            -- devices.id (UUID), резолвится на сервере
    package_id    VARCHAR(255) NOT NULL,
    setting_name  VARCHAR(255) NOT NULL,
    setting_value TEXT,                    -- санитизированное значение; NULL для change_type = 'REMOVED'
    change_type   VARCHAR(16)  NOT NULL,   -- FIRST_SEEN | CHANGED | REMOVED
    reported_at   BIGINT,                  -- lastUpdate с устройства (клампится политикой)
    detected_at   TIMESTAMP    NOT NULL DEFAULT NOW()  -- «стенное» время сервера (LocalDateTime)
);

-- Основной запрос: таймлайн по конкретной настройке/устройству.
CREATE INDEX IF NOT EXISTS idx_dash_dev_key_ts
    ON device_app_settings_history (device_number, package_id, setting_name, detected_at DESC);
-- Список последних изменений устройства.
CREATE INDEX IF NOT EXISTS idx_dash_dev_ts
    ON device_app_settings_history (device_number, detected_at DESC);
-- Ретеншен (отбор по сроку).
CREATE INDEX IF NOT EXISTS idx_dash_detected
    ON device_app_settings_history (detected_at);
```

**Часовой пояс — часть контракта (`03-api-contracts.md` §1.4):** `detected_at` — `TIMESTAMP`
(`LocalDateTime`, «стенное» время сервера, БЕЗ зоны) — как `device_log.received_at` и
`push_history.created_at`. Ретеншен и сортировка работают со «стенным» временем.

> **Ловушка `@Column` (`.clinerules/02-server-backend.md` §6a.2.8).** Каждое поле сущности
> аннотируется `@Column(name = "...")` явно (не полагаться на вывод имён); строковым — `length`,
> чтобы `validate` не поймал `bpchar` vs `varchar`. Соответствие модели и миграции закрывается
> тестом-стражем (эталон `ConfigurationApnSchemaTest`).


---

## 5. Контракт (аддитивно; `api-surface.txt` перегенерируется)

### 5.1. Поле ретеншена (панель) — в существующем S8

`RetentionSettingsDto` += `appSettingsHistoryDays` (`@Min(0) @Max(3650)`, дефолт **90**);
ключ `app_settings`: **`retention.app.settings.history.days`** (миграция та же, V54).

### 5.2. Read-API панели (новый маршрут) — **D18**

| # | Метод | Путь | Запрос | Ответ | Доступ |
|---|---|---|---|---|---|
| D18 | GET | `/api/devices/{deviceId}/app-settings/history` | query `packageId` (опц.), `name` (опц.), `page` (0), `size` (50, ≤ 500) | `Page<AppSettingHistoryDto>` | GET-роль + `@PreAuthorize("hasAuthority('device:read')")` |

- `{deviceId}` — **номер устройства** (как R3/D17), не UUID.
- Сортировка: `detectedAt DESC`; `size` клампится `Math.min(Math.max(size,1),500)`.
- `packageId`/`name` — необязательные фильтры для таймлайна конкретной настройки.
- `404` — устройство не найдено; иначе `200` (пустая страница — валидный ответ).

**`AppSettingHistoryDto`** (`dto/deviceinfo/`, наружу — только DTO): `id` (Long), `deviceId`
(номер), `packageId`, `name`, `value` (String|null), `changeType`
(`FIRST_SEEN`|`CHANGED`|`REMOVED`), `reportedAt` (Long|null), `detectedAt` (ISO-8601, без зоны).

> **Значение — то же, что уже отдаётся устройству** в `ServerConfig.applicationSettings`
> (например `proxy`, `location_update_time`); пароли APN здесь не хранятся. Секретов в DTO нет.

---

## 6. Поведение по слоям

### 6.1. Backend

1. **Модель** `model/DeviceAppSettingsHistory` (`@Table(name = "device_app_settings_history")`,
   `@Data`, `@NoArgsConstructor`; каждый столбец — явный `@Column(name=...)`, `@Column(length=...)`
   для строк; `detectedAt` — `LocalDateTime`).
2. **Репозиторий** `repository/DeviceAppSettingsHistoryRepository extends JpaRepository<.., Long>`:
   - `Page<DeviceAppSettingsHistory> findByDeviceNumberOrderByDetectedAtDesc(String deviceNumber, Pageable p);`
   - `Page<..> findByDeviceNumberAndPackageIdAndNameOrderByDetectedAtDesc(...)`;
   - `int deleteByDetectedAtBefore(LocalDateTime cutoff);`
3. **Чистая политика** `service/deviceinfo/AppSettingsHistoryPolicy` (без Spring/БД, паттерн
   `DeviceReportedSettingsPolicy`):
   ```java
   List<Change> diff(List<ApplicationSetting> previous,
                     List<ApplicationSetting> current,
                     long now);
   ```
   - ключ — `<packageId>.<name>`; сравнение по `value`;
   - есть в `current`, нет в `previous` → `FIRST_SEEN`;
   - value отличается → `CHANGED`;
   - есть в `previous`, нет в `current` → `REMOVED` (value = null);
   - одинаковое значение → **строки нет** (журнал не «шумит»);
   - `Change` — неизменяемый носитель (`record`): `packageId`, `name`, `value`, `changeType`, `reportedAt`.
   - детерминированный порядок (сортировка по ключу) — для стабильных тестов.
4. **Запись** — `service/deviceinfo/AppSettingsHistoryService.recordTransitions(Device, previousSnapshot, currentSnapshot, now)`:
   `@Transactional`; маппит `Change` → сущности, `saveAll` (batch).
5. **Встраивание в поток R3** — `DeviceService.processDeviceInfo(...)`:
   - **сделать метод `@Transactional`** (сейчас без аннотации — каждый `save` идёт отдельной
     транзакцией; нужно, чтобы снимок и журнал коммитились вместе);
   - прочитать **старый** снимок: `DeviceReportedSettingsPolicy.sanitize(parse(device.getInfo()).getApplicationSettings(), now)`
     (хелпер `readReportedSnapshot` уже есть в `DeviceAppSettingsService` — вынести в общий
     `DeviceReportedSettingsPolicy.parseSnapshot(String json)` или переиспользовать);
   - `AppSettingsHistoryPolicy.diff(previous, currentAfterSanitize, now)` → `recordTransitions(...)`;
   - **строго до** `device.setInfo(...)`.
6. **Read-API** — в `DeviceController`: `GET /{deviceId}/app-settings/history` →
   `@PreAuthorize("hasAuthority('device:read')")` → `AppSettingsHistoryService.page(deviceId, packageId, name, pageable)`;
   `404`, если устройство не найдено. DTO — через mapper/фабрику.
7. **Ретеншен:**
   - `RetentionSettingsService` += ключ `KEY_APP_SETTINGS_HISTORY_DAYS = "retention.app.settings.history.days"`,
     дефолт `90`, метод `getAppSettingsHistoryDays()` + запись в `update/getSettings/describe`;
   - новый `job/AppSettingsHistoryRetentionJob` (`@Scheduled(cron = "0 5 6 * * *")` — 06:05 UTC,
     после `RefreshTokenRetentionJob` 06:00): если дней `> 0` →
     `deleteByDetectedAtBefore(LocalDateTime.now().minusDays(days))`; при фактическом удалении —
     аудит `DELETE`/`SETTING` (`details`: `scope=retention`, `deleted`).
   - Миграция V54 вставляет дефолт ключа (`INSERT ... ON CONFLICT (key) DO NOTHING`).
8. `api-surface.txt` перегенерировать (`.\gradlew.bat updateApiSnapshot`); дифф — **только добавление D18**.

### 6.2. Панель

1. `types/index.ts`: `AppSettingHistoryEntry` + `RetentionSettings.appSettingsHistoryDays`.
2. `api/appSettings.ts`: `useAppSettingHistory(deviceId, enabled)` (React Query,
   `GET /api/devices/{deviceId}/app-settings/history`).
3. `components/settings/RetentionSettingsForm.tsx`: поле «История настроек приложений» (max 3650).
4. `components/DeviceInfoModal.tsx`: в секции «Настройки приложений (с устройства)» — переключатель
   **«История изменений»**, по включении — таблица (`rt-*`, §6b `06-frontend-modern-web.md`):
   столбцы «Когда / Настройка / Значение / Тип»; значение — как **текст**; типы подписаны
   (Появилось/Изменено/Удалено). Загрузка — по `enabled`, состояние «пусто» — понятный текст.


---

## 7. Безопасность (`.clinerules/04-security-mdm.md` — наивысший приоритет)

| Риск | Мера |
|---|---|
| Недоверенный список от клиента | в журнал попадают значения **после** `DeviceReportedSettingsPolicy.sanitize` (лимиты, шаблоны, обрезка, дедупликация) |
| XSS через значение | рендер **как текст**; управляющие символы вырезаны политикой |
| Раздувание БД потоком отчётов | пишем **только изменения**; лимит 200 записей на снимок; ретеншен по сроку |
| Бесследное уничтожение истории | ретеншен пишет аудит `DELETE`/`SETTING` (`scope=retention`, `deleted`) — только при фактическом удалении |
| Произвольный ввод `packageId`/`name` в фильтре D18 | параметры — только фильтр запроса; шаблоны валидируются, значения не интерпретируются; выдача — DTO |
| Секреты | в «Настройках приложений» секретов нет; значение не логируется (в лог — только `deviceId`/`packageId`/`name`) |
| Обход прав | D18 — `device:read` (+ GET-роль по `SecurityConfig`); запись истории — только самим сервером из R3 |

---

## 8. Тесты и проверка

| Контур | Что прогоняется |
|---|---|
| Backend | новый `AppSettingsHistoryPolicyTest` (JUnit 5): FIRST_SEEN / CHANGED / REMOVED / без изменений → пусто / порядок ключей / `value` при REMOVED = null; новый `AppSettingsHistoryServiceTest` (Mockito) — `saveAll` вызывается при наличии изменений; `DeviceAppSettingsHistorySchemaTest` (страж: набор `@Column` == колонки из V54, тип `setting_value` = TEXT); `DeviceServiceTest` (при наличии) — снимок и журнал в одной транзакции; `.\gradlew.bat test`; Contract Guard с обновлённым снимком |
| Панель | `npm run typecheck:all`, `npm run lint`, `npm run build` |
| Устройство (**обязателен**, парка нет — `techContext.md` §3.0) | на `RF8N90KMN9J`: изменить настройку (плагин/тестовый APK через `Preferences.set` + `apply()`, либо правка через `setAppPreference` лаунчера) → в панели «История изменений» появляется строка; повторный отчёт без изменения → **новая строка не появляется**; удаление настройки → `REMOVED` |

> Прогон merge (срез 2) и записи истории требует клиента, реально меняющего настройку; на тестовом
> устройстве приложений, использующих SDK, нет (dex-скан), поэтому сценарий — плагин или тестовый APK.

---

## 9. Выкатка и откат

- Порядок: **backend** (миграция V54 применяется автоматически, аддитивна) → **панель** → при
  необходимости **APK** → прогон на `RF8N90KMN9J`.
- Откат: теги `qmdm-backend:pre_*` / `qmdm-frontend:pre_*` + бэкап исходников. **Миграции аддитивны** —
  откат кода их не требует (таблица останется пустой/неиспользуемой).
- Backend можно выкатить без панели (D18 просто не вызывается) и без нового APK (история пишется
  и по текущему отчёту, поскольку снимок уже приходит с клиента среза 1).

---

## 10. Матрица трассируемости

| Требование | Реализация | Метод проверки | Критерий |
|---|---|---|---|
| Видеть изменения значений во времени | `device_app_settings_history` + запись в R3 | `AppSettingsHistoryPolicyTest` + прогон на устройстве | после смены значения — новая строка `CHANGED` |
| Журнал не «шумит» одинаковыми строками | diff пишет только изменения | тот же тест | при том же значении строк **нет** |
| Первое появление и удаление фиксируются | `FIRST_SEEN` / `REMOVED` | тот же тест | типы выставлены; при `REMOVED` value = null |
| Снимок и журнал согласованы | `processDeviceInfo` `@Transactional`, diff до `setInfo` | code review + тест | откат не оставляет «висячих» строк |
| Смена формата не ломает БД | тест-страж + `ddl-auto: validate` | `DeviceAppSettingsHistorySchemaTest` | колонки/типы совпадают с V54 |
| История не растёт вечно | ретеншен `retention.app.settings.history.days` | `AppSettingsHistoryRetentionJob` + тест сервиса | старые строки удаляются; аудит есть |
| Панель показывает таймлайн | D18 + секция «История изменений» | ручная проверка | значения совпадают с фактическими |
| Форма API не сломана | аддитивный маршрут D18 | Contract Guard | тест зелёный после регенерации снимка |

---

## 11. Остаток после среза 3

1. **Оповещения по изменениям** настроек (алерты) — ✅ **реализовано в срезе 4** (`memory-bank/plan-app-settings-alerts.md`):
   тип `APP_SETTING_CHANGED`, флаг `alerts.app.settings.enabled` (по умолчанию выключен), создаются для
   `CHANGED`/`REMOVED` без передачи значения во внешний канал.
2. **Экспорт истории** (CSV-отчёт по изменениям настроек) — если потребуется.
3. **Per-config срок хранения** истории — если по парку понадобится разброс.

---

## 12. Файлы, затрагиваемые реализацией

| Слой | Файлы |
|---|---|
| БД | `db/migration/V54__device_app_settings_history.sql` (новый) |
| Backend | `model/DeviceAppSettingsHistory.java`, `repository/DeviceAppSettingsHistoryRepository.java`, `service/deviceinfo/AppSettingsHistoryPolicy.java`, `service/deviceinfo/AppSettingsHistoryService.java`, `dto/deviceinfo/AppSettingHistoryDto.java`, правки `DeviceService`, `DeviceController`, `RetentionSettingsService`, `dto/settings/RetentionSettingsDto`; новый `job/AppSettingsHistoryRetentionJob.java` |
| Тесты | `AppSettingsHistoryPolicyTest`, `AppSettingsHistoryServiceTest`, `DeviceAppSettingsHistorySchemaTest` |
| Панель | `types/index.ts`, `api/appSettings.ts`, `components/DeviceInfoModal.tsx`, `components/settings/RetentionSettingsForm.tsx` |
| Контракты/доки | `.clinerules/03-api-contracts.md` (§4.2 D18, §4.8b), `backend/api/api-surface.txt`, `memory-bank/progress.md`, `memory-bank/activeContext.md` |

