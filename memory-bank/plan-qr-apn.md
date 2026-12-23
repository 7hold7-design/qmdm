# План реализации: APN в QR — применение точки доступа при развёртывании (bootstrap)

> **Статус:** ✅ **РЕАЛИЗОВАНО И ВЫКАЧЕНО (2026-12-21).** Миграций БД **нет**.
> Backend: `dto/QrApnRequest` + `QrPayloadRequest.apn` + ключ `kz.qurity.mdm.APN` в
> `QrProvisioningService` (зарезервирован; `BuiltPayload.apnNames/apnSource`; пароль не возвращается)
> + `GroupController` (ручной APN → APN конфигурации при `apnOverrideEnabled=true`).
> Панель: блок «APN для развёртывания» в генераторе + строка сводки.
> Клиент: `Const.QR_APN_ATTR`, чистая `util/QrApnPolicy` (**6** JVM-тестов), `ApnPolicyManager.applyBootstrap`,
> `helper/ApnBootstrapManager`, хранение JSON в `SettingsHelper`, сохранение из `AdminReceiver.updateSettings`
> и применение в `GetServerConfigTask` **до** первой синхронизации.
> Проверки: backend `QrProvisioningServiceTest` **22/22**; Android `testMasterReleaseUnitTest` +
> `assembleMasterRelease` — BUILD SUCCESSFUL; панель `typecheck:all`/`lint`/`build` — 0.
> Выкатка: теги `pre_qrapn_20261221-222653-{backend,frontend}`; APK установлен на `RF8N90KMN9J`
> (md5 APK на устройстве = локальному, Device Owner сохранён, 0 FATAL).
> **Осталось (владелец):** сквозной прогон bootstrap-APN — развёртывание «чистого» устройства по
> новому QR (в тестовом состоянии конфигурация уже есть, поэтому путь bootstrap не включается).
> **Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим **В**).
> **Область:** backend (`QrPayloadRequest`, `QrProvisioningService`, `QrPayloadDto`),
> Android-клиент (`Const`, `AdminReceiver`, новый `helper/ApnBootstrapManager` + чистая
> `util/QrApnPolicy`), панель (`pages/admin/GroupQr.tsx`). Миграций БД **нет**.
> **Связанные документы:** `.clinerules/03-api-contracts.md` (§3 R1/§3.1/§4.15),
> `.clinerules/01-android-client.md` (§1.1, §1.3 секреты, §2.6 сеть), `.clinerules/04-security-mdm.md`
> (§1.2, §4), `memory-bank/plan-group-qr.md` (§11.5 — постановка), `memory-bank/adr-010-apn-override.md` (V39).

---

## 1. Задача

Сделать так, чтобы точка доступа (APN) **прописывалась и активировалась на устройстве сразу при
развёртывании** — до первой синхронизации конфигурации. Причина: на закрытом контуре мобильные данные
нужны, чтобы устройство вообще дошло до сервера, а «APN из конфигурации» приезжает **после**
синхронизации — замкнутый круг (разобран в `plan-group-qr.md` §11.5).

## 2. Контекст «as-is» (проверено по коду)

| Слой | Факт |
|---|---|
| Backend | `QrProvisioningService` кладёт в `PROVISIONING_ADMIN_EXTRAS_BUNDLE`: `BASE_URL`, `SECONDARY_BASE_URL`, `SERVER_PROJECT`, `DEVICE_ID` (опц.), `DEVICE_ID_USE`, `GROUP`, `CONFIG`, Wi-Fi (`PROVISIONING_WIFI_*`), `extraBundle`. **APN — нет** |
| Панель | генератор QR (страница «Генератор QR-кода») собирает эти параметры; у выбранной конфигурации есть `apnSettings` + `apnOverrideEnabled` |
| Android | `AdminReceiver.updateSettings` читает extras по ключам `Const.QR_*` в настройки; APN из **конфигурации** применяет `helper/ApnPolicyManager.apply(config)` из `ConfigUpdater.updatePolicies()` (V39): `addOverrideApn` + `setOverrideApnsEnabled`, нужны **Device Owner** и **API 28+** |
| Android | `ApnPolicyManager.reconcile` **убирает** записи, которых нет в конфигурации (владелец override-записей — конфигурация) |

## 3. Решения

### 3.1. Формат передачи — один ключ `kz.qurity.mdm.APN` с JSON

Значение — **JSON-массив** объектов (1..N), поля совпадают с клиентским `json/ApnSettings`
(переиспользуем тип, он уже `@JsonIgnoreProperties(ignoreUnknown = true)`): `entryName`, `apn`,
`user`, `password`, `mcc`, `mnc`, `authType`, `apnTypes`, `protocol`, `roamingProtocol`,
`carrierEnabled`, `mcc/mnc` как строки.

Отклонено: несколько flat-ключей (`kz.qurity.mdm.APN.NAME`, …) — громоздко и не расширяемо;
CSV — пароль и значения содержат разделители, ошибки разбора неотличимы от данных.

### 3.2. Где применять на клиенте — сразу после провижининга, до сети

Новый `helper/ApnBootstrapManager` (Android-часть) + чистая `util/QrApnPolicy` (разбор/нормализация/
решение). Точки вызова:

1. `AdminReceiver.onProfileProvisioningComplete` → после `updateSettings` (в тот момент DPC уже
   Device Owner) — через `BackgroundRunner.run(...)`, потому что телефония может быть ещё не готова;
2. `MainActivity.startServices()` — повтор на каждом старте, **пока конфигурация не получена**
   (страховка от «телефония не готова» и от перезагрузки).

Guard'ы: `Build.VERSION.SDK_INT >= 28` и `Utils.isDeviceOwner(context)`; иначе — `WARN` и выход
(управляемая деградация, как в `ApnPolicyManager`). Значения (в т.ч. пароль) **в лог не пишутся**.

### 3.3. Передача владения конфигурации (handover)

QR-APN — **bootstrap**, а не второй «владелец»:

| Фаза | Поведение |
|---|---|
| До первого успешного sync | записи QR применены, `setOverrideApnsEnabled(true)`; флаг `qrApnApplied=true` (несекретный, в `SharedPreferences`) |
| Первый успешный sync | дальше владелец — конфигурация: работает `ApnPolicyManager.reconcile` |
| Совпадающие записи | сопоставление по ключу `entryName + apn` (тот же `ApnPolicy.key`), поэтому при **одинаковых** параметрах запись **не пересоздаётся** (меняется максимум подпись) — «мигания» связи нет |
| Конфигурация без APN (`apnOverrideEnabled=false`) | QR-запись **убирается** вместе с `setOverrideApnsEnabled(false)` — иначе «бутстрап» существовал бы вечно и расходился с панелью |

**Следствие для администратора (обязательно к сообщению в UI):** APN из QR нужно **продублировать
в конфигурации группы**, иначе после первой синхронизации он будет снят как «не описанный в
конфигурации». Правило: QR — довести устройство до сервера, конфигурация — держать состояние.

### 3.4. Панель: APN берётся из конфигурации или задаётся вручную

- чекбокс **«Взять APN из выбранной конфигурации»** (доступен, если у конфигурации
  `apnOverrideEnabled=true` и есть записи) — тогда генератор кладёт её точки как есть;
- либо ручной ввод: **имя точки**, **APN**, пользователь, пароль, **MCC**, **MNC**, тип авторизации,
  типы APN (маска), протокол;
- если у конфигурации APN есть, но **не включён** — показывается предупреждение (иначе после sync
  запись будет снята);
- приоритет на сервере: `apn` из запроса → APN выбранной конфигурации (если включён) → нет.

### 3.5. Безопасность

- **Пароль APN — учётные данные:** передаётся в QR (иного пути для провижининга нет), но
  **никогда** не логируется и не возвращается в ответе панели; в аудите — только имя точки.
- QR-код становится **носителем учётных данных** (как Wi-Fi WPA-ключ) — его нельзя публиковать;
  это требование фиксируется в справке страницы.
- Ключ `kz.qurity.mdm.APN` **добавляется в зарезервированные** (`RESERVED_EXTRA_KEYS`): свободный
  ввод extra bundle его не подменяет.

---

## 4. Контракт

| Элемент | Где | Значение |
|---|---|---|
| Ключ QR | `PROVISIONING_ADMIN_EXTRAS_BUNDLE` | `kz.qurity.mdm.APN` — JSON-массив APN (см. §3.1) |
| Константа клиента | `Const.QR_APN_ATTR` | `"kz.qurity.mdm.APN"` |
| DTO запроса | `QrPayloadRequest.apn` (объект, опц.) | `entryName` (@NotBlank, ≤64), `apn` (@NotBlank, ≤100), `user` (≤64), `password` (≤64), `mcc` (`^\d{2,3}$`), `mnc` (`^\d{2,3}$`), `authType` (0..3), `apnTypes` (≥0, маска), `protocol`/`roamingProtocol` (0..2) |
| DTO ответа | `QrPayloadDto` | + `apnName` (для сводки, **без пароля**), `apnSource` (`CONFIG`/`MANUAL`/`NONE`) |
| Behavior | `QrProvisioningService` | приоритет: `apn` из запроса → APN конфигурации (если `apnOverrideEnabled=true` и есть записи) → ключ отсутствует; ключ зарезервирован |
| Клиент | `util/QrApnPolicy` (чистая) + `helper/ApnBootstrapManager` | разбор/нормализация + применение override APN (§3.2/§3.3) |
| `api-surface.txt` | — | **форма маршрутов не меняется** (только поля DTO) → диффа нет |

## 5. Клиент (Android) — состав работ

| Артефакт | Роль |
|---|---|
| `Const.QR_APN_ATTR` | ключ extras |
| `util/QrApnPolicy` | **чистые** функции: `parse(String)` (терпимо: пусто/битый JSON → пусто + признак ошибки), `normalize(...)`, `shouldApply(...)`; **JVM-тесты** |
| `helper/ApnBootstrapManager` | `apply(context, json)`: guard'ы (API 28+, Device Owner), `addOverrideApn`/`updateOverrideApn` по ключу, `setOverrideApnsEnabled(true)`, лог **без значений** (`APN (QR): applied=N, enabled=true`) |
| `AdminReceiver.updateSettings` | сохраняет JSON в настройки (как остальные `QR_*`), выставляет флаг «есть bootstrap-APN» |
| `AdminReceiver.onProfileProvisioningComplete` | запускает применение через `BackgroundRunner` |
| `MainActivity.startServices()` | повтор, пока конфигурация не получена (флаг снимается после первого успешного sync) |
| Общий билдер | `ApnPolicyManager.buildApn(...)` сделать доступным для bootstrap (общий код сборки `ApnSetting`, DRY) |

## 6. Панель — состав работ

| Артефакт | Роль |
|---|---|
| `pages/admin/GroupQr.tsx` | блок «APN (для развёртывания)»: чекбокс «взять из конфигурации» + поля (имя, APN, пользователь, пароль, MCC, MNC, тип авторизации, типы APN, протокол); пароль — `type="password"` с «показать» |
| `types/index.ts` | `GroupQrRequest.apn`, `GroupQrPayload.apnName/apnSource` |
| Сводка результата | строка «APN: <имя> (из конфигурации / задан вручную / нет)» + предупреждение, если у конфигурации APN не включён |
| Справка | предупреждение: «APN из QR нужен, чтобы устройство дошло до сервера; продублируйте его в конфигурации группы, иначе после первой синхронизации он будет снят» |

## 7. Проверки

- **backend:** `QrProvisioningServiceTest` + новые: ключ `kz.qurity.mdm.APN` присутствует и является
  валидным JSON; поля сохраняются; **пароль не попадает в `QrPayloadDto`**; ключ зарезервирован
  (extra bundle его не подменяет); APN из конфигурации берётся только при `apnOverrideEnabled=true`.
- **клиент:** `QrApnPolicyTest` (JVM: разбор массива/одного объекта, битый JSON, пусто, нормализация),
  `:app:assembleMasterRelease` + `:app:testMasterReleaseUnitTest` + `:app:lintMasterRelease`.
- **панель:** `typecheck:all` / `lint` / `build`.
- **прогон на `RF8N90KMN9J` (обязателен, парка нет):** применить QR-APN → в логе
  `APN (QR): applied=1`; `dumpsys device_policy` / состояние override APN подтверждает запись;
  мобильные данные поднимаются **до** синхронизации; после sync (та же точка в конфигурации) —
  `APN applied: …` и запись **не пересоздаётся** (подпись совпала); при выключенном APN конфигурации —
  bootstrap снят (`override APNs disabled`). Откат: снять APN из конфигурации.
- **выкатка:** backend → панель → APK (`adb install -r`) → прогон; теги `pre_*`, бэкапы исходников.

## 8. Матрица трассируемости

| Требование | Реализация | Проверка | Критерий |
|---|---|---|---|
| APN применяется **до** первой сети | `ApnBootstrapManager` из `onProfileProvisioningComplete`/`startServices` | прогон на устройстве | в логе `APN (QR): applied=1` до `Configuration updated`; данные поднимаются |
| Формат ключа совпадает у сервера и клиента | `kz.qurity.mdm.APN` (JSON) + `Const.QR_APN_ATTR` | backend-тест + клиентский парсер | JSON разбирается, поля на месте |
| Пароль APN не утекает | DTO без пароля, логи без значений | backend-тест + ревью | в `QrPayloadDto` и логах пароля нет |
| Свободный ввод не подменяет APN | ключ в `RESERVED_EXTRA_KEYS` | backend-тест | `ignoredExtraKeys` содержит ключ |
| Записи не «мигают» при handover | общий ключ `entryName+apn` + подпись | прогон: 2 синхронизации подряд | вторая синхронизация → `already up to date` |
| Панель не оставляет администратора без подсказки | сводка + предупреждение | UI-проверка | видно источник APN и предупреждение о дублировании |

## 9. Риски и ограничения

1. **Готовность телефонии** во время провижининга — лечится отложенным вызовом + повтором на старте.
2. **QR-ёмкость:** payload растёт (~+250 Б); при прогоне замерить плотность QR; при необходимости
   снизить уровень коррекции `M → L` (генератор печатает сам, сканирование «чистым» устройством).
3. **Пароль APN в QR** — носитель учётных данных: не публиковать; правило фиксируется в справке и в
   `04-security-mdm.md`.
4. **Расхождение с конфигурацией** (QR-APN не продублирован) → после sync запись снимается; это
   осознанное решение (§3.3), администратор предупреждён в UI.
5. **Bootstrap не должен переживать смену владельца конфигурацией** — иначе появится второй источник
   истины; поэтому снятие при `apnOverrideEnabled=false` обязательно (тест-критерий §7).

---

## 10. Дефект «при развёртывании по QR Wi-Fi не отключается» (2026-12-22) — ИСПРАВЛЕНО

**Жалоба владельца:** при развёртывании по QR Wi-Fi не гасится; приходится выключать его вручную,
чтобы устройство ушло на APN.

### 10.1. Что нашёл прогон на устройстве (SM-A315F, Android 10 / API 29)

Обнаружен **запрет платформы**, а не только логическая ошибка:

```
I/WifiService( 1245): setWifiEnabled not allowed for uid=10235   ← отказ платформы
W/QurityMDM: Wi-Fi radio not disabled (accepted=false, apiLevel=29)
DIAG: apnStored=true, roaming='true', deviceOwner=true, apiLevel=29, targetSdk=36
DIAG: QR APN entries=1 (Qurity)
```

`WifiManager.setWifiEnabled(false)` **всегда возвращает `false` и ничего не делает**, если приложение
имеет `targetSdk ≥ 29`: исключение («Deprecation Exemptions: Device Owner (DO), Profile Owner (PO) and
system apps») есть только в **новых** версиях Android и в Android 10 **не действует** — проверено на
устройстве (Device Owner подтверждён: `dumpsys device_policy` → `kz.qurity.mdm.launcher/AdminReceiver`;
`CHANGE_WIFI_STATE` выдан, AppOps `allow=true`). Формулировка платформы — javadoc `setWifiEnabled`
в SDK-исходниках (`sources/android-35/android/net/wifi/WifiManager.java`).

**Следствие:** первая версия исправления (условие `apnApplied` вместо `roamingRequested && apnApplied`)
убрала ошибку в **условии**, но симптом «Wi-Fi остаётся включённым» вызывал именно запрет платформы:
APN применялся (`APN applied: added=0, updated=1, removed=0, total=1`), а выключение радио молча не
срабатывало — и логировалось как успех (урок «проверять факт применения чтением»).

### 10.2. Что сделано (только клиент)

1. **Условие гашения** приведено к спецификации: Wi-Fi гасится, когда **APN реально применён**
   (`apnApplied`); роуминг для этого не нужен. WARN `Wi-Fi left on: APN was not applied…` — только
   если APN был запрошен, но не применён. Добавлена явная запись `APN (QR): no bootstrap payload
   stored, skipping`, когда данных в QR нет (иначе прогон не отличить от «код не выполнялся»).
2. **Факт применения проверяется чтением** (`isWifiEnabled`, ожидание до 3 с) — ложного
   «Wi-Fi disabled» больше нет.
3. **Резерв для Android 10** (`disableWifiNetworks`): Device Owner становится владельцем
   Wi-Fi-конфигураций (`DevicePolicyManager.setGlobalSetting(admin,
   Settings.Global.WIFI_DEVICE_OWNER_CONFIGS_LOCKDOWN, "1")`) и отключает настроенные сети —
   устройство уходит на мобильный канал. **Проверено на устройстве:** `disableNetwork(0)=true`,
   `activeNet=cellular`. Радио Wi-Fi при этом остаётся включённым — ограничение платформы; оно
   попадает в лог (`Wi-Fi radio not disabled (…), switching networks instead`), а не маскируется.
   Резерв выполняется **только при включённых мобильных данных** (`Utils.isMobileDataEnabled`) —
   гасить единственный канал связи нельзя; уже отключённые сети пропускаются (идемпотентно).
4. **Места вызова** из §3.2 восстановлены: `AdminReceiver.onProfileProvisioningComplete` (сразу
   после `updateSettings` — DPC уже Device Owner) и `MainActivity.startServices` (пока конфигурация
   не получена) — через `BackgroundRunner` (применение APN резолвит прокси — сетевой вызов).

### 10.3. Границы (важно для парка)

| Версия | Поведение |
|---|---|
| **Android 10 (API 29)** | Полностью выключить радио приложением **нельзя** (запрет платформы). Достигается цель bootstrap — устройство работает через **мобильный канал** (Wi-Fi-сеть отключена). |
| **Android 11+** | `setWifiEnabled` для Device Owner разрешён → Wi-Fi гасится целиком (`Wi-Fi disabled (APN bootstrap: mobile channel is up)`). |

**Замечание для владельца:** если нужно **полное** отключение радио и на Android 10, единственный
рабочий путь — приложение с `targetSdk ≤ 28` (для него платформа сохраняет прежнее поведение).

**Замер границы targetSdk (2026-12-22, `RF8NA0A7SPB`, Android 10) — независимый тестовый APK
(собран без Gradle: `javac` + `d8` + `aapt` + `apksigner`, удалён после прогона):**

| Сборка | Вызов `setWifiEnabled(false)` | `wifi_on` после |
|---|---|---|
| `targetSdk=28` | **`accepted=true`** (принят) | **`0`** — Wi-Fi выключен |
| `targetSdk=30` | `accepted=false` (отвергнут) | `1` — Wi-Fi остался включённым |

Device Owner для legacy-пути **не требуется** — ограничение платформы привязано к `targetSdk`
приложения, а не к привилегиям. Поэтому:
- **занижать `targetSdk` основного приложения нельзя** (откат AppSec-харденинга ADR-009: `targetSdk`
  управляет поведением всего приложения, а не только Wi-Fi; плюс требование Google Play — 36);
- корректный вариант — **микропомощник** (APK на десяток строк, `targetSdk 28`, `CHANGE_WIFI_STATE`),
  вызываемый лаунчером по `signature`-разрешению (оба APK подписаны одним keystore — проверено:
  `fc1f082e…`), устанавливаемый из каталога приложений. Это отдельное решение со спецификацией.

**`UserManager.DISALLOW_CONFIG_WIFI` (`no_config_wifi`) — Wi-Fi НЕ выключает:** по документации SDK это
запрет пользователю **менять точки доступа через Settings** (радио не затрагивается). На Android 13+
есть `DISALLOW_CHANGE_WIFI_STATE` (`no_change_wifi_state`) — запрет **пользователю** включать/выключать
Wi-Fi (действует и на airplane mode), т.е. «замок», а не гашение; право DO пользоваться API сохраняется.
Оба значения уже доступны в каталоге панели.

**Backend/панель не менялись** — контракт QR и форма маршрутов без изменений.

