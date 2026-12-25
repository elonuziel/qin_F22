#!/system/bin/sh
# Clear any dalvik-cache artifacts generated for the patched services.jar
# so the stock /system/framework/oat/arm64/services.* files are used again.
rm -f /data/dalvik-cache/arm64/system@framework@services.jar@classes.* 2>/dev/null || true
exit 0
