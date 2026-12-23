package com.qin.gestures;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Synchronous full-screen TYPE_ACCESSIBILITY_OVERLAY shield shown the instant a
 * protected app enters the foreground so no app frame leaks while AppLockActivity
 * launches and displays the BiometricPrompt/PIN challenge.
 */
public final class AppLockOverlay {
    private final Context mContext;
    private final WindowManager mWm;
    private LinearLayout mView;
    private TextView mLabelView;
    private boolean mAttached = false;

    public AppLockOverlay(Context context) {
        mContext = context;
        mWm = context.getSystemService(WindowManager.class);
    }

    public void show(String appLabel) {
        if (mWm == null) return;
        ensureView();
        applyTheme();
        mLabelView.setText((appLabel == null || appLabel.isEmpty()) ? "Protected app" : appLabel);

        if (mAttached) return;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.OPAQUE
        );
        lp.gravity = Gravity.FILL;
        lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        try {
            mWm.addView(mView, lp);
            mAttached = true;
        } catch (Throwable ignored) {}
    }

    public void hide() {
        if (!mAttached || mWm == null || mView == null) return;
        try {
            mWm.removeViewImmediate(mView);
        } catch (Throwable ignored) {
            try {
                mWm.removeView(mView);
            } catch (Throwable ignored2) {}
        }
        mAttached = false;
    }

    public void destroy() {
        hide();
        mView = null;
        mLabelView = null;
    }

    private void ensureView() {
        if (mView != null) return;
        float d = mContext.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(mContext);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(Math.round(24 * d), Math.round(24 * d), Math.round(24 * d), Math.round(24 * d));
        root.setClickable(true);
        root.setFocusable(false);

        TextView badge = new TextView(mContext);
        badge.setText("Locked");
        badge.setTextSize(13);
        badge.setTypeface(badge.getTypeface(), Typeface.BOLD);
        badge.setPadding(Math.round(14 * d), Math.round(6 * d), Math.round(14 * d), Math.round(6 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Math.round(16 * d));
        bg.setColor(0x228AB4F8);
        badge.setBackground(bg);
        root.addView(badge);

        TextView label = new TextView(mContext);
        label.setTextSize(20);
        label.setTypeface(label.getTypeface(), Typeface.BOLD);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, Math.round(12 * d), 0, 0);
        root.addView(label);

        mView = root;
        mLabelView = label;
    }

    private void applyTheme() {
        if (mView == null || mLabelView == null) return;
        int night = mContext.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean dark = (night == Configuration.UI_MODE_NIGHT_YES);
        int bgColor = dark ? 0xFF121316 : 0xFFF7F8FA;
        int fgColor = dark ? Color.WHITE : 0xFF1B1C1E;
        int badgeFg = dark ? 0xFF8AB4F8 : 0xFF1A73E8;
        mView.setBackgroundColor(bgColor);
        mLabelView.setTextColor(fgColor);
        if (mView.getChildCount() > 0 && mView.getChildAt(0) instanceof TextView) {
            ((TextView) mView.getChildAt(0)).setTextColor(badgeFg);
        }
    }
}
