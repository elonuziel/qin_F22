#!/system/bin/sh
# Keep mobile_data_always_on disabled across reboots (Settings default is 1)
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
sleep 2

if [ "$(settings get global mobile_data_always_on 2>/dev/null)" != "0" ]; then
    settings put global mobile_data_always_on 0 2>/dev/null || true
fi
