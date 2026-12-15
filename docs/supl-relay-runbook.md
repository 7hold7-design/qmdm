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
