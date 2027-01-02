package com.qin.gestures;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Prefs {
    public static final String NAME = "qin_gestures_prefs";
    public static final String ACTION_PREVIEW_ROTATE = "com.qin.gestures.ACTION_PREVIEW_ROTATE";
    public static final String ACTION_CONFIG_CHANGED = "com.qin.gestures.ACTION_CONFIG_CHANGED";
    public static final String ACTION_LAUNCH_CORNER_ASSIST = "com.qin.gestures.ACTION_LAUNCH_CORNER_ASSIST";
    public static final String ACTION_LAUNCH_KEY_ASSIST = "com.qin.gestures.ACTION_LAUNCH_KEY_ASSIST";
    public static final String ACTION_DETECT_KEY = "com.qin.gestures.ACTION_DETECT_KEY";
    public static final String ACTION_KEY_DETECTED = "com.qin.gestures.ACTION_KEY_DETECTED";
    public static final String ACTION_APPLOCK_RESULT = "com.qin.gestures.ACTION_APPLOCK_RESULT";
    public static final String ACTION_APPLOCK_UI_READY = "com.qin.gestures.ACTION_APPLOCK_UI_READY";
    public static final String ACTION_HEALTH_QUERY = "com.qin.gestures.ACTION_HEALTH_QUERY";
    public static final String ACTION_SET_POWER_ACTION = "com.qin.gestures.ACTION_SET_POWER_ACTION";
    public static final String ACTION_SET_MOBILE_ALWAYS_ON = "com.qin.gestures.ACTION_SET_MOBILE_ALWAYS_ON";
    public static final String ACTION_DOZE_ALLOW_PKG = "com.qin.gestures.ACTION_DOZE_ALLOW_PKG";
    public static final String ACTION_SET_MAGISK_MODULE = "com.qin.gestures.ACTION_SET_MAGISK_MODULE";
    public static final String ACTION_SET_ALERT_SPEECH_MUTE = "com.qin.gestures.ACTION_SET_ALERT_SPEECH_MUTE";
    public static final String EXTRA_KEY_CODE = "key_code";
    public static final String EXTRA_VALUE_INT = "value_int";
    public static final String EXTRA_MODULE_ID = "module_id";
    public static final String EXTRA_ENABLED_BOOL = "enabled_bool";
    public static final String EXTRA_PACKAGE = "package";
    public static final String EXTRA_APP_LABEL = "app_label";
    public static final String EXTRA_UNLOCKED = "unlocked";
    public static final String EXTRA_GO_HOME = "go_home";
    public static final int DAEMON_PORT = 47621;

    public static final String ASSIST_DEFAULT = "__default__";
    public static final String ASSIST_GEMINI_OVERLAY = "__gemini_overlay__";
    public static final String ASSIST_NONE = "__none__";
    public static final String PREFIX_APP = "app:";
    public static final String PREFIX_CALL = "call:";

    public static final String KEY_ROTATE_ENABLED = "rotate_enabled";
    public static final String KEY_ROTATE_TIMEOUT_MS = "rotate_timeout_ms";
    public static final String KEY_ROTATE_ALLOW_180 = "rotate_allow_180";

    public static final String KEY_EDGE_BACK_ENABLED = "edge_back_enabled";
    public static final String KEY_EDGE_WIDTH_DP = "edge_width_dp";
    public static final String KEY_EDGE_FALLBACK_STRIPS = "edge_fallback_strips";
    public static final String KEY_EDGE_HAPTICS = "edge_haptics";

    public static final String KEY_CORNER_ASSIST_ENABLED = "corner_assist_enabled";
    public static final String KEY_CORNER_SIZE_DP = "corner_size_dp";
    public static final String KEY_CORNER_ASSISTANT = "corner_assistant";

    public static final String KEY_ASSIST_KEY_ENABLED = "assist_key_enabled";
    public static final String KEY_ASSIST_KEY_CODE = "assist_key_code";
    public static final String KEY_ASSIST_KEY_HOLD_MS = "assist_key_hold_ms";
    public static final String KEY_KEY_ASSISTANT = "key_assistant";

    public static final String KEY_BINDINGS_JSON = "key_bindings_json";
    public static final String KEY_SPEED_DIAL_ENABLED = "speed_dial_enabled";
    public static final String KEY_SPEED_DIAL_HOME_ONLY = "speed_dial_home_only";
    public static final String KEY_SPEED_DIAL_DIRECT_CALL = "speed_dial_direct_call";
    public static final String KEY_SPEED_DIAL_JSON = "speed_dial_json";

    public static final String KEY_APPLOCK_ENABLED = "applock_enabled";
    public static final String KEY_APPLOCK_RELOCK_MS = "applock_relock_ms";
    public static final String KEY_APPLOCK_PROTECTED_JSON = "applock_protected_json";
    public static final String KEY_APPLOCK_MANUAL_JSON = "applock_manual_json";
    public static final String KEY_APPLOCK_SYNC_LAUNCHER3 = "applock_sync_launcher3";

    public static final String KEY_AUTO_ZOOM_ENABLED = "auto_zoom_enabled";
    public static final String KEY_AUTO_ZOOM_DPI = "auto_zoom_dpi";
    public static final String KEY_AUTO_ZOOM_PACKAGES_JSON = "auto_zoom_packages_json";
    public static final int DEFAULT_AUTO_ZOOM_DPI = 213;

    public static final String KEY_QUOTA_ENABLED = "quota_enabled";
    public static final String KEY_QUOTA_ROUTER_URL = "quota_router_url";
    public static final String KEY_QUOTA_TOKEN = "quota_token";
    public static final String KEY_QUOTA_NOTIF_ENABLED = "quota_notif_enabled";
    public static final String KEY_QUOTA_HAS_DATA = "quota_has_data";
    public static final String KEY_QUOTA_ROUTER_BYTES = "quota_router_bytes";
    public static final String KEY_QUOTA_PHONE_BYTES = "quota_phone_bytes";
    public static final String KEY_QUOTA_PHONE_RX = "quota_phone_rx";
    public static final String KEY_QUOTA_PHONE_TX = "quota_phone_tx";
    public static final String KEY_QUOTA_OFFSET_BYTES = "quota_offset_bytes";
    public static final String KEY_QUOTA_BYTES = "quota_bytes";
    public static final String KEY_QUOTA_COMBINED_BYTES = "quota_combined_bytes";
    public static final String KEY_QUOTA_REMAINING_BYTES = "quota_remaining_bytes";
    public static final String KEY_QUOTA_SAFE_PACE_BYTES = "quota_safe_pace_bytes";
    public static final String KEY_QUOTA_AVG_PACE_BYTES = "quota_avg_pace_bytes";
    public static final String KEY_QUOTA_PCT_BITS = "quota_pct_bits";
    public static final String KEY_QUOTA_DAYS_LEFT = "quota_days_left";
    public static final String KEY_QUOTA_DAYS_ELAPSED = "quota_days_elapsed";
    public static final String KEY_QUOTA_RESET_DAY = "quota_reset_day";
    public static final String KEY_QUOTA_CYCLE_START = "quota_cycle_start";
    public static final String KEY_QUOTA_NEXT_RESET = "quota_next_reset";
    public static final String KEY_QUOTA_LAST_SYNC_MS = "quota_last_sync_ms";
    public static final String KEY_QUOTA_LAST_ERROR = "quota_last_error";
    public static final String KEY_QUOTA_LAST_NOTIF_CYCLE = "quota_last_notif_cycle";
    public static final String KEY_QUOTA_LAST_NOTIF_TIER = "quota_last_notif_tier";
    public static final String KEY_QUOTA_CELL_SOURCE = "quota_cell_source";
    public static final String KEY_QUOTA_DAEMON_CELL_CYCLE = "quota_daemon_cell_cycle";
    public static final String KEY_QUOTA_DAEMON_CELL_RX = "quota_daemon_cell_rx";
    public static final String KEY_QUOTA_DAEMON_CELL_TX = "quota_daemon_cell_tx";
    public static final String DEFAULT_QUOTA_ROUTER_URL = "http://192.168.1.1/cgi-bin/sim-quota";
    public static final long DEFAULT_QUOTA_BYTES = 100_000_000_000L;
    public static final int DEFAULT_QUOTA_RESET_DAY = 2;

    public static volatile boolean serviceRunning = false;
    public static volatile boolean daemonConnected = false;
    public static volatile String daemonMode = "disconnected";
    public static volatile long daemonLastHeartbeatMs = 0L;
    public static volatile boolean detectingKey = false;
    public static volatile boolean trustDbSynced = false;
    public static volatile Set<String> protectedPackages = Collections.emptySet();
    public static volatile Set<String> launcherProtectedPackages = Collections.emptySet();

    public static final class KeyBinding {
        public final int keyCode;
        public final String target;
        public final String label;

        public KeyBinding(int keyCode, String target, String label) {
            this.keyCode = keyCode;
            this.target = target;
            this.label = label;
        }
    }

    public static final class SpeedDialEntry {
        public final int digit; // 0..9
        public final String number;
        public final String name;

        public SpeedDialEntry(int digit, String number, String name) {
            this.digit = digit;
            this.number = number;
            this.name = name;
        }
    }

    private Prefs() {}

    public static SharedPreferences get(Context context) {
        Context storage = context.createDeviceProtectedStorageContext();
        return (storage != null ? storage : context).getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static boolean isRotateEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_ROTATE_ENABLED, true);
    }

    public static int getRotateTimeoutMs(Context ctx) {
        int v = get(ctx).getInt(KEY_ROTATE_TIMEOUT_MS, 5000);
        return Math.max(2000, Math.min(10000, v));
    }

    public static boolean isRotateAllow180(Context ctx) {
        return get(ctx).getBoolean(KEY_ROTATE_ALLOW_180, false);
    }

    public static boolean isEdgeBackEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_EDGE_BACK_ENABLED, true);
    }

    public static int getEdgeWidthDp(Context ctx) {
        int v = get(ctx).getInt(KEY_EDGE_WIDTH_DP, 24);
        return Math.max(14, Math.min(40, v));
    }

    public static boolean isEdgeFallbackStrips(Context ctx) {
        return get(ctx).getBoolean(KEY_EDGE_FALLBACK_STRIPS, false);
    }

    public static boolean isEdgeHaptics(Context ctx) {
        return get(ctx).getBoolean(KEY_EDGE_HAPTICS, true);
    }

    public static boolean isCornerAssistEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_CORNER_ASSIST_ENABLED, true);
    }

    public static int getCornerSizeDp(Context ctx) {
        int v = get(ctx).getInt(KEY_CORNER_SIZE_DP, 54);
        return Math.max(32, Math.min(76, v));
    }

    public static String getCornerAssistant(Context ctx) {
        return get(ctx).getString(KEY_CORNER_ASSISTANT, ASSIST_GEMINI_OVERLAY);
    }

    public static boolean isAssistKeyEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_ASSIST_KEY_ENABLED, true);
    }

    public static int getAssistKeyCode(Context ctx) {
        return get(ctx).getInt(KEY_ASSIST_KEY_CODE, KeyEvent.KEYCODE_CALL);
    }

    public static int getAssistKeyHoldMs(Context ctx) {
        int v = get(ctx).getInt(KEY_ASSIST_KEY_HOLD_MS, 450);
        return Math.max(300, Math.min(900, v));
    }

    public static String getKeyAssistant(Context ctx) {
        return get(ctx).getString(KEY_KEY_ASSISTANT, ASSIST_GEMINI_OVERLAY);
    }

    public static List<KeyBinding> getKeyBindings(Context ctx) {
        SharedPreferences sp = get(ctx);
        if (!sp.contains(KEY_BINDINGS_JSON)) {
            // One-time migration from v1.3 single-key binding
            List<KeyBinding> seeded = new ArrayList<>();
            int oldKey = sp.getInt(KEY_ASSIST_KEY_CODE, KeyEvent.KEYCODE_CALL);
            String oldTarget = sp.getString(KEY_KEY_ASSISTANT, ASSIST_GEMINI_OVERLAY);
            if (!ASSIST_NONE.equals(oldTarget)) {
                seeded.add(new KeyBinding(oldKey, oldTarget, AssistantHelper.getDisplayLabel(ctx, oldTarget)));
            }
            saveKeyBindings(ctx, seeded);
            return seeded;
        }
        List<KeyBinding> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_BINDINGS_JSON, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                int kc = o.optInt("key", 0);
                String target = o.optString("target", "");
                String label = o.optString("label", "");
                if (kc > 0 && !target.isEmpty() && !ASSIST_NONE.equals(target)) {
                    if (label.isEmpty()) label = AssistantHelper.getDisplayLabel(ctx, target);
                    list.add(new KeyBinding(kc, target, label));
                }
            }
        } catch (Throwable ignored) {}
        return list;
    }

    public static void saveKeyBindings(Context ctx, List<KeyBinding> list) {
        JSONArray arr = new JSONArray();
        try {
            for (KeyBinding b : list) {
                JSONObject o = new JSONObject();
                o.put("key", b.keyCode);
                o.put("target", b.target);
                o.put("label", b.label);
                arr.put(o);
            }
        } catch (Throwable ignored) {}
        get(ctx).edit().putString(KEY_BINDINGS_JSON, arr.toString()).apply();
    }

    public static KeyBinding findBindingForKey(Context ctx, int keyCode) {
        for (KeyBinding b : getKeyBindings(ctx)) {
            if (b.keyCode == keyCode) return b;
        }
        return null;
    }

    public static void upsertKeyBinding(Context ctx, KeyBinding binding) {
        List<KeyBinding> list = getKeyBindings(ctx);
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).keyCode == binding.keyCode) {
                list.set(i, binding);
                replaced = true;
                break;
            }
        }
        if (!replaced) list.add(binding);
        saveKeyBindings(ctx, list);
    }

    public static void removeKeyBinding(Context ctx, int keyCode) {
        List<KeyBinding> list = getKeyBindings(ctx);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).keyCode == keyCode) list.remove(i);
        }
        saveKeyBindings(ctx, list);
    }

    public static boolean isSpeedDialEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_SPEED_DIAL_ENABLED, true);
    }

    public static boolean isSpeedDialHomeOnly(Context ctx) {
        return get(ctx).getBoolean(KEY_SPEED_DIAL_HOME_ONLY, true);
    }

    public static boolean isSpeedDialDirectCall(Context ctx) {
        return get(ctx).getBoolean(KEY_SPEED_DIAL_DIRECT_CALL, true);
    }

    public static boolean isAppLockEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_APPLOCK_ENABLED, true);
    }

    public static boolean isAppLockSyncLauncher3(Context ctx) {
        return get(ctx).getBoolean(KEY_APPLOCK_SYNC_LAUNCHER3, false);
    }

    public static boolean isAutoZoomEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_AUTO_ZOOM_ENABLED, true);
    }

    public static int getAutoZoomDpi(Context ctx) {
        int v = get(ctx).getInt(KEY_AUTO_ZOOM_DPI, DEFAULT_AUTO_ZOOM_DPI);
        return Math.max(180, Math.min(320, v));
    }

    public static String getAutoZoomDpiLabel(int dpi) {
        if (dpi == 213) return "213 dpi (67%, max room)";
        if (dpi == 240) return "240 dpi (75%, balanced)";
        if (dpi == 260) return "260 dpi (81%, slight zoom)";
        if (dpi == 280) return "280 dpi (87%, subtle)";
        return dpi + " dpi";
    }

    public static Set<String> getAutoZoomPackages(Context ctx) {
        return readPkgSet(get(ctx), KEY_AUTO_ZOOM_PACKAGES_JSON);
    }

    public static void saveAutoZoomPackages(Context ctx, Set<String> pkgs) {
        writePkgSet(get(ctx), KEY_AUTO_ZOOM_PACKAGES_JSON, pkgs);
    }

    public static boolean isQuotaEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_QUOTA_ENABLED, true);
    }

    public static boolean isQuotaNotifEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_QUOTA_NOTIF_ENABLED, true);
    }

    public static String getQuotaRouterUrl(Context ctx) {
        return get(ctx).getString(KEY_QUOTA_ROUTER_URL, DEFAULT_QUOTA_ROUTER_URL);
    }

    public static String getQuotaToken(Context ctx) {
        return get(ctx).getString(KEY_QUOTA_TOKEN, "");
    }

    public static Set<String> getManualProtectedPackages(Context ctx) {
        SharedPreferences sp = get(ctx);
        if (!sp.contains(KEY_APPLOCK_MANUAL_JSON)) {
            // One-time migration from v1.5 cached Launcher3 list
            Set<String> migrated = getProtectedPackages(ctx);
            saveManualProtectedPackages(ctx, migrated);
            return migrated;
        }
        return readPkgSet(sp, KEY_APPLOCK_MANUAL_JSON);
    }

    public static void saveManualProtectedPackages(Context ctx, Set<String> pkgs) {
        writePkgSet(get(ctx), KEY_APPLOCK_MANUAL_JSON, pkgs);
    }

    public static Set<String> getEffectiveProtectedPackages(Context ctx) {
        Set<String> out = new LinkedHashSet<>(getManualProtectedPackages(ctx));
        if (isAppLockSyncLauncher3(ctx)) {
            out.addAll(launcherProtectedPackages);
        }
        return out;
    }

    public static long getAppLockRelockMs(Context ctx) {
        return get(ctx).getLong(KEY_APPLOCK_RELOCK_MS, 0L);
    }

    public static String getRelockLabel(long ms) {
        if (ms < 0L) return "Only on screen off";
        if (ms == 0L) return "Immediately when leaving app";
        if (ms == 30_000L) return "After 30 seconds away";
        if (ms == 60_000L) return "After 1 minute away";
        if (ms == 300_000L) return "After 5 minutes away";
        return (ms / 1000L) + " s away";
    }

    public static Set<String> getProtectedPackages(Context ctx) {
        return readPkgSet(get(ctx), KEY_APPLOCK_PROTECTED_JSON);
    }

    public static void saveProtectedPackages(Context ctx, Set<String> pkgs) {
        writePkgSet(get(ctx), KEY_APPLOCK_PROTECTED_JSON, pkgs);
    }

    private static Set<String> readPkgSet(SharedPreferences sp, String key) {
        Set<String> set = new LinkedHashSet<>();
        try {
            JSONArray arr = new JSONArray(sp.getString(key, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String pkg = arr.optString(i, "").trim();
                if (!pkg.isEmpty()) set.add(pkg);
            }
        } catch (Throwable ignored) {}
        return set;
    }

    private static void writePkgSet(SharedPreferences sp, String key, Set<String> pkgs) {
        JSONArray arr = new JSONArray();
        if (pkgs != null) {
            for (String p : pkgs) {
                if (p != null && !p.trim().isEmpty()) arr.put(p.trim());
            }
        }
        sp.edit().putString(key, arr.toString()).apply();
    }

    public static void updateProtectedPackagesCache(Set<String> pkgs, boolean synced) {
        Set<String> copy = new LinkedHashSet<>();
        if (pkgs != null) copy.addAll(pkgs);
        protectedPackages = Collections.unmodifiableSet(copy);
        if (synced) trustDbSynced = true;
    }

    public static void updateLauncherProtectedPackagesCache(Set<String> pkgs) {
        Set<String> copy = new LinkedHashSet<>();
        if (pkgs != null) copy.addAll(pkgs);
        launcherProtectedPackages = Collections.unmodifiableSet(copy);
        trustDbSynced = true;
    }

    public static Map<Integer, SpeedDialEntry> getSpeedDials(Context ctx) {
        Map<Integer, SpeedDialEntry> map = new LinkedHashMap<>();
        try {
            JSONObject obj = new JSONObject(get(ctx).getString(KEY_SPEED_DIAL_JSON, "{}"));
            for (int d = 0; d <= 9; d++) {
                JSONObject e = obj.optJSONObject(String.valueOf(d));
                if (e != null) {
                    String num = e.optString("number", "").trim();
                    String name = e.optString("name", "").trim();
                    if (!num.isEmpty()) {
                        map.put(d, new SpeedDialEntry(d, num, name.isEmpty() ? num : name));
                    }
                }
            }
        } catch (Throwable ignored) {}
        return map;
    }

    public static void setSpeedDial(Context ctx, int digit, String number, String name) {
        Map<Integer, SpeedDialEntry> map = getSpeedDials(ctx);
        if (number == null || number.trim().isEmpty()) {
            map.remove(digit);
        } else {
            String n = number.trim();
            String nm = (name == null || name.trim().isEmpty()) ? n : name.trim();
            map.put(digit, new SpeedDialEntry(digit, n, nm));
        }
        saveSpeedDials(ctx, map);
    }

    private static void saveSpeedDials(Context ctx, Map<Integer, SpeedDialEntry> map) {
        JSONObject obj = new JSONObject();
        try {
            for (Map.Entry<Integer, SpeedDialEntry> en : map.entrySet()) {
                JSONObject e = new JSONObject();
                e.put("number", en.getValue().number);
                e.put("name", en.getValue().name);
                obj.put(String.valueOf(en.getKey()), e);
            }
        } catch (Throwable ignored) {}
        get(ctx).edit().putString(KEY_SPEED_DIAL_JSON, obj.toString()).apply();
    }

    public static int keyCodeToDigit(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            return keyCode - KeyEvent.KEYCODE_0;
        }
        return -1;
    }

    public static int digitToKeyCode(int digit) {
        if (digit >= 0 && digit <= 9) {
            return KeyEvent.KEYCODE_0 + digit;
        }
        return 0;
    }

    public static String formatKeyName(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_CALL: return "Call / Phone";
            case KeyEvent.KEYCODE_MENU: return "Menu";
            case KeyEvent.KEYCODE_BACK: return "Back";
            case KeyEvent.KEYCODE_DPAD_CENTER: return "OK / Center";
            case KeyEvent.KEYCODE_DPAD_UP: return "D-Pad Up";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "D-Pad Down";
            case KeyEvent.KEYCODE_DPAD_LEFT: return "D-Pad Left";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "D-Pad Right";
            case KeyEvent.KEYCODE_STAR: return "Star (*)";
            case KeyEvent.KEYCODE_POUND: return "Pound (#)";
            default:
                int d = keyCodeToDigit(keyCode);
                if (d >= 0) return "Key " + d;
                return KeyEvent.keyCodeToString(keyCode).replace("KEYCODE_", "") + " (" + keyCode + ")";
        }
    }
}
