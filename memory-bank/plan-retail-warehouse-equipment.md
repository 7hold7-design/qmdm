# Tech Spec — Поддержка специализированного оборудования ритейла и склада (USB-Serial, Zebra, PAX)

**Версия:** 1.0 · **Дата:** 2026-12-13 · **Статус:** план (предложено к реализации)
**Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим В — ГОСТ не требуется)
**Решение:** `memory-bank/adr-019-retail-warehouse-equipment.md`
**Основание:** черновик владельца `temp/решение.txt` («ADR-017: …USB-Serial, Zebra, PAX»), перерегистрирован как **ADR-019** (номера 017/018 заняты: Telegram-контур, location-quality).

---

## 1. Назначение и рамки

**Цель:** дать QMDM возможность управлять кассовыми моноблоками, складскими ТСД (Zebra) и
POS-терминалами (PAX) без вшивания вендорских SDK в базовый агент — через **ядро агента +
модульные OEM-плагины (sidecar add-ons)**.

**В рамках:** Android-клиент (ядро `qmdm-agent` + вендорские APK-плагины), backend (конфигурация,
назначение плагинов, приём телеметрии), веб-панель (блок «Оборудование и периферия»).

**Вне рамок:** биллинг/лицензирование оборудования; фискальная логика (ФР/ОФД) — это прикладной
уровень клиента, не MDM; прошивки Zebra/PAX.

**Стенд (обязательно к учёту):** парка нет — одно тестовое устройство **`RF8N90KMN9J`**
(Samsung SM-A315F, Android 12/API 31, Device Owner, `techContext.md` §3.0). Zebra/PAX-железа на
стенде **нет** ⇒ Фаза 1 проверяется на `RF8N90KMN9J`, Фазы 2–3 **не могут быть подтверждены** до
появления инженерных образцов (§9).

---

## 2. Требования (проверяемые)

| # | Требование | Критерий приёмки |
|---|---|---|
| R1 | **USB Auto-Grant**: разрешённая по `VID:PID` периферия подключается **без** диалога «Разрешить доступ к USB» | после attach разрешённого устройства диалог не появляется; `UsbManager.hasPermission == true` |
| R2 | **Мониторинг периферии**: attach/detach разрешённых USB-устройств попадает в устройство-журнал | событие видно в логе/инфо устройства в панели; метка `VID:PID` без PII |
| R3 | **Доставка файлов** конфигурации на устройство (datawedge.db, MX XML, профили) | файл скачан, checksum совпал, лежит по заданному пути; при расхождении — не применяется |
| R4 | **Универсальный блок панели** «Оборудование и периферия»: список `VID:PID` + загрузка артефакта профиля с привязкой к типу устройства | в карточке конфигурации один блок вместо вендорских вкладок; сохранение → уходит в `ServerConfig` |
| R5 | **Назначение вендорского плагина** по железу (`Build.MANUFACTURER`/`Build.BRAND`) | плагин ставится только на устройства нужного бренда; обычные устройства не затронуты |
| R6 | **Защищённый локальный канал** ядро↔плагин (AIDL/bound service) | вызов плагина чужого/неподписанного пакета отклоняется |
| R7 | **Безопасность**: список `VID:PID` нормализуется (hex, дедуп, лимит); артефакты проверяются по checksum; размеры ограничены; секретов нет | невалидные значения отбрасываются с WARN; `04-security-mdm.md` чек-лист §8 пройден |
| R8 | **Обратная совместимость**: `/rest/**` — только аддитивно; старый APK игнорирует новые поля | `ServerConfig` на клиенте `@JsonIgnoreProperties`; `api-surface.txt` — дифф только добавления |
| R9 | **Тесты и сборка**: чистые политики — JVM-тесты; сборка/`lint`/release R8 проходят; прогон на `RF8N90KMN9J` (Фаза 1) | `:app:testMasterReleaseUnitTest`, `:app:lintMasterRelease`, `:app:assembleMasterRelease` — зелёные |
| R10 | **Выкатка на прод** в рамках задачи | образы `pre_*`, `healthy`, `/api→401`, панель `200`, APK на устройстве (`.clinerules/00` §3.8) |

---

## 3. Текущее состояние (факты по коду)

| Область | Факт |
|---|---|
| Клиент | Пакет `kz.qurity.mdm.launcher`, Device Owner; модули `app` + `lib` (AAR); запрет `Service`/`AsyncTask` для фоновой работы (WorkManager/`BackgroundRunner`) |
| AIDL | `IMdmApi` (в `app/src/main/aidl` и `lib/src/main/aidl`); `service/PluginApiService` **экспортирован**, защищён `util/PluginApiAccessPolicy` (проверка владельца вызова, техдолг №30/№33) |
| USB | Кода работы с USB **нет** (поиск `UsbManager` — 0 совпадений в `app`) |
| Поток конфигурации | сервер `dto/hmdm/ServerConfig` → клиент `json/ServerConfig` (`@JsonIgnoreProperties`) → `helper/ConfigUpdater.updateConfig()` → `updatePolicies()` (`applyAdminTotpPolicy`, `applySecurityPolicies`, `applyApnSettings`, `applyAppBlockingPolicy`, `applySafeBootPolicy`) |
| Доставка файлов | **уже есть**: `json/RemoteFile` (`url`,`path`,`checksum`,`remove`,`varContent`) → `ConfigUpdater.checkAndUpdateFiles()` → `InstallUtils.downloadFile()` → файл под `Environment.getExternalStorageDirectory()/path`; учёт в `db/RemoteFileTable` |
| Установка приложений | **уже есть**: `config.applications` (`Application`) + версия по `archType`; `ConfigUpdater.loadAndInstallApplications()` через `PackageInstaller`; поле `checksum` (SHA-256) |
| Backend | `model/Configuration` + MapStruct `mapper/ServerConfigMapper` (`unmappedTargetPolicy = ERROR` — **новое поле `ServerConfig` без пары в `Configuration` ломает сборку**); последняя миграция **V50**, следующая свободная — **V51** |
| Метаданные устройства | `devices.info` (manufacturer/model), инвентарь `device_apps` (V41) — есть чем подбирать плагин по бренду |
| Панель | `pages/ConfigurationForm.tsx`, `components/configuration/**` (образец редактора списка — `BluetoothAllowlistEditor.tsx`); технические требования — `06-frontend-modern-web.md` |
| Автозапуск/надзор (для справки) | контур агента в проде не затрагивается этим планом |

---

## 4. Целевая архитектура

```mermaid
flowchart LR
  PANEL["Веб-панель<br/>блок «Оборудование и периферия»"] -->|конфигурация| BE["QMDM backend"]
  BE -->|"ServerConfig: usbAllowlist + files + applications"| CORE["qmdm-agent (Device Owner)"]
  BE -->|"назначение по manufacturer/brand"| CORE
  CORE -->|"AIDL signature-level"| ZADD["qmdm-addon-zebra"]
  CORE -->|"AIDL signature-level"| PADD["qmdm-addon-pax"]
  CORE -->|"USB grant + host-мониторинг + файлы"| HW[("USB-периферия")]
  ZADD -->|"MX / DataWedge (EMDK)"| ZHW[("Zebra ТСД")]
  PADD -->|"NeptuneLite"| PHW[("PAX терминал")]
  CORE -->|"телеметрия (лог/инфо)"| BE
  ZADD -->|"телеметрия плагина"| CORE
  PADD -->|"телеметрия плагина"| CORE
```

Ключевое: **базовый агент остаётся универсальным** (USB по `VID:PID`, доставка файлов, киоск),
а проприетарная логика вынесена в **подписанные APK-плагины**, которые бэкенд подбирает по железу.

---

## 5. Фазы реализации

### Фаза 1. Кассы и POS-моноблоки (USB & файлы) — 3–4 дня

**Backend**
1. Миграция **V51** (`db/migration/V51__configuration_usb_allowlist.sql`, аддитивно):
   `ALTER TABLE configurations ADD COLUMN usb_allowlist_enabled BOOLEAN DEFAULT FALSE;`
   `ALTER TABLE configurations ADD COLUMN usb_allowed_devices VARCHAR(2000);` — строки `"<метка>|VID:PID"` (одна на строку), по образцу `bluetooth_allowed_devices` (V43).
2. Поля в `ConfigurationRequest`/`ConfigurationResponse` (`usbAllowlistEnabled`, `usbAllowedDevices`) + маппинг `ConfigurationMapper`.
3. Поля в `dto/hmdm/ServerConfig` + **обязательный** маппинг в `ServerConfigMapper` (иначе сборка упадёт).
4. Нормализация списка на сервере: разбор `VID:PID` (hex `04-16 бит`), дедуп, лимит (напр. 50), формат — чистая утилита `util/UsbAllowlist` (+ JVM-тест), по образцу `RestrictionCatalog`/`AppPermissionStrategy`.
5. Панель: `components/configuration/UsbAllowlistEditor.tsx` + поля в `ConfigurationForm.tsx`; TS-типы в `frontend/src/types/index.ts` (слово-в-слово с Java DTO).

**Android (ядро)**
6. `json/ServerConfig` — поля `usbAllowlistEnabled`, `usbAllowedDevices` (`@JsonIgnoreProperties` уже покрывает обратную совместимость).
7. `util/UsbAllowlistPolicy` (**чистые функции**, JVM-тесты): разбор/`matches(vid,pid)`, нормализация.
8. `helper/UsbPermissionManager`: `BroadcastReceiver` на `ACTION_USB_DEVICE_ATTACHED`/`DETACHED`; на attach разрешённого устройства — выдача прав (см. §9 — тихая выдача требует привилегий, иначе честный fallback `UsbManager.requestPermission`); логирование attach/detach через `RemoteLogger` (метка `VID:PID`, без PII).
9. Применение из `ConfigUpdater.updatePolicies()` (новый `applyUsbPolicy()`), по образцу `applyBluetoothPolicy`/`applyApnSettings`.

**Проверка:** `UsbAllowlistPolicyTest`, `UsbAllowlist` (backend) тесты; прогон на `RF8N90KMN9J`
(attach USB-устройства: событие в логе; поведение выдачи — по §9).

### Фаза 2. Складские ТСД (Zebra DataWedge & MX) — 5–7 дней *(требует железа)*

10. Доставка `datawedge.db` через уже существующий механизм `files` (`RemoteFile`) в staging-каталог;
    импорт в `/enterprise/device/settings/datawedge/autoimport/` — плагином (EMDK ProfileManager),
    т.к. прямая запись в `/enterprise` требует вендорских привилегий.
11. Применение **MX XML** (кнопки, Wi-Fi-роуминг, блокировки, OS Update) — плагином через EMDK.
12. Плагин `qmdm-addon-zebra` (отдельный APK, свой репозиторий/модуль): Zebra EMDK, bound service к ядру.
13. Backend: **назначение плагина по `Build.MANUFACTURER`/`BRAND`** — расширение отбора в `applications`
    (миграция **V52**, напр. поле-фильтр `vendor`/`requiredBrand` у приложения либо правила назначения),
    подбор по `devices.info`.
14. Телеметрия плагина: статус применения MX-профиля, состояние сканера — обратно в ядро → на сервер.

### Фаза 3. Эквайринг и мобильная торговля (PAX) — 7–10 дней *(требует железа)*

15. Плагин `qmdm-addon-pax` (PAX NeptuneLite API): тихая установка APK на PayDroid, принтер чеков,
    пин-пад, расписание перезагрузки, телеметрия ленты и криптомодуля.
16. Подпись пакетов под продакшн-терминалы PAX (Dev/Debug-ключи на этапе отладки).

---

## 6. Инженерная спецификация (контракты)

### 6.1. Модель данных (только Flyway; схему меняет только миграция)

| Миграция | Изменение | Аддитивность |
|---|---|---|
| **V51** (Фаза 1) | `configurations.usb_allowlist_enabled BOOLEAN DEFAULT FALSE`, `configurations.usb_allowed_devices VARCHAR(2000)` | ✅ (старые строки — дефолт) |
| **V52** (Фаза 2) | назначение плагинов по бренду (поле-фильтр у приложения/правило) — форма уточняется на этапе Фазы 2 | ✅ |

Правила: имя колонки — **явно** в сущности (`@Column(name=…)`, `02-server-backend.md` §6a.2.8);
для новой таблицы — тест-страж набора колонок (`ConfigurationApnSchemaTest` — образец); `ddl-auto: validate`.

### 6.2. Контур устройства — `/rest/**` (публичный, HMAC)

Форма маршрутов **не меняется** (`api-surface.txt` — без диффа): расширяются только поля DTO.

| DTO | Новые поля | Примечание |
|---|---|---|
| `dto/hmdm/ServerConfig` | `usbAllowlistEnabled: Boolean`, `usbAllowedDevices: String` | значения нормализованы сервером; старый APK их игнорирует |
| `ServerConfigMapper` | маппинг обоих полей | `unmappedTargetPolicy=ERROR` ⇒ без маппинга сборка падает |

Телеметрия USB переиспользует существующий канал **R6** (`POST /rest/plugins/devicelog/log/list/{number}`) —
новых маршрутов Фаза 1 **не добавляет**.

### 6.3. Контур панели — `/api/**` (JWT + роли)

| Слой | Изменение |
|---|---|
| `ConfigurationRequest` / `ConfigurationResponse` | `usbAllowlistEnabled: Boolean`, `usbAllowedDevices: String` (аддитивно) |
| `ConfigurationMapper` | маппинг полей; нормализация — `util/UsbAllowlist` |
| Панель (TS) | `types/index.ts`: поля в `Configuration`; `components/configuration/UsbAllowlistEditor.tsx`; поля в `ConfigurationForm.tsx` |
| Доступ | правка полей DTO — форма маршрутов не меняется; отдельных правил `SecurityConfig` не требуется |

### 6.4. Канал ядро ↔ плагин (AIDL)

- **Вариант A (базовый):** новый интерфейс `IQmdmAddon` в `lib/src/main/aidl/kz/qurity/mdm/` —
  bound service плагина, объявляется со **`android:permission` с `protectionLevel="signature"`**.
  Работает **только** при единой подписи ядра и плагина (см. §9, открытый вопрос подписи).
- **Вариант B (деградация, если единая подпись недостижима):** bound service без `signature`-permission,
  но с проверкой владельца вызова паттерном `util/PluginApiAccessPolicy` (`Binder.getCallingUid()`).
- **Запрещено:** расширять существующий `IMdmApi` ломающими изменениями; новые методы — только
  в конец AIDL (совместимость Binder), либо отдельный интерфейс (предпочтительно).

### 6.5. R8 / минификация

- Новые клиентские DTO `usb*` — в `launcher/json/ServerConfig` (уже под `-keep class kz.qurity.mdm.launcher.json.**`).
- Плагин (отдельный APK) — собственные keep-правила: `IMdmApi`/`IQmdmAddon` Stub/Proxy/DESCRIPTOR не
  переименовывать; consumer-правила в `lib` сохраняются (`.clinerules/01` §1.4.1).

### 6.6. Тесты

| Слой | Тест | Образец |
|---|---|---|
| Backend | `UsbAllowlistTest` (разбор/дедуп/лимит/отказ) | `RestrictionCatalog`/`AppPermissionStrategy` тесты |
| Backend | тест-страж схемы (если появится таблица) | `ConfigurationApnSchemaTest` |
| Android | `UsbAllowlistPolicyTest` (JVM, чистая логика) | `BluetoothPolicy`/`FileAccessPolicy` тесты |
| Панель | `typecheck:all`, `lint`, `build` | — |

---

## 7. Безопасность (`04-security-mdm.md` — приоритет)

1. **Недоверенный ввод:** список `VID:PID` приходит от панели, но нормализуется на сервере (hex,
   дедуп, лимит, отброс мусора с WARN — без значения). На клиенте — повторная проверка (`UsbAllowlistPolicy`).
2. **Артефакты** (datawedge.db, MX XML): проверка `checksum` (SHA-256) **до** применения; размер ограничен;
   путь — только из белого списка каталогов (как `RemoteSupportService.ALLOWED_PATH_PREFIXES`); Zip Slip/`..` — отказ.
3. **Секретов нет.** `VID:PID`/метки — не секрет; в логи не попадают PII/серийники периферии сверх необходимого.
4. **Плагины:** устанавливаются как обычные приложения из конфигурации (уже поддерживается), `checksum` обязателен;
   назначение — только на устройства соответствующего бренда.
5. **AIDL:** `signature`-permission (или проверка владельца вызова). Вызов из чужого пакета — отклоняется.
6. **Тихая выдача USB-прав** — привилегированная операция; при отсутствии прав — управляемая деградация
   (fallback на диалог/лог), **без падения** (см. §9).
7. Опасные действия не добавляются; фабрики/wipe/reboot-поток не затрагивается.

---

## 8. План выкатки и откат (`.clinerules/00` §3.8 — выкатка обязательна)

**Порядок:** backend (миграция V51 аддитивна) → веб-панель → APK ядра → прогон на `RF8N90KMN9J`.

```powershell
# 1) Бэкап исходников + safety-тег образов
#    pre_retail_equipment_<timestamp>
# 2) Выкатка backend + frontend
docker compose up -d --build backend frontend
# 3) Пост-проверка: Flyway V51|t, backend healthy, /api/** → 401, панель 200,
#    js-чанк md5 = локальной сборке
# 4) APK ядра на устройство
adb install -r qurity-mdm-android\app\build\outputs\apk\master\release\app-master-release.apk
```

- **Откат:** вернуть образы `pre_*` (`compose up -d --no-deps`); миграции аддитивны — откат кода их не требует.
- **APK-плагины (Фазы 2–3):** устанавливаются из конфигурации; при откате — удаляются штатной командой `UNINSTALL_APP`.
- Правки `SecurityConfig`/формы маршрутов **не планируются** ⇒ `api-surface.txt` без диффа.

---

## 9. Риски и открытые вопросы (проработка)

| # | Вопрос/риск | Влияние | Как снимаем |
|---|---|---|---|
| 1 | **Тихая выдача USB-прав** невозможна без **повышенных привилегий** (публичного Device Owner API для USB-разрешений в Android **нет**). Knox — лишь один из путей и только на Samsung | R1 не выполняется на обычном Device Owner | Выбрать путь из **§9.1** (привилегированный `MANAGE_USB` / Knox / вендорский API / fallback-диалог); проверить на целевом железе |
| 2 | **Нет Zebra/PAX-железа на стенде** | Фазы 2–3 не подтверждаются | Владельцу: инженерные образцы (ТСД Zebra Android 11/13; PAX с Dev/Debug-ключами) |
| 3 | **Подпись плагинов** для `signature`-level AIDL | R6 вариант A нежизнеспособен при чужой подписи | Решить keystore-стратегию (единая подпись ядро+плагины) **или** вариант B (`PluginApiAccessPolicy`) |
| 4 | **Запись в `/enterprise/...` на Zebra** | Автоимпорт `datawedge.db` может не сработать без EMDK | Импорт — плагином через EMDK ProfileManager (а не прямой записью ядром) |
| 5 | **Список `VID:PID`** легко разрастается | Раздувание `ServerConfig` | Лимит на сервере (напр. 50), нормализация, предупреждение в UI |
| 6 | **Размер/логи** канала USB | Шум в устройство-журнале при частых attach/detach | Логировать только смену состояния, не каждое событие |

### 9.1. Тихая выдача USB-прав — варианты и требования

**Факт:** публичного API «выдать права конкретному `VID:PID`» у `DevicePolicyManager`/`UsbManager`
для обычного Device Owner **нет**. `UsbManager.requestPermission()` показывает системный диалог.
`DevicePolicyManager` USB-разрешениями **не управляет** (`setUsbDataSignalingEnabled` — про
сигнализацию USB; `DISALLOW_USB_FILE_TRANSFER` — про файлы, не про доступ к периферии).
Формулировка `temp/решение.txt` («скрытый API UsbManager для Device Owner») **неточна**: скрытый
`IUsbManager.grantDevicePermission` работает, только если вызывающий **уже** держит `MANAGE_USB`.

| Путь | Что требуется | Бренд-независим? | Fallback |
|---|---|---|---|
| **A. `MANAGE_USB`** (привилегированное приложение: platform-signed / `/system/priv-app`) → скрытый `IUsbManager.grantDevicePermission`/`setDevicePackage` | контроль над **прошивкой** устройства (pre-install агента) | ✅ любой Android | — |
| **B. Samsung Knox SDK** (USB/peripheral device-owner API) | Samsung-железа (переданный device owner) | ❌ только Samsung | — |
| **C. Вендорский OEM/MX API** (Zebra и т.п.) | своего железа + лицензии вендорского SDK | ❌ вендор | — |
| **D. Рефлексия к скрытому `IUsbManager`** | бесполезна сама по себе (метод требует `MANAGE_USB`) → сводится к A | ❌ | — |
| **E. Диалог `requestPermission`** | ничего (обычное приложение) | ✅ | это и есть fallback |

**Вывод:** «без привилегий» (любой бренд) тихой выдачи **нет** — либо A (контролируем образ),
либо B/C (конкретное железо), либо E (один диалог, grant ОС запоминает per app+device до
переустановки; при переподключении поведение зависит от устройства).

**Требует уточнения владельцем:** будут ли кассы/моноблоки QMDM «нашими» (шлём агент
privileged/в образ) → путь A; иначе — целевой бренд железа (Samsung → B; Zebra/иное → C).

### 9.2. Получение привилегированного агента («свой образ») — варианты

**Цель (для пути A):** APK в `/system/priv-app/QmdmAgent/` + allowlist `/system/etc/permissions/privapp-permissions-qmdm.xml`:

```xml
<permissions>
  <privapp-permissions package="kz.qurity.mdm.launcher">
    <permission name="android.permission.MANAGE_USB"/>
    <permission name="android.permission.WRITE_SECURE_SETTINGS"/>
  </privapp-permissions>
</permissions>
```

⚠️ Android 9+: при `ro.control_privapp_permissions=enforce` отсутствие записи = **bootloop** (dev — `log`/`disable`, prod — `enforce`).

| # | Путь | Что требуется | Рекомендация |
|---|---|---|---|
| 1 | **Вендорский privileged-app** (отдать подписанный APK+allowlist вендору, он вшивает в **официальную прошивку**: Zebra StageNow/MX, Samsung Knox, Sunmi, PAX PayDroid) | договор с вендором; bootloader **заблокирован**, гарантия/Verified Boot сохранены | ✅ **основной путь** (так делают 42Gears/AirWatch) |
| 2 | **AOSP-сборка с нуля** (`PRODUCT_PACKAGES += QmdmAgent`, свой ключ) | AOSP-железо (Pixel/dev-платы) | ⚠️ только для «эталонного» железа QMDM |
| 3 | **Модификация стокового образа** (`super.img`/`system.img`: `lpunpack`/`lpmake`, `simg2img`, erofs/ext4) | unlocked bootloader; свой подписной ключ | ⚠️ на каждый бренд — свой образ; ломает гарантию/attestation |
| 4 | Magisk/root-overlay | root | ❌ запрещено (`04-security-mdm.md`; ломает kiosk/integrity) |
| 5 | Без прошивки (только Device Owner) | ничего | Knox (Samsung) или вендор-OEM API, иначе диалог |

**Verified Boot:** изменить `system` можно лишь при **разблокированном bootloader** либо переподписав `vbmeta` своим ключом. На залоченном продакшн-устройстве подписать может **только вендор** ⇒ поэтому путь 1 — стандарт, путь 3 — только там, где QMDM держит собственные ключи.

**Ограничение парка:** «свой образ на каждый бренд» не поддерживается — стандартизировать 1–2 вендор-партнёра с программой privileged-app. Статус `MANAGE_USB` проверяется на железе (`adb shell dumpsys package kz.qurity.mdm.launcher` → granted permissions; `dumpsys usb`).

---

## 10. Матрица трассируемости

| # | Требование | Реализация | Проверка / критерий |
|---|---|---|---|
| R1 | USB Auto-Grant без диалога | `UsbPermissionManager` + `UsbAllowlistPolicy` (Фаза 1) | attach разрешённого → диалога нет / `hasPermission=true` |
| R2 | Мониторинг периферии | receiver attach/detach → `RemoteLogger` (R6 `/rest`) | событие в журнале устройства |
| R3 | Доставка файлов | существующий `RemoteFile` + checksum | файл по пути, checksum совпал |
| R4 | Блок «Оборудование и периферия» | `UsbAllowlistEditor.tsx` + поля DTO | сохранение → уходит в `ServerConfig` |
| R5 | Назначение плагина по железу | Фаза 2, отбор по `devices.info` | плагин только на нужном бренде |
| R6 | Защищённый AIDL ядро↔плагин | `IQmdmAddon` (signature) / `PluginApiAccessPolicy` | чужой вызов отклонён |
| R7 | Безопасность | нормализация, checksum, лимиты | чек-лист §8 `04-security-mdm.md` |
| R8 | Обратная совместимость | `@JsonIgnoreProperties`; только аддитивные поля | `api-surface.txt` без удалений |
| R9 | Тесты/сборка | §6.6 | тесты+lint+release зелёные |
| R10 | Выкатка на прод | §8 | пост-проверка пройдена |

---

## 11. Решения и бэклог

**Требуют решения владельца (блокеры старта Фазы 2–3 и части Фазы 1):**
1. Способ тихой выдачи USB-прав — выбрать путь A–E из **§9.1** (привилегированный `MANAGE_USB` на «нашем» образе / Samsung Knox / вендорский OEM-API / fallback-диалог). Knox **не обязателен** — это лишь вариант для Samsung.
2. Keystore-стратегия подписи плагинов (единая подпись **или** вариант B проверки) — см. §9.3.
3. Приобретение инженерных образцов Zebra/PAX — см. §9.2.

**Бэклог (не блокирует Фазу 1):**
- Универсальный блок панели расширить до загрузки произвольных артефактов профиля (XML/DB) с привязкой
  к типу устройства (Фаза 2) — единый UI-компонент вместо вендорских вкладок.
- Инвентаризация подключённой USB-периферии в карточке устройства (по телеметрии R2).
- Генератор DataWedge-профилей на стороне панели (вместо загрузки готового `datawedge.db`).

**Связанные документы:** `adr-019-retail-warehouse-equipment.md`; `.clinerules/01-android-client.md`
(§1.4 R8, §2.23 Bluetooth-аналог, §2.27 split-APK), `.clinerules/03-api-contracts.md` (§3 R6, §4.3),
`.clinerules/06-frontend-modern-web.md`.



