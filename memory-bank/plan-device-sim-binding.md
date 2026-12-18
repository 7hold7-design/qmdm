# План реализации: привязка устройства к ICCID (per-device SIM-блокировка)

> **Статус:** ✅ **РЕАЛИЗОВАНО (backend + панель + Android-клиент), 2026-12-17.** Миграция **V55**,
> маршрут панели **D19**, поле `ServerConfig.allowedIccid`, чистая политика клиента
> `SimBindingPolicy` (+ JVM-тесты). Проверки: backend `compileTestJava`/`test` ✅,
> Android `:app:testMasterReleaseUnitTest` ✅, панель `typecheck:all`/`lint`/`build` ✅.
> **ВЫКАЧЕНО НА ПРОД (подтверждено 2026-12-17):** backend-образ 14:13 (`pre_iccid_20261217-1415`),
> в `app.jar` — `IccidBindingRequest`/`DeviceController` (`/{deviceId}/sim-binding`)/`V55`; Flyway = **v55**;
> фронтенд-чанк `DeviceDetail-BidJidxr.js` содержит `sim-binding`.
> **Прогон на `RF8N90KMN9J` (в БД — `test3`):** LOCK-путь подтверждён (`SIM binding: foreign SIM detected,
> locking the device`; SIM-экран игнорирует админ-закрытие), ALLOWED-путь подтверждён (`Configuration updated`,
> без блокировки), **0 FATAL**, Device Owner сохранён; привязка восстановлена на реальный ICCID.
> **Остаток:** физическая подмена SIM (реальная «чужая» карта) как финальная приёмка удержания экрана —
> при триггере через `adb install -r` установщик перезапускает HOME поверх экрана (артефакт теста, не дефект).
> **Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим **В**).
> **Область:** БД (`devices.bound_iccid`), backend (`DeviceController`, `DeviceService`,
> `ServerConfigMapper`), Android-клиент (`SimBindingPolicy`/`SimBindingManager`), панель
> (`SimBindingCard`).
> **Связанные документы:** `.clinerules/03-api-contracts.md` (§3.1, §4.2 D19, §4.3),
> `.clinerules/04-security-mdm.md` (§1.2, §2, §3), `.clinerules/01-android-client.md`
> (§1.1, §2.6/§2.7, §2.13/§2.16), `.clinerules/02-server-backend.md` (§4 Flyway, §6a.1/§6a.2),
> `.clinerules/06-frontend-modern-web.md` (§2, §6a).

---

## 1. Задача

Ограничить использование управляемого устройства **конкретной SIM-картой**: пока в устройстве
установлена «своя» SIM — оно работает штатно; при установке **чужой** SIM экран блокируется.
Политика задаётся **per-device** в панели, доставляется конфигурацией и применяется клиентом без
перепрошивки. Привязка обратима (снятие в панели выключает политику).

---

## 2. Контекст «as-is» (проверено по коду)

| Слой | Файл | Что было |
|---|---|---|
| Android | `receiver/SimChangedReceiver` | Жёстко зашитый префикс ICCID (`89401030000000`) в `onReceive`; сравнение бросало `NullPointerException` на двухслотовом устройстве с одной активной подпиской (дефект §0.0.12) |
| Android | `util/DeviceInfoProvider.getIccid(context[, slot])` | Чтение ICCID слота 0/1 через `SubscriptionManager`; возвращает `null`, если нет активной подписки/разрешения |
| Backend | `dto/hmdm/ServerConfig`, `mapper/ServerConfigMapper` | Поля привязки к SIM **не было** |
| Backend | `model/Device`, `dto/DeviceDTO` | Колонки/поля привязки **не было** |
| Панель | `pages/DeviceDetail.tsx` | Управления SIM-привязкой **не было** |

**Переиспользуемые механизмы:** существующий экран блокировки `ui/LockActivity` (+ `ProUtils.LockScreen`),
контур конфигурации `/rest/**` (поле `ServerConfig`), паттерн «чистые функции + JVM-тесты»
(`util/FileAccessPolicy`, `util/PluginApiAccessPolicy`).

**Стенд:** `RF8N90KMN9J` (Samsung SM-A315F, Android 12 / API 31, Device Owner). Миграция BД — Flyway,
`ddl-auto: validate`.

---

## 3. Решения

### 3.1. Область — per-device, а не конфигурация

Привязка к SIM — свойство **конкретного аппарата** (это его карта), поэтому хранится в
`devices.bound_iccid`, а не в `configurations`. Профилями устройств **не переопределяется**
(профиль управляет конфигурацией, а не идентификацией аппарата).

### 3.2. Хранение — TEXT-колонка `devices.bound_iccid VARCHAR(64)`

Значение — **CSV** ICCID/префиксов (совпадение «равно или начинается с»). Несколько значений
покрывают двухслотовые устройства и ротацию карт. `NULL`/пусто — политика выключена.
Обоснование: минимальная миграция (`ALTER TABLE … ADD COLUMN IF NOT EXISTS`), отсутствие join/N+1,
совпадает с принятым в проекте приёмом для строковых списков.

### 3.3. Семантика проверки (клиент)

- Совпадение: `currentIccid.equals(allowed) || currentIccid.startsWith(allowed)` для любого слота и
  любого токена списка.
- **Безопасная деградация (обязательна):** нет привязки → `NO_ACTION`; ICCID не читается ни на одном
  слоте (нет подписки/нет разрешения) → `NO_ACTION` (иначе устройство ложно блокировалось бы на
  каждом SIM-событии). `LOCK` — только когда ICCID **достоверно** прочитан и не совпал.

### 3.4. Источник значения «привязать к текущей SIM»

Безопасный путь — сервер берёт ICCID из **снимка, который прислало устройство** (`devices.info`),
а не из браузера. Подсунуть произвольную строку администратором нельзя
(`.clinerules/04-security-mdm.md` §2). Ручной ввод ICCID/префикса — второй путь, с нормализацией.

---

## 4. Контракт (что где определено)

| Элемент | Где | Значение |
|---|---|---|
| Миграция БД | `db/migration/V55__device_bound_iccid.sql` | `ALTER TABLE devices ADD COLUMN IF NOT EXISTS bound_iccid VARCHAR(64)` |
| Сущность | `model/Device.boundIccid` | `@Column(name = "bound_iccid", length = 64)` (страж — `DeviceBoundIccidSchemaTest`) |
| DTO панели | `dto/DeviceDTO.boundIccid` | сериализуется наружу (маппинг — MapStruct `DeviceMapper`, по имени) |
| DTO устройства | `dto/hmdm/ServerConfig.allowedIccid` | отдаётся в конфигурации; `ServerConfigMapper` игнорирует (ставится в `DeviceService`) |
| Запрос панели | `dto/IccidBindingRequest` | `iccid` (`@NotBlank`, `@Size(max=64)`) |
| Маршрут | `DeviceController` | `POST/PUT/DELETE /api/devices/{deviceId}/sim-binding` (`device:write`) — **D19** |
| Снимок формы API | `backend/api/api-surface.txt` | 3 строки добавлены (`DeviceBoundIccidSchemaTest`/`ApiSurfaceSnapshotTest`) |

**Заполнение `allowedIccid`:** `DeviceService.getHmdmConfigForDevice` →
`serverConfig.setAllowedIccid(device.getBoundIccid())`.

**Нормализация (сервер, недоверенный ввод и ручной ввод):** `normalizeIccidList` — trim, только цифры
длиной **4..32** (шаблон `[0-9]{4,32}`), дедупликация с сохранением порядка, лимит **20** значений;
пустой результат → `400`.

---

## 5. Android-клиент

| Артефакт | Роль |
|---|---|
| `util/SimBindingPolicy` | **чистая** логика решения (`LOCK`/`ALLOWED`/`NO_ACTION`) + 10 JVM-тестов |
| `helper/SimBindingManager.enforce(context)` | Android-часть: чтение ICCID слота 0/1 (+ `getSimSerialNumber`-фолбэк), вызов `ProUtils.LockScreen` / сигнал снятия |
| `receiver/SimChangedReceiver` | вызывает `enforce` на `SIM_STATE_CHANGED` (состояние `LOADED`) |
| `helper/ConfigUpdater.applySimBindingPolicy` | вызывает `enforce` на **каждой** синхронизации (привязка вступает в силу сразу после назначения в панели) |
| `ui/LockActivity` | причина блокировки `LOCK_REASON_SIM`; закрывается **только** сигналом `ACTION_CLOSE_SIM_LOCK` (admin-сигнал `ACTION_CLOSE_LOCK` её не гасит) |
| `pro/ProUtils.LockScreen` | показывает `LockActivity` с `EXTRA_LOCK_REASON = LOCK_REASON_SIM` |

**Защита от мигания:** `SimBindingManager.simLockShown` не даёт повторять `startActivity` на каждом sync.
**Обратимость:** при снятой привязке `enforce` рассылает `ACTION_CLOSE_SIM_LOCK` — ранее показанный
SIM-экран закрывается (у него нет кнопки «разблокировать»).

**Важная правка `LockActivity` (найдена прогоном 2026-12-17):** admin-сигнал закрытия от `MainActivity`
(`hideLockScreen` при `config.lock=false`) **не** должен снимать SIM-экран — иначе после синхронизации
конфигурации SIM-политика становилась фикцией. Теперь `ACTION_CLOSE_LOCK` игнорируется, если активна
блокировка с причиной `sim`.

---

## 6. Панель

| Артефакт | Роль |
|---|---|
| `api/deviceSim.ts` | хуки `useBindSimToReported`/`useBindSim`/`useUnbindSim` (инвалидация `devices`, `devices`, `audit`) |
| `components/devices/SimBindingCard.tsx` | карточка «Блокировка SIM (ICCID)»: текущий ICCID слота 1/2, привязка, три действия под нативным `<dialog>`-подтверждением |
| `pages/DeviceDetail.tsx` | рендер карточки; `deviceInfo = useMemo(() => parseDeviceInfo(device.info))` — **до** ранних `return` (правило хуков) |
| `types/index.ts` | `Device.boundIccid?: string \| null` |

Привязка = политика блокировки (чужой SIM → экран блокировки), поэтому обе операции (установка и
снятие) требуют **явного подтверждения** в нативном `<dialog>` (`.clinerules/04-security-mdm.md` §3).

---

## 7. Безопасность

- Полный ICCID в логи/аудит **не пишется** (`04-security-mdm.md` §1.2): в аудите — только факт
  (`simBinding: bound_to_reported | bound_manual | cleared`).
- Значение для кнопки «Привязать к текущей SIM» берётся из **снимка устройства**, не из тела запроса.
- Нормализация ввода исключает мусор/DoS (лимит значений, шаблон цифр).
- Безопасная деградация клиента исключает ложную блокировку («кирпич»).

---

## 8. Тесты и проверки

| Проверка | Результат |
|---|---|
| `DeviceBoundIccidSchemaTest` (2) | ✅ (страж схемы V55 ↔ `Device.boundIccid`) |
| `ApiSurfaceSnapshotTest` | ✅ (3 маршрута D19, дифф — только добавления) |
| `DeviceQrControllerTest` | ✅ |
| backend `test` | ✅ BUILD SUCCESSFUL |
| `SimBindingPolicyTest` (10) | ✅ `testMasterReleaseUnitTest` BUILD SUCCESSFUL |
| панель `typecheck:all` / `lint` / `build` | ✅ (исправлен условный `useMemo` в `DeviceDetail.tsx`) |

---

## 9. План выкатки и откат

1. **Backend:** бэкап исходников + safety-тег `pre_simbind_<ts>` → `docker compose up -d --build backend`;
   Flyway применит **V55**; пост-проверка (`healthy`, `/api/**` → `401`).
2. **Панель:** `up -d --build frontend`; проверить `200` и чанк `DeviceDetail`/`SimBindingCard`.
3. **APK:** `adb install -r` на `RF8N90KMN9J`; прогон — установить разрешённую SIM → работает;
   подменить на «чужую» → экран блокировки; вернуть разрешённую → блокировка снимается; снять привязку
   в панели → политика выключается.
4. **Откат:** миграция аддитивна (колонка) — откат кода её не требует; образы `pre_*`, бэкап исходников.

---

## 10. Остаток (за пределами текущего шага)

- Реальный прогон на `RF8N90KMN9J` (подмена SIM) и выкатка на прод `qmdm.qrity.kz`.
- Осознанно **не** сделано: уведомление администратора о срабатывании SIM-блокировки (отдельная задача),
  compliance-код «чужой SIM» (информация и так видна в `DeviceDTO.boundIccid` + журнале).

