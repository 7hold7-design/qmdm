# План: `LIBRARY_API_KEY` (AIDL) + не-подписывающие用途 `REQUEST_SIGNATURE`

**Статус:** 🔄 В РЕАЛИЗАЦИИ (2026-12-26). Решение — `memory-bank/adr-031-library-key-and-nonsigning-secrets.md`.
**Связано:** `.clinerules/04-security-mdm.md` (§1.2, §1.3, §2, §4.1, §5.3, §5.4), `.clinerules/01-android-client.md`
(§1.4.5 «ж/з»), `.clinerules/03-api-contracts.md` (§2.0, §3, §7), `.clinerules/workflows/deploy.md`,
`memory-bank/adr-030-per-device-hmac.md`, `plan-per-device-hmac.md`.

---

## 1. Постановка задачи

Закрыть остаток ADR-030 §5 (два независимых «секрета в APK»):

1. **AIDL `LIBRARY_API_KEY`** — удалить секрет **и метод** `queryPrivilegedConfig` (метод не нужен,
   потребителей и AAR нет). IMEI/serial через AIDL больше не отдаются.
2. **QR/APN `REQUEST_SIGNATURE`** — развязать обфускацию QR от рельса подписи: отдельный `QMDM_QR_APN_KEY`.
3. **Legacy `X-Request-Signature`** (загрузка файлов, миграция, MQTT-fallback) — **удалить**: сервер
   заголовок не проверяет, `/files/**` = `permitAll()`.

Результат: `REQUEST_SIGNATURE` и `LIBRARY_API_KEY` **исчезают как основание любой защиты**;
остаётся только документированная QR-обфускация под отдельным ключом.

## 2. Установленные факты (проверено по коду)

| # | Что | Где | Значение |
|---|---|---|---|
| 1 | `LIBRARY_API_KEY` — единственная точка | `PluginApiService.java:149` | `apiKey.equals(BuildConfig.LIBRARY_API_KEY)` (не constant-time) |
| 2 | IMEI/serial отдаются при ключе | `PluginApiService.java:148–156` | `KEY_IMEI`, `KEY_SERIAL` |
| 3 | `queryConfig()` делегирует в privileged | `PluginApiService.java:122` | `return queryPrivilegedConfig(null)` |
| 4 | AIDL-метод | `IMdmApi.aidl:66` | `Bundle queryPrivilegedConfig(String apiKey)` |
| 5 | lib-путь | `MDMService.java:150–173`, `QurityMDM.java:95,240` | `setApiKey` → `queryConfig(apiKey)` |
| 6 | Живых потребителей нет | `01 §1.4.5 «з»` | 0 вхождений в dex 3 плагинов |
| 7 | AAR нет | `lib/build/**` | только локальные артефакты |
| 8 | `getVersion` | `PluginApiService.java:102` | `113` (не меняем) |
| 9 | QR-шифрование сервер | `QrProvisioningService.java:79,365` | `@Value("${qmdm.security.shared-secret:}")` |
| 10 | QR-формула | `ApnQrCipher` / `QrApnCrypto` | `SHA-256(secret + "qmdm-apn-v1")`, AES-256-GCM, `enc:v1:` |
| 11 | QR-чтение клиент | `ApnBootstrapManager.java:68` | `QrApnCrypto.decryptIfEncrypted(json, BuildConfig.REQUEST_SIGNATURE)` |
| 12 | `X-Request-Signature` клиент | `InstallUtils.java:353,311`, `QmdmGlideModule.java:110` | `SHA1(secret + filepath)`; `MainActivity:2799` — закомментирован |
| 13 | `X-Request-Signature` сервер | `HmdmPublicApiController.java:146,160,191,203` | параметр объявлен, **не используется** |
| 14 | `/files/**` | `WebConfig.addResourceHandler` + `SecurityConfig:121` | `permitAll()` |
| 15 | migration signature | `MigrationHelper.java:82` | `SHA1(secret + deviceId)`; сервер не использует |
| 16 | MQTT-fallback | `PushNotificationMqttWrapper.java:263` | `SHA1("qmdm" + secret)`; мёртв (`MQTT_PASSWORD` задан) |
| 17 | Contract Guard | `api-surface.txt` | форма маршрутов не меняется → **дифф пуст** |

## 3. Шаги реализации

### Шаг 1 — AIDL A-remove (Android)

1. `lib/src/main/aidl/kz/qurity/mdm/IMdmApi.aidl` — удалить метод `queryPrivilegedConfig(String apiKey)`
   (в конце файла, комментарий «метод удалён в 1.1.x: доступ к IMEI/serial через AIDL снят»).
2. `app/build.gradle` — удалить `buildConfigField("String", "LIBRARY_API_KEY", …)`.
3. `PluginApiService.java`:
   - выделить **приватный** `buildConfigBundle()` (перенести тело `queryPrivilegedConfig` без ветки ключа);
   - `queryConfig()` → `return buildConfigBundle();` (не через удаляемый метод);
   - удалить `queryPrivilegedConfig`, константы `KEY_IMEI`/`KEY_SERIAL`/`KEY_ERROR`, импорт `BuildConfig`;
   - обновить javadoc (убрать «аутентифицированный путь»).
4. `lib/`: удалить `MDMService.queryConfig(String apiKey)`, `MDMError.ERROR_KEY_NOT_MATCH` (если не используется иначе);
   `QurityMDM.setApiKey/getImei/getSerial`, поля `apiKey`/`imei`/`serial`; `onMDMConnected` — ветку «с ключом» заменить на прямой `mdmService.queryConfig()`.
5. `PluginApiAccessPolicy` javadoc — убрать упоминание `queryPrivilegedConfig`.
6. Тесты: `PluginApiAccessPolicyTest` — убрать кейсы, относящиеся к privileged-пути (оставить `canActForPackage`/`canCallQueryConfig`/`ownsPackage`).

### Шаг 2 — QR/APN B1-a (backend + Android)

1. `backend/src/main/resources/application.yml`:
   `qmdm.security.qr-apn-key: ${QMDM_QR_APN_KEY:}` (отдельный от `shared-secret`).
2. `QrProvisioningService.java` — читать `QMDM_QR_APN_KEY` вместо `shared-secret` (поле `qrApnKey`).
3. Android: `app/build.gradle` — `buildConfigField("String", "QR_APN_KEY", "\"${secretOrDefault('QMDM_QR_APN_KEY', '')}\"")`;
   `ApnBootstrapManager.java:68` — `QrApnCrypto.decryptIfEncrypted(json, BuildConfig.QR_APN_KEY)`;
   `QrApnCrypto` javadoc — обновить (не «подписывающий секрет», а «ключ обфускации QR»).
4. Пустой `QMDM_QR_APN_KEY` ⇒ сервер не шифрует (открытый JSON), клиент читает как есть (обратная совместимость).

### Шаг 3 — L3: удаление legacy `X-Request-Signature`

1. `InstallUtils.java` — удалить метод `getRequestSignature`, вызов и заголовок в `downloadFile:311`.
2. `QmdmGlideModule.java` — удалить `getRequestSignature` + `X-Request-Signature` в интерцепторе.
3. `MigrationHelper.java` — удалить генерацию signature (`:80–84`), вызов сервиса без параметра/с пустым.
4. `PushNotificationMqttWrapper.java` — удалить fallback-ветку SHA-1 (`:262–264`).
5. Backend `HmdmPublicApiController.java` — удалить 4 неиспользуемых `@RequestHeader("X-Request-Signature")`.
6. `SecurityConfig.java:279` — убрать `X-Request-Signature` из `setExposedHeaders` (оставить `Authorization`; `X-Response-Signature` — проверить при реализации).

### Шаг 4 — валидация и выкатка

- Android: `:app:compileMasterReleaseJavaWithJavac`, `:app:testMasterReleaseUnitTest`, `:app:lintMasterRelease`, `:app:assembleMasterRelease` (R8).
- Backend: `compileJava`, `test`, `updateApiSnapshot` (убедиться: **дифф пуст**).
- Выкатка по `.clinerules/workflows/deploy.md`: backend (env `QMDM_QR_APN_KEY`) + APK на оба устройства; прогон: enrollment → QR-provisioning с APN → логи/локации → AIDL плагина (без IMEI).
- Обновить: `04 §4.1`/§8, `01 §1.4.5 «ж/з»`, `03-api-contracts.md`, `techContext.md`, `docs/plugin-api-and-app-settings.md`, `progress.md`, `activeContext.md`, `CHANGELOG.md`.

## 4. Критерии приёмки

| # | Критерий |
|---|---|
| 1 | `LIBRARY_API_KEY` отсутствует в коде/`build.gradle`/APK |
| 2 | AIDL `queryPrivilegedConfig` удалён; остальные транзакции работают; `queryConfig()` отвечает своему процессу |
| 3 | IMEI/serial через AIDL не отдаются |
| 4 | QR-APN шифруется/расшифровывается `QMDM_QR_APN_KEY`; round-trip (сервер→QR→клиент) работает на устройстве |
| 5 | `X-Request-Signature` отсутствует в клиенте и backend-параметрах |
| 6 | `api-surface.txt` — **дифф:** 4 маршрута `/rest/**` теряют мёртвый `header:X-Request-Signature`; новых/переименованных/удалённых маршрутов **нет** (снимок перегенерирован, дифф приложен) |
| 7 | `typecheck`/`lint`/`test`/R8 зелёные; прогон на `RF8N90KMN9J` (0 FATAL) |

## 5. Трассируемость (требование → реализация → проверка)

| Требование (ADR-031) | Реализация | Проверка |
|---|---|---|
| §2 п.1 A-remove | AIDL/`PluginApiService`/`lib`/gradle | Юнит-тесты, компиляция, `grep LIBRARY_API_KEY` = 0 |
| §2 п.2 `queryConfig()` жив | приватный `buildConfigBundle()` | тест политики + прогон |
| §2 п.5 lib-чистка | `lib/**` | `:lib:assembleRelease` (AAR собирается) |
| §2 п.6 QR-ключ | `QMDM_QR_APN_KEY` ↔ `QR_APN_KEY` | round-trip тест + прогон QR |
| §2 п.8 L3 | удаление `X-Request-Signature` | `grep` = 0 на клиенте и backend |
| §2 п.9 MQTT-fallback | удаление SHA-1 ветки | `grep` = 0 |
| §4 `api-surface` дифф | заголовки `@RequestHeader` входят в снимок | `updateApiSnapshot` + `git diff`: **только удаление** мёртвого `header:X-Request-Signature` (4 маршрута), без добавлений/удалений маршрутов |
