#!/system/bin/sh
# Magisk installer script for Qin F22 Hide Broken Fusion Sensors (v1.0)
# Patches a copy of the device's own /vendor/lib64/hw/sensors.mt6768.so after
# verifying exact stock SHA-256, so zero vendor binaries are redistributed.

SKIPUNZIP=0

STOCK_PATH="/vendor/lib64/hw/sensors.mt6768.so"
DEST="$MODPATH/sensors.mt6768.so"

STOCK_SHA="7e0058fba31fad529ffe628c3cf0bfee907d767f7b327212cf4b8dfa040523b2"
PATCHED_SHA="64baaaa8461df0a8e50c29f39dd01cbfc9f36cfaedb8dacb1bb29711b4d06ac1"

patch_word() {
  # $1 = decimal byte offset, $2 = printf escape sequence for 4 bytes
  printf "$2" | dd of="$DEST" bs=1 seek="$1" count=4 conv=notrunc 2>/dev/null \
    || abort "! Failed writing patch at byte offset $1"
}

ui_print "================================================"
ui_print " Qin F22 Hide Broken Fusion Sensors (v1.0)"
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

# Note: if an older version of this module is currently bind-mounted,
# read the real file hash safely; accept stock or already-patched.
CUR_SHA="$(sha256sum "$STOCK_PATH" 2>/dev/null | awk '{print $1}')"
if [ "$CUR_SHA" = "$PATCHED_SHA" ]; then
  ui_print "- Already patched (sensors.mt6768.so matches v1.0 SHA-256)"
  cp "$STOCK_PATH" "$DEST" || abort "! Failed to copy $STOCK_PATH"
elif [ "$CUR_SHA" = "$STOCK_SHA" ]; then
  ui_print "- Verified stock sensors.mt6768.so SHA-256"
  cp "$STOCK_PATH" "$DEST" || abort "! Failed to copy $STOCK_PATH"

  # Replace `cmp x8, x9` (1f 01 09 eb) before each push_back() in
  # SensorList::initSensorList() with unconditional `b <next_sensor>`.
  patch_word 103984 '\x16\x00\x00\x14'  # 0x19630: ORIENTATION                  -> 0x19688
  patch_word 104528 '\x17\x00\x00\x14'  # 0x19850: GRAVITY                      -> 0x198ac
  patch_word 104708 '\x15\x00\x00\x14'  # 0x19904: LINEARACCEL                  -> 0x19958
  patch_word 104892 '\x16\x00\x00\x14'  # 0x199bc: ROTATION_VECTOR              -> 0x19a14
  patch_word 105068 '\x15\x00\x00\x14'  # 0x19a6c: GAME_ROTATION_VECTOR         -> 0x19ac0
  patch_word 105940 '\x15\x00\x00\x14'  # 0x19dd4: GEOMAGNETIC_ROTATION_VECTOR  -> 0x19e28

  NEW_SHA="$(sha256sum "$DEST" 2>/dev/null | awk '{print $1}')"
  if [ "$NEW_SHA" != "$PATCHED_SHA" ]; then
    rm -f "$DEST"
    abort "! Post-patch SHA-256 mismatch! got=$NEW_SHA expected=$PATCHED_SHA"
  fi
  ui_print "- Patched 6 broken fusion sensors (SHA-256 verified)"
else
  abort "! Unexpected sensors.mt6768.so SHA-256: $CUR_SHA (expected stock $STOCK_SHA)"
fi

set_perm "$DEST" 0 0 0644 u:object_r:vendor_file:s0
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755

ui_print "- Installed bind-mount module. Reboot to apply."
