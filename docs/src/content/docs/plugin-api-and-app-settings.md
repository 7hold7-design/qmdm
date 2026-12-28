---
title: "API плагинов и «Настройки приложений» (`<packageId>.<имя>`)"
description: "API плагинов и «Настройки приложений» (`<packageId>.<имя>`)"
---

**Область:** Android-клиент **Qurity MDM** (модуль `lib`, AIDL `IMdmApi`) + MDM-панель (раздел
«Настройки приложений» конфигурации).
**Кому:** разработчику приложения (плагина), которое устанавливается на управляемое устройство.
**Назначение:** получать в своём приложении параметры, заданные администратором в панели, не имея
доступа к серверу, файлам MDM и его SharedPreferences.

> ⚠️ **Главное правило.** Значения настроек живут **внутри MDM-лаунчера** и отдаются по Binder.
> Прочитать их можно **только** через SDK `lib` (или напрямую по AIDL `IMdmApi`) после подключения к
> сервису `kz.qurity.mdm.action.Connect`. Ни в файлах, ни в SharedPreferences приложения, ни в
> системных настройках этих значений нет.

---

## 0. Что работает, а что нет

| Что хочет приложение | Работает? | Как |
|---|---|---|
| Прочитать настройку из панели (свой `packageId`) | ✅ | `MDMService.Preferences.get("имя", "default")` |
| Перезаписать свою настройку на устройстве | ⚠️ | `MDMService.Preferences.set(...)` — карта лаунчера; значение **выживает** синхронизацию, если оно новее и настройка не `readOnly` (срез 2, `AppSettingsMergePolicy`). Уходит на сервер отчётом при `apply()` |
| Узнать, что конфигурация изменилась | ✅ | broadcast `kz.qurity.mdm.push.configUpdated` (§7) |
| Получить URL сервера, device ID, custom1–3 | ✅ (с ключом) | `MDMService.queryConfig(apiKey)` (§5) |
| Получить IMEI / серийный номер | ✅ (с ключом) | `MDMService.queryConfig(apiKey)` — только при верном API-ключе |
| Читать/писать настройки **чужого** пакета | ❌ | сервис сверяет `packageId` с UID вызывающего (§4, п. 4) |
| Писать в настройку с `readOnly = true` | ❌ | `setAppPreference` вернёт `false` |
| Сообщить в панель значение, выставленное на устройстве | ✅ (с 2026-12-08) | `MDMService.Preferences.apply()` → немедленный отчёт устройства → значение видно в «Информации об устройстве» |
| Читать настройки как обычные `SharedPreferences`/файл | ❌ | такого файла не существует (§1) |

---

## 1. Как устроено

```mermaid
sequenceDiagram
    participant P as Панель
    participant S as Backend
    participant L as MDM-лаунчер
    participant A as Приложение + lib

    P->>S: конфигурация: applicationSettings (packageId, name, value)
    S-->>L: ServerConfig.applicationSettings (sync или push)
    L->>L: карта appSettings["<packageId>.<имя>"] = value
    A->>L: bindService("kz.qurity.mdm.action.Connect")
    A->>L: queryAppPreference(<свой packageId>, "имя")
    L-->>A: значение (или null, если настройки нет)
```

1. **Сервер → лаунчер.** Настройки уходят устройству в `ServerConfig.applicationSettings` —
   **отдельным списком**, без фильтрации по списку «Приложения конфигурации».
   Валидация на сервере: `packageId` — по шаблону Android-пакета, `settingName` — `[a-z][a-z0-9_]*`,
   значение обрезается по максимальной длине (`service/ConfigurationService.java:443-472`).
2. **Лаунчер раскладывает по ключу** — `app/…/launcher/helper/SettingsHelper.java:397-401`:
   ```java
   appSettings.clear();
   for (ApplicationSetting setting : config.getApplicationSettings()) {
       String key = setting.getPackageId() + "." + setting.getName();   // <packageId>.<имя>
       appSettings.put(key, setting);
   }
   ```
   Весь `ServerConfig` (вместе с настройками) сохраняется в SharedPreferences лаунчера
   (`SettingsHelper.updateConfig`, строки 338-351), а карта пересобирается при каждой синхронизации
   и при старте процесса (`initConfig`, строки 127-136).
3. **Приложение читает по Binder** — `lib/…/MDMService.java:248-265` (`Preferences.get`) →
   `app/…/service/PluginApiService.java:176-186` (проверка владельца и выдача значения).

> Настройка — **не** системный параметр: её не видно в «Настройках» устройства и в файлах
> приложения; она существует только внутри MDM-лаунчера и доступна исключительно по API.

---

## 2. Подключение в приложении: три шага

**Шаг 1. Манифест — видимость лаунчера** (нужна на Android 11+ / `targetSdk ≥ 30`):

```xml
<queries>
    <package android:name="kz.qurity.mdm.launcher" />
</queries>
```

> Ограничение видимости пакетов затрагивает и «explicit interactions with other apps, such as starting
> another app's service» (документация Android «Package visibility filtering»). SDK `lib` своих
> `<queries>` **не приносит** — его манифест пуст (`lib/src/main/AndroidManifest.xml`), поэтому
> объявлять видимость должен потребитель. Если приложение **установлено самим лаунчером** (штатный
> случай MDM-развёртывания), оно видит приложение-установщик автоматически — проверка на устройстве
> описана в §8.

**Шаг 2. Зависимость:** подключить модуль `lib` (`implementation project(':lib')`) или AAR
`lib-release.aar`. Внутри AAR лежит `proguard.txt` с keep-правилами для `IMdmApi` — при минификации
их отключать нельзя (иначе Binder-совместимость с уже развёрнутым лаунчером ломается).

**Шаг 3. Код — подключиться и читать:**

```java
public class MyPluginApp extends Application {

    @Override public void onCreate() {
        super.onCreate();
        // SDK сам попробует пакет kz.qurity.mdm.launcher, затем legacy kz.qurity.mdm.legacy
        MDMService.getInstance().connect(this, new MDMService.ResultHandler() {
            @Override public void onMDMConnected() {
                // Читаем свою настройку по имени, заданному в панели.
                // Ключ в панели получится: <этот packageId>.location_update_time
                String interval = MDMService.Preferences.get("location_update_time", "60");
            }
            @Override public void onMDMDisconnected() {
                // Соединение потеряно (лаунчер обновляют/перезапускают) — значения недоступны
            }
        });
    }
}
```

Дополнительно доступны (см. `lib/MDMService.java`):

```java
MDMService.Log.i("MyPlugin", "сообщение");                 // попадёт в журнал устройства в панели
MDMService.Preferences.set("my_flag", "true");             // перезапись своей настройки (если не readOnly)
MDMService.Preferences.apply();                            // отправляет снимок настроек на сервер (обратная запись)
```

---

## 3. Настройки приложений: где их задаёт администратор

**Панель → Конфигурации → нужная конфигурация → «Приложения и файлы» → карточка «Настройки
приложений»** → «Добавить настройку»:

| Колонка | Что вводится | Ограничения сервера |
|---|---|---|
| Настройка | имя из списка известных (`location_update_time`, `kiosk_restart_delay_ms`, `proxy`) или «Другая (ввести имя)…» | `[a-z][a-z0-9_]*` |
| Приложение (packageId) | **вручную** (текстовое поле; плейсхолдер — пакет лаунчера) | формат Android-пакета |
| Значение | строка (для известных числовых настроек — число) | обрезается по максимальной длине |

После сохранения — синхронизация конфигурации устройства (или push `configUpdated`), и значение
появится на устройстве.

**Важно:** приложение **не обязано** быть в списке «Приложения конфигурации» — настройки
передаются отдельным списком и раскладываются по ключу для любого `packageId`.

**Известные настройки** (`frontend/src/types/index.ts`, `KNOWN_APP_SETTINGS`) и кто их читает:

| Имя | Смысл | Читает |
|---|---|---|
| `location_update_time` | интервал сбора геолокации, сек (без настройки сбор выключен) | сам лаунчер: `pro/ProUtils.java:510` |
| `kiosk_restart_delay_ms` | пауза перед возвратом в киоск, мс | сам лаунчер: `ui/MainActivity.java:2704` |
| `proxy` | HTTP-прокси `host:port` (значение `0` снимает прокси) | сам лаунчер: `helper/ConfigUpdater.java:472` |

То есть у этих трёх настройке `packageId = kz.qurity.mdm.launcher` — это «настройки самого MDM-клиента».
Так же (через свой `packageId`) их читает любое стороннее приложение, использующее SDK.

---

## 4. Условия работы (чек-лист)

| # | Условие | Где в коде |
|---|---|---|
| 1 | Настройка задана в конфигурации устройства и устройство её синхронизировало | `SettingsHelper.java:393-401` |
| 2 | Приложение собрано с `lib` и читает через `MDMService.Preferences.get(...)` | `lib/MDMService.java:246-293` |
| 3 | Приложение подключилось к сервису: `bindService` с action `kz.qurity.mdm.action.Connect` и `setPackage("kz.qurity.mdm.launcher")` | `lib/Const.java:24-25`; манифест лаунчера: `PluginApiService` (exported, тот же action) |
| 4 | Запрашивается **свой** `packageId`: SDK подставляет `getPackageName()`, сервис сверяет владельца по UID вызывающего | `PluginApiService.java:86-97` → `util/PluginApiAccessPolicy` |
| 5 | Конфигурация уже получена устройством (`getConfig() != null`), иначе вернётся `null` | `PluginApiService.java:181-185` |
| 6 | Для записи — настройка не `readOnly` | `SettingsHelper.java:436-438` |
| 7 | Android 11+: объявлена видимость лаунчера (или приложение поставлено самим лаунчером) | §2, §8 |
| 8 | Для «живого» обновления — runtime-приёмник `configUpdated` | `lib/MDMPushHandler.java`; лаунчер: `helper/ConfigUpdater.java:1019-1021` |

API-ключ (`LIBRARY_API_KEY`) для чтения настроек **не требуется** — он нужен только для IMEI/serial (§5).

---

## 5. Полный API `IMdmApi`

| Метод | Что делает | Кому доступен | Примечание |
|---|---|---|---|
| `getVersion()` | версия API лаунчера | всем | сейчас `113` (1.1.3); `≤ 112` — устаревший лаунчер |
| `queryAppPreference(packageId, attr)` | прочитать настройку | своему пакету | `null`, если настройки нет |
| `setAppPreference(packageId, attr, value)` | записать настройку | своему пакету | `false`, если настройка `readOnly` |
| `commitAppPreferences(packageId)` | объявляет настройки пакета актуальными и запускает **немедленный** отчёт устройства | своему пакету | значения попадают в `devices.info` → видны в панели («Информация об устройстве»); обновляет `lastUpdate` |
| `log(timestamp, level, packageId, message)` | запись в журнал устройства (виден в панели) | своему пакету | уровень `1..5` (ERROR…VERBOSE) |
| `queryConfig()` | конфигурация (URL сервера, deviceId, флаги) | **только своему процессу** | внешним — `null` + WARN (техдолг №33); привилегированного пути через AIDL **больше нет** (ADR-031) |
| `setCustom(1..3, value)` | записать custom-поле в текущую конфигурацию (в памяти) | всем | на сервер не уходит; перезапишется при синхронизации |

**Коды ошибок SDK** (`lib/MDMError.java`): `1 ERROR_NO_MDM` (MDM не установлен), `2 ERROR_INTERNAL`,
`3 ERROR_GENERAL`, `4 ERROR_DISCONNECTED`, `5 ERROR_INVALID_PARAMETER`,
`6 ERROR_VERSION` (лаунчер старее требуемого).

```java
try {
    Bundle cfg = MDMService.getInstance().queryConfig();
    String serverHost = cfg.getString(MDMService.KEY_SERVER_HOST);
    String deviceId   = cfg.getString(MDMService.KEY_DEVICE_ID);
} catch (MDMException e) {
    // e.mdmError.code: MDMError.ERROR_DISCONNECTED / ERROR_VERSION / ERROR_INTERNAL
    // (геттера нет — поле mdmError/code публичное)
}
```

> **Привилегированный доступ снят (ADR-031, 2026-12-26).** Метод `queryPrivilegedConfig(apiKey)`
> и общий ключ `LIBRARY_API_KEY` **удалены**: ключ был compile-time константой в APK (извлекается
> разбором — обфускация строки не скрывает), а отдавал он только IMEI/serial. Значения остаются
> доступны серверу: устройство отправляет их в `DeviceInfo` по подписанному контуру `/rest/**`
> (per-device ключ, ADR-030). Если потребителю действительно нужен IMEI локально — доступ должен
> выдаваться **по UID вызывающего** (`PluginApiAccessPolicy`), но не по общему секрету.

> **Совместимость AIDL:** новые методы добавляются **только в конец** `IMdmApi.aidl` — иначе у уже
> собранных потребителей ломаются Binder-транзакции. Удаление метода безопасно **только** при
> отсутствии собранных AAR (проверено для `queryPrivilegedConfig`, ADR-031).

---

## 6. Ограничения и подводные камни

1. **Обратная запись: значение выживает синхронизацию, но состав настроек задаёт конфигурация**
   (с 2026-12-08, приоритет значений — с 2026-12-09). `apply()` запускает немедленный отчёт:
   снимок уходит в `devices.info` и виден администратору. Дальше действует правило варианта C
   (`AppSettingsMergePolicy`): при синхронизации значение, выставленное приложением, **сохраняется**,
   если оно **новее** серверного (`lastUpdate` больше) и настройка **не** помечена «только чтение».
   Для `readOnly`-настроек и в остальных случаях побеждает конфигурация. Настройки, которых нет
   в конфигурации (приложение создало их само), при синхронизации **не сохраняются** — их значения
   видны в карточке устройства, а перенести их в конфигурацию администратор может кнопкой
   «Записать в конфигурацию» (значение берётся сервером из снимка, затем применяется ко всем
   устройствам конфигурации).
2. **Всё значение — строка.** Поле `type` в DTO есть, но клиентом сейчас не используется: парсинг
   выполняет само приложение (эталоны: `Integer.parseInt` в `MainActivity.java:2708`,
   `ProUtils.java` при разборе `location_update_time`).
3. **`readOnly`.** Поле и в DTO, и в БД есть, но в таблице панели его **нет** — настройки, созданные из
   панели, всегда доступны для записи с устройства.
4. **Строгий формат имён и молчаливая обрезка значений.** `settingName` — только `[a-z][a-z0-9_]*`;
   слишком длинное значение обрезается на сервере без предупреждения.
5. **Точный `packageId`.** Приложение не обязано быть в списке «Приложения конфигурации», но `packageId`
   настройки должен точно совпадать с пакетом приложения, иначе оно ничего не увидит.
6. **Тайминги.** Значение доезжает вместе с синхронизацией конфигурации/пушем; доставки отдельной
   настройки в реальном времени нет (команды — другой контур).
7. **Broadcast `configUpdated` — неявный** (только action, без extras). На Android 8+ манифестные
   приёмники его не получат: регистрируйте приёмник в рантайме (`MDMPushHandler.register`).
8. **Обновление/перезапуск лаунчера рвёт соединение:** SDK вызывает `onMDMDisconnected()`,
   `Preferences.get(...)` вернёт `default` и напишет предупреждение в logcat — предусмотрите деградацию.

---

## 7. «Живое» обновление значений

Лаунчер после применения конфигурации рассылает broadcast `kz.qurity.mdm.push.configUpdated`
(`ConfigUpdater.java:1019-1021`). Приложение, которое хочет перечитать настройки без перезапуска,
подписывается на него через SDK:

```java
public class MyPushHandler extends MDMPushHandler {
    @Override public void onMessageReceived(MDMPushMessage message) {
        if (MDMPushMessage.MessageConfigUpdated.equals(message.getType())) {
            String flag = MDMService.Preferences.get("my_flag", "false");  // перечитали свежее значение
        }
    }
}

// регистрация — в рантайме (в Application или Activity), манифестный приёмник не сработает:
new MyPushHandler().register(MDMPushMessage.MessageConfigUpdated, getApplicationContext());
```

> Данные в broadcast не передаются — приходит только «конфигурация изменилась»; значения приложение
> забирает само через `Preferences.get(...)` (это осознанно: настройки не размножаются по всем приложениям).

---

## 8. Как проверить на устройстве

```powershell
# 1) Кто установил приложение (важно для видимости пакетов на Android 11+)
adb shell dumpsys package <packageId> | Select-String installerPackageName

# 2) Соединение и ошибки SDK (тег логирования модуля lib)
adb logcat -s QurityMDMAPI

# 3) Сквозная проверка канала: из приложения вызвать MDMService.Log.i("MyPlugin", "ping")
adb logcat -s QurityMDM | Select-String "Got a log item from"
```

**Маркеры в логах:**

| Сообщение | Где | Что значит |
|---|---|---|
| `Got a log item from <packageId>` | лаунчер | binding прошёл и владелец пакета подтверждён — API работает |
| `PluginApiService.<метод> rejected: caller uid N does not own the requested package` | лаунчер | приложение запрашивает чужой `packageId` |
| `PluginApiService.queryConfig rejected: caller uid N must use queryPrivilegedConfig(apiKey)` | лаунчер | чтение конфигурации без ключа из внешнего процесса |
| `Connection to Qurity MDM not initialized!` | приложение (SDK) | `connect()` ещё не завершился или соединение потеряно |

**Проверка из панели:** «Устройства → `<устройство>` → Логи» — сообщения приложения по его `packageId`
(если для пакета включено правило логирования; правила — Конфигурации → карточка логирования).

> Если `adb` на рабочей машине нет — проверяйте на том компьютере, где устройство подключено
> (на тестовом стенде устройства `RF8N90KMN9J` adb поднимается на хосте стенда).

---

## 9. Связанные файлы и контракты

| Что | Где |
|---|---|
| AIDL-контракт (источник) | `qurity-mdm-android/lib/src/main/aidl/kz/qurity/mdm/IMdmApi.aidl` (копия — в `app/…/aidl/`) |
| SDK для потребителя (AAR) | `lib/src/main/java/kz/qurity/mdm/`: `MDMService`, `MDMPushHandler`, `MDMPushMessage`, `MDMError`, `MDMException`, `Const`; consumer-правила — `lib/consumer-rules.pro` |
| Серверная сторона API | `app/…/launcher/service/PluginApiService.java`, `util/PluginApiAccessPolicy.java` |
| Хранилище настроек в лаунчере | `app/…/launcher/helper/SettingsHelper.java` (`appSettings`, `getAppPreference`, `setAppPreference`, `updateAppSettingsMap`) |
| DTO контура устройства | `app/…/launcher/json/ApplicationSetting.java`, `ServerConfig.applicationSettings` |
| Панель | `frontend/src/pages/ConfigurationForm.tsx` (карточка «Настройки приложений»), `frontend/src/types/index.ts` (`KNOWN_APP_SETTINGS`) |
| Бэкенд | `ConfigurationRequest.applicationSettings` → `service/ConfigurationService.java:443-475` → `mapper/ApplicationSettingMapper` → `service/DeviceService` (наполнение `ServerConfig`) |
| Правила проекта | `.clinerules/01-android-client.md` §1.4.5 («ж»/«з» — доступ к API, keep-правила), `04-security-mdm.md` §3a |

**Состояние на стенде (проверено 2026-12-08):** сторонние приложения на тестовом устройстве
(`kz.qurity.shumomer`, `kz.qurity.qinfonit`, `kz.qrity.m3`) этот API **не используют** — по dex-скану
в них нет ни одного вхождения `IMdmApi`/`MDMService`/`QurityMDM`. То есть механизм сейчас работает
для настроек самого лаунчера и готов для будущих плагинов, собранных с SDK.

---

## 10. Шпаргалка (5 шагов)

1. **Панель:** Конфигурации → «Приложения и файлы» → «Настройки приложений» → добавить строку
   `packageId = <пакет вашего приложения>`, имя (`[a-z][a-z0-9_]*`), значение.
2. **Проект приложения:** `implementation project(':lib')` + в манифест
   `<queries><package android:name="kz.qurity.mdm.launcher"/></queries>`.
3. **Подключение:** `MDMService.getInstance().connect(context, handler)` (action и пакет SDK подставит сам).
4. **Чтение:** `MDMService.Preferences.get("<имя>", "<значение по умолчанию>")` —
   ключ `<ваш packageId>.<имя>` собирает лаунчер.
5. **Проверка:** `MDMService.Log.i("MyPlugin", "ping")` → в логах лаунчера `Got a log item from …`,
   в панели — запись в журнале устройства.



