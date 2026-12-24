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

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.util.ForkFeatures;

// Short-lived foreground service that toggles black mode (built-in panel
// power), ends TV mode, toggles the USB dongle daemon, and runs the black
// watchdog tick. Invoked from notification actions / QS tile / alarms via
// PendingIntent.getForegroundService, so it must promote itself to
// foreground immediately on start.
public final class BlackModeService extends Service {

    public static final String ACTION_TOGGLE = "com.kabukabu.secondscreen.BLACK_TOGGLE";
    public static final String ACTION_ON = "com.kabukabu.secondscreen.BLACK_ON";
    public static final String ACTION_OFF = "com.kabukabu.secondscreen.BLACK_OFF";
    public static final String ACTION_TV_OFF = "com.kabukabu.secondscreen.TV_OFF";
    public static final String ACTION_DONGLE_TOGGLE = "com.kabukabu.secondscreen.DONGLE_TOGGLE";
    public static final String ACTION_CHECK = "com.kabukabu.secondscreen.BLACK_CHECK";
    private static final int FG_NOTIFICATION_ID = 4;
    private volatile int latestStartId = 0;

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Promote to foreground right away: started via
        // getForegroundService PendingIntents, which require this within
        // a few seconds or the system kills the app process.
        try {
            String channelId = "fork_tv_mode";
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationManager nm = (NotificationManager)
                        getSystemService(NOTIFICATION_SERVICE);
                if (nm != null)
                    nm.createNotificationChannel(new NotificationChannel(channelId,
                            getString(R.string.fork_tv_notification_channel),
                            NotificationManager.IMPORTANCE_LOW));
            }
            startForeground(FG_NOTIFICATION_ID,
                    new NotificationCompat.Builder(this, channelId)
                            .setSmallIcon(R.drawable.ic_action_dock)
                            .setContentTitle(getString(R.string.fork_tv_notification_title))
                            .setContentText(getString(R.string.fork_tv_notification_updating))
                            .setPriority(NotificationCompat.PRIORITY_MIN)
                            .setSilent(true)
                            .setOngoing(true)
                            .setShowWhen(false)
                            .build());
        } catch (Throwable t) {
            android.util.Log.w(ForkFeatures.TAG, "BlackModeService startForeground failed", t);
        }
        latestStartId = startId;
        String action = intent != null ? intent.getAction() : null;
        // kabu.19: re-arm the watchdog immediately on a check tick,
        // before the serialized work, so the chain survives this
        // process being killed while root commands run.
        if (ACTION_CHECK.equals(action)) {
            try {
                ForkFeatures.scheduleBlackWatchdog(getApplicationContext());
            } catch (Throwable t) {
                android.util.Log.w(ForkFeatures.TAG, "watchdog re-arm failed", t);
            }
        }
        // Use the application context (this service may be destroyed while
        // the root commands run) and only stop after the work completes.
        final android.content.Context appContext = getApplicationContext();
        ForkFeatures.runSerialized(() -> {
            try {
                if (ACTION_ON.equals(action))
                    ForkFeatures.setBlackMode(appContext, true, true);
                else if (ACTION_OFF.equals(action))
                    ForkFeatures.setBlackMode(appContext, false, true);
                else if (ACTION_TV_OFF.equals(action))
                    ForkFeatures.endTvMode(appContext);
                else if (ACTION_DONGLE_TOGGLE.equals(action))
                    ForkFeatures.toggleUsbDongle(appContext);
                else if (ACTION_CHECK.equals(action))
                    ForkFeatures.blackWatchdogTick(appContext);
                else
                    ForkFeatures.setBlackMode(appContext,
                            !ForkFeatures.blackModeNeedsRestore(appContext), true);
                ForkFeatures.updateTvNotification(appContext);
            } finally {
                if (startId == latestStartId) {
                    try {
                        stopForeground(STOP_FOREGROUND_REMOVE);
                    } catch (Throwable ignored) {}
                    stopSelfResult(startId);
                }
            }
        });
        return START_NOT_STICKY;
    }
}
