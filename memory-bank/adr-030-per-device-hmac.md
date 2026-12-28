# ADR-030: Per-device HMAC-ключ для контура устройств (закрытие остаточного риска утечки APK)

**Статус:** принято (2026-12-26), **в реализации**. Реализация — `memory-bank/plan-per-device-hmac.md`.
**Связано:** `.clinerules/04-security-mdm.md` (§1.2 секреты в логах, §1.3 хранение на устройстве,
§2 недоверенный ввод, §4.1 известные секреты — **этот ADR переводит остаточный риск из «принят» в «закрыт»**,
§5 криптография), `.clinerules/03-api-contracts.md` (§2.0 подпись `/rest/**`, §3 контур устройств),
`.clinerules/01-android-client.md` (§1.3 Keystore, §1.4 R8/keep, §2.4 только `ServerService`),
`.clinerules/02-server-backend.md` (§4 Flyway, §6a.2 имена колонок), `memory-bank/adr-029-mqtt-tls.md`
(предыдущая итерация закрытия того же класса рисков — MITM канала управления).

---

## 1. Контекст

Контур устройств `/rest/**` — публичный (доступен из интернета) и защищён **HMAC-SHA256-подписью**
запроса: заголовки `X-Signature` + `X-Timestamp`, каноническая строка
`METHOD \n URI \n TIMESTAMP \n BODY` (`HmacSignatureValidator`, `SignatureInterceptor`).

**Проблема (техдолг, `04-security-mdm.md` §4.1, «остаточный риск»):** ключ подписи — **один общий
секрет на весь парк** (`QMDM_SHARED_SECRET` на backend ↔ `QMDM_REQUEST_SIGNATURE` в `local.properties`
клиента). Он инлайнится в APK как **compile-time константа** (`buildConfigField`), которую обфускация R8
**не скрывает** (строковые литералы сохраняются). Проверено по коду:

| Слой | Факт | Файл |
|---|---|---|
| Клиент | Подпись считает `CryptoHelper.getHmacSha256Base64(BuildConfig.REQUEST_SIGNATURE, …)` | `SignatureInterceptor` |
| Клиент | Секрет — `buildConfigField("String","REQUEST_SIGNATURE", …)` из `local.properties` | `app/build.gradle:145` |
| Backend | Один `shared-secret`, сравнение constant-time | `HmacSignatureValidator` |
| Backend | Строгий режим включён на контуре (`QMDM_REQUIRE_SIGNATURE=true`) | `.env` контура |

**Следствие:** владелец APK (или любой, кто извлёк константу) может подписывать **любой** запрос
`/rest/**` **от имени любого `{number}`** — включая подтверждения `factory_reset`/`reboot`, выгрузку
логов/локаций, удалённую поддержку. Это и есть «остаточный риск» §4.1.

**Ограничение стенда:** **парка нет** — в работе **два тестовых устройства** (`RF8N90KMN9J`,
`RF8NA0A7SPB`, `techContext.md` §3.0), оба можно перепрошить. Поэтому **обратная совместимость не
требуется** — можно сделать жёсткую замену без переходного периода и dual-режима проверки.

## 2. Решения

| № | Решение | Обоснование |
|---|---|---|
| 1 | **Per-device HMAC-ключ для подписи `/rest/**`.** Сервер при enrollment выдаёт устройству **уникальный** ключ; клиент хранит его в **Android Keystore** (неэкспортируемый HMAC-ключ) и подписывает **только им**. Общий секрет для подписи `/rest/**` **больше не принимается** | Закрывает именно §4.1: подпись привязана к устройству, утечка APK не даёт ключей парка. Проверенный паттерн — `AdminTotpStore` (импорт HMAC-ключа в Keystore, `Mac` над ключом, сырой ключ не читается) |
| 2 | **Ключ выбирается по `{number}` из пути** (не из тела) | `{number}` уже входит в каноническую строку подписи; тело — недоверенный ввод (`04 §2`). Подделка «чужого номера» потребует ключа того устройства |
| 3 | **Сервер хранит только SHA-256 хеш ключа** (`devices.auth_key_hash`), сравнение constant-time; **сырой ключ не хранится** | Эталон — `remote_sessions.token_hash`. Утечка БД не даёт возможности подписывать запросы |
| 4 | **Ключ НЕ кладётся в `ServerConfig`.** Выдаётся **новым полем верхнего уровня** `ServerConfigResponse.authKey`, только когда выдаётся/ротируется | Клиент сериализует **весь** `ServerConfig` в JSON настроек (`SettingsHelper`, `ServerConfig.class`) → секрет в открытом файле. `ServerConfig` — конфигурация (общая, из панели); ключ — device-specific. Смешивать нельзя (`04 §1.3`) |
| 5 | **Каноническая строка подписи не меняется** (`METHOD\nURI\nTS\nBODY`) | Клиент и сервер уже согласованы; меняется **только ключ**, которым считается HMAC. Меньше поверхности ошибок |
| 6 | **Жёсткий cutover, без fallback-режима** (общий секрет для подписи не принимается вообще) | Парка нет, оба устройства перепрошиваются. Dual-режим — лишняя сложность и лишняя ветка «принять старую подпись», которую потом всё равно удалять |
| 7 | **Enrollment остаётся exempt-путём подписи** (ключ выдаётся до первого подписанного запроса) | Разрывает «курицу и яйцо»: устройство получает ключ по HMAC-непроверяемому пути, но enrollment уже гейтится наличием устройства в БД (`403`) + лицензией |
| 8 | **Ротация ключа из панели** — `POST /api/devices/{deviceId}/auth-key/rotate` (`device:write`, аудит) | Путь восстановления при компрометации/подозрении; дёшево и симметрично другим device-действиям |
| 9 | **`REQUEST_SIGNATURE` в APK остаётся** для **не-подписывающих**用途: QR-шифрование APN (`QrApnCrypto`), `ApnBootstrapManager`, `MigrationHelper`, `InstallUtils`, MQTT-пароль (legacy-fallback при пустом `QMDM_MQTT_PASSWORD`) | Это **отдельные** подсистемы, не «остаточный риск подписи». Смешивать их с этой задачей нельзя (риск регрессии MQTT/QR). Остаётся как отдельный остаток — см. §5 |
| 10 | **`LIBRARY_API_KEY` (AIDL, `queryPrivilegedConfig`) — отдельной задачей** | Другой контур (Binder/AIDL, не `/rest/**`); закрывается per-device/подписью плагина. В этом ADR фиксируется как остаток, не реализуется |
| 11 | **Legacy SHA-1 `X-Request-Signature` на enrollment и мёртвая `X-Response-Signature`** | `CHECK_SIGNATURE=false` в сборке, backend `X-Response-Signature` не выдаёт → клиентская обратная проверка фактически мертва. Убираем SHA-1-путь на enrollment (переходим на полноценный разбор `ServerConfigResponse`), подпись ответа per-device ключом — бэклог (§5) |

## 3. Что запрещено

- ❌ **Класть ключ в `ServerConfig`** или в любое поле, которое клиент сериализует в настройки (`SettingsHelper`) — секрет в открытом файле (`04 §1.3`).
- ❌ **Хранить сырой ключ на сервере** — только SHA-256 хеш (эталон `token_hash`).
- ❌ **Логировать значение ключа** — ни в `RemoteLogger`, ни в backend-логи, ни в аудит. В логах — только факт (`issued`/`rotated`/`used-via device key vN`) и **без** значения (`04 §1.2`).
- ❌ **Сравнивать подписи через `String.equals`** — только `MessageDigest.isEqual` (constant-time, `04 §5.4`).
- ❌ **Оставлять fallback «общий секрет» в проверке подписи** `/rest/**` — это не закрывает риск, а маскирует его (аналог ADR-029 §3 про Paho 1.2.0).
- ❌ **`SecureRandom` → что угодно иное** для генерации ключа (`04 §5.6`).
- ❌ **Публиковать ключ в QR/`ServerConfig`/push** — выдача только в защищённом ответе enrollment (TLS) → сразу в Keystore.
- ❌ **Трогать `REQUEST_SIGNATURE`-пути QR/APN/MQTT в этой задаче** — отдельные подсистемы (решение №9).

## 4. Следствия

- **БД:** миграция **V63** — `devices.auth_key_hash varchar(64)`, `auth_key_issued_at timestamptz`,
  `auth_key_version int not null default 0`. Аддитивна (откат кода её не требует).
- **Контракт:** новое поле `ServerConfigResponse.authKey` (верхний уровень, не в `ServerConfig`) —
  аддитивно, форма маршрутов **не меняется**; новый маршрут панели `POST /api/devices/{deviceId}/auth-key/rotate`
  → `api-surface.txt` дифф **только добавление** (перегенерировать `updateApiSnapshot`).
- **Клиент:** `helper/DeviceAuthKeyStore` (по образцу `AdminTotpStore`), правка `SignatureInterceptor`
  (подпись только Keystore-ключом), приём ключа в `GetServerConfigTask`.
- **R8:** новые DTO в `launcher/json/**` (keep уже действует); `DeviceAuthKeyStore` — прямые вызовы, keep не нужен.
- **env backend:** `QMDM_PER_DEVICE_KEY_ENABLED` (по умолчанию on). Общий секрет для подписи `/rest/**`
  больше не проверяется (жёстко).
- **`04-security-mdm.md` §4.1:** техдолг `REQUEST_SIGNATURE`/`LIBRARY_API_KEY` разделяется — подпись
  `/rest/**` **закрыта** этим ADR; `LIBRARY_API_KEY` и не-подписывающие用途 `REQUEST_SIGNATURE` —
  остаток (см. §5).

## 5. Триггеры пересмотра / бэклог

1. **`LIBRARY_API_KEY` (AIDL `queryPrivilegedConfig`)** — per-device ключ или подпись приложения-плагина.
   Отдельная задача (другой контур — Binder, не `/rest/**`).
2. **Не-подписывающие用途 `REQUEST_SIGNATURE`** (QR-шифрование APN, `ApnBootstrapManager`,
   `MigrationHelper`, `InstallUtils`, MQTT-fallback) — перевести на сгенерированный на контуре ключ
   (не «прошитый» секрет) отдельным решением; либо вынести в Keystore клиента при первом запуске.
3. **Подпись ответа сервера per-device ключом** (`X-Response-Signature`) — сейчас мертва
   (`CHECK_SIGNATURE=false`, backend не выдаёт); реализовать как усиление против MITM **ответа**, если
   появится требование (клиент обязан сверять).
4. **mTLS (клиентские сертификаты)** — альтернативная модель привязки устройства; дороже в раздаче/ротации.
   Триггер — появление регламентного требования. **Оценка и план перехода — `memory-bank/adr-032-mtls-evaluation.md`**
   (mTLS сейчас не внедрён; модель — «mTLS **поверх** HMAC», не вместо).
5. **Хранение ключа только в сильном боксе** — если появится требование key-attestation (StrongBox/TEE)
   с проверкой на сервере.

## 6. Источники

- `.clinerules/04-security-mdm.md` §1.2, §1.3, §2, §4.1, §5, §8 (чек-лист).
- `.clinerules/03-api-contracts.md` §2.0 (HMAC-подпись), §3 (контур устройств), §7 (Contract Guard).
- `.clinerules/01-android-client.md` §1.3 (Keystore), §1.4 (R8), §2.4 (`ServerService`).
- `.clinerules/02-server-backend.md` §4 (Flyway), §6a.2 (имена колонок / тест-страж).
- Код: `backend/.../security/HmacSignatureFilter.java`, `HmacSignatureValidator.java`,
  `backend/.../controller/hmdm/HmdmPublicApiController.java`,
  `backend/.../service/DeviceService.java`, `backend/.../dto/hmdm/ServerConfigResponse.java`,
  `app/.../server/SignatureInterceptor.java`, `app/.../helper/AdminTotpStore.java`,
  `app/.../helper/CryptoHelper.java`, `app/.../task/GetServerConfigTask.java`,
  `app/.../helper/SettingsHelper.java`, `app/build.gradle`.
- `memory-bank/adr-029-mqtt-tls.md`, `memory-bank/plan-mqtt-stack.md` §5, `memory-bank/techContext.md` §3.0.
