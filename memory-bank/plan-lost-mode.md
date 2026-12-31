# Спецификация: режим «Потеряно» (Lost Mode) — анти-кража

**Версия:** 1.0 · **Дата:** 2026-12-30 · **Тип:** внутренний Tech Spec (режим В скилла `tech-spec-writer`)
**Статус реализации:** ✅ **РЕАЛИЗОВАНО, ПРОВАЛИДИРОВАНО СТАТИКОЙ (2026-12-30).** Backend +
Android-клиент + панель; миграция V66 + страж; Contract Guard (LM1–LM3 в `api-surface.txt`).
Валидация: backend `test` — BUILD SUCCESSFUL (вкл. `LostModePolicyTest`, `DeviceLostModeSchemaTest`,
`ApiSurfaceSnapshotTest`); Android `:app:testMasterReleaseUnitTest` + `:app:assembleMasterRelease` (R8)
+ `:app:lintMasterRelease` — см. `progress.md`; панель `typecheck:all` + `lint` + `build` — ✓.
**Осталось:** прогон на устройстве `RF8N90KMN9J` и выкатка на прод (по `00 §3.8`).
**Решение:** `memory-bank/adr-035-lost-mode.md`
**Слои:** БД (Flyway **V66**) · backend (Spring Boot) · Android-клиент (`kz.qurity.mdm.launcher`) · панель (React/TS)

---

## 1. Задача и требования

**Проблема.** Корпоративное Android-устройство утеряно или украдено, а администратору нечем
реагировать: нет режима «потеряно», нет экрана возврата, нет форсированного слежения, нет сирены.

**Требования (проверяемые):**

| # | Требование | Критерий проверки |
|---|---|---|
| L1 | Активация режима — per-device, из панели | `POST /api/devices/{deviceId}/lost-mode` → `200`; в БД `devices.lost_mode=true`; в списке устройств бейдж «Потеряно» |
| L2 | Устройство **блокируется**, показывая **контакты для возврата** | на `RF8N90KMN9J`: экран блокировки с текстом и телефоном/email; лаунчер отвечает только на снятие с сервера |
| L3 | Экран «Потеряно» **переживает ребут** | после `reboot` устройство снова показывает контактный экран (durable-поле `ServerConfig.lostMode`) |
| L4 | Тайный админ-жест **не работает** | 5 тапов по логотипу не открывают диалог пароля при активном Lost |
| L5 | **Форсированное слежение** | при активном Lost клиент шлёт фиксы чаще (интервал ~10–15 с), панель показывает свежие точки на карте |
| L6 | **Сирена** включается/останавливается | `PLAY_SIREN` → громкий звук на макс. громкости; `STOP_SIREN` → тишина |
| L7 | **Экстренные команды** доступны | `WIPE_DEVICE` (стирание), `RESET_PASSWORD` (сброс пароля) отправляются и исполняются |
| L8 | Снятие режима возвращает штатный режим | `DELETE /api/devices/{deviceId}/lost-mode` → Lost-экран закрыт, лаунчер работает, слежение вернулось к обычному |
| L9 | Обратимость | снятие Lost не «залипает»: после снятия `devices.lost_mode=false`, экран не возвращается |
| L10 | Активация — **только `ROLE_ADMIN`** + подтверждение + аудит | OPERATOR/VIEWER → `403`; в аудите запись `LOST_MODE` |
| L11 | Обратная совместимость | старый APK поле `lostMode` игнорирует; контур `/rest/**` только аддитивные изменения |
| L12 | Секреты/текст контактов не в логах | `RemoteLogger` — только факт и `deviceId`; текст сообщения не пишется |

**Известные ограничения (вне гарантий).** «Real-time» ограничен батареей/связью; выключенное или
офлайн-устройство фиксы не шлёт. Сирену поверх lock task проверяем на устройстве.

---

## 2. Решения и границы

Все ключевые решения и отклонённые альтернативы — **ADR-035**. Кратко:

| Тема | Решение |
|---|---|
| Состояние | per-device (`devices.lost_*`), НЕ поле конфигурации |
| Доставка | push `lostModeChanged` (сразу) + поле `ServerConfig.lostMode` (durable) |
| Экран | `LOCK_REASON_LOST` в `LockActivity` (не новая Activity) |
| Закрытие | только `ACTION_CLOSE_LOST_LOCK` |
| Админ-жест | отключён при Lost |
| Геолокация | форсаж существующего `LocationService` (чистая `LostModePolicy`) |
| Сирена | новые `PLAY_SIREN`/`STOP_SIREN` |
| Wipe/reset | существующие команды |
| Активация | опасная операция: `ROLE_ADMIN` + подтверждение + аудит |

---

## 3. Данные (Flyway V66)

**Следующий свободный номер — V66** (последняя применённая — `V65__configuration_uninstall_unlisted_apps.sql`).
Файл `backend/src/main/resources/db/migration/V66__device_lost_mode.sql`:

```sql
ALTER TABLE devices
    ADD COLUMN IF NOT EXISTS lost_mode BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS lost_message VARCHAR(500),
    ADD COLUMN IF NOT EXISTS lost_contact_phone VARCHAR(64),
    ADD COLUMN IF NOT EXISTS lost_contact_email VARCHAR(255),
    ADD COLUMN IF NOT EXISTS lost_activated_at TIMESTAMP WITHOUT TIME ZONE,
    ADD COLUMN IF NOT EXISTS lost_activated_by VARCHAR(255);

COMMENT ON COLUMN devices.lost_mode IS 'Режим «Потеряно» (анти-кража): блокировка + возврат + слежение';
```

Правила те же, что у V59–V65: колонки nullable/с дефолтом, тип задан явно, имена — явным
`@Column(name=…)` (сверка типа в `ddl-auto: validate`), миграция аддитивная (откат кода её не требует).
Тест-страж: `test/.../model/DeviceLostModeSchemaTest.java` (колонки **и типы**).

---

## 4. Контракты API

### 4.1. Панель (`/api/**`, JWT + authority) — только `ROLE_ADMIN` на активацию

| # | Метод | Путь | Запрос | Ответ | Коды |
|---|---|---|---|---|---|
| LM1 | GET | `/api/devices/{deviceId}/lost-mode` | — | `LostModeDto` | `200`; `404` — устройства нет |
| LM2 | POST | `/api/devices/{deviceId}/lost-mode` | `LostModeRequest` (`@Valid`) | `LostModeDto` | `200`; `403` — не ADMIN; `400` — нет ни одного контакта; `404` |
| LM3 | DELETE | `/api/devices/{deviceId}/lost-mode` | — | `LostModeDto` | `200`; `403` — не ADMIN; `404`. **Идемпотентно** (снятие не-активного → `200`, `enabled=false`) |

**`LostModeDto`** (`dto/lost/`): `deviceId`, `enabled` (Boolean), `message`, `contactPhone`,
`contactEmail`, `activatedAt` (ISO, без зоны), `activatedBy` (логин). **Секретов нет.**

**`LostModeRequest`** (`@Valid`): `message` (`@Size(max=500)`), `contactPhone` (`@Size(max=64)`),
`contactEmail` (`@Size(max=255)`), `ttlHours` (`@Min(1)`, `@Max(720)`, дефолт 168 = 7 суток —
сколько режим действует до авто-снятия; `0`/`null` — без авто-снятия). Санитизация — `LostModePolicy`.

### 4.2. Контур устройств (`/rest/**`, HMAC) — аддитивно

Контур устройств **меняется только добавлением поля** в уже существующий `ServerConfig`
(новых маршрутов нет) — доставка режима идёт по конфигурации, как блокировка сегодня.

**`dto/hmdm/ServerConfig.lostMode`** (вложенный `LostModeConfig`): `enabled` (Boolean), `message`
(String), `contactPhone` (String), `contactEmail` (String). Заполняется при `lost_mode=true`, иначе
`null` (поле отсутствует — старое поведение).

### 4.3. Push-типы (MQTT/REST)

| `messageType` | Назначение | `payload` |
|---|---|---|
| `lostModeChanged` | режим включён/выключен — устройство перечитывает конфигурацию сразу | `null` |
| `playSiren` | воспроизвести сирену | `{"durationSec": <int>}` (опц., дефолт 60) |
| `stopSiren` | остановить сирену | `null` |

Команда `CLEAR_LOST_MODE` транслируется в `lostModeChanged` (устройство перечитывает конфигурацию,
в которой `lostMode` уже `null`/`enabled=false`).

### 4.4. Contract Guard

Форма маршрутов расширяется **тремя добавлениями** (LM1–LM3). После правки —
`.\gradlew.bat updateApiSnapshot`; дифф `backend/api/api-surface.txt` — **только добавления**.

---

## 5. Backend — правки по файлам

| # | Файл | Правка |
|---|---|---|
| 5.1 | `resources/db/migration/V66__device_lost_mode.sql` | **новый** (см. §3) |
| 5.2 | `model/Device.java` | 6 полей: `lostMode` (`@Column(name="lost_mode", nullable=false)`), `lostMessage` (`length=500`), `lostContactPhone` (`length=64`), `lostContactEmail` (`length=255`), `lostActivatedAt`, `lostActivatedBy` (`length=255`) |
| 5.3 | `model/Command.java` | `CommandType.PLAY_SIREN`, `STOP_SIREN`, `CLEAR_LOST_MODE` |
| 5.4 | `service/lost/LostModePolicy.java` | **чистая**: `sanitize(message/phone/email)` (trim, управляющие символы, лимиты), `hasContact(...)` (хотя бы один контакт), `clampTtl(hours)`, `describeForLog` (без значений) |
| 5.5 | `dto/hmdm/ServerConfig.java` + вложенный `LostModeConfig` | поле `lostMode`, заполняется mapper-ом |
| 5.6 | `service/ServerConfigMapper.java` (или `DeviceService.getHmdmConfigForDevice`) | `if (device.getLostMode()) config.setLostMode(new LostModeConfig(true, msg, phone, email))` |
| 5.7 | `service/DeviceService.java` | `toPushMessage`: `PLAY_SIREN→playSiren` (+payload `durationSec`), `STOP_SIREN→stopSiren`, `CLEAR_LOST_MODE→lostModeChanged`; методы `activateLostMode(deviceId, req, actor)` / `deactivateLostMode(deviceId, actor)` (записи в транзакции + `publishConfigUpdatedAfterCommit` после коммита, `§6a.4`); `awaitsDeviceConfirmation` не расширяем (Lost доставляется конфигурацией) |
| 5.8 | `controller/DeviceController.java` | LM1/LM2/LM3; `@PreAuthorize("hasRole('ADMIN')")` на LM2/LM3; `@PreAuthorize("hasAuthority('device:read')")` на LM1; аудит без значений |
| 5.9 | `service/AuditService.java` | `ACTION_LOST_MODE = "LOST_MODE"`; `details = {enabled, hasPhone, hasEmail}` (без текста/контактов) |
| 5.10 | `dto/lost/LostModeDto.java`, `LostModeRequest.java` | новые DTO панели |
| 5.11 | `security/SecurityConfig` | правило для `/api/devices/**` уже покрывает маршруты; дополнительно `@PreAuthorize` (двойная защита, как у D20) |
| 5.12 | `test/.../model/DeviceLostModeSchemaTest.java` | страж миграции (колонки + типы) |
| 5.13 | `test/.../service/lost/LostModePolicyTest.java` | JVM-тесты санитизации/валидации/TTL/маскирования |

---

## 6. Android-клиент — правки по файлам

| # | Файл | Правка |
|---|---|---|
| 6.1 | `json/ServerConfig.java` + вложенный `LostModeConfig` | поле `lostMode` (под R8-keep `launcher/json/**`) |
| 6.2 | `json/PushMessage.java` | `TYPE_LOST_MODE_CHANGED="lostModeChanged"`, `TYPE_PLAY_SIREN="playSiren"`, `TYPE_STOP_SIREN="stopSiren"` |
| 6.3 | `util/LostModePolicy.java` | **чистая** (JVM-тесты): `isActive(ServerConfig)`, `contactLines(ServerConfig)` (что показывать), `isAdminGestureAllowed(reason)` (false при Lost), `locationSubscription(...)` (агрессивные интервал/точность/заморозка), `sirenDuration(payload)` |
| 6.4 | `Const.java` | `ACTION_CLOSE_LOST_LOCK`, `ACTION_SIREN_STATE` (опц.), extras |
| 6.5 | `ui/LockActivity.java` | `LOCK_REASON_LOST`; показ блока контактов; `registerSecretTap` не вызывается при Lost; закрытие только по `ACTION_CLOSE_LOST_LOCK`; метод `buildLostMessage(...)` |
| 6.6 | `res/layout/activity_lock.xml` (+ strings `values`/`values-ru`) | блок «Верните устройство» (скрыт вне Lost): сообщение + телефон + email |
| 6.7 | `ui/MainActivity.java` | решение показать Lost-экран (`isLostModeRequiredByConfig` → `LOCK_REASON_LOST`); `hideLostLockScreen` шлёт `ACTION_CLOSE_LOST_LOCK`; запуск/стоп форсированного трекинга |
| 6.8 | `service/LocationService.java` | Lost-режим: агрессивная подписка через `LostModePolicy.locationSubscription(...)` (переопределяет обычные настройки) |
| 6.9 | `util/SirenPlayer.java` | **новый**: сирена (MediaPlayer/RingtoneManager, `STREAM_ALARM`, макс. громкость), TTL, `stop()`; идемпотентность |
| 6.10 | `worker/PushNotificationProcessor.java` | ветки `playSiren`/`stopSiren`/`lostModeChanged` (+ `CLEAR_LOST_MODE` как `configUpdated`); siren выполним в Direct Boot; `isLockedBootSupported` дополнить `TYPE_PLAY_SIREN`/`TYPE_STOP_SIREN` |
| 6.11 | `helper/ConfigUpdater.java` | `applyLostModePolicy()` вызывается из `updatePolicies()` (идемпотентно; запуск/стоп форсажа + сигнал закрытия Lost-экрана при снятии) |
| 6.12 | `app/src/main/AndroidManifest.xml` | добавить `android.permission.MODIFY_AUDIO_SETTINGS` (**сейчас отсутствует**); прочие foreground-разрешения уже есть |
| 6.13 | `test/.../util/LostModePolicyTest.java` | JVM-тесты политики |

**R8.** Вложенный `LostModeConfig` лежит внутри `ServerConfig` (пакет `launcher/json/**`) — keep-правило
уже действует, новых правил не требуется. `SirenPlayer` — прямые вызовы, keep не нужен.

---

## 7. Панель (React/TS) — правки по файлам

| # | Файл | Правка |
|---|---|---|
| 7.1 | `types/index.ts` | `Device.lostMode?`, `lostMessage?`, `lostContactPhone?`, `lostContactEmail?`, `lostActivatedAt?`, `lostActivatedBy?`; `CommandType += 'PLAY_SIREN'\|'STOP_SIREN'`; `LostMode`/`LostModeRequest` типы |
| 7.2 | `api/devices.ts` | `useLostMode(deviceId)`, `useActivateLostMode`, `useDeactivateLostMode` |
| 7.3 | `components/devices/LostModeCard.tsx` | **новый**: активация (сообщение + телефон + email + TTL), снятие, экстренные кнопки (Сирена / Сброс пароля / Стирание), подтверждение опасного действия (нативный `<dialog>`) |
| 7.4 | `pages/DeviceDetail.tsx` | подключить `LostModeCard`; быстрые действия |
| 7.5 | `pages/Devices.tsx` / `components/DevicesTable.tsx` | бейдж «Потеряно» в списке |
| 7.6 | Modern Web Guidance | перед `LostModeCard` — `npx.cmd -y modern-web-guidance@latest search "confirmation dialog"` → `retrieve` |

**Сирена в панели** = существующий `POST /api/devices/{deviceId}/commands {type:'PLAY_SIREN'|'STOP_SIREN'}`
(D7, `command:send`). Стирание/сброс — тоже D7 с существующими типами.

---

## 8. Безопасность (`04-security-mdm.md`)

1. **Активация/снятие Lost — `ROLE_ADMIN`** (URL-правило + `@PreAuthorize`): блокирует устройство
   и включает слежение (§3.1).
2. **Подтверждение в UI панели** — обязательный `<dialog>` (что произойдёт).
3. **Аудит `LOST_MODE`** — `details = {enabled, hasPhone, hasEmail}`; **текст и контакты не пишутся**
   (§7).
4. **Логи устройства** — только факт («Lost mode active/inactive»), без контактов
   (`04-security-mdm.md` §1.2).
5. **Сирена** — звук поверх lock task, не утечка данных; останавливается пользователем-админом с сервера.
6. **Wipe/reset** — существующие правила (ROLE_ADMIN + подтверждение) не ослабляются.

---

## 9. Матрица трассируемости

| Требование | Реализация | Испытание | Критерий |
|---|---|---|---|
| L1 | LM2 + `devices.lost_*` | Панель: активировать на `RF8N90KMN9J` | `200`, бейдж «Потеряно» |
| L2 | `LostModeConfig` → `LockActivity` (контакты) | На устройстве: активация | Контактный экран показан |
| L3 | durable `ServerConfig.lostMode` | `adb reboot` | Экран возвращается после загрузки |
| L4 | `LostModePolicy.isAdminGestureAllowed` | 5 тапов по логотипу в Lost | Диалог не открывается |
| L5 | `LocationService` форсаж | Лог `Request location updates` + точки на карте | Интервал ~10–15 с |
| L6 | `PLAY_SIREN`/`STOP_SIREN` + `SirenPlayer` | Отправка команд | Звук есть/нет |
| L7 | существующие `WIPE_DEVICE`/`RESET_PASSWORD` | Отправка из Lost-карточки | Команды исполняются |
| L8/L9 | LM3 + `ACTION_CLOSE_LOST_LOCK` | Снятие Lost | Экран закрыт, лаунчер работает |
| L10 | `@PreAuthorize` + аудит | OPERATOR/VIEWER → `403`; аудит | Отказ + запись |
| L11 | аддитивный контур | Старый APK на новом сервере | Ошибок нет |
| L12 | `LostModePolicy.describeForLog` | Просмотр логов | Контактов/текста нет |

---

## 10. Проверки и выкатка

1. **Backend:** `compileJava` + `updateApiSnapshot` (дифф — только добавления) + `test` → BUILD SUCCESSFUL.
2. **Android:** `:app:testMasterReleaseUnitTest` + `:app:lintMasterRelease` + `:app:assembleMasterRelease`
   (R8; сверка `configuration.txt` — нет активного `-dontoptimize`).
3. **Панель:** `typecheck:all` + `lint` + `build`.
4. **Выкатка прод `qmdm.qrity.kz` (`00 §3.8`):** бэкап + тег `pre_*` → Flyway **V66** →
   `docker compose up -d --build backend frontend` → пост-проверки (`healthy`, `/api/**` **401**, панель **200**, чанк совпал).
5. **Прогон на `RF8N90KMN9J`:** активация Lost → экран+контакты+частые фиксы; админ-жест не работает;
   сирена вкл/выкл; wipe/reset-подтверждения; снятие Lost возвращает лаунчер; **0 FATAL**.
6. Обновить `memory-bank/activeContext.md` и `progress.md`.

---

## 10a. Расширение (2026-12-31): сирена «звук + фонарик + вибрация» и фикс задержки экрана потери

**Источник:** замечания владельца после прогона на `RF8N90KMN9J` (панельный id `test3`):
(1) «сирена не работает» — фактически звук тревоги играет **один раз** коротким файлом
(`Ringtone.setLooping(0)`), а не как непрерывная сирена; (2) «экран блокировки активировался
с 5–6 попыток»; (3) новая функция — **мигание фонариком** и **вибро-сигнал** вместе со звуком.

### 10a.1. Требования (проверяемые)

| # | Требование | Критерий проверки |
|---|---|---|
| S1 | Сирена — **непрерывный громкий звук** до TTL/остановки | на `test3` после `PLAY_SIREN` звук идёт **непрерывно** всё время TTL (не один короткий сигнал) |
| S2 | **Мигание фонариком** синхронно с сиреной | вспышка камеры мигает (вкл/выкл) в цикле, пока сирена активна; по `STOP_SIREN`/TTL фонарик **гаснет** |
| S3 | **Вибрация** синхронно с сиреной | вибро-паттерн повторяется, пока сирена активна; по `STOP_SIREN`/TTL вибрация **прекращается** |
| S4 | Полная остановка идемпотентна | `STOP_SIREN` глушит звук+фонарик+вибро; повторный вызов — no-op |
| S5 | Деградация без падения | нет фонарика/вибратора/права — компонент пропускается (`WARN`), остальные работают; приложение не падает |
| S6 | Экран потери показывается **с 1–2 попыток** | на `test3` активация Lost → `LockActivity` появляется сразу (не 5–6 раз) |

### 10a.2. Решения

| Тема | Решение |
|---|---|
| Звук | заменить `Ringtone` (одноразовый) на **`MediaPlayer`** c `setLooping(true)`, `STREAM_ALARM`, громкость на максимум; источник — `RingtoneManager.getDefaultUri(TYPE_ALARM)` (fallback `TYPE_RINGTONE`/`TYPE_NOTIFICATION`); при отсутствии — синтетический тон `ToneGenerator` |
| Фонарик | `CameraManager.setTorchMode(cameraId, on/off)` по циклу `Handler` (период ≈ 300–400 мс); выбор камеры — с `FLASH_INFO_AVAILABLE`; **права не требуются** для torch |
| Вибрация | `Vibrator.vibrate(VibrationEffect, …)` повторяющимся паттерном; право `android.permission.VIBRATE` (normal) |
| Синхронизация | один `Handler` главного потока: «тик» переключает фонарик и запускает/останавливает вибро-волну; звук — непрерывный поток (loop) |
| Единая точка | всё в `util/SirenPlayer` (уже единая точка); новые приватные компоненты `FlashlightBlinker`, `VibrationLoop` |
| Манифест | добавить `android.permission.VIBRATE` (torch — без права) |
| Панель | текст подтверждения сирены дополнить: «звук + мигание фонариком + вибрация» (без новых маршрутов) |

**Дефект S6 (5–6 попыток).** Причина — соревнование путей показа/закрытия `LockActivity` в
`MainActivity` (`showContent`→`showLostModeScreen` при каждом `onResume`/синхронизации) в сочетании с
`lockTaskMode="always"`; неудачный старт не помечался успешным и повторялся. Решение: показать экран
через тот же идемпотентный путь, что admin-блокировка (`lockScreenShown` + запуск `LockActivity`), убрать
искусственную задержку (debounce применять только к **повторному** старту, а первый — немедленно), и не
сбрасывать `lockScreenShown` при закрытии экрана без разблокировки, пока Lost активен.

### 10a.3. Слои

| # | Файл | Правка |
|---|---|---|
| 1 | `util/SirenPlayer.java` | `MediaPlayer` loop + фонарик-блинкер + вибро-луп; идемпотентный `stop` |
| 2 | `app/src/main/AndroidManifest.xml` | `android.permission.VIBRATE` |
| 3 | `ui/MainActivity.java` | фикс задержки Lost-экрана (S6) |
| 4 | `frontend/src/components/devices/LostModeCard.tsx` | текст подтверждения сирены |

**Контур `/rest/**`, backend, БД — не меняются** (команда `PLAY_SIREN` и её payload уже есть).
Форма маршрутов API не меняется → `api-surface.txt` без диффа.

### 10a.4. Испытания

Прогон на `RF8N90KMN9J` (`test3`): `PLAY_SIREN` → звук непрерывно + мигает фонарик + вибрация;
`STOP_SIREN` → всё прекращается; повтор `STOP_SIREN` — без ошибок; активация Lost → экран с 1–2 попыток;
логи — только факты (без секретов); **0 FATAL**.

---

## 11. Открытые вопросы

1. Сирена **вне** Lost Mode (отдельной командой) — разрешать? В спецификации заложена как доступная
   только через Lost-карточку (`command:send` технически позволяет и вне — при необходимости ограничим).
2. Авто-снятие по TTL (`ttlHours`) — реализуем как поле, но серверный планировщик авто-снятия —
   опционально (в MVP: TTL хранится, но снятие — вручную; авто-снятие — Phase 3).



