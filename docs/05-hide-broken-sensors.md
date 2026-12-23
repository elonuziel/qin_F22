# Broken Fusion Sensors (`hide_broken_sensors` v1.0)

Date: 2026-12-23  
Device: DUOQIN F22 Pro (`mt6768` / `mt6769`, `arm64-v8a`, `ro.vndk.version=31`)  
ROM: `DumberOS` (`lineage_vanilla31`, Android 14 / SDK 34, `21.0-20261215-UNOFFICIAL-vanilla31`)  
Root: Magisk `31.1`

---

## Problem

In **Arduino Science Journal**, **Linear accelerometer** stayed permanently flat at `0 m/s²` regardless of how hard the phone was moved/thrown.

---

## Root Cause

The Qin F22 Pro **does not have a physical gyroscope or magnetometer (compass)**:

- `/dev/sensorlist` (7 × 16-byte slots) reports:
  | Slot | Sensor | Value |
  | --- | --- | --- |
  | 0 | Accelerometer | `sc7a20` (real hardware, working) |
  | 1 | Gyroscope | `virtual_gyro` (no physical gyro) |
  | 2 | Magnetometer | `NULL` (no compass) |
  | 3 | Ambient light | `stk3338_l` (real hardware, working) |
  | 4 | Proximity | `stk3338_p` (real hardware, working) |
  | 5 | Barometer | `NULL` |
  | 6 | SAR | `NULL` |
- `pm list features` and `/vendor/etc/permissions/` only declare: `accelerometer`, `light`, `proximity`, `stepcounter`, and `stepdetector`.
- Reading `/sys/bus/platform/drivers/gyroscope/sensordata` fails with `[GYRO] sensor_get_data_from_hub fail!`.

Despite the missing hardware, MediaTek's vendor HAL (`/vendor/lib64/hw/sensors.mt6768.so`, SHA-256 `7e0058fba31fad529ffe628c3cf0bfee907d767f7b327212cf4b8dfa040523b2`) still advertises 6 dependent virtual fusion sensors:

- `SensorList::initSensorList()` pushes all 17 default sensors unconditionally.
- `SensorList::C2()` reads `/dev/sensorlist` and removes only matching hardware slots (`mag="NULL"`, `gyro="virtual_gyro"`), leaving all 6 fusion entries in the list.
- Whenever any app opens them (Arduino Science Journal → `LINEARACCEL`, Chromium/WebView `PlatformSensor` → `GAME_ROTATION_VECTOR` in a 7×/sec open/close loop, Google Play Services `droidguard` → `LINEARACCEL` + `ROTATION_VECTOR`), `logcat` logs:
  ```text
  I ApFusion: batch: handle:9, flag:0,samplingPeriodNs:20000000 maxBatchReportLatencyNs:0
  I ApFusion: enable, handle:9, en:1
  E SensorManager: batch >>>ERROR: handle: 1 not found, sensor may load fail
  E SensorManager: activate >>>ERROR: handle: 1 not found, sensor may load fail
  ```
- Because `ApFusion` cannot activate the missing dependency (`handle: 1`), those sensors always emit constant zeros (`0.00, 0.00, 0.00`).
- `MtkInterface::getGravity/getOrientation/getRotationVector/getLinearaccel/getGameRotationVector` are all `mov w0, wzr; ret` stubs (`0x1e880..0x1e8b4`).

### Why hide instead of emulating?
Without a gyroscope, separating device **tilt/rotation** from **linear acceleration** during throws/swings is physically impossible; an accelerometer-only high-pass filter lags and creates false spikes during rotation (further limited by the `sc7a20`'s small deadzone near zero, jumping between `0.00` and `~0.48–0.69 m/s²`). Hiding the 6 broken sensors is clean, truthful to apps, and eliminates `ApFusion` error spam.

---

## Solution (`magisk_modules/hide_broken_sensors` v1.0)

In `SensorList::initSensorList()` inside `/vendor/lib64/hw/sensors.mt6768.so`, each sensor block populates a temporary `sensor_t` on the stack and then checks vector capacity (`cmp x8, x9`) before calling `push_back()`. Replacing just those 6 `cmp x8, x9` instructions (`1f 01 09 eb`, 4 bytes each) with an unconditional branch `b` to the next sensor block skips registering the broken sensors while keeping **all** surrounding register/stack initialization (`x24`, `d9`, `d10`, `d13`, `d14`, `v3`, `x8`, `[sp, #0x30]`) completely intact:

| Hidden Sensor | Type | Offset | Original | Patched | Target |
| --- | --- | --- | --- | --- | --- |
| `ORIENTATION` | 3 | `0x19630` | `1f0109eb` | `16000014` | `b #0x19688` |
| `GRAVITY` | 9 | `0x19850` | `1f0109eb` | `17000014` | `b #0x198ac` |
| `LINEARACCEL` | 10 | `0x19904` | `1f0109eb` | `15000014` | `b #0x19958` |
| `ROTATION_VECTOR` | 11 | `0x199bc` | `1f0109eb` | `16000014` | `b #0x19a14` |
| `GAME_ROTATION_VECTOR` | 15 | `0x19a6c` | `1f0109eb` | `15000014` | `b #0x19ac0` |
| `GEOMAGNETIC_ROTATION_VECTOR` | 20 | `0x19dd4` | `1f0109eb` | `15000014` | `b #0x19e28` |

- **Stock SHA-256:** `7e0058fba31fad529ffe628c3cf0bfee907d767f7b327212cf4b8dfa040523b2`
- **Patched SHA-256:** `64baaaa8461df0a8e50c29f39dd01cbfc9f36cfaedb8dacb1bb29711b4d06ac1`
- **Sensors kept (11):** `ACCELEROMETER`, `LIGHT`, `PROXIMITY`, `SIGNIFICANT_MOTION`, `STEP_DETECTOR`, `STEP_DETECTOR_WAKEUP`, `STEP_COUNTER`, `TILT_DETECTOR`, `WAKE_GESTURE`, `DEVICE_ORIENTATION`, `UNCALI_ACC`.

### Zero vendor binary redistribution
- `customize.sh` copies the phone's own `/vendor/lib64/hw/sensors.mt6768.so`, verifies its exact stock SHA-256, applies the 6 four-byte patches in-place (`printf` + `dd conv=notrunc`), and verifies the exact patched SHA-256 before finishing.
- `post-fs-data.sh` re-verifies both SHA-256 hashes before bind-mounting `$MODDIR/sensors.mt6768.so` over `/vendor/lib64/hw/sensors.mt6768.so` (preserving its SELinux label `u:object_r:vendor_file:s0`). If a future ROM update changes the library, the bind-mount is skipped safely.
- Standalone offline patcher: [`scripts/patch_sensors.py`](../scripts/patch_sensors.py).

---

## Rollback

Disable or remove **`Qin F22 Hide Broken Fusion Sensors`** in Magisk Manager (or `touch /data/adb/modules/hide_broken_sensors/remove`) and reboot.
