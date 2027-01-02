package com.qin.gestures.daemon;

import android.hardware.input.InputManagerGlobal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.InputEventReceiver;
import android.view.InputMonitor;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Root app_process helper that registers a real AOSP spy InputMonitor
 * ("[Gesture Monitor] edge-swipe") for:
 *  - Left/right side edge-back gestures (zero interference with taps/scrolls)
 *  - Bottom-left/bottom-right corner diagonal swipe -> Assistant
 * Also handles instant KeyEvent injection when QinGesturesService replays a
 * short press of the physical assistant key.
 */
public final class EdgeSwipeDaemon {
    private static final int PORT = 47621;
    private static final String TRUST_DB_PATH = "/data/data/com.android.launcher3/databases/trust_apps_db";
    private static final String CELL_STATS_PATH = "/data/adb/qin_cell_stats.state";
    private static final Pattern PKG_PATTERN = Pattern.compile("^[a-zA-Z0-9._]+$");
    private static final Pattern CYCLE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern TOP_ACT_PATTERN = Pattern.compile(
            "(?:topResumedActivity|mResumedActivity|ResumedActivity|mFocusedApp)=ActivityRecord\\{[^}]*\\bu0\\s+([a-zA-Z0-9._]+)/");

    private static volatile String sLastTrustSig = "";
    private static final Object sTrustLock = new Object();
    private static final Object sCellLock = new Object();
    private static int sHeartbeatTick = 0;

    private static final String[] MANAGED_MAGISK_MODULES = {
            "bpf_netmaps_fix",
            "power_lock_in_call",
            "enable_doze",
            "hide_broken_sensors",
            "los_dialer_messaging",
            "wifi_mac_rand"
    };

    private static boolean isManagedMagiskModule(String id) {
        if (id == null) return false;
        for (String m : MANAGED_MAGISK_MODULES) {
            if (m.equals(id)) return true;
        }
        return false;
    }

    private static volatile int sAppliedDensityDpi = 0;
    private static final Object sDensityLock = new Object();

    private static volatile boolean sEdgeEnabled = false;
    private static volatile int sEdgeLeftPx = 48;
    private static volatile int sEdgeRightPx = 48;
    private static volatile int sBottomExclPx = 64;
    private static volatile int sTopExclPx = 56;
    private static volatile int sThresholdPx = 72;
    private static volatile int sSlopPx = 16;
    private static volatile int sScreenW = 640;
    private static volatile int sScreenH = 960;
    private static volatile boolean sInteractive = true;
    private static volatile boolean sUnlocked = true;
    private static volatile int sNavMode = 2;

    private static volatile boolean sCornerEnabled = false;
    private static volatile boolean sCellPollEnabled = false;
    private static volatile int sCornerSizePx = 84;
    private static volatile int sCornerThresholdPx = 120;

    private static volatile BufferedWriter sWriter;
    private static final Object sWriteLock = new Object();
    private static InputManagerGlobal sImg;
    private static Method sInjectMethod;

    private EdgeSwipeDaemon() {}

    public static void main(String[] args) {
        System.out.println("EdgeSwipeDaemon v1.2 starting (uid=" + android.os.Process.myUid() + ")");
        if (Looper.myLooper() == null) {
            Looper.prepareMainLooper();
        }
        final Looper looper = Looper.myLooper();

        Thread ipc = new Thread(() -> ipcLoop("monitor"), "QinEdgeIPC");
        ipc.setDaemon(true);
        ipc.start();

        InputMonitor monitor;
        try {
            sImg = InputManagerGlobal.getInstance();
            try {
                sInjectMethod = sImg.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
            } catch (Throwable ignored) {}
            monitor = sImg.monitorGestureInput("edge-swipe", 0);
            System.out.println("EdgeSwipeDaemon: InputMonitor registered!");
        } catch (Throwable t) {
            System.err.println("EdgeSwipeDaemon: monitorGestureInput failed: " + t);
            t.printStackTrace(System.err);
            System.exit(2);
            return;
        }

        final InputMonitor activeMonitor = monitor;
        final EdgeReceiver receiver = new EdgeReceiver(activeMonitor, looper);

        final Handler h = new Handler(looper);
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                sendLine("PING");
                if (sInteractive && sUnlocked && sWriter != null) {
                    new Thread(() -> syncTrustDbIfChanged(false), "QinTrustWatch").start();
                }
                if (sCellPollEnabled && (++sHeartbeatTick % 12) == 0) {
                    new Thread(() -> updateAndSendCellStats(null, false), "QinCellTick").start();
                }
                h.postDelayed(this, 5000);
            }
        }, 5000);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { receiver.dispose(); } catch (Throwable ignored) {}
            try { activeMonitor.dispose(); } catch (Throwable ignored) {}
            if (sAppliedDensityDpi != 0) {
                applyDisplayDensity(0);
            }
        }));

        Looper.loop();
    }

    private static void ipcLoop(String mode) {
        while (true) {
            Socket sock = null;
            try {
                sock = new Socket();
                sock.setTcpNoDelay(true);
                sock.connect(new InetSocketAddress("127.0.0.1", PORT), 2000);
                BufferedWriter w = new BufferedWriter(
                        new OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8));
                BufferedReader r = new BufferedReader(
                        new InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8));
                synchronized (sWriteLock) {
                    sWriter = w;
                }
                sendLine("HELLO " + mode);
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.startsWith("CFG ")) {
                        parseConfigLine(line);
                    } else if (line.startsWith("KEY ")) {
                        handleInjectKey(line.substring(4).trim());
                    } else if (line.equals("TRUST_SYNC")) {
                        new Thread(() -> syncTrustDbIfChanged(true), "QinTrustSync").start();
                    } else if (line.equals("GET_TOP")) {
                        new Thread(EdgeSwipeDaemon::sendTopPackage, "QinTopCheck").start();
                    } else if (line.startsWith("DENSITY ")) {
                        final String dpiStr = line.substring(8).trim();
                        new Thread(() -> handleSetDensity(dpiStr), "QinDensitySet").start();
                    } else if (line.startsWith("CELL_QUERY")) {
                        final String reqCycle = line.length() > 10 ? line.substring(10).trim() : "";
                        new Thread(() -> updateAndSendCellStats(reqCycle, true), "QinCellQuery").start();
                    } else if (line.startsWith("CELL_POLL ")) {
                        sCellPollEnabled = "1".equals(line.substring(10).trim());
                    } else if (line.equals("HEALTH_QUERY")) {
                        new Thread(EdgeSwipeDaemon::sendHealthSnapshot, "QinHealthQuery").start();
                    } else if (line.startsWith("SET_POWER_ACTION ")) {
                        final String v = line.substring(17).trim();
                        if ("0".equals(v) || "1".equals(v)) {
                            new Thread(() -> {
                                runSilent(new String[]{
                                        "/system/bin/content", "insert",
                                        "--uri", "content://lineagesettings/system",
                                        "--bind", "name:s:key_power_button_action",
                                        "--bind", "value:i:" + v
                                });
                                sendHealthSnapshot();
                            }, "QinSetPwr").start();
                        }
                    } else if (line.startsWith("SET_MOBILE_ALWAYS_ON ")) {
                        final String v = line.substring(21).trim();
                        if ("0".equals(v) || "1".equals(v)) {
                            new Thread(() -> {
                                runSilent(new String[]{
                                        "/system/bin/settings", "put", "global", "mobile_data_always_on", v
                                });
                                sendHealthSnapshot();
                            }, "QinSetMob").start();
                        }
                    } else if (line.startsWith("DOZE_ALLOW_PKG ")) {
                        final String pkg = line.substring(15).trim();
                        if (!pkg.isEmpty() && PKG_PATTERN.matcher(pkg).matches()) {
                            new Thread(() -> {
                                runSilent(new String[]{
                                        "/system/bin/dumpsys", "deviceidle", "whitelist", "+" + pkg
                                });
                                sendHealthSnapshot();
                            }, "QinDozeWl").start();
                        }
                    } else if (line.startsWith("SET_ALERT_SPEECH_MUTE ")) {
                        final String v = line.substring(22).trim();
                        if ("0".equals(v) || "1".equals(v)) {
                            final boolean mute = "1".equals(v);
                            new Thread(() -> {
                                setAlertSpeechMute(mute);
                                sendHealthSnapshot();
                            }, "QinSetCbSpeech").start();
                        }
                    } else if (line.startsWith("SET_MAGISK_MODULE ")) {
                        final String[] parts = line.substring(18).trim().split("\\s+");
                        if (parts.length == 2 && isManagedMagiskModule(parts[0])
                                && ("0".equals(parts[1]) || "1".equals(parts[1]))) {
                            final String id = parts[0];
                            final boolean enable = "1".equals(parts[1]);
                            new Thread(() -> {
                                File modDir = new File("/data/adb/modules/" + id);
                                if (modDir.isDirectory()) {
                                    File dis = new File(modDir, "disable");
                                    try {
                                        if (enable) {
                                            if (dis.exists()) dis.delete();
                                        } else {
                                            if (!dis.exists()) dis.createNewFile();
                                        }
                                    } catch (Throwable ignored) {}
                                }
                                sendHealthSnapshot();
                            }, "QinSetMod").start();
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                synchronized (sWriteLock) {
                    sWriter = null;
                }
                if (sock != null) {
                    try { sock.close(); } catch (Throwable ignored) {}
                }
            }
            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
        }
    }

    private static void parseConfigLine(String line) {
        String[] p = line.split(" ");
        if (p.length < 13) return;
        try {
            sEdgeEnabled = "1".equals(p[1]);
            sEdgeLeftPx = Integer.parseInt(p[2]);
            sEdgeRightPx = Integer.parseInt(p[3]);
            sBottomExclPx = Integer.parseInt(p[4]);
            sTopExclPx = Integer.parseInt(p[5]);
            sThresholdPx = Integer.parseInt(p[6]);
            sSlopPx = Integer.parseInt(p[7]);
            sScreenW = Integer.parseInt(p[8]);
            sScreenH = Integer.parseInt(p[9]);
            sInteractive = "1".equals(p[10]);
            sUnlocked = "1".equals(p[11]);
            sNavMode = Integer.parseInt(p[12]);
            if (p.length >= 16) {
                sCornerEnabled = "1".equals(p[13]);
                sCornerSizePx = Integer.parseInt(p[14]);
                sCornerThresholdPx = Integer.parseInt(p[15]);
            }
        } catch (Throwable ignored) {}
    }

    private static void sendHealthSnapshot() {
        try {
            String connSha = sha256Prefix("/apex/com.android.tethering/javalib/service-connectivity.jar");
            String svcSha = sha256Prefix("/system/framework/services.jar");
            String sensSha = sha256Prefix("/vendor/lib64/hw/sensors.mt6768.so");
            String audSha = sha256Prefix("/system/lib64/libaudiopolicymanagerdefault.so");
            boolean dozeHidden = !new File("/system/product/overlay/TrebleDisableAutoPowerModes.apk").exists();

            String deepOut = runReadOutput(new String[]{"/system/bin/dumpsys", "deviceidle", "enabled", "deep"});
            boolean dozeDeep = deepOut.trim().equals("1") || deepOut.trim().equalsIgnoreCase("true");

            String ovOut = runReadOutput(new String[]{"/system/bin/cmd", "overlay", "list", "com.android.dialer"});
            boolean incall2 = ovOut.contains("[x]") && ovOut.contains("incall_2rows");

            String wifiOvOut = runReadOutput(new String[]{"/system/bin/cmd", "overlay", "list", "com.android.wifi.resources"});
            String wifiLookup = runReadOutput(new String[]{
                    "/system/bin/cmd", "overlay", "lookup",
                    "com.android.wifi.resources",
                    "com.android.wifi.resources:bool/config_wifi_connected_mac_randomization_supported"
            }).trim();
            boolean wifiMacRand = wifiOvOut.contains("[x]")
                    && wifiOvOut.contains("com.qin.wifi.macrand.overlay")
                    && "true".equalsIgnoreCase(wifiLookup);

            String cbShowLookup = runReadOutput(new String[]{
                    "/system/bin/cmd", "overlay", "lookup",
                    "com.android.cellbroadcastreceiver.module",
                    "com.android.cellbroadcastreceiver.module:bool/show_alert_speech_setting"
            }).trim();
            String cbDefLookup = runReadOutput(new String[]{
                    "/system/bin/cmd", "overlay", "lookup",
                    "com.android.cellbroadcastreceiver.module",
                    "com.android.cellbroadcastreceiver.module:bool/enable_alert_speech_default"
            }).trim();
            boolean cbSpeechMuted = "true".equalsIgnoreCase(cbShowLookup)
                    && "false".equalsIgnoreCase(cbDefLookup);
            boolean cbSpeechPersist = new File("/data/adb/service.d/disable_cb_alert_speech.sh").exists();

            org.json.JSONObject mods = new org.json.JSONObject();
            for (String id : MANAGED_MAGISK_MODULES) {
                File modDir = new File("/data/adb/modules/" + id);
                if (!modDir.isDirectory()) {
                    mods.put(id, "missing");
                } else if (new File(modDir, "disable").exists()) {
                    mods.put(id, "off");
                } else {
                    mods.put(id, "on");
                }
            }

            int pwrAct = -1;
            String pwrOut = runReadOutput(new String[]{
                    "/system/bin/content", "query",
                    "--uri", "content://lineagesettings/system",
                    "--where", "name='key_power_button_action'"
            });
            Matcher pm = Pattern.compile("value=(\\d+)").matcher(pwrOut);
            if (pm.find()) {
                pwrAct = Integer.parseInt(pm.group(1));
            }

            int mobOn = -1;
            String mobOut = runReadOutput(new String[]{
                    "/system/bin/settings", "get", "global", "mobile_data_always_on"
            }).trim();
            if ("0".equals(mobOut) || "1".equals(mobOut)) {
                mobOn = Integer.parseInt(mobOut);
            }

            String wlOut = runReadOutput(new String[]{"/system/bin/dumpsys", "deviceidle", "whitelist"});
            boolean gmsWl = wlOut.contains(",com.google.android.gms,");
            boolean etarWl = wlOut.contains(",ws.xsoh.etar,");

            String etarPath = runReadOutput(new String[]{"/system/bin/pm", "path", "ws.xsoh.etar"}).trim();
            boolean etarInst = etarPath.startsWith("package:");

            org.json.JSONObject obj = new org.json.JSONObject();
            obj.put("conn", connSha);
            obj.put("svc", svcSha);
            obj.put("sens", sensSha);
            obj.put("aud", audSha);
            obj.put("dozeHidden", dozeHidden);
            obj.put("dozeDeep", dozeDeep);
            obj.put("incall2", incall2);
            obj.put("wifiMacRand", wifiMacRand);
            obj.put("cbSpeechMuted", cbSpeechMuted);
            obj.put("cbSpeechPersist", cbSpeechPersist);
            obj.put("mods", mods);
            obj.put("pwrAct", pwrAct);
            obj.put("mobOn", mobOn);
            obj.put("gmsWl", gmsWl);
            obj.put("etarInst", etarInst);
            obj.put("etarWl", etarWl);
            sendLine("HEALTH " + obj.toString());
        } catch (Throwable ignored) {}
    }

    private static void setAlertSpeechMute(boolean mute) {
        final String pkg = "com.android.cellbroadcastreceiver.module";
        final String target = "CellBroadcastCustomization";
        final String scriptPath = "/data/adb/service.d/disable_cb_alert_speech.sh";
        if (mute) {
            runSilent(new String[]{
                    "/system/bin/cmd", "overlay", "fabricate",
                    "--target", pkg, "--target-name", target,
                    "--name", "cb_show_alert_speech_setting",
                    pkg + ":bool/show_alert_speech_setting", "0x12", "1"
            });
            runSilent(new String[]{
                    "/system/bin/cmd", "overlay", "fabricate",
                    "--target", pkg, "--target-name", target,
                    "--name", "cb_enable_alert_speech_default",
                    pkg + ":bool/enable_alert_speech_default", "0x12", "0"
            });
            runSilent(new String[]{"/system/bin/cmd", "overlay", "enable", "--user", "0", "com.android.shell:cb_show_alert_speech_setting"});
            runSilent(new String[]{"/system/bin/cmd", "overlay", "enable", "--user", "0", "com.android.shell:cb_enable_alert_speech_default"});
            String pref = "/data/user_de/0/" + pkg + "/shared_prefs/" + pkg + "_preferences.xml";
            runSilent(new String[]{"/system/bin/sed", "-i",
                    "s|<boolean name=\"enable_alert_speech\" value=\"true\" />|<boolean name=\"enable_alert_speech\" value=\"false\" />|",
                    pref});
            try {
                File f = new File(scriptPath);
                f.getParentFile().mkdirs();
                String script = "#!/system/bin/sh\n"
                        + "while [ \"$(getprop sys.boot_completed)\" != \"1\" ]; do\n"
                        + "    sleep 2\n"
                        + "done\n"
                        + "sleep 5\n"
                        + "PKG=\"" + pkg + "\"\n"
                        + "TARGET=\"" + target + "\"\n"
                        + "if ! cmd overlay list \"$PKG\" 2>/dev/null | grep -q \"cb_show_alert_speech_setting\"; then\n"
                        + "    cmd overlay fabricate --target \"$PKG\" --target-name \"$TARGET\" --name cb_show_alert_speech_setting \"$PKG:bool/show_alert_speech_setting\" 0x12 1\n"
                        + "fi\n"
                        + "if ! cmd overlay list \"$PKG\" 2>/dev/null | grep -q \"cb_enable_alert_speech_default\"; then\n"
                        + "    cmd overlay fabricate --target \"$PKG\" --target-name \"$TARGET\" --name cb_enable_alert_speech_default \"$PKG:bool/enable_alert_speech_default\" 0x12 0\n"
                        + "fi\n"
                        + "cmd overlay enable --user 0 com.android.shell:cb_show_alert_speech_setting\n"
                        + "cmd overlay enable --user 0 com.android.shell:cb_enable_alert_speech_default\n"
                        + "am force-stop \"$PKG\" 2>/dev/null || true\n";
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(f)) {
                    fos.write(script.getBytes(StandardCharsets.UTF_8));
                }
                runSilent(new String[]{"/system/bin/chmod", "755", scriptPath});
            } catch (Throwable ignored) {}
        } else {
            new File(scriptPath).delete();
            runSilent(new String[]{"/system/bin/cmd", "overlay", "disable", "--user", "0", "com.android.shell:cb_show_alert_speech_setting"});
            runSilent(new String[]{"/system/bin/cmd", "overlay", "disable", "--user", "0", "com.android.shell:cb_enable_alert_speech_default"});
        }
        runSilent(new String[]{"/system/bin/am", "force-stop", pkg});
    }

    private static String sha256Prefix(String path) {
        File f = new File(path);
        if (!f.exists()) return "";
        try (java.io.FileInputStream fis = new java.io.FileInputStream(f)) {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16384];
            int n;
            while ((n = fis.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8 && i < digest.length; i++) {
                sb.append(String.format(Locale.US, "%02x", digest[i] & 0xFF));
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void runSilent(String[] cmd) {
        Process p = null;
        try {
            p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.waitFor();
        } catch (Throwable ignored) {
        } finally {
            if (p != null) {
                try { p.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    private static String runReadOutput(String[] cmd) {
        Process p = null;
        StringBuilder sb = new StringBuilder();
        try {
            p = new ProcessBuilder(cmd).redirectErrorStream(false).start();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            p.waitFor();
        } catch (Throwable ignored) {
        } finally {
            if (p != null) {
                try { p.destroy(); } catch (Throwable ignored) {}
            }
        }
        return sb.toString();
    }

    private static void handleInjectKey(String codeStr) {
        try {
            int keyCode = Integer.parseInt(codeStr);
            if (keyCode <= 0 || keyCode == KeyEvent.KEYCODE_POWER) return;
            long now = SystemClock.uptimeMillis();
            if (sImg != null && sInjectMethod != null) {
                KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, 0,
                        -1, 0, 0, InputDevice.SOURCE_KEYBOARD);
                KeyEvent up = new KeyEvent(now, now + 10, KeyEvent.ACTION_UP, keyCode, 0, 0,
                        -1, 0, 0, InputDevice.SOURCE_KEYBOARD);
                sInjectMethod.invoke(sImg, down, 0);
                sInjectMethod.invoke(sImg, up, 0);
                return;
            }
            Runtime.getRuntime().exec(new String[]{"input", "keyevent", String.valueOf(keyCode)});
        } catch (Throwable ignored) {}
    }

    private static void updateAndSendCellStats(String requestedCycle, boolean sendReply) {
        synchronized (sCellLock) {
            try {
                long[] cur = readCellularDevBytes();
                long curRx = cur[0];
                long curTx = cur[1];
                long curBtime = readBootTimeSec();

                String savedCycle = "";
                long rxTotal = 0L, txTotal = 0L, savedBtime = 0L, lastRx = 0L, lastTx = 0L;
                boolean hasState = false;
                File f = new File(CELL_STATS_PATH);
                if (f.exists()) {
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(new java.io.FileInputStream(f), StandardCharsets.UTF_8))) {
                        String line = br.readLine();
                        if (line != null) {
                            String[] parts = line.trim().split("\\s+");
                            if (parts.length >= 6 && CYCLE_PATTERN.matcher(parts[0]).matches()) {
                                savedCycle = parts[0];
                                rxTotal = Math.max(0L, Long.parseLong(parts[1]));
                                txTotal = Math.max(0L, Long.parseLong(parts[2]));
                                savedBtime = Long.parseLong(parts[3]);
                                lastRx = Math.max(0L, Long.parseLong(parts[4]));
                                lastTx = Math.max(0L, Long.parseLong(parts[5]));
                                hasState = true;
                            }
                        }
                    } catch (Throwable ignored) {}
                }

                String cycle = (requestedCycle != null && CYCLE_PATTERN.matcher(requestedCycle).matches())
                        ? requestedCycle
                        : (hasState ? savedCycle : defaultCycleStartDate(2));

                boolean changed = false;
                if (!hasState) {
                    // Seed with current boot's metered cellular traffic so first run isn't 0
                    rxTotal = curRx;
                    txTotal = curTx;
                    savedBtime = curBtime;
                    lastRx = curRx;
                    lastTx = curTx;
                    savedCycle = cycle;
                    changed = true;
                } else if (!cycle.equals(savedCycle)) {
                    // New billing cycle: start fresh from current baseline
                    rxTotal = 0L;
                    txTotal = 0L;
                    savedBtime = curBtime;
                    lastRx = curRx;
                    lastTx = curTx;
                    savedCycle = cycle;
                    changed = true;
                } else if (curBtime > 0L && curBtime != savedBtime) {
                    // Rebooted since last sample: add entire new-boot counter
                    rxTotal += curRx;
                    txTotal += curTx;
                    savedBtime = curBtime;
                    lastRx = curRx;
                    lastTx = curTx;
                    changed = true;
                } else {
                    long drx = (curRx >= lastRx) ? (curRx - lastRx) : curRx;
                    long dtx = (curTx >= lastTx) ? (curTx - lastTx) : curTx;
                    if (drx > 0L || dtx > 0L) {
                        rxTotal += drx;
                        txTotal += dtx;
                        lastRx = curRx;
                        lastTx = curTx;
                        changed = true;
                    }
                }

                if (changed) {
                    File tmp = new File(CELL_STATS_PATH + ".tmp");
                    String out = savedCycle + " " + rxTotal + " " + txTotal + " "
                            + savedBtime + " " + lastRx + " " + lastTx + "\n";
                    try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp)) {
                        fos.write(out.getBytes(StandardCharsets.UTF_8));
                    }
                    tmp.renameTo(f);
                }

                if (sendReply) {
                    sendLine("CELL " + savedCycle + " " + rxTotal + " " + txTotal);
                }
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Sums RX/TX bytes across metered MediaTek cellular interfaces from /proc/net/dev.
     * Excludes ccmni1 (IMS/VoLTE, unmetered) and ccmni-lan.
     */
    private static long[] readCellularDevBytes() {
        long rx = 0L, tx = 0L;
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new java.io.FileInputStream("/proc/net/dev"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String iface = line.substring(0, colon).trim();
                if (!iface.startsWith("ccmni") || "ccmni-lan".equals(iface) || "ccmni1".equals(iface)) {
                    continue;
                }
                String[] cols = line.substring(colon + 1).trim().split("\\s+");
                if (cols.length >= 9) {
                    rx += Math.max(0L, Long.parseLong(cols[0]));
                    tx += Math.max(0L, Long.parseLong(cols[8]));
                }
            }
        } catch (Throwable ignored) {}
        return new long[]{rx, tx};
    }

    private static long readBootTimeSec() {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new java.io.FileInputStream("/proc/stat"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("btime ")) {
                    return Long.parseLong(line.substring(6).trim());
                }
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static String defaultCycleStartDate(int resetDay) {
        java.util.Calendar now = java.util.Calendar.getInstance();
        java.util.Calendar start = java.util.Calendar.getInstance();
        if (now.get(java.util.Calendar.DAY_OF_MONTH) < resetDay) {
            start.add(java.util.Calendar.MONTH, -1);
        }
        start.set(java.util.Calendar.DAY_OF_MONTH, resetDay);
        return String.format(Locale.US, "%04d-%02d-%02d",
                start.get(java.util.Calendar.YEAR),
                start.get(java.util.Calendar.MONTH) + 1,
                start.get(java.util.Calendar.DAY_OF_MONTH));
    }

    private static void syncTrustDbIfChanged(boolean force) {
        synchronized (sTrustLock) {
            File db = new File(TRUST_DB_PATH);
            File wal = new File(TRUST_DB_PATH + "-wal");
            File jrn = new File(TRUST_DB_PATH + "-journal");
            String sig = db.exists() + ":" + db.lastModified() + ":" + db.length()
                    + "|" + wal.exists() + ":" + wal.lastModified() + ":" + wal.length()
                    + "|" + jrn.exists() + ":" + jrn.lastModified() + ":" + jrn.length();
            if (!force && sig.equals(sLastTrustSig)) {
                return;
            }
            if (!db.exists()) {
                return;
            }
            List<String> pkgs = queryProtectedPackagesFromDb();
            if (pkgs == null) {
                return;
            }
            sLastTrustSig = sig;
            StringBuilder sb = new StringBuilder("TRUST ");
            for (int i = 0; i < pkgs.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append(pkgs.get(i));
            }
            sendLine(sb.toString());
        }
    }

    private static List<String> queryProtectedPackagesFromDb() {
        Process p = null;
        try {
            p = new ProcessBuilder(
                    "/system/bin/sqlite3", "-readonly", TRUST_DB_PATH,
                    "SELECT pkgname FROM trust_apps WHERE protected=1;")
                    .redirectErrorStream(false)
                    .start();
            List<String> out = new ArrayList<>();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String pkg = line.trim();
                    if (!pkg.isEmpty() && PKG_PATTERN.matcher(pkg).matches()) {
                        out.add(pkg);
                    }
                }
            }
            int rc = p.waitFor();
            return rc == 0 ? out : null;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (p != null) {
                try { p.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void sendTopPackage() {
        Process p = null;
        try {
            p = new ProcessBuilder("dumpsys", "activity", "activities")
                    .redirectErrorStream(false)
                    .start();
            String found = "";
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    Matcher m = TOP_ACT_PATTERN.matcher(line);
                    if (m.find()) {
                        found = m.group(1);
                        if (line.contains("topResumedActivity") || line.contains("mResumedActivity")) {
                            break;
                        }
                    }
                }
            }
            p.waitFor();
            if (!found.isEmpty()) {
                sendLine("TOP " + found);
            }
        } catch (Throwable ignored) {
        } finally {
            if (p != null) {
                try { p.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void handleSetDensity(String dpiStr) {
        try {
            int dpi = Integer.parseInt(dpiStr);
            if (dpi != 0 && (dpi < 180 || dpi > 320)) return;
            if (dpi == 320) dpi = 0;
            applyDisplayDensity(dpi);
        } catch (Throwable ignored) {}
    }

    private static void applyDisplayDensity(int dpi) {
        synchronized (sDensityLock) {
            if (dpi == sAppliedDensityDpi) return;
            Process p = null;
            try {
                String[] cmd = (dpi == 0)
                        ? new String[]{"/system/bin/wm", "density", "reset"}
                        : new String[]{"/system/bin/wm", "density", String.valueOf(dpi)};
                p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                int rc = p.waitFor();
                if (rc == 0) {
                    sAppliedDensityDpi = dpi;
                }
            } catch (Throwable ignored) {
            } finally {
                if (p != null) {
                    try { p.destroy(); } catch (Throwable ignored) {}
                }
            }
        }
    }

    static void sendLine(String msg) {
        synchronized (sWriteLock) {
            BufferedWriter w = sWriter;
            if (w == null) return;
            try {
                w.write(msg);
                w.write('\n');
                w.flush();
            } catch (Throwable t) {
                sWriter = null;
            }
        }
    }

    private static final class EdgeReceiver extends InputEventReceiver {
        private static final int MODE_NONE = 0;
        private static final int MODE_EDGE_BACK = 1;
        private static final int MODE_CORNER_ASSIST = 2;

        private final InputMonitor mMonitor;
        private int mMode = MODE_NONE;
        private boolean mTracking = false;
        private boolean mPilfered = false;
        private boolean mLeft = true;
        private int mPointerId = -1;
        private float mStartX = 0f;
        private float mStartY = 0f;
        private boolean mLastTriggered = false;

        EdgeReceiver(InputMonitor monitor, Looper looper) {
            super(monitor.getInputChannel(), looper);
            mMonitor = monitor;
        }

        @Override
        public void onInputEvent(InputEvent event) {
            boolean handled = false;
            try {
                if (event instanceof MotionEvent) {
                    handled = handleMotion((MotionEvent) event);
                }
            } catch (Throwable ignored) {
            } finally {
                finishInputEvent(event, handled);
            }
        }

        private boolean handleMotion(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                reset();
                if (!sInteractive || !sUnlocked || sNavMode != 2 || sWriter == null) {
                    return false;
                }
                float x = ev.getRawX();
                float y = ev.getRawY();

                // Check bottom-left / bottom-right corner assist zone first
                if (sCornerEnabled && y >= sScreenH - sCornerSizePx) {
                    boolean cornerL = (x <= sCornerSizePx);
                    boolean cornerR = (x >= sScreenW - sCornerSizePx);
                    if (cornerL || cornerR) {
                        mTracking = true;
                        mMode = MODE_CORNER_ASSIST;
                        mLeft = cornerL;
                        mPointerId = ev.getPointerId(0);
                        mStartX = x;
                        mStartY = y;
                        return false;
                    }
                }

                // Side edge-back zone
                if (sEdgeEnabled && y >= sTopExclPx && y <= sScreenH - sBottomExclPx) {
                    boolean inLeft = (sEdgeLeftPx > 0 && x <= sEdgeLeftPx);
                    boolean inRight = (sEdgeRightPx > 0 && x >= sScreenW - sEdgeRightPx);
                    if (inLeft || inRight) {
                        mTracking = true;
                        mMode = MODE_EDGE_BACK;
                        mLeft = inLeft;
                        mPointerId = ev.getPointerId(0);
                        mStartX = x;
                        mStartY = y;
                        return false;
                    }
                }
                return false;
            }

            if (!mTracking) return false;

            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                if (mPilfered) {
                    sendLine(mMode == MODE_CORNER_ASSIST ? "AX" : "X");
                }
                reset();
                return false;
            }

            if (action == MotionEvent.ACTION_MOVE) {
                int idx = ev.findPointerIndex(mPointerId);
                if (idx < 0) return false;
                float x = ev.getRawX(idx);
                float y = ev.getRawY(idx);
                float dxInward = mLeft ? (x - mStartX) : (mStartX - x);
                float dyAbs = Math.abs(y - mStartY);
                float dyUp = mStartY - y;

                if (mMode == MODE_CORNER_ASSIST) {
                    float dist = (float) Math.hypot(dxInward, dyUp);
                    if (!mPilfered) {
                        if (dxInward > sSlopPx * 0.45f && dyUp > sSlopPx * 0.45f && dist > sSlopPx * 0.85f) {
                            // Forgiving diagonal angle (~14..76 deg) so real thumb swipes win over Launcher3 swipe-up
                            if (dyUp >= dxInward * 0.25f && dxInward >= dyUp * 0.25f) {
                                mPilfered = true;
                                try { mMonitor.pilferPointers(); } catch (Throwable ignored) {}
                                sendLine("AD " + (mLeft ? "L" : "R"));
                            } else {
                                reset();
                                return false;
                            }
                        } else if (dyUp > sSlopPx * 2.5f && dxInward < sSlopPx * 0.45f) {
                            // Straight vertical swipe-up -> leave to Launcher3
                            reset();
                            return false;
                        } else if (dxInward < -sSlopPx || dyUp < -sSlopPx) {
                            reset();
                            return false;
                        }
                    }
                    if (mPilfered) {
                        float progress = Math.max(0f, dist / Math.max(1f, sCornerThresholdPx));
                        boolean triggered = dist >= sCornerThresholdPx;
                        mLastTriggered = triggered;
                        sendLine("AM " + String.format(Locale.US, "%.3f", progress)
                                + " " + (triggered ? "1" : "0"));
                        return true;
                    }
                    return false;
                }

                // MODE_EDGE_BACK
                if (!mPilfered) {
                    if (dxInward > sSlopPx && dxInward > dyAbs * 1.25f) {
                        mPilfered = true;
                        try { mMonitor.pilferPointers(); } catch (Throwable ignored) {}
                        sendLine("D " + (mLeft ? "L " : "R ") + Math.round(mStartY));
                    } else if (dyAbs > sSlopPx && dyAbs >= dxInward * 1.15f) {
                        reset();
                        return false;
                    } else if (dxInward < -sSlopPx) {
                        reset();
                        return false;
                    }
                }
                if (mPilfered) {
                    float progress = Math.max(0f, dxInward / Math.max(1f, sThresholdPx));
                    boolean triggered = dxInward >= sThresholdPx;
                    mLastTriggered = triggered;
                    sendLine("M " + String.format(Locale.US, "%.3f", progress)
                            + " " + (triggered ? "1" : "0"));
                    return true;
                }
                return false;
            }

            if (action == MotionEvent.ACTION_UP) {
                if (mPilfered) {
                    if (mMode == MODE_CORNER_ASSIST) {
                        sendLine(mLastTriggered ? "AC" : "AX");
                    } else {
                        sendLine(mLastTriggered ? "C" : "X");
                    }
                    reset();
                    return true;
                }
                reset();
                return false;
            }

            if (action == MotionEvent.ACTION_CANCEL) {
                if (mPilfered) {
                    sendLine(mMode == MODE_CORNER_ASSIST ? "AX" : "X");
                }
                reset();
                return false;
            }
            return false;
        }

        private void reset() {
            mTracking = false;
            mMode = MODE_NONE;
            mPilfered = false;
            mPointerId = -1;
            mLastTriggered = false;
        }
    }
}
