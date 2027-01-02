# Changelog

Chronological log of investigations, fixes, bugs caught, and module releases for the Qin F22 Pro (DumberOS 21 / Android 14).

---

## 2027-01-02 — Automated DumberOS ROM Compatibility Checker + Repo Reorganization
- Added [`.github/workflows/check-dumberos-update.yml`](.github/workflows/check-dumberos-update.yml) (monthly cron `0 6 1 * *` + manual `workflow_dispatch`) and [`scripts/check_gsi_compat.py`](scripts/check_gsi_compat.py).
  - Resolves the latest `vanilla31-signed.img.gz` from `DumberOS/dumberos_build`, extracts key files offline with `debugfs`, compares SHA-256 hashes against the `20261215` baseline (`libaudiopolicymanagerdefault.so`, `services.jar`, `Dialer.apk`, `messaging.apk`, `TrebleDisableAutoPowerModes.apk`, `com.android.tethering.capex` + inner `service-connectivity.jar` & `libnetworkstats.so`, `SystemUI.apk`), checks `ro.build.version.sdk`, `DumbdroidUpdater.apk`, and `CellBroadcastApp.apk`.
  - Posts a Markdown report as a GitHub Step Summary, uploads Markdown/JSON artifacts, and opens/updates a `[ROM Compat] <tag> (vanilla31)` GitHub Issue labeled `rom-compat`.
- Unpacked Windows flashing guide into `flashing-guide/` (with verified preloader attributed to Mitmachim Top topic 60327), removed `docs/04-flashing-and-backups.md` and redundant local backups/clones, and updated `docs/backup-manifest.md` (`70 files`, verified OK).

## 2027-01-02 — F22 Toolkit `v2.9` (Plain-English System Fixes Health UI)
- Replaced technical names (`bpf_netmaps_fix`, `services.jar`, etc.) with plain-English titles, 1-line descriptions, and clearer status badges (`Active (v2.0)`, `Outdated (v1.0)`, `Not active`, `Turned off · reboot`, `Not installed`) in `MainActivity.java`.
- Added card subtitle explaining that module switches require a reboot while emergency alert voice applies immediately.
- Bumped `AndroidManifest.xml` (`versionCode=19`, `versionName=2.9`), `MainActivity.java` header badge (`v2.9`), `magisk_modules/qin_gestures/module.prop` (`v2.9`, `versionCode=290`), and `README.md`.
- **Verified (CI run `53317787769` in `23 s`):**
  - `QinGestures-v2.9.apk` (`103,144` B, SHA-256 `297f7100e293ed8ffcfa36b54861fe8942a869692efe1956d2030e419d7c1b8e`)
  - `qin_f22_gestures_rotate_edgeback_v2.9.zip` (`102,688` B, SHA-256 `413c9daa8fac476621df6ccf02f1b655f74f7b198614b401c6b9fd9376fb44f2`).
  - Installed live on `192.168.1.180:5555` (`adb install -r`: `Success`; updated `/data/adb/modules/qin_gestures/`).

## 2027-01-02 — F22 Toolkit `v2.8` (Emergency Alert TTS Health Row + Live Toggle)
- Added **Emergency alert TTS** live health row & ON/OFF `Switch` in **System Fixes Health** (below `wifi_mac_rand`):
  - Badges: **`Muted · persist`** (green) when both fabricated RROs (`show_alert_speech_setting=true`, `enable_alert_speech_default=false`) and `/data/adb/service.d/disable_cb_alert_speech.sh` are active, **`Muted`** if active without persistence, or **`Speaking`** (amber) if unmuted.
  - Added `SET_ALERT_SPEECH_MUTE <0|1>` daemon command in `EdgeSwipeDaemon.java` (`ACTION_SET_ALERT_SPEECH_MUTE` in `Prefs.java` / `QinGesturesService.java`, `alertSpeechMuted` / `alertSpeechPersist` in `SystemHealthHelper.java`) to toggle the overlays + boot persistence script **live without rebooting**.
- Bumped `AndroidManifest.xml` (`versionCode=18`, `versionName=2.8`), `MainActivity.java` header badge (`v2.7` → `v2.8`), and `magisk_modules/qin_gestures/module.prop` (`v2.8`, `versionCode=280`).
- **Verified (CI run `53312779692` in `25 s`):**
  - `QinGestures-v2.8.apk` (`103,144` B, SHA-256 `62955e6992c4bcea58528bf1bc96893f7ee44eac3cdd49adfa86cdb7319459b1`)
  - `qin_f22_gestures_rotate_edgeback_v2.8.zip` (`102,258` B, SHA-256 `2d170b0ed2ee5da78a340c5f55885f4bff8abf59b9484742e5aa8b8a99d65013`) — archived to `_local_cloud_backup/releases/`.
  - Installed live (`adb install -r`: `Success`, `versionCode=18`, `versionName=2.8`; persisted APK & `module.prop` to `/data/adb/modules/qin_gestures/` and respawned `qin_edge_daemon`).

## 2027-01-02 — Disable Emergency Alert Speech (TTS) + Boot Persistence
- **Full write-up:** [docs/09-disable-emergency-alert-speech.md](docs/09-disable-emergency-alert-speech.md)
- **Root cause:** On DumberOS 21 / `CellBroadcastApp@AP2A.240905.003` (SIM `42502` IL), `bool/show_alert_speech_setting` is `false` and `bool/enable_alert_speech_default` is `true`, so `CellBroadcastAlertService.openEmergencyAlertNotification()` skips reading `SharedPreferences("enable_alert_speech")` and always passes `ALERT_AUDIO_MESSAGE_BODY` to `CellBroadcastAlertAudio` for `com.google.android.tts` playback.
- **Reboot catch:** After a reboot (`up 1:00`), `OverlayManagerService` purged the fabricated `com.android.shell:cb_*` overlays from `/data/resource-cache/`, causing the 16:34 channel `4370` alert to speak again even though `enable_alert_speech="false"` remained intact.
- **Fix:** Re-applied both fabricated RROs (`cb_show_alert_speech_setting=true`, `cb_enable_alert_speech_default=false`) targeting `CellBroadcastCustomization`, force-stopped `com.android.cellbroadcastreceiver.module`, and installed `/data/adb/service.d/disable_cb_alert_speech.sh` (`755`, matching `/data/adb/modules/los_dialer_messaging/service.sh`) to re-create and enable them on every boot.

## 2026-12-31 — F22 Toolkit `v2.7` (`wifi_mac_rand` Health Row + Magisk Module ON/OFF Toggles)
- Added **`wifi_mac_rand`** (`com.qin.wifi.macrand.overlay` + `config_wifi_connected_mac_randomization_supported=true`) to **System Fixes Health**.
- Added compact per-module **ON/OFF `Switch` toggles** in **System Fixes Health** for all 6 managed Magisk modules (`bpf_netmaps_fix`, `power_lock_in_call`, `enable_doze`, `hide_broken_sensors`, `los_dialer_messaging`, `wifi_mac_rand`) via new allowlisted `SET_MAGISK_MODULE <id> <0|1>` daemon command (creates/removes `/data/adb/modules/<id>/disable` and shows a *"Reboot to apply module changes"* notice).
- Fixed stale header version badge (`v2.5` → `v2.7`).
- Bumped `AndroidManifest.xml` (`versionCode=17`, `versionName=2.7`) and `magisk_modules/qin_gestures/module.prop` (`v2.7`, `versionCode=270`).
- **Verified (CI run `52970951368` in `32 s`):**
  - `QinGestures-v2.7.apk` (`103,144` B, SHA-256 `0cceaabb7fed9101f13a51a90d40b1e784bc7352180c0bf23672080d315de6b5`)
  - `qin_f22_gestures_rotate_edgeback_v2.7.zip` (`100,516` B, SHA-256 `e87dd4a81f1aa6deeded0d11b169a1e5ed6810c085ca5ff026985c44ad5eb871`) — archived to `_local_cloud_backup/releases/`.
  - Installed live (`adb install -r`: `Success`, `versionCode=17`, `versionName=2.7`; persisted APK & LF-clean `module.prop` to `/data/adb/modules/qin_gestures/`).

## 2026-12-31 — Wi-Fi MAC Churn Investigation & `wifi_mac_rand` `v1.0` (Static RRO Module)
- **Full write-up:** [docs/08-wifi-mac-randomization.md](docs/08-wifi-mac-randomization.md)
- **Confirmed dual root cause (live + stock `nvdata.bin`):**
  1. Both live `/mnt/vendor/nvdata/APCFG/APRDEB/WIFI` (`2,050` B, rewritten every boot) and the original stock `nvdata.bin` backup have bytes `0x04..0x09` (`aucMacAddress`) all zeros (`01000900000000000000000000000000`). On every boot **and** Wi-Fi off/on toggle, `wlan_drv_gen4m` logs `wlanUpdateNetworkAddress: Using dynamically generated MAC address` and rotates `00:08:22:xx:xx:xx`, causing `DHCPNAK: address in use` and stale `*` leases on the OpenWrt companion router.
  2. `/vendor/overlay/WifiResOverlay/WifiResOverlay.apk` (`priority=44`) sets `com.android.wifi.resources:bool/config_wifi_connected_mac_randomization_supported=false`, hiding Settings' **Privacy** selector and keeping `mWifiLogProto.isMacRandomizationOn=false` even though 4/5 saved networks already store `MacRandomizationSetting=3`.
- **Verified driver support & why fabricated overlays aren't enough:**
  - `iw phy phy0 info` advertises scan/sched-scan MAC randomization, and `ip link set dev wlan0 address <rand_mac>` succeeded cleanly in `wlan_drv_gen4m` (`wlanSetMacAddress: [wlan0] Set connect random macaddr to ...`).
  - `cmd overlay fabricate` (`com.android.shell:EnableWifiConnectedMacRand`) worked live (`lookup` → `true`) but was **purged on reboot** (`lookup` reverted to `false`).
- **Added `apps/wifi_mac_rand_overlay/`, `magisk_modules/wifi_mac_rand/` (`v1.0`), and `.github/workflows/build-wifi-mac-rand.yml`:**
  - Pure XML static product RRO APK (`com.qin.wifi.macrand.overlay`, `priority=200`, `targetName="WifiCustomization"`, `targetPackage="com.android.wifi.resources"`) overriding `bool/config_wifi_connected_mac_randomization_supported` to `true`, loaded natively at boot with zero shell-script timing race and zero edits to MediaTek NVRAM.
- **Verified live (CI run `52969463426` in `20 s`):**
  - `WifiMacRandOverlay-v1.0.apk` (`8,538` B, SHA-256 `cc3905ddf8e2530c9fcde29dcbfdc4c7cf9c68f46427d4704aad6fa0d3d81933`)
  - `qin_f22_wifi_mac_rand_v1.0.zip` (`7,500` B, SHA-256 `6471ddbf36be8166bfdb001e96b30ee27759f622a36d923f0bfb17e4bff3c6d8`) — archived to `_local_cloud_backup/releases/`.
  - Installed via `magisk --install-module`, disabled temporary `com.android.shell:EnableWifiConnectedMacRand`, and rebooted.
  - Post-reboot: `cmd overlay dump com.qin.wifi.macrand.overlay` shows `STATE_ENABLED`, `mIsMutable=false`, `mPriority=77`, `u:object_r:system_file:s0`; `cmd overlay lookup ...config_wifi_connected_mac_randomization_supported` → `true`; `dumpsys wifi` flipped from `numSavedNetworksWithMacRandomization=0` / `isMacRandomizationOn=false` to **`numSavedNetworksWithMacRandomization=4` / `isMacRandomizationOn=true`**.
  - **UI catch & end-to-end verification:** Settings displayed *Use randomised MAC (default)* as checked even while Net ID `0` still stored `MacRandomizationSetting=0`; toggling **Privacy** to *Use device MAC* and back wrote `MacRandomizationSetting=3` (`RANDOMIZATION_AUTO`), bringing all **5/5** saved networks to persistent randomized MACs. Verified identical locally-administered MAC, same IPv4, hostname `DumberOS`, and **zero `DHCPNAK`s** on OpenWrt across **both a Wi-Fi off/on toggle and a full cold reboot**.

## 2026-12-31 — F22 Toolkit `v2.6` (Trim System Fixes Health to Real Patches)
- Removed **microG Doze** and **Etar Doze** rows plus the **Whitelist Etar in Doze** button from **System Fixes Health** so the card lists only actual Magisk/framework patches (users can toggle app battery usage to **Unrestricted** directly in Android Settings).
- Bumped `AndroidManifest.xml` (`versionCode=16`, `versionName=2.6`) and `magisk_modules/qin_gestures/module.prop` (`v2.6`, `versionCode=260`).
- **Verified (CI run `52888275537` in `28 s`):**
  - `QinGestures-v2.6.apk` (`99,048` B, SHA-256 `20780a13fcf80293ff6fa31838e224f82daf2e93f6244f6cec184ea2b05a1f5b`)
  - `qin_f22_gestures_rotate_edgeback_v2.6.zip` (`98,147` B, SHA-256 `9c8e27aa2f1a649559aa2814b869d3169da74e7208c448835e49f1f69044b6ce`) — archived to `_local_cloud_backup/releases/`.
  - Installed live (`adb install -r`: `Success`, persisted APK & LF-clean `module.prop` to `/data/adb/modules/qin_gestures/`; `QinGesturesService` stayed enabled).

## 2026-12-31 — F22 Toolkit `v2.5` (RTL Speed Dial BiDi Fix & Dialog Input Polish)
- Fixed mixed Hebrew/phone-number BiDi scrambling on Speed Dial row buttons using Unicode isolates (`\u2068...\u2069` for name, `\u2066...\u2069` for number) + `TEXT_DIRECTION_LTR`.
- Added styled compact `makeEditText()` (`12sp`, rounded `surfaceAlt` + border) for **WE826 Router Settings** and **Phone Number** dialogs so URLs and hints no longer clip horizontally at `1.28×` font scale.
- Bumped `AndroidManifest.xml` (`versionCode=15`, `versionName=2.5`) and `magisk_modules/qin_gestures/module.prop` (`v2.5`, `versionCode=250`).
- **Verified live (CI run `52886898297` in `38 s`, published release `gestures-v2.5`):**
  - `QinGestures-v2.5.apk` (`99,048` B, SHA-256 `784c72eb9075bca8de0c7fa74e4cd2b6b1249575a871dfda580ca956dd0e6c5b`)
  - `qin_f22_gestures_rotate_edgeback_v2.5.zip` (`98,445` B, SHA-256 `af9a70f49525a1eb811bf47292042cf7b621aa24d37b6a753f50e4af88b0a513`) — archived to `_local_cloud_backup/releases/`.
  - Installed live (`adb install -r`: `Success`, persisted APK to `/data/adb/modules/qin_gestures/system/app/QinGestures/QinGestures.apk`).
  - Visually verified on-device at `320×480 dp` @ `1.28×` font scale: **Status** (`Active` / `Granted` / `Connected`), **Speed Dial** (Hebrew names + phone numbers render cleanly LTR without BiDi scrambling), **Tilt-to-Rotate** & **Edge-Back** cards, **Data** tab, and **WE826 Quota Sync Settings** dialog (rounded `surfaceAlt` inputs, unclipped hint).

## 2026-12-31 — F22 Toolkit `v2.4` (Modules Badge Wrap Fix + Health Refresh Timing)
- Fixed `Manage modules` pill badges (`Magisk` / `Optional` / `No root`) wrapping vertically next to long titles by moving the single-line pill inline before the subtitle.
- Added `"Checking live patches & Doze…"` placeholder and a second `2.2 s` refresh in `requestHealthCheck()` so the **System** tab populates automatically without tapping **Check now** again.
- Bumped `AndroidManifest.xml` (`versionCode=14`, `versionName=2.4`) and `magisk_modules/qin_gestures/module.prop` (`v2.4`, `versionCode=240`).
- **Verified (CI run `52886113869` in `27 s`, published release `gestures-v2.4`):**
  - `QinGestures-v2.4.apk` (`99,048` B, SHA-256 `13b82e8edaba64366dc3cab4119e9d4cc96e8a508796033902afbfa675afc429`)
  - `qin_f22_gestures_rotate_edgeback_v2.4.zip` (`98,285` B, SHA-256 `bb33afdc230eb1333a273d87e300bf8144805915923bcffcef44512cbd32bf13`) — archived to `_local_cloud_backup/releases/`.
  - Installed live (`adb install -r`: `Success`, persisted APK & LF-clean `module.prop` to `/data/adb/modules/qin_gestures/`, zero crashes).

## 2026-12-31 — F22 Toolkit `v2.3` (Full UI Polish for `320×480 dp` @ `1.28×` Font Scale)
- Inspected live screenshots across all 4 tabs and the `Manage modules` dialog; fixed every visual defect found:
  - **Invisible white status bar icons on light background:** added proper Day/Night themes (`res/values/styles.xml` with `windowLightStatusBar=true`, `windowLightNavigationBar=true`, `#F4F5F9`; `res/values-night/styles.xml` `#111318`).
  - **Low-contrast gray-on-gray text & muddy cards:** added `UiTheme.java` high-contrast Day/Night tokens (`#FFFFFF` cards + crisp `#DCE1EC` border on `#F4F5F9`, deep `#141821` primary text, `#566074` secondary text, `#2F5D9F` accent; matching dark mode palette).
  - **Chunky legacy `DeviceDefault` gray slab buttons & loose button tabs:** replaced with flat rounded `RippleDrawable` buttons (`primary`, `tonal`, `outline`, zero drop shadow) and a single rounded **segmented pill tab bar**.
  - **Giant wrapped `Manage modules` dialog (`1.5` items visible at `1.28×`):** replaced `setMultiChoiceItems` with a compact custom scrollable list featuring right-aligned `Switch`es and tiny colored **`Magisk`** / **`Optional`** / **`No root`** pills.
  - **Status, Device Toggles & System Fixes Health cards:** replaced raw text lines and wrapped 2-line buttons with crisp key/value rows, colored status pills (`Active` / `Granted` / `Connected` / `v2.0 OK` / `Allowed`), and real `Switch` toggle rows.
- Bumped `AndroidManifest.xml` (`versionCode=13`, `versionName=2.3`) and `magisk_modules/qin_gestures/module.prop` (`v2.3`, `versionCode=230`).

## 2026-12-31 — F22 Toolkit `v2.2` (In-App Magisk Requirement Badges & Hints)
- Added `needsMagisk` + `magiskNote` metadata to every module in `ToolkitModules.java`.
- Tagged `[Needs Magisk]` modules (`Corner Swipe → Assistant`, `Per-App Auto Zoom-Out`, `System Health & Toggles`) and added per-module root/optional/no-root notes directly inside the **Manage modules** picker.
- Added a root/no-root note to the fresh-install empty-state welcome card, plus inline amber notices (shown **only** when the Magisk daemon isn't connected) inside the **Status**, **Corner Swipe**, **Per-App Auto Zoom-Out**, and **Device Toggles** cards.
- Bumped `AndroidManifest.xml` (`versionCode=12`, `versionName=2.2`) and `magisk_modules/qin_gestures/module.prop` (`v2.2`, `versionCode=220`).
- **Verified live (CI run `52883977900` in `35 s`, published release `gestures-v2.2`):**
  - `QinGestures-v2.2.apk` (`99,048` B, SHA-256 `bac59a8e7296e0cd3f36c83ddfdf2ae21d1d82cec8f873e022c803216df5666b`)
  - `qin_f22_gestures_rotate_edgeback_v2.2.zip` (`95,768` B, SHA-256 `c477b9248214ef1cd3ae0434221e6880f885673d7ce8bc488b0335cca71c093a`) — archived to `_local_cloud_backup/releases/`.
  - Installed in place (`adb install -r`: `Success`), persisted APK & LF-clean `module.prop` to `/data/adb/modules/qin_gestures/`, `qin_edge_daemon` `ESTAB` on `127.0.0.1:47621`, zero crashes.

## 2026-12-31 — F22 Toolkit `v2.1` (Plug-and-Play Modules, All OFF on Fresh Install)
- **Added `ToolkitModules.java` registry** turning all **9** features into independent plug-and-play modules (`rotate`, `edge_back`, `corner_assist`, `key_bindings`, `speed_dial`, `app_lock`, `auto_zoom`, `data_quota`, `system_health`) with `clearData()` support and clean file isolation for permanent removal later.
- **Defaults:**
  - **Fresh install (empty prefs):** **all 9 modules start OFF** (empty-state welcome card with **Choose modules…** and **Apply preset…**: `Minimal (Rotate + Edge-Back)`, `F22 Essentials (no router)`, `All 9 features`, `All OFF`).
  - **Upgrade from `v1.x`/`v2.0` (existing prefs present):** one-time automatic migration enables all 9 modules so nothing disappears on your phone.
- **True runtime detach (zero overhead when off):**
  - `QinGesturesService` starts/stops `RotationButtonController`, registers/unregisters `ConnectivityManager.NetworkCallback`, sends `CELL_POLL <0|1>` to `EdgeSwipeDaemon` (added opt-in `sCellPollEnabled=false`, `sEdgeEnabled=false`, `sCornerEnabled=false` defaults), resets `auto_zoom` density to `320 dpi`, skips `TRUST_SYNC`/`GET_TOP`, and disables/enables `QuotaTileService` via `PackageManager.setComponentEnabledSetting()`.
  - `MainActivity` adds a **Modules** button in the header and auto-hides empty cards and tabs (e.g., removing `WE826 Data Quota Sync` removes the entire **Data** tab and QS tile).
- **Updated [docs/00-install-guide.md](docs/00-install-guide.md)** with clear App-only vs. Magisk-first vs. App-first-then-Magisk install paths and optional system-fix module order.
- Bumped `AndroidManifest.xml` (`versionCode=11`, `versionName=2.1`) and `magisk_modules/qin_gestures/module.prop` (`v2.1`, `versionCode=210`).
- **Verified live (CI run `52883720271` in `27 s`, published release `gestures-v2.1`):**
  - `QinGestures-v2.1.apk` (`99,048` B, SHA-256 `f4f887695dfc8b469faae1ff26be672357b6ee0fd52dfe380b056a2e447ea8b9`)
  - `qin_f22_gestures_rotate_edgeback_v2.1.zip` (`95,050` B, SHA-256 `94b09095cf87d12d4d2ae1941342b2ba581bed72e91c56ff7d0120fb7c08cd5a`) — archived to `_local_cloud_backup/releases/`.
  - Installed in place (`adb install -r`: `Success`), persisted APK & LF-clean `module.prop` to `/data/adb/modules/qin_gestures/` (SHA-256 `f4f88769...`).
  - Confirmed one-time upgrade auto-migration populated `enabled_modules_json` with all 9 modules, `qin_edge_daemon` connected `ESTAB` on `127.0.0.1:47621`, and zero `AndroidRuntime:E` / `FATAL` crashes.

## 2026-12-31 — F22 Toolkit `v2.0` (Rebrand, 4-Tab UI, System Health Dashboard) & Unified `services.jar` `v2.0`
- **Phase 1 — Hygiene & Eliminated Live `services.jar` Drift:**
  - Added `.gitattributes` enforcing `eol=lf` on `*.sh`, `update-binary`, `*.prop`, `*.py`, `*.yml`/`*.yaml`, `*.java`, and `*.xml`.
  - Upgraded `magisk_modules/power_lock_in_call/` to **`v2.0`** (`versionCode=200`, name **`F22 Toolkit — services.jar Fixes (In-Call Lock + sw481dp Zoom)`**), keeping the existing module ID for seamless in-place upgrade.
  - Folded the previously live-only `sw481dp` zoom-out patch (`classes3.dex`, `scripts/patch_services_zoom.py`) directly into `customize.sh` alongside the `power_lock_in_call` patch (`classes2.dex`). Handles **all 3 inputs** cleanly with SHA-256 verification and `dex2oat64 --compiler-filter=verify`: stock (`900706d4...`), `v1.0` (`a1e5a3a8...`), or `v2.0` (`e4bf0830...`).
  - Updated `.github/workflows/build-power-lock-in-call.yml` to watch & `py_compile` `scripts/patch_services_zoom.py`.
  - Kept `enable_doze`, `bpf_netmaps_fix`, `hide_broken_sensors`, and `los_dialer_messaging` intentionally separate for clean rollback/partition isolation.
- **Phase 2 — Rebranded `qin_gestures` → `F22 Toolkit` (`v2.0`, `versionCode=10`, Magisk module `v2.0` / `versionCode=200`):**
  - Kept internal Android package ID `com.qin.gestures` for seamless in-place upgrade (preserving all settings, bindings, speed dials, app lock list, permissions, and Accessibility toggle).
  - Updated display strings (`F22 Toolkit`, `F22 Toolkit Service`), `AndroidManifest.xml`, and `magisk_modules/qin_gestures/module.prop`.
  - Refactored `MainActivity.java` into a crisp **4-tab UI**: **Controls** (Status, Keypad Bindings, Speed Dial, Corner Assistant, Tilt-to-Rotate, Edge-Back) | **Apps** (Protected App Lock, Per-App Auto Zoom-Out) | **Data** (WE826 100 GB Quota Sync) | **System** *(new!)*.
  - Added **`SystemHealthHelper.java`** + on-demand daemon commands (`HEALTH_QUERY`, allowlisted `SET_POWER_ACTION <0|1>`, `SET_MOBILE_ALWAYS_ON <0|1>`, `DOZE_ALLOW_PKG <pkg>` — zero background polling) powering:
    - Live **System Fixes Health** dashboard (`bpf_netmaps_fix`, `services.jar`, `enable_doze` + Deep Doze state, `hide_broken_sensors`, `los_dialer_messaging` + `incall_2rows`, and Doze whitelist checks for `microG` + `Etar` with a one-tap **Whitelist Etar in Doze** button when missing).
    - Quick toggles for **`key_power_button_action`** (`0` Direct lock / `1` Home first) and **`mobile_data_always_on`** (`0` / `1`).
- **Verified live (CI runs `52881409782` in `25 s` & `52881409556` in `5 s`, both green on first run):**
  - `QinGestures-v2.0.apk` (`90,856` B, SHA-256 `b3b5cd8104940ec3c121c1874b6e2e2b367ae1107fbf8df74b926db40bf8c72d`)
  - `qin_f22_gestures_rotate_edgeback_v2.0.zip` (`90,746` B, SHA-256 `974ba88def643f14a95bb1d69b9b43a2e94a3d3dfbe500d0bf0f156a4a4429bd`)
  - `qin_f22_power_lock_in_call_v2.0.zip` (`4,849` B, SHA-256 `94166829b47c7b2472fd0bdee636bc98646da72f2a4d93a30157abe221f293b9`)
  - Archived both zips to `_local_cloud_backup/releases/`.
  - Installed in place (`adb install -r`: `Success`, `versionCode=10`, `versionName=2.0`), persisted APK & LF-clean `module.prop` to `/data/adb/modules/qin_gestures/` (SHA-256 `b3b5cd81...`), and updated `/data/adb/modules/power_lock_in_call/module.prop` (`v2.0` / `versionCode=200`; live `services.jar` already matches `e4bf0830...`).
  - Confirmed `Service[label=F22 Toolkit Service]` bound, `qin_edge_daemon` connected `ESTAB` on `127.0.0.1:47621`, `DE` prefs preserved (`qin_gestures_prefs.xml`, `2,647` B), zero `AndroidRuntime:E`/daemon crashes, and all 4 live target SHA-256 prefixes match `SystemHealthHelper` (`c6524285`, `e4bf0830`, `64baaaa8`, `557e2762`).
- **Backed up 2 extra local Magisk modules to gitignored `_local_cloud_backup/backups/extra_magisk_modules_2026-12-31/`:**
  - `profiles_trust_fix.tar.gz` (`36,024` B, SHA-256 `1e5c526f745c6bef6d489b6866a696a953d9522cd1648a0658af70d5b2196601`) — promotes `org.lineageos.profiles` (`Profiles.apk`) to `system_ext/priv-app` with `BLUETOOTH_CONNECT` + location permissions for BT/Wi-Fi trusted unlock.
  - `aosp_swipe_lib.tar.gz` (`701,908` B, SHA-256 `d65761c10646da33e1ff7aa61f8af5a45112f89be0dd77fec4c9cf799e3dca8a`) — adds 32/64-bit `libjni_latinimegoogle.so` for swipe typing on LatinIME.
  - *(Other 3 live modules on device: `acc v2025.5.18-dev`, `hosts 1.0`, `zygisk_shamiko v1.2.5`.)*
- **Published GitHub Releases:** tags `gestures-v2.0` (`F22 Toolkit v2.0`) and `power-v2.0` (`services.jar Fixes v2.0`).

## 2026-12-31 — Replaced `more_apps` (`com.dumbermini.apps` `0.7.1`) with Official Droid-ify (`v0.7.9`)
- **Identified `more_apps.apk`:** `/system/product/priv-app/more_apps/more_apps.apk` (`com.dumbermini.apps`, `0.7.1` / `versionCode=710`, `9,932,699` B) is a rebranded Droid-ify fork (databases still named `droidify` `52.9 MB` + `droidify_room` `14.4 MB`, `ic_donate_litecoin.xml`, Shizuku API permission) with DumberOS priv-app silent updates, `dpad_focus_foreground.xml`, and `local_app_countries.xml`.
- **Full local backup saved to gitignored `_local_cloud_backup/backups/more_apps_2026-12-31/`:**
  - `more_apps.apk` (`9,932,699` B, SHA-256 `3aa549424be78c842ab12f6e4411a7d5b58138a987401ddbee53d70d39a0b378`)
  - `more_apps_data.tar.gz` (`15,282,681` B, SHA-256 `98d8cbc56e372ce2bc8e31eb945d45559e368ed555dfd7b84eccace299fdfcd6`, excludes `cache`/`code_cache`)
  - `enabled_repos.txt` (`4,651` B) — exact JSON export of the 5 enabled repos
  - `installed_by_more_apps.txt` (`1,118` B) — 18 packages previously tracked by `com.dumbermini.apps`
  - `droidify-v0.7.9.apk` (`6,034,443` B, SHA-256 `74e90a96db2100658f629fb3ac9101de83b69701d6d94edcd3c5b9e53f0ad260`, official `Droid-ify/client` `v0.7.9` release, `digest` verified)
- **Switched cleanly (reversible):**
  - Ran `pm uninstall --user 0 com.dumbermini.apps` (`Success`). Rollback: `cmd package install-existing com.dumbermini.apps`.
  - Installed `com.looker.droidify` `v0.7.9` (`versionCode=790`, UID `10212`), granted `POST_NOTIFICATIONS` and `REQUEST_INSTALL_PACKAGES` (`allow`).
  - Enabled all 5 repositories in `/data/data/com.looker.droidify/databases/droidify` (`_id` `1, 13, 21, 44, 45`, exact owner `10212:10212`, `0660`, SELinux context preserved):
    1. **Bitwarden** — `https://mobileapp.bitwarden.com/fdroid/repo` (`BC54EA6FD1CD5175BCCCC47C561C5726E1C3ED7E686B6DB4B18BAC843A3EFE6C`)
    2. **F-Droid** — `https://f-droid.org/repo` (`43238D512C1E5EB2D6569F4A3AFBF5523418B82E0A3ED1552770ABB9A9C9CCAB`)
    3. **IzzyOnDroid F-Droid repository** — `https://apt.izzysoft.de/fdroid/repo` (`3BF0D6ABFEAE2F401707B6D966BE743BF0EEE49C2561B9BA39073711F628937A`)
    4. **microG Project** — `https://microg.org/fdroid/repo` (`9BD06727E62796C0130EB6DAB39B73157451582CBD138E86C468ACC395D14165`)
    5. **More apps for DumberOS** — `https://apps.dumbermini.com/v2/repo/` (mirror `https://apps.dumbermini.com/repo`, `E2A026CAB6833ABBF8329DFCFC9EA00ECFED0115161A2877F5D9A75012FF93D4`)
  - *Note on Aurora Store:* keep `com.google.android.gms` (microG) and `com.android.vending` (FakeStore) **blacklisted** in Aurora (update via the microG F-Droid repo only). Play-signed apps (WhatsApp, Waze, Maps, Translate, Google App) can update via Aurora.

## 2026-12-31 — Read-Only System Bug Hunt, BPF Blast-Radius Audit, Etar Fix & Orphaned Job Cleanup
- **Full `/sys/fs/bpf/` audit (48 pinned maps, read-only, documented in [docs/06-bpf-netmaps-stats-bug.md](docs/06-bpf-netmaps-stats-bug.md)):**
  - Found **11** array-family maps with `max_entries > 1`. Beyond `map_netd_configuration_map` (fixed by `bpf_netmaps_fix` `v2.0`), `timeInState` (`cpu_policy_map`, `policy_freq_idx_map`, `policy_nr_active_map`, `total_time_in_state_map`) is all zeros at boot (`pid_tracked_map` only has index `0` = `system_server`), and `logcat` logs `KernelCpuUid{Freq,Active,Cluster}TimeBpfMapReader: Failed to start tracking`. No patch needed because `/proc/uid_time_in_state` and `/proc/uid_concurrent_{active,policy}_time` work natively on `4.19.191`.
  - Documented latent empty arrays (`map_block_blocked_ports_map` for ports `>= 64`, `map_dscpPolicy_*`, `map_offload_tether_error_map`), empty `gpuMem`/`gpuWork` maps, `map_netd_stats_map_A` at `54 / 5000` entries right after boot, and why `rm -f` in `bpf_netmaps_fix/post-fs-data.sh` **must stay** (`odrefresh` ran at `02:50:01.184`, `0.46 s` before `post-fs-data.sh` at `02:50:01.644`).
- **Fixed Etar (`ws.xsoh.etar`, `v1.0.59`, `targetSdk=37`) `AlertWorker` FGS crash (`38×` in 3 min):**
  - Reinstalling Etar at `02:08:03` changed its UID from `10212` → `10261` and dropped its Doze whitelist exemption, causing `ForegroundServiceStartNotAllowedException` (`mAllowStartForeground false`).
  - Re-added via `dumpsys deviceidle whitelist +ws.xsoh.etar` (`10261`/`20261 DOZABLE_MATCH` populated natively by `bpf_netmaps_fix` `v2.0`; left user's `REJECT_ALL` network policy intact). Verified live via `EVENT_REMINDER` broadcast → `Worker result SUCCESS`, `0` exceptions.
- **Removed orphaned `com.google.android.syncadapters.calendar` persisted job (`134×` errors in 3 min):**
  - Backed up `/data/system/job/jobs_10259.xml` (`JOB #u0a259/111007999`) to `/data/adb/jobs_10259.xml.bak` and deleted it on disk (`cmd jobscheduler cancel` returned `rc=24: Package not found`); clears from memory on next reboot.
- **Logged Round 7 in [docs/03-battery-drain/BATTERY_DRAIN_FIX_LOG.md](docs/03-battery-drain/BATTERY_DRAIN_FIX_LOG.md):** no new tombstones since `2026-12-19`, clean `SYSTEM_LAST_KMSG`s, `Enforcing` SELinux, benign `composer@2.1-se` `dump_stack()` & MTK RIL noise ruled out, `me.phh.treble.overlay.doov.r77pro` `power_profile.xml` mismatch noted, WhatsApp `1h 02m` wakelock noted, and `wadb` port `5555` reminder.

## 2026-12-30 — `bpf_netmaps_fix` `v2.0` (`BpfNetMaps` Init + Native `NetworkStats` Fix, Step A + B)
- **Full write-up:** [docs/06-bpf-netmaps-stats-bug.md](docs/06-bpf-netmaps-stats-bug.md).
- **Root cause confirmed via live ARM64 syscall probes:** This `4.19.191` kernel rejects `BPF_MAP_UPDATE_ELEM` with `-EINVAL (-22)` for every `BPF_MAP_TYPE_ARRAY` index `>= 1` (even on fresh temp maps; index `0` and `HASH` maps work). That caused `BpfNetMaps.initBpfMaps()` to abort before opening the remaining 5 BPF maps (leaving `sUidOwnerMap`, `sUidPermissionMap`, `sCookieTagMap`, `sDataSaverEnabledMap`, and `sIngressDiscardMap` `null`) and caused `swapActiveStatsMap()` to fail on every poll (`0 MB` *Settings → Mobile data usage*, empty `UID stats`/`UID tag stats`, continuous `EINVAL` spam).
- **Step A (`v1.0`, verified live on cold boot):**
  - Added `scripts/patch_service_connectivity.py` and `magisk_modules/bpf_netmaps_fix/` (SHA-256-pinned in-place patch, live `dex2oat64 --compiler-filter=verify`, OAT whiteouts in `/system/framework/oat/arm64/`, `dalvik-cache` / `apexdata/com.android.art/dalvik-cache` cleanup, rollback flag `/data/adb/bpf_netmaps_fix.disable`).
  - `BpfNetMaps.initBpfMaps()` (`dex+0x6e924`): `goto -> 0x024; nop` (skips `updateEntry(1, 0)`); `BpfNetMaps.swapActiveStatsMap()` (`dex+0x6f468`): `return-void; nop`.
  - Verified all 6 BPF maps initialize natively (including work-profile `20xxx` UIDs and `sUidPermissionMap`), `0` `dumpsys connectivity trafficcontroller` exceptions, and `0` `EINVAL` logcat errors.
  - Updated `magisk_modules/enable_doze/service.sh` (and deployed live) to skip `bpf_doze_allow` when `bpf_netmaps_fix` `v1.0` (`c3cd52e0...`) or `v2.0` (`c6524285...`) is active, keeping `bpf_doze_allow` strictly as fallback.
- **Step B (`v2.0`, verified live on cold boot):**
  - Added `scripts/patch_libnetworkstats.py` and upgraded `magisk_modules/bpf_netmaps_fix/` to `v2.0` (supports upgrading from stock or `v1.0`, paired all-or-nothing bind mount over `/apex/com.android.tethering/`, preserves `u:object_r:system_file:s0` and `u:object_r:system_lib_file:s0`).
  - `libnetworkstats.so` (`parseBpfNetworkStatsDetail`): `0x02721c` `b #0x27228` (always reads `sStatsMapA`), `0x0272f8` `b #0x2738c` (skips `BpfMap::clear()`, returns `0`). Patched SHA-256: `ee02186dd302309b604951bb4ed6335518546b3dbc136c8462288e619eacb865`.
  - `service-connectivity.jar` (`NetworkStatsFactory.readNetworkStatsDetail()` @ `dex+0xc0532`): `iput-object v3, v7, mPersistSnapshot; nop; nop; nop` (replaces cumulative snapshot instead of `combineAllValues()`). Patched SHA-256: `c6524285561cca8c12d362e5ede73a3ff695f60826fb780b17645c9300ca42b6`.
  - Verified live: `Xt stats` (`824,636 B`) vs `UID stats` (`824,202 B`) = 99.95% match; `UID tag stats` (`358,840 B`); post-poll `wlan0` cumulative `Xt = 3,377,886 B` vs `UID = 3,359,099 B` vs `mStatsMapA = 3,375,428 B` (zero double-counting across back-to-back `--poll` flushes); persisted `uid.*`, `uid_tag.*`, `xt.*` files created under `/data/misc/apexdata/com.android.tethering/netstats/`; `0` errors.
  - *Note:* `qin_gestures` `v1.8` `DataQuotaManager` prefers `NetworkStatsManager` when non-zero, so it now reads native Android stats starting from the `v2.0` boot.

## 2026-12-30 — `qin_gestures` `v1.8` (Combined WE826 100 GB Data Quota Sync, Quick Settings Tile & Alerts)
- **Companion router repo:** [`elonuziel/we826-t2-openwrt-4g-il`](https://github.com/elonuziel/we826-t2-openwrt-4g-il) (`scripts/luci/sim-quota.uc`, `scripts/luci/12_sim_quota.js`, `scripts/luci/luci-sim-quota.json`) hosts the LAN-only `ucode` CGI endpoint at `http://192.168.1.1/cgi-bin/sim-quota` (deployed live and verified on OpenWrt 25.12.7).
- **Added two-way shared quota sync in `qin_gestures` `v1.8`** (`versionCode=9`, Magisk module `v1.8` / `versionCode=108`):
  - **`DataQuotaManager.java`:** Queries **cellular-only** usage via `NetworkStatsManager.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, cycleStartMs, nowMs)` — explicitly excluding `wlan0` so metered WE826 Wi-Fi traffic is never double-counted — posts `{ rx, tx, ts, cycle, device }` to the WE826 router, caches the returned combined summary, and fires a single threshold notification per cycle tier at **75% / 90% / 95%**.
  - **DumberOS `0 MB` `BpfNetMaps` workaround (`EdgeSwipeDaemon.java`):** Confirmed live that `BpfNetMaps.swapActiveStatsMap()` fails with `code 22 (EINVAL)` on every poll (`Dev/Xt/UID stats` all `0` bytes; `/data/misc/apexdata/com.android.tethering/netstats/` has no stats files), which is why Android's *Settings → Mobile data usage* reports `0 MB`! Added a reboot-safe, cycle-aware `/proc/net/dev` delta accumulator in `EdgeSwipeDaemon` (`/data/adb/qin_cell_stats.state`, keyed on `/proc/stat` `btime`, summing metered `ccmni*` excluding IMS `ccmni1` and `ccmni-lan`, replied over `CELL_QUERY` → `CELL <cycle> <rx> <tx>`). `DataQuotaManager` prefers `NetworkStatsManager` when non-zero and automatically falls back to `[kernel]` counters on DumberOS.
  - **Event-driven Wi-Fi sync (`QinGesturesService.java`):** Registers a `ConnectivityManager.NetworkCallback` for `TRANSPORT_WIFI` (3 s settle delay) plus a throttled check on `ACTION_USER_PRESENT` (30 min auto-sync interval, zero polling loop — fits cleanly with `enable_doze`).
  - **Quick Settings tile (`QuotaTileService.java` + `ic_quota_tile.xml`):** Displays `<X>G left` and `<used>/<cap> (<pct>%)`; tapping triggers an immediate two-way sync.
  - **In-app readout (`MainActivity.java`):** Added **Shared 100 GB Data Quota** card with colored usage bar, `Router / Phone (cell) / Offset` split, daily pace & reset countdown, **Sync now**, **Router…** URL/optional-token dialog, Usage Access shortcut when missing, and **Alerts at 75% / 90% / 95%** toggle.
  - **Tight network security & permissions:** Added `res/xml/network_security_config.xml` allowing cleartext HTTP **only** to `192.168.1.1` (keeping `usesCleartextTraffic="false"` everywhere else); supports optional `Authorization: Bearer <token>` matching `/etc/sim_quota.token` on the router (OpenWrt `uhttpd` strips arbitrary `X-*` headers on CGI). Updated `AndroidManifest.xml` (`ACCESS_NETWORK_STATE`, `PACKAGE_USAGE_STATS`, `POST_NOTIFICATIONS`) and `magisk_modules/qin_gestures/service.sh` (auto-grants `GET_USAGE_STATS` and `POST_NOTIFICATIONS` on boot).
  - *Note:* Android's built-in *Settings → Mobile data usage* remains read-only and tracks only phone interfaces; the combined total lives on the WE826 LuCI card, inside `Qin Gestures`, in the Quick Settings tile, and in threshold notifications.
- **Verified live (CI run `52828729812`, `24 s` build time after GitHub Actions queue cleared):**
  - SHA-256: `QinGestures-v1.8.apk` (`c764a28aa74ecf5e9b584d43e806a2f2f2b16b9ac066cf8c8c97ec0ed5080882`), `qin_f22_gestures_rotate_edgeback_v1.8.zip` (`29ea05bb530f4ee11af49ed1fc6be636f9870a15cd27effa456a1f716aa8ab51`).
  - Installed in place (`adb install -r`) preserving settings/bindings/app-lock list; persisted APK, `module.prop`, and `service.sh` to `/data/adb/modules/qin_gestures/`; granted `GET_USAGE_STATS` and `POST_NOTIFICATIONS`.
  - Confirmed `QinGesturesService` bound, `EdgeSwipeDaemon` connected on `127.0.0.1:47621` (`ESTAB`), `/data/adb/qin_cell_stats.state` tracking `ccmni0` (`18,494` rx / `5,436` tx, excluding IMS `ccmni1`), `QuotaTileService` registered & enabled, zero `AndroidRuntime:E` crashes, and live **Sync now** pushed phone usage cleanly to WE826 `/etc/sim_quota_phone.json` (`2.88 GB / 100.00 GB`, `2.88%`, `97.12 GB left`, `48.56 GB/day` budget).
  - Post-reboot `NetworkStatsService` logged `0` `swapActiveStatsMap` errors and reported `72,008` B (`netstats`), while the `[kernel]` `/proc/net/dev` fallback stays armed whenever `BpfNetMaps` hits `EINVAL` again.

## 2026-12-29 — `qin_gestures` `v1.7` (Per-App Auto Zoom-Out) & `services.jar` `sw481dp` Zoom-Out Fix
- **Root-caused why some buttons are unreachable / clipped (e.g., Better Rail `com.betterrail`) even after tapping Recents → "Zoom out screen":**
  - DumberOS's stock display (`640×960` @ `320 dpi` = `sw320dp w320dp h452dp`, `smll`, `font_scale=1.28`) overflows non-scrollable modals (e.g., Better Rail's `מידע על הנסיעה` dialog).
  - Recents → **Zoom out screen** (`com.android.quickstep.util.DisplayDensityUtils.toggleTaskDensity`) only calls `WindowContainerTransaction.setDensityDpi(task.token, 213)`.
  - **Bug #1 (`services.jar`):** `TaskFragment.computeConfigResourceOverrides()` (`classes3.dex`, `code_off=0x146d50`) clamped recomputed `screenWidthDp` (`481`) and `screenHeightDp` (`679`) right back down to `Math.min(..., parentConfig)` = `320×452 dp` and left `smallestScreenWidthDp=320` on fullscreen tasks.
  - **Bug #2 (AOSP split-brain density):** Even after fixing `sw481dp w481dp h679dp` and restarting Better Rail's process, `ProcessRecord.compat` stayed `{320dpi always-compat}`, `DisplayManagerService` / `Display.getRealMetrics()` stayed `320 dpi` (`2.0×`), and `StatusBar` stayed `56 px` while `android:dimen/status_bar_height` (`28.0dp`) resolved to `37 px` inside the zoomed task — causing React Native clipping (`חד`/`עכ`/`חישוב`), header icons (`…`/`★`/`→`) overlapping the status bar, and a blank route list.
  - Confirmed via controlled test that **consistent `wm density 213` + `font_scale=1.28`** (keeping the normal font scale!) renders every Better Rail screen cleanly with zero clipping and all 5 route cards visible.
- **Applied `services.jar` `sw481dp` fix (for native Android apps using Recents → Zoom out screen):**
  - Added reproducible patcher `scripts/patch_services_zoom.py` (3 sites in `classes3.dex`: `0x146fc6`, `0x146ffe`, `0x147090`) layered on top of `power_lock_in_call` `v1.0` (`a1e5a3a8...` → `e4bf0830...`), verified with ART `dex2oat64 --compiler-filter=verify` and cold-booted cleanly (`0` `VerifyError`/`FATAL`, `power_lock_in_call` preserved).
  - Kept the pre-zoom-fix `services.jar` backup at **`/data/adb/services_pre_zoom.jar.bak`** (`a1e5a3a8...`).
  - **Rollback (to `power_lock_in_call` v1.0 without zoom patch):** copy `/data/adb/services_pre_zoom.jar.bak` back to `/data/adb/modules/power_lock_in_call/system/framework/services.jar`, clear `/data/dalvik-cache/arm64/system@framework@services.jar@classes.*`, and reboot. (Remove/disable `power_lock_in_call` to revert fully to stock `900706d4...`.)
- **Implemented Per-App Auto Zoom-Out in `qin_gestures` `v1.7`** (`versionCode=8`, Magisk module `v1.7` / `versionCode=107`, zero ROM-file modifications — safe across future ROM updates):
  - Added `Per-App Auto Zoom-Out` card in `MainActivity` with enable toggle (`auto_zoom_enabled`), multi-choice app picker (`auto_zoom_packages_json`), and DPI level picker (`213` default / `240` / `260` / `280`).
  - `QinGesturesService` tracks foreground apps (ignoring transient dialogs/permission prompts/IMEs, `400 ms` exit debounce to avoid Recents-peek flicker, resets on screen-off/service-destroy/uninstall) and sends `DENSITY <dpi>` / `DENSITY 0` over loopback IPC to `EdgeSwipeDaemon`, which runs `/system/bin/wm density <dpi>` / `reset` while keeping `font_scale=1.28` untouched.

## 2026-12-27 — Battery Drain Round 6 (Secondary AP DHCP Audit, Aperture Leak & FakeStore `HAPPY_BOX_MATCH`)
- Audited live `dumpsys batterystats` (`1d 4h 0m` on battery, `cycle_count=4`, `health=Good`): confirmed `enable_doze` v1.3 (`DOZABLE_MATCH` + `HAPPY_BOX_MATCH`), `microG` `0.3.19.252432` (updated `01:36`, `15m` learnt heartbeats, `~1.0s` reconnect under Battery Saver), `hide_broken_sensors` (`11/11`), `qin_gestures` v1.6 (`78s` CPU), and all Round 3–4 restrictions held cleanly across the `15:37` `reboot,longkey` force-reboot.
- Explained raw screen-off jump (`0.91%/hr → 1.66%/hr`): screen-off audio/BT (`89m`), cellular OOS (`39.5%`), `-7%` fuel-gauge jump on force-reboot (`60% → 53%`), and a single misconfigured 2.4 GHz `<SECONDARY_SSID>` AP blocklisted `3×` with `REASON_DHCP_FAILURE` (drove `7.4×` `WLAN timeout` aborts and all 4 post-reboot microG reconnect bursts).
- Re-restricted `org.lineageos.aperture` (`1h 55m` background Accelerometer leak) and restricted `com.microsoft.skydrive` (`RUN_ANY_IN_BACKGROUND: ignore`, persisted to `/data/system/appops.xml` via `cmd appops write-settings`).
- Added `com.android.vending` / FakeStore (`10151`) to `restrict-background-whitelist` and seeded `HAPPY_BOX_MATCH` (`0x1`) live via `bpf_doze_allow --happy 10151` (auto-persists on boot via `enable_doze` v1.3 `service.sh`; stays blocked in Deep Doze).
- Updated `docs/03-battery-drain/BATTERY_DRAIN_FIX_LOG.md` and `docs/03-battery-drain/rollback.sh` (SSIDs redacted).

## 2026-12-25 — `power_lock_in_call` Magisk Module (`v1.0`, In-Call Power Button Locks)
- Root-caused why the red `POWER` button hung up / rejected calls even with `mIncallPowerBehavior=sleep`: DumberOS hardcodes `if (telecom != null && interactive && (isRinging() || isInCall())) endCall()` in `PhoneWindowManager.interceptPowerKeyDown()` (`services.jar` `classes2.dex`, `code_off=0x45f414`).
- Added `scripts/patch_services_power.py` and `magisk_modules/power_lock_in_call/` (`v1.0`, `versionCode=100`, zip packaged locally to `_local_cloud_backup/releases/qin_f22_power_lock_in_call_v1.0.zip`, `3.3 KB`, zero system binaries redistributed): patches `classes2.dex+0x45f454` (`38001500` → `28150000`, `goto -> 0x002d; nop`) to skip `endCall()` for **both active and incoming ringing calls**, updates DEX Adler-32/SHA-1 and ZIP CRC-32s, verifies stock (`900706d4...`) and patched (`a1e5a3a8...`) SHA-256s plus ART `dex2oat64 --compiler-filter=verify`, and whiteouts the 6 stale `/system/framework/oat/arm64/services.{art,odex,vdex}` (+ `.fsv_meta`) files.
- Verified cold boot: `sys.boot_completed=1`, live `services.jar` SHA-256 `a1e5a3a8...`, patched bytes `28 15 00 00`, zero `oat/arm64/services.*` files visible, `system_server` mapped `/system/framework/services.jar` directly, zero `VerifyError`/`FATAL`, `key_power_button_action=0` preserved, single-press `KEYCODE_POWER` from Settings still locks immediately.
- Documented in `docs/02-rotation-and-edge-back.md`.

## 2026-12-25 — Red Power Button Direct Lock (`key_power_button_action=0`)
- Diagnosed why the red `POWER` button (`mtk-kpd`, scancode `116`, no `KEY_BACK`) went to **Home** before locking: `PhoneWindowManager.powerPress()` (`services.jar` `classes2.dex`, `0x460354`) checks `!isOnHomeScreen() && mPowerButtonAction != 0` **before** `switch (mShortPressOnPowerBehavior)` and calls `shortPressPowerGoHome()`.
- Confirmed `settings put global power_button_short_press 2` (`SHORT_PRESS_POWER_REALLY_GO_TO_SLEEP`) does not bypass the hook (reverted to `null`).
- Found `mPowerButtonAction` is read from `LineageSettings.System` key `key_power_button_action` (in `updateKeyAssignments()`, `0x461d34`, no UI toggle in Settings/LineageParts).
- Applied `content insert --uri content://lineagesettings/system --bind name:s:key_power_button_action --bind value:i:0` — zero `services.jar` patch, zero Magisk module, immediate effect, persisted in `/data/user_de/0/org.lineageos.lineagesettings/databases/lineagesettings.db`.
- Verified live from `SettingsHomepageActivity`: single `KEYCODE_POWER` goes straight to `Asleep` (`power_button`) with no jump to `QuickstepLauncher`; waking stays on Settings behind the lock screen. `services.jar` SHA-256 unchanged (`900706d4...`).
- Documented root cause, fix, and rollback in `docs/02-rotation-and-edge-back.md`.

## 2026-12-25 — Battery Drain Round 5 & `enable_doze` `v1.3` (`HAPPY_BOX_MATCH` Fix)
- Day-2 audit (`+18.56h` on battery / `+17.48h` screen-off) hit best-ever standby: **`0.44%/hr`** over 9h overnight (`0.32–0.36%/hr` quietest steps), **`0.91%/hr`** full-day screen-off avg (vs `1.27%/hr`), awake ratio halved (`25.0% → 12.1%`), Deep Doze **`95.6%`**. Verified `enable_doze v1.2` cold-boot seeded `11/11` UIDs, Pepper background accelerometer `+0s`, Gmail `+25s` sync jobs, zero new tombstones.
- **Caught second half of `sUidOwnerMap == null` bug:** while unplugged with Battery Saver ON (`enable_datasaver=true`), `iptables` `bw_data_saver` flips to `REJECT` (`icmp-port-unreachable`) and `bw_happy_box` checks `HAPPY_BOX_MATCH` (`0x1`) in `map_netd_uid_owner_map` — blocking both `microG` (`10156`, `ECONNREFUSED` → `10m` overnight retry cycle) and `WhatsApp` (`10228`, breaking Round 3's Data Saver exemption).
- Upgraded `scripts/build_bpf_doze_allow.py` & `magisk_modules/enable_doze/` to **`v1.3`** (`versionCode=103`, SHA-256 `2c384c5b...`): added `--happy` flag and updated `service.sh` to seed both `DOZABLE_MATCH` (`0x4`) for Doze-whitelisted UIDs and `HAPPY_BOX_MATCH` (`0x1`) for Data Saver-whitelisted UIDs (`12` entries total: `10156`/`10107`/`10192` = `0x5`, `10228` = `0x1`, remaining 8 = `0x4`).
- Verified live under simulated **unplugged + Battery Saver ON + Deep Doze**: `10156` (microG) **OK** and logged in to `mtalk.google.com:5228` (`900s` heartbeat, zero `ECONNREFUSED`), `10228` (WhatsApp) **OK** awake / **BLOCKED** in Deep Doze, `10255` (Pepper) **BLOCKED** in both.
- Updated `docs/03-battery-drain/BATTERY_DRAIN_FIX_LOG.md` and `README.md`.

## 2026-12-24 — Battery Drain Round 4 & `enable_doze` `v1.2` (Deep Doze BPF Allowlist Fix)
- Audited Round 3 delta (`+18.0h` on battery / `+15.8h` screen-off): overnight pure Deep Doze held at **`0.50–0.56%/hr`** (`95.1%` Deep Doze residency, `cycle_count=3`), quiet daytime idle **`0.59%/hr`**, and Telegram AP wakeups dropped `86 → +3` Wi-Fi / `16 → +0` mobile. Confirmed `qin_gestures` `v1.6` negligible (`~27s` CPU over `18h`) and WhatsApp's `XmppLifecycleWorker` still loops when awake regardless of Data Saver (pauses cleanly in Deep Doze overnight).
- Restricted `RUN_ANY_IN_BACKGROUND` to `ignore` (flushed via `cmd appops write-settings`) for **Pepper Bank (`com.pepper.ldb`)** (`1h 13m` background accelerometer leak) and **Gmail (`com.google.android.gm`)** (cleanly registered on microG FCM, `74` pushes delivered).
- **Root-caused microG `mcs.RECONNECT` storm (`616` wakes vs `12` heartbeats):** PHH's catch block in `BpfNetMaps.<init>()` (`service-connectivity.jar`) leaves `sConfigurationMap` non-null while `sUidOwnerMap`/`sCookieTagMap` stay `null` after `initBpfMaps()` fails (`Failed to swap active stats map (code 22 / EINVAL)`). Live BPF dump confirmed `/sys/fs/bpf/netd_shared/map_netd_uid_owner_map` had **`0` entries**, so enabling `DOZABLE_MATCH` (`0x4`) in Deep Doze blocked **every UID `>= 10000`** — including microG (`10156`), Etar (`10212`), and SystemUI (`10179`).
- Added `scripts/build_bpf_doze_allow.py` and bumped `magisk_modules/enable_doze/` to **`v1.2`** (`versionCode=102`): bundles the 2,095-byte static ARM64 ELF `bpf_doze_allow` (SHA-256 `4e935e64...`), invoked from `service.sh` at boot to seed `DOZABLE_MATCH` (`0x4`) for all `system` + `user` Doze-whitelisted UIDs `>= 10000` (`11` entries).
- Verified live inside `dumpsys deviceidle force-idle`: `10107`, `10156` (microG), and `10212` (Etar) **OK** while non-whitelisted `10228`/`10179` stay **BLOCKED**; microG logged in to `mtalk.google.com:5228` in `0.57s`, scheduled its normal `900s` heartbeat, and delivered live WhatsApp & Telegram pushes inside Deep Doze with zero `UnknownHostException` loops.
- Updated `docs/03-battery-drain/BATTERY_DRAIN_FIX_LOG.md`, `rollback.sh`, `README.md`, and `.github/workflows/build-enable-doze.yml`.

## 2026-12-24 — `qin_gestures` v1.6 (Built-in Protected App Picker, Single Prompt Everywhere)
- **Eliminated the Launcher3 double prompt** without relying on `logcat` parsing (commit `1eed6e6`, CI run `51463404463`, 23s, `versionCode=7`, Magisk module `v1.6` / `versionCode=106`):
  - Added `applock_manual_json` with a **Choose protected apps…** multi-choice picker directly in `MainActivity → Protected App Lock` (one-time migration copies any existing `v1.5` `applock_protected_json` list automatically).
  - Added `Also sync Launcher3 protected apps` toggle (`applock_sync_launcher3`, default **`false`**) so `QinGestures` is the single source of truth across Launcher3, notifications, deep links, share sheets, Recents, and unlock-resume.
  - Cleared `protected=0` for `com.facebook.aura` in Launcher3's `trust_apps_db` (`1|com.facebook.aura|0|0`, leaving `hidden` intact) and restarted Launcher3.
- **Verified live:** in-place `adb install -r` upgraded cleanly and auto-migrated `applock_manual_json=["com.facebook.aura"]`; persisted APK & `module.prop` to `/data/adb/modules/qin_gestures/`; Muse opened with a single `BiometricPrompt` from `AppLockActivity` and unlocked cleanly into `AuraMainActivity`.
- SHA-256: `QinGestures-v1.6.apk` (`859cfb69b6e27cb022954bcee5c9fdad8110c53147e26da6eb19e2ac42713f84`), `qin_f22_gestures_rotate_edgeback_v1.6.zip` (`c9d3c561f7bb0f84efe1c005128d1fd422b43fc2a03e8a25a256dc1f40127843`).

## 2026-12-24 — `qin_gestures` v1.5 (OS-Wide Protected App Lock & CI Keystore Secrets)
- **Root cause confirmed on device:** Muse (`com.facebook.aura`) was set as `protected=1, hidden=0` in `/data/data/com.android.launcher3/databases/trust_apps_db`, which is private to Launcher3 (`-rw-rw---- u0_a182`) with no OS-level hook or `ContentProvider`. `dumpsys usagestats` and SystemUI logs confirmed notification taps (`PendingIntent` → `com.facebook.aura/.main.AuraMainActivity`) bypassed the PIN prompt completely (e.g., `2026-12-23 23:13:41` and `23:18:12`).
- **Implemented OS-wide enforcement in `qin_gestures` v1.5** (`versionCode=6`, Magisk module `v1.5` / `versionCode=105`, commits `157cc3d` & `e9ee443`):
  - `EdgeSwipeDaemon` (`v1.2`) watches `trust_apps_db` metadata (only while interactive & unlocked), queries `protected=1` packages via `/system/bin/sqlite3 -readonly`, and pushes `TRUST <csv>` over loopback IPC (plus `GET_TOP` → `TOP <pkg>` on `ACTION_USER_PRESENT`).
  - Added `AppLockController`, `AppLockOverlay` (synchronous opaque `FLAG_SECURE` `TYPE_ACCESSIBILITY_OVERLAY` shield to prevent 1-frame content leaks), and non-exported `AppLockActivity` (`BiometricPrompt` with `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` and `USE_BIOMETRIC` permission).
  - Registered a separate `RECEIVER_NOT_EXPORTED` broadcast receiver in `QinGesturesService` for `ACTION_APPLOCK_RESULT` / `ACTION_APPLOCK_UI_READY` so external apps cannot spoof unlock events.
  - Added **Protected App Lock** card in `MainActivity` with enable toggle, synced-app status, and relock policy picker (`Immediately when leaving app` default, `30 s`, `1 min`, `5 min`, `Only on screen off`).
- **Configured GitHub Actions signing secrets** (`QIN_GESTURES_KEYSTORE_B64`, `QIN_GESTURES_KEYSTORE_PASS`, `QIN_GESTURES_KEY_ALIAS`, `QIN_GESTURES_KEY_PASS`) from `_local_cloud_backup/keys/debug.keystore` so CI builds upgrade cleanly in place with zero local Android SDK.
- **Verified live (CI run `51459045055`, 29s):**
  - `adb install -r` upgraded in place over `v1.4` preserving all settings, bindings, and speed dials; synced `applock_protected_json=["com.facebook.aura"]`; persisted APK & `module.prop` to `/data/adb/modules/qin_gestures/`.
  - Direct launch (`am start -n com.facebook.aura/.main.AuraMainActivity`), keyguard unlock straight into Muse, and leave-to-Home → reopen all triggered `AppLockActivity` + `BiometricPrompt`; PIN unlocked cleanly with no loop; Back/Cancel returned to Home.
  - SHA-256: `QinGestures-v1.5.apk` (`9a0749f482dd885df28c2915425c56d7cde82773ad43e1e5b1c32492b92a21ac`), `qin_f22_gestures_rotate_edgeback_v1.5.zip` (`3b1d87b3c0979dea019ae068a813539110d90a4dc006f70dc3effb7621ca96f4`).

## 2026-12-23 — Battery Drain Round 3 & `enable_doze` `v1.1`
- Audited live `dumpsys batterystats` (`29h 18m` on battery): screen-off average held at **`~0.89%/hr`** (`0.36–0.43%/hr` quiet overnight, `94.8%` Deep Doze, `16.6%` screen-off awake, cycle count `2`). Confirmed `hide_broken_sensors` (`11/11` running), `enable_doze`, and `qin_gestures` (`35.6s` CPU over `29h`, zero sensor leaks) are healthy.
- Caught `mobile_data_always_on` had reverted to `1` (`pkg:com.android.settings`, `default:1`), keeping `ccmni0` cellular data active alongside Wi-Fi. Reset to `0` (`ccmni0` disconnected, IMS/VoLTE intact).
- Bumped `magisk_modules/enable_doze/` to **`v1.1`** (`versionCode=101`): added `service.sh` to enforce `settings put global mobile_data_always_on 0` on boot (and deployed live to `/data/adb/modules/enable_doze/service.sh`).
- Found WhatsApp `XmppLifecycleWorker` accounting for `59m` (`71.6%`) of partial wakelocks; exempted WhatsApp (`10228`) from Battery Saver's Data Saver (`restrict-background-whitelist`) while keeping Doze limits, and force-stopped + relaunched (`stopped=false`).
- Restricted `RUN_ANY_IN_BACKGROUND` to `ignore` for `com.aurora.store`, `org.telegram.messenger`, and `com.google.android.googlequicksearchbox`, and updated `docs/03-battery-drain/BATTERY_DRAIN_FIX_LOG.md` and `rollback.sh`.

## 2026-12-23 — `hide_broken_sensors` Magisk Module (`v1.0`)
- Diagnosed permanently zero **Linear accelerometer** in Arduino Science Journal: the Qin F22 Pro lacks a physical gyroscope and magnetometer (`/dev/sensorlist` reports `sc7a20`, `virtual_gyro`, `NULL`, `stk3338_l`, `stk3338_p`, `NULL`, `NULL`), while `sensors.mt6768.so` still advertised 6 dependent `ApFusion` virtual sensors that failed with `SensorManager: handle: 1 not found` and emitted constant zeros.
- Added `scripts/patch_sensors.py` and `magisk_modules/hide_broken_sensors/` (`v1.0`) — SHA-256-verified in-place patcher replacing 6 `cmp x8, x9` instructions (`1f0109eb`) before `push_back()` in `SensorList::initSensorList()` with unconditional branches to skip `ORIENTATION`, `GRAVITY`, `LINEARACCEL`, `ROTATION_VECTOR`, `GAME_ROTATION_VECTOR`, and `GEOMAGNETIC_ROTATION_VECTOR` (zero vendor binaries redistributed).
- Added `.github/workflows/build-hide-broken-sensors.yml` (`sensors-v*` tags), `-Target sensors` in `scripts/build-local.ps1`, and full write-up in `docs/05-hide-broken-sensors.md`.
- Verified cold-boot on device: `Total 11 h/w sensors, 11 running`, `sensors.mt6768.so` SHA-256 `64baaaa8...` bind-mounted with `u:object_r:vendor_file:s0`, `ACCELEROMETER`/`LIGHT`/`PROXIMITY`/`DEVICE_ORIENTATION` healthy, `qin_gestures` active, zero `ApFusion` errors.

## 2026-12-22 — `enable_doze` Magisk Module (`v1.0`) & Public Release Setup
- Packaged the `enable_doze` Magisk whiteout module under `magisk_modules/enable_doze/` (creates the `c 0,0` whiteout node for `TrebleDisableAutoPowerModes.apk` during install via `customize.sh`, clears stale resource cache).
- Added `.github/workflows/build-enable-doze.yml` (publishes `qin_f22_enable_doze_<ver>.zip` on `doze-v*` tags) and added `-Target doze` to `scripts/build-local.ps1`.
- Added end-to-end `docs/00-install-guide.md`, `docs/backup-manifest.md`, and `scripts/verify-backup.ps1`.

## 2026-12-22 — Repository Reorganization & CI Build Automation
- Reorganized project into `apps/`, `magisk_modules/`, `docs/`, `scripts/`, and `.github/workflows/`.
- Isolated all large, third-party, device-unique, and private files into gitignored `_local_cloud_backup/` for personal cloud backup.
- Redacted phone numbers, home Wi-Fi SSIDs, router IP, and hardcoded local user paths from docs and build scripts.
- Added `scripts/patch_audiopolicy.py` (reproducible SHA-256-verified 3-byte patcher) and `scripts/build-local.ps1`.
- Added GitHub Actions workflows for building `qin_gestures` from source and packaging `los_dialer_messaging`.
- Fixed stale `v1.0` references in `docs/01-dialer-messaging-call-recording.md` and fixed `build.ps1` (`-source 1.8 -target 1.8` for JDK 11+ compatibility with `-cp android.jar`).

## 2026-12-22 — `qin_gestures` v1.4
- Added multi-button physical keypad long-press bindings (`key_bindings_json`: apps, assistants, contact picker, phone numbers) with automatic migration from v1.3.
- Added number-key (`0–9`) speed dial (Home screen only by default, or everywhere except Dialer) with Direct call / Open dialer modes.
- Verified cold-boot operation with zero errors; `CALL_PHONE` and `WRITE_SETTINGS` auto-granted by `service.sh`.

## 2026-12-22 — `qin_gestures` v1.3
- Tuned corner diagonal swipe to win reliably over Launcher3's `[Gesture Monitor] swipe-up`:
  - `corner_size_dp`: `42 → 54 dp`
  - pull threshold: `58 → 38 dp`
  - angle range widened to `~14°–76°`, earlier `pilferPointers()`.
- Switched default corner assistant to Gemini overlay (`__gemini_overlay__`).

## 2026-12-22 — `qin_gestures` v1.2
- Added `Gemini overlay (KEYCODE_ASSIST / 219)` target to both assistant pickers.
- Documented why Circle to Search (`Omnient`) and `"Ok Google"` hotword are blocked / not recommended on this build (no `soundtrigger` HAL, non-privileged Google App, GMS gating).

## 2026-12-22 — `qin_gestures` v1.1
- Added bottom-corner diagonal swipe → Assistant (`CornerAssistOverlay`).
- Added physical keypad long-press → Assistant with short-press replay via `injectInputEvent` and "Detect next key" learning mode.
- Added independent pickers for corner swipe and keypad long-press assistants.

## 2026-12-22 — `qin_gestures` v1.0
- Identified root cause of both missing rotate button and dead edge-back gesture: `NavigationBarControllerImpl.createNavigationBar(...)` is a no-op stub in DumberOS `SystemUI.apk`.
- Reverted Option 1 overlay test cleanly after confirming it had no effect.
- Built pure-Java `com.qin.gestures` app + root `qin_edge_daemon` (`[Gesture Monitor] edge-swipe` via `InputManagerGlobal.monitorGestureInput`, IPv4 loopback `127.0.0.1:47621`).
- Verified bottom-left tilt-to-rotate button, left/right edge-back, and vertical edge scroll pass-through after cold reboot.

## 2026-12-21 — Battery Drain Round 2
- Measured overnight screen-off improvement: **2.16%/hr → 0.87%/hr** (~60% reduction, 96% deep doze).
- Disabled `wifi_networks_available_notification_on`, `auto_wifi`, and restricted `com.facebook.aura` `RUN_ANY_IN_BACKGROUND`.
- Tuned OpenWrt `dtim_period=3` and IPv6 RA intervals (`600 / 1800 / 5400`).

## 2026-12-20 — Battery Drain Round 1
- Discovered `TrebleDisableAutoPowerModes.apk` disabled Doze and App Standby globally.
- Caught that fabricated overlay `com.android.shell:EnableAutoPowerModes` did not persist across reboot.
- Replaced with Magisk whiteout module `/data/adb/modules/enable_doze` (`c 0,0`), verified `mLightEnabled=true`, `mDeepEnabled=true`, `mAppIdleEnabled=true` post-reboot.
- Compiled WhatsApp (`speed-profile`), trimmed Doze whitelists, disabled always-on Wi-Fi/BLE scans and `mobile_data_always_on`.
- Tested restricting `org.lineageos.aperture` background run (later reverted to `default` after confirming missing shutter button was unrelated).

## 2026-12-20 — `los_dialer_messaging` v1.1 (Silent-Call Fix)
- **Bug caught in v1.0:** Returning early (`ret`) in `connectTelephonyRxAudioSource()` stopped `audioserver` crashes, **but** prevented creating the HW Rx call patch (`0x80000040 → 0x1/0x2`), causing silent cold calls and zero-filled recordings.
- **Proper fix:** Restored `connectTelephonyRxAudioSource()` to stock and patched 3 bytes at `0x609F4` in `updateCallRoutingInternal()` (`ad010054` → `0d000014`) to force AOSP's built-in pre-S HW Rx patch path.
- Verified live two-way audio and non-silent AMR-WB recording with zero `audioserver` crashes.

## 2026-12-19 — `los_dialer_messaging` v1.0 & Initial Device Setup
- Backed up stock partitions via `mtkclient` and flashed DumberOS `21.0-20261215-UNOFFICIAL-vanilla31` with Magisk `31.1`.
- Replaced DumberOS-patched Dialer & Messaging with official LineageOS 21 APKs (fixed `dumber.chat` popup and SIM role issues).
- Enabled 2-row in-call UI via `com.android.shell:incall_2rows` fabricated overlay (`service.sh`).
- Set `persist.sys.phh.disable_voice_call_in=false` to enable `VOICE_CALL` recording source.
- Disabled DumberOS's `-18 dB` `VolumeGainMap` attenuation (`/metadata/phh/disable_tel_earpiece`) and patched `SpeechVol_AudioParam.xml` speaker max step from `-4 dB` to `0 dB` (`+22 dB` total).
- Packaged initial `v1.0` Magisk module *(superseded by `v1.1` on 2026-12-20)*.
