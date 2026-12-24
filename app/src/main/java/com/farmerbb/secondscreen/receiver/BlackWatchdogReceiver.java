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

package com.farmerbb.secondscreen.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.farmerbb.secondscreen.util.ForkFeatures;

// Broadcast-based watchdog trigger for black mode recovery.
// Using PendingIntent.getBroadcast instead of getForegroundService avoids
// ForegroundServiceStartNotAllowedException / DidNotStartInTimeException
// when AlarmManager falls back to inexact allow-while-idle alarms on
// Android 12+ (where exact alarm permission may not be granted).
public final class BlackWatchdogReceiver extends BroadcastReceiver {

    public static final String ACTION_CHECK = "com.kabukabu.secondscreen.BLACK_WATCHDOG_CHECK";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_CHECK.equals(intent.getAction()))
            return;
        final Context appContext = context.getApplicationContext();
        if (!ForkFeatures.blackModeNeedsRestore(appContext))
            return;
        // Re-arm immediately before doing any blocking work so the 10-minute
        // chain survives process death.
        try {
            ForkFeatures.scheduleBlackWatchdog(appContext);
        } catch (Throwable t) {
            Log.w(ForkFeatures.TAG, "watchdog receiver re-arm failed", t);
        }
        final PendingResult pendingResult = goAsync();
        ForkFeatures.runSerialized(() -> {
            try {
                ForkFeatures.blackWatchdogTick(appContext);
            } catch (Throwable t) {
                Log.w(ForkFeatures.TAG, "watchdog receiver tick failed", t);
            } finally {
                try {
                    pendingResult.finish();
                } catch (Throwable ignored) {}
            }
        });
    }
}
