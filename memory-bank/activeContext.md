# Active Context — Текущий фокус работ

> Живой документ. **Обновляется при каждой смене задачи.**
> Отвечает на вопросы: что делаем прямо сейчас, какие решения приняты, что дальше.

**Последнее обновление:** 2026-12-04 (**Ограничения устройства стали управляемыми (V42): safe boot, USB, no_create_windows.**
Из карточки «Ограничения устройства (Android)» убран бейдж «Управляется отдельной настройкой конфигурации» — вместе с
признаком `managedBySetting` и дублирующей логикой. Тумблер **«Блокировка USB диска»** (`usbStorage`) **разделён** на два
ограничения каталога (`no_physical_media` + `no_usb_file_transfer`), а **`no_safe_boot` стал управляемым** (раньше клиент
блокировал безопасный режим **безусловно** при старте). Поле `usbStorage` теперь **производное** (сервер выводит его из
`restrictions`) — старые APK и compliance не ломаются. Миграция **V42** (только данные, идемпотентно): где
`usb_storage = TRUE` — дописаны USB-ключи; `no_safe_boot` по решению владельца **по умолчанию ВЫКЛ** (миграция его не
проставляет). Клиент применяет safe boot идемпотентно (`Utils.applySafeBootPolicy` из `ConfigUpdater.updatePolicies()`),
при снятой политике ограничение **явно снимается**. Разбор — §0.0.114.)

**Последнее обновление (ранее):** 2026-12-03 (**Сворачиваемые панели (Collapsible/Accordion) в карточке устройства.**
Новый примитив `components/ui/Collapsible.tsx` на **нативном `<details>`/`<summary>`** (гайд `accordion`): без JS-состояния,
эксклюзивность (`name`) не берём (Newly available), внутрь `summary` — только текст и метрика (кнопки рендерятся **вне**
`summary` — правило гайда), состояние раскрытия сохраняется в `localStorage` (`qmdm.ui.collapsed.*`, try/catch).
Применено: **P0** «Установленные приложения» (сворачивается таблица, кнопка «Просканировать» видна, метрика «N из M · снимок …»),
**P1** «Трек геолокации» (целиком), «История точек» в «Геолокации», «Содержимое каталога» и «Полученные артефакты» в
«Удалённой поддержке». Проверки: `tsc` 0 / `eslint` 0 / `vite build` ✅. `Collapsible` — общий; кандидаты на P2
(Settings/DeviceLogs/Dashboard/Applications) описаны в §0.0.113.)

**Последнее обновление (ранее):** 2026-12-03 (**Прод-инцидент MQTT (команды не доходят, удалённое управление/поддержка не работают): диагностика + F1/F2.**
Корень найден по SSH+adb: брокер отвечает `not authorised` клиентам бэкенда (`qmdm-server-in/out` — 186 отказов
за 2 ч, ноль успешных подключений за весь лог), healthcheck брокера `unhealthy` ⇒ **пароль в `.env`-контуре не
совпадает с `mosquitto/config/passwd`** (устройство входит успешно — его пароль верный). Следствия: push не
публикуется, команды идут только 15-мин опросом, **удалённое управление не может стартовать** (TTL 600 с < опрос
900 с). Реализованы: **F1** — `RemoteSessionService` отказывает `503` с причиной, если MQTT недоступен (сессия не
создаётся, «мёртвая» PENDING не блокирует повтор); **F2** — `MqttHealthService` (проба канала + корень причины),
`GET /api/stats/mqtt` → `MqttStatusDto`, лог без обёртки Spring Integration, баннер `MqttStatusBanner` на главной и
в карточке устройства. Проверки: backend `test` ✅ (+`MqttHealthServiceTest` 5/0/0, `RemoteSessionServiceTest` 20/0/0,
снапшот обновлён), frontend `tsc`/`eslint`/`build` ✅. **Владельцу:** задать `MQTT_PASSWORD` в `/home/hmdm/qmdm/.env`
как в `passwd` и `docker compose up -d --no-deps mosquitto backend`. Разбор — §0.0.112.)

**Последнее обновление (ранее):** 2026-12-03 (**Расчистка мусора в Android-клиенте Э0–Э5 — ЗАВЕРШЕНА.**
34 неиспользуемых ресурса и 108 строковых записей удалены (Э1); 3 отсутствовавших RU-перевода добавлены (Э2);
`ObsoleteSdkInt` **108 → 0** в нашем коде, Paho подавлен через `app/lint.xml` (Э3); удалены `ExampleUnitTest`,
`assets/OpenSans-Semibold.ttf`, зависимости `material`/`jakarta.xml.bind-api`/`jaxb-runtime` и **17 мёртвых
констант `Const`** (Э4); baseline перегенерирован: **200 770 → 138 628 байт, 406 → 270 записей** (Э5).
`lint` **0 errors / 0 warnings**, unit **176/0/0**, `assembleMasterRelease` ✅, APK **4.27 → 2.90 MiB** (−1.4 MiB).
Инциденты (исправлены, разобраны в §0.0.111): дублированный «хвост» в `Utils.java`; замена импортов вместо
удаления; **`ViewBindingUtils` — НЕ мусор** (DataBinding `@BindingAdapter`, используется из layout по
`bind:boolToVisible`) — восстановлен. Прогон на `RF8N90KMN9J` — на владельце.)

**Последнее обновление (ранее):** 2026-12-03 (**Инвентарь приложений устройства: «просканировать телефон» → импорт выбранных системных приложений в конфигурацию (V41).**
Новая команда `SCAN_APPS` → push `scanApps` → клиент сканирует `PackageManager` (`QUERY_ALL_PACKAGES` уже объявлен)
и присылает снимок на `PUT /rest/plugins/deviceapps/list/{number}` → таблица **`device_apps`** (JSONB) →
панель `GET /api/devices/{id}/apps` + `POST …/apps/scan` + `POST …/apps/import` (создание записи каталога
`systemApp=true`, `apkUrl=null` + привязка к конфигурации, идемпотентно). Проверки: backend `test` ✅ (524 теста,
Contract Guard / снимок перегенерирован), android `:app:testMasterReleaseUnitTest` ✅ (`InstalledAppsScannerTest` 4/4,
`AppLaunchPolicyTest` 9/9), `:app:assembleMasterRelease` + `lintMasterRelease` ✅ (APK 4.49 МБ), frontend `tsc` 0 /
`eslint` 0 / `vite build` ✅. Прогон на `RF8N90KMN9J` — на владельце. Разбор — §0.0.110.)

**Последнее обновление (ранее):** 2026-12-02 (**Запрет запуска приложений вне списка конфигурации (`blockUnlistedApps`, V40).**
Новое поле конфигурации (default `false`) включает на клиенте «монитор foreground-приложения»: приложение,
которого нет в `applications`, возвращает пользователя на лаунчер. Backend: миграция **V40** + entity/DTO/mapper/
`ServerConfig`. Клиент: чистая `util/AppLaunchPolicy` (**+9 тестов**) вместо «мёртвого» гейта `stopBlockingMode`;
**снят фильтр `android:packageNames`** (иначе события не доходили); always-allow (свой/SystemUI/GSF/установщик/
контроллер разрешений/клавиатура/HOME); админский выход «permissive» сбрасывается при синхронизации.
Панель: тумблер в «Безопасность и доступ». Проверки: backend `test` ✅, android `:app:testMasterReleaseUnitTest` ✅
(`AppLaunchPolicyTest` 9/9), frontend `tsc` 0 / lint 0 / build ✅. `api-surface.txt` не меняется. Прогон на
`RF8N90KMN9J` — на владельце. Разбор — §0.0.109.)

**Последнее обновление (ранее):** 2026-12-02 (**Тёмная тема панели (полный охват) + ограничение режима «самолёт» (`no_airplane_mode`).**
**(1) Режим «самолёт»:** в каталоге ограничений устройства этого значения не было — добавлено на сервере
(`RestrictionCatalog`, группа «Сеть и связь», API 28, значение `no_airplane_mode`) и в панели (`RestrictionSelector`).
Android-код **не менялся**: ограничения применяются обобщённо (`ConfigUpdater` → `RestrictionPolicy` →
`Utils.lockUserRestrictions`). Тест `RestrictionCatalogTest.airplaneModePresent`; `.clinerules/03` §4.3 обновлён (~27).
**(2) Светлая/тёмная тема — по всей панели:** инфраструктура (`<meta name="color-scheme">` + инлайн FOUC-скрипт
в `index.html`, `@custom-variant dark`, `ThemeProvider`/`useTheme`, переключатель **System/Light/Dark** в шапке).
Ключевое решение: тёмная палитра задана **переопределением токенов Tailwind v4** (`--color-gray-*`, `--color-surface`)
в `:root.dark` (правила вне `@layer` → выигрывают у слоя `theme`), поэтому текст/границы/фоны на серой шкале
перекрашиваются **без правки компонентов**; `bg-white` → `bg-surface` (158 замен), акцентные тинты получили `dark:`-варианты
(скрипт), а `text-white`/`bg-black` не тронуты. Исключения откорректированы точечно: QR-код, прогресс-бары `Dashboard`,
декор `Login`, 3 «намеренно тёмные» поверхности (`slate`/`black`).
Проверки: `typecheck:all` — 0, `eslint` — 0, `vite build` — ✅, `legacy-scan` — 2 находки (те же осознанные),
backend-тесты restriction — ✅. Разбор — §0.0.108.)

**Последнее обновление (ранее):** 2026-12-02 (**Лицензирование (офлайн): лимит абонентов + срок, защита от подделки.**
Реализованы ядро и применение: подписанный **Ed25519**-файл лицензии (`QMDM_LICENSE_FILE`/`QMDM_LICENSE`),
проверка **встроенным публичным ключом** (локально, без сети), привязка к **отпечатку установки**
(`license.instance.id` в `app_settings` + файл-зеркало), анти-откат часов (`license.last.seen.at`).
Режим **`hard`**: при недействительной/истёкшей лицензии панель **только на чтение** (выгрузка
отчётов и `/api/license` доступны), единственная команда устройству — **factory reset**
(`WIPE_DEVICE`); превышение лимита блокирует только **новых** абонентов. Точки применения:
`DeviceService.getHmdmConfigForDevice`, `sendCommand`/`prepareCommandToDevice`, `DeviceController`
(create/import), фильтр `LicenseGuard`. Новые эндпоинты: `GET /api/license`, `POST /api/license/reload`
(ADMIN, аудит `LICENSE`). Панель: баннер состояния (`LicenseBanner`) + раздел «Лицензия» в «Настройках».
Вендорский офлайн-инструмент выпуска — `tools/license-issuer/`. **Тесты лицензирования: 22 (зелёные)**;
снимок API обновлён. Разбор решений и threat model — `memory-bank/adr-011-licensing.md`.
**Осталось:** добавить в контракт устройства (`ServerConfig`) осведомлённость о лицензии для клиента,
выкатка на прод-контур, прогон на `RF8N90KMN9J`.

**Последнее обновление (ранее):** 2026-12-01 (**«Редактирование конфигурации»: значения распределены по 7 категориям.**
Было 6 вкладок и «размазанная» безопасность (5 разных карточек в 2 вкладках). Стало **7 категорий**
(Общее / Безопасность и доступ / Сеть и связь / Киоск и оформление / Экран и обновления /
Приложения и файлы / Данные и журналы) и **21 карточка**; всё про безопасность собрано в одну
категорию из 8 карточек с якорными чипами. Вкладки адресуются **ключом**, а не индексом (переход из
валидации киоска больше не зависит от порядка разделов). Вынесены примитивы формы
(`components/configuration/fields.tsx`, `CertificateSelector.tsx`). Попутно: модалка правила
логирования → нативный `<dialog>` (техдолг №28), исправлен нерабочий вариант «Шаблон» заголовка
(`CUSTOM` → реальные ключи клиента `custom1..3`/`imei`/`serialNumber`/`externalIp`), добавлено
предупреждение для «URL нового сервера», подсказки MTU помечены «Android 13+». Разбор — §0.0.107.)

**Последнее обновление (ранее):** 2026-12-01 (**Гигиена сборки: `frontend/.dockerignore` + закрыта оставшаяся lint-ошибка Android.**
`frontend/.dockerignore` (был только у `backend/`) убирает из build-контекста `node_modules/` (~246 МБ),
`dist/` и логи — сборка образа панели не тащит зависимости хоста (они ставятся `npm ci` в build-stage),
и закрыт риск подмены musl-зависимостей образа glibc-файлами хоста при `COPY . .`.
Lint-ошибка `ScheduleExactAlarm` в vendored Paho `AlarmPingSender.java` закрыта **не** записью в
baseline, а **точечным** `@SuppressLint` (ветка API 19–30, где разрешение не требуется; вынесена в
метод `setExactLegacyAlarm`). Разбор — §0.0.106.)

**Последнее обновление (ранее):** 2026-12-01 (**Ограничения устройства (Android User Restrictions): каталог + diff-применение.**
Панель — группированный выбор из курированного каталога (`RestrictionSelector`), сервер
канонизирует и валидирует CSV (`service/restriction/RestrictionCatalog`), клиент применяет
только разницу (`util/RestrictionPolicy`) — устранено «окно» без защиты во время установки
приложений. **Без миграции** (поле `restrictions` осталось CSV). Разбор — §0.0.105.)

**Последнее обновление (ранее):** 2026-11-30 (**MQTT: push-команды не доходили — найдены и устранены две реальные
ошибки клиента + добавлена страховка доставки.** Диагностика по трём источникам (logcat `RF8N90KMN9J`,
лог mosquitto на проде, `tcpdump` на проде): push-канал был **мёртв ~21 час** (подписки нет, у брокера
**250+ неотданных** сообщений для `test3`). **ДЕФЕКТ №1:** `PushNotificationMqttWrapper.connect()` вызывал
лишь `unregisterResources()` (отвязка сервиса) вместо `disconnect()`, поэтому `MqttService` (ключ —
стабильный `clientHandle` = deviceId+URI) **переиспользовал «залипший» `MqttAsyncClient`** и каждая попытка
падала с `MqttException 32110 (CONNECT_IN_PROGRESS)` — отсюда и флуд `MQTT connection failure`.
**ДЕФЕКТ №2:** параллельные `connect()` (ConfigUpdater / worker / reconnect-воркер) → шторм и `session taken over`.
**Исправлено:** `releaseClient()` (полный сброс снимает залипание), `synchronized connect()` + `connectInProgress`,
ветка `32110` (локальный сброс + быстрый повтор +15 с), дедупликация WARN (`util/MqttFailureLogPolicy`,
новый чистый класс + 7 тестов), сторож подключения **30 → 180 с**, и **страховка доставки** — при
`pushOptions=mqtt*` воркер теперь дополнительно делает штатный short-polling, поэтому команды и
`configUpdated` доезжают даже при мёртвом MQTT. **Первопричина MQTT найдена A/B-прогоном
(`targetSdk 30` работает, `36` — висел):** при `targetSdk ≥ 31` `AlarmPingSender` вызывал
`setExactAndAllowWhileIdle` без разрешения **`SCHEDULE_EXACT_ALARM`** → `SecurityException` в потоке
подключения Paho (unchecked, ловится только `catch (MqttException)`) → токен не завершался, подписки не
было. Исправлено: разрешение добавлено в манифест + форк `AlarmPingSender` деградирует до неточного
будильника. Проверено на `RF8N90KMN9J` при `targetSdk 36`: **`connect success!` + `subscribe({[test3]})`**.
Проверки: Android-тесты **156/156**, `assembleMasterRelease` — **BUILD SUCCESSFUL**,
установка на `RF8N90KMN9J` — `32110` больше нет, повторы `connect()` игнорируются, **REST-фолбэк
доставки подтверждён на backend** (`GET /rest/notifications/device/test3` + `short polling`).
Дополнительно исправлено **«крутящееся окно» обновления конфигурации**: `ConfigUpdater.setupPushService()`
держал продолжение обновления на MQTT-колбэке (`checkFactoryReset` как onSuccess/onFailure) — при
незавершающемся подключении экран висел. Теперь конфиг-флоу не зависит от push-канала (проверено:
`checkFactoryReset → updatePolicies → Showing content from setActions → Update flow completed` ≈ за 1 с).
Разбор — §0.0.104.)

**Последнее обновление (ранее):** 2026-11-30 (**Настройка APN (`configuration_apns`, миграция V39) — реализована по всем слоям.**
Добавлена настройка точек доступа (APN) в конфигурацию: панель (раздел «Мобильная сеть (APN)» во
вкладке «Общие настройки» — все поля точки доступа), backend (**V39**: дочерняя таблица
`configuration_apns` + `configurations.apn_override_enabled`, DTO/мапперы, нормализация и дедупликация
в `ConfigurationService`) и Android-клиент (**`ApnPolicyManager`**: `DevicePolicyManager.addOverrideApn` /
`updateOverrideApn` / `removeOverrideApn` + `setOverrideApnsEnabled`; Device Owner, **API 28+**,
MTU — API 33+ (Android 13)). Логика применения вынесена в чистую `util/ApnPolicy` (план add/update/remove по
**подписи записи** — неизменившиеся точки доступа не перезаписываются при каждой синхронизации)
и покрыта **21** тестом (`ApnPolicyTest`). **Пароль APN — учётные данные:** в логи не попадает ни
на сервере, ни на устройстве (в подписи участвует только его SHA-256). Тумблер `apnOverrideEnabled`
по умолчанию **выключен**: неверная точка доступа может оборвать мобильную связь (аналог VPN-lockdown).
Поле `mvnoType` **не добавлялось**: `setMvnoMatchData` публично недоступен, без данных сопоставления
MVNO поле было бы нерабочим. Прежний прототип (`ProUtils.AddAPN` с зашитой точкой доступа и
нерабочий ContentResolver-путь `AddAPN_old`) **удалён**, из манифеста убрано ненужное
`WRITE_APN_SETTINGS` (resolution `signature|privileged` — приложению недоступно). Проверено:
backend `gradlew test` — **474/474** (в т.ч. `ConfigurationServiceApnTest` — 8, попутно найден
и исправлен дефект: `auth_type` — `NOT NULL`, а нормализация могла вернуть `null`),
`compileJava` — OK; frontend `typecheck:all` + `lint` — 0 ошибок, Android unit-тесты — **149/149**,
lint — **0 ошибок**, release-APK (R8) — **4 489 402 Б**, `json.ApnSettings` пережил минфикацию.
**Прогон на `RF8N90KMN9J` (шаги 1–3) выполнен.** **Выкатка на боевой контур ВЫПОЛНЕНА
2026-11-30 (backend + панель одной партией, 21 файл, `temp/apndeploy/`).** Первая попытка упала:
`Schema-validation: missing column [mtuv4] in table [configuration_apns]` (Hibernate для `mtuV4`
вывел `mtuv4`, миграция создала `mtu_v4`) → сервис вернули откатом (~1 мин), исправили (явные
`@Column` у всех полей) и добавили страж-тест `ConfigurationApnSchemaTest`; повторная выкатка
успешна: backend `Started … in 16.174 s`, health `UP`, Flyway `39`, `configuration_apns` (22 колонки),
`configurations.apn_override_enabled`, панель `index-Di7VQ2mV.js` / `200`, анонимный `/api` → `401`,
контракт `apnSettings`/`apnOverrideEnabled` виден в OpenAPI. Бэкап/теги:
`/home/hmdm/apndeploy_backup_20261130_142110`, `qmdm-{backend,frontend}:pre_apn_20261130_142110`.
**Осталось:** функциональный прогон в панели (владелец): включить APN в конфигурации тестового
устройства → на устройстве ожидается `APN applied: added=1 …`, повторная синхронизация — без
`added/updated`, снятие тумблера — `removed=1` (шаги 4–5 в `adr-010-apn-override.md` §6.1/§8.4).)

**Последнее обновление (ранее):** 2026-11-29 (**Харденинг по результатам AppSec-аудита (`scan/`) — реализован.**
Закрыт **реальный дефект backend**: `FileUploadController` строил имя файла из недоверенного
`getOriginalFilename()` («всё после последней точки» пропускает `../`) → запись за пределами каталога
загрузки (находка semgrep `tainted-file-path`, CWE-23). Введён чистый `util/SafeFileNamePolicy`
(UUID + расширение `\.[A-Za-z0-9]{1,10}` + `resolveWithin`), `upload-apk-info` берёт фактический путь,
`upload-apk-info`/`delete` получили `@PreAuthorize('device:write')`. **Клиент:** release — **только TLS**
(`network_security_config.xml`, cleartext=false; HTTP лишь в варианте `debug`), **подпись v1+v2+v3**
(Janus), явный `exported=true` для SIM/Shutdown-ресиверов + проверка action, удалена неиспользуемая
`INJECT_EVENTS`. Ложные срабатывания («secrets» — наши строки UI и GUID WebSocket; insecure RNG /
raw SQL / MD5 — библиотеки) разобраны с доказательствами. Backend **465** тестов (457 +
`SafeFileNamePolicyTest` 8), снимок API — дифф только 2 маршрута. Разбор — `adr-009-appsec-hardening.md`,
правило — `.clinerules/04 §3c`.)

**Последнее обновление (ранее):** 2026-11-29 (**Дерево групп: компании и проекты — Этап 1 (бэкенд) реализован и
проверен на стенде.** Задача: «Устройства распределены по дереву групп (организаций и проектов): My Company →
Management/Sales/Warehouse Devices». Иерархия **уже была в схеме** (`device_groups.parent_id` + FK с V1), но
сущность её не маппила — поэтому схему не переделывали, а «включили»: **V37** (индекс по родителю,
уникальность имени **в пределах родителя**, `default_configuration_id`, корень `My Company`) и **V38**
(бэкфилл `devices.version = NULL`). API: `POST /api/groups/{id}/move` (ADMIN), мутации групп — только ADMIN,
у устройств `includeDescendants` (по умолчанию `false`), enrollment по пути (`groups: "My Company/Sales Devices"`)
с конфигурацией узла; чистая `GroupTreePolicy` (цикл/глубина 10/поддерево/резолв пути). Тесты **457/457**
(`GroupTreePolicyTest` 9, `GroupServiceTest` 7), снапшот API обновлён (только добавления). Прогон на стенде:
409 дубликат в родителе, 400 перенос в потомка, 200 перемещение, devices 0/1 по флажку подгрупп, enrollment дал
группу и конфигурацию. **Попутно исправлены 2 реальных дефекта:** «привязка устройства к группе» (D10) не
работала вовсе (контроллер без транзакции → `merge` с пустым `@Version`) и `devices.version = NULL` ломал commit
(V38). **На прод НЕ выкачено.** **Этап 2 (панель) — ВЫПОЛНЕН 2026-11-29** (страница-дерево с диалогами на
`<dialog>`, единый `GroupSelect`, галочка «включая подгруппы» в фильтре устройств; `tsc`/`eslint`/`build` — 0;
коммит `9543246`). Осталось: проверка в панели на стенде и выкатка **backend + панель одной партией** — иначе
операторы увидят кнопки групп, но получат `403` (мутации только ADMIN). Ранее: 2026-11-28 (**Трек геолокации: учёт разброса GPS + привязка к дорогам
(self-hosted OSRM).** Отображение трека переработано: раскраска линии по скорости, стрелки
направления, точки с кластеризацией, круги стоянок, **штриховые участки «нет данных»** вместо
выдуманной прямой. Подготовка — чистые функции `utils/track.ts` (выбросы, стоянки, сглаживание
**по непрерывным участкам**, сегменты со скоростью/разрывом). Привязка к дорогам — **свой OSRM** в
`docker-compose.yml` (compose-профиль `matching`, профили `car`+`foot`, городской экстракт,
расширяемо до страны), новый эндпоинт **D16a** + настройки **S9/S10**, **fail-soft** (`200` +
`source=RAW` + причина вместо 5xx), кэш LRU, метрика `qmdm.mapmatching.requests`. Разбор —
§0.0.101 и `adr-008-track-map-matching.md`.) Ранее: 2026-11-27 (**Дефект №44 закрыт и выкачен: действия геозон писали в БД
в `afterCommit` ⇒ записи (строка `commands`, флаг `devices.locked`) молча откатывались; в аудите было
`applied`, телефон не блокировался.** Исправление: двухфазное исполнение — `planActions(...)` пишет
команду и флаги в транзакции оценки, после коммита только публикация push и аудит
(`DeviceService.prepareCommandToDevice` + `publishPreparedCommand` `REQUIRES_NEW`).
Заодно `ENABLE_KIOSK_MODE`/`DISABLE_KIOSK_MODE` получили push-типы `enableKiosk`/`disableKiosk`
и обработку в клиенте (`KioskCommandPolicy`, единая точка `MainActivity.applyKioskMode`).
Backend **413/413**, Android **114/114**, lint 0 errors, APK 4.47 МБ; выкатка backend на прод —
`MD5_ALL_OK (6)`, `bake exit=0`, Flyway **v35**, 0 ошибок, соседи не тронуты. Подробности — §0.0.100.
Прогон на устройстве (LOCK + KIOSK) — **ожидается от владельца** (adb к телефону недоступен).
Ранее: **выкатка на прод `hmdm.qrity.kz` — ВЫПОЛНЕНО И ПРОВЕРЕНО.** Выкачены незакатанные правки §0.0.96 (геозоны: выключенная зона + доставка действий на устройство) и `audit.ts`: **CHANGED=6, ONLY_LOCAL=1, ONLY_PROD=0**, `MD5_ALL_OK (7)`, `bake exit=0`, backend healthy ~50 с, **Flyway остался v35** (миграций нет), реальных ошибок **0**, соседние сайты не тронуты (Up 6 days), аноним `/api/**` → **401**, health/панель → **200**. Бэкап `proddeploy_backup_20261127_162637`, safety-теги `pre_prod_20261127_162637`. Подробности — §0.0.99. Ранее в тот же день — **экран блокировки «неубиваемое окно» (фазы 1+2), проверено на `RF8N90KMN9J`** (§0.0.98). Ранее в тот же день (экран блокировки): при блокировке выводится окно **без Recents**, **статус-бар недоступен**, **закрыть нельзя**; кнопка UNLOCK удалена (была «для теста»); поддержка **всех API по возможности**. Сделано: `LockActivity` = COSU-сессия (`setLockTaskFeatures(NONE)` + `setStatusBarDisabled` + immersive + оверлеи-заглушки), перехват `BACK/HOME/APP_SWITCH/MENU`, восстановление общесистемных настроек при разблокировке; фикс API-guard `disableStatusBar` (**S(31) → M(23)** — на Android 6–11 статус-бар молча не отключался); маска фич вынесена в чистую `KioskFeaturePolicy` (+8 тестов); единый путь `MainActivity` → `LockActivity` для всех API; SIM-экран закрывается автоматически при разрешённой SIM. Android-набор **100/100**, lint **0 errors**, APK **4.47 МБ**, один dex; **прогон на `RF8N90KMN9J` ✅** (lock task `LOCKED`, статус-бар скрыт и не выдвигается, Home/Recents/Back не работают, при разблокировке всё восстановлено, 0 FATAL). **Фаза 2** (`DISALLOW_CREATE_WINDOWS`) — реализована и **проверена на устройстве**: ограничение включается при блокировке и снимается при разблокировке; эмпирически подтверждено, что оно блокирует и **наши** оверлеи (поэтому на API 21–22 сознательно не включается — там оверлей единственный барьер). Подробности — §0.0.98. Ранее: **G13 + QR-фикс + G7 — ВЫКАЧЕНО НА ПРОД `hmdm.qrity.kz`.**
37 файлов staging, `MD5_ALL_OK`, `only_prod=0`, safety-теги `pre_g13_20261124_080051`, backend healthy;
**прод-проверка G13:** `7d`→`DAY` (logs 4096 / commands 3), `24h`→`HOUR` (24 точки), `42y`→откат к `7d`;
**QR:** payload несёт `kz.qurity.mdm.DEVICE_ID=test4`, `BASE_URL`, компонент `kz.qurity.mdm.launcher.AdminReceiver`;
**G7:** код в образе (`MetricsAccessFilter`, `MdmMetrics`, `micrometer-registry-prometheus-1.13.13.jar`),
активация мониторинга — аддитивным шагом (`compose config` → OK). Разбор — §0.0.87, §0.0.86. Ранее:  Бизнес-метрики `config/MdmMetrics` + `job/MetricsGaugeJob`; экспорт `/actuator/prometheus` (micrometer), доступ — **HTTP Basic с технической ролью `MONITORING`** (отдельная цепочка `@Order(1)` + `security/MetricsAccessFilter`, учётные данные только из env, **fail-closed 401**, constant-time, НЕ JWT панели). Невалидное `management.endpoint.prometheus.access` (нет в SB 3.3.11 — молчаливый no-op) **удалено**. Инфраструктура — профиль `monitoring`: Prometheus наружу не публикуется, Grafana — `127.0.0.1:3001`, datasource+дашборд (13 панелей) провижнятся из `monitoring/grafana/**`. Заодно починены 2 теста, сломанные WIP предыдущей сессии (`ArtifactServiceTest`, `RemoteSessionServiceTest` — не передавали новый `MdmMetrics`). Разбор — `techContext.md` §3.3c, §0.0.85.) Ранее: **ретеншен телеметрии — ВЫКАЧЕНО НА ПРОД** (§0.0.84/§0.0.84-бис); **карты** (§0.0.83); **меню/«Сертификаты»** (§0.0.82); **G9 — проверено на устройстве** (§0.0.81).

**Последнее обновление (ранее):** 2026-11-21 (**Время в панели + мобильная вёрстка: дефект «часового пояса» закрыт по варианту B.** Найдено: контейнеры работали в **UTC** (`TZ` пуст), а боевой контур — в `Asia/Almaty`, при этом backend хранит время как `LocalDateTime` (`TIMESTAMP WITHOUT TIME ZONE`), а панель **добавляла `Z`** и трактовала «стенное» время как UTC → «Последняя активность» и статус «Онлайн» были сдвинуты. Исправлено: `parseServerDate` больше не добавляет `Z`, добавлен `toServerLocalIso` для исходящих `LocalDateTime`-фильтров, `TZ`/`PGTZ`/`tzdata` зафиксированы в compose/Dockerfile. Мобильные дефекты: `overflow-visible` у 4 таблиц → `.table-scroll` + `tabIndex`/`role="region"` (меню действий устройств вынесено в портал — иначе обрезалось прокруткой), диалоги на `100dvh` + прокрутка тела (главный дефект — `GeofenceFormModal`: кнопка «Создать» была недоступна), QR адаптивный, `viewport-fit=cover`. Проверки: `typecheck:all` ✅, `lint` ✅, `build` ✅ (33 с). Подробности — §0.0.79.)

**Последнее обновление (ранее):** 2026-11-20 (**Техдолги №37 и №38 закрыты, ВЫКАЧЕНЫ НА ПРОД И ПРОВЕРЕНЫ НА ЖИВОМ УСТРОЙСТВЕ `RF8N90KMN9J` (= `test3`).** Миграция **V30** применена на `hmdm.qrity.kz` (`30|30|t`, колонка `max_long_side`, ключ `remote.session.max.long.side=854`). Прогон подтвердил замеры: **кадр 384×854 (длинная сторона ровно 854, до правки портрет давал 1850)**, **36.3 КБ** вместо ~101 КБ, **2.39 fps**, **0.71 Мбит/с**; **`framesSent=18`** при остановке с панели (было пусто). Проверки: backend **319** тестов, Android **89**, APK **4.46 МБ**, lint/typecheck/build чисто; устройство — **0 FATAL**. Подробности — §0.0.78 → §0.0.77 → §0.0.76.)
## 0.0.114. Ограничения устройства стали управляемыми (V42): safe boot, USB, no_create_windows (2026-12-04)

**Задача владельца:** «Сделать `no_safe_boot` реально управляемым; “Блокировку USB диска” разделить и поместить в
“Ограничения устройства (Android)”; “Запретить окна поверх других приложений” активировать, если не работает».

**Как было (по коду):** из четырёх записей каталога с бейджем «Управляется отдельной настройкой» реальной настройкой
управлялся только USB: `lockUsbStorage(usb_storage)` ставил **сразу два** ограничения; `no_safe_boot` клиент ставил
**безусловно** (`MainActivity` → `Utils.lockSafeBoot`), игнорируя одноимённый чекбокс; `no_create_windows` управлялся
каталогом и экраном блокировки (`LockActivity`/`ProUtils` учитывают политику).

### Решение владельца
- **Safe boot — «по умолчанию ВЫКЛ»:** миграция значения не проставляет, администратор включает сам.

### По слоям
| Слой | Изменение |
|---|---|
| backend | `RestrictionCatalog`: признак `managedBySetting` удалён как мёртвый код; добавлен `blocksUsbStorage(csv)`. `ConfigurationService` **выводит `usbStorage` из `restrictions`** (значение из тела запроса игнорируется). Миграция **V42** (данные, идемпотентно) для строк `usb_storage = TRUE`. Тесты: `RestrictionCatalogTest` (+`blocksUsbStorage`), `ConfigurationServiceRestrictionTest` (+2), новый `SplitUsbStorageRestrictionsMigrationTest` |
| клиент | `MainActivity`: убран безусловный `Utils.lockSafeBoot`. `Utils`: `applySafeBootPolicy(boolean)` (add/clear) вместо `lockSafeBoot`; удалён `lockUsbStorage` и его вызов. `ConfigUpdater.updatePolicies()`: добавлен идемпотентный `applySafeBootPolicy()`. `lockRestrictions()` в `updatePolicies` **намеренно не добавлен** — он вернул бы `no_install_apps` до установки приложений |
| панель | `ConfigurationForm`: удалён тумблер `usbStorage` («Защита устройства и доступ»); в «Ограничениях устройства (Android)» — подсказка о разделении. `RestrictionSelector`: удалены тип и разметка бейджа. `types/index.ts`: `usbStorage` помечено производным |

### Почему безопасно
- **Старые APK:** сервер шлёт `usbStorage`, выведенный из `restrictions` → USB-запрет не пропадает; compliance
  (`usbStorageBlocked` из `configurations.usb_storage`) не меняется; значение из запроса игнорируется.
- **Stale-ограничение:** на развёрнутых устройствах `DISALLOW_SAFE_BOOT` «залипло» (ставилось безусловно, не трекалось) —
  `applySafeBootPolicy(false)` его **явно снимает**.
- **Регрессия установки приложений** исключена (см. выше про `lockRestrictions()`).

### Проверки
- backend `test` ✅ (534/0/0), snapshot без диффа (маршруты не менялись), frontend `tsc`/`eslint` ✅,
  android compile/unit-тесты **176/0/0** ✅, `:app:lintMasterRelease` ✅, `:app:assembleMasterRelease` (R8) ✅.
- **Устройство `RF8N90KMN9J` (Samsung SM-A315F, Android 12) — ПРОЙДЕНО:**
  1. **Снятие «залипшего» safe boot:** до установки `dumpsys user` содержал `no_safe_boot` (ставился прежним
     безусловным вызовом). После установки нового APK и успешного `GET /rest/public/sync/configuration/test3 → 200`
     (`Configuration updated`) ограничение **снято** (`Utils.applySafeBootPolicy(false)`).
  2. **Включение:** конфигурации заданы `no_safe_boot,no_usb_file_transfer,no_physical_media,no_create_windows` →
     после синка в `dumpsys user` **все четыре** присутствуют (USB-ограничения — по отдельности, независимо).
  3. **Снятие:** конфигурация возвращена к `restrictions = NULL` → после синка **все четыре сняты**
     (в т.ч. `no_create_windows` — подтверждает управление каталогом, а не транзиентным экраном блокировки).
  4. **0 настоящих FATAL**: единственный `FATAL EXCEPTION` — `RemoteServiceException: shell-induced crash`
     от намеренного `adb shell am crash` (перезапуск процесса). Прочее чисто: `Serial number: RF8N90KMN9J`
     (reflection с R8 работает), `SendDeviceInfo … HTTP 200`, ошибок `call adapter` нет.
- **Конфигурация prod возвращена в исходное состояние** (`restrictions = NULL`, `usb_storage = false`).
- **Инцидент среды (не дефект):** сначала устройство было в роуминге мобильной сети с подменой DNS — домен
  сервера резолвился в приватный carrier-IP, HTTPS шёл на `10.77.6.9`, prod-nginx не получал запросов,
  клиент писал `Failed to update config: server error`. После подключения к Wi-Fi (`beeline30_5g`) домен
  резолвится верно и синхронизация проходит. Вывод: проверять на устройстве только при нормальном выходе в сеть.


## 0.0.113. Сворачиваемые панели (Collapsible/Accordion) в карточке устройства (2026-12-03)

**Задача владельца:** «в карточке устройства “Установленные приложения” сделай Collapsible или Accordion — много места
занимает; посмотри для других, где можно применить этот стиль» → выбран объём **P0+P1 + сохранение состояния раскрытия**.

### Правки по итогам просмотра (2026-12-03)
| Замечание владельца | Что сделано |
|---|---|
| «Трек геолокации», «Содержимое каталога», «Полученные артефакты», «Установленные приложения» — **чёрные в тёмной теме** | **Корень:** в `:root.dark` серая шкала **инвертируется** (`--color-gray-800: #f1f5f9`), а мои `dark:text-gray-100`/`dark:text-gray-300`/`dark:bg-gray-800`/`dark:border-gray-700` «переворачивали» её обратно. Убраны **все** `dark:*-gray-*` (9 мест: `Collapsible` 3, `InstalledAppsPanel` 6) — теперь работают токены темы. Добавлены корректные dark-варианты для **акцентов** (бейдж «системное», предупреждение об обрезке, баннер MQTT): `dark:bg-*-500/10`, `dark:text-*-300`. Правило внесено в `.clinerules/06-frontend-web` §4.3 |
| «Установленные приложения» — в конец страницы | Блок перенесён **после** основной сетки (Быстрые действия/Назначения + История команд), перед диалогом подтверждения |
| «Удалённое управление» и «Удалённая поддержка» — на одну линию, равной высоты | Обе панели в одном `grid grid-cols-1 lg:grid-cols-2 gap-6 items-stretch`; корни карточек получили `h-full` (`RemoteControlPanel` — вместо `mb-6`) |
| «Установленные приложения» — прилипала к «Геолокации» и «Истории команд» | У сетки (`grid-cols-3`: Геолокация + История команд) **нет нижнего отступа**, а у панели не было верхнего → блоки соприкасались. Панель получила `mt-6` (24 px сверху, как `mb-6` в разделении остальных блоков); снизу отступ даёт сама страница (`py-8`) |
| «Установленные приложения» — отступ как у других карточек | `Collapsible` приведён к структуре соседних карточек: **`p-6` на самой карточке** (24 px со всех сторон), заголовок с `mb-4` (как `<h3 class="… mb-4">` в других панелях), строки «Показать/Скрыть» и контент — без собственных боковых отступов (`py-1` / `mt-4`). Ранее отступы задавались построчно (шапка `p-6`, строка `pb-4`/`pb-6`, контент `px-6`), из-за чего свёрнутая панель выбивалась из ряда |

Проверки: `tsc` 0 / `eslint` 0 / `vite build` ✅; в исходниках `dark:*-gray-*` — **0**; локальный
контейнер `qmdm-frontend` пересобран (в бандле `items-stretch` и `dark:bg-indigo-500`, `dark:text-gray-100` отсутствует).

### Примитив
`frontend/src/components/ui/Collapsible.tsx` — нативный `<details>`/`<summary>`, только Tailwind:

| Возможность | Реализация |
|---|---|
| Режим «свернуть тело» | задан `actions` (кнопки) → шапка рендерится **вне** `<details>`, сворачивается только контент |
| Режим «свернуть панель» | без `actions` → `<details>` охватывает панель, `summary` = иконка + **текст** (без `<h3>`) + метрика |
| Метрика | prop `summary` (напр. «312 из 312 · снимок 03.12 15:02», «12 артефактов») |
| Сохранение раскрытия | `persistKey` → `localStorage['qmdm.ui.collapsed.' + key]`; чтение при монтировании, запись в `onToggle`; `try/catch` (приватный режим не ломает панель) |
| Встраивание | `embedded` — без рамки/отступов карточки (внутри существующих карточек) |
| Маркер | `list-none [&::-webkit-details-marker]:hidden`, шеврон `ChevronRight` + `group-open:rotate-90` |

### Где применено
| Место | Режим | `persistKey` |
|---|---|---|
| «Установленные приложения» (`InstalledAppsPanel`) | тело (шапка с «Просканировать» видна) | `device-installed-apps` |
| «Трек геолокации» (`DeviceDetail`) | целиком | `device-track` |
| «История точек» в «Геолокации» (`DeviceDetail`) | embedded-тело | `device-location-history` |
| «Содержимое каталога» (`RemoteSupportParts.ListingSection`) | тело (переключатель снимков — `actions`) | `device-support-catalog` |
| «Полученные артефакты» (`RemoteSupportParts.ArtifactsSection`) | тело | `device-support-artifacts` |

Не трогали: «Удалённое управление» (кнопки — важны), «Быстрые действия», «Назначения», «История команд» (короткие / уже `max-h`).

### Соблюдение гайда `accordion`
- «Build accordions from a set of adjacent `details` elements» — используем `<details>`, а не самописный JS-аккордеон;
- warning гайда про заголовки и интерактив внутри `summary` — соблюдён (см. таблицу режимов): кнопки вынесены в шапку, `<h3>` не внутри `summary`;
- эксклюзивность (`name`) **не используем** (гайд: «Avoid exclusive accordions»; статус Newly available — вне `build.target`);
- не добавляли arrow-key/roving tabindex/`Home`/`End` (гайд запрещает);
- `::details-content`/`interpolate-size` не используем (Baseline 2025-09 / только Chromium) — контент в обычном `<div>`, анимации нет.

### Проверки
| Проверка | Результат |
|---|---|
| `tsc --noEmit` (app) | ✅ 0 |
| `eslint .` | ✅ 0 |
| `vite build` | ✅ |

### P2 (не в этой итерации, кандидаты)
`pages/Settings.tsx` (6 секций → «оглавление»), `pages/DeviceLogs.tsx` (блок фильтров), `pages/Dashboard.tsx` (аналитика
таймсерий), `pages/Applications.tsx` (список версий внутри карточки), блоки фильтров `Geofences`/`Alerts`.

---

## 0.0.112. Прод-инцидент MQTT + F1/F2 (2026-12-03)

**Симптом (владелец):** «опять проблема с MQTT. команды не доставляются. Удалённое управление и Удалённая
поддержка не работают».

### Диагностика (SSH `hmdm@192.168.2.100` + adb `RF8N90KMN9J`)

| Проверка | Факт |
|---|---|
| Клиенты бэкенда в брокере | `qmdm-server-in` — **112** отказов, `qmdm-server-out` — **74** за 2 ч; **за весь лог** ни одного `New client connected` для `qmdm-server*` (только `disconnected: not authorised`) |
| Healthcheck брокера | `exit=1 Connection error: Connection Refused: not authorised` → `qmdm-mosquitto` **unhealthy** |
| Лог бэкенда | `Failed to publish push to test3: error occurred in message handler [bean 'mqttOutbound']` + `Push not published for command … (START_REMOTE_CONTROL / STOP_REMOTE_CONTROL / REQUEST_SCREENSHOT / REBOOT), device test3: left PENDING for polling` — **с 08:49**, т.е. до установки очищенного APK (11:56) |
| Устройство | **исправно**: `New client connected … as test3 … u'qmdm'`, `PINGREQ from test3` каждые 5 мин; logcat `MqttAlarmPingSender: Sending Ping` |
| Креды | в backend и mosquitto **одинаковые** (username 5 Б = 4 симв. `qmdm`; password 8 Б = 7 симв., дефолт compose `qmdm123`), но `mosquitto_pub -u qmdm -P qmdm123` → **отказ** ⇒ в `mosquitto/config/passwd` (13 ноя) **другой** пароль — тот, которым успешно входит устройство |
| Топики | **совпадают** (клиент `subscribe(deviceId)`, сервер publish в `deviceId`) — не причина |
| Compose | MQTT-строки не менялись (те же `${MQTT_*:-…}`); контейнеры подняты 03:27 UTC; `docker-compose.yml` правился 2026-12-02 23:20 (другие настройки) |

**Корень:** контур публикует дефолтным паролем, а `passwd` содержит пароль устройства ⇒ бэкенд **не может
опубликовать ни один push**. Следствия: команды доезжают только 15-мин опросом; **удалённое управление не может
стартовать вообще** (TTL сессии 600 с < интервал опроса 900 с, watchdog закрывает PENDING-сессию раньше claim).

**Исправление (владелец; трогает секреты):** в `/home/hmdm/qmdm/.env` — `MQTT_USERNAME`/`MQTT_PASSWORD` как в
`mosquitto/config/passwd` (= как в APK `local.properties`), затем
`cd /home/hmdm/qmdm && sudo docker compose up -d --no-deps mosquitto backend`.
**Не** перегенерировать `passwd` под `qmdm123` — тогда отвалится устройство (пароль «зашит» в APK).

### F1 — удалённое управление vs polling (код)
`RemoteSessionService.request`: проверка `MqttHealthService.snapshot().healthy()` **до** создания сессии и
`Delivery.PUBLISHED` **после** публикации → при недоступном MQTT **503 SERVICE_UNAVAILABLE** с причиной;
транзакция откатывается (нет «мёртвой» PENDING-сессии, повторный запуск не блокируется 409-м). TTL команды
`START_REMOTE_CONTROL` теперь ≥ TTL сессии (`max(DEFAULT_COMMAND_TTL_MINUTES, ceil(ttl/60))`).
Панель показывает текст 503 (`getApiErrorMessage`) — админ видит причину, а не «ничего не произошло».

### F2 — видимая деградация и понятная причина (код)
| Артефакт | Что делает |
|---|---|
| `mqtt/MqttHealthService` (**новый**) | состояние канала: `healthy`, `lastSuccessAt/lastFailureAt`, **корень** причины, `consecutiveFailures`; активная проба раз в 60 с (`qmdm.mqtt.health-interval-ms`) в `qmdm/healthcheck/backend` (устройства не подписаны) |
| `mqtt/MqttPublisher` | `recordSuccess()/recordFailure()`; в лог — `MqttHealthService.rootCause(e)` (напр. `MqttException: Connection Refused: not authorised`), а не обёртка `MessageHandlingException` |
| `dto/stats/MqttStatusDto` + `GET /api/stats/mqtt` | контракт для панели (`stats:read`), секретов нет |
| Панель | `api/mqttStatus.ts`, `components/ui/MqttStatusBanner.tsx` — баннер на главной и в карточке устройства («MQTT недоступен: команды доставляются только 15-минутным опросом…») |

### Проверки
| Проверка | Результат |
|---|---|
| `MqttHealthServiceTest` (**новый**) | ✅ **5/0/0** |
| `RemoteSessionServiceTest` (+F1-тест) | ✅ **20/0/0** |
| Backend `gradlew test` (полный, вкл. Contract Guard) | ✅ BUILD SUCCESSFUL; снапшот обновлён (дифф: `+GET /api/stats/mqtt`) |
| Frontend `tsc` / `eslint` / `vite build` | ✅ 0 / ✅ 0 / ✅ |

### Осталось / замечено
* Владельцу: правка `.env` + пересоздание контейнеров, затем проверка (`docker compose ps` → mosquitto **healthy**;
  брокер → `New client connected … qmdm-server-in`; бэкенд → `Push published to device test3`; панель → сессия стартует).
* **Безопасность:** порт брокера **доступен из интернета** (в логе масса сканеров: `First packet not CONNECT`,
  `not authorised`) — проверить ACL (разрешает ли бэкенду publish в `<deviceId>`) и ограничить доступ (§04).
* Мёртвый код: `CommandRepository.findExpiredCommands` — 0 вызовов.

---

## 0.0.111. Расчистка мусора в Android-клиенте (Э0–Э3, в работе) — 2026-12-03

**Задача владельца:** «посмотри, что не используется в клиенте; план очистки от мусора или исправления» → выбран порядок **Э0→Э5**.

### Методика (что использовалось как доказательство)
| Источник | Роль |
|---|---|
| `app/lint-baseline.xml` + `lint-results-masterRelease.txt` | неиспользуемые ресурсы, i18n, устаревшие API-ветки |
| `mapping/masterRelease/resources.txt` (R8) | что реально вырезано из ресурсов |
| `mapping/masterRelease/usage.txt` (R8) | **НЕ оракул**: при `-optimize` R8 инлайнит/сливает классы (`MainActivity`, `Utils` в списке) |
| свой скрипт по `app/src`+`lib/src`+XML+gradle | мёртвые классы/константы (word-boundary, с учётом манифеста) |

### Выполнено (Э0–Э5 — ЗАВЕРШЕНО)
| Этап | Сделано | Проверка |
|---|---|---|
| **Э0** | `lint { xmlReport true }` + комментарий про baseline приведён к фактам; добавлен `app/lint.xml` (path-scoped подавление Paho: `ObsoleteSdkInt`, `Range`) | lint 0 errors |
| **Э1** | удалено **34** неиспользуемых ресурса (3 drawable-файла, 2 color, 4 dimen, style `LineSeparator`, **24 строки**; 108 строковых записей в 13 файлах `values*`) | lint: `UnusedResources` = 0 |
| **Э2** | в `values-ru` добавлены 3 реально отсутствовавших пользовательских перевода: `not_available`, `wallpaper_set_ok`, `wallpaper_set_failed` | diff — только добавления |
| **Э3** | `ObsoleteSdkInt` **108 → 0** в нашем коде (Paho — через `lint.xml`): `Utils` 28, `MainActivity` 15, `ProUtils` 11, `LockActivity` 8, `DetailedInfoWorker` 5 (+удалён пустой `updateMobileInfoLegacy`), `SecurityPolicyManager` 5, `StorageHelper` 4, `RemoteControlService` 3 (+удалён `legacyScreenSizeBelow17`), `DeviceInfoProvider` 3, `InstallUtils` 3, `values/styles.xml` 4 (`tools:targetApi`), + мелкие файлы | lint: `ObsoleteSdkInt` = 0 |
| **Э4** | удалены `app/src/test/.../ExampleUnitTest.java`, `assets/OpenSans-Semibold.ttf` (221 КБ), зависимости `material`, `jakarta.xml.bind-api`, `jaxb-runtime` (0 использований), **17 мёртвых констант `Const`** | APK **4.27 → 2.90 MiB** (−1.4 MiB) |
| **Э5** | `:app:updateLintBaselineMasterRelease`: baseline **200 770 → 138 628 байт, 406 → 270 записей** (остались реальные долги: `RtlHardcoded` 35, `ApplySharedPref` 30, `ButtonStyle` 28, `TypographyEllipsis` 24, `SpUsage` 20, `InlinedApi` 12, `MissingTranslation` 7, …) | lint **0 errors / 0 warnings**; unit **176/0/0**; `assembleMasterRelease` ✅ |

**Итог по lint:** видимых предупреждений было **144 → 0**; фильтруется baseline 270 записей (было 406).

### Инциденты (найдены гейтами и исправлены — важно для будущих чисток)
1. **`Utils.java`**: правка добавила дублированный 8-строчный «хвост» после закрывающей скобки класса → javac «class, interface, or enum expected». Удалён скриптом с валидацией (`temp/fix_utils_tail.ps1`), баланс скобок 292/292.
2. **Импорты**: дважды заменял строку импорта вместо удаления → дубли/лишние импорты; вычищено `temp/import_hygiene.ps1` (дубли + неиспользуемые `Build`/`Bundle`/`Intent`/`RequiresApi`/`TargetApi`).
3. **`ViewBindingUtils.java` — НЕ мусор (ложное срабатывание статического анализа).** Файл был удалён как «0 ссылок», но сборка упала: это **DataBinding `@BindingAdapter`** (`boolToVisible`, `boolToDisable`), который используется из layout'ов **по имени атрибута** (`bind:boolToVisible`) — такое по имени класса не ищется. Файл восстановлен (`git checkout`), в план-чеклист добавлено правило: перед удалением класса проверять `bind:*`-атрибуты в `res/layout`.
4. **`MissingTranslation` «изменил хеш»**: добавление перевода в `values-ru` поменяло текст сообщения → 3 записи baseline перестали совпадать и всплыли как **ошибки** lint (сборка падала). Лечится перегенерацией baseline (Э5) — то есть **порядок «сначала код, потом baseline» обязателен**.

**Осталось владельцу:** прогон на `RF8N90KMN9J` (обязателен после Э1/Э3/Э4: provisioning/QR, киоск, экран блокировки, снимок экрана, обои, отсутствие крашей) — парка нет, прогон и есть проверка. Особое внимание: удаление `material` (APK −1.4 MiB) должно быть подтверждено устройством.

---

## 0.0.110. Инвентарь приложений устройства (V41) — 2026-12-03

---

## 0.0.110. Инвентарь приложений устройства (V41) — 2026-12-03

**Задача владельца:** «просканировать телефон на наличие системных приложений и включить их в конфигурацию;
администратор выбирает, какие импортировать». Выбран **вариант 1**: новая команда `SCAN_APPS` + снимок в
отдельной таблице + кнопка «Просканировать» (контракт `DeviceInfo` не меняется).

### 1. Что уже было (проверено по коду)

| Факт | Где |
|---|---|
| Клиент репортил **только приложения из конфигурации** (не весь список) | `DeviceInfoProvider.getDeviceInfo(ctx, perms, apps)` |
| `QUERY_ALL_PACKAGES` **уже объявлен** → видимость пакетов не ограничивает скан | `AndroidManifest.xml:89` |
| hmdm-контракт уже имел флаг `system` | `dto/hmdm/Application.java:15` |
| **Никто в backend не потреблял** `DeviceInfo.applications` (только `devices.info` как JSON) | grep `getApplications()` |
| Клиент **пропускает приложения без URL** → импорт системных (apkUrl=null) безопасен | `ConfigUpdater.java:799` |
| Готовый шаблон «список с устройства» | `LIST_FILES` → `device_file_listings` + `DeviceFileService` + `DeviceFileApiController` |

### 2. Что сделано

| Слой | Изменение |
|---|---|
| Backend | миграция **V41** (`device_apps`, JSONB `entries`, индекс, ретеншен-настройка), `model/DeviceAppInventory`, `repository/DeviceAppInventoryRepository`, `dto/app/**` (`AppEntryDto`, `AppInventoryRequest` MAX=2000, `DeviceAppInventoryDto`, `ImportAppsRequest` MAX=500, `ImportAppsResult`), `service/DeviceAppService` (403/400, санитизация, SSE `device.updated`), `controller/hmdm/DeviceAppApiController` (`PUT /rest/plugins/deviceapps/list/{number}`), `controller/DeviceAppController` (`GET/scan/import`) |
| Backend (проводка) | `Command.CommandType.SCAN_APPS`, `DeviceService.toPushMessage` → `scanApps`, `ApplicationService.importApps` (find-or-create каталога + привязка), `ArtifactRetentionJob` (чистка `device_apps`) |
| Клиент | `json/AppInventoryRequest` (+`AppEntry`), `util/InstalledAppsScanner` (скан + лимит/`truncated`, JVM-тесты), `PushMessage.TYPE_SCAN_APPS`, `PushNotificationProcessor.scanApps` (primary → secondary), `ServerService.sendAppInventory` |
| Панель | типы `DeviceAppEntry`/`DeviceAppInventory`/`ImportAppsRequest`/`ImportAppsResult`, `api/deviceApps.ts`, `components/apps/InstalledAppsPanel.tsx`, подключение в `pages/DeviceDetail.tsx`, SSE-инвалидация `['device-apps']` |
| Правила | `.clinerules/03-api-contracts.md` (R22, AP1–AP3, §4.8c, `CommandType`, push-таблица), `.clinerules/01-android-client.md` §2.18 |

### 3. Семантика импорта

- Для каждого пакета: запись каталога находится или создаётся (`systemApp=true`, `apkUrl=null`), затем привязка
  `ConfigurationApplication` (`remove=false`, `showIcon=true`). Идемпотентно (`skipped`).
- **Импорт ничего не ставит/не удаляет на устройстве** — только разрешает/показывает приложение в конфигурации
  (снимает запрет `blockUnlistedApps`).
- `pkg` валидируется шаблоном; строки санитизируются; лимиты: снимок 2000 записей, импорт 500 за раз.

### 4. Проверки

| Проверка | Результат |
|---|---|
| Backend `gradlew test` (524 теста, вкл. Contract Guard) | ✅ BUILD SUCCESSFUL; снимок `api-surface.txt` перегенерирован |
| Дифф `api-surface.txt` | добавления (R22 + AP1–AP3); **также выявлен ранее незакрытый дрейф**: `POST /api/files/upload-apk-info`, `DELETE /api/files/delete` были `[public]` в снимке, а в коде — `device:write`; добавлены license-маршруты |
| Android `:app:testMasterReleaseUnitTest` | ✅ `InstalledAppsScannerTest` **4/4**, `AppLaunchPolicyTest` 9/9 |
| Android `:app:assembleMasterRelease` + `:app:lintMasterRelease` | ✅ APK **4.49 МБ**, lint — 0 ошибок |
| Frontend `tsc` / `eslint` / `vite build` | ✅ 0 / ✅ 0 / ✅ |

**Осталось (владелец):** прогон на `RF8N90KMN9J`: карточка устройства → «Просканировать» → `logcat` `App inventory sent: N entries`
→ в панели список приложений (фильтр «только системные») → импорт 2–3 системных приложений в конфигурацию →
`configUpdated` → появление иконок/разрешений; повторный импорт тех же приложений → `skipped`.

---

## 0.0.109. Запрет запуска приложений вне списка конфигурации (`blockUnlistedApps`, V40) — 2026-12-02

**Задача владельца:** «продумать план реализации запрета запуска приложений не из списка конфигурации» → выбрана **вариант A** (новое поле + починка accessibility-монитора).

### 1. Что уже было (найдено при анализе)

| Место | Факт |
|---|---|
| `CheckForegroundAppAccessibilityService` | код блокировки был, но **«мёртвый»**: `stopBlockingMode` default `true` и **никем не сбрасывался** |
| `accessibility_service_config.xml` | `android:packageNames="…launcher,…systemui"` — фильтр **не доставлял** события смены приложения → блокировка не сработала бы даже при включённом гейте |
| `CheckForegroundApplicationService` | usage-stats-путь — **stub** |
| kiosk (`ProUtils.startCosuKioskMode`) | `setLockTaskPackages` уже ограничивает список, но **только в киоске** |
| `permissive`/`allowedClasses` | поля в контрактах есть, UI нет; `allowedClasses` не использовался |

### 2. Что сделано

| Слой | Изменение |
|---|---|
| Backend | миграция **V40** (`configurations.block_unlisted_apps BOOLEAN NOT NULL DEFAULT false`), `Configuration`/`ConfigurationRequest`/`ConfigurationResponse`/`ConfigurationService`/`ServerConfigMapper`/`dto/hmdm/ServerConfig`; тест-страж `ConfigurationBlockUnlistedAppsSchemaTest` |
| Клиент (политика) | **новый** `util/AppLaunchPolicy` (чистые функции, **9 JVM-тестов**) + `json/ServerConfig.blockUnlistedApps` |
| Клиент (сервис) | `CheckForegroundAppAccessibilityService` переведён на политику; убран гейт `stopBlockingMode`; `settingsEnabled`/scope; регистрация приёмника `ACTION_PERMISSIVE_MODE` (админ-выход), кэш `own/home/ime` |
| Клиент (xml) | `accessibility_service_config.xml`: **удалён `android:packageNames`** (комментарий с обоснованием) |
| Клиент (hook) | `ConfigUpdater.applyAppBlockingPolicy()` — ensure accessibility enabled + «перевооружение» permissive при синхронизации |
| Панель | тип `Configuration.blockUnlistedApps`; тумблер «Запретить запуск приложений вне списка» в категории «Безопасность и доступ» (`FormCard id="sec-hardening"`), через существующий `Toggle` |
| Правила | `.clinerules/03-api-contracts.md` (§3.1/§4.3), `.clinerules/01-android-client.md` §2.17 |

### 3. Политика (семантика)

- Блокировать ⇔ `blockUnlistedApps == true` (или device `lock` — тогда блокируется всё, показывается экран блокировки).
- **Always-allow:** свой пакет, SystemUI, GSF, `com.android.packageinstaller`(+google), `com.android.permissioncontroller`, `android`, текущая клавиатура (IME), текущий HOME. «Настройки» — только при админском доступе.
- Пустой список приложений ⇒ **не блокировать** (иначе «кирпич»).
- **Реактивно** (ОС не даёт allowlist вне lock task) — зафиксировано как известное ограничение; жёсткий режим = киоск.

### 4. Проверки

| Проверка | Результат |
|---|---|
| Backend `gradlew test` (schema + restriction) | ✅ `BUILD SUCCESSFUL` |
| Android `:app:testMasterReleaseUnitTest` | ✅ `BUILD SUCCESSFUL`; `AppLaunchPolicyTest` **9/9** (0 failures) |
| Frontend `tsc` (app+node) | ✅ 0 ошибок |
| Frontend `eslint` / `vite build` | ✅ 0 / ✅ (см. вывод) |
| `api-surface.txt` | не меняется (поле DTO) |

**Осталось (владелец):** прогон на `RF8N90KMN9J`: включить тумблер → push `configUpdated` → открыть постороннее приложение (Калькулятор/Настройки) → возврат на лаунчер + «Доступ запрещён»; приложение из списка работает; `dumpsys accessibility` (capabilities снимка/жестов сохранены); обратное выключение.

---

## 0.0.108. Тёмная тема панели (полный охват) + ограничение «режим самолёта» (2026-12-02)

**Задача владельца:** (1) «есть ли ограничение режима самолёта, если нет — добавить»;
(2) «реализовать светлую/тёмную тему» (после уточнения — **полный охват**: инфраструктура + все страницы/компоненты +
переключатель в шапке).

### 1. Ограничение режима «самолёт»

| Проверка | Факт |
|---|---|
| Backend `RestrictionCatalog` | значения нет |
| Frontend `RestrictionSelector` | значения нет |
| Android `app/src` (поиск `AIRPLANE_MODE`) | **0 вхождений** — отдельного кода не требуется |
| `android.jar` (`javap`) | `DISALLOW_AIRPLANE_MODE = "no_airplane_mode"`, публичный с **API 28** |

**Сделано:** `no_airplane_mode` добавлен в `RestrictionCatalog` (группа `NETWORK`, API 28) и в `RestrictionSelector`;
тест `RestrictionCatalogTest.airplaneModePresent`; `.clinerules/03-api-contracts.md` §4.3 (~26 → ~27). Клиент применяет
значение из CSV обобщённо (`Utils.lockUserRestrictions`) — правок Android нет. Прогон на `RF8N90KMN9J` — на владельце.

### 2. Светлая/тёмная тема (полный охват)

**Ключевое решение (сильно сокращает диффы):** в Tailwind v4 утилиты ссылаются на переменные темы
(`.text-gray-800{color:var(--color-gray-800)}`), а переменные лежат в `@layer theme`. Переопределив `--color-gray-*`
в `:root.dark` **вне слоёв**, весь UI на серой шкале перекрашивается сам — без правки 55+ компонентов.
`--color-white` не трогается (на нём `text-white` на акцентах); роль «поверхности» — отдельный токен `--color-surface`.

| Слой | Файл / приём |
|---|---|
| HTML | `index.html`: `<meta name="color-scheme">` + инлайн FOUC-скрипт (класс `.dark`/`.light` + meta до отрисовки) |
| CSS | `index.css`: `@custom-variant dark (&:where(.dark,.dark *))`; `:root.dark{ --color-gray-50..950, --color-surface, --scrollbar-* }`; `body`/`.card`/`dialog.is-card` — на токены |
| Контекст | `theme/theme.ts` (`useTheme`, типы) + `theme/ThemeProvider.tsx` (модель `system/light/dark`, `matchMedia`, `storage`, без setState в эффекте) |
| UI | `components/ThemeToggle.tsx` (System/Light/Dark) → в шапку `MainLayout`; `App.tsx` `Toaster` — на токены |
| Массовая миграция | `bg-white` → `bg-surface` (158); акцентные тинты/текст/границы + `dark:`-варианты (скрипт, идемпотентно) |
| Исключения (точечно) | QR-код (`bg-white` — обязателен для сканирования), прогресс-бары `Dashboard` (`bg-white/20`+`bg-white`), декор `Login`; «намеренно тёмные» поверхности (`RemoteScreenView`→`dark:bg-black`, `DeleteGroupDialog`→`dark:bg-slate-700`, `DeviceLogs` code→`dark:bg-slate-950`) |

**Проверки:** `npm run typecheck:all` — 0; `npm run lint` — 0; `vite build` — ✅ (`built in 41.79s`, warning о размере
чанка — предсуществующий); в собранном CSS присутствуют `.bg-surface{…var(--color-surface)}`, `:root.dark{…}`,
`dark:`-правила и `slate`/`black`-утилиты; `legacy-scan` — **2** находки (те же осознанные: `login-logo`-filter, `track.ts`);
backend restriction-тесты — ✅.

**Осталось (владелец):** визуальный прогон на стенде — переключение System/Light/Dark, отсутствие FOUC при
перезагрузке, контраст, синхронизация вкладок; прогон `no_airplane_mode` на `RF8N90KMN9J`.

---

## 0.0.107. «Редактирование конфигурации»: 7 категорий и 21 карточка (2026-12-01)

**Задача владельца:** «подготовить план улучшения вида "Редактирование конфигурации",
распределить значения по категориям (например, всё про безопасность — в "Безопасность и доступ"),
представить таблицей карточки со значениями». Решения по плану: **7 категорий**; «Безопасность и
доступ» — **отдельная** категория; APN → «Сеть и связь»; мелкие починки — в этой же задаче;
`<details>` — на усмотрение исполнителя (см. «Решения» ниже).

### Было → стало

| | Было | Стало |
|---|---|---|
| Верхний уровень | 6 вкладок по **индексу** (`activeTab: number`); переход из валидации — `setActiveTab(3)` | **7 категорий по ключу** (`ConfigTabId`), `setActiveTab('kiosk')` — перестановка разделов больше не ломает переход |
| Безопасность | 5 разных карточек в 2 вкладках | **одна категория «Безопасность и доступ»** (8 карточек) + якорные чипы (`sec-*`, нативные fragment-ссылки) |
| Файл страницы | 2180 строк, UI-примитивы внутри страницы | 2617 строк, примитивы вынесены |

### Категории и карточки (21)

| Категория | Карточки |
|---|---|
| Общее | Профиль |
| **Безопасность и доступ** | Защита устройства и доступ · Пароль и блокировка экрана · Ограничения устройства (Android) · VPN (always-on) · Доверенные CA-сертификаты · Доступ к Wi-Fi · Соответствие политике · Смена сервера и развёртывание |
| Сеть и связь | Модули связи · Мобильная сеть (APN) |
| Киоск и оформление | Режим киоска · Оформление |
| Экран и обновления | Экран и звук · Обновления и время |
| Приложения и файлы | Приложения конфигурации · Разрешения и Push · Настройки приложений · Файлы на устройстве |
| Данные и журналы | Детальная информация · Настройка логирования |

**Ключевые «переезды»:** 5 security-карточек → «Безопасность и доступ»; `wifiSsid`/`wifiPassword`/
`wifiSecurity` (+`showWifi`) → «Доступ к Wi-Fi»; `newServerUrl`/QR/моб. настройка → «Смена сервера»;
APN → «Сеть и связь»; «Настройки приложений» и «Файлы» → «Приложения и файлы».

### Гарантия полноты и связь с контрактом

- **Контракт не менялся**: `handleSubmit`/`payload` не трогали — сохранение отправляет то же тело.
- **Сверка полноты (главный риск):** множества `handleChange('<поле>')` до/после — **расхождений нет**
  (в новом файле 80 уникальных полей, из них 79 совпадают с версией из git + `apnOverrideEnabled`,
  который был в рабочей копии); число вызовов **88 = как до рефакторинга**.

### Файлы

| Файл | Что |
|---|---|
| `components/configuration/fields.tsx` (**новый**) | `FormCard` (section + `<h3>` + `id` для якорей), `Toggle` (+`aria-expanded/aria-controls`, видимый `:focus-visible`), `InputField`/`SelectField` (+`hint` через `aria-describedby`, `identifier`/`secret`) |
| `components/configuration/CertificateSelector.tsx` (**новый**) | вынесен из страницы, `<fieldset>/<legend>` |
| `pages/ConfigurationForm.tsx` | 7 категорий, вкладки по ключу, `<form onSubmit>`, предупреждения, `<dialog>` |
| `index.css` | `html { scroll-behavior: smooth }` под `prefers-reduced-motion: no-preference` (якоря) |

### Попутные починки (решения по §6 плана)

1. **«Заголовок рабочего стола»**: вариант «Шаблон» со значением `CUSTOM` **не работал** (клиент
   понимает только `none|deviceId|description|custom1..3|imei|serialNumber|externalIp` —
   `ServerConfig.TITLE_*`, `MainActivity:2957–3001`). Заменён на реальные ключи;
   для legacy-значений вне каталога селект добавляет пункт «(вне списка)», чтобы сохранение не
   подменило значение молча.
2. **`newServerUrl`**: добавлено предупреждение (`.clinerules/04` §3.1 — смена сервера = риск потери
   управления), показывается при заполненном поле.
3. **MTU (IPv4/IPv6)**: подсказка «применяется на Android 13+ (API 33)» — клиент игнорирует на более
   старых.
4. **`disableLocation` и `desktopHeader` — осознанно НЕ выведены** (проверено по коду):
   `disableLocation` доезжает до клиента, но в лаунчере `getDisableLocation()` **никем не вызывается**
   (только DTO) → тумблер был бы мёртвым; `desktopHeader` в backend-DTO **отсутствует** (только в TS
   `Configuration`) → панель не может его отправить. Вывод UI создал бы ложное впечатление работающей
   настройки.

### Решения и границы

- **`<details>` не применён**: скрывать настройки безопасности/сети за disclosure для MDM-консоли
  рискованно (можно не заметить неверную политику), а длину решили категории + якоря.
- **`<form>` добавлен** (гайд `forms` §1/§7): сохранение — `type="submit"`, прочие кнопки —
  `type="button"`; поиск в «Приложениях» гасит нативный submit через `onEnterSubmit` (IME-safe).
- **Нативный `required` у «Название» снят**: поле живёт в другой вкладке, а браузер не может
  сфокусировать скрытый контрол → отправка молча не срабатывала бы. Валидация имени панелью, как и
  раньше, не выполняется.
- **ARIA-tabs (`role="tablist"`) не вводились**: корректный паттерн требует клавиатурного контракта
  (стрелки) — это отдельная задача, «полупаттерн» был бы хуже текущих кнопок.
- **Техдолг №28:** модалка правила логирования переведена на `<dialog>` + `useModalDialog`
  (`modal-dialog is-card`), самописный оверлей удалён.

### Проверки

| Проверка | Результат |
|---|---|
| `npm run typecheck:all` | ✅ 0 ошибок |
| `npm run lint` (eslint) | ✅ 0 замечаний |
| `npm run build` (vite) | ✅ `built in 51.09s` (warning о размере чанка — предсуществующий) |
| Полнота полей | ✅ `MISSING = none`; вызовов `handleChange` **88** (как до рефакторинга) |
| Структура | ✅ 21 карточка `<FormCard>`, 7 категорий |

**Прод не выкатывался** — изменение чисто UI; при выкатке панели проверять: сохранение конфигурации
до/после (тело `PUT /api/configurations/{id}` не изменилось), доступность всех 7 категорий,
`Esc` в модалке правила.

---

## 0.0.106. Гигиена сборки: `frontend/.dockerignore` + точечное подавление lint `ScheduleExactAlarm` (2026-12-01)

**Задача владельца:** (1) добавить `.dockerignore` фронтенду (его не было — был только у backend);
(2) закрыть оставшуюся lint-ошибку в vendored Paho — через `@SuppressLint("ScheduleExactAlarm")`
на ветке API 19–30 **либо** записью в baseline.

### 1. `frontend/.dockerignore` (новый файл)

| Факт | Значение |
|---|---|
| Было | `.dockerignore` только у `backend/`; у `frontend/` — **нет** |
| Следствие | в build-контекст попадали `node_modules/` (~246 МБ), `dist/`, логи → медленная сборка на проде |
| Дополнительный риск | `COPY . .` в `Dockerfile` идёт **после** `npm ci`: зависимости хоста (Windows/glibc) могли перезаписать установленные в образе (alpine/**musl**) |
| Исключено | `node_modules/`, `dist/`, `build/`, `.vite/`, `*.tsbuildinfo`, логи + `build.pid`/`build2.txt`, `.git/`, IDE/OS, `*.md`, черновики |
| **Не** исключено (нужно `Dockerfile`) | `package*.json`, `tailwind.config.js`, `src/`, `index.html`, `vite.config.ts`, `tsconfig*.json`, `nginx.conf`, `nginx.prod.conf`, `qmdm_routes.conf`, `docker-entrypoint.sh` |

### 2. Lint `ScheduleExactAlarm` — выбран `@SuppressLint`, а не baseline

| Вариант | Решение |
|---|---|
| Запись в `app/lint-baseline.xml` | **Отклонено.** Baseline в проекте — «долг, который нельзя чинить вслепую» (`app/build.gradle`, блок `lint`), а здесь причина известна: срабатывание **ложное**. Перегенерация файла целиком «растворила» бы в дифе ещё и **112 висячих записей** (`InlinedApi`, `RtlHardcoded`, …) |
| **`@SuppressLint("ScheduleExactAlarm")`** | **Выбрано — и точечно.** В Java аннотация не ставится на `if`-ветку, поэтому ветка API 19–30 вынесена в отдельный `private void setExactLegacyAlarm(...)` с аннотацией на нём; остальные вызовы `AlarmManager` в классе остаются под проверкой |

**Почему это не «заглушка, лишь бы сборка прошла»:**
- ошибка была **одна** — `AlarmPingSender.java:153`; вызов в ветке `>= 23` линтер **не** помечает, так
  как там уже есть `catch (SecurityException)` (линтер сам называет это допустимым: «call
  `canScheduleExactAlarms` **or handle SecurityExceptions**»);
- ветка `>= 19` исполняется **только до API 30**, а разрешение `SCHEDULE_EXACT_ALARM` появилось в
  Android 12 / `targetSdk 31` — на API 19–30 его не существует, значит `SecurityException` там
  невозможен и `catch` был бы мёртвым кодом;
- `SCHEDULE_EXACT_ALARM` уже объявлено в манифесте, а runtime-деградация на неточный будильник
  реализована в ветке `>= 23` — **поведение не меняется**.

### 3. Проверки

| Проверка | Результат |
|---|---|
| `:app:lintMasterRelease` | ✅ **0 errors** (было **1**); предсуществующие warnings не затронуты |
| Структурная проверка файла | `setExact(` — 1 (в новом методе), `setExactLegacyAlarm` — 2 (вызов + объявление), CRLF сохранён, BOM отсутствует |
| Лицензии (`.clinerules/01` §1.6) | шапка EPL-1.0/EDL-1.0 (IBM) **сохранена**, строка `Modified by Qurity MDM … (see NOTICE)` **уже была** — чужая лицензия не перекрыта |
| Документация форка | `FORK-NOTES.md` обновлён: §2 (строка о причине) и §3.1 (список изменений `AlarmPingSender.java`) |
| Контекст сборки | состав `frontend/.dockerignore` сверен с `COPY`-инструкциями `Dockerfile` (см. п. 1) |

**Файлы:** `frontend/.dockerignore` (**новый**),
`qurity-mdm-android/app/src/main/java/org/eclipse/paho/android/service/AlarmPingSender.java`,
`…/service/FORK-NOTES.md`.

---

## 0.0.105. Ограничения устройства (Android User Restrictions): каталог + diff-применение (2026-12-01)

**Задача владельца:** «подготовить план отсутствующих рестрикшен для андроид и внесение в
конфигурацию». Решение — **вариант A**: CSV-поле `restrictions` остаётся контрактом,
добавляются каталог и валидация (**без миграции Flyway**); набор — курированный
«киоск/безопасность» + сохранён режим «Дополнительно».

### Что было (пробел)
- Панель отдавала «сырую» строку (`<textarea> «Ограничения»`): опечатка или несуществующее имя
  молча игнорировались, а на устройстве ограничение не включалось.
- Клиент снимал **весь** набор при каждом обновлении конфигурации и вешал заново после установки
  приложений — минуты, когда защита отключена.

### Что сделано
| Слой | Файл | Суть |
|---|---|---|
| Backend | `service/restriction/RestrictionCatalog` (**новый**) + `ConfigurationService.sanitizeRestrictions` | каталог ~26 значений (группы, `minApi`, `dangerous`, `managedBySetting`); канонизация, дедупликация, отсев **невалидного формата**, forward-compat для корректных значений вне каталога |
| Frontend | `components/configuration/RestrictionSelector.tsx` (**новый**) + `ConfigurationForm.tsx` | группированный выбор (`<fieldset>/<legend>`), предупреждения об опасных значениях, режим «Дополнительно» |
| Android | `util/RestrictionPolicy` (**новый**) + `ConfigUpdater` | diff «применено → требуется» (идемпотентно); снимаются только `no_install_apps`/`no_uninstall_apps` на время установки |

### Проверки
| Проверка | Результат |
|---|---|
| Backend `gradlew test` (`service.restriction.*`, `ConfigurationServiceRestrictionTest`) | **BUILD SUCCESSFUL** |
| Frontend `typecheck:all` + `lint` | 0 ошибок |
| Android `testMasterReleaseUnitTest` | **BUILD SUCCESSFUL** (`RestrictionPolicyTest` — 8) |
| Android `assembleMasterRelease` (R8) | **BUILD SUCCESSFUL** |
| Android `lintMasterRelease` | ✅ **0 errors** — оставшаяся lint-ошибка vendored Paho `AlarmPingSender.java:153` (`ScheduleExactAlarm`, из MQTT-работы §0.0.104) **закрыта** точечным `@SuppressLint` (см. §0.0.106); предсуществующие warnings не затронуты |
| Прогон на `RF8N90KMN9J` (release 5.25) | ✅ установлен поверх владельца: **Device Owner сохранён** (DeviceOwner, Affiliated); **0 FATAL**; логи/локации/MQTT идут (`Logs are uploaded`, `LocationSender: 1 items sent`); effective restrictions без потерь (`no_config_brightness`, `no_add_managed_profile`, `no_safe_boot`); **0** `MSG_UPDATE_USER_RESTRICTIONS` в простое и после рестарта — нет churn «снять всё → навесить заново» |
| Выкатка на прод `hmdm.qrity.kz` (2026-12-01) | ✅ **backend + frontend**. Изменённые файлы: `service/restriction/RestrictionCatalog` (**новый**), `ConfigurationService`, `components/configuration/RestrictionSelector.tsx` (**новый**), `ConfigurationForm.tsx` (+2 теста). Проверено `git diff` по скачанным прод-версиям: расхождение прод↔локально — **только мой диф**. Бэкап `/home/hmdm/restrdeploy_backup_20261201_123835`, safety-тег `qmdm-backend:pre_restr_20261201_123835`. Сборка на проде — **`docker buildx bake --allow=network.host`** (а НЕ `compose up --build`: Compose Bake требует entitlement). Верификация: `MD5_ALL_OK (6)`, backend **healthy**, `RestrictionCatalog` в jar, Flyway **39** (миграций нет), panel 443/8443 = **200**, `anon_api=401`, бандл панели содержит селектор |
| **Сквозной прогон `RF8N90KMN9J` (=`test3`), прод (2026-12-01)** | ✅ **Добавление:** конфигурация `test` → `no_config_wifi` → устройство: `Got Push Message, type configUpdated` → `Configuration updated` → `dumpsys user` содержит `no_config_wifi`; команда `SENT`, backend-лог `Get config request: deviceNumber=test3`. ✅ **Diff (снятие+добавление):** `test` → `no_config_bluetooth,no_network_reset` → устройство: `no_config_wifi` **снят**, `no_config_bluetooth`+`no_network_reset` **добавлены**, прежние (`no_config_brightness`,`no_add_managed_profile`,`no_safe_boot`) **не тронуты**. Доставка — естественный 15-мин опрос `PushNotificationWorker` (MQTT-брокер требует аутентификацию ⇒ publish невозможен; `force-stop` не убивает Device Owner; `jobscheduler run -f` push-воркер не исполняет) |
| Очистка/откат | Прод-конфигурация `test` возвращена в исходное (`restrictions = NULL`), устройству поставлена команда на снятие тестовых ограничений. Откат выкатки: `sudo docker tag qmdm-backend:pre_restr_20261201_123835 qmdm-backend:latest && sudo docker compose up -d --no-deps backend` (+ `frontend`) |

Правило — `.clinerules/03-api-contracts.md` §4.3.

---

## 0.0.104. MQTT: push-команды не доходят + флуд WARN «MQTT connection failure» (2026-11-30)

**Сообщения:** «проверь MQTT connection failure слишком много warn логов» → уточнение владельца:
«push команды не доходят. частые MQTT connection failure. конфигурация не обновляется. только вручную».

### Диагноз (подтверждён фактами: logcat устройства, лог брокера и tcpdump на проде)

Источники: живой **logcat** устройства (`RF8N90KMN9J`, доступен по `adb`), лог **mosquitto на проде**
и **`tcpdump` на проде** (`tcp port 31000`).

| # | Установленный факт | Доказательство |
|---|---|---|
| 1 | Push-канал был **мёртв**: подписки `SUBSCRIBE from test3` не было ~**21 час** | `grep 'Received SUBSCRIBE' mosquitto.log` |
| 2 | Брокер держал **250+ неотданных** QoS1-сообщений для `test3` | `Sending PUBLISH to test3 … m238..m256` (сессия `cleanSession=false`) |
| 3 | Приложение **никогда не доходило до подписки**, а `MQTT connection failure` печаталось на каждую попытку | logcat: `Connecting {tcp://hmdm.qrity.kz:31000}` → `Do Real connect!` → (30 с) → `MQTT connection failure` |
| 4 | **ДЕФЕКТ №1 (клиент)**: «залипание» — Paho бросал `MqttException (32110) = REASON_CODE_CONNECT_IN_PROGRESS` | logcat: `Exception occurred attempting to connect: Выполняется подключение (32110)` + стек `MqttService.connect(238)` / `MqttAndroidClient.doConnect(56)` |
| 5 | Причина №4: `MqttService` держит `MqttConnection` по **стабильному `clientHandle`** (deviceId+URI) и переиспользует его, а наш `connect()` вызывал лишь `unregisterResources()` (отвязка сервиса) **вместо** `disconnect()` (удаление из карты сервиса) → залипший `MqttAsyncClient` оставался навсегда | код `MqttService.connect/getConnection/disconnect`, `MqttConnection.connect` |
| 6 | **ДЕФЕКТ №2 (клиент)**: одновременные `connect()` из `ConfigUpdater.setupPushService()`, `PushNotificationWorker.mqttReconnect()` и воркера реконнекта → шторм (4–6 подключений за секунды) и `session taken over` | записи в БД 20:26:15…20:26:30 + broker log |
| 7 | **Флуд WARN**: сообщение безусловное, без причины и без ограничения частоты; цикл `onFailure → ReconnectAfterFailureWorker(+900 с) → connect() → onFailure` самоподдерживающийся ⇒ ~**96 WARN/сутки** на устройство | записи в БД 21:00–21:15 и т.д. |
| 8 | **ДЕФЕКТ №3 (сеть/инфраструктура)**: TCP-рукопожатие к порту **31000** на текущем канале ненадёжно — брокер завершал connect через десятки секунд–минуты, иногда до сервера не доходило **ни одного пакета** | `tcpdump tcp port 31000` на проде: **0 пакетов** за 75-с окно с попыткой; при этом `nc hmdm.qrity.kz 31000` с устройства → `rc=0`, а брокер логировал `New connection … as test3` через 16–300 с |
| 9 | Сторож подключения (30 с) рубил попытку **раньше** завершения handshake ⇒ CONNACK/subscribe не происходили | logcat: `connection timeout after 30 s` ровно через 30 с после `Do Real connect!` |
| 10 | Отдельный аспект: брокер видит `test3` в `ESTABLISHED`, а приложение считает себя «не подключённым» (`disconnect not connected`), хотя данные из backlog доходят | broker `netstat` + logcat; наблюдены `Got Push Message, type startRemoteControl/stopRemoteControl` **без** `connect success!` |
| 11 | Paho-трассировка в серверный журнал **не** попадала (`traceCallback == null`) — сообщения в логе брокера не от Paho | `MqttAndroidClient.traceAction` |

### Что исправлено (клиент, Android)

| # | Файл | Правка |
|---|---|---|
| 1 | `util/MqttFailureLogPolicy` (**новый**, чистый) | Дедупликация WARN: WARN нужен, если связь **была и оборвалась**, это **первый** сбой, либо прошло ≥ 1 ч с прошлого WARN; повторы — не WARN (только logcat) |
| 2 | `util/PushNotificationMqttWrapper` | `logMqttFailure(...)`: WARN/DEBUG + причина (`describeFailure`) + `(suppressed repeats: N)`; поля `mqttWasConnected`/`lastMqttFailureWarnAt`/`suppressedMqttFailures` |
| 3 | там же | **`releaseClient()`** — полный сброс: `MqttAndroidClient.disconnect()` (**удаляет `MqttConnection` из `MqttService`**) + `unregisterResources()`. Именно `disconnect()` снимает «залипание» `32110` |
| 4 | там же | **`synchronized connect()` + флаг `connectInProgress`** — параллельный/повторный `connect()` игнорируется (был шторм) |
| 5 | там же | Ветка `isConnectInProgress(e)` в `onFailure`: `32110` — локальное состояние, а не сбой сети ⇒ `releaseClient()` и **быстрый** повтор (+15 с), а не WARN и +900 с |
| 6 | там же | Сторож подключения **30 с → 180 с** (`MQTT_CONNECT_TIMEOUT_MS`): на мобильной сети handshake завершается позже 30 с |
| 7 | `worker/PushNotificationWorker` | **Страховка доставки**: при `pushOptions = mqtt*` дополнительно выполняется штатный short-polling (`GET /rest/notifications/device/{number}`) — команды и `configUpdated` доезжают даже при мёртвом MQTT (сервер отдаёт только `PENDING` и помечает `SENT` ⇒ дублей нет). `doMqttWork`/`doPollingWork` → `boolean` |

**Чего фикс НЕ делает (осознанно):** не меняет саму стратегию переподключения (цикл 15 мин — защита
«не потерять устройство»), не трогает vendored Paho, не меняет keep-правила R8, не патчит прод.

### Дополнение: «окно запрашиваем конфигурацию сервера» крутилось (найдено и исправлено)

**Симптом владельца:** «при нажатии на обновить конфигурацию в клиенте крутится окно
"запрашиваем конфигурацию сервера"; до правок по безопасности всё работало отлично».

**Диагноз (logcat).** Конфигурация **реально обновлялась** (`Configuration updated` ≈ за 80 мс), но
цепочка не доходила до `notifyThreads() → setActions() → onConfigUpdateComplete()`, поэтому экран не
перестраивался и окно крутилось. В логе после `setupPushService() called` **не было**
`checkFactoryReset() called`.

**Причина.** `ConfigUpdater.setupPushService()` передавал `checkFactoryReset()` в
`PushNotificationMqttWrapper.connect(...)` как **onSuccess/onFailure-колбэк**. Пока MQTT-подключение
не завершалось (ни `onSuccess`, ни `onFailure`), продолжение обновления конфигурации не запускалось —
**UI обновления конфигурации был жёстко связан с состоянием MQTT-канала**.

**Исправление.** `connect(...)` вызывается «выстрелил-и-забыл» (`null, null`), а `checkFactoryReset()`
вызывается **сразу** после него — цепочка больше не зависит от push-канала.

**Проверка (RF8N90KMN9J).** После установки лог: `setupPushService() called` → `MQTT connect:` →
**`checkFactoryReset() called`** → `updatePolicies(): proceed to updating files` →
`loadAndInstallFiles(): Proceed to application update` → **`Showing content from setActions()`** →
`Update flow completed` — всё за ≈1 с (раньше ждало колбэк MQTT).

**Важно:** увеличение сторожа MQTT (30→180 с) **удлиняло** этот «зависший» экран (он ждал `onFailure`
сторожа); после развязки длина сторожа на UI больше не влияет.

**Проверена и отброшена гипотеза про `network_security_config`.** `cleartextTrafficPermitted="false"`
применяется «best-effort» и **не** относится к raw-TCP (`java.net.Socket`), каким идёт Paho
(`tcp://…:31000`) — то есть открытый HTTP-бан в NSC MQTT не блокирует (официальная док-я Android:
флаг применяется стеками HTTP/WebView/DownloadManager и т. п.).

---

### ПРИЧИНА MQTT НАЙДЕНА (A/B-прогон) — отсутствовал `SCHEDULE_EXACT_ALARM`

**A/B-эксперимент (2026-12-01):** собран APK с `targetSdk 30` (остальное без изменений).

| Сборка | Поведение MQTT на `RF8N90KMN9J` |
|---|---|
| `targetSdk 30` | `Connecting` → **`subscribe({[test3]})`** → **`connect success!`** → очередь доставлена (`Got Push Message, type configUpdated` ×N) |
| `targetSdk 36` (до фикса) | `Connecting` → `Do Real connect!` → **тишина** (ни `onSuccess`, ни `onFailure`); сторож → «MQTT connection failure» |

⇒ Гипотеза владельца подтверждена: **MQTT сломали правки по безопасности/`targetSdk`**, а не сеть.

**Первопричина.** `AlarmPingSender.start()` (вызывается Paho **внутри потока подключения**
`ClientComms.connect()`) делает `AlarmManager.setExactAndAllowWhileIdle(...)`. При `targetSdk ≥ 31`
нужно разрешение **`SCHEDULE_EXACT_ALARM`**, которого в манифесте **не было** → `SecurityException`.
Исключение unchecked, а в Paho ловится только `catch (MqttException)` ⇒ поток подключения умирал
молча: токен не завершался, `onSuccess`/`onFailure` не приходили — MQTT «зависал» навсегда,
подписки не было.

**Исправление (обе части обязательны):**
1. `AndroidManifest.xml` — добавлено `<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM"/>`.
2. `org.eclipse.paho.android.service.AlarmPingSender` (наш форк, patch Qurity MDM) — вызов обёрнут в
   `try/catch (SecurityException)` с деградацией до `setAndAllowWhileIdle` (на Android 13+ разрешение
   может быть отозвано; падать нельзя — иначе снова «зависший» connect).

**Проверка (`targetSdk 36` + фикс):** `Alarm schedule using setExactAndAllowWhileIdle` **без исключения**
→ **`connect success!`** → **`subscribe({[test3]},[2],…)`**. Живой push-publish с прода не выполнить —
ssh к `192.168.2.100` в момент проверки недоступен.

**Побочно найдено и исправлено:** `connectInProgress` мог «залипнуть» до 180 с (старт в Direct Boot:
resolve DNS не возвращается) и **блокировать** подключение после разблокировки — теперь попытка старше
`MQTT_CONNECT_STALE_MS = 90 с` считается протухшей и сбрасывается; `describeFailure` логирует
**корневую причину** (напр. `UnknownHostException`).

### Что осталось

- ~~«Порт 31000 теряет SYN»~~ — **снято**: A/B показал, что дело не в сети (с `targetSdk 30` тот же
  канал поднимается и очередь доставляется). Наблюдение «0 пакетов к 31000» объясняется тем, что поток
  подключения Paho умирал на `SecurityException` до сокетного этапа.
- ~~«`test3` в `ESTABLISHED` без подписки»~~ — **объяснено тем же дефектом** (подписка не выполнялась,
  т.к. токен подключения не завершался).
- На владельца: опубликовать новую версию APK в панели (раскатка) и, при желании, повторить живой
  push-publish с прода.

### Проверки

| Проверка | Результат |
|---|---|
| Android unit-тесты | **156/156** (в т.ч. `MqttFailureLogPolicyTest` — 7) |
| `:app:assembleMasterRelease` (R8: minify + shrink + optimize) | **BUILD SUCCESSFUL** |
| APK / установка | `app-master-release.apk` ≈ 4.28 МБ; `adb install -r` на `RF8N90KMN9J` — **Success**, Device Owner сохранён |
| Прогон на устройстве | ✅ «залипание» `32110` убрано (в логе нет `32110`; повторы игнорируются: `MQTT connect already in progress, ignoring duplicate request`); ✅ **REST-фолбэк доставки работает**: backend логирует `GET /rest/notifications/device/test3` + `Push notifications (short polling) for device: test3` при старте приложения, устройство обработало полученное (`Got Push Message, type startRemoteControl/stopRemoteControl`) ⇒ команды/`configUpdated` доезжают **без MQTT**; ⚠️ полноценный `connect success → subscribe` по MQTT на **этой** сети не достигнут из-за п. 8 |
| Прод (только чтение) | `qmdm-mosquitto` healthy, `0.0.0.0:31000->1883`, ACL `topic readwrite #` (топик = deviceId разрешён); прод-конфиги **не патчились** |
| Артефакты диагностики | `C:\qmdm\temp\mqtt_live.txt`, `dev_live.txt`, `broker_live.txt`, `mqtt2.pcap`/`mqtt3.pcap` (прод, `/tmp`), SQL — `C:\qmdm\temp\mqtt_log.sql` |

Файлы: `util/MqttFailureLogPolicy.java` (**новый**), `util/MqttFailureLogPolicyTest.java`
(**новый**, 7), `util/PushNotificationMqttWrapper.java`, `worker/PushNotificationWorker.java`.

---

## 0.0.103. Compliance: «test3 соответствует» при разрешённом USB — ложный статус (2026-11-30)

**Сообщение владельца:** «проверь на проде. соответствие. для test3 пишет соответствует, хотя у него включен usb накопитель».

**Диагностика (прод, только чтение).** Политика конфигурации `test` требование **включает**:
`compliance_enabled=t`, **`compliance_forbid_usb_storage=t`**, `require_gps=t`, `forbid_bluetooth=t`. При этом:
- `device_detailed_info.usb_storage` (последний снимок) = `f` ⇒ статус `OK`;
- клиент заполняет это поле из **legacy-настройки** `Settings.Global.usb_mass_storage_enabled`
  (`DetailedInfoWorker.collectInfo`): на устройстве она `0` (проверено `adb shell settings get global
  usb_mass_storage_enabled`), причём менялась от factory reset (18:43 → `t`, 20:03 → `f`), т.е. к наличию
  накопителя отношения не имеет;
- «Блокировка USB диска» в конфигурации **выключена** (`usb_storage=f`), и на устройстве нет
  `DISALLOW_USB_FILE_TRANSFER` / `DISALLOW_MOUNT_PHYSICAL_MEDIA` (`dumpsys device_policy`).

**Вывод:** соответствие считалось по показателю, который не означает ни «подключён накопитель», ни «USB
заблокирован». Требование включено, USB на устройстве разрешён — а панель показывала «Соответствует».

**Решение владельца — вариант A:** считать по факту блокировки (`compliance_forbid_usb_storage=true`
требует `usb_storage=true`), правка только бэкенда (**без APK**).

**Сделано:**
- `ComplianceEvaluator.DeviceState`: поле `usbStorageMounted` → **`usbStorageBlocked`** («USB реально
  запрещён на устройстве»); условие `forbidUsbStorage=true && !TRUE.equals(usbStorageBlocked)` →
  `USB_STORAGE_ENABLED`;
- `ComplianceService.buildState`: значение берётся из **применённой политики**
  (`configurations.usb_storage == true` — «Блокировка USB диска»); legacy-флаг из detailed info больше
  не используется для оценки (остаётся телеметрией в карточке устройства);
- выключенная/неизвестная блокировка → требование считается невыполненным (нарушение);
- панель: подпись кода `USB_STORAGE_ENABLED` → «USB-накопители не заблокированы»;
- тесты `ComplianceEvaluatorTest` **20** (+2): «запрещён и НЕ заблокирован → нарушение», «запрещён и
  заблокирован → OK», «требование не задано → не проверяется».

**Влияние на прод (проверено запросом к БД):** compliance включён только у конфигурации `test`
(3 устройства — `test2`, `test3`, `test4`), у всех `usb_storage=f` ⇒ **после выкатки все три станут
`VIOLATION`** (`USB_STORAGE_ENABLED`). Чтобы стали соответствующими — включить в конфигурации
«Блокировка USB диска».

**Проверки:** backend **466/466** (было 465: +1 тест), фронтенд `typecheck:all` + `lint` — чисто.

### Выкатка на прод `hmdm.qrity.kz` (2026-11-30) — backend выкачен, панель осталась прежней

**Состав (9 файлов, скрипты — `temp/compliancedeploy/`):** compliance (`ComplianceEvaluator`, `ComplianceService`,
`CompliancePolicyDto`, тест) **плюс** ранее подготовленный AppSec-бэкенд (`FileUploadController`,
`ConfigurationService`, новый `util/SafeFileNamePolicy` + тест) и подпись кода в панели (`DevicesTable.tsx`).
Дифф: **CHANGED 7 + ONLY_LOCAL 2, ONLY_PROD 0**.

| Параметр | Значение |
|---|---|
| Бэкап | `/home/hmdm/compliancefix_backup_20261130_063955` |
| Safety-теги | `qmdm-backend:pre_compliancefix_20261130_063955`, `qmdm-backend:pre_compliancebe_20261130_090515` |
| Шаг 1 | исходники записаны, `MD5_ALL_OK (9 files)`, артефакты подтверждены (`usbStorageBlocked`=5/5, `SafeFileNamePolicy` на месте, старого имени нет) |
| **Инцидент** | общая сборка (backend+frontend) ушла в длительную перегрузку 2-ядерного прода: панель периодически отдавала таймаут, **sshd перестал выдавать баннер** (`kex_exchange_identification: write: Connection refused`) — похоже на штрафы OpenSSH за частые попытки поверх нехватки ресурсов. Фронтенд-образ так и не собрался; контейнеры при этом **не пересоздавались** — прод не сломан |
| Итог | **выкачен только backend** (`apply_backend_only.sh`): `bake ok` → образ `sha256:ac0607e3…`, контейнер `Recreated/Started`, **healthy ~50 с**, Flyway **38** (миграций нет), 0 ошибок старта, `panel=200`, `anon_api=401` |
| Не выкачено | подпись `USB-накопители не заблокированы` в панели — образ фронтенда не пересобирался (косметика; на статусы не влияет) |
| Откат | `sudo docker tag qmdm-backend:pre_compliancebe_20261130_090515 qmdm-backend:latest && sudo docker compose up -d --no-deps backend` |

**Уроки процедуры (для будущих выкаток):**

1. **`docker images --format '{{.CreatedSince}}'` показывает время СБОРКИ образа, а не применения тега.** По нему
   нельзя судить, выкачен ли код: у `latest` и у safety-тега будет одна и та же дата. Проверять надо
   **два факта**: собран ли образ заново и пересоздан ли контейнер — «перезапуск ≠ выкатка».
2. Сборка на проде **насыщает 2-ядерный сервер**: sshd не отдаёт баннер, панель отвечает таймаутами.
   Это перегрузка, а не инцидент, но **частые ssh-попытки усугубляют** (штрафы) → опрашивать редко
   (≳ 2 мин), не бить в цикле, а лучше — один фоновый помощник.
3. Большую сборку на проде делать **по частям** (сначала backend, потом frontend): дольше, но
   предсказуемо и не блокирует панель на десятки минут.
4. Логи сборки — только в свою папку; `sudo … > file` создаёт **root-овый** файл, который не читается
   из-под `hmdm` → смотреть через `sudo tail`.

**✅ Подтверждение фикса на проде (2026-11-30, 09:15):** часовой `ComplianceEvaluationJob`
(`cron = "0 15 * * * *"`) отработал уже по новому коду —
`Compliance re-evaluation: 3 devices evaluated, 1 statuses changed`, и в БД
**`test3`: `OK` → `VIOLATION` (`USB_STORAGE_ENABLED`)**; `test4` — `USB_STORAGE_ENABLED,CERT_MISSING`;
`test2` — `UNKNOWN` (у него конфигурация `Managed Launcher`, где compliance выключен).
То есть требование «запрещать USB-накопители» теперь честно даёт нарушение, пока в конфигурации
не включена «Блокировка USB диска» (`usb_storage = t`).

---

## 0.0.102. Харденинг по AppSec-аудиту (`scan/`): MobSF + Semgrep (2026-11-29)

**Источник:** `scan/AppSec Scorecard.pdf` (MobSF v4.6.9 по APK `app-master-release.apk`, QMDM Agent 5.25:
**39/100**, 3 High / 22 Medium / 1 Info / 2 Secure / 1 Hotspot) и `scan/semgrep-report.json`
(semgrep 1.186.0 по каталогу `backend/`, 412 путей: **1 ERROR**). Разбор — `adr-009-appsec-hardening.md`.

### Что было реальным и закрыто

| # | Находка | Первопричина (по коду) | Исправление | Файлы |
|---|---|---|---|---|
| 1 | semgrep `tainted-file-path` (`FileUploadController.java:110`, CWE-23) | Имя файла = `UUID + originalFilename.substring(lastIndexOf("."))` → в имя попадали `/` и `..` → запись за пределы `uploads`; путь для парсинга ещё и «восстанавливался» из строки URL | Чистый `util/SafeFileNamePolicy` (`safeExtension` — только `\.[A-Za-z0-9]{1,10}`; `safeFileName`; `resolveWithin` — `normalize`+`startsWith`); `record StoredFile(response, path)`; `@PreAuthorize('device:write')` на `upload-apk-info` и `delete` | `util/SafeFileNamePolicy.java` (**новый**), `controller/FileUploadController.java` |
| 2 | «Clear text traffic is Enabled» (High) | `android:usesCleartextTraffic="true"`, `network_security_config` отсутствовал | `usesCleartextTraffic="false"` + `networkSecurityConfig`; release-NSC `cleartextTrafficPermitted="false"` (+ `debug-overrides`), открытый HTTP оставлен **отдельным файлом варианта `debug`** | `app/src/main/res/xml/network_security_config.xml`, `app/src/debug/res/xml/network_security_config.xml`, `AndroidManifest.xml` |
| 3 | «Vulnerable to Janus» (Medium) | Схемы подписи не задавались → фактически только v1 | `enableV1Signing`/`enableV2Signing`/`enableV3Signing true` | `app/build.gradle` |
| 4 | «Broadcast Receiver is not Protected» (SIM/Shutdown) | `android:exported` не задан (неявный экспорт) | Явный `exported="true"` (иначе система не доставит событие) + проверка `intent.getAction()` в `onReceive` | `AndroidManifest.xml`, `receiver/SimChangedReceiver.java` |
| 5 | Неиспользуемая `INJECT_EVENTS` | Объявлена, в коде не применяется (жесты — `dispatchGesture`) | Удалена из манифеста | `AndroidManifest.xml` |

### Ложные срабатывания (доказательства)

- «Hardcoded secrets» `enter_admin_password`/`wrong_password` — **наши строки UI**
  (`values*/strings.xml:95`, 13 локалей); `library_zxingandroidembedded_author` — метаданные zxing;
  `258EAFA5-E914-47DA-95CA-C5AB0DC85B11` — GUID рукопожатия WebSocket (RFC 6455);
  `3071c871…`/`7d73d21f…`/`trNZd9Iv…` — в исходниках проекта **не найдены** (grep по `backend/`,
  `frontend/`, `app/src`, `lib/src`, `assets`, `res`) ⇒ внутренности библиотек после R8.
- «Insecure RNG» — у нас только `SecureRandom`; «raw SQL query» — наши запросы параметризованы
  (`execSQL(SQL, new Object[]{…})`, `rawQuery(SQL, new String[]{…})`); «MD5/SHA-1 weak hash» —
  обфусцированные библиотеки (Digest-Auth OkHttp, где MD5 предписан RFC 2617).

### Открытые решения владельца (ADR-009 §3)

`minSdk 16` (Android 4.1; конфликтует с `01 §2.1`), `targetSdk 30` → 34, **отдельный release-keystore**
(текущий `QMDM_KEYSTORE_PATH` — vendor-ключ с сертификатом на MD5; смена ключа меняет отпечаток
подписи и QR-`signatureChecksum`), MD5 → SHA-256 для контрольных сумм файлов.

### Проверки

| Проверка | Результат |
|---|---|
| Backend `test` | **465/465** (457 + `SafeFileNamePolicyTest` 8), 0 падений |
| `updateApiSnapshot` | `BUILD SUCCESSFUL`; дифф `api-surface.txt` — **2 маршрута**: `DELETE /api/files/delete` и `POST /api/files/upload-apk-info`: `[public]` → `[hasAuthority('device:write')]` |
| Android unit / lint / assemble | см. запись прогона ниже |
| Подпись | `apksigner verify -v` → ожидается v1+v2+v3 |
| Устройство | прогон на `RF8N90KMN9J` **обязателен** (release — только HTTPS) |

### Решения владельца 2026-11-29 (minSdk / keystore / SHA-256 / targetSdk)

| Решение | Что сделано |
|---|---|
| **minSdk 16 → 24** (Android 7.0) | `app/build.gradle`. Следствие: lint перешёл на runtime-модель разрешений → 8 новых `MissingPermission` закрыты точными `@SuppressLint` с обоснованием (Device Owner) в `DetailedInfoWorker` (×2), `ProUtils`, `Utils`. Правило `01 §2.1` обновлено |
| **Новый release-keystore** | `C:\keystore\qmdm-release.jks` (RSA-4096, `SHA256withRSA`, срок до 2054, alias `qmdm-release`); `app/build.gradle` — блок `signingConfigs.release`; параметры в `local.properties` (не в git). Прежний ключ был **публично известен** (AOSP/platform testkey) — реальная уязвимость, а не формальность |
| **MD5 → SHA-256** | Контрольные суммы файлов (backend `FileUploadController`, клиент `CryptoUtils`) и пароль киоск-конфигурации (`ConfigurationService`, `CryptoHelper`); **обратно совместимо** по длине (32 hex = MD5, 64 hex = SHA-256). Тесты: `CryptoUtilsTest`, `CryptoHelperTest` |
| **targetSdk 30 → 36** | ✅ **Сделано** (`compileSdk` 36). AGP/Gradle повышать не потребовалось — `compileSdk 36` принимается и AGP 8.1.2 (проверено `--dry-run`), **версия R8 не менялась**. Найдены и закрыты **два реальных краша**: `PendingIntent` без `FLAG_IMMUTABLE` (`InstallUtils` — установка APK; vendored Paho `AlarmPingSender` — MQTT-пинг) и отсутствие `foregroundServiceType` (иначе `startForeground` падает на Android 14+). Также: +4 явных `android:exported`, `POST_NOTIFICATIONS` |

**Важное следствие смены ключа:** APK с новой подписью **не устанавливается поверх** старого —
устройство требует переразвёртывания (снять Device Owner и установить заново). Ожидаемо,
зафиксировано в ADR-009 §6.1.

**Прогон на устройстве `RF8N90KMN9J` (2026-11-29, Android 12 / API 31):** сняли DO (root) → factory reset →
`adb install -g` нового APK → восстановили DO → `pm grant WRITE_SECURE_SETTINGS`. **Подтверждено:**
на устройстве сборка **`minSdk 24 / targetSdk 36`** и **новый ключ** (APK выгружен с устройства:
`CN=Qurity MDM`, `fc1f082e…`); DO сохраняется после ребута; **0 крашей** (`logcat -b crash` пуст);
`LocationService`/`MqttService` — foreground при `targetSdkVersion:36` с видимыми уведомлениями;
accessibility `capabilities=161` (скриншот + жесты); локации и логи уходят; `CA certificate already
installed, skipping` (fix G9 работает). **Главный фикс подтверждён:** `MqttAlarmPingSender` регистрирует
alarm-ресивер и планирует ping → `AlarmPingSender.start()` выполняется (до фикса здесь падало бы на
Android 12 без `FLAG_IMMUTABLE`). **Не проверено на устройстве:** тихая установка APK (все версии
совпадают — нужна публикация версии новее 5.25 в панели), команды из панели, MQTT-сессия
(DNS в Direct Boot + гонка двойного `connect`; порт 31000 открыт, REST-поллинг работает — не наши правки).
Разбор — `APPSEC-OWNER-ACTIONS.md` §3.

**Правило:** `.clinerules/04-security-mdm.md` **§3c**; реестр — `03-api-contracts.md` §4.5 (защита пути загрузки).

---

## 0.0.101. Трек геолокации: учёт разброса GPS + привязка к дорогам (self-hosted OSRM), 2026-11-28

**Задача владельца:** «улучшить отображение треков. учесть разброс, привязать к дорогам».

**Решения, подтверждённые владельцем:** движок привязки — **свой OSRM** (данные не покидают
периметр); экстракт — **городской** (расширяемо до страны без правок кода); профили — **car + foot**;
настройки привязки — **в UI** (`/api/settings/track-matching`); сбор точности GPS — **отдельным
этапом позже**. Полный разбор — `adr-008-track-map-matching.md`.

### Этап 1 — отображение и разброс (frontend, без миграций)

| Что | Файл |
|---|---|
| Чистая подготовка трека: `trackSegments`, `filterTrackOutliers`, `collapseStationary`, `simplifyConnectedRuns`, `prepareTrack`, `trackSummary`, `trackGapFeatures`, `snappedRunFeatures` | `utils/track.ts` |
| Слои карты: линия по скорости, разрывы штрихом, стрелки направления (своё изображение — в растровом стиле нет глифов), точки с кластеризацией, круги стоянок, подсказки по клику (DOM + `textContent`) | `components/map/LocationMap.tsx` |
| Панель: тумблеры обработки, метрики (средняя/максимальная скорость, стоянки, разрывы), легенда | `components/map/DeviceTrackPanel.tsx`, `components/map/TrackLegend.tsx` |

**Важный дефект, найденный smoke-прогоном:** после удаления «телепорта» соседние точки соединялись
**сплошной** линией — система «заявляла» путь там, где данных нет. Исправлено: метки удалённых точек
передаются в расчёт сегментов (`bridgedTs`), переход через выброшенную точку помечается `gap`.
Следствие проверено отдельно: сглаживание применяется **по непрерывным участкам** — иначе длинная
линия «вбирала» разрыв и обнуляла пройденное расстояние.

**Принятые пороги:** 200 км/ч (недостоверный переход), 10 мин / 3 км (разрыв), 40 м / 3 мин
(стоянка), 4 м (допуск сглаживания). Средняя скорость считается **только по участкам движения**
(< 1 км/ч не учитывается), иначе стоянка «размывает» показатель.

### Этап A — инфраструктура (self-hosted OSRM)

| Что | Файл |
|---|---|
| Сервисы `osrm-car` (`driving`), `osrm-foot` (`walking`), `osrm-prepare`; compose-профили `matching`/`matching-prepare`; **порты не публикуются**, только `qmdm-network`; том `./osrm/data` | `docker-compose.yml` |
| Подготовка датасета: `extract → partition → customize` (MLD), запрос `--algorithm mld`, `--profile` явно, `--max-matching-size 500` | `osrm/prepare/prepare.sh` |
| Инструкция (город → страна, проверка движка, ограничения foot-профиля) | `osrm/README.md` |
| Данные в git не попадают (каталог сохранён через `.gitkeep`) | `.gitignore`, `osrm/data/.gitkeep` |

### Этап B — backend (fail-soft, по умолчанию выключено)

| Что | Файл |
|---|---|
| Интерфейс + клиент OSRM: дедупликация `timestamps`, чанкование с перехлёстом, разбор `gaps=split`, средняя скорость из аннотаций, предел вершин участка | `service/matching/MapMatchingService.java`, `OsrmMapMatchingService.java`, `MatchedTrack.java`, `MatchedRun.java` |
| Эндпоинт **D16a** `GET /api/devices/{deviceId}/locations/track/snapped?from&to&profile` (всегда `200`: `SNAPPED` либо `RAW` + `reason`) | `controller/DeviceController.java` |
| Привязка по **полному** треку (не по прореженному — прореживание выбрасывает повороты), кэш LRU 128 / TTL 5 мин, общая валидация окна с D16 | `service/LocationService.java` |
| DTO ответа (`source`, `confidence`, `runs[coords, speedKmh, confidence]`, `reason`) | `dto/location/SnappedTrackDto.java` |
| Настройки **S9/S10** + ключи `app_settings`; адреса движков — **только env** (`QMDM_OSRM_CAR_URL`/`_FOOT_URL`), включатель/профиль/радиус — из панели | `service/TrackMatchingSettingsService.java`, `dto/settings/TrackMatchingSettingsDto.java`, `controller/SettingsController.java` |
| Метрика исхода | `config/MdmMetrics.java` (`qmdm.mapmatching.requests{result}`) |
| Конфигурация | `application.yml` (`qmdm.map-matching.*`), `docker-compose.yml` (адреса движков) |

### Этап D — панель

| Что | Файл |
|---|---|
| Хук привязки (запрашивается только при включённом тумблере, `staleTime` 5 мин) | `api/locations.ts` |
| Хуки настроек | `api/trackMatchingSettings.ts` |
| Тумблер «Привязать к дорогам» (**по умолчанию выключен**), выбор профиля Авто/Пешком, подпись результата (`SNAPPED` + уверенность либо `RAW` + причина) | `components/map/DeviceTrackPanel.tsx` |
| Форма настроек + раздел «Привязка трека к дорогам» | `components/settings/TrackMatchingSettingsForm.tsx`, `pages/Settings.tsx` |
| Типы `TrackProfile`, `TrackMatchingSettings`, `SnappedTrack`, `SnappedTrackRun` | `types/index.ts` |

### Проверки

| Проверка | Результат |
|---|---|
| Frontend `tsc` / `eslint` / `vite build` | ✅ 0 ошибок |
| Backend `compileJava` / `compileTestJava` | ✅ `BUILD SUCCESSFUL` |
| Smoke-прогон чистых функций (синтетика + вырожденные входы) | ✅ `INVARIANTS_OK`, `EDGE_OK` |
| `docker compose config -q` (со всеми профилями) | ✅ 0 (OSRM вне дефолтного профиля — обычный запуск не затронут) |
| `updateApiSnapshot` / `test` | ✅ **434/434** тестов, `bootJar` — `BUILD SUCCESSFUL` (`ApiSurfaceSnapshotTest` зелёный ⇒ форма API не разошлась) |

### Попутно найдено и исправлено (не относится к задаче)

**`docker-compose.yml` в рабочей копии был невалидным YAML:** три ключа блока `backend.environment`
(`QMDM_JWT_EXPIRATION`, `QMDM_JWT_REFRESH_EXPIRATION` и комментарий) выровнены на **4** пробела вместо
6 → `docker compose config` **падал** (`did not find expected key`), то есть на этой копии compose
вообще не читался (в `HEAD` дефекта не было). Исправлен отступ; проверено `docker compose config -q` → 0.
Без этого Этап A невозможно было проверить.

### Развёртывание OSRM и прогон на стенде (2026-11-28)

| Шаг | Результат |
|---|---|
| Датасет | `kazakhstan-latest.osm.pbf` (**216.9 МБ**) → MLD-графы **car 841 МБ** и **foot 1179 МБ**; входной `.pbf` после сборки удаляется |
| Движки | `qmdm-osrm-car` / `qmdm-osrm-foot` подняты; `match/v1/car` → `code=Ok` с аннотациями. **Дайджест образа зафиксирован для прода** (`osrm/README.md`, §«Проверено на стенде») |
| Путь backend → OSRM | **проверен сквозным вызовом D16a**: `PUT /api/settings/track-matching` → `engineConfigured=true`, D16a реально вернул привязку |
| D16a (`driving`, реальный трек `test3`, 181 точка) | `source=SNAPPED`, **`matched=168/181`**, 2 участка, средняя скорость участка ≈27 км/ч |
| D16a (`walking`) | `source=SNAPPED`, **`matched=160/181`**, 4 участка ⇒ **foot-датасет работает через backend** |
| D16 (исходный трек) | 181 точка; поля `accuracy/speed/bearing` в контракте (у исторических точек `null` — это норма) |
| Flyway на стенде | **V36 применена** (`36|t`) |
| Frontend | `tsc` ✅, `eslint` ✅ (после правки ниже), `vite build` ✅ |
| Backend | **434/434** тестов, `bootJar` ✅ |

**Дефект, найденный прогоном (исправлен): `matchedPoints` считал вершины линии, а не точки трека.**
На склейке чанков значение перезаписывалось суммой вершин геометрии — выходило «привязано **692** из 181»
(692 = 502 + 190 вершин двух участков). Теперь суммируются привязанные точки по частям, подсчёт вынесен
в `OsrmMapMatchingService.mergeParts(...)` и закрыт тестом. Иначе панель показывала бы администратору
цифру, которой нельзя верить — при том, что сама линия была корректной.

**Критерий показа линии (найден экспериментом).** `confidence` OSRM непригоден как порог — он падает
именно на **плотных** треках. Измерено: три редкие точки (~480 м) → **0.98**; 40 точек по ~25 м → **0**
при 36 привязанных; реальный трек устройства (181 точка) → **0** при 168 привязанных и геометрии
502 + 190 вершин. Гейт по уверенности выключил бы привязку на реальных данных. Поэтому критерий —
**доля привязанных точек ≥ 0.5** (`LocationService.MIN_MATCHED_FRACTION`), иначе `RAW` + причина
«к дорогам привязано мало точек (N из M)». Панель показывает «привязано 168 из 181 точек», а
«оценку движка» — только при ненулевом значении (нулевая уверенность на плотном треке — свойство
показателя, а не приговор линии). Прогон после правки: `test3` → `SNAPPED 168/181` (driving) и
`160/181` (walking, 4 участка); трек вне дорог уходит в `RAW`. **Ingest Этапа C проверен через
публичный контур**: 40 точек с `accuracy=8`, `speed=8.3` приняты и возвращаются в D16 без потерь
(демо-устройство зарегистрировано, затем удалено; строки из БД убраны). Тесты: `LocationServiceTest`
**20** (в т.ч. «уверенность 0 не мешает показу»), всего backend **438**; frontend `tsc`/`eslint`/`build` — 0.

### Выкатка на прод `hmdm.qrity.kz` (2026-11-28) — ВЫПОЛНЕНО И ПРОВЕРЕНО

Скрипты — `temp/trackdeploy/` (`local_manifest.py`, `prod_manifest.sh`, `diff.py`, `stage.py`, `apply.sh`,
`prod_verify.sh`, `prod_devinfo.sh`, `prod_final.sh`); подключение — `ssh -i C:\qmdm\.ssh\id_ed25519 hmdm@192.168.2.100`,
`sudo -n docker` разрешён. Файлы payload — приложение по LF (editor пишет CRLF → bash падает `set: -`).

| Параметр | Значение |
|---|---|
| Дифф | **CHANGED=14, ONLY_LOCAL=12, ONLY_PROD=0** (26 файлов; V36 разрешена явно в манифесте) |
| Бэкап / safety-теги | `/home/hmdm/trackdeploy_backup_20261128_165031`; `qmdm-backend:pre_track_20261128_165031`, `qmdm-frontend:pre_track_20261128_165031` |
| Сборка | `bake exit=0` (backend gradle — 17 мин 42 с, frontend vite — 1 мин 59 с; сервер 2 ядра, во время сборки свободно было 80–250 МБ ОЗУ) |
| Flyway | **35 → 36** (`36|t`), ошибок старта нет |
| Колонки `device_locations` | `id device_id lat lon ts received_at accuracy speed bearing` |
| health | `UP` (db/rabbit/redis/diskSpace), панель **200**, аноним `/api/**` → **401** |
| Проверка артефактов | в исходниках прода: `matched_fraction=3`, `merge_parts=2`, `d16a=1`, `panel_note=2`; в бандле панели — строки «привязано», «оценка движка», «Это подсказка для чтения маршрута» |
| Соседние сайты | `quirty-helpdesk-*`, `qurity-web` не тронуты (Up 7 days) |

**Движок привязки на прод НЕ ставился — сознательно:** 2 vCPU, 1926 МБ ОЗУ (в покое свободно ~370 МБ),
6.5 ГБ диска. Страновой датасет — это 2 ГБ на диске и ~1 ГБ ОЗУ, то есть OOM-риск для postgres/backend
(наблюдалось: во время сборки образов свободной памяти оставалось 80 МБ, rabbitmq уходил в `unhealthy`
по таймауту health-check). Привязка выключена настройкой (`map.matching.*` в `app_settings` прода нет,
`QMDM_OSRM_*` в compose нет) → панель показывает «движок не настроен», трек рисуется как раньше.
Варианты решения — в отчёте владельцу (городской датасет / отдельный сервер / увеличить ресурсы).

**Откат (если понадобится):** `cd /home/hmdm/qmdm && sudo docker tag qmdm-backend:pre_track_20261128_165031 qmdm-backend:latest && sudo docker tag qmdm-frontend:pre_track_20261128_165031 qmdm-frontend:latest && sudo docker compose up -d --no-deps backend frontend`
(миграция V36 откату не подлежит и не мешает: колонки аддитивные).

**APK для телефона (собран и проверен):** `app-master-release.apk` **4.47 МБ** (`masterRelease`), тесты+lint зелёные,
подпись — **та же**, что у лаунчера на проде (`kz.qurity.mdm.launcher|SIG_MATCH`, отпечаток `yKLpvM…`, 43 симв.)
⇒ самообновление установится без пере-развёртывания. Файл положен на прод: `/home/hmdm/qmdm-launcher-2026-11-28.apk`
(MD5 `21f3dcdb…` сверен). Публикация версии в панели — за владельцем (нужна авторизация в панели прода).

**Прогон на телефоне (2026-11-28, USB + adb):** `adb` в системе отсутствовал → поставлены `platform-tools`
в `temp/platform-tools` (скачаны с dl.google.com; в репозиторий не коммитятся). Устройство `RF8N90KMN9J`
(SM-A315F, Android 12, API 31) видно как `device`; был установлен лаунчер **5.25 (14250)**.
`adb install -r app-master-release.apk` → **Success**, `lastUpdateTime=17:53`, приложение перезапущено
(pid 17425), **0 FATAL**, Device Owner сохранён (`dumpsys device_policy` → `kz.qurity.mdm.launcher`),
клиент собирает фиксы с точностью (`hAcc=82.5` в `dumpsys location`, лог `Network location update: …`).

> ✅ **Метаданные проверены end-to-end (2026-11-28, ~18:02).** После того как владелец подключил Wi-Fi
> (`Active default network: 100`, `hmdm.qrity.kz` → 5.104.235.12, ping 160 мс) точки пошли с точностью:
> `test3` — **4573 точки, `accuracy` заполнено у 124**, среднее **99.9 м**, последние точки `accuracy=100`
> с шагом в минуту. `speed`/`bearing` пусты — норма для **стоящего** устройства с сетевым фиксом
> (провайдер их не отдаёт); проверка скорости/курса требует движения с GPS-фиксом.
> По пути установлено: без интернета устройство вовсе не доходит до прода (`Network is unreachable`),
> на телефоне стоит ограничение `no_config_wifi`; телефон физически **в Астане** (51.2126, 71.3885) —
> это важно для выбора датасета привязки (городской надо делать по Астане, не по Алматы).

> **«Сессия удалённого управления каждые 30 секунд» — разобрано и устранено (2026-11-28).**
> Это была **не запись в БД**, а DEBUG-лог Spring MVC: `Writing [<тело ответа>]` печатается на **каждый**
> HTTP-ответ. Доказательства: за 40 минут — **0** `UPDATE/INSERT into remote_sessions`; строка 15
> неизменна (`frames_sent=32`, `closed_at=2026-11-24 15:45:05`); в логе соседствуют `Writing [SystemHealth@…]`
> (health-check контейнера раз в 30 с — 40 записей за 20 мин) и `Writing [Page/AlertDto/GeofenceDto/…]`
> (ответы панели; список сессий устройства — это GET, а не запись). Воспроизведено на стенде:
> `GET /api/devices/test3/remote-sessions` → в лог уходит `Writing [[]]`, при этом в БД ноль изменений.
>
> **Первопричина — уровни логирования прод-контура:** `org.springframework.web: DEBUG`,
> `org.springframework.http.codec: DEBUG`, `org.hibernate.SQL: DEBUG`,
> `org.hibernate.type.descriptor.sql: TRACE` (последний печатал **значения bound-параметров** —
> координаты и идентификаторы в логах, что запрещено `04-security-mdm.md` §1.2/§7).
>
> **Исправлено в двух местах:** (1) репозиторий — `application.yml` переведён на `WARN` с комментарием-обоснованием;
> (2) прод — секретный `application.yml` **не трогали**, уровни заданы обратимым `docker-compose.override.yml`
> (блок `backend.environment`, `LOGGING_LEVEL_*`), бэкап `/home/hmdm/logfix_backup_20261128/`.
> Проверено: `SQL=WARN WEB=WARN BIND=WARN`, за 3 минуты — **0** `Writing [`, **0** `binding parameter`,
> **0** SQL-строк (было тысячи); панель 200, аноним `/api` 401, полезные записи на месте
> (`Saved 1 log entries from device test3`, `SSE fan-out: type=log.created delivered=1`), точки с точностью
> продолжают поступать (4746, точность у 297). Откат: удалить override-файл и `docker compose up -d --no-deps backend`.
> Осталось на решение владельца: в прод-`compose` **предустановлен** `LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_SECURITY=DEBUG`
> (в репозитории уровень `INFO`) — оставлять ли DEBUG для безопасности на проде.

---

### Выкатка панели (пороги стоянки) — ВЫПОЛНЕНО И ПРОВЕРЕНО (2026-11-29)

| Параметр | Значение |
|---|---|
| Дифф | **CHANGED=1, ONLY_LOCAL=0, ONLY_PROD=0** — ровно `frontend/src/utils/track.ts` |
| Бэкап / тег | `/home/hmdm/trackfe_backup_20261129_073311/frontend/src/utils/track.ts`; `qmdm-frontend:pre_trackfe_20261129_073311` (старый образ, 2026-11-28 17:20) |
| Сборка | только frontend (backend не менялся): контекст 2.5 мин, `npm ci` (**с проверкой нативного бинарника** — см. ниже), `vite build` 3 мин 1 с |
| Проверки | `MD5_ALL_OK (1)`, артефакты в исходниках прода (`accuracyScaledStopRadiusM`=3, `medianAccuracyMeters`=2), контейнер пересоздан (Up 8 с), панель **200**, **новый бандл `assets/index-BX3ZzpLi.js`** (был `index-XJZ…` `index-XJUTBerx.js`), аноним `/api/devices` → **401**, backend healthy (не трогали) |
| Откат | `sudo docker tag qmdm-frontend:pre_trackfe_20261129_073311 qmdm-frontend:latest && sudo docker compose up -d --no-deps frontend` |

**Попутно найден и устранён СКРЫТЫЙ ДЕФЕКТ СБОРКИ (репозиторий + прод).** Сборка панели падала:

```
Error: Cannot find native binding. npm has a bug related to optional dependencies (npm/cli#4828)
    at Object.<anonymous> (/app/node_modules/@tailwindcss/oxide/index.js:573:11)
```

Причина: в `frontend/Dockerfile` (base `node:20-alpine`, musl) стоял просто `RUN npm ci`, и npm **не поставил**
платформенный optional-пакет `@tailwindcss/oxide-linux-x64-musl` (он есть в `package-lock.json` — проверено).
Ранее это **маскировал кэш слоёв buildkit**: пока слой `npm ci` был закэширован, образ собирался; после вытеснения
кэша сборка стала падать всегда (на проде есть такой же лог от 2026-11-13 — дефект не первый раз).

**Исправление:** установка теперь проверяет бинарник и при сбое переустанавливает зависимости без lock-файла
(официальный обход из текста ошибки npm) — в **репозитории** (`frontend/Dockerfile`) и **на проде** (точечно,
с бэкапом `/home/hmdm/logfix_backup_20261128_232847/Dockerfile.frontend.1795920078`; прод-копия отличается
от репозиторной — 39 строк против 34, перезаписывать нельзя). Прод-сборка после правки: `#12 DONE` (установка
с проверкой) → `✓ built in 3m 1s` ✔

**Урок процедуры (важно для будущих выкаток):** в `/tmp` прода лежали **root-овые** журналы
`/tmp/fe_build.log` / `fe_build2.log` от 13 ноября — перенаправление в них из-под пользователя `hmdm`
молча не работало, и я дважды читал **старый** журнал, приняв его за результат повтора. Правило: писать
в **свой** файл (или свежее имя) и проверять `stat`/mtime перед выводами; `docker compose build --print`
пересоздавать после правки Dockerfile (иначе bake берёт прежнее определение).

### Дефект: сохранение конфигурации с CA-сертификатами падало (2026-11-29) — исправлено и выкачено

**Сообщение владельца:** «при сохранении конфигурации ошибка
`could not execute statement … duplicate key … constraint [ux_configuration_certificates]`».

**Причина (найдена по коду и воспроизведена на стенде).** В `ConfigurationService` привязки заменялись через
derived-метод `configurationCertificateRepository.deleteByConfigurationId(...)`: Spring Data сначала **загружает**
сущности, а SQL-DELETE выполняется лишь при flush — и **Hibernate ставит INSERT раньше DELETE**. На таблице
есть уникальный ключ `ux_configuration_certificates (configuration_id, certificate_id)`, поэтому повторное
сохранение той же конфигурации падало. Воспроизведение на стенде: `POST /api/configurations` с
`certificateIds:[1]` → **200**, затем `PUT` тем же телом → **400** ровно с тем же текстом
(`Key (configuration_id, certificate_id)=(9355c681…, 1) already exists`).

**Исправление:**
- `ConfigurationCertificateRepository`: `deleteByConfigurationId` / `deleteByCertificateId` → **bulk**
  `@Modifying @Query("delete from …")` (выполняется немедленно, до вставки новых привязок);
- `ConfigurationService`: id сертификатов дедуплицируются (`LinkedHashSet`) — дубликат в запросе дал бы
  то же нарушение уникального ключа;
- тест-«замок» `ConfigurationCertificateRepositoryContractTest` (**3**) — проверяет аннотации: вернуть
  derived-метод нельзя, иначе удаление снова станет отложенным (мок-тесты порядок INSERT/DELETE не видят).

**Проверка:** стенд — было **400**, после исправления **200** ✔ (репро-данные убраны: конфигурация, сертификат,
локальный тестовый сертификат). Backend **441** тест, `bootJar` ✔.

**Выкатка на прод (только backend):** дифф **3 файла** (2 java + новый тест), `MD5_ALL_OK (3)`,
бэкап `/home/hmdm/certfix_backup_20261129_090005/`, тег `qmdm-backend:pre_certfix_20261129_090005`;
сборка gradle **11 мин 33 с**, образ создан **2026-11-29 09:18**; health **UP**, Flyway `36|t` (миграций нет),
панель **200**, аноним `/api/devices` → **401**, в логах — **0** упоминаний `ux_configuration_certificates`.
Откат: `sudo docker tag qmdm-backend:pre_certfix_20261129_090005 qmdm-backend:latest && sudo docker compose up -d --no-deps backend`.

**Уроки процедуры (важно для будущих выкаток):**
1. Первый прогон `apply_be.sh` **не собрал образ**: вывод `docker buildx bake` шёл в `/tmp/be_build.log` —
   файл **root-овый от 13 ноября** → `Permission denied`, `bake exit=1`, но скрипт **продолжил** и пересоздал
   контейнер из **старого** образа (выглядело как успех). Теперь: логи только в свою папку
   (`/tmp/<feature>/…`) и в скриптах выкатки **прерываться** при ненулевом `bake exit` (`|| exit 1`).
2. Фоновые сборки запускать так, чтобы переживали обрыв SSH-сессии, и перед выводами проверять
   `pgrep` + mtime журнала (иначе легко принять старый/чужой лог за свой).

### «Сильный разброс на карте» после поездки на автомобиле — разобрано и исправлено в клиенте (2026-11-28)

**Факты из прод-БД** (поездка `test3`, 167 точек за 15:34–18:31, интервалы ~60 с):
средняя точность — **110.3 м** (min 13.2, max 822.3), точек с `accuracy ≤ 50 м` — **16** из 167,
`> 100 м` — 15; **нереалистичных скачков (>30 м/с) — 0** (максимум 25.8 м/с ≈ 93 км/ч),
`speed`/`bearing` — **пусты** у всех точек.

**Вывод.** Разброс — не «телепорты», которые вычищает фильтр панели (порог 200 км/ч), а **грубые
фиксы**: на карту уходили точки сетевого провайдера (±100 м) вместо GPS (±5–15 м). Скорость/курс
пусты по той же причине — их отдаёт только GPS.

**Корневая причина — в клиенте.** `service/LocationService` слушает **оба** провайдера
(`NETWORK` + `GPS`), а `pro/LocationSender.processLocation` отправлял **первый** фикс интервала
(`location.getTime() >= lastSentTime + i*1000`). Сетевой фикс приходит мгновенно → грубая точка
вытесняла точный GPS-фикс, который приходил чуть позже.

**Исправление (в одном изменении, с тестами):**
- новый чистый класс **`util/LocationFixPolicy`** (`isBetter`, `normalized`: `0`/`NaN`/отрицательная
  точность = «неизвестно» = худший фикс) — покрыт `LocationFixPolicyTest` (**6** тестов);
- `pro/LocationSender` теперь **держит самый точный фикс интервала** и отправляет именно его
  (по-прежнему ровно один фикс за интервал; при `interval = 0` поведение прежнее — «каждый фикс»,
  чтобы не менять уже развёрнутые конфигурации). В javadoc зафиксированы измеренные 110 м и причина.
- Android: **120/120** тестов (было 114), lint без ошибок, APK **4.47 МБ**, установлен на
  `RF8N90KMN9J` (pid 6175, 0 FATAL, Device Owner на месте).

**Панель (устойчивость к уже собранным грубым данным).** `utils/track.ts`: добавлены
`medianAccuracyMeters` (медиана по треку — устойчива к единичным грубым фиксам) и
`accuracyScaledStopRadiusM` (радиус стоянки = `max(40 м, 1.5 × медиана точности)`, ниже базового
не опускается). Иначе при точности ~100 м стоянка рисовалась «клубком»: дрейф шире 40 м порог
не проходил. `tsc`/`eslint`/`vite build` — 0 ошибок.

**Ожидаемый эффект после поездки:** точность точек должна упасть до единиц–десятков метров,
появятся `speed`/`bearing` (раскраска линии по скорости и курс), разброс уменьшится; круг точности
в панели станет маленьким. Проверка — следующая поездка владельца + запрос к `device_locations`
(`avg(accuracy)`, `count(speed)`).

датасет: `car.lua`→`car`); в образе нет `curl`/`wget`; CRLF в `.sh` ломает контейнер (закреплено
`.gitattributes`); на проде сборка образов занимает ~20 минут и насыщает 2-ядерный сервер (SSH отвечает
с задержкой, панель отвечает ~20 с — это перегрузка, не инцидент); `open-webui` на стенде был вытеснен
из памяти при сборке OSRM (exit **137**) и **поднят обратно**.

---

### Дерево групп (компании и проекты) — Этап 1 (бэкенд) реализован и проверен на стенде (2026-11-29)

**Задача владельца:** «Устройства распределены по дереву групп (организаций и проектов): My Company →
Management/Sales/Warehouse Devices». Рекомендации приняты, выбран вариант **A** (enrollment по пути компании
+ конфигурация по умолчанию у узла).

**Ключевая находка:** иерархия уже была в схеме — `device_groups.parent_id` (FK на себя) с V1, но сущность
её не маппила. Поэтому деревья не потребовалось «переделывать схему»: V37 только включает её в работу.

**Сделано:**
- **V37 «group tree»**: индекс `idx_device_groups_parent`; уникальность имени **в пределах родителя**
  (`ux_device_groups_parent_name (COALESCE(parent_id,''), lower(name))`); колонка `default_configuration_id`
  (+FK `ON DELETE SET NULL`); корень **`My Company`**; существующие группы автоматически не переносятся.
- **V38 «backfill device version»**: `UPDATE devices SET version = 0 WHERE version IS NULL` + `DEFAULT 0`.
- `model/Group` (+`parentId`, `defaultConfigurationId`); DTO: `GroupDTO` (+`parentId`, `parentName`, `path`,
  `defaultConfigurationId/Name`, `subtreeDeviceCount`, `children`), `GroupChildDTO`, `GroupMoveRequest`,
  `GroupRequest` (+`parentId`, `parentName`, `defaultConfigurationId`); маппер — computed-поля ignore.
- Чистая **`service/group/GroupTreePolicy`**: путь, поддерево, высота/глубина, `reparentProblem`
  (цикл + `MAX_DEPTH = 10`), `resolveByPath` («My Company/Sales Devices»; одиночное имя — только если уникально).
- `GroupService`: sibling-уникальность (409), валидация родителя/конфигурации (400), `move`, удаление
  **без каскадов** (409 при подгруппах/устройствах), счётчики одним агрегатом, импорт в несколько проходов
  с `unresolved` в ответе.
- API: **`POST /api/groups/{id}/move`**; мутации групп — `hasRole('ADMIN')`; у устройств — `includeDescendants`
  (по умолчанию `false`, поведение прежних версий); `GET /api/groups` — плоский список с дерево-полями.
- **Enrollment (R1)** использует `groups`: строка с путём → узел; конфигурация = явная → `defaultConfigurationId`
  узла → исторический дефолт; применяется только если группа/конфигурация **ещё не назначены**.
- Тесты: `GroupTreePolicyTest` **9**, `GroupServiceTest` **7**; всего backend **457**, снапшот API обновлён
  (дифф — только добавления). Попутно `GlobalExceptionHandler` теперь **логирует** необработанные исключения —
  именно это позволило увидеть NPE `Map.of().get(null)` в `GroupService.toDto`.

**Прогон на стенде (V37/V38 применились):** `My Company → Acme → Sales Devices` созданы ✔; дубликат имени
в родителе → **409**, перенос узла в своего потомка → **400**, корректный перенос → **200** ✔;
`GET /api/devices?groupId=<root>` → **0**, с `includeDescendants=true` → **1** ✔; `PATCH …/group` → **200** ✔;
enrollment `groups:"My Company/Sales Devices"` → устройство получило группу **и** конфигурацию узла
(`Managed Launcher`) ✔; повторный enrollment с другим путём группу **не меняет** ✔; битый путь → `200` без группы ✔;
экспорт содержит `parentId`/`parentName` ✔.

**Два реальных дефекта, найденных прогоном (исправлены):**
1. **D10 «привязка устройства к группе» не работала вообще**: логика жила в контроллере без транзакции →
   `save()` = `merge` отсоединённой сущности с пустым `@Version` («detached entity … uninitialized version
   value 'null'»). Перенесено в `DeviceService.assignGroup` (`@Transactional` + валидация группы → 400/404).
2. **`devices.version = NULL`** (импортированные строки): Hibernate не может инкрементировать NULL-версию
   (`Versioning.increment` → NPE), commit падал. Лечится **V38**; на проде это актуально — там 3 устройства
   (version не проверялся, но миграция безопасна и нужна).

### Чек-лист следующей сессии — Этап 2 (панель) + выкатка

> **Статус:** пункты 1–8 **выполнены 2026-11-29** (коммит `9543246`, `tsc`/`eslint`/`build` — 0). Осталось:
> прогон в панели на стенде и **выкатка (пункт 9)**. Ниже пункты оставлены как протокол — что именно сделано.

**Старт:** прочитать memory-bank; знать, что backend Этапа 1 **уже в репозитории и на стенде**, на прод **не выкачен**.

1. **Типы** (`frontend/src/types/index.ts`): `Group` + `parentId?`, `parentName?`, `path?: string[]`,
   `defaultConfigurationId?`, `defaultConfigurationName?`, `subtreeDeviceCount?`, `children?: {id,name}[]`;
   `GroupRequest` + `parentId?`, `parentName?`, `defaultConfigurationId?`; новый `GroupMoveRequest`.
   Сверить с `GroupDTO`/`GroupRequest`/`GroupMoveRequest` слово в слово (`03-api-contracts.md` §4.5).
2. **`api/groups.ts`**: хуки `useGroups`, `useGroup`, `useCreateGroup`, `useUpdateGroup`, `useMoveGroup`
   (POST `/api/groups/{id}/move`), `useDeleteGroup`, `useImportGroups`; инвалидация `['groups']`
   (+ SSE-события группы не публикуют — обновление по мутациям).
3. **`utils/groupTree.ts`** (чистые функции): сборка дерева из плоского списка, разворачивание с глубиной
   и путём, поиск с авто-раскрытием, безопасность к циклу. Тестового раннера во фронте нет → проверка
   `tsc`/`eslint`/`build`, логика дублируется тестами `GroupTreePolicyTest` на бэкенде.
4. **`components/GroupSelect.tsx`** — один переиспользуемый селект-дерево (отступы, путь, «без группы»,
   опциональный чекбокс «включая подгруппы») → подключить в `DeviceFormModal`, `DevicesTable` (фильтр),
   `ImportDevicesModal`, `GeofenceFormModal`, `PushMessages`.
5. **`pages/admin/Groups.tsx`** → дерево: «Добавить компанию» (под корнем), «Добавить подгруппу» (родитель
   подставлен), **«Переместить…»** диалогом (без DnD-библиотек), путь/хлебные крошки, счётчики «в узле /
   с подгруппами», поле «Конфигурация по умолчанию», поиск с авто-раскрытием.
6. **Права в UI:** мутации групп только ADMIN (кнопки скрывать/блокировать для OPERATOR/VIEWER) — иначе
   операторы получат `403` (это ожидаемое поведение API).
7. **Modern Web Guidance (обязательно, `.clinerules/06`):** перед UI — `npx.cmd -y modern-web-guidance@latest
   search "<capability>"` → `retrieve "<id>"`; в ответе секция `### Modern Web Guidance`.
8. **Проверки:** `npm run typecheck:all`, `npm run lint`, `npm run build`; прогон в панели на стенде
   (создать компанию/подгруппы, перетащить устройство, фильтр с подгруппами, enrollment по пути с QR).
9. **Выкатка (стенд → прод) одной партией backend+frontend:** V37+V38 применятся при старте backend;
   на проде **обязательно** проверить `flyway_schema_history` (`37|37|t`, `38|38|t`), панель `200`,
   анонимный `/api` → `401`, и что у 3 прод-устройств `version` стал `0`.
   **Важно:** выкатывать backend и панель **вместе** — иначе операторы увидят кнопки групп, но получат `403`.
   Порядок и страховку брать из `temp/trackfe/apply*.sh` (бэкенд-часть — `apply_be.sh`; не забывать:
   логи сборки писать в свою папку, `bake exit != 0` → прерывать).

**Особенность стенда:** backend на стенде сейчас запускает новый jar, скопированный `docker cp` (не образ
из compose). Если контейнер будет пересоздан из compose, он вернётся к прежнему коду — тогда пересобрать
образ (`docker compose build backend`) или снова скопировать jar.


### Дерево групп — Этап 3: выкачено на прод `hmdm.qrity.kz` (2026-11-29)

**Стенд (UI-проверка через браузер):** панель стенда обновлена копированием `frontend/dist` в контейнер
(сборка образа на стенде невозможна — **Docker DNS сломан**, `npm ci` не достучится до реестра), после чего
**9 из 9** проверок пройдены: вход; страница «Компании и группы» с метками «компания», путями и счётчиками;
сворачивание/разворачивание (дети 2 → 0 → 2); создание компании (диалог «Новая компания», родитель
«верхний уровень»); создание подгруппы (родитель подставлен); перенос узла (в кандидатах нет себя и потомков);
удаление непустого узла — **отказ 409 с объяснением**; фильтр устройств с галочкой «включая подгруппы» →
устройство поддерева (1), чип с полным путём; чистка (состояние стенда восстановлено). Скриншоты —
`temp/ux-verify-groups-2026/shots/`. **По итогам проверки панель доработана:** кнопка «Удалить» у непустого узла
теперь **заблокирована с подсказкой** — иначе показ отказа читается как «кнопка не работает».

**Прод — выкатаны backend и панель ОДНОЙ партией** (иначе операторы увидели бы кнопки групп и получили `403`):

| Параметр | Значение |
|---|---|
| Дифф / скрипты | **CHANGED 20 + ONLY_LOCAL 12 = 32 файла, ONLY_PROD 0**; `temp/groupsdeploy/` (`local_manifest.py`, `prod_manifest.sh` — разрешены V36/V37/V38, `diff.py`, `stage.py`, `apply.sh`) |
| Бэкап / теги | `/home/hmdm/groupsdeploy_backup_20261129_163547`; `qmdm-backend:pre_groups_20261129_163547`, `qmdm-frontend:pre_groups_20261129_163547` |
| Сборка | `bake ok` (backend gradle ≈ 13 мин, frontend vite ≈ 1.5 мин; исправление Dockerfile — проверка нативного бинарника Tailwind — сработало) |
| Flyway | **36 → 37 → 38** (`37|t`, `38|t`): дерево групп + бэкфилл `devices.version` |
| Проверки | health `UP`; панель **200**; анонимный `/api/devices` → **401**; **`devices.version` NULL: 0 из 3** (класс дефекта закрыт); дерево: корень **`My Company`** создан, `Test Group`/`Test Group2` **не перенесены** (это решение владельца — в панели) |
| Панель | новый бандл `assets/index-BtjBdXHG.js` (1273 КБ), содержит «Компании и группы», «включая подгруппы», «Переместить узел» |
| Откат | `sudo docker tag qmdm-backend:pre_groups_20261129_163547 qmdm-backend:latest && sudo docker tag qmdm-frontend:pre_groups_20261129_163547 qmdm-frontend:latest && sudo docker compose up -d --no-deps backend frontend` (миграции V37/V38 аддитивные и откату не подлежат) |

**Что осталось владельцу:** перенести `Test Group`/`Test Group2` под `My Company` (или оставить как отдельные
компании) и при желании задать узлам конфигурацию по умолчанию — это уже работа в панели, кода она не требует.


## 0.0.100. Дефект №44: действия геозон «applied», но записи в БД терялись (2026-11-27)

**Сообщение владельца.** «Действие в геозоне не сработало. Проверь. Телефон не заблокировался.»

**Диагностика (прод, только чтение).**

| Источник | Факт |
|---|---|
| Логи backend | `17:44:22 - Push published … configUpdated` → `Command published to device test3: LOCK_DEVICE` → `Device test3 locked=true, lockMessage=set` |
| Аудит | `GEOFENCE_ACTION … actionType=LOCK_SCREEN, trigger=EXIT, result="applied"` |
| `commands` | строки за 17:44 **нет** (за день — только ручные панельные команды) |
| `devices` | `test3: locked=f`, `lock_message` пусто |
| `geofence_device_state` | `last_action_at=17:44:22.589` — **закоммичено** (на 17 мс раньше «потерянных» записей) |

**Корневая причина.** `GeofenceActionExecutor` исполнял действия в
`TransactionSynchronization.afterCommit`. В этот момент ресурс транзакции ещё привязан к потоку
(Spring отвязывает его позже, в `afterCompletion`), поэтому `DeviceService.sendCommandToDevice`
(`@Transactional`, REQUIRED) **присоединялся к уже закоммиченной транзакции** → интерцептор её не
коммитил → `INSERT commands` и `UPDATE devices.locked` откатывались при возврате соединения в пул.
Исключения при этом нет: доставка возвращала `PUBLISHED` → в аудит писалось `applied`; MQTT-публикация
(не транзакция) уходила, а запись аудита (`REQUIRES_NEW`) коммитилась. Клиент перечитывал конфигурацию
с `lock=false` (флаг берётся из `devices.locked`, `DeviceService:413-419`) и **не блокировался**.

**Второе подтверждение:** тот же `LOCK_DEVICE` из **панели** (внешней транзакции нет,
`DeviceService.sendCommand` не `@Transactional`) коммитится нормально — в 17:21 `locked=true`
сработал и на устройстве (§0.0.98).

**Исправление (backend):**

| Файл | Изменение |
|---|---|
| `GeofenceActionExecutor` | **две фазы**: `planActions(...)` — политика + **все записи** в транзакции оценки (команда, `locked`/`lock_message`, `configuration_id`); `afterCommit` — только публикация и аудит. Запись `Planned` несёт готовый push, `commandType`, `commandId` |
| `DeviceService` | `prepareCommandToDevice(...)` — запись `PENDING` + флаг блокировки, **без публикации**; `publishPreparedCommand(...)` — `REQUIRES_NEW`: публикация, отметка `SENT`, метрика G7; `sendCommandToDevice(...)` = prepare + publish (поведение панельного пути сохранено) |
| `DeviceService.toPushMessage` | `ENABLE_KIOSK_MODE → enableKiosk`, `DISABLE_KIOSK_MODE → disableKiosk` (ранее `null` = «не поддерживается») |
| `GeofenceMonitorService` | вызов `planActions(...)` вместо `executeAfterCommit(...)` |

**Клиент (Android) — киоск по команде** (выбрано владельцем; **прогон на устройстве ожидается**):

| Файл | Изменение |
|---|---|
| `json/PushMessage` | `TYPE_ENABLE_KIOSK = "enableKiosk"`, `TYPE_DISABLE_KIOSK = "disableKiosk"` |
| `Const` | `ACTION_KIOSK_MODE`, `KIOSK_MODE_ENABLED` |
| `helper/SettingsHelper` | `getKioskOverride()/setKioskOverride()` — локальный флаг «киоск требуется» (не секрет; конфигурация не меняется) |
| `pro/ProUtils.kioskModeRequired` | учитывает переопределение от команды |
| `pro/KioskCommandPolicy` (**новый**) | чистая логика решения (`START`/`UPDATE_ALLOWED_APPS`/`UNLOCK`/`NONE`) — 7 тестов |
| `ui/MainActivity` | блок киоска из `showContent()` вынесен в `applyKioskMode(...)` — **единая точка** для отрисовки и для команды; новое действие `ACTION_KIOSK_MODE` в ресивере и в фильтре |
| `worker/PushNotificationProcessor` | обработка `enableKiosk`/`disableKiosk`: флаг + (при выключении) снятие пакета с белого списка lock task + broadcast в лаунчер |

**Тесты и сборки:**

| Проверка | Результат |
|---|---|
| Backend `test` | ✅ **413/413** (было 406; `GeofenceActionExecutorTest` 11 → **13**, `DeviceServicePushMappingTest` 11 → **12**) |
| Android `testMasterReleaseUnitTest` | ✅ **114/114** (было 107; новый `KioskCommandPolicyTest` — **7**) |
| Android `lintMasterRelease` | ✅ **0 errors** (5 warnings — предсуществующие) |
| Android `assembleMasterRelease` | ✅ APK **4.47 МБ**, `sha256 0EE35BD5…` |

**Выкатка на прод (только backend; frontend не менялся) — ВЫПОЛНЕНО 2026-11-27 22:50–23:00:**

| Шаг | Результат |
|---|---|
| Дифф | **CHANGED=6, ONLY_LOCAL=0, ONLY_PROD=0** (3 main + 3 test) |
| Контроль | **MD5_ALL_OK (6)**, `bake exit=0` |
| Бэкап / safety-тег | `/home/hmdm/proddeploy2_backup_20261127_225034`; `qmdm-backend:pre_prod2_20261127_225034` |
| Пересоздание | `up -d --no-deps backend`; **frontend Up 6 h, postgres/rabbit/redis/mosquitto Up 4 days — не тронуты** |
| Health / Flyway / ошибки | **UP** (healthy ~80 с); **v35** (миграций нет); реальных `ERROR` — **0** |
| Артефакты в контейнере | `planActions`, `prepareCommandToDevice`, `publishPreparedCommand` — по 1; `enableKiosk` — 1 |
| Контур снаружи | аноним `/api/devices` → **401**; `/actuator/health` → **200** |

> ⚠️ Важный урок процесса: локальный `temp/proddeploy/stage` **не очищался** перед повторным
> `stage.py`, поэтому в первый `payload.tar` попали 2 файла прошлой выкатки. Обнаружено до запуска
> (сверкой «файлов в stage = строк в манифесте»), `stage.py` исправлен (очищает каталог),
> payload пересобран. **Правило: перед выкаткой сверять число файлов stage с манифестом.**

**Прогон на устройстве (эмуляция зон, 2026-11-27 → 11-28).** Физически выйти/войти в зону нельзя,
поэтому действия вызваны **штатным путём оценки**: временная зона + подготовленное состояние
`geofence_device_state` и точки в `device_locations` (через них страховочный джоб вызывает **тот же**
`applyZone` → `planActions`). Важно: HMAC для `/rest/**` на проде **обязателен**
(`require-signature=true`, ответ `401 Missing signature headers`), поэтому подписанный HTTP-запрос не
использовался — секрет читать нельзя, а путь через БД даёт тот же код исполнения.

| Проверка | Результат |
|---|---|
| Аудит | `GEOFENCE_ACTION` × 4: `ENABLE_KIOSK`/`UNLOCK_SCREEN` (ENTER) и `LOCK_SCREEN`/`DISABLE_KIOSK` (EXIT) — все `result=applied` |
| **БД (главное)** | строки `commands` **появились**: `LOCK_DEVICE`, `ENABLE_KIOSK_MODE`, `UNLOCK_DEVICE`, `DISABLE_KIOSK_MODE` (все `SENT`). Ранее `LOCK_DEVICE` от геозоны **не сохранялся**; `devices.test3: locked=t`, `lock_message` заполнен ⇒ **дефект №44 закрыт** |
| Блокировка | `LockActivity` на экране, `mLockTaskModeState=LOCKED`, текст «…**Вы покинули разрешенную зону. Вернитесь обратно в разрешенный сектор.**» (скриншот `temp/dev/emul_lock.png`) |
| Киоск | клиент: `Got Push Message, type enableKiosk` → `Kiosk mode enabled by a push message`; устройство: `mLockTaskModeState=LOCKED` + `LauncherAlias` (COSU) и **держится**; `disableKiosk` → `NONE` |
| Уборка | временная зона и эмулированные точки удалены (`emul_points_left=0`), боевые зоны (`NITec`, `Дом`) не тронуты, `devices.locked=false` |

**⚑ Второй дефект, найденный прогоном (исправлен, APK `sha256 69E1048E…`):**
`LockActivity.closeAndReturnHome()` вызывал `stopLockTask()` **безусловно**, поэтому `UNLOCK_DEVICE`,
пришедший в ту же секунду, что и `enableKiosk`, гасил только что включённый киоск (гонка двух команд).
Теперь `stopLockTaskIfRunning()` не снимает lock task, если киоск требуется
(`ProUtils.kioskModeRequired`) — проверено на устройстве: киоск включается и **остаётся** включённым.
Правило внесено в `.clinerules/01-android-client.md` §2.16.

**Осталось (контрольный прогон владельца):** физический «вышел из зоны → заблокирован / вошёл →
разблокирован» — поведение подтверждено эмуляцией того же кода, но правило проекта требует прогон на
живом устройстве; выполняется владельцем при первой возможности.



---

## 0.0.99. Выкатка на прод: геозоны (выключенная зона + доставка действий) (2026-11-27)

> ⚠️ **Уточнено в §0.0.100 (2026-11-27).** Эта выкатка починила **доставку push** (правильный
> `messageType`), но записи в БД (строка `commands`, флаг `devices.locked`) по-прежнему терялись —
> они делались в `afterCommit`. Поэтому здешняя формулировка «действия доходят до устройства»
> **неточна**: доходил push, а команды в БД не было. Дефект закрыт в §0.0.100.


**Задача владельца:** «выкати последнюю версию на прод для проверки».

**Что выкачено** — незакатанные правки **§0.0.96** (backend + frontend). Клиентский APK
(§0.0.97/§0.0.98) выкатки на сервер **не требует** — он ставится на устройство; вопрос
раздачи APK через панель — см. «Осталось» ниже.

| Шаг | Результат |
|---|---|
| Дифф (LF-md5, `backend/src` + `frontend/src`, без секретов и миграций) | **CHANGED=6, ONLY_LOCAL=1, ONLY_PROD=0** |
| Файлы | `DeviceService.java`, `GeofenceMonitorService.java`, `GeofenceService.java`, `GeofenceActionExecutor.java`, `GeofenceMonitorServiceTest.java`, `frontend/src/utils/audit.ts` + **новый** `GeofenceActionExecutorTest.java` |
| MD5 | **MD5_ALL_OK (7 files)** |
| Бэкап / safety-теги | `/home/hmdm/proddeploy_backup_20261127_162637`; `qmdm-backend:pre_prod_20261127_162637`, `qmdm-frontend:pre_prod_20261127_162637` |
| Сборка | `docker compose build --print` → `buildx bake --allow=network.host` → **bake exit=0** |
| Пересоздание | `up -d --no-deps backend frontend` — **только qmdm** |
| Health | backend **healthy ~50 с**; `/actuator/health` = **UP** (db/rabbit/redis UP) |
| **Flyway** | **Current version 35** — миграций не применялось (и не должно: новых нет) |
| Ошибки | реальных `ERROR`/`Caused by` за 12 мин — **0** (ложные — имя колонки `error_message` в SQL-логе) |
| Соседние сайты | `quirty-helpdesk-web/api/db`, `qurity-web` — **Up 6 days**, не тронуты |
| Артефакты (прод) | в `app.jar`: `findEnabledEntities` (GeofenceMonitorService — 1, GeofenceService — 1), `sendCommandToDevice` (DeviceService — 1), класс `GeofenceActionExecutor` — есть; в бандле: «ожидает устройство» и «применено» — по 1 |
| Контур снаружи | аноним `/api/devices|geofences|audit` → **401** `{"message":"Требуется авторизация","status":"error"}`; `/actuator/health` → **200**; панель `/` → **200** |

**Особенности процедуры (подтверждены на этой выкатке):**

- SSH — `ssh -i C:\qmdm\.ssh\id_ed25519 hmdm@192.168.2.100` (в `%USERPROFILE%\.ssh` ключа нет);
  bash-скрипты обязаны быть **LF** — CRLF даёт `bash: set: -`; рабочие скрипты лежат в
  `temp/proddeploy/` (`local_manifest.py`, `prod_manifest.sh`, `diff.py`, `stage.py`, `apply.sh`,
  `verify.sh`, `verify2.sh`);
- `application.yml` **не перезаписывался и не патчился** — в этой выкатке в нём изменений нет
  (в выкатке 11-25 он патчился точечно из-за refresh-токенов);
- длинная сборка запускается через **`nohup`** (ssh-клиент не держит канал) — лог `/tmp/proddeploy/apply.log`;
- прод-верификация выполняется **на сервере** (`verify.sh`), а не из рабочей копии.

**Откат** (миграций нет — откат полный):

```bash
cd /home/hmdm/qmdm
sudo docker tag qmdm-backend:pre_prod_20261127_162637  qmdm-backend:latest
sudo docker tag qmdm-frontend:pre_prod_20261127_162637 qmdm-frontend:latest
cp -rp /home/hmdm/proddeploy_backup_20261127_162637/. .
sudo docker compose up -d --no-deps backend frontend
```

**Решение владельца (2026-11-27): панель не трогаем.** Правки экрана блокировки (§0.0.98,
фазы 1+2) и фикс G9 (§0.0.97) живут в **APK**, а не на сервере; раздача APK через панель
(бамп `versionName`/`versionCode` → `/api/files/upload-apk-info` → `POST /api/applications/{id}/versions`
→ привязка к конфигурации) **сознательно отложена** — клиентская часть проверяется на устройстве,
где APK уже установлен.

**Проверено (снимает риск авто-отката).** В конфигурации `test3` лаунчер значится версией
**5.25** — это совпадает с локальной сборкой (`versionName 5.25`, `versionCode 14250`), поэтому
`checkAndUpdateApplications` (`InstallUtils.areVersionsEqual` сравнивает `versionName`) видит
«versions match» и **не переустанавливает** APK: новая сборка на устройстве остаётся.
⚠️ **Но** в панели лежит **старый** файл 5.25 (от 17.11): при будущем бампе версии или
пере-развёртывании устройство получит **старый** клиент — при первой же раздаче APK нужно
загрузить актуальную сборку.

---

## 0.0.98. Экран блокировки — «неубиваемое» окно без Recents и статус-бара (2026-11-27)


**Задача владельца.** «При блокировке экрана выводилось окно **без недавних**, верхний
статус-бар **недоступен**, **закрыть нельзя**»; уточнения: кнопку UNLOCK (на SIM-экране)
удалить — «оставлял для теста»; «нужна полноценная поддержка всех API по возможности»;
прогон на тестовом телефоне обязателен (парка нет, §3.0 `techContext.md`).

**Что было (по коду).** `LockActivity` уже имела `android:lockTaskMode="always"`,
`excludeFromRecents`, пустой `onBackPressed`, но требование выполнялось лишь частично:

- **статус-бар был виден и выдвигался**: immersive не применялся, а `ProUtils.disableStatusBar`
  вызывался **только** для киоска (`lockStatusBar`) и **только с API 31** — при том что
  `DevicePolicyManager.setStatusBarDisabled` существует **с API 23** (проверено
  `platforms/android-34/data/api-versions.xml`). На Android 6–11 отключение **молча** не работало;
- `setLockTaskFeatures` выставлялся только запуском киоска ⇒ при `kioskRecents=true` кнопка
  «Недавние» оставалась доступна **и на экране блокировки**;
- перехватывались только `BACK`; `KEYCODE_APP_SWITCH`/`HOME` не перехватывались;
- кнопка UNLOCK показывалась на части путей (SIM-экран: `btnUnlockVisible="0"`).

**Реализовано:**

| Файл | Изменение |
|---|---|
| `pro/ProUtils.java` | фикс API-guard `disableStatusBar` (**`S`(31) → `M`(23)**); маска фич вынесена в чистую `kioskFeatures(ServerConfig)`; `preventStatusBarExpansion`/`preventApplicationsList` **всегда возвращают view** (раньше `null` при успехе ⇒ оверлей нельзя было снять), убраны отладочный `Toast` (утечка id ресурса) и жёсткая высота `79px` (теперь `@android:dimen/status_bar_height`); новые `ensureOwnPackageInLockTask(Activity)` и `removeBlockingBar(Activity, View)`; `LockScreen()` — причина `SIM` и без UNLOCK |
| `pro/KioskFeaturePolicy.java` (**новый**) | чистая логика маски (без Android-зависимостей; значения = `DevicePolicyManager.LOCK_TASK_FEATURE_*`) — по паттерну `SecurityPolicyManager.shouldInstallCa`, покрыта JVM-тестом |
| `ui/LockActivity.java` | `applyLockedState()`: вход в lock task при необходимости + `setLockTaskFeatures(NONE)` с **сохранением** прежней маски, `setStatusBarDisabled(true)`, immersive (`WindowInsetsController` ≥30 / `setSystemUiVisibility` 19–29 / `FLAG_FULLSCREEN` 16–18), оверлеи-заглушки; `releaseLockedState()` возвращает фичи и статус-бар **по конфигурации**; перехват `BACK/HOME/APP_SWITCH/MENU`; `onResume`/`onWindowFocusChanged` повторно применяют «жёсткие» настройки (система их сбрасывает); **UNLOCK скрыт по умолчанию**; новый `ACTION_CLOSE_SIM_LOCK` |
| `receiver/SimChangedReceiver.java` | при `LOADED` + **разрешённый** ICCID → `dismissSimLock()` — единственный автоматический выход из SIM-блокировки (кнопки UNLOCK больше нет) |
| `ui/MainActivity.java` | `showLockScreen()`/`hideLockScreen()` — **единый путь через `LockActivity` для всех API** (ветка `<P` с оверлеем убрана; оверлей — только аварийный fallback при неудачном старте) |

**Почему безопасно (по коду, а не «на глаз»):** `setLockTaskFeatures`, `setStatusBarDisabled` и
`setLockTaskPackages` — **общесистемные**, поэтому маска фич **сохраняется до** изменения и
**восстанавливается** при разблокировке (`releaseLockedState`, только при
`!isLockRequiredByConfig()`), статус-бар возвращается в состояние, требуемое `config.lockStatusBar`,
а `ensureOwnPackageInLockTask` **не удаляет** чужие пакеты из whitelist (учитывая, что
`getLockTaskPackages` есть только с **API 26** — ниже список собирается из конфигурации).

**Деградация по API:** 16–20 — lock task недоступен (device owner с 21): immersive + оверлеи +
перехват клавиш; 21–22 — lock task блокирует Home/Recents/шаттер сам, статус-бар — оверлеем;
23–27 — + `setStatusBarDisabled`; 28+ — + `setLockTaskFeatures(NONE)`; 30+ — `WindowInsetsController`.

**Валидация:**

| Проверка | Результат |
|---|---|
| `:app:compileMasterReleaseJavaWithJavac` | ✅ BUILD SUCCESSFUL |
| `:app:testMasterReleaseUnitTest` | ✅ **100/100** (новый `KioskFeaturePolicyTest` — **8**) |
| `:app:lintMasterRelease` | ✅ **0 errors** (новое предупреждение `InlinedApi` для `IMMERSIVE_STICKY` устранено guard'ом API 19) |
| `:app:assembleMasterRelease` (R8 + optimize) | ✅ APK **4.47 МБ**, один `classes.dex` (~3.24 МБ); `Call<` в dex присутствует; `LockActivity`/`MainActivity`/`SimChangedReceiver` сохранили имена; активного `-dontoptimize` в `configuration.txt` нет |
| **Прогон на `RF8N90KMN9J`** (SM-A315F, Android 12/API 31, Device Owner) | ✅ **ПРОЙДЕН** (2026-11-27) — см. ниже |

**Прогон на устройстве (факт, команда из панели `LOCK_DEVICE` → «Разблокировать»):**

| Проверка | Результат |
|---|---|
| Экран блокировки показан | ✅ `mResumedActivity=kz.qurity.mdm.launcher/.ui.LockActivity`, текст «Это устройство (test3) заблокировано администратором.» |
| Lock task активен | ✅ `mLockTaskModeState=LOCKED` (наш код вошёл/остался в COSU сам) |
| **Без недавних** | ✅ кнопки **Home и Recents исчезли** из панели навигации (осталась только Back) |
| **Статус-бар недоступен** | ✅ верх экрана чёрный (скрыт); `input swipe` сверху — шторка **не открылась**, скриншот **байт-в-байт** совпал с предыдущим |
| **Закрыть нельзя** | ✅ `KEYCODE_APP_SWITCH`, `KEYCODE_HOME`, `KEYCODE_BACK` — фокус остаётся на `LockActivity`; кнопки UNLOCK нет |
| Восстановление при разблокировке | ✅ `mLockTaskModeState=NONE`, лаунчер на переднем плане, **статус-бар вернулся**, **Home/Recents снова в навигации** (маска фич восстановлена), `config.lockStatusBar`-состояние корректно |
| Стабильность | ✅ **0 FATAL** в логе; сборка на устройстве — наша (`sha256 43a6b264…`) |

**Важная находка прогона (операционная, не дефект кода).** Клиент **самообновляет сам себя**
с сервера: в конфигурации лаунчер присутствует как «приложение», и `checkAndUpdateApplications()`
переустанавливает APK из панели (`QurityMDM: checkAndUpdateApplications(): app
kz.qurity.mdm.launcher versions match: 5.26 5.26, skipping`). Поэтому:
- локально установленная сборка с тем же `versionName` **может быть перезаписана** серверной
  (наблюдалось один раз, разовым отложенным апдейтом) — перед прогоном **сверять
  `sha256sum` установленного `base.apk`** с собранным;
- `adb install -r` (streamed) на этом устройстве дал расхождение содержимого — использовать
  **`adb install -r --no-streaming`** и подтверждать хэшем;
- для проверки «своей» сборки без панели временно отключалась сеть (`svc wifi/data disable`),
  после прогона состояние связи возвращено (`svc wifi/data enable`, Wi-Fi `Freedom Wi-Fi` validated).

### Фаза 2 — запрет чужим окнам всплывать поверх (реализовано, 2026-11-27, отдельным шагом)

**Что сделано** (отдельным шагом, как и планировалось — §1.4 правил):

| Файл | Изменение |
|---|---|
| `pro/LockScreenPolicy.java` (**новый**) | чистый хелпер `isRestrictionRequired(csv, name)` — «не отменять ограничение, заданное конфигурацией» |
| `ui/LockActivity.java` | `applyWindowCreationRestriction(true/false)` — `DISALLOW_CREATE_WINDOWS` на время блокировки; `@TargetApi(M)`; диагностический лог `blockers attached: …` |
| `pro/ProUtils.java` | `clearTransientWindowRestriction()` — само-восстановление (процесс мог погибнуть на экране блокировки) |
| `ui/MainActivity.java` | вызов само-восстановления в `checkAndStartLauncher()` |
| `app/src/test/.../pro/LockScreenPolicyTest.java` (**новый**) | **7** тестов (итого Android **107/107**) |

**Инварианты (обязательны к сохранению):**

1. Ограничение включается только на **API 23+** и только **device owner**: ниже нет
   `setStatusBarDisabled`, и единственный барьер статус-бара — наш оверлей.
2. Если ограничение задано **конфигурацией** (`configurations.restrictions`), им не управляем вовсе.
3. Снятие — **только своего** (`windowCreationRestrictionApplied`) **плюс** само-восстановление при
   старте лаунчера: иначе ограничение «залипло» бы, если процесс погиб на экране блокировки.
4. **`@TargetApi(M)`, а не литерал имени.** Параметр `addUserRestriction` типизирован `@StringDef`
   (`@UserManager.UserRestrictionKey`), поэтому литерал `"no_create_windows"` даёт lint-**ошибку**
   `WrongConstant`, а платформенная константа без аннотации — предупреждение `InlinedApi`
   (`minSdk 16`). `@TargetApi` с внутренним guard'ом — конвенция проекта
   (`Utils.releaseUserRestrictions`) и снимает оба.

**Прогон на `RF8N90KMN9J` (фаза 2):**

| Проверка | Результат |
|---|---|
| Ограничение применилось | ✅ `dumpsys user` содержит `no_create_windows` (до блокировки — отсутствовало) |
| Lock task | ✅ `LOCKED` |
| Побеги при **включённом** экране | ✅ `APP_SWITCH`/`HOME`/`BACK`/`SWIPE`/`SEARCH` — фокус остаётся `LockActivity` |
| Ограничение снято при разблокировке | ✅ `no_create_windows` исчезло, lock task `NONE`, лаунчер на экране, **статус-бар и Home/Recents вернулись** |
| Стабильность | ✅ 0 FATAL, Device Owner сохранён, на устройстве наша сборка (`sha256 8bcc180e…`) |

**⚑ Находка (эмпирически; лог `blockers attached: statusBar=false, right=false,
windowsRestriction=true`):** `DISALLOW_CREATE_WINDOWS` **блокирует и наши собственные** оверлеи
`BlockingBar`, хотя право `SYSTEM_ALERT_WINDOW` выдано (`appops: allow`). Следствия:
- на **API 23+** это безопасно — барьер держит `setStatusBarDisabled` (DPM), оверлеи лишь 2-й слой;
- на **API 21–22** ограничение **сознательно не включается** — там оверлей единственный барьер.

**⚑ Наблюдение (не дефект, вне scope):** если экран блокировки гаснет по таймауту, Samsung
показывает **системный keyguard** (свайп); текст администратора при этом виден
(`setDeviceOwnerLockScreenInfo`), а использование устройства по-прежнему невозможно (lock task +
PIN/свайп). Вопрос «глушить keyguard через `setKeyguardDisabled`» — отдельное решение владельца.

**Что НЕ менялось:** сервер/контракты (`api-surface.txt`, `03-api-contracts.md`), R8-правила,
новых `Service`/`Worker` нет (§1.1 соблюдено), frontend не затрагивался.

---

## 0.0.97. G9: сертификат переустанавливался при каждой синхронизации — исправлено (2026-11-25)

**Сообщение владельца.** «Сертификат при обновлении конфигурации всегда переписывается.
Сделай, чтобы проверял наличие на клиенте.»

**Причина (по коду).** `SecurityPolicyManager.installCaCertificates` вызывал
`DevicePolicyManager.installCaCert` **безусловно** для каждого приходящего сертификата. Учёт
«уже установлен» вёлся только для **снятия отозванных** (§5a ADR-005), а пропуска установки не
было. Так как `applyAndReport` вызывается на **каждой** синхронизации конфигурации
(`ConfigUpdater.applySecurityPolicies`), каждый проход заново: парсил PEM, ходил в
`system_server` и перезаписывал запись доверенного CA — без эффекта (лог каждый раз
`CA certificate installed: …`).

**Исправление (`SecurityPolicyManager`, только backend-независимая клиентская часть):**

| Что | Как |
|---|---|
| Проверка наличия **на платформе** | `isCaCertTrusted` → `DevicePolicyManager.hasCaCertInstalled(admin, certBuffer)` |
| Почему `hasCaCertInstalled`, а не `getInstalledCaCerts` | `getInstalledCaCerts` отдаёт **DER** (`cert.getEncoded()`) и с нашим PEM-хешем не сверяется; `hasCaCertInstalled` внутри использует **тот же** `getCaCertAlias(certBuffer)`, что и `installCaCert` (проверено по исходникам SDK: `sources/android-35/.../DevicePolicyManager.java`) |
| Уровень API | `hasCaCertInstalled`/`installCaCert` — **API 21** (подтверждено `platforms/android-34/data/api-versions.xml`), внутри метода — явный API-guard (lint `NewApi` анализирует каждый метод отдельно) |
| Чистая логика | `SecurityPolicyManager.shouldInstallCa(hashMatches, trustedOnDevice)` — тестируется без Android (паттерн `FileAccessPolicy`) |
| Пропущенный CA | Всё равно попадает в `installed` + `current` — иначе отчёт занизил бы `caCount` (compliance `CERT_MISSING`), а **отзыв сертификата перестал бы работать** (регрессия дефекта №40) |
| Сбой проверки | `isCaCertTrusted` возвращает `false` → сертификат ставится обычным путём (безопасная деградация: «не смог проверить» ≠ «уже есть») |

**Тесты:** новый `SecurityPolicyManagerTest` (**3**): ставить, если хеш совпал и не доверен;
**не** ставить, если уже доверен (главный инвариант); **не** ставить при несовпадении хеша.

**Проверки:** `:app:assembleMasterRelease` ✅ (R8 + lintVital, APK собран), unit-тесты
**92/92** (было 89 — Android-набор, +3), `:app:lintMasterRelease` — **0 errors** (5 warnings —
предсуществующие: `ApplySharedPref`, `SdCardPath` ×2, `UnusedAttribute` ×2; новых нет).

**Правило внесено в `.clinerules/04-security-mdm.md` §3a.2-бис**, разбор — `adr-005` §5b.

**Выкатка не выполнялась** (нет доступа к проду/Docker в рабочей копии; тестовое устройство
не трогалось). Миграций нет — правка только в APK-конфигурации клиента.

## 0.0.96. Геозоны: выключенная зона срабатывала; действия не доходили до устройства (2026-11-25)

> ⚠️ **Уточнено в §0.0.100 (2026-11-27).** Правки этого раздела закрыли **выбор push-типа**
> и фильтр выключенных зон, но записи в БД (строка `commands`, флаг `devices.locked`)
> делались в `TransactionSynchronization.afterCommit` и **молча откатывались** — проверялись
> тогда только логи и аудит. Полное закрытие (двухфазное исполнение) — в §0.0.100.

**Сообщение владельца.** (1) Оповещение зоны **«Дом»** сработало при статусе **«выключено»**;
(2) в зоне **«NITec»** действия **в аудите отобразились**, но **на устройстве не выполнились**.
(Тестовое устройство, подключённое к adb, — другое; не трогалось.)

### Дефект А — выключенная зона срабатывала

**Причина.** Оценка геозон идёт двумя путями, и они расходились по фильтру `enabled`:

| Путь | Выборка зон | Фильтр `enabled` |
|---|---|---|
| Приём координат (`LocationService.evaluateDevice`) | `findApplicable` → `findByEnabledTrue()` | ✅ есть |
| **Страховочный джоб** (`GeofenceMonitorJob` → `evaluateAll`) | `geofenceService.findAllEntities()` = `findAll()` | ❌ **нет** |

`applyZone()` флаг `enabled` не проверял вовсе, поэтому джоб **каждые 15 минут** оценивал
и выключенную зону — выдавал `GEOFENCE_ENTER/EXIT` (и мог исполнить действия).
Глобальный `alerts.geofence.enabled` соблюдался в обоих путях — значит, дело было именно
в флаге зоны. (В комментарии ADR-007 «действие не выполняется, если зона выключена»
значилось как соблюдённое — но на пути джоба это было **не так**.)

**Исправление (`backend`, 2 файла):**
- `GeofenceService.findAllEntities()` → **`findEnabledEntities()`** (`findByEnabledTrue()`);
- `GeofenceMonitorService.evaluateAll()` использует новый метод;
- `applyZone()` — **явная перепроверка** `enabled` (страховка на обоих путях, независимо
  от того, кто вызвал оценку).

### Дефект Б — действия не доходили до устройства (хотя в аудите «есть»)

**Причина.** `GeofenceActionExecutor.sendCommand()` создавал `Command`, но на устройство
публиковал **всегда один и тот же push `configUpdated`** (`publishConfigUpdated`), минуя
маппинг `DeviceService.toPushMessage`. Поэтому:
- `REBOOT`/`WIPE_DEVICE`/`RESET_PASSWORD` — до устройства не доходили (нужны одноимённые
  `messageType`, а приходил `configUpdated`);
- `CLEAR_APP_DATA`, `ENABLE_KIOSK_MODE`, `DISABLE_KIOSK_MODE` — **вообще не имеют
  push-маппинга** (класс `DeviceServicePushMappingTest`), то есть не исполняются клиентом;
- в аудит при этом писалось `result=applied` (MQTT-публикация «прошла»), потому что executor
  трактовал успех публикации `configUpdated` как выполнение действия.

Работали по факту только действия, выражаемые флагом/конфигом: `LOCK_SCREEN`/`UNLOCK_SCREEN`
(флаг `devices.locked` → `serverConfig.lock`), `ASSIGN_CONFIGURATION`, `SEND_PUSH`.

**Исправление (`backend`):**
- `DeviceService.sendCommandToDevice(deviceId, type, params, ttlMinutes)` — **общий путь**
  доставки, возвращает `Delivery` (`PUBLISHED` / `QUEUED_FOR_POLLING` / `UNSUPPORTED`);
  побочный эффект lock/unlock перенесён сюда (единая точка); старый 3-аргументный метод
  сохранён как делегат (совместимость с `RemoteSessionService`);
- `GeofenceActionExecutor.sendCommand()` переведён на этот путь (TTL 30 мин), результат
  мапится честно: `PUBLISHED → applied`, `QUEUED_FOR_POLLING → pending`, `UNSUPPORTED → failed`;
  удалён мёртвый `publishConfigUpdated` для команд (lock по-прежнему идёт через тип `LOCK_DEVICE`);
- фронт: `utils/audit.ts` — метки `result`/`trigger`/`actionType` и человекочитаемые значения
  результатов (`применено`, `ожидает устройство`, `ошибка`, …).

### Тесты и проверки

- **Новый** `GeofenceActionExecutorTest` (7): команда идёт реальным типом (`REBOOT`, `ENABLE_KIOSK_MODE`),
  `UNSUPPORTED → failed`, опасное без флага → `skipped`, фильтр по триггеру, lock с причиной, неизвестное устройство.
- `GeofenceMonitorServiceTest` (+2): выключенная зона не срабатывает; `evaluateAll` не берёт выключенные.
- Backend: `compileJava`/`compileTestJava` ✅, **полный прогон 406 тестов — 0 ошибок**.
- Frontend: `typecheck:all` ✅, `lint` ✅.

**Выкатка не выполнялась** (в рабочей копии нет доступа к проду/Docker; команды выкатки —
владельцу). Изменения аддитивные, миграций нет.

## 0.0.95. Просроченный JWT: «администратор не получает уведомление о перелогине» — исправлено (2026-11-25)

**Симптом.** При истёкшем access-токене панель «тихо» перестаёт грузить данные: администратор
не получает уведомления о необходимости перелогиниться.

**Диагностика (по коду и логам прода, не «на глаз»).**

| # | Дефект | Где |
|---|---|---|
| 1 | Просроченный токен давал **500** (не 401): `extractUsername` без `try/catch` → `ExpiredJwtException` → `/error` | `security/JwtAuthenticationFilter` |
| 2 | Нет `AuthenticationEntryPoint`/`AccessDeniedHandler`: аноним получал **403** (default), формат тела не единый | `security/SecurityConfig` |
| 3 | Редирект на `/login` был **закомментирован**, `user` не чистился, React-state не обновлялся | `frontend/src/api/client.ts` |
| 4 | SSE вечно ретраил `POST /api/events/ticket` протухшим токеном → 500 каждые ~15 с | `frontend/src/api/events.ts` |
| 5 | Refresh-токенов не было (срок JWT 24 ч) | — |

**Исправление (вариант Б: 401/403 + refresh-токены).**

**Backend.**
- `JwtAuthenticationFilter` — разбор токена под `try/catch (ExpiredJwtException | JwtException)`;
  исключение **не** доходит до `/error`; причина пишется в атрибут `qmdm.auth.reason` (`expired`/`invalid`).
- **NEW** `security/JsonAuthenticationEntryPoint` (401 + `{"message","status"}`, `WWW-Authenticate: Bearer`,
  `no-store`) и `security/JsonAccessDeniedHandler` (403, единый формат) — подключены в
  `SecurityConfig.exceptionHandling(...)`.
- **NEW** refresh-механизм: миграция **V35** (`refresh_tokens`: только SHA-256 хеша, ротация, отзыв,
  `replaced_by_id`, TTL 30 дней), `model/RefreshToken`, `repository/RefreshTokenRepository`,
  `service/auth/RefreshTokenService` (SecureRandom, constant-time, **детект повторного использования →
  отзыв всей цепочки**), `job/RefreshTokenRetentionJob` (06:00 UTC).
- `AuthService` — `login` выдаёт пару; **новые** `refresh` (ротация) и `logout` (отзыв); аудит
  `AUTH_REFRESH` / `AUTH_LOGOUT` / `AUTH_TOKEN_REUSE` (без значений токенов).
- `AuthController` — **новые** `POST /api/auth/refresh`, `POST /api/auth/logout`; убрана утечка деталей из 500 при логине.
- Сроки: access `QMDM_JWT_EXPIRATION` (15 мин), refresh `QMDM_JWT_REFRESH_EXPIRATION` (30 дней).

**Frontend.**
- **NEW** `api/tokens.ts` — хранение пары токенов, `refreshSession()` **single-flight** (параллельные 401
  не запускают несколько ротаций; refresh идёт `axios` напрямую — без рекурсии).
- `api/client.ts` — при `401`: продление + повтор запроса; если не удалось — событие «сессия истекла»
  (не «тихое» удаление токена). **`403` сессию не завершает**.
- `AuthContext`/`auth.ts` — `sessionExpired()` (уведомление + `/login`), `logout()` вызывает
  `POST /api/auth/logout`, хранение `refreshToken`.
- `api/events.ts` — при 401 в `fetchTicket` продление; при неудаче `SessionExpiredError`
  **прекращает** бесконечный ретрай.

**Проверки:** backend **397/397** (+16: JWT-фильтр 5, entrypoint 3, refresh 8); Contract Guard —
снимок перегенерирован (**дифф: только +2 маршрута**, удалений нет); `typecheck:all` ✅, `lint` ✅
(0 ошибок), `build` ✅ (46.8 с).

**Дополнено 2026-11-25 (тот же день):** срок хранения refresh-токенов выведен в раздел
«Хранение данных» — по плану (§15) ключ `retention.refresh.token.days` не должен быть «сиротой»
(8 соседних сроков редактируются в UI). Изменены 4 файла: `RetentionSettingsDto`,
`RetentionSettingsService`, `types/index.ts`, `RetentionSettingsForm.tsx`. Точечная выкатка
(`temp/authrefreshdeploy/apply_retention.sh`, только 4 файла): **`MD5_ALL_OK (4)`**, `bake exit=0`,
backend healthy, **Flyway остался v35** (миграций нет). Прод-проверка: в классе
`RetentionSettingsDto` есть `refreshTokenDays` (4) и `getRefreshTokenDays` (1), в бандле —
подпись поля и ключ (по 1). Тесты **397/397**, `typecheck`/`lint` ✅.

**Выкатка (ВЫПОЛНЕНО 2026-11-25, прод `hmdm.qrity.kz`).** Скрипты — `temp/authrefreshdeploy/`
(`local_manifest.py`, `prod_manifest.sh`, `diff.py`, `stage.py`, `apply.sh`, `e2e.sh`,
`verify_artifacts.sh`).

| Шаг | Результат |
|---|---|
| Дифф | **CHANGED=13, ONLY_LOCAL=13, ONLY_PROD=0** (26 файлов) |
| MD5 | **MD5_ALL_OK (26 files)** |
| Бэкап / теги | `/home/hmdm/authrefresh_backup_161324`; `qmdm-backend:pre_auth_20261125_161324`, `qmdm-frontend:pre_auth_20261125_161324` |
| **Патч `application.yml`** | точечно, идемпотентно: `expiration` 86400000 → `${QMDM_JWT_EXPIRATION:900000}`, добавлен `refresh-expiration: ${QMDM_JWT_REFRESH_EXPIRATION:2592000000}` (файл **не перезаписывался** — inline-секреты, общий сервер) |
| Сборка | `buildx bake --allow=network.host` → **bake exit=0** (backend jar 753 с, frontend vite 1m25s) |
| Пересоздание | `up -d --no-deps backend frontend` — только qmdm |
| Health | backend **healthy ~50 с**, `/actuator/health` = **UP** |
| **Flyway** | `Successfully applied 1 migration … now at version **v35**`; таблица `refresh_tokens` создана (колонки + 4 индекса, `uq_refresh_tokens_hash` UNIQUE) |

**Прод-верификация (E2E, HTTPS + внутри контейнера):**

| Проверка | Результат |
|---|---|
| аноним `/api/devices`, `/api/geofences`, `/api/audit`, `/api/device-logs/levels` | **401** + `{"message":"Требуется авторизация","status":"error"}` (было 403) |
| мусорный `Bearer` | **401** `«Сессия недействительна, войдите заново»` |
| `POST /api/auth/refresh` (мусор) | **401** `«Сессия истекла, войдите заново»` — **не 500** (главный дефект закрыт) |
| `POST /api/auth/logout` (мусор) | **204** (идемпотентно) |
| `/actuator/health` | **200** |
| Артефакты в `app.jar` | **8** классов (`RefreshTokenService` + вложенные, `JsonAuthenticationEntryPoint`, `RefreshToken`, `RefreshTokenRepository`, `RefreshTokenRetentionJob`) |
| Бандл frontend | `api/auth/refresh`, `api/auth/logout`, `sessionExpired` — по **1** совпадению |
| **Соседние сайты** | `quirty-helpdesk-web/api/db` Up 4 days, `qurity-web` Up 4 days (healthy) — **не тронуты** |

**Откат:**
```bash
cd /home/hmdm/qmdm
sudo docker tag qmdm-backend:pre_auth_20261125_161324  qmdm-backend:latest
sudo docker tag qmdm-frontend:pre_auth_20261125_161324 qmdm-frontend:latest
cp -rp /home/hmdm/authrefresh_backup_20261125_161324/. .
cp -p /home/hmdm/authrefresh_backup_20261125_161324/application.yml.bak backend/src/main/resources/application.yml
sudo docker compose up -d --no-deps backend frontend
```
> ⚠️ Откат кода **не** откатывает V35 (аддитивная таблица) — старый код её игнорирует.
> ⚠️ Изменение кодов `403`→`401` для анонима — **контракт**: внешние проверки, ожидавшие 403, обновить.

> ⚠️ **Ожидаемый однократный эффект выкатки.** У уже открытых вкладок панели в `localStorage`
> **нет** refresh-токена (его там никогда не было — панель работала до появления механизма).
> При первом `401` (просроченный access) продление вернёт «нет токена» → панель покажет
> уведомление и уведёт на `/login`. После **одного** входа refresh-токен появится, и далее
> продление будет прозрачным. Это не дефект, а следствие смены схемы сессии.
>
> ⚠️ **Что осталось за рамками (честно).** Полный round-trip «login → refresh → ротация» на
> проде **не выполнялся**: пароль боевого `admin` отличается от dev-дефолта
> (`DataInitializer`), а подбор/использование чужой учётной записи правилами безопасности
> запрещён (`04-security-mdm.md` §1, §3.2). Логика ротации/отзыва/детекта повторного
> использования покрыта **8 юнит-тестами** (`RefreshTokenServiceTest`), а прод-пути `401`
> подтверждены E2E (аноним/мусорный токен/refresh с мусором). При первом входе администратора
> стоит убедиться глазами, что панель продлевает сессию без разлогина.

### Modern Web Guidance

Не применялось: изменения — сетевая/сессионная логика и TypeScript без нового UI (диалогов, таблиц,
анимаций нет), поэтому вызов скилла не требовался.

## 0.0.94. Дефект №43: геозона не сохранялась (400 на `PUT /api/geofences/{id}`) — исправлено и выкачено (2026-11-25)

**Симптом (прод).** При сохранении зоны (`NITec`) панель получала `400 Bad Request`:
`{"message":"Could not deserialize string to java type: java.util.List<com.qmdm.dto.geofence.GeofenceAction>","status":"error"}`.

**Причина (доказана по исходникам, не «на глаз»).** Список действий хранится в JSONB-колонке
`geofences.actions`, а Hibernate для JSONB при **dirty-check** вызывает
`FormatMapperBasedJavaType.deepCopy(value)` = `fromString(toString(value))` — то есть
**сериализует и тут же десериализует** значение штатным
`JacksonJsonFormatMapper` (`new ObjectMapper().findAndRegisterModules()`, у которого
`FAIL_ON_UNKNOWN_PROPERTIES = true`; он же и оборачивает сбой в текст
`"Could not deserialize string to java type: " + type`).

Диспропорцию создавал **рукописный геттер** `isActive()` в `GeofenceAction` под Lombok `@Data`:
Jackson видел его как **производное свойство `active`** (без поля и сеттера). Свойство
записывалось в JSON, но прочитать обратно его нельзя → round-trip рвался → 400.

| Деталь | Наблюдение |
|---|---|
| В БД `actions` | **NULL** (даже после попытки) — транзакция откатывалась |
| `points` (`List<GeofencePoint>`) | работал всегда — у `GeofencePoint` **нет** производных геттеров |
| Прочие JSONB-элементы | `DeviceFileListing.FileEntry` — тоже чистый, потому не падал |
| Ловится ли тестами DTO | **Нет**: MVC-конвертер лоялен (`FAIL_ON_UNKNOWN_PROPERTIES=false`), строг только путь Hibernate |

**Исправление (2 файла, `backend`):**

| Файл | Что |
|---|---|
| `dto/geofence/GeofenceAction.java` | `isActive()` помечен `@JsonIgnore` (производное свойство больше не утекает в JSONB); класс — `@JsonIgnoreProperties(ignoreUnknown = true)` (устойчивость к «чужим» полям в уже сохранённом JSON) |
| `test/.../GeofenceActionJsonTest.java` (**новый**) | **4** регрессионных теста **строгим** `ObjectMapper` (как у Hibernate): сериализация без `active`, strict round-trip, чтение legacy-JSON со `active`, бизнес-метод `isActive()` не сломан |

**Проверка локально:** `compileJava`/`compileTestJava` OK; полный прогон **381/381** (было 377;
+4 новых). Геозонный набор: policy 11 + evaluator 14 + новый JSON 4.

**Выкатка на прод (фикс):** точечная, **только backend** (frontend не менялся, миграций нет) —
`temp/g5deploy/apply_fix.sh` (`MD5_ALL_OK (2 files)`, `bake exit=0`, healthy, Flyway остался
на v34, 0 ошибок). Safety-тег для отката: `qmdm-backend:pre_g5fix_<STAMP>`,
бэкап `/home/hmdm/g5fix_backup_<STAMP>`.

**Правило на будущее (внесено в `02-server-backend.md` §6a.2):** у DTO/JPA-типа, персистимого как
**JSONB**, не должно быть производных getter-свойств (геттер без поля/сеттера) — Jackson их пишет,
но не читает обратно, и `deepCopy()` Hibernate это ловит. Помечать `@JsonIgnore` +
`@JsonIgnoreProperties(ignoreUnknown = true)` на классе.

## 0.0.93. Выкатка на прод: G5 (действия геозон) + журнал аудита (2026-11-25)

**Выкачено на прод `hmdm.qrity.kz`** совместно: **G5** (§0.0.92) + **человекочитаемый журнал
аудита** (§0.0.91). Скрипты — `temp/g5deploy/` (`local_manifest.py`, `prod_manifest.sh`, `diff.py`,
`stage.py`, `apply.sh`, `verify_bundle.sh`).

### Ход выкатки (фактические выводы)

| Шаг | Результат |
|---|---|
| Предпроверка | прод на **V33**, healthy, колонок `actions` не было |
| Дифф | **CHANGED=15, ONLY_LOCAL=8, ONLY_PROD=0** (ровно 23 ожидаемых файла) |
| MD5 | **MD5_ALL_OK (23 files)** |
| Safety-теги | `qmdm-backend:pre_g5_20261125_091030`, `qmdm-frontend:pre_g5_20261125_091030` |
| Бэкап | `/home/hmdm/g5_backup_20261125_091030` (15 файлов) |
| Сборка | `buildx bake --allow=network.host` → **bake exit=0** (backend jar 13m 26s, frontend vite 1m 10s; load сервера до ~10 из-за сборки) |
| Пересоздание | `up -d --no-deps backend frontend` — только qmdm (соседние сайты не тронуты) |
| Health | backend **healthy за ~50 с**, `/actuator/health` = **UP** (db/rabbit/redis все UP) |
| **Flyway** | `Migrating schema "public" to version "34 - geofence actions"` → **`now at version v34`** |
| Ошибки старта | **нет** (grep ловил только INFO-строки с «error» в именах бинов) |

### Прод-верификация

- **БД:** `geofences.actions` (jsonb), `geofences.allow_dangerous_actions` (bool, NOT NULL DEFAULT false),
  `geofence_device_state.pending_inside_count` (int NOT NULL DEFAULT 0), `last_action_at` (timestamp) — все на месте.
- **Обратная совместимость:** 2 существующие зоны живут с `actions = NULL` (трактуется как «действий нет»);
  журнал оповещений (20 записей) не тронут.
- **Безопасность:** `/api/geofences` и `/api/audit` без токена → **403** (не расширены наружу).
- **Образ backend:** классы `GeofenceActionPolicy|Executor|Action` в `app.jar` — **5 совпадений**.
- **Бандл frontend:** все **8/8** маркеров новых строк найдены (`Назначить конфигурацию`,
  `Разрешить опасные действия`, `Правила`, `Удалённое управление`, `Удалённая поддержка`,
  `Артефакт`, `Сертификат`, `Детали`).

### Откат (при необходимости)

```bash
cd /home/hmdm/qmdm
sudo docker tag qmdm-backend:pre_g5_20261125_091030  qmdm-backend:latest
sudo docker tag qmdm-frontend:pre_g5_20261125_091030 qmdm-frontend:latest
cp -rp /home/hmdm/g5_backup_20261125_091030/. .
sudo docker compose up -d --no-deps backend frontend
```

> ⚠️ **Откат кода НЕ откатывает миграцию V34.** Схема аддитивная (новые колонки с безопасными
> дефолтами), старый код их просто игнорирует — откат безопасен без обратной миграции.

### Осталось (при желании)

- Прогон на тестовом устройстве `RF8N90KMN9J` (спуфинг координат → срабатывание действия) —
  серверная часть проверена на проде; поведение планшета — отдельный шаг.

## 0.0.92. G5 — действия при входе/выходе из геозоны (2026-11-24)

**Задача (владелец):** при входе/выходе из геозоны применять действие (другая конфигурация,
команда, блокировка экрана и т.д.). Реализовано по плану `plan-geofence-actions.md`,
политика опасных действий — **«компромисс»** (ADMIN + флаг зоны + гистерезис + аудит).

### Что сделано

| Слой | Артефакт |
|---|---|
| БД | Миграция **V34** (`geofences.actions` JSONB, `geofences.allow_dangerous_actions`, `geofence_device_state.pending_inside_count`, `last_action_at`) |
| Модель | `model/Geofence` (`actions`, `allowDangerousActions`), `model/GeofenceDeviceState` (+2 поля) |
| DTO | `dto/geofence/GeofenceAction` (**новый**), `GeofenceDto` (+`actions`, `allowDangerousActions`) |
| Политика | `service/geofence/GeofenceActionPolicy` (**новый**, чистые функции: classify/canStore/canExecute) |
| Исполнитель | `service/geofence/GeofenceActionExecutor` (**новый**, `afterCommit`, идемпотентность, аудит) |
| Монитор | `GeofenceMonitorService` — подтверждение N=2 точками, cooldown 5 мин, вызов исполнителя; зоны без действий — прежнее поведение |
| Сервис | `GeofenceService` — валидация/нормализация действий, `ROLE_ADMIN`+флаг (403/400) |
| Аудит | `AuditService.ACTION_GEOFENCE_ACTION = "GEOFENCE_ACTION"` |
| Панель | `components/geofence/GeofenceActionsEditor.tsx` (**новый**), `utils/geofenceActions.ts`, `GeofenceFormModal` (+`isAdmin`, секция действий), `pages/Geofences.tsx` (колонка «Правила»), `types/index.ts` |
| Тесты | `GeofenceActionPolicyTest` (**11**, новый); `GeofenceMonitorServiceTest` (11, обновлён) |

### Ключевые решения

1. **Действия — JSONB `geofences.actions`** (по образцу `points`): ≤ 10 действий, всегда читаются
   с зоной, без join/N+1.
2. **Опасные действия** (`LOCK_SCREEN`, `WIPE/REBOOT/RESET_PASSWORD/LOCK_DEVICE/CLEAR_APP_DATA`,
   `ASSIGN_CONFIGURATION` на конфиг с `newServerUrl`) — только при `ROLE_ADMIN` **и** флаге зоны
   `allowDangerousActions`; перепроверка при **исполнении** (`canExecute`), иначе `result=skipped`.
   Так «автоматизм» становится **явно сохранённой политикой**, а не выполнением «сами собой»
   (`04-security-mdm.md` §3.2).
3. **Антидребезг:** алерт — на одной точке (как было), действие — после **2** подряд точек на
   новой стороне + **cooldown 5 мин** (защита от дрейфа GPS на границе).
4. **Исполнение после коммита** (`TransactionSynchronization.afterCommit`), иначе команда ушла бы
   при откате.
5. **TTL 30 мин** для команд-действий (устройство может быть offline; панельные — 5 мин).
6. **Клиент не меняется** — действия транслируются в уже поддерживаемые push-типы → без нового APK.

### Проверки

`compileJava` ✅, тесты geofence **36/36** (policy 11 + evaluator 14 + monitor 11) ✅,
frontend `typecheck:all` ✅ (0 ошибок), `lint` ✅ (0 проблем).
Разбор решений — `memory-bank/adr-007-geofence-actions.md`.

## 0.0.91. Журнал аудита: человекочитаемые объекты и детали (2026-11-24)

**Задача (владелец):** в журнале аудита вместо ID показывать имя/описание, понятное человеку.

**Что было.** Колонка «ID» показывала сырой `entityId` (UUID/deviceId), «Детали» — сырой
`JSON.stringify(details)`. При этом в `details.name`/`details.username` уже писались
большинством CREATE/UPDATE-точек, но панель их не использовала, а DELETE ряда сущностей
писали `details = null`.

**Что сделано.**
| Слой | Изменение |
|---|---|
| Backend | **DELETE-точки дополнены именем** (имя берётся ДО удаления): `ConfigurationController`, `GroupController`, `ApplicationController`, `GeofenceController`. Остальные (device/user/certificate/artifact) имя уже писали |
| Frontend | Новый **`utils/audit.ts`** (чистые функции, без сети): `entityLabel`, `auditObjectName`, `auditDetailRows`, `shortId`, `isDangerousAction`; метки полей `details` |
| Frontend | `pages/Audit.tsx`: колонка **«ID» → «Объект»** (имя + тип + короткий id), «Детали» — пары «метка: значение» вместо JSON; справочники id→имя для `groupId`/`configurationId`/`applicationId`; бейдж «опасная»; метки `REMOTE_SESSION`/`REMOTE_SUPPORT`/`ARTIFACT`/`CERTIFICATE`; фильтр типов дополнен |
| Документация | `.clinerules/03-api-contracts.md` §4.4a — правило человекочитаемости + обновлённая таблица точек записи |

**Почему имя из снимка `details`, а не из БД.** Запись аудита переживает объект (удалён/переименован),
поэтому имя в `details` — корректное **на момент события**; плюс это убирает N+1-запросы при
отображении журнала (`04-security-mdm.md` §7: событие должно быть восстановимо). Справочники
id→имя применяются только для **ссылок внутри** `details` (группа/конфигурация/приложение).

**Проверки:** frontend `typecheck:all` ✅ (0 ошибок), `lint` ✅ (0 проблем), backend `compileJava` ✅.

## 0.0.90. План: действия при входе/выходе из геозоны — согласован, реализация отложена (2026-11-24)

**Задача (владелец):** при входе/выходе из геозоны применять действие (другая конфигурация,
команда, блокировка экрана и т.д.). План согласован, **не реализован** — ожидает отдельного запуска.

**Сохранён документ:** **`memory-bank/plan-geofence-actions.md`** (контекст «as-is», риски,
решения, модель данных, изменения по слоям, этапы, чек-листы).

**Решение владельца (политика опасных действий — «компромисс»):** опасные действия
(`WIPE_DEVICE`, `REBOOT`, `RESET_PASSWORD`, `LOCK_DEVICE`, `CLEAR_APP_DATA`) разрешены
**только** при одновременном соблюдении: `ROLE_ADMIN` (проверка и при сохранении, и при исполнении)
+ флаг зоны `allowDangerousActions` (default `false`) + гистерезис/подтверждение N точками
+ cooldown/идемпотентность + аудит.

**Ключевые факты плана:** действия — JSONB-колонка `geofences.actions` (по образцу существующей
`points`); миграция **V35**; классификация SAFE/DANGEROUS — чистая функция `GeofenceActionPolicy`;
исполнение — `GeofenceActionExecutor` в `afterCommit`; **Android-клиент изменений НЕ требует**
(действия транслируются в уже поддерживаемые push-типы) → выкатка без нового APK.

## 0.0.89. План: Bluetooth allowlist — согласован, реализация отложена (2026-11-24)

**Задача (владелец):** при включённом Bluetooth разрешить подключение **только** к устройствам
из списка. План согласован, но **не реализован** — к нему возвращаемся позже (владелец работает
над вторым планом).

**Сохранён документ:** **`memory-bank/plan-bluetooth-allowlist.md`** (полный план: контекст,
платформенные факты, решения, изменения по слоям, этапы, риски, чек-листы).

**Ключевое платформенное ограничение (проверено `javap` по `android.jar` 28/31/34/36/37 + AOSP-сорцы):**
- Публичного API «список разрешённых Bluetooth-устройств» в Android **нет** (`DevicePolicyManager`
  даёт только `setBluetoothContactSharingDisabled`; `BluetoothDevicePolicy`/`setPermittedBluetoothDevices`
  отсутствуют даже в android-36/37).
- `UserManager.DISALLOW_CONFIG_BLUETOOTH` (`no_config_bluetooth`) — **не** запрещает включение
  Bluetooth, но запрещает **сопряжение/забывание через Настройки**; публичен, ставится Device Owner'ом.
- `createBond()` — public, `removeBond()` — **скрытый** (снять сопряжение публично нельзя).

**Решения владельца:** двухслойный подход (предсопряжение `createBond` + `DISALLOW_CONFIG_BLUETOOTH`),
хранение в **TEXT-колонке** `configurations.bluetooth_allowed_devices`, **фаза 2 — compliance**
(код `BLUETOOTH_UNEXPECTED_DEVICE`). Миграция — **V34**.

## 0.0.86. QR-развёртывание: разбор ошибки на Redmi Go (2026-11-23)
## 0.0.87. G13 — аналитика таймсерий устройств (2026-11-23)

**Задача (владелец):** «G13 — аналитика таймсерий, потом выкатка на прод».

**Уточнение по нумерации.** В `competitive-analysis.md` §3 пункт **G13** — «версионирование API
`/v1`» (закрыто иначе: **B5′/ADR-003** — фиксация формы контракта вместо дублирования путей).
В `activeContext.md`/`progress.md` под **G13** понимается **«аналитика таймсерий устройств»** —
реализовано именно это.

### Что сделано

| Слой | Артефакт |
|---|---|
| API | `GET /api/stats/timeseries?range=24h\|7d\|30d\|90d` (+ `@PreAuthorize stats:read`); в `StatsController` |
| DTO | `dto/stats/TimeseriesResponseDto` (+ вложенный `Totals`), `dto/stats/TimeseriesPointDto` |
| Сервис | `service/TimeseriesService` — бакетирование, непрерывный ряд, итоги, откат неизвестного диапазона к `7d` |
| Репозитории | native-агрегаты `countLogsByBucket` (`device_log`), `countCommandsByBucket` (`commands`, всего+FAILED), `countEnrollmentsByBucket` (`devices`) — `date_trunc` + `to_char`, **новых миграций и индексов не требуется** (используются существующие `idx_dlog_received_at`, `idx_commands_created_at`) |
| Панель | страница `pages/Analytics.tsx` (4 итоговые карточки + ряд), `components/charts/ActivityTimeseriesChart` (2 оси: логи на порядок больше прочих метрик), `api/stats.ts` → `useTimeseries(range)`, типы в `types/index.ts`, маршрут `/analytics`, пункт меню «Аналитика» |
| SSE | инвалидация `['timeseries']` на `device.updated`/`command.status`; **по `log.created` намеренно нет** — логи идут постоянно, был бы «шторм» перезапросов |
| Тесты | `TimeseriesServiceTest` (**7**): непрерывность, число бакетов по диапазонам, нулевое заполнение, маппинг+итоги, откат диапазона, исключительная верхняя граница |

### Проектные решения (почему так)

1. **Только «стеночные» колонки.** Источники — `device_log.received_at`, `commands.created_at`,
   `devices.enrolled_at` (все `TIMESTAMP WITHOUT TIME ZONE`). `device_locations.received_at` и
   `device_detailed_info.ts` — `TIMESTAMPTZ`; их бакетирование требовало бы знания зоны и
   размыло бы инвариант §1.4 (`03-api-contracts.md`). Поэтому метрики «локации»/«заряд» в ряд
   **не вошли** — это осознанное сужение, а не пропуск.
2. **Агрегация в SQL, а не в Java.** Парк может быть большим; выборка сырых строк в приложение
   была бы O(N). Три фиксированных агрегата на запрос.
3. **Ряд непрерывный (пустые бакеты = 0).** Иначе разрыв в активности выглядел бы как
   непрерывная работа — смысловая ошибка, невидимая визуально.
4. **`to_char(...)` вместо типизации `timestamp` в DTO-бин** — устраняет зависимость от того,
   как драйвер отображает `timestamp` при нестандартной сессионной зоне.

**Проверки:** `compileJava` ✅, `gradlew test` — **362 теста, 0 падений** (после перегенерации снимка),
frontend `tsc` ✅ `EXIT=0`, `eslint` ✅ `EXIT=0`, Contract Guard — снимок обновлён (**только добавление**
`GET /api/stats/timeseries`).

### Выкатка на прод (2026-11-24) — ✅ ВЫПОЛНЕНО И ПРОВЕРЕНО

Выполнено совместно с **QR-фиксом** и **G7** (решение владельца), по принятому в проекте порядку
(`temp/g13deploy/`: `local_manifest.py`+`diff.py` → md5-дифф локального и прод-дерева → `stage.py`
→ `upload.py` → `apply.sh` через `nohup`/`finish.sh`).

| Проверка | Результат |
|---|---|
| Diff локального vs прод | changed=22, only_local=14, **only_prod=0** (прод-дерево — подмножество; откатов нет) |
| Staging / md5 | **37 файлов**, `MD5_ALL_OK` |
| Safety-теги отката | `qmdm-backend:pre_g13_20261124_080051`, `qmdm-frontend:pre_g13_20261124_080051` |
| Бэкап | `/home/hmdm/g13_backup_20261124_080051` (23 файла) |
| Сборка образов | backend `BUILD SUCCESSFUL in 10m 3s`; frontend `✓ built in 4m 46s`; `bake exit=0` |
| Контейнеры | backend **healthy**, frontend up; Flyway без новых миграций (V33) |
| Классы в образе | `TimeseriesService`, `TimeseriesResponseDto`, `MdmMetrics`, `MetricsAccessFilter`; `BOOT-INF/lib/micrometer-registry-prometheus-1.13.13.jar` |
| **G13 (7d)** | `range=7d interval=DAY from=2026-11-18 to=2026-11-24`, реальные данные (logs **4096**, commands 3, enrollments 1) |
| **G13 (24h)** | `interval=HOUR from=2026-11-23 09:00 to=2026-11-24 08:00` (24 точки) |
| **G13 (42y)** | откат к `7d` — как задумано |
| **QR-фикс** | payload несёт `kz.qurity.mdm.DEVICE_ID=test4`, `BASE_URL=https://hmdm.qrity.kz`, компонент **`kz.qurity.mdm.launcher.AdminReceiver`** (устаревший `com.hmdm.*` отброшен), APK-ссылка + checksum |

**Не «0» технические детали, которые были проверены, а не приняты на веру:**
`io/micrometer` в `app.jar` грепом не находится, потому что зависимость лежит **вложенным jar**
в `BOOT-INF/lib` (проверено `unzip -l | grep micrometer`); страница «Аналитика» собирается в **единый**
`index-*.js` (кода нет в отдельном чанке), проверено грепом строки в бандле.

**Ошибка в логе (не дефект выкатки):** `ExpiredJwtException: JWT expired at 2026-11-20` — пришёл
запрос со старым токеном (клиент не перелогинился). Ожидаемое поведение.




## 0.0.88. QR: «Не удалось настроить устройство» — component name без слэша (дефект №42)

**Дата:** 2026-11-24. **Найдено:** при установке по QR на заводском сбросе рабочего телефона.

**Симптом.** Сканер QR пишет общее «Не удалось настроить устройство» **до** обращения к серверу —
в логах backend нет ни одного запроса `/rest/public/sync/configuration/**`.

**Причина (доказана по AOSP).** `DeviceQrController` отдавал
`PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME = kz.qurity.mdm.launcher.AdminReceiver` —
«голое» имя класса **без слэша** — и не отдавал `PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME`.
Мастер настройки разбирает компонент через `StoreUtils.stringToComponentName`
(AOSP `ManagedProvisioning/common/StoreUtils.java`):

```java
int sep = str.indexOf('/');
if (sep < 0 || (sep+1) >= str.length()) {
    return null;                       // ← без '/' → null
}
```

затем `ProvisioningParams.validateFields()`:
`checkArgument(deviceAdminPackageName != null || deviceAdminComponentName != null)` → **оба null
⇒ IllegalArgumentException** ⇒ общая ошибка мастера. Эталон Google (`android-testdpc`) отдаёт
плоскую форму: `com.afwsamples.testdpc/com.afwsamples.testdpc.DeviceAdminReceiver`.

**Исправление.** `resolveComponentName` всегда возвращает `package/class`; добавлен
`flattenComponent(...)` (нормализация `pkg.Class` / `pkg/pkg.Class` / `pkg/.Class`); в payload
добавлен страховочный `PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME` (AOSP предпочитает компонент,
если заданы оба). Тесты `DeviceQrControllerTest` **5 → 9**.

**Что проверено и НЕ является причиной** (чтобы не чинить лишнее): checksum совпадает с подписью
APK; padding в checksum не нужен (`Base64.decode(str, URL_SAFE)`: «padding … considered optional»);
APK отдаётся (200, `application/vnd.android.package-archive`, 8.8 МБ, v5.25); TLS валиден
(Sectigo, `Verify return code: 0`); receiver в APK присутствует с нужными intent-filter;
устройство `test4` есть в БД.

**Выкатка на прод (2026-11-24) — ✅ ВЫПОЛНЕНО И ПРОВЕРЕНО.**

| Проверка | Результат |
|---|---|
| Файлы | 2 (контроллер + тест), `MD5_ALL_OK` |
| Бэкап / safety-тег | `/home/hmdm/qr42_backup_20261124_120837`, `qmdm-backend:pre_qr42_20261124_120959` |
| Сборка | `BUILD SUCCESSFUL in 13m 22s`, `bake exit=0`, `HEALTHY after 80s` |
| Ссылка на постоянный `--allow=network.host` | сборку запускать **только** через `docker compose build --print` + `docker buildx bake --allow=network.host` (простой `compose build` даёт `bake exit=1`) |
| Backend | healthy, `Started QmdmApplication in 26.82s`, **0 ошибок**, Flyway V33 |
| **Payload QR (прод)** | `COMPONENT_NAME = kz.qurity.mdm.launcher/kz.qurity.mdm.launcher.AdminReceiver` (со слэшем), `PACKAGE_NAME = kz.qurity.mdm.launcher` |
| Соседи | helpdesk/qurity-web **не перезапускались** (Up 3 days) |
| G7/G13 не сломаны | `MetricsAccessFilter` в фильтрах; `factored` таблицы на месте |

**Дальше (на стороне устройства):** повторно отсканировать QR. Устройство `test4` уже есть в БД
(PENDING) — enrollment должен пройти. Если понадобится другой номер — создать запись устройства
в панели заранее (условие №1 из §6.3).


---



**Жалоба владельца.** Развёртывание по QR на **Redmi Go** выдаёт ошибку; IMEI был задан **в конфигурации**.

**Что проверено (прод `hmdm.qrity.kz`, read-only).** Устройства в БД: `test2`, `test3`, `test4`
(config `bd0c3022…`/`00000000-…-01`); приложение `kz.qurity.mdm.launcher` (apk_url + checksum
`yKLpvM9Z…`, версия 5.25); APK по ссылке отдаёт **200**, `signature_checksum` в БД **совпадает**
с реальной подписью APK (проверено `keytool` + пересчёт base64url) — то есть подпись не была причиной.

**Найдено 4 причины (в порядке значимости):**

| # | Причина | Где |
|---|---|---|
| 1 | **Рассогласование ключей QR-бандла.** Сервер клал в `PROVISIONING_ADMIN_EXTRAS_BUNDLE` только `mdmServerUrl`, а клиент (`AdminReceiver.updateSettings`) читает `kz.qurity.mdm.BASE_URL` / `kz.qurity.mdm.DEVICE_ID` (`Const.QR_*_ATTR`). Адрес сервера и ID из QR **терялись** | `DeviceQrController` ↔ `Const.java` |
| 2 | **QR не нёс `DEVICE_ID`** вообще. `DEVICE_ID_CHOICE="user"` → показывался ручной диалог; без ручного ввода enrollment шёл с пустым/иным номером | `DeviceQrController` |
| 3 | **IMEI из конфигурации не работает.** Enrollment ищет устройство по `device_id` **или** `properties.imei`/`info.imei` **устройства**; `configurations.imei` не участвует. Заданный в конфигурации IMEI → устройство не найдено → **403** | `DeviceService.getHmdmConfigForDevice` |
| 4 | **Дефолт `PROVISIONING_DPC_PACKAGE=com.hmdm.launcher`** ≠ реального `kz.qurity.mdm.launcher` → APK DPC не найден → QR без ссылки на приложение → провал провижининга | `application.yml` + `docker-compose.yml` |

**Исправлено:**

| Слой | Артефакт |
|---|---|
| `DeviceQrController` | в bundle добавлены **клиентские** ключи `kz.qurity.mdm.DEVICE_ID` / `BASE_URL` / `SECONDARY_BASE_URL` / `SERVER_PROJECT` (пустой); `mdmServerUrl` оставлен для совместимости. Отсутствие APK DPC → **явная 409** (было молчаливое пропускание). Компонент receiver берётся из конфигурации только при совпадении пакета |
| Конфиг | дефолт `PROVISIONING_DPC_PACKAGE` → `kz.qurity.mdm.launcher` (`application.yml`, `docker-compose.yml`) |
| Тесты | `DeviceQrControllerTest` (5): клиентские ключи, пустой префикс, 409 без APK, отбрасывание чужого компонента, сохранение согласованного |

**Что осталось (делает администратор в панели):**
1. Устройство должно существовать в БД с тем же `device_id`, что попадёт в QR (создать вручную
   с этим ID, либо указать IMEI **в карточке устройства**, а не в конфигурации).
2. После выкатки backend QR начнёт нести `DEVICE_ID` — ручной ввод на устройстве не потребуется.
3. APK лаунчера должен быть загружен как `kz.qurity.mdm.launcher` с корректным `mainApp`
   в конфигурации.

**Проверки:** backend `compileJava` ✅, `compileTestJava` ✅, `gradlew test` — см. `progress.md`.

---



## 0.0.85. G7 — метрики Prometheus + Grafana (2026-11-23)

**Задача.** Закрыть остаток G7: «Prometheus-эндпоинт экспонируется, но дашбордов и алертов нет».

**Что было (WIP предыдущей сессии, в нерабочем состоянии).** Уже существовали `config/MdmMetrics`
и `job/MetricsGaugeJob`, был подключён `micrometer-registry-prometheus`, настроены теги/гистограмма.
Но: (1) **2 теста не компилировались** (`ArtifactServiceTest`, `RemoteSessionServiceTest` — сервисы
получили новый ctor-аргумент `MdmMetrics`); (2) метрики `pushSent`/`remoteSessionRequested` были
объявлены, но **не вызывались**; (3) `management.endpoint.prometheus.access: none` — **не существует
в Spring Boot 3.3.11** (тип `Access` появился в 3.4; проверено `javap` по actuator-jar) → молчаливый
no-op, дающий ложное впечатление защиты; (4) инфраструктуры мониторинга и дашбордов **не было**;
(5) `/actuator/prometheus` на работающем контейнере отдавал **403**.

**Решение по доступу (зафиксировано).** Метрики — внутренние данные (`04-security-mdm.md` §7):
- **HTTP Basic с технической ролью `MONITORING`**, а **не** JWT панели: Prometheus не умеет JWT, а
  учётная запись мониторинга не должна давать доступ к панели. Реализация — отдельная
  `SecurityFilterChain` (`@Order(1)`, `securityMatcher("/actuator/prometheus")`) +
  `security/MetricsAccessFilter`, **не** затрагивающая общий `AuthenticationManager` (§6.3).
- **Fail-closed:** логин/пароль (только из env) пусты → **401**, а не «открыто всем».
- **Constant-time** сравнение (`MessageDigest.isEqual`), выдаётся `ROLE_MONITORING` (≠ `ROLE_ADMIN`).
- **Наружу не публикуется:** nginx `/actuator/**` не проксирует; Prometheus — без `ports`,
  Grafana — `127.0.0.1:3001`.

**Реализовано:**

| Слой | Артефакт |
|---|---|
| Метрики (были) | `config/MdmMetrics` (счётчики), `job/MetricsGaugeJob` (gauge раз в минуту) |
| Допроводка | `PushService.sendPush` → `metrics.pushSent(...)`; `RemoteSessionService.request` → `metrics.remoteSessionRequested()` |
| Безопасность | `security/MetricsAccessFilter` (**новый**, 7 тестов); `SecurityConfig` — цепочка `@Order(1)` + `qmdm.metrics.username/password` |
| Конфиг | `application.yml`: удалён невалидный `endpoint.prometheus.access`; добавлена секция `qmdm.metrics` (env-only) |
| Инфра | `docker-compose.yml`: профиль `monitoring` (`prometheus` v2.55.1, `grafana` 11.3.0) + тома `prometheus_data`/`grafana_data`; backend получил `QMDM_METRICS_*` |
| Провижининг | `monitoring/prometheus/prometheus.yml`; `monitoring/grafana/provisioning/**`; дашборд (13 панелей) |
| Секреты | `.env.example`: `QMDM_METRICS_*`, `QMDM_ENV`, `GRAFANA_ADMIN_*` |

**Проверки:** `docker compose config` ✅; `--profile monitoring config --services` → prometheus+grafana;
JSON дашборда ✅ (13 панелей); `compileTestJava` ✅ BUILD SUCCESSFUL; `gradlew test` ✅ **350 тестов,
0 падений** (+7 `MetricsAccessFilterTest`).

**Осталось:** выкатка на прод отдельным шагом (пересборка backend + `--profile monitoring up -d`
+ задать `QMDM_METRICS_*`/`GRAFANA_ADMIN_PASSWORD` в `.env`). Grafana — через SSH-туннель
`ssh -L 3001:127.0.0.1:3001 hmdm@192.168.2.100`.

**Выкатка (2026-11-24, в работе):** выполняется совместно с **G13** и **QR-фиксом** (решение
владельца). Код G7 (`MdmMetrics`, `MetricsAccessFilter`, micrometer в `build.gradle`) выкатывается
staging-деревом `temp/g13deploy` вместе с остальным. Активация мониторинга (правило
`prometheus`/`grafana` в прод-`docker-compose.yml` + `qmdm.metrics` в прод-`application.yml`)
выполняется **отдельным аддитивным шагом** (`temp/g13deploy/apply_g7.sh`) — эти файлы содержат
секрет контура и не выкатываются целиком.

---


## 0.0.84. Ретеншен телеметрии: единый раздел «Хранение данных» + новые джобы (2026-11-22)

**Задача.** Закрыть пробелы ротации телеметрии (решение владельца: Ф1 + Ф2 вариант B):
`audit_log` и `push_history` не ротировались вовсе; геолокация брала чужой срок; сроки были
разбросаны; Docker-логи росли без лимита; uploads — каскадом с версиями; Grafana — отдельно (G7).

**Реализовано:**

| Слой | Артефакт |
|---|---|
| БД | Миграция **V33** (`app_settings`: `retention.location.days`, `retention.audit.log.days`, `retention.push.history.days`, `retention.device.log.days`, `retention.detailed.info.days`) |
| Backend | `RetentionSettingsService` (единая точка чтения сроков), `RetentionSettingsDto`, `SettingsController` **S7/S8** (`GET/PUT /api/settings/retention`) |
| Джобы (новые) | `AuditLogRetentionJob` (05:50, 365 дн) · `PushHistoryRetentionJob` (05:55, 90 дн) |
| Джобы (обновлены) | `LocationRetentionJob` → **свой** срок (`retention.location.days`) + глобальная чистка; `DeviceLogRetentionJob`/`DetailedInfoRetentionJob` → per-config приоритет + глобальный проход для устройств **без конфигурации** |
| Репозитории | `AuditLogRepository.deleteByCreatedAtBefore(OffsetDateTime)`, `PushHistoryRepository.deleteByCreatedAtBefore(LocalDateTime)`, `DeviceLocationRepository.deleteByReceivedAtBefore`, `ApplicationVersionRepository.existsByUrl` |
| Каскад uploads (Ф3) | `ApplicationVersionService.delete` / `ApplicationService.deleteApplication` — файл удаляется, **только если URL не занят другой версией** |
| Ротация Docker-логов | `docker-compose.yml`: якорь `x-logging` (`json-file`, `max-size 10m`, `max-file 5`) для всех сервисов |
| Frontend | тип `RetentionSettings`, `api/retentionSettings.ts`, `RetentionSettingsForm` (раздел «Настройки → Хранение данных»), в `Settings.tsx` |
| Тесты | `AuditLogRetentionJobTest`, `PushHistoryRetentionJobTest`, `RetentionSettingsServiceTest` (+ учёт новой зависимости в `DeviceLogRetentionJobTest`) |

**Инварианты (см. `techContext.md` §3.3b):** `0` = «не удалять»; тип cutoff = тип колонки
(`OffsetDateTime` для TIMESTAMPTZ, `LocalDateTime` для TIMESTAMP); аудит удаления `scope=retention`;
**самоочистка `audit_log` пишется системной записью** (`username=system`).

**Проверки:**

| Проверка | Результат |
|---|---|
| Backend `test` | ✅ **343 теста**, 0 падений |
| Миграция **V33** на живой БД | ✅ транзакция + `ROLLBACK` (5 INSERT) |
| Contract Guard | ✅ снимок перегенерирован — только **добавления** (S7/S8) |
| `docker compose config` | ✅ (якорь логирования валиден) |
| Frontend `tsc` / `lint` / `build` | ✅ `EXIT=0` / ✅ `EXIT=0` / ✅ |

**Осталось:** выкатка на прод (backend V33 + frontend) и отдельным шагом — ротация Docker-логов
(правка `docker-compose.yml`).

### 0.0.84-бис. ВЫКАЧЕНО НА ПРОД (2026-11-23)

| Шаг | Результат |
|---|---|
| Payload | 19 файлов (backend + frontend), LF, `MD5_ALL_OK`; бэкап `retention_backup_*`, safety-теги `pre_retention_*` |
| Сборка | `buildx bake`: backend **27 мин** (`BUILD SUCCESSFUL`), frontend ~3 мин |
| Flyway | **V33 применена** (`33\|true`), backend **healthy** |
| Ключи БД | `retention.audit.log.days=365`, `retention.push.history.days=90`, `retention.location.days=7`, `retention.device.log.days=30`, `retention.detailed.info.days=7` |
| API | `GET /api/settings/retention` → **200** + все 8 значений; без токена → **403** |
| UX-верификация | раздел «Хранение данных» (8 полей, дефолты 365/90/7), сохранение работает (300 → перезагрузка → 300 → возвращено 365) |
| **Ротация Docker-логов** | ✅ отдельным шагом: `x-logging` + `logging` у **6** qmdm-сервисов; `driver=json-file max-size=10m max-file=5` у всех; **пересозданы только qmdm-сервисы** (`--no-build --no-deps`), соседи (helpdesk, qurity-web) — Up 47 h (не тронуты) |
| Защищённые файлы | `application.yml`, `nginx.conf` md5 не изменялись; прод-`docker-compose.yml` правился **точечно на сервере** (в репозитории он другой — 3 домена), бэкап `docker-compose.yml.bak_*` |

> **Урок выкатки:** прод-`docker-compose.yml` **нельзя** копировать из репозитория — он обслуживает
> три домена (`helpdesk-*`, `qmdm-*`, `qurity-site`). Правка выполнена скриптом точечно на сервере;
> пересоздание — поимённо (`up -d --no-build --no-deps <svc>`), чтобы не задеть соседей.

---

## 0.0.83. Карты: трек/объект сразу, редактор геозон, ссылка OSM→сервер карт (2026-11-22)

**Проблемы (владелец).** (1) при открытии карточки устройства трек и объект не показывались
сразу за 24 ч (появлялись «через время»); (2) ссылка «Открыть последнюю точку на OSM» была
жёстко прибита к `openstreetmap.org`, а не к настроенному серверу карт; (3) в редакторе геозон
не показывались точка/полигон на карте.

**Корневая причина (1) и (3).** Отрисовка выполнялась в эффектах с проверкой
`map.isStyleLoaded()`, но при первом рендере стиль ещё грузится → эффект выходил рано.
Обработчик `style.load` восстанавливал только линию трека (без маркеров A/B и без `fitBounds`),
а в редакторе геозон — вообще пустую геометрию (для `CIRCLE` передавал `null`). Поэтому объекты
появлялись лишь при следующем обновлении данных (через ~60 с) либо после правки формы.

**Исправление:**

| Файл | Изменение |
|---|---|
| `components/map/LocationMap.tsx` | Единая `drawRef` (зоны + линия трека + маркеры A/B + `fitBounds`), вызывается из `style.load` **и** из эффекта данных — объекты видны сразу после загрузки стиля |
| `components/geofence/GeofenceMapEditor.tsx` | Единая `drawRef` (контур, вершины полигона, центр круга, `fitBounds`) — и из `style.load`, и из эффекта полей; при открытии существующей зоны геометрия видна сразу |
| `config/map.ts` | +`mapViewerBase`/`buildMapPointLink` — адрес просмотрщика выводится из **настроенного** источника (`tile.openstreetmap.org` → `openstreetmap.org`; свой сервер → его origin) |
| `components/map/DeviceTrackPanel.tsx` | Ссылка «Открыть последнюю точку на карте» строится от `useMapConfig` |
| `pages/DeviceDetail.tsx` | Блок «Геолокация»: +`useMapConfig`, ссылка через `buildMapPointLink`; **починен повреждённый хвост файла** (артефакт незакоммиченной работы: дубль `v>…}` в конце) |

**Проверки:** `tsc` ✅ `EXIT=0`; `eslint` ✅ `EXIT=0`; `vite build` ✅ (58.56 с).
**Выкатка (frontend, 5 файлов):** бэкап `g9maps_backup_*`, safety-тег
`qmdm-frontend:pre_g9maps_20261122_204601`, образ `f95731131a44`, бандл `index-DyvTIuGt.js`.

**UX-верификация на боевом UI (admin, headful+headless Chrome):**

| Проверка | Результат |
|---|---|
| Трек за 24 ч | ✅ карта и маркеры A/B — через **1.2–5.1 с** после открытия; период по умолчанию «24 часа»; статистика не пуста (576 точек) |
| Ссылка на точку | ✅ `https://maps.qrity.kz/?mlat=…#map=16/…` — хост = настроенный источник (не OSM); при дефолтном OSM ведёт на `openstreetmap.org` |
| Редактор геозон | ✅ существующая `CIRCLE` (круг + центр) и `POLYGON` (полигон + 4 вершины) видны сразу; клик добавляет центр/вершины |

> **Уточнение (2026-11-22, после замечания владельца): ссылка вела на корень сервера и карта не открывалась.**
> Владелец: «Открыть на карте» не отображает карту; его TileServer GL отдаёт просмотрщик по пути
> `/styles/<style>/#<zoom>/<lat>/<lon>` (например `https://maps.qrity.kz/styles/basic/?vector#17.08/…`,
> `https://maps.qrity.kz/styles/streets/512/{z}/{x}/{y}.png`). Прежний `buildMapPointLink` строил
> `https://maps.qrity.kz/` (корень) → пустая страница. **Исправлено:** адрес выводится из
> настроенного URL через `tileServerViewerBase` — `<origin>/styles/<style>/` + `?vector` (для `VECTOR`)
> + `#<zoom>/<lat>/<lon>`; OSM-хост → `www.openstreetmap.org`; иной сервер → резервно OSM (не пустая
> страница). Тот же хелпер подключён в **журнал оповещений** (`pages/Alerts.tsx`).
> **Проверено на проде (UX-верификация):** карточка устройства → `https://maps.qrity.kz/styles/streets/#16/51.16194/71.432346`
> (title «Streets - TileServer GL», 200, карта отрисована); все 8 ссылок в `/alerts` — того же вида.
> Образ `611fdf6089ef`, бандл `index-BP-7jpqB.js`.
>
> **Находка окружения (возможная причина «пустой карты» у владельца, не дефект панели).**
> `maps.qrity.kz` резолвится в **приватный IP** `10.79.1.196`; Chrome 157 блокирует запросы
> с публичного origin `hmdm.qrity.kz` к приватному хосту по политике **Local Network Access**
> (LNA). В этом случае тайлы/стиль не загружаются и **карта выглядит пустой**, хотя панель
> исправна. Проверено: при отключённой проверке LNA (`--disable-features=LocalNetworkAccessChecks`)
> карта и геометрия рендерятся. **Что делать владельцу:** открывать панель с адреса в той же
> (приватной) сети, либо настроить `maps.qrity.kz` на публичный/разрешённый адрес, либо
> использовать внешний публичный тайлсервер в «Настройки → Карта геолокации». Требует отдельного
> решения — это свойство браузерной политики, а не код панели.

---


## 0.0.82. Панель: убран блок администратора в меню + «Сертификаты» стали кликабельными (2026-11-22)



**Проблема (владелец).** (1) В нижнем левом углу бокового меню отображался блок администратора
(аватар/логин/email); (2) пункт «Администрирование → Сертификаты» **не нажимался**.

**Причина дефекта (2).** Блок «User info» был закреплён `absolute bottom-0 left-0 right-0` внутри
`<aside>` без прокрутки: меню (9 разделов + раскрытое «Администрирование» с 5 подпунктами) выходило
за высоту экрана, и последний пункт («Сертификаты») оказывался **под** этим закреплённым блоком —
клик перехватывался оверлеем.

**Исправление (`frontend/src/layouts/MainLayout.tsx`).**
- Блок «User info» **удалён** (логин и выход остаются в правом верхнем углу — профиль-меню в шапке).
- `<aside>` → `flex flex-col`; `<nav>` → `flex-1 overflow-y-auto p-4 space-y-1 pb-6` —
  меню прокручивается внутри сайдбара, последний пункт не перекрывается.

**Проверки:** `tsc` ✅ `EXIT=0`; `eslint` ✅ `EXIT=0`; `vite build` ✅ (45.88 с).
**Выкатка на прод:** только frontend (1 файл); бэкап `g9menu_backup_*`, safety-тег
`qmdm-frontend:pre_g9menu_20261122_190820`; образ `85ae7cbaf1fc`, бандл `index-BIgj8v0-.js`.
**UX-верификация на боевом UI** (headless Chrome, admin): нижней полосы администратора нет;
«Сертификаты» кликабельны и открывают `/admin/certificates`; при вьюпорте 1024×520 меню
прокручивается (`nav` overflow-y auto, `clientHeight 456 < scrollHeight 756`), пункт не обрезан.

---

## 0.0.81. G9 — политики безопасности: CA-сертификаты, шифрование, VPN (2026-11-22)
**Задача.** Закрыть три пробела уровня P2 из матрицы сравнения (`competitive-analysis.md` §3):
CA-сертификаты (были только из assets APK, из панели — нельзя), шифрование/парольная политика
(не контролировались), VPN (отсутствовал). Объём подтверждён владельцем: **всё три**.

**Ключевые решения (полный разбор — `adr-005-security-policies.md`):**

| Решение | Почему |
|---|---|
| Панель передаёт **только публичные CA**; `PRIVATE KEY` → **400** | Приватный ключ в БД панели — утечка секрета (`04-security-mdm.md` §1, §4) |
| Метаданные сертификата из **самого X.509**, не из тела | Иначе UI показывал бы недостоверные данные (недоверенный ввод, §2) |
| SHA-256 от **нормализованной PEM-строки**, не от DER | Устройство получает PEM и должно вычислить тот же хеш |
| `requireEncryption` — «требуем и проверяем», не «включаем» | На FBE (Android 7+) `setStorageEncryption` — no-op |
| VPN: **только флаги**, профиль настраивает VPN-приложение | Ключи/пароли VPN в панели — та же утечка |
| **Lockdown — только при установленном VPN-пакете** | Иначе устройство теряет связь без физического доступа (§3) |

**Backend (миграция V32):**

| Артефакт | Роль |
|---|---|
| `managed_certificates`, `configuration_certificates` | Реестр публичных CA + привязка к конфигурации (M2M) |
| `configurations.security_*`/`vpn_*`, `devices.security_*` | Политики + денормализованный отчёт устройства |
| `model/ManagedCertificate`, `model/ConfigurationCertificate` | Сущности |
| `service/CertificateService` | Парсинг X.509 (`CertificateFactory`), дедупликация по sha256, CRUD, раздача |
| `service/DeviceSecurityService` | Приём отчёта устройства (нормализация статуса), переоценка compliance |
| `controller/CertificateController` (`/api/certificates`) | C1–C4, загрузка/удаление — только ADMIN, аудит `CERTIFICATE` |
| `HmdmPublicApiController.reportDeviceSecurity` (R21) | `/rest/devicesecurity/public/{number}` |
| `ComplianceEvaluator` | +3 кода: `ENCRYPTION_DISABLED`, `VPN_NOT_ACTIVE`, `CERT_MISSING` |
| `ServerConfig.caCertificates` | Раздача CA устройству (заполняется в `DeviceService`) |

**Панель:** `api/certificates.ts` (hooks), страница `/admin/certificates` (`pages/admin/Certificates.tsx`,
нативные `<dialog>` через `useModalDialog`), пункт меню «Сертификаты» (только ADMIN), блок
«Безопасность устройства» в TAB 3 формы конфигурации (шифрование/пароль/VPN/выбор CA),
типы `ManagedCertificate`/`CertificateUploadRequest` + security-поля в `Device`/`Configuration`.

**Клиент (Android):**

| Артефакт | Роль |
|---|---|
| `helper/SecurityPolicyManager` | `applyAndReport`: установка CA (сверка SHA-256) → VPN always-on/lockdown → отчёт |
| `json/CaCertificate`, `json/DeviceSecurityReport` | DTO в `launcher/json/**` (keep-правило R8) |
| `ServerService.reportDeviceSecurity` | POST отчёта |
| `ConfigUpdater.updatePolicies()` | Точка вызова (primary → secondary) |
| API-guard'ы | `installCaCert` ≥ 21, `setAlwaysOnVpnPackage` ≥ 24 (при `minSdk 16`) |

**Проверки:**

| Проверка | Результат |
|---|---|
| Backend `compileJava` | ✅ `BUILD SUCCESSFUL` |
| Backend тесты | **331**, 0 падений (`ComplianceEvaluatorTest` +6: шифрование/VPN/CA) |
| Миграция **V32** на живой БД | ✅ транзакция + `ROLLBACK` — все команды прошли, изменений не осталось (0 таблиц) |
| Contract Guard | снимок перегенерирован — дифф **только добавления** (C1–C4, R21) |
| `npm run typecheck:all` | ✅ (исправлены 2 дефекта в `Certificates.tsx`: незакрытая функция + неверный вызов `useModalDialog`) |
| `npm run lint` / `npm run build` | ✅ `EXIT=0` / ✅ `built in 6m 28s` |
| Android `compileMasterReleaseJavaWithJavac` / `testMasterReleaseUnitTest` | ✅ / ✅ **89 тестов**, 0 падений |
| Android `lintMasterRelease` | ✅ `BUILD SUCCESSFUL` (0 ошибок) |
| Android `assembleMasterRelease` (R8) | ✅ **4.47 MB**; `CaCertificate`/`DeviceSecurityReport` в `mapping.txt` **не обфусцированы** (keep `launcher.json.**`) |
| Прогон на `RF8N90KMN9J` | ✅ APK установлен (`-r -d` → `Success`), Device Owner сохранён, accessibility `capabilities=161`, 0 FATAL, `Serial number: RF8N90KMN9J`, `Logs are uploaded`, локации уходят, MQTT ping OK |

**Что осталось:** сквозная проверка G9 на живом контуре (установка CA из панели, отчёт о статусе
шифрования/VPN в карточке) требует **выкатки backend** (V32 + R21) — на проде G9-эндпоинтов пока
нет, поэтому клиент корректно пропускает отправку отчёта (graceful fail). Порядок выкатки:
backend (V32 применится) → frontend → APK. Контракт аддитивен.

### 0.0.81-бис. ВЫКАТКА НА ПРОД + ПРОГОН НА УСТРОЙСТВЕ (2026-11-22)

**Что выкачено.** По решению владельца выкатан **весь текущий снимок**: G9 **и** незакоммиченная
веха MapLibre-карт (V31) — они делят файлы (`App.tsx`, `types/index.ts`, `package.json`), поэтому
изоляция G9 дала бы непроверенную комбинацию. Карта по умолчанию остаётся **растр OSM**.

| Шаг | Результат |
|---|---|
| Разведка прода (read-only) | V30; G9-объектов нет; frontend на Leaflet; `test2/test3` ACTIVE |
| ⚠️ **V29/V30 исключены из выкатки** | Локальные копии **отличаются от прод-версий** (md5). Выкатка уже применённой миграции дала бы `Migration checksum mismatch` → backend не стартовал бы. Применённые миграции — источник истины (§4.4 `02-server-backend.md`) |
| Payload | 110 файлов (LF), `MD5_ALL_OK`, `PREFLIGHT_OK`; секреты/инфра не выкатывались (`application.yml`, `docker-compose.yml`, `nginx.conf`, `Dockerfile`) |
| Выкатка | бэкап `g9_backup_20261122_164142` (93 файла) → safety-теги `pre_g9_*` → `buildx bake` (**backend 18м28с, frontend 2м12с**, exit=0) → `up -d --no-deps` |
| Flyway | `-> version "31 - map style source"` → `"32 - security policies"` → now at **v32** |
| Схема | `managed_certificates`+`configuration_certificates` = **2**; `configurations.vpn_enabled` = **1**; `devices.security_reported_at` = **1**; `31\|true`, `32\|true` |
| Backend / frontend | healthy; `/api/certificates` без JWT → **403**; бандл `index-v8YikuLq.js` содержит «certificates»; `/admin/certificates` → 200 |
| Защищённые файлы | md5 **не изменились** |

**Сквозная проверка на `RF8N90KMN9J`:**

| Проверка | Результат |
|---|---|
| API: upload/list/delete CA | `GET` → 200; мусорный PEM → **400**; `upload` → 200 (id, **sha256, без `pem` в ответе**); дубликат → тот же id; `DELETE` → **204**; список пуст |
| Установка CA из панели | лог: `Configuration updated` → `Device owner: true` → **`CA certificate installed: G9 diag CA`**; отчёт: **`enc=ENCRYPTED, caCount=1, vpnActive=False`** |

**Найден РЕАЛЬНЫЙ ДЕФЕКТ на устройстве (№40): отзыв CA не доходил.** После удаления CA из панели
сертификат оставался доверенным (клиент умел только `installCaCert`). **Исправлено**
(`SecurityPolicyManager`): учёт установленных CA (`SharedPreferences mdm_security_policy/installed_ca`,
публичные CA — не секрет) + снятие отозванных через `uninstallCaCert`. **Доказательство на устройстве:**
`CA certificate installed: G9 revoke proof3` → `CA certificate removed (revoked): 552b6d84…`.
**Прогон подтвердил правило §3.0:** дефект виден **только** на живом канале.

**Состояние после проверки:** тестовые CA удалены (`certs=0, links=0`); устройство — Device Owner
сохранён, **0 FATAL**, логи/локации/MQTT уходят. Откат: `bash /tmp/g9deploy/rollback.sh 20261122_164142`.
Артефакты: `temp/g9deploy/`.

---

## 0.0.80. Leaflet → MapLibre GL JS: растровые и векторные карты (2026-11-22)

**Задача.** Перевести карты панели (трек устройства, редактор геозон) с Leaflet на **MapLibre GL JS**
и добавить поддержку **векторных тайлов** (`style.json`) наряду с растровыми. Объём подтверждён
владельцем: **растр + вектор**.

**Почему.** Растровые тайлы в `techContext.md` §55 ранее значились как «достаточные» (`maplibre-gl`
— «избыточен»). Решение пересмотрено: векторные тайлы дают чёткость при любом зуме, меньше трафика
и плавный зум, а TileServer GL уже используется в инфраструктуре. Цена — зависимость от WebGL и
≈1 МБ движка; оба риска закрыты (dual-stack контекст + динамический `import()`).

### Контракт (аддитивно, обратная совместимость сохранена)

| Слой | Изменение |
|---|---|
| `MapSettingsDto` | + `kind` (`RASTER`\|`VECTOR`, `@Pattern`), + `styleUrl` (`@Size(500)`, `@Pattern` http(s)); `tilesUrl` потерял `@NotBlank` (обязательность зависит от `kind` и не выражается Bean Validation) |
| `AppSettingsService` | + ключи `map.style.kind` / `map.style.url`, + `validateStyleUrl` (запрет `{z}{x}{y}` в стиле), + `normalizeKind` (неизвестное значение → `RASTER`); `describeMapSettings` включает новые поля (аудит) |
| `V31__map_style_source.sql` | **новая миграция**: `INSERT … ON CONFLICT DO NOTHING` (2 ключа). **Схема БД не меняется** — это параметры в `app_settings` |
| `api-surface.txt` | **не изменился**: правка только полей DTO, форма маршрутов прежняя → Contract Guard зелёный |

**Дефолт при отсутствии записи — `RASTER` + внешний OSM**, поэтому уже развёрнутые конфигурации
продолжают работать без миграции данных.

### Frontend

| Файл | Что сделано |
|---|---|
| `config/map.ts` | `MapConfig` — дискриминированное объединение (`RasterMapConfig`/`VectorMapConfig`); `buildRasterStyle` (синтетический стиль MapLibre для `{z}/{x}/{y}`), `mapStyleValue`, `buildTileServerStyleUrl` |
| `utils/geo.ts` | **новый**: `circleToPolygon` (гаверсинус-аппроксимация круга в метрах — в MapLibre «круга» нет), `lngLatBounds`, `polygonFeature`/`lineStringFeature`/`pointFeature`, `closeRing`, тип `LngLat` |
| `utils/webgl.ts` | **новый**: `isWebGLAvailable()` — проверка **до** создания карты (в инициализаторе состояния, не в эффекте) |
| `utils/track.ts` | `LatLng` → **`LngLat`**, `toLatLngs` → **`toLngLats`** (порядок GeoJSON `[lon, lat]`) |
| `components/map/LocationMap.tsx` | **переписан**: `maplibregl.Map`, geojson-источник линии трека, маркеры A/B через `Marker`, зоны — fill/line слои, вставляемые **перед** слоем трека (замена Leaflet-панели `pane`); смена источника — `setStyle`; при отсутствии WebGL — сообщение |
| `components/geofence/GeofenceMapEditor.tsx` | **переписан**: клик через `e.lngLat`, круг — полигоном, вершины — отдельными geojson-точками, центр — `Marker` |
| `DeviceTrackPanel`, `GeofenceFormModal` | `useMapTileConfig` → **`useMapConfig`**; карта подгружается **`React.lazy` + `Suspense`** |
| `settings/MapSettingsForm.tsx`, `presets.ts` | переключатель `kind` (растр/вектор) с условными полями; +2 векторных пресета (TileServer GL basic/streets) |
| `package.json` | `maplibre-gl@^5.24.1` добавлен, **`leaflet` и `@types/leaflet` удалены**, `package-lock.json` пересобран |

### Проверки

| Проверка | Результат |
|---|---|
| Backend: `AppSettingsServiceTest` | **14/14** (8 прежних + 6 новых: дефолт `RASTER`, `VECTOR` без стиля → 400, `javascript:` в стиле → 400, `{z}{x}{y}` в стиле → 400, неизвестный `kind` → `RASTER`, сохранение стиля) |
| Contract Guard (`ApiSurfaceSnapshotTest`) | **зелёный** (форма маршрутов не менялась) |
| `npm run typecheck:all` | ✅ без ошибок |
| `npm run lint` | ✅ **0 ошибок** (устранены 2 `react-hooks/set-state-in-effect` переносом проверки WebGL в инициализатор состояния) |
| `npm run build` | ✅ **основной чанк 2290 → 1217 kB**; MapLibre — отдельный `webgl-*.js` (1056 kB, грузится только с картой) |
| WebGL (риск плана) | **снят по коду v5**: в `dist/maplibre-gl.js` — `getContext("webgl2", e) \|\| getContext("webgl", e)` (dual-stack), при полном отсутствии — `Error("Failed to initialize WebGL")` |
| Прогон в браузере (ручной) | ⏳ **требуется** (в frontend автотестов нет): трек, зоны, редактор, смена источника без перезагрузки, РМ без GPU |

### Что осталось

1. **Ручной прогон в браузере** — обязателен (нет frontend-тестов): трек за 24 ч, зоны под линией,
   редактор геозон (клик-центр, вершины, удаление), смена источника в «Настройках» без перезагрузки,
   мобильный вид, проверка на РМ без аппаратного ускорения.
2. **CORS векторных тайлов** — перед включением `VECTOR` на проде проверить, что `maps.qrity.kz`
   отдаёт `Access-Control-Allow-Origin` для панели (иначе стиль не загрузится из браузера).
3. **Выкатка**: backend (V31 применится на старте) → затем frontend; контракт аддитивен, порядок безопасен.

---

## 0.0.79. Часовой пояс панели (вариант B) + мобильная вёрстка (2026-11-21)

**Задача.** (1) «Последняя активность» в списке устройств показывала неверное время;
(2) на телефоне разъезжались окна (карточка устройства, QR, редактирование, геозона).

### Диагностика дефекта времени (Шаг 0)

| Проверка | Результат |
|---|---|
| `docker exec qmdm-backend date` / `qmdm-postgres date` | **UTC**, `TZ` **пуст** в обоих контейнерах |
| `tzdata` в образе | **есть** (`/usr/share/zoneinfo/Asia/Almaty`) — то есть TZ просто не задавался |
| Прод | работает в **`Asia/Almaty`** (в репозитории TZ **не было** — задавался только на проде) |
| Типы колонок | `TIMESTAMP WITHOUT TIME ZONE` → `LocalDateTime` (кроме `audit_log.created_at`, `device_locations.received_at` — `TIMESTAMPTZ`) |
| Вывод | Backend пишет «стенное» время; панель **добавляла `Z`** → время читалось как UTC и уезжало на разницу зон |

> **Почему НЕ делали корректирующую миграцию.** Вариант «сдвинуть исторические строки»
> отвергнут после диагностики: **прод уже корректен** (Almaty), а такая миграция
> испортила бы именно его. Правильное решение — выровнять **стенд и репозиторий** (TZ),
> а не данные.

### Что изменено

| Область | Файл | Изменение |
|---|---|---|
| Парсер времени | `frontend/src/utils/date.ts` | `parseServerDate` **не** добавляет `Z`; date-only (`YYYY-MM-DD`) → локальная полночь. Добавлен **`toServerLocalIso`** |
| Исходящие фильтры | `pages/Reports.tsx`, `pages/DeviceLogs.tsx` | `toISOString()` → `toServerLocalIso` (сервер принимает `LocalDateTime`) |
| Трек (исключение) | `api/locations.ts` | **оставлен** `toISOString()` — сервер принимает `OffsetDateTime` |
| Статус/формат | `utils/deviceStatus.ts`, `utils/format.ts` | комментарии-инвариант; `formatDate`/`formatRelativeTime` разбирают строки через `parseServerDate` |
| Карточка | `pages/DeviceDetail.tsx` | убран лишний round-trip `parseServerDate(...)?.toISOString()` |
| Окружение | `docker-compose.yml` | `TZ`/`PGTZ` = `${TZ:-Asia/Almaty}` у `backend` и `postgres` |
| Образ | `backend/Dockerfile` | `apk add --no-cache tzdata` (иначе JVM молча игнорирует `TZ`) |
| Док | `.env.example` | `TZ=Asia/Almaty` + пояснение |
| Контракт | `.clinerules/03-api-contracts.md` §1.4 | новый пункт 5 — инвариант «одной зоны» |
| Стек | `memory-bank/techContext.md` §1.4 | раздел «Даты и часовой пояс» |

### Мобильная вёрстка

| Дефект | Решение |
|---|---|
| 4 таблицы с `overflow-visible` вылезали за экран | CSS `.table-scroll` (`overflow-x: auto`) + `tabIndex={0}` + `role="region"` + `aria-label` (гайд `responsive-table`): `DevicesTable`, `Configurations`, `PushMessages`, `Geofences`; карточка `Devices.tsx` — `p-4 sm:p-6` |
| **Меню действий устройств обрезалось** новой прокруткой | Вынесено в **портал** с `position: fixed` (координаты от кнопки) + закрытие по `Escape`/`resize`/`scroll`; `aria-label`/`aria-expanded` |
| **`GeofenceFormModal`: кнопка «Создать» недоступна** на телефоне (не было `max-height`/прокрутки) | Шапка фиксирована, тело формы — `flex-1 min-h-0 overflow-y-auto overscroll-contain` |
| `90vh` в модалках (уезжало под адресную строку) | `max-h-[calc(100dvh-2rem)]` + `min-h-0` у прокручиваемого тела: `DeviceFormModal`, `ImportDevicesModal`, `DeviceInfoModal` |
| Шапка `DeviceInfoModal` ломалась на узком экране | `flex-wrap` + `min-w-0` + `text-lg sm:text-xl` |
| QR 220 px выталкивал кнопку «Распечатать» | `className="h-auto w-full max-w-[220px]"` |
| Мелкие тач-цели | утилита `.touch-target` (`@media (pointer: coarse)` → 44×44, WCAG 2.5.5) |
| Нет safe-area, `width: 100vw` | `viewport-fit=cover` в `index.html`; в CSS `calc(100% - 2rem)` вместо `100vw` |
| Диалоги | `RemoteSessionDialog`: компактные паддинги, `break-all` для длинного `deviceId` |

### Проверки

| Проверка | Результат |
|---|---|
| `npm run typecheck:all` | ✅ EXIT=0 (ошибок нет) |
| `npm run lint` | ✅ EXIT=0 |
| `npm run build` | ✅ `built in 33.06s` (предупреждение о размере чанка — предсуществующее) |
| `docker exec … date` до правки | UTC (`TZ=[]`) — дефект подтверждён |

**Что осталось:** перезапустить контейнеры с новым `TZ` (`docker compose up -d backend postgres`)
и проверить время/мобильную вёрстку на телефоне. `npx modern-web-guidance` в этом окружении
недоступен (таймаут) — гайды читались **локально**: `.agents/skills/modern-web-guidance/guides/**`
(`responsive-table`, `form-factor-adaptation`, `viewport-aware-dropdowns`, `responsive-design`).

### 0.0.79-бис. Центрирование модалок + выкатка на прод (2026-11-21)

**Дефект, найденный владельцем после первой выкатки:** модалки «Изменить геозону», «QR-код»,
«Редактировать», «Детальная информация» были **не по центру**, тогда как модалки страницы
«Приложения» центрировались нормально.

**Причина (неочевидная).** `<dialog>` центрируется **UA-стилем** `margin: auto` (при `inset: 0`).
Но у нас в `index.css` есть **авторское** правило `@layer base { * { margin: 0 } }` (плюс такой же
сброс в Tailwind preflight). Авторские правила **приоритетнее UA-стилей**, поэтому
UA `margin: auto` у `dialog` перетирался → диалог вставал в левый верхний угол.
Самописные модалки «Приложений» (`fixed inset-0 flex items-center justify-center`) не зависят
от `margin` и потому центрировались — это и объясняло «а там нормально».

**Исправление:** в `dialog.modal-dialog` явно возвращены `margin: auto` и `inset: 0`
(специфичность `dialog.modal-dialog` выше `*`). Проверено в собранном бандле:
`dialog.modal-dialog{...;margin:auto;padding:0;inset:0;...}`.

**Выкатка на прод `hmdm.qrity.kz` — выполнена и проверена.**

| Шаг | Результат |
|---|---|
| Предварительная ревизия прод-состояния | прод **уже содержал 18 из 20** моих файлов (md5 LF-нормализованные): правки времени и мобильной вёрстки были применены ранее при пересборке контейнеров владельцем |
| Preflight (read-only) | `DIFF` только у **2** файлов: `frontend/index.html` (старый viewport) и `frontend/src/index.css` (нет `margin: auto`) |
| **Живой CSS до фикса** | `margin_auto=0` — фикс центрирования **не** применён (подтверждало дефект) |
| Применение | бэкап `/home/hmdm/mqdeploy_backup_20261121_180247`, safety-тег `qmdm-frontend:pre_mqdeploy_20261121_180247` |
| Защищённые файлы | `docker-compose.yml`, `frontend/nginx.conf`, `application.yml` — md5 **не изменились** |
| Пересборка | `docker compose build --print frontend` → `buildx bake --allow=network.host` → `compose up -d --no-deps frontend` (через `nohup`: обрыв SSH не прерывает сборку) |
| **Живой CSS после** | `margin_auto=1`, `viewport-fit=cover` ×2, `https=200`; заголовок сайта — новый («QMDM — управление устройствами») |
| Соседние сайты | `quirty-helpdesk-*`, `qurity-web` — **Up**, не перезапускались |

> **Почему backend не пересобирался.** Прод уже работает в `+-05` (`Asia/Almaty`, проверено
> `docker exec qmdm-backend date`) и `tzdata` в образе есть — то есть инвариант §1.4 выполняется.
> Требование `TZ`/`tzdata` в репозитории оставлено, чтобы стенд больше не расходился с продом.

**Откат:** `bash /tmp/mqd/rollback.sh 20261121_180247` (файлы из бэкапа + образ по safety-тегу).

**Артефакты:** `temp/mqdeploy/` (`makepkg.py` — сборка LF-пакета, `apply.sh`, `rollback.sh`,
`preflight.sh`, `verify.sh`, `status.sh`, `files.txt`).

> **Инфраструктурный урок (повторение).** На проде `docker compose` **v5.1.0** и `docker-compose`
> **v1.29.2** формируют разные имена образов (`qmdm-backend` против `qmdm_backend`) — из-за
> смешивания версий `docker compose up -d` падал на `helpdesk` (`No such image`) и не доходил
> до создания `qmdm-backend`/`qmdm-frontend`; контейнеры redis/rabbitmq/mosquitto получили
> хеш-префиксы из-за конфликта имён. Лечение: собирать `buildx bake` и поднимать
> `up -d --no-deps <сервис>` (не поднимать весь стек разом).





## 0.0.78. V30 применена на проде, техдолги №37/№38 проверены на устройстве (2026-11-20)

**Что сделано.** Выкатка G10.4-бис на `hmdm.qrity.kz` и сквозной прогон на `RF8N90KMN9J`
(= `test3`). Порядок — принятый в проекте: recon → pack/upload (38 файлов, `MD5_ALL_OK`) →
preflight → bake → пересоздание контейнеров → Flyway → прогон.

### Выкатка (прод)

| Шаг | Результат |
|---|---|
| Recon до выкатки | прод на **V29**; V30/колонки/ключа нет; живых сессий **0** |
| Payload | **38 файлов** (+`V30__remote_session_max_long_side.sql`), `MD5_ALL_OK`, `application.yml` исключён |
| Сборка образов | ✅ `bake exit=0` (backend 17:13, frontend 17:17); заняла ~30 мин при load average **17** |
| **Дефект выкатки** | SSH-клиент оборвался по **своему** таймауту (30 мин) сразу после bake → шаги «пересоздать контейнеры + проверки» не выполнились, контейнер остался на **старом** образе |
| Устранение | шаг завершения вынесен в `temp/g10deploy/finish.sh` и запущен через **`nohup`** на сервере (обрыв SSH больше не может прервать применение миграции) |
| Flyway | `Migrating schema "public" to version "30"` → `Successfully applied 1 migration … now at version v30` |
| Схема | `remote_sessions.max_long_side\|integer\|YES` (nullable); старые сессии 1–7 — `NULL` (как и задумано) |
| Настройка | `remote.session.max.long.side=854` (legacy `…max.width=854` сохранён) |
| R20 | `Patterns [/rest/remote/stream] in 'webSocketHandlerMapping'` |
| Контейнеры | все `healthy`; `Started QmdmApplication in 19.794 seconds` |

### Прогон на устройстве (`RF8N90KMN9J`)

Обновление APK (**4.68 МБ**, versionCode 14250) с проверкой подписи: отпечатки установленного
и свежего **совпали** (`c8a2e9bc…`), `install -r -d` → `Success`; Device Owner и
`WRITE_SECURE_SETTINGS` сохранены, accessibility-сервис `capabilities=**161**`
(128 `CAN_TAKE_SCREENSHOT` + 32 `CAN_PERFORM_GESTURES` + 1 window content).

| Метрика | До правки (G10.4) | **После (этот прогон)** |
|---|---|---|
| Размеры кадра | 854×**1850** (портрет) | **384×854** — длинная сторона **ровно 854** |
| Размер кадра | ~101 КБ | **35.5 / 36.3 / 36.9 КБ** (min/avg/max) |
| fps факт. | 1.97 | **2.39** |
| Трафик | 1.65 Мбит/с | **0.71 Мбит/с** |
| JPEG SOF-маркер | OK | OK (размеры читаются из SOF0, не «на глаз») |

**№38 подтверждён:** длинная сторона ≤ 854, площадь сократилась в **~3.9 раза**, трафик — в **2.3 раза**.

**№37 подтверждён:** остановка **с панели** (RT3) → `HTTP 200 → CLOSED/STOP`, затем `GET` сессии:
`framesSent=**18**` (панель приняла 12 + 3 после ввода + кадры до учёта; до правки было `NULL`).
В БД: `10|CLOSED|STOP|18|854|3` против `7|CLOSED|STOP|NULL|NULL|3` (до V30).

**Сквозной конвейер:** `PENDING → ACTIVE (0 с)` → 12 кадров → ввод (`key=notifications`) →
`CLOSED/STOP`; тикет на закрытую сессию → **409** (ожидаемо).

**Регрессий нет:** на устройстве **0 FATAL** (`VerifyError`/`NoSuchMethodError`/
`ExceptionInInitializerError` — нет), уведомление-индикатор 114 снимается при остановке
(`session stopped (stop requested)`), R20-сессия закрывается `CloseStatus[code=1000]`.

### Два наблюдения при выкатке (не дефекты G10)

1. **`ERROR 500` в логе backend** — это `POST /api/events/ticket` с **протухшим JWT**
   из давно открытой вкладки панели (`ExpiredJwtException`, разница 2.2 часа): `401` от
   `JwtAuthenticationFilter` уходит на `/error`, который отдаёт `500`. К G10 отношения не имеет,
   но при следующем касании SSE-контура стоит проверить код ответа для `/error`-диспатча.
2. **Сборка образов ~30 мин при load average 17** — SSH-клиент нужно запускать с таймаутом
   ≥ 45 мин **или** сразу через `nohup` (что и сделано в `finish.sh`).

**Артефакты выкатки:** `temp/g10deploy/finish.sh` (nohup-завершение), `temp/g10deploy/verify_3738.py`
(проверка №37/№38 по SOF-маркерам + `framesSent`), `temp/g10deploy/device_install.py`
(подпись + `install -r -d` + состояние устройства), `temp/g10deploy/close_all.py` (уборка сессий).

---

## 0.0.77. Реализация закрытия техдолгов №37 и №38 (2026-11-20)

**Что закрыто.** Оба техдолга найдены замерами боевого прогона (`adr-004` §«G10.4») и
исправлены в тот же день — сборкой, тестами и без изменения формы маршрутов. ВЫКАЧЕНО и
проверено на устройстве — §0.0.78.

### №37 — `framesSent` при остановке сессии с панели

**Причина.** Счётчик писался только из отчёта устройства (R19). Остановка с панели (RT3)
закрывает сессию **сразу** → канал рвётся → отчёт устройства получает `404` → счётчик пуст,
хотя кадры шли.

**Решение — считает сервер** (он и пересылает каждый кадр):

| Что | Где |
|---|---|
| Счётчик, переживающий отключение концов | `RemoteSessionRegistry.frameCounters` — **отдельная** карта `Map<Long, LongAdder>` (не внутри `SessionPeers`: тот удаляется при разрыве) |
| Инкремент | `forwardFrameToViewer` — **только** при успешной доставке панели |
| Возврат + очистка | `closeSession(sessionId)` возвращает `long` (иначе сервису негде узнать число, а карта течёт) |
| Запись в БД | `closeInternal` / `closeByTransportLoss` / ветка `FAILED` в `close` — **только если отчёт устройства не пришёл** (у устройства приоритет) |

### №38 — ограничение кадра по длинной стороне

**Причина.** `max-width = 854` ограничивал только ширину → портретный экран 854×1850 давал
кадр ~101 КБ вместо ~26 КБ (в ~3.9 раза больше пикселей), fps падал до 1.97, трафик — 1.65 Мбит/с.

**Решение** (аддитивно, `maxWidth` сохранён как legacy):

| Слой | Артефакт |
|---|---|
| Backend-политика | `MAX/MIN_FRAME_LONG_SIDE`, `LONG_SIDE_LIMIT_RATIONALE`, `resolveParams(..., maxLongSide)`, `EffectiveParams.maxLongSide` |
| Настройки | ключ `remote.session.max.long.side` + `getMaxLongSide()` с **fallback на legacy-ширину** |
| БД | колонка `remote_sessions.max_long_side` (миграция **V30**, nullable) |
| Контракт | `maxLongSide` в R17/R18/RT1/DTO (аддитивно) |
| Клиент | `AccessibilityFrameSource` уменьшает по `Math.max(w,h)`; `sanitize(fps, w, longSide)`; при `0` от старого сервера берётся `maxWidth` |
| Панель | тип `RemoteSession.maxLongSide` + строка «кадр до N px по длинной стороне» |

### Проверки (все зелёные)

| Проверка | Результат |
|---|---|
| Backend | `BUILD SUCCESSFUL`, **319 тестов** (+7), 0 падений; Contract Guard — снимок без ломающих изменений |
| Android | `assembleMasterRelease` ✅ (**4.46 МБ**), тесты ✅ (**89**, +1), `lintMasterRelease` ✅ 0 ошибок |
| R8-инвариансы | в dex есть `maxLongSide`/`sessionToken`/`maxWidth`; `launcher.json.*` в `mapping.txt` **не обфусцированы** |
| Frontend | `typecheck:all` ✅, `eslint` ✅, `vite build` ✅ |

**Статус: ВЫКАЧЕНО И ПРОВЕРЕНО НА УСТРОЙСТВЕ (2026-11-20).** Миграция **V30** применена на
проде, прогон `RF8N90KMN9J` подтвердил оба исправления — см. §0.0.78.
Полный разбор — `adr-004` §«G10.4-бис», контракты — `03-api-contracts.md` §4.10.

---


## 0.0.76. G10.4 — итоговая документация G10 сведена, замеры боевого прогона (2026-11-20)

**Что сделано.** Сведена итоговая документация вехи G10 (ADR-004 уже описывал решения —
дополнен **фактами боевого прогона** и **расхождениями «план → реализация»**).

### Главное — замеры, которые отличаются от спайка (и почему это важно)

Сняты с открытого WS-потока панелью (`temp/g10deploy/measure_prod.py`, окно 12 с, прод):

| Показатель | Спайк G10.0 | **Боевой прогон** | Причина расхождения |
|---|---|---|---|
| Размер кадра | 24.8–36.5 КБ | **~101 КБ** (min 100.7 / max 105.2) | Спайк — ландшафтный 480p; реальный экран **портретный** 854×1850 |
| Фактический fps | ориентир 3 | **1.97** | Стоимость `takeScreenshot+encode+send` добавляется **до** паузы `frameIntervalMs()`; на крупном кадре дороже |
| Интервал кадров | 300 мс | avg **528** мс (min 54 / max 1053) | Пачки + пропуски по `errorCode=3` |
| Трафик | 0.6–0.9 Мбит/с | **1.65 Мбит/с** | Следствие крупного кадра |

**Ключевой вывод:** `max-width = 854` ограничивает **только ширину**, поэтому портретный
экран даёт в **~3.85 раза** больше пикселей. Ограничивать надо **длинную сторону** →
техдолг **№38**. Заявленные ранее «3 fps» — это **лимит платформы**, а не фактическая
производительность.

### Что ещё зафиксировано в ADR-004 (раздел «G10.4»)

- **Расхождения «план → реализация»** с причинами: кадр — **сырой JPEG** без заголовка
  (заголовок из плана оказался лишним); пакет `remote/agent/` — **плоско**; состояния —
  `IDLE→CONNECTING→STREAMING→CLOSED` (без `HANDSHAKE`/`CLOSING`); свайп — **одна
  `StrokeDescription`** + атомарный `move` (безопаснее потока «точек»); TTL-проверка — в
  цикле сессии, а не в отдельном воркере.
- **Сверх плана:** `RemoteSessionRegistry`, `RemoteSessionHandshakeInterceptor`, HMAC-исключение
  для `wss`, лимит сообщения у контейнера Tomcat.
- **Итог вехи:** E2E на проде `PENDING → ACTIVE (0 с) → кадр 67 691 Б JPEG → ввод → CLOSED/STOP`,
  Device Owner сохранён, backend **312** / Android **88** тестов, APK 4.46 МБ.

### Документы, обновлённые в G10.4

| Документ | Что добавлено |
|---|---|
| `memory-bank/adr-004-remote-control-transport.md` | Раздел **«G10.4»** (замеры + расхождения + дефекты), статус вехи в шапке, следствия «план→факт», новый триггер пересмотра (площадь кадра) |
| `memory-bank/progress.md` | §1: строка **«Удалённое управление (G10)»**, тесты **224→312**, Flyway **V1..V29**; техдолги **№37**, **№38** |
| `memory-bank/techContext.md` | **Замеры боевого прогона** (рабочие цифры) + предупреждение про `wss`/8 КБ |
| `memory-bank/systemPatterns.md` | §6.11 — статус **«реализовано и проверено»**, R20 ✅, два инварианта транспорта |
| `activeContext.md` | Шапка + этот раздел §0.0.76 |

> **Актуальнее (§0.0.77/§0.0.78, G10.4-бис):** тесты backend **319**, Android **89**;
> Flyway **V1..V30** (V30 **применена**). Таблица выше — срез на момент G10.4.

**Проверено:** структура документов не сломалась (скрипт `temp/g10deploy/doccheck.py`:
0 дублей заголовков и 0 нарушений порядка в `progress/adr-004/systemPatterns/techContext/03-api-contracts`;
в `activeContext` — только предсуществующие повторы `### Валидация` по стилю документа).
При перестановке блоков §0.0.74/§0.0.75 сверено с бэкапом: **состав строк идентичен** (0 потерь).

---


## 0.0.75. G10 — выкатка на прод и прогон на устройстве: 4 реальных дефекта найдены и исправлены (2026-11-20)

**Что сделано.** По решению владельца (вариант «а») G10 выкачан на **боевой контур**
`hmdm.qrity.kz` (192.168.2.100) и **проверен на живом устройстве** `RF8N90KMN9J`
(= `test3` на проде, api=31, Device Owner).

**Почему это было необходимо.** На проде уже был **G10.1** (backend-часть), но
**отсутствовали G10.1b (R20 WebSocket) и G10.3 (панель)**; `REQUIRE_SIGNATURE=true`.
Статическая проверка и локальный синтетический E2E (проведён ранее) подтверждали конвейер,
но **не видели трёх дефектов, которые проявляются только на живом канале**.

### Дефекты, найденные прогоном на устройстве

| # | Дефект (мой код) | Симптом | Исправление |
|---|---|---|---|
| 1 | `sendCommandToDevice` публиковал **не в тот MQTT-топик** (`publishCommand` → `qmdm/commands/<id>`), тогда как клиент подписан на топик `<id>` и разбирает `{"messageType","payload"}` | Сессия **навсегда `PENDING`**; устройство не приходит; в логе — ни следа ошибки (публикация «успешна», просто её никто не слушает) | `sendCommandToDevice` → `publishPushMessage` + `SENT`/`sentAt`; polling-fallback (`GET /rest/notifications/device/{n}`) сохранён |
| 2 | **HMAC-фильтр отклонял WS-рукопожатие панели** (`Upgrade` не был исключён, а `REQUIRE_SIGNATURE=true`) | Панель получала **401** на `wss` — при этом браузер **физически не может** отправить `X-Signature`/`X-Timestamp` при открытии WebSocket | `HmacSignatureFilter.isWebSocketUpgrade()` → `Upgrade: websocket` не требует подписи. Аутентификация не ослаблена: устройство предъявляет одноразовый токен (полученный по HMAC-подписанному `claim`), панель — одноразовый тикет JWT-контура; оба проверяются **до** открытия соединения (constant-time, привязка к сессии, роль из БД). +2 теста, включая «обманку» `Upgrade: h2c` (не проходит) |
| 3 | Побочный эффект №2: тикет тратился на отклонённом рукопожатии | Выглядело как «тикет уже использован» | Устранён дефектом №2 |
| 4 | **Лимит буфера сообщений не применялся к контейнеру**: `MAX_MESSAGE_SIZE` существовал только как «мёртвая» константа, Tomcat оставался с дефолтом **8 КБ** | Соединение рвалось **сразу после открытия**: `No async message support and buffer too small. Buffer size: [8,192], Message size: [134,708]`. Панель видела лишь «сессия не активна» — настоящая причина была только в логе сервера. Замер ADR (25–37 КБ) относился к **ландшафтному** 480p; реальный портретный кадр 854×1850 q60 = **131 КБ** | `RemoteWebSocketConfig`: бин `ServletServerContainerFactoryBean` — `maxBinaryMessageBufferSize = 2 МБ`, `maxTextMessageBufferSize = 64 КБ` |

**Почему их не поймали раньше (честно).** Обработчик, реестр и интерсептор работали
корректно **по отдельности**; ломались **маршрутизация push** и **лимит контейнера** — ровно
те вещи, которые проверяются только при реальном соединении. Это подтверждает правило §3.0:
прогон на тестовом устройстве обязателен и является **полной** проверкой клиента и канала.

### Итоговый сквозной прогон (боевой контур, реальное устройство)

```
1) login OK (ROLE_ADMIN)
2) сессия id=5 → PENDING, inject=true, fps=3
3) устройство подтвердило готовность: ACTIVE (через 0 с)
4) ticket OK (43 симв.)
5) кадр с устройства: 67 691 байт, JPEG=True     ← настоящий кадр экрана
6) ввод на устройство отправлен (key=notifications)
7) stop: HTTP 200 → CLOSED/STOP
8) итог: status=CLOSED closeReason=STOP
ИТОГ: ВСЁ ПРОШЛО
```

**Регрессии — нет:** `Device Owner` сохранён (`DeviceOwner,Affiliated`), APK обновлён по
совпадающей подписи (`c8a2e9bc…`, `adb install -r` → Success), `capabilities=161`
(снимок + жесты), `Serial number: RF8N90KMN9J`, `Logs are uploaded`, `SendDeviceInfo HTTP 200`,
локации уходят. Единственное WARN — известный предсуществующий дефект Samsung
(«password minimums»), не связанный с G10.

**Выкатка (порядок взят из проекта, не изобретён):** бэкап `/home/hmdm/g10_backup_20261120_062301`
→ запись 37 файлов → `md5sum -c` (`MD5_ALL_OK`) → safety-теги `qmdm-{backend,frontend}:pre_g10_20261120_062301`
→ `docker compose build --print` + `buildx bake --allow=network.host` → `up -d --no-deps`
→ ожидание `healthy`. **Секреты не выкатывались:** `application.yml` (общий секрет),
`docker-compose.yml`, `frontend/nginx.conf`, `frontend/Dockerfile` исключены и проверяются
preflight-ом. Дополнительно установлено: **правка `application.yml` для G10 не нужна** —
`qmdm.remote.*` никто не читает через `@Value`, настройки живут в `app_settings`
(`RemoteSessionSettingsService`) с дефолтами в коде.

**Откат:** `bash /tmp/g10deploy/rollback.sh /home/hmdm/g10_backup_20261120_062301 20261120_062301`.

**Инфраструктурное замечание.** FortiClient VPN до прода **дважды отваливался посреди
выкатки** (SSH «banner exchange time out»), из-за чего `apply.sh` прерывался. При этом
`docker buildx bake` на сервере **продолжал выполняться** — поэтому состояние проверялось
**заново по факту** (образы, `healthy`, лог, наличие классов в jar), а не по выводу
прерванной команды. Это правило стоит соблюдать и впредь: вывод оборванной команды —
не доказательство.

**Тесты после правок:** backend **312 (+2)**, 0 падений (`HmacSignatureFilterTest` +2:
WS-исключение и «обманка» `h2c`); Android **88**, 0 падений; lint 0; APK 4.46 МБ.

---


## 0.0.74. G10.3 — панель удалённого управления (UI) (2026-11-19)
**Сделано:** UI панели для сессий удалённого управления — **G10.3**. По правилу
`06-frontend-modern-web.md` перед написанием выполнен обязательный `search` → `retrieve`
(`dialog`, `platform-controls-dismiss-dialog`, `drag`, `efficient-background-processing`).

| Артефакт | Роль |
|---|---|
| `api/remoteSessions.ts` | RT1–RT4: `useDeviceRemoteSessions`, `useRequestRemoteSession`, `useStopRemoteSession`, `fetchRemoteStreamTicket`, `buildViewerStreamUrl` (`https→wss`) |
| `hooks/useRemoteStream.ts` | поток кадров + отправка ввода; `Blob` → `createObjectURL` с **отзывом предыдущего** адреса; снятие обработчиков до `close()` |
| `components/remote/remoteControlProtocol.ts` | сборка сообщений ввода (зеркалит клиентский протокол): `tap`/`drag`/`key`/`text` |
| `components/remote/RemoteScreenView.tsx` | экран + нормирование координат (`clientX/rect.width`), порог 8 px → **один атомарный** drag, IME-safe ввод текста |
| `components/remote/RemoteSessionDialog.tsx` | окно сессии: **подтверждение** (сессия видима на устройстве), `lightDismiss` выключен, `key={session.id}` |
| `components/remote/RemoteControlPanel.tsx` | запрос/статус/остановка сессии, объяснение отказов сервера (`409`/`403`) |

Плюс: тип `remote.session` в `api/events.ts` (+ инвалидация `['remote-sessions']`, `['audit']`),
типы `RemoteSession`/`RemoteSessionRequest`/`RemoteStreamTicket`, встраивание в
`DeviceDetail.tsx` (`isAdmin` + `canWatch`).

**Найден и исправлен РЕАЛЬНЫЙ дефект безопасности (в моём коде G10.2).** Панель при
протаскивании отправила бы поток «точек», а клиент выполнял **каждую точку как тап** —
то есть нажатие **случайных кнопок** на устройстве (включая необратимые). Исправлено:
- `TYPE_MOVE` теперь несёт **обе точки** (`x`,`y` → `toX`,`toY`,`d`); сообщение без конца
  жеста **отклоняется** (`parse → null`), а не превращается в тап;
- `TYPE_UP` — **no-op** (было: тоже тап ⇒ **двойное нажатие** на устройстве);
- длительность жеста зажимается (`50…5000 мс`).

**Проверено:** Android **88 тестов (+7), 0 падений** (новые: `dragWithoutTargetIsRejectedInsteadOfBecomingTap`,
`singlePressProducesExactlyOneGesture`, `dragIsOneSwipeFromSourceToTargetNotManyTaps`,
`dragDurationIsClampedToSafeRange`, `buildsMessagesThatParseBack`, `parsesUpAsNoOpGesture`,
`closeReportsBeforeClosingTransport`); **lint 0 ошибок**, APK **4.46 MB** (не вырос).
Backend **310 тестов (+5)**: `RemoteSessionWebSocketHandlerTest` — регистрация соединений,
отказ без атрибутов, право на ввод, кадр от панели, лимит размера.
Frontend: `tsc` **0 ошибок**, `eslint` **0 проблем**, `vite build` ✅ (58.7 с).
**Найдены и исправлены 2 lint-дефекта** (правило `react-hooks/set-state-in-effect`):
синхронный `setState` в теле эффекта (перенесён в асинхронную `open()`) и сброс состояния
через эффект (заменён на `key={session.id}`).

### Выкатка на прод (вариант «а») — ВЫПОЛНЕНА, прогон на устройстве ПРОЙДЕН ✅

**Решение владельца:** выкатывать на прод (вариант «а»), затем прогон на устройстве.

**Разведка прода (read-only, `temp/g10deploy/recon*.sh`):**

| Проверка | Факт |
|---|---|
| Хост | `hostname=hmdm`, `/home/hmdm/qmdm`, IP `192.168.2.100` = публичный `hmdm.qrity.kz` |
| До выкатки | G10.1 (backend) был, **G10.1b (R20) и G10.3 (панель) — НЕТ**; V29 уже применена |
| `REQUIRE_SIGNATURE` | `true` (HMAC обязателен для `/rest/**`) |
| nginx | `/rest/` уже с `Upgrade`/`Connection upgrade` — правка конфига не понадобилась |

**Выкатка (порядок принят из проекта: бэкап → запись → md5 → safety-теги → bake → up → healthy):**
бэкап `/home/hmdm/g10_backup_20261120_062301`, safety-теги `pre_g10_20261120_062301`,
37 файлов, `MD5_ALL_OK`, preflight `PREFLIGHT_OK`. Секреты не выкатывались
(`application.yml`, `docker-compose.yml`, `nginx.conf` исключены; `application.yml` вообще не
требовался — `qmdm.remote.*` никто не читает, настройки в `app_settings`).
Инструменты: `temp/g10deploy/{recon*,pack.py,upload.py,check.py,deploy.py,sshrun.py,apply.sh,rollback.sh,verify*,state.sh,diag.sh,e2e_prod.py}`.

**Прогон на устройстве `RF8N90KMN9J` (test3) — нашёл 4 реальных дефекта, все исправлены:**

| # | Дефект | Как проявился | Исправление |
|---|---|---|---|
| 1 | **Push уходил не в тот топик**: `sendCommandToDevice` → `publishCommand` → `qmdm/commands/<id>`, а клиент подписан на `<id>` и ждёт `{"messageType","payload"}` | сессия навсегда `PENDING`, устройство не приходило | `sendCommandToDevice` теперь `publishPushMessage` (+`SENT`/`sentAt`, polling-fallback сохранён) |
| 2 | **HMAC-фильтр рубил WS-рукопожатие панели** (`REQUIRE_SIGNATURE=true`; браузер не может слать `X-Signature`) | панель получала **401** на `wss` | `HmacSignatureFilter`: `Upgrade: websocket` не требует подписи (аутентификация — одноразовый токен/тикет в `HandshakeInterceptor`); +2 теста, включая «обманку» `Upgrade: h2c` |
| 3 | **Тикет расходовался при выдаче, а `wss` не поднимался** | выглядело как «тикет уже использован» | устранено дефектом №2 (тикет доходит до WS) |
| 4 | **Лимит буфера Tomcat (8 КБ) не применялся** — константа `MAX_MESSAGE_SIZE` была «на бумаге» | соединение рвалось сразу: `No async message support and buffer too small. Buffer size: [8,192], Message size: [134,708]` | `RemoteWebSocketConfig`: `ServletServerContainerFactoryBean` c `setMaxBinaryMessageBufferSize(2 МБ)` и `setMaxTextMessageBufferSize(64 КБ)` |

**Почему дефекты №1 и №4 не видела статика:** обработчик, реестр и интерсептор работали
корректно по отдельности — «ломались» только **маршрутизация push** и **лимит контейнера**,
которые проявляются исключительно на живом канале. Это ровно тот случай, ради которого
правило §3.0 требует прогон на тестовом устройстве.

**Итог сквозного прогона на боевом контуре (`temp/g10deploy/e2e_prod.py`):**
```
1) login OK (ROLE_ADMIN)
2) сессия id=5 → PENDING, inject=true, fps=3
3) устройство подтвердило готовность: ACTIVE (через 0s)
4) ticket OK (43)
5) кадр с устройства: 67691 байт, JPEG=True      ← реальный кадр экрана
6) ввод на устройство отправлен (key=notifications)
7) stop: HTTP 200 → CLOSED/STOP
8) итог: status=CLOSED closeReason=STOP
ИТОГ: ВСЁ ПРОШЛО
```
Плюс проверено: **Device Owner сохранён** (`DeviceOwner,Affiliated`), APK обновлён
(подпись `c8a2e9bc…` совпала → `adb install -r` Success, 08:15), `capabilities=161`
(скриншот+жесты), регрессии нет: `Serial number: RF8N90KMN9J`, `Logs are uploaded`,
`SendDeviceInfo HTTP 200`, `LocationSender: 1 items sent` (старый дефект Samsung
«password minimums» — WARN, предсуществующий).

**Тесты:** backend **312 (+2)**, 0 падений; Android **88**, 0 падений; lint 0; APK 4.46 МБ.

**Инфраструктурное замечание:** FortiClient VPN до прода дважды отваливался посреди выкатки
(SSH «banner exchange time out»); сборка на сервере при этом **продолжалась** — состояние
проверялось заново по факту (образы/healthy/лог), а не по выводу прерванной команды.

---


**Решение владельца:** выкатывать на прод (вариант «а»), затем прогон на устройстве.

**Разведка прода (read-only, `temp/g10deploy/recon*.sh`) — факты:**

| Проверка | Результат |
|---|---|
| Хост | `hostname=hmdm`, `/home/hmdm/qmdm`, IP `192.168.2.100` = публичный `hmdm.qrity.kz` (5.104.235.12) |
| Контейнеры | backend/frontend/postgres/redis/rabbitmq/mosquitto — **healthy** |
| **V29** | **уже применена** (`29\|create remote sessions\|true`), таблица `remote_sessions` есть (0 строк) |
| **G10.1 (backend)** | **уже на проде**: в jar `dto/remote/` (6), `service/remote/` (6), `controller/RemoteSession*` (1) — старые версии |
| **G10.1b (R20 WS)** | **НЕТ**: `com/qmdm/remote/` = 0, `spring-websocket` в jar = 0, в `build.gradle` нет стартера |
| **G10.3 (панель)** | **НЕТ**: `frontend/src/components/remote/` нет, `remoteSessions.ts` нет, маркеров G10 в бандле = 0 |
| `REQUIRE_SIGNATURE` | `true` (HMAC для R17–R19 обязателен) |
| nginx | `/rest/` **уже** с `Upgrade`/`Connection upgrade` → правка конфига **не нужна** |
| Устройства | `test2`, `test3` (api=31, ACTIVE), `test4` (PENDING) |
| **`application.yml`** | **правка НЕ требуется**: `qmdm.remote.*` никто не читает через `@Value` — настройки в `app_settings` |

**Подготовлено (staging, 36 файлов, `MD5_ALL_OK`):**
`temp/g10deploy/{pack.py,upload.py,sshrun.py,preflight.sh,apply.sh,rollback.sh,manifest.txt,payload.tar}`.
Порядок скопирован с принятых в проекте (`userdeploy/apply.sh`, `mapdeploy/apply.sh`):
бэкап → запись → md5 → safety-теги `pre_g10_<STAMP>` → bake (нужен `--allow=network.host`) →
`up -d --no-deps backend frontend` → ожидание healthy → проверка G10 в jar.
**Секреты не выкатываются:** `application.yml` (общий секрет), `docker-compose.yml`,
`frontend/nginx.conf`, `frontend/Dockerfile` исключены и проверяются preflight-ом.

**БЛОКЕР: канал до прода пропал.** SSH `hmdm@192.168.2.100` работал (разведка прошла), затем:
ping/TCP-22 = **False**; маршрут `192.168.2.0/24 via 10.212.134.201` есть, но **next hop недоступен**
(Fortinet SSL VPN, адаптер «Ethernet 3» `10.212.134.200/32`, полуподнятое состояние:
`ping 10.212.134.201` = False). Прод при этом жив (HTTPS `401`).
**Нужно действие владельца: переподключить FortiClient VPN** — дальше выкатка продолжится:
`python temp/g10deploy/upload.py` → `bash /tmp/g10deploy/preflight.sh` → `bash /tmp/g10deploy/apply.sh`.
Устройство `RF8N90KMN9J` подключено, локальный стек healthy.

---


### Локальная сквозная проверка R20 (без живого устройства) — найдены 2 реальных дефекта

Конвейер `claim → WS → кадр → ввод → закрытие` проверен **на локальном стеке**
синтетическим устройством + панелью (`temp/g10e2e/e2e_r20.py`; секреты не печатаются).
Это дало то, чего не давали части-по-отдельности:

| # | Дефект | Как проявился | Исправление |
|---|---|---|---|
| 1 | **`registry.register()` вообще не вызывался** | рукопожатие проходит, сокеты открыты, но кадр **не доходил до панели**: пересылка искала соединение по `sessionId` и не находила | `RemoteSessionWebSocketHandler.afterConnectionEstablished()` — регистрация при открытии (интерсептор не мог: он работает **до** создания `WebSocketSession`) |
| 2 | **Закрытие канала раньше отчёта** | сервер видел обрыв транспорта первым и помечал сессию `FAILED`/`ERROR`, а отчёт о закрытии получал **404** — штатный «Стоп» выглядел как поломка | `RemoteControlSession.close()`: сначала `notifyClosed()` (отчёт на сервер), **потом** `transport.close()` |

**Почему это не увидели тесты:** тестировались рукопожатие и реестр **по отдельности**
(обе части работали), а связка «обработчик → реестр» и **порядок** закрытия не проверялись.
Добавлены: `RemoteSessionWebSocketHandlerTest` (**5 тестов**, включая `connectionIsRegisteredSoFramesCanReachViewer`
и отказ без атрибутов) и `closeReportsBeforeClosingTransport`.

**Итог локального прогона:** `ВСЁ ПРОШЛО` — шаги 1–8 (login → сессия `PENDING` → `claim` →
`ticket` → кадр 15 Б устройство→панель → ввод панель→устройство → `close` 200 →
состояние `CLOSED`/`STOP`). Backend **310 тестов (+5)**, Android **88 (+7)**; после правок
пересобраны и перепроверены (APK **4.46 MB**, lint 0).

---


## 0.0.73. G10.1b — серверный WebSocket (R20) + замыкание конвейера клиента (2026-11-19)

**Сделано:** конвейер удалённого управления **замкнут** — от запроса сессии до кадров и ввода.

**Backend (R20):**

| Компонент | Роль |
|---|---|
| `RemoteSessionRegistry` | реестр **живых соединений** (in-memory): два конца сессии (`DEVICE`/`VIEWER`), пересылка кадров/ввода, **замена** старого соединения новым, автозакрытие обоих при закрытии сессии |
| `RemoteSessionWebSocketHandler` | маршрутизация: кадры (binary) — **только от устройства**, ввод (text) — **только от панели и только при праве**; лимиты 2 МБ / 4096 символов |
| `RemoteSessionHandshakeInterceptor` | **аутентификация рукопожатия**: устройство — одноразовый `token` (SHA-256 + **constant-time**), панель — одноразовый `ticket` + `sessionId`; роли читаются **из БД** (путь в публичном `/rest/**`, где `SecurityContext` пуст) |
| `RemoteWebSocketConfig` | «голый» `WebSocketHandler` (**не STOMP**), регистрация на `/rest/remote/stream` |
| RT4 `POST /api/remote-sessions/{id}/ticket` | выдача одноразового тикета панели (браузер не может слать `Authorization`), с проверкой роли/живости **до** выдачи |
| `RemoteSessionService` | +`findById`, +`findByPresentedToken` (поиск по индексу + constant-time сверка), +`closeByTransportLoss`, +`assertStreamAccessible`; закрытие сессии **сразу закрывает оба соединения** |

**Клиент (замыкание конвейера):** `RemoteSessionGateway` (интерфейс) +
`ServerRemoteSessionGateway` (HMAC + **fallback на вторичный сервер**; различает «сервер
отказал» (`403`/`409`) и «связь не удалась»), `RemoteControlService.runSession()` —
`claim` → токен → `wss` → кадры → **отчёт о закрытии**, `createSession()` под
`@RequiresApi(30)`, `ServerServiceKeeper.baseClient()` — общий TLS-профиль и интерцепторы
для REST и WS.

**Три собственные ошибки, найденные и исправленные:**
1. **Contract Guard поймал RT4** — ожидаемо: новый эндпоинт меняет форму API. Порядок §7.3
   соблюдён (реестр → реегенерация снимка → дифф). Дифф: **+7 маршрутов, 0 удалений**.
2. **Lint нашёл 3 `NewApi`-дефекта** (вторая волна): `AccessibilityFrameSource` (API 30),
   `AccessibilityInputSink` (API 24), `getRealMetrics` (API 17) при `minSdk 16` — закрыто
   `@RequiresApi` + `SDK_INT`-ветками (в т.ч. `getMetrics` для API 16).
3. **Ошибка в `buildClient`**: новый «чистый» OkHttp-клиент **потерял бы**
   `SignatureInterceptor` — исправлено на `newBuilder()` от базового клиента (иначе подпись
   запросов молча пропала бы, и ошибка проявилась как непонятный отказ сервера).

**Проверено:** backend **305 тестов (+23)**, 0 падений (`RemoteSessionRegistryTest` 11,
`RemoteSessionHandshakeInterceptorTest` 12) — проверяются **отказы**: чужой/просроченный
токен, тикет другой роли, подключение к закрытой сессии, отсутствие права у оператора,
замена соединения, пересылка «в никуда». Android **81 тест (+9)**, lint **0 ошибок**,
release APK **4.46 MB**. **R8:** ключевые строки (`remote/claim`, `startRemoteControl`,
`stopRemoteControl`) и `Call<` в dex присутствуют.

**Осталось:** **G10.3** (UI панели — обязательный `search`→`retrieve`) и **G10.4** (итог).
**На устройстве не прогнано** — прогон обязателен (§3.0: одно тестовое устройство);
до него новый код проверен сборкой, тестами и анализом артефактов.

---


## 0.0.72. G10.2 — клиентская модель удалённого управления (2026-11-19)

**Сделано:** в лаунчере создан пакет `kz.qurity.mdm.launcher.remote` — вся логика сессии
разделена на **тестируемые** части (интерфейсы + чистые функции), а платформенные детали
изолированы в реализациях.

| Компонент | Роль |
|---|---|
| `RemoteControlPolicy` | чистая политика: **пейсинг** (мин. 300 мс по замеру), клампы fps/ширины, право на ввод, валидация координат, TTL |
| `RemoteControlProtocol` | разбор команд панели (**Jackson**, не `org.json` — тот не работает в JVM-тестах) |
| `RemoteControlSession` + `TimeSource` | машина состояний, цикл кадров, идемпотентное закрытие; часы подменяемы |
| `FrameSource`/`AccessibilityFrameSource` | тихий снимок `takeScreenshot` (API 30+), downscale, JPEG q60 |
| `InputSink`/`AccessibilityInputSink` | `dispatchGesture` (**успех только по callback**), `ACTION_SET_TEXT` |
| `TransportChannel`/`OkHttpTransportChannel` | `wss` на OkHttp (уже в APK ⇒ размер не растёт) |
| `RemoteControlStarter`, `RemoteControlService` | точка входа + foreground-сервис (`id 114`) с **уведомлением-индикатором** и действием «Остановить» |

**Три ошибки, найденные в процессе (и исправленные):**
1. `org.json` **не работает в JVM-тестах** («not mocked») → разбор протокола переведён на
   **Jackson** (он уже в APK); без этого 12 тестов протокола были бы невозможны.
2. `SystemClock`/`Build`/Android-константы в чистой логике делали сессию непроверяемой →
   введён `TimeSource`, а коды клавиш вынесены в `InputSink` (Android-константы остались
   только в реализации).
3. Потоки в тестах давали **недетерминированный** результат (тест «ввод доходит» падал
   из-за гонки) → двойник канала доставляет сообщения **сразу после открытия**, а часы
   ограничивают число итераций: тест стал детерминированным.

**Проверено без устройства:** `compileMasterReleaseJavaWithJavac` ✅; **unit-тесты 72 (+40)**
(политика 15, протокол 12, сессия 13 — все 0 падений); `assembleMasterRelease` ✅ —
**APK 4.45 MB** (было 4.44; +0.01 MB — переводы строк G10 в 13 локалях),
`RemoteControlService` и DTO `RemoteClaim*`/`RemoteClose*` в `mapping.txt` под своими
именами, `Call<` в dex присутствует; **`lintMasterRelease` — 0 ошибок** (нашёл и закрыл
3 реальных дефекта, см. ниже).

**Четвёртая находка (lint, 3 дефекта — исправлены):**
1. `startForegroundService` требует API 26 при `minSdk 16` → ветвление `SDK_INT >= O`.
2. `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` требует API 34 при `targetSdk 30` → тип FGS и
   разрешение убраны (targetSdk 30, как у `LocationService`; понадобятся при подъёме до 34).
3. `MissingTranslation` для 5 новых строк → переводы добавлены в **13** файлов локалей
   (`values-ru` — русский, остальные — английский fallback).

**Осталось (G10.1b):** подключение конвейера `claim → WebSocket → кадры → ввод` — точка
помечена `TODO(G10.1b)` в `RemoteControlService.onStartCommand`. Серверный WS-хендлер (R20)
и клиентское подключение делаются **вместе**: WS нельзя проверить без второго конца, а
«написано, но не проверено» в проекте не принимается.

---


## 0.0.71. G10.1: серверная часть удалённого управления (2026-11-19)

**Запрос владельца:** «продолжи» — после G10.0 (ADR + спайк) реализована серверная часть.

**Что сделано (миграция V29 + 11 новых/изменённых классов):**

| # | Компонент | Назначение |
|---|---|---|
| 1 | `db/migration/V29__create_remote_sessions.sql` | таблица `remote_sessions` (секретов нет: только `token_hash`) + 4 ключа `app_settings` |
| 2 | `model/RemoteSession` | сущность: статусы, причины закрытия, `injectionAllowed`, `framesSent` (**агрегат**) |
| 3 | `repository/RemoteSessionRepository` | поиск по токену, живые сессии устройства, ретеншен |
| 4 | `dto/remote/*` (5 классов) | запрос/ответ панели, claim/close/claim-response устройств |
| 5 | `service/remote/RemoteControlPolicy` | **чистые функции**: guard'ы, клампы параметров, права на инъекцию |
| 6 | `service/remote/RemoteSessionTokenService` | одноразовый токен (SecureRandom, constant-time, в БД SHA-256) |
| 7 | `service/remote/RemoteSessionSettingsService` | несекретные параметры из `app_settings` |
| 8 | `service/remote/RemoteSessionService` | поток сессии: request → claim → close/stop |
| 9 | `controller/RemoteSessionController` | RT1–RT3 (панель) |
| 10 | `HmdmPublicApiController` | R17–R19 (устройства), **аддитивно** |
| 11 | `model/Command` + `DeviceService` | команды `START\|STOP_REMOTE_CONTROL` + push-маппинг |
| 12 | `AuditService`, `DomainEvent(P)ublisher` | аудит `REMOTE_SESSION`, SSE `remote.session` |
| 13 | `job/RemoteSessionWatchdogJob` | добивание «вечных» сессий по TTL + ретеншен |
| 14 | `SecurityConfig` | правила сессий **выше** общих `/api/devices/**` |
| 15 | `application.yml` | блок `qmdm.remote.*` |

**ДВА ДЕФЕКТА, НАЙДЕННЫХ В СОБСТВЕННОМ КОДЕ (и почему это важно):**

1. **NPE от `Map.of` с `null`-значением.** `Map.of("sessionId", session.getId())` падал,
   если идентификатор ещё не присвоен (сущность не дошла до flush). Поймано **тестами**
   (3 падения из 38). Исправлено на `LinkedHashMap` — в трёх местах. В проде это выглядело бы
   как «сервер сломался» уже **после** создания сессии.
2. **Порядок правил в `SecurityConfig` — реальная дыра в правах.** Правила для сессий я
   сначала добавил **ниже** общих `/api/devices/**`. Spring Security применяет **первое
   совпавшее** правило, поэтому роль VIEWER прошла бы по общему «GET — все роли» и получила
   бы доступ к живой истории сессий. Правила перенесены **выше**; это зафиксировано в
   `03-api-contracts.md` §4.10 как **часть контракта**.

**Проверки:**

| Проверка | Результат |
|---|---|
| `compileJava` | ✅ BUILD SUCCESSFUL |
| Тесты backend | ✅ **282, 0 падений** (+38 новых: политика 15, сервис 16, токены 7) |
| Contract Guard | ✅ снимок перегенерирован, дифф — **6 добавлений, 0 удалений** |
| **V29 на живой БД** | ✅ `BEGIN; V29; ROLLBACK` → `TABLES=1`, `KEYS=4` (данные не тронуты) |

**Что осталось и почему осознанно отложено:**

- **G10.1b (R20, WebSocket-поток).** `spring-boot-starter-websocket` **отсутствует**
  в offline-кэше Gradle (сеть для скачивания есть — проверено, HTTP 200), но **WS-хендлер
  невозможно проверить без второго конца**: написать его сейчас означало бы получить
  «работает, но не проверено». По правилам проекта такой код не принимается. Делается вместе
  с клиентом (G10.2), где проверка проходит **обоими концами**.
- **G10.2** (Android) ✅, **G10.3** (панель) ✅, **G10.4** (документы) — осталось.

**Побочная находка (не мой код):** контейнеры `qmdm-postgres`, `qmdm-redis`, `qmdm-rabbitmq`,
`qmdm-mosquitto` были **остановлены** (`Exited (255)`, ~1 час) — backend не мог подключиться
к БД. Dev-контур поднят (`docker compose up -d ...`), далее `qmdm-backend` — **healthy**.

---

## 0.0.70. G10.0: спайк на живом устройстве — FPS, rate-limit, жесты, доступ к узлам (2026-11-19)

**Запрос владельца:** «телефон подключен приступай». Выполнен **G10.0-спайк** (замеры на
`RF8N90KMN9J`), код конвейера ещё не писался.

**Метод.** Временный прибор `remote/spike/RemoteControlSpike` был вызван из
`CheckForegroundAppAccessibilityService.onServiceConnected()` (запуск один раз на процесс —
точка выбрана потому, что `adb install -r` гарантированно перезапускает процесс и заново
биндит сервис). Замеры шли в `BackgroundRunner` (не в главном потоке), логи — тег `QMDM_SPIKE`.
**После замеров прибор удалён из кода** — инструмент захвата экрана в Device Owner-приложении
не оставляем.

**Гейт безопасности (проверен ДО установки).** Приложение — **Device Owner + Affiliated**,
поэтому установка APK с другой подписью уничтожила бы Device Owner (`uninstall` старых данных).
Проверено `apksigner`: подпись установленного APK = `c8a2e9bc…` = подпись локального keystore
(`C:\keystore\samsung.platform`). Все прогоны шли **только release-APK** (`adb install -r`),
debug-сборку на устройство **не ставили** (её debug-подпись != `c8a2e9bc…`).

### Результаты (зафиксированы в ADR-004 §«Спайк G10.0»)

| Метрика | Значение |
|---|---|
| `takeScreenshot` 480p → downscale → JPEG q60 | **113–153 мс**, кадр **24.8–36.5 КБ** |
| FPS цикла | 6.5–8.8 (при пейсинге), трафик при 3 fps ≈ **0.6–0.9 Мбит/с** |
| `rateLimit`: без паузы / 250 мс / 300 мс | **1/10** / 10/10 / **10/10 стабильно** |
| `dispatchGesture` без `canPerformGestures` | `dispatched=true`, **callback НЕ пришёл** |
| `dispatchGesture` с `canPerformGestures` | **`completed=true`** |
| Узлы `com.android.settings` при `packageNames`-фильтре | **доступны** (дерево видно) |
| `capabilities` без/с атрибутом | **129 / 161** (разница `+32` = бит жестов; `getCapabilities()` даёт тот же флаг в наборе 1229/1661) |
| Device Owner после прогонов | **сохранён** |
| Регрессия приложения | нет: MQTT `connect success!`, `Configuration updated`, `Logs are uploaded` |

### Два открытия, которых не было видно в статике

1. **Платформенный rate-limit `takeScreenshot`.** Подряд идущие кадры отклоняются с
   `errorCode=3`. Наивный цикл «снимай как можно чаще» даёт **1 кадр из 10** (10 %!).
   Безопасный интервал — **250–300 мс** ⇒ рабочая частота сессии **3 fps**.
   `errorCode=3` обрабатывать как **backpressure** (снизить fps), не как сбой сессии.
2. **`dispatchGesture()` возвращает `true`, даже когда жест не выполнен.** A/B-доказательство:
   при `canPerformGestures=false` метод вернул `true`, но **callback не пришёл вообще**
   (таймаут 5 с) — жест не доставлен. Вывод: доставку определять **только по
   `GestureResultCallback`** (`onCompleted`/`onCancelled`), а не по `boolean`.
   Это исправляет мою же прежнюю формулировку «молча отклоняется» на точную:
   отклонение происходит, но **не по коду возврата**.

### Что сделано по итогам спайка

| # | Действие |
|---|---|
| 1 | `res/xml/accessibility_service_config.xml`: добавлен `android:canPerformGestures="true"` **с комментарием-доказательством** (A/B-цифры) — чтобы никто не удалил атрибут «как неиспользуемый» |
| 2 | Прибор `RemoteControlSpike` **удалён**; `onServiceConnected` вернулся к исходному виду |
| 3 | `.clinerules/01-android-client.md`: §2.14 дополнен (callback вместо boolean, `packageNames` не блокирует), добавлен **§2.15** (пейсинг конвейера, 3 fps), обновлён чек-лист §4 |
| 4 | `adr-004` §«Спайк»: процедура заменена **фактическими результатами** + честный список непроверенного |
| 5 | `progress.md`: техдолг **№35 закрыт** (узлы доступны), добавлен **№36** (rate-limit — учтён как требование, не дефект) |
| 6 | `techContext.md`: фактические `capabilities=1661` + таблица замеров |

### Что честно осталось непроверенным (закрывается в G10.2)

- `ACTION_SET_TEXT` с **реальным вводом** в чужое поле (в момент замера узла в фокусе не было).
- Свайп с `willContinue=true` + `continueStroke()` (проверялся одиночный штрих).
- CPU/батарея под нагрузкой и поведение `FLAG_SECURE` (чёрный кадр).

**Валидация:** release APK **4.44 МБ** (`BUILD SUCCESSFUL`), unit-тесты **32/32** (0 failures),
`dumpsys accessibility` → `capabilities=1661` / `canPerformGestures=true`,
`dpm list-owners` → `DeviceOwner,Affiliated`.

---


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

## 0.0.69. G10 (удалённое управление): проектирование завершено, принят ADR-004 (2026-11-19)

**Задача (владелец, из развилки по §1.1):** «Принять правку §1.1 как в предложении
(1.1.1/1.1.2/1.1.3) + G10 строим на `RemoteControlService`». Выполнено **проектирование**
(G10.0); код не писался. Владелец утвердил именно этот вариант, отклонив два альтернативных
(сессия внутри accessibility-сервиса; «сначала только спайк»).

**Что было вопросом.** Правило `01-android-client.md` §1.1 запрещало **любые** новые
`Service`/`IntentService`/`AlarmManager`. Владелец спросил: какое решение возможно, если
правило снять, и каким оно было бы без ограничений вовсе.

**Ответ (доказан фактами кода, не рассуждением):**

1. **В проекте уже 6 сервисов и 2 foreground-сервиса.** `LocationService.java:131`
   `startForeground(...)` + `MqttService.java:726` `startAsForeground()`; плюс
   accessibility/`directBootAware`/AIDL-сервисы. Вход — `ServiceHelper.startForegroundService`.
   То есть абсолютный запрет §1.1 **уже расходился с кодовой базой**.
2. **Запрет бил по форме, а не по цели.** §1.1 — раздел про **скрытую фоновую** работу;
   он запрещает `Service`/`AlarmManager`/`AsyncTask`/`Thread`, потому что те позволяют
   работать «невидимо и неизвестно сколько». Интерактивная сессия — **противоположность**:
   инициирована человеком, нужна сейчас, видима, ограничена по времени, её смерть
   протоколируется. Скилл `android-workmanager-notifications` (API Choice Matrix):
   «User-visible ongoing task that must keep running immediately → **foreground service**».
3. **Вывод:** §1.1 запрещал **правильный** инструмент и толкал к неправильному
   (долгая сессия в WorkManager всё равно реализуется через `setForeground()` — то есть
   это и есть FGS, только с лишним слоем).

**Сделано в этом изменении (документы; поведение продукта не менялось):**

| Файл | Правка |
|---|---|
| `memory-bank/adr-004-remote-control-transport.md` | **создан**: решения, отклонённые варианты, архитектура, спайк, безопасность, последствия, триггеры пересмотра |
| `.clinerules/01-android-client.md` | **§1.1 переписан**: 1.1.1 фон (запрет сохранён) / 1.1.2 существующие сервисы (не переводить «ради правила») / 1.1.3 интерактивная сессия (6 обязательных признаков); **§2.14** — инъекция жестов; **§3** и чек-лист §4 согласованы |
| `.clinerules/03-api-contracts.md` | **§4.10** — контур G10 (R17–R20, RT1–RT3, guard'ы, таблица `remote_sessions`, аудит, SSE) помечен как **планируемый** |
| `.clinerules/04-security-mdm.md` | **§3.1** — сессии с инъекцией отнесены к опасным операциям + 6 правил; чек-лист §8 дополнен |
| `memory-bank/progress.md` | шапка, roadmap G10 (✅ проектирование / ⏳ спайк), **техдолг №35** |

**Ключевые решения ADR-004 (и почему именно они):**

| Решение | Почему |
|---|---|
| **WebSocket `wss://` через nginx 443**, кадры JPEG | Порт не добавляется; `okhttp3.WebSocket` уже в APK (OkHttp 4.12) ⇒ **0 роста APK**; один двусторонний канал |
| **`takeScreenshot()`**, не `MediaProjection` | `MediaProjection` показывает **диалог согласия у экрана**, Device Owner его **не снимает** (публичного API нет) ⇒ для безлюдного киоска неприменим |
| **`dispatchGesture` + `ACTION_SET_TEXT`**, не `INJECT_EVENTS` | `INJECT_EVENTS` — `signature\|privileged`; обычному приложению **не выдаётся**, `pm grant` не помогает |
| Агент **в лаунчере**, сессия в **`RemoteControlService`** (FGS, id 114) | Нет второго APK/R8/CI-контура; переиспользует `SettingsHelper`/`ServerServiceKeeper`/`RemoteLogger` и уже включённый accessibility-сервис; уведомление = **встроенный индикатор** |

**Что признано честно (не «замазано»):**

- **Спайк не выполнен.** `adb devices -l` → **пустой список**: устройство `RF8N90KMN9J`
  (SM-A315F, Android 12/API 31, Device Owner) **не подключено**. FPS/трафик/CPU **не выдуманы** —
  в ADR-004 лежит готовая процедура из 12 замеров (пороги: ≥ 2.5 fps, ≤ 60 КБ на кадр 480p q60,
  ≤ 1.5 Мбит/с, ≤ 25 % CPU). Параметры сессии (fps/качество) **подтверждаются спайком**, решения
  (кодек/транспорт/инъекция) от цифр не зависят.
- **Найдено ограничение — техдолг №35.** `accessibility_service_config.xml` содержит
  `packageNames="com.sec.android.app.launcher,com.android.systemui"`. `dispatchGesture`
  от фильтра не зависит, но **`ACTION_SET_TEXT` требует узла в фокусе целевого приложения** ⇒
  ввод текста в произвольные приложения **может не работать**. Развилка (расширять
  `packageNames` против «жесты + клавиши без текста») решается **по результату замера**, а не
  априори; менять `packageNames` «на всякий случай» запрещено.

**Почему правка §1.1 — уточнение, а не ослабление.** Запрет §1.1.1 остался дословно для
**фоновой** работы. Добавлены: перечень уже существующих сервисов (их запрещено «оптимизировать»
в WorkManager) и узкое исключение с **шестью обязательными признаками** (не самозапуск,
видимое уведомление, TTL, отчёт о завершении, стоп пользователем, watchdog). Сессия из этого
исключения не обладает **ни одним** свойством запрещённого фона.

**Следующие шаги:** ~~спайк на `RF8N90KMN9J`~~ ✅ → ~~G10.1 backend~~ ✅ → ~~G10.2 Android~~ ✅ →
~~G10.3 панель (`search`/`retrieve`)~~ ✅ → **G10.4 документы** (и прогон на устройстве).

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

**Тема: веха G10 (удалённое управление экраном) — ЗАВЕРШЕНА и задокументирована.**

G10 прошёл весь путь за сессию 2026-11-19/20: спайк (G10.0) → backend+WS (G10.1/G10.1b) →
клиент (G10.2) → панель (G10.3) → **выкатка на прод и прогон на реальном устройстве** →
**свод документации (G10.4)**.

### Результат вехи (факт)

| Итог | Значение |
|---|---|
| Сквозной прогон на проде (`hmdm.qrity.kz`, `RF8N90KMN9J`/`test3`) | `PENDING → ACTIVE (0 с) → кадр 67 691 Б JPEG → ввод → CLOSED/STOP` ✅ |
| Дефектов найдено живым прогоном | **4** (push-топик, HMAC на `wss`, «мёртвый» лимит Tomcat, потреблённый тикет) — все исправлены |
| Замеры (портретный экран) | кадр **~101 КБ**, **1.97 fps**, **1.65 Мбит/с** (спайк мерил ландшафт) |
| Тесты | backend **312**, Android **88**, lint 0, frontend `tsc`/`eslint`/`build` чисто |
| Артефакт | APK **4.46 МБ** (не вырос) |

### Что осталось открытым (техдолг, не блокирует)

- **№37** — `framesSent` пуст, если сессию остановила панель (счётчик, не статус).
- **№38** — ограничение кадра по **ширине** вместо длинной стороны → на портретных
  экранах кадр/трафик в ~3.9 раза больше. Следующий шаг по качеству картинки.
- **№34** — vendored-форк Paho 1.2.0 против 1.2.5 (смежная зона для `wss`).

### Дальше

Источник истины по планам — `progress.md` §5 (roadmap). Ближайшие кандидаты:
закрыть №38 (площадь кадра) и оценить оставшиеся пункты roadmap спринта C.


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
жения).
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
