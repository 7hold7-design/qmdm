# ADR-009. Харденинг по результатам AppSec-аудита (MobSF + Semgrep)

**Дата:** 2026-11-29
**Статус:** принято, реализовано (backend + Android-клиент); выкатка и прогон на устройстве — по §4.
**Контекст:** в `scan/` лежат два отчёта аудита: `AppSec Scorecard.pdf` (MobSF v4.6.9 по APK
`app-master-release.apk`, QMDM Agent 5.25: 39/100, 3 High / 22 Medium) и `semgrep-report.json`
(SAST по каталогу `backend/`: 1 ERROR).

## 1. Что признано реальным дефектом и закрыто

### 1.1. Backend: path traversal при загрузке файлов (CWE-23) — ЗАКРЫТО

**Находка semgrep:** `java.spring.security.injection.tainted-file-path` —
`FileUploadController.java:110` (путь строится из данных запроса).

**Первопричина глубже строки из отчёта.** Имя файла на диске собиралось из недоверенного
имени, пришедшего от клиента:

```java
extension = originalFilename.substring(originalFilename.lastIndexOf(".")); // «всё после точки»
String fileName = UUID.randomUUID() + extension;
Path filePath = uploadPath.resolve(fileName);
```

`substring(lastIndexOf("."))` пропускает разделители пути: для `a.b/../../../../srv/x`
расширение равно `.b/../../../../srv/x`, а `resolve(...)` нормализуется **за пределы**
каталога загрузки → произвольная запись файла процессом backend. Эндпоинты доступны роли
с правом `device:write`.

**Решение:** класс `com.qmdm.util.SafeFileNamePolicy` (чистые функции):
- `safeExtension(...)` — только `\.[A-Za-z0-9]{1,10}`, иначе пусто;
- `safeFileName(...)` — `UUID` + безопасное расширение (ввод клиента в имя не попадает);
- `resolveWithin(dir, name)` — `normalize()` + `startsWith(dir)` (двойная защита).

Плюс `FileUploadController.uploadFileInternal` возвращает `record StoredFile(response, path)`,
и `upload-apk-info` берёт **фактический путь** вместо реконструкции из строки URL — это убрало
и код, на который указывал semgrep. `upload-apk-info` и `delete` получили
`@PreAuthorize("hasAuthority('device:write')")` (в снимке API были `[public]`).

### 1.2. Android: открытый HTTP-трафик — ЗАКРЫТО

`android:usesCleartextTraffic="true"`, `network_security_config` отсутствовал. Панель и файлы
отдаются по HTTPS, MQTT идёт отдельным TCP-каналом (Paho), `DownloadManager` в клиенте
**не используется** → необходимости в открытом HTTP на боевом контуре нет.

**Решение:** `res/xml/network_security_config.xml` (`base-config cleartextTrafficPermitted="false"`,
`debug-overrides` с user-CA только для debuggable-сборок) + `usesCleartextTraffic="false"` +
`android:networkSecurityConfig`. Для локальной LAN-отладки разрешение сохранено **отдельным
файлом варианта `debug`** (`src/debug/res/xml/network_security_config.xml`): release строгий,
а `QMDM_BASE_URL=http://…` в dev продолжает работать.

### 1.3. Android: подпись релиза — ЗАКРЫТО (Janus)

Схемы подписи не задавались вовсе → MobSF зафиксировал подпись **только v1**
(«vulnerable to Janus Vulnerability»). В `app/build.gradle` явно включены
`enableV1Signing`/`enableV2Signing`/`enableV3Signing`.

**Что осталось владельцу:** сам ключ подписи (`QMDM_KEYSTORE_PATH`, по умолчанию
`C:\keystore\samsung.platform`) — vendor-ключ, сертификат которого подписан MD5
(«Certificate algorithm vulnerable to hash collision»). Gradle-настройкой это не решается:
нужен **отдельный release-keystore** (RSA-4096, `SHA256withRSA`), а это меняет отпечаток
подписи и QR-поле `PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM`.

### 1.4. Android: экспорт ресиверов SIM/Shutdown — ЗАКРЫТО

`SimChangedReceiver` и `ShutdownReceiver` не имели `android:exported` (неявный экспорт).
Проставлен `android:exported="true"` **явно** (без него система не доставит событие: отправитель —
другой UID) и добавлена проверка действия в `SimChangedReceiver.onReceive` — реагируем только
на `TelephonyManager.ACTION_SIM_STATE_CHANGED`, а не на любой интент с подходящими extras.

### 1.5. Android: неиспользуемая `INJECT_EVENTS` — УДАЛЕНО

Разрешение объявлялось, но не использовалось (жесты G10 — через `dispatchGesture`;
`.clinerules/01 §2.14` прямо запрещает `INJECT_EVENTS`). Удалено из манифеста.

## 2. Находки, признанные ложными / неприменимыми (с доказательством)

| Находка | Доказательство |
|---|---|
| «Hardcoded secrets»: `enter_admin_password`, `wrong_password` | Это **наши строки UI** (диалог пароля администратора, `values*/strings.xml:95`, 13 локалей), а не секреты |
| «Hardcoded secrets»: `258EAFA5-E914-47DA-95CA-C5AB0DC85B11` | Магический GUID рукопожатия WebSocket (RFC 6455) — публичная константа |
| «Hardcoded secrets»: `library_zxingandroidembedded_author` | Метаданные библиотеки zxing (JourneyApps) |
| «Hardcoded secrets»: `3071c871…`, `7d73d21f…`, `trNZd9Iv…` | В исходниках проекта **не найдены** (grep по `backend/`, `frontend/`, `app/src`, `lib/src`, `assets`, `res`) → внутренности сторонних библиотек после R8 |
| «Insecure Random Number Generator» | В нашем коде только `SecureRandom`; `new Random`/`Math.random` отсутствуют |
| «SQLite … raw SQL query» (в т.ч. `DetailedInfoWorker.java`) | Наши запросы параметризованы (`execSQL(SQL, new Object[]{…})`, `rawQuery(SQL, new String[]{…})`); конкатенации нет |
| «MD5 / SHA-1 weak hash» (`b7/m.java`, `u1/f.java`) | Обфусцированные библиотеки (в т.ч. Digest-Auth OkHttp, где MD5 предписан RFC 2617) |
| «App logs information» (длинный список файлов) | Логирование штатное (`RemoteLogger`); правило «не логировать секреты» действует (`04-security-mdm.md` §1.2) |

> MD5 **остаётся** в осознанном контракте контрольных сумм загружаемых файлов
> (`.clinerules/01 §2.3`): это проверка целостности от порчи, а не граница безопасности.
> Переход на SHA-256 — отдельное согласованное изменение (backend + клиент одновременно).

## 3. Принятые риски (не «чиним» — фиксируем явно)

| Что | Почему нельзя/не нужно менять |
|---|---|
| `MainActivity` `launchMode="singleInstance"` | Требование лаунчера: единственный экземпляр HOME-активности (`.clinerules/01 §2.2`) |
| `activity-alias LauncherAlias` `exported=true` | HOME-алиас обязан быть экспортированным, иначе не станет лаунчером |
| `InitialSetupActivity` / `MdmChoiceSetupActivity` / `AdminReceiver` `exported=true` + `BIND_DEVICE_ADMIN` | Точки Android Enterprise (`ADMIN_POLICY_COMPLIANCE`, `GET_PROVISIONING_MODE`) и админ-ресивер; `BIND_DEVICE_ADMIN` — protection level **signature** |
| `PluginApiService` `exported=true` | Контракт публичного SDK (`lib`): плагины подключаются неявным интентом. Защита — не манифестом, а `PluginApiAccessPolicy` + закрытый `queryConfig()` (техдолг №30/№33) |
| `CheckForegroundAppAccessibilityService`, `SystemJobService`, `DiagnosticsReceiver`, `ProfileInstallReceiver` | Системные/библиотечные компоненты, защищены `signature`-разрешениями (`BIND_ACCESSIBILITY_SERVICE`, `BIND_JOB_SERVICE`, `DUMP`) |
| Внешнее хранилище (`MANAGE_EXTERNAL_STORAGE`, `requestLegacyExternalStorage`) | Функциональность киоска: выгрузка файлов, обновления, обои |
| `minSdk 16` (Android 4.1) | **Открытое решение владельца**: подъём minSdk меняет парк устройств и конфликтует с `01 §2.1` |
| `targetSdk 30` | Модернизация до 34 задевает типы foreground-сервисов — отдельная задача |

**Положительные результаты (сохранять):** SSL certificate pinning присутствует; user/device
trackers не обнаружены.

## 4. Проверка

| Проверка | Как | Результат |
|---|---|---|
| Backend | `.\gradlew.bat test` (в т.ч. новый `SafeFileNamePolicyTest`), `.\gradlew.bat updateApiSnapshot` | см. §5 |
| Снимок API | дифф `api/api-surface.txt` | **2 маршрута**: `DELETE /api/files/delete` и `POST /api/files/upload-apk-info`: `[public]` → `[hasAuthority('device:write')]` |
| Android | `:app:testMasterReleaseUnitTest`, `:app:lintMasterRelease`, `:app:assembleMasterRelease` | см. §5 |
| Подпись | `apksigner verify -v --print-certs <apk>` | ожидается v2+v3 (v1 AGP не добавляет при `minSdk ≥ 24`) |
| Устройство | прогон на `RF8N90KMN9J`: enrollment → sync → push → логи → локации → артефакты → ребут | обязательно (release: только HTTPS) |
| Повторный аудит | пересобрать APK и повторно прогнать MobSF + semgrep | подтверждение «до/после» |

## 5. Результаты прогонов (2026-11-29)

| Что | Результат |
|---|---|
| `updateApiSnapshot` | `BUILD SUCCESSFUL`; дифф `api-surface.txt` — ровно **2 маршрута** (`[public]` → `[hasAuthority('device:write')]`) |
| Backend `test` | **465/465**, 0 падений (457 + `SafeFileNamePolicyTest` **8**). Первый прогон уронил один тест-ожидание: для `…evil.war` расширение корректно равно `.war` (сегменты пути отбрасываются) — ожидание исправлено, поведение верное |
| Android `:app:testMasterReleaseUnitTest` | **120/120**, 0 падений |
| Android `:app:lintMasterRelease` | ошибок **0** (`abortOnError true` — сборка прошла) |
| Android `:app:assembleMasterRelease` | `BUILD SUCCESSFUL` (2 м 58 с). APK **4.69 МБ** (было 4.47 МБ: добавились блоки подписи v2+v3 — это ожидаемо) |
| `apksigner verify -v` | **v2: true, v3: true**, v1 — `false` (**AGP пропускает v1 при `minSdk ≥ 24`**: она нужна только Android 5.0–6.0; все поддерживаемые устройства проверяют подпись схемой v2). Сертификат — **новый**: `CN=Qurity MDM` (SHA-256 `fc1f08…`), `SHA256withRSA` |
| APK-манифест (`aapt2 dump xmltree`) | `usesCleartextTraffic=false`, `networkSecurityConfig=@0x7f140003`, `INJECT_EVENTS` — **0 вхождений**, `SimChangedReceiver exported=true` |
| Ресурс в APK (`aapt2 dump resources`) | `resource 0x7f140003 xml/network_security_config` — присутствует |
| R8 (`mapping.txt`) | `ShutdownReceiver`/`SimChangedReceiver`/`PluginApiService`/`RemoteControlService`/`MainActivity`/`MqttService` — имена **сохранены**; `configuration.txt` — активного `-dontoptimize` нет, `-optimizationpasses`/`-allowaccessmodification` есть |
| Android `:app:assembleDebug` | `BUILD SUCCESSFUL` (debug-вариант с открытым HTTP собирается) |

## 6. Решения владельца 2026-11-29 и что реализовано

| Решение | Реализация | Статус |
|---|---|---|
| `minSdk` поднять | **16 → 24** (Android 7.0). Следствие: lint переключился на модель runtime-разрешений → 8 новых `MissingPermission`; закрыты точными `@SuppressLint` с обоснованием (Device Owner) | ✅ сделано |
| `targetSdk` — максимум по требованиям Google | **30 → 36**, `compileSdk` 34 → **36** (Play требует 36 с 31.08.2026). **Повышать AGP/Gradle не потребовалось** — `compileSdk 36` принимается и AGP 8.1.2 (проверено `--dry-run`), поэтому **версия R8 не менялась**. Понадобились: явный `android:exported` (+4 компонента), `FLAG_IMMUTABLE` в двух `PendingIntent` (**краш на Android 12+**), `foregroundServiceType` + типизированные FGS-разрешения (**краш `startForeground` на Android 14+**), `POST_NOTIFICATIONS` | ✅ **сделано** (прогон на устройстве — за владельцем) |
| MD5 → SHA-256 | Контрольные суммы файлов (backend `FileUploadController` → `sha256Hex`; клиент `CryptoUtils.matchesChecksum`) и пароль киоск-конфигурации (`ConfigurationService` → `sha256Hex`; `CryptoHelper.matchesPasswordHash`). **Обратная совместимость по длине**: 32 hex = MD5, 64 hex = SHA-256 | ✅ сделано |
| Новый release-keystore | `C:\keystore\qmdm-release.jks` — RSA-4096, `SHA256withRSA`, alias `qmdm-release`, срок до 2054; значения — в `local.properties` (gitignored). `app/build.gradle`: блок `signingConfigs.release`, дефолтный путь обновлён, фейковых паролей нет | ✅ сделано |

### 6.1. Последствия смены ключа (важно)

1. **Сертификат больше не MD5** → High-находка MobSF «Certificate algorithm vulnerable to hash collision» закрыта по существу.
2. Прежний ключ — **AOSP/Samsung platform testkey** (`CN=Android, O=Android, L=Mountain View…`, SHA-256 `c8a2e9bc…`); он **публично известен**, то есть любой мог подписать «обновление». Это была реальная уязвимость, а не формальность.
3. **Установка «поверх» невозможна**: APK с новой подписью не встанет на устройство со старой. Устройство требует **переразвёртывания** (снять Device Owner и установить заново либо factory reset + QR). Парка нет — одно тестовое устройство.
4. **Signature-checksum для QR изменится** — backend считает его из загруженного APK (`ApkSignatureService`), поэтому новые QR автоматически корректны; в панель нужно опубликовать **новый** APK.
5. **Приложение больше не platform-signed** → signature/privileged-разрешения (`READ_PRIVILEGED_PHONE_STATE` и подобные) автоматически не выдаются. `WRITE_SECURE_SETTINGS` выдаётся `adb shell pm grant` при развёртывании (как и раньше, `01 §2.13`). **Проверка на устройстве обязательна.**

### 6.2. Как `targetSdk 36` был сделан по факту (и что осталось устройству)

> **Главный урок:** ожидание «AGP 8.1.2 не соберёт `compileSdk 36`» **не подтвердилось** — вместо
> апгрейда тулчейна (и смены версии R8, которой опасались) понадобились правки в манифесте и коде.
> Проверка заняла один `--dry-run`; **предположение о блокере стоило бы отдельной рискованной ступени.**

| Шаг | Что сделано | Как проверено |
|---|---|---|
| 1. Проверка блокера | `compileSdk`/`targetSdk` = 36 при AGP 8.1.2 / Gradle 8.5 | `assembleMasterRelease --dry-run` → `BUILD SUCCESSFUL` ⇒ **AGP/R8 не менялись** |
| 2. Манифест (targetSdk ≥ 31) | явный `android:exported="true"` для `MainActivity`, `InitialSetupActivity`, `AdminReceiver`, `CheckForegroundAppAccessibilityService` | lint при `targetSdk 36` перестал ругаться |
| 3. `foregroundServiceType` (targetSdk ≥ 34) | `LocationService` → `location`; `RemoteControlService` → `specialUse` (+ подтип-`property`); `MqttService` → `dataSync`; типизированные `FOREGROUND_SERVICE_*` + `POST_NOTIFICATIONS` | `aapt2 dump xmltree` → типы `0x8` / `0x40000000` / `0x1` |
| 4. **Краши, скрытые при `targetSdk 30`** | `FLAG_IMMUTABLE` в `InstallUtils.createIntentSender` (**установка APK**) и в vendored Paho `AlarmPingSender` (**MQTT-пинг**); патч Paho описан в `FORK-NOTES.md` | найдено ревизией всех `PendingIntent` (было 3, у одного флаг был) |
| 5. Итог сборки | `testMasterReleaseUnitTest` + `lintMasterRelease` + `assembleMasterRelease` | `BUILD SUCCESSFUL`, **128/128** тестов, lint **0 ошибок**; APK: `targetSdkVersion:'36'` |

**Осталось владельцу (нужен живой прогон, статикой не проверяется):**

1. **Установка APK из панели**, **MQTT-пинг/keepalive**, **уведомление-индикатор** (FGS + `POST_NOTIFICATIONS`), локации — именно те пути, что были сломаны скрыто.
2. **Тихий bootstrap разрешений Device Owner'ом** (`DevicePolicyManager.setPermissionGrantState`) вместо 8 `@SuppressLint("MissingPermission")` — отдельный шаг: меняет поведение, нужен прогон.
3. **Edge-to-edge (API 35+)** и **predictive back** — визуальное поведение киоска проверить на устройстве; `enableOnBackInvokedCallback` не включался, поэтому перехват BACK в киоске пока работает по-старому.
4. Лок-таск, экран блокировки, снимок экрана, удалённое управление, артефакты — общий регресс-прогон.

**Почему не одной правкой.** AGP + R8 + `targetSdk` одновременно дают три источника регрессий,
неразличимых в одном прогоне; в проекте уже действует правило «не переходить на новый файл правил
вместе с другими изменениями» (`01 §1.4.3`).

### 6.3. Что осталось открытым

| Пункт | Кому |
|---|---|
| Прогон на `RF8N90KMN9J` и **переразвёртывание** (новый ключ) | владельцу |
| `targetSdk 36` — ступени 1–4 из §6.2 | следующая сессия (код + прогоны) |
| Публикация нового APK в панели (+ бамп версии, иначе клиент не обновится) | владельцу |
| Слабый пароль киоска по умолчанию `12345678` | решение владельца |
| Резервная копия нового keystore и его пароля (пароль лежит только в `local.properties`) | владельцу — **обязательно**, иначе обновления приложения будут невозможны |





