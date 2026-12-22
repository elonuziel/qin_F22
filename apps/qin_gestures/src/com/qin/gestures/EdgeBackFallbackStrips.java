package com.qin.gestures;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * Optional fallback edge strips (TYPE_ACCESSIBILITY_OVERLAY) used only if the
 * zero-interference root InputMonitor daemon is not running and the user opts in.
 */
public final class EdgeBackFallbackStrips {
    private final Context mContext;
    private final WindowManager mWm;
    private final EdgeBackOverlay mOverlay;
    private final float mDensity;

    private View mLeftStrip;
    private View mRightStrip;
    private boolean mAttached = false;

    public EdgeBackFallbackStrips(Context context, EdgeBackOverlay overlay) {
        mContext = context;
        mWm = context.getSystemService(WindowManager.class);
        mOverlay = overlay;
        mDensity = context.getResources().getDisplayMetrics().density;
    }

    public void update(boolean shouldAttach, int edgeWidthDp, int screenHeightPx) {
        if (!shouldAttach) {
            detach();
            return;
        }
        int widthPx = Math.round(edgeWidthDp * mDensity);
        int topPx = Math.round(28f * mDensity);
        int bottomPx = Math.round(32f * mDensity);
        int heightPx = Math.max(100, screenHeightPx - topPx - bottomPx);

        if (!mAttached) {
            mLeftStrip = createStrip(true);
            mRightStrip = createStrip(false);
            try {
                mWm.addView(mLeftStrip, buildParams(true, widthPx, heightPx, topPx));
                mWm.addView(mRightStrip, buildParams(false, widthPx, heightPx, topPx));
                mAttached = true;
            } catch (Throwable t) {
                detach();
            }
        } else {
            try {
                mWm.updateViewLayout(mLeftStrip, buildParams(true, widthPx, heightPx, topPx));
                mWm.updateViewLayout(mRightStrip, buildParams(false, widthPx, heightPx, topPx));
            } catch (Throwable ignored) {}
        }
    }

    public void detach() {
        if (!mAttached) return;
        try { if (mLeftStrip != null) mWm.removeView(mLeftStrip); } catch (Throwable ignored) {}
        try { if (mRightStrip != null) mWm.removeView(mRightStrip); } catch (Throwable ignored) {}
        mLeftStrip = null;
        mRightStrip = null;
        mAttached = false;
    }

    private WindowManager.LayoutParams buildParams(boolean left, int widthPx, int heightPx, int topPx) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                widthPx,
                heightPx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | (left ? Gravity.START : Gravity.END);
        lp.x = 0;
        lp.y = topPx;
        lp.setTitle(left ? "QinEdgeLeft" : "QinEdgeRight");
        return lp;
    }

    private View createStrip(final boolean left) {
        View v = new View(mContext);
        v.setOnTouchListener(new View.OnTouchListener() {
            private float sx, sy;
            private boolean active, rejected;
            private final float slop = 8f * mDensity;
            private final float threshold = 34f * mDensity;

            @Override
            public boolean onTouch(View view, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = ev.getRawX();
                        sy = ev.getRawY();
                        active = false;
                        rejected = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (rejected) return true;
                        float dx = left ? (ev.getRawX() - sx) : (sx - ev.getRawX());
                        float dy = Math.abs(ev.getRawY() - sy);
                        if (!active) {
                            if (dx > slop && dx > dy * 1.25f) {
                                active = true;
                                mOverlay.onGestureStart(left, sy);
                            } else if (dy > slop && dy >= dx * 1.25f) {
                                rejected = true;
                            }
                        }
                        if (active) {
                            mOverlay.onGestureMove(dx / threshold, dx >= threshold);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (active) {
                            float dxUp = left ? (ev.getRawX() - sx) : (sx - ev.getRawX());
                            if (dxUp >= threshold) mOverlay.onGestureCommit();
                            else mOverlay.onGestureCancel();
                        }
                        active = false;
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        if (active) mOverlay.onGestureCancel();
                        active = false;
                        return true;
                }
                return false;
            }
        });
        return v;
    }
}
