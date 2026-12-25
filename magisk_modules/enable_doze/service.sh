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

# 2. Populate map_netd_uid_owner_map (works around PHH BpfNetMaps leaving
#    sUidOwnerMap == null on Linux 4.19.191):
#    - DOZABLE_MATCH (0x4): official system + user Doze-whitelisted UIDs >= 10000
#      so Deep Doze doesn't block microG (10156), Etar (10212), etc.
#    - HAPPY_BOX_MATCH (0x1): official Data Saver-whitelisted UIDs >= 10000
#      so Battery Saver's enable_datasaver=true (bw_data_saver REJECT) doesn't
#      block microG (10156) or WhatsApp (10228) while unplugged.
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
