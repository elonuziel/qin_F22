package com.qin.gestures;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.WindowManager;
import android.widget.Toast;

public final class RotationButtonController {
    private static final int DEBOUNCE_MS = 260;
    // Matches hidden android.hardware.Sensor.TYPE_DEVICE_ORIENTATION (verified on F22 Pro)
    private static final int TYPE_DEVICE_ORIENTATION = 27;

    private final Context mContext;
    private final WindowManager mWm;
    private final DisplayManager mDm;
    private final SensorManager mSm;
    private final ContentResolver mCr;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final FloatingRotationView mView;
    private final WindowManager.LayoutParams mParams;

    private Sensor mDeviceOrientationSensor;
    private SensorEventListener mDeviceOrientationListener;
    private OrientationEventListener mOrientationListener;
    private boolean mUsingDeviceOrientation = false;
    private boolean mListenerEnabled = false;
    private boolean mScreenInteractive = true;
    private boolean mKeyguardLocked = false;
    private boolean mViewAdded = false;
    private boolean mShowing = false;
    private boolean mPreviewMode = false;

    private int mCurrentRotation = Surface.ROTATION_0;
    private int mPendingRotation = -1;
    private int mProposedRotation = -1;

    private final Runnable mShowDebouncedRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mScreenInteractive || mKeyguardLocked || !Prefs.isRotateEnabled(mContext)) return;
            if (isAutoRotateOn()) return;
            if (mPendingRotation < 0 || mPendingRotation == mCurrentRotation) return;
            showButton(mPendingRotation, false);
        }
    };

    private final Runnable mAutoHideRunnable = () -> hideButton();

    private final ContentObserver mSettingsObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            updateCurrentRotation();
            updateSensorState();
            if (isAutoRotateOn() && !mPreviewMode) {
                hideButton();
            }
        }
    };

    private final DisplayManager.DisplayListener mDisplayListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int displayId) {}
        @Override public void onDisplayRemoved(int displayId) {}

        @Override
        public void onDisplayChanged(int displayId) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                int rot = getDisplayRotation();
                if (rot != mCurrentRotation) {
                    mCurrentRotation = rot;
                    mPendingRotation = -1;
                    mHandler.removeCallbacks(mShowDebouncedRunnable);
                    if (!mPreviewMode) {
                        hideButton();
                    }
                }
            }
        }
    };

    public RotationButtonController(Context context) {
        mContext = context;
        mWm = context.getSystemService(WindowManager.class);
        mDm = context.getSystemService(DisplayManager.class);
        mSm = context.getSystemService(SensorManager.class);
        mCr = context.getContentResolver();

        float density = context.getResources().getDisplayMetrics().density;
        mView = new FloatingRotationView(context);
        int box = mView.getBoxSizePx();

        mParams = new WindowManager.LayoutParams(
                box,
                box,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        mParams.gravity = Gravity.BOTTOM | Gravity.START;
        mParams.x = Math.round(14f * density);
        mParams.y = Math.round(16f * density);
        mParams.setTitle("QinRotateButton");

        mView.setOnClickListener(v -> onButtonClicked());
    }

    public void start() {
        mCurrentRotation = getDisplayRotation();
        mCr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, mSettingsObserver);
        mCr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.USER_ROTATION), false, mSettingsObserver);
        mDm.registerDisplayListener(mDisplayListener, mHandler);

        if (mSm != null) {
            mDeviceOrientationSensor = mSm.getDefaultSensor(TYPE_DEVICE_ORIENTATION);
        }
        if (mDeviceOrientationSensor != null) {
            mUsingDeviceOrientation = true;
            mDeviceOrientationListener = new SensorEventListener() {
                @Override
                public void onSensorChanged(SensorEvent event) {
                    if (event.values == null || event.values.length == 0) return;
                    handleDiscreteRotation(Math.round(event.values[0]));
                }

                @Override
                public void onAccuracyChanged(Sensor sensor, int accuracy) {}
            };
        } else {
            mUsingDeviceOrientation = false;
            mOrientationListener = new OrientationEventListener(mContext, SensorManager.SENSOR_DELAY_NORMAL) {
                @Override
                public void onOrientationChanged(int orientation) {
                    handleOrientationChanged(orientation);
                }
            };
        }
        updateSensorState();
    }

    public void stop() {
        mHandler.removeCallbacksAndMessages(null);
        disableSensorListener();
        try { mCr.unregisterContentObserver(mSettingsObserver); } catch (Throwable ignored) {}
        try { mDm.unregisterDisplayListener(mDisplayListener); } catch (Throwable ignored) {}
        removeViewNow();
    }

    public void onEnvironmentChanged(boolean interactive, boolean keyguardLocked) {
        mScreenInteractive = interactive;
        mKeyguardLocked = keyguardLocked;
        updateCurrentRotation();
        updateSensorState();
        if (!interactive || keyguardLocked || !Prefs.isRotateEnabled(mContext)) {
            mPreviewMode = false;
            hideButton();
        }
    }

    public void onConfigChanged() {
        mView.updateThemeColors();
        updateSensorState();
        if (!Prefs.isRotateEnabled(mContext) && !mPreviewMode) {
            hideButton();
        }
    }

    public void preview() {
        mCurrentRotation = getDisplayRotation();
        int next = (mCurrentRotation == Surface.ROTATION_0) ? Surface.ROTATION_90 : Surface.ROTATION_0;
        showButton(next, true);
    }

    private void updateSensorState() {
        boolean shouldListen = Prefs.isRotateEnabled(mContext)
                && mScreenInteractive
                && !mKeyguardLocked
                && !isAutoRotateOn();

        if (shouldListen && !mListenerEnabled) {
            if (mUsingDeviceOrientation && mSm != null && mDeviceOrientationSensor != null && mDeviceOrientationListener != null) {
                mListenerEnabled = mSm.registerListener(
                        mDeviceOrientationListener,
                        mDeviceOrientationSensor,
                        SensorManager.SENSOR_DELAY_NORMAL,
                        mHandler);
                if (!mListenerEnabled) {
                    // Runtime fallback if hardware sensor registration fails
                    mUsingDeviceOrientation = false;
                    if (mOrientationListener == null) {
                        mOrientationListener = new OrientationEventListener(mContext, SensorManager.SENSOR_DELAY_NORMAL) {
                            @Override
                            public void onOrientationChanged(int orientation) {
                                handleOrientationChanged(orientation);
                            }
                        };
                    }
                    if (mOrientationListener.canDetectOrientation()) {
                        mOrientationListener.enable();
                        mListenerEnabled = true;
                    }
                }
            } else if (mOrientationListener != null && mOrientationListener.canDetectOrientation()) {
                mOrientationListener.enable();
                mListenerEnabled = true;
            }
        } else if (!shouldListen && mListenerEnabled) {
            disableSensorListener();
            mPendingRotation = -1;
            mHandler.removeCallbacks(mShowDebouncedRunnable);
        }
    }

    private void disableSensorListener() {
        if (mUsingDeviceOrientation && mSm != null && mDeviceOrientationListener != null) {
            try { mSm.unregisterListener(mDeviceOrientationListener); } catch (Throwable ignored) {}
        } else if (mOrientationListener != null) {
            mOrientationListener.disable();
        }
        mListenerEnabled = false;
    }

    private void handleDiscreteRotation(int rot) {
        if (!Prefs.isRotateEnabled(mContext) || isAutoRotateOn() || !mScreenInteractive || mKeyguardLocked) {
            return;
        }
        if (rot < Surface.ROTATION_0 || rot > Surface.ROTATION_270) return;
        if (rot == Surface.ROTATION_180 && !Prefs.isRotateAllow180(mContext)) return;

        applyProposedRotation(rot);
    }

    private void handleOrientationChanged(int angle) {
        if (angle == OrientationEventListener.ORIENTATION_UNKNOWN) return;
        if (!Prefs.isRotateEnabled(mContext) || isAutoRotateOn() || !mScreenInteractive || mKeyguardLocked) {
            return;
        }

        int mapped = mapAngleToSurfaceRotation(angle, Prefs.isRotateAllow180(mContext));
        if (mapped < 0) return; // inside hysteresis dead zone near 45/135/225/315

        applyProposedRotation(mapped);
    }

    private void applyProposedRotation(int mapped) {
        if (mapped == mCurrentRotation) {
            mPendingRotation = -1;
            mHandler.removeCallbacks(mShowDebouncedRunnable);
            if (mShowing && !mPreviewMode) {
                hideButton();
            }
            return;
        }

        if (mapped != mPendingRotation) {
            mPendingRotation = mapped;
            mHandler.removeCallbacks(mShowDebouncedRunnable);
            mHandler.postDelayed(mShowDebouncedRunnable, DEBOUNCE_MS);
        } else if (mShowing && mapped != mProposedRotation && !mPreviewMode) {
            showButton(mapped, false);
        }
    }

    private static int mapAngleToSurfaceRotation(int angle, boolean allow180) {
        // Android OrientationEventListener angle increases clockwise from upright portrait (0).
        if (angle >= 330 || angle <= 30) {
            return Surface.ROTATION_0;
        }
        if (angle >= 60 && angle <= 120) {
            // Top tilted right (phone rotated CW 90) -> display must rotate 270 CCW (seascape).
            return Surface.ROTATION_270;
        }
        if (allow180 && angle >= 150 && angle <= 210) {
            return Surface.ROTATION_180;
        }
        if (angle >= 240 && angle <= 300) {
            // Top tilted left (phone rotated CCW 90) -> display must rotate 90 CCW (landscape).
            return Surface.ROTATION_90;
        }
        return -1;
    }

    private void showButton(int targetRotation, boolean preview) {
        mPreviewMode = preview;
        mProposedRotation = targetRotation;
        int deltaDeg = computeArrowDeltaDegrees(mCurrentRotation, targetRotation);

        if (!mViewAdded) {
            try {
                mWm.addView(mView, mParams);
                mViewAdded = true;
            } catch (Throwable t) {
                return;
            }
        }
        mShowing = true;
        mView.animateShow(deltaDeg);

        mHandler.removeCallbacks(mAutoHideRunnable);
        mHandler.postDelayed(mAutoHideRunnable, Prefs.getRotateTimeoutMs(mContext));
    }

    private void hideButton() {
        mHandler.removeCallbacks(mAutoHideRunnable);
        mPreviewMode = false;
        if (!mShowing && !mViewAdded) return;
        mShowing = false;
        mView.animateHide(this::removeViewNow);
    }

    private void removeViewNow() {
        mView.cancelAnimators();
        if (mViewAdded) {
            try { mWm.removeView(mView); } catch (Throwable ignored) {}
            mViewAdded = false;
        }
        mShowing = false;
    }

    private void onButtonClicked() {
        int target = mProposedRotation;
        if (target < 0) {
            hideButton();
            return;
        }
        if (Prefs.isEdgeHaptics(mContext)) {
            mView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
        if (Settings.System.canWrite(mContext)) {
            try {
                Settings.System.putInt(mCr, Settings.System.ACCELEROMETER_ROTATION, 0);
                Settings.System.putInt(mCr, Settings.System.USER_ROTATION, target);
                mCurrentRotation = target;
            } catch (Throwable t) {
                Toast.makeText(mContext, "Rotation failed: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(mContext, "Grant 'Modify system settings' in Qin Gestures", Toast.LENGTH_SHORT).show();
        }
        hideButton();
    }

    private static int computeArrowDeltaDegrees(int current, int target) {
        int diff = (target - current + 4) % 4;
        if (diff == 1) return -90;
        if (diff == 3) return 90;
        if (diff == 2) return 180;
        return 90;
    }

    private boolean isAutoRotateOn() {
        return Settings.System.getInt(mCr, Settings.System.ACCELEROMETER_ROTATION, 0) != 0;
    }

    private int getDisplayRotation() {
        Display d = mDm.getDisplay(Display.DEFAULT_DISPLAY);
        return d != null ? d.getRotation() : Surface.ROTATION_0;
    }

    private void updateCurrentRotation() {
        mCurrentRotation = getDisplayRotation();
    }
}
