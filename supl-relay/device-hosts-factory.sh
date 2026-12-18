#!/system/bin/sh
# QMDM — restore the FACTORY /system/etc/hosts on a rooted test device (see docs/supl-relay-runbook.md §0.6).
#
# Why: some images carry NON-FACTORY SUPL entries in /system/etc/hosts, e.g.
#     "10.77.6.194 supl.qrity.kz" / "supl.google.com"   (dead host).
# Hosts beats DNS, so those entries BREAK variant A (corporate DNS -> relay 10.79.6.195):
# the device keeps resolving the SUPL names to the dead address and never reaches the relay.
#
# The factory (Stock/AOSP) content is just two lines (verified on a stock A31 and in AOSP):
#     127.0.0.1       localhost
#     ::1             ip6-localhost
#
# Effect (live bind-mount, NO reboot): the SUPL names are no longer overridden, they resolve
# via the corporate DNS to the relay (supl.qrity.kz / supl.google.com -> 10.79.6.195).
#
# Requirements: root (Magisk). Run ON the device:
#   adb push supl-relay/device-hosts-factory.sh /data/local/tmp/
#   adb shell "tr -d '\r' < /data/local/tmp/device-hosts-factory.sh > /data/local/tmp/h.sh; su -c 'sh /data/local/tmp/h.sh'"
# NOTE: the file MUST have LF line endings (after adb push use `tr -d '\r'` / `sed -i 's/\r$//'`).
#
# LIVE only (does NOT persist across reboot; the image file is unchanged).
# Backups: /data/local/tmp/hosts.baked (current image file), /data/local/tmp/hosts.orig (older).
# Revert to the image file:  su -c 'umount /system/etc/hosts'
WORK=/data/local/tmp

# 0) back up the current image file (once)
[ -f "$WORK/hosts.baked" ] || cp /system/etc/hosts "$WORK/hosts.baked"

# 1) factory content (LF line endings, mandatory)
printf '127.0.0.1       localhost\n::1             ip6-localhost\n' > "$WORK/hosts.factory"
chmod 644 "$WORK/hosts.factory"

# 2) SELinux label is MANDATORY: with the /data/local/tmp label (shell_data_file) netd IGNORES
#    the file (it serves the table loaded at boot); even `setprop ctl.restart netd` does not help.
chcon u:object_r:system_file:s0 "$WORK/hosts.factory" || { echo "FATAL: chcon"; exit 1; }

# 3) live apply (no reboot)
mount -o bind "$WORK/hosts.factory" /system/etc/hosts || { echo "FATAL: bind mount"; exit 1; }
echo '--- /system/etc/hosts ---'; cat /system/etc/hosts

# 4) check (expect the relay IP via DNS: 10.79.6.195)
echo '--- resolve (expect relay via DNS) ---'
ping -c1 -W2 supl.qrity.kz 2>/dev/null | head -1
ping -c1 -W2 supl.google.com 2>/dev/null | head -1
echo done
