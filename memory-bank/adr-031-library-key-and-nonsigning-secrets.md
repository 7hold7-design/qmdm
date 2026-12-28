# ADR-031: `LIBRARY_API_KEY` (AIDL) и не-подписывающие用途 `REQUEST_SIGNATURE` — удаление/развязка

**Статус:** принято (2026-12-26), в реализации. Реализация — `memory-bank/plan-library-key-and-qr-secret.md`.
**Связано:** `.clinerules/04-security-mdm.md` (§1.2 секреты в логах, §1.3 хранение на устройстве,
§2 недоверенный ввод, §4.1 известные секреты — **этот ADR закрывает остаток**), `.clinerules/01-android-client.md`
(§1.4.5 «ж/з» AIDL/PluginApiAccessPolicy, §2.4 `ServerService`), `.clinerules/03-api-contracts.md`
(§2.0 HMAC-подпись, §3 контур устройств), `memory-bank/adr-030-per-device-hmac.md` (этот ADR закрывает
§5 остаток ADR-030: пункты 1 и 2).

---

## 1. Контекст

ADR-030 (per-device HMAC) закрыл **подпись `/rest/**`**: общий секрет для подписи запросов больше не
принимается. В §5 ADR-030 осталось **два независимых остатка**, и оба — тот же класс риска
«секрет зашит в APK как compile-time константа, которую R8 не скрывает»:

| # | Остаток | Где секрет | Что защищает |
|---|---|---|---|
| 1 | **`LIBRARY_API_KEY`** | `BuildConfig.LIBRARY_API_KEY` (из `local.properties`) | AIDL `queryPrivilegedConfig(apiKey)` → **IMEI + серийный номер** |
| 2 | **Не-подписывающие用途 `REQUEST_SIGNATURE`** | `BuildConfig.REQUEST_SIGNATURE` | QR-шифрование APN, legacy `X-Request-Signature` (загрузка файлов, миграция), MQTT-пароль fallback |

**Установленные факты (проверено по коду, не по памяти):**

### 1.1. AIDL `LIBRARY_API_KEY`

| Факт | Где |
|---|---|
| Константа используется **ровно в одном месте**: `apiKey.equals(BuildConfig.LIBRARY_API_KEY)` | `PluginApiService.java:149` |
| Отдаёт при верном ключе: `KEY_IMEI`, `KEY_SERIAL` | `PluginApiService.java:148–156` |
| Потребитель в `lib`: `QurityMDM.setApiKey` → `MDMService.queryConfig(apiKey)` → AIDL | `QurityMDM.java:95,240`, `MDMService.java:150–173`, `IMdmApi.aidl:66` |
| **Живых потребителей AIDL у плагинов НЕТ:** в dex трёх плагинов на устройстве (`kz.qurity.shumomer`, `kz.qurity.qinfonit`, `kz.qrity.m3`) — **0** вхождений `IMdmApi`/`MDMService`/`QurityMDM`/`queryConfig`/`queryPrivilegedConfig` | `01-android-client.md` §1.4.5 «з» |
| **Собранных AAR нет:** в `lib/build/**` только локальные артефакты сборки; опубликованных AAR у внешних потребителей нет | `lib/build/outputs/aar/lib-release.aar` |
| Сравнение ключа — **обычный `String.equals`**, не constant-time | `PluginApiService.java:149` |
| `queryConfig()` (без ключа) **делегирует** в `queryPrivilegedConfig(null)` | `PluginApiService.java:122` |

**Риск.** Ключ — compile-time константа; обфускация R8 строковые литералы **не скрывает**. Владелец APK
извлекает ключ и получает IMEI/serial **любого** устройства парка через локальный Binder. Плюс дефект
`equals` (не constant-time, `04 §5.4`).

**Границы.** Физически `LIBRARY_API_KEY` защищает **только два поля**: IMEI и serial. Прочие поля
(`SERVER_HOST`, `deviceId`, custom1–3, флаги) отдаются **без ключа** — их защищает не ключ, а
`PluginApiAccessPolicy` (владелец UID, техдолг №30). А `queryConfig()` (без ключа) уже закрыт своим
процессом (техдолг №33). То есть ключ — «замок, ключ от которого напечатан на самой дверце».

**Ключевая вводная (решение владельца, 2026-12-26): AIDL-метод `queryPrivilegedConfig(String apiKey)`
не нужен; собранных AAR нет** ⇒ Binder-совместимость ломать нечего, метод можно удалить целиком.

### 1.2. Не-подписывающие用途 `REQUEST_SIGNATURE`

| Потребитель | Формула | Живой? | Проверка на сервере |
|---|---|---|---|
| `QrApnCrypto.decryptIfEncrypted` ← `ApnBootstrapManager:68` | `SHA-256(secret + "qmdm-apn-v1")`, AES-256-GCM | **жив** | сервер `ApnQrCipher` (`QrProvisioningService:79,365`) шифрует тем же секретом |
| `InstallUtils.getRequestSignature:353` ← `downloadFile:311`, `QmdmGlideModule:110` | `SHA1(secret + filepath)` → `X-Request-Signature` | **жив** (2 вызова; `MainActivity:2799` — закомментирован) | **сервер заголовок НЕ проверяет** |
| `MigrationHelper:82` ← `ConfigUpdater.checkServerMigration` | `SHA1(secret + deviceId)` → параметр signature | **жив** | **сервер параметр НЕ использует** |
| `PushNotificationMqttWrapper:263` | `SHA1("qmdm" + secret)` — MQTT-пароль | **мёртв на сборке** (`QMDM_MQTT_PASSWORD` задан) | MQTT-брокер |

**Критичный факт (решающий):** `X-Request-Signature` на сервере **мёртв** —
- `HmdmPublicApiController` (строки 146, 160, 191, 203) объявляет `@RequestHeader(value = "X-Request-Signature", required = false) String signature`, но **ни в одном методе значение не читает**;
- `SecurityConfig:279` — `X-Request-Signature` только в `setExposedHeaders(...)` (CORS), не в правилах безопасности;
- раздача `/files/**` (`WebConfig.addResourceHandler`) — `permitAll()` (`SecurityConfig:121`), подписи не требует;
- живая HMAC-проверка (`HmacSignatureFilter` → `DeviceAuthKeyService.verify`) работает с **`X-Signature`/`X-Timestamp`**, не с `X-Request-Signature`.

Итог: legacy-подпись файлов/миграции **ничего не защищает** — она не проверяется.

## 2. Решения

| № | Решение | Обоснование |
|---|---|---|
| 1 | **A-remove: удалить `LIBRARY_API_KEY` и метод `queryPrivilegedConfig(String apiKey)` целиком** (AIDL + `PluginApiService` + `lib` + `build.gradle` + `local.properties` инструкции) | Метод не нужен, AAR нет, потребителей нет (проверено). Секрет исчезает **физически**, а не перепрятывается. `queryConfig()` переводится на приватный билдер `Bundle` |
| 2 | **`queryConfig()` остаётся** как есть (только своему процессу, `canCallQueryConfig`, техдолг №33) | Ключа не требует, уже закрыт |
| 3 | **IMEI/serial через AIDL больше не отдаются никому.** Данные не исчезают: уходят на сервер в `DeviceInfo` (`imei`, `imei2`, `serial`) по подписанному `/rest/**` (per-device ключ, ADR-030) | Удаляется не информация, а лишний **локальный канал её выдачи сторонним приложениям** |
| 4 | **AIDL-версию не поднимать** (`getVersion` остаётся `113`) | Контракт сужается; SDK-потребителей нет |
| 5 | **`lib`-модуль: удалить** `QurityMDM.setApiKey/getImei/getSerial`, `MDMService.queryConfig(String apiKey)`, `MDMError.ERROR_KEY_NOT_MATCH`, поля `apiKey`/`imei`/`serial`; ветку «с ключом» в `onMDMConnected` заменить на прямой `queryConfig()` | Иначе SDK останется с мёртвым API, зовущим удалённый AIDL-метод |
| 6 | **QR/APN (B1-a): отдельный контурный ключ** `QMDM_QR_APN_KEY` (сервер) ↔ `BuildConfig.QR_APN_KEY` (клиент) вместо `shared-secret`/`REQUEST_SIGNATURE`. Формула и соль (`qmdm-apn-v1`) не меняются | Развязывает QR-обфускацию от рельса подписи. Пустой ключ ⇒ открытый JSON (обратная совместимость) |
| 7 | **Честная граница QR/APN:** ключ **физически остаётся в APK** — до bootstrap **нет канала** (нет APN → нет связи → нет сервера). Передача ключа «по каналу» невозможна по природе этапа | Зафиксировать в §4.1 как **обфускацию** (`04 §3b`), а не защиту от разбора APK |
| 8 | **L3: legacy `X-Request-Signature` удалить целиком** — клиентские вызовы (`InstallUtils.getRequestSignature`, `downloadFile:311`, `QmdmGlideModule:110`), `MigrationHelper`/`GetServerConfigTask` (SHA-1 signature), параметр `REQUEST_SIGNATURE_HEADER` из `ServerService` (4 метода) и dead-пути `*Secure` (SHA-1 ответа), backend-параметры в `HmdmPublicApiController` (4 шт.), `SecurityConfig` CORS-expose | Сервер заголовок **не проверяет**, `/files/**` = `permitAll()` — удаляем то, что никогда не защищало |
| 9 | **MQTT-fallback (`PushNotificationMqttWrapper:263`)** — удалить fallback-ветку SHA-1 | Мёртвая на сборке (`QMDM_MQTT_PASSWORD` задан); MQTT за TLS + пароль контура (ADR-029) |
| 10 | **После ADR-031 `REQUEST_SIGNATURE` исчезает как основание любой защиты.** В APK остаётся только `QR_APN_KEY` (обфускация QR) | Закрывает §4.1 полностью |

## 3. Что запрещено

- ❌ **Оставлять `LIBRARY_API_KEY` «на всякий случай»** — метод не нужен, потребителей нет; это перепрятывание, а не закрытие.
- ❌ **После удаления оставлять `queryConfig()` делегирующим в удалённый метод** — сломается свой процесс (техдолг №33 вернулся бы).
- ❌ **Хранить/логировать IMEI/serial через AIDL** — канал удаляется; значения те же, что уходят на сервер.
- ❌ **Передавать QR-ключ в QR-payload** — сканер получит и шифртекст, и ключ (обфускация = 0). Ключ — только в APK.
- ❌ **Логировать ключи** (QR/SDK) — ни в `RemoteLogger`, ни в backend-логи, ни в аудит; только факт.
- ❌ **Ослаблять рабочую подпись** `X-Signature`/`X-Timestamp` / `HmacSignatureFilter` / `DeviceAuthKeyService` (ADR-030) — другой контур.
- ❌ **Вводить SHA-1 в новом коде** (`04 §5.3`): при L3 SHA-1-пути **удаляются**, а не заменяются.
- ❌ **Трогать нужные AIDL-транзакции** (`log`, `queryAppPreference`, `setAppPreference`, `commitAppPreferences`, `getVersion`, `setCustom`) — удаляется **только** `queryPrivilegedConfig`.

## 4. Следствия

- **Android:** `IMdmApi.aidl` (−1 метод), `PluginApiService` (−метод, −константы IMEI/SERIAL/ERROR, −импорт `BuildConfig`), `lib/**` (−`setApiKey`/`getImei`/`getSerial`/`queryConfig(apiKey)`), `InstallUtils`/`QmdmGlideModule`/`MigrationHelper` (−`X-Request-Signature`), `PushNotificationMqttWrapper` (−SHA-1 fallback), `app/build.gradle` (−`LIBRARY_API_KEY`, +`QR_APN_KEY`), `ApnBootstrapManager` (ключ QR).
- **Backend:** `QrProvisioningService` (читает `QMDM_QR_APN_KEY`), `HmdmPublicApiController` (−4 мёртвых `@RequestHeader`), `SecurityConfig` (−CORS-expose), `application.yml` (+`qmdm.security.qr-apn-key`).
- **БД/миграции:** нет.
- **Контракт API:** форма маршрутов **не меняется** (пути/методы/типы); снимок `api-surface.txt` — **дифф только удаление** мёртвого `header:X-Request-Signature` у 4 маршрутов `/rest/**` (заголовок никогда не читался сервером → HTTP-контракт не затронут; устройства, присылающие его, работают как прежде). Снимок перегенерирован, дифф приложен к ADR.
- **R8:** новые keep-правила не нужны (удаляем, не добавляем).
- **env:** `QMDM_QR_APN_KEY` (сервер) = `QMDM_QR_APN_KEY` в `local.properties` клиента. `QMDM_LIBRARY_API_KEY` не используется (убрать из инструкций).
- **`04-security-mdm.md` §4.1:** техдолг `REQUEST_SIGNATURE`/`LIBRARY_API_KEY` **закрывается**.

## 5. Триггеры пересмотра / бэклог

1. **Появление реального потребителя AIDL (плагина), которому нужен IMEI локально** — вернуть доступ **по владельцу UID**, **без** общего секрета. Отдельное решение.
2. **mTLS / подпись плагина** (`protectionLevel="signature"`) — если плагины переподписать одним ключом (парка нет). Тогда привилегированные данные решаются криптографически.
3. **Усиление QR-обфускации** — если пароль APN признают критичным: ключ с сервера для последующих QR (первичный bootstrap всё равно без канала).

## 6. Источники

- `.clinerules/04-security-mdm.md` §1.2, §1.3, §2, §3b, §4.1, §5.3, §5.4, §8.
- `.clinerules/01-android-client.md` §1.4.5 «ж»/«з», §2.4.
- `.clinerules/03-api-contracts.md` §2.0, §3, §7.
- Код Android: `service/PluginApiService.java`, `lib/src/main/aidl/kz/qurity/mdm/IMdmApi.aidl`,
  `lib/src/main/java/kz/qurity/mdm/{MDMService,QurityMDM}.java`, `util/InstallUtils.java`,
  `helper/QmdmGlideModule.java`, `helper/MigrationHelper.java`, `util/PushNotificationMqttWrapper.java`,
  `util/QrApnCrypto.java`, `helper/ApnBootstrapManager.java`, `app/build.gradle`.
- Код backend: `controller/hmdm/HmdmPublicApiController.java`, `security/SecurityConfig.java`,
  `config/WebConfig.java`, `service/provisioning/{QrProvisioningService,ApnQrCipher}.java`,
  `src/main/resources/application.yml`.
- `memory-bank/adr-030-per-device-hmac.md`, `plan-per-device-hmac.md`, `techContext.md` §3.0.
