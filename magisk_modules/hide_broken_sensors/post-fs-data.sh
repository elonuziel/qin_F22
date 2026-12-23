#!/system/bin/sh
MODDIR=${0%/*}
SRC="$MODDIR/sensors.mt6768.so"
DST="/vendor/lib64/hw/sensors.mt6768.so"

STOCK_SHA="7e0058fba31fad529ffe628c3cf0bfee907d767f7b327212cf4b8dfa040523b2"
PATCHED_SHA="64baaaa8461df0a8e50c29f39dd01cbfc9f36cfaedb8dacb1bb29711b4d06ac1"

if [ -f "$SRC" ] && [ -f "$DST" ]; then
  CUR_DST_SHA="$(sha256sum "$DST" 2>/dev/null | awk '{print $1}')"
  CUR_SRC_SHA="$(sha256sum "$SRC" 2>/dev/null | awk '{print $1}')"
  if [ "$CUR_DST_SHA" = "$STOCK_SHA" ] && [ "$CUR_SRC_SHA" = "$PATCHED_SHA" ]; then
    CTX="$(ls -Z "$DST" | awk '{print $1}')"
    if [ -n "$CTX" ]; then
      chcon "$CTX" "$SRC" 2>/dev/null || chcon u:object_r:vendor_file:s0 "$SRC" 2>/dev/null
    else
      chcon u:object_r:vendor_file:s0 "$SRC" 2>/dev/null
    fi
    chmod 644 "$SRC"
    mount -o bind "$SRC" "$DST"
  fi
fi
