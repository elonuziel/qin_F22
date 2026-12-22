package com.qin.gestures;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

public final class FloatingRotationView extends View {
    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mIconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mArrowFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mArcRect = new RectF();
    private final RectF mPhoneRect = new RectF();
    private final Path mArrowPath = new Path();

    private final float mDensity;
    private final float mCircleRadiusPx;
    private final float mBoxSizePx;

    private float mIconAngle = 0f;
    private int mTargetDeltaDeg = 90;
    private ValueAnimator mSpinAnimator;
    private boolean mDarkTheme = true;

    private final Runnable mRepeatSpinRunnable = new Runnable() {
        @Override
        public void run() {
            if (getVisibility() == VISIBLE && getAlpha() > 0.5f) {
                startSpinCycle();
            }
        }
    };

    public FloatingRotationView(Context context) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mCircleRadiusPx = 22f * mDensity; // 44dp button
        mBoxSizePx = 54f * mDensity;      // 54dp total including shadow padding

        setClickable(true);
        setFocusable(false);
        setContentDescription("Rotate screen");
        updateThemeColors();
    }

    public int getBoxSizePx() {
        return Math.round(mBoxSizePx);
    }

    public void updateThemeColors() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        mDarkTheme = (night == Configuration.UI_MODE_NIGHT_YES);

        mShadowPaint.setStyle(Paint.Style.FILL);
        mShadowPaint.setColor(mDarkTheme ? 0x55000000 : 0x33000000);

        mBgPaint.setStyle(Paint.Style.FILL);
        mBgPaint.setColor(mDarkTheme ? 0xEC1E1F24 : 0xF5FFFFFF);

        mStrokePaint.setStyle(Paint.Style.STROKE);
        mStrokePaint.setStrokeWidth(1f * mDensity);
        mStrokePaint.setColor(mDarkTheme ? 0x3DFFFFFF : 0x22000000);

        mIconPaint.setStyle(Paint.Style.STROKE);
        mIconPaint.setStrokeCap(Paint.Cap.ROUND);
        mIconPaint.setStrokeJoin(Paint.Join.ROUND);
        mIconPaint.setColor(mDarkTheme ? 0xFFFFFFFF : 0xFF1B1C1E);

        mArrowFillPaint.setStyle(Paint.Style.FILL);
        mArrowFillPaint.setColor(mDarkTheme ? 0xFF8AB4F8 : 0xFF1A73E8);
        invalidate();
    }

    public void animateShow(int deltaDeg) {
        mTargetDeltaDeg = deltaDeg;
        cancelAnimators();
        updateThemeColors();

        setAlpha(0f);
        setScaleX(0.45f);
        setScaleY(0.45f);
        mIconAngle = 0f;
        setVisibility(VISIBLE);

        animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220)
                .setInterpolator(new OvershootInterpolator(1.35f))
                .setListener(null)
                .start();

        postDelayed(this::startSpinCycle, 120);
    }

    public void animateHide(final Runnable onDone) {
        removeCallbacks(mRepeatSpinRunnable);
        if (mSpinAnimator != null) {
            mSpinAnimator.cancel();
            mSpinAnimator = null;
        }
        animate()
                .alpha(0f)
                .scaleX(0.7f)
                .scaleY(0.7f)
                .setDuration(160)
                .setInterpolator(new DecelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        setVisibility(GONE);
                        if (onDone != null) onDone.run();
                    }
                })
                .start();
    }

    public void cancelAnimators() {
        removeCallbacks(mRepeatSpinRunnable);
        animate().cancel();
        if (mSpinAnimator != null) {
            mSpinAnimator.cancel();
            mSpinAnimator = null;
        }
    }

    private void startSpinCycle() {
        if (mSpinAnimator != null) {
            mSpinAnimator.cancel();
        }
        mSpinAnimator = ValueAnimator.ofFloat(0f, (float) mTargetDeltaDeg);
        mSpinAnimator.setDuration(580);
        mSpinAnimator.setInterpolator(new DecelerateInterpolator(1.8f));
        mSpinAnimator.addUpdateListener(a -> {
            mIconAngle = (Float) a.getAnimatedValue();
            invalidate();
        });
        mSpinAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean mCanceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                mCanceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!mCanceled) {
                    postDelayed(mRepeatSpinRunnable, 1300);
                }
            }
        });
        mSpinAnimator.start();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int size = getBoxSizePx();
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;

        // Subtle elevation shadow
        canvas.drawCircle(cx, cy + 2f * mDensity, mCircleRadiusPx + 0.5f * mDensity, mShadowPaint);
        // Surface circle
        canvas.drawCircle(cx, cy, mCircleRadiusPx, mBgPaint);
        canvas.drawCircle(cx, cy, mCircleRadiusPx - 0.5f * mDensity, mStrokePaint);

        // Draw curved rotation arc + arrowhead in accent color
        float arcR = 14.6f * mDensity;
        mArcRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR);
        mIconPaint.setStrokeWidth(2.0f * mDensity);
        mIconPaint.setColor(mDarkTheme ? 0xFF8AB4F8 : 0xFF1A73E8);

        boolean cw = (mTargetDeltaDeg >= 0);
        float startAngle = cw ? -135f : -45f;
        float sweepAngle = cw ? 210f : -210f;
        canvas.save();
        canvas.rotate(mIconAngle * 0.2f, cx, cy);
        canvas.drawArc(mArcRect, startAngle, sweepAngle, false, mIconPaint);

        // Arrowhead at end of arc
        float endAngleDeg = startAngle + sweepAngle;
        double rad = Math.toRadians(endAngleDeg);
        float ax = cx + (float) (arcR * Math.cos(rad));
        float ay = cy + (float) (arcR * Math.sin(rad));
        canvas.save();
        canvas.translate(ax, ay);
        canvas.rotate(endAngleDeg + (cw ? 90f : -90f));
        float ah = 4.0f * mDensity;
        mArrowPath.reset();
        mArrowPath.moveTo(0f, -ah * 0.9f);
        mArrowPath.lineTo(-ah, ah * 0.8f);
        mArrowPath.lineTo(ah, ah * 0.8f);
        mArrowPath.close();
        canvas.drawPath(mArrowPath, mArrowFillPaint);
        canvas.restore();
        canvas.restore();

        // Draw rotating phone outline inside circle
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(mIconAngle);
        float pw = 5.5f * mDensity;
        float ph = 9.0f * mDensity;
        mPhoneRect.set(-pw, -ph, pw, ph);
        mIconPaint.setColor(mDarkTheme ? 0xFFFFFFFF : 0xFF1B1C1E);
        mIconPaint.setStrokeWidth(1.8f * mDensity);
        canvas.drawRoundRect(mPhoneRect, 1.9f * mDensity, 1.9f * mDensity, mIconPaint);
        // Tiny speaker notch so orientation is unmistakably clear
        canvas.drawLine(-1.8f * mDensity, -ph + 2.2f * mDensity, 1.8f * mDensity, -ph + 2.2f * mDensity, mIconPaint);
        canvas.restore();
    }
}
