# Battery Drain Analysis & Fixes — Qin F22 Pro (DumberOS 14)

- **Date:** 2026-12-20
- **Device:** DUOQIN F22 Pro (`AGN_1244RO_MT6769S_MX6432`, `mt6768`)
- **Build:** `dumberos_vanilla31-userdebug 14 AP2A.240905.003 eng.michal.20261215.142727`
- **Root:** Magisk `31.1:MAGISK:R`
- **Battery hardware:** Healthy (`charge_full=2946000 uAh`, `cycle_count=1`, `health=Good`)
  - Note: `charge_full_design=294000` is a missing-zero driver typo.
- **Snapshots:**
  - Before (note: temporary `EnableAutoPowerModes` overlay was active during this snapshot; original pre-session values are in the table below): [snapshots/state_before.txt](snapshots/state_before.txt)
  - After (pre-reboot): [snapshots/state_after.txt](snapshots/state_after.txt)
  - Post-reboot #1 (caught that fabricated overlay did not persist): [snapshots/state_post_reboot.txt](snapshots/state_post_reboot.txt)
  - Post-reboot #2 (**verified final state**): [snapshots/state_post_reboot_v2.txt](snapshots/state_post_reboot_v2.txt)
  - Full rollback script: [rollback.sh](rollback.sh)

---

## Baseline Measurements (`dumpsys batterystats --charged`, ~20h 51m on battery)
- **Screen-off drain:** `943 mAh` (`32%`) over `14h 47m` (~**2.16%/hr** / ~64 mAh/hr; Power Save ON 95.4% of time).
  - Pure screen-off steps: quietest ~1.14%/hr (#38–#40), active background ~1.7–2.6%/hr, spike 15.4%/hr (#64).
- **Screen-off awake ratio:** `7h 06m 45s` CPU awake out of `14h 47m 48s` screen-off (**~48%**).
- **Screen-on drain:** Weighted pure screen-on steps **18.37%/hr** (~5.4 hrs 100→0%) with 75.7% at `dark` brightness.
- **Cumulative discharge (`3918 mAh`):** Spans multiple partial cycles (no 100% reset; `acc` pauses charging at 75%). `me.phh.treble.overlay.doov.r77pro` supplies `xml/power_profile`, causing skewed per-component mAh estimates.

---

## Changes Applied

| # | Area | Setting / Target | Before (original) | After | Rollback |
|---|------|------------------|-------------------|-------|----------|
| 1 | Doze & App Standby | Magisk module `/data/adb/modules/enable_doze` (whiteout `c 0,0` hiding `/system/product/overlay/TrebleDisableAutoPowerModes.apk`) | Overridden to `false` by `TrebleDisableAutoPowerModes.apk` (`mLightEnabled=false`, `mDeepEnabled=false`, `mAppIdleEnabled=false`, all apps bucket `5`) | `TrebleDisableAutoPowerModes.apk` hidden cleanly; `config_enableAutoPowerModes` = `true` from `android.auto_generated_rro_product__`; **`mLightEnabled=true`, `mDeepEnabled=true`, `mAppIdleEnabled=true` verified across reboot** | `rm -rf /data/adb/modules/enable_doze` (or disable in Magisk Manager) + reboot |
| 2 | WhatsApp JIT/GC churn | `com.whatsapp` dexopt | `status=verify` (`base.odex` 1.1 MB; JIT TID 4970 + GC TID 4971 top CPU threads) | `status=speed-profile` (`base.odex` 75.5 MB, `base.art` 4.3 MB) | `cmd package compile -m verify -f com.whatsapp` (also resets naturally on update) |
| 3a | Doze user whitelist | `com.dumbermini.apps` | Whitelisted (`SyncService$Job` held `1h 16m 42s` wakelock, 10-min timeouts, 1,030 notifications) | Removed from user whitelist (still syncs when opened or in maintenance windows) | `cmd deviceidle whitelist +com.dumbermini.apps` |
| 3b | Doze user whitelist | `com.aurora.store` | Whitelisted (398 notification posts, `1h 02m` job time) | Removed from user whitelist | `cmd deviceidle whitelist +com.aurora.store` |
| 4a | Always-on Wi-Fi scan | `global/wifi_scan_always_enabled` | `1` | `0` | `settings put global wifi_scan_always_enabled 1` |
| 4b | Always-on BLE scan | `global/ble_scan_always_enabled` | `1` | `0` | `settings put global ble_scan_always_enabled 1` |
| 4c | Cellular data always on | `global/mobile_data_always_on` | `1` | `0` | `settings put global mobile_data_always_on 1` |
| 4d | Wi-Fi auto-wakeup | `global/wifi_wakeup_enabled` | `1` | `0` | `settings put global wifi_wakeup_enabled 1` |
| 5 | Camera sensor leak | `org.lineageos.aperture` `RUN_ANY_IN_BACKGROUND` | `allow` (held Accelerometer `7h 53m` realtime in background) | Initially set `ignore`, then **reverted to `default`** (+ bucket `active`) while debugging missing shutter button; confirmed unrelated (button is `android:visibility="gone"` inside DumberOS `Aperture.apk`) | Already reverted (`default`) |

---

## Verified But Intentionally Left Untouched
- **microG GCM (`com.google.android.gms` `0.3.18`):** Checked `gcmstatus` — `com.whatsapp` is cleanly registered (`register_id` len `142`, `67` messages delivered, empty `last_error`, `allow_register=1`, `wake_for_delivery=1`).
- **Calendar whitelist:** Kept `ws.xsoh.etar` whitelisted so reminders stay timely.
- **WhatsApp companion history sync:** `HistorySyncCompanionWorker` ran 55 times since fresh install (`2026-12-19 19:43`, updated `2026-12-20 01:55`) — one-time initial sync, left to finish naturally.
- **Moovit (`com.tranzmate`):** Had `1h 31m 58s` accelerometer use; left unrestricted so background transit alerts don't break.
  - Optional later: `cmd appops set com.tranzmate RUN_ANY_IN_BACKGROUND ignore`
- **Audio HAL (`android.hardware.audio.service.mediatek`):** All 4 `AudioFlinger` output threads are cleanly in `Standby: yes` with `0` active tracks right now; the `39m 36s` CPU in `batterystats` was likely from calls/recording/testing across the 17 reboots.
- **Preferred network mode (`preferred_network_mode=9`):** Left untouched to avoid breaking VoLTE/calls on Cellcom IL (device was OOS `19.5%` in the previous window).
- **`acc` Magisk module (`accd.sh`):** Left untouched (minor CPU: ~`5m` total `sh` across 20h).
- **`treble-overlay-doov-r77pro.apk` (`power_profile.xml`):** Left untouched (only affects mAh estimates, not real drain).

---

## Post-Reboot Verification (2026-12-20 18:07 IST)
- **Reboot #1 (`snapshots/state_post_reboot.txt`):** Confirmed the initial fabricated overlay (`com.android.shell:EnableAutoPowerModes`) was cleared by Android 14 on reboot, reverting `config_enableAutoPowerModes` to `false`. All other changes persisted.
- **Fix:** Replaced with Magisk module `/data/adb/modules/enable_doze` using a `c 0,0` whiteout node at `system/product/overlay/TrebleDisableAutoPowerModes.apk` (zero `/system` modification, removable in Magisk Manager) and deleted the stale idmap cache.
- **Reboot #2 (`snapshots/state_post_reboot_v2.txt`):** All checks passed with **zero crashes**:
  - `TrebleDisableAutoPowerModes.apk`: hidden (`No such file or directory`)
  - `config_enableAutoPowerModes`: `true` (via `android.auto_generated_rro_product__`)
  - `deviceidle`: `light=1`, `deep=1` (`mLightEnabled=true`, `mDeepEnabled=true`)
  - `mAppIdleEnabled`: `true` (first time enabled!)
  - Standby buckets: `com.google.android.gms=5` (EXEMPTED), `com.metrolist.music=10` (ACTIVE); others start at `50` until next launch, then settle naturally.
  - User Doze whitelist: `ws.xsoh.etar` only
  - Global settings: `wifi_scan_always_enabled=0`, `ble_scan_always_enabled=0`, `mobile_data_always_on=0`, `wifi_wakeup_enabled=0`
  - `org.lineageos.aperture`: `RUN_ANY_IN_BACKGROUND: ignore` *(subsequently reverted to `default` while debugging missing shutter button)*
  - `com.whatsapp`: `Dexopt state: [status=speed-profile]`

## Follow-up Monitoring & Overnight Results (2026-12-21 13:30 IST)
- **Continuous uptime:** `18h 36m` (no reboots since `2026-12-20 18:54`, zero new tombstones).
- **Screen-off delta (`23:07` → `13:30`, `+12h 39m` screen-off):** **`+324 mAh` = `25.6 mAh/hr` (`0.87%/hr`)**, down ~60% from **`2.16%/hr`** baseline.
  - `Device full idling`: `2h 06m` → **`14h 18m`** (`+12h 12m`, ~96% of screen-off; longest stretch `4h 00m`).
  - `Device deep doze discharge`: `118` → **`412 mAh`** (`+294 mAh`).
  - Quiet overnight steps: `+2h 38m` (`to 73`), `+1h 55m` (`to 71`), `+1h 32m` (`to 70`), `+1h 09m` (`to 69`), `+1h 03m` (`to 68`).
- **Remaining wakeup source:** `WLAN timeout` added `+1h 15m 22s` (`+10,839×`), `SPM:122 wlan0` `5,256` wakeups (`1h 11m 48s`).

---

## Round 2: Low-Risk Phone Wi-Fi Cleanups & OpenWrt Tuning (2026-12-21)

Backup of OpenWrt original UCI files is on the router at `/root/backup_phone_wifi_20261221/` (`wireless.orig`, `dhcp.orig`); non-secret summary in [openwrt_before_20261221.txt](openwrt_before_20261221.txt).

| # | Target | Setting | Before | After | Rollback |
|---|--------|---------|--------|-------|----------|
| 6a | Phone | `global/wifi_networks_available_notification_on` | `1` | `0` | `settings put global wifi_networks_available_notification_on 1` |
| 6b | Phone | `global/auto_wifi` | `1` | `0` | `settings put global auto_wifi 1` |
| 6c | Phone | `com.facebook.aura` `RUN_ANY_IN_BACKGROUND` | `default` (`allow`) | `ignore` | `cmd appops set com.facebook.aura RUN_ANY_IN_BACKGROUND default` |
| 7a | OpenWrt (`<ROUTER_IP>`) | `wireless.default_radio0.dtim_period` (`<HOME_SSID>`) | unset (effective `2` in `hostapd`) | `3` (verified live in `/var/run/hostapd-phy0.conf`) | `uci delete wireless.default_radio0.dtim_period; uci commit wireless; wifi reload` |
| 7b | OpenWrt (`<ROUTER_IP>`) | `dhcp.lan.ra_mininterval` / `ra_maxinterval` / `ra_lifetime` | unset (odhcpd defaults ~200/600/1800s) | `600` / `1800` / `5400` | Delete the 3 UCI keys, `uci commit dhcp`, `/etc/init.d/odhcpd reload` |

- **Verified no mDNS/UPnP noise on OpenWrt:** No Avahi, `umdns`, `miniupnpd`, `minidlna`, or `wsdd` running. `ksmbd` (SMB sharing) was left untouched.
- **Intentionally left unchanged pending user choice:** `<SECONDARY_SSID>` Wi-Fi auto-connect was left enabled because the user asked to keep connecting to `<SECONDARY_SSID>` when signal is strong (see options: disable auto-connect manually vs Magisk global RSSI overlay on `com.android.wifi.resources`).

---

## Round 3: Follow-Up Audit, Regression Guard & Background App Trimming (2026-12-23)

### Measurements (`dumpsys batterystats`, `29h 18m` on battery, `7` system starts, Power Save ON 100%)
- **Screen-off drain (avg):** `678 mAh` (`23%`) over `25h 50m` = **`~0.89%/hr`** (`26.2 mAh/hr`), holding Round 2 gains (~59% below `2.16%/hr` baseline).
  - Quiet overnight 1% steps (`60%→56%`): **`0.36–0.43%/hr`**.
  - Busy daytime screen-off steps (`54%→48%`): **`0.72–1.91%/hr`**.
- **Deep Doze residency:** **`94.8%`** (`24h 30m` / `25h 50m`, longest stretch `4h 00m`).
- **Screen-off CPU awake ratio:** **`16.6%`** (`4h 17m` / `25h 50m`), down from `48%` baseline.
- **Screen-on drain:** `1,591 mAh` (`54%`) over `3h 28m` = **`~15.6%/hr`** (`70.3%` dim, `26.7%` dark, `3.1%` medium).
- **Battery health:** `charge_full=2946000 uAh`, `health=Good`, `cycle_count=2`.
- **Verified healthy:** `enable_doze` (`mLightEnabled=true`, `mDeepEnabled=true`, `mAppIdleEnabled=true`), `hide_broken_sensors` (`11/11` sensors running), `qin_gestures` v1.4 (`35.6s` total CPU over `29h`, Sensor 27 cleanly unregisters on screen-off), `acc` (`capacity=(5 101 70 75 false)`).
- **Notable findings:**
  - `com.whatsapp` (`u0a228`): `59m 00s` blamed partial wakelock (`71.6%` of all `1h 22m` partial wakelocks; `3h 08m 34s` JobScheduler time, `375` runs, `246` Wi-Fi / `25` mobile AP wakeups, killed once for `EXCESSIVE CPU USAGE`). Logcat showed `XmppLifecycleWorker` running back-to-back ~30s cycles while Battery Saver (`enable_datasaver=true`) ran 100% of battery time without WhatsApp exempted from Data Saver.
  - `global/mobile_data_always_on`: regressed back to `1` (`pkg:com.android.settings value:1 default:1 defaultSystemSet:true`), keeping cellular data (`ccmni0`) connected alongside Wi-Fi (`wlan0`).
  - microG MCS (`org.microg.gms.gcm.mcs.RECONNECT`): `430` wakeups across the `batterystats` window (`314` in the current `13.8h` boot ≈ every `2.6 min`), correlating with `836` connectivity changes (`569` Wi-Fi + `259` mobile) during daytime roaming on the secondary Wi-Fi (`WLAN timeout`: `1h 52m`, `SPM:122 wlan0`: `1,404` wakeups). Learnt heartbeats remained normal (`gcm_learnt_wifi=900000`, `gcm_learnt_mobile=569948`).

### Changes Applied

| # | Target | Setting / Action | Before | After | Rollback |
|---|--------|------------------|--------|-------|----------|
| 8a | Phone / `enable_doze` `v1.1` | `global/mobile_data_always_on` + boot-enforced `service.sh` | `1` (`pkg:com.android.settings`, `default:1`) | `0` (verified `ccmni0` disconnected while IMS/VoLTE stayed up); guarded at boot by `/data/adb/modules/enable_doze/service.sh` | `rm -f /data/adb/modules/enable_doze/service.sh` + `settings put global mobile_data_always_on 1` |
| 8b | WhatsApp (`u0a228`) | Data Saver exemption + force-stop & relaunch | Not in `restrict-background-whitelist` | Added UID `10228` to `restrict-background-whitelist` (keeps normal Doze limits); force-stopped and relaunched (`stopped=false`) | `cmd netpolicy remove restrict-background-whitelist 10228` |
| 8c | Aurora Store (`com.aurora.store`) | `RUN_ANY_IN_BACKGROUND` | `default` (`allow`) (`8m 07s` jobs, `180` notifications) | `ignore` | `cmd appops set com.aurora.store RUN_ANY_IN_BACKGROUND default` |
| 8d | Telegram (`org.telegram.messenger`) | `RUN_ANY_IN_BACKGROUND` | `default` (`allow`) (`5m 17s` `KeepAliveJob`, `86` Wi-Fi / `16` mobile AP wakeups) | `ignore` | `cmd appops set org.telegram.messenger RUN_ANY_IN_BACKGROUND default` |
| 8e | Google app (`com.google.android.googlequicksearchbox`) | `RUN_ANY_IN_BACKGROUND` | `default` (`allow`) | `ignore` (bound voice/assistant services remain available) | `cmd appops set com.google.android.googlequicksearchbox RUN_ANY_IN_BACKGROUND default` |

### Post-Apply Verification (2026-12-23 23:45 IST, while USB charging)
- `mobile_data_always_on=0`; active networks: Wi-Fi (`wlan0`) + IMS/VoLTE (`ccmni1`) only (`ccmni0` disconnected).
- `/data/adb/modules/enable_doze/service.sh` installed (`0755`, `u:object_r:system_file:s0`) and synced to `magisk_modules/enable_doze/service.sh` (`v1.1`).
- microG had `0` `RECONNECT` events in the 65s verification window.
- WhatsApp relaunched cleanly (`stopped=false`, TCP socket established), ran two 30s `XmppLifecycleWorker` jobs on startup (`SUCCESS`, `reschedule = false`). **Follow-up:** re-check `dumpsys batterystats` after a full unplugged day/night to confirm the Data Saver exemption reduces WhatsApp wakelock time on battery, and test Gemini corner swipe once.

---

## Round 4: Follow-Up Audit, Pepper/Gmail Trimming & `BpfNetMaps` Deep Doze Fix (`enable_doze` `v1.2`, 2026-12-24)

### Round 3 Before vs. After Delta (`2026-12-23 23:32` → `2026-12-24 20:03`, `+18.0h` on battery / `+15.8h` screen-off)
- **Overnight pure Deep Doze (`01:34` → `08:24`, 4% in `6h 50m`):** **`0.50–0.56%/hr`** (`03:22–05:17`: `2.4%` CPU awake, `0.52%/hr`).
- **Quiet daytime idle (`09:06` → `10:47`, 1% in `1h 41m`):** **`0.59%/hr`**.
- **Deep Doze residency:** **`95.1%`** (held vs `94.8%`).
- **Raw screen-off avg (skewed by calls/music/camera):** `1.27%/hr` (`589 mAh` / `15.8h`); `25.0%` awake ratio. Screen-on weighted steps `21.5%/hr` (skewed by `23m` Aperture camera + GPS ≈ `220 mAh`, `55%→48%` in `19m`).
- **Telegram (`org.telegram.messenger`):** Wi-Fi AP wakeups dropped `86` → `+3` (`89` total), mobile AP wakeups `16` → `+0`, `KeepAliveJob` `15` → `+5` (FCM pushes still delivered via microG).
- **microG `mcs.RECONNECT`:** `22.8/hr` (`314` in `13.8h`) → `14.7/hr` (`+302` in `20.5h`; `616` total vs `12` heartbeats).
- **WhatsApp (`com.whatsapp`):** `2.01` → `1.70 min/hr` partial wakelock (`12.8` → `12.4` job runs/hr). `XmppLifecycleWorker` still looped every ~30–60s in live `logcat` even while charging with Battery Saver/Data Saver off — confirms Data Saver was **not** the cause. Deep Doze paused it cleanly overnight (`0` jobs `01:35–08:24`).
- **Battery health:** `charge_full=2946000 uAh`, `health=Good`, `cycle_count=3`.
- **New background findings:**
  - `com.pepper.ldb` (Pepper Bank): held Accelerometer (`Sensor 1`) **`1h 13m 24s` in the background**.
  - Afternoon Wi-Fi wakeup storm (`17:07–18:33`, 3% in `85.6m` = `2.1%/hr`): `67.3%` CPU awake in Deep Doze, **`1,944` `wlan0` wakeups (`22.7/min`)**, `377` `WLAN timeout` aborts, plus `12` WhatsApp + `31` Gmail jobs.
  - `qin_gestures` `v1.6`: negligible (`~27s` CPU over `18h`, Sensor 27 cleanly unregisters on screen-off).

### Root Cause Found: microG `mcs.RECONNECT` Loop (`BpfNetMaps` Half-Initialized on DumberOS)
- Live reproduction with `dumpsys deviceidle force-idle` + `dexdump` on `/apex/com.android.tethering/javalib/service-connectivity.jar` + direct kernel BPF map dump proved:
  1. `netbpfload` creates all 13 `netd.o` maps cleanly (`map_netd_configuration_map` id `12`: `ARRAY`, 4B/4B × 2; `map_netd_uid_owner_map` id `19`: `HASH`, 4B/8B × 20,000).
  2. `BpfNetMaps.initBpfMaps()` opens `sConfigurationMap` and updates key `0`, then fails before opening `sUidOwnerMap` / `sCookieTagMap` (same `ServiceSpecificException: Failed to swap active stats map (code 22 / EINVAL)` logged by `NetworkStats` and `BatteryExternalStatsWorker` every few minutes).
  3. PHH's catch block in `BpfNetMaps.<init>()` logs `"PHH: Failed initialization BpfMaps, doing without it"` and leaves the system half-initialized: `sConfigurationMap` stays **non-null** (turning `DOZABLE_MATCH` `0x4` ON during Deep Doze: `512 → 516`), while `sUidOwnerMap` and `sCookieTagMap` stay **`null`** (`setUidRule`/`replaceUidChain` silently return, `exemptUids={}`).
  4. Direct BPF dump confirmed `map_netd_uid_owner_map` had **`0` entries**. Consequently, Deep Doze blocked **every UID `>= 10000`** (`EPERM`) — including `com.google.android.gms` (`10156`), `ws.xsoh.etar` (`10212`), and `com.android.systemui` (`10179`) — triggering microG's `SocketException` → `UnknownHostException: mtalk.google.com` → `5s → 10s → 20s → 30s` reconnect loop on every Deep Doze entry. *(UIDs `< 10000` passed normally.)*

### Changes Applied

| # | Target | Action | Before | After | Rollback |
|---|--------|--------|--------|-------|----------|
| 9a | Pepper Bank (`com.pepper.ldb`) | `RUN_ANY_IN_BACKGROUND` | `default` (`allow`) (`1h 13m` background accel) | `ignore` (persisted via `cmd appops write-settings`) | `cmd appops set com.pepper.ldb RUN_ANY_IN_BACKGROUND default` |
| 9b | Gmail (`com.google.android.gm`) | `RUN_ANY_IN_BACKGROUND` | `default` (`allow`) (`31` jobs in `17:07–18:33`; FCM registered cleanly, `74` pushes) | `ignore` (persisted via `cmd appops write-settings`) | `cmd appops set com.google.android.gm RUN_ANY_IN_BACKGROUND default` |
| 9c | `enable_doze` `v1.2` (`bpf_doze_allow` + `service.sh`) | Static ARM64 ELF (`scripts/build_bpf_doze_allow.py`, `2,095` bytes, SHA-256 `4e935e64...`) sets `DOZABLE_MATCH` (`0x4`) in `/sys/fs/bpf/netd_shared/map_netd_uid_owner_map` for all `system` + `user` Doze-whitelisted UIDs `>= 10000` at boot | `map_netd_uid_owner_map` empty (`0` entries); microG & Etar blocked in Deep Doze | **`11` entries seeded** (`10107`, `10114`, `10119`, `10156`, `10163`, `10168`, `10178`, `10181`, `10192`, `10201`, `10212`); non-whitelisted UIDs (`10228`, `10179`) remain blocked | Remove/disable `enable_doze` (or remove `bpf_doze_allow` lines from `service.sh`) + reboot |

### Verification (2026-12-24 21:05–21:07 IST)
- `cmd appops` persisted across reboot check (`pepper=ignore`, `gmail=ignore`, `mobile_data_always_on=0`, `deviceidle enabled=1`).
- `map_netd_uid_owner_map` verified live: `11` entries (`iif=0`, `rule=0x4`).
- Live `force-idle` ping test: `10107` **OK**, `10156` (microG) **OK**, `10212` (Etar) **OK**; `10228` (WhatsApp) **BLOCKED**, `10179` (SystemUI) **BLOCKED**.
- Live `logcat` inside Deep Doze (with `10156` & `10212` seeded): microG connected and logged in to `mtalk.google.com:5228` in `0.57s`, scheduled its normal `900s` heartbeat, and delivered live WhatsApp & Telegram FCM pushes with **zero** `UnknownHostException` loops. *(Note: `InetDiagMessage` still resets the live TCP socket once per Deep Doze entry because `sUidOwnerMap` in Java remains `null`; microG now reconnects cleanly on the first attempt and stays connected.)*

---

## Round 5: Day-2 Results & Battery Saver `HAPPY_BOX_MATCH` Fix (`enable_doze` `v1.3`, 2026-12-25)

### Overnight & Day-2 Measurements (`2026-12-24 20:03` → `2026-12-25 16:49`, `+18.56h` on battery / `+17.48h` screen-off)
- **Overnight pure Deep Doze (`22:13 → 07:13`, 9h):** `74% → 70%` = **`0.44%/hr` avg** (quietest steps: **`0.32%/hr`** `00:20→03:28`, **`0.36%/hr`** `03:28→06:14` — **best recorded**).
- **Screen-off average (full day):** **`0.91%/hr`** (`471 mAh` / `17.48h`, down from `1.27%/hr`).
- **Screen-off awake ratio:** **`12.1%`** (halved from `25.0%`; baseline was `48%`). Deep Doze residency: **`95.6%`**.
- **Cold-boot verified (`16:46` reboot):** `enable_doze v1.2` auto-seeded all `11/11` Doze-whitelisted UIDs, `mobile_data_always_on=0`, all 6 app restrictions intact, zero new tombstones.
- **Pepper Bank (`com.pepper.ldb`):** `+0s` new background accelerometer (completely stopped).
- **Gmail (`com.google.android.gm`):** `+25s` total `SyncManager` jobs over ~20h (`+1` Wi-Fi AP wakeup).
- **microG `mcs.RECONNECT`:** dropped `196 → 17` events in Battery History (`HEARTBEAT` `0 → 4`), **but** still hit one `10m`-capped backoff cycle (`22:15 → 01:03`, ~2s each) right after unplugging.

### Second Half of the `sUidOwnerMap == null` Bug Caught
- Simulating **unplugged + Battery Saver ON (`low_power=1`)** revealed:
  - Battery Saver's `enable_datasaver=true` switches `iptables` `bw_data_saver` to `-j REJECT --reject-with icmp-port-unreachable`.
  - `bw_happy_box` checks `HAPPY_BOX_MATCH` (`0x1`) in `map_netd_uid_owner_map` via `prog_netd_skfilter_allowlist_xtbpf`.
  - Because `sUidOwnerMap == null`, **no UID had bit `0x1`** — blocking **both** `microG` (`10156`, `ECONNREFUSED` on ports `5228`/`443`) **and** `WhatsApp` (`10228`, so Round 3's Data Saver exemption had never taken effect) whenever unplugged with Battery Saver ON, even outside Doze!

### Fix Applied (`enable_doze` `v1.3`, `versionCode=103`)
- Updated `scripts/build_bpf_doze_allow.py` (`bpf_doze_allow`, `2,095` bytes, SHA-256 `2c384c5bfcf22cbefcd85bba3feb7eb2f5dee5c42640414c8efb8c23ed29dcba`) to support `--happy` (ORs `HAPPY_BOX_MATCH = 0x1` while preserving existing bits).
- Updated `magisk_modules/enable_doze/service.sh` to seed both:
  - `DOZABLE_MATCH` (`0x4`) for all `system` + `user` Doze-whitelisted UIDs `>= 10000`.
  - `HAPPY_BOX_MATCH` (`0x1`) for all Data Saver-whitelisted UIDs `>= 10000` (`cmd netpolicy list restrict-background-whitelist`: `10107`, `10156`, `10192`, `10228`).
- Deployed live to `/data/adb/modules/enable_doze/` (`0755`, `u:object_r:system_file:s0`, LF endings); `map_netd_uid_owner_map` verified: `12` entries (`10107`/`10156`/`10192` = `0x5`, `10228` = `0x1`, remaining 8 Doze UIDs = `0x4`).

### Live Verification (Simulated Unplugged + Battery Saver ON)
- **Awake (`bw_data_saver=REJECT`):** `10156` (microG) **OK** (`107 ms`), `10228` (WhatsApp) **OK** (`101 ms`); `10212` (Etar) & `10255` (Pepper) blocked (`Destination Port Unreachable`).
- **Inside Deep Doze (`DOZABLE_MATCH` + `bw_data_saver=REJECT`):** `10156` (microG) **OK** (`336 ms`); `10228` (WhatsApp) **BLOCKED** (`Operation not permitted`); `10212` & `10255` blocked.
- **microG `logcat` inside unplugged Battery Saver + Deep Doze:** connected to `mtalk.google.com:5228`, activated SSL, scheduled `900s` heartbeat, and logged in with **zero** `ECONNREFUSED` or `UnknownHostException` errors. State restored cleanly (`unforce`, `low_power=0`, `battery reset`).

---

## Round 6: Day-4 Audit, Secondary AP DHCP Flapping, Aperture Leak & FakeStore `HAPPY_BOX_MATCH` (2026-12-27)

### Measurements (`dumpsys batterystats`, `2026-12-26 09:15` → `2026-12-27 20:47`, `1d 4h 0m` on battery)
- **Battery hardware:** Healthy (`charge_full=2946000 uAh`, `health=Good`, `cycle_count=4`, `24.6°C`, USB charging at `34%`).
- **Raw screen-off avg:** `1,149 mAh` (`39%`) over `23h 30m` = **`1.66%/hr`** (`48.9 mAh/hr`), skewed upward vs Round 5 (`0.91%/hr`) by:
  - **Screen-off audio/BT:** Metrolist (`1h 16m` audio, `38m 47s` wakelock) + AntennaPod (`35m 38s` audio, `26m 25s` wakelock) + `bt_drv` (`1h 12m`), draining `5.5–5.7%/hr` during playback steps.
  - **Cellular OOS:** `11h 02m` (**`39.5%`**) out of service (`ccmni_md1` `51m 30s`, `ttyC0` `43m 43s`, `CCIF_AP_DATA` `21m 11s` / `1,425×`).
  - **Force reboot (`reboot,longkey`) at `15:37`:** Instant fuel-gauge jump **`60% → 53%`** (`-7%` across boot).
  - **Secondary Wi-Fi AP DHCP-failure flapping post-reboot (`15:37 → 20:45`, `3.76h` on Wi-Fi):**
    - `wlan0` wakeups: `140/hr` (pre-reboot) → **`369/hr`** (`1,388` in `3.76h`).
    - `WLAN timeout` aborts: `14.5/hr` (pre) → **`108/hr`** (`406`, **7.4× higher**).
    - `DhcpClient.wlan0.KICK`: `14` → **`54`**; `EVENT_PROVISIONING_TIMEOUT`: `2` → **`10`**; `IpReachabilityMonitor.wlan0`: `0` → **`20`**.
    - `WifiBlocklistMonitor` blocklisted a single 2.4 GHz `<SECONDARY_SSID>` BSSID (`2437 MHz`, `TYPE_OPEN`, different OUI from the working 5 GHz `<SECONDARY_SSID>` APs) **3×** with `REASON_DHCP_FAILURE` (`17:42` 5m, `18:12` 10m, `20:00` 20m), causing all 4 post-reboot microG reconnect bursts (`25` `RECONNECT`s, `4.87/hr` vs `1.14/hr` pre-reboot).
    - Quiet Deep-Doze 1% steps: `0.62–0.95%/hr` (clean `<HOME_SSID>` Wi-Fi pre-reboot), `1.32–1.64%/hr` (cell), `1.23–1.66%/hr` (`18:46–20:10` post-reboot Wi-Fi, `726` `wlan0` wakes / `147` `WLAN timeout`s in `84m`).
- **Verified healthy across `15:37` reboot:**
  - `enable_doze v1.3`: `TrebleDisableAutoPowerModes.apk` hidden, `mLightEnabled=true`, `mDeepEnabled=true`, `mAppIdleEnabled=true`, all 6 scan/radio settings `0` (`ccmni0` DOWN, `ccmni1` IMS/VoLTE UP).
  - `microG` (`0.3.19.252432`, updated `2026-12-27 01:36`, UID `10156`): `gcm_learnt_wifi=900000`, `gcm_learnt_mobile=900000`; reconnected to `mtalk.google.com:5228` in `~1.0s` while unplugged with `low_power=1` (`20:44:00`), `274` pre-reboot + `103` post-reboot GCM pushes, zero `UnknownHostException` loops.
  - `com.pepper.ldb`: `ignore` (`3s` CPU, `0s` sensors); `com.google.android.gm`: `ignore` (`36s` sync, `5` mobile AP wakeups); `org.telegram.messenger`: `ignore` (`6m 56s` `KeepAliveJob`, `21` mobile AP wakeups); `com.qin.gestures` `v1.6`: `78s` total CPU (`Sensor 27` cleanly unregisters on screen-off); `hide_broken_sensors` `v1.0`: `11/11` sensors healthy; zero new tombstones since `2026-12-19`.
- **Remaining app-level findings:**
  - `org.lineageos.aperture` (`u0a165`): background Accelerometer leak returned (`1h 55m 8s` background `Sensor 1` vs `9m 4s` foreground camera) after being reverted to `default` in Round 1.
  - `com.whatsapp` (`u0a228`): `1h 44m 18s` `SystemJobService` partial wakelock (`40.4%` of all `4h 18m` partial wakelocks), `4h 40m 51s` job time, `404` mobile AP wakeups, `40–44` `+job/hr`; `XmppLifecycleWorker` still loops every ~30s when awake (Deep Doze still contains it: only `10 / 1,219` `+job` starts ran in `device_idle=full`).
  - `com.google.android.gms` (`u0a156`): `34m 32s` background GPS (`24m 9s` blamed realtime, `41×`; `68` `+gps` events pre-reboot vs `3` post-reboot), likely tied to `semanticlocationhistory` / Maps/Waze/Moovit polling.
  - `com.android.vending` (`u0a151`, updated `01:36` to `0.3.19.52225`): logged `ECONNREFUSED` on `play-fe.googleapis.com:443` around `20:45:17–23` because UID `10151` was not in `HAPPY_BOX_MATCH`.

### Changes Applied

| # | Target | Action | Before | After | Rollback |
|---|--------|--------|--------|-------|----------|
| 10a | Aperture (`org.lineageos.aperture`) | `RUN_ANY_IN_BACKGROUND` | `default` (`allow`) (`1h 55m` background accel leak) | `ignore` (persisted via `cmd appops write-settings`) | `cmd appops set org.lineageos.aperture RUN_ANY_IN_BACKGROUND default` |
| 10b | OneDrive (`com.microsoft.skydrive`) | `RUN_ANY_IN_BACKGROUND` | `default` (`allow`) (`6m 58s` CPU in `28h`, active in `top`) | `ignore` (persisted via `cmd appops write-settings`) | `cmd appops set com.microsoft.skydrive RUN_ANY_IN_BACKGROUND default` |
| 10c | FakeStore (`com.android.vending`, `10151`) | Data Saver whitelist + `HAPPY_BOX_MATCH` (`0x1`) | Not in `restrict-background-whitelist`; blocked by `bw_data_saver` under Battery Saver | Added `10151` to `restrict-background-whitelist` (`10107 10151 10156 10192 10228`) and seeded `--happy 10151` live (auto-reseeded on boot by `enable_doze` v1.3 `service.sh`; **not** added to Doze whitelist) | `cmd netpolicy remove restrict-background-whitelist 10151` |

### Post-Apply Verification (2026-12-27 21:01 IST)
- `cmd appops get org.lineageos.aperture RUN_ANY_IN_BACKGROUND` → `ignore`; `com.microsoft.skydrive` → `ignore`; both verified present in `/data/system/appops.xml`.
- Zero active Aperture/OneDrive sensors in `dumpsys sensorservice`.
- `cmd netpolicy list restrict-background-whitelist` → `10107 10151 10156 10192 10228`; `bpf_doze_allow --happy 10151` exited `0`.
- **Open follow-ups:** disable auto-connect on `<SECONDARY_SSID>` (or block its broken 2.4 GHz AP if managed), audit microG's `34.5m` background GPS, and check whether updating WhatsApp (`2.27.1.71`, `2026-12-20`) clears the awake `XmppLifecycleWorker` loop.

---

## Round 7: Full Read-Only System Bug Hunt, Etar `AlertWorker` Fix & Orphaned Job Cleanup (2026-12-31)

Read-only sweep against `192.168.1.118:5555` (fresh boot, `up 2–3 min`, `Enforcing` SELinux, `charge_full=2946 mAh`, `low_power=1`, `global.mobile_data_always_on=0`, all 6 radio/scan settings `0`, `accd` running, `bpf_netmaps_fix` `v2.0` live).

### Health Check & Ruled-Out Noise
- **Clean stability baseline:** Zero new tombstones (all from `2026-12-19`), single old ANR (`com.waze`, `2026-12-26`), all recent `SYSTEM_LAST_KMSG`s are clean `reboot`s (note `ro.boot.bootreason=reboot_longkey` looks stale).
- **SELinux:** `Enforcing`; only minor `hal_fingerprint_oppo_compat` denials (`find` on missing `oppo`/`oplus` fingerprint hwservices) and `2` `untrusted_app_30` `netlink_route_socket` denials.
- **`dmesg` `Call trace:` at `141.315s`:** Benign MTK debug `dump_stack()` inside `_primary_path_unlock()` during `primary_display_resume()`.
- **Other benign GSI/vendor noise:** `RILMUXD` (`EINTR`) + `RmcOemUrcHandler` (`rfCableStatusReaderLoop: count:-1`, ~7×/18s), `SoundTriggerMiddlewareImpl`, `WiredAccessoryManager` (`qcom,msm-ext-disp`), `BootReceiver` (`trace_pipe`), `keystore2` (`STRONGBOX`), `treble-overlay-tethering-nobpf.apk` (properly skipped).
- **Device overlay mismatch noted (left untouched):** `me.phh.treble.overlay.doov.r77pro` is `[x]` enabled on the F22 Pro and overrides `framework-res` `xml/power_profile`; `batterystats` still uses the kernel's `2946 mAh` capacity, so this only affects per-app mAh *estimates*.
- **WhatsApp (`u0a228`):** Still top background burner in `--charged` window (`1h 02m 14s` partial wakelock, `40m 04s` CPU, `WiFi kernel active time: 4h 03m / 12h 07m`, `33.4%`). Left untouched (user-side update).
- **Security reminder:** `adbd` is bound on `*:5555` (`wadb` running) — disable when finished debugging.
- **Full BPF `ARRAY` map blast-radius audit:** Recorded in [docs/06-bpf-netmaps-stats-bug.md](../06-bpf-netmaps-stats-bug.md) (`timeInState` BPF maps broken at boot with working procfs fallback; `odrefresh` runs `0.46 s` before `post-fs-data.sh`, so `rm -f` must stay).

### Changes Applied

| # | Target | Action | Before | After | Rollback |
|---|--------|--------|--------|-------|----------|
| 11a | Etar (`ws.xsoh.etar`, `v1.0.59`, `targetSdk=37`) | Re-added to Doze whitelist (`dumpsys deviceidle whitelist +ws.xsoh.etar`) | Reinstalled at `2026-12-31 02:08:03` with new UID `10261` (lost old UID `10212` exemption); `AlertWorker` threw `ForegroundServiceStartNotAllowedException` **38× in 3 min** (`mAllowStartForeground false`) | Whitelisted (`user,ws.xsoh.etar,10261`); `sUidOwnerMap` natively populated `10261`/`20261 DOZABLE_MATCH`; live `EVENT_REMINDER` test ran `AlertWorker` foreground service cleanly (`Worker result SUCCESS`, `0` exceptions). User's `REJECT_ALL` (`262144`) network policy left untouched. | `dumpsys deviceidle whitelist -ws.xsoh.etar` |
| 11b | Orphaned `com.google.android.syncadapters.calendar` job (`JOB #u0a259/111007999`) | Backed up `/data/system/job/jobs_10259.xml` → `/data/adb/jobs_10259.xml.bak` and deleted `/data/system/job/jobs_10259.xml` (`cmd jobscheduler cancel` failed with `rc=24: Package not found`) | Uninstalled package persisted a daily job spamming `E JobScheduler.Background: Couldn't determine stopped state for unknown package` **134× in 3 min** | File removed on disk (clears from memory on next reboot; other uninstalled-package refs in `notification_policy.xml`/`packages.xml`/`app_idle_stats.xml` left untouched) | `cp /data/adb/jobs_10259.xml.bak /data/system/job/jobs_10259.xml` + reboot |

### Live Verification (2026-12-31 03:04 IST)
- `dumpsys deviceidle whitelist | grep etar` → `user,ws.xsoh.etar,10261`
- `dumpsys connectivity trafficcontroller | grep -E '10261|20261'` → `10261 DOZABLE_MATCH`, `20261 DOZABLE_MATCH`
- Live broadcast `am broadcast -n ws.xsoh.etar/com.android.calendar.alerts.AlertReceiver -a android.intent.action.EVENT_REMINDER` → `Successfully set worker to run in foreground` + `Worker result SUCCESS` (zero `ForegroundServiceStartNotAllowedException`).
- `/data/system/job/jobs_10259.xml` confirmed absent; backup saved at `/data/adb/jobs_10259.xml.bak`.
- **Follow-up after next reboot:** confirm `dumpsys jobscheduler | grep -c syncadapters.calendar` → `0` and `E JobScheduler.Background` spam is gone.
