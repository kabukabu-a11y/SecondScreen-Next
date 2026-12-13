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
import android.content.Intent;
import android.os.IBinder;

import androidx.annotation.Nullable;

import com.farmerbb.secondscreen.util.ForkFeatures;

// Short-lived service that toggles black mode (built-in panel power) when
// invoked from a notification action.
public final class BlackModeService extends Service {

    public static final String ACTION_TOGGLE = "com.kabukabu.secondscreen.BLACK_TOGGLE";
    public static final String ACTION_ON = "com.kabukabu.secondscreen.BLACK_ON";
    public static final String ACTION_OFF = "com.kabukabu.secondscreen.BLACK_OFF";

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        // Use the application context (this service may be destroyed while
        // the root commands run) and only stop after the work completes.
        final android.content.Context appContext = getApplicationContext();
        ForkFeatures.runSerialized(() -> {
            if (ACTION_ON.equals(action))
                ForkFeatures.setBlackMode(appContext, true, true);
            else if (ACTION_OFF.equals(action))
                ForkFeatures.setBlackMode(appContext, false, true);
            else
                ForkFeatures.setBlackMode(appContext,
                        !ForkFeatures.isBlackModeActive(appContext), true);
            stopSelfResult(startId);
        });
        return START_NOT_STICKY;
    }
}
