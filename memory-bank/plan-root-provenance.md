# План — детект root (compliance `DEVICE_ROOTED`) + провенанс сборки клиента

> **Версия:** 1.0 · **Дата:** 2026-12-11 · **Статус:** реализация
> **Автор спеки:** скилл `tech-spec-writer` (режим В — внутренний Tech Spec).
> **Основание:** разбор стороннего APK `monitor_safe_mobile.apk` (`ru.niisokb.mcc`) —
> у конкурента есть проверка рута (`kingoroot.com`) и **провенанс сборки внутри APK**
> (`META-INF/version-control-info.textproto` с git-revision), которых нет у нас.

---

## 1. Задача

| # | Что | Зачем |
|---|---|---|
| 1 | **Детект root** → отчёт G9 → `devices.security_rooted` → compliance `DEVICE_ROOTED` + бейдж в панели | MDM управляет привилегированно; рутованное/незащищённое устройство обходит политики. У нас уже есть контур G9 (шифрование/VPN/CA) — тот же слот |
| 2 | **Провенанс**: `GIT_COMMIT` в APK → `/rest/public/sync/info` (`DeviceInfo`) → карточка устройства | парк без физического доступа: `mapping.txt` даёт стек, но не отвечает «какая сборка стоит на киоске» |

---

## 2. Решения (и почему)

| # | Решение | Почему |
|---|---|---|
| 1 | Признаки root — **чистая функция** `util/RootPolicy` (сигналы — аргумент, без Android) | тестируется в JVM (паттерн `FileAccessPolicy`/`ScreenOnPolicy`), решение отделено от ввода-вывода |
| 2 | Признаки: `su`-бинарники по путям, артефакты Magisk, пакеты менеджеров root, `Build.TYPE != "user"`, `Build.TAGS` содержит `test-keys` | локальные проверки; **Play Integrity/SafetyNet не используем** — на закрытом контуре нет GMS |
| 3 | `debuggable`-признак — из `Build.TYPE` (публичный API), **без рефлексии** к `SystemProperties` | меньше зависимости от скрытого API |
| 4 | **`DEVICE_ROOTED` — нарушение без выключателя** | это факт компрометации, а не предпочтение админа. Оценка по-прежнему только при включённой политике соответствия |
| 5 | Значение с устройства — **недоверенное**: `Boolean.TRUE.equals(...)` | `04-security-mdm.md` §2 |
| 6 | `security_rooted` — новая **nullable** колонка `devices` (миграция **V45**) | `null` = «отчёта не было», это не «не рутован»; миграция аддитивна |
| 7 | `gitCommit` — `buildConfigField` из `git rev-parse --short=12 HEAD`, fallback `unknown` | AGP-плагин VCS-info у нас не подключён; своя генерация без новых зависимостей |
| 8 | `gitCommit` уходит в **R3** и хранится в `devices.info` (JSON) | это снимок, а не история; отдельная колонка не нужна |
| 9 | Панель: код в `COMPLIANCE_LABELS` + бейдж «ROOT» + строка «Сборка клиента» в окне информации | новых экранов не требуется |

---

## 3. Изменения по слоям

### 3.1. Android-клиент
| Артефакт | Изменение |
|---|---|
| `util/RootPolicy.java` (**новый**, чистый) | `Signals` (suBinary/magiskArtifacts/rootPackage/testKeys/nonUserBuild) + `isRooted(Signals)` + списки путей/пакетов |
| `helper/SecurityPolicyManager.java` | сбор сигналов, `report.setRooted(...)`; лог — без путей |
| `json/DeviceSecurityReport.java` | + `Boolean rooted` |
| `util/DeviceInfoProvider.java` | `deviceInfo.setGitCommit(BuildConfig.GIT_COMMIT)` |
| `json/DeviceInfo.java` | + `String gitCommit` |
| `app/build.gradle` | + `buildConfigField("String", "GIT_COMMIT", …)` |
| `test/.../util/RootPolicyTest.java` (**новый**) | сигналы по одному и вместе, «чистое» устройство |

### 3.2. Backend
| Артефакт | Изменение |
|---|---|
| `dto/hmdm/DeviceSecurityReport.java` | + `Boolean rooted` |
| `dto/hmdm/DeviceInfo.java` | + `String gitCommit` |
| `model/Device.java` | + `security_rooted` (`@Column(name = "security_rooted")`) |
| `db/migration/V45__device_security_rooted.sql` | `ALTER TABLE devices ADD COLUMN IF NOT EXISTS security_rooted BOOLEAN;` |
| `service/DeviceSecurityService.java` | сохранение `rooted` + лог |
| `service/compliance/ComplianceEvaluator.java` | `VIOLATION_DEVICE_ROOTED`, поле `rooted` в `DeviceState` (+ совместимые конструкторы), правило «root → нарушение» |
| `service/ComplianceService.java` | передача `device.getSecurityRooted()` |
| `dto/DeviceDTO.java` | + `securityRooted` (MapStruct маппит по имени) |
| `service/DeviceService.java` | санитизация `gitCommit` (hex ≤ 64, иначе `null`) перед записью в `devices.info` |
| `test/.../model/DeviceSecurityRootedSchemaTest.java` (**новый**) | сверка колонок сущности с миграцией (§6a.2.8 `02-server-backend.md`) |
| `test/.../compliance/ComplianceEvaluatorTest.java` | + случаи root |

### 3.3. Панель
| Файл | Изменение |
|---|---|
| `types/index.ts` | `Device.securityRooted?: boolean \| null`; `DeviceInfo.gitCommit?: string \| null` |
| `components/DevicesTable.tsx` | `COMPLIANCE_LABELS.DEVICE_ROOTED` + бейдж «ROOT» |
| `components/DeviceInfoModal.tsx` | строка «Сборка клиента (commit)» |

### 3.4. Контракт и правила
- `03-api-contracts.md`: R3 (`DeviceInfo.gitCommit`), R21 (`DeviceSecurityReport.rooted`), `DeviceDTO.securityRooted`, список compliance-кодов (`DEVICE_ROOTED`).
- `01-android-client.md`: §2.28 — root-детект + провенанс (не логировать пути, не использовать Play Integrity).
- `api-surface.txt` — **не меняется** (маршруты те же).

---

## 4. Критерии готовности

1. Клиент отправляет `rooted` в отчёте G9 и `gitCommit` в device info; сборка содержит `BuildConfig.GIT_COMMIT`.
2. Сервер пишет `devices.security_rooted`; при обнаружении root устройство получает `VIOLATION` с кодом `DEVICE_ROOTED`.
3. Панель показывает бейдж «ROOT» и строку «Сборка клиента (commit)».
4. Тесты: backend `ComplianceEvaluatorTest` + schema-guard зелёные; клиент `RootPolicyTest` + существующие; панель `typecheck:all`/`lint`.
5. Прогон на `RF8N90KMN9J`: отчёт уходит, `security_rooted` отражает факт; `gitCommit` виден в карточке.
   **Фактический результат (2026-12-11):** устройство оказалось **рутованным** (Magisk v31.1), поэтому
   проверен **положительный** путь: `security_rooted = true`, в панели — бейдж ROOT. Добавлен реально
   найденный путь `su` (`/system_ext/bin/su`).

---

## 5. План выкатки и откат

backend → frontend → APK (`adb install -r`) → прогон на устройстве. Перед выкаткой — бэкап исходников и
safety-тег `pre_root_<stamp>`. Миграция аддитивна (nullable-колонка) — откат кода её не требует.

---

## 6. Границы

1. ~~**Положительный путь root на живом устройстве не проверяется** — тестовое устройство не рутовано, а
   рутовать рабочий киоск нельзя.~~ **Уточнено по факту пилота (2026-12-11):** стенд `RF8N90KMN9J`
   **оказался рутованным** (Magisk v31.1, `su` в `/system_ext/bin`) — положительный путь проверен на живом
   устройстве. Владельцу: рутованный Device Owner — не эталонный стенд (киоск обходится), следует снять root
   или пере-провижинить после factory reset.
2. **Play Integrity / SafetyNet не внедряем** — требуют GMS, которого на закрытом контуре нет.
3. Клиенты старых версий (без `rooted`) → `security_rooted` остаётся `null`, нарушение не фиксируется
   (совместимость по `03-api-contracts.md` §7.4).
