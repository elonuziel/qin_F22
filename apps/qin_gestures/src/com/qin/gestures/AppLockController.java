package com.qin.gestures;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Enforces Launcher3's Hidden & protected apps list (trust_apps_db, protected=1)
 * for all foreground entry paths (notifications, deep links, share sheets, Recents,
 * other apps, and unlocking directly back into a protected app).
 */
public final class AppLockController {
    private final Context mContext;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final AppLockOverlay mOverlay;
    private final KeyguardManager mKm;

    private final Set<String> mProtected = new HashSet<>();
    private final Set<String> mUnlockedSessions = new HashSet<>();
    private final Map<String, Long> mLeftAtMs = new HashMap<>();

    private String mCurrentPkg = "";
    private String mPendingLockPkg = "";
    private long mLastLaunchAtMs = 0L;

    private final Runnable mDelayedHideOverlay = new Runnable() {
        @Override
        public void run() {
            mOverlay.hide();
        }
    };

    public AppLockController(Context context) {
        mContext = context;
        mOverlay = new AppLockOverlay(context);
        mKm = context.getSystemService(KeyguardManager.class);
        Prefs.updateLauncherProtectedPackagesCache(Prefs.getProtectedPackages(context));
        reloadProtectedPackages();
    }

    public void destroy() {
        mHandler.removeCallbacks(mDelayedHideOverlay);
        mOverlay.destroy();
    }

    public void onConfigChanged() {
        reloadProtectedPackages();
    }

    public void onTrustListUpdated(Set<String> pkgs) {
        Set<String> clean = new HashSet<>();
        if (pkgs != null) clean.addAll(pkgs);
        Prefs.saveProtectedPackages(mContext, clean);
        Prefs.updateLauncherProtectedPackagesCache(clean);
        reloadProtectedPackages();
    }

    private void reloadProtectedPackages() {
        mProtected.clear();
        mProtected.addAll(Prefs.getEffectiveProtectedPackages(mContext));
        Prefs.updateProtectedPackagesCache(mProtected, Prefs.trustDbSynced);
        mUnlockedSessions.retainAll(mProtected);
        mLeftAtMs.keySet().retainAll(mProtected);
    }

    public void onForegroundPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        if (isIgnoredTransientPackage(pkg)) return;

        long now = SystemClock.elapsedRealtime();

        if (!mCurrentPkg.isEmpty() && !mCurrentPkg.equals(pkg) && mProtected.contains(mCurrentPkg)) {
            long relockMs = Prefs.getAppLockRelockMs(mContext);
            if (relockMs == 0L) {
                mUnlockedSessions.remove(mCurrentPkg);
                mLeftAtMs.remove(mCurrentPkg);
            } else {
                mLeftAtMs.put(mCurrentPkg, now);
            }
        }
        mCurrentPkg = pkg;

        enforceForPackage(pkg, now);
    }

    public void onTopPackageFromDaemon(String pkg) {
        if (pkg == null || pkg.isEmpty() || isIgnoredTransientPackage(pkg)) return;
        mCurrentPkg = pkg;
        enforceForPackage(pkg, SystemClock.elapsedRealtime());
    }

    private void enforceForPackage(String pkg, long now) {
        if (!Prefs.isAppLockEnabled(mContext) || !isDeviceSecure() || !mProtected.contains(pkg)) {
            if (!mPendingLockPkg.isEmpty() && !mPendingLockPkg.equals(pkg)) {
                mPendingLockPkg = "";
                mHandler.removeCallbacks(mDelayedHideOverlay);
                mOverlay.hide();
            }
            return;
        }

        if (isUnlocked(pkg, now)) {
            return;
        }

        // Already prompting for this package very recently; avoid relaunch loops.
        if (pkg.equals(mPendingLockPkg) && (now - mLastLaunchAtMs) < 700L) {
            return;
        }

        mPendingLockPkg = pkg;
        mLastLaunchAtMs = now;
        mHandler.removeCallbacks(mDelayedHideOverlay);

        String label = resolveAppLabel(pkg);
        mOverlay.show(label);

        try {
            Intent i = new Intent(mContext, AppLockActivity.class);
            i.putExtra(Prefs.EXTRA_PACKAGE, pkg);
            i.putExtra(Prefs.EXTRA_APP_LABEL, label);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            mContext.startActivity(i);
        } catch (Throwable ignored) {
            mPendingLockPkg = "";
            mOverlay.hide();
        }
    }

    public void onUiReady(String pkg) {
        if (pkg != null && pkg.equals(mPendingLockPkg)) {
            mHandler.removeCallbacks(mDelayedHideOverlay);
            mOverlay.hide();
        }
    }

    public void onAuthResult(String pkg, boolean unlocked, boolean goHome) {
        if (pkg != null && pkg.equals(mPendingLockPkg)) {
            mPendingLockPkg = "";
        }
        mHandler.removeCallbacks(mDelayedHideOverlay);
        if (unlocked && pkg != null && !pkg.isEmpty()) {
            mUnlockedSessions.add(pkg);
            mLeftAtMs.remove(pkg);
            mOverlay.hide();
            return;
        }
        if (pkg != null) {
            mUnlockedSessions.remove(pkg);
            mLeftAtMs.remove(pkg);
        }
        if (goHome) {
            goHome();
            mHandler.postDelayed(mDelayedHideOverlay, 250L);
        } else {
            mOverlay.hide();
        }
    }

    public void onScreenOff() {
        mUnlockedSessions.clear();
        mLeftAtMs.clear();
        mPendingLockPkg = "";
        mHandler.removeCallbacks(mDelayedHideOverlay);
        mOverlay.hide();
    }

    public void onUserPresent() {
        if (!mCurrentPkg.isEmpty() && mProtected.contains(mCurrentPkg)) {
            enforceForPackage(mCurrentPkg, SystemClock.elapsedRealtime());
        }
    }

    private boolean isUnlocked(String pkg, long now) {
        if (!mUnlockedSessions.contains(pkg)) return false;
        long relockMs = Prefs.getAppLockRelockMs(mContext);
        if (relockMs < 0L) return true; // relock only on screen off
        Long leftAt = mLeftAtMs.get(pkg);
        if (leftAt == null) return true;
        if (relockMs > 0L && (now - leftAt) <= relockMs) {
            mLeftAtMs.remove(pkg);
            return true;
        }
        mUnlockedSessions.remove(pkg);
        mLeftAtMs.remove(pkg);
        return false;
    }

    private boolean isDeviceSecure() {
        return mKm != null && mKm.isDeviceSecure();
    }

    private boolean isIgnoredTransientPackage(String pkg) {
        return "android".equals(pkg)
                || mContext.getPackageName().equals(pkg)
                || "com.android.systemui".equals(pkg)
                || "com.android.permissioncontroller".equals(pkg)
                || pkg.contains("inputmethod")
                || pkg.contains("tt9");
    }

    private String resolveAppLabel(String pkg) {
        try {
            PackageManager pm = mContext.getPackageManager();
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            if (cs != null && cs.length() > 0) return cs.toString();
        } catch (Throwable ignored) {}
        return pkg;
    }

    private void goHome() {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(home);
        } catch (Throwable ignored) {}
    }
}
