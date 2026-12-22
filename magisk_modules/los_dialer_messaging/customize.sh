#!/system/bin/sh
# Magisk installer script for Qin F22 Pro (DumberOS 21 / Android 14 arm64)

SKIPUNZIP=0

STOCK_LIB_SHA="102b690192160dd8a6995979a1a4b38c7dd867be6d013ac5ad5c7a1be4e107ab"
OLD_PATCHED_LIB_SHA="afe2b114ab7c377fbac87fcaa681815e966b306725ae0cb66a7f156783daea80"
PATCHED_LIB_SHA="557e2762b5658a6c46006622e94fd9170e754cd6923e525d99563120107edd54"
STOCK_SV_SHA="05a08230e8021276baecddc7d50e9d47055519fd45e6eb34f486209434215096"
PATCHED_SV_SHA="0d657b389050af067f012673c74f9533043860533aa40597f4c424ccfbef6c39"
OLD_MOD="/data/adb/modules/los_dialer_messaging"

ui_print "================================================"
ui_print " Qin F22 Pro All-in-One LOS Dialer & Audio Fix"
ui_print "================================================"

if [ "$API" != "34" ]; then
  abort "! Android 14 (API 34) required. Detected API: $API"
fi
if [ "$ARCH" != "arm64" ]; then
  abort "! arm64 device required. Detected ARCH: $ARCH"
fi

# Preserve state flags across upgrades/re-flashes
for f in .prev_disable_voice_call_in .created_disable_tel_earpiece; do
  if [ -f "$OLD_MOD/$f" ] && [ ! -f "$MODPATH/$f" ]; then
    cp "$OLD_MOD/$f" "$MODPATH/$f"
  fi
done

# 1. Verify .replace markers for Dialer & Messaging (hides stale DumberOS oat/ files)
ui_print "- Installing official LineageOS 21 Dialer & Messaging"
touch "$MODPATH/system/product/priv-app/Dialer/.replace"
touch "$MODPATH/system/product/app/messaging/.replace"

# 2. Check libaudiopolicymanagerdefault.so before applying audioserver crash fix
CUR_LIB_SHA="$(sha256sum /system/lib64/libaudiopolicymanagerdefault.so 2>/dev/null | awk '{print $1}')"
if [ "$CUR_LIB_SHA" = "$STOCK_LIB_SHA" ] || [ "$CUR_LIB_SHA" = "$OLD_PATCHED_LIB_SHA" ] || [ "$CUR_LIB_SHA" = "$PATCHED_LIB_SHA" ]; then
  ui_print "- Verified libaudiopolicymanagerdefault.so hash; applying call recording crash fix"
  if [ ! -f "$MODPATH/.prev_disable_voice_call_in" ]; then
    PREV_VCI="$(getprop persist.sys.phh.disable_voice_call_in)"
    echo "${PREV_VCI:-true}" > "$MODPATH/.prev_disable_voice_call_in"
  fi
  setprop persist.sys.phh.disable_voice_call_in false
  if command -v resetprop >/dev/null 2>&1; then
    resetprop -p persist.sys.phh.disable_voice_call_in false 2>/dev/null || true
  fi
else
  ui_print "! WARNING: libaudiopolicymanagerdefault.so hash mismatch!"
  ui_print "!   Found: $CUR_LIB_SHA"
  ui_print "!   Skipping audioserver patch & disable_voice_call_in change to avoid crashes."
  rm -rf "$MODPATH/system/lib64"
fi

# 3. Speaker fix part A: disable DumberOS -18 dB VolumeGainMap patch
if [ -d /metadata/phh ] || mkdir -p /metadata/phh 2>/dev/null; then
  if [ ! -f /metadata/phh/disable_tel_earpiece ] && [ ! -f "$MODPATH/.created_disable_tel_earpiece" ]; then
    touch "$MODPATH/.created_disable_tel_earpiece"
  fi
  touch /metadata/phh/disable_tel_earpiece
  chown system:system /metadata/phh/disable_tel_earpiece 2>/dev/null || true
  chmod 644 /metadata/phh/disable_tel_earpiece 2>/dev/null || true
  ui_print "- Disabled -18 dB VolumeGainMap attenuation (/metadata/phh/disable_tel_earpiece)"
else
  ui_print "! WARNING: Could not access /metadata/phh; skipped disable_tel_earpiece"
fi

# 4. Speaker fix part B: verify SpeechVol_AudioParam.xml before enabling bind-mount
CUR_SV_SHA="$(sha256sum /vendor/etc/audio_param/SpeechVol_AudioParam.xml 2>/dev/null | awk '{print $1}')"
if [ "$CUR_SV_SHA" = "$STOCK_SV_SHA" ] || [ "$CUR_SV_SHA" = "$PATCHED_SV_SHA" ]; then
  ui_print "- Verified SpeechVol_AudioParam.xml hash; raising speaker max step to 0 dB"
else
  ui_print "! WARNING: SpeechVol_AudioParam.xml hash mismatch ($CUR_SV_SHA)"
  ui_print "!   Skipping SpeechVol bind-mount for safety."
  rm -f "$MODPATH/SpeechVol_AudioParam.xml"
fi

# 5. Mark BCR Magisk module for removal if installed
if [ -d /data/adb/modules/com.chiller3.bcr ]; then
  touch /data/adb/modules/com.chiller3.bcr/remove
  ui_print "- Marked BCR Magisk module for removal on reboot"
fi

# 6. Clear stale package cache so Android rescans the new LineageOS signing keys
rm -rf /data/system/package_cache/* 2>/dev/null || true
ui_print "- Cleared package_cache"

# 7. Set permissions and SELinux contexts
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
if [ -f "$MODPATH/SpeechVol_AudioParam.xml" ]; then
  set_perm "$MODPATH/SpeechVol_AudioParam.xml" 0 0 0644 u:object_r:vendor_configs_file:s0
fi
if [ -f "$MODPATH/system/lib64/libaudiopolicymanagerdefault.so" ]; then
  set_perm "$MODPATH/system/lib64/libaudiopolicymanagerdefault.so" 0 0 0644 u:object_r:system_lib_file:s0
fi

ui_print "- Done! Reboot now."
ui_print "- Note: Google Phone & Google Messages will be removed/disabled"
ui_print "  and default roles set once after first boot."
ui_print "- Unlock the phone once after reboot before tapping Record."