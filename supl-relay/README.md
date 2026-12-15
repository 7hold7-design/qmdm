# SUPL relay (A-GPS in the closed corporate network without internet)

L4 TCP passthrough that lets managed devices in the corporate network (no internet)
reach the upstream SUPL server, so the GNSS gets assistance data (faster cold fix).
The MDM panel only hands the device the relay address
(«Настройки → Геолокация и трек → Использовать SUPL-сервер» → `Settings.Global supl_host/supl_port`).

## What it does

| In | Out |
|---|---|
| `10.79.6.195:7275` (plain SUPL) | `supl.google.com:7275` |
| `10.79.6.195:7276` (SUPL over TLS) | `supl.google.com:7276` |
| `10.79.1.182:7275/7276` | same upstream |

- **No MITM:** plain TCP passthrough; TLS is **not** terminated (nginx `stream` just relays bytes).
- **Private only:** bound to the server's private interfaces; the server has no public IP and no
  727x port-forward exists on the NAT (`5.104.235.10:7275` is closed from the internet).
- **`10.79.6.195` is the address devices must use** — it is what the corporate (split-horizon) DNS
  returns for `qmdm.qrity.kz`, i.e. the only path devices actually have to the server
  (`10.79.1.182` is unreachable from the carrier APN — `Destination Host Unreachable`).

## Deploy (on the server, `/home/qmdm/QMDM/supl-relay/`)

```bash
docker compose up -d
```

## Verify

```bash
ss -ltn | grep -E ':7275|:7276'
docker exec qmdm-supl-relay cat /var/log/nginx/supl_access.log   # device -> relay -> upstream
docker compose ps
```

## Enable on devices

1. Panel → «Настройки → Геолокация и трек» → «Использовать SUPL-сервер», host `10.79.6.195`, port `7275`.
2. Device syncs (`configUpdated` push or APK reinstall) → `adb shell settings get global supl_host` = `10.79.6.195`.

Details, alternatives and rollback — `docs/supl-relay-runbook.md`,
`memory-bank/adr-021-agps-offline-supl-relay.md`, `memory-bank/plan-agps-offline.md`.
