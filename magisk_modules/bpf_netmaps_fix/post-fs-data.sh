#!/system/bin/sh
MODDIR=${0%/*}
SRC_JAR="$MODDIR/service-connectivity.jar"
DST_JAR="/apex/com.android.tethering/javalib/service-connectivity.jar"
SRC_SO="$MODDIR/libnetworkstats.so"
DST_SO="/apex/com.android.tethering/lib64/libnetworkstats.so"
LOG="/data/adb/bpf_netmaps_fix.log"
DISABLE="/data/adb/bpf_netmaps_fix.disable"
OAT_BASE="apex@com.android.tethering@javalib@service-connectivity.jar@classes"

STOCK_JAR_SHA="adb3e23e94bf5f34abab798b62c0369b0f4fb1de573bd7409d8db0111336221c"
PATCHED_JAR_SHA="c6524285561cca8c12d362e5ede73a3ff695f60826fb780b17645c9300ca42b6"

STOCK_SO_SHA="a978bddca1649122406c8723148901db82000d3e8e86de1899929b21f9a70ba8"
PATCHED_SO_SHA="ee02186dd302309b604951bb4ed6335518546b3dbc136c8462288e619eacb865"

log() {
  echo "$(date '+%Y-%m-%d %H:%M:%S' 2>/dev/null || echo boot) $1" >> "$LOG" 2>/dev/null
}

: > "$LOG" 2>/dev/null

if [ -f "$DISABLE" ]; then
  log "SKIP: disable flag present ($DISABLE)"
  exit 0
fi

if [ ! -f "$SRC_JAR" ] || [ ! -f "$SRC_SO" ]; then
  log "SKIP: missing patched source file(s)"
  exit 0
fi

if [ ! -f "$DST_JAR" ] || [ ! -f "$DST_SO" ]; then
  log "SKIP: missing APEX target file(s) (apex not mounted at post-fs-data time?)"
  exit 0
fi

CUR_SRC_JAR="$(sha256sum "$SRC_JAR" 2>/dev/null | awk '{print $1}')"
CUR_SRC_SO="$(sha256sum "$SRC_SO" 2>/dev/null | awk '{print $1}')"
CUR_DST_JAR="$(sha256sum "$DST_JAR" 2>/dev/null | awk '{print $1}')"
CUR_DST_SO="$(sha256sum "$DST_SO" 2>/dev/null | awk '{print $1}')"

# All-or-nothing paired check: never mount only one of the two!
if [ "$CUR_SRC_JAR" != "$PATCHED_JAR_SHA" ] || [ "$CUR_SRC_SO" != "$PATCHED_SO_SHA" ]; then
  log "SKIP: src SHA mismatch jar=$CUR_SRC_JAR so=$CUR_SRC_SO"
  exit 0
fi

if [ "$CUR_DST_JAR" = "$PATCHED_JAR_SHA" ] && [ "$CUR_DST_SO" = "$PATCHED_SO_SHA" ]; then
  log "OK: both v2.0 files already bind-mounted"
  exit 0
fi

if [ "$CUR_DST_JAR" != "$STOCK_JAR_SHA" ] || [ "$CUR_DST_SO" != "$STOCK_SO_SHA" ]; then
  log "SKIP: dst SHA mismatch jar=$CUR_DST_JAR so=$CUR_DST_SO"
  exit 0
fi

CTX_JAR="$(ls -Z "$DST_JAR" 2>/dev/null | awk '{print $1}')"
chcon "${CTX_JAR:-u:object_r:system_file:s0}" "$SRC_JAR" 2>/dev/null || chcon u:object_r:system_file:s0 "$SRC_JAR" 2>/dev/null
chmod 644 "$SRC_JAR" 2>/dev/null

CTX_SO="$(ls -Z "$DST_SO" 2>/dev/null | awk '{print $1}')"
chcon "${CTX_SO:-u:object_r:system_lib_file:s0}" "$SRC_SO" 2>/dev/null || chcon u:object_r:system_lib_file:s0 "$SRC_SO" 2>/dev/null
chmod 644 "$SRC_SO" 2>/dev/null

# Remove stale cached odex/vdex if odrefresh regenerated them for the stock jar
rm -f "/data/dalvik-cache/arm64/${OAT_BASE}."* 2>/dev/null || true
rm -f "/data/misc/apexdata/com.android.art/dalvik-cache/arm64/${OAT_BASE}."* 2>/dev/null || true

if ! mount -o bind "$SRC_JAR" "$DST_JAR" 2>>"$LOG"; then
  log "ERROR: mount -o bind failed for service-connectivity.jar"
  exit 0
fi

if ! mount -o bind "$SRC_SO" "$DST_SO" 2>>"$LOG"; then
  umount "$DST_JAR" 2>/dev/null || true
  log "ERROR: mount -o bind failed for libnetworkstats.so (rolled back jar)"
  exit 0
fi

log "OK: bind-mounted v2.0 service-connectivity.jar (ctx=${CTX_JAR:-default}) + libnetworkstats.so (ctx=${CTX_SO:-default})"
