# 01 — Правила для Android-клиента

**Область применения:** `qurity-mdm-android/app/**`, `qurity-mdm-android/lib/**`,
любой код на Java, относящийся к MDM-клиенту.

---

## 1. Обязательные технологические требования

### 1.1. Фоновые задачи — WorkManager или BackgroundRunner

**1.1.1. Фоновая работа (скрытая, отложенная, гарантированная).**

- **Отложенная/гарантированная** фоновая работа (сеть, синхронизация, сбор телеметрии,
  ретраи, очереди «отправь позже») — через **`androidx.work.Worker`**.
- **«Запрос → немедленное продолжение в UI»**, анонимный фон и **Direct Boot-команды**
  (locked-режим) — через **`kz.qurity.mdm.launcher.util.BackgroundRunner`**:
  `execute(Params...)` (doInBackground → onPostExecute в главном потоке) и
  `run(Runnable)` (fire-and-forget). Он заменяет `AsyncTask` 1:1 (single-thread executor +
  `Handler(getMainLooper())`) и, в отличие от WorkManager, доступен до разблокировки устройства.
- **ЗАПРЕЩЕНО для фоновой работы** создавать `Service`, `IntentService`,
  `AlarmManager`-задачи, `AsyncTask` или «голые» `Thread`.
  `AsyncTask` полностью выведен из проекта (Sprint 6, 2026-11-13) — новый код на нём писать нельзя.
- **Критерий выбора:** результат нужен «сейчас же» для продолжения логики/UI → `BackgroundRunner`;
  нужна гарантия выполнения после перезапуска/в фоне → `WorkManager`.
- Периодические задачи — `PeriodicWorkRequest`; разовые — `OneTimeWorkRequest`.
- Всегда использовать уникальные имена работ: `enqueueUniqueWork` /
  `enqueueUniquePeriodicWork` с явной политикой (`ExistingWorkPolicy.REPLACE` / `KEEP`) —
  чтобы не плодить дубли задач.
- Добавлять тег `Const.WORK_TAG_COMMON` — по нему задачи управляются как группа.
- Ограничения по сети/зарядке задавать явно, если задача того требует
  (`setConstraints(Constraints.Builder()...build())`).
  - ⚠️ **`NetworkType.CONNECTED` НЕ использовать для сетевых задач клиента (дефект 2026-12-05).**
    WorkManager трактует «CONNECTED» как сеть с признаком **`VALIDATED`** (проверка доступа в
    интернет). На корпоративной APN (сервер в приватной сети) валидация не проходит
    (`PARTIAL_CONNECTIVITY`), и задача **не запускается вовсе** — `dumpsys jobscheduler` показывает
    `Unsatisfied constraints: CONNECTIVITY`. Наблюдалось: артефакты оставались «Ожидает устройство»,
    хотя сеть до сервера работает (`listFiles` через `BackgroundRunner` отвечал). Правильно:
    **сетевое ограничение не задавать**, а при сбое возвращать `Result.retry()` из `doWork()`
    (эталоны: `ArtifactUploadWorker`, `LocationSenderWorker`, `SendDeviceInfoWorker`).
    Ограничение по зарядке (`requiresCharging`) этому не подвержено — его можно использовать.
- Ошибку сети обрабатывать **возвратом статуса**, а не падением:
  `Result.retry()` для временных сбоев, `Result.failure()` — когда ретрай бессмысленен.
  Эталон: `worker/RemoteLogWorker.java`.

**1.1.2. Уже существующие долгоживущие сервисы — не переводить «ради правила».**

В клиенте **уже есть** компоненты, которые обязаны жить долго по своим причинам
(и это осознанное решение, а не недосмотр):

| Компонент | Почему остаётся сервисом |
|---|---|
| `service/LocationService` | foreground + уведомление; сбор геолокации |
| `org.eclipse.paho.android.service.MqttService` | vendored-форк (EPL-1.0/EDL-1.0), push-канал; см. §1.6 |
| `pro/service/CheckForegroundAppAccessibilityService` | `AccessibilityService` — нужен для `takeScreenshot` (B3) и контроля foreground-app |
| `pro/service/CheckForegroundApplicationService` | точка расширения (в open-source — stub) |
| `service/StatusControlService` | `directBootAware`, статус/команды в locked-режиме |
| `service/PluginApiService` | AIDL/Binder для внешних потребителей (`lib`) |

Эти сервисы **не** переписываются на WorkManager «чтобы соблюсти п. 1.1.1»: WorkManager
не даёт Binder-интерфейса, недоступен в locked-режиме и не является сервисом доступности.
Требование к ним одно — **не расширять их ответственность новыми задачами** (§1.1.3).

**1.1.3. Исключение — интерактивная сессия по явной команде администратора.**

Если работа **видима пользователю**, инициирована **явной командой администратора**,
**ограничена по времени** и её завершение **отображается** — допускается
**foreground-сервис длительностью сессии** с постоянным уведомлением-индикатором.

Признаки, отличающие это от запрещённого п. 1.1.1 (обязательны **все**):

| # | Признак | Как обеспечивается |
|---|---|---|
| 1 | Не самозапуск и не по таймеру | старт только по push-команде `START_REMOTE_CONTROL` от сервера |
| 2 | Видимое уведомление | `startForeground(id, notification)` — иначе сервис не стартует (требование платформы) |
| 3 | Ограниченный срок | `TTL` сессии (по умолчанию 10 мин, настраиваемо) + назад-таймер |
| 4 | Завершение отображается | отчёт о закрытии на сервер + причина (`STOP`/`TTL`/`heartbeat`/`сбой`) |
| 5 | Пользователь может остановить | тап по уведомлению закрывает сессию |
| 6 | Страховка от «вечной» сессии | клиент: TTL проверяется **в цикле кадров каждую итерацию**; сервер: `RemoteSessionWatchdogJob` закрывает сессию по TTL |

**Эталон реализации — `RemoteControlService` (G10).** Основание выбора инструмента —
скилл `android-workmanager-notifications` (API Choice Matrix:
«User-visible ongoing task that must keep running immediately → foreground service»).

> **Почему это уточнение, а не ослабление правила.** Запрет п. 1.1.1 существует потому,
> что `Service`/`AlarmManager`/`AsyncTask`/`Thread` позволяют делать **скрытую** работу,
> которая «живёт непонятно сколько и умирает молча». У сессии из п. 1.1.3 **нет ни одного**
> из этих свойств: она видима (уведомление), инициирована человеком, ограничена сроком
> и её смерть протоколируется. Запрет остаётся ровно там, где он защищает; исчезает лишь
> запрет на единственный корректный инструмент для видимой сессии.
> Разбор: `memory-bank/adr-004-remote-control-transport.md`.

### 1.2. Надёжное хранение команд и данных — локальная БД

- **Все команды и данные, которые должны пережить перезагрузку/обрыв сети,
  хранить в локальной БД**, а не в памяти.
- Хранилище: `SQLiteOpenHelper` (`db/DatabaseHelper.java`) + класс-таблица
  (шаблон `db/LogTable.java`, `db/LocationTable.java`).
- **Обязательный паттерн «очередь → отправка → удаление»:**
  1. Запись попадает в таблицу-очередь (`logs`, `locations`, `info_history`) со статусом «не отправлено».
  2. Worker выбирает пачку с `LIMIT`, отправляет на сервер.
  3. **Только при успешном ответе** (`response.isSuccessful()`) удаляет отправленное.
  4. При ошибке — записи остаются в БД и будут отправлены позже.
- При добавлении новой таблицы:
  - поднять `DATABASE_VERSION` в `DatabaseHelper`;
  - добавить `CREATE TABLE` в `onCreate` **и** ветку в `onUpgrade`
    (иначе у существующих устройств таблица не появится);
  - обернуть изменение схемы в транзакцию.
- Каждое чтение `Cursor` закрывать (`cursor.close()`); массовые операции — в транзакции
  (`beginTransaction` / `setTransactionSuccessful` / `endTransaction`).
- **Замечание:** официальный гайд Cline упоминает Room — это предпочтительный ORM для Android.
  Текущий код использует прямой SQLite, поэтому **новые таблицы в рамках существующей схемы
  реализуем в текущем стиле** (`DatabaseHelper` + класс-таблица), чтобы не смешивать две схемы
  в одной БД. Полный переход на Room — отдельная задача, требующая согласования
  (см. `memory-bank/progress.md`).

### 1.3. Секреты — только Keystore / EncryptedSharedPreferences

- **КАТЕГОРИЧЕСКИ ЗАПРЕЩЕНО хранить секреты в обычных `SharedPreferences`,
  в исходном коде, в `strings.xml`, в `BuildConfig` или в открытых файлах.**
  К секретам относятся: токены, пароли, ключи подписи, `LIBRARY_API_KEY`,
  `REQUEST_SIGNATURE`, любые учётные данные.
- Для секретов использовать **одно из двух:**
  - **`EncryptedSharedPreferences`** (`androidx.security:security-crypto`) — для пар «ключ-значение»;
  - **Android Keystore** (`KeyStore.getInstance("AndroidKeyStore")`) — для криптографических
    ключей и операций шифрования/подписи.
- Ключ шифрования создавать в Keystore с явными параметрами
  (`KeyGenParameterSpec` с `setRandomizedEncryptionRequired(true)`).
- В `SettingsHelper` чувствительные значения хранить **только** через защищённое хранилище;
  открытые `SharedPreferences` — исключительно для несекретных настроек
  (URL, ID устройства, флаги конфигурации).
- При логировании (включая `RemoteLogger` и `android.util.Log`) **никогда**
  не выводить секреты — даже частично, даже в debug-сборке.
- **Где значения сейчас (факт на 2026-12-26, ADR-031):** `LIBRARY_API_KEY` **удалён** (вместе с AIDL
  `queryPrivilegedConfig`); `REQUEST_SIGNATURE` больше **не основание защиты** — подпись `/rest/**`
  считается per-device ключом Keystore (ADR-030), а не-подписывающие пути (`X-Request-Signature`,
  `InstallUtils`, `MigrationHelper`, MQTT-SHA1-fallback) **удалены**. QR-обфускация переведена на
  отдельный `QMDM_QR_APN_KEY` (`BuildConfig.QR_APN_KEY`) — сознательно оставленная **обфускация**,
  а не защита (`04 §3b`): ключ физически в APK, до bootstrap канала нет. Новые секреты в
  `buildConfigField` **не добавлять**; при касании темы — предложить защищённое хранилище и
  сообщить владельцу (см. `04-security-mdm.md` §4.1).

---

## 1.4. Минификация release-сборки (R8) — включена после пилота

> **Статус на 2026-11-18: ВКЛЮЧЕНО (включая оптимизации) И ПРОВЕРЕНО НА ТЕСТОВОМ УСТРОЙСТВЕ.**
> `minifyEnabled true` + `shrinkResources true` — только в `buildTypes.release`
> (`app/build.gradle`), файл правил — **`proguard-android-optimize.txt`** (техдолг №31 закрыт).
> Прогон на устройстве **RF8N90KMN9J**
> (Samsung SM-A315F, Android 12/API 31, Device Owner) пройден: enrollment,
> sync конфигурации, MQTT-push, логи, локации, Device Owner сохранён.
>
> | Шаг | APK | dex | Компоненты | Тесты | Устройство |
> |---|---|---|---|---|---|
> | до R8 | 8.65 MB / 2 dex | — | — | 22/22 | — |
> | shrink+obfuscate | 4.79 MB / 1 dex | 4426 KB | 21/21 | 22/22 | ✅ |
> | **+ optimize (№31)** | **4.44 MB** | **3262 KB (−26 %)** | **21/21** | **30/30** | ✅ **0 FATAL** |
>
> **Пилот нашёл ДВА реальных дефекта конфигурации** — оба исправлены (§1.4.5).
> Это подтверждает обязательность прогона на живом устройстве: оба дефекта
> проявились **только** на нём, статическая проверка их не видит.
>
> **Парка устройств нет** (владелец, 2026-11-18): в работе **одно тестовое** устройство,
> `techContext.md` §3.0. Поэтому «раскатка на парк» — не отдельный шаг: прогон на этом
> устройстве **и есть** полная проверка клиента.
>
> Ниже — требования к конфигурации, включая **два обязательных правила**,
> без которых минификация ломает клиент (Paho и Retrofit).

### 1.4.1. Требования к конфигурации (обязательно к соблюдению)

1. **`minifyEnabled true` + `shrinkResources true` — только в `buildTypes.release`.**
   В `debug` минификация остаётся выключенной: отладка на устройстве по стектрейсам
   и `adb` иначе превращается в расшифровку `mapping.txt` на каждом шаге.
2. **`SourceFile,LineNumberTable` — обязательны.** APK ставится на устройство по MDM,
   «сходить на устройство» нельзя. Без этих атрибутов `RemoteLogger`,
   `Log.getStackTraceString`, `e.printStackTrace()` дают нечитаемый стек.
   `-renamesourcefileattribute SourceFile` скрывает имя исходника, сохраняя строки.
   **Проверено:** в `mapping.txt` номера строк присутствуют (`9:13:…:103:103`) — retrace рабочий.
3. **`mapping.txt` обязан сохраняться** (`app/build/outputs/mapping/masterRelease/`):
   CI-шаг `Upload R8 mapping` кладёт его артефактом (90 дней). Порядок разбора
   инцидента: `retrace mapping.txt obfuscated-stacktrace.txt`. Артефакт **подлежит
   хранению рядом с релизом** (парка нет, но стектрейсы с устройства придётся разбирать
   и без него).
4. **JSON-DTO обязаны сохранять имена.** DTO контура `/rest/**` лежат в
   `launcher/json/**` и сериализуются Jackson **по именам полей/геттеров** —
   `@JsonProperty` в проекте нет (только `@JsonIgnoreProperties`). Правило `-keep class kz.qurity.mdm.launcher.json.** { *; }`
   обязательно; при добавлении DTO **вне** этого пакета (как `LocationTable.Location`
   в `@Body sendLocations`) — добавлять отдельное keep-правило.
   Иначе обфускация переименует геттеры, и сервер молча получит пустые поля.
   **Проверено на пилоте:** `Configuration updated`, `DetailedInfo: data uploaded to server`.
5. **AIDL и публичный API — keep.** `IMdmApi` (Stub/Proxy/DESCRIPTOR) и точки входа
   `lib`-модуля переименовывать нельзя: протокол Binder используется чужими процессами.
   **Проверено:** в `mapping.txt` `kz.qurity.mdm.IMdmApi -> kz.qurity.mdm.IMdmApi`
   (имя сохранено), Stub/Proxy/_Parcel тоже.
6. **`lib` отдаёт consumer-правила.** `lib/consumer-rules.pro` подключён через
   `consumerProguardFiles` в `lib/build.gradle` и **упаковывается в AAR как
   `proguard.txt`** (проверено: `tar -tf lib-release.aar` содержит `proguard.txt`).
   Сам `:lib` не минифицируется — минификацию выполняет потребитель AAR, и без этих
   правил его сборка сломает Binder-совместимость с уже развёрнутым launcher.
   CI-шаг `Assemble lib (AAR) + verify consumer rules` падает, если файла нет
   или в нём отсутствует keep для `IMdmApi`.
7. **Файл правил: `proguard-android-optimize.txt`** (техдолг №31 закрыт 2026-11-18).
   В отличие от `proguard-android.txt` он **не несёт** `-dontoptimize`, поэтому включает
   настоящие оптимизации R8 (`-optimizations ... -optimizationpasses 5
   -allowaccessmodification`) — в `mapping/.../configuration.txt` активного `-dontoptimize`
   **нет**. Эффект: dex **4426 → 3262 KB**, APK **4.79 → 4.44 MB**.
   **Условие безопасности:** вся рефлексия в проекте направлена на **framework-классы**
   (`android.os.SystemProperties`, `TelephonyManager.getSubscriberId`,
   `AppOpsManager.setMode`) и `Utils.isMobileDataEnabled` берёт имя класса в рантайме
   (`cm.getClass().getName()`), а не из строковой константы, которая могла бы «протухнуть»
   при переименовании. Оптимизированная сборка проверена на пилоте (§1.4.5, пункт «е»).
   Возврат к `proguard-android.txt` — только с записью причины в этот файл и `progress.md`.
8. **Библиотечные keep-правила не дублировать.** Проверять `proguard.txt` внутри
   AAR/jar (`tar -tf <aar>` / `tar -xf … META-INF/proguard/…`). Факт по проекту:
   consumer-правила **есть** у `glide` (`GlideModule`, `AppGlideModule{<init>}`, …),
   `databinding-runtime`, `retrofit2`, `okhttp3`, `work-runtime`
   (`-keep class * extends androidx.work.Worker` — поэтому наши воркеры сохранили имена!);
   **нет** у `jackson-databind`, `okhttp3-integration` (Glide), `paho`, `zxing`.
   Дублирующие «на всякий случай» правила не защищают, а запрещают R8 оптимизировать наш код.
9. **`-dontwarn` — только осознанно**, с комментарием «почему». Заглушать предупреждения
   пачкой, чтобы «сборка прошла», запрещено: так маскируется реально вырезанный код.
10. **R8 full mode вырезает generic-подписи** у НЕ сохранённых классов возвращаемых
    типов (AGP 8+ включает full mode по умолчанию; `android.enableR8.fullMode` **не
    задавать**). Это ломает Retrofit: `Call<T>` теряет тип, и `getGenericReturnType()`
    возвращает «сырой» `Call` → `Unable to create call adapter`. Для сервисных
    интерфейсов нужен **явный `-keep` с членами** и правила из актуального
    `retrofit2.pro` (детали — §1.4.5, пункт «Retrofit»).
11. **Рефлексию R8 не анализирует — нужен `-keep` целиком.** Если библиотека грузит
    класс по имени (`Class.forName(<строка>)`), `keepnames` **недостаточно**: класс
    должен сохраниться вместе с членами. Проверять отсутствие consumer-правил
    у библиотеки (`paho` — нет) и добавлять `-keep` на весь рефлексивный пакет
    (детали — §1.4.5, пункт «Paho»).


12. **JSON-зависимости: Jackson выровнен с backend (2.17.2); Jetifier отключён (2026-12-05).**
    `android.enableJetifier=false` (`gradle.properties`): проект полностью на AndroidX, ни одна
    зависимость runtime-classpath не содержит **классов** `android.support.*` (проверено сканом
    74 jar — в `androidx.core:core` это лишь пустые каталоги). Отключение было **обязательным
    условием** апгрейда Jackson: `jackson-core` 2.15+ несёт мультирелизные классы Java 21
    (`META-INF/versions/21/...`, class major **65**), а Jetifier их не умеет
    (`Failed to transform … Unsupported class file major version 65`). Последовательность
    2026-12-05: 2.9.4 → **2.14.3** (потолок при включённом Jetifier) → **Jetifier off** →
    **2.17.2** (равно backend: Spring Boot 3.3.11 → jackson-bom 2.17.2). Обновление версий и
    правку Jetifier выполнять **отдельным шагом** (сетевой ре-резолв + прогон на устройстве):
    всё проверено на `RF8N90KMN9J` (логи/локации уходят, MQTT `ESTABLISHED`, 0 ошибок адаптера,
    0 `android.support`/`NoClassDefFoundError`). Репозитории: `jcenter()` **удалён** — только
    `google()` + `mavenCentral()`.

### 1.4.2. Порядок проверки (повторять при изменении правил)

Порядок обязателен — автотестов на клиентскую логику немного (**30 unit**),
поэтому единственная регрессионная сеть — сборка + прогон на устройстве.

```powershell
cd qurity-mdm-android
.\gradlew.bat :app:assembleMasterRelease          # R8: minify + shrinkResources + optimize
.\gradlew.bat :app:testMasterReleaseUnitTest      # 30 unit-тестов
.\gradlew.bat :app:lintMasterRelease              # lint (обязателен при оптимизациях)
.\gradlew.bat :lib:assembleRelease                # AAR + consumer-правила
```

1. Сверить **все компоненты манифеста** с `mapping.txt` (activity/service/receiver/provider
   обязаны присутствовать как `<class> -> <class>`) — R8 не должен тронуть точки входа.
   **(Кроме `activity-alias` — это запись манифеста, а не класс; в mapping её нет.)**
   Проверено: **21 из 21** класса-компонента сохранили имена.
2. Проверить `usage.txt` — какие классы/члены удалены; убедиться, что не вырезано
   нужное (рефлексивно используемое).
3. **Проверить `configuration.txt`:** активного `-dontoptimize` быть не должно
   (допустимы только `-dontnote`/`-dontwarn`), должны присутствовать
   `-optimizationpasses 5` и `-allowaccessmodification`. Это единственное доказательство,
   что оптимизации действительно включены (в `build.gradle` этого не видно).
4. Размер APK и число dex — фактический ориентир: **4.44 MB, один `classes.dex`**
   (baseline после shrink+obfuscate: 4.79 MB; до R8: 8.65 MB, два dex при `minSdk 16`).
   Сравнивать, а не доверять цифре.
5. **Проверить dex на generic-подписи Retrofit** (регрессия, которую поймал пилот):
   подстрока `Call<` в `classes.dex` должна присутствовать. Быстрее — открыть устройство
   и убедиться, что в логах **нет** `Unable to create call adapter`.
6. Прогнать полный цикл на тестовом устройстве: enrollment → sync конфигурации →
   push/команды → логи → локации → артефакты → очереди после ребута. **Парка нет**
   (`techContext.md` §3.0) — это и есть полная проверка; отдельной «раскатки на парк» не существует.
7. **При включённых оптимизациях** отдельно смотреть пути, зависящие от **строковых имён**:
   `Serial number:` (reflection к `SystemProperties`), отсутствие
   `ExceptionInInitializerError`/`NoSuchMethodError`/`VerifyError`/`IncompatibleClassChangeError`
   (инлайн и девиртуализация ломают именно их), и что AIDL-сервис отвечает плагинам.
   Ориентир прогона №31: **0** ошибок, `Serial number: RF8N90KMN9J` присутствует,
   MQTT `connect success!`, `Logs are uploaded`.

### 1.4.3. Что нельзя делать

- ❌ Писать `-keep class !<пакет>.** { *; }` — негатор `!` **исключает** класс из выборки;
  при единственном элементе правило не матчит ничего (проверено: правило-пустышка).
- ❌ Ставить широкий `-keep class kz.qurity.** { *; }` «чтобы не падало» — это отключает
  и сжатие, и защиту кода (цель минификации теряется).
- ❌ Убирать `-keep` для `org.eclipse.paho.client.mqttv3.logging.**` — MQTT перестанет
  подключаться (`ExceptionInInitializerError` ⇒ устройство остаётся без push). Разбор — §1.4.5.
- ❌ Заменять `-keep interface ...ServerService` на `-keep,allowobfuscation` без
  прогона: R8 full mode снова вырежет `Signature`, и Retrofit упадёт. Разбор — §1.4.5.
- ❌ Включать `minifyEnabled` в `debug` или отключать минификацию ради «быстрой починки»
  без записи причины в этот файл и в `memory-bank/progress.md`.
- ❌ Включать минификацию без прогона на тестовом устройстве: два дефекта (Paho, Retrofit)
  были видны **только** на нём (§1.4.5).
- ❌ Переходить на `proguard-android-optimize.txt` **одновременно** с другими изменениями:
  агрессивные inline/девиртуализация рядом с reflection (`SystemProperties`,
  `AppOpsManager.setMode`) выявляются только изолированным прогоном. Переход выполнен
  отдельным шагом (техдолг №31) — так и повторять при будущих изменениях файла правил.
- ❌ Возвращать `proguard-android.txt` (`-dontoptimize`) «чтобы не рисковать»: оптимизации
  проверены на пилоте (§1.4.5 «е»), возврат = потеря **26 %** кода dex без причины.
- ❌ Возвращать результат оптимизации без повторной проверки `configuration.txt`: кэш Gradle
  может скрыть, что файл правил снова стал неоптимизирующим.

### 1.4.4. Kotlin — осознанное решение «не переводим» (2026-11-18)

**Статус: массовый перевод Android-клиента на Kotlin не выполняется.** Обоснование
(проверено по коду): свой код — **102 файла / ~20 300 строк Java**, Kotlin-файлов — **0**,
конфигурация Java 8 + `minSdk 16` + AGP 8.1.2, тестов практически нет.
Kotlin-runtime уже присутствует в APK (транзитивно через OkHttp 4.12), но это не даёт
выгоды: без поднятия gradle/AGP/Kotlin-версий и без тестового покрытия перевод 20k строк
создаёт регрессии, которые проявятся на боевых киосках.

**Условие пересмотра** (спрашивать владельца при наступлении):
появление тестового покрытия чистой логики (`FileAccessPolicy`, парсеры, геозоны) **и**
решение о версионировании публичного AIDL/AAR. Пилотная точка наименьшего риска при
пересмотре — WorkManager-воркеры и `BackgroundRunner` (корутины + null-safety).

### 1.4.5. История и разбор дефектов (2026-11-18)

#### а) Почему R8 не работал до включения (аудит)

| Факт | Значение | Вывод |
|---|---|---|
| `minifyEnabled` | `false` в `app.release`, `app.debug`, `lib.release` | R8 никогда не запускался |
| `app/proguard-rules.pro:18` | `-keep class !kz.qurity.mdm.legacy.**{ *; }` | Ошибочно дважды: негатор `!` **исключает** имя из выборки (при единственном элементе правило не матчит ни один класс), а задуманное «keep всего, кроме legacy» **отключает** и сжатие, и защиту |
| `app/proguard-rules.pro:19` | `-keep class kz.qurity.mdm.legacy.sdk.UpdateError` | **Мёртвое**: пакета `kz.qurity.mdm.legacy.**` нет (есть `launcher/util/LegacyUtils.java` — другой пакет) |
| Файл правил | `proguard-android.txt` | Несёт `-dontoptimize` → при `minify=true` оптимизаций нет (исправлено техдолгом №31, см. пункт «е») |

#### б) ДЕФЕКТ №1 — Paho MQTT (найден на устройстве)

**Симптом** (пилот `RF8N90KMN9J`): `ExceptionInInitializerError`, MQTT не поднимается:

```
java.lang.ExceptionInInitializerError
    at org.eclipse.paho.android.service.f.k(SourceFile:247)
Caused by: java.util.MissingResourceException: Error locating the logging class
    at s7.c.a(SourceFile:21)
```

**Причина.** `org.eclipse.paho.client.mqttv3.logging.LoggerFactory` создаёт логгер
**рефлексией**, беря имя класса из строки:

```
// javap -c LoggerFactory:
static {}:  ldc "org/eclipse/paho/client/mqttv3/logging/JSR47Logger" → putstatic jsr47LoggerClassName
getLogger(): Class.forName(jsr47LoggerClassName) → getMethod("initialise",…).invoke(…)
```

У Paho **нет consumer-правил** (`proguard.txt` внутри jar отсутствует — проверено).
R8 видит в `JSR47Logger`/`Logger` только рефлексию ⇒ считает недостижимыми: в
`mapping.txt` у обоих классов **нет ни одного члена** (`JSR47Logger -> s7.a`,
`Logger -> s7.b`). Строка `Class.forName` осталась прежней ⇒ `ClassNotFoundException`
⇒ `MissingResourceException` ⇒ `ExceptionInInitializerError` в `MqttAsyncClient.<clinit>`.

**Исправление** (`app/proguard-rules.pro` §4): `-keep class org.eclipse.paho.client.mqttv3.logging.** { *; }`.
`keepnames` здесь **недостаточно** — класс должен сохраниться целиком (имя + члены).

**Подтверждение после фикса:** `MqttConnection Connecting {tcp://…:31000}` →
`MQTT connection established` → `MqttConnection connect success!`

#### в) ДЕФЕКТ №2 — Retrofit теряет generic-подпись `Call<T>`

**Симптом**: все HTTP-вызовы падают локально — логи, detailed info, локации не уходят:

```
Unable to create call adapter for interface x7.b      ← x7.b = retrofit2.Call
    for method a.g                                    ← a.g = ServerService.getServerConfig
```

**Причина.** Retrofit читает возвращаемый тип через `method.getGenericReturnType()`.
У нашего интерфейса **вырезан атрибут `Signature`**: в `mapping.txt` у методов
появляется `com.android.tools.r8.residualsignature` с типом **без generic** (`(…)Lx7/b;`).
Замер напрямую:

| Сборка | Строки `Call<` в dex |
|---|---|
| до R8 (production) | **есть** в каждом dex (`retrofit2/Call<L…`) |
| после R8 (дефект) | **0** во всём dex |

`DefaultCallAdapterFactory` принимает только `ParameterizedType`, «сырой» `Call` — нет.

**Почему `-keepattributes Signature` в одиночку не помог:** `proguard-android.txt`
**уже** содержит `Signature` (L24–31). Дело в другом: AGP 8+ включает **R8 full mode
по умолчанию**, а он «strips generic signatures from return types if not kept».
Retrofit **2.9.0** этих правил ещё не содержит; они появились в его `retrofit2.pro`
позже (проверено по upstream). Дословно из актуального файла:

```
# With R8 full mode generic signatures are stripped for classes that are not kept.
-keep,allowoptimization,allowshrinking,allowobfuscation class kotlin.coroutines.Continuation
# R8 full mode strips generic signatures from return types if not kept.
-if interface * { @retrofit2.http.* public *** *(...); }
-keep,allowoptimization,allowshrinking,allowobfuscation class <3>
-keep,allowoptimization,allowshrinking,allowobfuscation class retrofit2.Response
```

**Исправление** (`app/proguard-rules.pro` §7): продублированы три правила выше плюс
`-keep interface kz.qurity.mdm.launcher.server.ServerService { *; }` **без**
`allowobfuscation` (явный keep ⇒ R8 сохраняет generic-подписи методов).

**Подтверждение после фикса:** в dex `Call<` присутствует, интерфейс в `mapping.txt`
под своим именем; на устройстве **0** ошибок `call adapter`, логи уходят:
`Remote logger: unsent items: 10 → 0` / `Logs are uploaded`.

#### г) Правило-ревью скиллом `r8-analyzer`

- `android.enableR8.fullMode=false` в `gradle.properties` **отсутствует** → full mode включён
  (AGP 8+ по умолчанию), ничего менять не нужно;
- keep-правила для `AppGlideModule` / `GeneratedAppGlideModuleImpl` / `@GlideModule`
  **избыточны**: Glide поставляет свои consumer-правила, а `AppGlideModule extends
  LibraryGlideModule implements AppliesOptions` (проверено `javap`), поэтому сгенерированный
  класс уже попадает под правило Glide `-keep class * extends AppGlideModule { <init>(...); }`.

#### д) Итог пилота

| Проверка | Результат |
|---|---|
| APK | 8.65 → **4.79 MB**; два dex → **один** |
| Компоненты манифеста | **21 из 21** класса сохранили имена (+`activity-alias` — не класс) |
| Unit-тесты | **22/22** (`AccessibilityServiceHelper` 13, `FileAccessPolicy` 8, `Example` 1) |
| Device Owner | сохранён (`dpm list-owners`: DeviceOwner, Affiliated) |
| Конфигурация | `Configuration updated`, `updateRemoteLogConfig(): result=0` |
| MQTT | `MQTT connection established`, `connect success!` |
| Retrofit | **0** ошибок `call adapter`; логи/инфо/локации уходят на сервер |
| Локации | `Network location update: lat=…, lon=…` → выгрузка |
| `lib` AAR | `proguard.txt` упакован внутрь, содержит keep для `IMdmApi` |

Предупреждение «Password minimum … not applied» (Samsung `DevicePolicyManager` требует
password quality ≥ 131072/393216) **больше не появляется**: `Utils.applyMinimum` пропускает
заведомо отклоняемые платформой вызовы (при режиме «нет» качество = `UNSPECIFIED`) — раньше это
давало 8 ложных `WARN` на каждой синхронизации (дефект `RF8N90KMN9J`, 2026-12-24). **Не связано с R8.**

#### е) Техдолг №31 — переход на оптимизации (`proguard-android-optimize.txt`)

**Сделано 2026-11-18**, отдельным шагом (как и требуется: не «мимоходом» с другими правками).

**Что изменилось:** `app/build.gradle` → `buildTypes.release.proguardFiles` теперь
`getDefaultProguardFile('proguard-android-optimize.txt')`. В `configuration.txt` появились
`-optimizationpasses 5` и `-allowaccessmodification`, активного `-dontoptimize` **нет**
(встречается только в комментарии `proguard-rules.pro`, что проверяется регуляркой
`^\s*-dontoptimize`, а не подстрокой — иначе проверка ложно срабатывает на комментарий).

| Проверка | shrink+obfuscate | + optimize (№31) |
|---|---|---|
| APK | 4.79 MB | **4.44 MB** |
| dex | 4426 KB | **3262 KB (−26 %)** |
| `-dontoptimize` активный | есть | **нет** |
| Компоненты манифеста | 21/21 | **21/21** |
| Unit-тесты | 22/22 | **30/30** |
| Устройство (пилот) | ✅ | ✅ **0 FATAL** |

**Почему безопасно (проверено по коду, а не «на глаз»):** вся рефлексия проекта работает
с framework-классами, которые R8 не переименовывает и не удаляет:

| Место | Reflection | Почему оптимизация не ломает |
|---|---|---|
| `DeviceInfoProvider` | `Class.forName("android.os.SystemProperties")`, `TelephonyManager.getMethod("getSubscriberId", …)` | Имя класса — строковая константа **фреймворка**; R8 его не переименовывает |
| `SystemUtils` | `AppOpsManager.class.getDeclaredMethod("setMode", …)` | Класс берётся по `.class` (R8 видит ссылку), метод фреймворка сохраняется |
| `Utils.isMobileDataEnabled` | `Class.forName(cm.getClass().getName())` | Имя берётся **в рантайме** у объекта, а не из константы, которая могла бы «протухнуть» |
| Paho MQTT | `Class.forName("…logging.JSR47Logger")` | Закрыт `-keep class org.eclipse.paho.client.mqttv3.logging.** { *; }` (§1.4.5 «б») |
| Retrofit | `method.getGenericReturnType()` | Закрыт `-keep interface …ServerService { *; }` + правила full mode (§1.4.5 «в») |

**Проверено на устройстве (`RF8N90KMN9J`):** `0` ошибок `FATAL`/`ExceptionInInitializerError`/
`NoSuchMethodError`/`VerifyError`/`IncompatibleClassChangeError`; `Serial number: RF8N90KMN9J`
(reflection к `SystemProperties` работает); MQTT `connect success!`; `Logs are uploaded`;
`SendDeviceInfo: device info sent successfully (HTTP 200)`; Device Owner сохранён.
Видимое подтверждение работы оптимизатора: `PluginApiAccessPolicy` в `mapping.txt`
переименован в `R8$$REMOVED$$CLASS$$1077` — класс заинлайнен (методы видны как `d`
в `PluginApiService`), что до №31 было невозможно.

**Откат:** вернуть `proguard-android.txt` в `build.gradle` (baseline для отката —
коммит `e0a34f8`). Откат — только с записью причины (§1.4.3).

#### ж) Техдолг №30 — `PluginApiService` (exported AIDL): проверка владельца пакета

**Сделано 2026-11-18.** Сервис **остаётся** `exported="true"` — так задумано SDK:
сторонние приложения подключаются неявным интентом
(`kz.qurity.mdm.action.Connect` + `setPackage(Const.PACKAGE)`).

**Почему `protectionLevel="signature"` и permission НЕ применены** (подписи сняты
`apksigner` с устройства):

| Пакет | Назначение | Подпись (SHA-256) |
|---|---|---|
| `kz.qurity.mdm.launcher` | лаунчер | `c8a2e9bc…` |
| `kz.qurity.shumomer` / `kz.qurity.qinfonit` | плагины | `6792d5a8…` |
| `kz.qrity.m3` | плагин | `ec33ae88…` |

Три подписи **разные** ⇒ `protectionLevel="signature"` не пропустил бы ни один плагин.
Объявленный permission с `protectionLevel="normal"` — тоже: установленные приложения
его не запрашивают и получат `SecurityException` при `bindService`.

> **Важно (уточнено 2026-11-18): парка устройств нет** — в работе **одно тестовое**
> (`RF8N90KMN9J`, см. `techContext.md` §3.0). Поэтому фраза «отсечёт парк» применена
> **неточно**: речь о трёх плагинах на **этом тестовом устройстве**. Отказ от
> `signature`-защиты сделан не из-за «непоправимого вреда», а потому что она
> **ничего не защищает, пока плагины подписаны другими ключами**: они просто перестанут
> подключаться, и вместе с ними — функциональность, которую мы проверяем.
> Переподписание плагинов **выполнимо** (парка нет) — это открытый вариант для владельца
> (техдолг №33), а не «невозможное решение».

**Что закрыто (реальная уязвимость):** методы API действуют «от имени» пакета, который
приходит **аргументом**, и сервис его не проверял — любое приложение на устройстве могло
вызвать `setAppPreference("<чужой пакет>", attr, value)` (например, подменить приложению
прокси-URL) или через `log(...)` приписать ему записи в журнале панели.

**Решение:** `util/PluginApiAccessPolicy` (чистые функции + **8** unit-тестов, паттерн
`FileAccessPolicy`) — вызов разрешён, только если `packageId` принадлежит UID вызывающего
(`Binder.getCallingUid()` + `getPackagesForUid`). Применено в `log`, `queryAppPreference`,
`setAppPreference`, `commitAppPreferences`. Вызов из своего процесса разрешён явно
(`callingUid == Process.myUid()`).

**Почему это ничего не ломает:** публичный API библиотеки
(`MDMService.Preferences.get/set/apply`, `MDMService.Log.*`) **не принимает** `packageId` —
он всегда подставляет `instance.context.getPackageName()`. Проверка для легитимных
потребителей **невидима**. Проверено также, что внешние вызовы идут именно через `lib`,
а не через прямой `IMdmApi`.

**Что осталось:** `queryPrivilegedConfig(apiKey)` — единственный аутентифицированный путь
(отдаёт IMEI/serial при верном ключе). Чтение **без ключа** (`queryConfig()`) **закрыто
2026-11-18** (техдолг №33): доступно только своему процессу, внешним потребителям — `null`
и запись в лог с требованием использовать `queryPrivilegedConfig(apiKey)`.

#### з) Техдолг №33 — `queryConfig()` закрыт, потому что им никто не пользуется

**Сделано 2026-11-18.** Перед закрытием проверено, **используется ли метод вообще** —
не по документации, а по факту:

| Проверка | Результат |
|---|---|
| dex приложений на устройстве (`kz.qurity.shumomer`, `kz.qurity.qinfonit`, `kz.qrity.m3` — APK скачаны, строки искались в dex) | **нет** ни одного вхождения `IMdmApi`, `MDMService`, `QurityMDM`, `queryConfig`, `queryPrivilegedConfig`, `queryAppPreference`, `SERVER_HOST`, `MDMException` |
| наш `app` | единственная ссылка на `IMdmApi` — **серверная** сторона (`PluginApiService`), потребителей нет |
| SDK (`lib`) | `queryConfig()` без ключа вызывается **только** как fallback при `apiKey == null`; основной путь — `queryConfig(apiKey)` → `queryPrivilegedConfig(apiKey)` |

Вывод: **живых потребителей нет**, закрытие ничего не ломает.

**Что сделано:**

1. `PluginApiAccessPolicy.canCallQueryConfig(callingUid, ownUid)` — доступ к чтению
   без ключа только для **своего** UID (включая приложения с тем же `sharedUserId`
   и нашей подписью). Это единственная возможная проверка: у метода нет ни `packageId`,
   ни ключа — то есть нет параметра, по которому можно аутентифицировать вызывающего.
2. `PluginApiService.queryConfig()` возвращает `null` чужому процессу и пишет `WARN`
   с подсказкой «используйте `queryPrivilegedConfig(apiKey)`».
3. **AIDL-метод не удалён** — удаление изменило бы Binder-транзакцию (`TRANSACTION_queryConfig`),
   то есть сломало бы совместимость уже собранных AAR у потребителей.
4. `lib` сделан **null-safe**: раньше в `QurityMDM.onMDMConnected()` стоял признанный
   NPE-риск (комментарий «NPE can be here!»), теперь `null` обрабатывается и в лог
   пишется понятная причина.

**Тесты:** политика **8 → 10** (`queryConfigAllowedForOwnProcessOnly`,
`queryConfigRejectedForForeignProcess`), всего **32/32**.

**Пилот (`RF8N90KMN9J`):** `0` FATAL, `0` `call adapter`, `0` отказов политики
(плагины не зовут AIDL — ожидаемо), MQTT `connect success!`, `Configuration updated`,
`Serial number: RF8N90KMN9J`, `Logs are uploaded`, локации уходят, Device Owner сохранён.

**Прогон TOTP-контура на устройстве (2026-12-11, после выкатки миграции V46) — выполнено
автоматизированно (adb + `uiautomator`), факты по логу клиента:**

| Шаг | Ожидание | Факт |
|---|---|---|
| Включение второго фактора кодом, вычисленным из Base32-секрета диалога | `Admin TOTP: enabled (SHA256, KEYSTORE_HMAC)` | ✅ (дважды: 20:13:12 и 20:24:56) |
| Код восстановления (§7.3.1) | только **цифры**, 10 знаков, показ один раз | ✅ (`first2=80`, затем `first2=42`; `allDigits=True`) |
| Ввод кода восстановления в диалоге отключения | второй фактор снят | ✅ `Admin TOTP: disabled` (20:22:00) + в Keystore `In delete_key … qmdm_admin_totp_hmac_v1` |
| Kill-switch: сервер отдаёт `adminTotpAllowed=false` | синхронизация → `Admin TOTP: disabled by server flag` (+ удаление ключа Keystore); при `true` второй фактор **не** включается (R2) | ✅ 20:30:41 (через ≈4,5 мин после смены флага — **обычный периодический sync**, push не потребовался): `Admin TOTP: disabled by server flag` + `keystore2: In delete_key … qmdm_admin_totp_hmac_v1`; флаг возвращён в `true` (контур отдаёт `"adminTotpAllowed":true`) |
| **Вход из киоска** по коду аутентификатора (`LockActivity`) | после верного пароля запрашивается код; при верном — вход в админ-панель | ✅ **подтверждено владельцем 2026-12-11** («TOTP включил, код ввёл — всё работает»): хранилище `…secure.admin.totp.xml` = **385 байт** (включено; после kill-switch-теста было пусто), вход выполнен. Секретный жест проверен автоматизированно: 5 тапов по логотипу (`resource-id…/logo`) → диалог «Введите пароль администратора» |

**Инженерные уроки прогона (соблюдать при следующей автоматизации):**

1. **Дамп диалога TOTP нельзя печатать в консоль** — секрет лежит в `text=` рядом с подписью
   «Или введите вручную: …» и попадает в вывод целиком (маскировать нужно **внутри** строки,
   а не по шаблону «строка = только Base32»). Правило §1.2 `04-security-mdm.md` (секретов нет
   в выводе) действует и для логов прогона.
2. **PowerShell без BOM читается как cp1251** → кириллица в `.ps1` ломает парсинг (см. §1.7 п.6).
   Скрипты автоматизации писать **ASCII-only**; поиск по русским подписям — по `resource-id`/
   классу виджета, а не по тексту.
3. **PowerShell не понимает `\uXXXX`-escape** в строках (`text="(OK|\u041e\u041a)"` не матчит) —
   искать кнопки по классу `android.widget.Button` + фокус.
4. **Тап по кнопке под открытой клавиатурой не доходит** (kоординаты из дампа попадают на IME).
   Надёжно: `KEYCODE_TAB` до `focused="true"` + `KEYCODE_DPAD_CENTER`.
5. **`KEYCODE_MOVE_END` + `KEYCODE_DEL`×N не очищают поле**; безопасный путь — не «очищать»,
   а проверять результат: после ввода сравнивать `text=` поля с вычисленным кодом и **прерывать
   прогон при расхождении** (иначе отправляется склейка старого и нового кодов — именно это дало
   «Неверный код» в первых попытках).
6. **Устройство само уходит в keyguard**; возврат — `KEYCODE_POWER` → `KEYCODE_WAKEUP` → свайп
   (`wm dismiss-keyguard` одного недостаточно), затем `su -c 'am start -n …ui.AdminActivity'`.
7. **Слепые тапы «по крайнему элементу» запрещены:** строка «ВЫЙТИ В СИСТЕМНЫЙ ЛАУНЧЕР» стоит
   последней и выкидывает из панели.

---

## 1.5. Агент-скиллы Android — когда обращаться
> **Подключено 2026-11-18** (`.agents/skills/**`, манифест — `skills-lock.json`).
> Скиллы — **справочник-напоминание**, не источник истины: код пишем по правилам
> `01`–`04`, сверившись со скиллом там, где он применим.

| Скилл | Когда обязателен |
|---|---|
| `android-workmanager-notifications` | любой новый/изменяемый `Worker`, `PeriodicWorkRequest`, `enqueueUnique*`, ограничения (`Constraints`), уведомления фоновой работы |
| `android-networking-retrofit-okhttp` | правка `ServerService` (Retrofit), интерцепторов OkHttp, таймаутов, обработки ответов/ошибок сети |
| `android-viewsystem-foundations` | работа с `Activity`/`Fragment`/`View` (в проекте — View + DataBinding, не Compose), жизненный цикл, ресайклеры, layout |
| `r8-analyzer` | анализ keep-правил и release-конфигурации (§1.4): поиск избыточных/слишком широких правил, замер влияния на размер |
| `android-security-best-practices`, `android-intent-security`, `android-permissions-security`, `android-pentesting-skill` | аудит безопасности — см. `04-security-mdm.md` §3a |

**Ограничения (важно):**
1. Скиллы Google (`android/skills`) — Apache-2.0. Скиллы `krutikJain/*` — **без LICENSE**:
   использовать как чек-лист, код оттуда в проект не копировать.
2. `android-viewsystem-foundations` ориентирован на View-систему, но примеры могут
   использовать Kotlin/Compose — паттерн берём, чужой код не переносим (§1.4.4: Kotlin
   не вводим).
3. `r8-analyzer` предполагает AGP ≥ 9.3 для «Path A»; у нас **AGP 8.1.2**, поэтому он
   пойдёт по «Path B» — нужен Python + `protobuf ≥ 6.33.4` и временная правка
   `settings.gradle` (скилл сам её откатывает). Он **только исследует**, файлы проекта
   не меняет; решения принимаем сами по §1.4.

---

## 1.6. Форк и лицензии: где чей код (2026-11-18)

> **Контекст.** Android-клиент — форк Headwind MDM, а внутри него лежит **vendored-форк
> Eclipse Paho**. В одном Java-пакете `org.eclipse.paho.android.service` соседствуют
> **три правообладателя и две лицензии**. Без явного правила при следующем обновлении
> легко перелицензировать чужой код (или потерять обязательное уведомление).

### 1.6.1. Правило одной строкой

**Apache-шапка «Qurity MDM» ставится только на наши файлы. Чужие лицензии не перекрываются.**

| Код | Лицензия | Что можно | Что нельзя |
|---|---|---|---|
| Наш код (`kz.qurity.*`) | Apache-2.0, `Copyright (C) 2026 Qurity MDM` | шапка Qurity | — |
| Форк Headwind MDM (Apache-2.0) | Apache-2.0, `Copyright (C) 2019 Headwind Solutions LLC` **сохраняется** | добавить строку `Modified by Qurity MDM` | **заменять** copyright Headwind на свой |
| Форк Eclipse Paho (`org.eclipse.paho.*`) | **EPL-1.0 / EDL-1.0** (двойная), IBM; распространяем по **EDL-1.0 (BSD-3-Clause)** — см. §1.6.6 | добавить `Modified by Qurity MDM` | **ставить** Apache-шапку Qurity; удалять заголовок IBM |

### 1.6.2. Почему это не «бюрократия», а конкретные риски

1. **Apache-2.0 §4(b)** требует: *«You must cause any modified files to carry prominent
   notices stating that You changed the files»*. Файлы Headwind у нас **все изменены** —
   проверено: файлов с оригинальным брендингом upstream (`h-mdm.com`) в `app/src`+`lib/src`
   **0**, с нашим (`qurity.kz`) — **88**. Значит строка `Modified by Qurity MDM` обязана
   быть в каждом, где стоит copyright Headwind.
2. **EPL-1.0 §3** требует того же для производных работ. У Paho-файлов **нельзя**
   заменить заголовок IBM на Apache: так произведение становится «перелицензированным»,
   что неверно. Поэтому §1.4 «Что нельзя делать» и R8-правила Paho-пакета — не
   взаимоисключающие: код остаётся под EPL, а keep-правило в `proguard-rules.pro` — это
   сборочная настройка, а не лицензионный акт.
3. **Vendored-библиотека ANRWatchDog (MIT) удалена 2026-12-05** (`app/src/main/java/com/github/anrwatchdog/`):
   диагностический сторож ANR в закрытой среде не используется (дефолтный слушатель **бросал**
   исключение → перезапуск киоска; флаг `ANR_WATCHDOG` всегда был `false`), а его единственная
   ценность — телеметрия — покрыта существующим обработчиком необработанных исключений +
   `RemoteLogger`. Запись MIT-уведомления удалена из `NOTICE`.

### 1.6.3. Где искать правду по конкретному файлу

| Вопрос | Где ответ |
|---|---|
| Чей это код в MQTT-стеке, что патчили, что pristine | `app/src/main/java/org/eclipse/paho/android/service/FORK-NOTES.md` |
| Атрибуция лицензий (Paho EPL/EDL, форк Headwind) | `qurity-mdm-android/NOTICE`; **в поставке** Paho-уведомления лежат в APK — `app/src/main/assets/licenses/` (§1.6.6) |
| Общая лицензия проекта (наши файлы) | `qurity-mdm-android/LICENSE` (Apache-2.0) |
| Как устроен API плагинов (AIDL/SDK `lib`) и «Настройки приложений» (`<packageId>.<имя>`) | `docs/plugin-api-and-app-settings.md` |

### 1.6.4. Правило при правке чужого файла

Добавляя изменения в файл с чужой шапкой (EPL или Apache-Headwind), **сначала** убедиться,
что в шапке есть строка `Modified by Qurity MDM … (see NOTICE)`; если её нет — добавить
её **в том же изменении**. Это же требование действует для XML/AIDL.

---

### 1.6.5. Брендинг коммерческого продукта и лицензионный минимум (решение владельца, 2026-12-11)

**Продукт коммерческий; бренд в UI, документации и маркетинге — только Qurity MDM.**
Упоминаний форка/upstream («Headwind MDM», «h-mdm.com», «fork of Headwind», «h-sms.com»)
в пользовательских текстах быть **не должно**.

**Факт проверки (2026-12-11):** в интерфейсе приложения и панели таких упоминаний **нет** —
единственные вхождения остались в **шапках-комментариях файлов** (шапка лицензии, невидима
пользователю) и в файле `NOTICE` репозитория. Локализация (`values/strings.xml`,
`values-ru/strings.xml`) содержит их только в комментарии-шапке, а не в строках UI.
Поэтому «убирать из продукта» нечего: брендинг уже Qurity-only.

**Что при этом нельзя удалять — это условия лицензий, а не пожелания:**

| Артефакт | Почему обязателен |
|---|---|
| `Copyright (C) 2019 Headwind Solutions LLC` в шапках производных файлов | Apache-2.0 §4(b)/(c): изменённые файлы помечаются, copyright сохраняется |
| Блок upstream из `NOTICE` (Headwind MDM / h-mdm.com / (c) 2019 Headwind Solutions LLC) при распространении производной работы | Apache-2.0 **§4(d)**: upstream **поставляет** файл `NOTICE` (проверено: `hmdm-android/NOTICE`, 457 б), значит его содержимое обязано попасть в распространяемый вариант |
| Текст Apache-2.0 (получателю) | Apache-2.0 §4(a) |
| Шапка IBM / **EPL-1.0** у `org.eclipse.paho.**` | **чужая лицензия** (EPL-1.0/EDL-1.0) — перелицензировать нельзя; EPL §3 требует уведомления об изменениях |

> ✅ **РЕШЕНО владельцем (2026-12-11): принятый риск, сборка не меняется** — `memory-bank/adr-012-license-notices-accepted-risk.md`.
> В APK уведомления Apache/Headwind **не упаковываются** (ни `NOTICE`, ни текст Apache-2.0).
> В исходниках шапки, `NOTICE`, `LICENSE`, `FORK-NOTES.md` **сохраняются**: пользователю они не видны,
> а как запись происхождения **снижают** последствия (о происхождении не умалчивается), поэтому удалять их
> нельзя — это ухудшило бы позицию, ничего не выиграв.
> Это **решение, а не незакрытый техдолг**: «починить» (добавить уведомления в APK) без нового решения
> владельца **нельзя**, и при ревью релиза отсутствие этих файлов **не является дефектом**.
> Обязательный пересмотр — по триггерам §5 ADR-012 (тендер с юридической проверкой, передача исходников
> наружу, претензия/запрос, публикация в апп-сторах, замена MQTT-стека, усиление аудита в юрисдикции).
> **Независимая ось (EPL-1.0/Paho) закрыта отдельно:** выбором **EDL-1.0** и поставкой уведомлений —
> см. §1.6.6 и `memory-bank/adr-013-mqtt-license-edl.md`.

---

### 1.6.6. MQTT-стек (Eclipse Paho): выбор EDL-1.0 и уведомления в поставке (2026-12-11)

**Факт, изменивший картину.** Paho лицензирован **двойно** — EPL-1.0 **и** EDL-1.0 (проверено по
`about.html` внутри самого jar и по шапкам файлов). **EDL-1.0 = BSD-3-Clause** (SPDX `BSD-3-Clause`) —
совместима с закрытым коммерческим продуктом, не требует раскрытия нашего кода.

**Решение (владелец, 2026-12-11; ADR-013):**

1. **Выбираем EDL-1.0** как основание распространения и фиксируем письменно. EPL-1.0 — не выбираем:
   её §3 для распространения в объектном коде потребовала бы заявлять доступность исходного кода,
   а наш Paho **модифицирован** (Direct Boot и др.) → это обязательство нам не нужно.
2. **Поставляем минимальные невидимые уведомления** (исполнение EDL §2 для бинарной поставки):

   | Поставка | Путь | Файлы |
   |---|---|---|
   | APK | `app/src/main/assets/licenses/` | `EDL-1.0.txt`, `paho-about.html`, `THIRD-PARTY-MQTT.txt` |
   | Backend | `src/main/resources/licenses/` + образ `/app/licenses/` (`Dockerfile`) | те же три |

3. **Замена стека не выполняется** — бэклог с триггерами (`memory-bank/plan-mqtt-stack.md` §5):
   push — это канал управления (`wipeData`/`reboot` приходят **до** разблокировки), цена ошибки
   максимальна, а лицензионный вопрос закрыт выбором EDL.

**Запрещено:** удалять/заменять шапки IBM/EPL/EDL; перелицензировать Paho-файлы под Apache-2.0;
убирать `assets/licenses/*` из сборки. **Не требуется:** показывать эти уведомления в UI.

> **Отличие от §1.6.5 (ADR-012):** там — Apache-2.0/Headwind (уведомления в APK **не** упаковываются,
> принятый риск); здесь — Paho/Eclipse (уведомления **обязаны** быть в поставке). Полярность
> проверок в чек-листе §4 **разная** — не путать.

---

### 1.7. Baseline Profile — ускорение холодного старта киоска (2026-12-11)

> **Статус:** внедрено. Профиль покрывает путь холодного старта киоска (`MainActivity.onCreate` →
> логгер/БД → сертификаты → воркеры → `ConfigUpdater`). Разбор, замеры и бэклог — `memory-bank/plan-baseline-profile.md`.

| Артефакт | Назначение |
|---|---|
| `app/src/main/baseline-prof.txt` | сам профиль (в APK он попадает как `assets/dexopt/baseline.prof` + `.profm`) |
| `tools/gen_baseline_profile.ps1` | **генератор** профиля: сигнатуры берутся из class-файлов через `javap` |
| `androidx.profileinstaller:profileinstaller` (явная зависимость) | рантайм-установщик профиля для API 24–30; на 31+ профиль применяет система |

**Почему генератор, а не ручной файл:** строка профиля содержит **точный** дескриптор метода
(`HSPLpkg/Class;->m(args)ret`). Неверная сигнатура **не ломает сборку** — правило молча
не срабатывает, и «оптимизация» оказывается пустышкой. Поэтому сигнатуры берутся из кода,
а не пишутся руками.

**Формат (первоисточник — `com.android.tools.profgen` в AGP, файл `HumanReadableProfile.kt`):**

| Правило | Синтаксис | Особенность |
|---|---|---|
| Класс | `Lpkg/Class;` | **ТОЛЬКО без флагов**: флаги у класс-правила = ошибка парсинга = **падение сборки** |
| Метод | `HSPLpkg/Class;->method(Largs;)Ret` | флаги **обязательны**: `H`(hot) `S`(startup) `P`(post-startup) |
| Комментарий | `# …` | строки, начинающиеся с `#`, пропускаются |

**Внимание:** `L` в начале — это **не флаг**, а начало дескриптора класса (`L...;`), поэтому
`HSPLkz/...` = флаги `HSP` + класс. Wildcard'ы `*`, `**`, `?` синтаксически допустимы, но для
своего кода предпочтительны точные правила (проверяемые генератором).

**Как это работает в сборке (проверено):** AGP выполняет `:app:mergeMasterReleaseArtProfile`
(сливает наш профиль с профилями библиотек из AAR), затем R8 **переименовывает** правила по
`mapping.txt` — поэтому в файле пишутся **исходные** (не обфусцированные) имена. На устройстве
`dumpsys package` показывает `Dexopt state: [status=speed-profile]`.

**Правила эксплуатации:**

1. **Не редактировать `baseline-prof.txt` руками** — только `tools/gen_baseline_profile.ps1`
   (после `:app:compileMasterReleaseJavaWithJavac`, иначе нет class-файлов).
2. **Перегенерировать при изменении стартового пути** (новый код в `MainActivity.onCreate`,
   воркеры, логгер, БД) — иначе профиль «протухает»: R8 удалит/переименует методы, правила
   станут пустышками.
3. **Только свои классы.** Библиотечные классы в профиль руками **не вписывать**: их
   поставляют AAR-профили, а точные сигнатуры чужих методов мы не контролируем.
4. **Не удалять** `baseline-prof.txt` и зависимость `profileinstaller` «для чистоты»: без них
   холодный старт деградирует (теряется AOT-компиляция стартовых методов).
5. **Startup Profile (dex layout) не внедрять, пока APK — один dex:** выигрыш этой оптимизации
   в том, чтобы стартовые классы попали в первый `classes.dex`; при одном dex класть нечего
   (проверено: `classes.dex` единственный). Пересмотреть при переходе на multidex.
6. **Замер обязателен на устройстве** (`tools/coldstart_measure.ps1`): наш пакет — **HOME-лаунчер** и держит
   foreground-сервис, поэтому `am start -W` холодный старт не измеряет (активность `singleInstance`
   уже на экране: «intent delivered to currently running top-most instance», `TotalTime: 0`), а
   `am force-stop` процесс убивает, но он **поднимается мгновенно** (`am force-stop` сам по себе
   **работает** — проверено на `com.android.settings`; дело **не** в lock task и **не** в Device Owner:
   `mLockTaskModeState=NONE`, DO сохраняется при `adb install -r` — `dpm list-owners` → `DeviceOwner,Affiliated`).
   Метрика берётся по логу (`Start proc` → активность → старт обновления → `Update flow completed`),
   а перезапуск для замера — связкой «`kill -9` под root + явный `am start`»; экран киоска гаснет
   по таймауту — «первый кадр» снимается лишь при включённом экране. Скрипт лежит в `tools/`
   (UTF-8 **с BOM**: PowerShell 5.1 читает `.ps1` без BOM как cp1251 и ломает кириллицу).
7. **Статистический вывод — только по ДИ, при N ≥ 30** (`tools/ab_compare.ps1`): сравниваются два APK,
   отличающиеся **только** `assets/dexopt/baseline.prof`; скрипт считает медиану, p25/p75, min/max и
   95 % ДИ медианы по порядковым статистикам, вердикт — по **непересечению** ДИ. Малые выборки (n=3)
   в выводы о скорости не годятся — «в пределах шума» это не результат.
   **Этап 2b (профиль по трассам через макробенчмарк) не внедрять без решения владельца:**
   он вводит Kotlin (`:baselineprofile`, `com.android.test`) и требует вывода пилота из kiosk-режима
   (macrobenchmark сам гасит/стартует приложение, а lock task это блокирует) — ADR-014.
   **Блоки A/B обязаны быть соседними по времени либо чередоваться.** Проверено на этом стенде:
   тот же APK, переизмеренный через 20 минут, дал −18 мс (`proc→config`) и −142 мс (`proc→flow`) —
   дрейф среды **больше** измеряемого эффекта профиля; при последовательных блоках («сначала всё
   without, потом всё with») дрейф маскируется под результат. Правильный порядок — переизмерять
   контрольный вариант после основного и сравнивать **соседние** блоки.

---

## 2. Правила кода (Java, Android)

1. **Совместимость:** Java 8 (`sourceCompatibility = VERSION_1_8`), **`minSdk 24`** (Android 7.0;
   поднят с 16 по результатам AppSec-аудита 2026-11-29 — решение владельца, см. `04 §3c`),
   **`targetSdk 36`** / `compileSdk 36` (там же). Для API выше уровня по-прежнему проверять
   `Build.VERSION.SDK_INT`: guard'ы не удалять.
   **Спутники targetSdk ≥ 31/34 (обязательны):** явный `android:exported` у каждого компонента
   с intent-filter; `FLAG_IMMUTABLE`/`FLAG_MUTABLE` в каждом `PendingIntent` (иначе
   `IllegalArgumentException` на Android 12+); `android:foregroundServiceType` +
   `FOREGROUND_SERVICE_*`-разрешение для каждого foreground-сервиса (иначе
   `MissingForegroundServiceTypeException` на Android 14+); `POST_NOTIFICATIONS` — для видимости
   уведомления-индикатора на Android 13+.
2. **Компоненты:** активити — `AppCompatActivity`; уважать существующий `singleInstance`
   launchMode у `MainActivity`; не менять поведение лаунчера без явной задачи.
3. **Контекст:** в долгоживущих объектах и Worker'ах хранить `getApplicationContext()`,
   а не `Activity` (иначе утечка памяти).
4. **Сеть:** только через `ServerService` (Retrofit). Не создавать «свой» HTTP-клиент.
   Для доступа к сервису — `ServerServiceKeeper.getServerServiceInstance(context)` и
   `getSecondaryServerServiceInstance(context)` (fallback на вторичный сервер обязателен).
5. **Обработка ошибок:** сетевые вызовы оборачивать в try/catch; при ошибке — пробовать
   secondary-сервер, затем логировать через `RemoteLogger` и возвращать ошибочный статус.
   Не «глотать» исключения молча в новом коде.
6. **Таймауты:** использовать `Const.CONNECTION_TIMEOUT`; не задавать бесконечные таймауты.
7. **Логирование:** через `RemoteLogger.log(context, Const.LOG_*, message)`, а не
   `Log.i` напрямую — иначе запись не попадёт в серверные логи. Учитывать, что запись
   уйдёт на сервер **только если подходит под правило логирования**.
8. **UI-безопасность:** после `dpm`-операций (factory reset, reboot, lock) обязательно
   сначала подтверждать действие на сервере, затем выполнять (см. `Confirm*Task`).
9. **Локализация:** пользовательские строки — в `res/values/strings.xml` (+ `-ru`),
   не хардкодить в Java.
10. **Разрешения:** не запрашивать разрешения, не нужные задаче; для Device Owner API
    проверять `Utils.isDeviceOwner(context)`.
11. **Двухсерверность:** сохранять паттерн «primary → secondary» в любом новом сетевом коде.
12. **Стиль:** CamelCase, SOLID, DRY; избегать God-классов (`MainActivity` уже большой —
    новую логику выносить в отдельные хелперы/воркеры).
13. **Снимок экрана (B3) требует включённого accessibility-сервиса, и сервис включается
    ПРОГРАММНО.** Команда `requestScreenshot` выполняется через
    `AccessibilityService.takeScreenshot()`, поэтому на устройстве обязан быть активен
    `CheckForegroundAppAccessibilityService` (`enabled_accessibility_services` +
    `accessibility_enabled = 1`).
    - **Включение делает сам клиент** через `util/AccessibilityServiceHelper`
      (`ensureEnabled(context)`), а не развёртывание руками. Точки вызова:
      `MainActivity.startServices()`, `ServiceHelper.startServices()`,
      `ConfigUpdater.updateRemoteLogConfig()` (самовосстановление на каждой синхронизации).
    - **Список разрешённых сторонних accessibility-сервисов — расширяется только «на себя»
      (2026-12-23).** Перед включением клиент вызывает
      `AccessibilityServiceHelper.ensurePermittedAccessibilityService(context)`
      (`DevicePolicyManager.setPermittedAccessibilityServices`, Device Owner, API 21+): если
      список ограничен, в него добавляется **наш пакет** и пакеты **уже включённых** сервисов
      (последнее — требование платформы: иначе вызов вернёт `false` и ничего не применит).
      Передавать `null` («разрешить все сторонние сервисы») **запрещено** — это сняло бы
      защиту устройства, а не добавило нам право. Отдельного `uses-policy` в
      `device_admin.xml` политика **не требует** (AOSP: `isDefaultDeviceOwner(caller) ||
      isProfileOwner(caller)`). Зачем: при ограниченном списке сервис оказался бы «включён,
      но не работает» — молча перестали бы работать снимок экрана (B3), удалённое управление
      (G10) и контроль foreground-приложения (V40). Чистая часть (`permittedAllowlist`,
      `isPackageToken`) покрыта JVM-тестами `AccessibilityServiceHelperTest`.
    - **Выдать себе `WRITE_SECURE_SETTINGS` через Device Owner НЕВОЗМОЖНО — проверено по AOSP
      (2026-12-23).** `setPermissionGrantState` принимает только **runtime**-разрешения
      (`isRuntimePermission(permission)` = `protectionLevel == dangerous`; AOSP
      `DevicePolicyManagerService`), для `WRITE_SECURE_SETTINGS`
      (`signature|privileged|development`) платформа возвращает `false` и **ничего не делает** —
      одинаково в `android-10.0.0_r1` и `android-14.0.0_r1`. Поэтому право выдаётся **только**
      `adb shell pm grant …` (или system/privileged-приложением); «самовыдачу» в код не
      добавлять. Разбор чужого рецепта — `temp/решение-адаптация.md`.
    - **Почему `SystemUtils.autoSetAccessibilityPermission` НЕ подходит** (и был
      исправлен): он писал в настройку **одну строку вместо списка**, то есть при
      включении сервиса aPuppet сносил все остальные — включая собственный сервис MDM,
      а с ним и «снимок экрана». Теперь он **объединяет** список (`merge` + сохранение
      флагов чужих сервисов) и возвращает `boolean`. Перезапись списка целиком —
      **запрещённый приём**: значение — общий системный список (сервисы вендора, средства
      доступности для людей с ограниченными возможностями).
    - **Требуется `WRITE_SECURE_SETTINGS`** (объявлена в манифесте; protection level
      `signature|privileged|development`). Выдаётся на устройстве один раз:
      `adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS`.
      Проверено на production user-build (`ro.build.type=user`, `ro.debuggable=0`):
      `pm grant` проходит, **разрешение переживает обновление APK**. Без разрешения
      приложение **не падает** — `AccessibilityServiceHelper` возвращает `false` и пишет
      `WARN`, а `MainActivity` показывает прежний диалог (ручное включение).
    - **Почему не Device Policy API:** `DevicePolicyManager.setSecureSetting` без
      `WRITE_SECURE_SETTINGS` выдать нельзя — `ENABLED_ACCESSIBILITY_SERVICES` отсутствует
      в `SECURE_SETTINGS_DEVICEOWNER_ALLOWLIST` (проверено по AOSP), вызов даёт
      `SecurityException`. `setPermittedAccessibilityServices` только **разрешает** сервис,
      но не включает его.
    - **Логика списка вынесена в чистые функции** и покрыта тестами
      (`AccessibilityServiceHelperTest`, 13 тестов): объединение без потери чужих сервисов
      и их флагов, идемпотентность, удаление вместе с флагом.
    - Проверка готовности устройства: `adb shell dumpsys accessibility | grep -A1 QMDM` →
      у bound-сервиса `isDefault=true` и `capabilities=129`
      (128 = `CAN_TAKE_SCREENSHOT`, 1 = `CAN_RETRIEVE_WINDOW_CONTENT`); отсутствие 128
      означает, что `android:canTakeScreenshot="true"` не применён и снимок не сработает.

14. **Инъекция жестов (G10) требует `canPerformGestures="true"` — так же проверяется
    атрибутом, а не «на глаз».** Команды/сессии удалённого управления выполняют касания и
    свайпы через `AccessibilityService.dispatchGesture()`. Условия корректной работы:
    - **`android:canPerformGestures="true"`** в `res/xml/accessibility_service_config.xml`
      — **добавлен 2026-11-19**, и это **доказано A/B-спайком** на `RF8N90KMN9J` (API 31):
      **без** атрибута `dispatchGesture()` вернул `true`, но **callback не пришёл вообще** —
      жест **не выполнен**; **с** атрибутом — `onCompleted`, жест выполнен.
      Проверка: `dumpsys accessibility` → `capabilities` содержит бит `CAN_PERFORM_GESTURES`
      (наблюдалось: дамп `129` → `161`, разница `+32` = бит жестов).
    - **Код возврата `dispatchGesture()` НЕ доказывает доставку** — он означает лишь
      «запрос принят». Факт выполнения определять **только по `GestureResultCallback`**
      (`onCompleted`/`onCancelled`) с таймаутом. Это найдено спайком: наивная проверка
      «`if (dispatchGesture(...)) ok`» дала ложное «работает» на неработающей инъекции.
    - **Свайп/драг** — `GestureDescription.StrokeDescription(path, 0, duration, willContinue=true)`
      и продолжение через `continueStroke()`; одна короткая `StrokeDescription` даёт
      только тап-жест, «перетаскивание» не заработает.
    - **Текст** — `ACTION_SET_TEXT` по узлу в фокусе (`findFocus(FOCUS_INPUT)`), а не
      `dispatchGesture` (он текст не вводит). **Содержимое поля не логируется никогда**
      (`04-security-mdm.md` §1.2).
    - **Координаты нормируются** (`x / width`, `y / height`) — иначе разные экраны
      (1080×2340 против планшета) ломают попадание.
    - **Фильтр `packageNames` доступ к узлам НЕ блокирует** (проверено спайком:
      при `packageNames="…launcher,…systemui"` узел `com.android.settings` **виден**),
      поэтому расширять список ради `ACTION_SET_TEXT` **не нужно** — техдолг №35 закрыт.
    - **Тайм-аут на `dispatchGesture`** обязателен (callback/`CountDownLatch`) — как в
      `ScreenshotCapture`; без него сбойный сервис подвешивает вызов.
    - `INJECT_EVENTS` **не использовать**: protection level `signature|privileged`,
      обычному приложению не выдаётся, `pm grant` не помогает.
    Основание — `memory-bank/adr-004-remote-control-transport.md` (G10, §«Спайк»).

15. **Конвейер кадров G10: платформенный rate-limit `takeScreenshot` — обязательный пейсинг.**
    Измерено на `RF8N90KMN9J` (API 31): подряд идущие снимки **отклоняются** с `errorCode=3`.
    - **Без паузы успевает 1 кадр из 10**; 250 мс — обычно 10/10, **300 мс — стабильно 10/10**.
      **Рабочая частота сессии — 3 fps** (пауза ≈ 333 мс), а не «чем чаще, тем лучше».
    - `errorCode=3` — **сигнал backpressure** (снизить fps), а не сбой сессии.
    - Измеренная стоимость 480p JPEG q60: **113–153 мс**, кадр **24.8–36.5 КБ** →
      **0.6–0.9 Мбит/с** при 3 fps (ориентир для `wss`).
    - **Нельзя писать наивный цикл без пейсинга** — он даёт ~10 % кадров и «дёрганое» изображение,
      при этом статическая проверка кода это не видит (найдено только на устройстве).

16. **Экран блокировки не снимает lock task, если требуется киоск.** `LockActivity` выходит из
    lock task (и не отправляет HOME) только когда киоск не нужен
    (`ProUtils.kioskModeRequired() == false`). Иначе закрытие экрана блокировки по `UNLOCK_DEVICE`
    гасит только что включённый киоск: команды `enableKiosk` и `configUpdated` (для unlock) приходят
    одновременно, и результат зависит от порядка — киоск включается и сразу пропадает.
    Найдено прогоном на устройстве (2026-11-28, дефект №44-бис): фикс в
    `LockActivity.stopLockTaskIfRunning()`, проверено — киоск включается и **остаётся**.
    Связано: `pro/KioskCommandPolicy` (решение о режиме), `ProUtils.kioskModeRequired`
    (переопределение от команды сервера имеет приоритет над `kioskMode` конфигурации).

    **Инварианты ядра киоска (`ProUtils`, ревизия 2026-12-30).** Обязательны к сохранению:
    - **`startCosuKioskMode` при `IllegalArgumentException` из `startLockTask()` возвращает
      `false`** (киоск НЕ запущен — активность не в белом списке). Возврат `true` в этой ветке
      раньше заставлял вызывающего прервать отрисовку контента и показать пустой экран
      (дефект найден ревизией). Ветка `SecurityException` (не Device Owner) сохраняет прежнее
      поведение (запуск приложения без lock task).
    - **`updateKioskAllowedApps` обёрнут в `try/catch` и возвращает `boolean`** — `SecurityException`
      (не Device Owner) иначе уходила наверх и роняла ресивер `ACTION_KIOSK_MODE`, который обязан
      быть «неубиваемым».
    - **Выход из lock task — единая точка `ProUtils.unlockKiosk`:** перегрузка с `Activity`
      (дополнительно `stopLockTask()` + очистка белого списка) и перегрузка с `Context`
      (только очистка списка — для `PushNotificationProcessor`, где активной Activity нет).
      Дублирования логики в воркере быть не должно.
    - **`isKioskModeRunning` использует `ActivityManager.LOCK_TASK_MODE_LOCKED`**, не «магическое» `1`.
    - **`preventStatusBarExpansion`/`preventApplicationsList` возвращают `null`, если `addView`
      не удался** (оверлей не добавлен) — вызывающий не должен считать, что заглушка на месте.
    - **`getAllowedApps` — параметр `enableSettings`** (не `z`): «Настройки» попадают в белый список
      только для аварийного сценария «Включить Wi-Fi» (`networkErrorWifiClicked`).
    - Маска возможностей — только через `kioskFeatures()`/`KioskFeaturePolicy` (JVM-тесты);
      в `startCosuKioskMode` дублирующего описания маски нет (ссылка на политику).

17. **Ориентация экрана — поле конфигурации `orientation`, применяется кодом ТОЛЬКО в режиме
    лаунчера Qurity MDM (2026-12-28).** Обязательно к соблюдению:
    - **Единая точка применения — `Utils.setOrientation(Activity, ServerConfig)`**: у `null`/`0`
      выставляется `SCREEN_ORIENTATION_UNSPECIFIED` (политика **обратима**), у `1`/`2`
      (`Const.SCREEN_ORIENTATION_PORTRAIT/LANDSCAPE`) — портрет/альбом.
    - **Применяется только в ветке «режим блокировки Qurity MDM» (`runDefaultLauncher == false`)**
      в `MainActivity.showContent` (после отрисовки сетки), по временному «замку» `orientationLocked`,
      который ставится в `updateConfig()` (`lockOrientation()` — фиксирует **текущую** ориентацию
      на время пересбора конфигурации, чтобы UI не «дёргался»).
    - **При `runDefaultLauncher == true` (`openDefaultLauncher()`/`finish()` — ранний выход)
      ориентация НЕ навязывается.** В One UI принудительно выставить альбомную ориентацию в этом
      режиме нельзя — это штатное поведение, **не дефект**. Политика «Ориентация» относится к
      экранам **нашего** лаунчера.
    - **`LockActivity` — всегда портретная:** в `AndroidManifest.xml` у неё
      `android:screenOrientation="portrait"` — **осознанное решение, а НЕ дефект** (экран блокировки
      не должен поворачиваться). Из кода ориентацию на ней **не** переключаем.
    - Отключатель для отладки — `BuildConfig.DISABLE_ORIENTATION_LOCK` (дефолт `false`; в релизе
      оставлять `false`).
    - Ориентацию **чужих приложений** политикой задать нельзя (публичного Device Owner API нет) —
      `setRequestedOrientation` действует только на активности **нашего** процесса.

18. **Инвентарь приложений (V41) — «просканировать телефон».**
    Команда сервера `SCAN_APPS` → push `scanApps` → клиент сканирует установленные приложения
    (`util/InstalledAppsScanner`, `PackageManager.getInstalledPackages`; разрешение
    **`QUERY_ALL_PACKAGES`** объявлено в манифесте) и присылает снимок на
    `PUT /rest/plugins/deviceapps/list/{number}` → сервер `device_apps` → панель показывает список и
    импортирует выбранные приложения в конфигурацию. Обязательно к соблюдению:
    - **Артефакт не создаётся** (ответ — структурированный список, а не файл): иначе в «Полученных
      артефактах» висела бы запись `PENDING`, которую никто не закроет.
    - **Отправка в оба контура** (primary → secondary) — как у всех вызовов клиента.
    - **Лимит и честное «обрезано»**: `MAX_ENTRIES = 2000`, при превышении ставится `truncated = true`
      (панель обязана это показать: неполный список нельзя выдавать за полный).
    - **Импорт не устанавливает и не удаляет приложения** — только разрешает/показывает их в
      конфигурации (для системных приложений иного смысла нет).
    - **R8:** DTO лежат в `launcher/json/**` (keep уже действует) — переименование геттеров
      сломало бы JSON. Новый класс `InstalledAppsScanner` под keep не требует (вызовы прямые).

19. **Запрет запуска приложений вне списка конфигурации (V40) — «монитор foreground».**
    Поле `blockUnlistedApps` (по умолчанию `false`) включает блокировку: приложение, которого нет
    в `config.applications`, возвращает пользователя на лаунчер (тост «Доступ запрещён», см. ниже).
    Решение принимает **чистая** `util/AppLaunchPolicy` (JVM-тесты, паттерн `FileAccessPolicy`).
    Обязательно к соблюдению:
    - **Не сужать фильтр событий.** `accessibility_service_config.xml` — **без** `android:packageNames`:
      иначе события `typeWindowStateChanged` не доставляются для посторонних пакетов, и блокировка
      не срабатывает (фильтр удалён 2026-12-02).
    - **Always-allow неизменяем:** свой пакет, SystemUI, GSF, **системные «Настройки»
      (`com.android.settings`)**, установщик пакетов, контроллер разрешений, текущая клавиатура,
      текущий HOME **и ЛЮБОЙ лаунчер устройства** (все HOME-приложения). Иначе устройство становится
      неуправляемым. **«Настройки» и лаунчеры — исключения безусловные** (правило проекта, 2026-12-24):
      «Настройки» добавлены в `AppLaunchPolicy.ALWAYS_ALLOWED`; лаунчеры резолвятся
      `queryIntentActivities(ACTION_MAIN+CATEGORY_HOME)` (`CheckForegroundAppAccessibilityService
      .resolveLauncherPackages`) и передаются в `shouldBlock(..., launcherPackages)`. Параметр
      `settingsAllowed` из политики **убран** — «Настройки» блокировать нельзя ни при каком режиме.
    - **Пустой список приложений ⇒ не блокировать** («нечем запрещать» — иначе «кирпич»).
    - **Админский выход** «permissive» (`ACTION_PERMISSIVE_MODE`, AdminActivity/push) действует
      временно и **сбрасывается** при синхронизации конфигурации (`ConfigUpdater.applyAppBlockingPolicy`).
    - Механизм **реактивный** (возможно краткое мелькание) — известное ограничение; «жёсткий»
      режим = киоск (lock task, `setLockTaskPackages`), он уже ограничивает список приложений.
    - **Куда возвращать — возврат на лаунчер по умолчанию (обновлено 2026-12-24).**
      После блокировки приложения пользователь **всегда** возвращается на лаунчер по умолчанию
      (системный интент `ACTION_MAIN`/`CATEGORY_HOME`, метод `MainActivity.openDefaultLauncher()`).
      Решение «куда возвращать» инкапсулировано: accessibility-сервис вызывает
      `pressHome()` (`GLOBAL_ACTION_HOME`) — система сворачивает приложение.
      **⚠️ В киоске возврат «на лаунчер по умолчанию» НЕ вызывать — это самоперезапуск (дефект
      2026-12-29).** В режиме киоска лаунчером по умолчанию является **сам Qurity MDM**; тогда
      `openDefaultLauncher()` запускал HOME самим собой → система перезапускала `MainActivity`,
      повторный `onResume` снова уходил на возврат, активити закрывалась (`finish()`) и создавалась
      заново — **бесконечный цикл «HOME → launch → finish → HOME»**, лаунчер переставал отвечать
      (проявилось на конфигурации `test`: `blockUnlistedApps=true` + киоск + открытие «Галереи»).
      Правило: возврат выполняется **только если Qurity MDM не является текущим HOME**
      (чистое решение `AppLaunchPolicy.shouldOpenDefaultLauncher(qmdmIsHome)`, JVM-тесты);
      при `qmdmIsHome == true` блокировка завершается **тостом «Доступ запрещён» и пребыванием
      на рабочем столе Qurity MDM** — чужое приложение уже свёрнуто `pressHome()`. Дополнительно
      `hideApplicationNotAllowed()` **сбрасывает** `blockToastHandled` и снимает
      `EXTRA_BLOCKED_PACKAGE`, чтобы повторный `onResume`/пересоздание активити не повторили
      возврат (разрыв петли). Проверка — обязательный прогон на устройстве в киоске.
    - **Окно «Доступ запрещён» заменено на БРЕНДОВЫЙ ТОСТ (2026-12-24).** Полноэкранный
      оверлей `applicationNotAllowed` больше **не показывается**: блокировка приложения
      сопровождается коротким тостом и возвратом на лаунчер по умолчанию. Единая точка оформления —
      `util/BlockedAppToast.show(context, pkg)`. Текст — строка `access_to_app_denied`
      (**«Сообщение Access is denied»**, эмодзи ⚠️ + `%s`).
      **⚠️ ДЕФЕКТ Android 11+ (найден прогоном 2026-12-24 на `RF8N90KMN9J`, Android 12):**
      система **блокирует КАСТОМНЫЕ тосты** (`Toast.setView`) от пакета, который в момент показа
      **не в foreground**: `NotificationService: Blocking custom toast from package … due to package
      not in the foreground`. Наш сценарий — блокировка ЧУЖОГО приложения сервисом, то есть наш пакет
      как раз не foreground → кастомный тост **не показывался вовсе** (в логе — `Blocking custom toast`,
      на экране — тишина). Поэтому `BlockedAppToast` — **гибрид**:
      - приложение **в foreground** → кастомный тост (`setView`, `layout/toast_access_denied.xml`:
        **крупный щит без фона** `@drawable/ic_brand_shield_48dp` 36dp + **красный** жирный текст);
      - **не в foreground** (API ≥ 30) → **системный текстовый** `Toast.makeText` (ограничение
        Android 11 касается ТОЛЬКО кастомных тостов; текстовый показывается всегда; щита в этом
        режиме нет — это принятый компромисс ради видимости).
      Проверка дефекта: в `logcat` **не должно быть** `Blocking custom toast` при срабатывании
      блокировки (до правки он был всегда). Требование: показ только из main-thread (`Handler` у сервиса).
      Логи: `Blocked package by accessibility: <pkg>` → `Blocked package minimized, returned to default
      launcher: <pkg>, home=true|false` (сервис) либо `Blocked package: shown toast, returning to
      default launcher: <pkg>` (Activity).
      **Инфраструктура оверлея** (`layout_application_not_allowed.xml`, `createApplicationNotAllowedScreen`,
      `hideBlockOverlayRunnable`, `BLOCK_OVERLAY_VISIBLE_MS`) сохранена, но оверлей **не выводится** —
      не удалять без отдельного решения (в нём была админ-кнопка входа).
    - Ряд кнопок окна «Доступ запрещён» — **равные доли ширины** (`layout_application_not_allowed.xml`):
      прежняя фиксированная ширина 150dp обрезала длинную подпись «Администратор» (2026-12-24).
      (На случай возврата оверлея; в текущем поведении окно не показывается — см. выше.)

20. **Ограничения устройства (V42): управляемость вместо скрытых тумблеров.**
    - **`no_safe_boot` управляется конфигурацией** (чекбокс каталога `restrictions`), а не
      безусловно: клиент применяет политику идемпотентно (`Utils.applySafeBootPolicy` из
      `ConfigUpdater.updatePolicies()`) и при снятой политике ограничение **явно снимает** —
      иначе оно «залипло» бы от прежнего безусловного наложения. Безусловный вызов в
      `MainActivity` убран.
    - **USB-запрет разделён** на два ограничения каталога — `no_usb_file_transfer` и
      `no_physical_media`; парный путь `Utils.lockUsbStorage` удалён, поле `usbStorage` клиентом
      напрямую **не применяется** (сервер выводит его из `restrictions` для старых APK и compliance).
    - Новые ограничения добавлять **в каталог `restrictions`** (применяются diff-ом
      `RestrictionPolicy`), а не отдельными тумблерами/полями конфигурации.

21. **Тайный жест на экране блокировки — вход в админ-панель (2026-12-05).**
    - На `ui/LockActivity` добавлен **скрытый жест**: N быстрых тапов по логотипу
      (`SECRET_TAP_COUNT = 5`, окно `SECRET_TAP_WINDOW_MS = 3000`) открывают диалог пароля
      администратора → при успехе `AdminActivity`. Визуальных подсказок нет; жест **не
      ослабляет** блокировку (без пароля входа нет) и **не снимает lock task**
      (`ProUtils.unlockKiosk` молча не вызывается — устройство остаётся заблокированным).
    - **Лимит попыток:** `AdminPasswordManager.MAX_ATTEMPTS = 5`, блокировка `LOCKOUT_MS = 5 мин`;
      состояние — в DE-хранилище (переживает перезапуск процесса). Неудачи входа пишутся
      через `RemoteLogger` — **без** значений пароля/хеша.

22. **Пароль администратора: онлайн + офлайн (гибрид A+B, 2026-12-05).**
    - Единый источник логики — `helper/AdminPasswordManager` (чистые методы + JVM-тесты).
      Порядок проверки: **онлайн** (`ServerConfig.getPassword()` из панели; SHA-256, legacy MD5
      по длине 32) → **локальный override** (`OfflinePasswordStore`; задаётся в меню клиента) →
      **производный** (`deriveDefault`: последние 6 цифр от `serial → IMEI → deviceId`).
    - **Секреты — только Keystore:** override хранится **зашифрованным** (Android Keystore,
      AES/GCM, `OfflinePasswordStore`); внешняя зависимость `security-crypto` намеренно не
      подключена (правила допускают «EncryptedSharedPreferences **или** Android Keystore»).
      Сбой чтения/крипто → деградация к производному значению (не падать, не блокировать админа).
    - **Локальный сброс до заводских** (кнопка в `ui/AdminActivity`, `factoryReset`): обязательное
      подтверждение **подтверждающим словом** (`factory_reset_confirm_word`); выполняется локально
      (`Utils.factoryReset` → `dpm.wipeData(0)`), сеть не требуется. Операция необратима →
      событие пишется в `RemoteLogger` (правило §3 `04-security-mdm.md`).
    - Значения паролей и хешей **никогда** не логируются (§1.2 `04-security-mdm.md`).
    - **i18n новых админ-строк:** базовые строки помечены `translatable="false"` (английский),
      русский перевод — в `values-ru`. Осознанно: политика проекта — `lint-baseline.xml`
      **уменьшать**, а не пополнять `MissingTranslation`.
    - **Панель может показать производный пароль** (маршрут **D20**, `03-api-contracts.md`; ADR-025):
      это **не секрет** (вычисляется из serial, который панель и так показывает), а удобство
      восстановления — поэтому показывать разрешено, но **только** роли с правом `device:write`,
      с аудитом и **обязательной оговоркой о приоритете** (значение не действует, если задан
      онлайн-пароль или локальный override). Алгоритм сервера обязан совпадать с
      `AdminPasswordManager.deriveDefault` — тест-векторы `RF8N90KMN9J → 597853` и
      `IMEI-123456789012 → 789012` (`AdminPasswordPolicyTest`).

23. **Bluetooth allowlist (V43, 2026-12-07) — подключение только к разрешённым устройствам.**
    Публичного per-device whitelist в Android **нет**, поэтому политика **двухслойная**:
    (1) предсопряжение разрешённых (`BluetoothAdapter.getRemoteDevice` + `createBond()`);
    (2) запрет конфигурирования (`addUserRestriction(UserManager.DISALLOW_CONFIG_BLUETOOTH)`).
    Обязательно к соблюдению:
    - **`removeBond()` — скрытый API** (`@UnsupportedAppUsage`): снять сопряжение с «лишними»
      публично **нельзя** — только честная диагностика (`BluetoothPolicy.extras`), а не удаление;
    - **`BLUETOOTH_CONNECT` (API 31+)** нужен для `getBondedDevices`/`createBond`: при отсутствии
      права — управляемая деградация (`SecurityException` → `WARN`), **без падения**; Bluetooth-вызовы —
      под `@SuppressLint("MissingPermission")`;
    - логика — в **чистом** `util/BluetoothPolicy` (+ JVM-тест), Android-вызовы — в
      `helper/BluetoothPolicyManager` (по образцу `SecurityPolicyManager`, G9);
    - применение — из `ConfigUpdater.applySecurityPolicies()`; фактические MAC уходят в отчёт G9
      (`DeviceSecurityReport.bondedBluetoothDevices` → compliance `BLUETOOTH_UNEXPECTED_DEVICE`);
    - политика активна только при `bluetoothEnforceAllowlist==true` **и** Device Owner **и**
      `bluetooth != off`; пустой список = строгий режим «сопрягать нельзя ничего»;
    - **MAC в логи не выводить** сверх необходимого (§1.2 `04-security-mdm.md`).
24. **Повтор после сбоя в Direct Boot: WorkManager недоступен — повторяй в процессе.** В locked-режиме
    `WorkManager` не может планировать работу (его состояние лежит в CE-хранилище), поэтому ветка
    «отложить до разблокировки» обязана иметь **реальное** продолжение, а не только запись в лог:
    иначе сбой в locked-режиме оставляет канал мёртвым до разблокировки — дефект №21 (push-канал
    поднимался только через 19 минут после перезагрузки). Эталон —
    `PushNotificationMqttWrapper.scheduleInProcessRetry` (отложенный `Runnable` в `Handler` главного
    потока; отменяется новой попыткой подключения и `disconnect()`). Проверять **прогоном на
    устройстве**: перезагрузка → время до `connect success!` (норма — секунды, не минуты).
25. **Выдача камеры/микрофона и геолокации Device Owner'ом — только при `canAdminGrantSensorsPermissions` (Android 12+).**
    Камера/микрофон **и геолокация** (плюс `ACTIVITY_RECOGNITION`, `BODY_SENSORS`) — «сенсорные» разрешения
    (AOSP `SENSOR_PERMISSIONS`). `setPermissionGrantState(..., GRANTED)` для них платформа **отвергает**,
    если у DO флаг `false`: клиентский `Utils.autoGrantRequestedPermissions` («Разрешения для других приложений»)
    выдать их не может, какими бы ни были настройки конфигурации. Флаг задаётся **на provisioning**, не в
    конфигурации: `adb shell dpm set-device-owner …` → `true`; fully-managed (QR/zero-touch) →
    `!EXTRA_PROVISIONING_SENSORS_PERMISSION_GRANT_OPT_OUT` (дефолт — `true`; extra только «опт-аут»).
    Публичного сеттера «включить потом» нет — лечится **пере-провижинингом** (factory reset — решение владельца).
    Проверка: `adb shell dumpsys device_policy` → `Admin can grant sensors permission: {0=…}`.
    **Словарь стратегии** согласован на сервере: панель `auto_all|auto_ask_location|auto_deny_location|ask_user`
    → клиент `asklocation|denylocation|askall` (`com.qmdm.util.AppPermissionStrategy`; `03-api-contracts.md` §4.3).
26. **Держать экран включённым, пока на зарядке (`kioskScreenOn`) — системная настройка под Device Owner.**
    Флаг конфигурации `kioskScreenOn` (панель: «Держать экран включённым» в карточке «Режим киоска») клиент
    применяет через `Settings.Global.STAY_ON_WHILE_PLUGGED_IN` (`Utils.setStayOnWhilePluggedIn`; значение
    собирает чистая `util/ScreenOnPolicy` — `"7"` = сеть+USB+беспроводная, `"0"` = снять). Обязательно:
    - **только Device Owner** (`DevicePolicyManager.setGlobalSetting`); иначе метод выходит без действий;
    - **обратимость:** при выключенном флаге настройка **явно снимается** (`"0"`) — как `applySafeBootPolicy`,
      иначе политика «залипла» бы на устройстве;
    - **отказ не выпускать наружу:** ключ может отсутствовать в allowlist на отдельной сборке →
      `SecurityException` ловится, пишется `WARN` в `RemoteLogger`, приложение не падает;
    - **факт применения проверяется ЧТЕНИЕМ обратно (2026-12-20, §11.9)** — платформа умеет
      «принять вызов и не записать значение»: пока у админа задан `setMaximumTimeToLock`
      (поле `keyguardTimeoutSecs`), ветка `setGlobalSetting` в `DevicePolicyManagerService`
      **молча возвращается** (исключения нет) и `STAY_ON_WHILE_PLUGGED_IN` не меняется — то есть
      комбинация «Держать экран включённым» + «Тайм-аут блокировки» даёт **тихий отказ**.
      Поэтому `Utils.setStayOnWhilePluggedIn` после записи читает
      `Settings.Global.STAY_ON_WHILE_PLUGGED_IN` и `DevicePolicyManager.getMaximumTimeToLock(admin)`,
      а решение принимает чистая `ScreenOnPolicy.evaluate(...)` (4 исхода:
      `EFFECTIVE` / `SKIPPED_BY_LOCK_TIMEOUT` / `MISMATCH` / `UNKNOWN`): расхождение → `WARN`
      `kioskScreenOn not applied: …`; **прочитать не удалось — это НЕ отказ** (иначе был бы ложный
      сигнал на каждой синхронизации); уже достигнутое желаемое состояние `WARN` не даёт;
    - применение — в `Utils.applyEarlyNonInteractivePolicies` (неинтерактивная политика состояния, рядом
      с `setScreenTimeoutPolicy`). Разбор — `memory-bank/plan-screen-on.md`, §11.9 `plan-samsung-debloat.md`.

27. **Split-пакеты приложений (APKS / XAPK / APKM) — «base + splits» в одной сессии установки.**
    Современные приложения распространяются не одиночным APK, а **ZIP-контейнером**: `base`-APK +
    split-ы (по ABI/плотности/языку). Поддержаны три формата: **APKS** (bundletool/AAB),
    **XAPK** (APKPure), **APKM** (APKMirror). Обязательно к соблюдению:
    - **Формат определяется по расширению** URL/имени файла (`util/SplitApkPolicy.isBundleFileName`:
      `apks|xapk|apkm`, регистр и query не важны). Сервер определяет контейнер по контенту
      (не парсится как APK) — поэтому файл с переименованным расширением он всё равно распознаёт,
      но клиент опирается на имя, полученное из URL загрузки (расширение сохраняет `SafeFileNamePolicy`).
    - **Base-APK выбирается не «на глаз»**, а по манифесту контейнера (`manifest.json` / `meta.sai_v2.json`,
      split-id `base`), затем по именам (`base.apk`, `base-master.apk`, единственная не-split запись),
      затем по размеру. Это важно для **обфусцированных APKM** (`0.apk`,`1.apk`) — по имени их не различить.
    - **В сессию `PackageInstaller` base пишется как `base.apk`**, split-ы — под своими split-id
      (`config.arm64_v8a.apk`). Запись всех частей — одна сессия `MODE_FULL_INSTALL` (`util/SplitApkUtils`).
    - **Распаковка — только безопасная** (`SplitApkPolicy.isSafeEntryName`): отказ `..`, абсолютных
      путей, `C:/`, управляющих символов (Zip Slip, `04-security-mdm.md` §2), лимиты
      `MAX_ENTRIES = 5000` и `MAX_TOTAL_UNCOMPRESSED_BYTES` (ZIP-бомба), имена на диске — только
      из набора `[A-Za-z0-9._-]` (`sanitizeName`).
    - **Без Device Owner split-пакет не установить** (только сессия `PackageInstaller`, а не
      `ACTION_VIEW`): в `requestInstallApplication` — управляемая деградация (WARN + `onInstallError`),
      «половину» приложения (только base) не ставим.
    - **OBB-ресурсы не доставляются** (отдельная подсистема): контейнер с ними устанавливается,
      но в лог пишется WARN — не выдавать частичное за полное.
    - Разбор решений — `memory-bank/plan-apk-bundles.md`; серверная сторона —
      `com.qmdm.util.SplitApkBundle` + `service/ApkInspectionService` (метаданные для панели).

28. **Детект root и провенанс сборки — обязательные элементы клиента (2026-12-11).**
    - **Детект root/незащищённой сборки ОС** идёт в отчёт G9 (`DeviceSecurityReport.rooted`)
      → сервер пишет `devices.security_rooted` (V45) → compliance-код **`DEVICE_ROOTED`**.
      Признаки — только **локальные** (`util/RootPolicy`: пути `su`, артефакты Magisk, пакеты
      менеджеров root, `test-keys`, `Build.TYPE != "user"`).
      **Play Integrity / SafetyNet не использовать:** требуют Google Play Services, которых на
      закрытом корпоративном контуре нет. Решение принимает **чистая** `RootPolicy.isRooted(Signals)`
      (JVM-тесты), сбор признаков — только в `SecurityPolicyManager` (ввод-вывод отделён).
    - **Пути/имена пакетов в лог не писать** — это индикаторы компрометации, а не данные отчёта
      (`04-security-mdm.md` §1.2); в лог идёт одна строка «root or debug build detected».
    - **`DEVICE_ROOTED` — нарушение без выключателя** в политике соответствия: root обходит любую
      политику, поэтому отдельного флага «проверять root» нет. Отсутствие данных (`rooted = null`,
      старый APK) нарушением **не** считается — «нет данных» ≠ «рутован».
    - **Провенанс:** `BuildConfig.GIT_COMMIT` (короткий git-commit, генерируется в `app/build.gradle`
      из `git rev-parse --short=12 HEAD`, при отсутствии git — `unknown`) уходит в
      `POST /rest/public/sync/info` (`DeviceInfo.gitCommit`) и показывается в карточке устройства.
      По нему находят исходники релиза вместе с `mapping.txt` **без доступа к устройству** —
      обязательный шаг разбора инцидента в парке (§1.4.1 «`mapping.txt` обязан сохраняться»).
    - Разбор решений и границы (положительный путь root проверяется только unit-тестами —
      рутовать боевое устройство нельзя) — `memory-bank/plan-root-provenance.md`.











29. **Двухфакторная защита админ-доступа (TOTP, RFC 6238) — этап 1: выход из киоска (2026-12-11).**
    - **Снятие из панели (V46, реализовано 2026-12-11).** Серверный флаг `adminTotpAllowed=false` —
      способ снять второй фактор **без телефона** (утеря/поломка): клиент применяет его в
      `ConfigUpdater.applyAdminTotpPolicy()` (лог `Admin TOTP: disabled by server flag`). Флаг
      **не включает** второй фактор: `true` = «не мешать», отсутствие поля = тоже `true`
      (инициализация поля в `json/ServerConfig`). Код восстановления — **только цифры** (10 знаков),
      поля ввода кода/кода восстановления — `inputType="number"` + `maxLength=10`.
      Спецификация — `memory-bank/plan-totp-killswitch.md`; 2FA веб-панели — `adr-016-panel-totp-2fa.md`.
    Опциональный второй фактор поверх пароля: `LockActivity` после `AdminPasswordManager.verify()`
    показывает диалог кода (`AdminTotpManager.verifyStepUp`). Обязательно к соблюдению:
    - **Секрет не покидает устройство.** `helper/AdminTotpStore` хранит его либо как **неэкспортируемый
      HMAC-ключ Android Keystore** (режим `KEYSTORE_HMAC`, только для SHA-256 — Keystore запрещает
      дайджесты < 224 бит), либо как Base32 под AES/GCM (режим `ENCRYPTED_BLOB`, фолбэк). Через панель
      секрет не передаётся (позиция ADR-005 §3a.1).
    - **Алгоритм: SHA-256 по умолчанию**, SHA-1 — опция совместимости. Обоснование — **не** «стойкость
      HMAC» (коллизионные атаки на SHA-1 к HMAC не относятся), а возможность аппаратного Keystore-HMAC
      (ADR-015 §3.2).
    - **Единый счётчик попыток** с паролем (`AdminPasswordManager.next`), иначе TOTP — неограниченный
      оракул подбора; **replay-guard** по шагу времени; **fail-closed** при недоступности секрета
      (вход не открывается, статус `UNAVAILABLE`).
    - **Код восстановления** — обязательный, одноразовый, хранится хешем (SHA-256), показывается один раз;
      он и (в бэклоге) панельный kill-switch — путь спасения при утере телефона.
    - **Диалоги ввода секретов — `FLAG_SECURE`** (пароль и TOTP): иначе QR/секрет/код снимаются
      скриншотом, удалённой поддержкой (G10) и командой `REMOTE_SCREENSHOT`.
    - **Логи:** `RemoteLogger` получает только факты (`enabled/disabled/accepted/rejected`); коды,
      секреты, QR и хеши не пишутся **никогда** (`04-security-mdm.md` §1.2).
    - Логика покрыта JVM-тестами **по векторам RFC 6238** (`TotpPolicyTest`), UI — `dialog_enter_totp.xml`,
      `dialog_totp_enroll.xml`; включение/отключение — в `AdminActivity` («Двухфакторная защита (TOTP)»).
    - **Порядок в `ConfigUpdater.updatePolicies()` — часть контракта отчёта G9 (дефект 2026-12-12).** Политики,
  влияющие на поля отчёта (`applyAdminTotpPolicy` → `DeviceSecurityReport.totpEnabled`), обязаны применяться
  **до** `applySecurityPolicies()` (отправка отчёта): иначе первый отчёт после изменения политики уходит со старым
  значением и панель видит расхождение «устройство уже без 2FA, а панель пишет «включён»» до следующей
  синхронизации. Правило распространять на новые поля отчёта, зависящие от применяемых политик.
- Разбор и бэклог (kill-switch из панели, 2FA веб-панели) — `memory-bank/adr-015-totp-stepup.md`,
      `memory-bank/plan-totp-stepup.md`.

30. **MQTT: не переподключаться поверх живого (или уже переподключающегося) соединения — иначе дубль сессии
    с тем же `client id`.** Дефект 2026-12-14 (техдолг №50): серия обновлений конфигурации вызывала
    `ConfigUpdater.setupPushService()` → `PushNotificationMqttWrapper.connect()` в момент, когда Paho уже
    переподключался (`isConnected() == false`), клиент сбрасывался и создавался заново ⇒ **вторая** сессия с
    тем же `client id` ⇒ брокер перехватывал сессию (`session taken over`), старая сторона видела обрыв и
    переподключалась — шторм ~2 подключения/с, предохранитель (15/мин) глушил MQTT **до перезапуска приложения**
    (команды приезжали только 15-минутным опросом). Обязательно к соблюдению:
    - решение «подключаться или нет» — только через чистое правило `util/MqttConnectGuard`
      (`CONNECT` / `SKIP_ALREADY_CONNECTED` / `SKIP_AUTOMATIC_RECONNECT` / `RECONNECT_KEEPALIVE` /
      `RECONNECT_IDENTITY`), покрытое JVM-тестами; в `connect()` — не «своя» проверка по одному keepalive;
    - **пока идёт автопереподключение Paho** (`setAutomaticReconnect(true)`), `connect()` обязан быть no-op:
      подписку выполнит `connectComplete()` (флаг `automaticReconnectInFlight` ставится в `connectionLost`);
    - сравнивать нужно **все** параметры соединения (host, port, pushType, device id), а не только keepalive;
    - `connectionLost`/`connectComplete` обязаны игнорировать события «зомби»-клиента прошлой попытки
      (`myAttempt != attemptSeq`) — иначе подписка/сброс уходят чужому клиенту;
    - предохранитель от цикла — **самовосстанавливающийся**: полный сброс клиента + очистка окна и чистый
      повтор через `MqttConnectGuard.LOOP_RESET_RETRY_SEC` (60 с); сообщение прежнего вида «You have multiple
      devices with ID=…» **не использовать** — оно вводило в заблуждение (второй сессии одного `client id`
      достаточно для перехвата);
    - проверка после правок канала: прогон на устройстве с принудительным обрывом сети
      (`adb shell svc data disable/enable` + `am start …MainActivity` для синхронизации конфигурации в момент
      реконнекта) — ожидается `automatic reconnect in flight` в логе, `client size=1`, **0** `reconnection loop
      detected`, **0** FATAL и **0** перехватов сессии на брокере после конца прогона (шторм не самоподдерживается).

31. **Привязка устройства к ICCID — per-device SIM-блокировка (2026-12-17, V55).** Устройство работает
    только с «своей» SIM; при «чужой» карте показывается экран блокировки (обратимо: возврат разрешённой
    карты или снятие привязки в панели). Значение приходит в `ServerConfig.allowedIccid` (CSV ICCID/префиксов),
    задаётся **per-device** в панели (маршрут **D19**, `devices.bound_iccid`). Обязательно к соблюдению:
    - решение о блокировке — только через **чистую** `util/SimBindingPolicy` (`LOCK`/`ALLOWED`/`NO_ACTION`,
      JVM-тесты); Android-часть (чтение ICCID, показ/снятие экрана) — в `helper/SimBindingManager`;
    - **безопасная деградация обязательна:** нет привязки или ICCID не читается ни на одном слоте —
      **не блокировать** (иначе ложный «кирпич» на каждом SIM-событии);
    - совпадение — «равно или начинается с» (полный ICCID либо префикс), проверяются оба слота (0/1);
    - точки вызова: `SimChangedReceiver` (SIM_STATE_CHANGED) **и** `ConfigUpdater.applySimBindingPolicy`
      (каждая синхронизация — привязка вступает в силу сразу после назначения в панели);
    - экран блокировки — существующий `LockActivity` с причиной `LOCK_REASON_SIM` (`ProUtils.LockScreen`);
      admin-сигнал закрытия `ACTION_CLOSE_LOCK` (от `MainActivity` при `config.lock=false`) **не должен**
      гасить SIM-экран — он закрывается **только** сигналом `ACTION_CLOSE_SIM_LOCK` (иначе политика
      становится фикцией); повторные `startActivity` гасит флаг `SimBindingManager.simLockShown`;
    - **полный ICCID в логи не выводить** (`04-security-mdm.md` §1.2) — только факт (заблокировано/снято);
32. **Сообщения администратора (Этап 1, 2026-12-18) — текст, который видит пользователь.**
    Команда `SHOW_MESSAGE` (push-тип `message`, payload `{commandId, messageId, from, title, text,
    severity, requireAck, expiresAt}`) доставляется **durable-очередью** (`commands` + опрос), а не
    «просто push»: сервер **не** ставит `SENT` по факту публикации в MQTT. Обязательно к соблюдению:
    - **очередь в SQLite** (`db/MessageTable`, `DatabaseHelper` v9, `messageId` — PRIMARY KEY):
      сообщение переживает перезапуск и дедуплицируется (одна рассылка приходит и по MQTT, и опросом);
    - **показ** — диалог в уже видимой активности (`ui/MessageDialogHelper` из `MainActivity` и
      `LockActivity` по локальному broadcast `Const.ACTION_SHOW_MESSAGE`) + системное уведомление
      (канал `qmdm_messages`, id 118) как страховка; **отдельную Activity не запускать** — поверх
      lock task она выглядела бы как смена приложения и могла «выбить» киоск;
    - **подтверждение показом:** `DELIVERED` сразу (`util/MessageAckSender`), `READ` — по кнопке
      «Ознакомлен» (при `requireAck`); вызов идемпотентен, при повторной доставке подтверждение
      повторяется — иначе сервер считает сообщение недоставленным и присылает его снова;
    - **текст — недоверенный ввод**: показывается как plain-text, в логи **никогда** (только
      `messageId`/длина — `MessageDisplayPolicy.describeForLog`, §1.2 `04-security-mdm.md`);
    - **срок** (`expiresAt`) проверяется на клиенте: push мог залежаться в очереди брокера
      (`persistent_client_expiration 1d`) — «сегодня до 18:00» не должно показаться назавтра;
    - проверка после правок — прогон на `RF8N90KMN9J`: сообщение приходит онлайн (MQTT), офлайн
      (опрос), после перезапуска лаунчера, в киоске, на экране блокировки; дубля показа нет,
      статус в панели меняется `PENDING → DELIVERED/COMPLETED`. Разбор — `adr-026-message-delivery.md`.
    - **оформление диалога — ОБЩЕЕ брендовое (2026-12-18, см. §2.34):** `DialogStyleHelper.createBranded`
      + `@drawable/bg_dialog` (тёмная панель **#0C1424** + рамка **#33FF4500** @20 % оранжевого, 1.5dp),
      логотип-щит **в начале заголовка** задан стилем `@style/DialogTitleText` (`drawableStart`),
      заголовок **#FFA040**, кнопки — `@style/QmdmPrimaryButton`/`QmdmSecondaryButton`.
      Длинный текст (до 2000 знаков) ограничен по высоте (50 % экрана) и прокручивается
      (`MessageDialogHelper.capBodyHeight`).
    - **ширина окна диалога задаётся ПОСЛЕ `dialog.show()`** (`MessageDialogHelper.applyDialogWidth`:
      90 % ширины экрана, потолок 380 dp; корень разметки — `match_parent`). Окно `Dialog`
      измеряется как `wrap_content`, а `setLayout()`, вызванный **до** показа, **теряется**:
      `setContentView`/`installDecor` при `show()` перезаписывают атрибуты окна. Найдено прогоном
      на `RF8N90KMN9J`: панель сжималась до **553 px (210 dp)**, заголовок обрезался, а текст
      переносился по 1–2 слова; после фикса тело сообщения 343 px → **762 px**, заголовок в одну строку.

---


33. **Экран обновления/загрузки — состояние `loading` в `activity_main.xml` (2026-12-18).** Оформление задано
    явными токенами `update_*` и **не берётся из темы** (экран всегда тёмный): фон `#060B14`, спиннер 72dp
    `#FF4500`, заголовок статуса 20sp `#FFA040` со свечением `shadowColor=#99FF6D00`, пояснение 14sp
    `#B0BEC5`, строка версии 12sp `#607D8B`, логотип-щит `#FF4500`. Логотип — **внутри центрального блока,
    вплотную над спиннером** (не «отступом от верха»: отступ снова развёл бы их на другом разрешении);
    строка версии — **выше системной навигации** (`update_version_margin_bottom = 72dp`). Данные: `message`
    (заголовок), `detail` (пояснение — имя приложения/путь файла), `versionText` (`Qurity MDM <версия>`,
    при обновлении самого лаунчера «текущая → новая»); заполнять только через `MainActivity.showUpdateStatus()`,
    пустое пояснение скрывает адаптер `textToVisible`. Спека и замеры — `plan-ui-revamp.md` §19.
    **Замер UI на устройстве — только чтением/наблюдением: боевой контур не останавливать** (пауза
    `docker pause` вместе с обрывом VPN дала недоступность API 2026-12-18). Помнить, что `uiautomator dump`
    перечисляет и `GONE`-вьюхи с их последними границами — дамп сам по себе **не** доказывает видимость экрана.

34. **Единый брендовый стиль диалогов клиента (2026-12-18) — все диалоги выглядят как «Сообщение администратора».**
    Требование владельца: на клиенте «привести всё к стилю окна Сообщения». Обязательно к соблюдению:
    - **одна точка оформления** — `helper/DialogStyleHelper`: `createBranded(context)` создаёт `Dialog`
      с темой `@style/QmdmBrandDialog`, фон окна — `@drawable/bg_dialog` (панель `@color/brand_surface`
      **#0C1424** + рамка `@color/brand_dialog_stroke` **#33FF4500** @20 %, 1.5dp).
      **Новый диалог создавать только через `DialogStyleHelper.createBranded(...)`**, а `AlertDialog` —
      как `new AlertDialog.Builder(context, R.style.QmdmBrandDialog)`; `new Dialog(context)` **без темы**
      оставит содержимое без брендовых цветов, и в светлой теме текст по умолчанию окажется тёмным
      на тёмной панели. Замена выполнена по всем 27 точкам (MainActivity, BaseActivity, AdminActivity,
      LockActivity, MdmChoiceSetupActivity, ConfigUpdater, InitialSetupActivity, MessageDialogHelper).
    - **логотип-щит в шапке диалога — из СТИЛЯ**, а не из разметки: `@style/DialogTitleText` задаёт
      `android:textColor=@color/brand_title` (#FFA040) и `android:drawableStart=@drawable/ic_brand_shield_24dp`.
      Не дублировать `ImageView` в заголовке (получится два щита) и не задавать цвет заголовка явно.
    - **кнопки диалога — только брендовые стили:** `@style/QmdmPrimaryButton` (сплошной #FF4500,
      текст #0C1424 — 5.35:1; белый дал бы 3.44:1), `@style/QmdmSecondaryButton` (контурная:
      прозрачный фон + оранжевая рамка, текст #FFA040), опасное действие — `@style/QmdmDangerButton`
      (#D92D20 + белый). В диалогах **не** использовать `@style/AdminButton.Danger` — светлый вид
      меню администратора на тёмной панели не читается.
    - **вне диалогов** (светлые экраны визарда/деталей ошибки) вторая кнопка — `@style/QmdmScreenSecondaryButton`
      (прежний «карточка + `admin_text`»): оранжевый текст на светлом фоне дал бы контраст ниже нормы.
    - **меню администратора — theme-aware, но с брендовым логотипом в шапке** (`app:logo` у `Toolbar` =
      `@drawable/ic_brand_shield_24dp`). Тёмную полосу шапки поверх светлой темы **не возвращать**
      (решение владельца 2026-12-13), переключатель темы не ломать.
    - **диалоги СЛЕДУЮТ ТЕМЕ** (решение владельца 2026-12-19): панель и тексты берут цвета из
      `values/` (светлая: белая панель #FFFFFF, заголовок #C2410C, текст #1F2937) и `values-night/`
      (тёмная: #0C1424, #FFA040, #E6EAF0). Брендовые акценты (обводка `@color/brand_orange` 1.5dp,
      кнопки) одинаковы в обеих темах. **Разметки диалогов раздуваются контекстом активности**
      (`LayoutInflater.from(this)`), поэтому фиксированно тёмная панель давала в светлой теме тёмный
      текст на тёмном фоне — «нечитаемые надписи»; теперь панель и текст согласованы по теме.
      Новый диалог создавать через `DialogStyleHelper.createBranded(context)` (или
      `AlertDialog.Builder(context, R.style.QmdmBrandDialog)`) — тогда цвета совпадут автоматически.
    - **окно «Сообщение администратора» использует ТОТ ЖЕ общий стиль, что и остальные диалоги**
      (решение владельца 2026-12-19): панель и текст следуют теме
      (`@style/QmdmBrandDialog` + `@drawable/bg_dialog`, `@color/brand_title`/`@color/brand_text`).
      Прежнее исключение «единственное всегда тёмное окно» (`@style/QmdmMessageDialog` +
      `@drawable/bg_message_dialog` + фиксированные `message_dialog_*`) **снято** — владелец просил
      привести окно сообщения к общему стилю; эти ресурсы удалены, `DialogStyleHelper.createBrandedMessage`
      убран. Диалог создаётся через `DialogStyleHelper.createBranded(context)`; `applyRoundedWindow()`
      ему не нужен (фон уже в теме). Логотип-щит в шапке остаётся (см. следующий пункт).
    - **щит-логотип оставлен ровно в трёх местах** (владелец 2026-12-18): диалог «Сообщение
      администратора» (задаёт `android:drawableStart` сам, `ic_brand_shield_24dp`), шапка меню
      администратора (`app:logo`, `ic_brand_shield_48dp`) и экран обновления (`activity_main.xml`).
      В `@style/DialogTitleText` щита НЕТ — не возвращать.
    - **обводка окна диалога = обводка контурной кнопки** (`bg_dialog`: `@color/brand_orange`, 1.5dp —
      то же, что у `@drawable/bg_brand_button_secondary`). `@color/brand_dialog_stroke` (@20 %) — только
      ripple контурной кнопки и `colorControlHighlight` темы.
    - **кнопки в одном ряду — с зазором `@dimen/dialog_button_gap` (8dp)**; если кнопок больше двух, задавать
      равные ширины (`android:layout_width="0dp"` + `layout_weight="1"`, текст 12sp) — ряд из `wrap_content`
      не помещается в панель, кнопки «слипаются» и сжимаются (`dialog_enter_device_id`, `dialog_network_error`).
    - **ряд кнопок не оставлять «по содержимому»**: `wrap_content` внутри панели шириной 350dp даёт справа от
      кнопок пустое поле с рамкой (владелец: «справа от кнопок пространство с обводкой — убрать»). Кнопки —
      `match_parent` либо равные `weight`-половины. Длинную подпись («Сбросить к значению по умолчанию»)
      выводить отдельной строкой на всю ширину: в `layout_weight="1"` она переносится и обрезается
      (эталон — `dialog_change_password`: [подпись во всю ширину] + [Отмена][Сохранить] половинами).
    - **логотип в шапке меню администратора — `@drawable/ic_brand_shield_48dp`** (`app:logo` у `Toolbar`;
      владелец просил ×2 от 24dp). Тёмную полосу шапки поверх светлой темы не возвращать.
    - проверка после правок — прогон на `RF8N90KMN9J` в **обеих темах**: заголовок и тело читаются,
      щит **внутри рамки**, «Отмена» отличима от основной кнопки, кнопки разведены, щит в шапке виден;
      `uiautomator dump` **не** доказывает видимость (в дампе присутствуют `GONE`-вьюхи), а диалоги ввода
      секретов под `FLAG_SECURE` дают `screencap` **0 байт** — это ожидаемо и подтверждает защиту.
    - **дампы диалогов ввода секретов не печатать** (§1.7 п.1): `uiautomator` отдаёт Base32-секрет TOTP и коды
      открытым текстом. В `temp/uidump.py` маскирование встроено (опасные `resource-id` + Base32/base64url
      **внутри** строки) — новые скрипты автоматизации обязаны делать так же.


---

35. **Отключение (приостанов) скрытых приложений — флаг конфигурации `suspendHiddenApps` (V59, 2026-12-20).**
    Приложения с отметкой «скрыть» (`Application.hidden`, V57) дополнительно приостанавливаются
    (`DevicePolicyManager.setPackagesSuspended`): остаются установленными (данные сохраняются), но не
    запускаются и не работают в фоне. Обязательно к соблюдению:
    - решение о наборе — только через **чистую** `util/AppSuspendPolicy` (JVM-тесты): при выключенном флаге
      набор **пуст**, при включённом — **ровно** набор скрытия (`AppHidePolicy.desiredHidden`), поэтому
      никогда-лист критичных пакетов (свой пакет, HOME, клавиатура, SystemUI, GSF, «Настройки», установщик,
      permission controller) **переиспользуется**, а не дублируется (новый «свой» список разошёлся бы с ним);
    - Android-часть — `helper/AppSuspendManager`; вызов **по одному пакету** в `try/catch`: сбой одного не
      срывает обработку остальных (вызов с массивом падает целиком на одном недопустимом пакете);
    - **не проверять установку через `getPackageInfo`** перед приостановом: скрытое приложение
      (`setApplicationHidden`, V57) в этом API уже не видно, и проверка даёт ложное «not installed»
      (дефект найден прогоном на `RF8N90KMN9J` 2026-12-20: `hidden=true`, `suspended=false`). Порядок
      «скрыть → приостановить» сохранять; истину даёт ответ платформы + чтение `isPackageSuspended`;
    - **факт применения проверяется чтением** `dpm.isPackageSuspended(...)`: платформа умеет «принять и не
      применить» без исключения — расхождение пишется `WARN` (урок «молчаливого игнора», §10/§11.8);
    - политика **обратима**: снятие флага/отметки или удаление приложения из конфигурации снимает приостанов;
      учёт фактически приостановленных — в `SharedPreferences` (`mdm_app_suspend`, несекретно);
    - точка применения — `ConfigUpdater.updatePolicies()` → `applyAppSuspendPolicy()` **сразу после** скрытия;
      новых DTO нет (поле в существующем `json/ServerConfig`, keep-правило уже действует) — R8 правок не требует;
    - проверка — прогон на `RF8N90KMN9J`: `dumpsys package <pkg>` → `suspended=true` **и** `hidden=true`;
      приложение без отметки «скрыть» остаётся `suspended=false`; в логе **0** `WARN Package suspend not applied`;
      откат (флаг `false` при сохранённых отметках) → `Application unsuspended`, `hidden=true`.
    Спецификация и матрица трассируемости — `memory-bank/plan-suspend-hidden-apps.md`.
    - **Измеренный эффект (2026-12-20, стенд `RF8N90KMN9J`, 63 пакета пресета, продуктовый путь):**
      процессов из пресета **0** (было 10–12, RSS 0.9–1.2 ГБ), `dumpsys cpuinfo` **0 %** вместо 1.7 %,
      `Used RAM` **−131 242 КБ (−128 МБ)**, `ZRAM` физически **−19 692 КБ**, `swap` **−58 368 КБ**,
      упоминаний в `dumpsys alarm` 31 → 4; **0 WARN**, crash-буфер пуст, Device Owner сохранён.
      Галочка «Скрыть» **сама приложение не останавливает** — останавливает именно этот флаг.
      **Логи панели от де-блоата не уменьшаются** (журнал контура — только свои сообщения
      `RemoteLogger`; чужие логи клиент не собирает) — уменьшается лишь `logcat` на устройстве.
      По батарее измерен **механизм**, а не мощность (внешним прибором не меряли). Замер, артефакты
      (`temp/debloat/`) и оговорки — `memory-bank/plan-samsung-debloat.md` §12.
    - **Ограничение, найденное замером (§13 плана, 2026-12-20):** `setPackagesSuspended` **не убивает
      уже запущенный** «загрузочный» процесс — `com.sec.android.sdhms` и `com.sec.android.diagmonagent`
      остались с процессами (ELAPSED с момента загрузки) при `suspended=true`, тогда как остальные
      пакеты набора остановлены. Для таких пакетов память освобождается не сразу (нужен ребут), и
      «пакет приостановлен» ≠ «процесса нет»: факт проверять процессом, а не только флагом.
    - **«Пакета нет на устройстве» — не сбой политики (дефект, найден прогоном 2026-12-23 на
      `RF8NA0A7SPB`, Android 10).** Пресет де-блоата составляется на парк, поэтому в конфигурации
      устройства оказываются пакеты, которых на конкретной модели/версии One UI нет (пример:
      `com.samsung.android.cmfa.framework`). Существование и состояние проверяются **только через
      платформу** (DO-API): `isPackageSuspended` для отсутствующего пакета бросает
      `NameNotFoundException` (AOSP: «@throws NameNotFoundException if the package could not be
      found»), факт скрытия подтверждает результат `setApplicationHidden` + чтение
      `isApplicationHidden`. Прежний `getPackageInfo` давал ложное «not installed» и для
      **установленных** пакетов, скрытых администратором (дефект 2026-12-20) — не использовать.
      О пропущенных сообщает `helper/AppSkipReporter` **один раз на изменение** (`WARN`: пресет стоит
      поправить, но увидеть это нужно один раз, а не на каждой синхронизации — раньше выходило
      4 одинаковых `WARN` каждые 15 минут, и настоящие сбои в журнале терялись). Сводка
      `App suspend policy: suspended=…, released=…[, skipped=N]` пишется **только при фактических
      изменениях**.
    - **Состояние читается ДО вызова и ПОСЛЕ него.** Только так различаются три разных случая:
      «уже применено» (учёт потерян при переустановке — восстанавливаем учёт, лишнего вызова нет),
      «платформа приняла и не применила» (`WARN`, R5) и «пакета нет» (пропуск). Обратимость
      сохраняется: пакет, которого больше нет, **вычищается** из учёта приостанова — иначе запись
      повторялась бы вечно (`AppHideManager` делает то же для скрытия).

36. **Ограничения экрана блокировки — `keyguardDisabledFeatures` (V60, 2026-12-20).** Системный экран
    блокировки (кнопка питания) не подчиняется киоску: камера, содержимое уведомлений, виджеты,
    Smart Lock и биометрия выключаются `DevicePolicyManager.setKeyguardDisabledFeatures`. Обязательно:
    - CSV имён каталога → маска — только через **чистую** `util/KeyguardFeaturePolicy` (JVM-тесты),
      зеркало серверного `KeyguardFeatureCatalog` (имена совпадают слово в слово: расхождение = «панель
      предложила, клиент не выключил»). Значения/уровни — из `javap -constants` + `api-versions.xml`;
    - **фильтр по `Build.VERSION.SDK_INT`**: запись с `minApi > SDK_INT` платформе **не отправляется**
      (иначе ложный `WARN` на каждой синхронизации — шум вместо сигнала); панель показывает «Android N+»;
    - пустой набор ⇒ маска `0` (`KEYGUARD_DISABLE_FEATURES_NONE`) — политика **обратима**;
    - применение — в `SecurityPolicyManager.applyAndReport` (единая точка G9), **идемпотентно** (при
      совпадении маски вызова и записи в лог нет), затем **чтение обратно** `getKeyguardDisabledFeatures`;
      расхождение → `WARN` (платформа умеет «принять и не сохранить»). Сохранённая маска доказывает
      только факт политики, **не** её исполнение вендором — поэтому проверка делается на устройстве
      (скриншот локскрина), а не по коду;
    - **`device_admin.xml` обязан объявлять политику**: без `<disable-keyguard-features />` в
      `<uses-policies>` платформа отказывает `setKeyguardDisabledFeatures` («Admin … did not specify
      uses-policy for: disable-keyguard-features») — **дефект найден прогоном на `RF8N90KMN9J`
      2026-12-20**. Общее правило: **новая Device Owner-политика требует соответствующего
      `uses-policy` в `res/xml/device_admin.xml`** — проверять до прогона (сообщение платформы даёт
      точное имя тега);
    - **после первого APK с новой политикой требуется ОДНА перезагрузка устройства**: список
      `uses-policy` кэшируется в записи активного админа, и без перечитки платформа продолжает
      отказывать («did not specify uses-policy»), хотя синхронизация идёт. Публичного API обновления
      этого кэша **нет**: `DevicePolicyManager.setActiveAdmin` в SDK отсутствует (`@hide`), а сам
      вызов требует `MANAGE_DEVICE_ADMINS` (signature|privileged) — обычному приложению недоступен
      (проверено по AOSP API 31 и прогоном: рефлексия падает, а **после ребута политика применяется**,
      лог `Keyguard disabled features applied: …`). Поэтому «новая политика» = релиз APK + перезагрузка
      (или пере-развёртывание) — включить это в план выкатки **до** обещания эффекта панели;
    - deprecated-флаги не использовать: `KEYGUARD_DISABLE_REMOTE_INPUT` исключён из каталога (deprecated
      с API 33); `*_FEATURES_ALL` — вайлдкард, в каталоге отсутствует;
    - проверка — прогон на `RF8N90KMN9J`: `secure_camera,secure_notifications` ⇒ в
      `dumpsys device_policy` маска `6`, иконки камеры на локскрине нет (скриншот до/после),
      очистка набора ⇒ маска `0` и иконка возвращается. Спецификация — `memory-bank/plan-keyguard-features.md`.

37. **Управление Wi-Fi — только `setWifiEnabled`, и только для Device Owner на Android 11+; на Android 10
    платформа запрещает переключение радио (найдено прогоном 2026-12-22).** На `RF8NA0A7SPB`
    (Samsung SM-A315F, **Android 10 / API 29**, Device Owner подтверждён: `dumpsys device_policy` →
    `kz.qurity.mdm.launcher/AdminReceiver`) в системном логе — `I/WifiService: setWifiEnabled not allowed
    for uid=…`, а вызов возвращает `false` и **ничего не делает**. Это правило платформы: для приложений
    с `targetSdk ≥ 29` API «всегда падает и возвращает `false`», а исключения («Deprecation Exemptions:
    DO, PO, system apps») есть только в **новых** версиях Android (javadoc `WifiManager#setWifiEnabled`).
    Обязательно к соблюдению:
    - **факт гашения проверять ЧТЕНИЕМ** (`isWifiEnabled` с ожиданием ~3 с): без проверки в лог уходит
      **ложное** «Wi-Fi disabled» — именно оно маскировало дефект при первом разборе;
    - **запасной путь для Android 10** — не «ещё одна попытка» выключить радио, а перевод устройства на
      мобильный канал: Device Owner ставит `DevicePolicyManager.setGlobalSetting(admin,
      Settings.Global.WIFI_DEVICE_OWNER_CONFIGS_LOCKDOWN, "1")` (без этого конфигурации Wi-Fi вправе
      менять только система, и `disableNetwork` даёт молчаливый `false`) и отключает настроенные сети
      (`WifiManager.disableNetwork`); проверено на устройстве: `disableNetwork(id)=true`,
      `activeNet=cellular`;
    - **резерв — только при включённых мобильных данных** (`Utils.isMobileDataEnabled`): иначе устройство
      осталось бы без связи; уже отключённые сети пропускать (идемпотентность);
    - **радио на Android 10 остаётся включённым** — ограничение платформы; оно обязано быть видно в логе
      (`Wi-Fi radio not disabled (…), switching networks instead`), а не замалчиваться;
    - **тот же резерв применяется и к `config.wifi`** (клиент, 2026-12-22): `StatusControlService`
      вызывает общий `helper/WifiControlHelper` (`disableWifi`), поэтому на Android 10 конфигурация
      тоже переводит устройство на мобильный канал гашением сетей (раньше путь `config.wifi` был
      «наивным» — без проверки результата и без резерва, и дефект не был виден в серверных логах);
    - **граница — ровно `targetSdk` (замерено 2026-12-22 на `RF8NA0A7SPB`, Android 10; тестовый APK без
      Gradle, вне продукта):** при `targetSdk=28` вызов **принимается** (`accepted=true`, `wifi_on` → `0`),
      при `targetSdk=30` — **отвергается** (`accepted=false`, Wi-Fi остаётся включённым). Device Owner для
      legacy-пути не требуется — значит единственный способ гасить радио на Android 10 это `targetSdk ≤ 28`
      (в основном приложении — **неприемлемо**: откат AppSec-харденинга ADR-009 и требования Google Play к
      `targetSdk 36`; допустимо только отдельным микропомощником с signature-разрешением);
    - **`UserManager.DISALLOW_CONFIG_WIFI` (`no_config_wifi`) — Wi-Fi НЕ выключает** (документация SDK:
      «user is disallowed from changing Wi-Fi access points via Settings» — запрет менять точки доступа,
      радио не трогает). На Android 13+ есть `DISALLOW_CHANGE_WIFI_STATE` (`no_change_wifi_state`:
      «disallows … enabling/disabling Wi-Fi», только DO/PO, действует и на airplane mode) — это **замок**,
      не гашение; наш DO при этом сохраняет право пользоваться `setWifiEnabled`. Оба значения уже есть в
      каталоге панели (`RestrictionCatalog`);
    - **`Settings.Global.WIFI_ON = "0"` радио НЕ гасит** (проверено: значение меняется, а
      `dumpsys wifi` → «Wi-Fi is enabled») — этот путь не использовать;
    - полное отключение радио на Android 10 возможно только приложением с `targetSdk ≤ 28` (отдельный
      helper-APK) — микропомощник со `signature`-разрешением, вызываемый лаунчером; спецификация и
      решение — `memory-bank/plan-wifi-off-helper-apk.md`, `memory-bank/adr-027-wifi-off-helper-apk.md`.
      **Реализовано и проверено на `RF8NA0A7SPB` (2026-12-23).** Четыре правила, найденные прогоном
      (действуют для **любого** межпроцессного контракта в клиенте):
      1. **Разрешение должен объявить и вызывающий.** Уровня `signature` недостаточно: без
         `<uses-permission …>` у себя платформа отвечает `Permission Denial` — совпавшая подпись не
         спасает;
      2. **Не стартовать чужой `Service` из фона.** Android 8+ запрещает это
         (`Background start not allowed`), поэтому команда передаётся **явным `sendBroadcast`** приёмнику;
         у помощника нет активностей → добавлять `FLAG_INCLUDE_STOPPED_PACKAGES`;
      3. **В `extra` — только framework-типы и примитивы.** Свой класс (в том числе подкласс
         framework-класса, как `ResultReceiver`) в чужом процессе не распакуется: после R8 получатель
         знает класс под другим именем → `BadParcelableException` и падение помощника. Ответ либо убирать
         (успех подтверждать **чтением** состояния), либо делать примитивным (обратный broadcast со `String`).
      4. **Факт проверять чтением состояния и ждать асинхронный результат:** холодный старт помощника на
         стенде занял ≈4,5 с — окно подтверждения ≥6 с, иначе в журнал уйдёт ложный `WARN` на работающем
         устройстве.
    Реализация резерва — общий `helper/WifiControlHelper` (`disableWifi` → резерв `disableWifiNetworks`),
    вызывается из `helper/ApnBootstrapManager` (QR) **и** `service/StatusControlService` (`config.wifi`);
    разбор и доказательства — `memory-bank/plan-qr-apn.md` §10.

38. **«Ранние» неинтерактивные политики применяются в `ConfigUpdater.updatePolicies()`, а не только из UI.**
    Тайм-аут экрана, «держать экран включённым», политика системных обновлений, Bluetooth,
    яркость, часовой пояс, громкость, запрет скриншотов — это `Utils.applyEarlyNonInteractivePolicies`.
    Фоновая синхронизация идёт с `uiNotifier=null` (`ConfigUpdater.forceConfigUpdate` из
    `PushNotificationWorker`/`ServiceHelper`), поэтому `onConfigLoaded()` в `MainActivity` **не**
    вызывается; применение политики только из UI означало бы «не применяется до открытия приложения»
    (дефект 2026-12-22: передача данных в роуминге не включалась с конфигурации —
    `ConfigUpdater.updatePolicies()` не вызывал `applyEarlyNonInteractivePolicies`). Новая политика,
    влияющая на состояние устройства, обязана вызываться из `updatePolicies()`; UI-путь — дополнительный.
    Факт применения, который платформа умеет «принять и не сохранить», проверять **чтением обратно**
    и фиксировать в логе (`Utils.applyDataRoaming` → `data_roaming set to N`); запись пропускать, если
    состояние уже нужное (иначе лог «шумит» на каждой синхронизации).
    **Исключение — передача данных в роуминге (V61; дефект `RF8N90KMN9J`, 2026-12-23):** применяется
    **только** из `ConfigUpdater.updatePolicies()` (там вызывается `Utils.applyDataRoaming`) и **НЕ**
    вызывается из `Utils.applyEarlyNonInteractivePolicies`. Причина: последний дёргается и на событиях
    жизненного цикла (`MainActivity.onConfigLoaded`/`applyEarlyPolicies`, `InitialSetupActivity`) — из
    **кэшированной** конфигурации; в офлайне устаревший `allowDataRoaming=false` гасил роуминг —
    единственный канал данных (SIM, где интернет доступен только в роуминге) — и устройство не могло
    получить свежую конфигурацию («замкнутый круг»). Для новых «режущих связь» политик — тот же приём:
    только из свежеполученной конфигурации, не из кэша на lifecycle-событиях.

39. **`setOrganizationName` (V62): запись разрешена Device Owner, а **чтение** `getOrganizationName`
    на Android 10 запрещено вне managed profile — «проверка фактом чтения» здесь не безусловна.**
    Прогон на `RF8NA0A7SPB` (Android 10, DO): `getOrganizationName(admin)` бросает
    `SecurityException: You can not get organization name outside a managed profile`, тогда как
    `setOrganizationName` для DO проходит. Дефект 2026-12-23: код читал значение **до** записи
    (для идемпотентности) и падал на чтении — имя не применялось. Обязательно к соблюдению:
    - **чтение — best-effort**: отдельный `try/catch`; недоступность чтения — не отказ политики
      (иначе запись не выполняется вовсе);
    - запись `setOrganizationName(admin, value)` — когда значение отличается от известного; пусто ⇒
      `null` (снять; политика обратима);
    - при недоступном чтении идемпотентность — через **локальный несекретный** учёт применённого
      значения (`SharedPreferences` `mdm_org_name`, ключ `applied`; пустая строка = «снято»);
      проверка «принято и не сохранено» — там, где чтение доступно (API 30+);
    - факт применения — в `RemoteLogger` **без значения** («set/cleared», §1.2 `04-security-mdm.md`);
      `SecurityException` от записи ловить отдельно, сообщение платформы (без значения) — в `WARN`;
    - проверка на устройстве: `dumpsys device_policy` → `organizationName=<имя>`.
    Реализация — `Utils.applyOrganizationName`; разбор — `memory-bank/plan-organization-name.md` §11.

40. **Удаление приложений вне списка конфигурации — `uninstallUnlistedApps` (V65, 2026-12-29).**
    Флаг конфигурации (по умолчанию **выключен**) включает удаление приложений, которых нет в
    `applications`: (1) при **назначении другой конфигурации** команды `UNINSTALL_APP` приложениям
    прежней ставит **сервер** (`DeviceService.assignConfiguration`); (2) при **синхронизации**
    клиент сам удаляет сторонние (не-системные) приложения, установленные вручную.
    Обязательно к соблюдению:
    - решение о наборе к удалению — только через **чистую** `util/UninstallPolicy.undesiredInstalled`
      (JVM-тесты, паттерн `AppLaunchPolicy`/`AppHidePolicy`); Android-часть — `helper/AppUninstallManager`,
      вызов из `ConfigUpdater.updatePolicies()` → `applyUninstallUnlistedPolicy()`;
    - **безопасная деградация обязательна:** флаг выключен **или** список приложений конфигурации пуст
      ⇒ **не удалять ничего** (иначе «кирпич»); удаление — **только под Device Owner**;
    - **системные** приложения (`FLAG_SYSTEM`/`FLAG_UPDATED_SYSTEM_APP`) не удаляются никогда; критические
      пакеты — свой, HOME-лаунчеры, клавиатура, SystemUI, GSF, «Настройки», установщик, permission
      controller — тоже (`AppLaunchPolicy.isAlwaysAllowed` переиспользуется);
    - каждый пакет — в своём `try/catch` (сбой одного не срывает остальные); в лог — только
      факт/пакет (`04-security-mdm.md` §1.2);
    - политика **не хранит состояние** и не «залипает»: набор вычисляется заново из фактически
      установленного на каждой синхронизации;
    - **отличие от `blockUnlistedApps` (V40):** тот блокирует запуск (возврат на лаунчер), этот удаляет.
    Реализация — `util/UninstallPolicy`, `helper/AppUninstallManager`; спецификация —
    `memory-bank/plan-uninstall-unlisted-apps.md`.

41. **Сверка состава приложений конфигурации при периодическом воркере — `AppInstallDriftPolicy`
    (`PushNotificationWorker`), 2026-12-29.** Дефект (устройство `RF8NA0A7SPB`, Android 10):
    администратор **удалил приложение на телефоне** и ждал, что конфигурация его вернёт — не
    возвращалось часами. Причина: удаление происходит **на устройстве**, сервер о нём не знает;
    конфигурацию клиент перечитывает только по push `configUpdated` (приходит лишь при
    **сохранении** конфигурации в панели) либо по **6-часовому** таймеру
    (`PushNotificationWorker.CONFIG_UPDATE_INTERVAL`). Периодический `ScheduledAppUpdateWorker`
    в этом не помогает: при отсутствии окна `appUpdateFrom/To` он выходит сразу.
    Обязательно к соблюдению:
    - решение «приложение из конфигурации отсутствует на устройстве» — только через **чистую**
      `util/AppInstallDriftPolicy.missingConfigApp(...)` (JVM-тесты, паттерн `UninstallPolicy`),
      а не «свою» проверку в воркере; проверка «установлен ли пакет» передаётся как
      `PackageChecker` (Android-часть отделена);
    - проверяется **только** приложение типа `app` с непустым `url` и **не** помеченное `remove`
      (иначе системное/неустанавливаемое/удаляемое приложение дало бы ложное расхождение —
      тот же критерий установки, что в `InstallUtils.generateApplicationsForInstallList`);
    - при расхождении воркер форсит `ConfigUpdater.forceConfigUpdate(context)` (не чаще одного
      раза на цикл воркера — 15 минут); установку разрешает сам `ConfigUpdater`
      (`isGoodTimeForAppUpdate`), поэтому окно расписания соблюдается;
    - сбой сверки **не должен** ронять периодический воркер (`try/catch` + `WARN`);
    - проверка — прогон на `RF8NA0A7SPB`: удалить приложение из конфигурации на устройстве
      (`pm uninstall`) → в течение ≤ 15 минут в логе `Configured application missing on device,
      forcing configuration update` и приложение возвращается (`checkAndUpdateApplications():
      marking app … to install`).

---

## 3. Что НЕ делать

- ❌ Не хранить секреты в SharedPreferences / исходниках / BuildConfig.
- ❌ Не писать **фоновую** работу на `AsyncTask` / `Thread` / `IntentService` /
  `AlarmManager` (см. §1.1.1). Интерактивная сессия по явной команде администратора —
  исключение с обязательными признаками (§1.1.3).
- ❌ Не переводить на WorkManager существующие долгоживущие сервисы «ради правила» (§1.1.2).
- ❌ Не удалять записи из очереди до подтверждённого успеха отправки.
- ❌ Не выполнять `factory_reset` / `wipe_data` / `reboot` без подтверждения пользователя.
- ❌ Не логировать содержимое полей, вводимых удалённо (`ACTION_SET_TEXT`), и вообще
  текст, набранный в парольных/чувствительных полях.
- ❌ Не использовать `INJECT_EVENTS` для инъекции жестов (`signature|privileged` —
  не выдаётся); только `dispatchGesture` (§2.14).
- ❌ Не читать и не логировать содержимое `local.properties`, `*.jks`, `*.keystore`
  (см. `04-security-mdm.md`).
- ❌ Не менять `applicationId`, `sharedUserId`, `namespace` без согласования — это ломает
  совместимость с уже развёрнутыми устройствами и provisioning.
- ❌ Не отключать проверку целостности файлов (checksum) и подписи APK.
- ❌ Не добавлять `TRUST_ANY_CERTIFICATE = true` в production-конфигурацию.

---

## 4. Чек-лист перед завершением задачи (Android)

- [ ] Сборка проходит: `.\gradlew.bat :app:compileMasterReleaseJavaWithJavac`
- [ ] Unit-тесты проходят: `.\gradlew.bat :app:testMasterReleaseUnitTest`
- [ ] Новая **фоновая** работа реализована через WorkManager (или `BackgroundRunner` — см. §1.1).
      Новый `Service` допустим **только** как интерактивная сессия по явной команде
      администратора со всеми признаками §1.1.3 (уведомление, TTL, отчёт, стоп пользователем, страховка от зависшей сессии).
- [ ] Новые данные, требующие надёжности, хранятся в SQLite-очереди.
- [ ] Схема БД: `DATABASE_VERSION` поднят, `onCreate` + `onUpgrade` обновлены.
- [ ] Секреты не добавлены в код/SharedPreferences.
- [ ] Сетевые вызовы используют `ServerService` + fallback на secondary.
- [ ] Логи пишутся через `RemoteLogger`.
- [ ] Опасные операции требуют подтверждения пользователя.
- [ ] Системные настройки меняются **объединением**, а не перезаписью
      (`AccessibilityServiceHelper.addComponent` — эталон; см. §2.13).
- [ ] Минификация release не сломана: `.\gradlew.bat :app:assembleMasterRelease` проходит,
      все компоненты манифеста присутствуют в `mapping.txt`, новые DTO попали под keep-правило,
      в `configuration.txt` нет активного `-dontoptimize` (§1.4).
- [ ] Тесты и lint проходят: `.\gradlew.bat :app:testMasterReleaseUnitTest`,
      `.\gradlew.bat :app:lintMasterRelease` (при включённых оптимизациях lint обязателен).
- [ ] При правке `proguard-rules.pro` — сверка с §1.4.1 (требования) и §1.4.5 (находки);
      полный прогон на пилотном устройстве — только для шага **включения** минификации.
- [ ] При правке экспортированного `PluginApiService`/AIDL — проверка владельца пакета
      сохранена (`PluginApiAccessPolicy`, §1.4.5 «ж»), тесты политики проходят.
- [ ] Для G10 (удалённое управление): `canPerformGestures="true"` присутствует и **применён**
      (`dumpsys accessibility` → `canPerformGestures=true`); доставка жеста проверяется
      **callback'ом**, а не кодом возврата (§2.14); конвейер кадров **пейсится** (3 fps, §2.15);
      `packageNames` ради ввода текста **не расширялся** (техдолг №35 закрыт);
      сессия поднимает **уведомление-индикатор** с действием «остановить» (иначе это скрытое
      наблюдение), право на ввод приходит **от сервера** (`injectionAllowed`) и проверяется
      на клиенте второй раз (`RemoteControlPolicy.shouldPerformInput`), а текст ввода
      **никогда** не логируется. Реализация — `launcher/remote/**` + `RemoteControlService`
      (`NOTIFICATION_ID = 114`); логика покрыта тестами (политика 15, протокол 12, сессия 13).
- [ ] Лицензии не нарушены (§1.6): в новом файле — шапка Qurity (Apache-2.0);
      в чужом файле с чужой лицензией (Paho EPL) — Apache-шапка **не**
      поставлена, оригинальный copyright сохранён, при наличии правок — строка
      `Modified by Qurity MDM … (see NOTICE)`; атрибуция в `NOTICE` обновлена.
      **Упаковка уведомлений Apache/Headwind в APK не требуется** (решение владельца, ADR-012):
      отсутствие их в сборке дефектом ревью **не считать**; шапки и `NOTICE` в исходниках — сохранять.
      **Обратная полярность для Paho (ADR-013, §1.6.6):** файлы `assets/licenses/EDL-1.0.txt`,
      `assets/licenses/paho-about.html`, `assets/licenses/THIRD-PARTY-MQTT.txt` **обязаны**
      присутствовать в APK — их отсутствие **является** дефектом ревью.
 Реализация — `launcher/remote/**` + `RemoteControlService`
      (`NOTIFICATION_ID = 114`); логика покрыта тестами (политика 15, протокол 12, сессия 13).
- [ ] Лицензии не нарушены (§1.6): в новом файле — шапка Qurity (Apache-2.0);
      в чужом файле с чужой лицензией (Paho EPL) — Apache-шапка **не**
      поставлена, оригинальный copyright сохранён, при наличии правок — строка
      `Modified by Qurity MDM … (see NOTICE)`; атрибуция в `NOTICE` обновлена.
      **Упаковка уведомлений Apache/Headwind в APK не требуется** (решение владельца, ADR-012):
      отсутствие их в сборке дефектом ревью **не считать**; шапки и `NOTICE` в исходниках — сохранять.
      **Обратная полярность для Paho (ADR-013, §1.6.6):** файлы `assets/licenses/EDL-1.0.txt`,
      `assets/licenses/paho-about.html`, `assets/licenses/THIRD-PARTY-MQTT.txt` **обязаны**
      присутствовать в APK — их отсутствие **является** дефектом ревью.
