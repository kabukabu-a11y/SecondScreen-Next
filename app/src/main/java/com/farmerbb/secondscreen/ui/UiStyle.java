/* Copyright 2026 kabukabu (fork additions)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.farmerbb.secondscreen.ui;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.farmerbb.secondscreen.R;
import com.qmdeve.liquidglass.widget.LiquidGlassView;

// OriginOS-MEMC v1.18 aligned visual helpers: palette (Dynamic Color on API 31+),
// rounded cards, ripple drawables, press-scale animation, edge-to-edge insets,
// and real LiquidGlassView creation (runtime-gated to API 33+ with translucent fallback).
public final class UiStyle {

    private static final DecelerateInterpolator PRESS_DOWN = new DecelerateInterpolator(1.6f);
    private static final OvershootInterpolator PRESS_UP = new OvershootInterpolator(1.4f);

    public static final class Palette {
        public final int bg;
        public final int card;
        public final int cardAlt;
        public final int primary;
        public final int onPrimary;
        public final int primaryContainer;
        public final int onPrimaryContainer;
        public final int text;
        public final int textSub;
        public final int outline;
        public final int danger;
        public final int ok;
        public final boolean dark;

        Palette(int bg, int card, int cardAlt, int primary, int onPrimary,
                int primaryContainer, int onPrimaryContainer, int text, int textSub,
                int outline, int danger, int ok, boolean dark) {
            this.bg = bg;
            this.card = card;
            this.cardAlt = cardAlt;
            this.primary = primary;
            this.onPrimary = onPrimary;
            this.primaryContainer = primaryContainer;
            this.onPrimaryContainer = onPrimaryContainer;
            this.text = text;
            this.textSub = textSub;
            this.outline = outline;
            this.danger = danger;
            this.ok = ok;
            this.dark = dark;
        }
    }

    private UiStyle() {}

    public static int dp(Context context, float dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    public static boolean isDark(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public static int alpha(int color, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (color & 0x00FFFFFF);
    }

    public static int blend(int a, int b, float t) {
        int r = (int) (((a >> 16) & 0xFF) * (1f - t) + ((b >> 16) & 0xFF) * t);
        int g = (int) (((a >> 8) & 0xFF) * (1f - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) ((a & 0xFF) * (1f - t) + (b & 0xFF) * t);
        return (0xFF << 24) | (r << 16) | (g << 8) | bl;
    }

    public static Palette palette(Context context) {
        boolean dark = isDark(context);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                if (dark) {
                    return new Palette(
                            context.getColor(android.R.color.system_neutral1_900),
                            context.getColor(android.R.color.system_neutral1_800),
                            context.getColor(android.R.color.system_neutral2_800),
                            context.getColor(android.R.color.system_accent1_200),
                            context.getColor(android.R.color.system_accent1_800),
                            context.getColor(android.R.color.system_accent1_700),
                            context.getColor(android.R.color.system_accent1_100),
                            context.getColor(android.R.color.system_neutral1_50),
                            context.getColor(android.R.color.system_neutral2_200),
                            context.getColor(android.R.color.system_neutral2_600),
                            0xFFF2B8B5,
                            0xFF9BD8A8,
                            true);
                } else {
                    return new Palette(
                            context.getColor(android.R.color.system_neutral1_50),
                            Color.WHITE,
                            context.getColor(android.R.color.system_neutral2_100),
                            context.getColor(android.R.color.system_accent1_600),
                            Color.WHITE,
                            context.getColor(android.R.color.system_accent1_100),
                            context.getColor(android.R.color.system_accent1_900),
                            context.getColor(android.R.color.system_neutral1_900),
                            context.getColor(android.R.color.system_neutral2_700),
                            context.getColor(android.R.color.system_neutral2_300),
                            0xFFB3261E,
                            0xFF1E7A34,
                            false);
                }
            } catch (Throwable ignored) {}
        }
        return new Palette(
                ContextCompat.getColor(context, R.color.window_background),
                ContextCompat.getColor(context, R.color.card_background),
                ContextCompat.getColor(context, R.color.card_alt),
                ContextCompat.getColor(context, R.color.primary),
                ContextCompat.getColor(context, R.color.on_primary),
                ContextCompat.getColor(context, R.color.primary_container),
                ContextCompat.getColor(context, R.color.on_primary_container),
                ContextCompat.getColor(context, R.color.text_color_primary),
                ContextCompat.getColor(context, R.color.text_color_secondary),
                ContextCompat.getColor(context, R.color.outline),
                ContextCompat.getColor(context, R.color.danger),
                ContextCompat.getColor(context, R.color.ok),
                dark);
    }

    public static GradientDrawable roundBg(Context context, int color, float radiusDp, int strokeColor) {
        return roundBg(context, color, radiusDp, strokeColor,
                strokeColor != 0 ? Math.max(1, dp(context, 1)) : 0);
    }

    public static GradientDrawable roundBg(Context context, int color, float radiusDp,
                                           int strokeColor, int strokeWidthPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(context, radiusDp));
        d.setColor(color);
        if (strokeColor != 0 && strokeWidthPx > 0)
            d.setStroke(strokeWidthPx, strokeColor);
        return d;
    }

    public static RippleDrawable rippleBg(Context context, int color, float radiusDp, int strokeColor, int rippleColor) {
        return new RippleDrawable(
                ColorStateList.valueOf(rippleColor),
                roundBg(context, color, radiusDp, strokeColor),
                roundBg(context, Color.WHITE, radiusDp, 0));
    }

    // Focus-visible ripple selector for D-pad / TV navigation. Touch interaction
    // stays visually identical to rippleBg() because state_focused is inactive in touch mode.
    public static StateListDrawable focusableRippleBg(Context context, int bgColor, float radiusDp,
                                                      int strokeColor, int focusStrokeColor,
                                                      int focusBgColor, int rippleColor) {
        StateListDrawable states = new StateListDrawable();
        int focusStrokeW = Math.max(2, dp(context, 2.5f));
        RippleDrawable focused = new RippleDrawable(
                ColorStateList.valueOf(rippleColor),
                roundBg(context, focusBgColor, radiusDp, focusStrokeColor, focusStrokeW),
                roundBg(context, Color.WHITE, radiusDp, 0));
        RippleDrawable normal = rippleBg(context, bgColor, radiusDp, strokeColor, rippleColor);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    public static StateListDrawable focusableCardBg(Context context, Palette pal, int bgColor,
                                                    float radiusDp, int strokeColor) {
        int base = (bgColor == Color.TRANSPARENT) ? pal.card : bgColor;
        int focusBg = blend(base, pal.primary, pal.dark ? 0.22f : 0.12f);
        if (bgColor == Color.TRANSPARENT)
            focusBg = alpha(focusBg, pal.dark ? 180 : 210);
        return focusableRippleBg(context, bgColor, radiusDp, strokeColor,
                pal.primary, focusBg, alpha(pal.primary, 40));
    }

    public static void attachFocusScale(View view) {
        if (view == null)
            return;
        view.setOnFocusChangeListener((v, hasFocus) -> {
            v.animate().cancel();
            v.animate().scaleX(hasFocus ? 1.02f : 1f).scaleY(hasFocus ? 1.02f : 1f)
                    .setDuration(120).setInterpolator(PRESS_DOWN).start();
        });
    }

    public static RippleDrawable cardRipple(Context context, Palette pal, float radiusDp) {
        return rippleBg(context, pal.card, radiusDp, alpha(pal.outline, 90), alpha(pal.primary, 40));
    }

    // Subtle GPU press scale animation (60fps-friendly; does not consume clicks).
    public static void attachPressScale(View view) {
        if (view == null)
            return;
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().cancel();
                    v.animate().scaleX(0.97f).scaleY(0.97f)
                            .setDuration(110).setInterpolator(PRESS_DOWN).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().cancel();
                    v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(190).setInterpolator(PRESS_UP).start();
                    break;
            }
            return false;
        });
    }

    // Entrance fade + slight upward settle for visible cards.
    public static void animateCardEnter(View view, int index) {
        if (view == null)
            return;
        view.setAlpha(0f);
        view.setTranslationY(dp(view.getContext(), 14));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(Math.min(index, 6) * 35L)
                .setDuration(240)
                .setInterpolator(PRESS_DOWN)
                .start();
    }

    // Edge-to-edge helper safe for AppCompatActivity with ActionBar:
    // keeps the ActionBar below the status bar / display cutout while letting
    // the body draw edge-to-edge behind the gesture navigation bar.
    public interface BottomInsetListener {
        void onBottomInset(int bottomInsetPx);
    }

    public interface ImeVisibilityListener {
        void onImeVisibilityChanged(boolean imeVisible);
    }

    public static void applyEdgeToEdge(AppCompatActivity activity, BottomInsetListener bottomListener) {
        applyEdgeToEdge(activity, bottomListener, null);
    }

    public static void applyEdgeToEdge(AppCompatActivity activity,
                                       BottomInsetListener bottomListener,
                                       ImeVisibilityListener imeListener) {
        Window window = activity.getWindow();
        if (window == null)
            return;
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
        }
        boolean lightIcons = !isDark(activity);
        View decor = window.getDecorView();
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, decor);
        if (controller != null) {
            controller.setAppearanceLightStatusBars(lightIcons);
            controller.setAppearanceLightNavigationBars(lightIcons);
        }
        View target = activity.findViewById(androidx.appcompat.R.id.action_bar_root);
        if (target == null)
            target = activity.findViewById(android.R.id.content);
        if (target == null)
            return;
        final View insetView = target;
        ViewCompat.setOnApplyWindowInsetsListener(insetView, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, ime.bottom);
            if (imeListener != null)
                imeListener.onImeVisibilityChanged(ime.bottom > bars.bottom);
            if (bottomListener != null)
                bottomListener.onBottomInset(Math.max(0, bars.bottom - ime.bottom));
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(insetView);
    }

    // Creates a real LiquidGlassView on Android 13+ (API 33+) or a translucent
    // rounded fallback View on API 24-32. Caller must keep any interactive label
    // layer at a strictly higher elevation (e.g. glass=8dp, content=9dp).
    public static View createGlassSurface(Context context, ViewGroup sampleSource,
                                          Palette pal, float cornerRadiusDp, boolean pill) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                LiquidGlassView glass = new LiquidGlassView(context);
                glass.setCornerRadius(dp(context, cornerRadiusDp));
                int tintColor = pill ? (pal.dark ? Color.WHITE : pal.primary) : pal.card;
                glass.setTintColorRed(((tintColor >> 16) & 0xFF) / 255f);
                glass.setTintColorGreen(((tintColor >> 8) & 0xFF) / 255f);
                glass.setTintColorBlue((tintColor & 0xFF) / 255f);
                if (pill) {
                    glass.setTintAlpha(pal.dark ? 0.12f : 0.16f);
                    glass.setBlurRadius(12f);
                    glass.setRefractionHeight(dp(context, 14));
                    glass.setRefractionOffset(-dp(context, 20));
                    glass.setDispersion(0.2f);
                } else {
                    glass.setTintAlpha(pal.dark ? 0.54f : 0.66f);
                    glass.setBlurRadius(24f);
                    glass.setRefractionHeight(dp(context, 16));
                    glass.setRefractionOffset(-dp(context, 24));
                    glass.setDispersion(0.15f);
                    glass.setElevation(dp(context, 8));
                }
                glass.setClickable(false);
                glass.setFocusable(false);
                if (sampleSource != null) {
                    sampleSource.post(() -> {
                        try {
                            glass.bind(sampleSource);
                        } catch (Throwable ignored) {}
                    });
                }
                return glass;
            } catch (Throwable ignored) {}
        }
        View fallback = new View(context);
        if (pill) {
            fallback.setBackground(roundBg(context,
                    blend(pal.primaryContainer, pal.primary, pal.dark ? 0.1f : 0.04f),
                    cornerRadiusDp, 0));
        } else {
            fallback.setBackground(roundBg(context,
                    alpha(blend(pal.card, pal.primary, 0.06f), pal.dark ? 228 : 236),
                    cornerRadiusDp, alpha(pal.outline, 130)));
            fallback.setElevation(dp(context, 8));
        }
        fallback.setClickable(false);
        fallback.setFocusable(false);
        return fallback;
    }

    // Large-screen cap (Android 16/17 sw600dp+): keeps cards readable by capping
    // content column width at maxWidthDp and centering inside parent FrameLayout.
    public static void applyMaxWidthCentered(Context context, View view, int maxWidthDp) {
        if (view == null)
            return;
        int swDp = context.getResources().getConfiguration().smallestScreenWidthDp;
        ViewGroup.LayoutParams raw = view.getLayoutParams();
        if (raw instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) raw;
            lp.width = swDp >= 600 ? dp(context, maxWidthDp) : ViewGroup.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            view.setLayoutParams(lp);
        }
    }

    public static boolean isLargeScreen(Activity activity) {
        return activity != null
                && activity.getResources().getConfiguration().smallestScreenWidthDp >= 600;
    }

    // Returns true when this UI context is shown on a TV / leanback / external display,
    // so 10-foot sizing applies without altering the built-in phone UI.
    public static boolean isTvUi(Context context) {
        if (context == null)
            return false;
        Configuration cfg = context.getResources().getConfiguration();
        if ((cfg.uiMode & Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION)
            return true;
        PackageManager pm = context.getPackageManager();
        if (pm != null && (pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION)))
            return true;
        return isOnExternalDisplay(context);
    }

    public static boolean isOnExternalDisplay(Context context) {
        if (context == null)
            return false;
        Display d = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                d = context.getDisplay();
            } catch (UnsupportedOperationException ignored) {}
        }
        if (d == null) {
            try {
                WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null)
                    d = wm.getDefaultDisplay();
            } catch (Throwable ignored) {}
        }
        return d != null && d.getDisplayId() != Display.DEFAULT_DISPLAY;
    }

    public static float tvSp(Context context, float normalSp) {
        return isTvUi(context) ? normalSp * 1.2f : normalSp;
    }

    public static int tvDp(Context context, float normalDp) {
        return dp(context, isTvUi(context) ? normalDp * 1.2f : normalDp);
    }
}
