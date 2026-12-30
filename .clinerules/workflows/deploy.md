# Workflows — Регламент выкатки (сервер + телефон)

> **Назначение.** Единый «шпаргалка-регламент» выкатки QMDM, чтобы в новых сессиях не искать
> команды заново. Здесь — готовые шаги, проверенные на боевом контуре `qmdm.qrity.kz`
> и на тестовых устройствах. **Это не замена правилам** — при расхождении приоритет у
> `.clinerules/00-project-rules.md` §3 п.8 (выкатка обязательна в рамках задачи),
> `04-security-mdm.md` (безопасность) и `techContext.md` §3.1a (факты контура).
>
> Источник истины при сомнении: `memory-bank/techContext.md` §3.1a (прод), `docs/qr-provisioning-android10.md`
> (развёртывание устройства), `memory-bank/adr-028-product-versioning.md` (версия/SemVer),
> `.clinerules/01-android-client.md` §1.4 (сборка/R8) и §2 (правила клиента).

---

## 0. Константы окружения (меняются редко — править здесь)

| Что | Значение |
|---|---|
| Прод-сервер (актуальный) | **`qmdm@10.79.1.182`** = **`qmdm.qrity.kz`** (A-запись → `10.79.1.182`) |
| SSH-ключ | **`c:\qmdm\.ssh\id_ed25519`** (в `.gitignore`; содержимое не читать — §1.1 `04-security-mdm.md`) |
| Каталог прод-контура | **`/home/qmdm/QMDM`** (compose-проект `qmdm`; Ubuntu, Docker; `docker`/`docker compose` **без sudo**) |
| Публикация | только **443** (HTTPS). Веб-контур `https://qmdm.qrity.kz` |
| `docker` на контуре | пользователь `qmdm` в группе `docker` → **без `sudo`**; `sudo` есть (NOPASSWD), но для деплоя не нужен |
| Прод — НЕ git-репозиторий | код копируется (`scp`/`tar`); `git push` прод **не** обновляет. Репозиторий — локальный `c:\qmdm`, ветка `main` |
| Тестовые устройства | **`RF8N90KMN9J`** (SM-A315F, **Android 12/API 31**, Device Owner) и **`RF8NA0A7SPB`** (SM-A315F, **Android 10/API 29**, Device Owner). В панели стенд-устройство — `test3` |
| `adb` | **не в `PATH`**: `$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"` |
| Java 21 (локальная сборка) | `C:\Program Files\Java\jdk-21.0.11` |
| Команды терминала | Windows **PowerShell/CMD** (экранирование кавычек Docker — по правилам `00-project-rules.md` §2.5) |

> ⚠️ **Признак «не того» хоста:** там `docker` доступен **только через `sudo`**, и
> `sudo docker compose build` падает (`buildx` `failed to execute bake`). На актуальном
> контуре сборка идёт **как `qmdm`, без sudo** (§3.1a `techContext.md`).

---

## 1. Что выкатываем и в каком порядке (общий принцип)

| Слой | Куда | Как |
|---|---|---|
| **Backend** (Java/Spring) | прод `qmdm-backend` | `docker compose build backend` → `up -d --no-deps backend` (Flyway применит миграции) |
| **Frontend** (React SPA) | прод `qmdm-frontend` (nginx) | `docker compose build frontend` → `up -d --no-deps frontend` |
| **Android-клиент** (.apk) | тестовое устройство (по `adb`) **и/или** каталог «Приложения» панели (для автообновления) | `adb install -r` / загрузка APK через панель (QR-развёртывание — `docs/qr-provisioning-android10.md`) |
| **Микропомощник** `wifioff` (только Android 10) | устройство | тот же ключ подписи; в конфигурацию добавляется `kz.qurity.mdm.wifioff` |

**Инварианты выкатки (обязательны, из `00-project-rules.md` §3 п.8):**
1. **Бэкап** затронутых исходников на сервере + **safety-тег образа** `pre_<slug>_<timestamp>` — **до** пересборки.
2. **Выкатывать всегда** — «только в исходниках, не выкачено» задачу **не закрывает**.
3. **Пост-проверки:** контейнер `Up (healthy)`, `/api/**` анонимно → **`401`**, панель → **`200`**,
   js-чанк/`md5` == локальной сборке; для backend — строка Flyway («now at version vN»).
4. **Прогон на тестовом устройстве `RF8N90KMN9J` обязателен** — единственная полная проверка клиента.
5. **Прод-`docker-compose.yml` целиком НЕ перезаписывать** (инцидент 2026-12-11): контурная версия
   содержит строки, которых нет в репозитории (`QMDM_LICENSE_*`, монтирование `license.json`) —
   их потеря делает лицензию `INVALID` и панель read-only. **Правка — только нужных строк.**
6. **Применённые миграции Flyway не трогать** (checksum от исходных байтов; правка → старт падает).
7. **Диск прода** (22 ГБ) контролировать: после серии выкаток чистить (см. §6).

---

## 2. Регламент выкатки SERVER (backend + frontend)

### 2.1. Предполётные проверки — локально (Windows PowerShell)

```powershell
# Backend: компиляция + тесты (+ снимок API, если менялась форма маршрутов)
Set-Location 'C:\qmdm\backend'
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'
.\gradlew.bat compileJava --console=plain
.\gradlew.bat test                         # Contract Guard ApiSurfaceSnapshotTest входит сюда
# Если осознанно менялась форма API — перегенерировать снимок и приложить дифф:
.\gradlew.bat updateApiSnapshot

# Frontend: типы + lint + сборка
Set-Location 'C:\qmdm\frontend'
npm run typecheck:all
npm run lint
npm run build
```

### 2.2. Выкатка BACKEND

```powershell
$key = 'C:\qmdm\.ssh\id_ed25519'
$dst = 'qmdm@10.79.1.182'
$root = '/home/qmdm/QMDM'
function Remote([string]$c) { (((ssh -i $key -o BatchMode=yes $dst $c) | Out-String).Trim()) }

# 1) Бэкап затронутых исходников + safety-тег текущего образа
$ts = (Remote 'date +%Y%m%d_%H%M%S').Trim(); Write-Host "TS=$ts"
Remote "docker tag `$(docker inspect qmdm-backend --format '{{.Image}}') qmdm-backend:pre_<slug>_$ts && echo tag_ok"
Remote "mkdir -p /home/qmdm/<slug>_be_backup_$ts && cp -rp $root/backend/<затронутые файлы> /home/qmdm/<slug>_be_backup_$ts/ && echo backup_ok"

# 2) Скопировать изменённые файлы (tar-архив по ssh ИЛИ scp поштучно)
tar -czf C:\qmdm\temp\be_<slug>.tgz -C C:\qmdm\backend <изменённые подкаталоги/файлы>
scp -i $key C:\qmdm\temp\be_<slug>.tgz "${dst}:/tmp/be_<slug>.tgz"
Remote "cd $root && tar -xzf /tmp/be_<slug>.tgz --overwrite && echo extract_ok"

# 3) ПЕРЕД сборкой — сверить контурный docker-compose.yml (не перезаписывать!):
Remote "cd $root && grep -n 'QMDM_LICENSE_FILE\|QMDM_LICENSE_PUBLIC_KEY\|license.json' docker-compose.yml"

# 4) Сборка + подъём (только backend, без перезапуска зависимостей)
Remote "cd $root && rm -f /tmp/be_build.log; setsid bash -c 'docker compose build backend > /tmp/be_build.log 2>&1 && docker compose up -d --no-deps backend >> /tmp/be_build.log 2>&1; echo BUILD_DONE >> /tmp/be_build.log' < /dev/null > /dev/null 2>&1 & echo build_started"

# 5) Ждать маркер BUILD_DONE (сборка backend ~ минуты; цикл по 10 c)
for ($i=0; $i -lt 90; $i++) { Start-Sleep 10; if ((Remote 'grep -c BUILD_DONE /tmp/be_build.log 2>/dev/null').Trim() -eq '1') { break } }
Remote 'tail -n 8 /tmp/be_build.log'

# 6) Пост-проверки
Remote 'docker ps --filter name=qmdm-backend --format "{{.Names}} {{.Status}}"'          # Up (healthy)
Remote 'docker logs qmdm-backend 2>&1 | grep -E "now at version|Successfully applied|Started QmdmApplication" | tail -4'
Remote 'docker exec qmdm-backend wget -qO- http://localhost:8080/actuator/health; echo'  # {"status":"UP"...}
Remote 'curl -s -o /dev/null -w "panel=%{http_code}\n" https://qmdm.qrity.kz/'
### 2.3. Выкатка FRONTEND

```powershell
$key='C:\qmdm\.ssh\id_ed25519'; $dst='qmdm@10.79.1.182'; $root='/home/qmdm/QMDM'
function Remote([string]$c) { (((ssh -i $key -o BatchMode=yes $dst $c) | Out-String).Trim()) }

# 1) safety-тег + бэкап frontend/src
$ts = (Remote 'date +%Y%m%d-%H%M%S').Trim(); Write-Host "TS=$ts"
Remote "docker tag qmdm-frontend:latest qmdm-frontend:pre_<slug>_$ts && echo tag_ok"
Remote "mkdir -p /home/qmdm/<slug>_fe_backup_$ts && cp -rp $root/frontend/src /home/qmdm/<slug>_fe_backup_$ts/src && echo backup_ok"

# 2) Упаковать локальный frontend/src и загрузить (провенанс md5 — см. шаблон temp/deploy_samsung_terms.ps1)
tar -czf C:\qmdm\temp\fe_<slug>.tgz -C C:\qmdm\frontend src
scp -i $key C:\qmdm\temp\fe_<slug>.tgz "${dst}:/tmp/fe_<slug>.tgz"
Remote "cd $root/frontend && tar -xzf /tmp/fe_<slug>.tgz --overwrite && echo extract_ok"

# 3) Сборка detached + маркер BUILD_DONE
Remote "rm -f /tmp/fe_build.log; cd $root && setsid bash -c 'docker compose up -d --build frontend > /tmp/fe_build.log 2>&1; echo BUILD_DONE >> /tmp/fe_build.log' < /dev/null > /dev/null 2>&1 & echo build_started"
for ($i=0; $i -lt 90; $i++) { Start-Sleep 10; if ((Remote 'grep -c BUILD_DONE /tmp/fe_build.log 2>/dev/null').Trim() -eq '1') { break } }
Remote 'tail -n 6 /tmp/fe_build.log'

# 4) Пост-проверки: контейнер, панель, анонимный API, md5 чанка = локальной сборке
Remote 'docker ps --filter name=qmdm-frontend --format "{{.Names}} {{.Status}}"'
Remote 'curl -s -o /dev/null -w "panel=%{http_code}\n" https://qmdm.qrity.kz/'
Remote 'curl -s -o /dev/null -w "api_anon=%{http_code}\n" https://qmdm.qrity.kz/api/devices'
Remote 'docker exec qmdm-frontend sh -c "md5sum /usr/share/nginx/html/assets/<Chunk>-*.js"'
```

> Готовые рабочие образцы выкатки (не хранятся как отдельные «шаблоны» — см. примечание ниже):
> команды выше в §2.2/§2.3 самодостаточны; примеры скриптов — в каталогах `temp/*deploy/`
> (напр. `temp/g10deploy/`, `temp/b3deploy/`, `temp/g9deploy/` — bash-скрипты выкатки backend/frontend).

> ⚠️ **Прежние пути `temp/deploy_samsung_terms.ps1`, `temp/ver526_deploy.sh`, `temp/deploy_be.sh`,
> `temp/deploy_verify.sh` удалены** при плановой чистке `temp/` (2026-12-29): это были разовые
> команды конкретных выкаток, уже зафиксированные здесь как канонический регламент. Для новой
> выкатки копировать команды из §2.2/§2.3; пример структуры — любой `temp/*deploy/*.sh`.
> Скрипты обслуживания диска (§6) — это команды `docker`/`bash`, приведённые в §6 (отдельные
> `temp/prune_*.sh` не требуются).

### 2.4. Откат (обе службы)

```bash
cd /home/qmdm/QMDM
STAMP=<из safety-тега pre_<slug>_STAMP>
docker tag qmdm-backend:pre_<slug>_$STAMP  qmdm-backend:latest
docker tag qmdm-frontend:pre_<slug>_$STAMP qmdm-frontend:latest
# файловый откат — вернуть затронутые файлы из /home/qmdm/<slug>_*_backup_$STAMP/ (cp -rp)
docker compose up -d --no-deps backend frontend
```

> Миграции **аддитивны** — откат кода их не требует (новые колонки/таблицы не мешают старой версии).
> `application.yml` вшит в образ: правка yml требует **пересборки**, простой рестарт не подхватывает.

### 2.5. Особые случаи (проверено на контуре)

- **Переменные окружения менялись (`.env`/override):** `docker compose up -d` изменение `.env`
  **не видит** → `docker compose up -d --no-deps --force-recreate <service>`.
- **Override-файл** (напр. OSRM-адреса `QMDM_OSRM_*`): `/home/qmdm/QMDM/docker-compose.override.yml`;
  откат — удалить файл + `docker compose up -d --no-deps backend`.
- **Диагностика БД** (только чтение): `docker exec qmdm-postgres psql -U <POSTGRES_USER> -d qmdm -tAf /tmp/q.sql`
  (роль = значение `POSTGRES_USER`, вход по unix-socket без пароля; **пароль в контейнер не читать**).
- **Mitigation «пустой health из-за опционального канала»:** e-mail/webhook не должны ронять
  `/actuator/health` — `MANAGEMENT_HEALTH_MAIL_ENABLED=false` (см. `docker-compose.yml`).
- **После пересоздания `backend` перезапустить `frontend` (nginx кэширует IP upstream).** Найдено
  при выкатке Э6 (2026-12-26): после `up -d --no-deps backend` контейнер получил **новый** IP, а
  nginx продолжал стучаться на старый (`connect() failed (113: Host is unreachable) … upstream
  http://172.18.0.6:8080`) → панель `200` (статика), но `/api/**` = **502**. Лечится
  `docker compose restart frontend`; после — `/api/**` анонимно `401`. **Не путать с дефектом
  backend:** прямой `docker exec qmdm-backend wget -qO- http://localhost:8080/api/devices` даёт `401`.

---

## 3. Регламент выкатки на ТЕЛЕФОН (Android-клиент)

> **Парка устройств нет** (§3.0 `techContext.md`): в работе одно-два тестовых устройства.
> Прогон на них **и есть** полная проверка клиента. «Раскатки на парк» как шага не существует.

### 3.1. Сборка APK — локально

```powershell
Set-Location 'C:\qmdm\qurity-mdm-android'
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.11'

# Проверки перед сборкой (см. .clinerules/01 §1.4.2)
.\gradlew.bat :app:compileMasterReleaseJavaWithJavac
.\gradlew.bat :app:testMasterReleaseUnitTest          # ~397 тестов
.\gradlew.bat :app:assembleMasterRelease              # R8: minify + shrinkResources + optimize
.\gradlew.bat :app:lintMasterRelease                  # обязателен при оптимизациях
.\gradlew.bat :lib:assembleRelease                    # AAR (проверить proguard.txt внутри)

# Артефакт и его размер (baseline: ~4.44 MB, 1 dex)
Get-ChildItem app\build\outputs\apk\master\release\*.apk |
  ForEach-Object { $_.Name + '  ' + [math]::Round($_.Length/1MB,2) + ' MB' }
# R8 mapping (хранить рядом с релизом; для retrace стектрейсов):
#   app\build\outputs\mapping\masterRelease\{mapping.txt,usage.txt,configuration.txt}
```

**Если менялись `proguard-rules.pro` / файл правил** — сверить §1.4.1 и §1.4.5
(`01-android-client.md`): активного `-dontoptimize` быть не должно, keep для
`kz.qurity.mdm.launcher.json.**`/`ServerService`/Paho-логирования на месте; прогон на устройстве
обязателен (два исторических дефекта R8 — Paho, Retrofit — видны **только** на живом устройстве).

```powershell
Select-String app\build\outputs\mapping\masterRelease\configuration.txt -Pattern '^\s*-dontoptimize'   # пусто = ок
Select-String app\build\outputs\mapping\masterRelease\configuration.txt -Pattern 'optimizationpasses|allowaccessmodification'
```

### 3.2. Установка на тестовое устройство (по `adb`)

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices -l                              # устройство должно быть в списке (иначе демон/кабель)
$apk = 'C:\qmdm\qurity-mdm-android\app\build\outputs\apk\master\release\app-master-release.apk'
& $adb install -r $apk                          # обновление с сохранением данных (Device Owner переживает)
```

> **Так собирать нельзя «на глазок»:** первый запуск `adb` (старт демона) может «зависнуть» в
> терминале Cline — использовать `Start-Process ... -RedirectStandardOutput`; пустой
> `adb devices` ≠ сломанный стенд, это «устройство не подключено» (§3.3 `techContext.md`).

**Разовая настройка «чистого» устройства (альтернатива QR):**

```powershell
& $adb shell dpm set-device-owner kz.qurity.mdm.launcher/.AdminReceiver
# ОБЯЗАТЕЛЬНО для «снимка экрана» (B3) и accessibility-контроля: выдать WRITE_SECURE_SETTINGS
& $adb shell pm grant kz.qurity.mdm.launcher android.permission.WRITE_SECURE_SETTINGS
#   проверка: ... | findstr WRITE_SECURE_SETTINGS  -> granted=true (переживает adb install -r)
```

**Android 10 (`RF8NA0A7SPB`) — микропомощник «Wi-Fi off»** (выключить РАДИО `setWifiEnabled`
для `targetSdk ≥ 29` платформа запрещает даже DO — нужен отдельный APK `targetSdk 28`):

```powershell
# Собрать помощник и поставить (подпись — тем же release-ключом!):
Set-Location 'C:\qmdm\qurity-mdm-android'
.\gradlew.bat :wifi-off-helper:assembleRelease
& $adb install -r wifi-off-helper\build\outputs\apk\release\wifi-off-helper-release.apk
# Проверка: adb shell dumpsys package kz.qurity.mdm.wifioff | findstr /i "targetSdk WIFI_CONTROL"
```

### 3.3. Проверка результата на устройстве (пост-прогон)

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"

# Device Owner и версия
& $adb shell dpm list-owners                   # ожидается DeviceOwner + AdminReceiver
& $adb shell dumpsys package kz.qurity.mdm.launcher | findstr versionName

# Accessibility (нужен для снимка экрана и контроля foreground):
& $adb shell dumpsys accessibility | findstr /C:"capabilities"
#   ожидается capabilities=161 (128 CAN_TAKE_SCREENSHOT + 1 CAN_RETRIEVE_WINDOW_CONTENT + 32 CAN_PERFORM_GESTURES)

# Свежий прогон: подтверждение работы каналов
& $adb logcat -d | findstr /i "Configuration updated MQTT connection established Logs are uploaded"
#   ориентир: 0 FATAL/ExceptionInInitializerError/call adapter; 'Serial number: RF8N90KMN9J' присутствует
```

**Полная проверка после установки (перечень, §1.4.2 п.6):** enrollment → sync конфигурации →
push/команды (MQTT `connect success!`) → логи → локации → артефакты (снимок/файл) → очереди после
ребута; Device Owner сохранён; киоск включается и **остаётся**; 0 FATAL.

### 3.4. Развёртывание «чистого» устройства по QR (Android Enterprise)

> Полная пошаговая инструкция — **`docs/qr-provisioning-android10.md`** (включая особенности Android 10:
> микропомощник Wi-Fi, APN/роуминг в QR, ловушку «Wi-Fi выключается всегда»). Коротко:

1. **Загрузить APK лаунчера** в каталог «Приложения» панели (`POST /api/files/upload-apk-info`) —
   сервер сам считает `signatureChecksum`. Без него QR не соберётся (`409`).
2. **Android 10:** загрузить в каталог и добавить в **конфигурацию** микропомощник `kz.qurity.mdm.wifioff`.
3. **Подготовить конфигурацию** (имя, группа, приложения, политики Wi-Fi/APN).
4. **Сгенерировать QR** — адресный (карточка устройства → значок QR) или групповой
   («Генератор QR-кода», `POST /api/groups/{id}/qr-payload`). Панель покажет **фактические** параметры кода.
5. **«Чистое» устройство** (после factory reset, без аккаунтов и PIN) → **6 тапов** на экране приветствия
   → сканирование QR (сканирует **сам телефон**) → мастер ставит DPC, выдаёт Device Owner.
6. **Проверка:** в панели устройство активно (`lastSeen` свежий), в журнале `Configuration updated`.
   Для адресного QR запись устройства должна **существовать заранее** (авто-создания нет → первый sync `403`).

### 3.5. Обновление клиента через панель (автообновление, без adb)

1. **Бампить версию** (единый источник — корневой `version.properties`):
   ```powershell
   powershell -ExecutionPolicy Bypass -File C:\qmdm\tools\bump-version.ps1 -Part<major|minor|patch> [-Version X.Y.Z]
   ```
   `versionCode` выводится из SemVer (`MAJOR*1_000_000 + MINOR*1_000 + PATCH`).
2. **Обновить `CHANGELOG.md`**, собрать APK (§3.1), прогнать на `RF8N90KMN9J`.
3. **Загрузить APK в панель**: `POST /api/files/upload-apk-info` + `POST /api/applications/{id}/versions`.
4. Устройства получают обновление по конфигурации (тихо, под Device Owner) при следующей синхронизации.
5. `git tag vX.Y.Z`. Полный регламент релиза — `memory-bank/adr-028-product-versioning.md`.

---

## 4. Шаги выкатки, которые ЗАПРЕЩЕНО делать (частая причина инцидентов)

- ❌ **Перезаписывать контурный `docker-compose.yml`/`nginx.conf`/`application.yml` целиком** —
  контур много-доменный и содержит inline-секреты/`QMDM_LICENSE_*`; править только нужные секции.
- ❌ **Трогать применённые миграции Flyway** (checksum ломает старт).
- ❌ **Затирать контурные `QMDM_LICENSE_*`** (→ `state=INVALID`, панель read-only).
- ❌ **Считать сборку успешной без пост-проверок** (`healthy`/`200`/`401`/md5/Flyway-версия).
- ❌ **Пропускать прогон на устройстве** при правках клиента/R8/keep-правил.
- ❌ **Отключать/загрублять минификацию** релиза «на время».
- ❌ **Публиковать секреты** (`.env`, ключи, пароли, токены, QR с Wi-Fi/APN) — §1 `04-security-mdm.md`.
- ❌ **Выполнять опасные операции** (`wipe`, `reboot`, `lock`, сброс пароля) без явного подтверждения (§3).

---

## 5. Быстрый чек-лист (копировать в отчёт при завершении задачи)

```
[ ] Локально: compileJava+test / typecheck:all+lint+build / (Android) assembleMasterRelease+lint
[ ] Бэкап исходников на сервере + safety-тег pre_<slug>_<ts>
[ ] Контурный docker-compose.yml НЕ перезаписан (QMDM_LICENSE_* на месте)
[ ] build + up -d --no-deps <service>
[ ] backend: Up (healthy), Flyway "now at version vN", /actuator/health = UP
[ ] панель = 200, /api/** анонимно = 401, md5 чанка == локальной сборке
[ ] (клиент) APK на RF8N90KMN9J, Device Owner сохранён, 0 FATAL, MQTT connect success
[ ] Тесты/контракт: api-surface.txt дифф — только добавления (при изменении формы API)
[ ] Обновлены memory-bank/activeContext.md и progress.md
```

---

## 6. Обслуживание контура (диск / чистка) — по необходимости

```bash
# Диск прода — 22 ГБ; после серии выкаток занято может дойти до ~90 %.
docker builder prune -af                          # build cache — самый крупный вклад
# safety-теги: держать только ПОСЛЕДНЮЮ пару (в ней — контурный docker-compose.yml в файловом бэкапе)
docker image ls --format '{{.Repository}}:{{.Tag}}' | grep '^qmdm-.*:pre_' | grep -v pre_<последний> | xargs -r docker image rm -f
docker image prune -f                             # dangling
# удалять старые файловые бэкапы выкаток в /home/qmdm (*_backup_*/*_bak_*), держать последний
```
**НЕ удалять:** `postgres_qmdm/`, `uploads/`, `artifacts/`, `redis/`, `.env`,
`license.json`, `.totp_enc_key`, `QMDM/`.
> Каталог `rabbitmq/` (bind-mount) выведен вместе с сервисом (Э6, 2026-12-26): брокер
> `qmdm-rabbitmq` удалён из compose, RabbitMQ не используется (push идёт через MQTT/mosquitto).

---

## 7. Связанные документы

| Документ | Что внутри |
|---|---|
| `memory-bank/techContext.md` §3.1a/§3.1b/§3.3 | факты контура, порядок выкатки, git-гигиена, Android-сборка |
| `docs/qr-provisioning-android10.md` | полное развёртывание устройства по QR (Android 10 + микропомощник) |
| `memory-bank/adr-028-product-versioning.md` | версия/SemVer, релизный чек-лист, теги |
| `.clinerules/00-project-rules.md` §3 п.8 | правило «выкатывать всегда», порядок выкатки |
| `.clinerules/04-security-mdm.md` | безопасность (секреты, опасные команды, артефакты) |
| `temp/deploy_*.ps1`, `temp/deploy_*.sh` | готовые скрипты выкатки (образцы bash/PS) |