package com.qin.gestures;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AssistantHelper {
    public static final class Choice {
        public final String value;
        public final String label;

        public Choice(String value, String label) {
            this.value = value;
            this.label = label;
        }
    }

    private AssistantHelper() {}

    public static List<Choice> queryChoices(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        Map<String, Choice> map = new LinkedHashMap<>();
        map.put(Prefs.ASSIST_DEFAULT, new Choice(Prefs.ASSIST_DEFAULT, "System default assistant"));
        map.put(Prefs.ASSIST_GEMINI_OVERLAY, new Choice(Prefs.ASSIST_GEMINI_OVERLAY, "Gemini overlay (KEYCODE_ASSIST)"));

        addIntentHandlers(pm, map, new Intent(Intent.ACTION_ASSIST));
        addIntentHandlers(pm, map, new Intent(Intent.ACTION_VOICE_COMMAND));

        map.put(Prefs.ASSIST_NONE, new Choice(Prefs.ASSIST_NONE, "None (disabled)"));
        return new ArrayList<>(map.values());
    }

    public static List<Choice> queryLaunchableApps(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(main, PackageManager.MATCH_ALL);
        Map<String, Choice> byPkg = new LinkedHashMap<>();
        if (list != null) {
            for (ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (byPkg.containsKey(pkg)) continue;
                CharSequence lbl = ri.loadLabel(pm);
                String name = (lbl != null && lbl.length() > 0) ? lbl.toString() : pkg;
                byPkg.put(pkg, new Choice(Prefs.PREFIX_APP + pkg, name));
            }
        }
        List<Choice> out = new ArrayList<>(byPkg.values());
        Collections.sort(out, Comparator.comparing(c -> c.label.toLowerCase()));
        return out;
    }

    private static void addIntentHandlers(PackageManager pm, Map<String, Choice> map, Intent intent) {
        try {
            List<ResolveInfo> list = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL);
            if (list == null) return;
            for (ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null) continue;
                ComponentName cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
                String flat = cn.flattenToShortString();
                if (map.containsKey(flat)) continue;
                CharSequence appLabel = ri.activityInfo.applicationInfo != null
                        ? pm.getApplicationLabel(ri.activityInfo.applicationInfo) : null;
                CharSequence actLabel = ri.loadLabel(pm);
                String label = (appLabel != null && appLabel.length() > 0)
                        ? appLabel.toString()
                        : (actLabel != null ? actLabel.toString() : ri.activityInfo.packageName);
                if (label.equals("Google")) label = "Google Assistant";
                map.put(flat, new Choice(flat, label + " (" + ri.activityInfo.packageName + ")"));
            }
        } catch (Throwable ignored) {}
    }

    public static String getDisplayLabel(Context ctx, String value) {
        if (value == null || value.isEmpty() || Prefs.ASSIST_DEFAULT.equals(value)) {
            String sys = Settings.Secure.getString(ctx.getContentResolver(), "assistant");
            if (sys != null && !sys.isEmpty()) {
                ComponentName cn = ComponentName.unflattenFromString(sys);
                if (cn != null) {
                    try {
                        CharSequence lbl = ctx.getPackageManager()
                                .getApplicationLabel(ctx.getPackageManager().getApplicationInfo(cn.getPackageName(), 0));
                        return "Default (" + lbl + ")";
                    } catch (Throwable ignored) {}
                }
            }
            return "System default assistant";
        }
        if (Prefs.ASSIST_GEMINI_OVERLAY.equals(value)) return "Gemini overlay";
        if (Prefs.ASSIST_NONE.equals(value)) return "None (disabled)";
        if (value.startsWith(Prefs.PREFIX_APP)) {
            String pkg = value.substring(Prefs.PREFIX_APP.length());
            try {
                CharSequence lbl = ctx.getPackageManager()
                        .getApplicationLabel(ctx.getPackageManager().getApplicationInfo(pkg, 0));
                return lbl.toString();
            } catch (Throwable ignored) {
                return pkg;
            }
        }
        if (value.startsWith(Prefs.PREFIX_CALL)) {
            return "Call " + value.substring(Prefs.PREFIX_CALL.length());
        }
        ComponentName cn = ComponentName.unflattenFromString(value);
        if (cn != null) {
            try {
                CharSequence lbl = ctx.getPackageManager()
                        .getApplicationLabel(ctx.getPackageManager().getApplicationInfo(cn.getPackageName(), 0));
                String s = lbl.toString();
                if ("Google".equals(s)) s = "Google Assistant";
                return s;
            } catch (Throwable ignored) {
                return cn.getPackageName();
            }
        }
        return value;
    }

    public static void placeCall(Context ctx, String number, boolean directCall) {
        if (number == null || number.trim().isEmpty()) return;
        Uri uri = Uri.fromParts("tel", number.trim(), null);
        boolean canCall = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE)
                == PackageManager.PERMISSION_GRANTED;
        try {
            Intent i = new Intent((directCall && canCall) ? Intent.ACTION_CALL : Intent.ACTION_DIAL, uri);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            try {
                Intent d = new Intent(Intent.ACTION_DIAL, uri);
                d.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(d);
            } catch (Throwable ignored) {
                Toast.makeText(ctx, "Could not place call", Toast.LENGTH_SHORT).show();
            }
        }
    }

    public static void launch(Context ctx, String target) {
        if (target == null || Prefs.ASSIST_NONE.equals(target)) return;

        if (target.startsWith(Prefs.PREFIX_APP)) {
            String pkg = target.substring(Prefs.PREFIX_APP.length());
            try {
                Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(launch);
                    return;
                }
            } catch (Throwable ignored) {}
            Toast.makeText(ctx, "Could not open " + pkg, Toast.LENGTH_SHORT).show();
            return;
        }

        if (target.startsWith(Prefs.PREFIX_CALL)) {
            placeCall(ctx, target.substring(Prefs.PREFIX_CALL.length()), Prefs.isSpeedDialDirectCall(ctx));
            return;
        }

        ComponentName cn = null;
        if (Prefs.ASSIST_DEFAULT.equals(target) || target.isEmpty()) {
            String sys = Settings.Secure.getString(ctx.getContentResolver(), "assistant");
            if (sys != null && !sys.isEmpty()) {
                cn = ComponentName.unflattenFromString(sys);
            }
        } else {
            cn = ComponentName.unflattenFromString(target);
        }

        try {
            if (cn != null) {
                Intent i = new Intent(Intent.ACTION_ASSIST);
                i.setComponent(cn);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                ctx.startActivity(i);
                return;
            }
            Intent fallback = new Intent(Intent.ACTION_ASSIST);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(fallback);
        } catch (Throwable firstErr) {
            if (cn != null) {
                try {
                    Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(cn.getPackageName());
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        ctx.startActivity(launch);
                        return;
                    }
                } catch (Throwable ignored) {}
            }
            try {
                Toast.makeText(ctx, "Could not launch target", Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {}
        }
    }
}
