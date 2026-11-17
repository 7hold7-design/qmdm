# Аудит stateful-API Android (техдолг № 2.3)

> Справочник по модифицирующим вызовам Android API в клиенте `kz.qurity.mdm.launcher`,
> которые **зависят от предыдущего состояния** (stateful) или **не идемпотентны**.
> Цель — не допускать повторения инцидентов вида «повторный вызов ломает уже настроенное».
>
> **Последнее обновление:** 2026-11-12 (Sprint 5, аудит № 2.3)

---

## 1. Зачем этот документ

MDM-клиент многократно применяет конфигурацию (при каждом sync, старте, `USER_UNLOCKED`,
push-команде). Если модифицирующий вызов API **не идемпотентен** или **зависит от
предыдущего состояния**, повторное применение даёт «молчаливый» регресс: настройка
выглядит применённой, но фактически сломана.

Канонический пример (инцидент, `activeContext.md` §0.0.14): `DevicePolicyManager.setResetPasswordToken()`
**удаляет** уже активированный токен — повторный вызов в `MainActivity.onCreate` ломал сброс пароля.

**Правило (общее):** перед модифицирующим stateful-вызовом —
1) проверить текущее состояние (getter/`is*`), и/или
2) держать флаг «уже применено» (in-memory или в DE-хранилище).

---

## 2. Классификация вызовов

Легенда: ✅ идемпотентно/безопасно при повторе · ⚠️ stateful/небезопасно — нужна защита · 🔒 защищено в коде

| # | API / вызов | Место | Семантика | Статус |
|---|---|---|---|---|
| 1 | `dpm.setResetPasswordToken()` | `util/Utils.java` `initPasswordReset` | **удаляет** активный токен при каждом вызове | 🔒 guard: `isResetPasswordTokenActive()` + флаг `resetTokenIssued` |
| 2 | `dpm.setPasswordMinimum*()` | `util/Utils.java` `setPasswordMode` | минимумы **не сбрасываются** при понижении `passwordQuality` | 🔒 `resetPasswordMinimums()` перед применением режима |
| 3 | `dpm.resetPasswordWithToken()` | `util/Utils.java` `passwordReset` | одноразовый (потребляет токен) | ✅ по природе команды; предваряется `isResetPasswordTokenActive()` |
| 4 | `dpm.addUserRestriction()` / `clearUserRestriction()` | `util/Utils.java` `lockUserRestrictions`/`releaseUserRestrictions`/`unlockUserRestrictions`, `setBrightnessPolicy`, `setScreenTimeoutPolicy`, `lockVolume` | set-семантика (набор) | ✅ идемпотентно |
| 5 | `dpm.setLockTaskPackages()` | `pro/ProUtils.java` | **заменяет** список целиком | ✅ идемпотентно |
| 6 | `dpm.setLockTaskFeatures()` | `pro/ProUtils.java` | **заменяет** маску целиком | ✅ идемпотентно |
| 7 | `dpm.addPersistentPreferredActivity()` | `util/Utils.java` `setPreferredActivity`, `ui/MainActivity.java` | заменяет persistent preferred для фильтра | ✅ идемпотентно для того же фильтра/компонента |
| 8 | `dpm.clearPackagePersistentPreferredActivities()` | `util/Utils.java` `setPreferredActivity` | очистка | ✅ идемпотентно |
| 9 | `dpm.setSystemUpdatePolicy()` | `util/Utils.java` `setSystemUpdatePolicy` | заменяет политику | 🔒 guard: сверяет `getSystemUpdatePolicy().getPolicyType()` — не меняет, если тип тот же |
| 10 | `dpm.setScreenCaptureDisabled()` | `util/Utils.java` `disableScreenshots` | заменяет флаг | ✅ идемпотентно |
| 11 | `dpm.setStatusBarDisabled()` | `pro/ProUtils.java` | заменяет флаг | ✅ идемпотентно |
| 12 | `dpm.setSystemSetting()` / `setGlobalSetting()` | `util/Utils.java` (brightness/timeout/timezone) | **перезаписывает** значение | ✅ идемпотентно (устанавливает абсолютное значение) |
| 13 | `dpm.setDeviceOwnerLockScreenInfo()` | `ui/MainActivity.java` `syncDeviceOwnerLockScreenInfo` | **перезаписывает** текст | ✅ идемпотентно (`null` = сброс) |
| 14 | `dpm.setRecommendedGlobalProxy()` | `util/Utils.java` `setProxy` | заменяет прокси (`null` = сброс) | ✅ идемпотентно |
| 15 | `BluetoothAdapter.enable()/disable()` | `util/Utils.java` `applyEarlyNonInteractivePolicies`, `service/StatusControlService.java` | изменяет состояние | 🔒 guard: сверяет `isEnabled()` перед изменением |
| 16 | `WifiManager.setWifiEnabled()` | `service/StatusControlService.java` | изменяет состояние | 🔒 guard: сверяет `isWifiEnabled()` перед изменением |
| 17 | `pm.setComponentEnabledSetting()` (LauncherAlias) | `util/Utils.java` `setDefaultLauncher`/`clearDefaultLauncher` | изменяет состояние компонента | 🔒 guard: сверяет `getComponentEnabledSetting()` |
| 18 | `Settings.Secure.putString(ENABLED_ACCESSIBILITY_SERVICES, …)` | `util/SystemUtils.java` `autoSetAccessibilityPermission` | **перезаписывает весь список** сервисов | ⚠️ замечание — см. §4 |
| 19 | `dpm.wipeData()` / `dpm.reboot()` | `util/Utils.java` `factoryReset`/`reboot` | необратимо | ✅ по природе — выполняется один раз, после подтверждения (см. `04-security-mdm.md`) |
| 20 | `activity.startLockTask()` / `stopLockTask()` | `pro/ProUtils.java`, `ui/LockActivity.java` | изменяет режим | ✅ `stopLockTask` предваряется проверкой `getLockTaskModeState`/`isInLockTaskMode` |

---

## 3. Уже устранённые инциденты (историческая справка)

| № | Проблема | Симптом | Исправление |
|---|---|---|---|
| 1 | `setResetPasswordToken()` уничтожал активный токен | «reset token is not active» при сбросе PIN | `initPasswordReset()` идемпотентен: `isResetPasswordTokenActive()` + `resetTokenIssued` (`activeContext.md` §0.0.14) |
| 2 | `setPasswordMinimum*()` «протекали» между режимами | после STRONG более слабый режим требовал символы/цифры | `resetPasswordMinimums()` перед применением (`Utils.setPasswordMode`) |
| 3 | `setLockTaskFeatures` с неверной маской | киоск-политики не применялись, Recents не блокировался | исправлена маска флагов (`progress.md`) |

---

## 4. Открытые замечания (не блокируют, к сведению)

### 4.1. `autoSetAccessibilityPermission()` перезаписывает список accessibility-сервисов

`util/SystemUtils.java`:
```java
Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        packageName + "/" + className);   // ПЕРЕЗАПИСЬ всего списка
Settings.Secure.putString(cr, Settings.Secure.ACCESSIBILITY_ENABLED, "1");
```
**Риск:** если на устройстве уже включены другие accessibility-сервисы (специальные
возможности пользователя), вызов их «затрёт». Сейчас это осознанно (включается только
собственный сервис MDM), но метод **не идемпотентен по смыслу набора**.

**Рекомендация (при касании темы):** читать текущее значение `ENABLED_ACCESSIBILITY_SERVICES`,
добавлять свой сервис к списку (не заменяя), либо явно документировать, что список ведётся MDM.

### 4.2. `setOrientation` меняет ориентацию активити

`util/Utils.java` `setOrientation` вызывает `activity.setRequestedOrientation(...)`.
Идемпотентно по значению (same value = no-op на уровне системы), но при частых вызовах
может приводить к пересозданию активити — вызывать только при изменении конфигурации.

---

## 5. Применение правила (для нового кода)

При добавлении модифицирующего вызова Android API в клиент:

1. Определить, зависит ли результат от предыдущего состояния (stateful) или не идемпотентен.
2. Если да — **обязательно** добавить перед вызовом проверку (getter/`is*`) либо флаг «уже применено».
3. Для «наборных» API (списки) — **дополнять**, а не перезаписывать, если это не осознанное решение.
4. Задокументировать в таблице §2 (этот файл) при добавлении нового stateful-вызова.
