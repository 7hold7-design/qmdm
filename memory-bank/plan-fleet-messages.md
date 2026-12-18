# План: рассылка сообщений администратора (парк / группа / устройство)

**Версия:** 1.0 · **Дата:** 2026-12-18 · **Режим:** внутренний Tech Spec (`tech-spec-writer`, режим В)
**Решение:** `memory-bank/adr-026-message-delivery.md` · **Этап:** 1 (durable через очередь команд, без новых таблиц)

---

## 1. Задача

Дать администратору отправлять **текстовое сообщение**, которое увидит пользователь устройства:
всему парку, группе (с подгруппами), устройствам конфигурации или одному устройству.

**Почему не «воспользоваться существующей кнопкой push».** `POST /api/admin/push/send` пишет
`push_history` и публикует MQTT: это «сигнал», а не очередь. Публикация успешна и для офлайн-устройства,
но живая очередь брокера ограничена `persistent_client_expiration 1d`; дальше сообщение теряется молча,
а в панели остаётся «Отправлено». Подробно — ADR-026 §1.

**Что вне рамок Этапа 1** (остаток Этапа 2): сводная статистика по рассылке, отмена недоставленных,
таблица `messages`/`device_messages`, история рассылок в панели.

---

## 2. Контракты API

### 2.1. Панель (`/api/**`, JWT, **только ADMIN**)

| Метод | Путь | Запрос | Ответ | Коды |
|---|---|---|---|---|
| `GET` | `/api/messages/recipients` | query: `target` (`DEVICE`/`GROUP`/`CONFIGURATION`/`ALL`), `deviceId`, `groupId`, `configurationId`, `includeInactive` | `MessageRecipientsDto` (`count`, `limit`, `truncated`, `sample[]`) | `200`; `400` — неизвестная цель/не указан получатель; `404` — узла группы нет |
| `POST` | `/api/messages` | `MessageSendRequest` (`@Valid`) | `MessageSendResponse` (`messageId`, `recipients`, `truncated`) | `200`; `400` — получатели не найдены / текст пуст; `403` — лицензия блокирует команды; `404` — узла нет |

`MessageSendRequest`: `target` (`@NotBlank`, `@Pattern(DEVICE|GROUP|CONFIGURATION|ALL)`), `deviceId`
(≤255), `groupId` (≤64), `configurationId` (≤64), `title` (≤120), `text` (`@NotBlank`, ≤2000),
`severity` (`@Pattern(INFO|WARNING|CRITICAL)`, по умолчанию `INFO`), `requireAck` (`Boolean`, `false`),
`ttlMinutes` (`@Min 5`, `@Max 10080`, дефолт 1440), `includeInactive` (`Boolean`, `false`).

**Семантика целей:** `GROUP` — узел **и всё поддерево** (`GroupService.subtreeIds`); `ALL` — по умолчанию
только `ACTIVE`/`PENDING` (RETIRED/SUSPENDED — по флагу `includeInactive`); потолок 20 000 получателей,
при превышении `truncated = true` (половину парка нельзя выдавать за «всё отправлено»).

**Аудит:** `MESSAGE_SEND`/`MESSAGE`, `entityId = messageId`, `details = {target, recipients, severity,
requireAck, textLength, truncated}` — **без текста сообщения** (`04-security-mdm.md` §7).

### 2.2. Контур устройств (`/rest/**`, HMAC) — аддитивно

| Метод | Путь | Запрос | Ответ | Коды |
|---|---|---|---|---|
| `POST` | `/rest/plugins/devicemessages/public/{number}/ack` | `MessageAckRequest` (`commandId`, `messageId`, `status` = `DELIVERED`\|`READ`) | пусто | `200`; `403` — команда не найдена / не сообщение / принадлежит другому устройству |

Номер устройства берётся **из пути** и сверяется с владельцем команды; ответ на «чужой id» и «чужой
номер» одинаков — перебором нельзя узнать, существует ли команда (`04-security-mdm.md` §2.2).

### 2.3. Push-payload (тип `message`)

```json
{ "commandId": "<commands.id>", "messageId": "<uuid рассылки>", "from": "<логин>",
  "title": "…", "text": "…", "severity": "INFO", "requireAck": false, "expiresAt": 1734567890000 }
```

`commandId` — для подтверждения, `messageId` — для дедупликации на клиенте (MQTT + опрос),
`expiresAt` — чтобы залежавшееся в очереди брокера сообщение не показывалось после срока.

---

## 3. Реализация

### 3.1. Backend

| Артефакт | Что делает |
|---|---|
| `model/Command.CommandType.SHOW_MESSAGE` | Новый тип команды: единственная команда, показывающая произвольный текст |
| `DeviceService.toPushMessage` → `buildMessagePayload` | payload собирается **Jackson-ом** (текст может содержать кавычки/переводы строк — ручная склейка, как в `buildArtifactPayload`, сломалась бы); добавляет `commandId` (id команды) и `expiresAt` (epoch ms) |
| `DeviceService.publishPrepared` → `awaitsDeviceConfirmation` | Для `SHOW_MESSAGE` **не** ставит `SENT`: команда остаётся `PENDING`, её доберёт опрос; терминальный статус ставит подтверждение устройства |
| `DeviceService.getPendingPushMessages` + `CommandRepository.findPendingForDelivery` | Выдача устройству — только `PENDING` и **не просроченные** (найдено при проектировании: `expiresAt` вообще не применялся, а `findExpiredCommands` не вызывался) |
| `job/CommandExpiryJob` | Раз в час закрывает просроченные `PENDING` → `EXPIRED` (иначе в панели вечное «Ожидает устройство») |
| `service/message/MessageTargetPolicy` | **Чистая** логика: отбор получателей (фильтр статуса, дедуп, потолок с `truncated`), клампы TTL (5..10080, дефолт 1440), нормализация важности, обрезка текста/заголовка |
| `service/message/MessageService` | `preview(...)`, `send(...)` (запись команд в транзакции + публикация MQTT **после коммита**), `acknowledge(...)` (идемпотентно, не «откатывает» статус назад) |
| `controller/MessageController` | `GET /api/messages/recipients`, `POST /api/messages` (`@PreAuthorize hasRole('ADMIN')`), аудит без текста |
| `security/SecurityConfig` | `/api/messages`, `/api/messages/**` → `hasRole('ADMIN')` (двойная защита с `@PreAuthorize`) |
| `service/AuditService` | `ACTION_MESSAGE_SEND`, `ENTITY_MESSAGE` |
| `dto/message/*`, `dto/hmdm/MessageAckRequest` | Контракты панели и подтверждения |

### 3.2. Android-клиент

| Артефакт | Что делает |
|---|---|
| `json/PushMessage.TYPE_MESSAGE` | `"message"` |
| `json/LocalMessage` | Разбор payload (`fromPayload`) + локальное состояние показа; обязательны `messageId` и `text` |
| `db/MessageTable` (+ `DatabaseHelper` v8 → **v9**, `applySchema` идемпотентен) | Очередь сообщений: `messageId` — PRIMARY KEY (дедуп), отметки `shownAt`/`readAt`; очистка просроченных и старше 30 дней |
| `util/MessageDisplayPolicy` | **Чистая** логика: `shouldShow` (срок/показ/подтверждение), нормализация важности, `clip`, `describeForLog` (**без текста**) |
| `util/MessageNotifier` | Локальный broadcast `Const.ACTION_SHOW_MESSAGE` + системное уведомление (канал `qmdm_messages`, id 118; `POST_NOTIFICATIONS` учитывается, отказ не считается ошибкой) |
| `ui/MessageDialogHelper` | Диалог в уже видимой активности (`MainActivity`/`LockActivity`): отметка «показано» + ack `DELIVERED`; при `requireAck` диалог не закрывается фоном, «Ознакомлен» → ack `READ`; подряд показывается ≤5 сообщений |
| `util/MessageAckSender` | Подтверждение в контур устройств (primary → secondary, фоном, ошибки в `RemoteLogger`) |
| `worker/PushNotificationProcessor` | Ветка `message`: проверка срока → очередь → показ; повторная доставка не показывается дважды, но подтверждается повторно (идемпотентно) |
| `MainActivity`, `LockActivity` | Отдельный ресивер на `ACTION_SHOW_MESSAGE` + `showPending(this)` в `onResume` |
| `server/ServerService.ackMessage`, `json/MessageAckRequest` | Новый вызов контура устройств |

### 3.3. Панель

| Артефакт | Что делает |
|---|---|
| `api/messages.ts` | `useMessageRecipients` (предпросмотр; `enabled` только при выбранном получателе), `useSendMessage` |
| `pages/Messages.tsx` | Форма: получатели (**парк / группа с подгруппами / конфигурация / устройство**, флаг «включая выведенные» для парка), счётчик получателей с примером номеров, заголовок, текст (0/2000), важность, «показывать» (1 ч / 24 ч / 7 сут), «требовать Ознакомлен»; отправка через нативный `<dialog>`-подтверждение (без «светлого отката», автофокус на «Отмена»), предупреждение не запрашивать пароли |
| `types/index.ts` | `CommandType += 'SHOW_MESSAGE'`, `MessageTarget`, `MessageSeverity`, `MessageSendRequest`, `MessageRecipients`, `MessageSendResponse` |
| `App.tsx`, `layouts/MainLayout.tsx` | Маршрут `/messages` и пункт меню «Сообщения» (только для ADMIN) |
| `pages/DeviceDetail.tsx` | Подпись команды `SHOW_MESSAGE` = «Сообщение администратора» (там же виден статус доставки) |

---

## 4. Безопасность

1. Отправка — **только `ROLE_ADMIN`** (URL-правило + `@PreAuthorize`): канал массовой коммуникации,
   риск фишинга «от имени администратора».
2. Аудит `MESSAGE_SEND`/`MESSAGE` — **без текста** (только длина и метаданные).
3. Клиент: текст — недоверенный ввод, показывается как plain-text; в логи — только `messageId`/длина
   (`04-security-mdm.md` §1.2). Диалог помечен как сообщение администратора MDM.
4. Подтвердить чужую команду нельзя: номер устройства берётся из пути и сверяется с владельцем;
   ответ на «чужой id» и «чужой номер» одинаков.
5. Массовость ограничена: потолок получателей, предпросмотр с числом, явное подтверждение.

---

## 5. Матрица трассируемости

| Требование | Реализация | Испытание | Критерий |
|---|---|---|---|
| Сообщение доходит до онлайн-устройства | MQTT-публикация после коммита | Прогон на `RF8N90KMN9J` (на связи) | Диалог появляется в течение секунд |
| Сообщение доходит до офлайн-устройства | Команда `PENDING` + опрос (≤15 минут) | Принудительный polling (в логе `Querying push notifications`) | Диалог появляется после опроса |
| Сообщение переживает перезагрузку/перезапуск | Очередь `messages` (SQLite v9) | Push при закрытом лаунчере → запуск | Диалог показан после запуска |
| Нет двойного показа | Дедуп по `messageId` (PRIMARY KEY) | Дождаться опроса после MQTT-доставки | Один диалог |
| Статус доставки правдив | ack `DELIVERED`/`READ` → `DELIVERED`/`COMPLETED` | Карточка устройства → «Команды» | `PENDING → SENT/DELIVERED → COMPLETED` |
| Просроченное не показывается | Фильтр на выдаче + `CommandExpiryJob` + клиент | TTL 5 мин офлайн-устройству, вернуть связь позже | Сообщение не показано, команда `EXPIRED` |
| Группе уходит с подгруппами | `GroupService.subtreeIds` + `findByGroupIdIn` | Предпросмотр группы, у которой есть подгруппа | Счётчик включает устройства подгрупп |
| Права | `SecurityConfig` + `@PreAuthorize` | `POST /api/messages` под OPERATOR/VIEWER | `403` |
| Текст не утекает в логи/аудит | Логи — id/длина; аудит — `textLength` | Просмотр логов backend и `RemoteLogger` | Текста сообщения нет |

---

## 6. Проверки и выкатка

1. Backend: `compileJava` + `updateApiSnapshot` (дифф — только добавления) + `test` → **BUILD SUCCESSFUL**.
2. Клиент: `:app:compileMasterReleaseJavaWithJavac` + `:app:testMasterReleaseUnitTest` (313 тестов),
   далее `lint`/`assembleMasterRelease` и **прогон на `RF8N90KMN9J`** (показ поверх киоска и поведение
   lock task видно только на устройстве).
3. Панель: `typecheck:all`, `lint`, `build`.
4. Выкатка (`00-project-rules.md` §3.8): backend + frontend на прод, теги `pre_*`, пост-проверка;
   APK — `adb install -r`.
5. **Этап 2 — РЕАЛИЗОВАНО 2026-12-18** (миграция **V56**): таблица `messages` + колонка
   `commands.message_id`; история со статистикой (`GET /api/messages`), детализация по устройствам
   (`GET /api/messages/{id}/deliveries`), отмена недоставленных (`POST /api/messages/{id}/cancel`);
   ротация: `retention.command.days` (терминальные команды, 30 дн.) и `retention.message.days`
   (90 дн.) — `MessageRetentionJob`. **Остаток:** сводка по расписанию/выгрузка истории в CSV
   (не запрашивалось владельцем).
