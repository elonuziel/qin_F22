package com.qin.gestures;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Full-screen opaque device-credential / biometric prompt shown when a
 * protected app enters the foreground outside an active unlocked session.
 */
public final class AppLockActivity extends Activity {
    private String mTargetPkg = "";
    private String mTargetLabel = "";
    private boolean mPromptInFlight = false;
    private boolean mResolved = false;
    private CancellationSignal mCancelSignal;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        readIntent(getIntent());
        buildUi();
        notifyUiReady();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readIntent(intent);
        mResolved = false;
        buildUi();
        notifyUiReady();
        if (!mPromptInFlight) {
            triggerAuth();
        }
    }

    private void readIntent(Intent intent) {
        if (intent == null) return;
        String pkg = intent.getStringExtra(Prefs.EXTRA_PACKAGE);
        String label = intent.getStringExtra(Prefs.EXTRA_APP_LABEL);
        mTargetPkg = pkg != null ? pkg : "";
        mTargetLabel = (label != null && !label.isEmpty()) ? label : mTargetPkg;
    }

    private void buildUi() {
        float d = getResources().getDisplayMetrics().density;
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean dark = (night == Configuration.UI_MODE_NIGHT_YES);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(dark ? 0xFF121316 : 0xFFF7F8FA);
        root.setPadding(Math.round(24 * d), Math.round(24 * d), Math.round(24 * d), Math.round(24 * d));
        root.setFitsSystemWindows(true);

        TextView badge = new TextView(this);
        badge.setText("Protected app");
        badge.setTextSize(12);
        badge.setTypeface(badge.getTypeface(), Typeface.BOLD);
        badge.setTextColor(dark ? 0xFF8AB4F8 : 0xFF1A73E8);
        badge.setPadding(Math.round(14 * d), Math.round(6 * d), Math.round(14 * d), Math.round(6 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Math.round(16 * d));
        bg.setColor(0x228AB4F8);
        badge.setBackground(bg);
        root.addView(badge);

        TextView title = new TextView(this);
        title.setText(mTargetLabel);
        title.setTextSize(22);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setTextColor(dark ? Color.WHITE : 0xFF1B1C1E);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Math.round(12 * d), 0, Math.round(4 * d));
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Enter your device PIN to continue");
        sub.setTextSize(12);
        sub.setTextColor(dark ? 0xFFBDC1C6 : 0xFF5F6368);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 0, 0, Math.round(20 * d));
        root.addView(sub);

        Button unlockBtn = new Button(this);
        unlockBtn.setText("Unlock");
        unlockBtn.setAllCaps(false);
        unlockBtn.setOnClickListener(v -> triggerAuth());
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                Math.round(180 * d), LinearLayout.LayoutParams.WRAP_CONTENT);
        ulp.setMargins(0, 0, 0, Math.round(8 * d));
        root.addView(unlockBtn, ulp);

        Button cancelBtn = new Button(this);
        cancelBtn.setText("Go Home");
        cancelBtn.setAllCaps(false);
        cancelBtn.setOnClickListener(v -> finishWithResult(false, true));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Math.round(180 * d), LinearLayout.LayoutParams.WRAP_CONTENT);
        root.addView(cancelBtn, clp);

        setContentView(root);
    }

    private void notifyUiReady() {
        getWindow().getDecorView().post(() -> {
            Intent ready = new Intent(Prefs.ACTION_APPLOCK_UI_READY);
            ready.putExtra(Prefs.EXTRA_PACKAGE, mTargetPkg);
            ready.setPackage(getPackageName());
            sendBroadcast(ready);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mResolved && !mPromptInFlight) {
            getWindow().getDecorView().post(this::triggerAuth);
        }
    }

    private void triggerAuth() {
        if (mResolved || mPromptInFlight) return;
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km == null || !km.isDeviceSecure()) {
            finishWithResult(true, false);
            return;
        }
        mPromptInFlight = true;
        mCancelSignal = new CancellationSignal();
        try {
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle(mTargetLabel)
                    .setSubtitle("Unlock protected app")
                    .setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_STRONG
                                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build();
            prompt.authenticate(mCancelSignal, getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            mPromptInFlight = false;
                            finishWithResult(true, false);
                        }

                        @Override
                        public void onAuthenticationError(int errorCode, CharSequence errString) {
                            mPromptInFlight = false;
                            if (mResolved) return;
                            if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                                    || errorCode == BiometricPrompt.BIOMETRIC_ERROR_TIMEOUT) {
                                // Prompt cancelled externally (e.g., screen off); stay opaque or let user retry.
                                return;
                            }
                            finishWithResult(false, true);
                        }
                    });
        } catch (Throwable t) {
            mPromptInFlight = false;
            finishWithResult(false, true);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            finishWithResult(false, true);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        if (mCancelSignal != null) {
            try { mCancelSignal.cancel(); } catch (Throwable ignored) {}
            mCancelSignal = null;
        }
        if (!mResolved) {
            // Activity destroyed without completing auth; notify service to clean up pending state.
            Intent res = new Intent(Prefs.ACTION_APPLOCK_RESULT);
            res.putExtra(Prefs.EXTRA_PACKAGE, mTargetPkg);
            res.putExtra(Prefs.EXTRA_UNLOCKED, false);
            res.putExtra(Prefs.EXTRA_GO_HOME, false);
            res.setPackage(getPackageName());
            sendBroadcast(res);
        }
        super.onDestroy();
    }

    private void finishWithResult(boolean unlocked, boolean goHome) {
        if (mResolved) return;
        mResolved = true;
        if (mCancelSignal != null) {
            try { mCancelSignal.cancel(); } catch (Throwable ignored) {}
            mCancelSignal = null;
        }
        Intent res = new Intent(Prefs.ACTION_APPLOCK_RESULT);
        res.putExtra(Prefs.EXTRA_PACKAGE, mTargetPkg);
        res.putExtra(Prefs.EXTRA_UNLOCKED, unlocked);
        res.putExtra(Prefs.EXTRA_GO_HOME, goHome);
        res.setPackage(getPackageName());
        sendBroadcast(res);
        finish();
        overridePendingTransition(0, 0);
    }
}
