#!/system/bin/sh
# Clean up stale resource-cache idmaps on module removal
rm -f /data/resource-cache/*WifiMacRandOverlay* 2>/dev/null || true
