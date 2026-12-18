# Tech Spec — VPN-редирект SUPL для A-GPS (без root, без DNS, без изменений сети)

**Статус:** ❌ **отклонено** — Phase 0 PoC (2026-12-16, `RF8N90KMN9J`) отрицательный: AGPS/SUPL не проходит через IP-слой хоста (обрабатывается модемом/DSP), host-side VPN-редирект неприменим (ADR-024 §6). Реализация не начата.
**Дата:** 2026-12-16 · **Затрагивает:** Android-клиент (VpnService), настройки панели (`/api/settings/locations`), контур устройства (`/rest/**`, аддитивные поля `ServerConfig`)
**Связано:** `docs/supl-relay-runbook.md` §0.4, `memory-bank/adr-021-agps-offline-supl-relay.md`, `memory-bank/adr-024-supl-redirect-vpn.md`, `.clinerules/01-android-client.md`, `.clinerules/03-api-contracts.md` §4.8b, `.clinerules/04-security-mdm.md`

---

## 1. Контекст и проблема

Закрытая корпоративная сеть (приватный APN), интернета нет, есть **SUPL-релей** `10.79.6.195:7275/7276`
(L4 passthrough → Google SUPL), достижимый с устройств.

Устройства Samsung A31 (MTK) не получают assistance data, потому что вендорский GNSS-стек берёт SUPL-хост
**не** из панельного `supl_host`, а из ROM-конфига и `/system/etc/hosts`, где зашит **мёртвый** `10.77.6.194`.
Правка `hosts` требует root. Штатные «без root» пути (§0.4 runbook): **A — DNS** (лечит образы **без**
записи hosts), **B — занять легаси-адрес `10.77.6.194`** (лечит все образы, но требует изменения сети),
**C — образ/прошивка**. Все три — инфраструктурные (DNS/сеть/перепрошивка).

**VPN-вариант** — четвёртый путь уровня **продукта**: он не требует ни root, ни правки DNS, ни изменений сети.
MDM-клиент поднимает локальный `VpnService` (split-tunnel), который перехватывает **только** трафик к
`10.77.6.194:7275/7276` и переадресует его на SUPL-релей.

---

## 2. Цель и критерии приёмки (проверяемые)

| # | Требование | Критерий приёмки |
|---|---|---|
| G1 | A-GPS работает на A31 без root/DNS/сети | на `RF8N90KMN9J` в логе релея появляется соединение от устройства при запросе A-GPS (после снятия модуля Magisk и перезагрузки) |
| G2 | VPN перехватывает только целевой адрес | `ip route`/`VpnService` маршрут = **ровно** `10.77.6.194/32`; трафик к серверу MDM и остальной сети идёт **мимо** туннеля (нет деградации) |
| G3 | Обратимость | при `suplRedirectEnabled=false` туннель снимается, `always-on` для пакета MDM очищается, настройки не «залипают» |
| G4 | Идемпотентность | повторная синхронизация конфигурации не пересоздаёт туннель и не пишет дубли в лог |
| G5 | Отсутствие опроса пользователя | на киоске **нет** диалога согласия VPN (достигается always-on VPN под Device Owner) |
| G6 | Совместимость с G9 | при активном стороннем always-on VPN (`vpnAlwaysOn=true`, `vpnPackage`) конфликт решается детерминированно (см. §7) |
| G7 | Не ломает существующее | приложение/сервер/MQTT/локации работают, `0 FATAL`, Device Owner сохранён |
| G8 | Нагрузка | на устройстве без активного A-GPS туннель ≈ 0 трафика; при SUPL-сессии — только порты 7275/7276 |

---

## 3. Функциональные требования

1. При `suplRedirectEnabled=true` клиент (Device Owner) переводит **свой** пакет в режим always-on VPN
   и поднимает `VpnService` с единственным маршрутом `suplRedirectLegacyHost/32`.
2. Туннель делает userspace-TCP-редирект: `legacyHost:7275 → relayHost:suplPort` и `legacyHost:7276 → relayHost:(suplPort+1)`.
3. Значения `relayHost/suplPort` берутся из уже существующих полей `ServerConfig.suplHost/suplPort`
   (единый источник, задаётся в панели «Геолокация и трек»).
4. При `suplRedirectEnabled=false` (или отсутствии поля = обратная совместимость) — политика снимается.
5. В `RemoteLogger` — только события (`enabled/disabled/started/stopped`), **без содержимого трафика**.

---

## 4. Технический анализ (ключевое ограничение)

`VpnService` отдаёт приложению **сырые IP-пакеты** из tun-устройства. Чтобы переадресовать TCP, нужно
**завершить TCP-соединение в userspace** (pattern «tun2socks») и открыть новое соединение к релею —
ядро в этот путь не вовлекается, потому что пакеты идут через tun, а не через штатный сетевой стек.

Отсюда **главный риск и стоимость**: нужен userspace TCP-стек. Варианты:

| # | Подход | Плюсы | Минусы |
|---|---|---|---|
| T1 | Сторонний TCP-стек (gVisor `netstack` — Apache-2.0; `tun2socks` — MIT/GPL по обёртке) | проверенный TCP | большой объём/нативный код, JPMS/R8/размер APK, **проверка лицензии** (§1.6 `.clinerules/01`) |
| T2 | Собственный **минимальный** TCP для одного dst и двух портов | нет чужих зависимостей/лицензий | риск тонких багов (окна, ретрансмиты); нужен отдельный JVM-тест-стаб |
| T3 | **Без TCP-стека — взять адрес на себя** (вариант B, сеть) | тривиально | это уже **не** «без сети» → вне VPN-варианта |

**Вывод спеки:** VPN-вариант реализуем, но это **новая подсистема** с нативным/низкоуровневым кодом.
Поэтому — **Phase 0 (PoC)** проверяет достижимость **до** вложений в TCP (см. §9).

> **Критическая предпосылка (проверяется PoC):** трафик вендорского демона A-GPS (`mtk_agpsd`) является
> **IP-трафиком Userspace** и попадает под маршрут VPN. Если вендорский стек делает SUPL **offload в модем**
> (трафик не проходит через IP-слой Android), VPN его **не увидит**, и вариант неприменим. Это — единственная
> причина, по которой PoC обязателен.

---

## 5. Архитектура

```mermaid
flowchart LR
  A["mtk_agpsd / vendor GNSS\nconnect -> 10.77.6.194:7275/7276"] -->|IP packets| T["tun0 (VpnService)\nroute 10.77.6.194/32 only"]
  T --> R["userspace TCP relay\n(SuplRedirectVpnService)"]
  R -->|TCP| L["SUPL relay 10.79.6.195:7275/7276"]
  L -->|L4 passthrough| G["upstream Google SUPL"]
```

| Компонент | Роль | Где |
|---|---|---|
| `SuplRedirectVpnService` | `VpnService`: tun + userspace TCP-редирект | `app/src/main/java/kz/qurity/mdm/launcher/service/` |
| `SuplRedirectPolicy` | **чистые** функции (нужен ли туннель, маршрут, маппинг портов) | `launcher/util/` |
| `SuplRedirectVpnController` | вкл/выкл: always-on для своего пакета + start/stop сервиса; реконсиляция с G9 | `launcher/helper/` |
| `ServerConfig` (клиент/сервер) | +2 аддитивных поля политики | `launcher/json/`, `dto/hmdm/` |

## 6. Данные и контракты (только аддитивно)

| Слой | Изменение |
|---|---|
| Контур устройства `ServerConfig` | `+ suplRedirectEnabled` (Boolean; `null`/отсутствие = выключено, обратная совместимость), `+ suplRedirectLegacyHost` (String, дефолт `10.77.6.194`) |
| Панель `LocationSettingsDto`/`LocationSettings` | `+ suplRedirectEnabled` (Boolean, дефолт `false`), `+ suplRedirectLegacyHost` (String, дефолт `10.77.6.194`); валидация хоста — как у `suplHost` |
| `app_settings` | ключи `locations.supl.redirect.enabled`, `locations.supl.redirect.legacy.host` (без миграций — таблица есть) |
| TS | `frontend/src/types/index.ts` → `LocationSettings` +2 поля |
| Форма маршрутов | **не меняется** → `api-surface.txt` **без диффа**; релей-цель = существующие `suplHost`/`suplPort` |

> Секретов в контракте нет. `legacyHost` — не секрет (служебный адрес), в лог идёт как есть.

## 7. Конфликт с G9 always-on VPN — политика (обязательна к соблюдению)

Always-on VPN допускает **ровно один** пакет. Правило реконсиляции (детерминированное):

| Состояние | Действие клиента |
|---|---|
| `suplRedirectEnabled=false` | наш туннель не поднимаем; **G9-политику не трогаем** |
| `suplRedirectEnabled=true`, сторонний always-on **не задан** | always-on → наш пакет, поднимаем туннель |
| `suplRedirectEnabled=true`, сторонний `vpnAlwaysOn=true`+`vpnPackage` | **приоритет у стороннего**; наш туннель не поднимаем, пишем `WARN` (не «перетираем» политику заказчика) |

Порядок применения в `ConfigUpdater.updatePolicies()`: `applySuplRedirectVpn()` вызывается **после**
`applySecurityPolicies()` (G9 сначала выставляет/снимает always-on), чтобы реконсиляция видела актуальное
состояние. Метод идемпотентен.

## 8. Состав работ по клиенту

1. `AndroidManifest.xml`:
   `<service android:name=".service.SuplRedirectVpnService" android:permission="android.permission.BIND_VPN_SERVICE" android:exported="false"><intent-filter><action android:name="android.net.VpnService"/></intent-filter></service>`
   (компонент манифеста — проверить наличие в `mapping.txt` при R8, §1.4.2).
2. `SuplRedirectVpnService`: `Builder` с `addAddress("10.0.0.2",32)`, `addRoute(legacyHost,32)`, `addDnsServer` не нужен;
   в tun — цикл чтения IP-пакетов и TCP-редирект (см. §4 T1/T2); `setUnderlyingNetworks(null)`.
3. `SuplRedirectPolicy` — чистые функции: `shouldRun(enabled, legacyHost, relayHost)`, `routeSpec(...)`, `relayTarget(port)` (7275→suplPort, 7276→suplPort+1).
4. `SuplRedirectVpnController` — `reconcile(context, config)`: реконсиляция по §7, `startService`/`stopService`.
5. `ServerConfig` (клиент): +2 поля + геттеры/сеттеры (Jackson по именам → keep-правило `launcher/json/**` уже действует).
6. Логи: `RemoteLogger.log(..., LOG_INFO, "SUPL redirect VPN enabled/disabled")`, при старте туннеля — `started`, при снятии — `stopped`; **содержимое трафика не логируется** (`04-security-mdm.md` §1.2).
7. `lib`/AIDL не затрагиваются.

---

## 9. Фазы внедрения

**Phase 0 — PoC (обязателен; дёшево; решает «да/нет»).** Проверить **до** вложений в TCP:
1. always-on VPN на **свой** пакет под Device Owner работает на киоске **без диалога согласия** и не ломает связь с MDM;
2. трафик к `10.77.6.194` реально попадает в tun.

Метод: минимальный `VpnService` с маршрутом `legacyHost/32`, который принимает пакеты и только **считает** их
(без редиректа, «чёрная дыра»). Критерий: при попытке A-GPS в лог идут входящие пакеты ⇒ предпосылка верна.
**Если пакетов нет — вариант отменяется** (ADR-024 §6).

**Phase 1 — MVP:** полноценный TCP-редирект (T1 или T2 из §4), поля конфигурации, панель, JVM-тесты политики,
R8-проверка, прогон на `RF8N90KMN9J` (**снять модуль Magisk** → A-GPS должен заработать **через VPN**).

**Phase 2 — hardening:** счётчики (соединений/байт), watchdog «туннель упал → поднять», поле отчёта G9
(канал SUPL-редиректа), совместимость с профилями устройств.

## 10. Тесты

| Уровень | Что |
|---|---|
| JVM | `SuplRedirectPolicyTest` (по образцу `SuplConfigPolicyTest`): `shouldRun`, `routeSpec`, `relayTarget` (границы порта) |
| R8/release | `:app:assembleMasterRelease`, компонент сервиса в `mapping.txt`, `:app:lintMasterRelease` |
| Устройство | enrollment/sync/MQTT/локации не деградировали; вкл/снятие политики; A-GPS; `0 FATAL`; Device Owner сохранён |

## 11. Реестр рисков

| Риск | Вероятн. | Влияние | Митигация |
|---|---|---|---|
| SUPL-трафик не в IP-слое (offload в модем) | ? | **блокирующий** | Phase 0 PoC |
| Баги собственного TCP | средняя | средний | T1 (проверенный стек) либо тест-стаб для T2 |
| Конфликт с always-on G9 | средняя | средний | политика приоритета (§7) |
| Размер/лицензии стороннего стека | средняя | средний | лицензионная проверка (§1.6), замер APK |
| always-on VPN «висит» после сбоя | низкая | высокий | watchdog + откат флагом `false` |
| Иконка/уведомление VPN в киоске | высокая | низкое | принять (индикатор, как у G10) |

## 12. План выкатки и откат

- Backend/панель — как обычно (поля аддитивны, миграций нет, `api-surface.txt` **без диффа**).
- APK: `:app:assembleMasterRelease` → `adb install -r` на `RF8N90KMN9J`.
- Включение: панель → «Настройки → Геолокация и трек» → «VPN-редирект SUPL» + легаси-адрес; синхронизация.
- Откат: снять флаг → туннель и always-on снимаются; при необходимости — переустановка APK.

## 13. Открытые вопросы

1. Выбор TCP-стека (T1 vs T2) — по результату PoC и лицензионной проверки.
2. Реакция киоска на видимый индикатор VPN (уведомление/иконка) — принять или скрывать.
3. Нужен ли VPN-вариант как MVP, если **A+B** закроют парк (тогда — «резервный», не первый приоритет).
4. Отдельный порт релея под VPN-туннель (чтобы не пересекаться с путями A/B) — по желанию.
