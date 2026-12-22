# LineageOS 21 Dialer, Messaging & Call Recording Fix (Qin F22 / DumberOS)

Date: 2026-12-19  
Device: Qin F22 (`tdgsi_arm64_ab`, `arm64-v8a`, `640×960` @ `320 dpi` = `320×480 dp`, MT6768/MT6769, `ro.vndk.version=31`)  
ROM: `DumberOS` (`lineage_vanilla31`, Android 14 / LineageOS 21, `21.0-20261215-UNOFFICIAL-vanilla31`, `userdebug`)  
Root: Magisk `31.1` (`31100`)  
SIM / Operator: Cellcom IL (`42502`, ISO `il`)

---

## Summary of Issues Found

1. **DumberOS-patched Dialer & Messaging (`dumber.chat` popup & custom UI)**
   - Pre-installed `/system/product/priv-app/Dialer/Dialer.apk` and `/system/product/app/messaging/messaging.apk` were patched by DumberOS (`dumber.chat` encrypted calling hook, `com.android.dialer/.dumber.EncryptedConnectionService`, `libdumber_chat_core.so`, custom `Lock screen` button).
   - Placing calls triggered a popup attempting to bind missing service `com.android.messaging/.dumber.ChatCallService`.
   - Meanwhile, `com.google.android.dialer` and `com.google.android.apps.messaging` originally held the default `DIALER` and `SMS` roles.

2. **Phone by Google not detecting SIM**
   - SIM was healthy at the OS level (`subId=2`, `mSimState[0]=LOADED`, `Cellcom IL`).
   - `com.google.android.dialer` was missing required runtime permissions (`READ_PHONE_STATE=false`, `CALL_PHONE=false`, plus contacts/call log/mic/notifications).

3. **Missing Record button on active call screen**
   - Usable app height on the `640×960` @ `320 dpi` (`320×480 dp`) display falls under `480 dp` after system bars.
   - LineageOS Dialer's `res/values-h320dp` sets `integer/incall_num_rows = 1` (vs `2` at `h480dp`), hiding the entire second row (**Record ●**, **Add call**, **Hold**).

4. **"Failed to start call recording" (`AudioFlinger` error `-22`)**
   - `logcat` showed:
     - `APM::AudioPolicyEngine: getDeviceForInputSource() no default device defined`
     - `APM_AudioPolicyManager: getInputForAttr() could not find device for source 4`
   - Root cause: TrebleDroid property `persist.sys.phh.disable_voice_call_in` was `true`, which stripped `Voice Call In` (`AUDIO_DEVICE_IN_TELEPHONY_RX`) from available input devices and emptied the `voice tx` route's sources.

5. **In-call speakerphone faint (`−18 dB` software attenuation)**
   - In `/vendor/etc/audio_param/AudioParamOptions.xml`, `F22 Pro` uses `MTK_AUDIO_SPEAKER_PATH = smartpa_awinic_aw883xx` and `SPK_PATH_NO_ANA = yes` (`SPK_NO_ANA` → `param_id="5"` in `VolumeGainMap_AudioParam.xml`).
   - DumberOS's `/system/bin/rw-system.sh` runs `fixVolumeGainMap()` on every boot for all vendor models except `"Dumber mini"`/`"S9"`, bind-mounting a patched `VolumeGainMap_AudioParam.xml` that subtracts **`18 dB`** (`0` → `-18`, ~8× quieter amplitude) from `dl_total_gain` and `dl_digital_gain` on `param_id="3"` (`SPK_LO`), **`param_id="5"` (`SPK_NO_ANA`, `RCV_NO_ANA`, `USB`)**, and `param_id="7"` (`RCV_2_IN_1`, `RCV_3_IN_1`).
   - Music playback remained loud because it uses `PlaybackVolDigi_AudioParam.xml` instead.

6. **`audioserver` `SIGABRT` crash-loop during calls once `disable_voice_call_in=false`**
   - Enabling `Voice Call In` exposed an Android 14 vs VNDK 31 MTK vendor mismatch inside `AudioPolicyManager::connectTelephonyRxAudioSource()`:
     - `Abort message: 'connectAudioSourceToSink: a swOutput shall always be associated'`
     - Triggered repeatedly during active calls, killing `audioserver` and cutting recordings off at 2–7 KB (`<redacted_number>_261219_230038663.amr`, `<redacted_number>_261219_230330584.amr`).
   - Removing `Voice Call In` from output sink routes in `/vendor/etc/audio_policy_configuration.xml` alone did **not** stop the crash (reverted; `/vendor/etc/audio_policy_configuration.xml` remains stock).
   - Disassembly of `/system/lib64/libaudiopolicymanagerdefault.so` confirmed `updateCallRoutingInternal()` calls `connectTelephonyRxAudioSource()` (`0x61814`) and ignores its return value (`0x60a1c: mov w23, wzr`).

---

## Changes Applied

All system-level modifications are **systemless** inside Magisk module `/data/adb/modules/los_dialer_messaging`:

```text
/data/adb/modules/los_dialer_messaging/
├── module.prop
├── post-fs-data.sh
├── service.sh
├── SpeechVol_AudioParam.xml
└── system/
    ├── lib64/
    │   └── libaudiopolicymanagerdefault.so
    └── product/
        ├── app/
        │   └── messaging/
        │       ├── .replace
        │       └── messaging.apk
        └── priv-app/
            └── Dialer/
                ├── .replace
                └── Dialer.apk
```

### 1. Official LineageOS 21 Dialer & Messaging APKs
Downloaded from APKMirror (signed by `CN=LineageOS, OU=LineageOS, O=LineageOS, L=Seattle, ST=Washington, C=US`), verified SHA-256 and `dumber`-free contents, and installed with `.replace` markers to hide stale DumberOS `oat/` files:

- **Lineage OS Phone 23.0 (`com.android.dialer`, versionCode `2900000`, minAPI/targetAPI `34`)**
  - Path: `/system/product/priv-app/Dialer/Dialer.apk` (`14,385,584` bytes)
  - SHA-256: `44feb0546d210fef3a2545a44d0e73eca8618d10af4985ecece874aecf0c81e9`
  - Cert signature in `dumpsys`: `[ed46f865]` (previously DumberOS `[2c8e2f71]`)
  - Confirmed `<country allowed=true iso=il>` in `res/xml/call_record_states.xml`
  - Confirmed `CAPTURE_AUDIO_OUTPUT` and `RECORD_AUDIO` granted
  - Confirmed existing RRO `com.android.dialer.auto_generated_rro_product__` maps `bool/call_recording_enabled=true` and `integer/call_recording_audio_source=4` (`VOICE_CALL`)

- **LineageOS Messaging 1.0.001 (`com.android.messaging`, versionCode `10001040`, minAPI `34`, targetAPI `29`)**
  - Path: `/system/product/app/messaging/messaging.apk` (`11,278,908` bytes)
  - SHA-256: `6bb3af12af0a9412a518cfe261411dd346e6869e9dd0e2edcb9bf74ab9c4c7da`
  - Cert signature in `dumpsys`: `[6a1bd8a4]` (previously DumberOS `[db9cce46]`)

- Cleared `/data/system/package_cache/*` before rebooting so PackageManager rescanned the updated signing keys cleanly.
- Default roles set:
  - `android.app.role.DIALER` → `com.android.dialer`
  - `android.app.role.SMS` → `com.android.messaging`

### 2. Two-row in-call button overlay (`service.sh`)
Fabricated overlay `com.android.shell:incall_2rows` sets `com.android.dialer:integer/incall_num_rows = 2`.  
Because the fabricated overlay did not persist across reboot on its own, `service.sh` waits for `sys.boot_completed=1` and ensures it is created and enabled every boot:

```sh
if ! cmd overlay list com.android.dialer 2>/dev/null | grep -q "incall_2rows"; then
    cmd overlay fabricate --target com.android.dialer --name incall_2rows com.android.dialer:integer/incall_num_rows 0x10 2
fi
cmd overlay enable --user 0 com.android.shell:incall_2rows
```

### 3. Enable `Voice Call In` route
```sh
setprop persist.sys.phh.disable_voice_call_in false
```
Verified persistent across reboots. `dumpsys media.audio_policy` now shows `Voice Call In` (`AUDIO_DEVICE_IN_TELEPHONY_RX`, `Port ID: 16`) under `Available input devices` and as the source for `voice tx`.

### 4. Fix `audioserver` `SIGABRT` crash & silent-call bug (`libaudiopolicymanagerdefault.so`)
- **v1.0 bug discovered 2026-12-20:** Patching `connectTelephonyRxAudioSource()` (`0x61814`) to `ret` (`d65f03c0`) prevented the `SIGABRT` crash, **but** stopped `AudioPolicyManager` from creating the `Voice Call In -> Earpiece/Speaker` (`0x80000040 -> 0x1/0x2`) HW Rx patch. On cold calls (`17:18`, `17:44`, `18:35`), `AudioALSAStreamManager` stayed stuck at `mEnterPhoneCallMode = 1` ("current mode is not in phone call, ignore it"), leaving `Hostless_Speech` closed, calls 100% silent, and recordings pure digital zeros (all 3 `.amr` files shared an identical 13,461-byte prefix).
- **v1.1 proper fix (applied & verified 2026-12-20):**
  - Target: `/system/lib64/libaudiopolicymanagerdefault.so` (`676,368` bytes, SELinux `u:object_r:system_lib_file:s0`)
  - Stock SHA-256: `102b690192160dd8a6995979a1a4b38c7dd867be6d013ac5ad5c7a1be4e107ab`
  - v1.1 SHA-256: `557e2762b5658a6c46006622e94fd9170e754cd6923e525d99563120107edd54`
  - Restored `connectTelephonyRxAudioSource()` (`0x61814`) to stock (`a9bb7bfd`).
  - Offset `0x609F4` in `updateCallRoutingInternal()` (3 bytes changed, ARM64 LE): `540001ad` (`b.le 0x60a28`, which checked `ro.vndk.version <= 30`) → `1400000d` (`b 0x60a28`).
  - Forces AOSP's built-in **pre-S HW Rx patch path** (`"updateCallRoutingInternal() Using pre-S behavior to create HW Rx patch"` → `createTelephonyPatch()`), matching how TX already works (`ro.vndk.version <= 32`) on MT6768 VNDK 31.
  - Verified live on `*3555` (2026-12-20 18:56): `createAudioPatch(0x80000040 -> 0x1)` & `(0x80000040 -> 0x2)`, `AudioALSASpeechPhoneCallController: open(-), mCallStatus: 1`, `setVoiceVolume(..., index = 6, devices = 0x2, mode = 2)`, `AudioALSACaptureHandlerVoice: +open()` + `provideModemRecordDataToProvider()`, non-silent `_3555_261220_185624352.amr` (`22,370` bytes, diverges from silent signature at byte 11), `audioserver` PID stayed `1512`, zero crashes.
  - *(Note: never run `cat /proc/asound/card0/pcm*/sub0/status` during an active call on MT6769 kernel 4.19 — hits a vendor NULL-pointer dereference in `mtk_afe_pcm_pointer`.)*
- Verified `/vendor/etc/audio_policy_configuration.xml` remains untouched/stock (the temporary XML bind-mount attempt was removed).

### 5. Restore full in-call speaker/earpiece gain (`/metadata/phh/disable_tel_earpiece`)
Created DumberOS's built-in opt-out flag checked by `/system/bin/rw-system.sh` (`PHH_STATE_DIR=/metadata/phh`):
```sh
touch /metadata/phh/disable_tel_earpiece
chown system:system /metadata/phh/disable_tel_earpiece
chmod 644 /metadata/phh/disable_tel_earpiece
```
After reboot, verified `/vendor/etc/audio_param/VolumeGainMap_AudioParam.xml` is no longer tmpfs-patched and `param_id="3"`, `"5"`, and `"7"` are back to stock (`dl_digital_gain` starting at `0`, restoring **+18 dB**).  
User tested a live `*3555` speakerphone call and confirmed it sounded noticeably louder.

*(Note: `rw-system.sh` still applies `changeVolumeCurves()` to `/vendor/etc/audio_policy_volumes.xml`—opt-out flag `disable_voip_earpiece`—which lowers `DEVICE_CATEGORY_EARPIECE` below 100% while leaving 100% at `0 dB` and leaving `DEVICE_CATEGORY_SPEAKER` untouched. `fixAudioDevice()`—opt-out flag `disable_wa_mic_fix`—remains active as well.)*

### 6. Raise in-call speaker max step from `−4 dB` to `0 dB` (`SpeechVol_AudioParam.xml`)
Comparison against media playback (`PlaybackVolDigi_AudioParam.xml` `param_id="0"`, max `digital_gain = 0 dB`, same `aw883xx` `prof[Music]` profile) showed in-call speakerphone was still capped at `dl_gain = 4` (`−4 dB`) at volume `15/15`.

- File: `/data/adb/modules/los_dialer_messaging/SpeechVol_AudioParam.xml` (`4,325` bytes, `0644`, SELinux `u:object_r:vendor_configs_file:s0`)
- Bind-mounted over `/vendor/etc/audio_param/SpeechVol_AudioParam.xml` via `post-fs-data.sh` (before `audioserver` starts).
- Patched **only** the top step (`4` → `0`) on speaker entries:
  - `param_id="3"` (`SPK`, `SPK_SV`, `LPBK_SPK`, `SPK_EMERGENCY`, `SPK_2MIC`, `SPK_2MICEV`): `22,19,16,13,10,7,4` → `22,19,16,13,10,7,0`
  - `param_id="8"` (`NB,SPK,GSM`): `22,19,16,13,10,7,4` → `22,19,16,13,10,7,0`
  - `param_id="10"` (`WB,SPK,GSM`): `22,19,16,13,10,7,4` → `22,19,16,13,10,7,0`
- Left earpiece `param_id="0"` (`RCV`) untouched (`22,19,16,13,10,7,4`).

| Path | Max volume (15/15) | Digital gain |
| --- | --- | --- |
| Music (`PlaybackVolDigi`) | index 15 | `0 dB` |
| In-call Speaker (original DumberOS) | `dl_gain = 4` + `−18 dB` patch | `−22 dB` |
| In-call Speaker (after `disable_tel_earpiece`) | `dl_gain = 4` | `−4 dB` |
| In-call Speaker (current, after `SpeechVol` patch) | `dl_gain = 0` | `0 dB` |

*(Even at `0 dB`, mastered music can still sound fuller than narrow/wideband voice calls due to compression/bandwidth.)*

---

## Verification

- **Boot & stability:** Booted cleanly in ~22 s. `audioserver` PID stayed `1533` across a full live call and recording test with **zero crashes** in `logcat -b crash`.
- **Live test call to a test line (`*3555`):**
  - Dialer UI showed the **● Record**, **Add call**, and **Hold** row; tapping **●** toggled recording cleanly (icon turned active white/black stop state).
  - `logcat` confirmed true hardware two-way voice capture:
    - `AudioALSACaptureHandlerVoice: +open(), input_device = 0x80000040, input_source = 0x4`
    - `AudioALSACaptureDataProviderMix: provideModemRecordDataToProvider()` (`166,683` samples @ 16 kHz = ~10.42 s)
  - Output file: `/sdcard/Recordings/Call recordings/_3555_261219_231444504.amr` (`30,630` bytes)
    - Valid `#!AMR-WB`, `519` consecutive `FT 7` frames (~10.38 s), `0` trailing bytes, `519/519` unique frames, `256/256` distinct byte values.
  - Confirmed working by user playback.
- **Speakerphone gain verification (post-reboot):**
  - Confirmed `SpeechVol_AudioParam.xml` is bind-mounted over `/vendor/etc/audio_param/SpeechVol_AudioParam.xml` and verified `param_id="3"`, `"8"`, and `"10"` end in `0`, while `param_id="0"` remains `...,7,4`.
  - Confirmed `VolumeGainMap_AudioParam.xml` is not tmpfs-patched (`disable_tel_earpiece` active).
  - Confirmed `com.android.shell:incall_2rows` is enabled and `persist.sys.phh.disable_voice_call_in=false`. *(Initial v1.0 check saw `d65f03c0` at `0x61814`; superseded by v1.1 `0d000014` at `0x609F4` — see Change #4.)*

*(Note: After a reboot, Android requires unlocking user 0 once before tapping Record; otherwise `CallButtonPresenter.callRecordClicked` throws `IllegalStateException` trying to access credential-encrypted SharedPreferences.)*

---

## Backups

Saved locally in `_local_cloud_backup/backups/dialer_messaging/` (gitignored — do **not** commit app data or stock APKs):
- `system_Dialer/Dialer.apk` — original DumberOS Dialer APK (`27,277,251` bytes)
- `system_messaging/messaging.apk` — original DumberOS Messaging APK (`36,829,031` bytes)
- `dialer_msg_data_bak.tar.gz` — original `/data/user/0` and `/data/user_de/0` data for both apps (`809,566` bytes)
- `roles_before.txt` — original `DIALER` (`com.google.android.dialer`) and `SMS` (`com.google.android.apps.messaging`) role holders
- `audio_policy_configuration.xml.orig` — stock `/vendor/etc/audio_policy_configuration.xml` (`19,545` bytes)
- `libaudiopolicymanagerdefault.so.orig` — stock `/system/lib64/libaudiopolicymanagerdefault.so` (`676,368` bytes)
- `SpeechVol_AudioParam.xml.orig` — stock `/vendor/etc/audio_param/SpeechVol_AudioParam.xml` (`4,325` bytes)

## Rollback

1. Disable or remove `los_dialer_messaging` in Magisk (reverts Dialer, Messaging, `incall_2rows` `service.sh`, `libaudiopolicymanagerdefault.so`, and `SpeechVol_AudioParam.xml` bind-mount).
2. Revert the TrebleDroid property if desired: `setprop persist.sys.phh.disable_voice_call_in true`.
3. Optionally disable the overlay: `cmd overlay disable com.android.shell:incall_2rows`.
4. To re-enable DumberOS's `−18 dB` `VolumeGainMap` patch: `rm -f /metadata/phh/disable_tel_earpiece`.
5. Reboot.

## Cleanup Completed
- Uninstalled `com.google.android.dialer` (`pm uninstall` → `Success`).
- Uninstalled `com.google.android.apps.messaging` (`pm uninstall` → `Success`).
- Removed Magisk module `com.chiller3.bcr` (marked with `/data/adb/modules/com.chiller3.bcr/remove`, verified gone after reboot).
- Deleted the two old broken `.amr` files (`<redacted_number>_261219_230038663.amr`, `<redacted_number>_261219_230330584.amr`) while keeping the valid recordings (`<redacted_number>_261219_231731919.amr`, `_3555_261219_233630390.amr`).
- Post-reboot check confirmed only `com.android.dialer` and `com.android.messaging` remain installed and hold `DIALER`/`SMS` roles, `[x] com.android.shell:incall_2rows` is active, and (in v1.0, later replaced by v1.1) `libaudiopolicymanagerdefault.so` was patched.

## Notes
- User to ear-check final `0 dB` speakerphone loudness on next call (and confirm earpiece is comfortable).

## Shareable All-in-One Magisk Module

Ready-to-flash zip for friends on **Qin F22 Pro / DumberOS 21 (Android 14 `arm64`)**:
- Zip (v1.1 — includes pre-S HW Rx patch fixing silent calls): `qin_f22_los_dialer_callrec_speaker_fix_v1.1.zip` (`12,584,781` bytes)
- SHA-256 (v1.1): `0bfcaaca8aded28bb731a7dc7771bc061f8e7cdab8e0e294462cae9ab114cd73`
- Previous zip (v1.0 — superseded, had `ret` patch silent-call bug): `qin_f22_los_dialer_callrec_speaker_fix_v1.0.zip` (`12,307,532` bytes, SHA-256 `26a432d808e5d84d9b11215b9981c19ce1bc1daf0defd630745295caeaa92fad`)
- Module scripts/config in git: `magisk_modules/los_dialer_messaging/` (binaries excluded; rebuilt via `scripts/build-local.ps1` or GitHub Actions using `scripts/patch_audiopolicy.py`)

### What the flashable zip does automatically
1. Checks Android 14 (`API=34`) and `arm64`.
2. Installs official LineageOS 21 `Dialer.apk` and `messaging.apk` with `.replace` markers (hides DumberOS `oat/` files) and clears `/data/system/package_cache/*`.
3. Marks `/data/adb/modules/com.chiller3.bcr/remove` if BCR is installed.
4. Checks `/system/lib64/libaudiopolicymanagerdefault.so` SHA-256 (`102b6901...` stock, `afe2b114...` v1.0, or `557e2762...` v1.1 already patched); if matched, applies the v1.1 3-byte branch patch (`0d000014` / `b 0x60a28` at `0x609F4`) and sets `persist.sys.phh.disable_voice_call_in=false` (saves previous value for `uninstall.sh`). If mismatched on another build, skips both cleanly so `audioserver` won't crash.
5. Creates `/metadata/phh/disable_tel_earpiece` (records `.created_disable_tel_earpiece` for `uninstall.sh`) to remove DumberOS's `−18 dB` `VolumeGainMap` cut.
6. Checks `/vendor/etc/audio_param/SpeechVol_AudioParam.xml` SHA-256 (`05a08230...` stock or `0d657b38...` already patched); if matched, bind-mounts the `0 dB` speaker version via `post-fs-data.sh` (earpiece untouched). If mismatched, skips cleanly.
7. On every boot (`service.sh`): waits for `sys.boot_completed=1` + PackageManager, then ensures `com.android.shell:incall_2rows` (`integer/incall_num_rows = 2`) is fabricated and enabled.
8. On first boot only (`.cleanup_done` marker): sets default `DIALER`/`SMS` roles to `com.android.dialer` / `com.android.messaging` and removes/disables `com.google.android.dialer` and `com.google.android.apps.messaging`.
9. `uninstall.sh` reverses `disable_voice_call_in`, removes `disable_tel_earpiece` (if created by the module), disables `incall_2rows`, and clears `package_cache`.

### How friends install it
1. Open **Magisk → Modules → Install from storage** and select `qin_f22_los_dialer_callrec_speaker_fix_v1.1.zip`.
2. Reboot.
3. **Unlock the phone once** after reboot before tapping the **● Record** button on a call.

### Build verification
- All 5 scripts (`update-binary`, `customize.sh`, `post-fs-data.sh`, `service.sh`, `uninstall.sh`) passed `sh -n` on Android.
- Archive passed `7z t` and Android `unzip -t` with zero errors; confirmed POSIX `/` paths throughout.
