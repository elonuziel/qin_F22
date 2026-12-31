#!/system/bin/sh
# Magisk installer script for F22 Toolkit — services.jar Fixes (v2.0)
# Patches a copy of the device's own /system/framework/services.jar in-place
# after verifying exact SHA-256, so zero system/vendor binaries are redistributed.
#
# Combines two commutative patches:
#   1. classes2.dex: PhoneWindowManager.interceptPowerKeyDown() skips endCall()
#      so the red POWER button always locks during active & ringing calls.
#   2. classes3.dex: TaskFragment.computeConfigResourceOverrides() stops clamping
#      zoomed-out fullscreen tasks back to sw320dp (fixes sw481dp w481dp h679dp).
#
# Accepts stock (900706d4...), v1.0 (a1e5a3a8...), or v2.0 (e4bf0830...).

SKIPUNZIP=0

STOCK_PATH="/system/framework/services.jar"
DEST="$MODPATH/system/framework/services.jar"
OAT_DIR="$MODPATH/system/framework/oat/arm64"

STOCK_SHA="900706d4c743cf3f8f5116280d0077eb22eb92c96b61f21f7a88dbe5d02a2bbc"
V1_SHA="a1e5a3a8c7ff71e8c7daea1334bcfa03425bcabee34504409fffb4e8f0f68c85"
V2_SHA="e4bf0830f340e4810d572e04eb7f680816d2dfe363ce40bc1da9d2719a303410"

patch_bytes() {
  # $1 = decimal byte offset, $2 = byte count, $3 = printf escape sequence
  printf "$3" | dd of="$DEST" bs=1 seek="$1" count="$2" conv=notrunc 2>/dev/null \
    || abort "! Failed writing $2 bytes at offset $1"
}

apply_power_lock_patch() {
  # PhoneWindowManager.interceptPowerKeyDown (classes2.dex, code_off=0x45f414):
  #   0x0018 (dex 0x45f454): if-eqz v0, -> 0x002d (38 00 15 00) -> goto -> 0x002d; nop (28 15 00 00)
  patch_bytes 15551416 4 '\x28\x15\x00\x00'
  # classes2.dex Adler-32 checksum (offset 0xa75764 + 0x08)
  patch_bytes 10966892 4 '\xe5\x6b\xe9\x2b'
  # classes2.dex SHA-1 signature (offset 0xa75764 + 0x0c)
  patch_bytes 10966896 20 '\xc9\x3a\xb2\xb7\x50\xe3\x8a\x03\xc2\x23\x36\xa4\x9b\x2f\xe1\xe3\x7c\x1d\xc8\xd0'
  # ZIP local file header & central directory CRC-32 for classes2.dex
  patch_bytes 10966854 4 '\x65\xb6\x1b\xb4'
  patch_bytes 25351362 4 '\x65\xb6\x1b\xb4'
}

apply_sw481dp_zoom_patch() {
  # TaskFragment.computeConfigResourceOverrides (classes3.dex, code_off=0x146d50):
  #   0x146fc6: skip parent screenWidthDp clamp
  #   0x146ffe: skip parent screenHeightDp clamp
  #   0x147090: check inOutConfig.densityDpi != 0 for smallestScreenWidthDp
  patch_bytes 23017050 3 '\x28\x0b\x00'
  patch_bytes 23017106 3 '\x28\x0b\x00'
  patch_bytes 23017252 3 '\x52\x14\xca'
  patch_bytes 23017256 1 '\x38'
  patch_bytes 23017258 5 '\x18\x00\x00\x00\x00'
  patch_bytes 23017264 3 '\x00\x00\x00'
  patch_bytes 23017268 5 '\x00\x00\x00\x00\x00'
  patch_bytes 23017274 5 '\x00\x00\x00\x00\x00'
  # classes3.dex Adler-32 checksum + SHA-1 signature
  patch_bytes 21677724 24 '\xe2\x1e\x73\xc1\x4a\x1e\xd5\x3e\x37\x89\x38\x0b\x26\xbc\xbd\xc8\xbf\x93\x50\xb1\xb9\x40\x0c\x37'
  # ZIP local file header & central directory CRC-32 for classes3.dex
  patch_bytes 21677686 4 '\xed\x4b\x1c\xb3'
  patch_bytes 25351420 4 '\xed\x4b\x1c\xb3'
}

ui_print "===================================================="
ui_print " F22 Toolkit — services.jar Fixes (v2.0)"
ui_print " In-Call Power Lock + sw481dp Zoom-Out"
ui_print "===================================================="

if [ "$API" != "34" ]; then
  abort "! Android 14 (API 34) required. Detected API: $API"
fi
if [ "$ARCH" != "arm64" ]; then
  abort "! arm64 device required. Detected ARCH: $ARCH"
fi
if [ ! -f "$STOCK_PATH" ]; then
  abort "! Missing $STOCK_PATH"
fi

mkdir -p "$(dirname "$DEST")" || abort "! Failed to create target dir"

CUR_SHA="$(sha256sum "$STOCK_PATH" 2>/dev/null | awk '{print $1}')"
if [ "$CUR_SHA" = "$V2_SHA" ]; then
  ui_print "- Already at v2.0 (power lock + sw481dp zoom-out)"
  cp "$STOCK_PATH" "$DEST" || abort "! Failed to copy $STOCK_PATH"
elif [ "$CUR_SHA" = "$V1_SHA" ]; then
  ui_print "- Upgrading v1.0 -> v2.0 (adding sw481dp zoom-out patch)"
  cp "$STOCK_PATH" "$DEST" || abort "! Failed to copy $STOCK_PATH"
  apply_sw481dp_zoom_patch
  NEW_SHA="$(sha256sum "$DEST" 2>/dev/null | awk '{print $1}')"
  if [ "$NEW_SHA" != "$V2_SHA" ]; then
    rm -f "$DEST"
    abort "! Post-patch SHA-256 mismatch! got=$NEW_SHA expected=$V2_SHA"
  fi
  ui_print "- Patched services.jar to v2.0 (SHA-256 verified)"
elif [ "$CUR_SHA" = "$STOCK_SHA" ]; then
  ui_print "- Verified stock services.jar SHA-256"
  cp "$STOCK_PATH" "$DEST" || abort "! Failed to copy $STOCK_PATH"
  apply_power_lock_patch
  MID_SHA="$(sha256sum "$DEST" 2>/dev/null | awk '{print $1}')"
  if [ "$MID_SHA" != "$V1_SHA" ]; then
    rm -f "$DEST"
    abort "! Post-power-patch SHA-256 mismatch! got=$MID_SHA expected=$V1_SHA"
  fi
  apply_sw481dp_zoom_patch
  NEW_SHA="$(sha256sum "$DEST" 2>/dev/null | awk '{print $1}')"
  if [ "$NEW_SHA" != "$V2_SHA" ]; then
    rm -f "$DEST"
    abort "! Post-patch SHA-256 mismatch! got=$NEW_SHA expected=$V2_SHA"
  fi
  ui_print "- Patched services.jar to v2.0 (both fixes, SHA-256 verified)"
else
  abort "! Unexpected services.jar SHA-256: $CUR_SHA (expected stock $STOCK_SHA, v1.0 $V1_SHA, or v2.0 $V2_SHA)"
fi

# Verify bytecode with ART dex2oat before touching OAT whiteouts
if [ -x /apex/com.android.art/bin/dex2oat64 ]; then
  ui_print "- Verifying patched services.jar with ART dex2oat64..."
  TMP_OAT="/data/local/tmp/verify_services_v2.odex"
  TMP_VDEX="/data/local/tmp/verify_services_v2.vdex"
  rm -f "$TMP_OAT" "$TMP_VDEX"
  if ! /apex/com.android.art/bin/dex2oat64 \
      --dex-file="$DEST" \
      --dex-location="/system/framework/services.jar" \
      --oat-file="$TMP_OAT" \
      --compiler-filter=verify \
      --instruction-set=arm64 >/data/local/tmp/verify_services_v2.log 2>&1; then
    ui_print "! dex2oat64 verify failed:"
    cat /data/local/tmp/verify_services_v2.log | head -n 20
    rm -f "$TMP_OAT" "$TMP_VDEX" "$DEST"
    abort "! Refusing to install unverified services.jar"
  fi
  rm -f "$TMP_OAT" "$TMP_VDEX" /data/local/tmp/verify_services_v2.log
  ui_print "- ART dex2oat64 verification passed"
fi

# Whiteout stale precompiled OAT/VDEX/ART + fsverity metadata so system_server
# loads our patched services.jar instead of the stock precompiled image.
mkdir -p "$OAT_DIR" || abort "! Failed to create $OAT_DIR"
for f in services.art services.art.fsv_meta services.odex services.odex.fsv_meta services.vdex services.vdex.fsv_meta; do
  rm -f "$OAT_DIR/$f"
  mknod "$OAT_DIR/$f" c 0 0 || abort "! Failed creating whiteout for $f"
done

# Clear any cached dalvik entry for services.jar
rm -f /data/dalvik-cache/arm64/system@framework@services.jar@classes.* 2>/dev/null || true

set_perm "$DEST" 0 0 0644 u:object_r:system_file:s0
set_perm "$MODPATH/uninstall.sh" 0 0 0755

ui_print "- Installed services.jar v2.0 (in-call lock + sw481dp zoom) + OAT whiteouts."
ui_print "- Reboot to apply."
