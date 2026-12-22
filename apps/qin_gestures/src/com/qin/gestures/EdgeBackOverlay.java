package com.qin.gestures;

import android.accessibilityservice.AccessibilityService;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;

public final class EdgeBackOverlay {
    private final AccessibilityService mService;
    private final WindowManager mWm;
    private final BackPillView mView;
    private final WindowManager.LayoutParams mParams;
    private final float mDensity;
    private final int mWidthPx;
    private final int mHeightPx;

    private boolean mAdded = false;
    private boolean mActive = false;
    private boolean mTriggered = false;
    private boolean mLeftSide = true;
    private ValueAnimator mFinishAnim;

    public EdgeBackOverlay(AccessibilityService service) {
        mService = service;
        mWm = service.getSystemService(WindowManager.class);
        mDensity = service.getResources().getDisplayMetrics().density;
        mWidthPx = Math.round(78f * mDensity);
        mHeightPx = Math.round(148f * mDensity);

        mView = new BackPillView(service, mDensity);
        mParams = new WindowManager.LayoutParams(
                mWidthPx,
                mHeightPx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        mParams.gravity = Gravity.TOP | Gravity.START;
        mParams.setTitle("QinEdgeBackPill");
    }

    public void onGestureStart(boolean leftSide, float yPx) {
        cancelFinishAnim();
        mActive = true;
        mTriggered = false;
        mLeftSide = leftSide;
        mView.updateTheme();
        mView.setState(leftSide, 0.08f, false, 1f);

        mParams.gravity = Gravity.TOP | (leftSide ? Gravity.START : Gravity.END);
        mParams.x = 0;
        mParams.y = Math.round(yPx - mHeightPx * 0.5f);

        if (!mAdded) {
            try {
                mWm.addView(mView, mParams);
                mAdded = true;
            } catch (Throwable t) {
                mActive = false;
                return;
            }
        } else {
            try { mWm.updateViewLayout(mView, mParams); } catch (Throwable ignored) {}
        }
        mView.setVisibility(View.VISIBLE);
    }

    public void onGestureMove(float progress, boolean triggered) {
        if (!mActive) return;
        if (triggered && !mTriggered && Prefs.isEdgeHaptics(mService)) {
            mView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        mTriggered = triggered;
        float clamped = Math.max(0.05f, Math.min(1.25f, progress));
        mView.setState(mLeftSide, clamped, triggered, 1f);
    }

    public void onGestureCommit() {
        if (!mActive) return;
        mActive = false;
        mService.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        animateOut(mView.mProgress, true, 120);
    }

    public void onGestureCancel() {
        if (!mActive) return;
        mActive = false;
        animateOut(mView.mProgress, false, 150);
    }

    public void destroy() {
        cancelFinishAnim();
        mActive = false;
        if (mAdded) {
            try { mWm.removeView(mView); } catch (Throwable ignored) {}
            mAdded = false;
        }
    }

    private void animateOut(float startProgress, boolean commit, int durationMs) {
        cancelFinishAnim();
        final float target = commit ? startProgress * 0.85f : 0f;
        mFinishAnim = ValueAnimator.ofFloat(1f, 0f);
        mFinishAnim.setDuration(durationMs);
        mFinishAnim.setInterpolator(new DecelerateInterpolator(1.6f));
        mFinishAnim.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            float p = commit ? (startProgress * (0.75f + 0.25f * f)) : (startProgress * f + target * (1f - f));
            mView.setState(mLeftSide, p, commit, f);
        });
        mFinishAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!mActive && mAdded) {
                    try { mWm.removeView(mView); } catch (Throwable ignored) {}
                    mAdded = false;
                }
            }
        });
        mFinishAnim.start();
    }

    private void cancelFinishAnim() {
        if (mFinishAnim != null) {
            mFinishAnim.cancel();
            mFinishAnim = null;
        }
    }

    private static final class BackPillView extends View {
        private final float mDensity;
        private final Paint mPillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mArrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path mPillPath = new Path();
        private final Path mArrowPath = new Path();

        private boolean mDark = true;
        private boolean mLeft = true;
        float mProgress = 0f;
        private boolean mTriggered = false;
        private float mAlphaScale = 1f;

        BackPillView(Context context, float density) {
            super(context);
            mDensity = density;
            mPillPaint.setStyle(Paint.Style.FILL);
            mBorderPaint.setStyle(Paint.Style.STROKE);
            mBorderPaint.setStrokeWidth(1f * density);
            mArrowPaint.setStyle(Paint.Style.STROKE);
            mArrowPaint.setStrokeCap(Paint.Cap.ROUND);
            mArrowPaint.setStrokeJoin(Paint.Join.ROUND);
            mArrowPaint.setStrokeWidth(2.6f * density);
            updateTheme();
        }

        void updateTheme() {
            int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            mDark = (night == Configuration.UI_MODE_NIGHT_YES);
        }

        void setState(boolean left, float progress, boolean triggered, float alphaScale) {
            mLeft = left;
            mProgress = progress;
            mTriggered = triggered;
            mAlphaScale = alphaScale;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (mAlphaScale <= 0.01f || mProgress <= 0.01f) return;

            float w = getWidth();
            float h = getHeight();
            float cy = h * 0.5f;

            float eased = (float) (1.0 - Math.pow(1.0 - Math.min(1f, mProgress), 2.2));
            float over = Math.max(0f, mProgress - 1f);
            float bulge = (40f * eased + 10f * over) * mDensity;
            float halfSpan = (54f + 8f * eased) * mDensity;

            int baseAlpha = Math.round((mTriggered ? 235 : 210) * mAlphaScale * Math.min(1f, mProgress * 2.2f));
            int pillColor = mTriggered
                    ? (mDark ? 0xFF8AB4F8 : 0xFF1A73E8)
                    : (mDark ? 0xFF202124 : 0xFFFFFFFF);
            int arrowColor = mTriggered
                    ? (mDark ? 0xFF101318 : 0xFFFFFFFF)
                    : (mDark ? 0xFFFFFFFF : 0xFF1B1C1E);
            int borderColor = mDark ? 0x44FFFFFF : 0x26000000;

            mPillPaint.setColor((pillColor & 0x00FFFFFF) | (baseAlpha << 24));
            mBorderPaint.setColor((borderColor & 0x00FFFFFF) | (Math.round(((borderColor >>> 24) & 0xFF) * mAlphaScale) << 24));
            mArrowPaint.setColor((arrowColor & 0x00FFFFFF) | (Math.round(255 * mAlphaScale * Math.min(1f, mProgress * 1.8f)) << 24));

            float edgeX = mLeft ? 0f : w;
            float dir = mLeft ? 1f : -1f;

            mPillPath.reset();
            mPillPath.moveTo(edgeX, cy - halfSpan);
            mPillPath.cubicTo(
                    edgeX, cy - halfSpan * 0.46f,
                    edgeX + dir * bulge, cy - halfSpan * 0.30f,
                    edgeX + dir * bulge, cy);
            mPillPath.cubicTo(
                    edgeX + dir * bulge, cy + halfSpan * 0.30f,
                    edgeX, cy + halfSpan * 0.46f,
                    edgeX, cy + halfSpan);
            mPillPath.close();

            canvas.drawPath(mPillPath, mPillPaint);
            canvas.drawPath(mPillPath, mBorderPaint);

            // Chevron arrow inside pill
            float ax = edgeX + dir * (bulge * 0.48f);
            float size = (5.6f + (mTriggered ? 1.4f : 0f)) * mDensity * Math.min(1f, 0.45f + 0.55f * eased);
            // Left edge swipe points RIGHT (>) ; Right edge swipe points LEFT (<)
            float tipDir = mLeft ? 1f : -1f;
            mArrowPath.reset();
            mArrowPath.moveTo(ax - tipDir * size * 0.45f, cy - size);
            mArrowPath.lineTo(ax + tipDir * size * 0.55f, cy);
            mArrowPath.lineTo(ax - tipDir * size * 0.45f, cy + size);
            canvas.drawPath(mArrowPath, mArrowPaint);
        }
    }
}
