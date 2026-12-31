# Progress — Состояние работ

> Отвечает на вопрос: «что уже работает, что в процессе, что осталось».
> Обновляется по мере продвижения. Читается после `activeContext.md`.

**Форма конфигурации: 8 разделов (по макету `temp/config-mockup.html`) — ✅ РЕАЛИЗОВАНО, ВЫКАЧЕНО НА ПРОД (2026-12-31).**
Frontend-only (`frontend/src/pages/ConfigurationForm.tsx`). Было 6 горизонтальных вкладок → стало 8 разделов с вертикальным
левым меню: `main`/`apps`/`screen`/`security`/`network`/`device`/`monitor`/`extra`. Панели перемаплены
(`general→main`, `kiosk→screen`), «Детальная информация»+«Настройка логирования» → `monitor`,
«Смена сервера и развёртывание» → `extra`; удалены чипы `SECURITY_SECTIONS`; добавлен индикатор несохранённых изменений.
**Валидация:** tsc 0 ошибок, eslint 0 ошибок, `vite build` ✓. **Выкатка:** safety-тег `pre_cfg8_20261231-141624`,
бэкап `cfg8_fe_backup_20261231-141624`, `up -d --build frontend` → BUILD_DONE; пост-проверки 200/401/200,
маркер «Разделы конфигурации» в бандле. **Backend/API/DTO/Flyway — без изменений.**

**Режим «Потеряно» (Lost Mode, анти-кража, V66) — ✅ РЕАЛИЗОВАНО во всех слоях + ПРОЙДЕН ПРОГОН НА УСТРОЙСТВЕ, ИСПРАВЛЕНЫ ДЕФЕКТЫ (шторм логов, задержка экрана), сирена расширена (звук+фонарик+вибрация) — 2026-12-31.**
Коммиты `4a3e8cd` (реализация + шторм), `3e6d218` (сирена/задержка). Спецификация — `plan-lost-mode.md` (§10a),
решение — `adr-035-lost-mode.md`. Слои: миграция **V66** (+ страж `DeviceLostModeSchemaTest`); backend (`Device.lost*`,
`DeviceDTO.lostMode*`, `dto/lost/*`, `LostModePolicy`, `DeviceService.activate/deactivateLostMode` + push
`lostModeChanged`, `ServerConfig.LostModeConfig`, `CommandType.PLAY_SIREN/STOP_SIREN/CLEAR_LOST_MODE`,
`DeviceController` LM1–LM3, аудит `LOST_MODE`); Android (`json/ServerConfig.LostModeConfig`, `json/PushMessage`,
`util/LostModePolicy`, `util/SirenPlayer`, `ui/LockActivity.LOCK_REASON_LOST`, `ui/MainActivity`,
`helper/ConfigUpdater.applyLostModePolicy`, `service/LocationService` форсаж, `worker/PushNotificationProcessor`,
манифест `MODIFY_AUDIO_SETTINGS`+`VIBRATE`); панель (`types/index.ts`, `api/lostMode.ts`, `LostModeCard.tsx`,
`DeviceDetail.tsx`, бейдж «ПОТЕРЯНО»). **Contract Guard:** `api-surface.txt` — только LM1–LM3. **Валидация:**
backend `test`, Android `testMasterReleaseUnitTest`+`assembleMasterRelease` (R8), панель typecheck/lint/build —
всё зелёное.

**Дефект A (шторм логов):** экран потери писал «Lost mode screen» на каждом (пере)создании `LockActivity`,
а `ConfigUpdater.applyLostModePolicy` пере-отправлял `ACTION_LOST_MODE` на каждой синхронизации → цикл →
**112 175 записей/22 мин**. Исправлено: идемпотентность (DE-ключ `mdm_lost_mode_active`), debounce, throttle лога.
**Дефект B (S6, экран с 5–6 попыток):** debounce проверялся после `lockScreenShown=true` (отброшенный старт
«залипал»); исправлено — проверка до флага, debounce 2000→500 мс.
**Фича C (сирена):** `Ringtone` (одноразовый) → `MediaPlayer` `setLooping(true)` (непрерывный звук) + **фонарик**
(`setTorchMode` блинк) + **вибрация** (`VIBRATE`).

**✅ ПРОГОН `RF8N90KMN9J` (панельный id `test3`, 2026-12-31):** APK `adb install -r` → Success (14:06:09),
Device Owner сохранён; Lost: активация → `LockActivity` за **~1.5 с, 1 попытка**; снятие → `LauncherAlias`;
`logs` = **0 строк** (шторма нет). Сирена: `PLAY_SIREN` → MediaPlayer looping ALARM + torch camera 0 ON/OFF +
вибро, **без ошибок**; `STOP_SIREN` → стоп. Прод `qmdm.qrity.kz` здоров (панель `200`, аноним `401`, health `200`).
**Осталось:** версия/раздача APK через каталог (по `adr-028`) — по решению владельца.


Контракты — `.clinerules/03-api-contracts.md` §4.2 (LM1–LM3), §3.1 (поля/типы).

---

**Релиз 5.28.1 — ✅ ЗАВЕРШЁН ПОЛНОСТЬЮ (2026-12-30).** Собран, выкачен на прод `qmdm.qrity.kz`,
APK раздан на устройство **и загружен в каталог панели**, закоммичен (`f5427ca`), помечен тегом
`v5.28.1` и **отправлен в `origin`** (коммиты `main` + теги `v5.28.0`/`v5.28.1`).
Состав: PATCH (ревизия COSU `ProUtils` — 3 дефекта, фикс самоперезапуска лаунчера в киоске,
возврат удалённых приложений за 15 мин, MQTT `MqttConnectGuard`, V65 `uninstallUnlistedApps`,
push `configUpdated` при назначении конфигурации). Версия `5.28.0 → 5.28.1` (`versionCode 5028001`).
Прод-проверки: backend `Up (healthy)` + `Started QmdmApplication`, `/actuator/health=UP`,
панель `200`, `/api/**` анонимно `401`, бандл `index-CORyDIPY.js` содержит `5.28.1`.
Устройство `RF8N90KMN9J`: `versionName=5.28.1`, Device Owner сохранён, `mLockTaskModeState=LOCKED`.
Каталог панели: `Application 584713d9-…` → `5.28.1`, `application_versions id 29`
(checksum `3267b598…` = SHA-256 локальной сборки). Git: `origin/main` = `f5427ca` (174 коммита),
теги `v5.28.0`/`v5.28.1` в origin.


**Ревизия ядра киоска (COSU) `ProUtils` — ✅ исправлено и ПОДТВЕРЖДЕНО НА УСТРОЙСТВЕ (2026-12-30, RF8N90KMN9J).**
Аудит реализации COSU выявил и закрыл **3 дефекта**: (1) `startCosuKioskMode` при
`IllegalArgumentException` от `startLockTask()` **возвращал `true`**, хотя киоск не запущен — вызывающий
прерывал отрисовку рабочего стола (теперь `false`); (2) `updateKioskAllowedApps` вызывал
`setLockTaskPackages` **без `try/catch`** — `SecurityException` роняла ресивер `ACTION_KIOSK_MODE`
(теперь обёрнут, возвращает `boolean`); (3) `isKioskModeRunning` использовал «магическое» `== 1`
(теперь `ActivityManager.LOCK_TASK_MODE_LOCKED`). **Упрощения:** единая точка выхода из lock task
`ProUtils.unlockKiosk` (перегрузки `Activity`/`Context` — переиспользуется в `PushNotificationProcessor`,
удалено дублирование и мёртвые импорты); `preventStatusBarExpansion`/`preventApplicationsList`
возвращают `null` при провале `addView`; `getAllowedApps` — читаемые имена и типизированный
`HashSet<String>`; убрано дублирующее описание маски фич. Файлы: `pro/ProUtils.java`,
`worker/PushNotificationProcessor.java`, `.clinerules/01-android-client.md` §2.16. **Backend/контракты/БД
не затронуты.** Валидация: 423 unit-теста/0 сбоев, lint без ошибок, R8 — BUILD SUCCESSFUL, APK 3 166 502 Б.
Прогон на `RF8N90KMN9J`: Device Owner сохранён, `mLockTaskModeState=LOCKED`, MQTT/push/логи живы, 0 FATAL.
**Версия не бампана** (APK `5.28.0`) — установлено вручную по `adb`; для раздачи через каталог нужен релиз.

---

**Дефект «удалённое на телефоне приложение из конфигурации не возвращается» — ✅ исправлено и ПОДТВЕРЖДЕНО НА УСТРОЙСТВЕ (2026-12-29, RF8NA0A7SPB).**
Причина: удаление происходит на **устройстве**, сервер о нём не знает; клиент перечитывает конфигурацию только по push
`configUpdated` (приходит лишь при **сохранении** конфигурации в панели) либо по **6-часовому** таймеру
(`PushNotificationWorker.CONFIG_UPDATE_INTERVAL`); `ScheduledAppUpdateWorker` (15 мин) при отсутствии окна
`appUpdateFrom/To` выходит сразу. Итог: удалённое приложение не возвращалось до 6-часового цикла.
Фикс (клиент): `PushNotificationWorker.doWork()` → `reconcileMissingApps()` — при отсутствии приложения конфигурации
на устройстве форсит `ConfigUpdater.forceConfigUpdate`; решение — чистая `util/AppInstallDriftPolicy.missingConfigApp`
(JVM-тесты, +8), учитываются только `type=app`, непустой `url`, `!remove`. Диагностика контура: MQTT-канал был жив
(брокер: `CONNACK`+`SUBACK`, `PINGREQ`/5 мин), устройство привязано к `test_deeploy`, конфигурация перечитана в 15:22.
Прогон `RF8NA0A7SPB`: удалил `com.ulfdittmer.android.ping` в 17:11:23 → в **17:22:30** (ближайший цикл) лог
`Configured application missing on device, forcing configuration update` → `marking app … to install` →
`Installation session committed` → `pm list packages` показывает приложение **снова установлено** (≈11 мин, не «часы»).
APK 3.02 MB (`testMasterReleaseUnitTest` + `assembleMasterRelease`/R8 — BUILD SUCCESSFUL), установлен на
`RF8NA0A7SPB` и `RF8N90KMN9J`. Правило — `.clinerules/01-android-client.md` §2.41. **Версия не бампана** (APK `5.28.0`):
для раздачи через каталог панели нужен релиз по `adr-028`.

---

**Дефект «киоск + `blockUnlistedApps`: открытие Галереи вешает лаунчер» — ✅ исправлено и ПОДТВЕРЖДЕНО НА УСТРОЙСТВЕ (2026-12-29).**
Причина: в киоске QMDM сам = HOME, а `hideApplicationNotAllowed()` безусловно вызывал `openDefaultLauncher()`
(`ACTION_MAIN`/`CATEGORY_HOME`) → самоперезапуск HOME → цикл «HOME → launch → finish → HOME» → зависание.
Фикс: чистое `AppLaunchPolicy.shouldOpenDefaultLauncher(qmdmIsHome)` — возврат только когда QMDM **не** HOME;
`hideApplicationNotAllowed()` сбрасывает `blockToastHandled` и снимает `EXTRA_BLOCKED_PACKAGE` (разрыв петли);
в киоске остаёмся на рабочем столе QMDM с тостом (чужое приложение уже свёрнуто `pressHome()`). Файлы:
`util/AppLaunchPolicy.java`, `ui/MainActivity.java`, `AppLaunchPolicyTest.java` (+2 теста → 16). Валидация:
`test`/`assembleMasterRelease`/`lintMasterRelease` (R8) — BUILD SUCCESSFUL, APK 3.02 MB, lint 0 errors.
**Прогон на устройстве — ПРОЙДЕН (2026-12-29):** новый APK (`adb install -r`) на `RF8N90KMN9J`,
Device Owner сохранён, kiosk (`mLockTaskModeState=LOCKED`). «Мои файлы → Изображения → фото →
резолвер → Галерея» → `Blocked package by accessibility: com.sec.android.gallery3d` →
`… home=true`; **pid стабилен, шторма/цикла нет, 0 FATAL**. Правило — `01-android-client.md` §2.19.
**Осталось:** выкатка (APK уже стоит на `RF8N90KMN9J`; `RF8NA0A7SPB` — при необходимости).

---
**Удаление приложений вне списка конфигурации (`uninstallUnlistedApps`, V65) — ✅ реализовано, провалидировано статикой И выкачено (2026-12-29).**
**Валидация (финал):** backend `compileJava` + `test` (вкл. Contract Guard + страж `ConfigurationUninstallUnlistedAppsSchemaTest` 2/2)
— BUILD SUCCESSFUL; Android `:app:testMasterReleaseUnitTest` (вкл. `UninstallPolicyTest` **12/0/0**) +
`:app:assembleMasterRelease` (R8) — BUILD SUCCESSFUL; frontend `typecheck:all` + `lint` — без ошибок.
**✅ ВЫКАЧКА ВЫПОЛНЕНА (2026-12-29):** backend+frontend на `qmdm.qrity.kz` (safety-теги `pre_v65uninstall_*`,
бэкап исходников; **Flyway применила V65** `success=true`, backend `Up (healthy)`, панель `200`, anon API `401`,
чанк `ConfigurationForm-*.js` содержит `uninstallUnlistedApps`); **APK v5.28.0** (3.02 MB, R8) на
`RF8N90KMN9J` (Android 12, Device Owner сохранён; 0 FATAL) и `RF8NA0A7SPB` (Android 10, MQTT ping success; 0 FATAL).
**⏳ Осталось — только по явному решению владельца (деструктивно):** E2E-включение флага на устройстве
(флаг default OFF, ни одна прод-конфигурация его не включает; удаление приложений — необратимая операция, §3 `04-security-mdm.md`).

**Удаление приложений вне списка конфигурации (`uninstallUnlistedApps`, V65) — ✅ реализовано (2026-12-29).**
Один флаг конфигурации (по умолчанию выключен) управляет **двумя** механизмами удаления приложений,
которых нет в `applications`: (А) при **назначении другой конфигурации** сервер ставит `UNINSTALL_APP`
(push `uninstallApp`, TTL 30 мин) приложениям прежней, отсутствующим в новой —
`DeviceService.assignConfiguration` → `collectStaleAppUninstalls`, публикация после коммита
(`runAfterCommit`); (Б) при **синхронизации** клиент удаляет **сторонние** (не-системные) приложения,
установленные вручную — `ConfigUpdater.applyUninstallUnlistedPolicy` → `helper/AppUninstallManager` →
чистая `util/UninstallPolicy` (+12 JVM-тестов `UninstallPolicyTest`). Отличие от `blockUnlistedApps`
(V40): тот блокирует запуск, этот удаляет. **Инварианты безопасности:** флаг выкл / список приложений
пуст ⇒ не удалять; системные (`FLAG_SYSTEM`) и критичные (свой, HOME-лаунчеры, клавиатура, SystemUI,
GSF, «Настройки», установщик, permission controller) не удаляются никогда; только под Device Owner.
Слои: миграция **V65** + страж `ConfigurationUninstallUnlistedAppsSchemaTest`; backend (`Configuration`,
DTO `ConfigurationRequest/Response`/`dto/hmdm/ServerConfig`, `ServerConfigMapper`, `ConfigurationService`,
`DeviceService`); Android (`json/ServerConfig`, `util/UninstallPolicy`, `helper/AppUninstallManager`,
`ConfigUpdater`); frontend (`types/index.ts`, `ConfigurationForm.tsx` — тумблер «Удалять приложения вне
списка»). Контракт аддитивный (`api-surface.txt` без диффа). Спецификация —
`memory-bank/plan-uninstall-unlisted-apps.md`. **Валидация:** backend `compileJava` + `test` ✅ (вкл.
Contract Guard + страж), Android `:app:compileMasterReleaseJavaWithJavac` ✅ (см. детали ниже).

---


> Обновляется по мере продвижения. Читается после `activeContext.md`.

**Обслуживание репозитория: чистка `temp/` (−2.83 ГБ, −89 %) — ✅ (2026-12-29).**
Папка `temp/` (вне git) уменьшена **3.18 ГБ → ~347 МБ**. Удалены отладочные Chrome-профили, кэши
(npm/platform-tools), крупные лог-дампы, архивы выкаток, скрап-файлы и папки `apkchk`/`apuppet-*`/
`sigcmp`/`bundles`/`tts` (решение владельца). Сохранён toolbox: `agent-device`, `debloat` (скрипты),
`p0deploy`, `panelcheck/profile_ui.mjs`, `*deploy/`-каталоги, `ux-verify-*-2026` (скрипты), `chrome-cdp`.
⚠️ **Инцидент:** ошибка `Get-ChildItem -File -Include` без `-Recurse` удалила все файлы верхнего уровня,
включая ~20 canonical-скриптов (папка вне git, не восстановимы). Устранено повторным созданием
референсимых правилами файлов (`uidump.py`, `rt_codemod.mjs`+`rt_targets.json`, `mqtt_race_test.ps1`,
`cdp_probe.ps1`, `cdp_token.mjs`, `решение-адаптация.md`, `решение.txt`-указатель) с проверкой синтаксиса;
`.clinerules/workflows/deploy.md` §2.3 поправлен. Разовsые deploy/e2e-скрипты не восстанавливались намеренно
(их команды — в регламенте выкатки). Детали — `activeContext.md` (запись 2026-12-29).

---



**Дефект «назначение конфигурации из карточки устройства не применяется» — ✅ исправлено, выкачено, проверено сквозняком (2026-12-28).**
`DeviceService.assignConfiguration` теперь публикует `configUpdated` через MQTT **после коммита**
(`publishConfigUpdatedAfterCommit`); `DeviceController.assignConfiguration` делегирует в сервис
(устранено дублирование — §02 §1). Причина: прямая привязка из панели сохраняла конфигурацию на сервере,
но **не отправляла push** устройству, а периодический 15-мин воркер клиента конфигурацию не перечитывает
(только очередь команд) — подхват был лишь по 6-часовому таймеру. Проверка на `RF8NA0A7SPB`:
backend `configUpdated push … sent=true`; устройство `Got Push Message, type configUpdated` → `Configuration updated`.
Backend `test` (вкл. Contract Guard) — BUILD SUCCESSFUL; выкачено на прод (`qmdm-backend` Up healthy). Миграций нет.

---

**Релиз 5.28.0: закоммичен, собран, выкачен, проверен на устройстве, помечен тегом — ✅ (2026-12-28).**
Версия `5.27.0 → 5.28.0` (MINOR; `versionCode 5028000`) через `tools/bump-version.ps1 -Part minor`
(корень + зеркала). CHANGELOG: раздел `[5.28.0]` (пакеты приложений V64, клонирование конфигурации, живой
предпросмотр; правки предпросмотра/пакетов/панели; Security ADR-030/031; чистка мёртвого кода; docs →
Astro Starlight). **Коммит `57dca74`** (135 файлов, без секретов), **тег `v5.28.0`**. Android:
`assembleMasterRelease`+`test`+`lint` = BUILD SUCCESSFUL, **398 тестов/0 сбоев**, R8 без активного `-dontoptimize`,
APK 3 164 733 Б (`5.28.0`/5028000). **Прогон `RF8N90KMN9J`** (`install -r` Success; реальный рестарт через
`kill -9`): Device Owner сохранён, `versions match: 5.28.0`, MQTT `connect success!`, логи выгружены,
`SendDeviceInfo HTTP 200`, `Serial number`, **0 FATAL**. **Каталог панели:** APK загружен (`upload-apk-info` 200,
checksum `e082fbe9…`), `Application 584713d9-…` и `application_versions` id 23 → `5.28.0`. **Выкатка:**
safety-тег `qmdm-frontend:pre_rel528_20261228-161735`, бэкапы; backend `Up (healthy)`/`Started QmdmApplication`,
frontend `Up`, панель `200`, `/api/**` `401`, бандл с `5.28.0`; compose не перезаписан. Образ работающего
backend тег не создался (`No such image` — известная находка, откат backend только пересборкой).

---
**Панель «Приложения»: порядок колонок «Название → Версия → ID пакета → Действия» — ✅ выкачено и проверено (2026-12-28).**
Переставлены `<th>`/`<td>` в таблице каталога (`frontend/src/pages/Applications.tsx`); `data-label`
не менялись (карточный режим сохраняет подписи). Backend/контракты/клиент не затронуты. Валидация:
`typecheck:all`(0)+`lint`(0)+`build` ✓. **Выкачено** (safety-тег `qmdm-frontend:pre_apporder_20261228-164129`,
бэкап `apporder_fe_backup_20261228-164129`); md5 совпал; панель `200`, `/api/**` `401`; в разданном бандле
`Applications-D8jEc3RQ.js` порядок `Название` < `Версия` < `ID пакета` подтверждён.

---

**Предпросмотр экрана: из подсказки по ярлыку убран ID приложения — ✅ выкачено и проверено (2026-12-28).**
В `AppHint` (`frontend/src/components/configuration/DevicePreviewEmulator.tsx`) удалена вторая строка
подсказки с `{app.id}` — осталось только название. Поле `PreviewApp.id` сохранено (React `key`).
Валидация: `typecheck:all`(0)+`lint`(0)+`build` ✓. **Выкачено** (safety-тег
`qmdm-frontend:pre_hintid_20261228-171132`, бэкап `hintid_fe_backup_20261228-171132`); md5 совпал;
панель `200`, `/api/**` `401`; в разданном бандле `ConfigurationForm-creSquUj.js` ID в подсказке отсутствует.

---




**Эмулятор предпросмотра: нижний ряд ярлыков в размер ячейки + читаемая подсказка в тёмной теме — ✅ выкачено и проверено (2026-12-28).**
Три замечания владельца. (1) При **одном** приложении с «поместить ярлык в нижний ряд» (`bottom`)
иконка занимала полэкрана: эмулятор строил нижний ряд как `repeat(bottomApps.length, minmax(0,1fr))`,
тогда как клиент (`MainActivity`: `GridLayoutManager(this, min(bottomAppCount, spanCount))`,
ячейка `item_app.xml` `app_list_item_size=100dp`) держит **ширину ячейки = ширину ячейки сетки**.
Фикс: нижний ряд — `repeat(${columns}, minmax(0,1fr))` (как основная сетка) ⇒ один ярлык = одна ячейка.
(2) «Альбом» — владелец уточнил: **оставить как на реальном Android** (часы/Wi-Fi сверху) — «я ошибся»,
правкой не закрывается. (3) В **тёмной теме** не были видны описания в подсказке по ярлыку: `AppHint`
использовал `bg-gray-900/95` (в тёмной теме токен `--color-gray-900` становится `#f8fafc`, «белеет»)
+ `text-white` ⇒ «белым по белому». Фикс: фиксированный тёмный фон `bg-[#0f172a]/95`. Заодно убран тот же
дефект у макета корпуса/статус-бара/навбара (`border-[#1f2937] bg-[#111827]`, `text-[#1f2937]`,
`bg-[#374151]/70`): они зависят от темы **Android** в предпросмотре, а не от темы панели.
Изменения — только frontend (`components/configuration/DevicePreviewEmulator.tsx`); `/rest/**`, backend,
Android-клиент не затронуты. Валидация: `typecheck:all`(0)+`lint`(exit 0)+`build` ✓. **Выкачено**
(safety-тег `qmdm-frontend:pre_bottomhint_20261228-152155`, бэкап `bottomhint_fe_backup_20261228-152155`);
md5 серверного файла совпал с локальным; панель `200`, `/api/**` `401`; в разданном бандле
`ConfigurationForm-DWEtFU4O.js` — оба grid `repeat(${y}, minmax(0, 1fr))`, `0f172a`=1, `1f2937`=2,
`374151`=2, старого `bg-gray-900/95`=0.

**Повторное замечание (2026-12-28): ярлыки нижнего ряда залезали под нижнюю панель.** `NavBar`
нарисован absolute у нижнего края корпуса, а контент под него место не резервировал. Фикс в
`ScreenBody` (`DevicePreviewEmulator.tsx`): контейнер содержимого — `pb-6` (портрет) / `pr-6`
(альбом) в «дизайн-px» (≈24, перекрывает полосу навигации ~24 и рельс ~20). Проценты не годятся:
`padding-%` в CSS считается от **ширины** контейнера. Валидация `typecheck:all`+`lint`(0)+`build` ✓.
**Выкачено** (safety-тег `qmdm-frontend:pre_liftbottom_20261228-153908`, бэкап
`liftbottom_fe_backup_20261228-153908`); md5 совпал; панель `200`, `/api/**` `401`; в разданном
бандле `ConfigurationForm-VjtLGFpr.js` — `pb-6`=1, `pr-6`=1, старого `pr-[3%]`=0.

---

**Эмулятор предпросмотра: поворот панелей, соразмерные иконки, «нижний ряд» ярлыков — ✅ выкачено и проверено (2026-12-28).**
Три замечания владельца. (1) В «Альбоме» навигационная панель теперь **вертикальный рельс у правого
края** (иконки развёрнуты, вырез камеры — у левого края), статус-бар — горизонтальный сверху (как на
реальном Android); контент освобождает место (`pr-[3%]`). (2) Иконки соразмерны телефону: размер
считается от **ширины grid-ячейки** (`calc(100% * (0.5 * iconScale))`, как клиентские
`app_icon_size`(50dp)/`app_list_item_size`(100dp)) — при «Большие» иконки не наезжают (живой замер:
`iconW/cellW = 0.70`, перекрытие −18.2). (3) Приложения с `bottom=true` рендерятся **отдельной
строкой** у нижнего края (`activity_bottom_layout`). Изменения — только frontend
(`utils/configPreview.ts` + `components/configuration/DevicePreviewEmulator.tsx`); контур `/rest/**`,
backend, Android-клиент не затронуты. **Выкачено** (safety-теги `pre_panels_*`/`pre_panels2_*`, бэкапы
`panels*_fe_backup_*`); провенанс md5 совпал, `qmdm-frontend running`, панель 200, `/api/**` 401.
**Живой прогон (Chrome+CDP, `temp/verify_panels.mjs`):** поворот панели, соразмерные иконки и нижний
ряд подтверждены. Валидация: `typecheck:all`(0)+`lint`(0)+`build` ✅.

---

**Ориентация экрана устройства (поле `orientation`) — ложная правка откачена, исходное поведение восстановлено (2026-12-28).**
Решение владельца: `android:screenOrientation="portrait"` у `LockActivity` — **осознанное, не дефект**
(экран блокировки всегда портретный); при «Запускать с другим лаунчером» (`runDefaultLauncher=true`)
в One UI ориентацию навязать нельзя — это **штатное поведение, не дефект**. Откачены три файла
(`git checkout`): `AndroidManifest.xml` (портрет у `LockActivity` возвращён), `ui/LockActivity.java`
(удалены `applyConfiguredOrientation()` и импорт `BuildConfig`), `ui/MainActivity.java` (применение
ориентации — снова **только** в ветке «режим блокировки Qurity MDM» по «замку» `orientationLocked`,
исключён перенос на все пути). `Utils.setOrientation` (единая точка) сохранён. Правило —
`.clinerules/01-android-client.md` §2.17 (переписано под фактическое поведение).

---

**Видео-обои (live-wallpaper) — спецификация готова, реализация отложена владельцем (2026-12-28).**
Задача: заменить видео-обои One UI на свои (видео MP4 из панели). Решение — **A-exec**: собственный
`WallpaperService` (рендер видео на `Surface` через `MediaPlayer`) → настоящие системные обои; активация
через `ACTION_CHANGE_LIVE_WALLPAPER` + системный preview, нажатие «Установить» автоматизируется нашим
`AccessibilityService` (`dispatchGesture`/`performAction(ACTION_CLICK)`); фолбэк — ручное подтверждение.
Кода нет. Документы: `memory-bank/plan-video-wallpaper.md`, `memory-bank/adr-034-video-wallpaper.md`.
Миграция при реализации — **V65**; контур `/rest/**` меняется аддитивно (поля `ServerConfig`).
Первый шаг реализации — **спайк на `RF8N90KMN9J`** (ловит ли accessibility-сервис кнопку «Установить»).

---

**Предпросмотр конфигурации: реальный поворот «Альбом», вписывание иконок, большое окно «Открыть крупно», кнопки-иконки — ✅ выкачено (2026-12-28).**
«Альбом» раньше менял только соотношение сторон корпуса — разметка внутри оставалась портретной
(выглядело «урезанием»). Решение: экран рисуется в дизайн-размере (`SCREEN_SIZE`: портрет `200×433`,
альбом `433×200`) и целиком масштабируется `transform: scale()` (`useFitScale`/`ResizeObserver`);
в альбоме сетка `grid-cols-6` и меньшие элементы → иконки влезают (`visible 9/9`).
Диалог «Открыть крупно»: `max-w-5xl w-[92vw]`, тело `h-[85dvh]`; `useFitScale` дозамеряет по
`requestAnimationFrame` (масштаб у `<dialog>` ранее оставался 1); ориентация общая для панели и диалога.
Кнопки режима/ориентации — только иконки. Проверено (Chrome+CDP): `ratio 0.48 → 2.09`, `cols 4 → 6`,
диалог `1024×702` / кадр `992×475`. Валидация: `typecheck:all`+`lint`(0)+`build` ✅; панель 200,
`/api/**` 401. Разбор — `plan-config-preview-icons-floating.md` §7.3.


(1) **Иконка Certex VPN** — реальный дефект: `apk-parser` `getAllIcons()` бросает исключение на
записи adaptive-icon (`mipmap-anydpi-v21/*.xml`) для APK, у которых **есть** PNG-иконки; прежний
цикл вызывал `isFile()` внутри общего `try`, исключение обрывало перебор → `null` (иконка не
извлекалась вовсе). Фикс: проверка каждой записи в своём `try/catch`. Прод: `upload-apk-info` →
`iconUrl` (.png 15 КБ), каталог обновлён, в эмуляторе иконка видна. (2) Порядок приложений в сетке
— по «Порядку» (`sortOrder`, дефолт 20). (3) «Альбом» теперь вписывается в окно **замером**
(`useFitBox`/`ResizeObserver`; CSS `aspect-ratio`+`max-*` выдавал ширину из высоты и вылезал).
(4) Предпросмотр растянут по вертикали (`.preview-float-window`, `calc(100dvh - var(--preview-top) - 12px)`).
Валидация: backend `compileJava`+`test` ✅, frontend `typecheck:all`+`lint`(0)+`build` ✅; выкачено
(`pre_iconfix_be_*`/`pre_iconfix_fe_*`), панель 200, `/api/**` 401. Разбор — `plan-config-preview-icons-floating.md` §7.2.


Причина «поплывшей» вёрстки конфигурации: правая колонка 320px (`lg:grid-cols-[minmax(0,1fr)_320px]`)
сужала форму до 744px (таблица внутри 896px), панель уходила за закреплённый футер. **Backend:**
`ApkInspectionService.readIcon()` (`apk-parser` `getAllIcons()`, макс. плотность, `isFile()==true`;
лимит 256 КБ, magic bytes png/jpg/webp) → файл `uploads/apk/<uuid>.<ext>` (`SafeFileNamePolicy`),
аддитивное поле **`iconUrl`** в ответе `upload-apk-info`; при неудаче `null` (загрузка не падает).
**Frontend:** `ConfigPreviewPanel` → плавающее схлопываемое окно (`position: fixed`, z-50, drag за
заголовок, `Esc`, пилюля при сворачивании, `sessionStorage`); `ConfigurationForm` — форма во всю
ширину + резолв иконки `app.iconUrl || каталог[id]`; `Applications` кладёт `info.iconUrl` в форму.
Валидация: backend `compileJava`+`test` ✅, frontend `typecheck:all`+`lint`(0)+`build` ✅,
`api-surface.txt` без диффа. Выкачено (safety-теги `pre_previewicon_be_*`/`pre_previewfloat_fe_*`):
backend healthy/UP, панель 200, `/api/**` 401. Живой прогон (Chrome+CDP): форма `width=1088`,
окно `position=fixed z-50`, сворачивание в пилюлю; **E2E иконки** `upload-apk-info` → `200` +
`iconUrl` (webp 19 552 Б, `<img>` 192×192). Инцидент выкатки: backend-`tar` распаковался не в тот
каталог (поймано `grep`, исправлено). Спецификация — `memory-bank/plan-config-preview-icons-floating.md`.


Клиентская визуализация конфигурации: `mapConfigToPreviewState` (`utils/configPreview.ts`) → `DevicePreviewEmulator`
(корпус 9:19.5, статус-бар, режимы «Рабочий стол / Блокировка / Шторка», подсказка по приложению, баннер киоска)
+ `ConfigPreviewPanel` (тема Android, «открыть крупно» в нативном `<dialog>`) + сплит-экран в `ConfigurationForm.tsx`
(`lg:grid-cols-[minmax(0,1fr)_320px]`, панель `lg:sticky lg:top-24`). В этой задаче закрыт пропущенный пункт
`решение.txt` §4 — **ориентация**: в `ConfigPreviewState` добавлено `orientation: 'PORTRAIT'|'LANDSCAPE'`,
в эмуляторе — `OrientationToggle` (`aria-pressed`) и `FRAME_SIZE` (портрет 300×9/19.5, альбом 620×19.5/9);
старт из `state.orientation` + синхронизация при смене в форме (визуально, конфигурацию не меняет).
Сверка «никаких догадок»: `lockScreenInfo`/`DISALLOW_CAMERA` в проекте нет (используются `description`/
`organizationName` и CSV `restrictions`); пакеты приложений (V64) как сущность в форме не видны — не рисуются.
Валидация: `tsc` app — 0 ошибок, `eslint` — чисто, `vite build` — ✓ built. Backend/контракты/Android не менялись.
Документ — `memory-bank/plan-config-preview.md`. **✅ ВЫКАЧЕНО на прод и проверено на контуре** (safety-тег
`qmdm-frontend:pre_preview_20261227-181217`; новый чанк `ConfigurationForm-CQ3Iq2tv.js`; через Chrome+CDP
на порту 9222: рамка портрет `ratio=0.46` → после клика «Альбом» `ratio=2.17`, `aria-pressed` переключился;
скриншоты `temp/preview_verify/ui_{portrait,landscape,quicksettings}.png`).


**UI «Редактирование приложения»: кнопки в строке файла + ДВЕ КОЛОНКИ полей + тумблер «Системное приложение» у правого края (без прокрутки) — ✅ выкачено (2026-12-27).**
Нижний ряд кнопок удалён; «Отмена»/«Сохранить» — в строке файла (`flex items-center gap-3`, `ms-auto`), статус/URL
файла — отдельной строкой ниже (длинный «Текущий URL: …» раньше выталкивал кнопки на вторую линию). Короткие поля —
в 2 колонки (`grid grid-cols-1 sm:grid-cols-2 gap-3`) + мелкое сжатие. Тумблер «Системное приложение» прижат к правому
краю панели (`Toggle` и его ячейка получили `w-full`; было `flex items-center` — тумблер стоял сразу после подписи).
Проверено на контуре (Chrome+CDP, `temp/appdlg_probe.mjs`, `temp/toggle_probe.mjs`): высота диалога **738 → 483 px**,
`canScroll=false` и при окне 720 px с длинным URL; тумблер `gapToRightEdgePx=0`. Валидация: `typecheck:all`/`lint`/`build`.
Safety-тег `qmdm-frontend:pre_toggleright_20261227-122233`; чанк `Applications-CD83IkXl.js`; панель `200`,
`/api/**` анонимно `401`. Файл: `frontend/src/pages/Applications.tsx`.

**UI «Редактирование приложения»: кнопки «Отмена»/«Сохранить» перенесены в строку «Выбрать файл» — ✅ выкачено (2026-12-27).**
Нижний ряд кнопок удалён; «Отмена»/«Сохранить» стоят в строке файла (`flex flex-wrap items-center gap-3`:
файл → статус `min-w-0 truncate` → кнопки `ms-auto`). Окно стало ниже и помещается без прокрутки.
Валидация: `typecheck:all`/`lint`/`build`. Safety-тег `qmdm-frontend:pre_appbtn_20261227-113633`;
чанк `Applications-BucQun1v.js` содержит фикс; панель `200`, `/api/**` анонимно `401`.
Файл: `frontend/src/pages/Applications.tsx`.

**Дефект «Правка пакета приложений не сохраняется (400 / duplicate key)» — ✅ исправлено, выкачено и проверено на контуре (2026-12-27).**
`PUT /api/bundles/{id}` падал: `duplicate key value violates unique constraint "ux_app_bundle_items_app"`
(замена состава через `clear()`+`addAll()` при `orphanRemoval` — INSERT новых строк обгонял DELETE старых).
**Backend:** в `AppBundleService.update` после `clear()` добавлен `bundleRepository.flush()` (удаления до вставки);
тест `AppBundleServiceTest.updateFlushesBeforeAddingItems`. **Frontend:** `AppBundles.tsx` при правке сохраняет
поля `sortOrder/keycode/bottom/longtap/iconText/iconUrl` (раньше молча обнулялись). Выкачено (backend
`pre_bundlefix_20261227-110308`, frontend `pre_bundlefix_20261227-110616`); на контуре `PUT` тем же составом
→ `200 SAVED_OK items=4` (было `400`), состав пакета восстановлен. Файлы: `backend/.../bundle/AppBundleService.java`,
`frontend/src/pages/AppBundles.tsx`.

**Дефект «Состав пакета (0)» при редактировании пакета приложений — ✅ исправлено и выкачено на прод (2026-12-27).**
Причина: список `GET /api/bundles` отдаёт пакеты без состава (только `itemCount`), а форма редактора
заполняла состав из этого же объекта. Исправление — фронтенд догружает полный пакет через
`GET /api/bundles/{id}` (`useBundle`) и монтирует форму после загрузки (`BundleEditorLoader`).
Бэкенд не менялся. Safety-тег `qmdm-frontend:pre_bundleitems_20261227-100819`; чанк `AppBundles-BrwwReOa.js`
на проде содержит фикс; панель `200`, `/api/**` анонимно `401`. Файл: `frontend/src/pages/AppBundles.tsx`.

**Клонирование конфигурации (Clone / Duplicate Configuration) — ✅ реализовано, выкачено на прод, пост-проверки пройдены (2026-12-27).**
Создание независимой копии конфигурации: переносятся все настройки, политики, приложения и
пакеты приложений, **привязанные устройства НЕ переносятся**. Решение — **серверный deep-copy**
в одной транзакции (`ConfigurationService.duplicateConfiguration`), чтобы ни одно поле не терялось.
Маршрут `POST /api/configurations/{id}/duplicate` (C6, `.clinerules/03-api-contracts.md` §4.3);
аудит `CREATE`/`CONFIGURATION` (`{name, sourceId}`, без секретов). Frontend: кнопка «Клонировать»
+ модальное окно `DuplicateConfigurationDialog` (нативный `<dialog>`). **Миграций нет**, контур
`/rest/**` и Android-клиент не меняются. Тесты `ConfigurationServiceDuplicateTest` (5/5), backend
`test` → BUILD SUCCESSFUL, frontend `typecheck`/`lint`/`build` без ошибок, `api-surface.txt` +1 маршрут.
Выкатка: safety-теги `pre_clonecfg_be_20261227_025540`/`pre_clonecfg_fe_20261227-025817`, бэкапы;
backend `Up (healthy)`, `/api/configurations`→401, `/`→200, новый маршрут→401, чанк с `duplicate` в образе.
Документы: `memory-bank/plan-config-duplicate.md`.

**Пакеты приложений (Application Bundles) — ✅ реализовано, выкачено, серверная проверка пройдена (2026-12-26).**
Именованные наборы приложений каталога, применяемые к конфигурациям одним действием (ADD/REPLACE).
Миграция **V64** (`app_bundles`, `app_bundle_items`); API `/api/bundles` (AB1–AB7); страница панели
`/bundles`. Контур устройства `/rest/**` **не менялся**. Тесты backend зелёные (`AppBundleServiceTest`,
`AppBundlesSchemaTest`, `ApiSurfaceSnapshotTest`), frontend `typecheck`/`lint`/`build` без ошибок.
Выкачено на прод (`pre_appbundles_20261227_002307`): Flyway v64, backend healthy, `/api/bundles`→401,
панель→200. Приёмочный прогон на устройстве и живой UI-прогон — за владельцем (см. `activeContext.md`).
Документы: `memory-bank/plan-app-bundles.md`, `memory-bank/adr-033-app-bundles.md`, `.clinerules/03-api-contracts.md` §4.16.

**Документация Astro Starlight: недостающие страницы + рендер mermaid (2026-12-26).**

Диагноз: `mermaid`-блоки **не рендерились** (была зависимость `mermaid`, но не интеграция Starlight);
10 страниц-разделов были заглушками. Решено: подключён **`astro-mermaid@2.2.2` + `mermaid@^12.4.0`**
(прежний `^13` — вне peer-диапазона, ломал резолв), интеграция `mermaid()` в `astro.config.mjs`
**перед `starlight()`**; заполнены 10 страниц по реальному коду (`index`, `architecture/{overview,
components,data-model}`, `api/{overview,device-api,panel-api}`, `internals/{agent-architecture,
background-services}`); в sidebar добавлена группа «Справочные материалы» (5 standalone-`.md`).
Побочно: `plugin-api-and-app-settings.md` приведён в соответствие ADR-031. `npm run build` →
**243 страницы, Complete!, 0 ошибок**, 21× `<pre class="mermaid">` в `dist/`. Код приложения не менялся.

---


**ADR-032: mTLS — оценка и план перехода (2026-12-26, предложено, НЕ реализуется).**
Документ — `memory-bank/adr-032-mtls-evaluation.md`. Проверено по коду: mTLS **отсутствует** на всех
трёх слоях (backend `application.yml` — нет `server.ssl.client-auth`; nginx `nginx.conf`/`nginx.prod.conf` —
нет `ssl_verify_client`/`ssl_client_certificate`; Android — нет клиентского TLS-cert, `AndroidKeyStore`
используется только как локальное хранилище ключей HMAC/TOTP). Доверие сервер→устройство держится на
**per-device HMAC** (ADR-030). ADR-032 фиксирует: mTLS не внедряем без триггера (§4), кандидатная модель —
«mTLS **поверх** HMAC», приватный ключ только в Keystore/StrongBox, сервер хранит лишь отпечаток;
приведён план перехода из 5 этапов (приём «необязательно» → выдача → проверка → строгий режим → ротация/отзыв)
и список запретов. **Изменений в коде нет.** ADR-030 §5 п.4 дополнен ссылкой на ADR-032.

**Аудит мёртвого кода + поэтапная чистка (2026-12-26).**
Документ — `memory-bank/audit-dead-code-2026-12-26.md` (детальные отчёты по слоям — `temp/audit/*-report.md`).
Проведён параллельными агентами (Android / backend / frontend) с обязательной проверкой «невидимого
использования». **Вывод: крупных пластов мёртвого кода нет.** Разбито на **8 этапов (Э0–Э7)**.
**Выполнено и валидировано (2026-12-26):**
- **Э0–Э3 (frontend):** удалены 4 неиспользуемые зависимости (`zod`, `react-hook-form`,
  `@hookform/resolvers`, `@tanstack/react-query-devtools`) −39 пакетов, 2 файла-хука, PNG, 10 мёртвых
  API-хуков, 6 утилит, 5 CSS-правил (+ `forced-colors`-селекторы), `tailwind.config.js`;
  `typecheck:all`/`lint`/`build` — чисто (`✓ built`).
- **Э4 (Android):** удалены 2 drawable, 5 строк ×2 локализации, 5 `Const`, `BuildConfig.CHECK_SIGNATURE`;
  `:app:assembleMasterRelease`+`testMasterReleaseUnitTest` — **BUILD SUCCESSFUL** (9m29s), **398 тестов/0 сбоев**,
  lintVital пройден, APK **3 164 766 Б**.
- **Э5 (backend):** удалены 6 мёртвых файлов (4 DTO + `CommandRequest` + `CommandRequestMapper`), 13 методов
  (HMDM-legacy в `DeviceService` + util-«хвосты»), 5 групп yml-свойств (`qmdm.mqtt.qos`, `qmdm.device.*`,
  `qmdm.remote.*`, `qmdm.security.per-device-key.*`, `qmdm.hmdm.project-name`) в `application.yml`
  и `application-docker.yml`; `.\gradlew.bat test` — **BUILD SUCCESSFUL**, **851 тест/0 сбоев**.
- **Э6 (`spring.cloud.stream.*` + rabbit) ✅ сделано и ВЫКАЧЕНО (2026-12-26).** Удалён неиспользуемый
  RabbitMQ/Spring-Cloud-Stream: `spring-cloud-starter-stream-rabbit` + BOM в `build.gradle`, блоки
  `spring.rabbitmq.*`/`spring.cloud.stream.*` в `application.yml`/`application-docker.yml`, `qmdm.mqtt.qos`;
  добавлены явные `commons-codec`/`org.json` (приходили транзитивно). Доведено до конца:
  из `docker-compose.yml` удалён сервис `rabbitmq` (+ bind-mount/healthcheck), env `RABBITMQ_*`,
  запись из `backend.depends_on`; из `.env` — `RABBITMQ_USER/PASSWORD`; контейнер `qmdm-rabbitmq` удалён.
  `docker compose config` ✅; backend `compileJava`+`test` **851/0** ✅. **ВЫКАЧЕНО** на контур
  (safety-тег `qmdm-backend:pre_e6_20261226_135127`, бэкап `/home/qmdm/e6_be_backup_20261226_135127/`):
  backend `Up (healthy)`, `Started QmdmApplication`, health `UP` **без компонента `rabbit`**, MQTT жив,
  панель `200`, `/api/**` анонимно `401`; контурная лицензия сохранена (не затёрта).
  Найден и записан урок выкатки: после пересоздания `backend` nginx отдаёт `502` (кэш старого IP) —
  лечится `docker compose restart frontend` (в `.clinerules/workflows/deploy.md` §2.5).
  **Дополнительно (зона ADR-031):** контурный compose не прокидывал `QMDM_QR_APN_KEY` → QR-APN уходил
  открытым JSON; добавлено прокидывание `QMDM_AUTH_KEY_ENC_KEY`/`QMDM_QR_APN_KEY` в репозиторный и
  контурный `docker-compose.yml`, проверено `qr_apn_key_set=yes`.
- **Э7 (frontend C-типы, 11) ✅ сделано и ВЫКАЧЕНО (2026-12-26).** Из `frontend/src/types/index.ts`
  удалены 11 неиспользуемых типов (0 ссылок; зеркала Java-DTO): `CompliancePolicy`, `ApplicationInfo`,
  `ConfigurationAction`, `ConfigurationApplicationSettingRequest`, `ConfigurationFileRequest`,
  `ConfigurationActionRequest`, `GroupMoveRequest`, `PanelRole`, `TotpChallengeResponse`,
  `ProfileCollectionsRequest`, `ProfileAssignOrderRequest`; сохранены живые `AuthChallengeStatus`/
  `ProfileCollectionItem`. Валидация `typecheck:all`/`lint`/`build` ✅. ВЫКАЧЕНО (safety-тег
  `qmdm-frontend:pre_e7types_20261226-143015`): панель `200`, `/api/**` `401`, served-chunk md5 == локальной.
  Инцидент (порча `types/index.ts` → `TS1490`) пойман и устранён (подробно — `audit-dead-code-2026-12-26.md` §8).
- **Э7 (Android A7–A13) — не трогались** (по решению владельца). Подтверждено фактами: A10 `commons-io`
  (импорт `org.apache.commons.io.FileUtils` в `ConfigUpdater`/`MainActivity`) и A13 `values-night/bools.xml`
  (`qmdm_light_system_bars` переопределяется) — **живые**; A7 (5 разрешений манифеста) и A11 (4 `-dontwarn`
  JAXB) — кандидаты, но требуют прогона на устройстве/R8-сборки (отдельное решение).
> **Инцидент (пойман/устранён):** редакторский инструмент повредил `DeviceService.java` (мусор в конце) и
> `application.yml` (нарушена UTF-8 → `MalformedInputException` в тестах). Исправлено `git checkout` +
> повторные правки / построчное удаление в UTF-8. Урок — `audit-dead-code-2026-12-26.md` §8.
> **ВЫКАЧЕНО (2026-12-26):** backend (Э5+Э6) на контур — safety-тег `pre_e6_20261226_135127`,
> `Up (healthy)`, панель `200`, `/api/**` `401`; frontend (Э0–Э3) выкатывается вместе.


---

**ADR-031: AIDL `LIBRARY_API_KEY` удалён + не-подписывающие `REQUEST_SIGNATURE` развязаны/удалены (2026-12-26).**
Закрыт остаток ADR-030 §5 (два «секрета в APK» вне подписи `/rest/**`). Решение — `memory-bank/adr-031-library-key-and-nonsigning-secrets.md`,
план — `plan-library-key-and-qr-secret.md`. **Выкачено на контур и проверено на `RF8N90KMN9J`.**
- **Android:** удалён AIDL `queryPrivilegedConfig(String apiKey)` (обе копии) + `LIBRARY_API_KEY`; IMEI/serial
  через AIDL не отдаются; `lib/**` очищен (`setApiKey/getImei/getSerial/queryConfig(apiKey)/ERROR_KEY_NOT_MATCH`);
  QR-APN — отдельный `QR_APN_KEY`; удалён legacy `X-Request-Signature` и MQTT SHA-1-fallback.
- **Backend:** `QMDM_QR_APN_KEY` в `QrProvisioningService`/`application.yml`; мёртвые `@RequestHeader` убраны из `HmdmPublicApiController`.
- **Валидация:** Android compile/unit/lint(0 err)/R8(APK 3 167 585 Б)/lib-AAR — ✅; backend compile/test(853) — ✅;
  docs `npm run build` — ✅; `api-surface.txt` перегенерирован (дифф — удаление мёртвого header у 4 маршрутов).
- **Выкатка:** safety-тег `qmdm-backend:pre_adr031_20261225_235444`, бэкап `/home/qmdm/adr031_be_backup_20261225_235444/`;
  `Up (healthy)`, `Started QmdmApplication`, панель `200`, анонимно `401`; APK на `RF8N90KMN9J`, Device Owner сохранён,
  `Configuration updated`, логи выгружены, `Serial number: RF8N90KMN9J`, 0 FATAL, backend `Signature validated via device key v1 …`.

---


**Панель: подменю «Администрирование» не сворачивается при выборе «Сообщения» (2026-12-26).**
Симптом: в подменю «Администрирование» выбор пункта «Сообщения» сворачивал подменю. Причина —
`MainLayout` был в **каждом** `element` маршрута (`App.tsx`), поэтому на каждой навигации монтировался
заново и `adminOpen` сбрасывался к `adminSectionActive`; «Сообщения» лежат на `/messages` (не `/admin`),
отсюда свёрнутое состояние. Фикс «в корне»: роутинг переведён на **layout-route** (`ProtectedLayout`
= `ProtectedRoute` + `MainLayout`, содержимое — через `<Outlet/>`), `MainLayout` монтируется один раз
(сохраняются состояние подменю, мобильный сайдбар и SSE-подписка); в `adminSectionActive` добавлен
`/messages`. Проверки: `tsc`/`eslint` 0, `vite build` ✅, `<MainLayout/>` — одно вхождение, путей без дублей.
**ВЫКАЧЕНО**: safety-тег `qmdm-frontend:pre_menufix_20261225-203631`, бэкап
`/home/qmdm/menufix_backup_20261225-203631/`; entry-чанки `index-*` на сервере == локальной сборке;
панель `200`. **Визуальная проверка — за владельцем** (сессии у агента нет: токены просрочены → 401,
повтор не делался; нужен вход владельца в окне с CDP — `temp/menu_check.mjs`).

**Панель: убрана надпись «получено с устройства» из модалки редактирования устройства (2026-12-25).**
В `frontend/src/components/DeviceFormModal.tsx` удалён бейдж-компонент `FromInfo` (подпись «получено с
устройства» + иконка `Cpu`), его рендеры под пятью полями (Модель/Производитель/IMEI/Серийный номер/
Телефон), вспомогательный расчёт `sources` и пояснительный блок `mode === 'edit'`. Логика заполнения
полей (`formFromDevice`: device → info → properties) **не менялась** — убрана только визуальная надпись.
Проверки: `tsc --noEmit` ок, `eslint` чисто, `vite build` `✓ built`. **ВЫКАЧЕНО**: safety-тег
`qmdm-frontend:pre_devformbadge_20261225-153459`, бэкап `/home/qmdm/devformbadge_backup_20261225-153459/src`;
md5 `DeviceFormModal.tsx` на сервере == локальному; панель `200`, `/api/devices` анонимно `401`, чанк
`Devices-DQZJS0Ro.js` (md5 `22f89e73…`) == локальной сборке, строка бейджа в разданных assets — **0**.
Backend/контракты/клиент не менялись.

**Панель: из таблицы «Приложения» убрана колонка «URL» (2026-12-25).**
В `frontend/src/pages/Applications.tsx` из таблицы «Каталог приложений» удалены `<th>URL</th>` и
`<td data-label="URL">{app.apkUrl || '-'}</td>`. Колонки остались: ID пакета, Название, Версия, Действия.
В таблице **версий** приложения (в модалке) колонка URL сохранена (ссылки на файлы версий). Поле
`apkUrl` в форме не тронуто. Проверки: `tsc`/`eslint`/`vite build` — ок. **ВЫКАЧЕНО**: safety-тег
`qmdm-frontend:pre_appurl_20261225-154835`, бэкап `/home/qmdm/appurl_backup_20261225-154835/src`;
md5 `Applications.tsx` на сервере == локальному; панель `200`, `/api/devices` анонимно `401`, чанк
`Applications-Cqzszl4B.js` (md5 `d40b05f8…`) == локальной сборке, `data-label:.URL` в чанке каталога — **0**.

**Панель/backend: привязка приложения к конфигурации — «не появляется без F5» (2026-12-25).**
Симптом: привязка приложения к конфигурации («Установить») даёт тост «Привязка сохранена», но в разделе
«Приложения и файлы» приложение появлялось только после F5. Причина: форма конфигурации переинициализируется по
сигнатуре `id|updatedAt`, а `attach-to-configurations` писал дочернюю таблицу и **не трогал** `configurations.updated_at`.
**Фикс «в корне» (backend, `ApplicationService.attachToConfigurations`):** затронутым конфигурациям обновляется
`updatedAt`, и после коммита устройствам рассылается `configUpdated` (ADR-007); добавлены `DeviceRepository`,
`MqttPublisher`. **Фикс панели:** `Applications.tsx → handleAttach` инвалидирует `['configurations']`. Проверки:
backend `compileJava`+`test` — BUILD SUCCESSFUL (Contract Guard пройден, форма API не менялась); frontend
`tsc`/`eslint`/`vite build` — ок. **ВЫКАЧЕНО**: safety-теги `qmdm-backend:pre_appattach_20261225-173854` и
`qmdm-frontend:pre_appattach_20261225-173854`, бэкап `/home/qmdm/appattach_backup_20261225-173854/`; backend
`Started QmdmApplication`, health UP; панель `200`, `/api/devices` анонимно `401`; чанки
`ConfigurationForm-Br7KfpuP.js`/`Applications-C9X92y1Z.js` == локальной сборке.

**Per-device HMAC-ключ для `/rest/**` — закрытие остаточного риска утечки APK (2026-12-26, в реализации).**
Заменяет общий секрет HMAC-подписи контура устройств на уникальный ключ каждого устройства.
Решение — `memory-bank/adr-030-per-device-hmac.md`, план — `memory-bank/plan-per-device-hmac.md`.
Backend: миграция **V63** (`devices.auth_key_enc`/`auth_key_hash`/`auth_key_issued_at`/`auth_key_version`),
`DeviceAuthKeyPolicy`/`DeviceAuthKeyCipher`/`DeviceAuthKeyService`, `HmacSignatureFilter` (подпись только
per-device ключом; номер из пути), выдача ключа при enrollment (`ServerConfigResponse.authKey`),
маршрут ротации `POST /api/devices/{deviceId}/auth-key/rotate`. Клиент: `DeviceAuthKeyStore` (Keystore),
`SignatureInterceptor` (только Keystore-ключ), приём ключа в `GetServerConfigTask`. Проверки: backend
`compileJava`/`test` — SUCCESS (новые тесты 5+2+13 зелёные, snapshot регенерирован: дифф 1 строка),
клиент `compile`/`unit`/`lint`/`assembleMasterRelease` — SUCCESS. **✅ ВЫКАЧЕНО И ПРОВЕРЕНО на обоих
устройствах (2026-12-25):** backend на контуре (Flyway v63, `healthy`, панель `200`, `/api/**` `401`),
оба устройства подписывают per-device ключом (`Signature validated via device key v1 …`, `Rejected: 0`),
Device Owner сохранён, 0 FATAL, MQTT/push работает; served-APK каталога заменён (sha256 `719ae82a…`).
Дефект прогона (HMAC по Base64-строке вместо байтов) исправлен и перевыкачен. Остаток: `LIBRARY_API_KEY`
и не-подписывающие用途 `REQUEST_SIGNATURE`.

**Релиз клиента 5.27.0 (MQTT-TLS APK) выкачен в каталог «Приложения» панели (2026-12-25).**
Served-APK лаунчера на контуре подменён TLS-сборкой (**3 169 325 Б**, sha256 `60c0b4bb…`);
`application_versions` id 23 и `applications` (id `584713d9-…`) обновлены до `version='5.27.0'`,
`version_code=5027000`, `checksum=60c0b4bb…`, `file_size=3169325`. Пост-проверки: скачивание APK
из панели `200`/3169325/sha256 совпал; панель `200`, `/api/**` анонимно `401`, backend `Up (healthy)`;
оба тестовых устройства — **5.27.0 / versionCode 5027000** (`dumpsys package`), подключены по
`ssl://…:31002`. Бэкап `/home/qmdm/apk_update_backup_<ts>/`. Исходники репозитория не менялись
(APK соответствовал `version.properties` 5.27.0).

**Документация: миграция Mintlify → Astro Starlight (2026-12-24).**
`docs/` сконвертирована в автономный статический сайт Astro Starlight + `starlight-openapi`.
`_backup` создавалась и удалена; зависимость от Node/npm (astro 7.3.6, starlight 0.43.4,
starlight-openapi 0.27.3). Sidebar перенесён из `docs.json` в `astro.config.mjs`. 34 страницы
сконвертированы (import компонентов Starlight, `:::note/:::caution`, `<TabItem>`, Steps→список,
`<Aside>` внутри JSX, экранирование `<placeholder>`, frontmatter title+description). `npm run build`
→ **243 страницы, Complete, 0 ошибок** (dist 30.9 MB). Код приложения не менялся.

**Документация: главная страница («Введение») заполнена (2026-12-26).**
`docs/src/content/docs/index.mdx` заменён с «черновика» на полноценную страницу: что такое Qurity
MDM, для кого (3 роли, `<CardGrid>`), карта разделов (5 ссылок), состав системы (4 карточки +
mermaid), основные возможности (таблица 13 строк). Факты сверены с `projectbrief.md`/
`productContext.md`/`architecture/overview.mdx`; все 5 целевых страниц существуют и есть в sidebar.
Также устранён **прежний дефект зависимостей docs**: `astro-mermaid` не был установлен +
конфликт peer (`mermaid@^13` vs `astro-mermaid@2.2.2`) → установлен
`astro-mermaid@^2.2.2` (`--legacy-peer-deps`, добавлен в `docs/package.json`).
`npm run build` → **243 страницы, Complete, exit 0**; в `dist/index.html` 12 карточек, mermaid-блок,
`<Aside>`, таблица и все ссылки присутствуют. Код приложения не менялся.

---

**MQTT TLS — Шаг 7 выполнен: plaintext снят, второй телефон обновлён (2026-12-25).**
Оба тестовых устройства на TLS-APK: `RF8NA0A7SPB` обновлён (`adb install -r`, md5 `e05c9a72…` → `D9B3184E…`),
подтверждён вход по `ssl://qmdm.qrity.kz:31002` (лог `Reconnect Client: RF8NA0A7SPB/ssl://qmdm.qrity.kz:31002`),
Device Owner сохранён. Внешняя публикация plaintext-порта `31000:1883` убрана из `docker-compose.yml`
(на контуре — точечным `sed`, сервис `mosquitto` пересоздан). Проверки: `docker port` → только `31002→8883`
(+`9001`); `31000` → `Connection refused`; `31002` (TLS) отвечает полной цепочкой Sectigo; в логе брокера
внешних подключений на `1883` нет, оба устройства — на `8883`; backend `healthy`, публикует (`qmdm-server-out`);
push по TLS дошёл на **обоих** (`Got Push Message, type configUpdated` → `Configuration updated`).
Внутренний листенер `1883` **оставлен** (backend + healthcheck, доверенный bridge — ADR-029 §2 п.3).
Бэкап `/home/qmdm/step7_backup_<ts>/` + safety-тег `eclipse-mosquitto:pre_step7_<ts>`. Обновлены
`docker-compose.yml`, `.env.example`, `docs/deployment/{environment,docker}.mdx` (Astro/Starlight build →
243 pages OK), `.clinerules/03 §3.2`, `techContext.md`, `progress.md` №34, `activeContext.md`.


реальному коду», «актуальная схема `docs.json` + компоненты MDX», «`mint validate` после каждой
правки» + чек-лист. Зарегистрирован в `00-project-rules.md` §4.

**Документация `docs/`: валидация Mintlify пройдена (2026-12-24).**
`mint validate` → success; `mint broken-links` → success. Навигация: все 29 не-API страниц и 8
OpenAPI-операций в `docs.json` валидны, потерянных `.mdx` нет. Исправлено 10 ошибок: HTML-комментарии
`<!-- -->` → `{/* */}` в 9 файлах (MDX v3), `<устройство>` в backticks, созданы отсутствовавшие
ассеты `docs/favicon.svg` + `docs/logo/{light,dark}.svg`. Код приложения не менялся.

**Документация: раздел «Руководство» заполнен (2026-12-24).**
12 страниц `docs/guides/*` с пошаговыми сценариями по реальным UI-компонентам и логике клиента:
устройства, команды, удалённое управление/поддержка, сообщения, enrollment (QR), конфигурации,
приложения, группы, геозоны/оповещения, логи/телеметрия, пользователи/роли. Использованы
`<Tabs>`/`<Steps>`/`<Note>`/`<Warning>`, mermaid-схемы. Проверки: frontmatter, баланс тегов и
fences, ссылки. Код не менялся.

**Документация: раздел «Архитектура и безопасность» заполнен (2026-12-24).**
Четыре страницы по модулям авторизации/шифрования/синхронизации: `architecture/api-contours`
(два контура + схемы потоков), `internals/security-crypto` (HMAC/JWT/refresh/TOTP/Keystore/
целостность — форматы токенов и ключей, mermaid-диаграммы), `internals/security-policies`
(CA/VPN/пароль/compliance), `internals/configuration-sync` (гибридная синхронизация, миграция).
Проверки: frontmatter, баланс fences (mermaid), ссылки, `docs.json`. Код не менялся.

**Документация: раздел «Развёртывание» заполнен (2026-12-24).**
Четыре страницы `docs/deployment/*` наполнены текстом по фактам `docker-compose.yml`, `Dockerfile`,
`application.yml`/`application-docker.yml`, `.env.example`, `deploy.md`: `quickstart` (системные
требования + `<Steps>` запуска), `environment` (полный справочник `.env` — 11 групп во вкладках,
таблицы тип/дефолт/описание), `docker` (сервисы, профили, тома, пересборка), `production`
(параметры контура, выкатка в `<Steps>`, пост-проверки, откат, чистка). Проверки: frontmatter,
баланс тегов (`Steps`/`Tabs`/code-fences), навигация `docs.json`. Код не менялся.

**Документация: OpenAPI 3.1 спецификация (2026-12-24).**
Сгенерирован `docs/openapi.yaml` (OpenAPI 3.1.0): **139 путей / 183 операции / 132 схемы**,
схемы безопасности bearerAuth (JWT) и hmacAuth (HMAC), общие ответы/параметры, 26 тегов.
**Полное покрытие контура:** все 180 маршрутов `api-surface.txt` присутствуют (0 пропусков) +
SSE (`/api/events/*`) и WebSocket (`/rest/remote/stream`). Подключено в `docs/docs.json`
(группа «OpenAPI (интерактивный)», `"openapi": "/openapi.yaml"`). Проверки: YAML валиден,
все `$ref` резолвятся, `docs.json` — валидный JSON. Код backend/frontend/Android не менялся —
выкатка на прод не требуется.

**Документация: каркас `docs/` на Mintlify (2026-12-24).**
Спроектирована архитектура документации в `docs/` на базе Mintlify **без написания текстов страниц**.
Создан `docs/docs.json` (`theme: mint`, бренд-цвета, **5 tabs**: «Начало и архитектура», «Развёртывание»,
«Руководство», «Внутренние модули», «API-справочник»; внутри — логические groups). Создано **29 заготовок
`.mdx`** с заполненным frontmatter (`title`/`description`/`keywords`/`icon`) и кратким планом разделов
(комментарии; полный текст — отдельной задачей). Проверки: `docs.json` — валидный JSON (tabs=5); все 29
страниц навигации существуют; у каждого `.mdx` есть frontmatter. **Код backend/frontend/Android и
контракты не менялись — выкатка на прод не требуется.** Тексты страниц — в бэклоге.

**Клиент: 3 пробела после эмодзи в тосте (2026-12-24).**
В строке `access_to_app_denied` (RU/EN) после эмодзи ⚠️ теперь **три неразрывных пробела** (`\u00A0\u00A0\u00A0`):
`⚠️\u00A0\u00A0\u00A0Доступ запрещён` / `⚠️\u00A0\u00A0\u00A0Access is denied`. `compile`+`unit`+`lint`(0)+`assemble`(R8)
= BUILD SUCCESSFUL, APK 3 162 011 Б (md5 `e05c9a72…`), установлен на два телефона (`RF8N90KMN9J`, `RF8NA0A7SPB`,
5.26.0, DO сохранён, 0 FATAL). **ВЫКАЧЕНО**: APK каталога «Приложения» (`4238fc13…apk`, served 200/3 162 011,
md5 = локальной сборке), `application_versions` id 23 обновлён.

**Клиент: пробел перед «Доступ запрещён» (2026-12-24).**
В строке `access_to_app_denied` (RU/EN) пробел между эмодзи ⚠️ и текстом заменён на неразрывный `\u00A0`
(обычный на устройстве не читался): `⚠️\u00A0Доступ запрещён` / `⚠️\u00A0Access is denied`.
`compile`+`unit`+`lint`(0)+`assemble`(R8) = BUILD SUCCESSFUL, APK 3 161 999 Б (md5 `7a0e60af…`), установлен на
два телефона (`RF8N90KMN9J`, `RF8NA0A7SPB`, 5.26.0, DO сохранён, 0 FATAL). **ВЫКАЧЕНО**: APK каталога
«Приложения» (`4238fc13…apk`, served 200/3 161 999, md5 = локальной сборке), `application_versions` id 23 обновлён.

**Клиент: текст тоста → «Доступ запрещён» (2026-12-24).**
Строка `access_to_app_denied` (RU/EN) сокращена до `⚠️ Доступ запрещён` / `⚠️ Access is denied` (имя пакета
не подставляется). `compile`+`unit`+`lint`(0)+`assemble`(R8) = BUILD SUCCESSFUL, APK 3 161 991 Б (md5 `893da342…`),
установлен на два телефона (`RF8N90KMN9J`, `RF8NA0A7SPB`, 5.26.0, DO сохранён, 0 FATAL). **ВЫКАЧЕНО**: APK
каталога «Приложения» (`4238fc13…apk`, served 200/3 161 991, md5 = локальной сборке), `application_versions` id 23
обновлён; панель 200, api анон 401.

**Frontend: таблица «Настройка логирования» + компактные карточки «Детальной информации» (2026-12-24).**
(1) В `ConfigurationForm.tsx` у `table-fixed` + `%`-ширины не оставалось места столбцу «Действия» — он
перекрывал «Приложение»; убраны фикс-ширины, `px-4`, `break-all`, подписи `.rt-action-text`. (2) В
`DeviceDetail.tsx` карточки «Модель»/«Система»/др. — из сетки `1→2→4` в одну строку `flex flex-wrap`
(плитки `px-3 py-2.5`, `text-[11px]`). (3) В `DeviceInfoModal.tsx` список приложений — таблицей (убран
`rt-host`). `typecheck:all`/`lint`/`build` = OK. Выкачено: safety-тег `qmdm-frontend:pre_fe_resp_20261224-223843`,
бэкап `fe_resp_backup_20261224-223843`; панель 200, api анон 401, md5 src совпал, маркеры в бандле.
Вне-скоупные правки параллельного агента (DevicesTable/Dashboard/metrics) отреверчены.

**Панель: «Недавно на связи» по ID + в таблице «Устройства» Device ID/Название местами (2026-12-24).**
Дашборд «Недавно на связи» теперь показывает устройства по `deviceId` (название — второй строкой, если
отличается). В таблице «Устройства» колонка «Устройство» переставлена: сверху Device ID, снизу название.
Правки: `pages/Dashboard.tsx`, `components/DevicesTable.tsx`, `utils/dashboardMetrics.ts` (`RecentDevice.deviceId`).
typecheck/lint/build = OK. **Выкачено на прод** (safety-тег `pre_dash_id_20261224-172142`; md5 исходников и
обоих чанков `Dashboard-M1Do3E-f.js`/`Devices-0dsySz8L.js` совпали; панель `200`, `/api` анонимно `401`).

**Клиент: тост без имени пакета → «Доступ к приложению запрещён» (2026-12-24).**
Строка `access_to_app_denied` (RU/EN) — без `%s`: `⚠️ Доступ к приложению запрещён` / `⚠️ Access to the
application is denied`; `BlockedAppToast.show(Context)` — без пакета. `compile`+`unit`+`lint`(0)+`assemble`(R8)
= BUILD SUCCESSFUL, APK 3 162 048 Б (md5 `ba9b7478…`), установлен на два телефона (`RF8N90KMN9J`,
`RF8NA0A7SPB`, 5.26.0, DO сохранён, 0 FATAL). **ВЫКАЧЕНО**: APK каталога «Приложения» (`4238fc13…apk`,
served 200/3 162 048, md5 = локальной сборке), `application_versions` id 23 обновлён. Панель 200, api анон 401.

**Страница входа: удалены неработающие «Запомнить меня» и «Забыли пароль?» (2026-12-24).**
Аудит показал: оба элемента — заглушки (чекбокс неуправляемый и никуда не передаётся; ссылка `href="#"`
без маршрута и без backend-эндпоинта восстановления пароля). Удалён блок в `frontend/src/pages/Login.tsx`.
Проверки: typecheck/lint/build = OK (0 вхождений строк в `dist`). **Выкачено на прод** (safety-тег
`pre_login_cleanup_20261224-165722`; MD5 провенанс и чанк `Login-DtJ40NP4.js` совпали; панель `200`,
`/api` анонимно `401`, в разданном бандле строк — 0). Фактический путь сброса пароля панели —
ADMIN через «Пользователи»; полноценный forgot-password (email/токен) — отдельная фича при необходимости.

**Клиент: тост блокировки через поднятие активити + мгновенный возврат на рабочий стол; выкачено (2026-12-24).**
Тост «Доступ запрещён» не был виден: Android 11+ блокирует **кастомные** тосты от пакета не в foreground
(`Blocking custom toast`), а accessibility-сервис в «блокирующем» сценарии не foreground. Фикс:
`CheckForegroundAppAccessibilityService.restoreLauncher()` поднимает активити лаунчера
(`EXTRA_BLOCKED_PACKAGE`), затем `pressHome()`; `MainActivity.showBlockedApp()` показывает брендовый тост
уже будучи foreground и **сразу** возвращает на рабочий стол (`hideBlockedAppToast`, флаг `blockToastHandled`;
возврат отменяется при админском входе). Путь через `SYSTEM_ALERT_WINDOW` (AppOpsManager.setMode) отклонён —
на Android 12 «по умолчанию» не помогает. Проверки: `compile`+`unit`+`lint`(0 errors)+`assemble`(R8) =
BUILD SUCCESSFUL, APK 3.02 MB (md5 `a5c780766b136da306474787bf6cefb2`), установлен на `RF8N90KMN9J` и
`RF8NA0A7SPB` (Device Owner сохранён). **ВЫКАЧЕНО**: заменён APK в каталоге «Приложения» панели
(`4238fc13…apk`, md5 = локальной сборке, served 200/3 163 556), обновлены `applications`/`application_versions`
(5.25→5.26.0, vc 5026000), бэкап `/home/qmdm/toast_fix_backup_20261224_164314/`. Пост-проверки:
backend UP, панель 200, api анон 401. **Ограничение:** визуально accessibility-блокировку из adb на
`RF8N90KMN9J` не воспроизвести (`mIsAMEnabled=false`) — проверяет владелец «руками».

**Единая версия продукта (SemVer) — внедрено (2026-12-23).** Источник истины — `version.properties`
в корне репозитория (`5.26.0`). Android: `versionName` `5.25` → `5.26.0`, `versionCode` из SemVer
(`14250` → `5026000`), helper APK — тем же номером; backend `version` `1.0.0-SNAPSHOT` → `5.26.0`
(`/actuator/info`); фронтенд инжектит `__APP_VERSION__` (виден в боковой панели). Зеркала
`backend/`/`frontend/` (docker build-context корня не видит) + скрипт `tools/bump-version.ps1` +
`CHANGELOG.md`; guard-тесты `BuildInfoContractTest`, `VersionSourceContractTest` (backend — BUILD
SUCCESSFUL). Проверки: панель `typecheck:all`/`lint`/`build` = 0 (версия в бандле есть), build-скрипты
Android/backend разбираются (`gradlew help` BUILD SUCCESSFUL). Разбор — `memory-bank/adr-028-product-versioning.md`.
**Шум «Password minimum … not applied» убран (2026-12-24).** 8 ложных WARN на каждой синхронизации
(режим пароля «нет» ⇒ quality=UNSPECIFIED, а `setPasswordMinimum*` вызывались). `Utils.applyMinimum`
пропускает заведомо отклоняемые платформой вызовы. Правило §1.4.5 `01-android-client.md` обновлено.

**«Содержимое каталога» (Удалённая поддержка) — снова обычная таблица (2026-12-24).** Убран карточный
режим `rt-host`/`rt`/`data-label` в `components/artifacts/FileListingView.tsx` (запрос владельца: панель
узкая, карточки мешали). Исключение — `.clinerules/06-frontend-modern-web.md` §6b. Выкачено на прод
(чанк `DeviceDetail-BasDOL-a.js` md5 `f1450a84…` = локальной сборке).
**Клиент: блокировка приложения вне списка — тихое сворачивание при `runDefaultLauncher` (2026-12-24).** При включённых
«Запускать с другим лаунчером» (`runDefaultLauncher`) и «Запретить запуск приложений вне списка»
(`blockUnlistedApps`) открытие чужого приложения возвращало к лаунчеру **QMDM** вместо штатного (**One UI**),
а окно «Доступ запрещён» вообще не нужно — **штатная система сама сворачивает приложение** (запрос владельца).
Фикс: `CheckForegroundAppAccessibilityService.restoreLauncher()` перед прежней веткой проверяет
`runsWithAnotherLauncher()` (чистая `AppLaunchPolicy.shouldReturnToDefaultLauncher` — та же, что в `MainActivity`)
и при `true` вызывает `pressHome()` (`GLOBAL_ACTION_HOME`) — приложение сворачивается на рабочий стол **без**
`MainActivity` и без broadcast. Лог `Blocked package minimized to the stock launcher (no dialog): <pkg>, home=…`.
Режим QMDM-лаунчера (`false`) сохраняет прежний путь (сообщение + возврат). Кнопка «Администратор» в окне:
`layout_application_not_allowed.xml` — равные доли ширины с зазором `dialog_button_gap`,
`@dimen/block_window_button_width` (150dp) удалён. Проверено (код): тесты **397/0** (`AppLaunchPolicyTest` 12 → 13),
R8-сборка и lint — BUILD SUCCESSFUL, APK установлен на `RF8N90KMN9J`. **Прогон тихого возврата — на владельце:**
в adb accessibility-блокировка на этом Samsung-стенде не воспроизводится (при программном включении сервиса
`mIsAMEnabled=false` ⇒ событие не доставляется), а окно у владельца появляется — значит штатное включение
accessibility через UI работает. Правило `.clinerules/01-android-client.md` §2.19 обновлено.



**Имя организации выводится на экран блокировки — исправлено (2026-12-23).** Владелец: надпись на
локскрине не менялась при вводе «Название организации». `setOrganizationName` имя задаёт, но текст
локскрина — нет. Фикс (клиент): `Utils.setOwnerLockScreenInfo` + `applyOrganizationLockScreenInfo`
выводят имя на экран блокировки через `setDeviceOwnerLockScreenInfo` (вызов из `applyOrganizationName`);
`MainActivity.hideLockScreen` восстанавливает имя, а не стирает. Проверено на `RF8N90KMN9J` (локскрин
показывает «Qurity»), 0 FATAL. Разбор — `memory-bank/plan-organization-name.md` §12.

**Передача данных в роуминге больше не сбрасывается в офлайне — исправлено и установлено (2026-12-23).**
Владелец: «на `RF8N90KMN9J` при включении роуминга всегда отключается обратно». Причина: клиент применял
флаг `allowDataRoaming` из **кэшированной** конфигурации не только после синхронизации, но и на событиях
жизненного цикла (`Utils.applyEarlyNonInteractivePolicies` вызывается из `MainActivity.onConfigLoaded`/
`applyEarlyPolicies`, `InitialSetupActivity`). Устройство было **офлайн** (`Active default network: none`,
`Unable to resolve host "qmdm.qrity.kz"`), а в кэше лежал устаревший `allowDataRoaming=false` — клиент гасил
роуминг через `setGlobalSetting(DATA_ROAMING,"0")` (лог `QurityMDM: data_roaming set to 0`), рвя
единственный канал данных (SIM работает только в роуминге) → «замкнутый круг»: свежая конфигурация с сервера
(где флаг уже `true`) не доезжала. Исправление (клиент, 2 файла): `Utils.applyDataRoaming` вызывается
**только** из `ConfigUpdater.updatePolicies()` (конец успешной синхронизации, свежий конфиг) и убран из
`Utils.applyEarlyNonInteractivePolicies`. Проверка на `RF8N90KMN9J`: `settings put global data_roaming 1`
держит `1` после событий приложения (было — сброс в `0` за секунды), поднялась сеть (`Active default network:
122`) и прошла синхронизация (`QMDM Launcher ... started`, `Configuration updated`), 0 FATAL. APK (`5.26.0`,
3 160 970 Б) установлен на `RF8N90KMN9J` и `RF8NA0A7SPB`. Правило `.clinerules/01-android-client.md` §38
обновлено. Конфигурации панели проверены: `allow_data_roaming=true` (для `test`/`test_geozone`),
`restrictions` пусты (нет `no_data_roaming`) — со стороны панели ограничивать нечего.

**ВЫКАЧЕНО на прод и установлено на устройство (2026-12-23).** Бэкап
`proddeploy_backup_ver526_20261223_211710`, safety-теги `qmdm-{backend,frontend}:pre_ver526_20261223_211710`.
Пересобраны backend+frontend, `up -d --no-deps`: backend `healthy` (все компоненты UP), панель `200`
(чанк `index-DWmjJUEh.js` с `5.26.0` = локальной сборке), `/api/devices` → `401`. APK `5.26.0`/`5026000`
установлен на `RF8N90KMN9J` (`adb install -r`, `Success`), Device Owner сохранён, лог
`QMDM Launcher 5.26.0-master started`, `Configuration updated`, 0 FATAL. Деплой изолированный —
копировались только файлы версионирования (дифф сервер↔локаль подтвердил синхронность остального).

**Название организации (`setOrganizationName`) — поле конфигурации, выкачено на прод (2026-12-23).**
Разобранный ранее вопрос владельца «как менять „Это устройство принадлежит организации“» закрыт
управляемым полем: во вкладке «Общее» → карточка «Профиль» добавлено **«Название организации»**,
уходящее на устройство в `ServerConfig.organizationName` и применяемое клиентом через DO-API
`DevicePolicyManager.setOrganizationName` (обратимо: пусто ⇒ `null`; идемпотентно, с чтением обратно;
значение в лог не пишется). Миграция **V62** (`configurations.organization_name VARCHAR(255)`),
тест-страж `ConfigurationOrganizationNameSchemaTest`. Проверки: backend `BUILD SUCCESSFUL` (весь набор),
панель `typecheck:all`/`lint`/`build` = 0, клиент `compile`+`unit`+`lint`+`assemble` = `BUILD SUCCESSFUL`.
Выкатка STAMP `20261223-164248`: Flyway применил V62 на контуре, backend `healthy`, панель `200`,
`/api/devices` `401`, чанк `ConfigurationForm-81BWMFZz.js` совпал с локальной сборкой; APK установлен на
`RF8NA0A7SPB` (0 FATAL). **Прогон нашёл дефект** (`getOrganizationName` на Android 10 запрещён вне
managed profile — код падал на чтении до записи); исправлено (чтение best-effort, идемпотентность —
локальным учётом) и проверено: `dumpsys device_policy` → `organizationName=Qurity`. Разбор и матрица —
`memory-bank/plan-organization-name.md` (§11 — дефект); правило — `.clinerules/01-android-client.md` §2.39,
контракт — `.clinerules/03-api-contracts.md` §3.1/§4.3.

**Правило владельца (2026-12-10): после любых изменений — выкатывать на прод.** Изменение в исходниках
без выкатки задачу не закрывает; порядок и оговорка — `.clinerules/00-project-rules.md` §3, п. 8.
**Инструкция по развёртыванию Android-клиента по QR-коду (Android 10) — `docs/qr-provisioning-android10.md` (2026-12-23).**
Полный путь: APK в каталог + `signatureChecksum` → микропомощник `kz.qurity.mdm.wifioff` (обязателен для
выключения **радио** Wi-Fi на Android 10) → конфигурация (в т.ч. ловушка: при трёх включённых тумблерах APN
сервер отдаёт `wifi=false` независимо от поля «Wi-Fi» — `MapperSupport.effectiveWifi`) → адресный QR из карточки
устройства или групповой «Генератор QR-кода» (`/admin/qr`) → подготовка «чистого» телефона → 6 тапов и цепочка
мастера настройки → проверка (панель/adb/логи: `DeviceOwner`, `Configuration updated`, `QmdmWifiOff: state=disable
ok=true`) → таблица ключей payload → типовые отказы → безопасность QR → `qmdm.hmdm.provisioning.*` → чек-лист.
Ссылка из `.clinerules/03-api-contracts.md` §4.15. Скилл `tech-spec-writer` не требовался (инструкция по
существующему потоку, а не спецификация изменения).

**Wi-Fi-хелпер (Android 10) реализован и проверен на устройстве; фон логина заменён и выкачен (2026-12-23).**
Спецификация была готова заранее (`plan-wifi-off-helper-apk.md`, ADR-027) — выполнена реализация: модуль
`:wifi-off-helper` (`targetSdk 28`, подпись тем же ключом `fc1f082e…`, только Wi-Fi-разрешения, без `INTERNET`)
+ путь «через помощник» в `WifiControlHelper`/`WifiOffHelperClient` + чистая политика `WifiShutdownPolicy.decideHelper`
с 5 новыми JVM-тестами. Прогон на `RF8NA0A7SPB` нашёл **три дефекта, невидимых статикой** (Permission Denial —
вызывающий обязан сам запросить разрешение; `Background start not allowed` — сервис заменён на broadcast-receiver;
`BadParcelableException` при передаче своего класса в чужой процесс — ответ убран, успех по чтению состояния).
Итог: `WifiService: setWifiEnabled package=kz.qurity.mdm.wifioff … enable=false` + `QmdmWifiOff: state=disable ok=true`
→ `settings get global wifi_on` = 0; F3/F4 подтверждены; **F2 (включение) не прогонялось** (переключает администратор).
Фон страницы входа: `temp/fon1_1.jpg` оптимизирован (657 КБ → 113 КБ JPEG + 60 КБ WebP, `image-set` с fallback),
плёнка переделана на два слоя (`bg-black/20` + градиент `opacity-40`); выкачено, проверено агентом через Chrome+CDP.
Разбор — `activeContext.md` (верхний блок), `.clinerules/04-security-mdm.md` §7.5 (проверка UI агентом).

**Агент может сам проверять UI панели (Chrome + CDP) — возможность и протокол зафиксированы (2026-12-23).**
Владелец подтвердил живой просмотр «Профиля и безопасности» (задача закрыта) и сообщил, что у агента
есть сессия панели в `temp/` — значит проверку UI он делает сам. Протокол —
`memory-bank/panel-ui-verification.md` (два пути сессии: профиль с живой сессией — предпочтительно,
чтобы SPA сама ротировала refresh-токен; пара `temp/token.txt`/`temp/refresh.txt` — резерв, обязательно
с записью обратно после `refresh`), правило безопасности — `04-security-mdm.md` §7.5, указатель —
`techContext.md` §3.1c. Harness проверен прогоном (Chrome 159 + CDP, скриншоты). **Сейчас блокер —
сессия:** сохранённые профили и `temp/refresh.txt` без действующей сессии (`/api/auth/refresh` → 401),
нужен один вход владельца в окне с `--remote-debugging-port`.

**Панель: «Профиль и безопасность» приведена к единому стилю страниц (2026-12-23, выкачено).**
`frontend/src/pages/Profile.tsx` — только оформление (`max-w-6xl` + `<div className="mb-8">`, заголовки
`text-gray-900`, единые токены кнопок/полей §6c, `<label for>` в диалоге, `dark:*-gray-*` = 0);
логика и контракт не менялись. По гайду `sms-otp-form` поле кода: `type="text"` + `inputmode="numeric"`
+ `autocomplete="one-time-code"`, подсказка над полем (`aria-describedby`). Проверки `typecheck:all`/`lint`/
`build` = 0; выкатка STAMP `20261223_113659` (бэкап `/home/qmdm/profiledeploy_backup_20261223_113659`,
откат `qmdm-frontend:pre_profile_20261223_113659`); панель `200`, `/api/devices` → `401`, чанки
`Profile-DHrpQ7ZP.js`/`index-X_Av3uCs.js` совпали с локальной сборкой. Добавлен `tools/telegram-notify.ps1`
(уведомления в Telegram без вывода секретов и без второго поллера).

**Панель: «Журнал устройств» → «Фильтры» → «Устройство» — выбор с поиском по ID и имени
(2026-12-23, выкачено).** Только frontend (backend/контракт не менялись; использован существующий
`GET /api/devices?search=`). Поле переведено с `<select>` на существующий `components/ui/SearchSelect`
(нативный `<input list>` + `<datalist>`; гайд `forms` рекомендует его для списков «10+ / Dynamic»),
подпись варианта — `Имя (ID)` → браузерный фильтр работает и по имени, и по ID, значение — точный
`deviceId` (`deviceNumber` на сервере сравнивается на равенство). В `SearchSelect` добавлены
необязательные `labelClassName`/`inputClassName` (стиль фильтров). Проверки: `typecheck:all`/`lint`/
`build` = 0; выкатка STAMP `20261223_095650` (бэкап `/home/qmdm/devlogs_backup_20261223_095650`,
откат `qmdm-frontend:pre_devlogs_20261223_095650`); панель `200`, `/api/devices` → `401`, чанки
совпали с локальной сборкой байт-в-байт. **Живая проверка в браузере панели выполнена владельцем —
работает** (поиск по ID/имени, выбор, применение фильтра).

**Передача данных в роуминге не включалась с конфигурации — исправлено (2026-12-22).** Прогон на
`RF8NA0A7SPB` (Android 10, DO) показал: флаг `allowDataRoaming` доходит и клиент его **применяет**
(`Settings.Global.data_roaming` = `1`, Samsung-тумблер `checked=true`). Причина — «ранние»
неинтерактивные политики применялись **только из UI** (`MainActivity.onConfigLoaded`), а фоновая
синхронизация идёт с `uiNotifier=null` (`ConfigUpdater.forceConfigUpdate`), поэтому роуминг не
включался до открытия приложения. Фикс: `Utils.applyEarlyNonInteractivePolicies` вызывается из
`ConfigUpdater.updatePolicies()`; в `applyDataRoaming` добавлен лог-факт `data_roaming set to N` и
пропуск записи при совпадении (без «спама»). Проверки: test+lint+assembleMasterRelease — BUILD
SUCCESSFUL; APK 3.09 MB (MD5 `cff9ad4052f9b1eab53e68449a8b6add`) установлен; прогон `0→1`, 0 FATAL.
Правило — `.clinerules/01-android-client.md` §2 п.38.
**Прод-обслуживание (2026-12-22): чистка Docker + разбор «логи VERBOSE при INFO».** Диск на проде был 96 %
(909 М) → чистка build-cache и старых safety-образов (`qmdm-*:pre_*` теги и `pre_*-backend/frontend:latest`,
кроме 2 свежих на репозиторий/вид) → **71 % (6.1 ГБ)**, контейнеры healthy. Тома не трогались; скрипты
`temp/prune_prod_docker.sh`, `temp/prune_pre_repos.sh` (dry-run по умолчанию). Логи VERBOSE при «INFO»:
причина в **данных** — правило логирования конфигурации `test_geozone` («All APP») стоит на **VERBOSE(5)**,
а клиент пропускает всё, что не важнее порога (`rule.level >= item.level`); у `test` правило = INFO(3).
Фикс — уровнем правила в панели. Аномалия `test3` (config `test`) — вероятно устаревший кэш правил на клиенте.
**Клиент: «Сброс до заводских настроек» — текст выходил за окно (исправлено 2026-12-22).** Причина: разметка
`dialog_confirm_reset.xml` (корень `wrap_content`, фиксированные 280dp у заголовка/сообщения, ряд кнопок
`wrap_content`) + окно диалога без заданной ширины. Фикс: адаптивная разметка (`match_parent`, кнопки
равными долями) + общий `DialogStyleHelper.applyDialogWidth()` после `show()`. Сборка (test+lint+assemble)
— BUILD SUCCESSFUL; APK MD5 `9754792b5e13ad636a21cc7ff4689c22`, установлен на `RF8N90KMN9J` — скриншот
диалога подтвердил, что заголовок/сообщение/кнопки внутри панели (проверено через `su -c am start AdminActivity`).
**Кнопки диалога выровнены (2026-12-22):** обе — равные доли ширины, одинаковая высота 56dp, текст по центру
(подпись «Стереть устройство» — 2 строки, видна целиком; `autoSize`+`maxLines=1` обрезал текст → отвергнут).
Прогон `RF8N90KMN9J`: границы кнопок совпадают по вертикали (1357/1504).
**QR-развёртывание: Wi-Fi не выключался — найдена настоящая причина (platform-запрет), исправлено
2026-12-22.** Первый разбор показал ошибку условия (`ApnBootstrapManager.apply()` гасил Wi-Fi только при
`roamingRequested && apnApplied`, т.е. требовал флаг роуминга в QR) — условие приведено к спецификации
(`apnApplied`). Но прогон на подключённом владельцем тестовом телефоне (**`RF8NA0A7SPB`, Samsung
SM-A315F, Android 10**) вскрыл более глубокую причину: **платформа запрещает приложению переключать
Wi-Fi** — `I/WifiService: setWifiEnabled not allowed for uid=…`; при `targetSdk ≥ 29` вызов «всегда
падает и возвращает false», а исключение для Device Owner есть только в новых версиях Android. APN при
этом применялся, а «Wi-Fi disabled» писалось **ложно** (без проверки результата) — дефект был замаскирован.
Исправление: (1) факт гашения проверяется **чтением** `isWifiEnabled` с ожиданием; (2) **резерв для
Android 10** — DO-«lockdown» Wi-Fi-конфигураций + `disableNetwork` по настроенным сетям: устройство
переходит на **мобильный канал** (проверено на устройстве: `disableNetwork(0)=true`, `activeNet=cellular`),
радио остаётся включённым (ограничение платформы, видно в логе); (3) восстановлены места вызова bootstrap
(`AdminReceiver.onProfileProvisioningComplete`, `MainActivity.startServices`). **Техдолг закрыт (2026-12-22,
вариант 1):** резерв вынесен в общий `helper/WifiControlHelper` и применён **и** к `config.wifi`
(`StatusControlService`) — не только к QR; набор отключённых сетей хранится и **восстанавливается**
(обратимость). Полное выключение радио на Android 10 вынесено в спецификацию микропомощника
(`plan-wifi-off-helper-apk.md`, `adr-027-wifi-off-helper-apk.md`). Попутно закрыт lint-гейт:
`Utils.applyEarlyNonInteractivePolicies` получил `@SuppressLint("MissingPermission")`. Проверки: compile /
unit-тесты / lint / assembleMasterRelease — BUILD SUCCESSFUL; APK `3.01 MB`
(MD5 `C73397CB09F43AED64CF64927C9A4B0E`) установлен на `RF8NA0A7SPB`, Device Owner сохранён, 0 FATAL.
Осталось: end-to-end прогон самого провижининга (factory reset + QR). Разбор — `plan-qr-apn.md` §10,
правило — `.clinerules/01-android-client.md` §2 п.37.
**Оценка рекомендаций безопасности по QR и секретам (2026-12-22) — что делать, а что нет.**
Разобраны два предложения внешнего ревью; вывод фиксируется здесь, чтобы решение не потерялось.

1. **QR: привязка к устройству — стоит (почти бесплатно), TTL — это новая фича, а не «настройка».**
   Привязка уже поддержана: `kz.qurity.mdm.DEVICE_ID` (device-QR, D13) + `DEVICE_ID_USE`; у группового
   кода ключа нет — он **многоразовый по замыслу** (`GroupController`). При этом сервер **и так**
   отклоняет enrollment незаведённого устройства (`HmdmPublicApiController` → `403`): утёкший
   многоразовый код нельзя применить на чужом телефоне, пока администратор не создал устройство в панели.
   TTL/одноразовость «включить» негде: QR — payload для Android-провижининга, сервер его не «гасит».
   Нужна новая сущность (подписанный enrollment-токен + `exp` + привязка + одноразовость, поле в
   `DeviceEnrollOptions`, проверка в R1, генерация в панели, миграция) → **только по спецификации**.
   Приоритет выше у другого: **не класть секреты в многоразовый QR** — Wi-Fi-пароль идёт открытым
   текстом (`PROVISIONING_WIFI_PASSWORD` — так требует Android), APN — шифром `enc:v1`, но ключ
   шифрования = контурный секрет **из APK** (см. п. 2), то есть от владельца APK это не защита.
2. **NDK/нативный код — ОТКЛОНЕНО (обоснование).** Контурный секрет не «генерируется» в клиенте, он
   выдаётся контуром и должен быть использован в APK → достаётся hook'ом/дампом памяти; правила
   `04-security-mdm.md` §3b прямо фиксируют: «обфускация — defence in depth, **не защита секретов**».
   Нативного кода в проекте нет вообще (0 `.c/.cpp/.h/CMakeLists`, нет `externalNativeBuild`/
   `ndkVersion`), а R8 уже включён (`minifyEnabled` + `shrinkResources` + оптимизации, проверено на
   устройстве) — вводить второй тулчейн ради «90 % отсева» несоразмерно. **Правильный путь вместо этого:**
   убрать секрет из APK — per-device ключ (выдаётся при развёртывании, хранится в
   Keystore/EncryptedSharedPreferences, HMAC им; сервер хранит ключ устройства) либо mTLS с клиентскими
   сертификатами; то же — для `LIBRARY_API_KEY` (`queryPrivilegedConfig`). Это закрывает техдолг
   `REQUEST_SIGNATURE`/`LIBRARY_API_KEY` (§4.1 `04-security-mdm.md`) и реально снижает последствия
   утечки APK. Ротация секретов — решение владельца (§4.4: не «чинить» молча); сейчас — фиксация факта.



**Страница входа панели — редизайн (2026-12-21, ВЫКАЧЕНО НА ПРОД 2026-12-22).** `frontend/src/pages/Login.tsx`
переписан: split-screen — брендовая колонка на `gradient-primary` + карточка на **токенах темы**
(`bg-surface`/`border-border`/`text-fg*`), читается в светлой/тёмной темах; надпись «Тестовый доступ»
удалена. Поток `password → totp` (и ветка `TOTP_SETUP_REQUIRED → /totp-setup`) и **единое** поле `code`
сохранены. 2FA: 6 ячеек OTP (авто-переход/Backspace/стрелки/вставка) + резервный код (**только цифры**,
маска `XXXX-XXXX` — исправлена ошибка ТЗ). Анимации **нативные** (CSS `@keyframes` + Web Animations API,
`prefers-reduced-motion`) — новых зависимостей нет. Проверки: `typecheck`/`lint`/`build` — 0.
Удалён осиротевший CSS-класс `.login-logo` (растровый логотип в UI больше не используется).
**Открытый вопрос (решение владельца):** подключать ли **Framer Motion** как общую библиотеку анимаций
на все страницы — требует замера веса бандла и правки `.clinerules/06-frontend-modern-web.md` §3.
Frontend-only; backend и APK не затрагивались. **ВЫКАЧЕНО НА ПРОД (2026-12-22, 06:17 по серверному времени):**
safety-тег `qmdm-frontend:pre_login_20261222-061710`, бэкап `/home/qmdm/login_ui_backup_20261222-061710/frontend/src`;
`docker compose up -d --build frontend` → `BUILD_DONE`. Пост-проверки: `qmdm-frontend`/`qmdm-backend` `running`,
backend `healthy`, `panel=200`, чанк `Login-BLanqN1E.js` в образе **побайтово равен** локальной сборке
(md5 `8bf635c6abf7782dcb5613671870d73a`), `qlogin-slide-in` присутствует. Откат: `qmdm-frontend:pre_login_20261222-061710`.

**Итерация 2 (2026-12-21, ВЫКАЧЕНО 2026-12-22 09:06).** Возвращён настоящий логотип Qurity
(`assets/Qurity_without_fon.svg`) в шапку входа (обе колонки): SVG рендерится чёрным (`fill=currentColor`
внутри `<img>` не наследует цвет), новый CSS-класс `.login-logo-mark` перекрашивает его в брендовый
оранжевый. Заголовок «Qurity Mobile Device Management» выведен **в одну строку** (`whitespace-nowrap` +
адаптивный размер `text-2xl xl:text-3xl 2xl:text-4xl`, отступ колонки `p-10 xl:p-12`). Проверки
`typecheck`/`lint`/`build` — 0. **Выкатка:** safety-тег `qmdm-frontend:pre_login_20261222-090600`,
бэкап `login_ui_backup_20261222-090600`; пост-проверки — `panel=200`, `running`/`healthy`,
чанк `Login-D7nzHZFI.js` = локальной сборке (md5 `152628157fea8ad451204c9d09aa5f3b`),
ассет `Qurity_without_fon-LBL4bmuR.svg` в образе.

**Итерация 3 (2026-12-21, ВЫКАЧЕНО 2026-12-22 09:23).** По просьбе владельца **левая колонка входа
возвращена дословно к исходному виду** (взята из `git show HEAD:frontend/src/pages/Login.tsx`): крупный
логотип (класс `login-logo`, контейнер `w-44 h-44`) + гигантская надпись «MDM» (`text-[128px]`,
`text-red-600`), декоративные пульсирующие «пятна» (`animate-pulse-slow`, `bg-surface`), заголовок
`text-4xl`, список преимуществ, копирайт. В `index.css` восстановлен класс `.login-logo` (перекраска SVG
в брендовый оранжевый). Правая колонка (форма) не менялась. Проверки `typecheck`/`lint`/`build` — 0.
**Выкатка:** safety-тег `qmdm-frontend:pre_login_20261222-092308`, бэкап `login_ui_backup_20261222-092308`;
пост-проверки — `panel=200`, `running`/`healthy`, чанк `Login-BdRKldwq.js` = локальной сборке
(md5 `20a75fd2b2926cb8e99b788d9e7f3302`).

**Итерация 4 (2026-12-21, ВЫКАЧЕНО 2026-12-22 09:39).** По решению владельца («мой выбор») левая колонка
оставлена в исходном виде, но поверх брендового градиента добавлен **тонкий «технический» паттерн**
(сетка 40 px), собранный **CSS-градиентами** (`repeating-linear-gradient`) — без картинок и SVG (гайд
Chrome `visual-effects`: паттерны из градиентов гибче и быстрее внешних файлов). Слой `aria-hidden` +
`opacity-[0.07]` + `pointer-events-none` — декоративно, читаемость и контраст не затронуты. Проверки
`typecheck`/`lint`/`build` — 0. **Выкатка:** safety-тег `qmdm-frontend:pre_login_20261222-093850`,
бэкап `login_ui_backup_20261222-093850`; пост-проверки — `panel=200`, `running`/`healthy`,
чанк `Login-kFu4c13K.js` = локальной сборке (md5 `beffe2d07b2831c171ae4e25c4cbbb30`).

**Итерация 5 (2026-12-21/22, ВЫКАЧЕНО 2026-12-22 10:22) — вариант C: тематическое фото.**
По выбору владельца фон левой колонки заменён с CSS-паттерна на **фотографию** (CC0, без атрибуции):
`frontend/src/assets/login/login-bg.jpg` — «Abstract Particles» (StockSnap, автор Vidsplay, CC0 1.0),
исходник 960×540 перекодирован JPEG q78 (**328 КБ → 41 КБ**), происхождение зафиксировано в
`assets/login/CREDITS.md`. Поверх фото — бренд-плёнка `gradient-primary opacity-80`: контраст текста
не зависит от картинки (гайд Chrome `contrast-color` → стратегия «translucent overlay»). Фон
подключается классом `.login-brand-bg` (`index.css`) и **задан media-запросом `max-width: 1023px`
→ на мобильных файл не загружается** (плюс колонка скрыта через `hidden`).

**Итог поиска изображения (важно для будущих задач):** CC0/PDM-**вектор** получить нельзя —
Openverse не индексирует SVG (0 результатов даже с `extension=svg`), на Wikimedia Commons вектор
почти весь CC BY-SA (атрибуция + share-alike → в закрытый коммерческий продукт не годится).
Доступны только CC0/PDM-**фото**. Каналы: Openverse API (CC0+PDM, `source=flickr|stocksnap|rawpixel`),
Wikimedia Commons API (поиск периодически отдаёт `cirrussearch-too-busy`, категории работают).
StockSnap закрыт Cloudflare → оригинал 3840×2160 программно не скачать, CDN отдаёт только `960w`.

Проверки `typecheck`/`lint`/`build` — 0. **Выкатка:** safety-тег
`qmdm-frontend:pre_login_20261222-102204`, бэкап `login_ui_backup_20261222-102204`; пост-проверки —
`panel=200`, ассет отдаётся (`/assets/login-bg-D2zbAGay.jpg` → 200, 42 027 б), `running`/`healthy`,
чанк `Login-Cfhr7eCH.js` (md5 `879c142b49410f60fb55af150693cbc3`) и ассет
(md5 `ab611fa89a0ed2749587967325edc2bd`) совпадают с локальной сборкой.

**Итерация 6 (2026-12-21/22, ВЫКАЧЕНО 2026-12-22 10:32) — цвет надписи «MDM» на входе (бренд-токен).**
Владелец: в тёмной теме «MDM» рядом с логотипом была **розовой**. Причина — пара
`text-red-600 dark:text-red-300` на элементе **фирменной** колонки, которая темой **не управляется**
(фото + `gradient-primary` одинаковы в обеих темах) ⇒ ветка `dark:` здесь бессмысленна, а `red-600`
в светлой теме на синей панели давал ≈1.4:1 (надпись была почти невидима — дефект был в ОБЕИХ темах).
Решение: добавлен **бренд-токен** `--color-brand: #ffa040` в `@theme` (`index.css`) → утилита
`text-brand`; надпись «MDM» использует её. Значение = `@color/brand_title` клиента, совпадает с
цветом логотипа (фильтр `.login-logo`) и заголовками брендовых диалогов; на синей панели даёт
≥ 3:1 (WCAG AA для крупного текста) — светлый `orange-400` опускался до 2.94:1, `orange-500` — 2.4:1.
Проверки `typecheck`/`lint`/`build` — 0; в CSS сборки присутствуют `--color-brand:#ffa040` и `.text-brand{}`.
**Выкатка:** safety-тег `qmdm-frontend:pre_login_20261222-103244`, бэкап `login_ui_backup_20261222-103244`;
чанк `Login-BmabHcPw.js` (md5 `db355ede1e52a3c0a1ea6ececc4c83a4`) совпадает с локальной сборкой,
`panel=200`, `running`/`healthy`.

**Итерация 7 (2026-12-22, ВЫКАЧЕНО 10:39) — a11y-страховка для режима высокой контрастности.**
Гайд Chrome `color` (Forced Colors Mode): платформа снимает бренд-градиент, но `url()`-фон может
сохраниться со «своими» цветами ⇒ системный текст (`CanvasText`) оказался бы на фото нечитаемым.
В существующий блок `@media (forced-colors: active)` (`index.css`) добавлено
`.login-brand-bg { background-image: none }` — панель входа возвращается к `Canvas`/`CanvasText`,
где контраст гарантирует платформа. Правка **CSS-only** ⇒ JS-чанк `Login-BmabHcPw.js` не менялся,
сверялся CSS-артефакт: `index-D8ut8Ayz.css` (md5 `e25ddb6a2c68ace25809262fad6f2bef`) = сборке
контура; safety-тег `qmdm-frontend:pre_login_20261222-103955`; `panel=200`, `running`/`healthy`.

**Итерация 8 (2026-12-22, ВЫКАЧЕНО 11:36) — надпись «MDM»: градиент вместо оранжевого.**
Владелец: оранжевый не смотрится (предложил белый или градиент). Выбрано: **градиент
белый → светло-голубой** — `bg-gradient-to-b from-white via-blue-100 to-blue-200` +
`bg-clip-text text-transparent` (приём уже применяется в панели: `MainLayout`, `Dashboard`).
Контраст на самой светлой части панели: верх (белый) ≈ 6.7:1, низ (`blue-200`) ≈ 4.3:1
⇒ WCAG AA для крупного текста выполняется по всему градиенту.

**Токен `--color-brand` УДАЛЁН** — после отказа от оранжевого у него не осталось потребителей
(мёртвый токен не оставляем; если бренд-оранжевый понадобится снова — вводить вместе с реальным
потребителем). 

**Найден и закрыт латентный a11y-дефект (касался 3 мест панели):** связка `bg-clip-text` +
`text-transparent` в режиме высокой контрастности **исчезает** — платформа снимает фон-градиент,
а цвет текста остаётся прозрачным (гайд `color` → Forced Colors Mode). В блок
`@media (forced-colors: active)` добавлено `.bg-clip-text { background-image: none; color: CanvasText;
-webkit-text-fill-color: CanvasText }`; правило вне `@layer` ⇒ перекрывает утилиты без `!important`.

Проверки `typecheck`/`lint`/`build` — 0; в CSS подтверждены `.from-white/.via-blue-100/.to-blue-200`
и `--color-brand` = 0 вхождений. **Выкатка:** safety-тег `qmdm-frontend:pre_login_20261222-113547`;
сверка с контуром — `index-BxxEKCyI.css` (md5 `011b513bcf1670cfa34754db3b5a484b`) и
`Login-BIAqr3jh.js` (md5 `ca1df2e80de184995239d2c46040d6de`); `panel=200`, `running`/`healthy`.


**Конструктор QR-кода для групп устройств в разделе «Администрирование» (2026-12-20).** Backend: маршрут
`GET /api/groups/{id}/qr-payload` (`device:read`, опц. `?configurationId=`), DTO `QrPayloadDto`; логика сборки
provisioning-payload вынесена из `DeviceQrController` в общий `QrProvisioningService` (DRY; ответ device-QR
не менялся). Групповой QR несёт `kz.qurity.mdm.GROUP` (путь узла) и опц. `kz.qurity.mdm.CONFIG`, но **не**
`kz.qurity.mdm.DEVICE_ID` — код многоразовый; устройство импортируется заранее (авто-создания нет). Панель:
страница `/admin/qr` (`pages/admin/GroupQr.tsx`), хук `useGroupQrPayload`, TS-тип `GroupQrPayload`, пункт
«QR-коды групп» в подменю «Администрирование», кнопка узла «QR-код развёртывания» в `Groups.tsx`. Миграций нет.
Проверки: backend `test` — BUILD SUCCESSFUL (в т.ч. `QrProvisioningServiceTest`, `DeviceQrControllerTest`,
`ApiSurfaceSnapshotTest`); снимок API — дифф только добавление; панель `typecheck:all`/`lint`/`build` — 0.
Спецификация — `plan-group-qr.md`. Android-клиент не менялся.
**Выкатка на прод (2026-12-21, ВЫПОЛНЕНА):** safety-теги `pre_groupqr_20261221-000154-{backend,frontend}`,
бэкап `/home/qmdm/groupqr_backup_20261221-000154/`; источник — `tar`(`backend/src`+`frontend/src`),
md5 ключевых файлов совпали с локальными. Пост-проверки: `backend=running healthy`, `frontend=running`,
`panel=200`, `api_anon=401`, `qr_anon=401`; в jar образа — `BOOT-INF/classes/com/qmdm/dto/QrPayloadDto.class`;
чанк `GroupQr-kLRsT3F4.js` (md5 `c82f32e1…`) **побайтово совпал** с локальной сборкой, строка `qr-payload` — в
общем чанке `groups-*.js`. Устройство не затрагивалось (APK не менялся).

**«Генератор QR-кода» — переименование + поля (итерация 2, 2026-12-21).** Страница «QR-код для группы»
переименована в **«Генератор QR-кода»** (пункт в «Администрировании» тоже); добавлены поля
`download location` (URL APK), `admin signature checksum` (+ кнопка «Посчитать из APK» —
предзагрузка файла только для подсчёта, на сервере не сохраняется), `extra bundle`
(строки ключ/значение) и кнопка «Сформировать». Backend: `POST /api/groups/{id}/qr-payload`
(тело `QrPayloadRequest`; GET сохранён), новый `QrController` → `POST /api/qr/apk-signature`
(`ApkInspectionService`/`ApkSignatureService`, файл не сохраняется, ≤500 МиБ, `413`/`400`/`422`).
Зарезервированные ключи bundle (адрес сервера, группа, конфигурация, ID устройства) и записи
с ключом >128 / значением >1024 симв. игнорируются с WARN. Проверки: backend `test` — BUILD SUCCESSFUL
(`QrProvisioningServiceTest` **10**), снимок API — дифф только добавление; панель `typecheck:all`/`lint`/`build` — 0.
**ВЫКАЧЕНО НА ПРОД:** теги `pre_qrgen_20261221-111707-{backend,frontend}`, `pre_qrgenfe_20261221-112057-frontend`,
`pre_qrgenbe_20261221-112259-backend`; пост-проверки `backend=healthy`, `panel=200`, `qrpost_anon=401`,
`apksig_anon=401`; чанк `GroupQr-GavKLU9x.js` (md5 `f330f1ff…`) = локальной сборке; `QrController`/
`QrPayloadRequest`/`ApkSignatureDto` — в jar образа.

**Итерация 7 — роуминг в QR + шифрование APN + выключение Wi-Fi при bootstrap (2026-12-22, ВЫКАЧЕНО).**
Сценарий: APK в интернете, сервер MDM доступен только через APN ⇒ APN **и роуминг** применяются
**до первой синхронизации** из QR (ключи `kz.qurity.mdm.APN` — **зашифрован** AES-256-GCM и
`kz.qurity.mdm.DATA_ROAMING`), затем **гасится Wi-Fi** — но только если APN реально записан
(иначе `Wi-Fi left on: APN was not applied…`, чтобы не оставить устройство без связи вовсе).
Миграция **V61** (`allow_data_roaming`, `turn_off_wifi_with_apn`) + производный `wifi` при
APN+роуминге; панель: тумблеры в конфигурации и галка роуминга в генераторе. Проверки: backend
**22/22**, Android `test`+`assemble` BUILD SUCCESSFUL (APK 3 155 610 Б), панель 0 ошибок.
**ВЫКАЧЕНО** (`pre_qrapn_20261222-120159-{backend,frontend}`, чанк `GroupQr-BUIQZXud.js` md5 =
локальному); APK ставится на `RF8N90KMN9J`. Детали — `plan-data-roaming-apn-crypto.md`.

**«APN в QR» — реализовано и выкачено (2026-12-21).** APN применяется устройством при развёртывании,
**до** первой синхронизации (иначе на закрытой точке доступа конфигурация не может приехать). Ключ
**`kz.qurity.mdm.APN`** (JSON-массив) в `PROVISIONING_ADMIN_EXTRAS_BUNDLE`; в генераторе — блок «APN
для развёртывания» (ручной ввод или «взять из конфигурации» при `apnOverrideEnabled=true`). Клиент:
чистая `QrApnPolicy` (**6** тестов) + `ApnBootstrapManager` + `ApnPolicyManager.applyBootstrap`;
применяется в `GetServerConfigTask` **до** первой синхронизации, после sync владелец — конфигурация.
Пароль APN в QR есть (иной путь для провижининга невозможен), но **не** в DTO и **не** в логах.
Проверки: backend `QrProvisioningServiceTest` **22/22**, Android `test+assemble` BUILD SUCCESSFUL,
панель 0 ошибок. **ВЫКАЧЕНО:** `pre_qrapn_20261221-222653-{backend,frontend}`; `backend=healthy`,
`panel=200`, чанк `GroupQr-BOVxl26G.js` md5 = локальному, в jar — `QrApnRequest`; APK на `RF8N90KMN9J`
(md5 на устройстве = локальному, DO сохранён, 0 FATAL). Спека — `plan-qr-apn.md`.
**Осталось:** сквозной прогон bootstrap на «чистом» устройстве (владелец).

**«APN в QR» — спецификация готова (2026-12-21), реализация следующая.** По выбору владельца фича
делается: APN должен применяться при развёртывании, до первой синхронизации. Документ —
`memory-bank/plan-qr-apn.md` (скилл `tech-spec-writer`, режим В): ключ `kz.qurity.mdm.APN`
(JSON в `PROVISIONING_ADMIN_EXTRAS_BUNDLE`), применение в `AdminReceiver.onProfileProvisioningComplete`
+ повтор на старте, handover «QR = bootstrap → владелец конфигурация» (при `apnOverrideEnabled=false`
bootstrap снимается), guard'ы API 28+/Device Owner, пароль APN не в DTO и не в логах, состав работ по
backend/клиенту/панели, проверки и матрица трассируемости. **Реализация и прогон на `RF8N90KMN9J` — следующий шаг.**

**400 на enrollment — `groups` массивом (итерация 5, 2026-12-21) — ИСПРАВЛЕНО И ПРОВЕРЕНО.** По логам
контура (`reference chain: DeviceEnrollOptions["groups"]`, `Cannot deserialize value of type java.lang.String
from Array value`) выяснилось: клиент шлёт группу **массивом**, а у серверного DTO было три сеттера, и
Jackson выбирал строковый → **400** на `POST /rest/public/sync/configuration/{number}`. Устройство не
получало конфигурацию — поэтому и **APN не применялся** (клиент применяет его после синхронизации).
Фикс серверный (APK не нужен): `DeviceEnrollOptions.GroupPathListDeserializer` принимает массив **и** CSV.
Тесты: новый `DeviceEnrollOptionsJsonTest` **8**, `QrProvisioningServiceTest` **19** — BUILD SUCCESSFUL.
Выкачено: тег `pre_enroll_20261221-173413-backend`, бэкап `~/enroll_be_backup_20261221-173413`.
Боевая проверка: запрос с `{"groups":["My Company"]}` → **403** (JSON разобран, устройство неизвестно)
вместо `400`, ошибок разбора в логах **0**, `backend=healthy`, `panel=200`. Разбор — `plan-group-qr.md` §11.

**«Генератор QR-кода» — дефекты боевого контура (итерация 4, 2026-12-21).** (1) Телефон при
развёртывании группового QR **спрашивал id**: сборка клиента `DEVICE_ID_CHOICE="user"`, а
`MdmChoiceSetupActivity` выбирает ID сам **только** при наличии `kz.qurity.mdm.DEVICE_ID_USE` в QR
(`serial`/`imei`). Теперь групповой QR **всегда** несёт этот ключ (`serial` по умолчанию, `imei` —
выбор в панели); ключ зарезервирован (свободный ввод его не подменяет), QR устройства его не несёт.
(2) **Extra bundle** не отображался в панели, а зарезервированный ключ (напр. `DEVICE_ID`)
отбрасывался **молча** → «не добавляется в QR». Теперь сервер возвращает `extraKeys`/`ignoredExtraKeys`,
панель показывает обе строки и предупреждение с перечислением отброшенных ключей. Проверки: backend
`test` BUILD SUCCESSFUL (`QrProvisioningServiceTest` **19**), снимок API без диффа, панель
`typecheck:all`/`lint`/`build` — 0. **ВЫКАЧЕНО:** тег `pre_qrwifi_20261221-170159-{backend,frontend}`;
`backend=healthy`, `panel=200`, `qrpost_anon=401`; чанк `GroupQr-Bm42jc7u.js` (md5 по HTTP `a0bfa47e…`)
= локальной сборке; md5 исходников и содержимое jar совпали. **APK не менялся** — правка серверная.
Важно для развёртывания: серийный номер/IMEI устройства должен быть **уже импортирован** в панель
(авто-создания при enrollment нет).

**«Генератор QR-кода» — Wi-Fi и поиск в списках (итерация 3, 2026-12-21).** Добавлены поля
**WiFi SSID / WiFi пароль / Тип защиты WiFi** (ручной Wi-Fi имеет приоритет над Wi-Fi конфигурации;
при `NONE` пароль не передаётся, поле блокируется; пароль — учётные данные, в логи/аудит не пишется).
В полях «Группа (компания / проект)» и «Конфигурация (необязательно)» — **поиск при вводе**:
новый `components/ui/SearchSelect.tsx` на **нативном `<input list>` + `<datalist>`** (гайд `forms`
рекомендует его для 10+/динамических одиночных списков; свой combobox не пишем). Проверки: backend `test`
BUILD SUCCESSFUL (`QrProvisioningServiceTest` **14**), снимок API без диффа; панель
`typecheck:all`/`lint`/`build` — 0. **ВЫКАЧЕНО НА ПРОД:** теги `pre_qrwifi_20261221-120153-{backend,frontend}`,
`pre_qrgenfe_20261221-120453-frontend`; `backend=healthy`, `panel=200`, `qrpost/apksig=401`;
чанк `GroupQr-C_oNJ9V2.js` (md5 по HTTP `e3b380ed…`) = локальной сборке; в jar —
`QrProvisioningService$Overrides` и обновлённые DTO.


**Пункт «Профиль и безопасность» перенесён в «Администрирование» (панель, 2026-12-19).** В сайдбаре
(`layouts/MainLayout.tsx`) пункт `/profile` был самостоятельным (иконка `UserCog`, размер основного пункта);
перенесён **внутрь подменю «Администрирование»** (после «Пользователей», перед «Сертификатами») с оформлением
подпункта и иконкой `KeyRound`; родительская группа теперь подсвечивается и авто-раскрывается при открытой
`/profile` (`adminSectionActive = startsWith('/admin') || === '/profile'`). Права не менялись — страница
доступна всем аутентифицированным, подменю целиком ролями не гейтится. Маршрут/API не менялись.
Проверки: `typecheck:all`/`lint`/`build` = 0; **ВЫКАЧЕНО НА ПРОД** (frontend, 2026-12-19): тег
`qmdm-frontend:pre_navfix_20261219-123601`, бэкап `/home/qmdm/navfix_backup/…-123601.tgz`, md5 `MainLayout.tsx`
совпал с локальным; пост-проверки `panel=200`, `api_anon=401`, entry-чанк `index-Ba1KIgJ6.js` побайтово совпал
с локальной сборкой (md5 `06530A27E334D97C77C9DC921F971232`).

**«История команд»: карточки больше не «прилипают» к краю; ретеншен команд подтверждён; окно сообщения — общий стиль (2026-12-19).**
Панель-дефект владельца «"История команд" карточки прилипают к окну»: причина — обёртка списка несла
`-mx-6` (full-bleed), из-за чего строки-«карточки» выходили за паддинг панели и обрезались справа; правая
колонка (2/3 от `max-w-6xl` ≈ 760 px) ВСЕГДА уже 768 px, поэтому список всегда в карточном режиме
`@container rt-table` (таблица/залипающая шапка тут не появляются). Фикс — убраны `-mx-6`/`-mx-2` у обёрток
(`pages/DeviceDetail.tsx`); доказательство — снимки headless-Chrome до/после (`temp/dd_card_1440.png`,
`temp/dd_nb_1440.png`). **Ретеншен истории команд уже реализован** (`job/MessageRetentionJob.purgeCommands`
ежедневно 06:10, удаляет только терминальные команды старше `retention.command.days`=30, `PENDING` не трогает;
панель «Хранение данных» → «Команды устройств»); единственная правка — `RetentionSettingsService.describe()`
дополнен `commandDays`/`messageDays` для аудита. **Клиент:** окно «Сообщение администратора» переведено на
ОБЩИЙ брендовый стиль (снято исключение «всегда тёмное»): `MessageDialogHelper` → `createBranded`,
заголовок/тело — `@color/brand_title`/`@color/brand_text`, щит сохранён; удалены `QmdmMessageDialog`,
`bg_message_dialog`, `message_dialog_*`, `createBrandedMessage`. Правило `.clinerules/01-android-client.md`
§2.34 обновлено. **Проверки:** панель `typecheck:all`/`lint`/`build` — 0; backend `compileJava`+`test` — BUILD
SUCCESSFUL; клиент `assembleMasterRelease`+`testMasterReleaseUnitTest`(**322/0/0**)+`lintMasterRelease` — BUILD
SUCCESSFUL (APK 3 148 843 Б); `adb install -r` → Success; прогон на `RF8N90KMN9J`: окно сообщения в тёмной
теме — общая тёмная панель `brand_surface` #131C2E (пиксель измерен), в **светлой** теме — **белая** панель
#FFFFFF с читаемым тёмным текстом (пиксель измерен, снимок `temp/msg_light3.png`) — стиль следует теме;
0 FATAL; тестовое сообщение удалено, тема/таймаут экрана возвращены.
**ВЫКАЧЕНО НА ПРОД (frontend + backend, 2026-12-19):** safety-тег `qmdm-frontend:pre_his6fix_20261219-120918`
(и `qmdm-backend:pre_his6fix_20261219-120918`), бэкап исходников `/home/qmdm/his6fix_backup/*_20261219-120918.tgz`
(md5 синхронизированных `DeviceDetail.tsx`/`RetentionSettingsService.java` совпали с локальными);
`docker compose build frontend backend` + `up -d --no-deps` → `qmdm-frontend Up`, `qmdm-backend Up (healthy)`;
пост-проверки: **panel=200**, **api_anon=401**, entry-чанк `assets/index-hqlUkNDA.js` и ленивый
`DeviceDetail-BKwCaEzL.js` (96 577 Б) совпали с локальной сборкой, в отданном чанке **нет** `-mx-6`/`-mx-2`,
есть `rt-host` → фикс на контуре. Миграций нет.

**Импорт устройств в панели: CSV (`,`/`;`), XLSX, шаблон (2026-12-19).** Разделитель CSV определяется по строке
заголовка (подходят и `,`, и `;`), первая строка — заголовок, XLSX — первый лист; кнопка «Скачать шаблон» (`;`+BOM).
Новые утилиты `utils/importTable.ts`, `utils/xlsxRows.ts`, `utils/deviceImportTemplate.ts`; модалка переписана
на них (`accept` `.xlsx`, предпросмотр «распознано строк», лимит 5000, игнор неизвестных колонок, ошибки чтения);
в TS `DeviceRequest` добавлены `groupName`/`configurationName`. Зависимость `read-excel-file@9.3.29` (MIT,
`universal-single-thread`), ленивый `import()` → отдельный чанк. API не менялся (D12). Проверки: 31/31 assert,
`typecheck`/`lint`/`build` = 0. **ВЫКАЧЕНО НА ПРОД** (frontend, 2026-12-19): синхронизация исходников на
`qmdm@10.79.1.182`, тег `qmdm-frontend:pre_feimport_20261219-104508`, бэкап `feimport_backup/frontend_<stamp>.tgz`;
`panel=200`, `api_anon=401`, имена/md5 чанков совпали с локальной сборкой (`Devices-CF9K2F1V.js`, ленивый
`index-CmFfoP3c.js`, entry `index-Dw-JSiOl.js`); повторный цикл после a11y-правки (гайд `forms`).
Спека — `plan-device-import-file.md`.

**Палитра Qurity MDM по ТЗ `temp/theme.txt` (2026-12-19) — адаптирована и выкачена на устройство.** Введён слой
семантических токенов `mdm_*` (значения ТЗ дословно) в `values/colors.xml` (светлая) + `values-night/colors.xml`
(тёмная); компонентные токены `admin_*`/`brand_*`/`colorAccent`/`danger_text` переведены на `@color/mdm_*` —
палитра применяется без правок разметок. Адаптация: вместо `attrs.xml`/`?attr/` — штатное `values`/`values-night`
(то же Light/Dark); `mdm_bg_elevated`/`mdm_info_*` намеренно не добавлены (нет UI → lint UnusedResources).
Логотип/щит оставлен `@color/brand_orange` **#FF4500** (решение владельца). Акцент `mdm_accent_primary`
(#D95300/#E85D04) — основная кнопка/заголовок/tint; кнопки 10dp, карточки 16dp; danger — мягкий тон; вторая
кнопка — `mdm_btn_secondary_*`. Проверки: `assemble`+`unit`+`lint` **BUILD SUCCESSFUL**, APK 3 149 769 Б,
`adb install -r` на `RF8N90KMN9J` → Success, прогон (меню админа тёмная/светлая тема, диалог) — палитра ОК,
логотип оранжевый, 0 FATAL. Правок backend/панели нет.



**Окна клиента следуют теме, «Сообщения» — всегда тёмное (2026-12-19, ночь).** Исправлен дефект «в светлой
теме тёмные окна и нечитаемый текст»: панель была фиксированно тёмной, а текст брался из темы активности.
Теперь `brand_surface/brand_title/brand_text/brand_text_muted` тема-зависимые (светлая: #FFFFFF/#C2410C/
#1F2937; тёмная: #0C1424/#FFA040/#E6EAF0), бренд-акценты общие; `qmdm_error_text` снова по теме. Окно
«Сообщение администратора» осталось всегда тёмным (`bg_message_dialog` + тема `QmdmMessageDialog` +
`createBrandedMessage`); попутно пойман и закрыт дефект: `applyRoundedWindow()` перезаписывал фон окна
сообщения на тему-зависимый `bg_dialog` (в светлой теме окно становилось белым). Проверено: BUILD SUCCESSFUL,
`aapt2` показывает два конфига `brand_surface`, установка на `RF8N90KMN9J`, прогон в светлой теме (диалог
светлый/читаемый, сообщение тёмное), 0 FATAL; тестовые данные и `screen_off_timeout` возвращены.


**Правки UI клиента, итерация 3 (2026-12-19, ночь).** Щит-логотип оставлен только в трёх местах (диалог
«Сообщение администратора», шапка админ-меню, экран обновления) — из `@style/DialogTitleText` убран,
`ic_brand_shield_title`/`DialogTitleText.Plain` удалены. Обводка окон = как у кнопки «Закрыть»
(`bg_dialog` → сплошной `@color/brand_orange`, 1.5dp). В «Смене локального пароля» кнопки во всю ширину в два
ряда (убрано пустое поле с рамкой справа, длинная подпись больше не обрезается). Проверено: `assemble`+`unit`+
`lint` BUILD SUCCESSFUL, `aapt2` подтверждает отсутствие `drawableStart`, `adb install -r` → Success, на
устройстве снят диалог без щита с новой обводкой, 0 FATAL. Разобран вопрос про «принадлежит организации»:
текст платформенный, меняется `setOrganizationName` (клиент не вызывает) + `setDeviceOwnerLockScreenInfo`
(уже применяется из `config.lockMessage`).


**Правки UI клиента по замечаниям владельца (2026-12-18, вечер).** Логотип в шапке админ-меню ×2
(`ic_brand_shield_48dp`); «заезд» щита за рамку исправлен: причина измерена — заголовок диалога 350dp шире
области панели ≈326dp, щит стоял в 4dp от рамки; теперь щит берётся через `ic_brand_shield_title`
(`<inset insetLeft=12dp>`); убраны щиты в смене пароля и TOTP (`@style/DialogTitleText.Plain`); «слипшиеся»
кнопки разведены `@dimen/dialog_button_gap` (8dp), 4-кнопочные ряды — на равные ширины; в смене пароля кнопки
разведены в два ряда. Проверено: `assemble`+`unit`+`lint` **BUILD SUCCESSFUL**, APK 3 148 534 Б, `aapt2`
подтверждает ресурсы, `adb install -r` → Success, щит **внутри рамки** на устройстве, 0 FATAL.
**Инцидент:** дамп диалога TOTP вывел Base32-секрет в консоль (нарушение §1.2/§1.7) — `temp/uidump.py`
теперь маскирует секретные поля и Base32/base64url; владельцу рекомендовано перепривязать TOTP.


**Единый брендовый стиль диалогов клиента + выравнивание страницы «Сообщения» (2026-12-18).**
Клиент: все диалоги (22 `new Dialog` + 5 `AlertDialog.Builder`) переведены на общую тему `QmdmBrandDialog`;
панель `@drawable/bg_dialog` (#0C1424 + рамка #33FF4500), заголовок со щитом и #FFA040 из `@style/DialogTitleText`
(один источник — щит у всех диалогов), кнопки оранжевые/контурная/`QmdmDangerButton`; токен `dialog_surface_bg`
и drawables `bg_admin_message_*` удалены; контрасты под тёмную панель (`qmdm_error_text` → #FF8080, ссылки → `brand_title`);
в шапку меню администратора добавлен логотип-щит (`app:logo`). Проверки: `assemble`+`test`+`lint` **BUILD SUCCESSFUL**,
APK 3 146 789 Б, `aapt2 dump resources` подтверждает стиль/drawable в артефакте; `adb install -r` на `RF8N90KMN9J`
(DO сохранён, md5 APK совпал, `Logs are uploaded`, **0 FATAL**). Визуальный снимок диалогов с устройства не снят:
`AdminActivity` не экспортирована, диалоги секретов — `FLAG_SECURE` (проверка за владельцем).
Панель: «Сообщения» → общий каркас (`max-w-6xl`, h1 без иконки, `Collapsible`, поля/кнопки как в Audit, `rounded-xl`).
**ВЫКАЧЕНО НА ПРОД** (`qmdm@10.79.1.182`): тег `pre_msgstyle_20261218-225959-frontend`, `panel=200`, `api_anon=401`,
md5 чанка `Messages-G7UFCNhA.js` = локальной сборке. Правила: `01` §2.34, `06` §6c.


**Иконка APK (launcher) — Qurity, без белого фона + белая обводка (2026-12-18).** Источник —
`Downloads\q_icon.jpg` (1024², тёмный тайл с оранжевым щитом-Q на белом). Pillow-скриптами
(`temp/make_icon.py`, `temp/apply_icon.py`) **удалён белый фон** (flood-fill → прозрачные углы) и
**добавлена белая обводка** (вариант **v2**: margin 3 %, обводка ≈2.3 % снаружи). Заменены 5 PNG
`mipmap-*/ic_launcher.png` (бэкап `temp/icon_backup/`), структура иконок и манифест не менялись.
Проверки: `assemble` **BUILD SUCCESSFUL** (APK **3 145 314 Б**), unit **322/322**, lint ✔,
иконки в APK == исходные (`ALL_ICONS_MATCH`); `adb install -r` на `RF8N90KMN9J` — DO сохранён,
иконка видна на устройстве. Выкатка = `adb install -r` (техдолг №32).


**Синхронизация дерева в git и выкатка на прод (2026-12-18, 20:30–20:50).** В рабочем дереве была
незакоммиченная работа нескольких сессий (последний коммит — 15.12). Сгруппировано в **5 коммитов**:
`9dfe62f` backend (V54–V57: рассылка сообщений, скрытие приложений, привязка ICCID, история настроек
приложений, D20-пароль), `b28b609` панель, `e8d9a68` Android-клиент (+ UI-ревамп), `898aec9` SUPL-релей,
`5105215` docs (memory-bank, `.clinerules`, спеки/ADR).
**Выкатка:** локальные гейты — backend `test` **BUILD SUCCESSFUL**, панель `typecheck:all` + `lint` + `build`
**ALL_OK**; бэкап `/home/qmdm/backups/pre_sync_20261218-203407/` (backend_src, frontend_src, снимок compose) +
safety-теги `pre_sync_20261218-203407-{backend,frontend}`; исходники доставлены `git archive` (серверные
`application.yml`, `frontend/nginx.conf`, `docker-compose.yml` **не перезаписывались** — они отличаются от
репозитория); `docker compose up -d --build --no-deps backend frontend`.
**Пост-проверки (§3.8):** `qmdm-backend` **healthy**, `Started QmdmApplication in 17.267 s` без ошибок и без
`Schema-validation`; **Flyway 57 применена** (V54–V57 `success=t`), таблицы `messages`,
`device_app_settings_history`, колонки `devices.bound_iccid`, `configuration_applications.hidden` на месте;
панель `200`, `/api/devices` + `/api/messages` + `/rest/**` → `401`, `/actuator/health` → `200`;
в прод-бандле — новые маркеры (`/api/messages/recipients`, `hidden` ×8, CSV-экспорт рассылок) и **0**
`dark:*-gray-*`; vendor-чанки совпадают с локальной сборкой **байт-в-байт** (page-чанки отличаются только
из-за build-args прод-сборки — `VITE_*` инлайнятся в бандл).
**Контур устройств:** `GET /rest/public/sync/configuration/{deviceId}` → **200** (смена DTO конфигурации
не сломала выдачу). Клиент: APK 2.93 МБ установлен на `RF8N90KMN9J`, Device Owner сохранён
(`DeviceOwner,Affiliated`), в логе — `Configuration updated` / `Update flow completed`, `0 FATAL`.


**Экран обновления/загрузки клиента — оформление (2026-12-18, Android, спека — `plan-ui-revamp.md` §19).**
Экран — это состояние `loading` в `activity_main.xml` (`MainActivity`). Композиция: центр (логотип → спиннер →
заголовок статуса → пояснение → прогресс) + версия внизу. Значения: фон **#060B14**, спиннер **72dp #FF4500**,
заголовок **20sp #FFA040** + `shadowColor=#99FF6D00`, пояснение **14sp #B0BEC5**, версия **12sp #607D8B**,
щит-логотип **#FF4500**; токены `update_*` (не из темы; `loader_tint`/`loader_size` светлого мастера не тронуты).
Data binding: `detail` (пояснение) и `versionText` (`Qurity MDM <версия>`, при обновлении самого лаунчера
«текущая → новая»); `MainActivity.showUpdateStatus()` + адаптер `textToVisible`. **Дополнение владельца:**
логотип перенесён **вплотную над спиннером** (зазор 24dp), строка версии **поднята выше системной навигации**
(`update_version_margin_bottom` 24dp → **72dp**; замеры: версия `y=2164…2195`, панель навигации начинается
`y≈2274`). Проверки: клиент `assemble/lint/test` ✔ (0 ошибок lint), значения в APK подтверждены
`aapt2 dump resources`, APK установлен на `RF8N90KMN9J`, DO сохранён. Пиксельный кадр видимого экрана
не снят (состояние живёт ≈3 с; `uiautomator` отдаёт и `GONE`-вьюхи) — ограничение зафиксировано в §19.5.
**Инцидент того же дня:** ради удержания экрана бэкенд ставился на `docker pause`, одновременно оборвался VPN
на моей стороне ⇒ API был недоступен ≈10 мин; после восстановления VPN — `unpause`, контур здоров
(`healthy`, панель 200, `/api` 401). **Правило: боевой контур не выводить из строя ради замеров клиента.**



**«Сообщения администратора» (Этап 1) — рассылка на парк/группу/устройство (2026-12-18).** Спека —
`memory-bank/plan-fleet-messages.md`, ADR — `memory-bank/adr-026-message-delivery.md`. Текст доставляется
**durable-очередью команд** (`CommandType.SHOW_MESSAGE` → push-тип `message`): MQTT — после коммита как
ускорение, `SENT` по факту публикации **не** ставится, терминальный статус — подтверждение устройства
(`DELIVERED`/`COMPLETED`, маршрут **R23**); офлайн-устройства получают сообщение опросом (≤15 мин),
просроченные закрывает `CommandExpiryJob`. Цели: DEVICE / GROUP (**поддерево**) / CONFIGURATION / ALL
(только ACTIVE, флаг «включая выведенные»), потолок 20 000. Маршруты панели: `GET /api/messages/recipients`,
`POST /api/messages` (**только ADMIN**, аудит `MESSAGE_SEND` **без текста**). Клиент: SQLite-очередь
`messages` (v9), диалог в `MainActivity`/`LockActivity` + уведомление, дедуп по `messageId`, текст в логи
не пишется. Панель: раздел «Сообщения» (ADMIN). **Миграций нет.** Проверки: backend `test`
**BUILD SUCCESSFUL**, клиент **313** тестов + release-APK 2.93 МБ и lint ✔, панель `typecheck/lint/build` ✔;
**выкачено 2026-12-18** (теги `pre_msg_*`, бэкап `~/msg_backup_*`): `backend healthy`, панель `root=200`,
`/api/messages*` → `401`; APK установлен на `RF8N90KMN9J`. **Сквозной прогон (устройство `test3`):** доставка
опросом → на экране диалог «Тест сообщения» с текстом и кнопкой «ОЗНАКОМЛЕН» (внутри лаунчера, киоск цел) →
`PENDING → DELIVERED (10:47:52) → COMPLETED (10:54:02)`; в логах клиента только `messageId`/`severity`/
`textLength` — текста нет; тестовая строка удалена. **Попутно закрыты дефекты:** `expiresAt` команд не применялся (просроченная
команда доезжала через дни), «группе» уходило только узлу без поддерева.
**Этап 2 (история/статистика/отмена/ротация) — 2026-12-18, миграция V56:** таблица `messages` +
колонка `commands.message_id`; `GET /api/messages` (агрегат **одним** запросом), `.../{id}/deliveries`,
`POST /api/messages/{id}/cancel` (`PENDING → EXPIRED`, уже показанные не отзываются); ротация
`retention.command.days`=30 (терминальные команды — таблица не ротировалась вовсе) и
`retention.message.days`=90 (`MessageRetentionJob`). Панель — блок «История рассылок» со статистикой
и детализацией по устройствам. Проверено на проде: `V56 applied = true`, таблица/колонка на месте,
агрегат по тестовым данным дал ожидаемое (`COMPLETED=1, PENDING=1`), отмена закрыла **только**
PENDING-команду, тестовые строки удалены. **Выгрузка истории рассылок в CSV — 2026-12-18:**
`GET /api/reports/messages` (RP5, **только ADMIN**; правило выше общего `/api/reports/**`),
общий формат `CsvReport` (BOM, `;`, нейтрализация формул Excel), аудит `EXPORT`/`REPORT`,
кнопка «Выгрузить CSV» в блоке «История рассылок»; тест `ReportServiceTest` (BOM/заголовок/
статистика/нейтрализация `=1+1`), выкачено (`pre_csv_*`), `csv_anon=401`.

**Оформление сообщения администратора на устройстве + дефект тёмной темы панели (2026-12-18).**
- **Клиент:** диалог `ui/MessageDialogHelper` переведён на кастомный `Dialog` + `layout/dialog_admin_message.xml`
  (логотип-щит `@drawable/ic_qrity_shield` в начале заголовка); фон окна `@drawable/bg_admin_message_dialog`
  = тёмная поверхность **#0C1424** + рамка **#33FF4500** толщиной **1.5dp**, скруглённые углы.
  Финальная палитра (задана владельцем): щит **#FF4500**, заголовок-шапка **#FFA040**, кнопка
  `@drawable/bg_admin_message_button` **#FF4500** с текстом **#0C1424**. Цвета фиксированные (не из темы),
  длинный текст (≤2000 знаков) прокручивается. Логика показа (ack `DELIVERED`/`READ`, дедуп, запрет
  закрытия при `requireAck`) не менялась. Миграций/контрактов нет.
  **Пиксельная проверка кадра с `RF8N90KMN9J`:** фон `#0C1424` (139 514 px), `#FF4500` (9 886 px —
  щит и кнопка), `#FFA040` (1 150 px — строка заголовка), обводка ≈4 px (=1.5 dp при 420 dpi),
  цвет обводки `#3D1E1D` = `#33FF4500` поверх `#0C1424`.
- **Панель:** кнопка «Выгрузить CSV» в разделе «Сообщения» — удалён `dark:text-gray-200`
  (в тёмной теме токен `gray-200` = `#1e293b`, текст пропадал). Контроль: `dark:*-gray-*` в `frontend/src` — **0**.
- **Проверки:** клиент `assembleMasterRelease`/`lintMasterRelease`/`testMasterReleaseUnitTest`
  **BUILD SUCCESSFUL**, **313** тестов ✔, APK 2.93 МБ (новые ресурсы в APK есть);
  панель `typecheck:all`/`lint`/`build` ✔.
- **Дефект ширины диалога (нашёл прогон на устройстве, исправлено):** окно `Dialog` = `wrap_content`,
  и `setLayout()` **до** `show()` теряется → панель 553 px (210 dp), заголовок обрезан, текст
  переносился по 1–2 слова. Ширина теперь задаётся **после** `show()` (90 % экрана, потолок 380 dp):
  тело **343 px → 762 px**.
- ✅ **ВЫКАЧЕНО:** прод — `frontend` пересобран (бэкап `~/msgui_backup_20261218-142256`, safety-тег
  `pre_msgui_20261218-142256-frontend`; `frontend=running`, `backend=healthy`, `200`, `/api/devices=401`,
  в бандле 0 вхождений `dark:text-gray-200`); устройство `RF8N90KMN9J` — APK установлен и проверен
  (диалог с фоном #0C1424, рамкой #33FF4500 и щитом-логотипом в начале заголовка; `PENDING → DELIVERED`).
  Тестовые строки команд удалены из прод-БД.



**«Оповещения»: «подтвердить все»; таблица «Приложения» → карточки (2026-12-18).** Спека —
`memory-bank/plan-alerts-acknowledge-all.md`. Новый маршрут `POST /api/alerts/acknowledge-all`
(`device:write`) — массовое подтверждение всех неподтверждённых (один JPQL bulk-`UPDATE`, идемпотентно,
записи не удаляются, аудит `UPDATE`/`ALERT`), кнопка «Подтвердить все (N)» в `pages/Alerts.tsx`
с нативным `<dialog>`-подтверждением; последняя таблица без карточного режима
(`DeviceInfoModal` → «Приложения») переведена на `rt-host`/`rt`/`data-label`. **Миграций нет.**
Проверки: backend `test` **BUILD SUCCESSFUL**, панель `typecheck:all`/`lint`/`build` ✔,
**ВЫКАЧЕНО НА ПРОД (2026-12-18)** — `healthy`, `root=200`, `/api/devices=401`, `ack_post=401`,
маркер `acknowledge-all` в бандле. **Остаток:** авторизованный клик по кнопке под логином
администратора панели (проверка happy-path массового подтверждения).
**Операционное (2026-12-18): на прод-хосте диск был занят на 100 %** (0 байт свободно) → `docker compose`
не смог записать метаданные сборки. **Почищено по запросу владельца:** удалены 73 устаревших тега `pre_*`
(плюс `qmdm_backend/frontend:latest` старой схемы именования), 39 бэкапов исходников и staging-архивы
в `/home/qmdm`, кэш сборки и висячие образы. Итог: `/` — **49 % занято, 11 ГБ свободно** (было 0),
образов 89 → **20** (11.09 → 6.45 ГБ), все 11 контейнеров работают, `qmdm-backend healthy`.
**Сохранены 4 точки отката:** `pre_ack_20261218-010716-{backend,frontend}` и
`qmdm-{backend,frontend}:pre_adminpwd_20261217-205515`; бэкапы исходников `~/ack_backup_20261218-010716`
и `~/brandsim_fe_backup_20261217-220059.tsx`. Кандидат на решение владельца: `/home/qmdm/qmdm.tar.gz`
(98 МБ, назначение неочевидно — не удалял).


**Производный пароль администратора устройства виден в карточке (2026-12-17).** Спека —
`memory-bank/plan-admin-password-display.md`, ADR — `memory-bank/adr-025-admin-password-display.md`.
Алгоритм клиента (`AdminPasswordManager.deriveDefault`: `serial → IMEI → deviceId`, последние 6 цифр;
fallback — цифры `SHA-256("QMDM-ADMIN-OFFLINE-V1:" + identity)`) повторён на сервере чистой
`AdminPasswordPolicy` (+ `AdminPasswordService`); маршрут **D20** `GET /api/devices/{deviceId}/admin-password`
(`device:write`, аудит `EXPORT`/`DEVICE`, значение в логи/аудит не пишется), DTO `DeviceAdminPasswordDto`
(`identitySource`, `identity`, `derivedPassword`, `onlinePasswordSet`, `effectiveSource`, `warning`);
панель — `AdminPasswordCard` в `DeviceDetail` (запрос только по кнопке, оговорки о приоритете).
**Миграций нет.** Проверки: backend `test` **BUILD SUCCESSFUL**, `updateApiSnapshot` (только добавления),
**ВЫКАЧЕНО НА ПРОД (2026-12-17, 20:55–20:56) и проверено:** бэкап `pre_adminpwd_20261217-205515`,
safety-теги `qmdm-{backend,frontend}:pre_adminpwd_20261217-205515`, md5 10/10 ОК, `BE_EXIT=0`/`FE_EXIT=0`,
`qmdm-backend (healthy)`, D20 без токена → `401`, чанк `DeviceDetail-DIV4kpzl.js` содержит `admin-password`.
Для `RF8N90KMN9J` (serial сообщён, онлайн-пароль задан) ожидаемо `derivedPassword=597853`,
`effectiveSource=ONLINE`. **Остаток:** визуальный клик по карточке под логином администратора панели.
**Наблюдение при выкатке D20 (2026-12-17, не регрессия).** Сразу после перезапуска backend в логе —
**одна** `org.hibernate.StaleObjectStateException: Row was updated or deleted by another transaction …
[com.qmdm.model.Device#…]` на **POST**-запросе; за 15 минут — других ошибок уровня `ERROR` нет.
D20 — `GET` и `@Transactional(readOnly = true)`, записывать `Device` не может ⇒ это **предсуществующая**
гонка: `config/DeviceActivityInterceptor` → `DeviceRepository.touchLastSeen` (массовый
`UPDATE devices SET last_seen = …` без инкремента `version`) конкурирует с сохранением сущности `Device`
в параллельной транзакции (оптимистичная блокировка `@Version`). **Техдолг:** отдельный разбор —
обновлять `last_seen` без влияния на `@Version` (или ловить `ObjectOptimisticLockingFailureException`
и повторять операцию). Требование согласования не требует: изменение аддитивное.




**Привязка устройства к ICCID — per-device SIM-блокировка (2026-12-17).** Спека —
`memory-bank/plan-device-sim-binding.md`. Устройство работает только с «своей» SIM; при «чужой» —
экран блокировки (обратимо). Миграция **V55** `devices.bound_iccid` (страж `DeviceBoundIccidSchemaTest`);
маршрут панели **D19** `POST/PUT/DELETE /api/devices/{deviceId}/sim-binding`; `ServerConfig.allowedIccid`;
чистая `SimBindingPolicy` (10 тестов) + `SimBindingManager`; `SimBindingCard` в `DeviceDetail`.
Правка `LockActivity`: admin-сигнал закрытия не гасит SIM-экран. **Проверки:** backend `test`
**BUILD SUCCESSFUL**, Android `SimBindingPolicyTest` **10/0/0**, панель `typecheck:all`/`lint`/`build` ✅.
**ВЫКАЧЕНО НА ПРОД 2026-12-17 (подтверждено):** backend-образ 14:13 (safety-тег
`pre_iccid_20261217-1415`), в `app.jar` — `IccidBindingRequest`/`DeviceController`
(`/{deviceId}/sim-binding`)/`V55__device_bound_iccid.sql`; Flyway прод-БД = **v55**; фронтенд-чанк
`DeviceDetail-BidJidxr.js` содержит `sim-binding`. **Прогон на `RF8N90KMN9J` (в БД — `test3`):**
LOCK-путь подтверждён (`SIM binding: foreign SIM detected, locking the device`; `LockActivity`
игнорирует admin-close при SIM-блокировке); ALLOWED-путь подтверждён (`Configuration updated`, без
лога foreign, устройство разблокировано); **0 FATAL**, Device Owner сохранён. Привязка восстановлена
на реальный ICCID (`matches_iccid0=true`). **Остаток:** физическая подмена SIM как финальная приёмка
удержания экрана (при `adb install -r` HOME перезапускается поверх экрана — артефакт установки,
в прошлой сессии экран удерживался).



**UI: «Устройства» — «Последняя активность» помещается, бейджи «2FA» слева (2026-12-16).** `frontend/src/components/DevicesTable.tsx`:
(1) колонка «Последняя активность» расширена **10 % → 12 %** (в 10 % заголовок «ПОСЛЕДНЯЯ АКТИВНОСТЬ» ломался посередине слова),
колонка «2FA» **6 % → 10 %** (бейдж «нет 2FA» был шире колонки и вылезал из ячейки); остальные сжаты — итог
**15/9/10/13/10/12 %** (+ `w-10` чекбокс, `w-44` действия); (2) ячейке «2FA» задано явное **`text-left`**, а её бейджи («2FA» /
«нет 2FA») сделаны безопасными — `inline-flex max-w-full items-center` + `<span class="truncate">` (как у статуса/соответствия).
**Проверки:** `typecheck:all`/`lint`/`build` ✅. **ВЫКАЧЕНО на прод 2026-12-16** (образ `qmdm-frontend`, чанк
`Devices-BYkUBD-A.js`; safety-тег `pre_devfit2_20261217-120606-frontend`, бэкап `/home/qmdm/devfit2_bak_20261217-120606/`).


**UI: «Устройства» — «Соответствие» помещается, «Модель» укорочена (2026-12-16).** `frontend/src/components/DevicesTable.tsx`:
(1) бейдж соответствия (`ComplianceBadge`) получил **`max-w-full` + `truncate`** (метка обрезается по ширине колонки, полный
текст/список нарушений — в `title`), бейдж `ROOT` — `max-w-full shrink-0`; колонка «Соответствие» расширена **11 % → 14 %**
(остальные сжаты: 17/11/11/14/6/10 %); (2) в «Модели» оставлены только **модель и производитель** (строки `Android X` и `API Y` убраны).
**Проверки:** `typecheck:all`/`lint`/`build` ✅. **ВЫКАЧЕНО на прод 2026-12-16** (образ `qmdm-frontend`, чанк `Devices-Ch-VwF24.js`;
safety-тег `pre_devfit_20261217-114817-frontend`, бэкап `/home/qmdm/devfit_bak_20261217-114817/`).


**UI: «Устройства» — шапка влево/по середине, кроме «Действия» (2026-12-16).** `frontend/src/components/DevicesTable.tsx`:
подписи столбцов (чекбокс + Устройство/Модель/Статус/Соответствие/2FA/Последняя активность) выровнены **по левому краю**
(`text-left`) при вертикальном центрировании (`align-middle`); **«Действия» оставлены по центру** (`text-center`) —
под центрированным рядом иконок. Перенос длинных слов (`break-words`) сохранён. **Проверки:** `typecheck:all`/`lint`/`build` ✅.
**ВЫКАЧЕНО на прод 2026-12-16** (образ `qmdm-frontend`, чанк `Devices-C2Go7heO.js`; safety-тег
`pre_devhead2_20261217-111358-frontend`, бэкап `/home/qmdm/devhead2_bak_20261217-111358/`).


**UI: «Устройства» — иконки в одну строку, шапка по центру/середине (2026-12-16).** `frontend/src/components/DevicesTable.tsx`:
колонка «Действия» получила **фиксированную ширину `w-44` (176 px)** вместо процентов — 4 кнопки-иконки (по 32 px + `gap-1`) влезают
**в один ряд при любой ширине контейнера** (≥ 700 px; ниже срабатывает карточный режим `rt`), перенос снят (`flex-wrap` убран),
ряд центрирован (`justify-center`) под центрированной шапкой. Остальные колонки сжаты: 18/12/11/11/7/11 % (+ `w-10` чекбокс).
Шапка: **`text-center` + `align-middle`** (по центру и по середине) + **`break-words`** (длинные слова «СООТВЕТСТВИЕ»/«ПОСЛЕДНЯЯ»
переносятся, а не переполняют узкую ячейку). **Проверки:** `typecheck:all` / `lint` / `build` ✅. **ВЫКАЧЕНО на прод 2026-12-16**
(образ `qmdm-frontend`, чанк `Devices-CUoDnx0W.js`; safety-тег `pre_devhead_20261217-104703-frontend`, бэкап
`/home/qmdm/devhead_bak_20261217-104703/`); маркеры `break-words`/`w-44`/`align-middle` в деплое есть.


**UI: «Устройства» — компактное время, иконки действий вместо меню, «Модель» столбиком (2026-12-16).**
`frontend/src/components/DevicesTable.tsx` + новый `frontend/src/utils/relativeTime.ts` + роль в `frontend/src/index.css`:
(1) «Последняя активность» — `formatRelativeShort` (**«2 ч назад»**), полная формулировка (`formatDistanceToNow`) остаётся в `title`;
(2) выпадающее меню «⋮» заменено **рядом иконок** (`row-actions` + `row-action-link|info|edit|delete`, `title`/`aria-label`,
`flex-wrap` на узких экранах); **удалён весь служебный код меню** (портал, состояние, эффекты Escape/scroll и clamp в экран — ~147 строк);
добавлена роль `--action-info-*` (indigo) для «Детальной информации»; (3) «Модель» — значения **столбиком друг под другом**
(модель / производитель / Android / API), каждое с обрезкой и `title`; (4) ширины переразбиты (20/14/12/12/7/11/15 %).
**Проверки:** `typecheck:all` / `lint` / `build` ✅. **ВЫКАЧЕНО на прод 2026-12-16** (образ `qmdm-frontend`, чанк `Devices-BwG0waZL.js`,
CSS `index-B7pajNEI.css`; safety-тег `pre_devmenu_20261217-102215-frontend`, бэкап `/home/qmdm/devmenu_bak_20261217-102215/`);
дифф прод-файлов ↔ локальных — только правки (чужого кода нет).


**UI: таблица «Устройства» — уменьшена ширина (2026-12-16).** `frontend/src/components/DevicesTable.tsx`:
(1) горизонтальные отступы **`px-6` → `px-3`** у 7 колонок и шапки (экономия ≈ 170 px) и `px-4/sm:px-6` → `px-2/sm:px-3` у «Действий»;
(2) таблице задан **`table-fixed` + бюджеты ширин** (Устройство 22 %, Модель 16 %, Статус 14 %, Соответствие 14 %, 2FA 8 %,
Последняя активность 15 %, Действия 6 %; чекбокс `w-10`) — колонки больше не растут под содержимое;
(3) длинные значения **обрезаются с `title`** (Устройство: имя + deviceId; Модель: модель и вторая строка `manufacturer · Android (API)`;
«Последняя активность»), `whitespace-nowrap` снят там, где перенос допустим; (4) бейдж статуса — `max-w-full` + `truncate` + `title`
(защита от переполнения), «Соответствие» — `flex-wrap` (ROOT-бейдж уходит на вторую строку, а не расширяет колонку).
Обоснование — гайд `single-line-overflow`. **Проверки:** `typecheck:all` / `lint` / `build` ✅. **ВЫКАЧЕНО на прод 2026-12-16**
(образ `qmdm-frontend`, чанк `Devices-BxQoc3TS.js`; safety-тег `pre_devtable_20261217-092846-frontend`, бэкап
`/home/qmdm/devtable_bak_20261217-092846/`); прод-версия файла предварительно сверена — дифф ровно по правкам (чужого нет).


**UI: шапка «Приложения конфигурации» — подписи по центру и по середине (2026-12-16).** В
`frontend/src/pages/ConfigurationForm.tsx` подписи шапки таблицы приложений переведены с прижатия к низу
(`align-bottom`) на **вертикальное центрирование** (`align-middle`) — по центру и по горизонтали (`text-center`),
и по вертикали. Проверки: `typecheck:all` / `lint` / `build` ✅. **ВЫКАЧЕНО на прод 2026-12-16** (образ `qmdm-frontend`,
чанк `ConfigurationForm-CRsXwTNu.js`; safety-тег `pre_cfgtable3_20261217-010416-frontend`, бэкап
`/home/qmdm/cfgtable3_bak_20261217-010416/`); в деплое `align-middle` присутствует, `align-bottom` — 0.


**UI: «Приложения конфигурации» — шапка по центру; «Настройка логирования» — «Действия» иконками (2026-12-16).**
`frontend/src/pages/ConfigurationForm.tsx`: (1) в шапке таблицы приложений подписи выровнены по центру (`text-left` → `text-center`
у «Приложение», «Название ярлыка», «Версия»); (2) в таблице правил логирования текстовые «Редактировать»/«Удалить» заменены на иконки
по принятому в проекте паттерну — `row-actions` + `row-action row-action-edit|delete touch-target` с `title`/`aria-label`, на `<tr>`
добавлен `group` (в покое группа приглушена → полный тон при наведении/фокусе строки; `index.css`). Иконка — `Edit` (как в
`Configurations.tsx`), импорт добавлен. **Проверки:** `typecheck:all` / `lint` / `build` ✅. **ВЫКАЧЕНО на прод 2026-12-16** (образ
`qmdm-frontend`, чанк `ConfigurationForm-Di4PDgAV.js`; safety-тег `pre_cfgtable2_20261217-000010-frontend`, бэкап
`/home/qmdm/cfgtable2_bak_20261217-000010/`); в деплое присутствуют маркеры `row-action-edit` и `row-actions`.


**UI: «Приложения конфигурации» — компактная шапка и строки (2026-12-16).** Правка
`frontend/src/pages/ConfigurationForm.tsx` (таблица приложений, строки 2227–2483): заголовки — `py-2` + `leading-tight` +
`align-bottom` и **переразбитые ширины столбцов** (сумма 100 %, узкие 4 % → 6–7 %); строки — `py-4` → `py-2`; тач-цель
чекбоксов — `min-h-[44px]` (всегда) → `min-h-6` (24 px, WCAG 2.5.8) + класс `touch-target` (44 px **только** на
`pointer: coarse`, WCAG 2.5.5); таблица получила `min-w-[56rem]` — 12 колонок не сжимаются, при узком контейнере прокрутка
идёт внутри `.rt-scroll` (`role=region`, `tabindex`). Обоснование — гайд `form-factor-adaptation`.
**Проверки:** `typecheck:all` / `lint` / `build` ✅. **ВЫКАЧЕНО на прод 2026-12-16** (образ `qmdm-frontend`; safety-тег
`pre_cfgtable_20261216-231930-frontend`, бэкап файла `/home/qmdm/cfgtable_bak_20261216-231930/`); в сборке на проде
`CSS_56rem=1`, `CSS_touch-target=1`, чанк `ConfigurationForm-D_mOiBI3.js`, FE → `200`. Прод-версия файла предварительно
сверена построчно: отличий ровно 30 строк — только правка (чужой код не затронут).


**№45.3, срез 4 (оповещения по изменениям настроек) — РЕАЛИЗОВАНО (backend + панель), 2026-12-16.**
План — `memory-bank/plan-app-settings-alerts.md`. Новый тип оповещения **`APP_SETTING_CHANGED`**
(переиспользует `alerts`/`AlertService`/SSE `alert.created`/каналы webhook+e-mail). Флаг
**`alerts.app.settings.enabled`** (по умолчанию **выключен**, миграции не требует), поле
`AlertSettingsDto.appSettingsEnabled` + чекбокс в форме «Настройки → Оповещения». Создаётся из журнала
(`AppSettingsHistoryService`) только для переходов `CHANGED`/`REMOVED` (не `FIRST_SEEN`), с ограничением
`MAX_ALERTS_PER_REPORT = 20`. **Значение настройки в текст/внешний канал не попадает** — только
`packageId`/`name`. Панель: метка типа в журнале и в фильтре «Оповещения»; тип-aware заголовок e-mail.
**Проверки:** тесты `AppSettingsHistoryPolicyTest` (9/9), `AppSettingsHistoryServiceTest` (8/8, +4 кейса
оповещений) + полный backend `test` ✅; панель `typecheck:all`/`lint`/`build` ✅. Маршруты не менялись
(`api-surface.txt` без диффа). **ВЫКАЧЕНО на прод (`qmdm.qrity.kz`) 2026-12-16:** `qmdm-backend:latest=9a607956abdc`, `qmdm-frontend:latest=6e665d14fc2c`;
Flyway применил **V54** (`Successfully applied 1 migration to schema "public", now at version v54`); backend `healthy`,
`/api/devices` → `401`, D18 → `401`, фронтенд → `200`, `health=UP`. Safety-снапшоты `pre_appsethistory_<ts>-{backend,frontend}-snapshot`.
**Осталось:** прогон на `RF8N90KMN9J` (нужен клиент, реально меняющий настройку).


План — `memory-bank/plan-app-settings-history.md`. Append-only журнал изменений значений во времени:
новая таблица **`device_app_settings_history`** (миграция **V54**), чистая политика детекта изменений
`AppSettingsHistoryPolicy` (`FIRST_SEEN`/`CHANGED`/`REMOVED`, пишем **только изменения**), запись в потоке R3
(`DeviceService.processDeviceInfo` — diff «старый снимок → новый», в одной транзакции, **до** `setInfo`),
ретеншен (`retention.app.settings.history.days`, дефолт 90 + `AppSettingsHistoryRetentionJob` 06:05 UTC),
read-API панели **D18** `GET /api/devices/{deviceId}/app-settings/history`, UI — таймлайн «История настроек
приложений» в `DeviceInfoModal`. **Проверки:** backend `compileTestJava` BUILD SUCCESSFUL; тесты
`AppSettingsHistoryPolicyTest` (6/6) + `AppSettingsHistoryServiceTest` (4/4) + `DeviceAppSettingsHistorySchemaTest` (2/2)
+ `ApiSurfaceSnapshotTest` ✅ (снимок перегенерирован — дифф только добавление D18); панель `typecheck:all`/`lint`/`build` ✅.
**Алерты/оповещения — вынесены следующим шагом** (отдельный канал, решение владельца).
**Осталось:** выкатка backend+панель на прод и прогон на `RF8N90KMN9J` (нужен клиент, реально меняющий настройку).


**A-GPS: заводское содержимое hosts = только `localhost`; тесты релея пройдены (2026-12-16).**
Уточнение владельца: записи `10.77.6.194 supl.qrity.kz`/`supl.google.com` в `/system/etc/hosts` — **НЕ заводские**
(временные, вшиты в образ `RF8N90KMN9J`). Правильное (заводское) содержимое — **две строки** (`127.0.0.1 localhost`,
`::1 ip6-localhost`), подтверждено **AOSP** и **соседним устройством `RF8NA0A7SPB`** (без root). На тестовом hosts
приведён к заводскому (live bind-mount, без перезагрузки) → `ping supl.qrity.kz`/`supl.google.com` → `10.79.6.195`
(через DNS), `nc … 7275/7276` → `rc=0`, в логе релея — соединения от `10.80.14.73` (`status=200`). Здоровье:
DeviceOwner сохранён, 0 FATAL. Реальная AGPS-SUPL-сессия на релее не появилась (MTK — modem-side, ADR‑024);
GNSS после холодного старта дал `TTFF: 11463`/`got fix`. Скрипт — `supl-relay/device-hosts-factory.sh`;
для устойчивости на root-тестовом установлен **Magisk-модуль** `qmdm_hosts_factory` (заводской hosts,
`supl-relay/device-hosts-factory-magisk.sh`). **Проверено перезагрузкой** (по разрешению владельца): после
reboot hosts = заводской, резолв → `10.79.6.195`, `nc`=0, DeviceOwner сохранён, MQTT ESTABLISHED, 0 FATAL.
документация — `docs/supl-relay-runbook.md` §0.6. Код не менялся → выкатка не требуется.

**A-GPS «без root» — выбор варианта A (DNS) + подготовка VPN-варианта (2026-12-16, только документация).**
Проверено на контуре: релей `qmdm-supl-relay` `Up`, слушает `10.79.6.195:7275/7276` и `10.79.1.182:7275/7276`;
легаси-адрес `10.77.6.194` на хосте **не назначен**. **Вариант A (DNS) ВЫПОЛНЕН И ПРОВЕРЕН E2E:** в корпоративном DNS
`supl.google.com` → `10.79.6.195` — сделано (не-rooted `RF8NA0A7SPB`: `ping`/`nc 7275` → OK, в логе релея соединения от обоих устройств). Подготовлен
**VPN-вариант** (продуктовый путь без root/DNS/сети): `memory-bank/plan-vpn-supl-redirect.md` (Tech Spec) +
`adr-024-supl-redirect-vpn.md` (ADR). **Phase 0 PoC проведён 2026-12-16 на `RF8N90KMN9J` — ОТРИЦАТЕЛЬНЫЙ:**
AGPS-SUPL не идёт через IP-слой хоста (tcpdump `rmnet0` — 0 пакетов при форсированном AGPS; при активном
`iptables DNAT`-редиректе счётчики не растут; AGPS сработал `GPS re-aiding`, но `mtk_agpsd` общается с модемом по
`/dev/ttyC2`, IP-сокетов нет) ⇒ **VPN-вариант ОТМЕНЁН** (ADR‑024 §6 trigger #1). **Hosts на тестовом возвращён к
**исходному файлу образа (НЕ заводское, см. блок выше)** (снят Magisk-модуль + `umount -l /system/etc/hosts`; `/system/etc/hosts` = `10.77.6.194 supl.qrity.kz/google.com`).
Код не менялся → выкатка не требуется.
**«Приложения и файлы» — компактная таблица (A+E, 2026-12-15, выкачено).** 5 столбцов «Да/Нет» → чекбоксы
(`aria-label`, цель клика 44 px); сужены числовые/бинарные столбцы, заголовки центрированы, столбец
«Приложение» закреплён (`sticky`). Мобильный вид — тоже чекбоксы. Проверки: `typecheck` 0, `eslint` 0,
`build` ✓. Выкатка `20261215-145835` (тег `pre_cfgappstable_20261215-145835-frontend`): панель 200,
`ConfigurationForm-BKDQUINp.js` = локальной сборке.
**«Приложения и файлы» — карточный адаптив на `@container` (2026-12-15, выкачено).** Удалён дублирующий
React-блок мобильных карточек: одна таблица + CSS-режим «карточки» (`<thead>` скрыт, подписи впрыскиваются из
`data-label`), залипающие шапка и столбец «Приложение», область прокрутки с `role="region"`. Проверки:
`typecheck`/`eslint`/`build` — 0. Выкатка `20261215-160657` (тег `pre_appscards_*`): панель 200, хэши
`ConfigurationForm-CJxKQnBk.js` (`E2708222…`) и `index-P5BdkHjC.css` (`67ECEA28…`) = локальным.

**Дефект карточного режима (2026-12-15, исправлен и выкачено `20261215-185609`).** У `<table className="…">` не было
класса `apps-table`, на который написаны все правила CSS → на телефоне таблица оставалась таблицей и выезжала за экран
(владелец: «не вижу изменений»). Добавлен класс; полоса поиска/действий на узком экране стала колонкой (у «пилюли»
разрешений убраны `shrink-0`/`whitespace-nowrap`); добавлен фолбэк `@supports not (container-type: inline-size)`.
Проверено headless-Chrome на harness (метрики `cardMode`, `scrollWidth == clientWidth`, скриншоты
`temp/h_card.png`/`h_table.png`). Выкатка: панель 200, `ConfigurationForm-BMoBp4tw.js` (`93904BB9…`) = локальному.

**Карточный адаптив стал общим (`rt-*`) и применён ко всем таблицам формы конфигурации (2026-12-15, выкачено
`20261215-191011`).** «Приложения» (12 столбцов), «Правила логирования» (6), «Настройки приложений» (5), «Файлы на
устройстве» (3) — везде `<caption class="sr-only">`, `scope="col"`, `data-label` (20 ячеек), `rt-actions`, ширины
столбцов в процентах. Проверено headless-Chrome на harness (обе формы + пустое состояние): карточки включаются,
`docScrollW == vw` (нет переполнения), пустое состояние центрировано, действия справа; на 1280 — таблицы.
Скриншоты `temp/h_cards2.png` / `h_tables2.png`. Выкатка: панель 200, хэши `ConfigurationForm-0CNbC2p-.js` и
`index-ByfTFR_f.css` = локальным.
**Техдолг (низкий приоритет):** тот же механизм применим к таблицам других страниц (Devices, DeviceDetail,
Configurations, Applications, DeviceInfoModal, PushMessages, Geofences, DeviceProfiles, DeviceLogs, Audit, Alerts,
DevicesTable) — сейчас они на `table-scroll` (горизонтальная прокрутка).

**ЗАКРЫТО (2026-12-15, выкачено `20261215-200353`):** карточный адаптив `rt-*` применён к 10 таблицам в 9 файлах
(DevicesTable, DeviceLogs, Configurations, PushMessages, Audit, Alerts, Geofences, DeviceProfiles, Applications ×2) —
codemod-скриптом (`temp/rt_codemod.mjs`): обёртки `rt-wrap`/`rt-scroll`, класс `rt`, `caption`, `scope="col"`,
`data-label` по тексту столбца (55 ячеек), `rt-actions` (6). CSS: из `.rt` убран `table-layout: fixed` (колонки
списков не уравниваются), добавлено исключение `thead.rt-filters` (строка фильтров выживает в карточном режиме —
PushMessages). Проверено headless-Chrome на harness: 4 формы таблиц, `cardMode=true`, подписи, нет переполнения,
фильтры видны; на 1280 — таблицы. Сборка 0/0/✓; прод: панель 200, хэши индекса, CSS и 10 чанков маршрутов = локальным.
✅ **ЗАКРЫТО 2026-12-16:** не мигрированные ранее таблицы **переведены** вторым режимом — `rt-host` (существующий
бокс с `max-h`/`overflow` становится контейнером запросов, второй слой прокрутки не добавляется):
`DeviceInfoModal` ×2, `DeviceDetail` ×2, `FileListingView` — всего **5 таблиц**; в карточном режиме они
превращаются в карточки, а `max-h` бокса сохраняется (проверено в harness: `t6HostMaxH=160px`, `overflow=auto`).
Плюс **«выбрать все»** в списке устройств вынесено отдельной строкой для карточного режима (класс `.cards-only`:
`none` на широком / `block` на узком — проверено в harness), так как шапка таблицы там скрыта. Выкатка `20261216-152912`.

**Исправления по замечаниям владельца (2026-12-15, выкачено `20261215-223853`).** (1) Переполнение карточек, из-за
которого «описание выезжало за экран»: `minmax(0, 1fr)` для колонки значений + `white-space: normal` у ячеек с
подписью + перенос вложенных `truncate`-обёрток. (2) Меню действий устройств разворачивается вверх/поджимается в
экран (`useLayoutEffect` + замер). (3) Модалка «Привязать к конфигурациям» — в столбик на узком экране.
(4) Дополнительно мигрированы 5 таблиц в **подпапках**, пропущенных первичным инвентарём (урок: PowerShell
`-Path …\**\*.tsx` не рекурсирует): UsersTable, Certificates, ApplicationPickerModal, InstalledAppsPanel,
EffectiveSettingsCard. Не мигрированы: DeviceInfoModal ×2, DeviceDetail ×2, FileListingView (вложенная прокрутка).
Проверено harness (нет переполнения при длинном описании) + сборка 0/0/✓ + хэши 5 чанков и CSS на проде.

**Дефект формы профиля при пустом кэше (2026-12-15, исправлен, выкачено `20261216-112327`).** В `DeviceProfileForm.tsx`
заполнение формы шло в фазе отрисовки по `id !== loadedId` — при незагруженном `profile` (пустой кэш React Query)
записывались пустые значения и признак «загружено» выставлялся, поэтому форма оставалась пустой: не было ни
названия/описания, ни подсветки изменений (владелец увидел после очистки кэша браузера). Теперь сброс привязан к
маршруту (`resetFor`), а заполнение — к завершению запроса (`!profileLoading`, `hydratedFor`); добавлен экран
«Загрузка профиля…» вместо ложного «Профиль не найден». Проверено: 0/0/✓, прод-хэши `DeviceProfileForm-CC1jnWPT.js` и
`index-B2fRN-yG.js` = локальным; визуальное подтверждение — за владельцем (нужен вход в панель).

**Колонка «Ярлык» удалена из каталога «Приложения» (2026-12-16, выкачено `20261216-114954`).** Значение `showIcon`
каталога — наследуемый дефолт (тумблер убран ещё ADR-020, связь конфигурации всегда его переопределяет; дефолт нужен
только как fallback для связей с `NULL` — конфигурации до V51), поэтому колонка не несла смысла. Убраны `<th>`, ячейка
и неиспользуемый импорт `Eye`; поле в DTO/БД сохранено (API/миграции не менялись). Проверено: 0/0/✓, прод-хэш
`Applications-db9owmZY.js` = локальному, `"data-label":"Ярлык"` в каталоге отсутствует, в форме конфигурации — есть.

**Иконки действий «Приложения» — «компромиссный режим» (2026-12-16, выкачено `20261216-121009`).** По `temp/решение.txt`:
группа кнопок в строке приглушена в покое (`.row-actions { opacity: .6 }`), проявляется при наведении/фокусе в строке,
цветная подложка при наведении на кнопку, иконки 16 px в `h-8 w-8 rounded-lg`, семантические цвета
(blue/emerald/violet/red, тёмная тема — свои). Отклонения от ТЗ: `gray` вместо `slate` (серая шкала проекта
инвертируется токенами), `.touch-target` → 44×44 на тач-экранах, снятие приглушения при `prefers-contrast: more`
(WCAG 1.4.11: при 60 % контраст ≈2.4–2.9:1). Проверено: 0/0/✓, harness (32×32 при мыши / **44×44 и opacity 1** при
таче, скриншот `h_actions.png`), прод-хэши `Applications-CTTmTz9Z.js` + CSS = локальным.

**«Компромиссный режим» раскатан на остальные таблицы (2026-12-16, выкачено `20261216-122652`).** Полный режим
(приглушение в покое) — где иконки цветные: `Configurations`, `Certificates`; геометрия + тач-цель 44 px +
семантическая подложка при наведении — где иконки нейтральные (`Geofences`, `UsersTable`, `DevicesTable`,
`DeviceProfiles`), поскольку приглушение серого увело бы контраст к ~1.7:1 (WCAG 1.4.11). CSS не менялся —
переиспользован `.row-actions`. Не тронуты: `Alerts` (`AckCell` — состояние+подтверждение) и текстовые действия формы
конфигурации. Проверено: 0/0/✓, прод-хэши шести чанков и `index-BgdUSogC.js`/`index-CdSHTuE1.css` = локальным,
`row-actions` только в цветных таблицах.

**Единая система иконок действий: токены `--action-*` + классы `row-action*` (2026-12-16, выкачено `20261216-131255`).**
Причина — замечание владельца: карандаш в «Профилях» был серым и отличался, корзина не красная. Введены токены
(`fg`/`bg`/`active-bg` по ролям, светлая + тёмная темы; колокольчик — значения владельца `#d97706`/`#fef3c7`/`#fffbeb`)
и классы `.row-action` + `.row-action-<роль>` (edit/versions/link/bell/key/totp/delete/menu). Переведены 13 файлов:
все таблицы с иконочными действиями + окна (модалка версий, редакторы профилей, геозон). Проверено: цвета ролей
измерены (колокольчик = rgb(217,119,6)), 32×32, 0/0/✓, прод-хэши индекса и пяти чанков = локальным, токены в прод-CSS.
Процессный вывод: редактор продублировал хвосты трёх файлов — поймано `typecheck`; прогнан также контроль баланса
`<table>`/`</table>` и полный `tsc`.




**Удаление приложения из конфигурации снимает его с устройств (ADR-023, 2026-12-15, выкачено).**
Убран «Действие» из «Приложений конфигурации» (список = устанавливать). Удаление строки → backend ставит
устройствам конфигурации команду `UNINSTALL_APP` (push `uninstallApp`), панель показывает подтверждение со
списком. Android-клиент/форма API не менялись (`api-surface.txt` без диффа). Тесты backend — BUILD SUCCESSFUL;
панель `typecheck`/`lint`/`build` — 0. Выкатка `20261215-140702` (тег `pre_appremoval_*`): backend healthy,
панель 200, `ConfigurationForm-C6DGa1on.js` = локальной сборке. Сквозной прогон на устройстве — не выполнялся
(шаги в `plan-config-app-removal.md`). Новое: `plan-config-app-removal.md`, `adr-023-config-app-removal.md`.


**Убран «Показывать ярлык» из привязки приложения (2026-12-15, выкачено).** `pages/Applications.tsx`:
диалог «Привязать приложение к конфигурациям» больше не показывает чекбокс «Показывать ярлык» —
настройка задаётся в конфигурации («Приложения и файлы»). Привязка не перезаписывает её: радио не меняют
`showIcon`, в запрос уходит загруженное значение (новые связи — `true`). Только frontend. Проверки:
`typecheck` 0, `eslint` 0, `build` ✓. Выкатка `20261215-113421` (тег `pre_appiconattach_20261215-113421-frontend`):
панель 200, `Applications-BZ12RdKJ.js` = локальной сборке, метки в бандле нет.


**Подсветка полей профиля — правка (2026-12-15, выкачено).** Было: подсвечивались только поля,
изменённые в текущей сессии, → при открытии карточки подсветки не было (замечание владельца). Стало:
подсвечивается поле, если значение **задано** профилем (переопределение) **или** изменено в форме —
видно сразу при открытии. Метка «Изменено» у поля, «N изменено» у раздела, в футере «Не сохранено: M».
Проверки: `typecheck` 0, `eslint` 0, `build` ✓. Выкатка `20261215-102618`
(тег `pre_profilechangedfields_20261215-102618-frontend`): панель 200,
`DeviceProfileForm-DayAuyx2.js` = локальной сборке, `/api/profiles/fields` 401.


**Подсветка изменённых полей в редакторе профиля (2026-12-15, выкачено).** `pages/DeviceProfileForm.tsx`:
изменённые относительно исходного профиля поля (включая очищенные) получают акцентную рамку/фон и
метку «Изменено»; число изменённых показывается в заголовке раздела и в футере. База сравнения —
`baseline` (исходные `name`/`description`/`enabled`/`settings` загруженного профиля); для **нового**
профиля подсветки нет. Проверки: `typecheck` 0, `eslint` 0, `build` ✓. Выкатка `20261215-100456`
(тег `pre_profilechangedfields_20261215-100456-frontend`): панель 200, чанк
`DeviceProfileForm-IIZxiDwT.js` = локальной сборке, `/api/profiles/fields` 401.


**«Профиль и безопасность» — единый стиль панели (2026-12-15, выкачено).** `pages/Profile.tsx`
(меню «Профиль и безопасность» → `/profile`) приведён к конвенции панели (как Settings/Reports/
DeviceProfiles): контейнер `max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8`, шапка `<header class="mb-8">`
(`h1 text-3xl font-bold text-gray-900` + подзаголовок `mt-2 text-sm text-gray-600`), карточки
`bg-surface rounded-xl shadow-sm border border-border`, заголовок блока — `h2 text-base font-semibold
text-gray-800`, `id` заголовка диалога через `useId()`. Проверки: `typecheck` 0, `eslint` 0, `build` ✓.
Выкатка `20261215-093832` (тег `pre_profileui_20261215-093832-frontend`): панель 200, чанки
`index-BE1Fop11.js`/`Profile-XRIZ1SXI.js` = локальной сборке, `/api/profiles` 401.



**Профили устройств (SOTI-подобная модель) — Phase 1/2/3 выкачены на прод, Phase 2 проверена на устройстве (2026-12-14).**
Phase 1: миграция **V52**, ядро `EffectiveSettingsResolver` («устройство > глубокая группа > priority >
конфигурация», слияние по полям), CRUD, назначения, панель «Профили»/«Эффективные настройки».
Phase 2: **серверные политики** (`PolicyFieldRegistry`, `ServerPolicyView`, `DevicePolicyService` —
конфигурация + профили **без мутации сущности**), перевод потребителей (`ComplianceService` — включая
требование «мониторинг активен» и `usbStorageBlocked`; `DeviceLogRetentionJob`, `DetailedInfoRetentionJob`
— эффективный срок), **опасные поля** (25 полей: только уровень `DEVICE`, ADMIN + `confirmDangerous`,
`400` при назначении на группу, резолвер дополнительно блокирует опасное поле группового профиля).
Phase 3: **коллекции** (V53 `device_profile_collections`, стратегии ADD/EXCLUDE/REPLACE, элементы
выбираются из конфигурации, `APN` — опасный вид), **шаблоны** (5), **экспорт/импорт**, **симулятор**
(`POST /api/profiles/simulate` — без записи в БД). Android-клиент правок не требует
(`/rest/**` и `ServerConfig` не менялись).
Проверки: backend `test` BUILD SUCCESSFUL (14 новых тестов, включая `DangerousFieldGuardTest`,
`CollectionMergePolicyTest`, `ProfileCollectionSchemaJsonTest`), `api-surface` — только добавления,
панель `typecheck` чисто. Выкатка `20261214-153640` (теги `pre_deviceprofiles_p23_*`): V53 применена,
`Started QmdmApplication`, backend healthy, 0 ERROR.
**Устройство `RF8N90KMN9J`:** опасное поле профиля устройства (`restrictions=no_config_wifi`)
применилось (`dumpsys user` → ограничение пользователя) — сквозной путь профиль → резолвер →
конфигурация → клиент подтверждён. **Осталось проверить с входом в панель:** трассировку
`effective-settings` для профиля-политики, коллекции ADD/EXCLUDE/REPLACE на устройстве, равенство
результата симулятора фактической конфигурации; блокировка опасного поля на **группе** на устройстве
неинформативна (значение совпадало с конфигурацией) — покрыта юнит-тестом резолвера.

**AGPS без интернета (закрытая сеть с релеем) — спецификация подготовлена (2026-12-13).** Сценарий: сеть с релеем,
преобладающее устройство — **Samsung A31** (`RF8N90KMN9J`; по логам стек GNSS — MediaTek, AGPS = EPO). Решение —
`memory-bank/adr-021-agps-offline-supl-relay.md`; Tech Spec — `memory-bank/plan-agps-offline.md`. Состав:
сетевой релей (L4 SUPL passthrough + HTTP-кэш AGPS) → backend/панель (`suplEnabled`/`suplHost`/`suplPort` в
`app_settings`, уходит в `ServerConfig`) → клиент (`Settings.Global supl_host/supl_port` через `WRITE_SECURE_SETTINGS`).
`api-surface.txt` — без диффа; миграций нет. **Задача — только документы; реализации/выкатки не было.**


**Карта: «Открыть на карте»/«Открыть последнюю точку» без метки — ИСПРАВЛЕНО (2026-12-13).** Причина:
`buildMapPointLink` для `VECTOR`-источника вёл в просмотрщик **TileServer GL**, который по хэшу только
центрирует, **метку не рисует**. Теперь точка открывается на своей странице `/map-point`
(`LocationMap` mode `pin`). Удалён `buildMapPointLink`, добавлен `buildPointMapHref`; правки в
`LocationMap`/`DeviceTrackPanel`/`DeviceDetail`/`Alerts`/`App.tsx` + новая `PointMap.tsx`.
Открытие — в том же окне + возврат «← Назад» (`back`). Проверки: typecheck/lint/build — 0; выкачено на прод.
Страница приведена к конвенции панели (контейнер `max-w-6xl … px-4 sm:px-6 lg:px-8 py-8`, шапка `mb-8`).


**Палитра темы (light/dark) — токен акцента, `accent-color`, контраст скроллбара, `prefers-contrast` (2026-12-13).**
`frontend/src/index.css`: `--color-accent` (light `#2563eb` / dark `#60a5fa`), `html { accent-color }`,
кольцо фокуса на акценте, thumb скроллбара `#475569→#64748b` (≥3:1 в тёмной теме), блок
`@media (prefers-contrast: more)`. Закрыты дефекты статусных цветов без `dark:` (`UsersTable`, `Profile`,
`DevicesTable`). `build.target`/`lib` **не менялись** (P7 — запрет). Проверки: `tsc` 0, `eslint` 0, `build` ✓.
**Статус: код готов, на прод НЕ выкатывалось** (нет доступа к контуру).

**Палитра темы — этап 2: P1 (семантические токены текста) + polish, выкачено (2026-12-13).**
`frontend/src/index.css`: `@theme` → `--color-fg` / `--color-fg-muted` / `--color-fg-subtle`
(+ тёмные значения в `:root.dark`, где вторичный текст **светлее**, чем в светлой теме);
`body` → `var(--color-fg)`; `::selection` на акценте темы (`--selection-bg`, light/dark);
новый `@media (forced-colors: active)` (Windows High Contrast — системные границы,
`outline-color: Highlight`); `--color-fg-*` усилены в `@media (prefers-contrast: more)`.
Проверки: `typecheck:all` 0, `eslint` 0, `build` ✅ (в бандле — `--color-fg`, `--selection-bg`,
`::selection`, `forced-colors`, `prefers-contrast`). **Выкатка:** бэкап исходников
`/home/qmdm/backups/frontend_src_20261213144803.tgz`, safety-тег `qmdm-frontend:pre_p1tokens_20261213144815`,
md5 файла совпал, `docker compose up -d --build frontend`. **P5/P6 были закрыты ранее (87cb524),
P7 — запрет, а не задача** (не поднимать `build.target`/`lib`); остаток темы — раскатка токена
`accent` вместо 225 `indigo-*` (отдельным шагом, с визуальной приёмкой).
**Пост-проверка:** панель 200, `/api` 401, `index.html` с `color-scheme`; прод-бандлы = локальной сборке
(`index-Cittu7GB.css` `268d687a…`, `index-Cgoy46j6.js` `1b02d933…`, `react-vendor-CVQROhd9.js` `46f4a6c2…`).
**При выкатке сервер отставал от HEAD на 7 файлов панели** (ThemeToggle/UsersTable/Profile/DevicesTable/
license.ts/LicenseStatusCard.tsx + `index.html` без анти-FOUC) — синхронизировано и пересобрано (сервер не git).
Побочно: первый `up -d --build frontend` применил и правки `docker-compose.yml` → пересоздание
`postgres/redis/mosquitto/rabbitmq` (все `healthy`, backend не тронут).

**Android-клиент — аудит тем и палитр: исправления реализованы и выкачены на устройство (2026-12-13).**
Ресурсы (логика не тронута): бренд-акцент разведён по темам (`colorAccent` день `#0E7490` / ночь `#87D3E1`),
primary-кнопка на акценте + `accent_contrast` (белый/тёмный), `admin_icon_knockout` для двухцветных иконок,
`danger_text`, `qmdm_error_text` (вместо хардкода `#CC0000`), `lock_supervisor_title` `#FF8A93`,
`admin_section_text` `#5B6472`, bool `qmdm_light_system_bars` (+ `values-night/bools.xml`) для значков статус-бара,
удалены мёртвые `regularText`/`titleText`/`grayDark`, текст `dp`→`sp`. Все семь прежних пар контраста ниже нормы
теперь **≥4.5:1**. Проверки: R8 BUILD SUCCESSFUL, unit **280/0/0**, lint **0**, APK 3.10 МиБ, установлен на
`RF8N90KMN9J` (DO сохранён, крашей нет, `uimode night yes/no` — ок). Разбор — `plan-ui-revamp.md` §15.
**Наблюдение:** MQTT на устройстве не поднимается (мобильная сеть + подмена DNS → `10.79.6.195:31000` ECONNREFUSED)
при плотном ретрае — не связано с правкой, кандидат в техдолг.


**Трек геолокации (P0) — E2E сглаживания на боевом проде ПРОЙДЕН (2026-12-13).** Панель-сессия
получена через **Chrome CDP** (без гонки TOTP). **Актуальный прод — `qmdm@10.79.1.182` (host `qmdm`,
docker без sudo); прежний контур — списан.** `test3`: 3398 точек, 437/24ч, активен.
При фильтрах OFF трек = 64 точки; `trackSmoothLevel=3` меняет геометрию (delta sum 0.0756°). Настройки
восстановлены. **Находка:** `trackMaxAccuracyM=4` при точности устройства 9.6–15.9 м скрывает почти весь
трек — требует решения владельца. Cf. `plan-location-quality.md`/`adr-018`.
**Вычищен домен прежнего контура из правил/доков/код-дефолтов/`.env` (2026-12-13).** Прод backend уже
использует `qmdm.qrity.kz` (проверено `printenv SERVER_URL`/`FILE_BASE_URL`) — **выкатка не требуется**.
Также вычищен **хост** прежнего контура из документов и `temp/*`; **APK пересобран и установлен** на
`RF8N90KMN9J` (DO сохранён). Остаются историческая seed-миграция `V6` (править нельзя) и сгенерированный `BuildConfig`
(пересоздаётся сборкой). Cf. `activeContext.md`.




**Оборудование ритейла/склада (USB-Serial, Zebra, PAX) — план реализации подготовлен (2026-12-13).**
По задаче владельца прочитан `temp/решение.txt` и оформлены документы: `adr-019-retail-warehouse-equipment.md`
(решение; номер менялся: «ADR-017»→018→**019**, т.к. 017/018 заняли другие документы) и `plan-retail-warehouse-equipment.md`
(Tech Spec v1.0, режим В скилла `tech-spec-writer`). Содержание: модульные OEM-плагины (ядро агента +
`qmdm-addon-zebra`/`qmdm-addon-pax`), требования R1–R10, фазы 1–3, инженерные контракты (миграция **V51**;
поля `ServerConfig`/`ConfigurationRequest/Response` `usbAllowlistEnabled`/`usbAllowedDevices`; AIDL
`IQmdmAddon`; R8; тесты), безопасность, выкатка/откат, риски, матрица трассируемости. **Статус: план,
код не писался, на прод не выкатывалось.** Открытые блокеры — §11 плана (тихая выдача USB-прав; подпись
плагинов; отсутствие Zebra/PAX-железа на стенде).

**UI-ревамп клиента — Фаза 1 (экран блокировки + анимация загрузки) (2026-12-13).** Реализовано и **установлено
на `RF8N90KMN9J`**: дизайн-токены (`colors`/`dimens`/`styles`), `activity_lock.xml` переписан на
адаптивный `LinearLayout` (ID сохранены, киоск/секретный жест не тронуты), брендированный
`AnimatedVectorDrawable`-лоадер в `activity_main.xml`. Спецификация — `memory-bank/plan-ui-revamp.md`,
HTML-макет — `docs/ui-revamp/mockup.html` (Figma нет). Сборка `:app:assembleMasterRelease` (R8) ✅,
`lintVital` ✅, DO сохранён, крашей нет. Осталось: визуальная проверка lock-экрана при реальном
lock-событии; Фаза 2 (меню админа). adb-MCP (`@mobilenext/mobile-mcp`) — команда для владельца (агент
имеет прямой `adb`).

**UI-ревамп — Фаза 2 (меню администратора) (2026-12-13).** `activity_admin.xml` переписан на секции +
стиль `AdminButton`/`AdminButton.Danger`, токены `admin_*`, drawable `bg_admin_button*`, строки
`admin_section_*` (+RU); контракт с `AdminActivity` (binding `toolbar`/`deviceId`, `android:onClick`)
сохранён, **Java не менялась**; `RecyclerView` осознанно не вводился (статический список). Сборка
`:app:assembleMasterRelease` (R8) ✅ 3m51s, установлено на `RF8N90KMN9J`, DO сохранён, крашей нет.
См. `plan-ui-revamp.md` §6.

**UI-ревамп — шаг: ConstraintLayout (2026-12-13).** Добавлена `androidx.constraintlayout:2.1.4`,
`activity_lock.xml` переведён на ConstraintLayout (ID сохранены). Сборка R8 ✅ 4m47s, APK +93 КБ
(3.23 МБ), установлено на `RF8N90KMN9J`, DO сохранён. `MotionLayout` — открыт. См. `plan-ui-revamp.md` §5/§11.

**UI-ревамп — шаг: брендированный экран загрузки (2026-12-13).** `activity_main.xml` (состояние `loading`):
фон `@color/lock_screen_background` + логотип бренда над AVD-лоадером. Сборка R8 ✅ 3m10s, установлено
на `RF8N90KMN9J`, DO сохранён, крашей нет. `MotionPolicy` не нужен (AVD уважает reduce-motion). См. `plan-ui-revamp.md` §7.

**UI-ревамп — шаг: мастер настройки и диалоги (начало) (2026-12-13).** Стили `DialogTitleText`/
`QmdmPrimaryButton`/`QmdmSecondaryButton` + `bg_button_primary`; оформлены wizard-экраны
(`activity_initial_setup`, `activity_mdm_choice`) и enrollment-диалоги (`dialog_enter_server`,
`dialog_enter_device_id`); ID/`onClick`/DataBinding сохранены. Сборка R8 ✅ 9m22s, установлено на
`RF8N90KMN9J`, DO сохранён. Остальные `dialog_*.xml` — следующим проходом. См. `plan-ui-revamp.md` §12.

**UI-ревамп — все диалоги оформлены (2026-12-13).** 17 `dialog_*.xml` + `activity_error_details.xml`
приведены к набору `DialogTitleText`/`QmdmPrimaryButton`/`QmdmSecondaryButton` (+`AdminButton.Danger` для
подтверждения сброса); ID/`onClick`/DataBinding сохранены. Сборки R8 ✅ (47s/26s), установлено на
`RF8N90KMN9J`, DO сохранён, крашей нет. Диалоги/wizard закрыты. См. `plan-ui-revamp.md` §12.

**UI-ревамп — иконки меню (второй агент) + тёмная тема (2026-12-13).** Проверены 11 иконок `ic_admin_*`
(валидны, подключены в `activity_admin.xml`, токен `@color/admin_text`). Добавлен `values-night/colors.xml`
(тёмные `admin_*`), `AppTheme` → `Theme.AppCompat.DayNight.NoActionBar`. Сборка R8 ✅ 3m21s, установлено на
`RF8N90KMN9J`, DO сохранён; смена `cmd uimode night yes/no` без сбоев. См. `plan-ui-revamp.md` §13.

**UI-ревамп — тема принудительно тёмная + переключатель (2026-12-13).** `helper/ThemeHelper` (DE-флаг
`theme_dark`, дефолт тёмная) применяется в `App.onCreate()`; в админ-меню — секция «Интерфейс» + `SwitchCompat`.
Сборка R8 ✅ 3m10s, установлено на `RF8N90KMN9J`, DO сохранён, `uiMode` не влияет. См. `plan-ui-revamp.md` §14.

**UI-ревамп — текст под спиннером + скруглённые окна диалогов (2026-12-13).** По репорту владельца:
(1) «под спиннером при запросе конфигурации в светлой теме не читаемые надписи» — блок загрузки
(`activity_main.xml`) лежит поверх фиксированно-тёмного `@color/lock_screen_background` (#39424B), а у текста
«Подготовка к запуску» и счётчиков не был задан `textColor` → в светлой теме тёмный текст на тёмном фоне
(подтверждено дампом `uiautomator`); у горизонтального индикатора не было `progressTint`. Исправлено: токен
`lock_message_text` (#FFFFFF, 9.53:1) + `qmdm_accent` для индикатора. Тот же дефект закрыт в оверлее
«Приложение не разрешено» (`layout_application_not_allowed.xml`, фон #000000). (2) «закруглить края окна ввода
пароля администратора» — `new Dialog(this)` брал фон окна из темы (9-patch с квадратными углами): добавлен
`helper/DialogStyleHelper.applyRoundedWindow()` + `drawable/bg_dialog` (скругление 16 dp; панель оставлена с
внешним отступом 16 dp — окно почти во всю ширину экрана, иначе скругление ушло бы за край), применён в 8
диалогах. Тень окна теряется (`LayoutParams.elevation` — hidden, сборка падает). Сборка R8 ✅, тесты **280/0/0**,
lint **0 ошибок**; прогон на `RF8N90KMN9J`: скругление видно на диалоге «Сменить локальный пароль» (не под
`FLAG_SECURE`), геометрия диалога пароля совпала с «до» байт-в-байт, DO сохранён. См. `plan-ui-revamp.md` §17.
**Дополнено тем же днём (§17.4):** «Изменить URL сервера», «Изменить ID устройства», «Сведения об устройстве» в
тёмной теме имели **серый фон и прямые углы** — первый проход не поймал створки `new Dialog( this )` (с пробелами)
в `BaseActivity`/`MainActivity` (14 окон). Приведены к единому стилю **все** окна (`new Dialog`) — 22 створки /
22 вызова; не покрыты `AlertDialog` и `ProgressDialog` (иной конструктор, фон = контейнер содержимого).
Проверено снимками в тёмной теме; сборка R8 ✅, lint 0 ошибок.

## Настройки приложения в конфигурации + смена ярлыка (2026-12-13) — ✅ ВЫКАЧЕНО И ПРОВЕРЕНО (2026-12-14)

По задаче владельца перенесены «Запуск после установки», «Запуск при загрузке», «Показать ярлык» из каталога
приложений в раздел конфигурации **«Приложения и файлы»** (per-config) и добавлена «смена ярлыка» — своё
название и своя картинка-иконка. Миграция **V51** (4 nullable-колонки в `configuration_applications`),
`util/AppIconPolicy` (только `http(s)`), приоритет значений в `DeviceService` (запуск: связь → каталог; ярлык:
только связь — обратная совместимость), панель: столбцы/карточки + диалог `AppIconDialog` (URL или загрузка
файла), три переключателя из каталога убраны. **Клиент правок не требует** (поля были в DTO всегда).
Локально: backend `test` **700/0/0**, панель `typecheck:all`/`lint`/`build` — чисто.
**Выкатка (2026-12-14):** прод `qmdm@10.79.1.182:/home/qmdm/QMDM` — 12 файлов (md5 сверен), бэкап
`/home/qmdm/appshortcut_backup_20261214-015048`, safety-теги `pre_appshortcut_20261214-015247` (backend+frontend);
**V51 применена** (`now at version v51`), старт без `Schema-validation`, health `healthy`; панель — новый чанк
`ConfigurationForm-C8cvSJ3D.js`; `https://qmdm.qrity.kz/` → 200, `/api/devices` без токена → 401.
**Прогон на `RF8N90KMN9J`:** свой ярлык (подпись «Шумомер ТЕСТ» + загруженная картинка) увидел на домашнем
экране после push ✓; сброс значений вернул системные название и иконку ✓; `run_at_boot=true` → после
перезагрузки лаунчер сам стартовал «Шумомер» (дважды) ✓. Значения в БД возвращены к системным, DO сохранён,
MQTT стабилен. Детали — `plan-app-shortcut-per-config.md` §6/§8.

## Техдолг №50 — MQTT-клиент глушит канал после серии обновлений конфигурации (найдено 2026-12-14)

> ✅ **ЗАКРЫТО 2026-12-16 (release-APK установлен на `RF8N90KMN9J`).** Причина подтверждена по коду и устранена:
> решение «подключаться или нет» вынесено в чистое правило `util/MqttConnectGuard` (+9 JVM-тестов, всего
> **295/295**), `connect()` больше не переподключается, если канал жив **и все параметры те же**
> (host/port/pushType/deviceId, а не только keepalive), и **не трогает соединение, пока Paho переподключается
> сам** (флаг `automaticReconnectInFlight`, ставится в `connectionLost`); callback'и «зомби»-клиента прошлой
> попытки отсекаются по номеру попытки; предохранитель от цикла стал **самовосстанавливающимся** (полный сброс +
> чистый повтор через 60 с вместо «глухо до перезапуска приложения») и пишет честное сообщение (прежнее «You have
> multiple devices with ID=…» убрано — перехвату достаточно **второй сессии того же** `client id`).
> **Прогон на устройстве (6 циклов «обрыв данных → восстановление → синхронизация конфигурации в момент
> реконнекта»):** лог клиента — `MQTT connection lost, automatic reconnect in flight` ×6 (правило сработало),
> `Reconnect complete` ×6, `MqttConnection subscribe` ×6, `MqttService Reconnect to server, client size=1`;
> **0** `reconnection loop detected`, **0** FATAL/AndroidRuntime, Device Owner сохранён; брокер — перехваты
> **по одному на принудительный обрыв** (легальное снятие «мёртвой» сессии), а **за 2 минуты после прогона
> перехватов и событий `test3` — 0** ⇒ шторм не самоподдерживается. Правило — `.clinerules/01-android-client.md`
> §2.30. **ПОДТВЕРЖДЕНО ВЛАДЕЛЬЦЕМ 2026-12-16 (тот самый сценарий — 3 обновления конфигурации подряд из панели):**
> устройство `RF8N90KMN9J` — `Got Push Message, type configUpdated` ×3 → `Configuration updated` ×3; **0**
> `reconnection loop detected`, **0** FATAL, `client size=1`; брокер за 15 минут — **0** `session taken over`,
> и все три пуша доставлены **в одной и той же сессии** с подтверждением (сервер `PUBLISH` mid 695/696/697 →
> устройство `PUBACK RC=0`), то есть канал пережил серию обновлений **без единого переподключения**.

При прогоне V51 (три push-обновления конфигурации за ~3 минуты) push-канал устройства умер:
`MqttConnection connectionLost` лавиной → `Reconnection loop detected! You have multiple devices with ID=test3!
MQTT service stopped.` Брокер подтверждает: все подключения идут **с одного IP устройства** с одним client id,
`session taken over` ~2/сек (второго процесса/устройства нет — проверено `ps -A`). Причина в коде: каждое
завершение обновления конфигурации вызывает `setupPushService()` → повторный `connect()` поверх живого
соединения → дубль сессии с тем же client id → перехват сессии брокером → цикл → предохранитель
(`CONNECTION_LOOP_CRITICAL_COUNT = 15` подключений/мин) глушит MQTT до перезапуска приложения. **Не регрессия
V51:** APK не менялся, одиночный push и две перезагрузки цикл не воспроизводят. Цена: до перезапуска приложения
команды с сервера приходят только 15-минутным опросом; сообщение про «multiple devices» вводит в заблуждение.
Направление исправления и оперативное правило — `plan-app-shortcut-per-config.md` §9. **Требует отдельной
задачи с выкаткой APK** (правка клиента).

**UI-ревамп — шапка в цвет панели, видимый копирайт, цветные иконки, надёжный тумблер темы (2026-12-13).**
По репорту владельца («в светлой теме не видно копирайт `2026 qurity.kz`; фон у всех одинаковый; иконки
разноцветные?»). Причина невидимого копирайта — **подзаголовок Toolbar** (`AdminActivity:110` →
`ProUtils.getCopyright`): у Toolbar не был задан `app:subtitleTextColor`, а фон был `lock_screen_background`
(#39424B) → в светлой теме тёмный текст на тёмной шапке. Решение: фон Toolbar → `@color/admin_window_bg`
(в цвет тела панели, обе темы), заголовок → `admin_text`, подзаголовок → `admin_section_text`, стрелка «назад» →
новый `drawable/ic_admin_back` (`admin_text`; белая `ic_arrow_back_white_24dp` удалена — использовалась только
здесь). Иконки: 5 новых day/night-токенов `admin_icon_{teal,green,blue,violet,amber}` (settings/network — teal,
unlock/password — green, device_id/server — blue, home/totp — violet, permissions — amber; reboot/warning
оставлены красными — семантика угрозы + красная карточка). Дополнительно исправлен **предсуществующий** дефект:
тумблер темы срабатывал не с первого нажатия (восстановление состояния `SwitchCompat` при пересоздании
активности → слушатель откатывал выбор) — слушатель сделан идемпотентным. Сборка R8 ✅ 2m56s, unit-тесты
**280/0/0**, lint **0 ошибок**; `aapt2` — 12 `drawable/ic_admin_*` в APK, `ic_arrow_back_white_24dp`
отсутствует. Прогон на `RF8N90KMN9J`: снимки светлой и тёмной темы — шапка в один цвет с телом, копирайт
читается, иконки цветные; тема переключается одним нажатием и **сохраняется** (`qmdm_ui_prefs.xml`) через
перезапуск и `adb install -r`; DO сохранён. См. `plan-ui-revamp.md` §16.


**Favicon панели (`favicon.ico` 64×64) — ✅ добавлен и выкачен (2026-12-10).** Из `frontend/src/assets/Qurity_without_fon.png` → `frontend/public/favicon.ico` (PNG-in-ICO, `System.Drawing`) + `<link rel="icon">` в `index.html`; на проде `/favicon.ico` → 200 `image/x-icon` (md5 совпадает с локальным). Коммит `1042e4b`.


**Экран «всегда включён» при зарядке (`kioskScreenOn`) — ✅ реализовано, ВЫКАЧЕНО НА ПРОД (`10.79.1.182`/`qmdm.qrity.kz`) и прогон на `RF8N90KMN9J` пройден (ВКЛ→7, ВЫКЛ→0, 0 FATAL), 2026-12-10.**
Оживлено **существующее** поле контракта `kioskScreenOn` (объявлено на backend/в БД с миграции `V4`, но
клиент и панель его **не использовали** — `03-api-contracts.md` §3.1). Клиент: поле `ServerConfig.kioskScreenOn`,
чистая политика `util/ScreenOnPolicy` (`"7"`/`"0"`), `Utils.setStayOnWhilePluggedIn` под Device Owner
(`Settings.Global.STAY_ON_WHILE_PLUGGED_IN`) — обратимо (выкл. → `"0"`) и с управляемой деградацией
(`SecurityException` → `WARN`). Панель: тип `kioskScreenOn` + тумблер в карточке «Режим киоска». Backend и
миграции **без изменений**. Проверено: Android `compile`+`testMasterReleaseUnitTest` — BUILD SUCCESSFUL
(`ScreenOnPolicyTest` **3/3**, всего 0 failures), `lintMasterRelease`+`assembleMasterRelease` (R8/shrink) — BUILD
SUCCESSFUL, APK **2 989 КБ**; frontend `typecheck:all`/`lint` — 0 ошибок. **Остаётся прогон на `RF8N90KMN9J`**
(включить флаг → `adb shell settings get global stay_on_while_plugged_in` = `7`; выключить → `0`).
План — `memory-bank/plan-screen-on.md`.


**`appPermissions`: рассинхрон словарей панель↔клиент — ✅ исправлено (2026-12-10).**
Панель хранит `auto_all|auto_ask_location|auto_deny_location|ask_user`, клиент понимает
`asklocation|denylocation|askall` (`null` = «выдать всё»); значение шло «как есть» → стратегия всегда
вырождалась в «выдать всё». Фикс: `com.qmdm.util.AppPermissionStrategy` + встраивание в `ServerConfigMapper`
(+7 тестов; backend 633/633; `typecheck:all`/`eslint` — 0). Контракт — `03-api-contracts.md` §4.3.
**✅ Выкачено на прод (2026-12-10):** `qmdm-backend` пересобран (**healthy**), прод-исходники дополнены (`AppPermissionStrategy` + `ServerConfigMapper`); сквозная проверка по проводу: `ask_user` → `"appPermissions":"askall"` (конфигурация возвращена в исходное).
**Split-пакеты APKS/XAPK/APKM — ✅ реализовано, выкачено и проверено (2026-12-10).** Панель принимает `.apk/.apks/.xapk/.apkm`;
backend разбирает контейнер (метаданные и signature checksum — из base-APK; Zip-Slip-фильтр + лимиты ZIP-бомбы),
`upload-apk-info` расширен аддитивно (`bundle/splitCount/archType`); клиент ставит base+splits **одной** сессией
`PackageInstaller` (`util/SplitApkUtils` + чистая `util/SplitApkPolicy`, base → `base.apk`), `XapkUtils` удалён
(попутно закрыт Zip Slip). Тесты: backend 12/12, клиент 9/9 (+lint/assemble), панель `typecheck:all`/`eslint` — 0.
**Пилот `RF8N90KMN9J`** (реальный split-набор `com.google.android.tts`, 4 части, собранные с устройства; три контейнера —
эвристика / `meta.sai_v2.json`+обфускация / `.xapk`): каждый → `Installing split package … (4 parts)` →
`Installation session committed` → `App installed successfully`; система: `onPackageReplaced`, `lastUpdateTime` обновлён;
**0 FATAL**; стенд убран. План — `memory-bank/plan-apk-bundles.md`.
**Root-детект + провенанс сборки — ✅ реализовано, выкачено и проверено (2026-12-11).** Клиент: `util/RootPolicy`
(локальные признаки: `su`/Magisk/пакеты root/`test-keys`/не-`user` сборка) → `DeviceSecurityReport.rooted`
→ `devices.security_rooted` (**V45**) → compliance **`DEVICE_ROOTED`** без выключателя; **Play Integrity
не используем** (нет GMS). Провенанс: `BuildConfig.GIT_COMMIT` (`git describe --always --dirty`) →
`DeviceInfo.gitCommit` → карточка устройства (в APK — `681f3ac5d64b`). Панель: бейдж «ROOT» + расшифровки
G9/V43-кодов (ранее показывались кодами). Тесты: backend `+3` compliance + страж схемы; клиент `RootPolicyTest` (7).
**Пилот нашёл реальный root на стенде:** `RF8N90KMN9J` — Magisk v31.1, `su` в `/system_ext/bin` →
`security_rooted=true` в БД (детект верен, положительный путь проверен на устройстве; путь `/system_ext/bin/su`
добавлен в список). Проверка правила на прод-БД: при временно включённой политике —
**`compliance_status=VIOLATION, compliance_violations=DEVICE_ROOTED`** (флаг возвращён в `false`);
финальный APK — чистый провенанс **`9722ed2f3228`**. План — `plan-root-provenance.md`.

**№46 — лицензионные уведомления в APK: РЕШЕНО владельцем (2026-12-11) — принятый риск.**
Бренд продукта — Qurity-only; в UI приложения и панели упоминаний upstream **нет** (проверено 2026-12-11:
только шапки-комментарии в исходниках). У upstream `hmdm-android` есть файл `NOTICE` (Apache-2.0 §4(d)),
vendored `org.eclipse.paho.**` — под **EPL-1.0/EDL-1.0** (чужая лицензия). **Решение:** уведомления
Apache/Headwind в APK **не упаковываются**, сборка **не меняется**; шапки исходников, `NOTICE`, `LICENSE`,
`FORK-NOTES.md` **сохраняются** (запись происхождения — удалять нельзя: это ухудшило бы позицию).
Невыполняемые обязательства (§4(a), §4(d), EPL §3), снижение последствий и **триггеры обязательного
пересмотра** (тендер с юрпроверкой, передача исходников наружу, претензия, апп-сторы, замена MQTT-стека) —
`memory-bank/adr-012-license-notices-accepted-risk.md`; правило — `01-android-client.md` §1.6.5 + чек-лист §4.
EPL-ось (Paho/IBM) **закрыта отдельно**: Paho двойного лицензирования (EPL-1.0 **и** EDL-1.0),
распространяем **по EDL-1.0 (BSD-3-Clause)** — см. №47.

**№47 — MQTT-стек (Eclipse Paho): лицензионный вопрос ЗАКРЫТ выбором EDL-1.0 (2026-12-11).**
Проверка артефактов изменила картину: Paho (jar `mqttv3` в клиенте и на backend) несёт **двойную
лицензию EPL-1.0/EDL-1.0**, а **EDL-1.0 = BSD-3-Clause** (SPDX `BSD-3-Clause`) — совместима с закрытой
коммерческой поставкой и **не требует** раскрытия нашего кода. **Решение:** выбрать EDL-1.0 и поставить
минимальные **невидимые** уведомления (обязательство EDL §2 для бинарника). Сделано: клиент —
`app/src/main/assets/licenses/` (`EDL-1.0.txt`, `paho-about.html`, `THIRD-PARTY-MQTT.txt`); backend —
`src/main/resources/licenses/` + образ `/app/licenses/` (Dockerfile). Проверено: файлы присутствуют
в собранном APK (`assets/licenses/*`) и в `qmdm-backend.jar` (`BOOT-INF/classes/licenses/*`).
Разбор и оценка замены стека (трек B: свой MQTT-клиент поверх OkHttp `wss`, листенер 9001 уже есть;
оценка 2–4 недели, бэклог с триггерами) — `memory-bank/plan-mqtt-stack.md`, решение — `adr-013-mqtt-license-edl.md`,
правило — `01-android-client.md` §1.6.6. **Полярность проверок:** Paho-уведомления в APK — обязательны
(дефект при отсутствии), Apache/Headwind — по ADR-012 не упаковываются.
**Побочная находка (отдельное решение, №47.1):** `app/build.gradle` → `packagingOptions` глобально
вырезает `META-INF/LICENSE|NOTICE` у **всех** зависимостей (в т.ч. Jackson/Apache-2.0) — см. §7 плана.

**№48 — Baseline Profile для холодного старта киоска — внедрён (2026-12-11, P2).** Профиль
`app/src/main/baseline-prof.txt` (**17 классов / 499 методов**: путь `MainActivity.onCreate` →
логгер/БД → сертификаты → воркеры → `ConfigUpdater`) + **генератор** `tools/gen_baseline_profile.ps1`
(сигнатуры берутся `javap` — неверная сигнатура профиля молча НЕ срабатывает) + явная зависимость
`androidx.profileinstaller:profileinstaller:1.3.0`. Формат сверен с **первоисточником**
(`com.android.tools.profgen` внутри AGP): флаги `H`/`S`/`P`; **класс-правило — без флагов** (иначе
падение сборки); комментарии `#` разрешены. **Проверено сквозным образом:** задача
`:app:mergeMasterReleaseArtProfile` → слитый профиль (**1949 строк = 515 наших + 1434 библиотечных**) →
R8-remap (в бинарном профиле наши методы уже обфусцированы: `b3.h.G(kz.qurity…ServerConfig)`) →
APK `assets/dexopt/baseline.prof` **1310 → 1440 б** → устройство: `Dexopt state: [status=speed-profile]`,
`ref/primary.prof` = **7582 б** → `profman --dump-only --dump-classes-and-methods`: **1852 строки с `kz.qurity`**
в установленном профиле. **Замер на `RF8N90KMN9J`** (методика по маркерам лога, т.к. `am start -W`
в lock task холодный старт не измеряет): `proc→activity` **124 → 133 мс**, `proc→config` **527 → 544 мс**
(n=3) — **в пределах шума**: измеримого ускорения не получено (стартовый путь уже дешёвый; заметная часть
времени — framework/IO, а библиотечный профиль применялся и раньше). Заявление об ускорении требует
macrobenchmark — этап 2 бэклога (`plan-baseline-profile.md` §8).
Правило эксплуатации — `01-android-client.md` §1.7; замер — `tools/coldstart_measure.ps1`.

**№49 — TOTP/step-up для входа в админ-панель клиента (RFC 6238) — этап 1 реализован (2026-12-11).**

**Реализация 2026-12-11 (согласованные пункты бэклога):** (1) **§7.3.1** — код восстановления стал **цифровым** (10 знаков; нормализация не сужена, поэтому ранее выданные буквенные коды продолжают совпадать по сохранённому хешу), поля ввода TOTP/кода восстановления переведены на `inputType="number"` + `maxLength=10` (на киосках буквы в поле не вводились). (2) **Этап 1.5** — панельный kill-switch `adminTotpAllowed` реализован во всех четырёх слоях (миграция V46 + backend + панель + клиент), спецификация — `plan-totp-killswitch.md`; тесты `ConfigurationAdminTotpSchemaTest`, `MapperSupportAdminTotpTest`, `ServerConfigAdminTotpTest`; Contract Guard пройден (`api-surface.txt` без диффа). (3) **Этап 2** — принят `adr-016-panel-totp-2fa.md` (2FA входа в веб-панель), реализация — следующая задача. **Проверки:** backend test — BUILD SUCCESSFUL; клиент test + lint + assembleRelease — BUILD SUCCESSFUL (APK установлен на `RF8N90KMN9J`); панель typecheck:all + lint + build — успешно. **Выкатка на прод выполнена 2026-12-11** (`qmdm@10.79.1.182:/home/qmdm/QMDM`, docker без sudo; STAMP `20261211_173022`, safety-теги `pre_totp_*`, бэкап файлов; `docker compose build backend frontend` → `up -d --no-deps backend frontend`; **Flyway 45 → 46**, `Up (healthy)`, `Started QmdmApplication in 16.9 s`, панель `200`, анонимный `/api/**` → **`401`**), и **прогон на устройстве пройден** (автоматизированно adb + `uiautomator`): включение второго фактора кодом, вычисленным из Base32-секрета диалога → `Admin TOTP: enabled (SHA256, KEYSTORE_HMAC)`; код восстановления — **10 цифр** ✔; ввод кода восстановления → `Admin TOTP: disabled` + удаление ключа Keystore (`In delete_key … qmdm_admin_totp_hmac_v1`); kill-switch сквозным путём (`admin_totp_allowed=false` для конфигурации `test_geozone` → контур устройства отдаёт `"adminTotpAllowed":false` → `Admin TOTP: disabled by server flag`), флаг возвращён в `true`, второй фактор **не** включается (R2). Детали — `plan-totp-killswitch.md` §9, `activeContext.md` §0.0.143.

**Подтверждено владельцем на устройстве (2026-12-11, реальный аутентификатор Aegis):** включение второго фактора через панель с кодом из приложения (лог `Admin TOTP: enabled (SHA256, KEYSTORE_HMAC)`) и отключение через панель (лог `Admin TOTP: disabled`). **Остались непрогнанными** (следов в логе нет): вход из киоска по коду из приложения (`TOTP accepted (lock screen)`) и код восстановления (`disabled by recovery code (lock screen)`) — ручной прогон либо переход на цифровой код восстановления (план §7.3).


**№49-бис — решения владельца (2026-12-11): согласованы все три пункта бэклога и приняты в реализацию.** (1) Этап 1.5 — панельный kill-switch dminTotpAllowed (миграция V46, контракт устройства, панель, клиент): спецификация plan-totp-killswitch.md. (2) Этап 2 — 2FA входа в веб-панель (ADR-016 + спецификация): секрет — личный фактор пользователя, требуется решение о хранении. (3) §7.3.1 — цифровой код восстановления (10 цифр). Порядок работ: §7.3.1 → 1.5 → этап 2.

**Этап 2 (2FA веб-панели) — РЕАЛИЗОВАН И ВЫКАЧЕН (2026-12-11, шаги 1–5 спецификации).**

Что сделано по коду: миграция **V47** (`users.totp_*`, таблица `totp_challenges`); `util/TotpPolicy` (RFC 6238, **те же векторы, что у клиента**), `security/TotpSecretCipher` (AES-256-GCM, `QMDM_TOTP_ENC_KEY`, fail-closed), `service/totp/TotpChallengeService` (TTL LOGIN 5 мин / SETUP 10 мин, 5 попыток, одноразовость, в БД только SHA-256), `service/totp/TotpService` (привязка/подтверждение/8 кодов восстановления `XXXX-XXXX`/replay-guard/replay-одноразовость/сброс); контур API **A1′/A4–A11** (`/api/auth/login/totp`, `/api/auth/totp/**`, `/api/admin/users/{id}/totp/reset`), `@PreAuthorize("isAuthenticated()")` на 4 эндпоинтах (контур `/api/auth/**` публичный — закрыто явно); панель: типы, `api/auth.ts`, `AuthContext` (union-исход входа, challenge в памяти), второй шаг на `/login`, изолированный `/totp-setup` (QR → код → коды восстановления → чекбокс → сессия), «Профиль и безопасность» (`/profile`) с перепривязкой/перевыпуском/отключением (для ADMIN — без отключения), бейдж «2FA вкл/выкл» в списке пользователей; `docker-compose.yml`/`.env.example` — переменная `QMDM_TOTP_ENC_KEY`.

Проверки: backend `gradlew test` — **668 тестов, 0 падений** (в т.ч. `TotpPolicyTest` — векторы RFC 6238 SHA-1/SHA-256, `TotpSecretCipherTest` — fail-closed/round-trip/подмена тега, `TotpChallengeSchemaTest` — соответствие V47 сущностям; Contract Guard — снимок перегенерён, дифф **только добавления**); панель `typecheck:all` + `lint` + `build` — без ошибок.

**Закрыто 2026-12-11:** кнопка **«Снять 2FA»** в списке пользователей (модалка + аудит `AUTH_TOTP_RESET`, коммит `75d8666`) и **прогон владельцем**: панельный 2FA `admin` включён (аудит `AUTH_TOTP_SETUP` + `AUTH_TOTP_OK`), коды восстановления сохранены; вход из киоска по коду подтверждён (хранилище TOTP на устройстве — 385 байт). Открытым остаётся только информационный пункт §7.3 клиента (показ статуса TOTP в карточке устройства). **`QMDM_TOTP_ENC_KEY` установлен на боевом контуре 2026-12-11** (сгенерирован на сервере, 32 байта, добавлен в `.env` идемпотентно, backend перезапущен; значение не выводилось, сверка по хешам; копии с правами `600`: `QMDM/.totp_enc_key` и `pantotp_backup_20261211_222712/totp_enc_key.txt` — хранить вместе с бэкапом БД). Дальше — прогон владельцем с реальным Aegis (вход ADMIN → QR → 8 кодов восстановления → вход по коду и по коду восстановления). **Выполнено 2026-12-11:** аудит `AUTH_TOTP_SETUP` + два `AUTH_TOTP_OK` (панельный 2FA `admin` включён, коды сохранены владельцем); вход из киоска по коду подтверждён (хранилище TOTP на устройстве — 385 байт). Кнопка «Снять 2FA» выкачена в списке пользователей (коммит `75d8666`).

**Инцидент выкатки (2026-12-11, найден и закрыт в тот же вечер):** backend ушёл в цикл перезапуска —
`Schema-validation: wrong column type encountered in column [token_hash] in table [totp_challenges]; found [bpchar (Types#CHAR)], but expecting [varchar (Types#VARCHAR)]` (в V47 колонка объявлена `CHAR(64)`, сущность `String` → `varchar`). **Откат** выполнен немедленно (`docker tag qmdm-backend:pre_pantotp_20261211_222712 qmdm-backend:latest` → `up -d --no-deps backend frontend`; прод `healthy`, `restarts=0`, панель `200`), затем исправление **отдельной миграцией V48** (`ALTER COLUMN token_hash TYPE VARCHAR(64)`) + `@Column(length = 64)` в сущности + тест-страж `TotpChallengeSchemaTest.tokenHashIsVarchar`; повторная выкатка: **Flyway 48**, `Started QmdmApplication in 17.4 s`, `restarts=0`, панель `200`, анонимный `/api/**` → `401`, `POST /api/auth/totp/setup` (чужой токен) → `410`, `GET /api/auth/totp/status` анонимно → **`403`** (попутно закрыт дефект: отказ `@PreAuthorize` на путях `permitAll` отдавал `400` — добавлен `@ExceptionHandler(AccessDeniedException.class)` → `403` + тест). Урок — `.clinerules/02-server-backend.md` §6a.2.8 (страж обязан проверять и типы колонок).

**Этап 2 (2FA веб-панели) — решения владельца приняты и спецификация готова (2026-12-11).** Источник — `temp/решение.txt`, зафиксировано в `adr-016-panel-totp-2fa.md` §6; спецификация — **`plan-panel-totp-2fa.md`** (требования R1–R14, изменения по слоям, контракты A1′/A4–A11, матрица трассируемости, план выкатки и откат, оценка 2–3 дня). Ключевое: (а) 2FA **обязательна для `ROLE_ADMIN`**, для `OPERATOR`/`VIEWER` — добровольно; для ADMIN кнопка «Отключить 2FA» недоступна (только перепривязка/смена секрета); (б) календарной отсечки нет — принудительный онбординг при следующем входе (`TOTP_SETUP_REQUIRED` + `setupToken` TTL 10 мин); (в) печатной вёрстки нет — моноширинный блок + «Скопировать все»/«Скачать .txt» (8 кодов по 8 цифр `XXXX-XXXX`, файл формируется в браузере). Новое в проекте: серверных `Base32/TOTP/AES` **нет** — добавляются `util/TotpPolicy` (векторы RFC 6238 те же, что у клиента), `security/TotpSecretCipher` (AES-256-GCM, `QMDM_TOTP_ENC_KEY`, fail-closed), `service/totp/*`, миграция **V47** (`users.totp_*`, `totp_challenges`).

Чистая логика `util/TotpPolicy` (Base32 RFC 4648, динамическая усечка HOTP, окно ±1 шаг, replay-guard,
`otpauth`-URI, код восстановления) + `helper/AdminTotpStore` (секрет: **неэкспортируемый HMAC-ключ
Keystore** для SHA-256, AES/GCM-фолбэк; DE-хранилище; fail-closed) + `helper/AdminTotpManager` (общий
с паролем счётчик попыток, replay, enable/disable/recovery) + UI: `LockActivity` — второй шаг после
верного пароля; `AdminActivity` — «Двухфакторная защита (TOTP)» (QR + подтверждение кодом + одноразовый
код восстановления; отключение по коду TOTP/восстановления). Алгоритм по умолчанию **SHA-256**,
SHA-1 — опция совместимости (обоснование: только SHA-256 допускает аппаратный Keystore-HMAC).
Все диалоги секретов — **FLAG_SECURE** (иначе QR/код снимались бы скриншотом и нашей G10/`REMOTE_SCREENSHOT`).
**Проверено:** `TotpPolicyTest` — **16 JVM-тестов по векторам RFC 6238** (SHA-1 и SHA-256), 0 падений;
независимая реализация на PowerShell на тех же векторах — совпала полностью; `:app:testMasterReleaseUnitTest`
+ `:app:lintMasterRelease` + `:app:assembleMasterRelease` — **BUILD SUCCESSFUL**; release-APK (**2.98 МБ**)
установлен на `RF8N90KMN9J`: приложение работает, **Device Owner цел** (`DeviceOwner,Affiliated`),
TOTP-хранилище не создавалось (функция **инертна по умолчанию** — существующий путь пароля не изменён).
**Остаток (обязательный шаг перед заявлением о работоспособности UI):** ~~интерактивный прогон~~ —
**ВЫПОЛНЕНО 2026-12-11** (пароль получен от владельца): включение через админ-панель (QR + Base32 +
подтверждение кодом из независимой реализации) → `Admin TOTP: enabled (SHA256, **KEYSTORE_HMAC**)`
(аппаратный Keystore-HMAC подтверждён: секрет хранится неэкспортируемым ключом); выход из киоска:
пароль → **диалог TOTP** (с подсказкой времени устройства) → неверный код → ошибка + `Admin TOTP rejected`.
**Прогон нашёл три реальных дефекта — все исправлены (третий нашёлся вторым прогоном: поле ввода имело `inputType="number"`, поэтому буквенный код восстановления в него не вводился — исправлено на `textCapCharacters`+`digits`):** (1) **единицы времени** — UI передавал
миллисекунды в API, ожидающее секунды RFC-6238 (шаг ×1000, корректный код отвергался); JVM-тесты этого
не видели → добавлен `TotpPolicy.secondsOfMillis` + регрессионные тесты; (2) **код восстановления не
действовал на экране блокировки** — при утере телефона вход был невозможен → теперь `LockActivity`
принимает код восстановления и снимает второй фактор. Остаточное ограничение:
`FLAG_SECURE` не защищает от чтения дерева доступности (платформенное свойство; секрет можно скрывать
до «показать» — бэклог). Детали — `adr-015-totp-stepup.md` §8.

**№48.1 — этап 2а Baseline Profile: статистический A/B при N = 30 (2026-12-11).** Решение —
`adr-014-baseline-profile-stage2.md`, спецификация — `plan-baseline-profile-stage2.md`, статистика —
`tools/ab_compare.ps1`. Метод: два APK, отличающиеся **только** `assets/dexopt/baseline.prof` (before —
1310 б, библиотечный; after — 1440 б, наш профиль), по 30 холодных стартов киоска каждым (kill под root →
явный `am start` → маркеры лога), сравнение медиан с 95 % ДИ по порядковым статистикам.
**Результат:** первичное сравнение «before (ранний) → after» дало `proc→config` 518 → 489 мс и
`proc→flow` 2034 → 1882 мс, **однако контроль дрейфа опроверг этот вывод**: тот же «before»-APK,
переизмеренный позже, дал 500 мс по `config` (Δ −18 мс к самому себе), а сравнение **соседних по
времени** блоков «before(поздний) vs after» — Δ −3 мс (`activity`) и −11 мс (`config`) при
**перекрывающихся 95 % ДИ**. **Итог: подтверждённого влияния Baseline Profile на холодный старт
киоска нет**; `proc→frame` не сравнимо (n=5 против 30 — разное состояние экрана). Полные таблицы —
`plan-baseline-profile.md` §7.2–7.3.
**Этап 2b** (профиль по трассам через макробенчмарк) в этой итерации **не внедряется**: требует
введения Kotlin и вывода пилота из kiosk-режима; триггеры и порядок спайка — ADR-014 §4, §6.
**Выкачено на прод `10.79.1.182` и проверено 2026-12-11:** `docker compose build backend` → `build_rc=0`,
контейнер `qmdm-backend` **healthy**; в образе `/app/licenses/` — три файла, в `app.jar` — 4 записи `licenses`,
`/actuator/health` → **UP** (db/diskSpace UP), `/api/devices` → **401**; safety-тег
`qmdm-backend:pre_mqttlic_20261211_093657`. APK (2.93 МБ, `assets/licenses/*` внутри) установлен на
`RF8N90KMN9J`: `Serial number: RF8N90KMN9J`, `Logs are uploaded`, `SendDeviceInfo: … HTTP 200`,
MQTT `Sending MQTT Ping` → `Ping success` (push-канал жив, регрессий нет).
⚠️ По ходу проверки выявлен **ложный контур**: часть скриптов в `temp/*` ведёт на **списанный**
прежний контур (прод там не обслуживается) — туда изменения были внесены по ошибке и **откачены**
из бэкапа; актуальный адрес и порядок выкатки зафиксированы в `techContext.md` §3.1a.
**Техдолг/факт:** камера/микрофон (и геолокация) — «сенсорные» разрешения Android 12+; DO выдаёт их только при
`canAdminGrantSensorsPermissions=true`, которое задаётся **на provisioning** (не в конфигурации). На `RF8N90KMN9J`
флаг `false` → нужен factory reset + пере-провижининг (решение владельца). Разово конкретному приложению:
`adb shell pm grant <pkg> android.permission.CAMERA` (и `RECORD_AUDIO`).


**Выкатка «дизайна по умолчанию» (V44 + панель) — ✅ выкачено и проверено (2026-12-10).** Фон по умолчанию `#000000`, текст `#ffffff`.
**Ошибка выкатки (найдена и исправлена):** V44 обращалась к колонке `usedefaultdesign` (имя Java-поля) вместо фактической `use_default_design_settings`
(`Configuration.java` → `@Column`) → Flyway упал (`column "usedefaultdesign" does not exist`), backend ушёл в crash-loop → **откат** на образ
`pre_design_20261210_143310`, правка миграции (репозиторий + stage + `manifest.txt` + план), повторная выкатка. Итог: `flyway v44 success=t`,
`legacy_left=0`, `new_default=3`, `Managed Launcher` `#FFFFFF/#000000 → #000000/#ffffff`, панель чанк md5 `527ea9ca3783430ebea6b0e2fa75a257`
= локальной сборке, backend `healthy`, `/api/**` 401. Устройство `RF8N90KMN9J`: сервер отдаёт `#000000/#ffffff`, лаунчер — белый текст;
сплошной фон визуально перекрыт **системными обоями** (`MainActivity.loadSystemWallpaper`, прежнее поведение Headwind — не дефект). Разбор — в начале `activeContext.md`.

**Документация (2026-12-08):** появилась первая памятка по плагинному API — `docs/plugin-api-and-app-settings.md`
(API `IMdmApi`/`lib`, «Настройки приложений» `<packageId>.<имя>`, условия работы, ограничения, примеры,
проверка на устройстве). Раньше описания SDK в репозитории не было вообще. Ссылка — в
`.clinerules/01-android-client.md` §1.6.3. Факты проверены по коду; открытый техдолг, зафиксированный
в памятке: `commitAppPreferences` — заглушка (обратной записи на сервер нет), в панели нет поля `readOnly`.


**UI «Безопасность и доступ» — 4-я итерация (2026-12-08): три переноса по просьбе владельца.** «Ориентация»
из «Оформления» → в «Экран и звук»; карточка «Разрешения и Push» (без поля разрешений) → во вкладку «Сеть
и связь» рядом с «Модули связи»; поле «Разрешения для других приложений» → в строку поиска «Приложения
конфигурации» (`<label htmlFor>` + `<select id>`, фокус через `focus-within`). Каждый контрол остался
ровно один, поля/контракт не менялись. Выкачено (тег `qmdm-frontend:pre_layout2_20261208_212433`, чанк
`ConfigurationForm-BqYSgfK5.js` md5 `d6d7ceb4bf3de44baaedef2abee488c7` = локальной сборке, HTTP 200).
**Правило на будущее (найдено в этой итерации):** не редактировать исходники, пока идёт `npm run build`
(файл залочен — запись молча не применяется, ломая TS-парсер); перед пересборкой сверять хвост файла и
`git diff`. Размещение блоков проверять не только маркерами, но и **порядком** строк в чанке.


**UI «Безопасность и доступ» — 3-я итерация (2026-12-08).** В «Ограничения устройства (Android)» из
примечания убран фрагмент про «разделение Блокировки USB диска»; в `CertificateSelector.tsx` удалена
дублирующая карточный заголовок надпись (легенда) — попутно найдено, что в preflight Tailwind нет правил
для `fieldset`, поэтому UA-рамка/отступы/`min-width: min-content` рисовали «вторую рамку» вокруг списка:
теперь `border-0 p-0 m-0 min-w-0` + `<legend className="sr-only">` (группа сохраняет имя для скринридера).
Поля/значения не менялись. Сборка ✅, выкачено (тег `qmdm-frontend:pre_caremove_20261208_203707`,
md5 чанка совпал, маркеры проверены, HTTP 200).


**UI «Безопасность и доступ» — 2-я итерация (2026-12-08).** Из подблока «Блокировка экрана» удалено длинное
пояснение (остались `legend` + «Тайм-аут блокировки экрана (сек)» и «Управление таймаутом экрана»);
«Требовать шифрование хранилища» перенесён в «Соответствие политике» (группа требований, без подсказки).
Поля/значения не менялись. Сборка ✅, выкачено (тег `qmdm-frontend:pre_encmove_20261208_202142`,
md5 чанка совпал, маркеры проверены, HTTP 200).


**UI: финальная раскладка «Безопасности и доступа» (2026-12-08, изменено после группировки).** «Требовать
шифрование хранилища» перенесён в «Защита устройства и доступ»; «Тайм-аут блокировки экрана (сек)» и
«Управление таймаутом экрана» (+«Таймаут экрана (с)») — в карточку «Пароль и блокировка экрана» отдельным
подблоком `<fieldset><legend>Блокировка экрана</legend>` с пояснением; промежуточная карточка `sec-lock`
и её чип удалены (снова 8 якорей). Поля/значения не менялись. Сборка ✅, выкачено (тег
`qmdm-frontend:pre_movelock_20261208_200233`, md5 чанка совпал, маркеры в бандле проверены, HTTP 200).


**UI: группировка таймаутов блокировки и экрана (2026-12-08).** Разобрано, что «Тайм-аут блокировки экрана (сек)»
(`keyguardTimeoutSecs` → `setMaximumTimeToLock`, политика DPM) и «Управление таймаутом экрана»
(`manageTimeout`/`timeout` → `DISALLOW_CONFIG_SCREEN_TIMEOUT` + `SCREEN_OFF_TIMEOUT`, системная настройка, с Android 9) —
**разные настройки**, но про одно и то же поведение. По решению владельца оба контрола сгруппированы в новой
карточке **«Блокировка экрана»** (`sec-lock`, вкладка «Безопасность и доступ», сразу после «Пароль и блокировка
экрана», + чип навигации) с пояснением «два механизма, что сработает при обеих»; в «Экран и звук» оставлена
кросс-ссылка. Значения и контракт не менялись. Сборка ✅, выкачено (тег `qmdm-frontend:pre_lockgroup_20261208_173224`,
md5 чанка совпал с локальной сборкой, маркеры в бандле проверены, HTTP 200).


**UI: выравнивание карточек конфигурации по высоте (2026-12-08):** `FormCard` (form-карточки страницы
«Редактирование конфигурации») оборачивал `<Card>` в `<section>`; ячейка сетки растягивалась, а вложенный
блок — нет, из-за чего карточки в строке были разной высоты. Исправлено `h-full` на `<Card>` (одна строка,
все 21 карточка формы). Гайды `modern-web-guidance`: `css-layout` §3 (карточка сама должна заполнять ячейку)
и `card` §«Align cards in a grid». Сборка ✅, выкачено на прод (тег отката `qmdm-frontend:pre_cardalign_20261208_162013`,
md5 чанка совпал с локальной сборкой). Аналогичных мест в проекте не найдено (0).


**Скилл `tech-spec-writer` ред. 2 — ГОСТ 19/34 (2026-12-08):** скилл адаптирован под выпуск документации
по ГОСТ: ТЗ на АС (34.602), ПМИ (19.301), руководства (19.505/РД), описания ПО/ИО/постановки задачи
(РД 50-34.698-90), пояснительная записка; инженерная спецификация (контракты, DDL, типы, воркеры, тесты,
выкатка) — обязательное Приложение А. Добавлены справочники `references/gost-34-as.md`,
`references/gost-19-espd.md`, `references/mapping-qurity-mdm.md` (шаблоны разделов + карта «раздел ГОСТ ↔
артефакт проекта» + трассируемость). ГОСТ-документы — в `docs/gost/<система>/`, ведомость — `docs/gost/README.md`.
Правило честности: неподтверждённые редакции/формулировки помечать `[сверить с действующей редакцией]`
(источники в сети были недоступны — docs.cntd.ru и поисковики заблокированы). Подключено в
`00-project-rules.md` §3 п.6 и §4.


**Скилл `tech-spec-writer` (2026-12-08):** установлен (`npx skills add … --yes`) и **адаптирован под проект** —
описывает генерацию Tech Spec/RFC/плана фичи именно для Qurity MDM (два контура API, Flyway `V<N>`, явные
`@Column` + тест-страж схемы, зона `Asia/Almaty`, JSONB-правила, Java-8-клиент с `WorkManager`/`BackgroundRunner`/
R8, Contract Guard `api-surface.txt`, ретеншен, `app_settings`, обязательный прогон на `RF8N90KMN9J`) и сам
указывает, куда класть результат (`memory-bank/plan-<slug>.md`, `adr-<NNN>`, реестр контрактов).
Файлы: `.agents/skills/tech-spec-writer/SKILL.md` + `ORIGINAL.md` (исходник), `skills-lock.json`
(`sourceType: local`, `adaptedFor: qurity-mdm`). Подключён в `00-project-rules.md` §3 п.6 и §4,
`05-memory-bank.md` §5. **`skills update` для него не применять** (затрёт адаптацию — источник не является
валидным skill-каталогом).


**Исправление 4 дефектов настроек конфигурации (2026-12-08)** — по итогам аудита выше, выкачено и проверено:

| Дефект | Что сделано |
|---|---|
| №1 `scheduleAppUpdate` | backend: убран `@Mapping(target="scheduleAppUpdate", constant="false")` → флаг транслируется из конфигурации; клиент: в `ServerConfig` добавлено поле `scheduleAppUpdate`, `ConfigUpdater.checkAppUpdateTimeRestriction` начинается с `if (!Boolean.TRUE.equals(config.getScheduleAppUpdate())) return true;` — расписание включается **только** тумблером, а не наличием окна |
| №2 `vpnAlwaysOn` | `SecurityPolicyManager.applyVpnPolicy`: флаг читается; при `vpnAlwaysOn=false` (и `vpnLockdown=false`) вызывается `setAlwaysOnVpnPackage(admin, null, false)` — политика не навязывается; `vpnLockdown=true` без always-on трактуется как always-on (иначе весь трафик блокируется) + WARN |
| №3 `configureViaMobile` | убран из панели (`ConfigurationForm.tsx`, `types/index.ts`): поля нет ни в `ConfigurationRequest`, ни в entity — значение молча терялось; тумблер был «пустышкой» |
| №4 `systemUpdateType=«По умолчанию»` | `Utils.setSystemUpdatePolicy`: явный `case SYSTEM_UPDATE_DEFAULT` (`newPolicy = null` — Android очищает политику) + идемпотентность; `applyEarlyNonInteractivePolicies` больше **не пропускает** DEFAULT (был `!= SYSTEM_UPDATE_DEFAULT` в условии) |

**Тест-страж обновлён:** `DeviceMappersTest.defaultsForIconSizeAndUpdateType` проверял старый контракт (`assertFalse(sc.getScheduleAppUpdate())`) — теперь проверяет трансляцию (`null → null`, `true → true`).

**Сборки:** frontend `typecheck:all`/`lint`/`build` ✅; backend `test` ✅ (одно падение теста-стража исправлено); Android `testMasterReleaseUnitTest` **208/0**, `lintMasterRelease` 32 warnings, `assembleMasterRelease` ✅.

**Выкачено:** backend (`ServerConfigMapper` + тест) — бэкап `becfgfix_backup_20261208_140911`, тег `qmdm-backend:pre_cfgfix_20261208_140941`, контейнер `healthy`; frontend (`ConfigurationForm.tsx`, `types/index.ts`) — бэкап `fecfgfix_backup_20261208_140919`, чанк `ConfigurationForm-Ch5sj4yP.js` байт-в-байт = локальной сборке, **«Настраивать через мобильную сеть» в бандле = 0**; APK установлен на `RF8N90KMN9J`.

**Проверено живьём:**
- №1: `GET /rest/…/configuration/test3` (JSON, который видит устройство) → `"scheduleAppUpdate": true` (было принудительно `false`); при снятом тумблере → `false`.
- №2: `vpnAlwaysOn=false` → лог `Always-on VPN disabled by configuration (vpnAlwaysOn=false): pkg=com.example.vpn`; `vpnAlwaysOn=true` → другой путь (`VPN policy set, but package is not installed…`).
- №4: после возврата «По умолчанию» строки `System Update Policy` в `dumpsys device_policy` **нет** (политика снята; до фикса оставалась `type: 1`).

**Состояние:** конфигурация «test» — нейтральная (расписание/VPN выключены, `system_update_type=0`, `keepalive_time=300`, скриншоты разрешены); устройство синхронизировано, логи/локации идут, `0 FATAL`.


**Аудит «все ли настройки конфигурации работают» (2026-12-08):** проверено 3 механически (поля формы →
`ConfigurationRequest` → entity → `ServerConfigMapper` → hmdm `ServerConfig` → Android `ServerConfig` → вызовы
геттеров) + **живой прогон 16 настроек на `RF8N90KMN9J`**. Итог: **работает всё, кроме 4 настроек**:

1. **`scheduleAppUpdate`** («Обновлять приложения по расписанию») — тумблер в панели, но mapper жёстко ставит
   `constant = "false"`, а в клиенте такого поля **нет вовсе**: расписание на устройстве включается/выключается
   **самим окном** `appUpdateFrom/To` (`ConfigUpdater.checkAppUpdateTimeRestriction`). Следствие: снятие тумблера
   расписание **не отключает**, если окно в БД осталось заполненным (поля лишь скрываются в UI).
2. **`vpnAlwaysOn`** («VPN всегда включён») — клиент **не читает** флаг: `applyVpnPolicy` ставит always-on всегда,
   когда `vpnEnabled && vpnPackage` (lockdown — из `vpnLockdown`). Снятая галочка ни на что не влияет.
3. **`configureViaMobile`** («Настраивать через мобильную сеть») — поля **нет ни в `ConfigurationRequest`, ни в
   entity**: значение молча теряется (`FAIL_ON_UNKNOWN_PROPERTIES=false`) — тумблер-пустышка.
4. **`systemUpdateType = «По умолчанию»`** — `Utils:1318` пропускает `SYSTEM_UPDATE_DEFAULT` и **не сбрасывает**
   ранее заданную политику (проверено: после возврата «По умолчанию» в `dumpsys` осталась `type: 1` = INSTANT).
   Лечится вызовом `setSystemUpdatePolicy(admin, null)` (Android очищает политику по `null`).

**Дремлющие поля контракта устройства** (нет пары в клиенте и нет в панели — наследие HMDM): `displayStatus`,
`downloadUpdates`, `kioskScreenOn` (0 упоминаний в клиенте).

**Подтверждено рабочим (живьём):** `brightness=100`/`autoBrightness=false` → `screen_brightness=100`,
`screen_brightness_mode=0`; `manageTimeout/timeout=120` → `screen_off_timeout=120000`; `manageVolume/volume=60`
→ `setStreamVolume(STREAM_MUSIC index:9 из 15)`; `timeZone` → `persist.sys.timezone=Asia/Almaty`;
`bluetooth=false` → `global bluetooth_on=0`; `systemUpdateType=1` → `type: 1`; `disableScreenshots=true` →
`Screen capture disabled: {0=true}`; `lockStatusBar=true` → окна-оверлеи лаунчера (`SYSTEM_ALERT_WINDOW`);
`keepaliveTime=240` → `MQTT connect: keepalive=240`; `pushOptions=mqttAlarm`; `gpsOnly=true`,
`locationIntervalSec=30`, `locationMinDistanceM=10` → `Request location updates. network=false, gps=true,
interval=30s, minDistance=10.0m`.

**Гарантии прочего:** `ServerConfigMapper` собирается с `unmappedTargetPolicy = ERROR` → **любое** новое поле
hmdm без пары в entity ломает сборку (тихая потеря настройки на устройство невозможна); `usbStorage` в
`ConfigurationService` намеренно не читается (производное от `restrictions`, V42); `requireEncryption` —
требование compliance на сервере (клиент читать не обязан).

**Состояние после аудита:** конфигурация «test» возвращена в нейтральное (`auto_brightness/brightness/
manage_timeout/timeout/manage_volume/volume/lock_volume/bluetooth = NULL`, `time_zone='auto'`,
`disable_screenshots=false`, `lock_status_bar=false`, `system_update_type=0`, `keepalive_time=300`),
настройки геолокации — к документированным дефолтам (`gpsOnly=false`, `interval=60`, `accuracy=100`,
`minDistance=0`). Устройство синхронизировано: скриншоты снова разрешены, локации снова 1/мин.


**Обновление (панель: загрузка APK из конфигурации + архитектура, 2026-12-08):** в диалоге выбора
приложений из каталога добавлены загрузка нового APK (`uploadApkInfo` → новая запись каталога либо
новая версия существующей; нативный `<progress>`) и колонка «Архитектура» (`<select>` меняет
`archType` записи каталога через `PUT /api/applications/{id}`). Backend не менялся. Проверено:
`typecheck:all`/`lint`/`vite build` ✅; выкачено на прод (бэкап `fecatapps_backup_20261208_132027`,
тег `qmdm-frontend:pre_catapps_20261208_132040`, чанк совпал байт-в-байт, панель 200).



**Обновление (панель: добавление приложений из каталога в конфигурацию, 2026-12-08):** во вкладке
«Приложения и файлы» конфигурации добавлена кнопка «Добавить из каталога» + диалог выбора
(`ApplicationPickerModal.tsx`: поиск, мультивыбор, счётчики, бейджи «системное»/«без APK»); выбранные
записи идут в состояние формы, привязку фиксирует сохранение (поле `applications` — полная замена).
Backend не менялся. Проверено: `typecheck:all`/`lint`/`vite build` ✅; выкачено на прод
(бэкап `fecatapps_backup_20261208_120805`, тег `qmdm-frontend:pre_catapps_20261208_120907`,
чанк совпал байт-в-байт, панель 200).



**Обновление (пароль «Простой» → NUMERIC, 2026-12-08):** режим `simple` теперь выставляет
`PASSWORD_QUALITY_NUMERIC` (было SOMETHING) — «6 символов+» реально применяются; панель разрешает поле
«Мин. длина» для `simple`/`medium`/`strong`. Проверено на `RF8N90KMN9J`: `simple` + 6 →
`Password quality: 131072`, `minimumPasswordLength=6`. APK пересобран (тесты 208/0, lint 32/0),
панель выкачена (бэкап `fepw_backup_20261208_110658`, тег `qmdm-frontend:pre_pwfe_20261208_110714`,
чанк совпал байт-в-байт). Контракт — `.clinerules/03-api-contracts.md` §4.3.


**Обновление (UI + выкатка: группа «Требования к паролю», 2026-12-08):** «Требования к паролю» (режим)
и «Мин. длина пароля/PIN» **объединены в один `<fieldset>`** в карточке «Пароль и блокировка экрана»;
поле длины **отключается** при режимах `none`/`present`/`simple` (платформа не применит: нужно quality ≥
NUMERIC) и показывает объясняющую подсказку. Добавлена нормализация исторических алиасов
`easy`/`moderate` → `simple`/`medium` при загрузке. Проверено: `typecheck:all`/`lint`/`vite build` ✅;
**выкачено на прод** (бэкап `fepw_backup_20261208_104208`, тег `qmdm-frontend:pre_pwfe_20261208_104222`,
чанк совпал байт-в-байт, панель 200). Разбор семантики полей и платформенных ограничений —
`.clinerules/03-api-contracts.md` §4.3.



**Обновление (исправление «Требований к паролю» G9, 2026-12-08):** дефекты, найденные проверкой, **починены и проверены на устройстве**:
- `Utils.setPasswordMode` — принимает и значения панели (`none|present|simple|medium|strong`), и алиасы
  (`easy|moderate`); `none` → сброс в `UNSPECIFIED`. Все минимумы ставятся через безопасный хелпер
  `applyMinimum` (каждый сеттер отдельно).
- `Utils.applyExtendedPasswordPolicy` — **раздельные `try`** на длину/срок/тайм-аут + **явный сброс** (0) при
  пустом поле. Раньше один сбой `setPasswordMinimumLength` отменял и срок, и тайм-аут.
- Появилась **единая точка** `Utils.applyPasswordPolicy(context, ServerConfig)` (режим + расширенные поля),
  вызывается из `SecurityPolicyManager.applyAndReport` (ConfigUpdater); `MainActivity` больше режим не применяет —
  только читает `Utils.isActivePasswordSufficient` (гонка устранена).
- **Прогон на `RF8N90KMN9J`:** `simple` → quality 65536; `medium` → 327680 + `minimumPasswordLength=8`;
  `none` → quality 0 и срок/тайм-аут **сняты** (0); `simple`+6/30д/120с → `expirationMs=2592000000 lockMs=120000`
  применены в один проход. Сборка: тесты **208/0**, lint 32/0, APK собран.
- **Платформенное ограничение (не дефект кода):** `setPasswordMinimumLength` требует quality ≥ NUMERIC, а
  `numeric/letters/symbols` — ≥ COMPLEX → при режиме `present`/`simple` (SOMETHING) длина на Samsung не применяется
  (честный WARN). Значения режимов для контракта — см. `03-api-contracts.md` §4.3.



**Обновление (проверка «Требования к паролю» G9, 2026-12-08):** сквозная проверка на проде + `RF8N90KMN9J` нашла
**реальные дефекты** (детали — в ответе; фикс не делался, устройство `test3` оставлено с применёнными
`passwordExpirationTimeout=90д` / `maximumTimeToUnlock=300с`, конфиг возвращён в `present`):
1. `simple`/`medium` **не работают** — UI/БД отдают `simple`/`medium`, клиент (`Utils.setPasswordMode`) сравнивает с
   `easy`/`moderate` (`Const.PASSWORD_QUALITY_*`) → ни одна ветка не срабатывает; `present`/`strong` работают.
2. `none` не сбрасывает качество (клиент ждёт `null`, приходит строка `'none'`).
3. `applyExtendedPasswordPolicy` — единый `try`: падение `setPasswordMinimumLength` (Samsung требует quality ≥ 131072)
   отменяет **и срок, и тайм-аут**; применяется со второго прохода.
4. Очистка полей в панели **не снимает** политику на устройстве (нет сброса expiration/timeout).
5. «Мин. длина» перезаписывается режимом (`setPasswordMode` → STRONG ставит 8) — зависит от порядка UI-пути
   `MainActivity` и фонового sync (`ConfigUpdater`).



**Обновление (прод: очистка диска, 2026-12-08):** `/` был заполнен на **90%** (19G/22G). Причина — `docker builder prune`
(кэш сборки **8.74 ГБ**), а также `mosquitto.log` **447 МБ** (растёт без ротации), `apt`-кэш 340 МБ, хостовые
`frontend/node_modules` 267 МБ. Очищено (только безопасное, без данных и тегов отката): build-кэш, dangling-образы,
mosquitto.log (truncate — файл в append-режиме), `apt-get clean`, `journald --vacuum-size=50M`, host `node_modules`,
остатки `/tmp`. Итог: **12G/22G, 56% (9.2G свободно)**; все 8 контейнеров healthy. Бэкапы и теги `pre_*` не тронуты.
⚠️ **Техдолг ЗАКРЫТ (2026-12-08):** файл-лог mosquitto (`log_dest file /mosquitto/log/mosquitto.log`) **отключён** —
брокер логирует только в **stdout**, который ротирует Docker (`logging: json-file, max-size 10m, max-file 5` в compose,
≤50 МБ). Конфиг: `/home/qmdm/QMDM/mosquitto/config/mosquitto.conf` (бэкап `mosquitto_conf_backup_20261208_064535.conf`);
mosquitto перезапущен и **healthy**; старый файл-лог и временный logrotate-конфиг удалены (были не нужны).



**Обновление (фронтенд: Live vs кнопки «Обновить», 2026-12-07):** вариант A — постраничные кнопки обновления убраны
(Dashboard, DeviceLogs, Geofences, PushMessages, Alerts, Audit, Analytics, DeviceDetail), добавлена глобальная кнопка
в шапке (`MainLayout`), закрыты дыры покрытия (`refetchOnWindowFocus: true` + инвалидация по `audit.created.meta.entityType`
для applications/certificates/settings/configurations/groups/users/geofences/license). `typecheck:all`/`lint`/`build` — ✅.
**Выкачено на прод** (бэкап `ferefresh_backup_20261207_234322`, тег `qmdm-frontend:pre_refresh_20261207_234347`); бандл = локальной сборке.



**Обновление (CA-уведомление, 2026-12-07):** разобрано всплывающее «Сертификаты ЦС установлены». Источник —
**системное** уведомление DevicePolicyManager (`pkg=android`, `id=33`, tag `DevicePolicyManager`); G9-путь клиента
CA не переустанавливает (лог `already installed, skipping`). Найден и исправлен **реальный дефект**: легаси-путь
`CertInstaller.installCertificate()` ставил CA из assets **безусловно** при каждом старте → уведомление на каждой
запуск на сборках со встроенным CA. Добавлена проверка `hasCaCertInstalled`. Обновлены `.clinerules/04-security-mdm.md`
§3a.2-бис и `adr-005` §5c. ⚠️ Тестовое устройство `RF8N90KMN9J` оставлено в состоянии блокировки геозоной (прошлые тесты G5) — требует очистки.



**Обновление (авто-подтверждение сопряжения, 2026-12-07):** реализованы `util/BluetoothPairingPolicy` (+6 тестов → всего **214**)
и `receiver/BluetoothPairingReceiver` (авто-подтверждение сопряжения **только для MAC из allowlist**; регистрация из
`BluetoothPolicyManager.applyAndReport`). Прогон на `RF8N90KMN9J` вскрыл 2 дефекта: (1) `RECEIVER_NOT_EXPORTED` на API < 33
не доставляет системный broadcast → исправлено на `RECEIVER_EXPORTED` (broadcast защищённый); (2) `setPairingConfirmation()`
отклоняется платформой при сопряжении с Windows (PIN-модель, `Status: 9`) — зафиксировано как ограничение, поведение
честное (WARN + не мешаем системе). Тест-политика на проде откатана.



**Обновление (Ф4b + прод-frontend, 2026-12-07):** прод-frontend панели выкачен (`qmdm-frontend:pre_btfe_*`,
бэндл = локальной сборке → редактор allowlist в панели). **Ф4b пройден**: сопряжение телефона `test3` с BT-адаптером ПК
(`C0:BF:BE:91:E2:3E`) завершилось (`BOND_STATE_BONDED`; ПК `Galaxy A31` IsPaired), отчёт на проде
(`security_bonded_bluetooth=C0:BF:BE:91:E2:3E`), compliance без нарушения по allowlist и **`BLUETOOTH_UNEXPECTED_DEVICE`**
при чужом MAC. **0 FATAL**. Тестовая политика откатана. **Кандидат в доработку:** авто-confirm `ACTION_PAIRING_REQUEST`
для MAC из allowlist (иначе киоск не завершает сопряжение «с нуля» без человека).



**Последнее обновление (Ф4 пройден, 2026-12-07):** Bluetooth allowlist V43 выкачен на боевой прод
(`qmdm@10.79.1.182`: flyway 43, safety-tag `qmdm-backend:pre_bt_20261207_154942`, бэкап `btdeploy_backup_20261207_154921`)
и **проверен на устройстве `RF8N90KMN9J` (deviceId `test3`)**: `DISALLOW_CONFIG_BLUETOOTH set` (подтверждено `dumpsys
device_policy` → `no_config_bluetooth`), `createBond AA:BB:CC:DD:EE:FF -> true`, отчёт `security_reported_at=12-07 15:52:38`
+ `security_bonded_bluetooth` (пуст), compliance без `BLUETOOTH_UNEXPECTED_DEVICE`, откат политики снял ограничение,
**0 FATAL**, Device Owner сохранён. Тестовая политика на проде откатана. **Остаток:** прод-frontend (редактор allowlist)
не выкачан. **Находка:** боевой прод — `10.79.1.182`; прежний контур — dev/staging (docker через sudo).



**Последнее обновление:** 2026-12-07 (**Bluetooth allowlist (V43) — реализовано полностью, включая compliance.**
Двухслойно (предсопряжение + `DISALLOW_CONFIG_BLUETOOTH`); публичного whitelist в Android нет. Backend: V43
(`configurations.bluetooth_allowed_devices`/`bluetooth_enforce_allowlist`, `devices.security_bonded_bluetooth`),
DTO-поля, `BluetoothAllowlist`, код `BLUETOOTH_UNEXPECTED_DEVICE`, отчёт `bondedBluetoothDevices`. Панель:
`BluetoothAllowlistEditor`. Android: `BluetoothPolicy`(+тест), `BluetoothPolicyManager`, интеграция в `ConfigUpdater`.
Проверки: backend test ✅ / frontend typecheck+lint ✅ / Android unit+release+lint ✅. **Открыт только Ф4** (прогон
на `RF8N90KMN9J`). Разбор — `adr-006-bluetooth-allowlist.md`; план — `plan-bluetooth-allowlist.md`.)



**Последнее обновление:** 2026-12-07 (**Лицензия загружается через панель (путь на сборке не обязателен).**
`POST /api/license` (multipart) сохраняет подписанный JSON в `app_settings` (`license.content`, **основной** источник;
приоритет: БД → inline → файл); `DELETE /api/license` — сброс к env. Оба — **только ADMIN** + аудит `LICENSE`.
**Криптопроверка ДО сохранения** (подпись+отпечаток): битый/поддельный файл → `400`, запись не выполняется.
Лимит размера `QMDM_LICENSE_MAX_UPLOAD_BYTES` (деф. 262144). DTO +`licenseSource`. Панель: «Загрузить лицензию» /
«Перечитать» / «Удалить из панели» + строка «Источник». Проверки: backend `test` ✅ (`LicenseServiceUploadTest` 8),
снимок API обновлён (дифф + только добавления), frontend `typecheck:all`/`eslint`/`build` ✅. Разбор — `adr-011-licensing.md`;
контракт — `03-api-contracts.md` §4.12.

**✅ Выкачено на прод 2026-12-07** (`qmdm@10.79.1.182:/home/qmdm/QMDM`): backend+frontend пересобраны, `up -d --no-deps`,
backend `healthy`, Flyway v42; эндпоинты `/api/license` (GET/POST/DELETE) отвечают, бандл содержит новую кнопку.
STAMP `20261207_132241`; откат — `docker tag qmdm-backend:pre_lic_20261207_132241 qmdm-backend:latest` (и аналогично
frontend) + `docker compose up -d --no-deps backend frontend`.)



**Последнее обновление:** 2026-12-07 (**«Последняя активность» = любое обращение устройства к серверу.**
`devices.last_seen` обновлялся только device/detailed info (периодические воркеры клиента — минимум WorkManager
**15 мин**, зашито) → статус «Онлайн» (порог 5 мин) мигал, хотя локации идут ~1/мин. Добавлен
`config/DeviceActivityInterceptor` на `/rest/**` (path‑переменная `number` → `DeviceService.touchLastSeen` → массовый
`UPDATE last_seen`); форма API не менялась. Тест `DeviceActivityInterceptorTest` (3) ✅. Контракт §4.2 — пометка.
Разбор — `activeContext.md` §0.0.142. **ВЫКАЧЕНО на прод** (backend `abdcab697593`→**`4bc514e97818`**; `healthy`,
панель `200`, анон `401`); проверка: `GET /rest/public/sync/configuration/test3` сдвинул `devices.last_seen`
(`11:42:18`→**`11:46:36`**). Бэкап `lastseen_backup_20261207_114425`, тег `pre_lastseen_20261207_114425`.)


**Последнее обновление:** 2026-12-07 (**НАЙДЕНА И ИСПРАВЛЕНА причина пропусков/грубых локаций: GPS‑провайдер не запрашивался.**
`server`(панель) → `config.requestUpdates="GPS"` (верхний регистр) → `LocationService` сравнивал с `"gps"` (нижний)
→ `updateViaGps=false` → только `NETWORK_PROVIDER` (грубые фиксы, «прыжки» на км, пропуски 07:20–07:47). Фикс:
`equalsIgnoreCase` в `LocationService.onStartCommand`. Проверено на `RF8N90KMN9J` (A/B: при «Только GPS»=выкл →
лог `network=true, gps=true`; до правки было бы `gps=false`); APK R8 + unit ✅; 0 FATAL; настройки владельца
(`gpsOnly=true`, `interval=60`, `minDistance=25`) восстановлены. Сервер не менялся. Разбор — `activeContext.md` §0.0.141.)


**Последнее обновление:** 2026-12-07 (**Трек: робастный фильтр выбросов по локальной медианной базе.**
Новый `TrackMedianOutlierFilter` в `LocationService.readTrackRows` (D16/D16a) + настройка `trackMedianOutlierM`
(0..5000/300) в «Настройках → Геолокация и трек». Ловит «самосогласованные» многоточечные выбросы
(правило: отклонение от медианы окна > порога И > 1.5× размаха → повороты не режутся). Причина: **остаток привязки
OSRM** эту категорию НЕ ловит (фантом привязался с остатком 8.6 м). Тесты: backend `test` ✅
(`TrackMedianOutlierFilterTest` 5, реальные координаты инцидента), frontend `typecheck`/`eslint`/`build` ✅.
Разбор — `activeContext.md` §0.0.140; контракт — `03-api-contracts.md` §4.8b. **ВЫКАЧЕНО на прод**
(backend `43e19edad11b`→**`abdcab697593`**, frontend `a2be74302afd`→**`5dbf0f693cd5`**; `healthy`, панель `200`,
анон `401`; `TrackMedianOutlierFilter` в образе, `trackMedianOutlierM` в бандле). Бэкап
`/home/qmdm/loc3deploy_backup_20261207_102726`, safety‑теги `pre_loc3_20261207_102726`.)


**Последнее обновление:** 2026-12-07 (**Геолокация и трек: клиентские ручки сэмплинга + серверный фильтр выбросов.**
Раздел «Настройки → Геолокация и трек» расширен: `locationIntervalSec` (5..600/60), `locationMinDistanceM` (0..1000/0),
`gpsOnly` (false) — уходят устройству в `ServerConfig`; `trackSpikeMinDeviationM` (0..5000/150) — серверный фильтр
одиночных «выбросов» трека (только отображение). Backend: DTO/service +4, `ServerConfig` +3, новый `TrackSpikeFilter`
(`LocationService.readTrackRows`); Android: `json/ServerConfig` +3, `util/LocationSamplingPolicy` (+6 тестов),
`LocationService` из конфига; frontend: тип + форма. Проверки: backend `test` ✅, android unit ✅,
frontend `typecheck`/`eslint`/`build` ✅. Разбор — `activeContext.md` §0.0.139; контракт — `03-api-contracts.md`
§3.1/§4.8b. **ВЫКАЧЕНО на прод `qmdm.qrity.kz`** (backend `afe7c3a7bf14`→**`43e19edad11b`**,
frontend `feb48417d0cc`→**`a2be74302afd`**; `healthy`, панель `200`, анон `401`). **Прогон на `RF8N90KMN9J`:**
`gpsOnly=true`/`interval=30`/`minDistance=15` → лог `network=false, gps=true, interval=30s, minDistance=15.0m` ✅;
ключи удалены, устройство снова на дефолтах; 0 FATAL. Бэкап `/home/qmdm/loc2deploy_backup_20261207_085416`,
safety‑теги `pre_loc2_20261207_085416`.)


**Последнее обновление:** 2026-12-07 (**Прогон на устройстве: сохранённый порог точности геолокации применяется (A/B).**
Release-APK собран (`:app:assembleMasterRelease`, 3.14 МБ) и поставлен на `RF8N90KMN9J` (`adb install -r`; Device Owner сохранён, 0 FATAL);
`:app:testMasterReleaseUnitTest` — зелёный. Форма «Настройки → Геолокация и трек» сохраняется
(`app_settings`: `locations.max.accuracy.m=100`, `locations.max.plausible.speed.mps=55`); устройство получает
`ServerConfig.maxLocationAccuracyM=100`. A/B: порог 30 м → `Location skipped: accuracy 100.0 m > 30 m`;
порог 100 м → фикс уходит (`LocationSender: 1 items sent`). Правка `app_settings` — owner-approved, **возвращена в 100**.
Разбор — `activeContext.md` §0.0.138.)


**Последнее обновление:** 2026-12-06 (**Геозоны: дебаунс N=2 вместо пропуска по accuracy; пороги геолокации в «Настройках» панели; клиентский фильтр по accuracy.**
`GeofenceMonitorService` фиксирует переход только после **2 подряд** точек на новой стороне (алерт и действие — на подтверждённом переходе);
`GeofenceEvaluator` возвращён к прежнему виду. Новый раздел «Настройки → Геолокация и трек» — `GET/PUT /api/settings/locations` (S11/S12):
`maxPlausibleSpeedMps` (дефолт 55, `app_settings` `locations.max.plausible.speed.mps`) и `maxAccuracyM` (дефолт 100, `locations.max.accuracy.m`,
уходит устройству в `ServerConfig.maxLocationAccuracyM`). Клиент: `util/LocationAccuracyPolicy` в `ProUtils.processLocation` не ставит в очередь точки грубее порога.
Тесты ✅ (backend `test`; клиент `LocationAccuracyPolicyTest` 5). Разбор — `activeContext.md` §0.0.137; контракт — `03-api-contracts.md` §4.8b/§4.9.
⚠️ Зона «Дом»: `configurationId`-scope конфликтовал с её же EXIT-действием (назначает другую конфиг) ⇒ зона себя исключала; **привязка к конфигурации УБРАНА на проде** (`configuration_id = NULL`, owner-approved) — зона теперь оценивается для `test3` (подтверждено строкой `geofence_device_state`). **ВЫКАЧЕНО на прод:** backend `9a796e92…`→**`afe7c3a7bf14`**, frontend `24af6e89…`→**`feb48417d0cc`**; `BUILD_EXIT=0`/`UP_EXIT=0`, `healthy`, панель `200`, реальных ошибок 0; бэкап исходников `locsed_bak_20261206_215614`. Правка данных сделана **в БД минуя API ⇒ в аудит не записана**. Осталось (владелец): разблокировать `test3` (`locked=true` — след прежнего ложного NITec-EXIT).)

**Последнее обновление (ранее):** 2026-12-06 (**Трек: скоростной фильтр «телепортов» (D16/D16a).**
`TrackSpeedFilter` в `LocationService.readTrackRows`: отбрасываем точки со средней скоростью от последней **принятой** > порога
(`qmdm.locations.max-plausible-speed-mps`, дефолт 55 м/с; `≤0` — выкл.). Сырые данные в БД сохраняются. Тесты ✅ (`TrackSpeedFilterTest` 6).
Backend `048dbc40…`→`9a796e92…`; `healthy`, панель `200`. Разбор — `activeContext.md` §0.0.136; контракт — `03-api-contracts.md` §4.2.)

**Последнее обновление (ранее):** 2026-12-06 (**Ложные геозон-алерты (дрейф GPS) — исправлено: оценка с учётом `accuracy`.**
Точка `test3` 17:14:53 — 53 м от центра NITec (r=100) при `accuracy` 135.6 м → ложный ENTER/EXIT. `GeofenceEvaluator.containsConfident`
(TRUE/FALSE/null: погрешность перекрывает границу ⇒ пропуск) + `accuracy` из `LocationService`/джоба; тесты ✅.
Backend `e1b11813…`→`048dbc40…`; `healthy`, панель `200`. Разбор — `activeContext.md` §0.0.135. Трек-разброс (те же грубые фиксы) — отдельно.)

**Последнее обновление (ранее):** 2026-12-06 (**Панель: ложные «RAM 94%» исправлены — считаем по `MemAvailable`, а не `MemFree`.**
JDK `getFreeMemorySize()`= `MemFree` (без вытесняемого page cache) → «занято» ≈95% при реальных ~12%. Правка `ServerHealthService`
(+тест `parseMeminfoKb`), контракт DTO не менялся. Backend `3c4605eb…`→`e1b11813…`; `healthy`, панель `200`. Разбор — `activeContext.md` §0.0.134.)

**Последнее обновление (ранее):** 2026-12-06 (**Фаза 2 (B): внешний мониторинг серверов — Prometheus+Grafana на `maps` (10.79.1.196), экспортёры на app-хосте.**
node-exporter(:9100)+cAdvisor(:9101) — на app-хосте через `docker-compose.override.yml` (профиль `exporters`); Prometheus+Grafana — на maps
(`/root/qmdm-monitoring`, compose-плагин + образы перенесены с app-хоста, интернета на maps нет). Артефакты — `monitoring/remote/**`. Проверено:
targets up, `node_load1` есть, Grafana 200. **ВАЖНО (урок):** prod `docker-compose.yml` **отличается** от репозиторного (прод-домены, MQTT-порт 31000,
backend без 8080) — его **нельзя** перезаписывать; правки — через `docker-compose.override.yml` (см. `activeContext.md` §0.0.133).)

**Последнее обновление (ранее):** 2026-12-06 (**Дашборд «Инфраструктура»: состояние серверов (CPU/RAM/диск, JVM, зависимости) — реализовано и выкачено.**
Backend: `ServerHealthService` + `GET /api/stats/servers` → `ServersStatusDto` (источник — локальные метрики JVM/OS **без Prometheus**:
`OperatingSystemMXBean`/`FileStore` + Actuator `HealthIndicator` + `MqttHealthService`; TTL-кэш 10 c). Frontend: `types`/`api/stats.ts`
(`useServersStatus`) + `components/dashboard/ServersPanel.tsx` + секция «Инфраструктура» (`Collapsible`) на `Dashboard`. Проверки:
backend `test` ✅ (в т.ч. `ServerHealthServiceTest` 5), Contract Guard +1 маршрут, frontend `typecheck:all`/`eslint`/`build` ✅.
**ВЫКАЧЕНО:** backend `7f83a3ee…`→`3c4605eb…`, frontend `8571a5d9…`→`24af6e89…`; backend `healthy`, панель `200`, анон `401`.
Бэкап: `/home/qmdm/be_fe_src_backup_20261206_154508.tgz`. Разбор — `activeContext.md` §0.0.132.)

**Последнее обновление (ранее):** 2026-12-06 (**ВЫКАЧЕНО на прод `qmdm.qrity.kz`: в шапке убрано бесполезное поле поиска, на его место перенесено предупреждение о лицензии.**
Синхронизация `frontend/src` тар-архивом → `docker compose build frontend` + `up -d --no-deps frontend`;
образ `qmdm-frontend:latest` `95c16c64…` → **`8571a5d9…`**. Проверено: панель `200`, анон `/api/devices` `401`,
`restarts=0`, исходники на проде корректны. Бэкап: `/home/qmdm/fe_src_backup_20261206_150742.tgz`
(откат = распаковать + пересобрать). Разбор — `activeContext.md` §0.0.131.)

**Последнее обновление (ранее):** 2026-12-06 (**Шапка панели: убрано бесполезное поле поиска, на его место перенесено предупреждение о лицензии.**
`layouts/MainLayout.tsx`: удалён декоративный поиск (без обработчика) + импорт `Search`; в шапку выведен `LicenseBanner`.
`components/license/LicenseBanner.tsx`: переработан из полноширинного блока под шапкой в компактный инлайн-чип
(`inline-flex text-xs truncate` + `title`); отдельный баннер под шапкой убран (перенос). Условия показа прежние
(`EXPIRING`/`GRACE`/`blocking`/`overLimit`). Проверки: `typecheck:all` ✅, `eslint` ✅, `build` ✅. **Прод не выкатывался.**
Разбор — `activeContext.md` §0.0.131.)

**Последнее обновление (ранее):** 2026-12-06 (**ВЫКАЧЕНО на прод `qmdm.qrity.kz`: поиск в «Конфигурациях», токены границ (тёмная тема), схлопывания (`apps-toolbar`/`groups-tools`), скилл `frontend-design`.**
Синхронизация всего `frontend/src` (57 файлов: `index.css` + `tsx/ts`) тар-архивом → `docker compose build frontend` +
`up -d --no-deps frontend`; образ `qmdm-frontend:latest` `01395e22…` → **`95c16c64…`**. Проверено: панель `200`,
анон `/api/devices` `401`, `--color-border` в CSS, `apps-toolbar`/`groups-tools`/поиск в бандлах, `restarts=0`.
Бэкап: `/home/qmdm/fe_src_backup_20261206_144429.tgz` (откат = распаковать + пересобрать). Разбор — `activeContext.md` §0.0.130.)

**Последнее обновление (ранее):** 2026-12-06 (**«Конфигурации» — добавлен поиск; «Приложения» — починена невидимая в тёмной теме обводка поля поиска.**
`Configurations.tsx`: строка поиска по названию/описанию (`role="search"`, `type="search"`, `aria-label`, кнопка очистки)
+ ветка «Ничего не найдено». `Applications.tsx`: у поля поиска и селекта `archType` **не было класса `border` (ширины)** —
только цвет `border-border-strong`, потому граница не рисовалась (предсуществующий дефект: в HEAD `border-gray-300` без ширины,
в светлой теме поле держалось на `shadow-sm`). Добавлены `border` + `bg-surface` + кольцо фокуса. Проверки: `typecheck:all` ✅,
`eslint` ✅, `build` ✅. **На прод не выкатывалось.** Разбор — `activeContext.md` §0.0.130.)

**Последнее обновление (ранее):** 2026-12-06 (**Тёмная тема: читаемые обводки (семантические токены границ) + схлопывания на оставшихся карточках.**
Причина: в `.dark` инвертированная серая шкала давала `border-gray-100`=`#0f172a` темнее поверхности `#1e293b` —
обводка почти невидима (WCAG 1.4.11 требует ≥ 3:1 для границ компонентов). Введены `--color-border`/`--color-border-strong`
(`frontend/src/index.css`, light `#e5e7eb`/`#d1d5db`, dark `#334155`/`#475569`); заменено **314 классов в 55 файлах**
(`border-gray-*`/`divide-gray-*` → `border-border`/`border-border-strong`/`divide-border`). Добавлены схлопывания:
`Applications` (`apps-toolbar`), `admin/Groups` (`groups-tools`). Проверки: `typecheck:all` ✅, `eslint` ✅, `build` ✅,
токены присутствуют в бандле-CSS. **На прод не выкатывалось** (не запрошено). Разбор + обзор всех страниц — `activeContext.md` §0.0.129.)

**Последнее обновление (ранее):** 2026-12-06 (**Подключён агент-скилл `frontend-design`.**
Установлен локальный скилл из `frontend-design-SKILL.md` → `.agents/skills/frontend-design/SKILL.md`
(ровно присланная редакция; апстримный `anthropics/skills/frontend-design` — новее, не подменял). Добавлен
`LICENSE.txt` (Apache‑2.0 из апстрима, т.к. в шапке есть `license: Complete terms in LICENSE.txt`). В `skills-lock.json`
добавлена запись (`sourceType: "local"`, без `computedHash` — иначе CLI ложно пишет «modified»). `npx skills list` видит
скилл чисто; tool `skills` вернул содержимое. Правило — `.clinerules/06-frontend-modern-web.md` §2.6. Разбор — `activeContext.md` §0.0.128.)

**Последнее обновление (ранее):** 2026-12-06 (**Схлопывающие карточки внедрены на страницах панели и выкачены на прод `qmdm.qrity.kz`.**
Реализованы рекомендации §0.0.126 на нативном `<details>` (`components/ui/Collapsible`): `Settings.tsx` (6 секций),
`DeviceDetail.tsx` («Назначения», «Геолокация» — свёрнуты по умолчанию), `Audit.tsx`, `Reports.tsx`, `DeviceLogs.tsx`,
`Alerts.tsx` (embedded). Ключи: `settings-*`, `device-assignments`, `device-geolocation`, `audit-filters`,
`reports-params`, `device-logs-filters`, `alerts-filters`. Пропущены осознанно: `PushMessages` (фильтры — заголовки таблицы),
`admin/Certificates|Users|Groups` (нет карточки фильтра), `ConfigurationForm` (табы).
Проверки: `typecheck:all` ✅, `eslint` (6 файлов) ✅, `vite build` ✅. **ВЫКАЧЕНО** (`qmdm@10.79.1.182`):
scp → `docker compose build frontend` + `up -d --no-deps frontend`; панель `200`, anon `401`, все 6 бандлов содержат
новые ключи; бэкап `/home/qmdm/fe_collapsible_backup_20261206_130848`. Разбор — `activeContext.md` §0.0.127.)

**Последнее обновление (ранее):** 2026-12-06 (**Карточка устройства: «История команд» заполняет всю высоту карточки (внутренняя пагинация убрана), шапка таблицы закреплена.**
Только фронтенд (`frontend/src/pages/DeviceDetail.tsx`), API не менялся. Список команд/push рендерится
целиком и прокручивается внутри карточки (она и так растянута по высоте ряда); в шапке — счётчик
`N событий`. По гайду `responsive-table`: `sticky`-шапка (`thead` + `bg-surface` на `<th>`) и скролл-регион
(`tabindex={0}`, `role="region"`, `aria-labelledby`). Проверки: `typecheck:all` ✅, `eslint` (файл) ✅,
`vite build` ✅. Разбор и предложения по схлопывающим карточкам — `activeContext.md` §0.0.126.)

**Последнее обновление (ранее):** 2026-12-06 (**OSRM (привязка трека к дорогам) развёрнут на картографическом сервере `maps.qrity.kz` (`10.79.1.196`) и интегрирован с прод-контуром.**
Подняты движки `osrm-car` (:5001) и `osrm-foot` (:5002) на MLD-датасетах Казахстана
(`kazakhstan-260105.osm.pbf`; car 771 МБ / foot 1.1 ГБ). У сервера нет интернета — образ OSRM перенесён
`docker save`→`docker load` (254 МБ, дайджест `e1929ae2…`). Интеграция: на `qmdm@10.79.1.182` создан
обратимый `docker-compose.override.yml` с `QMDM_OSRM_CAR_URL/FOOT_URL`; `app_settings.map.matching.enabled=true`.
Проверено: backend (healthy) → OSRM `code:Ok` (route/match), соседние сервисы не тронуты. Разбор — `activeContext.md` §0.0.125.)

**Последнее обновление (ранее):** 2026-12-05 (**Гигиена по аудиту «максимум»: удалён ANR-watchdog, вычищен мёртвый код, поиск приложений.**
Клиент: удалена vendored `com.github.anrwatchdog` (ANRWatchDog/ANRError), флаг `ANR_WATCHDOG`, поле/импорт/блок
в `MainActivity`, MIT-запись из `NOTICE`; мёртвые `ProUtils.GPS1`, `AdminActivity.test(View)`, шаблонные `Example*Test`;
убран неиспользуемый `okhttp3:logging-interceptor`. Панель: `ConfigurationForm` — живой поиск приложений вместо `TODO`.
Docs: убрано несуществующее `RemoteControlWatchdogWorker` (`.clinerules/01` §1.1.3, ADR-004). Проверки: Android
compile/unit(186)/lint/`assembleMasterRelease` ✅; frontend `typecheck:all`/`eslint`/`build` ✅. Отложено (offline):
jcenter→mavenCentral, Jetifier отключён, Jackson 2.9.4→2.17.2 (техдолг №41) — выполнены; сборка R8 ✅, два прогона на `RF8N90KMN9J` ✅. Разбор — `activeContext.md` §0.0.124.)

**Последнее обновление (ранее):** 2026-12-05 (**Клиент: тайный жест на экране блокировки, локальный сброс до заводских, офлайн/онлайн-пароль администратора.**
Только Android-клиент (сервер/панель/контракты не менялись). Новые `helper/AdminPasswordManager`
(онлайн → override → производный; лимит попыток), `helper/OfflinePasswordStore` (Keystore AES/GCM),
жест в `ui/LockActivity`, «Сброс до заводских» + «Сменить локальный пароль» в `ui/AdminActivity`.
Проверки: compile ✅, 186 unit-тестов ✅, lint ✅, R8 `assembleMasterRelease` ✅. Разбор — `activeContext.md` §0.0.123.)

**Последнее обновление (ранее):** 2026-12-05 (**Кнопка «Снимок экрана» в «Экране устройства» — докатана на прод.**
Причина «не вижу кнопки»: при выкатке фикса артефактов были скопированы только бэкенд-сервис и
`RemoteSupportPanel.tsx`, а файлы удалённого управления (`useRemoteStream.ts`, `RemoteScreenView.tsx`,
`RemoteSessionDialog.tsx`) — **нет** → образ фронтенда собрался без кнопки. Докатано: `docker compose build frontend`
+ `up -d --no-deps frontend` (образ `a0acac1ab7f6 → 81e47e50a056`), панель `200`, бандл `DeviceDetail-*.js`
содержит `screenshot-`. Разбор/урок — `activeContext.md` §0.0.121.)

**Последнее обновление (ранее):** 2026-12-05 (**«Полученные артефакты» обновлялись только по F5 — исправлено и выкачено на прод.**
Причина: `RemoteSupportService.prepareRequest` создавал запись артефакта (`PENDING`) при отправке команды
**без доменного события** → панель обновляла список только по `declared`/`ready` или после F5.
Исправление: `artifact.created` с фазой **`requested`** (+тесты) и клиентская инвалидация `['artifacts']`/
`['file-listings']` сразу после отправки команды. Проверки: backend `test` ✅, frontend `tsc` 0/0 + lint 0 + build ✅.
**ВЫКАЧЕНО на прод `qmdm.qrity.kz`:** образы пересобраны (backend `7f83a3ee3382`, frontend `19cfe4ebcf3c`),
healthy, panel 200, anon_api 401; бэкап `/home/qmdm/artfix_backup_20261205_100922`. Разбор — `activeContext.md` §0.0.122.)

**Последнее обновление (ранее):** 2026-12-05 (**Удалённое управление: снимок экрана из окна «Экран устройства».**
Кнопка **«Снимок экрана»** сохраняет **текущий кадр потока** (сырой JPEG из WebSocket) как
`screenshot-<устройство>-yyyyMMdd-HHmmss.jpg`. Клиентский экспорт уже полученного кадра: новых запросов к
устройству нет (сессия видима и аудируется). `useRemoteStream.captureFrame(): Blob|null`, кнопка в
`RemoteScreenView`, `deviceId` проброшен из `RemoteSessionDialog`. Проверки: `tsc` 0/0, `eslint` 0,
`vite build` ✅. API не менялся. Разбор — `activeContext.md` §0.0.121.)

**Последнее обновление (ранее):** 2026-12-05 (**Техдолг №28 закрыт: последняя самописная модалка панели → нативный `<dialog>`.**
SSH по ключу ✅; `docker` без sudo ✅ (группа `docker`); `docker compose` ✅ (права на `.env`/каталог исправлены);
**`sudo` ✅ без пароля** (NOPASSWD: ALL, включён владельцем). Обновлён `techContext.md` §3.1a. Отдельно найдено:
при переезде **потеряны файловые тома** (`artifacts`/`uploads`) → 404 при скачивании артефактов и сломанная раздача APK
(`/files/apk/*.apk`). Разбор — `activeContext.md` §0.0.119. **Доделано 2026-12-05:** фикс `downloadable` задеплоен
(backend пересобран, healthy); data-тома (`uploads/artifacts/redis/rabbitmq`) переведены в bind-mount в папке проекта
(бэкап/переезд = копирование `QMDM/`). **Часть 2 (2026-12-05):** исправлено «нужен F5» для «Содержимого каталога»
(событие `file.listing`) и восстановлен frontend (был подменён `nginx.conf` — crash-loop). «Ожидает устройство» —
причина найдена (adb): WorkManager требовал `NetworkType.CONNECTED` (нужна сеть с `VALIDATED`, на корпоративной APN её нет)
→ задачи не запускались. Исправлено в клиенте (убрано сетевое ограничение у 3 воркеров), release-APK пересобран и
установлен на `RF8N90KMN9J` (Device Owner сохранён). Разбор — `activeContext.md` §0.0.119.)

**Последнее обновление (ранее):** 2026-12-04 (**Конфигурации: удаление приложения из «Приложений конфигурации» не снимало привязку.**
`ConfigurationService.updateRelations` не удалял снятые привязки (обработка была «слиянием», а не полной заменой).
Исправлено: `deleteAll(existingMap.values())` + тест `ConfigurationServiceApplicationsTest` (3/3). Полный `gradlew test` ✅.
Контракт §4.3 уже описывал полную замену. Прод не выкатывался. Разбор — `activeContext.md` §0.0.118.)

**Последнее обновление (ранее):** 2026-12-04 (**Артефакты: читаемое имя файла при скачивании — устройство + время.**
Снимок сохранялся как `=?UTF-8?Q?screenshot.png?=`. Backend: чистая `util/ArtifactFilenamePolicy` +
`ArtifactService.deviceDisplayName` + правка `ArtifactController` (тест 8/8). Frontend: общий хелпер
`utils/downloadFilename.ts` (приоритет `filename*=`) в `api/artifacts.ts` и `api/reports.ts`.
Имя: `screenshot-<Устройство>-20261204-153000.png`. Проверки: backend `gradlew test` ✅, `typecheck:all` 0,
`eslint` 0, `build` ✅. Прод не выкатывался. Разбор — `activeContext.md` §0.0.117.)

**Последнее обновление (ранее):** 2026-12-04 (**Фронтенд: code splitting + vendor-чанки — загрузка панели ускорена.**
Стартовый бандл был один — `index.js` **1 355.79 kB** (gzip 372) — из-за статических импортов всех страниц в `App.tsx`.
Сделано: все страницы через `React.lazy` + `<Suspense>` (`PageLoader`, Suspense в `MainLayout`), lazy-графики на
Dashboard, `manualChunks` в `vite.config.ts`. **`index` 1 355.79 → 38.95 kB** (gzip 372 → 13.5); страницы/вендоры —
отдельными чанками. Кэширование в `nginx.prod.conf` уже оптимально. Проверки: `typecheck:all` 0, `eslint` 0, `build` ✅.
Прод не выкатывался. Разбор — `activeContext.md` §0.0.116.)

**Последнее обновление (ранее):** 2026-12-04 (**Панель: «Компании и группы» — единый стиль раздела + переименование меню.**
`pages/admin/Groups.tsx` приведён к стилю «Журнала аудита»: контейнер `max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-8`,
заголовок `text-3xl font-bold` + подзаголовок `mt-2 text-sm text-gray-600`, панель инструментов (поиск + экспорт/импорт)
в карточке `bg-surface p-6 rounded-xl shadow-sm border border-gray-100 mb-6`, дерево — в карточке
`bg-surface rounded-xl shadow-sm border border-gray-100 overflow-hidden`, состояния «Загрузка…/Ничего не найдено» —
как в журналах (`p-12 text-center` + иконка), нижняя заметка со `ShieldAlert`. Кнопка «Добавить компанию» — в шапке.
Пункт меню **«Группы» → «Компании и группы»** (`MainLayout`; маршрут `/admin/groups` не менялся), подсказка в
«Push-сообщениях» обновлена. Проверки: `typecheck:all` 0, `eslint` 0, `vite build` ✅. Прод не выкатывался.
Разбор — `activeContext.md` §0.0.115.)

**Последнее обновление (ранее):** 2026-12-04 (**Ограничения устройства стали управляемыми (V42): safe boot, USB,
no_create_windows.** Из карточки «Ограничения устройства (Android)» убран бейдж «Управляется отдельной настройкой
конфигурации» вместе с признаком `managedBySetting` и дублирующей логикой: тумблер «Блокировка USB диска»
(`usbStorage`) **разделён** на два ограничения каталога (`no_physical_media` + `no_usb_file_transfer`), `no_safe_boot`
стал управляемым (раньше клиент блокировал безопасный режим безусловно). `usbStorage` — теперь **производное** (сервер
выводит из `restrictions`; значение из запроса игнорируется) ⇒ старые APK и compliance не ломаются. Миграция **V42**
(только данные, идемпотентно): где `usb_storage = TRUE` — дописаны USB-ключи; safe boot по решению владельца
**по умолчанию ВЫКЛ**. Клиент: `Utils.applySafeBootPolicy` (идемпотентно, при снятой политике — явный сброс) из
`ConfigUpdater.updatePolicies()`. Проверки: backend **534/0/0**, android unit **176/0/0**, lint/R8 ✅,
frontend `tsc`/`eslint` ✅, snapshot без диффа. **Прогон на устройстве `RF8N90KMN9J` ПРОЙДЕН:** «залипшее»
`no_safe_boot` снято при синке; при задании 4 ключей в конфиге все 4 ограничения появляются; при снятии —
все снимаются; 0 настоящих FATAL. Разбор — `activeContext.md` §0.0.114.)

**Последнее обновление (ранее):** 2026-12-03 (**Сворачиваемые панели в карточке устройства** (`components/ui/Collapsible.tsx`
на нативном `<details>`/`<summary>`, гайд `accordion`): «Установленные приложения» (таблица свёрнута, кнопка скана и метрика
«N из M · снимок …» видны), «Трек геолокации» (целиком), «История точек», «Содержимое каталога» и «Полученные артефакты»;
состояние раскрытия — в `localStorage` (`qmdm.ui.collapsed.*`, try/catch). Эксклюзивность не берём (Newly available),
внутрь `summary` — только текст/метрика (кнопки вне `summary`). Проверки: `tsc` 0 / `eslint` 0 / `vite build` ✅;
в собранном CSS присутствуют `[open]`-селекторы и скрытие `-webkit-details-marker`. Разбор — `activeContext.md` §0.0.113;
кандидаты P2 (Settings/DeviceLogs/Dashboard/Applications) там же.)

**Последнее обновление (ранее):** 2026-12-03 (**Прод-инцидент MQTT + F1/F2.** Корень (SSH+adb): бэкенд публикует дефолтным
паролем, а в `mosquitto/config/passwd` — пароль устройства ⇒ клиенты `qmdm-server-in/out` получают `not authorised`
(186 отказов/2 ч, ноль успехов за весь лог), брокер `unhealthy`; устройство при этом исправно (`test3`, пинги).
Следствия: push не публикуется — команды идут только 15-мин опросом, **удалённое управление не стартует** (TTL 600 с
< опрос 900 с). Реализовано: **F1** `RemoteSessionService` → `503` с причиной вместо «мёртвой» PENDING-сессии;
**F2** `MqttHealthService` (активная проба + корень причины), `GET /api/stats/mqtt` → `MqttStatusDto`, понятный лог,
баннер `MqttStatusBanner` (главная + карточка устройства). Проверки: backend `test` ✅ (`MqttHealthServiceTest` 5/0/0,
`RemoteSessionServiceTest` 20/0/0, снапшот `+GET /api/stats/mqtt`), frontend `tsc`/`eslint`/`build` ✅.
**Владельцу:** `MQTT_PASSWORD` в `/home/qmdm/QMDM/.env` = значение из `passwd`/APK, затем
`docker compose up -d --no-deps mosquitto backend`. Разбор — `activeContext.md` §0.0.112.)

**Последнее обновление (ранее):** 2026-12-03 (**Расчистка мусора в Android-клиенте Э0–Э5 — ЗАВЕРШЕНА.**
Удалено 34 неиспользуемых ресурса + 108 строковых записей (13 файлов `values*`); добавлены 3 RU-перевода;
`ObsoleteSdkInt` 108 → 0 в нашем коде (+ `app/lint.xml` для Paho); удалены `ExampleUnitTest`,
`assets/OpenSans-Semibold.ttf` (221 КБ), зависимости `material`/`jakarta.xml.bind-api`/`jaxb-runtime`,
17 мёртвых констант `Const`; baseline **200 770 → 138 628 байт / 406 → 270 записей**.
Проверки: lint **0 errors / 0 warnings**, unit **176/0/0**, `assembleMasterRelease` ✅, APK **4.27 → 2.90 MiB**.
**Важно:** `ViewBindingUtils` — не мусор (DataBinding `@BindingAdapter` по `bind:*`-атрибутам) — файл
восстановлен после ошибочного удаления; правило добавлено в чек-лист §0.0.111.
Прогон на `RF8N90KMN9J` — на владельце. Разбор — `activeContext.md` §0.0.111.)

**Последнее обновление (ранее):** 2026-12-03 (**Инвентарь приложений устройства (V41): скан по команде `SCAN_APPS` + `device_apps` + импорт выбранных приложений в конфигурацию.**
Backend: миграция V41, `DeviceAppService`, `DeviceAppApiController` (`PUT /rest/plugins/deviceapps/list/{number}`),
`DeviceAppController` (`GET /api/devices/{id}/apps`, `POST …/apps/scan`, `POST …/apps/import`), `CommandType.SCAN_APPS`
→ push `scanApps`, `ApplicationService.importApps`, ретеншен в `ArtifactRetentionJob`. Клиент: `InstalledAppsScanner`
(4 теста), `AppInventoryRequest`, `PushNotificationProcessor.scanApps`, `ServerService.sendAppInventory`.
Панель: `api/deviceApps.ts`, `components/apps/InstalledAppsPanel.tsx`, интеграция в `DeviceDetail`, SSE-инвалидация.
Проверки: backend `test` ✅ (524, Contract Guard — снимок перегенерирован), android unit ✅ (4/4 + 9/9) +
`assembleMasterRelease`/`lintMasterRelease` ✅ (APK 4.49 МБ), frontend `tsc` 0 / `eslint` 0 / `build` ✅.
**Важная находка:** снимок API содержал незакрытый дрейф — `/api/files/upload-apk-info` и `DELETE /api/files/delete`
числились `[public]`, хотя в коде защищены `device:write` (локальный `:test` был UP-TO-DATE и это скрывал).
Прогон на `RF8N90KMN9J` — на владельце. Разбор — `activeContext.md` §0.0.110.)

**Последнее обновление (ранее):** 2026-12-02 (**Запрет запуска приложений вне списка конфигурации (`blockUnlistedApps`, V40).**
Новое поле конфигурации (default `false`) включает на клиенте «монитор foreground-приложения»: приложение, которого
нет в `applications`, возвращает пользователя на лаунчер. Backend: миграция **V40** + entity/DTO/mapper/`ServerConfig`
+ тест-страж схемы. Клиент: чистая `util/AppLaunchPolicy` (**9 JVM-тестов**) вместо «мёртвого» гейта `stopBlockingMode`;
**удалён фильтр `android:packageNames`** (без него события смены приложения не доходили); always-allow
(свой/SystemUI/GSF/установщик/контроллер разрешений/IME/HOME); админский выход «permissive» сбрасывается при
синхронизации (`ConfigUpdater.applyAppBlockingPolicy`). Панель: тумблер «Запретить запуск приложений вне списка»
(«Безопасность и доступ»). Проверки: backend `test` ✅, android `:app:testMasterReleaseUnitTest` ✅
(`AppLaunchPolicyTest` 9/9), frontend `tsc` 0 / `eslint` 0 / `vite build` ✅. `api-surface.txt` не меняется.
Прогон на `RF8N90KMN9J` — на владельце. Разбор — `activeContext.md` §0.0.109.)

**Последнее обновление (ранее):** 2026-12-02 (**Тёмная тема панели (полный охват) + ограничение режима «самолёт» (`no_airplane_mode`).**
**(1)** `no_airplane_mode` добавлен в каталог ограничений на сервере (`RestrictionCatalog`, группа «Сеть и связь»,
API 28) и в панели (`RestrictionSelector`); Android-код не менялся (ограничения применяются обобщённо через CSV);
тест `RestrictionCatalogTest.airplaneModePresent`; `.clinerules/03` §4.3 (~27). **(2)** Светлая/тёмная тема по всей
панели: `<meta name="color-scheme">` + инлайн FOUC-скрипт, `@custom-variant dark`, `ThemeProvider`/`useTheme`,
переключатель System/Light/Dark в шапке; тёмная палитра задана **переопределением токенов Tailwind v4**
(`--color-gray-*`, `--color-surface`) в `:root.dark` вне `@layer` — весь UI на серой шкале перекрашивается без правки
компонентов; `bg-white` → `bg-surface` (158), акцентные тинты → `dark:`-варианты; исключения (QR, прогресс-бары,
декор Login, «намеренно тёмные» поверхности) — точечно. Проверки: `typecheck:all` 0, `eslint` 0, `vite build` ✅,
`legacy-scan` 2 (те же осознанные), backend restriction-тесты ✅. Разбор — `activeContext.md` §0.0.108.)

**Последнее обновление (ранее):** 2026-12-02 (**Лицензирование QMDM (офлайн): лимит абонентов + срок, невозможность подделки.**
Реализованы **ядро** (пакет `com.qmdm.license`: Ed25519-подпись над канонической строкой claims,
`LicenseVerifier`, `LicenseCrypto`, `LicenseService`, `LicenseOperationPolicy`/`LicenseLimitPolicy`,
`LicenseInstanceIdProvider`) и **применение**: режим `hard` — при недействительной/истёкшей лицензии
панель read-only (кроме отчётов и `/api/license`), единственная команда — factory reset; лимит
блокирует новых абонентов. Точки: `DeviceService` (enrollment + команды), `DeviceController`
(create/import, лимит), фильтр `LicenseGuard`. Новые эндпоинты `GET /api/license`, `POST /api/license/reload`
(ADMIN, аудит `LICENSE`); метрики `qmdm_license_*`; конфиг `qmdm.license.*`. Вендорский офлайн-инструмент
`tools/license-issuer/`. **Без миграции** (состояние в `app_settings`). Панель: `LicenseBanner` +
раздел «Лицензия» в «Настройках» (`api/license.ts`, тип `LicenseStatus`). **Тесты: 22 (зелёные)**,
`updateApiSnapshot` ✅, `typecheck:all` ✅. Разбор — `memory-bank/adr-011-licensing.md`.
**Осталось:** осведомлённость клиента (`ServerConfig`), выкатка на прод, прогон на `RF8N90KMN9J`.)

**Последнее обновление (ранее):** 2026-12-01 (**«Редактирование конфигурации»: значения распределены по 7 категориям.**
Было 6 вкладок, а безопасность была «размазана» по 5 карточкам в 2 вкладках. Стало **7 категорий**
(Общее / Безопасность и доступ / Сеть и связь / Киоск и оформление / Экран и обновления /
Приложения и файлы / Данные и журналы) и **21 карточка**; всё про безопасность — в одной категории
(8 карточек) с якорными чипами. Вкладки адресуются **ключом** (`ConfigTabId`), а не индексом — переход
из валидации киоска больше не зависит от порядка разделов. UI-примитивы вынесены в
`components/configuration/fields.tsx` + `CertificateSelector.tsx`. Попутно закрыт техдолг №28
(модалка правила логирования → нативный `<dialog>`), исправлен нерабочий вариант «Шаблон» заголовка
рабочего стола (`CUSTOM` → реальные ключи клиента), добавлено предупреждение для «URL нового сервера»,
MTU помечены «Android 13+». **Полнота полей доказана:** ни одно из 79 полей не потеряно, число
`handleChange` = **88** (как до рефакторинга), `payload`/контракт не менялись. Проверки:
`typecheck:all` ✅, `eslint` ✅, `vite build` ✅. **Прод не выкатывался** (изменение чисто UI).
Разбор — `activeContext.md` §0.0.107.)

**Последнее обновление (ранее):** 2026-12-01 (**Гигиена сборки: `frontend/.dockerignore` + lint Android без ошибок.**
Добавлен `frontend/.dockerignore` (был только у `backend/`): из build-контекста ушли `node_modules/`
(~246 МБ), `dist/` и логи — образ панели собирается быстрее, и закрыт риск подмены musl-зависимостей
образа glibc-файлами хоста при `COPY . .` (он идёт **после** `npm ci`). Оставшаяся lint-ошибка Android
(`ScheduleExactAlarm`, vendored Paho `AlarmPingSender.java:153`) закрыта **точечным** `@SuppressLint`
на ветке API 19–30 (вынесена в метод `setExactLegacyAlarm`) — **без** записи в `lint-baseline.xml`.
Проверено: `:app:lintMasterRelease` — **BUILD SUCCESSFUL, 0 errors** (было 1), 5 предсуществующих
warnings; лицензии Paho не нарушены (шапка EPL-1.0/EDL-1.0 сохранена), `FORK-NOTES.md` обновлён.
Разбор — `activeContext.md` §0.0.106.)

**Последнее обновление (ранее):** 2026-12-01 (**Ограничения устройства (Android User Restrictions): каталог + diff-применение.**
Панель — группированный выбор из курированного каталога (`RestrictionSelector`), backend
канонизирует и валидирует CSV (`service/restriction/RestrictionCatalog`, ~26 значений,
`.clinerules/03-api-contracts.md` §4.3), клиент применяет только разницу
(`util/RestrictionPolicy`): снимаются лишь ограничения, которых больше нет в конфигурации, а
`no_install_apps`/`no_uninstall_apps` — временно на установку приложений. Устранено «окно» без
защиты (раньше снимался весь набор и вешался заново). **Без миграции.** Проверки: backend
`test` — SUCCESSFUL (`RestrictionCatalogTest`, `ConfigurationServiceRestrictionTest`); frontend
`typecheck:all`+`lint` — 0; Android `testMasterReleaseUnitTest` — SUCCESSFUL
(`RestrictionPolicyTest`); Android `assembleMasterRelease` (R8) — SUCCESSFUL. **Выкачено на прод
`qmdm.qrity.kz`** (backend+frontend: бэкап `/home/qmdm/restrdeploy_backup_20261201_123835`,
safety-тег `qmdm-backend:pre_restr_20261201_123835`, `MD5_ALL_OK (6)`; сборка на проде —
`docker buildx bake --allow=network.host`). Прод-верификация: backend **healthy**,
`RestrictionCatalog` в jar, Flyway **39** (миграций нет), panel 200, `anon_api=401`.
**Сквозной прогон на `RF8N90KMN9J` (=`test3`):** изменение `restrictions` в конфигурации →
push `configUpdated` → устройство применило ограничение (`Configuration updated` + `dumpsys user`).
Разбор — `activeContext.md` §0.0.105.)

**Последнее обновление (ранее):** 2026-11-30 (**MQTT: push-команды не доходили — устранены 2 ошибки клиента +
добавлена страховка доставки.** Push-канал был мёртв ~21 ч (нет подписки, у брокера 250+ неотданных
сообщений). **№1:** `connect()` вызывал `unregisterResources()` вместо `disconnect()`, из-за чего
`MqttService` переиспользовал «залипший» `MqttAsyncClient` → `MqttException 32110
(CONNECT_IN_PROGRESS)` на каждой попытке (отсюда флуд WARN). **№2:** параллельные `connect()` → шторм
и `session taken over`. Исправлено: `releaseClient()` (полный сброс), `synchronized connect()` +
`connectInProgress`, обработка `32110` (быстрый сброс + повтор 15 с), дедупликация WARN
(`util/MqttFailureLogPolicy` + 7 тестов), сторож 30→180 с, **REST-фолбэк доставки** в
`PushNotificationWorker` (штатный short-polling при `pushOptions=mqtt*`). Android-тесты **156/156**,
`assembleMasterRelease` — **BUILD SUCCESSFUL**; на `RF8N90KMN9J` `32110` больше нет, **REST-фолбэк
подтверждён на backend** (`GET /rest/notifications/device/test3` + `short polling`) — команды доезжают.
Также исправлено «крутящееся окно» обновления конфигурации (UI-флоу зависел от MQTT-колбэка) —
проверено на устройстве. **Первопричина MQTT найдена A/B:** при `targetSdk ≥ 31` `AlarmPingSender`
вызывал `setExactAndAllowWhileIdle` без `SCHEDULE_EXACT_ALARM` → `SecurityException` в потоке
подключения Paho → подписки не было. Исправлено (манифест + форк); проверено на `RF8N90KMN9J`:
`connect success!` + `subscribe({[test3]})`. Разбор — `activeContext.md` §0.0.104.)

**Последнее обновление (ранее):** 2026-11-30 (**MQTT: флуд WARN-логов «MQTT connection failure» устранён.**
`PushNotificationMqttWrapper` писа́л WARN на каждую неудачную попытку подключения, а цикл
переподключения самоподдерживающийся (`onFailure` → `ReconnectAfterFailureWorker` +15 мин → снова
`connect()` → снова `onFailure`) — при недоступном брокере ~96 одинаковых предупреждений в сутки на
устройство, бесконечно. Введена чистая политика **`util/MqttFailureLogPolicy`**: WARN только при
обрыве после успешного соединения / первой неудаче / не чаще раза в час; повторы — только в logcat
(со счётчиком подавлённых). Сообщение теперь несёт причину. Android-тесты **156/156**
(`MqttFailureLogPolicyTest` — 7), `assembleMasterRelease` + `lintMasterRelease` — **BUILD SUCCESSFUL**
(0 ошибок), APK **4.28 МБ**. Разбор — `activeContext.md` §0.0.104.)

**Последнее обновление (ранее):** 2026-11-30 (**Настройка APN (`configuration_apns`, миграция V39) — реализована по всем слоям.**
Панель: раздел «Мобильная сеть (APN)» во вкладке «Общие настройки» (тумблер `apnOverrideEnabled` +
список точек доступа со всеми полями + предупреждение о риске потери связи). Backend: миграция
**V39** (дочерняя таблица `configuration_apns` с полной заменой как `files`/`actions` +
`configurations.apn_override_enabled`), DTO `ConfigurationApnRequest/Response` и `dto/hmdm/ApnSettings`,
мапперы `ConfigurationApnMapper`/`ApnSettingsMapper`, нормализация и дедупликация в
`ConfigurationService` (диапазоны, MCC/MNC только 2–3 цифры, маски 16 бит, порты 1..65535),
проброс в `ServerConfig` через `DeviceService`. Клиент: `helper/ApnPolicyManager` применяет точки
доступа как **override APN** (`DevicePolicyManager.addOverrideApn` / `updateOverrideApn` /
`removeOverrideApn` + `setOverrideApnsEnabled`; Device Owner, **API 28+**; MTU — API 33+ (Android 13)), логика в
чистой `util/ApnPolicy` (план add/update/remove по **подписи записи** — без перезаписи неизменившихся
записей на каждой синхронизации) с **21** тестом (`ApnPolicyTest`). **Пароль APN — учётные данные:**
ни в логи сервера, ни в логи устройства не попадает (в подписи — только SHA-256). Поле `mvnoType`
не добавлялось: `setMvnoMatchData` публично недоступен → поле было бы нерабочим. Прототип
`ProUtils.AddAPN`/`AddAPN_old` (зашитая точка доступа + нерабочий ContentResolver-путь) **удалён**,
из манифеста убрано ненужное `WRITE_APN_SETTINGS`. Проверки: backend `gradlew test` **474/474**
(в т.ч. `ConfigurationServiceApnTest` — 8; попутно найден и исправлен дефект: `auth_type` —
`NOT NULL`, а нормализация могла вернуть `null`), `compileJava` OK,
frontend `typecheck:all` + `lint` — 0, Android unit-тесты **149/149**, lint **0 ошибок**, release-APK (R8)
**4 489 402 Б** (`json.ApnSettings` под keep-правилом пережил минфикацию). **Прогон на `RF8N90KMN9J`
выполнен (шаги 1–3):** установка поверх боевого APK, Device Owner сохранён, `0 FATAL`,
`APN: already up to date (0 entries, override disabled)` — новый код исполняется на устройстве.
**Выкатка на боевой контур (backend + панель, 21 файл) выполнена 2026-11-30.** Первая попытка
упала на `Schema-validation: missing column [mtuv4]` (неявный вывод имени для `mtuV4`); сервис
вернули **откатом** (~1 мин), затем фикс (все поля APN — с явными `@Column`) + страж-тест
`ConfigurationApnSchemaTest` и повторная выкатка: Flyway `39`, `configuration_apns` (22 колонки),
backend `healthy`, панель `200`/bundle `index-Di7VQ2mV.js`, анонимный `/api` → `401`,
контракт в OpenAPI. Бэкап/теги: `apndeploy_backup_20261130_142110`, `qmdm-*:pre_apn_20261130_142110`;
скрипты — `temp/apndeploy/`, разбор — `adr-010-apn-override.md` §8, правило — `.clinerules/02 §6a.2 п.8`.
Осталось: функциональный прогон в панели владельцем (включить APN → `APN applied: added=1` на
устройстве → идемпотентность → снятие тумблера: `removed=1`).)

**Последнее обновление (ранее):** 2026-11-29 (**Харденинг по AppSec-аудиту (`scan/`): MobSF + Semgrep.**
Закрыт **реальный дефект backend** — `FileUploadController` строил имя файла из недоверенного
`getOriginalFilename()` («всё после последней точки» пропускает `../`) → запись за пределами каталога
загрузки (semgrep `tainted-file-path`, **CWE-23**): введён чистый `util/SafeFileNamePolicy`
(UUID + `\.[A-Za-z0-9]{1,10}` + `resolveWithin`), `upload-apk-info` берёт фактический путь,
`upload-apk-info`/`delete` получили `@PreAuthorize('device:write')`. **Клиент:** release — **только TLS**
(`network_security_config.xml`; HTTP оставлен варианту `debug`), **подпись v1+v2+v3** (Janus), явный
`exported=true` для SIM/Shutdown-ресиверов + проверка action, удалена неиспользуемая `INJECT_EVENTS`.
Ложные срабатывания («secrets» — наши строки UI и GUID WebSocket; insecure RNG / raw SQL / MD5 —
библиотеки) разобраны с доказательствами. Backend **465** тестов, снимок API — дифф только 2 маршрута.
Разбор — `adr-009-appsec-hardening.md`, правило — `.clinerules/04 §3c`, техдолг — §4.1 (№13–16).)

**Последнее обновление (ранее):** 2026-11-28 (**Трек геолокации: наглядность + учёт разброса GPS +
привязка к дорогам (свой OSRM).** Линия трека теперь раскрашена по скорости, показывает направление,
кластеризует точки и **отдельно** показывает стоянки; участки, где данных нет, рисуются **штрихом**
(раньше соединялись сплошной линией — «заявлялся» путь, которого не было). Подготовка вынесена в
чистые функции `utils/track.ts` и проверена smoke-прогоном. Привязка к дорогам — **self-hosted OSRM**
(`docker-compose.yml`, профили `car`+`foot`, городской экстракт, расширение до страны без правок кода),
новый эндпоинт **D16a** и настройки **S9/S10**; при недоступности движка API отвечает `200` +
`source=RAW` + причина (**fail-soft**). Панель: тумблер «Привязать к дорогам» (выключен по
умолчанию), профиль Авто/Пешком, подпись результата с уверенностью. Разбор —
`activeContext.md` §0.0.101 и `adr-008-track-map-matching.md`. **Попутно:** в рабочей копии
`docker-compose.yml` был **невалидный YAML** (отступы трёх ключей `backend.environment`) —
исправлено, `docker compose config -q` → 0.)
Ранее: **Дефект №44 закрыт, выкачен на прод и ПРОВЕРЕН на устройстве (эмуляцией зон): действия геозон писали в БД из `afterCommit` ⇒ записи (строка `commands`, флаг `devices.locked`) молча откатывались; в аудите `applied`, телефон не блокировался.**
Исправление: двухфазное исполнение — `planActions(...)` пишет команду и флаги в транзакции оценки,
после коммита только публикация и аудит; `DeviceService.prepareCommandToDevice` +
`publishPreparedCommand` (`REQUIRES_NEW`). Заодно `ENABLE_KIOSK_MODE`/`DISABLE_KIOSK_MODE` получили
push-типы `enableKiosk`/`disableKiosk` и клиентскую обработку (`KioskCommandPolicy`).
**Прогон (эмуляция зон):** `commands` теперь содержит `LOCK_DEVICE`/`ENABLE_KIOSK_MODE`/`UNLOCK_DEVICE`/
`DISABLE_KIOSK_MODE` (`SENT`), `devices.test3: locked=t` + `lock_message`, на устройстве `LockActivity`
с текстом зоны; киоск включается и **держится**, выключается по `disableKiosk`.
**Найден и исправлен второй дефект:** `LockActivity` снимал lock task безусловно и гасил киоск
(правило `.clinerules/01-android-client.md` §2.16). Backend **413/413**, Android **114/114**, lint
0 errors, APK `sha256 69E1048E…`; выкатка backend — `MD5_ALL_OK (6)`, `bake exit=0`, Flyway **v35**,
0 ошибок, соседи не тронуты. Подробности — `activeContext.md` §0.0.100.
Ранее: **выкатка на прод `qmdm.qrity.kz` — ВЫПОЛНЕНО И ПРОВЕРЕНО.**
Выкачены незакатанные правки §0.0.96 (геозоны: выключенная зона срабатывала + действия не доходили
до устройства) и `frontend/src/utils/audit.ts`: **CHANGED=6, ONLY_LOCAL=1, ONLY_PROD=0**,
`MD5_ALL_OK (7)`, `bake exit=0`, backend healthy ~50 с, **Flyway остался v35** (миграций нет),
реальных `ERROR`/**0**, соседние сайты (`quirty-helpdesk-*`, `qurity-web`) **не тронуты** (Up 6 days),
аноним `/api/**` → **401**, `/actuator/health` → **200**, панель → **200**.
Бэкап `/home/qmdm/proddeploy_backup_20261127_162637`, safety-теги `qmdm-{backend,frontend}:pre_prod_20261127_162637`;
скрипты — `temp/proddeploy/`. Подробности — `activeContext.md` §0.0.99.
**Решение владельца:** раздачу **APK** через панель **не делаем** (панель не трогаем) — правки
экрана блокировки (фазы 1+2) и фикс G9 живут в клиенте, APK уже установлен на устройство;
проверка — в интерфейсе панели (геозоны). Снят риск авто-отката: версия в панели (`5.25`)
**совпадает** с локальной сборкой, поэтому клиент видит «versions match» и APK не переустанавливает;
⚠️ в панели при этом лежит **старый** файл 5.25 — при будущем бампе версии нужно загрузить актуальную сборку.
Ранее: **G9: CA переустанавливался при каждой синхронизации —
синхронизации —
исправлено (§0.0.97).** `SecurityPolicyManager.installCaCertificates` вызывал `installCaCert`
безусловно; теперь перед установкой проверяется наличие **на платформе**
(`DevicePolicyManager.hasCaCertInstalled`, API 21 — тот же разбор сертификата, что и у установки).
Пропущенный CA всё равно засчитывается как доверенный (иначе сломался бы отчёт `caCount` и
**отзыв сертификата**). Чистая логика `shouldInstallCa` + `SecurityPolicyManagerTest` (3);
**Дефект 2026-11-29 (исправлен и выкачен на прод):** сохранение конфигурации с CA-сертификатами падало
(`duplicate key … ux_configuration_certificates`) — derived-`deleteByConfigurationId` выполнял DELETE только при
flush, а Hibernate вставляет раньше удаления; теперь `@Modifying @Query(delete …)` (bulk, немедленно) +
дедупликация id + тест-«замок» `ConfigurationCertificateRepositoryContractTest` (3); проверено на стенде
(400 → 200), backend 441 тест, прод: образ 09:18, Flyway `36|t`, health UP, аноним 401.
Android-набор **92/92**, `assembleMasterRelease` + lint **0 errors**. Правило —
`.clinerules/04-security-mdm.md` §3a.2-бис, разбор — `adr-005` §5b. Ранее в тот же день —
§0.0.96 (геозоны: выключенная зона; доставка действий), §0.0.95 (просроченный JWT), §0.0.94
(дефект №43: геозона не сохранялась), §0.0.93 (выкатка G5 + журнал аудита).

**Ранее (2026-11-24):** **QR: дефект №42 (flattened component name) — ИСПРАВЛЕН.**
Ранее в тот же день: **G13 + QR-фикс + G7 — ВЫКАЧЕНО НА ПРОД.**
Выкатка `qmdm.qrity.kz`: 37 файлов, `MD5_ALL_OK`, `only_prod=0` (откатов нет), safety-теги
`pre_g13_20261124_080051`, backend healthy. **G13** — аналитика таймсерий
(`/api/stats/timeseries`, проверено: `7d`→DAY logs 4096; `24h`→HOUR, 24 точки).
**QR-фикс** — payload несёт `DEVICE_ID`/`BASE_URL`, компонент `kz.qurity.mdm.launcher.AdminReceiver`.
**G7** — код в образе; активация мониторинга — аддитивным шагом (`qmdm.metrics` в yml,
профиль `monitoring` в compose, `monitoring/**`), `compose config` → OK. Ранее:  Миграция **V33** применена (Flyway `33|true`); backend healthy. Единый раздел «Хранение данных» (`/api/settings/retention` S7/S8) — все сроки в одном месте, per-config политика остаётся переопределением. Закрыты пробелы: **`audit_log`** (365, `AuditLogRetentionJob` 05:50) и **`push_history`** (90, `PushHistoryRetentionJob` 05:55) — раньше **не ротировались вовсе**; геолокация получила **свой** срок. Устройства без конфигурации чистятся глобально. **Каскад uploads** с версиями. **Ротация Docker-логов** применена: 6 qmdm-сервисов `json-file max-size=10m max-file=5` (пересозданы только они; соседи не тронуты). UX-проверка раздела «Хранение данных» на боевом UI пройдена. Подробности — `activeContext.md` §0.0.84/§0.0.84-бис.)

Ранее (2026-11-22): **G9 — политики безопасности: CA/шифрование/VPN — реализовано, ВЫКАЧЕНО НА ПРОД `qmdm.qrity.kz` И ПРОВЕРЕНО НА УСТРОЙСТВЕ `RF8N90KMN9J`.** Миграция **V32** применена (`now at v32`); вместе с G9 выкатан текущий снимок (**MapLibre-карты**, V31 — делят файлы с G9). Найдена и закрыта **ловушка выкатки**: локальные копии **уже применённых** V29/V30 отличаются от прод-версий — их выкатка дала бы `Migration checksum mismatch`, поэтому они **исключены** (применённая миграция — источник истины). Сквозной прогон: установка CA из панели (`CA certificate installed: …`), отчёт устройства **`enc=ENCRYPTED, caCount=1`**. **Прогон нашёл РЕАЛЬНЫЙ ДЕФЕКТ №40** — удаление CA в панели не снимало его с устройства (отозванный корень оставался доверенным); исправлен (`uninstallCaCert` + учёт установленных CA в `SharedPreferences`) и **доказан на устройстве**: `CA certificate removed (revoked): 552b6d84…`. **Урок §3.0 подтверждён:** дефект виден только на живом канале. Ранее: **панель — убран блок администратора в меню, «Сертификаты» кликабельны** (§0.0.82). Подробности — `activeContext.md` §0.0.81–§0.0.83; решения — `adr-005-security-policies.md`.)

Ранее (2026-11-21): **Центрирование модалок + выкатка на прод `qmdm.qrity.kz`.** Найден и устранён дефект: `<dialog>` центрируется UA-стилем `margin: auto`, но авторское правило `@layer base { * { margin: 0 } }` (+ Tailwind preflight) его перетирало → модалки «Изменить геозону», «QR-код», «Редактировать», «Детальная информация» вставали в угол (самописные модалки «Приложений» на `flex items-center justify-center` центрировались — отсюда «а там нормально»). Фикс: явные `margin: auto` + `inset: 0` в `dialog.modal-dialog`. **Выкатка:** preflight показал, что прод уже содержал **18 из 20** файлов (правки времени/вёрстки были применены ранее при пересборке контейнеров), расходились только `index.html` и `index.css`; живой CSS до фикса — `margin_auto=0`, после пересборки frontend — **`margin_auto=1`**, `https=200`. Защищённые файлы (`docker-compose.yml`, `nginx.conf`, `application.yml`) не изменялись; соседние сайты (helpdesk, qurity-web) не перезапускались. Подробности — `activeContext.md` §0.0.79 и §0.0.79-бис.)

Ранее (2026-11-21): **Часовой пояс панели (вариант B) + мобильная вёрстка.** Диагностика: контейнеры работали в **UTC** (`TZ` пуст), боевой контур — в `Asia/Almaty`; backend хранит `LocalDateTime` (`TIMESTAMP WITHOUT TIME ZONE`), а панель **добавляла `Z`** ⇒ «Последняя активность» и статус «Онлайн» сдвигались. Исправлено: `parseServerDate` без `Z` + `toServerLocalIso` (исходящие `LocalDateTime`-фильтры), `TZ`/`PGTZ` в compose, `tzdata` в Dockerfile, инвариант — в `.clinerules/03-api-contracts.md` §1.4 и `techContext.md` §1.4. **Корректирующая миграция данных осознанно НЕ делалась** — прод уже корректен, миграция испортила бы его. Мобильные дефекты: 4 таблицы `overflow-visible` → `.table-scroll` (+`tabIndex`/`role="region"`), меню действий устройств → портал с `position: fixed` (обрезалось прокруткой), диалоги → `100dvh` + прокрутка тела (`GeofenceFormModal`: кнопка «Создать» была недоступна), QR адаптивный, `.touch-target` 44×44, `viewport-fit=cover`. Проверки: `typecheck:all` ✅, `lint` ✅, `build` ✅.

Ранее (2026-11-20): **Техдолги №37 и №38 ЗАКРЫТЫ, ВЫКАЧЕНЫ НА ПРОД И ПРОВЕРЕНЫ НА УСТРОЙСТВЕ `RF8N90KMN9J`.** Миграция **V30** применена на `qmdm.qrity.kz` (`30|30|t`, колонка `max_long_side`, ключ `remote.session.max.long.side=854`); `Flyway: now at version v30`, контейнеры `healthy`. Прогон подтвердил эффект: кадр **384×854** (длинная сторона ровно 854 вместо 1850), **36.3 КБ** вместо ~101 КБ, **2.39 fps**, **0.71 Мбит/с**; `framesSent=18` при остановке с панели (было `NULL`); E2E `PENDING → ACTIVE (0 с) → 12 кадров → ввод → CLOSED/STOP`, тикет на закрытую сессию → 409; устройство **0 FATAL**. Backend **319** тестов, Android **89**, APK 4.46 МБ; у выкатки найден **дефект процесса** (SSH-клиент обрывался по своему таймауту после bake) — устранён `nohup`-завершением (`finish.sh`). Подробности — `activeContext.md` §0.0.78. Ранее: **Техдолги №37 и №38 закрыты** — серверный счётчик кадров и ограничение кадра по длинной стороне (`maxLongSide`, V30). Ранее: **G10.4 — документация вехи сведена.** ADR-004 дополнен разделом «G10.4»: **замеры боевого прогона** (кадр **~101 КБ** вместо 26 КБ спайка — портретный экран; фактический **1.97 fps**; **1.65 Мбит/с**) + таблица расхождений «план → реализация»; обновлены `systemPatterns.md` (§6.11 — реализовано), `techContext.md` (рабочие замеры), этот файл; открыты техдолги **№37**, **№38**. Ранее: **G10 ВЫКАЧЕН НА ПРОД И ПРОВЕРЕН НА ЖИВОМ УСТРОЙСТВЕ `RF8N90KMN9J` — конвейер удалённого управления работает end-to-end.** Выкатка на `qmdm.qrity.kz` по принятому в проекте порядку (бэкап `g10_backup_20261120_062301` → 37 файлов → `MD5_ALL_OK` → safety-теги `pre_g10_…` → bake → healthy; секреты — `application.yml`, `docker-compose.yml`, `nginx.conf` — не выкатывались). **Прогон на устройстве нашёл 4 реальных дефекта, невидимых статикой, все исправлены:** (1) **push уходил в топик `qmdm/commands/<id>`**, а клиент подписан на `<id>` ⇒ сессия навсегда `PENDING` (теперь `publishPushMessage` + `SENT`); (2) **HMAC-фильтр отклонял WS-рукопожатие панели** при `REQUIRE_SIGNATURE=true` ⇒ **401** (браузер не может слать `X-Signature`; теперь `Upgrade: websocket` исключён — аутентификация в интерсепторе по одноразовому токену/тикету, +2 теста); (3) **лимит буфера Tomcat 8 КБ не применялся** (константа была «на бумаге»), реальный кадр 134 КБ рвал соединение ⇒ `ServletServerContainerFactoryBean` (2 МБ binary / 64 КБ text). **Итог E2E на проде:** `PENDING → ACTIVE (0 с) → кадр 67 691 байт JPEG=True → ввод → CLOSED/STOP`, **Device Owner сохранён**, регрессий нет (`Serial number`, `Logs are uploaded`, локации, MQTT). Backend **312 тестов**, Android **88**, lint 0, APK 4.46 МБ. Разбор — `activeContext.md` §0.0.75.) Ранее (2026-11-19): **G10.3 — панель удалённого управления (UI) реализована** — `api/remoteSessions.ts` (RT1–RT4), `hooks/useRemoteStream.ts` (кадры `Blob`→`createObjectURL` с отзывом предыдущего), `components/remote/**` (`RemoteControlPanel`, `RemoteSessionDialog`, `RemoteScreenView`, `remoteControlProtocol`), SSE `remote.session`; **найден реальный дефект безопасности в G10.2** (протаскивание выполнялось на устройстве как **набор тапов** — исправлено: `move` несёт обе точки, `up` — no-op); Android **88** тестов, frontend `tsc`/`eslint` чисто, `vite build` ✅. Ранее: **G10.1b — серверный WebSocket (R20) + замыкание конвейера клиента** (Registry/Handler/HandshakeInterceptor/Config, RT4-тикет; клиент `claim → wss → кадры`; 3 ошибки найдены и исправлены; **конвейер замкнут**). Ранее: **G10.2 — клиентская модель** (пакет `kz.qurity.mdm.launcher.remote`, тесты +40). Ранее: **G10.1 (backend)** — V29, R17–R19, RT1–RT3, аудит, SSE, watchdog (+38 тестов). Ранее: **G10.0 — спайк**: rate-limit `takeScreenshot` ⇒ 3 fps; `dispatchGesture()` возвращает `true` и при невыполненном жесте ⇒ проверка только callback'ом. Ранее: **техдолги №32 и №33 закрыты**. **Парка устройств НЕТ** — одно тестовое (`RF8N90KMN9J`). Ранее: **техдолги №30 и №31 закрыты** (проверка владельца пакета в `PluginApiService`; R8-оптимизации: APK 4.79 → 4.44 МБ), тесты 32/32, пилот — 0 FATAL. См. `activeContext.md` §0.0.77, техдолги №30–38.)
Ранее (2026-11-18): **R8 включён и проверен на пилоте** ✅ — APK **8.65 → 4.79 MB**, 2 dex → 1; пилот нашёл **два реальных дефекта** (Paho MQTT — рефлексия без consumer-правил ⇒ `ExceptionInInitializerError`; Retrofit — R8 full mode вырезал `Call<T>` ⇒ `Unable to create call adapter`), оба исправлены; добавлены `lib/consumer-rules.pro`, CI-проверки. См. `activeContext.md` §0.0.64. Ранее в тот день: **установлены 9 агент-скиллов**, обновлены правила `00–04`, найден «мёртвый» конфиг R8 (правило-пустышка + `minifyEnabled false`), **Kotlin — осознанно не переводим** (§0.0.63).
Ранее (2026-11-17): **Modern Web Guidance (Google Chrome) подключён для фронтенда** ✅ — скилл `modern-web-guidance@1.0.1` установлен в **`.agents/skills/modern-web-guidance`** (211 файлов, ~210 гайдов, Apache-2.0) установщиком `npx skills` (цель `universal: Cline, Codex, GitHub Copilot, Amp, Cursor +15`), манифест `skills-lock.json`; создано правило **`.clinerules/06-frontend-modern-web.md`** (353 строки: обязательный `search`/`retrieve`, приоритет нативных веб-стандартов вместо JS-костылей, строгая типизация React, алгоритм `legacy-scan`, синхронизация с Java DTO, безопасность, чек-лист); обновлены `00-project-rules.md` и `05-memory-bank.md`. **Препятствие:** CLI требует **Node ≥ 22**, на контуре Node 20 — обойдено портативным Node 22.23.5 в `temp/` (система не менялась). **Первый `legacy-scan frontend/src`: 10 находок в 4 гайдах**, из них функциональная — отсутствие `event.isComposing` в обработчиках Enter. См. `activeContext.md` §0.0.61.)

Ранее (2026-11-16): **B3.1 — артефакты удалённой поддержки: серверная часть выкатываема без нового APK** ✅ — миграция **V28** (`device_artifacts`, `device_file_listings` + 2 ключа `app_settings`), изолированное хранилище `/app/artifacts` (volume `artifacts_data`, интерфейс `ArtifactStorage` + `LocalArtifactStorage`), одноразовые токены выгрузки (`ArtifactUploadTokenService`: `SecureRandom`, в БД только SHA-256, constant-time), приём содержимого `POST /rest/artifacts/upload/{token}` **вне HMAC** (тело бинарное), заявка `POST /rest/artifacts/declare/{number}`, снимки каталогов `PUT /rest/plugins/devicefiles/list/{number}`, отчёт `POST …/artifact/{number}/status`, панельные AR1–AR4 (`/api/devices/{deviceId}/artifacts`, `/file-listings`, `/api/artifacts/{id}/content`, `DELETE /api/artifacts/{id}`), настройки S5/S6 (`/api/settings/artifacts`), ретеншен `ArtifactRetentionJob` (05:30), SSE `artifact.created` (ADMIN/OPERATOR), аудит `ARTIFACT`/`REMOTE_SUPPORT`; **тестов 194 → 224** (+30), Contract Guard **+10 маршрутов**, nginx-маршрут выгрузки (`proxy_request_buffering off`). Решения владельца: **скриншот только API ≥ 30** (`AccessibilityService.takeScreenshot`, тихо), `disableScreenshots=true` → **блокировать команду**, ретеншен **7 дней**; **G10 (remote control) — свой агент, после B3**; aPuppet-код **не копируем** (лицензия отсутствует, репозиторий снят). См. `activeContext.md` §0.0.54. Ранее в тот день: **геозоны на карте трека устройства (B2.5)** ✅ — `utils/geofence.ts` отбирает **применимые** к устройству зоны по серверной логике, отдельная Leaflet-панель ниже трека, переключатель видимости + легенда, deep-link `/alerts?geofenceId=...` из таблицы геозон. Ещё ранее: **геозоны и оповещения (B2) реализованы** ✅ — миграция V27, геометрия `GeofenceEvaluator` (хаверсин + ray casting), оповещения только на **переход** границы, каналы UI + webhook + email (секреты только из env), журнал с подтверждением, SSE `alert.created`, UI `/geofences` и `/alerts`, форма настроек в `/settings`. **Выкачено на прод и принято владельцем** ✅: аудит распространения кода и выгрузок — `UPLOAD`/`FILE`, `EXPORT`/`REPORT`, `DELETE`/`DEVICE_LOG`, `CREATE|UPDATE|DELETE`/`APPLICATION_VERSION`; починен латентный баг: сводка логов в отчёте упиралась в кламп панели `size ≤ 500` вместо лимита 10 000 (`DeviceLogService.exportForReport`). Выкатка: `p0audit_backup_20261116_142342`, теги `pre_p0audit_20261116_142342`, md5 15/15 OK, backend healthy. См. `activeContext.md` §0.0.49–0.0.54)

---

## Клиент: accessibility-сервис разрешает себя в списке сторонних сервисов (2026-12-23) — ✅ ВЫКАЧЕНО (APK на тестовом устройстве)

Внешний рецепт (`temp/решение.txt`) «выдать себе `WRITE_SECURE_SETTINGS` через Device Owner и включить
accessibility» проверен по AOSP и **отклонён**: `setPermissionGrantState` принимает только runtime-разрешения
(`isRuntimePermission` = `protectionLevel == dangerous`), для `WRITE_SECURE_SETTINGS`
(`signature|privileged|development`) платформа возвращает `false` и ничего не делает — и в
`android-10.0.0_r1` (стр. 11764), и в `android-14.0.0_r1` (стр. 17099). Значит на Android 10+ рецепт
нерабочий; право по-прежнему выдаётся один раз `adb shell pm grant …` (§2.13 `01-android-client.md`).
Внедрена **единственная валидная часть**: `AccessibilityServiceHelper.ensurePermittedAccessibilityService()`
(`setPermittedAccessibilityServices`, Device Owner, API 21+) — перед включением сервиса клиент добавляет
в список разрешённых **свой пакет** и пакеты уже включённых сервисов (требование платформы, иначе вызов
вернёт `false`); `null` («разрешить все») **не передаётся никогда** (это сняло бы защиту). `uses-policy`
в `device_admin.xml` политике не требуется (AOSP: `isDefaultDeviceOwner || isProfileOwner`).
Чистая логика — `permittedAllowlist()` / `isPackageToken()`, +6 JVM-тестов (**385/0/0**, в
`AccessibilityServiceHelperTest` 13 → 19); lint **0 ошибок**; R8-сборка ✅ (APK `app-master-release.apk`,
MD5 `e6eeb5856896079b691357936c8cff96`). Прогон на `RF8N90KMN9J`: сервис выключен вручную → после
перезапуска лаунчера `Accessibility service enabled programmatically (screenshot support)`,
`capabilities=161`, DO сохранён, 0 WARN/FATAL. Ветка setter'а (ограниченный список) на Android 12 не выполнялась, **закрыта сквозным прогоном на Android 10
(`RF8NA0A7SPB`, API 29, 2026-12-23)**: `dpm`/`cmd accessibility` списком не управляют, поэтому проверка
сделана временным зондом-Device Owner'ом (`--ez qmdm_probe_accessibility true`) — он создаёт предусловие,
вызывает `ensurePermittedAccessibilityService` и в `finally` возвращает состояние:
`permitted_before=null` → отказ платформы, пока сервис включён (`Cannot set permitted accessibility services,
because it contains already enabled accesibility services` — правило подтверждено эмпирически) →
`restricted_set=true` (`permitted=[]`) → **`ensure_permitted=true`, `permitted_after=[kz.qurity.mdm.launcher]`** →
`ensure_enabled=true` → `restore_permitted=true`, `final permitted=null`. Зонд удалён, пересобранный APK
**байт-в-байт** совпал с выкаченным (MD5 `e6eeb5856896079b691357936c8cff96`); на устройстве сервис включён
(`capabilities=33` — на API 29 без флага снимка), DO сохранён, FATAL нет. Побочно: в конце
`MainActivity.java` найден и удалён дублирующийся обрывок `createFileFromTemplate` (артефакт правки, в HEAD
его нет; сборка из-за него падала) — итог сверен, APK совпал байт-в-байт. Разбор — `temp/решение-адаптация.md`, `activeContext.md` (раздел 2026-12-23).


## Документальный техдолг: устаревшие записи приведены к факту (2026-12-23) — ✅ сделано

Аудит техдолга показал, что часть «правил» и «карт» проекта описывала состояние **до** закрытия дефектов —
такие записи читаются в начале каждой задачи и вводят в заблуждение. Сверено с кодом и исправлено:

| Документ | Что было (устаревшее) | Что стало (факт) |
|---|---|---|
| `.clinerules/04-security-mdm.md` §4.1 | `REQUEST_SIGNATURE`, `LIBRARY_API_KEY`, `qmdm.security.shared-secret` — «**В коде**» | «Только `local.properties`» / «Только env `${QMDM_SHARED_SECRET}`» (техдолг №1–№3 закрыт 2026-11-12) + **честный остаток:** compile-time константа извлекается из APK, закрывается серверной проверкой владения устройством |
| `.clinerules/04-security-mdm.md` §3b | «известный техдолг … захардкожены» | «секреты клиента обфускация не защищает» (без ложной ссылки на захардкоженность) |
| `.clinerules/04-security-mdm.md` §5.3 | «текущий `HmacSHA1` — известный техдолг» | «только `HmacSHA256`» (`HmacSignatureValidator`, `HMAC_ALGORITHM = "HmacSHA256"`; техдолг №4 закрыт) |
| `.clinerules/01-android-client.md` §1.3 | «секреты захардкожены в `app/build.gradle`» | фактическое место (`local.properties`) + остаточный риск APK-константы |
| `.clinerules/02-server-backend.md` §4.2 | «**Следующий свободный номер — V31**» (фактически миграций 61!) | «V62» + ⚠️ **обязательная фактическая проверка номера командой** перед созданием миграции — иначе Flyway сломается на занятом номере |
| `memory-bank/techContext.md` §5.1 | «файлы — по MD5-контрольной сумме» | SHA-256 (техдолг №18 закрыт 2026-11-29; совместимость по длине значения) |
| `memory-bank/techContext.md` §5.2 | 5 «известных рисков» как открытые (секреты в коде, HMAC-SHA1, `allow_anonymous`, CORS) | статусы закрытия с датами + остаток по секретам в APK |
| `memory-bank/stateful-api-audit.md` §4.1 | «`autoSetAccessibilityPermission` перезаписывает список» (открытое замечание) | **закрыто:** метод объединяет список, пишет только при изменении, подтверждает чтением (+ `ensurePermittedAccessibilityService`, 2026-12-23); открытым осталось только замечание по ориентации |
| `memory-bank/progress.md` §4.3 | таблица с №39 **вставлена дважды** | дубликат удалён |
| `memory-bank/progress.md` №47 | «**Остаток:** регенерация baseline» | ✅ регенерация выполнена 2026-12-16 (`0 errors / 0 warnings`, UTF-8 без BOM) |
| `memory-bank/progress.md` №35 | «остаток: ввод текста не проверен — закрывается в G10.2» | формулировка приведена к факту: `ACTION_SET_TEXT` **остаётся непроверенным в бою** (спайк — без узла в фокусе; прогон G10 подтвердил кадры/жесты/клавиши) — это **реальный** открытый пункт проверки |
| `memory-bank/progress.md` §5 | «G9 — осталось: прогон на устройстве и выкатка»; «[ ] правило логирования для dev» | прогон выполнен 2026-11-22 (на нём закрыт дефект №40), выкатка — §2/ADR-005; логирование dev — ✅ 2026-12-10 (2б) |

**Проверки:** правки только документация (код, миграции, конфиги не менялись — прогон на устройстве не требуется);
каждое утверждение сверено с кодом: `app/build.gradle` (`secretOrDefault` + `local.properties`),
`application.yml` (`${QMDM_SHARED_SECRET}`), `HmacSignatureValidator` (`HmacSHA256`),
`SystemUtils.autoSetAccessibilityPermission` (merge + read-back), каталог `db/migration` (последняя — **V61**).

## Де-блоат: «пакета нет на устройстве» больше не даёт WARN-шум (V59/V57, 2026-12-23) — ✅ ВЫКАЧЕНО (APK на Android 10)

**Симптом (RF8NA0A7SPB, Android 10, Device Owner):** на каждой синхронизации 4 одинаковые `WARN` —
`App hide skipped (not installed)` ×2 и `Failed to suspend application <pkg>: <pkg>` ×2 для
`com.samsung.android.cmfa.framework` / `com.samsung.cmfa.AuthTouch`. **Причина:** пакетов на устройстве
**нет вообще** (`pm list packages -u` пуст) — пресет де-блоата составлен на парк, а не на модель;
второй `WARN` — необработанное `NameNotFoundException` из `dpm.isPackageSuspended(...)` (AOSP: «@throws
NameNotFoundException if the package could not be found»), т.е. состояние выдавалось за событие и
повторялось каждые 15 минут. **Решение:** новый `helper/AppSkipReporter` (сообщение о пропущенных —
**один раз на изменение**, уровень `WARN` осознанно; сравнение — чистая `AppHidePolicy.newlyReported`,
+3 теста); `AppSuspendManager` читает состояние **до** и **после** вызова («пакета нет» → пропуск,
«уже приостановлен» → восстановление учёта, «приняла и не применила» → `WARN` R5; исчезнувший пакет
вычищается из учёта); `AppHideManager` подтверждает скрытие платформой (`setApplicationHidden` +
`isApplicationHidden`) вместо `getPackageInfo` (ложное «not installed» — дефект 2026-12-20); сводка
`App suspend policy: …` — только при фактических изменениях. **Проверки:** тесты **388/0/0**
(`AppHidePolicyTest` 12, `AppSuspendPolicyTest` 8), lint **0**, R8 ✅, APK MD5 `65666d05a3d65ae7153c71b1a36341af`;
прогон на `RF8NA0A7SPB`: после установки — по одному `WARN … skipped (not installed)` на пакет и **ноль**
строк `Failed to suspend application`, на следующей синхронизации — **ноль** сообщений (при выполненном
`Configuration updated`), DO сохранён, FATAL нет. Оговорка: ветка `AppHideManager` на стенде в этот прогон
не выполнялась (пакеты уже в её учёте с прежней сборки) — закрыта юнит-тестами. Документы — правила
`01-android-client.md` §2.35, `plan-suspend-hidden-apps.md` §7/§8/**§12**, `plan-app-hidden.md` §4/§6/§8,
`plan-samsung-debloat.md` **§17**.

## 1. Сводный статус по компонентам

| Компонент | Статус | Комментарий |
|---|---|---|
| Backend (REST API /api) | ✅ Работает | JWT + роли, CRUD устройств/конфигураций/приложений/групп |
| Backend (REST /rest для Android) | ✅ Работает | Enrollment, sync, приёмы логов/**локаций**/инфо, подтверждения команд, **HMAC-SHA256 подпись**; геолокация сохраняется в `device_locations` (V22); **артефакты B3** (`/rest/artifacts/declare|upload`, `/rest/plugins/devicefiles/**`) — приём содержимого выведен из HMAC-проверки (бинарное тело), авторизация одноразовым токеном |
| Тесты backend | ✅ Есть | **406 тестов** (JUnit 5 + Mockito): подпись HMAC (валидатор + фильтр), санитизация `mainApp`/`lockMessage`, маппинг команд, **событийный слой SSE**, **аудит-сервис**, **отчёты** (CSV), **геолокация**, **настройки + обработчик ошибок + пользователи**, **compliance-оценка** (`ComplianceEvaluator`), **ретеншен логов**, **геозоны и оповещения** (`GeofenceEvaluator` 14, `GeofenceMonitorServiceTest` 13, `GeofenceActionPolicyTest` 11, `GeofenceActionExecutorTest` 7, `AlertSettingsServiceTest` 8), **артефакты B3** (`ArtifactServiceTest` 11, `LocalArtifactStorageTest` 6, `ArtifactUploadTokenServiceTest` 5, `DeviceFileServiceTest` 9), **G10** (`RemoteSessionRegistryTest` 11, `RemoteSessionHandshakeInterceptorTest` 12, `RemoteSessionWebSocketHandlerTest` 5, `RemoteSessionServiceTest`, `RemoteSessionTokenServiceTest`, `RemoteControlPolicyTest`), **Contract Guard** (`ApiSurfaceSnapshotTest`, `BuildInfoContractTest`) |
| CI (GitHub Actions) | ✅ Есть | `.github/workflows/ci.yml`: backend (compile + test + bootJar), frontend (`npm ci` + **typecheck:all** + lint **блокирующий** + build), android (:lib assemble + :app assemble/lintVital; полный lint — информационно) |
| Инструменты разработки фронтенда | ✅ **Modern Web Guidance подключён (2026-11-17)** | Скилл Google Chrome `modern-web-guidance@1.0.1` в **`.agents/skills/modern-web-guidance`** (211 файлов, ~210 гайдов, Apache-2.0, установлен через `npx skills`), манифест `skills-lock.json`; правило **`.clinerules/06-frontend-modern-web.md`** обязывает `search`/`retrieve` перед UI-кодом и отдаёт приоритет нативным веб-стандартам. **Node 22.23.5 установлен системно** (`winget`, §0.0.61-бис). Находок `legacy-scan`: **10 → 2** (мёртвый CSS + IME-safe Enter + скроллбар). См. `activeContext.md` §0.0.61, §0.0.61-бис |
| UI-модернизация панели | ✅ **Выполнена 2026-11-17 (P0/P1/P2/P5)** | **P0:** IME-safe Enter — `utils/keyboard.ts` (`onEnterSubmit` проверяет `nativeEvent.isComposing`; в `@types/react` свойства нет, только deprecated `keyCode`) в `AlertSettingsForm` и `DeviceLogs` — реальный дефект: при вводе иероглифов Enter отправлял форму недонабранным. **P1:** все **8** модалок → нативный `<dialog>` + `showModal()` (+ `hooks/useModalDialog.ts`, CSS `dialog.modal-dialog` + `::backdrop` + `overscroll-behavior: contain`): появились inert-фон, удержание фокуса, top-layer, `Esc`/back-gesture, возврат фокуса (было: 0 `role="dialog"`, 0 обработчиков `Esc`). `role`/`aria-modal`/focus-trap/`Esc`-обработчик намеренно НЕ добавлены (гайд запрещает). **P2:** стандартные `scrollbar-color`/`scrollbar-width` + WebKit-fallback под `@supports not`. **P5:** убран дубль `import './index.css'` из `App.tsx`. Условия безопасности сохранены (`closedby` не `any`; `autoFocus` на «Отмене» при удалении). Проверено: `tsc` 0, `eslint` 0, build OK. См. `activeContext.md` §0.0.61-бис |
| Гигиена репозитория | ✅ **Исправлена 2026-11-17** | `.gitignore` **не отслеживался** — репозиторий был без защиты; широкий `*token*` **прятал рабочие исходники** (`ArtifactUploadTokenService.java` + тест, 2 файла Paho), `.ssh/id_ed25519` не игнорировался, `.claude/` дублировал `.agents/` (junction), android `/build` вместо `build/` давал 1502 артефакта. Итог: untracked 2506 → 0, два коммита (`d61ffd1`, `b83eeb0`). См. `activeContext.md` §0.0.62 |
| Мёртвый CSS во фронтенде | ✅ **Вычищен 2026-11-17** | Удалены `styles/globals.css`, `styles/theme.css`, `App.css` — **никем не импортировались**. Попутно найдена и устранена **реальная поломка**: `animate-pulse-slow` (используется в `Login.tsx`) был определён только в мёртвом файле → анимация не работала; перенесён в `index.css` как утилита Tailwind 4. Проверено: класс в собранном CSS 3 вхождения (было 0) |
| Блокировка устройства | ✅ Работает | Команды lock/unlock, **причина блокировки per-device** (`devices.lock_message`), идемпотентный показ экрана (без мигания и «too many start request»), динамический текст через `setDeviceOwnerLockScreenInfo`. **2026-11-27:** экран блокировки стал «неубиваемым окном» — lock task с `LOCK_TASK_FEATURE_NONE`, `setStatusBarDisabled` (+immersive +оверлеи-заглушки), перехват `BACK/HOME/APP_SWITCH/MENU`, кнопка UNLOCK удалена; общесистемные настройки восстанавливаются при разблокировке (`activeContext.md` §0.0.98) |
| Сброс PIN / factory reset | ✅ Работает (Direct Boot) | `RESET_PASSWORD` (reset-token) и `WIPE_DEVICE` (`dpm.wipeData`) выполняются в locked-режиме; опасные команды ограничены `ROLE_ADMIN` + аудит-лог; подтверждение в панели (для wipe — слово `СБРОС`). **Фикс:** reset-token больше не уничтожается повторной выдачей (`initPasswordReset` идемпотентен) |
| Киоск-политики (lock task) | ✅ Работает | Исправлена маска `setLockTaskFeatures`; блокировка клавиши Recents; поле «Основное приложение» (`mainApp`) доступно в панели. **2026-11-27:** маска вынесена в чистую `KioskFeaturePolicy` (общая для киоска и экрана блокировки, +8 тестов) — единый источник истины, больше нет дублирования логики (`activeContext.md` §0.0.98) |
| Панель: валидация `mainApp` | ✅ Работает | Bean-validation на DTO + `sanitizeMainApp` в сервисе; ошибки — 400 с единым форматом |
| Backend (MQTT-публикация) | ✅ Работает | Команды через `MqttPublisher` |
| PostgreSQL + Flyway | ✅ Работает | V1..**V38** в репозитории; на проде **V25–V36 применены** (V29 — `remote_sessions`, G10; **V30** — `max_long_side`, техдолг №38; **V36** — метаданные фикса геолокации, `36\|36\|t`); **V37** (дерево групп) и **V38** (бэкфилл `devices.version`) — применены на стенде (`37\|37\|t`, `38\|38\|t`), на прод **не выкачены** |
| Группы: дерево компаний и проектов | ✅ **ВЫКАЧЕНО НА ПРОД `qmdm.qrity.kz` (2026-11-29)** — Этапы 1–3 закрыты, UI проверен в браузере | **V37**: индекс по родителю, уникальность имени **в пределах родителя**, `default_configuration_id`, корень `My Company` (`parent_id` + FK существовали с V1, но не использовались — схему «включать», а не переделывать). `GroupDTO` (+`parentId`/`parentName`/`path`/`subtreeDeviceCount`/`children`), `POST /api/groups/{id}/move` (**ADMIN**), мутации групп — ADMIN, у устройств — `includeDescendants` (по умолчанию `false`), enrollment по пути (`groups: "My Company/Sales Devices"`) + конфигурация узла. Чистая `GroupTreePolicy` (цикл/глубина 10/поддерево/резолв пути), тесты: policy **9** + service **7** (всего **457**). **Панель:** страница-дерево (раскрытие, путь, счётчики, «добавить компанию/подгруппу, изменить, переместить, удалить»), диалоги на нативном `<dialog>`, единый `GroupSelect` в формах устройства/геозоны/push, галочка «включая подгруппы» в фильтре устройств; `tsc`/`eslint`/`build` — 0. **Прод:** 32 файла (`ONLY_PROD 0`), **Flyway 36→37→38**, health `UP`, панель 200, аноним 401, `devices.version` NULL **0 из 3**, бандл `index-BtjBdXHG.js`; теги `pre_groups_20261129_163547`. **UI-проверка (стенд, 9/9):** дерево, создание компании/подгруппы, перенос, отказ удаления непустого узла (409), фильтр с подгруппами. **Попутно исправлены 2 реальных дефекта:** D10 «привязка к группе» не работала вовсе (контроллер без транзакции → `merge` с пустым `@Version`) и `devices.version = NULL` ломал commit (**V38**) |
| Удалённое управление (G10) | ✅ **Реализовано, выкачено и проверено на живом устройстве (2026-11-20)** | Полный pipeline: R17–R20 (`wss`), RT1–RT4, клиент (`kz.qurity.mdm.launcher.remote`, FGS id 114), панель (`components/remote/**`). Сквозной прогон на боевом контуре: `PENDING → ACTIVE (0 с) → 12 кадров (384×854) → ввод → CLOSED/STOP`, `framesSent=18`. Замеры после №38: кадр **36.3 КБ**, **2.39 fps**, **0.71 Мбит/с** (до — ~101 КБ / 1.97 fps / 1.65 Мбит/с). Разбор — `adr-004` §«G10.4-бис»/§«G10.4», `activeContext.md` §0.0.78/§0.0.75 |
| Redis / RabbitMQ | ✅ Подняты | Кэш и потоки `device.commands`/`device.events` |
| Frontend (панель) | ✅ Работает | Dashboard, устройства, конфигурации, логи, push, группы; **живое обновление через SSE** (`api/events.ts` + индикатор «Live» в `MainLayout`), polling — только страховка; **геозоны и оповещения** (`/geofences` с картой-редактором, `/alerts` с фильтрами/подтверждением); **слой геозон на карте трека устройства** (B2.5 — показываются только зоны, применимые к устройству); **`tsc` чист (0 ошибок)**, `npm run lint` — **0 проблем** (было 89), скрипт `npm run typecheck` |
| Android-клиент | ✅ Работает | Лаунчер, киоск, конфигурации, WorkManager-задачи, MQTT; **Direct Boot** — push-канал и `reboot` работают в locked-режиме; **краш после `USER_UNLOCKED` устранён** (NPE в `LocationSender`); **NPE в `SimChangedReceiver` устранён** (проверено на живом устройстве) |
| Загрузка изображений (Glide) | ✅ Работает | Picasso → Glide 4.16.0; подпись запросов и `TRUST_ANY_CERTIFICATE` сохранены |
| Удалённое логирование | ⚠️ Зависит от настройки | Требует заданного правила в конфигурации |
| Detailed info | ✅ Реализовано | `DetailedInfoWorker` (15 мин) + ретеншен-джоб |
| Геолокация | ✅ **Реализовано и выкачено (2026-11-14)** | Клиент выгружает ✅ → сервер сохраняет в `device_locations` (V22) ✅ (сквозная проверка на проде пройдена: `test3` шлёт точку **ровно каждые 60 с**, `saved 1`); `LocationService` (валидация + лимит пачки), `GET /api/devices/{deviceId}/locations` (+`/latest`), `LocationRetentionJob`, вкладка «Геолокация» в карточке устройства. Техдолг №19 закрыт (фикс контракта — техдолг №22). **Карта трека (D16) — выкачено на прод 2026-11-16** |
| Трек: наглядность и разброс GPS | ✅ **Реализовано (2026-11-28)** | Линия раскрашена по скорости, стрелки направления (своё изображение — в растровом стиле нет глифов), точки с кластеризацией, круги стоянок (размер = длительность), **штриховые участки «нет данных»**; чистые функции `utils/track.ts` (выбросы, стоянки, сглаживание **по непрерывным участкам**, сегменты со скоростью/разрывом), метрики скорости/стоянок/разрывов, легенда. Пороги: 200 км/ч, 10 мин/3 км, 40 м/3 мин, 4 м. Проверено smoke-прогоном (в т.ч. вырожденные входы). **После поездки владельца (2026-11-28) найден и устранён корень «сильного разброса»:** клиент отправлял ПЕРВЫЙ фикс интервала, а им почти всегда оказывался сетевой (±100 м, измерено: средняя точность 110 м, скорость/курс пусты) — теперь `LocationFixPolicy` + `LocationSender` выбирают САМЫЙ ТОЧНЫЙ фикс интервала (Android 120/120 тестов, 6 новых); панель дополнительно масштабирует радиус стоянки по медианной точности (`accuracyScaledStopRadiusM`). **Панель выкачена на прод 2026-11-29** (дифф 1 файл, бэкап + тег `qmdm-frontend:pre_trackfe_20261129_073311`, новый бандл `index-BX3ZzpLi.js`, панель 200, аноним 401). Попутно устранён **скрытый дефект сборки**: `npm ci` на alpine не ставил `@tailwindcss/oxide-linux-x64-musl` (npm/cli#4828), это маскировал кэш слоёв buildkit — в `frontend/Dockerfile` теперь проверка нативного бинарника и обход (репозиторий + прод) |
| Трек: привязка к дорогам (map matching) | ✅ **ВЫКАЧЕНО НА ПРОД `qmdm.qrity.kz` (2026-11-28)**; движок на проде выключен по ресурсам, APK для телефона собран и ждёт публикации | **Self-hosted OSRM** (compose-профиль `matching`, профили `car`+`foot`, городской экстракт → расширяемо до страны), эндпоинт **D16a** `GET …/locations/track/snapped`, настройки **S9/S10** (`map.matching.*`), fail-soft (`200` + `source=RAW` + `reason`), кэш LRU, метрика `qmdm.mapmatching.requests`. Панель: переключатель (по умолчанию **выключен**), профиль Авто/Пешком, подпись «привязано N из M точек». **Привязка — представление, не данные: точки в БД не меняются.** Разбор — `adr-008-track-map-matching.md`; руководство — `osrm/README.md`. **Стенд:** графы car 841 МБ / foot 1179 МБ, сквозной D16a проверен (`SNAPPED` 168/181 driving, 160/181 walking); **найден и закрыт дефект счётчика `matchedPoints`** (считал вершины линии: «692 из 181»); критерий показа — **доля привязанных точек ≥ 0.5** (уверенность OSRM занижается на плотных треках: 0.98 на 3 редких точках против 0 на реальном треке). **Прод:** выкачаны backend+frontend (26 файлов, **Flyway 35→36**, панель 200, аноним `/api` → 401, safety-теги `pre_track_20261128_165031`); **движок не ставился** (2 ядра / 1.9 ГБ ОЗУ / 6.5 ГБ диска — страновой граф дал бы OOM). Открыто: **решение по движку на проде** (городской датасет — по **Астане**, где физически телефон / отдельный сервер / ресурсы); **проверка `speed`/`bearing`** — требует движения с GPS-фиксом (на стоящем устройстве провайдер их не отдаёт); **публикация версии 5.26 в панели** для массового обновления устройств (на телефон APK уже установлен вручную по USB и проверен: `accuracy` доходит, среднее 99.9 м) |
| Аудит действий администратора | ✅ **Реализовано (2026-11-14), расширено и выкачено (2026-11-16)** | Таблица `audit_log` (V23), `AuditService.record()` (`REQUIRES_NEW`, IP, JSONB без секретов), `GET /api/audit` (ADMIN), страница `/admin/audit`; покрыты CRUD устройств/конфигураций/групп/приложений, команды, push, подтверждения с устройства, **пользователи, настройки, версии приложений (`APPLICATION_VERSION`), загрузка/удаление файлов (`UPLOAD|DELETE`/`FILE`), очистка логов (`DELETE`/`DEVICE_LOG`), выгрузка отчётов (`EXPORT`/`REPORT`), авто-ротация логов (scope `retention`)**. Прод-проверка: в `audit_log.details` секретов **0** |
| Compliance-политики (соответствие) | ✅ **Реализовано 2026-11-16**, расширено G9 | Миграция **V26** (`configurations.compliance_*`, `devices.compliance_status\|violations\|checked_at`, индекс `idx_devices_compliance`); `ComplianceEvaluator` — чистая логика, **10 кодов** нарушений (API level, GPS/Wi-Fi выключены, Bluetooth/USB включены, низкий заряд, отсутствие связи + **G9: `ENCRYPTION_DISABLED`, `VPN_NOT_ACTIVE`, `CERT_MISSING`**); `ComplianceService` (оценка при приёме detailed info, enrollment, смене конфигурации, отчёте безопасности, `reevaluateAll`); `ComplianceEvaluationJob` (ежечасно); фильтр `?compliance=`; отчёт `GET /api/reports/compliance`; UI: колонка «Соответствие» + фильтр + чип. **2026-11-30: критерий `USB_STORAGE_ENABLED` исправлен** — теперь это «USB-накопители **не заблокированы** на устройстве» (`configurations.usb_storage != true`), а не legacy-флаг `usb_mass_storage_enabled` из detailed info: тот не отражал ни подключение накопителя, ни факт блокировки и давал **ложное «соответствует»** (найдено на проде у `test3`: USB разрешён, а требование «запрещать USB-накопители» включено). **ВЫКАЧЕНО НА ПРОД 2026-11-30** (только backend, образ `sha256:ac0607e3…`; `panel=200`, `anon_api=401`, Flyway `38`): часовой джоб в **09:15** пересчитал — **`test3`: `OK` → `VIOLATION` (`USB_STORAGE_ENABLED`)** ✓. Подпись кода в панели («USB-накопители не заблокированы») осталась на прежнем образе фронтенда — косметика, не выкатывалась |
| Политики безопасности (G9) | ✅ **Выкачено на прод и проверено на устройстве (2026-11-22)** | Миграция **V32**: `managed_certificates` (публичные CA), `configuration_certificates`, `configurations.security_*`/`vpn_*`, `devices.security_*`. Панель: `/api/certificates` (C1–C4, загрузка/удаление — **только ADMIN**, аудит `CERTIFICATE`), страница «Сертификаты», блок «Безопасность» в форме конфигурации. Контур устройств: R21 `/rest/devicesecurity/public/{number}` + раздача CA в `ServerConfig.caCertificates`. Клиент: `SecurityPolicyManager` (сверка SHA-256 → `installCaCert`, снятие отозванных `uninstallCaCert`, VPN always-on/lockdown с защитой при отсутствии пакета, отчёт). Прогон `RF8N90KMN9J`: `CA certificate installed`, отчёт `enc=ENCRYPTED caCount=1`. **Дефект №40 закрыт и доказан.** Разбор — `adr-005-security-policies.md` |
| Версия сборки | ✅ **Реализовано 2026-11-16 (B5′.4)** | `springBoot { buildInfo() }` → `META-INF/build-info.properties` в `bootJar`; `GET /actuator/info` отдаёт **только** build-info (`management.info.defaults.enabled: false`, per-element `build.enabled: true` имеет приоритет); защита от отката — `BuildInfoContractTest` (4 теста). Требует аутентификации, nginx не проксирует |
| Живое обновление панели (SSE) | ✅ **Выкачено на прод (2026-11-15)** | `GET /api/events/stream` (SSE, `SseEmitter`) + `POST /api/events/ticket` (одноразовый тикет, TTL 30 с); событийный слой `com.qmdm.event` (публикация **после коммита**, fan-out с фильтрацией по authority, heartbeat 25 с, лимит 5 соединений/пользователь); инвалидация кэшей React Query без перезагрузки. **Проверено локально (11 проверок) и на проде**: `SSE fan-out: location.created delivered=1` от реального `test3`, активные подписки панели, `nginx -t` ok, HMAC-строгий режим не нарушен. Откат: `qmdm-*:predeploy_20261115_071430` + `/home/qmdm/deploy_backup_20261115_071430` |
| Отчёты (CSV) | ✅ **Реализовано (2026-11-14)** | `ReportService` + `GET /api/reports/{inventory,commands,logs-summary,audit}` (UTF-8 BOM, разделитель `;`, защита от формул Excel); страница `/reports` |
| QR-provisioning | ✅ Реализовано | `DeviceQrController` + `ApkSignatureService` |
| Безопасность (HMAC/JWT) | ✅ Работает | **HMAC-SHA256** (был SHA-1), constant-time сравнение, **строгий режим на проде включён** (`require-signature: true` — неподписанные `/rest/**` → 401; клиент реально подписывает), секреты только в env; `allow_anonymous false` в Mosquitto; CORS сужен |

Легенда: ✅ работает · ⚠️ работает с ограничениями · ❌ не реализовано · 🚧 в работе

---

## 2. Что уже работает (детально)

### 2.1. Управление устройствами

- Регистрация/enrollment устройства по `deviceId` (IMEI / серийник / введённое значение).
- Список устройств с фильтрами (группа, конфигурация, поиск по name/deviceId/model/manufacturer).
- Карточка устройства: info (JSONB), detailed info, статус, `lastSeen`, привязка к конфигурации/группе.
- Импорт устройств (CSV) и bulk-операции с группами.
- Удаление, блокировка (`locked`), назначение конфигурации.

### 2.2. Конфигурации

- CRUD конфигураций: общие параметры, киоск-политики, дизайн, приложения, файлы,
  настройки приложений, действия, правила логирования.
- Полная замена дочерних коллекций при обновлении (`ConfigurationService`).
- Валидация `packageId` правил логирования (check-констрейнт `chk_logging_rules_package_id` в БД
  + regex на сервере + regex в UI).
- **Дизайн по умолчанию** («Использовать дизайн по умолчанию») — фон `#000000`, текст `#ffffff` (2026-12-10):
  панель подставляет эти значения, миграция **V44** переводит на них существующие конфигурации, которые пользуются
  режимом «по умолчанию»; клиентские fallback выровнены (`res/values/colors.xml`, цвет заголовка в `MainActivity`).
  План — `memory-bank/plan-design-defaults-and-mobile-ip.md`.
  **Выкатка V44+панель подготовлена 2026-12-10** (`temp/designdeploy/apply.sh`; ожидаемо flyway **v44**,
  чанк панели `ConfigurationForm-*.js` md5 `527ea9ca3783430ebea6b0e2fa75a257`) — запускает владелец.

### 2.3. Приложения и файлы

- Каталог приложений с версиями (`application_versions`), загрузка APK, вычисление SHA-256 подписи.
- Раздача файлов через `/files/**` (nginx → backend).
- Контроль целостности загруженных файлов по MD5 на клиенте.

### 2.4. Команды и push

- Создание команд в БД (`Command` со статусами PENDING → SENT → …).
- Доставка: MQTT-уведомление + short-polling `GET /rest/notifications/device/{number}`.
- Подтверждение с клиента: reset / reboot / password reset.
- Push-сообщения с историей (`push_history`, раздел панели «Push-сообщения»).
- **Команды lock/unlock/reboot — проверено сквозным прогоном (2026-12-10, `RF8N90KMN9J`):** панель → push (`Got Push Message, type reboot`)
  → клиент (`Rebooting by a Push message` через `RemoteLogger`, затем `dpm.reboot`); экран блокировки показан и снят
  (`showLockScreen skipped: already shown` / `LockActivity: Unlocked, restoring launcher`); после ребута `uptime` 183 839 → 116 c,
  Device Owner и киоск (`LauncherAlias`) восстановлены, Direct Boot обработан, очереди логов слились (5 батчей, 0 отказов), негативных строк нет.


### 2.5. Телеметрия

- Удалённые логи (см. §3 — зависит от правил).
- **Удалённые логи — проверено сквозным прогоном (2026-12-10, `RF8N90KMN9J`):** 25 записей / 6 батчей
  (`unsent items: 2 → 3 → 10 → 9 → 1 → 0`), ни одного `Failed to upload`; удаление из очереди происходит только
  после HTTP 2xx, поэтому «N → 0» = записи приняты сервером. **Эксплуатационный инвариант:** без активного правила
  логирования в конфигурации клиент **молча** не отправляет ничего (`RemoteLogger.postLog` кладёт в очередь только при
  `LogConfigTable.match`; другого пути записи в таблицу `logs` нет). Правило «INFO» пропускает ERROR+WARN+INFO и режет DEBUG/VERBOSE.

- Detailed info: сбор на клиенте, выгрузка, хранение с ретеншеном.
- Геолокация: очередь на клиенте ✅ → выгрузка ✅ → **серверное хранение ✅** (`device_locations`,
  `LocationService`, см. `.clinerules/03-api-contracts.md` R8, D14, D15).
- Dashboard-статистика (`StatsService`, `DashboardStatsDTO`) — 7 счётчиков устройств/команд.

### 2.2a. Коды ответов API (исправлено 2026-11-15, выкачено на прод)

- **Было:** `GlobalExceptionHandler` имел единственный `@ExceptionHandler(RuntimeException.class)`
  с жёстким `HttpStatus.BAD_REQUEST`. Так как `ResponseStatusException` наследует
  `RuntimeException`, **весь** `/api/**` отдавал `400` вместо заявленных `404`/`409`/`403`.
- **Стало:** добавлен `@ExceptionHandler(ResponseStatusException.class)` →
  `ResponseEntity.status(ex.getStatusCode())`, сохраняющий объявленный код.
  Локальный обработчик контура устройств (`HmdmPublicApiController`) сохранил приоритет.
- **Проверено на проде:** `GET /api/admin/users/{нет}` → `404`, дубликат → `409`,
  опасная команда без ADMIN → `403`; формат `{"message","status"}` не изменился.
- **Регрессия:** `GlobalExceptionHandlerTest` (5 тестов); всего **99 тестов, 0 падений**.

### 2.5c. Управление пользователями панели (2026-11-15)

- **Контур:** `/api/admin/users` — только `ROLE_ADMIN` (правило `/api/admin/**` в
  `SecurityConfig` + `@PreAuthorize` на классе).
- **Операции:** список с поиском, создание, изменение (email/ФИО/роли/enabled),
  сброс пароля, удаление. Логин неизменяем, пароль — только отдельным сбросом.
- **Инварианты (`UserService`):** нельзя удалить/отключить/разжаловать себя; нельзя
  оставить систему без администратора (`countByRoles_Name("ROLE_ADMIN") <= 1`);
  роли — только из справочника `roles`; пароли — BCrypt без логирования и без возврата в DTO.
- **Безопасность:** `UserDto` не содержит поля пароля; `Role.permissions` закрыт
  `@JsonIgnore`; в аудите — только `username`/`enabled`/`roles`.
- **UI:** страница `/admin/users` в разделе «Администрирование» (видна только ADMIN),
  поиск, бейджи ролей, пометка «(вы)», отключённая кнопка удаления себя.
- См. `.clinerules/03-api-contracts.md` §4.7, `activeContext.md` §0.0.45.

### 2.5a. Живые данные в панели (SSE, 2026-11-15)

- **Транспорт — Server-Sent Events** (выбран вместо WebSocket/STOMP: односторонний push,
  проходит через существующий nginx, `SseEmitter` из spring-web без новых зависимостей,
  виртуальные потоки Tomcat уже включены). MQTT-over-WS **не** использован — это контур
  устройств (нарушило бы принцип наименьших привилегий).
- **Backend**: `com.qmdm.event` — `DomainEvent` (тип + id + meta + `requiredRoles`),
  `DomainEventPublisher` (публикует **после коммита** транзакции), `EventStreamService`
  (fan-out в памяти, фильтрация событий по authority подписчика, heartbeat 25 с,
  лимит 5 соединений/пользователь, авто-снятие emitter'ов), `EventStreamController`
  (`GET /api/events/stream`, `POST /api/events/ticket`), `EventTicketService` (одноразовые
  тикеты, `SecureRandom`), `EventTicketAuthenticationFilter` (авторизация потока).
- **Инциденты обновления:** `device.updated`, `command.status`, `log.created`,
  `location.created`, `push.created` (ADMIN/OPERATOR), `audit.created` (только ADMIN).
- **Принцип:** событие — «сигнал», а не данные: тело сущности и секреты в поток **не** попадают;
  фронт инвалидирует кэш и добирает данные обычным REST (там же и `@PreAuthorize`).
- **Frontend**: `api/events.ts` (`useServerEvents`) — тикет → `EventSource` → `invalidateQueries`
  по типу события; экспоненциальный реконнект (0.5–15 с); индикатор «Live» в шапке.
- **Polling оставлен страховкой:** `refetchInterval` 5 мин + `refetchIntervalInBackground: false`
  (было 10–15 с по каждому открытому табу).
- **nginx**: отдельная `location = /api/events/stream` с `proxy_buffering off`,
  `proxy_read_timeout 3600s` (иначе события «залипают» в буфере).
- **Сквозной тест (локальный Docker-стек, 11 проверок)** ✅: вход по JWT (:8080 и через nginx :3000),
  тикет 43 симв. и одноразовость, поток напрямую и через nginx (`ready` + `domain-event` + `:hb`),
  события `device.updated` / `command.status` / `audit.created`, фильтрация по authority
  (подписка VIEWER не получает `audit.created`), `nginx -T` подтверждает `proxy_buffering off`.
- **Исправлено попутно:** `PATCH /api/devices/{devId}/configuration`, `PATCH /api/devices/{id}/group`
  и `PATCH /bulk/group` писали в БД из контроллера и **не публиковали** `device.updated`
  (панель обновилась бы только поллингом) — добавлен `DomainEventPublisher` в `DeviceController`.
- **Статус выкатки:** ✅ **выкачено на прод `qmdm.qrity.kz` 2026-11-15**
  (см. `activeContext.md` §0.0.42; откат — `techContext.md` §3.1a).

### 2.5b. Дашборд панели на реальных данных (2026-11-15)

- **Проблема:** `/` показывал захардкоженные заглушки — CPU 42%, трафик 2.4 ГБ, диск 64%,
  «+12% к прошлому месяцу», мок-список «Последние действия», нерабочий селект периода.
- **Решение:** добавлен `frontend/src/utils/dashboardMetrics.ts` — чистая функция
  `buildDashboardMetrics(devices)`, считающая реальные агрегаты из `GET /api/devices`
  (`lastSeen`, `enrolledAt`, `locked`, `configurationId`, `groupId`, `info`, `detailedInfo`).
- **Карточки:** онлайн/офлайн (порог 5 мин), средний заряд, занятость памяти, «Онлайн сейчас»,
  «Группы и конфигурации» (групп / без конфигурации / заблокировано), рост парка за 24 ч.
- **Убрано:** CPU, трафик, диск, фейковые тренды и мок-список (нет источника данных на сервере).
- **График:** `ActivityChart` переведён на `BarChart` распределения по свежести связи;
  «распределение по статусам» — как было (из `DashboardStatsDTO`); «Недавно на связи» —
  реальные устройства со ссылками на карточки.
- **Проверки:** `tsc` (app+node), `eslint .`, `vite build` — всё зелёное.
  Выкатка на прод — `activeContext.md` §0.0.44, скрипты `temp/dashdeploy/`.


### 2.6. Android-клиент

- Лаунчер с экраном приложений, киоск-режим, блокировка кнопок/статус-бара.
- Device Owner через provisioning (QR) или `dpm set-device-owner`.
- Миграция на новый сервер (`newServerUrl` → `MigrationHelper`).
- WorkManager-задачи: логи, polling, device info, обновление приложений, MQTT-reconnect.
- Primary/secondary сервер (отказоустойчивость).
- Библиотека `lib/` (AAR) для интеграции сторонних приложений с MDM.
- **Загрузка изображений через Glide 4.16.0** (обои рабочего стола/заставки, иконки приложений)
  с сохранением подписи запросов и трёхуровневого кэша (локальный файл → дисковый кэш → сеть).
- **Accessibility-сервис включается программно** (2026-11-17, §0.0.60): `AccessibilityServiceHelper`
  (`ensureEnabled`) + объявленная `WRITE_SECURE_SETTINGS`; список сервисов **объединяется**
  (чужие сервисы и их флаги сохраняются). Точки вызова: старт лаунчера, инициализация сервисов,
  синхронизация конфигурации. Требует выдачи разрешения при provisioning
  (`adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS`),
  которое **переживает** обновление APK. Без разрешения — управляемая деградация (без падений).

### 2.6. Инструменты разработки фронтенда (2026-11-17)

- **Modern Web Guidance (Google Chrome) подключён** (§0.0.61): скилл
  `modern-web-guidance@1.0.1` в `.agents/skills/modern-web-guidance` (211 файлов,
  ~210 гайдов, Apache-2.0) + манифест `skills-lock.json` в корне.
- Правило **`.clinerules/06-frontend-modern-web.md`**: перед любым новым UI или
  рефакторингом компонентов — `search` → `retrieve`; приоритет нативных веб-стандартов
  (`<dialog>`, Popover API, CSS Anchor Positioning, `@container`, View Transitions,
  `:user-valid`/`:user-invalid`) вместо JS-костылей; строгая типизация React
  (`interface` Props, `useRef<HTMLDialogElement | null>(null)`, `any` запрещён).
- **Wide-рефакторинг** — через `legacy-scan <path>` с верификацией находок по рубрике
  `keepWhen`/`dropWhen` и обязательной перепроверкой после правок.
- **Ограничение окружения:** CLI требует **Node ≥ 22**. ✅ **Решено:** Node 22.23.5
  установлен **системно** (`winget install --id OpenJS.NodeJS.22`); портативный Node 22
  в `temp/` больше не нужен. Vite 7 / Docker (`node:20-alpine`) / CI (`node-version: '20'`)
  не затронуты.
- **Первый аудит `frontend/src`:** 10 находок в 4 гайдах; после вычистки мёртвого CSS — **7**.
- **Мёртвый CSS:** удалены `styles/globals.css`, `styles/theme.css`, `App.css`. Вместе с ними
  ушла **реальная поломка**: `animate-pulse-slow` (класс в `Login.tsx`) определялся только
  в неподключённом файле → анимация не работала; теперь это утилита Tailwind 4 в `index.css`.
- **План модернизации UI** — в `activeContext.md` §0.0.61-бис (§4): P0 IME-Enter,
  P1 диалоги на `<dialog>`, P2 скроллбар, P3 логотип, P4 `toSorted()` (требует решения по `lib`).


---

## 3. В процессе / требует внимания

| Тема | Состояние | Что нужно |
|---|---|---|
| Удалённое логирование на dev | ✅ **Проверено 2026-12-10 (2б)** | Правило включено владельцем (`INFO`, все приложения): 25 записей / 6 батчей, `unsent items: … → 0`, ни одного `Failed to upload` |
| Семантика «Все приложения» в правилах | ✅ Исправлено (2026-11-12) | Клиент: SQL `(packageId IS NULL OR packageId = '' OR packageId = ?)`; проверено unit-тестом (5/5). См. §5 |
| Верификация команд на живом устройстве | ✅ **Проверено 2026-12-10 (2в)** | `LOCK_DEVICE` → `UNLOCK_DEVICE` → `REBOOT` пройдены на `RF8N90KMN9J`; ребут: `uptime` 183 839 → 116 с, Device Owner и киоск сохранены |
| Актуализация реестра API | ✅ **Завершена 2026-11-13, дополнена 2026-11-16 (B3)** | `.clinerules/03-api-contracts.md` приведён к фактическому коду: 16 REST-эндпоинтов `/rest/**` (+ R4a long-polling, **+ R13–R16 артефактов B3**), полный разбор `dto/hmdm/*`, §3.1a DTO артефактов, §3.2 MQTT-топики, весь контур `/api/**` (**+ §4.8a AR1–AR4/S5–S6**), фактические форматы ошибок. Пометки *(уточнить)* — **0** |
| Артефакты удалённой поддержки | ✅ **B3.1–B3.4 выкачены на прод 2026-11-17** | **B3.1** (сервер): V28 + AR1–AR4/S5–S6 + R13–R16, хранилище `/app/artifacts` (volume `artifacts_data`), одноразовые токены, ретеншен 05:30, SSE `artifact.created`. **B3.2**: `CommandType.REQUEST_SCREENSHOT\|LIST_FILES\|PULL_FILE` + push-маппинг, `RemoteSupportService` — guard'ы `apiLevel ≥ 30` (409), `disableScreenshots=true` (403), VIEWER исключён (403), белый список каталогов + запрет `..` (400), аудит `REMOTE_SUPPORT`/`ARTIFACT`. **B3.4** (панель): «Удалённая поддержка» в карточке устройства, файловый браузер, список артефактов, форма настроек, SSE-инвалидация. **B3.3** (Android): `FileAccessPolicy`, `ScreenshotCapture` (API ≥ 30, `canTakeScreenshot`), `ArtifactUploadWorker` (declare → upload → status), пропуск upload в `SignatureInterceptor`; **починены 3 разрыва связки** (`artifactId` в `declare`, `LIST_FILES` без фантомного артефакта, дедупликация push). **Выкатка 2026-11-17:** 125 файлов, V25–V28 применены, backend healthy, три домена не тронуты (см. `activeContext.md` §0.0.58). **Сквозная проверка на `test3` пройдена** (§0.0.59: снимок `READY`, 2 МБ, SHA-256 сверен, токен погашен, 0 фантомных артефактов). **Accessibility включается программно** (§0.0.60). Осталось: выдать `WRITE_SECURE_SETTINGS` на парке + поднять версию APK для раскатки |
| Карта геолокации (трек) | ✅ **Реализовано 2026-11-15, выкачено на прод 2026-11-16** | Backend D16 (`GET .../locations/track`, фильтр по `ts`, окно ≤31 сут, `maxPoints` [2,2000] + прореживание); frontend: Leaflet 1.9.4 + растровый слой, панель трека с выбором периода. **Источник тайлов задаётся в UI** (раздел «Настройки», `GET`/`PUT /api/settings/map`, таблица `app_settings` V24) — по умолчанию **внешний OpenStreetMap**; смена не требует пересборки. Прод проверен: V24 `success=true`, бандл содержит маркеры, без JWT → 403. См. `activeContext.md` §0.0.47–0.0.48 |
| MQTT-канал: брокер публикуется на порту 31000 (восстановлено) | ✅ **Закрыто 2026-12-13** | Наружный порт брокера задан дефолтом `${MQTT_HOST_PORT:-11883}` (`docker-compose.yml` **репозитория и прода**), а прод-`.env` его **не переопределяет** → контейнер публиковал `1883 → 0.0.0.0:11883`, и клиент (`tcp://qmdm.qrity.kz:31000`, `BuildConfig.MQTT_PORT`) получал `ECONNREFUSED` (push-канал мёртв, команды — только 15-минутным поллингом). Дефолт возвращён на **`31000`** (совпадает с портом клиента и историческим прод-значением `MQTT_HOST_PORT 31000`); прод-файл пропатчен (бэкап `docker-compose.yml.bak_mqttport_20261213`), `up -d --no-deps mosquitto`. Проверено: `docker port qmdm-mosquitto` → `1883/tcp -> 0.0.0.0:31000`, broker `healthy`, `ss -ltn` слушает `0.0.0.0:31000`, **устройство `RF8N90KMN9J` (client id `test3`, `10.80.14.73`) подключилось** (`New client connected … as test3`). Сопутствующий **дефект клиента** (петля реконнекта из-за `setInitialDelay(-1)` + шумные FGS-каналы) исправлен ранее — см. `activeContext.md` (2026-12-13) |
| Нормализация кодировок (кириллица/UTF-8) | 🚧 Не начата | Привести файлы к единому UTF-8 |

---

## 4. Технический долг

### 4.1. Безопасность (приоритет: высокий)

| # | Проблема | Где | Риск | Статус |
|---|---|---|---|---|
| 1 | Захардкожен `REQUEST_SIGNATURE` | `qurity-mdm-android/app/build.gradle` | Высокий | ✅ **Устранено 2026-11-12** — значение из `local.properties` (в `.gitignore`) |
| 2 | Захардкожен `LIBRARY_API_KEY` | `qurity-mdm-android/app/build.gradle` | Высокий | ✅ **Устранено 2026-11-12** — значение из `local.properties` |
| 3 | Захардкожен `qmdm.security.shared-secret` | `backend/.../application.yml` | Высокий | ✅ **Устранено 2026-11-12** — `${QMDM_SHARED_SECRET}` (env) |
| 4 | HMAC-**SHA1** вместо SHA-256 | `HmacSignatureValidator` | Средний | ✅ **Устранено 2026-11-12** — `HmacSHA256` + constant-time сравнение |
| 5 | Неподписанные запросы не блокируются | `HmacSignatureFilter` | Высокий | ✅ **Реализовано 2026-11-12** — флаг `QMDM_REQUIRE_SIGNATURE`; **включить после выката backend на прод** |
| 6 | `allow_anonymous true` в Mosquitto | `mosquitto/config/mosquitto.conf` | Высокий | ✅ **Устранено 2026-11-12** — `false` + `password_file` + `acl_file` (файлы ранее не подключались) |
| 7 | CORS: `AllowedHeaders("*")` + credentials | `SecurityConfig` | Средний | ✅ **Устранено 2026-11-12** — явный список заголовков, origins из конфигурации |
| 8 | Секреты в рабочей копии (`open-webui.env`, `ssl/*`, `passwd*`) | корень репозитория | Высокий | ✅ **Закрыто 2026-12-16 (решение владельца: ротация НЕ требуется — «это ещё не прод»).** Проверено фактически: `git check-ignore -v` подтверждает, что `.env`, `*.env` (⇒ `open-webui.env`), `ssl/`, `mosquitto/config/passwd*`, `acl*`, `local.properties`, `.ssh/`, `*.jks|*.keystore|*.pem|*.key|*.crt|*.cer`, `qmdm-recovery-codes-*.txt` — **игнорируются**, и `git ls-files` подтверждает, что **не отслеживаются**. Значения секретов не читались и не выводились |
| 9 | Подпись запросов работала «вхолостую» | `ServerService` ↔ `HmacSignatureFilter` ↔ контроллер | Высокий | ✅ **Устранено 2026-11-12**: клиент не отправлял `X-Signature`, фильтр искал его, контроллер не проверял. Теперь подпись реально валидируется (проверено на живом устройстве) |
| 10 | `sendError(401)` отдавал 403 | `SecurityConfig` | Средний | ✅ **Устранено 2026-11-12** — `/error` в `permitAll()` |
| 11 | Одноразовое чтение тела запроса | `HmacSignatureFilter` | Средний | ✅ **Устранено 2026-11-12** — `CachedBodyHttpServletRequest` (иначе POST → 400) |
| 12 | Значение `qmdm.security.shared-secret` засветилось в выводе терминала | вспом. скрипт (диагностика `.env`) | Средний | ✅ **Закрыто 2026-11-15** — владелец подтвердил: секрет **временный, не боевой**, ротация не требуется. Значение повторно не выводилось, в git не попадало. См. `activeContext.md` §0.0.43, §0.0.21a |
| 13 | **Path traversal при загрузке файлов (CWE-23):** имя файла собиралось из `getOriginalFilename()` («всё после последней точки» пропускает `../`) → запись за пределы каталога загрузки | `backend/.../controller/FileUploadController.java:110` | Высокий | ✅ **Устранено 2026-11-29** — `util/SafeFileNamePolicy` (UUID + `\.[A-Za-z0-9]{1,10}`, `resolveWithin` = `normalize`+`startsWith`); `upload-apk-info` берёт фактический путь из результата сохранения; `@PreAuthorize('device:write')` на `upload-apk-info`/`delete`. Находка semgrep `tainted-file-path`, тест `SafeFileNamePolicyTest` (**8**). Разбор — `adr-009-appsec-hardening.md` |
| 14 | **Release-клиент допускал открытый HTTP** (`android:usesCleartextTraffic="true"`) и подписывался только схемой **v1** (Janus) | `qurity-mdm-android` (манифест, `app/build.gradle`) | Средний | ✅ **Устранено 2026-11-29** — `network_security_config.xml` (release `cleartextTrafficPermitted="false"`, HTTP оставлен только варианту `debug`); подпись `enableV1/V2/V3Signing`; явный `exported` для SIM/Shutdown-ресиверов + проверка `intent.getAction()`; удалена неиспользуемая `INJECT_EVENTS` |
| 15 | **Сертификат ключа подписи подписан MD5**, сам ключ — публично известный platform testkey | `QMDM_KEYSTORE_PATH` | Средний | ✅ **Закрыто 2026-11-29** — создан выделенный `C:\keystore\qmdm-release.jks` (RSA-4096, `SHA256withRSA`, до 2054), `signingConfigs.release`, параметры в `local.properties`. ⚠️ Требует **переразвёртывания** устройства (подпись изменилась) и **бэкапа** keystore+пароля — `adr-009-appsec-hardening.md` §6.1 |
| 16 | **`minSdk 16`** (Android 4.1 с неисправленными CVE) | `qurity-mdm-android/app/build.gradle` | Средний | ✅ **Закрыто 2026-11-29** — `minSdk` **16 → 24** (Android 7.0, решение владельца). Побочно закрыты 8 `MissingPermission` (runtime-модель) точными `@SuppressLint`; правило `01 §2.1` обновлено |
| 17 | **`targetSdk 30`** — требования Google (Play требует 36 с 31.08.2026) | `qurity-mdm-android/app/build.gradle` | Средний | ✅ **Закрыто 2026-11-29** — `targetSdk` **30 → 36**, `compileSdk` 34 → 36 (AGP/R8 не менялись: `compileSdk 36` собирается на AGP 8.1.2). Понадобились: +4 явных `android:exported`, `FLAG_IMMUTABLE` в 2 `PendingIntent` (**краш на Android 12+**), `foregroundServiceType` + типизированные FGS-разрешения (**краш на Android 14+**), `POST_NOTIFICATIONS` — `adr-009 §6` |
| 20 | **`PendingIntent` без флага иммутабельности** — краш на Android 12+ (`InstallUtils.createIntentSender` — установка APK; vendored Paho `AlarmPingSender` — MQTT-пинг) | `util/InstallUtils.java`, `org/eclipse/paho/android/service/AlarmPingSender.java` | Высокий | ✅ **Найдено и закрыто 2026-11-29** при переходе на `targetSdk 36` (скрыто при `targetSdk 30`). Патч Paho задокументирован в `FORK-NOTES.md`. **Прогон на устройстве:** `AlarmPingSender.start()` выполняется (регистрирует alarm-ресивер, планирует ping) ✓ |
| 21 | **MQTT-сессия не устанавливается с первого раза** — сначала `UnknownHostException` при попытке в Direct Boot (DNS ещё не готов), затем гонка двойного `connect` («Выполняется подключение», Paho 32110) и ретрай через 900 с | `PushNotificationMqttWrapper` / vendored `MqttAndroidClient` | Средний | ✅ **ЗАКРЫТО 2026-12-10 — замер на `RF8N90KMN9J`: канал встаёт за 15,5 с вместо 19 минут.** Три подтверждённые логом причины: (1) неудача в Direct Boot (`UnknownHostException`, DNS не готов) **не повторялась** ⇒ теперь планируется in-process повтор (`Postponing MQTT reconnection (WorkManager unavailable in Direct Boot); in-process retry in 30 sec`); (2) попытка, стартовавшая в locked-режиме, блокировала подключение **уже после разблокировки** (`MQTT connect already in progress … ignoring duplicate request`) ⇒ снимается сразу (`MQTT previous connect attempt stale (9862 ms, locked=true), resetting`); (3) повтор после 180-секундного таймаута ставился сразу на **900 с** ⇒ теперь лестница 15/30/60/120/300 с, пока канал в этом процессе не поднимался (900 с — только в штатном режиме). Реализация: чистое правило `util/MqttRetryPolicy` (+8 JVM-тестов, всего **222/222**) + `PushNotificationMqttWrapper` (номер попытки отсекает callback'и снятой попытки, `scheduleInProcessRetry` для locked-режима). Прогон 12:34: `connect success!` через **15,5 с** после подъёма клиента; 0 `already in progress` / 0 `connection timeout` / 0 `900 sec` / 0 FATAL; Device Owner сохранён, очереди логов слиты (10→0) |
| 18 | **MD5** для контрольных сумм файлов и пароля киоск-конфигурации | `FileUploadController`, `ConfigurationService`, `CryptoUtils`, `CryptoHelper` | Средний | ✅ **Закрыто 2026-11-29** — SHA-256; обратная совместимость по длине значения (32 hex = MD5, 64 hex = SHA-256), тесты `CryptoUtilsTest`/`CryptoHelperTest`; контракт — `03-api-contracts.md` §4.5 |
| 19 | **Пароль киоска по умолчанию `12345678`** (одинаков на всех устройствах) | `MainActivity.checkAdministratorPassword` | Средний | ⏳ **Решение владельца** — хеш переведён на SHA-256, сам дефолт оставлен (менять = менять поведение киоска) |

### 4.3. Данные панели (качество UI)

| # | Проблема | Где | Риск | Статус |
|---|---|---|---|---|
| 39 | **Время в панели зависит от зоны браузера администратора** (ограничение варианта B) | `frontend/src/utils/date.ts` (`parseServerDate`), `deviceStatus.getEffectiveStatus` | Средний | ✅ **Осознанно принято 2026-11-21.** Сервер отдаёт `LocalDateTime` **без зоны** («стенное» время, `TZ=Asia/Almaty`), панель читает его как локальное. Абсолютная стенка отображается верно **в любой** зоне, но «N минут назад» и статус «Онлайн» (сравнение с `Date.now()`) корректны, **только если браузер в зоне сервера**. Решение владельца: администраторы — в одной зоне с сервером. **Если появится доступ из другой зоны** — перевести контракт на абсолютный момент (`OffsetDateTime` во всех `*At`-полях) или передавать офсет сервера в API; это смена контракта (`.clinerules/03-api-contracts.md` §1.4), а не правка отображения |

| 40 | **Отзыв CA не доходил до устройства (G9)** — удаление сертификата в панели не снимало его с устройства | `qurity-mdm-android` `helper/SecurityPolicyManager` | Средний (безопасность) | ✅ **Исправлено 2026-11-22** — найден **прогоном на `RF8N90KMN9J`**: клиент умел только `installCaCert`. Добавлен учёт установленных CA (`SharedPreferences` `mdm_security_policy/installed_ca` — публичные CA, не секрет) и снятие отозванных через `uninstallCaCert`. Разбор — `adr-005-security-policies.md` §5a |

### 4.4. Оповещения геозон (B2) — эксплуатация
| # | Проблема | Где | Риск | Статус |
|---|---|---|---|---|
| 26 | Новые env каналов оповещений **не добавлены в `.env`** боевого контура | корневой `.env` | Средний | ⚠️ **Задача владельцу:** при включении внешних каналов задать `QMDM_ALERT_WEBHOOK_URL`, `QMDM_ALERT_SMTP_HOST`, `QMDM_ALERT_SMTP_PORT`, `QMDM_ALERT_SMTP_USERNAME`, `QMDM_ALERT_SMTP_PASSWORD`. Отсутствие значений **не ломает** систему: каналы считаются ненастроенными (`webhookConfigured`/`emailConfigured = false`), панель показывает предупреждение, UI/SSE-журнал работают. Я `.env` не читал и не правил (`.clinerules/04-security-mdm.md` §1.1) |
| 27 | Zon-монитор по джобу идёт по **всем** зонам × устройствам (15 мин) | `GeofenceMonitorService.evaluateAll` | Низкий | ⏳ При росте парка (>2–3 тыс. устройств) заменить на выборку «устройства с последней точкой за N часов» одним SQL-запросом |
| 28 | Внешние каналы не сохраняют факт неудачной доставки | `AlertChannelService` (`log.warn`) | Низкий | ⏳ Если потребуется разбор «почему не пришло» — добавить таблицу попыток доставки (по аналогии с `push_history`), без записи секретов |

### 4.2. Архитектура / качество кода

| # | Проблема | Комментарий |
|---|---|---|
| 9 | Клиент использует `AsyncTask` | ✅ **Завершено (Sprint 6, 2026-11-13).** `AsyncTask` полностью выведен из кода: Партия 1 — `SendDeviceInfoTask` → `worker/SendDeviceInfoWorker`; Партия 2 — `pro/LocationSender` → `worker/LocationSenderWorker`; Партия 3 — `GetServerConfigTask`/`GetRemoteLogConfigTask`/`ConfirmRebootTask` → `util/BackgroundRunner`; Партия 4 — `ConfirmDeviceResetTask`/`ConfirmPasswordResetTask` + 8× `AsyncTask.execute` в `PushNotificationProcessor` → `BackgroundRunner` / `BackgroundRunner.run(Runnable)`; Партия 5 — 13 анонимных `new AsyncTask` → `new BackgroundRunner`. Все партии проверены на живом устройстве, включая Direct Boot (locked: `RUNNING_LOCKED` → `BackgroundRunner.run()` + `doInBackground()` + `onPostExecute()`, 0 крашей). **Итоговое правило:** fire-and-forget (очередь/heartbeat) → WorkManager; «запрос → UI-продолжение», анонимный фон и Direct Boot-команды → `util/BackgroundRunner` |
| 10 | Direct SQLite без миграций | ✅ **Закрыто 2026-11-13.** Схема сделана **декларативной и идемпотентной**: все `CREATE TABLE` → `CREATE TABLE IF NOT EXISTS` (все 5 классов-таблиц), `DatabaseHelper` применяет единый `applySchema(db)` из `onCreate` **и** `onUpgrade` (устранён дрейф `onCreate`↔`onUpgrade`, который давал `duplicate column` при v1→v6), колонки добавляются идемпотентным `ensureColumn(...)` через `PRAGMA table_info`. `DATABASE_VERSION` 6 → **7**. Валидация: `sqlite3` на хосте **13/13 PASS** (fresh DB, v1→v7 без `duplicate column`, 3× идемпотентность) + живое устройство `RF8N90KMN9J` (миграция v6→v7 без `SQLiteException`, `RemoteLogWorker` цикл «upload → 0»). См. `activeContext.md` §0.0.29 |
| 11 | Типы в SQLite как TEXT | ✅ **Закрыто 2026-11-13.** Привязки `execSQL(..., new String[]{...})` переведены на типизированные `Object[]` во всех классах-таблицах (timestamps → `INTEGER`, level → `INTEGER`, координаты → `REAL`, флаги → `INTEGER`/`0|1`, значения памяти). Числа теперь хранятся с нативной аффинностью, а не как TEXT. `rawQuery` оставлен на `String[]` (ограничение Android API), в `LogConfigTable.match` — пояснительный комментарий. Попутно починен реальный баг `LogTable.deleteOldItems()`: передавался `oldTs` в `DELETE_FROM_LOGS` (`WHERE _id=?`) вместо `DELETE_OLD_LOGS` (`WHERE ts < ?`). Проверено: bind INTEGER/REAL + round-trip, аффинити-сравнение, починенный `deleteOldItems` (см. `temp/db_migration_check.py` 13/13 PASS) |
| 12 | Дублирующиеся DTO | `dto/` и `dto/hmdm/` частично пересекаются по смыслу | ⚠️ частично: слой `mapper/` (MapStruct) расширен до **17 мапперов** (панель + контур устройства), маппинг Entity→DTO полностью вынесен из сервисов; полное объединение `dto/`↔`dto/hmdm/` не делается намеренно (разные контракты — §03-api-contracts) |
| 13 | Однотипные NPE в парах «primary → secondary» | **Закрыто 2026-11-12**: `LocationSender`, `DetailedInfoWorker` (11-11), затем добавлена утилита `util/ResponseUtils` (`body()`/`isSuccessful()`/`code()` — null-safe) и применена в `GetServerConfigTask` (4 блока + `buildTaskErrorText`), `RemoteLogWorker`, `PushNotificationWorker`, `SendDeviceInfoTask`, `MainActivity.SendDeviceInfoWorker`, `ConfirmReboot/DeviceReset/PasswordResetTask`. ✅ **Дочищено 2026-11-13**: остатки в `MigrationHelper`, `GetRemoteLogConfigTask`, `DetailedInfoWorker` (×2) и secure-ветках `GetServerConfigTask` — прямых `response.body()` без guard в клиенте **не осталось** (см. §0.0.31) |
| 14 | NPE в `BroadcastReceiver.onReceive()` роняют процесс | **Закрыто 2026-11-12**: `SimChangedReceiver` + 2 ресивера `MainActivity` (11-11), затем `BootReceiver`, `UserUnlockedReceiver`, `ShutdownReceiver`, `AdminReceiver` (12-11) — все обёрнуты в `try/catch (Throwable)`, `intent`/extras читаются null-safe. Причина системная: default-uncaught-обработчик в `MainActivity` ловит исключение и делает `System.exit(0)` → лаунчер перезапускается. **Правило:** любой `onReceive()` оборачивать в `try/catch`, а данные интента (`getAction()`, `getExtras()`, extras-значения) проверять на `null`. Проверено на живом устройстве: 4 ресивера, PID не менялся. ✅ **Дочищено 2026-11-13**: защищены оставшиеся 8 `onReceive` (`StatusControlService`, `LockActivity`, `ConfigUpdater`, 2× `MainActivity`, `PushNotificationMqttWrapper`, lib `QurityMDM`) — итого **12/12**; проверено: PID не менялся (§0.0.31) |
| 15 | Stateful-API Android вызываются неидемпотентно | `setResetPasswordToken()` *заменяет* токен (удаляет активный) — вызов при каждом старте `MainActivity` ломал сброс пароля (см. `activeContext.md` §0.0.14). **Правило:** перед модифицирующим вызовом проверять состояние (`isResetPasswordTokenActive`) и/или держать флаг «уже применено» |
| 16 | `npm run lint` был сломан + 89 замечаний | Скрипт падал (`TypeError: Cannot set properties of undefined`): override `ajv@^8` ломал ESLint 9, которому нужен ajv 6. ✅ **Починено 2026-11-12** (override сужен до `@hookform/resolvers`). После починки выявлено 89 предсуществующих замечаний. ✅ **Закрыто 2026-11-12 (Sprint 4):** все 89 разобраны (**→ 0**), `lint` включён блокирующим в CI (убран `continue-on-error`). См. `activeContext.md` §0.0.18 |
| — | ~~Резервные файлы (черновики)~~ | ✅ **Удалено 2026-11-11** — 29 файлов (`*_back`, `*_backup`, `*_old`, `*.save`, `*_save`, `*.bak`) в backend/frontend + `backend/bin/**`; плюс `.clinerules.legacy.bak`; см. `activeContext.md` §0.0.4–0.0.5. Проверка: резервных файлов в репозитории — **0** |
| 17 | Отсутствуют тесты (backend) | `backend/src/test/**` — покрытие частичное: **161 тест** JUnit 5 + Mockito (Sprint 2 + доводка 2026-11-13 + SSE-слой + аудит/отчёты/геолокация/настройки/обработчик ошибок/пользователи + compliance/ретеншен/Contract Guard); расширять по мере правок. См. `activeContext.md` §0.0.16, §0.0.32, §0.0.49, §0.0.51 |
| 18 | Android Lint: 92 errors / 375 warnings | ✅ **Закрыто 2026-11-13** (гибридная стратегия). Безопасные замечания исправлены в коде: `OnClick` (реальный баг — `android:onClick` на non-View методе), `MissingSuperCall`×2, `RtlCompat`×2, `MissingLeanbackLauncher`, `NewApi`×12 (`SDK_INT`-guard / версионные ветки), `WrongConstant`×16 (`getSystemService("…")` → `Context.*`; магические числа `48/5/296/32768/537001984/262184` → именованные константы; попутно найден и исправлен неверный `ClientDefaults.MAX_MSG_SIZE` в `addFlags`), `NewApi` в `styles.xml` (`tools:targetApi`). **92 → 31 errors** (−66%). Остаток зафиксирован в **`app/lint-baseline.xml`**: 24 `MissingTranslation` (i18n-долг — вынесен в roadmap) + 7 `Range` в **vendor-коде Eclipse Paho**. В `app/build.gradle` добавлен блок `lint { baseline; abortOnError true }`; в CI полный `:app:lintMasterRelease` стал **блокирующим** (был informational). **Проверено:** lint `EXIT=0`; sanity-тест — новая проблема валит сборку (baseline её НЕ глушит); APK на устройстве `RF8N90KMN9J` — Device Owner сохранён, 0 FATAL. См. `activeContext.md` §0.0.36 |
| 19 | **Геолокация не сохраняется на сервере** | ✅ **Закрыто 2026-11-14 (V22).** Таблица `device_locations`, `DeviceLocation` + репозиторий + `LocationService` (валидация координат/времени, лимит пачки 500, 403 для неизвестного устройства); `sendLocations` сохраняет; `GET /api/devices/{deviceId}/locations` (+`/latest`); `LocationRetentionJob` (04:00 UTC); UI-вкладка в карточке устройства. См. `activeContext.md` §0.0.37 |
| 20 | Аудит-лог действий администратора | ✅ **Закрыто 2026-11-14 (V23).** `audit_log` + `AuditService` (`REQUIRES_NEW`, секреты не пишутся), `GET /api/audit` (ADMIN), страница `/admin/audit`. Ранее был только `log.warn("AUDIT: …")` для 4 команд |
| 21 | Отчёты (inventory/commands/logs/audit) | ✅ **Закрыто 2026-11-14.** `ReportService` + CSV-эндпоинты (`/api/reports/**`), страница `/reports` |
| 22 | **Контракт локаций: клиент шлёт `ts`, сервер ждал `timestamp`** | ✅ **Закрыто 2026-11-14.** Обнаружено при сквозной проверке: `received 1 location items … (saved 0)` — все точки отбрасывались, т.к. `dto/hmdm/LocationItem.timestamp` оставался `null`. Исправлено `@JsonAlias({"ts"})` + `@JsonIgnoreProperties(ignoreUnknown = true)` (обратная совместимость сохранена). См. `activeContext.md` §0.0.39 |
| 24 | **Пробелы покрытия аудитом: версии приложений, файлы, очистка логов, выгрузка отчётов** | ✅ **Закрыто и выкачено на прод 2026-11-16 (принято владельцем).** Распространение кода на парк и выгрузка данных парка происходили **бесследно**. Добавлены: `UPLOAD`/`FILE` (загрузка файла/APK, в т.ч. `upload-apk-info`), `DELETE`/`FILE`, `CREATE|UPDATE|DELETE`/`APPLICATION_VERSION`, `DELETE`/`DEVICE_LOG` (purge — обе области), `EXPORT`/`REPORT` (все 4 CSV-отчёта). Новые константы в `AuditService`, страница `/admin/audit` понимает новые типы (подписи + фильтр). Секретов в `details` нет. Прод: `audit_log` содержит записи `EXPORT`/`UPLOAD`/`DELETE`, утечек секретов 0. См. `activeContext.md` §0.0.49–0.0.50 |
| 25 | **Отчёт «Логи устройства» молча обрезался до 500 строк** | ✅ **Закрыто и выкачено на прод 2026-11-16.** `ReportService.logsSummaryCsv` передавал `size = MAX_ROWS` (10 000) в `DeviceLogService.search`, где действует кламп панели `size ≤ 500` — заявленный лимит отчёта был недостижим. Добавлен `DeviceLogService.exportForReport` (лимит `MAX_EXPORT_ROWS = 20000`, кламп панели не применяется); отчёт использует его. Проверено тестом `ReportServiceTest.logsSummaryPassesReportLimit`; CSV на проде отдаётся корректно (BOM + `;`, открывается в Excel) |
| 23 | **Боевой каталог был «отстающим» от репозитория (до MapStruct §0.0.33)** | ✅ **Устранено 2026-11-14.** На сервере отсутствовали **12 мапперов** (`mapper/*` было 6 из 18) и `DeviceService` был ручной версии → сборка падала. Сверка MD5-манифестов (209 ↔ 221) показала: лишних файлов на сервере нет, дрейф только «не хватает/старее». Выложены 12 мапперов + 2 сервиса. **Процедурная рекомендация:** после каждой выкладки обновлять список серверных файлов, чтобы дрейф не копился |
| — | ~~Ошибки `tsc` во frontend (42/16)~~ | ✅ **Устранено 2026-11-11** — см. `activeContext.md` §0.0.3. Добавлен `npm run typecheck`
| — | ~~Профилактика черновиков~~ | ✅ **Сделано 2026-11-11** — созданы `.gitignore` (корень) и `frontend/.gitignore` (секреты, сборка, черновики, логи); `tsconfig.tsbuildinfo` убран из индекса git; см. `activeContext.md` §0.0.5 |
| 26 | **`.gitignore` не отслеживался и защищал не то, что нужно** | ✅ **Закрыто 2026-11-17 (коммиты `d61ffd1` + `b83eeb0`).** (а) Корневой `.gitignore` **не был в индексе** — репозиторий вообще без защиты; (б) широкий шаблон `*token*` **прятал от git рабочие исходники**: `ArtifactUploadTokenService.java` (+ его тест, оба выкачены на прод в B3), 2 файла Eclipse Paho в Android-клиенте, гайд скилла; заменён на явный список носителей токенов; (в) `.ssh/id_ed25519` **не игнорировался** — добавлен `.ssh/` (ключ на `origin` не ушёл: проверено `git rev-list origin/main --objects`); (г) `.claude/` дублировал `.agents/` (junction → 210 дублей); (д) `qurity-mdm-android/.gitignore` имел `/build` вместо `build/` → 1502 артефакта сборки. Итог: untracked 2506 → 0. См. `activeContext.md` §0.0.62 |
| 27 | **Секрет присутствует в локальных теневых refs Cline** | ⚠️ **Открыто, требует решения владельца (2026-11-17).** Приватный ключ `.ssh/id_ed25519` (blob 399 Б) присутствует **только** в `refs/cline/checkpoints/**` (57 ссылок — checkpoint-снимки инструмента, **не** ветки проекта). В `HEAD` и **`origin/main` его нет** (на удалённый репозиторий не ушёл), истории `-- .ssh` нет. Агент **не** удаляет ссылки и **не** ротирует ключ сам (`04-security-mdm.md` §9): решение — за владельцем (`git update-ref -d refs/cline/checkpoints/<...>` + `git gc --prune=now` либо удаление/ротация ключа). См. `activeContext.md` §0.0.62 |
| 28 | **Инлайн-модалки в `pages/` остались самописными** | ✅ **Закрыто 2026-12-05.** Проверка по коду показала: из перечисленных в реестре осталась **одна** — `VersionModal` в `pages/Applications.tsx` (окно «Версии приложения», `fixed inset-0 bg-black/50`). Все прочие уже переведены на `<dialog>`: `Applications.tsx` (форма приложения + привязка к конфигурациям), `PushMessages.tsx`, `DeviceLogs.tsx`, `DeviceDetail.tsx`, `Geofences.tsx`, `admin/Groups.tsx` (вынесены в `components/groups/*`), `components/DevicesTable.tsx` (подтверждение удаления), `components/ImportDevicesModal.tsx`, `components/users/*`. `VersionModal` → нативный `<dialog>` + `useModalDialog` («светлый откат» сохранён: `closedby="any"`). **Попутно найдена и исправлена реальная JSX-ошибка** в attach-модалке того же файла: `<dialog>` открывался, а закрывался `</div>` (незавершённая миграция из незакоммиченных правок) → `typecheck` падал (`TS17002`). Проверки: `tsc` app/node ✅, `eslint` ✅, `vite build` ✅. Оставшиеся `fixed inset-0` (`DevicesTable` — перехватчик меню, `MainLayout` — фон сайдбара) — **не диалоги**. Разбор — `activeContext.md` §0.0.120 |
| 29 | **R8-минификация ВКЛЮЧЕНА и проверена на пилоте** | ✅ **Закрыто 2026-11-18.** `minifyEnabled true` + `shrinkResources true` в `buildTypes.release`; пилот на **RF8N90KMN9J** (SM-A315F, Android 12/API 31, Device Owner) пройден. APK **8.65 → 4.79 MB**, **2 dex → 1**, **21/21** классов-компонентов манифеста сохранили имена, unit-тесты **22/22**. **Пилот нашёл ДВА реальных дефекта конфигурации** (статика их не видит): (1) **Paho MQTT** — `LoggerFactory` грузит логгер через `Class.forName` строкой, у Paho нет consumer-правил ⇒ R8 вырезал `logging.**` ⇒ `ExceptionInInitializerError`; фикс `-keep class org.eclipse.paho.client.mqttv3.logging.** { *; }`; (2) **Retrofit** — R8 full mode вырезал generic-подпись `Call<T>` (в dex 0 вхождений `Call<`) ⇒ `Unable to create call adapter` для всех вызовов, логи/инфо/локации не уходили; фикс — правила R8 full mode из актуального `retrofit2.pro` (в 2.9.0 их нет) + `-keep interface ...ServerService { *; }`. Разбор — `.clinerules/01-android-client.md` §1.4.5. См. `activeContext.md` §0.0.64 |
| 30 | **`PluginApiService` — `exported="true"` без `android:permission`** | ✅ **Закрыто 2026-11-18 (частично — остаток решением владельца).** Найдено при аудите R8. **Сначала исключены «очевидные» решения:** `protectionLevel="signature"` и объявленный permission **не применимы** — на живом парке подписи разные (лаунчер `c8a2e9bc…`, `kz.qurity.shumomer`/`qinfonit` `6792d5a8…`, `kz.qrity.m3` `ec33ae88…`), оба варианта отсекли бы парк и требовали бы переподписания плагинов. **Закрыта реальная уязвимость:** методы `log`/`queryAppPreference`/`setAppPreference`/`commitAppPreferences` действуют «от имени» пакета, приходящего **аргументом**, и сервис его не проверял ⇒ любое приложение могло записать настройки за другое (подмена прокси-URL). Решение: `util/PluginApiAccessPolicy` (чистые функции + **8** тестов) — вызов разрешён, только если `packageId` принадлежит UID вызывающего (`Binder.getCallingUid()` + `getPackagesForUid()`); сервис **остаётся** экспортированным (так задумано SDK), развёрнутые плагины **не требуют обновления** (публичный API `lib` всегда подставляет свой `packageId`). Остаток — №33 |
| 31 | **`proguard-android-optimize.txt` не включён** | ✅ **Закрыто 2026-11-18.** Release переведён на `getDefaultProguardFile('proguard-android-optimize.txt')` — настоящие оптимизации R8 включены. **APK 4.79 → 4.44 MB**, **dex 4426 → 3262 KB (−26 %)**, активного `-dontoptimize` в `configuration.txt` нет (появились `-optimizationpasses 5`/`-allowaccessmodification`; искать надо регуляркой `^\s*-dontoptimize` — в файле есть комментарий с этим словом). Обоснование безопасности: вся рефлексия проекта направлена на framework-классы (`SystemProperties`, `TelephonyManager.getSubscriberId`, `AppOpsManager.setMode`), а `Utils.isMobileDataEnabled` берёт имя класса в рантайме (`cm.getClass().getName()`), а не из строковой константы. Пилот на `RF8N90KMN9J`: **0** `FATAL`/`ExceptionInInitializerError`/`NoSuchMethodError`/`VerifyError`, `Serial number: RF8N90KMN9J` (reflection жив), MQTT `connect success!`, логи/инфо/локации уходят, Device Owner сохранён. Факт работы оптимизатора: `PluginApiAccessPolicy` в `mapping.txt` → `R8$$REMOVED$$CLASS$$1077` (заинлайнен). Разбор — `.clinerules/01-android-client.md` §1.4.5 «е». Откат — `e0a34f8` |
| 32 | **Выкатка APK — решено: `adb install -r`** | ✅ **Закрыто 2026-11-18 (решение владельца).** Парка нет (`techContext.md` §3.0) — обновление ставится на тестовое устройство напрямую: `adb install -r app-master-release.apk` (проверено, `Success`, Device Owner сохранён). Загрузка APK в панель и подъём `versionName`/`versionCode` (5.25/14250 → 5.26/14260) — **нужны только** для проверки автообновления через панель (`InstallUtils.areVersionsEqual`), сейчас не требуются. `mapping.txt` хранить рядом с релизом — для `retrace` стектрейсов |
| 33 | **`PluginApiService.queryConfig()` — закрыт** | ✅ **Закрыто 2026-11-18.** Проверено, что метод **никем не используется**: в dex всех трёх приложений на устройстве (`kz.qurity.shumomer`, `kz.qurity.qinfonit`, `kz.qrity.m3`) **нет** ссылок на `IMdmApi`/`MDMService`/`QurityMDM`/`queryConfig`/`queryAppPreference` — AIDL не вызывается вообще. Решение: `queryConfig()` (без ключа) доступен **только своему процессу** (`PluginApiAccessPolicy.canCallQueryConfig`: `Binder.getCallingUid() == Process.myUid()`, т.е. включая приложения с тем же `sharedUserId`+подписью); внешним потребителям остаётся аутентифицированный `queryPrivilegedConfig(apiKey)`. AIDL-метод **не удалён** — иначе сломалась бы Binder-совместимость собранных AAR. `lib` сделан null-safe (был признанный NPE-риск) + понятное предупреждение «нужен `setApiKey()`». Тесты политики **8 → 10**, всего **32/32**; пилот: 0 FATAL, MQTT/config/логи/локации работают, Device Owner сохранён |
| 34 | **MQTT-стек: vendored-форк Paho 1.2.0 (клиент) против 1.2.5 (backend)** — ✅ **ЗАКРЫТ (2026-12-25). TLS включён и ПРОВЕРЕН на устройстве `RF8N90KMN9J`; контур выкачен.** Решение — `memory-bank/adr-029-mqtt-tls.md`, план — `memory-bank/plan-mqtt-tls.md`. **Итог прогона (2026-12-25, `RF8N90KMN9J`/Android 12):** клиент подключается по **`ssl://qmdm.qrity.kz:31002`** (лог `Reconnect Client: test3/ssl://qmdm.qrity.kz:31002`); push дошёл по TLS (`Got Push Message, type configUpdated` → `Configuration updated` → `updateRemoteLogConfig(): result=0`); логи ушли (`RemoteLogWorker … SUCCESS`); обрыв/возврат сети (data disable/enable) → автопереподключение, `MQTT automatic reconnect in flight, ignoring duplicate connect request` (guard техдолга №50 цел), **0 «reconnection loop detected»**; Device Owner сохранён, crash-буфер пуст (**0 FATAL**). **Сторона брокера (контур `qmdm.qrity.kz`):** TLS-листенер `8883` (наружу `31002`) отвечает полной цепочкой Sectigo; `openssl s_client -connect localhost:31002 -servername qmdm.qrity.kz` → `Verify return code: 0 (ok)`, SAN `*.qrity.kz` покрывает `qmdm.qrity.kz`; в логе брокера — `New client connected from <ip>:<port> as test3 (… u'qmdm')` **на порту 8883** (TLS), а соединения `::1 … 1883` — это healthcheck и backend (доверенный внутренний путь, ADR-029 §2). Dual-listener сохранён (plain `31000` жив — переходный период). ✅ **Шаг 7 выполнен (2026-12-25):** оба устройства обновлены на TLS-APK (`RF8NA0A7SPB`: md5 `e05c9a72…` → `D9B3184E…`, подключился `ssl://qmdm.qrity.kz:31002`), внешняя публикация plaintext-порта `31000:1883` снята из `docker-compose.yml`, `.env.example`/docs обновлены. Внутренний листенер `1883` оставлен (backend + healthcheck, доверенный bridge). **Шаг 1 (сделано 2026-12-25):** `app/build.gradle` → Paho **1.2.0 → 1.2.5** (техдолг закрывает уязвимость hostname-verification: в 1.2.0 её нет, исправлено в 1.2.1+); добавлены keep-правила SPI-провайдера (`app/proguard-rules.pro` §4): `NetworkModuleFactory` + `TCP/SSLNetworkModuleFactory` + модули; **форк пришлось дополнить тремя методами**, появившимися в `IMqttAsyncClient` 1.2.5 — `getInFlightMessageCount()`, `reconnect()`, `removeMessage(IMqttDeliveryToken)` (делегирование `MqttAndroidClient → MqttService → MqttConnection → MqttAsyncClient`, по образцу `getBufferedMessageCount`). **Проверено:** `assembleMasterRelease` + `testMasterReleaseUnitTest` → BUILD SUCCESSFUL, APK **3.02 MB**; в `mapping.txt` все 4 реализации `NetworkModuleFactory` и `MqttService`/`MqttAndroidClient` **сохранили имена**, `META-INF/services/…NetworkModuleFactory` **в APK**. **Осталось (Шаги 2–6):** TLS-листенер `8883` (dual-listener, `1883` оставить), backend `ssl://`, клиент `ssl://` + `setSocketFactory`, **прогон на `RF8N90KMN9J`** (locked-режим, обрыв сети, `tcpdump`=TLS-handshake, негативный тест чужого SAN). Прежняя формулировка (открыто 2026-11-18): клиент содержал **собственный форк** `org.eclipse.paho.android.service` (16 файлов) + Maven-зависимость `1.2.0`; backend уже на **1.2.5**. Состав форка, патчи и принципы обновления — `app/src/main/java/org/eclipse/paho/android/service/FORK-NOTES.md`; атрибуция — `NOTICE`. **Лицензии:** форк под EPL-1.0/EDL-1.0 (не Apache-2.0), `.clinerules/01-android-client.md` §1.6 |
| 35 | **Ввод текста (`ACTION_SET_TEXT`) и фильтр `packageNames` в G10** | ✅ **Закрыт 2026-11-19 (спайк на `RF8N90KMN9J`).** Гипотеза «фильтр `android:packageNames` отсекает узлы чужих приложений → ввод текста невозможен» **опровергнута фактом**: при `packageNames="com.sec.android.app.launcher,com.android.systemui"` узел **`com.android.settings`** виден (`getRootInActiveWindow()` вернул дерево, `childCount=3`). **Расширять `packageNames` не нужно** — значит и рост объёма событий/приватностный риск не возникают. Остаток (**открыт**, сверено 2026-12-23): подтвердить `ACTION_SET_TEXT` **на реальном поле в чужом приложении** — в спайке узла в фокусе не было, а финальный прогон G10 (2026-11-20) подтвердил кадры/жесты/клавиши; отдельного подтверждения ввода текста в поле нет. Проверяется при следующем касании удалённого управления. Данные — `adr-004` §«Спайк G10.0» |
| 36 | **G10: платформенный rate-limit `takeScreenshot`** | ✅ **Учтён 2026-11-19 (спайк), закрыт как «известное поведение».** Подряд идущие снимки отклоняются с `errorCode=3`: без паузы проходит **1/10**, при 250 мс — 10/10, при 300 мс — стабильно 10/10. **Рабочая частота — 3 fps** (пауза ≈333 мс); `errorCode=3` трактуется как backpressure. Зафиксировано правилом `.clinerules/01-android-client.md` §2.15. **Не дефект, а ограничение платформы** — требование к реализации, а не техдолг на устранение |
| 37 | **G10: `framesSent` пуст, если сессию остановила панель** | ✅ **Закрыт и проверен на устройстве 2026-11-20.** Сервер считает кадры сам (`RemoteSessionRegistry.framesSent`, `LongAdder` в отдельной карте — переживает отключение концов) и пишет их при закрытии (`closeInternal`/`closeByTransportLoss`/ветка `FAILED` в R19), если отчёт устройства не дошёл. Отчёт устройства имеет **приоритет**. Тесты: `RemoteSessionRegistryTest` +3, `RemoteSessionServiceTest` +3. **Прогон на проде (`RF8N90KMN9J`):** остановка с панели → `CLOSED/STOP`, `framesSent=**18**` (до правки — `NULL`). Разбор — `adr-004` §«G10.4-бис» |
| 38 | **G10: ограничение кадра по ШИРИНЕ вместо длинной стороны** | ✅ **Закрыт, выкачен и проверен на устройстве 2026-11-20.** Введена длинная сторона: `maxLongSide` в контракте (аддитивно; `maxWidth` сохранён как legacy), downscale клиента по **длинной** стороне (`AccessibilityFrameSource`), ключ `remote.session.max.long.side` (миграция **V30** — применена на проде, `30\|30\|t`, fallback на legacy), колонка `max_long_side`. Тесты: `RemoteControlPolicyTest` (backend +1, клиент +1), `RemoteControlGatewayContractTest`. **Прогон:** кадр **384×854** (длинная сторона ровно 854, было 1850), **36.3 КБ** (было ~101 КБ), **2.39 fps**, **0.71 Мбит/с**. Измерено по JPEG SOF-маркеру (`temp/g10deploy/verify_3738.py`), не «на глаз» |
| 41 | **Гигиена сборки Android: `jcenter()` (мёртвый репозиторий), Jetifier и устаревший Jackson** | ✅ **Закрыто 2026-12-05 (выполнено + прогон на `RF8N90KMN9J`).** (1) `jcenter()` **удалён** из `build.gradle` (root `buildscript` + `allprojects`) и `app/build.gradle` — осталось `google()` + `mavenCentral()`. (2) **Jetifier отключён** (`android.enableJetifier=false`): проект полностью на AndroidX, скан **74 jar** подтвердил отсутствие **классов** `android.support.*` (в `androidx.core:core` — пустые каталоги). (3) **Jackson 2.9.4 → 2.17.2** (выровнено с backend: Spring Boot 3.3.11 → jackson-bom 2.17.2). Промежуточный 2.14.3 был вынужденным потолком при **включённом** Jetifier (он не умеет Java-21-байткод `jackson-core` 2.15+, class major 65); после отключения Jetifier подняли до **2.17.2**. `assembleMasterRelease` (R8) ✅, APK 3 136 028 Б, unit **186/186**, **два прогона** на `RF8N90KMN9J` (MQTT `ESTABLISHED`, `Logs are uploaded`, `LocationSender`, DetailedInfo `config loaded`/`data uploaded`; 0 `call adapter`/`android.support`/`NoClassDefFoundError`/FATAL). Правило — `.clinerules/01-android-client.md` §1.4.1 п.12. Разбор — `activeContext.md` §0.0.124. |
| 45 | **«Настройки приложений»: обратной записи на сервер нет** (`commitAppPreferences` — заглушка), значения, выставленные приложением, администратору не видны и теряются при синхронизации конфигурации | `qurity-mdm-android` `helper/SettingsHelper.java`, `service/PluginApiService.java`; backend `dto/hmdm/DeviceInfo` | Средний | 🔧 **Срез 1 РЕАЛИЗОВАН, ВЫКАЧЕН И ПРОВЕРЕН (2026-12-08).** План — `memory-bank/plan-app-settings-reporting.md`. Клиент: снимок фактических значений (`SettingsHelper.getAppSettings()` → `DeviceInfo.applicationSettings`, заполняется в `DeviceInfoProvider`), `commitAppPreferences` обновляет `lastUpdate` и через `PluginApiService` планирует **немедленный** отчёт (`SendDeviceInfoWorker.scheduleOnce`). Backend: `dto/hdm/hmdm/DeviceInfo` += поле, санитизация недоверенного списка `service/deviceinfo/DeviceReportedSettingsPolicy` (лимит 200, шаблоны как в конфигурации, обрезка 1024, клампинг `lastUpdate`, дедупликация; тест **8** кейсов), сохранение снимка внутри `devices.info` — **миграции нет, форма маршрутов не менялась** (Contract Guard зелёный). Панель: тип `DeviceInfoApplicationSetting` + секция «Настройки приложений (с устройства)» в `DeviceInfoModal`. Проверки: backend `test` **BUILD SUCCESSFUL** (612 тестов, включая новые), Android `compileMasterReleaseJavaWithJavac` + `testMasterReleaseUnitTest` ✅, панель typecheck/lint/build ✅. Выкатка: backend+панель на прод, класс политики в jar, health **healthy**, HTTP 200. **Доработка панели по гайду `responsive-table`** (прокручиваемый контейнер секции получил `role="region"` + `aria-label` + `tabIndex` + «липкий» заголовок) выкачена отдельным циклом. Актуальные теги отката: **`qmdm-backend:pre_appset_20261208_223600`** и **`qmdm-frontend:pre_appset2_20261208_224353`** (чанк панели `Devices-osj3OGUH.js` md5 `0681419f34762ef3369f6c15bc8e4aac` = локальной сборке). **№45.2 ЗАКРЫТ (2026-12-09, вариант C — согласован владельцем).** (1) **Клиент:** новый чистый `util/AppSettingsMergePolicy` (+JVM-тест 6/6) — эффективная карта строится от конфигурации, но свежее значение устройства (`lastUpdate` больше) сохраняется, если настройка не `readOnly`; `SettingsHelper.updateAppSettingsMap` применяет merge, записи «только на устройстве» не сохраняются. (2) **Backend:** `POST /api/devices/{deviceId}/app-settings/apply` (**D17**) → `DeviceAppSettingsService` (`@Transactional`): значение берётся **только из снимка `devices.info`** (тело запроса — лишь `packageId`+`name`), `readOnly` → **409**, нет конфигурации → 400, нет в снимке → 404, `lastUpdate = now`; аудит `UPDATE`/`CONFIGURATION` без значения. (3) **Панель:** секция сравнения с конфигурацией устройства (`utils/appSettingsDiff.ts`) — статусы «совпадает / отличается / нет в конфигурации» + кнопка «Записать в конфигурацию» (только при `device:write`, с предупреждением «затронет все устройства конфигурации»). Схема БД не менялась, снимок API — **только добавление** (D17). Проверки: backend `test` ✅ (`DeviceAppSettingsServiceTest` 6/6, `DeviceReportedSettingsPolicyTest` 10/10, Contract Guard с обновлённым снимком), Android ✅ (`AppSettingsMergePolicyTest` 6/6), панель typecheck/lint/build ✅. Выкатка: теги **`pre_set2_20261209_085243`** (backend+панель), `DeviceAppSettingsService` в jar, D17 без токена → **401**, чанк `Devices-C_zVzRHF.js` md5 `3afb189652c5a3076b47e55bdede5148` = локальной сборке, backend **healthy**, HTTP 200. План — `memory-bank/plan-app-settings-priority.md`. **Остаток:** №45.3 (история значений), **прогон merge на устройстве** (нужен APK + вызов `Preferences.set(...)` — плагин/тестовый APK). **Найдено 2026-12-09 при проверке владельца («№45.2 не видно в панели»):** секция была **пуста**, т.к. установленный APK (`5.25/14250`, собран 2026-12-08 14:05, установлен 14:15) **старше** клиентских правок срезов 1/2 (22:27) → устройство настройки **не отправляло** (сервер сериализовал пустой дефолт DTO → `applicationSettings: []`). Собран release-APK (R8, `BUILD SUCCESSFUL in 3m46s`, **3139798 Б**) и установлен `adb install -r` (**Device Owner сохранён**, `DeviceOwner, Affiliated`); после этого устройство `test3`/`SM-A315F` **сообщает** снимок (`kz.qurity.mdm.launcher.location_update_time=60`), секция в панели **видна** (статус «совпадает»). Кнопка «Записать в конфигурацию» показывается только при отличающемся/отсутствующем в конфигурации значении — демонстрация требует SDK `Preferences.set` (плагин/тестовый APK). Детальная запись — `activeContext.md` (верх) |
| 46 | **В панели нет поля `readOnly` для настроек приложений** — семантика на клиенте есть (`setAppPreference` возвращает `false`), но администратор не может запретить изменение значения с устройства; из панели все настройки создаются writable | `frontend/src/pages/ConfigurationForm.tsx` (таблица «Настройки приложений»); `ConfigurationApplicationSettingRequest.readOnly` | Низкий | ✅ **Закрыто и выкачено 2026-12-09.** В таблице «Настройки приложений» добавлена колонка **«Только чтение»** (чекбокс `updateAppSetting(idx, 'readOnly', …)`), пояснение в шапке секции (что значит флаг + ссылка на просмотр фактических значений устройства), `colSpan` пустой строки обновлён на 5. **Сервер и клиент уже поддерживали флаг** и не менялись: `ConfigurationApplicationSettingRequest/Response.readOnly` → `ConfigurationService` (персист, default `false`) → устройство (`ServerConfig.applicationSettings`) → `SettingsHelper` (`setAppPreference` возвращает `false` для readOnly). Правка — **только панель (1 файл)**, спека по §3.6 не требовалась. Проверки: `typecheck:all` + `lint` + `build` ✅. Выкатка: панель, тег **`qmdm-frontend:pre_readonly_20261209_065253`**, чанк `ConfigurationForm-C47NZqXe.js` md5 `e6a9a62a0c9bd1e26b9e120cee32f9d4` = локальной сборке, маркер «Только чтение» ×3, HTTP 200 |
| 47 | **`lint-baseline.xml`: гейт падал + накопленный дрейф + BOM** | `qurity-mdm-android/app/lint-baseline.xml`, `ConfigUpdater`, `InstallUtils`, `UnsafeOkHttpClient`, манифест | ✅ **Исправлено 2026-12-10 (кроме регенерации).** Полный `:app:lintMasterRelease` (блокирующий в CI) **падал**: строка прошлой правки `dialog_all_files_access_title` давала `MissingTranslation` ×9 локалей. Строка помечена `translatable="false"` (конвенция §2.22; ru-перевод сохранён) ⇒ **0 errors**. **Найден и устранён реальный дефект:** `UnspecifiedRegisterReceiverFlag` в `ConfigUpdater.registerAppInstallReceiver` — `ACTION_INSTALL_COMPLETE` наш собственный броадкаст ⇒ на Android 14+ (`targetSdk 36`) регистрация без флага бросает `SecurityException`, который прежний `try/catch` глотал ⇒ установка приложений молча остановилась бы; исправлено `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)` (эталон `BluetoothPairingReceiver`). 7 TLS-находок (`UnsafeOkHttpClient`, `InstallUtils`) + `ExportedService` (`PluginApiService`) **подавлены осознанно** с обоснованием (все потребители под `BuildConfig.TRUST_ANY_CERTIFICATE`; плагины — §3a `04-security-mdm.md`, №30/№33). Тривиальные: `SimpleDateFormat` (Locale.US), `UseValueOf`, `TextFields`. Baseline **269 → 257**; отчёт: **0 вхождений** всех 9 исправленных id. ⚠️ **Два свойства самой baseline (важно):** (а) сопоставление **чувствительно к строкам** — ~73 записи устарели от дрейфа, их находки печатаются как warnings (гейт не падает — error-уровень только у `MissingTranslation`, он фильтруется); (б) файл **обязан быть без BOM** — `Set-Content -Encoding UTF8` добавил BOM, и lint **перестал применять baseline целиком** («0 filtered»). ✅ **Регенерация ВЫПОЛНЕНА 2026-12-16** (та же штатная задача AGP: `0 errors / 0 warnings`, файл UTF-8 без BOM). Историческая запись: регенерация — отдельным шагом, **штатной задачей AGP** `.\gradlew.bat :app:updateLintBaselineMasterRelease` (не «только через IDE»: задача **есть** в AGP 8.1.2 — подтверждено `:app:tasks --all` и комментарием в `app/build.gradle`; прежнее утверждение «задачи нет» было ошибочным — я смотрел лишь `lintMasterRelease --help`). **Замерено 2026-12-10:** задача переписывает файл из текущих находок варианта `masterRelease` — `215 → 256` (+41 = ровно видимые `warnings`: `Untranslatable` ×16, `ButtonOrder` ×2, `InlinedApi` ×2 и 21 новый экземпляр уже известных типов), **удалено 0**, файл — UTF-8 **без BOM** ✓, время 5 с. Отсюда порядок: **сначала расчистка (исправления + точечное удаление протухших записей) → потом регенерация**, иначе baseline «принимает» шум и предупреждения пропадают из вывода. `:app:updateLintBaselineMasterDebug` **не запускать** — он пишет в тот же `app/lint-baseline.xml` находками debug-варианта. Проверки: lint ✅ 0 errors, unit **214/214**, R8-APK `3143305 Б`, устройство `RF8N90KMN9J` — Device Owner сохранён, 0 FATAL. **Финал (2026-12-10 после восстановления ресурсов, см. №48):** lint **0 errors / 46 warnings**, baseline **222**, `LintBaseline` об «unmatched» не сообщает; `…` вместо `...` (24) и акценты в `values-es` применены. **Остаток снят решением владельца (2026-12-10, см. №49):** локали сокращены до **EN (default) + RU**; каталог `values-es` удалён вместе с остальными 10 языками, поэтому вопрос о 3 акцентах в испанском **неактуален** (вариант «машинный перевод» не потребовался). **`HardcodedText` закрыт правильно (2026-12-10).** `"/"` (`activity_main.xml`) и `"ICCID"` (`dialog_device_info.xml`) вынесены в строковые ресурсы `separator_slash`/`iccid` (`translatable="false"`) — не подавление, а исправление: находок `HardcodedText` — **0**, warnings **46 → 44**. Сверка дампом APK: `only-in-good=0, only-in-new=2 (iccid, separator_slash), DEFAULT-mismatch=0, ES-mismatch=0` — существующие строки не изменились, устройство `RF8N90KMN9J` — установлено, Device Owner сохранён **Остаток на устройстве (2026-12-10, разбор — `activeContext.md`):** проверка прихода `INSTALL_COMPLETE` при `RECEIVER_NOT_EXPORTED` доведена до предела без панели: триггер синхронизации конфигурации найден (**переустановка нашего APK** ⇒ `updateConfig` ⇒ `checkAndUpdateApplications`), цепочка `prepared`/`registered`/`unregistered` проходит без ошибок, но **сам цикл запустить нечем**: в конфигурации устройства нет устанавливаемых приложений (только `com.android.chrome` с пометкой `system` ⇒ `list size=0`). **✅ Проверено на устройстве 2026-12-10** (условие создала панель — в конфигурацию добавлен `kz.qurity.shumomer`): после снятия плагина и форсированной синхронизации (переустановка нашего APK) цепочка прошла целиком — `Silently installing app kz.qurity.shumomer 1.1` → `Installation session committed` → **`App installed successfully`** + **`Install complete: kz.qurity.shumomer`**; `installerPackageName` = наш клиент, `lastUpdateTime` 10:36:03, `FATAL` — 0. ⇒ `RECEIVER_NOT_EXPORTED` доставке callback'а (через наш `PendingIntent` от имени нашего UID) **не мешает** — фикс подтверждён сквозным прогоном |
| 48 | **ИНЦИДЕНТ: PowerShell-скрипт правки ресурсов удалил 4 исходника** | `qurity-mdm-android/app/src/main/res/{values/strings.xml, values-es/strings.xml, layout/activity_main.xml, layout/dialog_device_info.xml}` | ✅ **Устранено 2026-12-10, восстановление проверено.** Однострочник писал файлы схемой `WriteAllText($tmp); Move-Item -LiteralPath $tmp -Destination $fp` и **без** `$ErrorActionPreference='Stop'`: из-за повреждённого экранирования функция чтения не определилась → `$t=$null` → каскад «null → запись» **удалил 4 файла** (остальные 5 удалений в `git status` — намеренные: ANRWatchDog, Example-тесты). **Восстановление:** макеты — `git checkout` (против HEAD не менялись); `values/strings.xml` — HEAD + значения из **эталонного release-APK** предыдущего удачного билда (`aapt2 dump resources`; имена ресурсов не обфусцированы) + 16 незакоммиченных наших строк (фильтр: список `translatable="false"` + имена из целого `values-ru`, чтобы не затащить библиотечные); `values-es/strings.xml` — HEAD + 7 значений из APK; удалена строка-сирота `admin_refresh`. **Доказательство:** новый APK сравнивается с эталонным тем же дампером — `only-in-good=0, only-in-new=0, DEFAULT-mismatch=0, ES-mismatch=0`; lint **0 errors**, unit **214/214**, Device Owner сохранён. **Правило (обязательно):** не писать файлы схемой «temp + Move-Item»; писать прямо в цель и всегда ставить `$ErrorActionPreference='Stop'`; инструмент сверки — `temp/dump_strings.ps1` |
| 49 | **Локали: оставлены только EN (default) + RU** | `qurity-mdm-android/app/src/main/res/values-{ar,cs,de,es,fr,ja,pl-rPL,pt,zh-rCN,zh-rHK,zh-rTW}/`, `qurity-mdm-android/app/lint-baseline.xml` | ✅ **Сделано 2026-12-10 по решению владельца:** «языки особо не нужны, пока только RU ENG». Удалены **11 языковых каталогов** (в каждом один `strings.xml`; не-строковых ресурсов не было — проверено предварительно), в их числе `values-es` ⇒ вопрос о 3 испанских опечатках-акцентах **снят** (вариант «машинный перевод» не потребовался). **Не тронуто:** `values/` (EN, default), `values-ru/`, `values-w400dp`/`values-w820dp` (это `dimens.xml` — квалификаторы **размера**, не языка), `lib` (локалей не имеет), локали **библиотек** (androidx/Glide) — часть их UI, к нашим строкам не относятся (проверено дампом: у наших строк остались только `DEFAULT`+`ru`). **Эффект:** lint **0 errors / 41 warnings** (было 44); `lint-baseline.xml` **222 → 215** (7 записей `MissingTranslation` стали неактуальны и удалены — `LintBaseline` об «unmatched» больше не сообщает); APK **3 144 123 → 3 060 503 Б (−81.7 КБ)**; тесты **214/214**; сверка дампом APK: `only-in-good=0`, `only-in-new=2 (iccid, separator_slash)`, `DEFAULT-mismatch=0` ⇒ ни одна существующая строка не изменена; устройство `RF8N90KMN9J` (локаль **ru-RU**) — установлено, Device Owner сохранён. **Обратимость:** все 11 файлов трекаемы git (`git checkout -- <путь>`), плюс точный бэкап с незакоммиченными правками — `temp/deleted-locales/*.strings.xml`. Возврат языка — **отдельный шаг** (вернуть файл → прогнать lint → обновить baseline) |
| 50 | **`MQTT release: disconnect failed` при снятии «залипшей» попытки** — снятие попытки, стартовавшей в locked-режиме, не доходит до сервиса (`Attempt to invoke virtual method 'void org.eclipse.paho.android.service.MqttService.disconnect(java.lang.String, …)' on a null object reference`) | `PushNotificationMqttWrapper.releaseClient()` → `MqttAndroidClient.disconnect()` | Низкий | ✅ **ЗАКРЫТО 2026-12-16** (патч вендорного Paho `null-safe disconnect` + прогон на `RF8N90KMN9J`: Direct Boot после перезагрузки → `MQTT previous connect attempt stale … resetting` → **`MqttService is not bound, nothing to disconnect`** ×1, `disconnect failed` — **0**, `FATAL EXCEPTION` — **0**, канал поднялся, логи/локации идут, Device Owner сохранён; см. `FORK-NOTES.md` §2-бис). Историческая запись находки: ⏳ **Открыт; вынесен отдельной задачей владельцем (2026-12-10).** Найдено прогоном №21: `D/MQTT release: disconnect failed: …` (12:34:28.070). **В наблюдении безвреден** — исключение поймано (`try/catch` + `Log.d`), а через 278 мс новый клиент подключился (`MqttConnection connect success!`), 32110 не возник. **Почему всё же стоит посмотреть:** `clientHandle` стабилен (`deviceId` + URI) ⇒ при неудачном снятии старый `MqttConnection` может остаться в `MqttService` — это ровно та ветка, от которой защищают `releaseClient()` и `isConnectInProgress` (дефект 2026-11-30); сейчас выручает предварительный `releaseClient()` при создании нового клиента. **Что проверить при разборе:** нужен ли `MqttService.disconnect` до готовности биндинга, как не оставлять попытку «висящей», и прогон на устройстве (ребут → `connect success!` без `release failed`). Разбор №21 — `activeContext.md` |
| 51 | **В детальной информации не показывался IP при мобильном соединении** (панель берёт IP цепочкой Wi-Fi → mobile → mobile2 → device, но у мобильного блока значение пусто) | `qurity-mdm-android` `pro/worker/DetailedInfoWorker`; панель `DeviceInfoModal` | Средний | ✅ **Закрыто 2026-12-10.** Причина: клиент заполнял `wifi.ip` (из `WifiManager`) и `device.ip` (внешний IP из заголовка `X-IP-Address`, сервер мог его не вернуть), а **`mobile.ip` не заполнял вовсе** — в мобильной ветке были только carrier/number/imsi/rssi/data/simState/rx/tx. Решение: чистое правило `util/LocalIpPolicy` (+8 JVM-тестов, всего **230/230**) отбирает site-local IPv4 мобильного интерфейса; в воркере — `ConnectivityManager.getLinkProperties(activeNetwork)` при `TRANSPORT_CELLULAR` + fallback на перебор `NetworkInterface` (rmnet/ccmni/pdp); **если активна Wi-Fi, мобильную строку не заполняем** (Wi-Fi-адрес в поле «Мобильная связь» вводил бы в заблуждение). Контракт/схема не менялись. Проверено: APK 13:54 на `RF8N90KMN9J` (Wi-Fi выключен, мобильный интерфейс `rmnet0 = 10.80.14.73/24`) — снимок собран и отправлен (`DetailedInfo: data uploaded to server`), сбоев нового кода **0**; визуальное подтверждение в панели — за владельцем. План — `memory-bank/plan-design-defaults-and-mobile-ip.md` |
| 52 | **Параметры подписки на геолокацию не переприменяются** при изменении `locationIntervalSec`/`locationMinDistanceM` (и других полей) в панели/профиле: подписка остаётся со старыми значениями, пока не сменится действие/флаг. Наблюдение 2026-12-21 (в панели `interval=60/minDistance=25`, а у слушателей провайдеров `@30s, minUpdateDistance=50.0`) объяснилось **профилем устройства** «Транспорт: частые фиксы», а не дефектом; сам дефект подтверждён разбором кода и тестами | `qurity-mdm-android` `service/LocationService.onStartCommand` (решение о переподписке шло только по `!started`/регистру действия) | Средний | ✅ **Закрыто 2026-12-21 (выкачено на тестовое устройство).** Решение: чистое правило `LocationSamplingPolicy.Subscription` + `desired(...)`/`same(...)` (сравниваются интервал, мин. смещение и набор провайдеров); сервис хранит `appliedSubscription` и переподписывается при изменении ЛЮБОГО параметра, а синхронизация без изменений не «дёргает» провайдеры (лог `Location subscription unchanged`, VERBOSE). Тесты `LocationSamplingPolicyTest` **18** (+12). Прогон на `RF8N90KMN9J`: `Request location updates … interval=30s, minDistance=50.0m` (эффективные значения профиля) → повторный старт без изменений → `Location subscription unchanged…`. Разбор — `activeContext.md` (запись 2026-12-21) |
| 53 | **Режим GPS «протухал»: интент не является свежим.** Платформа переотдаёт последний интент при перезапуске «залипшего» сервиса (`START_STICKY`), поэтому `updateViaGps` мог остаться `false` при `requestUpdates=GPS`: в `dumpsys` последний интент — `act=DONOTTRACK`, в логе днями `Request location updates … gps=false` (и только единичные `gps=true`) | `qurity-mdm-android` `service/LocationService.onStartCommand` (`inputIntent == null` → `updateViaGps=false`), `ui/MainActivity.startLocationService` | Средний | ✅ **Закрыто 2026-12-21 (выкачено).** Решение: режим берётся **из конфигурации** (`LocationSamplingPolicy.gpsMode(configured, intentAction)`), интент — подсказка только пока конфигурация не загружена (Direct Boot); «стоп» уважается лишь при выключенном отслеживании, иначе переотданный `ACTION_STOP` не гасит рабочий сервис. Дополнительно сбой запуска сервиса (запрет запуска из фона на Android 12+) теперь пишется `WARN` (`Location service start failed: …`). Тесты `gpsMode*` (3). Прогон: после `kill -9` сервис поднялся заново с `gps=true`; Device Owner сохранён. **Оговорка:** ветку «протухший интент» на устройстве не воспроизвести (сервис не экспортирован) — покрыта unit-тестами |




---

- ✅ **Дефект «отчёт G9 уходил до применения политики TOTP» (найдено прогоном 2026-12-12, исправлено).**
  В `helper/ConfigUpdater.updatePolicies()` политика kill-switch (`applyAdminTotpPolicy`) применялась **после**
  `applySecurityPolicies()` (отправка `DeviceSecurityReport`) — поэтому панель узнавала о снятии второго фактора
  только на следующей синхронизации (в прогоне: отчёт 12:26:31 несёт `true`, `false` пришёл лишь в 12:41 после
  перезапуска приложения). Исправлено переносом вызова (APK 12:39:18 установлен на `RF8N90KMN9J`). Правило
  зафиксировано в `.clinerules/01-android-client.md` §2.29. Изолированная проверка «одним проходом» требует
  повторной привязки 2FA на устройстве — бэклог.
- ✅ **РЕАЛИЗОВАНО 2026-12-12: bootstrap-пароль — только из окружения, fail-closed.** `config/DataInitializer`
  больше не создаёт администратора без `QMDM_BOOTSTRAP_ADMIN_PASSWORD` (пусто → остановка старта; < 8 символов
  и прежнее значение по умолчанию → отказ; существующая учётка `admin` → переменная не нужна). Логи без пароля,
  `DataInitializerTest` — 7 тестов, выкачено на прод (`qmdm-backend:pre_bootstrap_20261212_110606`).
  Историческая запись находки:
- **`DataInitializer`: bootstrap-администратор с паролем в коде (найдено 2026-12-12, при подготовке
  аварийной процедуры; номер не присваивался).** `backend/.../config/DataInitializer.java` — `@Component
  implements CommandLineRunner` **без `@Profile`** — при отсутствии учётки `admin` создаёт её с паролем
  `admin123` (значение в коде) и ролью `ROLE_ADMIN`, без второго фактора. Риск: на пустой/восстановленной
  БД появляется администратор с публично известным паролем; при верном пароле доступен шаг
  `TOTP_SETUP_REQUIRED`, где злоумышленник может привязать **свой** аутентификатор → захват панели.
  Дополнительно это делает **запрещённым** «восстановление доступа» удалением строки пользователя.
  Рекомендации (решение владельца): `@Profile("!prod")` либо пароль из env (`QMDM_BOOTSTRAP_ADMIN_PASSWORD`),
  либо одноразовый bootstrap-токен. Разбор — `docs/panel-access-recovery.md` §5.


## 5. Что осталось сделать (roadmap)

### Ближайший горизонт

- [x] **Действия при входе/выходе из геозоны — ✅ РЕАЛИЗОВАНО (G5, миграция V34, 2026-11-24).**
      (Отметка в этом файле была устаревшей: реализация выполнена и описана в `.clinerules/03-api-contracts.md` §4.9-бис —
      `geofences.actions` (JSONB), `GeofenceActionPolicy` (SAFE/DANGEROUS), `GeofenceActionExecutor` в две фазы,
      антидребезг N=2 + cooldown, `allowDangerousActions` + `ROLE_ADMIN`, аудит `GEOFENCE_ACTION`; дефект №44
      «после коммита» исправлен 2026-11-27.)
      Действие на переход границы (другая конфигурация, команда, блокировка экрана, kiosk, push).
      Политика опасных действий — «компромисс»: `ROLE_ADMIN` + флаг зоны `allowDangerousActions`
      (default false) + гистерезис/подтверждение точками + аудит. Хранение — JSONB
      `geofences.actions`, миграция **V35**; классификация SAFE/DANGEROUS — `GeofenceActionPolicy`;
      исполнение — `GeofenceActionExecutor` (после коммита). **Android не меняется.** Полный план —
      `memory-bank/plan-geofence-actions.md`, запись — `activeContext.md` §0.0.90.
- [x] **Bluetooth allowlist — ✅ РЕАЛИЗОВАНО И ВЫКАЧЕНО (2026-12-07).** Подключение
      только к разрешённым устройствам: двухслойный подход (предсопряжение `createBond` +
      `DISALLOW_CONFIG_BLUETOOTH`), `configurations.bluetooth_allowed_devices` +
      `bluetoothEnforceAllowlist`, **миграция V43** (не V34 — номер изменён при реализации),
      compliance (`BLUETOOTH_UNEXPECTED_DEVICE`), отчёт G9 несёт сопряжённые MAC.
      Правило — `.clinerules/01-android-client.md` §2.23, запись — `activeContext.md` §0.0.89,
      статус выкатки — §верх этого файла (Ф4 пройден).
      **Остаток (ограничение платформы):** `removeBond()` публично недоступен — снятие «лишних»
      сопряжённых только best-effort (диагностика, а не удаление).
- [x] **Обратная запись «Настройки приложений» — ✅ срез 1 и срез 2 (вариант C) реализованы и выкачены**
      (2026-12-08/09; планы — `memory-bank/plan-app-settings-reporting.md`, `plan-app-settings-priority.md`).
      Срез 1: устройство сообщает фактические значения `<packageId>.<имя>` (снимок в `devices.info` через R3,
      без миграции), `commitAppPreferences` ускоряет отчёт, панель показывает секцию в информации об устройстве.
      Срез 2: приоритет значений по `lastUpdate` на клиенте (`AppSettingsMergePolicy`), эндпоинт **D17**
      «применить значение устройства в конфигурацию» (значение — из снимка, `readOnly` → 409, аудит),
      панель — статусы сравнения и кнопка «Записать в конфигурацию». Поле `readOnly` в панели — №46 (закрыт).
      **Остаток:** история значений (№45.3). Прогон обратной записи на устройстве **выполнен (2026-12-09)**: собран и установлен release-APK (R8, `3139798 Б`), устройство `SM-A315F`/`test3` сообщает `applicationSettings`, секция «Настройки приложений (с устройства)» видна. Показ кнопки «Записать в конфигурацию» требует отличающегося значения (SDK `Preferences.set` — плагин/тестовый APK).

- [x] **Доработка блокировки устройства** — закрытие LockActivity, причина блокировки per-device,
      исправление маски `setLockTaskFeatures` и блокировка Recents. Выполнено.
- [x] **Стабилизация экрана блокировки** — идемпотентный `showLockScreen()`, `onNewIntent`
      в `LockActivity`, единый `buildLockMessage()`, `setDeviceOwnerLockScreenInfo`,
      устранение петли `showContent()`. Выполнено 2026-11-10.
- [x] **Закрытие экрана блокировки без ручного Home** — ресивер на весь жизненный цикл
      (`onCreate`/`onDestroy`), `stopLockTask()` перед закрытием + явный HOME.
      Выполнено 2026-11-10 (варианты B + C; A — в резерве).
- [x] **Поле «Основное приложение (киоск)» в панели** (`mainApp`) — тип, форма, валидация
      (frontend + backend bean-validation + `sanitizeMainApp`), обработчик ошибок валидации,
      раздел в `03-api-contracts.md`. Выполнено 2026-11-10.
- [ ] **Проверить на реальном устройстве:** запуск киоска после указания `mainApp`
      (в т.ч. `kz.qurity.mdm.launcher`), недоступность клавиши «Недавние» в киоске.
- [ ] **Выдавать `WRITE_SECURE_SETTINGS` при развёртывании** (2026-11-17, §0.0.60):
      `adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS`
      — один раз на устройство; требуется для программного включения accessibility-сервиса
      (без него не работает «снимок экрана»). Проверено: разрешение **переживает** обновление
      APK и выдаётся на production user-build. Сервис после этого включается сам.
- [ ] **Выдавать `MANAGE_EXTERNAL_STORAGE` при развёртывании** (2026-12-09): без «Доступа ко всем файлам»
      клиент **не может записать** файлы конфигурации на устройство (`Operation not permitted`, scoped storage
      при `targetSdk 36`; `WRITE_EXTERNAL_STORAGE` на API 30+ не действует, `requestLegacyExternalStorage` игнорируется).
      Выдать один раз на устройство: `adb shell appops set kz.qurity.mdm.launcher MANAGE_EXTERNAL_STORAGE allow`
      (переживает обновление APK). Разрешение объявлено в манифесте, в приложении есть запрос через Settings.
      **Проверено на `RF8N90KMN9J` (2026-12-09):** после выдачи файл конфигурации записан (`/sdcard/lock_variant1.png`, 282114 Б).
- [x] **Применить миграцию V21** — применяется автоматически Flyway при старте backend;
      прод-контур пересобран и healthy, `device_lock_message` в схеме (см. §0.0.21).
- [x] Подтвердить сквозной поток логов на dev-контуре (правило + реальное устройство) — ✅ **выполнено 2026-12-10 (2б)**: правило `INFO`/все приложения, 25 записей / 6 батчей, `unsent items → 0` (см. `activeContext.md`).
- [x] **Исправить `FILE_BASE_URL`** — ✅ **Устранено 2026-11-12**: в `application.yml` дефолт
      `qmdm.files.base-url = ${FILE_BASE_URL:${SERVER_URL}/files}` (было `http://localhost:8080/files`).
      ✅ **Остаток закрыт 2026-12-05:** inline-дефолт `http://localhost:8080/files` в `FileUploadController`
      убран (`@Value("${qmdm.files.base-url}")`) — свойство всегда приходит из конфигурации (env `QMDM_FILES_BASE_URL`
      через relaxed binding); при отсутствии лучше упасть на старте, чем писать в БД нерабочие ссылки.
- [x] **Регенерация `qurity-mdm-android/app/lint-baseline.xml` — ✅ ВЫПОЛНЕНО 2026-12-16** штатной задачей AGP
      `.\gradlew.bat :app:updateLintBaselineMasterRelease` (BUILD SUCCESSFUL, 9 с). Результат измерим:
      `:app:lintMasterRelease` — **0 errors, 0 warnings** (236 записей отфильтровано baseline); было `0 errors,
      81 warnings (155 filtered)` — то есть «несовпавшие» записи от дрейфа строк больше не печатаются.
      Файл записан **UTF-8 без BOM** (проверено по первым байтам: BOM отсутствует — с BOM lint игнорировал бы baseline целиком).
      Состав записей изменился (≈800 строк диффа) — это ожидаемо для регенерации и видно в ревью.
- [x] **Проверить на устройстве приход `INSTALL_COMPLETE`** при `RECEIVER_NOT_EXPORTED` — ✅ **выполнено 2026-12-10 (`RF8N90KMN9J`)**:
      плагин `kz.qurity.shumomer` снят и поставлен заново из конфигурации — `Install completion receiver registered` →
      `App installed successfully` + `Install complete: kz.qurity.shumomer` (броадкаст доставлен от системы по нашему `PendingIntent`).
- [x] **Правило логирования для dev-конфигурации — ✅ выполнено 2026-12-10 (2б)** (см. §3): правило
      включено владельцем (`INFO`, все приложения), сквозной поток до `device_log` подтверждён
      (25 записей / 6 батчей, `unsent items → 0`, ни одного `Failed to upload`).
- [x] ~~**Решение по Node 22 для Modern Web Guidance**~~ ✅ **Решено 2026-11-17** (§0.0.61-бис):
      Node 22.23.5 установлен **системно** (`winget install --id OpenJS.NodeJS.22`).
      Проверено: CLI работает без портативного PATH; совместимость со стеком подтверждена
      (Vite 7 `^20.19.0 || >=22.12.0`, Docker `node:20-alpine`, CI `node-version: '20'`).
- [x] ~~**Мёртвый CSS**~~ ✅ **Устранён 2026-11-17** (§0.0.61-бис): удалены `styles/globals.css`,
      `styles/theme.css`, `App.css` (никем не импортировались); `animate-pulse-slow` перенесён
      в `index.css` — **анимация на экране входа заработала** (была сломана).
- [x] **Модернизация фронтенда по находкам `legacy-scan`** — **выполнено 2026-11-17**
      (§0.0.61-бис): **P0** IME-safe Enter (`utils/keyboard.ts`, `nativeEvent.isComposing`),
      **P1** все 8 модалок на нативный `<dialog>` + `showModal()` (`hooks/useModalDialog.ts`,
      CSS `dialog.modal-dialog`/`::backdrop`/`overscroll-behavior: contain`), **P2** стандартный
      `scrollbar-color` + WebKit-fallback под `@supports not`, **P5** дубль `import './index.css'`
      из `App.tsx`. `tsc` 0, `eslint` 0, build OK; `legacy-scan` **10 → 2** (осталось: `icons`
      — фильтр логотипа, и `js` — `toSorted()` в `utils/track.ts`, сознательно не правится:
      `lib: ES2022` согласован с `build.target` chrome107/firefox104).
      **ожидает решения владельца**:
      - **P0** `ime-safe-enter-submit` — `AlertSettingsForm.tsx:226`, `DeviceLogs.tsx:228`:
        нет проверки `event.isComposing` → ломается IME-ввод; **риск низкий, можно делать сразу**;
      - **P1** модалки → нативный `<dialog>`: **0** `role="dialog"`/`aria-modal` и **0** `Escape`
        при 8 модалках + 21 самописном оверлее — недоступность для клавиатуры/скринридера;
      - **P2** `::-webkit-scrollbar` → `scrollbar-color`/`scrollbar-width` (legacy оставить
        fallback'ом: Baseline только с 2025-12-12);
      - **P3** `.login-logo`: фильтр-цепочка → CSS mask / inline SVG `currentColor`;
      - **P4** `utils/track.ts:50` → `toSorted()` — **проверено, риск недооценён**:
        `lib: ES2023` на артефакт **не влияет** (эксперимент: бандл байт-в-байт тот же),
        но `build.target` Vite (`chrome107/firefox104/safari16`) **старше** Baseline
        `toSorted()` (Chrome 110 / FF 115 / Safari 16.4), а полифиллов нет →
        **рекомендация: оставить `[...points].sort()`** (одна точка, профит косметический).

- [x] Решить вопрос №1 (семантика «Все приложения») — **выбран вариант (б)**: SQL клиента исправлен на `(packageId IS NULL OR packageId = '' OR packageId = ?)`; правило с пустым packageId теперь означает «все приложения». Проверено unit-тестом SQL (5/5). Выполнено 2026-11-12
- [x] **Верифицировать `DetailedInfoWorker`** — подтверждено на живом устройстве:
      `DetailedInfo: data uploaded to server` (см. §0.0.31).
- [x] **Геолокация (`device_locations`) — реализовано на сервере.** Требование закрыто **2026-11-14**: миграция **V22** (таблица `device_locations`), `DeviceLocation` + `DeviceLocationRepository` + `LocationService` (валидация координат/времени, лимит пачки 500, 403 для неизвестного устройства), `HmdmPublicApiController.sendLocations` сохраняет данные, `GET /api/devices/{deviceId}/locations` (+`/latest`), `LocationRetentionJob`, вкладка «Геолокация» в `DeviceDetail`. **2026-11-16** добавлен трек (**D16** `GET .../locations/track` + карта Leaflet) и рантайм-настройка источника тайлов (`/settings`, V24). См. `activeContext.md` §0.0.37, §0.0.47–0.0.48.
- [x] **Проверить доставку команд (reboot / lock) через MQTT + polling на реальном устройстве** — ✅ **выполнено 2026-12-10 (2в)**:
      `lock`/`unlock`/`reboot` пройдены на `RF8N90KMN9J` (`Got Push Message, type reboot` → `Rebooting by a Push message`, `uptime` сброшен).
- [x] Заполнить `.clinerules/03-api-contracts.md` фактическими контрактами. **Выполнено 2026-11-13** (см. `activeContext.md` §0.0.30).
- [x] Покрыть ключевые сервисы тестами (JUnit 5 + Mockito) — **161 тест, 0 failures** (см. `techContext.md` §тесты: 41 из Sprint 2/3 + 15 мапперных + SSE-слой + аудит/отчёты/геолокация/настройки + compliance/ретеншен/Contract Guard). См. §0.0.33, §0.0.49, §0.0.51.
- [x] **Удалить файлы-«черновики»** — 29 шт. + `.clinerules.legacy.bak`. Выполнено 2026-11-11 (см. `activeContext.md` §0.0.4–0.0.5).
- [x] **Добавить `.gitignore`** (корень + `frontend/`) — секреты, сборка, черновики, логи. Выполнено 2026-11-11 (см. `activeContext.md` §0.0.5).
- [x] **Direct Boot (Уровень 3)** — DE-хранилище для настроек/БД, `LOCKED_BOOT_COMPLETED` → `USER_UNLOCKED`, MQTT/StatusControl в DE, WorkManager on-demand. Выполнено 2026-11-11 (см. `activeContext.md` §0.0.6).
- [x] **Краш лаунчера после ввода PIN** — NPE в `LocationSender` (оба сервера упали → `response == null` → `isSuccessful()`); guard'ы в `DetailedInfoWorker`; стектрейс падений логируется в remote-log; ложный MQTT ping-death устранён. Выполнено 2026-11-11 (см. `activeContext.md` §0.0.11).
- [x] **Краш лаунчера при SIM-событиях** — NPE в `SimChangedReceiver` (`getIccid(context,1)` = `null` на двухслотовом устройстве с одной активной подпиской); + null-safe ресиверы в `MainActivity`. Проверено на живом устройстве (SM-A315F). Выполнено 2026-11-11 (см. `activeContext.md` §0.0.12).
- [x] **«Сброс пин-кода» и «Сброс до заводских» в «Быстрых действиях»** — новые команды `RESET_PASSWORD` / `WIPE_DEVICE` (адресный `wipeData` вместо нерабочего `MASTER_CLEAR`), оба работают в Direct Boot; подтверждение в панели (для wipe — ввод слова `СБРОС`), опасные команды ограничены `ROLE_ADMIN` + аудит-лог. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.13).
- [x] **КРИТИЧНО: сброс PIN не работал** — `setResetPasswordToken()` уничтожал уже активированный токен при каждом старте `MainActivity`; `initPasswordReset()` сделан идемпотентным. Проверено на живом устройстве (новый `spblob` после ввода PIN, токен пережил reboot). Выполнено 2026-11-12 (см. `activeContext.md` §0.0.14).
- [x] **Сквозная проверка новых команд через панель** — ✅ **выполнено**: `RESET_PASSWORD`/`WIPE_DEVICE` проверены на живом устройстве (новый `spblob` после ввода PIN, токен пережил reboot); `lock`/`reboot` — 2026-12-10 (2в).
- [x] **Проверить активацию reset-token** — подтверждено: после ввода текущего пароля токен активируется и сохраняется в DE (`spblob` с меткой времени ввода), переживает перезагрузку. Выполнено 2026-11-12
- [x] **Sprint 1 техдолга (безопасность транспорта)** — HMAC-SHA256, подпись реально валидируется (проверено на живом устройстве), секреты вне репозитория, Mosquitto закрыт, CORS сужен, `FILE_BASE_URL` исправлен. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.15).
- [x] **Выкатить backend с HMAC-SHA256 на прод** `qmdm.qrity.kz` → включить `QMDM_SEND_SIGNATURE=true` → включить `QMDM_REQUIRE_SIGNATURE=true`. ✅ **Завершено 2026-11-13** — все три шага выполнены и проверены (см. подпункты ниже).
  - [x] **Backend (HMAC-SHA256 + MapStruct + config-фиксы) выкачен на прод 2026-11-13** — `qmdm.qrity.kz` (10.79.1.182) пересобран и healthy. Режим `require-signature=false` (наблюдение). См. `activeContext.md` §0.0.21.
  - [x] **Включить `QMDM_SEND_SIGNATURE=true` на клиенте** ✅ **Выполнено 2026-11-13.** Собран APK, установлен на тестовое устройство (`SM-A315F`, `test3`, Device Owner сохранён, подпись APK совпала). Проверка выявила **расхождение секретов** (клиент 43 симв. ≠ сервер 11 симв. inline), выровнено (Вариант A): серверный `shared-secret` прод-`application.yml` заменён на клиентский, backend пересобран/перезапущен. **Результат: реальные запросы устройства валидируются** (`Signature validated successfully for .../test3`; `Invalid signature` — 0). См. `activeContext.md` §0.0.22.
  - [x] **Включить `QMDM_REQUIRE_SIGNATURE=true`** ✅ **Выполнено 2026-11-13.** В прод-`application.yml` добавлено `require-signature: true` (после `shared-secret`), backend пересобран и перезапущен. **Проверено:** неподписанный запрос → **401** (`Rejected unsigned request`); подписанный → **200**; реальное устройство `test3` — `Signature validated successfully` (rejected: 0). Строгий режим активен. См. `activeContext.md` §0.0.23.
- [x] **Sprint 2 техдолга (тесты + CI)** — 30 тестов backend, `.github/workflows/ci.yml` (backend/frontend/android), починены `npm run lint` и сборка release без keystore. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.16).
  - [x] **Sprint 2: CI-доводка + расширение тестов (2026-11-13)** — тестов **30 → 41** (добавлены: маппинг `UPDATE_APP`/`GET_DEVICE_INFO`/киоск/`CLEAR_APP_DATA`, экранирование `pkg`, `null`-тип; границы 255/дефис/одиночный сегмент в `sanitizeMainApp`; контракт `null`≡`""` тела и пробельное тело в `HmacSignatureValidator`). CI: добавлены `bootJar` (backend), **`:lib:assembleRelease`** (AAR не собиралась вообще — `:app` от неё не зависит), информационный полный `lintMasterRelease` + артефакт. См. `activeContext.md` §0.0.32.
- [x] **Разобрать 89 замечаний ESLint** и включить `lint` блокирующим в CI (техдолг № 16) — закрыто в Sprint 4 (см. строки ниже).
- [x] **Sprint 3 техдолга** — `try/catch` во всех ресиверах (`Boot`/`UserUnlocked`/`Shutdown`/`Admin`), утилита `ResponseUtils` (null-safe разбор ответов) в 8 классах, правило «Все приложения» в логах. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.17).
  - [x] **Sprint 3: остатки по ресиверам / `safeBody()` (2026-11-13)** — дочищены **все** оставшиеся точки: (№2.2) `try/catch(Throwable)` + null-`intent` добавлены в 8 ранее незащищённых `onReceive` (`StatusControlService`, `LockActivity`, `ConfigUpdater.appInstallReceiver`, `MainActivity.stateChangeReceiver`/`unlockReceiver`, `PushNotificationMqttWrapper.debugReceiver`, **lib** `QurityMDM.configUpdateReceiver`) — всего **12/12** `onReceive` защищены; (№2.1) `ResponseUtils.body()`/`isOkBody()` применены в `MigrationHelper`, `GetRemoteLogConfigTask`, `DetailedInfoWorker` (×2) и secure-ветках `GetServerConfigTask` (устранены double-`body()` и незащищённый `body().string()`). См. `activeContext.md` §0.0.31.
- [x] **Sprint 4 техдолга (фронтенд)** — разобраны все 89 замечаний ESLint (→ **0**): `no-explicit-any` 55, `set-state-in-effect` 13, `no-unused-vars` 11, `static-components` 5, `rules-of-hooks`/`purity`/`only-export-components` по 1. Утилита `utils/apiError.ts`, guard-в-рендере вместо эффектов, вынос `useAuth` в `contexts/auth.ts`. `tsc` чист, `vite build` зелёный. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.18).
- [x] **Индексы SQLite (техдолг № 4.1)** — `DatabaseHelper` v6, индексы по `ts` для `logs`/`locations`/`info_history` (`onCreate` + `onUpgrade`). Выполнено 2026-11-12.
- [x] **Включить `lint` блокирующим в CI** — убран `continue-on-error` в `.github/workflows/ci.yml`. Выполнено 2026-11-12 (после разбора всех замечаний).
- [x] **MapStruct для DTO (backend)** — 6 мапперов в `com.qmdm.mapper/` (`DeviceMapper`, `GroupMapper`, `CommandMapper`, `PushHistoryMapper`, `ApplicationMapper`, `ApplicationVersionMapper`), `componentModel="default"` + статический `INSTANCE`. Ручные `fromEntity`/`from`/`toResponse` делегируют в мапперы (call-sites и тесты не менялись). `lombok-mapstruct-binding` уже в annotationProcessor. 30 тестов зелёные, `bootJar` собран. Выполнено 2026-11-12 (см. `activeContext.md` §0.0.19).
- [x] **MapStruct (продолжение)** — `ConfigurationService.toResponse` и `DeviceService` переведены на мапперы (11 новых в `com.qmdm.mapper/`): `ConfigurationMapper` (переименования `usedefaultdesign`/`blockstatusbar`), `ConfigurationApplicationMapper` (3 источника + вычисляемые `action`/`applicationVersionId`), `ConfigurationApplicationSettingMapper`, `ConfigurationFileMapper`, `ConfigurationActionMapper`, `LoggingRuleMapper`, `ServerConfigMapper` (плоские поля конфигурации → hmdm `ServerConfig`, нормализация Boolean), `ApplicationSettingMapper`, `RemoteFileMapper`, `ActionMapper`, `CommandRequestMapper` (`type→String` null-safe, `expiresAt→epoch seconds`) + утилита `MapperSupport`. Все — `unmappedTargetPolicy = ERROR`. Ручной `@Mapping`/ручной код в сервисах **устранён** (0 остатков). Тестов **41 → 56** (`ConfigurationMappersTest` 6, `DeviceMappersTest` 9). Выполнено 2026-11-13 (см. `activeContext.md` §0.0.33).
- [x] **Аудит stateful-API (№ 2.3)** — новый `memory-bank/stateful-api-audit.md`: 20 вызовов классифицированы (🔒 защищено / ✅ идемпотентно / ⚠️ замечание), 3 закрытых инцидента, **1 открытое замечание** (ориентация — `setOrientation`; accessibility-список **закрыт 2026-12-23**: `SystemUtils.autoSetAccessibilityPermission` объединяет список, см. §4.1 документа). Выполнено 2026-11-12.
- [x] **Room — обоснование отказа** — новый `memory-bank/adr-001-no-room.md` (ADR: 6 аргументов, условия пересмотра). Выполнено 2026-11-12.
- [x] **Фикс RabbitMQ-env в compose (Sprint 6)** — backend был `unhealthy` (503) из-за `ACCESS_REFUSED`: сервису `backend` не пробрасывались `RABBITMQ_*`. Добавлены согласованные с сервисом `rabbitmq`. Локально стек снова healthy. Выполнено 2026-11-13 (см. `activeContext.md` §0.0.20). **Критично для прод-выката.**
- [x] **Sprint 6: AsyncTask → WorkManager** — ✅ **Завершено 2026-11-13.** Мигрированы 6 классов + 13 анонимных вызовов (Партии 1–5). `AsyncTask` в коде — **0** (остался только в Javadoc). Проверено на живом устройстве `RF8N90KMN9J`, включая Direct Boot (locked-режим).
  - [x] **Партия 1 (2026-11-13)** — `SendDeviceInfoTask` → `worker/SendDeviceInfoWorker` (разовый `scheduleOnce` + периодический `schedulePeriodic`), удалён дублирующий вложенный `MainActivity.SendDeviceInfoWorker`. `compileMasterRelease` + `assembleMasterRelease` ✅ (lint 0 errors), APK 9.06 МБ. **Проверено на живом устройстве `RF8N90KMN9J`: `device info sent successfully (HTTP 200)`, Worker результат `SUCCESS`, лог загрузки классов чист.** См. `activeContext.md` §0.0.24.
  - [x] **Партия 2 (2026-11-13)** — `pro/LocationSender` (`AsyncTask.execute(Lambda)`) → `worker/LocationSenderWorker` (пачки по 10, `ExistingWorkPolicy.KEEP`, primary→secondary, `sendPendingLocations()` для `DetailedInfoWorker`); удалён synthetic `LocationSenderExternal`; вызывающий код `pro/worker/DetailedInfoWorker` переведён на новый вход. `assembleMasterRelease` ✅ (lint 0 errors). **Проверено на живом устройстве: `LocationSender: 3 items sent`, очередь `locations` → 0.** См. `activeContext.md` §0.0.25.
  - [x] **Партия 3 (2026-11-13)** — `task/GetServerConfigTask`, `task/GetRemoteLogConfigTask`, `task/ConfirmRebootTask` (`extends AsyncTask`) → `extends util/BackgroundRunner` (single-thread executor + main-thread `onPostExecute`; поведение/порядок сохранены, call-sites не менялись). `assembleMasterRelease` ✅ (lint 0 errors). **Проверено на живом устройстве: сквозной успешный путь доставки конфигурации (`Configuration updated` → `Device owner: true` → `Update flow completed`), без `FATAL`/`CalledFromWrongThread`.** См. `activeContext.md` §0.0.26.
  - [x] **Партия 4 (Direct Boot) (2026-11-13)** — `task/ConfirmDeviceResetTask`, `task/ConfirmPasswordResetTask` → `extends util/BackgroundRunner`; 8× `AsyncTask.execute(...)` в `worker/PushNotificationProcessor` → `BackgroundRunner.run(...)` (добавлен статический `run(Runnable)`). `assembleMasterRelease` ✅ (lint 0 errors). **`AsyncTask` в коде — 0** (остался только в Javadoc). ✅ **Direct Boot (locked) проверен на устройстве** (с согласия владельца): при `RUNNING_LOCKED` отработали `BackgroundRunner.run()` + `doInBackground()` + `onPostExecute()`, 0 крашей; после разблокировки — полный цикл. См. `activeContext.md` §0.0.28.
  - [x] **Партия 5 (2026-11-13)** — 13 анонимных `new AsyncTask` → `new BackgroundRunner`: `ConfigUpdater` ×6, `MainActivity` ×5, `MigrationHelper` ×1, `InitialSetupActivity` ×1 (импорты обновлены; call-sites не менялись). `assembleMasterRelease` ✅ (lint 0 errors); кодировка UTF-8/CRLF сохранена. **Проверено на живом устройстве: пайплайн `Configuration updated` → `setActions()` → `Update flow completed` → `device info sent (HTTP 200)`, `onPostExecute` идёт через `Handler.handleCallback` (UI-поток), без крашей.** См. `activeContext.md` §0.0.27.
- [x] **SQLite-слой: декларативная схема + типизированные привязки (техдолг № 10–11)** — 2026-11-13: `CREATE TABLE IF NOT EXISTS`, единый `applySchema` из `onCreate`/`onUpgrade`, идемпотентный `ensureColumn` (PRAGMA), `DATABASE_VERSION` 6→7, `String[]`→`Object[]` во всех `execSQL`, починен `LogTable.deleteOldItems`. Валидация: `sqlite3` 13/13 PASS + живое устройство `RF8N90KMN9J` (v6→v7 без ошибок). См. `activeContext.md` §0.0.29.
- [ ] **Проверить Direct Boot на реальном устройстве: полная матрица** — прогон из `activeContext.md` §0.0.6a.
      ✅ **Частично проверено:** Samsung `SM-A315F`/`RF8N90KMN9J` (API 30, locked→unlocked, MQTT + `BackgroundRunner` + push-канал) — работает (§0.0.28).
      ❌ **Осталось:** API 24 (нижняя граница), API 33+ (новые ограничения FBE), иные OEM-прошивки.
- [x] **Заполнить `.clinerules/03-api-contracts.md`** фактическими контрактами — **выполнено 2026-11-13**: реестр приведён к коду backend (REST `/rest/**` + `/api/**`, DTO, authorization, MQTT-топики, форматы ошибок). См. `activeContext.md` §0.0.30.
- [x] **Встроить `npm run typecheck` в CI/сборку** — **выполнено 2026-11-13**: шаг `Type check` в job `frontend` был добавлен ранее и остаётся блокирующим; в рамках доводки он расширен до **`npm run typecheck:all`** — проверяются **оба** TS-проекта: `tsconfig.app.json` (`src/**`) **и** `tsconfig.node.json` (`vite.config.ts`), который `vite build` только транспилирует и НЕ проверяет типами (это была реальная дырка: ошибка типа в `vite.config.ts` проходила CI). См. `activeContext.md` §0.0.34.

### Вне области (решением владельца)

- **Скрытие системного лаунчера** (`setApplicationHidden` для `com.sec.android.app.launcher`
  на Samsung A31) — **не реализуем**. Обоснование: при отключённом `LauncherAlias` устройство
  остаётся без HOME-провайдера; скрытие снимается автоматически при потере device owner;
  OEM-прошивки могут держать в этом пакете часть системного UI. Изоляцию обеспечиваем
  lock-task + `addPersistentPreferredActivity` + user restrictions.
- **Уточнение (2026-12-18, V57):** решение касается именно **системного лаунчера**. Полноценный
  `setApplicationHidden` для **приложений** (в первую очередь предустановленных Samsung — Daily,
  Bixby и др., которые нельзя удалить) **реализован**: per-config флаг `hidden` в карточке
  «Приложения конфигурации». Лаунчер остаётся в клиентском `never-hide` списке
  (`util/AppHidePolicy`). Спека — `memory-bank/plan-app-hidden.md`.

### Средний горизонт

- [x] **Вынести секреты из кода** — ✅ **Выполнено 2026-11-12/13.** `REQUEST_SIGNATURE`/`LIBRARY_API_KEY`
      → `local.properties` (в `.gitignore`); `qmdm.security.shared-secret` → env `QMDM_SHARED_SECRET`;
      Mosquitto `passwd`/`acl` не коммитятся. ⚠️ **Остаточный риск:** в Android секреты попадают в APK
      через `buildConfigField` (извлекаемы) — полноценно закрывается только серверной валидацией
      владения устройством; в клиенте — отдельная задача (Keystore не применим к compile-time константе).
- [x] **Перейти на HMAC-SHA256 + обязательная проверка подписи** — ✅ **Выполнено 2026-11-12/13:**
      `HmacSHA256` + constant-time сравнение; прод в строгом режиме (`QMDM_REQUIRE_SIGNATURE=true`,
      неподписанный → 401). Проверено на живом устройстве (см. §0.0.22–0.0.23).
- [x] **Закрыть Mosquitto + ограничить CORS** — ✅ **Выполнено 2026-11-12:** `allow_anonymous false`,
      `password_file`, `acl_file`; CORS — явный список заголовков (без `*` при `allowCredentials(true)`),
      origins из конфигурации.
- [x] **Мигрировать `AsyncTask` → WorkManager** — ✅ **Выполнено 2026-11-13** (см. Sprint 6, §0.0.24–0.0.28).
- [x] **Версионирование клиентского API — закрыто решением: НЕ вводим (ADR-003).**
      Пути остаются без `/v1` (`/api/devices`, `/api/configurations`, `/rest/**`). Причина: у контура `/api/**` единственный
      потребитель — сама панель, и она деплоится вместе с backend; контур устройств уже версионирован префиксом проекта
      (`{project}/rest/...`), а форма API защищена Contract Guard (`backend/api/api-surface.txt` + `ApiSurfaceSnapshotTest`).
      **Триггер пересмотра:** второй потребитель `/api/**` (мобильное приложение администратора, внешняя интеграция)
      **или** раздельная поставка панели и backend. См. `memory-bank/adr-003-api-versioning.md`, `.clinerules/03-api-contracts.md` §7.4.
- [x] **Android Lint: закрыт (гибрид)** — **выполнено 2026-11-13**: безопасные замечания
      исправлены в коде (**92 → 31 errors**), остаток — в `app/lint-baseline.xml`, полный
      `:app:lintMasterRelease` стал **блокирующим в CI**. Техдолг №18 закрыт, см. §0.0.36.
- [x] **i18n клиента (переводы для 11 локалей) — закрыто удалением локалей (2026-12-10, №49).**
      Локали сокращены до **EN (default) + RU** (решение владельца: «языки особо не нужны, пока только RU ENG»);
      11 языковых каталогов (`values-cs/ar/de/es/fr/ja/pl-rPL/pt/zh-*`) удалены ⇒ задача «24 строки без переводов»
      неактуальна. Проверено: у наших строк в APK остались только `DEFAULT` и `ru`, lint — 0 errors / 41 warnings,
      baseline 222 → 215; каталог `values-es` удалён, поэтому опечатки-акценты в испанском тоже сняты.
      **Возврат языка — отдельный шаг:** восстановить файл (`git checkout` либо `temp/deleted-locales/`) →
      `:app:lintMasterRelease` → обновить baseline (рецепт — `progress.md` №49).

### Дальний горизонт

- [x] **Живое обновление панели (SSE) — Sprint 7** — ✅ **Реализовано и протестировано 2026-11-15**:
      событийный слой `com.qmdm.event`, `GET /api/events/stream` + одноразовые тикеты,
      fan-out с фильтрацией по authority, nginx `proxy_buffering off`, фронт `useServerEvents`
      + индикатор «Live»; polling с 10–15 с снижен до страховочных 5 мин (не в фоне).
      Валидация: 79 backend-тестов ✅ (29 новых), `tsc` ✅, lint ✅, `vite build` ✅, `bootJar` ✅.
      **Сквозной тест на локальном Docker-стеке (11 проверок)** ✅: тикет одноразовый, поток
      через nginx (`ready`/`domain-event`/`:hb`), события `device.updated`/`command.status`/`audit.created`,
      фильтрация по authority (VIEWER не видит `audit.created`). Попутно исправлен дефект:
      `PATCH /api/devices/{id}/configuration|group|bulk/group` не публиковали `device.updated`.
      См. ADR `adr-002-live-updates-sse.md`, `activeContext.md` §0.0.40.
- [x] **Выкатить SSE на прод** (`qmdm.qrity.kz`) — ✅ **Выполнено 2026-11-15**. Дрейф-сверка
      (LF-манифест 273 лок. / 258 прод; `prod-only` строк в перезаписываемых файлах = 0 → прод был
      ровно на нашем baseline), бэкап 18 файлов + откатные теги `predeploy_20261115_071430`,
      34 файла (LF-нормализация), точечная вставка `qmdm.events.*` в yml (`YAML_OK`) и
      `location = /api/events/stream` (`proxy_buffering off`) в nginx (`nginx -t` → success),
      `buildx bake` → `docker compose up -d --no-deps backend frontend` (backend healthy за ~40 с).
      **Проверки на проде:** панель держит подписки (`SSE subscribed: user=admin`), реальное устройство
      `test3` → `SSE fan-out: type=location.created delivered=1`; HMAC-строгий режим не нарушен;
      `/api/events/*` без JWT → 403; helpdesk/`qurity.kz` не перезапускались. Откат — `techContext.md` §3.1a.
      См. `activeContext.md` §0.0.42.
- [x] **Удалён публичный `POST /api/auth/register`** — ✅ **Выполнено 2026-11-15** (решение владельца:
      «опасно и не нужно»). Эндпоинт был публичным (`permitAll()`) → любой из интернета мог создать
      учётную запись в MDM-панели (`04-security-mdm.md` §6.2); к тому же не работал (`ROLE_USER` нет
      в БД) и не использовался (UI регистрации нет). Удалены: метод контроллера, метод сервиса,
      DTO `RegisterRequest`, тест, правило доступа, настройка. Тесты: 79/79 ✅. На проде →
      `404 Not Found`; `login`/`/rest/**` (HMAC) не затронуты. См. `activeContext.md` §0.0.43.
- [x] **Прод-конфиг централизован в `.env`** (+`${ENV}` в compose/yml) — ✅ **Выполнено 2026-11-15**
      без изменения эффективных значений (сверка SHA до/после — `ALL_OK`). Попутно устранён риск:
      прежний `.env` содержал устаревшие `DB_PASSWORD` и `QMDM_REQUIRE_SIGNATURE`. См. §0.0.43.
- [x] **Управление пользователями панели** — ✅ **Реализовано и выкачено на прод 2026-11-15**.
      Административный контур `/api/admin/users` (только ADMIN: правило `/api/admin/**`
      + `@PreAuthorize`): список/поиск, создание, изменение (email/ФИО/роли/enabled),
      сброс пароля, удаление. DTO `dto/user/*` (поля пароля нет), `UserService` с инвариантами:
      запрет навредить себе и оставить систему без администратора, роли только из справочника
      `roles`, пароли только BCrypt и без логирования. Аудит `USER`/`PASSWORD_RESET`;
      `Role.permissions` закрыт `@JsonIgnore`. UI: страница `/admin/users`
      (+ `UsersTable`, `UserFormModal`, `PasswordResetModal`, `ConfirmDeleteUserModal`),
      пункт меню виден только ADMIN. Валидация: **99 backend-тестов**, `tsc`, `eslint`,
      `vite build` — всё зелёное. Прод-проверки (read-only) пройдены: классы в jar, `200`
      со списком, `404` на несуществующий id, `403` без JWT, `password` отсутствует в ответе
      и аудите. См. `activeContext.md` §0.0.45 (реализация), §0.0.46 (выкатка).
- [x] **Коды ответов API: `ResponseStatusException` сохраняет свой статус** — ✅ **Исправлено
      и выкачено 2026-11-15** (найдено при прод-проверке предыдущего пункта). Системный дефект:
      `GlobalExceptionHandler` имел единственный `@ExceptionHandler(RuntimeException.class)`
      с жёстким `400`, а `ResponseStatusException` — его наследник, поэтому **весь** `/api/**`
      отдавал `400` вместо заявленных `404`/`409`/`403`. Добавлен отдельный обработчик
      (`@ExceptionHandler(ResponseStatusException.class)` → `ex.getStatusCode()`); локальный
      обработчик контура устройств сохранил приоритет. Регрессия закрыта
      `GlobalExceptionHandlerTest` (5 шт.). См. `activeContext.md` §0.0.46,
      `.clinerules/03-api-contracts.md` §2.2a.

- [ ] **Шаг 2 SSE (при необходимости):** двусторонний интерактив (remote support/консоль) —
      WebSocket/STOMP (`spring-boot-starter-websocket`), задел в `EventStreamService` уже есть
      (транспорт изолирован в одной точке).
- [ ] **Fan-out для нескольких инстансов backend** — сейчас один контейнер, `ApplicationEventPublisher`
      + память процесса достаточно. При масштабировании — Redis Pub/Sub (`RedisTemplate` уже доступен)
      или RabbitMQ `device.events` в одной точке `EventStreamService`.
- [x] **Аудит-лог действий администратора** — ✅ **Выполнено 2026-11-14** (техдолг №20):
      таблица `audit_log` (V23), `AuditService` (REQUIRES_NEW, IP, JSONB-детали без секретов),
      `GET /api/audit` (ADMIN) + страница `/admin/audit`; покрыты CRUD устройств/конфигураций/групп/
      приложений, команды, bulk/import, push `/send`, подтверждения reset/reboot/password с устройства.
- [x] **План §15 доведён до конца: срок хранения refresh-токенов в «Хранение данных»** —
      ✅ **Выкачено 2026-11-25** (тем же днём). Реализация в первом заходе была неполной: джоб и
      ключ БД `retention.refresh.token.days` (V35) созданы, но раздел UI/DTO не обновлён — ключ был
      «сиротой» (8 соседних сроков редактируются в панели). Завершено: `RetentionSettingsDto` +
      `RetentionSettingsService` (чтение/запись/describe), `types/index.ts`,
      `RetentionSettingsForm.tsx` (поле «Refresh-токены (истёкшие/отозванные)»). План → `search`/
      `retrieve` Modern Web Guidance (`form`/`validate-input-after-interaction`) выполнен.
      Точечная выкатка `temp/authrefreshdeploy/apply_retention.sh` (4 файла, без yml-патча, без
      миграций): **`MD5_ALL_OK (4)`**, `bake exit=0`, backend healthy, Flyway остался **v35**;
      прод подтверждён (класс + бандл). Тесты **397/397**, `typecheck:all` ✅, `lint` ✅.
      Safety-теги `pre_retention_20261125_172205`, бэкап `/home/qmdm/authretention_backup_20261125_172205`.
- [x] **Просроченный JWT: нет уведомления о перелогине, данные не отображаются** —
      ✅ **Исправлено И ВЫКАЧЕНО на прод 2026-11-25** (§0.0.95, вариант Б). Причины: `extractUsername`
      без `try/catch` → `ExpiredJwtException` → `/error` → **500** вместо `401`; нет
      `AuthenticationEntryPoint`/`AccessDeniedHandler` (аноним получал 403); в `client.ts` редирект
      на `/login` **закомментирован**; SSE бесконечно ретраил протухшим токеном; refresh-токенов не
      было. Исправление: `JwtAuthenticationFilter` под try/catch + `JsonAuthenticationEntryPoint` (401)
      / `JsonAccessDeniedHandler` (403); **refresh-токены** (миграция **V35** `refresh_tokens`,
      `RefreshTokenService` с ротацией и отзывом цепочки, `POST /api/auth/refresh` + `/logout`,
      аудит `AUTH_*`); фронт: `api/tokens.ts` (single-flight refresh), `client.ts` (401 → refresh →
      повтор; 403 сессию не завершает), `AuthContext.sessionExpired` (уведомление + `/login`),
      `events.ts` (без вечного ретрая). Тесты **397/397** (+16), Contract Guard — только **+2 маршрута**,
      `typecheck`/`lint`/`build` ✅. **Прод:** `MD5_ALL_OK (26)`, **Flyway v35**, backend healthy,
      аноним → **401** (было 403), refresh(мусор) → **401** (было 500), соседние сайты не тронуты;
      safety-теги `pre_auth_20261125_161324`, бэкап `/home/qmdm/authrefresh_backup_20261125_161324`,
      скрипты `temp/authrefreshdeploy/`.
- [x] **Дефект №43 — геозона не сохранялась (400 на `PUT /api/geofences/{id}`)** — ✅ **Исправлено
      и выкачено 2026-11-25** (§0.0.94). Причина: рукописный `isActive()` в JSONB-DTO
      `GeofenceAction` под Lombok `@Data` давал Jackson-свойство `active`, которое писалось в JSONB,
      но не читалось обратно; Hibernate при dirty-check (`deepCopy` = `fromString(toString(...))`)
      отвергал его штатным Jackson (`FAIL_ON_UNKNOWN_PROPERTIES=true`) → `Could not deserialize string
      to java type`. Исправление: `@JsonIgnore` на `isActive()` + `@JsonIgnoreProperties(ignoreUnknown=true)`
      на классе; новый регрессионный `GeofenceActionJsonTest` (**4** теста, строгий `ObjectMapper`).
      Тесты **381/381**. Выкатка точечная (только backend; `temp/g5deploy/apply_fix.sh`), прод
      **bytecode- и runtime-проверен**: в `app.jar` `@JsonIgnore` на `isActive()`, round-trip на
      прод-классах `ROUND_TRIP_OK=true`, `HAS_ACTIVE_FIELD=false`. Правило внесено в
      `02-server-backend.md` §6a.2.7 и `03-api-contracts.md` §4.9-бис.
- [x] **Выкатка G5 + журнал аудита на прод** — ✅ **Выполнено 2026-11-25** (§0.0.93):
      23 файла (15 изменённых + 8 новых), `MD5_ALL_OK`, дифф без `ONLY_PROD`; `buildx bake`
      `exit=0`; **Flyway V34 применена** (`now at version v34`); backend healthy ~50 с,
      `/actuator/health` UP; колонки БД на месте, 2 существующие зоны работают с `actions=NULL`
      (обратная совместимость), `/api/geofences` и `/api/audit` без токена → 403; бандл — 8/8
      маркеров. Safety-теги `pre_g5_20261125_091030`, бэкап `/home/qmdm/g5_backup_20261125_091030`.
      Скрипты — `temp/g5deploy/`.
- [x] **G5 — действия при входе/выходе из геозоны** — ✅ **Реализовано 2026-11-24** (§0.0.92):
      миграция **V34** (`geofences.actions` JSONB, `allow_dangerous_actions`,
      `geofence_device_state.pending_inside_count`/`last_action_at`); `GeofenceAction`,
      `GeofenceActionPolicy` (SAFE/DANGEROUS), `GeofenceActionExecutor` (afterCommit,
      идемпотентность, аудит `GEOFENCE_ACTION`); подтверждение **N=2** точками + cooldown 5 мин;
      опасные действия — только `ROLE_ADMIN` + флаг зоны (403/400, перепроверка при исполнении);
      панель — `GeofenceActionsEditor`, колонка «Правила». **Клиент не меняется** (push-типы уже
      поддерживаются) → выкатка без нового APK. Разбор — `adr-007-geofence-actions.md`,
      `03-api-contracts.md` §4.9-бис.
- [x] **Аудит-лог: человекочитаемые объекты и детали** — ✅ **Выполнено 2026-11-24** (§0.0.91):
      вместо сырого `entityId` в колонке «Объект» показывается **имя** (из снимка `details.name`/
      `username`), «Детали» — пары «метка: значение» вместо JSON, справочники id→имя для ссылок
      (группа/конфигурация/приложение), бейдж «опасная». Backend: DELETE-точки
      `ConfigurationController`/`GroupController`/`ApplicationController`/`GeofenceController`
      дополнены `name` (берётся до удаления). Новый `frontend/src/utils/audit.ts`;
      `.clinerules/03-api-contracts.md` §4.4a — правило человекочитаемости.
- [x] **QR-развёртывание: «Не удалось настроить устройство» — ✅ ИСПРАВЛЕНО 2026-11-24 (дефект №42).**
      Отказ происходил **до** сетевого запроса: `PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME`
      отдавался без слэша (`kz.qurity.mdm.launcher.AdminReceiver`), AOSP
      `StoreUtils.stringToComponentName` парсит это в `null`, `ProvisioningParams.validateFields()`
      бросает `IllegalArgumentException`. Исправлено: flattened-форма `package/class`
      (`flattenComponent`), страховочный `PROVISIONING_DEVICE_ADMIN_PACKAGE_NAME`,
      тесты `DeviceQrControllerTest` **5 → 9**. Разбор — `activeContext.md` §0.0.88,
      `systemPatterns.md` §6.3, `.clinerules/03-api-contracts.md` (D13).
- [x] **QR-развёртывание: разбор ошибки на Redmi Go — ✅ ИСПРАВЛЕНО И ВЫКАЧЕНО НА ПРОД 2026-11-24.**
      Найдено 4 причины: (1) **рассогласование ключей** QR-бандла — сервер клал `mdmServerUrl`, а
      клиент читает `kz.qurity.mdm.BASE_URL`/`DEVICE_ID`; (2) QR не нёс `DEVICE_ID` (ручной ввод);
      (3) **IMEI в конфигурации enrollment не использует** — он нужен в карточке **устройства**
      (`findByImeiOrDeviceId`), иначе 403; (4) дефолт `PROVISIONING_DPC_PACKAGE=com.hmdm.launcher`
      ≠ `kz.qurity.mdm.launcher` → нет APK DPC в QR. Исправлено: клиентские ключи в bundle,
      `DEVICE_ID` в QR, **409** при отсутствии APK, дефолт пакета, отбрасывание чужого receiver-компонента.
      `DeviceQrControllerTest` (5). Разбор — `activeContext.md` §0.0.86, `systemPatterns.md` §6.3.
- [x] **G7 — метрики Prometheus + Grafana — ✅ РЕАЛИЗОВАНО И ВЫКАЧЕНО НА ПРОД 2026-11-24.**
      Бизнес-метрики: `config/MdmMetrics` (счётчики: enrollment, команды, push, телеметрия,
      артефакты, удалённые сессии) + `job/MetricsGaugeJob` (gauge раз в минуту: устройства по
      статусам/онлайн, **размеры таблиц телеметрии** — видно работу ретеншена, активные сессии).
      Экспорт `/actuator/prometheus` (`micrometer-registry-prometheus`). **Доступ — HTTP Basic с
      технической ролью `MONITORING`** (отдельная `SecurityFilterChain` `@Order(1)` +
      `security/MetricsAccessFilter`; учётные данные только из env, **fail-closed 401**,
      constant-time; не JWT панели). **`management.endpoint.prometheus.access` удалён** — в SB
      **3.3.11** его нет (молчаливый no-op, ложная защита). Инфраструктура — профиль `monitoring`
      (`docker compose --profile monitoring up -d prometheus grafana`): Prometheus наружу не
      публикуется, Grafana — `127.0.0.1:3001`; datasource + дашборд (13 панелей) провижнятся из
      `monitoring/grafana/**`. Секреты — `.env`. **Проверки:** backend **350 тестов** (0 падений;
      +7 `MetricsAccessFilterTest`), `docker compose config` ✅, JSON дашборда ✅. Разбор —
      `techContext.md` §3.3c, `.clinerules/03-api-contracts.md` §7.4, `04-security-mdm.md` §3a.3.
      **Выкатка (2026-11-24):** код G7 в образе backend (`MetricsAccessFilter`,
      `MdmMetrics`, `BOOT-INF/lib/micrometer-registry-prometheus-1.13.13.jar`).
      Активация мониторинга — **отдельным аддитивным шагом** (файлы с секретом контура
      не выкатываются целиком): `qmdm.metrics` в прод-`application.yml`, env `QMDM_METRICS_*`
      + сервисы prometheus/grafana под профилем `monitoring` в прод-`docker-compose.yml`,
      `monitoring/**` в `/home/qmdm/QMDM`. `docker compose config` → **COMPOSE_OK**;
      без профиля основной стек не меняется. **Запуск — по решению владельца:**
      задать `QMDM_METRICS_USERNAME/PASSWORD` и `GRAFANA_ADMIN_PASSWORD` в `.env`,
      затем `docker compose --profile monitoring up -d prometheus grafana`.
- [x] **Ретеншен и ротация логов/телеметрии на сервере — ✅ ЗАКРЫТО 2026-11-22 (вариант B + новые джобы).**
      Единый раздел «Хранение данных» (`/api/settings/retention`, S7/S8; миграция **V33**,
      `service/RetentionSettingsService`) — все сроки в одном месте; per-config политика
      (логи/detailed info) остаётся **переопределением**. Закрыты пробелы: **`audit_log`**
      (365 дней, `AuditLogRetentionJob` 05:50) и **`push_history`** (90 дней,
      `PushHistoryRetentionJob` 05:55) — раньше **не ротировались вовсе**; геолокация получила
      **свой** срок (`retention.location.days`, ранее брала чужое поле detailed info).
      Устройства **без конфигурации** теперь тоже чистятся (глобальные ключи `retention.*`).
      **Каскад uploads (Ф3):** файл версии удаляется вместе с версией/приложением, только если
      URL не используется другой версией. **Ротация Docker-логов:** `docker-compose.yml` —
      `logging: json-file` + `max-size 10m`/`max-file 5`. Аудит удаления — `scope=retention`;
      самоочистка `audit_log` фиксируется системной записью (`username=system`).
      Проверки: backend **343 теста** (+4 класса ретеншена), Contract Guard +2 маршрута,
      frontend `tsc`/`lint`/`build` ✅, V33 проверена на живой БД (транзакция+ROLLBACK).
      **ВЫКАЧЕНО НА ПРОД 2026-11-23:** V33 применена (`33|true`), backend healthy,
      `GET /api/settings/retention` → 200; **ротация Docker-логов** применена (6 qmdm-сервисов,
      `json-file max-size=10m max-file=5`, соседи не тронуты). §0.0.84-бис.
      **Осталось:** Grafana-дашборды — отдельная задача (G7).
- [x] **G7 — метрики/дашборды по парку — ✅ РЕАЛИЗОВАНО 2026-11-23** (см. выше: Prometheus + Grafana, профиль `monitoring`).
      **Версия сборки доступна:** `GET /actuator/info` (build-info, B5′.4) — требует аутентификации, nginx не проксирует.
- [x] **B1.1 — compliance-политики (Спринт B):** миграция **V26**, `ComplianceEvaluator`
      (7 кодов нарушений), `ComplianceService`, `ComplianceEvaluationJob` (ежечасно),
      оценка при приёме detailed info / enrollment / смене конфигурации, фильтр `?compliance=`
      в списке устройств, отчёт `GET /api/reports/compliance`, UI (колонка «Соответствие»,
      фильтр, чип, карточка в форме конфигурации). Выполнено 2026-11-16. **Не выкачено на прод.**
- [x] **Contract Guard (B5′):** снимок формы API `backend/api/api-surface.txt` (82 маршрута)
      + `ApiSurfaceSnapshotTest` в CI; правило эволюции контракта (`.clinerules/03-api-contracts.md` §7),
      ADR-003 (полное `/api/v1/**` отклонено), удалены мёртвые `permitAll()`. Выполнено 2026-11-16.
- [x] **B2 — геозоны и оповещения (Спринт B):** миграция **V27** (`geofences`,
      `geofence_device_state`, `alerts` + 5 ключей `app_settings`), `GeofenceEvaluator`
      (хаверсин + ray casting), `GeofenceService`, `AlertService`, `AlertSettingsService`,
      `AlertChannelService` (webhook + e-mail), `GeofenceMonitorService`, контроллеры
      `/api/geofences` и `/api/alerts` + `/api/settings/alerts`, джобы `GeofenceMonitorJob`
      (15 мин) и `AlertRetentionJob` (05:00), SSE-событие `alert.created`, UI (`/geofences`
      с картой-редактором, `/alerts` с фильтрами и подтверждением, форма настроек в `/settings`,
      бейдж неподтверждённых). 33 новых теста. Выполнено 2026-11-16. **Не выкачено на прод**
      (для внешних каналов нужны env `QMDM_ALERT_WEBHOOK_URL`, `QMDM_ALERT_SMTP_*`).
- [x] **B2.5 — геозоны на карте трека устройства:** `utils/geofence.ts` (отбор зон
      по серверной логике `findApplicable`), слой геозон на Leaflet-**панели** ниже трека,
      переключатель видимости и легенда в `DeviceTrackPanel`, deep-link
      `/alerts?geofenceId=...` из таблицы геозон. Выполнено 2026-11-16. **Не выкачено на прод.**
- [x] **B3.1 — артефакты удалённой поддержки (серверная часть):** миграция V28, хранилище
      `ArtifactStorage`/`LocalArtifactStorage` (каталог `/app/artifacts`, volume `artifacts_data` —
      **не** в публичном `uploads`), одноразовые токены (`SecureRandom`, в БД SHA-256,
      constant-time), R13–R16 (declare/upload/list/status), AR1–AR4/S5–S6, `ArtifactRetentionJob`
      (05:30), SSE `artifact.created`, аудит `ARTIFACT`. Выполнено 2026-11-16. **Не выкачено на прод
      — но выкатка безопасна без нового APK.**
- [x] **B3.2 — команды удалённой поддержки:** `CommandType.REQUEST_SCREENSHOT|LIST_FILES|PULL_FILE`
      + push-маппинг (`requestScreenshot`/`listFiles`/`pullFile`, payload `{artifactId, path?}`),
      `RemoteSupportService` — guard'ы `apiLevel ≥ 30` (**409**), `disableScreenshots=true` (**403**),
      роль VIEWER исключена для снимка экрана (**403**), белый список каталогов + запрет `..`
      (**400**), запись артефакта `PENDING` с `createdBy`, аудит `REMOTE_SUPPORT`/`ARTIFACT`.
      Выполнено 2026-11-16. **Выкатывается без нового APK.**
- [x] **B3.4 — панель:** панель «Удалённая поддержка» в карточке устройства
      (`components/artifacts/RemoteSupportPanel.tsx` + `RemoteSupportParts.tsx` + `ArtifactRow.tsx`
      + `FileListingView.tsx` + `artifactLabels.ts`): кнопка снимка (блокируется при `apiLevel < 30`
      и для VIEWER, причина — в `title`), форма запроса каталога (подсказка по белому списку),
      файловый браузер (навигация вверх/в подкаталог, выгрузка файла, отметка «обрезано лимитом»),
      список артефактов (скачивание blob-ом, удаление с инлайн-подтверждением, короткий SHA-256).
      `api/artifacts.ts` — `useDownloadArtifact`; `api/events.ts` — тип `artifact.created` +
      инвалидация `['artifacts']`/`['file-listings']`/`['audit']`; `pages/DeviceDetail.tsx` —
      подключение панели + права (`canWrite` = не VIEWER) + подписи новых команд;
      `pages/Settings.tsx` + `components/settings/ArtifactSettingsForm.tsx` — ретеншен и лимит.
      Выполнено 2026-11-16. Валидация: `typecheck:all` / `lint` / `build` — чисто.
- [x] **B3.3 — Android-клиент:** `FileAccessPolicy` (белый список каталогов + запрет `..` и
      управляющих символов), `ScreenshotCapture` (`takeScreenshot(displayId, Executor, cb)`,
      API ≥ 30, `CountDownLatch` + таймаут), `ArtifactUploadWorker` (declare → upload → status
      через WorkManager, primary → secondary, `Result.retry()`), `ServerService` (+4 метода),
      пропуск `/rest/artifacts/upload/` в `SignatureInterceptor`, `canTakeScreenshot="true"`,
      `getInstance()` в accessibility-сервисе, `FileAccessPolicyTest` (9 тестов).
      Выполнено 2026-11-16. Валидация: compile + lint + unit-тесты + assembleRelease — всё зелёное.
- [x] **Починка 3 разрывов связки (сервер + клиент):** `ArtifactDeclareRequest.artifactId`
      (+ `ArtifactService.findPendingByArtifactId`, переиспользование по `id`+`deviceId`+`PENDING`),
      `LIST_FILES` без фантомного артефакта (`prepareRequest` → `null`), дедупликация push
      только для `configUpdated` (иначе терялись команды одного типа). +7 backend-тестов → **244**.
      Обратно совместимо (`commandId` — legacy-путь). Выполнено 2026-11-16.
- [x] **Выкатка Спринта B на прод (2026-11-17):** 125 файлов (36 изменённых + 86 новых +
      инфраструктура), **V25–V28 применены**, backend `healthy` (UP: db/redis/rabbit/diskSpace/ping),
      frontend пересобран, три домена не тронуты (`qurity-web`/`quirty-helpdesk-*` Up 3 days),
      volume `artifacts_data` смонтирован. Откат: `bash /tmp/b3deploy/rollback.sh 20261117_104906`.
      Скрипты и разбор — `temp/b3deploy/`, `activeContext.md` §0.0.58, `techContext.md` §3.1a.
- [x] **Дефект mail-health устранён (2026-11-17):** `spring.mail.host` (даже пустой) создавал
      `JavaMailSender` → `MailHealthIndicator` → `/actuator/health` = 503 при работоспособном
      backend. Исправлено: `management.health.mail.enabled: false` + `MANAGEMENT_HEALTH_MAIL_ENABLED`
      в compose (фикс без пересборки).
- [x] **Выкатка APK (B3.3) на test3 + сквозная проверка remote support (2026-11-17):**
      `adb install -r` (Device Owner сохранён, 0 FATAL); accessibility-сервис включён,
      `capabilities=129` (128 = `CAN_TAKE_SCREENSHOT`); **сквозной путь пройден**: панель →
      `requestScreenshot` → устройство → `declare` → `upload` → **`READY`** (2 059 117 байт,
      `image/png`, SHA-256 сверен сервером, токен погашен); `LIST_FILES` → листинг
      (`/sdcard/Download`, 15 записей); фантомных артефактов от `LIST_FILES` — **0**
      (подтверждение правки связки на живом контуре). См. `activeContext.md` §0.0.59.
- [x] **Документ приведён к коду (2026-11-17):** L5 (`/api/device-logs/levels` — «любой
      аутентифицированный», не «публичный»), семантика `[public]` в снимке контракта,
      фактическое поведение `/actuator/info` (SPA-fallback, не 404), новое правило
      `01-android-client.md` §2.13 (accessibility-сервис для снимка).
- [ ] **Выкатка APK по панели (необязательно — только для проверки автообновления):**
      `versionName` = `5.25` и в APK, и в записи панели, а клиент решает об обновлении по
      **`versionName`** (`InstallUtils.areVersionsEqual`) → устройства снимут приложение со
      списка («versions match → skipping»). Нужно: поднять `versionName`/`versionCode`
      (например 5.26 / 14260), пересобрать APK, загрузить в панель
      (`/api/files/upload-apk-info` + `POST /api/applications/{id}/versions`), привязать версию
      к конфигурации. **Блокера нет:** парка устройств нет (`techContext.md` §3.0), на тестовое
      устройство APK ставится и по `adb install -r` (проверено с оптимизациями №31).
      Решение владельца — нужна ли проверка пути автообновления через панель.
- [ ] **Accessibility-сервис: выдать `WRITE_SECURE_SETTINGS`** — шаг провижининга устройства
      для снимка экрана. Уточнено 2026-11-17 (§0.0.60): сервис **включается
      программно** — `AccessibilityServiceHelper.ensureEnabled` вызывается из
      `MainActivity.startServices`, `ServiceHelper.startServices` и
      `ConfigUpdater.updateRemoteLogConfig` (самовосстановление на каждой синхронизации),
      список сервисов при этом **объединяется** (не перезаписывается — эталон
      `AccessibilityServiceHelper.addComponent`, 13 тестов). Прежнее утверждение «программно
      он нигде не включается» **устарело**: `SystemUtils.autoSetAccessibilityPermission` был
      исправлен (был дефект — писал одну строку вместо списка и сносил чужие сервисы).
      Осталось **только** выдать разрешение при провижининге (см. пункт ниже) и установить
      APK. Без `WRITE_SECURE_SETTINGS` приложение не падает — `ensureEnabled` возвращает
      `false`, пишется `WARN`, `MainActivity` показывает диалог ручного включения;
      `listFiles`/`pullFile` работают и без сервиса.
- [x] **G10 — удалённое управление (remote control): ✅ ЗАВЕРШЕНО, ВЫКАЧЕНО И ПРОВЕРЕНО
      НА ЖИВОМ УСТРОЙСТВЕ (2026-11-20).** **Свой агент** на новых технологиях
      (aPuppet-код **не копируем**: LICENSE отсутствует, `github.com/h-mdm/apuppet-android` снят,
      `apuppet.org` перешёл к Perforce Puppet). Выполнено **после приёмки B3**.
      ✅ **Проектирование завершено 2026-11-19** — **ADR-004** принят
      (`memory-bank/adr-004-remote-control-transport.md`): транспорт **WebSocket `wss://`**
      через существующий nginx (порт не добавляется), кадры **JPEG** из
      `AccessibilityService.takeScreenshot()`; инъекция — `dispatchGesture` + `ACTION_SET_TEXT`
      (`INJECT_EVENTS` невозможен: `signature|privileged`); агент — **в лаунчере**
      (`kz.qurity.mdm.launcher.remote`), сессия живёт в **`RemoteControlService`** (FGS,
      `NOTIFICATION_ID = 114`) с TTL, heartbeat, watchdog и обязательным индикатором.
      Отклонены: **WebRTC/Janus** (`MediaProjection` требует диалога согласия у экрана —
      для безлюдного киоска неприменимо), **MQTT-WS** (контур устройств, ADR-002),
      **отдельный APK** (второй контур R8/CI), **сессия внутри accessibility-сервиса**
      (смешение вечного сервиса с короткой сессией). Правило §1.1 `01-android-client.md`
      уточнено (1.1.1 фон / 1.1.2 существующие сервисы / 1.1.3 интерактивная сессия) —
      запрет **скрытого** фона сохранён. Контракт помечен в `03-api-contracts.md` §4.10.
      ✅ **Спайк G10.0 ВЫПОЛНЕН 2026-11-19 на `RF8N90KMN9J`** (временный прибор в
      `CheckForegroundAppAccessibilityService`, после замеров удалён): **480p JPEG q60 =
      113–153 мс, 24.8–36.5 КБ, ≈0.6–0.9 Мбит/с при 3 fps**; **платформенный rate-limit**
      `takeScreenshot` (без паузы 1/10, 250 мс — 10/10, 300 мс — стабильно) ⇒ рабочая частота
      **3 fps**, `errorCode=3` = backpressure; **A/B-доказательство по жестам**: без
      `canPerformGestures` `dispatchGesture()` вернул `true`, но callback НЕ пришёл (жест не
      выполнен), с атрибутом — `completed=true`; **узлы чужого приложения доступны** при
      существующем `packageNames`-фильтре. Добавлен `canPerformGestures="true"`
      (release APK 4.44 МБ, тесты 32/32, Device Owner сохранён, MQTT/config/логи работают).
      Техдолг **№35 закрыт**, **№36** (rate-limit) учтён.
      ✅ **G10.1 (серверная часть) РЕАЛИЗОВАНА 2026-11-19:** миграция **V29**
      (`remote_sessions` + 4 ключа настроек), модель/репозиторий, DTO `dto/remote/`,
      **`RemoteControlPolicy`** (чистые функции), `RemoteSessionTokenService` (одноразовый
      токен, в БД только SHA-256), `RemoteSessionService` (guard'ы: 409/403/404),
      `RemoteSessionController` (RT1–RT3), контур устройств **R17–R19**
      (`claim`/`config`/`close`), команды `START|STOP_REMOTE_CONTROL` + push-маппинг,
      аудит `REMOTE_SESSION`, SSE `remote.session`, `RemoteSessionWatchdogJob`
      (TTL каждую минуту + ретеншен 30 дней), правила `SecurityConfig` **выше** общих
      `/api/devices/**`. **Тесты: 282 (было 244) → +38** (политика 15, сервис 16, токены 7),
      **0 падений**; Contract Guard — дифф **только 6 добавлений**, удалений нет;
      **V29 проверена на живой БД** (транзакция + ROLLBACK: `TABLES=1`, `KEYS=4`).
      **Найдено и исправлено 2 дефекта в собственном коде:** NPE от `Map.of` с null-значением
      (заменено на `LinkedHashMap`) и **порядок правил в `SecurityConfig`** — общие
      `/api/devices/**` перекрывали новое правило (Spring применяет первое совпавшее).
      ✅ **G10.1b + G10.2 + G10.3 + G10.4 РЕАЛИЗОВАНЫ И ВЫКАЧЕНЫ НА ПРОД (2026-11-19/20):**
      серверный WS-контур **R20**, клиент `kz.qurity.mdm.launcher.remote` (+ FGS `RemoteControlService`),
      панель (`components/remote/**`), итоговая документация (ADR-004 §«G10.4»). Прогон на живом
      устройстве нашёл **4 реальных дефекта** (push-топик, HMAC на `wss`, «мёртвый» лимит Tomcat 8 КБ,
      потреблённый тикет) — все исправлены. **Итог E2E:** `PENDING → ACTIVE (0 с) → кадр 67 691 Б JPEG
      → ввод → CLOSED/STOP`, Device Owner сохранён; backend **319** / Android **89** тестов, APK 4.46 МБ.
      Замеры боевого прогона: кадр **~101 КБ**, **1.97 fps**, **1.65 Мбит/с**. **Техдолги №37/№38 закрыты,
      ВЫКАЧЕНЫ НА ПРОД И ПРОВЕРЕНЫ НА УСТРОЙСТВЕ (2026-11-20):** V30 применена (`30|30|t`),
      кадр **384×854** / **36.3 КБ** / **2.39 fps** / **0.71 Мбит/с**, `framesSent=18` при остановке
      с панели, устройство **0 FATAL**.
      Разбор — `activeContext.md` §0.0.78/§0.0.77/§0.0.76, `adr-004` §«G10.4-бис»/§«G10.4».
- [x] **G13 — аналитика таймсерий устройств — ✅ РЕАЛИЗОВАНО И ВЫКАЧЕНО НА ПРОД 2026-11-24.**
      `GET /api/stats/timeseries?range=24h|7d|30d|90d` (`stats:read`), `TimeseriesService`
      (непрерывный ряд, пустые бакеты = 0), native-агрегаты `date_trunc`+`to_char` по
      **стеночным** колонкам (`device_log.received_at`, `commands.created_at`,
      `devices.enrolled_at`); панель — страница «Аналитика» + `ActivityTimeseriesChart`
      (2 оси), SSE-инвалидация `['timeseries']`; **новых миграций/индексов не требуется**.
      Тесты `TimeseriesServiceTest` (7). Разбор — `activeContext.md` §0.0.87,
      `03-api-contracts.md` §4.5. **Выкатка (2026-11-24):** 37 файлов, `MD5_ALL_OK`,
      `only_prod=0` (откатов нет), safety-теги `pre_g13_20261124_080051`, backend
      `BUILD SUCCESSFUL in 10m 3s` / frontend `built in 4m 46s`, backend **healthy**;
      **прод-проверка:** `7d` → `interval=DAY`, logs 4096 / commands 3 / enrollments 1;
      `24h` → `interval=HOUR` (24 точки); `42y` → откат к `7d`.
- [x] Спринт B (P1 из `competitive-analysis.md`) — **закрыт:** G13 (аналитика таймсерий) выкачен на прод 2026-11-24.
      **Выполнены:** B3.1–B3.4 (remote support: сервер + Android +
      панель, приёмка на `test3` — §0.0.58/§0.0.59), B1.1 (compliance), B4 (ретеншен логов),
      B5′ (версионирование/Contract Guard), B2 + B2.5 (геозоны с оповещениями),
      **G10 — удалённое управление (см. выше)**.
- [x] **G9 — Certificate / VPN / encryption policy (Спринт C, P2)** — ✅ **Реализовано 2026-11-22**
      (всё три, решением владельца): миграция **V32**, `/api/certificates` (C1–C4), R21
      `/rest/devicesecurity/public/{number}`, раздача CA в `ServerConfig.caCertificates`,
      клиент `SecurityPolicyManager`, compliance +3 кода, UI (страница «Сертификаты» + блок
      «Безопасность» в форме конфигурации). См. `adr-005-security-policies.md`, `activeContext.md` §0.0.81.
      ✅ **Прогон на устройстве выполнен 2026-11-22** (на нём найден и закрыт дефект №40 — отзыв CA
      не доходил до устройства); факт выкатки и проверки — §2 этого файла (запись 2026-11-22) и
      `adr-005-security-policies.md` §5a.
- [ ] Multi-tenant режим (если потребуется).

---

## 6. Как поддерживать этот файл

1. При завершении задачи — переносить пункт из §5 в §2 (или отмечать сделанное).
2. Обнаруженный техдолг — сразу в §4 с указанием места и риска.
3. Не удалять историю без причины: снятые пункты помечать как выполненные, а не стирать.
4. Синхронизировать с `activeContext.md`: там — фокус, здесь — общая картина.

**P3 — compliance-код «мониторинг неактивен» (`MONITORING_INACTIVE`), 2026-12-13: ЗАКРЫТО.**
Клиент сообщает состояние accessibility-сервиса (`accessibilityEnabled`/`accessibilityCanEnable` → `devices.security_accessibility_*`,
**V50**, nullable — `null` = «не сообщено», нарушением не считается); серверное правило гейтится `blockUnlistedApps`
(`CompliancePolicyDto.requireMonitoring`); панель показывает карточку «Мониторинг (accessibility)» с причиной при
`canEnable=false`; `null`/выключенный гейт нарушением не являются (4 чистых теста). **Выкачено на прод** (Flyway
**50|t**, backend `healthy`, панель-чанк `DeviceDetail-CjrwGWKr.js` байт-в-байт локальной, `/api` **401**, панель **200**,
APK `Success`). **Прогон R9 на `RF8N90KMN9J`:** гейт ON + сервис выключен → `MONITORING_INACTIVE` в `compliance_violations`;
право возвращено + гейт OFF → клиент сам восстановил сервис, нарушение очистилось. Бэкап/теги:
`pre_monitoring_inactive_20261213-010329`. Разбор, уроки (broadcast/force-stop в киоске блокируются; форс-синк — установка
APK или `PushNotificationWorker`; SQL на прод — файлом) — `memory-bank/plan-monitoring-inactive.md` §10.


**Telegram: вывод из эксплуатации самописного коннектора + переход на нативный (2026-12-13).** 
По решению владельца автономный запуск агента по сообщению реализуется НАТИВНЫМ cline connect telegram (cli 3.0.75), 
а не самописным контуром. Самописный выведен из эксплуатации: снята Scheduled Task QMDM-TelegramWatcher, 
остановлены watcher.mjs/watchdog.mjs, выполнен cline mcp remove telegram (инвариант 'один поллер на токен' — иначе целые Bot API дают 409). 
Добавлен .clineignore (защита секретов от агента, R7). Спека: memory-bank/plan-telegram-autonomous.md (R1–R10, матрица трассируемости, 
миграция/откат), решение: memory-bank/adr-017-telegram-autonomous.md. Найденные ограничения: jq в системе НЕТ, ash — WSL-заглушка, 
поэтому POSIX-хук PreToolUse надёжно не сработает → гейт опасных команд деградирован до --no-tools//tools off//yolo off; 
логи ~/.cline/data/logs разрослись (hub-daemon.log ≈246 МБ, cline.log ≈55, hooks.jsonl ≈39) — переименование живого файла разрешено, 
добавлен 	ools/rotate-cline-logs.ps1 (dry-run по умолчанию; поведение после ротации требует проверки). 
Осталось: запуск коннектора владельцем (токен — читать файл-секрет запрещено 04 §1.1); гейт-хук (нужен jq); ротация (прогон).


**Telegram: контур настроен по решениям владельца (2026-12-13).** 
Реализовано: токен -> ~/.cline/telegram.env (или env TELEGRAM_BOT_TOKEN); обёртка 	ools/telegram-connector.ps1 (fail-closed без токена, 
--mode plan --no-tools по умолчанию, -Mode act для автономного режима, -Stop); автозапуск — Scheduled Task QMDM-TelegramConnector 
(at logon, hidden, restart 999x1min, unlimited); ротация логов — задача QMDM-ClineLogRotate (ежедневно 03:00, -Apply). 
Задача коннектора проверена: LastTaskResult=2 (ожидаемо, токена пока нет) + запись в 	elegram-connector.log. 
Задача ротации проверена: LastTaskResult=0; НАЙДЕНО и учтено: файлы, открытые долгоживущим процессом (hub-daemon.log — hub, cline.log — CLI-сессия), 
переименованием НЕ ротируются (процесс пишет в архив) — скрипт теперь ПРОПУСКАЕТ занятые файлы (проверка эксклюзивным открытием) с WARN; 
для hub-daemon.log средство — cline hub upgrade. Состояние логов возвращено к корректному (сплит устранён). 
Гейт: --no-tools (хук PreToolUse отложен — jq нет). Осталось владельцу: setx TELEGRAM_BOT_TOKEN "<TOKEN>". 
Спека обновлена (plan-telegram-autonomous.md §6.2/6.3/7/9/10/11, dr-017 §5).


**Telegram: коннектор запущен, надзор реализован (2026-12-13).** 
Токен заполнен владельцем в ~/.cline/telegram.env (формат проверен, значение не выводилось). Обёртка 	ools/telegram-connector.ps1 
успешно подняла нативный коннектор: [telegram] connected as @qmdm_bot mode=polling, mode=plan, 	ools=off, 409 нет. 
НАЙДЕНО и уточнено: (1) hub коннектор НЕ перезапускает (после Stop-Process он не вернулся) -> добавлен 	ools/telegram-supervisor.ps1 
(цикл 'нет коннектора -> запустить', 60 с), задача QMDM-TelegramConnector переведена на супервизор (at logon, unlimited, restart-on-failure); 
(2) детектор коннектора должен матчить и cline.exe, и 
ode.exe по connect telegram — проверка 'только cline.exe' давала ложное 'не работает' и цикл stop/start (теперь флапа нет). 
Состояние: коннектор жив, задача Running, ротация Ready. Осталось (открыто): изоляция учёткой/sandbox (вопрос №5). Тест inbound — за владельцем: написать боту.


**Telegram: исправлено 'не выполняет команды / не составляет отчёты' (2026-12-13).** 
Причина: в обёртке жёстко был зашит --no-tools (агент не мог ни читать, ни исполнять), а -Mode act от владельца 
не включал инструменты; плюс супервизор при перезапуске возвращал plan (виден в логе: 08:50:53 -> plan после 08:47:06 -> act). 
Исправление: 	elegram-connector.ps1 - инструменты ВКЛЮЧЕНЫ по умолчанию (--enable-tools, --mode act), 
доступен безопасный режим -Mode plan -NoTools; выбор режима/инструментов сохраняется в ~/.cline/telegram-connector.cfg.json; 
	elegram-supervisor.ps1 читает cfg и перезапускает в выбранном режиме. 
Состояние: коннектор mode=act tools=on, задача Running, уведомление в чат отправлено. Если модель deepseek-ai/DeepSeek-V4.1-Flash 
не поддержит вызов инструментов - заменить модель/провайдер в настройках ~/.cline.


**Трек геолокации: P0 (заморозка при покое + stability gate + alpha-beta сглаживание) — реализовано и выкачено (2026-12-13).** 
Повод владельца: «сильный разброс без интернета, координаты скачут в помещении». Диагноз по коду: постобработка трека сильная (серверные speed/spike/median/accuracy + панельные стоянки/Дуглас-Пекер), 
но нет признака «стоит/движется» и locationMinDistanceM=0 — фиксы дрейфуют внутри своей погрешности; это же даёт ложные геозоны. 
Решение: клиентский гейт на акселерометре (util/MotionQualityPolicy + helper/MotionStateProvider, без разрешений и без GMS — Play Services на контуре нет), 
серверный α–β фильтр представления (service/location/TrackSmoothingFilter), аддитивные настройки панели (заморозка/подтверждение покоя/сглаживание). Миграций нет. 
Сборки зелёные (backend gradlew test, frontend build, Android unit+assemble+lint). Выкатка: бэкап+теги pre_location_quality_20261213-103232, backend healthy, панель-чанк байт-в-байт, /api 401, панель 200, APK установлен. 
Факт прогона: стоя, при интервале 60 с и валидном фиксе 12.9 м — 2 точки за 10 мин (без заморозки ожидалось ~10). Коммит 75089e9. 
Уроки: Android-тесты — JUnit 4 (junit:junit:4.13.2), не JUnit 5; logcat на киоске затоплен рендером (буфер ~4000 строк/~1 мин) — проверять по БД.


**UI: иконки в меню администратора клиента (2026-12-13).** 
Регресс/пропуск по требованию R7 плана plan-ui-revamp.md ('секции/иконки/радиусы из токенов'): кнопки AdminActivity были без иконок (доказано скриншотом меню на RF8N90KMN9J). 
Исправлено: 11 векторных drawable ic_admin_* (свой набор, без новых зависимостей; цвет внутри — admin_text / red), у каждой кнопки в ctivity_admin.xml добавлены ndroid:drawableStart + ndroid:drawablePadding=12dp. 
Проверка: :app:assembleMasterRelease BUILD SUCCESSFUL; в APK apt2 dump resources показывает все 11 drawable/ic_admin_* (0x7f08005d..67); APK установлен на устройство. 
Примечание: панельные E2E по API заблокированы — у dmin включён TOTP (login -> TOTP_REQUIRED), нужен код владельца или отдельное решение.


**AGPS/SUPL-релей (A-GPS в закрытой сети без интернета) — РЕАЛИЗОВАНО И ВЫКАЧЕНО (2026-12-15).**
Панель задаёт адрес SUPL-релея (`suplEnabled`/`suplHost`/`suplPort` в «Настройки → Геолокация и трек»;
`app_settings` ключи `locations.supl.*`, дефолты `false`/`null`/`7275`); адрес уходит устройству в `ServerConfig`;
клиент применяет `Settings.Global.supl_host/supl_port` (идемпотентно; при явном выключении снимает **свою**
настройку — не «залипает»; без `WRITE_SECURE_SETTINGS` — `WARN`, без падения). Спецификация — `plan-agps-offline.md`,
решение — `adr-021-agps-offline-supl-relay.md`, runbook релея — `docs/supl-relay-runbook.md`. **Миграций БД нет**,
форма маршрутов не менялась (`api-surface.txt` без диффа). Файлы: backend (`LocationSettingsDto`/`LocationSettingsService`/
`dto/hmdm/ServerConfig`/`ServerConfigMapper`), панель (`types/index.ts`, `LocationSettingsForm.tsx`), Android
(`launcher/json/ServerConfig`, новые `util/SuplConfigPolicy`, `helper/SuplConfigApplier`, `ConfigUpdater`).
Тесты: backend `LocationSettingsServiceTest` **5/5**, Android `SuplConfigPolicyTest` **6/6**; панель `typecheck:all`/`lint`/`build` ✅.
**Выкатка prod** (`qmdm@10.79.1.182`, штамп `20261215`): бэкап `/home/qmdm/suplbk_20261215`, теги
`qmdm-{backend,frontend}:pre_supl_20261215`; backend **healthy**, `HEALTH=200`/`API=401`/`PANEL=200`;
в `app.jar` `ServerConfig.class` содержит `suplHost`; прод-чанк `Settings-heOYar6L.js` = локальной сборке.
**Прогон R2/R6 на `RF8N90KMN9J` (2026-12-15) пройден** (перепроверен 22:15/22:17): `app_settings` → sync → `settings get global supl_host` = заданный, лог `SUPL settings applied`; затем `enabled=false` → sync → `null`, лог `SUPL override removed` (обратимость). Платформа запись **приняла** (`SettingsProvider isChangeAllowed: supl_host`) — риск ADR-021 «A31 игнорирует `supl_host`» **снят**.
**SUPL-релей ПОДНЯТ НА ПРОДЕ (2026-12-15) и фича ВКЛЮЧЕНА.** Релей — отдельный compose-проект `qmdm-supl` (`nginx:alpine`, `stream` L4 passthrough; файлы — `supl-relay/` в репозитории, `/home/qmdm/QMDM/supl-relay/` на сервере): слушает `10.79.6.195:7275/7276` и `10.79.1.182:7275/7276` → `supl.google.com:7275/7276`, TLS не терминируется (**без MITM**). Публично **не выставлен** (`5.104.235.10:7275` закрыт снаружи; у сервера нет публичного IP). **Важно:** устройства резолвят `qmdm.qrity.kz` → **`10.79.6.195`** (split-horizon DNS) — только он достижим с корпоративного APN (`10.79.1.182` — `Destination Host Unreachable`), поэтому `suplHost=10.79.6.195`. **Сквозной путь доказан:** с устройства `nc 10.79.6.195 7275` → `rc=0`; лог релея — `10.80.14.73 … status=200 upstream=142.251.127.192:7275` (устройство → релей → Google SUPL). Прод-настройка: `locations.supl.enabled=true`, `host=10.79.6.195`, `port=7275`; устройство применило (`supl_host=10.79.6.195`). **Ресурсы:** тонкий TCP-прокси; сервер 4 CPU/16 ГБ RAM (~13 ГБ свободно), load < 0.4. **Осталось (по желанию):** TTFF до/после на **холодном** старте (`docs/supl-relay-runbook.md` §0).
**Обследование A31 (2026-12-15) — критично: `supl_host` на устройстве НЕ используется, A-GPS сломан у корня.** ROM-конфиг (`/system/etc/gps_psds.conf` → `SUPL_HOST=supl.qrity.kz`; `gps_debug.conf`; `agps_profiles_conf2.xml` профиль `GOOGLE`; `mnl.prop NLP_enable=1`) и `/system/etc/hosts` (`10.77.6.194 supl.qrity.kz` **и** `supl.google.com`) направляют весь SUPL на **`10.77.6.194`** — хост **недоступен** (nc timeout; `nc 10.79.6.195 7275` с устройства — OK). Следствие: assistance data не грузятся, холодный фикс медленный/невозможный; прямых SUPL-соединений GNSS→релей не наблюдалось → риск ADR-021 «A31 игнорирует `supl_host`» **подтвердился**. Правка `/system/etc/hosts` на устройстве **невозможна** (user-сборка + dm-verity: remount fail; `iptables nat` — permission denied). **ИСПРАВЛЕНО на тестовом устройстве (2026-12-16):** на root-устройстве (`RF8N90KMN9J`, user-build + **Magisk**) hosts **меняется** — прежний вывод «невозможна» **снят**: `supl.qrity.kz` **и** `supl.google.com` → **`10.79.6.195`** (bind-mount живьём + модуль Magisk `/data/adb/modules/qmdm_supl_hosts` для персистентности). **Ключевое:** подставляемому файлу обязательна SELinux-метка `u:object_r:system_file:s0` — иначе `netd` его игнорирует (резолв отдаёт таблицу, загруженную при загрузке) и даже `setprop ctl.restart netd` не помогает. **Проверено:** `ping supl.qrity.kz` → `10.79.6.195`; `nc supl.qrity.kz 7275/7276` → OK; в логе релея — `10.80.14.73 … status=200 upstream=142.251.127.192:7275/7276` (устройство → релей → Google SUPL). **Осталось:** (1) **DNS-репоинт `supl.google.com`** → `10.79.6.195` — `supl.qrity.kz` владелец уже перевёл (2026-12-16, проверено: с не-rooted `RF8NA0A7SPB` имя → `10.79.6.195`, `nc` OK, в логе релея — соединения от `10.80.14.72`), но `supl.google.com` корпоративный DNS отдаёт мёртвый `10.77.6.194`, а на части образов это и есть `SUPL_HOST` (удалять запись нельзя — уведёт на недостижимый настоящий Google); публичная зона — устаревшая `supl.qrity.kz → 10.79.1.194`; (2) живая SUPL-сессия вендорского стека MTK (mnld/mtk_agpsd) и TTFF — на объекте (на стенде 2–3 спутника, фикса нет; рестарт `mtk_agpsd` + GNSS сессии не дал); (3) **персистентность модуля ПРОВЕРЕНА перезагрузкой** (2026-12-16, с разрешения владельца): hosts применён при загрузке (метка `system_file`, монтирование с userdata), резолв → `10.79.6.195`, Device Owner сохранён, клиент поднялся (MQTT `connect success!`, `Configuration updated`, логи/локации уходят), 0 FATAL; (4) для парка — правка **образа/прошивки** (hosts требует root). TTFF на холодном старте дистанционно **не измерить** (2–3 спутника, `SV Count 0/2`, фикса нет минутами). Детали — runbook §0.1.


**Дефект ключей ограничений устройства ИСПРАВЛЕН И ВЫКАЧЕН (2026-12-19).**
Три значения каталога «Ограничения устройства (Android)» (`RestrictionCatalog` + зеркало
`RestrictionSelector.tsx`) не совпадали ни с одной строкой платформы и **не действовали** на
устройстве: `no_config_private_dns` → `disallow_config_private_dns` (API 29),
`no_apps_control` → `no_control_apps` (API 21), `no_camera` → `disallow_camera_toggle` (API 30).
Найдено при составлении каталога де-блоата Samsung (`plan-samsung-debloat.md` §10); доказано
сверкой множеств `javap` по `android.jar` (API 28/29/31/33/36) и поиском строк в `services.jar`/
`framework.jar`, снятых с `RF8N90KMN9J`. Исправлено: backend-каталог + панель + нормализация
«легаси»-написаний (`LEGACY_ALIASES`) + **Flyway V58** (данные: `configurations.restrictions`,
`device_profile_settings.value`); тесты `RestrictionCatalogTest` (+3) и новый
`RestrictionKeysFixMigrationTest` (2) — BUILD SUCCESSFUL; панель `typecheck:all`/`lint`/`build` — 0.
Выкатка `qmdm@10.79.1.182` (бэкап `restrictfix_backup_20261219-143352`, теги
`pre_restrictfix_20261219-143352`): backend healthy, Flyway **V58 applied**, панель 200 / API 401,
прод-чанк `ConfigurationForm-D7Ao4LWK.js` = локальной сборке. Прогон на `RF8N90KMN9J` (в контуре —
`test3`): A/B по Private DNS — с ключами `disallow_config_private_dns,no_control_apps,
disallow_camera_toggle` все три применяются (`dumpsys user`), запись Private DNS **блокируется**;
без них — проходит; состояние возвращено (`restrictions = NULL`, `private_dns_mode = null`).
Остаток (бэклог §11.6 `plan-samsung-debloat.md`): пустой `catch` в
`Utils.lockUserRestrictions/releaseUserRestrictions/unlockUserRestrictions` — клиент глотает отказ
платформы; правка отдельным шагом (нужна пересборка и установка APK).
**Клиент: пустой catch у ограничений убран + механизм дефекта доказан (2026-12-19, вечер).**
`Utils.lockUserRestrictions` / `releaseUserRestrictions` / `unlockUserRestrictions` больше не глотают
исключения — отказ платформы пишется `WARN` через `RemoteLogger` (+ `printStackTrace`). Клиент собран
(`testMasterReleaseUnitTest` **322/322**, `assembleMasterRelease` с R8, `lintMasterRelease` — 0 ошибок);
APK (`app/build/outputs/apk/master/release/app-master-release.apk`, 3.0 МБ) подписан **v2+v3** и
установлен `adb install -r` на `RF8N90KMN9J` (Device Owner сохранён).
Эксперимент на устройстве: конфигурация `no_config_private_dns` (легаси) → клиент **вызвал**
`addUserRestriction` (собственный учёт клиента `shared_prefs/mdm_restrictions.xml`), но **исключения
нет** и ключ **не сохранён** (`dumpsys user` его не показывает) ⇒ платформа **молча игнорирует
неизвестный ключ**. Вывод: основная защита — серверная канонизация (каталог + `LEGACY_ALIASES` +
миграция V58), клиентский `catch` этот случай не ловит; усиление — бэклог §11.8
(`plan-samsung-debloat.md`) — сверка фактического набора `dpm.getUserRestrictions()` с запрошенным.
Регресс на новом APK: канонические ключи (`disallow_config_private_dns,no_control_apps,
disallow_camera_toggle`) применяются, предупреждений нет. Состояние возвращено:
`restrictions = NULL`, `applied_restrictions` пуст, `private_dns_mode = null`.

**Клиент: проверка «принято, но не действует» — закрыт бэклог §11.8 (2026-12-19, вечер).**
Платформа **молча игнорирует** неизвестный ключ ограничения (см. запись выше), поэтому клиент теперь
сверяет **фактический** набор `DevicePolicyManager.getUserRestrictions(admin)` с запрошенным:
чистая `RestrictionPolicy.mismatched(requested, mustBeSet, actual)` (+**5** JVM-тестов,
`RestrictionPolicyTest` **8 → 13**) и `Utils.logIneffectiveRestrictions(...)` — после `add`/`clear`
расхождение пишется `WARN` `User restrictions not applied/removed (...)`. Сборка: тесты **327/327**
(38 наборов), R8-релиз, lint — 0 ошибок; APK пересобран (3.0 МБ), подпись **v2+v3**, установлен
`adb install -r` (Device Owner сохранён). Прогон на `RF8N90KMN9J`: (1) «легаси»-ключ
`no_config_private_dns` → `W QurityMDM: User restrictions not applied (addUserRestriction):
no_config_private_dns` — **дефект §10 перестал быть невидимым**; (2) канонические ключи → применены
(`dumpsys user`) и **тишина** (ложных срабатываний нет — `getUserRestrictions(admin)` на Samsung
отдаёт верный набор); (3) снятие → тишина. Состояние возвращено: `restrictions = NULL`,
`applied_restrictions` пуст, `private_dns_mode = null`. Тестовые векторы `RestrictionPolicyTest`
переведены на канонический `disallow_camera_toggle` (было `no_camera` — недействующий ключ).

**Панель: пресет «де-блоат Samsung» — выкачен и проверен на устройстве (2026-12-19, 22:28–22:39).**
Бэклог §11.1 `plan-samsung-debloat.md`: в форме конфигурации (раздел «Приложения и файлы») появилась
кнопка **«Де-блоат Samsung»** → диалог `SamsungDebloatDialog` с группами «Тир 1» (отмечен по
умолчанию) и «Тир 2» (по выбору, есть «Отметить всю группу»), всего **63** пакета в
`samsungBloatwarePreset.ts`; Тир 3 (Find My Mobile, камера, Game Optimizing Service, галерея и
контакты) намеренно не входит. Пакеты, которых нет в каталоге, панель создаёт как системные
(`systemApp: true`, без файла APK) и добавляет в конфигурацию с `hidden: true`; **новых маршрутов и
миграций нет** — сервер о пресете не знает (`applications` конфигурации и так полная замена).
Проверки локально: `typecheck:all` — 0, `lint` — 0, `npm run build` — `✓ built in 42.24s`, чанк
`ConfigurationForm-BJ6wDLKY.js` (md5 `67019dbec5d4eed14d7ea3a8dfb98305`).
**Выкатка:** VPN поднят → `scp` трёх файлов + `deploy_preset.sh` → сборка образа `qmdm-frontend` на
сервере (бэкап `preset_backup_20261219-223040`, safety-тег `pre_preset_20261219-223040`,
`up -d --no-deps frontend`). Пост-проверки: прод-чанк `ConfigurationForm-BJ6wDLKY.js`, **md5
`67019dbec5d4eed14d7ea3a8dfb98305` = локальной сборке** (сборки идентичны), `chunks_with_preset=1`,
панель `200`, `/api/devices` `401`, `backend_health=healthy` (внутренние `curl` на сервере дали `000`
— hairpin/DNS, не дефект).
**Прогон на `RF8N90KMN9J`** (воспроизведено **то же** состояние, что создаёт панель: 3 системных
приложения без APK в каталоге + привязка `hidden=true` к конфигурации `test_geozone` устройства
`test3`): клиент →
`Application hidden: com.google.android.youtube|com.samsung.android.game.gamehome|com.samsung.android.themestore`;
объективно — `dumpsys package … User 0: installed=true hidden=true` и `shared_prefs/mdm_app_hide.xml`.
Откат (снятие привязок + записей каталога) → `Application unhidden: …` ×3, prefs пусты,
`hidden=false`, прод-данные возвращены (каталог 12, конфигурация — 4 привязки, как было).
**UI проверен в браузере (Chrome 159 + CDP, read-only, 2026-12-19).** Сессия владельца подхвачена из
**копии профиля** (токены панели лежат в `localStorage` — cookie-авторизации у панели нет); копия
удалена сразу после прогона, значения токенов нигде не печатались. Итог: **21/21 PASS** и **ни одной
записи в `/api/configurations`** (страница делала только GET). Пройдено: вкладка «Приложения и файлы» →
кнопка «Де-блоат Samsung» (с `title`) → диалог с заголовком «Де-блоат Samsung (One UI)» и **9 группами**;
Тир 1 отмечен **10/10** с пометкой «проверено на живом устройстве», Тир 2 — **0/6** («проверяйте One UI
после сохранения»); счётчик «Выбрано: 10 из 63. В каталоге будет создано: 9» (YouTube уже есть в
каталоге — дубль не создаётся); снятие одного пакета даёт **`indeterminate`** у чекбокса группы и
счётчик 9 из 63, возврат — снова 10 из 63; «Отметить всю группу» отмечает всю группу (16 из 63);
**Esc закрывает** диалог (подтверждено в headless-Chrome с контрольным диалогом «Добавить из каталога»),
**клик по фону не закрывает**; «Отмена» закрывает диалог, форма осталась прежней (те же 4 приложения),
уведомления о сохранении нет. Скриншот — `temp/restrictfix/preset_dialog.png`, протоколы —
`temp/restrictfix/cdp_results.txt` и `cdp_esc_results.txt`, скрипты — `cdp_verify.mjs`, `cdp_esc.mjs`,
`cdp_probe.mjs`.

**Ограничения экрана блокировки (бэклог §11.3) реализованы, выкачены и проверены (2026-12-20).**
Спецификация — `memory-bank/plan-keyguard-features.md`.

| Шаг | Факт |
|---|---|
| БД | **V60 `keyguard_disabled_features VARCHAR(512)`** (nullable, `NULL` = «не вмешиваться»); Flyway `v60` ✓, `Started QmdmApplication` ⇒ validate прошёл (имя/длина/тип совпали) |
| Backend | новый каталог `service/security/KeyguardFeatureCatalog` (10 записей: маски `1/2/4/8/16/32/128/256/416/512`, уровни `17…34` — из `javap -constants` и `api-versions.xml`; исключены deprecated `REMOTE_INPUT`, вайлдкард `FEATURES_ALL` и `FEATURES_NONE`), поле в JPA/DTO/hmdm/`ServerConfigMapper`/`ConfigurationService` (канонизация, неизвестные имена отбрасываются) + **опасное** поле в реестре профилей; тесты **810/810** |
| Панель | `KeyguardFeatureSelector.tsx` (чекбоксы с уровнями «Android N+», предупреждение о One UI) в карточке «Режим киоска»; `typecheck:all`/`lint`/`build` — 0; чанк `ConfigurationForm-DgEZvfcy.js` md5 `c94fc7de4b0d7ccb16a6e9ac63ee43b3` = локальной сборке |
| Клиент | `util/KeyguardFeaturePolicy` (чистая, 7 JVM-тестов: пусто ⇒ 0, фильтр по API, `biometrics` = `fingerprint|face|iris`), применение в `SecurityPolicyManager.applyAndReport` — идемпотентно + чтение `getKeyguardDisabledFeatures` → `WARN`; тесты **342/342**, lint 0, R8 |
| Выкатка | бэкап `keyguard_backup_20261220-025446`, теги `pre_keyguard_20261220-025446`; поле и каталог в jar, `V60` в jar; backend `healthy`, панель `200`, `/api/**` `401` |
| **Дефект №1 (найден прогоном)** | В `device_admin.xml` **не было** `<disable-keyguard-features />` ⇒ платформа отказывала: «Admin … did not specify uses-policy for: disable-keyguard-features» (синхронизация шла, политика не менялась). **Исправлено**; правило: новая DO-политика ⇒ новый `uses-policy` в админ-XML |
| **Дефект №2 (найден прогоном)** | Список `uses-policy` **кэшируется в записи активного админа**: после APK с новой политикой платформа продолжает отказывать. Публичного API обновления **нет** (`setActiveAdmin` в SDK отсутствует и требует `MANAGE_DEVICE_ADMINS` — проверено по AOSP API 31 и рефлексией: падает). **Решение — одна перезагрузка** устройства: после неё политика применилась ✓ (`disabledKeyguardFeatures=6`, лог `Keyguard disabled features applied: secure_camera,secure_notifications`, 0 WARN) |
| Обратимость | очистка набора ⇒ `disabledKeyguardFeatures=0` + `Keyguard disabled features applied: none` ✓ |
| **Честная оговорка** | Поведенческая проверка (иконка камеры на локскрине) **не выполнена**: на стенде **нет экранного замка** (keyguard = swipe/none) — на таком локскрине этих элементов не существует. Нужен аппарат с PIN/графическим ключом либо проверка владельцем; подтверждено только «политика сохранена платформой» (маска 6 → 0) |
| Стенд возвращён | `keyguard_disabled_features = NULL`, `suspend_hidden_apps = NULL`, конфигурация содержит исходные 4 приложения, Device Owner сохранён (`DeviceOwner,Affiliated`) |

**Флаг «отключить, а не только скрыть» реализован, выкачен и проверен на устройстве (2026-12-20).**
Бэклог §11.2 `plan-samsung-debloat.md`; спецификация — `memory-bank/plan-suspend-hidden-apps.md`.

| Шаг | Факт |
|---|---|
| БД | **V59 `suspend_hidden_apps BOOLEAN`** (nullable, `NULL`/`false` = «только скрывать»); Flyway `Successfully applied 1 migration … v59` ✓, `Started QmdmApplication` ⇒ `ddl-auto: validate` прошёл (имя и тип колонки совпали) |
| Backend | поле во всех слоях (JPA `@Column(name="suspend_hidden_apps")`, `ConfigurationRequest/Response`, hmdm `ServerConfig`, `ServerConfigMapper.boolOrFalse`, `ConfigurationService`, `ProfileFieldRegistry` — флаг не опасный, доступен профилям) + страж-тест `ConfigurationSuspendHiddenAppsSchemaTest` (2); **тесты 801/801**, 0 падений |
| Панель | `types/index.ts` + `ConfigurationForm.tsx` (состояние, загрузка, `Toggle` «Отключать скрытые приложения» в разделе «Приложения и файлы» с пояснением и оговоркой о версии клиента); `typecheck:all`/`lint`/`build` — 0 ошибок |
| Клиент | `util/AppSuspendPolicy` (8 JVM-тестов, набор = набор скрытия, критичные пакеты исключены), `helper/AppSuspendManager` (по пакету, чтение-проверка `isPackageSuspended`, учёт в `mdm_app_suspend`), `ConfigUpdater.applyAppSuspendPolicy()`; **тесты 335/335**, lint 0, R8-релиз |
| Выкатка | бэкап `suspend_backup_20261220-021202`, теги `pre_suspend_20261220-021202` (backend+frontend); прод-чанк `ConfigurationForm-BF-62r2D.js` md5 `5f14a4b3614aa9d25d8cfcd3a89e748e` **= локальной сборке**; поле в jar, `V59` в jar; backend `healthy`, панель `200`, `/api/**` `401` |
| Прогон A | флаг `true` + скрытые `com.samsung.android.app.spage`, `com.samsung.android.app.settings.bixby` (+контроль `com.android.chrome` без отметки): `hidden=true suspended=true` ×2, `Application suspended` ×2, сводка `suspended=2, released=0`, **0** `WARN Package suspend not applied`; критичные (`launcher`, `systemui`, `gsf`, `shumomer`, `unicom`) — `suspended=false` |
| Прогон B | флаг снят (`NULL`) при сохранённых отметках: `Application unsuspended` ×2, `suspended=false`, `hidden=true` (скрытие сохранено), сводка `suspended=0, released=2`; система независимо подтвердила `onPackagesUnsuspended` |
| Прогон C | полный откат (строки конфигурации удалены): `hidden=false suspended=false`, учёт `mdm_app_suspend` пуст, каталог и конфигурация возвращены в исходное состояние |

**НОВЫЙ ДЕФЕКТ (найден на устройстве, исправлен там же).** Первая сборка проверяла «пакет установлен»
через `getPackageInfo` — но приложение, **скрытое на этом же проходе** (`setApplicationHidden`, V57),
в этом API уже не видно, и проверка дала ложное `App suspend skipped (not installed)` для установленных
пакетов (`hidden=true`, `suspended=false`). Проверка убрана: истину дают ответ платформы (исключение при
отсутствии пакета) и чтение `dpm.isPackageSuspended(...)`. Подтверждено исходником AOSP API 31: DPMS
вызывает PackageManager от **системного** UID (`binderClearCallingIdentity`), поэтому скрытый пакет
приостанавливается; сам вызов возвращает список **неприостановленных** пакетов (платформа умеет
исключать «policy-exempt» приложения) — расхождение мы видим через `WARN`. Тот же случай —
`memory-bank/plan-suspend-hidden-apps.md` §7 п.6, `.clinerules/01-android-client.md` §2.35.

**Де-блоат Samsung: эффект «скрыть + приостановить» измерен на стенде (2026-12-20).**
Владелец спросил, что реально даёт пресет (меньше логов / батареи / «быстрее ли телефон») и работает
ли это без root. Ответ получен **замером продуктовым путём**: в конфигурацию стенда (`test3` =
`RF8N90KMN9J`) применён ровно панельный набор — 63 привязки `hidden=true` (Тир 1 + Тир 2; 47 пакетов
достроены в каталоге как системные, как это делает панель) + `suspend_hidden_apps=true`; синхронизация —
`adb install -r`; перед изменением созданы backup-таблицы в БД, после замера — откат из них.

| Метрика | До | Скрыть + приостановить | После отката |
|---|---|---|---|
| Лог клиента | — | `suspended=63, released=0`, **0 WARN** | `suspended=0, released=63` |
| Процессы из пресета | 10–12 | **0** | 10–12 |
| Их суммарный RSS | 938 476–1 282 392 КБ | **0** | как до |
| `cpuinfo` пакеты / CPU % | 4 / 1.7 % | **0 / 0 %** | 4 / 1.7 % |
| `Used RAM` | 2 419 719 КБ | **−131 242 КБ (−128 МБ)** | 2 309 238 КБ |
| `ZRAM` физически | 227 436 КБ | **−19 692 КБ** | 241 648 КБ |
| Упоминания в `dumpsys alarm` | 31 | **4** | — |

Критичные пакеты (`systemui`, `gsf`, HOME One UI, клавиатура, Chrome, наш лаунчер, `Шумомер`) —
`hidden=false suspended=false`; crash-буфер пуст; Device Owner сохранён; стенд возвращён к baseline
(проверено по БД: `links=4, hidden=0, catalog=28` и по устройству: `hidden=false suspended=false`).

**Ответы, которые важны при продаже/объяснении администратору:** (1) root не нужен — это Device Owner
API; (2) галочка «Скрыть» **не останавливает** приложение сама по себе — нужен флаг «Отключать скрытые
приложения»; (3) **логи панели не уменьшатся** (журнал контура — только свои сообщения клиента, чужие
логи не собираются; уменьшается лишь logcat на устройстве); (4) по батарее измерен **механизм**
(нет резидентных процессов, их job-ы не запускаются, меньше алармов), мощность внешним прибором не
мерялась; наблюдаемый выигрыш — память/давление на неё. Оговорки (RSS ≠ освобождённая память,
переходный всплеск `pswpout` сразу после отката, Тир 2 не проверен по функциям) — `plan-samsung-debloat.md`
§12.

**Тир 3 добавлен в пресет панели, выкачен и проверен на стенде (2026-12-20).**
Решение владельца («Тир 3»); §7 плана — источник состава. Тот же продуктовый путь, что в §12:
25 пакетов (11 сервисов + 8 пользовательских приложений + 6 телеметрии), `suspend_hidden_apps=true`.

| Что | Факт |
|---|---|
| Панель | `samsungBloatwarePreset.ts`: `tier: 1 \| 2 \| 3`, новые группы `telemetry`, `tier3-services`, `tier3-apps`; `visionintelligence` перенесён из «Bixby / AI» в Тир 3; по умолчанию отмечен **только Тир 1** (не менялось); 87 пакетов без дублей (проверено скриптом). `SamsungDebloatDialog.tsx`: `TIER_HINT` (текстовый признак риска), риск-группа выделена рамкой и текстом, оговорки пакетов привязаны `aria-describedby` (гайды `forms`/`accessibility`), старое утверждение «Тир 3 в пресет не входит» заменено |
| Проверки | `typecheck:all` / `lint` / `build` — **0 ошибок**; чанк `ConfigurationForm-HX45kwqC.js` (140.52 kB) |
| Выкатка | бэкап `tier3_backup_20261220-123104`, тег образа `pre_tier3_20261220-123104`; прод-чанк md5 **`6aa643f6bcd954098cfe735d2b3d6eae` = локальной сборке**; панель `200` снаружи, `/api/**` `401`, backend `healthy` |
| Прогон | `App suspend policy: suspended=25, released=0`, **0 WARN / 0 ERROR**; `hidden=true suspended=true` (выборка `game.gos`, камера, `faceservice`, `fmm`, `accessibility`); остановлены 4 из 6 работавших процессов набора (561 → 151 МБ): `faceservice` 192 МБ, `game.gos` 84 МБ, `privacydashboard` 77 МБ, `smartsuggestions` 70 МБ; наш a11y-сервис `isDefault=true, capabilities=161` **до и после** (снимки/жесты целы); HOME One UI и `honeyboard` на месте; crash **0**; DO сохранён; откат → `released=25`, БД `links=4 hidden=0 catalog=28`, `temp_tables=0` |
| **Новая находка** | `com.sec.android.sdhms` и `com.sec.android.diagmonagent` приостановка **не убивает**: их процессы жили с момента загрузки (`ps -o ETIME` 09:16 при замере 12:40) — «пакет приостановлен» ≠ «процесса нет». Кандидат в бэклог: проверить, поднимутся ли они после ребута при активной политике |
| **Поправка к §12** | Агрегаты `Used/Free RAM` на стенде **шумят ±100 МБ** (ядерный кэш 1,36 → 1,24 ГБ между снимками): в этом прогоне `Used RAM` даже вырос при сокращении RSS на 400 МБ. Доказательство эффекта — **процессы и их RSS**, агрегаты — только ориентир (цифру «−128 МБ» из §12 нельзя приводить как гарантию) |

**Подсказки у пунктов пресета + шапка таблицы (2026-12-20, вторая задача того же дня).**
Владелец: «всплывающие подсказки для каждого пункта (функции, для чего нужен)» и «в таблице
конфигурации не вместилась надпись „Порядок“ — сделать перенос».

| Что | Факт |
|---|---|
| Данные | `SamsungPresetApp.purpose` — **обязательное** поле; описания добавлены всем **87** пакетам («для чего нужен»). TS-компилятор доказывает полноту: забытый пункт не соберётся |
| UI | Кнопка «i» рядом с галочкой → нативный `popover="hint"` (toggletip, гайд `tooltip`): `popoverTarget`/`popoverTargetAction="show"`, `role="tooltip"`, `aria-label="Что это: <название>"`, `interestfor` как прогрессивное улучшение, `aria-expanded` синхронизируется слушателем `toggle` в фазе перехвата; оформление — `.hint-popover` в `index.css` (top-layer + якорное позиционирование, деградация — штатное центрирование) |
| Таблица | `break-words` на всех 13 заголовках + перераспределение ширин (`Порядок`/`Код кнопки` 6 → 8 %, чекбоксные 5 → 4 %, `Иконка` 6 → 5 %); у «Порядок» появился `title` |
| Проверки | `typecheck:all` — **0 ошибок** (найдено и исправлено: типы React требуют camelCase `popoverTarget`, а не `popovertarget`), `lint` — **0**, `build` — успешно (`ConfigurationForm-CkbQ7kbb.js`, md5 `cad46a37f9e4371fe0833111698b5919`; в чанке — `hint-popover`, `popovertarget`, описания пакетов; в CSS — `.hint-popover`, `overflow-wrap`) |
| **Выкатка** | ✅ **Выполнена 2026-12-20, 17:11** (после восстановления сети; первая попытка сорвалась из-за недоступности контура): бэкап `ui_tips_backup_20261220-171139`, тег образа `pre_uitips_20261220-171139`; прод-чанк `ConfigurationForm-CkbQ7kbb.js` md5 `cad46a37f9e4371fe0833111698b5919` **= локальной сборке**, `index-CC8_RlVn.js` ссылается на него; панель `200`, `/api/**` `401`, backend `healthy`; маркеры на проде: 87 описаний, `hint-popover` в JS и CSS, `break-words` в шапке |
| Проверка механики | Локальный Chrome 159: `popover="hint"` открывается, текст назначения на месте, `aria-expanded` → `true`, **Esc закрывает**, `position-area` поддержан (сработал `flip-block`), однословный заголовок переносится, `overflowX = 0` (`temp/debloat/verify_micro.mjs`) |
| **Визуальная проверка на проде** | ⚠️ Не завершена: CDP-профиль сессии отдал «Загрузка…», повторный прогон — истёкшая сессия. Скрипт готов (`temp/debloat/verify_ui.mjs`) — запускается при живой сессии владельца |
| Урок | Попытка «войти» сохранёнными JWT-файлами дала **3 события `AUTH_TOKEN_REUSE`** в аудите (штатная реакция защиты, `§4.1` контрактов). Массового отзыва не было (за 90 мин — только 2 штатные ротации при `AUTH_REFRESH`, активных refresh-токенов 18), но: сохранённые токены **разовые** — для UI-проверки нужна живая сессия; скриптам проверки обязательно **дожидаться готовности страницы** (паузы 6 с недостаточно) |
| Документация | Спецификация решения — `plan-samsung-debloat.md` §14 (14.1 подсказки, 14.2 шапка таблицы, 14.3 выкатка и проверка) |
| Разбор `leave_all_system_apps_enable:false` (вопрос владельца 2026-12-20) | **Установлено по коду AOSP и по факту с устройства:** флаг `qmdm.hmdm.provisioning.leave-all-system-apps-enabled` (QR: `PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED`) при `false` **не отключает, а удаляет** предустановленные приложения **с иконкой лаунчера**, которых нет в вендорских `required`-списках; действует только на этапе развёртывания (обратимо лишь заводским сбросом). Списки сняты с SM-A315F (21 + 20 пакетов), из пресета выживают **10** позиций, а `com.android.vending` (Play Store), `com.sec.android.app.launcher` (One UI Home), камера, телефон, сообщения, файлы — остаются. Телеметрия без иконки (`sdhms`, `diagmonagent`, `rubin.app`, …) остаётся → **наш приостанов (V59) этим не заменяется**. Рекомендация: держать `true`, чистить нашими средствами (обратимо и управляемо). Разбор — `plan-samsung-debloat.md` §15 |
| Полный прогон пресета де-блоата: все 87 пунктов по отдельности (2026-12-20) | §12/§13 читали состояние **по выборке** (батчами), по каждому пункту проверки не было. Прогнаны **все 87** (путь продуктовый: бэкап → `apply full` (87 привязок `hidden=true` + флаг приостановки) → `adb install -r` → замер → `revert` → контрольный замер; конфигурация стенда — только у `test3`, парк не затронут). Итог: **87/87** применены, `hidden=true suspended=true`; **85/87 без процессов** (2 процесса против 9 в базе; ΣRSS 864.7 → 157.7 МБ); не остановились ровно `com.sec.android.sdhms` (90 МБ) и `com.sec.android.diagmonagent` (67 МБ) — живут с загрузки (`ETIME 17:28:34`), лимит §13 подтверждён на полном наборе. **Впервые проверено, что приостанов реально блокирует запуск:** `resolve-activity` → `No activity found`, `monkey -c LAUNCHER` → «No activities found to run», контрольные Settings/Chrome резолвятся штатно. `enabled`-состояния пакетов **не меняются** (одинаковы во всех четырёх замерах). Найден **побочный эффект отката:** процессов сразу после возврата больше базового (22; через 2,5 мин 20), т.к. приложения просыпаются (`app.spage` 156 МБ, `rubin.app` 137 МБ, `samsungapps` 123 МБ) — практический вывод: де-блоат «включил и оставил». Артефакты: `temp/debloat/verify_items.ps1`, `matrix_{before,after,revert,settle}.txt`; разбор — `plan-samsung-debloat.md` §16 |
| Пилот `agent-device` (Callstack) как CLI-помощника для UI-прогонов (2026-12-20) | **Пилот пройден на `RF8N90KMN9J`, в проект НЕ добавляем** — установлен локально и с фиксированной версией `agent-device@0.22.7` в `temp/agent-device/` (в `.gitignore`), без CI и без зависимостей продукта. **Что работает:** accessibility-снимки с ref'ами (JSON: `identifier`/`rect`/флаг `password`), семантика вместо координат, **мульти-тап одной командой** (`press @ref --count 5` — секретный жест на локскрине сработал с первого раза), ввод секрета через `fill --text-stdin` (значение не попадает ни в вывод, ни в записываемый скрипт; поле с `password: true` печатается как `[REDACTED]`), скролл до пунктов ниже экрана, запись прогона в `.ad`-скрипт (селекторы по `resource-id` + fallback-rect), скриншот-доказательство. **Пройденный путь:** LockActivity → 5 тапов по логотипу → диалог админ-пароля → вход → админ-панель → «Двухфакторная защита (TOTP)» → диалог enroll (QR, Base32-секрет, чекбокс SHA-1, кнопки) → «Отмена» (состояние 2FA **не** менялось). **Ограничения/дефекты, найденные пилотом:** (1) `screenshot` один раз упал с «invalid PNG header» — повтор проходит (транзиентно); (2) `close` для нашего приложения-лаунчера **всегда** падает («remained foreground») — claim устройства снимается только остановкой демона; (3) `replay`/`test` требуют отдельного плагина `@agent-device/replay`; (4) снимок содержит только **видимые** узлы (нужен скролл); (5) **секреты TOTP инструмент не редактирует** — Base32 из `id/secretText` приходит открытым текстом, маскирование обязательно на нашей стороне; (6) наши админ-экраны не экспортированы — наверх их поднимает только `su -c am start`. **Вывод:** держать как **необязательный** помощник для интерактивных прогонов (протокол и команды — `temp/agent-device/README.md`), приёмочные критерии остаются нашими (`dumpsys`/`dpm`/`logcat`/API) |





**§11.5 закрыт: DO-allowlist сверена по исходнику AOSP API 31 (2026-12-20).** Источник —
`DevicePolicyManagerService.java`, тег `android-12.0.0_r1` (та же ветка API, что у `RF8N90KMN9J`);
проверки `setGlobalSetting` (L12049–12071), `setSystemSetting` (L12083), `setSecureSetting`
(L12251). Подтверждение на устройстве — read-only: в `services/classes.dex` (снят
`adb pull /system/framework/services.jar`) есть все имена полей и строки `Settings.*`.

| Множество | Значения |
|---|---|
| `GLOBAL_SETTINGS_ALLOWLIST` (DO и профиль-владелец — **одно** множество) | `adb_enabled`, `adb_wifi_enabled`, `auto_time`, `auto_time_zone`, `data_roaming`, `usb_mass_storage_enabled`, `wifi_sleep_policy`, `stay_on_while_plugged_in`, `wifi_device_owner_configs_lockdown`, `private_dns_mode`, `private_dns_specifier` |
| `SYSTEM_SETTINGS_ALLOWLIST` (`setSystemSetting`, доступен DO **и** профиль-владельцу — множество одно) | `screen_brightness`, `screen_brightness_float`, `screen_brightness_mode`, `screen_off_timeout` |
| `SECURE_SETTINGS_DEVICEOWNER_ALLOWLIST` | `default_input_method`, `skip_first_use_hints`, `install_non_market_apps`, `location_mode` (последние два — deprecated, бросают `UnsupportedOperationException`) |
| `GLOBAL_SETTINGS_DEPRECATED` | `bluetooth_on`, `wifi_on`, `mode_ringer`, `network_preference`, `development_settings_enabled` — **тихий `return`**, не ошибка |

**Три уточнения против прежних записей §9:** (1) `GLOBAL_SETTINGS_DEVICEOWNER_ALLOWLIST`
**не существует** — идея «извлечь массивы из `framework.jar` через `dexdump`» исходила из
несуществующего поля (потому литерала и нет ни в AOSP, ни в dex); (2) «документированный
AOSP-набор Global» был **неполон** — не хватало `adb_enabled`, `adb_wifi_enabled`,
`private_dns_mode`, `private_dns_specifier`; (3) deprecated-ключи не дают ошибки, а молча
игнорируются. **Вывод: все DO-вызовы клиента (`STAY_ON_WHILE_PLUGGED_IN`, `AUTO_TIME_ZONE`,
`SCREEN_BRIGHTNESS(_MODE)`, `SCREEN_OFF_TIMEOUT`) — внутри allowlist; ключи `supl_*` и
`*_accessibility_*` вне него, и их запись через `WRITE_SECURE_SETTINGS` — единственный корректный
путь.** Разбор и ссылки — `memory-bank/plan-samsung-debloat.md` §9/§9.1.

**НОВЫЙ ДЕФЕКТ (найден этой сверкой, 2026-12-20): `kioskScreenOn` может молча не применяться.**
AOSP L12060–12067: если у админа задан `setMaximumTimeToLock(admin, t)`, где `0 < t <
Long.MAX_VALUE`, то `setGlobalSetting(STAY_ON_WHILE_PLUGGED_IN)` **возвращается, не записав
значение** — исключения нет, поэтому прежняя проверка «вызов не бросил исключение» считала
политику применённой. Клиент вызывает `setMaximumTimeToLock` из `Utils.applyExtendedPasswordPolicy`
(поле конфигурации `keyguardTimeoutSecs`), то есть комбинация «Держать экран включённым» +
«Тайм-аут блокировки» = тихий отказ (тот же класс, что «молчаливый игнор» неизвестного
restriction-ключа, §10). Заведено в бэклог **§11.9** плана.

**Каталог ограничений расширен 27 → 49 и выкачен (2026-12-20).** Бэклог §11.4 + §11.7
`plan-samsung-debloat.md`: добавлено **22** ограничения (сеть и связь: `no_change_wifi_state`,
`no_add_wifi_config`, `no_wifi_direct`, `no_wifi_tethering`, `no_bluetooth_sharing`,
`no_outgoing_beam`, `no_config_cell_broadcasts`, `no_cellular_2g`; приложения:
`no_config_default_apps`, `no_autofill`; учётные записи: `no_remove_user`,
`no_remove_managed_profile`, `no_user_switch`; устройство: `no_system_error_dialogs`,
`no_config_date_time`, `no_config_locale`, `no_config_credentials`, `no_set_wallpaper`,
`no_printing`, `no_ambient_display`; приватность: `disallow_microphone_toggle`,
`no_unmute_microphone`). **Значения и уровни сверены с первоисточниками** (`javap -constants`
по `android.jar` + `platforms/android-36/data/api-versions.xml`) — попутно исправлены **13**
неверных `minApi` (все завышены: `no_install_apps` 21→18, `no_config_location` 30→28,
`no_bluetooth` 28→26, `no_config_vpn` 19→21 …): панель показывала администратору неверный
«Android N+». Осознанно **не** добавлены `no_config_brightness` / `no_config_screen_timeout` /
`no_adjust_volume` (управляются отдельными методами клиента — иначе политики конфликтовали бы).
Тесты: `RestrictionCatalogTest` **18/18** (+3 стража: уровни, конфликтные ключи, покрытие групп) —
BUILD SUCCESSFUL (важно: сборка backend требует **JDK 21** (`$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'`);
на JBR/JDK 25 Lombok падает `ExceptionInInitializerError` — см. `techContext.md` §3.2).
Выкатка backend+frontend (бэкап `catalog_backup_20261220-000738`, теги `pre_catalog_20261220-000738`):
backend `healthy` (`Started QmdmApplication`), в jar есть новый ключ и **нет** исключённых,
прод-чанк `ConfigurationForm-FFT2zVOA.js` — **md5 `8574c8090dd81a40379685e3d7862ef9` совпал с локальной
сборкой**; UI-проверка панели в Chrome (CDP, read-only, копия профиля удалена) — **12/12 PASS**
(49 чекбоксов в 5 группах, уровни в UI: дата/время 28+, Wi-Fi Direct 33+, установка приложений 18+,
микрофон 31+; скриншот `temp/restrictfix/restrictions_section_full.png`). Прогон на `RF8N90KMN9J`:
конфигурация с новыми ключами → все три в `dumpsys user`, **0 предупреждений** «User restrictions not
applied» (значит строки точные — сработал самоконтроль §11.8); откат в `NULL` → ключи снялись,
`applied_restrictions` пуст.

**§11.9 «kioskScreenOn молча не работал при заданном keyguardTimeoutSecs» — в клиенте ИСПРАВЛЕНО И ПРОВЕРЕНО (2026-12-20).**
Клиентское усиление (файлов 3, сервер/панель/миграции **не** затрагивались): чистая `util/ScreenOnPolicy`
дополнена `enum ApplyOutcome {EFFECTIVE, SKIPPED_BY_LOCK_TIMEOUT, MISMATCH, UNKNOWN}`, `lockTimeoutBlocksStayOn(Long)`
и `evaluate(enabled, actualValue, lockTimeoutActive)`; `Utils.setStayOnWhilePluggedIn` после записи читает
`Settings.Global.STAY_ON_WHILE_PLUGGED_IN` и `DevicePolicyManager.getMaximumTimeToLock(admin)`
(`getMaximumTimeToLock(ComponentName)` — API 1, guard по SDK_INT не нужен) и при расхождении пишет `WARN`
`kioskScreenOn not applied: …` (для тайм-аута — с прямой причиной). **«Прочитать не удалось» = `UNKNOWN` → `DEBUG`
(не отказ)**, уже достигнутое желаемое состояние `WARN` не даёт.
**Причина дефекта (подтверждено по исходнику AOSP `android-12.0.0_r1`):** в `DevicePolicyManagerService`
ветка `setGlobalSetting` для `STAY_ON_WHILE_PLUGGED_IN` **возвращается без записи**, пока
`0 < setMaximumTimeToLock < Long.MAX_VALUE` (L12060–12067), а при **задании** тайм-аута платформа сама зануляет
ключ (L5220–5232: «KEEP_SCREEN_ON … bypassing of the maximum time to lock»); `setMaximumTimeToLock(admin, 0)`
сводится к `Long.MAX_VALUE` (`getMaximumTimeToLockPolicyFromAdmins` игнорирует `0`) ⇒ снятие тайм-аута записи не мешает.
Тесты `ScreenOnPolicyTest` **11** (+8), клиент **350/350**, lint 0, R8-релиз APK 3.0 MB (v2+v3) — установлен на
`RF8N90KMN9J`, Device Owner сохранён.
**Прогон A/B/откат:** A `kioskScreenOn=true`, тайм-аут снят → `stay_on_while_plugged_in=7`, WARN **0**;
B тот же флаг + `keyguardTimeoutSecs=60` → `stay_on=0` + `W kioskScreenOn not applied: maximum time to lock is set (keyguardTimeoutSecs)`;
откат → устойчивое состояние `lockMs=0`, WARN **0** (ложных нет), конфигурация и системная настройка возвращены
к baseline (`false|NULL`, `stay_on=0`).
**Инженерный урок прогона (экономит время в следующий раз):** `am force-stop` для нашего лаунчера **игнорируется** —
`ActivityManager: Ignoring request to force stop protected package kz.qurity.mdm.launcher` (пакет HOME/protected),
поэтому синхронизацию конфигурации нельзя вызвать force-stop'ом. Надёжный триггер в этом стенде — **`adb install -r`**:
система посылает `MY_PACKAGE_REPLACED` → `UserUnlockedReceiver` → `ServiceHelper.startServices` → `ConfigUpdater.forceConfigUpdate`.
Остаточный WARN сразу после отката — от **кэша** (процесс перезапустился и применил прежний конфиг с тайм-аутом до загрузки
нового), а не ложное срабатывание: в устойчивом состоянии (повторная синхронизация) WARN ровно **0**.
**Бэклог §11 `plan-samsung-debloat.md` закрыт полностью (9/9).**
