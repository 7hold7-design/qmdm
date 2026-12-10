# QMDM — внешний мониторинг (Фаза 2, вариант B)

Prometheus + Grafana на **отдельном сервере мониторинга** (`maps.qrity.kz` / `10.79.1.196`),
экспортёры — на **app-хосте** (`10.79.1.182`). На app-хосте Prometheus/Grafana **не** поднимаются
(экономит диск; на `maps` — 33 ГБ свободно, на app — меньше).

## Архитектура

```
app-host 10.79.1.182                         monitoring-host 10.79.1.196 (maps)
┌───────────────────────────┐               ┌───────────────────────────────┐
│ node-exporter  :9100 ─────┼── scrape ────▶│ Prometheus  :9090 (127.0.0.1) │
│ cAdvisor       :9101 ─────┼── scrape ────▶│ Grafana     :3000→127.0.0.1:3001│
│ backend /actuator/prometheus :8080 ───────┼─ scrape (HTTP Basic)          │
└───────────────────────────┘               └───────────────────────────────┘
```

## Шаги развёртывания

1. **app-хост** — поднять экспортёры (образы тянутся с интернета, он есть):
   ```bash
   cd /home/qmdm/QMDM
   docker compose --profile exporters up -d node-exporter cadvisor
   curl -s http://localhost:9100/metrics | head   # node-exporter отвечает
   curl -s http://localhost:9101/metrics | head   # cAdvisor отвечает
   ```
2. **мониторинг-хост (`maps`)** — этот каталог (`monitoring/remote`) скопировать на сервер
   (например, в `/root/qmdm-monitoring`), заполнить `.env` (по образцу `.env.example`):
   ```bash
   cp .env.example .env && nano .env      # задать GRAFANA_ADMIN_PASSWORD, QMDM_METRICS_*
   docker compose --env-file .env up -d
   ```
3. **Grafana** — доступ через SSH-туннель: `ssh -L 3001:127.0.0.1:3001 root@10.79.1.196`,
   затем `http://localhost:3001`. Дашборд «QMDM — Инфраструктура (серверы)» провижнится автоматически.

## Сеть и firewall (обязательно)

Экспортёры на app-хосте слушают `:9100` и `:9101`, backend `:8080`. Мониторинг-хосту нужен доступ
к ним. Рекомендуется **ограничить firewall'ом** (доверенная сеть) входящие на app-хост к этим
портам только с IP мониторинг-хоста (`10.79.1.196`). Наружу (в интернет) порты публиковать нельзя.

## Секреты (`04-security-mdm.md` §4)

`GRAFANA_ADMIN_PASSWORD`, `QMDM_METRICS_USERNAME/PASSWORD` — только в `.env` (в репозиторий не
коммитить). `QMDM_METRICS_*` должны совпадать с одноимёнными переменными backend на app-хосте
(иначе scrape `qmdm-backend` вернёт 401 — это не ошибка мониторинга, а закрытый эндпоинт).

## Откат

- app-хост: `docker compose --profile exporters rm -sf node-exporter cadvisor`.
- мониторинг-хост: `docker compose down` (тома `prometheus_data`/`grafana_data` сохраняют историю).
