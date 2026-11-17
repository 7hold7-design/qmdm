# ADR-002: Живое обновление панели через Server-Sent Events (SSE)

- **Статус:** Принято (2026-11-15)
- **Контекст:** панель обновляла данные поллингом (`refetchInterval` 10–15 с по каждому
  открытому табу в `api/devices.ts`, `push.ts`, `deviceLogs.ts`), при этом статусы команд
  не обновлялись вовсе (`useDeviceCommands` без интервала). Требовалось «брать актуальные
  данные» без ручной перезагрузки страницы.

---

## Решение

**Server-Sent Events** для односторонних обновлений панели:

- `GET /api/events/stream` — поток (`text/event-stream`, `SseEmitter`);
- `POST /api/events/ticket` — одноразовый тикет (TTL 30 с) для `EventSource`;
- событийный слой `com.qmdm.event` — `DomainEvent` (тип + id + meta + `requiredRoles`),
  `DomainEventPublisher` (публикация **после коммита** транзакции), `EventStreamService`
  (fan-out с фильтрацией по authority, heartbeat, лимит соединений).

**Событие — «сигнал», а не данные:** `{type, deviceId?, entityId?, meta?}`. Фронт по типу
инвалидирует кэш React Query и добирает данные обычным REST.

---

## Отклонённые варианты

| Вариант | Почему отклонён |
|---|---|
| **WebSocket + STOMP** | Для текущей задачи нужен только сервер→клиент. Требует новой зависимости, своего протокола/heartbeat/reconnect. Отложен как шаг 2 (двусторонний интерактив). |
| **MQTT over WebSocket** (Mosquitto :9001 уже проброшен) | Это контур **устройств**: ACL/креды рассчитаны на лаунчер. Панель получила бы доступ к топикам команд устройств — нарушение принципа наименьших привилегий (`04-security-mdm.md` §6.3). |
| **Улучшение поллинга (ETag/304, adaptive)** | Не даёт real-time: задержка равна интервалу. Оставлено как **страховка** поверх SSE. |
| **Long-polling** | Держит отдельный запрос на каждый таб, нет нативного реконнекта/`Last-Event-ID`. |

---

## Обоснование выбора SSE

| # | Аргумент | Деталь |
|---|---|---|
| 1 | Направление трафика | Нужен только push сервер→панель; двусторонность — лишняя сложность |
| 2 | Нет новых зависимостей | `SseEmitter` из `spring-web`; на клиенте — нативный `EventSource` |
| 3 | Существующая инфраструктура | `qmdm_routes.conf` уже проксирует `/api/`; добавлена одна `location` с `proxy_buffering off` |
| 4 | Дёшево по ресурсам | `spring.threads.virtual.enabled: true` (уже включено) + heartbeat 25 с |
| 5 | Изоляция транспорта | `EventStreamService` — единственная точка; замена на Redis/RabbitMQ при масштабировании не затронет сервисы и фронт |

---

## Безопасность (обязательные решения)

1. **Авторизация потока — одноразовый тикет**, а не JWT в query: `EventSource` не умеет
   заголовок `Authorization`, а JWT в URL осел бы в access-логах nginx и истории браузера.
   Тикет: `SecureRandom`, TTL 30 с, одноразовый (`EventTicketService.consume`), привязан к пользователю.
   Реализация: `EventTicketAuthenticationFilter` (работает только для `/api/events/stream`;
   при наличии `Authorization` тикет не расходуется).
2. **Фильтрация событий по authority** — `push.created` виден ADMIN/OPERATOR, `audit.created` —
   только ADMIN; VIEWER не получает детали управляющих операций (`DomainEvent.visibleTo`).
3. **Только «сигнал», без секретов** — тело сущностей, пароли, токены, подписи в поток не попадают.
4. **DoS-защита** — лимит 5 соединений/пользователь, heartbeat, авто-снятие emitter'ов
   (`onCompletion`/`onTimeout`/`onError` + ошибка записи).
5. **Правило доступа** — `/api/events/**` в `SecurityConfig`: `hasAnyRole("ADMIN","OPERATOR","VIEWER")`.
6. **Публикация после коммита** — `TransactionSynchronization.afterCommit`, иначе фронт мог бы
   перезапросить данные до фиксации транзакции и увидеть устаревшее состояние.

---

## Следствия

- `refetchInterval` снижен с 10–15 с до **5 мин** и добавлен `refetchIntervalInBackground: false`:
  сервер не опрашивается, пока вкладка в фоне. Это fallback на случай обрыва потока.
- `useDeviceCommands` получил редкий fallback (ранее интервала не было — статусы «зависали»).
- UI получил индикатор «Live» (`MainLayout`): зелёный — поток подключён.
- Для нового типа события: константа в `DomainEvent`, хелпер в `DomainEventPublisher`,
  вызов в сервисе, ветка в `useServerEvents` — 4 точки, шаблон единый.
- Документация: `.clinerules/03-api-contracts.md` §4.6 (раздел SSE), `systemPatterns.md` §6.9.

---

## Когда пересмотреть решение

- Понадобится **двусторонний** обмен (удалённая консоль, live-фильтры с клиента) → WebSocket/STOMP.
- Backend станет **> 1 инстанса** → транспорт fan-out (Redis Pub/Sub / RabbitMQ) в `EventStreamService`.
- Появится необходимость **гарантированной доставки** пропущенных событий → `Last-Event-ID` + журнал
  событий (сейчас фронт делает полный `refetch` при переподключении).
