# Tech Spec — Качество трека геолокации (P0): заморозка при покое, stability gate, сглаживание

**Версия:** 1.0 · **Дата:** 2026-12-13 · **Статус:** к реализации
**Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим В — ГОСТ не требуется)
**Решение:** `memory-bank/adr-018-location-quality.md`
**Основание:** запрос владельца (2026-12-13): «сильный разброс без интернета, координаты скачут в помещении;
привязать к датчикам движения».

---

## 1. Назначение и рамки

**Цель:** убрать «дрожание» трека в помещении и офлайн, не подменяя измерения, и защитить **геозоны**
от ложных пересечений грубыми фиксами.

**В рамках (P0):**
1. **Клиент:** заморозка позиции при подтверждённом покое (акселерометр) + *stability gate* против
   одиночных «прыжков».
2. **Сервер:** α–β сглаживание трека **для отображения**.
3. **Панель:** настройки (аддитивно) + честные подписи в UI.
4. Сборка, выкатка на прод, обязательный прогон на `RF8N90KMN9J`.

**Вне рамок:** PDR (шагомер+гироскоп), Wi-Fi fingerprinting/BLE, барометр, `ACTIVITY_RECOGNITION`
(см. `plan-location-quality.md` §10 — бэклог).

---

## 2. Требования (проверяемые)

| # | Требование | Критерий приёмки |
|---|---|---|
| R1 | В покое координата не «дрожит» | устройство лежит 10 мин в помещении → в БД приходит **≤ 1** новая точка (а не десятки дрейфующих) |
| R2 | Одиночный «прыжок» подавляется | фикс-выброс не отправляется, если следующий фикс рядом с предыдущим принятым |
| R3 | Измерения не подменяются | `device_locations` хранит **сырые** точки; заморозка = «не отправлять», сглаживание = «представление» |
| R4 | Датчики без новых разрешений | используются только `TYPE_ACCELEROMETER`; манифест **не** запрашивает `ACTIVITY_RECOGNITION` |
| R5 | Работа без Google Play Services | только `SensorManager`/`LocationManager`, без `FusedLocationProviderClient`/`ActivityRecognitionClient` |
| R6 | Обратная совместимость | поле настройки `null`/отсутствует → прежнее поведение; новые поля аддитивны |
| R7 | Сглаживание не «ломает» трек | первая/последняя точки и разрывы сохраняются; через разрыв не сглаживается |
| R8 | Тестируемость | чистая логика + JVM-тесты (паттерн `LocationAccuracyPolicyTest`) |
| R9 | Контракт | обновлён `03-api-contracts.md`; форма маршрутов (`api-surface.txt`) **не** меняется; миграции БД нет |
| R10 | Выкатка | backend→панель→APK на прод (бэкап + теги `pre_*`), прогон на `RF8N90KMN9J` |

---

## 3. Диагноз (проверено по коду)

| Слой | Факт |
|---|---|
| Клиент | `service/LocationService` (foreground, `location`) слушает **GPS + NETWORK** и отдаёт каждый фикс в `ProUtils.processLocation` → `pro/LocationSender.processLocation(...)`. Политики: `LocationFixPolicy` (внутри интервала выбирается **самый точный** фикс), `LocationAccuracyPolicy` (отсев по `maxAccuracyM`, default **100 м**), `LocationSamplingPolicy` (интервал 60 с, `locationMinDistanceM` default **0**, `gpsOnly` default **false**). **Сенсоры не используются.** |
| Сервер | Представление: `TrackSpeedFilter`(55 м/с) → `TrackSpikeFilter`(150 м) → `TrackMedianOutlierFilter`(300 м) → `TrackAccuracyFilter`(default 0=выкл). Сырые точки в `device_locations` сохраняются. |
| Панель | `utils/track.ts`: отсев выбросов, **схлопывание стоянок** (радиус растёт по медианной accuracy), Дуглас–Пекер, разрывы, круг точности. |

**Причина симптома.** Офлайн `NETWORK_PROVIDER` бесполезен (нет Google-базы); в помещении GPS даёт
multipath → фикс «плавает» в пределах своей погрешности. `locationMinDistanceM = 0` пропускает дрейф,
`maxAccuracyM = 100` пропускает фиксы, которые «врут» внутри круга точности. Пост-обработка уже сильная —
не хватает **признака «стоит/движется»** и **заморозки**.

---

## 4. Решение по слоям

### 4.1. Клиент: чистая политика + провайдер состояния движения

**`util/MotionQualityPolicy`** (чистый, без Android-API; JVM-тесты):

| Метод | Смысл |
|---|---|
| `boolean isStill(float accelVariance, float threshold)` | покоен ли (дисперсия модуля ускорения ниже порога) |
| `boolean shouldFreeze(boolean still, double distanceFromLastM, double accuracyM, long sinceLastAcceptedMs, int stillnessSeconds)` | «заморозить»: покой подтверждён, фикс в пределах допуска, последняя принятая точка свежая |
| `boolean isJump(double distanceM, double accuracyM, double gateRadiusM)` | одиночный «прыжок» относительно последней **принятой** точки |
| `double freezeRadiusM(double accuracyM)` | допуск «того же места»: `max(accuracy, FREEZE_MIN_RADIUS_M)` |

Константы (документированы, не настраиваются): `ACCEL_VARIANCE_THRESHOLD`, `FREEZE_MIN_RADIUS_M = 30 м`,
`FREEZE_MAX_AGE_MS = 10 мин` (страховка: если последняя принятая точка старая, фикс всё равно проходит,
даже если сенсор ошибочно сообщает покой).

**`helper/MotionStateProvider`** (Android): регистрирует `SensorManager` → `TYPE_ACCELEROMETER`
(`SENSOR_DELAY_NORMAL`), считает дисперсию модуля ускорения за окно; API: `start()`, `stop()`,
`isStationary()`, `variance()`. **Разрешений не требует.** Недоступность сенсора → `false` (движение) —
безопасная деградация (прежнее поведение).

### 4.2. Интеграция в конвейер фикса (клиент)

Точка — перед постановкой в очередь (`pro/LocationSender.processLocation`): после `LocationAccuracyPolicy`:

```
если qualityPolicy.enabled:
    если shouldFreeze(...) -> НЕ ставить в очередь (вернуть без записи)
    иначе если isJump(...)  -> пометить кандидатом; принять только если СЛЕДУЮЩИЙ фикс
                               тоже рядом с кандидатом (два согласованных фикса подряд)
    иначе                   -> принять как обычно
```

`LocationService` владеет `MotionStateProvider` (start при старте сервиса, stop при остановке) и передаёт
признак покоя в политику. Порог «покоя» и «движения» — гистерезис (покой подтверждается за
`locationStillnessSeconds`, движение — мгновенно), чтобы маркер не «дёргался».

### 4.3. Сервер: α–β сглаживание (только представление)

`service/location/TrackSmoothingFilter.smooth(List<DeviceLocation> points, int level)` — **чистая**
функция (JVM-тесты `TrackSmoothingFilterTest`):
- `level = 0` → список возвращается без изменений;
- трек делится на **непрерывные участки** (разрыв по `dt > 10 мин` **или** скорость выше
  `maxPlausibleSpeedMps`) — сглаживание внутри участка, **через разрыв не переходит**;
- на участке — фильтр α–β: `x' = (x + v·dt) + α·(z − (x + v·dt))`, `v' = v + β·(z − x)/dt`;
- **первая и последняя** точки участка остаются исходными; сырые данные не меняются.

Уровни: `1` (α=0.50, β=0.15), `2` (α=0.35, β=0.10), `3` (α=0.20, β=0.05). Применяется в
`service/LocationService.readTrackRows` **после** `TrackAccuracyFilter` (порядок фильтров фиксирован).

### 4.4. Настройки (аддитивно; миграции БД нет — только `app_settings`)

| `app_settings` ключ | Тип | Диапазон | Дефолт | Куда уходит |
|---|---|---|---|---|
| `locations.freeze.when.still` | Boolean | — | **true** | клиенту в `ServerConfig.locationFreezeWhenStill` |
| `locations.stillness.seconds` | Integer | 10..600 | **60** | клиенту в `ServerConfig.locationStillnessSeconds` |
| `locations.track.smooth.level` | Integer | 0..3 | **0** (выкл) | серверное представление трека |

Расширяются: `dto/settings/LocationSettingsDto` (3 поля + Bean-валидация), `LocationSettingsService`
(`KEY_*`, `DEFAULT_*`, геттеры, `getSettings()`, обновление), `dto/hmdm/ServerConfig` +
`mapper/ServerConfigMapper` (проброс на устройство), клиентский `launcher/json/ServerConfig`.
**Обратная совместимость:** `null` у `locationFreezeWhenStill` на клиенте трактуется как **включено**
(это исправление дефекта, не оптимизация), `locationStillnessSeconds` `null` → 60; неизвестный
`trackSmoothLevel` → 0.

### 4.5. Панель

- `types/index.ts` → `LocationSettings` += `locationFreezeWhenStill?: boolean | null`,
  `locationStillnessSeconds?: number | null`, `trackSmoothLevel?: number | null`.
- `components/settings/LocationSettingsForm.tsx`: чекбокс «**Заморозка при покое** (по акселерометру)»,
  поле «**Подтверждение покоя, с**» (10..600), селект «**Сглаживание трека**» (Выкл/Слабое/Среднее/Сильное).
- Пояснение в форме: «не двигает точку, пока устройство стоит; сырые данные сохраняются».

---

## 5. Контракты (`.clinerules/03-api-contracts.md`)

| Место | Изменение |
|---|---|
| §4.3 `ServerConfig` (таблица «Прочее») | += `locationFreezeWhenStill`, `locationStillnessSeconds` |
| §4.8b (S11/S12 `LocationSettingsDto`) | += `locationFreezeWhenStill`, `locationStillnessSeconds`, `trackSmoothLevel` |
| `backend/api/api-surface.txt` | **без диффа** (форма маршрутов не меняется) |
| Миграции | **нет** (значения — в `app_settings`, ключи добавляются кодом) |
| TS ↔ Java | типы синхронизируются в том же изменении |

---

## 6. Тесты

| Тест | Что проверяет |
|---|---|
| `MotionQualityPolicyTest` (клиент) | покой/движение по дисперсии; заморозка в пределах допуска; страховка по возрасту точки; «прыжок» дальше `max(accuracy, 30 м)`; границы и `null`-настройки |
| `TrackSmoothingFilterTest` (сервер) | `level=0` — без изменений; первая/последняя сохраняются; участок не сглаживается через разрыв; шум уменьшается |
| Регресс | `LocationAccuracyPolicyTest`, `LocationFixPolicyTest`, `LocationSamplingPolicyTest`, серверные `Track*FilterTest` — зелёные |

---

## 7. План выкатки и откат

1. Бэкап исходников + теги образов `pre_location_quality_<stamp>` (backend, frontend).
2. Backend: `docker compose up -d --no-deps backend` (миграций нет) → `healthy`, `/api/**` → `401`.
3. Панель: `build` + `up -d --no-deps frontend`, сверка чанка с локальной сборкой.
4. APK: `:app:assembleMasterRelease` → `adb install -r` → прогон §8.
5. **Откат:** вернуть теги образов и предыдущий APK; данные/БД не затрагиваются.

---

## 8. Прогон на `RF8N90KMN9J` (методика)

1. Установить APK, дождаться синхронизации конфигурации (заморозка включена, покой 60 с).
2. **Стоя 10 мин** в помещении: в `device_locations` за период — **≤ 1** новой точки на «место»
   (прежнее поведение — десятки дрейфующих).
3. **Пронести 50 м**: трек присутствует и непрерывен; ложных `gap` нет.
4. Включить сглаживание `level=2`: линия в панели глаже; `SELECT count(*) FROM device_locations`
   **не изменился** (сырые данные целы).
5. Проверить журнал `alerts`: нет ложных `GEOFENCE_ENTER/EXIT` при покое рядом с границей.

---

## 9. Матрица трассируемости

| # | Требование | Реализация | Проверка |
|---|---|---|---|
| R1 | нет дрожи в покое | `MotionQualityPolicy.shouldFreeze` + `MotionStateProvider` | §8.2 |
| R2 | нет одиночных прыжков | `isJump` + «два согласованных фикса» | `MotionQualityPolicyTest` |
| R3 | измерения не подменяются | заморозка = «не отправлять»; сглаживание = представление | §8.4 |
| R4 | без новых разрешений | только `TYPE_ACCELEROMETER` | манифест без `ACTIVITY_RECOGNITION` |
| R5 | без GMS | `SensorManager`/`LocationManager` | код-ревью |
| R6 | обратная совместимость | `null` → прежнее/включено по §4.4 | тесты + прогон |
| R7 | сглаживание безопасно | `TrackSmoothingFilter` | `TrackSmoothingFilterTest` |
| R8 | тестируемость | чистые политики | `gradlew test` |
| R9 | контракт | §5, `api-surface` без диффа | Contract Guard |
| R10 | выкатка | §7 | прод + устройство |

---

## 10. Бэклог (не в P0)

1. **PDR** (шагомер + гироскоп) — заполнение провалов в помещении, помечать «прогноз»; требует
   `ACTIVITY_RECOGNITION` → сенсорное разрешение DO (`canAdminGrantSensorsPermissions`, `01 §2.25`).
2. **Wi-Fi fingerprinting / BLE-маяки** — точность <10 м в помещении; нужна инфраструктура/обследование.
3. **Барометр** — этаж в многоэтажных объектах.
4. Карта: выпуклая оболочка/«пузырь» стоянок, бейдж «грубый фикс».
5. Калибровка `stillness`/порога дисперсии по факту прогона (60 с — стартовая гипотеза).

---

## 11. Состояние реализации (2026-12-13)

**Реализовано (все слои), выкачено на прод, прогон на устройстве — в процессе.**

| Слой | Что сделано |
|---|---|
| **Клиент** | `util/MotionQualityPolicy` (чистая: покой/заморозка/прыжок/радиус/страховка) + JVM-тест (8); `helper/MotionStateProvider` (SensorManager, `TYPE_ACCELEROMETER`, ref-count, без разрешений); `pro/LocationSender` — гейт (`trySend`/`motionAllows`): заморозка в покое + подтверждение «прыжка» вторым фиксом; `service/LocationService` — start/stop провайдера; `json/ServerConfig` — 2 новых поля+аксессоры |
| **Сервер** | `service/location/TrackSmoothingFilter` (α–β, участки, первая/последняя) + тест (5); `LocationSettingsDto`/`LocationSettingsService` (+3 настройки, `app_settings`, дефолт заморозки **true**); `dto/hmdm/ServerConfig` + `ServerConfigMapper` (ignore) + `DeviceService` (проброс); порядок фильтров: … → accuracy → **smooth** |
| **Панель** | `types/index.ts` (+3 поля), `LocationSettingsForm` — чекбокс «Заморозка при покое», «Подтверждение покоя, с», селект «Сглаживание трека» |
| **Документы** | `.clinerules/03-api-contracts.md` (§4.3, §4.8b), `plan-location-quality.md`, `adr-018-location-quality.md` |

**Сборки:** backend `gradlew test` → BUILD SUCCESSFUL; frontend `typecheck:all`+`lint`+`build` → `built in 45.29 s`; Android `testMasterReleaseUnitTest` → SUCCESSFUL, `assembleMasterRelease`+`lintMasterRelease` → SUCCESSFUL.

**Выкатка (2026-12-13):** бэкап + теги `pre_location_quality_20261213-103232`; backend пересобран → **healthy**; панель пересобрана, прод-чанк `Settings-B8vtETze.js` = **52142 Б байт-в-байт локальному**; `/api/**` → **401**, панель → **200**; APK установлен на `RF8N90KMN9J` (**Success**).

**Прогон (в процессе):** устройство стоит в помещении, фикс есть и точный (`hAcc=12.9 м`, `vel=0.0`), сервис геолокации — foreground, синк конфигурации 10:38 (`Request location updates … interval=60s`). Каденция точек: **1 за 10 мин**, 4 за 30 мин (до внедрения — 16 за 60 мин). Для окончательного вывода нужно набрать окно ≥30–60 мин.

**Инженерные уроки:**
1. **Android-модуль — JUnit 4** (`junit:junit:4.13.2`), не JUnit 5: тесты пишутся с `org.junit.Test` + `org.junit.Assert.*` (JUnit-5-импорты не компилируются).
2. **logcat на киоске непригоден для проверки**: буфер (~4000 строк) вытесняется рендером `BufferQueueProducer` (60 fps) за ~минуту — клиентские строки не поймать. Проверка идёт по БД (`device_locations`, `device_log`).
3. **Версия тестов на прод-панели** проверяется сверкой размера чанка с локальной сборкой (дёшево и однозначно).

