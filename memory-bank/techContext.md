# Tech Context — Стек, окружение, безопасность

> Технологический стек, команды сборки/запуска, требования окружения и
> **требования безопасности**. Читается после `systemPatterns.md`.

## 1. Технологический стек

### 1.1. Backend (`backend/`)

| Параметр | Значение |
|---|---|
| Язык | **Java 21** (`sourceCompatibility = '21'`) |
| Фреймворк | **Spring Boot 3.3.11** |
| Сборка | **Gradle** (wrapper, `gradlew.bat` на Windows) |
| JPA | Spring Data JPA + Hibernate 6, `ddl-auto: validate` |
| БД | **PostgreSQL 16** + **Flyway** (миграции) |
| Кэш | Redis 7 (Spring Data Redis) |
| Очереди | RabbitMQ + Spring Cloud Stream (`device.commands`, `device.events`) |
| MQTT | Eclipse Paho + Spring Integration MQTT |
| Безопасность | Spring Security, JWT (`jjwt` 0.11.5), HMAC-подпись запросов |
| Real-time для панели | **Server-Sent Events** (`SseEmitter` из spring-web, новых зависимостей нет) + Spring `ApplicationEventPublisher`; `spring.threads.virtual.enabled: true` (виртуальные потоки Tomcat) |
| Прочее | Lombok, **MapStruct 1.5.5** (мапперы Entity → DTO, `com.qmdm.mapper/`), springdoc-openapi (Swagger), `apk-parser`, `apksig` |
| Spring Cloud | 2023.0.5 |

### 1.2. Android-клиент (`qurity-mdm-android/`)

| Параметр | Значение |
|---|---|
| Язык | **Java 8** (`sourceCompatibility = VERSION_1_8`). **Kotlin не используется** — осознанное решение, см. `.clinerules/01-android-client.md` §1.4.4 |
| Платформа | `compileSdk 34`, `minSdk 16`, `targetSdk 30` |
| applicationId | `kz.qurity.mdm.launcher` |
| Сборка | Gradle 8.5 + **Android Gradle Plugin 8.1.2** |
| Сеть | **Retrofit 2.9.0** + OkHttp 4.12.0, конвертер Jackson |
| JSON | Jackson (core/annotations/databind **2.17.2** — выровнено с backend; Jetifier отключён 2026-12-05) |
| Фоновые задачи | **androidx.work (WorkManager) 2.9.0** (on-demand init; в Direct Boot стартует после разблокировки) |
| MQTT | `org.eclipse.paho.client.mqttv3` 1.2.0 (клиент) / **1.2.5** (backend). В клиенте — **vendored-форк** `org.eclipse.paho.android.service` (16 файлов, **EPL-1.0/EDL-1.0**, не Apache-2.0): Direct Boot, `WorkerPingSender`, `PingDeathDetector`. Паспорт форка — `app/src/main/java/org/eclipse/paho/android/service/FORK-NOTES.md`; атрибуция — `NOTICE`; правила лицензий — `.clinerules/01-android-client.md` §1.6; техдолг №34 (апгрейд до 1.2.5, триггер — включение TLS) |
| Прочее | **Glide 4.16.0** (загрузка изображений), ZXing 4.3.0 (QR), commons-io, JAX-B |
| Библиотека для сторонних приложений | модуль `lib/` (AAR, MDM API, namespace `kz.qurity.mdm`) |
| **Минификация release** | ✅ **ВКЛЮЧЕНА (shrink+obfuscate+optimize) 2026-11-18, проверена на устройстве** (`RF8N90KMN9J`): `minifyEnabled true` + `shrinkResources true` + `proguard-android-optimize.txt` в `buildTypes.release`. APK **8.65 → 4.44 MB**, dex **4426 → 3262 KB**, 1 dex. Дефекты, найденные пилотом (Paho MQTT, Retrofit `Call<T>`), исправлены; разбор — `.clinerules/01-android-client.md` §1.4.5. Обновление на устройство — `adb install -r` (техдолг №32 закрыт) |

### 1.3. Frontend (`frontend/`)

| Параметр | Значение |
|---|---|
| Язык | **TypeScript ~5.9** (строгая типизация, `any` запрещён) |
| UI | **React 19** (функциональные компоненты + Hooks) |
| Сборка | **Vite 7** |
| Серверное состояние | **TanStack Query 5** |
| Живое обновление | **SSE** (`EventSource` — нативный, без зависимостей); `refetchInterval` — только fallback |
| HTTP | **axios 1.13** (единый `api/client.ts`) |
| Роутинг | react-router 7 |
| Стили | Tailwind CSS 4 |
| Формы | react-hook-form + zod |
| Графики | recharts |
| Карты | **MapLibre GL JS v5** (BSD-3-Clause) + тонкая собственная обёртка `components/map/` — **растровые и векторные** тайлы. Растровый режим (`kind = RASTER`, внешний OSM по умолчанию) собирает синтетический стиль на клиенте (`buildRasterStyle` в `config/map.ts`); векторный (`kind = VECTOR`) загружает `style.json` (TileServer GL) — чётче при любом зуме, меньше трафика, плавный зум. `react-leaflet` **не используется** (лицензия Hippocratic-2.1); **Leaflet удалён (2026-11-22)** — прежняя запись «`maplibre-gl` избыточен» отменена вместе с появлением векторных тайлов. WebGL: v5 использует **dual-stack контекста** (`webgl2` → `webgl`, проверено в `dist/maplibre-gl.js`), поэтому работает и на РМ без WebGL2; при полном отсутствии WebGL показывается понятное сообщение вместо пустого блока (`utils/webgl.ts`). Движок грузится **динамически** (`React.lazy` в `DeviceTrackPanel`/`GeofenceFormModal`) — на остальные страницы не попадает. **Источник карты задаётся в UI** (раздел «Настройки» → `GET`/`PUT /api/settings/map`, БД `app_settings`, ключи `map.style.kind`/`map.style.url` — миграция **V31**); по умолчанию — внешний `https://tile.openstreetmap.org/{z}/{x}/{y}.png`. **Геозоны:** редактор `/geofences` (`components/geofence/GeofenceMapEditor.tsx`, клик = центр или вершина) и слой зон на карте трека (`LocationMap.zones`). В MapLibre нет «круга в метрах», поэтому радиус разворачивается в геодезический полигон чистой функцией `circleToPolygon` (`utils/geo.ts`); порядок координат — **GeoJSON `[lng, lat]`** (в Leaflet было `[lat, lng]`, функция `toLngLats`). Отбор зон для устройства — чистые функции `utils/geofence.ts` (зеркалит серверный `GeofenceService.findApplicable`) |
| Привязка трека к дорогам | **OSRM** (self-hosted, `ghcr.io/project-osrm/osrm-backend`): вместо отправки координат внешнему сервису — свой движок в `docker-compose.yml` (compose-профиль `matching`: `osrm-car` → `--profile driving`, `osrm-foot` → `--profile walking`, подготовка — `osrm-prepare` через `osrm/prepare/prepare.sh`, MLD: `extract → partition → customize`). Порты наружу **не публикуются**, доступ только из backend по `qmdm-network`; адреса — только env (`QMDM_OSRM_CAR_URL`/`QMDM_OSRM_FOOT_URL`). Backend: `service/matching/**` (дедупликация `timestamps`, чанкование с перехлёстом, `gaps=split`, скорость из аннотаций), эндпоинт **D16a** `GET /api/devices/{deviceId}/locations/track/snapped`, настройки **S9/S10** (`app_settings`: `map.matching.*`), кэш LRU 128/TTL 5 мин, метрика `qmdm.mapmatching.requests`. Панель: переключатель «Привязать к дорогам» (по умолчанию **выключен**), профиль Авто/Пешком, подпись `source=RAW`+`reason` вместо 5xx. Данные OSRM (`osrm/data/**`, `*.osm.pbf`, `*.osrm*`) — в `.gitignore`; руководство — `osrm/README.md`, решения — `adr-008-track-map-matching.md` |
| Уведомления | react-hot-toast |
| Раздача | nginx (контейнер `qmdm-frontend`) |

### 1.4. Даты и часовой пояс — инвариант «одной зоны»

> **Контракт формата дат — `.clinerules/03-api-contracts.md` §1.4** (пункт 5).
> Здесь — практическая часть: где что лежит и почему.

| Что | Факт |
|---|---|
| Зона контура | **`TZ=Asia/Almaty`** — задаётся в `.env` (`TZ=...`), дефолт прописан в `docker-compose.yml` у сервисов `backend` и `postgres` (`TZ` + `PGTZ`) |
| Почему дефолт в compose | без него контейнеры оставались в **UTC** (зависит от хоста) — локальный стенд расходился с продом; дефект найден 2026-11-21 (`docker exec … date` → UTC, `TZ=[]`) |
| `tzdata` | устанавливается в `backend/Dockerfile` (`apk add --no-cache tzdata`): без файла зоны JVM **молча игнорирует** `TZ` |
| Колонки времени | `TIMESTAMP WITHOUT TIME ZONE` → `LocalDateTime` (модели через `LocalDateTime.now()` / `@CreationTimestamp`) |
| Исключение | `audit_log.created_at` и `device_locations.received_at` — `TIMESTAMPTZ` → `OffsetDateTime` (абсолютный момент с офсетом) |
| Панель | `frontend/src/utils/date.ts`: `parseServerDate` (строка без зоны → **локальное** время) и `toServerLocalIso` (обратно, для исходящих `LocalDateTime`-параметров) |
| Трек геолокации | `frontend/src/api/locations.ts` шлёт `toISOString()` — сервер принимает `OffsetDateTime`, это **корректно** |

**Что это значит на практике.** Время в JSON вида `2026-11-20T19:25:23` (без `Z`) — это
«настенное» время сервера. Панель НЕ должна добавлять `Z` (иначе время уезжает на разницу
зон), и должна отправлять фильтры периодов в том же «стенном» виде. Парсер и сериализатор —
в `utils/date.ts`, дублировать эту логику в компонентах нельзя.

**Ограничение.** «Относительное» время (`formatDistanceToNow`, статус «Онлайн» через
`getEffectiveStatus`) сравнивает серверное время с `Date.now()` браузера. Корректно, только
если браузер администратора — **в зоне сервера**. Если панель используется из другой зоны —
нужен иной подход (сервер должен отдавать абсолютный момент), решение фиксируется в
`.clinerules/03-api-contracts.md` даже если это меняет контракт.

## 2. Окружение разработки

- **ОС: Windows** (команды — PowerShell/CMD; учитывать экранирование кавычек в Docker-фильтрах).
- **Java 21** для backend: `C:\Program Files\Java\jdk-21.0.11`.
- **Android SDK**: `C:\Users\Alexandr\AppData\Local\Android\Sdk` (задан в `qurity-mdm-android/local.properties`).
- **Docker Desktop** + Docker Compose (весь стек).
- **Node.js 22.23.5** (установлен системно; frontend требует, `modern-web-guidance` — Node ≥ 22).
- **Python + `protobuf ≥ 6.33.4`** — только для скилла `r8-analyzer` (анализ keep-правил); на сборку не влияет.

## 3. Команды сборки и запуска

### 3.0. Стенды: парка устройств НЕТ — есть одно тестовое устройство

> **Установлено владельцем 2026-11-18.** Это изменение контекста, а не мелочь:
> оно снимает целый класс «блокеров совместимости», которые до этого выводились
> из предположения о развёрнутом парке.

| Что | Факт |
|---|---|
| Парк устройств | **отсутствует** — боевого парка киосков нет |
| Устройств в работе | **тестовые**: `RF8N90KMN9J` (Samsung SM-A315F, **Android 12/API 31**, Device Owner; в более ранних записях — `test3`) и подключённый владельцем **2026-12-22** `RF8NA0A7SPB` (Samsung SM-A315F, **Android 10/API 29**, Device Owner) — на нём найден platform-запрет переключения Wi-Fi приложением (`plan-qr-apn.md` §10) |
| Что разрешено | **проводить обновления и изменения клиентской И серверной части** — без оглядки на «уже развёрнутые устройства» |
| Что остаётся | правила безопасности `04-security-mdm.md` (они про природу MDM, а не про текущий парк) |

**Что это меняет практически:**

1. **«Совместимость с развёрнутым парком» больше не аргумент.** Если для лучшего решения
   требуется новое поведение — его можно вводить; старые устройства не сломаются, потому что
   их нет. Раньше на этом основании **отклонялись** рабочие решения
   (см. техдолги №30/№33 в `progress.md` — **оба закрыты**).
2. **Переподписание клиента и сторонних приложений — выполнимо.** Плагины на тестовом
   устройстве подписаны **другими** ключами, чем лаунчер (`6792d5a8…`/`ec33ae88…` против
   `c8a2e9bc…`), но так как парка нет — их можно переподписать и переустановить.
   Это открывает решения, ранее помеченные как «невозможные без обновления парка».
3. **Пилот на устройстве остаётся обязательным.** Требование «прогнать на живом устройстве
   перед завершением» **не отменяется**: два дефекта R8 (Paho, Retrofit, §1.4.5
   `01-android-client.md`) были видны **только** на устройстве. Меняется другое: прогон
   на **одном** устройстве теперь и есть полная проверка — «раскатки на парк» как отдельного
   шага не существует.
4. **Раскатка/версионирование APK** (`versionName`/`versionCode`, привязка версии
   к конфигурации в панели) нужны для **автообновления по панели**, а не «для парка».
   На тестовом устройстве обновление можно ставить и по `adb install -r`.
5. **Прод-контур существует** (§3.1a: `qmdm.qrity.kz`) — серверная часть выкатывается туда
   штатно; ограничение «парка» касалось **устройств**, не сервера.

> **Как читать слово «парк» в документации.** Оно встречается в двух ролях:
> (а) **исторические записи** (`activeContext`, `progress`) — читать как «на тот момент
> предполагалось»; (б) **описание предметной области** (`projectbrief`, `productContext`,
> `03-api-contracts`: «распространение кода на парк») — это про назначение продукта,
> менять не нужно. В **правилах и инструкциях** формулировки приведены к факту: одно
> тестовое устройство.

### 3.0a. Версионирование продукта (SemVer, ADR-028)

Версия продукта задаётся **единственным источником истины** — `version.properties` в корне
репозитория (`version=MAJOR.MINOR.PATCH`, MAJOR=5 — «поколение»). Бампается **только**
скриптом `tools/bump-version.ps1` (обновляет корень + зеркала `backend/`, `frontend/`).

| Артефакт | Откуда берёт версию | Где видно |
|---|---|---|
| Android `:app`, `:wifi-off-helper` | `rootProject.file('../version.properties')` | `versionName`, экран обновления, стартовый лог |
| Backend | `backend/build.gradle` (корень → зеркало `backend/version.properties` для docker-сборки) | `/actuator/info` (`build-info`) |
| Frontend | `frontend/vite.config.ts` (`__APP_VERSION__`; корень → зеркало `frontend/version.properties`) | боковая панель |

- `versionCode` **выводится из SemVer**: `MAJOR*1_000_000 + MINOR*1_000 + PATCH` (5.26.0 → `5026000`).
- **Зеркала** нужны потому, что docker-контексты — `./backend` и `./frontend` (корень в них не
  попадает: `docker-compose.yml build.context`).
- **Guard-тесты** (CI): `BuildInfoContractTest`, `VersionSourceContractTest` (backend).
- **Релиз:** бамп → `CHANGELOG.md` → сборка → прогон на `RF8N90KMN9J` → загрузка APK в панель →
  выкатка → `git tag vX.Y.Z`. Полный регламент и обоснование — `memory-bank/adr-028-product-versioning.md`.

### 3.1. Весь стек (Docker)

```powershell
docker compose up -d --build                              # поднять всё
docker ps --format "{{.Names}} | {{.Status}}"             # статус
docker logs qmdm-backend --tail 200                       # логи backend
docker logs qmdm-mosquitto --tail 200                     # логи MQTT (с 2026-12-08 только stdout; файл-лог отключён)
docker compose up -d --build backend                      # пересобрать backend
```

### 3.1a. Боевой контур (прод) — развёртывание

> 🔁 **Прод-сервер переехал 2026-12-04 (проверено):** прежний контур списан; актуальный —
> **`qmdm@10.79.1.182`** (он же **`qmdm.qrity.kz`**, A-запись → `10.79.1.182`).
> Скрипты откатов **ниже** относятся к **прежнему** контуру — это исторические записи.

| Параметр | Значение |
|---|---|
| Сервер | **`qmdm@10.79.1.182`** (он же `qmdm.qrity.kz`), SSH-ключ `c:\qmdm\.ssh\id_ed25519` |
| Каталог | **`/home/qmdm/QMDM`** (compose-проект `qmdm`, 6 сервисов; Ubuntu, Docker, **Compose v5.8.1**) |
| Git (прод-контур) | каталог на сервере — **не** git-репозиторий: код копируется (scp/rsync/tar). Репозиторий живёт **локально** (`c:\qmdm`, ветка `main`, remote `origin`); см. §3.1b |
| Сборка | `build.network: host`; публикация — только **443** (HTTPS) |

> ✅ **SSH (проверено 2026-12-04):** `ssh -i c:\qmdm\.ssh\id_ed25519 qmdm@10.79.1.182` (то же по
> `qmdm.qrity.kz`). Пользователь `qmdm` (uid 1000, `/bin/bash`), группы: `sudo`, `lxd`, **`docker`** (добавлен 2026-12-04).
> 🔐 Приватный ключ — только локально (`c:\qmdm\.ssh\id_ed25519`, в `.gitignore`); содержимое не читать (§1.1 `04-security-mdm.md`).
> ✅ **`sudo` — БЕЗ пароля (включено владельцем 2026-12-04):** `/etc/sudoers.d/90-qmdm-nopasswd` (`0440 root:root`),
> `qmdm ALL=(ALL) NOPASSWD: ALL`; проверено — `sudo -n true` → OK, `sudo -n id` → `uid=0(root)`.
> ⚠️ Область — **все команды** (полный root без пароля): это **осознанное решение владельца**;
> на боевом хосте расширяет поверхность атаки. При отказе — `sudo rm /etc/sudoers.d/90-qmdm-nopasswd`.
> ✅ **`docker` / `docker compose` (CLI) — БЕЗ sudo** (пользователь в группе `docker`); `docker ps` работает.
> `docker-compose` (legacy) не установлен — только плагин `docker compose` (v5.8.1).
> ✅ **`docker compose` работает (проверено 2026-12-04):** `.env` = `root:qmdm 640` (читается `qmdm`), каталог
> `/home/qmdm/QMDM` принадлежит `qmdm:qmdm`; `cd /home/qmdm/QMDM && docker compose ps` показывает 6 сервисов,
> `docker compose config -q` → `RC=0`. Деплой (build/up) как `qmdm` — **без sudo и без пароля**.
> Ранее падало (`open …/.env: permission denied`: `.env` был `root:root 600`) — вылечено `chgrp qmdm`+`chmod 640`
> на `.env` и `chown qmdm:qmdm` на каталог.
> ⚠️ **Актуальный прод — только `qmdm@10.79.1.182:/home/qmdm/QMDM` (проверено 2026-12-11).**
> **Деплой делать только сюда**; перед запуском чужого скрипта сверять хост (признак — ниже).
> _(Прежний контур (до 2026-12-04) списан и не обслуживается; ссылки на него из правил/доков/`temp/*` вычищены.)_
> ⚠️ **Признак «не того» хоста:** там `docker` доступен **только через `sudo`**, и `sudo docker compose build`
> падает (`buildx bake`: `failed to execute bake: exit status 1`, `use_pty`) — на актуальном прод-контуре
> сборка идёт **как `qmdm`, без sudo** (пользователь в группе `docker`).
> ✅ **Порядок выкатки backend (отработан 2026-12-11, задача «уведомления Paho/EDL»):** бэкап
> `backend/Dockerfile` (+ затрагиваемых каталогов) → scp файлов в `/tmp/<slug>/` → `cd /home/qmdm/QMDM` →
> safety-тег текущего образа (`docker tag $(docker inspect qmdm-backend --format '{{.Image}}') qmdm-backend:pre_<slug>_<stamp>`)
> → `docker compose build backend` → `docker compose up -d --no-deps backend` → пост-проверка:
> `docker ps … grep qmdm-backend`, `docker exec qmdm-backend ls -l /app/licenses/`,
> `wget -qO- http://localhost:8080/actuator/health`, `/api/**` → **`401`**.
> Веб-контур `https://qmdm.qrity.kz:443` (порты 22/80/443 открыты; диск `/` — 57 %).
> ⚠️ **Потеря файловых томов при переезде (2026-12-04):** `qmdm_artifacts_data` и `qmdm_uploads_data` **пусты на обоих
> серверах** — артефакты (снимки/файлы) и загруженные APK (`/files/apk/*.apk`) **утрачены** (перенесены только БД и
> образы). Разбор и рекомендации — `activeContext.md` §0.0.119.
> ✅ **Data-каталоги переведены в папку проекта (2026-12-05).** `postgres_qmdm` был bind уже раньше; `uploads`,
> `artifacts`, `redis`, `rabbitmq` перенесены из именованных томов в bind-mountы `./uploads`, `./artifacts`,
> `./redis`, `./rabbitmq` (данные скопированы, права сохранены «по образцу» исходного `_data`). Теперь
> **бэкап/переезд = копирование каталога `QMDM/`** целиком. Неиспользуемые тома `qmdm_*_data` можно удалить
> (`docker volume rm qmdm_uploads_data qmdm_artifacts_data qmdm_redis_data qmdm_rabbitmq_data`). `docker-compose.yml`
> (репозиторий и сервер) приведены к одному виду; data-каталоги добавлены в `.gitignore` (с ведущим `/`).
> ⚠️ **Инцидент фронтенда при переезде (2026-12-05):** серверный `frontend/nginx.conf` был подменён **фрагментом**
> (без секции `events`), а `frontend/Dockerfile` не копировал `qmdm_routes.conf` → пересборка frontend давала
> crash-loop (`no "events" section`). Восстановлено из **репозитория** — на сервер скопированы `nginx.conf`,
> `qmdm_routes.conf`, `Dockerfile`, `docker-entrypoint.sh` (**источник истины — `frontend/` в репозитории**),
> frontend пересобран; панель отвечает `200`. Если после переезда правился nginx-конфиг на сервере — сверить с репозиторием.
> ✅ **`frontend/vite.config.ts` выкачен 2026-12-05** (`manualChunks`: maplibre/charts/query/react-vendor/icons/qrcode/date/axios);
> frontend пересобран. APK (`/files/apk/*.apk`) перезалиты владельцем и проверены: `https://qmdm.qrity.kz/files/apk/…` → **200**.

> 🗺️ **Картографический сервер `maps.qrity.kz` (`10.79.1.196`, hostname `osm`) — OSRM (map matching).**
> Развёрнут **2026-12-06**: движок привязки трека к дорогам вынесен на карт-сервер (он же отдаёт
> тайлы/геокодинг). Сервисы **`osrm-car` (порт 5001)** и **`osrm-foot` (порт 5002)** — MLD-датасеты
> Казахстана из `kazakhstan-260105.osm.pbf` (car 771 МБ / foot 1.1 ГБ), `--restart unless-stopped`,
> Docker на сервере `enabled`. **SSH: `root@10.79.1.196`** по ключу `c:\qmdm\.ssh\id_ed25519`
> (другие пользователи не авторизованы). **Интернета на сервере нет** — образ OSRM (254 МБ) перенесён
> `docker save` (на qmdm-сервере) → `docker load`, не `pull` (дайджест `e1929ae2…`).
> **Интеграция прод-контура:** на `qmdm@10.79.1.182` создан обратимый
> `/home/qmdm/QMDM/docker-compose.override.yml` с `QMDM_OSRM_CAR_URL=http://10.79.1.196:5001`,
> `QMDM_OSRM_FOOT_URL=http://10.79.1.196:5002`; привязка включена (`app_settings.map.matching.enabled=true`).
> Откат — удалить override и `docker compose up -d --no-deps backend`. Порядок пересборки датасета и
> команды — `/home/osm/osrm/README.md` на карт-сервере.

**Выкатка загрузки лицензии через панель (2026-12-07):** контур `/api/license` (новые `POST` multipart и `DELETE`,
ADR-011 п.8 пересмотрен). Прод `qmdm@10.79.1.182:/home/qmdm/QMDM`, docker **без sudo**, пересобраны backend+frontend,
`up -d --no-deps backend frontend`, backend `healthy`, Flyway v42. STAMP `20261207_132241`; откат —
`docker tag qmdm-backend:pre_lic_20261207_132241 qmdm-backend:latest` (+`qmdm-frontend` аналогично) →
`docker compose up -d --no-deps backend frontend`. Бэкап файлов `/home/qmdm/licdeploy_backup_20261207_132241`
(`LicenseStatusCard.tsx` в файловый бэкап не попал — восстанавливать из тега образа). Скрипты — `temp/licdeploy/`
(`stage.py`-эквивалент в PowerShell + `apply.sh`). Проверено: md5 = манифест; `source=FILE, outcome=OK` в логах.

**Выкатка kill-switch TOTP (V46) и прогон на устройстве (2026-12-11):** прод `qmdm@10.79.1.182:/home/qmdm/QMDM`,
docker **без sudo**, STAMP `20261211_173022`; бэкап файлов `/home/qmdm/totpdeploy_backup_20261211_173022/`,
⚠️ **`docker-compose.yml` на проде НЕ перезаписывать целиком** (инцидент 2026-12-11): в контурной версии есть
строки, которых нет в репозитории — `QMDM_LICENSE_FILE`, `QMDM_LICENSE_PUBLIC_KEY` (Ed25519-PEM), `QMDM_LICENSE_ENFORCEMENT`
и монтирование `./license.json:/app/license/license.json:ro`. Их потеря дала `License loaded: … outcome=MALFORMED`
(«публичный ключ лицензирования не настроен») → `state=INVALID`, панель read-only. Восстановление — из файлового
бэкапа выкатки (`docker-compose.yml` в архиве `files_before.tar.gz`) + правка **только** нужных строк (или `awk`-вставка),
затем `docker compose up -d --no-deps --force-recreate <service>` (обычный `up -d` изменение только `.env` **не** видит!).
**Проверка после выкатки:** `License public key loaded (Ed25519)` и `License loaded: source=PANEL, outcome=OK`, `blocking=false`.

**Чистка диска прода (2026-12-11, регламент):** диск 22 ГБ; частые пересборки оставляют много мусора — после серии выкаток было занято 19 ГБ (90 %), свободно 2.1 ГБ.
Порядок (даёт ~10 ГБ): `docker builder prune -af` (build cache — самый крупный вклад, было 8.15 ГБ);
удаление safety-тегов `pre_*` **кроме последней пары** (`docker image ls --format '{{.Repository}}:{{.Tag}}' | grep '^qmdm-.*:pre_' | grep -v pre_pantotp_<последний> | xargs -r docker image rm -f`);
`docker image prune -f` (dangling); удаление **старых** файловых бэкапов выкаток в `/home/qmdm` (`*_backup_*`/`*_bak_*`, держать только последний — в нём лежит контурный `docker-compose.yml`);
удаление `docker_images_backup.tar.gz` (873 МБ, дубликат образов) и `docker-compose.broken_*.yml`.
**Не удалять:** `postgres_qmdm/`, `uploads/`, `artifacts/`, `redis/`, `rabbitmq/` (данные контура), `.env`, `license.json`, `.totp_enc_key`, `QMDM/` целиком.
После чистки: занято **9.3 ГБ (46 %)**, свободно 12 ГБ ✔; остаётся «reclaimable» ≈ 4 ГБ (образы неработающего профиля `monitoring` + сохранённая пара `pre_*`) — при необходимости `docker image prune -a` (уберёт и страховочные теги).
safety-теги `qmdm-backend:pre_totp_20261211_173022` / `qmdm-frontend:pre_totp_20261211_173022`;
сборка на сервере (`docker compose build backend frontend` — быстро, ОЗУ 16 ГБ), затем
`up -d --no-deps backend frontend`. Проверки: **Flyway 45 → 46**, backend `Up (healthy)`, панель `200`,
анонимный `/api/**` → `401`, контур устройства отдаёт `adminTotpAllowed` (при `false` — `"adminTotpAllowed":false`).
Откат: `docker tag qmdm-backend:pre_totp_20261211_173022 qmdm-backend:latest` (+ frontend) → `up -d --no-deps`.
**Доступ к БД прода (только для диагностики/проверок):** роль = значение `POSTGRES_USER` контейнера
(не секрет), вход по unix-socket без пароля: `docker exec qmdm-postgres psql -U <role> -d qmdm -tAf /tmp/q.sql`
(пароль в БД-контейнер не читаем — правило §4 `04-security-mdm.md`). Устройство-пилот `test3`
(`SM-A315F`, ключ `RF8N90KMN9J`), конфигурация `test_geozone`.


> 📜 **Прежний контур (до 2026-12-04, исторические записи):** списан (прежний прод),
> каталог прежнего прода (Compose v5.1.0), Docker — только через `sudo`.
> Выкатки SSE (§0.0.42), env-централизация и удаление `POST /api/auth/register` (§0.0.43) — 2026-11-15.

**Откат фикса `register` (2026-11-15):**

```bash
cd /home/qmdm/QMDM
STAMP=<префикс из /home/qmdm/register_fix_backup_*>
sudo docker tag qmdm-backend:pre_registerfix_$STAMP qmdm-backend:latest
sudo docker compose up -d --no-deps backend
# файловый откат (3 файла + RegisterRequest.java):
cp -rp /home/qmdm/register_fix_backup_$STAMP/. .
sudo docker compose up -d --no-deps backend
```

> ⚠️ `application.yml` **вшит в образ** при сборке — правка yml требует пересборки
> (`buildx bake`), простой рестарт контейнера не подхватывает изменения.

**Управление пользователями панели (2026-11-15):** контур `/api/admin/users` (только ADMIN).
Локальная проверка — `.\gradlew.bat test` (**161 тест**) + `npx tsc --noEmit` + `npx eslint .`
+ `npm run build`. ✅ **Выкачено на прод 2026-11-15** (§0.0.46): пересобраны backend и frontend,
бэкап `/home/qmdm/user_manage_backup_20261115_123258`, откат — тег `qmdm-*:pre_usermgmt_*`.

**Откат выкатки пользователей панели (2026-11-15):**

```bash
cd /home/qmdm/QMDM
sudo docker tag qmdm-backend:pre_usermgmt_20261115_123258  qmdm-backend:latest
sudo docker tag qmdm-frontend:pre_usermgmt_20261115_123258 qmdm-frontend:latest
# файловый откат + удаление НОВЫХ файлов контура:
bash /tmp/userdeploy/rollback.sh 20261115_123258
```

**Откат исправления кодов ответов (2026-11-15):**

```bash
cd /home/qmdm/QMDM
sudo docker tag qmdm-backend:pre_gexh_20261115_141326 qmdm-backend:latest
cp -p /home/qmdm/gexh_fix_backup_20261115_141326/backend/src/main/java/com/qmdm/exception/GlobalExceptionHandler.java \
      backend/src/main/java/com/qmdm/exception/GlobalExceptionHandler.java
sudo docker compose up -d --no-deps backend
```



```bash
cd /home/qmdm/QMDM
STAMP=<префикс из /home/qmdm/dash_fix_backup_*>
sudo docker tag qmdm-frontend:pre_dashfix_$STAMP qmdm-frontend:latest
sudo docker compose up -d --no-deps frontend
# файловый откат (2 файла):
cp -rp /home/qmdm/dash_fix_backup_$STAMP/frontend/. frontend/
sudo docker compose up -d --no-deps frontend
```


**Откат выкладки SSE (2026-11-15):**

```bash
cd /home/qmdm/QMDM
sudo docker tag qmdm-backend:predeploy_20261115_071430  qmdm-backend:latest
sudo docker tag qmdm-frontend:predeploy_20261115_071430 qmdm-frontend:latest
sudo docker compose up -d --no-deps backend frontend
# файловый откат (18 исходников + yml + nginx.conf):
cp -rp /home/qmdm/deploy_backup_20261115_071430/. .
sudo docker compose up -d --no-deps backend frontend
```

> ⚠️ **Общий сервер:** в одном compose с qmdm также `qurity.kz` и `crm.qurity.kz` (helpdesk).
> `docker-compose.yml` целиком не перезаписывать; `application.yml` прода содержит inline
> секреты — переносить только нужные секции.

> ⚠️ **Compose v5.1.0 + `build.network: host`:** обычный `docker compose build` **падает** с
> требованием `--allow=network.host` (а у `compose build` такого флага нет). Собирать через `buildx bake`:

```bash
cd /home/qmdm/QMDM
sudo docker compose build --print backend frontend > /tmp/qmdm_bake.json
sudo docker buildx bake --allow=network.host -f /tmp/qmdm_bake.json backend frontend
sudo docker compose up -d --no-deps backend frontend        # Flyway применит миграции
```

**Откат выкатки P0-аудита (2026-11-16):**

```bash
bash /tmp/p0deploy/rollback.sh 20261116_142342
```

**Эталонная выкатка Спринта B (2026-11-17, `temp/b3deploy/`) — самая крупная и полная:**
125 файлов (36 изменённых + 86 новых + инфраструктура), миграции V25–V28, без простоя.

| Шаг | Файл | Что делает |
|---|---|---|
| 1. Свежий прод-манифест | `mk_prodscan.py` → `prodscan.sh` | Снимает md5 каждого прод-файла **дважды**: RAW (как есть) и NORM (после `tr -d '\r'`). Критично: на проде часть файлов с CRLF, часть LF — сравнение только по RAW давало ложные «изменения» |
| 2. Drift-анализ | `drift.py`, `drift2.py` | Классифицирует SAME / CHANGED / NO_PROD / GONE_PROD. Отдельно выделяет применённые миграции (перезаписывать нельзя) |
| 3. Список к выкатке | `drift_list.py` | Печатает CHANGED+NO_PROD, исключая применённые миграции и FORBIDDEN-файлы |
| 4. Staging (LF) | `stage.py` | Копирует с нормализацией CRLF→LF, считает md5 по нормализованному тексту → `manifest.txt` |
| 5. Предполётная проверка | `preflight.sh` | Синтаксис bash/python, отсутствие CRLF, наличие python3-yaml, присутствие ключевых файлов и **отсутствие запрещённых** |
| 6. Загрузка | `upload.py` | tar.gz по ssh stdin → `/tmp/b3deploy`, `sed -i 's/\r$//'` для скриптов |
| 7. Выкатка | `apply.sh` | бэкап → запись → md5-сверка → safety-теги → **патч конфигов** → `yaml.safe_load` → `compose config -q` → `buildx bake` → `up -d --no-deps` → health |
| 8. Точечные патчи | `patch_prod.py` | `application.yml` (+`signature-exempt-paths`/`spring.mail`/`management.info`/`qmdm.artifacts`), `docker-compose.yml` (+env оповещений, +volume), `nginx.conf` (+location upload) — **идемпотентно**, бэкап рядом |
| 9. Откат | `rollback.sh` + `clean_new.py` | Восстановление файлов, удаление новых, возврат образов по `pre_b3_<STAMP>` |

> ⚠️ **Три инфраструктурных файла прода НЕ перезаписываются никогда:**
> `docker-compose.yml`, `frontend/nginx.conf`, `backend/.../application.yml`.
> Причина: хост обслуживает **три домена** — `qmdm.qrity.kz`, `qurity.kz`,
> `crm.qrity.kz` (helpdesk), а nginx — единый edge с SSL и letsencrypt. Локальные
> версии одно-доменные; перезапись уронила бы соседние сайты. Для них — только
> `patch_prod.py`. Проверка после выкатки: `qurity-web`, `quirty-helpdesk-*` должны
> остаться `Up <те же сутки>`.

> ⚠️ **Применённые миграции (V1–V24 на 2026-11-17) не трогать:** Flyway хранит checksum
> от исходных байтов. Даже «идентичный по смыслу» файл с другими переводами строк ломает
> `validateOnMigrate` и старт приложения.

> ⚠️ **Опциональные каналы не должны ронять health.** Добавление `spring.mail.host` (даже
> пустого) создаёт `JavaMailSender` → `MailHealthIndicator` → при недоступном SMTP
> `/actuator/health` = 503. E-mail-канал опционален, поэтому
> `management.health.mail.enabled: false` (и `MANAGEMENT_HEALTH_MAIL_ENABLED` в compose —
> чтобы фикс действовал без пересборки). Проверено на выкатке Спринта B: дефект найден
> и устранён.

**Эталонная выкатка P0-аудита (2026-11-16, `temp/p0deploy/`):** скрипты `stage.py`
(LF-нормализация + md5-манифест) → `driftcheck.py` (prod vs staged) → `upload.py`
(tar.gz по ssh stdin; скриптам делается `sed -i 's/\r$//'`) → `apply.sh` (бэкап → запись →
`md5sum -c` → safety-теги → `buildx bake` → `up -d --no-deps` → health) → `verify.sh` /
`check2.sh` / `final.sh` (read-only) → `manifest_prod.sh` (обновление прод-манифеста, чтобы
дрейф не копился). Особенность: `/api/**` через `http://localhost:80` отдаёт **301** на https —
проверять коды нужно по `https://localhost` (`curl -sk`).

Порядок безопасной выкладки: бэкап файлов → откатные теги образов
(`docker tag qmdm-backend:latest qmdm-backend:predeploy_<stamp>`) → перенос файлов с
**LF-нормализацией** → сборка → `up -d --no-deps` → проверка health/миграций. Полный
разбор — `activeContext.md` §0.0.38. Диск прода ~86% занят — контролировать.

### 3.1b. Git-репозиторий (локально) — правила гигиены

| Параметр | Значение |
|---|---|
| Расположение | `c:\qmdm` — **локальный** git-репозиторий (не на прод-сервере), ветка `main`, remote `origin` |
| Окружение | Windows, **CRLF**: `core.autocrlf = true`; файла `.gitattributes` **нет** — при `git add` git предупреждает «LF will be replaced by CRLF» (это нормально, не ошибка) |
| Секреты | `.env`, `*.env`, `mosquitto/config/passwd*`, `local.properties`, `*.jks`, `*.keystore`, `*.pem`, `device.csv`, **`.ssh/`** — обязаны быть в `.gitignore` |

**Обязательные правила (проверено 2026-11-17, см. `activeContext.md` §0.0.62):**

1. **Широкие шаблоны секретов ловят код.** `*token*` скрывал от git рабочие исходники
   (`ArtifactUploadTokenService.java` и тест) — заменён на явный список носителей токенов
   (`*.token`, `token.json`, …) с комментарием в `.gitignore`. При добавлении шаблона
   секрета — **проверять, что он не матчит `*.java`/`*.ts`** под `src/`.
2. **Никогда `git add -A` без проверки.** Порядок: `git add -A --dry-run` →
   `git diff --cached --name-only` → убедиться, что нет `.ssh`, `.env`, `passwd`,
   `local.properties`, `node_modules`, `build/`, `.claude/`.
3. **`.claude/` игнорируется.** `.claude/skills/modern-web-guidance` — junction на
   `.agents/skills/modern-web-guidance`; источник истины — **`.agents/skills/**`**.
4. **Секреты в истории.** При обнаружении секрета в истории — сообщить владельцу, не
   удалять самому (`04-security-mdm.md` §9). Теневые ссылки Cline
   (`refs/cline/checkpoints/**`) **могут** содержать снимки untracked-файлов и не являются
   ветками проекта.
5. **Прод — не репозиторий.** Код на `10.79.1.182` копируется (scp/rsync/tar, §3.1a);
   `git push` прод не обновляет.

```powershell
# Проверка перед коммитом (Windows PowerShell)
git add -A --dry-run                                  # что попадёт
git diff --cached --name-only                         # ревизия списка глазами
git check-ignore -v .ssh/id_ed25519 .env              # должны подтвердиться как ignored
git status --porcelain                                # ожидаем пусто после коммита
```


### 3.2. Backend (локально)

```powershell
Set-Location 'c:\qmdm\backend'
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\gradlew.bat compileJava --console=plain        # компиляция
.\gradlew.bat test                               # тесты (JUnit 5 + Mockito)
.\gradlew.bat test --tests 'com.qmdm.security.*' # только подпись HMAC
.\gradlew.bat bootJar                            # сборка qmdm-backend.jar
```

**Тесты (161 шт., `src/test/java`)** — не требуют БД/брокеров (чистая логика на Mockito):

| Класс | Тестов | Область |
|---|---|---|
| `security/HmacSignatureValidatorTest` | 8 | каноническая строка, HMAC-SHA256, подделка подписи, `null`≡`""` тело |
| `security/HmacSignatureFilterTest` | 8 | режимы 401/200, replay, exempt-пути |
| `security/EventTicketAuthenticationFilterTest` | 7 | тикет SSE: только `/api/events/stream`, одноразовость, анонимность, приоритет `Authorization` |
| `service/ConfigurationServiceMainAppTest` | 9 | `sanitizeMainApp` (недоверенный ввод, границы 255) |
| `service/DeviceServicePushMappingTest` | 11 | маппинг команд (`RESET_PASSWORD`, `WIPE_DEVICE`, …), экранирование payload |
| `service/DeviceServiceLockMessageTest` | 5 | `sanitizeLockMessage` |
| `service/LocationServiceTest` | 7 | приём точек: валидация координат/времени, лимит пачки, `403` для неизвестного устройства |
| `service/AppSettingsServiceTest` | 8 | настройки карты: дефолт — внешний OSM, устойчивость к битым значениям, запрет не-HTTP схем |
| `service/UserServiceTest` | 15 | инварианты учётных записей панели (нельзя удалить себя/последнего ADMIN) |
| `service/AuditServiceTest` | 9 | аудит: поля записи, логин/IP из контекста, **сбой не пробрасывается**, лимиты `search`/`export` |
| `service/ReportServiceTest` | 7 | отчёты: BOM/разделитель, лимит `MAX_ROWS`, фильтр периода, лимит для логов |
| `service/compliance/ComplianceEvaluatorTest` | 13 | compliance: 7 кодов нарушений, границы (заряд/устаревание), пустая политика = `null` |
| `job/DeviceLogRetentionJobTest` | 8 | ретеншен `device_log`: окно, дефолт 30 дней, аудит только при удалении |
| `dto/report/CsvReportTest` | 5 | CSV: BOM/CRLF/экранирование кавычек, нейтрализация формул Excel (`=`,`+`,`-`,`@`) |
| `exception/GlobalExceptionHandlerTest` | 5 | `ResponseStatusException` сохраняет свой код (404/409/403, не 400) |
| `mapper/ConfigurationMappersTest` | 6 | мапперы панели: переименования, дефолты, вычисляемые поля |
| `mapper/DeviceMappersTest` | 9 | мапперы контура устройства: `ServerConfig` (нормализация Boolean), дочерние, `CommandRequest` |
| `event/DomainEventTest` | 5 | событие-«сигнал»: видимость по authority, неизменяемость meta |
| `event/EventStreamServiceTest` | 6 | SSE fan-out: подписка, фильтрация, heartbeat, лимит соединений |
| `event/EventTicketServiceTest` | 5 | одноразовые тикеты: TTL, одноразовость, `SecureRandom` |
| `contract/ApiSurfaceSnapshotTest` | 1 | **Contract Guard:** форма REST API = снимок `backend/api/api-surface.txt` (82 маршрута) |
| `contract/BuildInfoContractTest` | 3 | **B5′.4:** `build-info.properties` в classpath, версия = `version` из `build.gradle`, нет секретных ключей |

**Проверка SSE вручную** (после `docker compose up -d --build backend`):

```powershell
# 1) получить JWT (подставить свои креды)
$login = Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/auth/login' `
  -ContentType 'application/json' -Body '{"username":"admin","password":"<пароль>"}'
$h = @{ Authorization = "Bearer $($login.token)" }

# 2) получить одноразовый тикет и открыть поток (события пойдут по мере изменений)
$t = (Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/events/ticket' -Headers $h).ticket
curl.exe -N "http://localhost:8080/api/events/stream?ticket=$t"
# ожидаемо: event: ready + далее event: domain-event при изменениях
```

**CI:** `.github/workflows/ci.yml` (GitHub Actions):

- `backend` — `compileJava` → `test` → `bootJar` → upload test-report.
- `frontend` — `npm ci` → `typecheck:all` (`tsconfig.app.json` + `tsconfig.node.json`) → `lint` (**блокирующий**) → `build`.
- `android` — `:lib:assembleRelease` (публикуемая AAR — **отдельный шаг**, т.к. `:app` от неё не зависит)
  → `:app:assembleMasterRelease` (compileJava + **lintVital** + APK) → **полный `:app:lintMasterRelease`
  блокирующий** (`lint { baseline; abortOnError true }`; остаток долга — в `app/lint-baseline.xml`).
  > Техдолг №18 закрыт 2026-11-13: 92 → **31 error** (исправлено в коде); в baseline —
  > 24 `MissingTranslation` (i18n) + 7 `Range` в vendor-коде Paho. См. `activeContext.md` §0.0.36.

Секреты в CI не используются.

### 3.3. Android-клиент

```powershell
Set-Location 'c:\qmdm\qurity-mdm-android'
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'

.\gradlew.bat :app:compileMasterReleaseJavaWithJavac   # быстрая проверка компиляции
.\gradlew.bat :app:testMasterReleaseUnitTest           # unit-тесты (JVM)
.\gradlew.bat :app:assembleMasterRelease               # сборка APK
# Результат: app\build\outputs\apk\master\release\
```
**Проверка R8-минификации** (R8 включён 2026-11-18, оптимизации — техдолг №31 закрыт;
порядок — `.clinerules/01-android-client.md` §1.4):

```powershell
Set-Location 'c:\qmdm\qurity-mdm-android'
.\gradlew.bat :app:assembleMasterRelease     # R8: minify + shrinkResources + optimize
.\gradlew.bat :app:testMasterReleaseUnitTest # 30 unit-тестов
.\gradlew.bat :app:lintMasterRelease         # lint (обязателен при оптимизациях)
.\gradlew.bat :lib:assembleRelease           # AAR (проверка: proguard.txt внутри)

# 1) все компоненты манифеста обязаны быть в mapping.txt как "<class> -> <class>"
#    (кроме activity-alias — это запись манифеста, а не класс)
# 2) оптимизации включены: активного -dontoptimize быть не должно
#    (искать регуляркой ^\s*-dontoptimize — в файле есть КОММЕНТАРИЙ с этим словом!)
Select-String app\build\outputs\mapping\masterRelease\configuration.txt -Pattern '^\s*-dontoptimize'
Select-String app\build\outputs\mapping\masterRelease\configuration.txt -Pattern 'optimizationpasses|allowaccessmodification'
# 3) размер APK и число dex (факт после включения: 4.44 MB, 1 dex)
Get-ChildItem app\build\outputs\apk\master\release\*.apk |
    ForEach-Object { $_.Name + '  ' + [math]::Round($_.Length/1MB,2) + ' MB' }
```

> ⚠️ При **изменении** keep-правил или файла правил обязателен прогон на одном пилотном
> устройстве: автотестов на клиентскую логику немного (**30 unit**), а дефекты вида
> «R8 вырезал рефлексивный класс», «R8 full mode снял generic-подпись `Call<T>`» или
> «оптимизация сломала reflection к `SystemProperties`» видны **только** на живом
> устройстве. См. §1.4.2 и разбор §1.4.5 («е» — оптимизации, «ж» — AIDL).

**Артефакты R8** — в `app\build\outputs\mapping\masterRelease\`: `mapping.txt`
(соответствия `оригинал -> обфусцированное имя`, нужен для `retrace` стектрейсов с киосков),
`usage.txt` (что R8 удалил), `configuration.txt` (объединённые правила, включая
consumer-правила библиотек; **здесь же проверяется, что оптимизации включены** —
нет активного `-dontoptimize`, есть `-optimizationpasses 5`/`-allowaccessmodification`).
Отдельного `resources.txt` AGP при `shrinkResources` в этот каталог не кладёт.
`mapping.txt` обязан храниться рядом с релизом; CI кладёт его
артефактом на 90 дней (парка нет, но стектрейсы с устройства придётся разбирать).

> **Замечание по оптимизациям (техдолг №31, закрыт):** включённый R8 может **заинлайнить**
> наши небольшие утилитные классы — они исчезают из `mapping.txt` как отдельные классы
> (пример: `PluginApiAccessPolicy -> R8$$REMOVED$$CLASS$$1077`). Это **нормальный** результат
> оптимизации, а не ошибка конфигурации: использовать `mapping.txt` как «список классов проекта»
> нельзя.



Установка Device Owner / отладка:

```powershell
adb shell dpm set-device-owner kz.qurity.mdm.launcher/.AdminReceiver
```

**Обязательный шаг развёртывания — выдача `WRITE_SECURE_SETTINGS`** (один раз на устройство):

```powershell
adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS
# проверка: adb shell dumpsys package kz.qurity.mdm.launcher | findstr WRITE_SECURE_SETTINGS
#   -> android.permission.WRITE_SECURE_SETTINGS: granted=true
```

Зачем: без разрешения приложение **не может** включить свой accessibility-сервис, а без
сервиса не работает команда «снимок экрана» (`AccessibilityService.takeScreenshot()`,
нужен API ≥ 30). Сервис после выдачи включается **сам** (`AccessibilityServiceHelper`,
`activeContext.md` §0.0.60) — вручную ничего включать не нужно.

Проверенные факты (2026-11-17, Samsung SM-A315F, `ro.build.type=user`):
- `WRITE_SECURE_SETTINGS` (`protectionLevel=signature|privileged|development`) **выдаётся**
  через `pm grant` на production user-build;
- разрешение **переживает обновление APK** (`adb install -r`) → выдача нужна один раз;
- признаки работоспособного сервиса:
  `adb shell dumpsys accessibility | findstr /C:"capabilities"` → `isDefault=true`,
  `capabilities=129` (128 = `CAN_TAKE_SCREENSHOT`, 1 = `CAN_RETRIEVE_WINDOW_CONTENT`).
  **Актуальное состояние после G10.0 (2026-11-19):** `dumpsys accessibility` →
  `capabilities=161` (было `129`; **разница `+32` = `CAN_PERFORM_GESTURES`**),
  `canTakeScreenshot=true`, `canPerformGestures=true`, `canRetrieveWindowContent=true`.
  Проверять факт применения атрибутов **по `dumpsys`**, а не по XML.

**Замеры G10.0 на `RF8N90KMN9J` (2026-11-19, API 31, 1080×2400) — исходные данные для сессии:**

| Метрика | Значение |
|---|---|
| `takeScreenshot` 480p → JPEG q60 | **113–153 мс**, кадр **24.8–36.5 КБ** |
| FPS (цикл) | **6.5–8.8**, но платформа ограничивает: 300 мс → 10/10, без паузы → 1/10 |
| Трафик при 3 fps | **≈ 0.6–0.9 Мбит/с** |
| `dispatchGesture` без атрибута | `true`, но callback НЕ пришёл → **жест не выполнен** |
| `dispatchGesture` с атрибутом | `completed=true` → жест выполнен |
| Узлы чужого приложения при `packageNames`-фильтре | **доступны** (`com.android.settings`) |

> Полные данные и разбор — `memory-bank/adr-004-remote-control-transport.md` §«Спайк G10.0».

**Замеры БОЕВОГО прогона G10 (2026-11-20, `RF8N90KMN9J` = `test3`, прод `qmdm.qrity.kz`) —
цифры, которые следует использовать как рабочие, а не спайковые:**

| Метрика | Спайк (план) | Боевой прогон G10.4 | **После №38 (этот прогон)** |
|---|---|---|---|
| Размер кадра | 24.8–36.5 КБ (480p **ландшафт**) | ~101 КБ (портретный 854×1850) | **36.3 КБ (384×854)** |
| Фактический fps | ориентир 3 | 1.97 | **2.39** |
| Интервал кадров | 300 мс (лимит платформы) | avg **528** мс (min 54 / max 1053) | avg **456** мс (max 500) |
| Трафик | 0.6–0.9 Мбит/с | **1.65 Мбит/с** | **0.71 Мбит/с** |
| Кадров за окно | — | 24 / 12.16 с | 12 / 5.0 с |

**Разбор расхождений.** `max-width` ограничивал **только ширину** ⇒ портретный экран давал в
~3.9 раза больше пикселей; стоимость `takeScreenshot+encode+send` добавляется **до** паузы
`frameIntervalMs()`. **Исправлено (техдолг №38 ЗАКРЫТ И ПРОВЕРЕН 2026-11-20):** ограничение кадра
перенесено на **длинную** сторону (`maxLongSide`, ключ `remote.session.max.long.side`,
миграция **V30** — применена на проде, `30|30|t`); прогон `RF8N90KMN9J` дал кадр
**384×854** (длинная сторона ровно 854 вместо 1850), **36.3 КБ**, **2.39 fps**, **0.71 Мбит/с**.
Второй дефект прогона — **техдолг №37 (закрыт и проверен)**: `framesSent` при остановке сессии
с панели заполняет серверный счётчик (`RemoteSessionRegistry`, `LongAdder`) — прогон дал
`framesSent=18` (было `NULL`).
Полный разбор — `adr-004` §«G10.4-бис», `activeContext.md` §0.0.78.
Инструменты: `temp/g10deploy/verify_3738.py` (SOF-маркеры + `framesSent`),
`temp/g10deploy/measure_prod.py`.

> **Важно про `wss` на проде (иначе не заработает):** `REQUIRE_SIGNATURE=true` +
> дефолтный лимит Tomcat 8 КБ рвали сессию. Обязательны: исключение `Upgrade: websocket`
> из HMAC-проверки и `ServletServerContainerFactoryBean` (2 МБ binary / 64 КБ text).

### 3.3a. Политики безопасности (G9, 2026-11-22)
**Что добавлено.** CA-сертификаты (из панели), шифрование/парольная политика, VPN
(always-on/lockdown). Миграция **V32**, контракты — `.clinerules/03-api-contracts.md` §4.11,
разбор решений — `memory-bank/adr-005-security-policies.md`.

| Что | Где |
|---|---|
| Реестр публичных CA | `managed_certificates` + `configuration_certificates` (M2M) |
| Панель | `/api/certificates` (C1–C4; POST/DELETE — только `ROLE_ADMIN`), страница `/admin/certificates` |
| Устройство (раздача CA) | `ServerConfig.caCertificates[]` (PEM + sha256) |
| Устройство (отчёт) | `POST /rest/devicesecurity/public/{number}` (R21) |
| Клиент | `helper/SecurityPolicyManager` (из `ConfigUpdater.updatePolicies()`) |

**Инварианты (обязательны к соблюдению):**

1. **Только публичные CA.** Содержимое с `PRIVATE KEY` отвергается сервером (400). Приватные
   ключи и пароли VPN через панель **не передаются никогда** (`04-security-mdm.md` §1, §4).
2. **Хеш сертификата — от нормализованной PEM-строки** (не DER): устройство получает PEM и
   сверяет тот же SHA-256 перед `installCaCert`. Несовпадение → сертификат **не** устанавливается.
3. **`requireEncryption` — требование, а не «включение».** На FBE (Android 7+)
   `setStorageEncryption` — no-op; статус приходит отчётом и проверяется compliance.
4. **VPN lockdown — только при установленном VPN-пакете** (`isPackageInstalled`), иначе трафик
   блокируется без VPN и устройство теряет связь. В UI — предупреждение + подтверждение (§3).
5. **API-guard'ы при `minSdk 16`:** `installCaCert` ≥ 21, `setAlwaysOnVpnPackage` ≥ 24 —
   управляемая деградация с записью в лог, без падения.


**Важно про `adb` в этой среде (проверено 2026-11-19):** `adb` **не в `PATH`**.
Полный путь (он же в `local.properties` → `sdk.dir`):

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"   # C:\Users\<user>\AppData\Local\Android\Sdk\platform-tools\adb.exe
& $adb devices -l
```

**Две «грабли» работы с `adb` в этом окружении:**
1. **Первый запуск `adb` (старт демона) не возвращает управление** в терминал Cline —
   команда выглядит «зависшей». Обход: запускать через `Start-Process ... -RedirectStandardOutput`.
2. **Пустой `adb devices` ≠ сломанный стенд** — это значит «устройство не подключено».
   Сначала проверить `& $adb devices -l`, и только потом строить планы по прогону.
### 3.3b. Ретеншен (ротация) телеметрии и журналов — 2026-11-22

**Единый раздел «Хранение данных»** в панели (`/api/settings/retention`, S7/S8) управляет
сроками ротации. Значения — в `app_settings` (миграция **V33**), применяются ежедневными
джобами без пересборки/перезапуска. Полный контракт — `.clinerules/03-api-contracts.md` §4.8b.

| Джоб (`job/`) | UTC | Источник срока | Таблица |
|---|---|---|---|
| `DetailedInfoRetentionJob` | 03:30 | per-config `detailed_info_retention_days` (приоритет) + `retention.detailed.info.days` (по умолчанию) | `device_detailed_info` |
| `LocationRetentionJob` | 04:00 | `retention.location.days` | `device_locations` |
| `DeviceLogRetentionJob` | 04:30 | per-config `log_retention_days` (приоритет) + `retention.device.log.days` | `device_log` |
| `AlertRetentionJob` | 05:00 | `alerts.retention.days` | `alerts` |
| `ArtifactRetentionJob` | 05:30 | `artifacts.retention.days` + `listing-retention-days` | `device_artifacts`, `device_file_listings` |
| `RemoteSessionWatchdogJob` | 15с / 05:45 | `remote.session.retention.days` | добивание TTL + `remote_sessions` |
| `AuditLogRetentionJob` (**новый**) | 05:50 | `retention.audit.log.days` (365) | `audit_log` |
| `PushHistoryRetentionJob` (**новый**) | 05:55 | `retention.push.history.days` (90) | `push_history` |

**Инварианты (обязательны к сохранению):**

1. **`0` = «не удалять автоматически»** (безопасный дефолт: лучше не удалить, чем удалить лишнее).
2. **Тип cutoff = тип колонки:** `OffsetDateTime` (UTC-офсет) для `TIMESTAMPTZ` (`audit_log.created_at`,
   `device_locations.received_at`); `LocalDateTime` («стенка») для `TIMESTAMP` (`push_history.created_at`,
   `device_log.received_at`, `device_detailed_info.ts`). Иначе сравнение сдвинется на разницу зон.
3. **Аудит удаления** — `scope=retention`, только при фактическом удалении; содержимого нет.
   **Факт самоочистки `audit_log` пишется одной системной записью** (`username=system`,
   `action=DELETE`, `entityType=AUDIT_LOG`) — журнал «очистка журнала» остаётся видимым.
4. **Устройства без конфигурации** теперь тоже чистятся — по глобальным ключам `retention.*`
   (закрыт пробел «нет конфигурации → нет политики»).
5. **Uploads** (`/app/uploads`) отдельного срока **не имеют** — файл версии удаляется каскадом
   с версией/приложением, **только если URL не используется другой версией** (`existsByUrl`).
6. **Ротация Docker-логов обязательна:** в `docker-compose.yml` — `logging: json-file`,
   `max-size: 10m`, `max-file: 5` (якорь `x-logging`). Без лимита json-file растёт до заполнения диска.
   **Статус на проде (2026-11-23): применено** — 6 qmdm-сервисов имеют `max-size=10m max-file=5`.
   ⚠️ Прод-`docker-compose.yml` **отличается** от репозитория (обслуживает 3 домена) — править
   **точечно на сервере**, пересоздавать только qmdm-сервисы (`up -d --no-build --no-deps <svc>`).

### 3.3c. Мониторинг: метрики Prometheus + Grafana (G7) — 2026-11-23

**Где метрики.** Backend экспонирует `/actuator/prometheus` (`micrometer-registry-prometheus`).
Дополнительно к стандартным JVM/HTTP/DB-метрикам есть **бизнес-метрики** (дашборд про «парк
устройств» без них был бы пустым):

| Источник | Метрики |
|---|---|
| `config/MdmMetrics` (счётчики, low-cardinality) | `qmdm_enrollments_total`, `qmdm_commands_sent_total{type}`, `qmdm_commands_status_total{status}`, `qmdm_push_sent_total{messageType}`, `qmdm_telemetry_logs_total`, `qmdm_telemetry_locations_total`, `qmdm_telemetry_detailed_info_total`, `qmdm_artifacts_declared_total{kind}`, `qmdm_artifacts_status_total{status}`, `qmdm_remote_sessions_requested_total`, `qmdm_remote_sessions_closed_total{reason}` |
| `job/MetricsGaugeJob` (gauge, раз в минуту) | `qmdm_devices_total{status}`, `qmdm_devices_online`, `qmdm_telemetry_table_bytes{table}`, `qmdm_remote_sessions_active` |

> **Кардинальность — инвариант:** в метки идут только низкокардинальные значения (тип, статус,
> вид). Идентификаторы устройств/приложений в метки **не попадают**, иначе число временных
> рядов растёт вместе с парком. Секретов в метриках нет (`04-security-mdm.md` §7).

> **`qmdm_telemetry_table_bytes`** — единственная метрика, по которой видно **работу ретеншена**
> (§3.3b): рост днём и ночное падение после джобов. Без неё «ротация включена, но не работает»
> осталось бы незамеченным до заполнения диска.

**Доступ — HTTP Basic, техническая роль MONITORING (не роль панели).** Эндпоинт защищён
отдельной `SecurityFilterChain` (`@Order(1)`, `securityMatcher("/actuator/prometheus")`) +
`security/MetricsAccessFilter`:

1. **Без JWT панели.** Prometheus не умеет токен панели, а учётная запись мониторинга не должна
   давать доступ к панели — поэтому проверка Basic локальна для эндпоинта и **не попадает** в
   общий `AuthenticationManager` (`04-security-mdm.md` §6.3).
2. **Fail-closed.** `qmdm.metrics.username/password` (только из env) пусты → **401**, а не
   «открыто всем».
3. **Constant-time** сравнение (`MessageDigest.isEqual`), роль `ROLE_MONITORING` ≠ `ROLE_ADMIN`.
4. **Наружу не публикуется:** nginx `/actuator/**` не проксирует.

> ⚠️ **`management.endpoint.prometheus.access` НЕ ИСПОЛЬЗОВАТЬ** — в Spring Boot **3.3.11** такого
> свойства нет (тип `Access` появился в 3.4); оно молча игнорируется и **создаёт ложное
> впечатление защиты**. Проверено `javap` по `spring-boot-actuator-3.3.11.jar` — класса нет.

**Инфраструктура (профиль `monitoring`, отдельно от основного стека):**

```powershell
# Обычный запуск мониторинг НЕ тянет (профиль нужен, т.к. на проде диск ~86% занят):
docker compose --profile monitoring up -d prometheus grafana
```

| Сервис | Образ | Публикация | Данные |
|---|---|---|---|
| `prometheus` | `prom/prometheus:v2.55.1` | **нет** (`ports` отсутствует — с хоста недоступен) | `prometheus_data`, ретеншен 15d |
| `grafana` | `grafana/grafana:11.3.0` | **`127.0.0.1:3001`** (только localhost — доступ через SSH-туннель) | `grafana_data`, provisioning из репозитория |

- Prometheus скрейпит `backend:8080` **изнутри docker-сети**; учётные данные подставляет
  `prometheus.yml` через `${QMDM_METRICS_USERNAME}`/`${QMDM_METRICS_PASSWORD}` (env-подстановка
  в конфиге Prometheus с 2.24).
- Grafana: datasource и дашборд **провижнятся из репозитория** (`monitoring/grafana/**`), ручная
  настройка не нужна → воспроизводимо. Анонимный доступ и регистрация выключены (`GF_AUTH_ANONYMOUS_ENABLED=false`).
- Дашборд — `monitoring/grafana/dashboards/qmdm-overview.json` (13 панелей: доступность, статусы
  и онлайн устройств, enrollment, команды, push, телеметрия, удалённые сессии, размеры таблиц,
  p95/p99 и 5xx, heap).
- Метки контура: `application`/`env` несут сами метрики (`management.metrics.tags`), в
  `prometheus.yml` их дублировать нельзя (иначе Prometheus переименует в `exported_*`).

**Секреты (04-security-mdm.md §4):** `QMDM_METRICS_PASSWORD`, `GRAFANA_ADMIN_PASSWORD` — только
`.env`; в репозитории/`application.yml`/compose дефолтов нет (пусто = закрыто/не поднимется).




### 3.3d. Фаза 2 (вариант B): внешний мониторинг серверов на отдельном хосте — 2026-12-06

> Дополнение к §3.3c: Prometheus+Grafana вынесены на **отдельный сервер**, экспортёры — на app-хост.
> Причина: диск app-хоста ограничен; профиль `monitoring` на app-хосте не используется.

| Компонент | Хост | Размещение |
|---|---|---|
| `node-exporter` (:9100), `cAdvisor` (:9101) | **app** `10.79.1.182` | `docker-compose.override.yml` прода, профиль `exporters` (**main compose прода не перезаписываем**) |
| `prometheus` (:9090, 127.0.0.1), `grafana` (:3001, 127.0.0.1) | **maps** `10.79.1.196` | `/root/qmdm-monitoring/`, `docker compose` (плагин v2.29.7 поставлен вручную в `/usr/local/lib/docker/cli-plugins/docker-compose`) |

- **Артефакты репозитория:** `monitoring/remote/**` — `prometheus.yml`, `docker-compose.yml`,
  `grafana/provisioning/**` + дашборд `qmdm-infra.json` (6 панелей: CPU/RAM/диск/load хоста, per-container CPU/RAM),
  `.env.example`, `README.md`, `app-host-exporters.yml` (канонический сниппет экспортёров).
- **Сеть:** maps→app нужны `9100/9101` (открыты, проверено). Backend `8080` на проде **не** публикуется
  (доступ через edge-nginx:443) → job `qmdm-backend` в `prometheus.yml` **закомментирован** (включать только
  при открытии порта). Порты экспортёров на LAN — ограничить firewall'ом (доступ только с maps).
- **Prometheus:** подстановка `${VAR}` в target-URL **не сработала** → адрес app-хоста прописан ЯВНО
  (`10.79.1.182`). Ретеншен 15d. Цели `node`/`cadvisor` — `up`, данные идут (проверено `node_load1`).
- **Grafana:** доступ по SSH-туннелю `ssh -L 3001:127.0.0.1:3001 root@10.79.1.196` → `http://localhost:3001`;
  admin-пароль сгенерирован и лежит в `/root/qmdm-monitoring/.env` (600, **не** в репозитории). Дашборд
  «QMDM — Инфраструктура (серверы)» провижнится автоматически.
- **Образы:** перенесены на maps (нет интернета) `docker save | gzip` → scp → `docker load`
  (`prom/prometheus:v2.55.1`, `grafana/grafana:11.3.0`; ~234 МБ gz).
- **Безопасность:** cAdvisor — `privileged` + ro-монтирования (осознанный мониторинговый компонент, §04);
  наружу ничего не публикуется (Prometheus/Grafana — только `127.0.0.1`). Секреты — в `.env` (04 §4).
- **Откат:** app — `docker compose --profile exporters rm -sf node-exporter cadvisor` (+ удалить блок из
  `docker-compose.override.yml`, бэкап `docker-compose.override.yml.bak_exporters`); maps — `docker compose down`.


### 3.4. Frontend

```powershell
Set-Location 'c:\qmdm\frontend'
npm install
npm run dev            # dev-сервер Vite
npm run typecheck      # проверка типов кода панели (tsc --noEmit -p tsconfig.app.json)
npm run typecheck:node # проверка типов конфигурации сборки (vite.config.ts)
npm run typecheck:all  # обе проверки сразу (используется в CI)
npm run build          # production-сборка
npm run lint           # eslint
```

### 3.1c. Проверка UI панели агентом (Chrome + CDP)

> **Решение владельца (2026-12-23): агент проверяет интерфейс панели сам.** Протокол, ограничения
> и известное состояние — `memory-bank/panel-ui-verification.md`; правило безопасности —
> `.clinerules/04-security-mdm.md` §7.5.

| Что | Как |
|---|---|
| Браузер | Chrome (`C:\Program Files\Google\Chrome\Application\chrome.exe`) с `--remote-debugging-port=<порт>` и отдельным `--user-data-dir` (профиль); Edge — тоже годится |
| Сессия панели | **предпочтительно** профиль с живой сессией: владелец **один раз** входит в панель в окне с отладкой, дальше SPA сама ротирует refresh-токен. **Резерв** — пара `temp/token.txt` / `temp/refresh.txt` + обязательная **запись новых значений обратно** после `POST /api/auth/refresh` |
| Готовые скрипты | `temp/panelcheck/profile_ui.mjs` (шаблон: готовность → факты DOM → скриншоты), `temp/cdp_token.mjs` (снять `token`/`refreshToken` из `localStorage` уже открытого окна) |
| Артефакты | скриншоты и логи — `temp/**` (вне git); **токены не печатаются** |
| Состояние на 2026-12-23 | harness **рабочий** (Chrome 159 + CDP, скриншоты снимаются); сохранённые профили (`chrome-cdp`, `debloat/ui-profile`, `ux-verify/edge-profile`) и `temp/refresh.txt` — **без действующей сессии** (`/api/auth/refresh` → 401), нужен вход владельца |


## 4. Конфигурация и переменные окружения

Backend читает параметры из `application.yml` с подстановкой `${ENV:default}`
(фактические значения — в `docker-compose.yml`):

| Переменная | Назначение |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Подключение к PostgreSQL |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | Подключение к Redis |
| `RABBITMQ_*` | Подключение к RabbitMQ |
| `MQTT_BROKER_URL`, `MQTT_USERNAME`, `MQTT_PASSWORD` | MQTT-брокер |
| `MQTT_TLS_HOST_PORT` | Наружный TLS-порт брокера (`ssl://`, ADR-029). Plaintext-порт `31000` снят (Шаг 7, 2026-12-25) — наружу больше не публикуется |
| `JWT_SECRET` | Ключ подписи JWT (**секрет!**) |
| `SERVER_URL` | Публичный URL сервера (для QR-кода) |
| `PROVISIONING_*` | Параметры QR Android Enterprise provisioning |
| `FILE_BASE_URL` | Базовый URL раздачи файлов |
| `QMDM_SHARED_SECRET` | Общий секрет HMAC-подписи запросов устройств (**секрет!**; **DEPRECATED** с ADR-030 — для подписи `/rest/**` не используется) |
| `QMDM_REQUIRE_SIGNATURE` | Строгий режим подписи `/rest/**` (неподписанные → 401) |
| `QMDM_AUTH_KEY_ENC_KEY` | Ключ шифрования per-device ключей подписи (AES-256-GCM, 32 байта, Base64; **секрет!**; ADR-030). Обязателен на проде |
| `QMDM_PER_DEVICE_KEY_ENABLED` | Включатель выдачи per-device ключей при enrollment (по умолчанию `true`; ADR-030) |
| `QMDM_EVENTS_*` | Параметры SSE-потока (timeout, heartbeat, лимит соединений, TTL тикета) |
| `QMDM_ALERT_WEBHOOK_URL` | Адрес webhook для оповещений геозон (**секрет!** обычно содержит токен; B2) |
| `QMDM_ALERT_SMTP_HOST` / `_PORT` / `_USERNAME` / `_PASSWORD` | SMTP для e-mail-канала оповещений (B2); `_PASSWORD` — **секрет!** |
| `QMDM_ARTIFACTS_DIR` | Каталог артефактов удалённой поддержки (B3). **Отдельный от `uploads`**: `/app/uploads` раздаётся публично (`/files/**`), снимки экранов там хранить нельзя. В Docker — volume `artifacts_data` |
| `QMDM_ARTIFACTS_TOKEN_TTL_MS` | Время жизни одноразового токена выгрузки артефакта (мс), по умолчанию 300000 |
| `QMDM_ARTIFACTS_LISTING_RETENTION_DAYS` | Срок хранения снимков каталогов устройств (дни), по умолчанию 1 |
| `QMDM_LICENSE_FILE` | Путь к подписанному файлу лицензии (офлайн-модель), напр. `/app/license/license.json` |
| `QMDM_LICENSE` | Inline-лицензия (base64 JSON) — для контейнеров без volume |
| `QMDM_LICENSE_PUBLIC_KEY` | Публичный ключ Ed25519 (PEM/SPKI). **Не секрет**; приватный ключ в продукт не попадает |
| `QMDM_LICENSE_INSTANCE_FILE` | Путь к файлу-отпечатку установки (`instance.id`) — переживает восстановление БД |
| `QMDM_LICENSE_ENFORCEMENT` | `hard` (по умолчанию) — блокировать операции, `soft` — только предупреждать |
| `QMDM_LICENSE_GRACE_DAYS` | Льготный период после истечения лицензии (дни), по умолчанию 7 |
| `QMDM_LICENSE_EXPIRING_DAYS` | За сколько дней до окончания показывать «истекает», по умолчанию 30 |
| `QMDM_LICENSE_RECHECK_MS` | Период перепроверки подписи лицензии (мс), по умолчанию 3600000 |

**Каталоги данных (важно не путать):**

| Каталог | Кто читает | Авторизация |
|---|---|---|
| `/app/uploads` (volume `uploads_data`) | раздача `/files/**` (`WebConfig`) | **нет** (публично) — только несекретные файлы: APK, иконки |
| `/app/artifacts` (volume `artifacts_data`) | `LocalArtifactStorage` → `GET /api/artifacts/{id}/content` | **JWT** + `no-store`/`nosniff`/`attachment` — снимки экранов и файлы устройств (B3) |
| `/app/logs` | логи backend | — |

**Клиент** (`qurity-mdm-android/app/build.gradle`, `buildConfigField`):
`BASE_URL`, `SECONDARY_BASE_URL`, `SERVER_PROJECT`, `DEVICE_ID_CHOICE`, `ENABLE_PUSH`, `MQTT_PORT`,
`SYSTEM_PRIVILEGES`, `TRUST_ANY_CERTIFICATE`, `REQUEST_SIGNATURE` (совместимость; больше не основание
защиты — см. ADR-030/031), `QR_APN_KEY` (обфускация QR, ADR-031),
`CHECK_SIGNATURE`, `MQTT_SERVICE_FOREGROUND`, `SET_DEFAULT_LAUNCHER_EARLY` и др.
(`LIBRARY_API_KEY` **удалён** в ADR-031.)

## 5. Безопасность (критично для MDM)

> MDM управляет устройствами привилегированно (Device Owner API, factory reset, тихая установка
> приложений). Компрометация сервера или клиента = компрометация всего парка устройств.
> Требования ниже — **обязательные**, а не «желательные».

### 5.1. Шифрование и хранение секретов

| Область | Требование |
|---|---|
| Секреты Android | **НИКОГДА не хранить в обычных `SharedPreferences`** и не хардкодить в коде. Использовать **`EncryptedSharedPreferences`** (androidx.security-crypto) или **Android Keystore**. |
| Пароли пользователей (сервер) | Только хэш **BCrypt** (`BCryptPasswordEncoder`). Не логировать, не возвращать в DTO. |
| Секреты сервера | Только через переменные окружения / secrets, **никогда в репозитории**: `JWT_SECRET`, `qmdm.security.shared-secret`, `QMDM_ALERT_WEBHOOK_URL`, `QMDM_ALERT_SMTP_PASSWORD`, пароли БД/Redis/MQTT. |
| Транспорт | Только **HTTPS** (TLS 1.2+). `TRUST_ANY_CERTIFICATE` — исключение для LAN, в production `false`. |
| Целостность загрузок | APK проверяется по **SHA-256** (`applications.signature_checksum`, `PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM`); файлы конфигурации и пароль киоск-конфигурации — тоже **SHA-256** (техдолг №18 закрыт 2026-11-29; обратная совместимость по длине значения: 32 hex = MD5, 64 hex = SHA-256). |
| Данные на устройстве | Чувствительные данные (токены, ключи) — в Keystore-защищённом хранилище, не в открытых файлах. |

### 5.2. Известные риски текущей реализации (технический долг)

Обнаружено в коде; нельзя «забыть», но и нельзя молча менять без согласования:

1. ✅ **Секреты клиента вынесены из репозитория и как основание защиты закрыты (2026-11-12 → 2026-12-26):**
   `REQUEST_SIGNATURE` и `LIBRARY_API_KEY` брались из `local.properties` (техдолг №1/№2).
   **Далее (ADR-030 + ADR-031):** подпись `/rest/**` — **per-device ключ** (Android Keystore);
   `LIBRARY_API_KEY` и AIDL `queryPrivilegedConfig` **удалены**; не-подписывающие пути
   (`X-Request-Signature`, `InstallUtils`, `MigrationHelper`, MQTT-SHA1-fallback) **удалены**;
   QR-обфускация — отдельный `QMDM_QR_APN_KEY` (сознательная обфускация, не защита от разбора APK).
   `REQUEST_SIGNATURE` в `build.gradle` остаётся только для совместимости сборки.
2. ✅ **Shared-secret сервера — только env (2026-11-12):** `qmdm.security.shared-secret` =
   `${QMDM_SHARED_SECRET}` (техдолг №3 закрыт); в `application.yml` остаётся dev-заглушка-дефолт,
   боевое значение задаётся в `.env` контура.
3. ✅ **HMAC-SHA256 (2026-11-12):** `HmacSignatureValidator` (`HMAC_ALGORITHM = "HmacSHA256"`,
   сравнение constant-time); SHA-1 не используется (техдолг №4 закрыт).
4. ~~**HMAC-фильтр не блокирует** запросы без подписи~~ ✅ **Устранено 2026-11-13** — на проде
   включён строгий режим (`require-signature: true`): запросы без валидной подписи к `/rest/**`
   отклоняются (401). Подпись клиента включена и подтверждена на устройстве. См. `activeContext.md` §0.0.22–0.0.23.
5. ✅ **Mosquitto закрыт (2026-11-12):** `allow_anonymous false` + `password_file` + `acl_file`.
6. ✅ **CORS сужен (2026-11-12):** явный список заголовков, origins из конфигурации
   (без `AllowedHeaders("*")` при `allowCredentials(true)`).
7. ⚠️ **Секреты/чувствительные файлы в рабочей копии** — `open-webui.env`, `mosquitto/config/passwd*`,
   `ssl/*` (сертификаты и ключи), `device.csv`, `local.properties`. Проверено `git check-ignore` +
   `git ls-files`: **игнорируются и не отслеживаются** (техдолг №8 закрыт 2026-12-16, ротация не
   требуется). Обращаться как с секретами.

### 5.3. Обязательные правила при работе с секретами

- **ЗАПРЕЩЕНО читать, печатать, логировать и копировать содержимое** файлов:
  `.env`, `*.env`, `secrets.properties`, `*.jks`, `*.keystore`, `*.p12`, `*.pem`, `*.key`, `*.cer`,
  `mosquitto/config/passwd*`, `local.properties`, `open-webui.env`.
  Допустимо проверять только **наличие** файла (`Test-Path`) и факт попадания в `.gitignore`.
- **ЗАПРЕЩЕНО** выводить в ответ секреты, токены, ключи, хэши паролей — даже частично.
- При обнаружении секрета в коде — **сообщить пользователю**, не «исправлять» самостоятельно
  (ротация ключей — решение владельца).
- **Никогда не коммитить** секреты; новые чувствительные файлы сразу добавлять в `.gitignore`.

## 6. Связанные документы

- `systemPatterns.md` — архитектура и взаимодействие компонентов.
- `activeContext.md` — текущий фокус работ.
- `progress.md` — состояние работ и техдолг.
- `.clinerules/04-security-mdm.md` — обязательные правила безопасности.
- `adr-001-no-room.md`, `adr-002-live-updates-sse.md`, `adr-003-api-versioning.md`,
  **`adr-004-remote-control-transport.md`** (G10: транспорт/захват/инъекция) — принятые решения.

## 7. Агент-скиллы (`.agents/skills/**`)

Установлены навыки для агентов (источник истины — `skills-lock.json`; каталог `.agents/skills/**`
коммитится — воспроизводимость у команды, секретов там нет; `.claude/` — junction на `.agents/`,
исключён из индекса). Запускаются с правами агента — **читать перед применением**.

| Скилл | Источник / лицензия | Назначение |
|---|---|---|
| `modern-web-guidance` | GoogleChrome, Apache-2.0 | нативный веб: диалоги, popover, CSS, доступность (`.clinerules/06`) |
| `r8-analyzer` | `android/skills`, Apache-2.0 | анализ keep-правил R8, поиск избыточных/широких, влияние на размер |
| `android-intent-security` | `android/skills`, Apache-2.0 | экспортированные компоненты, интенты, PendingIntent, Intent-redirect |
| `android-permissions-security` | `android/skills`, Apache-2.0 | разрешения, `protectionLevel`, runtime-запросы |
| `android-workmanager-notifications` | krutikJain, **без LICENSE** | WorkManager, `PeriodicWorkRequest`, constraints, уведомления |
| `android-networking-retrofit-okhttp` | krutikJain, **без LICENSE** | Retrofit, интерцепторы OkHttp, таймауты, ошибки сети |
| `android-viewsystem-foundations` | krutikJain, **без LICENSE** | View-система, Activity/Fragment, lifecycle (примеры могут быть Kotlin/Compose) |
| `android-security-best-practices` | krutikJain, **без LICENSE** | обзор безопасности приложения |
| `android-pentesting-skill` | DragonJAR, Apache-2.0 | аудит APK (jadx/apktool/Frida), статический анализ, supply-chain |

**Эксплуатация:** `npx.cmd -y skills@latest list` (список), `... add <repo> -a cline -y -s <id>`
(установка), `... update` (обновление). Скиллы `krutikJain/*` — **без LICENSE**: использовать
как чек-лист, код оттуда в проект не переносить. См. `.clinerules/01-android-client.md` §1.5
и `.clinerules/04-security-mdm.md` §3a.
ty-mdm.md` §3a.
