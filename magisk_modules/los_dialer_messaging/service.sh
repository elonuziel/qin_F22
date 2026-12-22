#!/system/bin/sh
MODDIR=${0%/*}

# Wait until boot finishes and system services are ready
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
i=0
while ! pm list packages android >/dev/null 2>&1 && [ "$i" -lt 30 ]; do
    sleep 1
    i=$((i + 1))
done
sleep 3

# 1. Always ensure 2-row in-call button overlay exists and is enabled (Record/Add/Hold row)
if ! cmd overlay list com.android.dialer 2>/dev/null | grep -q "incall_2rows"; then
    cmd overlay fabricate --target com.android.dialer --name incall_2rows com.android.dialer:integer/incall_num_rows 0x10 2
fi
cmd overlay enable --user 0 com.android.shell:incall_2rows

# 2. One-time cleanup of old Google apps & setting default DIALER/SMS roles
if [ ! -f "$MODDIR/.cleanup_done" ]; then
    # Set official LineageOS Dialer & Messaging as defaults first
    cmd role add-role-holder --user 0 android.app.role.DIALER com.android.dialer 2>/dev/null || true
    cmd role add-role-holder --user 0 android.app.role.SMS com.android.messaging 2>/dev/null || true

    # Uninstall Google Phone / Messages (fallback to --user 0 uninstall or disable if system app)
    for pkg in com.google.android.dialer com.google.android.apps.messaging; do
        if pm list packages "$pkg" 2>/dev/null | grep -q "^package:${pkg}$"; then
            pm uninstall "$pkg" >/dev/null 2>&1 || \
            pm uninstall --user 0 "$pkg" >/dev/null 2>&1 || \
            pm disable-user --user 0 "$pkg" >/dev/null 2>&1 || true
        fi
    done

    # Re-ensure roles after cleanup
    cmd role add-role-holder --user 0 android.app.role.DIALER com.android.dialer 2>/dev/null || true
    cmd role add-role-holder --user 0 android.app.role.SMS com.android.messaging 2>/dev/null || true

    touch "$MODDIR/.cleanup_done"
fi