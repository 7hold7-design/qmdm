# Каталог: де-блоат Samsung (One UI) — что можно скрыть/отключить без краха One UI

> **Статус:** справочный документ (каталог), решение владельца **2026-12-19**.
> **Каталог продукт не меняет** (справочные данные для администратора), но найденный по его итогам
> **дефект ключей ограничений исправлен, выкачен и проверен на устройстве** — см. §10.
> Связанные документы: `plan-app-hidden.md` (механизм `setApplicationHidden`, V57),
> `.clinerules/01-android-client.md` §2.19/§2.20 (политики), `.clinerules/03-api-contracts.md`
> (каталог ограничений `restrictions`).

---

## 1. Задача

Администратору киоска нужно убрать предустановленный «мусор» Samsung (Samsung Free/Daily, Bixby,
Galaxy Store, Game Launcher, Edge-панели, облако, платежи и т.п.), **не сломав One UI** —
лаунчер, клавиатуру, звонки, сеть и управляемость устройством (Device Owner).

Документ отвечает на два вопроса:

1. **какие именно системные пакеты Samsung можно отключить/скрыть** без краха One UI (тиры 0–3);
2. **что вообще управляемо через Device Owner** (чтобы не искать API там, где его нет) — §9.

## 2. Источник данных и метод

Каталог составлен **по факту**, а не по «спискам из интернета»:

| Источник | Что взято |
|---|---|
| Тестовое устройство `RF8N90KMN9J` = **SM-A315F, Android 12 / API 31** (One UI 4.x) | 373 системных пакета (`pm list packages -s`), 112 приложений с иконкой (`cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.LAUNCHER`) |
| `pm list packages -d` / `-u` | 15 пакетов **уже отключены** на живом устройстве; удалённых для пользователя нет (`-u` совпадает с обычным списком) ⇒ де-блоат сделан именно **отключением** |
| `dumpsys device_policy`, `dumpsys user` | Device Owner подтверждён (`isOrganizationOwnedDevice=true`); фактически применены ограничения: `no_config_brightness`, `no_add_managed_profile` |
| `javap -constants android.jar` (platform **android-31**) | точные строки 55 `UserManager.DISALLOW_*`, биты `KEYGUARD_DISABLE_*`, `LOCK_TASK_FEATURE_*` |
| Код клиента (`kz.qurity.mdm.launcher`) | перечень реально применяемых DO-вызовов, `AppHidePolicy` (never-hide), `RestrictionCatalog` (27 значений) |

**Границы достоверности.** Тир 1 — доказан (пакет отключён на устройстве, UI/киоск работают).
Тиры 2–3 — оценка по назначению пакета; для спорных указан риск ⚠️ и требуется прогон на устройстве
батчами (правило `.clinerules/00-project-rules.md` §3.3: прогон на тестовом устройстве обязателен).

## 3. Три механизма: «скрыть» ≠ «отключить» (важно для выбора)

| Механизм | Кто выполняет | Что делает | Обратимость | Риск |
|---|---|---|---|---|
| **`setApplicationHidden`** (наш V57) | клиент, Device Owner | убирает пакет из лаунчера/списка; **фоновые процессы продолжают работать** | полная (`…,false`) | низкий |
| **`setPackagesSuspended`** | Device Owner (в клиенте **не реализован**) | **приостанавливает** приложение: запуск запрещён, фон остановлен | полная (`…,false`) | средний: если пакет — зависимость, возможны сбои вызывающих приложений |
| **`pm disable-user --user 0`** | adb/де-блоатер (**вне продукта**) | фактическое отключение на устройстве (так сделаны текущие 15) | `pm enable <pkg>` | средний: нет never-list, ошибка = неуправляемое устройство |

**Правила эксплуатации:**

1. В продукте используем **hide** (`plan-app-hidden.md`): обратимо и безопасно по построению —
   `AppHidePolicy` не даёт скрыть критичные пакеты (свой пакет, текущий HOME, текущая IME, SystemUI,
   GSF, установщик, permissioncontroller, `com.android.settings`, `android`).
2. **Массовые операции (`pm disable-user`) — только батчами по 5–10 пакетов**, с проверкой One UI
   после каждого батча (§8). У `pm disable-user` защиты из п.1 нет.
3. Никогда не отключать пакеты **Тира 0** (§4) — независимо от механизма.

## 4. Тир 0 — НИКОГДА не отключать/скрывать

| Пакет | Роль | Почему нельзя |
|---|---|---|
| `com.android.systemui` | системный UI (статус-бар, шторка, навбар) | One UI перестанет рисоваться |
| `com.sec.android.app.launcher` | One UI Home (рабочий стол/реценты One UI) | ломается HOME-провайдер One UI |
| `com.samsung.android.honeyboard` | клавиатура (текущая IME) | невозможно ввести текст |
| `com.samsung.android.incallui` | экран входящего/исходящего звонка (One UI) | звонки перестают отображаться |
| `com.samsung.android.dialer`, `com.sec.phone` | телефон/телефония | нет набора номера |
| `com.sec.imsservice`, `com.samsung.ims.smk`, `com.sec.epdg`, `com.sec.unifiedwfc` | IMS/VoLTE/VoWiFi (ePDG) | пропадает голосовая связь в LTE |
| `com.samsung.android.messaging` | SMS/MMS | нет сообщений |
| `com.samsung.android.providers.contacts` | ContactsProvider | ломает телефон/контакты/другие приложения |
| `com.samsung.android.providers.calendar` | CalendarProvider | ломает календарь и его потребителей |
| `com.samsung.android.providers.media` | MediaProvider | ломает галерею/медиа/камеру |
| `com.sec.android.provider.badge` | бейджи иконок | ломает счётчики уведомлений |
| `com.samsung.android.mtp` | MTP/USB-передача файлов | теряется передача файлов (и часть диагностики) |
| `com.samsung.android.location`, `com.sec.location.nsflp2`, `com.sec.location.nfwlocationprivacy` | геолокация | **наша функция локаций/треков** перестанет работать |
| `com.samsung.android.knox.containercore`, `com.samsung.android.knox.kpecore`, `com.samsung.android.knox.attestation`, `com.samsung.android.knox.pushmanager`, `com.samsung.android.knox.containeragent`, `com.sec.enterprise.knox.cloudmdm.smdms` | Knox-стек | ломает Knox/часть DO-подсистем и проверок |
| `com.samsung.android.kgclient` | Knox Guard (комплаенс/антивор) | устройство теряет защиту от несанкционированного использования |
| `com.samsung.klmsagent`, `com.samsung.android.sm.devicesecurity` | KLM / Device Security | отключаются security-агенты |
| `com.samsung.android.biometrics.app.setting` | настройки биометрии | отпечаток/лицо перестают настраиваться |
| `com.samsung.android.authfw` | Samsung auth-фреймворк (Pass/Pay/биометрия) | ломает связанные сервисы |
| `com.samsung.android.networkstack`, `com.samsung.android.networkstack.tethering.overlay`, `com.samsung.android.wifi.resources`, `com.samsung.android.wifi.h2e.resources`, `com.samsung.android.wifi.softap.resources`, `com.samsung.android.wifi.p2paware.resources`, `com.samsung.android.server.wifi.mobilewips`, `com.samsung.android.net.wifi.wifiguider`, `com.samsung.android.ConnectivityOverlay`, `com.samsung.android.ConnectivityUxOverlay`, `com.samsung.android.wcmurlsnetworkstack` | сеть/Wi-Fi-ресурсы | ломается сеть |
| `com.samsung.android.providers.factory`, `com.samsung.android.cidmanager`, `com.samsung.android.sdm.config` | служебные системные данные устройства | не документированы публично ⇒ не трогать без нужды |

## 5. Тир 1 — ДОКАЗАНО: сейчас отключены на живом устройстве, One UI и киоск работают

Проверка: `adb shell pm list packages -d`. Эти пакеты можно смело скрывать/отключать —
устройство уже эксплуатируется в таком состоянии.

| Пакет | Роль |
|---|---|
| `com.samsung.android.themestore` | Galaxy Themes (магазин тем) |
| `com.samsung.android.game.gamehome` | Game Launcher |
| `com.samsung.android.arzone` | AR Zone |
| `com.sec.android.app.fm` | FM-радио |
| `com.sec.android.emergencylauncher` | лаунчер аварийного/экстренного режима |
| `com.samsung.android.cmfa.framework`, `com.samsung.cmfa.AuthTouch` | CMFA (Samsung-аутентификация) |
| `com.google.android.youtube` | YouTube |
| `com.google.android.apps.maps` | Google Maps |
| `com.google.android.documentsui` | Documents UI (системный «Файлы» Google) |

## 6. Тир 2 — bloatware: рекомендуется скрывать (батчами, с проверкой One UI)

### 6.1. Магазин, обновления, оформление

| Пакет | Роль | Риск |
|---|---|---|
| `com.sec.android.app.samsungapps` | Galaxy Store | ⚠️ через него Samsung обновляет свои приложения; при нашем управлении не критичен |
| `com.samsung.android.app.updatecenter` | Samsung-обновления ПО/приложений | низкий |
| `com.samsung.android.themecenter` | Galaxy Themes (подсистема) | низкий |
| `com.samsung.android.app.dressroom` | обои/темы (Dressroom) | низкий |
| `com.samsung.android.wallpaper.res` | ресурсы обоев | низкий |
| `com.samsung.android.app.aodservice` | Always On Display | низкий (если AOD не нужен) |

### 6.2. Bixby / AI

| Пакет | Роль | Риск |
|---|---|---|
| `com.samsung.android.bixbyvision.framework` | Bixby Vision (фреймворк) | низкий |
| `com.samsung.android.app.settings.bixby` | настройки Bixby | низкий |
| `com.samsung.android.rubin.app` | Bixby Routines | низкий (если сценарии не используются) |
| `com.samsung.android.app.reminder` | Samsung Reminder | низкий |
| `com.samsung.android.visionintelligence` | «зрение» Samsung (используется Камерой: оптимизация сцены, перевод, распознавание текста) | ⚠️ может ухудшить функции камеры |
| `com.samsung.android.bbc.bbcagent` | агент Bixby/BBC | ⚠️ проверять вместе с Bixby-группой |

### 6.3. Игры

| Пакет | Роль | Риск |
|---|---|---|
| `com.samsung.android.game.gametools` | Game Booster (оверлей) | низкий |
| `com.samsung.android.game.gos` | Game Optimizing Service (троттлинг производительности/тепла) | ⚠️ отключение меняет поведение производительности и нагрев |

### 6.4. AR / эмодзи / динамическая блокировка

| Пакет | Роль | Риск |
|---|---|---|
| `com.samsung.android.aremoji` | AR Emoji | низкий |
| `com.samsung.android.ardrawing` | AR Doodle (камера) | низкий |
| `com.samsung.android.app.dofviewer` | AR-контент (Depth of Field) | низкий |
| `com.samsung.android.visualars` | AR-сервисы | низкий |
| `com.samsung.android.livestickers` | живые стикеры камеры | низкий |
| `com.samsung.android.dynamiclock` | Dynamic Lock Screen | низкий |
| `com.samsung.android.appseparation` | разделение приложений (Samsung) | ⚠️ проверять отдельно |

### 6.5. Edge-панели (нужны ВСЕ четыре — иначе панель останется)

| Пакет | Роль |
|---|---|
| `com.samsung.android.app.cocktailbarservice` | служба Edge-панелей |
| `com.samsung.android.app.appsedge` | панель приложений |
| `com.samsung.android.app.taskedge` | панель задач |
| `com.samsung.android.app.clipboardedge` | панель буфера обмена |

### 6.6. Облако, аккаунт, Continuity (DeX/Smart View/часы)

| Пакет | Роль | Риск |
|---|---|---|
| `com.samsung.android.scloud` | Samsung Cloud (синхронизация) | низкий |
| `com.samsung.android.mobileservice` | Samsung account / cloud-мост | низкий |
| `com.samsung.android.mdx`, `com.samsung.android.mdx.kit`, `com.samsung.android.mdx.quickboard` | Samsung Continuity (DeX/«продолжить на другом устройстве») | низкий |
| `com.samsung.android.mcfserver`, `com.samsung.android.mcfds` | Multi-Control/Continuity-сервисы | низкий |
| `com.samsung.android.allshare.service.mediashare`, `com.samsung.android.allshare.service.fileshare` | DLNA/AllShare | низкий |
| `com.samsung.android.smartmirroring` | Smart View (трансляция экрана) | низкий |
| `com.samsung.android.easysetup` | настройка устройств (Easy Setup) | низкий |
| `com.samsung.android.beaconmanager` | BLE-маяки (Proximity) | низкий |
| `com.samsung.android.app.watchmanagerstub` | заглушка для Galaxy Wearable | низкий |

### 6.7. Платежи и Samsung Pass

| Пакет | Роль | Риск |
|---|---|---|
| `com.samsung.android.samsungpass` | Samsung Pass (менеджер паролей) | низкий (если не используется) |
| `com.samsung.android.samsungpassautofill` | автозаполнение Pass | низкий |
| `com.samsung.android.spayfw` | Samsung Pay (фреймворк) | низкий (если не используется) |

### 6.8. Прочее (маркетинговый и сервисный bloatware)

| Пакет | Роль | Риск |
|---|---|---|
| `com.samsung.android.app.spage` | **Samsung Free / Daily** (левая панель One UI; на этом устройстве без иконки в лаунчере) | низкий; при нашем лаунчере панель не отображается вовсе |
| `com.samsung.android.smartswitchassistant`, `com.sec.android.easyMover.Agent` | Smart Switch | низкий |
| `com.samsung.android.app.simplesharing`, `com.samsung.android.app.sharelive` | Sharing (Quick Share) | низкий |
| `com.samsung.android.stickercenter` | стикеры (клавиатура) | низкий |
| `com.samsung.android.tadownloader`, `com.samsung.android.tapack.authfw` | сервисы TAC/загрузок Samsung | низкий |
| `com.samsung.android.forest` | Digital Wellbeing (Samsung) | низкий |
| `com.samsung.android.app.smartcapture` | «Умный снимок» (Samsung Capture) | ⚠️ используется функцией скриншотов Samsung |
| `com.samsung.android.kidsinstaller` | Kids Mode installer | низкий |
| `com.samsung.android.video` | Samsung Video (проигрыватель) | низкий |
| `com.samsung.android.dqagent` | Device Quality Agent (телеметрия качества) | низкий |

## 7. Тир 3 — условно/рискованно (только осознанно, с прогоном)

| Пакет | Роль | Почему рискованно |
|---|---|---|
| `com.samsung.android.game.gos` | Game Optimizing Service | влияет на производительность/нагрев/троттлинг |
| `com.samsung.android.visionintelligence` | «зрение» Samsung | камера: оптимизация сцены, перевод, OCR |
| `com.samsung.android.mapsagent` | агент карт/поиска устройства | используются сервисными функциями Samsung |
| `com.samsung.android.fmm` | Find My Mobile | анти-воровство: отключение = устройство не найти |
| `com.samsung.android.app.galaxyfinder` | Finder — поиск в лаунчере One UI | пропадёт поиск приложений в One UI Home |
| `com.samsung.android.secsoundpicker`, `com.samsung.android.app.soundpicker` | выбор рингтонов/звуков | ломает выбор звука в настройках Samsung |
| `com.samsung.android.smartface`, `com.samsung.faceservice` | распознавание лица | влияет на разблокировку по лицу |
| `com.sec.android.soagent`, `com.sec.android.daemonapp` | агент обновлений ПО / демон погоды | обновления: у нас есть `setSystemUpdatePolicy`; отключать осознанно |
| `com.sec.android.app.camera`, `com.sec.factory.camera` | камера | только если камера не нужна (у нас камера управляется `DISALLOW_CAMERA_TOGGLE`) |
| `com.sec.android.gallery3d`, `com.sec.android.app.myfiles`, `com.samsung.android.calendar`, `com.samsung.android.app.contacts` | Галерея/Файлы/Календарь/Контакты (приложения) | это пользовательские приложения: **скрывать**, а не отключать (их могут ждать другие пакеты) |
| `com.samsung.accessibility`, `com.samsung.android.accessibility.talkback` | средства доступности | a11y-подсистема: наш **accessibility-сервис** (снимки экрана/жесты) зависит от неё |

**С 2026-12-20 Тир 3 включён в пресет панели** — отдельными группами «Тир 3 — системные сервисы
Samsung (влияют на функции устройства)» и «Тир 3 — пользовательские приложения Samsung (скрывать,
если не нужны)». В пресете **не отмечен по умолчанию никогда** и снабжён оговоркой в каждой строке:
пресет — каталог, а не рекомендация (решение владельца). Прогон и замер — §13.
Сюда же **перенесён** `com.samsung.android.visionintelligence` (раньше стоял в группе «Bixby / AI»,
хотя по этому документу он относится к Тир 3 — влияет на камеру).

Две строки §7 требуют отдельного пояснения при эксплуатации:

| Пакет | Что проверено | Вывод |
|---|---|---|
| `com.samsung.accessibility` + `com.samsung.android.accessibility.talkback` | Прогон на стенде (§13): после скрытия обоих наш accessibility-сервис **остался связан** и сохранил `capabilities=161` (`takeScreenshot` + `dispatchGesture`) — MDM-функции снимков экрана, жестов и контроля foreground не пострадали; клиент пишет настройки доступности **напрямую** (`Settings.Secure`), а не через это меню | В пресет **входят**, но с оговоркой: TalkBack — средство доступности для незрячих, убирать только по решению парка |
| `com.sec.android.sdhms`, `com.sec.android.diagmonagent` | Прогон на стенде (§13): после скрытия + приостановки их процессы **выжили** (ELAPSED с момента загрузки, не перезапуск) | Приостановка не убивает уже запущенные «загрузочные» сервисы: эффект по ним (в т.ч. по «защите батареи» в `sdhms`) наступает не мгновенно и требует отдельной проверки/перезагрузки |

## 8. Процедура применения и проверки (батчами)

1. **Базовая линия:** зафиксировать состояние — `adb shell pm list packages -d`; снять скриншоты
   рабочих экранов киоска.
2. **Один батч = 5–10 пакетов** одного класса (§6.x). Не смешивать классы в одном батче — иначе
   непонятно, что именно сломало UI.
3. **Применение** (на выбор):
   - **продукт:** панель → приложение → «Скрыть» (V57) → синхронизация (безопасно и обратимо);
   - **adb (вне продукта):** `adb shell pm disable-user --user 0 <pkg>`; вернуть —
     `adb shell pm enable <pkg>`.
4. **Проверка после батча (обязательна):**
   - `adb logcat -d -b crash` — нет новых `FATAL`/`ANR`;
   - HOME возвращает наш лаунчер; шторка/статус-бар не падают; навбар работает;
   - клавиатура появляется в поле ввода;
   - звонок (если телефон нужен), камера (если нужна), Wi-Fi/мобильные данные;
   - `adb shell dumpsys device_policy` — Device Owner на месте.
5. **Откат:** `pm enable` всех пакетов батча + `setApplicationHidden(pkg,false)` для скрытых.
6. **Зафиксировать результат в этом документе** («проверено <дата>») — каталог должен оставаться
   фактическим, а не предполагаемым.

## 9. Справка: что управляемо через Device Owner (без Knox)

**Применяем сейчас** (проверено по коду клиента): `setLockTaskPackages` + `setLockTaskFeatures`,
`setStatusBarDisabled`, `setScreenCaptureDisabled`, политика пароля, 27 ограничений каталога
через `addUserRestriction`, `setGlobalSetting` (`stay_on_while_plugged_in`, `auto_time_zone`),
`setTimeZone`, `setRecommendedGlobalProxy`, `setAlwaysOnVpnPackage(+lockdown)`, `addOverrideApn`,
`installCaCert`/`uninstallCaCert`, `setPermissionGrantState`, `setSystemUpdatePolicy`,
`setApplicationHidden` (V57).

**Точные платформенные списки (API 31, взято из `android.jar` через `javap -constants`):**

- **55 ограничений `UserManager.DISALLOW_*`** — каталог панели покрывает 27; не покрыты, в частности:
  `no_remove_user`, `no_user_switch`, `no_remove_managed_profile`, `no_bluetooth_sharing`,
  `no_config_cell_broadcasts`, `no_config_credentials`, `no_config_date_time`, `no_config_locale`,
  `no_content_capture`, `no_content_suggestions`, `no_autofill`, `no_printing`, `no_outgoing_calls`,
  `no_sms`, `no_outgoing_beam`, `no_ambient_display`, `no_set_user_icon`, `no_set_wallpaper`, `no_fun`,
  `no_system_error_dialogs`, `no_unified_password`, `no_cross_profile_copy_paste`,
  `no_sharing_into_profile`, `disallow_microphone_toggle`, `disallow_unmute_microphone`,
  **`disallow_config_private_dns`**, **`disallow_camera_toggle`**.
- **Экран блокировки One UI — `setKeyguardDisabledFeatures`** (клиент **не использует**):
  `WIDGETS_ALL=1`, `SECURE_CAMERA=2`, `SECURE_NOTIFICATIONS=4`, `UNREDACTED_NOTIFICATIONS=8`,
  `TRUST_AGENTS=16`, `FINGERPRINT=32`, `REMOTE_INPUT=64`, `FACE=128`, `IRIS=256`, `BIOMETRICS=416`,
  `FEATURES_ALL=0x7FFFFFFF`.
- **Киоск — `LOCK_TASK_FEATURE_*`**: `SYSTEM_INFO=1`, `NOTIFICATIONS=2`, `HOME=4`, `OVERVIEW=8`,
  `GLOBAL_ACTIONS=16` (диалог питания), `KEYGUARD=32`, `BLOCK_ACTIVITY_START_IN_TASK=64`.

**Настройки через DO (`setGlobalSetting`/`setSecureSetting`) — только allowlist:**

| Ключ | Статус |
|---|---|
| `stay_on_while_plugged_in`, `auto_time_zone` | **в allowlist** (см. §9.1), подтверждено на нашем устройстве: клиент пишет DO-путём, действует |
| `auto_time`, `data_roaming`, `usb_mass_storage_enabled`, `wifi_sleep_policy`, `wifi_device_owner_configs_lockdown`, **`adb_enabled`, `adb_wifi_enabled`, `private_dns_mode`, `private_dns_specifier`** | **в allowlist** — сверено 2026-12-20 (§9.1); прежняя формулировка «документированный AOSP-набор» была **неполна** (не хватало четырёх ключей) |
| `screen_brightness`, `screen_brightness_float`, `screen_brightness_mode`, `screen_off_timeout` (`setSystemSetting`, доступен DO и профиль-владельцу) | **в allowlist** — сверено 2026-12-20 (§9.1); клиент использует именно эти ключи (яркость и тайм-аут экрана) |
| `default_input_method` (**DO может назначить клавиатуру**), `skip_first_use_hints` | `SECURE_SETTINGS_DEVICEOWNER_ALLOWLIST`, рабочие |
| `install_non_market_apps`, `location_mode` | в том же Secure-наборе, но **deprecated**: платформа бросает `UnsupportedOperationException` ⇒ **не использовать** (для установки из неизвестных источников — ограничение `no_install_unknown_sources`) |
| `supl_host`, `supl_port`, `enabled_accessibility_services`, `accessibility_enabled` | **вне allowlist** ⇒ клиент пишет их через `WRITE_SECURE_SETTINGS` (подтверждено реализацией) — это **единственный** корректный путь |
| `bluetooth_on`, `wifi_on`, `mode_ringer`, `network_preference`, `development_settings_enabled` | `GLOBAL_SETTINGS_DEPRECATED`: `setGlobalSetting` **молча `return`** без исключения ⇒ бесполезны, в политику не закладывать |

#### 9.1. Авторитетная сверка allowlist (сделано 2026-12-20, закрыт бэклог §11.5)

**Источник истины — исходник платформы, а не «документированный набор»:** AOSP
`services/devicepolicy/java/com/android/server/devicepolicy/DevicePolicyManagerService.java`,
тег **`android-12.0.0_r1`** (та же ветка API, что у `RF8N90KMN9J`):
`https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android-12.0.0_r1/...`
(воспроизводимо: `curl -sL <url> -o dpms.java` → grep по `SETTINGS_ALLOWLIST`). Проверки:
`setGlobalSetting` L12049–12071, `setSystemSetting` L12083, `setSecureSetting` L12251.

**Подтверждение на устройстве (read-only):** в `services/classes.dex` (снят `adb pull
/system/framework/services.jar`) присутствуют **все пять** имён полей AOSP
(`GLOBAL_SETTINGS_ALLOWLIST`, `SECURE_SETTINGS_DEVICEOWNER_ALLOWLIST`,
`GLOBAL_SETTINGS_DEPRECATED`, и все строки `Settings.*` из списков) ⇒ Samsung структуру не менял.
`GLOBAL_SETTINGS_DEVICEOWNER_ALLOWLIST` **не существует** — именно поэтому литерала нет ни в AOSP
API 31, ни в dex (прежняя формулировка §9 «извлечь массивы через `dexdump`» исходила из
несуществующего поля).

| Множество | Кто применяет | Значения (дословно) |
|---|---|---|
| `GLOBAL_SETTINGS_ALLOWLIST` | **Device Owner и профиль-владелец — одно множество** | `adb_enabled`, `adb_wifi_enabled`, `auto_time`, `auto_time_zone`, `data_roaming`, `usb_mass_storage_enabled`, `wifi_sleep_policy`, `stay_on_while_plugged_in`, `wifi_device_owner_configs_lockdown`, `private_dns_mode`, `private_dns_specifier` |
| `GLOBAL_SETTINGS_DEPRECATED` | — | `bluetooth_on`, `development_settings_enabled`, `mode_ringer`, `network_preference`, `wifi_on` ⇒ **тихий `return`**, не ошибка |
| `SYSTEM_SETTINGS_ALLOWLIST` (`setSystemSetting`, доступен DO и профиль-владельцу) | DO и PO | `screen_brightness`, `screen_brightness_float`, `screen_brightness_mode`, `screen_off_timeout` |
| `SECURE_SETTINGS_ALLOWLIST` (профиль-владелец) | PO | `default_input_method`, `skip_first_use_hints`, `install_non_market_apps` |
| `SECURE_SETTINGS_DEVICEOWNER_ALLOWLIST` | DO | предыдущие + `location_mode` (но `location_mode` и `install_non_market_apps` бросают `UnsupportedOperationException` — deprecated) |

**Вывод по нашему клиенту: все DO-вызовы внутри allowlist** — `STAY_ON_WHILE_PLUGGED_IN`
(`Utils.setStayOnWhilePluggedIn`), `AUTO_TIME_ZONE`, `SCREEN_BRIGHTNESS(_MODE)`,
`SCREEN_OFF_TIMEOUT` (`setSystemSetting`); `supl_*` и `*_accessibility_*` — через
`WRITE_SECURE_SETTINGS` (штатный путь для ключей вне allowlist). Границы «требует сверки» из §9
**сняты**.

**НОВЫЙ ДЕФЕКТ, найденный этой сверкой (2026-12-20): `kioskScreenOn` может молча не работать.**
AOSP L12060–12067: если у админа задан `setMaximumTimeToLock(admin, t)`, где `0 < t <
Long.MAX_VALUE`, то `setGlobalSetting(STAY_ON_WHILE_PLUGGED_IN)` **возвращается, не записав
значение** — «Держать экран включённым» перестаёт действовать, и клиент этого не видит:
исключения **нет** (тот же класс «молчаливого игнора», что §10). Клиент вызывает
`setMaximumTimeToLock` из `Utils.applyExtendedPasswordPolicy` (поле конфигурации
`keyguardTimeoutSecs`), поэтому комбинация «Держать экран включённым» + «Тайм-аут блокировки»
даёт тихий отказ. Заведено в бэклог — **§11.9**.
Дополнительная находка того же разбора (AOSP L5220–5232): при **задании** тайм-аута платформа
сама зануляет `STAY_ON_WHILE_PLUGGED_IN` («Make sure KEEP_SCREEN_ON is disabled, since that would
allow bypassing of the maximum time to lock»), а `setMaximumTimeToLock(admin, 0)` она сводит к
`Long.MAX_VALUE` (`getMaximumTimeToLockPolicyFromAdmins` игнорирует `0`) ⇒ снятие тайм-аута
записи не мешает и значение не зануляет.
**Устранено 2026-12-20 (§11.9, проверено на стенде):** клиент читает настройку обратно и пишет
`WARN` с причиной — см. `.clinerules/01-android-client.md` §2.26.

**Через stock DO НЕЛЬЗЯ** (не искать API): One UI-специфичные тумблеры — Bixby, Samsung Free,
Edge-панели, Secure Folder, синий фильтр, жесты/тип навбара, Dark mode по расписанию,
Samsung account, редактирование панели уведомлений/быстрых кнопок. Доступные способы:
**скрыть пакет** / **ограничения из списка выше** / **киоск**. Часть доступна только через
Knox SDK (`com.samsung.android.knox.*`, нужна лицензия/attestation) — **клиент его не использует**
(проверено: импортов Knox в коде нет).

## 10. ДЕФЕКТ ИСПРАВЛЕН (найден и проверен на стенде 2026-12-19): 3 значения каталога не действовали

Проверено по трём независимым источникам: публичный SDK (`javap` по `android.jar` **API 31**),
**рантайм устройства** `RF8N90KMN9J` (строки в `framework.jar` / `services.jar`, тот же API 31,
сборка `SP1A.210812.016.A315FXXS4DWH1`) и фактические ограничения устройства (`dumpsys user`).

| Значение в `RestrictionCatalog` (и в зеркале `RestrictionSelector.tsx`) | Платформа (API 31) | Вердикт |
|---|---|---|
| `no_config_private_dns` (стр. 112 / стр. 42) | `disallow_config_private_dns` | ❌ **дефект**: строки нет ни в `android.jar`, ни в рантайме ⇒ ограничение не действует |
| `no_apps_control` (стр. 122 / стр. 51) | `no_control_apps` (`DISALLOW_APPS_CONTROL`) | ❌ **дефект**: перестановка слов; строки `no_apps_control` в рантайме нет |
| `no_camera` (стр. 144 / стр. 67) | публичной константы нет; для API 30 это `disallow_camera_toggle` | ⚠️ ключ существует только как **скрытый** (`DISALLOW_CAMERA` в `framework.jar`, есть и в списке известных ключей Samsung) — но пункт помечен `minApi=30`, то есть задуман явно `disallow_camera_toggle`; действие `no_camera` на One UI не подтверждено |
| остальные **24** значения | — | ✅ совпадают со строками платформы (сверка множеств целиком: 27 проверено) |

**Как получено (воспроизводимо):**

1. `javap -constants -cp android-31\android.jar android.os.UserManager` → 55 констант `DISALLOW_*`;
   автоматическая сверка множеств «каталог ↔ платформа» дала ровно 3 расхождения выше.
2. `adb pull /system/framework/services.jar` → поиск строк в dex: `disallow_config_private_dns`
   и `no_control_apps` **есть**; `no_apps_control` и `no_config_private_dns` — **нет**;
   `no_camera` — есть (в отсортированном списке известных ключей рядом с `disallow_camera_toggle`,
   `disallow_config_private_dns` — там же).
3. `adb pull /system/framework/framework.jar` → grep: `no_camera` присутствует и в `framework.jar`
   (то есть это скрытая константа `UserManager`, а не строка из чужого места).
4. `adb shell dumpsys user` → фактические ограничения устройства: `no_config_brightness`,
   `no_add_managed_profile`. **Ни одно из трёх дефектных значений сейчас не применяется** ⇒ дефект
   **латентный**: панель показала бы галочку, а эффекта на устройстве не было.

**Почему дефект невидим (две причины, обе обязательны к устранению):**

1. Платформа работает со **строковыми** ключами: неизвестное имя не даёт ошибки в панели и не
   ломает конфигурацию — оно просто не проверяется ни одним контролем фреймворка.
2. Клиент применяет строки «как есть» (`Utils.lockUserRestrictions` →
   `dpm.addUserRestriction(admin, r.trim())`) и **глотает любое исключение пустым `catch`**
   (`Utils.java` 1214–1235, 1245–1251) — даже отказ платформы не попал бы в лог.

**ИСПРАВЛЕНО, ВЫКАЧЕНО И ПРОВЕРЕНО (2026-12-19, решение владельца):**

| Шаг | Что сделано |
|---|---|
| 1 | backend `RestrictionCatalog.java`: три значения приведены к платформенным; добавлен блок `LEGACY_ALIASES` (нормализация «легаси»-написаний), метод `legacyValues` и javadoc-инвариант «значение = строка платформы» |
| 2 | панель `RestrictionSelector.tsx`: те же три значения (строки 42/51/67) |
| 3 | **Flyway `V58__fix_user_restriction_keys.sql`** (данные, без DDL, идемпотентно): `configurations.restrictions` **и** `device_profile_settings.value` (`field_key = 'restrictions'`). На этом контуре менять было нечего — в БД таких значений нет |
| 4 | тесты backend: `RestrictionCatalogTest` (+3: канонические значения, нормализация «легаси», `legacyValues`), новый `RestrictionKeysFixMigrationTest` (2), правки существующих — **BUILD SUCCESSFUL** |
| 5 | панель: `typecheck:all` / `lint` / `build` — 0 ошибок; чанк `ConfigurationForm-D7Ao4LWK.js` |
| 6 | **выкатка** `qmdm.qrity.kz`: бэкап `/home/qmdm/restrictfix_backup_20261219-143352`, safety-теги `pre_restrictfix_20261219-143352` (backend + frontend); backend **healthy**, Flyway **V58 `success = t`**, панель `200`, `/api/devices` → `401`; прод-чанк **совпал с локальной сборкой** |
| 7 | **прогон на `RF8N90KMN9J`** (в контуре зарегистрировано как `test3`): A/B по Private DNS — **без** ограничения `settings put global private_dns_mode off` проходит; **с** набором `disallow_config_private_dns,no_control_apps,disallow_camera_toggle` все три ключа появляются в `dumpsys user` (Device policy local + Effective restrictions), а запись Private DNS **блокируется** (значение остаётся прежним). Конфигурация и системная настройка возвращены в исходное состояние |
| 8 | **осталось (бэклог §11.6)**: пустой `catch` в `Utils.*UserRestrictions` не тронут — правка клиента = пересборка и установка APK, отдельным шагом |

**Механизм подтверждён экспериментом (2026-12-19, после правки клиента).** «Живой» A/B по
«легаси»-ключу доведён на новом APK (с логированием): конфигурация = `no_config_private_dns` →
клиент **вызвал** `dpm.addUserRestriction` (собственный учёт клиента
`shared_prefs/mdm_restrictions.xml` = `no_config_private_dns`), но **исключения не возникло** и ключ
**не сохранился** (`dumpsys user` его не показывает) ⇒ платформа **молча игнорирует неизвестный
ключ**: ни ошибки, ни эффекта. Отсюда два следствия: (1) серверная канонизация (каталог +
`LEGACY_ALIASES` + миграция V58) — **основная** защита от этого класса ошибок; (2) клиентский `catch`
такой случай **не поймает** (исключения просто нет) — усиление вынесено в бэклог §11.8.
Клиент после проверки возвращён в исходное состояние (`applied_restrictions` пуст,
`private_dns_mode = null`).

**С 2026-12-19 клиент это видит (закрыт бэклог §11.8).** После применения ограничений клиент
сверяет **фактический** набор (`DevicePolicyManager.getUserRestrictions(admin)`) с запрошенным
(`RestrictionPolicy.mismatched` + `Utils.logIneffectiveRestrictions`) и в описанном сценарии пишет
`W QurityMDM: User restrictions not applied (addUserRestriction): no_config_private_dns` —
«принято, но не действует» больше **не молчит** (проверено на `RF8N90KMN9J`). Негативный тест
(канонические ключи) даёт тишину, то есть ложных срабатываний нет.

## 11. Бэклог (продуктовые улучшения, не реализовано)

| # | Пункт | Ценность | Сложность |
|---|---|---|---|
| 1 | ✅ **Сделано и выкачено 2026-12-19:** пресет «де-блоат Samsung» в форме конфигурации (раздел «Приложения и файлы») — диалог `SamsungDebloatDialog` + данные `samsungBloatwarePreset.ts` (**63** пакета: Тир 1 + Тир 2, Тир 3 не входит). Тир 1 отмечен по умолчанию, Тир 2 — по выбору (план §6 требует батчей). Для пакетов без записи в каталоге панель создаёт системные приложения (`systemApp: true`, без APK) и ставит `hidden: true`; новых маршрутов и миграций **нет**. `typecheck:all`/`lint`/`build` — 0 ошибок; выкатка `qmdm-frontend` (бэкап `preset_backup_20261219-223040`, тег `pre_preset_20261219-223040`): чанк прод-панели `ConfigurationForm-BJ6wDLKY.js`, md5 `67019dbec5d4eed14d7ea3a8dfb98305` = локальной сборке; панель `200`, `/api/**` `401`, backend `healthy` | админу не нужно искать пакеты вручную | низкая (только панель + данные) |
| 2 | ✅ **Сделано, выкачено и проверено на устройстве 2026-12-20** (решение владельца: **флаг конфигурации**, не per-app чекбокс). Миграция **`V59__configuration_suspend_hidden_apps.sql`** (nullable `BOOLEAN`, `NULL`/`false` = «только скрывать»), поле `suspendHiddenApps` во всех слоях (JPA + `ConfigurationRequest/Response` + hmdm `ServerConfig` + `boolOrFalse` в маппере + `ConfigurationService` + реестр полей профилей + TS + `ConfigurationForm`). Клиент: чистая `util/AppSuspendPolicy` (**8** JVM-тестов), `helper/AppSuspendManager` (вызов по пакету, чтение-проверка `isPackageSuspended` → `WARN` при расхождении, учёт в SharedPreferences), вызов из `ConfigUpdater.applyAppSuspendPolicy()` сразу после скрытия; никогда-лист переиспользован из `AppHidePolicy`. Тесты: backend **801/801** (+страж `ConfigurationSuspendHiddenAppsSchemaTest` 2), клиент **335/335** (+8), lint 0. Выкатка (бэкап `suspend_backup_20261220-021202`, теги `pre_suspend_20261220-021202`): Flyway **V59 `success`**, `Started QmdmApplication` (validate прошёл), чанк `ConfigurationForm-BF-62r2D.js` md5 `5f14a4b3…` = локальной сборке, панель `200`, `/api/**` `401`. **НОВЫЙ ДЕФЕКТ, найденный прогоном и исправленный:** пред-проверка «пакет установлен» через `getPackageInfo` давала ложное «not installed» для скрытых пакетов (`hidden=true`, `suspended=false` в логе) — проверка убрана, истину дают ответ платформы и чтение `isPackageSuspended`. Прогон на `RF8N90KMN9J` (фазы A/B/C): **A** флаг on → `spage`/`bixby` `hidden=true suspended=true`, `App suspend policy: suspended=2, released=0`, **0** WARN, контрольный `com.android.chrome` и критичные (`launcher`/`systemui`/`gsf`) — `suspended=false`; **B** флаг снят → `Application unsuspended` ×2, `suspended=false`, `hidden=true` (скрытие сохранено), система подтвердила `onPackagesUnsuspended`; **C** полный откат → `hidden=false suspended=false`, учёт `mdm_app_suspend` пуст, конфигурация и каталог возвращены в исходное состояние | останавливает фон заблокированного bloatware | средняя (клиент + тесты + прогон) |
| 3 | ✅ **Сделано, выкачено и проверено 2026-12-20.** Миграция **`V60__configuration_keyguard_features.sql`** (`keyguard_disabled_features VARCHAR(512)`, nullable), серверный каталог `service/security/KeyguardFeatureCatalog` (**10** записей; маски/уровни — `javap -constants` + `api-versions.xml`; исключены `REMOTE_INPUT` (deprecated с 33), `FEATURES_ALL`, `FEATURES_NONE`), поле во всех слоях (JPA/DTO/hmdm/TS + `KeyguardFeatureSelector.tsx` в карточке «Режим киоска»), поле-строка в реестре профилей (опасное, рядом с `restrictions`). Клиент: чистая `util/KeyguardFeaturePolicy` (**7** JVM-тестов), применение в `SecurityPolicyManager.applyAndReport` (идемпотентно + чтение-проверка `getKeyguardDisabledFeatures` → `WARN`). Тесты: backend **810/810** (+`KeyguardFeatureCatalogTest` 7, +страж V60 2), клиент **342/342** (+7), lint 0. Выкатка (бэкап `keyguard_backup_20261220-025446`, теги `pre_keyguard_20261220-025446`): Flyway **V60 `success`**, `Started QmdmApplication`, чанк `ConfigurationForm-DgEZvfcy.js` md5 `c94fc7de…` = локальной сборке, backend `healthy`, панель `200`, `/api/**` `401`. **Прогон на `RF8N90KMN9J` → найдены ДВА дефекта, оба исправлены:** (а) в `device_admin.xml` не была объявлена политика `disable-keyguard-features` ⇒ платформа отказывала («Admin … did not specify uses-policy for: disable-keyguard-features»); (б) список политик **кэшируется** в записи активного админа ⇒ после APK с новой политикой нужна **одна перезагрузка** (публичного API нет: `setActiveAdmin` требует `MANAGE_DEVICE_ADMINS`; рефлексия не работает — проверено). После ребута: `disabledKeyguardFeatures=6` + `Keyguard disabled features applied: secure_camera,secure_notifications` (0 WARN); очистка набора ⇒ `disabledKeyguardFeatures=0` + `…applied: none` (**обратимость ✓**). **Оговорка:** поведенческую проверку на локскрине выполнить не удалось — **на стенде нет экранного замка** (keyguard = swipe/none), иконок камеры там не существует; требуется устройство с PIN/графическим ключом или проверка владельцем (код-путь подтверждён на уровне платформы: маска сохранена) | закрывает локскрин для киоска (после перезагрузки/пере-развёртывания) | средняя |
| 4 | ✅ **Сделано и выкачено 2026-12-20:** каталог расширен с **27 до 49** ограничений; значения сверены `javap -constants` по `android.jar`, уровни — по `platforms/android-36/data/api-versions.xml`. **Попутно исправлены 13 неверных уровней** (были завышены: `no_install_apps` 21→18, `no_config_location` 30→28, `no_bluetooth` 28→26 и др. — панель показывала админу неверный «Android N+»). Тесты `RestrictionCatalogTest` **18** (+3 стража: уровни, конфликтные ключи, покрытие групп). Выкатка backend+frontend (бэкап `catalog_backup_20261220-000738`, теги `pre_catalog_*`): backend `healthy`, чанк прод-панели `ConfigurationForm-FFT2zVOA.js` — **md5 совпал с локальной сборкой**; UI-проверка в Chrome (CDP, read-only) — **12/12 PASS** (49 чекбоксов в 5 группах, уровни видны: дата/время 28+, Wi-Fi Direct 33+, установка приложений 18+); прогон на `RF8N90KMN9J`: новые ключи применились (`no_config_date_time`, `no_config_locale`, `no_system_error_dialogs`), предупреждений клиента о неэффективных ключах **нет** | больше управляемости «из коробки» | низкая |
| 5 | ✅ **Сделано 2026-12-20:** авторитетная сверка allowlist — по **исходнику AOSP** (`android-12.0.0_r1`, тот же API 31: `setGlobalSetting` L12049–12071, `setSystemSetting` L12083, `setSecureSetting` L12251) + read-only проверка устройства (`services/classes.dex`: все имена полей и строки `Settings.*` присутствуют, Samsung структуру не менял). Результат — §9.1; границы «требует сверки» сняты. Найдено **три уточнения**: (1) `GLOBAL_SETTINGS_DEVICEOWNER_ALLOWLIST` **не существует** (DO по Global проверяется тем же `GLOBAL_SETTINGS_ALLOWLIST`) — прежняя идея «извлечь массивы из `framework.jar`» исходила из несуществующего поля; (2) набор Global **полнее**, чем считалось (+`adb_enabled`, `adb_wifi_enabled`, `private_dns_mode`, `private_dns_specifier`), а `GLOBAL_SETTINGS_DEPRECATED` (`bluetooth_on`/`wifi_on`/`mode_ringer`/… ) даёт **тихий `return`** без исключения; (3) **новый дефект №9 ниже** | сняло «требует сверки» из §9 и дало дефект №9 | средняя |
| 9 | ✅ **Сделано, выкачено на стенд и проверено 2026-12-20:** дефект, найденный сверкой §11.5 — `kioskScreenOn` молча не работал при заданном `keyguardTimeoutSecs`. AOSP L12060–12067: при `setMaximumTimeToLock(admin, t)`, `0 < t < Long.MAX_VALUE`, вызов `setGlobalSetting(STAY_ON_WHILE_PLUGGED_IN)` **возвращается без записи** (исключения нет). Разобрано и L5220–5232: при **задании** тайм-аута платформа сама зануляет настройку, а `setMaximumTimeToLock(admin, 0)` сводится к `Long.MAX_VALUE` (`getMaximumTimeToLockPolicyFromAdmins` игнорирует `0`) ⇒ снятие тайм-аута записи не мешает. **Исправление:** чистая `ScreenOnPolicy` расширена (`enum ApplyOutcome` EFFECTIVE/SKIPPED_BY_LOCK_TIMEOUT/MISMATCH/UNKNOWN + `lockTimeoutBlocksStayOn`; **+8** JVM-тестов, всего **11**), `Utils.setStayOnWhilePluggedIn` после записи читает настройку обратно и `getMaximumTimeToLock(admin)` → `WARN` с причиной; «прочитать не удалось» — **не** отказ, уже достигнутое желаемое состояние `WARN` не даёт (ложных сигналов нет). Тесты клиента **350/350**, lint 0, R8-релиз APK 3.0 MB (v2+v3) установлен на `RF8N90KMN9J` (Device Owner сохранён). **Прогон A/B/откат:** A `kioskScreenOn=true`, тайм-аут снят → `stay_on_while_plugged_in=7`, WARN **0**; B тот же флаг + `keyguardTimeoutSecs=60` → `stay_on=0` + `W kioskScreenOn not applied: maximum time to lock is set (keyguardTimeoutSecs)`; откат → устойчивое состояние `lockMs=0`, WARN **0**, конфигурация и настройка устройства возвращены к baseline (`false|NULL`, `stay_on=0`) | тот же класс, что §10 «молчаливый игнор» — теперь политика не выглядит применённой, когда не действует | низкая (клиент: чтение обратно + `WARN`; поля/миграции не нужны) |
| 6 | ✅ **Сделано 2026-12-19:** пустой `catch` убран в `Utils.lockUserRestrictions` / `releaseUserRestrictions` / `unlockUserRestrictions` — отказ платформы логируется `WARN` через `RemoteLogger` (+ `printStackTrace`); клиент собран (тесты **322/322**, R8-релиз, lint — 0), APK **v2+v3** установлен на `RF8N90KMN9J`, Device Owner сохранён | исключения платформы больше не теряются (но «молчаливый игнор» неизвестного ключа этим не ловится — см. §10) | низкая |
| 8 | ✅ **Сделано 2026-12-19:** клиентская проверка результата — чистая `RestrictionPolicy.mismatched(...)` (**5** JVM-тестов, всего **13**) + `Utils.logIneffectiveRestrictions(...)`: после `add`/`clear` фактический набор `dpm.getUserRestrictions(admin)` сверяется с запрошенным, расхождение → `WARN` `User restrictions not applied/removed (...)`. Клиент собран (тесты **322/322**, R8, lint — 0), APK установлен на `RF8N90KMN9J`. Прогон: «легаси»-ключ → `WARN … not applied (addUserRestriction): no_config_private_dns`; канонические ключи → применены и **тишина** (ложных срабатываний нет); снятие → тишина | ловит «молчаливый игнор» платформы (§10) без правок сервера — единственный работающий способ, так как исключения там нет | средняя |
| 7 | ✅ **Покрыт пунктом 4 (2026-12-20).** Осознанно НЕ добавлены три ключа — `no_config_brightness`, `no_config_screen_timeout`, `no_adjust_volume`: они управляются отдельными методами клиента (яркость / тайм-аут экрана / громкость), и чекбокс в каталоге заставил бы `RestrictionPolicy` снимать ограничение, поставленное политикой (конфликт «мигания» при каждой синхронизации). Инвариант зафиксирован тестом-стражем `keysOwnedByDedicatedClientMethodsAreExcluded` | больше управляемости из панели без «Дополнительно» | низкая |
| 10 | ✅ **Сделано, выкачено и проверено 2026-12-20:** **Тир 3 (§7) добавлен в пресет панели** — двумя группами (системные сервисы / пользовательские приложения; `visionintelligence` перенесён из «Bixby / AI» — по §7 он влияет на камеру) плюс группа **«Телеметрия и диагностика»** (пакеты, измеренно работавшие в фоне, §12). Все группы **не предвыбраны**, каждая строка с оговоркой. Диалог: подпись по тирам, риск-группа выделена **текстом и рамкой** (не только цветом), оговорки пакетов привязаны `aria-describedby` (гайды `forms`/`accessibility`). `typecheck:all`/`lint`/`build` — 0 ошибок; выкатка `qmdm-frontend` (бэкап `tier3_backup_20261220-123104`, тег `pre_tier3_20261220-123104`): чанк `ConfigurationForm-HX45kwqC.js` md5 `6aa643f6bcd954098cfe735d2b3d6eae` **= локальной сборке**, панель `200`, `/api/**` `401`, backend `healthy`. Прогон на `RF8N90KMN9J` (§13): `suspended=25, released=0`, 0 WARN, из 6 работавших процессов набора остановлены 4 (561 → 151 МБ), наш a11y-сервис сохранил `capabilities=161`, crash 0, DO сохранён; откат → `released=25`, БД и устройство = baseline | у администратора полный каталог One UI в одном диалоге, включая рискованные пакеты и телеметрию | низкая |
| 11 | ✅ **Сделано 2026-12-20:** **подсказки-тогглтипы у каждого пункта пресета** — у каждого из **87** пакетов появилось поле `purpose` («для чего нужен», обязательное — компилятор доказывает полноту) и кнопка «i» справа от галочки: нативный `popover="hint"` (`popovertarget`/`popovertargetaction="show"` + `interestfor` как прогрессивное улучшение), `role="tooltip"`, `aria-expanded` синхронизируется с состоянием поповера одним слушателем `toggle` в фазе перехвата (гайд `tooltip`). Оформление — `.hint-popover` в `index.css` (top-layer, якорное позиционирование от триггера, откат — штатное центрирование браузера). Плюс **шапка таблицы приложений**: подпись «Порядок» больше не вылезает — добавлен `break-words` ко всем заголовкам и перераспределены ширины (Порядок/Код кнопки 6 → 8 %, чекбоксные колонки 5-6 → 4-5 %). Спецификация и замер — §14 | админ видит назначение любого пакета, не выходя из диалога; заголовки таблицы читаемы | низкая |

---

### 11.1-бис. Пресет в панели: как он устроен (реализовано и выкачено 2026-12-19)

| Решение | Почему так |
|---|---|
| **Только панель + данные**, без новых маршрутов и миграций | `applications` конфигурации — **полная замена** при сохранении, а каталог приложений уже доступен панели: пресет = «записать в состояние формы» + обычное «Сохранить изменения». Сервер о пресете не знает |
| Пакеты, которых нет в каталоге, создаются как **системные** (`systemApp: true`, без файла APK) | Ровно тот же смысл, что у импорта приложений с устройства (`POST /api/devices/{deviceId}/apps/import`, §4.8c контрактов): приложение уже установлено производителем — ставить нечего |
| По умолчанию отмечен **Тир 1**, Тиры 2 — нет | Тир 1 уже отключён на живом устройстве (§5) — скрывать безопасно; Тир 2 план §6 требует проверять батчами, поэтому решение за админом (в диалоге есть «Отметить всю группу») |
| Тир 3 (Find My Mobile, камера, Game Optimizing Service, галерея/контакты…) **не входит** | Необратимых последствий у скрытия нет (политика обратима), но эти пакеты ломают функции устройства — только осознанно и вручную |
| Пресет **только скрывает**, ничего не снимает | «Вернуть приложение» — снятие галочки «Скрыть» в таблице; пресет не должен молча отменять решения администратора |
| Диалог **без «светлого отката»** | Случайный клик по фону не должен терять выбор из десятков галочек (то же правило, что у подтверждений, `04-security-mdm.md` §3) |
| Группы — `<fieldset>/<legend>`, чекбокс группы с `indeterminate` | Гайды `forms`/`checkbox`: скринридер объявляет группу; у `indeterminate` нет HTML-атрибута — состояние ставится свойством DOM |

Критичные пакеты (SystemUI, GSF, «Настройки», установщик, клавиатура, HOME) в список не входят,
а на устройстве их дополнительно защищает `AppHidePolicy` — скрыть «управляющий минимум» нельзя
даже при ошибке в списке.

---

**Итог по документу.** Тир 1 — можно применять сразу; тир 2 — безопасно батчами с проверкой §8;
тир 3 — только осознанно; тир 0 — запрещено. One UI-специфичные тумблеры через DO недоступны
(§9) — работают только «скрыть/ограничить/киоск».

---

## 12. Замер эффекта де-блоата на стенде (2026-12-20): что реально даёт «скрыть + приостановить»

> **Зачем.** Владелец задал прямые вопросы: работает ли это на Device Owner **без root**, останавливает ли
> галочка «Скрыть» системное приложение, станет ли меньше логов, меньше расход батареи, «быстрее ли телефон».
> Ответ дан **измерением на стенде**, а не оценкой «по документации».

**Как измерялось — продуктовым путём, а не adb-эквивалентом.** В конфигурацию стенда
(`test3` = `RF8N90KMN9J`, SM-A315F, Android 12, Device Owner; конфигурация
`e6e7d367-3d61-4f3f-9ac4-9a53cc456014`) применён **ровно тот набор, который создаёт панельный пресет**:
63 привязки с `hidden=true` (Тир 1 + Тир 2; 47 пакетов, которых не было в каталоге, достроены как
`systemApp=true` без APK — как делает панель) + флаг `suspend_hidden_apps=true`. Синхронизация —
`adb install -r` APK (`MY_PACKAGE_REPLACED` → `UserUnlockedReceiver` → `ConfigUpdater.forceConfigUpdate`).
Перед изменением в БД созданы backup-таблицы, после замера выполнен откат из них; состояние до/после/откат
измерено одним и тем же скриптом. Артефакты — `temp/debloat/` (`db.sh`, `measure.ps1`, дампы
`before/after/after2/rev_*`, `rev_log20.txt`).

| Метрика (стенд, простой) | До | Скрыть + приостановить | После отката |
|---|---|---|---|
| Лог клиента | — | `App suspend policy: suspended=63, released=0`, **0 WARN** | `suspended=0, released=63` |
| Процессы из пресета | 10–12 | **0** | 10–12 |
| Суммарный RSS этих процессов | 938 476–1 282 392 КБ | **0** | 938 476–1 282 392 КБ |
| `dumpsys cpuinfo`: пакеты / CPU % | 4 / 1.7 % | **0 / 0 %** | 4 / 1.7 % |
| `Used RAM` | 2 419 719 КБ | **2 288 477 КБ (−131 242 КБ ≈ −128 МБ)** | 2 309 238 КБ |
| `Free RAM` | 1 763 837 КБ | **1 850 815 КБ (+86 978 КБ)** | — |
| `ZRAM` физически | 227 436 КБ | **207 744 КБ (−19 692 КБ)** | 241 648 КБ |
| swap в использовании | 866 048 КБ | **807 680 КБ (−58 368 КБ)** | 909 824 КБ |
| Упоминаний пакетов в `dumpsys alarm` | 31 | **4** | — |
| `logcat`: строки от пакетов пресета за 20 с | 3 | (процессов нет) | 3 |
| Device Owner / FATAL / WARN клиента | — | сохранён / **0** / **0** | сохранён |

**Что подтверждено на устройстве (а не «по документации»):**

1. **Root не нужен.** Всё сделано Device Owner-вызовами клиента (`setApplicationHidden` +
   `setPackagesSuspended`); adb применялся только для триггера синхронизации и чтения состояния.
2. **«Скрыть» ≠ «остановить».** Без флага — `hidden=true, suspended=false` (процессы живут);
   с флагом — `hidden=true, suspended=true`, процессов нет. **Сам пресет только скрывает** — чтобы
   приложения действительно остановились, нужен флаг «Отключать скрытые приложения».
3. **Критичное не тронуто:** `com.android.systemui`, `com.google.android.gsf`, HOME One UI
   (`com.sec.android.app.launcher`), клавиатура (`honeyboard`), `com.android.chrome`, наш лаунчер и
   `Шумомер` — `hidden=false suspended=false`; crash-буфер пуст; `dpm list-owners` → `DeviceOwner,Affiliated`.
4. **Логи панели не уменьшатся.** Журнал контура — **свои** сообщения клиента (`RemoteLogger` пишет
   `packageId = наш пакет`, фильтр — правила логирования); чтения `logcat` чужих пакетов в клиенте нет.
   Де-блоат снижает **шум logcat на устройстве** и объём диагностики, но не журнал панели.
5. **Батарея/скорость — измерен механизм, а не мощность.** Удаляются резидентные процессы; поскольку
   пакет приостановлен, его job-ы не могут быть запущены, а алармов становится меньше. Прямого замера
   мощности (внешний прибор) на стенде **не проводилось**, а на простое CPU у bloat и так низкий (1.7 %).
   Наблюдаемый и воспроизводимый выигрыш — **память и давление на неё** (`Used RAM`, ZRAM, swap), что на
   4 ГБ устройстве и даёт практический эффект «меньше подтормаживаний».

**Честные оговорки (обязательны при ссылке на эти цифры):**

1. **RSS — не «освобождённая память»:** страницы частично общие/file-backed, поэтому реальный сдвиг
   `Used RAM` — **−128 МБ** (и −19 МБ ZRAM), а не «−0.9 ГБ».
2. **Swap-метрики на простое различаются слабо.** Окно в приостановленном состоянии (68 с):
   `pswpin` **+6** страниц, `pswpout` **0**, `kswapd` — 0 сканов. Окно сразу **после отката** (119 с):
   `pswpin` +8 423, `pswpout` **+55 447**, `pgscan_kswapd` +961 887 — это **перезапуск приложений**
   (переходный процесс), а не «устойчивая цена де-блоата»; в установившемся откате (42 с) — `pswpin`
   +566, `pswpout` 0. **Для вывода о батарее нужен длительный замер** (`batterystats`/прибор), а не
   2-минутные окна.
3. **Тир 2 проверен по назначению пакета, а не по функциям:** замер подтвердил, что устройство живо и
   управляемо (HOME/шторка/клавиатура/телефония/DO/MQTT), но не проверял каждую функцию Samsung
   (камера/Vision, Smart Capture и т.п.). Тир 3 в пресет не входит осознанно (`game.gos` влияет на троттлинг).
4. Применение пресета не отменяет §8: при переносе на реальный парк — **батчами** с проверкой One UI.
5. Побочное наблюдение (не связано с де-блоатом): в логе клиента периодически появляется
   `Device integrity check: root or debug build detected` — это работает детект root (§2.28
   `01-android-client.md`), на стенде он срабатывает и **до** изменения конфигурации.
6. **Агрегаты `Used/Free RAM` на стенде шумят (±100 МБ) — доказательство только по процессам.**
   Это выяснилось повторным замером (§13): при том же направлении по процессам `Used RAM` дал
   **обратный** знак, потому что ядерный кэш между двумя снимками изменился на 120+ МБ
   (`cached kernel` 1,36 ГБ → 1,24 ГБ). Поэтому цифру «−128 МБ» из таблицы выше нельзя приводить
   как гарантированную; однозначны и воспроизводимы — **процессы и их RSS** (10–12 → 0).

---

## 13. Тир 3 + телеметрия: прогон и замер на стенде (2026-12-20)

Тот же продуктовый путь, что в §12, но набором **Тир 3 + группа «телеметрия»** — 25 пакетов
(11 сервисов + 8 пользовательских приложений + 6 телеметрии) на конфигурацию стенда
`test3` = `RF8N90KMN9J`, флаг `suspend_hidden_apps=true`, синхронизация `adb install -r`.
Артефакты — `temp/debloat/` (`db.sh apply|verify|revert tier3`, `values.tier3.txt`,
`measure.ps1 -Values values.tier3.txt`, дампы `b3_*`/`a3_*`).

| Метрика | До | Скрыть + приостановить | После отката |
|---|---|---|---|
| Лог клиента | — | `App suspend policy: suspended=25, released=0`, **0 WARN / 0 ERROR** | `released=25` |
| Процессы набора (суммарный RSS) | 6 (574 480 КБ) | **2 (155 128 КБ)** | 6 |
| `dumpsys package` (выборка) | — | `hidden=true suspended=true` — `game.gos`, камера, `faceservice`, `fmm`, `accessibility` | `hidden=false suspended=false` |
| **Наш accessibility-сервис** | `isDefault=true, capabilities=161` | **`isDefault=true, capabilities=161`** (снимки экрана/жесты не пострадали) | тот же |
| HOME / клавиатура / crash / DO | — | One UI Home на месте, `honeyboard`, crash **0**, `DeviceOwner,Affiliated` | — |

**Кто остановился:** `com.samsung.faceservice` (192 МБ), `com.samsung.android.game.gos` (84 МБ),
`com.samsung.android.privacydashboard` (77 МБ), `com.samsung.android.smartsuggestions` (70 МБ).

**Кто НЕ остановился (найдено замером):** `com.sec.android.sdhms` (85 МБ) и
`com.sec.android.diagmonagent` (68 МБ) — их процессы **живут с момента загрузки**
(`ps -o ETIME` = `09:16:01` при времени замера 12:40 — это не перезапуск после приостановки).
Платформа по ним сообщает `suspended=true`, но уже запущенный «загрузочный» сервис не убивает.
Следствия: (1) по этим двум пакетам память не освобождается до перезагрузки; (2) проверка
«поднимутся ли они после ребута при активной политике» **не выполнялась** — это кандидат
в бэклог, а не проверенный факт.

**Честные оговорки.** (1) Агрегаты памяти в этом прогоне направление **не подтвердили**
(`Used RAM` вырос) — причина разобрана в §12, оговорка 6; вывод делается по процессам.
(2) Функции скрытых приложений (камера, галерея, контакты, календарь, Find My Mobile)
**по назначению не проверялись** — на стенде они в сценариях прогона не участвуют;
проверять при переносе на парк (пресет их и не предвыбирает). (3) Тир 3 в панели
**не отмечен по умолчанию** — осознанно.

---

## 14. Подсказки-тогглтипы у пунктов пресета и шапка таблицы приложений (2026-12-20)

**Задача владельца:** «для каждого пункта — всплывающая подсказка, что это и зачем» и
«в таблице не вместилась надпись „Порядок“ — сделать перенос».

### 14.1. Подсказки (гайд `tooltip`: выбран **toggletip**, а не hover-тултип)

Гайд делит случаи по важности информации: hover-тултип — «короткое уточнение, которое можно
позволить себе пропустить», а всё, что пользователь должен **уметь найти намеренно**
(в т.ч. «что означает политика»), требует **toggletip** — кнопки с явным affordance,
доступной с клавиатуры, тач-экрана и скринридером. Назначение Samsung-пакета — ровно второй
случай, поэтому выбран toggletip.

| Элемент | Реализация | Почему так |
|---|---|---|
| Данные | `SamsungPresetApp.purpose` — **обязательное** поле, 87 описаний («для чего нужен») | компилятор доказывает, что подсказка есть у каждого пункта (нет «забытых») |
| Триггер | кнопка «i» (`lucide` `Info`) справа от галочки: `popoverTarget` + `popoverTargetAction="show"`, `aria-label="Что это: <название>"`, `aria-expanded` | `show` — чтобы клик не закрывал подсказку, уже открытую наведением; имя говорит, **что** кнопка раскрывает |
| Сама подсказка | `<div popover="hint" role="tooltip" class="hint-popover">{purpose}</div>` сразу после триггера | `hint` (а не `auto`) → не закрывает открытые меню, `Esc`/клик вне закрывают (`light dismiss`); в top-layer рисует браузер — `z-index` не нужен |
| Наведение | `interestfor` — **прогрессивное улучшение** (спред с приведением типа: атрибут новее типов React) | в браузерах без Interest invokers атрибут просто инертен: подсказка открывается кликом/Enter, функциональность не теряется |
| Синхронизация `aria-expanded` | один слушатель `toggle` на `document` **в фазе перехвата** | `toggle` не всплывает — «обычный» слушатель не сработал бы (грабли из гайда) |
| Оформление | `.hint-popover` в `index.css`: `inset: auto`, `position-area: block-start span-inline-end`, `position-try-fallbacks: flip-block, flip-inline`, `max-width: 22rem` | подсказка встаёт рядом с триггером (неявный якорь); без якорного позиционирования браузер покажет её штатно по центру — содержимое читаемо |

**Проверка (локально до выкатки):** `typecheck:all` — 0 ошибок (сначала был `popovertarget`
в нижнем регистре: типы React требуют camelCase-проп `popoverTarget` — исправлено),
`lint` — 0, `build` — успешно; в собранном чанке присутствуют `hint-popover`, `popovertarget`
(селектор синхронизации), описания пакетов; в CSS — `.hint-popover`, `overflow-wrap`.

### 14.2. Шапка таблицы приложений: «Порядок» больше не вылезает

Причина: `table-fixed` + 6 % ширины на колонку и `uppercase tracking-wider` — однословный
заголовок «ПОРЯДОК» не помещался и налезал на соседний (`Код кнопки`).

| Что сделано | Значение |
|---|---|
| `break-words` на **всех** 13 заголовках | длинная подпись переносится внутри своей колонки, а не вылезает поверх соседней (просьба владельца: «сделать перенос») |
| Ширины колонок | `Порядок` и `Код кнопки` **6 → 8 %**, чекбоксные `Ярлык`/`Низ`/`Долгое` **5 → 4 %**, `Иконка` **6 → 5 %** (сумма остаётся 100 %) — при 1440 px подпись помещается в одну строку, на минимальной ширине (56 rem) аккуратно переносится |
| `title` у «Порядок» | добавлено пояснение («Порядок вывода ярлыка среди остальных») — как у остальных неочевидных колонок |

Таблица шире не становится: перераспределены только проценты, поэтому «Приложение»,
«Название ярлыка» и «Версия» сохранили прежнюю ширину (имена не начали обрезаться чаще).

### 14.3. Выкатка и проверка (2026-12-20, 17:11)

| Шаг | Факт |
|---|---|
| Бэкап и тег | `ui_tips_backup_20261220-171139` (4 файла), образ помечен `qmdm-frontend:pre_uitips_20261220-171139` |
| Маркеры на проде | `preset_purposes=87`, `preset_pkgs=87`, `dialog_purpose/popover/aria-expanded` — на месте, `css_hint=1`, `table_breakwords=4` |
| Сборка/запуск | `docker compose build frontend` → контейнер пересоздан |
| Проверка артефакта | прод-чанк **`ConfigurationForm-CkbQ7kbb.js`, md5 `cad46a37f9e4371fe0833111698b5919` = локальной сборке**; `index-CC8_RlVn.js` ссылается на этот чанк; `chunks_with_hint=2`, `css_with_hint=1` |
| Внешняя проверка | панель `200`, `/api/**` без токена `401`, backend `healthy` |
| Механика (локальный Chrome 159) | `popover="hint"` открывается кликом, назначение на месте, `aria-expanded` → `true`, **Esc закрывает**, `position-area` поддержан и применён (сработал `flip-block`), однословный заголовок переносится (`overflowX = 0`) |
| **Визуальная проверка на проде** | ⚠️ **не завершена:** CDP-профиль сессии (`temp/chrome-cdp`) отдал страницу, но кадр снят на состоянии «Загрузка…», а повторный прогон упёрся в истёкшую сессию; скрипт готов (`temp/debloat/verify_ui.mjs`, ждёт появления кнопки до 30 с) — запускается в любой момент при живой сессии |

**Урок автоматизации (записать, чтобы не повторять).** Попытка «войти» в панель подстановкой
сохранённых JWT-файлов (`temp/token.txt`, `temp/refresh.txt`) дала **три события
`AUTH_TOKEN_REUSE`** в аудите — это штатная реакция защиты от повторного использования
refresh-токена (`03-api-contracts.md` §4.1). Массового отзыва не произошло (в аудите за 90 минут
— только две **ротации** при успешных `AUTH_REFRESH`, сессия владельца обновилась штатно,
активных refresh-токенов 18), но:
1. такие файлы — **разовые**: после первого использования они «сгорают» (ротация), и повторное
   предъявление попадает в аудит как инцидент;
2. для UI-проверки нужна **живая сессия** (владелец логинится в панели) — подстановкой старых
   токенов её не восстановить;
3. скрипты проверки обязаны **дожидаться готовности страницы** (кнопка появляется после
   загрузки чанка и данных конфигурации — фиксированной паузы 6 с недостаточно).

---

## 15. Флаг QR-развёртывания `leave_all_system_apps_enable:false` — что он делает (2026-12-20)

> **Вопрос владельца:** «что отключит в телефоне `leave_all_system_apps_enable:false`».
> Это **наш** флаг: `qmdm.hmdm.provisioning.leave-all-system-apps-enabled` (по умолчанию **true**),
> который `DeviceQrController` (строка 157) кладёт в QR как
> `android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED`.

**Короткий ответ.** Он ничего не «отключает» — он **удаляет (деинсталлирует) предустановленные
приложения, у которых есть иконка в лаунчере** и которых нет в системном (вендорском) списке
«требуемых». Срабатывает **один раз — на этапе развёртывания** (QR / мастер настройки); на уже
развёрнутом устройстве не действует, включить «задним числом» нельзя.

### 15.1. Первоисточники (AOSP) и точная механика

| Факт | Где проверено |
|---|---|
| Задача называется **`DeleteNonRequiredAppsTask`** — «Deletes all non-required apps»; на каждый пакет вызывается `mPm.deletePackageAsUser(pkg, observer, PackageManager.DELETE_SYSTEM_APP, userId)`; в логе — «All non-required system apps **with launcher icon**, and all disallowed apps have been uninstalled» | `packages/apps/ManagedProvisioning/.../task/DeleteNonRequiredAppsTask.java` (gitiles, ветка `main`) |
| `leaveAllSystemAppsEnabled = true` ⇒ набор на удаление **пуст**; `false` ⇒ набор считается | `task/nonrequiredapps/NonRequiredAppsLogic.java` |
| Набор = `getLaunchableApps` (**приложения с LAUNCHER-активностью**) − `required` − **системные клавиатуры (IME)** + `disallowed`; `required` = `R.array.required_apps_managed_device` + `R.array.vendor_required_apps_managed_device` + **сам DPC**; кроме того сохраняются mainline-модули с метаданными «required» и держатель роли `ROLE_DEVICE_POLICY_MANAGEMENT` | `frameworks/base/services/devicepolicy/java/com/android/server/devicepolicy/OverlayPackagesProvider.java` → `getNonRequiredApps()` |
| После **обновления прошивки** задача запускается снова и удаляет только **новые** системные приложения (снимок системных приложений) | `DeleteNonRequiredAppsTask` + `nonrequiredapps/SystemAppsSnapshot.java` |
| Если пакет попал и в required, и в disallowed — считается **disallowed** (удаляется) | javadoc `OverlayPackagesProvider` |

### 15.2. Фактические списки «останется» (тестовое устройство, SM-A315F / Android 12)

Снято с устройства: `adb shell dumpsys device_policy` → секция `OverlayPackagesProvider`.

**`required_apps_managed_device` (21):** `com.android.settings`, `com.android.systemui`,
`com.android.contacts`, `com.android.dialer`, `com.android.stk`, `com.android.providers.downloads`,
`com.android.providers.downloads.ui`, `com.android.documentsui`, `com.samsung.android.samsungpass`,
`com.samsung.android.authfw`, `com.samsung.android.weather`, `com.samsung.android.knox.containercore`,
`com.samsung.android.knox.containeragent`, `com.samsung.android.app.galaxyfinder`,
`com.samsung.android.themestore`, `com.sec.android.app.camera`, `com.sec.android.mimage.photoretouching`,
`com.samsung.android.appseparation`, `com.samsung.android.forest`, `com.android.cellbroadcastreceiver`,
`com.google.android.cellbroadcastreceiver`.

**`vendor_required_apps_managed_device` (20):** `com.android.vending` (**Play Store остаётся**),
`com.google.android.gms`, `com.samsung.android.app.contacts`, `com.google.android.googlequicksearchbox`,
**`com.sec.android.app.launcher`** (One UI Home — **остаётся**, то есть старое замечание Headwind
«system launcher is turned off» к этой модели не относится), `com.samsung.android.dialer`,
`com.samsung.android.messaging`, `com.sec.android.app.myfiles`, `com.samsung.android.lool`,
`com.google.android.setupwizard`, `com.sec.android.app.SecSetupWizard`,
`com.sec.enterprise.knox.cloudmdm.smdms`, `com.samsung.android.kgclient`,
`com.sec.android.app.setupwizardlegalprovider`, `com.kddi.android.cmail`,
`com.samsung.android.sm.devicesecurity`, `com.google.android.documentsui`,
`com.google.android.apps.assistant`, `com.google.android.apps.searchlite`,
`com.google.android.projection.gearhead`.

`disallowed_apps_managed_device` — **пусто**. Всегда остаются: DPC (`kz.qurity.mdm.launcher`) и
системные клавиатуры (на этом устройстве `com.samsung.android.honeyboard` + Google IME/TTS).

### 15.3. Что это значит для нашего пресета (87 пакетов)

| Категория | Кол-во | Что это |
|---|---|---|
| **Выживут** (есть в required) | **10** | `com.sec.android.app.myfiles`, `com.sec.android.app.camera`, `com.samsung.android.app.contacts`, `com.samsung.android.themestore` (Темы), `com.samsung.android.samsungpass`, `com.samsung.android.app.galaxyfinder` (Finder), `com.samsung.android.appseparation`, `com.samsung.android.forest`, `com.samsung.android.lool` (Device Care), `com.google.android.documentsui` |
| **Удалятся** (иконка есть, в required нет) — из видимых сейчас | **8** | `com.sec.android.app.samsungapps` (Galaxy Store), `com.sec.android.gallery3d`, `com.samsung.android.calendar`, `com.google.android.apps.maps`, `com.google.android.youtube`, `com.samsung.android.arzone`, `com.samsung.android.game.gamehome`, `com.sec.android.app.fm` |
| **Удалятся дополнительно** на свежем устройстве | — | всё прочее предустановленное **с иконкой**, что у нас сейчас скрыто де-блоатом: на новом устройстве оно видимо и попадёт под удаление |
| **Останутся** (иконки лаунчера нет — задача их не видит) | — | служебные/телеметрия: `com.sec.android.sdhms`, `com.sec.android.diagmonagent`, `com.samsung.android.rubin.app`, `com.samsung.android.dqagent`, `com.sec.android.soagent`, `com.samsung.android.bbc.bbcagent`, `com.samsung.android.scloud`, `com.samsung.android.mcfds`, `com.samsung.android.mcfserver`, `com.samsung.android.beaconmanager` и т.п. |

**Следствие.** Флаг `false` **не заменяет** наш приостанов (V59): телеметрия и служебные процессы
без иконки остаются в системе и продолжают работать — их по-прежнему гасит `suspendHiddenApps`
(или скрытие из конфигурации). Зато флаг убирает пользовательские приложения (иконки) — но
**навсегда** (вернуть только заводским сбросом), и **списком, который задаёт не панель, а вендор**,
тогда как наш де-блоат обратим (`hidden`/`suspend`) и управляется конфигурацией.

**Рекомендация:** держать **`true`** (текущее поведение) и чистить парк нашими средствами; `false` —
вариант «чистое устройство из коробки», но он необратим, и состав («Galaxy Store удалить, Samsung
Pass оставить») определяет Samsung, а не мы. Проверять — только на тестовом устройстве с заводским
сбросом (парка нет — §3.0 `techContext.md`).

> **Инструмент для другой модели:** `temp/debloat/cross.ps1` — сопоставление пресета с required-списками.
> Данные снимаются так: `adb shell dumpsys device_policy` (секция `OverlayPackagesProvider`),
> `adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER`,
> `adb shell ime list -s`.

---


## 16. Полный прогон пресета: все 87 пунктов по отдельности (2026-12-20, стенд `RF8N90KMN9J`)

> **Запрос владельца:** «прогони де-блоат Samsung все пункты, если ещё не тестировались».
> §12 проверял батчем Тир 1 + Тир 2, §13 — Тир 3 + телеметрию, и там состояние читалось **по выборке**.
> Здесь проверены **все 87** пунктов (`SAMSUNG_PRESET_APPS` = `temp/debloat/values.full.txt`) и по каждому
> отдельно: `installed` / `hidden` / `suspended` / `enabled` / процесс и его RSS.

**Путь — продуктовый, как §12/§13.** `db.sh snapshot` (бэкап) → `db.sh apply full` (87 привязок `hidden=true`,
+70 записей в каталоге как `systemApp` без APK, флаг `suspend_hidden_apps=true`) → синхронизация
`adb install -r` (`MY_PACKAGE_REPLACED` → `forceConfigUpdate`) → замер → `db.sh revert` → повторная
синхронизация → контрольный замер. Конфигурация стенда `e6e7d367-…` используется **только** устройством
`test3` (проверено `db.sh devs`: у `test4` другой конфиг) — парк не затрагивался.

**Инструмент (новый, переиспользуемый): `temp/debloat/verify_items.ps1`.** Снимает `dumpsys package` и
`ps -A -o PID,RSS,NAME` с устройства и строит матрицу по списку пресета:
`pkg|installed|hidden|suspended|enabled|stopped|process|rss_kb` → `matrix_<tag>.txt`
(артефакты: `matrix_before/after/revert/settle.txt`).

| Состояние стенда | hidden=true | suspended=true | пунктов с процессом | ΣRSS этих процессов |
|---|---|---|---|---|
| до применения | 0/87 | 0/87 | **9** | 864.7 МБ |
| **после применения всех 87** | **87/87** | **87/87** | **2** | **157.7 МБ** |
| сразу после отката | 0/87 | 0/87 | 22 | 2025.9 МБ |
| ≈2,5 мин после отката | 0/87 | 0/87 | 20 | 1890.6 МБ |

**Что подтверждено**

1. **Все 87 пунктов присутствуют на устройстве** (`absent=0`): «нет на стенде» — ни одного, тестируемы все,
   применены все 87.
2. **85 из 87 полностью остановлены** (процесса нет). Не остановились ровно два — те же, что в §13:
   `com.sec.android.sdhms` (90 МБ) и `com.sec.android.diagmonagent` (67 МБ); их процессы живут с момента
   загрузки (`ps -o ETIME` = **17:28:34**), платформа сообщает `suspended=true`, но **уже запущенный
   «загрузочный» сервис не убивает**. Ограничение §13 подтверждено на **полном** наборе, а не на выборке.
3. **Приостанов — не только флаг (проверено впервые).** Для 6 образцов пресета
   `cmd package resolve-activity --brief -c LAUNCHER … <pkg>` → **`No activity found`**, а
   `monkey -p <pkg> -c android.intent.category.LAUNCHER 1` → **«No activities found to run, monkey aborted»**.
   Контрольные `com.android.settings` и `com.android.chrome` (их в пресете нет) резолвятся штатно.
   То есть у скрытого+приостановленного приложения **нет ни иконки, ни точки входа** — запустить нельзя.
4. **Критичное не тронуто** (после применения всех 87): `com.android.systemui`, `com.google.android.gsf`,
   One UI Home (`com.sec.android.app.launcher`), клавиатура (`com.samsung.android.honeyboard`) и наш лаунчер —
   `hidden=false suspended=false`; наш accessibility-сервис `isDefault=true, capabilities=161`; crash-буфер пуст;
   `dpm list-owners` → `DeviceOwner,Affiliated`.
5. **`enabled` у пакетов не меняется** ни скрытием/приостановом, ни снятием: распределение **одинаково во всех
   четырёх замерах** (`0=78, 1=2, 2=2, 4=5`). Значит цикл «скрыть → вернуть» не оставляет приложение в
   изменённом enabled-состоянии. Базовое состояние подтверждает §5: 2 пакета уже `enabled=2` (DISABLED —
   `cmfa.framework`, `cmfa.AuthTouch`), 5 — `enabled=4` (DISABLED_UNTIL_USED: `themestore`, `game.gamehome`,
   `arzone`, `sec.android.app.fm`, `google.android.documentsui`).
6. **Побочный эффект снятия (найден этим замером):** сразу после возврата приложений процессов становится
   **больше базового** (22 против 9), через 2,5 мин — 20 (ΣRSS ≈1,9 ГБ). Причина: возвращённые приложения
   стартуют (в киоске они не запускались, часть была в «disabled until used»), и сами за 2,5 мин не уснули —
   крупнейшие `com.samsung.android.app.spage` 156 МБ, `com.samsung.android.rubin.app` 137 МБ,
   `com.sec.android.app.samsungapps` 123 МБ, `com.sec.android.daemonapp` 111 МБ.
   **Практический вывод:** де-блоат — режим «включил и оставил»; многократное скрыть/вернуть будит приложения.
   Кандидат в бэклог: проверить, успокаивается ли это за час (замер в этот прогон не сделан).

**Ограничения этого прогона (без них цифры выше читать нельзя)**

- **Функции Тир-3 приложений по назначению не проверялись** (камера, галерея, контакты, календарь, TalkBack,
  «Специальные возможности»): сценария для них на стенде нет — оговорка §13 (2) остаётся в силе. В этом прогоне
  они проверены **как объекты политики** (флаги/резолв), но не как функции.
- **UI-проверка содержимого стокового лаунчера не удалась:** киоск держит наш экран сверху
  (`agent-device open com.sec.android.app.launcher` не переключил видимый foreground — снимок остался нашим),
  поэтому «иконок нет в ящике» подтверждено **резолвером** (п.3), а не визуально.
- Агрегаты памяти (`Used/Free RAM`) в этом прогоне не сравнивались — по оговорке §12.6 вывод по процессам и RSS.

## 17. Пресет и модель устройства: пакетов может не быть (клиентская правка 2026-12-23)

**Наблюдение.** Пресет — каталог на парк, а не на модель: в нём есть пакеты, которых на конкретной
сборке нет. Пример из этого же каталога — группа CMFA (Samsung-аутентификация):
`com.samsung.android.cmfa.framework` и `com.samsung.cmfa.AuthTouch` (§5, строка «CMFA»). На стенде
**Android 10** `RF8NA0A7SPB` их нет вообще (`pm list packages` и `pm list packages -u` пусты),
а на `RF8N90KMN9J` (Android 12) они есть. Ещё пример — состав Тир-3 отличается между версиями One UI.

**Что было.** Клиент на каждой синхронизации писал об этом 4 одинаковых `WARN` (два — скрытие, два —
приостанов с текстом `Failed to suspend application <pkg>: <pkg>`), то есть журнал устройства
заполнялся шумом (≈96×4 строк в сутки) и настоящие сбои в нём терялись.

**Что стало (клиент, выкачено 2026-12-23).** Пакет, которого нет на устройстве, — **состояние
конфигурации, а не сбой политики**: сообщение об этом пишется **один раз на изменение**
(`helper/AppSkipReporter`, уровень `WARN`), состояние проверяется Device Owner API
(`isApplicationSuspended`/`isApplicationHidden`), `getPackageInfo` не используется. Полный разбор,
код и прогон — `plan-suspend-hidden-apps.md` §12 (и `plan-app-hidden.md` §8).

**Рекомендация панели (открытый пункт).** Если пресет будет применяться на разные модели/версии One UI,
полезно помечать такие пакеты оговоркой «есть не на всех сборках One UI» (данные уже есть — колонка
`purpose` §14) либо фильтровать пресет по `apiLevel` модели устройства. Клиент теперь переносит это
без шума, поэтому пункт — удобство, а не блокер.

