# FORK-NOTES — продовый (vendored) форк MQTT-стека Eclipse Paho

> **Назначение.** Этот каталог содержит **изменённую копию** MQTT-стека Eclipse Paho:
> пакет `org.eclipse.paho.android.service.*` (Android-сервис MQTT). Клиентская часть
> (`org.eclipse.paho.client.mqttv3.*`) в репозитории не лежит — она приходит Maven-зависимостью.
>
> Файл нужен, чтобы **через год** не пришлось выяснять заново: что здесь наше,
> что чужое, под какой лицензией, и какие патчи нельзя потерять при обновлении.

---

## 1. Происхождение и лицензия

| Параметр | Значение |
|---|---|
| Upstream | Eclipse Paho MQTT Android Service (`org.eclipse.paho.android.service`) |
| Версия базовой копии | **1.2.0** (совпадает с `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.0` в `app/build.gradle`) |
| Путь в проект | **одним снапшотом** вместе с импортом клиента (коммит `b83eeb0`, 846 файлов) |
| Лицензия | **Eclipse Public License v1.0 / Eclipse Distribution License v1.0** — **НЕ Apache-2.0** |
| Copyright | `Copyright (c) 1999, 2014, 2016 IBM Corp.` |

> **Важно.** Файлы этого каталога **не** перелицензированы под Apache-2.0 проекта.
> Заголовки IBM/EPL сохранены в каждом файле; там, где код правился, добавлена строка
> `Modified by Qurity MDM: … (see NOTICE)` — требование EPL §3 указывать факт изменения.
> Атрибуция продублирована в корневом `NOTICE`.
>
> **Ограничение достоверности.** Разделить «патчи Headwind MDM» и «патчи Qurity MDM»
> по git **невозможно**: Android-клиент импортирован одним коммитом-снапшотом, истории
> правок нет. Ниже разделение сделано по **содержимому файлов** и их шапкам, а не по git.

---

## 1-бис. Выбор лицензии и уведомления в поставке (2026-12-11)

Paho **двойного лицензирования**: EPL-1.0 **и** EDL-1.0 (подтверждено `about.html` внутри
самого jar). **EDL-1.0 = BSD-3-Clause**. Qurity MDM распространяет Paho **по EDL-1.0**,
EPL-1.0 не выбирается (её §3 для объектного кода потребовала бы заявлять доступность
исходника, а наши файлы модифицированы). Решение — `memory-bank/adr-013-mqtt-license-edl.md`.

Уведомления по EDL обязаны сопровождать **поставку**, поэтому они лежат не только в этом
репозитории, но и внутри артефактов:

| Поставка | Файлы | Путь |
|---|---|---|
| APK клиента | `EDL-1.0.txt`, `paho-about.html`, `THIRD-PARTY-MQTT.txt` | `app/src/main/assets/licenses/` → в APK `assets/licenses/` |
| Backend | те же три | `backend/src/main/resources/licenses/` → в jar и в образе `/app/licenses/` |

**Не удалять** `assets/licenses/*` из сборки и не менять шапки IBM/EPL/EDL в файлах этого каталога.

---

## 2. Почему форк существует (а не обычная зависимость)

Upstream Paho **не умеет Direct Boot**: сервис и хранилище сообщений привязаны к
credential-encrypted (CE) хранилищу, недоступному до первой разблокировки. Для MDM это
критично — push-канал (`wipeData`, `reboot`, сброс пароля) обязан работать **до** ввода
пользователем пароля (`LOCKED_BOOT_COMPLETED`).

| Что добавлено | Где | Смысл |
|---|---|---|
| Direct Boot в хранилище | `DatabaseMessageStore.java` (L81–84) | БД сообщений через `StorageHelper.storageContext(context)` — device-protected storage |
| Direct Boot в каталоге клиента | `MqttConnection.java` (L225–228) | `StorageHelper.persistenceDir(service, TAG)` вместо `getFilesDir()` |
| Direct Boot в манифесте | `app/src/main/AndroidManifest.xml` | `MqttService` помечен `android:directBootAware="true"` |
| Выбор ping-механизма | `MqttAndroidConnectOptions.java` + `PushNotificationMqttWrapper` | при заблокированном устройстве `PING_WORKER` принудительно → `PING_ALARM` (WorkManager живёт в CE) |
| Второй ping-планировщик | **`WorkerPingSender.java`** (нет в upstream Paho) | ping через `WorkManager` — экономичнее `AlarmManager` |
| Детектор «смерти ping» | **`PingDeathDetector.java`** (нет в upstream Paho) | пропущенный ping → принудительный переконнект |
| Foreground-сервис | `MqttAndroidClient.java` (L445) | `BuildConfig.MQTT_SERVICE_FOREGROUND` — на API 26+ сервис иначе убивается системой |
| Логирование | `AlarmPingSender.java`, `WorkerPingSender.java` | `RemoteLogger` вместо `android.util.Log` — события MQTT видны в логах панели |
| `FLAG_IMMUTABLE` у ping-alarm | `AlarmPingSender.java` (L86) | при `targetSdk >= 31` `PendingIntent.getBroadcast(...)` **без** `FLAG_IMMUTABLE` бросает `IllegalArgumentException` на Android 12+ — MQTT-пинг (keepalive/push) не запускался бы вовсе. Добавлен флаг (2026-11-29) |
| Точный будильник на API 19-30 | `AlarmPingSender.java` | lint-проверка `ScheduleExactAlarm` подавлена **точечно**: вызов `setExact` вынесен в отдельный метод `setExactLegacyAlarm` с `@SuppressLint`. На API 19-30 разрешение `SCHEDULE_EXACT_ALARM` не требуется (появилось в Android 12 / targetSdk 31), а lint проверяет вызов по targetSdk. До этого `lintMasterRelease` падал с 1 error (2026-12-01) |
| FGS-тип в манифесте | `app/src/main/AndroidManifest.xml` | `MqttService` объявлен с `android:foregroundServiceType="dataSync"` — обязательно при `targetSdk >= 34`, иначе `startForeground()` падает (2026-11-29) |

---

## 2-бис. Патч «null-safe disconnect» (2026-12-16, техдолг №50-бис)

**Что было.** `MqttAndroidClient.disconnect()` (все четыре перегрузки) вызывал
`mqttService.disconnect(clientHandle, …)` **без проверки** на `null`. Поле `mqttService` обнуляется
в `MyServiceConnection.onServiceDisconnected()`, а также остаётся `null`, если попытка подключения
**не дошла до `bindService`** (типичный случай — старт в Direct Boot). В логе устройства это
выглядело как `D QurityMDM: MQTT release: disconnect failed: Attempt to invoke virtual method
'void org.eclipse.paho.android.service.MqttService.disconnect(java.lang.String, …)' on a null
object reference` при снятии «залипшей» попытки.

**Почему это не ломало канал.** Исключение ловится в `PushNotificationMqttWrapper.releaseClient()`
(`try/catch`), и следующая попытка поднимала соединение. Но: (а) в журнале это выглядело как
сбой, хотя сбоя нет; (б) при неудачном снятии старый `MqttConnection` мог остаться в сервисе —
это ровно та ветка, от которой защищают `releaseClient()` и запрет повторного `connect()` поверх
живого соединения (см. `.clinerules/01-android-client.md` §2.30).

**Что изменено.** В каждой из четырёх перегрузок `disconnect(...)` добавлена проверка:
если `mqttService == null` — отключать нечего (`MqttConnection` создаётся в сервисе только при
успешном `getClient()`, поэтому при невыполненном bind соединения в сервисе нет), пишем
`D`-строку `MQTT disconnect(): MqttService is not bound, nothing to disconnect` и возвращаем
токен без исключения. Это **не** маскирует реальные проблемы: отсутствие bind — локальное
состояние клиента, а не сбой сети или брокера.

> Остальные вызовы сервиса (`subscribe`/`publish`/…) по-прежнему не проверяют `null`, но их
> обёртки в клиенте ловят исключение и логируют причину (`PushNotificationMqttWrapper.subscribe`
> → `Exception while subscribing: …`). Расширять патч на них без необходимости не нужно.

---


> Пакет `org.eclipse.paho.android.service` **не однороден**: в нём лежат файлы трёх
> правообладателей и двух разных лицензий. Это главная причина, по которой заметка
> нужна: «весь пакет — Paho» — неверно.

| Группа | Файлов | Лицензия / copyright |
|---|---|---|
| **1. Upstream Paho, изменённые Qurity** | **5** | EPL-1.0/EDL-1.0, IBM. Шапка + `Modified by Qurity MDM` |
| **2. Upstream Paho, pristine** | **8** | EPL-1.0/EDL-1.0, IBM. Код не менялся |
| **3. Добавлено форком Headwind MDM** | **2** | **Apache-2.0**, `Copyright (C) 2019 Headwind Solutions LLC` + `Modified by Qurity MDM` |
| **4. Наш файл** | **1** | **Apache-2.0**, `Copyright (C) 2026 Qurity MDM` |

### 3.1. Изменённые нами файлы upstream (EPL-1.0/EDL-1.0) — группа 1

| Файл | Что изменено |
|---|---|
| `AlarmPingSender.java` | логирование через `RemoteLogger` (`Const.LOG_*`); `FLAG_IMMUTABLE` у ping-alarm (targetSdk >= 31); try/catch `SecurityException` со деградацией на неточный будильник; точечное подавление lint `ScheduleExactAlarm` (ветка API 19-30) |
| `DatabaseMessageStore.java` | Direct Boot: открытие БД через `StorageHelper.storageContext()` |
| `MqttAndroidClient.java` | foreground-сервис (`BuildConfig.MQTT_SERVICE_FOREGROUND`); **null-safe `disconnect()`** — четыре перегрузки не падают, если `mqttService == null` (см. §2-бис) |
| `MqttConnection.java` | Direct Boot: каталог персистентности через `StorageHelper.persistenceDir()` |
| `MqttService.java` | интеграция с лаунчером: `BuildConfig`, `Const`, `R`, `SettingsHelper`, `ProUtils`, `PushNotificationMqttWrapper`, `MY_PACKAGE_REPLACED` |

### 3.2. Добавленные форком Headwind (Apache-2.0) — группа 3

| Файл | Назначение |
|---|---|
| `MqttAndroidConnectOptions.java` | расширение `MqttConnectOptions`: `PingType` (`PING_ALARM` / `PING_WORKER`) |
| `WorkerPingSender.java` | ping через `WorkManager` — альтернатива `AlarmPingSender` |

### 3.3. Наш файл (Apache-2.0) — группа 4

| Файл | Назначение |
|---|---|
| `PingDeathDetector.java` | детектор «смерти ping»: пропущенный ping → принудительный переконнект |

### 3.4. Pristine upstream (EPL-1.0/EDL-1.0) — группа 2

Заголовок IBM/EPL в исходном виде, код не трогали — **сверять при обновлении версии**:

```
MessageStore.java            MqttDeliveryTokenAndroid.java
MqttServiceBinder.java       MqttServiceConstants.java
MqttTokenAndroid.java        MqttTraceHandler.java
ParcelableMqttMessage.java   Status.java
```

---

## 4. Правила при обновлении версии Paho (обязательно)

1. **Проверить, какие патчи §2 ещё нужны** — прежде всего Direct Boot: если upstream
   реализует его сам, наш патч **удалять**, а не «оставлять на всякий случай».
2. **Не терять группы 3 и 4**: `MqttAndroidConnectOptions`, `WorkerPingSender`,
   `PingDeathDetector` upstream Paho не содержит (проверено `jar -tf` по
   `client.mqttv3` 1.2.0/1.2.5 — там только `MqttPingSender`, `TimerPingSender`,
   `ScheduledExecutorPingSender`).
3. **Сохранять EPL-заголовки.** Файл без заголовка IBM означает некорректное
   копирование: EPL не позволяет распространять производную работу без уведомления.
4. **`org.eclipse.paho.client.mqttv3.*` (client jar) — не форкаем**: он берётся
   Maven-зависимостью. Пакет `…mqttv3.logging.**` закрыт keep-правилом R8 — на пилоте
   R8 это был реальный дефект `ExceptionInInitializerError` из-за рефлексии
   `LoggerFactory` (`.clinerules/01-android-client.md` §1.4.5 «б»).

---

## 5. Известный техдолг (№34)

Полная замена форка на официальный `org.eclipse.paho.android.service` — **отложена**.
Основание и условие пересмотра — `memory-bank/progress.md`, техдолг №34. Кратко:

- клиент на **1.2.0**, backend — на **1.2.5**. Бинарной несовместимости нет: версия
  библиотеки не влияет на формат сообщений на проводе;
- переход на 1.2.5 требует заново закрыть keep-правилом новый `ServiceLoader`-провайдер
  и **повторить прогон на устройстве** (слепой апгрейд MQTT-стека ломает push — именно
  так был найден дефект R8 с `LoggerFactory`);
- **триггер обязательного обновления — включение TLS** (`ssl://`): в 1.2.0 нет проверки
  имени хоста (исправлено в 1.2.1+). Сейчас используется `tcp://`, поэтому уязвимость
  **неприменима**. Пока транспорт не шифруется, апгрейд не даёт выигрыша, который
  оправдывал бы риск.


