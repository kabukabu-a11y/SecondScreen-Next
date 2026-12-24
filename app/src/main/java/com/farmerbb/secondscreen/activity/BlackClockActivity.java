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

package com.farmerbb.secondscreen.activity;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import com.farmerbb.secondscreen.R;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

// Fork: black screen UI for the built-in panel while an external display
// is connected. Pure black (OLED pixels off) at minimum brightness.
// Tap shows a simple clock; swipe up exits back to the normal screen.
// The clock hides itself again after a few seconds.
public final class BlackClockActivity extends Activity {

    public static final String ACTION_FINISH =
            "com.kabukabu.secondscreen.BLACK_CLOCK_FINISH";
    private static final long CLOCK_TIMEOUT_MS = 10000;

    private LinearLayout clockLayout;
    private TextView dateView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideClock = () -> setClockVisible(false);
    private final Random random = new Random();
    // Burn-in protection: shift the clock by a few dp every minute.
    private final Runnable pixelShift = new Runnable() {
        @Override
        public void run() {
            if (clockLayout != null) {
                float density = getResources().getDisplayMetrics().density;
                clockLayout.setTranslationX((random.nextInt(17) - 8) * density);
                clockLayout.setTranslationY((random.nextInt(17) - 8) * density);
            }
            handler.postDelayed(this, 60_000);
        }
    };
    private GestureDetector gestureDetector;
    private boolean remoteInput;
    private DisplayManager.DisplayListener displayListener;

    private final BroadcastReceiver finishReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.farmerbb.secondscreen.util.ForkFeatures.cancelPendingBlackDelay("clock-create");

        remoteInput = com.farmerbb.secondscreen.util.ForkFeatures.preferRemoteInput(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        if (remoteInput) {
            // kabu.16, input target = remote (mouse):
            // 1) Not focusable: a focused window here made the built-in
            //    panel the top-focused display, so remote keys and the mouse
            //    pointer went to this black screen instead of the TV.
            //    Touches (tap for clock, swipe up) still arrive.
            // 2) System bars stay "visible" (black, dark icons) instead of
            //    hidden: hidden bars put the input system into lights-out,
            //    which shortens the pointer inactivity timeout to ~3 s, so
            //    the mouse pointer kept disappearing between presses.
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            getWindow().setStatusBarColor(Color.BLACK);
            getWindow().setNavigationBarColor(Color.BLACK);
        }
        getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(Color.BLACK));
        if (android.os.Build.VERSION.SDK_INT >= 30 && !remoteInput)
            getWindow().setDecorFitsSystemWindows(false);
        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.screenBrightness = 0.01f;
        if (android.os.Build.VERSION.SDK_INT >= 28)
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(params);
        hideSystemUi();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.BLACK);

        clockLayout = new LinearLayout(this);
        clockLayout.setOrientation(LinearLayout.VERTICAL);
        clockLayout.setGravity(Gravity.CENTER);
        clockLayout.setVisibility(View.INVISIBLE);

        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        clock.setTextSize(72);
        clock.setTextColor(Color.rgb(160, 160, 160));
        clock.setGravity(Gravity.CENTER);
        clockLayout.addView(clock);

        dateView = new TextView(this);
        dateView.setTextSize(18);
        dateView.setTextColor(Color.rgb(110, 110, 110));
        dateView.setGravity(Gravity.CENTER);
        clockLayout.addView(dateView);

        TextView hint = new TextView(this);
        hint.setText(R.string.fork_black_clock_hint);
        hint.setTextSize(14);
        hint.setTextColor(Color.rgb(80, 80, 80));
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, 48, 0, 0);
        clockLayout.addView(hint);

        root.addView(clockLayout);
        setContentView(root, new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT));

        gestureDetector = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDown(MotionEvent e) {
                        return true;
                    }

                    @Override
                    public boolean onSingleTapUp(MotionEvent e) {
                        setClockVisible(true);
                        return true;
                    }

                    @Override
                    public boolean onFling(MotionEvent e1, MotionEvent e2,
                                           float velocityX, float velocityY) {
                        float density = getResources().getDisplayMetrics().density;
                        if (e1 != null && e2 != null
                                && e1.getY() - e2.getY() > 80 * density
                                && velocityY < -300 * density) {
                            finish();
                            return true;
                        }
                        return false;
                    }
                });

        handler.postDelayed(pixelShift, 60_000);

        if (android.os.Build.VERSION.SDK_INT >= 33)
            registerReceiver(finishReceiver, new IntentFilter(ACTION_FINISH),
                    Context.RECEIVER_NOT_EXPORTED);
        else
            registerReceiver(finishReceiver, new IntentFilter(ACTION_FINISH));

        // kabu.17: a disconnect right after connect sends ACTION_FINISH
        // before this receiver exists, which left the black screen on the
        // panel with no display attached. Check once more here.
        DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        if (com.farmerbb.secondscreen.service.DisplayConnectionService
                .countExternalDisplays(dm) == 0) {
            finish();
            return;
        }
        if (dm != null) {
            displayListener = new DisplayManager.DisplayListener() {
                @Override public void onDisplayAdded(int displayId) {}
                @Override public void onDisplayChanged(int displayId) {}
                @Override public void onDisplayRemoved(int displayId) {
                    if (com.farmerbb.secondscreen.service.DisplayConnectionService
                            .countExternalDisplays(dm) == 0)
                        handler.post(() -> finish());
                }
            };
            dm.registerDisplayListener(displayListener, handler);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        if (com.farmerbb.secondscreen.service.DisplayConnectionService
                .countExternalDisplays(dm) == 0)
            finish();
    }

    private void hideSystemUi() {
        if (remoteInput) {
            // Keep bars shown but unobtrusive (dark icons on black).
            int flags = 0;
            if (android.os.Build.VERSION.SDK_INT >= 23)
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (android.os.Build.VERSION.SDK_INT >= 26)
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            getWindow().getDecorView().setSystemUiVisibility(flags);
            return;
        }
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void setClockVisible(boolean visible) {
        handler.removeCallbacks(hideClock);
        if (visible) {
            String date = DateFormat.getDateInstance(DateFormat.FULL,
                    Locale.getDefault()).format(new Date());
            BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
            int level = bm != null
                    ? bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    : -1;
            dateView.setText(level >= 0 ? date + "  ·  " + level + "%" : date);
            clockLayout.setVisibility(View.VISIBLE);
            handler.postDelayed(hideClock, CLOCK_TIMEOUT_MS);
        } else {
            clockLayout.setVisibility(View.INVISIBLE);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return gestureDetector.onTouchEvent(event) || super.onTouchEvent(event);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus)
            hideSystemUi();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(hideClock);
        handler.removeCallbacks(pixelShift);
        if (displayListener != null) {
            DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
            if (dm != null) dm.unregisterDisplayListener(displayListener);
            displayListener = null;
        }
        try {
            unregisterReceiver(finishReceiver);
        } catch (IllegalArgumentException ignored) {}
        com.farmerbb.secondscreen.util.ForkFeatures.cancelPendingBlackDelay("clock-destroy");
        super.onDestroy();
    }
}
