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

# 2. Populate map_netd_uid_owner_map with DOZABLE_MATCH (0x4) for official
#    system + user Doze-whitelisted UIDs >= 10000 (works around PHH BpfNetMaps
#    leaving sUidOwnerMap == null on Linux 4.19.191, which otherwise blocks
#    microG 10156 & Etar 10212 inside Deep Doze).
HELPER="$MODDIR/bpf_doze_allow"
if [ -x "$HELPER" ] && [ -e /sys/fs/bpf/netd_shared/map_netd_uid_owner_map ]; then
    UIDS=$(dumpsys deviceidle whitelist 2>/dev/null | awk -F, '/^(system|user),/ && $3 >= 10000 {print $3}' | sort -u | tr '\n' ' ')
    if [ -n "$UIDS" ]; then
        "$HELPER" $UIDS 2>/dev/null || true
    fi
fi
