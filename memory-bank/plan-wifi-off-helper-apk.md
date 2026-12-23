# Техспецификация: микропомощник-APK для выключения радио Wi-Fi (targetSdk ≤ 28)

> **Статус:** спецификация готова, реализация — отдельной задачей (решение владельца 2026-12-22).
> **Тип:** внутренний Tech Spec (скилл `tech-spec-writer`, режим **В**); решение — `memory-bank/adr-027-wifi-off-helper-apk.md`.
> **Область:** Android-клиент — **новый вспомогательный APK** (`targetSdk 28`, тот же keystore).
> Backend, панель, контракт `/rest/**` **не меняются**.
> **Связанные документы:** `.clinerules/01-android-client.md` §2 п.37 и §3 «Что НЕ делать»,
> `memory-bank/plan-qr-apn.md` §10, `memory-bank/adr-009-appsec-hardening.md`,
> `.clinerules/04-security-mdm.md` §3.1, §5 (криптография/подпись).

---

## 1. Задача

Дать MDM полную возможность **выключать и включать радио Wi-Fi** на Android 10 (API 29), где
основное приложение (`targetSdk 36`, ADR-009) этого не может: платформа отвергает
`WifiManager.setWifiEnabled` для приложений с `targetSdk ≥ 29`, в том числе для Device Owner
(проверено на `RF8NA0A7SPB`: `WifiService: setWifiEnabled not allowed for uid=…`).

Замер границы (`targetSdk`, тот же стенд): **28 → принят (`wifi_on=0`)**, **≥ 29 → отвергнут**.
Значит единственный рабочий путь без понижения `targetSdk` продукта — вспомогательное приложение
с `targetSdk 28`, вызываемое лаунчером.

**Функциональные требования (проверяемые):**

| ID | Требование | Критерий приёмки |
|---|---|---|
| F1 | По команде `disable` радио Wi-Fi выключается на Android 10 | `settings get global wifi_on` → `0` в течение ≤ 5 с |
| F2 | По команде `enable` радио включается | `wifi_on` → `1` |
| F3 | Команда принимается **только** от нашего приложения | Вызов из постороннего процесса → отказ (`SecurityException`/без действия) |
| F4 | При отсутствии помощника поведение не деградирует молча | Лаунчер пишет `WARN` и использует резерв «гасить сети» (вариант 1) |
| F5 | Помощник не имеет UI, сети и секретов | Манифест без `INTERNET`, запрос только `CHANGE_WIFI_STATE`/`ACCESS_WIFI_STATE` |

---

## 2. Контекст «as-is» (проверено по коду/на устройстве)

| Слой | Факт |
|---|---|
| Основной клиент | `targetSdk 36` (ADR-009); `WifiControlHelper.disableWifi` — `setWifiEnabled(false)` + проверка чтением + **резерв «гасить сети»** (вариант 1, 2026-12-22) |
| Платформа Android 10 | `setWifiEnabled` для `targetSdk ≥ 29` отвергается; исключение для DO — только в новых версиях |
| Каталог приложений | тихая установка APK под Device Owner **уже реализована** клиентом (`requestInstallApplication`) |
| Подпись распространяемых APK | лаунчер и плагины подписаны **разными** ключами сегодня; для `signature`-разрешения помощник обязан быть подписан **ключом лаунчера** (`fc1f082e…`, сверять `apksigner`) |
| `.clinerules/01-android-client.md` §2 п.37 | фиксирует платформенное ограничение и упоминает «микропомощник» как единственный путь полного отключения |

---

## 3. Решение (архитектура)

```
┌───────────────────────────┐   sendBroadcast(явный Intent)  ┌───────────────────────────┐
│  kz.qurity.mdm.launcher   │  ── android:permission=        │  kz.qurity.mdm.wifioff    │
│  WifiOffHelperClient      │     <наш .permission.WIFI>     │  WifiOffReceiver          │
│  (targetSdk 36)           │  ── extra state=enable|disable │  (targetSdk 28, без UI)   │
└───────────────────────────┘                                └────────────┬──────────────┘
         ▲  проверяет PackageManager (наличие + подпись) +               │ WifiManager
         │  наличие у СЕБЯ разрешения; факт — чтением радио              ▼ setWifiEnabled(...)
         └────────────────────────────────────────────────  WifiService (платформа принимает)
```

**Почему приёмник (BroadcastReceiver), а не Service** (дефекты 2–3, найденные прогоном на
устройстве 2026-12-23 — см. §4.1). Первая версия была `Service` + `startService`: Android 8+
запрещает фоновый старт сервиса, а лаунчер в момент применения политики находится в фоне —
вызов падал (`Background start not allowed: service Intent … to …/.WifiOffService`).
Явный broadcast этой блокировке не подвержен, а работа приёмника короткая (вызов + запись в журнал),
поэтому `goAsync()` не нужен. Правило §1.1 `01-android-client.md` запрещает `Service` для **нашей**
фоновой работы; здесь это отдельный APK-одноцелевой помощник, вызываемый по команде администратора.

**Идентификатор и ключи:**

| Элемент | Значение (предложение) |
|---|---|
| `applicationId` | `kz.qurity.mdm.wifioff` |
| `permission` | `kz.qurity.mdm.permission.WIFI_CONTROL` (`protectionLevel="signature"`) |
| Компонент | `kz.qurity.mdm.wifioff.WifiOffReceiver` — **`BroadcastReceiver`**, `android:exported="true"`, `android:permission="…WIFI_CONTROL"` |
| Действие | `kz.qurity.mdm.wifioff.action.SET_STATE`, extras: `state` (`enable`\|`disable`) |
| Ответ | **отсутствует** (дефект 3): контракт односторонний, факт проверяется чтением радио |

**Поток вызова из лаунчера (кандидат реализации `WifiControlHelper`):**

1. Проверить наличие помощника: `PackageManager.getPackageInfo("kz.qurity.mdm.wifioff", 0)` +
   **сверка подписи** (`GET_SIGNING_CERTIFICATES`) с собственной — иначе `signature`-разрешение
   не пропустит, и в лог пойдёт понятная причина. Результат кэшируется (флаг в `SharedPreferences`).
2. Есть помощник → `startService(явный Intent)`; ждать `ResultReceiver` (таймаут); проверить факт
   **чтением** (`WifiManager.isWifiEnabled`).
3. Нет помощника / отказ → **резерв варианта 1** (гашение сетей) + `WARN` (деградация молча не проходит).

---

## 4. Контракт вызова (обязателен к синхронности лаунчер ↔ помощник)

| Элемент | Значение |
|---|---|
| `action` | `kz.qurity.mdm.wifioff.action.SET_STATE` (иные действия игнорируются) |
| `extra: state` | `"enable"` \| `"disable"` (иных значений → вызов не выполняется, в журнале `bad_state`) |
| `extra: callback` | **не передаётся** (дефект 3): класс лаунчера обфусцирован и получателю неизвестен |
| `component` | явный (`setClassName`) — неявный broadcast не нужен и не используется |
| Флаг Intent | `FLAG_INCLUDE_STOPPED_PACKAGES` — у помощника нет активностей, его процесс может быть в stopped-состоянии |
| Успех | определяет вызывающий **чтением** `WifiManager.isWifiEnabled` (в журнале помощника — `state=… ok=…`) |
| Ошибки (в журнале помощника) | `bad_state` \| `security` \| `failed` (без значений Wi-Fi) |

Никаких секретов (SSID, пароли) контракт не переносит и не логирует
(`04-security-mdm.md` §1.2). Дополнительного контура API и формы маршрутов нет — `api-surface.txt`
**не меняется**.

### 4.1. Дефекты, найденные прогоном на устройстве (RF8NA0A7SPB, Android 10, 2026-12-23)

> Все три проявились **только на живом устройстве** — статическая проверка их не видит
> (как и оба дефекта включения R8, `01-android-client.md` §1.4.5).

| # | Факт из логов устройства | Причина | Исправление |
|---|---|---|---|
| 1 | `W ActivityManager: Permission Denial: Accessing service …/.WifiOffService from pid=… uid=10235 requires kz.qurity.mdm.permission.WIFI_CONTROL`; в журнале лаунчера `Wi-Fi helper did not change the radio state (ok=false, error=start_failed:SecurityException)` | Разрешение помощника было объявлено только в **его** манифесте. Вызывающий обязан и **запросить** его (`<uses-permission>`), иначе платформа отказывает, несмотря на совпадение подписи | `<uses-permission android:name="kz.qurity.mdm.permission.WIFI_CONTROL"/>` в манифесте лаунчера; в клиенте добавлена проверка `checkSelfPermission` → состояние `no_permission` и понятный WARN вместо «голого» `SecurityException` |
| 2 | `W ActivityManager: Background start not allowed: service Intent { act=…SET_STATE cmp=…/.WifiOffService } … pkg=kz.qurity.mdm.launcher startFg?=false` | Android 8+ запрещает **фоновый старт сервиса**, а политика Wi-Fi применяется периодическим сервисом, когда лаунчер в фоне | Механизм заменён: **приёмник** (`WifiOffReceiver`) + явный `sendBroadcast` (фоновому запрету не подвержен) |
| 3 | `E AndroidRuntime: Unable to start receiver …: android.os.BadParcelableException: ClassNotFoundException when unmarshalling: i6.x` (`i6.x` — обфусцированный класс лаунчера), далее `Process … has crashed too many times`, `BroadcastQueue: Unable to launch app …: process is bad` | Свой `Parcelable` (анонимный `ResultReceiver`) нельзя передавать в чужой процесс: получатель обязан уметь **создать класс**, а после обфускации R8 его имя ему неизвестно | Ответ **убран** — контракт односторонний, успех определяется чтением состояния радио (ответ был лишь диагностикой). Дополнительно добавлен `FLAG_INCLUDE_STOPPED_PACKAGES` |

**Урок (на будущее, для правил):** межпроцессный контракт через `extra` может содержать только
**framework-типы и примитивы**. Любой свой класс (в том числе подкласс framework-класса) в `extra`
ломает получателя после обфускации; если нужен ответ — он тоже должен быть примитивным
(например, обратный broadcast со `String`-статусом).

---

## 5. Состав работ

### 5.1. Вспомогательный APK (новый модуль `wifi-off-helper`)

| Артефакт | Роль |
|---|---|
| `settings.gradle` | включить модуль (`include ':wifi-off-helper'`) |
| `wifi-off-helper/build.gradle` | `minSdk 24`, **`targetSdk 28`** (`compileSdk 36` допустим), signing — **тот же release-keystore**, что у `app`; `minifyEnabled` по §1.4 (для 1 класса не критично, но включить) |
| `AndroidManifest.xml` | `<permission android:name="kz.qurity.mdm.permission.WIFI_CONTROL" android:protectionLevel="signature"/>`; `<receiver android:name=".WifiOffReceiver" android:exported="true" android:permission="…WIFI_CONTROL"/>`; **нет** `INTERNET`; только `CHANGE_WIFI_STATE`/`ACCESS_WIFI_STATE` |
| `WifiOffReceiver.java` | приём `action`/`state`; `setWifiEnabled`; логи — только факты (`04 §1.2`). Ответа нет — см. дефект 3 (§4.1) |
| Подпись | тем же release-keystore, что у `app`; проверено `apksigner`: `fc1f082e…` у **обоих** APK |
| Лицензия | шапка Qurity (Apache-2.0), `NOTICE` — новый файл-компонент учтён |

### 5.2. Основной клиент (точечная правка `WifiControlHelper`)

| Артефакт | Роль |
|---|---|
| `helper/WifiControlHelper` | путь «через помощник» ДО радио-вызова: `tryHelper` (проверка состояния → `sendBroadcast` → подтверждение **чтением**, окно 6 с); при недоступности/неудаче — существующий резерв «гасить сети» |
| `helper/WifiOffHelperClient` | наличие + подпись + **объявленное у НАС разрешение** (метод `state()`), отправка broadcast, кэш положительного результата, сброс кэша при сбое отправки |
| `util/WifiShutdownPolicy` | чистое решение `decideHelper(apiLevel, installed, signatureMatches)`, `signatureMatches(...)` и константы контракта; **5 новых JVM-тестов** |
| Манифест лаунчера | `<uses-permission android:name="kz.qurity.mdm.permission.WIFI_CONTROL"/>` — **обязательно** (дефект 1, §4.1) |

### 5.3. Каталог приложений / развёртывание

| Артефакт | Роль |
|---|---|
| Запись приложения помощника | APK добавляется в каталог (`POST /api/files/upload-apk-info`) и в конфигурацию (тихая установка DO) — **без** изменений контракта |
| Порядок развёртывания | помощник ставится вместе с остальными приложениями; до его установки работает вариант 1 |

---

## 6. Безопасность (обязательно к соблюдению)

1. **Доступ — `signature`-разрешение**, а не `exported` без защиты: помощник слушает команду только
   от приложения, подписанного нашим ключом. Отсутствие `android:permission` на `Service` — дефект
   (§3a `04-security-mdm.md`).
2. **Сверка подписи на стороне лаунчера** — до вызова (понятный отказ вместо `SecurityException`).
3. **Минимум поверхности:** без `INTERNET`, без чтения/передачи секретов, без файлов, без
   телефонии; только переключение радио.
4. **Опасность операции низкая** (Wi-Fi переключаемо обратимо), но политика §3.1 сохраняется:
   при неверной точке доступа Wi-Fi-канал не единственный (есть мобильный) — порядок «сначала
   мобильный канал, потом гашение Wi-Fi» из варианта 1 менять нельзя.
5. **Логи без значений:** только `action`, `ok`, `apiLevel`; SSID/пароли не пишутся.
6. **Подпись APK — v2+v3** (§3c), тот же чек-лист, что у лаунчера.

---

## 7. Проверки

| Уровень | Проверка | Статус (прогон 2026-12-23) |
|---|---|---|
| JVM | `WifiShutdownPolicyTest`: 5 новых тестов на `decideHelper`/`signatureMatches` | ✅ `:app:testMasterReleaseUnitTest` — exit 0 |
| Сборка | `:wifi-off-helper:assembleRelease`, `:app:assembleMasterRelease` | ✅ APK помощника **11,6 КБ**; лаунчер собирается и обновляется на устройстве |
| Подпись | `apksigner verify -v --print-certs` на **обоих** APK | ✅ отпечаток совпадает: `fc1f082ea3ae24afff6f6516452ecb4cdf9369e1ea8e5c122272a235cdb749f0` (v2+v3) |
| Поверхность помощника | `targetSdk 28`, только `CHANGE_WIFI_STATE`/`ACCESS_WIFI_STATE`, нет `INTERNET` (F5) | ✅ `aapt2 dump badging` + `dumpsys package` (permission `prot=signature, INSTALLED`) |
| F3 (только наш вызов) | вызов помощника из постороннего процесса → отказ | ✅ `am start-service` из shell → `Error: Requires permission kz.qurity.mdm.permission.WIFI_CONTROL` |
| F1 (disable на Android 10) | политика `config.wifi=false` → радио выключено **помощником** | ✅ `I QmdmWifiOff: state=disable ok=true error=null apiLevel=29` + `settings get global wifi_on` = `0` |
| F2 (enable, обратимость) | политика `config.wifi=true` → радио включено | ⏳ не прогонялось: переключение делает администратор в панели (тот же код с `state=enable`) |
| F4 (мягкая деградация) | помощник недоступен/не сработал → `WARN` + резерв «гасить сети» | ✅ наблюдалось на промежуточных версиях: `Wi-Fi helper is unavailable (…)` / `… did not change the radio state …, falling back` + `Wi-Fi radio not disabled …, switching networks instead` |
| Устройство (Android 11+) | без помощника — `setWifiEnabled` работает для Device Owner (регрессии нет) | ⏳ не прогонялось (на API 30+ помощник не вызывается — `decideHelper` = `NOT_NEEDED`) |

Порядок развёртывания (важно): сначала ставится **помощник**, затем обновляется лаунчер —
лаунчер должен успеть получить signature-разрешение (при обновлении разрешение перевыдаётся сразу;
если помощник появился позже, вызов до повторной установки/перезагрузки работать не будет — это видно
по `WARN` «Wi-Fi helper is unavailable (no_permission)»).

**Матрица трассируемости:**

| Требование | Реализация | Проверка | Критерий |
|---|---|---|---|
| F1 (disable на Android 10) | `WifiOffService` (`targetSdk 28`) | прогон на `RF8NA0A7SPB` | `wifi_on=0` |
| F2 (enable) | там же | прогон | `wifi_on=1` |
| F3 (только наш вызов) | `permission … signature` | тестовый APK-нарушитель | отказ |
| F4 (мягкая деградация) | `WifiControlHelper` fallback | удалить помощник | `WARN` + мобильный канал |
| F5 (минимальная поверхность) | манифест без `INTERNET` | ревью/`apkanalyzer` | разрешений сверх Wi-Fi нет |

---

## 8. Риски и ограничения

1. **Два APK — один ключ.** Если помощник подпишут другим ключом, `signature`-разрешение не
   сработает (вызов будет отвергнут). Проверка отпечатка — в релизном чек-листе и CI.
2. **`targetSdk 28` — legacy-поведение** действует **только** для этого однозадачного APK; на
   продукте это не отражается (основной клиент — `targetSdk 36`).
3. **Google Play** ужесточает требования к `targetSdk` для публикуемых приложений; помощник
   распространяется **внутри контура** (тихая установка DO), а не через Play — ограничение неприменимо.
4. **Обратимость** обеспечена: `enable` возвращает радио; помощник состояния не хранит.
5. **Порядок операций** (мобильный канал → выключение Wi-Fi) сохранять: иначе возможна потеря связи.

---

## 9. Выкатка и откат

1. **Backend/панель не затрагиваются** — выкатывать нечего.
2. Сборка помощника (`assembleRelease`) и основного APK → `adb install -r` на `RF8NA0A7SPB` →
   прогон проверок §7.
3. Помощник добавляется в каталог приложений и в целевые конфигурации (тихая установка DO).
4. **Откат:** удалить помощник из конфигурации (и с устройства). Поведение возвращается к
   варианту 1 (резерв «гасить сети»); ошибок не остаётся — помощник stateless.


