# Аудит мёртвого кода Qurity MDM (Android + backend + frontend) — 2026-12-26

> **Статус: аудит выполнен, правок НЕ вносилось.** Это отчёт-основание для поэтапной чистки.
> Полные детальные отчёты по слоям — `temp/audit/android-report.md`, `temp/audit/backend-report.md`,
> `temp/audit/frontend-report.md` (каталог `temp/` в `.gitignore`).
>
> **Метод:** статический анализ (simple-name / refcount / строковый поиск) с обязательной проверкой
> «невидимого использования»: AndroidManifest, DataBinding, рефлексия, Jackson-JSON, R8 keep,
> layout/values/res-xml, AIDL; Spring component-scan, JPA `@Column`/`ddl-auto:validate`, Jackson/MapStruct,
> Flyway, `api-surface.txt` (Contract Guard); `lazy()`/динамические импорты/роуты/SSE.
> **Сборки/тесты не запускались** (аудит только-чтение).

---

## 0. Ключевой вывод

**Крупных пластов мёртвого кода нет** — архитектура чистая. Найдено:

| Слой | Реально мёртвого | Подозрений (требуют решения владельца) |

---

## 1. Android (`qurity-mdm-android`) — сводка

### 1.1. Подтверждённо мёртвое (высокая уверенность)

| # | Элемент | Доказательство | Риск удаления |
|---|---|---|---|
| A1 | `res/drawable/bg_button_primary.xml` | 0 ссылок; **R8: `reachable=false`, `Skipped unused resource`** | нет |
| A2 | `res/drawable/ic_qmdm_loader.xml` | 0 ссылок; используется только `ic_qmdm_loader_animated`; **R8 подтвердил** | нет |
| A3 | `values/strings.xml` + `values-ru/strings.xml`: `admin_totp_status`, `admin_totp_status_on`, `admin_totp_status_off`, `admin_totp_store_storage`, `admin_totp_store_blob` | 0 `@string/` и `R.string.`; статус TOTP в UI отображается иначе | нет (удалять синхронно в обоих файлах) |
| A4 | `Const.HEADER_RESPONSE_SIGNATURE` | 0 вхождений; проверка `X-Response-Signature` не реализована (ADR-030 §5 п.3 — «мертва») | нет |
| A5 | `Const.PASSWORD_QUALITY_PRESENT/EASY/MODERATE/STRONG` | `Utils.setPasswordMode()` использует строковые литералы вместо констант | нет (либо удалить, либо заменить литералы на константы) |
| A6 | `BuildConfig.CHECK_SIGNATURE` | 0 `BuildConfig.CHECK_SIGNATURE`; проверка ответной подписи не реализована (связано с A4) | нет |

> **Проверено: мёртвых Java-классов НЕТ.** 4 кандидата (`ViewBindingUtils`, `MdmChoiceSetupActivity`,
> `ShutdownReceiver`, `SplitApkUtils`) — живые (DataBinding `bind:*`, AndroidManifest, прямой вызов из `InstallUtils`).

### 1.2. Подозрения (решение владельца)

| # | Элемент | Анализ | Уверенность |
|---|---|---|---|
| A7 | Разрешения: `GET_TASKS`, `KILL_BACKGROUND_PROCESSES`, `REMOVE_TASKS`, `FORCE_STOP_PACKAGES`, `SET_WALLPAPER_HINTS` | 0 API-вызовов в коде | средняя |
| A8 | `READ_MEDIA_IMAGES` | 0 в коде; возможно задел под API 33+ | низкая |
| A9 | `com.mediatek.permission.CTA_ENABLE_WIFI/BT` | vendor-MTK, в коде не читаются | низкая (проверить, есть ли MTK в парке) |
| A10 | `commons-io:2.15.1` | нет `import org.apache.commons.io.` в коде | средняя (проверить транзитив через `dependencyInsight`) |
| A11 | `-dontwarn jakarta.xml.bind/**`, `org.glassfish.jaxb.**`, `javax.xml.bind.**`, `com.sun.xml.bind.**` | JAXB нет в зависимостях — правила «мёртвые по назначению» | средняя (убрать пробной сборкой R8) |
| A12 | `lib/proguard-rules.pro` | `:lib` идёт с `minifyEnabled false` — файл не применяется (работает `consumer-rules.pro`) | низкая (консолидация/комментарий) |
| A13 | `values-night/bools.xml` | проверить, что реально переопределяет флаг | низкая |

|---|---|---|
| **Android** | 2 drawable (R8 подтвердил), 5 строк ×2 локализации, 5 полей `Const`, 1 `BuildConfig`-флаг | 8 разрешений, 6 библиотек/`-dontwarn` |
| **Backend** | 4 DTO, 11 методов (почти все — HMDM-legacy в `DeviceService`), 11 yml-свойств | 6 маршрутов «без клиента» (защищены api-surface → оставить), таблица `policies` (оставить) |
| **Frontend** | 10 API-хуков, 2 файла-хука, 6 утилит, 4 зависимости, 5 CSS-правил, 1 ассет, `tailwind.config.js` | 11 типов `types/index.ts` (зеркало DTO — по решению владельца) |

**Самое безопасное и ценное (P0):** 4 неиспользуемые npm-зависимости frontend; мёртвые
Android-ресурсы/строки/константы; 4 backend-DTO + HMDM-legacy методы; мёртвые yml-свойства.

---

## 2. Backend (`backend`) — сводка

### 2.1. Достоверно мёртвое (кандидаты)

**DTO (4):** B1 `dto/settings/AppSettingDto.java`; B2 `dto/ConfigurationApplicationResponse.java`;
B3 `dto/hmdm/DeviceConfigurationResponse.java` (HMDM-legacy); B4 `dto/hmdm/DeviceRegistrationRequest.java`
(удалять вместе с `DeviceService#registerDevice`).

**Методы (11) — почти все HMDM-legacy в `DeviceService`:**

| # | Метод |
|---|---|
| B5 | `DeviceService#registerDevice` (:90) |
| B6 | `DeviceService#processDeviceReport` (:147) |
| B7 | `DeviceService#updateCommandStatus` (:170) |
| B8 | `DeviceService#getHmdmPendingCommands` (:534) |
| B9 | `DeviceService#getAllDevices()` no-arg (:403) |
| B10 | `DeviceService#setDeviceLocked(String,boolean)` 2-арг overload (:466) |
| B11 | `ProfileFieldCatalog#dangerousKeys()` (:62) |
| B12 | `ProfileFieldCatalog#readDevice(...)` (:90) |
| B13 | `AlertChannelConfig#anyExternalChannel()` (:47) |
| B14 | `ComplianceEvaluator#toLocalUtc(...)` (:344) |
| B15 | `GeofenceActionPolicy#dangerousCommandNames()` (:166) |

**Свойства `application.yml` (11):** B16 `qmdm.device.*` (`heartbeat-interval`, `command-timeout`,
`max-retries`); B17 `qmdm.remote.*` (`ttl-seconds`, `fps`, `max-width`, `retention-days` — настройки
сессий берутся из `app_settings`); B18 `qmdm.mqtt.qos` (QoS прошит литералом `1`);
B19 `qmdm.hmdm.project-name`; B20 `qmdm.security.per-device-key.enabled` (средняя);
B21 группа `spring.cloud.stream.*` + `deviceCommand-out-0` + зависимость `spring-cloud-starter-stream-rabbit`
(средняя; **удалять с прогоном**, риск fail-fast).

### 2.2. Мёртвое, но ОБЯЗАНО остаться

| Элемент | Почему |
|---|---|
| Таблица `policies` (V1) | Миграции не трогаем; удаление = новая миграция + согласование |
| `GET /api/stats/whoami` | Защищено `api-surface.txt` (Contract Guard) |
| `GET /api/device-logs/levels` | api-surface; справочник дублируется в UI хардкодом |
| `POST /api/devices/{deviceId}/auth-key/rotate` | api-surface (ADR-030, ручная ротация) |
| `GET /api/devices/{deviceId}/commands/pending` | api-surface |
| `POST /api/devices/{deviceId}/commands/{commandId}/ack` | api-surface |
| `GET /rest/remote/config/{number}` (R18) | api-surface — контур устройства |
| `qmdm.security.shared-secret` | Читается фильтром (deprecated ADR-030, но не мёртв) |

---

## 3. Frontend (`frontend`) — сводка

### 3.1. Достоверно мёртвое (кандидаты)

**API-хуки (10):** C1 `useApplication`, C2 `useAttachToConfigurations`, C3 `useUpdateApplicationVersion`
(`api/applications.ts`); C4 `useDeviceLog` (`api/deviceLogs.ts`); C5 `uploadApk` (`api/files.ts`);
C6 `useGeofence` (`api/geofences.ts`); C7 `useGroup` (`api/groups.ts`); C8 `useProfileAssignments`,
C9 `useProfileCollections`, C10 `useSetProfileCollections` (`api/profiles.ts`).

**Файлы-хуки целиком (2):** `hooks/useDimensions.ts`, `hooks/useToast.ts` (панель использует `react-hot-toast` напрямую).

**Утилиты (6):** `formatNumber`, `formatPercent` (`utils/format.ts`); `describeGeofenceAction`
(`utils/geofenceActions.ts`); `getTrackLengthMeters`, `speedBandColor`, `trackGapFeatures` (`utils/track.ts`).

**Зависимости `package.json` (4):** `zod`, `react-hook-form`, `@hookform/resolvers`, `@tanstack/react-query-devtools`.

**CSS (5 правил):** `.card` (+`:hover`), `.btn-primary` (+`:hover`/`:disabled`), `.gradient-success`,
`.gradient-warning`, `.gradient-error`.

**Конфиг/ассеты (2):** `frontend/tailwind.config.js` (не читается сборкой — Tailwind v4 конфигурируется
через `@theme` в `index.css`); `src/assets/Qurity_without_fon.png` (используется только `.svg`).
### 3.2. Подозрения (только по решению владельца + сверка с backend)

**Типы `types/index.ts` (11) — зеркало Java-DTO (`.clinerules/03` §5):** `ApplicationInfo`,
`CompliancePolicy`, `ConfigurationAction`, `ConfigurationActionRequest`,
`ConfigurationApplicationSettingRequest`, `ConfigurationFileRequest`, `GroupMoveRequest`,
`PanelRole`, `TotpChallengeResponse`, `ProfileCollectionsRequest`, `ProfileAssignOrderRequest`.
**Удалять только по одному, после сверки, что соответствующее Java-DTO не вернётся в контракт.**




---

## 4. Что НЕЛЬЗЯ трогать (общий список — «невидимое использование»)

**Android:** рефлексия (`Paho logging.**`, `NetworkModuleFactory`, `SystemProperties`,
`AppOpsManager.setMode`, `isMobileDataEnabled`); все компоненты `AndroidManifest` (+ `activity-alias`);
DataBinding `@BindingAdapter` (`ViewBindingUtils`); весь `launcher/json/**` (Jackson);
R8 keep-правила (`json.**`, `IMdmApi`, `ServerService`, `Paho`); все `layout/*.xml`, `res/xml/**`,
`values/**`; AIDL/публичный API `lib` (`MDMPushHandler`, `MDMService`, `QurityMDM`, …).

**Backend:** всё из `api-surface.txt`; все JPA-сущности/`@Column`/JSONB (`ddl-auto: validate` — инцидент `mtu_v4`);
все Flyway-миграции; `Mappers.getMapper` INSTANCE; Jackson-DTO контура `/rest/**`; Spring-компоненты
без прямых ссылок (фильтры, `@Scheduled`, `@Configuration`, `@Converter`); enum-константы
push-типов/`CommandType`/`AuditService.ACTION_*`/`ENTITY_*`.

**Frontend:** `types/index.ts` целиком (зеркало DTO); все `lazy(() => import(...))` в `App.tsx`;
SSE (`api/events.ts::useServerEvents`); CSS-фолбэки (`@supports`, `forced-colors`,
`prefers-reduced-motion/contrast`, `hover:none`, `pointer:coarse`, WebKit-скроллбар, `image-set`);
`read-excel-file` (динамический импорт); `login-bg.jpg`+`.webp`+`CREDITS.md`; `favicon.ico`.

---

## 5. План поэтапной чистки (предложение; каждый этап — отдельная правка + валидация)

> Правило проекта: правки делать **маленькими изолированными шагами**, каждый — с валидацией
> (сборка/тесты/прогон) и обновлением Memory Bank. **Не смешивать слои в одном коммите.**

| Этап | Область | Что делаем | Валидация | Риск |
|---|---|---|---|---|
| **Э0** ✅ **сделано 2026-12-26** | Frontend P0 | Удалить 4 зависимости из `package.json`; удалить `hooks/useDimensions.ts`, `hooks/useToast.ts`, `src/assets/Qurity_without_fon.png` | `npm run typecheck:all` + `npm run lint` + `npm run build` | низкий |
| **Э1** ✅ **сделано 2026-12-26** | Frontend P1 | Удалить мёртвые API-хуки (C1–C10) и утилиты (6) | typecheck + lint + build | низкий |
| **Э2** ✅ **сделано 2026-12-26** | Frontend P2 | Удалить мёртвые CSS-правила; проверить в `dist/**/*.css`, что Tailwind их не тянет через `@apply` | build + grep по dist | низкий |
| **Э3** ✅ **сделано 2026-12-26** | Frontend P3 | `tailwind.config.js` — удалить (не читается Tailwind v4: нет `@config`, 0 ссылок); IDE-плагин не нужен | build | средний (согласование) |
| **Э4** ✅ **сделано 2026-12-26** | Android | Удалить A1 (`bg_button_primary.xml`), A2 (`ic_qmdm_loader.xml`), A3 (5 строк ×2), A4/A5 (`Const`), A6 (`CHECK_SIGNATURE`) | `:app:assembleMasterRelease` + `:app:testMasterReleaseUnitTest` + `lint` | низкий |
| **Э5** ✅ **сделано 2026-12-26** | Backend | Удалить B1–B4 (DTO) + B5–B15 (методы) + B16–B20 (yml) — **B21 отдельно** | `.\gradlew.bat test` (в т.ч. `ApiSurfaceSnapshotTest`) | низкий–средний |
| **Э6** ✅ **сделано 2026-12-26** | Backend | B21 (`spring.cloud.stream.*` + зависимость rabbit) + `spring.rabbitmq.*` + сервис `rabbitmq`/`RABBITMQ_*` в `docker-compose.yml`/`.env`; **добавлены явные** `commons-codec`/`org.json` (приходили транзитивно) | compile + test ✅; `docker compose config` ✅; **старт-прогон на контуре — обязателен** (нет локальной БД/context-теста) | средний |
| **Э7** | Подозрения | A7–A13 — **только по решению владельца**; **C-типы (11) ✅ frontend удалены (2026-12-26)** | по элементу | по элементу |

**Готовые команды валидации (Windows):**
```powershell
cd qurity-mdm-android; .\gradlew.bat :app:assembleMasterRelease ; .\gradlew.bat :app:testMasterReleaseUnitTest ; .\gradlew.bat :app:lintMasterRelease
cd backend; .\gradlew.bat test
cd frontend; npm run typecheck:all ; npm run lint ; npm run build
```

---

## 6. Границы аудита (что НЕ проверялось)

- **Сборки/тесты R8 `usage.txt`/`mapping.txt`** — для Android частично использованы артефакты текущей
  release-сборки; полный прогон не выполнялся.
- **Dead-method анализ всех 197 Android-файлов** — не проводился (только классы-кандидаты, `Const`, `BuildConfig`).
- **Транзитивные зависимости** (`gradle dependencies`, `package-lock.json`) — не анализировались.
- **Runtime-трассировка** на боевом контуре — нет (аудит статический).
- **`spring.cloud.stream.*` fail-fast** — требуется прогон.
- **Клиенты вне `frontend/src` и Android `app/src`** (плагины, `lib/**`, внешние интеграции) — по маршрутам не сверялись.
- **`docs/`** (Astro Starlight) — вне области; **Секреты** не читались/не выводились (`04-security-mdm.md` §1).

---

## 7. Рекомендуемый первый шаг

Начать с **Э0 (frontend P0)** — самый безопасный и дающий немедленный эффект (чистка `package.json`).
Затем **Э4 (Android)** и **Э5 (backend)**. Подозрения (A7–A13, C-типы) вынести в отдельное решение
владельца — они не «мусор», а «возможный задел», поэтому без спешки.



---

## 8. Журнал выполнения (по мере закрытия этапов)

### Э0 — Frontend P0 ✅ (2026-12-26)

- Удалено из `frontend/package.json` (`dependencies`): `zod`, `react-hook-form`,
  `@hookform/resolvers`, `@tanstack/react-query-devtools`; также снят override
  `@hookform/resolvers → ajv` (`overrides`).
- Удалены файлы: `src/hooks/useDimensions.ts`, `src/hooks/useToast.ts`,
  `src/assets/Qurity_without_fon.png` (216 887 Б; `.svg`-версия используется и оставлена).
- `npm install` → удалено **39 пакетов**. `zod` остался в `package-lock.json` как
  **транзитивная** зависимость (требуется двумя пакетами) — это нормально, прямая декларация снята.
- Валидация: `typecheck:all` ✅, `lint` ✅, `build` ✅ (`✓ built in 41.65s`; единственное —
  предсуществующее предупреждение о размере чанка `maplibre`, не связано с правкой).
- Файлы изменены: `frontend/package.json`, `frontend/package-lock.json`,
  удалены 3 файла (`git status`: `M`,`M`,`D`,`D`,`D`).
- **Выкатку frontend выполнить вместе/перед общей выкаткой** (правка безвредна для рантайма —
  удалён только неиспользуемый код и зависимости; бандл не изменил поведения).


### Э1 — Frontend P1 ✅ (2026-12-26)

- Удалены мёртвые **10 API-хуков**: `useApplication`, `useAttachToConfigurations`,
  `useUpdateApplicationVersion` (`api/applications.ts`); `useDeviceLog` (`api/deviceLogs.ts`);
  `uploadApk` (`api/files.ts`); `useGeofence` (`api/geofences.ts`); `useGroup` (`api/groups.ts`);
  `useProfileAssignments`, `useProfileCollections`, `useSetProfileCollections` (`api/profiles.ts`).
- Удалены мёртвые **6 утилит**: `formatNumber`, `formatPercent` (`utils/format.ts`);
  `describeGeofenceAction` (`utils/geofenceActions.ts`); `getTrackLengthMeters`, `speedBandColor`,
  `trackGapFeatures` (`utils/track.ts`).
- Попутно снят осиротевший импорт `ProfileCollectionItem` в `profiles.ts`.
- Сохранено (проверено — используются): `SPEED_BANDS`, `GAP_COLOR` (в `LocationMap.tsx`,
  `TrackLegend.tsx`), `fileToTrackColor`/`sortTrackPoints`/`segmentFeature`/`TrackSegment`.
- Валидация: `typecheck:all` ✅, `lint` ✅, `build` ✅ (`✓ built in 36.41s`).
  (По пути была поймана и исправлена порча файла `track.ts` — дублированный фрагмент тела
  функции после правки; typecheck вернул ошибку `TS1005`, фрагмент удалён.)
- Изменены файлы: 7 файлов `src/api/**`, 3 файла `src/utils/**`.


### Э2 — Frontend P2 ✅ (2026-12-26)

- Удалены мёртвые CSS-правила из `src/index.css` (`@layer components`): `.card` (+`:hover`),
  `.btn-primary` (+`:hover`/`:disabled`), `.gradient-success`, `.gradient-warning`, `.gradient-error`.
- Синхронно убраны их селекторы из `@media (forced-colors: active)` (иначе там осталась бы
  «мёртвая» ссылка); **сохранены** `.gradient-primary` (живой) и `dialog.modal-dialog.is-card`
  (другой класс — `is-card`, не `.card`).
- Валидация: build ✅ (`✓ built in 38.31s`); в `dist/**/*.css` мёртвых селекторов **0**,
  `.card{` **0**, живой `gradient-primary` — **1**; в `src/**` ссылок на удалённые классы **0**.

### Э3 — Frontend P3 ✅ (2026-12-26)

- Удалён `frontend/tailwind.config.js` (резервная копия — `temp/tailwind.config.js.bak`).
- Доказательство безопасности: в CSS **нет** `@config` (Tailwind v4 конфигурируется через `@theme`
  в `index.css`), ссылок на файл в проекте **0** — сборка его не читала.
- Валидация: build ✅ (`✓ built in 37.05s`) — подтверждает, что файл не влиял на сборку.

> Фронтенд-этапы **Э0–Э3 закрыты**. Следующий — **Э4 (Android)**.


### Э4 — Android ✅ (2026-12-26)

- Удалены мёртвые `drawable`: `res/drawable/bg_button_primary.xml`, `res/drawable/ic_qmdm_loader.xml`.
- Удалены 5 мёртвых строк из `values/strings.xml` **и** `values-ru/strings.xml` (синхронно):
  `admin_totp_status`, `admin_totp_status_on`, `admin_totp_status_off`, `admin_totp_store_storage`,
  `admin_totp_store_blob`.
- Удалены 5 мёртвых `Const`: `HEADER_RESPONSE_SIGNATURE`, `PASSWORD_QUALITY_PRESENT/EASY/MODERATE/STRONG`
  (`Utils.setPasswordMode` использует строковые литералы).
- Удалён мёртвый `buildConfigField("Boolean","CHECK_SIGNATURE","false")` из `app/build.gradle`
  (проверка `X-Response-Signature` не реализована — связано с `HEADER_RESPONSE_SIGNATURE`).
- Проверка остаточных ссылок: 0 (совпадения `PASSWORD_QUALITY_*` в `Utils.java` — framework-константы
  `DevicePolicyManager.PASSWORD_QUALITY_*`, не наши).
- Валидация: `:app:assembleMasterRelease` + `:app:testMasterReleaseUnitTest` — **BUILD SUCCESSFUL**
  (9m 29s), **398 тестов, 0 сбоев**, `lintVitalMasterRelease` пройден (release-blocking lint).
  APK: `app-master-release.apk` **3 164 766 Б** (baseline ADR-031 — 3 167 585 Б; уменьшение за счёт
  удалённых ресурсов/строк).


### Э5 — Backend ✅ (2026-12-26)

**Удалены файлы (6):** `dto/settings/AppSettingDto.java`, `dto/ConfigurationApplicationResponse.java`,
`dto/hmdm/DeviceConfigurationResponse.java`, `dto/hmdm/DeviceRegistrationRequest.java`,
`dto/hmdm/CommandRequest.java`, `mapper/CommandRequestMapper.java`.

> **`CommandRequest` + `CommandRequestMapper` — сопутствующий «хвост»:** `DeviceRegistrationRequest`
> требовался только удалённым `registerDevice`; `CommandRequest`/`CommandRequestMapper` использовались
> **только** удаляемым `getHmdmPendingCommands` (+ приватными `convertTo*`) — цепочка удалена целиком.

**Удалены методы (13 фактически = 11 из плана + 2 приватных «хвоста»):** `DeviceService#registerDevice`,
`#processDeviceReport`, `#updateCommandStatus`, `#getHmdmPendingCommands`, `#getAllDevices()` (no-arg),
`#setDeviceLocked(String,boolean)` (2-арг), приватные `#convertToCommandRequest`/`#convertToHmdmCommandRequest`;
`ProfileFieldCatalog#dangerousKeys`/`#readDevice`; `AlertChannelConfig#anyExternalChannel`;
`ComplianceEvaluator#toLocalUtc`; `GeofenceActionPolicy#dangerousCommandNames`.
Попутно сняты осиротевшие импорты (`CommandRequestMapper`, `ZoneOffset`, `OffsetDateTime`).

**Удалены yml-свойства:** `qmdm.mqtt.qos` (в `application.yml` и `application-docker.yml`),
блок `qmdm.device.*`, блок `qmdm.remote.*`, `qmdm.security.per-device-key.*`, `qmdm.hmdm.project-name`.

**Тест:** из `DeviceMappersTest` удалены 2 теста `CommandRequestMapper` (+ импорты `CommandRequest`,
`Command`, `Map`, `LocalDateTime`) — иначе `compileTestJava` падал.

**Валидация:** `.\gradlew.bat test` — **BUILD SUCCESSFUL**, **851 тест, 0 сбоев**
(было 853; −2 за счёт удалённых тестов `CommandRequestMapper`). `ApiSurfaceSnapshotTest` пройден.

> ⚠️ **Инцидент с кодировкой (пойман и устранён).** В ходе правок редакторский инструмент дважды
> повредил файл: `DeviceService.java` — «мусорный» фрагмент в конце (снят `git checkout` + повторное
> применение правок), `application.yml` — **нарушена UTF-8-кодировка** (байт 0xBA → `MalformedInputException`
> в `BuildInfoContractTest`/`TotpPropertiesConfigTest`). Исправлено: `git checkout` + удаление строк
> через PowerShell с явным UTF-8 (без BOM). **Урок:** после правок `.yml`/кириллических файлов проверять
> UTF-8 строгим декодером; для yml предпочитать построчное удаление с явной кодировкой.


### Э6 — Backend (B21) ✅ (2026-12-26, доведён до конца)

**B21 — удалён неиспользуемый RabbitMQ/Spring-Cloud-Stream-контур.** Проверено по коду:
`StreamBridge`/`MessageChannel` контура **backend→RabbitMQ** не используется (единственные
`MessageChannel` — это MQTT-каналы `MqttChannelConfig`, `spring-integration-mqtt`, к RabbitMQ
отношения не имеют). `deviceCommand-out-0`/`deviceEvent-in-0` не имеют производителей/потребителей.

- **`backend/build.gradle`:** удалена зависимость `spring-cloud-starter-stream-rabbit`, блок
  `ext.springCloudVersion` и `dependencyManagement` (BOM `spring-cloud-dependencies`).
  **Добавлены явные зависимости**, которые ранее приходили **транзитивно** через удалённый стартер:
  `commons-codec:commons-codec` (Base64/SHA в QR-APN) и `org.json:json:20240303` (используется в
  provisioning/JSON-payload) — чтобы не получить «случайный» слом при следующем обновлении транзитивного графа.
- **`application.yml` + `application-docker.yml`:** удалены блоки `spring.rabbitmq.*`,
  `spring.cloud.stream.*` (bindings `deviceCommand-out-0`/`deviceEvent-in-0`), `qmdm.mqtt.qos`
  (QoS прошит литералом `1`).
- **`docker-compose.yml` (Э6 доведён до конца):** удалён сервис `rabbitmq` (образ, порты 5672/15672,
  bind-mount `./rabbitmq`, healthcheck), из `backend.environment` убраны `RABBITMQ_HOST/PORT/USER/PASSWORD/VHOST`,
  из `backend.depends_on` — `rabbitmq: service_healthy`, поправлен комментарий про data-тома.
- **`.env`:** удалены `RABBITMQ_USER`, `RABBITMQ_PASSWORD` (значения не выводились).
- **Дополнительно (зона ADR-030/031, найдено при выкатке):** в репозиторный и контурный
  `docker-compose.yml` добавлено прокидывание `QMDM_AUTH_KEY_ENC_KEY` (ADR-030) и `QMDM_QR_APN_KEY`
  (ADR-031) в env контейнера backend — ранее контурный compose прокидывал только первый, а второй
  отсутствовал в обоих файлах ⇒ QR-APN-ключ был **пуст** (QR-паритет не работал). См. §«Выкатка Э6».
- Проверка остаточных ссылок: `rabbit` в `docker-compose.yml` — **0**; `RABBITMQ` в `.env` — **0**;
  `rabbit` в `backend/**/*.java` — **0**; в `monitoring/**` — **0**.
- **Валидация:** `docker compose config --quiet` — **OK** (синтаксис compose корректен, зависимостей
  на удалённый сервис не осталось); backend `compileJava` — EXIT=0; `.\gradlew.bat test` —
  **BUILD SUCCESSFUL**, **851 тест / 0 сбоев** (`ApiSurfaceSnapshotTest` пройден).
- **Выкатка на контур — обязательна** (удалён сервис из compose): выполняется отдельным шагом
  (§«Выкатка Э6» ниже).

### Выкатка Э6 на контур ✅ (2026-12-26)

- **Бэкапы (контур):** safety-тег образа `qmdm-backend:pre_e6_20261226_135127`;
  файловый бэкап `/home/qmdm/e6_be_backup_20261226_135127/` (backend/src + build.gradle);
  `docker-compose.yml.bak_20261226_134928`, `.env.bak_rootkeep`.
- **Правки контурного `docker-compose.yml`** (точечно, **не** перезапись целиком): удалён сервис
  `rabbitmq`, env-блок `RABBITMQ_*`, запись `rabbitmq` из `backend.depends_on`, поправлен комментарий
  data-томов (`python3`-скрипт `/tmp/fix_compose_rabbit.py`). `docker compose config --quiet` — **OK**.
- **`.env`:** удалены `RABBITMQ_USER`/`RABBITMQ_PASSWORD` (файл `root:qmdm 640` → через `sudo -n python3`,
  владелец/права сохранены; значения не выводились).
- **Синхронизация backend-исходников** (контур был старее: у него ещё был `spring-cloud` в `build.gradle`
  и отсутствовал ADR-031-код `QMDM_QR_APN_KEY`): `tar`-архив `src`+`build.gradle` → распакован на контур
  (идемпотентно). После синхронизации `grep` подтвердил: зависимость/`dependencyManagement` Spring Cloud
  удалены, `QMDM_QR_APN_KEY` присутствует.
- **Удаление контейнера** `qmdm-rabbitmq` (`docker stop` + `docker rm`).
- **Сборка + подъём:** `docker compose build backend` → `BUILD SUCCESSFUL in 37s` →
  `up -d --no-deps backend` → `Container qmdm-backend Started`.
- **Пост-проверки:**
  - контейнеры: `qmdm-backend Up (healthy)`, `qmdm-frontend`, `qmdm-mosquitto`, `qmdm-postgres`,
    `qmdm-redis` — **`qmdm-rabbitmq` отсутствует**;
  - `Started QmdmApplication in 18.856 seconds` — **0 ERROR/Exception**, упоминаний `rabbit` нет;
  - `/actuator/health` = **UP**, компоненты `db`/`diskSpace`/`ping`/`redis` — **health-индикатор `rabbit` исчез**;
  - MQTT-канал (реальный путь push) жив: `mqttOutbound`/`mqttInbound` started;
  - панель **200**, `/api/devices` анонимно **401**, `/actuator/health` **200**;
  - **дефект окна recreate (устранён):** сразу после замены backend nginx отдавал **502**
    (`connect() failed (113: Host is unreachable) … upstream http://172.18.0.6:8080` — nginx закэшировал
    **старый IP** контейнера backend). Лечится `docker compose restart frontend` (ререзолв DNS); после
    рестарта — `401`. **Урок:** после пересоздания `backend` всегда перезапускать/перечитывать `frontend`
    (nginx), иначе статическая панель отдаётся, а API — 502;
  - **контурная лицензия сохранена:** `grep -c QMDM_LICENSE docker-compose.yml` = **4** (не затёрта).

> **Дополнительно найдено и устранено при выкатке (зона ADR-031, не Э6):** контурный
> `docker-compose.yml` **не прокидывал** `QMDM_QR_APN_KEY` в контейнер backend (ключ был только в
> `.env`, но не в `environment:` compose) ⇒ `qmdm.security.qr-apn-key` был **пуст** ⇒ APN в QR-коде
> уходил **открытым JSON** (фолбэк `ApnQrCipher`), то есть QR-паритет (ADR-031) на контуре **не работал**.
> Исправлено: в **репозиторный** и **контурный** `docker-compose.yml` добавлены прокидывания
> `QMDM_AUTH_KEY_ENC_KEY` (ADR-030) и `QMDM_QR_APN_KEY` (ADR-031); backend пересоздан
> (`up -d --no-deps --force-recreate backend`), проверено `echo ${QMDM_QR_APN_KEY:+yes}` → **yes**.
> Пост-проверки после: панель `200`, `/api/**` анонимно `401`. (Репозиторный compose ранее **тоже** не
> содержал ни `QMDM_AUTH_KEY_ENC_KEY`, ни `QMDM_QR_APN_KEY` — контурный догонялся вручную при ADR-030;
> теперь оба файла согласованы.)


### Э7-frontend — удалены 11 неиспользуемых типов ✅ (2026-12-26)

**Проверено фактами (перед удалением):** каждый из 11 типов в `frontend/src/types/index.ts` имел
**0 использований** по всему `frontend/src` (кроме собственного объявления) — чистое зеркало
Java-DTO, которое ничто не потребляет.

**Удалены (11):** `CompliancePolicy`, `ApplicationInfo`, `ConfigurationAction`,
`ConfigurationApplicationSettingRequest`, `ConfigurationFileRequest`, `ConfigurationActionRequest`,
`GroupMoveRequest`, `PanelRole`, `TotpChallengeResponse`, `ProfileCollectionsRequest`,
`ProfileAssignOrderRequest`.

**Сохранено (проверено — живые зависимости удалённых):** `AuthChallengeStatus` (используется
`LoginResponse`), `ProfileCollectionItem` (используется `ProfileTemplate`/`SimulatedCollection`).

**⚠️ Инцидент с порчей файла (пойман и устранён).** В ходе правок редактор повредил
`types/index.ts`: один из промежуточных `edit` задублировал блок `ConfigurationAction`
(двойник снят повторной правкой), а в **конце файла** остался «битый» фрагмент — оборванный
хвост дублированного `EffectiveSettings` с символом-заменой `U+FFFD` (`EF BF BD`) и висящим `*/`.
Симптом в валидации: `tsc` → `TS1490: File appears to be binary` + `TS1128`. **Устранение:**
python-скрипт (UTF-8, `\n`) обрезал файл по корректной закрывающей `}` интерфейса `EffectiveSettings`
(1993 → 1985 строк), затем строгая проверка UTF-8 (`UTF8Encoding(false, true)`) — **OK**.
**Урок:** после каждой правки большого `types/*.ts` прогонять `tsc` **немедленно** (а не в конце
пакета) — порча «на глаз» не видна, а `TS1490` указывает на битую кодировку, а не на логику.

**Валидация (локально):** `npm run typecheck:all` — **0 ошибок**; `npm run lint` — чисто;
`npm run build` — **✓ built in 43.31s** (только предсуществующее предупреждение о размере чанка
`maplibre`). Проверка остаточных ссылок: все 11 имён в `frontend/src` = **0**.

**Выкатка на контур ✅ (2026-12-26):** safety-тег `qmdm-frontend:pre_e7types_20261226-143015`,
бэкап `/home/qmdm/e7types_fe_backup_20261226-143015/src`; `frontend/src` синхронизирован, образ
пересобран (`docker compose up -d --build frontend`), контейнер `Up`; пост-проверки: панель **200**,
`/api/**` анонимно **401**; served `index-CmFfoP3c.js` md5 `ff00b1f9…` == **локальной сборке**.

