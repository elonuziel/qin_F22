#!/system/bin/sh
# Magisk installer script for Qin F22 Enable Doze & App Standby

SKIPUNZIP=0

TARGET_OVERLAY="system/product/overlay/TrebleDisableAutoPowerModes.apk"
DEST="$MODPATH/$TARGET_OVERLAY"

ui_print "================================================"
ui_print " Qin F22 Enable Doze & App Standby (v1.3)"
ui_print "================================================"

mkdir -p "$(dirname "$DEST")"
rm -f "$DEST"

if ! mknod "$DEST" c 0 0; then
  abort "! Failed to create whiteout node (c 0,0) at $DEST"
fi

# Clear stale resource/idmap cache so Android re-evaluates config_enableAutoPowerModes
rm -f /data/resource-cache/*TrebleDisableAutoPowerModes* 2>/dev/null || true

set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
set_perm "$MODPATH/bpf_doze_allow" 0 0 0755

ui_print "- Created whiteout node hiding /system/product/overlay/TrebleDisableAutoPowerModes.apk"
ui_print "- Installed service.sh (mobile_data_always_on=0 + Doze/Data Saver BPF allowlist)"
ui_print "- Cleared stale TrebleDisableAutoPowerModes resource cache"
ui_print "- Reboot to activate Doze & App Standby."
