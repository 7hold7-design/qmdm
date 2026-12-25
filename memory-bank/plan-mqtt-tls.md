# План: переход MQTT-канала на TLS (закрытие техдолга №34)

**Статус:** ✅ ЗАВЕРШЕНО (2026-12-25). Шаги 1–6 выполнены; TLS включён, выкачен на контур `qmdm.qrity.kz` и **проверен на устройстве `RF8N90KMN9J`** (клиент `ssl://qmdm.qrity.kz:31002`, push/lock/логи по TLS, 0 FATAL, Device Owner сохранён). Остался Шаг 7 (снятие plaintext) — отдельной задачей. Решение — `memory-bank/adr-029-mqtt-tls.md`.
**Связано:** `.clinerules/04-security-mdm.md` (§5, §3.1), `.clinerules/01-android-client.md`
(§1.4.1 keep-правила, §2.4 только `ServerService`), `.clinerules/03-api-contracts.md` (§3.2),
`memory-bank/plan-mqtt-stack.md` (§5, трек B), `memory-bank/adr-005-security-policies.md` (G9 — CA),
`memory-bank/adr-013-mqtt-license-edl.md` (лицензия Paho).

---

## 1. Постановка задачи

Push-канал MDM передаёт команды управления (в т.ч. необратимые `wipeData`, `reboot`, `reset password`)
и учётные данные брокера. Канал работает **по MQTT без TLS** на публичном порту `31000`, а клиент
использует **Paho 1.2.0** (без проверки имени хоста при TLS). Требуется:

1. **Закрыть перехват и подмену команд** — включить TLS (шифрование + проверка сертификата сервера).
2. **Закрыть MITM-уязвимость Paho 1.2.0** — апгрейд до **1.2.5** (полноценная hostname verification).
3. **Не потерять управление парком** в переходный период — dual-listener (plain + TLS) и сохранение
   всех проверок `04-security-mdm.md`.

## 2. Установленные факты (проверено по коду, не по памяти)

| # | Что | Где | Значение |
|---|---|---|---|
| 1 | Брокер: только plain-листенер | `mosquitto/config/mosquitto.conf` | `listener 1883 protocol mqtt`; TLS-листенера нет; `allow_anonymous false`, `password_file`, `acl_file` |
| 2 | Публикация порта брокера | `docker-compose.yml` | `"${MQTT_HOST_PORT:-31000}:1883"` — напрямую, не через nginx |
| 3 | WebSockets-листенер | `mosquitto/config/mosquitto.conf` | `listener 9001 protocol websockets` (без TLS) |
| 4 | Backend MQTT URL | `backend/.../resources/application.yml` | `tcp://mosquitto:1883` (внутри docker-сети) |
| 5 | Backend TLS-support | `backend/.../config/MqttConfig.java` | `MqttConnectOptions` без `setSocketFactory`; Paho (spring-integration-mqtt 6.2.1) 1.2.5 |
| 6 | Клиент URL | `app/.../util/PushNotificationMqttWrapper.java` | `"tcp://" + host + ":" + port`; порт `BuildConfig.MQTT_PORT` (дефолт `31000`) |
| 7 | Клиент: TLS-support форка | `app/.../org/eclipse/paho/android/service/MqttAndroidConnectOptions.java` | `extends MqttConnectOptions` → **наследует `setSocketFactory()`** — TLS пробрасывается без правки форка |
| 8 | Клиент: версия Paho | `app/build.gradle` | `org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.0` |
| 9 | CA-подсистема | `app/.../helper/SecurityPolicyManager.java` | `installCaCert` / `hasCaCertInstalled` / `uninstallCaCert` через Device Owner — готова к переиспользованию |
| 10 | network_security_config | `app/.../res/xml/network_security_config.xml` | `cleartextTrafficPermitted="false"`; **Paho идёт мимо этого флага** (сырой TCP) |
| 11 | Keep-правила Paho | `app/proguard-rules.pro` §4 | `MqttService`, `MqttAndroidClient`, `…mqttv3.logging.**` |
| 12 | Сертификаты | `ssl/` | `hmdm.cer` + `hmdm.key` (не коммитятся; в `.gitignore`) |

> **Важно (пункт 7):** TLS на клиенте реализуется **без правки vendored-форка** — только через
> `setSocketFactory(...)` унаследованного `MqttConnectOptions` + `serverUri = "ssl://..."`.

## 3. Целевая схема

```mermaid
flowchart LR
    subgraph Стенд/контур
        DEV[Android-клиент<br/>ssl://host:31002<br/>Paho 1.2.5<br/>trust: G9 CA] -->|TLS 1.2+| B[(Mosquitto<br/>8883 TLS<br/>1883 plain — переходный)]
        BE[Backend<br/>ssl://mosquitto:8883] -->|TLS 1.2+| B
        PA[Панель] -->|REST /api/**| BE
        BE -->|ServerConfig.caCertificates| DEV
    end
```

- **Транспорт:** `ssl://` (Paho над TCP+TLS), **не** `wss://`.
- **Порты:** внутри `8883` (TLS) + `1883` (plain, переходный); наружу `31002→8883` (TLS) +
  `31000→1883` (plain, переходный).
- **Доверие:** существующий wildcard-сертификат `*.qrity.kz` (`ssl/hmdm.cer`+`ssl/hmdm.key`, Sectigo)
  — SAN покрывает `qmdm.qrity.kz`. Клиент доверяет ему **системным trust store**, раздача CA через G9
  **не требуется** (см. ADR-029 §2 п.2).

## 4. Шаги реализации

### Шаг 1 — Апгрейд Paho в клиенте (отдельный шаг, БЕЗ TLS)

**Цель:** уйти с уязвимой 1.2.0 на 1.2.5, не смешивая с TLS.

1. `app/build.gradle`: `org.eclipse.paho.client.mqttv3:1.2.0` → **`1.2.5`**.
2. В Paho 1.2.5 появляется SPI-провайдер
   `META-INF/services/org.eclipse.paho.client.mqttv3.spi.NetworkModuleFactory` — закрыть keep-правилом
   в `app/proguard-rules.pro` (§4):
   ```
   -keep class org.eclipse.paho.client.mqttv3.spi.** { *; }
   -keep class * implements org.eclipse.paho.client.mqttv3.spi.NetworkModuleFactory { *; }
   ```
   (иначе R8 вырежет провайдера, как когда-то `LoggerFactory` → `ExceptionInInitializerError`).
3. Сохранить свои классы форка (`MqttAndroidConnectOptions`, `WorkerPingSender`, `PingDeathDetector` —
   upstream их не содержит; проверено `jar -tf`).
4. Прогон: `assembleMasterRelease` + `testMasterReleaseUnitTest` + **прогон на `RF8N90KMN9J`**
   (push/логи/локации работают, `tcp://` пока без изменений). Эталон дефекта апгрейда — R8/`LoggerFactory`.

**Критерий:** сборка/тесты зелёные, устройство: `MQTT connect success!`, `Logs are uploaded`, 0 FATAL.

### Шаг 2 — Брокер: TLS-листенер (dual-listener)

1. `mosquitto/config/mosquitto.conf`:
   ```
   listener 1883
   protocol mqtt

   listener 8883
   protocol mqtt
   cafile   /mosquitto/config/certs/hmdm.cer
   certfile /mosquitto/config/certs/hmdm.cer
   keyfile  /mosquitto/config/certs/hmdm.key
   tls_version tlsv1.2
   require_certificate false
   ```
   `1883` **оставить** (переходный период).
2. `docker-compose.yml` (сервис `mosquitto`): монтирование `./ssl:/mosquitto/config/certs:ro`;
   публикация `"${MQTT_TLS_HOST_PORT:-31002}:8883"`.
3. Сертификаты (`ssl/`): **существующий wildcard** `hmdm.cer` (cert+SAN `*.qrity.kz`) + `hmdm.key`.
   `cafile` сюда же указывает на `hmdm.cer` (цепочка проверяется системным trust у клиента).
   **Права:** `hmdm.key` читаем только mosquitto (uid 1883); в git не коммитится (уже в `.gitignore`).
4. Проверка: `openssl s_client -connect <host>:31002 -servername qmdm.qrity.kz` → проверка цепочки OK.

**Критерий:** TLS-листенер отвечает; plain `1883` продолжает работать; брокер `healthy`.

### Шаг 3 — Backend: оставить `tcp://` ВНУТРИ docker-сети (TLS — только внешний путь)

**Решение (уточнено 2026-12-25 при реализации):** backend публикует во внутренний листенер
`tcp://mosquitto:1883` — как и сейчас. Это **осознанный выбор**: docker bridge `qmdm-network`
— доверенный сегмент (в него не выходит внешний трафик), а `ssl://` внутри добавил бы
зависимость от корректности цепочки сертификата в JVM-truststore без выигрыша в защите.
TLS закрывает **внешний** путь (устройство → брокер), где и был риск перехвата.

**Что делаем:** backend **не меняем** (`MQTT_BROKER_URL: tcp://mosquitto:1883`). Проверка —
backend продолжает публиковать push (`/api/stats/mqtt` → `healthy=true`).

**Почему не `ssl://` внутри:** это не ослабление политики (`04 §5` требует TLS на контуре,
где трафик выходит наружу), а отсутствие лишнего риска на критичном канале. Если позже
понадобится шифровать и внутренний сегмент — Шаг 3b: `ssl://mosquitto:8883` + `setSocketFactory`
с truststore, содержащим CA-цепочку (включая intermediate Sectigo).

### Шаг 4 — Клиент: TLS

1. `PushNotificationMqttWrapper.java`:
   - `serverUri = "ssl://" + host + ":" + port`;
   - `connectOptions.setSocketFactory(mqttSslSocketFactory(context))` — `SSLContext` с
     **системным** trust (CA из G9 попадает в системный store через `installCaCert`).
2. Порт TLS из `local.properties` (`QMDM_MQTT_TLS_PORT`) → `BuildConfig.MQTT_TLS_PORT` (дефолт `31002`).
3. **Hostname verification обязателен** — условие закрытия уязвимости Paho 1.2.0. Проверить, что при
   апгрейде до 1.2.5 и `ssl://` Paho действительно отвергает несовпадение CN/SAN (тест на устройстве:
   подсунуть сертификат с чужим SAN → соединение должно отклоняться).
4. Не допускать `TRUST_ANY_CERTIFICATE=true` и «доверяющий всему» TrustManager (ADR-029 §3).

**Критерий:** сборка/lint зелёные; устройство подключается по `ssl://`.

### Шаг 5 — Прогон на устройстве `RF8N90KMN9J`

1. `MQTT connect success!` по `ssl://…:31002`; логи/локации/команды из панели доходят.
2. **Locked-режим (Direct Boot):** push до разблокировки (эталон дефекта №21).
3. Обрыв сети (`adb shell svc data disable/enable`) → реконнект, 0 «reconnection loop detected».
4. `tcpdump`/снайфер: виден **TLS-handshake**, а не открытый `CONNECT`.
5. Негативный тест: сертификат с чужим SAN → соединение отклоняется (hostname verification работает).

**Критерий:** 0 FATAL, Device Owner сохранён, push работает, трафик зашифрован.

### Шаг 6 — Выкатка и фиксация

1. Выкатка: `docker compose up -d --build backend` (брокер `up -d --no-deps mosquitto`), APK `adb install -r`.
2. Обновить `.clinerules/03-api-contracts.md §3.2` (TLS), `01 §1.4.1` (новое keep-правило),
   `02 §6.5` (при необходимости), `techContext.md`, `activeContext.md`, `progress.md` (закрыть №34).
3. Откат: dual-listener сохранён → plain `31000` жив; вернуть APK/образ по safety-тегу.

### Шаг 7 (2026-12-25, ВЫПОЛНЕНО) — снятие внешнего plaintext

После обновления всех клиентов: убрать **публикацию `31000:1883`** (внешний plaintext-порт)
из `docker-compose.yml`; обновить `.env.example`, `docs/deployment/*.mdx`, `.clinerules/03 §3.2`,
`techContext.md` (§ факты о портах).

**Важное уточнение против буквальной формулировки:** **внутренний листенер `1883` в
`mosquitto.conf` НЕ удаляется** — на нём работают backend (`tcp://mosquitto:1883`, доверенный
docker-bridge, ADR-029 §2 п.3) и healthcheck контейнера. Снимается только **внешняя публикация
порта** (именно она была источником риска перехвата). «Нет наружу» ≠ «нет внутри».

**Выполнено (2026-12-25):** обновлён второй телефон `RF8NA0A7SPB` (md5 `e05c9a72…` → `D9B3184E…`),
подтверждён его вход по `ssl://qmdm.qrity.kz:31002`; внешняя публикация `31000:1883` убрана;
в логе брокера внешние (не-loopback) подключения на `1883` отсутствуют, оба устройства — на `8883`.
Бэкап + safety-тег: `/home/qmdm/step7_backup_<ts>/`, `eclipse-mosquitto:pre_step7_<ts>`.
**Откат:** вернуть строку публикации `"${MQTT_HOST_PORT:-31000}:1883"` в compose + `up -d --no-deps mosquitto`.

## 5. Тесты и проверки

| # | Проверка | Команда / критерий |
|---|---|---|
| 1 | Сборка клиента | `.\gradlew.bat :app:assembleMasterRelease` → BUILD SUCCESSFUL (R8: keep SPI-провайдера) |
| 2 | Unit-тесты клиента | `.\gradlew.bat :app:testMasterReleaseUnitTest` → SUCCESSFUL |
| 3 | Lint клиента | `.\gradlew.bat :app:lintMasterRelease` → 0 ошибок |
| 4 | mapping.txt | компоненты Paho (`MqttService`, `MqttAndroidClient`) сохранены; SPI-провайдер присутствует |
| 5 | Сборка backend | `.\gradlew.bat bootJar` → SUCCESSFUL |
| 6 | Брокер TLS | `mosquitto_sub --cafile ssl/ca.crt -h <host> -p 31002 …` → ответ |
| 7 | Backend TLS | `/api/stats/mqtt` → `healthy=true` |
| 8 | **Прогон на `RF8N90KMN9J`** | `connect success!` по `ssl://`; locked-режим; обрыв сети; `tcpdump` = TLS-handshake; сертификат с чужим SAN отклоняется |
| 9 | Контракт | `/rest/**` не менялся → `api-surface.txt` без диффа |

**Парка нет** (`techContext.md` §3.0) — прогон на `RF8N90KMN9J` **и есть** полная проверка.

## 6. Выкатка и откат

- **Порядок:** брокер (`up -d --no-deps mosquitto`) → backend (`up -d --build backend`) →
  APK (`adb install -r`) → прогон.
- **Бэкап:** исходники + `mosquitto.conf` + safety-тег образа `pre_mqtt_tls_<timestamp>`.
- **Откат:** dual-listener сохранён → plain `31000` жив; вернуть APK/образ. Миграций нет — схема не меняется.

## 7. Открытые вопросы

1. **Издатель сертификатов для `ssl/`** — self-signed CA генерируется инструментом (напр. `openssl`)
   или из существующих `hmdm.cer`/`hmdm.key`? Проверить SAN существующего сертификата под имя хоста клиента.
2. **Формат `serverUri` для `ssl://`** в Paho 1.2.5 — подтвердить на устройстве (дефолтный `SSLSocketFactory`
   vs явный `setSocketFactory`).
3. **`vpn`/`supl`-контур** (криптография/порты) — не задевает ли TLS-MQTT проксирование (проверить при прогоне).

## 8. Источники

- Код: `mosquitto/config/mosquitto.conf`, `docker-compose.yml`, `backend/.../config/MqttConfig.java`,
  `backend/.../resources/application.yml`, `app/.../util/PushNotificationMqttWrapper.java`,
  `app/.../helper/SecurityPolicyManager.java`, `app/build.gradle`, `app/proguard-rules.pro`.
- Решения: `memory-bank/adr-029-mqtt-tls.md`, `memory-bank/adr-005-security-policies.md`,
  `memory-bank/plan-mqtt-stack.md` §5, `memory-bank/adr-013-mqtt-license-edl.md`.
- Правила: `.clinerules/04-security-mdm.md`, `.clinerules/01-android-client.md` §1.4, `.clinerules/03-api-contracts.md` §3.2.
