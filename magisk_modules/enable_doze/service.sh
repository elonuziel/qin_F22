#!/system/bin/sh
MODDIR=${0%/*}

while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
sleep 2

# 1. Keep mobile_data_always_on disabled across reboots (Settings default is 1)
if [ "$(settings get global mobile_data_always_on 2>/dev/null)" != "0" ]; then
    settings put global mobile_data_always_on 0 2>/dev/null || true
fi

# 2. Fallback only: populate map_netd_uid_owner_map manually if bpf_netmaps_fix
#    is NOT active (e.g., disabled via /data/adb/bpf_netmaps_fix.disable or after
#    a GSI update changes service-connectivity.jar). When bpf_netmaps_fix Step A
#    is active, BpfNetMaps initializes and manages sUidOwnerMap natively (including
#    work profile / 20xxx UIDs and sUidPermissionMap).
STEP_A_CONNECTIVITY_SHA="c3cd52e0a7192b471600416337849c375911bbae4a26154cb873154a45272c62"
STEP_AB_CONNECTIVITY_SHA="c6524285561cca8c12d362e5ede73a3ff695f60826fb780b17645c9300ca42b6"
LIVE_CONNECTIVITY_SHA="$(sha256sum /apex/com.android.tethering/javalib/service-connectivity.jar 2>/dev/null | awk '{print $1}')"
if [ "$LIVE_CONNECTIVITY_SHA" = "$STEP_A_CONNECTIVITY_SHA" ] || [ "$LIVE_CONNECTIVITY_SHA" = "$STEP_AB_CONNECTIVITY_SHA" ]; then
    exit 0
fi

HELPER="$MODDIR/bpf_doze_allow"
if [ -x "$HELPER" ] && [ -e /sys/fs/bpf/netd_shared/map_netd_uid_owner_map ]; then
    DOZE_UIDS=$(dumpsys deviceidle whitelist 2>/dev/null | awk -F, '/^(system|user),/ && $3 >= 10000 {print $3}' | sort -u | tr '\n' ' ')
    if [ -n "$DOZE_UIDS" ]; then
        "$HELPER" $DOZE_UIDS 2>/dev/null || true
    fi
    DS_UIDS=$(cmd netpolicy list restrict-background-whitelist 2>/dev/null | tr -cs '0-9' ' ' | awk '{for(i=1;i<=NF;i++) if($i>=10000) print $i}' | sort -u | tr '\n' ' ')
    if [ -n "$DS_UIDS" ]; then
        "$HELPER" --happy $DS_UIDS 2>/dev/null || true
    fi
fi
