# 06 — `BpfNetMaps` `EINVAL (22)` Kernel Bug (`0 MB` Mobile Data & Half-Initialized BPF Maps)

Investigation performed read-only on **2026-12-30** against the live **DUOQIN F22 Pro** running **DumberOS 21** (Android 14 / SDK 34, Linux `4.19.191 #1 SMP PREEMPT Wed Nov 8 10:32:15 CST 2023 aarch64`). All temporary probe binaries were removed immediately and no BPF map values were modified.

---

## Executive Summary

1. **Why *Settings → Mobile data usage* shows `0 MB`:** This specific `4.19.191` kernel rejects `BPF_MAP_UPDATE_ELEM` with **`-EINVAL (-22)` for every `BPF_MAP_TYPE_ARRAY` index `>= 1`** — even as `root` and even on a brand-new temporary array map. Index `0` succeeds (`0`).
2. **One bug causes two major symptoms:**
   - `BpfNetMaps.initBpfMaps()` fails at `key = 1` (`CURRENT_STATS_MAP_CONFIGURATION_KEY`) and aborts **before** opening `sUidOwnerMap`, `sUidPermissionMap`, `sCookieTagMap`, `sDataSaverEnabledMap`, and `sIngressDiscardMap`. PHH's catch block swallows the exception, leaving `BpfNetMaps` half-initialized (the exact reason `enable_doze` needed `bpf_doze_allow`).
   - `BpfNetMaps.swapActiveStatsMap()` fails trying to flip `key = 1` (`0 ↔ 1`) on every poll, so `NetworkStatsService` never saves any stats (`0 MB` in Settings, empty `/data/misc/apexdata/com.android.tethering/netstats/`, continuous logcat spam from `NetworkStats` and `BatteryExternalStatsWorker`).
3. **Good news — the kernel *is* tracking traffic:** `map_netd_stats_map_A`, `map_netd_iface_stats_map`, and `map_netd_app_uid_stats_map` are all actively populated right now. Only `map_netd_stats_map_B` is empty because `key = 1` is stuck at `0`.

---

## Symptoms & Environment

- **Kernel BPF configs (all enabled):**
  - `CONFIG_BPF=y`, `CONFIG_BPF_SYSCALL=y`, `CONFIG_BPF_JIT=y`, `CONFIG_BPF_JIT_ALWAYS_ON=y`, `CONFIG_BPF_EVENTS=y`
  - `CONFIG_CGROUP_BPF=y`, `CONFIG_NET_CLS_BPF=y`, `CONFIG_NETFILTER_XT_MATCH_BPF=y`
  - `CONFIG_NET_SCH_INGRESS=y`, `CONFIG_NET_CLS_ACT=y`
  - `CONFIG_MEMBARRIER=y`, `CONFIG_ARCH_HAS_MEMBARRIER_SYNC_CORE=y`
- **No legacy fallback:** `/proc/net/xt_qtaguid/` does not exist on this kernel.
- **Note on `treble-overlay-tethering-nobpf.apk`:** Present at `/system/product/overlay/treble-overlay-tethering-nobpf.apk` (`12,638` bytes); only disables tethering BPF offload, not `BpfNetMaps`.
- **`dumpsys netstats detail`:** `Dev stats`, `Xt stats`, `UID stats`, and `UID tag stats` all show `0` bytes / empty history.
- **`/data/misc/apexdata/com.android.tethering/netstats/`:** Contains only metadata (`import.*`, `fastdatainput.*`), zero stats history files.
- **Logcat error (every poll):**
  ```text
  E NetworkStats: Caused by: android.os.ServiceSpecificException: Failed to swap active stats map (code 22)
      at android.net.connectivity.com.android.server.BpfNetMaps.swapActiveStatsMap(BpfNetMaps.java:832)
      at android.net.connectivity.com.android.server.net.NetworkStatsFactory.requestSwapActiveStatsMapLocked(NetworkStatsFactory.java:185)
      at android.net.connectivity.com.android.server.net.NetworkStatsFactory.readNetworkStatsDetail(NetworkStatsFactory.java:210)
      at android.net.connectivity.com.android.server.net.NetworkStatsService.readNetworkStatsUidDetail(NetworkStatsService.java:3093)
  ```
  (`BatteryExternalStatsWorker` hits the exact same `BpfNetMaps.swapActiveStatsMap()` failure.)

---

## Bytecode Analysis (`com.android.tethering` APEX)

Inspected `/apex/com.android.tethering/javalib/service-connectivity.jar` (`classes.dex`, `1,681,384` bytes) and `framework-connectivity.jar` (`classes.dex`, `1,756,143` bytes).

- **`BpfNetMapsConstants`** (`framework-connectivity.jar`):
  - `UID_RULES_CONFIGURATION_KEY = 0`
  - `CURRENT_STATS_MAP_CONFIGURATION_KEY = 1`
- **`BpfMap`** (`framework-connectivity.jar`):
  - `getValue()` (`code_off=0x77758`) → `nativeFindMapEntry(fd, key)`
  - `updateEntry()` (`code_off=0x77b3c`) → `nativeWriteToMapEntry(fd, key, val, 0 /* BPF_ANY */)`
- **`BpfNetMaps.swapActiveStatsMap()`** (`service-connectivity.jar`, `code_off=0x6f458`):
  - `try 1` (`@0x00d..@0x02c`) wraps **only**:
    1. `sConfigurationMap.getValue(CURRENT_STATS_MAP_CONFIGURATION_KEY)` (`key = 1`)
    2. `sConfigurationMap.updateEntry(CURRENT_STATS_MAP_CONFIGURATION_KEY, new Struct.U32(next))` (`key = 1`)
  - Catch handler (`@0x03b..@0x045`) converts `ErrnoException` into `ServiceSpecificException(e.errno, "Failed to swap active stats map")`.
  - **`mDeps.synchronizeKernelRCU()` (`@0x02e`) is outside `try 1`** — it is *not* the culprit (it would throw `"synchronizeKernelRCU failed"` instead).
- **`BpfNetMaps.initBpfMaps()`** (`service-connectivity.jar`, `code_off=0x6e8e4`):
  1. `@0x004`: `sConfigurationMap = getConfigurationMap()` — succeeds; field stays non-null.
  2. `@0x015`: `sConfigurationMap.updateEntry(0, ...)` — succeeds.
  3. `@0x021`: `sConfigurationMap.updateEntry(1, ...)` — **throws `ErrnoException(EINVAL = 22)`**, aborting `initBpfMaps()`.
  4. Never executed: `getUidOwnerMap()`, `getUidPermissionMap()`, `getCookieTagMap()`, `getDataSaverEnabledMap()`, `getIngressDiscardMap()`.
- **`BpfNetMaps.<init>()`** (`service-connectivity.jar`, `code_off=0x6e2e0`):
  - PHH catch block logs `"PHH: Failed initialization BpfMaps, doing without it"` and continues with `sConfigurationMap != null` and the other 5 maps `null`.

---

## Live Kernel Syscall Probe Results

Executed minimal static ARM64 ELF probes calling `syscall(__NR_bpf, ...)` directly as `root`:

### 1. `/sys/fs/bpf/netd_shared/map_netd_configuration_map`
```text
obj_get fd   = 3
get_info ret = 0
type         = 2 (BPF_MAP_TYPE_ARRAY)
id           = 12
key_size     = 4
value_size   = 4
max_entries  = 2
map_flags    = 0x0
lookup(0)    = 0, val = 524 (0x20c)
lookup(1)    = 0, val = 0   (0x0)
```
No-op / flip tests:
```text
update(key=0, val=524, BPF_ANY=0)     =  0
update(key=0, val=524, BPF_EXIST=2)   =  0
update(key=1, val=0,   BPF_ANY=0, sz=32)  = -22 (-EINVAL)
update(key=1, val=0,   BPF_ANY=0, sz=120) = -22 (-EINVAL)
update(key=1, val=0,   BPF_EXIST=2)       = -22 (-EINVAL)
update(key=1, val=1,   BPF_ANY=0)         = -22 (-EINVAL)
```

### 2. Fresh Temporary `BPF_MAP_TYPE_ARRAY` Maps
Created via `BPF_MAP_CREATE` (`type=2`, `key_size=4`, `value_size=4`):
- `max_entries = 2`: `update(0, 123) = 0`, `update(1, 456) = -22 (-EINVAL)`
- `max_entries = 4`: `k=0: 0`, `k=1: -22`, `k=2: -22`, `k=3: -22`

> **Root cause confirmed:** This is **not** a permission, SELinux, `key_size`/`value_size`, `bpf_attr` size, or `synchronizeKernelRCU` issue. The kernel itself rejects `BPF_MAP_UPDATE_ELEM` with `-EINVAL` for any `ARRAY` map index `>= 1`. (`HASH` maps are unaffected — `enable_doze`'s `bpf_doze_allow` updates UIDs in `map_netd_uid_owner_map` cleanly.)

### 3. Live Population of All `netd` BPF Maps (`get_next_key(NULL)`: `0` = has entries, `-2` = empty)
| Map | Result | Notes |
| --- | --- | --- |
| `map_netd_configuration_map` | `0` | Populated (`key 0 = 524`, `key 1 = 0`) |
| `map_netd_stats_map_A` | `0` | **Live traffic stats actively written here** |
| `map_netd_stats_map_B` | `-2` | Empty — never swapped because `key 1` stays `0` |
| `map_netd_iface_stats_map` | `0` | **Live per-interface stats** |
| `map_netd_app_uid_stats_map` | `0` | **Live per-UID stats** |
| `map_netd_uid_owner_map` | `0` | Populated only by `enable_doze`'s `bpf_doze_allow` |
| `map_netd_uid_permission_map` | `-2` | Empty — never opened in `initBpfMaps()` |
| `map_netd_cookie_tag_map` | `0` | Written by kernel `prog_netd_cgroupsock_inet_create` |
| `map_netd_data_saver_enabled_map` | `0` | 1-element `ARRAY` (key `0` always exists) |
| `map_netd_ingress_discard_map` | `-2` | Empty — never opened in `initBpfMaps()` |

---

## Current Workaround (Already Shipped in `qin_gestures` `v1.8`)

- `EdgeSwipeDaemon` tracks persistent, reboot-safe metered cellular bytes from `/proc/net/dev` (summing `ccmni*`, excluding IMS `ccmni1` and `ccmni-lan`) in `/data/adb/qin_cell_stats.state`, keyed on `/proc/stat` `btime`.
- `DataQuotaManager` prefers `NetworkStatsManager` when non-zero and automatically falls back to the `[kernel]` counter, syncing combined usage with the companion `we826-t2-openwrt-4g-il` router (`http://192.168.1.1/cgi-bin/sim-quota`).
- **Pros:** Zero APEX/boot risk, survives GSI updates, fixes combined 100 GB tracking/tile/alerts.
- **Limitation:** Does not populate Android's built-in *Settings → Mobile data usage* screen, per-app cellular history, or `uid_permission_map`.

---

## Options & Recommendations to Continue

### Option 1 — Keep the `qin_gestures` `v1.8` workaround *(lowest risk)*
If accurate combined 100 GB tracking is the main goal, leave the APEX untouched and rely on `/proc/net/dev` in `qin_gestures` `v1.8`.

### Option 2 — Userspace APEX Patch on `com.android.tethering` *(true userspace fix)*
Split cleanly into two steps so you can validate boot safety incrementally:

1. **Step A — Fix `BpfNetMaps` initialization + stop logcat spam (`service-connectivity.jar`):**
   - In `BpfNetMaps.initBpfMaps()` (`0x6e8e4`), skip `updateEntry(1, 0)` (key `1` is already `0` = `SELECT_MAP_A` on boot). All 5 remaining maps (`sUidOwnerMap`, `sUidPermissionMap`, `sCookieTagMap`, `sDataSaverEnabledMap`, `sIngressDiscardMap`) will then initialize natively.
   - In `BpfNetMaps.swapActiveStatsMap()` (`0x6f458`), return immediately without touching key `1` (stops the `NetworkStats` / `BatteryExternalStatsWorker` `EINVAL` spam).
   - **Bonus:** Fixes `uid_permission_map` and native Doze/Data Saver management (including `InetDiagMessage` socket reset behavior) — and likely lets you retire `enable_doze`'s `bpf_doze_allow` helper.
2. **Step B — Fix native *Settings → Mobile data usage* & per-app stats:**
   - Because `stats_map_B` stays empty, `NetworkStatsFactory` / `libnetworkstats.so` must read from the active **`stats_map_A`** (or the non-swapping cumulative `map_netd_iface_stats_map` / `map_netd_app_uid_stats_map`) instead of expecting an `A ↔ B` swap.
   - *Design care:* Reading `stats_map_A` without swapping requires diffing against a saved baseline (or reading cumulative maps) to avoid double-counting or dropping concurrent updates.

#### Important Caveats for Option 2
- **APEX mounting:** `/apex/com.android.tethering/` is mounted separately from `/system`. Test Magisk bind-mount timing carefully (`post-fs-data.sh` vs. `service.sh` and `oat`/art cache handling) and keep a clean rollback flag/backup of the original files.
- **Update fragility:** Version-pin the patch by SHA-256 against the exact `service-connectivity.jar` / `libnetworkstats.so` build; DumberOS GSI updates may change the APEX.
- **Re-test `enable_doze`:** Once `sUidOwnerMap` initializes natively, re-verify Deep Doze (`DOZABLE_MATCH`), unplugged Battery Saver (`HAPPY_BOX_MATCH`), microG push (`10156`), and WhatsApp (`10228`) with and without `bpf_doze_allow`.

### Option 3 — Kernel Fix *(not recommended)*
Fixing `array_map_update_elem` directly is impractical without kernel source (and binary-patching the stock `4.19.191` kernel carries high boot-risk compared to Options 1 and 2).

---

## Suggested First Task When Continuing in `qin_F22`
1. Decide whether you want **Option 1** (stay with `qin_gestures` `v1.8`) or **Option 2** (build a SHA-256-verified Magisk patch for `com.android.tethering`).
2. If pursuing Option 2, start with **Step A only** (`initBpfMaps` + `swapActiveStatsMap` in `service-connectivity.jar`), verify Magisk APEX override works cleanly across a cold boot and `sUidOwnerMap` is populated natively, and inspect `libnetworkstats.so` (`parseBpfNetworkStatsDetail` / `parseBpfNetworkStatsDev`) for **Step B**.

---

## Step 0 & Step A Resolution Log (**2026-12-30**)

**Status:** **Option 2 — Step A implemented, flashed, and verified live after cold boot.** (Step B remains optional / deferred; `qin_gestures` `v1.8` continues handling combined 100 GB tracking.)

### Step 0 Findings (GSI Image + Live Device)
- **APEX storage:** `/system/apex/com.android.tethering.capex` (`11,047,466` bytes, compressed APEX containing `original_apex` → `apex_payload.img` ext4 image). Live device mounts `/dev/block/dm-6` on both `/apex/com.android.tethering@350090000` and `/apex/com.android.tethering` (`ro.apex.updatable=true`).
- **Classpath:** `service-connectivity.jar` is **only** in `SYSTEMSERVERCLASSPATH` (not `BOOTCLASSPATH`).
- **Preopt / ART cache locations:**
  - No `oat/` directory inside `apex_payload.img`.
  - System preopt artifacts live in `/system/framework/oat/arm64/`: `apex@com.android.tethering@javalib@service-connectivity.jar@classes.{odex,vdex}` (+ `.fsv_meta`).
  - Live device also had `odrefresh`-generated cache files in `/data/misc/apexdata/com.android.art/dalvik-cache/arm64/apex@com.android.tethering@javalib@service-connectivity.jar@classes.{art,odex,vdex}` (mapped into `system_server`).
- **JAR properties:** `service-connectivity.jar` (`1,714,674` bytes), stock SHA-256 `adb3e23e94bf5f34abab798b62c0369b0f4fb1de573bd7409d8db0111336221c`. `classes.dex` (`1,681,384` bytes) is `ZIP_STORED` (`compress_type = 0`) with no JAR signature.
- **Exhaustive `CURRENT_STATS_MAP_CONFIGURATION_KEY` (`1`) audit:**
  - `framework-connectivity.jar`: only referenced in `BpfNetMapsConstants.<clinit>()`.
  - `service-connectivity.jar`: only written in `BpfNetMaps.initBpfMaps()` (`0x018..0x024`) and `BpfNetMaps.swapActiveStatsMap()` (`0x00d..0x02b`); read-only in `dumpCurrentStatsMapConfig()`.

### Step A Patch & Magisk Module (`bpf_netmaps_fix` `v1.0`)
- **Patcher script:** [`scripts/patch_service_connectivity.py`](../scripts/patch_service_connectivity.py)
- **Magisk module:** `magisk_modules/bpf_netmaps_fix/` (`id=bpf_netmaps_fix`, `version=v1.0`)
  - Packaged zip: `_local_cloud_backup/releases/qin_f22_bpf_netmaps_fix_v1.0.zip` (`4,692` bytes, LF line endings verified).
- **Exact bytecode patches (`classes.dex`, `dex_off = 0x3b58` / `15192`):**
  1. `BpfNetMaps.initBpfMaps()` (`code_off=0x6e8e4`, `0x018`, `dex+0x6e924`, jar offset `468092`):
     - `62 00 57 04` (`sget-object v0, sConfigurationMap`) → `28 0c 00 00` (`goto -> 0x024; nop`)
     - Skips `sConfigurationMap.updateEntry(CURRENT_STATS_MAP_CONFIGURATION_KEY, 0)` so all 5 remaining BPF maps initialize natively.
  2. `BpfNetMaps.swapActiveStatsMap()` (`code_off=0x6f458`, `0x000`, `dex+0x6f468`, jar offset `470976`):
     - `1a 00 63 38` (`const-string v0, "swapActiveStatsMap is not available..."`) → `0e 00 00 00` (`return-void; nop`)
     - Returns cleanly without touching `key = 1`, eliminating `EINVAL (22)` spam.
- **Patched checksums:**
  - `classes.dex` Adler-32 (`jar+15200`): `41 36 b9 ea` (`0xeab93641`)
  - `classes.dex` SHA-1 (`jar+15204`): `3d 55 80 dc 4e 2f cd e6 bf 2a 97 2d 8f 2e 53 2a 74 0f 61 c1`
  - ZIP LFH CRC-32 (`jar+15164`) & CD CRC-32 (`jar+1713576`): `5f 9e df f1` (`0xf1df9e5f`)
  - Patched `service-connectivity.jar` SHA-256: `c3cd52e0a7192b471600416337849c375911bbae4a26154cb873154a45272c62`
- **Safety / rollback design:**
  - `customize.sh` patches the device's own `service-connectivity.jar` in-place (zero redistributed binaries), verifies exact stock & post-patch SHA-256, runs live `/apex/com.android.art/bin/dex2oat64 --compiler-filter=verify`, creates OAT whiteouts (`mknod c 0 0`) in `$MODPATH/system/framework/oat/arm64/`, and clears `dalvik-cache` / `apexdata/com.android.art/dalvik-cache`.
  - `post-fs-data.sh` checks `/data/adb/bpf_netmaps_fix.disable`, verifies both source (`PATCHED_SHA`) and target (`STOCK_SHA`) SHA-256 before `mount -o bind`, preserves SELinux context (`u:object_r:system_file:s0`), clears stale `dalvik-cache`/`artd` entries, and logs to `/data/adb/bpf_netmaps_fix.log`.
  - **Emergency rollback:** `touch /data/adb/bpf_netmaps_fix.disable` + reboot.

### Live Verification After Cold Boot (`192.168.1.172:5555`)
- **Installer:** Passed stock SHA-256, patched SHA-256, and live `dex2oat64` verification (`INSTALL_RC=0`).
- **Boot log (`/data/adb/bpf_netmaps_fix.log`):**
  `2026-12-30 22:35:05 OK: bind-mounted patched service-connectivity.jar (ctx=u:object_r:system_file:s0)`
- **Live SHA-256 & mounts:** `/apex/com.android.tethering/javalib/service-connectivity.jar` matches `c3cd52e0...`; both PID `1` and `system_server` (PID `1448`) see the bind-mount from `/adb/modules/bpf_netmaps_fix/service-connectivity.jar`.
- **`system_server` maps:** Loaded bind-mounted patched JAR (`fd:24`), with **no** stale stock `.vdex` (`apexdata/com.android.art/dalvik-cache/arm64/*connectivity*` = `NONE`).
- **`logcat` errors:** `0` matches for `PHH: Failed initialization BpfMaps`, `Failed to swap active stats map`, `Failed to initialize .*map`, or `NetworkStats`/`BatteryExternalStatsWorker` `EINVAL`/`code 22`.
- **`dumpsys connectivity trafficcontroller`:** `0` exceptions (previously threw `NullPointerException` on `sCookieTagMap`). All 6 maps live:
  - `sConfigurationMap`: `ownerMatch = 524` (`DOZABLE_MATCH STANDBY_MATCH OEM_DENY_1_MATCH` in Deep Doze `mState=IDLE`, `mCharging=false`, `low_power=1`), `statsMap = 0` (`SELECT_MAP_A`)
  - `sCookieTagMap`: populated with live sockets
  - `sUidOwnerMap`: populated **natively** (including work-profile `20xxx` UIDs that `bpf_doze_allow` never touched):
    - `10156` / `20156` (microG): `HAPPY_BOX_MATCH DOZABLE_MATCH`
    - `10212` / `20212` (Etar): `DOZABLE_MATCH`
    - `10228` / `20228` (WhatsApp): `HAPPY_BOX_MATCH`
  - `sUidPermissionMap`: populated **natively** (`10156` / `20156`: `PERMISSION_INTERNET PERMISSION_UPDATE_DEVICE_STATS`)
  - `sIngressDiscardMap`: initialized (empty)
  - `sDataSaverEnabledMap`: initialized (`true`)

### `enable_doze` Follow-up (`bpf_doze_allow` Gated as Fallback Only)
- Updated [`magisk_modules/enable_doze/service.sh`](../magisk_modules/enable_doze/service.sh) (and deployed live to `/data/adb/modules/enable_doze/service.sh`) to **skip `bpf_doze_allow`** whenever live `service-connectivity.jar` matches `c3cd52e0...` (`bpf_netmaps_fix` Step A active).
- `mobile_data_always_on=0` enforcement remains active, and `bpf_doze_allow` stays in place strictly as an automatic fallback if `bpf_netmaps_fix` is disabled or invalidated by a GSI update.

### Remaining Optional Work (Step B)
- ~~Android's built-in *Settings → Mobile data usage* screen still shows `0 MB`...~~ **Resolved below in `bpf_netmaps_fix` `v2.0`!**

---

## Step B Resolution Log (**2026-12-30**, `bpf_netmaps_fix` `v2.0`)

**Status:** **Option 2 — Step A + Step B implemented, flashed, and verified live after cold boot.** `Xt stats`, `UID stats`, `UID tag stats`, and `/data/misc/apexdata/com.android.tethering/netstats/` history files are all live with zero errors and zero double-counting.

### Key Discovery Before Patching
- After Step A alone, **`Xt stats` was already working** (because it reads non-swapping cumulative `map_netd_iface_stats_map`). Only `UID stats` and `UID tag stats` stayed `0`.
- `libnetworkstats.so` (`android::bpf::parseBpfNetworkStatsDetail` @ `0x027128`) was the **only** reader/clearer of `sStatsMapA` (`0x94300`) / `sStatsMapB` (`0x94310`), and `system_server` was the **only** process mapping `libnetworkstats.so`.
- `NetworkStatsService.removeUidsLocked()` removes deleted UIDs from `mStatsFactory` (`mPersistSnapshot` + `mTunAnd464xlatAdjustedStats`) *before* calling `deleteKernelTagData()` on `mStatsMapA`, so cumulative non-clearing reads stay consistent across app uninstalls.

### Exact Step B Patches (`bpf_netmaps_fix` `v2.0`)
- **Patcher scripts:** [`scripts/patch_service_connectivity.py`](../scripts/patch_service_connectivity.py) (Step A + Step B) & [`scripts/patch_libnetworkstats.py`](../scripts/patch_libnetworkstats.py) (Step B).
- **Packaged zip:** `_local_cloud_backup/releases/qin_f22_bpf_netmaps_fix_v2.0.zip` (`5,397` bytes, LF verified).
- **1. `service-connectivity.jar` (`v2.0` SHA-256: `c6524285561cca8c12d362e5ede73a3ff695f60826fb780b17645c9300ca42b6`):**
  - Retains both Step A patches (`initBpfMaps` @ `dex+0x6e924`, `swapActiveStatsMap` @ `dex+0x6f468`).
  - Adds Step B in `NetworkStatsFactory.readNetworkStatsDetail()` (`code_off=0xc04e8`, `0x01d`, `dex+0xc0532`, jar offset `802954`):
    - `54 74 ad 0a 6e 20 e5 02 34 00` (`mPersistSnapshot.combineAllValues(stats)`)
    - → `5b 73 ad 0a 00 00 00 00 00 00` (`iput-object v3, v7, mPersistSnapshot; nop; nop; nop`)
    - Replaces `mPersistSnapshot` with the cumulative `stats_map_A` snapshot instead of adding onto it; `adjustForTunAnd464Xlat()` then computes the exact `delta = new - prev`.
  - Updated checksums: Adler-32 `78 37 27 2a` (`0x2a273778`), SHA-1 `a3 4d e6 f9 2c 78 fd e4 2a 40 4c d8 69 a6 4d e2 b6 aa af 55`, LFH/CD CRC-32 `af a7 48 00` (`0x0048a7af`).
- **2. `libnetworkstats.so` (stock SHA-256: `a978bddca1649122406c8723148901db82000d3e8e86de1899929b21f9a70ba8`, `v2.0` SHA-256: `ee02186dd302309b604951bb4ed6335518546b3dbc136c8462288e619eacb865`):**
  - `0x02721c` (`160284`): `c4 00 00 34` (`cbz w4, #0x27234`) → `03 00 00 14` (`b #0x27228`) — always selects `sStatsMapA` (`0x94300`).
  - `0x0272f8` (`160504`): `00 e4 00 6f` (`movi v0.2d, #0`) → `25 00 00 14` (`b #0x2738c`) — skips `BpfMap::clear()` (`0x27984`) and jumps straight to cleanup returning `0`.
- **Paired all-or-nothing safety:**
  - `customize.sh` supports clean upgrades from either stock (`adb3e23e...`) or `v1.0` (`c3cd52e0...`), verifies all SHA-256s, and runs live `dex2oat64 --compiler-filter=verify`.
  - `post-fs-data.sh` verifies **both** source and target SHA-256s before bind-mounting **either** file, preserves `u:object_r:system_file:s0` (`service-connectivity.jar`) and `u:object_r:system_lib_file:s0` (`libnetworkstats.so`), and rolls back the JAR mount if the SO mount fails.
  - Updated [`magisk_modules/enable_doze/service.sh`](../magisk_modules/enable_doze/service.sh) (and deployed live) to skip `bpf_doze_allow` for either `v1.0` (`c3cd52e0...`) or `v2.0` (`c6524285...`).

### Live Verification After Cold Boot (`192.168.1.170:5555`)
- **Installer:** Upgraded `service-connectivity.jar` from `v1.0` → `v2.0`, patched stock `libnetworkstats.so` → `v2.0`, passed `dex2oat64` verify and `sh -n` (`INSTALL_RC=0`).
- **Boot log (`/data/adb/bpf_netmaps_fix.log`):**
  `2026-12-30 22:49:46 OK: bind-mounted v2.0 service-connectivity.jar (ctx=u:object_r:system_file:s0) + libnetworkstats.so (ctx=u:object_r:system_lib_file:s0)`
- **Mounts & SHA-256s:** Both PID `1` and `system_server` (PID `1471`) mount both `v2.0` files (`c6524285...` and `ee02186d...`).
- **Byte accuracy (zero double-counting, verified across repeated `--poll` flushes):**
  - Pre-poll `Pending bytes`: `Xt stats = 824,636` vs `UID stats = 824,202` (**99.95% match**); `UID tag stats = 358,840`.
  - Post-poll `Pending bytes`: `0` / `0` / `0` (stays `0` across back-to-back polls).
  - Post-poll `wlan0` cumulative totals:
    - `/proc/net/dev`: `rb=2,895,512 tb=526,778 total=3,422,290`
    - `mStatsMapA`: `rb=2,890,811 tb=484,617 total=3,375,428` (`66` entries, cumulative; `mStatsMapB` = `0`)
    - `Xt stats`: `rb=2,869,472 tb=508,414 total=3,377,886`
    - `UID stats`: `rb=2,883,277 tb=475,822 total=3,359,099` (**99.44% match to `Xt stats`**)
  - All-interface raw BPF sums: `mStatsMapA = 3,461,478` vs `mAppUidStatsMap = 3,462,057`.
  - Cellular (`type=0, metered=true, defaultNetwork=true`): `Xt = 23,683` vs `UID = 23,643` (`uid=1000`, `1051`, `1073`).
- **Persisted netstats history (`/data/misc/apexdata/com.android.tethering/netstats/`):**
  - `uid.1798663845769-` (`2,936` bytes), `uid_tag.1798663907475-` (`2,182` bytes), `xt.1798663845769-` (`626` bytes).
- **Errors:** `0` exceptions in `dumpsys connectivity trafficcontroller`; `0` `logcat` matches for `PHH: Failed initialization BpfMaps`, `Failed to swap active stats map`, `BpfNetworkStats`, `non-monotonic`, `negative`, or `EINVAL`/`code 22`.
- **`enable_doze/service.sh`:** Matched `STEP_AB_CONNECTIVITY_SHA` (`c6524285...`) and exited `0` (skipped `bpf_doze_allow`).

### Caveats / Notes
- **Long-uptime map capacity:** Because `map_netd_stats_map_A` is never cleared, `(uid, tag, cnt_set, iface)` entries accumulate until reboot (or app uninstall via `removeUidsLocked`). Right after boot it holds `66` entries (well under AOSP's default `5000`-entry hash map limit).
- **`qin_gestures` `v1.8` interaction:** `DataQuotaManager` prefers `NetworkStatsManager` when non-zero, so it will now read native Android stats starting from the `v2.0` boot (earlier current-cycle usage recorded before `v2.0` won't exist in Android's newly created history files).

---

## Full `/sys/fs/bpf/` Blast-Radius Audit (**2026-12-31**, Read-Only)

Audited all **48** pinned BPF maps under `/sys/fs/bpf/` using temporary static ARM64 ELF read-only probes (`BPF_OBJ_GET` + `BPF_OBJ_GET_INFO_BY_FD` + `BPF_MAP_GET_NEXT_KEY` + `BPF_MAP_LOOKUP_ELEM`; zero live maps modified, probes deleted immediately from `/data/local/tmp/`).

### All 11 Array-Family Maps with `max_entries > 1`
| Map | Type | `max_entries` | Live Non-Zero Entries | Status / Impact |
| --- | --- | ---: | --- | --- |
| `netd_shared/map_netd_configuration_map` | `ARRAY` | `2` | `[(0, 520)]` | **Fixed by `bpf_netmaps_fix` `v2.0`** (index `1` stuck at `0`, reads `sStatsMapA` only) |
| `map_timeInState_pid_tracked_map` | `ARRAY` | `8` | `[(0, 0x1_000005b6)]` (slot `0` = `system_server` PID `1462`, count `1`) | Index `0` succeeds; slots `1..7` will fail with `-EINVAL` |
| `map_timeInState_cpu_policy_map` | `ARRAY` | `1024` | `0` (all zeros) | **Broken at boot** (see below) |
| `map_timeInState_policy_freq_idx_map` | `ARRAY` | `1024` | `0` (all zeros) | **Broken at boot** |
| `map_timeInState_policy_nr_active_map` | `ARRAY` | `1024` | `0` (all zeros) | **Broken at boot** |
| `map_timeInState_total_time_in_state_map` | `PERCPU_ARRAY` | `64` | `0` (all zeros) | **Broken at boot** |
| `net_shared/map_block_blocked_ports_map` | `ARRAY` | `1024` | `0` (unused) | Latent: blocking any port `>= 64` uses index `port / 64 >= 1` (`-EINVAL`) |
| `net_shared/map_dscpPolicy_ipv4_dscp_policies_map` | `ARRAY` | `16` | `0` (unused) | Latent if DSCP policy rules use index `>= 1` |
| `net_shared/map_dscpPolicy_ipv6_dscp_policies_map` | `ARRAY` | `16` | `0` (unused) | Latent if DSCP policy rules use index `>= 1` |
| `tethering/map_offload_tether_error_map` | `ARRAY` | `26` | `0` (unused) | Latent when tethering BPF offload runs |
| `tethering/map_test_bitmap` | `ARRAY` | `2` | `0` (unused) | Test map only |

### `timeInState` & `gpuWork`/`gpuMem` Findings
- All dependent `timeInState` hash maps (`freq_to_idx_map`, `uid_time_in_state_map`, `uid_concurrent_times_map`, `uid_last_update_map`, `pid_time_in_state_map`) are **empty (`CNT=0`)**.
- Confirmed in `logcat`:
  - `W KernelCpuUidFreqTimeBpfMapReader: Failed to start tracking`
  - `W KernelCpuUidActiveTimeBpfMapReader: Failed to start tracking`
  - `W KernelCpuUidClusterTimeBpfMapReader: Failed to start tracking`
- **No user-facing fix needed:** `/proc/uid_time_in_state`, `/proc/uid_concurrent_active_time`, and `/proc/uid_concurrent_policy_time` all exist and populate live on `4.19.191`, so `batterystats` falls back to procfs cleanly.
- `map_gpuMem_gpu_mem_total_map` and `map_gpuWork_gpu_work_map` are also empty (`CNT=0`) — unused/unsupported on this `4.19.191` MTK kernel.
- `map_netd_stats_map_A` held `54 / 5000` entries shortly after boot (healthy; `map_netd_stats_map_B` = `0`).

### `odrefresh` vs. `post-fs-data.sh` Ordering Note (Do **Not** Remove `rm -f`!)
- Verified exact timestamps during the `2026-12-31 02:50` cold boot:
  - `/data/misc/apexdata/com.android.art/dalvik-cache/cache-info.xml`: `02:50:01.184` (`odrefresh` ran **before** Magisk `post-fs-data.sh`, compiling the **stock** `service-connectivity.jar`, CRC `71a4a094`).
  - `/data/adb/bpf_netmaps_fix.log`: `02:50:01.644` (`post-fs-data.sh` ran `0.46 s` **after** `odrefresh`, deleting the stock `.odex`/`.vdex` and bind-mounting the patched `v2.0` JAR).
- **Result:** `system_server` maps `/apex/com.android.tethering/javalib/service-connectivity.jar` directly (verified in `/proc/<pid>/maps`), and there are no `*service-connectivity*` files under `/data/misc/apexdata/com.android.art/dalvik-cache/arm64/`.
- **Why we left `post-fs-data.sh` unchanged:** Removing the `rm -f` lines would let `system_server` load the stale **stock** `.odex` compiled before bind-mounting — silently disabling `bpf_netmaps_fix` `v2.0`! The ~1–2 s boot-time recompile is the intentional safety cost of patching an APEX JAR via Magisk `post-fs-data`.
