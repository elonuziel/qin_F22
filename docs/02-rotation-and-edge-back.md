# Tilt-to-Rotate Suggestion & Edge-Back Gestures Investigation (Qin F22 Pro / DumberOS)

Date: 2026-12-22  
Device: Qin F22 Pro (`tdgsi_arm64_ab`, `arm64-v8a`, `640×960` @ `320 dpi` = `320×480 dp`, fontScale `1.28`, MT6769)  
ROM: `DumberOS` (`lineage_vanilla31`, Android 14 / SDK 34, `21.0-20261215-UNOFFICIAL-vanilla31`, `AP2A.240905.003`, `userdebug`)  
Root: Magisk `31.1`

---

## Goals

1. Show the small animated bottom-left **rotate suggestion button** when tilting the phone with auto-rotate off — **without** bringing back the full software navigation bar.
2. Keep gesture navigation (`navigation_mode=2`) working — specifically fix **left/right edge swipe-to-go-back**, which currently does nothing (only swipe-up from the bottom works).

---

## Baseline Device State (Before Any Changes)

| Setting / Resource | Value | Notes |
| --- | --- | --- |
| `ro.build.version.release` / `sdk` | `14` / `34` | Android 14 / LineageOS 21 base |
| `qemu.hw.mainkeys` / `persist.sys.phh.mainkeys` | `0` / `0` | Software navbar requested via `/system/build.prop` + `/system/etc/init/vndk.rc` |
| `android:bool/config_showNavigationBar` | `false` | Overridden by `/vendor/overlay/FrameworkResOverlay/FrameworkResOverlay.apk` (`com.mediatek.frameworkresoverlay`, priority `35`, immutable) |
| `me.phh.treble.overlay.navbar` | `STATE_DISABLED` | Mutable RRO (`/system/product/overlay/treble-overlay-NavBar.apk`, priority `2147483647`) |
| `org.lineageos.overlay.customization.navbar.nohint` | `STATE_DISABLED` | Mutable RRO (`/system/product/overlay/LineageNavigationBarNoHint/LineageNavigationBarNoHint.apk`) |
| `com.android.internal.systemui.navbar.gestural` | `STATE_ENABLED` | `navigation_mode=2` (`config_navBarInteractionMode=2`) |
| `content://lineagesettings/system` `force_show_navbar` | `0` | LineageOS setting |
| `content://lineagesettings/system` `navigation_bar_hint` | `1` | Gesture pill hint enabled |
| `settings get secure show_rotation_suggestions` | `null` | Unset (AOSP default `1`) |
| `settings get system hide_rotation_lock_toggle_for_accessibility` | `1` | Suppresses rotation lock UI in AOSP |
| `settings get system accelerometer_rotation` | `0` | Auto-rotate off (required for suggestion button) |
| `settings get system user_rotation` | `0` | Portrait |
| `settings get secure back_gesture_inset_scale_left` / `right` | `1.0` / `1.0` | Default edge-back width scale |
| `settings get secure enabled_accessibility_services` | Bitwarden + `com.dumbermini.keynavigator/.BankIdKeyService` | Must be preserved |
| Sensors (`DEVICE_ORIENTATION`, type 27) | Present & working | `OrientationSensorJudge` tracked `mProposedRotation=ROTATION_270` vs `mCurrentRotation=ROTATION_0` |
| Touch input (`/dev/input/event2`) | `mtk-tpd`, `640×960`, `crw-rw---- root input` | Direct multitouch device |

---

## Root Cause Analysis

### 1. Why the tilt-to-rotate suggestion button never appears

Initially, enabling the navbar appeared blocked by configuration overlays (`config_showNavigationBar=false`, `force_show_navbar=0`, `hide_rotation_lock_toggle_for_accessibility=1`).

**Test performed (Option 1 — reverted after testing):**
1. `settings put secure show_rotation_suggestions 1`
2. `settings put system hide_rotation_lock_toggle_for_accessibility 0`
3. `content insert --uri content://lineagesettings/system --bind name:s:force_show_navbar --bind value:i:1`
   *(Note: `content update` throws `IllegalArgumentException: Invalid setting: null` on `lineagesettings`; `content insert` updates it cleanly.)*
4. `cmd overlay enable me.phh.treble.overlay.navbar` → confirmed `cmd overlay lookup --verbose android android:bool/config_showNavigationBar` resolved to `true`.
5. Restarted SystemUI (`killall com.android.systemui`) — still no navbar (`mDecorInsetsInfo` bottom inset stayed `0`).
6. Performed full `adb reboot`, unlocked device — **still no navbar, no gesture pill, and no rotation button**. Confirmed visually via screenshot.

**Framework (`services.jar`) bytecode check (`classes3.dex`):**
- `DisplayPolicy.<init>` (`0f6008`–`0f605c`) reads `config_showNavigationBar` (`0x01110212`) and then checks `qemu.hw.mainkeys`: `"0"` sets `mHasNavigationBar = true`.
- `DisplayPolicy.updateSettings()` (`0f8180`–`0f81b0`) reads `LineageSettings.System.getIntForUser(..., "force_show_navbar", 0, -2)` into `mForceNavbar`.
- `DisplayPolicy` therefore **did** allow the navbar (`InsetsPolicy` printed `nav: WINDOW_STATE_SHOWING`, while `mForceShowNavigationBarEnabled=false` comes from AOSP's separate `ForceShowNavBarSettingsObserver`).

**SystemUI (`/system/system_ext/priv-app/SystemUI/SystemUI.apk`) bytecode check (`classes.dex`):**
- `NavigationBarControllerImpl.createNavigationBar(Display, Bundle, RegisterStatusBarResult)` at offset **`0x58643c`** (`insns_size = 12` 16-bit units) is compiled down to a **no-op stub**:
  ```text
  0000: if-nez v1, +003
  0002: return-void
  0003: invoke-virtual {v1}, Display.getDisplayId:()I
  0006: iget-object v0, v0, field@8ea0
  0008: invoke-virtual {v0}, Object.getClass:()Ljava/lang/Class;
  000b: return-void
  ```
- Even though `FloatingRotationButton` and `mRotationButtonController` still exist inside `NavigationBar` in `SystemUI.apk`, `NavigationBar` is never instantiated (`NavigationBarControllerImpl` dump shows no `NavigationBar (displayId=0)` entry at all).
- Consequently, neither Option 1 (full gesture navbar) nor Option 2 (`org.lineageos.overlay.customization.navbar.nohint`) can show the built-in button via `adb shell su` or RRO overlays.

**Test changes reverted cleanly:**
- `cmd overlay disable me.phh.treble.overlay.navbar` → `config_showNavigationBar=false`
- `force_show_navbar` → `0`
- `show_rotation_suggestions` → deleted (`null`)
- `hide_rotation_lock_toggle_for_accessibility` → `1`
- `navigation_mode` → left at `2`

---

### 2. Why swipe-up from the bottom works, but left/right edge-back does nothing

`dumpsys input` and `dumpsys activity service com.android.systemui` showed the exact split:

- **Why swipe-up works:**
  - `OverviewProxyService` is connected and bound to `com.android.launcher3/com.android.quickstep.TouchInteractionService` (`uid=10182`, `TrebuchetQuickStep`).
  - `com.android.launcher3` holds `android.permission.MONITOR_INPUT` (`prot=signature|recents`) and registers its own spy gesture monitor:
    ```text
    Gesture Monitors (implemented as spy windows):
      0: name='[Gesture Monitor] swipe-up', ownerPid=2148, ownerUid=10182
    ```
- **Why left/right edge-back fails:**
  - There is **no** `[Gesture Monitor] edge-swipe` spy window anywhere in `dumpsys input`.
  - SystemUI's `EdgeBackGestureHandler` is supposed to be attached by `NavigationBar` or `TaskbarDelegate`. Because `NavigationBarControllerImpl.createNavigationBar(...)` is stubbed out and `TaskbarDelegate` is uninitialized (`mNavigationMode=-1`):
    ```text
    EdgeBackGestureHandler:
      mIsEnabled=false
      mIsAttached=false
      mIsGestureHandlingEnabled=false
      mAllowGesture=false
      mEdgeBackPlugin=null
      mEdgeWidthLeft=60
      mEdgeWidthRight=60
    ```
  - Both the missing tilt-to-rotate suggestion button and the broken left/right edge-back gesture share the exact same root cause in DumberOS's `SystemUI.apk`.

---

## Solution Implemented

Built and installed a self-contained **43.2 KB** Magisk module (`qin_f22_gestures_rotate_edgeback_v1.0.zip`) containing a single **40.6 KB** pure-Java Android 14 APK (`com.qin.gestures`) plus a lightweight root `app_process` spy-monitor helper (`qin_edge_daemon`):

```text
magisk_modules/qin_gestures/
├── module.prop
├── customize.sh
├── service.sh
├── uninstall.sh
├── META-INF/com/google/android/{update-binary,updater-script}
└── system/app/QinGestures/QinGestures.apk   # built by CI / build-local.ps1
```

Source code & reproducible build scripts:
- `apps/qin_gestures/` (`AndroidManifest.xml`, `res/`, `src/`, `stubs/`, `build.ps1`, `build_java8.ps1`)
- Originally built locally with Java 8 + standalone `aapt2.jar` (`8.1.4`), `r8.jar` (`3.3.75` D8), `apksig.jar` (`8.1.4` v1/v2/v3 signing), `android.jar` (API 34), and Python 4-byte zipalign. Now also built automatically via GitHub Actions (`.github/workflows/build-qin-gestures.yml`).

### Components

1. **Bottom-left animated tilt-to-rotate button (`RotationButtonController` + `FloatingRotationView`)**
   - `TYPE_ACCESSIBILITY_OVERLAY` (`44 dp` circle inside `54 dp` shadow box), dark/light theme aware, custom-drawn Material phone outline + animated curved rotation arrow.
   - `OrientationEventListener` (`SENSOR_DELAY_NORMAL`) with ±30° cardinal snap, hysteresis dead zone, and `260 ms` debounce.
   - Runs **only** when `accelerometer_rotation == 0`, screen is on, and device is unlocked (0% sensor drain while screen is off or auto-rotate is enabled).
   - Tapping writes `Settings.System.USER_ROTATION` immediately via `WRITE_SETTINGS` (no `su` fork latency) with haptic feedback; auto-hides after configurable timeout (default `5 s`).
   - Also works with `allow 180° upside-down` toggle and one-tap **Preview rotate button**.

2. **Zero-interference left/right edge-back gestures (`EdgeSwipeDaemon` + `EdgeBackOverlay`)**
   - `service.sh` launches `com.qin.gestures.daemon.EdgeSwipeDaemon` via `app_process --nice-name=qin_edge_daemon` as `root` with a respawn loop.
   - Calls `InputManagerGlobal.getInstance().monitorGestureInput("edge-swipe", 0)` to register a **genuine AOSP `[Gesture Monitor] edge-swipe` spy window** alongside Launcher3's `[Gesture Monitor] swipe-up`.
   - Does **not** call `pilferPointers()` until horizontal inward drag exceeds slop (`8 dp`) with `dx > dy * 1.25`, so edge taps and vertical scrolling inside the edge zone pass straight through to apps untouched.
   - Respects `navigation_mode == 2`, `back_gesture_inset_scale_left`/`right`, screen interactive/unlocked state, and excludes the top `28 dp` and bottom `32 dp` (leaving Launcher3 swipe-up untouched).
   - Communicates over IPv4 loopback TCP `127.0.0.1:47621` (avoids SELinux `unix_stream_socket` denials under `Enforcing`; note `InetAddress.getLoopbackAddress()` resolved to `::1` on Android Java, so `InetAddress.getByName("127.0.0.1")` is used explicitly).
   - Draws a smooth Material curved edge-back pill + chevron arrow via a `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE` `TYPE_ACCESSIBILITY_OVERLAY`, triggers a `CLOCK_TICK` haptic at threshold (`36 dp`), and executes `AccessibilityService.performGlobalAction(GLOBAL_ACTION_BACK)` instantaneously on release.
   - Includes optional touchable fallback strips (`edge_fallback_strips`, off by default) if the daemon is ever stopped.

3. **Settings UI (`MainActivity`)**
   - Compact `NoActionBar` layout sized for `320×480 dp` @ `1.28×` font scale showing live status (`Service`, `Modify settings`, `Edge monitor`), toggles, timeout/width sliders, and **Preview rotate button**.

### Permission Notes
- `android.permission.MONITOR_INPUT` (`prot=signature|recents`) — not grantable to regular third-party APKs; available to `root`/`system` (`qin_edge_daemon`) and `com.android.launcher3`.
- `android.permission.INJECT_EVENTS` (`prot=signature`) — held by `com.android.shell` (`uid=2000`) and `root`/`system`.
- `WRITE_SETTINGS` — granted automatically by `service.sh` (`appops set com.qin.gestures WRITE_SETTINGS allow`).
- Existing `enabled_accessibility_services` entries (Bitwarden + `BankIdKeyService`) are preserved when `service.sh` appends `com.qin.gestures/com.qin.gestures.QinGesturesService`.
- Uninstalling the module runs `uninstall.sh`, stopping `qin_edge_daemon` and removing only `com.qin.gestures/` from `enabled_accessibility_services`.

---

## Cold-Boot Verification Results

After installing `qin_f22_gestures_rotate_edgeback_v1.0.zip` via `magisk --install-module`, removing the temporary `/data/app` copy, and rebooting:

- `pm path com.qin.gestures` → `/system/app/QinGestures/QinGestures.apk`
- `appops get com.qin.gestures WRITE_SETTINGS` → `allow`
- `enabled_accessibility_services` → Bitwarden + `BankIdKeyService` + `com.qin.gestures/com.qin.gestures.QinGesturesService`
- `qin_edge_daemon` running automatically as `root`
- `dumpsys input` Gesture Monitors:
  - `0: name='[Gesture Monitor] edge-swipe'`
  - `1: name='[Gesture Monitor] swipe-up'`
- `MainActivity` status: `Service: Active`, `Modify settings: Granted`, `Edge monitor: Active (monitor)`
- Live functional checks (all passed, zero logcat errors):
  - **Right-edge inward swipe** (`636,480 → 460,480`) in `DisplaySettingsActivity` → navigated back
  - **Left-edge inward swipe** (`4,480 → 185,480`) in `DisplaySettingsActivity` → navigated back
  - **Vertical scroll inside right edge** (`625,650 → 625,280`) in `DisplaySettingsActivity` → stayed on `DisplaySettingsActivity` (passed straight through)
  - **Rotate button preview + tap** (`82,874`) → `user_rotation` changed `0 → 1` (then restored to `0`)

---

## Environment Notes

- Multi-MB `adb pull` transfers on this USB cable/port can drop (`services.jar`, `sc1.dex.gz` dropped at 0–1%); smaller pulls (screenshots, ~60–300 KB) succeed reliably at ~15–24 MB/s.
- All bytecode inspections above were executed directly on-device via `unzip -p`, `/apex/com.android.art/bin/dexdump`, `strings`, and `od`.

---

## v1.1 Update: Corner Diagonal Swipe & Keypad Long-Press → Assistant

### Additional findings on Assistant triggers
- `settings get secure assistant` = `net.nhiroki.bluelineconsole/.applicationMain.MainActivity` (Blue Line Console).
- Also installed `ACTION_ASSIST` handlers: `com.google.android.googlequicksearchbox/.GoogleAppImplicitActionAssistGatewayInternal` (Google Assistant) and `com.facebook.aura/.main.AuraMainActivity` (Aura).
- SystemUI reported `mAssistantAvailable=true` and `mAssistantTouchGestureEnabled=true`, **but** Launcher3 (`TrebuchetQuickStep`) reported `assistantAvailable=false` because the same stubbed `NavigationBarControllerImpl.createNavigationBar(...)` prevents normal `NavBarHelper` → Launcher3 assistant wiring — so native corner swipes did nothing (and switching assistant apps would not fix it).
- Physical keypad (`mtk-kpd`, `/dev/input/event1`) only reports `KEY_MENU` (139), `KEY_BACK` (158), `KEY_PHONE` (169), `KEY_POWER` (116), `KEY_SELECT`, `KEY_RESTART`, D-pad, volume, and dial keys — no hardware `KEY_HOME` key, and `config_longPressOnHomeBehavior=0`.

### What v1.1 added (`qin_f22_gestures_rotate_edgeback_v1.1.zip`, `51.2 KB` / APK `48.6 KB`)
1. **Bottom-corner diagonal swipe → Assistant** (in `EdgeSwipeDaemon` + `CornerAssistOverlay`):
   - Watches bottom-left and bottom-right corner zones (default `42 dp`) for `24°–66°` diagonal inward+upward swipes.
   - Steals the gesture cleanly via `pilferPointers()` before Launcher3 turns it into Recents, shows a subtle glowing curved corner arc, and launches the configured corner assistant on release.
   - Straight-up center swipes pass straight through to Launcher3 untouched.
2. **Physical keypad long-press → Assistant** (in `QinGesturesService.onKeyEvent` with `flagRequestFilterKeyEvents` + `EdgeSwipeDaemon` `injectInputEvent` replay):
   - Intercepts the selected physical key (defaults to `KEYCODE_CALL`, with a **Detect next physical key press…** option in the app so any button can be learned directly).
   - Never intercepts `KEYCODE_POWER` or volume keys, and stays inactive when screen is off or locked.
   - Short press replays cleanly via `InputManagerGlobal.injectInputEvent(...)` (or `GLOBAL_ACTION_BACK` for `KEYCODE_BACK`).
   - Long press (`300–900 ms`, default `450 ms`) fires haptic pulse and launches the configured key assistant while swallowing the release so the normal short-press action doesn't trigger.
3. **Independent assistant pickers** (`AssistantHelper` + `MainActivity`):
   - Separate radio pickers for **Corner Swipe → Assistant** and **Keypad Long-Press → Assistant**, dynamically querying `ACTION_ASSIST` and `ACTION_VOICE_COMMAND` handlers (plus `System default assistant` and `None`).
   - Includes **Test launch** buttons and sliders for corner grab size and hold duration.

### v1.1 Cold-Boot Verification
- `codePath=/system/app/QinGestures`, `versionCode=2`, `versionName=1.1`
- `WRITE_SETTINGS: allow`, Bitwarden + `BankIdKeyService` + `QinGesturesService` preserved
- `qin_edge_daemon` running, TCP `127.0.0.1:47621` `ESTABLISHED`, both `[Gesture Monitor] edge-swipe` and `[Gesture Monitor] swipe-up` active
- **Bottom-right corner diagonal swipe** (`630,950 → 420,710`) → launched `net.nhiroki.bluelineconsole/.applicationMain.MainActivity`
- **Bottom-left corner diagonal swipe** (`10,950 → 220,710`) → launched `net.nhiroki.bluelineconsole/.applicationMain.MainActivity`
- **Center straight swipe-up** (`320,950 → 320,550`) → went Home (`QuickstepLauncher`), not hijacked
- **Right edge-back** (`636,480 → 450,480`) → navigated back cleanly
- Zero logcat errors.

---

## v1.2 Update: Gemini Floating Overlay, Circle to Search & "Ok Google" Findings

- **Added `Gemini overlay (KEYCODE_ASSIST)` (`__gemini_overlay__`)** to both assistant pickers in `Qin Gestures v1.2` (`qin_f22_gestures_rotate_edgeback_v1.2.zip`, `51.2 KB`), sending `KEY 219` via `qin_edge_daemon` to open `Ask Gemini` (`FloatyActivity`) directly over any app.
- **System default assistant switched to Google** (`cmd role add-role-holder --user 0 android.app.role.ASSISTANT com.google.android.googlequicksearchbox`, `voice_interaction_service = .../GsaVoiceInteractionService`).
  - Verified live: `KEYCODE_ASSIST` (219) opens `Ask Gemini` (`FloatyActivity`) over Settings.
  - Launcher3 still reports `assistantAvailable=false` even with Google active (same `createNavigationBar` stub).
- **Circle to Search (`Omnient`)**:
  - Google App `17.84.16.sa.arm64` includes `ContextualSearchServiceEntrypoint`, `omnient`, and `split_lens_ondevice_engine_play_ml_module.apk`.
  - Direct `LAUNCH_CONTEXTUAL_SEARCH` intent was ignored; `IVoiceInteractionManagerService.showSessionFromSession(null, {invocation_time_ms, omni.entry_point=1, micts_trigger=true}, 7, null)` returned `true` and bound `PhenotypeService`, but Google declined to launch the CTS UI (no Android `contextual_search` system service + `ro.product.model=DumberOS` / GMS eligibility gating).
- **"Ok Google" / Hotword**:
  - No `android.hardware.soundtrigger` HAL registered in `lshal`.
  - `dumpsys voiceinteraction`: `No Hotword detection connection`, `Enrolled KeyphraseSoundModels:` empty.
  - Google App is in `/data/app` (non-privileged), so `MANAGE_HOTWORD_DETECTION`, `MANAGE_SOUND_TRIGGER`, and `CAPTURE_AUDIO_HOTWORD` are all `granted=false` (`RECORD_AUDIO` is `granted=true`).
  - Recommendation: skip always-on hotword on the Qin F22 Pro (no low-power DSP offload; hurts standby battery) and trigger Gemini via corner swipe or keypad long-press instead.

---

## v1.3 Update: Corner Swipe Tuning (Beats Launcher3 `swipe-up`)

- Installed `qin_f22_gestures_rotate_edgeback_v1.3.zip` (`51.2 KB`, `versionCode=4`, `versionName=1.3`).
- Tuned corner diagonal swipe detection in `EdgeSwipeDaemon` / `Prefs` / `QinGesturesService`:
  - Default `corner_size_dp`: `42 → 54 dp` (slider range `32–76 dp`).
  - Pull threshold `cornerThresholdPx`: `58 → 38 dp`.
  - Diagonal angle widened to `~14°–76°` (`0.25` slope ratio).
  - Earlier `pilferPointers()` (`dx > 0.45 * slop && dy > 0.45 * slop && dist > 0.85 * slop`) so `[Gesture Monitor] edge-swipe` wins cleanly even when Launcher3's `[Gesture Monitor] swipe-up` holds slot `0`.
- Switched `corner_assistant` in `qin_gestures_prefs.xml` to `__gemini_overlay__` (matching `key_assistant`, keeping `rotate_allow_180=true`).
- Verified live after cold reboot:
  - Short bottom-right diagonal swipe (`620,940 → 510,810`) → `edge-swipe` stole from `swipe-up` and opened `FloatyActivity` (`Ask Gemini`)
  - Steep bottom-left diagonal swipe (`25,945 → 95,770`) → opened `FloatyActivity` (`Ask Gemini`)
  - Center straight swipe-up (`320,950 → 320,550`) → went Home (`QuickstepLauncher`), not hijacked
  - Right edge-back (`635,480 → 455,480`) → navigated back cleanly.

---

## v1.4 Update: Multi-Button Key Bindings & Number-Key Speed Dial

- Installed `qin_f22_gestures_rotate_edgeback_v1.4.zip` (`59.2 KB`, APK `56.6 KB`, `versionCode=5`, `versionName=1.4`).
- **Keypad Long-Press Bindings** (`key_bindings_json`):
  - Unlimited list of physical key → action bindings (with automatic migration from v1.3: `Call / Phone → Gemini overlay`).
  - Target types: any assistant (`Gemini overlay`, default, Blue Line Console, Google Assistant, Aura), **any launchable app**, **call a contact** (via standard Android `ACTION_PICK` phone URI — no `READ_CONTACTS` permission needed), or **call a phone number**.
  - Key picker includes presets (`Call`, `Menu`, `Back`, `OK/Center`, `*`, `#`) plus **Detect next physical key press…** (`Power` and `Volume` are never intercepted).
  - Shared `Hold duration` slider (`300–900 ms`, default `450 ms`); short presses replay cleanly.
- **Speed Dial (Long-Press `0–9`)** (`speed_dial_json`):
  - LineageOS Phone (`com.android.dialer`) has no built-in speed-dial UI, so this lives cleanly in `Qin Gestures`.
  - Uses `typeWindowStateChanged` (with `canRetrieveWindowContent="false"`) to track the foreground package safely.
  - Scope toggle: **Home screen only** (default — zero conflict while typing digits in apps/T9) or **Everywhere (except Dialer)**.
  - Action toggle: **Direct call** (`ACTION_CALL`, `CALL_PHONE` auto-granted by `service.sh`) or **Open dialer** (`ACTION_DIAL`, automatic fallback if permission missing).
  - Pick contacts via Android's system contact picker (zero `READ_CONTACTS` permission) or type a number + optional label.
- **Cold-boot verification:**
  - `versionCode=5`, `versionName=1.4`, `CALL_PHONE: granted=true`, `WRITE_SETTINGS: allow`, Bitwarden + `BankIdKeyService` + `QinGesturesService` preserved
  - `qin_edge_daemon` running, TCP `127.0.0.1:47621` `ESTABLISHED`, both `[Gesture Monitor] edge-swipe` and `[Gesture Monitor] swipe-up` active
  - Auto-migrated `Call / Phone → Gemini overlay` into `key_bindings_json`, keeping `corner_assistant=__gemini_overlay__` and `rotate_allow_180=true`
  - Verified BR corner swipe → `FloatyActivity` (`Ask Gemini`), center swipe-up → Home, right edge-back → Back, zero errors in `logcat`.

---

## v1.5 Update: OS-Wide Protected App Lock (Fixes Launcher3 Notification Bypass)

### Problem confirmed on device
- LineageOS/DumberOS Launcher3 stores its **Hidden & protected apps** list in `/data/data/com.android.launcher3/databases/trust_apps_db` (`-rw-rw---- u0_a182 u0_a182`), e.g. `1|com.facebook.aura|0|1` (`Muse`, `hidden=0`, `protected=1`).
- Launcher3 exposes no `ContentProvider` for it and registers no hook in `system_server`, `SystemUI`, or `NotificationManager`.
- `dumpsys activity intents` confirmed notification `PendingIntent`s launch `com.facebook.aura/.main.AuraMainActivity` directly, and `dumpsys usagestats` + SystemUI logs showed Muse resuming straight from notifications (`2026-12-23 23:13:41` and `23:18:12`) with zero `ConfirmLockPassword` / `TrustAppsActivity` prompt.

### What v1.5 added (`versionCode=6`, `versionName=1.5`, Magisk module `v1.5` / `versionCode=105`)
1. **Automatic root-daemon sync (`EdgeSwipeDaemon` v1.2):**
   - Watches `trust_apps_db` (`-wal`/`-journal` too) via lightweight `lastModified()`/`length()` checks only while the screen is interactive and unlocked.
   - Queries `SELECT pkgname FROM trust_apps WHERE protected=1;` using `/system/bin/sqlite3 -readonly`, validates package names (`^[a-zA-Z0-9._]+$`), and sends `TRUST <csv>` over `127.0.0.1:47621`.
   - Also responds to `GET_TOP` (sent on `ACTION_USER_PRESENT`) with `TOP <pkg>` parsed from `dumpsys activity activities` so unlocking straight back into a protected app is also caught.
2. **Synchronous shield + device-credential gate (`AppLockController` + `AppLockOverlay` + `AppLockActivity`):**
   - On `TYPE_WINDOW_STATE_CHANGED` for any `protected=1` package outside an active unlocked session, `AppLockOverlay` immediately places a full-screen opaque `FLAG_SECURE` `TYPE_ACCESSIBILITY_OVERLAY` shield so no frame leaks.
   - Launches non-exported `AppLockActivity` (`FLAG_SECURE`, `excludeFromRecents`, `noHistory`, `singleTop`, `taskAffinity="com.qin.gestures.applock"`, `LockTheme`) which presents Android's standard `BiometricPrompt` (`BIOMETRIC_STRONG | DEVICE_CREDENTIAL`).
   - Uses a separate `Context.RECEIVER_NOT_EXPORTED` receiver in `QinGesturesService` for `ACTION_APPLOCK_RESULT` and `ACTION_APPLOCK_UI_READY` so other apps cannot spoof unlock results.
   - Ignores transient packages (`android`, `com.qin.gestures`, `com.android.systemui`, `com.android.permissioncontroller`, IMEs/`tt9`) so in-app dialogs don't relock prematurely.
   - Relock policy (`MainActivity → Protected App Lock`): **Immediately when leaving app** (default), `30 s`, `1 min`, `5 min`, or **Only on screen off**; screen off always clears unlocked sessions.
3. **CI signing:**
   - Uploaded `_local_cloud_backup/keys/debug.keystore` as encrypted GitHub Actions secrets (`QIN_GESTURES_KEYSTORE_B64`, `QIN_GESTURES_KEYSTORE_PASS`, `QIN_GESTURES_KEY_ALIAS`, `QIN_GESTURES_KEY_PASS`) so CI builds sign identically and upgrade in place without a local Android SDK.

### Trade-offs & notes
- Because Launcher3 keeps its own `protected=1` check when tapping the app icon from Home, launching Muse from Launcher3 may prompt twice (Launcher3, then `QinGestures`).
- `com.facebook.aura` also logs its own built-in app lock (`AppLockRepository: onForeground: app lock disabled, nothing to do`), which can be used independently if desired.
- This is userspace enforcement via `AccessibilityService` + root daemon (not a `system_server` hook), which is sufficient for notifications, deep links, share sheets, Recents, and unlock-resume without requiring LSPosed.

### v1.5 Verification (CI run `51459045055`, commits `157cc3d` & `e9ee443`)
- `QinGestures-v1.5.apk` SHA-256: `9a0749f482dd885df28c2915425c56d7cde82773ad43e1e5b1c32492b92a21ac`
- `qin_f22_gestures_rotate_edgeback_v1.5.zip` SHA-256: `3b1d87b3c0979dea019ae068a813539110d90a4dc006f70dc3effb7621ca96f4`
- `adb install -r` succeeded in place over `v1.4` (all existing settings preserved); APK and `module.prop` persisted to `/data/adb/modules/qin_gestures/`.
- Verified live: `applock_protected_json=["com.facebook.aura"]`, `USE_BIOMETRIC: granted=true`, keyguard unlock into Muse → `BiometricPrompt`, direct `am start -n com.facebook.aura/.main.AuraMainActivity` → `BiometricPrompt` (`AppLockActivity` displayed in `+114ms`), PIN unlock → `AuraMainActivity` (no loop), leave to Home & reopen → `BiometricPrompt`, Back/Cancel → Home.

---

## v1.6 Update: Built-in Protected App Picker (Fixes Launcher3 Double Prompt)

- Installed `qin_gestures` `v1.6` (`versionCode=7`, Magisk module `v1.6` / `versionCode=106`, commit `1eed6e6`, CI run `51463404463`).
- `QinGestures-v1.6.apk` SHA-256: `859cfb69b6e27cb022954bcee5c9fdad8110c53147e26da6eb19e2ac42713f84`
- `qin_f22_gestures_rotate_edgeback_v1.6.zip` SHA-256: `c9d3c561f7bb0f84efe1c005128d1fd422b43fc2a03e8a25a256dc1f40127843`
- **Changes:**
  - Added **Choose protected apps…** multi-choice picker in `MainActivity → Protected App Lock` backed by `applock_manual_json` (one-time migration from `v1.5`'s `applock_protected_json`).
  - Added **Also sync Launcher3 protected apps** toggle (`applock_sync_launcher3`, default `false`). When off, `QinGesturesService` skips sending `TRUST_SYNC` and uses only the built-in picker list.
  - Set `protected=0` for `com.facebook.aura` in Launcher3's `trust_apps_db` (`1|com.facebook.aura|0|0`) and restarted Launcher3 so opening Muse from Home, notifications, deep links, or Recents all show a single `BiometricPrompt` with zero `logcat` dependency.
- **Verified live:** `adb install -r` auto-migrated `applock_manual_json=["com.facebook.aura"]`, APK and `module.prop` persisted to `/data/adb/modules/qin_gestures/`, `qin_edge_daemon` running, Muse prompted once via `AppLockActivity` and unlocked cleanly into `AuraMainActivity`.

---

## 2026-12-25 — Red Power Button Direct Lock (Disable Home-First Shortcut)

### Problem
Pressing the red physical power/hang-up button inside an app jumped to Home first and only locked/slept the screen on a second press.

### Root cause
- Raw capture (`getevent -lt` on `/dev/input/event1`, `mtk-kpd`) confirmed the red button emits **only `KEY_POWER` (scancode `116`)** — no `KEY_BACK`.
- `logcat` confirmed the first press fired `WindowManager: powerPress: ... mShortPressOnPowerBehavior=1` and launched `com.android.launcher3/.uioverrides.QuickstepLauncher` (Home); only the second press triggered `PowerManagerService: Going to sleep due to power_button`.
- Inspecting `PhoneWindowManager.powerPress(JII)V` in `/system/framework/services.jar` (`classes2.dex`, `code_off=0x460354`) showed DumberOS's Home-first hook runs **before** the `mShortPressOnPowerBehavior` `switch`:
  - `008f–0098`: if the notification panel is expanded, collapse it and return.
  - `0099–00a9`: if `!isOnHomeScreen() && mPowerButtonAction != 0`, call `shortPressPowerGoHome()` and return.
  - Because this check runs before the `switch`, setting `settings put global power_button_short_press 2` (`SHORT_PRESS_POWER_REALLY_GO_TO_SLEEP`) does **not** bypass it (tested live and reverted to `null`).
- `PhoneWindowManager.updateKeyAssignments()` (`code_off=0x461d34`) populates `mPowerButtonAction` from `LineageSettings.System.getIntForUser(cr, "key_power_button_action", default, USER_CURRENT)` (default from resource `0x3f070019`), which has no UI toggle in `Settings.apk` or `LineageParts.apk`.

### Fix (no `services.jar` patch or Magisk module needed)
```sh
content insert --uri content://lineagesettings/system --bind name:s:key_power_button_action --bind value:i:0
```
Persists directly in `/data/user_de/0/org.lineageos.lineagesettings/databases/lineagesettings.db` (`key_power_button_action|0`), takes effect immediately with no reboot, and leaves `services.jar` completely untouched (SHA-256 `900706d4c743cf3f8f5116280d0077eb22eb92c96b61f21f7a88dbe5d02a2bbc`).

### Verification
- Before: pressing `KEY_POWER` inside Settings launched `QuickstepLauncher` while staying `Awake`.
- After (`key_power_button_action=0`, `power_button_short_press=null`): single `input keyevent 26` inside `SettingsHomepageActivity` went immediately to `mWakefulness=Asleep` (`mLastSleepReason=power_button`) with zero Home transition; waking the screen remained on `SettingsHomepageActivity` behind the lock screen.
- Verified `key_power_button_action|0` persisted in `/data/user_de/0/org.lineageos.lineagesettings/databases/lineagesettings.db` (device-encrypted storage).

### Rollback
To restore DumberOS's default Home-then-lock behavior:
```sh
content delete --uri content://lineagesettings/system --where "name='key_power_button_action'"
```

---

## 2026-12-25 — Power Button Always Locks During Calls (`power_lock_in_call` `v1.0`)

### Problem
Even though `dumpsys window policy` reported `mIncallPowerBehavior=sleep` (`incall_power_button_behavior` defaults to sleep), pressing the red `POWER` button during a call hung up (or rejected an incoming ringing call) instead of locking/sleeping the screen.

### Root cause
DumberOS bypasses `mIncallPowerBehavior` inside `PhoneWindowManager.interceptPowerKeyDown(KeyEvent, boolean)` (`services.jar` → `classes2.dex`, `code_off=0x45f414`):
```java
if (telecom != null && interactive && (telecom.isRinging() || telecom.isInCall())) {
    hungUp = telecom.endCall();
}
```
At Dalvik code offset `0x0018` (`classes2.dex+0x45f454`), `38 00 15 00` (`if-eqz v0, -> 0x002d`) enters the block calling `isRinging()`, `isInCall()`, and `endCall()`.

### Fix (`magisk_modules/power_lock_in_call/` + `scripts/patch_services_power.py`)
A SHA-256-verified Magisk module that patches a copy of the device's own `/system/framework/services.jar` in-place (zero system binaries redistributed) — since `classes2.dex` is `ZIP_STORED` (uncompressed at raw offset `0xa75764`), only 5 fixed-offset binary writes are needed:
- `0xed4bb8` (`classes2.dex+0x45f454`): `38001500` → `28150000` (`goto -> 0x002d; nop`) — skips `endCall()` for **both active calls and incoming ringing calls**.
- Updates `classes2.dex` Adler-32 checksum (`0xa7576c`), SHA-1 signature (`0xa75770`), and both ZIP CRC-32 fields (`0xa75746`, `0x182d4c2`).
- Verifies stock SHA-256 (`900706d4c743cf3f8f5116280d0077eb22eb92c96b61f21f7a88dbe5d02a2bbc`), post-patch SHA-256 (`a1e5a3a8c7ff71e8c7daea1334bcfa03425bcabee34504409fffb4e8f0f68c85`), and runs `/apex/com.android.art/bin/dex2oat64 --compiler-filter=verify` before installing.
- Creates `c 0,0` whiteout nodes over the 6 stale `/system/framework/oat/arm64/services.{art,odex,vdex}` (+ `.fsv_meta`) files so `system_server` loads the patched `services.jar` directly, and sets `u:object_r:system_file:s0`.

### Verification (cold boot)
- `magisk --install-module` passed stock SHA-256, post-patch SHA-256, and `dex2oat64` verification.
- After reboot: `sys.boot_completed=1`, `/system/framework/services.jar` SHA-256 = `a1e5a3a8...`, patched bytes at `15551416` = `28 15 00 00`, all 6 stale `oat/arm64/services.*` files hidden, `system_server` mapped `/system/framework/services.jar` directly, zero `VerifyError` / `FATAL` entries in `logcat`.
- Confirmed `key_power_button_action=0` survived the reboot and single-press `KEYCODE_POWER` from `SettingsHomepageActivity` went straight to `Asleep` (`power_button`).
- **Still to test live:** press the red button during an actual active call and an incoming ringing call.

### Rollback
Remove/disable the **`power_lock_in_call`** Magisk module and reboot (`uninstall.sh` clears any `/data/dalvik-cache/arm64/system@framework@services.jar@classes.*` artifacts so stock `services.odex` is restored).

---

## 2026-12-29 — Zoom Out Screen Fix (`services.jar` `sw481dp`) & `qin_gestures` `v1.7` Per-App Auto Zoom-Out

### Problem
On DumberOS's stock display (`640×960` @ `320 dpi` = `sw320dp w320dp h452dp`, `smll`, `font_scale=1.28`), modern apps with non-scrollable modals (e.g., **Better Rail**, `com.betterrail`) clip or hide buttons off-screen (e.g., `מידע על הנסיעה`). Tapping Recents → **Zoom out screen** (`com.android.quickstep.util.DisplayDensityUtils.toggleTaskDensity`) did not fix Better Rail — instead it clipped text (`חדש` → `חד`, `עכשיו` → `עכ`, `חישוב מסלול` → `חישוב`), slid header buttons (`…`, `★`, `→`) under the `56 px` status bar, and rendered a blank route list.

### Root Cause
1. **`DisplayDensityUtils.toggleTaskDensity(int taskId)`** (`TrebuchetQuickStep.apk`, `classes8.dex`) computes `zoomedDpi = Math.round(320 * 2.0f / 3.0f) = 213` and calls `WindowContainerTransaction.setDensityDpi(task.token, 213)`.
2. **`TaskFragment.computeConfigResourceOverrides()`** (`services.jar` → `classes3.dex`, `code_off=0x146d50`):
   - `0x146fc6` (`0133`): clamped recomputed `screenWidthDp` (`481`) back to `Math.min(481, 320) = 320`.
   - `0x146ffe` (`014f`): clamped recomputed `screenHeightDp` (`679`) back to `Math.min(679, 452) = 452`.
   - `0x147090` (`0198`): only recomputed `smallestScreenWidthDp` for embedded multi-window tasks, leaving fullscreen zoomed-out tasks at `sw320dp`.
3. **AOSP split-brain density (cannot be solved per-task alone):** even after fixing `sw481dp w481dp h679dp` and restarting Better Rail's process, `ProcessRecord.compat` stayed `{320dpi always-compat}`, `DisplayManagerService` / `Display.getRealMetrics()` stayed `320 dpi` (`2.0×`), and `StatusBar` stayed `56 px` while `android:dimen/status_bar_height` (`28.0dp`) resolved to `37 px` inside the zoomed task. Controlled comparison proved **global `wm density 213` + `font_scale=1.28`** renders Better Rail cleanly with zero clipping and all 5 route cards visible.

### Fixes Applied

1. **`services.jar` `sw481dp` patch (`scripts/patch_services_zoom.py`)** — layered on top of `power_lock_in_call` `v1.0` (`a1e5a3a8...` → `e4bf0830...`) for native Android apps using Recents → **Zoom out screen**:
   - `classes3.dex+0x146fc6`: `38080b00` → `280b0000` (skip `Math.min` width clamp)
   - `classes3.dex+0x146ffe`: `38080b00` → `280b0000` (skip `Math.min` height clamp)
   - `classes3.dex+0x147090`: check `inOutConfig.densityDpi != 0` so `smallestScreenWidthDp = Math.min(screenWidthDp, screenHeightDp)`
   - Verified with `/apex/com.android.art/bin/dex2oat64 --compiler-filter=verify` and cold-booted cleanly (`e4bf0830...`, zero `VerifyError`/`FATAL`).
   - Pre-zoom backup saved at **`/data/adb/services_pre_zoom.jar.bak`** (`a1e5a3a8...`).

2. **`qin_gestures` `v1.7` — Per-App Auto Zoom-Out** (fixes React Native / split-brain apps like Better Rail while keeping the rest of the phone at comfortable `320 dpi` / `font_scale=1.28`, with zero ROM-file modifications):
   - UI card in `MainActivity → Per-App Auto Zoom-Out`: enable switch, multi-choice app picker (`auto_zoom_packages_json`), and zoom level picker (`213` default / `240` / `260` / `280` dpi).
   - `QinGesturesService` tracks foreground apps (ignoring transient dialogs/permission prompts/IMEs, `400 ms` exit debounce, resets on screen-off / `onDestroy()` / `uninstall.sh`) and sends `DENSITY <dpi>` / `DENSITY 0` over loopback IPC to `EdgeSwipeDaemon`, which invokes `/system/bin/wm density <dpi>` / `reset`.

### Rollback & Future ROM Updates
- **Revert `services.jar` zoom patch only** (keep `power_lock_in_call` `v1.0`):
  ```sh
  cp /data/adb/services_pre_zoom.jar.bak /data/adb/modules/power_lock_in_call/system/framework/services.jar
  chmod 0644 /data/adb/modules/power_lock_in_call/system/framework/services.jar
  chcon u:object_r:system_file:s0 /data/adb/modules/power_lock_in_call/system/framework/services.jar
  rm -f /data/dalvik-cache/arm64/system@framework@services.jar@classes.*
  reboot
  ```
- **Revert to stock `services.jar` (`900706d4...`):** disable or remove **`power_lock_in_call`** in Magisk and reboot.
- **Before flashing a newer DumberOS GSI:** run `scripts/check-gsi-compat.ps1 -ImagePath <new.img>` and disable `power_lock_in_call` before updating if `services.jar` changed. `qin_gestures` `v1.7` modifies no ROM files and survives ROM updates safely.
- **Reset display density manually (if ever needed):** `wm density reset` (`font_scale` is never modified).
