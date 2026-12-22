#!/system/bin/sh
MODDIR=${0%/*}
SRC="$MODDIR/SpeechVol_AudioParam.xml"
DST="/vendor/etc/audio_param/SpeechVol_AudioParam.xml"
if [ -f "$SRC" ] && [ -f "$DST" ]; then
    CTX=$(ls -Z "$DST" | awk '{print $1}')
    if [ -n "$CTX" ]; then
        chcon "$CTX" "$SRC" 2>/dev/null || chcon u:object_r:vendor_configs_file:s0 "$SRC" 2>/dev/null
    else
        chcon u:object_r:vendor_configs_file:s0 "$SRC" 2>/dev/null
    fi
    chmod 644 "$SRC"
    mount -o bind "$SRC" "$DST"
fi