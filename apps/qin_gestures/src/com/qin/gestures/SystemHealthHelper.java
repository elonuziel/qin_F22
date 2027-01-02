package com.qin.gestures;

import org.json.JSONObject;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Holds the latest on-demand system health snapshot returned by EdgeSwipeDaemon.
 * Never polls in the background — only queried when the user opens the System tab
 * or taps Refresh.
 */
public final class SystemHealthHelper {
    public static final String SHA_CONNECTIVITY_V2 = "c6524285";
    public static final String SHA_CONNECTIVITY_V1 = "c3cd52e0";
    public static final String SHA_CONNECTIVITY_STOCK = "adb3e23e";

    public static final String SHA_SERVICES_V2 = "e4bf0830";
    public static final String SHA_SERVICES_V1 = "a1e5a3a8";
    public static final String SHA_SERVICES_STOCK = "900706d4";

    public static final String SHA_SENSORS_V1 = "64baaaa8";
    public static final String SHA_SENSORS_STOCK = "7e0058fb";

    public static final String SHA_AUDIOPOLICY_V11 = "557e2762";
    public static final String SHA_AUDIOPOLICY_STOCK = "102b6901";

    public static final String MOD_BPF = "bpf_netmaps_fix";
    public static final String MOD_SERVICES = "power_lock_in_call";
    public static final String MOD_DOZE = "enable_doze";
    public static final String MOD_SENSORS = "hide_broken_sensors";
    public static final String MOD_DIALER = "los_dialer_messaging";
    public static final String MOD_WIFI_MAC_RAND = "wifi_mac_rand";

    public static final class Snapshot {
        public final boolean valid;
        public final String connectivitySha;
        public final String servicesSha;
        public final String sensorsSha;
        public final String audioPolicySha;
        public final boolean dozeOverlayHidden;
        public final boolean dozeDeepEnabled;
        public final boolean incall2Rows;
        public final boolean wifiMacRand;
        public final boolean alertSpeechMuted;
        public final boolean alertSpeechPersist;
        public final int powerButtonAction; // 0=lock, 1=home, -1=unknown
        public final int mobileDataAlwaysOn; // 0=off, 1=on, -1=unknown
        public final boolean gmsWhitelisted;
        public final boolean etarInstalled;
        public final boolean etarWhitelisted;
        public final Map<String, String> magiskModules; // id -> "on" | "off" | "missing"
        public final long checkedAtMs;

        public Snapshot(boolean valid, String connectivitySha, String servicesSha,
                        String sensorsSha, String audioPolicySha, boolean dozeOverlayHidden,
                        boolean dozeDeepEnabled, boolean incall2Rows, boolean wifiMacRand,
                        boolean alertSpeechMuted, boolean alertSpeechPersist,
                        int powerButtonAction, int mobileDataAlwaysOn, boolean gmsWhitelisted,
                        boolean etarInstalled, boolean etarWhitelisted,
                        Map<String, String> magiskModules, long checkedAtMs) {
            this.valid = valid;
            this.connectivitySha = connectivitySha;
            this.servicesSha = servicesSha;
            this.sensorsSha = sensorsSha;
            this.audioPolicySha = audioPolicySha;
            this.dozeOverlayHidden = dozeOverlayHidden;
            this.dozeDeepEnabled = dozeDeepEnabled;
            this.incall2Rows = incall2Rows;
            this.wifiMacRand = wifiMacRand;
            this.alertSpeechMuted = alertSpeechMuted;
            this.alertSpeechPersist = alertSpeechPersist;
            this.powerButtonAction = powerButtonAction;
            this.mobileDataAlwaysOn = mobileDataAlwaysOn;
            this.gmsWhitelisted = gmsWhitelisted;
            this.etarInstalled = etarInstalled;
            this.etarWhitelisted = etarWhitelisted;
            this.magiskModules = magiskModules != null
                    ? Collections.unmodifiableMap(magiskModules)
                    : Collections.emptyMap();
            this.checkedAtMs = checkedAtMs;
        }

        public String moduleState(String id) {
            String st = magiskModules.get(id);
            return st != null ? st : "missing";
        }
    }

    private static volatile Snapshot sSnapshot = new Snapshot(
            false, "", "", "", "", false, false, false, false, false, false, -1, -1, false, false, false,
            Collections.emptyMap(), 0L);

    private SystemHealthHelper() {}

    public static Snapshot getSnapshot() {
        return sSnapshot;
    }

    public static void onHealthJson(String json) {
        if (json == null || json.isEmpty()) return;
        try {
            JSONObject o = new JSONObject(json);
            Map<String, String> mods = new HashMap<>();
            JSONObject mo = o.optJSONObject("mods");
            if (mo != null) {
                Iterator<String> it = mo.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    mods.put(k, mo.optString(k, "missing"));
                }
            }
            sSnapshot = new Snapshot(
                    true,
                    o.optString("conn", ""),
                    o.optString("svc", ""),
                    o.optString("sens", ""),
                    o.optString("aud", ""),
                    o.optBoolean("dozeHidden", false),
                    o.optBoolean("dozeDeep", false),
                    o.optBoolean("incall2", false),
                    o.optBoolean("wifiMacRand", false),
                    o.optBoolean("cbSpeechMuted", false),
                    o.optBoolean("cbSpeechPersist", false),
                    o.optInt("pwrAct", -1),
                    o.optInt("mobOn", -1),
                    o.optBoolean("gmsWl", false),
                    o.optBoolean("etarInst", false),
                    o.optBoolean("etarWl", false),
                    mods,
                    System.currentTimeMillis()
            );
        } catch (Throwable ignored) {}
    }

    public static String describeConnectivity(String sha) {
        if (sha == null || sha.isEmpty()) return "Unknown";
        if (sha.startsWith(SHA_CONNECTIVITY_V2)) return "OK (v2.0 Step A+B)";
        if (sha.startsWith(SHA_CONNECTIVITY_V1)) return "Partial (v1.0 Step A only)";
        if (sha.startsWith(SHA_CONNECTIVITY_STOCK)) return "Stock (BPF EINVAL bug active)";
        return "Changed (" + shortSha(sha) + ")";
    }

    public static String describeServices(String sha) {
        if (sha == null || sha.isEmpty()) return "Unknown";
        if (sha.startsWith(SHA_SERVICES_V2)) return "OK (v2.0 Lock + sw481dp)";
        if (sha.startsWith(SHA_SERVICES_V1)) return "Partial (v1.0 Lock only)";
        if (sha.startsWith(SHA_SERVICES_STOCK)) return "Stock (unpatched)";
        return "Changed (" + shortSha(sha) + ")";
    }

    public static String describeSensors(String sha) {
        if (sha == null || sha.isEmpty()) return "Unknown";
        if (sha.startsWith(SHA_SENSORS_V1)) return "OK (v1.0, 11/11 sensors)";
        if (sha.startsWith(SHA_SENSORS_STOCK)) return "Stock (broken ApFusion exposed)";
        return "Changed (" + shortSha(sha) + ")";
    }

    public static String describeAudioPolicy(String sha) {
        if (sha == null || sha.isEmpty()) return "Unknown";
        if (sha.startsWith(SHA_AUDIOPOLICY_V11)) return "OK (v1.1 call rec + speaker)";
        if (sha.startsWith(SHA_AUDIOPOLICY_STOCK)) return "Stock (unpatched)";
        return "Changed (" + shortSha(sha) + ")";
    }

    private static String shortSha(String sha) {
        return sha.length() > 8 ? sha.substring(0, 8) : sha;
    }
}
