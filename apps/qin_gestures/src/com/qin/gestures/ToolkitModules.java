package com.qin.gestures;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import org.json.JSONArray;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Plug-and-play registry of independent F22 Toolkit feature modules.
 *
 * Defaults:
 *  - Brand-new installs (empty SharedPreferences): ALL modules start OFF.
 *  - Upgrades from v1.x / v2.0 (existing preferences present): migrates once
 *    with all 9 modules enabled so nothing disappears on upgrade.
 *
 * Removing a module here disables its runtime hooks (sensors, callbacks,
 * overlays, daemon polling, Quick Settings tile) and hides its UI/tab.
 */
public final class ToolkitModules {
    public static final String KEY_ENABLED_MODULES_JSON = "enabled_modules_json";

    public static final String ROTATE = "rotate";
    public static final String EDGE_BACK = "edge_back";
    public static final String CORNER_ASSIST = "corner_assist";
    public static final String KEY_BINDINGS = "key_bindings";
    public static final String SPEED_DIAL = "speed_dial";
    public static final String APP_LOCK = "app_lock";
    public static final String AUTO_ZOOM = "auto_zoom";
    public static final String DATA_QUOTA = "data_quota";
    public static final String SYSTEM_HEALTH = "system_health";

    public static final class ModuleDef {
        public final String id;
        public final String label;
        public final String summary;
        public final String tab; // "controls", "apps", "data", "system"
        public final boolean needsMagisk;
        public final String magiskNote;

        public ModuleDef(String id, String label, String summary, String tab,
                         boolean needsMagisk, String magiskNote) {
            this.id = id;
            this.label = label;
            this.summary = summary;
            this.tab = tab;
            this.needsMagisk = needsMagisk;
            this.magiskNote = magiskNote;
        }
    }

    public static final ModuleDef[] ALL = new ModuleDef[]{
            new ModuleDef(ROTATE, "Tilt-to-Rotate Button", "Bottom-left floating rotate suggestion", "controls",
                    false, "No root needed"),
            new ModuleDef(EDGE_BACK, "Edge-Back Gestures", "Left/right swipe back (zero interference)", "controls",
                    false, "Magisk optional (fallback strips without root)"),
            new ModuleDef(CORNER_ASSIST, "Corner Swipe → Assistant", "Bottom-corner diagonal swipe trigger", "controls",
                    true, "Needs Magisk"),
            new ModuleDef(KEY_BINDINGS, "Keypad Long-Press Bindings", "Apps, assistants, or calls on hold", "controls",
                    false, "Magisk optional (for short-press replay)"),
            new ModuleDef(SPEED_DIAL, "Speed Dial (0–9)", "Long-press digits to call contacts", "controls",
                    false, "Magisk optional (for short-press replay)"),
            new ModuleDef(APP_LOCK, "Protected App Lock", "OS-wide BiometricPrompt / PIN shield", "apps",
                    false, "Magisk optional (for Launcher3 sync)"),
            new ModuleDef(AUTO_ZOOM, "Per-App Auto Zoom-Out", "Switches density only in selected apps", "apps",
                    true, "Needs Magisk"),
            new ModuleDef(DATA_QUOTA, "WE826 Data Quota Sync", "Optional 100 GB router sync & QS tile", "data",
                    false, "Magisk optional (for [kernel] fallback)"),
            new ModuleDef(SYSTEM_HEALTH, "System Health & Toggles", "Live patch status, Power key & radio toggles", "system",
                    true, "Needs Magisk"),
    };

    private static volatile Set<String> sCached;

    private ToolkitModules() {}

    public static Set<String> getEnabled(Context ctx) {
        Set<String> c = sCached;
        if (c != null) return c;
        SharedPreferences sp = Prefs.get(ctx);
        Set<String> out = new LinkedHashSet<>();
        if (!sp.contains(KEY_ENABLED_MODULES_JSON)) {
            // Existing user upgrading from v1.x/v2.0 -> keep all modules ON.
            // Brand-new install (empty prefs) -> start with ALL OFF.
            if (!sp.getAll().isEmpty()) {
                for (ModuleDef m : ALL) out.add(m.id);
            }
            save(ctx, out);
            return out;
        }
        try {
            String raw = sp.getString(KEY_ENABLED_MODULES_JSON, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String id = arr.optString(i, "").trim();
                if (isKnown(id)) out.add(id);
            }
        } catch (Throwable ignored) {}
        sCached = Collections.unmodifiableSet(new LinkedHashSet<>(out));
        syncQuotaTileComponent(ctx, out.contains(DATA_QUOTA));
        return sCached;
    }

    public static boolean isEnabled(Context ctx, String id) {
        return getEnabled(ctx).contains(id);
    }

    public static boolean anyInTab(Context ctx, String tab) {
        Set<String> en = getEnabled(ctx);
        for (ModuleDef m : ALL) {
            if (m.tab.equals(tab) && en.contains(m.id)) return true;
        }
        return false;
    }

    public static void save(Context ctx, Set<String> ids) {
        Set<String> clean = new LinkedHashSet<>();
        if (ids != null) {
            for (String id : ids) {
                if (isKnown(id)) clean.add(id);
            }
        }
        JSONArray arr = new JSONArray();
        for (String id : clean) arr.put(id);
        Prefs.get(ctx).edit().putString(KEY_ENABLED_MODULES_JSON, arr.toString()).apply();
        sCached = Collections.unmodifiableSet(new LinkedHashSet<>(clean));
        syncQuotaTileComponent(ctx, clean.contains(DATA_QUOTA));
    }

    public static Set<String> presetMinimal() {
        Set<String> s = new LinkedHashSet<>();
        s.add(ROTATE);
        s.add(EDGE_BACK);
        return s;
    }

    public static Set<String> presetEssentialsNoRouter() {
        Set<String> s = new LinkedHashSet<>();
        for (ModuleDef m : ALL) {
            if (!DATA_QUOTA.equals(m.id)) s.add(m.id);
        }
        return s;
    }

    public static Set<String> presetAll() {
        Set<String> s = new LinkedHashSet<>();
        for (ModuleDef m : ALL) s.add(m.id);
        return s;
    }

    public static void clearData(Context ctx, String id) {
        SharedPreferences.Editor ed = Prefs.get(ctx).edit();
        if (ROTATE.equals(id)) {
            ed.remove(Prefs.KEY_ROTATE_ENABLED)
                    .remove(Prefs.KEY_ROTATE_TIMEOUT_MS)
                    .remove(Prefs.KEY_ROTATE_ALLOW_180);
        } else if (EDGE_BACK.equals(id)) {
            ed.remove(Prefs.KEY_EDGE_BACK_ENABLED)
                    .remove(Prefs.KEY_EDGE_WIDTH_DP)
                    .remove(Prefs.KEY_EDGE_FALLBACK_STRIPS)
                    .remove(Prefs.KEY_EDGE_HAPTICS);
        } else if (CORNER_ASSIST.equals(id)) {
            ed.remove(Prefs.KEY_CORNER_ASSIST_ENABLED)
                    .remove(Prefs.KEY_CORNER_SIZE_DP)
                    .remove(Prefs.KEY_CORNER_ASSISTANT);
        } else if (KEY_BINDINGS.equals(id)) {
            ed.remove(Prefs.KEY_ASSIST_KEY_ENABLED)
                    .remove(Prefs.KEY_ASSIST_KEY_CODE)
                    .remove(Prefs.KEY_ASSIST_KEY_HOLD_MS)
                    .remove(Prefs.KEY_KEY_ASSISTANT)
                    .remove(Prefs.KEY_BINDINGS_JSON);
        } else if (SPEED_DIAL.equals(id)) {
            ed.remove(Prefs.KEY_SPEED_DIAL_ENABLED)
                    .remove(Prefs.KEY_SPEED_DIAL_HOME_ONLY)
                    .remove(Prefs.KEY_SPEED_DIAL_DIRECT_CALL)
                    .remove(Prefs.KEY_SPEED_DIAL_JSON);
        } else if (APP_LOCK.equals(id)) {
            ed.remove(Prefs.KEY_APPLOCK_ENABLED)
                    .remove(Prefs.KEY_APPLOCK_RELOCK_MS)
                    .remove(Prefs.KEY_APPLOCK_MANUAL_JSON)
                    .remove(Prefs.KEY_APPLOCK_PROTECTED_JSON)
                    .remove(Prefs.KEY_APPLOCK_SYNC_LAUNCHER3);
        } else if (AUTO_ZOOM.equals(id)) {
            ed.remove(Prefs.KEY_AUTO_ZOOM_ENABLED)
                    .remove(Prefs.KEY_AUTO_ZOOM_DPI)
                    .remove(Prefs.KEY_AUTO_ZOOM_PACKAGES_JSON);
        } else if (DATA_QUOTA.equals(id)) {
            ed.remove(Prefs.KEY_QUOTA_ENABLED)
                    .remove(Prefs.KEY_QUOTA_ROUTER_URL)
                    .remove(Prefs.KEY_QUOTA_TOKEN)
                    .remove(Prefs.KEY_QUOTA_NOTIF_ENABLED)
                    .remove(Prefs.KEY_QUOTA_HAS_DATA)
                    .remove(Prefs.KEY_QUOTA_ROUTER_BYTES)
                    .remove(Prefs.KEY_QUOTA_PHONE_BYTES)
                    .remove(Prefs.KEY_QUOTA_PHONE_RX)
                    .remove(Prefs.KEY_QUOTA_PHONE_TX)
                    .remove(Prefs.KEY_QUOTA_OFFSET_BYTES)
                    .remove(Prefs.KEY_QUOTA_BYTES)
                    .remove(Prefs.KEY_QUOTA_COMBINED_BYTES)
                    .remove(Prefs.KEY_QUOTA_REMAINING_BYTES)
                    .remove(Prefs.KEY_QUOTA_SAFE_PACE_BYTES)
                    .remove(Prefs.KEY_QUOTA_AVG_PACE_BYTES)
                    .remove(Prefs.KEY_QUOTA_PCT_BITS)
                    .remove(Prefs.KEY_QUOTA_DAYS_LEFT)
                    .remove(Prefs.KEY_QUOTA_DAYS_ELAPSED)
                    .remove(Prefs.KEY_QUOTA_RESET_DAY)
                    .remove(Prefs.KEY_QUOTA_CYCLE_START)
                    .remove(Prefs.KEY_QUOTA_NEXT_RESET)
                    .remove(Prefs.KEY_QUOTA_LAST_SYNC_MS)
                    .remove(Prefs.KEY_QUOTA_LAST_ERROR)
                    .remove(Prefs.KEY_QUOTA_LAST_NOTIF_CYCLE)
                    .remove(Prefs.KEY_QUOTA_LAST_NOTIF_TIER)
                    .remove(Prefs.KEY_QUOTA_CELL_SOURCE)
                    .remove(Prefs.KEY_QUOTA_DAEMON_CELL_CYCLE)
                    .remove(Prefs.KEY_QUOTA_DAEMON_CELL_RX)
                    .remove(Prefs.KEY_QUOTA_DAEMON_CELL_TX);
        }
        ed.apply();
    }

    public static void syncQuotaTileComponent(Context ctx, boolean enabled) {
        try {
            PackageManager pm = ctx.getPackageManager();
            ComponentName cn = new ComponentName(ctx, QuotaTileService.class);
            int target = enabled
                    ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            if (pm.getComponentEnabledSetting(cn) != target) {
                pm.setComponentEnabledSetting(cn, target, PackageManager.DONT_KILL_APP);
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isKnown(String id) {
        for (ModuleDef m : ALL) {
            if (m.id.equals(id)) return true;
        }
        return false;
    }
}
