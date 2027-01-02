# Qin F22 Pro (DumberOS 21 / Android 14) — Fixes, Modules & Field Guide

A reproducible log, source repository, and step-by-step guide for fixing daily-driver issues on the **DUOQIN F22 Pro** running **DumberOS 21** (LineageOS 21 / Android 14 GSI, `21.0-20261215-UNOFFICIAL-vanilla31`, VNDK 31, Magisk `31.1`).

Built so anyone — or future-me — can understand **what broke**, **why it broke**, **how each fix works**, and **how to rebuild or continue from here**.

---

## Repository Map

```text
├── README.md                          # This guide
├── CHANGELOG.md                       # Chronological log (including dead-ends & bug fixes)
├── .github/workflows/
│   ├── build-bpf-netmaps-fix.yml      # Validates & packages bpf_netmaps_fix Magisk zip on GH Actions
│   ├── build-qin-gestures.yml         # Builds the app and bundles tracked Magisk module zips on app releases
│   ├── build-enable-doze.yml          # Packages enable_doze Magisk zip on GH Actions
│   ├── build-hide-broken-sensors.yml  # Validates & packages hide_broken_sensors Magisk zip on GH Actions
│   ├── build-power-lock-in-call.yml   # Validates & packages power_lock_in_call Magisk zip on GH Actions
│   ├── build-wifi-mac-rand.yml        # Builds WifiMacRandOverlay.apk + Magisk zip on GH Actions
│   └── build-dialer-module.yml        # Verifies, patches & zips los_dialer_messaging on GH Actions
├── apps/
│   ├── qin_gestures/                  # Pure Java Android 14 app + root InputMonitor spy daemon
│   └── wifi_mac_rand_overlay/         # Pure XML static RRO APK enabling connected Wi-Fi MAC randomization
├── magisk_modules/
│   ├── bpf_netmaps_fix/               # Magisk in-place APEX patcher for BpfNetMaps + NetworkStats (v2.0)
│   ├── qin_gestures/                  # Magisk wrapper for F22 Toolkit (v2.7)
│   ├── enable_doze/                   # Magisk whiteout + mobile_data_always_on=0 + BPF Doze/Data Saver allowlist (v1.3)
│   ├── hide_broken_sensors/           # Magisk in-place patcher hiding broken ApFusion sensors (v1.0)
│   ├── power_lock_in_call/            # Magisk in-place services.jar patcher: in-call Power lock + sw481dp zoom-out (v2.0)
│   ├── wifi_mac_rand/                 # Static product RRO APK enabling connected Wi-Fi MAC randomization (v1.0)
│   └── los_dialer_messaging/          # Magisk wrapper for Dialer/SMS/CallRec/Speaker fix (v1.1)
├── scripts/
│   ├── patch_audiopolicy.py           # SHA-256-verified 3-byte patcher for libaudiopolicymanagerdefault.so
│   ├── patch_libnetworkstats.py       # SHA-256-verified 2-insn patcher reading stats_map_A without clearing
│   ├── patch_sensors.py               # SHA-256-verified 6-branch patcher for sensors.mt6768.so
│   ├── patch_service_connectivity.py  # SHA-256-verified Step A + B patcher for service-connectivity.jar
│   ├── patch_services_power.py        # SHA-256-verified patcher disabling Power-button endCall() in services.jar
│   ├── patch_services_zoom.py         # SHA-256-verified TaskFragment.computeConfigResourceOverrides() zoom-out fix
│   ├── check-gsi-compat.ps1           # Offline compatibility checker for newer DumberOS GSI images (.img/.img.gz)
│   ├── build_bpf_doze_allow.py        # Builds 2 KB static ARM64 bpf_doze_allow ELF for enable_doze v1.3
│   └── build-local.ps1                # Local Windows builder/packager (POSIX zip paths)
├── flashing-guide/                    # Part 1: Windows backup, BROM & DumberOS flashing guide + verified preloader
│   ├── README.md
│   ├── LICENSE
│   ├── THIRD_PARTY_NOTICES.md
│   ├── docs/                          # PARTITION_REFERENCE, POST_INSTALL, TROUBLESHOOTING
│   ├── preloader/                     # Verified preloader_agn_1244ro_mt6769s_mx6432.bin + SHA256SUMS.txt
│   └── scripts/                       # check_vbmeta.py, flash_helper.ps1, make_misc_flag.py, verify_backup.py
├── docs/
│   ├── 00-install-guide.md            # Start here: step-by-step install, why, verify & rollback
│   ├── 01-dialer-messaging-call-recording.md
│   ├── 02-rotation-and-edge-back.md
│   ├── 03-battery-drain/
│   │   ├── BATTERY_DRAIN_FIX_LOG.md
│   │   ├── openwrt_before_20261221.txt
│   │   ├── rollback.sh
│   │   └── snapshots/
│   ├── 05-hide-broken-sensors.md
│   ├── 06-bpf-netmaps-stats-bug.md    # BpfNetMaps EINVAL (22) root cause + Step A/B resolution log
│   ├── 07-rom-update-checklist.md     # Checklist for verifying modules after a new ROM/GSI update
│   ├── 08-wifi-mac-randomization.md   # Factory-zeroed NVRAM MAC + WifiResOverlay fix (wifi_mac_rand v1.0)
│   └── backup-manifest.md             # Exact inventory & SHA-256 checksums for cloud backup
└── _local_cloud_backup/               # (gitignored) Private/large backups ready for cloud storage
```

---

## Device Baseline

| Property | Value |
| --- | --- |
| Device | DUOQIN F22 Pro (`AGN_1244RO_MT6769S_MX6432`, `mt6768` / `mt6769`) |
| Architecture | `tdgsi_arm64_ab`, `arm64-v8a`, `ro.vndk.version=31` |
| Screen | `640×960` @ `320 dpi` (`320×480 dp`, font scale `1.28×`) |
| ROM | `DumberOS` (`lineage_vanilla31`, Android 14 / SDK 34, `21.0-20261215-UNOFFICIAL-vanilla31`) |
| Root | Magisk `31.1` (`31100`) |
| Battery | `charge_full ≈ 2,946 mAh`, healthy (`charge_full_design=294000` is a driver typo) |

---

## Quick Start

- **Backing up stock ROM / flashing DumberOS from scratch (Part 1)?** Follow **[flashing-guide/README.md](flashing-guide/README.md)** (includes verified preloader, BROM/fastbootd steps, and Windows scripts).
- **Installing fixes & modules on an already-flashed phone (Part 2)?** Follow the step-by-step guide: **[docs/00-install-guide.md](docs/00-install-guide.md)** (covers *what*, *why*, *how*, verification, and rollback in order).
- **Checking your local/cloud backup?** See **[docs/backup-manifest.md](docs/backup-manifest.md)** and run `powershell -ExecutionPolicy Bypass -File .\scripts\verify-backup.ps1`.
- **Checking a newer DumberOS GSI image before flashing?** Run `powershell -ExecutionPolicy Bypass -File .\scripts\check-gsi-compat.ps1 -ImagePath "C:\path\to\dumber_os-new.img.gz"`.

## What Was Fixed (Quick Index)

### 1. Dialer, Messaging, Native Call Recording & Speakerphone Gain (`v1.1`)
- **Full write-up:** [docs/01-dialer-messaging-call-recording.md](docs/01-dialer-messaging-call-recording.md)
- **Module:** `magisk_modules/los_dialer_messaging/`
- **Problems solved:**
  - Replaced DumberOS-patched Dialer & Messaging (`dumber.chat` popups) with official LineageOS 21 APKs.
  - Added `com.android.shell:incall_2rows` fabricated overlay via `service.sh` so the **Record / Add call / Hold** row shows on `320×480 dp`.
  - Enabled `persist.sys.phh.disable_voice_call_in=false` for hardware two-way call recording (`VOICE_CALL`).
  - Fixed `audioserver` `SIGABRT` crash **and** v1.0's silent-call bug using a verified 3-byte branch patch at `0x609F4` in `libaudiopolicymanagerdefault.so` (forces AOSP's built-in pre-S HW Rx patch path).
  - Removed DumberOS's `-18 dB` software attenuation (`/metadata/phh/disable_tel_earpiece`) and raised `SpeechVol_AudioParam.xml` speaker top step from `-4 dB` to `0 dB` (`+22 dB` total vs stock DumberOS!).
- **Gotcha:** Unlock user 0 once after reboot before tapping **Record** (Android CE storage requirement).

### 2. F22 Toolkit — Gestures, App Lock, Auto Zoom-Out, Quota Sync & System Health (`v2.7`)
- **Full write-up:** [docs/02-rotation-and-edge-back.md](docs/02-rotation-and-edge-back.md)
- **Source & Module:** `apps/qin_gestures/` + `magisk_modules/qin_gestures/`
- **Root cause:** DumberOS's `SystemUI.apk` compiles `NavigationBarControllerImpl.createNavigationBar(...)` to a no-op stub, which kills **both** the floating rotate button **and** SystemUI's `EdgeBackGestureHandler` (and prevents Launcher3 corner-assistant gestures). Additionally, Launcher3's **Hidden & protected apps** lock only runs inside Launcher3's UI, so notifications, deep links, share intents, Recents, and direct unlocks bypass it.
- **Solution:** A lightweight pure-Java accessibility app + root `app_process` `[Gesture Monitor] edge-swipe` spy daemon providing:
  - Bottom-left animated tilt-to-rotate suggestion button (works without a software navbar).
  - Zero-interference left/right edge-back swipe (vertical scrolling & taps pass through).
  - Bottom-corner diagonal swipe → Assistant (tuned to win over Launcher3's `swipe-up`, default `Gemini overlay`).
  - Multi-button keypad long-press bindings (apps, assistants, contacts, numbers; short presses replay cleanly).
  - Number-key `0–9` speed dial (Home screen only by default, or everywhere except Dialer).
  - OS-wide **Protected App Lock** with a built-in app picker (`applock_manual_json`), synchronous `TYPE_ACCESSIBILITY_OVERLAY` shield, `BiometricPrompt`, configurable relock policy, and optional Launcher3 `trust_apps_db` sync (off by default to avoid double prompts).
  - **Per-App Auto Zoom-Out** (`auto_zoom_packages_json`) for apps like Better Rail that break under DumberOS's split-brain per-task `213 dpi` override: cleanly toggles `wm density 213` (configurable `213`/`240`/`260`/`280`) only while selected apps are open (keeping `font_scale=1.28`) and resets to `320 dpi` on exit/screen-off.
  - **Shared 100 GB Data Quota Sync** (`DataQuotaManager`, `QuotaTileService`): two-way LAN sync with the companion [we826-t2-openwrt-4g-il](https://github.com/elonuziel/we826-t2-openwrt-4g-il) router (`http://192.168.1.1/cgi-bin/sim-quota`, optional `Authorization: Bearer <token>`). Pushes **cellular-only** usage (excluding metered WE826 Wi-Fi; automatic `/proc/net/dev` fallback for DumberOS's broken `BpfNetMaps`), shows combined usage + daily pace in the app card and Quick Settings tile, and fires alerts at `75% / 90% / 95%`.

### 3. Standby Battery Drain Optimization (2.16%/hr → 0.87%/hr screen-off)
- **Full write-up:** [docs/03-battery-drain/BATTERY_DRAIN_FIX_LOG.md](docs/03-battery-drain/BATTERY_DRAIN_FIX_LOG.md)
- **Module:** `magisk_modules/enable_doze/` (`v1.3`, flashable zip built by GitHub Actions on `doze-v*` tags)
- **Rollback script:** [docs/03-battery-drain/rollback.sh](docs/03-battery-drain/rollback.sh)
- **Key fix:** `TrebleDisableAutoPowerModes.apk` completely disabled Doze and App Standby on DumberOS. Hiding it with a Magisk `c 0,0` whiteout node (`enable_doze`), compiling WhatsApp (`speed-profile`), trimming Doze whitelists, disabling always-on radio scans (and enforcing `mobile_data_always_on=0` on boot via `service.sh`), seeding `DOZABLE_MATCH` (`0x4`) + `HAPPY_BOX_MATCH` (`0x1`) in `map_netd_uid_owner_map` via `bpf_doze_allow` (now kept strictly as an automatic fallback when `bpf_netmaps_fix` isn't active), and tuning OpenWrt DTIM/RA intervals cut overnight screen-off drain from `2.16%/hr` down to `~0.32–0.44%/hr` while keeping microG push working inside unplugged Battery Saver + Deep Doze.

### 4. Broken Virtual Fusion Sensors (`hide_broken_sensors` `v1.0`)
- **Full write-up:** [docs/05-hide-broken-sensors.md](docs/05-hide-broken-sensors.md)
- **Module & patcher:** `magisk_modules/hide_broken_sensors/` + `scripts/patch_sensors.py`
- **Root cause:** The Qin F22 Pro has no physical gyroscope or magnetometer (`/dev/sensorlist` reports `virtual_gyro` and `NULL`), yet `sensors.mt6768.so` still advertises 6 dependent `ApFusion` sensors (`ORIENTATION`, `GRAVITY`, `LINEARACCEL`, `ROTATION_VECTOR`, `GAME_ROTATION_VECTOR`, `GEOMAGNETIC_ROTATION_VECTOR`) that fail with `handle: 1 not found` and emit constant zeros.
- **Solution:** A SHA-256-verified Magisk module that patches the device's own `sensors.mt6768.so` in-place (6 single-instruction `b` skips inside `SensorList::initSensorList()`, zero vendor binaries redistributed), leaving the 11 working sensors intact.

### 5. Red Power Button Direct Lock & Unified `services.jar` Fixes (`key_power_button_action=0` + `power_lock_in_call` `v2.0`)
- **Full write-up:** [docs/02-rotation-and-edge-back.md](docs/02-rotation-and-edge-back.md)
- **Module & patcher:** `magisk_modules/power_lock_in_call/` + `scripts/patch_services_power.py`
- **Root causes:**
  - Inside apps, DumberOS routes a short press of the red `POWER` key (`mtk-kpd`, scancode `116`) to **Home** before `switch (mShortPressOnPowerBehavior)`, controlled by the hidden `LineageSettings.System` key `key_power_button_action`.
  - During calls, `PhoneWindowManager.interceptPowerKeyDown()` ignores `mIncallPowerBehavior=sleep` and unconditionally calls `TelecomManager.endCall()` when `isRinging() || isInCall()`.
- **Solutions:**
  - Set `content insert --uri content://lineagesettings/system --bind name:s:key_power_button_action --bind value:i:0` (persisted in `lineagesettings.db`, immediate effect, no reboot/module needed).
  - Flash `power_lock_in_call` `v2.0` — SHA-256-verified in-place patch on the device's own `/system/framework/services.jar` (`classes2.dex+0x45f454`: `38001500` → `28150000`, `goto -> 0x002d; nop` + `classes3.dex` `sw481dp` zoom-out fix), verified with ART `dex2oat64 --compiler-filter=verify`, with `c 0,0` whiteouts on stale `oat/arm64/services.*` files. Skips `endCall()` for both active and incoming ringing calls.

### 6. `BpfNetMaps` & `NetworkStats` Fix (`bpf_netmaps_fix` `v2.0`)
- **Full write-up:** [docs/06-bpf-netmaps-stats-bug.md](docs/06-bpf-netmaps-stats-bug.md)
- **Module & patchers:** `magisk_modules/bpf_netmaps_fix/` + `scripts/patch_service_connectivity.py` + `scripts/patch_libnetworkstats.py`
- **Root cause:** This `4.19.191` kernel rejects `BPF_MAP_UPDATE_ELEM` with `-EINVAL (-22)` for every `BPF_MAP_TYPE_ARRAY` index `>= 1`. `BpfNetMaps.initBpfMaps()` aborts at `key = 1` before opening the remaining 5 BPF maps, and `swapActiveStatsMap()` fails every poll, leaving `UID stats`, `UID tag stats`, and *Settings → Mobile data usage* at `0 MB`.
- **Solution (18 bytes total, paired all-or-nothing bind mount over `/apex/com.android.tethering/`):**
  - **Step A (`service-connectivity.jar`):** skip `updateEntry(1, 0)` in `initBpfMaps()` (`dex+0x6e924`) and return immediately from `swapActiveStatsMap()` (`dex+0x6f468`). All 6 BPF maps initialize natively (including work-profile `20xxx` UIDs and `sUidPermissionMap`), stopping `EINVAL (22)` logcat spam.
  - **Step B (`libnetworkstats.so` + `service-connectivity.jar`):** `parseBpfNetworkStatsDetail()` always reads `sStatsMapA` (`0x02721c`) and skips `BpfMap::clear()` (`0x0272f8`), while `NetworkStatsFactory.readNetworkStatsDetail()` (`dex+0xc0532`) replaces `mPersistSnapshot` instead of `combineAllValues()`. `Xt stats`, `UID stats`, `UID tag stats`, and persisted `/data/misc/apexdata/com.android.tethering/netstats/` history files work natively with zero double-counting.
  - `enable_doze/service.sh` automatically skips `bpf_doze_allow` when `bpf_netmaps_fix` `v1.0`/`v2.0` is active (kept only as fallback).
- **Rollback:** `touch /data/adb/bpf_netmaps_fix.disable` + reboot.

### 7. Wi-Fi MAC Churn & Connected MAC Randomization (`wifi_mac_rand` `v1.0`)
- **Full write-up:** [docs/08-wifi-mac-randomization.md](docs/08-wifi-mac-randomization.md)
- **Source & Module:** `apps/wifi_mac_rand_overlay/` + `magisk_modules/wifi_mac_rand/`
- **Root causes:** Stock `nvdata.bin` ships with zeroed `APCFG/APRDEB/WIFI` MAC bytes (`0x04..0x09`), so `wlan_drv_gen4m` rotates `00:08:22:xx:xx:xx` on every boot and Wi-Fi toggle (`DHCPNAK: address in use` on OpenWrt), while `/vendor/overlay/WifiResOverlay/WifiResOverlay.apk` sets `config_wifi_connected_mac_randomization_supported=false` and hides the Wi-Fi Privacy selector even though `wlanSetMacAddress` works natively.
- **Solution:** Static product RRO APK (`com.qin.wifi.macrand.overlay`, priority `200`, built by [`build-wifi-mac-rand.yml`](.github/workflows/build-wifi-mac-rand.yml)) overriding `bool/config_wifi_connected_mac_randomization_supported` to `true`.

### 8. Flashing Guide & Local Backups
- **Part 1 — Flashing & Rooting Guide:** [flashing-guide/README.md](flashing-guide/README.md) (Windows backup, BROM preloader, `fastbootd`, DumberOS flashing, troubleshooting).
- **Backup Manifest:** [docs/backup-manifest.md](docs/backup-manifest.md) tracks checksums for `_local_cloud_backup/` (full MTK stock dump, personal app-data backups, signing key, latest built zips).

---

## Building & Releasing with GitHub Actions

### `qin_gestures` (100% from source — zero secrets needed)
- Every push to `main` touching app or module sources builds the app and module bundle via [`.github/workflows/build-qin-gestures.yml`](.github/workflows/build-qin-gestures.yml).
- Pushing a tag like `gestures-v2.7` publishes one **GitHub Release** containing the app APK, its Magisk zip, and zips for every tracked module: `bpf_netmaps_fix`, `enable_doze`, `hide_broken_sensors`, `los_dialer_messaging`, `power_lock_in_call`, and `wifi_mac_rand`, plus `SHA256SUMS.txt`. The Wi-Fi overlay APK is included as well.
- The Dialer/Messaging zip is copied from the existing checksum-verified `dialer-v1.1` release because its upstream APKs and stock library are intentionally not stored in the repository. The extra local-only modules under `_local_cloud_backup/` (including `profiles_trust_fix`) are not part of the tracked release build.
- The module bundle is attached only to app releases (`gestures-v*`); the individual module workflows remain available for their own module tags. Tagging/publishing is still an explicit release action.
- To add the modules to an existing app release, manually run **Build Qin Gestures + All Magisk Modules** on `main` and enter that release's tag (for example `gestures-v2.5`) as `release_tag`. This adds module assets without replacing the existing app assets.
- **Signing keystore secrets (configured for seamless upgrades):** the repo stores `_local_cloud_backup/keys/debug.keystore` as encrypted GitHub Actions secrets:
  - `QIN_GESTURES_KEYSTORE_B64` (base64 of the keystore file)
  - `QIN_GESTURES_KEYSTORE_PASS`, `QIN_GESTURES_KEY_ALIAS`, `QIN_GESTURES_KEY_PASS`
  *(If unset on a fork, CI falls back to an ephemeral debug keystore per run.)*

### `bpf_netmaps_fix` & `power_lock_in_call` & `hide_broken_sensors` (zero secrets needed)
- Every push to `main` touching a module or its patcher script validates `sh -n` + `py_compile` and packages the flashable zip + `SHA256SUMS.txt`:
  - [`build-bpf-netmaps-fix.yml`](.github/workflows/build-bpf-netmaps-fix.yml) (releases on `bpf-v*` tags)
  - [`build-power-lock-in-call.yml`](.github/workflows/build-power-lock-in-call.yml) (releases on `power-v*` tags)
  - [`build-hide-broken-sensors.yml`](.github/workflows/build-hide-broken-sensors.yml) (releases on `sensors-v*` tags)

### `enable_doze` (zero secrets needed)
- Every push to `main` touching `magisk_modules/enable_doze/` validates scripts and packages `qin_f22_enable_doze_<ver>.zip` via [`.github/workflows/build-enable-doze.yml`](.github/workflows/build-enable-doze.yml).
- Pushing a tag like `doze-v1.0` publishes a **GitHub Release** with the zip and `SHA256SUMS.txt`.

### `los_dialer_messaging` (requires external third-party APKs + stock `.so`)
- Because LineageOS APKs and the stock system library shouldn't be redistributed in git, [`.github/workflows/build-dialer-module.yml`](.github/workflows/build-dialer-module.yml) runs on `workflow_dispatch` or `dialer-v*` tags, downloads the files from URLs you provide (via inputs or secrets `LOS_DIALER_APK_URL`, `LOS_MESSAGING_APK_URL`, `STOCK_AUDIOPOLICY_SO_URL`), **verifies exact SHA-256 checksums**, runs `scripts/patch_audiopolicy.py`, and packages the flashable zip.
- You can also keep the prebuilt zip solely in `_local_cloud_backup/releases/` or configure the 3 secrets above and push tag `dialer-v1.1` when ready.

### Building Locally on Windows
```powershell
# Package both modules using _local_cloud_backup/ inputs (writes to _local_cloud_backup/releases/)
powershell -ExecutionPolicy Bypass -File .\scripts\build-local.ps1 -Target all

# Rebuild qin_gestures from source with an Android SDK + JDK 17
powershell -ExecutionPolicy Bypass -File .\scripts\build-local.ps1 -Target gestures -JavaHome "C:\path\to\jdk17" -SdkRoot "C:\path\to\Android\Sdk"

# Patch a stock libaudiopolicymanagerdefault.so standalone
python .\scripts\patch_audiopolicy.py stock.so patched.so
```

---

## Where to Continue From Here (Open Items / Ideas)

1. **Ear-check call loudness & earpiece comfort** at `0 dB` speaker step (`SpeechVol_AudioParam.xml`).
2. **Standby Wi-Fi wakeups (`WLAN timeout` / `SPM:122 wlan0`):** main remaining screen-off wakeup source (~1h 12m over 12h 39m screen-off after Round 2 tuning).
3. **Secondary Wi-Fi RSSI roaming threshold:** optional Magisk overlay on `com.android.wifi.resources` if you want smarter auto-connect thresholds instead of toggling manually.
4. **DumberOS `Aperture.apk` shutter button:** previously noted `android:visibility="gone"` inside DumberOS's stock `Aperture.apk` — unrelated to `RUN_ANY_IN_BACKGROUND`.
5. **Configure `dialer-v1.1` CI secrets (optional):** add `LOS_DIALER_APK_URL`, `LOS_MESSAGING_APK_URL`, and `STOCK_AUDIOPOLICY_SO_URL` in GitHub → Settings → Secrets if you want GitHub Actions to build `los_dialer_messaging` automatically on `dialer-v*` tags.
6. **If a newer DumberOS build drops:** run `scripts/check-gsi-compat.ps1 -ImagePath <new.img>` first, re-verify SHA-256s of `libaudiopolicymanagerdefault.so`, `services.jar`, and `SpeechVol_AudioParam.xml` before updating `scripts/patch_audiopolicy.py`, `scripts/patch_services_power.py`, and `customize.sh`, and re-check whether `NavigationBarControllerImpl.createNavigationBar` is still stubbed (and whether `key_power_button_action=0` still applies).
7. **Live call check:** confirm pressing the red `POWER` button locks/sleeps the screen during both an active call and an incoming ringing call with `power_lock_in_call` `v2.0`.

---

## Safety & Verification Checklist Before Editing / Pushing

- Keep `_local_cloud_backup/` (and any local `mtkclient/` clone) **gitignored** (upload `_local_cloud_backup/` only to private cloud storage).
- Never commit phone numbers, call recordings, `dialer_msg_data_bak.tar.gz`, Wi-Fi SSIDs/router IPs, `nvram.bin`/`proinfo.bin`, or signing keystores.
- When releasing a new module version, bump `version` & `versionCode` in `module.prop`, update `CHANGELOG.md`, commit, and push the matching tag (`gestures-v*` or `dialer-v*`).
