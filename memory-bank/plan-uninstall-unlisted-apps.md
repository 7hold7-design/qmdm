# План: удаление приложений вне списка конфигурации (`uninstallUnlistedApps`, V65)

> **Статус:** реализовано (2026-12-29). Затрагивает **3 слоя** (БД + backend + Android-клиент) —
> поэтому заведён отдельный документ (правило `00-project-rules.md` §3.6).
> Связанные документы: `adr-023-config-app-removal.md` (удаление приложения из конфигурации),
> `.clinerules/03-api-contracts.md` §3.1/§4.3, `.clinerules/01-android-client.md` §2.

---

## 1. Требование владельца

1. При **назначении новой конфигурации** приложения **старой** конфигурации должны **удаляться**.
2. При появлении **сторонней программы вне списка** (установленной вручную) — она тоже **удаляется**.
3. Функция **отключаема в панели**.

## 2. Что было в проекте до задачи

| Механизм | Состояние |
|---|---|
| Удаление приложения, **убранного из конфигурации** | ✅ есть (ADR-023): `ConfigurationService.updateConfiguration` → `UNINSTALL_APP` |
| Смена назначенной конфигурации | ⚠️ только меняла `configurationId` и слала `configUpdated`; приложения старой конфигурации **остались** |
| Сторонние приложения вне списка | ⚠️ `blockUnlistedApps` (V40) только **блокировал запуск**, не удалял |
| Флаг «удалять» | ❌ отсутствовал |

## 3. Решение

**Один флаг конфигурации `uninstallUnlistedApps`** (по умолчанию **выключен**) управляет обоими
механизмами удаления. Отличие от `blockUnlistedApps`: тот блокирует запуск, этот **удаляет**.

### 3.1. Механизм А — смена конфигурации (сервер)

`DeviceService.assignConfiguration`:
- до сохранения вычисляет приложения **старой** конфигурации, которых **нет в новой** (кроме
  системных, `Application.systemApp=true`);
- ставит по каждому `UNINSTALL_APP` (TTL 30 мин) — **только** если у **новой** конфигурации включён
  `uninstallUnlistedApps`;
- записи — в текущей транзакции (откат назначения откатывает и команды); публикация — **после
  коммита** (`runAfterCommit` → `publishPreparedCommand`), см. `02-server-backend.md` §6a.4.

### 3.2. Механизм Б — синхронизация (клиент)

`ConfigUpdater.updatePolicies()` → `applyUninstallUnlistedPolicy()` → `AppUninstallManager.apply`:
- сканирует `getInstalledPackages(0)`;
- решение принимает **чистая** `util/UninstallPolicy.undesiredInstalled(...)` (JVM-тесты);
- удаляет найденные пакеты через `InstallUtils.silentUninstallApplication` (по одному в `try/catch`);
- применяется на **каждой** синхронизации — поэтому удаляется и то, что поставили руками «потом»
  (и то, что пришло вместе с `configUpdated` при смене конфигурации из панели).

## 4. Инварианты безопасности (обязательны к сохранению)

1. Флаг выключен (`null`/`false`) ⇒ **ничего не удаляется** (поведение существующих конфигураций и
   уже развёрнутых клиентов не меняется).
2. Список приложений конфигурации **пуст** ⇒ **ничего не удаляется** («нечем запрещать» — иначе
   устройство без списка лишилось бы всего ПО).
3. **Системные** приложения (`FLAG_SYSTEM`/`FLAG_UPDATED_SYSTEM_APP`) не удаляются никогда.
4. **Критичные** пакеты не удаляются никогда: свой пакет, HOME-лаунчеры (все), текущая клавиатура,
   SystemUI, GSF, «Настройки», установщик, permission controller (`AppLaunchPolicy.isAlwaysAllowed`).
5. Удаление — **только под Device Owner** (`PackageInstaller.uninstall`).
6. Каждый пакет — в своём `try/catch` (сбой одного не срывает остальные).
7. В логи — только факт/пакет, без лишних данных (`04-security-mdm.md` §1.2).

## 5. Изменения по слоям

### БД
- `V65__configuration_uninstall_unlisted_apps.sql`: `ALTER TABLE configurations ADD COLUMN IF NOT
  EXISTS uninstall_unlisted_apps BOOLEAN;` (идемпотентно; `NULL` = выкл).
- `ConfigurationUninstallUnlistedAppsSchemaTest` — страж (колонка + явный `@Column`).

### Backend
- `model/Configuration`: поле `uninstallUnlistedApps` + `@Column(name="uninstall_unlisted_apps")`.
- `dto/ConfigurationRequest`, `dto/ConfigurationResponse`, `dto/hmdm/ServerConfig` — аддитивное поле.
- `mapper/ServerConfigMapper` — `boolOrFalse`.
- `ConfigurationService`: `updateConfigurationFromRequest` (сохранение), `copyScalarFields` (клонирование).
- `DeviceService`: механизм А (`collectStaleAppUninstalls` + `runAfterCommit`).

### Android-клиент
- `json/ServerConfig`: поле + getter/setter.
- `util/UninstallPolicy` (чистая, JVM-тесты), `helper/AppUninstallManager` (Android-часть),
  вызов из `ConfigUpdater.updatePolicies()`.

### Frontend
- `types/index.ts`: поле `uninstallUnlistedApps?: boolean`.
- `pages/ConfigurationForm.tsx`: дефолт, init, `Toggle` в «Защите устройства и доступ»
  (рядом с «Запретить запуск приложений вне списка»).

## 6. Что НЕ меняется

- Форма API (`api-surface.txt` без диффа — аддитивное поле DTO, маршруты не менялись).
- Контур `/rest/**`: новое поле `ServerConfig`, существующие маршруты прежние.
- Системные приложения, убранные из конфигурации, остаются на устройстве (как и ADR-023) — их
  «удаление» на практике было бы скрытием/приостановом (отдельные политики).

## 7. Матрица трассируемости

| Требование | Реализация | Проверка |
|---|---|---|
| R1. Удаление при смене конфигурации | `DeviceService.assignConfiguration` + `collectStaleAppUninstalls` | backend `test`; прогон на устройстве |
| R2. Удаление сторонних вне списка | `AppUninstallManager` + `UninstallPolicy` | `UninstallPolicyTest` (12); прогон |
| R3. Отключаемость в панели | `uninstallUnlistedApps` (V65) + `Toggle` | frontend `typecheck`/`lint`/`build`; UI-прогон |
| R4. Безопасность (системные/критичные) | `UninstallPolicy` инварианты 2–4 | `UninstallPolicyTest` |
| R5. Только Device Owner | `AppUninstallManager` guard | прогон (без DO — WARN) |
| R6. Идемпотентность/обратимость | вычисление заново на каждой синхронизации | прогон |

## 8. Выкатка

Бэкенд + frontend на `qmdm.qrity.kz`; APK на `RF8N90KMN9J` (и `RF8NA0A7SPB`). Миграция **V65**
применяется Flyway. Проверка: назначить конфигурацию с флагом → приложения прежней удаляются;
поставить сторонний APK вручную → удаляется при синхронизации; снять флаг → ничего не удаляется.
