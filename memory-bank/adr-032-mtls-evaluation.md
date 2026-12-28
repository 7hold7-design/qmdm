# ADR-032: mTLS (клиентские сертификаты) — оценка и план перехода

**Статус:** предложено (2026-12-26). **Не реализуется** — выбрана модель per-device HMAC
(ADR-030, выкачена). Этот ADR фиксирует **оценку**, **границы** и **план перехода**,
чтобы решение о внедрении принималось по фактам, а не «с нуля».
**Связано:** `memory-bank/adr-030-per-device-hmac.md` (§5 п.4 — mTLS как бэклог-триггер;
этот ADR его раскрывает), `memory-bank/adr-031-library-key-and-nonsigning-secrets.md`
(закрытие не-подписывающих секретов), `memory-bank/adr-029-mqtt-tls.md` (TLS канала
управления), `.clinerules/04-security-mdm.md` (§5 криптография, §6 разграничение доступа,
§8 чек-лист), `.clinerules/03-api-contracts.md` §2.0 (подпись `/rest/**`), §7 (Contract Guard),
`.clinerules/01-android-client.md` (§1.3 Keystore, §2.4 `ServerService`),
`.clinerules/02-server-backend.md` (§4 Flyway).

---

## 1. Контекст

### 1.1. Что есть сейчас (проверено по коду 2026-12-26)

Доверие client ↔ server **асимметрично**:

| Направление | Механизм | Есть? |
|---|---|---|
| Клиент → сервер (**аутентификация сервера**) | TLS с серверным сертификатом (`ssl_certificate`/`ssl_certificate_key` в `frontend/nginx.conf` + `nginx.prod.conf`, `ssl_protocols TLSv1.2 TLSv1.3`) | ✅ |
| Сервер → клиент (**аутентификация устройства**) | **per-device HMAC-SHA256** (`X-Signature`+`X-Timestamp`), ключ из Android Keystore, выдан при enrollment (ADR-030) | ✅ |
| Сервер → клиент (**mTLS, клиентский сертификат**) | — | ❌ **нет** |

**Факты по коду (mTLS отсутствует на всех трёх слоях):**

| Слой | Что искали | Результат |
|---|---|---|
| Backend | `server.ssl.client-auth`, `clientAuth`, разбор `X509Certificate` из TLS-handshake | **нет** — Spring Boot не требует клиентский сертификат |
| nginx | `ssl_verify_client`, `ssl_client_certificate` | **нет** — только серверный сертификат + TLS1.2/1.3 |
| Android | `KeyChain`, `KeyManager`, client-cert в TLS | **нет** — `KeyStore.getInstance("AndroidKeyStore")` в `DeviceAuthKeyStore`/`AdminTotpStore` — это **локальное** хранилище (HMAC/TOTP), не TLS-идентичность |

> **Не путать (звучит похоже, но это не mTLS):** `CertificateService`/`ManagedCertificate`/
> `CertInstaller` (G9) — раздача **публичных CA** *устройствам* (доверие устройства к
> внешним сервисам); `LicenseCrypto` (`X509EncodedKeySpec`) — Ed25519-подпись лицензии;
> `ApkSignatureService` — `X509Certificate` **подписи APK**. Ни одно не является клиентским
> сертификатом, предъявляемым backend/nginx.

### 1.2. Проблема, которую гипотетически решает mTLS

Модель per-device HMAC (ADR-030) закрывает остаточный риск утечки APK: ключ не в APK, подпись
привязана к устройству. Но у симметричной модели остаются **две присущие** особенности:

1. **Ключ есть у обеих сторон.** Сервер хранит ключ (в ADR-030 — зашифрованным `auth_key_enc`
   + SHA-256 хеш) → при компрометации и БД, и env-ключа шифрования ключ устройства
   восстанавливаем. mTLS-приватный ключ **никогда не покидает устройство**.
2. **Нет key-attestation.** HMAC-ключ в Keystore доказывает «у меня есть ключ», но не то, что
   ключ рождён в **аппаратном** доверенном окружении и не извлечён. mTLS с ключом в StrongBox/TEE
   (и проверкой attestation на сервере) доказывает больше.

**Разрыв enrollment («курица-яйцо»)** — общий для обеих моделей и **не является** аргументом
за mTLS сам по себе (§3.4).


## 2. Что решили

| № | Решение | Обоснование |
|---|---|---|
| 1 | **mTLS сейчас НЕ внедряем.** Доверие сервер→устройство остаётся на **per-device HMAC** (ADR-030) | HMAC уже закрывает главный риск (утечка APK) при существенно меньшей стоимости. mTLS — заметно дороже (PKI: выдача/ротация/отзыв) и даёт выигрыш **только при регламентном требовании** (key-attestation / требование PKI заказчиком) |
| 2 | **Этот ADR — оценка и план**, а не решение о внедрении. Внедрение начинается **отдельным ADR** при срабатывании триггера (§4) | План перехода без требования — преждевременная работа; но зафиксировать путь заранее нужно, чтобы не проектировать с нуля под давлением |
| 3 | **Модель — «mTLS поверх per-device HMAC», а не «вместо»** | Подпись `X-Signature` полезна и независима (устойчивость к replay по времени, целостность тела, привязка к `{number}`); клиентский сертификат добавляет **транспортную** идентичность. Совмещение даёт defence-in-depth. Полная замена HMAC на mTLS — отклонённый вариант (§3.1) |
| 4 | **Приватный ключ устройства — только в Android Keystore (StrongBox/TEE при наличии), неэкспортируемый** | §1.3 `04-security-mdm.md`; симметрично `DeviceAuthKeyStore`/`AdminTotpStore` |
| 5 | **Сервер хранит только цепочку/отпечаток, не приватный ключ** — как ADR-030 хранит только хеш ключа | Эталон `remote_sessions.token_hash`, `devices.auth_key_hash` |
| 6 | **Триггеры внедрения — явные и исчерпывающие** (§4). Без триггера работ не начинаем | Дисциплина решений: не платить за PKI «на всякий случай» |

## 3. Варианты (оценка)

### 3.1. Отклонено: mTLS **вместо** per-device HMAC

Замена симметричной подписи на клиентский сертификат целиком. **Против:** теряется привязка к
`{number}` в канонической строке (идентичность пришлось бы тащить из сертификата — а сертификат
может быть валиден для устройства, чей `{number}` «сдвинулся» при переразвёртывании),
теряется явная replay-защита по `X-Timestamp`, и всё равно требуется разбор целостности тела.
HMAC-слой придётся переизобретать внутри TLS-идентичности. Итог — больше кода, не меньше.

### 3.2. Кандидат: mTLS **поверх** HMAC (defence-in-depth)

Клиент, помимо HMAC-подписи, предъявляет клиентский сертификат; nginx (`ssl_verify_client on`)
и/или backend (`server.ssl.client-auth=need`) проверяют его до приложения. **За:**
предвыдача сертификата закрывает «курицу-яйцо» enrollment; приватный ключ не на сервере;
возможен key-attestation. **Против:** стоимость PKI (см. §3.3).

### 3.3. Стоимость и риски (мешает внедрять «на всякий случай»)

| Аспект | Оценка |
|---|---|
| Раздача клиентских сертификатов | Новая подсистема: генерация/подпись CA, выдача при развёртывании (QR-extras/DPC), хранение в Keystore, установка приватного ключа (только через Keystore API, не «файлом») |
| **Ротация и срок** | Сертификаты истекают; нужен авто-реест и/или ротация из панели (симметрично `auth-key/rotate`) — иначе парк «сам себя выключит» в один день |
| **Отзыв** | CRL/OCSP либо короткоживущие сертификаты; публичного per-device CRL в нашем контуре нет |
| Инфраструктура | `ssl_verify_client on` на nginx + `ssl_client_certificate` (CA, которым подписываем устройства); MQTT (ADR-029) — **отдельный** TLS-листенер, потребует своей настройки клиентских сертификатов |
| Устройства без связи при развёртывании | Нельзя предъявить сертификат, которого ещё нет → enrollment всё равно остаётся bootstrap-исключением |
| Android-фрагментация | StrongBox — не на всех (`minSdk 24`); key-attestation проверка — вендорозависима |
| Эксплуатация | Новый класс инцидентов: «истёк сертификат», «CA не установлен», «сертификат отозван, устройство потеряно» |

### 3.4. Про enrollment («курица-яйцо»)

И HMAC-per-device, и mTLS нуждаются в **первичном bootstrap-пути**, где доверие опирается не на
ключ устройства, а на **факт наличия устройства в реестре** (`403`, если нет) + лицензия.
mTLS **не устраняет** этот разрыв, а лишь переносит точку выдачи с HMAC-ключа на сертификат
(предвыдача в QR закрывает его только для QR-развёртывания; auto-enrollment по `{number}` —
по-прежнему открыт). Поэтому «закрыть enrollment» — **не** самостоятельный аргумент за mTLS.

## 4. Триггеры пересмотра (внедрять только при их срабатывании)

1. **Регламентное требование PKI/attestation** от заказчика или тендера с проверкой ИБ.
2. **Требование «ключ устройства не хранится на сервере ни в каком виде»** — при невозможности
   принять шифрованное хранение `auth_key_enc` (ADR-030).
3. **Требование key-attestation** (доказать, что ключ рождён в StrongBox/TEE и не извлечён).
4. **Компрометация env-ключа шифрования** `QMDM_AUTH_KEY_ENC_KEY` **вместе** с БД (реальный
   инцидент, показавший недостаточность шифрованного хранения).
5. Переход на **> 1 инстанса backend** или новую платформу, где централизованная точка проверки
   клиентского сертификата (ingress/mTLS-termination) становится организационно дешевле.

**Без срабатывания хотя бы одного триггера** — работы не начинаются.

## 5. Как именно будет реализовано «mTLS поверх HMAC» (детальный план)

> Принцип: **ничего не переписываем, а добавляем второй слой.** HMAC per-device (ADR-030) остаётся
> и проверяется ровно как сейчас (`HmacSignatureFilter` → `DeviceAuthKeyService.verify`); mTLS
> добавляет **транспортную** идентичность устройства (сертификат) — как уточнение «это тот же
> физический узел», а не как замену подписи. В строгом режиме обязательны **оба** слоя.

### 5.0. Точки интеграции (факты по коду — меняем только здесь)

| Слой | Файл / класс | Что делает сейчас | Что добавим |
|---|---|---|---|
| nginx (prod) | `frontend/nginx.prod.conf` (+`qmdm_routes.conf`) | `listen 443 ssl`, серверный cert, `location /rest/` | `ssl_verify_client`, `ssl_client_certificate`, проброс `$ssl_client_*` |
| nginx (локально) | `frontend/nginx.conf` | то же через `include qmdm_routes.conf` | то же (fail-safe: без CA — `optional`) |
| Backend фильтр | `security/HmacSignatureFilter` | HMAC per-device + replay-окно | рядом новый `security/MtlsContextFilter` (отдельный) |
| Backend сервис | `service/DeviceAuthKeyService` | verify подписи по `devices.auth_key_enc` | новый `service/DeviceClientCertService` |
| Backend enrollment | `HmdmPublicApiController` → `dto/hmdm/ServerConfigResponse` | отдаёт `authKey` (верхний уровень) | добавить `clientCert` (тем же приёмом) |
| Android Keystore | `helper/DeviceAuthKeyStore` | импорт HMAC-ключа, `sign()` | новый `helper/DeviceClientCertStore` |
| Android TLS | `server/ServerServiceKeeper.baseClient()` | один OkHttp + `SignatureInterceptor` | `sslSocketFactory`/`KeyManager` клиентского cert (единая точка) |
| Android enrollment | `task/GetServerConfigTask.applyAuthKey()` | импорт `authKey` | рядом `applyClientCert(response)` |

**Почему `MtlsContextFilter` — отдельный, а не правка `HmacSignatureFilter`:** у них разные задачи
(подпись тела/`{number}` против TLS-идентичности) и **разные режимы включения**. Слив их в один
фильтр означал бы, что включение mTLS меняет поведение подписи — ровно тот дефект, который
допускать нельзя (ADR-029 §3: «не маскировать отсутствие защиты»).

### Этап 0. Предусловия и ADR о внедрении

- Отдельный ADR «mTLS: принято к реализации» с конкретным триггером (§4), выбором CA
  (внутренний CA vs внешний) и сроком жизни сертификата.
- Решение по раздаче: предвыдача в QR-extras / установка DPC-ом / отдельный шаг администрирования.


### Этап 1 (5.1). Приём в режиме «необязательно» — наблюдение, ничего не ломает

**nginx** (`frontend/nginx.prod.conf`, блок `server` для `hmdm.qrity.kz`). `ssl_verify_client`
живёт на уровне `server`, а `qmdm_routes.conf` подключается в `server` (`include`) — поэтому строка
идёт в `nginx.conf`/`nginx.prod.conf`, рядом с `ssl_certificate`:

```nginx
ssl_certificate      /etc/nginx/ssl/hmdm.cer;
ssl_certificate_key  /etc/nginx/ssl/hmdm.key;

# mTLS (ADR-032, этап 1): запрашиваем клиентский сертификат, НО не требуем.
ssl_verify_client      optional;
ssl_verify_depth       1;
ssl_client_certificate /etc/nginx/ssl/mdm-client-ca.crt;   # внутренний CA
ssl_crl                /etc/nginx/ssl/mdm-client-ca.crl;   # отзыв (этап 4)
```

В `location /rest/` (и `location = /api/events/stream`) добавить проброс результата проверки:

```nginx
proxy_set_header X-MTLS-Verify      $ssl_client_verify;        # SUCCESS | NONE | FAILED:…
proxy_set_header X-MTLS-Fingerprint $ssl_client_fingerprint;   # sha1 hex — для сопоставления
proxy_set_header X-MTLS-Serial      $ssl_client_serial;
proxy_set_header X-MTLS-S-DN        $ssl_client_s_dn;          # subject DN — в логи целиком не писать
```

**Backend** — новый `security/MtlsContextFilter` (`OncePerRequestFilter`, в цепочке **перед**
`HmacSignatureFilter`; режим в `qmdm.security.mtls.mode: off|observe|require`, дефолт `off`):

- обрабатывает **только** `/rest/**` (как `HmacSignatureFilter` §69–72), иные пути проходят без изменений;
- читает `X-MTLS-Verify`; `SUCCESS` → `request.setAttribute("qmdm.mtls", …)` (отпечаток, serial);
  `NONE`/`FAILED` → атрибут «нет/сбой»;
- в режиме `observe` **ничего не блокирует**, только логирует факт **без значений**
  (`.debug("client cert present (verify=SUCCESS)")`) — §1.2 `04-security-mdm.md`.

**Ограничение WebSocket (важно).** Рукопожатие `wss` (R20, панель) идёт через `location /rest/` и
**уже** исключено из HMAC-проверки (`HmacSignatureFilter.isWebSocketUpgrade` §90–93). nginx с
`ssl_verify_client optional` его **не сломает**. Но **браузерный** клиент панели не может предъявить
клиентский cert — поэтому строгий режим (этап 4) применяем **выборочно** (по path устройств в
`MtlsContextFilter` либо `map` по `$ssl_client_verify`), а не глобальным `on`. Это ключевое
ограничение этапа — фиксируется тестом-стражем.

**Android на этом этапе не меняется** (наблюдение сервера; клиент сертификат ещё не имеет).

**Тесты (шаг обязателен):**
1. Регрессия: запрос **без** клиентского cert по-прежнему проходит (`HmacSignatureFilterTest`/
   интеграционный) — HMAC не затронут.
2. `MtlsContextFilterTest`: `SUCCESS` → атрибут есть; `NONE` → нет; `FAILED` → «сбой»; посторонний
   путь не обрабатывается; логи без значений.
3. Прогон `RF8N90KMN9J`: `Configuration updated`, логи уходят, **0 FATAL** (контур как прежде).


### Этап 2 (5.2). Выдача клиентского сертификата устройству

**Backend** — новый `service/DeviceClientCertService` + `service/CertificateAuthorityService`
(внутренний CA: корневой + промежуточный; корневой сертификат кладём в `ssl/` и монтируем в nginx
как `ssl_client_certificate`, §5.1):

- **Поток — CSR, а не «сгенерировали на сервере».** Приватный TLS-ключ обязан родиться и остаться
  **только в Keystore устройства**; сервер лишь **подписывает CSR** своим CA. Это то, ради чего mTLS
  и берут (`04 §1.3`) — в отличие от симметричного `authKey` (ADR-030), где ключ выдаёт сервер.
  - *Отклонённый вариант:* генерировать пару на сервере и присылать приватный ключ клиенту «как
    `authKey`» — тогда сервер видел приватный ключ, и главное преимущество mTLS теряется (§1.2 п.1).
- Выдача — **не новый маршрут**, а расширение enrollment-ответа (как `authKey`, ADR-030 №4):
  `dto/hmdm/ServerConfigResponse` + поле `clientCert` (**верхний уровень**), значение — подписанная
  цепочка (PEM/base64), **одноразово** (только когда сертификат выдан/ротирован).
- Приватный ключ **никогда** не логируется и не в аудит (§1.2); в лог — «cert issued/rotated,
  serial=…» **без** значения материала.

**Android** — новый `helper/DeviceClientCertStore` (образец — `DeviceAuthKeyStore`/`AdminTotpStore`):

- генерация пары (RSA-2048 / EC-P256) **в** `AndroidKeyStore`
  (`KeyGenParameterSpec`, `PURPOSE_SIGN`; при наличии — `setIsStrongBoxBacked(true)` под `try/catch`,
  иначе TEE/software fallback);
- CSR (`PKCS#10`) формируется на устройстве; наружу уходит **только CSR**;
- получает подписанную цепочку из ответа enrollment → сохраняет (цепочка не секретна, приватный
  ключ остаётся в Keystore) → `KeyManager` отдаёт её для TLS;
- значения ключа/цепочки не логируются; `@Nullable`-возвраты (как в `DeviceAuthKeyStore.sign`);
  fail-closed: нет cert → в строгом режиме отказ, клиент **не молчит**, пишет `WARN`.

**Android TLS** — правка **единственной точки** `ServerServiceKeeper.baseClient()`:

```java
SSLContext ctx = DeviceClientCertStore.sslContext();   // null, если cert ещё нет
if (ctx != null) {
    X509TrustManager tm = defaultTrustManager();       // СИСТЕМНОЕ доверие (не pin!), §3c
    clientBuilder.sslSocketFactory(ctx.getSocketFactory(), tm);
}
clientBuilder.addInterceptor(new SignatureInterceptor(signatureContext)); // HMAC остаётся
```

- Ветка `TRUST_ANY_CERTIFICATE` (`UnsafeOkHttpClient`) в релизе **не** затрагивается (§3c).
- Один клиент ⇒ одна политика TLS и подписи на REST **и** `wss` G10 — расхождение невозможно
  (это и был смысл выделения `baseClient()`, см. его javadoc).

**Android enrollment** — в `GetServerConfigTask` рядом с `applyAuthKey(body)`:
`applyClientCert(body)` → `DeviceClientCertStore.importChain(response.getClientCert())`; лог факта
(`Device client cert provisioned`), без значений.

**Тесты:** 1) `DeviceClientCertStoreTest` — JVM-часть политики (парсинг цепочки, срок, CA локально);
Android-часть — прогон на устройстве. 2) Прогон `RF8N90KMN9J`: enrollment выдал cert → следующий
`/rest/**` несёт клиентский cert → сервер (наблюдение) фиксирует `verify=SUCCESS`, HMAC валиден,
**0 FATAL**.


### Этап 3 (5.3). Сопоставление сертификата с устройством (идентичность)

**Backend** — `service/DeviceClientCertService.verifyDevice(deviceNumber, fingerprint, serial)`:

- сопоставляет предъявленный cert с **тем же** устройством, чей `{number}` в пути (а не «какой-то
  валидный клиентский cert вообще»). Иначе валидный cert одного устройства дал бы доступ к другому —
  классическая ошибка mTLS-внедрений.
- **БД:** аддитивная миграция (**номер проверять фактически**, `02 §4.2`) — например
  `devices.client_cert_serial`, `client_cert_fingerprint`, `client_cert_subject`, `client_cert_not_after`.
  Колонки — с **явным** `@Column(name=…)` (`02 §6a.2.8`) + тест-страж схемы (эталон
  `ConfigurationApnSchemaTest`).
- **HMAC остаётся обязательным.** Порядок проверок в строгом режиме:
  1. `HmacSignatureFilter` — подпись per-device ключом (как сейчас);
  2. `MtlsContextFilter` — клиентский cert валиден **и** его serial/fingerprint = записи устройства.
  Оба пройдены → запрос обслуживается; иначе `401`.
- Отказ/несоответствие — `WARN` с deviceNumber; отпечаток в открытом виде по возможности не писать
  (§1.2).

**Тесты:** 1) `DeviceClientCertServiceTest`: совпало/не совпало/устройство без cert. 2) Сценарии
«HMAC ok, cert чужой» → `401`; «cert ok, HMAC плохой» → `401`; «оба ok» → `200`.

### Этап 4 (5.4). Строгий режим + ротация/отзыв/мониторинг

- **Строгий режим — отдельным шагом** (аналог жёсткого cutover ADR-030 №6), с прогоном на устройстве
  и **обратимым флагом** `qmdm.security.mtls.mode: off|observe|require` (дефолт `off`). Переключение
  `off→observe→require` — не мгновенно: сначала подтверждаем, что **все** устройства получили cert
  (иначе парк теряет связь).
- **Ограничение панели** (§5.1, WebSocket): глобальный `ssl_verify_client on` для path, где ходит
  панель (`/api/**`, браузерный `wss`), **не включать**. Строгость — по path устройств в
  `MtlsContextFilter` либо через nginx `map` по `$ssl_client_verify`. **Тест-страж фиксирует:**
  панель без cert продолжает работать.
- **Ротация:** `POST /api/devices/{deviceId}/mtls/rotate` (симметрично `auth-key/rotate`), `device:write`,
  аудит `MTLS` (`entityId=deviceId`; `details` — только `serial`, без значений). Клиент получает новую
  цепочку при следующем sync, импортирует в Keystore.
- **Отзыв:** CRL (`ssl/mdm-client-ca.crl`, обновляемая джобой) **или** короткий срок + автоперевыдача.
  Действие отзыва — `/api/devices/{id}/mtls/revoke`, аудит. Публичного per-device CRL в контуре
  сейчас нет — это новая подсистема (§3.3).
- **Мониторинг/compliance:** `DeviceSecurityReport.clientCertStatus`
  (`VALID|MISSING|EXPIRED|REVOKED`) → `devices` → compliance-код (по образцу `CERT_MISSING`/
  `DEVICE_ROOTED`); индикатор в карточке («Сертификат: действителен до …»).
- **MQTT (ADR-029)** — клиентский сертификат для `ssl://`-листенера mosquitto: **отдельная
  подзадача** (свой `cafile`/`require_certificate`), иначе канал управления выпадает из модели.
- **Watchdog:** джоба «cert истекает через N дней» → заблаговременная ротация (иначе «парк сам себя
  выключит в один день», §3.3).



### Этап 5 (5.5). Риск «залипания» устройства после истечения сертификата — и его обязательное устранение

**Вопрос (обязательно к разбору до внедрения):** если у выключенного устройства истёк сертификат —
соединится ли оно с сервером, чтобы получить новый, **или** сервер отобьёт его просроченным cert?

**Ответ зависит от того, ГДЕ стоит проверка сертификата — два варианта принципиально разные:**

| Где проверяется cert | Что происходит при истёкшем cert | Устройство может «вылечиться» само? |
|---|---|---|
| **nginx `ssl_verify_client on`** (TLS-рукопожатие, глобально на `server`) | соединение рвётся **на уровне TLS** (`SSL handshake failed`); запрос **не доходит до backend** — в т.ч. до enrollment-пути `/rest/public/sync/configuration/**`, который выдал бы новый cert | ❌ **Нет. Это brick** (устройство выпадает из управления, нужен физический доступ / переразвёртывание) |
| **backend `MtlsContextFilter`** (после TLS, по заголовку `$ssl_client_verify`) | TLS проходит, запрос доходит; проверка **по path**: enrollment-путь — exempt (пропускаем), остальные — отказ | ✅ **Да** — enrollment-путь exemption пропускает и выдаёт новый cert |

**Решение (обязательное, если mTLS когда-либо внедряется):** только **второй** вариант.
Из этого — три жёстких требования, без которых «самолечение» не работает:

1. **`ssl_verify_client` — `optional` (НЕ `on`) на уровне TLS.** Строгость проверки — на backend
   (`MtlsContextFilter`) **по path**, а не в TLS-рукопожатии. Глобальный `on` = brick (см. таблицу).
2. **Enrollment-путь (`/rest/public/sync/configuration/**`) exempt и для mTLS** — так же, как он уже
   exempt для HMAC-подписи (`application.yml` → `signature-exempt-paths`). Иначе устройство не дойдёт
   до места выдачи нового cert.
3. **Enrollment-путь обязан ВЫДАВАТЬ новый cert, если предъявленный просрочен/отсутствует/не совпал.**
   Это **не только** `issueIfMissing` (как у HMAC-ключа, ADR-030): там ключ был вечным, а cert имеет
   срок. Логика «cert отсутствует **ИЛИ** not_after близко/в прошлом ИЛИ serial не совпал ⇒ выдать
   новый» должна жить **в enrollment-пути**, а не только в панельной ротации `mtls/rotate`.

**Порядок событий при включении устройства с истёкшим cert (целевое поведение):**

1. Устройство: `POST /rest/public/sync/configuration/{number}` (запрос подписан HMAC-ключом — он вечен,
   ADR-030; mTLS-cert при этом просрочен/присутствует).
2. nginx: `ssl_verify_client optional` → TLS проходит (cert не требуется на рукопожатии).
3. backend: путь **exempt** ⇒ `HmacSignatureFilter`/`MtlsContextFilter` пропускают; enrollment видит
   просроченный cert ⇒ **выдаёт новый** в ответе (`clientCert`).
4. Клиент: импортирует новую цепочку в Keystore → дальнейшие `/rest/**` идут с валидным cert.

**Что запрещено (иначе brick):**
- ❌ Глобальный `ssl_verify_client on` на `server` (TLS отобьёт устройство до enrollment-пути).
- ❌ Держать enrollment-путь **вне** exempt-списка для mTLS (устройство не дойдёт до выдачи).
- ❌ Выдавать новый cert **только** при «serial не совпал», игнорируя срок (`not_after`) — просроченный
  с тем же serial не будет обновлён.

**Про текущую модель (per-device HMAC, ADR-030, уже в бою):** этот риск **не существует** — HMAC-ключ
не имеет срока действия и не «истекает». «Залипание» — **новый** риск, который появится **только при
внедрении mTLS**; это один из аргументов ADR-032 «не внедрять mTLS без триггера» (§2 п.1).

**Тест-страж (обязателен при внедрении):** устройство с **просроченным** cert выполняет
`sync/configuration` → получает **новый** cert (не `401`/TLS-обрыв) → следующий `/rest/**` проходит.
Плюс: глобальный `on` на `server` зафиксирован как **запрещённая** конфигурация в тесте конфигурации nginx.


## 6. Что запрещено (при внедрении, когда бы оно ни состоялось)

- ❌ **Класть приватный ключ/сертификат в `ServerConfig`** или в любое поле, сериализуемое
  клиентом в настройки (`SettingsHelper`) — секрет в открытом файле (§1.3 `04-security-mdm.md`).
- ❌ **Хранить приватный ключ устройства на сервере** — только отпечаток/серийный/срок.
- ❌ **Логировать материал ключа/сертификата** — только факт (`issued`/`rotated`/`used`,
  отпечаток) без значений (§1.2).
- ❌ **Отключать HMAC-подпись** при включении mTLS (решение №3; обратное — регрессия ADR-030).
- ❌ **Включать строгий `ssl_verify_client on` одновременно** с выдачей сертификатов — сначала
  «необязательно» → прогон → «требовать» (иначе парк мгновенно теряет связь).
- ❌ **Глобальный `ssl_verify_client on` НА УРОВНЕ TLS для пути устройств** — TLS-рукопожатие рвёт
  соединение **до** enrollment-пути, и устройство с истёкшим/отсутствующим cert **навсегда** выпадает
  из управления (brick). Строгость — на backend по path (§5.5).
- ❌ **Держать enrollment-путь вне exempt-списка для mTLS** — устройство не дойдёт до выдачи нового cert.
- ❌ **Обновлять cert только по «serial не совпал»**, игнорируя срок (`not_after`) — просроченный с тем
  же serial не обновится (§5.5, требование 3).
- ❌ **Выдавать/принимать сертификат по не-подписанному контуру** мимо TLS (выдача только в
  защищённом enrollment-ответе).
- ❌ **Вводить `permitAll()`/обход проверки** «на время перехода» без записи и срока снятия.

## 7. Следствия

- **Пока ADR не принят к реализации:** **изменений в коде нет.** Доверие остаётся на ADR-030
  (per-device HMAC); ADR-030 §5 п.4 остаётся «бэклог», но со **ссылкой на этот ADR** как на
  проработанную оценку.
- **При срабатывании триггера:** новый ADR + `memory-bank/plan-mtls.md` (спецификация скиллом
  `tech-spec-writer`), миграция `V<N>` (отпечаток/серийный/срок), новый маршрут ротации
  (Contract Guard, дифф `api-surface.txt` — **только добавление**), env-переключатель режима.
- **Документы:** `04-security-mdm.md` — при внедрении оговорка «сервер→устройство:
  HMAC + опционально клиентский сертификат»; чек-лист §8 пополняется пунктом проверки mTLS.
- **Ключевые ограничения реализации (выявлены при детальной проработке §5, не забыть):**
  1. **WebSocket/панель** (R20, браузер) не может предъявить клиентский cert ⇒ строгий режим
     **не глобальный** `ssl_verify_client on`, а по path устройств / через `map`; панель обязана
     работать без cert.
  2. **Приватный ключ — только в Keystore клиента** ⇒ поток **CSR**, а не «сервер сгенерировал пару».
     Это и есть смысл mTLS (иначе — «ещё один `authKey`»).
  3. **HMAC не отключается.** Строгий режим = «оба слоя обязательны»; при отказе любого — `401`.
  4. **Разница TLS-доверия и дальше — системный trust store**, не pin (§3c): pin заметно усложнил бы
     ротацию и разбор TLS-инцидентов; key-attestation при этом возможен отдельно (триггер §4 п.3).
  5. **`signature-exempt-paths`** (enrollment) остаётся exempt и для mTLS-идентичности — на enrollment
     сертификата ещё нет (та же «курица-яйцо», §3.4). Первый запрос **с** cert — уже `/rest/**`
     вне exempt-путей.
  6. **Риск «залипания» (brick) при истёкшем cert — обязательное устранение** (§5.5): строгость
     проверки cert — на backend по path, **не** глобальный `ssl_verify_client on` (иначе TLS рвёт
     соединение до enrollment-пути); enrollment-путь **выдаёт новый cert** просроченному устройству.
     В текущей модели per-device HMAC (ADR-030) этот риск **отсутствует** — ключ не истекает.


## 8. Источники

- `memory-bank/adr-030-per-device-hmac.md` (§1 контекст, §5 п.4 триггер mTLS).
- `memory-bank/adr-031-library-key-and-nonsigning-secrets.md`, `memory-bank/adr-029-mqtt-tls.md`.
- `.clinerules/04-security-mdm.md` §1.2, §1.3, §2, §5, §6, §8.
- `.clinerules/03-api-contracts.md` §2.0, §3, §7.4.
- `.clinerules/01-android-client.md` §1.3, §2.4; `.clinerules/02-server-backend.md` §4, §6a.2.
- Код (факты отсутствия mTLS, проверено 2026-12-26): `frontend/nginx.conf`,
  `frontend/nginx.prod.conf`, `frontend/qmdm_routes.conf` (нет `ssl_verify_client`/
  `ssl_client_certificate`); `backend/src/main/resources/application.yml` (нет `server.ssl.client-auth`;
  есть `qmdm.security.require-signature`, `auth-key-enc-key`, `signature-exempt-paths`);
  `backend/.../security/HmacSignatureFilter.java` (per-device HMAC, exempt-пути, WebSocket-исключение),
  `backend/.../service/DeviceAuthKeyService.java` (verify/rotate, `devices.auth_key_enc`),
  `backend/.../dto/hmdm/ServerConfigResponse.java` (поле `authKey` верхнего уровня);
  `qurity-mdm-android/app/.../helper/DeviceAuthKeyStore.java`,
  `app/.../helper/AdminTotpStore.java`, `app/.../server/SignatureInterceptor.java`,
  `app/.../server/ServerServiceKeeper.java` (`baseClient()` — единая точка TLS+подписи),
  `app/.../task/GetServerConfigTask.java` (`applyAuthKey`);
  `memory-bank/techContext.md` §3.0.

