#!/system/bin/sh
# QMDM - install a Magisk module that keeps /system/etc/hosts at the FACTORY content
# (localhost only) across reboots, so the SUPL names are NOT overridden and resolve via the
# corporate DNS to the relay (10.79.6.195). See docs/supl-relay-runbook.md §0.6.
#
# Why a module: some images carry NON-FACTORY SUPL entries in /system/etc/hosts, e.g.
#   "10.77.6.194 supl.qrity.kz" / "supl.google.com"   (dead host).
# hosts beats DNS, so those break variant A (corporate DNS -> relay). /system is read-only
# (dm-verity); on a rooted device the only PERSISTENT fix is a Magic Mount overlay (a module).
#
# Factory (Stock/AOSP) content = two lines:
#   127.0.0.1       localhost
#   ::1             ip6-localhost
#
# Requirements: root (Magisk). Run ON the device:
#   adb push supl-relay/device-hosts-factory-magisk.sh /data/local/tmp/
#   adb shell "tr -d '\r' < /data/local/tmp/device-hosts-factory-magisk.sh > /data/local/tmp/m.sh; su -c 'sh /data/local/tmp/m.sh'"
# NOTE: the file MUST have LF line endings (after adb push use `tr -d '\r'`).
#
# The module takes effect at the NEXT reboot (Magisk applies overlays at boot); the live state
# is also applied now (bind-mount), so no reboot is strictly required to keep it working today.
# Rollback:  su -c 'rm -rf /data/adb/modules/qmdm_hosts_factory'   (then reboot)
MODID=qmdm_hosts_factory
MODDIR=/data/adb/modules/$MODID
WORK=/data/local/tmp

echo "== 1. cleanup old relays module (if any) =="
rm -rf /data/adb/modules/qmdm_supl_hosts

echo "== 2. back up the current image file (once) =="
[ -f "$WORK/hosts.baked" ] || cp /system/etc/hosts "$WORK/hosts.baked"

echo "== 3. build the module overlay (factory hosts, LF) =="
mkdir -p "$MODDIR/system/etc"
printf '127.0.0.1       localhost\n::1             ip6-localhost\n' > "$MODDIR/system/etc/hosts"
chmod 644 "$MODDIR/system/etc/hosts"
chcon u:object_r:system_file:s0 "$MODDIR/system/etc/hosts" || echo "WARN: chcon (Magisk usually sets it anyway)"

cat > "$MODDIR/module.prop" <<EOF
id=$MODID
name=QMDM factory hosts
version=1.0
versionCode=1
author=QMDM
description=Keep /system/etc/hosts at the factory content (localhost only) so supl.qrity.kz and supl.google.com resolve via the corporate DNS to the QMDM SUPL relay (10.79.6.195) for A-GPS in the closed network. See docs/supl-relay-runbook.md 0.6.
EOF
rm -f "$MODDIR/disable"

echo "== 4. apply live now (bind-mount the module file) =="
umount /system/etc/hosts 2>/dev/null
mount -o bind "$MODDIR/system/etc/hosts" /system/etc/hosts || echo "WARN: live bind-mount failed (module will apply at boot)"

echo "== 5. verify =="
echo "--- module ---"; ls -la "$MODDIR/system/etc" "$MODDIR/module.prop"; echo; cat "$MODDIR/module.prop"
echo "--- /system/etc/hosts ---"; cat /system/etc/hosts
echo "--- resolve (expect relay 10.79.6.195 via DNS) ---"
ping -c1 -W2 supl.qrity.kz 2>/dev/null | head -1
ping -c1 -W2 supl.google.com 2>/dev/null | head -1
echo "DONE (persistent at the next reboot)"
