# План (Tech Spec): скрытие приложений под Device Owner (`setApplicationHidden`, V57)

> Статус: **реализовано** (backend + клиент + панель), 2026-12-18. Скилл `tech-spec-writer` не вызывался —
> документ составлен по образцу (`plan-app-shortcut-per-config.md`, `plan-device-sim-binding.md`).
> Решение владельца по объёму: **универсальный per-app флаг** «Скрыть» (не встроенный пресет Samsung).

## 1. Задача

Дать администратору убирать приложения из киоска, когда **удалить их нельзя**. Целевой случай —
предустановленные приложения Samsung (Samsung Daily = `com.samsung.android.app.spage`, Bixby,
Samsung Free и др.): команда `UNINSTALL_APP` (`remove=true`) для системных приложений не срабатывает.

## 2. Решение

Per-configuration-application флаг **`hidden`**. Клиент под Device Owner вызывает
`DevicePolicyManager.setApplicationHidden(admin, pkg, true)` для отмеченных приложений и `…false`
для снятых с отметки. Механизм работает и для обычных, и для системных приложений; **обратим**.

### 2.1. Почему не «скрыть системный лаунчер»

Ранее (`progress.md` §«Вне области») владелец отклонил скрытие **системного лаунчера**
(`com.sec.android.app.launcher`) — при отключённом `LauncherAlias` устройство остаётся без
HOME-провайдера. Это **другой** случай: лаунчер — в `never-hide` списке. Задача — убирать bloatware.

### 2.2. Почему per-app флаг, а не пресет

Один механизм покрывает любой пакет, а не только Samsung; согласуется с существующей моделью
per-config настроек приложений (V51, ADR-020). Пресет «Samsung bloatware» можно добавить позже
как удобство, не меняя контракта.

## 3. Контракты

| Слой | Изменение |
|---|---|
| БД | `configuration_applications.hidden BOOLEAN` (V57; `NULL`/false = не скрывать) |
| Панель (`/api/**`) | `ConfigurationApplicationRequest.hidden`, `ApplicationInfo.hidden` |
| Устройство (`/rest/**`) | `ServerConfig.applications[].hidden` (`dto/hmdm/Application.hidden`) |
| Маршруты | **не меняются** (`api-surface.txt` без диффа) |

## 4. Безопасность

- Скрытие **обратимо**, данные не уничтожаются ⇒ **не** класс «опасных необратимых» (`04-security-mdm.md` §3.1).
  Право в панели — `device:write`, как у остальных per-config настроек приложения.
- **Never-hide** (клиент, `util/AppHidePolicy`): свой пакет, текущий HOME/лаунчер, текущая клавиатура,
  SystemUI, GSF, `packageinstaller`, `permissioncontroller`, `com.android.settings`, `android`.
- **Fail-safe:** нет Device Owner / нет данных / пакет отсутствует → **не скрывать** (без падения).
  Состояние читается через Device Owner API (`isApplicationHidden`) — он, в отличие от `getPackageInfo`,
  видит и пакеты, скрытые администратором; факт скрытия подтверждает результат `setApplicationHidden`.
  О пакетах, которых нет на устройстве (пресет де-блоата другой модели), сообщает
  `helper/AppSkipReporter` **один раз на изменение** — раньше это был `WARN` на каждой синхронизации
  (дефект 2026-12-23, `plan-suspend-hidden-apps.md` §12).
- В удалённый лог — только факт (`hidden`/`unhidden`), без лишних данных (`04-security-mdm.md` §1.2).

## 5. Обратимость

Список фактически скрытых пакетов хранится в `SharedPreferences` (`mdm_app_hide/hidden_packages`,
не секрет). На каждой синхронизации: `toHide = desired − current`, `toUnhide = current − desired`
(паттерн отзыва CA, `04-security-mdm.md` §3a.2). Приложение, снятое с отметки или удалённое из
конфигурации, **возвращается** — политика не «залипает».

## 6. Тесты

- Backend: `ConfigurationApplicationHiddenSchemaTest` (миграция + `@Column`), `ApiSurfaceSnapshotTest` (без диффа).
- Android: `AppHidePolicyTest` (12 кейсов: never-hide/обратимость + дедупликация сообщений
  `newlyReported`), общий `:app:testMasterReleaseUnitTest`.
- Панель: `typecheck:all` / `lint` / `build`.

## 8. Дополнение (2026-12-23): подтверждение платформой и отсутствующие пакеты

`AppHideManager` больше не проверяет установку через `PackageManager` (ложное «not installed» для
скрытых пакетов — дефект 2026-12-20) и не пишет `WARN` на каждой синхронизации о пакетах, которых нет
на устройстве: состояние читается `isApplicationHidden` (DO-API), «уже скрыт» приводит учёт в
соответствие, а пропуски сообщаются один раз на изменение (`AppSkipReporter`, уровень `WARN`).
Разбор и прогон на Android 10 — `plan-suspend-hidden-apps.md` §12.

## 7. Прогон на устройстве (обязателен)

`RF8N90KMN9J`: отметить Samsung Daily (`com.samsung.android.app.spage`) → приложение исчезает из
лаунчера/инвентаря; снять отметку → возвращается; 0 FATAL, Device Owner сохранён.
