package com.qin.gestures;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/**
 * High-contrast Day/Night palette and crisp Material-inspired drawable helpers
 * tuned for the Qin F22 Pro (320x480 dp, 1.28x font scale). Zero external deps.
 */
public final class UiTheme {
    public final boolean dark;
    public final float d;
    public final int bg;
    public final int surface;
    public final int surfaceAlt;
    public final int border;
    public final int divider;
    public final int textPrimary;
    public final int textSecondary;
    public final int accent;
    public final int accentText;
    public final int accentSoft;
    public final int ok;
    public final int okSoft;
    public final int warn;
    public final int warnSoft;
    public final int bad;
    public final int badSoft;
    public final int ripple;

    public UiTheme(Context ctx) {
        int night = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        this.dark = (night == Configuration.UI_MODE_NIGHT_YES);
        this.d = ctx.getResources().getDisplayMetrics().density;
        if (dark) {
            bg = 0xFF111318;
            surface = 0xFF1C2029;
            surfaceAlt = 0xFF262C38;
            border = 0xFF2F3645;
            divider = 0xFF282E3B;
            textPrimary = 0xFFF1F4F9;
            textSecondary = 0xFFA3ADC2;
            accent = 0xFF7AA7F7;
            accentText = 0xFF0E1A2E;
            accentSoft = 0xFF20314F;
            ok = 0xFF66BB6A;
            okSoft = 0xFF1A3321;
            warn = 0xFFFFB74D;
            warnSoft = 0xFF3A2A14;
            bad = 0xFFEF5350;
            badSoft = 0xFF3B1B1B;
            ripple = 0x26FFFFFF;
        } else {
            bg = 0xFFF4F5F9;
            surface = 0xFFFFFFFF;
            surfaceAlt = 0xFFEBEEF5;
            border = 0xFFDCE1EC;
            divider = 0xFFE9ECF3;
            textPrimary = 0xFF141821;
            textSecondary = 0xFF566074;
            accent = 0xFF2F5D9F;
            accentText = 0xFFFFFFFF;
            accentSoft = 0xFFE3ECFA;
            ok = 0xFF1B7A34;
            okSoft = 0xFFE4F4E8;
            warn = 0xFFB85400;
            warnSoft = 0xFFFCEEE1;
            bad = 0xFFC62828;
            badSoft = 0xFFFBE7E7;
            ripple = 0x1A000000;
        }
    }

    public int dp(float v) {
        return Math.round(v * d);
    }

    public GradientDrawable rounded(int fill, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(radiusDp));
        gd.setColor(fill);
        if (strokeDp > 0f && strokeColor != Color.TRANSPARENT) {
            gd.setStroke(Math.max(1, dp(strokeDp)), strokeColor);
        }
        return gd;
    }

    public RippleDrawable rippleRounded(int fill, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable content = rounded(fill, radiusDp, strokeColor, strokeDp);
        GradientDrawable mask = rounded(0xFFFFFFFF, radiusDp, Color.TRANSPARENT, 0f);
        return new RippleDrawable(ColorStateList.valueOf(ripple), content, mask);
    }
}
