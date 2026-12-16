# Runbook — SUPL-релей в закрытой сети (A-GPS без интернета)

**Связано:** `memory-bank/adr-021-agps-offline-supl-relay.md`, `memory-bank/plan-agps-offline.md`,
`.clinerules/03-api-contracts.md` §3.1/§4.8b.

**Назначение.** Устройства в закрытой корпоративной сети без интернета не могут достучаться до
публичного SUPL-сервера → нет assistance data → долгий холодный старт и часто нет фикса.
Релей — **прозрачный L4-проброс (TCP passthrough)** портов SUPL к рабочему upstream-серверу.
TLS **не терминируется и не подменяется** (никакого MITM — §5 `04-security-mdm.md`).

> Это инфраструктурная часть (не код проекта). MDM-панель лишь указывает устройству адрес релея:
> «Настройки → Геолокация и трек → Использовать SUPL-сервер» (`suplHost`/`suplPort`).

---

## 0. Реализовано на проде (2026-12-15) — актуальная схема

Релей развёрнут на прод-сервере как **отдельный compose-проект** `qmdm-supl`
(файлы — каталог `supl-relay/` в репозитории; на сервере `/home/qmdm/QMDM/supl-relay/`):

```bash
cd /home/qmdm/QMDM/supl-relay && docker compose up -d    # nginx:alpine, stream passthrough
```

| Факт | Значение |
|---|---|
| Образ | `nginx:alpine` (`stream {}`, L4 TCP passthrough; TLS **не** терминируется — нет MITM) |
| Слушает | `10.79.6.195:7275/7276` и `10.79.1.182:7275/7276` (**только приватные** интерфейсы) |
| Upstream | `supl.google.com:7275` (plain) и `:7276` (TLS) |
| Публично? | **нет** — у сервера нет публичного IP; `5.104.235.10:7275` закрыт снаружи |
| Контейнер | `qmdm-supl-relay`, `restart: unless-stopped`, логи `json-file 10m×3` |

**Адрес для устройств — `10.79.6.195` (НЕ `10.79.1.182`!):** корпоративный (split-horizon) DNS
отдаёт устройствам `qmdm.qrity.kz` → `10.79.6.195`, и **только он достижим** с корпоративного APN
(`10.79.1.182` — `Destination Host Unreachable`; ранее протестированный `suplHost=10.79.1.182`
был формально применён клиентом, но для реального SUPL-трафика бесполезен).

**Проверено сквозным путём:** с устройства `nc 10.79.6.195 7275` → `rc=0`; в логе релея —
соединение от устройства `10.80.14.73` → upstream `142.251.127.192:7275`, `status=200`
(устройство → релей → Google SUPL).

**Ресурсы:** релей — тонкий TCP-прокси (единицы МБ RAM, CPU ≈ 0); сервер: 4 CPU / 16 ГБ RAM
(свободно ≈ 13 ГБ), load < 0.4 — запас огромный.

**Включение на устройствах:** панель → «Настройки → Геолокация и трек» → «Использовать SUPL-сервер»,
`Хост = 10.79.6.195`, `Порт = 7275` (`suplEnabled=true`).

**Откат:** `docker compose -f supl-relay/docker-compose.yml down` (релей) и выключить
«Использовать SUPL-сервер» в панели (клиент снимет свою настройку `supl_host`).

---

## 0.1. A31: A-GPS нацелен на чужой хост — **ИСПРАВЛЕНО на устройстве (2026-12-16)**

**Итог.** Причина медленного/невозможного холодного фикса — A-GPS A31 ходит **не по `supl_host`**, а по
ROM-конфигу и `/system/etc/hosts`, где зашит **чужой «мёртвый» хост `10.77.6.194`**. 2026-12-16 адрес
приведён к нашему релею: **`supl.qrity.kz` и `supl.google.com` → `10.79.6.195`** (root/Magisk, см. ниже).
Путь «устройство → имя → релей → Google SUPL» **доказан** (лог релея, §0.2). Что осталось — см. §0.3.

### Факты (снято с устройств, 2026-12-15 → 2026-12-16)

| Факт | `RF8N90KMN9J` (root/Magisk) | `RF8NA0A7SPB` (без root) |
|---|---|---|
| `/system/etc/hosts` (до правки) | `10.77.6.194 supl.qrity.kz` **и** `supl.google.com` | записей нет |
| `/system/etc/gps_psds.conf` | `SUPL_HOST=supl.qrity.kz`, `SUPL_PORT=7275`, `AGPS_CONFIG_INJECT=1` | `SUPL_HOST=supl.google.com`, `SUPL_PORT=7275` |
| `agps_profiles_conf2.xml` / `mnl.prop` | профиль `GOOGLE`, `addr="supl.qrity.kz"`; `NLP_enable=1` | — |
| Резолв `supl.qrity.kz` на устройстве | hosts: **`10.77.6.194`** (до правки) → **`10.79.6.195`** (после) | **DNS: `10.77.6.194`** → **`10.79.6.195`** (репоинт DNS 2026-12-16) |
| Достижимость `10.77.6.194:7275` | **timeout** | **timeout** |
| Достижимость релея `10.79.6.195:7275` | **OK** | **OK** |
| `Settings.Global supl_host` | `null` (панельная настройка снята) | `null` |
| `qmdm.qrity.kz` | `10.79.6.195` (split-horizon DNS) | `10.79.6.195` |

**Два независимых дефекта адресации (оба нужно закрыть):**

1. **ROM-hosts в образе** (у `RF8N90KMN9J`): запись `hosts` имеет **приоритет над DNS** — поэтому
   DNS-правка «в лоб» такие устройства **не лечит**.
2. **Корпоративный (split-horizon) DNS**: имя `supl.qrity.kz` всё ещё отдаётся как **`10.77.6.194`**
   (проверено на `RF8NA0A7SPB`, где записи hosts нет → устройство резолвит по DNS и получает мёртвый
   адрес; `nc supl.qrity.kz 7275` → timeout). Лечится **репоинтом записи на релей** (на стороне DNS)
   либо правкой hosts/образа.

### 0.1a. Правка hosts на устройстве — возможно, если есть root (снято ограничение)

Ограничение «правка `/system/etc/hosts` невозможна (user-сборка + dm-verity)» **снято**: на
root-устройстве (`su`/Magisk) hosts меняется **без перепайки/рефлеша** — и это работает **живьём**,
без перезагрузки. Два инженерных факта, без которых правка «не действует» и выглядит как «Android
игнорирует hosts»:

1. **SELinux-метка файла обязательна `u:object_r:system_file:s0`.** Если смонтировать
   (`mount -o bind`) файл из `/data/local/tmp` (`shell_data_file`), **резолвер его игнорирует** —
   `ping supl.qrity.kz` продолжает отдавать **старое** значение, а имена, которых не было в файле на
   момент загрузки, вообще не резолвятся. `chcon u:object_r:system_file:s0 <файл>` **до** bind-mount
   меняет картину сразу (`ping` → `10.79.6.195`).
2. **Перезапуск `netd` сам по себе hosts не перечитывает** (`setprop ctl.restart netd` — не помогает,
   соединения adb при этом могут кратковременно оборваться). После правки метки перезагрузка **не нужна**.

**Процедура (проверена на `RF8N90KMN9J`, Android 12, user-build + Magisk).**
**Готовый скрипт — `supl-relay/device-hosts-fix.sh`** (идемпотентный, аргумент = IP релея):
`adb push supl-relay/device-hosts-fix.sh /data/local/tmp/ && adb shell "sed -i 's/\r$//' /data/local/tmp/device-hosts-fix.sh; su -c 'sh /data/local/tmp/device-hosts-fix.sh'"`.
Ниже — то же вручную (полезно понимать, что именно делает каждая строка):

```sh
# 1) бэкап оригинала
su -c 'cp /system/etc/hosts /data/local/tmp/hosts.orig'

# 2) новый hosts (localhost + наши две записи). Файл создавать с LF, без CRLF!
su -c 'printf "127.0.0.1       localhost\n::1             ip6-localhost\n10.79.6.195 supl.qrity.kz\n10.79.6.195 supl.google.com\n" > /data/local/tmp/hosts.final'
su -c 'chmod 644 /data/local/tmp/hosts.final'
su -c 'chcon u:object_r:system_file:s0 /data/local/tmp/hosts.final'   # ← без этого не заработает

# 3) живое применение (до перезагрузки)
su -c 'mount -o bind /data/local/tmp/hosts.final /system/etc/hosts'
cat /system/etc/hosts          # контроль содержимого

# 4) ПЕРСИСТЕНТНО (переживает перезагрузку): модуль Magisk-оверлея
su -c 'M=/data/adb/modules/qmdm_supl_hosts; mkdir -p $M/system/etc
       cp /data/local/tmp/hosts.final $M/system/etc/hosts
       chcon u:object_r:system_file:s0 $M/system/etc/hosts'
printf 'id=qmdm_supl_hosts\nname=QMDM SUPL hosts\nversion=1.0\nversionCode=1\nauthor=QMDM\n
description=Point supl.qrity.kz and supl.google.com at the QMDM SUPL relay 10.79.6.195\n' \
  | su -c 'cat > /data/adb/modules/qmdm_supl_hosts/module.prop'
```

**Проверка:** `ping -c1 supl.qrity.kz` → `10.79.6.195`; `nc supl.qrity.kz 7275`/`7276` → OK;
в логе релея — соединения от IP устройства.

**Откат:** `su -c 'rm -rf /data/adb/modules/qmdm_supl_hosts; umount /system/etc/hosts'` (и перезагрузка,
если модуль успел примениться при загрузке). Оригинал — `/data/local/tmp/hosts.orig`.

> **Для парка (не root).** Тот же результат штатно даёт правка **образа/прошивки** (provisioning:
> `/system/etc/hosts` или `SUPL_HOST` в `gps_psds.conf`) — тогда MDM/APK не нужны вовсе.
> Правка host-файла «через MDM» невозможна: MDM-клиент не имеет доступа к системному разделу.

### 0.1b. Почему панельная настройка `supl_host` A31 не лечит

Панель пишет `Settings.Global.supl_host/supl_port` (устройство запись **принимает**), но вендорский
GNSS-стек A31 берёт адрес из **ROM** (`gps_psds.conf`/`agps_profiles_conf2.xml`) и `/system/etc/hosts`.
Поэтому фича остаётся корректной для устройств, которые `supl_host` **читают**, а A31 лечится правкой
`hosts`/образа (§0.1a) — риск ADR-021 «A31 может не использовать `supl_host`» **подтвердился**.

### 0.2. Доказательство (2026-12-16)

| Шаг проверки | Факт |
|---|---|
| Резолв на устройстве после правки | `ping -c1 supl.qrity.kz` → **`10.79.6.195`** (и `supl.google.com` → `10.79.6.195`) |
| TCP по имени | `nc supl.qrity.kz 7275` → **OK**, `… 7276` → **OK** |
| Лог релея (прод, `qmdm-supl-relay`) | `10.80.14.73 [15/Dec/2026:19:24:23] status=200 … upstream=142.251.127.192:7275` и `…7276` — **устройство → релей → Google SUPL** |
| Резолвер релея (не контейнер хоста) | в `supl_access.log` видны только наш релей-upstream (`142.251.127.192`), MITM нет (L4 passthrough) |
| `netd` | перезапуск **не требуется** при правильной SELinux-метке; контейнер/устройство стабильны, `FATAL` — 0 |
| Резолв по **DNS** (не-rooted `RF8NA0A7SPB`, после репоинта 2026-12-16) | было `supl.qrity.kz` → `10.77.6.194` (`nc` → timeout) ⇒ стало **`10.79.6.195`**, `nc supl.qrity.kz 7275` → **OK** |
| Лог релея после репоинта | `10.80.14.72 [16/Dec/2026:01:46:16] status=200 … upstream=142.251.127.192:7275` — соединение **по имени через DNS** (устройство 2) |
| `supl.google.com` в корпоративном DNS | **`10.77.6.194`** (не переведён) — на образах с `SUPL_HOST=supl.google.com` A-GPS остаётся сломанным (см. §0.3 п.3) |
| **Персистентность после перезагрузки** (2026-12-16, `RF8N90KMN9J`) | hosts = наш файл (**метка `system_file`**, монтирование с `userdata` ⇒ модуль), резолв → `10.79.6.195`, `nc` OK, **Device Owner сохранён**, клиент: `MqttConnection connect success!` / `Configuration updated` / `Logs are uploaded` / `LocationSender: 1 items sent`, **0 FATAL** |

### 0.3. Что осталось (не «дефект правки»)

1. **SUPL-сессию инициирует вендорский AGPS-стек MTK** (`mnld` pid 994, `mtk_agpsd`, `vAGPS_Auto_Req`), и на
   стенде (2–3 спутника, `SV Count 0/…`, фикса нет минутами) **новой SUPL-сессии от GNSS за окно наблюдения
   не появилось** — в логе релея видны только наши проверки `nc`/`ping`. То есть путь **подготовлен**, но
   «живой» агностический трафик проверяется **на объекте** (обзор неба). Рестарт `mtk_agpsd` + рестарт GNSS
   (`location_mode 0/3`) это не изменил — вероятная причина: ассистанс запрашивается редко/по состоянию AGPS.
2. **Персистентность модуля Magisk — ПРОВЕРЕНА перезагрузкой (2026-12-16).** `RF8N90KMN9J` перезагружен:
   при загрузке модуль применил hosts (файл с меткой **`u:object_r:system_file:s0`**, смонтирован с `userdata`),
   `ping supl.qrity.kz` → **`10.79.6.195`**, `nc` по имени 7275 → OK, **Device Owner сохранён**
   (`DeviceOwner,Affiliated`), клиент поднялся штатно (`MqttConnection connect success!` → `qmdm.qrity.kz:31000`,
   `Configuration updated`, `Logs are uploaded`, `LocationSender: 1 items sent`), **0 FATAL**.
   Автоматический `reboot` выполнялся по **явному разрешению владельца** (§3 `04-security-mdm.md` соблюдён).
3. **Корпоративный DNS — `supl.qrity.kz` ЗДЕЛАН (2026-12-16), `supl.google.com` ОСТАЛСЯ.** После репоинта
   владельцем `supl.qrity.kz` → **`10.79.6.195`** (проверено с обоих устройств; на не-rooted `RF8NA0A7SPB`
   ранее было `10.77.6.194` и `nc` → timeout, теперь `nc supl.qrity.kz 7275` → OK, в логе релея — соединения
   от `10.80.14.72`). **НО `supl.google.com` корпоративный DNS по-прежнему отдаёт `10.77.6.194`** (мёртвый) —
   а это `SUPL_HOST` у части образов (`RF8NA0A7SPB`: `gps_psds.conf` → `SUPL_HOST=supl.google.com`) ⇒ их A-GPS
   остаётся сломанным до репоинта **и второго имени** на `10.79.6.195`. Удалять запись нельзя (уведёт на
   настоящий Google, недостижимый в закрытой сети) — только репоинт. Публичная зона всё ещё содержит
   устаревшую `supl.qrity.kz → 10.79.1.194` (влияет только на устройства вне корпоративного DNS).
4. **Регламент для парка:** правка `hosts` на устройстве требует **root** → для остальных устройств
   менять **образ/прошивку** (или DNS — там, где hosts-записи нет).
5. **Панельная настройка `supl_host` на A31 не помогает** (проверено и на `RF8NA0A7SPB`: запись в
   `Settings.Global` принята и читается, но GNSS-сессии не было — у устройства только passive-слушатели,
   активного потребителя локации нет; на `RF8N90KMN9J` GNSS работал, но соединений к релею от него
   не появилось). Т.е. A-GPS A31 определяется **только** ROM-конфигом/hosts/DNS (§0.1b).

**Методика TTFF (когда SUPL заработает).** Холодный старт = очистка `/data/vendor/gps/*` + рестарт GNSS
(`settings put secure location_mode 0; sleep 5; settings put secure location_mode 3`); TTFF = время до первого
`gps provider received location` в `dumpsys location`. **Ограничение:** нужен обзор неба (на стенде было 2–3
спутника, `SV Count 0/2` — фикса нет минутами), поэтому замер — на объекте (у окна/на улице).
Драйвер AGPS — MediaTek (`mtk_agpsd`, `vAGPS_Auto_Req`, `PMTKSUPL`/`PMTK680`), сам фикс проверяется по
`GnssLocationProvider`/`gps provider`.

---

## 1. Порты

| Порт релея | Протокол | Upstream |
|---|---|---|
| 7275 | SUPL plain (TCP) | `<upstream-supl>:7275` |
| 7276 | SUPL/TLS (TCP passthrough) | `<upstream-supl>:7276` |

Обычно используется **7275** (plain). Для TLS-варианта релей обязан **не** расшифровывать поток
(socat/`nginx stream` это делают по умолчанию).

## 2. Вариант A — nginx `stream` (рекомендуется, если на релее уже есть nginx)

```nginx
# /etc/nginx/nginx.conf (или conf.d, уровень stream — НЕ http!)
stream {
    upstream supl_upstream {
        server <upstream-supl>:7275;   # адрес рабочего SUPL-сервера
    }
    server {
        listen 7275;
        proxy_pass supl_upstream;
        proxy_timeout 30s;
        # TLS passthrough по умолчанию: nginx stream не расшифровывает поток
    }
}
```

`nginx -t` → `systemctl reload nginx`.

## 3. Вариант B — `socat` (быстро, разово)

```bash
socat -d -d TCP-LISTEN:7275,fork,reuseaddr TCP:<upstream-supl>:7275
# постоянный запуск — systemd-юнит (ExecStart=socat …) с Restart=always
```

## 4. Проверка релея (с релея и с тестового устройства)

```bash
# На релее: слушает ли порт
ss -ltnp | grep 7275

# Сквозная проверка TCP-соединения до upstream (с релея)
nc -vz <upstream-supl> 7275

# С устройства/из закрытой сети до релея
nc -vz <relay-ip> 7275
```

Для TLS-порта (7276) пассивная проверка — `nc -vz <relay-ip> 7276`; TLS-рукопожатие проверяет
клиент (GNSS-стек), проксируемый поток остаётся зашифрованным.

## 5. Опционально — HTTP(S)-кэш AGPS (EPO/PSDS/XTRA)

Медиатек использует EPO (`epo.mediatek.com`), Qualcomm — PSDS (`xtrapath*.izatcloud.net`).
Если нужен и этот канал: reverse-proxy с кэшем, наполняемый там, где есть связь
(`proxy_cache`, TTL по заголовкам). Устройству отдаётся **тот же** контент. Это расширение —
по мере надобности (`plan-agps-offline.md` §4.1).

## 6. Безопасность

- Релей доступен **только из корпоративной сети**; открытым прокси наружу он **не** является.
- TLS **не** терминируется: доверие к сертификату upstream не ломается.
- Секретов на релее нет (адрес SUPL — не секрет).

## 7. Включение на устройствах

1. В панели: «Настройки → Геолокация и трек» → включить «Использовать SUPL-сервер», указать
   `Хост` = IP/имя релея, `Порт` = `7275` (или `7276` для TLS). Сохранить.
2. Дождаться синхронизации конфигурации устройства (push `configUpdated` ускоряет).
3. Проверка на устройстве: `adb shell settings get global supl_host` = адрес релея,
   `settings get global supl_port` = порт.
4. **Смена адреса SUPL может вступить в силу только после рестарта GNSS/телефонии.** Reboot
   автоматически **не** выполняется (§3 `04-security-mdm.md`).
5. Откат: выключить «Использовать SUPL-сервер» — клиент снимает **свою** настройку `supl_host`
   (политика не «залипает»).

> **Проверено (2026-12-15, `RF8N90KMN9J` / Samsung A31).** R2/R6 подтверждены: `Settings.Global.supl_host`/
> `supl_port` записались (`SUPL settings applied`) и снялись (`SUPL override removed`); платформа запись
> **приняла** (`SettingsProvider isChangeAllowed(): name = supl_host`) — A31 настройку **не игнорирует**.
> **Триггер синхронизации:** периодического опроса **конфигурации** нет — применяется по push `configUpdated`
> или при переустановке APK (`adb install -r` → `MainActivity` init → `updateConfig`). Нужен
> `WRITE_SECURE_SETTINGS` (выдаётся `pm grant …`, переживает обновление APK).
