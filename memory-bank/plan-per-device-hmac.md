# План: Per-device HMAC-ключ для `/rest/**` (закрытие остаточного риска утечки APK)

**Статус:** 🔄 В РЕАЛИЗАЦИИ (2026-12-26). Решение — `memory-bank/adr-030-per-device-hmac.md`.
**Связано:** `.clinerules/04-security-mdm.md` (§1.2, §1.3, §2, §4.1, §5), `.clinerules/03-api-contracts.md`
(§2.0, §3, §7), `.clinerules/01-android-client.md` (§1.3, §1.4, §2.4), `.clinerules/02-server-backend.md`
(§4, §6a.2), `.clinerules/workflows/deploy.md`, `memory-bank/adr-029-mqtt-tls.md`, `memory-bank/plan-mqtt-tls.md`.

---

## 1. Постановка задачи

Контур `/rest/**` защищён HMAC-подписью, но ключ — **общий на весь парк** и лежит в APK как
compile-time константа (обфускация R8 её не скрывает). Требуется: **заменить общий секрет
per-device ключом** так, чтобы:

1. подпись `/rest/**` считалась **уникальным ключом устройства**, хранимым в Android Keystore;
2. сервер хранил только **хеш** ключа и выбирал ключ по `{number}` из пути;
3. ключ **не попадал** в `ServerConfig`/настройки клиента/логи/аудит;
4. старое (общий секрет) в проверке подписи `/rest/**` **не принималось вовсе** (жёсткий cutover);
5. была **ротация** ключа из панели (путь восстановления);
6. enrollment остался точкой выдачи ключа (exempt-путь).

## 2. Установленные факты (проверено по коду, не по памяти)

| # | Что | Где | Значение |
|---|---|---|---|
| 1 | Каноническая строка подписи | `HmacSignatureValidator.buildStringToSign` | `METHOD \n URI \n TS \n BODY` |
| 2 | Заголовки | `SignatureInterceptor` | `X-Signature` (Base64 HMAC-SHA256), `X-Timestamp` |
| 3 | Секрет клиента | `SignatureInterceptor.getSharedSecret` | `BuildConfig.REQUEST_SIGNATURE` |
| 4 | Секрет backend | `HmacSignatureValidator` | `${qmdm.security.shared-secret}` (env `QMDM_SHARED_SECRET`) |
| 5 | Режим контура | `.env` контура | `QMDM_REQUIRE_SIGNATURE=true` |
| 6 | Exempt-пути | `application.yml` | `/actuator/health/**`, `/rest/public/sync/configuration/**`, `/rest/artifacts/upload/**` |
| 7 | Проверка | `HmacSignatureFilter` | `/rest/**` кроме exempt и WS; `MessageDigest.isEqual` |
| 8 | Клиентское хранилище конфигурации | `SettingsHelper` | **весь** `ServerConfig` сериализуется в JSON (`ServerConfig.class`) |
| 9 | Паттерн Keystore | `AdminTotpStore` | `importKey` неэкспортируемого HMAC-ключа + `Mac` над ключом |
| 10 | HMAC-хелпер | `CryptoHelper.getHmacSha256Base64` | HMAC-SHA256 → Base64 (для non-Keystore пути) |
| 11 | Enrollment | `GetServerConfigTask` | `getServerConfigPlain` / `getServerConfigSecure` (по `BuildConfig.CHECK_SIGNATURE`) |
| 12 | `CHECK_SIGNATURE` | `app/build.gradle:148` | **`false`** → используется plain-путь |
| 13 | `X-Response-Signature` backend | — | **не выдаётся** (только CORS-expose в `SecurityConfig`) |
| 14 | Устройство-сущность | `model/Device` | есть `enrollmentToken`; `devices` — целевая таблица |
| 15 | Следующая миграция | `db/migration` | **V63** (последняя V62) |
| 16 | `REQUEST_SIGNATURE` — прочие用途 | `QrApnCrypto`, `ApnBootstrapManager`, `MigrationHelper`, `InstallUtils`, `PushNotificationMqttWrapper` | **не трогаем** (ADR-030 §9) |
| 17 | Contract Guard | `backend/api/api-surface.txt` + `ApiSurfaceSnapshotTest` | новый маршрут → дифф только добавление |

## 3. Целевая схема

```mermaid
sequenceDiagram
    participant D as Android (Keystore: ключ)
    participant S as Backend
    Note over D,S: Enrollment (exempt от подписи)
    D->>S: POST /rest/public/sync/configuration/{number}
    S->>S: ключа нет → SecureRandom(32), сохранить SHA-256
    S-->>D: ServerConfigResponse{ data, authKey=<сырой один раз> }
    D->>D: importKey в Android Keystore (неэкспортируемый HMAC)
    Note over D,S: Любой последующий /rest/**
    D->>D: HMAC-SHA256(Keystore-ключ, "METHOD\nURI\nTS\nBODY")
    D->>S: X-Signature + X-Timestamp
    S->>S: ключ по {number} из пути → SHA-256 → isEqual
    S-->>D: 200 (или 401 при несовпадении)
```

- **Ключ:** 32 байта `SecureRandom` → base64url. На сервере — **SHA-256 hex** (`devices.auth_key_hash`).
- **Подпись:** та же каноническая строка; меняется только **ключ**.
- **Хранение на устройстве:** неэкспортируемый HMAC-ключ Keystore (сырой ключ не читается после импорта).

## 4. Шаги реализации

### Шаг 1 — БД: миграция V63

```sql
ALTER TABLE devices ADD COLUMN IF NOT EXISTS auth_key_enc text;
ALTER TABLE devices ADD COLUMN IF NOT EXISTS auth_key_hash varchar(64);
ALTER TABLE devices ADD COLUMN IF NOT EXISTS auth_key_issued_at timestamptz;
ALTER TABLE devices ADD COLUMN IF NOT EXISTS auth_key_version integer NOT NULL DEFAULT 0;
```

- Сущность `Device`: поля `authKeyEnc`, `authKeyHash`, `authKeyIssuedAt`, `authKeyVersion` —
  каждое с явным `@Column(name = "...")` (`02 §6a.2`). Производных getter-проекций не добавлять.
- **Тест-страж** `DeviceAuthKeySchemaTest`: набор колонок сущности ↔ `ALTER`/`CREATE` из миграции.
- **Критерий:** `ddl-auto: validate` не падает (проверка — на контуре после выката).

### Шаг 2 — Backend: выдача и проверка ключа

1. `util/DeviceAuthKeyPolicy` (**чистые функции**, JVM-тесты): генерация ключа
   (`SecureRandom` 32 → base64url), SHA-256-хеш (hex), проверка формата. Ввод-вывод — отдельно.
2. `service/DeviceAuthKeyService`:
   - `issueIfMissing(Device)`: если ключа нет → сгенерировать, сохранить **шифртекст** (`auth_key_enc`)
     + хеш (`auth_key_hash`), вернуть **сырой** ключ (единоразово); иначе `null`;
   - `rotate(Device)`: всегда новый ключ (панельное действие);
   - `verify(deviceNumber, signature, ts, method, uri, body)`: найти устройство, расшифровать
     `auth_key_enc` → HMAC-SHA256 над канонической строкой → `MessageDigest.isEqual`.
3. **Схема хранения (обязательно):** сервер должен посчитать HMAC **тем же ключом**, поэтому
   хранится **сам ключ зашифрованным** (`auth_key_enc`, AES-256-GCM, ключ шифрования — контурный
   env-секрет `QMDM_AUTH_KEY_ENC_KEY`), плюс SHA-256 хеш (`auth_key_hash`) — для быстрых операций и
   как страховка. При пустом ключе шифрования — **fail-closed** (выдача откатывается, открытый текст
   не сохраняется).
4. `HmacSignatureFilter`: для `/rest/**` (кроме exempt/WS) — извлечь `{number}` (последний сегмент
   пути), вызвать `deviceAuthKeyService.verify(...)`. **Общий секрет больше не используется.**
   `requireSignature=true` → `401` при несовпадении; `false` → режим наблюдения (лог).
5. Enrollment (`DeviceService.getHmdmConfigForDevice`): если ключ только что выдан — положить сырой
   ключ в **верхнеуровневое** поле `ServerConfigResponse.authKey` (не в `ServerConfig`!).
6. Панель: `POST /api/devices/{deviceId}/auth-key/rotate` (`device:write`, аудит `UPDATE`/`DEVICE`
   c `details={action:"auth-key-rotate"}`, **без значения ключа**).
7. `application.yml`: `qmdm.security.per-device-key.enabled: ${QMDM_PER_DEVICE_KEY_ENABLED:true}`;
   `qmdm.security.auth-key-enc-key: ${QMDM_AUTH_KEY_ENC_KEY:}` (AES-ключ, base64).
8. `updateApiSnapshot` — новый маршрут в снимок (дифф только добавление).
9. Тесты: `DeviceAuthKeyPolicyTest`, `DeviceAuthKeyServiceTest` (issue/rotate/verify, constant-time,
   «сырой ключ не логируется»), `HmacSignatureFilterTest` (валид per-device → pass; невалид → 401;
   exempt → pass; подпись общим секретом → 401).

### Шаг 3 — Android-клиент

1. `helper/DeviceAuthKeyStore` (по образцу `AdminTotpStore`):
   - `importKey(base64Key)` → `importKey` в Android Keystore как **неэкспортируемый HMAC-SHA-256** ключ
     (`KeyProtection`, алиас `qmdm_device_hmac_v1`);
   - `boolean hasKey()`; `String sign(String canonical)` → `Mac("HmacSHA256")` над Keystore-ключом → Base64;
   - `clear()`. Сбой крипто → `null` (fail-closed: сервер вернёт `401`).
   - **Значение ключа никогда не логируется.**
2. `SignatureInterceptor`:
   - `getSharedSecret()` удалить; подпись считать `DeviceAuthKeyStore.sign(stringToSign)`;
   - если ключа нет — не подписывать, `RemoteLogger` `WARN` «device auth key missing» (сервер → 401).
3. `GetServerConfigTask`:
   - добавить поле `authKey` в `json/ServerConfigResponse` (keep действует);
   - после успешного разбора: если `authKey != null` → `DeviceAuthKeyStore.importKey(authKey)`;
   - `getServerConfigSecure` (мёртвая SHA-1-проверка) — привести в порядок (ADR-030 §11).
4. R8: новых rules не требуется (`launcher/json/**` под keep; `DeviceAuthKeyStore` — прямые вызовы).
5. Unit-тесты клиентской логики (чистая часть канонической строки — если вынесем в util).

### Шаг 4 — Прогон на устройствах (оба)

1. `compile`/`unit`/`lint`/`assembleMasterRelease` (R8) — BUILD SUCCESSFUL.
2. `RF8N90KMN9J` **и** `RF8NA0A7SPB`: enrollment → ключ выдан → `DeviceAuthKeyStore.hasKey()=true`;
   логи/локации/команды проходят; подпись — per-device ключом (лог «validated via device key vN»).
3. Проверка отказа: временно стереть Keystore-ключ (`clear()`) → `/rest/**` получают `401`
   (подтверждает обязательность per-device подписи).

## 5. Критерии приёмки

| # | Критерий |
|---|---|
| 1 | Enrollment выдаёт `authKey` **один раз**; повторный enrollment ключ не шлёт (уже есть) |
| 2 | Подпись `/rest/**` принимается **только** per-device ключом; общий секрет → `401` |
| 3 | Ключ хранится на сервере **зашифрованным** (`auth_key_enc`); в логах/аудите значения нет |
| 4 | Ключ хранится на устройстве в **Keystore**; в `SharedPreferences`/JSON настроек его нет |
| 5 | `POST /api/devices/{id}/auth-key/rotate` выдаёт новый ключ (старый перестаёт работать) |
| 6 | Оба тестовых устройства на новой сборке: логи/локации/команды работают, 0 FATAL |
| 7 | `api-surface.txt` — дифф только добавление; `typecheck`/`lint`/`test` зелёные |

## 6. План выкатки и откат

**Порядок (нет совместимости → backend и APK выкатываем вместе):**
1. Backend: бэкап исходников + safety-тег `qmdm-backend:pre_perdevkey_<ts>` → `docker compose build backend`
   → `up -d --no-deps backend` (Flyway применит **V63**).
2. APK: собрать, обновить оба устройства (`adb install -r`) **и** каталог «Приложения» панели
   (`application_versions` + served-APK), как для 5.27.0.
3. Пост-проверки: backend `healthy`, Flyway «now at version v63», панель `200`, `/api/**` анонимно `401`;
   прогон на `RF8N90KMN9J`.

**Откат:** миграции аддитивны — откат кода их не требует. Вернуть образ `pre_perdevkey_<ts>` и
предыдущий APK. **Внимание:** пока APK откачен, а backend — новый, старые устройства получат `401`
на `/rest/**` (кроме enrollment) — откат «только backend» без отката APK ломает подпись. Правильный
откат — **парой** (backend+APK) или возврат к предыдущему тегу обоих.

## 7. Трассируемость (требование → реализация → проверка)

| Требование (ADR-030) | Реализация | Проверка |
|---|---|---|
| §2 п.1 per-device HMAC | `DeviceAuthKeyService` + `DeviceAuthKeyStore` | Прогон на устройстве; `HmacSignatureFilterTest` |
| §2 п.2 выбор по `{number}` | `HmacSignatureFilter` из пути | Тест фильтра (чужой номер → 401) |
| §2 п.3 хранить не открытый ключ | `auth_key_enc` (AES-GCM) + `auth_key_hash` | Тест: открытого ключа нет в БД/логах |
| §2 п.4 не в `ServerConfig` | поле `ServerConfigResponse.authKey` | Тест: в `ServerConfig` поля нет |
| §2 п.6 жёсткий cutover | общий секрет исключён из проверки | Тест: подпись общим секретом → 401 |
| §2 п.8 ротация | `POST .../auth-key/rotate` | Тест + аудит `UPDATE`/`DEVICE` |
| §3 запреты | constant-time, no-log-secret, `SecureRandom` | Ревью + тесты |

## 8. Открытые/принятые решения

- **Хранение ключа на сервере:** хранится **зашифрованным** (`auth_key_enc`, AES-GCM, ключ шифрования —
  контурный env-секрет), плюс SHA-256 хеш. Причина — сервер должен посчитать HMAC тем же ключом
  (односторонний хеш для этого не годится). См. Шаг 2.3.
- **`auth_key_hash`** сохранён как страховка/для быстрых операций; не используется как «ключ подписи».
- **`LIBRARY_API_KEY` и не-подписывающие用途 `REQUEST_SIGNATURE`** — остаток (ADR-030 §5), не в этой задаче.

### Дефект, найденный прогоном на устройстве (2026-12-25)

**Кодировка ключа при проверке на сервере.** Первая версия `DeviceAuthKeyService.hmacBase64`
считала HMAC по **строке Base64** ключа (`secret.getBytes(UTF_8)`), тогда как клиент импортирует в
Keystore **сырые байты** (`Base64.decode(...)`) — HMAC не совпадал, все подписанные `/rest/**`
получали `401` (enrollment/exempt работал, устройства конфигурацию получали).

- **Причина:** сервер хранит и расшифровывает ключ как **Base64-строку**; для HMAC её надо
  **декодировать** в сырые байты (`decodeKey`).
- **Исправлено:** `hmacBase64(byte[] key, …)` + `decodeKey(base64)`.
- **Вывод прогона:** статика этого не видит — нужен реальный запрос.
- **Обнаружено только прогоном на живом устройстве** — подтверждает обязательность Шага 4.
  Исправление **требует повторной выкатки backend и повторного прогона** (см. §9 «Статус прогона»).

## 9a. Статус прогона (2026-12-25) — ✅ ЗАВЕРШЁН

- Backend выкачен на контур; Flyway **v63** применена; выдача ключа работает.
- **Прогон выявил дефект кодировки ключа** (см. выше) — исправлен (`hmacBase64(byte[])` + `decodeKey`),
  backend **пересобран и перевыкачен** (`pre_perdevkeyfix_20261225_165825`).
- **✅ Оба устройства прошли подпись per-device ключом:** в логе backend
  `Signature validated via device key v1 for POST /rest/plugins/devicelog/log/list/test3 test3`,
  `Rejected: 0` за 5 минут; `test3` (RF8N90KMN9J) и `RF8NA0A7SPB` шлют логи/локации/detailed info/
  `sync/info`/опрос команд — всё принято.
- **Устройства:** `Device Owner` сохранён (оба), **0 FATAL** (оба), MQTT/push работает
  (`Sending MQTT Ping`, `Got Push Message, type configUpdated`).
- **Пост-проверки контура:** `qmdm-backend Up (healthy)`, панель `200`, `/api/**` анонимно `401`,
  Flyway `now at version v63`.
- **Каталог панели:** served-APK лаунчера заменён новой сборкой (**3 169 795 Б**, sha256 `719ae82a…`),
  `application_versions` id 23 обновлён (checksum+size); скачивание из панели `200`/3169795/sha256 совпал.
  Бэкап `/home/qmdm/perdevkey_apk_bak_20261225-171131/`.
- **Бэкапы выкатки:** теги `qmdm-backend:pre_perdevkey_20261225_153243`,
  `qmdm-backend:pre_perdevkeyfix_20261225_165825`; `/home/qmdm/perdevkey_bak_20261225_153243/` (compose+`.env`).

## 9. Валидация (перед завершением)

- Backend: `.\gradlew.bat compileJava`, `.\gradlew.bat test` (+ `updateApiSnapshot` — маршрут ротации).
- Android: `.\gradlew.bat :app:compileMasterReleaseJavaWithJavac`, `:app:testMasterReleaseUnitTest`,
  `:app:lintMasterRelease`, `:app:assembleMasterRelease`.
- Прогон на `RF8N90KMN9J` **и** `RF8NA0A7SPB` (Шаг 4).
- Выкатка backend + APK по `.clinerules/workflows/deploy.md`; обновить Memory Bank и `CHANGELOG.md`.


