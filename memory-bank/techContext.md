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
| JSON | Jackson (core/annotations/databind 2.9.4) |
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
| Карты | **Leaflet 1.9.4** (BSD-2-Clause) + тонкая собственная обёртка `components/map/` — растровые тайлы (`{z}/{x}/{y}.png`); `react-leaflet` **не используется** (лицензия Hippocratic-2.1), `maplibre-gl` — избыточен. **Источник тайлов задаётся в UI** (раздел «Настройки» → `GET`/`PUT /api/settings/map`, БД `app_settings`); по умолчанию — внешний `https://tile.openstreetmap.org/{z}/{x}/{y}.png`. Ранее задавался build-arg `VITE_MAP_TILES_URL` (требовал пересборки) — подход упразднён. **Геозоны:** редактор `/geofences` (`components/geofence/GeofenceMapEditor.tsx`, клик = центр или вершина) и слой зон на карте трека устройства (`LocationMap.zones`, отдельная Leaflet-панель ниже трека — у `LayerGroup` опция `pane` дочерним слоям **не** наследуется). Отбор зон для устройства — чистые функции `utils/geofence.ts` (зеркалит серверный `GeofenceService.findApplicable`) |
| Уведомления | react-hot-toast |
| Раздача | nginx (контейнер `qmdm-frontend`) |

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
| Устройств в работе | **одно тестовое**: `RF8N90KMN9J` (Samsung SM-A315F, Android 12/API 31, Device Owner); в более ранних записях — `test3` |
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
5. **Прод-контур существует** (§3.1a: `hmdm.qrity.kz`) — серверная часть выкатывается туда
   штатно; ограничение «парка» касалось **устройств**, не сервера.

> **Как читать слово «парк» в документации.** Оно встречается в двух ролях:
> (а) **исторические записи** (`activeContext`, `progress`) — читать как «на тот момент
> предполагалось»; (б) **описание предметной области** (`projectbrief`, `productContext`,
> `03-api-contracts`: «распространение кода на парк») — это про назначение продукта,
> менять не нужно. В **правилах и инструкциях** формулировки приведены к факту: одно
> тестовое устройство.

### 3.1. Весь стек (Docker)

```powershell
docker compose up -d --build                              # поднять всё
docker ps --format "{{.Names}} | {{.Status}}"             # статус
docker logs qmdm-backend --tail 200                       # логи backend
docker compose up -d --build backend                      # пересобрать backend
```

### 3.1a. Боевой контур (прод) — развёртывание

| Параметр | Значение |
|---|---|
| Сервер | `hmdm@192.168.2.100` (он же `hmdm.qrity.kz`), SSH-ключ `c:\qmdm\.ssh\id_ed25519`, `sudo` без пароля |
| Каталог | `/home/hmdm/qmdm` (Ubuntu, Docker 29.3.0, **Compose v5.1.0**, buildx) |
| Git (прод-контур) | каталог на сервере — **не** git-репозиторий: код копируется (scp/rsync/tar). Репозиторий живёт **локально** (`c:\qmdm`, ветка `main`, remote `origin`); см. §3.1b |
| Сборка | `build.network: host`; публикация — только **443** (HTTPS) |

> ✅ **Доступ (проверено 2026-11-15): SSH `192.168.2.100:22` восстановлен** — `ssh -i c:\qmdm\.ssh\id_ed25519 hmdm@192.168.2.100`.
> ⚠️ Docker на хосте — **только через `sudo`** (`hmdm` не в группе `docker`). Веб-контур `https://hmdm.qrity.kz:443` доступен.
> Выкатка SSE выполнена 2026-11-15 (см. `activeContext.md` §0.0.42). Скрипты выкладки — `temp/sse_deploy_*.sh`.
> Выкатка «env-централизация» и удаление `POST /api/auth/register` — тоже 2026-11-15
>(см. `activeContext.md` §0.0.43). Скрипты — `temp/envres_*.sh`, `temp/regfix/`.

**Откат фикса `register` (2026-11-15):**

```bash
cd /home/hmdm/qmdm
STAMP=<префикс из /home/hmdm/register_fix_backup_*>
sudo docker tag qmdm-backend:pre_registerfix_$STAMP qmdm-backend:latest
sudo docker compose up -d --no-deps backend
# файловый откат (3 файла + RegisterRequest.java):
cp -rp /home/hmdm/register_fix_backup_$STAMP/. .
sudo docker compose up -d --no-deps backend
```

> ⚠️ `application.yml` **вшит в образ** при сборке — правка yml требует пересборки
> (`buildx bake`), простой рестарт контейнера не подхватывает изменения.

**Управление пользователями панели (2026-11-15):** контур `/api/admin/users` (только ADMIN).
Локальная проверка — `.\gradlew.bat test` (**161 тест**) + `npx tsc --noEmit` + `npx eslint .`
+ `npm run build`. ✅ **Выкачено на прод 2026-11-15** (§0.0.46): пересобраны backend и frontend,
бэкап `/home/hmdm/user_manage_backup_20261115_123258`, откат — тег `qmdm-*:pre_usermgmt_*`.

**Откат выкатки пользователей панели (2026-11-15):**

```bash
cd /home/hmdm/qmdm
sudo docker tag qmdm-backend:pre_usermgmt_20261115_123258  qmdm-backend:latest
sudo docker tag qmdm-frontend:pre_usermgmt_20261115_123258 qmdm-frontend:latest
# файловый откат + удаление НОВЫХ файлов контура:
bash /tmp/userdeploy/rollback.sh 20261115_123258
```

**Откат исправления кодов ответов (2026-11-15):**

```bash
cd /home/hmdm/qmdm
sudo docker tag qmdm-backend:pre_gexh_20261115_141326 qmdm-backend:latest
cp -p /home/hmdm/gexh_fix_backup_20261115_141326/backend/src/main/java/com/qmdm/exception/GlobalExceptionHandler.java \
      backend/src/main/java/com/qmdm/exception/GlobalExceptionHandler.java
sudo docker compose up -d --no-deps backend
```



```bash
cd /home/hmdm/qmdm
STAMP=<префикс из /home/hmdm/dash_fix_backup_*>
sudo docker tag qmdm-frontend:pre_dashfix_$STAMP qmdm-frontend:latest
sudo docker compose up -d --no-deps frontend
# файловый откат (2 файла):
cp -rp /home/hmdm/dash_fix_backup_$STAMP/frontend/. frontend/
sudo docker compose up -d --no-deps frontend
```


**Откат выкладки SSE (2026-11-15):**

```bash
cd /home/hmdm/qmdm
sudo docker tag qmdm-backend:predeploy_20261115_071430  qmdm-backend:latest
sudo docker tag qmdm-frontend:predeploy_20261115_071430 qmdm-frontend:latest
sudo docker compose up -d --no-deps backend frontend
# файловый откат (18 исходников + yml + nginx.conf):
cp -rp /home/hmdm/deploy_backup_20261115_071430/. .
sudo docker compose up -d --no-deps backend frontend
```

> ⚠️ **Общий сервер:** в одном compose с qmdm также `qurity.kz` и `crm.qurity.kz` (helpdesk).
> `docker-compose.yml` целиком не перезаписывать; `application.yml` прода содержит inline
> секреты — переносить только нужные секции.

> ⚠️ **Compose v5.1.0 + `build.network: host`:** обычный `docker compose build` **падает** с
> требованием `--allow=network.host` (а у `compose build` такого флага нет). Собирать через `buildx bake`:

```bash
cd /home/hmdm/qmdm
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
> Причина: хост обслуживает **три домена** — `hmdm.qrity.kz`, `qurity.kz`,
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
5. **Прод — не репозиторий.** Код на `192.168.2.100` копируется (scp/rsync/tar, §3.1a);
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

## 4. Конфигурация и переменные окружения

Backend читает параметры из `application.yml` с подстановкой `${ENV:default}`
(фактические значения — в `docker-compose.yml`):

| Переменная | Назначение |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Подключение к PostgreSQL |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | Подключение к Redis |
| `RABBITMQ_*` | Подключение к RabbitMQ |
| `MQTT_BROKER_URL`, `MQTT_USERNAME`, `MQTT_PASSWORD` | MQTT-брокер |
| `JWT_SECRET` | Ключ подписи JWT (**секрет!**) |
| `SERVER_URL` | Публичный URL сервера (для QR-кода) |
| `PROVISIONING_*` | Параметры QR Android Enterprise provisioning |
| `FILE_BASE_URL` | Базовый URL раздачи файлов |
| `QMDM_SHARED_SECRET` | Общий секрет HMAC-подписи запросов устройств (**секрет!**) |
| `QMDM_REQUIRE_SIGNATURE` | Строгий режим подписи `/rest/**` (неподписанные → 401) |
| `QMDM_EVENTS_*` | Параметры SSE-потока (timeout, heartbeat, лимит соединений, TTL тикета) |
| `QMDM_ALERT_WEBHOOK_URL` | Адрес webhook для оповещений геозон (**секрет!** обычно содержит токен; B2) |
| `QMDM_ALERT_SMTP_HOST` / `_PORT` / `_USERNAME` / `_PASSWORD` | SMTP для e-mail-канала оповещений (B2); `_PASSWORD` — **секрет!** |
| `QMDM_ARTIFACTS_DIR` | Каталог артефактов удалённой поддержки (B3). **Отдельный от `uploads`**: `/app/uploads` раздаётся публично (`/files/**`), снимки экранов там хранить нельзя. В Docker — volume `artifacts_data` |
| `QMDM_ARTIFACTS_TOKEN_TTL_MS` | Время жизни одноразового токена выгрузки артефакта (мс), по умолчанию 300000 |
| `QMDM_ARTIFACTS_LISTING_RETENTION_DAYS` | Срок хранения снимков каталогов устройств (дни), по умолчанию 1 |

**Каталоги данных (важно не путать):**

| Каталог | Кто читает | Авторизация |
|---|---|---|
| `/app/uploads` (volume `uploads_data`) | раздача `/files/**` (`WebConfig`) | **нет** (публично) — только несекретные файлы: APK, иконки |
| `/app/artifacts` (volume `artifacts_data`) | `LocalArtifactStorage` → `GET /api/artifacts/{id}/content` | **JWT** + `no-store`/`nosniff`/`attachment` — снимки экранов и файлы устройств (B3) |
| `/app/logs` | логи backend | — |

**Клиент** (`qurity-mdm-android/app/build.gradle`, `buildConfigField`):
`BASE_URL`, `SECONDARY_BASE_URL`, `SERVER_PROJECT`, `DEVICE_ID_CHOICE`, `ENABLE_PUSH`, `MQTT_PORT`,
`SYSTEM_PRIVILEGES`, `TRUST_ANY_CERTIFICATE`, `REQUEST_SIGNATURE`, `LIBRARY_API_KEY`,
`CHECK_SIGNATURE`, `MQTT_SERVICE_FOREGROUND`, `SET_DEFAULT_LAUNCHER_EARLY` и др.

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
| Целостность загрузок | APK проверяется по **SHA-256** (`applications.signature_checksum`, `PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM`); файлы — по MD5-контрольной сумме. |
| Данные на устройстве | Чувствительные данные (токены, ключи) — в Keystore-защищённом хранилище, не в открытых файлах. |

### 5.2. Известные риски текущей реализации (технический долг)

Обнаружено в коде; нельзя «забыть», но и нельзя молча менять без согласования:

1. **Захардкоженные секреты в клиенте** — `REQUEST_SIGNATURE` и `LIBRARY_API_KEY` заданы прямо
   в `app/build.gradle` через `buildConfigField`. Секрет извлекается из APK → подпись запросов
   не защищает от целевого злоумышленника.
2. **Захардкоженный shared-secret сервера** — `qmdm.security.shared-secret` в `application.yml`.
3. **HMAC-SHA1** вместо `HmacSHA256` (см. `HmacSignatureValidator`).
4. ~~**HMAC-фильтр не блокирует** запросы без подписи~~ ✅ **Устранено 2026-11-13** — на проде
   включён строгий режим (`require-signature: true`): запросы без валидной подписи к `/rest/**`
   отклоняются (401). Подпись клиента включена и подтверждена на устройстве. См. `activeContext.md` §0.0.22–0.0.23.
5. **Mosquitto: `allow_anonymous true`** — брокер принимает анонимные подключения.
6. **CORS**: `setAllowedHeaders(List.of("*"))` вместе с `allowCredentials(true)`.
7. **Секреты/чувствительные файлы в рабочей копии** — `open-webui.env`, `mosquitto/config/passwd*`,
   `ssl/*` (сертификаты и ключи), `device.csv`, `local.properties`. Обращаться как с секретами.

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
