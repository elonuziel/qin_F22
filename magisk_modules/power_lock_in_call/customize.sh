#!/system/bin/sh
# Magisk installer script for Qin F22 Power Button Always Locks (In-Call Fix, v1.0)
# Patches a copy of the device's own /system/framework/services.jar after verifying
# exact stock SHA-256, so zero system/vendor binaries are redistributed.

SKIPUNZIP=0

STOCK_PATH="/system/framework/services.jar"
DEST="$MODPATH/system/framework/services.jar"
OAT_DIR="$MODPATH/system/framework/oat/arm64"

STOCK_SHA="900706d4c743cf3f8f5116280d0077eb22eb92c96b61f21f7a88dbe5d02a2bbc"
PATCHED_SHA="a1e5a3a8c7ff71e8c7daea1334bcfa03425bcabee34504409fffb4e8f0f68c85"

patch_bytes() {
  # $1 = decimal byte offset, $2 = byte count, $3 = printf escape sequence
  printf "$3" | dd of="$DEST" bs=1 seek="$1" count="$2" conv=notrunc 2>/dev/null \
    || abort "! Failed writing $2 bytes at offset $1"
}

ui_print "================================================"
ui_print " Qin F22 Power Button Always Locks (v1.0)"
ui_print "================================================"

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
if [ "$CUR_SHA" = "$PATCHED_SHA" ]; then
  ui_print "- Already patched (services.jar matches v1.0 SHA-256)"
  cp "$STOCK_PATH" "$DEST" || abort "! Failed to copy $STOCK_PATH"
elif [ "$CUR_SHA" = "$STOCK_SHA" ]; then
  ui_print "- Verified stock services.jar SHA-256"
  cp "$STOCK_PATH" "$DEST" || abort "! Failed to copy $STOCK_PATH"

  # PhoneWindowManager.interceptPowerKeyDown (classes2.dex, code_off=0x45f414):
  #   0x0018 (dex 0x45f454): if-eqz v0, -> 0x002d  (38 00 15 00)
  #                       -> goto -> 0x002d; nop    (28 15 00 00)
  # Skips TelecomManager.endCall() for both active and incoming ringing calls.
  patch_bytes 15551416 4 '\x28\x15\x00\x00'
  # classes2.dex Adler-32 checksum (offset 0xa75764 + 0x08)
  patch_bytes 10966892 4 '\xe5\x6b\xe9\x2b'
  # classes2.dex SHA-1 signature (offset 0xa75764 + 0x0c)
  patch_bytes 10966896 20 '\xc9\x3a\xb2\xb7\x50\xe3\x8a\x03\xc2\x23\x36\xa4\x9b\x2f\xe1\xe3\x7c\x1d\xc8\xd0'
  # ZIP local file header CRC-32 for classes2.dex (0xa75738 + 14)
  patch_bytes 10966854 4 '\x65\xb6\x1b\xb4'
  # ZIP central directory CRC-32 for classes2.dex (0x182d4c2)
  patch_bytes 25351362 4 '\x65\xb6\x1b\xb4'

  NEW_SHA="$(sha256sum "$DEST" 2>/dev/null | awk '{print $1}')"
  if [ "$NEW_SHA" != "$PATCHED_SHA" ]; then
    rm -f "$DEST"
    abort "! Post-patch SHA-256 mismatch! got=$NEW_SHA expected=$PATCHED_SHA"
  fi
  ui_print "- Patched services.jar (SHA-256 verified)"
else
  abort "! Unexpected services.jar SHA-256: $CUR_SHA (expected stock $STOCK_SHA)"
fi

# Verify bytecode with ART dex2oat before touching OAT whiteouts
if [ -x /apex/com.android.art/bin/dex2oat64 ]; then
  ui_print "- Verifying patched services.jar with ART dex2oat64..."
  TMP_OAT="/data/local/tmp/verify_services_power.odex"
  TMP_VDEX="/data/local/tmp/verify_services_power.vdex"
  rm -f "$TMP_OAT" "$TMP_VDEX"
  if ! /apex/com.android.art/bin/dex2oat64 \
      --dex-file="$DEST" \
      --dex-location="/system/framework/services.jar" \
      --oat-file="$TMP_OAT" \
      --compiler-filter=verify \
      --instruction-set=arm64 >/data/local/tmp/verify_services_power.log 2>&1; then
    ui_print "! dex2oat64 verify failed:"
    cat /data/local/tmp/verify_services_power.log | head -n 20
    rm -f "$TMP_OAT" "$TMP_VDEX" "$DEST"
    abort "! Refusing to install unverified services.jar"
  fi
  rm -f "$TMP_OAT" "$TMP_VDEX" /data/local/tmp/verify_services_power.log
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

ui_print "- Installed services.jar patch + OAT whiteouts. Reboot to apply."
