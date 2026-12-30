#!/system/bin/sh
# Magisk installer script for Qin F22 BpfNetMaps + NetworkStats Fix (Step A + B, v2.0)
# Patches copies of the device's own service-connectivity.jar and libnetworkstats.so
# after verifying exact SHA-256, so zero system/APEX binaries are redistributed.

SKIPUNZIP=0

STOCK_JAR_PATH="/apex/com.android.tethering/javalib/service-connectivity.jar"
STOCK_SO_PATH="/apex/com.android.tethering/lib64/libnetworkstats.so"
DEST_JAR="$MODPATH/service-connectivity.jar"
DEST_SO="$MODPATH/libnetworkstats.so"
OAT_DIR="$MODPATH/system/framework/oat/arm64"
OAT_BASE="apex@com.android.tethering@javalib@service-connectivity.jar@classes"

STOCK_JAR_SHA="adb3e23e94bf5f34abab798b62c0369b0f4fb1de573bd7409d8db0111336221c"
STEP_A_JAR_SHA="c3cd52e0a7192b471600416337849c375911bbae4a26154cb873154a45272c62"
PATCHED_JAR_SHA="c6524285561cca8c12d362e5ede73a3ff695f60826fb780b17645c9300ca42b6"

STOCK_SO_SHA="a978bddca1649122406c8723148901db82000d3e8e86de1899929b21f9a70ba8"
PATCHED_SO_SHA="ee02186dd302309b604951bb4ed6335518546b3dbc136c8462288e619eacb865"

patch_bytes() {
  # $1 = file, $2 = decimal byte offset, $3 = byte count, $4 = printf escape sequence
  printf "$4" | dd of="$1" bs=1 seek="$2" count="$3" conv=notrunc 2>/dev/null \
    || abort "! Failed writing $3 bytes at offset $2 in $1"
}

ui_print "================================================"
ui_print " Qin F22 BpfNetMaps + NetworkStats Fix (v2.0)"
ui_print "================================================"

if [ "$API" != "34" ]; then
  abort "! Android 14 (API 34) required. Detected API: $API"
fi
if [ "$ARCH" != "arm64" ]; then
  abort "! arm64 device required. Detected ARCH: $ARCH"
fi
if [ ! -f "$STOCK_JAR_PATH" ] || [ ! -f "$STOCK_SO_PATH" ]; then
  abort "! Missing target file(s) under /apex/com.android.tethering/"
fi

# --- 1. Patch service-connectivity.jar (Step A + Step B) ---
CUR_JAR_SHA="$(sha256sum "$STOCK_JAR_PATH" 2>/dev/null | awk '{print $1}')"
if [ "$CUR_JAR_SHA" = "$PATCHED_JAR_SHA" ]; then
  ui_print "- service-connectivity.jar already at v2.0 SHA-256"
  cp "$STOCK_JAR_PATH" "$DEST_JAR" || abort "! Failed to copy $STOCK_JAR_PATH"
elif [ "$CUR_JAR_SHA" = "$STOCK_JAR_SHA" ] || [ "$CUR_JAR_SHA" = "$STEP_A_JAR_SHA" ]; then
  if [ "$CUR_JAR_SHA" = "$STEP_A_JAR_SHA" ]; then
    ui_print "- Upgrading service-connectivity.jar from v1.0 (Step A) to v2.0"
  else
    ui_print "- Verified stock service-connectivity.jar SHA-256"
  fi
  cp "$STOCK_JAR_PATH" "$DEST_JAR" || abort "! Failed to copy $STOCK_JAR_PATH"

  # Step A.1: BpfNetMaps.initBpfMaps() (dex+0x6e924): skip updateEntry(key=1, 0)
  patch_bytes "$DEST_JAR" 468092 4 '\x28\x0c\x00\x00'
  # Step A.2: BpfNetMaps.swapActiveStatsMap() (dex+0x6f468): return-void; nop
  patch_bytes "$DEST_JAR" 470976 4 '\x0e\x00\x00\x00'
  # Step B.1: NetworkStatsFactory.readNetworkStatsDetail() (dex+0xc0532):
  #           iput-object v3, v7, mPersistSnapshot; nop; nop; nop
  patch_bytes "$DEST_JAR" 802954 10 '\x5b\x73\xad\x0a\x00\x00\x00\x00\x00\x00'

  # classes.dex Adler-32 checksum (dex_off=15192 + 8)
  patch_bytes "$DEST_JAR" 15200 4 '\x78\x37\x27\x2a'
  # classes.dex SHA-1 signature (dex_off=15192 + 12)
  patch_bytes "$DEST_JAR" 15204 20 '\xa3\x4d\xe6\xf9\x2c\x78\xfd\xe4\x2a\x40\x4c\xd8\x69\xa6\x4d\xe2\xb6\xaa\xaf\x55'
  # ZIP local file header CRC-32 for classes.dex
  patch_bytes "$DEST_JAR" 15164 4 '\xaf\xa7\x48\x00'
  # ZIP central directory CRC-32 for classes.dex
  patch_bytes "$DEST_JAR" 1713576 4 '\xaf\xa7\x48\x00'

  NEW_JAR_SHA="$(sha256sum "$DEST_JAR" 2>/dev/null | awk '{print $1}')"
  if [ "$NEW_JAR_SHA" != "$PATCHED_JAR_SHA" ]; then
    rm -f "$DEST_JAR"
    abort "! Post-patch service-connectivity.jar SHA-256 mismatch! got=$NEW_JAR_SHA"
  fi
  ui_print "- Patched service-connectivity.jar (v2.0 SHA-256 verified)"
else
  abort "! Unexpected service-connectivity.jar SHA-256: $CUR_JAR_SHA"
fi

# --- 2. Patch libnetworkstats.so (Step B) ---
CUR_SO_SHA="$(sha256sum "$STOCK_SO_PATH" 2>/dev/null | awk '{print $1}')"
if [ "$CUR_SO_SHA" = "$PATCHED_SO_SHA" ]; then
  ui_print "- libnetworkstats.so already at v2.0 SHA-256"
  cp "$STOCK_SO_PATH" "$DEST_SO" || abort "! Failed to copy $STOCK_SO_PATH"
elif [ "$CUR_SO_SHA" = "$STOCK_SO_SHA" ]; then
  ui_print "- Verified stock libnetworkstats.so SHA-256"
  cp "$STOCK_SO_PATH" "$DEST_SO" || abort "! Failed to copy $STOCK_SO_PATH"

  # Step B.2: parseBpfNetworkStatsDetail @ 0x2721c: cbz w4, #0x27234 -> b #0x27228 (always sStatsMapA)
  patch_bytes "$DEST_SO" 160284 4 '\x03\x00\x00\x14'
  # Step B.3: parseBpfNetworkStatsDetail @ 0x272f8: movi v0.2d, #0 -> b #0x2738c (skip BpfMap::clear)
  patch_bytes "$DEST_SO" 160504 4 '\x25\x00\x00\x14'

  NEW_SO_SHA="$(sha256sum "$DEST_SO" 2>/dev/null | awk '{print $1}')"
  if [ "$NEW_SO_SHA" != "$PATCHED_SO_SHA" ]; then
    rm -f "$DEST_JAR" "$DEST_SO"
    abort "! Post-patch libnetworkstats.so SHA-256 mismatch! got=$NEW_SO_SHA"
  fi
  ui_print "- Patched libnetworkstats.so (v2.0 SHA-256 verified)"
else
  rm -f "$DEST_JAR"
  abort "! Unexpected libnetworkstats.so SHA-256: $CUR_SO_SHA"
fi

# Verify patched bytecode with ART dex2oat before installing OAT whiteouts
if [ -x /apex/com.android.art/bin/dex2oat64 ]; then
  ui_print "- Verifying patched service-connectivity.jar with ART dex2oat64..."
  TMP_OAT="/data/local/tmp/verify_service_connectivity.odex"
  TMP_VDEX="/data/local/tmp/verify_service_connectivity.vdex"
  rm -f "$TMP_OAT" "$TMP_VDEX"
  if ! /apex/com.android.art/bin/dex2oat64 \
      --dex-file="$DEST_JAR" \
      --dex-location="$STOCK_JAR_PATH" \
      --oat-file="$TMP_OAT" \
      --compiler-filter=verify \
      --instruction-set=arm64 >/data/local/tmp/verify_service_connectivity.log 2>&1; then
    ui_print "! dex2oat64 verify failed:"
    cat /data/local/tmp/verify_service_connectivity.log | head -n 20
    rm -f "$TMP_OAT" "$TMP_VDEX" "$DEST_JAR" "$DEST_SO"
    abort "! Refusing to install unverified service-connectivity.jar"
  fi
  rm -f "$TMP_OAT" "$TMP_VDEX" /data/local/tmp/verify_service_connectivity.log
  ui_print "- ART dex2oat64 verification passed"
fi

# Whiteout stale precompiled OAT/VDEX + fsverity metadata in /system/framework/oat/arm64/
mkdir -p "$OAT_DIR" || abort "! Failed to create $OAT_DIR"
for ext in odex odex.fsv_meta vdex vdex.fsv_meta; do
  rm -f "$OAT_DIR/${OAT_BASE}.$ext"
  mknod "$OAT_DIR/${OAT_BASE}.$ext" c 0 0 || abort "! Failed creating whiteout for ${OAT_BASE}.$ext"
done

# Clear any cached dalvik/artd entries for service-connectivity.jar
rm -f "/data/dalvik-cache/arm64/${OAT_BASE}."* 2>/dev/null || true
rm -f "/data/misc/apexdata/com.android.art/dalvik-cache/arm64/${OAT_BASE}."* 2>/dev/null || true

set_perm "$DEST_JAR" 0 0 0644 u:object_r:system_file:s0
set_perm "$DEST_SO" 0 0 0644 u:object_r:system_lib_file:s0
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755

ui_print "- Installed BpfNetMaps + NetworkStats Fix (v2.0) + OAT whiteouts."
ui_print "- Emergency disable flag: touch /data/adb/bpf_netmaps_fix.disable"
ui_print "- Reboot to apply."
