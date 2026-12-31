# 08 — Wi-Fi MAC Churn & Connected MAC Randomization (`wifi_mac_rand` `v1.0`)

Investigated on **2026-12-31** on the **DUOQIN F22 Pro** (`mt6768` / `mt6769`, DumberOS 21 / Android 14 GSI `21.0-20261215-UNOFFICIAL-vanilla31`, kernel `4.19.191`, vendor `wlan_drv_gen4m`, firmware `t-neptune-mp-soc1_0e1-2015-TALBOT_SOC1_0_E1_ASIC-20220428180500`) paired with an OpenWrt `25.12.7` companion router.

---

## Symptoms

- The phone repeatedly appeared on the OpenWrt router under **different** non-locally-administered MAC addresses sharing OUI `00:08:22` (e.g. `00:08:22:xx:xx:fc`, `00:08:22:xx:xx:00`).
- Each reboot or Wi-Fi off/on cycle caused the phone to request its previous IPv4 lease from `dnsmasq`, receive `DHCPNAK: address in use` (still held by the prior MAC's 12-hour lease), receive a new IPv4 address, and leave stale unlabeled (`*`) leases on the router.
- Android Wi-Fi Settings showed only a read-only **Device MAC address** with **no Privacy / MAC-type selector**, even though `addr_assign_type` reported `0` (permanent) on initial boot.

---

## Root Causes (Both Confirmed Live)

### 1. Factory-zeroed MediaTek Wi-Fi NVRAM MAC (`APCFG/APRDEB/WIFI`)
- On the live device **and** in the original **stock** `nvdata.bin` backup (`_local_cloud_backup/mtk_backup/stock_backup/nvdata.bin`), MediaTek's NVRAM Wi-Fi file `/mnt/vendor/nvdata/APCFG/APRDEB/WIFI` (`2,050` bytes, `LID 55`) has bytes `0x04..0x09` (`aucMacAddress`) set to **all zeros**:
  ```text
  00000000: 0100 0900 0000 0000 0000 0000 0000 0000
  ```
- Every time Wi-Fi initializes (both on **reboot** and on a **Wi-Fi off/on toggle**), `wlan_drv_gen4m` logs:
  ```text
  glLoadNvram:(INIT INFO) NVRAM Version = [00000001,00000009], 5G = [1,1]
  wlanUpdateNetworkAddress:(INIT INFO) Using dynamically generated MAC address
  wlanOnPreNetRegister:(INIT INFO) MAC address: 00:08:**:**:**:00
  ```
- This is a **factory DUOQIN F22 Pro firmware trait**, not caused by flashing DumberOS. `/mnt/vendor/nvdata/APCFG/APRDEB/WIFI` is also rewritten on every boot (`nvram_daemon`).

### 2. Vendor overlay disables Android connected MAC randomization
- `com.android.wifi.resources.overlay` (`/vendor/overlay/WifiResOverlay/WifiResOverlay.apk`, priority `44`) overrides:
  - `com.android.wifi.resources:bool/config_wifi_connected_mac_randomization_supported` = **`false`**
  - `com.android.wifi.resources:bool/config_wifi_p2p_mac_randomization_supported` = `true`
- Because `config_wifi_connected_mac_randomization_supported` is `false`:
  - Settings hides the **Privacy** dropdown (`Use randomized MAC` vs `Use device MAC`).
  - `WifiService` reports `mWifiLogProto.isMacRandomizationOn=false` even though 4 of 5 saved networks in `WifiConfigStore.xml` already store `MacRandomizationSetting = 3` (`RANDOMIZATION_AUTO`).
- **Driver capability verified:** `iw phy phy0 info` advertises scan and sched-scan MAC randomization, and changing `wlan0`'s MAC via `ip link set dev wlan0 address <rand_mac>` succeeded cleanly in `wlan_drv_gen4m`:
  ```text
  wlanSetMacAddress:(INIT INFO) [wlan0] Set connect random macaddr to xx:xx:**:**:**:xx.
  ```

### Why `cmd overlay fabricate` alone is not sufficient
- Testing `cmd overlay fabricate --target com.android.wifi.resources --target-name WifiCustomization --name EnableWifiConnectedMacRand com.android.wifi.resources:bool/config_wifi_connected_mac_randomization_supported 0x12 0x1` succeeded live (`cmd overlay lookup` returned `true`).
- However, after a reboot, Android 14 **purged** `com.android.shell:EnableWifiConnectedMacRand` from `cmd overlay list com.android.wifi.resources`, and `lookup` reverted to **`false`**.
- Re-creating it late in `service.sh` (like `los_dialer_messaging`'s `incall_2rows`) risks running *after* `WifiService` has already cached resource booleans at boot.

---

## Solution: `magisk_modules/wifi_mac_rand/` (`v1.0`)

A minimal, zero-code **static** Runtime Resource Overlay APK (`com.qin.wifi.macrand.overlay`, built from XML source by `.github/workflows/build-wifi-mac-rand.yml`) placed at:

```text
/system/product/overlay/WifiMacRandOverlay.apk
```

- Partition order on this device (low → high): `system, vendor, odm, oem, product, system_ext`.
- `vendor/overlay/WifiResOverlay/WifiResOverlay.apk` is `vendor` (priority `44`); `me.phh.treble.overlay.wifi` is `product` (priority `75`, does not override `config_wifi_connected_mac_randomization_supported`).
- Our overlay is `product`, `android:isStatic="true"`, `android:priority="200"`, `u:object_r:system_file:s0`, targeting `com.android.wifi.resources` / `WifiCustomization`, overriding only:
  ```xml
  <bool name="config_wifi_connected_mac_randomization_supported">true</bool>
  ```
- **Why not edit MediaTek NVRAM?** Avoiding writes to `/mnt/vendor/nvdata/APCFG/APRDEB/WIFI` keeps calibration/NVRAM untouched, survives ROM/vendor updates cleanly via Magisk, gives every Wi-Fi network its own stable locally-administered MAC, and matches the standard Android 14 privacy model.

> **Important per-network note:** After installing and rebooting, open the saved network's **Network details → Privacy** in Wi-Fi Settings and make sure any network currently set to *Use device MAC* (`MacRandomizationSetting = 0`) is switched to **Use randomized MAC** (persistent per-network). Networks already set to `3` (`RANDOMIZATION_AUTO`) will use randomized MACs automatically.

---

## Build & Live Verification (2026-12-31)

- **CI run:** `52969463426` (`build-wifi-mac-rand.yml`, green in `20 s`).
- **Artifacts** (archived to `_local_cloud_backup/releases/`):
  - `WifiMacRandOverlay-v1.0.apk`: `8,538` B, SHA-256 `cc3905ddf8e2530c9fcde29dcbfdc4c7cf9c68f46427d4704aad6fa0d3d81933`
  - `qin_f22_wifi_mac_rand_v1.0.zip`: `7,500` B, SHA-256 `6471ddbf36be8166bfdb001e96b30ee27759f622a36d923f0bfb17e4bff3c6d8`
- **Live post-reboot check:**
  - `cmd overlay list com.android.wifi.resources`: `[x] com.qin.wifi.macrand.overlay` listed after `com.android.wifi.resources.overlay` and `me.phh.treble.overlay.wifi` (temporary `com.android.shell:EnableWifiConnectedMacRand` disabled and gone).
  - `cmd overlay dump com.qin.wifi.macrand.overlay`: `STATE_ENABLED`, `mIsMutable=false`, `mPriority=77`, `u:object_r:system_file:s0 /system/product/overlay/WifiMacRandOverlay.apk`.
  - `cmd overlay lookup com.android.wifi.resources com.android.wifi.resources:bool/config_wifi_connected_mac_randomization_supported`: **`true`**.
  - `dumpsys wifi`: flipped from `numSavedNetworksWithMacRandomization=0` / `isMacRandomizationOn=false` to **`numSavedNetworksWithMacRandomization=4` / `isMacRandomizationOn=true`**.
  - **UI catch & final persistence test (passed):** Settings showed *Use randomised MAC (default)* as checked even though Net ID `0` still stored `MacRandomizationSetting=0`. Toggling **Privacy** to *Use device MAC* and back rewrote `MacRandomizationSetting=3` (`RANDOMIZATION_AUTO`), making all **5/5** saved networks use persistent per-network randomized MACs. Verified identical locally-administered MAC, identical IPv4, hostname `DumberOS`, and **zero `DHCPNAK`s** on OpenWrt across **both a Wi-Fi off/on toggle and a full cold reboot**.

---

## Additional Investigation Notes

- **DHCP hostname behavior:** `mIsSendDhcpHostnameEnabled` is `true`, `settings get global device_name` returns `DumberOS`, and `getprop net.hostname` is empty. OpenWrt `dnsmasq` (12-hour lease) associates hostnames with MAC-keyed leases; when the MAC changed, old entries remained separate or reverted to `*` (and `nlbwmon` does not merge records across MACs).
- **Data Saver:** Enabled in the status bar during diagnosis, unrelated to Wi-Fi MAC selection or DHCP hostnames.
- **Why `cmd wifi` wasn't used to toggle the setting:** AOSP's Android 14 `WifiShellCommand.buildWifiConfiguration()` requires supplying the WPA2 passphrase to rewrite a saved network with `-r persistent` ([WifiShellCommand.java](https://android.googlesource.com/platform/packages/modules/Wifi/+/refs/heads/android14-release/service/java/com/android/server/wifi/WifiShellCommand.java)). Using the restored Settings **Privacy** UI avoids reading or exposing saved credentials.
- **Android API constants:** [`RANDOMIZATION_NONE` (`0`)](https://developer.android.com/reference/android/net/wifi/WifiConfiguration#RANDOMIZATION_NONE), [`RANDOMIZATION_PERSISTENT` (`1`)](https://developer.android.com/reference/android/net/wifi/WifiConfiguration#RANDOMIZATION_PERSISTENT), `RANDOMIZATION_NON_PERSISTENT` (`2`), `RANDOMIZATION_AUTO` (`3`).

---

## Verification & Rollback

```sh
# 1. Confirm overlay is loaded and static (higher priority than vendor WifiResOverlay)
cmd overlay list com.android.wifi.resources
cmd overlay dump com.qin.wifi.macrand.overlay
cmd overlay lookup com.android.wifi.resources com.android.wifi.resources:bool/config_wifi_connected_mac_randomization_supported
# Expected: true

# 2. Confirm Wi-Fi uses a locally-administered (2nd hex nibble in 2/6/A/E) MAC and keeps it across Wi-Fi toggle + reboot
cmd wifi status
ip link show wlan0
```

- **Rollback:** Disable or remove `Qin F22 Enable Wi-Fi MAC Randomization` in Magisk Manager and reboot (`uninstall.sh` clears `/data/resource-cache/*WifiMacRandOverlay*`).
- **Companion router note:** Only add a static DHCP reservation on OpenWrt *after* confirming the phone keeps the same locally-administered MAC across both a Wi-Fi toggle and a reboot.
