package com.qin.gestures;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;

/**
 * Subtle curved bottom-corner glow arc shown while dragging diagonally
 * inward/upward from either bottom corner to launch an assistant.
 */
public final class CornerAssistOverlay {
    private final Context mContext;
    private final WindowManager mWm;
    private final CornerArcView mView;
    private final WindowManager.LayoutParams mParams;
    private final int mBoxPx;

    private boolean mAdded = false;
    private boolean mActive = false;
    private boolean mTriggered = false;
    private boolean mLeft = true;
    private ValueAnimator mFinishAnim;

    public CornerAssistOverlay(Context context) {
        mContext = context;
        mWm = context.getSystemService(WindowManager.class);
        float d = context.getResources().getDisplayMetrics().density;
        mBoxPx = Math.round(96f * d);
        mView = new CornerArcView(context, d);

        mParams = new WindowManager.LayoutParams(
                mBoxPx,
                mBoxPx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        mParams.gravity = Gravity.BOTTOM | Gravity.START;
        mParams.setTitle("QinCornerAssist");
    }

    public void onStart(boolean leftCorner) {
        cancelAnim();
        mActive = true;
        mTriggered = false;
        mLeft = leftCorner;
        mView.setState(leftCorner, 0.1f, false, 1f);
        mParams.gravity = Gravity.BOTTOM | (leftCorner ? Gravity.START : Gravity.END);
        mParams.x = 0;
        mParams.y = 0;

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

    public void onMove(float progress, boolean triggered) {
        if (!mActive) return;
        if (triggered && !mTriggered && Prefs.isEdgeHaptics(mContext)) {
            mView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        mTriggered = triggered;
        mView.setState(mLeft, Math.max(0.05f, Math.min(1.2f, progress)), triggered, 1f);
    }

    public void onCommit(Runnable onTrigger) {
        if (!mActive) return;
        mActive = false;
        if (Prefs.isEdgeHaptics(mContext)) {
            mView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
        if (onTrigger != null) onTrigger.run();
        animateOut(mView.mProgress, true, 160);
    }

    public void onCancel() {
        if (!mActive) return;
        mActive = false;
        animateOut(mView.mProgress, false, 140);
    }

    public void destroy() {
        cancelAnim();
        mActive = false;
        if (mAdded) {
            try { mWm.removeView(mView); } catch (Throwable ignored) {}
            mAdded = false;
        }
    }

    private void animateOut(float startProg, boolean commit, int durationMs) {
        cancelAnim();
        mFinishAnim = ValueAnimator.ofFloat(1f, 0f);
        mFinishAnim.setDuration(durationMs);
        mFinishAnim.setInterpolator(new DecelerateInterpolator(1.6f));
        mFinishAnim.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            mView.setState(mLeft, commit ? startProg + (1f - f) * 0.25f : startProg * f, commit, f);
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

    private void cancelAnim() {
        if (mFinishAnim != null) {
            mFinishAnim.cancel();
            mFinishAnim = null;
        }
    }

    private static final class CornerArcView extends View {
        private final float mD;
        private final Paint mArcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private boolean mLeft = true;
        float mProgress = 0f;
        private boolean mTriggered = false;
        private float mAlpha = 1f;

        CornerArcView(Context context, float density) {
            super(context);
            mD = density;
            mArcPaint.setStyle(Paint.Style.STROKE);
            mArcPaint.setStrokeCap(Paint.Cap.ROUND);
            mGlowPaint.setStyle(Paint.Style.FILL);
        }

        void setState(boolean left, float progress, boolean triggered, float alpha) {
            mLeft = left;
            mProgress = progress;
            mTriggered = triggered;
            mAlpha = alpha;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (mAlpha <= 0.01f || mProgress <= 0.01f) return;
            float w = getWidth();
            float h = getHeight();
            float cx = mLeft ? 0f : w;
            float cy = h;

            float eased = (float) (1.0 - Math.pow(1.0 - Math.min(1f, mProgress), 2.0));
            float radius = (24f + 38f * eased) * mD;
            int color = mTriggered ? 0xFF8AB4F8 : 0xFFFFFFFF;
            int alphaArc = Math.round((mTriggered ? 245 : 195) * mAlpha * Math.min(1f, mProgress * 2.2f));
            int alphaGlow = Math.round((mTriggered ? 85 : 42) * mAlpha * eased);

            mGlowPaint.setColor((0xFF4285F4 & 0x00FFFFFF) | (alphaGlow << 24));
            canvas.drawCircle(cx, cy, radius * 1.15f, mGlowPaint);

            mArcPaint.setColor((color & 0x00FFFFFF) | (alphaArc << 24));
            mArcPaint.setStrokeWidth((4.2f + (mTriggered ? 2.0f : 0f)) * mD);
            mRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
            float start = mLeft ? -80f : -170f;
            float sweep = 70f;
            canvas.drawArc(mRect, start, sweep, false, mArcPaint);
        }
    }
}
