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

## Make it work WITHOUT root (fleet)

| Option | What | Fixes | Device work |
|---|---|---|---|
| **A. DNS** | corporate (split-horizon) DNS: `supl.qrity.kz` **and** `supl.google.com` → `10.79.6.195` | images **without** a hardcoded `/system/etc/hosts` entry (they resolve by DNS) | none |
| **B. Take over the legacy address `10.77.6.194`** | network assigns/routes it to this host; the relay also listens on it (`docker-compose.legacy-ip.yml`) | **all** images, including those with the hardcoded hosts entry (hosts beats DNS, so A alone does not help them) | none |
| **C. Image / provisioning** | fix `/system/etc/hosts` or `SUPL_HOST` in the image | any device, but requires re-imaging | reflash each device |

Recommended: **A + B** (A is one DNS record; B makes it independent of what the vendor stack reads).

> **Owner decision (2026-12-16): option A chosen** — repoint **both** `supl.qrity.kz` (done) and
> `supl.google.com` (pending) to `10.79.6.195` in the corporate DNS. A product-level **VPN redirect**
> variant (no root / no DNS / no network change) is specced in `memory-bank/plan-vpn-supl-redirect.md`
> (decision `memory-bank/adr-024-supl-redirect-vpn.md`); implementation not started (Phase 0 PoC required).
Enable B only after the address is on the host, otherwise docker cannot bind the port:

```bash
ip -4 addr show | grep 10.77.6.194
docker compose -f docker-compose.yml -f docker-compose.legacy-ip.yml up -d
```

Details, verification and rollback — `docs/supl-relay-runbook.md` §0.4.

## Enable on devices

1. Panel → «Настройки → Геолокация и трек» → «Использовать SUPL-сервер», host `10.79.6.195`, port `7275`.
2. Device syncs (`configUpdated` push or APK reinstall) → `adb shell settings get global supl_host` = `10.79.6.195`.

Details, alternatives and rollback — `docs/supl-relay-runbook.md`,
`memory-bank/adr-021-agps-offline-supl-relay.md`, `memory-bank/plan-agps-offline.md`.
