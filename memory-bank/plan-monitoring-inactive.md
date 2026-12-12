# Tech Spec — Compliance-код «мониторинг неактивен» (P3)

**Версия:** 1.1 · **Дата:** 2026-12-13 · **Статус:** ✅ реализовано, выкачено на прод и проверено на устройстве
**Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим В — ГОСТ не требуется)
**Основание:** запрос владельца (Telegram, 2026-12-12): «`blockUnlistedApps` и снимок экрана зависят от
включённого accessibility; `AccessibilityServiceHelper.ensureEnabled` умеет включать, но состояние наружу
не отдаётся → предлагаю код `MONITORING_INACTIVE`».
**Правила:** `00 §3.6` (спецификация для 2+ слоёв), `01 §2.13` (accessibility: включение, список, `WRITE_SECURE_SETTINGS`),
`01 §2.14/§2.15` (G10: `canPerformGestures`, пейсинг кадров), `01 §2.28` (порядок политик до отчёта G9),
`02 §4/§6a` (Flyway, DTO), `03 §4.2/§4.11` (контракты), `04 §1.2/§3/§7` (секреты, опасные действия, аудит).

---

## 1. Задача и проверяемые требования

**Проблема.** Мониторинг foreground-приложений (`blockUnlistedApps`, §2.19) и удалённый снимок экрана
(`REQUEST_SCREENSHOT`, G10, §2.13) работают **только** при активном `CheckForegroundAppAccessibilityService`.
Клиент включает сервис сам (`AccessibilityServiceHelper.ensureEnabled`), но если права
`WRITE_SECURE_SETTINGS` нет либо сервис выключен системой/пользователем — мониторинг молча не работает,
а панель об этом не знает. Слепую зону мы уже ловили вручную; нужен контроль в отчёте и compliance.

| # | Требование (проверяемое) |
|---|---|
| **R1** | Устройство сообщает в отчёте о безопасности фактическое состояние accessibility: `accessibilityEnabled` = `true`, если компонент MDM присутствует в `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` **и** `ACCESSIBILITY_ENABLED = 1`; иначе `false`. Источник — существующий `AccessibilityServiceHelper.isEnabled(context)`, новых разрешений не требуется |
| **R2** | Устройство сообщает, **может ли оно вообще** включить сервис: `accessibilityCanEnable` = `AccessibilityServiceHelper.canWriteSecureSettings(context)` (без `WRITE_SECURE_SETTINGS` включение невозможно — это и есть неустранимая слепая зона) |
| **R3** | Сервер сохраняет оба факта в `devices` (nullable): `security_accessibility_enabled`, `security_accessibility_can_enable`; `null` = «устройство не сообщало» (старый APK), **не** «выключено» |
| **R4** | Compliance: код **`MONITORING_INACTIVE`** выдаётся, когда конфигурация опирается на accessibility (`blockUnlistedApps = true`) **и** устройство сообщило `accessibilityEnabled = false`. При `blockUnlistedApps = false` нарушения нет (политика не требует мониторинга) |
| **R5** | Если данных нет (`accessibilityEnabled = null`) — состояние `UNKNOWN`, а не нарушение (как у `ENCRYPTION_DISABLED`: «нет данных» ≠ «нарушено») |
| **R6** | Панель: в карточке устройства — индикатор «Мониторинг (accessibility): вкл / выкл / нет данных» и, при `accessibilityEnabled = false`, явное пояснение причины: «право `WRITE_SECURE_SETTINGS` не выдано» (если `canEnable = false`) либо «сервис выключен, включится при следующей синхронизации» (если `canEnable = true`) |
| **R7** | Панель: нарушение отображается штатным бейджем соответствия (label-map) и **не** дублируется отдельным тумблером политики — как `DEVICE_ROOTED`, у этого кода выключателя нет (root/отсутствие права обходят политику) |
| **R8** | Аддитивность контракта: `api-surface.txt` **без диффа** (добавляются поля DTO и одна колонка БД) — Contract Guard зелёный |
| **R9** | Прогон на тестовом устройстве `RF8N90KMN9J` (парка нет — `techContext.md` §3.0): выключить сервис → синхронизация → в БД `f`, в панели «выкл» + нарушение `MONITORING_INACTIVE` при `blockUnlistedApps = true` |

**Вне объёма (обсуждаемо, §8):** отдельный флаг конфигурации «требовать мониторинг»; проверка бита
`CAN_TAKE_SCREENSHOT`; жёсткая блокировка кнопки снимка в панели.

## 2. Изменения по слоям (порядок выкатки: БД → backend → панель → APK → устройство)

| Слой | Что меняется |
|---|---|
| **БД (Flyway)** | `V50__device_security_accessibility.sql`: `ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_accessibility_enabled BOOLEAN;` и `… security_accessibility_can_enable BOOLEAN;` + `COMMENT ON COLUMN`. Аддитивно, без DEFAULT: `null` = «не сообщено» |
| **Backend (приём)** | `dto/hmdm/DeviceSecurityReport`: поля `accessibilityEnabled`, `accessibilityCanEnable` (Boolean, nullable, `@JsonIgnoreProperties(ignoreUnknown = true)` уже есть); `model/Device`: два `@Column(name = …)`; `service/DeviceSecurityService`: сохранять **как есть**, без нормализации `null` (образец — `totpEnabled`, V49) |
| **Backend (compliance)** | `service/ComplianceService`: новый код `MONITORING_INACTIVE` в списке кодов; оценка по R4/R5 — `blockUnlistedApps` берётся из конфигурации устройства, состояние — из `devices.security_accessibility_enabled` |
| **Backend (DTO панели)** | `dto/DeviceDTO`: `securityAccessibilityEnabled`, `securityAccessibilityCanEnable` (аддитивно) |
| **Панель** | `types/index.ts`: `securityAccessibilityEnabled?: boolean \| null` (+ `…CanEnable`); `pages/DeviceDetail.tsx`: индикатор + пояснение причины (R6); label-map кода `MONITORING_INACTIVE` рядом с существующими кодами соответствия; колонка в списке — по решению владельца (§8) |
| **Android-клиент** | `helper/SecurityPolicyManager`: в собираемый `DeviceSecurityReport` добавить `accessibilityEnabled = AccessibilityServiceHelper.isEnabled(context)`, `accessibilityCanEnable = AccessibilityServiceHelper.canWriteSecureSettings(context)`; `json/DeviceSecurityReport`: два поля + геттеры/сеттеры (без `@JsonProperty` — имена сохраняются keep-правилом R8, `01 §1.4.1`) |

## 3. Контракты

**Контур устройств `/rest/**` (R21 `POST /rest/devicesecurity/public/{number}`) — аддитивно:**

| DTO | Поле | Тип | Смысл |
|---|---|---|---|
| `dto/hmdm/DeviceSecurityReport` | `accessibilityEnabled` | `Boolean` (nullable) | `true/false` — фактическое состояние сервиса; `null` — не сообщено |
| | `accessibilityCanEnable` | `Boolean` (nullable) | может ли клиент включить сервис (есть `WRITE_SECURE_SETTINGS`) |

**Контур панели `/api/**`:**

| DTO | Поле / код | Тип |
|---|---|---|
| `dto/DeviceDTO` (ответы `GET /api/devices*`) | `securityAccessibilityEnabled` | `Boolean` (nullable) |
| | `securityAccessibilityCanEnable` | `Boolean` (nullable) |
| compliance | `MONITORING_INACTIVE` | код нарушения (рядом с `ENCRYPTION_DISABLED`, `VPN_NOT_ACTIVE`, `CERT_MISSING`, `BLUETOOTH_UNEXPECTED_DEVICE`, `DEVICE_ROOTED`) |

**БД:** `devices.security_accessibility_enabled`, `devices.security_accessibility_can_enable` (`BOOLEAN`, nullable).
**Форма маршрутов не меняется** → `backend/api/api-surface.txt` без диффа (Contract Guard зелёный, R8).
**TS ↔ Java:** имена полей совпадают слово в слово (`03 §5`); при изменении DTO — обновить `03-api-contracts.md`
§4.2/§4.11 в том же изменении.

## 4. Инварианты безопасности (обязательно к сохранению)

1. **Никаких новых разрешений и секретов.** Состояние accessibility читается без прав; в отчёт уходят только факты (Boolean).
2. **`null` ≠ `false`.** Старый APK поля не сообщает → «нет данных», а не «выключено» (иначе ложные нарушения на парке).
3. **Код без выключателя** (как `DEVICE_ROOTED`, `01 §2.28`): отсутствие права или выключенный сервис обходят политику, поэтому флага «не проверять мониторинг» быть не должно.
4. **Порядок в `ConfigUpdater.updatePolicies()`:** политики, влияющие на поля отчёта G9, применяются **до** `applySecurityPolicies()` (правило `01 §2.29`, зафиксировано после дефекта 2026-12-12). Новых политик здесь не появляется, но при правке `updateRemoteLogConfig`/`ensureEnabled` порядок не нарушать.
5. **Данные устройства недоверенные:** принимаются только `Boolean`/`null`; строки от устройства в логику оценки не попадают.
6. **Логи без чувствительного:** событие — «monitoring inactive (accessibility)», без путей и имён пакетов, без значений прав (`04 §1.2`).
7. **Никаких новых опасных действий:** код только информирует, на устройстве ничего принудительно не меняется.
8. **Нельзя «лечить» бейдж ослаблением политики:** при отсутствии `WRITE_SECURE_SETTINGS` клиент не должен отключать `blockUnlistedApps` ради зелёного статуса — состояние показывается как есть.

## 5. Матрица трассируемости

| Требование | Реализация | Метод испытаний | Критерий |
|---|---|---|---|
| R1 | `SecurityPolicyManager` → `AccessibilityServiceHelper.isEnabled(context)` | прогон: выключить сервис → синхронизация | в БД `security_accessibility_enabled = f` |
| R2 | `SecurityPolicyManager` → `canWriteSecureSettings(context)` | прогон с выданным и отозванным `WRITE_SECURE_SETTINGS` | поле в отчёте меняется соответственно |
| R3 | Flyway V50 + `Device` + `DeviceSecurityService` | `DeviceSecurityAccessibilitySchemaTest` (сверка колонок с SQL миграции) | тест зелёный; `null` сохраняется как `null` |
| R4 | `ComplianceService` → код `MONITORING_INACTIVE` | конфигурация с `blockUnlistedApps = true` + выключенный сервис | панель показывает нарушение `MONITORING_INACTIVE` |
| R5 | `ComplianceService` → `UNKNOWN` при `null` | устройство без поля (старый APK) | нарушения нет, статус UNKNOWN |
| R6 | `DeviceDetail.tsx`: индикатор + пояснение причины | визуальная проверка в панели на том же устройстве | «выкл» + верная причина (право/сервис) |
| R7 | label-map бейджа соответствия | панель: карточка и список | код человекочитаем, отдельного тумблера нет |
| R8 | аддитивные поля DTO + колонки БД | `gradlew test` (Contract Guard `ApiSurfaceSnapshotTest`) | `api-surface.txt` без диффа |
| R9 | весь контур | прогон на `RF8N90KMN9J` | отчёт, БД и панель согласованы; 0 FATAL на устройстве |

## 6. Команды проверки

```powershell
cd backend;            .\gradlew.bat test
cd frontend;           npm run typecheck:all; npm run lint; npm run build
cd qurity-mdm-android; .\gradlew.bat :app:assembleMasterRelease
                       .\gradlew.bat :app:testMasterReleaseUnitTest
                       .\gradlew.bat :app:lintMasterRelease
```

Прогон на устройстве (парка нет — это и есть полная проверка, `techContext.md` §3.0):

```powershell
# 1) выключить сервис и дождаться плановой синхронизации (в lock task force-stop не сработает)
adb shell su -c 'settings put secure enabled_accessibility_services ""'
#    ожидаем: device_log → «monitoring inactive (accessibility)», в БД security_accessibility_enabled = false,
#             в панели — «выкл» и (при blockUnlistedApps=true) нарушение MONITORING_INACTIVE
# 2) вернуть право и убедиться, что клиент сам восстанавливает сервис
adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS
# 3) проверить, что после синхронизации сервис снова активен
adb shell dumpsys accessibility | Select-String -Pattern 'QMDM'
```

## 7. План выкатки и откат

1. Бэкап исходников + safety-теги образов `pre_monitoring_inactive_<stamp>` (backend, frontend).
2. Backend: `docker compose up -d --no-deps backend` (V50 аддитивна) → пост-проверка: `/api/**` → `401`, `health` ок, в логах нет `Schema-validation`.
3. Панель: `build` + `up -d --no-deps frontend`, сверить чанк с локальной сборкой.
4. APK: `:app:assembleMasterRelease` → `adb install -r` → прогон §6 (R9).
5. **Откат:** вернуть теги образов и предыдущий APK; миграции аддитивны — откат кода откат БД не требует.

## 8. Открытые вопросы (к решению владельца)

1. **Гейт нарушения:** только при `blockUnlistedApps = true` (предложение) или всегда, когда сервис выключен?
2. **Колонка в списке устройств** (рядом с «2FA») — нужна или достаточно карточки?
3. **Бит `CAN_TAKE_SCREENSHOT`** (сервис включён, но снимки недоступны): включать в этот объём или следующим шагом?
4. **Отдельный тумблер «требовать мониторинг»** в конфигурации: предложение — не вводить (гейт по `blockUnlistedApps`, как у `DEVICE_ROOTED` — без выключателя).

## 9. Объём и порядок работ (оценка ~1 день)

| # | Шаг | Оценка |
|---|---|---|
| 1 | Клиент: поля отчёта + заполнение из `SecurityPolicyManager` (2 файла) | 1–2 ч |
| 2 | Backend: V50 + `Device`/`DeviceSecurityService` + тест-страж схемы | 1–2 ч |
| 3 | Backend: `ComplianceService` (код) + `DeviceDTO` + тесты политики оценки | 1–2 ч |
| 4 | Панель: типы, индикатор в карточке, label-map кода | 1–2 ч |
| 5 | Сборка всех слоёв, выкатка на прод, прогон на `RF8N90KMN9J` | 1–2 ч |



## 10. Состояние реализации (2026-12-13, ЗАВЕРШЕНО)

**Все слои реализованы, выкачены на прод и проверены на устройстве.**

- **Клиент (R1/R2):** `json/DeviceSecurityReport` — поля `accessibilityEnabled`/`accessibilityCanEnable` + аксессоры;
  `SecurityPolicyManager.applyAndReport` заполняет их из `AccessibilityServiceHelper.isEnabled` / `canWriteSecureSettings`.
- **БД и приём (R3):** `V50__device_security_accessibility.sql` (2 nullable-колонки, без DEFAULT); явные `@Column` в `Device`;
  `DeviceSecurityService.saveReport` сохраняет как есть (`null` = «не сообщено»); аддитивные поля в `dto/hmdm/DeviceSecurityReport`
  и `DeviceDTO`. Тест-страж `DeviceSecurityAccessibilitySchemaTest` (3 теста).
- **Структура оценки:** `VIOLATION_MONITORING_INACTIVE`; в `DeviceState` — компонент `accessibilityEnabled` (+ совместимые конструкторы);
  `ComplianceService.buildState` пробрасывает факт; **`CompliancePolicyDto.requireMonitoring`** выводится из `blockUnlistedApps`
  (`ComplianceService.toPolicy`).
- **Правило (R4):** `ComplianceEvaluator.evaluate` — `requireMonitoring == TRUE` **и** `accessibilityEnabled == FALSE` →
  `MONITORING_INACTIVE`; `null` (старый APK) нарушением **не** считается. Чистые тесты: 4 (`ComplianceEvaluatorTest`,
  блок «P3: accessibility-мониторинг активен»).
- **Панель (R6):** карточка «Мониторинг (accessibility): включён/выключен/нет данных» в `DeviceDetail.tsx` + причина
  «право `WRITE_SECURE_SETTINGS` не выдано» при `canEnable === false`; подпись кода в `DevicesTable.tsx`. `typecheck:all` + `lint` — без ошибок.
- **Сборки:** backend `gradlew test` → BUILD SUCCESSFUL; frontend `build` → `DeviceDetail-CjrwGWKr.js` (84 769 Б);
  Android `assembleMasterRelease + testMasterReleaseUnitTest + lintMasterRelease` → BUILD SUCCESSFUL.

### 10.1. Выкатка на прод (2026-12-13)

| Шаг | Результат |
|---|---|
| Бэкап + теги | `/home/qmdm/backups/pre_monitoring_inactive_20261213-010329/sources.tar.gz`; образы `qmdm-{backend,frontend}:pre_monitoring_inactive_20261213-010329` |
| Backend | `up -d --build --no-deps backend` → `healthy`; **Flyway `50|t`**; колонки `security_accessibility_enabled`/`security_accessibility_can_enable` созданы |
| Frontend | пересобран; чанк на проде **84 769 Б = байт-в-байт локальному**; маркеры `securityAccessibilityEnabled`, `WRITE_SECURE_SETTINGS` присутствуют |
| Пост-проверка | `/api/devices` → **401**, панель → **200** |
| APK | `adb install -r` → **Success** |

### 10.2. Прогон на устройстве `RF8N90KMN9J` (R9) — пройден

| Шаг | Действие | Результат |
|---|---|---|
| 1 | гейт ON (`block_unlisted_apps=true`), `pm revoke WRITE_SECURE_SETTINGS`, сервис выключен | устройство сообщило `acc_en=f`, `acc_can=f`; compliance: `USB_STORAGE_ENABLED,` **`MONITORING_INACTIVE`**`,DEVICE_ROOTED` ✔ |
| 2 | `pm grant WRITE_SECURE_SETTINGS`, гейт OFF | клиент **сам** восстановил сервис (`acc_en=t`), нарушение **очистилось** (свежий отчёт) ✔ |
| 3 | состояние сервиса | `dumpsys accessibility` → `isDefault=true`, `capabilities=161` (снимок+жесты) ✔ |

**Инженерные уроки прогона (для будущих проверок на этом стенде):**
1. **Broadcast `UPDATE_CONFIGURATION` из `adb shell` не доставляется** клиенту: динамический ресивер не экспортирован
   (`targetSdk 34+`), отправитель — shell. Форсировать синхронизацию перезапуском процесса (`am force-stop` + HOME) —
   в активном lock task **тоже** блокируется (`pidof` не меняется).
2. **Рабочий триггер синхронизации — установка APK** (`adb install -r` → процесс стартует → `Configuration updated` +
   `Device security report sent`) либо **периодический `PushNotificationWorker`** (порядок минут).
3. **Восстановление состояния делать напрямую**, не ожидая воркера: `settings put secure enabled_accessibility_services <component>`
   + `settings put secure accessibility_enabled 1` (значения без пробелов — кавычки не нужны).
4. **SQL/скрипты на прод — только файлом** (`.sql` + `docker cp` + `psql -f`): вложенные кавычки через PowerShell
   искажаются; скрипты предварительно прогонять через `sed -i 's/\r$//'` (CRLF ломает `set -u`).
