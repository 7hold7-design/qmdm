# План реализации: «Экран всегда включён» (STAY_ON_WHILE_PLUGGED_IN)

> **Версия:** 1.0 (2026-12-10). **Режим скилла:** В. Внутренний Tech Spec.
> **Статус:** ✅ реализовано; сборка/тесты/линт пройдены; **выкачено на прод (`10.79.1.182`/`qmdm.qrity.kz`) и прогон на `RF8N90KMN9J` пройден (2026-12-10): ВКЛ → `stay_on_while_plugged_in`=`7`, ВЫКЛ → `0`, 0 FATAL.**
> **Область:** Android-клиент (`ServerConfig`, `ScreenOnPolicy`, `Utils`), панель
> (`ConfigurationForm.tsx`, `types/index.ts`). Backend — **без изменений** (контракт уже готов).
> **Связанные документы:** `03-api-contracts.md` (§3.1, §4.3), `01-android-client.md`
> (§1.1, §2.13), `04-security-mdm.md` (§3, §4), `06-frontend-modern-web.md` (§2, §4.3).

---

## 1. Задача

Администратор в панели включает флаг «Экран всегда включён (на зарядке)». Устройство перестаёт
гасить экран, пока подключено к источнику питания (сеть/USB/беспроводная зарядка). Выключение
флага снимает политику (возврат к штатному засыпанию по таймауту).

Решение владельца: **только системная настройка** `Settings.Global.STAY_ON_WHILE_PLUGGED_IN`
(без `FLAG_KEEP_SCREEN_ON` на окне лаунчера).

## 2. Контекст «as-is» (проверено по коду 2026-12-10)

Поле контракта **`kioskScreenOn` уже полностью объявлено на backend, но не применяется**:

| Слой | Файл | Состояние |
|---|---|---|
| БД | `configurations.kiosk_screen_on BOOLEAN` (миграция `V4`) | ✅ есть (nullable) |
| Backend DTO | `ConfigurationRequest.kioskScreenOn`, `ConfigurationResponse.kioskScreenOn` | ✅ есть |
| Backend DTO устройства | `dto/hmdm/ServerConfig.kioskScreenOn` | ✅ есть |
| Backend mapping | `mapper/ServerConfigMapper` → `boolOrFalse(getKioskScreenOn())` | ✅ шлёт клиенту |
| Backend service | `ConfigurationService` → `config.setKioskScreenOn(...)` | ✅ сохраняет |
| Backend тест | `DeviceMappersTest.booleanFlagsDefaultToFalse` | ✅ ассертит `false` |
| **Android DTO** | `launcher/json/ServerConfig.java` | ❌ **поля нет** — значение отбрасывается |
| **Android применение** | — | ❌ не применяется (`FLAG_KEEP_SCREEN_ON` используется только транзиентно при загрузке/обновлении) |
| **Панель** | `types/index.ts`, `ConfigurationForm.tsx` | ❌ тумблера нет |

**Опорные паттерны проекта:**
- «управляемая политика с откатом» — `Utils.applySafeBootPolicy(lock, ctx)` (при `false` ограничение явно снимается);
- Device Owner задаёт `Settings.Global` — `Utils.setTimeZone` (`dpm.setGlobalSetting(admin, Settings.Global.AUTO_TIME_ZONE, ...)`);
- «чистая политика + JVM-тест» — `util/FileAccessPolicy` + `FileAccessPolicyTest`;
- неинтерактивные политики состояния — `Utils.applyEarlyNonInteractivePolicies` (вызывается из
  `InitialSetupActivity` и `MainActivity.applyEarlyPolicies`).

## 3. Платформенные факты

| # | Факт | Вывод |
|---|---|---|
| 1 | `Settings.Global.STAY_ON_WHILE_PLUGGED_IN` — битовая маска `BatteryManager.BATTERY_PLUGGED_{AC=1, USB=2, WIRELESS=4}`; `0` = штатное засыпание | Значение политики: `"7"` / `"0"` |
| 2 | Device Owner меняет ключ через `DevicePolicyManager.setGlobalSetting` (API 21+); `minSdk 24` → guard не нужен | Пишем под `isDeviceOwner` |
| 3 | Ключ не всегда в allowlist на всех сборках → `SecurityException` возможен | `try/catch` → `WARN` в `RemoteLogger`, без падения (управляемая деградация) |

## 4. Решение

1. **Клиент.** `ServerConfig.kioskScreenOn` (Boolean) + `isKioskScreenOn()`.
   Чистая `ScreenOnPolicy.stayOnWhilePluggedInValue(boolean)` → `"7"`/`"0"`.
   `Utils.setStayOnWhilePluggedIn(boolean, Context)` (guard DO, try/catch), вызов из
   `applyEarlyNonInteractivePolicies` (рядом с `setScreenTimeoutPolicy`).
   **Обратимость:** `false` → `"0"` (по образцу `applySafeBootPolicy`).
2. **Панель.** Тип `kioskScreenOn?: boolean`; тумблер в карточке «Режим киоска» (**видим всегда** —
   вынесен **вне** блока «Включить режим киоска», как `runDefaultLauncher`: настройка действует и без
   киоска); дефолт `false`; загрузка из `existingConfig.kioskScreenOn`. `payload = {...formData}` → поле уедет само.
3. **Backend.** Без изменений (см. §2). Форма маршрутов не меняется → `api-surface.txt` не трогаем.
4. **Миграции БД.** Не требуются.

## 5. Изменяемые файлы

| # | Файл | Что |
|---|---|---|
| 1 | `android/.../json/ServerConfig.java` | поле + getter/setter + `isKioskScreenOn()` |
| 2 | `android/.../util/ScreenOnPolicy.java` (новый) | чистая логика значения |
| 3 | `android/.../util/Utils.java` | `setStayOnWhilePluggedIn` + вызов |
| 4 | `android/src/test/.../util/ScreenOnPolicyTest.java` (новый) | unit-тесты |
| 5 | `frontend/src/types/index.ts` | `kioskScreenOn?` |
| 6 | `frontend/src/pages/ConfigurationForm.tsx` | дефолт + загрузка + тумблер |

## 6. Проверка (Definition of Done)

- Android: `:app:compileMasterReleaseJavaWithJavac` → `:app:testMasterReleaseUnitTest` →
  `:app:lintMasterRelease` → `:app:assembleMasterRelease`.
- Frontend: `npm run typecheck:all`, `npm run lint`.
- **Обязательный прогон на `RF8N90KMN9J`:** включить флаг в панели → синхронизация →
  `adb shell settings get global stay_on_while_plugged_in` = `7`; выключить → `0`; **0 FATAL**,
  Device Owner сохранён.
- R8: keep не меняется (`launcher/json/**` уже под правилом); новых DTO вне пакета нет.

## 7. Безопасность (`04-security-mdm.md`)

- Поле несекретное, персональных данных не содержит; в логи значения не выводятся (кроме факта сбоя).
- Опасной/необратимой операцией не является (экран/питание, обратимо флагом).
- Роль на запись конфигурации прежняя (`device:write`) — новых прав нет.

## 8. Выкатка и откат

Порядок: backend (без изменений) → панель → APK → устройство. Миграций нет — откат кода
безопасен. Откат панели — снять поле из формы; откат клиента — предыдущий APK (поле игнорируется,
настройка остаётся на устройстве до смены флага).
