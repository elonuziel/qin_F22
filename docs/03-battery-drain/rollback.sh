#!/system/bin/sh
# Rollback script for Qin F22 Pro (DumberOS 14) battery drain fixes applied 2026-12-20
# Run as root: adb shell "su -c 'sh /path/to/rollback.sh'"

echo "Removing enable_doze Magisk module (restores TrebleDisableAutoPowerModes.apk on next reboot)..."
rm -rf /data/adb/modules/enable_doze
cmd overlay disable --user 0 com.android.shell:EnableAutoPowerModes 2>/dev/null || true

echo "Disabling runtime Doze (matches original boot state)..."
cmd deviceidle disable all 2>/dev/null || true

echo "Restoring Doze user whitelist..."
cmd deviceidle whitelist +com.dumbermini.apps
cmd deviceidle whitelist +com.aurora.store

echo "Restoring global radio/scanning settings..."
settings put global wifi_scan_always_enabled 1
settings put global ble_scan_always_enabled 1
settings put global mobile_data_always_on 1
settings put global wifi_wakeup_enabled 1
settings put global wifi_networks_available_notification_on 1
settings put global auto_wifi 1

echo "Restoring org.lineageos.aperture and com.facebook.aura RUN_ANY_IN_BACKGROUND..."
cmd appops set org.lineageos.aperture RUN_ANY_IN_BACKGROUND default
cmd appops set com.facebook.aura RUN_ANY_IN_BACKGROUND default

echo "Restoring Round 3 app restrictions & Data Saver whitelist (2026-12-23)..."
cmd appops set com.aurora.store RUN_ANY_IN_BACKGROUND default
cmd appops set org.telegram.messenger RUN_ANY_IN_BACKGROUND default
cmd appops set com.google.android.googlequicksearchbox RUN_ANY_IN_BACKGROUND default
cmd netpolicy remove restrict-background-whitelist 10228 2>/dev/null || true

echo "Restoring Round 4 app restrictions (2026-12-24)..."
cmd appops set com.pepper.ldb RUN_ANY_IN_BACKGROUND default
cmd appops set com.google.android.gm RUN_ANY_IN_BACKGROUND default

echo "Restoring Round 6 app restrictions & Data Saver whitelist (2026-12-27)..."
cmd appops set com.microsoft.skydrive RUN_ANY_IN_BACKGROUND default
cmd appops write-settings 2>/dev/null || true
cmd netpolicy remove restrict-background-whitelist 10151 2>/dev/null || true

echo "Note: WhatsApp AOT compilation (speed-profile) is harmless and resets automatically on next app update."
echo "Optional manual revert for WhatsApp dexopt: cmd package compile -m verify -f com.whatsapp"
echo "Done. Reboot recommended to return App Standby (mAppIdleEnabled) to its original state."
