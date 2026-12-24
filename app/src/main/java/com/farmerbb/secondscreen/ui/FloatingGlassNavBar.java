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

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

// OriginOS-MEMC v1.18 aligned floating liquid-glass navigation bar:
// - Real QmDeve LiquidGlassView (API 33+) for bar body + sliding indicator pill
//   with translucent fallback on API 24-32
// - Critically damped spring physics (stiffness 1000) with velocity squash,
//   press lift, and sideways finger drag tracking across the 3 tabs
// - Keeps label/indicator layer strictly above glass body (elevation 9dp > 8dp)
public final class FloatingGlassNavBar extends FrameLayout {

    public static final class TabItem {
        public final int iconRes;
        public final String label;

        public TabItem(int iconRes, String label) {
            this.iconRes = iconRes;
            this.label = label;
        }
    }

    public interface OnTabSelectedListener {
        void onTabSelected(int index);
    }

    private final UiStyle.Palette pal;
    private final List<LinearLayout> tabContainers = new ArrayList<>();
    private final List<ImageView> tabIcons = new ArrayList<>();
    private final List<TextView> tabLabels = new ArrayList<>();
    private final FrameLayout navLayer;
    private final View indicator;

    private OnTabSelectedListener listener;
    private int currentTab = 0;

    // Spring state (ported from OriginOS-MEMC)
    private float navPos = 0f;
    private float navVel = 0f;
    private float navTarget = 0f;
    private float navPress = 1f;
    private float navPressVel = 0f;
    private float navPressTarget = 1f;
    private boolean navSpringRunning = false;
    private boolean navDragging = false;
    private boolean navInit = false;
    private float downX = 0f;
    private float lastX = 0f;

    public FloatingGlassNavBar(Context context, ViewGroup sampleSource, List<TabItem> items) {
        super(context);
        this.pal = UiStyle.palette(context);

        setClipChildren(false);
        setClipToPadding(false);

        View glassBg = UiStyle.createGlassSurface(context, sampleSource, pal, 33f, false);
        addView(glassBg, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        navLayer = new FrameLayout(context);
        navLayer.setElevation(UiStyle.dp(context, 9));
        navLayer.setClipChildren(false);
        navLayer.setClipToPadding(false);

        boolean tvUi = UiStyle.isTvUi(context);
        indicator = UiStyle.createGlassSurface(context, sampleSource, pal, 28f, true);
        LayoutParams indLp = new LayoutParams(0, UiStyle.dp(context, tvUi ? 70 : 58));
        indLp.topMargin = UiStyle.dp(context, 4);
        navLayer.addView(indicator, indLp);

        LinearLayout navRow = new LinearLayout(context);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);

        for (int i = 0; i < items.size(); i++) {
            TabItem item = items.get(i);
            final int tabIdx = i;
            LinearLayout cell = new LinearLayout(context);
            cell.setId(View.generateViewId());
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setFocusable(true);
            cell.setFocusableInTouchMode(false);
            // Keep clickable=false so touch drags/taps still go through navLayer's OnTouchListener.
            cell.setClickable(false);
            cell.setPadding(UiStyle.dp(context, 4), UiStyle.dp(context, 4),
                    UiStyle.dp(context, 4), UiStyle.dp(context, 4));

            ImageView icon = new ImageView(context);
            icon.setImageResource(item.iconRes);
            icon.setImageTintList(ColorStateList.valueOf(pal.textSub));
            int iconDp = tvUi ? 24 : 20;
            cell.addView(icon, new LinearLayout.LayoutParams(
                    UiStyle.dp(context, iconDp), UiStyle.dp(context, iconDp)));

            TextView tv = new TextView(context);
            tv.setText(item.label);
            tv.setTextSize(tvUi ? 13.5f : 11.5f);
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tvLp.topMargin = UiStyle.dp(context, 2);
            cell.addView(tv, tvLp);

            cell.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN
                        && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                        || keyCode == KeyEvent.KEYCODE_ENTER
                        || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                        || keyCode == KeyEvent.KEYCODE_SPACE)) {
                    selectTab(tabIdx, true);
                    return true;
                }
                return false;
            });
            cell.setOnFocusChangeListener((v, hasFocus) -> styleTabFocus(tabIdx, hasFocus));

            tabContainers.add(cell);
            tabIcons.add(icon);
            tabLabels.add(tv);
            navRow.addView(cell, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }

        for (int i = 0; i < tabContainers.size(); i++) {
            LinearLayout cell = tabContainers.get(i);
            int leftId = tabContainers.get(Math.max(0, i - 1)).getId();
            int rightId = tabContainers.get(Math.min(tabContainers.size() - 1, i + 1)).getId();
            cell.setNextFocusLeftId(leftId);
            cell.setNextFocusRightId(rightId);
        }

        navLayer.addView(navRow, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        navLayer.setOnTouchListener((v, e) -> {
            int count = tabLabels.size();
            float tabW = count == 0 ? 0f : (float) v.getWidth() / count;
            if (tabW <= 0f)
                return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    lastX = e.getX();
                    navDragging = false;
                    navPressTarget = 1.06f;
                    startSpring();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    lastX = e.getX();
                    if (!navDragging && Math.abs(e.getX() - downX) > touchSlop)
                        navDragging = true;
                    if (navDragging) {
                        float raw = e.getX() / tabW - 0.5f;
                        navTarget = Math.max(0f, Math.min(count - 1f, raw));
                        startSpring();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    navPressTarget = 1f;
                    int idx;
                    if (!navDragging) {
                        idx = Math.max(0, Math.min(count - 1, (int) (downX / tabW)));
                    } else {
                        navDragging = false;
                        idx = Math.max(0, Math.min(count - 1, Math.round(lastX / tabW - 0.5f)));
                    }
                    if (idx != currentTab) {
                        selectTab(idx, true);
                    } else {
                        navTarget = currentTab;
                        startSpring();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    navPressTarget = 1f;
                    navDragging = false;
                    navTarget = currentTab;
                    startSpring();
                    return true;
                default:
                    return false;
            }
        });

        navLayer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if (r - l != orr - ol)
                layoutIndicator();
        });

        addView(navLayer, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        styleTabItems(0);
    }

    public void setOnTabSelectedListener(OnTabSelectedListener listener) {
        this.listener = listener;
    }

    public int getCurrentTab() {
        return currentTab;
    }

    public void selectTab(int index, boolean notifyListener) {
        int count = tabLabels.size();
        if (count == 0)
            return;
        int clamped = Math.max(0, Math.min(count - 1, index));
        boolean changed = clamped != currentTab;
        currentTab = clamped;
        styleTabItems(clamped);
        navTarget = clamped;
        if (!navInit) {
            navInit = true;
            navPos = navTarget;
            navVel = 0f;
            navLayer.post(this::layoutIndicator);
        } else {
            startSpring();
        }
        if (notifyListener && changed && listener != null) {
            listener.onTabSelected(clamped);
        }
    }

    private void styleTabItems(int selected) {
        for (int i = 0; i < tabLabels.size(); i++) {
            boolean active = (i == selected);
            TextView tv = tabLabels.get(i);
            ImageView icon = tabIcons.get(i);
            LinearLayout cell = tabContainers.get(i);

            int fg = active ? pal.onPrimaryContainer : pal.textSub;
            tv.setTextColor(fg);
            tv.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            icon.setImageTintList(ColorStateList.valueOf(fg));
            cell.setAlpha(active || cell.isFocused() ? 1f : 0.82f);
            float scale = cell.isFocused() ? 1.07f : (active ? 1.04f : 1f);
            cell.setScaleX(scale);
            cell.setScaleY(scale);
        }
    }

    private void styleTabFocus(int index, boolean hasFocus) {
        if (index < 0 || index >= tabContainers.size())
            return;
        Context ctx = getContext();
        LinearLayout cell = tabContainers.get(index);
        if (hasFocus) {
            int fill = UiStyle.alpha(pal.primary, pal.dark ? 54 : 32);
            cell.setBackground(UiStyle.roundBg(ctx, fill, 26f,
                    pal.primary, UiStyle.dp(ctx, 2.5f)));
        } else {
            cell.setBackground(null);
        }
        styleTabItems(currentTab);
    }

    private void layoutIndicator() {
        int count = tabLabels.size();
        if (count == 0 || navLayer.getWidth() <= 0)
            return;
        Context ctx = getContext();
        float tabW = (float) navLayer.getWidth() / count;
        int w = Math.max(0, Math.round(tabW - UiStyle.dp(ctx, 8)));
        LayoutParams lp = (LayoutParams) indicator.getLayoutParams();
        if (lp.width != w) {
            lp.width = w;
            indicator.setLayoutParams(lp);
        }
        indicator.setTranslationX(tabW * navPos + UiStyle.dp(ctx, 4));
        float vNorm = Math.abs(navVel * tabW) / 8000f;
        float termX = Math.min(0.2f, vNorm * 0.75f);
        float termY = Math.min(0.2f, vNorm * 0.25f);
        indicator.setScaleX(navPress / (1f - termX));
        indicator.setScaleY(navPress * (1f - termY));
    }

    private void startSpring() {
        if (navSpringRunning)
            return;
        navSpringRunning = true;
        final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
            private long lastNs = 0L;

            @Override
            public void doFrame(long frameTimeNs) {
                if (!isAttachedToWindow()) {
                    navSpringRunning = false;
                    return;
                }
                float dt = lastNs == 0L ? 1f / 60f
                        : Math.max(0.001f, Math.min(1f / 30f, (frameTimeNs - lastNs) / 1e9f));
                lastNs = frameTimeNs;

                int steps = 4;
                float h = dt / steps;
                for (int s = 0; s < steps; s++) {
                    float accel = 1000f * (navTarget - navPos) - 63.25f * navVel;
                    navVel += accel * h;
                    navPos += navVel * h;
                    float pAccel = 250f * (navPressTarget - navPress) - 20.5f * navPressVel;
                    navPressVel += pAccel * h;
                    navPress += navPressVel * h;
                }
                int maxIdx = Math.max(0, tabLabels.size() - 1);
                navPos = Math.max(-0.25f, Math.min(maxIdx + 0.25f, navPos));
                layoutIndicator();
                int nearest = Math.max(0, Math.min(maxIdx, Math.round(navPos)));
                styleTabItems(nearest);

                boolean settled = Math.abs(navTarget - navPos) < 0.001f
                        && Math.abs(navVel) < 0.01f
                        && Math.abs(navPressTarget - navPress) < 0.001f
                        && Math.abs(navPressVel) < 0.01f;
                if (settled && !navDragging) {
                    navPos = navTarget;
                    navVel = 0f;
                    navPress = navPressTarget;
                    navPressVel = 0f;
                    layoutIndicator();
                    styleTabItems(currentTab);
                    navSpringRunning = false;
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
            }
        };
        Choreographer.getInstance().postFrameCallback(frame);
    }
}
