#!/system/bin/sh
# Magisk installer script for Qin F22 Enable Wi-Fi MAC Randomization (v1.0)

SKIPUNZIP=0

OVERLAY_REL="system/product/overlay/WifiMacRandOverlay.apk"
DEST="$MODPATH/$OVERLAY_REL"

ui_print "================================================"
ui_print " Qin F22 Enable Wi-Fi MAC Randomization (v1.0)"
ui_print "================================================"

if [ "$API" != "34" ]; then
  abort "! Android 14 (API 34) required. Detected API: $API"
fi

if [ ! -f "$DEST" ]; then
  abort "! Missing $OVERLAY_REL in module archive"
fi

set_perm "$DEST" 0 0 0644 u:object_r:system_file:s0
set_perm "$MODPATH/uninstall.sh" 0 0 0755

# Clear stale resource-cache idmaps so OverlayManagerService reloads cleanly
rm -f /data/resource-cache/*WifiMacRandOverlay* 2>/dev/null || true

ui_print "- Installed /system/product/overlay/WifiMacRandOverlay.apk (priority 200)"
ui_print "- Reboot to activate connected Wi-Fi MAC randomization."
