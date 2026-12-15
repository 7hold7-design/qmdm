#!/system/bin/sh
# QMDM — point the device's A-GPS (SUPL) at our relay (see docs/supl-relay-runbook.md, §0.1a).
#
# Почему это нужно: A31/MTK берёт SUPL-адрес НЕ из Settings.Global.supl_host, а из ROM-конфига и
# /system/etc/hosts, где зашит чужой «мёртвый» хост. Скрипт переводит supl.qrity.kz и supl.google.com
# на наш релей (по умолчанию 10.79.6.195) — живьём (bind-mount) и персистентно (модуль Magisk).
#
# Требования: root (Magisk). Запуск НА устройстве: su -c 'sh /data/local/tmp/device-hosts-fix.sh'
# ВАЖНО: файл должен иметь LF-переносы строк. После `adb push` выполнить:
#   adb shell "sed -i 's/\r$//' /data/local/tmp/device-hosts-fix.sh"
# Откат: su -c 'rm -rf /data/adb/modules/qmdm_supl_hosts; umount /system/etc/hosts'
#        (оригинал hosts сохранён в /data/local/tmp/hosts.orig)
#
# Аргумент 1 (необязательный): IP релея. По умолчанию 10.79.6.195 (адрес для устройств, split-horizon DNS).

RELAY_HOST="${1:-10.79.6.195}"
MODULE_ID=qmdm_supl_hosts
MODULE_DIR=/data/adb/modules/$MODULE_ID
WORK_DIR=/data/local/tmp

echo "SUPL relay host: $RELAY_HOST"

# 0) бэкап оригинала (один раз)
if [ ! -f "$WORK_DIR/hosts.orig" ]; then
    cp /system/etc/hosts "$WORK_DIR/hosts.orig" && echo "backup: $WORK_DIR/hosts.orig"
fi

# 1) новый hosts (LF-переносы, обязательны)
{
    echo '127.0.0.1       localhost'
    echo '::1             ip6-localhost'
    echo "$RELAY_HOST supl.qrity.kz"
    echo "$RELAY_HOST supl.google.com"
} > "$WORK_DIR/hosts.final"
chmod 644 "$WORK_DIR/hosts.final"

# 2) SELinux-метка ОБЯЗАТЕЛЬНА: с меткой каталога /data/local/tmp (shell_data_file) резолвер
#    (netd) подменённый файл ИГНОРИРУЕТ, и даже `setprop ctl.restart netd` не помогает.
chcon u:object_r:system_file:s0 "$WORK_DIR/hosts.final" || {
    echo "FATAL: chcon failed - without system_file label netd will ignore the file"; exit 1;
}

# 3) живое применение (без перезагрузки)
mount -o bind "$WORK_DIR/hosts.final" /system/etc/hosts || { echo "FATAL: bind mount failed"; exit 1; }
echo "--- /system/etc/hosts ---"
cat /system/etc/hosts

# 4) персистентность: модуль Magisk (применяется при загрузке)
mkdir -p "$MODULE_DIR/system/etc"
cp "$WORK_DIR/hosts.final" "$MODULE_DIR/system/etc/hosts"
chcon u:object_r:system_file:s0 "$MODULE_DIR/system/etc/hosts"
cat > "$MODULE_DIR/module.prop" <<EOF
id=$MODULE_ID
name=QMDM SUPL hosts
version=1.0
versionCode=1
author=QMDM
description=Point supl.qrity.kz and supl.google.com at the QMDM SUPL relay ($RELAY_HOST) for A-GPS in the closed network without internet
EOF
echo "module: $MODULE_DIR (active after reboot)"

# 5) контроль резолва (ожидание: имя -> IP релея)
echo "--- resolve check ---"
ping -c1 -W2 supl.qrity.kz 2>/dev/null | head -1
echo "done"
