#!/system/bin/sh
MODDIR=${0%/*}

# Restore previous disable_voice_call_in value if we changed it
if [ -f "$MODDIR/.prev_disable_voice_call_in" ]; then
    PREV_VCI="$(cat "$MODDIR/.prev_disable_voice_call_in")"
    if [ -n "$PREV_VCI" ]; then
        setprop persist.sys.phh.disable_voice_call_in "$PREV_VCI"
        if command -v resetprop >/dev/null 2>&1; then
            resetprop -p persist.sys.phh.disable_voice_call_in "$PREV_VCI" 2>/dev/null || true
        fi
    fi
fi

# Remove disable_tel_earpiece flag only if this module created it
if [ -f "$MODDIR/.created_disable_tel_earpiece" ]; then
    rm -f /metadata/phh/disable_tel_earpiece
fi

# Disable 2-row in-call overlay
cmd overlay disable --user 0 com.android.shell:incall_2rows 2>/dev/null || true

# Clear package cache so DumberOS Dialer & Messaging rescan cleanly on next boot
rm -rf /data/system/package_cache/* 2>/dev/null || true