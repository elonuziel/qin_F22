#!/system/bin/sh
MODDIR=${0%/*}

# Wait until boot finishes and package manager is ready
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
i=0
while ! pm path com.qin.gestures >/dev/null 2>&1 && [ "$i" -lt 30 ]; do
    sleep 1
    i=$((i + 1))
done
sleep 2

APK_PATH=$(pm path com.qin.gestures 2>/dev/null | head -n 1 | sed 's/^package://')
if [ -z "$APK_PATH" ] || [ ! -f "$APK_PATH" ]; then
    exit 0
fi

# Ensure WRITE_SETTINGS, CALL_PHONE, GET_USAGE_STATS, and POST_NOTIFICATIONS are granted
appops set com.qin.gestures WRITE_SETTINGS allow 2>/dev/null || true
appops set com.qin.gestures GET_USAGE_STATS allow 2>/dev/null || true
pm grant com.qin.gestures android.permission.CALL_PHONE 2>/dev/null || true
pm grant com.qin.gestures android.permission.POST_NOTIFICATIONS 2>/dev/null || true

# Ensure our AccessibilityService is enabled (preserving all other services)
if [ ! -f "$MODDIR/.a11y_init_done" ]; then
    SVC="com.qin.gestures/com.qin.gestures.QinGesturesService"
    CUR=$(settings get secure enabled_accessibility_services 2>/dev/null)
    case ":$CUR:" in
        *":$SVC:"*) ;;
        *)
            if [ -z "$CUR" ] || [ "$CUR" = "null" ]; then
                settings put secure enabled_accessibility_services "$SVC"
            else
                settings put secure enabled_accessibility_services "$CUR:$SVC"
            fi
            ;;
    esac
    settings put secure accessibility_enabled 1
    touch "$MODDIR/.a11y_init_done"
fi

# Kill any stale daemon instance
pkill -f "qin_edge_daemon" 2>/dev/null || true

# Launch zero-interference InputMonitor spy daemon in a respawn loop
(
    while true; do
        APK_PATH=$(pm path com.qin.gestures 2>/dev/null | head -n 1 | sed 's/^package://')
        if [ -z "$APK_PATH" ] || [ ! -f "$APK_PATH" ]; then
            sleep 10
            continue
        fi
        CLASSPATH="$APK_PATH" /system/bin/app_process /system/bin --nice-name=qin_edge_daemon com.qin.gestures.daemon.EdgeSwipeDaemon >/dev/null 2>&1
        sleep 3
    done
) &
