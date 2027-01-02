# Step-by-Step Install & Setup Guide (Qin F22 Pro / DumberOS 21)

This is the end-to-end guide for setting up a **DUOQIN F22 Pro** running **DumberOS 21** (Android 14 / LineageOS 21 GSI) from scratch — covering **what** each step does, **why** it is needed, **how** to apply it, **how** to verify it, and **how** to undo it.

---

## Prerequisites

- **Device:** DUOQIN F22 Pro (`AGN_1244RO_MT6769S_MX6432`, `mt6768` / `mt6769`, `arm64-v8a`, `ro.vndk.version=31`)
- **ROM:** DumberOS `21.0-20261215-UNOFFICIAL-vanilla31` (`AP2A.240905.003`, Android 14 / SDK 34)
- **Root:** Magisk `31.1` (`31100`) installed and working
- **PC tools (for optional ADB steps):** `adb` with USB debugging enabled and root granted to shell (`adb shell su`)

> [!IMPORTANT]
> Make a full stock backup via `mtkclient` **before** flashing any ROM or modifying system files. Never share `nvram.bin`, `nvdata.bin`, `proinfo.bin`, `otp.bin`, or app-data backups — see [backup-manifest.md](backup-manifest.md) and [../flashing-guide/README.md](../flashing-guide/README.md).

---

## Step 1 — Stock Backup & DumberOS Flashing Baseline

- **Why:** Having a full partition dump lets you unbrick the phone or restore IMEI/calibration (`nvram`, `nvdata`, `proinfo`) if anything ever goes wrong.
- **How (high level — full Windows guide in [../flashing-guide/README.md](../flashing-guide/README.md)):**
  1. Install [bkerler/mtkclient](https://github.com/bkerler/mtkclient) + UsbDk (`1.0.22 x64` on Windows).
  2. Dump all stock partitions (including `super.bin`, `boot_a/b`, `vendor_boot_a/b`, `md1img_a/b`, `nvram`, `nvdata`, `nvcfg`, `protect1/2`, `proinfo`, `otp`, `gpt`, `preloader_*`) into `_local_cloud_backup/mtk_backup/stock_backup/`.
  3. Decompress and flash DumberOS `dumber_os-20261215-vanilla31-signed.img.gz`, then patch/install Magisk `31.1`.
  4. Move `_local_cloud_backup/` to private cloud storage (see [backup-manifest.md](backup-manifest.md)) and run:
     ```powershell
     powershell -ExecutionPolicy Bypass -File .\scripts\verify-backup.ps1
     ```

---

## Step 2 — Dialer, Messaging, Call Recording & Speakerphone Fix (`los_dialer_messaging` v1.1)

- **Why:**
  - DumberOS ships patched Dialer/Messaging APKs that trigger broken `dumber.chat` popups.
  - The `320×480 dp` screen hides the second in-call button row (**Record / Add call / Hold**).
  - TrebleDroid sets `persist.sys.phh.disable_voice_call_in=true`, breaking call recording — and flipping it to `false` triggers an `audioserver` `SIGABRT` crash on MT6768 VNDK 31 (and v1.0's early `ret` patch caused silent calls).
  - DumberOS attenuates in-call speakerphone by **`-18 dB`** via `VolumeGainMap`, plus `SpeechVol_AudioParam.xml` caps the max step at `-4 dB` (`-22 dB` total).
- **How to install:**
  1. Get `qin_f22_los_dialer_callrec_speaker_fix_v1.1.zip` (either from your local `_local_cloud_backup/releases/` or built via `.\scripts\build-local.ps1 -Target dialer` — see [README.md](../README.md)).
  2. Copy the zip to the phone (or `adb push`).
  3. Open **Magisk → Modules → Install from storage** and select `qin_f22_los_dialer_callrec_speaker_fix_v1.1.zip`.
  4. Reboot.
  5. **Unlock the phone once after every reboot before tapping Record** (required for Android credential-encrypted storage).
- **What the installer checks automatically:**
  - Aborts cleanly if not Android 14 (`API 34`) / `arm64`.
  - Verifies SHA-256 of `/system/lib64/libaudiopolicymanagerdefault.so` and `/vendor/etc/audio_param/SpeechVol_AudioParam.xml` — skips those patches safely if your ROM build doesn't match.
  - Removes/disables Google Phone & Messages and sets LineageOS Dialer & Messaging as default `DIALER` / `SMS` roles once on first boot.
- **Verify:**
  - Place a test call → **Record / Add call / Hold** row appears, audio is audible on both earpiece and speakerphone, recording produces a non-silent `.amr` file under `/sdcard/Recordings/Call recordings/`, and `audioserver` stays alive.
- **Rollback:**
  - Disable/remove `los_dialer_messaging` in Magisk, optionally run:
    ```sh
    adb shell su -c "setprop persist.sys.phh.disable_voice_call_in true"
    adb shell su -c "cmd overlay disable com.android.shell:incall_2rows"
    adb shell su -c "rm -f /metadata/phh/disable_tel_earpiece"
    ```
  - Reboot.

Details: [01-dialer-messaging-call-recording.md](01-dialer-messaging-call-recording.md).

---

## Step 3 — F22 Toolkit (`qin_gestures` v2.1, Plug-and-Play Modules)

- **Why:**
  - DumberOS's `SystemUI.apk` compiles `NavigationBarControllerImpl.createNavigationBar(...)` to a no-op stub, which kills the tilt-to-rotate suggestion button, left/right edge-back gestures, and Launcher3 corner-assistant swipes.
  - LineageOS Dialer also has no built-in number-key speed-dial UI, and Launcher3's protected apps lock can be bypassed via notifications/deep links.
  - **Plug-and-play by design:** on a **brand-new install**, **all 9 modules start OFF** (zero sensors, overlays, router sync, or callbacks running). Upgrades from `v1.x`/`v2.0` auto-enable your previously configured modules.
- **Which install order? (Pick the path that fits you)**
  - **Option A — App-only (no root / no Magisk required):**
    1. Install `QinGestures-v2.1.apk` from **GitHub → Releases** (`gestures-v2.1`).
    2. Open **F22 Toolkit → Modules** (or **Apply preset…**) and enable only what you want.
    3. Grant **Accessibility** (`F22 Toolkit Service`) and **Modify system settings**.
    - Works without root: Tilt-to-Rotate, Edge-Back *(via fallback touch strips)*, Keypad Long-Press Bindings, Speed Dial, and App Lock *(without Launcher3 DB sync)*.
    - Needs root daemon (`qin_edge_daemon`): zero-interference spy Edge-Back, Corner Swipe → Assistant, Per-App Auto Zoom-Out, Launcher3 sync, `[kernel]` cell fallback, and System Health dashboard/toggles.
  - **Option B — Full setup with Magisk (recommended, either order works!):**
    - **Magisk zip first (easiest):** flash `qin_f22_gestures_rotate_edgeback_v2.1.zip` in Magisk → reboot. It bundles the APK, auto-grants `WRITE_SETTINGS` / `CALL_PHONE` / `GET_USAGE_STATS` / `POST_NOTIFICATIONS`, enables Accessibility, and launches `qin_edge_daemon` on boot.
    - **App first, Magisk later:** also works fine — install the APK anytime, then flash the zip later (same signing key, settings preserved) to add the root daemon & boot persistence.
    - **Optional system-fix Magisk modules (flash independently in any order, reboot once):** `enable_doze` (`v1.3`), `hide_broken_sensors` (`v1.0`), `power_lock_in_call` (`services.jar` `v2.0`), `bpf_netmaps_fix` (`v2.0`), `los_dialer_messaging` (`v1.1`). None of them depend on `F22 Toolkit` being enabled.
- **First-time setup inside *F22 Toolkit*:**
  - Tap **Modules** (or **Apply preset…**: `Minimal (Rotate + Edge-Back)`, `F22 Essentials (no router)`, `All 9 features`).
  - Unused tabs (and the `100 GB Data` Quick Settings tile when `WE826 Data Quota Sync` is off) disappear automatically.
  - Confirm status reads: `Service: Active`, `Modify settings: Granted`, `Edge monitor: Active (monitor)` (when using Magisk).
- **Verify:**
  - With `Tilt-to-Rotate` + `Edge-Back` enabled: tilt phone with auto-rotate off → bottom-left rotate button appears; swipe inward from left/right edge → navigates Back; vertical scroll near edge passes straight through.
  - With `System Health & Toggles` enabled: **System** tab shows live green/red status for all system patches, Doze whitelist (`microG` / `Etar`), `key_power_button_action`, and `mobile_data_always_on`.
  - Swipe diagonally up-inward from bottom corners → opens Assistant; straight-up center swipe → goes Home.
  - `adb shell su -c "dumpsys input"` shows both `[Gesture Monitor] edge-swipe` and `[Gesture Monitor] swipe-up`.
- **Rollback:**
  - Disable/remove `qin_gestures` in Magisk (runs `uninstall.sh`, stops `qin_edge_daemon`, and removes only `com.qin.gestures/` from `enabled_accessibility_services`) and reboot.

Details: [02-rotation-and-edge-back.md](02-rotation-and-edge-back.md).

---

## Step 4 — Standby Battery Drain Fixes (~2.16%/hr → ~0.87%/hr)

- **Why:**
  - DumberOS ships `/system/product/overlay/TrebleDisableAutoPowerModes.apk`, which completely disables **Doze** (`light`/`deep`) and **App Standby** (`mAppIdleEnabled=false`).
  - A fabricated overlay (`com.android.shell:EnableAutoPowerModes`) gets wiped on reboot by Android 14, so a Magisk whiteout node (`c 0,0`) is required instead.
  - Trimming background scan toggles, unnecessary Doze whitelists, and WhatsApp JIT churn cuts overnight screen-off drain by ~60%.
- **How to apply:**
  1. **Re-enable Doze & App Standby persistently (`enable_doze` v1.0 Magisk module):**
     - Download `qin_f22_enable_doze_v1.0.zip` from **GitHub → Releases** (tag `doze-v1.0`) — or build it via `scripts/build-local.ps1 -Target doze`.
     - Open **Magisk → Modules → Install from storage** and select `qin_f22_enable_doze_v1.0.zip` (creates the `c 0,0` whiteout node for `TrebleDisableAutoPowerModes.apk` and clears stale resource cache automatically).
     - *(Alternative manual `adb shell su` creation if not using the zip:)*
       ```sh
       adb shell su -c '
         MOD=/data/adb/modules/enable_doze
         mkdir -p "$MOD/system/product/overlay"
         cat > "$MOD/module.prop" <<EOF
       id=enable_doze
       name=Qin F22 Enable Doze & App Standby
       version=v1.0
       versionCode=100
       author=local
       description=Hides TrebleDisableAutoPowerModes.apk via whiteout node so Doze and App Standby work.
       EOF
         mknod "$MOD/system/product/overlay/TrebleDisableAutoPowerModes.apk" c 0 0
         rm -f /data/resource-cache/*TrebleDisableAutoPowerModes* 2>/dev/null || true
       '
       ```
  2. **Compile WhatsApp AOT (stops JIT/GC CPU churn):**
     ```sh
     adb shell su -c "cmd package compile -m speed-profile -f com.whatsapp"
     ```
  3. **Trim unnecessary Doze whitelists (adjust if you use these apps for push sync):**
     ```sh
     adb shell su -c "cmd deviceidle whitelist -com.dumbermini.apps"
     adb shell su -c "cmd deviceidle whitelist -com.aurora.store"
     ```
  4. **Disable always-on radio scanning & auto-wakeups:**
     ```sh
     adb shell su -c "settings put global wifi_scan_always_enabled 0"
     adb shell su -c "settings put global ble_scan_always_enabled 0"
     adb shell su -c "settings put global mobile_data_always_on 0"
     adb shell su -c "settings put global wifi_wakeup_enabled 0"
     adb shell su -c "settings put global wifi_networks_available_notification_on 0"
     adb shell su -c "settings put global auto_wifi 0"
     ```
  5. **Optional — restrict background run for noisy apps:**
     ```sh
     adb shell su -c "cmd appops set com.facebook.aura RUN_ANY_IN_BACKGROUND ignore"
     ```
     *(Do **not** restrict `org.lineageos.aperture` — it didn't cause the missing shutter button bug.)*
  6. **Reboot.**
- **Verify after reboot:**
  ```sh
  adb shell su -c "dumpsys deviceidle | grep -E 'mLightEnabled|mDeepEnabled'"
  adb shell su -c "dumpsys usagestats | grep -m1 mAppIdleEnabled"
  adb shell su -c "ls /system/product/overlay/TrebleDisableAutoPowerModes.apk"
  ```
  Expect `mLightEnabled=true`, `mDeepEnabled=true`, `mAppIdleEnabled=true`, and `No such file or directory`.
- **Rollback:**
  - Push and run [03-battery-drain/rollback.sh](03-battery-drain/rollback.sh), then reboot.

Details: [03-battery-drain/BATTERY_DRAIN_FIX_LOG.md](03-battery-drain/BATTERY_DRAIN_FIX_LOG.md).

---

## Step 5 — Hide Broken Virtual Fusion Sensors (`hide_broken_sensors` v1.0)

- **Why:** The Qin F22 Pro has no physical gyroscope or magnetometer (`/dev/sensorlist`: `virtual_gyro`, `NULL`), yet `sensors.mt6768.so` still advertises 6 dependent `ApFusion` virtual sensors (`ORIENTATION`, `GRAVITY`, `LINEARACCEL`, `ROTATION_VECTOR`, `GAME_ROTATION_VECTOR`, `GEOMAGNETIC_ROTATION_VECTOR`) that fail with `handle: 1 not found` and always emit `0`.
- **How to install:**
  1. Download `qin_f22_hide_broken_sensors_v1.0.zip` from **GitHub → Releases** (tag `sensors-v1.0`) — or build it locally with `powershell -ExecutionPolicy Bypass -File .\scripts\build-local.ps1 -Target sensors`.
  2. Open **Magisk → Modules → Install from storage** and select the zip. (`customize.sh` patches your device's own `sensors.mt6768.so` in-place after verifying its exact stock SHA-256.)
  3. Reboot.
- **Verify:**
  ```sh
  adb shell su -c "dumpsys sensorservice | head -n 30"
  ```
  Expect `Total 11 h/w sensors, 11 running` with none of the 6 broken fusion sensors listed, and `ACCELEROMETER`, `LIGHT`, `PROXIMITY`, and `DEVICE_ORIENTATION` working normally.
- **Rollback:** Disable/remove `hide_broken_sensors` in Magisk and reboot.

Details: [05-hide-broken-sensors.md](05-hide-broken-sensors.md).

---

## Step 6 (Optional) — OpenWrt Router Wi-Fi Tuning

- **Why:** Reduces Wi-Fi standby wakeups (`WLAN timeout` / `SPM:122 wlan0`) on battery-powered Android phones connected to your home AP.
- **How (on OpenWrt via SSH):**
  ```sh
  uci set wireless.default_radio0.dtim_period='3'
  uci set dhcp.lan.ra_mininterval='600'
  uci set dhcp.lan.ra_maxinterval='1800'
  uci set dhcp.lan.ra_lifetime='5400'
  uci commit wireless
  uci commit dhcp
  /etc/init.d/odhcpd reload
  wifi reload
  ```
- **Rollback:** delete those 4 UCI keys, commit, and reload (see [03-battery-drain/openwrt_before_20261221.txt](03-battery-drain/openwrt_before_20261221.txt)).
