# Спецификация: Пакеты приложений (Application Bundles)

> Задача владельца (2026-12-26): реализовать «Пакеты приложений» — именованные наборы приложений
> каталога для массового назначения в конфигурации. Полный цикл (модель + API + UI + тесты +
> документы + выкатка).
>
> Решение и альтернативы — `memory-bank/adr-033-app-bundles.md`. Контракт — §4.16
> `.clinerules/03-api-contracts.md`.

---

## 1. Что это и зачем

**Пакет приложений** — именованный набор приложений каталога, применяемый к конфигурациям
**одним действием**. Применение разворачивает состав пакета в обычные строки
`configuration_applications`.

**Проблема, которую решает:** набор из нескольких приложений раньше собирался по одному
(«Приложения» → «Привязать к конфигурациям», по приложению за раз) либо копированием всей
конфигурации. Типовые наборы («базовый киоск», «склад») повторяются между конфигурациями — их
нужно задавать один раз.

**Границы.** Пакет — **шаблон состава**, не профиль-переопределение (ADR-022): профиль меняет
отдельные поля поверх конфигурации, пакет наполняет её состав приложений. Контур устройства
(`/rest/**`) **не меняется** — клиентский APK правок не требует.

## 2. Модель данных (миграция V64, аддитивная)

`app_bundles`:

| Колонка | Тип | Примечание |
|---|---|---|
| `id` | VARCHAR(255) PK | UUID строкой |
| `name` | VARCHAR(255) NOT NULL | уникально `lower(name)` (индекс `ux_app_bundles_name`) |
| `description` | VARCHAR(1000) | — |
| `created_by` | VARCHAR(255) | логин создателя |
| `created_at` / `updated_at` | TIMESTAMP WITHOUT TIME ZONE | — |

`app_bundle_items`:

| Колонка | Тип | Примечание |
|---|---|---|
| `id` | BIGSERIAL PK | — |
| `bundle_id` | VARCHAR(255) NOT NULL FK → app_bundles ON DELETE CASCADE | — |
| `application_id` | VARCHAR(255) NOT NULL FK → applications | — |
| `version_id` | BIGINT FK → application_versions | `NULL` = авто |
| `remove` / `show_icon` | BOOLEAN NOT NULL DEFAULT false/true | — |
| `sort_order` / `keycode` | INTEGER NOT NULL DEFAULT 0 | — |
| `bottom` / `longtap` / `hidden` | BOOLEAN NOT NULL DEFAULT false | — |
| `icon_text` / `icon_url` | VARCHAR(255) / VARCHAR(1024) | — |

- `UNIQUE (bundle_id, application_id)` (`ux_app_bundle_items_app`) — приложение входит в пакет
  один раз.
- `INDEX (bundle_id)` (`ix_app_bundle_items_bundle`).
- Типы колонок заданы **явно** (`VARCHAR(n)`): `ddl-auto: validate` сверяет их (инциденты V47/V48).

Страж: `AppBundlesSchemaTest` (миграция vs сущности, БД не нужна).

## 3. API (AB1–AB7, §4.16 контрактов)

| # | Метод | Путь | Право |
|---|---|---|---|
| AB1 | GET | `/api/bundles?search=` | `device:read` |
| AB2 | GET | `/api/bundles/{id}` | `device:read` |
| AB3 | POST | `/api/bundles` | `device:write` |
| AB4 | PUT | `/api/bundles/{id}` | `device:write` |
| AB5 | DELETE | `/api/bundles/{id}` | `device:delete` |
| AB6 | POST | `/api/bundles/{id}/apply` | `device:write` |
| AB7 | POST | `/api/bundles/from-configuration/{configurationId}` | `device:write` |

Правила `SecurityConfig` — по образцу `/api/applications/**`.

## 4. Backend-компоненты

- Сущности: `model/AppBundle`, `model/AppBundleItem`.
- Репозитории: `repository/AppBundleRepository`, `AppBundleItemRepository`.
- DTO: `dto/bundle/**` (`AppBundleDto`, `AppBundleItemDto`, `AppBundleRequest`,
  `AppBundleItemRequest`, `ApplyBundleRequest`, `ApplyBundleResult`, `AppBundleFromConfigurationRequest`).
- Сервис: `service/bundle/AppBundleService` (CRUD, `createFromConfiguration`, `apply` ADD/REPLACE,
  `applyConfigTouchAndNotify`).
- Контроллер: `controller/AppBundleController`.
- Аудит: `AuditService.ENTITY_BUNDLE = "BUNDLE"`; мутации пишут `CREATE|UPDATE|DELETE`/`BUNDLE`,
  применение — дополнительно `UPDATE`/`CONFIGURATION`.

## 5. Frontend-компоненты

- Типы: `types/index.ts` (`AppBundle`, `AppBundleItem`, `ApplyBundleStrategy`,
  `AppBundleRequest`/`ItemRequest`, `ApplyBundleRequest`/`Result`, `AppBundleFromConfigurationRequest`).
- Хуки: `api/bundles.ts` (инвалидация `['bundles']`, `['configurations']`, `['audit']`).
- Страница: `pages/AppBundles.tsx` (маршрут `/bundles`, пункт меню «Пакеты приложений»).
  Диалоги — нативные `<dialog>` (`useModalDialog`, `closedby="any"`); таблица — `rt-*`.

## 6. Тесты и валидация

| Проверка | Инструмент | Результат |
|---|---|---|
| Компиляция backend | `.\gradlew.bat compileJava` | ✅ BUILD SUCCESSFUL |
| Тесты backend | `.\gradlew.bat test` | ✅ BUILD SUCCESSFUL (incl. `AppBundleServiceTest`, `AppBundlesSchemaTest`, `ApiSurfaceSnapshotTest`) |
| Typecheck frontend | `npm run typecheck:all` | ✅ без ошибок |
| Lint frontend | `npm run lint` | см. журнал задачи |
| Сборка frontend | `npm run build` | см. журнал задачи |
| Contract Guard | `api-surface.txt` | ✅ регенерирован, дифф — 7 новых путей, только добавления |

## 7. Выкатка (регламент `.clinerules/workflows/deploy.md`)

1. Бэкап исходников + safety-теги `pre_appbundles_<ts>`.
2. `docker compose up -d --build backend` → Flyway миграция **v64**, контейнер `healthy`,
   `/api/**` без токена → `401`.
3. `docker compose up -d --build frontend` → панель `200`, js-чанк/md5 = локальной сборке.
4. Прогон на тестовом устройстве `RF8N90KMN9J`: создать пакет → применить к конфигурации →
   push `configUpdated` → устройство применяет состав. Действия, напрямую затрагивающие боевое
   устройство (установка/удаление APK, `REPLACE` на активной конфигурации), — только с
   подтверждением владельца (`04-security-mdm.md` §3).

## 8. Открытые вопросы / бэклог

- Импорт/экспорт пакетов (перенос между контурами) — не делалось.
- Двусторонняя синхронизация «конфигурация → пакет» — намеренно отсутствует (пакет = шаблон).
- Массовое применение пакета к узлу дерева групп (сейчас — по конфигурациям) — возможное развитие.
