#!/system/bin/sh
# Clear any dalvik/artd cache artifacts generated for the patched
# service-connectivity.jar so stock /system/framework/oat/arm64/ files apply again.
OAT_BASE="apex@com.android.tethering@javalib@service-connectivity.jar@classes"
rm -f "/data/dalvik-cache/arm64/${OAT_BASE}."* 2>/dev/null || true
rm -f "/data/misc/apexdata/com.android.art/dalvik-cache/arm64/${OAT_BASE}."* 2>/dev/null || true
rm -f /data/adb/bpf_netmaps_fix.log /data/adb/bpf_netmaps_fix.disable 2>/dev/null || true
exit 0
