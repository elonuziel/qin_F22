#!/system/bin/sh
# Clear stale resource/idmap cache when removing enable_doze so overlay restores cleanly
rm -f /data/resource-cache/*TrebleDisableAutoPowerModes* 2>/dev/null || true
