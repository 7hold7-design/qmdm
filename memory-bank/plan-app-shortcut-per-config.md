# План: настройки приложения в конфигурации + смена ярлыка (per-config app options)

**Статус:** ✅ **выкачено на прод `qmdm.qrity.kz` и проверено на устройстве `RF8N90KMN9J` (2026-12-14).**
Подробности выкатки и прогона — §6/§8; найденный при прогоне дефект клиента (MQTT) — §9.
Android-клиент правок не требует. Решение — `adr-020-app-shortcut-per-config.md`.
**Задача владельца (2026-12-13):** «"Запуск после установки", "Запуск при загрузке", "Показать ярлык" перенести
в "Приложения и файлы" и привязать к приложению. Также добавить функцию смены ярлыка для приложения.»
**Уточнение владельца:** «смена ярлыка» = **название (текст подписи) + своя картинка-иконка** (URL или загрузка файла).

---

## 1. Цель

Опции приложения, которые влияют на конкретный парк, должны задаваться **в конфигурации** (для каждого
приложения в её списке), а не в общем каталоге приложений. Плюс — возможность показать на устройстве
**свой ярлык**: изменённое название и свою картинку.

| Что | Где сейчас | Где должно быть |
|---|---|---|
| Запуск после установки | Каталог, стр. «Приложения» (`applications.run_after_install`) | «Приложения и файлы» конфигурации (`configuration_applications`) |
| Запуск при загрузке | Каталог (`applications.run_at_boot`) | там же |
| Показать ярлык | Каталог **и** конфигурация (`show_icon` уже есть per-config) | только конфигурация |
| Название ярлыка | не настраивалось (сервер отдаёт `iconText = null`) | конфигурация, новое поле |
| Картинка ярлыка | не настраивалось (сервер отдаёт `icon = null`) | конфигурация, новое поле |

## 2. Текущее состояние — факты по коду (проверено 2026-12-13)

| Слой | Файл / место | Что там |
|---|---|---|
| Панель | `frontend/src/pages/Applications.tsx:408-410` | три `Toggle`: «Запуск после установки», «Запуск при загрузке», «Показать ярлык» — форма каталога |
| Панель | `frontend/src/pages/ConfigurationForm.tsx:94` | раздел `{ id: 'apps', name: 'Приложения и файлы' }` |
| Панель | `ConfigurationForm.tsx:2216-2253` (таблица), `:2350-2450` (мобильные карточки) | столбцы: Приложение / Действие / **Ярлык** (Показывать-Скрыть) / Версия / Порядок / Код кнопки / Нижняя строка / Долгое нажатие |
| Backend | `model/ConfigurationApplication.java` | `remove`, `showIcon`, `sortOrder`, `keycode`, `bottom`, `longtap` (+ связи) |
| Backend | `model/Application.java` | `showIcon`, `runAfterInstall`, `runAtBoot`, `iconUrl` — **глобальные** |
| Backend | `dto/ConfigurationApplicationRequest.java` | `applicationId`, `remove`, `showIcon`, `sortOrder`, `keycode`, `bottom`, `longtap`, `versionId` |
| Backend | `dto/ApplicationInfo.java` | `id`, `packageName`, `name`, `version`, `versionCode`, `systemApp`, `showIcon`, `runAfterInstall`, `pkg`, `remove`, `sortOrder`, `action`, `keycode`, `bottom`, `longtap`, `applicationVersionId` |
| Backend | `mapper/ConfigurationApplicationMapper.java` | MapStruct, `unmappedTargetPolicy = ERROR`; `runAfterInstall` намеренно `ignore` |
| Backend | `service/ConfigurationService.java:404-425` | сборка `ConfigurationApplication` из запроса (здесь пишутся поля) |
| Backend | `service/DeviceService.java:618-632` | сборка DTO конфигурации устройства: `runAfterInstall`/`runAtBoot` — **из каталога**, `showIcon` — из связи, `icon`/`iconText` — **жёстко `null`** |
| Клиент | `json/Application.java` | уже есть `showIcon`, `runAfterInstall`, `runAtBoot`, `iconText`, `icon` |
| Клиент | `ConfigUpdater.java:950` | `isRunAfterInstall()` — запуск после установки |
| Клиент | `MainActivity.java:948` | `isRunAtBoot()` — запуск при загрузке |
| Клиент | `AppShortcutManager.java:179` | `isShowIcon()` — показывать ли ярлык |
| Клиент | `AppShortcutManager.java:100,157` → `BaseAppListAdapter.java:161-171` | `app.getIcon()` → `iconUrl` → **Glide `.load(iconUrl)`** (своя картинка уже поддерживается) |
| Клиент | `AppShortcutManager.java:123-134` | `app.getIconText()` → название ярлыка (иначе системное) |

**Вывод:** правок Android-клиента задача **не требует** — он уже читает и применяет все пять значений.

## 3. Целевое состояние

### 3.1. Схема БД — миграция `V51__configuration_application_options.sql`

Идемпотентно, аддитивно, только `ALTER TABLE` (существующие строки получают `NULL` = «не задано»):

```sql
ALTER TABLE configuration_applications
    ADD COLUMN IF NOT EXISTS run_after_install BOOLEAN,
    ADD COLUMN IF NOT EXISTS run_at_boot       BOOLEAN,
    ADD COLUMN IF NOT EXISTS icon_text         VARCHAR(255),
    ADD COLUMN IF NOT EXISTS icon_url          VARCHAR(1024);
```

- Тип строк известен → `@Column(length = …)` в сущности обязателен (`varchar` vs `char` — инцидент V47/V48).
- `icon_text` ≤ 255 (как `applications.name`), `icon_url` ≤ 1024 (как пути файлов конфигурации).
- Зону/даты миграция не затрагивает.

### 3.2. Сущность и DTO (Java)

| Артефакт | Изменение |
|---|---|
| `model/ConfigurationApplication` | +`runAfterInstall`, `runAtBoot` (`@Column(name=…)`), +`iconText` (`length = 255`), +`iconUrl` (`length = 1024`) |
| `dto/ConfigurationApplicationRequest` | +`runAfterInstall`, `runAtBoot` (Boolean), +`iconText`, `iconUrl` (String) |
| `dto/ApplicationInfo` | +`runAtBoot` (Boolean), +`iconUrl` (String) |
| `mapper/ConfigurationApplicationMapper` | явные `@Mapping` для `runAtBoot`, `iconUrl`; с `runAfterInstall` снимается `ignore` (значение связи + fallback каталога) |
| `service/ConfigurationService` (сборка из запроса) | пишет четыре новых поля; `iconText`/`iconUrl` проходят нормализацию (§4) |
| `service/DeviceService:618-632` | `runAfterInstall`/`runAtBoot` — **связь → fallback каталог**; `icon`/`iconText` — **только связь** |

### 3.3. Приоритет значений и обратная совместимость (правило)

| Поле в конфиг устройства | Источник | Почему так |
|---|---|---|
| `runAfterInstall` | `ca.runAfterInstall`, если не `NULL`, иначе `application.runAfterInstall` | у уже сохранённых конфигураций колонка `NULL` — поведение устройств **не меняется** |
| `runAtBoot` | `ca.runAtBoot`, если не `NULL`, иначе `application.runAtBoot` | то же |
| `showIcon` | `ca.showIcon` (как сейчас) | поведение не менялось |
| `iconText` | `ca.iconText` (иначе `null` = системное название) | `DeviceService` всегда отдавал `null` ⇒ подстановка значения каталога **изменила бы** вид уже развёрнутых устройств |
| `icon` | `ca.iconUrl` (иначе `null` = системная иконка) | то же |

Панель в `ApplicationInfo.runAfterInstall`/`runAtBoot` отдаёт ту же **эффективную** пару значений
(связь → fallback каталог), чтобы администратор видел то, что реально уедет на устройство.

### 3.4. Веб-панель

1. **«Приложения и файлы» конфигурации** — в строке приложения (таблица) и в мобильной карточке:
   - «Ярлык» (показывать/скрыть) — остаётся;
   - **«Название ярлыка»** — текстовое поле (пусто = системное название);
   - **«Картинка ярлыка»** — поле URL + кнопка загрузки файла (переиспользуется `uploadFile()` →
     `POST /api/files/upload`, подкаталог `icons`) + превью и кнопка сброса (пусто = системная иконка);
   - **«Запуск после установки»** и **«Запуск при загрузке»** — переключатели: в таблице — компактные
     `<select>` «Да/Нет» (как у «Ярлыка»), в карточке — `Toggle`.
2. **Страница «Приложения» (каталог)** — три `Toggle` (`Applications.tsx:408-410`) **убираются**
   (перенос). Поля в БД каталога остаются ради совместимости (используются только как fallback, §3.3);
   в форме каталога они больше не редактируются.
3. **Типы** (`frontend/src/types/index.ts`) и хук `api/configurations.ts` — синхронно с DTO
   (`03-api-contracts.md` §5). `any` не использовать; стиль — по `06-frontend-modern-web.md`
   (перед правкой UI — `modern-web-guidance search/retrieve`).

### 3.5. Контур устройства

Форма маршрутов `/rest/**` **не меняется**: поля `runAfterInstall`, `runAtBoot`, `showIcon`, `icon`,
`iconText` в `ServerConfig.applications[]` существуют давно (`03-api-contracts.md` §3.1) — меняется
только источник значений. `api-surface.txt` перегенерировать **не нужно** (диффа нет).

## 4. Безопасность (`04-security-mdm.md` §2 — недоверенный ввод)

1. **`iconUrl`** принимается только со схемой `http://`/`https://` (запрет `javascript:`, `data:`,
   `content:`), `trim`, ≤ 1024 симв., управляющие символы и переводы строк удаляются; иначе сохраняется
   `null` + `log.warn` (без значения). Проверка — чистая функция `util/AppIconPolicy` + JVM-тесты
   (паттерн `FileAccessPolicy`).
2. **`iconText`**: `trim`, ≤ 255, управляющие символы удаляются, пустая строка → `null`
   (клиент рисует значение как текст, разметка не исполняется).
3. **Загрузка картинки** — существующий `POST /api/files/upload` (`@PreAuthorize device:write`):
   имя файла **не** выводится из ввода (`SafeFileNamePolicy`: UUID + расширение `\.[A-Za-z0-9]{1,10}`),
   путь сверяется с каталогом (`resolveWithin`). Раздача `/files/**` публична и отдаёт файл как есть —
   для иконки приемлемо; в панели ограничение `accept="image/*"` (серверная проверка magic-bytes —
   техдолг, §7).
4. Секретов и ПДн в новых полях нет. Аудит: правка конфигурации уже пишет `UPDATE`/`CONFIGURATION`;
   отдельной записи для ярлыка не требуется.

## 5. Тесты и проверки

| Уровень | Что |
|---|---|
| Backend (юнит) | `AppIconPolicyTest` (схемы, длина, мусор); страж схемы `ConfigurationAppOptionsSchemaTest` (миграция `ADD COLUMN IF NOT EXISTS` + явные `@Column`); тест приоритета значений в сборке конфига устройства |
| Backend (сборка) | `.\gradlew.bat test` — включая `ApiSurfaceSnapshotTest` (диффа быть **не** должно) |
| Панель | `npm run typecheck:all`, `npm run lint`, `npm run build` |
| Клиент | Правок нет — APK не пересобирается |
| Устройство `RF8N90KMN9J` | **обязательный прогон:** (1) задать название и картинку ярлыка → после sync ярлык показывает своё название и картинку; (2) очистить значения → возврат к системным; (3) «Показать ярлык = Нет» → ярлык скрыт; (4) «Запуск после установки» → приложение стартует после установки; (5) «Запуск при загрузке» → старт после перезагрузки; (6) конфигурация, не тронутая в панели, ведёт себя как до изменения (обратная совместимость) |

## 6. Выкатка и откат (`00-project-rules.md` §3.8 — прод обязателен)

1. Бэкап исходников + safety-тег образов `pre_app_shortcut_<timestamp>`.
2. `docker compose up -d --build backend` → старт обязан пройти `validate` (V51 аддитивна; типы
   `VARCHAR` + `length` — проверяются стражем до выкатки).
3. `docker compose up -d --build frontend`.
4. Пост-проверки: `backend` healthy, `/api/**` без токена → `401`, панель `200`, js-чанк = локальной сборке.
5. APK не пересобирается (клиент не менялся), но прогон на устройстве (§5) обязателен.
6. **Откат:** миграции аддитивны — вернуть предыдущие образы
   (`docker compose up -d --no-deps backend frontend`); колонки nullable, удалять не требуется.

### 6.1. Команды выкатки (для машины с доступом к контуру)

> **Из сессии агента выкатка НЕ выполнена:** Docker-демон на этой машине не запущен
> (`docker ps` → `failed to connect … dockerDesktopLinuxEngine`). Команды ниже — точные, для запуска
> на машине с доступом к `qmdm.qrity.kz`.

```powershell
cd C:\qmdm

# 1. Ревизия (для откатa) — зафиксировать хеш
git log --oneline -1

# 2. Safety-теги текущих образов (имена берём из compose, а не угадываем)
docker compose images backend
docker compose images frontend
#    → docker image tag <образ_backend>  pre_app_shortcut_<timestamp>_backend
#    → docker image tag <образ_frontend> pre_app_shortcut_<timestamp>_frontend

# 3. Backend (V51 применится на старте; обязателен успешный validate)
docker compose up -d --build backend
docker compose logs --tail=120 backend | Select-String -Pattern 'Successfully applied|Started .*Application|Schema-validation|ERROR'
docker compose ps backend

# 4. Frontend (панель)
docker compose up -d --build frontend
docker compose ps frontend

# 5. Пост-проверки контура
curl.exe -s -k -o NUL -w "%{http_code}`n" https://qmdm.qrity.kz/            # ожидается 200
curl.exe -s -k -o NUL -w "%{http_code}`n" https://qmdm.qrity.kz/api/devices # ожидается 401
```

**Откат:** `docker compose up -d --no-deps backend frontend` (вернуть помеченные образы), при необходимости
откатить код — `git checkout <хеш>`.

## 7. Риски и открытые вопросы

| Риск / вопрос | Решение |
|---|---|
| Старые APK | Поля были в DTO всегда — старые сборки их игнорируют, поведение прежнее |
| Каталог `applications.icon_url` больше не влияет на устройство | Зафиксировано в ADR-020; поле остаётся для превью в панели |
| Загрузка любых файлов в публичный `/files/**` | Существующее поведение (файлы конфигураций работают так же); в панели `accept="image/*"`; серверная проверка magic-bytes — техдолг |
| Таблица приложений станет шире | На мобильном — карточки (есть); в таблице — компактные `<select>` «Да/Нет» |
| Одно и то же приложение в разных конфигурациях | Настройка per-config — это и есть цель задачи |

## 8. Реализация (2026-12-13) — что именно изменено

| Артефакт | Изменение |
|---|---|
| `db/migration/V51__configuration_application_options.sql` | новый файл: 4 колонки + `COMMENT ON COLUMN`, `ADD COLUMN IF NOT EXISTS` |
| `model/ConfigurationApplication` | +4 поля с **явными** `@Column(name=…, length=…)` |
| `dto/ConfigurationApplicationRequest` | +`runAfterInstall`, `runAtBoot`, `iconText`, `iconUrl` |
| `dto/ApplicationInfo` | +`runAtBoot`, `iconText`, `iconUrl` |
| `util/AppIconPolicy` | новый: чистые функции нормализации названия и URL (+константы длин) |
| `mapper/ConfigurationApplicationMapper` | `runAfterInstall`/`runAtBoot` — эффективные значения (default-методы с fallback на каталог) |
| `service/ConfigurationService` | запись новых полей из запроса, нормализация, `WARN` при отклонённом URL |
| `service/DeviceService` | конфиг устройства: запуск — связь → каталог; `icon`/`iconText` — только связь |
| `test/…/AppIconPolicyTest` | новый: 6 тестов (схемы, опасные значения, мусор, длины, trim) |
| `test/…/ConfigurationAppOptionsSchemaTest` | новый страж схемы: миграция + явные `@Column` с длинами |
| `frontend/src/types/index.ts` | `ConfigurationApplicationInfo` +4 поля (документированы, `null`-ность как в DTO) |
| `frontend/src/pages/ConfigurationForm.tsx` | «Приложения и файлы»: столбцы «Название ярлыка», «Иконка», «Запуск после устан.», «Запуск при загрузке»; те же поля в мобильных карточках; типы формы и payload |
| `frontend/src/components/configuration/AppIconDialog.tsx` | новый диалог: URL + загрузка файла (`uploadFile`), превью, сброс на системную, клиентская проверка схемы |
| `frontend/src/pages/Applications.tsx` | три переключателя **убраны** (перенос) + комментарий-указатель |
| `.clinerules/03-api-contracts.md` §4.3 | строка дочерней коллекции + блок-примечание (источник значений, приоритет, обратная совместимость) |

**Проверено локально:**

| Проверка | Результат |
|---|---|
| backend `.\gradlew.bat test` | **BUILD SUCCESSFUL**, **700 тестов**, 0 падений; `ApiSurfaceSnapshotTest` — форма маршрутов не менялась (`api-surface.txt` без диффа) |
| панель `npm run typecheck:all` | без ошибок (`any` не добавлен) |
| панель `npm run lint` | без ошибок |
| панель `npm run build` | `built in 41.18s` (предупреждение о размере чанка `maplibre` — предсуществующее) |

**Выкачено и проверено на устройстве (2026-12-14):**

| Проверка | Результат |
|---|---|
| Выкатка | прод `qmdm@10.79.1.182:/home/qmdm/QMDM`, 12 файлов (md5 сверен с локальными), бэкап `/home/qmdm/appshortcut_backup_20261214-015048`, safety-теги `qmdm-backend:pre_appshortcut_20261214-015247`, `qmdm-frontend:pre_appshortcut_20261214-015247` |
| Backend | `docker compose build backend` + `up -d --no-deps`; **V51 применена** (`Successfully applied 1 migration … now at version v51`), `Started QmdmApplication in 19.9 s`, **без `Schema-validation`**, health `healthy`; колонки `run_after_install boolean`, `run_at_boot boolean`, `icon_text varchar(255)`, `icon_url varchar(1024)`; маркер `AppIconPolicy` в jar = 2 |
| Панель | `docker compose build frontend` + `up -d --no-deps`; новый чанк `ConfigurationForm-C8cvSJ3D.js` (был `-DPduL8ta`), в бандле `iconText`/`iconUrl`; публично `https://qmdm.qrity.kz/` → **200**, `/api/devices` без токена → **401** |
| Устройство `RF8N90KMN9J`: свой ярлык | Для приложения «Шумомер» задано `icon_text='Шумомер ТЕСТ'`, `icon_url=https://qmdm.qrity.kz/files/icons/probe.png` → push `configUpdated` → клиент `Configuration updated` → на домашнем экране **подпись «Шумомер ТЕСТ» и картинка-проба (magenta X)** вместо системных ✓ |
| Устройство: сброс | Те же поля → `NULL` → push → клиент вернул **системные название и иконку** ✓ (обратная совместимость подтверждена вживую) |
| Устройство: «Запуск при загрузке» | `run_at_boot=true` для «Шумомера» → перезагрузка → в 02:04:54 (и повторно в 02:13:12) лаунчер **сам стартовал `kz.qurity.shumomer/.MainActivity`** (uid лаунчера), затем вернулся на домашний экран (`autostartForeground=false`) ✓ |
| Состояние контура после выкатки | `qmdm-backend` healthy, `qmdm-frontend` up, Device Owner сохранён, MQTT `connect success!`, лаунчер на экране, значения ярлыка возвращены к системным |

**«Запуск после установки»** вживую не проверялся: он срабатывает только в момент установки приложения
(потребовалась бы переустановка «Шумомера»). Значение идёт тем же путём, что проверенный `run_at_boot`
(одна ветка `DeviceService` → одно поле DTO → один вызов `isRunAfterInstall()` в `ConfigUpdater`).

## 9. Дефект клиента, найденный при прогоне (MQTT, 2026-12-14) — предсуществующий, техдолг №50

**Симптом.** После серии идущих подряд push-обновлений конфигурации (3 сообщения `configUpdated` за ~3 минуты
на шагах проверки ярлыка и `run_at_boot`) push-канал устройства умер: клиент десятками в секунду писал
`MqttConnection connectionLost`, затем
`E QurityMDM: Reconnection loop detected! You have multiple devices with ID=test3! MQTT service stopped.`
— MQTT-сервис остановлен, следующий push до устройства **не дошёл**.

**Что подтверждено фактами (не догадка):**

| Проверка | Результат |
|---|---|
| Лог брокера (`docker logs qmdm-mosquitto`) | десятки пар «`New client connected from 10.80.14.73:NNNN as test3`» + «`Client test3 […]: disconnected: session taken over`» — **все с одного IP устройства**, один client id, ~2 подключения/сек |
| Процессы устройства (`ps -A`) | **один** процесс `kz.qurity.mdm.launcher`; второго приложения/процесса с тем же client id нет |
| APK | в этой задаче клиент **не менялся** (выкатывались только backend и панель) ⇒ дефект **предсуществующий** |
| Одиночный push после перезапуска приложения | `Got Push Message, type configUpdated` → `Configuration updated`, цикла нет; takeovers в брокере за 90 с = **0** |
| Две перезагрузки устройства | цикл **не** воспроизводится: `connect fail` → `disconnect()` → `connect success!`, канал стабилен |
| Восстановление | `kill -9` процесса лаунчера → автоперезапуск → `MqttConnection connect success!` (один client id) |

**Причина (по коду).** Каждое завершение обновления конфигурации вызывает
`ConfigUpdater.setupPushService()` → `PushNotificationMqttWrapper.connect()`. Повторный `connect()` поверх живого
соединения создаёт вторую сессию с тем же client id (`deviceId`); брокер «перехватывает» сессию
(`session taken over`), Paho переподключается, цикл раскручивается и срабатывает внутренний предохранитель
(`CONNECTION_LOOP_CRITICAL_COUNT = 15` подключений/мин) → MQTT глушится до перезапуска приложения.

**Цена.** До перезапуска приложения устройство не получает push (команды приходят только 15-минутным опросом).
Сообщение «You have multiple devices with ID=…» **вводит в заблуждение**: второго устройства нет — дублируются
соединения одного клиента.

**Направление исправления (отдельная задача; требует выкатки APK):**
1. не переподключаться, если уже подключено **и** параметры (host, port, keepalive, `pushOptions`) не изменились;
2. предохранитель от цикла должен различать «шторм подключений одного устройства» и «два устройства с одним id»
   (например, по числу разных remote-портов/сессий) — иначе диагностика уводит не туда;
3. снимать залипшее состояние без полного перезапуска приложения (перезапуск MqttService).

**Оперативное правило до устранения:** если в журнале устройства появилось `Reconnection loop detected` —
перезапустить приложение лаунчера (или перезагрузить устройство).


