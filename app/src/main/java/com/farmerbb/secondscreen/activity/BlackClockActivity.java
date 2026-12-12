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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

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
    private GestureDetector gestureDetector;

    private final BroadcastReceiver finishReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(Color.BLACK));
        if (android.os.Build.VERSION.SDK_INT >= 30)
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
        hint.setText("上にスワイプで戻る");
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
                        if (e1 != null && e2 != null
                                && e1.getY() - e2.getY() > 150
                                && velocityY < -300) {
                            finish();
                            return true;
                        }
                        return false;
                    }
                });

        if (android.os.Build.VERSION.SDK_INT >= 33)
            registerReceiver(finishReceiver, new IntentFilter(ACTION_FINISH),
                    Context.RECEIVER_NOT_EXPORTED);
        else
            registerReceiver(finishReceiver, new IntentFilter(ACTION_FINISH));
    }

    private void hideSystemUi() {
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
            String date = new SimpleDateFormat("M月d日 EEEE", Locale.JAPANESE)
                    .format(new Date());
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
        try {
            unregisterReceiver(finishReceiver);
        } catch (IllegalArgumentException ignored) {}
        super.onDestroy();
    }
}
