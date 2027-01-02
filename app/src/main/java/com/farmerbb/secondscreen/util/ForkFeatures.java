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

package com.farmerbb.secondscreen.util;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.net.wifi.WifiManager;
import android.os.PowerManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.util.Log;
import android.view.Display;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.service.BlackModeService;
import com.farmerbb.secondscreen.service.BlackTileService;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

// Fork additions: fully-automatic profile switching helpers, automatic
// keyboard/launcher switching on display connect/disconnect (via Shizuku
// when available, root otherwise), and a "black screen" mode that powers
// down the built-in panel through /sys/class/backlight/*/bl_power (root).
public final class ForkFeatures {

    public static final String TAG = "SecondScreenFork";

    // Preference keys (stored in prefMain unless noted)
    public static final String KEY_THEME_MODE = "fork_theme_mode";           // system|light|dark
    public static final String KEY_FULL_AUTO = "fork_full_auto";             // boolean
    public static final String KEY_IME_SWITCH = "fork_ime_switch";           // boolean
    public static final String KEY_IME_TARGET = "fork_ime_target";           // IME id
    public static final String KEY_IME_PREV = "fork_ime_prev";               // saved IME id
    public static final String KEY_LAUNCHER_SWITCH = "fork_launcher_switch"; // boolean
    public static final String KEY_LAUNCHER_TARGET = "fork_launcher_target"; // component flatten
    public static final String KEY_LAUNCHER_PREV = "fork_launcher_prev";     // component flatten
    public static final String KEY_LAUNCHER_METHOD = "fork_launcher_method"; // cached "home:shizuku" etc.
    public static final String KEY_BLACK_AUTO = "fork_black_auto";           // boolean
    public static final String KEY_BLACK_MODE = "fork_black_mode";           // clock|panel
    public static final String KEY_BLACK_ACTIVE = "fork_black_active";       // boolean
    public static final String KEY_BLACK_CLOCK_ACTIVE = "fork_black_clock_active"; // boolean
    public static final String KEY_BLACK_CLOCK_TOKEN = "fork_black_clock_token";   // long
    public static final String KEY_BLACK_DOZE_SAVED = "fork_black_doze_saved"; // k=v;k=v
    public static final String KEY_AUDIO_OUTPUT = "fork_audio_output";       // auto|bluetooth|speaker|usb
    public static final String KEY_DISPLAY_TARGET = "fork_display_target";   // auto|builtin|external
    public static final String KEY_OVERSCAN_EXPAND = "fork_overscan_expand"; // px string, 0=off
    // kabu.13 additions
    public static final String KEY_DISPLAY_PROFILE_PREFIX = "fork_display_profile_"; // +displayKey -> profile filename
    public static final String KEY_LAST_DISPLAY_KEY = "fork_last_display_key";
    public static final String KEY_LAST_DISPLAY_NAME = "fork_last_display_name";
    public static final String KEY_TOUCH_GUARD = "fork_touch_guard";       // boolean
    public static final String KEY_INPUT_OPT = "fork_input_opt";           // boolean
    public static final String KEY_POINTER_SPEED = "fork_pointer_speed";   // string int
    public static final String KEY_INPUT_SAVED = "fork_input_saved";
    public static final String KEY_CHARGE_LIMIT = "fork_charge_limit";     // boolean
    public static final String KEY_CHARGE_SAVED = "fork_charge_saved";
    public static final String KEY_AUTOLAUNCH_PKG = "fork_autolaunch_pkg"; // package or ""
    public static final String KEY_BLACK_FAILSAFE_HOURS = "fork_black_failsafe_hours"; // string int, 0=off
    // kabu.16 additions
    // Set (with commit) right before bl_power is written, cleared only after
    // a verified restore, so a crash or a failed verify mid-way still leaves
    // a marker that tells every end path the panel may be dark.
    public static final String KEY_BLACK_PENDING = "fork_black_pending";   // boolean
    public static final String KEY_INPUT_TARGET = "fork_input_target";     // auto|remote
    public static final String KEY_TV_SWITCH = "fork_tv_switch";           // boolean
    public static final String KEY_TV_APPS = "fork_tv_apps";               // comma-separated packages
    public static final String KEY_TV_ACTIVE = "fork_tv_active";           // boolean (internal)
    // kabu.17: the apps force-stopped on connect, so disconnect stops the
    // same ones even if the selection was edited while connected.
    public static final String KEY_TV_ACTIVE_APPS = "fork_tv_active_apps"; // comma-separated (internal)
    // USB dongle autosuspend (integrated from usb-dongle-no-autosuspend)
    public static final String KEY_USB_DONGLE = "fork_usb_dongle";       // boolean, default true
    public static final String KEY_USB_DONGLE_ROOT_OK = "fork_usb_dongle_root_ok"; // internal
    public static final String KEY_USB_DONGLE_VID_PID = "fork_usb_dongle_vid_pid"; // "VID:PID" hex
    // kabu.19: stop the dongle daemon while the screen is off (default off)
    public static final String KEY_USB_DONGLE_AUTO_OFF = "fork_usb_dongle_auto_off"; // boolean, default false
    public static final String USB_DONGLE_VID = "1915";
    public static final String USB_DONGLE_PID = "1025";
    public static final String DEFAULT_USB_DONGLE_VID_PID = USB_DONGLE_VID + ":" + USB_DONGLE_PID;
    // Force TV for LSPosed (the user's fork of bluestacks_tv_mode_lsposed).
    public static final String TV_MODULE_PKG = "io.github.kabukabu.bstvmode";
    // Shared flag for a TV module that wants to follow the connection state
    // (1 = external display connected). debug.* props are settable by root
    // and readable from app processes. The current Force TV module does not
    // read it yet; see applyTvMode().
    public static final String TV_FLAG_PROP = "debug.kabu.forcetv";

    // kabu.27: delay before turning off built-in screen on connect
    // ("0" = immediate, "3"/"5"/"10"/"30" = seconds, "-1" = do not turn off)
    public static final String KEY_BLACK_DELAY_SEC = "fork_black_delay_sec";
    // kabu.29: one-time migration so "plug in -> built-in dark immediately"
    // is the default again (kabu.27/28 waited for the device timeout).
    public static final String KEY_BLACK_DELAY_MIGRATED29 = "fork_black_delay_migrated29";
    // kabu.31: keep Wi-Fi fast while an external display is connected.
    // With the built-in screen dark/off, Android Wi-Fi power save can
    // throttle throughput; a low-latency WifiLock (+ partial wake lock)
    // is held only for the duration of TV mode. Default on.
    public static final String KEY_WIFI_KEEP_FAST = "fork_wifi_keep_fast"; // boolean, default true

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final java.util.concurrent.atomic.AtomicLong BLACK_DELAY_GEN =
            new java.util.concurrent.atomic.AtomicLong(0L);
    private static final Object BLACK_DELAY_LOCK = new Object();
    private static Runnable pendingBlackDelayTask;

    private static final Object AUTOLAUNCH_TOAST_LOCK = new Object();
    private static String lastAutoLaunchToastKey = "";
    private static long lastAutoLaunchToastMs = 0L;

    private ForkFeatures() {}

    // ---------------------------------------------------------------- shell

    public static final class ShellResult {
        public final int exitCode;
        public final String output;
        public final String via; // "shizuku", "root", or "none"

        ShellResult(int exitCode, String output, String via) {
            this.exitCode = exitCode;
            this.output = output;
            this.via = via;
        }

        public boolean ok() {
            return exitCode == 0;
        }
    }

    public static boolean shizukuAvailable() {
        try {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean shizukuGranted() {
        try {
            return shizukuAvailable()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private static ShellResult execProcess(Process process, String via) {
        StringBuilder out = new StringBuilder();
        // Read output on a side thread: reading inline would block forever
        // if su waits on a permission prompt that never gets answered.
        Thread reader = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    synchronized (out) {
                        out.append(line).append('\n');
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "reading output failed (" + via + ")", e);
            }
        });
        reader.setDaemon(true);
        reader.start();
        // Drain stderr as well: Shizuku.newProcess does not merge it, and an
        // unread stderr pipe can fill up and hang the process.
        StringBuilder err = new StringBuilder();
        Thread errReader = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(process.getErrorStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    synchronized (err) {
                        err.append(line).append('\n');
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "reading stderr failed (" + via + ")", e);
            }
        });
        errReader.setDaemon(true);
        errReader.start();
        int exit = -1;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (process.waitFor(20, java.util.concurrent.TimeUnit.SECONDS))
                    exit = process.exitValue();
                else {
                    process.destroyForcibly();
                    Log.w(TAG, "command timed out (" + via + ")");
                }
            } else {
                exit = process.waitFor();
            }
            reader.join(500);
            errReader.join(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        String stdout;
        synchronized (out) { stdout = out.toString().trim(); }
        String stderr;
        synchronized (err) { stderr = err.toString().trim(); }
        if (!stderr.isEmpty()) {
            Log.w(TAG, "stderr (" + via + "): " + stderr);
            // Only surface stderr in the output on failure: callers parse
            // stdout of successful commands as values (settings get, cat),
            // and a warning line there would be saved and written back.
            if (exit != 0)
                stdout = stdout.isEmpty() ? stderr : stdout + "\n" + stderr;
        }
        return new ShellResult(exit, stdout, via);
    }

    // Runs a shell command, preferring Shizuku and falling back to root.
    // Must be called from a background thread.
    public static ShellResult runShell(String command) {
        if (shizukuGranted()) {
            try {
                Process process = Shizuku.newProcess(new String[]{"sh", "-c", command}, null, null);
                ShellResult result = execProcess(process, "shizuku");
                Log.i(TAG, "[shizuku] " + command + " -> exit=" + result.exitCode
                        + (result.output.isEmpty() ? "" : " out=" + result.output));
                // kabu.28: `am`/`cmd` often print Permission Denial yet
                // exit 0 (shell uid cannot start activities on a
                // non-default display). That is a failure: fall to root.
                if (result.ok() && !result.output.contains("Permission Denial")
                        && !result.output.contains("SecurityException"))
                    return result;
                Log.w(TAG, "Shizuku command failed, falling back to root: " + command);
            } catch (Throwable t) {
                Log.w(TAG, "Shizuku execution failed, falling back to root: " + command, t);
            }
        }
        return runRoot(command);
    }

    // Runs a shell command as root only. Must be called from a background thread.
    public static ShellResult runRoot(String command) {
        try {
            Process process = new ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            ShellResult result = execProcess(process, "root");
            Log.i(TAG, "[root] " + command + " -> exit=" + result.exitCode
                    + (result.output.isEmpty() ? "" : " out=" + result.output));
            return result;
        } catch (Exception e) {
            Log.w(TAG, "root execution failed: " + command, e);
            return new ShellResult(-1, String.valueOf(e), "none");
        }
    }

    private static void toast(final Context context, final int messageRes) {
        toastText(context, context.getString(messageRes));
    }

    private static void toastText(final Context context, final String message) {
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(context.getApplicationContext(), message, Toast.LENGTH_LONG).show());
    }

    // All fork shell/preference work is serialized on one thread so rapid
    // connect/disconnect events cannot race each other.
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "SecondScreenFork");
        t.setDaemon(true);
        return t;
    });

    private static void runAsync(Runnable runnable) {
        EXECUTOR.execute(runnable);
    }

    // kabu.15: launcher switching gets its own urgent-priority thread so it
    // never queues behind IME/audio/overscan shell work on the serialized
    // executor. Single-threaded, so connect/disconnect order is preserved.
    private static final ExecutorService LAUNCHER_EXECUTOR =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(() -> {
                    android.os.Process.setThreadPriority(
                            android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY);
                    r.run();
                }, "SecondScreenLauncher");
                t.setDaemon(true);
                return t;
            });

    // kabu.20: auto-launch gets its own urgent-priority thread so the
    // selected app opens immediately on connect without waiting behind
    // IME/audio/overscan/charge/dongle shell work.
    private static final ExecutorService AUTOLAUNCH_EXECUTOR =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(() -> {
                    android.os.Process.setThreadPriority(
                            android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY);
                    r.run();
                }, "SecondScreenAutoLaunch");
                t.setDaemon(true);
                return t;
            });

    private static volatile long lastRecoverAttemptMs = 0L;

    // Pre-warm the Shizuku binder check and HOME resolution when the
    // connection service starts, so the first connect does not pay for it.
    public static void warmUp(final Context context) {
        final Context appContext = context.getApplicationContext();
        runAsync(() -> {
            shizukuGranted();
            currentHomeComponent(appContext);
        });
    }

    // Runs work on the same serialized executor (used by BlackModeService so
    // its stopSelfResult can wait for completion without racing connect hooks).
    public static void runSerialized(Runnable runnable) {
        EXECUTOR.execute(runnable);
    }

    // ------------------------------------------------- Wi-Fi keep-fast (kabu.31)

    private static final Object WIFI_LOCK_GUARD = new Object();
    private static WifiManager.WifiLock wifiKeepFastLock;
    private static PowerManager.WakeLock wifiKeepFastWakeLock;

    // Acquire (or release) the Wi-Fi keep-fast locks to match the current
    // state: setting on + a real external display connected. Safe to call
    // from any thread and any number of times; failures are logged only.
    public static void syncWifiKeepFast(Context context) {
        Context appContext = context.getApplicationContext();
        boolean want = U.getPrefMain(appContext).getBoolean(KEY_WIFI_KEEP_FAST, true)
                && com.farmerbb.secondscreen.service.DisplayConnectionService
                        .countExternalDisplays((DisplayManager)
                                appContext.getSystemService(Context.DISPLAY_SERVICE)) > 0;
        if (want)
            acquireWifiKeepFast(appContext);
        else
            releaseWifiKeepFast();
    }

    private static void acquireWifiKeepFast(Context appContext) {
        synchronized (WIFI_LOCK_GUARD) {
            try {
                if (wifiKeepFastLock == null) {
                    WifiManager wifi = (WifiManager)
                            appContext.getSystemService(Context.WIFI_SERVICE);
                    if (wifi != null) {
                        int mode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                                ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                                : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                        wifiKeepFastLock = wifi.createWifiLock(mode, TAG + ":wifi-keep-fast");
                        wifiKeepFastLock.setReferenceCounted(false);
                    }
                }
                if (wifiKeepFastLock != null && !wifiKeepFastLock.isHeld()) {
                    wifiKeepFastLock.acquire();
                    Log.i(TAG, "wifi keep-fast lock acquired");
                }
            } catch (Throwable t) {
                Log.w(TAG, "wifi keep-fast lock acquire failed", t);
            }
            try {
                // Partial wake lock only while TV mode is active (the TV
                // host is on constant power); keeps the SoC from dozing
                // the Wi-Fi stack while the built-in panel is dark.
                if (wifiKeepFastWakeLock == null) {
                    PowerManager power = (PowerManager)
                            appContext.getSystemService(Context.POWER_SERVICE);
                    if (power != null) {
                        wifiKeepFastWakeLock = power.newWakeLock(
                                PowerManager.PARTIAL_WAKE_LOCK, TAG + ":wifi-keep-fast");
                        wifiKeepFastWakeLock.setReferenceCounted(false);
                    }
                }
                if (wifiKeepFastWakeLock != null && !wifiKeepFastWakeLock.isHeld())
                    wifiKeepFastWakeLock.acquire();
            } catch (Throwable t) {
                Log.w(TAG, "wifi keep-fast wake lock acquire failed", t);
            }
        }
    }

    public static void releaseWifiKeepFast() {
        synchronized (WIFI_LOCK_GUARD) {
            try {
                if (wifiKeepFastLock != null && wifiKeepFastLock.isHeld()) {
                    wifiKeepFastLock.release();
                    Log.i(TAG, "wifi keep-fast lock released");
                }
            } catch (Throwable t) {
                Log.w(TAG, "wifi keep-fast lock release failed", t);
            }
            try {
                if (wifiKeepFastWakeLock != null && wifiKeepFastWakeLock.isHeld())
                    wifiKeepFastWakeLock.release();
            } catch (Throwable t) {
                Log.w(TAG, "wifi keep-fast wake lock release failed", t);
            }
        }
    }

    // ------------------------------------------------- display connect hooks

    // Called when an external display has been connected.
    public static void onDisplayConnected(final Context context) {
        onDisplayConnected(context, -1);
    }

    public static void onDisplayConnected(final Context context, final int displayId) {
        final Context appContext = context.getApplicationContext();
        // kabu.31: hold Wi-Fi fast for the whole TV-mode session.
        syncWifiKeepFast(appContext);
        final SharedPreferences prefsNow = U.getPrefMain(appContext);
        final String autolaunchPkg = prefsNow.getString(KEY_AUTOLAUNCH_PKG, "");
        final boolean hasAutolaunch = autolaunchPkg != null && !autolaunchPkg.isEmpty()
                && displayId > Display.DEFAULT_DISPLAY;
        final boolean autolaunchIsTvApp = hasAutolaunch
                && prefsNow.getBoolean(KEY_TV_SWITCH, false)
                && getTvApps(prefsNow).contains(autolaunchPkg);
        // kabu.20: launch the selected app FIRST on its own urgent thread.
        if (hasAutolaunch)
            AUTOLAUNCH_EXECUTOR.execute(() -> autoLaunchAppNow(appContext, displayId, autolaunchPkg, autolaunchIsTvApp));
        // Launcher first, on its own priority thread (kabu.15).
        if (prefsNow.getBoolean(KEY_LAUNCHER_SWITCH, false))
            LAUNCHER_EXECUTOR.execute(() -> switchLauncher(appContext, true));
        // kabu.29: black out the built-in panel the moment the cable is
        // plugged in. Queue this BEFORE the other connect hooks (IME,
        // audio, TV mode, ...) so it is not stuck behind them on the
        // single-thread executor. The external display is left alone:
        // panel mode only powers down the built-in backlight node, clock
        // mode only puts a black activity on the built-in display.
        migrateBlackDelayKabu29(appContext);
        if (prefsNow.getBoolean(KEY_BLACK_AUTO, false))
            scheduleAutoBlack(appContext, displayId, U.getPrefMain(appContext));
        runAsync(() -> {
            SharedPreferences prefMain = U.getPrefMain(appContext);
            recordConnectedDisplay(appContext, displayId);
            if (prefMain.getBoolean(KEY_IME_SWITCH, false))
                switchIme(appContext, true);
            applyAudioOutput(appContext);
            applyOverscanExpand(appContext, true);
            if (prefMain.getBoolean(KEY_INPUT_OPT, false))
                applyInputOptimization(appContext, true);
            if (prefMain.getBoolean(KEY_CHARGE_LIMIT, false))
                applyChargeLimit(appContext, true);
            // kabu.16: force-stop the TV-UI apps before auto-launch, so an
            // auto-launched app starts fresh in the new mode.
            // kabu.20: skip the auto-launched package if it was already
            // force-stopped and launched on AUTOLAUNCH_EXECUTOR.
            applyTvMode(appContext, true, autolaunchIsTvApp ? autolaunchPkg : null);
            syncUsbDongle(appContext, false);
            updateTvNotification(appContext);
            // kabu.16: remote (mouse) input target: hand key focus to the
            // external display unless an auto-launched app already takes it.
            if (preferRemoteInput(appContext)
                    && (prefMain.getString(KEY_AUTOLAUNCH_PKG, "") == null
                    || prefMain.getString(KEY_AUTOLAUNCH_PKG, "").isEmpty()))
                focusExternalDisplay(appContext, displayId, 2500);
        });
    }

    // Called when the external display has been disconnected.
    public static void onDisplayDisconnected(final Context context) {
        final Context appContext = context.getApplicationContext();
        releaseWifiKeepFast();
        cancelPendingBlackDelay("disconnect");
        // Launcher restore first, on its own priority thread (kabu.15).
        // Restore whenever KEY_LAUNCHER_PREV was saved, even if the user
        // turned off the switch while connected.
        if (U.getPrefMain(appContext).getString(KEY_LAUNCHER_PREV, null) != null)
            LAUNCHER_EXECUTOR.execute(() -> switchLauncher(appContext, false));
        runAsync(() -> restoreDisconnectedStateSync(appContext, false));
    }

    public static boolean hasConnectionLeftovers(Context context) {
        SharedPreferences prefMain = U.getPrefMain(context);
        return blackModeNeedsRestore(context)
                || hasOverscanExpandLeftover(context)
                || prefMain.getString(KEY_IME_PREV, null) != null
                || prefMain.getString(KEY_LAUNCHER_PREV, null) != null
                || prefMain.getString(KEY_INPUT_SAVED, null) != null
                || prefMain.getString(KEY_CHARGE_SAVED, null) != null
                || prefMain.getBoolean(KEY_TV_ACTIVE, false);
    }

    public static void restoreDisconnectedStateIfLeftover(final Context context) {
        final Context appContext = context.getApplicationContext();
        if (!hasConnectionLeftovers(appContext))
            return;
        DisplayManager dm = (DisplayManager) appContext.getSystemService(Context.DISPLAY_SERVICE);
        if (com.farmerbb.secondscreen.service.DisplayConnectionService.countExternalDisplays(dm) > 0)
            return;
        cancelPendingBlackDelay("leftover");
        if (U.getPrefMain(appContext).getString(KEY_LAUNCHER_PREV, null) != null)
            LAUNCHER_EXECUTOR.execute(() -> switchLauncher(appContext, false));
        runAsync(() -> restoreDisconnectedStateSync(appContext, true));
    }

    // Idempotent restore of all connect-time changes; runs on EXECUTOR.
    private static void restoreDisconnectedStateSync(Context appContext, boolean includeLauncher) {
        releaseWifiKeepFast();
        cancelPendingBlackDelay("restore-sync");
        restoreBlackMode(appContext, false, "disconnect");
        cancelTvNotification(appContext);
        if (includeLauncher && U.getPrefMain(appContext).getString(KEY_LAUNCHER_PREV, null) != null)
            switchLauncher(appContext, false);
        // Restore IME whenever KEY_IME_PREV was saved (even if switch was turned off mid-session).
        switchIme(appContext, false);
        applyOverscanExpand(appContext, false);
        applyInputOptimization(appContext, false);
        applyChargeLimit(appContext, false);
        applyTvMode(appContext, false);
        syncUsbDongle(appContext, false);
    }

    // Band fix: hide the status bar while an external display is connected.
    //
    // kabu.8-10 used `wm overscan` and `settings put global policy_control`,
    // both of which were removed in Android 11, so they could never work on
    // Android 17. This version uses root-only fabricated runtime overlays
    // (`cmd overlay fabricate`, Android 12+) to set the framework status bar
    // heights to 0dp, plus AOSP's "hide display cutout" overlay so the camera
    // cutout does not keep the bar tall. Nothing is installed; disconnecting
    // disables the overlays again. Results are toasted so failures are visible.
    private static final String[] SB_HEIGHT_RES = {
            "status_bar_height",
            "status_bar_height_default",
            "status_bar_height_portrait",
            "status_bar_height_landscape",
    };
    // kabu.26: clear DisplayCutout insets without painting a black bar.
    // Unlike AOSP's noCutout emulation (which sets config_fillBuiltInDisplayCutout=true
    // and paints a solid black bar across the top on Pixel), clearing the cutout
    // spec while keeping fill=false makes SystemBarUtils.getStatusBarHeightForRotation()
    // respect the 0dp status_bar_height* overlay instead of clamping up to safeInsetTop.
    private static final String[][] CUTOUT_DISABLE_SPECS = {
            {"cutout", "android:string/config_mainBuiltInDisplayCutout", "0x03", "''"},
            {"cutout_approx", "android:string/config_mainBuiltInDisplayCutoutRectApproximation", "0x03", "''"},
            {"cutout_fill", "android:bool/config_fillBuiltInDisplayCutout", "0x12", "0x0"},
    };
    private static final String SB_OVERLAY_PREFIX = "SsnHideStatusBar_";
    private static final String NO_CUTOUT_OVERLAY =
            "com.android.internal.display.cutout.emulation.noCutout";
    private static final String KEY_NO_CUTOUT_WAS_ON = "fork_no_cutout_was_on";
    private static final String KEY_SB_OVERLAY_APPLIED = "fork_sb_overlay_applied";

    public static boolean hasOverscanExpandLeftover(Context context) {
        SharedPreferences prefMain = U.getPrefMain(context);
        return prefMain.getBoolean(KEY_SB_OVERLAY_APPLIED, false)
                || prefMain.contains(KEY_NO_CUTOUT_WAS_ON);
    }

    public static void applyOverscanExpandAsync(final Context context) {
        final Context appContext = context.getApplicationContext();
        runAsync(() -> {
            DisplayManager dm = (DisplayManager) appContext.getSystemService(Context.DISPLAY_SERVICE);
            boolean connected = com.farmerbb.secondscreen.service.DisplayConnectionService
                    .countExternalDisplays(dm) > 0;
            applyOverscanExpand(appContext, connected);
        });
    }

    public static void applyOverscanExpand(final Context context, boolean connected) {
        SharedPreferences prefMain = U.getPrefMain(context);
        String pref = prefMain.getString(KEY_OVERSCAN_EXPAND, "0");
        int value = 0;
        try { value = Integer.parseInt(pref); } catch (Exception ignored) {}
        boolean hasLeftover = hasOverscanExpandLeftover(context);

        if (connected && value > 0) {
            ShellResult idRes = runRoot("id -u");
            if (!idRes.ok() || !"0".equals(idRes.output.trim())) {
                String msg = "root unavailable (" + idRes.output + ")";
                Log.w(TAG, "overscan expand aborted: " + msg);
                toastText(context, context.getString(R.string.fork_overscan_expand_failed, msg));
                return;
            }
            StringBuilder errors = new StringBuilder();
            String listCache = queryOverlayList(false);
            for (String res : SB_HEIGHT_RES) {
                String name = SB_OVERLAY_PREFIX + res;
                // 0x05 = TYPE_DIMENSION, 0x00000001 = 0 in dp (complex unit DIP)
                ShellResult fab = runRoot("cmd overlay fabricate --target android --name " + name
                        + " android:dimen/" + res + " 0x05 0x00000001");
                if (!fab.ok() || isOverlayCommandError(fab)) {
                    errors.append(res).append(": fabricate=").append(fab.output).append('\n');
                }
                String identifier = findOverlayIdentifier(name, listCache);
                if (identifier == null) {
                    listCache = queryOverlayList(false);
                    identifier = findOverlayIdentifier(name, listCache);
                }
                if (identifier != null) {
                    ShellResult r = runRoot("cmd overlay enable --user 0 " + identifier);
                    if (isOverlayCommandError(r))
                        errors.append(res).append(": enable=").append(r.output).append('\n');
                } else {
                    errors.append(res).append(": identifier not found after fabricate\n");
                }
            }
            for (String[] spec : CUTOUT_DISABLE_SPECS) {
                String name = SB_OVERLAY_PREFIX + spec[0];
                ShellResult fab = runRoot("cmd overlay fabricate --target android --name " + name
                        + " " + spec[1] + " " + spec[2] + " " + spec[3]);
                if (!fab.ok() || isOverlayCommandError(fab)) {
                    errors.append(spec[0]).append(": fabricate=").append(fab.output).append('\n');
                    continue;
                }
                String identifier = findOverlayIdentifier(name, listCache);
                if (identifier == null) {
                    listCache = queryOverlayList(false);
                    identifier = findOverlayIdentifier(name, listCache);
                }
                if (identifier != null) {
                    ShellResult r = runRoot("cmd overlay enable --user 0 " + identifier);
                    if (isOverlayCommandError(r))
                        errors.append(spec[0]).append(": enable=").append(r.output).append('\n');
                } else {
                    errors.append(spec[0]).append(": identifier not found\n");
                }
            }

            // Verify actual enabled state in overlay manager rather than trusting fabricate exit=0.
            String verifiedList = queryOverlayList(false);
            int heightOk = 0;
            for (String res : SB_HEIGHT_RES) {
                if (isOverlayEnabledInList(verifiedList, SB_OVERLAY_PREFIX + res))
                    heightOk++;
            }
            int cutoutOk = 0;
            for (String[] spec : CUTOUT_DISABLE_SPECS) {
                if (isOverlayEnabledInList(verifiedList, SB_OVERLAY_PREFIX + spec[0]))
                    cutoutOk++;
            }

            if (heightOk > 0 || cutoutOk > 0)
                prefMain.edit().putBoolean(KEY_SB_OVERLAY_APPLIED, true).commit();

            // kabu.23 fix: NEVER enable NO_CUTOUT_OVERLAY here (causes black border on Pixel).
            disableNoCutoutIfAppEnabled(prefMain);

            if (errors.length() > 0)
                Log.w(TAG, "status bar overlay errors:\n" + errors);
            Log.i(TAG, "overscan expand applied: height=" + heightOk + "/" + SB_HEIGHT_RES.length
                    + " cutout=" + cutoutOk + "/" + CUTOUT_DISABLE_SPECS.length);
            if (heightOk == 0) {
                String reason = errors.length() > 0
                        ? summarizeFirstLine(errors.toString())
                        : "enable not reflected";
                toastText(context, context.getString(R.string.fork_overscan_expand_failed, reason));
            } else {
                String cutoutState = cutoutOk > 0 ? "0dp" : "unchanged";
                toastText(context, context.getString(R.string.fork_overscan_expand_applied,
                        heightOk, SB_HEIGHT_RES.length, cutoutState));
            }
        } else if (value > 0 || hasLeftover) {
            String listCache = queryOverlayList(false);
            StringBuilder errors = new StringBuilder();
            List<String> names = new ArrayList<>();
            for (String res : SB_HEIGHT_RES)
                names.add(SB_OVERLAY_PREFIX + res);
            for (String[] spec : CUTOUT_DISABLE_SPECS)
                names.add(SB_OVERLAY_PREFIX + spec[0]);

            for (String name : names) {
                String identifier = findOverlayIdentifier(name, listCache);
                if (identifier == null)
                    continue;
                ShellResult r = runRoot("cmd overlay disable --user 0 " + identifier);
                if (isOverlayCommandError(r)) {
                    errors.append(identifier).append(": ").append(r.output).append('\n');
                    Log.w(TAG, "failed to disable overlay " + identifier
                            + " exit=" + r.exitCode + " out=" + r.output);
                }
            }
            disableNoCutoutIfAppEnabled(prefMain);
            if (errors.length() == 0) {
                prefMain.edit().remove(KEY_SB_OVERLAY_APPLIED).commit();
                Log.i(TAG, "overscan expand overlays disabled");
            } else {
                toastText(context, context.getString(R.string.fork_overscan_expand_disable_failed,
                        summarizeFirstLine(errors.toString())));
            }
        }
    }

    // Disables AOSP's noCutout overlay only when an older build of this app
    // recorded that it was previously off, so a user's manual Developer Options
    // setting is preserved.
    private static void disableNoCutoutIfAppEnabled(SharedPreferences prefMain) {
        if (!prefMain.contains(KEY_NO_CUTOUT_WAS_ON))
            return;
        if (!prefMain.getBoolean(KEY_NO_CUTOUT_WAS_ON, false)) {
            ShellResult r = runRoot("cmd overlay disable --user 0 " + NO_CUTOUT_OVERLAY);
            if (isOverlayCommandError(r))
                Log.w(TAG, "failed to disable noCutout overlay: " + r.output);
        }
        prefMain.edit().remove(KEY_NO_CUTOUT_WAS_ON).commit();
    }

    private static String queryOverlayList(boolean androidOnly) {
        ShellResult list = runRoot("cmd overlay list --user 0 android");
        if (!androidOnly && (!list.ok() || list.output.trim().isEmpty()
                || !list.output.contains(SB_OVERLAY_PREFIX))) {
            ShellResult full = runRoot("cmd overlay list --user 0");
            if (full.ok() && !full.output.trim().isEmpty())
                return full.output;
        }
        return list.output != null ? list.output : "";
    }

    private static String stripOverlayPrefix(String line) {
        return line.trim().replaceFirst("^(?:\\[[x ]\\]|---)\\s*", "").trim();
    }

    private static String findOverlayIdentifier(String name, String cachedList) {
        String source = cachedList != null && !cachedList.isEmpty()
                ? cachedList : queryOverlayList(false);
        String found = findOverlayIdentifierFromText(source, name);
        if (found != null)
            return found;
        ShellResult full = runRoot("cmd overlay list --user 0");
        return findOverlayIdentifierFromText(full.output, name);
    }

    private static String findOverlayIdentifierFromText(String text, String name) {
        if (text == null || text.isEmpty())
            return null;
        for (String line : text.split("\n")) {
            String token = stripOverlayPrefix(line);
            if (token.equals(name) || token.endsWith(":" + name))
                return token;
        }
        return null;
    }

    private static boolean isOverlayEnabledInList(String text, String name) {
        if (text == null || text.isEmpty())
            return false;
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("[x]"))
                continue;
            String token = stripOverlayPrefix(trimmed);
            if (token.equals(name) || token.endsWith(":" + name))
                return true;
        }
        return false;
    }

    private static boolean isOverlayCommandError(ShellResult r) {
        if (r == null || !r.ok())
            return true;
        String out = r.output;
        return out != null && (out.contains("Error")
                || out.contains("Exception")
                || out.contains("Permission denied")
                || out.contains("Unknown"));
    }

    private static String summarizeFirstLine(String text) {
        if (text == null || text.trim().isEmpty())
            return "unknown error";
        String first = text.trim().split("\n")[0].trim();
        return first.length() > 80 ? first.substring(0, 80) + "..." : first;
    }

    // ------------------------------------------------------- audio output

    // Preferred audio output (Bluetooth / built-in speaker / USB), applied on
    // display connect and when the setting changes. Uses the hidden
    // AudioManager.setPreferredDeviceForStrategy for the media strategy;
    // that is a system API, so it may be refused without privilege — the
    // result is toasted either way instead of failing silently.
    public static void applyAudioOutput(final Context context) {
        final Context appContext = context.getApplicationContext();
        runAsync(() -> {
            String pref = U.getPrefMain(appContext).getString(KEY_AUDIO_OUTPUT, "auto");
            if ("auto".equals(pref)) return;
            int[] types;
            switch (pref) {
                case "bluetooth":
                    types = new int[]{8, 26, 7};   // A2DP, BLE headset, SCO
                    break;
                case "usb":
                    types = new int[]{11, 22, 12}; // USB device/headset/accessory
                    break;
                default:
                    types = new int[]{2};          // built-in speaker
                    break;
            }
            try {
                android.media.AudioManager am = (android.media.AudioManager)
                        appContext.getSystemService(Context.AUDIO_SERVICE);
                android.media.AudioDeviceInfo target = null;
                for (int type : types) {
                    for (android.media.AudioDeviceInfo d
                            : am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
                        if (d.getType() == type) { target = d; break; }
                    }
                    if (target != null) break;
                }
                if (target == null) {
                    toastText(appContext, "オーディオ出力先が見つかりません: " + pref);
                    return;
                }
                // Media strategy via hidden API reflection.
                Class<?> strategyClass = Class.forName("android.media.AudioProductStrategy");
                Object strategy = null;
                java.lang.reflect.Method getStrategies = android.media.AudioManager.class
                        .getMethod("getAudioProductStrategies");
                for (Object st : (java.util.List<?>) getStrategies.invoke(am)) {
                    java.lang.reflect.Method getAttrs = strategyClass
                            .getMethod("getAudioAttributesForLegacyStreamType", int.class);
                    Object attrs = getAttrs.invoke(st, android.media.AudioManager.STREAM_MUSIC);
                    if (attrs != null) { strategy = st; break; }
                }
                if (strategy == null) throw new IllegalStateException("no media strategy");
                java.lang.reflect.Method setPreferred = android.media.AudioManager.class
                        .getMethod("setPreferredDeviceForStrategy",
                                strategyClass, android.media.AudioDeviceInfo.class);
                Object ok = setPreferred.invoke(am, strategy, target);
                if (Boolean.TRUE.equals(ok)) {
                    toastText(appContext, "オーディオ出力先: " + target.getProductName());
                    return;
                }
                Log.w(TAG, "setPreferredDeviceForStrategy refused (MODIFY_AUDIO_ROUTING?)");
                throw new SecurityException("preferred device refused");
            } catch (Throwable t) {
                // Hidden API needs MODIFY_AUDIO_ROUTING (system signature), so
                // a normal app process is usually refused. Fall back to the
                // public communication-device API where available.
                Log.w(TAG, "applyAudioOutput hidden API failed, trying fallback", t);
                if (applyAudioOutputFallback(appContext, pref))
                    return;
                toastText(appContext, "オーディオ出力先の変更に失敗: " + t.getClass().getSimpleName());
            }
        });
    }

    // Public-API fallback for audio routing: setCommunicationDevice (API 31+).
    // This affects communication routing rather than all media, but it is the
    // only route a non-system app can take. Returns true if it took effect.
    private static boolean applyAudioOutputFallback(Context context, String pref) {
        if (Build.VERSION.SDK_INT < 31)
            return false;
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                    context.getSystemService(Context.AUDIO_SERVICE);
            int[] types;
            switch (pref) {
                case "bluetooth": types = new int[]{8, 26, 7}; break;
                case "usb": types = new int[]{11, 22, 12}; break;
                default: types = new int[]{2}; break;
            }
            for (int type : types) {
                for (android.media.AudioDeviceInfo d : am.getAvailableCommunicationDevices()) {
                    if (d.getType() == type && am.setCommunicationDevice(d)) {
                        toastText(context, "オーディオ出力先(通話経路): " + d.getProductName());
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "applyAudioOutputFallback failed", t);
        }
        return false;
    }

    // ------------------------------------------------------------------ IME

    public static List<InputMethodInfo> listInputMethods(Context context) {
        InputMethodManager imm = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        return imm != null ? imm.getInputMethodList() : new ArrayList<>();
    }

    private static void switchIme(Context context, boolean connected) {
        SharedPreferences prefMain = U.getPrefMain(context);
        if (connected) {
            String target = prefMain.getString(KEY_IME_TARGET, null);
            if (target == null || target.isEmpty()) {
                Log.w(TAG, "IME switch enabled but no target IME selected");
                return;
            }
            String current = Settings.Secure.getString(
                    context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (target.equals(current))
                return;
            // Only save the previous IME once, so a duplicate connect event
            // does not overwrite it with the target IME.
            if (prefMain.getString(KEY_IME_PREV, null) == null && current != null)
                prefMain.edit().putString(KEY_IME_PREV, current).commit();
            if (!applyIme(context, target))
                toast(context, R.string.fork_ime_switch_failed);
        } else {
            String prev = prefMain.getString(KEY_IME_PREV, null);
            if (prev == null)
                return;
            if (applyIme(context, prev))
                prefMain.edit().remove(KEY_IME_PREV).commit();
            else
                toast(context, R.string.fork_ime_switch_failed);
        }
    }

    // Enables then selects an IME and verifies it took effect. `ime set`
    // alone fails (often with exit code 0) when the IME is not enabled yet,
    // and shell-context failures do not always surface in the exit code,
    // so verify against the secure setting and retry as root.
    private static boolean applyIme(Context context, String target) {
        String command = "ime enable " + target + "; ime set " + target;
        ShellResult r = runShell(command);
        Log.i(TAG, "ime set " + target + " exit=" + r.exitCode
                + " via=" + r.via + " out=" + r.output);
        if (target.equals(Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD)))
            return true;
        if (!"root".equals(r.via)) {
            ShellResult r2 = runRoot(command);
            Log.i(TAG, "ime set (root retry) " + target + " exit=" + r2.exitCode
                    + " out=" + r2.output);
        }
        return target.equals(Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD));
    }

    // ------------------------------------------------------------- launcher

    public static List<ResolveInfo> listLaunchers(Context context) {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> list = context.getPackageManager()
                .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        List<ResolveInfo> result = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (ResolveInfo info : list) {
            String component = new ComponentName(
                    info.activityInfo.packageName, info.activityInfo.name).flattenToString();
            if (!seen.contains(component)) {
                seen.add(component);
                result.add(info);
            }
        }
        return result;
    }

    // Returns the current default HOME component, or null if none is set
    // (i.e. the system resolver would be shown).
    public static ComponentName currentHomeComponent(Context context) {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_HOME);
        ResolveInfo info = context.getPackageManager()
                .resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        if (info == null || info.activityInfo == null)
            return null;
        String pkg = info.activityInfo.packageName;
        if ("android".equals(pkg) || pkg.endsWith(".ResolverActivity")
                || info.activityInfo.name.endsWith("ResolverActivity"))
            return null;
        return new ComponentName(pkg, info.activityInfo.name);
    }

    // Tries both known ways of changing the default launcher and logs the
    // result of each. Which one works depends on the device/Android version.
    // kabu.15: the method+route that worked last time is cached and tried
    // first, so the steady state is a single shell invocation instead of
    // up to four (2 methods x Shizuku/root).
    private static boolean applyLauncher(Context context, ComponentName target) {
        String component = target.flattenToString();
        String pkg = target.getPackageName();
        SharedPreferences prefMain = U.getPrefMain(context);

        // {methodId, command, rootDirect}
        String[][] attempts = {
                {"home", "cmd package set-home-activity " + component, ""},
                {"home", "cmd package set-home-activity " + component, "root"},
                {"role", "cmd role add-role-holder android.app.role.HOME " + pkg, ""},
                {"role", "cmd role add-role-holder android.app.role.HOME " + pkg, "root"},
        };
        // Move the cached winner to the front.
        String cached = prefMain.getString(KEY_LAUNCHER_METHOD, null);
        if (cached != null) {
            for (int i = 1; i < attempts.length; i++) {
                String key = attempts[i][0] + ":"
                        + ("root".equals(attempts[i][2]) ? "root" : "shizuku");
                if (key.equals(cached)) {
                    String[] tmp = attempts[0];
                    attempts[0] = attempts[i];
                    attempts[i] = tmp;
                    break;
                }
            }
        }

        // cmd failures often exit 0, so verification decides.
        for (String[] attempt : attempts) {
            ShellResult r = "root".equals(attempt[2])
                    ? runRoot(attempt[1]) : runShell(attempt[1]);
            Log.i(TAG, attempt[1] + " exit=" + r.exitCode
                    + " via=" + r.via + " out=" + r.output);
            ComponentName now = currentHomeComponent(context);
            if (now != null && now.getPackageName().equals(pkg)) {
                prefMain.edit().putString(KEY_LAUNCHER_METHOD,
                        attempt[0] + ":" + r.via).apply();
                return true;
            }
        }
        prefMain.edit().remove(KEY_LAUNCHER_METHOD).apply();
        return false;
    }

    private static void switchLauncher(Context context, boolean connected) {
        SharedPreferences prefMain = U.getPrefMain(context);
        if (connected) {
            String targetFlat = prefMain.getString(KEY_LAUNCHER_TARGET, null);
            if (targetFlat == null || targetFlat.isEmpty()) {
                Log.w(TAG, "Launcher switch enabled but no target launcher selected");
                return;
            }
            ComponentName target = ComponentName.unflattenFromString(targetFlat);
            if (target == null)
                return;
            ComponentName current = currentHomeComponent(context);
            if (current != null && current.getPackageName().equals(target.getPackageName()))
                return;
            if (prefMain.getString(KEY_LAUNCHER_PREV, null) == null && current != null)
                prefMain.edit().putString(KEY_LAUNCHER_PREV, current.flattenToString()).commit();
            if (!applyLauncher(context, target))
                toast(context, R.string.fork_launcher_switch_failed);
        } else {
            String prevFlat = prefMain.getString(KEY_LAUNCHER_PREV, null);
            if (prevFlat == null)
                return;
            ComponentName prev = ComponentName.unflattenFromString(prevFlat);
            if (prev == null) {
                prefMain.edit().remove(KEY_LAUNCHER_PREV).commit();
                return;
            }
            if (applyLauncher(context, prev))
                prefMain.edit().remove(KEY_LAUNCHER_PREV).commit();
            else
                toast(context, R.string.fork_launcher_switch_failed);
        }
    }

    // --------------------------------------------------------- black clock

    // kabu.29: one-time migration of the kabu.27/28 delay default.
    // "default" (device timeout) made the panel stay lit long after
    // plugging in; the requested behaviour is immediate. Only the old
    // default value is migrated, once; a later explicit choice of
    // "device default" in settings is respected.
    public static void migrateBlackDelayKabu29(Context context) {
        SharedPreferences prefs = U.getPrefMain(context);
        if (prefs.getBoolean(KEY_BLACK_DELAY_MIGRATED29, false))
            return;
        String raw = prefs.getString(KEY_BLACK_DELAY_SEC, null);
        SharedPreferences.Editor editor = prefs.edit()
                .putBoolean(KEY_BLACK_DELAY_MIGRATED29, true);
        if (raw == null || raw.isEmpty() || "default".equals(raw))
            editor.putString(KEY_BLACK_DELAY_SEC, "0");
        editor.apply();
    }

    public static String getBlackMode(SharedPreferences prefs) {
        String mode = prefs != null ? prefs.getString(KEY_BLACK_MODE, "panel") : "panel";
        return "clock".equals(mode) ? "clock" : "panel";
    }

    // kabu.27/29: black-screen delay option. "0" (the default) is
    // immediate on plug-in, "default" follows the device screen-off
    // timeout, "-1" is off, otherwise seconds.
    public static int getBlackDelaySeconds(Context context, SharedPreferences prefs) {
        String raw = prefs != null ? prefs.getString(KEY_BLACK_DELAY_SEC, "0") : "0";
        if (raw == null || raw.isEmpty() || "0".equals(raw))
            return 0;
        if ("default".equals(raw))
            return deviceDefaultBlackDelaySeconds(context);
        try {
            int val = Integer.parseInt(raw.trim());
            if (val < 0)
                return -1;
            return Math.min(val, 86400);
        } catch (NumberFormatException e) {
            return deviceDefaultBlackDelaySeconds(context);
        }
    }

    private static int deviceDefaultBlackDelaySeconds(Context context) {
        long timeoutMs = 60000;
        if (context != null) {
            // While a profile is loaded the system timeout may be raised to
            // "always on"; the original value is saved in prefCurrent.
            SharedPreferences prefCurrent = U.getPrefCurrent(context);
            if (prefCurrent.contains("screen_timeout_system"))
                timeoutMs = prefCurrent.getInt("screen_timeout_system", 60000);
            else
                timeoutMs = Settings.System.getInt(context.getContentResolver(),
                        Settings.System.SCREEN_OFF_TIMEOUT, 60000);
        }
        if (timeoutMs <= 0 || timeoutMs >= 86400000L)
            return -1;
        return (int) Math.max(1, timeoutMs / 1000);
    }

    // Cancels any pending delayed black-screen activation and advances the
    // generation token so an already-posted callback becomes a no-op.
    public static void cancelPendingBlackDelay(String reason) {
        long gen = BLACK_DELAY_GEN.incrementAndGet();
        synchronized (BLACK_DELAY_LOCK) {
            if (pendingBlackDelayTask != null) {
                MAIN_HANDLER.removeCallbacks(pendingBlackDelayTask);
                pendingBlackDelayTask = null;
                Log.i(TAG, "cancelled pending black delay (" + reason + ", gen=" + gen + ")");
            }
        }
    }

    private static void scheduleAutoBlack(final Context appContext, final int displayId,
                                          SharedPreferences prefs) {
        int delaySec = getBlackDelaySeconds(appContext, prefs);
        if (delaySec < 0) {
            cancelPendingBlackDelay("delay-disabled");
            Log.i(TAG, "auto black skipped (delay option set to never)");
            return;
        }
        if (delaySec == 0) {
            cancelPendingBlackDelay("immediate");
            runAsync(() -> activateBlackMode(appContext, false));
            return;
        }
        cancelPendingBlackDelay("reschedule");
        final long gen = BLACK_DELAY_GEN.get();
        final Runnable trigger = () -> {
            synchronized (BLACK_DELAY_LOCK) {
                pendingBlackDelayTask = null;
            }
            if (BLACK_DELAY_GEN.get() != gen)
                return;
            runAsync(() -> {
                if (BLACK_DELAY_GEN.get() != gen)
                    return;
                DisplayManager dm = (DisplayManager)
                        appContext.getSystemService(Context.DISPLAY_SERVICE);
                if (com.farmerbb.secondscreen.service.DisplayConnectionService
                        .countExternalDisplays(dm) == 0) {
                    Log.i(TAG, "delayed auto black aborted: no external display");
                    return;
                }
                SharedPreferences latest = U.getPrefMain(appContext);
                if (!latest.getBoolean(KEY_BLACK_AUTO, false)
                        || getBlackDelaySeconds(appContext, latest) < 0) {
                    Log.i(TAG, "delayed auto black aborted: setting changed");
                    return;
                }
                if (blackModeNeedsRestore(appContext)) {
                    Log.i(TAG, "delayed auto black aborted: already active");
                    return;
                }
                activateBlackMode(appContext, false);
            });
        };
        synchronized (BLACK_DELAY_LOCK) {
            pendingBlackDelayTask = trigger;
        }
        MAIN_HANDLER.postDelayed(trigger, delaySec * 1000L);
        Log.i(TAG, "auto black scheduled in " + delaySec + "s (gen=" + gen + ", display=" + displayId + ")");
    }

    // kabu.29: turn the built-in panel black in the selected style,
    // leaving the external display showing its normal picture.
    //  - "panel" (root): bl_power off for the built-in backlight node
    //    only. If root / the node is unavailable, fall back to the black
    //    clock so the panel still goes dark instead of doing nothing.
    //  - "clock": black activity on the built-in display only (no
    //    window-brightness dimming, never focusable, so the external
    //    display keeps its normal brightness and input focus).
    // Blocking for panel mode; call from a background thread.
    public static boolean activateBlackMode(Context context, boolean showToast) {
        String mode = getBlackMode(U.getPrefMain(context));
        if ("clock".equals(mode)) {
            // Never stack the clock on a powered-down panel.
            if (blackModeNeedsRestore(context)
                    && !U.getPrefMain(context).getBoolean(KEY_BLACK_CLOCK_ACTIVE, false))
                restoreBlackMode(context, false, "clock-switch");
            launchBlackClockInternal(context);
            return true;
        }
        boolean ok = setBlackModeInternal(context, true, showToast);
        if (!ok) {
            Log.w(TAG, "panel black failed, falling back to black clock");
            launchBlackClockInternal(context);
            return true;
        }
        return true;
    }

    // Black screen UI (tap for clock, swipe up to exit) on the built-in
    // panel. Unlike bl_power panel-off, touch stays alive for the tap.
    public static void startBlackClock(Context context) {
        cancelPendingBlackDelay("manual-clock-start");
        launchBlackClockInternal(context);
    }

    private static void launchBlackClockInternal(Context context) {
        long token = System.nanoTime();
        U.getPrefMain(context).edit()
                .putLong(KEY_BLACK_CLOCK_TOKEN, token)
                .putBoolean(KEY_BLACK_CLOCK_ACTIVE, true)
                .commit();
        Intent intent = new Intent(context,
                com.farmerbb.secondscreen.activity.BlackClockActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(com.farmerbb.secondscreen.activity.BlackClockActivity.EXTRA_TOKEN, token);
        // Always on the built-in panel, even if focus is on the external
        // display or desktop mode is active.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
            context.startActivity(intent, options.toBundle());
        } else {
            context.startActivity(intent);
        }
        requestTileUpdate(context);
        updateTvNotification(context);
    }

    public static void stopBlackClock(Context context) {
        cancelPendingBlackDelay("stop-clock");
        // Invalidate the token first: a clock activity that has not
        // registered its finish receiver yet still sees the mismatch
        // in onCreate and finishes instead of staying on the panel.
        U.getPrefMain(context).edit()
                .putLong(KEY_BLACK_CLOCK_TOKEN, 0L)
                .putBoolean(KEY_BLACK_CLOCK_ACTIVE, false)
                .commit();
        context.sendBroadcast(new Intent(
                com.farmerbb.secondscreen.activity.BlackClockActivity.ACTION_FINISH)
                .setPackage(context.getPackageName()));
    }

    public static boolean isBlackClockTokenCurrent(Context context, long token) {
        return token != 0L
                && U.getPrefMain(context).getLong(KEY_BLACK_CLOCK_TOKEN, 0L) == token;
    }

    public static void onBlackClockDestroyed(Context context, long token) {
        SharedPreferences prefs = U.getPrefMain(context);
        if (prefs.getLong(KEY_BLACK_CLOCK_TOKEN, 0L) == token)
            prefs.edit().putBoolean(KEY_BLACK_CLOCK_ACTIVE, false).apply();
        requestTileUpdate(context);
        updateTvNotification(context);
    }

    // ------------------------------------------------------------ black mode

    // Cached result of the root probe below; null = not probed yet.
    private static volatile List<File> blPowerNodesCache;

    // Finds bl_power nodes via root. The app process itself usually cannot
    // even list /sys/class/backlight (SELinux denies appdomain access on
    // Pixels), so probing with plain File checks false-negatives even when
    // root has been granted. Blocking; call from a background thread.
    // Returns null if root could not be obtained.
    public static List<File> probeBlPowerNodes() {
        ShellResult id = runRoot("id -u");
        if (!id.ok() || !"0".equals(id.output.trim())) {
            Log.w(TAG, "black mode: root not available (exit=" + id.exitCode
                    + " out=" + id.output + ")");
            return null;
        }
        List<File> nodes = new ArrayList<>();
        ShellResult ls = runRoot("ls /sys/class/backlight/*/bl_power 2>/dev/null");
        if (ls.ok()) {
            for (String line : ls.output.split("\n")) {
                String path = line.trim();
                if (path.startsWith("/sys/"))
                    nodes.add(new File(path));
            }
        }
        // kabu.29: only the built-in panel node may be powered down.
        // Writing every bl_power node also darkened the external
        // display when it registered its own backlight node.
        List<File> builtIn = new ArrayList<>();
        List<File> unknown = new ArrayList<>();
        for (File node : nodes) {
            String path = node.getAbsolutePath().toLowerCase(java.util.Locale.ROOT);
            if (path.contains("hdmi") || path.contains("displayport")
                    || path.contains("external") || path.contains("usb")
                    || path.contains("typec") || path.contains("/dp"))
                continue;
            if (path.contains("panel") || path.contains("internal")
                    || path.contains("lcd") || path.contains("oled")
                    || path.contains("builtin"))
                builtIn.add(node);
            else
                unknown.add(node);
        }
        List<File> selected = !builtIn.isEmpty() ? builtIn
                : (unknown.size() == 1 ? unknown : builtIn);
        blPowerNodesCache = selected;
        Log.i(TAG, "black mode: bl_power nodes via root: " + nodes
                + " built-in only: " + selected);
        return selected;
    }

    // Cheap UI-thread check. kabu.29: always supported as a feature:
    // panel mode falls back to the black clock when root / a built-in
    // bl_power node is unavailable, so the UI must not hide or disable
    // the black-screen controls (that read as "root mode is gone").
    public static boolean blackModeSupported() {
        return true;
    }

    public static boolean isBlackModeActive(Context context) {
        SharedPreferences prefs = U.getPrefMain(context);
        return prefs.getBoolean(KEY_BLACK_ACTIVE, false)
                || prefs.getBoolean(KEY_BLACK_CLOCK_ACTIVE, false);
    }

    // Powers the built-in panel off (on=true, bl_power=4) or back on
    // (on=false, via the idempotent restoreBlackMode). Blocking; call from a
    // background thread.
    public static boolean setBlackMode(Context context, boolean on, boolean showToast) {
        cancelPendingBlackDelay(on ? "manual-black-on" : "manual-black-off");
        if (!on)
            return restoreBlackMode(context, showToast, "off");
        return activateBlackMode(context, showToast);
    }

    private static boolean setBlackModeInternal(Context context, boolean on, boolean showToast) {
        if (!on)
            return restoreBlackMode(context, showToast, "off");
        SharedPreferences prefMain = U.getPrefMain(context);
        // kabu.29: close any black-clock activity first and give it a
        // moment to leave the built-in display, so its black frame is
        // not what the external display keeps showing.
        if (prefMain.getBoolean(KEY_BLACK_CLOCK_ACTIVE, false)) {
            stopBlackClock(context);
            try { Thread.sleep(300); } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        List<File> nodes = probeBlPowerNodes();
        if (nodes == null) {
            if (showToast)
                toast(context, R.string.fork_black_no_root);
            return false;
        }
        if (nodes.isEmpty()) {
            Log.w(TAG, "black mode: no bl_power node under /sys/class/backlight (via root)");
            if (showToast)
                toast(context, R.string.fork_black_no_node);
            return false;
        }
        // Marker first (synchronously), so every end path knows the panel
        // may be dark even if the process dies before the verify below.
        prefMain.edit().putBoolean(KEY_BLACK_PENDING, true).commit();
        boolean success = false;
        String lastError = "";
        for (File node : nodes) {
            ShellResult result = runRoot("echo 4 > " + node.getAbsolutePath());
            if (result.ok()) {
                ShellResult check = runRoot("cat " + node.getAbsolutePath());
                if (check.ok() && check.output.trim().startsWith("4"))
                    success = true;
                else {
                    lastError = "read-back=" + check.output.trim();
                    Log.w(TAG, "black mode: verify failed for " + node
                            + " expected=4 got=" + check.output);
                }
            } else {
                lastError = result.output.trim();
                Log.w(TAG, "black mode: write failed for " + node
                        + " exit=" + result.exitCode + " out=" + result.output);
            }
        }
        if (success) {
            // bl_power alone leaves touch + ambient display alive, so a tap
            // still pulses the clock. Suppress doze gestures while black.
            suppressDozeGestures(context);
            prefMain.edit().putBoolean(KEY_BLACK_ACTIVE, true).commit();
            requestTileUpdate(context);
            scheduleBlackFailsafe(context);
            scheduleBlackWatchdog(context);
            // kabu.19: screen-off auto-off for the dongle daemon
            syncUsbDongle(context, false);
            updateTvNotification(context);
            if (prefMain.getBoolean(KEY_TOUCH_GUARD, false))
                startTouchGuard(context);
            Log.i(TAG, "black mode ON");
        } else {
            // A write may have landed even though no verify passed (some
            // drivers read back differently): undo it instead of leaving a
            // dark panel that nothing knows about.
            Log.w(TAG, "black mode: failed to set bl_power=4, restoring");
            restoreBlackMode(context, false, "on-failed");
            if (showToast)
                toastText(context, context.getString(R.string.fork_black_write_failed)
                        + (lastError.isEmpty() ? "" : " (" + lastError + ")"));
        }
        return success;
    }

    // kabu.16: the single restore path for every way screen output ends
    // (disconnect, virtual display removed, service stop, failsafe, manual
    // off, app restart). Idempotent: safe to call any number of times, and
    // cheap (no root) when nothing was ever applied. Writes bl_power=0 to
    // every node whatever its current value, verifies, retries root up to
    // three times, then restores doze gestures. Flags are cleared only after
    // a verified restore, so a failed attempt is retried by the next path.
    // Blocking; call from a background thread.
    public static boolean restoreBlackMode(Context context, boolean showToast, String reason) {
        cancelPendingBlackDelay("restore:" + reason);
        SharedPreferences prefMain = U.getPrefMain(context);
        // Non-root parts first: they cannot fail and must not wait on su.
        stopBlackClock(context);
        stopTouchGuard(context);
        // kabu.17: the failsafe alarm is cancelled only once the panel is
        // known to be back (below). Cancelling it up front left a panel
        // whose restore failed dark with no timer to retry it.
        boolean needRoot = prefMain.getBoolean(KEY_BLACK_ACTIVE, false)
                || prefMain.getBoolean(KEY_BLACK_PENDING, false)
                || prefMain.getString(KEY_BLACK_DOZE_SAVED, null) != null;
        if (!needRoot) {
            cancelBlackFailsafe(context);
            cancelBlackWatchdog(context);
            requestTileUpdate(context);
            updateTvNotification(context);
            return true;
        }
        boolean panelOk = false;
        String lastError = "";
        for (int attempt = 0; attempt < 3 && !panelOk; attempt++) {
            if (attempt > 0) {
                try { Thread.sleep(1000); } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            List<File> nodes = probeBlPowerNodes();
            if (nodes == null) {
                lastError = "root";
                continue;
            }
            boolean all = true;
            for (File node : nodes) {
                runRoot("echo 0 > " + node.getAbsolutePath());
                ShellResult check = runRoot("cat " + node.getAbsolutePath());
                if (!check.ok() || !check.output.trim().startsWith("0")) {
                    all = false;
                    lastError = node.getName() + " read-back=" + check.output.trim();
                    Log.w(TAG, "black restore: verify failed for " + node
                            + " got=" + check.output);
                }
            }
            panelOk = all; // no nodes at all also counts as restored
        }
        boolean dozeOk = panelOk && restoreDozeGestures(context);
        if (panelOk) {
            SharedPreferences.Editor editor = prefMain.edit()
                    .putBoolean(KEY_BLACK_ACTIVE, false)
                    .remove(KEY_BLACK_PENDING);
            editor.commit();
            if (dozeOk) {
                cancelBlackFailsafe(context);
                cancelBlackWatchdog(context);
            } else {
                // Keep the watchdog armed so saved doze keys are retried
                // instead of leaving blackModeNeedsRestore() stuck true.
                scheduleBlackWatchdog(context);
            }
            // kabu.19: panel back on -> resume dongle daemon if auto-off
            syncUsbDongle(context, false);
        }
        requestTileUpdate(context);
        updateTvNotification(context);
        Log.i(TAG, "black restore (" + reason + "): panel=" + panelOk + " doze=" + dozeOk
                + (lastError.isEmpty() ? "" : " err=" + lastError));
        if (!panelOk && (showToast || !"off".equals(reason)))
            toastText(context, context.getString(R.string.fork_black_restore_failed)
                    + (lastError.isEmpty() ? "" : " (" + lastError + ")"));
        return panelOk;
    }

    public static void restoreBlackModeAsync(final Context context, final String reason) {
        final Context appContext = context.getApplicationContext();
        runAsync(() -> restoreBlackMode(appContext, false, reason));
    }

    // True when black mode may have left anything behind (panel, doze keys).
    public static boolean blackModeNeedsRestore(Context context) {
        SharedPreferences prefMain = U.getPrefMain(context);
        return prefMain.getBoolean(KEY_BLACK_ACTIVE, false)
                || prefMain.getBoolean(KEY_BLACK_CLOCK_ACTIVE, false)
                || prefMain.getBoolean(KEY_BLACK_PENDING, false)
                || prefMain.getString(KEY_BLACK_DOZE_SAVED, null) != null;
    }

    private static final String[] DOZE_KEYS = {
            "doze_always_on", "doze_tap_gesture",
            "doze_pulse_on_double_tap", "wake_gesture_enabled"
    };

    private static void suppressDozeGestures(Context context) {
        SharedPreferences prefMain = U.getPrefMain(context);
        if (prefMain.getString(KEY_BLACK_DOZE_SAVED, null) != null)
            return;
        StringBuilder saved = new StringBuilder();
        for (String key : DOZE_KEYS) {
            ShellResult get = runRoot("settings get secure " + key);
            if (!get.ok()) {
                // Could not read the original value: leave this key alone so
                // restore does not delete a setting the user had configured.
                Log.w(TAG, "doze: skipping " + key + " (get failed: " + get.output + ")");
                continue;
            }
            String value = get.output.trim();
            if (saved.length() > 0)
                saved.append(';');
            saved.append(key).append('=').append(value);
            runRoot("settings put secure " + key + " 0");
        }
        prefMain.edit().putString(KEY_BLACK_DOZE_SAVED, saved.toString()).apply();
        Log.i(TAG, "doze gestures suppressed, saved=" + saved);
    }

    private static boolean restoreDozeGestures(Context context) {
        SharedPreferences prefMain = U.getPrefMain(context);
        String saved = prefMain.getString(KEY_BLACK_DOZE_SAVED, null);
        if (saved == null)
            return true;
        boolean ok = true;
        for (String pair : saved.split(";")) {
            int eq = pair.indexOf('=');
            if (eq <= 0)
                continue;
            String key = pair.substring(0, eq);
            String value = pair.substring(eq + 1);
            ShellResult r = ("null".equals(value) || value.isEmpty())
                    ? runRoot("settings delete secure " + key)
                    : runRoot("settings put secure " + key + " " + value);
            if (!r.ok())
                ok = false;
        }
        // Keep the saved values when a put failed, so the next restore
        // path tries again instead of losing the user's settings.
        if (ok)
            prefMain.edit().remove(KEY_BLACK_DOZE_SAVED).commit();
        Log.i(TAG, "doze gestures restored: " + ok);
        return ok;
    }

    public static void toggleBlackModeAsync(final Context context) {
        final Context appContext = context.getApplicationContext();
        // A stuck state (pending marker / saved doze keys but ACTIVE false,
        // e.g. after a failed verify) must restore, not turn black again.
        runAsync(() -> setBlackMode(appContext,
                !blackModeNeedsRestore(appContext), true));
    }

    // Self-recovery for "black mode left on, cable already unplugged"
    // (disconnect missed while asleep / process killed). Safe to call on
    // every app start and resume; no-op when a display is connected.
    public static void recoverIfStuck(final Context context) {
        final Context appContext = context.getApplicationContext();
        if (!blackModeNeedsRestore(appContext)) {
            updateTvNotification(appContext);
            return;
        }
        // kabu.19: re-arm the watchdog and revive the connection service
        // even when a display is still connected, so a later unplug is
        // not missed if the original alarm chain died while frozen.
        scheduleBlackWatchdog(appContext);
        ensureDisplayConnectionService(appContext);
        DisplayManager dm = (DisplayManager) appContext.getSystemService(Context.DISPLAY_SERVICE);
        if (com.farmerbb.secondscreen.service.DisplayConnectionService
                .countExternalDisplays(dm) == 0) {
            long now = android.os.SystemClock.elapsedRealtime();
            if (lastRecoverAttemptMs != 0L && now - lastRecoverAttemptMs < 3000L)
                return;
            lastRecoverAttemptMs = now;
            Log.w(TAG, "recoverIfStuck: black state with no external display, restoring");
            runAsync(() -> {
                restoreBlackMode(appContext, true, "recover");
                updateTvNotification(appContext);
            });
        } else {
            updateTvNotification(appContext);
        }
    }

    private static void requestTileUpdate(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                TileService.requestListeningState(context,
                        new ComponentName(context, BlackTileService.class));
            } catch (Throwable t) {
                Log.w(TAG, "requestListeningState failed", t);
            }
        }
    }

    // Safety net: if black mode was left on but no external display is
    // connected anymore (e.g. the app was killed), restore the panel.
    public static void restoreBlackModeIfNoDisplay(final Context context) {
        final Context appContext = context.getApplicationContext();
        if (!blackModeNeedsRestore(appContext))
            return;
        DisplayManager dm = (DisplayManager) appContext.getSystemService(Context.DISPLAY_SERVICE);
        // Count real external displays only; a screen recording or cast
        // virtual display must not keep the panel dark.
        if (com.farmerbb.secondscreen.service.DisplayConnectionService
                .countExternalDisplays(dm) == 0)
            runAsync(() -> restoreBlackMode(appContext, false, "no-display"));
    }

    // Adds a black-mode toggle action to a notification being built.
    public static void addBlackModeAction(NotificationCompat.Builder builder,
                                          Context context, int requestCode) {
        if (!blackModeSupported())
            return;
        builder.addAction(0, context.getString(R.string.fork_black_toggle),
                blackServicePendingIntent(context, BlackModeService.ACTION_TOGGLE, requestCode));
    }

    // ------------------------------------------------------------ full auto

    // Resolves which profile full-auto mode should load: the configured
    // auto-start profile if set, otherwise the only profile if exactly one
    // exists. Returns null when the target cannot be determined.
    public static String resolveFullAutoProfile(Context context) {
        return resolveFullAutoProfile(context, -1);
    }

    public static String resolveFullAutoProfile(Context context, int displayId) {
        SharedPreferences prefMain = U.getPrefMain(context);
        // Per-display assignment wins over the global auto-start profile.
        if (displayId >= 0) {
            Display display = getDisplay(context, displayId);
            if (display != null) {
                String mapped = prefMain.getString(
                        KEY_DISPLAY_PROFILE_PREFIX + displayKey(display), null);
                if (mapped != null
                        && new File(context.getFilesDir() + File.separator + mapped).exists())
                    return mapped;
            }
        }
        String filename = prefMain.getString("hdmi_load_profile", "show_list");
        if (!"show_list".equals(filename)) {
            File file = new File(context.getFilesDir() + File.separator + filename);
            if (file.exists())
                return filename;
        }
        String[][] profiles = U.listProfiles(context);
        if (profiles != null && profiles[0] != null && profiles[0].length == 1)
            return profiles[0][0];
        return null;
    }

    // ------------------------------------------- kabu.13: display profiles

    private static Display getDisplay(Context context, int displayId) {
        DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        return dm != null ? dm.getDisplay(displayId) : null;
    }

    // Stable-ish key for an external display: name + physical resolution.
    public static String displayKey(Display display) {
        String name = display.getName() != null ? display.getName() : "display";
        int w = 0, h = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Display.Mode mode = display.getMode();
            if (mode != null) {
                w = mode.getPhysicalWidth();
                h = mode.getPhysicalHeight();
            }
        }
        return (name + "_" + w + "x" + h).replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    private static void recordConnectedDisplay(Context context, int displayId) {
        if (displayId < 0)
            return;
        Display display = getDisplay(context, displayId);
        if (display == null)
            return;
        U.getPrefMain(context).edit()
                .putString(KEY_LAST_DISPLAY_KEY, displayKey(display))
                .putString(KEY_LAST_DISPLAY_NAME,
                        (display.getName() != null ? display.getName() : "Display")
                                + " (" + displayKey(display) + ")")
                .apply();
        Log.i(TAG, "connected display: " + displayKey(display));
    }

    // ------------------------------------------------ kabu.13: touch guard

    public static void startTouchGuard(Context context) {
        try {
            Intent intent = new Intent(context,
                    com.farmerbb.secondscreen.service.TouchGuardService.class);
            context.startService(intent);
        } catch (Throwable t) {
            Log.w(TAG, "startTouchGuard failed", t);
        }
    }

    public static void stopTouchGuard(Context context) {
        try {
            context.stopService(new Intent(context,
                    com.farmerbb.secondscreen.service.TouchGuardService.class));
        } catch (Throwable t) {
            Log.w(TAG, "stopTouchGuard failed", t);
        }
    }

    // --------------------------------------------- kabu.13: black failsafe

    // AlarmManager instead of an in-process Handler: the failsafe exists for
    // the case where something goes wrong, and a killed process would lose a
    // Handler callback and leave the panel dark with no timer.
    private static PendingIntent failsafeIntent(Context context, int flags) {
        return blackServicePendingIntent(context, BlackModeService.ACTION_OFF, 0xB1AC, flags);
    }

    private static void scheduleBlackFailsafe(final Context context) {
        cancelBlackFailsafe(context);
        int hours = 0;
        try {
            hours = Integer.parseInt(U.getPrefMain(context)
                    .getString(KEY_BLACK_FAILSAFE_HOURS, "0"));
        } catch (Exception ignored) {}
        if (hours <= 0)
            return;
        android.app.AlarmManager am = (android.app.AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        if (am == null)
            return;
        long at = android.os.SystemClock.elapsedRealtime() + hours * 3600_000L;
        PendingIntent pi = failsafeIntent(context, PendingIntent.FLAG_UPDATE_CURRENT);
        // allow-while-idle also puts the app on the temporary allowlist so
        // the service start is permitted from the background.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            am.setAndAllowWhileIdle(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
        else
            am.set(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
        Log.i(TAG, "black mode failsafe scheduled in " + hours + "h");
    }

    private static void cancelBlackFailsafe(Context context) {
        PendingIntent pi = failsafeIntent(context, PendingIntent.FLAG_NO_CREATE);
        if (pi == null)
            return;
        android.app.AlarmManager am = (android.app.AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        if (am != null)
            am.cancel(pi);
        pi.cancel();
    }

    // ------------------------------------------- kabu.13: input optimization

    // While connected: hide the virtual keyboard when a hardware keyboard is
    // present and apply the configured pointer speed. Original values are
    // saved and restored on disconnect; keys that cannot be read are skipped.
    private static void applyInputOptimization(Context context, boolean connected) {
        SharedPreferences prefMain = U.getPrefMain(context);
        if (connected) {
            if (prefMain.getString(KEY_INPUT_SAVED, null) != null)
                return;
            String pointerSpeed = prefMain.getString(KEY_POINTER_SPEED, "0");
            String[][] settings = {
                    {"secure", "show_ime_with_hard_keyboard", "0"},
                    {"system", "pointer_speed", pointerSpeed},
            };
            StringBuilder saved = new StringBuilder();
            for (String[] setting : settings) {
                ShellResult get = runShell("settings get " + setting[0] + " " + setting[1]);
                if (!get.ok()) {
                    Log.w(TAG, "input opt: skipping " + setting[1]
                            + " (get failed: " + get.output + ")");
                    continue;
                }
                if (saved.length() > 0)
                    saved.append(';');
                saved.append(setting[0]).append(':').append(setting[1])
                        .append('=').append(get.output.trim());
                runShell("settings put " + setting[0] + " " + setting[1] + " " + setting[2]);
            }
            prefMain.edit().putString(KEY_INPUT_SAVED, saved.toString()).commit();
        } else {
            String saved = prefMain.getString(KEY_INPUT_SAVED, null);
            if (saved == null)
                return;
            for (String pair : saved.split(";")) {
                int eq = pair.indexOf('=');
                int colon = pair.indexOf(':');
                if (eq <= 0 || colon <= 0)
                    continue;
                String ns = pair.substring(0, colon);
                String key = pair.substring(colon + 1, eq);
                String value = pair.substring(eq + 1);
                if ("null".equals(value) || value.isEmpty())
                    runShell("settings delete " + ns + " " + key);
                else
                    runShell("settings put " + ns + " " + key + " " + value);
            }
            prefMain.edit().remove(KEY_INPUT_SAVED).commit();
        }
    }

    // ---------------------------------------------- kabu.13: charge control

    // Candidate charge-limit nodes (very device dependent). Only limit-type
    // nodes are touched; original values are saved and restored. Any failure
    // is logged/toasted and never crashes.
    private static final String[][] CHARGE_NODES = {
            // charge_control_limit is NOT a percentage: on Qualcomm and most
            // kernels it is a thermal charge-current step (0..charge_control_limit_max),
            // so writing 80 there either fails or throttles/stops charging.
            {"/sys/class/power_supply/battery/charge_control_end_threshold", "80"},
            {"/sys/class/power_supply/battery/charge_limit", "80"},
    };

    private static void applyChargeLimit(Context context, boolean connected) {
        SharedPreferences prefMain = U.getPrefMain(context);
        try {
            if (connected) {
                if (prefMain.getString(KEY_CHARGE_SAVED, null) != null)
                    return;
                for (String[] node : CHARGE_NODES) {
                    ShellResult cat = runRoot("cat " + node[0] + " 2>/dev/null");
                    if (!cat.ok() || cat.output.trim().isEmpty())
                        continue;
                    String original = cat.output.trim().split("\\s+")[0];
                    ShellResult write = runRoot("echo " + node[1] + " > " + node[0]);
                    ShellResult check = runRoot("cat " + node[0]);
                    if (write.ok() && check.output.trim().startsWith(node[1])) {
                        prefMain.edit().putString(KEY_CHARGE_SAVED,
                                node[0] + "=" + original).commit();
                        toastText(context, "充電上限を" + node[1] + "%に設定: " + node[0]);
                        return;
                    }
                    Log.w(TAG, "charge limit write failed for " + node[0]
                            + ": " + write.output + " readback=" + check.output);
                }
                toastText(context, "充電制御ノードが見つかりませんでした（端末非対応）");
            } else {
                String saved = prefMain.getString(KEY_CHARGE_SAVED, null);
                if (saved == null)
                    return;
                int eq = saved.lastIndexOf('=');
                if (eq > 0) {
                    ShellResult r = runRoot("echo " + saved.substring(eq + 1)
                            + " > " + saved.substring(0, eq));
                    if (!r.ok())
                        Log.w(TAG, "charge limit restore failed: " + r.output);
                }
                prefMain.edit().remove(KEY_CHARGE_SAVED).commit();
            }
        } catch (Throwable t) {
            Log.w(TAG, "applyChargeLimit failed", t);
        }
    }

    // ------------------------------------------------ kabu.13: auto launch

    // kabu.20: launch the selected app immediately on the external display.
    // Handles Android 14+ BAL restrictions via Shizuku/root `am start` fallback
    // and supports TV-only apps via getLeanbackLaunchIntentForPackage().
    // kabu.27: interpret am start lines accurately so `Warning: Activity not started`
    // when the app is already running on the target display is treated as success,
    // only fail-toast on genuine failures, and never show raw Intent/command output.
    private static void autoLaunchAppNow(final Context context, final int displayId,
                                         final String pkg, final boolean forceStopFirst) {
        int lastReasonRes = 0;
        String lastDetail = "";
        try {
            if (forceStopFirst) {
                runRoot("setprop " + TV_FLAG_PROP + " 1");
                ShellResult stop = runRoot("am force-stop " + pkg);
                if (!stop.ok())
                    runShell("am force-stop " + pkg);
                // Allow ActivityManager to finish tearing down the old process
                // before launching the fresh TV-UI instance.
                try { Thread.sleep(250); } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            PackageManager pm = context.getPackageManager();
            Intent intent = pm.getLaunchIntentForPackage(pkg);
            boolean leanback = false;
            if (intent == null) {
                intent = pm.getLeanbackLaunchIntentForPackage(pkg);
                leanback = (intent != null);
            }
            if (intent == null) {
                Log.w(TAG, "auto-launch: no launch intent for " + pkg);
                toastAutoLaunchFailure(context, displayId, pkg, R.string.fork_autolaunch_reason_no_intent);
                return;
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            ComponentName comp = intent.getComponent();
            String category = leanback
                    ? Intent.CATEGORY_LEANBACK_LAUNCHER : Intent.CATEGORY_LAUNCHER;
            String targetArg = comp != null
                    ? ("-n " + comp.flattenToShortString()) : ("-p " + pkg);

            // kabu.26: always fire the first attempt immediately (0ms delay),
            // do not gate on Superuser.available(false) cache, fall back from
            // Shizuku to root immediately within the same attempt, and retry
            // with short backoffs while the external DisplayContent settles.
            final int[] retryDelaysMs = {0, 250, 500, 800};
            boolean useClearTask = false;
            boolean sawTaskWarning = false;
            for (int attempt = 0; attempt < retryDelaysMs.length; attempt++) {
                if (retryDelaysMs[attempt] > 0) {
                    try { Thread.sleep(retryDelaysMs[attempt]); } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                if (getDisplay(context, displayId) == null) {
                    Log.i(TAG, "auto-launch aborted: display " + displayId + " disconnected");
                    return;
                }
                String flagsHex = useClearTask ? "0x10208000" : "0x10200000";
                String cmd = "am start --user 0 --display " + displayId
                        + " -a android.intent.action.MAIN -c " + category
                        + " -f " + flagsHex + " " + targetArg;

                // kabu.28: root first. Shizuku runs as shell (uid 2000),
                // and shell is denied `am start --display <non-default>`
                // (Permission Denial ... with launchDisplayId), which is
                // exactly the toast seen for Projectivy. Only if root
                // fails do we try the Shizuku route.
                ShellResult r = runRoot(cmd);
                if (isAmStartFailure(r) && shizukuGranted()) {
                    Log.w(TAG, "auto-launch root attempt " + (attempt + 1)
                            + " failed (" + r.output + "), retrying via shizuku");
                    ShellResult r2 = runShell(cmd);
                    if (!isAmStartFailure(r2) || isAmStartTaskWarning(r2))
                        r = r2;
                }

                boolean failed = isAmStartFailure(r);
                boolean taskWarning = !failed && isAmStartTaskWarning(r);
                if (!failed && !taskWarning) {
                    Log.i(TAG, "auto-launched (" + r.via + ", attempt " + (attempt + 1)
                            + ") " + pkg + " on display " + displayId);
                    return;
                }
                if (taskWarning) {
                    sawTaskWarning = true;
                    // If the target app is already active/visible on the external display,
                    // bringing its task to front IS a successful launch.
                    Boolean onTarget = isPackageOnDisplay(displayId, pkg);
                    if (Boolean.TRUE.equals(onTarget)) {
                        Log.i(TAG, "auto-launch: " + pkg + " already active on display "
                                + displayId + " (attempt " + (attempt + 1) + ", via=" + r.via + ")");
                        return;
                    }
                    // Existing task on built-in display prevented opening on external display;
                    // retry with FLAG_ACTIVITY_CLEAR_TASK on next attempt.
                    useClearTask = true;
                    lastReasonRes = R.string.fork_autolaunch_reason_existing_task;
                    lastDetail = r.via + ": " + extractAmStartMessage(r);
                    Log.w(TAG, "auto-launch attempt " + (attempt + 1)
                            + " task warning (onTarget=" + onTarget + "): " + lastDetail);
                } else {
                    lastReasonRes = classifyAmStartFailure(r);
                    lastDetail = r.via + " exit=" + r.exitCode + ": " + extractAmStartMessage(r);
                    Log.w(TAG, "auto-launch attempt " + (attempt + 1) + " failed: " + lastDetail);
                }
            }

            if (getDisplay(context, displayId) == null) {
                Log.i(TAG, "auto-launch aborted before fallback: display " + displayId + " disconnected");
                return;
            }
            if (sawTaskWarning && Boolean.TRUE.equals(isPackageOnDisplay(displayId, pkg))) {
                Log.i(TAG, "auto-launch: " + pkg + " confirmed on display " + displayId + " after retries");
                return;
            }

            // kabu.28: mirror-mode fallback. When the external display
            // is a mirror of the built-in one there is no separate task
            // stack to launch onto, and --display is denied; launching
            // on the built-in display is what actually shows on the TV.
            // This is also the only way a HOME/launcher activity (e.g.
            // Projectivy) can come to the front.
            {
                String homeCmd = "am start --user 0"
                        + " -a android.intent.action.MAIN -c " + category
                        + " -f " + (useClearTask ? "0x10208000" : "0x10200000")
                        + " " + targetArg;
                ShellResult hr = runRoot(homeCmd);
                if (isAmStartFailure(hr) && shizukuGranted()) {
                    ShellResult hr2 = runShell(homeCmd);
                    if (!isAmStartFailure(hr2) || isAmStartTaskWarning(hr2))
                        hr = hr2;
                }
                if (!isAmStartFailure(hr)
                        && (Boolean.TRUE.equals(isPackageOnDisplay(displayId, pkg))
                        || Boolean.TRUE.equals(isPackageOnDisplay(Display.DEFAULT_DISPLAY, pkg))
                        || !isAmStartTaskWarning(hr))) {
                    Log.i(TAG, "auto-launched on built-in display (mirror fallback, "
                            + hr.via + "): " + pkg);
                    return;
                }
                Log.w(TAG, "auto-launch built-in fallback failed: " + hr.via
                        + " exit=" + hr.exitCode + ": " + extractAmStartMessage(hr));
            }

            Log.w(TAG, "auto-launch shell unsuccessful after retries (" + lastDetail
                    + "), trying startActivity fallback");
            if (useClearTask)
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ActivityOptions options = ActivityOptions.makeBasic();
                    options.setLaunchDisplayId(displayId);
                    context.startActivity(intent, options.toBundle());
                } else {
                    context.startActivity(intent);
                }
                Log.i(TAG, "auto-launched via startActivity fallback: " + pkg + " on display " + displayId);
            } catch (Throwable externalError) {
                // kabu.28: built-in display fallback (mirror mode / HOME).
                Log.w(TAG, "auto-launch startActivity on display " + displayId
                        + " failed, trying built-in display", externalError);
                context.startActivity(intent);
                Log.i(TAG, "auto-launched via startActivity built-in fallback: " + pkg);
            }
        } catch (Throwable t) {
            if (Boolean.TRUE.equals(isPackageOnDisplay(displayId, pkg))
                    || Boolean.TRUE.equals(isPackageOnDisplay(Display.DEFAULT_DISPLAY, pkg))) {
                Log.i(TAG, "auto-launch: " + pkg + " confirmed on display " + displayId
                        + " despite fallback exception (" + t.getClass().getSimpleName() + ")");
                return;
            }
            int reasonRes = lastReasonRes != 0 ? lastReasonRes
                    : (t instanceof SecurityException
                    ? R.string.fork_autolaunch_reason_blocked
                    : R.string.fork_autolaunch_reason_unknown);
            Log.w(TAG, "auto-launch failed for " + pkg + " (" + lastDetail + ")", t);
            toastAutoLaunchFailure(context, displayId, pkg, reasonRes);
        }
    }

    private static boolean isAmStartFailure(ShellResult r) {
        if (r == null || !r.ok())
            return true;
        String out = r.output;
        if (out == null || out.isEmpty())
            return false;
        for (String rawLine : out.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("Starting:") || line.startsWith("Warning:"))
                continue;
            if (line.startsWith("Error:") || line.contains("Exception")
                    || line.contains("Permission Denial")
                    || line.contains("does not exist")
                    || line.contains("Unable to resolve")
                    || line.contains("not allowed")
                    || line.contains("Cannot start")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAmStartTaskWarning(ShellResult r) {
        return r != null && r.output != null
                && r.output.contains("Warning: Activity not started");
    }

    // Extracts the diagnostic Error/Warning line (never the benign `Starting: Intent` line) for logs.
    private static String extractAmStartMessage(ShellResult r) {
        if (r == null || r.output == null || r.output.trim().isEmpty())
            return "exit=" + (r != null ? r.exitCode : -1);
        for (String rawLine : r.output.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("Error:") || line.startsWith("Warning:") || line.contains("Exception"))
                return line;
        }
        return summarizeFirstLine(r.output);
    }

    private static int classifyAmStartFailure(ShellResult r) {
        if (r == null || "none".equals(r.via))
            return R.string.fork_autolaunch_reason_permission;
        String out = r.output != null ? r.output : "";
        if (out.contains("Permission Denial") || out.contains("not allowed")
                || out.contains("root execution failed") || r.exitCode == 126 || r.exitCode == 127)
            return R.string.fork_autolaunch_reason_permission;
        if (out.contains("does not exist") || out.contains("Unable to resolve"))
            return R.string.fork_autolaunch_reason_not_found;
        if (out.contains("SecurityException"))
            return R.string.fork_autolaunch_reason_blocked;
        return R.string.fork_autolaunch_reason_unknown;
    }

    // Checks via `dumpsys window displays` (falling back to `dumpsys activity activities`)
    // whether `pkg` currently has a window/activity on `displayId`. Returns null if dumpsys failed.
    private static Boolean isPackageOnDisplay(int displayId, String pkg) {
        if (displayId < 0 || pkg == null || pkg.isEmpty())
            return null;
        ShellResult win = runShell("dumpsys window displays");
        if (win.ok() && win.output != null && !win.output.isEmpty()) {
            Boolean parsed = parseDisplayDumpForPackage(win.output, displayId, pkg, true);
            if (Boolean.TRUE.equals(parsed))
                return true;
            if (parsed != null)
                return false;
        }
        ShellResult act = runShell("dumpsys activity activities");
        if (act.ok() && act.output != null && !act.output.isEmpty()) {
            return parseDisplayDumpForPackage(act.output, displayId, pkg, false);
        }
        return null;
    }

    private static Boolean parseDisplayDumpForPackage(String dump, int displayId,
                                                      String pkg, boolean windowDump) {
        boolean sawAnyDisplay = false;
        boolean inTarget = false;
        String targetWinMarker = "mDisplayId=" + displayId;
        String targetActMarker = "Display #" + displayId;
        for (String rawLine : dump.split("\n")) {
            String line = rawLine.trim();
            if (windowDump) {
                if (line.startsWith("Display:") && line.contains("mDisplayId=")) {
                    sawAnyDisplay = true;
                    inTarget = line.contains(targetWinMarker + " ")
                            || line.endsWith(targetWinMarker);
                    continue;
                }
            } else {
                if (line.startsWith("Display #")) {
                    sawAnyDisplay = true;
                    inTarget = line.equals(targetActMarker)
                            || line.startsWith(targetActMarker + " ")
                            || line.startsWith(targetActMarker + ":");
                    continue;
                }
            }
            if (inTarget && (line.contains(pkg + "/")
                    || line.contains(" " + pkg + " ")
                    || line.contains(" " + pkg + "}"))) {
                return true;
            }
        }
        return sawAnyDisplay ? false : null;
    }

    private static String getAppLabel(Context context, String pkg) {
        try {
            PackageManager pm = context.getPackageManager();
            CharSequence label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            if (label != null && label.length() > 0)
                return label.toString();
        } catch (Throwable ignored) {}
        return pkg;
    }

    private static void toastAutoLaunchFailure(Context context, int displayId,
                                               String pkg, int reasonRes) {
        if (getDisplay(context, displayId) == null)
            return;
        long now = android.os.SystemClock.elapsedRealtime();
        String key = displayId + ":" + pkg + ":" + reasonRes;
        synchronized (AUTOLAUNCH_TOAST_LOCK) {
            if (key.equals(lastAutoLaunchToastKey) && now - lastAutoLaunchToastMs < 4000L)
                return;
            lastAutoLaunchToastKey = key;
            lastAutoLaunchToastMs = now;
        }
        String appName = getAppLabel(context, pkg);
        String reason = context.getString(reasonRes);
        toastText(context, context.getString(R.string.fork_autolaunch_failed, appName, reason));
    }

    // -------------------------------------- kabu.16: remote (mouse) input

    // "remote" = keep remote/mouse input on the external display.
    public static boolean preferRemoteInput(Context context) {
        return "remote".equals(U.getPrefMain(context).getString(KEY_INPUT_TARGET, "auto"));
    }

    // Starts a no-UI activity on the external display so it becomes the
    // top-focused display (key events and the mouse pointer follow it),
    // then finishes immediately; focus stays on that display.
    public static void focusExternalDisplay(final Context context, final int displayId,
                                            long delayMs) {
        if (displayId < 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                if (getDisplay(context, displayId) == null)
                    return;
                Intent intent = new Intent(context,
                        com.farmerbb.secondscreen.activity.FocusExternalActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                ActivityOptions options = ActivityOptions.makeBasic();
                options.setLaunchDisplayId(displayId);
                context.startActivity(intent, options.toBundle());
                Log.i(TAG, "input focus handed to display " + displayId);
            } catch (Throwable t) {
                Log.w(TAG, "focusExternalDisplay failed", t);
            }
        }, delayMs);
    }

    // Returns the id of the first real external display, or -1.
    public static int firstExternalDisplayId(Context context) {
        DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null)
            return -1;
        for (Display d : dm.getDisplays())
            if (com.farmerbb.secondscreen.service.DisplayConnectionService.isExternalDisplay(d))
                return d.getDisplayId();
        return -1;
    }

    // ---------------------------------------------- kabu.16: TV UI apps

    // Which UI an app shows (TV / phone) is decided when its process starts,
    // so the selected apps are force-stopped on connect and on disconnect;
    // the next launch picks up the new mode.
    //
    // Root alone cannot put an app into TV mode: UiModeManagerService fixes
    // the TELEVISION ui mode type at boot from the leanback/television
    // features, `cmd uimode` only offers night/car mode, and
    // ro.build.characteristics is read once in zygote. The TV UI itself
    // therefore needs the Force TV LSPosed module (or Morphe-patched apps).
    // SecondScreen writes TV_FLAG_PROP so a module can follow the
    // connection state; the current Force TV module does not read it and
    // keeps its scoped apps in TV UI regardless.
    public static List<String> getTvApps(SharedPreferences prefs) {
        return parseTvApps(prefs.getString(KEY_TV_APPS, ""));
    }

    private static List<String> parseTvApps(String raw) {
        List<String> result = new ArrayList<>();
        if (raw == null || raw.isEmpty())
            return result;
        for (String pkg : raw.split(",")) {
            pkg = pkg.trim();
            if (pkg.matches("[A-Za-z0-9_.]+") && !result.contains(pkg))
                result.add(pkg);
        }
        return result;
    }

    public static boolean tvModuleInstalled(Context context) {
        try {
            context.getPackageManager().getPackageInfo(TV_MODULE_PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static void applyTvMode(Context context, boolean connected) {
        applyTvMode(context, connected, null);
    }

    private static void applyTvMode(Context context, boolean connected, String skipPkg) {
        SharedPreferences prefMain = U.getPrefMain(context);
        try {
            if (connected && !prefMain.getBoolean(KEY_TV_SWITCH, false))
                return;
            // On disconnect, undo only what a connect did (idempotent).
            if (!connected && !prefMain.getBoolean(KEY_TV_ACTIVE, false))
                return;
            List<String> apps;
            if (connected) {
                apps = getTvApps(prefMain);
                prefMain.edit().putBoolean(KEY_TV_ACTIVE, true)
                        .putString(KEY_TV_ACTIVE_APPS, android.text.TextUtils.join(",", apps))
                        .commit();
            } else if (prefMain.contains(KEY_TV_ACTIVE_APPS)) {
                // kabu.17: stop exactly what connect stopped, not the
                // current selection (it may have been edited meanwhile).
                apps = parseTvApps(prefMain.getString(KEY_TV_ACTIVE_APPS, ""));
            } else {
                apps = getTvApps(prefMain); // connected under kabu.16
            }
            ShellResult prop = runRoot("setprop " + TV_FLAG_PROP + " " + (connected ? "1" : "0"));
            if (!prop.ok())
                Log.w(TAG, "tv mode: setprop failed: " + prop.output);
            int stopped = 0;
            for (String pkg : apps) {
                if (pkg.equals(context.getPackageName()))
                    continue;
                if (skipPkg != null && pkg.equals(skipPkg)) {
                    stopped++;
                    continue;
                }
                ShellResult r = runRoot("am force-stop " + pkg);
                if (!r.ok())
                    r = runShell("am force-stop " + pkg);
                if (r.ok())
                    stopped++;
                else
                    Log.w(TAG, "tv mode: force-stop failed for " + pkg + ": " + r.output);
            }
            if (!connected)
                prefMain.edit().remove(KEY_TV_ACTIVE).remove(KEY_TV_ACTIVE_APPS).commit();
            Log.i(TAG, "tv mode " + (connected ? "on" : "off") + ": stopped "
                    + stopped + "/" + apps.size());
            if (apps.isEmpty())
                return;
            String msg = context.getString(connected
                    ? R.string.fork_tv_toast_on : R.string.fork_tv_toast_off,
                    stopped, apps.size());
            if (connected && !tvModuleInstalled(context))
                msg += "\n" + context.getString(R.string.fork_tv_toast_no_module);
            toastText(context, msg);
        } catch (Throwable t) {
            Log.w(TAG, "applyTvMode failed", t);
        }
    }

    // --------------------------------- black watchdog (missed disconnect)

    // While black mode is on, re-check every few minutes that an external
    // display is still connected. Covers the cable being unplugged while
    // the device is asleep or this process is frozen/killed, where
    // onDisplayRemoved may never be delivered. AlarmManager (not a
    // Handler) so it survives process death; the service start is allowed
    // via the allow-while-idle temporary allowlist.
    // kabu.19: 10 minutes, not 5. setAndAllowWhileIdle is quota-limited
    // in Doze to roughly one alarm per 9 minutes per app, so a 5-minute
    // chain gets deferred and can look dead after half a day frozen.
    private static final long BLACK_WATCHDOG_MS = 10 * 60_000L;

    private static PendingIntent blackWatchdogIntent(Context context, int flags) {
        // Use a BroadcastReceiver instead of getForegroundService so inexact
        // allow-while-idle alarms on Android 12+ never fail or crash with
        // ForegroundServiceStartNotAllowedException.
        Intent intent = new Intent(context,
                com.farmerbb.secondscreen.receiver.BlackWatchdogReceiver.class);
        intent.setAction(com.farmerbb.secondscreen.receiver.BlackWatchdogReceiver.ACTION_CHECK);
        return PendingIntent.getBroadcast(context, 0xB1AD, intent,
                flags | PendingIntent.FLAG_IMMUTABLE);
    }

    public static void scheduleBlackWatchdog(Context context) {
        if (!blackModeNeedsRestore(context))
            return;
        android.app.AlarmManager am = (android.app.AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        if (am == null)
            return;
        long at = android.os.SystemClock.elapsedRealtime() + BLACK_WATCHDOG_MS;
        PendingIntent pi = blackWatchdogIntent(context, PendingIntent.FLAG_UPDATE_CURRENT);
        // kabu.19: exact allow-while-idle when permitted (not subject to
        // the inexact Doze quota, and an exact alarm is a foreground-
        // service start exemption); fall back to inexact otherwise.
        boolean exact = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(
                        android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
                exact = true;
            }
        } catch (Throwable t) {
            Log.w(TAG, "black watchdog exact alarm failed, falling back", t);
        }
        if (!exact) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                am.setAndAllowWhileIdle(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
            else
                am.set(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
        }
        Log.i(TAG, "black watchdog armed in " + (BLACK_WATCHDOG_MS / 60000)
                + "min exact=" + exact);
    }

    // kabu.19: revive DisplayConnectionService (display listener) from
    // watchdog / recovery paths. Best-effort: background FGS starts can
    // be denied, in which case the watchdog alarm remains the safety net.
    public static void ensureDisplayConnectionService(Context context) {
        try {
            Intent intent = new Intent(context,
                    com.farmerbb.secondscreen.service.DisplayConnectionService.class);
            intent.putExtra("start_foreground", true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                context.startForegroundService(intent);
            else
                context.startService(intent);
        } catch (Throwable t) {
            Log.w(TAG, "ensureDisplayConnectionService failed", t);
        }
    }

    private static void cancelBlackWatchdog(Context context) {
        android.app.AlarmManager am = (android.app.AlarmManager)
                context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = blackWatchdogIntent(context, PendingIntent.FLAG_NO_CREATE);
        if (pi != null) {
            if (am != null)
                am.cancel(pi);
            pi.cancel();
        }
        // Also cancel any legacy BlackModeService watchdog PendingIntent left
        // over from pre-kabu.23 builds.
        PendingIntent legacyPi = blackServicePendingIntent(
                context, BlackModeService.ACTION_CHECK, 0xB1AD, PendingIntent.FLAG_NO_CREATE);
        if (legacyPi != null) {
            if (am != null)
                am.cancel(legacyPi);
            legacyPi.cancel();
        }
    }

    // Watchdog tick (blocking; background thread): restore if the display
    // is gone. Re-arming happens immediately at the receiver/service entry.
    public static void blackWatchdogTick(Context context) {
        if (!blackModeNeedsRestore(context))
            return;
        ensureDisplayConnectionService(context);
        DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        if (com.farmerbb.secondscreen.service.DisplayConnectionService
                .countExternalDisplays(dm) == 0) {
            Log.w(TAG, "black watchdog: no external display, restoring panel");
            boolean restored = restoreBlackMode(context, false, "watchdog");
            if (restored && !blackModeNeedsRestore(context)) {
                restoreDisconnectedStateSync(context, true);
                cancelTvNotification(context);
            } else {
                // Keep stuck recovery notification and ensure retry on next tick.
                scheduleBlackWatchdog(context);
                updateTvNotification(context);
            }
        }
    }

    // ------------------------------ USB dongle autosuspend (root daemon)

    // Integrated from the usb-dongle-no-autosuspend KernelSU module: keep
    // the 2.4G dongle (VID/PID above) and its parent hub awake
    // (power/control=on, autosuspend_delay_ms=-1, wakeup=enabled),
    // re-applied every 5s because the sysfs path changes on
    // re-enumeration. Runs as a detached root shell loop (nohup) so it
    // keeps working if this app process dies; a pidfile makes starting
    // idempotent and lets the toggle stop it. Root is required: Shizuku
    // (shell) cannot write these sysfs nodes (verified on device).
    private static final String USB_DONGLE_PIDFILE = "/data/local/tmp/ssn-usb-dongle.pid";
    private static final String USB_DONGLE_IDFILE = "/data/local/tmp/ssn-usb-dongle.id";
    private static final String USB_DONGLE_SCRIPT = "usb-dongle-no-autosuspend.sh";

    public static String normalizeUsbDongleVidPid(String raw) {
        if (raw == null)
            return DEFAULT_USB_DONGLE_VID_PID;
        String cleaned = raw.trim().toLowerCase(java.util.Locale.US);
        if (cleaned.matches("^[0-9a-f]{4}:[0-9a-f]{4}$"))
            return cleaned;
        return DEFAULT_USB_DONGLE_VID_PID;
    }

    public static String getUsbDongleVidPid(SharedPreferences prefs) {
        return normalizeUsbDongleVidPid(prefs.getString(KEY_USB_DONGLE_VID_PID, DEFAULT_USB_DONGLE_VID_PID));
    }

    public static boolean isValidUsbDongleVidPid(String raw) {
        return raw != null && raw.trim().matches("^[0-9a-fA-F]{4}:[0-9a-fA-F]{4}$");
    }

    private static String usbDongleScript(String vid, String pid) {
        return "#!/system/bin/sh\n"
                + "VID=\"" + vid + "\"\n"
                + "PID=\"" + pid + "\"\n"
                + "USB_ROOT=\"/sys/bus/usb/devices\"\n"
                + "PIDFILE=\"" + USB_DONGLE_PIDFILE + "\"\n"
                + "IDFILE=\"" + USB_DONGLE_IDFILE + "\"\n"
                + "echo $$ > \"$PIDFILE\"\n"
                + "echo \"$VID:$PID\" > \"$IDFILE\"\n"
                + "trap 'rm -f \"$PIDFILE\" \"$IDFILE\"' EXIT\n"
                + "write_if_diff() {\n"
                + "  [ -w \"$1\" ] || return 0\n"
                + "  cur=\"$(cat \"$1\" 2>/dev/null)\"\n"
                + "  [ \"$cur\" = \"$2\" ] || echo \"$2\" > \"$1\" 2>/dev/null\n"
                + "}\n"
                + "apply_to() {\n"
                + "  write_if_diff \"$1/power/control\" \"on\"\n"
                + "  write_if_diff \"$1/power/autosuspend_delay_ms\" \"-1\"\n"
                + "  write_if_diff \"$1/power/wakeup\" \"enabled\"\n"
                + "}\n"
                + "parent_of() {\n"
                + "  name=\"$(basename \"$1\")\"\n"
                + "  case \"$name\" in\n"
                + "    *.*) echo \"$USB_ROOT/${name%.*}\" ;;\n"
                + "    *-*) echo \"$USB_ROOT/usb${name%%-*}\" ;;\n"
                + "    *) echo \"\" ;;\n"
                + "  esac\n"
                + "}\n"
                + "while true; do\n"
                + "  for dev in \"$USB_ROOT\"/*; do\n"
                + "    [ -f \"$dev/idVendor\" ] || continue\n"
                + "    [ \"$(cat \"$dev/idVendor\" 2>/dev/null)\" = \"$VID\" ] || continue\n"
                + "    [ \"$(cat \"$dev/idProduct\" 2>/dev/null)\" = \"$PID\" ] || continue\n"
                + "    apply_to \"$dev\"\n"
                + "    parent=\"$(parent_of \"$dev\")\"\n"
                + "    if [ -n \"$parent\" ] && [ -d \"$parent\" ]; then\n"
                + "      write_if_diff \"$parent/power/control\" \"on\"\n"
                + "      write_if_diff \"$parent/power/autosuspend_delay_ms\" \"-1\"\n"
                + "    fi\n"
                + "  done\n"
                + "  sleep 5\n"
                + "done\n";
    }

    public static boolean usbDongleEnabled(Context context) {
        return U.getPrefMain(context).getBoolean(KEY_USB_DONGLE, true);
    }

    // kabu.19: optional auto-off while the screen is off. "Screen off"
    // is the black panel (bl_power) or the device not being interactive.
    public static boolean usbDongleAutoOff(Context context) {
        return U.getPrefMain(context).getBoolean(KEY_USB_DONGLE_AUTO_OFF, false);
    }

    public static boolean usbDongleScreenOff(Context context) {
        DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
        int external = com.farmerbb.secondscreen.service.DisplayConnectionService
                .countExternalDisplays(dm);
        // kabu.20: while watching on an external display in black mode,
        // keep the 2.4G remote dongle awake.
        if (blackModeNeedsRestore(context))
            return external == 0;
        try {
            android.os.PowerManager pm = (android.os.PowerManager)
                    context.getSystemService(Context.POWER_SERVICE);
            return pm != null && !pm.isInteractive();
        } catch (Throwable t) {
            return false;
        }
    }

    // What the daemon should actually be doing right now. The user
    // toggle (usbDongleEnabled) is unchanged by auto-off pauses, so the
    // notification button keeps showing the user's setting; only the
    // daemon stops/resumes.
    public static boolean usbDongleEffectiveEnabled(Context context) {
        return usbDongleEnabled(context)
                && !(usbDongleAutoOff(context) && usbDongleScreenOff(context));
    }

    public static void syncUsbDongleAsync(final Context context, final boolean showToast) {
        final Context appContext = context.getApplicationContext();
        runAsync(() -> syncUsbDongle(appContext, showToast));
    }

    // Blocking; call from a background thread (or via syncUsbDongleAsync).
    public static void syncUsbDongle(Context context, boolean showToast) {
        SharedPreferences prefMain = U.getPrefMain(context);
        boolean enabled = usbDongleEffectiveEnabled(context);
        try {
            if (enabled) {
                String vidPid = getUsbDongleVidPid(prefMain);
                String[] parts = vidPid.split(":");
                File script = new File(context.getFilesDir(), USB_DONGLE_SCRIPT);
                try (java.io.FileWriter writer = new java.io.FileWriter(script)) {
                    writer.write(usbDongleScript(parts[0], parts[1]));
                }
                // Verify /proc/$pid/cmdline matches our script to avoid PID-reuse
                // false positives, and restart cleanly if VID:PID changed.
                String command = "pid=\"$(cat " + USB_DONGLE_PIDFILE + " 2>/dev/null)\"; "
                        + "cur_id=\"$(cat " + USB_DONGLE_IDFILE + " 2>/dev/null)\"; "
                        + "if [ -n \"$pid\" ] && kill -0 \"$pid\" 2>/dev/null "
                        + "&& tr '\\0' ' ' < /proc/\"$pid\"/cmdline 2>/dev/null | grep -q \"" + USB_DONGLE_SCRIPT + "\"; then "
                        + "  if [ \"$cur_id\" = \"" + vidPid + "\" ]; then echo running; "
                        + "  else kill \"$pid\" 2>/dev/null; rm -f " + USB_DONGLE_PIDFILE + " " + USB_DONGLE_IDFILE + "; "
                        + "    nohup sh " + script.getAbsolutePath() + " >/dev/null 2>&1 & echo restarted; fi; "
                        + "else rm -f " + USB_DONGLE_PIDFILE + " " + USB_DONGLE_IDFILE + "; "
                        + "  nohup sh " + script.getAbsolutePath() + " >/dev/null 2>&1 & echo started; fi";
                ShellResult r = runRoot(command);
                boolean rootOk = r.ok() && (r.output.contains("running")
                        || r.output.contains("started")
                        || r.output.contains("restarted"));
                prefMain.edit().putBoolean(KEY_USB_DONGLE_ROOT_OK, rootOk).apply();
                Log.i(TAG, "usb dongle daemon: " + r.output + " rootOk=" + rootOk);
                if (!rootOk && showToast)
                    toast(context, R.string.fork_usb_dongle_no_root);
            } else {
                ShellResult r = runRoot("pid=\"$(cat " + USB_DONGLE_PIDFILE + " 2>/dev/null)\"; "
                        + "if [ -n \"$pid\" ] && tr '\\0' ' ' < /proc/\"$pid\"/cmdline 2>/dev/null | grep -q \"" + USB_DONGLE_SCRIPT + "\"; then "
                        + "kill \"$pid\" 2>/dev/null; fi; "
                        + "rm -f " + USB_DONGLE_PIDFILE + " " + USB_DONGLE_IDFILE + "; echo stopped");
                Log.i(TAG, "usb dongle daemon stop: exit=" + r.exitCode + " " + r.output);
                // Note: sysfs values are left as-is (control=on), matching
                // the module; they reset on replug/reboot.
            }
        } catch (Throwable t) {
            Log.w(TAG, "syncUsbDongle failed", t);
            prefMain.edit().putBoolean(KEY_USB_DONGLE_ROOT_OK, false).apply();
            if (showToast)
                toast(context, R.string.fork_usb_dongle_no_root);
        }
        updateTvNotification(context);
    }

    // Blocking toggle; safe to call directly from serialized workers.
    public static void toggleUsbDongle(final Context context) {
        final Context appContext = context.getApplicationContext();
        boolean next = !usbDongleEnabled(appContext);
        U.getPrefMain(appContext).edit().putBoolean(KEY_USB_DONGLE, next).commit();
        toastText(appContext, appContext.getString(next
                ? R.string.fork_usb_dongle_on : R.string.fork_usb_dongle_off));
        syncUsbDongle(appContext, true);
    }

    public static void toggleUsbDongleAsync(final Context context) {
        final Context appContext = context.getApplicationContext();
        runAsync(() -> toggleUsbDongle(appContext));
    }

    // ------------------------------------------- TV mode status notification

    // Ongoing notification while an external display is connected (or a
    // stuck black state needs recovery): shows TV-mode state and offers
    // working actions — black on/off, dongle on/off, and "off" (end TV
    // mode: restore panel, undo TV-UI switching, turn the profile off).
    // Actions go through PendingIntent.getForegroundService (API 26+) so
    // they are not blocked by background-service-start restrictions;
    // BlackModeService promotes itself to foreground on start.
    public static final int TV_NOTIFICATION_ID = 3;
    private static final String TV_CHANNEL_ID = "fork_tv_mode";

    public static PendingIntent blackServicePendingIntent(Context context, String action,
                                                            int requestCode) {
        return blackServicePendingIntent(context, action, requestCode,
                PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static PendingIntent blackServicePendingIntent(Context context, String action,
                                                            int requestCode, int flags) {
        Intent intent = new Intent(context, BlackModeService.class);
        intent.setAction(action);
        int finalFlags = flags | PendingIntent.FLAG_IMMUTABLE;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            return PendingIntent.getForegroundService(context, requestCode, intent, finalFlags);
        return PendingIntent.getService(context, requestCode, intent, finalFlags);
    }

    public static void updateTvNotification(Context context) {
        try {
            DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
            int external = com.farmerbb.secondscreen.service.DisplayConnectionService
                    .countExternalDisplays(dm);
            boolean stuck = blackModeNeedsRestore(context) && external == 0;
            if (external == 0 && !stuck) {
                cancelTvNotification(context);
                return;
            }
            android.app.NotificationManager nm = (android.app.NotificationManager)
                    context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null)
                return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.app.NotificationChannel channel = new android.app.NotificationChannel(
                        TV_CHANNEL_ID, context.getString(R.string.fork_tv_notification_channel),
                        android.app.NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(channel);
            }
            boolean black = blackModeNeedsRestore(context);
            StringBuilder text = new StringBuilder();
            if (stuck) {
                text.append(context.getString(R.string.fork_tv_notification_stuck));
            } else {
                String name = U.getPrefMain(context).getString(KEY_LAST_DISPLAY_NAME, null);
                text.append(name != null ? name
                        : context.getString(R.string.fork_tv_notification_connected));
                text.append(" / ").append(context.getString(black
                        ? R.string.fork_tv_notification_black_on
                        : R.string.fork_tv_notification_black_off));
                text.append(" / ").append(context.getString(
                        !usbDongleEnabled(context)
                                ? R.string.fork_tv_notification_dongle_off
                                : usbDongleEffectiveEnabled(context)
                                        ? R.string.fork_tv_notification_dongle_on
                                        : R.string.fork_tv_notification_dongle_paused));
            }
            Intent mainIntent = new Intent(context,
                    com.farmerbb.secondscreen.activity.MainActivity.class);
            PendingIntent contentIntent = PendingIntent.getActivity(context, 0x7A01, mainIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, TV_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_action_dock)
                    .setContentTitle(context.getString(R.string.fork_tv_notification_title))
                    .setContentText(text.toString())
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(text.toString()))
                    .setOngoing(true)
                    .setShowWhen(false)
                    .setContentIntent(contentIntent)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC);
            // Black on/off (label follows current state)
            builder.addAction(0, context.getString(black
                            ? R.string.fork_tv_action_black_off
                            : R.string.fork_tv_action_black_on),
                    blackServicePendingIntent(context, black
                            ? BlackModeService.ACTION_OFF : BlackModeService.ACTION_ON, 0x7A02));
            // Dongle autosuspend on/off
            builder.addAction(0, context.getString(usbDongleEnabled(context)
                            ? R.string.fork_tv_action_dongle_off
                            : R.string.fork_tv_action_dongle_on),
                    blackServicePendingIntent(context,
                            BlackModeService.ACTION_DONGLE_TOGGLE, 0x7A03));
            // Off: end TV mode / recover to normal
            builder.addAction(0, context.getString(R.string.fork_tv_action_off),
                    blackServicePendingIntent(context, BlackModeService.ACTION_TV_OFF, 0x7A04));
            nm.notify(TV_NOTIFICATION_ID, builder.build());
        } catch (Throwable t) {
            Log.w(TAG, "updateTvNotification failed", t);
        }
    }

    public static void cancelTvNotification(Context context) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager)
                    context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null)
                nm.cancel(TV_NOTIFICATION_ID);
        } catch (Throwable t) {
            Log.w(TAG, "cancelTvNotification failed", t);
        }
    }

    // "Off" from the notification / tile: restore the panel, undo TV-UI
    // app switching, turn the active profile off, drop the notification.
    // Blocking; call from a background thread.
    public static void endTvMode(Context context) {
        releaseWifiKeepFast();
        restoreBlackMode(context, true, "tv-off");
        applyTvMode(context, false);
        SharedPreferences prefCurrent = U.getPrefCurrent(context);
        if (!prefCurrent.getBoolean("not_active", true))
            U.turnOffProfile(context);
        cancelTvNotification(context);
        requestTileUpdate(context);
        toast(context, R.string.fork_tv_off_done);
    }
}
