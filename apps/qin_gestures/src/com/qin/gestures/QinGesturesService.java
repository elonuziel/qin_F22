package com.qin.gestures;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.Display;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;

public final class QinGesturesService extends AccessibilityService {
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private RotationButtonController mRotationController;
    private AppLockController mAppLockController;
    private EdgeBackOverlay mEdgeOverlay;
    private CornerAssistOverlay mCornerOverlay;
    private EdgeBackFallbackStrips mFallbackStrips;
    private PowerManager mPm;
    private KeyguardManager mKm;
    private WindowManager mWm;
    private DisplayManager mDm;
    private ConnectivityManager mCm;
    private ContentResolver mCr;
    private boolean mWifiCallbackRegistered = false;
    private boolean mRotateStarted = false;
    private final Runnable mWifiQuotaSyncRunnable = () -> {
        if (ToolkitModules.isEnabled(this, ToolkitModules.DATA_QUOTA)) {
            DataQuotaManager.syncNow(this, false, null);
        }
    };
    private final ConnectivityManager.NetworkCallback mWifiCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(Network network) {
            mHandler.removeCallbacks(mWifiQuotaSyncRunnable);
            mHandler.postDelayed(mWifiQuotaSyncRunnable, 3000L);
        }
    };

    private volatile boolean mServerRunning = false;
    private ServerSocket mServerSocket;
    private volatile BufferedWriter mDaemonWriter;
    private final Object mWriterLock = new Object();

    // Foreground package tracking for Speed Dial scope & Per-App Auto Zoom-Out
    private String mHomePackage = "com.android.launcher3";
    private String mForegroundPackage = "";
    private final Set<String> mAutoZoomPackages = new LinkedHashSet<>();
    private int mAppliedAutoZoomDpi = 0;
    private final Runnable mResetAutoZoomRunnable = () -> setAutoZoomDpi(0);

    // Hardware key long-press state
    private boolean mKeyHeld = false;
    private boolean mKeyLongPressFired = false;
    private int mHeldKeyCode = 0;
    private String mHeldTarget = null;
    private boolean mHeldIsSpeedDial = false;
    private int mBypassKeyCode = 0;
    private long mBypassUntilMs = 0L;

    private final Runnable mKeyLongPressRunnable = () -> {
        if (!mKeyHeld) return;
        mKeyLongPressFired = true;
        if (Prefs.isEdgeHaptics(QinGesturesService.this)) {
            pulseHaptic(22);
        }
        String target = mHeldTarget;
        boolean isSpeedDial = mHeldIsSpeedDial;
        if (target != null) {
            if (isSpeedDial) {
                AssistantHelper.placeCall(QinGesturesService.this, target,
                        Prefs.isSpeedDialDirectCall(QinGesturesService.this));
            } else {
                launchTarget(target);
            }
        }
    };

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String action = intent.getAction();
            if (Prefs.ACTION_PREVIEW_ROTATE.equals(action)) {
                if (mRotationController != null) mRotationController.preview();
            } else if (Prefs.ACTION_CONFIG_CHANGED.equals(action)) {
                applyModuleRuntimeState();
                if (mRotationController != null && mRotateStarted) mRotationController.onConfigChanged();
                if (mAppLockController != null) mAppLockController.onConfigChanged();
                reloadAutoZoomPackages();
                if (ToolkitModules.isEnabled(QinGesturesService.this, ToolkitModules.AUTO_ZOOM)) {
                    updateAutoZoomForPackage(mForegroundPackage, true);
                } else if (mAppliedAutoZoomDpi != 0) {
                    mHandler.removeCallbacks(mResetAutoZoomRunnable);
                    setAutoZoomDpi(0);
                }
                pushConfigAndFallback();
                if (ToolkitModules.isEnabled(QinGesturesService.this, ToolkitModules.APP_LOCK)
                        && Prefs.isAppLockSyncLauncher3(QinGesturesService.this)) {
                    sendDaemonLine("TRUST_SYNC");
                }
            } else if (Prefs.ACTION_LAUNCH_CORNER_ASSIST.equals(action)) {
                launchTarget(Prefs.getCornerAssistant(QinGesturesService.this));
            } else if (Prefs.ACTION_LAUNCH_KEY_ASSIST.equals(action)) {
                launchTarget(Prefs.getKeyAssistant(QinGesturesService.this));
            } else if (Prefs.ACTION_DETECT_KEY.equals(action)) {
                Prefs.detectingKey = true;
            } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                if (mAppLockController != null) mAppLockController.onScreenOff();
                mHandler.removeCallbacks(mResetAutoZoomRunnable);
                if (mAppliedAutoZoomDpi != 0) {
                    setAutoZoomDpi(0);
                }
                updateEnvironment();
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                updateEnvironment();
                if (ToolkitModules.isEnabled(QinGesturesService.this, ToolkitModules.APP_LOCK)
                        && Prefs.isAppLockSyncLauncher3(QinGesturesService.this)) {
                    sendDaemonLine("TRUST_SYNC");
                }
            } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                updateEnvironment();
                if (ToolkitModules.isEnabled(QinGesturesService.this, ToolkitModules.APP_LOCK)) {
                    if (mAppLockController != null) mAppLockController.onUserPresent();
                    if (Prefs.isAppLockSyncLauncher3(QinGesturesService.this)) {
                        sendDaemonLine("TRUST_SYNC");
                    }
                    sendDaemonLine("GET_TOP");
                } else if (ToolkitModules.isEnabled(QinGesturesService.this, ToolkitModules.AUTO_ZOOM)) {
                    sendDaemonLine("GET_TOP");
                }
                if (ToolkitModules.isEnabled(QinGesturesService.this, ToolkitModules.DATA_QUOTA)
                        && DataQuotaManager.isOnWifi(QinGesturesService.this)) {
                    DataQuotaManager.syncNow(QinGesturesService.this, false, null);
                }
            }
        }
    };

    private final BroadcastReceiver mInternalReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String action = intent.getAction();
            if (Prefs.ACTION_APPLOCK_UI_READY.equals(action) && mAppLockController != null) {
                mAppLockController.onUiReady(intent.getStringExtra(Prefs.EXTRA_PACKAGE));
            } else if (Prefs.ACTION_APPLOCK_RESULT.equals(action) && mAppLockController != null) {
                String pkg = intent.getStringExtra(Prefs.EXTRA_PACKAGE);
                boolean unlocked = intent.getBooleanExtra(Prefs.EXTRA_UNLOCKED, false);
                boolean goHome = intent.getBooleanExtra(Prefs.EXTRA_GO_HOME, false);
                mAppLockController.onAuthResult(pkg, unlocked, goHome);
            } else if (Prefs.ACTION_HEALTH_QUERY.equals(action)) {
                sendDaemonLine("HEALTH_QUERY");
            } else if (Prefs.ACTION_SET_POWER_ACTION.equals(action)) {
                int v = intent.getIntExtra(Prefs.EXTRA_VALUE_INT, -1);
                if (v == 0 || v == 1) sendDaemonLine("SET_POWER_ACTION " + v);
            } else if (Prefs.ACTION_SET_MOBILE_ALWAYS_ON.equals(action)) {
                int v = intent.getIntExtra(Prefs.EXTRA_VALUE_INT, -1);
                if (v == 0 || v == 1) sendDaemonLine("SET_MOBILE_ALWAYS_ON " + v);
            } else if (Prefs.ACTION_DOZE_ALLOW_PKG.equals(action)) {
                String pkg = intent.getStringExtra(Prefs.EXTRA_PACKAGE);
                if (pkg != null && !pkg.trim().isEmpty()) {
                    sendDaemonLine("DOZE_ALLOW_PKG " + pkg.trim());
                }
            } else if (Prefs.ACTION_SET_MAGISK_MODULE.equals(action)) {
                String id = intent.getStringExtra(Prefs.EXTRA_MODULE_ID);
                boolean en = intent.getBooleanExtra(Prefs.EXTRA_ENABLED_BOOL, false);
                if (id != null && !id.trim().isEmpty()) {
                    sendDaemonLine("SET_MAGISK_MODULE " + id.trim() + " " + (en ? "1" : "0"));
                }
            } else if (Prefs.ACTION_SET_ALERT_SPEECH_MUTE.equals(action)) {
                boolean mute = intent.getBooleanExtra(Prefs.EXTRA_ENABLED_BOOL, false);
                sendDaemonLine("SET_ALERT_SPEECH_MUTE " + (mute ? "1" : "0"));
            }
        }
    };

    private final ContentObserver mSecureObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            pushConfigAndFallback();
        }
    };

    private final DisplayManager.DisplayListener mDisplayListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int displayId) {}
        @Override public void onDisplayRemoved(int displayId) {}
        @Override public void onDisplayChanged(int displayId) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                pushConfigAndFallback();
            }
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        Prefs.serviceRunning = true;

        mPm = getSystemService(PowerManager.class);
        mKm = getSystemService(KeyguardManager.class);
        mWm = getSystemService(WindowManager.class);
        mDm = getSystemService(DisplayManager.class);
        mCr = getContentResolver();

        resolveHomePackage();
        reloadAutoZoomPackages();

        mRotationController = new RotationButtonController(this);
        mAppLockController = new AppLockController(this);

        mEdgeOverlay = new EdgeBackOverlay(this);
        mCornerOverlay = new CornerAssistOverlay(this);
        mFallbackStrips = new EdgeBackFallbackStrips(this, mEdgeOverlay);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Prefs.ACTION_PREVIEW_ROTATE);
        f.addAction(Prefs.ACTION_CONFIG_CHANGED);
        f.addAction(Prefs.ACTION_LAUNCH_CORNER_ASSIST);
        f.addAction(Prefs.ACTION_LAUNCH_KEY_ASSIST);
        f.addAction(Prefs.ACTION_DETECT_KEY);
        registerReceiver(mReceiver, f, Context.RECEIVER_EXPORTED);

        IntentFilter internalFilter = new IntentFilter();
        internalFilter.addAction(Prefs.ACTION_APPLOCK_RESULT);
        internalFilter.addAction(Prefs.ACTION_APPLOCK_UI_READY);
        internalFilter.addAction(Prefs.ACTION_HEALTH_QUERY);
        internalFilter.addAction(Prefs.ACTION_SET_POWER_ACTION);
        internalFilter.addAction(Prefs.ACTION_SET_MOBILE_ALWAYS_ON);
        internalFilter.addAction(Prefs.ACTION_DOZE_ALLOW_PKG);
        internalFilter.addAction(Prefs.ACTION_SET_MAGISK_MODULE);
        internalFilter.addAction(Prefs.ACTION_SET_ALERT_SPEECH_MUTE);
        registerReceiver(mInternalReceiver, internalFilter, Context.RECEIVER_NOT_EXPORTED);

        mCr.registerContentObserver(Settings.Secure.getUriFor("navigation_mode"), false, mSecureObserver);
        mCr.registerContentObserver(Settings.Secure.getUriFor("back_gesture_inset_scale_left"), false, mSecureObserver);
        mCr.registerContentObserver(Settings.Secure.getUriFor("back_gesture_inset_scale_right"), false, mSecureObserver);
        mDm.registerDisplayListener(mDisplayListener, mHandler);

        mCm = getSystemService(ConnectivityManager.class);
        startLoopbackServer();
        DataQuotaManager.setCellQueryRequester(cycle -> sendDaemonLine("CELL_QUERY " + cycle));
        applyModuleRuntimeState();
        updateEnvironment();
        if (ToolkitModules.isEnabled(this, ToolkitModules.DATA_QUOTA)
                && DataQuotaManager.isOnWifi(this)) {
            mHandler.postDelayed(mWifiQuotaSyncRunnable, 3000L);
        }
    }

    private void applyModuleRuntimeState() {
        // 1. Tilt-to-rotate sensor
        boolean rotOn = ToolkitModules.isEnabled(this, ToolkitModules.ROTATE);
        if (mRotationController != null) {
            if (rotOn && !mRotateStarted) {
                mRotationController.start();
                mRotateStarted = true;
            } else if (!rotOn && mRotateStarted) {
                mRotationController.stop();
                mRotateStarted = false;
            }
        }

        // 2. WE826 Data Quota Wi-Fi callback + daemon cell poll
        boolean quotaOn = ToolkitModules.isEnabled(this, ToolkitModules.DATA_QUOTA);
        if (mCm != null) {
            if (quotaOn && !mWifiCallbackRegistered) {
                try {
                    NetworkRequest req = new NetworkRequest.Builder()
                            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                            .build();
                    mCm.registerNetworkCallback(req, mWifiCallback);
                    mWifiCallbackRegistered = true;
                } catch (Throwable ignored) {}
            } else if (!quotaOn && mWifiCallbackRegistered) {
                mHandler.removeCallbacks(mWifiQuotaSyncRunnable);
                try { mCm.unregisterNetworkCallback(mWifiCallback); } catch (Throwable ignored) {}
                mWifiCallbackRegistered = false;
            }
        }
        sendDaemonLine("CELL_POLL " + (quotaOn ? 1 : 0));

        // 3. Auto-zoom density safety reset when disabled
        if (!ToolkitModules.isEnabled(this, ToolkitModules.AUTO_ZOOM) && mAppliedAutoZoomDpi != 0) {
            mHandler.removeCallbacks(mResetAutoZoomRunnable);
            setAutoZoomDpi(0);
        }

        // 4. Key interception cleanup if both key modules are off
        if (!ToolkitModules.isEnabled(this, ToolkitModules.KEY_BINDINGS)
                && !ToolkitModules.isEnabled(this, ToolkitModules.SPEED_DIAL)) {
            cancelHeldKey();
        }
    }

    private void resolveHomePackage() {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = getPackageManager().resolveActivity(home, 0);
            if (ri != null && ri.activityInfo != null) {
                mHomePackage = ri.activityInfo.packageName;
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkgCs = event.getPackageName();
        if (pkgCs == null) return;
        String pkg = pkgCs.toString();
        if (pkg.isEmpty()
                || "android".equals(pkg)
                || getPackageName().equals(pkg)
                || "com.android.systemui".equals(pkg)
                || pkg.contains("inputmethod")
                || pkg.contains("tt9")) {
            return;
        }
        mForegroundPackage = pkg;
        if (mAppLockController != null && ToolkitModules.isEnabled(this, ToolkitModules.APP_LOCK)) {
            mAppLockController.onForegroundPackage(pkg);
        }
        if (ToolkitModules.isEnabled(this, ToolkitModules.AUTO_ZOOM)) {
            updateAutoZoomForPackage(pkg, false);
        }
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        int action = event.getAction();

        // Never intercept Power or Volume keys
        if (keyCode == KeyEvent.KEYCODE_POWER
                || keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return false;
        }

        // One-shot "Detect key" mode from MainActivity
        if (Prefs.detectingKey) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                Prefs.detectingKey = false;
                Intent done = new Intent(Prefs.ACTION_KEY_DETECTED);
                done.putExtra(Prefs.EXTRA_KEY_CODE, keyCode);
                done.setPackage(getPackageName());
                sendBroadcast(done);
            }
            return true;
        }

        // Ignore synthetic key event we just replayed for a short press
        if (keyCode == mBypassKeyCode && SystemClock.uptimeMillis() < mBypassUntilMs) {
            return false;
        }

        // Handle release of currently held key first so it always finishes cleanly
        if (action == KeyEvent.ACTION_UP && mKeyHeld && keyCode == mHeldKeyCode) {
            mHandler.removeCallbacks(mKeyLongPressRunnable);
            boolean wasFired = mKeyLongPressFired;
            int replayCode = mHeldKeyCode;
            cancelHeldKey();
            if (!wasFired && !event.isCanceled() && replayCode != 0) {
                replayShortPress(replayCode);
            }
            return true;
        }
        if (action == KeyEvent.ACTION_DOWN && mKeyHeld && keyCode == mHeldKeyCode) {
            return true; // swallow repeats
        }

        boolean interactive = (mPm == null) || mPm.isInteractive();
        boolean locked = (mKm != null) && mKm.isKeyguardLocked();
        if (!interactive || locked) {
            cancelHeldKey();
            return false;
        }

        // 1. Check custom multi-key long-press bindings
        String matchedTarget = null;
        boolean matchedSpeedDial = false;

        if (ToolkitModules.isEnabled(this, ToolkitModules.KEY_BINDINGS)
                && Prefs.isAssistKeyEnabled(this)) {
            Prefs.KeyBinding b = Prefs.findBindingForKey(this, keyCode);
            if (b != null) {
                matchedTarget = b.target;
            }
        }

        // 2. Check number-key speed dial if no explicit key binding matched
        if (matchedTarget == null
                && ToolkitModules.isEnabled(this, ToolkitModules.SPEED_DIAL)
                && Prefs.isSpeedDialEnabled(this)) {
            int digit = Prefs.keyCodeToDigit(keyCode);
            if (digit >= 0 && isSpeedDialAllowedNow()) {
                Prefs.SpeedDialEntry sd = Prefs.getSpeedDials(this).get(digit);
                if (sd != null) {
                    matchedTarget = sd.number;
                    matchedSpeedDial = true;
                }
            }
        }

        if (matchedTarget == null) return false;

        if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            mKeyHeld = true;
            mKeyLongPressFired = false;
            mHeldKeyCode = keyCode;
            mHeldTarget = matchedTarget;
            mHeldIsSpeedDial = matchedSpeedDial;
            mHandler.removeCallbacks(mKeyLongPressRunnable);
            mHandler.postDelayed(mKeyLongPressRunnable, Prefs.getAssistKeyHoldMs(this));
            return true;
        }
        return false;
    }

    private boolean isSpeedDialAllowedNow() {
        String fg = mForegroundPackage;
        if (Prefs.isSpeedDialHomeOnly(this)) {
            return fg.equals(mHomePackage);
        }
        // Everywhere except dialer/contacts so we don't hijack dialing
        if (fg.equals("com.android.dialer")
                || fg.equals("com.google.android.dialer")
                || fg.equals("com.android.contacts")) {
            return false;
        }
        return true;
    }

    private void cancelHeldKey() {
        mHandler.removeCallbacks(mKeyLongPressRunnable);
        mKeyHeld = false;
        mKeyLongPressFired = false;
        mHeldKeyCode = 0;
        mHeldTarget = null;
        mHeldIsSpeedDial = false;
    }

    private void launchTarget(String target) {
        if (Prefs.ASSIST_GEMINI_OVERLAY.equals(target)) {
            if (Prefs.daemonConnected) {
                sendDaemonLine("KEY " + KeyEvent.KEYCODE_ASSIST);
            } else {
                AssistantHelper.launch(this, Prefs.ASSIST_DEFAULT);
            }
            return;
        }
        AssistantHelper.launch(this, target);
    }

    private void replayShortPress(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            return;
        }
        mBypassKeyCode = keyCode;
        mBypassUntilMs = SystemClock.uptimeMillis() + 240L;
        sendDaemonLine("KEY " + keyCode);
    }

    private void pulseHaptic(int ms) {
        try {
            Vibrator v = getSystemService(Vibrator.class);
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (mRotationController != null) mRotationController.onConfigChanged();
        pushConfigAndFallback();
    }

    @Override
    public void onDestroy() {
        cancelHeldKey();
        mHandler.removeCallbacks(mResetAutoZoomRunnable);
        if (mAppliedAutoZoomDpi != 0) {
            setAutoZoomDpi(0);
        }
        Prefs.serviceRunning = false;
        Prefs.daemonConnected = false;
        Prefs.daemonMode = "disconnected";
        mServerRunning = false;
        if (mServerSocket != null) {
            try { mServerSocket.close(); } catch (Throwable ignored) {}
        }
        try { unregisterReceiver(mReceiver); } catch (Throwable ignored) {}
        try { unregisterReceiver(mInternalReceiver); } catch (Throwable ignored) {}
        try { mCr.unregisterContentObserver(mSecureObserver); } catch (Throwable ignored) {}
        try { mDm.unregisterDisplayListener(mDisplayListener); } catch (Throwable ignored) {}
        mHandler.removeCallbacks(mWifiQuotaSyncRunnable);
        if (mCm != null && mWifiCallbackRegistered) {
            try { mCm.unregisterNetworkCallback(mWifiCallback); } catch (Throwable ignored) {}
            mWifiCallbackRegistered = false;
        }
        if (mRotationController != null && mRotateStarted) {
            mRotationController.stop();
            mRotateStarted = false;
        }
        if (mAppLockController != null) mAppLockController.destroy();
        if (mFallbackStrips != null) mFallbackStrips.detach();
        if (mEdgeOverlay != null) mEdgeOverlay.destroy();
        if (mCornerOverlay != null) mCornerOverlay.destroy();
        super.onDestroy();
    }

    private void updateEnvironment() {
        boolean interactive = (mPm == null) || mPm.isInteractive();
        boolean locked = (mKm != null) && mKm.isKeyguardLocked();
        if (!interactive || locked) {
            cancelHeldKey();
        }
        if (mRotationController != null) {
            mRotationController.onEnvironmentChanged(interactive, locked);
        }
        pushConfigAndFallback();
    }

    private void reloadAutoZoomPackages() {
        mAutoZoomPackages.clear();
        mAutoZoomPackages.addAll(Prefs.getAutoZoomPackages(this));
    }

    private boolean isIgnoredZoomTransient(String pkg) {
        return pkg.contains("permissioncontroller")
                || pkg.equals("com.android.settings.intelligence")
                || pkg.contains("inputmethod")
                || pkg.contains("tt9")
                || pkg.equals("com.google.android.tts")
                || pkg.equals(getPackageName());
    }

    private void updateAutoZoomForPackage(String pkg, boolean immediate) {
        if (pkg == null || pkg.isEmpty() || isIgnoredZoomTransient(pkg)) return;
        boolean interactive = (mPm == null) || mPm.isInteractive();
        boolean unlocked = (mKm == null) || !mKm.isKeyguardLocked();
        if (!interactive || !unlocked) {
            mHandler.removeCallbacks(mResetAutoZoomRunnable);
            if (mAppliedAutoZoomDpi != 0) setAutoZoomDpi(0);
            return;
        }
        if (Prefs.isAutoZoomEnabled(this) && mAutoZoomPackages.contains(pkg)) {
            mHandler.removeCallbacks(mResetAutoZoomRunnable);
            int targetDpi = Prefs.getAutoZoomDpi(this);
            setAutoZoomDpi(targetDpi == 320 ? 0 : targetDpi);
        } else {
            mHandler.removeCallbacks(mResetAutoZoomRunnable);
            if (mAppliedAutoZoomDpi == 0) return;
            if (immediate) {
                setAutoZoomDpi(0);
            } else {
                // Short debounce avoids double flicker during brief Recents peeks
                mHandler.postDelayed(mResetAutoZoomRunnable, 400L);
            }
        }
    }

    private void setAutoZoomDpi(int dpi) {
        if (dpi == mAppliedAutoZoomDpi) return;
        mAppliedAutoZoomDpi = dpi;
        sendDaemonLine("DENSITY " + dpi);
    }

    private void sendDaemonLine(final String msg) {
        synchronized (mWriterLock) {
            if (mDaemonWriter == null) return;
        }
        new Thread(() -> {
            try {
                synchronized (mWriterLock) {
                    if (mDaemonWriter != null) {
                        mDaemonWriter.write(msg);
                        mDaemonWriter.write('\n');
                        mDaemonWriter.flush();
                    }
                }
            } catch (Throwable ignored) {}
        }, "QinDaemonTx").start();
    }

    private void pushConfigAndFallback() {
        Rect bounds = mWm.getMaximumWindowMetrics().getBounds();
        int screenW = bounds.width();
        int screenH = bounds.height();
        float density = getResources().getDisplayMetrics().density;

        boolean edgeEnabled = ToolkitModules.isEnabled(this, ToolkitModules.EDGE_BACK)
                && Prefs.isEdgeBackEnabled(this);
        int baseEdgePx = Math.round(Prefs.getEdgeWidthDp(this) * density);
        float scaleL = Settings.Secure.getFloat(mCr, "back_gesture_inset_scale_left", 1.0f);
        float scaleR = Settings.Secure.getFloat(mCr, "back_gesture_inset_scale_right", 1.0f);
        int edgeL = Math.max(0, Math.round(baseEdgePx * scaleL));
        int edgeR = Math.max(0, Math.round(baseEdgePx * scaleR));
        int bottomExclPx = Math.round(32f * density);
        int topExclPx = Math.round(28f * density);
        int thresholdPx = Math.round(36f * density);
        int slopPx = Math.round(8f * density);
        boolean interactive = (mPm == null) || mPm.isInteractive();
        boolean unlocked = (mKm == null) || !mKm.isKeyguardLocked();
        int navMode = Settings.Secure.getInt(mCr, "navigation_mode", 2);

        boolean cornerEnabled = ToolkitModules.isEnabled(this, ToolkitModules.CORNER_ASSIST)
                && Prefs.isCornerAssistEnabled(this)
                && !Prefs.ASSIST_NONE.equals(Prefs.getCornerAssistant(this));
        int cornerSizePx = Math.round(Prefs.getCornerSizeDp(this) * density);
        int cornerThresholdPx = Math.round(38f * density);

        String cfg = "CFG " + (edgeEnabled ? 1 : 0)
                + " " + edgeL + " " + edgeR
                + " " + bottomExclPx + " " + topExclPx
                + " " + thresholdPx + " " + slopPx
                + " " + screenW + " " + screenH
                + " " + (interactive ? 1 : 0)
                + " " + (unlocked ? 1 : 0)
                + " " + navMode
                + " " + (cornerEnabled ? 1 : 0)
                + " " + cornerSizePx
                + " " + cornerThresholdPx;

        sendDaemonLine(cfg);

        boolean useFallback = edgeEnabled && Prefs.isEdgeFallbackStrips(this)
                && !Prefs.daemonConnected && navMode == 2 && unlocked && interactive;
        if (mFallbackStrips != null) {
            mFallbackStrips.update(useFallback, Prefs.getEdgeWidthDp(this), screenH);
        }
    }

    private void startLoopbackServer() {
        if (mServerRunning) return;
        mServerRunning = true;
        Thread server = new Thread(() -> {
            while (mServerRunning) {
                try {
                    mServerSocket = new ServerSocket(Prefs.DAEMON_PORT, 4, InetAddress.getByName("127.0.0.1"));
                    mServerSocket.setReuseAddress(true);
                    while (mServerRunning) {
                        Socket client = mServerSocket.accept();
                        handleClient(client);
                    }
                } catch (Throwable t) {
                    if (mServerRunning) {
                        try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                    }
                } finally {
                    if (mServerSocket != null) {
                        try { mServerSocket.close(); } catch (Throwable ignored) {}
                        mServerSocket = null;
                    }
                }
            }
        }, "QinEdgeServer");
        server.setDaemon(true);
        server.start();
    }

    private void handleClient(Socket client) {
        try {
            client.setTcpNoDelay(true);
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter w = new BufferedWriter(
                    new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8));
            synchronized (mWriterLock) {
                mDaemonWriter = w;
            }
            Prefs.daemonConnected = true;
            Prefs.daemonLastHeartbeatMs = System.currentTimeMillis();
            mHandler.post(this::pushConfigAndFallback);

            String line;
            while (mServerRunning && (line = r.readLine()) != null) {
                Prefs.daemonLastHeartbeatMs = System.currentTimeMillis();
                if (line.startsWith("HELLO ")) {
                    Prefs.daemonMode = line.substring(6).trim();
                    mHandler.post(() -> {
                        boolean quotaOn = ToolkitModules.isEnabled(QinGesturesService.this, ToolkitModules.DATA_QUOTA);
                        sendDaemonLine("CELL_POLL " + (quotaOn ? 1 : 0));
                        pushConfigAndFallback();
                        if (ToolkitModules.isEnabled(QinGesturesService.this, ToolkitModules.APP_LOCK)
                                && Prefs.isAppLockSyncLauncher3(QinGesturesService.this)) {
                            sendDaemonLine("TRUST_SYNC");
                        }
                        if (quotaOn) {
                            int rd = Prefs.get(QinGesturesService.this)
                                    .getInt(Prefs.KEY_QUOTA_RESET_DAY, Prefs.DEFAULT_QUOTA_RESET_DAY);
                            sendDaemonLine("CELL_QUERY " + DataQuotaManager.currentCycle(rd).startDate);
                        }
                    });
                } else if (line.startsWith("CELL ")) {
                    String[] p = line.split(" ");
                    if (p.length >= 4) {
                        try {
                            String cycle = p[1].trim();
                            long rx = Long.parseLong(p[2].trim());
                            long tx = Long.parseLong(p[3].trim());
                            DataQuotaManager.onDaemonCellStats(QinGesturesService.this, cycle, rx, tx);
                        } catch (Throwable ignored) {}
                    }
                } else if (line.startsWith("HEALTH ")) {
                    SystemHealthHelper.onHealthJson(line.substring(7).trim());
                } else if (line.startsWith("TRUST ")) {
                    String csv = line.substring(6).trim();
                    final Set<String> pkgs = new LinkedHashSet<>();
                    if (!csv.isEmpty()) {
                        for (String part : csv.split(",")) {
                            String p = part.trim();
                            if (!p.isEmpty()) pkgs.add(p);
                        }
                    }
                    mHandler.post(() -> {
                        if (mAppLockController != null) {
                            mAppLockController.onTrustListUpdated(pkgs);
                        }
                    });
                } else if (line.startsWith("TOP ")) {
                    final String topPkg = line.substring(4).trim();
                    mHandler.post(() -> {
                        boolean interactive = (mPm == null) || mPm.isInteractive();
                        boolean unlocked = (mKm == null) || !mKm.isKeyguardLocked();
                        if (interactive && unlocked) {
                            if (mAppLockController != null) {
                                mAppLockController.onTopPackageFromDaemon(topPkg);
                            }
                            if (!topPkg.isEmpty() && !isIgnoredZoomTransient(topPkg)) {
                                mForegroundPackage = topPkg;
                                updateAutoZoomForPackage(topPkg, true);
                            }
                        }
                    });
                } else if (line.equals("PING")) {
                    // Heartbeat ok
                } else if (line.startsWith("D ")) {
                    String[] p = line.split(" ");
                    if (p.length >= 3) {
                        final boolean left = "L".equals(p[1]);
                        final float y = Float.parseFloat(p[2]);
                        mHandler.post(() -> mEdgeOverlay.onGestureStart(left, y));
                    }
                } else if (line.startsWith("M ")) {
                    String[] p = line.split(" ");
                    if (p.length >= 3) {
                        final float prog = Float.parseFloat(p[1]);
                        final boolean trig = "1".equals(p[2]);
                        mHandler.post(() -> mEdgeOverlay.onGestureMove(prog, trig));
                    }
                } else if (line.equals("C")) {
                    mHandler.post(() -> mEdgeOverlay.onGestureCommit());
                } else if (line.equals("X")) {
                    mHandler.post(() -> mEdgeOverlay.onGestureCancel());
                } else if (line.startsWith("AD ")) {
                    final boolean left = line.endsWith("L");
                    mHandler.post(() -> mCornerOverlay.onStart(left));
                } else if (line.startsWith("AM ")) {
                    String[] p = line.split(" ");
                    if (p.length >= 3) {
                        final float prog = Float.parseFloat(p[1]);
                        final boolean trig = "1".equals(p[2]);
                        mHandler.post(() -> mCornerOverlay.onMove(prog, trig));
                    }
                } else if (line.equals("AC")) {
                    mHandler.post(() -> mCornerOverlay.onCommit(
                            () -> launchTarget(Prefs.getCornerAssistant(this))));
                } else if (line.equals("AX")) {
                    mHandler.post(() -> mCornerOverlay.onCancel());
                }
            }
        } catch (Throwable ignored) {
        } finally {
            synchronized (mWriterLock) {
                mDaemonWriter = null;
            }
            Prefs.daemonConnected = false;
            Prefs.daemonMode = "disconnected";
            mHandler.post(this::pushConfigAndFallback);
            try { client.close(); } catch (Throwable ignored) {}
        }
    }
}
