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
    private static final Pattern PKG_PATTERN = Pattern.compile("^[a-zA-Z0-9._]+$");
    private static final Pattern TOP_ACT_PATTERN = Pattern.compile(
            "(?:topResumedActivity|mResumedActivity|ResumedActivity|mFocusedApp)=ActivityRecord\\{[^}]*\\bu0\\s+([a-zA-Z0-9._]+)/");

    private static volatile String sLastTrustSig = "";
    private static final Object sTrustLock = new Object();

    private static volatile int sAppliedDensityDpi = 0;
    private static final Object sDensityLock = new Object();

    private static volatile boolean sEdgeEnabled = true;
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

    private static volatile boolean sCornerEnabled = true;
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
