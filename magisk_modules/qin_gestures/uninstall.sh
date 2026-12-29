#!/system/bin/sh
# Stop daemon
pkill -f "qin_edge_daemon" 2>/dev/null || true

# Ensure display density is restored to stock if an auto zoom-out app was active
wm density reset 2>/dev/null || true

# Remove only our entry from enabled_accessibility_services (preserve Bitwarden, BankIdKeyService, etc.)
cur=$(settings get secure enabled_accessibility_services 2>/dev/null)
if [ -n "$cur" ] && [ "$cur" != "null" ]; then
    new=$(echo "$cur" | tr ':' '\n' | grep -v '^com\.qin\.gestures/' | paste -sd ':' -)
    if [ -n "$new" ]; then
        settings put secure enabled_accessibility_services "$new"
    else
        settings delete secure enabled_accessibility_services
    fi
fi
