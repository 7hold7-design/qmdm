# План: «Настройки приложений» — срез 4 (оповещения по изменениям, №45.3-алерты)

**Версия:** 1.1 (2026-12-16) · **Статус:** РЕАЛИЗОВАНО И ВЫКАЧЕНО на прод (2026-12-16, backend `9a607956abdc`/frontend `6e665d14fc2c`); прогон на устройстве — §7.
**Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим В).
**Связано:** техдолг **№45.3** (`memory-bank/plan-app-settings-history.md`, срез 3) — «и строить по ним алерты».
**Контракт:** `.clinerules/03-api-contracts.md` §4.8 (S3/S4 настройки оповещений), §4.9 (алерты).

> **Итог реализации (2026-12-16).** Новый тип `Alert.TYPE_APP_SETTING_CHANGED`; `AlertSettingsDto.appSettingsEnabled`
> + `AlertSettingsService` (`KEY_APP_SETTINGS_ENABLED`, `isAppSettingsEnabled`, getSettings/update/describe);
> `AppSettingsHistoryPolicy` += `Change.previousValue` и `alertable(...)`; `AppSettingsHistoryService` +=
> создание оповещений (cap 20, без значения настройки); `AlertChannelService.buildSubject` тип-aware.
> Панель: метка типа, опция фильтра, чекбокс. **Миграции нет** (отсутствие ключа = false). Тесты
> `AppSettingsHistoryPolicyTest` (9/9), `AppSettingsHistoryServiceTest` (8/8); полный backend `test` — **761 тест,
> 0 падений**; панель `typecheck:all`/`lint`/`build` ✅. Маршруты не менялись (`api-surface.txt` без диффа).

---

## 1. Задача

Срез 3 (`plan-app-settings-history.md`) дал **журнал** изменений «Настроек приложений». Требование-источник
(техдолг №45.3) формулирует цель «видеть изменения во времени **и строить по ним алерты**». Нужен
**канал реакции**: администратор узнаёт об изменении настройки, не открывая панель.

---

## 2. Границы среза

| Входит | Не входит |
|---|---|
| Новый тип оповещения `APP_SETTING_CHANGED` (переиспользует таблицу `alerts`, `AlertService`, SSE `alert.created`, каналы webhook/e-mail) | Новые каналы доставки (Slack-специфичные, Telegram и т.п.) |
| Флаг `alerts.app.settings.enabled` (по умолчанию **выключено**) + поле в форме «Настройки → Оповещения» | Включение по умолчанию (избегаем «шторма» на проде) |
| Создание оповещений при переходах журнала `CHANGED` / `REMOVED` | Оповещения на `FIRST_SEEN` (это «базовая линия», не изменение) |
| Ограничение числа оповещений на один отчёт (`MAX_ALERTS_PER_REPORT = 20`) | Дедупликация/cooldown по ключу настройки (пока не требуется: изменения редки) |
| Подписи типа в панели (фильтр + журнал) | Отдельный раздел UI под «события настроек» |
| Тип-aware заголовок e-mail (сейчас только «вход/выход из зоны») | Изменение форматов webhook-тела (плоский JSON уже без секретов) |

---

## 3. Решения и альтернативы

### 3.1. Переиспользуем существующий контур алертов

`Alert.type` — свободная строка (модель это допускает прямо: «тип вынесен в строку, чтобы добавлять
новые источники оповещений»). Новый тип = константа + создание через `AlertService.create(...)`, который
уже даёт: запись в `alerts`, SSE `alert.created` (панель обновляет журнал и бейдж), внешние каналы
(webhook/e-mail) **после коммита**. Отдельная таблица/маршрут **не нужны** (форма API не меняется —
`api-surface.txt` без диффа).

### 3.2. Только `CHANGED` и `REMOVED`, значения в сообщении **не передаются**

- `FIRST_SEEN` — появление настройки при первом отчёте; это не «изменение», а базовый снимок → оповещения нет.
- Значение настройки в текст оповещения **не попадает**: алерты уходят во **внешний** канал (webhook/почта),
  а сообщение содержит лишь `packageId`/`name` и тип перехода. Полные значения видны в панели (история, §4.2 D18).

### 3.3. По умолчанию — выключено; ограничение объёма

На новом контуре включение «само собой» дало бы поток оповещений на каждое изменение приложения. Поэтому
флаг по умолчанию `false` (включает администратор) и на один отчёт — не более `MAX_ALERTS_PER_REPORT`
оповещений (защита от «шторма» от сбойного/подделанного клиента, `04-security-mdm.md` §2).

---

## 4. Контракт (аддитивно; форма маршрутов не меняется)

| Где | Изменение |
|---|---|
| `GET/PUT /api/settings/alerts` (S3/S4) | `AlertSettingsDto` += `appSettingsEnabled` (Boolean, дефолт `false`) |
| `GET /api/alerts` (AL1) | новое значение `type` = `APP_SETTING_CHANGED` в существующем поле |
| SSE `alert.created` | без изменений (тот же тип события, новый `meta.alertType`) |

`{packageId}.{name}` в сообщении обрезано политикой снимка (≤255/≤64), `message` ≤512 — вписывается.

---

## 5. Поведение по слоям

### 5.1. Backend

1. `model/Alert` += `TYPE_APP_SETTING_CHANGED = "APP_SETTING_CHANGED"`.
2. `dto/settings/AlertSettingsDto` += `appSettingsEnabled` (Boolean, дефолт `false`).
3. `service/AlertSettingsService`:
   - ключ `KEY_APP_SETTINGS_ENABLED = "alerts.app.settings.enabled"`;
   - `getSettings()`/`update()`/`describe()` — новое поле; быстрый путь `isAppSettingsEnabled()`.
   - **Миграция не нужна:** отсутствие ключа = `false` (безопасный дефолт); ключ создаётся при сохранении формы.
4. `service/deviceinfo/AppSettingsHistoryPolicy`:
   - `Change` += `previousValue` (для сообщения/будущих нужд, не персистится);
   - `alertable(List<Change>)` — отбор переходов `CHANGED`/`REMOVED`.
5. `service/deviceinfo/AppSettingsHistoryService`:
   - зависимости `AlertSettingsService` + `AlertService`;
   - после записи строк журнала — если `alertSettingsService.isAppSettingsEnabled()`, создать оповещения
     (`AlertService.create`) по `alertable(changes)` с ограничением `MAX_ALERTS_PER_REPORT`. В одной транзакции
     с журналом (снимок/журнал/оповещение коммитятся вместе).
6. `service/alert/AlertChannelService.buildSubject` — тип-aware заголовок письма для `APP_SETTING_CHANGED`.

### 5.2. Панель

1. `types/index.ts`: `AlertSettings.appSettingsEnabled: boolean`.
2. `components/settings/AlertSettingsForm.tsx`: чекбокс «Оповещать об изменениях настроек приложений».
3. `components/alerts/alertLabels.ts`: `APP_SETTING_CHANGED: 'Изменение настройки приложения'`.
4. `pages/Alerts.tsx`: опция фильтра «Тип» — «Изменение настройки приложения».

---

## 6. Безопасность (`.clinerules/04-security-mdm.md`)

| Риск | Мера |
|---|---|
| «Шторм» оповещений от сбойного/подделанного клиента | флаг по умолчанию **выключен** + `MAX_ALERTS_PER_REPORT = 20` |
| Утечка значения настройки во внешний канал | значение **не** включается в `message`/тело webhook/письмо |
| Оповещения из недоверенного ввода | значения уже санитизированы; в сообщении — только ключ |
| Право менять флаг | `PUT /api/settings/alerts` — только `ROLE_ADMIN` (без изменений) |
| Бесследность | факт создания виден в журнале `alerts`; аудит настроек — `UPDATE`/`SETTING` |

---

## 7. Тесты и проверка

| Контур | Что прогоняется |
|---|---|
| Backend | `AppSettingsHistoryServiceTest`: флаг включён + `CHANGED` → `AlertService.create` вызван (тип `APP_SETTING_CHANGED`, значения в `message` нет); флаг выключен → не вызван; `FIRST_SEEN` → не вызван. `AppSettingsHistoryPolicyTest`: `alertable`/`previousValue`. `.\gradlew.bat test` |
| Панель | `npm run typecheck:all`, `lint`, `build` |
| Устройство (**обязателен**) | флаг включён → изменить настройку → строка «Изменение настройки приложения» в «Оповещениях», бейдж +1; выключить → новых нет |

---

## 8. Выкатка и откат

- Порядок: **backend** (миграций нет) → **панель** → прогон на `RF8N90KMN9J`.
- Откат: теги `pre_*` + бэкап исходников; БД не меняется.
- Флаг по умолчанию выключен ⇒ выкатка **не меняет поведение** контура, пока администратор его не включит.

---

## 9. Матрица трассируемости

| Требование | Реализация | Метод проверки | Критерий |
|---|---|---|---|
| Админ узнаёт об изменении настройки | `AlertService.create` из `AppSettingsHistoryService` | Mockito-тест + прогон | оповещение создано при `CHANGED` |
| Нет «шума» на базовый снимок | только `CHANGED`/`REMOVED` | policy-тест `alertable` + service-тест | `FIRST_SEEN` оповещения не даёт |
| Нет значения во внешних каналах | сообщение без `value` | service-тест | строки значения в `message` нет |
| Ограничение объёма | `MAX_ALERTS_PER_REPORT` | service-тест | создано ≤ лимита |
| Управляемость | `alerts.app.settings.enabled` (дефолт false) | тест флага + UI | выключено ⇒ оповещений нет |
| Форма API не сломана | аддитивные поля/DTO, маршруты не менялись | Contract Guard | `ApiSurfaceSnapshotTest` зелёный |

