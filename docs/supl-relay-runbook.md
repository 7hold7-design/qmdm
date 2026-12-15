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

## 0.1. Обследование A31 (2026-12-15): почему SUPL не помогает

**Итог: холодный TTFF на A31 измерить не удалось; найдена истинная причина — A-GPS устройства нацелен на НЕДОСТУПНЫЙ хост.**

| Факт (проверено на `RF8N90KMN9J`) | Значение |
|---|---|
| `/system/etc/hosts` устройства | `10.77.6.194 supl.qrity.kz` **и** `10.77.6.194 supl.google.com` |
| `/system/etc/gps_psds.conf` | `SUPL_HOST=supl.qrity.kz`, `SUPL_PORT=7275`, `AGPS_CONFIG_INJECT=1` |
| `/system/etc/agps_profiles_conf2.xml` | профиль `GOOGLE`, `addr="supl.qrity.kz"` |
| `/vendor/etc/gnss/mnl.prop` | `NLP_enable=1` (MNL_Config.xml — без SUPL-хоста) |
| Достижимость `10.77.6.194:7275/7276` с устройства | **timeout** (недоступен) |
| Достижимость релея `10.79.6.195:7275` с устройства | **OK** (`nc` rc=0) |
| `Settings.Global supl_host` | установлен `10.79.6.195`, но **SUPL-соединений к релею от GNSS не наблюдалось** |

**Вывод.** Весь SUPL устройства идёт по **ROM-конфигу/hosts** на `10.77.6.194` — «мёртвый» хост →
assistance data не грузятся, холодный фикс медленный или невозможен. Панельная настройка
`supl_host/supl_port` на A31 **не влияет** (vendor-профиль и hosts перекрывают; прямых SUPL-соединений
к релею не зафиксировано) — то есть **в текущем виде фича A31 не лечит**. Это уточнение к ADR-021:
риск «A31 может не использовать `supl_host`» **подтвердился**.

**Как чинить (решение владельца, инфра):**

1. **Предпочтительно** — сделать `supl.qrity.kz` достижимым на релее: в **provisioning-образе/DNS**
   `supl.qrity.kz` → **`10.79.6.195`** (где слушает релей, 7275/7276). Тогда штатный SUPL-путь устройства
   пойдёт через релей к Google. Правка `/system/etc/hosts` **на самом устройстве невозможна**
   (user-сборка + dm-verity: `mount -o remount,rw /` → fail; `iptables nat` → `permission denied`),
   поэтому менять надо **на уровне образа/прошивки или DNS**, а не MDM.
2. **Либо** поднять SUPL-сервер на самом `10.77.6.194:7275/7276` (штатно, на своей площадке).

**Методика TTFF (когда SUPL заработает).** Холодный старт = очистка `/data/vendor/gps/*` + рестарт GNSS
(`settings put secure location_mode 0; sleep 5; settings put secure location_mode 3`); TTFF = время до первого
`gps provider received location` в `dumpsys location`. **Ограничение:** нужен обзор неба (на стенде было 2–3
спутника, `SV Count 0/2` — фикса нет минутами), поэтому замер — на объекте (у окна/на улице).
Драйвер AGPS — MediaTek (`agpsd`, `vAGPS_Auto_Req`, `PMTK680`), сам фикс проверяется по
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
