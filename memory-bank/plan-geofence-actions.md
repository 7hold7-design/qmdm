# План реализации: действия при входе/выходе из геозоны (geofence actions)

> **Статус:** согласован владельцем (2026-11-24), **не реализован** — ожидает отдельного запуска.
> Решение владельца по опасным действиям: **компромисс** (ADMIN + флаг зоны + гистерезис + аудит).
> **Область:** backend (`Geofence`, `GeofenceDto`, миграция, `GeofenceMonitorService`,
> `GeofenceActionPolicy`/`GeofenceActionExecutor`), панель (`GeofenceFormModal.tsx`).
> **Android-клиент изменений НЕ требует** (действия транслируются в уже поддерживаемые push-типы).
> **Связанные документы:** `04-security-mdm.md` (§3, §3.2, §6, §7), `02-server-backend.md`
> (§1 слои, §4 Flyway, §6a DTO/JPA), `03-api-contracts.md` (§4.9 геозоны/оповещения),
> `06-frontend-modern-web.md` (§2), `competitive-analysis.md` (G5).

---

## 1. Задача

При **пересечении границы** геозоны (вход/выход) применять заданные администратором **действия**:
назначить другую конфигурацию, отправить команду, заблокировать/разблокировать экран,
включить/выключить режим киоска, отправить push-сообщение.

---

## 2. Контекст «as-is» (проверено по коду 2026-11-24)

Механика геозон **уже реализована** (B2) — строится не с нуля, а добавляется слой «действий».

| Что | Где (проверено) | Примечание |
|---|---|---|
| Логика перехода | `service/GeofenceMonitorService.applyZone()` | на **переход** создаёт `Alert` + пишет состояние; **первый замер событие не даёт** |
| Состояние «внутри/снаружи» | `model/GeofenceDeviceState` (`inside`, `lastTs`), уникальность `ux_geofence_device_state` | защита от повторов на одной стороне |
| Точка входа | `LocationService.evaluateGeofences()` — по **последней точке пачки**, в `try/catch` | сбой оценки не ломает приём координат |
| Страховка (джоб) | `job/GeofenceMonitorJob` → `GeofenceMonitorService.evaluateAll()` | проход по последней сохранённой точке |
| Оповещение | `AlertService.create()` | сохранение + SSE `alert.created` + внешние каналы **после коммита** (`dispatchAfterCommit`) |
| Схема | `V27__create_geofences_and_alerts.sql` | `geofences` (JSONB `points`), `geofence_device_state`, `alerts`, ключи `app_settings` |
| Сброс состояния при правке зоны | `GeofenceService.update()` → `stateRepository.deleteByGeofenceId(id)` | при смене геометрии/области состояние обнуляется |
| Область применения зоны | `GeofenceService.findApplicable(device)` | `groupId`/`configurationId` (пусто = весь парк) |
| DTO/CRUD панели | `dto/geofence/GeofenceDto`, `GeofenceController` (`/api/geofences`, `device:read/write/delete`) | — |
| Форма панели | `components/geofence/GeofenceFormModal.tsx`, `pages/Geofences.tsx` (`EMPTY_FORM`) | CIRCLE/POLYGON, `groupId`, `configurationId`, `enabled` |
| Типы TS | `frontend/src/types/index.ts` (`Geofence`, `GeofencePoint`, `GeofenceKind`) | — |

**Готовые «исполнители» действий (переиспользуются как есть):**

| Действие | Существующий механизм |
|---|---|
| Назначить конфигурацию | `DeviceController.assignConfiguration` (`setConfigurationId` + `eventPublisher.deviceUpdated()`); `ConfigurationService.notifyDevicesAboutConfigUpdate()` → push `configUpdated` |
| Отправить команду | `DeviceService.sendCommand()` / `sendCommandToDevice()` — пишет `Command`, публикует MQTT, иначе остаётся `PENDING` для polling |
| Блокировка экрана | `CommandType.LOCK_DEVICE` → `sendCommand()` уже делает `setDeviceLocked(true)` + push |
| Аудит | `AuditService.record(...)`, константы `ENTITY_GEOFENCE`, `ACTION_*` |
| SSE | `DomainEventPublisher` (`alertCreated`, `commandStatus`, `deviceUpdated`) |
| Полный enum команд | `model/Command.CommandType` (в т.ч. `WIPE_DEVICE`, `REBOOT`, `RESET_PASSWORD`, `LOCK_DEVICE`, `CLEAR_APP_DATA`, `ENABLE/DISABLE_KIOSK_MODE`) |

---

## 3. Ключевые риски

| # | Риск | Суть |
|---|---|---|
| Р1 | **Автоматизм vs §3.2 `04-security-mdm.md`** | Правило прямо запрещает выполнять опасные команды «само собой». Геозона по природе срабатывает без человека → нужна явно сохранённая администратором политика |
| Р2 | **GPS-джиттер** | Переход сейчас определяется по **одной** точке. Для алерта это ок, для необратимого действия (wipe/смена конфига/блокировка) шумная точка на границе = катастрофа |
| Р3 | **Дребезг/циклы** | Устройство на границе даёт «туда-обратно» → повторные команды; смена конфигурации может **изменить применимость зоны** (зона привязана к `configurationId`) |
| Р4 | **Offline-устройство** | Команда `PENDING` истекает (`expiresAt` = +5 мин) и не выполнится; назначение конфигурации — серверное состояние, дойдёт при следующей синхронизации |
| Р5 | **Конфиг-цель с `newServerUrl`** | Это миграция сервера (уход устройства на другой сервер) — опасная операция |

---

## 4. Решения

### 4.1. Слой действий как данные зоны

**Решение:** новая колонка **JSONB** `geofences.actions` со списком `GeofenceAction`. По образцу
уже существующего JSONB `points` на той же таблице — минимальная миграция, без join/N+1.

### 4.2. Типы действий

| `actionType` | Триггер | Параметры | Исполнитель |
|---|---|---|---|
| `ASSIGN_CONFIGURATION` | ENTER/EXIT | `configurationId` | серверное назначение + push `configUpdated` |
| `SEND_COMMAND` | ENTER/EXIT | `commandType` (+`parameters`) | `DeviceService.sendCommand` |
| `LOCK_SCREEN` | ENTER/EXIT | `message?` | = `SEND_COMMAND{LOCK_DEVICE}` |
| `UNLOCK_SCREEN` | ENTER/EXIT | — | = `SEND_COMMAND{UNLOCK_DEVICE}` |
| `ENABLE_KIOSK` / `DISABLE_KIOSK` | ENTER/EXIT | — | = `SEND_COMMAND{…_KIOSK_MODE}` |
| `SEND_PUSH` | ENTER/EXIT | `messageType` | `mqttPublisher.publishPushMessage` |

### 4.3. Политика опасных действий — **компромисс (решение владельца)**

Опасные действия разрешены при **одновременном** соблюдении **всех** условий:

| # | Условие | Как обеспечивается |
|---|---|---|
| 1 | Роль — **только `ROLE_ADMIN`** | Проверка в `GeofenceController` (create/update) **и** повторно в `GeofenceActionExecutor` при исполнении |
| 2 | Флаг зоны **`allowDangerousActions`** (default `false`) | Новая колонка; без него опасное действие **не сохраняется** (400) и **не исполняется** |
| 3 | **Гистерезис + подтверждение точками** (обязательно для зон с действиями) | Вход `dist ≤ R`, выход `dist > R + margin`; действие — только после **N подряд** точек на новой стороне (N=2–3) |
| 4 | **Cooldown + идемпотентность** | Не чаще X сек на пару (device, zone); повтор LOCK не дублируется; `ASSIGN_CONFIGURATION` пропускается, если конфиг уже целевой |
| 5 | **Аудит** | `AuditService.record("GEOFENCE_ACTION", ENTITY_GEOFENCE, zoneId, {deviceId, trigger, actionType, result})` — без секретов |

**Класс опасности** — чистая функция `GeofenceActionPolicy.classify()`:

| Класс | Что входит |
|---|---|
| **DANGEROUS** | `SEND_COMMAND{WIPE_DEVICE, REBOOT, RESET_PASSWORD, LOCK_DEVICE, CLEAR_APP_DATA}`, `LOCK_SCREEN`, `ASSIGN_CONFIGURATION` на конфиг с `newServerUrl` |
| **SAFE** | `UNLOCK_SCREEN`, `SEND_PUSH`, `ASSIGN_CONFIGURATION` (обычная), `SEND_COMMAND{GET_DEVICE_INFO, UPDATE_CONFIGURATION, ENABLE/DISABLE_KIOSK}` |

### 4.4. Защита от джиттера/дребезга

- Зоны **без** действий — поведение прежнее (одна точка); **обратная совместимость сохранена**.
- Зоны **с** действиями — гистерезис (`margin = max(50 м, 10 % R)`) и подтверждение N точками.
- Cooldown на пару (device, zone) + идемпотентность действия.
- При правке зоны состояние сбрасывается (`GeofenceService.update` уже вызывает `deleteByGeofenceId`).

### 4.5. Выполнение — после коммита

Действия запускаются через `afterCommit` (как `AlertService.dispatchAfterCommit` /
`DomainEventPublisher`): иначе команда уйдёт, а транзакция откатится.

### 4.6. Пересмотр TTL команды

`sendCommandToDevice`/`sendCommand` ставят `expiresAt = now + 5 мин`. Для геозон-действий
устройство может быть offline → предлагается **отдельный, больший TTL** для команд-действий
(например, 30 мин, значение — в `app_settings`), иначе действие «умрёт» до выхода на связь.

---

## 5. Модель данных и контракт

### 5.1. Миграция

**Номер:** Bluetooth-план берёт **V34** → этот = **V35** (при другом порядке — согласовать).

```sql
-- V35__geofence_actions.sql
ALTER TABLE geofences ADD COLUMN IF NOT EXISTS actions JSONB;
ALTER TABLE geofences ADD COLUMN IF NOT EXISTS allow_dangerous_actions BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE geofence_device_state ADD COLUMN IF NOT EXISTS pending_inside_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE geofence_device_state ADD COLUMN IF NOT EXISTS last_action_at TIMESTAMP;
```

- Идемпотентно; применённые миграции не правятся (`02-server-backend.md` §4).
- Значения по умолчанию безопасны: флага нет → опасные действия недоступны; счётчика нет → поведение прежнее.

### 5.2. `GeofenceAction` (JSONB-элемент)

```json
{
  "trigger": "ENTER",
  "actionType": "ASSIGN_CONFIGURATION",
  "configurationId": "<id>",
  "commandType": null,
  "parameters": null,
  "messageType": null,
  "delaySeconds": 0,
  "enabled": true
}
```

- `trigger` ∈ `ENTER | EXIT`;
- `actionType` ∈ `ASSIGN_CONFIGURATION | SEND_COMMAND | LOCK_SCREEN | UNLOCK_SCREEN | ENABLE_KIOSK | DISABLE_KIOSK | SEND_PUSH`;
- поле, специфичное для типа, заполняется только для своего `actionType`;
- `delaySeconds` — опциональная задержка (может пригодиться; по умолчанию 0).

### 5.3. DTO и валидация

- `GeofenceDto` + `actions: List<GeofenceAction>` (`@Size(max = 10)`), `allowDangerousActions: Boolean`.
- Bean Validation покрывает перечисления (`@Pattern`) и лимиты; **сквозную** проверку зависимостей
  (`actionType` ↔ заполненное поле; `configurationId` существует; `commandType` допустим) выполняет
  `GeofenceService` (`04-security-mdm.md` §2 — данные недоверенные).
- Опасное действие при `allowDangerousActions = false` → `400`; при отсутствии `ROLE_ADMIN` → `403`.
- `id`/`createdAt`/`updatedAt` в запросе игнорируются (как сейчас).

### 5.4. Contract Guard

**Новых маршрутов нет** → `backend/api/api-surface.txt` **не меняется** (меняются только поля DTO).
Проверить `ApiSurfaceSnapshotTest` (запускается в общем `.\gradlew.bat test`).

---

## 6. Изменения по слоям (точные точки)

### 6.1. Backend

| # | Артефакт | Изменение |
|---|---|---|
| B1 | `resources/db/migration/V35__geofence_actions.sql` | Миграция (§5.1), идемпотентно |
| B2 | `model/Geofence.java` | `actions` (`@JdbcTypeCode(SqlTypes.JSON)`, `columnDefinition = "jsonb"`), `allowDangerousActions` (`@Column(name="allow_dangerous_actions")`) |
| B3 | `model/GeofenceDeviceState.java` | `pendingInsideCount`, `lastActionAt` |
| B4 | `dto/geofence/GeofenceAction.java` (**новый**) | DTO действия (JSONB-элемент) |
| B5 | `dto/geofence/GeofenceDto.java` | `actions`, `allowDangerousActions` |
| B6 | `service/GeofenceService.java` | Валидация/нормализация действий в `applyValidated`, маппинг в `toDto`; проверка существования `configurationId`, допустимости `commandType` |
| B7 | `service/geofence/GeofenceActionPolicy.java` (**новый**) | **Чистые функции**: `classify(action)` → `SAFE/DANGEROUS`; проверка «роль ADMIN + флаг зоны» |
| B8 | `service/geofence/GeofenceActionExecutor.java` (**новый**) | Исполнение в `afterCommit`: `ASSIGN_CONFIGURATION` / `SEND_COMMAND` / `SEND_PUSH`; cooldown; идемпотентность; аудит; метрики |
| B9 | `service/GeofenceMonitorService.java` | `applyZone`: гистерезис + подтверждение N точками для зон с действиями; вызов executor на переходе; `evaluateAll` — тот же путь |
| B10 | `controller/GeofenceController.java` | `ROLE_ADMIN` обязателен при сохранении зоны с опасными действиями (`403` иначе) |
| B11 | `service/DeviceService.java` | Опционально: параметризуемый TTL для команд-действий (§4.6) |
| B12 | `service/AuditService.java` | Константа `ACTION_GEOFENCE_ACTION = "GEOFENCE_ACTION"` (или переиспользовать `ACTION_SEND_COMMAND` + `details.origin=GEOFENCE`) |
| B13 | `event/DomainEventPublisher.java` | Опционально: событие «действие выполнено» для панели |

**Тесты:**
- `service/geofence/GeofenceActionPolicyTest.java` (**новая**) — классификация SAFE/DANGEROUS, проверка ADMIN+флаг;
- расширить `service/GeofenceMonitorServiceTest.java` (**11** сейчас) — гистерезис, N точек, cooldown, идемпотентность, вызов executor;
- `service/geofence/GeofenceEvaluatorTest.java` (**14**) — **не трогается** (геометрия не меняется).

### 6.2. Frontend

| # | Артефакт | Изменение |
|---|---|---|
| F1 | `src/types/index.ts` | `GeofenceAction`, `GeofenceActionType`, `GeofenceTrigger` (union-типы); поля в `Geofence` |
| F2 | `components/geofence/GeofenceFormModal.tsx` | Секция «Действия»: строки trigger+тип+параметры; выбор конфигурации/типа команды; тумблер «Разрешить опасные действия» (виден только ADMIN); предупреждение для DANGEROUS |
| F3 | `pages/Geofences.tsx` | `EMPTY_FORM` (+`actions: []`, `allowDangerousActions: false`), `handleSubmit` (поле уже в `Geofence`) |
| F4 | `pages/Geofences.tsx` | Бейдж/строка «Действий: N» в таблице зон |
| F5 | — | **Обязательно**: `npx.cmd -y modern-web-guidance@latest search "<…>"` → `retrieve`; в ответе — секция `### Modern Web Guidance` (§2/§7 `06-frontend-modern-web.md`) |

`api/geofences.ts` — формы запроса **не меняются** (поля уже внутри `Geofence`).

### 6.3. Android-клиент — изменений НЕ требуется

Все действия транслируются в **уже поддерживаемые** клиентом push-типы (`configUpdated`,
`reboot`, `wipeData`, `passwordReset`) и в серверное назначение конфигурации. Клиентских правок
и нового APK **не требуется** — фича выкатывается на серверную часть + панель.

### 6.4. Документация

| # | Артефакт | Изменение |
|---|---|---|
| D1 | `.clinerules/03-api-contracts.md` §4.9 | Поля `actions`/`allowDangerousActions`, поведение |
| D2 | `memory-bank/adr-007-geofence-actions.md` (**новый**) | Решение, платформенные ограничения, политика опасных действий |
| D3 | `memory-bank/activeContext.md`, `progress.md` | Запись после реализации; G5 в `competitive-analysis.md` §2 |

---

## 7. Этапы реализации

| Фаза | Содержание | Критерий готовности |
|---|---|---|
| **Ф1** | Backend: миграция V35, модель, DTO, `GeofenceActionPolicy` (+тесты) | `.\gradlew.bat test` (EXIT=0) |
| **Ф2** | Backend: `GeofenceActionExecutor` + гистерезис/подтверждение в `GeofenceMonitorService` | тесты policy/monitor проходят |
| **Ф3** | Frontend: типы + UI действий (секция в форме, тумблер ADMIN, предупреждение) | `npm run typecheck:all`, `npm run lint` |
| **Ф4** | **Прогон E2E** на тестовом контуре и устройстве `RF8N90KMN9J` (симуляция/реальные координаты): ENTER/EXIT → действие применилось; опасное действие — только при ADMIN + флаге; алерт и аудит есть; **0 FATAL** | обязательно (парка нет — это полная проверка) |
| **Ф5** | Документация: ADR-007, `03-api-contracts.md` §4.9, Memory Bank | — |

---

## 8. Риски (резюме с мерами)

| # | Риск | Мера |
|---|---|---|
| Р1 | Автоматизм vs `04-security-mdm.md` §3.2 | Политика «компромисс»: ADMIN + флаг зоны + аудит; выполнение — по явно сохранённой администратором политике |
| Р2 | GPS-джиттер | Гистерезис + подтверждение N точками (для зон с действиями) |
| Р3 | Дребезг/циклы | Cooldown, идемпотентность, сброс состояния при правке зоны (уже есть) |
| Р4 | Offline | `PENDING` + polling; отдельный (больший) TTL для команд-действий (§4.6) |
| Р5 | Конфиг-цель с `newServerUrl` | Класс DANGEROUS + предупреждение в UI |

---

## 9. Чек-листы перед завершением (по `.clinerules`)

- [ ] Backend: слои не нарушены, наружу только DTO, валидация на DTO/сервисе, миграция V35 (§7 `02-server-backend.md`)
- [ ] Безопасность: опасные действия — только ADMIN+флаг+аудит; секретов нет; данные недоверенные валидируются (§3, §8 `04-security-mdm.md`)
- [ ] Идемпотентность/cooldown/гистерезис покрыты тестами
- [ ] Frontend: без `any`, типы = Java DTO, прогон `modern-web-guidance` (§4/§7 `06-frontend-modern-web.md`)
- [ ] Contract Guard: снимок `api-surface.txt` не менялся (поля DTO), `ApiSurfaceSnapshotTest` зелёный
- [ ] Прогон на `RF8N90KMN9J` пройден; обновлены `activeContext.md`/`progress.md`

---

## 10. Итог согласования (2026-11-24)

Владелец подтвердил политику опасных действий: **компромисс** — опасные действия разрешены
**только** для `ROLE_ADMIN` + флаг зоны `allowDangerousActions` (default `false`) + обязательный
гистерезис/подтверждение точками + аудит. Реализация **отложена** — ожидает отдельного запуска.
