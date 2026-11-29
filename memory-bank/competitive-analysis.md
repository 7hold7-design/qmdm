# Competitive Analysis — QMDM vs SOTI MobiControl / SafeMobile

> Сравнительный анализ функционала QMDM с коммерческими MDM/EMM-платформами и план
> закрытия пробелов. Прикладной документ: из него вытекает roadmap (`progress.md` §5).
>
> **Источники:** официальный сайт SOTI (soti.net — `SOTI MobiControl`, `SOTI XSight`,
> Android Management) — получено напрямую; Wikipedia (`Mobile device management`,
> `Enterprise mobility management`) — типовой набор функций MDM/EMM.
> **Ограничение:** официальные страницы SafeMobile (`safemobile.ru`) в момент анализа
> были недоступны (fetch failed / 404), поэтому SafeMobile оценивается обобщённо
> (российский EMM/MDM для Android и ОС Аврора). Матрицу SafeMobile следует сверить
> с вендором перед приоритезацией.
>
> **Последнее обновление:** 2026-11-16

---

## 1. Функционал QMDM на момент анализа (по фактическому коду)

| Домен | Реализовано |
|---|---|
| Enrollment | QR-provisioning (`DeviceQrController` + `ApkSignatureService`), авто-назначение дефолтной конфигурации, HMAC-SHA256, строгий режим на проде |
| Устройства | CRUD, статусы `PENDING/ACTIVE/SUSPENDED/RETIRED`, `properties` JSONB, CSV-import, bulk-группы, `lastSeen` |
| Конфигурации | ~80 плоских полей + коллекции `applications`, `applicationSettings`, `files`, `actions`, `loggingRules`; WiFi-provisioning; настройки detailed info |
| Приложения | Каталог + `application_versions` (universal/arm64/armeabi/x86/x86_64), SHA-256 подпись, раздача `/files/**` |
| Команды | `INSTALL/UNINSTALL/UPDATE_APP`, `LOCK/UNLOCK`, `WIPE`, `REBOOT`, `RESET_PASSWORD`, `UPDATE_CONFIGURATION`, `GET_DEVICE_INFO`, `CLEAR_APP_DATA`, `ENABLE/DISABLE_KIOSK_MODE`; MQTT + short/long-polling; опасные — `ROLE_ADMIN` + `log.warn("AUDIT: …")` |
| Kiosk | Lock-task, `mainApp`, блокировка Recents / статус-бара / сенсорных кнопок, user restrictions (`DISALLOW_*`) |
| Политики устройства | screenshots, brightness, volume, screen timeout, orientation, timezone, password mode, USB storage, safe boot, proxy, CA-cert из assets |
| Телеметрия | Remote logs (`device_log`), DetailedInfo (Worker 15 мин + ретеншен-джоб), Dashboard-статистика, `/actuator/prometheus` |
| Геолокация | Клиент выгружает ✅ → сервер сохраняет ✅ (с 2026-11-14, миграция V22) |
| Панель | Dashboard, Devices, DeviceDetail (**трек на карте**, вкладки), Configurations (6 табов), Applications, DeviceLogs, PushMessages, Groups, Login, Audit, Reports, **Settings**, Users |
| Безопасность | JWT + роли + authorities, HMAC-SHA256, BCrypt, Mosquitto `allow_anonymous false`, CORS-сужение |
| Android | Лаунчер, Direct Boot, WorkManager (`AsyncTask` = 0), MQTT, миграция сервера, primary/secondary, lib AAR |

---

## 2. Матрица сравнения

| Категория | SOTI MobiControl | SafeMobile (обобщённо) | QMDM | Статус |
|---|---|---|---|---|
| Мульти-ОС (iOS/Windows/Linux/IoT) | ✅ Android, Apple, Windows, Linux, принтеры | ⚠️ Android + Аврора | ❌ только Android | ❌ нет |
| Мульти-тенант (MSP) | ✅ | ✅ | ❌ single-server | ❌ вне scope |
| Enrollment: Zero-touch / Knox / ABM | ✅ | ⚠️ | ⚠️ только QR + `dpm set-device-owner` | ⚠️ частично |
| Work Profile / BYOD / COPE / COBO | ✅ | ⚠️ | ❌ только full-device (Device Owner) | ❌ нет |
| Managed Google Play | ✅ | ⚠️ | ❌ свой каталог APK | ❌ нет |
| **Remote control экрана** | ✅ (+ SOTI XSight) | ✅ | ❌ | ❌ **нет** |
| Remote file manager / shell | ✅ | ⚠️ | ❌ | ❌ нет |
| **Геолокация / geo-asset tracking** | ✅ | ✅ | ✅ хранение точек + список/последняя (геозон нет) | ⚠️ частично |
| **Compliance / отчёты соответствия** | ✅ | ✅ | ❌ | ❌ **нет** |
| **Отчёты (inventory/commands/logs/audit)** | ✅ | ✅ | ✅ CSV-экспорт (2026-11-14) | ✅ есть |
| **Аудит-лог действий администратора** | ✅ | ✅ | ✅ `/api/audit` + UI (2026-11-14) | ✅ есть |
| Certificate / VPN / encryption policy | ✅ | ✅ | ✅ **реализовано 2026-11-22 (G9)**: публичные CA из панели, требование шифрования (проверка), VPN always-on/lockdown | ✅ есть |
| Content management (secure browser/hub) | ✅ (SOTI Hub/Surf) | ⚠️ | ❌ | ❌ нет |
| FOTA / OS-update / patch | ✅ (Zebra FOTA, XTreme Hub) | ⚠️ | ⚠️ `systemUpdatePolicy` | ⚠️ частично |
| Оптимизация доставки (распределённые сети) | ✅ (XTreme Hub) | ⚠️ | ❌ | ❌ нет |
| IoT / периферия / принтеры | ✅ (SOTI Connect) | ⚠️ | ❌ | ❌ нет |
| Low-code автоматизация / AI-ассистент | ✅ (SOTI Snap, Stella) | ❌/~ | ❌ | ❌ нет |
| LDAP/AD/SSO, SIEM-интеграции | ✅ | ✅ | ❌ (JWT локально) | ❌ нет |
| Геозоны / алёрты по событиям | ✅ | ✅ | ❌ (метрики есть, алертов нет) | ❌ нет |
| **Kiosk / lockdown** | ✅ (Lockdown, immersive, sensor/keyboard lock) | ✅ | ✅ lock-task + restrictions | ✅ паритет |
| **Команды wipe/lock/reboot/reset PIN** | ✅ | ✅ | ✅ + `ROLE_ADMIN` + подтверждение | ✅ есть |
| **Группы / конфигурации / приложения** | ✅ | ✅ | ✅ | ✅ есть |
| **Remote logs** | ✅ | ✅ | ✅ | ✅ есть |

---

## 3. Gap-анализ

| # | Пробел | Ценность | Сложность | Приоритет | Статус |
|---|---|---|---|---|---|
| G1 | Геолокация на сервере + карта точек | Высокая | Низкая | P0 | ✅ закрыто (V22 — хранение; **D16 + Leaflet — трек на карте, 2026-11-16**) |
| G2 | Аудит-лог (кто/что/когда) | Высокая | Низкая-средняя | P0 | ✅ закрыто (V23) |
| G3 | Отчёты (inventory/commands/logs/audit) | Высокая | Низкая | P0 | ✅ закрыто |
| G4 | Compliance-политики + статус «соответствует» | Высокая | Средняя | P1 | ⏳ запланировано |
| G5 | Геозоны + алёрты (вход/выход) | Средняя | Средняя | P1 | ⏳ запланировано |
| G6 | Алерты по событиям (offline / failed command) | Средняя | Средняя | P1 | ⏳ запланировано |
| G7 | Ротация `device_log` + Grafana-дашборды | Средняя | Низкая-средняя | P1 | ✅ **закрыто**: ретеншен — 2026-11-22 (единый раздел «Хранение данных»); **Grafana-дашборды + метрики — 2026-11-23** (Prometheus `/actuator/prometheus` под Basic/MONITORING, профиль `monitoring`, дашборд из 13 панелей; `techContext.md` §3.3c) |
| G8 | Remote support: screenshot + remote file list | Средняя | Средняя | P1 | ⏳ запланировано |
| G9 | Certificate / VPN / encryption policy | Высокая | Высокая | P2 | ✅ **закрыто 2026-11-22 (G9)**: CA из панели, шифрование (требование+проверка), VPN always-on/lockdown; `adr-005` |
| G10 | Полный Remote Control экрана | Средняя | Очень высокая | P2 | ⏳ запланировано |
| G11 | Work Profile / BYOD | Средняя | Очень высокая | P2 | ⏳ запланировано |
| G12 | Managed Google Play, LDAP/AD, SSO, мульти-тенант, iOS/Windows | — | — | — | вне scope |
| G13 | Версионирование API `/v1` | Средняя | Средняя | P1 | ⏳ запланировано |

---

## 4. Реализовано в Спринте A (2026-11-14)

### A1. Геолокация (техдолг №19 закрыт)
- Миграция `V22__create_device_locations.sql`: таблица `device_locations`, индексы `(device_id, ts DESC)`, `(received_at)`.
- `model/DeviceLocation`, `repository/DeviceLocationRepository`, `service/LocationService`
  (лимит пачки, валидация координат/времени, 403 для неизвестного устройства).
- `HmdmPublicApiController.sendLocations` сохраняет данные вместо `log.info`.
- `GET /api/devices/{deviceId}/locations` (пагинация) и `.../locations/latest`.
- `LocationRetentionJob` (@Scheduled 04:00, по `configurations.detailed_info_retention_days`).
- Frontend: `api/locations.ts`, вкладка «Геолокация» в `DeviceDetail` (последняя точка,
  ссылка на OpenStreetMap, таблица истории).

> **Обновление 2026-11-16 (P0-доработка A1):** карта точек реализована — **Leaflet 1.9.4**
> (растровые тайлы; `react-leaflet` отклонён из-за лицензии Hippocratic-2.1), эндпоинт трека
> **D16** `GET /api/devices/{deviceId}/locations/track` (фильтр по `ts`, окно ≤ 31 суток,
> `maxPoints [2,2000]` + прореживание, кап чтения 20 000 строк), панель `DeviceTrackPanel`
> с выбором периода. Источник тайлов задаётся **в рантайме** (раздел «Настройки»,
> `GET`/`PUT /api/settings/map`, таблица `app_settings` — миграция **V24**), по умолчанию —
> внешний OpenStreetMap; смена URL карты не требует пересборки frontend. См. `activeContext.md`
> §0.0.47–0.0.48, `.clinerules/03-api-contracts.md` D16 + §4.8.

### A2. Аудит-лог
- Миграция `V23__create_audit_log.sql`.
- `model/AuditLog`, `AuditLogRepository`, `AuditService.record(...)` (`REQUIRES_NEW`: ошибка
  аудита не роняет бизнес-операцию; JSONB `details`, IP из запроса, username из SecurityContext).
- `GET /api/audit` (только `ROLE_ADMIN`) с фильтрами и пагинацией.
- Запись покрывает: CRUD устройств, команды, bulk/import, CRUD конфигураций, групп,
  приложений, push `/send`, подтверждения reset/reboot/password с устройства.
- **Секреты в аудит не пишутся** (`04-security-mdm.md` §7).
- Frontend: `api/audit.ts`, страница `/admin/audit`.

### A3. Отчёты
- `ReportService` + `GET /api/reports/{inventory,commands,logs-summary,audit}` — CSV
  (UTF-8 BOM, экранирование), `device:read` (audit — `ROLE_ADMIN`).
- Frontend: `api/reports.ts`, страница `/reports` (выбор периода, скачивание CSV).

---

## 5. План по остальным пробелам

### Спринт B (P1)
1. **Compliance-политики** — поля в `Configuration` (`requireEncryption`, `minPasswordLength`,
   `requireScreenLock`, `minAndroidVersion`, `blockUsbDebugging`, `offlineTimeoutMins`,
   `requireGpsOn`) → `DeviceDTO.complianceStatus` / `complianceViolations`, вычисление из
   последнего detailed info; фильтр «Несоответствующие».
2. **Геозоны + алёрты** — `geofences`, `geofence_devices`, `GeofenceMonitorJob`, `alerts`,
   канал уведомлений (email/webhook — требуется решение владельца).
3. **Remote support** — команды `REQUEST_SCREENSHOT` / `LIST_FILES` / `PULL_FILE`
   (whitelist директорий, защита от path traversal), `ScreenshotWorker` на клиенте.
4. **Ротация `device_log`** (`DeviceLogRetentionJob`) + Grafana поверх `/actuator/prometheus`.
5. **Версионирование API** — `/api/v1/**` с сохранением старых путей (обратная совместимость).

### Спринт C (P2, отдельное проектирование)
1. Certificate management + VPN-профиль + `setStorageEncryption`.
2. Полный Remote Control экрана (MediaProjection + accessibility) — только по явной команде
   админа, с подтверждением и аудитом.
3. FOTA/OS-update расширенный, Work Profile/BYOD, Managed Google Play.

---

## 6. Ограничения и правила (не нарушать)

- `04-security-mdm.md` приоритетнее: новые `/rest/**` — HMAC + валидация + лимит пачки;
  `/api/**` — JWT + authority. Геозоны/remote-control — только по явной команде админа + аудит.
- Схема БД меняется только Flyway (`ddl-auto: validate`); применённые миграции не правятся.
- Обратная совместимость: Android-клиенты не обновляются синхронно с сервером.
- Синхронизация TS ↔ Java DTO обязательна в одном изменении.

---

## 7. Связанные документы

- `progress.md` §5 — roadmap (пункты G1–G13).
- `projectbrief.md` / `productContext.md` — рамки и цели продукта.
- `.clinerules/03-api-contracts.md` — реестр API (обновляется при добавлении эндпоинтов).

