#!/usr/bin/env bash
# QMDM SUPL relay — взять на себя ЛЕГАСИ-АДРЕС старого SUPL-хоста (10.77.6.194).
# Запускать НА app-хосте (10.79.1.182), под root — ПОСЛЕ того как сеть/ядро промаршрутизирует
# 10.77.6.194 на этот хост (иначе адрес будет локальным, но трафик до него не дойдёт).
#
# Зачем: в прошивках части устройств зашито `/system/etc/hosts` → `10.77.6.194 supl.qrity.kz`/`supl.google.com`,
# и такие устройства нельзя вылечить ни DNS (hosts приоритетнее), ни MDM (нет root). Если адрес снова
# отвечает — работает ВСЁ, без root, без перепрошивки, без изменений на устройствах.
#
# Использование:
#   sudo ./enable-legacy-ip.sh                 # адрес 10.77.6.194, интерфейс ens35
#   sudo ./enable-legacy-ip.sh 10.77.6.194 ens35
# Проверка (на хосте):  ip -4 addr show | grep 10.77.6.194 ; ss -ltn | grep -E ':7275|:7276'
# Проверка (с устройства, без root):  nc -w 3 10.77.6.194 7275 </dev/null; echo rc=$?
# Откат:  cd /home/qmdm/QMDM/supl-relay && docker compose -f docker-compose.yml up -d
#         ip addr del <адрес>/32 dev <интерфейс>
# См. docs/supl-relay-runbook.md §0.4 (вариант B).
set -euo pipefail

LEGACY_IP="${1:-10.77.6.194}"
IFACE="${2:-ens35}"
DIR="$(cd "$(dirname "$0")" && pwd)"

echo "== 1. адрес $LEGACY_IP на $IFACE =="
if ip -4 addr show dev "$IFACE" | grep -qw "$LEGACY_IP"; then
    echo "уже назначен"
else
    ip addr add "${LEGACY_IP}/32" dev "$IFACE"
    echo "назначен"
fi
ip -4 addr show dev "$IFACE" | grep -w "$LEGACY_IP"

echo "== 2. релей слушает легаси-адрес =="
cd "$DIR"
docker compose -f docker-compose.yml -f docker-compose.legacy-ip.yml up -d

echo "== 3. проверка =="
ss -ltn | grep -E ":7275|:7276" || true
docker ps --filter name=qmdm-supl --format '{{.Names}} {{.Status}} {{.Ports}}'

echo "== 4. локальная проверка TCP =="
timeout 5 bash -c "echo > /dev/tcp/${LEGACY_IP}/7275" && echo "relay ${LEGACY_IP}:7275 OPEN" || echo "relay ${LEGACY_IP}:7275 CLOSED"
echo
echo "Дальше: проверка с устройства (без root):"
echo "  nc -w 3 ${LEGACY_IP} 7275 </dev/null; echo rc=\$?"
echo "и в логе релея: docker exec qmdm-supl-relay tail -5 /var/log/nginx/supl_access.log"
