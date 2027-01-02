/* Copyright 2015 Braden Farmer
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
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import android.view.Display;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.activity.HdmiActivity;
import com.farmerbb.secondscreen.activity.MainActivity;
import com.farmerbb.secondscreen.activity.TurnOffActivity;
import com.farmerbb.secondscreen.support.ServiceBinder;
import com.farmerbb.secondscreen.support.ServiceInterface;
import com.farmerbb.secondscreen.util.ForkFeatures;
import com.farmerbb.secondscreen.util.U;

// This is a long-running service started if the "Enable auto-start" preference is set.
// It normally takes up around 2.5MB of memory and only actively runs whenever a display is
// connected or removed.
// When a display is connected, it will launch the HdmiActivity.  When a display is removed, and a
// profile is active, it will either launch the TurnOffService directly if the auto-start action is
// set to load the currently active profile, or it will launch the TurnOffActivity otherwise.
public final class DisplayConnectionService extends Service implements ServiceInterface {

    // IDs of real external displays seen as connected. Removing a virtual
    // display (screen recording, cast) must not run the disconnect hooks.
    private final java.util.Set<Integer> externalIds = new java.util.HashSet<>();

    DisplayManager.DisplayListener listener = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int displayId) {
            SharedPreferences prefCurrent = U.getPrefCurrent(DisplayConnectionService.this);
            DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
            Display added = dm != null ? dm.getDisplay(displayId) : null;

            try {
                // Fire for the first real external display. Virtual displays
                // (screen recording, cast, wireless debugging) and extra
                // monitors must not break detection, so judge by the added
                // display itself instead of array positions.
                if(isExternalDisplay(added))
                    externalIds.add(displayId);
                if(isExternalDisplay(added) && countExternalDisplays(dm) == 1) {
                    // Fork: keyboard/launcher/black-mode hooks on connect
                    ForkFeatures.onDisplayConnected(DisplayConnectionService.this, displayId);

                    if(prefCurrent.getBoolean("not_active", true)) {
                        SharedPreferences prefMain = U.getPrefMain(DisplayConnectionService.this);
                        String fullAutoProfile = prefMain.getBoolean(ForkFeatures.KEY_FULL_AUTO, false)
                                ? ForkFeatures.resolveFullAutoProfile(DisplayConnectionService.this, displayId)
                                : null;
                        if(fullAutoProfile != null) {
                            // Fork: fully automatic, load without confirmation
                            U.loadProfile(DisplayConnectionService.this, fullAutoProfile);
                        } else {
                            Intent hdmiIntent = new Intent(DisplayConnectionService.this, HdmiActivity.class);
                            hdmiIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(hdmiIntent);
                        }
                    }
                }
            } catch (ArrayIndexOutOfBoundsException e) { /* Gracefully fail */ }
        }

        @Override
        public void onDisplayChanged(int displayId) {}

        @Override
        public void onDisplayRemoved(int displayId) {
            Intent intent = new Intent();
            intent.setAction(U.SCREEN_DISCONNECT);
            LocalBroadcastManager.getInstance(DisplayConnectionService.this).sendBroadcast(intent);

            SharedPreferences prefCurrent = U.getPrefCurrent(DisplayConnectionService.this);
            DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);

            try {
                // The removed display is already gone from getDisplays();
                // "no external display remains" is the disconnect condition.
                boolean wasExternal = externalIds.remove(displayId);
                boolean noExternalLeft = wasExternal && countExternalDisplays(dm) == 0;
                if(noExternalLeft) {
                    // Fork: restore keyboard/launcher/panel on disconnect
                    ForkFeatures.onDisplayDisconnected(DisplayConnectionService.this);
                } else if(countExternalDisplays(dm) == 0) {
                    // Fork kabu.16/26: a virtual display went away (or the ID
                    // bookkeeping missed the external one). With no real
                    // external display left, recover any leftover connect state.
                    if (ForkFeatures.hasConnectionLeftovers(DisplayConnectionService.this))
                        ForkFeatures.restoreDisconnectedStateIfLeftover(DisplayConnectionService.this);
                    else
                        ForkFeatures.updateTvNotification(DisplayConnectionService.this);
                }
                if(noExternalLeft
                        && !prefCurrent.getBoolean("not_active", true)) {
                    // Fork: fully automatic, turn off without confirmation
                    if(U.getPrefMain(DisplayConnectionService.this)
                            .getBoolean(ForkFeatures.KEY_FULL_AUTO, false)) {
                        U.turnOffProfile(DisplayConnectionService.this);
                        return;
                    }
                    SharedPreferences prefMain = U.getPrefMain(DisplayConnectionService.this);
                    if("quick_actions".equals(prefCurrent.getString("filename", "0"))) {
                        SharedPreferences prefSaved = U.getPrefQuickActions(DisplayConnectionService.this);
                        if(prefMain.getString("hdmi_load_profile", "show_list").equals(prefSaved.getString("original_filename", "0")))
                            U.turnOffProfile(DisplayConnectionService.this);
                        else if(prefMain.getBoolean("inactive", true)) {
                            Intent turnOffIntent = new Intent(DisplayConnectionService.this, TurnOffActivity.class);
                            turnOffIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(turnOffIntent);
                        }
                    } else if(prefMain.getString("hdmi_load_profile", "show_list").equals(prefCurrent.getString("filename", "0")))
                        U.turnOffProfile(DisplayConnectionService.this);
                    else if(prefMain.getBoolean("inactive", true)) {
                        Intent turnOffIntent = new Intent(DisplayConnectionService.this, TurnOffActivity.class);
                        turnOffIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(turnOffIntent);
                    }
                }
            } catch (ArrayIndexOutOfBoundsException e) { /* Gracefully fail */ }
        }
    };

    // A real external display: not the built-in one, and not a virtual
    // display (recording/cast/wireless debugging). Presentation-category
    // displays always count.
    public static boolean isExternalDisplay(Display display) {
        if(display == null || display.getDisplayId() == Display.DEFAULT_DISPLAY)
            return false;
        if(android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.JELLY_BEAN_MR1) {
            int flags = display.getFlags();
            if((flags & Display.FLAG_PRESENTATION) != 0)
                return true;
            if((flags & Display.FLAG_PRIVATE) != 0)
                return false;
        }
        // Display.TYPE_VIRTUAL = 5; physical types are INTERNAL=1, HDMI=2,
        // WIFI=3, OVERLAY=4. getType() is not in the public SDK stubs on
        // all versions, so read it reflectively and fail open.
        try {
            Object type = Display.class.getMethod("getType").invoke(display);
            return !(type instanceof Integer) || (Integer) type != 5;
        } catch (Throwable t) {
            return true;
        }
    }

    public static int countExternalDisplays(DisplayManager dm) {
        if(dm == null)
            return 0;
        int count = 0;
        for(Display display : dm.getDisplays())
            if(isExternalDisplay(display))
                count++;
        return count;
    }

    // kabu.19: dongle daemon auto-off on screen off / resume on screen on
    private final android.content.BroadcastReceiver screenReceiver =
            new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (ForkFeatures.usbDongleAutoOff(context))
                        ForkFeatures.syncUsbDongleAsync(context, false);
                }
            };

    private final ServiceBinder binder = new ServiceBinder() {
        @Override
        public ServiceInterface getService() {
            return DisplayConnectionService.this;
        }
    };

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onCreate() {
        DisplayManager manager = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        for(Display display : manager.getDisplays())
            if(isExternalDisplay(display))
                externalIds.add(display.getDisplayId());
        manager.registerDisplayListener(listener, null);
        // kabu.19: screen on/off drives the dongle daemon auto-off option
        try {
            android.content.IntentFilter filter = new android.content.IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        } catch (Throwable t) {
            android.util.Log.w(ForkFeatures.TAG, "screen receiver failed", t);
        }
        // kabu.19: if black mode was left on, make sure the watchdog
        // chain is armed even if this service was dead for a while.
        ForkFeatures.scheduleBlackWatchdog(this);
        // Fork kabu.15: pre-warm Shizuku/HOME resolution for fast switching
        ForkFeatures.warmUp(this);
        // Fork kabu.16/26: a disconnect that happened while this service was
        // not running left nothing to undo connect-time state (black panel,
        // overlays, IME/launcher, TV mode, input/charge settings).
        if(externalIds.isEmpty()) {
            ForkFeatures.restoreDisconnectedStateIfLeftover(this);
        }
        // Fork: TV-mode status notification follows the real state
        ForkFeatures.updateTvNotification(this);
        // kabu.31: service (re)started while a display is already
        // connected: re-acquire the Wi-Fi keep-fast locks.
        ForkFeatures.syncWifiKeepFast(this);
        ForkFeatures.syncUsbDongleAsync(this, false);
    }

    @Override
    public void startForeground() {
        // Intent to launch MainActivity when notification is clicked
        Intent mainActivityIntent = new Intent(this, MainActivity.class);
        PendingIntent mainActivityPendingIntent = PendingIntent.getActivity(this, 0, mainActivityIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String id = "DisplayConnectionService";

        NotificationManager mNotificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        CharSequence name = getString(R.string.auto_start);
        int importance = NotificationManager.IMPORTANCE_MIN;

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && mNotificationManager != null) {
            mNotificationManager.createNotificationChannel(new NotificationChannel(id, name, importance));
        }

        // Build the notification
        NotificationCompat.Builder mBuilder = new NotificationCompat.Builder(this, id)
                .setContentIntent(mainActivityPendingIntent)
                .setSmallIcon(R.drawable.ic_action_dock)
                .setContentTitle(getString(R.string.auto_start_active))
                .setOngoing(true)
                .setShowWhen(false);

        // Fork: black mode toggle action
        ForkFeatures.addBlackModeAction(mBuilder, this, 10);

        // Set notification color on Lollipop
        mBuilder.setColor(ContextCompat.getColor(this, R.color.primary_dark))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC);

        startForeground(2, mBuilder.build());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // kabu.19: always promote to foreground, including START_STICKY
        // restarts (null intent). Previously a sticky restart after the
        // process was killed came back as a plain background service:
        // it could be frozen/killed again within hours, the display
        // listener died with it, and a cable unplug after half a day
        // was never delivered. Best-effort if the system denies it.
        try {
            startForeground();
        } catch (Throwable t) {
            android.util.Log.w(ForkFeatures.TAG,
                    "DisplayConnectionService startForeground failed", t);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        DisplayManager manager = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        manager.unregisterDisplayListener(listener);
        try {
            unregisterReceiver(screenReceiver);
        } catch (Throwable ignored) {}

        // Fork: never leave the panel powered down when this service stops.
        // kabu.16: unconditional (idempotent) restore. With the listener gone
        // nothing would undo black mode on a later disconnect, even if a
        // display is still connected now.
        ForkFeatures.releaseWifiKeepFast();
        ForkFeatures.cancelPendingBlackDelay("service-stop");
        ForkFeatures.restoreBlackModeAsync(this, "service-stop");
        ForkFeatures.cancelTvNotification(this);
    }
}
