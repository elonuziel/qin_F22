# 07 — ROM / GSI Update Checklist (For Next Agent)

Use this checklist whenever a new **DumberOS / LineageOS GSI** build is released for the **DUOQIN F22 Pro** (current baseline: `dumber_os-20261215-vanilla31`, Android 14 / API 34, Linux `4.19.191`).

---

## 1. Before Flashing (Offline)

1. Run the offline compatibility checker against the new `.img` or `.img.gz`:
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\check-gsi-compat.ps1 -ImagePath "C:\path\to\dumber_os-new.img.gz"
   ```
   - Exit `0`: all baseline SHA-256 checks match.
   - Exit `1`: warnings only (review flagged modules after flashing).
   - Exit `2`: critical mismatch (`los_dialer_messaging`, `power_lock_in_call`, or API version changed) — **disable flagged module(s) before updating**.
2. Back up current state before flashing (active boot image, `/data/adb/modules/`, and confirm `_local_cloud_backup/` is current).
3. If `com.android.tethering.capex` changed, `bpf_netmaps_fix` `v2.0` will safely skip bind-mounting (SHA-256 guard in `post-fs-data.sh`), and `enable_doze/service.sh` will automatically fall back to `bpf_doze_allow`. You can also disable it explicitly with `touch /data/adb/bpf_netmaps_fix.disable`.

---

## 2. Per-Module Compatibility Checks

| Module / Setting | Baseline Target & SHA-256 | What to Check in New ROM | Action if Changed |
| --- | --- | --- | --- |
| **`bpf_netmaps_fix` (`v2.0`)** | `system/apex/com.android.tethering.capex` (`48c425b3...`)<br>`service-connectivity.jar` (`adb3e23e...`)<br>`libnetworkstats.so` (`a978bddc...`) | 1. Is the `4.19.191` `BPF_MAP_TYPE_ARRAY` index `>= 1` `-EINVAL (22)` bug still present? Test stock first (`dumpsys connectivity trafficcontroller`, `logcat -d \| grep "Failed to swap active stats map"`).<br>2. Extract `service-connectivity.jar` and `libnetworkstats.so` from `com.android.tethering.capex` (`original_apex` → `apex_payload.img`) and compare SHA-256s. | Re-discover DEX & ARM64 offsets (see [06-bpf-netmaps-stats-bug.md](06-bpf-netmaps-stats-bug.md)); update `scripts/patch_service_connectivity.py`, `scripts/patch_libnetworkstats.py`, and `magisk_modules/bpf_netmaps_fix/`; run `dex2oat64 --compiler-filter=verify` before rebooting. |
| **`enable_doze` (`v1.3`)** | `system/product/overlay/TrebleDisableAutoPowerModes.apk` (`6888c015...`) | Is `TrebleDisableAutoPowerModes.apk` still present? Does `mobile_data_always_on` still default to `1`? | Update accepted `STEP_AB_CONNECTIVITY_SHA` in `magisk_modules/enable_doze/service.sh` after updating `bpf_netmaps_fix`. Until then, `bpf_doze_allow` auto-activates as fallback. |
| **`power_lock_in_call` (`v1.0`)** + zoom-out patch | `system/framework/services.jar` (`900706d4...`) | Check if `PhoneWindowManager.interceptPowerKeyDown()` still hardcodes `endCall()` and whether `TaskFragment.computeConfigResourceOverrides()` still clamps `sw481dp`. | Update `scripts/patch_services_power.py`, `scripts/patch_services_zoom.py`, and `magisk_modules/power_lock_in_call/customize.sh` (including OAT whiteouts). |
| **`los_dialer_messaging` (`v1.1`)** | `system/lib64/libaudiopolicymanagerdefault.so` (`102b6901...`)<br>`Dialer.apk` (`908e5a3d...`), `messaging.apk` (`e7edb319...`) | Re-verify patch offset `0x609F4` in `libaudiopolicymanagerdefault.so`, `SpeechVol_AudioParam.xml`, `/metadata/phh/disable_tel_earpiece`, and `.replace` markers. | Update `scripts/patch_audiopolicy.py` and rebuild `los_dialer_messaging`. |
| **`hide_broken_sensors` (`v1.0`)** | `/vendor/lib64/hw/sensors.mt6768.so` (`7e0058fb...`) | Vendor partition file — usually untouched by GSI updates. | Only re-check if flashing a vendor/firmware update. |
| **`wifi_mac_rand` (`v1.0`)** | `/system/product/overlay/WifiMacRandOverlay.apk` (static RRO, priority `200`) | Check if `/vendor/overlay/WifiResOverlay/WifiResOverlay.apk` still sets `config_wifi_connected_mac_randomization_supported=false`. | Confirm `cmd overlay lookup com.android.wifi.resources com.android.wifi.resources:bool/config_wifi_connected_mac_randomization_supported` returns `true` and saved Wi-Fi networks use randomized MACs. |
| **`qin_gestures` (`v1.8`)** | `system/system_ext/priv-app/SystemUI/SystemUI.apk` (`c01848b5...`) | No ROM-file patches. Check if `NavigationBarControllerImpl.createNavigationBar(...)` is still stubbed. | Re-grant `GET_USAGE_STATS` / `POST_NOTIFICATIONS` if needed (handled by `service.sh` on boot). Verify `DataQuotaManager` reads native `NetworkStatsManager` (or falls back to `/proc/net/dev`). |
| **Power button direct lock** | `LineageSettings.System` → `key_power_button_action=0` | Check if setting reset during upgrade. | Re-apply: `content insert --uri content://lineagesettings/system --bind name:s:key_power_button_action --bind value:i:0` |

---

## 3. After Flashing — Live Smoke Test Checklist

Run over ADB (note: Wireless Debugging IP may change after reboot):

1. **Boot & Magisk mount status**
   - `getprop sys.boot_completed` → `1`
   - `su -c 'cat /data/adb/bpf_netmaps_fix.log'` → both `service-connectivity.jar` (`u:object_r:system_file:s0`) and `libnetworkstats.so` (`u:object_r:system_lib_file:s0`) bind-mounted (or clean `SKIP` if SHA changed).
   - `su -c 'grep -E "service-connectivity|libnetworkstats" /proc/1/mountinfo /proc/$(pidof system_server)/mountinfo'`
2. **BPF & NetworkStats**
   - `dumpsys connectivity trafficcontroller 2>&1 | grep -c "Exception"` → `0`
   - Verify all 6 maps live (`sConfigurationMap`, `sCookieTagMap`, `sUidOwnerMap`, `sUidPermissionMap`, `sIngressDiscardMap`, `sDataSaverEnabledMap`).
   - `logcat -d | grep -ciE "PHH: Failed initialization BpfMaps|Failed to swap active stats map|BpfNetworkStats|non-monotonic|negative|EINVAL|code 22"` → `0`
   - `dumpsys netstats detail` → non-zero `Xt stats`, `UID stats`, and `UID tag stats` for both `ccmni*` (`type=0`) and `wlan0` (`type=1`).
   - Verify **no double-counting**: back-to-back `dumpsys netstats --poll` flushes `Pending bytes` to `0`, and `UID stats` matches `Xt stats` closely (~99%+).
   - Check `/data/misc/apexdata/com.android.tethering/netstats/` contains `uid.*`, `uid_tag.*`, and `xt.*`.
   - Open `com.android.settings/.Settings$DataUsageSummaryActivity` and confirm both Mobile & Wi-Fi data usage display.
3. **Doze & Push**
   - `settings get global mobile_data_always_on` → `0`
   - Check `sUidOwnerMap` has `10156`/`20156` (microG: `HAPPY_BOX_MATCH DOZABLE_MATCH`), `10212`/`20212` (Etar: `DOZABLE_MATCH`), `10228`/`20228` (WhatsApp: `HAPPY_BOX_MATCH`).
   - Confirm `su -c 'sh -x /data/adb/modules/enable_doze/service.sh'` exits `0` without calling `bpf_doze_allow` when `bpf_netmaps_fix` is active.
4. **Power button, calls, sensors & gestures**
   - Single press of red `POWER` key inside an app locks directly (no Home flash).
   - `POWER` key during active/ringing call locks instead of hanging up.
   - Call recording works (after first unlock of user 0) and speaker loudness is normal.
   - Only the 11 working sensors are exposed.
   - Edge-back, rotate button, auto zoom-out, protected app lock, and WE826 quota tile work.
