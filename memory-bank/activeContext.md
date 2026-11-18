# Active Context — Текущий фокус работ

> Живой документ. **Обновляется при каждой смене задачи.**
> Отвечает на вопросы: что делаем прямо сейчас, какие решения приняты, что дальше.

**Последнее обновление:** 2026-11-18 (§0.0.68 — **гигиена лицензий**: разобрана принадлежность всех 192 файлов `app/src`+`lib/src`, шапки приведены в порядок — **A 35** (наши без шапки), **A2 4** (нет строки copyright), **B 81** (`Modified by Qurity MDM`, copyright Headwind сохранён), **C 5** (EPL-форк Paho, IBM сохранён), **X 1** (`ANRError.java` — добавлено **MIT**-уведомление, а не Qurity), **XML 3**; создан `FORK-NOTES.md` (паспорт vendored-форка Paho: Direct-Boot-патчи, состав по лицензиям, правила обновления) и расширен `NOTICE` (EPL-1.0/EDL-1.0 Paho, MIT ANRWatchDog); правило — `.clinerules/01-android-client.md` **§1.6**; техдолг **№34** (Paho 1.2.0 ↔ 1.2.5, триггер — TLS). Ответ на вопрос владельца: «Qurity MDM» **не** ставится везде — только на наш код. Ранее: §0.0.67 — **техдолги №32 и №33 закрыты** (решение владельца): №32 — обновление APK на тестовое устройство через **`adb install -r`**; №33 — **`queryConfig()` закрыт** (доступен только своему процессу, внешним — `queryPrivilegedConfig(apiKey)`), при этом **доказано фактами**, что им никто не пользуется (в dex всех трёх приложений на устройстве нет ссылок на AIDL/`lib`); `lib` стал null-safe; тесты **32/32**, пилот — 0 FATAL. Ранее: §0.0.66 — парка устройств НЕТ; §0.0.65 — техдолги №30/№31 закрыты: (1) **№31** — release переведён на `proguard-android-optimize.txt`, оптимизации R8 включены: APK **4.79 → 4.44 MB**, dex **4426 → 3262 KB (−26 %)**, активного `-dontoptimize` нет, пилот на `RF8N90KMN9J` — **0 FATAL**, reflection-пути работают; (2) **№30** — в `PluginApiService` добавлена проверка владельца пакета (`util/PluginApiAccessPolicy` + `Binder.getCallingUid()`/`getPackagesForUid`), закрыта реальная уязвимость «запись настроек за другое приложение»; `protectionLevel="signature"`/permission **не применены** — на парке подписи плагинов разные (`6792d5a8…`/`ec33ae88…` против лаунчера `c8a2e9bc…`), это отсекло бы парк; тесты **30/30**. Ранее: §0.0.64 — **R8 включён и проверен на пилоте**: APK **8.65 → 4.79 MB**, пилот нашёл **два реальных дефекта** — **Paho MQTT** (рефлексия ⇒ `ExceptionInInitializerError`) и **Retrofit** (R8 full mode вырезал `Call<T>` ⇒ `Unable to create call adapter`), оба исправлены. Ранее: §0.0.63 — 9 агент-скиллов, правила `00–04`, мёртвый конфиг R8; **Kotlin — осознанно не переводим**. Ранее: §0.0.62 — гигиена репозитория + UI-модернизация (`<dialog>`, IME-safe Enter, скроллбар).
---


## 0.0.68. Гигиена лицензий: шапки, NOTICE, паспорт форка Paho (2026-11-18)

**Что сделано.** Разобрана лицензионная принадлежность всех 192 файлов `app/src`+`lib/src`
и приведены в порядок шапки/NOTICE. Работа выполнена **без изменения поведения** — правки
только в комментариях (в байткод не попадают).

**Ключевое доказательство (не по git, а по содержимому).** `git log` для этого бесполезен:
клиент импортирован **одним снапшотом** (`b83eeb0`, 846 файлов), истории правок нет.
Однако проверка показала: файлов с **оригинальным** upstream-брендингом (`h-mdm.com` /
`Headwind MDM`) в `app/src`+`lib/src` — **0**, с нашим (`qurity.kz` / `Qurity MDM`) — **88**.
Значит шапка переписана **в каждом** Apache-файле, т.е. по Apache-2.0 §4(b) пометка
«Modified» нужна по факту, а не «на всякий случай».

**Точная классификация (192 файла) и что сделано:**

| Кат. | Что это | Файлов | Действие |
|---|---|---|---|
| **A** | наши файлы **без шапки вообще** | **35** | полная шапка Qurity + Apache-2.0 + `Copyright (C) 2026 Qurity MDM` |
| **A2** | Apache + брендинг Qurity, **но без строки copyright** | **4** | добавлена строка `Copyright (C) 2026 Qurity MDM` |
| **B** | Apache + Qurity + `Copyright Headwind Solutions LLC` | **81** | добавлена строка `Modified by Qurity MDM … (see NOTICE)`; **copyright Headwind сохранён** |
| **C** | EPL/IBM форк Paho, **реально правленные нами** | **5** | добавлена строка `Modified by Qurity MDM` (IBM/EPL сохранены) |
| **X** | `ANRError.java` (чужой код) | **1** | добавлено **MIT-уведомление** (Salomon BRYS); Apache-шапку Qurity **ставить нельзя** |
| XML | `separator_line.xml`, `activity_lock.xml`, `data_extraction_rules.xml` | **3** | шапка Qurity (комментарий **после** `<?xml?>`) |
| — | чужие/EPL-pristine/уже с MIT | 9 | не тронуты |

Итого правок: **131 файл в 4 коммитах** — 126 Java/AIDL (40 наших + 81 Headwind + 5 Paho)
+ 3 XML + `NOTICE` + новый `FORK-NOTES.md`.

**Отдельная находка (не придирка):** `ANRError.java` из MIT-библиотеки ANRWatchDog
**терял уведомление об авторстве**, хотя в соседнем `ANRWatchDog.java` оно есть. Добавлено
MIT-уведомление — иначе распространение не соответствовало условию MIT
(«this permission notice shall be included in all copies»).

**Ответ на вопрос владельца «можно ли везде поставить „Qurity MDM“?» — НЕТ, не везде.**
Правило: шапка Qurity — **только на наш код**. Чужие лицензии не перекрываются:
Paho-файлы остаются под **EPL-1.0/EDL-1.0** (IBM), ANRWatchDog — под **MIT**.
Правило зафиксировано в `.clinerules/01-android-client.md` **§1.6** (таблица «чей код —
что можно / что нельзя») + пункт в чек-лист §4.

**Созданные артефакты:**

| Файл | Назначение |
|---|---|
| `qurity-mdm-android/NOTICE` | атрибуция: форк Headwind, EPL-1.0/EDL-1.0 (Paho, IBM), MIT (ANRWatchDog). Явно сказано, что Paho **не** под Apache-2.0 |
| `app/src/main/java/org/eclipse/paho/android/service/FORK-NOTES.md` | «паспорт» vendored-форка: происхождение, Direct-Boot-патчи, **состав по лицензиям** (5 изменённых EPL / 8 pristine EPL / 2 Apache-Headwind / 1 наш), правила обновления версии, техдолг №34 |
| `.clinerules/01-android-client.md` §1.6 | правило лицензий + требование помечать правки чужого файла в том же изменении |
| `memory-bank/progress.md` | техдолг **№34** (Paho 1.2.0 ↔ 1.2.5, триггер — TLS) |

**Уточнение против прежней записи (исправление ошибки):** ранее предполагалось, что
комментарий в `lint-baseline.xml`/`build.gradle` завышает число зафиксированных проблем
(«17 вместо 7»). **Проверено и опровергнуто:** в baseline **406 issue = 375 warnings +
31 error**, из них `MissingTranslation` — **24**, `Range` — **7** (все в
`DatabaseMessageStore.java`). Комментарий **верен**, правка не требовалась.

**Валидация (после всех правок):** сборка `:app:assembleMasterRelease` → **EXIT=0**, APK
**4.44 MB** (не изменился — комментарии в байткод не попадают); тесты
`:app:testMasterReleaseUnitTest` → **32/32, failures=0, errors=0**; `:app:lintMasterRelease`
→ **EXIT=0** (baseline не сдвинулся). Штамповка выполнялась скриптом
(`temp/lic/stamp-headers.ps1`, каталог в `.gitignore`) с **dry-run-сверкой** категорий до
записи; кодировки проверены — **UTF-8 без BOM + CRLF** сохранены во всех правленых файлах
(это важно: PowerShell 5.1 портит кодировку при прямой записи).

**Коммиты (раздельно — юридическая ценность отделена от массовых пометок):**

| # | Коммит | Состав |
|---|---|---|
| 1 | `5bffdb5` | `NOTICE` + новый `FORK-NOTES.md` |
| 2 | `5e6e2f6` | наши файлы: 40 Java/AIDL + 3 XML (в т.ч. `ANRError.java` — MIT) |
| 3 | `70e730c` | 81 Headwind-файл — строка `Modified by Qurity MDM` |
| 4 | `2d8ac83` | 5 EPL-файлов Paho + §1.6 правил + техдолг №34 + Memory Bank |

---

## 0.0.67. Техдолги №32 и №33 закрыты: `adb install -r` + `queryConfig()` закрыт (2026-11-18)

**Решения владельца:** «№32 adb install -r; №33 закрывать `queryConfig()`».
Вопрос перед закрытием: используется ли метод сейчас — проверено, **не используется**.

### 1. Как проверялось, что `queryConfig()` не нужен (главное здесь)

Не по документации, а по факту — **в dex приложений, установленных на устройстве**:

| Проверка | Результат |
|---|---|
| APK скачаны с устройства (`kz.qurity.shumomer` 0.26 MB, `kz.qurity.qinfonit` 2.51 MB, `kz.qrity.m3` 206 MB) и dex просмотрены на строки | **нет** вхождений `kz/qurity/mdm/IMdmApi`, `MDMService`, `QurityMDM`, `queryConfig`, `queryPrivilegedConfig`, `queryAppPreference`, `setAppPreference`, `SERVER_HOST`, `MDMException`, `qurity.mdm.action.Connect` |
| наш `app` | `IMdmApi` встречается **только** как серверная сторона (`PluginApiService`); потребителей нет |
| SDK (`lib`) | `queryConfig()` (без ключа) — только fallback при `apiKey == null`; основной путь `queryConfig(apiKey)` → `queryPrivilegedConfig(apiKey)` |

**Вывод:** живых потребителей нет → закрытие ничего не ломает. Это тот случай, когда
«а вдруг кто-то использует» заменяется фактом.

### 2. №33 — что сделано

1. `PluginApiAccessPolicy.canCallQueryConfig(callingUid, ownUid)` — чтение без ключа
   только своему процессу. Другой проверки быть не может: у метода **нет** ни `packageId`,
   ни ключа, то есть нет параметра для аутентификации вызывающего.
2. `PluginApiService.queryConfig()` → `null` чужому процессу + `WARN` с подсказкой
   «используйте `queryPrivilegedConfig(apiKey)`».
3. **AIDL-метод сохранён.** Удаление изменило бы `TRANSACTION_queryConfig` — то есть
   сломало бы совместимость уже собранных AAR.
4. `lib` стал **null-safe**: раньше в `QurityMDM.onMDMConnected()` стоял признанный
   в комментарии NPE-риск («NPE can be here!»), теперь `null` обрабатывается, и в лог
   попадает понятная причина, а не падение.
5. AIDL-контракт и Javadoc обновлены: у `queryConfig()` помечено «launcher process only».

### 3. №32 — что решено

Обновление ставится на тестовое устройство через **`adb install -r`** (проверено:
`Success`, Device Owner сохранён). Загрузка APK в панель и подъём
`versionName`/`versionCode` (5.25/14250 → 5.26/14260) нужны **только** для проверки
автообновления через панель (`InstallUtils.areVersionsEqual`) — сейчас не требуются.

### 4. Проверки

| Проверка | Результат |
|---|---|
| `:app:testMasterReleaseUnitTest` | **32/32** (политика **8 → 10**: `queryConfigAllowedForOwnProcessOnly`, `queryConfigRejectedForForeignProcess`) |
| `:app:assembleMasterRelease` | BUILD SUCCESSFUL; APK **4.44 MB** |
| `:app:lintMasterRelease` | BUILD SUCCESSFUL |
| `:lib:assembleRelease` | BUILD SUCCESSFUL |
| Пилот `RF8N90KMN9J` | **0** FATAL/init/link-ошибок; **0** `call adapter`; **0** отказов политики (плагины AIDL не зовут); MQTT `connect success!`; `Configuration updated`; `Serial number: RF8N90KMN9J`; `Logs are uploaded`; локации уходят; Device Owner сохранён; `PluginApiService` запущен |

Разбор — `.clinerules/01-android-client.md` §1.4.5 «з», `.clinerules/04-security-mdm.md` §3a.

---

## 0.0.66. Уточнение контекста стенда: парка устройств НЕТ (2026-11-18)

**Задача (владелец):** «запиши себе, что парка устройств нет. есть только тестовый телефон.
можно проводить обновления и изменения клиентской и серверной части».

**Статус: зафиксировано как канонический факт** — `techContext.md` **§3.0**
(«Стенды: парка устройств НЕТ — есть одно тестовое устройство»).

### 1. Что именно установлено

| Что | Факт |
|---|---|
| Парк | **отсутствует** (боевых киосков нет) |
| В работе | **одно тестовое**: `RF8N90KMN9J` (SM-A315F, Android 12/API 31, Device Owner); ранее — `test3` |
| Разрешено | **обновления и изменения клиентской И серверной части** |

### 2. Почему это не «мелкая запись», а снятие блокеров

Факт уже однажды фиксировался (§0.0.23: «Парк — **одно устройство** (`test3`)»), но затем
«парк» вернулся в формулировки как источник **риска совместимости** — и на этом основании
были помечены как «заблокированные» решения, которые **выполнимы**:

| Что было заблокировано | Формулировка-блокер | Как на самом деле |
|---|---|---|
| **№33** — сузить `queryConfig()` | «подписи плагинов разные ⇒ `protectionLevel="signature"` отсечёт парк» | парка нет ⇒ нужно переподписать **3 плагина** на одном устройстве; **выполнимо** |
| **№32** — «раскатка на парк» | «нужно раскатать на парк, решение владельца» | раскатки не существует: прогон на тестовом устройстве **и есть** полная проверка |
| **№30** — `signature`-permission | «отсечёт парк без переподписания» | речь о трёх плагинах на **одном** устройстве, а не о парке |

### 3. Что сделано в документации

| Файл | Правка |
|---|---|
| `techContext.md` | **новый §3.0** — канонический факт + практические следствия (5 пунктов) |
| `01-android-client.md` | §1.4 шапка (убрано «до парка», добавлен факт), §1.4.1 п.2/п.3, §1.4.2 п.6, §1.4.3, §1.4.5 «ж» (исправлена неточность про «парк»), §2.13 |
| `04-security-mdm.md` | §3a (№30/№33 + врезка «парка нет») |
| `progress.md` | шапка; **№32** переформулирован (не блокер, а необязательная проверка автообновления), **№33** — разблокирован; roadmap-пункты про парк |
| `activeContext.md` | §0.0.65 «Дальше» + этот раздел |

> **Правила безопасности `04-security-mdm.md` остаются в силе** — они про природу MDM
> (привилегии Device Owner, необратимые команды), а не про текущий масштаб. Меняется одно:
> аргумент «не сломать развёрнутые устройства» **больше не применяется** как блокер.
> **Пилот на устройстве обязателен по-прежнему** (два дефекта R8 виделись только на нём).

### 4. Дальше

1. **Владельцу:** №32 и №33 закрыты (2026-11-18) — APK ставится через `adb install -r`,
   `queryConfig()` закрыт. Отдельных решений не требуется.
2. Проверки на устройстве — как обычно: `assembleMasterRelease` → `install -r` → логи.

---

## 0.0.65. Техдолги №30 и №31 закрыты: оптимизации R8 + проверка владельца пакета в AIDL (2026-11-18)

**Задача:** закрыть оба техдолга, найденных при включении R8 (§0.0.64): **№31** — оптимизации
не включены (`proguard-android.txt` несёт `-dontoptimize`), **№30** — `PluginApiService`
экспортирован без `android:permission`. **Статус: оба закрыты, пилот пройден.**

### 1. Техдолг №31 — включены оптимизации R8

Отдельный шаг (как и требуется правилами: не «мимоходом» с другими правками), т.к. в проекте
есть reflection-зависимый код, а агрессивная оптимизация ломает именно такие ветки.

| Проверка | shrink+obfuscate | **+ optimize** |
|---|---|---|
| APK | 4.79 MB | **4.44 MB** |
| dex | 4426 KB | **3262 KB (−26 %)** |
| Активный `-dontoptimize` | есть | **нет** (только `-dontnote`/`-dontwarn`) |
| Компоненты манифеста | 21/21 | **21/21** |
| Unit-тесты | 22/22 | **30/30** |
| Устройство | ✅ | ✅ **0 FATAL** |

**Изменение:** `app/build.gradle` → `buildTypes.release.proguardFiles` =
`getDefaultProguardFile('proguard-android-optimize.txt')`. Проверка эффекта — **только**
по `app/build/outputs/mapping/masterRelease/configuration.txt`: там появились
`-optimizationpasses 5` и `-allowaccessmodification`. **Важная деталь проверки:**
`-dontoptimize` встречается в файле как **комментарий** (в `proguard-rules.pro`), поэтому
искать надо регуляркой `^\s*-dontoptimize`, а не подстрокой — иначе проверка ложно «находит»
отключённую оптимизацию.

**Почему это безопасно (проверено по коду):** вся рефлексия проекта направлена на
**framework-классы**, которые R8 не переименовывает и не удаляет:

| Место | Reflection | Почему не ломается |
|---|---|---|
| `DeviceInfoProvider` | `Class.forName("android.os.SystemProperties")`, `getMethod("getSubscriberId")` | Имя — строковая константа фреймворка |
| `SystemUtils` | `AppOpsManager.class.getDeclaredMethod("setMode", …)` | Класс по `.class` (ссылка видна R8) |
| `Utils.isMobileDataEnabled` | `Class.forName(cm.getClass().getName())` | Имя берётся **в рантайме**, а не из константы |
| Paho MQTT | `Class.forName("…logging.JSR47Logger")` | Закрыт `-keep` (§0.0.64) |
| Retrofit | `getGenericReturnType()` | Закрыт `-keep` + правила full mode (§0.0.64) |

**Факт работы оптимизатора** виден в `mapping.txt`: `PluginApiAccessPolicy` (новый класс,
см. ниже) переименован в `R8$$REMOVED$$CLASS$$1077` — он **заинлайнен** в `PluginApiService`
(методы видны как `d`). До №31 это было невозможно.

**Откат:** `e0a34f8` (baseline shrink+obfuscate).

### 2. Техдолг №30 — проверка владельца пакета в `PluginApiService`

**Сначала исключены «очевидные» решения — по факту с устройства.** Подписи APK
(снято `apksigner`):

| Пакет | Назначение | SHA-256 (начало) |
|---|---|---|
| `kz.qurity.mdm.launcher` | лаунчер | `c8a2e9bc…` |
| `kz.qurity.shumomer`, `kz.qurity.qinfonit` | плагины | `6792d5a8…` |
| `kz.qrity.m3` | плагин | `ec33ae88…` |

Подписи **разные** ⇒ `protectionLevel="signature"` не пропустил бы ни один плагин.
Объявленный permission с `protectionLevel="normal"` — тоже: установленные приложения его не запрашивают и получат
`SecurityException` при `bindService`. Оба варианта требуют **переподписания и обновления
плагинов** — в этой задаче решение не принималось; **разблокировано 2026-11-18**
(§0.0.66: парка нет ⇒ переподписание выполнимо), техдолг №33.

**Найдена и закрыта реальная уязвимость.** Методы API действуют «от имени» пакета, который
приходит **аргументом** (`log`, `queryAppPreference`, `setAppPreference`, `commitAppPreferences`),
а сервис его не проверял — любое приложение на устройстве могло записать настройки за другое
(например, подменить прокси-URL через `setAppPreference("com.bank.app", "proxy", "http://…")`)
или приписать чужие записи в журнал панели.

**Решение:** `util/PluginApiAccessPolicy` — чистые функции + **8 unit-тестов** (паттерн
`FileAccessPolicy`): вызов разрешён, только если `packageId` принадлежит UID вызывающего
(`Binder.getCallingUid()` + `getPackagesForUid()`); вызов из своего процесса разрешён явно.
Применено во всех четырёх методах. Фиксация факта отказа — через `Log.w` **без** `packageId`
(недоверенный ввод).

**Почему это ничего не ломает:** публичный API библиотеки (`MDMService.Preferences.get/set/apply`,
`MDMService.Log.*`) **не принимает** `packageId` — всегда подставляет
`instance.context.getPackageName()`. Проверка для легитимных потребителей **невидима**,
обновление плагинов **не требуется**. Проверено, что внешние вызовы идут
именно через `lib`, а не через прямой `IMdmApi`.

**Остаток (техдолг №33, разблокирован §0.0.66):** `queryConfig()` по-прежнему отдаёт любому
приложению **несекретную** конфигурацию (URL сервера, device ID, флаги);
`queryPrivilegedConfig(apiKey)` — IMEI/serial по ключу. Это исходный дизайн HMDM; закрывается
переподписанием плагинов, которое стало выполнимым (парка нет).

### 3. Проверки

| Проверка | Результат |
|---|---|
| `:app:assembleMasterRelease` | BUILD SUCCESSFUL; APK **4.44 MB**, 1 dex |
| `:app:testMasterReleaseUnitTest` | **30/30** (13 + 8 + 1 + **8** новых) |
| `:app:lintMasterRelease` | BUILD SUCCESSFUL |
| `:lib:assembleRelease` | BUILD SUCCESSFUL |
| Компоненты манифеста | **21/21** (единственный «MISSING» — `activity-alias` `LauncherAlias`, не класс) |
| Пилот `RF8N90KMN9J` | **0** `FATAL`/`ExceptionInInitializerError`/`NoSuchMethodError`/`VerifyError`; **0** `call adapter`; `Serial number: RF8N90KMN9J` (reflection жив); MQTT `connect success!`; `Logs are uploaded`; `SendDeviceInfo… (HTTP 200)`; локации уходят; Device Owner сохранён (`DeviceOwner, Affiliated`) |

### 4. Дальше

1. **Выкатка APK по панели** — **необязательно**: парка нет, APK уже стоит на тестовом
   устройстве (`adb install -r`). Нужна только для проверки автообновления по панели
   (`versionName`/`versionCode` → 5.26/14260) — решение владельца (техдолг №32).
   `mapping.txt` хранить рядом с релизом — для `retrace` стектрейсов с устройства.
2. **№30 (остаток, техдолг №33)** — закрывать ли `queryConfig()` для посторонних:
   **разблокировано** (парка нет ⇒ переподписать 3 плагина выполнимо), решение владельца.
3. Возможные шаги оптимизации: `-optimizations` тоньше текущего, R8 full mode уже включён.

Разбор — `.clinerules/01-android-client.md` §1.4.5 «е» (№31) и «ж» (№30).

---

## 0.0.64. R8 включён: пилот нашёл два дефекта конфигурации — оба исправлены (2026-11-18)

**Задача:** включить минификацию release и проверить на тестовом устройстве (продолжение §0.0.63,
где R8 был отложен «до пилота»). **Статус: включено, пилот пройден.**

### 1. Что включено

| Файл | Изменение |
|---|---|
| `app/build.gradle` (release) | `minifyEnabled true` + `shrinkResources true`; `proguard-android.txt` (на тот момент — `-dontoptimize`; **переведено на `-optimize` техдолгом №31, §0.0.65**) |
| `app/proguard-rules.pro` | переписан: JSON-DTO, `LocationTable$Location`, AIDL `IMdmApi`, **Paho `logging.**`**, Glide, jackson `-dontwarn`, `SourceFile,LineNumberTable`, **правила Retrofit R8 full mode** |
| `lib/consumer-rules.pro` (**новый**) | правила публичного API AAR |
| `lib/build.gradle` | `consumerProguardFiles 'consumer-rules.pro'` |
| `.github/workflows/ci.yml` | проверка `proguard.txt` в AAR, размер APK/dex, `mapping.txt` артефактом (90 дней), unit-тесты |

### 2. Пилот нашёл два дефекта — статика их не видит

**ДЕФЕКТ №1 — Paho MQTT.** `ExceptionInInitializerError`, MQTT не поднимался:

```
Caused by: java.util.MissingResourceException: Error locating the logging class
    at s7.c.a(SourceFile:21)          ← обфусцированный LoggerFactory
```

Причина: `LoggerFactory` создаёт логгер **рефлексией** — `Class.forName("org/eclipse/paho/client/mqttv3/logging/JSR47Logger")`
(подтверждено `javap -c`), а у Paho **нет consumer-правил** ⇒ R8 счёл `JSR47Logger`/`Logger`
недостижимыми (в `mapping.txt` у обоих **нет ни одного члена**) и переименовал их. Строка в
`Class.forName` осталась прежней → класс не найден. Фикс: `-keep class org.eclipse.paho.client.mqttv3.logging.** { *; }`
(`keepnames` недостаточно). После фикса: `MQTT connection established`, `connect success!`.

**ДЕФЕКТ №2 — Retrofit теряет generic-подпись `Call<T>`.** Все HTTP-вызовы падали локально:

```
Unable to create call adapter for interface x7.b      ← retrofit2.Call
```

Причина: **R8 full mode** (включён по умолчанию в AGP 8+) вырезает generic-подписи у
классов возвращаемых типов, которые R8 не считает сохранёнными («strips generic signatures
from return types if not kept»). Замер: в dex **до** R8 — `retrofit2/Call<`, **после** — 0 вхождений
`Call<`; в `mapping.txt` у методов появился `com.android.tools.r8.residualsignature` с типом без
generic. Retrofit 2.9.0 своих full-mode правил ещё не содержит. Фикс — продублированы правила
из актуального `retrofit2.pro` (`-if interface * { @retrofit2.http.* public *** *(...); }` →
`-keep,…,class <3>`, `retrofit2.Response`, `kotlin.coroutines.Continuation`) + `-keep interface
kz.qurity.mdm.launcher.server.ServerService { *; }` **без** `allowobfuscation`.

> Оба дефекта — **не ошибки правил как файла**, а следствие того, что конфигурация R8
> никогда не исполнялась (см. §0.0.63). Поймать их можно **только прогоном на устройстве** —
> что и оправдало решение «сначала пилот на одном устройстве».

### 3. Результаты пилота (`RF8N90KMN9J`, SM-A315F, Android 12/API 31)

| Проверка | Результат |
|---|---|
| APK | 8.65 → **4.79 MB**; 2 dex → **1** (`classes.dex` 4.32 MB) |
| Компоненты манифеста | **21/21** класса сохранили имена (`activity-alias` в mapping нет — не класс) |
| Unit-тесты | **22/22** (13 + 8 + 1) |
| Device Owner | сохранён (`dpm list-owners`: DeviceOwner, Affiliated) |
| Конфигурация | `Configuration updated`, `updateRemoteLogConfig(): result=0` |
| MQTT | `MQTT connection established`, `MqttConnection connect success!` |
| Retrofit | **0** ошибок `call adapter`; `Remote logger: unsent items: 10 → 0`, `Logs are uploaded` |
| Локации | `Network location update: lat=…, lon=…` → выгрузка на сервер |
| Артефакты/логи | уходят в очередь и на сервер (шло через Retrofit) |
| `lib` AAR | `proguard.txt` внутри, содержит keep для `IMdmApi` |
| Подпись | `apksigner`: SHA-256 идентичен установленному ⇒ обновление «поверх», Device Owner жив |

Единственное предупреждение — «Failed to reset password minimums» (Samsung DPM:
password quality ≥ 131072; `Utils.java:764` → WARN). **Предсуществующее, к R8 не относится.**

### 4. Дальше

1. ~~**Раскатка на парк**~~ ⚠️ **Устарело (уточнено §0.0.66):** парка нет — APK ставится на
   тестовое устройство по `adb install -r`; выкатка по панели нужна лишь для проверки
   автообновления (техдолг №32). `mapping.txt` хранить рядом с релизом — для `retrace`.
2. ~~**Техдолг №31**~~ ✅ **Закрыто 2026-11-18** — см. §0.0.65: включён
   `proguard-android-optimize.txt`, APK 4.79 → 4.44 MB, прогон на устройстве пройден.
3. **Техдолг №30** — `PluginApiService` `exported="true"` без `android:permission`:
   проверка владельца пакета добавлена; остаток (`queryConfig` для посторонних) —
   техдолг №33, **разблокирован** (§0.0.66). См. §0.0.65.

Разбор дефектов — `.clinerules/01-android-client.md` §1.4.5 (а–д).

---

## 0.0.63. Агент-скиллы + правила; R8 — только аудит, включение отложено (2026-11-18)

**Задача (владелец):** (1) оценить целесообразность включения R8/minification и перевода
Android-агента на Kotlin; (2) установить агент-скиллы и обновить правила `00–04`.
**Решение владельца по R8:** сначала **только скиллы + правила**, включение минификации —
**отдельным шагом после пилота на одном устройстве**. Поэтому R8-изменения в сборке
**не внесены** (пробные — откачены), зафиксирован план и разбор.
> **Обновление:** шаг включения **выполнен** 2026-11-18 — см. §0.0.64 выше.

### 1. Главная находка: конфигурация R8 была «мёртвой»

| Факт | Было | Вывод |
|---|---|---|
| `minifyEnabled` | `false` в `app.release`, `app.debug`, `lib.release` | R8 не работал нигде |
| `app/proguard-rules.pro:18` | `-keep class !kz.qurity.mdm.legacy.**{ *; }` | **Пустышка:** негатор `!` *исключает* имя из выборки; при единственном элементе не матчится НИ ОДИН класс. В задуманном виде «keep всего, кроме legacy» — запрет обфускации почти всего приложения |
| `app/proguard-rules.pro:19` | `-keep class kz.qurity.mdm.legacy.sdk.UpdateError` | **Мёртвое:** пакета `kz.qurity.mdm.legacy.**` в проекте нет (есть `launcher/util/LegacyUtils.java` — другой пакет) |
| Файл правил | `proguard-android.txt` | Содержит `-dontoptimize` → даже при `minify=true` оптимизаций не было бы |
| `SourceFile,LineNumberTable` | отсутствовали | Стектрейсы с киосков были бы нерасшифровываемыми |

Конфигурация **создавала иллюзию настроенной** минификации и никогда не исполнялась.




### 2. Что сделано по R8: аудит + план (в сборку НЕ внесено)

**Никаких изменений в сборке нет** — `app/build.gradle`, `app/proguard-rules.pro`,
`lib/build.gradle`, `.github/workflows/ci.yml` оставлены как были (`git checkout`).
Это осознанное решение: включение делается отдельным шагом после пилота.

**Что подготовлено (для шага включения):**
1. правила, которые нужно добавить в `proguard-rules.pro` (после удаления мёртвых строк 18–19):
   * `-keepattributes SourceFile,LineNumberTable` + `-renamesourcefileattribute SourceFile` —
     разбор инцидентов на парке (`retrace`);
   * `-keep class kz.qurity.mdm.launcher.json.** { *; }` — **критично**: 22 DTO
     (де)сериализуются Jackson по именам геттеров, `@JsonProperty` в проекте **нет**
     (только `@JsonIgnoreProperties`), иначе обфускация молча обнулит поля;
   * `-keep class kz.qurity.mdm.launcher.db.LocationTable$Location { *; }` — уходит в `@Body sendLocations`;
   * `-keep interface kz.qurity.mdm.IMdmApi` + `$*` — AIDL (`DESCRIPTOR`, `Stub`, `Proxy`);
   * `-keep` точки входа Paho (`MqttService`, `MqttAndroidClient`);
   * `-dontwarn` для jackson-databind (consumer-правил **нет**), JAXB, commons-io;
     OkHttp/Retrofit/data-binding **свои consumer-правила имеют** (проверено распаковкой) — не дублировать;
2. `minifyEnabled true` + `shrinkResources true` — только в `buildTypes.release`;
3. `lib/consumer-rules.pro` + `consumerProguardFiles` — правила публичного API AAR (иначе
   сборка потребителя сломает Binder-совместимость);
4. CI: сохранять `mapping.txt` артефактом (90 дней), печатать размер APK и dex-файлов
   (защита от незаметной потери минификации), проверить `proguard.txt` внутри AAR.

Всё это зафиксировано в `.clinerules/01-android-client.md` §1.4 (требования к шагу,
порядок проверки, «что нельзя», разбор находки §1.4.5).

**Пробная сборка** (локально, правила переписаны → собран release → изменения откачены):

| Метрика | До R8 | На пробной сборке |
|---|---|---|
| APK | 8.65 MB | **4.76 MB** |
| dex | 2 (`classes.dex` + `classes2.dex`) | **1** (важно при `minSdk 16`) |
| Обфускация | — | ✅ (`GetServerConfigTask -> r6.f`) |
| Компоненты манифеста | — | **34/34** присутствуют в `mapping.txt` |
| Удалённые ресурсы | — | 2345, из них **0** используются в коде |
| JSON-DTO / AIDL | — | сохранены без переименования |

Вывод: конфигурация **принципиально рабочая**, но прогона на устройстве не было, а
конфигурация ранее не исполнялась ни разу → сначала пилот (техдолг №29).



### 3. Проверки и правило-ревью (R8 в сборку не внесено)

```
# пробный прогон (правила переписаны, собран release — затем откат):
.\gradlew.bat :app:assembleMasterRelease        BUILD SUCCESSFUL (minifyMasterReleaseWithR8 + shrinkMasterReleaseRes)
.\gradlew.bat :app:testMasterReleaseUnitTest    BUILD SUCCESSFUL
.\gradlew.bat :lib:assembleRelease              BUILD SUCCESSFUL (proguard.txt внутри AAR)

# после отката (текущее состояние):
.\gradlew.bat :app:assembleMasterRelease        BUILD SUCCESSFUL (без R8, замеры выше — ориентир)
```

| Метрика на пробной сборке | До R8 | С R8 |
|---|---|---|
| APK | 8.65 MB | **4.76 MB** |
| dex | 2 | **1** |
| Обфускация | — | ✅ (`GetServerConfigTask -> r6.f`) |
| Компоненты манифеста | — | **34/34** в `mapping.txt` |
| Удалённые ресурсы | — | 2345, из них **0** используются в коде |

**Правило-ревью скиллом `r8-analyzer`** (Google, Apache-2.0) — только rule-level, без правки
`settings.gradle` (Path B потребовал бы временно прописать R8 9.4.34+, чего мы не делали,
поэтому скор-метрики не измерялись). Результат:

| Находка | Что это значит для шага включения |
|---|---|
| `android.enableR8.fullMode=false` в `gradle.properties` | **Отсутствует** → full mode включён (AGP 8+ по умолчанию), менять не нужно |
| `-keep public class * extends ...AppGlideModule` | **Избыточно**: Glide поставляет consumer-правило `-keep class * extends AppGlideModule { <init>(...); }` |
| `-keep class ...GeneratedAppGlideModuleImpl { *; }` | **Избыточно**: класс наследует `AppGlideModule` (проверено `javap`: `AppGlideModule extends LibraryGlideModule implements AppliesOptions`), уже покрыт правилом Glide |
| `-keep @...GlideModule class * extends ...AppGlideModule` | **Избыточно**: рефлексия Glide идёт по интерфейсу `GlideModule` |
| `-dontoptimize` (из `proguard-android.txt`) | Оставлено осознанно на первый шаг; `-optimize` — техдолг №31 |

То есть при включении правил нужно **меньше**, чем было в файле: дубли Glide-правил не
добавлять. Прогона на устройстве не было — техдолг **№29** (пилот на одном устройстве).

### 4. Побочная находка (безопасность)

`PluginApiService` в манифесте — `android:exported="true"` **без `android:permission`**:
любой процесс на устройстве может вызвать `queryConfig`/`setAppPreference`
(`queryPrivilegedConfig` защищён `apiKey`). Соответствует исходному дизайну HMDM, но
подлежит пересмотру — техдолг **№30** (решение владельца: правка может отсечь развёрнутые плагины).

### 5. Kotlin — решение «не переводим»

Проверено по коду: **102 файла / ~20 300 строк Java**, Kotlin-файлов **0**; Java 8,
`minSdk 16`, **AGP 8.1.2**, Gradle 8.5, тестов 3 unit + 1 instrumented. Kotlin-runtime в APK
уже есть (транзитивно через OkHttp 4.12), но это не даёт выгоды без поднятия версий сборки и
тестового покрытия. Отдельно: `lib` — публичная AAR для чужих приложений (смена языка =
дополнительное обязательство по бинарной совместимости). **Условие пересмотра:** тесты на
чистую логику + решение по версионированию AIDL/AAR; пилот — WorkManager-воркеры и
`BackgroundRunner`. Зафиксировано в `.clinerules/01-android-client.md` §1.4.4.


### 6. Агент-скиллы установлены (9 шт.)

`npx.cmd -y skills@latest add <repo> -a cline -y -s <ids>` → `.agents/skills/**`,
манифест `skills-lock.json` (коммит + хеш каждого скилла):

| Скилл | Источник | Лицензия |
|---|---|---|
| `r8-analyzer` | `android/skills` | Apache-2.0 |
| `android-intent-security` | `android/skills` | Apache-2.0 |
| `android-permissions-security` | `android/skills` | Apache-2.0 |
| `android-pentesting-skill` | DragonJAR | Apache-2.0 |
| `android-workmanager-notifications` | krutikJain | **нет LICENSE** |
| `android-networking-retrofit-okhttp` | krutikJain | **нет LICENSE** |
| `android-viewsystem-foundations` | krutikJain | **нет LICENSE** |
| `android-security-best-practices` | krutikJain | **нет LICENSE** |
| (`modern-web-guidance` — ранее) | GoogleChrome | Apache-2.0 |

**Amplicode/spring-skills — исключён** (требует IntelliJ Spring MCP, нет LICENSE, правила JPA
противоречат «схему меняет только Flyway»). Взамен усилено правило `02` вручную (§6a).
`krutikJain/*` — только как чек-лист, код оттуда не копировать (нет LICENSE).

### 7. Правила обновлены

| Файл | Что добавлено |
|---|---|
| `00-project-rules.md` | §3 п.4 (Android: сверить §1.4/§1.4.5/§3a; минификация — **отдельным шагом**), карта файлов + `.agents/skills/**` |
| `01-android-client.md` | **§1.4** (R8: статус «не включено», требования к шагу, порядок проверки, «что нельзя», **§1.4.4** Kotlin, **§1.4.5** разбор находки), **§1.5** (когда обращаться к Android-скиллам), чек-лист скорректирован |
| `02-server-backend.md` | **§6a** (DTO / JPA-сущности / Spring-Security — заменитель отклонённого скилла), +3 пункта чек-листа |
| `04-security-mdm.md` | **§3a** (скиллы безопасности + приоритет правил над скиллом + точка внимания `PluginApiService`), **§3b** (минификация — статус «не включена»; обфускация не заменяет проверки), чек-лист скорректирован |
| `techContext.md` | §1.2 (Java 8/Kotlin «не используем», AGP 8.1.2, статус R8), §2 (Node 22.23.5, Python для r8-analyzer), §3.3 (команды), **§7** (реестр скиллов) |
| `progress.md` | техдолг **№29** (R8: включение после пилота), **№30** (`PluginApiService` exported без permission), **№31** (`-optimize` — после R8) |

**Проверено:** `git status` — изменения только в правилах и Memory Bank + новые скиллы;
Android-сборка **не изменена** (пробные правки откачены). Секреты не читались и не выводились.

**Дальше (по приоритету):**
1. Коммит: скиллы + правила + Memory Bank (R8-шаг сюда не входит).
2. **Пилот R8 на одном устройстве** — затем включение минификации (техдолг №29).
3. Решение владельца по `PluginApiService` (№30).
4. (После R8, позже) `proguard-android-optimize.txt` (№31).

---
## 0.0.62. Гигиена репозитория: `.gitignore` прятал код и не защищал ключ (2026-11-17)

**Задача (владелец):** продолжение утверждённого плана — Этап 1 (гигиена репозитория) →
Этап 2 (актуализация документации) → Этап 3 (UI: P0/P1/P2).

**Контекст:** в репозитории был **один** коммит (`557b6ac`), а рабочее дерево накопило всю
работу Sprint 7 / Sprint B — 2506 неотслеживаемых путей. Корневой `.gitignore` **не был
отслеживаемым** (репозиторий без защиты). Разбор находок перед коммитом:

### Находка 1 (критично) — широкий шаблон `*token*` прятал исходники

Шаблон матчит **любой** путь со словом `token`, в том числе исходный код, работающий на
боевом контуре. Были скрыты от git:

| Файл | Что это |
|---|---|
| `backend/src/main/java/com/qmdm/service/artifact/ArtifactUploadTokenService.java` | **исходник B3** (одноразовые токены выгрузки) |
| `backend/src/test/java/com/qmdm/service/artifact/ArtifactUploadTokenServiceTest.java` | **тест** B3 |
| `qurity-mdm-android/app/src/main/java/org/eclipse/paho/android/service/MqttTokenAndroid.java` | исходник Android |
| `.../MqttDeliveryTokenAndroid.java` | исходник Android |
| `.agents/skills/modern-web-guidance/guides/css/design-token-reactivity.md` | гайд скилла |

**Исправление:** `*token*` заменён на **явный список** носителей токенов
(`*.token`, `token.json`, `token.txt`, `*.token.json`, `*tokens.json`, `*token*.env`)
с комментарием-предупреждением «не заменять на широкий шаблон». Правило про секреты
не должно удалять код из репозитория. Широкие шаблоны `*-secret*` и `credentials*`
проверены: **ничего нужного не скрывают** — оставлены как есть.

### Находка 2 (критично) — `.ssh/id_ed25519` не игнорировался

Приватный SSH-ключ был виден git как untracked. Проверено по метаданным (значение **не
читалось и не выводилось**):

- добавлен `.ssh/` в `.gitignore`;
- `git rev-list origin/main --objects` → ключа **нет** (на удалённый репозиторий не ушёл);
- `git rev-list HEAD --objects` → **нет**;
- ключ присутствует **только** в теневых ссылках Cline `refs/cline/checkpoints/**`
  (57 ссылок, blob 399 Б) — это локальные чекпоинты инструмента, не ветки проекта.

> **Требуется решение владельца:** удалять ли `refs/cline/checkpoints/**`
> (и с ними локальный объект ключа). Ротация ключа — **тоже решение владельца**
> (`04-security-mdm.md` §9). Агент файлы не удаляет сам.

### Находка 3 — `.claude/skills/modern-web-guidance` был дублем

`fsutil reparsepoint query` показал: `.claude/skills/modern-web-guidance` — **junction**
на `.agents/skills/modern-web-guidance` (создан установщиком скилла для Claude Code).
Git junction не понимает и видел **210 дублей** одного скилла. Исправление: `.claude/`
целиком в `.gitignore` (**источник истины — `.agents/skills/**`**, см. §0.0.61).

### Находка 4 — `qurity-mdm-android/app/build/` не игнорировался

В `qurity-mdm-android/.gitignore` был `/build` (с ведущим слэшем) — игнорировал **только
корневой** `build`. Каталог сборки модуля `app/build/` (`build/` без слэша нужен на любом
уровне) давал **1502 файла** в `git status`. Исправление: `/build` → `build/`,
добавлены `app/debug`, `app/*.iml`.

### Находка 5 — мусор и мёртвые черновики

Добавлены в игнор: `*.pid`, `build*.txt`, `test-out.txt` (это `frontend/build.pid`,
`frontend/build2.txt`, `backend/test-out.txt`).

> **Важно:** `frontend/nginx.prod.conf` — **НЕ игнорируется и закоммичен**: по решению
> владельца он нужен для прода (это ingress-конфигурация на прод-контуре).
> `frontend/qmdm_routes.conf` тоже **закоммичен** — он требуется `frontend/Dockerfile`
> (`COPY qmdm_routes.conf …`) и до этого вообще не отслеживался.

### Результат

| Показатель | Было | Стало |
|---|---|---|
| untracked-путей | 2506 | **0** (рабочее дерево чистое) |
| `.gitignore` под версионированием | нет | **да** |
| Исходники, скрытые `*token*` | 5 файлов | 0 |
| Секреты в добавляемых файлах | — | не добавлялись |

**Коммиты** (два, чтобы защита шла до кода):
1. `d61ffd1` `chore(git): track .gitignore files; secure secrets coverage`
   (корневой + android + frontend + backend `.gitignore`).
2. `b83eeb0` `code: bring repository in sync with working tree`
   (848 путей: `A` 794 / `M` 46 / `D` 8 — backend, android, frontend, memory-bank,
   `.clinerules`, `.agents`, `skills-lock.json`, инфраструктура).

**Удалено как мёртвое:** `application.yml_old`, `frontend/Dockerfile_old`,
`frontend/nginx.conf_old`, `frontend/src/App.css`, `frontend/src/layouts/Layout.tsx`,
`frontend/tsconfig.tsbuildinfo`; `backend/.../hmdm/DeviceApiController.java`,
`backend/.../dto/auth/RegisterRequest.java` (устаревшая публичная регистрация).

**Проверки перед коммитом (без чтения значений секретов):** `git add -A --dry-run` →
опасных путей нет; `git diff --cached --name-only` → ни `.ssh`, ни `.claude`, ни
`node_modules`, ни `build/`; имена ключей в `android/app/build.gradle` читаются из
`local.properties` (fallback — плейсхолдеры `dev-only-change-me`); `.env.example` содержит
только **имена** переменных и URL-подобные значения; `mosquitto.conf` — `password_file`
(путь, не пароль).

---

## 0.0.61. Подключён Modern Web Guidance (Google Chrome) для фронтенда (2026-11-17)

**Задача (владелец):** подключить и настроить в проекте Google Chrome Modern Web Guidance
для разработки и рефакторинга React + TypeScript.

### Что это за инструмент (проверено по исходникам, а не по описанию)

| Свойство | Факт |
|---|---|
| Пакет | `modern-web-guidance@1.0.1` (npm, издатель — GitHub Actions; мейнтейнеры Chrome-команды: `paulirish`, `rviscomi`) |
| Источник | `github.com/GoogleChrome/modern-web-guidance-src`; лицензия **Apache-2.0** |
| Назначение | Локальный (офлайн) поиск по курированным гайдам веб-платформы; «встроить экспертизу в контекст агента» |
| Команды | `install`, `update`, `uninstall`, `list`, `search <q>`, `retrieve <ids>`, `legacy-scan <path>`, `set-allow-origin-trials`, `set-allow-volatile-features` |
| Каталог | **~210 гайдов в 17 дисциплинах**; детерминированные правила для `legacy-scan` — только ~20 % каталога (38 гайдов) |
| Сети/приватность | Поиск — **офлайн** (embedding + BM25, без API-ключей); телеметрия анонимная, отключается `DISABLE_TELEMETRY=1` |
| **Node.js** | **Требует ≥ 22** (`engines.node: ">=22.0.0"`) |

### Установка (и препятствие, которое пришлось обойти)

| Шаг | Результат |
|---|---|
| Проверка наличия пакета | ✅ существует (версия 1.0.1, не «выдуманный» инструмент) |
| Попытка `npx modern-web-guidance@latest install` штатным Node | ❌ **падение**: `modern-web-guidance requires Node.js >= 22 (current: v20.18.1)` — на этом контуре стоит **Node 20 LTS**, а Vite/Docker/CI завязаны на 20 |
| Решение | портативный **Node 22.23.5** распакован в `temp/node22/` (каталог `temp/` в `.gitignore`); системное окружение **не изменялось** |
| Установка скилла | ✅ `Installed 1 skill → .agents/skills/modern-web-guidance`, цель **`universal: Cline, Codex, GitHub Copilot, Amp, Cursor +15`** |
| Объём | **211 файлов, 1.97 МБ** (гайды `guides/<дисциплина>/*.md` + `SKILL.md`) |
| Манифест | `skills-lock.json` (источник, commit, хеш) — в корне репозитория |

> **Куда установщик кладёт скиллы для Cline** (определено по коду установщика
> `skills` в `dist/_chunks/remove.mjs`): **`.agents/skills`** (проект) и `~/.agents/skills`
> (глобально). Прежнее предположение «в директории фронтенда» — **неверно**: скилл лежит
> **в корне репозитория**, что и правильно (проектный уровень, распространяется на `frontend/**`).

### Проверка работоспособности (все три команды из задания)

| Команда | Результат |
|---|---|
| `search "light dismiss dialog"` | ✅ JSON-список `[{id, description}]` — `light-dismiss-a-dialog`, `platform-controls-dismiss-dialog`, `dialog`, `html`, … |
| `retrieve "dialog"` | ✅ гайд получен; при объёме > 9.5 КБ CLI сохраняет его в temp-файл (защита от обрезки в терминале) и требует читать файл целиком |
| `legacy-scan frontend/src` | ✅ **10 находок в 4 гайдах** (подробно — §6.3 нового правила; единственная функциональная — отсутствие проверки `event.isComposing`) |
| `skills list` | ✅ `modern-web-guidance .\.agents\skills\modern-web-guidance`, агенты: Claude Code, **Cline**, Codex, GitHub Copilot |

### Что создано/изменено

| Файл | Изменение |
|---|---|
| `.agents/skills/modern-web-guidance/**` (**новое**) | Установленный скилл: `SKILL.md` + ~210 гайдов (Apache-2.0). **Коммитить** — воспроизводимость у команды, секретов нет |
| `skills-lock.json` (**новое**) | Манифест установки (commit `64a6d708…`, хеш скилла) |
| `.clinerules/06-frontend-modern-web.md` (**новое**, 353 строки) | Правило: обязательный `search`/`retrieve` перед UI-кодом; приоритет нативных стандартов (`<dialog>`, Popover API, CSS Anchor Positioning, `@container`, View Transitions, `:user-valid`/`:user-invalid`); строгая типизация React (`interface` Props, `useRef<HTMLDialogElement \| null>(null)`, `any` запрещён); алгоритм `legacy-scan`; синхронизация с Java DTO; требования безопасности; чек-лист; эксплуатация |
| `.clinerules/00-project-rules.md` | §3 «Порядок работы» — добавлен п. 3 (фронтенд: `search` → `retrieve`); «Карта файлов правил» — строка `06`; ссылки `01`–`05` → `01`–`06` |
| `.clinerules/05-memory-bank.md` | В список файлов правил (§2.2) добавлен `06-frontend-modern-web.md` |

### Ключевые решения (и почему)

| Решение | Обоснование |
|---|---|
| Скилл — **в корень** репозитория (`.agents/skills`), а не в `frontend/` | Это проект-уровневая директория, которую установщик использует для Cline; специфика фронтенда — в тексте самого правила |
| **Не менять системный Node** без согласования | Node 20 — рабочая версия для Vite/Docker/CI. Портативный Node 22 решает задачу без риска регрессии; вариант `winget install OpenJS.NodeJS.22` описан в правиле как альтернатива для владельца |
| Находки `legacy-scan` **не правились** в этой задаче | Задача — «подключить и настроить», а не «модернизировать UI». Смешивать их значило бы тащить незапланированные UI-изменения в настройку инструмента |
| В правило внесён **приоритет нашего `04-security-mdm.md`** и запрет `any` | Скилл рекомендует, например, спред с `as any` для новых атрибутов — у нас `any` запрещён. Правило снимает неоднозначность: типизация и безопасность первичны |
| Правило **не дублирует** `SKILL.md` | Первоисточник указан ссылкой; дублирование 90 строк инструкций вело бы к их рассинхронизации |

### Валидация

| Проверка | Результат |
|---|---|
| Пакет существует и аутентичен | ✅ `modern-web-guidance@1.0.1`, репозиторий `GoogleChrome/modern-web-guidance-src` |
| CLI реально работает | ✅ `search`, `retrieve`, `legacy-scan`, `skills list` — все с полезным выводом |
| Скилл виден Cline | ✅ `npx skills list` → `Agents: … Cline …` |
| `legacy-scan` на нашем коде | ✅ 10 находок в 4 гайдах; проверены по рубрике `keepWhen`/`dropWhen` |
| Целостность правила | ✅ 353 строки, 8 разделов, последовательные заголовки |
| Git-статус скилла | ✅ `.gitignore` не исключает `.agents/` и `skills-lock.json` (`git check-ignore` — пусто) |

### Что осталось (вне этой задачи)

- ~~**Node 22** — оставить портативный или поставить системно~~ ✅ **Решено:** Node 22.23.5
  установлен **системно** (`winget install --id OpenJS.NodeJS.22`), CLI работает без
  портативного PATH.
- **Первоприоритетная находка скан'а:** `ime-safe-enter-submit` — в
  `AlertSettingsForm.tsx:226` и `DeviceLogs.tsx:228` нет проверки `event.isComposing`
  (ломает ввод в CJK). Это **функциональный дефект**, а не стиль.
- Отложенные находки: 3 × `::-webkit-scrollbar` (`index.css`), фильтр-цепочка `.login-logo`,
  `[...points].sort()` в `utils/track.ts` (проверено: `lib` = `ES2022`, значит `toSorted()`
  требует поднять `lib` до `ES2023` — **решение владельца**).
- **`temp/node22/`** больше не нужен (Node 22 системный) — можно удалить;
  `temp/` не коммитится.

---

## 0.0.61-бис. Мёртвый CSS вычищен + план по UI (2026-11-17)

**Задача (владелец):** «постоянное решение совместимо со всем стеком. Исправь сопутствующий
факт. Прогони legacy-scan и подготовь план по UI.»

### 1. Сопутствующий факт — исправлен ✅

Проверил подозрение «`styles/globals.css` — мёртвый дубль» **до** удаления, по всем способам
подключения (импорты TS/TSX, `@import` в CSS, `index.html`, конфиги):

| Файл | Импортируется? | Что содержал | Итог |
|---|---|---|---|
| `src/styles/globals.css` | ✅ **нет** (только `index.css` подключён в `main.tsx`/`App.tsx`) | reset, `.gradient-*`, `@keyframes`/`.animate-*`, `@import './theme.css'` | **удалён** |
| `src/styles/theme.css` | ✅ **нет** (импортировал только `globals.css`) | CSS-переменные `--gray-*`, `--primary-*`, `--radius-*`, `.dark` | **удалён** |
| `src/App.css` | ✅ **нет** | шаблон Vite: `#root{max-width:1280px;text-align:center}` | **удалён** |

**Главное — нашлась реальная поломка, а не только мусор:** класс **`animate-pulse-slow`
используется** в `pages/Login.tsx:42–43` (декоративные «пятна» на экране входа), но определён
был **только** в неподключённом `globals.css`. То есть **анимация не работала** — элемент был
статичным. Перенесён в `index.css` идиоматично для Tailwind 4:

```css
@theme {
  /* … цвета … */
  --animate-pulse-slow: pulse-slow 2s ease-in-out infinite;

  @keyframes pulse-slow {
    0%, 100% { opacity: 1; }
    50%      { opacity: 0.5; }
  }
}
```

**Проверено до удаления** (чтобы не сломать вид):
- `.gradient-*` — определены **и** в `index.css` (23 использования `gradient-primary` не пострадали);
- `fadeIn`/`slideIn`/`.animate-fadeIn`/`.animate-slideIn` из `globals.css` — **не используются** нигде;
- `var(--gray-*)`, `var(--radius-*)` из `theme.css` — вызывались **только внутри самого** `globals.css`;
- `.dark` — не применяется (тёмной темы в UI нет).

### 2. Node 22 — системно ✅

`winget install --id OpenJS.NodeJS.22` → **22.23.5**. Проверено: `node --version` → `v22.23.5`,
`npx modern-web-guidance@latest legacy-scan` работает **без** портативного PATH.
Совместимость со стеком подтверждена: Vite 7 (`^20.19.0 || >=22.12.0`), Docker
(`frontend/Dockerfile` — `node:20-alpine`, от хоста не зависит), CI (`node-version: '20'`).

> **Замечание:** терминал IDE держит старый PATH — `node` в текущей сессии остаётся v20,
> пока не открыт новый терминал. Это не дефект, а особенность Windows.

### 3. Валидация правки

| Проверка | Результат |
|---|---|
| `npm run typecheck:all` | ✅ без ошибок |
| `npm run lint` | ✅ без ошибок |
| `npm run build` | ✅ `built in 28.93s`, CSS 75.08 kB |
| **`animate-pulse-slow` в собранном CSS** | ✅ **3 вхождения** (было 0 — анимация ожила) |
| `pulse-slow`/`@keyframes` в бандле | ✅ 5 вхождений |
| `gradient-primary` в бандле | ✅ 1 вхождение (не потерян) |
| CSS-хеш до/после удаления `App.css` | ✅ `index-BqQZnAta.css` не изменился → файл действительно не влиял |
| `legacy-scan` до/после | ✅ **10 → 7 находок** (ушли ровно 3 из удалённого файла) |

### 4. План по UI (подготовлен по гайдам `modern-web-guidance`, не выполнен)

Порядок — по соотношению «риск ↔ польза». Каждый пункт снабжён гайдом, который нужно
получить (`retrieve`) перед правкой, и условиями приёмки.

#### P0. `ime-safe-enter-submit` — функциональный дефект (2 точки) 🔴

| Что | `settings/AlertSettingsForm.tsx:226` (ввод e-mail), `pages/DeviceLogs.tsx:228` (поиск) |
|---|---|
| Проблема | `onKeyDown` проверяет только `e.key === 'Enter'` → при IME-вводе (китайский, японский, корейский) Enter **подтверждает выбор иероглифа**, а не отправляет форму → уходит неполный текст. Плюс в `input` внутри `<form>` не вызывается `preventDefault()` → двойная отправка |
| Гайд | `npx.cmd -y modern-web-guidance@latest retrieve "ime-safe-enter-submit"` |
| Как | Проверять композицию перед действием и блокировать дефолтное поведение Enter |
| Приёмка | `typecheck:all` + `lint` чисто; Enter при активной композиции **не** запускает действие; обычный Enter работает как раньше |
| Риск | **низкий** (локальная правка обработчика, формы не переписываются) |

Из гайда идут **две** защиты (кратко): `event.isComposing` — «if the user is still
composing characters» не отправлять; и `preventDefault()` — иначе Enter в `<input>` внутри
`<form>` вызовет нативную отправку **второй раз**.

#### P1. Модалки → нативный `<dialog>` (доступность) 🟠

| Что | 8 модалок + 21 самописный оверлей `fixed inset-0`; **0** `role="dialog"`/`aria-modal`, **0** обработчиков `Escape` |
|---|---|
| Проблема | Нет focus-trap (фокус уходит на фон), `Esc` не закрывает, скринридер не объявляет диалог, нет `::backdrop`. Это не «стиль», а недоступность для клавиатуры/скринридера |
| Гайды | `retrieve "dialog,light-dismiss-a-dialog"`, при необходимости `"prevent-page-scroll-under-modal-dialog"` |
| Как | Один общий компонент-обёртка на `<dialog>` + `showModal()` (нативный focus-trap, `Esc`, top layer); вызовы через `useRef<HTMLDialogElement \| null>`; `closedby="any"` — для закрытия кликом вне; **сохранить** существующую логику подтверждений |
| Приёмка | `Esc` закрывает; Tab не выходит за пределы диалога; фокус возвращается на кнопку-инициатор; опасные операции по-прежнему требуют явного подтверждения (`04-security-mdm.md` §3) |
| Риск | **средний** — 8 файлов; делать по одной модалке, начиная с `ConfirmDeleteUserModal` (простейшая) |
| ⚠️ Безопасность | Смена формы диалога **не отменяет** требования подтверждения. Для `factory_reset`/`wipe` остаётся ввод подтверждающего слова |

#### P2. Нативный скроллбар (3 находки) 🟡

| Что | `index.css` — `::-webkit-scrollbar*` |
|---|---|
| Гайд | `retrieve "customize-scrollbar-color-and-thickness"` |
| Как | **Ключевое из гайда:** `scrollbar-color` — Baseline лишь с **2025-12-12**, поэтому сначала **стандартные** свойства, а `::-webkit-scrollbar` оставить **fallback** внутри `@supports not (scrollbar-color: auto)`. Удалять legacy-блок целиком нельзя |
| Приёмка | В Chromium/Firefox скроллбар оформлен штатными свойствами; цвета/толщина как сейчас; контраст бегунка к дорожке ≥ 3:1 |
| Риск | **низкий** (только CSS); приоритет — визуальный, не функциональный |

#### P3. Логотип: фильтр-цепочка → CSS mask / SVG 🟡

| Что | `index.css:134` — `.login-logo` с `filter: invert() sepia() saturate() hue-rotate() …` |
|---|---|
| Гайд | `retrieve "icons"` — «**Avoid** `<img>` with CSS filters for recoloring icons: filters can't reliably apply an arbitrary CSS color value» |
| Как | Предпочесть inline SVG с `fill="currentColor"` (файл `Qurity_without_fon.svg` **уже** в `src/assets/`, 6.2 КБ) либо CSS-mask (`mask: url(…)` + `background-color: currentColor`) → цвет станет обычным CSS-свойством |
| Приёмка | Логотип того же цвета/размера; при смене `color` следует за ней |
| Риск | **низкий**, но нужна визуальная сверка |

#### P4. `[...points].sort()` → `toSorted()` (1 находка) 🔵

| Что | `utils/track.ts:50` |
|---|---|
| Гайд | `retrieve "js"` |
| **Проверено экспериментально (2026-11-17)** | ✅ **`lib: ES2023` НЕ влияет на артефакт.** Сменил `lib` ES2022→ES2023 → `typecheck:all` прошёл, а бандл получился **байт-в-байт идентичным** (`index-CAx3becT.js`, 1 351 899 Б, `sha256 E5116175D5E573642D4E37B1` до и после). `lib` — **только** набор `*.d.ts` для проверки типов; на код и рантайм не влияет |
| ⚠️ **Реальный риск — ЦЕЛЕВОЙ РАНТАЙМ, а не `lib`** | Vite 7 собирает с `build.target: 'baseline-widely-available'` = **chrome107, edge107, firefox104, safari16**. Это **старше**, чем Baseline самого `toSorted()` (**Chrome 110 / Firefox 115 / Safari 16.4**, «available across browsers since July 2023» — MDN). То есть заявленная цель включает браузеры, где метода **нет** |
| **Полифилла нет** | В проекте **отсутствуют** `core-js` и `@vitejs/plugin-legacy`. Проверено пробой: `esbuild` при `--target=chrome107` **пропускает** `points.toSorted(...)` как есть — он транспилирует **синтаксис**, но не наполняет **встроенные методы**. На chrome107–109/iOS 16.0–16.3 вызов дал бы `TypeError: …toSorted is not a function` |
| **Вывод (скорректирован)** | Правка **не «низкий риск»**, как я писал ранее: она бессмысленна без решения по целевому рантайму. Варианты — ниже |
| Вариант A (рекомендуемый) | **Оставить `[...points].sort(...)`** как есть. Это **одна** точка (`track.ts:50`), профит от `toSorted()` — микроскопический (копия всё равно создаётся), а риск — нет. «Находка» здесь косметическая (см. §3: «не переписывать ради переписывания») |
| Вариант B | Если модернизировать — поднять **`build.target`** (например, `['chrome110','edge110','firefox115','safari16.4']`) **вместе** с `lib`, иначе `lib` даёт ложное чувство защищённости |
| Вариант C | `toSorted()` + ручной fallback ~2 строки (`typeof arr.toSorted === 'function' ? … : [...arr].sort(…)`) — но это усложнение ради косметики |

> **Ответ на вопрос владельца «стоит ли переходить на новый `lib`?» — НЕТ, и вот почему измеримо.**
> Проверено пробой с `tsc`:
> - `lib: ES2022` (как сейчас) → `toSorted()` **отклоняется**: `error TS2339: Property 'toSorted'
>   does not exist on type 'readonly { ts: number; }[]'` (**EXIT=2**);
> - `lib: ES2023` → тот же код проходит (**EXIT=0**).
>
> Значит текущий `lib` работает **барьером**: он согласован с `build.target` Vite
> (`chrome107/firefox104/safari16`) и физически не даёт написать вызов, который упадёт
> у части парка. **Поднять `lib` без подъёма `build.target` = снять защиту, не получив ничего
> взамен** — в проекте **0** использований ES2023-методов (`toSorted`/`toReversed`/`findLast`/
> `findLastIndex`), а сам `toSorted()` на артефакт не влияет (проверено: бандл байт-в-байт тот же).
>
> **Когда повышать:** только вместе с `build.target`, то есть при осознанном решении
> «минимальный браузер — Chrome 110 / Safari 16.4». Обновление «до свежего ES» ради самого
> обновления — не цель (правило 06 §3: «не переписывать ради переписывания»).


> **Почему это важно запомнить.** `lib` отвечает на вопрос «что мне разрешено *писать*»,
> `build.target` — «для каких браузеров это *работает*». Они **не связаны**: можно «разрешить»
> себе `toSorted()` через `lib` и получить рабочий бандл, который упадёт у админа на старом
> Safari. Проверять надо **оба** параметра, а не только тот, на который ругается компилятор.


#### P5. Гигиена (попутное, не из скан'а)

- `App.tsx:13` дублирует `import './index.css'` — он же подключён в `main.tsx:4`
  (безвредно, но лишнее).
- `Temporal`/`Intl.DurationFormat` — **не трогать**: не Baseline, а `date-fns` используется осознанно.
- Остальные «модернизации» из ~210 гайдов — только под конкретную задачу
  («не переписывать ради переписывания», §3 правила 06).

#### P1. Модалки на нативный `<dialog>` (выполнено 2026-11-17)

**Было:** 8 самописных модалок на `div fixed inset-0` + `bg-black/50`, **0** `role="dialog"`,
**0** `aria-modal`, **0** обработчиков `Escape`, закрытие по клику вне — вручную через
`onClick` на оверлее + `stopPropagation()` на карточке.

**Стало:** все 8 переведены на `<dialog>` + `showModal()` (гайд `dialog`,
`platform-controls-dismiss-dialog`, `light-dismiss-a-dialog`). Появилось то, что браузер
даёт бесплатно и что было потеряно: **inert-фон, удержание фокуса, top-layer, закрытие по
`Esc`** (и back-gesture на мобильных), **возврат фокуса на кнопку-инициатора**.

Инфраструктура (переиспользуется всеми модалками):

| Файл | Назначение |
|---|---|
| `hooks/useModalDialog.ts` | `showModal()` при монтировании, `close` → `onClose` родителя; параметр `open` — для всегда смонтированных (`DeviceInfoModal`) |
| `index.css` → `dialog.modal-dialog` / `.is-card` | Геометрия + `::backdrop` (`rgb(0 0 0 / 0.5)`) + **`overscroll-behavior: contain`** (Шаг MANDATORY гайда: без него прокрутка «протекает» на страницу) |

**Сознательно НЕ добавлено** (гайд прямо запрещает): `role="dialog"`, `aria-modal`,
focus-trap, обработчик `Escape`, блокировка скролла через `overflow: hidden` на `body`.

**Требования безопасности сохранены** (`04-security-mdm.md` §3): диалоги **не** получили
`closedby="any"` — случайный клик по фону не должен отменять подтверждение; у
`ConfirmDeleteUserModal` (удаление учётной записи) `autoFocus` стоит на **безопасном**
действии («Отмена»), чтобы случайный Enter не удалил администратора. Форма вторична —
требования безопасности первичны.

**Переведены:** `ConfirmDeleteUserModal`, `PasswordResetModal`, `UserFormModal`,
`QrCodeModal`, `DeviceFormModal`, `DeviceInfoModal`, `ImportDevicesModal`,
`GeofenceFormModal`. Проверено: **`tsc` 0 ошибок, `eslint` 0 проблем**, сборка успешна;
в бандле — `modal-dialog`, `::backdrop`, `overscroll-behavior`, `showModal` (см. ниже).

**Регрессия найдена повторным аудитом и устранена (важно).** При миграции я потерял
**светлый откат** (закрытие кликом по фону): у `QrCodeModal` и `DeviceInfoModal` прежний
оверлей закрывался по клику вне (`onClick={onClose}` на фоне), а нативный `<dialog>` без
`closedby` реагирует только на `Esc`/back-gesture. Исправлено по гайду
`platform-controls-dismiss-dialog`:

- у этих двух модалок добавлен **`closedby="any"`** + третий параметр хука `lightDismiss`;
- хук добавляет **fallback** на браузеры без `closedby` (Safari): проверка **координат
  указателя** (не `event.target` — диалог сам цель кликов по своим отступам) и требование
  «нажатие И отпускание вне», чтобы выделение текста не закрывало окно;
- у **6** остальных подтверждений светлого отката **нет** и не добавлялось — случайный клик
  по фону не должен отменять опасную операцию (`04-security-mdm.md` §3).

**Честный остаток (уточнено после аудита).** Утверждение «остальные `fixed inset-0` — не
модалки» было **ошибочным**. Фактически мигрированы **8 из 19**: ещё **11 инлайн-модалок в
страницах** (`Applications.tsx` ×3, `PushMessages.tsx`, `DeviceLogs.tsx`,
`ConfigurationForm.tsx`, `DeviceDetail.tsx`, `admin/Groups.tsx` ×2, `Geofences.tsx`,
`DevicesTable.tsx` — подтверждение удаления) остаются самописными. Реально не-модалок только
две: `DevicesTable.tsx:370` (перехватчик закрытия меню) и `MainLayout.tsx:81` (фон мобильного
сайдбара). Техдолг № 28 в `progress.md`.

#### P2. Скроллбар (выполнено 2026-11-17)

Было: только `::-webkit-scrollbar*` (WebKit-only). Добавлены **стандартные**
`scrollbar-color` / `scrollbar-width` (`:root` + `*`), а WebKit-псевдоэлементы **сохранены**
как fallback внутри `@supports not (scrollbar-color: auto)`. Fallback обязателен: целевые
браузеры проекта (`build.target` = chrome107 / safari16) стандартного свойства ещё не
поддерживают, без него скроллбар стал бы системным. Цвета вынесены в CSS-переменные.

#### P5. Мелкая гигиена (выполнено 2026-11-17)

`App.tsx` больше не дублирует `import './index.css'` (он же подключён в `main.tsx`).
Порядок CSS-слоёв сохранён (проверено по собранному бандлу: leaflet → index.css).

### Что нужно от владельца

1. **P0 — выполнено** (IME-safe Enter, реальный дефект); ждёт проверки в UI.
2. **P1 — выполнено** для всех 8 модалок; ждёт ручной проверки доступности (Tab/Esc/скринридер).
3. **P4** — решение по `lib: ES2023` в `tsconfig.app.json` (рекомендация: **не поднимать**,
   см. §0.0.61-бис: `lib` служит барьером и согласован с `build.target`).


---

## 0.0.60. Accessibility-сервис включается программно (2026-11-17)


**Задача (владелец):** «Accessibility-сервис нигде не включается программно. исправь это».

### Что было не так (проверено по коду и на устройстве)

| Наблюдение | Проверка |
|---|---|
| В §0.0.59 я записал «вызовов `autoSetAccessibilityPermission` в коде нет» — **это была ошибка**: вызов **есть** (`ConfigUpdater.java:930`) | `Select-String autoSetAccessibilityPermission` по `app/**` |
| Но он вызывается **только для чужого приложения** (aPuppet, под `BuildConfig.SYSTEM_PRIVILEGES`) и **перезаписывает список целиком** | `Settings.Secure.putString(ENABLED_ACCESSIBILITY_SERVICES, pkg + "/" + cls)` — одна строка вместо списка |
| Своего сервиса он не касается никогда → наш сервис оставался выключенным на всех устройствах, кроме тех, где его включили руками | круг поиска по `enabled_accessibility_services` в коде — только aPuppet |
| `WRITE_SECURE_SETTINGS` **не был объявлен** в манифесте → `pm grant` падал: *«has not requested permission»*, запись в `Settings.Secure` была невозможна в принципе | `aapt2 dump permissions` + `pm grant` на устройстве |

**Вывод:** задача была не «добавить вызов», а закрыть три разрыва: нет permission → нет записи; вызов есть, но не для себя; вызов разрушительный.

### Что сделано

| Файл | Изменение |
|---|---|
| `app/src/main/AndroidManifest.xml` | Объявлена **`WRITE_SECURE_SETTINGS`** (protection level `signature|privileged|development`) — без объявления `pm grant` не работает. Без выдачи разрешения приложение работает как раньше (управляемая деградация), поэтому регрессии для уже развёрнутого парка нет |
| `util/AccessibilityServiceHelper.java` (**новый**) | Включение/выключение **своего** сервиса: `ensureEnabled/enable/disable/isEnabled/canWriteSecureSettings`. Методы не бросают исключений наружу — при отсутствии прав возвращают `false` + `WARN`. Логика списка вынесена в **чистые функции** (`addComponent`/`removeComponent`/`componentsOf`/`splitTokens`/`normalize`), чтобы её можно было покрыть JVM-тестами без `Context` |
| `util/SystemUtils.java` | `autoSetAccessibilityPermission` **переписан**: теперь **объединяет** список (а не перезаписывает), сохраняет флаги чужих сервисов, возвращает `boolean`, пишет `WARN` без прав. Устранён реальный риск: включение aPuppet сносило наш сервис вместе со «снимком экрана» |
| `Const.java` | `ACCESSIBILITY_SERVICE_CLASS_NAME`, `ACCESSIBILITY_FLAG_ENABLED/DISABLED` (имя пакета не хардкодится — берётся из `Context`) |
| `MainActivity.java` | В `startServices()` — `ensureEnabled(this)` (главная точка: лаунчер стартует как HOME, и BOOT-путь может не выполняться). В диалоге приглашения: сначала **попытка включить программно**, и только если не удалось — прежний диалог ручного включения |
| `ServiceHelper.java` | `ensureEnabled` при инициализации сервисов (boot / user-unlocked / initial setup), под guard'ом `StorageHelper.isUserUnlocked` — `Settings.Secure` лежит в CE и в locked-режиме недоступно |
| `helper/ConfigUpdater.java` | `ensureEnabled` на каждой синхронизации конфигурации — **самовосстановление**: сервис мог быть выключен вручную или потерян при factory reset |
| `app/src/test/.../AccessibilityServiceHelperTest.java` (**новый**) | 13 тестов: объединение без потери чужих сервисов и их флагов, идемпотентность, удаление вместе с флагом, устойчивость к «мусорному» значению (`::`), соответствие констант контракту `Settings.Secure` |

### Ключевые решения (и почему)

| Решение | Обоснование |
|---|---|
| **Прямая запись в `Settings.Secure`**, а не Device Policy API | `DevicePolicyManager.setSecureSetting` не подходит: `ENABLED_ACCESSIBILITY_SERVICES` **отсутствует** в `SECURE_SETTINGS_DEVICEOWNER_ALLOWLIST` (проверено по AOSP `DevicePolicyManagerService`), вызов даёт `SecurityException`. `setPermittedAccessibilityServices` только **разрешает** сервис, но не включает его |
| **Объединение, а не замена** | Значение — **общий** системный список: там сервисы вендора и средства доступности для людей с ограниченными возможностями. Перезапись (прежний `autoSetAccessibilityPermission`) — тихая поломка чужих функций |
| Имя пакета из `Context`, класс — константой | При смене `applicationId` жёсткая строка компонента молча указывала бы в никуда |
| `ensureEnabled` в нескольких точках | Не «одно место», а самовосстановление: устройство могло пережить factory reset, ручную правку настроек или обновиться без перезагрузки |
| Исключения не выпускать наружу | `WRITE_SECURE_SETTINGS` может быть не выдан (старый пайплайн развёртывания) — это **ожидаемое** состояние, а не сбой; `SecurityException` уронил бы вызывающий сервис |
| Логировать только фактическое изменение | Иначе журнал заполнился бы одинаковыми строками на каждой синхронизации конфигурации |

### Валидация

| Проверка | Результат |
|---|---|
| Android unit-тесты | ✅ **22 теста, 0 падений** (`AccessibilityServiceHelperTest` 13 + `FileAccessPolicyTest` 8 + `ExampleUnitTest` 1) |
| `:app:assembleMasterRelease` (lint `abortOnError true`) | ✅ `BUILD SUCCESSFUL`, 8.65 МБ (9 072 475 Б) |
| Воспроизводимость сборки | ✅ полная пересборка (`--rerun-tasks`) дала **байт-в-байт тот же APK** (`9072475` Б) — артефакт детерминирован |
| `WRITE_SECURE_SETTINGS` в APK | ✅ объявлен (было — отсутствовал) |
| Подпись APK | ✅ `SHA-256 c8a2e9bc…` — совпадает с установленной на устройстве (`install -r` сохраняет Device Owner) |
| `pm grant` на **production user-build** (`ro.build.type=user`, `ro.debuggable=0`) | ✅ `Success` → `granted=true` (разрешение с флагом `development` выдаётся и на user-build) |
| Разрешение при обновлении APK | ✅ **сохраняется** (`install -r` → `granted=true`) — выдача нужна **один раз** при provisioning |
| **Программное включение end-to-end** | ✅ лог устройства: `Accessibility service enabled programmatically (screenshot support)`; `dumpsys accessibility`: `isDefault=true`, **`capabilities=129`** (128 = `CAN_TAKE_SCREENSHOT`) |
| **Сохранение чужих сервисов** | ✅ в списке остались **оба**: `kz.qurity.mdm.control/…GestureDispatchService:kz.qurity.mdm.launcher/…CheckForegroundAppAccessibilityService` |
| Доказательство авторства вызова | ✅ `dumpsys accessibility` → CallStack History: `at kz.qurity.mdm.launcher.util.AccessibilityServiceHelper.enable(AccessibilityServiceHelper.java:133)` |
| Деградация без разрешения | ✅ `pm revoke` → 0 FATAL/ANR, приложение работает, чужой сервис цел, свой не включён (ожидаемо) |

### Что осталось

- **Выдавать `WRITE_SECURE_SETTINGS`** (один раз на устройство):
  `adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS`.
  До выдачи снимок экрана не сработает (остальные функции remote support работают).
- Для проверки **автообновления по панели** нужно **поднять `versionName`** (см. §0.0.59,
  находка 1); на тестовое устройство APK ставится и по `adb install -r` (**парка нет** — §0.0.66).
- Ребут-тест (переживает ли разрешение перезагрузку) **не выполнялся**: `reboot` — опасная
  операция (`04-security-mdm.md` §3.1) и требует подтверждения владельца.

---
## 0.0.59. Выкатка APK (B3.3) + сквозная проверка remote support (2026-11-17)

**Задачи (владелец):** «привести документ к коду» и «выкатить новый APK».

### 1. Документ приведён к коду

| Файл | Правка |
|---|---|
| `.clinerules/03-api-contracts.md` §4.4 (L5) | `GET /api/device-logs/levels` был помечен «**публичный**», фактически — **любой аутентифицированный**: у метода нет `@PreAuthorize`, правила для `/api/device-logs/**` в `SecurityConfig` отсутствуют → срабатывает `.anyRequest().authenticated()`. На проде без токена → **403** (проверено). Добавлено пояснение и следствие: единственный публичный эндпоинт `/api/**` — `POST /api/auth/login` |
| `.clinerules/03-api-contracts.md` §7.1 | Пояснено, что `[public]` в снимке `api-surface.txt` = **«нет `@PreAuthorize`»**, а не `permitAll()`: снимок отвечает только за форму маршрутов и method-level ограничения, правила `SecurityConfig` в него не входят. Именно поэтому L5 даёт `[public]` при фактическом 403 |
| `.clinerules/03-api-contracts.md` §7.6 | Уточнено фактическое поведение `/actuator/info` снаружи: **не 404**, а SPA-fallback (`200` + `index.html`, `text/html`, тот же размер, что у главной) — утечки нет; прямой запрос к backend → `403` |
| `.clinerules/01-android-client.md` §2.13 (**новое правило**) | Снимок экрана (B3) требует **включённого** accessibility-сервиса (шаг развёртывания). `autoSetAccessibilityPermission` не вызывать (перезаписывает список целиком). Проверка: `capabilities=129` (128 = `CAN_TAKE_SCREENSHOT`) |

### 2. APK выкачен и проверен end-to-end

**Способ (выбран владельцем):** минимальный — `adb install -r` текущего APK на `test3`,
без изменения версии.

| Шаг | Результат |
|---|---|
| Подготовка APK | `app-master-release.apk`, 8.65 МБ; подпись `SHA-256 c8a2e9bc…` — **совпадает** с установленной и с историей выкаток |
| Состав APK | в dex присутствуют `ScreenshotCapture`, `ArtifactUploadWorker`, `FileAccessPolicy`, `ArtifactDeclareRequest/Response`, `ArtifactStatusRequest`, `FileListingRequest`, `requestScreenshot` |
| Устройство | `RF8N90KMN9J` (SM-A315F, `test3`), **API 31** — подходит для B3 (нужен ≥ 30) |
| Установка | `Success`; **Device Owner сохранён**; PID стабилен; **0 FATAL / ANR** |
| Accessibility | был **выключен** (`accessibility_enabled=0`, список пуст) → включён как шаг развёртывания; после включения `capabilities=129` = **128 (`CAN_TAKE_SCREENSHOT`)** + 1 — атрибут `android:canTakeScreenshot="true"` из APK применён |

### 3. Сквозная проверка B3 — пройдена

Логи устройства (новый код работает):
```
Got Push Message, type requestScreenshot
Remote support command: requestScreenshot (artifact 1)
ArtifactUploadWorker scheduled for artifact 1
Artifact uploaded: SCREENSHOT                  ← снимок сделан и выгружен
Directory listing sent: /sdcard/Download (15 entries)
```

Сервер:
| Проверка | Результат |
|---|---|
| Артефакт | `SCREENSHOT`, **`READY`**, 2 059 117 байт, `image/png`, `created_by=admin` |
| SHA-256 | 64 символа; устройство заявило → сервер посчитал сам → **совпало** (иначе запись не стала бы `READY`) |
| Токен выгрузки | **погашен** (`upload_token_hash = NULL`) — одноразовость соблюдена |
| Файл в хранилище | 2 059 117 байт (совпадает с метаданными), каталог `/app/artifacts` |
| Backend-лог | `Artifact declared: id=1 … size=2059117` → `Artifact stored: id=1 … size=2059117` |
| Панель | `GET /api/artifacts/1/content` → `Artifact downloaded: id=1` (JWT-контур работает) |
| `LIST_FILES` | листинг получен (`/sdcard/Download`, 15 записей, `truncated=false`) |
| **Фантомный артефакт от `LIST_FILES`** | **0** — правка `prepareRequest → null` подтверждена на живом контуре |
| Команды | `LIST_FILES` 08:04:13 → листинг 08:04:14 (ответ за 1 с); команда 07:08 (до установки APK) ответа не получила — доказывает, что отвечает **новый** клиент |

### 4. Находки

1. **`versionName` = `5.25` и в APK, и в панели** → автообновление парка через панель
   **не сработает**: `InstallUtils` сравнивает `versionName`
   (`areVersionsEqual(packageInfo.versionName, application.getVersion())`) и снимает
   приложение со списка («versions match → skipping»). Для раскатки на парк нужно
   **поднять `versionName`/`versionCode`**, пересобрать APK, загрузить его в панель
   (`/api/files/upload-apk-info` + `POST /api/applications/{id}/versions`) и привязать
   версию. Сейчас на парк выкачено **только на `test3`** через ADB.
2. **Accessibility-сервис не включался для себя.** Вызов `autoSetAccessibilityPermission`
   в коде **есть** (`ConfigUpdater`, только для aPuppet под `SYSTEM_PRIVILEGES`), но своего
   сервиса он не касается, а `WRITE_SECURE_SETTINGS` не был объявлен. На `test3` сервис был
   включён вручную через `adb`. **Исправлено в §0.0.60** — сервис включается программно.
3. **JWT владельца недоступен** (`admin123` из `DataInitializer` не подошёл — пароль
   изменён). Команды для проверки отправлял владелец из панели; сквозной путь подтверждён
   по логам устройства и записям в БД.

### 5. Что осталось

> ⚠️ **Уточнено 2026-11-18 (§0.0.66): парка устройств НЕТ** — в работе одно тестовое
> устройство, поэтому «раскатка на парк» ниже читается как «выкатка на тестовое устройство»
> (по `adb install -r` или через панель для проверки автообновления).

- **Раскатка:** поднять версию APK (5.25 → 5.26, `versionCode` 14250 → 14260),
  пересобрать, загрузить в панель, привязать к конфигурации — иначе устройства не увидят
  обновление (см. находку 1).
- Выдать `WRITE_SECURE_SETTINGS` на устройстве (один раз при provisioning) —
  **см. §0.0.60**: сервис включается программно, но само разрешение развёртывание выдать
  обязано.

---


## 0.0.58. Выкатка Спринта B на прод + находка с health (2026-11-17)

**Задача (владелец):** «приступай к выкатке».

### Что выкачено

| Компонент | Результат |
|---|---|
| Код | **125 файлов** (36 изменённых + 86 новых + `api-surface.txt` + `build.gradle` + `Dockerfile`) |
| Миграции | **V25, V26, V27, V28 — применены** (`success=true`) |
| Backend | `Started QmdmApplication in 16.8s`, **healthy** |
| Frontend | пересобран, маркеры B2/B3 в бандле (`index-CJU0QmBH.js`) |
| Образы-бэкапы | `qmdm-backend:pre_b3_20261117_104906`, `qmdm-frontend:pre_b3_...` |
| Бэкап файлов | `/home/hmdm/b3deploy_backup_20261117_104906` (41 файл) |
| Диск | 84% → 83% (6.0 ГБ свободно) |

### Ключевые решения по выкатке

| Решение | Почему |
|---|---|
| `docker-compose.yml`, `frontend/nginx.conf`, `application.yml` **не перезаписаны** | Они обслуживают **три домена** (hmdm + `qurity.kz` + `crm.qrity.kz`/helpdesk). Перезапись стёрла бы секции helpdesk/qurity-site и заменила edge-nginx на одно-доменный → упали бы соседние сайты. Проверено: `qurity-web`, `quirty-helpdesk-*` — **Up 3 days**, не перезапускались |
| Точечные патчи (`patch_prod.py`) вместо замены | Идемпотентны, бэкап рядом, проверены на dry-run копиях; после патча — `yaml.safe_load` + `docker compose config -q` |
| `signature-exempt-paths` — **главный патч** | Без него выгрузка артефактов получила бы 401 (бинарное тело не подписать). Проверено end-to-end: exempt-путь дошёл до контроллера (`Unknown upload token`), не-exempt — отбит (`Missing signature`) |
| Применённые миграции V1–V24 **не тронуты** | Flyway-checksum: перезапись сломала бы старт. В манифесте выкатки их нет (проверено) |
| `drift.py` с raw+norm md5 | На проде часть файлов имела CRLF, часть LF: сравнение только по raw давало ложные «36 изменённых» (в т.ч. V18–V21, которые были идентичны). Нормализованное сравнение отделило реальные правки |

### ⚠️ Найденный и устранённый дефект: mail-health ронял весь health

**Симптом:** после выкатки `qmdm-backend` — `unhealthy`, `/actuator/health` = 503.

**Причина (диагностика, не догадка):**
```
MailHealthIndicator.doHealthCheck → JavaMailSenderImpl.testConnection
→ jakarta.mail.AuthenticationFailedException: failed to connect, no password specified?
(location=:587)
```
Патч добавил блок `spring.mail.*` с пустым хостом (`${QMDM_ALERT_SMTP_HOST:}`). Spring
**создаёт** `JavaMailSender` даже при пустом хосте, а вместе с ним `MailHealthIndicator`,
который на каждом опросе пытается подключиться к SMTP. Соединяться некуда → health DOWN,
хотя `db`/`redis`/`rabbit` были **UP**.

**Почему это дефект, а не «надо настроить SMTP»:** e-mail-канал **опционален** — он
включается администратором (`alerts.email.enabled`) и требует доступов из окружения.
«SMTP не настроен» — нормальное состояние (панель показывает «канал не настроен»), а не
сбой контура. Проверка опциональной интеграции не должна ронять общий health.

**Исправление:**
| Слой | Что |
|---|---|
| `application.yml` (источник истины) | `management.health.mail.enabled: false` + пояснение |
| `docker-compose.yml` | `MANAGEMENT_HEALTH_MAIL_ENABLED: "${...:-false}"` — значение перекрывает yml, поэтому фикс применился **без пересборки образа** (47 мин) |
| Безопасность | health продолжает проверять `db`, `redis`, `rabbit`, `diskSpace`, `ping` — реальные зависимости |

### Валидация после выкатки

| Проверка | Результат |
|---|---|
| `/actuator/health` | ✅ **UP** (db, diskSpace, ping, rabbit 3.12.14, redis 7.4.9); `mail-health` ошибок в логах — **0** |
| Flyway | ✅ V25–V28 `true` |
| Новые таблицы | ✅ `geofences`, `geofence_device_state`, `alerts`, `device_artifacts`, `device_file_listings` |
| Новые колонки | ✅ `configurations.log_retention_days/compliance_*`, `devices.compliance_status` |
| `app_settings` | ✅ 5 ключей `alerts.*` + 2 `artifacts.*` |
| Защита панели | ✅ все новые эндпоинты без JWT → **403** |
| HMAC на `/rest/**` | ✅ строгий режим сохранён (**401** без подписи) |
| Exempt-путь артефактов | ✅ дошёл до контроллера (HMAC пропустил) |
| Enrollment | ✅ 403 для неизвестного устройства (не 5xx) |
| SPA-fallback | ✅ `/`, `/devices`, `/geofences`, `/alerts`, `/settings`, `/audit` → 200 |
| `/actuator/info` | ✅ назад отдаётся **SPA-fallback** (text/html, 393 б — как главная), прямой запрос к backend → **403**. Утечки нет |
| Три домена | ✅ по `Host`-заголовку все три → **200**; `nginx -t` успешен; соседние контейнеры Up 3 days |
| Каталог артефактов | ✅ volume `qmdm_artifacts_data` смонтирован, `/app/artifacts` **WRITABLE** |
| Регрессии (`SecurityConfig`, `/rest/**`, `/api/**`) | ✅ diff бэкап↔текущий по `device-logs`/`anyRequest` — **идентичен** |

### Откат

```bash
bash /tmp/b3deploy/rollback.sh 20261117_104906
```
Восстанавливает файлы из бэкапа, удаляет новые файлы (`clean_new.py`), возвращает образы
по тегу `pre_b3_20261117_104906`. Миграции V25–V28 **аддитивны** (новые таблицы/колонки +
ключи настроек) — старый код с ними работает, down-скрипт не нужен.

### Что осталось

1. **Новый APK** (B3.3) — выкатить на парк: без него устройство не отвечает на
   `requestScreenshot`/`listFiles`/`pullFile`. **Затем** сквозная проверка на живом
   устройстве (API ≥ 30): accessibility включён (`canTakeScreenshot`), снимок `READY`,
   `LIST_FILES` без фантомного артефакта, `PULL_FILE` `READY`.
2. **Находка для документов:** `/api/device-logs/levels` фактически требует
   аутентификации (403), хотя в `p0deploy/verify.sh` ожидался 200, а в
   `.clinerules/03-api-contracts.md` (L5) помечен «публичный». Код и документ расходятся —
   правило `SecurityConfig` для `device-logs` отсутствует (уходит в `anyRequest()`),
   но `@PreAuthorize` тоже нет. Не регрессия (идентично до/после), но требует приведения
   документа к коду **или** явного правила — решение владельца.
3. `QMDM_ALERT_SMTP_*`/`QMDM_ALERT_WEBHOOK_URL` — опциональны, задавать только при
   включении каналов в `.env` (сейчас пусты: каналы выключены).

---


## 0.0.57. B3.3 — Android-клиент удалённой поддержки + починка связки (2026-11-16)

**Задача (владелец):** «начинай B3.3» — клиент, который умеет отвечать на команды
`requestScreenshot` / `listFiles` / `pullFile`. Перед реализацией владелец подтвердил
**вариант A**: сначала починить найденные разрывы сервера, затем делать клиент.

### Найденные дефекты интеграции (до правок сценарий был неработоспособен)

| # | Дефект | Как проявлялся |
|---|---|---|
| 1 | `RemoteSupportService.prepareRequest` создавал запись **без** `commandId`, а клиенту `commandId` вообще не передавался (в push только `artifactId`) | `ArtifactService.declare` не находил запись → создавал **вторую**; исходная навсегда оставалась `PENDING` («вечный ожидает устройство») |
| 2 | `LIST_FILES` создавал фантомный артефакт (`resolveKind` → `PULLED_FILE`) | Запись `PENDING`, которую никто не закроет: ответ на перечисление идёт в `device_file_listings`, **не** артефактом |
| 3 | `PushNotificationWorker` схлопывал push по `messageType` (`filteredMessages`) | Две команды одного типа (например, два `pullFile`) → одна терялась, её запись оставалась `PENDING` навсегда |

### Что сделано — сервер (связка)

| Место | Изменение |
|---|---|
| `dto/artifact/ArtifactDeclareRequest.java` | Аддитивное поле **`artifactId`** (`Long`): устройство возвращает им запись, созданную панелью. `commandId` оставлен как legacy-путь |
| `service/ArtifactService.java` | `findPendingByArtifactId(deviceId, artifactId)` — переиспользование записи по `id` **И** `deviceId` (из пути) **И** статусу `PENDING`; `declare` сначала пробует этот путь, затем legacy по `commandId`; `setCommandId` больше не затирает значение |
| `service/RemoteSupportService.java` | `LIST_FILES` → запись **не создаётся** (возврат `null`), путь всё равно валидируется; `buildParameters` не кладёт `null`-`artifactId` |
| `ArtifactServiceTest` / `RemoteSupportServiceTest` | **+7 тестов**: переиспользование записи, чужой `artifactId` игнорируется, `READY` не подменяется, `LIST_FILES` без артефакта (2), параметры, `PULL_FILE` создаёт запись. Итого backend **244 теста, 0 падений** |

### Что сделано — Android-клиент

| Файл | Назначение |
|---|---|
| `util/FileAccessPolicy.java` (**новый**) | Белый список каталогов (совпадает с серверным), запрет `..`, отказ при управляющих символах (не «тихая правка»: исправленный путь — уже **другой** путь), нормализация, `fileNameOf` |
| `pro/service/ScreenshotCapture.java` (**новый**) | `takeScreenshot(displayId, Executor, callback)` (API ≥ 30), PNG в файл, `CountDownLatch` + таймаут 10 с, `HardwareBuffer` освобождается сразу |
| `worker/ArtifactUploadWorker.java` (**новый**) | WorkManager: declare → upload → status, unique work на `artifactId`, primary → secondary, `Result.retry()` на сети, локальная копия удаляется после выгрузки |
| `json/ArtifactDeclareRequest`/`Response`, `ArtifactStatusRequest`, `FileListingRequest` (**новые**) | DTO, синхронные Java-контрактам сервера |
| `server/ServerService.java` | +4 метода (`declare`, `upload`, `sendFileListing`, `reportArtifactStatus`) |
| `server/SignatureInterceptor.java` | Пропуск `/rest/artifacts/upload/` (тело бинарное) |
| `pro/service/CheckForegroundAppAccessibilityService.java` | `getInstance()` — доступ к живому сервису для `takeScreenshot` |
| `json/PushMessage.java` | `TYPE_REQUEST_SCREENSHOT`/`TYPE_LIST_FILES`/`TYPE_PULL_FILE` |
| `worker/PushNotificationProcessor.java` | Обработка трёх новых типов; `scheduleArtifactUpload`, `listFiles` (снимок каталога, обрезка на `MAX_ENTRIES`) |
| `worker/PushNotificationWorker.java` | Дедупликация: схлопывается **только** `configUpdated` |
| `res/xml/accessibility_service_config.xml` | `android:canTakeScreenshot="true"` — без него `takeScreenshot` отклоняется |
| `test/.../FileAccessPolicyTest.java` (**новый**) | 9 тестов: белый список, `..`, относительные/пустые пути, управляющие символы, нормализация, имя файла |


### Ключевые решения (и почему)

| Решение | Обоснование |
|---|---|
| `artifactId` из тела (`Long`), а не `commandId` | Клиент **физически** не знает `commandId`: в push-payload сервер кладёт только `artifactId`. Это единственный идентификатор, который есть у обеих сторон |
| Переиспользование по `id`+`deviceId`+`PENDING` | Идентификатор приходит из публичного контура, его может назвать любой. Номер берётся **из пути** (своё устройство знает только свой секрет подписи). Уже полученный артефакт подменить нельзя |
| `LIST_FILES` без записи артефакта | Ответ идёт снимком каталога; запись `PENDING` никто бы не закрыл |
| Отказ при управляющих символах, а не «вырезание» | После удаления символа получился бы **другой** путь — запросили бы не тот файл, который назвали |
| Проверка пути на клиенте **и** на сервере | Путь приходит через push (из сети): защита в глубину (`04-security-mdm.md` §2) |
| WorkManager для выгрузки, `BackgroundRunner` для `listFiles` | Выгрузку нужно **повторить** после обрыва сети/перезапуска; снимок каталога — однократное действие, результат виден по SSE |
| Схлопывание push только для `configUpdated` | У остальных команд есть своя идентичность (`artifactId`); «оставить одну» = потерять запрос |
| **`SystemUtils.autoSetAccessibilityPermission` не используется** | Перезаписывает `ENABLED_ACCESSIBILITY_SERVICES` целиком и снёс бы уже включённые сервисы. Если сервис не подключён — возвращаем понятную ошибку |
| `takeScreenshot(displayId, Executor, callback)` | Реальная сигнатура API 30+ (не `TAKE_SCREENSHOT_FULLSCREEN`): проверено по `android.jar` через `javap` |

### Валидация

| Проверка | Результат |
|---|---|
| Backend `./gradlew test` | ✅ **244 теста, 0 падений** (было 237 → +7) |
| Android `:app:compileMasterReleaseJavaWithJavac` | ✅ `BUILD SUCCESSFUL` |
| Android `:app:lintMasterRelease` | ✅ `BUILD SUCCESSFUL` (`abortOnError true`, новых проблем нет) |
| Android `:app:testMasterReleaseUnitTest` | ✅ **9 тестов** (`FileAccessPolicyTest`) |
| Android `:app:assembleMasterRelease` | ✅ `BUILD SUCCESSFUL` (APK собран) |

### ⚠️ Важно для выкатки

1. **Требуется новый APK** — без него устройство не ответит на команды B3.
2. **Порядок:** сначала backend (V25–V28 + B3.1/B3.2/B3.4 + правки связки), затем APK.
3. Связка **обратно совместима**: старый APK присылает `commandId` — сервер понимает этот
   путь (legacy-ветка), поэтому обновление парка можно делать постепенно.
4. **Проверить на живом устройстве (API ≥ 30):** accessibility-сервис включён
   (`canTakeScreenshot`), снимок приходит со статусом `READY`, `LIST_FILES` создаёт
   **только** запись каталога (без артефакта), `PULL_FILE` — запись `READY`.

### Дальше

- **Выкатка** V25–V28 + backend + новый APK; сквозная проверка на устройстве.
- **G10** — свой агент удалённого управления (отдельный ADR, после B3).

---


## 0.0.56. B3.4 — панель удалённой поддержки (2026-11-16)

**Задача (владелец):** «сначала B3.4» — панель: кнопки запросов, файловый браузер, список
артефактов, форма настроек. Выкатывается **без нового APK** (клиент ещё не умеет отвечать).

### Что сделано

| Место | Что добавлено |
|---|---|
| `components/artifacts/artifactLabels.ts` (**новый**) | Подписи типов/статусов, `formatBytes`, `shortHash`, `looksLikeAllowedPath` (подсказка UI), `ALLOWED_PATH_PREFIXES`, `MIN_API_LEVEL_FOR_SCREENSHOT` |
| `components/artifacts/ArtifactRow.tsx` (**новый**) | Строка артефакта: статус, автор запроса, короткий SHA-256 (полный — в `title`), скачивание (только `READY`), удаление с инлайн-подтверждением |
| `components/artifacts/FileListingView.tsx` (**новый**) | Таблица каталога: навигация вверх/в подкаталог, выгрузка файла, «обрезано лимитом», «нет доступа» |
| `components/artifacts/RemoteSupportParts.tsx` (**новый**) | `ScreenshotButton`, `PathRequestForm`, `ListingSection`, `ArtifactsSection` — «чистая» разметка |
| `components/artifacts/RemoteSupportPanel.tsx` (**новый**) | Панель целиком: хуки, обработчики, ошибки сервера в toast |
| `api/artifacts.ts` | `useDownloadArtifact` (blob + имя из `Content-Disposition`) |
| `api/events.ts` | Тип `artifact.created` + инвалидация `['artifacts']`/`['file-listings']`/`['audit']` |
| `pages/DeviceDetail.tsx` | Панель в карточке + `canWrite` (не VIEWER) + подписи новых команд в истории |
| `pages/Settings.tsx` + `components/settings/ArtifactSettingsForm.tsx` (**новый**) | Ретеншен (0..365) и предел размера (1..200 МБ) |
| `.clinerules/03-api-contracts.md` | §4.8a — описание панели B3.4 |

### Решения и почему так

| Решение | Обоснование |
|---|---|
| Два блока: «запрос» и «результат» | Устройство может быть offline: после отправки видно `PENDING` («запрос ушёл, ответа нет»), а не бесконечный спиннер. Результат появится по SSE |
| Кнопка снимка блокируется при `apiLevel < 30` **до** отправки | Сервер всё равно вернёт `409`; лучше объяснить сразу (`title`), чем показывать ошибку после нажатия |
| `disableScreenshots` панель **не** проверяет | Это поле конфигурации, а не устройства; панель не должна грузить конфигурацию ради кнопки — сервер вернёт `403` с готовым текстом, он и показывается |
| Путь каталога подсказывается, но не «фильтруется» | Реальный белый список на сервере (`400`); в UI — предупреждение, чтобы не тратить запрос впустую |
| `PULL_FILE` только для читаемых файлов | Путь берётся из записи каталога (пришёл с устройства); заведомо недоступный файл — зря потраченная команда |
| Удаление артефакта с подтверждением | Снимок экрана — приватные данные; удаление необратимо |
| Периодического поллинга нет | SSE `artifact.created` (`declared`/`ready`/`failed`) приходит на каждый шаг |

### Валидация

| Проверка | Результат |
|---|---|
| `npm run typecheck:all` | ✅ чисто |
| `npm run lint` | ✅ без замечаний |
| `npm run build` | ✅ `built in 16.37s` |
| Backend `gradlew test` (после B3.2) | ✅ 237 тестов, 0 падений (B3.4 backend не меняет) |

### Дальше

1. **B3.3** — Android-клиент (**только он требует нового APK**): `takeScreenshot` (API ≥ 30) +
   `android:canTakeScreenshot="true"`, `FileAccessPolicy`, `ArtifactUploadWorker`
   (declare → upload → status), пропуск `/rest/artifacts/upload/` в `SignatureInterceptor`.
   **⚠️ `SystemUtils.autoSetAccessibilityPermission` для своего сервиса не использовать** —
   перезаписывает `ENABLED_ACCESSIBILITY_SERVICES` целиком.
2. **Выкатка V25–V28** — безопасна.

> **Статус функциональности.** Панель и сервер готовы полностью, но **сквозной сценарий пока
> не подтверждён**: устройство со старой сборкой APK не обрабатывает `requestScreenshot` /
> `listFiles` / `pullFile` и не вызывает `declare`. До выката B3.3 кнопки будут ставить
> команду в очередь (`PENDING`) и не получать ответа — это ожидаемое поведение.

---


## 0.0.55. B3.2 — команды удалённой поддержки (2026-11-16)

**Задача (владелец):** «продолжить с B3.2» — типы команд `REQUEST_SCREENSHOT` / `LIST_FILES` /
`PULL_FILE`, push-маппинг и серверные guard'ы. Выкатывается **без нового APK**.

### Что сделано

| Место | Что добавлено |
|---|---|
| `model/Command.java` | `CommandType` += **`REQUEST_SCREENSHOT`**, **`LIST_FILES`**, **`PULL_FILE`** (аддитивно; CHECK-констрейнта на `commands.type` в схеме нет — миграция не требуется) |
| `dto/hmdm/PushMessage.java` | Константы `TYPE_REQUEST_SCREENSHOT = "requestScreenshot"`, `TYPE_LIST_FILES = "listFiles"`, `TYPE_PULL_FILE = "pullFile"` |
| `service/DeviceService.java` | `toPushMessage`: ветки новых типов + `buildArtifactPayload(...)` — payload `{artifactId, path?}` (значения экранируются) |
| `service/RemoteSupportService.java` (**новый**) | `prepareRequest(...)`: guard'ы + создание записи артефакта `PENDING` с `createdBy`; `buildParameters(...)` (параметры формирует сервер); `isRemoteSupportCommand(...)`; `isAllowedDevicePath(...)` |
| `controller/DeviceController.java` | `sendCommand`: ветка удалённой поддержки — RBAC (VIEWER **403**), вызов `prepareRequest` до отправки, аудит `REMOTE_SUPPORT`/`ARTIFACT` (`details`: `type`, `by`) |
| `.clinerules/03-api-contracts.md` | `CommandType` + таблица команд B3.2 (push-типы, параметры, guard'ы) |
| `frontend/src/types/index.ts` | `CommandType` += `'REQUEST_SCREENSHOT' \| 'LIST_FILES' \| 'PULL_FILE'` (синхронно с Java-контрактом) |
| `service/RemoteSupportServiceTest.java` (**новый, 13**) | 409 при API<30 и неизвестном API, 403 при `disableScreenshots`, разрешение на API 30 + сохранение автора, 400 при `..`/вне списка/относительном/пустом пути, нормализация, распознавание команд, белый список, состав параметров, 404 |

### Guard'ы (суть B3.2)

| Проверка | Код | Почему именно так |
|---|---|---|
| `apiLevel ≥ 30` для `REQUEST_SCREENSHOT` | **409** | Тихий снимок есть только с Android 11 (`takeScreenshot`). Честный отказ лучше команды, которая заведомо не выполнится; `409 Conflict` — состояние устройства не позволяет операцию |
| `disableScreenshots = true` в конфигурации | **403** | Это **запрет администратора MDM**, и он не должен обходиться из панели — иначе владелец устройства не может доверять настройке |
| Роль **VIEWER** для `REQUEST_SCREENSHOT` | **403** | Снимок экрана — доступ к содержимому рабочего места. Даже при выданном `command:send` роль «только чтение» его не получает (наименьшие привилегии) |
| Путь: абсолютный, без `..`, в белом списке | **400** | Иначе выгрузка файла превращается в чтение любых данных устройства по запросу из сети |

**Белый список каталогов** (`ALLOWED_PATH_PREFIXES`): `/sdcard/`, `/storage/emulated/0/`,
`/storage/self/primary/`, `/mnt/sdcard/`, `/data/local/tmp/`. Список **явный**: перечислять
запрещённые каталоги бессмысленно — их всегда больше (принцип «по умолчанию запрещено»).

**Почему команды, а не сразу артефакт.** Устройство не знает, что от него хотят: команда
доставляет запрос (с `artifactId`), и уже по ней клиент делает `declare` → `upload` → `status`.
Параметры формирует **сервер** — значения из тела запроса не переносятся как есть, иначе клиент
подсунул бы путь в обход белого списка.

### Валидация

| Проверка | Результат |
|---|---|
| Backend `./gradlew compileJava` | ✅ `BUILD SUCCESSFUL` |
| Backend `./gradlew test` | ✅ **237 тестов, 0 падений** (было 224 → +13) |
| Contract Guard | ✅ без изменений (B3.2 не добавляет маршрутов — меняется тело команды) |

### Дальше

1. **B3.3** — Android-клиент (требует нового APK): `takeScreenshot` (API ≥ 30) в
   `CheckForegroundAppAccessibilityService` (+ `android:canTakeScreenshot="true"`),
   `FileAccessPolicy`, `ArtifactUploadWorker` (declare → upload → status),
   пропуск `/rest/artifacts/upload/` в `SignatureInterceptor`.
   **⚠️ `SystemUtils.autoSetAccessibilityPermission` для своего сервиса не использовать** —
   он перезаписывает `ENABLED_ACCESSIBILITY_SERVICES` целиком и снёс бы включённые сервисы.
2. **B3.4** — панель: кнопки «Снимок экрана»/«Файлы», дизейбл по `apiLevel`, вкладка «Артефакты»,
   файловый браузер, форма настроек.
3. **Выкатка V25–V28** — безопасна; B3.2 меняет только поведение новых типов команд.

---


## 0.0.54. B3.1 — артефакты удалённой поддержки: серверная часть (2026-11-16)

**Задача (владелец):** Спринт B, пункт **B3 (remote support)** — «пишем свой агент на новых
технологиях; G10 после B3; скриншот ограничиваем API ≥ 30». Реализован первый шаг **B3.1**
(серверная часть), выкатываемый на прод **без нового APK**.

### Решения владельца (зафиксированы)

| # | Решение | Следствие в коде |
|---|---|---|
| 1 | **G10 — свой агент**, aPuppet-код не копируем | aPuppet от Headwind (наш upstream) изучен, но LICENSE в архиве отсутствует, `github.com/h-mdm/apuppet-android` → 404, `apuppet.org` → Perforce Puppet. Хуки в нашем лаунчере есть (`Const.APUPPET_PACKAGE_NAME`, авто-выдача accessibility/overlay в `ConfigUpdater`), но правовой базы для копирования нет — пишем сами, **после B3** |
| 2 | **G10 после приёмки B3** | Не смешиваем вехи; B3 даёт быструю ценность и не блокируется лицензией |
| 3 | **Скриншот только API ≥ 30** | `AccessibilityService.takeScreenshot()` — тихо, без диалога согласия (пригодно для киоска). Ветка `MediaProjection` (API 24–29, требует человека у экрана) **не делается**. Guard `apiLevel ≥ 30` будет в B3.2 (`Device.apiLevel`) и в UI |
| 4 | **`disableScreenshots = true` → блокировать** | Политика конфигурации не должна становиться фикцией: админ MDM, запретивший снимки экрана, не может их запрашивать. Guard в B3.2 |
| 5 | **Ретеншен артефактов 7 дней** | `app_settings.artifacts.retention.days = 7` (настраивается в UI, `0` = не удалять) |
| 6 | Хранение **вариант A′** | Отдельный каталог `/app/artifacts` + volume `artifacts_data`, раздача только `GET /api/artifacts/{id}/content` под JWT, за интерфейсом `ArtifactStorage` |

### Что сделано (B3.1)

| Место | Что добавлено |
|---|---|
| `db/migration/V28__create_device_artifacts.sql` (**новый**) | `device_artifacts` (id, device_id, kind, status, storage_key, original_name, mime, size_bytes, sha256, upload_token_hash, token_expires_at, command_id, created_by, error_message, created_at, uploaded_at + 5 индексов), `device_file_listings` (path, entries JSONB, truncated, command_id), 2 ключа `app_settings` (`artifacts.retention.days=7`, `artifacts.max.file.mb=25`) через `ON CONFLICT DO NOTHING` |
| `model/DeviceArtifact`, `model/DeviceFileListing` (+`FileEntry`), `repository/DeviceArtifactRepository`, `repository/DeviceFileListingRepository` (**новые**) | Сущности и доступ; `findByUploadTokenHash`, `findByStatusAndCreatedAtBefore`, `findFirstByDeviceIdAndCommandIdAndStatusOrderByIdDesc`, каскады `deleteByDeviceId` |
| `dto/artifact/*` (7 классов), `dto/settings/ArtifactSettingsDto` (**новые**) | `ArtifactDeclareRequest/Response`, `ArtifactStatusRequest`, `FileEntryDto`, `FileListingRequest` (+`MAX_ENTRIES=2000`), `DeviceArtifactDto`, `DeviceFileListingDto` |
| `service/artifact/ArtifactStorage`, `LocalArtifactStorage`, `ArtifactUploadTokenService` (**новые**) | Интерфейс хранилища; локальная реализация с **двойной** защитой от traversal (regex ключа + проверка принадлежности корню) и атомарной записью через temp-файл; токены: `SecureRandom` 32 байта, хранение только SHA-256, сверка `MessageDigest.isEqual` |
| `service/ArtifactService`, `service/ArtifactSettingsService`, `service/DeviceFileService` (**новые**) | Заявка → токен; приём содержимого со **стриминговым SHA-256** (расхождение → файл не сохраняется); отчёт о сбое с проверкой принадлежности устройства; санитизация имён/MIME; настройки из `app_settings`; очистка и валидация листингов |
| `controller/hmdm/HmdmPublicApiController` | **R13** `POST /rest/artifacts/declare/{number}`, **R14** `POST /rest/artifacts/upload/{token}` (читает тело как поток, не как строку) |
| `controller/hmdm/DeviceFileApiController` (**новый**) | **R15** `PUT /rest/plugins/devicefiles/list/{number}`, **R16** `POST /rest/plugins/devicefiles/artifact/{number}/status` |
| `controller/ArtifactController` (**новый**) | **AR1** `GET /api/devices/{deviceId}/artifacts`, **AR2** `.../file-listings`, **AR3** `GET /api/artifacts/{id}/content` (стрим, `no-store`+`nosniff`+`attachment`), **AR4** `DELETE /api/artifacts/{id}` |
| `controller/SettingsController` | **S5/S6** `GET`/`PUT /api/settings/artifacts` (PUT — только ADMIN + аудит) |
| `security/HmacSignatureFilter` | Исключения проверяются **до** чтения тела: путь выгрузки бинарный |
| `job/ArtifactRetentionJob` (**новый**) | 05:30 UTC: удаляет `READY`/`FAILED` старше срока (`PENDING` **не** трогает), снимки каталогов — по своему сроку; аудит `DELETE`/`ARTIFACT` только при факте |
| `service/AuditService`, `event/DomainEvent` + `DomainEventPublisher` | `ENTITY_ARTIFACT`, `ACTION_REMOTE_SUPPORT`; `ARTIFACT_CREATED` + хелпер `artifactCreated(...)` (аудитория ADMIN/OPERATOR) |
| `resources/application.yml`, `Dockerfile`, `docker-compose.yml`, `frontend/qmdm_routes.conf`, `.env.example` | `qmdm.artifacts.*`, exempt-путь `/rest/artifacts/upload/**`, каталог `/app/artifacts` + volume `artifacts_data`, nginx-`location ^~ /rest/artifacts/upload/` (`proxy_request_buffering off`, `client_max_body_size 50M`) |
| `frontend/src/types/index.ts`, `api/artifacts.ts` (**новый**) | TS-типы (`DeviceArtifact`, `DeviceFileListing`, `DeviceFileEntry`, `ArtifactSettings`) и хуки (`useDeviceArtifacts`, `useDeviceFileListings`, `useDeleteArtifact`, `useArtifactSettings`, `useUpdateArtifactSettings`) |
| `.clinerules/03-api-contracts.md` | §2.0 exempt-путь, §3 R13–R16, §3.1a DTO артефактов, §4.8a AR1–AR4/S5–S6 + раздел «Безопасность раздачи» |
| Тесты (**новые, 30**) | `LocalArtifactStorageTest` 6 (traversal/абсолютный путь/разделитель), `ArtifactUploadTokenServiceTest` 5, `ArtifactServiceTest` 11 (403/400/лимит/хеш только в БД/401/истёкший токен/несовпадение SHA/READY/чужое устройство), `DeviceFileServiceTest` 9 (пустые пути/управляющие символы/лимит/нормализация) |

### Ключевые решения

1. **Содержимое выгрузки — вне HMAC-проверки, но под одноразовым токеном.** HMAC-подпись
   строится по телу как UTF-8-строке (`CachedBodyHttpServletRequest.getBodyAsString()`),
   поэтому бинарный PNG через неё не проходит. Токен выдаётся на подписанном шаге `declare`,
   одноразовый, TTL 5 мин, в БД — только его SHA-256.
2. **Артефакты — отдельный каталог, не `uploads`.** `/files/**` публичен (`WebConfig`) и отдаёт
   всё содержимое `/app/uploads` без авторизации, поэтому снимки экранов там лежать не могут.
   Зафиксировано в коде, контрактах и тестах.
3. **Путь на диске = серверный UUID.** Ни один символ пользовательского ввода в путь не попадает —
   path traversal невозможен структурно, а не «за счёт фильтрации».
4. **SHA-256 обязателен и проверяется сервером.** Устройство заявляет размер и хеш до выгрузки;
   сервер считает хеш стримом и при расхождении файл **не** сохраняет.
5. **`PENDING` не удаляется ретеншеном.** Иначе срок хранения мог бы уничтожить запрос, на который
   устройство ещё не ответило (например, перезагружалось).
6. **Устройство отчитывается в контуре устройств** (`R16`), а не панельным `ack`: у клиента нет JWT.
   Без этого команда «зависла» бы в статусе `SENT`.

### Валидация

| Проверка | Результат |
|---|---|
| Backend `./gradlew compileJava` | ✅ `BUILD SUCCESSFUL` |
| Backend `./gradlew test` | ✅ **224 теста, 0 падений** (было 194 → +30) |
| Contract Guard | ✅ снимок перегенерирован (`gradlew updateApiSnapshot`), **+10 маршрутов** (R13–R16, AR1–AR4, S5/S6) |
| Frontend `npm run typecheck:all` | ✅ exit 0 |
| Frontend `npm run lint` | ✅ 0 замечаний |
| Frontend `npm run build` | ✅ `built in 5m 29s` |

### Дальше

1. **B3.2** — `CommandType.REQUEST_SCREENSHOT|LIST_FILES|PULL_FILE`, push-маппинг,
   guard `apiLevel ≥ 30` **и** `disableScreenshots != true` (иначе `400`), sensitive-RBAC
   (VIEWER исключён для снимка экрана). Выкатывается без нового APK.
2. **B3.3** — Android: `takeScreenshot` (API ≥ 30) в `CheckForegroundAppAccessibilityService`
   (+`android:canTakeScreenshot="true"`), `FileAccessPolicy` (whitelist каталогов, canonical path,
   запрет `..`, пропуск симлинков), `ArtifactUploadWorker` (declare → upload → status),
   `ServerService`/`SignatureInterceptor` (пропуск пути выгрузки), `Const`/`PushMessage`.
   **⚠️ `SystemUtils.autoSetAccessibilityPermission` для своего сервиса не использовать** —
   он перезаписывает `ENABLED_ACCESSIBILITY_SERVICES` целиком и снёс бы уже включённые сервисы.
3. **B3.4** — панель: вкладка «Артефакты», файловый браузер, дизейбл по `apiLevel`,
   подтверждение, форма настроек.
4. **Выкатка:** миграции **V25–V28** ещё не применялись на проде; V28 выкатывается безопасно
   (новые таблицы + 2 ключа настроек, существующие данные не затрагиваются). `QMDM_ARTIFACTS_*`
   в прод `.env` опциональны — дефолты применимы без них.
5. **G10** — свой агент, отдельный ADR (транспорт и хост/порты).

---



## 0.0.53. B2.5 — геозоны на карте трека устройства (2026-11-16)

**Задача (владелец):** «следующее по плану» → первый пункт из списка «Дальше» §0.0.52 —
показ геозон на карте трека устройства (завершение B2).

### Что сделано

| Место | Что добавлено |
|---|---|
| `utils/geofence.ts` (**новый**) | Чистые функции: `geofenceAppliesToDevice` / `applicableGeofences` (отбор зон **точно по серверной логике**), `geofenceGeometryLabel`, `formatRadius`, `geofenceTooltip` |
| `components/map/LocationMap.tsx` | Проп `zones: GeofenceOverlay[]`; отдельная Leaflet-**панель** `geofencePane` (z-index 350 — под треком), штриховой янтарный стиль, подсказки на контурах |
| `components/map/DeviceTrackPanel.tsx` | Проп `scope` (группа/конфигурация устройства); запрос зон через `useGeofences` (общий кэш React Query), чекбокс «Показывать геозоны устройства (N)», легенда под картой, пояснение при отсутствии применимых зон |
| `pages/DeviceDetail.tsx` | Передача `scope={{ groupId, configurationId }}` в `DeviceTrackPanel` |
| `pages/Geofences.tsx` | Кнопка-ссылка «Оповещения по этой зоне» → `/alerts?geofenceId=...` (доступна всем ролям — это чтение); колонка «Действия» теперь всегда (было: только для пишущих) |
| `pages/Alerts.tsx` | Чтение `?geofenceId=` из URL как предустановленного фильтра + guard в рендере для смены зоны без перемонтирования (паттерн `Devices.tsx`) |

### Ключевые решения

1. **Показываются только ПРИМЕНИМЫЕ зоны.** Логика отбора зеркалит серверную
   (`GeofenceService.findApplicable`): `enabled` И (`groupId` пуст ИЛИ = группе устройства)
   И (`configurationId` пуст ИЛИ = конфигурации). Показать «зону вообще» рядом с треком
   означало бы: администратор увидит зону вокруг устройства, по которой оповещений не
   будет, и решит, что мониторинг сломан. Для случая «зон нет» в UI есть явное пояснение.
2. **Leaflet: `pane` у `LayerGroup` не наследуется дочерними слоями.** Это неочевидное
   свойство библиотеки (группа лишь переадресует `addLayer`), из-за которого заливка зоны
   перекрыла бы линию трека. Поэтому панель задаётся **каждому контуру** (`ZONE_STYLE.pane`),
   а сама панель создаётся лениво (`ensureZonePane`) — безопасно при пересоздании карты.
3. **Зоны — справочный слой, а не помеха треку.** Отдельный стиль (штриховая линия,
   `fillOpacity: 0.08`) вместо стиля редактора геозон (сплошной индиго): трек остаётся
   главным объектом карты. Есть переключатель видимости — при плотном парке контуры
   мешают разглядывать маршрут.
4. **Deep-link вместо «поиска глазами».** Из таблицы геозон открывается журнал,
   отфильтрованный по конкретной зоне; повторный переход на другую зону обновляет фильтр
   без перезагрузки страницы (guard в рендере, а не `useEffect` — правило
   `react-hooks/set-state-in-effect` из `progress.md` § Sprint 4).

### Валидация

| Проверка | Результат |
|---|---|
| Frontend `npm run typecheck:all` | ✅ exit 0 |
| Frontend `npm run lint` | ✅ 0 замечаний |
| Frontend `npm run build` | ✅ `built in 11.55s` |
| Backend `./gradlew test` | ✅ **194 теста, 0 падений** (изменений в backend не было — регрессия не внесена) |
| Contract Guard | без изменений (новых маршрутов нет) |

### Дальше

1. **B3** — remote support (`REQUEST_SCREENSHOT` / `LIST_FILES` / `PULL_FILE`, whitelist директорий,
   защита от path traversal) — пункт 3 плана `competitive-analysis.md` §5.
2. **Выкатка на прод** — миграции **V25/V26/V27** ещё не применялись; для V27 нужны env
   при включении внешних каналов (`QMDM_ALERT_WEBHOOK_URL`, `QMDM_ALERT_SMTP_*`).
3. **G13** — аналитика таймсерий устройств.

---

## 0.0.52. Спринт B (P1): геозоны и оповещения — B2 (2026-11-16)

**Задача (владелец):** реализовать B2 по плану `competitive-analysis.md` §5 — geo-fencing
и оповещения с каналами **UI + webhook + email** (решение владельца от §0.0.51).

### Что сделано

| Слой | Содержимое | Статус |
|---|---|---|
| **БД** | Миграция **V27** (`geofences`, `geofence_device_state`, `alerts` + 5 ключей `app_settings` для флагов/получателей/ретеншена) | ✅ |
| **Модель** | `Geofence` (CIRCLE: центр+радиус / POLYGON: JSONB-вершины), `GeofenceDeviceState` (последнее «внутри/снаружи»), `Alert` (журнал) | ✅ |
| **DTO** | `GeofenceDto`/`GeofencePoint`, `AlertDto`/`AlertFilter`, `AlertSettingsDto` (только несекретные поля + признаки настройки каналов) | ✅ |
| **Сервисы** | `GeofenceEvaluator` (чистая геометрия: хаверсин + ray casting), `GeofenceService` (CRUD+валидация), `AlertService` (журнал/подтверждение/подсчёт), `AlertSettingsService` (настройки из `app_settings`), `AlertChannelService` (webhook/e-mail), `GeofenceMonitorService` (оценка точки → переход → оповещение) | ✅ |
| **REST** | `GeofenceController` (`/api/geofences`, CRUD + аудит), `AlertController` (`/api/alerts`, журнал/счётчик/подтверждение), `SettingsController` (+`/api/settings/alerts` GET/PUT) | ✅ |
| **Джобы** | `GeofenceMonitorJob` (каждые 15 мин — страховка по последней точке), `AlertRetentionJob` (05:00, аудит `DELETE`/`ALERT`) | ✅ |
| **Интеграция** | `LocationService` — каждая сохранённая точка оценивается по зонам устройства | ✅ |
| **SSE** | Новый тип `alert.created` (`DomainEvent` + `DomainEventPublisher.alertCreated`), виден всем ролям | ✅ |
| **UI** | Страница `/geofences` (таблица + форма + карта-редактор Leaflet), страница `/alerts` (журнал с фильтрами/пагинацией/подтверждением), форма настроек оповещений в `/settings`, пункты меню + бейдж неподтверждённых, событие `alert.created` в `api/events.ts` | ✅ |

### Ключевые решения

1. **Оповещение — на ПЕРЕХОД, а не на состояние.** `geofence_device_state` хранит последнее
   «внутри/снаружи»; первое измерение по зоне только запоминает состояние и **не** создаёт
   оповещение (иначе устройство в зоне «шумело» бы на каждой выгрузке) — `firstMeasurementStoresStateWithoutAlert`.
2. **Внешние каналы — только после коммита.** `AlertService.create` регистрирует отправку
   через `TransactionSynchronizationManager.afterCommit` (как `DomainEventPublisher`), чтобы
   получатель не узнал об оповещении, которое затем откатится. Ошибка доставки не роняет
   приём координат (`log.warn`).
3. **Секреты каналов — только из окружения.** Адрес webhook (`QMDM_ALERT_WEBHOOK_URL`) и
   SMTP (`QMDM_ALERT_SMTP_*`) в БД не попадают: webhook URL обычно содержит токен, SMTP-пароль —
   прямой секрет (`04-security-mdm.md` §4). Панели отдаются лишь признаки
   `webhookConfigured`/`emailConfigured`; в БД — флаги включения, получатели и срок хранения.
4. **Границы зон валидируются дважды:** Bean Validation (диапазоны координат/радиуса/вершин)
   + `GeofenceService` (полнота набора полей под тип зоны, отсутствие «мусора» от прежнего типа).
   Смена границы сбрасывает состояние «внутри/снаружи» — иначе первая точка дала бы ложный переход.
5. **Удаление зоны не удаляет оповещения:** журнал событий безопасности переживает удаление
   правила, которое его породило (`04-security-mdm.md` §7 — восстановимость).
6. **Верхние лимиты:** пачка/страница ≤ 500, вершины полигона ≤ 100, радиус 10…100 000 м,
   получателей ≤ 50 — защита от DoS и «залива» БД (`02-server-backend.md` §2).

### Валидация

| Проверка | Результат |
|---|---|
| Backend `./gradlew test` | **194 теста, 0 падений** (было 161; +33: `GeofenceEvaluatorTest` 14, `GeofenceMonitorServiceTest` 11, `AlertSettingsServiceTest` 8) |
| Backend `compileJava` | ✅ |
| Frontend `tsc --noEmit -p tsconfig.app.json` | ✅ exit 0 |
| Frontend `npx eslint .` | ✅ 0 замечаний |
| Frontend `npm run build` | ✅ `3378 modules transformed` |
| Contract Guard | снимок перегенерирован (`updateApiSnapshot`): +8 маршрутов (`/api/geofences/**`, `/api/alerts/**`, `/api/settings/alerts`) |

### Дальше

1. **B2.5** — добор оставшихся улучшений UI (подсветка зон на карте трека устройства).
2. **Выкатка на прод** — миграции **V25/V26/V27** ещё не применялись на боевом контуре;
   для V27 нужны новые env при включении внешних каналов (`QMDM_ALERT_WEBHOOK_URL`, SMTP).
3. **B3** — remote support (`REQUEST_SCREENSHOT` / `LIST_FILES` / `PULL_FILE`).
4. **G13** — аналитика таймсерий устройств.

---

## 0.0.51. Спринт B (P1): compliance-политики, Contract Guard, ретеншен логов (2026-11-16)

**Задача (владелец):** реализовать Спринт B по плану `competitive-analysis.md` §5.
Владелец ответил на два проектных вопроса: алёрты — **UI + webhook + email**;
версионирование API — **B5′ = фиксация формы контракта + правило эволюции + удаление
мёртвых `permitAll()`** (полное `/api/v1/**` отклонено, ADR-003).

### Статус подэтапов

| Подэтап | Содержание | Статус |
|---|---|---|
| **B5′.1** | Contract Guard: `ApiSurfaceSnapshotTest` + снимок `backend/api/api-surface.txt` (**82 маршрута**), Gradle-задача `updateApiSnapshot` | ✅ готово |
| **B5′.2** | `.clinerules/03-api-contracts.md`: §6-чеклист, §7 (Guard / правило эволюции / политика `permitAll`) | ✅ готово |
| **B5′.3** | Удалены мёртвые `permitAll()` (`/api/hmdm/v1/device/register`, `/api/test/**`); фикс опечатки `owt2`→`OAuth2` | ✅ готово |
| **B5′.4** | Версия сборки в `/actuator/info` (build-info) + `BuildInfoContractTest` (4 теста) | ✅ готово |
| **B4** | Ретеншен `device_log`: миграция **V25** (`configurations.log_retention_days` = 30, индекс `idx_dlog_received_at`), `DeviceLogRetentionJob` (04:30, аудит `DELETE`/`DEVICE_LOG` scope `retention`), поле в форме конфигурации, `DeviceLogRetentionJobTest` (8 тестов) | ✅ готово |
| **B1.1** | Compliance-политики: миграция **V26**, `ComplianceEvaluator` (7 кодов нарушений, чистая логика), `ComplianceService`, `ComplianceEvaluationJob` (ежечасно), интеграция в приём detailed info / enrollment / смену конфигурации, фильтр `?compliance=`, отчёт `GET /api/reports/compliance`, UI (колонка «Соответствие», фильтр, чип, карточка в форме конфигурации), `ComplianceEvaluatorTest` | ✅ готово |
| **B2** (геозоны+алёрты), **B3** (remote support), **G13** (аналитика) | следующие пункты плана | ⏳ не начато |

### B5′.4 — версия сборки в `/actuator/info` (детали)

| Что | Где |
|---|---|
| `META-INF/build-info.properties` | Gradle `springBoot { buildInfo() }` (`backend/build.gradle`) → задача `bootBuildInfo` → упаковка в `bootJar` |
| Содержимое | `build.version=1.0.0-SNAPSHOT`, `build.artifact=qmdm-backend`, `build.group=com.qmdm`, `build.name`, `build.time` |
| Раскрытие ответа | `management.info.defaults.enabled: false` + `management.info.build.enabled: true` (`application.yml`): отдаётся **только** build-info, без `env`/`git`/`java`/`os` |
| Защита от отката | `BuildInfoContractTest` (4 теста) — ресурс есть, версия = `version` из `build.gradle`, ключи без `secret`/`password`/`token`, состав contributor'ов зафиксирован (`defaults.enabled: false`) |
| Доступ | `/actuator/info` **не** в `permitAll()` (только `health/**`) → нужна аутентификация; nginx `/actuator/**` не проксирует → только изнутри сети |

> **Негативные проверки выполнены (обе):** с закомментированным `buildInfo()` тест падает
> (3 из 3 «ресурсных»); со снятым `management.info.defaults.enabled: false` падает тест
> состава contributor'ов — откат защиты не проходит незаметно. Ограничение
> (инкрементальная сборка может сохранить старый файл в `build/`) задокументировано
> в javadoc теста и `.clinerules/03-api-contracts.md` §7.6.

### B1.1 — UI (завершение)

| Место | Что добавлено |
|---|---|
| `components/DevicesTable.tsx` | Компонент `ComplianceBadge` (Соответствует / Нарушение / Неизвестно; `—` если политика не применяется) + колонка «Соответствие» + расшифровка кодов нарушений в `title` |
| `pages/Devices.tsx` | Селект-фильтр «Соответствие политике» (`VIOLATION`/`OK`/`UNKNOWN`), чип активного фильтра, учёт в `hasActiveFilters`/`resetAllFilters`, передача `compliance` в таблицу |
| `api/devices.ts` | `useDevices` принимает `compliance` (параметр `?compliance=`), входит в `queryKey` |
| `pages/Reports.tsx` + `types/index.ts` | Новый отчёт «Соответствие политике» (`ReportKind = 'compliance'`) → `GET /api/reports/compliance` |

> Ключевое UX-решение: `complianceStatus = null` (политика не применяется) показывается
> **прочерком**, а не «Соответствует» — отсутствие проверки не должно выглядеть как её успех.

### Валидация

| Проверка | Результат |
|---|---|
| Backend `./gradlew test --rerun-tasks` | **161 тест, 0 падений** (было 157; +4 `BuildInfoContractTest`) |
| Backend `compileJava` / `bootJar` | ✅ (`bootBuildInfo` в графе сборки) |
| Frontend `npm run typecheck:all` | ✅ exit 0 |
| Frontend `npm run lint` | ✅ exit 0 (0 замечаний) |
| Frontend `npm run build` | ✅ `built in 29.54s` |
| Contract Guard | снимок **82 маршрута**; осознанное изменение `ReportController` → перегенерация снимка |

### Дальше

1. **B2** — геозоны + алёрты (UI + webhook + email по решению владельца).
2. **B3** — remote support (`REQUEST_SCREENSHOT` / `LIST_FILES` / `PULL_FILE`, whitelist директорий).
3. **G13** — аналитика таймсерий устройств.
4. **Выкатка на прод** — миграции **V25/V26** ещё не применялись на боевом контуре;
   процедура — `temp/p0deploy/` (по команде владельца).

> **Секреты:** webhook/email (B2) должны брать креды только из окружения
> (`04-security-mdm.md` §4); в `build-info.properties` секретов нет.

---

## 0.0.50. Выкатка P0-доработок на прод (2026-11-16)

**Задача (владелец):** «выкати на прод» (P0-доработки из §0.0.49).

### Что выкачено

| Слой | Файлов | Содержимое |
|---|---|---|
| Backend main | 7 | `AuditService` (+6 констант), `ApplicationVersionController`, `FileUploadController`, `DeviceLogController`, `ReportController` (аудит), `ReportService` + `DeviceLogService` (`exportForReport`, `MAX_EXPORT_ROWS`) |
| Backend test | 7 | `AuditServiceTest`, `ReportServiceTest`, `CsvReportTest` (новые) + `GlobalExceptionHandlerTest`, `AppSettingsServiceTest`, `LocationServiceTest`, `UserServiceTest` (закрытие накопленного дрейфа) |
| Frontend | 1 | `pages/Audit.tsx` (подписи/цвета новых действий, 6 новых типов объектов в фильтре) |
| **Итого** | **15** | миграций **нет** (схема не менялась; последняя — V24) |

### Процедура (прод — НЕ git-репозиторий)

Скрипты: `temp/p0deploy/` — `stage.py` (LF-нормализация + md5-манифест), `driftcheck.py`,
`upload.py` (tar.gz по ssh stdin + `sed -i 's/\r$//'` для скриптов), `apply.sh`, `verify.sh`,
`check2.sh`, `final.sh`, `manifest_prod.sh`, `rollback.sh`.

Цикл `apply.sh`: бэкап существующих файлов → запись → **`md5sum -c` по манифесту** →
safety-теги образов → `docker compose build --print` + `buildx bake --allow=network.host`
(в неинтерактивном ssh иначе интерактивный запрос) → `up -d --no-deps backend frontend` →
ожидание `healthy` → проверки классов в jar и констант.

### Результат

| Артефакт | Значение |
|---|---|
| СТАМП | `20261116_142342` |
| Бэкап | `/home/hmdm/p0audit_backup_20261116_142342` (8 существующих файлов) |
| Safety-теги | `qmdm-backend:pre_p0audit_20261116_142342`, `qmdm-frontend:pre_p0audit_20261116_142342` |
| md5-сверка | **15/15 OK** (дрейф до выкатки — только наши 8 правок: `+12..+37` строк каждая) |
| Сборка | `bake exit=0` |
| Контейнеры | backend `healthy`, `RestartCount=0`; frontend `Up`; пересозданы 14:39–14:40 |
| Бэкап-инвентарь | `frontend/nginx.conf`, `docker-compose.yml`, `frontend/Dockerfile` — **не тронуты** (mtime прежние) |

### Проверки на проде

| Проверка | Результат |
|---|---|
| Классы в jar | `ReportController.class` 6577 B, `FileUploadController.class` 10429 B, `DeviceLogController.class` 5523 B, `ApplicationVersionController.class` 5492 B, `AuditService.class` 12966 B |
| Константы в `AuditService.class` | найдены `APPLICATION_VERSION`, `DEVICE_LOG`, `EXPORT`, `FILE`, `REPORT`, `UPLOAD` |
| `exportForReport` в `DeviceLogService.class` | ✅ присутствует |
| Бандл фронтенда | `assets/index-CKUbAs-U.js`, 1 283 714 B; маркеры `Выгрузка отчёта`, `Загрузка файла`, `Версия приложения`, `Логи устройства`, `api/settings/map`, `locations/track` — по 1 вхождению |
| `/api/**` без JWT | `403` (audit, reports/inventory, reports/audit, settings/map, device-logs) |
| Контур устройств (регрессия) | `GET /rest/public/sync/configuration/test3` → **200** `{"status":"OK",...}` |
| `locations/track` без JWT (регрессия D16) | `403` |
| Flyway | последняя `24|true` (схема не менялась) |
| Утечка секретов в `audit_log.details` | **0** (`password|passwd|token|secret|bearer`) |
| Ошибки старта backend | **0** |
| Тестовое дерево на проде | 18 файлов (`src/test/**`) — соответствует репозиторию |

### Приёмка владельцем — ✅ подтверждено (2026-11-16)

Сценарии проверены **вручную на проде** владельцем — **всё работает**:

| # | Сценарий | Результат |
|---|---|---|
| 1 | Отчёты → «Инвентаризация» → Скачать CSV | ✅ файл корректно открывается в Excel (BOM + `;`) |
| 2 | Журнал аудита → фильтр «Выгрузка отчёта» | ✅ запись `EXPORT` / «Отчёт» с логином администратора |
| 3 | Админ-панель → загрузка APK | ✅ запись `UPLOAD` / «Файл» |
| 4 | Логи → очистка | ✅ запись `DELETE` / «Логи устройства» |

Все заявленные P0-доработки (аудит распространения кода и выгрузок + фикс лимита 500 строк
в сводке логов) **подтверждены живыми данными на боевом контуре**.

> Автоматическая JWT-проверка скриптом (`temp/p0deploy/func.sh`, только GET-операции) не
> выполнялась из-за отсутствия пароля администратора в окружении — это **не блокер**:
> тот же результат получен владельцем в UI. Пароли/JWT по-прежнему не хранятся в
> скриптах и не печатаются (`04-security-mdm.md` §1.2). Опасные операции не отправлялись (§3).

### Откат

```bash
bash /tmp/p0deploy/rollback.sh 20261116_142342
```
(восстанавливает 8 файлов из бэкапа + возвращает образы по safety-тегу; на прод не запускался —
не потребовался).

---

## 0.0.49. P0-доработки: аудит загрузок/выгрузок, тесты аудита и отчётов, фикс лимита отчёта (2026-11-16)

**Задача (владелец):** закрыть «хвосты» P0 — «все, шаги 1–5»: правки устаревшей
документации, тесты `AuditService`/`ReportService`, покрытие аудитом изменяющих
эндпоинтов, реализация выгрузок отчётов.

### Что было не так

| # | Проблема | Последствие |
|---|---|---|
| 1 | Часть изменяющих операций панели **не писалась в аудит** | Распространение APK на парк (`ApplicationVersionController`), загрузка/удаление файлов (`FileUploadController`), очистка телеметрии (`DeviceLogController.purge`), выгрузка данных парка (`ReportController` × 4) происходили **бесследно** |
| 2 | Страница `/admin/audit` не знала значений `PASSWORD_RESET`, `USER`, `SETTING` | В журнале отображались «сырые» технические строки вместо подписей; фильтр по объекту их не предлагал |
| 3 | Отчёт «Логи устройства» молча обрезался до **500** строк | `ReportService` передавал `size = MAX_ROWS` (10 000) в `DeviceLogService.search`, где действует кламп панели `size ≤ 500` — заявленный лимит отчёта был недостижим |
| 4 | Устаревшая документация | `progress.md`/`activeContext.md`/`competitive-analysis.md` содержали «геолокация НЕ реализована», «следующий номер V21», «79/99 тестов», техдолг-таблица не знала о №24/№25 |

### Что сделано

**Аудит (`AuditService` — новые константы):**

| Действие | Сущность | Где пишется |
|---|---|---|
| `UPLOAD` | `FILE` | `FileUploadController.uploadFile`, `uploadApk`, `uploadApkInfo` (в `entityId` — **имя файла**, ≤ 160 симв.; `url`/`size`/`subDir` — в `details`) |
| `DELETE` | `FILE` | `FileUploadController.deleteFile` |
| `CREATE`/`UPDATE`/`DELETE` | `APPLICATION_VERSION` | `ApplicationVersionController` (версии APK = распространение кода на парк) |
| `DELETE` | `DEVICE_LOG` | `DeviceLogController.purge` (`scope=all`, `before`, `deleted`) и `purgeDevice` (`entityId=deviceNumber`, `deleted`) |
| `EXPORT` | `REPORT` | `ReportController` × 4 (`inventory`/`commands`/`logs-summary`/`audit`), `entityId` = вид отчёта, в `details` — только параметры выборки |

> Все записи идут через существующий `record(...)` → транзакция `REQUIRES_NEW` + `try/catch`,
> поэтому **сбой аудита не ломает бизнес-операцию**. Секретов в `details` нет
> (`04-security-mdm.md` §7): пароли/токены/подписи не передаются, URL файлов публичные
> (`/files/**` в `permitAll()`).

**Фикс лимита отчёта:** новый `DeviceLogService.exportForReport(DeviceLogFilter)` —
жёсткий предел `MAX_EXPORT_ROWS = 20000` **без** клампа панели; `ReportService.logsSummaryCsv`
переведён на него (параметры фильтра те же → поведение фильтрации не расходится).

**UI:** `frontend/src/pages/Audit.tsx` — добавлены подписи/цвета для `PASSWORD_RESET`,
`UPLOAD`, `EXPORT` и 6 новых типов объектов в фильтр (`USER`, `SETTING`, `FILE`,
`APPLICATION_VERSION`, `DEVICE_LOG`, `REPORT`). TS-типы не менялись (`AuditLogEntry` уже
соответствует Java-DTO).

**Тесты backend: 115 → 135 (0 падений).**

| Новый класс | Тестов | Что проверяет |
|---|---|---|
| `service/AuditServiceTest` | 9 | поля записи, логин/ID из `SecurityContext`, IP из `X-Forwarded-For`/`remoteAddr`/`null` вне HTTP, **сбой `save` не пробрасывается** и не публикует событие, клампы `search` (page/size/сортировка), кап `export` 10 000 |
| `service/ReportServiceTest` | 7 | BOM/разделитель `;`/CRLF, лимит `MAX_ROWS` (10 001 → 10 000 строк), фильтр периода `commands`, передача лимита `MAX_ROWS` в `exportForReport`, фильтр `receivedAt`, делегирование `auditService.export`, рендер `details` |
| `dto/report/CsvReportTest` | 5 | BOM, удвоение кавычек, `null` → пусто, **нейтрализация формул Excel** (`=`/`+`/`-`/`@`) |

**Документация приведена к факту:** `progress.md` (§1: тесты 135, Flyway V1..V24, след. V25; §4: техдолг №24/№25 закрыт; §5: устаревший пункт про геолокацию закрыт), `techContext.md` (таблица тестов — 18 классов), `competitive-analysis.md` (§1 «Панель», §3 G1, §4 A1 — Leaflet/V24), `activeContext.md` (§3 — снят устаревший пункт, «следующий номер V25»), `.clinerules/03-api-contracts.md` (§4.4/§4.4a/§4.4b/§4.5 — новые значения аудита).

### Валидация

| Проверка | Результат |
|---|---|
| `.\gradlew.bat compileJava` | ✅ EXIT=0 |
| `.\gradlew.bat test` | ✅ **135 тестов, 0 падений** (BUILD SUCCESSFUL) |
| `npm run typecheck:all` | ✅ EXIT=0 (0 ошибок TS) |
| `npm run lint` | ✅ EXIT=0 (0 замечаний ESLint) |
| `npm run build` | ✅ EXIT=0 (`vite build`, 3368 модулей) |

### Что НЕ сделано (осознанно)

- **~~На прод не выкачено~~ → выкачено и принято 2026-11-16** (§0.0.50): прод-контур работает,
  приёмка владельцем — все 4 сценария ✅.
- Ретеншен журнала аудита (рост `audit_log` от новых записей `EXPORT`) — не блокер,
  остаётся в roadmap.

---

## 0.0.48. Настройки панели в UI: источник карты задаётся в рантайме + выкатка на прод (2026-11-16)

**Задача (владелец):** «`MAP_TILES_URL` должен меняться в UI. По умолчанию поставь внешний
Tileserver. И выкати на прод».

### Что было не так

Источник тайлов задавался на **сборке** frontend: `VITE_MAP_TILES_URL` (build-arg
`frontend/Dockerfile` + `docker-compose.yml`) инлайнится Vite в бандл. Смена URL карты
требовала пересборки контейнера. Плюс по умолчанию стоял `https://maps.qrity.kz` —
**внутренний** адрес (10.79.1.196), который не резолвится снаружи, т.е. у внешних
пользователей панели карта не загружалась бы вовсе.

### Решение: runtime-настройка в БД + UI

| Слой | Что |
|---|---|
| Миграция **V24** | `app_settings(key PK, value, description, updated_at)` + три строки с дефолтами (внешний OSM) |
| Модель / репозиторий | `model/AppSetting.java`, `repository/AppSettingRepository.java` |
| DTO | `dto/settings/MapSettingsDto.java` (`tilesUrl`, `maxNativeZoom`, `attribution`) + Bean Validation |
| Сервис | `service/AppSettingsService.java` — чтение/запись, дефолты, валидация шаблона, устойчивость к битым значениям |
| Контроллер | `controller/SettingsController.java` — `GET /api/settings/map` (все роли), `PUT` (только ADMIN + аудит) |
| Безопасность | `SecurityConfig`: GET `/api/settings/**` → все 3 роли; остальное → ADMIN |
| Аудит | `AuditService.ENTITY_SETTING = "SETTING"`, действие `UPDATE` |
| Тесты | `AppSettingsServiceTest` — 8 шт. (дефолт=внешний OSM, приоритет БД, битый зум, валидация схем/подстановок) |

### Хранится ПОЛНЫЙ шаблон URL

Вместо пары «базовый URL + стиль» хранится **шаблон целиком** — так поддерживается любой
источник без правки кода: OSM (`https://tile.openstreetmap.org/{z}/{x}/{y}.png`), свой
TileServer (`https://host/styles/basic/{z}/{x}/{y}.png`), коммерческий провайдер.

### Безопасность (недоверенный ввод)

`validateTileTemplate()`: обязательны `http://`/`https://` (запрет `javascript:`/`data:` —
иначе внедрение схемы в Leaflet), запрет пробелов, обязательны подстановки `{z}`/`{x}`/`{y}`.
Нарушение → `400` с заранее заданным сообщением (без раскрытия деталей). Битое значение
зума в БД → дефолт (раздел карт не ломается). **Секретов в `app_settings` нет** — только
параметры отображения (`04-security-mdm.md` §4).

### Frontend

| Что | Файл |
|---|---|
| Хуки `useMapSettings`, `useUpdateMapSettings`, `useMapTileConfig` | `src/api/settings.ts` |
| Резервная конфигурация + `buildTileServerUrl` | `src/config/map.ts` (список `VITE_MAP_*` убран) |
| Страница «Настройки» (маршрут `/settings` — ранее 404) | `src/pages/Settings.tsx` |
| Форма + пресеты | `src/components/settings/MapSettingsForm.tsx`, `presets.ts` |
| Тип `MapSettings` | `src/types/index.ts` |
| Карта: атрибуция и смена слоя в рантайме | `src/components/map/LocationMap.tsx` (слой пересоздаётся при смене настроек) |
| Панель трека: конфиг с сервера | `src/components/map/DeviceTrackPanel.tsx` |

Дополнительно: в `MainLayout` пункт «Настройки» существовал, но **маршрута не было** —
теперь `/settings` работает.

### Проверки (локально)

| Проверка | Результат |
|---|---|
| `gradlew test` | ✅ **BUILD SUCCESSFUL**, 115 тестов (в т.ч. `AppSettingsServiceTest` 8/8) |
| `npm run typecheck` / `lint` / `build` | ✅ 0 ошибок |

### Выкатка на прод (2026-11-16, `hmdm.qrity.kz`, 192.168.2.100)

Прод — **не git-репозиторий**; файлы доставлены staging-деревом (`/tmp/mapdeploy`, 30 файлов).

| Этап | Детали |
|---|---|
| Drift-check | Скачаны 9 прод-файлов + `package.json`/`lock`; `git diff` подтвердил: различия = **ровно** правки этой задачи (в проде **не было** ни D16, ни настроек). Прод-`nginx.conf`/`docker-compose.yml`/`Dockerfile` отличаются (helpdesk, edge-nginx, `qmdm_routes.conf`) — **не трогались** |
| Lock-анализ | В lock добавлены только `leaflet`, `@types/leaflet` (+3 транзитивных `ajv`-пакета); **изменённых версий — 0** |
| Бэкап / теги | 14 существующих файлов → `/home/hmdm/map_settings_backup_20261116_095240`; теги `qmdm-backend:pre_mapsettings_20261116_095240`, `qmdm-frontend:pre_mapsettings_20261116_095240` |
| Запись + сверка | `tar`-распаковка, `md5sum -c` → **MD5_ALL_OK (30 files)** |
| Сборка | `compose build --print` + `buildx bake --allow=network.host` → **bake exit=0** (локальный `bake` требовал `BUILDX_BAKE_ENTITLEMENTS_FS=0`) |
| Перезапуск | `up -d --no-deps backend frontend`; backend **healthy за ~230 с** |
| Не затронуто | helpdesk / `qurity.kz` — не перезапускались |

**Проверки на проде (read-only):**

| Проверка | Результат |
|---|---|
| Миграция | ✅ `flyway_schema_history`: **V24 `success=true`** |
| Таблица + дефолты | ✅ `app_settings`: `map.tiles.url = https://tile.openstreetmap.org/{z}/{x}/{y}.png`, зум `19`, атрибуция OSM |
| Классы в jar | ✅ `SettingsController.class` (2196 B), `AppSettingsService.class` (8671 B), `DeviceController.class` (29434 B), `V24...sql` (2570 B) |
| Пути в классах | ✅ `/api/settings` + `/map`; `/{deviceId}/locations/track`; `@PreAuthorize`: `hasAnyRole('ADMIN','OPERATOR','VIEWER')` + `hasRole('ADMIN')`; `/api/settings/**` в `SecurityConfig` |
| Бандл (внешний домен) | ✅ `index-D3eqSUL4.js` (1 283 169 B): `api/settings/map`, `tile.openstreetmap.org`, `locations/track` — присутствуют |
| `GET /api/settings/map` без JWT | ✅ **403** |
| D16 трек без JWT | ✅ **403** |
| Регрессия прочих API | ✅ `/api/devices`, `/api/stats/dashboard`, `/api/device-logs` → **403**; `/actuator/health` → **200**; `/rest/**` → **401** (HMAC) |
| Доступность внешнего OSM | ✅ `tile.openstreetmap.org/10/560/358.png` → **200** (и с прод-хоста, и локально) |
| Логи старта | ✅ без критичных ошибок (только `ExpiredJwt` от чужих старых токенов) |

**Итог:** дефолт — **внешний тайлсервер OpenStreetMap** (доступен из интернета);
источник меняется в UI (раздел «Настройки», только ADMIN) **без пересборки**.

**Ограничение:** авторизованная проверка `PUT /api/settings/map` на проде не выполнялась
(пароль администратора не передавался в окружение — не запрашиваем и не храним секреты);
права подтверждены статически по аннотациям в собранном классе + поведением без JWT (403).

---


**Задача (владелец):** подключить развёрнутый TileServer (`https://maps.qrity.kz/`) к разделу
«Геолокация» и показать **трек устройства за выбранный период** (карта + выбор диапазона).

### Backend — новый контракт D16

| Что | Файл |
|---|---|
| Репозиторий: `findByDeviceIdAndTsBetweenOrderByTsAsc(...)`, `countByDeviceIdAndTsBetween(...)` | `repository/DeviceLocationRepository.java` |
| Сервис: `getTrack(deviceId, from, to, maxPoints)` + `downsample(...)`; **удалён мёртвый `getRange`** (фильтровал по `receivedAt`) | `service/LocationService.java` |
| Контроллер: `GET /api/devices/{deviceId}/locations/track` (`device:read`) | `controller/DeviceController.java` |
| Тесты: `LocationServiceTest` (7 шт.) | `src/test/java/com/qmdm/service/LocationServiceTest.java` |

**Ключевые решения:**
- фильтр по **`ts`** (время точки на устройстве) — согласовано с сортировкой D14; `receivedAt` остаётся только для retention;
- валидация недоверенного ввода: `from`/`to` обязательны, `from <= to`, окно ≤ **31 суток** → иначе `400`;
- DoS-защита: `maxPoints` клампится в **[2, 2000]**, жёсткий кап чтения **20 000** строк, прореживание
  равномерным шагом с сохранением первой и последней точек;
- **миграция не потребовалась** — запрос покрывается существующим индексом `(device_id, ts DESC)`.

### Frontend — карта Leaflet + растр TileServer

| Что | Файл |
|---|---|
| Конфиг тайлов (`VITE_MAP_TILES_URL`, стиль, maxNativeZoom) | `src/config/map.ts`, `src/vite-env.d.ts` |
| Чистые утилиты трека (сортировка, bbox, гаверсинус, формат, диапазоны) | `src/utils/track.ts` |
| Leaflet-обёртка (карта, полилиния, `divIcon`-маркеры A/B, `fitBounds`) | `src/components/map/LocationMap.tsx` |
| Панель трека (метрики, ошибки, ссылка на OSM) | `src/components/map/DeviceTrackPanel.tsx` |
| Выбор периода (пресеты 1ч/6ч/24ч/3д/7д + произвольный) | `src/components/map/TrackRangePicker.tsx` |
| Хук `useDeviceTrack(...)` | `src/api/locations.ts` |
| Тип `DeviceTrackRange` | `src/types/index.ts` |
| Интеграция: блок «Трек геолокации» на всю ширину | `src/pages/DeviceDetail.tsx` |

**Решение по библиотеке:** **Leaflet 1.9.4** (BSD-2-Clause) + собственные обёртки (~150 строк);
`react-leaflet` **отклонён** (лицензия **Hippocratic-2.1** — недопустима в проекте),
`maplibre-gl` **отклонён** (≈29 МБ, WebGL — избыточно, TileServer отдаёт растровые PNG).

**Атрибуция ODbL:** в TileServer `attribution` не задан → жёстко прописана
`© OpenStreetMap contributors` в `L.tileLayer` (требование лицензии на данные OSM).

### Конфигурация (URL задаётся на сборке)

Vite инлайнит `VITE_*` в бандл → добавлены:
`frontend/Dockerfile` (`ARG`/`ENV`), `docker-compose.yml` (`frontend.build.args`),
`.env.example` (`MAP_TILES_URL`, `MAP_TILE_STYLE`, `MAP_MAX_NATIVE_ZOOM`).
**Смена URL = пересборка frontend-образа.**

### Обнаруженный дефект (исправлен)

При сквозной проверке выяснилось, что `from`/`to` с суффиксом `+00:00` в query
**теряют «+»** (декодируется как пробел) → `400` от Spring. Фронтенд использует
`new Date(ms).toISOString()` (формат `...Z`) — он работает корректно.
Зафиксировано, чтобы не использовать смещения вида `+00:00` в query-параметрах.

### Проверки (локально)

| Проверка | Результат |
|---|---|
| `gradlew test` | ✅ `BUILD SUCCESSFUL`, `LocationServiceTest` **7/7** (0 падений) |
| `gradlew compileJava` | ✅ EXIT=0 |
| `npm run typecheck` | ✅ 0 ошибок |
| `npm run lint` | ✅ 0 ошибок |
| `npm run build` | ✅ `dist/assets/index-Ck0fQz7t.js`, CSS содержит стили Leaflet |
| Бандл: URL тайлов | ✅ `https://maps.qrity.kz` + `/styles/basic/{z}/{x}/{y}.png`, `maxNativeZoom=14` |
| **Сквозная проверка API** (181 синтетическая точка) | ✅ `200`, `ts ASC`, прореживание при `maxPoints=10` → ровно 10 точек, границы периода сохранены |
| `from > to` | ✅ `400` |
| Без JWT | ✅ `403` |
| Пустой период (будущее) | ✅ `200` + `[]` |

> **Примечание:** локальные данные локаций были пусты, для сквозной проверки в dev-БД
> временно вставлены **181 синтетическая точка** (`test3`, Астана). Прода не касались.

### Замечание по локальному окружению (не связано с задачей)

Прод-конфигурация не затронута. Локально всплыл рассинхрон dev-окружения: том
`qmdm_postgres_data` инициализирован 04.11, а `.env` изменён 12.11 (и не содержит
`POSTGRES_PASSWORD`) → после пересоздания backend получил `28P01`
(`password authentication failed`). Роль в **локальной** БД выровнена по текущему
значению; backend поднялся **healthy**. На проде схема другая — там миграции/пароли в порядке.

**Статус:** ✅ код готов и проверен локально. Прод-выкатка — по отдельной команде владельца
(URL прод-тайлов владелец меняет сам).

---



## 0.0.46. Управление пользователями панели выкачено на прод + исправлены коды ответов API (2026-11-15)

**Задача (владелец):** «выкати на прод и проверь» (§0.0.45).

### Выкатка

| Этап | Детали |
|---|---|
| Drift-check | Скачаны 6 прод-файлов, которые предстояло изменить; `git diff` подтвердил, что различия = **ровно** правки этого контура (прод не git-репозиторий) |
| Payload | 19 файлов, LF-нормализация, md5-манифест; загрузка tar → `/tmp/userdeploy`, распаковка на проде |
| Бэкап / теги | 6 существующих файлов → `/home/hmdm/user_manage_backup_20261115_123258`; теги `qmdm-backend:pre_usermgmt_*`, `qmdm-frontend:pre_usermgmt_*` |
| Запись + сверка | `tar`-распаковка, `md5sum -c` → **MD5_ALL_OK (19 files)** |
| Сборка | `buildx bake backend frontend` → `bake exit=0` |
| Перезапуск | `up -d --no-deps backend frontend`; backend **healthy за 50 с** |
| Не затронуто | helpdesk / `qurity.kz` — не перезапускались |

### Проверки на проде (read-only)

| Проверка | Результат |
|---|---|
| Классы в собранном jar | ✅ `AdminUserController.class` (5848 B), `UserService.class` (12679 B), 4 DTO `dto/user/*` |
| Пути внутри класса | ✅ `/api/admin/users`, `/{id}/password` |
| `GET /api/admin/users` (JWT ADMIN) | ✅ `200`, 2 записи, `roles:["ROLE_ADMIN"]`, **поля `password` — 0** |
| `GET …/{id}` | ✅ `200` |
| Поиск `search=` | ✅ найдено 1 / 0 |
| `GET …/{несуществующий}` | ✅ **`404`** + `{"message":"Пользователь не найден"}` |
| `POST` без JWT (RBAC) | ✅ `403` |
| Аудит `entityType=USER` | ✅ записи есть, **`password` — 0 вхождений** |
| SPA `/admin/users` | ✅ `200`, bundle = `index-0-VBB3t5.js` (= локальной сборке) |
| Регрессия SSE (`/api/events/*` без JWT) | ✅ `403` |
| `/rest/**` без подписи (строгий HMAC) | ✅ `403`; enrollment → свой формат `{"status":"ERROR"}` |
| `POST /api/auth/register` | ✅ `404` (удалён в §0.0.43, не вернулся) |
| Flyway | ✅ `Successfully validated 23 migrations` — схема не менялась |
| nginx | ✅ `syntax is ok` / `test is successful` |

### 🔴 Найденный и исправленный дефект: коды ответов API

Функциональная проверка вскрыла: `GET /api/admin/users/{нет}` возвращал **`400`** вместо
контрактных `404`. Причина — **системная**: `ResponseStatusException` наследует
`RuntimeException`, а `GlobalExceptionHandler` имел **единственный** обработчик
`@ExceptionHandler(RuntimeException.class)` с жёстким `HttpStatus.BAD_REQUEST`.
То есть **весь** `/api/**` терял заявленные коды: 404 → 400, 409 → 400, 403 → 400
(дубликаты устройств/групп, «Устройство не найдено», запрет опасных команд и т. д.).
Противоречило `.clinerules/02-server-backend.md` §3.3.

**Исправление:** добавлен `@ExceptionHandler(ResponseStatusException.class)`, возвращающий
`ex.getStatusCode()` (обработчики Spring выбирают наиболее специфичный). Локальный
обработчик контура устройств (`HmdmPublicApiController#handleEnrollmentError`) сохранил
приоритет — формат `{"status":"ERROR"}` для `/rest/**` не изменился.

**Тесты:** новый `GlobalExceptionHandlerTest` (5 шт.: 404/409/400/403, fallback при
пустом `reason`, `RuntimeException` → 400). Итог прогона — **99 тестов, 0 падений**.
Выкатка — вторым этапом, только backend (бэкап `gexh_fix_backup_*`, тег `pre_gexh_*`).

**Проверено после исправления:** `404` + `{"message":"Пользователь не найден","status":"error"}`;
в логах `Using @ExceptionHandler GlobalExceptionHandler#handleResponseStatus`;
`POST /api/admin/users` (дубликат) → `409`.

### Замечания

- **На проде уже 2 учётные записи** — кроме `admin` есть `operator`. То есть раздел
  использовался и до выкатки (учётка заведена вручную через БД) — контур даёт для этого UI.
- **Пароль bootstrap-администратора** (`admin`) — дефолтный из `DataInitializer`
  (`04-security-mdm.md` §4.1, техдолг). Учётка `admin` активна, пароль сменяем через
  новый раздел. **Рекомендация владельцу:** сменить дефолтный пароль.
- Временный файл с паролем (`temp/userdeploy/probe_pwd.txt`) **удалён**; значения секретов
  нигде не выводились (`04-security-mdm.md` §1.2).
- На проде **создание/удаление/отключение себя не выполнялись** — инварианты проверены
  15 юнит-тестами; рисковать административным доступом ради дублирования недопустимо.

---

## 0.0.45. Управление пользователями панели (2026-11-15)


**Задача (владелец):** «реализуй Управление пользователями панели согласно плану» —
план = бэклог `progress.md` §5: *«создание, назначение ролей, смена пароля; только ADMIN, с аудитом»*.

**Контекст:** до этого единственным путём была ручная правка БД + bootstrap-администратор
`DataInitializer`; публичная регистрация удалена (§0.0.43). Раздел «Администрирование» уже
существовал (Группы / Push / Аудит) — новый пункт встроен туда.

### Backend

| Слой | Файл | Содержание |
|---|---|---|
| DTO | `dto/user/UserDto.java` | `id`, `username`, `email`, `fullName`, `enabled`, `roles`, `createdAt`, `updatedAt` — **поля пароля нет** |
| DTO | `dto/user/UserCreateRequest.java` | Bean Validation: `username` 3–64 + pattern, `email` `@Email`, `password` 8–128, `roles` |
| DTO | `dto/user/UserUpdateRequest.java` | `email`/`fullName`/`enabled`/`roles`; **логин и пароль отсутствуют намеренно** |
| DTO | `dto/user/PasswordResetRequest.java` | `newPassword` 8–128 |
| Сервис | `service/UserService.java` | бизнес-логика + инварианты |
| Контроллер | `controller/AdminUserController.java` | `/api/admin/users`, `@PreAuthorize("hasRole('ADMIN')")` |
| Репозиторий | `repository/UserRepository.java` | +`existsByEmailAndIdNot`, +`countByRoles_Name` |
| Аудит | `service/AuditService.java` | +`ACTION_PASSWORD_RESET`, +`ENTITY_USER` |
| Модель | `model/Role.java` | `permissions` → `@JsonIgnore` (защита от утечки модели прав) |

Эндпоинты: `GET /api/admin/users` (поиск), `GET /{id}`, `POST` (201), `PUT /{id}`,
`POST /{id}/password`, `DELETE /{id}` (204). Полный контракт — `.clinerules/03-api-contracts.md` §4.7.

**Инварианты безопасности (в `UserService`, нарушение → `400`):**

1. **Нельзя навредить себе** — удалить себя, отключить себя, снять с себя `ROLE_ADMIN`.
2. **Нельзя оставить систему без администратора** — последний активный ADMIN не удаляется,
   не отключается и не разжаловывается (`countByRoles_Name("ROLE_ADMIN") <= 1`).
3. **Роли — только из справочника** `roles`; неизвестное имя → `400`
   (произвольные строки в БД не попадают — принцип наименьших привилегий).
4. **Пароли** — BCrypt; значение не логируется, не возвращается в DTO, не пишется в аудит.
5. **Логин неизменяем** — смена сломала бы активные JWT и историю аудита.

Обоснование: без (1) и (2) администратор способен закрыть себе доступ к MDM-панели
одним запросом, а восстановление возможно только правкой БД (`04-security-mdm.md` §6).

### Frontend

| Файл | Назначение |
|---|---|
| `api/users.ts` | `usePanelUsers`, `useCreatePanelUser`, `useUpdatePanelUser`, `useResetPanelUserPassword`, `useDeletePanelUser` |
| `pages/admin/Users.tsx` | страница: поиск, таблица, оркестрация модалок |
| `components/users/UsersTable.tsx` | презентационная таблица (роли-бейджи, «(вы)», состояние) |
| `components/users/UserFormModal.tsx` | создание/изменение (логин read-only при правке) |
| `components/users/PasswordResetModal.tsx` | сброс с подтверждением пароля |
| `components/users/ConfirmDeleteUserModal.tsx` | явное подтверждение удаления |
| `components/users/roles.ts` | справочник ролей, подписи, классы, `MIN_PASSWORD_LENGTH` |

- Маршрут `/admin/users` — в `App.tsx`; пункт «Пользователи» (иконка `UserCog`) —
  в подменю «Администрирование» `MainLayout.tsx`, **виден только ADMIN** (`isAdmin`).
- Кнопка удаления своей учётной записи отключена в UI (дублирует серверный запрет —
  UX-подсказка, а не замена проверки).
- Типы: `PanelUser`, `PanelUserCreateRequest`, `PanelUserUpdateRequest`, `PasswordResetRequest`,
  `PanelRole` — в `frontend/src/types/index.ts` (синхронизированы с Java DTO).

### Валидация

| Проверка | Результат |
|---|---|
| `compileJava` + `compileTestJava` | ✅ EXIT=0 |
| `gradlew test` (весь набор) | ✅ **94 теста, 0 падений** (15 новых в `UserServiceTest`) |
| `tsc --noEmit` (app) | ✅ EXIT=0 |
| `eslint .` | ✅ EXIT=0 |
| `vite build` | ✅ `index-D4DKUGXz.js` |

Покрытие тестами (`UserServiceTest`): хеширование пароля + отсутствие поля пароля в DTO,
дубликаты username/email → 409, неизвестная роль → 400, отсутствие ролей → 400,
запрет отключения себя и последнего ADMIN, разрешение отключения ADMIN при наличии второго,
запрет разжалования себя, хеширование при сбросе пароля, запрет удаления себя и последнего
ADMIN, успешное удаление обычного пользователя.

### Грабли (зафиксировано)

1. **`react-refresh/only-export-components`**: страница не может экспортировать константы —
   справочник ролей вынесен в `components/users/roles.ts`.
2. **Размер правок**: файлы разбивались на несколько `editor`-вызовов (лимит ~6 тыс. символов);
   из-за этого дважды «съехала» вставка — итоговый код проверен `tsc`/`eslint` после сборки.
3. **`Role.permissions`** был доступен для сериализации: при появлении сущности `User` в
   любом REST-ответе это вытянуло бы модель прав наружу — закрыто `@JsonIgnore`.

---

## 0.0.44. Дашборд панели переведён на реальные данные (2026-11-15)

**Задача (владелец):** «На фронте актуализируй дашборд. Если нужно — внеси или удали дополнительные карточки».

**Проблема:** `/` (Dashboard) показывал **захардкоженные заглушки** — CPU 42%, трафик 2.4 ГБ, диск 64%,
«+12% к прошлому месяцу», список «Последние действия» (Pixel 6 Pro и т.п.), а также график активности
с несуществующим селектом «24 часа / 7 дней / 30 дней». Источника этих метрик на сервере нет
(`DashboardStatsDTO` отдаёт только 7 счётчиков).

**Решение:** всё, что можно посчитать из реальных API, — посчитано; несуществующие метрики — убраны.

| Источник | Что берём |
|---|---|
| `GET /api/stats/dashboard` | `totalDevices`, `activeDevices`, `pendingDevices`, `suspended/retiredDevices`, `recentCommands`, `failedCommands` |
| `GET /api/devices` (`useDevices`) | `status`, `lastSeen`, `enrolledAt`, `locked`, `groupId`, `configurationId`, `info`, `detailedInfo` |

**Новый модуль** `frontend/src/utils/dashboardMetrics.ts` — `buildDashboardMetrics(devices, now?)`,
чистая функция (без сайд-эффектов; `now` параметризован — требование `react-hooks/purity`).
Считает: `online`/`offline` (по `lastSeen` + порог 5 мин из `deviceStatus`), `neverSeen`, `avgBattery`
(из `detailedInfo.device.batteryLevel` → фолбэк `device.info.batteryLevel`), `memoryUsedPercent`
(из `memoryTotal/memoryAvailable`), `locked`, `groupCount`, `unassigned`, `enrolledLast24h`,
`activityBuckets` (`< 5 мин`, `5–60 мин`, `1–24 ч`, `> 24 ч`, `Никогда`) и `recent` (топ-6 по времени связи).

**Что стало на дашборде:**

| Было | Стало |
|---|---|
| «Всего устройств» + фейк «+12% к прошлому месяцу» | + реальное «+N за последние 24 ч» (`enrolledAt`) |
| «Активные»: онлайн = активные | онлайн/офлайн считаются по `lastSeen` (мгновенный порог 5 мин) |
| «В ожидании» + фейк «-5% чем вчера» | + реальное «N без связи» (`neverSeen`) |
| «Проблемные» = только `failedCommands` | `failedCommands` + заблокированные устройства (`locked`) |
| CPU 42% / Трафик 2.4 ГБ / Диск 64% (фейк) | **удалены** (нет источника данных) |
| — | «Средний заряд» (реальный, по устройствам с данными) |
| — | «Занятость памяти» (реальная) |
| — | «Онлайн сейчас» (реальный, доля от парка) |
| — | «Группы и конфигурации» (групп / без конфигурации / заблокировано) |
| График «Активность устройств» (фейк) + селект-обманка | `BarChart` «Свежесть связи устройств» (реальные бакеты) |
| «Последние действия» (мок Pixel/Galaxy/iPhone) | «Недавно на связи» на базе реальных устройств, ссылки на карточки |

**Файлы:** `pages/Dashboard.tsx`, `utils/dashboardMetrics.ts` (новый),
`components/charts/ActivityChart.tsx` (проп `{time,devices}` → `{label,count}`, `AreaChart` → `BarChart`).
Заголовок шапки: `Онлайн: N / всего` вместо «Обновлено: HH:MM:SS» (устранён `setState`-в-эффекте-риск).

**Проверки (локально):** `tsc --noEmit` (app+node) — 0 ошибок; `eslint .` — 0 ошибок;
`vite build` — успешно (`index-D2MLGcbm.js`). Промежуточно `eslint` указал на `Date.now()` в теле
компонента (`react-hooks/purity`) — расчёт перенесён в утилиту с параметром `now`.

**Выкатка на прод `hmdm.qrity.kz`:** бэкап 2 файлов (`/home/hmdm/dash_fix_backup_<STAMP>`),
safety-тег `qmdm-frontend:pre_dashfix_<STAMP>`, `buildx bake frontend` → `up -d --no-deps frontend`.
md5 совпали (3 файла), bundle на проде = локальному `index-D2MLGcbm.js`; в контейнере присутствуют
новые метки («Свежесть связи», «Занятость памяти», «Группы и конфигурации»), старые фейковые
(«Загрузка CPU», «Трафик сегодня», «к прошлому месяцу», «Pixel 6 Pro») — отсутствуют.
helpdesk/`qurity.kz` не перезапускались. Скрипты — `temp/dashdeploy/`.

**Инцидент `shared-secret` — ✅ закрыт владельцем:** секрет временный, не боевой, ротация не требуется
(см. §0.0.43).

---
## 0.0.43. Прод-конфиг централизован в `.env`; публичный `POST /api/auth/register` удалён (2026-11-15)

### Часть 1. Централизация прод-конфигурации в `.env` (без изменения рабочих значений)

**Задача:** собрать «разбросанные» секреты/настройки прода в один `.env` и перевести
`docker-compose.yml` + `application.yml` на `${ENV}`-подстановку, **не меняя** эффективные значения.

**Критично:** прежний `.env` содержал **устаревшие** значения (`DB_PASSWORD` ≠ реального пароля БД,
`QMDM_REQUIRE_SIGNATURE=false` при фактически включённом строгом режиме). «Слепая» подстановка
сломала бы БД и HMAC-подписи. Сначала выполнена сверка прод-значений (SHA-256), затем `.env`
приведён к **фактическим** значениям.

| Шаг | Что | Итог |
|---|---|---|
| 1 | Бэкапы | `.env`, `docker-compose.yml`, `application.yml`, `.env.example` → `*.pre_envreserve_<STAMP>` |
| 2 | `.env` выровнен по факту | права `600`; ключи: `POSTGRES_*`, `DB_*`, `REDIS_PASSWORD`, `RABBITMQ_*`, `MQTT_*`, `JWT_SECRET`, `QMDM_SHARED_SECRET`, `QMDM_REQUIRE_SIGNATURE`, `CORS_ALLOWED_ORIGINS`, `SERVER_URL`, `FILE_BASE_URL` |
| 3 | compose + yml → `${ENV}` | postgres/backend литералы → `${VAR}`; добавлены `QMDM_SHARED_SECRET`, `QMDM_REQUIRE_SIGNATURE`, `CORS_ALLOWED_ORIGINS`, `SERVER_URL`, `QMDM_FILES_BASE_URL`; в yml `shared-secret`/`require-signature` → `${...}` (дев-безопасные дефолты) |
| 4 | Валидация до выкатки | `compose config` парсится; все SHA backend/postgres совпали с исходными (`ALL_OK`); helpdesk/qurity-site не тронуты |
| 5 | Выкатка | пересборка backend-образа (`application.yml` вшит в jar!) → `up -d --no-deps backend` → healthy ~39 с; safety-тег `pre_envreserve_<STAMP>` |
| 6 | Проверка после | env нового контейнера = ожидаемым (SHA, `ALL_OK`); устройство `test3` подписывает запросы; локации пишутся; SSE-подписка активна |

**Грабли (зафиксировано):** (1) `application.yml` копируется в образ при сборке (`COPY src src`) —
правка yml требует **пересборки**, рестарта контейнера недостаточно; (2) `QMDM_SHARED_SECRET` сначала
записан с двойными кавычками (45 симв. вместо 43) — сломало бы HMAC, исправлено;
(3) `.env` — **общий** с helpdesk/mosquitto, правки ограничены ключами qmdm.

**Инцидент безопасности (§9 `04-security-mdm.md`) — ✅ ЗАКРЫТ владельцем (2026-11-15):**
ранний вспомогательный скрипт один раз вывел в терминал значение `qmdm.security.shared-secret`.
Владелец подтвердил: **секрет временный, не боевой** → ротация не требуется. Значение повторно
не печаталось, в файлы/коммиты не попадало. Все скрипты сверки печатают только имена/SHA-10.

> ⚠️ При переходе на боевой контур: заменить `QMDM_SHARED_SECRET` на боевой и синхронизировать
> с `QMDM_REQUEST_SIGNATURE` в `qurity-mdm-android/local.properties`.

---

### Часть 2. Удалён `POST /api/auth/register` (security fix)

**Решение владельца:** «убери `/api/auth/register`, если это опасно и не нужно» → эндпоинт **удалён**.

Обоснование (все три причины одновременно):

1. **Опасен** — был публичным (`SecurityConfig`: `/api/auth/**` → `permitAll()`), т.е. любой из
   интернета мог создать учётную запись в MDM-панели (`04-security-mdm.md` §6.2). На проде
   подтверждено живым запросом: `POST /api/auth/register` → `400 {"error":"Default role not found"}`
   (доступен анонимно).
2. **Не работал** — `AuthService.register` искал несуществующую роль `ROLE_USER` (в БД только
   `ROLE_ADMIN`/`ROLE_OPERATOR`/`ROLE_VIEWER`).
3. **Не нужен** — в UI панели формы регистрации нет (только `/api/auth/login`); bootstrap-администратор
   создаётся `DataInitializer`.

**Что удалено:** метод `AuthController.register` (`@PostMapping("/register")`), метод
`AuthService.register` и `assignDefaultRole`, DTO `dto/auth/RegisterRequest.java`, тест
`AuthServiceRegistrationRoleTest`, настройка `qmdm.security.default-registration-role` (+ env-ключ),
правило доступа в `SecurityConfig`. Висячие импорты/комментарии вычищены.

**Проверки:** `compileJava`+`compileTestJava` — OK; `test` — **79 тестов, 0 падений**;
`grep RegisterRequest|api/auth/register` по `backend/src/main` — пусто.

**Выкатка на прод:** бэкап 4 файлов (`/home/hmdm/register_fix_backup_<STAMP>`), safety-тег
`pre_registerfix_<STAMP>`, `buildx bake` → `up -d --no-deps backend` → healthy ~39 с.
Проверки на проде: `POST /api/auth/register` → **`404 Not Found`**; `POST /api/auth/login`
(неверные данные) → `401 {"error":"Invalid username or password"}`; `/actuator/health` → 200;
`/rest/**` без подписи → 401 (строгий режим цел); устройство `test3` → подпись валидна, локации
сохраняются; `users` = 1 (bootstrap admin); helpdesk/`qurity.kz` не перезапускались.

**Управление пользователями** (создание/роли) — теперь только через БД/будущий административный
контур; при необходимости UI — отдельная задача (`progress.md`).

---
## 0.0.40. Sprint 7: живые данные в панели — SSE вместо поллинга (реализация + локальный тест, 2026-11-15)

**Задача (от владельца):** «чтобы на frontend не обновлять страницы, а брать актуальные данные.
Использовать wss или есть другие современные варианты».

**Решение:** выбран **Server-Sent Events** (обоснование и отклонённые варианты — ADR-002
`memory-bank/adr-002-live-updates-sse.md`). Технически «wss» тоже возможен, но для этой панели
избыточен: нужен только push сервер→клиент; MQTT-over-WS **не** подходит (контур устройств).

### Что сделано

| Слой | Файл | Содержание |
|---|---|---|
| Backend | `event/DomainEvent.java` | Событие-«сигнал»: `type`, `entityId`, `deviceId`, `meta`, `requiredRoles`; `visibleTo(authorities)`; неизменяемые коллекции |
| Backend | `event/DomainEventPublisher.java` | Типизированные хелперы (`deviceUpdated`, `commandStatus`, `logCreated`, `locationCreated`, `pushCreated`, `auditCreated`); публикация **после коммита** транзакции |
| Backend | `event/EventStreamService.java` | Fan-out по подписчикам, фильтрация по authority, heartbeat 25 с (`@Scheduled`), лимит 5 соединений/пользователь, авто-снятие emitter'ов |
| Backend | `event/EventStreamController.java` | `GET /api/events/stream` (SSE), `POST /api/events/ticket` |
| Backend | `event/EventTicketService.java` | Одноразовые тикеты (`SecureRandom`, TTL 30 с) вместо JWT в query |
| Backend | `security/EventTicketAuthenticationFilter.java` | Авторизация потока по тикету (только `/api/events/stream`; JWT-путь не ломается) |
| Backend | `security/SecurityConfig.java` | `/api/events/**` → `hasAnyRole("ADMIN","OPERATOR","VIEWER")`; фильтр тикета в цепочке |
| Backend | `service/*` | Публикация событий: `DeviceService` (info/detailed-info/lock/assign/команды/polling), `DeviceLogService`, `LocationService`, `PushService`, `AuditService` |
| Backend | `application.yml` | Секция `qmdm.events.*` (timeout, heartbeat, лимит соединений, TTL тикета) |
| nginx | `frontend/qmdm_routes.conf`, `nginx.prod.conf` | `location = /api/events/stream` с `proxy_buffering off`, `proxy_read_timeout 3600s` |
| Frontend | `src/api/events.ts` | `useServerEvents` — тикет → `EventSource` → `invalidateQueries` по типу события, экспоненциальный реконнект |
| Frontend | `src/layouts/MainLayout.tsx` | Подключение потока + индикатор «Live» |
| Frontend | `src/api/{devices,push,deviceLogs,locations,audit,stats}.ts` | `refetchInterval` 10–15 с → **5 мин** + `refetchIntervalInBackground: false`; `useDeviceCommands` получил fallback |

### Каталог событий → инвалидируемые кэши

| Событие | Триггер | Кэш |
|---|---|---|
| `device.updated` | enrollment, info, detailed info, lock/unlock, assign configuration | `['devices']`, `['devices', id]`, `['stats']` |
| `command.status` | создание команды, SENT (MQTT), забор устройством (polling), `ack` | `['device-commands', deviceId]`, `['stats']` |
| `log.created` | пачка логов с устройства | `['device-logs']` |
| `location.created` | пачка точек геолокации | `['device-locations']` |
| `push.created` (ADMIN/OPERATOR) | `POST /api/admin/push/send` | `['push-history']` |
| `audit.created` (только ADMIN) | запись в `audit_log` | `['audit-log']` |

### Безопасность (по `04-security-mdm.md`)

- Событие — **только сигнал**: тело сущности, пароли, токены и подписи в поток не попадают.
- JWT **не** передаётся в query: одноразовый тикет (TTL 30 с), сжигается при подключении.
- Фильтрация по authority: VIEWER не получает `push.created`/`audit.created`.
- Лимит соединений (5/пользователь) + heartbeat + авто-снятие emitter'ов.
- Публикация после коммита транзакции (фронт не увидит устаревшие данные).

### ✅ Сквозной тест на живом стеке (локальный Docker, 2026-11-15)

Стек пересобран (`docker compose up -d --build backend frontend`), backend `(healthy)`,
`EventTicketAuthenticationFilter` в цепочке фильтров (подтверждено логом при старте).

| # | Проверка | Результат |
|---|---|---|
| 1 | `POST /api/auth/login` напрямую (:8080) | ✅ `200`, `ROLE_ADMIN` |
| 2 | `POST /api/auth/login` через nginx (:3000) | ✅ `200` (прокси работает) |
| 3 | `POST /api/events/ticket` | ✅ ticket = 43 симв., `expiresAt`/`expiresAtIso` заполнены |
| 4 | Два тикета подряд | ✅ различаются (SecureRandom) |
| 5 | Поток напрямую `GET /api/events/stream?ticket=…` | ✅ `event:ready` + `data:{"user":"admin",…}` |
| 6 | **Одноразовость тикета** | ✅ повторное подключение тем же тикетом → REJECTED |
| 7 | `PATCH /api/devices/{id}/group` → событие | ✅ `event:domain-event` `device.updated` (deviceId=test2) + `audit.created` |
| 8 | **Через nginx** (:3000, `proxy_buffering off`) | ✅ `ready` + `domain-event` + `:hb` (heartbeat) приходят потоком → буферизации нет |
| 9 | Команда `GET_DEVICE_INFO` → событие | ✅ `command.status` (×2: PENDING→SENT) + `audit.created` |
| 10 | **Фильтрация по authority** (подписка VIEWER, триггер ADMIN) | ✅ `device.updated` доставлен VIEWER; **`audit.created` отфильтрован** (least privilege соблюдён) |
| 11 | Конфиг в контейнере: `nginx -T` | ✅ `location = /api/events/stream` + `proxy_buffering off` применены |

Реальный поток через nginx (фрагмент):
```
event:ready
data:{"user":"admin","serverTime":...}

event:domain-event
data:{"id":6,"type":"audit.created","entityId":"test2","meta":{"entityType":"DEVICE"},"ts":...}

event:domain-event
data:{"id":7,"type":"device.updated","deviceId":"test2","ts":...}

:hb
```

### 🔴 Найденные при тесте дефекты (2)

| # | Дефект | Область | Статус |
|---|---|---|---|
| 1 | `PATCH /api/devices/{deviceId}/configuration` и `PATCH /api/devices/{id}/group` писали в БД **напрямую из контроллера** и **не публиковали** `device.updated` (хотя задокументированы как триггеры) → панель обновлялась только поллингом | `DeviceController` | ✅ **Исправлено**: в контроллер добавлен `DomainEventPublisher`; события публикуются в обоих PATCH + один агрегированный сигнал в `PATCH /bulk/group` (`deviceId=null` → инвалидация всего списка) |
| 2 | `POST /api/auth/register` **не работает**: `AuthService` ищет роль `ROLE_USER`, которой нет в БД (есть `ROLE_ADMIN`/`ROLE_OPERATOR`/`ROLE_VIEWER`) → `400 "Default role not found"` | `AuthService.register` | 🔧 **Не исправлено** (вне рамок Sprint 7; нужно решение владельца, какая роль по умолчанию) — в техдолг |

> Дефект №1 был найден именно потому, что тест шёл через реальный HTTP-путь, а не через прямой вызов сервиса.

### ❌ Выкатка на боевой контур (на момент локального теста) — не выполнялась (нет доступа)

> ⚠️ **Устарело:** доступ восстановлен, выкатка выполнена — см. **§0.0.42**. Раздел оставлен как история.

| Проверка доступа | Результат |
|---|---|
| `ssh hmdm@192.168.2.100:22` | ❌ `Connection timed out` |
| `ssh hmdm@hmdm.qrity.kz:22` (5.104.235.12) | ❌ `Connection timed out` (порт 22 закрыт) |
| `192.168.2.100` порты 22/2222/22022/8022 | ❌ недоступны |
| `ping 192.168.2.100` | ❌ «Заданная сеть недоступна» (ответ шлюза провайдера): рабочая машина в `192.168.0.0/24`, прод был в `192.168.92.0/24` |
| `https://hmdm.qrity.kz/` (443) | ✅ `200` (доступен только веб-контур, SSH нет) |
| Бандл прода `index-DQjWaFHM.js` | ⚠️ **SSE-кода нет** — прод всё ещё на старой сборке |

**Вывод:** для выкладки нужен сетевой доступ к `192.168.2.100:22` (LAN или VPN).
Всё подготовлено — пошаговый план в §0.0.41.

### Дальше (по приоритету)

1. **Выкатка на боевой контур** — ✅ **выполнена**, см. §0.0.42.
2. Шаг 2 (при необходимости): WebSocket/STOMP под двусторонний интерактив.
3. Fan-out для нескольких инстансов (Redis Pub/Sub / RabbitMQ) — когда появится >1 backend.
4. ~~Техдолг: `AuthService.register`~~ — ✅ закрыт в §0.0.43 (эндпоинт удалён).

---

## 0.0.42. Sprint 7 (SSE) выкачен на боевой контур `hmdm.qrity.kz` (2026-11-15)

**Итог:** SSE-поток живой панели работает на проде. Реальное устройство `test3` прислало точку
геолокации → событие доставлено подписчикам панели (`SSE fan-out: type=location.created delivered=1`).
Панель (открытая в браузере) держит 4 активные подписки, helpdesk/qurity-site не перезапускались.

### Порядок выкладки (фактический)

| Шаг | Команда/результат |
|---|---|
| 1. Доступ | SSH к `hmdm@192.168.2.100` восстановлен; Docker **только через `sudo`** |
| 2. Сверка дрейфа | Полный манифест (LF-md5): 273 локальных / 258 прод-файлов. `ONLY_PROD` = только `application.yml.bak_*`; `DIFFER` = **только файлы Sprint 7** (проверка: prod-only строк = 0 во всех backend-файлах, у frontend — только удаляемые `refetchInterval`). Вывод: прод = baseline + только наши правки |
| 3. Бэкап | `/home/hmdm/deploy_backup_20261115_071430/` (18 файлов), штамп в `last_sse_predeploy_stamp.txt` |
| 4. Откатные теги | `qmdm-backend:predeploy_20261115_071430`, `qmdm-frontend:predeploy_20261115_071430` |
| 5. Перенос | 34 файла (5 `event/*`, фильтр, 7 сервисов + 2 контроллера/security, 11 тестов, 10 фронт-файлов, `events.ts`) — **LF-нормализация**, tar.gz → scp → `tar -xzf`; CRLF-проверка = 0 |
| 6. Точечные вставки | в прод-`application.yml` добавлена секция `qmdm.events.*` (inline-секреты не тронуты, `python3 yaml.safe_load` → `YAML_OK`); в прод-`nginx.conf` — `location = /api/events/stream` внутри блока `hmdm.qrity.kz:443` (строки 92–105), `nginx -t` → **syntax is ok / test is successful** |
| 7. Сборка | `docker compose build --print backend frontend` → `docker buildx bake --allow=network.host` ✅ (backend ~4 мин, frontend ~1 мин); перед сборкой `docker image prune -f` (диск 87% → 84%) |
| 8. Перезапуск | `docker compose up -d --no-deps backend frontend` → backend **healthy** за ~40 с |
| 9. Уборка | удалён `/home/hmdm/qmdm_sse.tar.gz` и временные файлы; откатные теги и бэкап оставлены |

### Проверки на проде

| Проверка | Результат |
|---|---|
| `EventTicketAuthenticationFilter` в цепочке фильтров | ✅ подтверждено логом при старте |
| `GET /api/events/ticket`, `/stream`, `/api/devices` без JWT | ✅ **403** (закрыты, не подменяются SPA) |
| Бандл панели `index-U0orqGw1.js` | ✅ содержит `api/events/stream` (SSE-код выкачен) |
| `nginx -T` в контейнере | ✅ блок `location = /api/events/stream` + `proxy_buffering off` |
| **Реальное устройство `test3`** | ✅ `Signature validated successfully` для `PUT /rest/plugins/devicelocations/...`, `Received 1 location items (saved 1)` — HMAC-строгий режим **не сломан** |
| **Живые события в панели** | ✅ `SSE subscribed: user=admin` (4 подписки) + `SSE fan-out: type=location.created delivered=1` |
| Health | ✅ `/actuator/health` доступен |
| Прочие сайты на том же сервере | ✅ `qurity.kz` → 200, helpdesk/site `Up 38 hours` (не перезапускались), `qmdm-backend/frontend` пересозданы |
| Ошибок/исключений в логе backend | ✅ кроме ожидаемых 403 от моих неподписанных проб |

### Откат (при необходимости)

```bash
cd /home/hmdm/qmdm
sudo docker tag qmdm-backend:predeploy_20261115_071430  qmdm-backend:latest
sudo docker tag qmdm-frontend:predeploy_20261115_071430 qmdm-frontend:latest
sudo docker compose up -d --no-deps backend frontend
# файловый откат:
cp -rp /home/hmdm/deploy_backup_20261115_071430/. .
```

### Остаётся

1. **Проверка в браузере глазами владельца:** индикатор «Live» зелёный, обновление карточки/списка без F5.
   (Косвенно подтверждено: 4 активные подписки + доставленное событие — поток жив.)
2. ~~Техдолг: `AuthService.register`~~ — ✅ закрыт (см. §0.0.43).
3. Шаг 2 (при необходимости): WebSocket/STOMP; fan-out на несколько инстансов.

---

## 0.0.41. План выкладки SSE на боевой контур (подготовлен, ожидает доступа)

> ✅ **Выполнено 2026-11-15** — фактический ход и результаты в **§0.0.42**. Раздел оставлен как план.
> Скрипты выкладки: `temp/sse_deploy_1_backup.sh`, `temp/sse_deploy_2_build.sh`, `temp/sse_deploy_3_restart.sh`,
> `temp/inject_events_yml.sh`, `temp/inject_nginx_sse.sh` (+ вспомогательные `manifest_*`, `drift_check*`).

**Сервер:** `hmdm@192.168.2.100` (`hmdm.qrity.kz`), каталог `/home/hmdm/qmdm`, SSH-ключ
`c:\qmdm\.ssh\id_ed25519`, `sudo` без пароля. Каталог **не git-репозиторий** — файлы копируются.

### Что переносить

**Backend — новые файлы (`src/main/java/com/qmdm/`):**
```
event/DomainEvent.java
event/DomainEventPublisher.java
event/EventStreamService.java
event/EventStreamController.java
event/EventTicketService.java
security/EventTicketAuthenticationFilter.java
```

**Backend — изменённые:**
```
security/SecurityConfig.java        (правило /api/events/** + фильтр тикета)
controller/DeviceController.java    (события в PATCH configuration/group/bulk)
service/DeviceService.java          (публикация событий)
service/DeviceLogService.java
service/LocationService.java
service/PushService.java
service/AuditService.java
src/main/resources/application.yml  (секция qmdm.events.*)
```

**Frontend — новые/изменённые:**
```
src/api/events.ts                                            (новый)
src/layouts/MainLayout.tsx                                   (индикатор Live + подключение потока)
src/api/{devices,push,deviceLogs,locations,audit,stats,configurations,groups}.ts  (refetchInterval → 5 мин)
qmdm_routes.conf / nginx.prod.conf                           (location = /api/events/stream)
```

> ⚠️ **Осторожно:** прод — **общий** сервер (в том же compose `qurity.kz` и `crm.qurity.kz`/helpdesk).
> `docker-compose.yml` целиком **не перезаписывать** (superset сервисов). Nginx мультидоменный:
> добавить **только** блок `location = /api/events/stream` в нужный server-блок, файл не заменять.
> `application.yml` прода содержит inline `shared-secret`/пароли — переносить **только** секцию
> `qmdm.events.*`, не заменяя файл (иначе можно затереть прод-значения).

### Порядок (по `techContext.md` §3.1a)

```bash
cd /home/hmdm/qmdm
STAMP=$(date +%Y%m%d_%H%M%S)
# 1) бэкап изменяемых файлов
mkdir -p /home/hmdm/deploy_backup_$STAMP
# 2) откатные теги образов
sudo docker tag qmdm-backend:latest  qmdm-backend:predeploy_$STAMP
sudo docker tag qmdm-frontend:latest qmdm-frontend:predeploy_$STAMP
# 3) перенос файлов: локально tar с LF-нормализацией -> scp -> tar -xf
#    (CRLF ломает shell-скрипты: `set: -: invalid option`)
# 4) сборка: Compose v5.1.0 + build.network:host => только через buildx bake
sudo docker compose build --print backend frontend > /tmp/qmdm_bake.json
sudo docker buildx bake --allow=network.host -f /tmp/qmdm_bake.json backend frontend
# 5) перезапуск
sudo docker compose up -d --no-deps backend frontend
# 6) проверки
sudo docker ps --format '{{.Names}} | {{.Status}}'
curl -sk -o /dev/null -w 'health=%{http_code}\n' https://localhost/actuator/health
sudo docker exec qmdm-frontend nginx -T | grep -A4 'api/events/stream'
```

### Сквозная проверка после выкладки

1. Открыть `https://hmdm.qrity.kz` → в шапке индикатор **«Live»** зелёный.
2. DevTools → Network: одно соединение `events/stream` в статусе `pending`; каждые 25 с `:hb`.
3. `PATCH /api/devices/{id}/group` из панели → список/карточка обновляются **без перезагрузки**.
4. Безопасная команда `GET_DEVICE_INFO` → статус меняется сам (`command.status`).
5. `require-signature: true` (контур `/rest/**`) не затронут; `/api/events/**` — JWT.
6. Проверить, что helpdesk/qurity-site не перезапускались (`Up … weeks`).

---

## 0.0.39. Настройка `location_update_time` для конфигурации `test` + фикс контракта локаций

**Итог:** геолокация работает **сквозным потоком на боевом контуре**: устройство `test3`
применяет настройку `kz.qurity.mdm.launcher.location_update_time=60` и отправляет точку
**ровно каждые 60 секунд**, сервер их **сохраняет** (`saved 1`).

### Задача и корневая причина

Настройки приложений конфигурации не создавались/не сохранялись, устройство `test3`
привязано к конфигурации `test` (в ней настройки не было). Дополнительно выяснилось,
что клиент читает настройку по ключу `<context.getPackageName()>.<name>`, т.е. для реального
лаунчера это **`kz.qurity.mdm.launcher.location_update_time`**, а не `com.hmdm.launcher`.

### Найденные и устранённые дефекты (3)

| # | Дефект | Причина | Исправление |
|---|---|---|---|
| 1 | Панель: сохранение конфигурации **молча стирало** все настройки приложений | Рассинхрон TS/Java-контракта: TS-тип использовал имена `name/type/value`, Java DTO — `settingName/settingType/settingValue`; при `@Valid` поля не заполнялись | TS `ConfigurationApplicationSetting` приведён к Java DTO; добавлен `KNOWN_APP_SETTINGS` |
| 2 | Панель: не было UI для настройки интервала | Вкладка 4 конфигурации была заглушкой | В `ConfigurationForm.tsx` добавлена форма настроек приложений (пакет по умолчанию — `kz.qurity.mdm.launcher`, подсказки, единицы) + валидация в `ConfigurationService` (`PACKAGE_ID_PATTERN`, `SETTING_NAME_PATTERN`, `MAX_SETTING_VALUE_LENGTH`) |
| 3 | Сервер: локации приходили, но **не сохранялись** («Received 1 … (saved 0)») | **Несовпадение контракта:** клиент шлёт `LocationTable.Location` с полем **`ts`**, а `dto/hmdm/LocationItem` ожидал `timestamp` → `timestamp=null` → валидация отбрасывала точку (раньше скрыто, т.к. сервер только логировал) | `LocationItem`: `@JsonAlias({"ts"}) Long timestamp` + `@JsonIgnoreProperties(ignoreUnknown = true)` |

### Инфраструктурная находка (сервер был неконсистентен)

Сверка манифестов (MD5, LF-нормализация) 209 серверных ↔ 221 локальных файлов показала,
что боевой каталог — это **копия до Спринта §0.0.33 (MapStruct)**: отсутствовали
**12 мапперов** (`mapper/*.java` — только 6 из 18), `DeviceService.java` был ручной версии.
Сборка падала (`ConfigurationService` импортирует мапперы). Выложено: 12 мапперов +
`DeviceService.java` + `ConfigurationService.java` + `LocationItem.java`.
**Лишних файлов на сервере нет (only_srv=0)** — дрейф только в сторону «не хватает/старее».

### Выкладка на прод

| Шаг | Результат |
|---|---|
| Бэкапы | `/home/hmdm/deploy_backup_<stamp>/` (locationitem/service) |
| Откатные теги | `qmdm-backend:predeploy_<stamp>` |
| Backend build 1 (мапперы+сервисы) | ✅ `BUILD SUCCESSFUL in 3m 52s` |
| Backend build 2 (фикс `LocationItem`) | ✅ `BUILD SUCCESSFUL in 4m 21s` |
| `docker compose up -d --no-deps backend frontend` | ✅ контейнеры пересозданы, `health=200`, backend `(healthy)` |
| Frontend | ✅ бандл содержит `location_update_time` |

> **Урок по инструментам:** скрипты для сервера `scp` иногда отправляются с **CRLF** →
> `bash` падает (`set: -: invalid option`). Перед отправкой нормализовать в **LF**
> и проверять `head -3 … | cat -A`.

### Сквозная проверка (на боевом контуре)

| Проверка | Результат |
|---|---|
| Настройка в БД (конфигурация `test`) | ✅ `kz.qurity.mdm.launcher / location_update_time / type=1 / value=60 / readonly=f` |
| Контракт устройства (`ServerConfig.applicationSettings`) | ✅ `[{packageId: kz.qurity.mdm.launcher, name: location_update_time, type: 1, value: "60"}]` |
| Применение клиентом | ✅ `ConfigUpdater` → `onConfigUpdateComplete` → `Request location updates. gps=true, network=true, passive=true` |
| Точки на сервере | ✅ `device_locations`: id 2,3,4 — интервал **ровно 60 с**, `saved 1` |

### Проверка локально

| Проверка | Результат |
|---|---|
| `backend: gradlew compileJava` | ✅ BUILD SUCCESSFUL |
| `npm run typecheck:all` / `lint` / `build` | ✅ 0 ошибок / 0 проблем / успех |

### Как воспроизвести добавление настройки (SQL, идемпотентно)

```sql
INSERT INTO configuration_application_settings
  (configuration_id, application_pkg, setting_name, setting_type, setting_value, readonly, last_update)
SELECT c.id, 'kz.qurity.mdm.launcher', 'location_update_time', 1, '60', false, <epoch_ms>
FROM configurations c WHERE c.name = 'test';
```

### Откат (при необходимости)

```bash
sudo docker tag qmdm-backend:predeploy_<stamp> qmdm-backend:latest
cd /home/hmdm/qmdm && sudo docker compose up -d --no-deps backend
cp -rp /home/hmdm/deploy_backup_<stamp>/* .
```

---

## 0.0.38. Спринт A выкачен на боевой контур (192.168.2.100) + сквозные проверки

**Итог:** backend (V22/V23) и frontend Спринта A развёрнуты на проде, здоровье подтверждено,
серверный путь геолокации и аудита проверен сквозными подписанными запросами; тестовые данные удалены.

### Как разворачивается прод (важно!)

| Параметр | Значение |
|---|---|
| Сервер | `hmdm@192.168.2.100` (`hmdm.qrity.kz`), DNS `5.104.135.12`, SSH-ключ `c:\qmdm\.ssh\id_ed25519`, `sudo` без пароля |
| Каталог | `/home/hmdm/qmdm` (Ubuntu, Docker 29.3.0, **Compose v5.1.0**, buildx) |
| Git | **боевой каталог НЕ git-репозиторий** — файлы копируются (scp/rsync/tar), кода через `git pull` нет |
| Сборка | `build.network: host` в `docker-compose.yml` |
| Публикация | только порт **443** (HTTPS); порт 3000 наружу не слушается |
| Диск | 37 ГБ, занято ~86% (следить!) |

**Критично (найденный подводный камень):** начиная с **Compose v5.1.0** обычный
`docker compose build` с `build.network: host` **отказывается собирать** и требует явное
разрешение («Your build is requesting privileges … --allow=network.host»), причём у
`docker compose build` **нет** флага `--allow`. Рабочий обход — собрать через `buildx bake`
с извлечённым из compose bake-конфигом:

```bash
cd /home/hmdm/qmdm
sudo docker compose build --print backend frontend > /tmp/qmdm_bake.json   # извлечь bake-конфиг
sudo docker buildx bake --allow=network.host -f /tmp/qmdm_bake.json backend frontend
sudo docker compose up -d --no-deps backend frontend
```

### Порядок выкладки (что делалось)

1. **Разведка без изменений:** проверен состав `/home/hmdm/qmdm`, миграции (были V1..V21),
   `docker ps` (все healthy), сверка серверных версий изменяемых файлов с локальной базой —
   **дрейфа нет** (серверные копии идентичны локальным до правок Спринта A).
2. **Бэкап:** `/home/hmdm/deploy_backup_<stamp>/` (11 файлов) + список миграций «до».
3. **Откатные теги образов:** `qmdm-backend:predeploy_<stamp>`, `qmdm-frontend:predeploy_<stamp>`.
4. **Перенос 31 файла:** локальная нормализация CRLF→**LF** → `tar` → `scp` → распаковка в
   `/home/hmdm/qmdm`. Проверено `file`: Java/migration/TS — `Unicode text, UTF-8` (LF), файлы на месте.
5. **Сборка:** backend `BUILD SUCCESSFUL in 6m 14s`, frontend `vite build ✅`.
6. **Запуск:** `docker compose up -d --no-deps backend frontend` → контейнеры пересозданы.
7. **Flyway:** `Successfully applied 2 migrations … now at version v23` → таблицы
   `device_locations`, `audit_log` созданы, индексы на месте.
8. **Frontend-доводка:** «Аудит» (меню) и карточка «Аудит» (отчёты) скрыты от не-ADMIN
   (`user.roles.includes('ROLE_ADMIN')`) → пересборка только frontend → бандл
   `index-Bt-OJ0t-.js` (был `index-C8MszFl2.js`), маркеры `/admin/audit`, `/reports`,
   `/api/audit`, `locations/latest` в бандле присутствуют.

### Результаты сквозных проверок (на проде)

| Проверка | Результат |
|---|---|
| 23 миграции валидны | ✅ `Successfully validated 23 migrations` |
| Новые таблицы | ✅ `device_locations` (id/device_id/lat/lon/ts/received_at + индексы), `audit_log` (jsonb `details` + индексы) |
| Health backend | ✅ `{"status":"UP"…}` (db/redis/rabbit UP) |
| Новые API без токена | ✅ `403` (защищены): `/api/audit`, `/api/reports/*`, `/api/devices/*/locations(/latest)` |
| `/rest/**` строгий режим | ✅ неподписанный `PUT devicelocations/...` → `401`; логи «Rejected unsigned request» |
| **Геолокация (сквозной)** | ✅ подписанный `PUT …/devicelocations/public/update/test3` → `200` → запись в `device_locations` → лог `Saved 1 location points … (0 rejected)` → тестовые строки удалены |
| **Аудит (сквозной)** | ✅ подписанный `POST …/devicereset/public/reboot/test3` → `200` → строка в `audit_log` (`DEVICE_CONFIRM`, `{"confirmation":"reboot"}`) → тестовая строка удалена |
| SPA-маршруты | ✅ `/reports`, `/admin/audit` → `200` (index.html) |
| Телефон | ✅ Samsung `SM-A315F` (`RF8N90KMN9J`), device `test3` — на связи, подпись валидируется, `SendDeviceInfo` HTTP 200 |

### Находка (не дефект сервера): локации с устройства не собираются из-за конфигурации

Клиент (`ProUtils.processLocation`) собирает точки **только если** в настройках приложения
есть `location_update_time`. На проде эта настройка есть **только** в конфигурации
`Managed Launcher` (пакет `com.hmdm.launcher`), а устройство `test3` привязано к конфигурации
`test` (там `request_updates=GPS`, но настройки `location_update_time` нет) → `LocationService`
не запускается → очередь пуста. Разрешения (`FINE/COARSE/BACKGROUND_LOCATION`) и GPS на телефоне выданы.
**Действие (владельцу, через UI, не менял данные):** добавить в конфигурацию устройства
настройку приложения `location_update_time` (пакет лаунчера `kz.qurity.mdm.launcher`/`com.hmdm.launcher`,
значение — интервал секунд, напр. `60`) **или** назначить устройству `Managed Launcher`.

### Откат (при необходимости)

```bash
sudo docker tag qmdm-backend:predeploy_<stamp>  qmdm-backend:latest
sudo docker tag qmdm-frontend:predeploy_<stamp> qmdm-frontend:latest
cd /home/hmdm/qmdm && sudo docker compose up -d --no-deps backend frontend
# файлы: cp -rp /home/hmdm/deploy_backup_<stamp>/* .
```

---

---

## 0.0.37. Спринт A: геолокация (техдолг №19), аудит-лог, отчёты + конкурентный анализ

**Итог:** закрыты 3 пункта P0 из gap-анализа против SOTI MobiControl / SafeMobile.
Документ анализа — `memory-bank/competitive-analysis.md`.

### Что сделано

| # | Задача | Результат |
|---|---|---|
| A1 | Геолокация на сервере (техдолг №19) | Миграция **V22**, `DeviceLocation` + репозиторий + `LocationService`, эндпоинт `/rest/...` теперь сохраняет точки; `GET /api/devices/{deviceId}/locations` и `/latest`; `LocationRetentionJob` (04:00 UTC); вкладка «Геолокация» в `DeviceDetail` (точка + OSM-ссылка + история) |
| A2 | Аудит-лог | Миграция **V23**, `AuditLog` + репозиторий + `AuditService.record()` (`REQUIRES_NEW`, IP, JSONB `details` без секретов); `GET /api/audit` (**только ADMIN**); запись в все CRUD устройств/конфигураций/групп/приложений, команды, bulk/import, push `/send`, подтверждения reset/reboot/password с устройства; страница `/admin/audit` |
| A3 | Отчёты | `ReportService` + `CsvReport` (UTF-8 BOM, `;`, защита от формул), `GET /api/reports/{inventory,commands,logs-summary,audit}`; страница `/reports` |

### Ключевые решения (безопасность)

- Геолокация: недоверенный ввод → лимит пачки **500**, валидация `lat∈[-90,90]`, `lon∈[-180,180]`,
  отсев `(0,0)`, `ts` не из будущего (>5 мин) и не до 2000 г.; неизвестное устройство → **403**
  (не создаём «по умолчанию»).
- Аудит: **секреты не пишутся** (пароли/токены/подписи), `REQUIRES_NEW` — сбой аудита не роняет
  бизнес-операцию; доступ только `ROLE_ADMIN` (`/api/audit/**` в `SecurityConfig` + `@PreAuthorize`).
- Отчёты: верхний лимит строк 10 000; CSV защищён от «инъекции формул» Excel (`=`,`+`,`-`,`@` → `'…`).

### Валидация

| Проверка | Результат |
|---|---|
| `.\gradlew.bat compileJava` | ✅ BUILD SUCCESSFUL |
| `.\gradlew.bat test` (56 тестов) | ✅ BUILD SUCCESSFUL |
| `npm run typecheck:all` | ✅ 0 ошибок |
| `npm run lint` | ✅ 0 проблем |
| `vite build` | ✅ `dist/` собран (~1095 kB JS, предупреждение о размере чанка — историческое) |

### Новые API (см. `.clinerules/03-api-contracts.md`)

- `/api/devices/{deviceId}/locations` (GET, `device:read`), `/api/devices/{deviceId}/locations/latest` (GET)
- `/api/audit` (GET, **ADMIN**)
- `/api/reports/{inventory,commands,logs-summary}` (GET, `device:read`), `/api/reports/audit` (GET, **ADMIN**)
- `/rest/plugins/devicelocations/public/update/{number}` — поведение изменено: **сохраняет** (было — только лог)

### Дальше

Спринт B (P1): compliance-политики, геозоны+алерты, remote support (screenshot), ротация `device_log`,
версионирование API. См. `competitive-analysis.md` §5.

---

---

## 0.0.36. Android Lint: гибрид — безопасные фиксы + `lint-baseline.xml` + блокирующий CI

**Итог:** техдолг **№18 закрыт**. Полный `:app:lintMasterRelease` из «informational, 92 errors»
стал **блокирующим** при **31 error** (остаток — не наш код и i18n).

### Стратегия (согласована с владельцем)

«Гибрид»: что безопасно исправить — исправлено в коде (поведение MDM не меняется);
что нельзя чинить без риска/носителя языка — зафиксировано в `lint-baseline.xml`.
Baseline подавляет **только перечисленные** случаи → любые **новые** проблемы валят сборку.

### Исправлено в коде (61 error)

| Категория | Кол-во | Что сделано |
|---|---|---|
| `OnClick` | 1 | **реальный баг**: `activity_lock.xml` ссылался на `unlockScreen` без `View`-параметра (кнопка работала только через Java-listener) → атрибут удалён |
| `MissingSuperCall` | 2 | `onBackPressed()` в `MainActivity`/`LockActivity` — блокировка «назад» намеренна → `@SuppressLint` + пояснение |
| `RtlCompat` | 2 | `tools:ignore="RtlCompat"` (проект не поддерживает RTL-локали, но `minSdk 16`) |
| `MissingLeanbackLauncher` | 1 | `tools:ignore` на `<manifest>` (это MDM-лаунчер, не Android TV) |
| `NewApi` | 12 | версионные ветки (`getRealSize`→API 17, `isAttachedToWindow`→API 19 c fallback `getParent()`, `addPersistentPreferredActivity`→API 21) + `@SuppressLint("NewApi")` на методах `DetailedInfoWorker` под guard'ом `SDK_INT >= 22` |
| `WrongConstant` | 16 | `getSystemService("window"/"keyguard"/…)` → `Context.*` (8+8); магические числа → именованные константы: `48`→`Gravity.TOP`, `5`→`Gravity.RIGHT`, `296`→`FLAG_NOT_FOCUSABLE\|FLAG_NOT_TOUCH_MODAL\|FLAG_LAYOUT_IN_SCREEN`, `32768`→`FLAG_ACTIVITY_NEW_TASK`, `537001984`→`SINGLE_TOP\|REORDER_TO_FRONT`, `262184`→`FLAG_WATCH_OUTSIDE_TOUCH\|…`, `BadgeDrawable.TOP_START`→`Gravity.TOP\|Gravity.START` |
| `NewApi` (res) | 4 | `styles.xml`: `tools:targetApi="21"/"19"` (attr игнорируются на старых API) |

**Побочная находка (реальный баг):** в `CheckForegroundAppAccessibilityService.restoreLauncher`
в `intent.addFlags(...)` передавался `ClientDefaults.MAX_MSG_SIZE` (262144 — размер сообщения
Paho, не флаг Intent) → флаги были невалидны. Исправлено на `Intent.FLAG_ACTIVITY_NEW_TASK`
(корректный запуск Activity из Service). Импорт Paho-класса удалён.

### Зафиксировано в baseline (31 error)

| Категория | Кол-во | Почему не исправлено сейчас |
|---|---|---|
| `MissingTranslation` | 24 | i18n: 24 новые строки есть только в `values/` и `values-ru`, нет в 11 локалях. Перевод требует носителя языка → **вынесено в roadmap** отдельной задачей |
| `Range` | 7 | **vendor-код Eclipse Paho** (`DatabaseMessageStore`) — править библиотеку нельзя |

Warnings (375) также зафиксированы baseline — они исторические и не блокируют.

### Изменения в конфигурации

| Файл | Изменение |
|---|---|
| `app/build.gradle` | новый блок `lint { baseline file('lint-baseline.xml'); abortOnError true; checkReleaseBuilds true; htmlReport true }` |
| `app/lint-baseline.xml` | **новый** (200 КБ) — фиксирует 375 warnings + 31 error |
| `.github/workflows/ci.yml` | шаг `Android lint (informational)` → **`Android lint (blocking)`** (без `continue-on-error`); артефакт-отчёт дополнен `lint-baseline.xml` |

### Валидация

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` | ✅ `EXIT=0` |
| `:app:lintMasterRelease` | ✅ **`EXIT=0`** (было `FAILED`), 92 → **31 errors** |
| **Sanity:** новая проблема (`getSystemService("window")`) | ✅ lint **`BUILD FAILED`**, `WrongConstant` найден → baseline **не глушит** новые проблемы |
| `:app:assembleMasterRelease` + `:lib:assembleRelease` | ✅ `EXIT=0`, APK 9 065 483 байт |
| APK на устройстве `RF8N90KMN9J` | ✅ install `Success`; **Device Owner сохранён**; PID стабилен (27447 → 27447); `Update flow completed`, `RemoteLogWorker` → `SUCCESS`; **0 FATAL / NoSuchMethodError** |
| Юнит-тесты backend / frontend | не затронуты (правки только в Android) |

> **Проверка на регрессии:** sanity-тест подтвердил главное свойство baseline — он не «затыкает»
> линт целиком, а фиксирует конкретный исторический долг. Изменённые файлы теперь проверяются.

---

## 0.0.35. Актуализация roadmap: сверка чекбоксов с кодом

**Итог:** `progress.md` §5 и `activeContext.md` §3 приведены в соответствие с **фактическим кодом**.
9 чекбоксов были устаревшими (работа сделана, галочка не стояла), и найдена **одна ошибочная
запись о реализованной функции**.

### Находка (проверено на 100%, риск средний)

**Геолокация НЕ сохраняется на сервере.** В трёх документах было «✅ Реализовано» — это неверно:

| Проверка | Результат |
|---|---|
| `HmdmPublicApiController.sendLocations` (стр. 133–139) | `log.info(...)` + `ResponseEntity.ok().build()` — **только логирует** |
| Таблица `device_locations` в миграциях | ❌ отсутствует (проверены все 20 `CREATE TABLE`) |
| Сущность / репозиторий / сервис | ❌ отсутствуют |
| Клиентская выгрузка | ✅ работает (`LocationSenderWorker`: `3 items sent`, очередь `locations` → 0) |

→ Данные с устройства **теряются**. Зафиксировано как техдолг **№19**; исправлены
`progress.md` (§2 строка статуса, §3), `productContext.md`, `projectbrief.md`, `systemPatterns.md`.

### Закрытые чекбоксы (работа была сделана ранее)

| # | Пункт | Подтверждение |
|---|---|---|
| 1 | Миграция V21 | Flyway применяет автоматически; прод healthy (§0.0.21) |
| 2 | `FILE_BASE_URL` | `application.yml`: `${FILE_BASE_URL:${SERVER_URL}/files}` |
| 3 | `DetailedInfoWorker` | Логи устройства: `data uploaded to server` |
| 4 | Тесты сервисов | **56 тестов**, 0 failures |
| 5 | Выкат HMAC-SHA256 на прод (родительский) | Все 3 подпункта `[x]`, подпись валидируется на проде |
| 6 | Sprint 6: AsyncTask → WorkManager | Партии 1–5; `AsyncTask` в коде — **0** |
| 7 | HMAC-SHA256 + обязательная проверка | §0.0.22–0.23 (дубль) |
| 8 | Mosquitto + CORS | `allow_anonymous false` + `passwd`/`acl`; явный список заголовков |
| 9 | Секреты из кода | `local.properties`/env (с оговоркой об остаточном риске APK) |

### Что переформулировано (было неверно/неполно)

- **Direct Boot** — не «не проверено», а «проверен API 30 (Samsung), остались API 24/33+ и иные OEM».
- **`FILE_BASE_URL`** — добавлен остаток: неактивный inline-дефолт в `FileUploadController`.
- **Секреты** — уточнено: `buildConfigField` → секрет извлекаем из APK; полное закрытие — отдельная задача.
- **Версионирование API** — отделено от «CI-проверок сборки» (последние ✅ уже есть).
- **Дальний горизонт** — добавлена конкретика (аудит: только 4 команды; ротация: `device_log` не покрыт; метрики: экспорт есть, дашбордов нет).
- **Новые пункты:** техдолг №18 (Android Lint) и №19 (геолокация) вынесены в roadmap.

### Реально осталось (сводно)

**Требует железа/Docker:** киоск `mainApp`, сквозной поток логов, доставка reboot/lock с панелью,
`RESET_PASSWORD`/`WIPE_DEVICE` через панель, полная матрица Direct Boot.
**По коду:** №19 (геолокация — серверная часть), версионирование API, №18 (Android Lint).
**Вне области:** multi-tenant, аудит-лог, метрики/алерты.

---

## 0.0.34. CI: проверка типов расширена на `vite.config.ts` (`typecheck:all`)

**Итог:** чекбокс `progress.md:203` («встроить `npm run typecheck` в CI») закрыт. Сам шаг в CI
**уже был** (блокирующий, добавлен в §0.0.3), но покрывал только `tsconfig.app.json` —
**`vite.config.ts` не проверялся ничем**: `vite build` его лишь транспилирует, типы не сверяет.

### Дырка (подтверждена экспериментом)

В `vite.config.ts` был добавлен `const __sanityCheck: number = 'not-a-number'`:
- `npm run typecheck` (старый шаг) → **`EXIT=0`** (`vite.config.ts` вне `include` `tsconfig.app.json`);
- `npm run typecheck:node` (новый) → **`error TS2322`, `EXIT=2`**.

То есть ошибка типов в конфигурации сборки ранее **проходила CI незамеченной**.

### Изменения

| Файл | Было | Стало |
|---|---|---|
| `frontend/package.json` | `typecheck` (`tsconfig.app.json`) | + `typecheck:node` (`tsconfig.node.json`) и агрегирующий **`typecheck:all`** (`typecheck && typecheck:node`) |
| `.github/workflows/ci.yml` | `run: npm run typecheck` | `run: npm run typecheck:all` (+ поясняющий комментарий, зачем два конфига) |

`build` намеренно **не тронут** (`vite build` остаётся как есть — его использует `Dockerfile`).

### Валидация

| Проверка | Результат |
|---|---|
| `npm run typecheck:all` | ✅ `EXIT=0` (оба конфига) |
| `npm run typecheck:node` (sanity: сломанный `vite.config.ts`) | ✅ **`EXIT=2`, `error TS2322`** — ошибка ловится |
| `npm run lint` | ✅ `EXIT=0` |
| `npm run build` | ✅ `EXIT=0`, `dist` собран (`built in 30.73s`) |
| Побочные артефакты | ✅ нет (`dist`/`tsconfig.tsbuildinfo`/`node_modules/.tmp` отсутствуют; `vite.config.ts` восстановлен из `.bak`) |
| YAML `ci.yml` | ✅ `yaml.safe_load` — шаг `Type check → npm run typecheck:all` |

> **Важно:** шаг проверки типов в CI **блокирующий** и раньше уже был; расширение касается
> полноты покрытия (конфиг сборки), а не появления новой проверки.

---

## 0.0.33. MapStruct (продолжение): `ConfigurationService.toResponse` + `DeviceService`

**Итог:** техдолг «MapStruct (продолжение)» закрыт — ручной маппинг Entity→DTO полностью
вынесен из сервисов в `com.qmdm.mapper/` (**6 → 17 мапперов**). Тестов **41 → 56**.

### Новые мапперы (11)

| Маппер | Сущность → DTO | Особенности |
|---|---|---|
| `ConfigurationMapper` | `Configuration` → `ConfigurationResponse` | 2 переименования: `usedefaultdesign`→`useDefaultDesign`, `blockstatusbar`→`lockStatusBar`; коллекции `ignore` |
| `ConfigurationApplicationMapper` | `ConfigurationApplication` → `ApplicationInfo` | 3 источника (`application.*`, связь, `applicationVersion.id`); нормализация 6 `Boolean`/`Integer`-полей; вычисляемый `action` (`remove`→`"remove"`/`"install"`); `applicationVersionId` с null-guard |
| `ConfigurationApplicationSettingMapper` | `ConfigurationApplicationSetting` → `...Response` | 4 переименования: `name`→`settingName`, `type`→`settingType`, `value`→`settingValue`, `readonly`→`readOnly` |
| `ConfigurationFileMapper` | `ConfigurationFile` → `ConfigurationFileResponse` | по имени |
| `ConfigurationActionMapper` | `ConfigurationAction` → `ConfigurationActionResponse` | по имени |
| `LoggingRuleMapper` | `LoggingRule` → `LoggingRuleResponse` | по имени |
| `ServerConfigMapper` | `Configuration` → hmdm `ServerConfig` | плоские поля; 24 нормализации `Boolean null→false`; дефолты `iconSize="140"`, `systemUpdateType=0`, `scheduleAppUpdate=false`; `lock`/`lockMessage`/коллекции — `ignore` (заполняет сервис) |
| `ApplicationSettingMapper` | `ConfigurationApplicationSetting` → hmdm `ApplicationSetting` | `type` (`Integer→int`, null→0), `readonly`→`readOnly` (`Boolean→boolean`), `lastUpdate` (null→`System.currentTimeMillis()`) |
| `RemoteFileMapper` | `ConfigurationFile` → hmdm `RemoteFile` | `path`←`devicePath`; `url`←`externalUrl`, fallback `filePath` |
| `ActionMapper` | `ConfigurationAction` → hmdm `Action` | по имени |
| `CommandRequestMapper` | `Command` → hmdm `CommandRequest` | `type` enum→String (**null-safe**; ранее был NPE-риск), `expiresAt` `LocalDateTime`→epoch seconds (null-safe) |

Плюс утилита **`MapperSupport`** — нормализации для `@Mapping(expression = "java(...)")`:
`boolOrFalse` / `intOrZero` / `iconSizeOrDefault` / `toOffsetDateTime` / `toEpochSeconds`.

### Ключевое решение: `unmappedTargetPolicy = ERROR`

Все новые мапперы объявлены с `unmappedTargetPolicy = ReportingPolicy.ERROR`. Любое новое поле
DTO/`ServerConfig` без пары в сущности **ломает сборку** — это защищает от «тихого» выпадения
настройки из API или из конфигурации, отправляемой на устройство.

### Что осталось в сервисах (осознанно)

Ручным осталось только то, что требует данных вне сущности:
- `DeviceService`: выбор версии APK по архитектуре CPU (`ApplicationVersionService.resolve`),
  `lock` = `config.lock || device.locked`, `lockMessage` (приоритет текста устройства),
  загрузка коллекций из репозиториев;
- `DeviceService.toDetailedInfoEntity` (не трогался — сложная 6-уровневая вложенность, низкая ценность);
- `DetailedInfo`-маппинг, `DeviceRegistrationRequest`-логика в `registerDevice`.

### Валидация

| Проверка | Результат |
|---|---|
| `backend: gradlew compileJava --rerun-tasks` | ✅ BUILD SUCCESSFUL, **0 errors, 0 warnings**; сгенерированы **17** `*MapperImpl` |
| `backend: gradlew clean test` | ✅ **56 тестов, 0 failures** (41 → 56: `ConfigurationMappersTest` 6, `DeviceMappersTest` 9) |
| `backend: gradlew bootJar` | ✅ BUILD SUCCESSFUL |
| Остатки ручного маппинга | ✅ **0** (`new ApplicationInfo`/`new ConfigurationFileResponse`/`new ServerConfig()`/`new CommandRequest()` и т.п. — не найдены) |
| Spot-check сгенерированного кода | ✅ `setUseDefaultDesign(getUsedefaultdesign())`, `setLockStatusBar(getBlockstatusbar())`, `iconSizeOrDefault`, `boolOrFalse`, `intOrZero` |

> **Исправлено по ходу:** в первом прогоне 2 теста падали — ожидал `null` у коллекций DTO,
> но они инициализированы пустыми списками (`ignore` их не трогает). Это подтвердило, что
> поведение мапперов совпадает с прежним ручным кодом; ожидания тестов скорректированы.

---

## 0.0.32. Sprint 2 (доводка): CI + расширение тестов backend

**Итог:** тесты `toPushMessage` / `sanitizeMainApp` / `HmacSignatureValidator` дополнены
до граничных случаев (**30 → 41**, все зелёные), CI-пайплайн закрыт от реальных пробелов
(модуль `:lib` не собирался вообще; backend не проверялся на упаковку).

### Тесты: 30 → 41 (+11)

| Класс | Было → стало | Что добавлено |
|---|---|---|
| `DeviceServicePushMappingTest` | 6 → **11** | `UPDATE_APP`/`GET_DEVICE_INFO` → `configUpdated`; `LOCK_DEVICE` без отдельного типа; команды без маппинга → `null` (`CLEAR_APP_DATA`, `ENABLE/DISABLE_KIOSK_MODE`); команда с `null`-типом не роняет маппер; **экранирование кавычек в `pkg`** (защита от JSON-инъекции); литерал `"null"` в `pkg` → `null` |
| `ConfigurationServiceMainAppTest` | 5 → **9** | ровно 255 символов не обрезается; 300 → 255 (детерминированно, без `if (result != null)`); обрезка может дать невалидный формат (trailing dot) → `null`; дефис не допускается; одиночный сегмент без точки → `null` |
| `HmacSignatureValidatorTest` | 6 → **8** | контракт `null`-тело ≡ `""`-тело (GET); пробельное тело входит в подпись как есть и не подменяется пустым |
| `HmacSignatureFilterTest` | 8 | без изменений |
| `DeviceServiceLockMessageTest` | 5 | без изменений |

### CI (`\.github/workflows/ci.yml`)

| Изменение | Зачем |
|---|---|
| backend: добавлен шаг **`bootJar`** | `compileJava`+`test` не ловят проблемы упаковки Spring Boot |
| android: добавлен шаг **`:lib:assembleRelease`** | **`:lib` — публикуемая AAR-библиотека (MDM API), а `:app` от неё НЕ зависит** (`settings.gradle`: `include ':app', ':lib'`) → сборка `:app` её не проверяла; AAR вообще не компилировалась в CI |
| android: шаг переименован в `Assemble release (Java compile + lintVital + APK)` | фактически запускается только `lintVital` (fatal), а не полный lint |
| android: добавлен **информационный** полный `:app:lintMasterRelease` (`continue-on-error: true`) + upload `lint-results-masterRelease.html` | полный lint красный (**92 errors / 375 warnings** — исторический долг, техдолг №18); отчёт помогает разбирать долг, но не блокирует CI |

### Валидация

| Проверка | Результат |
|---|---|
| `.\gradlew.bat test` (backend) | ✅ **BUILD SUCCESSFUL**, `EXIT=0`; пакеты: 8+8+9+11+5 = **41 тест**, failures=0, errors=0 |
| `.\gradlew.bat bootJar` (backend) | ✅ `EXIT=0` |
| `:lib:assembleRelease` | ✅ `EXIT=0` (новый шаг CI воспроизведён локально) |
| YAML `ci.yml` | ✅ парсится (`yaml.safe_load`), степы/условия на месте |
| `:app:lintMasterRelease` (полный) | ⚠️ падает — **92 errors / 375 warnings** (зафиксировано как техдолг №18, шаг в CI неблокирующий) |
| Полный прогон CI-матрицы android (`assemble`) | ✅ `:app:assembleMasterRelease` BUILD SUCCESSFUL, 0 errors (см. §0.0.31) |

---

## 0.0.31. Sprint 3 (остатки): все `onReceive` + `safeBody()` в клиенте

**Итог:** техдолг **№2.2** («предохранитель от NPE в остальных ресиверах») и **№2.1**
(«`safeBody()` для `response.body()`») закрыты **полностью** — по всему Android-клиенту,
включая модуль `lib`.

### №2.2 — ресиверы: 12/12 `onReceive` защищены `try/catch(Throwable)`

Причина жёсткости: `Thread.setDefaultUncaughtExceptionHandler` в `MainActivity`
(`§onCreate`) при любом необработанном исключении делает `System.exit(0)` → лаунчер
перезапускается. Ранее защищены были только 4 «явных» ресивера
(`Boot`/`UserUnlocked`/`Shutdown`/`Sim`/`Admin`). Добавлено в остальные:

| Файл | Ресивер | Что добавлено |
|---|---|---|
| `service/StatusControlService.java` | `receiver` | `try/catch(Throwable)` + null-safe `intent.getAction()` |
| `ui/LockActivity.java` | `lockReceiver` | то же |
| `helper/ConfigUpdater.java` | `appInstallReceiver` | то же (наиболее рискованный: `PackageInstaller` extras, `resolveActivity`, `startActivity`) |
| `ui/MainActivity.java` | `stateChangeReceiver` | то же (`CONNECTIVITY_ACTION`) |
| `ui/MainActivity.java` | `unlockReceiver` | то же (`ACTION_USER_UNLOCKED`) |
| `util/PushNotificationMqttWrapper.java` | `debugReceiver` | то же |
| **lib** `kz.qurity.mdm/QurityMDM.java` | `configUpdateReceiver` | то же (библиотека не должна ронять приложение-хост) |

Правило (зафиксировано в комментариях): **любой `onReceive()` оборачивать в `try/catch(Throwable)`,
`intent` и его extras читать null-safe.**

### №2.1 — null-safe разбор ответов (`ResponseUtils`)

`ResponseUtils.body()` = null, если ответа нет / не успешен / тело пустое; `isOkBody()` — то же
булево. Дочищены места, где `response.body()` вызывался без guard:

| Файл | Было | Стало |
|---|---|---|
| `helper/MigrationHelper.java` | `response.isSuccessful()` + 3× `response.body().…` | `ResponseUtils.isSuccessful` + `body = ResponseUtils.body(response)` + null-guard |
| `task/GetRemoteLogConfigTask.java` | `response.isSuccessful()` + `response.body().getStatus()/getData()` | `ResponseUtils.isSuccessful` + `body` + null-guard |
| `pro/worker/DetailedInfoWorker.java` (×2) | тернарные цепочки `response == null \|\| !response.isSuccessful() \|\| response.body() == null …` | `body = ResponseUtils.body(response)` + null-guard; `!ResponseUtils.isSuccessful(response)` |
| `task/GetServerConfigTask.java` (2 secure-ветки + 2 plain-ветки) | `response.isSuccessful()` + `response.body().string()` без проверки тела; double-`response.body()` | `ResponseUtils.isOkBody(response)`; единый `body = ResponseUtils.body(response)` |

> В `GetServerConfigTask` оставшиеся `response.body().string()` **защищены** — им предшествует
> `ResponseUtils.isOkBody(response)` (проверяет и `isSuccessful`, и непустое тело).

### Валидация

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` **+** `:lib:compileReleaseJavaWithJavac` | ✅ EXIT=0 |
| `:app:assembleMasterRelease` | ✅ **BUILD SUCCESSFUL, 0 errors** (1 warning — preexisting layout), APK 9 065 330 байт |
| Аудит: `onReceive` с `try` | ✅ **12/12** (скрипт-проверка по всем `app/**` + `lib/**`) |
| Прямые `response.body()`/`response.isSuccessful()` без guard | ✅ **0** (кроме `ResponseUtils` и `SignatureInterceptor`, где `Request.body()`) |
| Живое устройство `RF8N90KMN9J` | ✅ установка `Success`; PID стабилен (23053 → 23053), `Update flow completed`, `RemoteLogWorker` → Worker result `SUCCESS`, логи/`DetailedInfo` выгружаются; **`FATAL`/NPE от лаунчера — 0** (NPE в логе — от `system_server`, pid 1371) |

---

## 0.0.30. `.clinerules/03-api-contracts.md` — дозаполнен фактическими контрактами

**Итог:** документ-реестр приведён к **фактическому коду backend**. Все прежние пометки
*(уточнить)* и неполные таблицы устранены; добавлены ранее отсутствовавшие разделы.

### Что сделано

| Раздел | Что зафиксировано |
|---|---|
| §2.1 | Фактические реализации `ServerResponse`: `ServerConfigResponse`/`DetailedInfoConfigResponse` наследуют; `PushResponse`/`RemoteLogConfigResponse` — **нет** (самостоятельные) |
| §2.2 | Реальный формат ошибок панели: плоские `{"message","status":"error"}` (`GlobalExceptionHandler`), `401/403 {"error":…}` в `AuthController`, enrollment → `{"status":"ERROR","message":…}`, роль `/error` в `permitAll()` |
| §3 | 12 эндпоинтов `/rest/**` (+ **R4a** `/rest/notification/polling/{number}`), реальные коды (R3 = `200`, не `204`), пустые тела R3–R12, пояснение про `{project}`-префикс (`SERVER_PROJECT = ""`) |
| §3.1 | Полный разбор `dto/hmdm/*`: `ServerConfig` (все поля + вложенные `Application`/`ApplicationSetting`/`RemoteFile`/`Action`), **таблица маппинга `CommandType` → `messageType`**, `RemoteLogConfigResponse`, `DetailedInfo`, `DetailedInfoConfig`, `DeviceInfo`, `LocationItem`; отмечены неиспользуемые DTO |
| **§3.2 (новый)** | MQTT-контракт: топики `<deviceId>`, `qmdm/commands/<deviceId>`, `qmdm/status/<deviceId>`, `topic-prefix = qmdm/`; push-payload объектом; MQTT — триггер, очередь забирается по REST |
| §4 | Реальная модель доступа: `SecurityConfig` (по ролям) **∩** `@PreAuthorize` (по authority `device:read|write|delete`, `command:send`, `stats:read`) |
| §4.1 | `AuthController`: register возвращает **тот же `LoginResponse`** (не «уточнить»); DTO login/register |
| §4.2 | `DeviceController` + `DeviceQrController`: 15 строк (D1–D13), фактический путь **`/bulk/group`** (было ошибочно `/bulk-group`), `/commands/pending`, `/ack`, `/configuration`, `/group`, `/import`, `/qr-payload`; полные `DeviceDTO`/`DeviceRequest`/`CommandDTO`/`CommandResult`/`BulkGroupRequest`; `CommandStatus`; опасные команды |
| §4.3 | `ConfigurationController`: таблица C1–C5, полный список «плоских» полей, соответствие Request↔Response для 5 дочерних коллекций, `mainApp` |
| §4.4 | `DeviceLogController`: таблица L1–L5, `DeviceLogEntryDto`, `DeviceLogFilter` (дефолты `page=0`, `size=50`, `sort=timestamp,desc`) |
| §4.5 | Реальный реестр: applications, versions, groups (`/export`,`/import`), files (`/upload`,`/upload-apk`,`/upload-apk-info`,`/delete`), **push → `/api/admin/push`** (было `/api/push *уточнить*`), stats, QR (часть `DeviceQrController`) |

### Ключевые расхождения, найденные и исправленные

1. **`/api/devices/bulk-group` → `/api/devices/bulk/group`** (PATCH, тела `BulkGroupRequest`).
2. **`/api/push` → `/api/admin/push`** (`/history`, `/send`).
3. **`D5 DELETE /api/devices/{id}`** — фактическая authority `device:delete` (не `device:write`).
4. **R3** отвечает `200`, а не `204` (контроллер использует `ResponseEntity.ok()`).
5. Существует **второй** эндпоинт push-polling: `/rest/notification/polling/{number}`.
6. `AuthController.register` возвращает `LoginResponse` (сразу сессия), а не «по политике».
7. Формат ошибок панели — плоский `{message,status}`, а не Spring `ProblemDetail`.

### Валидация

| Проверка | Результат |
|---|---|
| Источник сверки | ✅ контроллеры `controller/**` (12 файлов) + `dto/**`, `dto/hmdm/**`, `dto/auth/**`, `dto/log/**`, `dto/push/**` + `SecurityConfig` + `GlobalExceptionHandler` + `frontend/src/types/index.ts`/`api/*.ts` |
| Пометки `*(уточнить)*` в документе | ✅ **0** (осталась одна строка-декларация о том, что они устранены) |
| Структура документа | ✅ 6 разделов + добавлен §3.2; 540 строк |

---

## 0.0.29. SQLite-слой: декларативная схема + типизированные привязки (техдолг № 10–11)

**Итог:** схема клиентской БД стала **декларативной и идемпотентной**, устранён реальный баг
`deleteOldItems`, все привязки `execSQL` переведены со `String[]` на типизированные `Object[]`.
`DATABASE_VERSION` — **6 → 7**.

### Причина проблемы (корень fragility миграций)

`onCreate` создавал `info_history` **уже** с колонками памяти, а `onUpgrade` v1→v2 создавал
эту же таблицу повторно, а ветка v4 пыталась `ALTER TABLE ... ADD COLUMN` → у существующих
устройств получался `duplicate column name`. Дрейф схемы между `onCreate` и `onUpgrade`
(две независимые ветки описания одной схемы) и был источником сбоев.

### Что сделано

| Файл | Действие |
|---|---|
| `db/LogTable.java` | `CREATE TABLE IF NOT EXISTS`; `new String[]{…}` → `new Object[]{…}` (ts, level); **починен `deleteOldItems()`** — было `DELETE_FROM_LOGS` (`WHERE _id=?`) с `oldTs`, стало `DELETE_OLD_LOGS` (`WHERE ts < ?`) |
| `db/LogConfigTable.java` | `CREATE TABLE IF NOT EXISTS`; типизированные `Object[]`; `rawQuery` оставлен `String[]` (ограничение API) + пояснительный комментарий в `match` |
| `db/LocationTable.java` | `CREATE TABLE IF NOT EXISTS`; `ts`/координаты → `Object[]` (INTEGER/REAL) |
| `db/RemoteFileTable.java` | `CREATE TABLE IF NOT EXISTS`; типизированные `Object[]` |
| `db/InfoHistoryTable.java` | `CREATE TABLE IF NOT EXISTS`; типизированные `Object[]`; удалены неиспользуемые ALTER-константы/геттеры |
| `db/DatabaseHelper.java` | `DATABASE_VERSION` 6→7; **единый `applySchema(db)`** вызывается из `onCreate` **и** `onUpgrade`; идемпотентный **`ensureColumn(...)`** через `PRAGMA table_info` (замена сломанной упорядоченности `ALTER TABLE`); добавлен `import android.database.Cursor` |

### Ключевые технические факты

- `SQLiteDatabase.execSQL(sql, Object[])` даёт **нативную типизированную привязку**
  (`Integer`→INTEGER, `Long`→INTEGER, `Double`→REAL); `rawQuery` принимает **только** `String[]`.
- Единый источник истины схемы (`applySchema`) исключает дрейф `onCreate`↔`onUpgrade`;
  идемпотентность (`IF NOT EXISTS` + проверка колонок) делает порядок применения неважным.

### Валидация

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` | ✅ BUILD SUCCESSFUL, 0 errors |
| `:app:assembleMasterRelease` | ✅ BUILD SUCCESSFUL, **0 errors** (1 warning — preexisting, не связан), APK 9.07 МБ |
| Хост-валидация `temp/db_migration_check.py` (`sqlite3`) | ✅ **13/13 PASS**: fresh DB; v1→v7 **без `duplicate column`**; 3× идемпотентность; типизированные INTEGER/REAL + round-trip; аффинити-сравнение; починенный `deleteOldItems` |
| Живое устройство `RF8N90KMN9J` (миграция v6→v7) | ✅ установка `Success`, MainActivity запущена, **0** `SQLiteException`/`duplicate column`/`no such table`; `RemoteLogWorker` цикл `unsent: 1 → Logs are uploaded → unsent: 0` |

> 3 первоначальных «FAIL» в хостовом тесте были **ошибкой ожиданий теста** (сравнение списка
> с множеством), а не дефектом кода — скорректированы на сравнение множеств.

---

## 0.0.28. Sprint 6 (Партия 4, Direct Boot): `Confirm*Task` + `AsyncTask.execute` → `BackgroundRunner`

**Итог: миграция `AsyncTask` в Android-клиенте завершена полностью** — в коде не осталось ни
`extends AsyncTask`, ни `new AsyncTask`, ни `AsyncTask.execute` (только упоминания в Javadoc).

### Ключевое наблюдение, снявшее блокер

Ранее Партия 4 считалась «особой»: `ConfirmDeviceResetTask`/`ConfirmPasswordResetTask` и
`AsyncTask.execute(...)` в `PushNotificationProcessor` выполняются **в Direct Boot (locked-режиме)**,
где `WorkManager` недоступен (его состояние лежит в CE). Однако в качестве решения здесь выступает
не `WorkManager`, а **`BackgroundRunner`**, который построен на `java.util.concurrent.ExecutorService`
+ `android.os.Handler(Looper.getMainLooper())` — **оба доступны и до разблокировки** (не требуют CE).
Поэтому `BackgroundRunner` корректно работает и в locked-режиме, сохраняя семантику `AsyncTask`.

### Что сделано (Партия 4)

| Файл | Действие |
|---|---|
| `util/BackgroundRunner.java` | добавлен статический **`run(Runnable)`** — точный аналог `AsyncTask.execute(Runnable)`: тот же single-thread executor, без callback в главный поток; исключения логируются |
| `worker/PushNotificationProcessor.java` | 8× `AsyncTask.execute(() -> …)` → `BackgroundRunner.run(() -> …)` (uninstall/deleteFile/deleteDir/purgeDir/runCommand/reboot/resetPassword/wipeData); импорт `android.os.AsyncTask` → `util.BackgroundRunner` |
| `task/ConfirmDeviceResetTask.java` | `extends AsyncTask<…>` → `extends BackgroundRunner<…>` |
| `task/ConfirmPasswordResetTask.java` | то же |

Call-sites (`ConfigUpdater`, `PushNotificationProcessor.wipeData/confirmDeviceReset`) **не менялись** —
сигнатуры `doInBackground`/`onPostExecute`/`execute` идентичны.

### Валидация

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` | ✅ EXITCODE=0, BUILD SUCCESSFUL |
| `:app:assembleMasterRelease` | ✅ EXITCODE=0, BUILD SUCCESSFUL, **lint 0 errors** (1 warning — preexisting) |
| `AsyncTask` в коде | ✅ **0** (`extends`/`new`/`.execute`) — остался только в Javadoc |
| APK | ✅ `adb install -r` — Success, **Device Owner сохранён** |
| Unlocked-путь на устройстве (`RF8N90KMN9J`) | ✅ `Configuration updated` → `Device owner: true` → `Update flow completed` → `device info sent (HTTP 200)`, без крашей |

```
19:00:34.111 I/QurityMDM: QMDM Launcher 5.25-master started
19:00:35.401 I/QurityMDM: Configuration updated
19:00:35.445 I/QurityMDM: Device owner: true
19:00:36.480 V/QurityMDM: Update flow completed
19:00:36.595 I/QurityMDM: SendDeviceInfo: device info sent successfully (HTTP 200)
```

### ✅ Direct Boot (locked-режим) — проверено на устройстве (2026-11-13)

Проверка выполнена **с явного согласия владельца** (reboot — опасная операция по
`.clinerules/04-security-mdm.md` §3.1). Так как на устройстве не было экранного секрета
(`passwordQuality=0x0`), для входа в locked-фазу временно поставлен PIN (`locksettings set-pin`),
после проверки — снят (`locksettings clear`).

Методика: в locked-ветку `BootReceiver` добавлен **временный диагностический пробник**
(оба режима `BackgroundRunner`), затем — reboot без разблокировки. Пробник **удалён** после
проверки, финальный APK пересобран и установлен.

```
21:31:39.114 I/QurityMDM: Got the BOOT_RECEIVER broadcast, action: android.intent.action.LOCKED_BOOT_COMPLETED
21:31:39.124 I/QurityMDM: Locked boot detected (bootId=…), deferring heavy init until USER_UNLOCKED
21:31:39.127 I/QurityMDM: TEMP-PROBE: BackgroundRunner.run() executed in locked mode
21:31:39.128 I/QurityMDM: TEMP-PROBE: doInBackground() executed in locked mode
21:31:39.133 I/QurityMDM: TEMP-PROBE: onPostExecute(probe-ok) on main thread in locked mode
```

| Проверка (при `dumpsys user` = `RUNNING_LOCKED`, CE недоступен) | Результат |
|---|---|
| `BackgroundRunner.run(Runnable)` (fire-and-forget) | ✅ выполнился |
| `BackgroundRunner.execute()` → `doInBackground()` | ✅ выполнился (фоновый поток) |
| `BackgroundRunner.execute()` → `onPostExecute()` | ✅ выполнился (главный поток) |
| Процесс лаунчера в locked-режиме | ✅ жив (pid не менялся) |
| `LOCKED_BOOT_COMPLETED` → маркер в DE | ✅ («Locked boot detected») |
| Разблокировка → `USER_UNLOCKED` | ✅ `Configuration updated` → `Device owner: true` → `device info sent (HTTP 200)` |
| Краши (`FATAL`) в locked-фазе | ✅ **0** |

**Вывод:** `BackgroundRunner` (на `ExecutorService` + `Handler(getMainLooper())`) полностью
работоспособен в Direct Boot — подтверждено на живом устройстве. Замена `AsyncTask` в
Direct Boot-путях (`PushNotificationProcessor`, `Confirm*Task`) корректна.

**Состояние устройства восстановлено:** PIN снят, Device Owner сохранён, запущен финальный
APK (без пробника).

---


## 0.0.27. Sprint 6 (Партия 5): анонимные `new AsyncTask` → `util/BackgroundRunner`

**Цель:** перевести все анонимные `new AsyncTask<...>() { ... }` на `BackgroundRunner` (сигнатуры
### Актуализация документации (в рамках Партии 4)

| Документ | Что изменено |
|---|---|
| `.clinerules/01-android-client.md` §1.1 | было «Фоновые задачи — **только** WorkManager»; стало «WorkManager **или** `BackgroundRunner`» + критерий выбора + зафиксировано, что `AsyncTask` полностью выведен |
| `memory-bank/systemPatterns.md` §4 | структура клиента: `task/*Task` теперь «наследуют `util.BackgroundRunner`»; таблица воркеров дополнена `LocationSenderWorker`; добавлен подраздел `util/BackgroundRunner` (методы, семантика, Direct Boot) |
| `util/BackgroundRunner.java` | Javadoc: «Партии 3–5» (было «Партия 3») |

> Правило разграничения (зафиксировано в трёх местах: Javadoc класса, `systemPatterns.md`, `.clinerules/01`):
> **отложенная/гарантированная фоновая работа → `WorkManager`**;
> **«запрос → немедленное UI-продолжение», анонимный фон и Direct Boot-команды → `BackgroundRunner`**.

---


`doInBackground`/`onPostExecute`/`execute` идентичны — call-sites не менялись). В отличие от
Партии 4 (Direct Boot), эти задачи исполняются только на разблокированном устройстве / в UI-потоке.

### Предпроверка (важно)

Убедился, что **нигде** не используются `publishProgress` / `onProgressUpdate` / `onCancelled` /
`cancel()` / `isCancelled` (единственный `cancel()` в проекте — `Timer` в `StatusControlService`).
Это условие корректности замены: `BackgroundRunner` не имеет этих хуков, но они и не нужны.

### Что сделано (Партия 5)

| Файл | Кол-во | Что |
|---|---|---|
| `helper/ConfigUpdater.java` | 6 | `setDefaultLauncher`, `checkAndUpdateFiles`, `loadAndInstallFiles`, `loadAndInstallApplications`, `setActions`, `waitForInstallComplete` |
| `ui/MainActivity.java` | 5 | `startAppsAtBoot`, `setSelfAsDeviceOwner`, `setDefaultLauncherEarly`, `applyWallpaperFromUrl`, `applyLockWallpaper` |
| `helper/MigrationHelper.java` | 1 | `tryNewServer` |
| `ui/InitialSetupActivity.java` | 1 | `setDefaultLauncher` |
| **Итого** | **13** | `new AsyncTask<` → `new BackgroundRunner<`, импорты обновлены |

**Замена выполнена скриптом** (UTF-8 без BOM, CRLF сохранены) — кириллица проверена (mojibake = 0),
кодировка/переводы строк не пострадали.

### Валидация

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` | ✅ EXITCODE=0, BUILD SUCCESSFUL |
| `:app:assembleMasterRelease` | ✅ EXITCODE=0, BUILD SUCCESSFUL, **lint 0 errors** (1 warning — preexisting) |
| APK | ✅ `adb install -r` — Success, **Device Owner сохранён** |
| `FATAL` / `CalledFromWrongThread` / `BackgroundRunner: doInBackground failed` | ✅ **0** |
| Процесс после прогона | ✅ pid не менялся (без крашей/перезапуска) |

### Валидация на устройстве (`RF8N90KMN9J`, SM-A315F, `test3`)

```
18:50:41.828 I/QurityMDM: Configuration updated       ← GetServerConfigTask.onPostExecute
18:50:41.943 I/QurityMDM: Device owner: true          ← GetRemoteLogConfigTask.onPostExecute
18:50:42.380 D/QurityMDM: checkFactoryReset() called
18:50:42.417 I/QurityMDM: Showing content from setActions()  ← анонимная задача Партии 5
18:50:43.102 V/QurityMDM: Update flow completed        ← конец цепочки (setActions)
18:50:43.202 I/QurityMDM: SendDeviceInfo: device info sent successfully (HTTP 200)
```

**Доказательство главного потока:** в стеке предупреждения видно, что `ConfigUpdater$11.onPostExecute`
(бывший анонимный `AsyncTask` из `setActions`) вызывается через
`kz.qurity.mdm.launcher.util.BackgroundRunner$2$1.run` → `android.os.Handler.handleCallback` —
т.е. **в UI-потоке**, как и требовалось для продолжения пайплайна.

### Статус `AsyncTask` в клиенте (после Партии 5)

Осталось **только** Партия 4 (Direct Boot) — осознанно не тронуто:
- `task/ConfirmDeviceResetTask.java`, `task/ConfirmPasswordResetTask.java` (`extends AsyncTask`);
- `worker/PushNotificationProcessor.java` — 8× `AsyncTask.execute(...)` (locked-режим).

---


## 0.0.26. Sprint 6 (Партия 3): `task/` continuation-задачи → `util/BackgroundRunner`

**Выбор решения — по согласованию с владельцем.** Три оставшихся класса `task/` — не изолированный
фон, а **continuation-пайплайн** доставки конфигурации: `doInBackground()` делает запрос, а
`onPostExecute()` **в главном потоке** продолжает цепочку (`ConfigUpdater` → `uiNotifier.onConfigLoaded()`
→ `checkServerMigration()` / `Utils.reboot()`). Наивный перенос в `WorkManager` дал бы регресс
(потеря порядка, состояния `ConfigUpdater` в памяти, невозможность вернуть результат «сейчас же»
для диалога пароля/`reboot`).

Владельцем выбран **низкорисковый вариант**: новый helper `BackgroundRunner` вместо `AsyncTask`
(убирает legacy-API, полностью сохраняет поведение и порядок).

### Что сделано (Партия 3)

| Файл | Действие |
|---|---|
| `util/BackgroundRunner.java` | **новый** helper — замена `AsyncTask`: `abstract doInBackground(Params...)` + `onPostExecute(Result)`; **single-thread executor** (воспроизводит serial-семантику `AsyncTask` API 11+), `onPostExecute` — через `Handler(Looper.getMainLooper())`; при исключении в фоне `onPostExecute` не вызывается, но причина **логируется** (в отличие от «молчаливого» `AsyncTask`); сигнатура `execute(Params...)` совпадает с `AsyncTask` |
| `task/GetServerConfigTask.java` | `extends AsyncTask<...>` → `extends BackgroundRunner<...>` |
| `task/GetRemoteLogConfigTask.java` | то же |
| `task/ConfirmRebootTask.java` | то же |
| call-sites | **не менялись** (`ConfigUpdater` ×3, `MainActivity.checkAdministratorPassword`): сигнатуры `doInBackground`/`onPostExecute`/`execute` идентичны |

**Документированное разграничение:** `BackgroundRunner` — только для «запрос → немедленное
продолжение в UI»; для отложенной/гарантированной фоновой работы — по-прежнему `WorkManager`
(`RemoteLogWorker`, `SendDeviceInfoWorker`, `LocationSenderWorker`) — см. Javadoc класса.

### Валидация

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` | ✅ EXITCODE=0, BUILD SUCCESSFUL |
| `:app:assembleMasterRelease` | ✅ EXITCODE=0, BUILD SUCCESSFUL, **lint 0 errors** (1 warning — preexisting) |
| APK | ✅ `adb install -r` — Success, **Device Owner сохранён** |
| `FATAL` / `CalledFromWrongThread` / `BackgroundRunner: doInBackground failed` | ✅ **0** |

### Валидация на устройстве (`RF8N90KMN9J`, SM-A315F, `test3`) — сквозной успешный путь

Во время проверки прод `hmdm.qrity.kz` был **недоступен по TCP** (443/31000 → `Connection refused`,
подтверждено и с устройства, и с ПК; ICMP проходил) — это внешний сбой, не связанный с кодом
(рефакторинг `AsyncTask → ExecutorService` физически не может вызвать отказ TCP). После
восстановления сервера прогон дал полный успешный путь:

```
17:23:06.536 I/QurityMDM: Configuration updated     ← GetServerConfigTask.onPostExecute (main thread)
17:23:07.337 I/QurityMDM: Device owner: true        ← GetRemoteLogConfigTask.onPostExecute (main thread)
17:23:07.861 D/QurityMDM: checkFactoryReset() called ← продолжение пайплайна (ConfirmReboot-ветка)
17:23:08.482 V/QurityMDM: Update flow completed      ← конец цепочки (setActions.onPostExecute)
```

| Проверка | Результат |
|---|---|
| Доставка конфигурации (`GetServerConfigTask`) | ✅ `Configuration updated` |
| Продолжение в главном потоке (`GetRemoteLogConfigTask`) | ✅ `Device owner: true` (UI-колбэк отработал) |
| Продолжение пайплайна (`ConfirmReboot`-ветка) | ✅ `checkFactoryReset() called` → `Update flow completed` |
| Порядок/сериализация задач | ✅ сохранены (single-thread executor) |
| Обработка сетевого сбоя (прод лежал) | ✅ `Failed to update config: network error` → корректный переход к следующему шагу, без краша |

### Осталось (Sprint 6)

- **Партия 4 (Direct Boot, осторожно)** — `task/ConfirmDeviceResetTask`, `task/ConfirmPasswordResetTask`:
  вызываются из `PushNotificationProcessor` в locked-режиме (WorkManager там недоступен) → требуется
  отдельное решение (не «в лоб»).
- **Партия 5** — анонимные `new AsyncTask`: `ConfigUpdater` ×6, `MainActivity` ×5, `MigrationHelper` ×1,
  `InitialSetupActivity` ×1 (часть можно перевести на `BackgroundRunner` тем же приёмом).

> **Примечание:** `util/BackgroundRunner.java`, `util/ImageLoader.java` и `worker/LocationSenderWorker.java`
> содержат слово `AsyncTask` только в Javadoc-комментариях (greppable, не код).

---


## 0.0.25. Sprint 6 (Партия 2): `pro/LocationSender` (AsyncTask) → `worker/LocationSenderWorker`

**Цель:** продолжить миграцию пофайлово; выбрана следующая изолированная цель —
отправка геолокации (чистый fire-and-forget, без UI и без Direct Boot-критичности).

### Решение по риску

При анализе подтвердилось: оставшиеся классы в `task/` **нельзя** мигрировать простой заменой —
их `onPostExecute` вызывает UI-колбэки (`uiNotifier.onConfigLoaded()`, `onPoliciesUpdated()`,
`onConfigUpdateComplete()`) и продолжения пайплайна, которые обязаны исполняться в главном потоке
(иначе `CalledFromWrongThreadException`). Классы `ConfirmDeviceResetTask`/`ConfirmPasswordResetTask`
работают в **Direct Boot**. Поэтому Партия 2 = `pro/LocationSender` (`AsyncTask.execute(...)`).

### Что сделано (Партия 2)

| Файл | Действие |
|---|---|
| `worker/LocationSenderWorker.java` | **новый** `Worker` (эталон — `RemoteLogWorker`): `scheduleUpload()` (`OneTimeWorkRequest`, `enqueueUniqueWork` + `ExistingWorkPolicy.KEEP` — защита от «шторма» задач); пачка `RECORDS_UPLOAD_LIMIT=10`; цикл с предохранителем `MAX_BATCHES_PER_RUN=50`; guard `StorageHelper.isUserUnlocked`; primary→secondary; паттерн «очередь → отправка → удаление»; `Result.retry()` при сбое |
| `worker/LocationSenderWorker.sendPendingLocations(Context)` | публичный статический вход для переиспользования из `DetailedInfoWorker` |
| `pro/LocationSender.java` | удалён весь код `AsyncTask`+отправки; `processLocation()` теперь пишет координату в БД и вызывает `LocationSenderWorker.scheduleUpload(context)`; класс сократился со ~90 до ~45 строк |
| `pro/LocationSenderExternal.java` | **удалён** (декомпилированный synthetic-класс, больше не нужен) |
| `pro/worker/DetailedInfoWorker.java` | `LocationSender.getInstance().lambda$processLocation$0$LocationSender(ctx)` → `LocationSenderWorker.sendPendingLocations(ctx)`; убрана неиспользуемая константа `RECORDS_UPLOAD_LIMIT`; импорт `pro.LocationSender` → `worker.LocationSenderWorker` |

**Побочный эффект:** убран вызов synthetic-метода `lambda$processLocation$0$LocationSender`
(наследие декомпиляции) — код стал читаемым и корректно рефакторится.

### Валидация

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` | ✅ EXITCODE=0, BUILD SUCCESSFUL |
| `:app:assembleMasterRelease` | ✅ EXITCODE=0, BUILD SUCCESSFUL, **lint 0 errors** (1 warning — preexisting) |
| APK | ✅ `adb install -r` — Success, **Device Owner сохранён** |
| `ClassNotFoundException` / ошибки инстанцирования | ✅ 0 |

### Валидация на устройстве (`RF8N90KMN9J`, SM-A315F, `test3`)

> На этом устройстве нет app-preference `location_update_time` в конфигурации, поэтому
> `ProUtils.processLocation()` штатно очередь не наполняет (предсуществующее поведение, не
> связано с миграцией). Для сквозной проверки очередь была наполнена напрямую (устройство с root),
> затем процесс перезапущен — и `DetailedInfoWorker` вызвал новый код.

```
16:50:15.295 V/QurityMDM: LocationSender: 3 items sent
16:50:15.594 I/WM-WorkerWrapper: Worker result SUCCESS for Work
             [ tags={ kz.qurity.mdm.launcher.pro.worker.DetailedInfoWorker, ... } ]
```

| Проверка | Результат |
|---|---|
| `sendPendingLocations()` из `DetailedInfoWorker` | ✅ **3 записи отправлены**, `SUCCESS` |
| Паттерн «очередь → отправка → удаление» | ✅ таблица `locations` после отправки — **0 строк** |
| Сборка/деплой | ✅ Device Owner сохранён, MQTT/конфигурация работают |
| Тестовые артефакты | ✅ удалены (БД, /sdcard-копии); устройства не затронуты |

### Осталось (Sprint 6, следующие партии)

- `task/`: `GetServerConfigTask`, `GetRemoteLogConfigTask`, `ConfirmRebootTask` — их `onPostExecute`
  дёргает UI-колбэки/пайплайн в главном потоке → требуется аккуратный перенос с `Handler(Looper.getMainLooper())`
  или колбэк-паттерн (отдельная сессия).
- `task/`: `ConfirmDeviceResetTask`, `ConfirmPasswordResetTask` — **Direct Boot**, не мигрировать «в лоб».
- Анонимные `new AsyncTask` / `AsyncTask.execute(...)`: `ConfigUpdater` ×6, `MainActivity` ×5,
  `PushNotificationProcessor` ×8 (Direct Boot-путь), `MigrationHelper`, `InitialSetupActivity`.

---

## 0.0.24. Sprint 6 (Партия 1): `SendDeviceInfoTask` (AsyncTask) → `worker/SendDeviceInfoWorker`

**Цель:** начать миграцию `AsyncTask` → WorkManager пофайлово, с низкорисковых путей
(задача выбрана владельцем: «Sprint 6: миграция AsyncTask → WorkManager … низкорисковые классы task/»).

### Решение по риску (важно для следующих партий)

Перед началом работы выяснилось: **не все** `task/`-классы «низкорисковые» (вопреки ожиданию).
`ConfirmDeviceResetTask` / `ConfirmPasswordResetTask` вызываются из `PushNotificationProcessor`
**в Direct Boot (locked-режиме)** (`isLockedBootSupported()` → `wipeData` / `passwordReset`),
а WorkManager хранит своё состояние в CE и **до разблокировки недоступен**. Их миграция «в лоб»
сломала бы фичу `wipe` / `passwordReset` (§0.0.13). Поэтому они (как и `ConfirmRebootTask`, и
`AsyncTask.execute(...)` внутри `PushNotificationProcessor`) **исключены** из Партии 1.

> **Правило для Sprint 6:** мигрировать можно только пути, которые гарантированно исполняются
> на **разблокированном** устройстве и/или уже имеют guard `StorageHelper.isUserUnlocked()`
> в начале `doWork()`. Пути Direct Boot (locked-режим) — не мигрировать без отдельного решения.

### Что сделано (Партия 1)

| Файл | Действие |
|---|---|
| `worker/SendDeviceInfoWorker.java` | **новый** `Worker` (эталон — `RemoteLogWorker`): `scheduleOnce()` (`OneTimeWorkRequest`, `enqueueUniqueWork` + `ExistingWorkPolicy.REPLACE`) и `schedulePeriodic()` (`PeriodicWorkRequest` 15 мин, `enqueueUniquePeriodicWork` + `ExistingPeriodicWorkPolicy.REPLACE`); тег `Const.WORK_TAG_COMMON`; `Constraints` = `NetworkType.CONNECTED`; guard `StorageHelper.isUserUnlocked`; primary→secondary; логи через `RemoteLogger` |
| `task/SendDeviceInfoTask.java` | **удалён** (AsyncTask-версия) |
| `ui/MainActivity.java` | вложенный `MainActivity.SendDeviceInfoWorker` **удалён** (устранение дублирования, DRY); `sendDeviceInfoAfterReconfigure()` → `SendDeviceInfoWorker.scheduleOnce()`, `scheduleDeviceInfoSending()` → `SendDeviceInfoWorker.schedulePeriodic()`; убраны ставшие неиспользуемыми импорты (`ServerService`, `ResponseUtils`, `SendDeviceInfoTask`, `ResponseBody`, `Response`, `TimeUnit`, `Worker`, `WorkerParameters`, `WorkManager`, `PeriodicWorkRequest`, `ExistingPeriodicWorkPolicy`) и константы (`SEND_DEVICE_INFO_PERIOD_MINS`, `WORK_TAG_DEVICEINFO`) |

**До:** одна и та же сетевая операция была продублирована в двух местах (`task/SendDeviceInfoTask`
в `MainActivity` и вложенный `MainActivity.SendDeviceInfoWorker` для периодики).
**После:** единая точка — `worker/SendDeviceInfoWorker`.

### Валидация

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` | ✅ EXITCODE=0, BUILD SUCCESSFUL |
| `:app:assembleMasterRelease` | ✅ EXITCODE=0, BUILD SUCCESSFUL, **lint 0 errors** (1 warning — preexisting, `InstallUtils.java:424` PendingIntent mutability) |
| APK | ✅ `app-master-release.apk` (9.06 МБ), подпись сверена (`c8a2e9bc…`) — `adb install -r` прошёл, **Device Owner сохранён** |
| **Живое устройство `RF8N90KMN9J`** (SM-A315F, `test3`, `RUNNING_UNLOCKED`) | ✅ **проверено 2026-11-13** |

### Валидация на устройстве (логи `QurityMDM`)

```
16:21:00.495 I/QurityMDM: SendDeviceInfoWorker: periodic send scheduled (15 mins)
16:21:01.644 I/QurityMDM: SendDeviceInfoWorker: one-time send scheduled
16:21:02.336 I/QurityMDM: SendDeviceInfo: device info sent successfully (HTTP 200)
16:21:02.340 I/WM-WorkerWrapper: Worker result SUCCESS for Work
             [ tags={ kz.qurity.mdm.launcher.worker.SendDeviceInfoWorker, kz.qurity.mdm.launcher } ]
```

| Проверка | Результат |
|---|---|
| Разовая отправка (`scheduleOnce`) | ✅ поставлена и выполнена, результат `SUCCESS` |
| Периодическая (`schedulePeriodic`) | ✅ поставлена (15 мин), job в JobScheduler с constraints `TIMING_DELAY CONNECTIVITY` |
| Фактическая отправка | ✅ **HTTP 200** (primary, `hmdm.qrity.kz`) |
| Замена старого WorkSpec (вложенный класс) | ✅ бесшовно — тег `WORK_TAG_DEVICEINFO` сохранён, дубликата job'а нет (в JobScheduler ровно 4 периодические работы) |
| `ClassNotFoundException` / ошибки инстанцирования воркера | ✅ **0** |
| Device Owner / MQTT / лаунчер | ✅ сохранён; `MQTT connection established`; процесс работает как HOME-лаунчер |
| Загрузка `SendDeviceInfoWorker` изменённым APK | ✅ подтверждена (лог-строки видны только в новой сборке) |

**Замечание по методике:** `am force-stop` для `kz.qurity.mdm.launcher` **игнорируется** (`Ignoring request to force stop protected package`) — пакет защищён как Device Owner/launcher, поэтому после `install -r` процесс нужно перезапускать (`am crash`/`kill`), иначе старый код остаётся в памяти.

### Осталось (Sprint 6, следующие партии)

- `task/`: `GetServerConfigTask`, `GetRemoteLogConfigTask`, `ConfirmRebootTask`,
  `ConfirmDeviceResetTask`, `ConfirmPasswordResetTask` (последние два — только с сохранением
  работы в Direct Boot).
- Анонимные `new AsyncTask` и `AsyncTask.execute(...)`: `ConfigUpdater` ×6, `MainActivity` ×5,
  `PushNotificationProcessor` ×8 (fire-and-forget), `MigrationHelper`, `LocationSender`, `InitialSetupActivity`.
  Часть из них (`PushNotificationProcessor`) — в Direct Boot-пути, мигрировать осторожно.

---


## 0.0.23. Строгий режим HMAC-подписи включён на проде (`require-signature: true`)

**Предыстория:** после включения подписи клиента (§0.0.22) и выравнивания `shared-secret`
перешли к строгому режиму. Парк — **одно устройство** (`test3`, по подтверждению владельца),
риск отката «старых» устройств отсутствует.

### Что сделано

1. В прод-`application.yml` (`/home/hmdm/qmdm/backend/src/main/resources/`) добавлена строка
   `require-signature: true` (сразу после `shared-secret`, идемпотентный python-патч; бэкап
   `application.yml.bak_reqsig_*`). YAML провалидирован (`yaml.safe_load` → `require-signature = True`).
2. Backend пересобран (`docker build`) и пересоздан `--no-deps` (**только** `qmdm-backend`).

### Валидация (строгий режим)

| Проверка | Результат |
|---|---|
| Неподписанный запрос (`GET /rest/notifications/device/test3` без заголовков) | ✅ **HTTP 401** (`Rejected unsigned request`) |
| Подписанный запрос (HMAC-SHA256 тем же секретом) | ✅ **HTTP 200** `{"status":"OK"}` (`Signature validated successfully`) |
| **Реальное устройство `test3`** | ✅ `Signature validated successfully for: GET /rest/plugins/devicelog/log/rules/test3` (validated: 2, **rejected: 0**) |
| `require-signature` в работающем jar | ✅ `require-signature: true` |
| helpdesk (`crm.qurity.kz`) / qurity-site | ✅ не перезапускались (Up 5 weeks) |
| qmdm-backend | ✅ Up (healthy) |

**Порядок раскатки безопасности завершён:** backend HMAC-SHA256 на проде → клиент подписывает
(наблюдение) → выравнен секрет → **строгий режим включён**. Теперь `/rest/**` без валидной
подписи отклоняется.

**Остаётся за владельцем:** ротация `shared-secret` (значение ранее засветилось, §0.0.21a) —
при ротации обновить обе стороны и пересобрать APK парка. Плюс отмечу: `SEND_SIGNATURE` привязан
к сборке APK, поэтому будущие устройства парка должны собираться с `QMDM_SEND_SIGNATURE=true`
(иначе не смогут подключиться к серверу в строгом режиме).

---

## 0.0.22. Подпись запросов клиента включена + выровнен `shared-secret` на проде

**Цель пункта:** включить `QMDM_SEND_SIGNATURE=true` на клиенте в режиме наблюдения и проверить логи сервера.

### Ход работ

1. **Клиент:** `QMDM_SEND_SIGNATURE=true` в `qurity-mdm-android/local.properties`; собран
   `assembleMasterRelease` (0 errors); подпись APK сверена с установленной
   (SHA256 `C8:A2:E9:…:2A:B8` — совпала); установлен на тестовое устройство
   `SM-A315F` (`test3`) через `adb install -r`; **Device Owner сохранён**.

2. **Находка (наблюдение сработало):** в логах прода появились `Invalid signature` —
   клиент **подписывает**, но подпись не совпадает. Сравнение секретов (солёные хеши,
   значения не выводились):
   - клиент `QMDM_REQUEST_SIGNATURE` — **43 символа**;
   - сервер `qmdm.security.shared-secret` (прод, **inline** в `application.yml`) — **11 символов**.

3. **Причина:** на проде секрет задан inline-литералом (не `${QMDM_SHARED_SECRET}`), т.к.
   `application.yml` при прошлом выкате осознанно не перезаписывался → изменение Sprint 1
   до прода не дошло.

4. **Решение (Вариант A, по согласованию владельца):** серверный `shared-secret` заменён на
   значение клиента (передано на сервер через stdin, значение не печаталось; бэкап
   `application.yml.bak_*`; секрет — base64url, безопасен для YAML). Backend пересобран
   (`docker build`) и пересоздан `--no-deps` (**только** `qmdm-backend`).

### Валидация

| Проверка | Результат |
|---|---|
| Секреты совпадают (hash) | ✅ client `3e1b0939…` == server `3e1b0939…` (43 симв.) |
| Прямой тест (HMAC серверным секретом изнутри backend) | ✅ `Signature validated successfully for: GET /rest/notifications/device/__probe__` |
| **Реальные запросы устройства `test3`** | ✅ `Signature validated successfully for: GET /rest/plugins/devicelog/log/rules/test3`, `POST /rest/public/sync/info`; `Device info received: deviceId=test3` |
| `Invalid signature` от `test3` | ✅ **0** |
| helpdesk/qurity-site | ✅ не перезапускались (Up 5 weeks) |

**Статус:** пункт 1 закрыт. Следующий шаг (строгий режим `QMDM_REQUIRE_SIGNATURE=true`) —
только после подтверждения, что **весь парк** подписывает запросы.

**Замечание по безопасности:** секрет выровнен «в стороны клиента» (43 симв.), но ранее
он **засветился в выводе** (см. §0.0.21a) → **ротация остаётся рекомендованной** (новый секрет
на обеих сторонах + пересборка APK парка).

---

## 0.0.21. Прод-деплой: backend (HMAC-SHA256 + MapStruct) и frontend на hmdm.qrity.kz

**Сервер:** `hmdm@192.168.2.100`, путь `/home/hmdm/qmdm` (Ubuntu, Docker 29.3.0, Compose v5.1.0).
Это **общий prod**: в одном compose также `qurity.kz` и `crm.qurity.kz` (helpdesk) + edge-nginx.

### Что выкачено (хирургически, только код)

| Область | Изменения |
|---|---|
| Backend | 16 файлов: `HmacSignatureValidator` (**SHA1→SHA256**), `HmacSignatureFilter`, `SecurityConfig`, `CachedBodyHttpServletRequest` (новый), `mapper/*` (6, MapStruct), `DeviceDTO`/`GroupDTO`/`CommandDTO`/`PushHistoryDto`, `ApplicationService`/`ApplicationVersionService` |
| Frontend | 23 файла: ESLint-чистка (Sprint 4) — `auth.ts`, `apiError.ts` (новые), `DevicesTable`, `PushMessages`, `ConfigurationForm`, `AuthContext` и др. |
| compose | Точечный патч: добавлены `RABBITMQ_HOST/PORT/USER/PASSWORD/VHOST` в сервис `backend` (idempotent, backup `.bak_*`) |

**НЕ трогались** (сознательно, чтобы не сломать общий сервер):
`application.yml` (inline `shared-secret`/пароли/URL), `frontend/nginx.conf` (мультидоменный), `docker-compose.yml` целиком (superset: helpdesk+site+qmdm).

### Обходы проблем сборки на сервере

1. **buildx entitlement:** `docker compose build` требует `--allow=network.host` (в build-секциях `network: host`). Обойдено прямой сборкой `docker build -t …`.
2. **OOM при `npm ci`:** у сервера всего **1.9 ГБ RAM / ~579 МБ free** → `npm ci` падал («Exit handler never called», нет native binding `@tailwindcss/oxide`). Решение: собрать FE **локально** (Docker Desktop), извлечь `dist`, а образ на сервере собрать из `dist` + **серверного** `nginx.conf` (без npm).
3. **Имена образов:** compose ждёт `qmdm-backend:latest` (дефис) — протегированы обе нотации.
4. Пересоздание только целевых контейнеров: `docker compose up -d --no-build --no-deps --force-recreate backend frontend`.

### Валидация (после деплоя)

| Проверка | Результат |
|---|---|
| `docker ps` | ✅ `qmdm-backend Up (healthy)`, `qmdm-frontend Up` |
| `/actuator/health` | ✅ `UP` — db=PostgreSQL, rabbit=3.12.14, redis=7.4.9, diskSpace, ping |
| Логи backend | ✅ без `ACCESS_REFUSED`/exception; `HmacSignatureFilter` в цепочке |
| `POST /api/auth/login` через edge | ✅ `401 {"error":"Invalid username or password"}` (панель работает) |
| `GET /rest/notifications/device/...` через edge | ✅ `200 {"status":"OK"}` (эндпоинты устройств работают) |
| `crm.qrity.kz`, `qurity.kz` через edge | ✅ `200`, **контейнеры helpdesk/site не перезапускались** (Up 5 weeks) |
| `mapper/` в `app.jar` | ✅ 13 записей; `HmacSHA256` в образе |
| HMAC режим | `require-signature=false` (**наблюдение**) → устройства не затронуты |

### Откат (подготовлен, не потребовался)

- Исходники: `/home/hmdm/qmdm_src_backup_YYYYMMDD_HHMMSS.tar.gz`
- Образы: теги `qmdm_backend:pre_deploy_*`, `qmdm_frontend:pre_deploy_*`
- compose: `/home/hmdm/qmdm/docker-compose.yml.bak_*`

---

## 🔴 0.0.21a. ИНЦИДЕНТ БЕЗОПАСНОСТИ: серверный секрет засветился в выводе

> **СТАТУС: ✅ ЗАКРЫТ (2026-11-15).** Владелец подтвердил, что засветившийся секрет был
> **временным, не боевым** — ротация не требуется (см. §0.0.43).

**Что произошло:** при разведке прода значение `qmdm.security.shared-secret` (inline в серверном
`backend/src/main/resources/application.yml`) **попало в stdout** моей команды `grep`. Значение **не
повторяю**.

**Класс секрета:** общий секрет HMAC-подписи запросов устройств (`/rest/**`).
**Где мог оказаться:** лог терминала этой сессии / результат инструмента.
**Статус:** зафиксировано, **значение не раскрывалось повторно**.

**Рекомендация владельцу (ротация — решение владельца, см. `04-security-mdm.md` §9):**
1. Сгенерировать новый `shared-secret` (`SecureRandom`), положить в `application.yml` прода.
2. Синхронно обновить `QMDM_REQUEST_SIGNATURE` в `qurity-mdm-android/local.properties` и **перевыпустить APK** (иначе подпись разойдётся).
3. Перезапустить backend; при `require-signature=false` устройства не пострадают в переходный период.

**Урок:** на проде не выводить строки конфигов целиком — маскировать `secret|password|token` до печати
(в этой сессии маскирование применялось позже, но одна строка успела уйти в вывод).

---

## 0.0.20. Исправлено: backend был unhealthy — не проброшены RabbitMQ-креды в compose

**Симптом:** локальный стек поднят, но `qmdm-backend` — `unhealthy` (health = **503 SERVICE_UNAVAILABLE**), в логах повторяется:
```
com.rabbitmq.client.AuthenticationFailureException:
ACCESS_REFUSED - Login was refused using authentication mechanism PLAIN
```

**Корень:** в `docker-compose.yml` сервису `backend` были проброшены креды PostgreSQL /
Redis / MQTT, но **НЕ** `RABBITMQ_USER` / `RABBITMQ_PASSWORD`. При этом сервис `rabbitmq`
создаётся с `${RABBITMQ_USER:-qmdm}` / `${RABBITMQ_PASSWORD:-qmdm123}`, а `.env` задаёт
**реальный** пароль. Backend же брал из `application-docker.yml` дефолт (`qmdm/qmdm123`) →
несовпадение пароля → отказ аутентификации → health `DOWN` → контейнер `unhealthy`.

**Исправление** (`docker-compose.yml`, сервис `backend`): добавлены согласованные с сервисом
`rabbitmq` переменные —
```yaml
RABBITMQ_HOST: rabbitmq
RABBITMQ_PORT: 5672
RABBITMQ_USER: ${RABBITMQ_USER:-qmdm}
RABBITMQ_PASSWORD: ${RABBITMQ_PASSWORD:-qmdm123}
RABBITMQ_VHOST: /
```

**Почему это важно для прода:** тот же дефицит env сломал бы backend и на боевом контуре
(если RabbitMQ там не с дефолтным паролем). Это блокировало выкат.

### Валидация (локально, Docker Desktop)

| Проверка | Результат |
|---|---|
| `docker compose up -d --build backend` | ✅ контейнер пересоздан |
| `docker ps` | ✅ `qmdm-backend \| Up (healthy)` — **был unhealthy** |
| `GET /actuator/health` | ✅ `status=UP`; db=UP (PostgreSQL), rabbit=UP (3.12.14), redis=UP (7.4.12), diskSpace=UP, ping=UP |
| Логи backend | ✅ `ACCESS_REFUSED` отсутствует |
| `GET http://localhost:3000` | ✅ `200` (frontend nginx) |

---

## 0.0.19. Сделано: Sprint 5 — аудит stateful-API, ADR по Room, MapStruct

### 1. Аудит stateful-API Android (техдолг № 2.3 — закрыт)

**Новый документ:** `memory-bank/stateful-api-audit.md`.

- **20 модифицирующих вызовов** Android API классифицированы: 🔒 защищено в коде (guard/флаг) ·
  ✅ идемпотентно · ⚠️ замечание.
- **3 исторических инцидента** (уже устранены): `setResetPasswordToken` (уничтожал токен),
  `setPasswordMinimum*` (протекали между режимами), `setLockTaskFeatures` (маска).
- **2 открытых замечания:** `autoSetAccessibilityPermission()` перезаписывает весь список
  accessibility-сервисов; `setOrientation` может пересоздавать активити.
- **Ключевой вывод:** почти все DPM-вызовы уже защищены проверками состояния/флагами
  (`is*`/`get*`/`resetTokenIssued`) — системных дыр не обнаружено.

### 2. Отказ от Room (обоснование — закрыто)

**Новый документ:** `memory-bank/adr-001-no-room.md` (ADR-001, статус «Принято»).

6 аргументов: малый объём (~700 строк / 5 таблиц), риск смешивания схем в одной БД,
Direct Boot / DE-хранилище, офлайн-доступность `room-compiler`, корректная type affinity SQLite,
работающий паттерн «очередь → отправка → удаление». Условия пересмотра: >3 новых таблиц,
связи, реактивность.

### 3. MapStruct для DTO (backend)

**Новый пакет `com.qmdm.mapper/`** — 6 мапперов (`componentModel="default"`,
статический `INSTANCE` через `Mappers.getMapper`):

| Маппер | Сущность → DTO | Особенность |
|---|---|---|
| `DeviceMapper` | `Device` → `DeviceDTO` | `locked` нормализован `Boolean.TRUE.equals(...)` (`@Mapping` expression) |
| `GroupMapper` | `Group` → `GroupDTO` | `deviceCount` — `@Mapping(ignore=true)` (проставляет сервис) |
| `CommandMapper` | `Command` → `CommandDTO` | по имени |
| `PushHistoryMapper` | `PushHistory` → `PushHistoryDto` | по имени |
| `ApplicationMapper` | `Application` → `ApplicationResponse` | `pkg` → `packageName` |
| `ApplicationVersionMapper` | `ApplicationVersion` → `ApplicationVersionResponse` | `applicationId` из `application.id` (вложенно) |

**Стратегия (низкий риск):** ручные фабрики `DeviceDTO.fromEntity` / `GroupDTO.fromEntity` /
`CommandDTO.fromEntity` / `PushHistoryDto.from` и приватные `toResponse` в
`ApplicationService`/`ApplicationVersionService` **делегируют** в мапперы. Call-sites
и `@InjectMocks`-тесты **не изменялись** → контракты API и поведение идентичны.

**Важно:** `lombok-mapstruct-binding:0.2.0` **уже** присутствует в `annotationProcessor`
(подтянут freefair-плагином Lombok) — связка Lombok↔MapStruct работает без правок `build.gradle`.

### Валидация

| Проверка | Результат |
|---|---|
| `backend: gradlew compileJava` | ✅ BUILD SUCCESSFUL (сгенерированы 6 `*MapperImpl`) |
| `backend: gradlew test` | ✅ **30 тестов, 0 failures** (8+6+5+5+6) |
| `backend: gradlew bootJar` | ✅ BUILD SUCCESSFUL |
| Сгенерированный код (spot-check) | ✅ `locked` нормализован; `applicationId` ← `application.id` с null-guard; `deviceCount` не тронут; `pkg`→`packageName` |

---

## 0.0.18. Сделано: Sprint 4 техдолга — фронтенд чист (ESLint 89→0, `tsc` 0 ошибок) + индексы SQLite

### 1. Frontend: разобраны ВСЕ замечания ESLint (техдолг № 16 — закрыт)

| Было | Стало | Правило |
|---|---|---|
| 89 | **0** | всего |
| 55 | 0 | `@typescript-eslint/no-explicit-any` |
| 13 | 0 | `react-hooks/set-state-in-effect` |
| 11 | 0 | `@typescript-eslint/no-unused-vars` |
| 5 | 0 | `react-hooks/static-components` |
| 1 | 0 | `react-hooks/rules-of-hooks` |
| 1 | 0 | `react-hooks/purity` |
| 1 | 0 | `react-refresh/only-export-components` |
| 1 | 0 | `no-useless-escape` / `no-unused-expressions` |

**Ключевые решения:**

1. **Типизация ошибок API — DRY.** Новый `frontend/src/utils/apiError.ts`:
   `getApiErrorMessage(error: unknown, fallback: string)` — безопасно извлекает
   `response.data.message` → `response.data.error` → `message` → `fallback` без `any`.
   Применён вместо `catch (err: any)` в `DevicesTable`, `ImportDevicesModal`,
   `admin/Groups`, `Applications`, `PushMessages` (+ одна изолированная `catch {}`).

2. **`set-state-in-effect` → guard в рендере.** Все 13 случаев — «сбросить/синхронизировать
   state при смене пропа/данных» — переведены на рекомендованный React-паттерн
   (сравнение с shadow-state в теле рендера + `setState` при расхождении):
   `DevicesTable` (сброс выбора), `DeviceDetail` (сброс страницы, синхронизация
   config/group), `Devices` (синхронизация поиска), `PushMessages` (сброс страницы,
   шаблон payload), `MainLayout` (открытие подменю админа), `ConfigurationForm`
   (загрузка конфигурации в форму), `AuthContext` (убрана асинхронная инициализация).
   Побочно всплыл `react-hooks/purity`: `Date.now()` в рендере заменён на чистое
   `file.lastUpdate ?? 0`.

3. **`rules-of-hooks`.** В `ConfigurationForm` условный вызов
   `isEdit ? useConfiguration(id!) : {…}` заменён на безусловный
   `useConfiguration(id ?? '')` (хук `enabled` сам не делает запрос для нового).

4. **`only-export-components`.** Хук и тип контекста вынесены из
   `contexts/AuthContext.tsx` в новый `contexts/auth.ts` (без JSX); `AuthContext.tsx`
   теперь экспортирует только компонент `AuthProvider`. Обновлены импорты в
   `App.tsx`, `MainLayout.tsx`, `Login.tsx`.

5. **`no-explicit-any` (45 мест).** Типизированы helper-компоненты (`InputField`,
   `Toggle`, `SelectField`), `allApplications: Application[]`, `AttachmentItem`,
   `ActionsMapEntry`, `SendPushModalProps` (`Device[]`/`Configuration[]`/`Group[]`),
   `editingApp: Application | null`, `archType` — через типы из `types/index.ts`;
   в остатке — точечные `unknown` вместо `any`.

### 2. Android: индексы SQLite по `ts` (техдолг № 4.1 — закрыт)

`DatabaseHelper` → `DATABASE_VERSION = 6`; в `onCreate` и ветке `onUpgrade`
(`oldVersion < 6`) добавлены идемпотентные (`IF NOT EXISTS`) индексы:
`idx_logs_ts` (`logs`), `idx_locations_ts` (`locations`), `idx_info_history_ts`
(`info_history`). Методы `getCreateIndexesSql()` — в `LogTable`, `LocationTable`,
`InfoHistoryTable`. Цель: ускорить выборку пачки (`ORDER BY ts LIMIT`) и очистку
(`DELETE … WHERE ts < ?`) в воркерах-очередях.

> ⚠️ Историческая запись: актуальная версия схемы — **`DATABASE_VERSION = 7`** (см. §0.0.29),
> индексы создаются в едином `applySchema`.

### Валидация

| Проверка | Результат |
|---|---|
| `frontend: npm run lint` (`eslint .`) | ✅ **0 problems** (было 66 на момент продолжения работы, изначально 89) |
| `frontend: npm run typecheck` (`tsc --noEmit`) | ✅ **0 ошибок** (был регресс `DevicesTable.tsx:383` — устранён разделением состояний `info`/`detailedInfo`) |
| `frontend: npm run build` (`vite build`) | ✅ `✓ built in 22.97s`, 3338 модулей (warning — размер чанка >600 КБ, не блокирующий) |
| `android: :app:compileMasterReleaseJavaWithJavac` | ✅ BUILD SUCCESSFUL (17 tasks) |

**Регресс, который был найден и устранён:** незавершённая правка `DevicesTable`
передавала `selectedDevice?.info` (тип `DeviceInfo | string | Record<string,unknown> | null`)
в проп `deviceInfo?: DeviceInfo` → `tsc` падал. Решение: отдельные состояния
`selectedInfo: DeviceInfo | null` и `selectedDetailed: DetailedInfo[] | null`.

---

## 0.0.17. Сделано: Sprint 3 техдолга — устойчивость клиента (ресиверы, NPE, логи)

### 1. Ресиверы: `try/catch` во всех `onReceive` (техдолг № 14 — закрыт)

Любое исключение в `onReceive()` перехватывает default-uncaught-обработчик `MainActivity`
и вызывает `System.exit(0)` → лаунчер перезапускается (были реальные инциденты, см. §0.0.12).

| Файл | Что сделано |
|---|---|
| `receiver/BootReceiver.java` | Логика вынесена в `handleBoot()`, вызов обёрнут в `try/catch (Throwable)`; `startActivity(HOME)` тоже защищён |
| `receiver/UserUnlockedReceiver.java` | Логика вынесена в `handleUserUnlocked()`, `try/catch (Throwable)` |
| `receiver/ShutdownReceiver.java` | `try/catch` вокруг логирования |
| `AdminReceiver.java` | `onEnabled` и `onProfileProvisioningComplete` обёрнуты; `intent` читается null-safe (`intent != null ? … : null`) |

### 2. NPE при разборе ответов (техдолг № 13 — закрыт)

**Новый** `util/ResponseUtils.java`: `body()` (null-safe тело), `isSuccessful()`, `code()`
(безопасен при `null`-ответе). Применён в 8 классах — во всех парах «primary → secondary»
и при разборе тел:

| Файл | Что заменено |
|---|---|
| `task/GetServerConfigTask.java` | 4 блока проверки конфигурации + `buildTaskErrorText` (разбирал `response.body()` без проверки) |
| `worker/RemoteLogWorker.java` | `response.isSuccessful()` при `null` → NPE; + логирование причины сбоя |
| `worker/PushNotificationWorker.java` | `response.body().getStatus()`/`getData()` без проверки → NPE |
| `task/SendDeviceInfoTask.java` | то же в паре primary/secondary |
| `ui/MainActivity.java` (`SendDeviceInfoWorker`) | то же |
| `task/ConfirmRebootTask.java`, `ConfirmDeviceResetTask.java`, `ConfirmPasswordResetTask.java` | `response.isSuccessful()` при `response == null` |

### 3. Правило «Все приложения» в логах (техдолг № 4.2 — закрыт)

**Проблема:** правило логирования с пустым `packageId` (в панели — «Все приложения»)
не срабатывало никогда: SQL сравнивал `packageId = ?`, что не матчит `NULL`.

**Решение (вариант б):** `db/LogConfigTable.FIND_MATCHING` →
`(packageId IS NULL OR packageId = '' OR packageId = ?)`.

### Валидация

| Проверка | Результат |
|---|---|
| `android: assembleMasterRelease` | ✅ BUILD SUCCESSFUL (APK установлен на устройство) |
| SQL-запрос `FIND_MATCHING` (unit-проверка на SQLite) | ✅ **5/5 PASS**: «Все приложения» матчит любой пакет; правило конкретного пакета работает; уровень ниже правила отклоняется; пустая строка тоже матчится |
| **Живое устройство: 4 ресивера** (`Shutdown`, `Boot`, `UserUnlocked`, `Admin`) | ✅ **PID не изменился** (20421 → 20421), в логе видны `Shutting down the device`, `Got the BOOT_RECEIVER broadcast`; `unexpected error` отсутствует |
| Запуск приложения после всех правок | ✅ крахов нет, `Device owner: true` |

---

### Тесты (backend: `src/test/**` — было пусто)

| Класс | Что проверяет | Тестов |
|---|---|---|
| `security/HmacSignatureValidatorTest` | Каноническая строка `METHOD\nURI\nTIMESTAMP\nBODY`; HMAC-SHA256; подпись покрывает тело; подделка/подмена любого фрагмента отклоняется; отсутствие заголовков; пустой секрет | 6 |
| `security/HmacSignatureFilterTest` | Режим «наблюдение» пропускает, строгий → **401**; валидная проходит; истёкший/нечисловой timestamp → 401; пути вне `/rest` не затрагиваются; exempt-путь без подписи | 8 |
| `service/ConfigurationServiceMainAppTest` | `sanitizeMainApp`: валидный packageId, trim, пустое→`null`, инвалид (регистр, спецсимволы, `com..x`)→`null` без исключения, обрезка до 255 | 5 |
| `service/DeviceServicePushMappingTest` | `toPushMessage`: **`RESET_PASSWORD`→`passwordReset`** и **`WIPE_DEVICE`→`wipeData`** (не `runCommand`/`MASTER_CLEAR`) **без payload**; reboot; configUpdated-группа; `uninstallApp` с pkg; null-команда | 6 |
| `service/DeviceServiceLockMessageTest` | `sanitizeLockMessage`: пустое→`null`, trim, обрезка до 512, юникод сохраняется | 5 |

**Итого: 30 тестов, 0 failures, 0 errors.**

Тесты **проверены на способность ловить регрессии**: `WIPE_DEVICE` временно возвращён к
`runCommand`+`MASTER_CLEAR` → тест упал (`AssertionFailedError`), после отката — снова зелёный.

### CI (`.github/workflows/ci.yml`)

Три job'а на push/PR в `main`:

| Job | Шаги |
|---|---|
| `backend` | JDK 21 → кэш Gradle → `compileJava` → `test` → upload отчёта |
| `frontend` | Node 20 → `npm ci` → `typecheck` → `lint` (**informational**) → `build` |
| `android` | JDK 21 → Android SDK → кэш Gradle → `:app:assembleMasterRelease` |

**Особенности:**
- **Секреты в CI не используются.** Backend-тесты не требуют БД/брокеров (чистая логика на Mockito).
- **Android собирается без подписи**: в `app/build.gradle` `signingConfig` подставляется только
  если keystore существует; keystore читается из `local.properties` (`QMDM_KEYSTORE_PATH` и др.).
  Проверено: сборка без `local.properties` + `ANDROID_HOME` → BUILD SUCCESSFUL (unsigned APK).
- **`lint` — неблокирующий** (`continue-on-error`): скрипт был **сломан** (конфликт ajv),
  после починки выявились 89 предсуществующих замечаний. Их разбор — отдельная задача.

### Побочные исправления (найдены по пути)

| Проблема | Было | Стало |
|---|---|---|
| `npm run lint` вообще не работал | `TypeError: Cannot set properties of undefined` — override `ajv@^8` ломал ESLint 9 (нужен ajv 6) | override сужен до `@hookform/resolvers` → `ajv@^8`; ESLint получает ajv 6 |
| Android release нельзя собрать без keystore | жёсткий путь `C:\keystore\samsung.platform` | путь/пароли из `local.properties`; нет keystore → unsigned (для CI) |

### Валидация

| Проверка | Результат |
|---|---|
| `backend: compileJava test` | ✅ BUILD SUCCESSFUL, **30 тестов / 0 падений** |
| `frontend: npm run typecheck` | ✅ EXIT=0 |
| `frontend: npm run build` | ✅ built in ~31 s |
| `frontend: npm run lint` | ⚠️ работает (был сломан), 89 предсуществующих замечаний — не блокирует |
| `android: assembleMasterRelease` (с keystore) | ✅ BUILD SUCCESSFUL, APK **подписан** (Samsung platform key) |
| `android: assembleMasterRelease` (без `local.properties`, `ANDROID_HOME`) | ✅ BUILD SUCCESSFUL → CI-сценарий валиден |
| `.github/workflows/ci.yml` | ✅ YAML валиден: jobs `backend`, `frontend`, `android` |

**Техдолг, зафиксированный по итогам:** разбор 89 замечаний ESLint (в основном
`no-explicit-any` — 55, `set-state-in-effect` — 13, `no-unused-vars` — 11); после разбора
включить `lint` блокирующим.

---

**Главная находка разведки:** HMAC-подпись **не работала вообще**:
клиент отправлял `X-Request-Signature`, а фильтр искал `X-Signature` + `X-Timestamp`;
контроллер принимал параметр `signature`, но **не использовал** его; в `DeviceService`
валидации не было. То есть публичный `/rest/**` был фактически открыт.

**Наблюдение, определившее стратегию раскатки:** прод `hmdm.qrity.kz` (старый код)
на запрос с `X-Signature`+`X-Timestamp` отвечал **403**, а без них — 200. Поэтому включение
подписи на клиенте без обновления сервера **сломало бы устройства**. Внедрение сделано
переключаемым с двух сторон.

### Backend

| Файл | Что сделано |
|---|---|
| `security/HmacSignatureValidator.java` | `HmacSHA1` → **`HmacSHA256`**; сравнение подписей **constant-time** (`MessageDigest.isEqual`); ошибки HMAC больше не бросают `RuntimeException` (возврат `null` → отказ) |
| `security/HmacSignatureFilter.java` | Проверка только для `/rest/**`; флаг `qmdm.security.require-signature` (`false` — наблюдение: пишем `WARN`, пропускаем; `true` — **401**); окно timestamp 60 c по модулю (было «только прошлое»); whitelist `qmdm.security.signature-exempt-paths`; URI без query |
| **новый** `security/CachedBodyHttpServletRequest.java` | Обёртка с **повторным** чтением тела. Без неё контроллер отвечал `400 Required request body is missing` (тест это выявил) |
| `security/SecurityConfig.java` | CORS: `AllowedHeaders("*")` → явный список (при `allowCredentials(true)`); origins из `qmdm.security.cors.allowed-origins` (убраны захардкоженные внутренние IP); `/error` в `permitAll()` — иначе `sendError(401)` подменялся на **403** (тоже найдено тестом) |
| `resources/application.yml` | `shared-secret` → `${QMDM_SHARED_SECRET:…}`; `jwt.secret`, `mqtt.password` — только из env; новые `require-signature`, `signature-exempt-paths`, `cors.allowed-origins`; **`FILE_BASE_URL` по умолчанию = `${SERVER_URL}/files`** (закрыт пункт 4.1) |

### Android-клиент

| Файл | Что сделано |
|---|---|
| `helper/CryptoHelper.java` | Новый `getHmacSha256Base64()` (SHA-1 оставлен для legacy-подписи конфигурации) |
| **новый** `server/SignatureInterceptor.java` | Подпись всех запросов OkHttp к `/rest/**` (каноническая строка как на сервере). Флаг `BuildConfig.SEND_SIGNATURE` |
| `server/ServerServiceKeeper.java` | Интерцептор подключён для primary и secondary; добавлен `signatureContext` (application-контекст) |
| `server/UnsafeOkHttpClient.java` | Новый `getUnsafeOkHttpClientBuilder()` — чтобы подпись работала и при `TRUST_ANY_CERTIFICATE` |
| `util/PushNotificationMqttWrapper.java` | Пароль брокера: приоритет `BuildConfig.MQTT_PASSWORD` (иначе legacy SHA1) |
| `app/build.gradle` | Секреты из `local.properties` (`QMDM_REQUEST_SIGNATURE`, `QMDM_LIBRARY_API_KEY`, `QMDM_MQTT_PASSWORD`); новые `SEND_SIGNATURE`, `MQTT_PORT`, `BASE_URL`/`SECONDARY_BASE_URL` переопределяемы — удобно для локальных тестов |

### Инфраструктура

| Файл | Что сделано |
|---|---|
| `docker-compose.yml` | `QMDM_SHARED_SECRET`, `QMDM_REQUIRE_SIGNATURE`, `CORS_ALLOWED_ORIGINS` в backend; mosquitto: env-порты (Windows-конфликт 1883), healthcheck с логином |
| `mosquitto/config/mosquitto.conf` | `allow_anonymous false` + `password_file` + `acl_file` (файлы **существовали, но не были подключены**) |
| `mosquitto/config/acl` | Приведён к факту: топик клиента = `deviceId` **без префикса** (было `qmdm/commands/+`), добавлен `qmdm/healthcheck` |
| **новые** `.env.example`, `.env` | Шаблон + локальный файл (в `.gitignore`); секреты сгенерированы заново (обратная совместимость не требовалась) |
| `qurity-mdm-android/local.properties` | Новые ключи секретов (файл в `.gitignore`) |

### Валидация

| Проверка | Результат |
|---|---|
| `backend: compileJava`, `android: assembleMasterRelease` | ✅ BUILD SUCCESSFUL |
| Подпись: GET без подписи / валидная / невалидная / истёкший ts (наблюдение) | ✅ 200 / 200 / 200 / **401** |
| Подпись: те же 4 кейса (`QMDM_REQUIRE_SIGNATURE=true`) | ✅ **401 / 200 / 401 / 401** |
| POST с телом: без подписи / валидная / подпись без тела | ✅ **401 / 200 / 401** |
| **Живое устройство (SM-A315F) в strict-режиме** | ✅ `Signature validated successfully for: GET /rest/plugins/devicelog/log/rules/test3`, `POST /rest/public/sync/info` |
| MQTT с новым паролем (закрытый брокер) | ✅ `MqttConnection connect success!`, в логе брокера `u'qmdm'` |
| Mosquitto: анонимный доступ | ✅ отклоняется |

**Найденные и исправленные в ходе тестов дефекты (3):**
1. `sendError(401)` → приходил **403** (ERROR-dispatch уходил в `.anyRequest().authenticated()`);
2. контроллер получал `400 body missing` (одноразовый `InputStream` в `ContentCachingRequestWrapper`);
3. healthcheck mosquitto давал ложный fail (`$SYS/#` не покрывается ACL `#`; `mosquitto_sub -C 1` ждёт сообщение).

**Состояние на конец спринта (безопасное):**
- `QMDM_REQUIRE_SIGNATURE=false` и `BuildConfig.SEND_SIGNATURE=false` — до выката backend на прод.
- Порядок включения: (1) выкатить backend с HmacSHA256 на прод → (2) собрать клиент с
  `QMDM_SEND_SIGNATURE=true` (подпись в режиме наблюдения подтвердится в логах) → (3)
  поставить `QMDM_REQUIRE_SIGNATURE=true`.

---

## 0.0.14. Исправлено (КРИТИЧНО): «Сброс пин-кода» не работал — reset-token убивала повторная выдача

**Симптом (со слов владельца + лог устройства):**
> Задал PIN → зашёл с ним (токен должен активироваться) → перезагрузил → отправил с сервера
> «Сброс пин-кода» → в логе `Password reset failed: reset token is not active
> (user must enter the current password once)`. PIN не сбросился.

**Дымящийся пистолет в логе (порядок строк):**
```
09:20:54  I  MainActivity: user unlocked, restarting launcher init
09:20:55  W  Password reset token will be activated once the user enters the current password next time.
```
Через **1 секунду после ввода PIN** токен снова становился неактивным.

**Корневая причина (подтверждена исходниками AOSP; скачаны локально для проверки):**

`DevicePolicyManagerService.java`:
```java
private long addEscrowToken(byte[] token, long currentPasswordTokenHandle, int userId) {
    resetEscrowToken(currentPasswordTokenHandle, userId);   // ← УДАЛЯЕТ текущий токен
    return ...addEscrowToken(token, userId, null);          // ← создаёт НОВЫЙ (неактивный)
}
```
`DevicePolicyManager.java` (документация API):
> *«If the user currently has a lockscreen password, the provisioned token will not be immediately
> usable; it only becomes active after the user performs a confirm credential operation»*
> *«Once provisioned and activated, the token will remain effective…»*

**Вывод:** любой повторный `setResetPasswordToken()` **уничтожает** уже активированный токен.
А `Utils.initPasswordReset()` вызывался при **каждом** старте `MainActivity` (в locked-ветке
`onCreate` и после `recreate()` при `ACTION_USER_UNLOCKED`) — это был **порочный круг**:
пользователь ввёл PIN → токен активировался → лаунчер перезапустил `onCreate` → выдал токен
заново → активация сброшена.

*(Регрессия внесена правкой §0.0.13, где вызов был добавлен в locked-ветку ради работы в Direct Boot.)*

**Исправление (`util/Utils.java`):**

| Что | Как |
|---|---|
| Идемпотентность | Поле `private static volatile boolean resetTokenIssued` |
| Уже активный токен | Если `isResetPasswordTokenActive()` → **не трогаем** (выход до `setResetPasswordToken`) |
| Уже выданный в процессе | Если `resetTokenIssued` → выход (не уничтожаем ожидающий токен) |
| Выдача | Только когда токена нет и он ещё не выдавался; в остальных случаях — no-op |
| Сброс флага | Флаг сбрасывается при старте процесса (неактивные токены живут в памяти и теряются при reboot, поэтому после старта токен выдаётся заново) |
| Логирование | `LOG_INFO` вместо `LOG_WARN`; сообщение: `Password reset token issued; it becomes active after the user enters the current password once` |

`Utils.passwordReset(context, null)` **корректен** (подтверждено документацией API):
> *«Calling with a `null` or empty password will clear any existing PIN, pattern or password
> if the current password constraints allow it»*.

**Валидация на живом устройстве (SM-A315F, Android 12, device owner, `passwordQuality=0x0`, `minimumPasswordLength=0`):**

| Шаг | Результат |
|---|---|
| `assembleMasterRelease` + `adb install -r` | ✅ BUILD SUCCESSFUL, Success |
| `reboot` → locked-режим | ✅ `Password reset token issued…` — **ровно 1 раз** (счётчик в логе = 1) |
| Ввод PIN (unlock) | ✅ `user unlocked, restarting launcher init` — и **нет** повторной выдачи токена (раньше именно здесь было `…will be activated…`) |
| Новый `spblob` в DE-хранилище | ✅ появился `1e05f8a5e97df406.spblob` с меткой времени **10:26:48** = момент ввода PIN → **токен активировался и сохранён** |
| `reboot` → locked-режим (повторно) | ✅ строки `Password reset token issued` **нет** → `isResetPasswordTokenActive()==true`, токен пережил перезагрузку |
| Выдача токена за прогон | ✅ **1** (было: при каждом старте Activity) |

**Остаётся системное ограничение (не дефект кода):** если пользователь **ни разу** не вводил
текущий пароль после выдачи токена, сброс невозможен — это защита Android. Практическое правило:
после развёртывания попросить пользователя один раз разблокировать устройство.

**Урок:** stateful-API Android, у которых один вызов *заменяет* состояние (а не дополняет),
нельзя вызывать «на всякий случай» при каждом старте компонента. Идемпотентность обязательна,
а проверка состояния (`isResetPasswordTokenActive`) должна предшествовать модификации.

---

## 0.0.13. Сделано: «Сброс пин-кода» + «Сброс до заводских» в «Быстрых действиях» (Direct Boot)

**Задача:** в карточке устройства под кнопкой «Разблокировать» добавить отправку сброса PIN и сброса
до заводских настроек, работающих в Direct Boot; подтверждение перед отправкой — по аналогии с
«Заблокировать экран».

**Что выявлено при разведке (важно):**

| Находка | Следствие |
|---|---|
| Типа команды для сброса пароля **не существовало** (`Command.CommandType`) | Добавлен `RESET_PASSWORD` |
| `WIPE_DEVICE` мапился в `runCommand` + `am broadcast MASTER_CLEAR` | Под Device Owner **не работает** (защищённый broadcast); заменено на адресный `wipeData` → `dpm.wipeData(0)` |
| `isLockedBootSupported()` пропускал в locked-режиме только `reboot`/`permissiveMode` | Добавлены `passwordReset` и `wipeData` |
| `ConfirmDeviceResetTask` вызывался с `getDeviceInfo(ctx, true, true)` | Обращается к внешнему хранилищу/БД → крах в locked-режиме; сделан «облегчённый» `DeviceInfo` |
| `Utils.initPasswordReset()` вызывался только после unlock | Теперь вызывается **до** показа экрана ожидания — иначе reset-token не готов к locked-команде |
| `command:send` есть и у `OPERATOR` | Необратимые операции ограничены ролью ADMIN + аудит-лог |

**Изменения:**

| Слой | Файл | Что сделано |
|---|---|---|
| Backend | `model/Command.java` | Новый `CommandType.RESET_PASSWORD` (без пароля в параметрах — секреты не храним) |
| Backend | `service/DeviceService.java` | `toPushMessage`: `RESET_PASSWORD` → `passwordReset`; `WIPE_DEVICE` → `wipeData` (вместо `runCommand/MASTER_CLEAR`) |
| Backend | `controller/DeviceController.java` | `sendCommand`: опасные команды (`WIPE_DEVICE`, `RESET_PASSWORD`, `LOCK_DEVICE`, `CLEAR_APP_DATA`) требуют `ROLE_ADMIN` (иначе 403) + запись `AUDIT:` в лог с именем пользователя |
| Frontend | `types/index.ts` | `CommandType` += `'RESET_PASSWORD'` |
| Frontend | `pages/DeviceDetail.tsx` | Кнопки «Сброс пин-кода» и «Сброс до заводских» (красная); в модалке — поле **подтверждающего слова** (`СБРОС`), кнопка «Подтвердить» заблокирована до точного совпадения; названия команд в истории |
| Android | `json/PushMessage.java` | `TYPE_PASSWORD_RESET`, `TYPE_WIPE_DATA` |
| Android | `worker/PushNotificationProcessor.java` | Обработка `passwordReset` (`Utils.passwordReset(ctx, null)`) и `wipeData`; `confirmDeviceReset(..., passwordReset)` — верный эндпоинт подтверждения; `isLockedBootSupported` расширен; **wipe: сначала подтверждение сервером, только потом необратимый `wipeData`** |
| Android | `ui/MainActivity.java` | `Utils.initPasswordReset(this)` вызывается в locked-ветке **до** `showWaitingForUnlock()` |

**Порядок доставки (проверено по коду):** панель → `POST /api/devices/{id}/commands` (ADMIN + аудит) →
`DeviceService.toPushMessage` → MQTT-топик = `deviceId` → `PushNotificationMqttWrapper` →
`PushNotificationProcessor` → `DevicePolicyManager` → подтверждение `POST /rest/plugins/devicereset/...`.

**Валидация:**

| Проверка | Результат |
|---|---|
| `backend: compileJava` | ✅ BUILD SUCCESSFUL |
| `android: assembleMasterRelease` | ✅ BUILD SUCCESSFUL (APK 9.06 МБ, lint 0 errors) |
| `frontend: npm run typecheck` | ✅ EXIT=0 |
| **Direct Boot на устройстве (SM-A315F, `RUNNING_LOCKED` после reboot)** | ✅ `Password reset token will be activated…` логируется **до** экрана ожидания, `LOCKED_BOOT_COMPLETED`, MQTT поднялся, **крахов нет**, PID стабилен |
| Разблокировка → `RUNNING_UNLOCKED` | ✅ `user unlocked, restarting launcher init`, `Configuration updated`, PID не менялся |

**Осознанные ограничения (зафиксировано честно):**

1. **Reset-token активируется только после первого ввода текущего пароля** — системное поведение
   Android (`isResetPasswordTokenActive` = false до этого). Клиент логирует это предупреждением
   и возвращает неуспех; после разблокировки сброс работает.
2. **`wipeData` на живом устройстве не тестировался** — необратимая операция, проверка только
   сборкой и порядком вызовов (правило `04-security-mdm.md`).
3. **Сквозной тест через панель не выполнен**: Docker не запущен (`DockerDesktopLinuxEngine` недоступен),
   прод `hmdm.qrity.kz` работает на старом образе. Требуется `docker compose up -d --build backend frontend`.

---

## 0.0.12. Исправлено: NPE в `SimChangedReceiver` роняла лаунчер при SIM-событиях

**Симптом (лог устройства, SM-A315F, API 31):**
```
22:34:14.451 E Uncaught exception on thread main: java.lang.RuntimeException:
             Unable to start receiver kz.qurity.mdm.launcher.receiver.SimChangedReceiver:
             java.lang.NullPointerException: Attempt to invoke virtual method
             'boolean java.lang.String.contains(java.lang.CharSequence)' on a null object reference
   Caused by: NullPointerException … at SimChangedReceiver.onReceive(SimChangedReceiver.java:49)
22:34:14.459 I Crash registered once      ← default-uncaught-обработчик → System.exit(0)
22:34:16.109 I SIM card removed           ← новый процесс (PID 5805), цикл повторился
```

> Примечание: ровно этот стектрейс появился благодаря правке §0.0.11 (логирование падений
> в remote-log). До неё был виден только «молчаливый» перезапуск лаунчера.

**Причина (подтверждена на устройстве через `adb`):**
```java
// было:
if (!DeviceInfoProvider.getIccid(context,0).contains("89401030000000")
        || !DeviceInfoProvider.getIccid(context,1).contains("89401030000000")) { … }
```
`DeviceInfoProvider.getIccid(context, slot)` возвращает `null`, если в слоте нет активной
подписки (`getActiveSubscriptionInfoList()`, `slot >= size`) или нет разрешения
`READ_PHONE_STATE`/`READ_PRIVILEGED_PHONE_STATE`. Устройство **двухслотовое** —
`dumpsys isub` даёт `simCount=2`, но активная подписка только в слоте 0
(`simSlotIndex=0`, ICCID `894010300…`). Значит `getIccid(context, 1)` → `null` → `.contains()` → NPE.
Дополнительно `intent.getExtras().getString("ss")` — тоже потенциальный NPE (extras может быть `null`).

**Исправления (`receiver/SimChangedReceiver.java`):**
- весь код в `onReceive` обёрнут в `try/catch (Throwable)` — ресивер больше не может уронить процесс;
- `getExtras()`/`"ss"` читаются null-safe, с fallback на `TelephonyManager.EXTRA_STATE`;
- ICCID читается через `safeIccid()` с null-проверками;
- **поведенческая правка:** если **оба** ICCID недоступны (`null`) — экран **НЕ** блокируем
  (иначе ложная блокировка на каждом SIM-событии), только `LOG_WARN`; блокировка — лишь при
  достоверном несовпадении с `ALLOWED_ICCID_PREFIX`;
- состояние нормализуется (`trim().toUpperCase()`), неизвестное состояние — `LOG_DEBUG`.

**Сопутствующие правки того же класса ошибок (`ui/MainActivity.java`):**
| Место | Что было | Риск |
|---|---|---|
| `receiver` (`ACTION_HIDE_SCREEN`) | `SettingsHelper…getConfig()` затем `serverConfig.getLock()` — без проверки `null` | NPE в главном потоке → перезапуск лаунчера |
| `receiver` | `switch (intent.getAction())` — `getAction()` может быть `null` | NPE |
| `stateChangeReceiver` | `intent.getAction().equals(…)` без null-проверки; `cm.getActiveNetworkInfo()` без проверки `cm` | NPE на сетевых событиях |
Оба ресивера обёрнуты в `try/catch` с `RemoteLogger`-предупреждением.

**Валидация на живом устройстве (SM-A315F, Android 12, device owner):**
| Проверка | Результат |
|---|---|
| `:app:assembleMasterRelease` | ✅ BUILD SUCCESSFUL |
| `adb install -r` | ✅ Success |
| Эмуляция ресивера (`am broadcast … -n …/SimChangedReceiver`) с `--es ss LOADED` | ✅ `SIM card loaded`, **PID не изменился** |
| То же с `ABSENT` | ✅ `SIM card removed`, процесс жив |
| То же **без extras** | ✅ `SIM state changed, state is not provided`, процесс жив |
| Итог | ✅ **RESULT: process alive - NO CRASH** (было: `Crash registered once` + новый PID) |
| Состояние после тестов | лаунчер на переднем плане, `mLockTaskModeState=NONE`, экран не заблокирован |

**Урок:** любое необработанное исключение в `BroadcastReceiver.onReceive()` роняет процесс,
а default-uncaught-обработчик с `System.exit(0)` превращает это в перезапуск лаунчера.
Ресиверы — «горячая точка»: входные данные от системы всегда недоверенные и могут быть `null`.

---

## 0.0.11. Исправлено: лаунчер перезапускался после ввода PIN (краш после `USER_UNLOCKED`)

**Симптом (из лога устройства):**
```
18:03:02.220  I  Got Push Message, type reboot
18:03:02.224  W  Rebooting by a Push message          ← reboot по push в locked-режиме ОТРАБОТАЛ (фикс Direct Boot работает)
18:03:50.882  D  MainActivity started, action: MAIN    ← загрузка после reboot
18:03:50.882  I  MainActivity: device is locked (Direct Boot), showing waiting screen
18:03:59.427  D  MqttConnection subscribe({[test3]}...) ← MQTT поднят в locked-режиме ✅
18:04:45.126  I  MainActivity: user unlocked, restarting launcher init
18:04:56.609  V  Network location update: lat=51.0886604, lon=71.4190841   ← ПОСЛЕДНЕЕ событие перед падением
18:04:58.344  I  Crash registered once                 ← CrashLoopProtection из default-uncaught-обработчика
---------------------------- PROCESS ENDED (2070) ----------------------------
---------------------------- PROCESS STARTED (5944) ----------------------------
18:04:59.922  I  StatusControlService: service stopped
---------------------------- PROCESS ENDED (5944) ----------------------------
18:05:02.008  I  Got the BOOT_RECEIVER broadcast, action: BOOT_COMPLETED
18:05:02.058  I  Qurity MDM is already started, ignoring BootReceiver
18:05:04.051  D  MainActivity started, action: MAIN    ← лаунчер перезапустился (пользователь это и увидел)
```

**Причина (по коду):** NPE в `pro/LocationSender.lambda$processLocation$0$LocationSender()`.
Паттерн «primary → secondary» не покрывал случай, когда **оба** запроса бросили исключение
(`response` остаётся `null`) — сразу после разблокировки сеть ещё не готова, `OkHttp`
падает по таймауту, и обе ветки ловят exception. Далее безусловный `response.isSuccessful()`
давал `NullPointerException` в фоновом потоке `AsyncTask`. Его поймал
`Thread.setDefaultUncaughtExceptionHandler` в `MainActivity.onCreate`, вызвал
`CrashLoopProtection.registerFault()` → `System.exit(0)` → система заново подняла HOME-лаунчер.

**Исправления:**

| Файл | Что сделано |
|---|---|
| `pro/LocationSender.java` | `response != null && response.isSuccessful()`; оба вызова в try/catch с `RemoteLogger`; внешний try/catch вокруг всего метода (фон); `processLocation()` обёрнут try/catch (колбэк LocationManager — главный поток); `10` → `RECORDS_UPLOAD_LIMIT`; уровни лога — через `Const.LOG_*` |
| `pro/worker/DetailedInfoWorker.java` | Те же NPE-guard'ы: `response == null || !response.isSuccessful()` в `uploadData()`; `response == null || response.body() == null || …` в `load()` |
| `ui/MainActivity.java` | В `uncaughtException` добавлено логирование стектрейса (усечение 2000 симв.) в `RemoteLogger` уровнем `LOG_ERROR` — раньше падение не оставляло диагностики на сервере; импорты `PrintWriter`/`StringWriter` |
| `org/eclipse/paho/.../PingDeathDetector.java` | `detectPingDeath()` возвращает `false`, если `lastPingTimestamp == 0` (в логе было `last connect 0` → ложное «MQTT ping death» сразу после старта) |
| `util/PushNotificationMqttWrapper.java` | `PingDeathDetector.registerPing()` при успешной подписке — задаёт точку отсчёта |

**Валидация:** `:app:compileMasterReleaseJavaWithJavac` ✅ · `:app:assembleMasterRelease` ✅
BUILD SUCCESSFUL (lint: только ранее известные предупреждения по `activity_error_details.xml` /
`activity_mdm_choice.xml`, ошибок нет).

**Урок:** пары «primary → secondary» обязаны явно обрабатывать `response == null`
(оба запроса упали) — иначе NPE в фоне; а default-uncaught-обработчик с `System.exit(0)`
превращает любую разовую ошибку в перезапуск лаунчера, поэтому такие сбои надо **логировать**.

---

## 0.0.3. Сделано: чистка `tsc` фронтенда (группы A + B)

**Контекст:** `npm run build` = `vite build` — проверка типов (`tsc`) в сборку **не входила**,
поэтому ошибки типов копились незаметно. Актуальный прогон давал **42 ошибки** по `tsconfig.app.json`
(строгий конфиг) и **16** по legacy `tsconfig.json`. Разобраны и устранены все.

**Группа B — мёртвый код (удалены неиспользуемые импорты/переменные, 25 шт.):**

| Файл | Что убрано |
|---|---|
| `pages/DeviceDetail.tsx` | `import React`; иконки `Battery, Wifi, Bluetooth, MapPin, HardDrive, Download` (0 использований) |
| `pages/Dashboard.tsx` | `import React`; иконка `CheckCircle` |
| `components/DeviceInfoModal.tsx` | `import React`; иконки `HardDrive, CheckCircle2, XCircle, Download` |
| `components/QrCodeModal.tsx`, `pages/Devices.tsx`, `pages/Configurations.tsx`, `pages/DeviceLogs.tsx`, `pages/PushMessages.tsx`, `components/ui/ErrorMessage.tsx`, `components/ui/LoadingSpinner.tsx` | `import React` (React 19 + новый JSX-трансформ его не требует) |
| `api/devices.ts` | интерфейс `SendCommandParams` (не использовался) |
| `pages/Applications.tsx` | мёртвая `handleIconUpload` + осиротевший импорт `uploadFile` |
| `pages/ConfigurationForm.tsx` | мёртвая `addApplication` (0 вызовов); `ConfigurationRequest` из импорта типов |

**Группа A — синхронизация TS-типов с Java DTO (16 ошибок):**

| Файл | Изменение |
|---|---|
| `src/types/index.ts` | `Device.groupId?: string \| null` (есть в `DeviceDTO.groupId`); `DeviceRequest.phone?: string` (есть в `DeviceRequest.phone`) |
| `src/api/groups.ts` | `v.id` → `v.deviceId` в `invalidateQueries` (аргумент мутации `{deviceId, groupId}`) |
| `components/DeviceInfoModal.tsx` | `resolveDeviceIp`: `ip?: string \| null` в кандидатах + сужение типа при возврате (`const ip = found?.ip`) |
| `pages/Applications.tsx` | `signatureChecksum: ''` добавлен в сброс формы (`setFormData` при «Добавить приложение») |
| `pages/ConfigurationForm.tsx` | `wallpaperChangeMode: 'BOTH' as 'NONE' \| 'HOME' \| 'LOCK' \| 'BOTH'` (в state); `import type { Application }` (было value-import при `verbatimModuleSyntax`) |
| `package.json` | новый безопасный скрипт `typecheck`: `tsc --noEmit -p tsconfig.app.json` (скрипт `build` намеренно **не** тронут — Dockerfile собирает через `npm run build`) |

**Валидация:**

| Проверка | Результат |
|---|---|
| `tsc --noEmit -p tsconfig.app.json` | ✅ EXIT=0 (было 42 ошибки) |
| `tsc --noEmit -p tsconfig.json` | ✅ EXIT=0 (было 16 ошибок) |
| `npm run build` (vite) | ✅ built in 31.12 s, EXIT=0 |
| `npm run typecheck` | ✅ EXIT=0 |

**Примечание:** намеренно **не** удалены резервные файлы фронтенда (`*_back`, `*_old`, `.save`, `ts_save`)
и **не** тронут техдолг безопасности — это группа C, отдельная задача с приоритетом безопасности
(см. `.clinerules/04-security-mdm.md`).

---

## 0.0.4. Сделано: удаление файлов-«черновиков» (группа C, безопасная часть)

**Контекст:** в рабочей копии накопились резервные копии исходников (`*_back`, `*_backup`, `*_old`,
`*.save`, `*_save`, `*.bak`) — наследие ручного редактирования и форка. Проверено: **ни один из них
не импортируется** (`grep` по `_back`/`_old`/`_save` в путях импорта — 0 совпадений), «настоящие»
файлы на своих местах.

**Удалено 29 файлов:**

| Расположение | Файлы |
|---|---|
| `backend/src/main/java/...` | `ApplicationController.java_backup`, `FileUploadController.java.save`, `StatsController.java_back`, `dto/log/DeviceLogEntryDto.java.save`, `model/DeviceDetailedInfo.java_old` |
| `backend/src/main/resources/` | `application.yml_old` |
| `backend/bin/main/**` (shadow-сборка Gradle) | 6 таких же черновиков (`bin/` в `.gitignore`, вне `src`) |
| `backend/` | `Dockerfile_back` |
| `frontend/` | `Dockerfile_old`, `nginx.conf.bak`, `nginx.conf_back`, `nginx.conf_back2`, `package.json_save`, `package-lock.json_save`, `tailwind.config.js_back`, `vite.config.ts_back` |
| `frontend/src/` | `index.css_back`, `components/charts/StatusChart.tsx_back`, `contexts/AuthContext.tsx_back`, `contexts/AuthContext.tsx_old`, `pages/PushMessages.tsx_old`, `pages/DeviceDetail.tsx.save`, `utils/deviceStatus.ts_save` |

**Способ:** untracked (26 шт.) — `Remove-Item`; отслеживаемые git (3 шт.: `application.yml_old`,
`Dockerfile_old`, `nginx.conf_old`) — `git rm` (staged как `D`).

**Примечание:** сохранённый ранее `.clinerules.legacy.bak` удалён в §0.0.5 (содержимое полностью
перенесено в `.clinerules/00-project-rules.md`).

**Валидация:**

| Проверка | Результат |
|---|---|
| `tsc --noEmit -p tsconfig.app.json` | ✅ EXIT=0 |
| Frontend `npm run build` (vite) | ✅ built in 34.69 s, EXIT=0 |
| Backend `.\gradlew.bat compileJava` | ✅ BUILD SUCCESSFUL, EXIT=0 |
| Повторный поиск черновиков | ✅ черновиков не осталось |

**Примечание:** расширения `_backup`/`_save`/`_old` **не** являются `.java`, поэтому компилятор
backend их не видел — удаление работоспособность не затрагивало (подтверждено сборкой).

---

## 0.0.5. Сделано: `.gitignore` (корень + frontend) и финальная чистка черновиков

**Контекст:** корневого `.gitignore` и `frontend/.gitignore` не существовало — поэтому в `git status`
накапливались секреты, сборка и «черновики». Созданы оба файла; удалён последний резервный файл.

**Создано:**

| Файл | Содержание |
|---|---|
| `.gitignore` (корень) | Секреты/env (`*.env`, `secrets.properties`, `credentials*`, `*token*`, `local.properties`); ключи и сертификаты (`*.pem/.key/.crt/.cer/.jks/.keystore/.p12/.pfx/.bks`, `ssl/`); MQTT (`mosquitto/config/passwd*`, `acl*`, `mosquitto/data/`, `mosquitto/log/`); `device.csv`; черновики (`*_back`,`*_backup`,`*_old`,`*_save`,`*.save`,`*.bak`,`*.orig`,`*.rej`,`*~`); логи/временное (`*.log`, `logs/`, `temp/`, `tmp/`); IDE/OS (`.idea/`, `.vscode/`, `.DS_Store`, …) |
| `frontend/.gitignore` | `node_modules/`, `dist/`, `.vite/`, `*.tsbuildinfo`, логи npm/yarn, `*.local`, env, черновики, IDE/OS |

**Дополнительно:**
- Удалён `.clinerules.legacy.bak` — его содержимое полностью перенесено в `.clinerules/00-project-rules.md`
  (сверено построчно; Memory Bank §0.2 разрешал удаление после проверки владельцем).
- Убран из индекса git случайно закоммиченный артефакт сборки `frontend/tsconfig.tsbuildinfo`
  (`git rm --cached`), теперь он игнорируется.

**Валидация:**

| Проверка | Результат |
|---|---|
| `git check-ignore` для секретов (`open-webui.env`, `ssl/hmdm.key`, `mosquitto/config/passwd`, `mosquitto/data/*`, `device.csv`, `*.log`) | ✅ игнорируются (правила соответствия выведены) |
| `git check-ignore` для артефактов (`frontend/dist`, `node_modules`, `*.tsbuildinfo`, `*_back`, `*_save`) | ✅ игнорируются |
| `git check-ignore` для нужных файлов (`nginx.prod.conf`, `qmdm_routes.conf`, `docker-entrypoint.sh`, `eslint.config.js`, `tsconfig.app.json`, `package.json`, `Dockerfile`, `src/index.css`) | ✅ **EXIT=1** — не игнорируются (сборка не сломана) |
| `git status` — нет untracked секретов/сборки | ✅ чисто (остались только ожидаемые `D`-строки по черновикам) |
| `tsc --noEmit -p tsconfig.app.json` | ✅ EXIT=0 |
| Повторный поиск резервных файлов во всём репозитории | ✅ **0** |

---

## 0.0.10. Исправлено: неверный guard `isBaseUrlSet()` блокировал push-канал в locked-режиме

**Симптом (из лога устройства):**
```
I  MainActivity: device is locked (Direct Boot), showing waiting screen
I  Locked mode: baseUrl not set, skipping push channel start     ← код дошёл, но guard не пропустил
I  Got the BOOT_RECEIVER broadcast, action: LOCKED_BOOT_COMPLETED
I  Locked boot detected (bootId=…)
```

**Диагностика (проверено по содержимому DE-настроек на устройстве):**
`/data/user_de/0/kz.qurity.mdm.launcher/shared_prefs/kz.qurity.mdm.launcher.helpers.PREFERENCES.xml`
содержит ключи `CONFIG`, `DEVICE_ID`, `ACTIVITY_RUNNING`, `APP_START_TIME`, `CFG_UPDATE_TIMESTAMP`,
`IP_ADDRESS`, `LAST_APP_UPDATE_STATE` — но **нет `BASE_URL`**. Причина: устройство развёрнуто с
сервером по умолчанию, URL берётся из `BuildConfig.BASE_URL` и в настройки не записывается.
`isBaseUrlSet()` = `getString(BASE_URL, null) != null` → `false` → ложный вывод «не настроено».

**Исправление:**

| Файл | Что сделано |
|---|---|
| `helper/SettingsHelper.java` | Новый метод `isConfigured(Context)` — «получена ли конфигурация с сервера» (`config != null` после `refreshConfig`). Не зависит от наличия `BASE_URL` в настройках |
| `ui/MainActivity.java` | `startPushChannelWhileLocked()`: `isBaseUrlSet()` → `isConfigured(this)`; лог переформулирован |
| `receiver/BootReceiver.java` | Оба места (locked-guard и обычный путь): `isBaseUrlSet()` → `isConfigured(context)`. **Важно:** в unlocked-пути этот же баг ранее не давал запускать сервисы вообще |
| `receiver/UserUnlockedReceiver.java` | То же исправление — иначе после разблокировки сервисы не поднимались |

**Валидация:** `:app:assembleMasterRelease` ✅ BUILD SUCCESSFUL (lint 0 errors).

**Урок:** «настроено ли устройство» нельзя определять по одному опциональному ключу (`BASE_URL`) —
он пишется только при смене сервера. Достоверный признак — наличие полученной конфигурации (`CONFIG`).

---



**Симптом (из лога устройства):** в locked-периоде (16:57–17:04) в логе **нет ни одной** строки из
`ServiceHelper` — ни `Starting Push service from BootReceiver`, ни `StatusControlService: service started`.
MQTT подключился только после разблокировки (17:04:31, `setupPushService() called`). В итоге команда
`reboot` (отправлена в locked-режиме) была получена лишь после unlock — за счёт `cleanSession=false`
брокер отдал её при переподключении, но **с задержкой**.

**Причина:** `context.startForegroundService()` из `BroadcastReceiver` (событие
`LOCKED_BOOT_COMPLETED`) блокируется системой — Android запрещает запуск foreground-сервиса из
фонового процесса-получателя без «видимого» контекста. Исключение проглатывалось
`e.printStackTrace()`, который пишет в `System.err` без тега `QurityMDM`, поэтому сбой был не виден
в logcat.

**Исправление:**

| Файл | Что сделано |
|---|---|
| `ui/MainActivity.java` | В `showWaitingForUnlock()` (locked-режим) добавлен `startPushChannelWhileLocked()`: Activity видима (она HOME-лаунчер), поэтому запуск сервисов отсюда разрешён. Проверяет `isBaseUrlSet()` (DE) и вызывает `ServiceHelper.startServices()` |
| `service/ServiceHelper.java` | Все `e.printStackTrace()` заменены на `Log.w(Const.LOG_TAG, …)`; добавлены позитивные логи `Starting StatusControlService` и ветка `else` с причиной, если push-сервис не запущен (`pushOptions=…, ENABLE_PUSH=…, MQTT_SERVICE_FOREGROUND=…`) |
| `receiver/BootReceiver.java` | Запуск из locked-режима оставлен как «вторая попытка» (на части прошивок работает); основную ответственность несёт Activity |

**Топология запуска в locked-режиме (после фикса):**
```
LOCKED_BOOT_COMPLETED ─┬─► BootReceiver      → маркер в DE + (попытка) startServices
                       └─► MainActivity(HOME) → showWaitingForUnlock() → startPushChannelWhileLocked() → MQTT ✅
USER_UNLOCKED ─────────┬─► UserUnlockedReceiver → миграция CE→DE + startServices (полный набор)
                       └─► MainActivity.recreate() → обычная инициализация
```

**Валидация:** `:app:assembleMasterRelease` ✅ BUILD SUCCESSFUL (lint 0 errors).

**Урок:** запуск foreground-сервисов на Android надёжен только из «видимого» контекста (Activity
в foreground). Receiver в locked-режиме формально является background-компонентом, поэтому
`startForegroundService` может быть отброшен (в т.ч. `ForegroundServiceStartNotAllowedException`).
Логировать такие сбои обязательно — «молчаливый» `printStackTrace()` стоил часа диагностики.

---



**Симптом (с устройства):** при отправке из панели команды «Перезагрузить» в locked-режиме
(экран блокировки ОС) команда на клиенте не отрабатывалась.

**Две причины:**

1. **Push-канал вообще не поднимался.** `BootReceiver` в locked-ветке писал маркер в DE и делал
   `return` — MQTT не запускался, поэтому сообщение из топика `deviceId` не приходило.
2. **Мой blanket-guard отбрасывал команду.** В `PushNotificationProcessor.process()` стояла проверка
   `if (!isUserUnlocked(context)) return;` — она блокировала **все** push-сообщения, включая `reboot`,
   которому CE-хранилище не нужно (выполняется через `DevicePolicyManager.reboot()`).

**Исправление:**

| Файл | Что сделано |
|---|---|
| `receiver/BootReceiver.java` | В locked-ветке: маркер в DE **+** `ServiceHelper.startServices()` (поднимаем push-канал до разблокировки). Добавлен `settingsHelperIsReady()` — предохранитель от старта на неразвёрнутом устройстве (читает DE, безопасно) |
| `worker/PushNotificationProcessor.java` | Guard заменён на избирательный: `!isUserUnlocked() && !isLockedBootSupported(type)`. Новый метод `isLockedBootSupported()` разрешает в locked-режиме `reboot` и `permissiveMode`; остальные команды (файлы, APK, конфигурация, запуск приложений) по-прежнему откладываются до `USER_UNLOCKED` |

**Путь команды (проверено по коду):** панель → `POST /api/devices/{id}/commands` →
`DeviceService.toPushMessage(REBOOT)` → `messageType="reboot"` → `MqttPublisher.publishPushMessage()`
в топик = `deviceId` → `PushNotificationMqttWrapper.mqttMessageListener` →
`PushNotificationProcessor.process()` → `reboot()` → `DevicePolicyManager.reboot()`.

**Валидация:** `:app:compileMasterReleaseJavaWithJavac` ✅ · `:app:assembleMasterRelease` ✅
BUILD SUCCESSFUL (APK 9.06 МБ, lint 0 errors).

**Замечание:** путь «reboot при первом получении конфигурации» (`ConfigUpdater.checkRemoteReboot()`,
флаг `config.reboot`) остаётся отложенным до `USER_UNLOCKED` — это осознанно: он часть
`forceConfigUpdate`, требующей CE (внешнее хранилище, установка APK).

**Подтверждено на устройстве (DE-хранилище работает):**
`/data/user_de/0/kz.qurity.mdm.launcher/shared_prefs/` содержит `PREFERENCES.xml`,
`kz.qurity.mdm.launcher.helpers.PREFERENCES.xml`, `…helpers.PRO.xml`, `…fault.xml`, `…DE_STATE.xml`;
в логе есть `LOCKED_BOOT_COMPLETED` и `Locked boot detected (bootId=…)`.

---



**Симптом:** на устройстве после `dpm set-device-owner` + `locksettings set-pin` приложение падало
при старте в locked-режиме:
`IllegalStateException: SharedPreferences in credential encrypted storage are not available until after user is unlocked`
в `CrashLoopProtection.isCrashLoopDetected()` ← `MainActivity.onCreate:440`.

**Корень проблемы:** проверка locked-режима стояла **после** обращений к CE. Аудит выявил
**6 путей доступа к CE из locked-режима**, все исправлены:

| # | Место | Что было | Исправление |
|---|---|---|---|
| 1 | `MainActivity.onCreate` | `CrashLoopProtection.isCrashLoopDetected()` (CE-prefs) вызывался **до** guard'а | guard `isUserUnlocked()` перенесён **выше** проверки crash-loop |
| 2 | `SettingsHelper.preferencesName()` | использовал статическое `PACKAGE_NAME`, пустое при вызове из `App.onCreate` → имя `"null.helpers.PREFERENCES"` | параметр `Context` → `context.getPackageName() + …` (миграция основного файла настроек теперь реально работает) |
| 3 | `ProUtils.getProPreferences()` | CE `getSharedPreferences`, а вызывается из `MqttService.startAsForeground()` (directBootAware) | переведено на `StorageHelper.storageContext()` |
| 4 | `PushNotificationMqttWrapper.connect()` → `cancelReconnectionAfterFailure()` | `WorkManager.getInstance()` в CE при каждом MQTT-connect | guard `isUserUnlocked()`; плюс при locked-режиме принудительно `PING_ALARM` вместо `PING_WORKER` (последний тоже идёт через WorkManager) |
| 5 | `PushNotificationProcessor.process()` | вызывается из MQTT (работает в locked), удаляет файлы во внешнем хранилище (CE) | guard в начале; плюс guard в `ConfigUpdater.notifyConfigUpdate()` |
| 6 | `org.eclipse.paho…DatabaseMessageStore$MQTTDatabaseHelper` | SQLite-буфер MQTT в CE-хранилище (`MqttService.onCreate`) | `super(StorageHelper.storageContext(context), …)` → DE |

**Валидация:** `:app:compileMasterReleaseJavaWithJavac` ✅ · `:app:assembleMasterRelease` ✅ BUILD SUCCESSFUL (APK 9.06 МБ, lint 0 errors).

**Дополнительно (консистентность хранилища):** после миграции `moveSharedPreferencesFrom` **перемещает**
файл, поэтому все читатели/писатели одного и того же файла обязаны смотреть в DE. Переведены на
`StorageHelper.storageContext()`: `Const.PREFERENCES` в `AdminActivity` (resetPermissions),
`InitialSetupActivity`, `MainActivity.onConfigUpdateComplete`, `AdminReceiver` (onEnabled /
onProfileProvisioningComplete / updateSettings), а также `CrashLoopProtection` (файл счётчика падений).
Иначе CE-запись создавала файл-«сироту» и данные расходились.

**Вывод (урок):** недостаточно пометить компонент `directBootAware` — нужно проверить **весь**
транзитивный путь его инициализации на любые обращения к CE (SharedPreferences, SQLite, `getDir`,
внешнее хранилище, WorkManager, Glide). Аудит Paho-библиотеки оказался обязательным.

---



**Задача:** устройство-киоск с FBE-шифрованием и экранным паролем после перезагрузки залипало на
экране блокировки ОС — `BOOT_COMPLETED` не приходил, конфигурация не подтягивалась, MQTT не поднимался.

**Решение:** полный Direct Boot — критичные данные (настройки MDM, локальная БД-очередь) перенесены
в **device-protected storage (DE)**, лаунчер и MQTT-сервис стартуют сразу после загрузки,
а всё CE-зависимое (WorkManager, внешнее хранилище, Glide, обои, установка APK) — по `USER_UNLOCKED`.

**Реализовано:**

| Слой | Изменение |
|---|---|
| **новый** `util/StorageHelper.java` | `storageContext()` (DE на API24+), `isUserUnlocked()`, идемпотентная `migrateToDeviceProtectedStorage()` (CE→DE, флаг `de_migrated`), `markLockedBoot()`/`getLockedBootId()`, `persistenceDir()` |
| **новый** `receiver/UserUnlockedReceiver.java` | «второй этап»: миграция + `ServiceHelper.startServices` + kiosk→HOME после разблокировки |
| **новый** `res/xml/data_extraction_rules.xml` | запрет cloud-backup и device-transfer (Android 12+) |
| `helper/SettingsHelper.java` | хранилище выбирается **внутри класса** (`preferencesOf` → DE); `preferencesName()` для миграции |
| `db/DatabaseHelper.java` | `super(StorageHelper.storageContext(context), …)`; `DATABASE_NAME` → `public` |
| `App.java` | `implements Configuration.Provider` (on-demand WorkManager); миграция CE→DE в `onCreate` |
| `util/CrashLoopProtection.java` | `faultPreferencesName()` для миграции |
| `receiver/BootReceiver.java` | guard: в locked-режиме — только маркер в DE, тяжёлая инициализация отложена |
| `service/ServiceHelper.java` | prefs → DE; `forceConfigUpdate` только при unlocked |
| `ui/MainActivity.java` | `directBootAware`; guard в `onCreate`/`onResume`; экран ожидания + `ACTION_USER_UNLOCKED` → `recreate()`; prefs → DE; NPE-safe `onDestroy` |
| `worker/*` (RemoteLog, Push, ScheduledAppUpdate), `pro/worker/DetailedInfoWorker` | guard `isUserUnlocked()` → `Result.success()` |
| `util/RemoteLogger.java`, `helper/ConfigUpdater.java`, `util/InstallUtils.java`, `util/Utils.java` | guard'ы на CE (WorkManager/внешнее хранилище); токен и логи → DE |
| `org.eclipse.paho.*.MqttConnection.java` | персистентность MQTT → DE-каталог (было `getExternalFilesDir` = CE) |
| `AndroidManifest.xml` | `allowBackup=false`+`fullBackupContent=false`+`dataExtractionRules`; `directBootAware` у MainActivity/LauncherAlias/BootReceiver/UserUnlockedReceiver/StatusControlService/MqttService; `LOCKED_BOOT_COMPLETED`; удалён `WorkManagerInitializer` (on-demand init) |

**Техническое ограничение (осознанное):** WorkManager хранит состояние в CE → его инициализация
переведена в on-demand и фактически стартует после разблокировки. В DE работают только
`MqttService` и `StatusControlService`. Работы (`RemoteLogWorker` и др.) ставятся по `USER_UNLOCKED`.

**Валидация:**

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` | ✅ BUILD SUCCESSFUL (после каждого этапа) |
| `:app:assembleMasterRelease` | ✅ BUILD SUCCESSFUL, **lint 0 errors**, APK 9.06 МБ |
| Проверка `packaged_manifests/…/AndroidManifest.xml` | ✅ `directBootAware=true` у 6 компонентов; `LOCKED_BOOT_COMPLETED`; `USER_UNLOCKED`; `allowBackup=false`; `WorkManagerInitializer` **удалён** |

**Инструкция проверки на устройстве:** см. §0.0.6a ниже.

---

## 0.0.6a. Инструкция проверки Direct Boot на реальном устройстве

```powershell
$adb  = "C:\Users\Alexandr\AppData\Local\Android\Sdk\platform-tools\adb.exe"
$aapt = "$env:ANDROID_HOME\build-tools\34.0.0\aapt2.exe"
$apk  = "c:\qmdm\qurity-mdm-android\app\build\outputs\apk\master\release\app-master-release.apk"

# 1. Предусловия: API>=24, FBE-шифрование
& $adb shell getprop ro.build.version.sdk   # >= 24
& $adb shell getprop ro.crypto.state        # encrypted
& $adb shell getprop ro.crypto.type         # file

# 2. Флаги в APK
& $aapt dump xmltree $apk --file AndroidManifest.xml |
  Select-String "directBootAware|LOCKED_BOOT|USER_UNLOCKED|allowBackup"

# 3. Установка (ТОЛЬКО на тестовом устройстве!)
& $adb install -r $apk
& $adb shell dpm set-device-owner kz.qurity.mdm.launcher/.AdminReceiver
& $adb shell locksettings set-pin 1234

# 4. Лог + перезагрузка БЕЗ разблокировки
New-Item -ItemType Directory -Force -Path c:\qmdm\logs | Out-Null
& $adb logcat -c
Start-Process powershell -ArgumentList "-NoExit","-Command","& '$adb' logcat -v time -s QurityMDM:* > c:\qmdm\logs\directboot.log"
& $adb reboot

# 5. DE-режим (экран блокировки НЕ снят)
& $adb shell dumpsys user                       # state=RUNNING_LOCKED
& $adb shell ps -A | Select-String qurity       # процесс жив
& $adb shell run-as kz.qurity.mdm.launcher ls -la /data/user_de/0/kz.qurity.mdm.launcher/shared_prefs
Select-String c:\qmdm\logs\directboot.log -Pattern "LOCKED_BOOT|Locked boot|directBoot|QurityMDM"

# 6. Разблокировка → CE-этап
& $adb shell input keyevent 82; & $adb shell input text 1234; & $adb shell input keyevent 66
Start-Sleep -Seconds 20
& $adb shell dumpsys user                       # state=RUNNING_UNLOCKED
& $adb shell run-as kz.qurity.mdm.launcher ls -la /data/user_de/0/kz.qurity.mdm.launcher/databases
Select-String c:\qmdm\logs\directboot.log -Pattern "USER_UNLOCKED|Configuration updated|user unlocked"
```

**Критерии успеха:** (DE) есть `LOCKED_BOOT_COMPLETED`+маркер, процесс жив, киоск показывает «Загрузка…»,
**нет** `IllegalStateException`/`FileNotFoundException`; (CE) `USER_UNLOCKED` пришёл, настройки/БД лежат
в `/data/user_de/…`, конфигурация подтянулась.

**Матрица:** API 24/30/33–34 · FBE (и FDE, если есть) · Samsung + «чистый» Android · cold boot, reboot без
пароля, reboot в киоске, повторный reboot после миграции (миграция не повторяется).

---

## 0.0.2. Сделано: поле «Основное приложение (киоск)» в панели (вариант 1)

**Симптом (с устройства):** режим киоска не запускается, в логе клиента
`Kiosk mode disabled: please setup the main app!`.

**Причина:** лог достижим только при пустом `configurations.main_app` (проверено по коду
`MainActivity` 2324–2343). А задать `main_app` было **нельзя**: поля `mainApp` не было ни в
типе `Configuration` (frontend), ни в форме конфигурации, ни в payload — grep по `frontend/src`
давал 0 совпадений. Все остальные слои (модель, DTO, сервис, `DeviceService`, клиент) поле
поддерживали. Это дефект панели, **не** следствие правок B/C экрана блокировки.

**Реализовано:**

| Слой | Изменение |
|---|---|
| `frontend/src/types/index.ts` | `Configuration.mainApp?: string` (+ комментарий о влиянии на киоск) |
| `frontend/src/pages/ConfigurationForm.tsx` | `mainApp` в state и в загрузке из `existingConfig`; селектор «Основное приложение (запускается в киоске)» на вкладке «Настройки MDM» (вариант «Сам лаунчер MDM» = `kz.qurity.mdm.launcher` + список приложений каталога + ручной ввод пакета); валидация в `handleSubmit` (при `kioskMode=true` поле обязательно, формат packageId), нормализация `mainApp` в payload |
| `backend/.../dto/ConfigurationRequest.java` | Bean-валидация `mainApp`: `@Size(max=255)` + `@Pattern(^$|packageId)` |
| `backend/.../controller/ConfigurationController.java` | `@Valid` на POST/PUT конфигурации |
| `backend/.../service/ConfigurationService.java` | `sanitizeMainApp()`: trim → пустое в `null` → обрезка → regex; несоответствие → `null` + `log.warn` без значения |
| `backend/.../exception/GlobalExceptionHandler.java` | Обработчик `MethodArgumentNotValidException` → `400 {status,message}` без стектрейсов |
| `.clinerules/03-api-contracts.md` | Раздел про `mainApp` (все слои) и формат ошибок валидации |

**Валидация:**

| Проверка | Результат |
|---|---|
| Backend `.\gradlew.bat compileJava` | ✅ BUILD SUCCESSFUL (EXIT=0) |
| Frontend `npm run build` (vite) | ✅ built, EXIT=0 |
| Frontend `tsc --noEmit` | ⚠️ 25 ошибок, все **предсуществующие** в других файлах; ошибок про `mainApp` — 0 |
| Сквозной тест (dev): `UPDATE configurations SET main_app='kz.qurity.mdm.launcher'` → `GET /rest/public/sync/configuration/test2` | ✅ `"mainApp":"kz.qurity.mdm.launcher"`, `"kioskMode":true` (данные после теста возвращены в исходное состояние) |
| `GET /api/configurations` без токена | ✅ 403 (безопасность не ослаблена) |
| Docker: backend и frontend пересобраны и запущены | ✅ оба `healthy`/`Up` |

**Примечание:** `docker compose build backend` падает с `failed to execute bake: exit status 1`
(локальная особенность bake); обход — `docker build -f backend\Dockerfile -t qmdm-backend:latest backend`.

---

## 0.0.1. Сделано: закрытие экрана блокировки без ручного Home (B + C)

**Симптом (с устройства):** после исправления мигания экран блокировки по-прежнему
не закрывался сам — требовалось ручное нажатие Home.

**Причины (по коду):**
- `LockActivity` объявлена `lockTaskMode="always"` и запускается с `FLAG_ACTIVITY_NEW_TASK`;
  обычный `finish()` не выводит устройство из lock task → система не возвращает HOME.
- Ресивер `ACTION_CLOSE_LOCK` регистрировался в `onResume` и снимался в `onPause`: если
  экран блокировки был в PAUSED/STOPPED, сигнал на закрытие не доходил.

**Реализовано:**

| # | Вариант | Изменение |
|---|---|---|
| B | Ресивер на весь жизненный цикл | `LockActivity`: `registerReceiver` перенесён в `onCreate`, `unregisterReceiver` — в новый `onDestroy` (в `onResume`/`onPause` регистрация убрана) |
| C | Выход из lock task + явный HOME | `LockActivity`: `stopLockTaskIfRunning()` (`ActivityManager.getLockTaskModeState` / `isInLockTaskMode` → `stopLockTask()`), `pressHome()`, единый `closeAndReturnHome()`; используется и в `unlockScreen()`, и при обработке `ACTION_CLOSE_LOCK` |
| — | Предохранитель | Если `configurations.lock == true` (блокировка ещё требуется) — lock task и HOME не трогаем, только `finish()`, чтобы MainActivity вернула корректный экран блокировки |

**Вариант A (резерв, не применён):** убрать `FLAG_ACTIVITY_NEW_TASK` при запуске `LockActivity`
из `MainActivity` — сделать можно, но вызов из `ProUtils.LockScreen()` идёт из
`BroadcastReceiver` (`SimChangedReceiver`), где флаг обязателен; поэтому A — только при
неуспехе B+C на реальном устройстве.

**Валидация:** Android `:app:compileMasterReleaseJavaWithJavac` — ✅ BUILD SUCCESSFUL.

**Требует проверки на реальном устройстве:** экран блокировки закрывается сам (без Home),
при этом lock task корректно снимается; при `configurations.lock = true` устройство остаётся
заблокированным.

---

## 0.0. Сделано в последней сессии: стабилизация экрана блокировки

**Симптомы (с устройства):**
1. При блокировке (незаблокированный ключгард) окно `LockActivity` мигало; в логах
   `ActivityTaskManager: executeRequest failed, too many start request kz.qurity.mdm.launcher`.
2. Причина блокировки (`lockMessage`) не менялась — оставался старый текст.

**Причины (по коду):**
- `MainActivity.showLockScreen()` не был идемпотентным: каждый проход
  `updateConfig()` → `onConfigUpdateComplete()` → `showContent()` → `showLockScreen()`
  запускал новую `LockActivity` (`startActivityForResult`). Плюс обратная связь через
  `onPause()` → `ACTION_SHOW_LAUNCHER` и broadcast `configUpdated` из `ConfigUpdater`.
- `LockActivity` жила наверху задачи (`singleTop`) со `lockTaskMode="always"`, новый текст
  приходил только в extras интента, а `onNewIntent()` отсутствовал → новые extras терялись.

**Исправления:**

| Файл | Изменение |
|---|---|
| `ui/LockActivity.java` | Добавлены `ACTION_CLOSE_LOCK` / `ACTION_MESSAGE_CHANGED` / `EXTRA_MESSAGE`; статический `buildLockMessage(Context)` — единый источник текста (база `R.string.device_locked` + `lockMessage`, пустое игнорируется); реализован `onNewIntent()`; `onResume`/`onPause` регистрируют/снимают локальный receiver; закрытие по broadcast + возврат `RESULT_UNLOCKED` + `finish()` |
| `ui/MainActivity.java` | Флаг `lockScreenShown`: `showLockScreen()` идемпотентен (повторно — только broadcast с новым текстом); `hideLockScreen()` шлёт `ACTION_CLOSE_LOCK` и сбрасывает флаг; `onUnlockCompleted()` не отправляет HOME, если блокировка ещё требуется, и сбрасывает флаг; `onPause()` пропускает `ACTION_SHOW_LAUNCHER`, пока показан экран блокировки; `syncDeviceOwnerLockScreenInfo()` / `clearDeviceOwnerLockScreenInfo()` — `DevicePolicyManager.setDeviceOwnerLockScreenInfo` (Android 8.0+) для динамического текста без пересоздания окна; `createLockScreen()` использует общий `buildLockMessage()` |
| `pro/ProUtils.java` | `LockScreen()` переведён на общий `LockActivity.buildLockMessage()` (раньше всегда `R.string.lock_message`, причина блокировки терялась) |
| `backend/.../service/DeviceService.java` | Если MQTT-publish не удался — `log.warn` с явным указанием, что команда осталась `PENDING` и будет отдана через short-polling |

**Валидация:**

| Проверка | Результат |
|---|---|
| Android `:app:compileMasterReleaseJavaWithJavac` | ✅ BUILD SUCCESSFUL (18 s, EXIT=0) |
| Backend `.\gradlew.bat compileJava` | ✅ BUILD SUCCESSFUL (52 s, EXIT=0) |

**Требует проверки на реальном устройстве:** отсутствие мигания, смена причины блокировки
без перезапуска, корректное закрытие экрана при разблокировке.

---

## 0.1. Сделано в последней сессии: доработка блокировки устройства (3 задачи)

### Задача 1. LockActivity не закрывалась при разблокировке

**Причина:** у `MainActivity` и `LockActivity` был `launchMode="singleInstance"` → обе жили
в разных задачах. `startActivityForResult(intent, 21)` не доставлял результат,
`finishActivity(21)` закрывал активность только внутри своей задачи → экран блокировки
оставался на переднем плане до ручного нажатия Home.

**Исправление:**
- `AndroidManifest.xml`: `LockActivity` — `launchMode="singleInstance"` → **`singleTop`**,
  добавлен `android:excludeFromRecents="true"`.
- `LockActivity`: `unlockScreen()` больше не запускает новую `MainActivity`; возвращает
  `setResult(RESULT_OK)` + широковещательный интент `LockActivity.RESULT_UNLOCKED`, затем `finish()`.
- `MainActivity`: введена константа `REQUEST_CODE_LOCK_ACTIVITY = 21`; в `onActivityResult`
  добавлена ветка → `onUnlockCompleted()`; тот же action зарегистрирован в `initReceiver()`
  (страховка, если результат не доставлен); `onUnlockCompleted()` вызывает
  `finishActivity()` + `Utils.pressHomeWithDelay()`.
- Исправлен баг: строка `"... " + null` давала литерал **`" null"`** в тексте блокировки —
  теперь причина добавляется только если не пустая.

### Задача 2. Причина блокировки при нажатии «Заблокировать экран»

Реализован вариант **per-device** (Flyway **V21**):

| Слой | Изменение |
|---|---|
| БД | `V21__add_device_lock_message.sql` — `devices.lock_message VARCHAR(512)` |
| Backend | `Device.lockMessage`; `DeviceDTO.lockMessage`; `DeviceService`: `setDeviceLocked(deviceId, locked, lockMessage)`, `sanitizeLockMessage()` (trim + лимит 512), `extractLockMessage()` из параметров команды |
| Приоритет | `devices.lock_message` → иначе `configurations.lock_message` (обратная совместимость) |
| Frontend | `DeviceDetail.tsx`: кнопка «Заблокировать экран» открывает модалку с textarea «Причина блокировки» (maxLength 512, необязательно); текст уходит в `parameters.lockMessage` |
| Клиент | Текст приходит в `ServerConfig.lockMessage` и показывается в `LockActivity` — доработок не требовалось |

**Валидация:** причина считается недоверенными данными — trim, отбрасывание пустого, обрезка до 512 символов.

### Задача 3. Клавиша «Недавние» (Recents) при системной подписи

Найдены дефекты в `ProUtils.startCosuKioskMode()` и исправлены:

| Было | Стало |
|---|---|
| База `i = 16` (`GLOBAL_ACTIONS`) — неверная семантика «базы» | `features = LOCK_TASK_FEATURE_NONE`, далее включаются только разрешённые флаги |
| `kioskRecents` → `i = i \| 8 \| 4` (принудительно включал и Home) | `features \|= LOCK_TASK_FEATURE_OVERVIEW` (без побочного Home) |
| `kioskLockButtons` как база маски | Явная обратная семантика: `kioskLockButtons == true` → GLOBAL_ACTIONS не разрешаем |
| Магические числа | Именованные константы `DevicePolicyManager.LOCK_TASK_FEATURE_*` |

Дополнительно (`MainActivity`): перехват `KEYCODE_APP_SWITCH` в `onKeyDown` / `onKeyUp` /
`onKeyLongPress` через `isRecentsKeyBlocked()` — блокирует только при `kioskMode == true`
и `kioskRecents == false`.

### Валидация

| Проверка | Результат |
|---|---|
| Backend `.\gradlew.bat compileJava` | ✅ BUILD SUCCESSFUL |
| Android `:app:compileMasterReleaseJavaWithJavac` | ✅ BUILD SUCCESSFUL |
| Android `:app:assembleMasterRelease` (APK) | ✅ BUILD SUCCESSFUL, lint **0 errors** |
| Frontend `tsc` | ⚠️ не выполнено — `node_modules` отсутствует (типы проверены вручную: `Record<string, string>` совместим с `parameters?: Record<string, any>`) |

**Требуется проверить на устройстве:** закрытие экрана блокировки, отображение причины,
блокировка Recents (нужен киоск-режим + `kioskRecents=false`).

---

## 0.2. Ранее: миграция Picasso → Glide

Загрузчик изображений в Android-клиенте заменён с Picasso на **Glide 4.16.0**.
Поведение сохранено 1:1, новых функций не добавлялось.

| Что | Файл | Результат |
|---|---|---|
| Зависимости | `app/build.gradle` | Glide 4.16.0 + compiler + okhttp3-integration (с `exclude okhttp`, чтобы сохранить okhttp 4.12.0). Picasso удалён |
| Конфигурация загрузчика | **новый** `helper/QmdmGlideModule.java` | `@GlideModule`: OkHttp + подпись `X-Request-Signature` для `/files/**`, поддержка `TRUST_ANY_CERTIFICATE`, дисковый кэш `image_cache` 50 МБ |
| Обёртка для Bitmap | **новый** `util/ImageLoader.java` | `submit()`, `submitFromCache()`, `clear()` — для `WallpaperManager.setBitmap` |
| Инициализация | `App.java` | Убран singleton Picasso (Glide подключает модуль автоматически) |
| Обои | `MainActivity.java` | `loadBackgroundImage`, `loadWallpaperFromNetwork`, `applyHomeWallpaper` (offline-кэш), `applyLockWallpaper`, `applyWallpaperFromUrl`; `initPicasso()` удалён |
| Иконки приложений | `BaseAppListAdapter.java` | `Glide.with(...).load(iconUrl).diskCacheStrategy(ALL)` |
| ProGuard | `app/proguard-rules.pro` | Keep-правила для `AppGlideModule`, `GeneratedAppGlideModuleImpl`, `okhttp3-integration` |

**Валидация:**
- `.\gradlew.bat :app:compileMasterReleaseJavaWithJavac` → **BUILD SUCCESSFUL**
- `:app:assembleMasterRelease` → **BUILD SUCCESSFUL** (lint: 0 errors), APK 8.63 МБ
- `:app:dependencies` → Picasso: **0 вхождений**; Glide 4.16.0 присутствует; okhttp остаётся **4.12.0**.
- Glide compiler сгенерировал `GeneratedAppGlideModule` с `OkHttpLibraryGlideModule` (значит наш
  OkHttp-клиент с подписью реально подключён к загрузке изображений).

**Важно:** поведение сохранено 1:1 — подпись запросов, `TRUST_ANY_CERTIFICATE`, офлайн-фолбэк
(локальный файл → дисковый кэш → сеть), таймаут 15 с, `centerCrop`.

**Решение владельца:** видео-обои **не реализуем** — тема снята с планов.
Glide как загрузчик изображений — оставляем.

---

## 0.2. Ранее (предыдущая сессия): инициализация Memory Bank и .clinerules

Создана структура памяти и правил проекта:

| Артефакт | Содержание |
|---|---|
| `memory-bank/projectbrief.md` | Цели, рамки, структура репозитория, статус зрелости |
| `memory-bank/productContext.md` | Проблемы, которые решает продукт, UX-контракт, антицели |
| `memory-bank/systemPatterns.md` | Архитектура, два API-контура, polling+push, хранилища, диаграмма команды |
| `memory-bank/techContext.md` | Стек, окружение, команды сборки, безопасность и её техдолг |
| `memory-bank/progress.md` | Статус компонентов, техдолг, roadmap |
| `.clinerules/00-project-rules.md` | Перенос прежних общих правил (без потерь) |
| `.clinerules/01-android-client.md` | WorkManager, локальная БД-очередь, Keystore/EncryptedSharedPreferences |
| `.clinerules/02-server-backend.md` | Слои, валидация недоверенных данных, обработка ошибок, Flyway |
| `.clinerules/03-api-contracts.md` | Реестр контрактов `/rest/**` и `/api/**`, синхронизация TS↔Java DTO |
| `.clinerules/04-security-mdm.md` | **Запреты на чтение/логирование секретов, опасные команды, криптография** |
| `.clinerules/05-memory-bank.md` | Обязательный протокол чтения/обновления Memory Bank |

Принятые решения при инициализации:

- Прежний файл `.clinerules` (был **файлом**, не папкой) сохранён как
  `.clinerules.legacy.bak`, его содержимое полностью перенесено в `00-project-rules.md`.
  Бэкап **удалён 2026-11-11** после сверки (§0.0.5).
- В `01-android-client.md` зафиксировано расхождение: гайд Cline упоминает Room,
  но текущий клиент использует прямой SQLite → новые таблицы делаем в текущем стиле,
  переход на Room — отдельная согласуемая задача.

---

## 1. Текущий фокус

**Тема: стабилизация контура удалённого логирования и верификация конфигураций устройств.**

Итог предыдущей сессии: диагностирован инцидент «логи не уходят на сервер».

### Хронология и результат

| Шаг | Действие | Результат |
|---|---|---|
| 1 | Проверка приёма логов на сервере | `POST /rest/plugins/devicelog/log/list/{number}` работает, HTTP 200 |
| 2 | Проверка правил логирования | `logging_rules` пуста → `data: []` в ответе `GET .../log/rules/{number}` |
| 3 | Проверка клиента | `RemoteLogger.postLog` → `LogConfigTable.match` = false → в `logs` ничего не пишется |
| 4 | Временное изменение кода (fallback + клиентский SQL) | Проверено, затем **откачено** по требованию владельца |
| 5 | Итоговая причина | **Правило логирования не задано в конфигурации** — задаётся в UI: Конфигурации → конфигурация → вкладка «Логирование» |
| 6 | Проверка production | `https://hmdm.qrity.kz` возвращает настроенные правила (`level=5`) — там логирование работает |

**Текущее состояние БД (dev-контур):** `logging_rules` = 0 строк, `device_log` = 0 строк — ожидаемо,
правило задаётся через панель.

### Статус рабочего дерева

- Все временные правки кода откачены; контейнер `qmdm-backend` пересобран из актуального кода.
- Папки-дубликаты Android-клиента (`hmdm-android`, `hmdm-android — копия`) удалены —
  единственный клиент теперь `qurity-mdm-android/`.


---

## 2. Открытые вопросы / требуется решение владельца

1. ~~**Логика «Все приложения» в правилах логирования.**~~ ✅ **Решено 2026-11-12** — выбран
   вариант (б): SQL клиента исправлен на `(packageId IS NULL OR packageId = '' OR packageId = ?)`
   (`db/LogConfigTable.FIND_MATCHING`). Проверено unit-тестом на SQLite (5/5). См. §0.0.17.
2. ~~**Техдолг безопасности**~~ ✅ **Закрыт в Sprint 1 (2026-11-12)** — см. `progress.md` §4.1
   (11 пунктов): секреты вынесены из репозитория, HMAC-SHA256 + constant-time, блокировка
   неподписанных запросов (флаг `QMDM_REQUIRE_SIGNATURE`), Mosquitto закрыт, CORS сужен.
   **Остаётся за владельцем:** ротация ранее скомпрометированных значений (если требуется)
   и включение строгого режима подписи после выката backend на прод.
3. **Русские комментарии/локализация** — часть кода содержит кириллицу в смешанных кодировках
   (наследие форка). Нужна ли нормализация UTF-8 по всем файлам.
4. **Переход на Room** — ✅ **Решено: не переходить** (2026-11-12). Обоснование: `db/` —
   ~700 строк на 5 таблиц, Room-compiler недоступен офлайн, миграция затрагивает DE-хранилище,
   а type affinity SQLite уже даёт корректные `ORDER BY`/`WHERE` по числам. Пересмотреть при
   появлении >3 новых таблиц или необходимости связей/реактивности.
5. **89 замечаний ESLint** (`no-explicit-any` — 55, `set-state-in-effect` — 13, …) — разобрать
   и включить `lint` блокирующим в CI. См. `progress.md` §4 (техдолг № 16).

---

## 3. Что делать дальше (ближайшие задачи)

> **Источник истины — `progress.md` §5 (roadmap).** Ниже — сводка актуального состояния на 2026-11-13.

- [x] **Миграция Picasso → Glide** — выполнено, сборка успешна. Glide оставлен как загрузчик изображений.
- [x] ~~Видео-обои~~ — **снято с планов** решением владельца.
- [x] **`FILE_BASE_URL` исправлен** — `qmdm.files.base-url = ${FILE_BASE_URL:${SERVER_URL}/files}`.
      (Мелочь на будущее: в `FileUploadController` остался неактивный inline-дефолт `localhost:8080`.)
- [x] **Семантика «Все приложения»** — реализован вариант (б) (пустой `packageId` в правиле = все приложения).
- [x] **Актуализировать `.clinerules/03-api-contracts.md`** — выполнено 2026-11-13 (§0.0.30).

### Требует оборудования / живого контура (нельзя закрыть из IDE)

- [ ] Киоск после `mainApp` на реальном устройстве; недоступность «Недавние» в киоске.
- [ ] Сквозной поток логов (правило из панели → `device_log`) на dev-контуре.
- [ ] **Доставка команд reboot/lock через MQTT + polling** — полный путь с панелью.
- [ ] **Сквозная проверка `RESET_PASSWORD`/`WIPE_DEVICE` через панель** (нужен `docker compose up`).
- [ ] **Direct Boot: полная матрица** (API 24 / 33+, другие OEM) — API 30 проверен (§0.0.28).
- [ ] **Геолокация: список задач** — см. ниже.

### Задачи по коду (не требуют железа)

- [x] **Геолокация (`device_locations`) — реализована на сервере (2026-11-14, V22).** `sendLocations` сохраняет точки, есть сущность/репозиторий/`LocationService`, `GET .../locations` (+`/latest`), `LocationRetentionJob`, вкладка в карточке устройства. **2026-11-16** добавлены трек (**D16** `GET .../locations/track`) и карта Leaflet с рантайм-настройкой источника тайлов (`/settings`, V24). См. §0.0.37, §0.0.47–0.0.49.
- [ ] Версионирование клиентского API (`/v1`) — требует плана по обратной совместимости.
- [ ] Android Lint: разобрать 92 errors / 375 warnings или зафиксировать `lint-baseline.xml` (техдолг № 18).

---

## 4. Важные «грабли», выявленные в работе

1. **Логи без правила не уходят.** Пусто в `logging_rules` → устройство молчит. Это by design
   текущей реализации, но неочевидно для администратора.
2. **`packageId` в правиле должен точно совпадать** с пакетом-источником лога (`kz.qurity.mdm.launcher`).
3. **Уровень в правиле читается «наоборот»:** `Const.LOG_ERROR=1 … VERBOSE=5`, SQL `level >= logLevel`.
   Для полного потока ставьте `5 (VERBOSE)`.
4. **`ddl-auto: validate`** — любое расхождение сущности и схемы валит старт backend. Схему менять
   только новой Flyway-миграцией (следующий номер — **V25**).
5. **Flyway и удаление файла миграции.** Если миграция применена, но файл удалён — backend не стартует.
   В таком случае нужно вручную удалить запись из `flyway_schema_history`.
6. **Терминал в этой среде нестабилен** — длинные `docker logs`/`grep` лучше сразу писать в файл
   и читать его, а не полагаться на вывод консоли.

---

## 5. Команды быстрой диагностики (dev-контур)

```powershell
# Нормально ли живут контейнеры
docker ps --format "{{.Names}} | {{.Status}}"

# Есть ли правила логирования и логи в БД
docker exec qmdm-postgres psql -U qmdm_user -d qmdm -c "select * from logging_rules;"
docker exec qmdm-postgres psql -U qmdm_user -d qmdm -c "select count(*) from device_log;"

# Что отдаёт сервер клиенту (dev через nginx)
(Invoke-WebRequest 'http://localhost:3000/rest/plugins/devicelog/log/rules/<DEVICE_ID>' -UseBasicParsing).Content

# Что отдаёт production
(Invoke-WebRequest 'https://hmdm.qrity.kz/rest/plugins/devicelog/log/rules/<DEVICE_ID>' -UseBasicParsing).Content
```

---

## 6. Связанные документы

- `progress.md` — полный статус и техдолг.
- `systemPatterns.md` §6.4 — механика удалённого логирования.
- `techContext.md` §5.2 — риски безопасности.
