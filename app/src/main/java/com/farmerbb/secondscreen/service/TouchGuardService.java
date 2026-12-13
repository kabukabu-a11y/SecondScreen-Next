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

package com.farmerbb.secondscreen.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.Nullable;

import com.farmerbb.secondscreen.util.ForkFeatures;

// Fork: while black panel mode is on, the digitizer stays alive even though
// the panel is powered down, so pocket/hand touches can operate the phone
// blindly. This service puts a transparent full-screen overlay on the
// built-in display that absorbs all touches. Unlock by holding three
// fingers on the screen for two seconds (also restores the panel), or via
// the notification/tile toggle, disconnect, or the failsafe timer.
// Note: volume keys cannot be intercepted reliably without an accessibility
// service, so the three-finger hold is the hardware-free unlock gesture.
public final class TouchGuardService extends Service {

    private WindowManager windowManager;
    private View overlay;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable unlockRunnable;

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (overlay != null)
            return START_STICKY;
        // A sticky restart after the process was killed must not bring the
        // touch-absorbing overlay back once black mode is already off:
        // the panel would be lit but the phone could not be touched.
        if (!ForkFeatures.isBlackModeActive(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && !Settings.canDrawOverlays(this)) {
            Log.w(ForkFeatures.TAG, "touch guard: overlay permission not granted");
            stopSelf();
            return START_NOT_STICKY;
        }
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        overlay = new View(this);
        overlay.setBackgroundColor(Color.TRANSPARENT);
        overlay.setOnTouchListener((v, event) -> {
            handleTouch(event);
            return true; // absorb everything
        });

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        try {
            windowManager.addView(overlay, params);
            Log.i(ForkFeatures.TAG, "touch guard overlay shown");
        } catch (Throwable t) {
            Log.w(ForkFeatures.TAG, "touch guard overlay failed", t);
            overlay = null;
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private void handleTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (event.getPointerCount() >= 3
                && (action == MotionEvent.ACTION_POINTER_DOWN
                || action == MotionEvent.ACTION_DOWN)) {
            cancelUnlock();
            final Context appContext = getApplicationContext();
            unlockRunnable = () -> {
                Log.i(ForkFeatures.TAG, "touch guard: three-finger hold, unlocking");
                ForkFeatures.runSerialized(
                        () -> ForkFeatures.setBlackMode(appContext, false, true));
            };
            handler.postDelayed(unlockRunnable, 2000);
        } else if (action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_CANCEL
                || event.getPointerCount() < 3) {
            cancelUnlock();
        }
    }

    private void cancelUnlock() {
        if (unlockRunnable != null) {
            handler.removeCallbacks(unlockRunnable);
            unlockRunnable = null;
        }
    }

    @Override
    public void onDestroy() {
        cancelUnlock();
        if (overlay != null && windowManager != null) {
            try {
                windowManager.removeView(overlay);
            } catch (Throwable t) {
                Log.w(ForkFeatures.TAG, "touch guard overlay removal failed", t);
            }
            overlay = null;
        }
        super.onDestroy();
    }
}
