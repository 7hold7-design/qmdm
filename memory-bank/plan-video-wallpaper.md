# Спецификация: видео-обои (live-wallpaper) с авто-активацией — Qurity MDM

**Версия:** 1.0 (2026-12-28) · **Тип:** внутренний Tech Spec (режим В скилла `tech-spec-writer`)
**Статус:** 📋 спецификация готова; реализация отложена владельцем («займёмся позже»).
**Источник задачи:** запрос владельца «заменить видео-обои One UI на свой»; разбор вариантов и выбор — `memory-bank/adr-034-video-wallpaper.md`.
**Стенд:** `RF8N90KMN9J` (Samsung SM-A315F, Android 12/API 31, Device Owner). Парка нет (`techContext.md` §3.0).

---

## 1. Задача и требования

**Проблема.** Владелец хочет, чтобы на устройстве крутилось видео (MP4), управляемое из панели Qurity MDM, вместо «родных» видео-обоев One UI. Текущее решение умеет только статические обои: `MainActivity.applyWallpapers()` → `WallpaperManager.setBitmap(FLAG_SYSTEM|FLAG_LOCK)`, поля конфигурации `backgroundImageUrl`, `lockScreenImageUrl`, `wallpaperChangeMode` (`NONE/HOME/LOCK/BOTH`).

**Ограничение платформы.** Android не позволяет программно выбрать `WallpaperService` — только системный экран предпросмотра (`WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER`) и нажатие «Установить». Device Owner-API для этого нет.

**Решение (A-exec).** Свой `WallpaperService` (live-wallpaper, рендер видео на `Surface`) + авто-нажатие «Установить» нашим уже работающим `AccessibilityService`; фолбэк — ручное подтверждение.

**Требования (проверяемые):**

| # | Требование | Критерий проверки |
|---|---|---|
| R1 | Функция по умолчанию **выключена**; старые APK и существующие конфигурации не меняют поведения | Новый флаг дефолт `NONE`; клиент без поля ничего не делает |
| R2 | При включённом режиме на устройстве устанавливаются **системные** видео-обои | `dumpsys wallpaper` / `getWallpaperInfo().getComponent()` == наш компонент; визуально видео на рабочем столе |
| R3 | Активация **автоматическая** (без ручного шага), если accessibility-сервис включён | preview открывается и «Установить» нажато; в логе `Video wallpaper: activated` |
| R4 | Если авто-активация не удалась — **фолбэк без падения**: preview остаётся, `WARN` в логе | в логе `Video wallpaper: auto-activate failed`; приложение живо; ручное подтверждение возможно |
| R5 | Идемпотентность: повторная синхронизация/ребут не «переустанавливают» обои | при активном нашем компоненте нового preview нет |
| R6 | Видео играет **из локального кэша** (офлайн-старт), без `READ_MEDIA_VIDEO` | после ребута без сети обои играют |
| R7 | Политика **обратима**: выключение режима снимает наш live-wallpaper | после выключения `getWallpaperInfo()` не наш компонент (или системные обои) |
| R8 | Нет новых секретов; содержимое UI чужого диалога не логируется; в лог — факт (`activated`/`failed`) | в логе нет текста окон/полей; манифест не добавляет секретов |
| R9 | Панель: поле видимо и объяснено; предупреждение о размере/батарее и о возможном ручном подтверждении | UI-проверка: поле + пояснения |
| R10 | R8-минификация не ломает новый компонент | компонент присутствует в `mapping.txt` под своим именем (§1.4.2) |
## 2. Границы (что сознательно НЕ делаем)

1. **Не** вводим ExoPlayer/Media3 на этом этапе — хватает `MediaPlayer` + `Surface`.
2. **Не** используем `setWallpaperComponent`/скрытые API/privileged (запрещено `04 §3`).
3. **Не** добавляем `READ_MEDIA_VIDEO` (играем из кэша приложения).
4. **Не** меняем контракт `/rest/**` ломающе — только новые опциональные поля `ServerConfig`.
5. **Не** реализуем слой C (киоск-фон) в первой поставке — отдельным этапом.
6. **Не** логируем содержимое чужих окон (селекторы, тексты) — только факт результата.
7. **Не** активируем обои без разблокировки/foreground возможности — при недоступности деградируем.

## 3. Варианты и решение (кратко)

Полный разбор — `adr-034-video-wallpaper.md`. Итог: **A-exec** (live-wallpaper + авто-активация). Слой C и B — возможные расширения.

## 4. Контракт (БД / DTO / типы / API)

### 4.1. Миграция **V65** (аддитивная)
Файл: `backend/src/main/resources/db/migration/V65__configuration_video_wallpaper.sql`

| Колонка `configurations` | Тип | Дефолт | Смысл |
|---|---|---|---|
| `wallpaper_video_url` | `VARCHAR(1024)` | `NULL` | URL видеофайла (MP4) |
| `wallpaper_video_mute` | `BOOLEAN` | `TRUE` | Без звука |
| `wallpaper_video_scale` | `VARCHAR(8)` | `'ZOOM'` | `ZOOM` / `FIT` |
| `wallpaper_video_apply` | `VARCHAR(8)` | `'NONE'` | `NONE` / `SYSTEM` — авто-активация системных обоев |
| `background_video_url` (резерв, слой B/C) | `VARCHAR(1024)` | `NULL` | Фон лаунчера/локскрина |

> Точные имена/типы сверить с `Configuration.java` при реализации; каждое поле — **явный `@Column(name=…)`** (§6a.2.8). Тест-страж: `ConfigurationVideoWallpaperSchemaTest`.

### 4.2. Синхронизация типов

| DDL | JPA | `ConfigurationRequest/Response` | `dto/hmdm/ServerConfig` | TS (`types/index.ts`) | Android (`launcher/json/ServerConfig.java`) |
|---|---|---|---|---|---|
| `wallpaper_video_url` | `String wallpaperVideoUrl` | `String` | `String` | `wallpaperVideoUrl?: string` | `getWallpaperVideoUrl()` |
| `wallpaper_video_mute` | `Boolean` | `Boolean` | `Boolean` | `wallpaperVideoMute?: boolean` | `getWallpaperVideoMute()` |
| `wallpaper_video_scale` | `String` | `String` | `String` | `'ZOOM' \| 'FIT'` | `getWallpaperVideoScale()` |
| `wallpaper_video_apply` | `String` | `String` | `String` | `'NONE' \| 'SYSTEM'` | `getWallpaperVideoApply()` |

### 4.3. API
Новых маршрутов **нет** — поля уходят в существующих `C1–C6` (`/api/configurations`) и в `ServerConfigResponse` (R1/R2). **`api-surface.txt` — без диффа** (правка полей DTO). Загрузка видео — существующий `POST /api/files/upload` (проверить/увеличить лимит мультипарта для видео).

## 5. План работ по слоям

### Backend
- **B1.** Миграция V65 (см. §4.1).
- **B2.** `Configuration` (entity, явные `@Column`), `ConfigurationRequest`/`Response`, `dto/hmdm/ServerConfig`, `ServerConfigMapper`. Точки копирования: `ConfigurationService` (duplicate ~стр.241–244; save ~стр.536–539).
- **B3.** Тест-страж схемы + тесты маппинга. `./gradlew.bat test`.
- **B4.** `03-api-contracts.md`: пометить новые поля `ServerConfig`/конфигурации.

### Android (ядро)
- **A1.** `service/QmdmVideoWallpaperService extends WallpaperService`: `Engine` → `MediaPlayer` на `holder.getSurface()`, loop, mute, scale; pause/release в `onVisibilityChanged`/`onDestroy`; источник — кэш-файл; при отсутствии файла — тёмный фон (без падения). **§1.1.2**: это долгоживущий системный компонент, а не фон-работа (строка в таблице исключений).
- **A2.** `res/xml/video_wallpaper.xml` (`thumbnail`, `description`) + манифест: `<service android:name=".service.QmdmVideoWallpaperService" android:permission="android.permission.BIND_WALLPAPER" android:exported="true" android:label="@string/app_name">` + `<intent-filter><action android:name="android.service.wallpaper.WallpaperService"/></intent-filter>` + `<meta-data android:name="android.service.wallpaper" android:resource="@xml/video_wallpaper"/>`.
- **A3.** `util/WallpaperActivationPolicy` (чистая логика, JVM-тесты, паттерн `FileAccessPolicy`): `shouldActivate(url, currentComponent, lastHash)`, `isInstallButton(text, desc, viewId)`, `describeForLog(...)`.
- **A4.** `helper/VideoWallpaperActivator`: `startPreview()` (`ACTION_CHANGE_LIVE_WALLPAPER` + `EXTRA_LIVE_WALLPAPER_COMPONENT`); `tryPressInstall()` через `CheckForegroundAppAccessibilityService.getInstance()`: обход `getRootInActiveWindow()`, поиск кнопки, `performAction(ACTION_CLICK)`; fallback `dispatchGesture` по центру bounds с проверкой `GestureResultCallback` (таймаут 3 с, как в `AccessibilityInputSink`); 1–2 ретрая; `RemoteLogger` только факт.
- **A5.** Скачивание видео: `worker/VideoWallpaperDownloadWorker` (WorkManager, unique + `WORK_TAG_COMMON`, **без `NetworkType.CONNECTED`** — §1.1.1!) или `BackgroundRunner` + `ServerService` (primary→secondary §2.11); кэш в `filesDir/wallpaper_cache`; SHA-256; лимит размера.
- **A6.** Точка применения: `ConfigUpdater.updatePolicies()` → `applyVideoWallpaper()` (§38); проверка `getWallpaperInfo()` при старте (`MainActivity`) и после ребута (`BootReceiver`).
- **A7.** R8: сверка компонента с `mapping.txt`; прогон `r8-analyzer`.

### Android (слой C, вторым этапом)
- **C1.** `LockActivity`: видео-слой из того же кэша + `setShowWhenLocked(true)` (API 27+) с fallback-флагом; пауза в `onPause`/`ACTION_SCREEN_OFF`. Проверить конфликт с `lockTaskMode="always"`.

### Frontend
- **F1.** `ConfigurationForm.tsx` — секция «Дизайн/Обои»: URL видео (+ загрузка через `POST /api/files/upload`), чекбоксы mute/scale/«применять как системные обои», предупреждения (размер/батарея, возможное ручное подтверждение).
- **F2.** `types/index.ts` — синхронно с Java DTO (§4.2).
- **F3.** `DevicePreviewEmulator.tsx` — превью (по возможности).
## 6. Тесты и валидация

| Слой | Команда/артефакт | Критерий |
|---|---|---|
| Backend | `./gradlew.bat test`; `ConfigurationVideoWallpaperSchemaTest` | зелёные; колонки/типы совпадают |
| Android | `:app:testMasterReleaseUnitTest` (`WallpaperActivationPolicy`); `:app:lintMasterRelease`; `:app:assembleMasterRelease` | зелёные; компонент в `mapping.txt` |
| Frontend | `typecheck:all`, `lint`, `build` | без ошибок |
| **Спайк (сначала)** | на `RF8N90KMN9J`: открыть preview и проверить, **ловится ли кнопка «Установить»** accessibility-сервисом | если нет — фолбэк/уточнение эвристик |
| **Прогон** | на `RF8N90KMN9J`: активация, вид поверх приложений и на локскрине, киоск, ребут, офлайн-старт, батарея | 0 FATAL; R2–R7 выполнены |

## 7. Риски

См. `adr-034` §4. Ключевое: хрупкость авто-нажатия (митигация — селекторы + ретрай + фолбэк), R8 для нового компонента, энергопотребление, возможный конфликт слоя C с lock task.

## 8. План выкатки и откат

Порядок (`.clinerules/workflows/deploy.md`): бэкап исходников + тег образа `pre_video_wallpaper_<ts>` → миграция V65 (аддитивна) → backend `docker compose up -d --build backend` → панель `... frontend` → APK на устройство (`adb install -r`) → пост-проверки (`healthy`, `/api/**`→`401`, панель `200`) → **спайк/прогон на `RF8N90KMN9J`**. Откат: `pre_*` образ + бэкап исходников (миграция откат не требует).

## 9. Матрица трассируемости

| Требование | Реализация | Метод испытаний | Критерий |
|---|---|---|---|
| R1 | дефолт `NONE`, опц. поля | проверка конфигурации/маппера | старый APK не меняет поведение |
| R2 | `QmdmVideoWallpaperService` | спайк/прогон + `dumpsys wallpaper` | компонент наш; видео видно |
| R3 | `VideoWallpaperActivator` + AccessibilityService | прогон, лог | `activated`; без ручного шага |
| R4 | фолбэк + `WARN` | прогон при выключенном accessibility | приложение живо; `WARN` |
| R5 | `WallpaperActivationPolicy.shouldActivate` | повторная синхронизация/ребут | нового preview нет |
| R6 | кэш-файл + `MediaPlayer(file)` | ребут без сети | видео играет |
| R7 | обратимый режим | выключение режима | наш компонент снят |
| R8 | логи только факт | инспекция логов | нет содержимого окон/секретов |
| R9 | панель | UI-проверка | поле + пояснения |
| R10 | R8-keep/сверка | `mapping.txt` | компонент под своим именем |
| R11 | mute/pause/лимит | наблюдение | нет «вечной» активности в фоне |

## 10. Открытые вопросы

1. Точный набор селекторов кнопки «Установить» на One UI/Android 12 — определяется **спайком**.
2. Нужен ли слой C (киоск-фон) в объёме первой поставки — **решить перед реализацией**.
3. Лимит размера видео в `POST /api/files/upload` — проверить и при необходимости поднять.
4. Источник видео: только URL или также загрузка файла из панели (по умолчанию — оба, через существующий upload).


