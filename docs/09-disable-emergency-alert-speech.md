# Disable Emergency Alert Speech (TTS) on Wireless Emergency Alerts

Investigated on **2027-01-02** on the **DUOQIN F22 Pro** running **DumberOS 21 / Android 14 GSI** (`com.android.cellbroadcastreceiver.module` from `/apex/com.android.cellbroadcast/priv-app/CellBroadcastApp@AP2A.240905.003/CellBroadcastApp.apk`), SIM `42502` (IL).

## Symptom

Wireless Emergency Alerts (channel `4370` observed in `cell_broadcasts_v13.db`) read the full alert message aloud via `com.google.android.tts`.

There is **no toggle** in Settings to turn this off, and even editing `enable_alert_speech` directly in:
```text
/data/user_de/0/com.android.cellbroadcastreceiver.module/shared_prefs/com.android.cellbroadcastreceiver.module_preferences.xml
```
from `true` to `false` (and force-stopping the package) **does not stop it from speaking**.

## Root Cause

In `CellBroadcastAlertService.openEmergencyAlertNotification()` inside `CellBroadcastApp.apk`:

```java
if (!res.getBoolean(R.bool.show_alert_speech_setting)
        || prefs.getBoolean("enable_alert_speech",
                res.getBoolean(R.bool.enable_alert_speech_default))) {
    audioIntent.putExtra(ALERT_AUDIO_MESSAGE_BODY, messageBody);
}
```

On this build/carrier configuration:
- `com.android.cellbroadcastreceiver.module:bool/show_alert_speech_setting` = `false`
- `com.android.cellbroadcastreceiver.module:bool/enable_alert_speech_default` = `true`

Because `show_alert_speech_setting` is `false`, `openEmergencyAlertNotification()` short-circuits (`if-eqz` jumps directly to `putExtra(ALERT_AUDIO_MESSAGE_BODY, ...)`), **ignoring `SharedPreferences("enable_alert_speech")` entirely** and always passing the message body to `CellBroadcastAlertAudio` for TTS.

This is **upstream AOSP `CellBroadcastApp` behavior**, not a Qin F22 or LineageOS/DumberOS bug.

## Fix (No APK Patching)

Use two fabricated Runtime Resource Overlays (RROs) targeting `CellBroadcastCustomization`:

1. Set `bool/show_alert_speech_setting` = `true` (so the app respects `enable_alert_speech` and exposes the toggle in Settings).
2. Set `bool/enable_alert_speech_default` = `false` (so speech defaults to off even if preferences reset).
3. Ensure `enable_alert_speech` is `false` in `com.android.cellbroadcastreceiver.module_preferences.xml`, then force-stop the package.

> **Important (reboot persistence):** Android's `OverlayManagerService` **drops fabricated overlays from `/data/resource-cache/` on reboot** on this build (observed after a reboot at ~15:38 on 2027-01-02, causing the 16:34 channel `4370` alert to speak again even though `enable_alert_speech` remained `false`). To survive reboots, install the `/data/adb/service.d/` script below (matching the existing `/data/adb/modules/los_dialer_messaging/service.sh` convention for `incall_2rows`).

Run as root (`su`):

```sh
# 1. Fabricate overlays
cmd overlay fabricate --target com.android.cellbroadcastreceiver.module --target-name CellBroadcastCustomization --name cb_show_alert_speech_setting com.android.cellbroadcastreceiver.module:bool/show_alert_speech_setting 0x12 1
cmd overlay fabricate --target com.android.cellbroadcastreceiver.module --target-name CellBroadcastCustomization --name cb_enable_alert_speech_default com.android.cellbroadcastreceiver.module:bool/enable_alert_speech_default 0x12 0

# 2. Enable overlays for user 0
cmd overlay enable --user 0 com.android.shell:cb_show_alert_speech_setting
cmd overlay enable --user 0 com.android.shell:cb_enable_alert_speech_default

# 3. Ensure preference is false
PREF="/data/user_de/0/com.android.cellbroadcastreceiver.module/shared_prefs/com.android.cellbroadcastreceiver.module_preferences.xml"
sed -i 's|<boolean name="enable_alert_speech" value="true" />|<boolean name="enable_alert_speech" value="false" />|' "$PREF"

# 4. Reload package
am force-stop com.android.cellbroadcastreceiver.module
```

### Boot Persistence Script (`/data/adb/service.d/disable_cb_alert_speech.sh`)

```sh
cat << "EOF" > /data/adb/service.d/disable_cb_alert_speech.sh
#!/system/bin/sh
# Wait until boot finishes and OverlayManagerService is ready
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
sleep 5

PKG="com.android.cellbroadcastreceiver.module"
TARGET="CellBroadcastCustomization"

if ! cmd overlay list "$PKG" 2>/dev/null | grep -q "cb_show_alert_speech_setting"; then
    cmd overlay fabricate --target "$PKG" --target-name "$TARGET" --name cb_show_alert_speech_setting "$PKG:bool/show_alert_speech_setting" 0x12 1
fi
if ! cmd overlay list "$PKG" 2>/dev/null | grep -q "cb_enable_alert_speech_default"; then
    cmd overlay fabricate --target "$PKG" --target-name "$TARGET" --name cb_enable_alert_speech_default "$PKG:bool/enable_alert_speech_default" 0x12 0
fi

cmd overlay enable --user 0 com.android.shell:cb_show_alert_speech_setting
cmd overlay enable --user 0 com.android.shell:cb_enable_alert_speech_default
am force-stop "$PKG" 2>/dev/null || true
EOF
chmod 755 /data/adb/service.d/disable_cb_alert_speech.sh
```

Alerts, tones, vibration, and full-screen dialogs are completely unaffected — only TTS playback is disabled.

## Verification

```sh
cmd overlay list com.android.cellbroadcastreceiver.module
# [x] com.android.shell:cb_show_alert_speech_setting
# [x] com.android.shell:cb_enable_alert_speech_default

cmd overlay lookup com.android.cellbroadcastreceiver.module com.android.cellbroadcastreceiver.module:bool/show_alert_speech_setting
# true

cmd overlay lookup com.android.cellbroadcastreceiver.module com.android.cellbroadcastreceiver.module:bool/enable_alert_speech_default
# false

grep "enable_alert_speech" /data/user_de/0/com.android.cellbroadcastreceiver.module/shared_prefs/com.android.cellbroadcastreceiver.module_preferences.xml
# <boolean name="enable_alert_speech" value="false" />
```

## Undo

```sh
rm -f /data/adb/service.d/disable_cb_alert_speech.sh
cmd overlay disable --user 0 com.android.shell:cb_show_alert_speech_setting
cmd overlay disable --user 0 com.android.shell:cb_enable_alert_speech_default
am force-stop com.android.cellbroadcastreceiver.module
```
