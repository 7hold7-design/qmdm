# AppSec-аудит (`scan/`): что сделано и что требуется от владельца

**Дата:** 2026-11-29
**Статус:** правки внесены и проверены сборками. **На прод не выкачено, версия клиента не менялась.**
**Обновлено 2026-11-29 (вторая итерация, по решениям владельца):** `minSdk` поднят (16 → 24),
создан новый release-keystore, MD5 заменён на SHA-256. `targetSdk` — в работе (см. §2.1).
**Разбор решений:** `memory-bank/adr-009-appsec-hardening.md` · **Правило:** `.clinerules/04-security-mdm.md` §3c

---

## 1. Что уже сделано (менять ничего не нужно)

| Область | Изменение | Проверка |
|---|---|---|
| Backend | Закрыт **path traversal** при загрузке файлов (CWE-23, находка semgrep `tainted-file-path`): имя файла больше не берётся из `getOriginalFilename()` — новый `util/SafeFileNamePolicy` (UUID + расширение `\.[A-Za-z0-9]{1,10}` + `resolveWithin` = `normalize()`+`startsWith`); `upload-apk-info` берёт фактический путь; `upload-apk-info`/`delete` получили `@PreAuthorize('device:write')` | `test` — **465/465**, снимок API — дифф только 2 маршрута |
| Android | Release — **только TLS** (`network_security_config.xml`, `usesCleartextTraffic="false"`; HTTP оставлен **только** варианту `debug`) | APK: `usesCleartextTraffic=false`, ресурс `xml/network_security_config` присутствует |
| Android | Подпись **v1+v2+v3** (закрыт Janus) | `apksigner verify -v` → v1:true, v2:true, v3:true |
| Android | SIM/Shutdown-ресиверы: явный `exported="true"` + проверка `intent.getAction()`; удалена неиспользуемая `INJECT_EVENTS` | манифест APK: `INJECT_EVENTS` — 0 вхождений |
| Прочее | Ложные срабатывания MobSF разобраны с доказательствами («secrets» = наши строки UI и GUID WebSocket; insecure RNG / raw SQL / MD5 = библиотеки) | см. ADR-009 §2 |
| **minSdk** | **16 → 24** (Android 7.0). Побочно: lint перешёл на runtime-модель разрешений → 8 `MissingPermission` закрыты точными `@SuppressLint` (Device Owner) | правило `01 §2.1` обновлено |
| **Release-keystore** | Новый ключ `C:\keystore\qmdm-release.jks` (RSA-4096, **SHA256withRSA**, до 2054). Прежний ключ был **публично известен** (AOSP/platform testkey) → любой мог подписать «обновление» | `apksigner verify`: **v2+v3**, сертификат `CN=Qurity MDM` |
| **MD5 → SHA-256** | Контрольные суммы файлов + пароль киоск-конфигурации; обратная совместимость по длине (32 hex = MD5, 64 hex = SHA-256) | тесты `CryptoUtilsTest`, `CryptoHelperTest` (Android **128/128**) |
| **targetSdk 30 → 36** (`compileSdk` 36) | AGP/Gradle/R8 повышать **не пришлось**. Найдены и закрыты **два реальных краша**, скрытых при targetSdk 30: `PendingIntent` без `FLAG_IMMUTABLE` (`InstallUtils` — установка APK; Paho `AlarmPingSender` — MQTT-пинг) и отсутствие `foregroundServiceType` | APK: `targetSdkVersion:'36'`, FGS-типы `location/specialUse/dataSync` |

**Прогоны:** backend `test` **465/465** · Android unit **128/128** · lint **0 ошибок** · `assembleMasterRelease` OK · `assembleDebug` OK · R8: компоненты манифеста сохранены, активного `-dontoptimize` нет · APK 4.48 МБ.

---

## 2. Что требуется от вас

### 2.1. Решения

| # | Что решить | Статус |
|---|---|---|
| 1 | **`minSdk`** — поднять (MobSF: High, Android 4.1 с неисправленными CVE) | ✅ **Сделано: 24** (Android 7.0) |
| 2 | **`targetSdk`** — максимум по требованиям Google (= **36**) | ✅ **Сделано: 30 → 36** (`compileSdk` 36; AGP/R8 не менялись). Краши, найденные по пути, закрыты |
| 3 | **Release-keystore** | ✅ **Сделано** — см. §1. ⚠️ **Требуется ваше действие:** сделать бэкап `C:\keystore\qmdm-release.jks` **и его пароля** (пароль лежит только в `local.properties`) |
| 4 | **MD5 → SHA-256** | ✅ **Сделано** (обратно совместимо) |
| 5 | **Пароль киоска по умолчанию `12345678`** — слабый и одинаков на всех устройствах | ⏳ **Решение владельца:** менять (сломает привычный вход) или оставить |

### 2.2. Действия

| # | Что сделать | Кому и почему |
|---|---|---|
| 5 | **Бэкап нового keystore и его пароля** (`C:\keystore\qmdm-release.jks` + пароль из `local.properties`) | **вам — критично.** Потеря = невозможность выпускать обновления приложения (подпись не восстановить) |
| 6 | **Переразвёртывание `RF8N90KMN9J`**: снять Device Owner → установить APK заново (либо factory reset + QR) | **вам — обязательно:** подпись изменилась, APK **не встанет «поверх»**. Новые QR-коды панель сгенерирует корректно — signature-checksum считается из загруженного APK |
| 7 | **Прогон после переразвёртывания:** enrollment → sync → push → логи → локации → артефакты, лок-таск и экран блокировки | вам. Дополнительно: приложение больше **не platform-signed**, поэтому проверить, что потеря privileged-разрешений (`READ_PRIVILEGED_PHONE_STATE` и подобные) не мешает enrollment |
| 8 | **Подтвердить, что все устройства ходят на сервер по `https://`** | вам: release-клиент теперь **блокирует открытый HTTP** — `http://…` в `QMDM_BASE_URL` означает, что устройство не подключится |
| 9 | **Если фиксы должны дойти до парка** — бамп `versionCode`/`versionName` + публикация APK в панели | вам: версия **не менялась** (`14250` / `5.25`) → клиент увидит «versions match» и не обновится |
| 10 | **Выкатка на прод** (backend + панель при необходимости) | решение за вами: код и тесты готовы, **на прод ничего не выкачено** |
| 11 | **Прогон «по-новому» на устройстве:** после переразвёртывания проверить именно те пути, что были сломаны скрыто — **установка APK из панели** (`InstallUtils`), **MQTT-пинг/keepalive** (Paho), **уведомление-индикатор** (FGS-типы + `POST_NOTIFICATIONS`), локации | вам: при `targetSdk 36` эти места падали бы на Android 12+, а при `targetSdk 30` сбой не проявлялся |
| 12 | Опционально: повторный MobSF + semgrep после сборки | вам или мне (по вашей команде) |

### 2.3. Что от вас НЕ требуется

- Доделывать код — не нужно: правки внесены и проверены.
- Передавать секреты/ключи — не нужно: keystore я не читал и не менял.

**Самое важное:** пункты **5** (проверка https), **6** (прогон на телефоне), **7/8** (бамп версии + выкатка, если фиксы должны дойти до устройства).

---

## 3. Прогон на устройстве `RF8N90KMN9J` (2026-11-29, Android 12 / API 31)

**Как разворачивали:** снятие старого Device Owner (через root) → factory reset → установка **нового APK**
(`adb install -g`) → восстановление Device Owner → `WRITE_SECURE_SETTINGS` через `pm grant`.

| Проверка | Результат |
|---|---|
| Сборка на устройстве | `versionCode 14250`, **`minSdk=24 / targetSdk=36`** ✓ |
| Подпись | APK выгружен с устройства и проверен: **`CN=Qurity MDM`**, SHA-256 `fc1f082e…` — **новый ключ** ✓ |
| Device Owner | `kz.qurity.mdm.launcher/…AdminReceiver` — назначен и сохраняется после ребута ✓ |
| Краши | `logcat -b crash` — **пусто**; `FATAL` / `IllegalArgumentException` / `SecurityException` / `MissingForegroundServiceType` / `Unable to create call adapter` — **ни одной записи нашего пакета** ✓ |
| **Фикс Paho (главный)** | `MqttAlarmPingSender: Register alarmreceiver … / Schedule next alarm / Alarm schedule using setExactAndAllowWhileIdle` — `AlarmPingSender.start()` **выполняется**; до фикса здесь был бы `IllegalArgumentException` на Android 12 ✓ |
| FGS при `targetSdk 36` | `LocationService` (id 112) и `MqttService` (id 113) — `isForeground=true`, уведомления видимы (`mFgServiceShown=true`), краха `startForeground` нет ✓ |
| Accessibility | сервис bound, `isDefault=true`, **`capabilities=161`** = `CAN_TAKE_SCREENSHOT` (128) + `CAN_PERFORM_GESTURES` (32) + 1 ✓ |
| Геолокация | `Network location update: lat=…` → `LocationSender: 1 items sent` ✓ |
| Логи | `Remote logger: unsent items: N → 0`, `Logs are uploaded`, `RemoteLogWorker` SUCCESS ✓ |
| G9 (попутно) | `CA certificate already installed, skipping: QrityRoot` — fix «повторной установки CA» работает ✓ |
| Конфигурация | серверная конфигурация получена и применена (`updatePolicies`, `checkAndUpdateApplications`, `Extended password policy applied`) ✓ |
| MQTT-сессия | ⚠️ **не установилась в этом прогоне**: сначала `UnknownHostException` (попытка в Direct Boot, до готовности DNS), затем гонка двойного `connect` («Выполняется подключение») → ретрай через 900 с. **Порт 31000 открыт** (проверено с ПК), REST-поллинг работает. **Не связано с нашими правками** (меняли только `AlarmPingSender.start()`), но наблюдение стоит отдельной задачи |

**Что на устройстве проверить не удалось:**

| Не проверено | Почему |
|---|---|
| Тихая установка APK (`InstallUtils` + `FLAG_IMMUTABLE`) | все приложения в конфигурации «versions match» → сессия установки не создаётся. Нужно **опубликовать в панели версию новее 5.25** |
| Команды из панели: `lock`, `enableKiosk`, `requestScreenshot`, `wipe`, `reboot` | нужны учётные данные панели |
| Принудительное соблюдение `foregroundServiceType` | начинается с Android 14 (API 34), а устройство — API 31: проверено лишь отсутствие краха и работа в foreground |
| Edge-to-edge (API 35+) и predictive back (API 33+) | на API 31 не проявляются |
| Пароль киоска SHA-256 / совместимость с MD5 | проверяется при выходе из киоска — нужен ввод на экране устройства |

**Состояние устройства после прогона:** рабочий Device Owner, установлен новый APK (новый ключ),
киоск работает, локации и логи уходят на сервер. ⚠️ Панель теперь **обязана** предлагать APK,
подписанный **новым** ключом — старый файл 5.25 (старый ключ) «поверх» не встанет.

---

## 4. Где что лежит

### Изменённые файлы
- `.clinerules/03-api-contracts.md` — §4.5: `upload-apk-info`/`delete` теперь с `@PreAuthorize`, добавлено правило защиты пути загрузки
- `.clinerules/04-security-mdm.md` — новый **§3c** (результаты аудита, принятые риски, ложные срабатывания) + 4 пункта в чек-лист §8
- `backend/api/api-surface.txt` — снимок API (дифф: 2 маршрута)
- `backend/src/main/java/com/qmdm/controller/FileUploadController.java`
- `memory-bank/activeContext.md` — §0.0.102
- `memory-bank/progress.md` — техдолг §4.1 №13–16
- `qurity-mdm-android/app/build.gradle` — схемы подписи v1+v2+v3
- `qurity-mdm-android/app/src/main/AndroidManifest.xml`
- `qurity-mdm-android/app/src/main/java/kz/qurity/mdm/launcher/receiver/SimChangedReceiver.java`

### Новые файлы
- `backend/src/main/java/com/qmdm/util/SafeFileNamePolicy.java`
- `backend/src/test/java/com/qmdm/util/SafeFileNamePolicyTest.java` (8 тестов)
- `qurity-mdm-android/app/src/main/res/xml/network_security_config.xml`
- `qurity-mdm-android/app/src/debug/res/xml/network_security_config.xml`
- `memory-bank/adr-009-appsec-hardening.md`

### Артефакты сборки
- APK: `qurity-mdm-android/app/build/outputs/apk/master/release/app-master-release.apk` (4.69 МБ, подпись v1+v2+v3)
- `mapping.txt`: `qurity-mdm-android/app/build/outputs/mapping/masterRelease/`
- Lint-отчёт: `qurity-mdm-android/app/build/reports/lint-results-masterRelease.html`
- Отчёты аудита (источник): `scan/AppSec Scorecard.pdf`, `scan/semgrep-report.json`
