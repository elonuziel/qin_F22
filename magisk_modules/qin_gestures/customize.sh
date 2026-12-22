SKIPUNZIP=0

ui_print "- Installing Qin Gestures (Rotate Button & Edge-Back Fix)..."
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755

# Clear stale package cache so PackageManager picks up system app cleanly
rm -rf /data/system/package_cache/* 2>/dev/null || true
ui_print "- Done. Reboot to activate."
